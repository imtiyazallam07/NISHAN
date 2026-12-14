import json
import os
import warnings
from dataclasses import dataclass
from pathlib import Path

BACKEND_DIR = Path(__file__).resolve().parent.parent
ENV_JSON_PATH = BACKEND_DIR / "env.json"


@dataclass(frozen=True)
class Settings:
    database_url: str
    secret_key: str
    jwt_secret: str
    google_web_client_id: str
    admin_emails: tuple[str, ...]
    admin_secret_key: str
    barcode_ttl_sec: int
    max_clock_skew_future_sec: int
    allow_dev_teacher: bool
    cache_ttl_sec: int
    jwt_expire_hours: int
    attendance_flush_interval_sec: int = 120


def _load_env_json() -> dict:
    if not ENV_JSON_PATH.exists():
        return {}
    return json.loads(ENV_JSON_PATH.read_text(encoding="utf-8"))


def _is_placeholder(val: str) -> bool:
    upper = val.upper()
    return (not val) or ("REPLACE_WITH" in upper) or ("CHANGE_THIS" in upper) or ("YOUR_" in upper)


def validate_production_secrets(settings: Settings) -> None:
    """Enforce strong non-placeholder keys when running against PostgreSQL/Supabase."""
    if not settings.database_url.startswith("sqlite"):
        if _is_placeholder(settings.secret_key) or len(settings.secret_key.encode("utf-8")) < 32:
            raise RuntimeError("SECRET_KEY must be set to a non-placeholder key of at least 32 bytes.")
        if _is_placeholder(settings.jwt_secret) or len(settings.jwt_secret.encode("utf-8")) < 32:
            raise RuntimeError("JWT_SECRET must be set to a non-placeholder key of at least 32 bytes.")
        if _is_placeholder(settings.admin_secret_key) or len(settings.admin_secret_key.encode("utf-8")) < 16:
            raise RuntimeError("ADMIN_SECRET_KEY must be set to a non-placeholder key of at least 16 bytes.")
    elif _is_placeholder(settings.secret_key) or _is_placeholder(settings.jwt_secret):
        warnings.warn("Using placeholder keys in local sqlite mode; set real keys in backend/env.json.", stacklevel=2)


def load_settings() -> Settings:
    file_cfg = _load_env_json()

    def get_val(env_name: str, json_name: str, default: str = "") -> str:
        env_v = os.getenv(env_name)
        if env_v is not None:
            return env_v
        if json_name in file_cfg and file_cfg[json_name] is not None:
            return str(file_cfg[json_name])
        return default

    raw_admins = os.getenv("ADMIN_EMAILS")
    if raw_admins is not None:
        admins = tuple(e.strip().lower() for e in raw_admins.split(",") if e.strip())
    else:
        file_admins = file_cfg.get("admin_emails", [])
        admins = tuple(str(e).strip().lower() for e in file_admins if str(e).strip())

    def get_bool(env_name: str, json_name: str, default: bool) -> bool:
        env_v = os.getenv(env_name)
        if env_v is not None:
            return env_v.lower() in ("1", "true", "yes")
        if json_name in file_cfg and file_cfg[json_name] is not None:
            return bool(file_cfg[json_name])
        return default

    return Settings(
        database_url=get_val("DATABASE_URL", "database_url", "sqlite:///./nishan_local.db"),
        secret_key=get_val("SECRET_KEY", "secret_key", ""),
        jwt_secret=get_val("JWT_SECRET", "jwt_secret", ""),
        google_web_client_id=get_val("GOOGLE_WEB_CLIENT_ID", "google_web_client_id", ""),
        admin_emails=admins,
        admin_secret_key=get_val("ADMIN_SECRET_KEY", "admin_secret_key", ""),
        barcode_ttl_sec=int(get_val("BARCODE_TTL_SEC", "barcode_ttl_sec", "20")),
        max_clock_skew_future_sec=int(get_val("MAX_CLOCK_SKEW_FUTURE_SEC", "max_clock_skew_future_sec", "3")),
        allow_dev_teacher=get_bool("ALLOW_DEV_TEACHER", "allow_dev_teacher", True),
        cache_ttl_sec=int(get_val("CACHE_TTL_SEC", "cache_ttl_sec", "30")),
        jwt_expire_hours=int(get_val("JWT_EXPIRE_HOURS", "jwt_expire_hours", "720")),
        attendance_flush_interval_sec=int(
            get_val("ATTENDANCE_FLUSH_INTERVAL_SEC", "attendance_flush_interval_sec", "120")
        ),
    )
