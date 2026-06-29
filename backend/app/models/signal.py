from pydantic import BaseModel
from typing import Optional


class DailySignalDto(BaseModel):
    date: str                        # "YYYY-MM-DD"
    elder_uid: str
    mood_score: float                # 1-5, -1 if missing
    gds3_score: float                # 0-3, -1 if missing
    entertainment_min: float
    social_min: float
    total_screen_min: float
    call_count: int
    call_duration_min: float
    first_unlock_hour: float         # -1 if unavailable


class SignalBatchRequest(BaseModel):
    signals: list[DailySignalDto]
