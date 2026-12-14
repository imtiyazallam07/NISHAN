#pragma once

#include <stdint.h>
#include <stddef.h>

namespace ean13 {

static const uint8_t TOTAL_MODULES = 95;

// Left-half L/G parity selection indexed by first digit (0 = L, 1 = G)
static const uint8_t PARITY_TABLE[10][6] = {
    {0, 0, 0, 0, 0, 0}, // 0: LLLLLL
    {0, 0, 1, 0, 1, 1}, // 1: LLGLGG
    {0, 0, 1, 1, 0, 1}, // 2: LLGGLG
    {0, 0, 1, 1, 1, 0}, // 3: LLGGGL
    {0, 1, 0, 0, 1, 1}, // 4: LGLLGG
    {0, 1, 1, 0, 0, 1}, // 5: LGGLLG
    {0, 1, 1, 1, 0, 0}, // 6: LGGGLL
    {0, 1, 0, 1, 0, 1}, // 7: LGLGLG
    {0, 1, 0, 1, 1, 0}, // 8: LGLGGL
    {0, 1, 1, 0, 1, 0}  // 9: LGGLGL
};

// 7-bit module encodings (MSB = leftmost bar/space; 1 = bar, 0 = space)
static const uint8_t L_CODES[10] = {
    0x0D, 0x19, 0x13, 0x3D, 0x23, 0x31, 0x2F, 0x3B, 0x37, 0x0B
};

static const uint8_t G_CODES[10] = {
    0x27, 0x33, 0x1B, 0x21, 0x1D, 0x39, 0x05, 0x11, 0x09, 0x17
};

static const uint8_t R_CODES[10] = {
    0x72, 0x66, 0x6C, 0x42, 0x5C, 0x4E, 0x50, 0x44, 0x48, 0x74
};

// Computes standard GS1 Modulo-10 check digit for a 12-digit ASCII string.
// Returns -1 if input is null or contains non-digit characters.
inline int computeCheckDigit(const char* digits12) {
    if (!digits12) return -1;
    int sum = 0;
    for (int i = 0; i < 12; ++i) {
        char c = digits12[i];
        if (c < '0' || c > '9') return -1;
        int d = c - '0';
        // 0-based odd indices correspond to 1-based even positions (weight 3)
        sum += (i % 2 == 1) ? (d * 3) : d;
    }
    return (10 - (sum % 10)) % 10;
}

// Encodes 12 digits into a 95-module EAN-13 bit array (1 = black bar, 0 = white space)
// and writes the full 13-digit null-terminated string into outCode13 (size >= 14).
inline bool encode(const char* digits12, uint8_t outModules[TOTAL_MODULES], char outCode13[14]) {
    int check = computeCheckDigit(digits12);
    if (check < 0) return false;

    uint8_t d[13];
    for (int i = 0; i < 12; ++i) {
        d[i] = static_cast<uint8_t>(digits12[i] - '0');
        outCode13[i] = digits12[i];
    }
    d[12] = static_cast<uint8_t>(check);
    outCode13[12] = static_cast<char>('0' + check);
    outCode13[13] = '\0';

    size_t idx = 0;

    // Start guard: 101
    outModules[idx++] = 1;
    outModules[idx++] = 0;
    outModules[idx++] = 1;

    // Left 6 digits (d[1]..d[6]) using parity selected by d[0]
    const uint8_t* parity = PARITY_TABLE[d[0]];
    for (int i = 0; i < 6; ++i) {
        uint8_t pattern = (parity[i] == 0) ? L_CODES[d[i + 1]] : G_CODES[d[i + 1]];
        for (int bit = 6; bit >= 0; --bit) {
            outModules[idx++] = (pattern >> bit) & 0x01;
        }
    }

    // Center guard: 01010
    outModules[idx++] = 0;
    outModules[idx++] = 1;
    outModules[idx++] = 0;
    outModules[idx++] = 1;
    outModules[idx++] = 0;

    // Right 6 digits (d[7]..d[12]) using R encoding
    for (int i = 7; i < 13; ++i) {
        uint8_t pattern = R_CODES[d[i]];
        for (int bit = 6; bit >= 0; --bit) {
            outModules[idx++] = (pattern >> bit) & 0x01;
        }
    }

    // Stop guard: 101
    outModules[idx++] = 1;
    outModules[idx++] = 0;
    outModules[idx++] = 1;

    return idx == TOTAL_MODULES;
}

// Returns true if module index belongs to start, center, or stop guard bars.
inline bool isGuardModule(uint8_t moduleIdx) {
    return (moduleIdx < 3) ||
           (moduleIdx >= 45 && moduleIdx < 50) ||
           (moduleIdx >= 92);
}

} // namespace ean13
