#pragma once

#include <stdint.h>
#include <stddef.h>
#include <string.h>
#include "mbedtls/md.h"

namespace cipher {

static const uint8_t FEISTEL_ROUNDS = 4;

// Round function F(r, round) = lower 12 bits of first 16 bits of HMAC-SHA256(key, [round, r_hi, r_lo])
inline uint16_t feistelRoundF12(uint16_t r, uint8_t round, const char* key, size_t keyLen) {
    uint8_t msg[3] = {
        round,
        static_cast<uint8_t>((r >> 8) & 0x0F),
        static_cast<uint8_t>(r & 0xFF)
    };
    uint8_t digest[32];

    mbedtls_md_context_t ctx;
    mbedtls_md_init(&ctx);
    const mbedtls_md_info_t* mdInfo = mbedtls_md_info_from_type(MBEDTLS_MD_SHA256);
    mbedtls_md_setup(&ctx, mdInfo, 1);
    mbedtls_md_hmac_starts(&ctx, reinterpret_cast<const unsigned char*>(key), keyLen);
    mbedtls_md_hmac_update(&ctx, msg, sizeof(msg));
    mbedtls_md_hmac_finish(&ctx, digest);
    mbedtls_md_free(&ctx);

    return ((static_cast<uint16_t>(digest[0]) << 8) | digest[1]) & 0x0FFF;
}

// Encrypts a 24-bit value (e.g. sec_of_year >> 1) into a 24-bit ciphertext via 4-round Feistel.
inline uint32_t encrypt24(uint32_t plain24, const char* key) {
    size_t keyLen = strlen(key);
    uint16_t left = static_cast<uint16_t>((plain24 >> 12) & 0x0FFF);
    uint16_t right = static_cast<uint16_t>(plain24 & 0x0FFF);

    for (uint8_t round = 0; round < FEISTEL_ROUNDS; ++round) {
        uint16_t nextLeft = right;
        uint16_t nextRight = left ^ feistelRoundF12(right, round, key, keyLen);
        left = nextLeft;
        right = nextRight;
    }

    return ((static_cast<uint32_t>(left) << 12) | right) & 0x00FFFFFFUL;
}

// Decrypts a 24-bit ciphertext back into the original 24-bit value.
inline uint32_t decrypt24(uint32_t cipher24, const char* key) {
    size_t keyLen = strlen(key);
    uint16_t left = static_cast<uint16_t>((cipher24 >> 12) & 0x0FFF);
    uint16_t right = static_cast<uint16_t>(cipher24 & 0x0FFF);

    for (int round = FEISTEL_ROUNDS - 1; round >= 0; --round) {
        uint16_t prevRight = left;
        uint16_t prevLeft = right ^ feistelRoundF12(left, static_cast<uint8_t>(round), key, keyLen);
        left = prevLeft;
        right = prevRight;
    }

    return ((static_cast<uint32_t>(left) << 12) | right) & 0x00FFFFFFUL;
}

} // namespace cipher
