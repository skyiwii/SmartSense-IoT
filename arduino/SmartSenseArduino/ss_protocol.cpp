// SmartSense IoT - Protocolo seguro SSP v1 (lado dispositivo).
#include "ss_protocol.h"

#include <string.h>

namespace ss {

static const uint8_t LABEL_DEVICE_PROOF[] = {'S', 'S', 'D'};
static const uint8_t LABEL_APP_PROOF[] = {'S', 'S', 'A'};
static const uint8_t LABEL_SESSION_KEYS[] = {'S', 'S', 'K'};
static const uint8_t LABEL_CONFIRM[] = {'S', 'S', 'O', 'K'};
static const char PBKDF2_SALT[] = "SmartSense-IoT-PSK-v1";

static const uint8_t MAX_AUTH_FAILURES = 5;
static const uint32_t LOCKOUT_MILLIS = 30000UL;

int payloadSize(uint8_t type) {
  switch (type) {
    case FT_SENSOR: return 4;
    case FT_STATE: return 3;
    case FT_ACK: return 4;
    case FT_LOG: return 6;
    case FT_LOG_END: return 2;
    case FT_PONG: return 1;
    case FT_SET_MODE: return 1;
    case FT_SET_ACTUATORS: return 1;
    case FT_SET_CONFIG: return 7;
    case FT_SYNC_REQUEST: return 0;
    case FT_PING: return 1;
    case FT_TEST_ACTUATOR: return 2;
    case FT_IDENTIFY: return 1;
    case FT_WIFI_CHUNK: return 7;
    case FT_WIFI_APPLY: return 1;
    case FT_TEST_TEMPERATURE: return 3;
    default: return -1;
  }
}

static bool isAppToDevice(uint8_t type) { return type >= FT_SET_MODE && type <= FT_TEST_TEMPERATURE; }

void deviceIdFromKey(const uint8_t psk[32], char out[13]) {
  static const uint8_t LABEL_DEVICE_ID[] = {'S', 'S', 'I', 'D'};
  static const char* HEX_DIGITS = "0123456789abcdef";
  uint8_t mac[32];
  hmacSha256(psk, 32, LABEL_DEVICE_ID, sizeof(LABEL_DEVICE_ID), nullptr, 0, nullptr, 0, nullptr, 0, mac);
  for (int i = 0; i < 6; i++) {
    out[i * 2] = HEX_DIGITS[mac[i] >> 4];
    out[i * 2 + 1] = HEX_DIGITS[mac[i] & 0x0F];
  }
  out[12] = '\0';
  secureWipe(mac, sizeof(mac));
}

void deviceCloudPassword(const uint8_t psk[32], char out[33]) {
  static const uint8_t LABEL[] = {'S', 'S', 'F', 'B'};
  static const char* HEX_DIGITS = "0123456789abcdef";
  uint8_t mac[32];
  hmacSha256(psk, 32, LABEL, sizeof(LABEL), nullptr, 0, nullptr, 0, nullptr, 0, mac);
  for (int i = 0; i < 16; i++) {
    out[i * 2] = HEX_DIGITS[mac[i] >> 4];
    out[i * 2 + 1] = HEX_DIGITS[mac[i] & 0x0F];
  }
  out[32] = '\0';
  secureWipe(mac, sizeof(mac));
}

void wifiStorageKey(const uint8_t psk[32], uint8_t out[16]) {
  static const uint8_t LABEL[] = {'S', 'S', 'W', 'F'};
  uint8_t mac[32];
  hmacSha256(psk, 32, LABEL, sizeof(LABEL), nullptr, 0, nullptr, 0, nullptr, 0, mac);
  memcpy(out, mac, 16);
  secureWipe(mac, sizeof(mac));
}

void derivePairingKey(const char* pairingCode, uint8_t psk[32]) {
  // La app recorta espacios al inicio y al final: se hace lo mismo aquí.
  const char* start = pairingCode;
  while (*start == ' ' || *start == '\t') start++;
  size_t length = strlen(start);
  while (length > 0 && (start[length - 1] == ' ' || start[length - 1] == '\t')) length--;

  pbkdf2Sha256(reinterpret_cast<const uint8_t*>(start), length,
               reinterpret_cast<const uint8_t*>(PBKDF2_SALT), strlen(PBKDF2_SALT),
               SSP_PBKDF2_ITERATIONS, psk);
}

void DeviceSession::begin(const uint8_t psk[32], RandomFn randomFn) {
  memcpy(psk_, psk, 32);
  random_ = randomFn;
  failures_ = 0;
  locked_ = false;
  reset();
}

void DeviceSession::reset() {
  aes_.clear();
  secureWipe(macKey_, sizeof(macKey_));
  secureWipe(appNonce_, sizeof(appNonce_));
  secureWipe(deviceNonce_, sizeof(deviceNonce_));
  txCounter_ = 0;
  lastRxCounter_ = 0;
  phase_ = WAITING_HELLO;
}

SessionResult DeviceSession::onFrame(const uint8_t* frame, size_t length, uint32_t now) {
  SessionResult r;
  if (length == 0 || length > SSP_MAX_FRAME) return r;
  const uint8_t type = frame[0];

  if (type == FT_HELLO) {
    handleHello(frame, length, now, r);
  } else if (type == FT_PROOF && phase_ == WAITING_PROOF) {
    handleProof(frame, length, now, r);
  } else if (phase_ == ESTABLISHED) {
    handleSecure(frame, length, r);
  } else {
    authFail(AF_NOT_AUTHENTICATED, r);
  }
  return r;
}

void DeviceSession::handleHello(const uint8_t* frame, size_t length, uint32_t now, SessionResult& r) {
  reset();

  if (locked_ && (int32_t)(now - lockedUntil_) < 0) {
    authFail(AF_LOCKED_OUT, r);
    return;
  }
  locked_ = false;

  if (length != 2 + SSP_APP_NONCE) {
    authFail(AF_PROTOCOL_ERROR, r);
    return;
  }
  if (frame[1] != SSP_VERSION) {
    authFail(AF_UNSUPPORTED_VERSION, r);
    return;
  }

  memcpy(appNonce_, frame + 2, SSP_APP_NONCE);
  random_(deviceNonce_, SSP_DEVICE_NONCE);
  phase_ = WAITING_PROOF;

  uint8_t mac[32];
  hmacSha256(psk_, 32, LABEL_DEVICE_PROOF, sizeof(LABEL_DEVICE_PROOF),
             appNonce_, SSP_APP_NONCE, deviceNonce_, SSP_DEVICE_NONCE, nullptr, 0, mac);

  r.kind = SessionResult::REPLY;
  r.reply[0] = FT_CHALLENGE;
  memcpy(r.reply + 1, deviceNonce_, SSP_DEVICE_NONCE);
  memcpy(r.reply + 1 + SSP_DEVICE_NONCE, mac, 8);
  r.replyLength = 1 + SSP_DEVICE_NONCE + 8;
  secureWipe(mac, sizeof(mac));
}

void DeviceSession::handleProof(const uint8_t* frame, size_t length, uint32_t now, SessionResult& r) {
  if (length != 9) {
    reset();
    authFail(AF_PROTOCOL_ERROR, r);
    return;
  }

  uint8_t expected[32];
  hmacSha256(psk_, 32, LABEL_APP_PROOF, sizeof(LABEL_APP_PROOF),
             deviceNonce_, SSP_DEVICE_NONCE, appNonce_, SSP_APP_NONCE, nullptr, 0, expected);
  const bool valid = constantTimeEquals(frame + 1, expected, 8);
  secureWipe(expected, sizeof(expected));

  if (!valid) {
    if (++failures_ >= MAX_AUTH_FAILURES) {
      failures_ = 0;
      locked_ = true;
      lockedUntil_ = now + LOCKOUT_MILLIS;
    }
    reset();
    authFail(AF_BAD_PROOF, r);
    return;
  }
  failures_ = 0;

  // Claves de sesión: Kenc = material[0..16), Kmac = material[16..32).
  uint8_t material[32];
  hmacSha256(psk_, 32, LABEL_SESSION_KEYS, sizeof(LABEL_SESSION_KEYS),
             appNonce_, SSP_APP_NONCE, deviceNonce_, SSP_DEVICE_NONCE, nullptr, 0, material);
  aes_.setKey(material);
  memcpy(macKey_, material + 16, 16);
  secureWipe(material, sizeof(material));

  uint8_t confirmation[32];
  hmacSha256(macKey_, 16, LABEL_CONFIRM, sizeof(LABEL_CONFIRM),
             nullptr, 0, nullptr, 0, nullptr, 0, confirmation);

  txCounter_ = 0;
  lastRxCounter_ = 0;
  phase_ = ESTABLISHED;

  r.kind = SessionResult::AUTHENTICATED;
  r.reply[0] = FT_AUTH_OK;
  memcpy(r.reply + 1, confirmation, 8);
  r.replyLength = 9;
  secureWipe(confirmation, sizeof(confirmation));
}

void DeviceSession::handleSecure(const uint8_t* frame, size_t length, SessionResult& r) {
  if (length < SSP_HEADER + SSP_TAG) return;
  const uint8_t type = frame[0];
  const int expected = payloadSize(type);
  if (expected < 0 || !isAppToDevice(type)) return;
  const size_t payloadLength = length - SSP_HEADER - SSP_TAG;
  if ((int)payloadLength != expected) return;

  // 1) Integridad (encrypt-then-MAC).
  uint8_t tag[SSP_TAG];
  computeTag(SSP_DIR_APP_TO_DEVICE, frame, SSP_HEADER + payloadLength, tag);
  if (!constantTimeEquals(tag, frame + SSP_HEADER + payloadLength, SSP_TAG)) return;

  // 2) Anti-repetición.
  const uint32_t counter = getU32(frame + 1);
  if (counter <= lastRxCounter_) return;
  lastRxCounter_ = counter;

  // 3) Descifrado.
  uint8_t block[16];
  counterBlock(SSP_DIR_APP_TO_DEVICE, type, counter, block);
  aesCtrSingleBlock(aes_, block, frame + SSP_HEADER, r.payload, payloadLength);

  r.kind = SessionResult::COMMAND;
  r.commandType = type;
  r.payloadLength = payloadLength;
  r.counter = counter;
}

size_t DeviceSession::seal(uint8_t type, const uint8_t* payload, size_t payloadLength, uint8_t out[SSP_MAX_FRAME]) {
  if (phase_ != ESTABLISHED) return 0;
  if (payloadSize(type) != (int)payloadLength) return 0;
  if (txCounter_ == 0xFFFFFFFFUL) return 0;

  const uint32_t counter = ++txCounter_;
  out[0] = type;
  putU32(out + 1, counter);

  uint8_t block[16];
  counterBlock(SSP_DIR_DEVICE_TO_APP, type, counter, block);
  aesCtrSingleBlock(aes_, block, payload, out + SSP_HEADER, payloadLength);

  computeTag(SSP_DIR_DEVICE_TO_APP, out, SSP_HEADER + payloadLength, out + SSP_HEADER + payloadLength);
  return SSP_HEADER + payloadLength + SSP_TAG;
}

void DeviceSession::authFail(uint8_t reason, SessionResult& r) {
  r.kind = SessionResult::REPLY;
  r.reply[0] = FT_AUTH_FAIL;
  r.reply[1] = reason;
  r.replyLength = 2;
}

void DeviceSession::computeTag(uint8_t direction, const uint8_t* data, size_t length, uint8_t tag[SSP_TAG]) {
  uint8_t mac[32];
  hmacSha256(macKey_, 16, &direction, 1, data, length, nullptr, 0, nullptr, 0, mac);
  memcpy(tag, mac, SSP_TAG);
  secureWipe(mac, sizeof(mac));
}

void DeviceSession::counterBlock(uint8_t direction, uint8_t type, uint32_t counter, uint8_t block[16]) {
  memset(block, 0, 16);
  block[0] = direction;
  block[1] = type;
  putU32(block + 12, counter);
}

}  // namespace ss
