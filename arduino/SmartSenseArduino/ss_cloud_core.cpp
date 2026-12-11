// SmartSense IoT - Lógica de nube independiente del hardware.
#include "ss_cloud_core.h"

#include <stdio.h>
#include <string.h>

namespace ss {
namespace cloud {

void SampleQueue::push(uint32_t takenMillis, const Readings& r) {
  if (count_ == QUEUE_CAPACITY) {
    start_ = static_cast<uint8_t>((start_ + 1) % QUEUE_CAPACITY);
    count_--;
  }
  QueuedSample& slot = items_[(start_ + count_) % QUEUE_CAPACITY];
  slot.takenMillis = takenMillis;
  slot.readings = r;
  count_++;
}

void SampleQueue::dropFront(uint8_t n) {
  if (n >= count_) {
    clear();
    return;
  }
  start_ = static_cast<uint8_t>((start_ + n) % QUEUE_CAPACITY);
  count_ = static_cast<uint8_t>(count_ - n);
}

uint64_t toEpochMillis(uint32_t takenMillis, uint32_t referenceEpochSeconds, uint32_t referenceMillis) {
  // Diferencia con signo: funciona aunque millis() haya dado la vuelta (cada ~49 días).
  const int32_t delta = static_cast<int32_t>(takenMillis - referenceMillis);
  const int64_t epoch = static_cast<int64_t>(referenceEpochSeconds) * 1000LL + delta;
  return epoch < 0 ? 0 : static_cast<uint64_t>(epoch);
}

uint32_t retryDelayMs(uint8_t failures) {
  if (failures == 0) return 0;
  uint32_t delay = 30000UL;
  for (uint8_t i = 1; i < failures && delay < 600000UL; i++) delay *= 2;
  return delay > 600000UL ? 600000UL : delay;
}

void deviceEmail(const char* deviceId, char* out, size_t capacity) {
  snprintf(out, capacity, "%s@dispositivos.smartsense-iot.cl", deviceId);
}

size_t buildSignInBody(char* out, size_t capacity, const char* email, const char* password) {
  const int n = snprintf(out, capacity, "{\"email\":\"%s\",\"password\":\"%s\",\"returnSecureToken\":true}",
                         email, password);
  return (n > 0 && static_cast<size_t>(n) < capacity) ? static_cast<size_t>(n) : 0;
}

// --------------------------------------------------------------- JSON de Firestore

namespace {

struct Writer {
  char* out;
  size_t capacity;
  size_t length;
  bool overflow;

  void append(const char* text) {
    const size_t n = strlen(text);
    if (length + n >= capacity) {
      overflow = true;
      return;
    }
    memcpy(out + length, text, n);
    length += n;
    out[length] = '\0';
  }

  // Entero sin signo de 64 bits (printf de "%lld" no está disponible en todas las placas).
  void appendU64(uint64_t value) {
    char buffer[24];
    int i = sizeof(buffer) - 1;
    buffer[i] = '\0';
    do {
      buffer[--i] = static_cast<char>('0' + value % 10);
      value /= 10;
    } while (value > 0 && i > 0);
    append(buffer + i);
  }
};

void appendDecimal(Writer& w, int value, int divisor) {
  // Número con un decimal sin usar printf de coma flotante (no siempre disponible).
  char buffer[24];
  const bool negative = value < 0;
  const int absolute = negative ? -value : value;
  if (divisor == 10) {
    snprintf(buffer, sizeof(buffer), "%s%d.%d", negative ? "-" : "", absolute / 10, absolute % 10);
  } else {
    snprintf(buffer, sizeof(buffer), "%s%d", negative ? "-" : "", absolute);
  }
  w.append(buffer);
}

void appendReadingFields(Writer& w, const Readings& r, uint64_t epochMs, bool fromDevice) {
  w.append("\"timestamp\":{\"integerValue\":\"");
  w.appendU64(epochMs);
  w.append("\"},\"origen\":{\"stringValue\":\"");
  w.append(fromDevice ? "dispositivo" : "app");
  w.append("\"}");
  if (r.temperatureTenths != TEMP_UNAVAILABLE) {
    w.append(",\"temperature\":{\"doubleValue\":");
    appendDecimal(w, r.temperatureTenths, 10);
    w.append("}");
  }
  if (r.humidity != PERCENT_UNAVAILABLE) {
    w.append(",\"humidity\":{\"doubleValue\":");
    appendDecimal(w, r.humidity, 1);
    w.append("}");
  }
  if (r.luminosity != PERCENT_UNAVAILABLE) {
    w.append(",\"luminosity\":{\"doubleValue\":");
    appendDecimal(w, r.luminosity, 1);
    w.append("}");
  }
}

void appendDocumentName(Writer& w, const char* projectId, const char* deviceId) {
  w.append("projects/");
  w.append(projectId);
  w.append("/databases/(default)/documents/telemetria/");
  w.append(deviceId);
}

}  // namespace

size_t buildCommitBody(char* out, size_t capacity, const char* projectId, const char* deviceId,
                       const SampleQueue& queue, uint8_t first, uint8_t count,
                       uint32_t referenceEpochSeconds, uint32_t referenceMillis,
                       bool includeCurrent, const Readings& current, uint32_t currentMillis,
                       uint8_t actuators, uint8_t mode) {
  if (capacity == 0) return 0;
  Writer w{out, capacity, 0, false};
  out[0] = '\0';
  w.append("{\"writes\":[");
  bool firstWrite = true;

  for (uint8_t i = 0; i < count && first + i < queue.count(); i++) {
    const QueuedSample& s = queue.at(static_cast<uint8_t>(first + i));
    if (!s.readings.hasAny()) continue;
    const uint64_t epochMs = toEpochMillis(s.takenMillis, referenceEpochSeconds, referenceMillis);
    if (!firstWrite) w.append(",");
    firstWrite = false;
    w.append("{\"update\":{\"name\":\"");
    appendDocumentName(w, projectId, deviceId);
    w.append("/lecturas/");
    w.appendU64(epochMs / BUCKET_MS);
    w.append("\",\"fields\":{");
    appendReadingFields(w, s.readings, epochMs, true);
    w.append("}}}");
  }

  if (includeCurrent && current.hasAny()) {
    if (!firstWrite) w.append(",");
    firstWrite = false;
    const uint64_t epochMs = toEpochMillis(currentMillis, referenceEpochSeconds, referenceMillis);
    static const char* MODES[] = {"AUTO", "MANUAL", "TEST"};
    w.append("{\"update\":{\"name\":\"");
    appendDocumentName(w, projectId, deviceId);
    w.append("/estado/actual\",\"fields\":{");
    appendReadingFields(w, current, epochMs, true);
    w.append(",\"greenLedOn\":{\"booleanValue\":");
    w.append((actuators & ACT_GREEN) ? "true" : "false");
    w.append("},\"redLedOn\":{\"booleanValue\":");
    w.append((actuators & ACT_RED) ? "true" : "false");
    w.append("},\"buzzerOn\":{\"booleanValue\":");
    w.append((actuators & ACT_BUZZER) ? "true" : "false");
    w.append("},\"mode\":{\"stringValue\":\"");
    w.append(MODES[mode <= 2 ? mode : 0]);
    w.append("\"}}}}");
  }

  w.append("]}");
  if (w.overflow || firstWrite) return 0;
  return w.length;
}

bool jsonString(const char* json, const char* key, char* out, size_t capacity) {
  if (capacity == 0) return false;
  char pattern[48];
  snprintf(pattern, sizeof(pattern), "\"%s\"", key);
  const char* p = strstr(json, pattern);
  if (!p) return false;
  p += strlen(pattern);
  while (*p == ' ' || *p == ':' || *p == '\t' || *p == '\r' || *p == '\n') p++;
  if (*p != '"') return false;
  p++;
  size_t n = 0;
  while (*p && *p != '"') {
    if (n + 1 >= capacity) return false;
    out[n++] = *p++;
  }
  out[n] = '\0';
  return *p == '"';
}

int httpStatus(const char* response) {
  if (strncmp(response, "HTTP/1.", 7) != 0) return -1;
  const char* space = strchr(response, ' ');
  if (!space) return -1;
  int code = 0;
  for (int i = 1; i <= 3; i++) {
    const char c = space[i];
    if (c < '0' || c > '9') return -1;
    code = code * 10 + (c - '0');
  }
  return code;
}

}  // namespace cloud
}  // namespace ss
