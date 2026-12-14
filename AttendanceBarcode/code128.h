#pragma once

#include <stdint.h>
#include <stddef.h>
#include <string.h>

namespace code128 {

// Maximum modules for an 8-char hex string in Code 128B (11 + 8*11 + 11 + 13 = 123)
static const uint8_t MAX_MODULES = 128;

// ISO/IEC 15417 Code 128 symbol widths (values 0..105: 6 nibbles B1,S1,B2,S2,B3,S3).
// Value 106 (Stop) has 7 elements (2,3,3,1,1,1,2) handled explicitly.
static const uint32_t PATTERNS[106] = {
    0x212222, // 0
    0x222122, // 1
    0x222221, // 2
    0x121223, // 3
    0x121322, // 4
    0x131222, // 5
    0x122213, // 6
    0x122312, // 7
    0x132212, // 8
    0x221213, // 9
    0x221312, // 10
    0x231212, // 11
    0x112232, // 12
    0x122132, // 13
    0x122231, // 14
    0x113222, // 15
    0x123122, // 16
    0x123221, // 17
    0x223211, // 18
    0x221132, // 19
    0x221231, // 20
    0x213212, // 21
    0x223112, // 22
    0x312131, // 23
    0x311222, // 24
    0x321122, // 25
    0x321221, // 26
    0x312212, // 27
    0x322112, // 28
    0x322211, // 29
    0x212123, // 30
    0x212321, // 31
    0x232121, // 32
    0x111323, // 33
    0x131123, // 34
    0x131321, // 35
    0x112313, // 36
    0x132113, // 37
    0x132311, // 38
    0x211313, // 39
    0x231113, // 40
    0x231311, // 41
    0x112133, // 42
    0x112331, // 43
    0x132131, // 44
    0x113123, // 45
    0x113321, // 46
    0x133121, // 47
    0x313121, // 48
    0x211331, // 49
    0x231131, // 50
    0x213113, // 51
    0x213311, // 52
    0x213131, // 53
    0x311123, // 54
    0x311321, // 55
    0x331121, // 56
    0x312113, // 57
    0x312311, // 58
    0x332111, // 59
    0x314111, // 60
    0x221411, // 61
    0x431111, // 62
    0x111224, // 63
    0x111422, // 64
    0x121124, // 65
    0x121421, // 66
    0x141122, // 67
    0x141221, // 68
    0x112214, // 69
    0x112412, // 70
    0x122114, // 71
    0x122411, // 72
    0x142112, // 73
    0x142211, // 74
    0x241211, // 75
    0x221114, // 76
    0x413111, // 77
    0x241112, // 78
    0x134111, // 79
    0x111242, // 80
    0x121142, // 81
    0x121241, // 82
    0x114212, // 83
    0x124112, // 84
    0x124211, // 85
    0x411212, // 86
    0x421112, // 87
    0x421211, // 88
    0x212141, // 89
    0x214121, // 90
    0x412121, // 91
    0x111143, // 92
    0x111341, // 93
    0x131141, // 94
    0x114113, // 95
    0x114311, // 96
    0x411113, // 97
    0x411311, // 98
    0x113141, // 99  (Code C)
    0x114131, // 100 (Code B)
    0x311141, // 101 (Code A)
    0x411131, // 102 (FNC1)
    0x211412, // 103 (Start A)
    0x211214, // 104 (Start B)
    0x211232  // 105 (Start C)
};

static const uint8_t CODE_C   = 99;
static const uint8_t CODE_B   = 100;
static const uint8_t START_B  = 104;
static const uint8_t START_C  = 105;

inline bool isDigit(char c) {
    return c >= '0' && c <= '9';
}

inline uint8_t appendSymbol(uint8_t value, uint8_t* outModules, uint8_t idx, uint8_t maxModules) {
    uint32_t p = PATTERNS[value];
    for (int elem = 0; elem < 6; ++elem) {
        uint8_t width = (p >> ((5 - elem) * 4)) & 0x0F;
        uint8_t bit = (elem % 2 == 0) ? 1 : 0; // Even elements are bars (1), odd are spaces (0)
        for (uint8_t w = 0; w < width; ++w) {
            if (idx < maxModules) {
                outModules[idx++] = bit;
            }
        }
    }
    return idx;
}

inline uint8_t appendStop(uint8_t* outModules, uint8_t idx, uint8_t maxModules) {
    // Stop pattern: 2, 3, 3, 1, 1, 1, 2 (13 modules)
    static const uint8_t STOP_WIDTHS[7] = {2, 3, 3, 1, 1, 1, 2};
    for (int elem = 0; elem < 7; ++elem) {
        uint8_t bit = (elem % 2 == 0) ? 1 : 0;
        for (uint8_t w = 0; w < STOP_WIDTHS[elem]; ++w) {
            if (idx < maxModules) {
                outModules[idx++] = bit;
            }
        }
    }
    return idx;
}

// Encodes an ASCII string (Code 128B/C mixed optimal for numeric pairs) into module bits.
// Returns the total number of modules written, or 0 on invalid input/overflow.
inline uint8_t encode(const char* text, uint8_t outModules[MAX_MODULES]) {
    if (!text) return 0;
    size_t len = strlen(text);
    if (len == 0 || len > 16) return 0;

    for (size_t i = 0; i < len; ++i) {
        if (text[i] < 32 || text[i] > 127) return 0;
    }

    // Build optimal symbol sequence (Start + data/switches + Checksum; Stop added separately)
    uint8_t symbols[32];
    uint8_t symCount = 0;

    // Count leading consecutive digits
    size_t leadDigits = 0;
    while (leadDigits < len && isDigit(text[leadDigits])) {
        ++leadDigits;
    }

    bool inModeC = (leadDigits >= 4) || (leadDigits == len && len >= 2 && (len % 2 == 0));
    symbols[symCount++] = inModeC ? START_C : START_B;

    size_t pos = 0;
    while (pos < len) {
        if (inModeC) {
            if (pos + 1 < len && isDigit(text[pos]) && isDigit(text[pos + 1])) {
                uint8_t pairVal = static_cast<uint8_t>((text[pos] - '0') * 10 + (text[pos + 1] - '0'));
                symbols[symCount++] = pairVal;
                pos += 2;
            } else {
                symbols[symCount++] = CODE_B;
                inModeC = false;
            }
        } else {
            // Count consecutive digits ahead
            size_t run = 0;
            while (pos + run < len && isDigit(text[pos + run])) {
                ++run;
            }
            // Switch to Code C if >= 4 digits at end, or >= 6 digits mid-string
            bool atEnd = (pos + run == len);
            if ((atEnd && run >= 4) || (!atEnd && run >= 6)) {
                if (run % 2 == 1) {
                    // Emit 1 digit in Code B so remaining digit count is even
                    symbols[symCount++] = static_cast<uint8_t>(text[pos] - 32);
                    ++pos;
                }
                symbols[symCount++] = CODE_C;
                inModeC = true;
            } else {
                symbols[symCount++] = static_cast<uint8_t>(text[pos] - 32);
                ++pos;
            }
        }
    }

    // Compute Code 128 modulo-103 checksum
    uint32_t sum = symbols[0];
    for (uint8_t i = 1; i < symCount; ++i) {
        sum += static_cast<uint32_t>(i) * symbols[i];
    }
    symbols[symCount++] = static_cast<uint8_t>(sum % 103);

    // Emit bar/space modules
    uint8_t idx = 0;
    for (uint8_t i = 0; i < symCount; ++i) {
        idx = appendSymbol(symbols[i], outModules, idx, MAX_MODULES);
    }
    idx = appendStop(outModules, idx, MAX_MODULES);

    return idx;
}

} // namespace code128
