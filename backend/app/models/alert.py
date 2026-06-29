from pydantic import BaseModel
from datetime import datetime
from typing import Optional


class Alert(BaseModel):
    elder_uid: str
    tier: int                           # 1, 2, or 3
    consecutive_anomalous_days: int
    top_signal: str
    suggested_actions: list[str]
    created_at: datetime
    status: str = "unread"             # unread | read | claimed | resolved
    claimed_by: Optional[str] = None
    claimed_by_name: Optional[str] = None
    claimed_action: Optional[str] = None
    claimed_at: Optional[datetime] = None
    outcome: Optional[str] = None
    resolved_at: Optional[datetime] = None

    def get_notification_title(self) -> str:
        badges = {1: "🟡", 2: "🟠", 3: "🔴"}
        return f"SaathiSense {badges.get(self.tier, '')} Alert"

    def get_notification_body(self) -> str:
        templates = {
            1: "{n} days of unusual patterns — consider calling today.",
            2: "{n} days of lower wellness — a visit or outing may help.",
            3: "{n} days of concern — consider raising with their doctor.",
        }
        template = templates.get(self.tier, "Wellness concern detected.")
        return template.format(n=self.consecutive_anomalous_days)
