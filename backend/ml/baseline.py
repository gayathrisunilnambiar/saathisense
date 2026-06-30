import numpy as np
import pandas as pd
from typing import Optional


SIGNAL_FEATURES = [
    "mood_score",
    "gds3_score",
    "entertainment_min",
    "social_min",
    "total_screen_min",
    "call_count",
    "call_duration_min",
    "first_unlock_hour",
]

EPSILON = 1e-6


class UserBaseline:
    def __init__(self, elder_uid: str):
        self.elder_uid = elder_uid
        self.signals: list[dict] = []

    def load_from_supabase(self, db) -> None:
        resp = (
            db.table("daily_signals")
            .select("date,mood_score,gds3_score,entertainment_min,social_min,"
                    "total_screen_min,call_count,call_duration_min,first_unlock_hour")
            .eq("elder_id", self.elder_uid)
            .order("date")
            .limit(60)
            .execute()
        )
        self.signals = resp.data

    def compute_baseline(self, window: int = 21) -> dict:
        """Rolling mean + std over the baseline window, excluding sentinel -1 values."""
        baseline_signals = self.signals[:window]
        result = {}
        for feature in SIGNAL_FEATURES:
            values = [
                s[feature] for s in baseline_signals
                if s.get(feature, -1) != -1
            ]
            if values:
                result[f"{feature}_mean"] = float(np.mean(values))
                result[f"{feature}_std"] = float(np.std(values))
            else:
                result[f"{feature}_mean"] = 0.0
                result[f"{feature}_std"] = 1.0
        return result

    def compute_delta(self, today_signal: dict, baseline: dict) -> dict:
        """Z-score normalise today relative to personal baseline."""
        delta = {}
        for feature in SIGNAL_FEATURES:
            value = today_signal.get(feature, -1)
            mean = baseline.get(f"{feature}_mean", 0.0)
            std = baseline.get(f"{feature}_std", 1.0)
            if value == -1:
                delta[f"{feature}_delta"] = 0.0  # missing — treat as neutral
            else:
                delta[f"{feature}_delta"] = (value - mean) / (std + EPSILON)
        return delta

    def build_signal_matrix(self) -> np.ndarray:
        """Build feature matrix from all loaded signals."""
        baseline = self.compute_baseline()
        rows = []
        for signal in self.signals:
            delta = self.compute_delta(signal, baseline)
            rows.append(list(delta.values()))
        return np.array(rows)
