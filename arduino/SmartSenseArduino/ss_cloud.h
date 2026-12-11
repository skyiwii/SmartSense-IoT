// SmartSense IoT - Envío directo a Firebase por WiFi (solo Arduino UNO R4 WiFi).
//
// El UNO R4 WiFi comparte la radio (ESP32-S3) entre Bluetooth y WiFi y no puede usar
// ambos a la vez. Por eso se trabaja por TURNOS:
//   - Con la app conectada por Bluetooth, la app sube los datos a Firebase.
//   - Sin la app, cada 5 minutos se abre una "ventana WiFi" breve: se pausa el anuncio
//     Bluetooth, se conecta a la red, se suben las mediciones pendientes y se vuelve a
//     Bluetooth. Si algo falla se reintenta siempre, con espera creciente (máx. 10 min).
#pragma once

#include <stddef.h>
#include <stdint.h>

#include "ss_cloud_core.h"
#include "ss_device.h"

namespace ss {
namespace cloud {

enum WindowResult : uint8_t {
  WINDOW_OK = 0,
  WINDOW_NO_WIFI,      // no se pudo conectar a la red
  WINDOW_NO_TIME,      // sin hora de internet (NTP)
  WINDOW_AUTH_FAILED,  // la cuenta del dispositivo no existe o fue rechazada
  WINDOW_UPLOAD_FAILED
};

class Uploader {
 public:
  // apiKey y projectId son los identificadores públicos del proyecto Firebase.
  void begin(const char* apiKey, const char* projectId, const char* deviceId, const uint8_t psk[32]);

  void setCredentials(const char* ssid, const char* password);
  void clearCredentials();
  bool configured() const { return ssid_[0] != '\0'; }

  // Guarda una medición para la nube (el sketch la llama cada SAMPLE_INTERVAL_MS).
  void record(uint32_t nowMillis, const Readings& r) { queue_.push(nowMillis, r); }
  uint8_t pending() const { return queue_.count(); }

  // ¿Corresponde abrir una ventana WiFi ahora?
  bool due(uint32_t nowMillis, bool bluetoothBusy) const;

  // Ejecuta la ventana completa (bloquea unos segundos). Devuelve el resultado.
  WindowResult runWindow(uint32_t nowMillis, const Readings& current, uint8_t actuators, uint8_t mode);

  // Bits CloudFlag para informar a la app.
  uint8_t flags() const;

 private:
  bool connectWifi();
  bool obtainTime();
  bool authenticate();
  bool upload(const Readings& current, uint8_t actuators, uint8_t mode);
  int post(const char* host, const char* path, const char* body, bool withToken);
  void scheduleNext(uint32_t nowMillis, bool success);

  const char* apiKey_ = "";
  const char* projectId_ = "";
  char deviceId_[13] = {0};
  char email_[64] = {0};
  char password_[33] = {0};
  char ssid_[33] = {0};
  char wifiPassword_[64] = {0};

  char idToken_[1400] = {0};
  uint32_t tokenObtainedAt_ = 0;
  bool hasToken_ = false;

  uint32_t referenceEpoch_ = 0;
  uint32_t referenceMillis_ = 0;
  bool hasTime_ = false;

  SampleQueue queue_;
  uint32_t nextWindowAt_ = 20000UL;  // primera ventana 20 s después de encender
  uint8_t failures_ = 0;
  bool lastOk_ = false;
};

}  // namespace cloud
}  // namespace ss
