import firebase_admin
from firebase_admin import credentials, firestore, messaging, auth
from .config import get_settings

_db = None


def init_firebase():
    global _db
    settings = get_settings()
    if not firebase_admin._apps:
        cred = credentials.Certificate(settings.firebase_service_account_path)
        firebase_admin.initialize_app(cred)
    _db = firestore.client()


def get_db():
    if _db is None:
        raise RuntimeError("Firebase not initialised — call init_firebase() at startup")
    return _db


def verify_firebase_token(authorization: str) -> str:
    """Verify Bearer token and return uid."""
    token = authorization.replace("Bearer ", "").strip()
    decoded = auth.verify_id_token(token)
    return decoded["uid"]
