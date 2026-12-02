// =====================================================================
// SmartSense IoT - Firmware de referencia para Arduino UNO R4 WiFi
//
// - Periférico BLE con el servicio SmartSense (mismo protocolo que la app).
// - Autenticación mutua con código de emparejamiento, cifrado AES-128-CTR,
//   integridad HMAC-SHA256 y anti-repetición (ver docs/PROTOCOLO_BLE.md).
// - Modo AUTO local: el dispositivo sigue funcionando sin la app.
// - Contingencia: si se pierde el enlace en MANUAL/PRUEBA, vuelve a AUTO.
// - Búfer offline: guarda 1 medición por minuto sin conexión (hasta 2 h)
//   y la entrega cuando la app se reconecta.
// - Identificación: la app puede pedir que parpadee y suene ("Identificar")
//   para confirmar físicamente que es el dispositivo correcto.
//
// Bibliotecas: ArduinoBLE (Library Manager). Para SENSOR_MODE 1 también
// "DHT sensor library" de Adafruit.
// =====================================================================

#include <ArduinoBLE.h>
#include <EEPROM.h>

#include "config.h"
#include "ss_crypto.h"
#include "ss_device.h"
#include "ss_protocol.h"

#if SENSOR_MODE == 1
#include <DHT.h>
DHT dht(PIN_DHT, DHT11);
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

static char bleName[20];  // "SmartSense-XXXX", derivado del código (igual que en la app)

static uint32_t lastSensorRead = 0;
static uint32_t lastHeartbeat = 0;

// ------------------------- Aleatoriedad -----------------------------
// El UNO R4 no expone un TRNG en el core de Arduino: se mezcla ruido
// analógico y variaciones de tiempo en un pool SHA-256.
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


// ------------------------- Alarma sonora -----------------------------

static bool buzzerAlarmRequested = false;
static bool buzzerOutputOn = false;
static uint32_t buzzerLastChange = 0;

static const uint16_t BUZZER_FREQUENCY = 2000;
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
    tone(PIN_BUZZER, BUZZER_FREQUENCY);
    buzzerOutputOn = true;
    buzzerLastChange = millis();
  }
}

// Actualiza la alarma sin bloquear el programa.
static void updateBuzzerAlarm() {
  if (!buzzerAlarmRequested) return;

  const uint32_t now = millis();
  const uint16_t interval = buzzerOutputOn
      ? BUZZER_ON_MS
      : BUZZER_OFF_MS;

  if (now - buzzerLastChange >= interval) {
    buzzerLastChange = now;

    if (buzzerOutputOn) {
      noTone(PIN_BUZZER);
      buzzerOutputOn = false;
    } else {
      tone(PIN_BUZZER, BUZZER_FREQUENCY);
      buzzerOutputOn = true;
    }
  }
}


// Configuración persistente en la EEPROM emulada del UNO R4.
static const uint16_t EEPROM_MAGIC = 0x5353;  // "SS"
struct StoredConfig {
  uint16_t magic;
  ss::Config config;
  uint8_t checksum;
};

static uint8_t checksumOf(const ss::Config& c) {
  const uint8_t* p = reinterpret_cast<const uint8_t*>(&c);
  uint8_t sum = 0xA5;
  for (size_t i = 0; i < sizeof(c); i++) sum = (uint8_t)((sum << 1 | sum >> 7) ^ p[i]);
  return sum;
}

static void platformSaveConfig(const ss::Config& config) {
  StoredConfig stored{EEPROM_MAGIC, config, checksumOf(config)};
  EEPROM.put(0, stored);
  LOG("Configuracion guardada en EEPROM");
}

static ss::Config loadConfig() {
  StoredConfig stored;
  EEPROM.get(0, stored);
  if (stored.magic == EEPROM_MAGIC && stored.checksum == checksumOf(stored.config) &&
      stored.config.isValid()) {
    return stored.config;
  }
  return ss::Config();
}

// ------------------------- Sensores ---------------------------------
static ss::Readings readSensors() {
  ss::Readings r;

#if SENSOR_MODE == 0
  // Placeholder: valores simulados que varían lentamente.
  const float t = millis() / 1000.0f;
  r.temperatureTenths = (int16_t)(240 + 60 * sin(t / 60.0f));
  r.humidity = (uint8_t)(55 + 15 * sin(t / 90.0f));
  r.luminosity = (uint8_t)(50 + 45 * sin(t / 45.0f));
#else
  int ldr = analogRead(PIN_LDR);  // 0..1023 (resolución por defecto)
  int percent = map(ldr, 0, 1023, 0, 100);
  if (LDR_INVERTED) percent = 100 - percent;
  r.luminosity = (uint8_t)constrain(percent, 0, 100);

#if SENSOR_MODE == 1
  const float temperature = dht.readTemperature();
  const float humidity = dht.readHumidity();
  if (!isnan(temperature)) r.temperatureTenths = (int16_t)lroundf(temperature * 10.0f);
  if (!isnan(humidity)) r.humidity = (uint8_t)constrain(lroundf(humidity), 0, 100);

#if DEBUG_SERIAL
  if (isnan(temperature) || isnan(humidity)) {
    Serial.println(F("ERROR: DHT11 no entrega una lectura completa"));
  } else {
    Serial.print(F("Temperatura: "));
    Serial.print(temperature);
    Serial.println(F(" C"));
    Serial.print(F("Humedad: "));
    Serial.print(humidity);
    Serial.println(F(" %"));
  }
#endif
#elif SENSOR_MODE == 2
  const float volts = analogRead(PIN_TEMP_ANALOG) * (5.0f / 1023.0f);
  const float temperature = (volts - 0.5f) * 100.0f;  // TMP36. Para LM35: volts * 100
  r.temperatureTenths = (int16_t)lroundf(temperature * 10.0f);
#endif
#endif

  return r;
}

// ------------------------- Eventos BLE ------------------------------
static void onBleConnected(BLEDevice central) {
  (void)central;
  device.onConnected();
  LOG("Central conectado; esperando autenticacion");
}

static void onBleDisconnected(BLEDevice central) {
  (void)central;
  device.onDisconnected();
  LOG("Central desconectado");
}

static void onRxWritten(BLEDevice central, BLECharacteristic characteristic) {
  (void)central;
  const int length = characteristic.valueLength();
  if (length <= 0 || length > (int)ss::SSP_MAX_FRAME) return;
  uint8_t frame[ss::SSP_MAX_FRAME];
  memcpy(frame, characteristic.value(), length);
  device.onFrame(frame, (size_t)length);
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
    LOG("ERROR: define PAIRING_CODE en config.h (>=10 caracteres, letras y numeros).");
    while (true) {  // Parpadeo de error: no se inicia BLE sin credencial propia.
      digitalWrite(LED_BUILTIN, !digitalRead(LED_BUILTIN));
      delay(200);
    }
  }

  stirEntropy();

  LOG("Derivando clave de emparejamiento (PBKDF2)...");
  uint8_t psk[32];
  ss::derivePairingKey(PAIRING_CODE, psk);

  // Identidad del dispositivo: la app calcula el mismo nombre a partir del código
  // y marca este equipo como "Tu dispositivo" en la búsqueda.
  char deviceId[13];
  ss::deviceIdFromKey(psk, deviceId);
  snprintf(bleName, sizeof(bleName), "SmartSense-%c%c%c%c",
           toupper(deviceId[0]), toupper(deviceId[1]), toupper(deviceId[2]), toupper(deviceId[3]));
#if DEBUG_SERIAL
  Serial.print(F("Nombre BLE (etiqueta del producto): "));
  Serial.println(bleName);
  Serial.print(F("ID del dispositivo: "));
  Serial.println(deviceId);
#endif

  ss::Platform platform{platformMillis, platformRandom, platformNotify, platformApplyActuators,
                        platformSaveConfig};
  device.begin(psk, platform, loadConfig());
  ss::secureWipe(psk, sizeof(psk));

  if (!BLE.begin()) {
    LOG("ERROR: no se pudo iniciar BLE. Actualiza el firmware del modulo WiFi/BLE.");
    while (true) {
      // Contingencia: sin BLE el dispositivo sigue operando en modo AUTO.
      device.onReadings(readSensors(), false);
      device.tick();
      delay(SENSOR_READ_INTERVAL_MS);
    }
  }

  BLE.setLocalName(bleName);
  BLE.setDeviceName(bleName);
  BLE.setAdvertisedService(smartSenseService);
  smartSenseService.addCharacteristic(txCharacteristic);
  smartSenseService.addCharacteristic(rxCharacteristic);
  BLE.addService(smartSenseService);

  BLE.setEventHandler(BLEConnected, onBleConnected);
  BLE.setEventHandler(BLEDisconnected, onBleDisconnected);
  rxCharacteristic.setEventHandler(BLEWritten, onRxWritten);

  // Ahorro de energía: anuncio cada 200 ms e intervalo de conexión 30–100 ms.
  BLE.setAdvertisingInterval(320);
  BLE.setConnectionInterval(0x0018, 0x0050);
  BLE.advertise();

  LOG("SmartSense listo: anunciando servicio BLE");
}

void loop() {
  BLE.poll();

  const uint32_t now = millis();

  if (now - lastSensorRead >= SENSOR_READ_INTERVAL_MS) {
    lastSensorRead = now;
    const bool heartbeat = now - lastHeartbeat >= HEARTBEAT_INTERVAL_MS;
    if (heartbeat) lastHeartbeat = now;
    device.onReadings(readSensors(), heartbeat);
  }

  device.tick();

  // Seguridad: un central que no se autentica a tiempo es desconectado.
  if (device.connected() && !device.authenticated() &&
      now - device.connectedAt() > AUTH_TIMEOUT_MS) {
    LOG("Autenticacion no completada a tiempo: desconectando");
    BLE.disconnect();
    device.onDisconnected();
  }

  // LED integrado: encendido = enlace autenticado.
  digitalWrite(LED_BUILTIN, device.authenticated() ? HIGH : LOW);


  updateBuzzerAlarm();
}
