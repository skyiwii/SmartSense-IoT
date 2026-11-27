// SmartSense IoT - Implementación de primitivas criptográficas.
#include "ss_crypto.h"

#include <string.h>

namespace ss {

// =====================================================================
// AES-128 (FIPS 197)
// =====================================================================

static const uint8_t SBOX[256] = {
  0x63, 0x7c, 0x77, 0x7b, 0xf2, 0x6b, 0x6f, 0xc5, 0x30, 0x01, 0x67, 0x2b, 0xfe, 0xd7, 0xab, 0x76,
  0xca, 0x82, 0xc9, 0x7d, 0xfa, 0x59, 0x47, 0xf0, 0xad, 0xd4, 0xa2, 0xaf, 0x9c, 0xa4, 0x72, 0xc0,
  0xb7, 0xfd, 0x93, 0x26, 0x36, 0x3f, 0xf7, 0xcc, 0x34, 0xa5, 0xe5, 0xf1, 0x71, 0xd8, 0x31, 0x15,
  0x04, 0xc7, 0x23, 0xc3, 0x18, 0x96, 0x05, 0x9a, 0x07, 0x12, 0x80, 0xe2, 0xeb, 0x27, 0xb2, 0x75,
  0x09, 0x83, 0x2c, 0x1a, 0x1b, 0x6e, 0x5a, 0xa0, 0x52, 0x3b, 0xd6, 0xb3, 0x29, 0xe3, 0x2f, 0x84,
  0x53, 0xd1, 0x00, 0xed, 0x20, 0xfc, 0xb1, 0x5b, 0x6a, 0xcb, 0xbe, 0x39, 0x4a, 0x4c, 0x58, 0xcf,
  0xd0, 0xef, 0xaa, 0xfb, 0x43, 0x4d, 0x33, 0x85, 0x45, 0xf9, 0x02, 0x7f, 0x50, 0x3c, 0x9f, 0xa8,
  0x51, 0xa3, 0x40, 0x8f, 0x92, 0x9d, 0x38, 0xf5, 0xbc, 0xb6, 0xda, 0x21, 0x10, 0xff, 0xf3, 0xd2,
  0xcd, 0x0c, 0x13, 0xec, 0x5f, 0x97, 0x44, 0x17, 0xc4, 0xa7, 0x7e, 0x3d, 0x64, 0x5d, 0x19, 0x73,
  0x60, 0x81, 0x4f, 0xdc, 0x22, 0x2a, 0x90, 0x88, 0x46, 0xee, 0xb8, 0x14, 0xde, 0x5e, 0x0b, 0xdb,
  0xe0, 0x32, 0x3a, 0x0a, 0x49, 0x06, 0x24, 0x5c, 0xc2, 0xd3, 0xac, 0x62, 0x91, 0x95, 0xe4, 0x79,
  0xe7, 0xc8, 0x37, 0x6d, 0x8d, 0xd5, 0x4e, 0xa9, 0x6c, 0x56, 0xf4, 0xea, 0x65, 0x7a, 0xae, 0x08,
  0xba, 0x78, 0x25, 0x2e, 0x1c, 0xa6, 0xb4, 0xc6, 0xe8, 0xdd, 0x74, 0x1f, 0x4b, 0xbd, 0x8b, 0x8a,
  0x70, 0x3e, 0xb5, 0x66, 0x48, 0x03, 0xf6, 0x0e, 0x61, 0x35, 0x57, 0xb9, 0x86, 0xc1, 0x1d, 0x9e,
  0xe1, 0xf8, 0x98, 0x11, 0x69, 0xd9, 0x8e, 0x94, 0x9b, 0x1e, 0x87, 0xe9, 0xce, 0x55, 0x28, 0xdf,
  0x8c, 0xa1, 0x89, 0x0d, 0xbf, 0xe6, 0x42, 0x68, 0x41, 0x99, 0x2d, 0x0f, 0xb0, 0x54, 0xbb, 0x16
};

static const uint8_t RCON[10] = {0x01, 0x02, 0x04, 0x08, 0x10, 0x20, 0x40, 0x80, 0x1b, 0x36};

static inline uint8_t xtime(uint8_t x) {
  return static_cast<uint8_t>((x << 1) ^ ((x & 0x80) ? 0x1b : 0x00));
}

void Aes128::setKey(const uint8_t key[16]) {
  memcpy(roundKeys, key, 16);
  for (int i = 4; i < 44; i++) {
    uint8_t temp[4];
    memcpy(temp, &roundKeys[(i - 1) * 4], 4);
    if (i % 4 == 0) {
      const uint8_t t = temp[0];
      temp[0] = static_cast<uint8_t>(SBOX[temp[1]] ^ RCON[i / 4 - 1]);
      temp[1] = SBOX[temp[2]];
      temp[2] = SBOX[temp[3]];
      temp[3] = SBOX[t];
    }
    for (int j = 0; j < 4; j++) {
      roundKeys[i * 4 + j] = static_cast<uint8_t>(roundKeys[(i - 4) * 4 + j] ^ temp[j]);
    }
  }
}

void Aes128::encryptBlock(const uint8_t in[16], uint8_t out[16]) const {
  uint8_t s[16];
  for (int i = 0; i < 16; i++) s[i] = static_cast<uint8_t>(in[i] ^ roundKeys[i]);

  for (int round = 1; round <= 10; round++) {
    // SubBytes
    for (int i = 0; i < 16; i++) s[i] = SBOX[s[i]];

    // ShiftRows (estado por columnas: s[c*4 + r])
    uint8_t t;
    t = s[1]; s[1] = s[5]; s[5] = s[9]; s[9] = s[13]; s[13] = t;
    t = s[2]; s[2] = s[10]; s[10] = t; t = s[6]; s[6] = s[14]; s[14] = t;
    t = s[15]; s[15] = s[11]; s[11] = s[7]; s[7] = s[3]; s[3] = t;

    // MixColumns (no se aplica en la última ronda)
    if (round != 10) {
      for (int c = 0; c < 4; c++) {
        uint8_t* col = &s[c * 4];
        const uint8_t a0 = col[0], a1 = col[1], a2 = col[2], a3 = col[3];
        const uint8_t all = static_cast<uint8_t>(a0 ^ a1 ^ a2 ^ a3);
        col[0] = static_cast<uint8_t>(a0 ^ all ^ xtime(static_cast<uint8_t>(a0 ^ a1)));
        col[1] = static_cast<uint8_t>(a1 ^ all ^ xtime(static_cast<uint8_t>(a1 ^ a2)));
        col[2] = static_cast<uint8_t>(a2 ^ all ^ xtime(static_cast<uint8_t>(a2 ^ a3)));
        col[3] = static_cast<uint8_t>(a3 ^ all ^ xtime(static_cast<uint8_t>(a3 ^ a0)));
      }
    }

    // AddRoundKey
    for (int i = 0; i < 16; i++) s[i] = static_cast<uint8_t>(s[i] ^ roundKeys[round * 16 + i]);
  }

  memcpy(out, s, 16);
  secureWipe(s, sizeof(s));
}

void Aes128::clear() { secureWipe(roundKeys, sizeof(roundKeys)); }

void aesCtrSingleBlock(const Aes128& aes, const uint8_t counterBlock[16],
                       const uint8_t* in, uint8_t* out, size_t length) {
  uint8_t keystream[16];
  aes.encryptBlock(counterBlock, keystream);
  for (size_t i = 0; i < length && i < 16; i++) out[i] = static_cast<uint8_t>(in[i] ^ keystream[i]);
  secureWipe(keystream, sizeof(keystream));
}

// =====================================================================
// SHA-256 (FIPS 180-4)
// =====================================================================

static const uint32_t K256[64] = {
  0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4, 0xab1c5ed5,
  0xd807aa98, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, 0x80deb1fe, 0x9bdc06a7, 0xc19bf174,
  0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
  0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7, 0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967,
  0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85,
  0xa2bfe8a1, 0xa81a664b, 0xc24b8b70, 0xc76c51a3, 0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070,
  0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
  0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208, 0x90befffa, 0xa4506ceb, 0xbef9a3f7, 0xc67178f2
};

static inline uint32_t rotr(uint32_t x, int n) { return (x >> n) | (x << (32 - n)); }

void Sha256::reset() {
  state[0] = 0x6a09e667; state[1] = 0xbb67ae85; state[2] = 0x3c6ef372; state[3] = 0xa54ff53a;
  state[4] = 0x510e527f; state[5] = 0x9b05688c; state[6] = 0x1f83d9ab; state[7] = 0x5be0cd19;
  bitLength = 0;
  bufferLength = 0;
}

void Sha256::transform(const uint8_t block[64]) {
  uint32_t w[64];
  for (int i = 0; i < 16; i++) {
    w[i] = (static_cast<uint32_t>(block[i * 4]) << 24) | (static_cast<uint32_t>(block[i * 4 + 1]) << 16) |
           (static_cast<uint32_t>(block[i * 4 + 2]) << 8) | static_cast<uint32_t>(block[i * 4 + 3]);
  }
  for (int i = 16; i < 64; i++) {
    const uint32_t s0 = rotr(w[i - 15], 7) ^ rotr(w[i - 15], 18) ^ (w[i - 15] >> 3);
    const uint32_t s1 = rotr(w[i - 2], 17) ^ rotr(w[i - 2], 19) ^ (w[i - 2] >> 10);
    w[i] = w[i - 16] + s0 + w[i - 7] + s1;
  }

  uint32_t a = state[0], b = state[1], c = state[2], d = state[3];
  uint32_t e = state[4], f = state[5], g = state[6], h = state[7];

  for (int i = 0; i < 64; i++) {
    const uint32_t S1 = rotr(e, 6) ^ rotr(e, 11) ^ rotr(e, 25);
    const uint32_t ch = (e & f) ^ (~e & g);
    const uint32_t t1 = h + S1 + ch + K256[i] + w[i];
    const uint32_t S0 = rotr(a, 2) ^ rotr(a, 13) ^ rotr(a, 22);
    const uint32_t maj = (a & b) ^ (a & c) ^ (b & c);
    const uint32_t t2 = S0 + maj;
    h = g; g = f; f = e; e = d + t1;
    d = c; c = b; b = a; a = t1 + t2;
  }

  state[0] += a; state[1] += b; state[2] += c; state[3] += d;
  state[4] += e; state[5] += f; state[6] += g; state[7] += h;
  secureWipe(w, sizeof(w));
}

void Sha256::update(const uint8_t* data, size_t length) {
  for (size_t i = 0; i < length; i++) {
    buffer[bufferLength++] = data[i];
    if (bufferLength == 64) {
      transform(buffer);
      bitLength += 512;
      bufferLength = 0;
    }
  }
}

void Sha256::finish(uint8_t digest[32]) {
  bitLength += static_cast<uint64_t>(bufferLength) * 8;
  buffer[bufferLength++] = 0x80;
  if (bufferLength > 56) {
    while (bufferLength < 64) buffer[bufferLength++] = 0;
    transform(buffer);
    bufferLength = 0;
  }
  while (bufferLength < 56) buffer[bufferLength++] = 0;
  for (int i = 7; i >= 0; i--) buffer[bufferLength++] = static_cast<uint8_t>(bitLength >> (i * 8));
  transform(buffer);

  for (int i = 0; i < 8; i++) {
    digest[i * 4] = static_cast<uint8_t>(state[i] >> 24);
    digest[i * 4 + 1] = static_cast<uint8_t>(state[i] >> 16);
    digest[i * 4 + 2] = static_cast<uint8_t>(state[i] >> 8);
    digest[i * 4 + 3] = static_cast<uint8_t>(state[i]);
  }
  secureWipe(buffer, sizeof(buffer));
  secureWipe(state, sizeof(state));
}

// =====================================================================
// HMAC-SHA256
// =====================================================================

void HmacSha256::begin(const uint8_t* key, size_t keyLength) {
  uint8_t block[64];
  memset(block, 0, sizeof(block));
  if (keyLength > 64) {
    Sha256 h;
    h.reset();
    h.update(key, keyLength);
    h.finish(block);
  } else {
    memcpy(block, key, keyLength);
  }

  uint8_t pad[64];
  for (int i = 0; i < 64; i++) pad[i] = static_cast<uint8_t>(block[i] ^ 0x36);
  inner.reset();
  inner.update(pad, 64);

  for (int i = 0; i < 64; i++) pad[i] = static_cast<uint8_t>(block[i] ^ 0x5c);
  outer.reset();
  outer.update(pad, 64);

  secureWipe(block, sizeof(block));
  secureWipe(pad, sizeof(pad));
}

void HmacSha256::update(const uint8_t* data, size_t length) { inner.update(data, length); }

void HmacSha256::finish(uint8_t mac[32]) {
  uint8_t innerDigest[32];
  inner.finish(innerDigest);
  outer.update(innerDigest, 32);
  outer.finish(mac);
  secureWipe(innerDigest, sizeof(innerDigest));
}

void hmacSha256(const uint8_t* key, size_t keyLength,
                const uint8_t* p1, size_t l1,
                const uint8_t* p2, size_t l2,
                const uint8_t* p3, size_t l3,
                const uint8_t* p4, size_t l4,
                uint8_t out[32]) {
  HmacSha256 h;
  h.begin(key, keyLength);
  if (p1 && l1) h.update(p1, l1);
  if (p2 && l2) h.update(p2, l2);
  if (p3 && l3) h.update(p3, l3);
  if (p4 && l4) h.update(p4, l4);
  h.finish(out);
}

// =====================================================================
// PBKDF2-HMAC-SHA256 (un bloque de 32 bytes)
// =====================================================================

void pbkdf2Sha256(const uint8_t* password, size_t passwordLength,
                  const uint8_t* salt, size_t saltLength,
                  uint32_t iterations, uint8_t out[32]) {
  // Se precalcula el estado HMAC con la clave para no repetir ese trabajo en cada iteración.
  HmacSha256 keyed;
  keyed.begin(password, passwordLength);

  static const uint8_t blockIndex[4] = {0, 0, 0, 1};
  uint8_t u[32];

  HmacSha256 h = keyed;
  h.update(salt, saltLength);
  h.update(blockIndex, 4);
  h.finish(u);
  memcpy(out, u, 32);

  for (uint32_t i = 1; i < iterations; i++) {
    h = keyed;
    h.update(u, 32);
    h.finish(u);
    for (int j = 0; j < 32; j++) out[j] = static_cast<uint8_t>(out[j] ^ u[j]);
  }
  secureWipe(u, sizeof(u));
  secureWipe(&keyed, sizeof(keyed));
  secureWipe(&h, sizeof(h));
}

// =====================================================================
// Utilidades
// =====================================================================

bool constantTimeEquals(const uint8_t* a, const uint8_t* b, size_t length) {
  uint8_t diff = 0;
  for (size_t i = 0; i < length; i++) diff = static_cast<uint8_t>(diff | (a[i] ^ b[i]));
  return diff == 0;
}

void secureWipe(void* data, size_t length) {
  volatile uint8_t* p = static_cast<volatile uint8_t*>(data);
  while (length--) *p++ = 0;
}

}  // namespace ss
