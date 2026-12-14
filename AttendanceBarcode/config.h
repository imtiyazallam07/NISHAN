#pragma once

#include <stddef.h>
#include <stdint.h>

struct WifiCredential {
    const char* ssid;
    const char* password;
};

// SSD1306 128x64 I2C OLED configuration
static const int OLED_WIDTH   = 128;
static const int OLED_HEIGHT  = 64;
static const int OLED_SDA_PIN = 21;
static const int OLED_SCL_PIN = 22;
static const uint8_t OLED_I2C_ADDR = 0x3C;
static const uint32_t OLED_I2C_CLOCK_HZ = 400000; // Fast-mode I2C to minimize transfer time

// Screen refreshes at 1/2.5 Hz (every 2.5s); barcode hex payload updates every 5s
static const unsigned long SCREEN_REFRESH_MS  = 2500;
static const unsigned long BARCODE_REFRESH_MS = 5000;

// Credentials, secret key, and teacher ID are loaded from gitignored secrets.h
// Run `python generate_secrets.py` after editing AttendanceBarcode/env.json.
#include "secrets.h"
