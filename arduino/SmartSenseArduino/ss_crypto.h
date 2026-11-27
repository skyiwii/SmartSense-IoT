// SmartSense IoT - Primitivas criptográficas (sin dependencias externas)
// AES-128 (FIPS 197, solo cifrado de bloque), SHA-256 (FIPS 180-4),
// HMAC-SHA256 (FIPS 198-1 / RFC 2104) y PBKDF2-HMAC-SHA256 (RFC 8018).
// Probadas con los mismos vectores oficiales que la app Android.
#pragma once

#include <stddef.h>
#include <stdint.h>

namespace ss {

// ---------------- AES-128 ----------------
struct Aes128 {
  uint8_t roundKeys[176];
  void setKey(const uint8_t key[16]);
  void encryptBlock(const uint8_t in[16], uint8_t out[16]) const;
  void clear();
};

// ---------------- SHA-256 ----------------
struct Sha256 {
  uint32_t state[8];
  uint64_t bitLength;
  uint8_t buffer[64];
  size_t bufferLength;

  void reset();
  void update(const uint8_t* data, size_t length);
  void finish(uint8_t digest[32]);

 private:
  void transform(const uint8_t block[64]);
};

// ---------------- HMAC-SHA256 ----------------
struct HmacSha256 {
  Sha256 inner;
  Sha256 outer;

  void begin(const uint8_t* key, size_t keyLength);
  void update(const uint8_t* data, size_t length);
  void finish(uint8_t mac[32]);
};

// Calcula HMAC en una sola llamada sobre hasta 4 partes concatenadas.
void hmacSha256(const uint8_t* key, size_t keyLength,
                const uint8_t* p1, size_t l1,
                const uint8_t* p2, size_t l2,
                const uint8_t* p3, size_t l3,
                const uint8_t* p4, size_t l4,
                uint8_t out[32]);

// PBKDF2-HMAC-SHA256 con salida de 32 bytes.
void pbkdf2Sha256(const uint8_t* password, size_t passwordLength,
                  const uint8_t* salt, size_t saltLength,
                  uint32_t iterations, uint8_t out[32]);

// AES-128-CTR para mensajes de hasta 16 bytes (un bloque de flujo).
void aesCtrSingleBlock(const Aes128& aes, const uint8_t counterBlock[16],
                       const uint8_t* in, uint8_t* out, size_t length);

// Comparación en tiempo constante.
bool constantTimeEquals(const uint8_t* a, const uint8_t* b, size_t length);

// Borrado seguro de memoria (no lo elimina el optimizador).
void secureWipe(void* data, size_t length);

}  // namespace ss
