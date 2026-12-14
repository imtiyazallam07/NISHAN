"""Generates gitignored AttendanceBarcode/secrets.h from env.json."""

import json
from pathlib import Path

BASE_DIR = Path(__file__).resolve().parent
ENV_PATH = BASE_DIR / "env.json"
EXAMPLE_PATH = BASE_DIR / "env.example.json"
OUT_PATH = BASE_DIR / "secrets.h"


def c_escape(value: str) -> str:
    return value.replace("\\", "\\\\").replace('"', '\\"')


def main() -> None:
    src = ENV_PATH if ENV_PATH.exists() else EXAMPLE_PATH
    data = json.loads(src.read_text(encoding="utf-8"))

    wifi_list = data.get("wifi_networks", [])
    if not wifi_list:
        raise ValueError("wifi_networks must contain at least one entry")

    secret_key = str(data.get("predefined_secret_key", ""))
    if len(secret_key) < 32 or "REPLACE_WITH" in secret_key:
        print("WARNING: predefined_secret_key in env.json is a placeholder or shorter than 32 chars.")

    teacher_hex = str(data.get("teacher_id_hex", "00")).strip()
    teacher_int = int(teacher_hex, 16)
    if not (0 <= teacher_int <= 255):
        raise ValueError("teacher_id_hex must be between 00 and FF")

    wifi_lines = ",\n".join(
        f'    {{"{c_escape(str(w["ssid"]))}", "{c_escape(str(w["password"]))}"}}'
        for w in wifi_list
    )

    content = f"""#pragma once

// Auto-generated from {src.name} — DO NOT COMMIT secrets.h

static const WifiCredential WIFI_CREDENTIALS[] = {{
{wifi_lines}
}};
static const size_t WIFI_CREDENTIALS_COUNT = sizeof(WIFI_CREDENTIALS) / sizeof(WIFI_CREDENTIALS[0]);

static const char* NTP_SERVER_1 = "{c_escape(str(data.get("ntp_server_1", "pool.ntp.org")))}";
static const char* NTP_SERVER_2 = "{c_escape(str(data.get("ntp_server_2", "time.nist.gov")))}";
static const char* TZ_INFO      = "{c_escape(str(data.get("tz_info", "IST-5:30")))}";

static const char* PREDEFINED_SECRET_KEY = "{c_escape(secret_key)}";
static const uint8_t TEACHER_ID = 0x{teacher_int:02X};
"""
    OUT_PATH.write_text(content, encoding="utf-8")
    print(f"Generated {OUT_PATH.name} from {src.name} (TEACHER_ID=0x{teacher_int:02X}, {len(wifi_list)} Wi-Fi networks).")


if __name__ == "__main__":
    main()
