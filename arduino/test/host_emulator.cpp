// SmartSense IoT - Pruebas del firmware en el computador (sin Arduino).
//
// Compilar (una sola línea):
//   g++ -std=c++11 -O2 -I../SmartSenseArduino host_emulator.cpp
//       ../SmartSenseArduino/ss_crypto.cpp ../SmartSenseArduino/ss_protocol.cpp
//       ../SmartSenseArduino/ss_device.cpp -o host_emulator
//
//   ./host_emulator selftest        -> vectores oficiales de AES, SHA-256, HMAC y PBKDF2
//   ./host_emulator emulate <code>  -> emulador por stdin/stdout (lo usan las pruebas
//                                      de interoperabilidad con la app Kotlin)
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include <string>
#include <vector>

#include "ss_cloud_core.h"
#include "ss_crypto.h"
#include "ss_device.h"
#include "ss_protocol.h"

using namespace ss;

// ---------------------------------------------------------------- utilidades
static std::vector<uint8_t> fromHex(const std::string& s) {
  std::vector<uint8_t> out;
  for (size_t i = 0; i + 1 < s.size(); i += 2) out.push_back((uint8_t)strtol(s.substr(i, 2).c_str(), nullptr, 16));
  return out;
}

static std::string toHex(const uint8_t* d, size_t n) {
  static const char* digits = "0123456789abcdef";
  std::string s;
  for (size_t i = 0; i < n; i++) { s += digits[d[i] >> 4]; s += digits[d[i] & 15]; }
  return s;
}

static int failures = 0;
static void expectHex(const char* name, const uint8_t* actual, size_t n, const char* expectedHex) {
  const std::string got = toHex(actual, n);
  if (got == expectedHex) {
    printf("  PASS %s\n", name);
  } else {
    printf("  FAIL %s\n    esperado %s\n    obtenido %s\n", name, expectedHex, got.c_str());
    failures++;
  }
}

// ---------------------------------------------------------------- selftest
static int selfTest() {
  {  // FIPS-197 C.1
    Aes128 aes;
    std::vector<uint8_t> key = fromHex("000102030405060708090a0b0c0d0e0f");
    std::vector<uint8_t> pt = fromHex("00112233445566778899aabbccddeeff");
    uint8_t ct[16];
    aes.setKey(key.data());
    aes.encryptBlock(pt.data(), ct);
    expectHex("AES-128 FIPS-197", ct, 16, "69c4e0d86a7b0430d8cdb78070b4c55a");
  }
  {  // SHA-256("abc")
    Sha256 h; uint8_t d[32];
    h.reset(); h.update((const uint8_t*)"abc", 3); h.finish(d);
    expectHex("SHA-256 abc", d, 32, "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
  }
  {  // SHA-256 de 2 bloques
    const char* m = "abcdbcdecdefdefgefghfghighijhijkijkljklmklmnlmnomnopnopq";
    Sha256 h; uint8_t d[32];
    h.reset(); h.update((const uint8_t*)m, strlen(m)); h.finish(d);
    expectHex("SHA-256 448 bits", d, 32, "248d6a61d20638b8e5c026930c3e6039a33ce45964ff2167f6ecedd419db06c1");
  }
  {  // RFC 4231 caso 2
    uint8_t mac[32];
    const char* m = "what do ya want for nothing?";
    hmacSha256((const uint8_t*)"Jefe", 4, (const uint8_t*)m, strlen(m), nullptr, 0, nullptr, 0, nullptr, 0, mac);
    expectHex("HMAC-SHA256 RFC4231", mac, 32, "5bdcc146bf60754e6a042426089575c75a003f089d2739839dec58b964ec3843");
  }
  {  // RFC 4231 caso 6 (clave de 131 bytes > bloque)
    std::vector<uint8_t> key(131, 0xaa);
    const char* m = "Test Using Larger Than Block-Size Key - Hash Key First";
    uint8_t mac[32];
    hmacSha256(key.data(), key.size(), (const uint8_t*)m, strlen(m), nullptr, 0, nullptr, 0, nullptr, 0, mac);
    expectHex("HMAC-SHA256 clave larga", mac, 32, "60e431591ee0b67f0d8a26aacbf5b77f8e0bc6213728c5140546040f0ee37f54");
  }
  {  // RFC 7914 PBKDF2-HMAC-SHA256 c=1
    uint8_t dk[32];
    pbkdf2Sha256((const uint8_t*)"passwd", 6, (const uint8_t*)"salt", 4, 1, dk);
    expectHex("PBKDF2 RFC7914", dk, 32, "55ac046e56e3089fec1691c22544b605f94185216dde0465e68b9d57c20dacbc");
  }
  {  // Reglas
    Config c; Readings r; uint8_t bits = 0;
    r.temperatureTenths = 400; r.humidity = 50; r.luminosity = 60;
    evaluateRules(r, c, bits);
    if (bits != (ACT_RED | ACT_BUZZER)) { printf("  FAIL reglas criticas\n"); failures++; } else printf("  PASS reglas criticas\n");
    r.temperatureTenths = 250;
    evaluateRules(r, c, bits);
    if (bits != ACT_GREEN) { printf("  FAIL reglas normales\n"); failures++; } else printf("  PASS reglas normales\n");
  }
  {  // Nube: cola, tiempo, JSON
    using namespace ss::cloud;
    static SampleQueue q;
    Readings r; r.temperatureTenths = -55; r.humidity = 40; r.luminosity = 80;
    for (int i = 0; i < 50; i++) q.push(1000 + i, r);
    bool ok = q.count() == QUEUE_CAPACITY && q.at(0).takenMillis == 1002;
    ok = ok && toEpochMillis(5000, 1765400000UL, 6000) == 1765400000000ULL - 1000;
    ok = ok && retryDelayMs(1) == 30000 && retryDelayMs(3) == 120000 && retryDelayMs(30) == 600000;
    static char body[3600];
    size_t n = buildCommitBody(body, sizeof(body), "proj", "abc123def456", q, 0, BATCH_SIZE,
                               1765400000UL, 1000, true, r, 1000, ACT_RED | ACT_BUZZER, 0);
    ok = ok && n > 0 && strstr(body, "\"doubleValue\":-5.5") && strstr(body, "/estado/actual") &&
         strstr(body, "\"buzzerOn\":{\"booleanValue\":true}") &&
         strstr(body, "lecturas/5884666") && n < sizeof(body);
    char token[16];
    ok = ok && jsonString("{\n \"idToken\": \"abc.def\",", "idToken", token, sizeof(token)) && strcmp(token, "abc.def") == 0;
    ok = ok && httpStatus("HTTP/1.0 200 OK\r\n") == 200 && httpStatus("garbage") == -1;
    char email[64]; deviceEmail("abc123def456", email, sizeof(email));
    ok = ok && strcmp(email, "abc123def456@dispositivos.smartsense-iot.cl") == 0;
    if (ok) printf("  PASS nube (cola, tiempo, JSON)\n"); else { printf("  FAIL nube\n%s\n", body); failures++; }
  }
  printf("RESULTADO: %d fallas\n", failures);
  return failures == 0 ? 0 : 1;
}

// ---------------------------------------------------------------- emulador
static uint32_t fakeNow = 1000000;
static uint64_t rngState = 0x9E3779B97F4A7C15ULL;
static std::vector<std::string> pendingOutput;
static uint8_t lastActuators = 0;
static bool configSaved = false;

static uint32_t fakeMillis() { return fakeNow; }
static void fakeRandom(uint8_t* out, size_t n) {
  for (size_t i = 0; i < n; i++) {
    rngState ^= rngState << 13; rngState ^= rngState >> 7; rngState ^= rngState << 17;
    out[i] = (uint8_t)rngState;
  }
}
static void fakeNotify(const uint8_t* f, size_t n) { pendingOutput.push_back("N " + toHex(f, n)); }
static void fakeApply(uint8_t bits) { lastActuators = bits; }
static void fakeSave(const Config&) { configSaved = true; }
static std::string savedWifi = "none";
static bool fakeSaveWifi(const uint8_t* blob, size_t length) {
  savedWifi = length == 0 ? "cleared" : std::string(reinterpret_cast<const char*>(blob), length);
  return true;
}

static int emulate(const char* code) {
  uint8_t psk[32];
  derivePairingKey(code, psk);
  Device device;
  Platform p{fakeMillis, fakeRandom, fakeNotify, fakeApply, fakeSave, fakeSaveWifi};
  device.begin(psk, p, Config());

  char line[512];
  while (fgets(line, sizeof(line), stdin)) {
    std::string cmd(line);
    while (!cmd.empty() && (cmd.back() == '\n' || cmd.back() == '\r')) cmd.pop_back();
    if (cmd == "quit") break;

    if (cmd == "connect") device.onConnected();
    else if (cmd == "disconnect") device.onDisconnected();
    else if (cmd == "tick") device.tick();
    else if (cmd.rfind("frame ", 0) == 0) {
      std::vector<uint8_t> f = fromHex(cmd.substr(6));
      device.onFrame(f.data(), f.size());
    } else if (cmd.rfind("advance ", 0) == 0) {
      fakeNow += (uint32_t)strtoul(cmd.substr(8).c_str(), nullptr, 10);
    } else if (cmd.rfind("readings ", 0) == 0) {
      int t, h, l, force;
      sscanf(cmd.c_str() + 9, "%d %d %d %d", &t, &h, &l, &force);
      Readings r;
      r.temperatureTenths = (int16_t)t; r.humidity = (uint8_t)h; r.luminosity = (uint8_t)l;
      device.onReadings(r, force != 0);
    } else if (cmd == "psk") {
      pendingOutput.push_back("P " + toHex(psk, 32));
    } else if (cmd == "wifi") {
      pendingOutput.push_back("W " + toHex(reinterpret_cast<const uint8_t*>(savedWifi.data()), savedWifi.size()));
    } else if (cmd == "cloudpass") {
      char pass[33];
      deviceCloudPassword(psk, pass);
      pendingOutput.push_back(std::string("C ") + pass);
    } else if (cmd == "deviceid") {
      char id[13];
      deviceIdFromKey(psk, id);
      pendingOutput.push_back(std::string("I ") + id);
    }

    for (const std::string& o : pendingOutput) printf("%s\n", o.c_str());
    pendingOutput.clear();
    printf("S %d %d %d %d %d %d %d\n.\n", device.actuators(), (int)device.mode(), device.bufferedCount(),
           device.authenticated() ? 1 : 0, device.failSafeActive() ? 1 : 0, device.identifying() ? 1 : 0,
           device.testTemperatureActive() ? 1 : 0);
    fflush(stdout);
  }
  return 0;
}

int main(int argc, char** argv) {
  if (argc >= 2 && strcmp(argv[1], "selftest") == 0) return selfTest();
  if (argc >= 3 && strcmp(argv[1], "emulate") == 0) return emulate(argv[2]);
  fprintf(stderr, "uso: %s selftest | emulate <codigo>\n", argv[0]);
  return 2;
}
