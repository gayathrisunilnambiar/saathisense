from pydantic_settings import BaseSettings
from functools import lru_cache


class Settings(BaseSettings):
    # Supabase
    supabase_url: str = ""
    supabase_service_key: str = ""
    supabase_jwt_secret: str = ""
    # Firebase — kept only for FCM HTTP v1 API
    firebase_service_account_path: str = "./firebase-service-account.json"
    firebase_project_id: str = ""
    # WATI
    wati_api_token: str = ""
    wati_phone_number_id: str = ""
    # ML / alert tuning
    alert_confidence_threshold: float = 0.9
    anomaly_contamination: float = 0.1
    baseline_window_days: int = 21
    tier1_consecutive_days: int = 3
    tier2_consecutive_days: int = 7
    tier3_consecutive_days: int = 14
    alert_cooldown_days: int = 3

    class Config:
        env_file = ".env"
        env_file_encoding = "utf-8"


@lru_cache
def get_settings() -> Settings:
    return Settings()
