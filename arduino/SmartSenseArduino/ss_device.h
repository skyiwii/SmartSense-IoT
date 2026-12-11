// SmartSense IoT - Lógica del dispositivo (modos, reglas, búfer offline, contingencia).
// Independiente del hardware: el sketch .ino aporta sensores, actuadores y BLE.
// La app lo replica en app/src/test/.../fakes/SimulatedDevice.kt para sus pruebas.
#pragma once

#include <stddef.h>
#include <stdint.h>

#include "ss_protocol.h"

namespace ss {

enum Mode : uint8_t { MODE_AUTO = 0, MODE_MANUAL = 1, MODE_TEST = 2 };

enum ActuatorBit : uint8_t { ACT_GREEN = 0x01, ACT_RED = 0x02, ACT_BUZZER = 0x04 };

// Valores reservados: sensor no disponible.
static const int16_t TEMP_UNAVAILABLE = 0x7FFF;
static const uint8_t PERCENT_UNAVAILABLE = 0xFF;

struct Readings {
  int16_t temperatureTenths = TEMP_UNAVAILABLE;  // décimas de °C
  uint8_t humidity = PERCENT_UNAVAILABLE;        // %
  uint8_t luminosity = PERCENT_UNAVAILABLE;      // %

  bool hasAny() const {
    return temperatureTenths != TEMP_UNAVAILABLE || humidity != PERCENT_UNAVAILABLE ||
           luminosity != PERCENT_UNAVAILABLE;
  }
};

struct Config {
  int16_t warningTenths = 300;   // 30.0 °C
  int16_t criticalTenths = 350;  // 35.0 °C
  uint8_t humidityThreshold = 70;
  uint8_t luminosityThreshold = 20;
  uint8_t enabledBits = ACT_GREEN | ACT_RED | ACT_BUZZER;

  bool isValid() const {
    return warningTenths >= -400 && warningTenths <= 1250 && criticalTenths >= -400 &&
           criticalTenths <= 1250 && criticalTenths > warningTenths && humidityThreshold <= 100 &&
           luminosityThreshold <= 100 && (enabledBits & 0xF8) == 0;
  }
};

// Funciones que aporta la plataforma (Arduino real o emulador de pruebas).
struct Platform {
  uint32_t (*millis)();
  void (*randomBytes)(uint8_t* out, size_t length);
  // Envía una trama por la característica TX (notificación BLE).
  void (*notify)(const uint8_t* frame, size_t length);
  // Aplica físicamente el estado de los actuadores.
  void (*applyActuators)(uint8_t bits);
  // Guarda la configuración en memoria no volátil (puede ser nullptr).
  void (*saveConfig)(const Config& config);
  // Guarda (o borra, si length = 0) las credenciales WiFi recibidas por BLE.
  // Formato: [largoSSID][SSID][largoClave][clave]. Devuelve false si no se pudo.
  bool (*saveWifi)(const uint8_t* blob, size_t length);
};

// Indicadores del estado de la nube que informa el sketch (bits del byte "flags" de STATE).
enum CloudFlag : uint8_t {
  CLOUD_WIFI_CONFIGURED = 0x08,
  CLOUD_SYNC_OK = 0x10,
  CLOUD_ERROR = 0x20
};
static const uint8_t FLAG_TEST_TEMPERATURE = 0x40;

class Device {
 public:
  static const uint32_t FAIL_SAFE_DELAY_MS = 10000UL;
  static const uint32_t BUFFER_INTERVAL_MS = 60000UL;
  static const uint8_t BUFFER_CAPACITY = 120;  // 2 horas a 1 muestra por minuto
  static const uint8_t WIFI_BLOB_MAX = 102;    // 1 + 32 + 1 + 63 (+ relleno del último fragmento)
  static const uint8_t TEST_TEMPERATURE_MAX_S = 30;

  void begin(const uint8_t psk[32], const Platform& platform, const Config& storedConfig);

  // Eventos de transporte BLE
  void onConnected();
  void onDisconnected();
  void onFrame(const uint8_t* frame, size_t length);

  // Nueva lectura de sensores (el sketch decide la frecuencia).
  void onReadings(const Readings& readings, bool forceNotify);

  // Llamar en cada loop(): fin de pruebas, contingencia, timeouts.
  void tick();

  bool authenticated() const { return session_.established(); }
  bool connected() const { return connected_; }
  Mode mode() const { return mode_; }
  uint8_t actuators() const { return actuators_; }
  const Config& config() const { return config_; }
  uint8_t bufferedCount() const { return bufferCount_; }
  bool failSafeActive() const { return failSafe_; }
  bool identifying() const { return identifying_; }
  bool testTemperatureActive() const { return testTempActive_; }
  // Lecturas REALES de los sensores (nunca incluyen la temperatura de prueba).
  const Readings& realReadings() const { return readings_; }

  // El sketch informa el estado de WiFi/nube (CloudFlag); se envía a la app en STATE.
  void setCloudFlags(uint8_t flags);
  uint32_t connectedAt() const { return connectedAt_; }

 private:
  void handleCommand(const SessionResult& r);
  bool applyAutomation();
  void setActuators(uint8_t bits);
  void sendState();
  void sendAck(uint8_t type, uint8_t result, uint32_t counter);
  void sendSensor();
  void send(uint8_t type, const uint8_t* payload, size_t length);
  void bufferIfDue();
  Readings effectiveReadings() const;
  void handleWifiChunk(const SessionResult& r);
  void handleWifiApply(const SessionResult& r);
  void clearWifiBlob();

  DeviceSession session_;
  Platform platform_;
  Config config_;
  Readings readings_;
  Mode mode_ = MODE_AUTO;
  uint8_t actuators_ = 0;
  bool failSafe_ = false;
  bool connected_ = false;
  uint32_t connectedAt_ = 0;
  uint32_t disconnectedAt_ = 0;
  bool wasEverConnected_ = false;

  // Identificación física (parpadeo verde/rojo + pitido inicial).
  bool identifying_ = false;
  uint32_t identifyEndsAt_ = 0;
  uint32_t identifyLastToggle_ = 0;
  bool identifyPhase_ = false;

  // Diagnóstico de temperatura (solo en modo PRUEBA).
  bool testTempActive_ = false;
  int16_t testTempTenths_ = 0;
  uint32_t testTempEndsAt_ = 0;

  // Credenciales WiFi en tránsito (llegan cifradas por BLE en fragmentos de 6 bytes).
  uint8_t wifiBlob_[WIFI_BLOB_MAX];
  uint32_t wifiChunks_ = 0;

  uint8_t cloudFlags_ = 0;

  uint32_t testEndsAt_[3] = {0, 0, 0};
  bool testActive_[3] = {false, false, false};

  struct Sample {
    uint32_t takenAt;
    Readings readings;
  };
  Sample buffer_[BUFFER_CAPACITY];
  uint8_t bufferStart_ = 0;
  uint8_t bufferCount_ = 0;
  uint32_t lastBufferedAt_ = 0;
  bool bufferedOnce_ = false;
};

// Reglas del modo automático (idénticas a AutomationRules.kt).
// Devuelve false si no hay mediciones válidas (se conserva el estado anterior).
bool evaluateRules(const Readings& r, const Config& c, uint8_t& outBits);

}  // namespace ss
