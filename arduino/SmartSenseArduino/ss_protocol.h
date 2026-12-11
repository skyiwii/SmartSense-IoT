// SmartSense IoT - Protocolo seguro SSP v1 (lado dispositivo).
// Especificación: docs/PROTOCOLO_BLE.md. Debe mantenerse idéntico a
// app/.../data/bluetooth/protocol/ (Kotlin).
#pragma once

#include <stddef.h>
#include <stdint.h>

#include "ss_crypto.h"

namespace ss {

// ---- Constantes ----
static const uint8_t SSP_VERSION = 0x01;
static const size_t SSP_MAX_FRAME = 20;
static const size_t SSP_HEADER = 5;  // tipo + contador
static const size_t SSP_TAG = 8;
static const size_t SSP_APP_NONCE = 16;
static const size_t SSP_DEVICE_NONCE = 8;
static const uint8_t SSP_DIR_APP_TO_DEVICE = 0x41;
static const uint8_t SSP_DIR_DEVICE_TO_APP = 0x44;
static const uint32_t SSP_PBKDF2_ITERATIONS = 10000;

// ---- Tipos de trama ----
enum FrameType : uint8_t {
  FT_HELLO = 0xA0,
  FT_CHALLENGE = 0xA1,
  FT_PROOF = 0xA2,
  FT_AUTH_OK = 0xA3,
  FT_AUTH_FAIL = 0xAF,

  FT_SENSOR = 0x01,
  FT_STATE = 0x02,
  FT_ACK = 0x03,
  FT_LOG = 0x04,
  FT_LOG_END = 0x05,
  FT_PONG = 0x07,

  FT_SET_MODE = 0x10,
  FT_SET_ACTUATORS = 0x11,
  FT_SET_CONFIG = 0x12,
  FT_SYNC_REQUEST = 0x13,
  FT_PING = 0x14,
  FT_TEST_ACTUATOR = 0x15,
  FT_IDENTIFY = 0x16,         // parpadeo + pitido para reconocer el dispositivo físico
  FT_WIFI_CHUNK = 0x17,       // fragmento cifrado de las credenciales WiFi
  FT_WIFI_APPLY = 0x18,       // aplica (o borra, si largo = 0) las credenciales WiFi
  FT_TEST_TEMPERATURE = 0x19  // diagnóstico: aplica las reglas con una temperatura de prueba
};

enum AuthFail : uint8_t {
  AF_UNSUPPORTED_VERSION = 1,
  AF_BAD_PROOF = 2,
  AF_LOCKED_OUT = 3,
  AF_NOT_AUTHENTICATED = 4,
  AF_PROTOCOL_ERROR = 5
};

enum AckResult : uint8_t {
  ACK_OK = 0,
  ACK_INVALID = 1,
  ACK_NOT_ALLOWED_IN_MODE = 2,
  ACK_BAD_VALUE = 3
};

// Largo exacto del contenido de cada tipo cifrado; -1 si el tipo no existe.
int payloadSize(uint8_t type);

// Deriva la PSK desde el código de emparejamiento (PBKDF2, igual que la app).
void derivePairingKey(const char* pairingCode, uint8_t psk[32]);

// ID seudónimo del dispositivo (12 caracteres hex), igual que SspHandshake.deviceIdFor en la app.
// El nombre BLE es "SmartSense-" + los 4 primeros en mayúscula.
void deviceIdFromKey(const uint8_t psk[32], char out[13]);

// Contraseña de la cuenta de nube del dispositivo (32 caracteres hex), igual que
// SspHandshake.deviceCloudPassword en la app. La cuenta la crea la app al vincular.
void deviceCloudPassword(const uint8_t psk[32], char out[33]);

// Clave para cifrar las credenciales WiFi guardadas en la EEPROM.
void wifiStorageKey(const uint8_t psk[32], uint8_t out[16]);

// Resultado de procesar una trama recibida.
struct SessionResult {
  enum Kind : uint8_t { NONE, REPLY, AUTHENTICATED, COMMAND, INVALID_COMMAND } kind = NONE;
  uint8_t reply[SSP_MAX_FRAME];
  size_t replyLength = 0;
  uint8_t commandType = 0;
  uint8_t payload[8];
  size_t payloadLength = 0;
  uint32_t counter = 0;
};

// Sesión segura del dispositivo: handshake + canal cifrado.
class DeviceSession {
 public:
  // randomBytes: fuente de aleatoriedad de la plataforma.
  typedef void (*RandomFn)(uint8_t* out, size_t length);

  void begin(const uint8_t psk[32], RandomFn randomFn);
  void reset();  // al desconectar: borra claves de sesión
  bool established() const { return phase_ == ESTABLISHED; }

  SessionResult onFrame(const uint8_t* frame, size_t length, uint32_t nowMillis);

  // Cifra un mensaje. Devuelve el largo de la trama o 0 si no hay sesión.
  size_t seal(uint8_t type, const uint8_t* payload, size_t payloadLength, uint8_t out[SSP_MAX_FRAME]);

 private:
  enum Phase : uint8_t { WAITING_HELLO, WAITING_PROOF, ESTABLISHED };

  void handleHello(const uint8_t* frame, size_t length, uint32_t now, SessionResult& r);
  void handleProof(const uint8_t* frame, size_t length, uint32_t now, SessionResult& r);
  void handleSecure(const uint8_t* frame, size_t length, SessionResult& r);
  void authFail(uint8_t reason, SessionResult& r);
  void computeTag(uint8_t direction, const uint8_t* data, size_t length, uint8_t tag[SSP_TAG]);
  static void counterBlock(uint8_t direction, uint8_t type, uint32_t counter, uint8_t block[16]);

  uint8_t psk_[32];
  RandomFn random_ = nullptr;
  Phase phase_ = WAITING_HELLO;
  uint8_t appNonce_[SSP_APP_NONCE];
  uint8_t deviceNonce_[SSP_DEVICE_NONCE];
  Aes128 aes_;
  uint8_t macKey_[16];
  uint32_t txCounter_ = 0;
  uint32_t lastRxCounter_ = 0;

  // Bloqueo por intentos fallidos (fuerza bruta).
  uint8_t failures_ = 0;
  uint32_t lockedUntil_ = 0;
  bool locked_ = false;
};

// ---- Utilidades de codificación (big-endian) ----
inline void putU16(uint8_t* b, uint16_t v) { b[0] = (uint8_t)(v >> 8); b[1] = (uint8_t)v; }
inline uint16_t getU16(const uint8_t* b) { return (uint16_t)((b[0] << 8) | b[1]); }
inline void putU32(uint8_t* b, uint32_t v) {
  b[0] = (uint8_t)(v >> 24); b[1] = (uint8_t)(v >> 16); b[2] = (uint8_t)(v >> 8); b[3] = (uint8_t)v;
}
inline uint32_t getU32(const uint8_t* b) {
  return ((uint32_t)b[0] << 24) | ((uint32_t)b[1] << 16) | ((uint32_t)b[2] << 8) | (uint32_t)b[3];
}

}  // namespace ss
