from pydantic import BaseModel
from typing import Optional


class WellnessScore(BaseModel):
    elder_uid: str
    date: str
    prediction: int                  # -1 anomaly, 1 normal
    confidence: float                # MAPIE p-value
    delta_vector: dict[str, float]
    top_signal: str
    status: str = "scored"           # "insufficient_data" | "scored"
    days_remaining: Optional[int] = None

    def get_notification_title(self) -> str:
        return "SaathiSense Alert"

    def get_notification_body(self) -> str:
        return f"Wellness concern detected — main signal: {self.top_signal.replace('_delta', '').replace('_', ' ')}"
