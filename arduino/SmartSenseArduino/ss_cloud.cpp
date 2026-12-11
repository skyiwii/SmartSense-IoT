// SmartSense IoT - Envío directo a Firebase por WiFi (Arduino UNO R4 WiFi).
// Solo se compila en la placa: usa la biblioteca WiFiS3 incluida en el core UNO R4.
#if defined(ARDUINO)

#include "ss_cloud.h"

#include <Arduino.h>
#include <WiFiS3.h>
#include <string.h>

#include "ss_crypto.h"
#include "ss_protocol.h"

namespace ss {
namespace cloud {

namespace {
const char* AUTH_HOST = "identitytoolkit.googleapis.com";
const char* FIRESTORE_HOST = "firestore.googleapis.com";
const uint32_t WIFI_TIMEOUT_MS = 12000UL;
const uint32_t HTTP_TIMEOUT_MS = 15000UL;
const uint32_t TOKEN_LIFETIME_MS = 50UL * 60UL * 1000UL;  // los tokens duran 60 min; se renuevan a los 50

// Memoria compartida para peticiones y respuestas (evita fragmentar el heap).
char requestBuffer[3600];
char responseBuffer[4096];
}  // namespace

void Uploader::begin(const char* apiKey, const char* projectId, const char* deviceId, const uint8_t psk[32]) {
  apiKey_ = apiKey;
  projectId_ = projectId;
  strncpy(deviceId_, deviceId, sizeof(deviceId_) - 1);
  deviceEmail(deviceId_, email_, sizeof(email_));
  deviceCloudPassword(psk, password_);
}

void Uploader::setCredentials(const char* ssid, const char* password) {
  strncpy(ssid_, ssid, sizeof(ssid_) - 1);
  ssid_[sizeof(ssid_) - 1] = '\0';
  strncpy(wifiPassword_, password, sizeof(wifiPassword_) - 1);
  wifiPassword_[sizeof(wifiPassword_) - 1] = '\0';
  failures_ = 0;
  nextWindowAt_ = millis() + 5000UL;
}

void Uploader::clearCredentials() {
  secureWipe(ssid_, sizeof(ssid_));
  secureWipe(wifiPassword_, sizeof(wifiPassword_));
  lastOk_ = false;
}

bool Uploader::due(uint32_t now, bool bluetoothBusy) const {
  if (!configured() || bluetoothBusy) return false;
  return static_cast<int32_t>(now - nextWindowAt_) >= 0;
}

uint8_t Uploader::flags() const {
  uint8_t f = 0;
  if (configured()) f |= CLOUD_WIFI_CONFIGURED;
  if (configured() && lastOk_) f |= CLOUD_SYNC_OK;
  if (configured() && failures_ > 0) f |= CLOUD_ERROR;
  return f;
}

WindowResult Uploader::runWindow(uint32_t now, const Readings& current, uint8_t actuators, uint8_t mode) {
  WindowResult result = WINDOW_OK;

  if (!connectWifi()) {
    result = WINDOW_NO_WIFI;
  } else if (!obtainTime()) {
    result = WINDOW_NO_TIME;
  } else if (!authenticate()) {
    result = WINDOW_AUTH_FAILED;
  } else if (!upload(current, actuators, mode)) {
    result = WINDOW_UPLOAD_FAILED;
  }

  WiFi.disconnect();
  WiFi.end();  // libera la radio para volver a Bluetooth
  scheduleNext(millis(), result == WINDOW_OK);
  (void)now;
  return result;
}

void Uploader::scheduleNext(uint32_t now, bool success) {
  lastOk_ = success;
  if (success) {
    failures_ = 0;
    nextWindowAt_ = now + SAMPLE_INTERVAL_MS;
  } else {
    if (failures_ < 250) failures_++;
    nextWindowAt_ = now + retryDelayMs(failures_);  // reintento permanente con espera creciente
  }
}

bool Uploader::connectWifi() {
  WiFi.setTimeout(WIFI_TIMEOUT_MS);
  return WiFi.begin(ssid_, wifiPassword_[0] ? wifiPassword_ : nullptr) == WL_CONNECTED;
}

bool Uploader::obtainTime() {
  // La hora real (NTP) la entrega el módulo WiFi; puede tardar unos segundos tras conectar.
  const uint32_t start = millis();
  while (millis() - start < 10000UL) {
    const unsigned long epoch = WiFi.getTime();
    if (epoch > 1700000000UL) {
      referenceEpoch_ = static_cast<uint32_t>(epoch);
      referenceMillis_ = millis();
      hasTime_ = true;
      return true;
    }
    delay(500);
  }
  return hasTime_;  // si ya se tenía hora de una ventana anterior, sigue siendo válida
}

bool Uploader::authenticate() {
  if (hasToken_ && millis() - tokenObtainedAt_ < TOKEN_LIFETIME_MS) return true;

  if (buildSignInBody(requestBuffer, sizeof(requestBuffer), email_, password_) == 0) return false;
  char path[160];
  snprintf(path, sizeof(path), "/v1/accounts:signInWithPassword?key=%s", apiKey_);
  const int status = post(AUTH_HOST, path, requestBuffer, false);
  secureWipe(requestBuffer, sizeof(requestBuffer));  // contenía la contraseña

  const bool ok = status == 200 && jsonString(responseBuffer, "idToken", idToken_, sizeof(idToken_));
  secureWipe(responseBuffer, sizeof(responseBuffer));
  hasToken_ = ok;
  if (ok) tokenObtainedAt_ = millis();
  return ok;
}

bool Uploader::upload(const Readings& current, uint8_t actuators, uint8_t mode) {
  char path[128];
  snprintf(path, sizeof(path), "/v1/projects/%s/databases/(default)/documents:commit", projectId_);

  bool first = true;
  do {
    const uint8_t batch = queue_.count() < BATCH_SIZE ? queue_.count() : BATCH_SIZE;
    const size_t length = buildCommitBody(requestBuffer, sizeof(requestBuffer), projectId_, deviceId_, queue_,
                                          0, batch, referenceEpoch_, referenceMillis_,
                                          first, current, millis(), actuators, mode);
    if (length == 0) {
      queue_.dropFront(batch);  // nada válido que enviar en este lote
    } else {
      const int status = post(FIRESTORE_HOST, path, requestBuffer, true);
      if (status == 401 || status == 403) hasToken_ = false;  // token vencido o sin permiso
      if (status != 200) return false;
      queue_.dropFront(batch);  // solo se borra lo confirmado por Firestore
    }
    first = false;
  } while (queue_.count() > 0);
  return true;
}

int Uploader::post(const char* host, const char* path, const char* body, bool withToken) {
  WiFiSSLClient client;  // TLS con los certificados raíz del módulo WiFi
  if (!client.connect(host, 443)) return -1;

  // HTTP/1.0: el servidor responde sin "chunked" y cierra la conexión al terminar.
  client.print("POST ");
  client.print(path);
  client.print(" HTTP/1.0\r\nHost: ");
  client.print(host);
  client.print("\r\nContent-Type: application/json\r\n");
  if (withToken) {
    client.print("Authorization: Bearer ");
    client.print(idToken_);
    client.print("\r\n");
  }
  client.print("Content-Length: ");
  client.print(strlen(body));
  client.print("\r\nConnection: close\r\n\r\n");
  client.print(body);

  size_t received = 0;
  const uint32_t start = millis();
  while (millis() - start < HTTP_TIMEOUT_MS) {
    while (client.available() && received + 1 < sizeof(responseBuffer)) {
      responseBuffer[received++] = static_cast<char>(client.read());
    }
    if (!client.connected() && !client.available()) break;
    if (received + 1 >= sizeof(responseBuffer)) break;
    delay(5);
  }
  responseBuffer[received] = '\0';
  client.stop();
  return httpStatus(responseBuffer);
}

}  // namespace cloud
}  // namespace ss

#endif  // ARDUINO
