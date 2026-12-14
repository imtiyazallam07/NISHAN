#include <Wire.h>
#include <WiFi.h>
#include <WiFiMulti.h>
#include <time.h>
#include <Adafruit_GFX.h>
#include <Adafruit_SSD1306.h>

#include "config.h"
#include "code128.h"
#include "cipher.h"

Adafruit_SSD1306 display(OLED_WIDTH, OLED_HEIGHT, &Wire, -1);
WiFiMulti wifiMulti;

static unsigned long lastScreenMs = 0;
static unsigned long lastBarcodeMs = 0;
static bool hasBarcode = false;
static bool timeSynced = false;

static char currentHexCode[9] = "";
static uint8_t currentModules[code128::MAX_MODULES];
static uint8_t currentModuleCount = 0;

static void showStatus(const char* line1, const char* line2 = nullptr, const char* line3 = nullptr) {
    display.clearDisplay();
    display.setTextSize(1);
    display.setTextColor(SSD1306_WHITE);
    display.setCursor(0, 8);
    display.println(line1);
    if (line2) {
        display.setCursor(0, 24);
        display.println(line2);
    }
    if (line3) {
        display.setCursor(0, 40);
        display.println(line3);
    }
    display.display();
}

static bool connectWiFiAndSyncTime() {
    showStatus("Attendance Barcode", "Connecting Wi-Fi...");
    Serial.println("Connecting to Wi-Fi...");

    unsigned long startAttempt = millis();
    while (wifiMulti.run() != WL_CONNECTED && (millis() - startAttempt) < 20000) {
        delay(250);
        Serial.print(".");
    }
    Serial.println();

    if (WiFi.status() != WL_CONNECTED) {
        showStatus("Wi-Fi Failed", "Retrying in loop...");
        Serial.println("Wi-Fi connection timed out.");
        return false;
    }

    Serial.print("Connected to SSID: ");
    Serial.println(WiFi.SSID());
    Serial.print("IP: ");
    Serial.println(WiFi.localIP());

    showStatus("Wi-Fi Connected", WiFi.SSID().c_str(), "Syncing NTP time...");
    configTzTime(TZ_INFO, NTP_SERVER_1, NTP_SERVER_2);

    struct tm timeinfo;
    if (!getLocalTime(&timeinfo, 15000)) {
        showStatus("NTP Sync Failed", "Will retry...");
        Serial.println("Failed to obtain NTP time.");
        return false;
    }

    Serial.println("NTP time synchronized.");
    return true;
}

static void renderBarcodeScreen(const struct tm& timeinfo, unsigned long nowMs) {
    bool barcodeUpdated = false;
    static uint32_t currentPlain24 = 0;

    if (!hasBarcode || (nowMs - lastBarcodeMs >= BARCODE_REFRESH_MS)) {
        lastBarcodeMs = nowMs;
        time_t epochNow = time(nullptr);
        struct tm utcTm;
        gmtime_r(&epochNow, &utcTm);

        uint32_t secOfYear = static_cast<uint32_t>(utcTm.tm_yday) * 86400UL
                           + static_cast<uint32_t>(utcTm.tm_hour) * 3600UL
                           + static_cast<uint32_t>(utcTm.tm_min) * 60UL
                           + static_cast<uint32_t>(utcTm.tm_sec);
        currentPlain24 = secOfYear >> 1; // Remove year; 2s resolution fits full year in 24 bits

        uint32_t encrypted24 = cipher::encrypt24(currentPlain24, PREDEFINED_SECRET_KEY);
        snprintf(currentHexCode, sizeof(currentHexCode), "%02X%06lX",
                 TEACHER_ID, static_cast<unsigned long>(encrypted24));

        currentModuleCount = code128::encode(currentHexCode, currentModules);
        if (currentModuleCount == 0) {
            showStatus("Encoding Error", currentHexCode);
            return;
        }
        hasBarcode = true;
        barcodeUpdated = true;
    }

    char timeLine[24];
    snprintf(timeLine, sizeof(timeLine), "%02d/%02d/%04d %02d:%02d:%02d",
             timeinfo.tm_mday,
             timeinfo.tm_mon + 1,
             timeinfo.tm_year + 1900,
             timeinfo.tm_hour,
             timeinfo.tm_min,
             timeinfo.tm_sec);

    display.clearDisplay();

    // Solid white quiet-zone box at top so optical barcode scanners get high contrast
    const int boxHeight = 45;
    display.fillRect(0, 0, OLED_WIDTH, boxHeight, SSD1306_WHITE);

    const int startX = (OLED_WIDTH - currentModuleCount) / 2;
    const int barTopY = 3;
    const int barHeight = 39;

    for (uint8_t i = 0; i < currentModuleCount; ++i) {
        if (currentModules[i]) {
            display.drawFastVLine(startX + i, barTopY, barHeight, SSD1306_BLACK);
        }
    }

    // Bottom info lines (black background, white text)
    display.setTextSize(1);
    display.setTextColor(SSD1306_WHITE);

    // Center 8-char Hex Epoch string (8 chars * 6px = 48px -> x = 40)
    int codeX = (OLED_WIDTH - (8 * 6)) / 2;
    display.setCursor(codeX, 47);
    display.print(currentHexCode);

    // Center timestamp "DD/MM/YYYY HH:MM:SS" (19 chars * 6px = 114px -> x = 7)
    int timeX = (OLED_WIDTH - (19 * 6)) / 2;
    display.setCursor(timeX, 56);
    display.print(timeLine);

    display.display();

    Serial.print("Time: ");
    Serial.print(timeLine);
    Serial.print(" | Plain24: ");
    Serial.print(currentPlain24);
    Serial.print(" | Code: ");
    Serial.print(currentHexCode);
    Serial.print(" | Modules: ");
    Serial.print(currentModuleCount);
    Serial.println(barcodeUpdated ? " | Barcode: UPDATED" : " | Barcode: HELD");
}

void setup() {
    Serial.begin(115200);
    delay(300);

    Wire.begin(OLED_SDA_PIN, OLED_SCL_PIN);
    Wire.setClock(OLED_I2C_CLOCK_HZ);
    if (!display.begin(SSD1306_SWITCHCAPVCC, OLED_I2C_ADDR)) {
        Serial.println("SSD1306 allocation/init failed on 0x3C!");
        while (true) {
            delay(1000);
        }
    }

    // Boost internal OLED mux scan frequency to minimize rolling-shutter flicker on cameras
    display.ssd1306_command(SSD1306_SETDISPLAYCLOCKDIV);
    display.ssd1306_command(0xF0);

    WiFi.mode(WIFI_STA);
    for (size_t i = 0; i < WIFI_CREDENTIALS_COUNT; ++i) {
        wifiMulti.addAP(WIFI_CREDENTIALS[i].ssid, WIFI_CREDENTIALS[i].password);
    }

    timeSynced = connectWiFiAndSyncTime();
    lastScreenMs = millis() - SCREEN_REFRESH_MS;
}

void loop() {
    unsigned long now = millis();
    if (now - lastScreenMs < SCREEN_REFRESH_MS) {
        delay(20);
        return;
    }
    lastScreenMs = now;

    if (!timeSynced) {
        timeSynced = connectWiFiAndSyncTime();
        if (!timeSynced) return;
    }

    // Keep Wi-Fi alive in background for periodic SNTP drift correction
    if (WiFi.status() != WL_CONNECTED) {
        wifiMulti.run();
    }

    struct tm timeinfo;
    if (!getLocalTime(&timeinfo, 1000)) {
        showStatus("Time Not Ready", "Waiting for NTP...");
        Serial.println("getLocalTime failed.");
        return;
    }

    renderBarcodeScreen(timeinfo, now);
}
