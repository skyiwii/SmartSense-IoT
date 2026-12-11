// SmartSense IoT - Lógica del dispositivo.
#include "ss_device.h"

#include <string.h>

namespace ss {

bool evaluateRules(const Readings& r, const Config& c, uint8_t& outBits) {
  if (!r.hasAny()) return false;

  const bool hasTemp = r.temperatureTenths != TEMP_UNAVAILABLE;
  const bool critical = hasTemp && r.temperatureTenths >= c.criticalTenths;
  const bool warning = critical || (hasTemp && r.temperatureTenths >= c.warningTenths) ||
                       (r.humidity != PERCENT_UNAVAILABLE && r.humidity >= c.humidityThreshold) ||
                       (r.luminosity != PERCENT_UNAVAILABLE && r.luminosity <= c.luminosityThreshold);

  uint8_t bits = 0;
  if ((c.enabledBits & ACT_GREEN) && !warning) bits |= ACT_GREEN;
  if ((c.enabledBits & ACT_RED) && warning) bits |= ACT_RED;
  if ((c.enabledBits & ACT_BUZZER) && critical) bits |= ACT_BUZZER;
  outBits = bits;
  return true;
}

void Device::begin(const uint8_t psk[32], const Platform& platform, const Config& storedConfig) {
  platform_ = platform;
  config_ = storedConfig.isValid() ? storedConfig : Config();
  session_.begin(psk, platform.randomBytes);
  mode_ = MODE_AUTO;
  setActuators(0);
}

void Device::onConnected() {
  connected_ = true;
  connectedAt_ = platform_.millis();
  session_.reset();
}

void Device::onDisconnected() {
  connected_ = false;
  clearWifiBlob();
  wasEverConnected_ = true;
  disconnectedAt_ = platform_.millis();
  session_.reset();
}

void Device::onFrame(const uint8_t* frame, size_t length) {
  const SessionResult r = session_.onFrame(frame, length, platform_.millis());
  switch (r.kind) {
    case SessionResult::REPLY:
      platform_.notify(r.reply, r.replyLength);
      break;
    case SessionResult::AUTHENTICATED:
      platform_.notify(r.reply, r.replyLength);
      sendState();        // informa a la app si se activó la contingencia
      failSafe_ = false;  // y luego la da por notificada
      break;
    case SessionResult::COMMAND:
      handleCommand(r);
      break;
    default:
      break;  // Trama descartada (integridad, repetición o formato).
  }
}

void Device::handleCommand(const SessionResult& r) {
  const uint8_t* p = r.payload;
  switch (r.commandType) {
    case FT_SET_MODE: {
      if (p[0] > MODE_TEST) { sendAck(r.commandType, ACK_BAD_VALUE, r.counter); return; }
      mode_ = static_cast<Mode>(p[0]);
      failSafe_ = false;
      testTempActive_ = false;
      for (int i = 0; i < 3; i++) testActive_[i] = false;
      if (mode_ == MODE_AUTO) applyAutomation();
      else if (mode_ == MODE_TEST) setActuators(0);
      sendAck(r.commandType, ACK_OK, r.counter);
      sendState();
      break;
    }

    case FT_SET_ACTUATORS: {
      if (p[0] & 0xF8) { sendAck(r.commandType, ACK_BAD_VALUE, r.counter); return; }
      if (mode_ != MODE_MANUAL) { sendAck(r.commandType, ACK_NOT_ALLOWED_IN_MODE, r.counter); return; }
      setActuators(p[0]);
      sendAck(r.commandType, ACK_OK, r.counter);
      sendState();
      break;
    }

    case FT_TEST_ACTUATOR: {
      const uint8_t actuator = p[0];
      const uint8_t seconds = p[1];
      if (actuator > 2 || seconds < 1 || seconds > 10) { sendAck(r.commandType, ACK_BAD_VALUE, r.counter); return; }
      if (mode_ != MODE_TEST) { sendAck(r.commandType, ACK_NOT_ALLOWED_IN_MODE, r.counter); return; }
      setActuators(static_cast<uint8_t>(actuators_ | (1 << actuator)));
      testActive_[actuator] = true;
      testEndsAt_[actuator] = platform_.millis() + seconds * 1000UL;
      sendAck(r.commandType, ACK_OK, r.counter);
      sendState();
      break;
    }

    case FT_SET_CONFIG: {
      Config c;
      c.warningTenths = static_cast<int16_t>(getU16(p));
      c.criticalTenths = static_cast<int16_t>(getU16(p + 2));
      c.humidityThreshold = p[4];
      c.luminosityThreshold = p[5];
      c.enabledBits = p[6];
      if (!c.isValid()) { sendAck(r.commandType, ACK_BAD_VALUE, r.counter); return; }
      config_ = c;
      if (platform_.saveConfig) platform_.saveConfig(config_);
      const bool changed = applyAutomation();
      sendAck(r.commandType, ACK_OK, r.counter);
      if (changed) sendState();
      break;
    }

    case FT_SYNC_REQUEST: {
      sendAck(r.commandType, ACK_OK, r.counter);
      const uint32_t now = platform_.millis();
      const uint8_t count = bufferCount_;
      for (uint8_t i = 0; i < count; i++) {
        const Sample& s = buffer_[(bufferStart_ + i) % BUFFER_CAPACITY];
        uint32_t age = (now - s.takenAt) / 1000UL;
        if (age > 0xFFFF) age = 0xFFFF;
        uint8_t payload[6];
        putU16(payload, static_cast<uint16_t>(age));
        putU16(payload + 2, static_cast<uint16_t>(s.readings.temperatureTenths));
        payload[4] = s.readings.humidity;
        payload[5] = s.readings.luminosity;
        send(FT_LOG, payload, sizeof(payload));
      }
      bufferStart_ = 0;
      bufferCount_ = 0;
      uint8_t end[2];
      putU16(end, count);
      send(FT_LOG_END, end, sizeof(end));
      sendState();
      break;
    }

    case FT_IDENTIFY: {
      const uint8_t seconds = p[0];
      if (seconds < 1 || seconds > 10) { sendAck(r.commandType, ACK_BAD_VALUE, r.counter); return; }
      identifying_ = true;
      identifyEndsAt_ = platform_.millis() + seconds * 1000UL;
      identifyLastToggle_ = 0;
      identifyPhase_ = false;
      platform_.applyActuators(ACT_BUZZER);  // pitido inicial
      sendAck(r.commandType, ACK_OK, r.counter);
      break;
    }

    case FT_WIFI_CHUNK:
      handleWifiChunk(r);
      break;

    case FT_WIFI_APPLY:
      handleWifiApply(r);
      break;

    case FT_TEST_TEMPERATURE: {
      const int16_t tenths = static_cast<int16_t>(getU16(p));
      const uint8_t seconds = p[2];
      if (tenths < -400 || tenths > 1250 || seconds < 1 || seconds > TEST_TEMPERATURE_MAX_S) {
        sendAck(r.commandType, ACK_BAD_VALUE, r.counter);
        return;
      }
      if (mode_ != MODE_TEST) { sendAck(r.commandType, ACK_NOT_ALLOWED_IN_MODE, r.counter); return; }
      // Diagnóstico: durante N segundos el dispositivo aplica SUS reglas reales del modo AUTO
      // como si la temperatura fuera la indicada. No se guarda ni se sube a la nube.
      testTempActive_ = true;
      testTempTenths_ = tenths;
      testTempEndsAt_ = platform_.millis() + seconds * 1000UL;
      for (int i = 0; i < 3; i++) testActive_[i] = false;
      uint8_t bits = 0;
      evaluateRules(effectiveReadings(), config_, bits);
      setActuators(bits);
      sendAck(r.commandType, ACK_OK, r.counter);
      sendSensor();
      sendState();
      break;
    }

    case FT_PING: {
      send(FT_PONG, p, 1);
      break;
    }

    default:
      sendAck(r.commandType, ACK_INVALID, r.counter);
      break;
  }
}

void Device::onReadings(const Readings& readings, bool forceNotify) {
  const bool changedValues = readings.temperatureTenths != readings_.temperatureTenths ||
                             readings.humidity != readings_.humidity ||
                             readings.luminosity != readings_.luminosity;
  readings_ = readings;
  bool stateChanged = applyAutomation();
  if (testTempActive_ && mode_ == MODE_TEST) {
    uint8_t bits = 0;
    if (evaluateRules(effectiveReadings(), config_, bits) && bits != actuators_) {
      setActuators(bits);
      stateChanged = true;
    }
  }

  if (session_.established()) {
    // Ahorro de energía: solo se notifica si cambió algo o como latido periódico.
    if (changedValues || forceNotify) sendSensor();
    if (stateChanged) sendState();
  } else {
    bufferIfDue();
  }
}

void Device::tick() {
  const uint32_t now = platform_.millis();
  bool changed = false;

  for (uint8_t i = 0; i < 3; i++) {
    if (testActive_[i] && (int32_t)(now - testEndsAt_[i]) >= 0) {
      testActive_[i] = false;
      setActuators(static_cast<uint8_t>(actuators_ & ~(1 << i)));
      changed = true;
    }
  }

  // Fin del diagnóstico de temperatura: en PRUEBA los actuadores vuelven a apagarse.
  if (testTempActive_ && (int32_t)(now - testTempEndsAt_) >= 0) {
    testTempActive_ = false;
    if (mode_ == MODE_TEST) setActuators(0);
    if (session_.established()) sendSensor();
    changed = true;
  }

  // Identificación: alterna LED verde/rojo cada 250 ms y luego restaura el estado real.
  if (identifying_) {
    if ((int32_t)(now - identifyEndsAt_) >= 0 || !connected_) {
      identifying_ = false;
      platform_.applyActuators(actuators_);
    } else if (now - identifyLastToggle_ >= 250) {
      identifyLastToggle_ = now;
      identifyPhase_ = !identifyPhase_;
      platform_.applyActuators(identifyPhase_ ? ACT_GREEN : ACT_RED);
    }
  }

  // Plan de contingencia: si se pierde el enlace en MANUAL/PRUEBA, se vuelve a AUTO.
  if (!connected_ && wasEverConnected_ && mode_ != MODE_AUTO &&
      (now - disconnectedAt_) >= FAIL_SAFE_DELAY_MS) {
    mode_ = MODE_AUTO;
    failSafe_ = true;
    testTempActive_ = false;
    for (int i = 0; i < 3; i++) testActive_[i] = false;
    applyAutomation();
    changed = true;
  }

  if (changed && session_.established()) sendState();
}

bool Device::applyAutomation() {
  if (mode_ != MODE_AUTO) return false;
  uint8_t bits;
  if (!evaluateRules(readings_, config_, bits)) return false;
  if (bits == actuators_) return false;
  setActuators(bits);
  return true;
}

void Device::setActuators(uint8_t bits) {
  actuators_ = static_cast<uint8_t>(bits & 0x07);
  // Durante la identificación el patrón de parpadeo tiene prioridad; al terminar se aplica el estado real.
  if (!identifying_) platform_.applyActuators(actuators_);
}

void Device::sendState() {
  uint8_t flags = cloudFlags_ & (CLOUD_WIFI_CONFIGURED | CLOUD_SYNC_OK | CLOUD_ERROR);
  if (!readings_.hasAny()) flags |= 0x01;
  if (bufferCount_ > 0) flags |= 0x02;
  if (failSafe_) flags |= 0x04;
  if (testTempActive_) flags |= FLAG_TEST_TEMPERATURE;
  const uint8_t payload[3] = {actuators_, static_cast<uint8_t>(mode_), flags};
  send(FT_STATE, payload, sizeof(payload));
}

void Device::sendAck(uint8_t type, uint8_t result, uint32_t counter) {
  uint8_t payload[4];
  payload[0] = type;
  payload[1] = result;
  putU16(payload + 2, static_cast<uint16_t>(counter & 0xFFFF));
  send(FT_ACK, payload, sizeof(payload));
}

void Device::sendSensor() {
  const Readings r = effectiveReadings();
  uint8_t payload[4];
  putU16(payload, static_cast<uint16_t>(r.temperatureTenths));
  payload[2] = r.humidity;
  payload[3] = r.luminosity;
  send(FT_SENSOR, payload, sizeof(payload));
}

void Device::send(uint8_t type, const uint8_t* payload, size_t length) {
  uint8_t frame[SSP_MAX_FRAME];
  const size_t n = session_.seal(type, payload, length, frame);
  if (n > 0) platform_.notify(frame, n);
}

void Device::bufferIfDue() {
  const uint32_t now = platform_.millis();
  if (bufferedOnce_ && (now - lastBufferedAt_) < BUFFER_INTERVAL_MS) return;
  bufferedOnce_ = true;
  lastBufferedAt_ = now;

  if (bufferCount_ == BUFFER_CAPACITY) {  // se descarta la muestra más antigua
    bufferStart_ = static_cast<uint8_t>((bufferStart_ + 1) % BUFFER_CAPACITY);
    bufferCount_--;
  }
  const uint8_t index = static_cast<uint8_t>((bufferStart_ + bufferCount_) % BUFFER_CAPACITY);
  buffer_[index].takenAt = now;
  buffer_[index].readings = readings_;
  bufferCount_++;
}

}  // namespace ss

namespace ss {

Readings Device::effectiveReadings() const {
  Readings r = readings_;
  if (testTempActive_) r.temperatureTenths = testTempTenths_;
  return r;
}

void Device::setCloudFlags(uint8_t flags) {
  const uint8_t masked = flags & (CLOUD_WIFI_CONFIGURED | CLOUD_SYNC_OK | CLOUD_ERROR);
  if (masked == cloudFlags_) return;
  cloudFlags_ = masked;
  if (session_.established()) sendState();
}

void Device::handleWifiChunk(const SessionResult& r) {
  const uint8_t index = r.payload[0];
  if (index * 6 + 6 > WIFI_BLOB_MAX) { sendAck(r.commandType, ACK_BAD_VALUE, r.counter); return; }
  memcpy(wifiBlob_ + index * 6, r.payload + 1, 6);
  wifiChunks_ |= (1UL << index);
  sendAck(r.commandType, ACK_OK, r.counter);
}

void Device::handleWifiApply(const SessionResult& r) {
  const uint8_t total = r.payload[0];
  bool ok = false;

  if (total == 0) {
    ok = platform_.saveWifi != nullptr && platform_.saveWifi(nullptr, 0);  // olvidar la red
  } else if (total >= 3 && total <= WIFI_BLOB_MAX - 5) {
    const uint8_t chunksNeeded = static_cast<uint8_t>((total + 5) / 6);
    const uint32_t mask = (chunksNeeded >= 32) ? 0xFFFFFFFFUL : ((1UL << chunksNeeded) - 1);
    const uint8_t ssidLength = wifiBlob_[0];
    const bool shapeOk = ssidLength >= 1 && ssidLength <= 32 && 1 + ssidLength < total;
    const uint8_t passLength = shapeOk ? wifiBlob_[1 + ssidLength] : 0xFF;
    const bool sizesOk = shapeOk && passLength <= 63 && (2 + ssidLength + passLength) == total &&
                         (passLength == 0 || passLength >= 8);  // WPA2 exige 8–63 caracteres
    if ((wifiChunks_ & mask) == mask && sizesOk) {
      ok = platform_.saveWifi != nullptr && platform_.saveWifi(wifiBlob_, total);
    }
  }

  clearWifiBlob();
  sendAck(r.commandType, ok ? ACK_OK : ACK_BAD_VALUE, r.counter);
  if (ok) sendState();
}

void Device::clearWifiBlob() {
  secureWipe(wifiBlob_, sizeof(wifiBlob_));
  wifiChunks_ = 0;
}

}  // namespace ss
