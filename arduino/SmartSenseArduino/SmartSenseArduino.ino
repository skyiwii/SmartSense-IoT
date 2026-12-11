// =====================================================================
// SmartSense IoT - Firmware del producto para Arduino UNO R4 WiFi  (v3)
//
// - Sensores: DHT21/AM2301 (temperatura y humedad) + LDR (luminosidad).
// - Actuadores: LED verde (normal), LED rojo (advertencia), buzzer (crítico).
// - Bluetooth LE: la app lee los datos y envía comandos por un canal cifrado
//   (autenticación mutua, AES-128-CTR, HMAC-SHA256, anti-repetición).
// - WiFi: sin la app conectada, el dispositivo sube sus datos a Firebase por
//   turnos (la radio del UNO R4 WiFi no puede usar Bluetooth y WiFi a la vez).
// - Continuidad: modo AUTO local, vuelta a AUTO si se pierde la app,
//   búferes sin conexión y reintentos permanentes en Bluetooth y WiFi.
//
// Bibliotecas (Gestor de bibliotecas): ArduinoBLE y "DHT sensor library" (Adafruit).
// WiFiS3 y EEPROM vienen con el paquete de placas "Arduino UNO R4 Boards".
// =====================================================================

#include <ArduinoBLE.h>
#include <EEPROM.h>

#include "config.h"
#include "ss_cloud.h"
#include "ss_crypto.h"
#include "ss_device.h"
#include "ss_protocol.h"

#if SENSOR_MODE == 1
#include <DHT.h>
DHT dht(PIN_DHT, DHT21);  // DHT21 = AM2301
#endif

#if DEBUG_SERIAL
#define LOG(msg) Serial.println(F(msg))
#else
#define LOG(msg)
#endif

// UUIDs: deben coincidir con BleProtocol.kt
static const char* SERVICE_UUID = "7b3e0001-7d5a-4f6b-9c2a-1a2b3c4d5e6f";
static const char* TX_UUID = "7b3e0002-7d5a-4f6b-9c2a-1a2b3c4d5e6f";  // dispositivo -> app (notify)
static const char* RX_UUID = "7b3e0003-7d5a-4f6b-9c2a-1a2b3c4d5e6f";  // app -> dispositivo (write)

BLEService smartSenseService(SERVICE_UUID);
BLECharacteristic txCharacteristic(TX_UUID, BLENotify, ss::SSP_MAX_FRAME);
BLECharacteristic rxCharacteristic(RX_UUID, BLEWrite, ss::SSP_MAX_FRAME);

ss::Device device;
ss::cloud::Uploader cloud;

static char bleName[20];   // "SmartSense-XXXX", derivado del código (igual que en la app)
static char deviceId[13];  // ID seudónimo (igual que SspHandshake.deviceIdFor)
static uint8_t wifiKey[16];

static uint32_t lastSensorRead = 0;
static uint32_t lastHeartbeat = 0;
static uint32_t lastCloudSample = 0;
static uint32_t lastBleActivity = 0;
static bool bleReady = false;

// ------------------------- Aleatoriedad -----------------------------
// El core de Arduino no expone el TRNG del UNO R4: se mezcla ruido analógico
// y variaciones de tiempo en un pool SHA-256. La app aporta además 16 bytes
// de SecureRandom en cada sesión.
static uint8_t entropyPool[32];
static uint32_t entropyCounter = 0;

static void stirEntropy() {
  ss::Sha256 h;
  h.reset();
  h.update(entropyPool, sizeof(entropyPool));
  for (int i = 0; i < 8; i++) {
    const uint32_t sample = (uint32_t)analogRead(A5) ^ (micros() << 8) ^ (entropyCounter++ << 20);
    h.update(reinterpret_cast<const uint8_t*>(&sample), sizeof(sample));
  }
  h.finish(entropyPool);
}

static void platformRandom(uint8_t* out, size_t length) {
  while (length > 0) {
    stirEntropy();
    uint8_t block[32];
    ss::Sha256 h;
    h.reset();
    h.update(entropyPool, sizeof(entropyPool));
    const uint8_t label = 0x52;  // 'R'
    h.update(&label, 1);
    h.finish(block);
    const size_t n = length < sizeof(block) ? length : sizeof(block);
    memcpy(out, block, n);
    ss::secureWipe(block, sizeof(block));
    out += n;
    length -= n;
  }
}

// ------------------------- Plataforma -------------------------------
static uint32_t platformMillis() { return millis(); }

static void platformNotify(const uint8_t* frame, size_t length) {
  txCharacteristic.writeValue(frame, length);
  delay(8);  // deja espacio a la pila BLE entre notificaciones consecutivas
}

// ------------------------- Alarma sonora (buzzer pasivo) -------------
static bool buzzerAlarmRequested = false;
static bool buzzerOutputOn = false;
static uint32_t buzzerLastChange = 0;
static const uint16_t BUZZER_ON_MS = 150;
static const uint16_t BUZZER_OFF_MS = 150;

static void platformApplyActuators(uint8_t bits) {
  digitalWrite(PIN_LED_GREEN, (bits & ss::ACT_GREEN) ? HIGH : LOW);
  digitalWrite(PIN_LED_RED, (bits & ss::ACT_RED) ? HIGH : LOW);

  buzzerAlarmRequested = (bits & ss::ACT_BUZZER) != 0;
  if (!buzzerAlarmRequested && buzzerOutputOn) {
    noTone(PIN_BUZZER);
    buzzerOutputOn = false;
  }
  if (buzzerAlarmRequested && !buzzerOutputOn) {
    tone(PIN_BUZZER, BUZZER_FREQUENCY_HZ);
    buzzerOutputOn = true;
    buzzerLastChange = millis();
  }
}

// Pulsos de alarma sin bloquear el programa.
static void updateBuzzerAlarm() {
  if (!buzzerAlarmRequested) return;
  const uint32_t now = millis();
  const uint16_t interval = buzzerOutputOn ? BUZZER_ON_MS : BUZZER_OFF_MS;
  if (now - buzzerLastChange >= interval) {
    buzzerLastChange = now;
    if (buzzerOutputOn) {
      noTone(PIN_BUZZER);
      buzzerOutputOn = false;
    } else {
      tone(PIN_BUZZER, BUZZER_FREQUENCY_HZ);
      buzzerOutputOn = true;
    }
  }
}

// ------------------------- EEPROM -----------------------------------
// [0..63]   umbrales del modo AUTO (con suma de verificación)
// [64..199] credenciales WiFi CIFRADAS (AES-128-CTR con clave derivada del código)
static const uint16_t EEPROM_MAGIC = 0x5353;  // "SS"
static const int EEPROM_CONFIG_ADDR = 0;
static const int EEPROM_WIFI_ADDR = 64;

struct StoredConfig {
  uint16_t magic;
  ss::Config config;
  uint8_t checksum;
};

struct StoredWifi {
  uint16_t magic;
  uint8_t length;
  uint8_t nonce[8];
  uint8_t data[ss::Device::WIFI_BLOB_MAX];
  uint8_t tag[8];
};

static uint8_t checksumOf(const ss::Config& c) {
  const uint8_t* p = reinterpret_cast<const uint8_t*>(&c);
  uint8_t sum = 0xA5;
  for (size_t i = 0; i < sizeof(c); i++) sum = (uint8_t)((sum << 1 | sum >> 7) ^ p[i]);
  return sum;
}

static void platformSaveConfig(const ss::Config& config) {
  StoredConfig stored{EEPROM_MAGIC, config, checksumOf(config)};
  EEPROM.put(EEPROM_CONFIG_ADDR, stored);
  LOG("Configuracion guardada en EEPROM");
}

static ss::Config loadConfig() {
  StoredConfig stored;
  EEPROM.get(EEPROM_CONFIG_ADDR, stored);
  if (stored.magic == EEPROM_MAGIC && stored.checksum == checksumOf(stored.config) &&
      stored.config.isValid()) {
    return stored.config;
  }
  return ss::Config();
}

// Cifra o descifra (simétrico) con AES-128-CTR, bloque a bloque.
static void wifiCrypt(const uint8_t nonce[8], const uint8_t* in, uint8_t* out, size_t length) {
  ss::Aes128 aes;
  aes.setKey(wifiKey);
  for (size_t offset = 0; offset < length; offset += 16) {
    uint8_t block[16] = {0};
    memcpy(block, nonce, 8);
    block[15] = (uint8_t)(offset / 16);
    const size_t n = (length - offset) < 16 ? (length - offset) : 16;
    ss::aesCtrSingleBlock(aes, block, in + offset, out + offset, n);
  }
  aes.clear();
}

static void wifiTag(const StoredWifi& s, uint8_t out[8]) {
  uint8_t mac[32];
  ss::hmacSha256(wifiKey, 16, s.nonce, 8, s.data, s.length, &s.length, 1, nullptr, 0, mac);
  memcpy(out, mac, 8);
  ss::secureWipe(mac, sizeof(mac));
}

// Separa [largoSSID][SSID][largoClave][clave] y la entrega al módulo de nube.
static bool applyWifiBlob(const uint8_t* blob, size_t length) {
  if (length < 3) return false;
  const uint8_t ssidLength = blob[0];
  if (ssidLength == 0 || ssidLength > 32 || (size_t)(2 + ssidLength) > length) return false;
  const uint8_t passLength = blob[1 + ssidLength];
  if ((size_t)(2 + ssidLength + passLength) != length || passLength > 63) return false;
  char ssid[33];
  char pass[64];
  memcpy(ssid, blob + 1, ssidLength);
  ssid[ssidLength] = '\0';
  memcpy(pass, blob + 2 + ssidLength, passLength);
  pass[passLength] = '\0';
  cloud.setCredentials(ssid, pass);
  ss::secureWipe(ssid, sizeof(ssid));
  ss::secureWipe(pass, sizeof(pass));
  return true;
}

static bool platformSaveWifi(const uint8_t* blob, size_t length) {
#if ENABLE_WIFI_CLOUD
  StoredWifi stored;
  memset(&stored, 0, sizeof(stored));
  if (length == 0) {
    EEPROM.put(EEPROM_WIFI_ADDR, stored);  // borra la red guardada
    cloud.clearCredentials();
    LOG("Red WiFi olvidada");
    return true;
  }
  if (length > sizeof(stored.data) || !applyWifiBlob(blob, length)) return false;
  stored.magic = EEPROM_MAGIC;
  stored.length = (uint8_t)length;
  platformRandom(stored.nonce, sizeof(stored.nonce));
  wifiCrypt(stored.nonce, blob, stored.data, length);
  wifiTag(stored, stored.tag);
  EEPROM.put(EEPROM_WIFI_ADDR, stored);
  LOG("Red WiFi guardada (cifrada)");
  return true;
#else
  (void)blob;
  (void)length;
  return false;
#endif
}

static void loadWifi() {
  StoredWifi stored;
  EEPROM.get(EEPROM_WIFI_ADDR, stored);
  if (stored.magic != EEPROM_MAGIC || stored.length == 0 || stored.length > sizeof(stored.data)) return;
  uint8_t expected[8];
  wifiTag(stored, expected);
  if (!ss::constantTimeEquals(expected, stored.tag, 8)) {
    LOG("Credenciales WiFi alteradas o de otro codigo: se ignoran");
    return;
  }
  uint8_t plain[ss::Device::WIFI_BLOB_MAX];
  wifiCrypt(stored.nonce, stored.data, plain, stored.length);
  if (applyWifiBlob(plain, stored.length)) LOG("Red WiFi cargada desde EEPROM");
  ss::secureWipe(plain, sizeof(plain));
}

// ------------------------- Sensores ---------------------------------
static ss::Readings readSensors(bool verbose) {
  ss::Readings r;

#if SENSOR_MODE == 0
  // Solo laboratorio: valores que varían lentamente.
  const float t = millis() / 1000.0f;
  r.temperatureTenths = (int16_t)(240 + 60 * sin(t / 60.0f));
  r.humidity = (uint8_t)(55 + 15 * sin(t / 90.0f));
  r.luminosity = (uint8_t)(50 + 45 * sin(t / 45.0f));
  (void)verbose;
#else
  int ldr = analogRead(PIN_LDR);  // 0..1023 (resolución por defecto)
  int percent = map(ldr, 0, 1023, 0, 100);
  if (LDR_INVERTED) percent = 100 - percent;
  r.luminosity = (uint8_t)constrain(percent, 0, 100);

#if SENSOR_MODE == 1
  const float temperature = dht.readTemperature();
  const float humidity = dht.readHumidity();
  // El DHT21 mide de -40 a 80 °C y de 0 a 100 %: fuera de rango se descarta.
  if (!isnan(temperature) && temperature >= -40.0f && temperature <= 80.0f) {
    r.temperatureTenths = (int16_t)lroundf(temperature * 10.0f);
  }
  if (!isnan(humidity) && humidity >= 0.0f && humidity <= 100.0f) {
    r.humidity = (uint8_t)constrain(lroundf(humidity), 0, 100);
  }
#if DEBUG_SERIAL
  if (verbose) {
    if (isnan(temperature) || isnan(humidity)) {
      Serial.println(F("ERROR: el DHT21 no entrega una lectura completa (revisa cableado y pull-up)"));
    } else {
      Serial.print(F("DHT21: "));
      Serial.print(temperature, 1);
      Serial.print(F(" C, "));
      Serial.print(humidity, 0);
      Serial.print(F(" %  | Luz: "));
      Serial.print(r.luminosity);
      Serial.println(F(" %"));
    }
  }
#else
  (void)verbose;
#endif
#elif SENSOR_MODE == 2
  const float volts = analogRead(PIN_TEMP_ANALOG) * (5.0f / 1023.0f);
  const float temperature = (volts - 0.5f) * 100.0f;  // TMP36. Para LM35: volts * 100
  r.temperatureTenths = (int16_t)lroundf(temperature * 10.0f);
  (void)verbose;
#endif
#endif

  return r;
}

// ------------------------- Bluetooth --------------------------------
static void onBleConnected(BLEDevice central) {
  (void)central;
  device.onConnected();
  lastBleActivity = millis();
  LOG("App conectada; esperando autenticacion");
}

static void onBleDisconnected(BLEDevice central) {
  (void)central;
  device.onDisconnected();
  lastBleActivity = millis();
  LOG("App desconectada; se sigue anunciando");
  BLE.advertise();  // reintento permanente: siempre visible para reconectar
}

static void onRxWritten(BLEDevice central, BLECharacteristic characteristic) {
  (void)central;
  lastBleActivity = millis();
  const int length = characteristic.valueLength();
  if (length <= 0 || length > (int)ss::SSP_MAX_FRAME) return;  // trama inválida: se ignora
  uint8_t frame[ss::SSP_MAX_FRAME];
  memcpy(frame, characteristic.value(), length);
  device.onFrame(frame, (size_t)length);
}

static bool setupBle() {
  if (!BLE.begin()) return false;
  BLE.setLocalName(bleName);
  BLE.setDeviceName(bleName);
  BLE.setAdvertisedService(smartSenseService);
  static bool characteristicsAdded = false;  // si la pila BLE se reinicia, no se duplican
  if (!characteristicsAdded) {
    smartSenseService.addCharacteristic(txCharacteristic);
    smartSenseService.addCharacteristic(rxCharacteristic);
    characteristicsAdded = true;
  }
  BLE.addService(smartSenseService);
  BLE.setEventHandler(BLEConnected, onBleConnected);
  BLE.setEventHandler(BLEDisconnected, onBleDisconnected);
  rxCharacteristic.setEventHandler(BLEWritten, onRxWritten);
  // Ahorro de energía: anuncio cada 200 ms e intervalo de conexión 30–100 ms.
  BLE.setAdvertisingInterval(320);
  BLE.setConnectionInterval(0x0018, 0x0050);
  return BLE.advertise() == 1;
}

// Vuelve a anunciar tras una ventana WiFi. Si la radio no responde, reinicia la pila BLE.
static void resumeBle() {
  if (BLE.advertise() == 1) {
    bleReady = true;
    return;
  }
  LOG("Reiniciando Bluetooth tras la ventana WiFi");
  BLE.end();
  delay(200);
  bleReady = setupBle();
  if (!bleReady) {
    LOG("Bluetooth no responde: reinicio del dispositivo");
    delay(100);
    NVIC_SystemReset();  // los umbrales y la red WiFi se conservan en la EEPROM
  }
}

// ------------------------- Ventana WiFi -----------------------------
static void runCloudWindow() {
#if ENABLE_WIFI_CLOUD
  LOG("Ventana WiFi: pausando Bluetooth para subir datos a Firebase");
  BLE.stopAdvertise();
  bleReady = false;

  const ss::cloud::WindowResult result =
      cloud.runWindow(millis(), device.realReadings(), device.actuators(), (uint8_t)device.mode());

#if DEBUG_SERIAL
  static const char* const RESULTS[] = {"OK", "sin conexion WiFi", "sin hora de internet",
                                        "cuenta del dispositivo rechazada (vinculalo desde la app)",
                                        "error al subir"};
  Serial.print(F("Ventana WiFi terminada: "));
  Serial.println(RESULTS[result]);
#else
  (void)result;
#endif

  device.setCloudFlags(cloud.flags());
  resumeBle();
#endif
}

// ------------------------- Validación del código ---------------------
static bool pairingCodeIsValid(const char* code) {
  size_t length = strlen(code);
  bool hasLetter = false, hasDigit = false;
  for (size_t i = 0; i < length; i++) {
    if (isalpha((unsigned char)code[i])) hasLetter = true;
    if (isdigit((unsigned char)code[i])) hasDigit = true;
  }
  return length >= 10 && length <= 64 && hasLetter && hasDigit;
}

// ------------------------- setup / loop -----------------------------
void setup() {
#if DEBUG_SERIAL
  Serial.begin(115200);
  const uint32_t waitStart = millis();
  while (!Serial && millis() - waitStart < 2000) {}
#endif

  pinMode(PIN_LED_GREEN, OUTPUT);
  pinMode(PIN_LED_RED, OUTPUT);
  pinMode(PIN_BUZZER, OUTPUT);
  pinMode(LED_BUILTIN, OUTPUT);
  platformApplyActuators(0);

#if SENSOR_MODE == 1
  dht.begin();
#endif

  if (!pairingCodeIsValid(PAIRING_CODE)) {
    LOG("ERROR: PAIRING_CODE de config.h no es valido (>=10 caracteres, letras y numeros).");
    while (true) {  // sin credencial propia no se inicia ninguna comunicación
      digitalWrite(LED_BUILTIN, !digitalRead(LED_BUILTIN));
      delay(200);
    }
  }

  stirEntropy();

  LOG("Derivando claves del codigo del producto (PBKDF2)...");
  uint8_t psk[32];
  ss::derivePairingKey(PAIRING_CODE, psk);
  ss::deviceIdFromKey(psk, deviceId);
  ss::wifiStorageKey(psk, wifiKey);
  snprintf(bleName, sizeof(bleName), "SmartSense-%c%c%c%c",
           toupper(deviceId[0]), toupper(deviceId[1]), toupper(deviceId[2]), toupper(deviceId[3]));
#if DEBUG_SERIAL
  Serial.print(F("Nombre BLE (etiqueta del producto): "));
  Serial.println(bleName);
  Serial.print(F("ID del dispositivo: "));
  Serial.println(deviceId);
#endif

  ss::Platform platform{platformMillis, platformRandom, platformNotify, platformApplyActuators,
                        platformSaveConfig, platformSaveWifi};
  device.begin(psk, platform, loadConfig());
  cloud.begin(FIREBASE_API_KEY, FIREBASE_PROJECT_ID, deviceId, psk);
  ss::secureWipe(psk, sizeof(psk));

#if ENABLE_WIFI_CLOUD
  loadWifi();
  device.setCloudFlags(cloud.flags());
  if (!cloud.configured()) LOG("Sin red WiFi: configurala desde la app (Configuracion > WiFi del dispositivo)");
#endif

  bleReady = setupBle();
  if (!bleReady) {
    LOG("ERROR: no se pudo iniciar BLE. Actualiza el firmware del modulo WiFi/BLE.");
  } else {
    LOG("SmartSense listo: anunciando servicio BLE");
  }
}

void loop() {
  if (bleReady) BLE.poll();

  const uint32_t now = millis();

  if (now - lastSensorRead >= SENSOR_READ_INTERVAL_MS) {
    lastSensorRead = now;
    const bool heartbeat = now - lastHeartbeat >= HEARTBEAT_INTERVAL_MS;
    if (heartbeat) lastHeartbeat = now;
    device.onReadings(readSensors(heartbeat), heartbeat);
  }

  device.tick();

  // Seguridad: un central que no se autentica a tiempo es desconectado.
  if (device.connected() && !device.authenticated() && now - device.connectedAt() > AUTH_TIMEOUT_MS) {
    LOG("Autenticacion no completada a tiempo: desconectando");
    BLE.disconnect();
    device.onDisconnected();
  }

#if ENABLE_WIFI_CLOUD
  // Con la app conectada, ella sube los datos. Sin la app, el dispositivo guarda
  // 1 medición cada 5 min para la nube y la envía en la próxima ventana WiFi.
  if (!device.authenticated() && now - lastCloudSample >= ss::cloud::SAMPLE_INTERVAL_MS) {
    lastCloudSample = now;
    if (device.realReadings().hasAny()) cloud.record(now, device.realReadings());
  }
  const bool bluetoothBusy = device.connected() || (now - lastBleActivity < BLE_IDLE_BEFORE_WIFI_MS);
  if (cloud.due(now, bluetoothBusy)) runCloudWindow();
#endif

  // Reintento permanente de Bluetooth si no pudo iniciarse (sin reiniciar: el modo AUTO sigue).
  static uint32_t lastBleRetry = 0;
  if (!bleReady && now - lastBleRetry >= 30000UL) {
    lastBleRetry = now;
    BLE.end();
    bleReady = setupBle();
    if (bleReady) LOG("Bluetooth recuperado");
  }

  // LED integrado: encendido = app autenticada.
  digitalWrite(LED_BUILTIN, device.authenticated() ? HIGH : LOW);
  updateBuzzerAlarm();
}
