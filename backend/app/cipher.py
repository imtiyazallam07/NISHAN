import hashlib
import hmac
from datetime import datetime, timezone

FEISTEL_ROUNDS = 4
MAX_PLAIN24 = (366 * 86400) // 2  # 15,811,200 (2s ticks across a leap year)


def _feistel_f12(r: int, round_idx: int, key: bytes) -> int:
    msg = bytes([round_idx, (r >> 8) & 0x0F, r & 0xFF])
    digest = hmac.new(key, msg, hashlib.sha256).digest()
    return ((digest[0] << 8) | digest[1]) & 0x0FFF


def encrypt24(plain24: int, secret_key: str) -> int:
    """Encrypts a 24-bit year-less timestamp (sec_of_year >> 1) matching ESP32 cipher.h."""
    key = secret_key.encode("utf-8")
    left = (plain24 >> 12) & 0x0FFF
    right = plain24 & 0x0FFF
    for round_idx in range(FEISTEL_ROUNDS):
        next_left = right
        next_right = left ^ _feistel_f12(right, round_idx, key)
        left, right = next_left, next_right
    return ((left << 12) | right) & 0x00FFFFFF


def decrypt24(cipher24: int, secret_key: str) -> int:
    """Decrypts a 24-bit ciphertext back to the 24-bit year-less timestamp."""
    key = secret_key.encode("utf-8")
    left = (cipher24 >> 12) & 0x0FFF
    right = cipher24 & 0x0FFF
    for round_idx in range(FEISTEL_ROUNDS - 1, -1, -1):
        prev_right = left
        prev_left = right ^ _feistel_f12(left, round_idx, key)
        left, right = prev_left, prev_right
    return ((left << 12) | right) & 0x00FFFFFF


def reconstruct_epoch_from_plain24(plain24: int, server_epoch: int) -> int | None:
    """Reconstructs the closest UTC Unix epoch to server_epoch across year boundaries."""
    if plain24 < 0 or plain24 >= MAX_PLAIN24:
        return None
    utc_year = datetime.fromtimestamp(server_epoch, tz=timezone.utc).year
    best_epoch = None
    best_abs_diff = None
    for year in (utc_year - 1, utc_year, utc_year + 1):
        jan1 = int(datetime(year, 1, 1, tzinfo=timezone.utc).timestamp())
        candidate = jan1 + plain24 * 2
        diff = abs(server_epoch - candidate)
        if best_abs_diff is None or diff < best_abs_diff:
            best_abs_diff = diff
            best_epoch = candidate
    return best_epoch
