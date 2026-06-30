from supabase import create_client, Client
from jose import jwt, JWTError
from fastapi import HTTPException
from .config import get_settings

_client: Client | None = None


def init_supabase() -> None:
    global _client
    settings = get_settings()
    _client = create_client(settings.supabase_url, settings.supabase_service_key)


def get_db() -> Client:
    if _client is None:
        raise RuntimeError("Supabase not initialised — call init_supabase() at startup")
    return _client


def verify_token(authorization: str) -> str:
    """Verify a Supabase JWT Bearer token and return the user's auth ID (sub)."""
    token = authorization.removeprefix("Bearer ").strip()
    settings = get_settings()
    try:
        payload = jwt.decode(
            token,
            settings.supabase_jwt_secret,
            algorithms=["HS256"],
            audience="authenticated",
        )
        return payload["sub"]
    except (JWTError, KeyError) as exc:
        raise HTTPException(status_code=401, detail="Invalid or expired token") from exc
