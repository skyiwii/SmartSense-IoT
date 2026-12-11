// SmartSense IoT - Lógica de nube independiente del hardware (probada en el PC).
// Cola de mediciones sin conexión, conversión de tiempo, espera exponencial y
// construcción de las peticiones REST de Firebase (Auth + Firestore).
#pragma once

#include <stddef.h>
#include <stdint.h>

#include "ss_device.h"

namespace ss {
namespace cloud {

// Cada cuánto se guarda una medición para la nube. Debe coincidir con la app
// (MeasurementSyncManager.HISTORY_INTERVAL_MILLIS): ambos usan el mismo "bucket"
// como ID del documento, así que una medición nunca se duplica.
static const uint32_t SAMPLE_INTERVAL_MS = 300000UL;  // 5 minutos
static const uint64_t BUCKET_MS = 300000ULL;
static const uint8_t QUEUE_CAPACITY = 48;             // 4 horas sin internet
static const uint8_t BATCH_SIZE = 8;                  // escrituras por petición

struct QueuedSample {
  uint32_t takenMillis;
  Readings readings;
};

// Cola circular: si se llena, se descarta la medición más antigua.
class SampleQueue {
 public:
  void push(uint32_t takenMillis, const Readings& r);
  uint8_t count() const { return count_; }
  const QueuedSample& at(uint8_t i) const { return items_[(start_ + i) % QUEUE_CAPACITY]; }
  void dropFront(uint8_t n);
  void clear() { start_ = 0; count_ = 0; }

 private:
  QueuedSample items_[QUEUE_CAPACITY];
  uint8_t start_ = 0;
  uint8_t count_ = 0;
};

// Convierte el millis() de una medición a hora real, usando una referencia NTP.
uint64_t toEpochMillis(uint32_t takenMillis, uint32_t referenceEpochSeconds, uint32_t referenceMillis);

// Espera antes de reintentar tras [failures] fallos seguidos: 30 s, 60 s, 120 s... máx. 10 min.
uint32_t retryDelayMs(uint8_t failures);

// Correo de la cuenta de nube del dispositivo: "<deviceId>@dispositivos.smartsense-iot.cl".
void deviceEmail(const char* deviceId, char* out, size_t capacity);

// Cuerpo JSON para iniciar sesión en Firebase Auth (signInWithPassword).
size_t buildSignInBody(char* out, size_t capacity, const char* email, const char* password);

// Cuerpo JSON de un "commit" de Firestore con hasta BATCH_SIZE lecturas desde [first]
// y, si includeCurrent, el documento estado/actual. Devuelve 0 si no cabe.
size_t buildCommitBody(char* out, size_t capacity, const char* projectId, const char* deviceId,
                       const SampleQueue& queue, uint8_t first, uint8_t count,
                       uint32_t referenceEpochSeconds, uint32_t referenceMillis,
                       bool includeCurrent, const Readings& current, uint32_t currentMillis,
                       uint8_t actuators, uint8_t mode);

// Extrae un valor de texto de una respuesta JSON simple ("clave": "valor").
bool jsonString(const char* json, const char* key, char* out, size_t capacity);

// Extrae el código HTTP de "HTTP/1.x NNN ...". Devuelve -1 si no es válido.
int httpStatus(const char* response);

}  // namespace cloud
}  // namespace ss
