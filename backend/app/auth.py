from datetime import datetime, timedelta, timezone
from typing import Any
import jwt
from fastapi import Depends, Header, HTTPException
from google.auth.transport import requests as google_requests
from google.oauth2 import id_token as google_id_token

from .config import Settings

# Shared google-auth request session caches JWKS certs across requests
_GOOGLE_REQUEST = google_requests.Request()


def verify_google_token(token: str, settings: Settings) -> dict[str, Any]:
    audience = settings.google_web_client_id or None
    try:
        claims = google_id_token.verify_oauth2_token(token, _GOOGLE_REQUEST, audience=audience)
    except Exception as exc:
        raise HTTPException(status_code=401, detail={"error": "INVALID_GOOGLE_TOKEN", "message": str(exc)})
    if not claims.get("email") or not claims.get("sub"):
        raise HTTPException(status_code=401, detail={"error": "INVALID_GOOGLE_TOKEN", "message": "Missing email/sub"})
    if claims.get("email_verified") is False:
        raise HTTPException(status_code=401, detail={"error": "EMAIL_NOT_VERIFIED", "message": "Google email not verified"})
    return claims


def create_jwt(payload: dict[str, Any], settings: Settings, expire_hours: int | None = None) -> str:
    now = datetime.now(timezone.utc)
    hours = expire_hours if expire_hours is not None else settings.jwt_expire_hours
    claims = {
        **payload,
        "iat": int(now.timestamp()),
        "exp": int((now + timedelta(hours=hours)).timestamp()),
    }
    return jwt.encode(claims, settings.jwt_secret, algorithm="HS256")


def decode_jwt(token: str, settings: Settings) -> dict[str, Any]:
    try:
        return jwt.decode(token, settings.jwt_secret, algorithms=["HS256"])
    except jwt.PyJWTError as exc:
        raise HTTPException(status_code=401, detail={"error": "INVALID_TOKEN", "message": str(exc)})


def extract_bearer_token(authorization: str | None = Header(default=None)) -> str:
    if not authorization or not authorization.lower().startswith("bearer "):
        raise HTTPException(status_code=401, detail={"error": "MISSING_AUTH", "message": "Missing Bearer token"})
    return authorization.split(" ", 1)[1].strip()
