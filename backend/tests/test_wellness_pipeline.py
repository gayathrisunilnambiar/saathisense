import pytest
import numpy as np
import sys
import os

sys.path.insert(0, os.path.join(os.path.dirname(__file__), "../.."))

from backend.ml.baseline import UserBaseline, SIGNAL_FEATURES
from backend.ml.conformal import CalibratedWellnessDetector
from sklearn.ensemble import IsolationForest
import datetime


def make_normal_signal(date_str: str, mood: float = 3.0) -> dict:
    return {
        "date": date_str,
        "mood_score": mood,
        "gds3_score": 0.0,
        "entertainment_min": 90.0,
        "social_min": 30.0,
        "total_screen_min": 180.0,
        "call_count": 3,
        "call_duration_min": 20.0,
        "first_unlock_hour": 7.5,
    }


def generate_signals(n: int, mood: float = 3.0) -> list[dict]:
    base = datetime.date(2025, 8, 1)
    return [
        make_normal_signal((base + datetime.timedelta(days=i)).isoformat(), mood=mood)
        for i in range(n)
    ]


class TestBaselineComputation:
    def test_mean_std_computed_correctly(self):
        signals = generate_signals(30)
        baseline_model = UserBaseline("test_uid")
        baseline_model.signals = signals

        baseline = baseline_model.compute_baseline(window=21)

        assert "mood_score_mean" in baseline
        assert abs(baseline["mood_score_mean"] - 3.0) < 0.01
        assert baseline["entertainment_min_mean"] == pytest.approx(90.0, abs=0.1)
        assert baseline["call_count_mean"] == pytest.approx(3.0, abs=0.1)

    def test_delta_zero_for_average_day(self):
        signals = generate_signals(30)
        baseline_model = UserBaseline("test_uid")
        baseline_model.signals = signals

        baseline = baseline_model.compute_baseline()
        today = make_normal_signal("2025-09-01")
        delta = baseline_model.compute_delta(today, baseline)

        # Average day should have near-zero delta on all features
        for key, val in delta.items():
            assert abs(val) < 0.5, f"{key} delta too large: {val}"

    def test_missing_signal_uses_sentinel(self):
        signals = generate_signals(30)
        baseline_model = UserBaseline("test_uid")
        baseline_model.signals = signals

        baseline = baseline_model.compute_baseline()
        today = make_normal_signal("2025-09-01")
        today["mood_score"] = -1  # no check-in
        delta = baseline_model.compute_delta(today, baseline)

        assert delta["mood_score_delta"] == 0.0  # sentinel → neutral


class TestAnomalyDetection:
    def test_anomaly_detected_on_multi_signal_dip(self):
        normal_signals = generate_signals(21)
        baseline_model = UserBaseline("test_uid")
        baseline_model.signals = normal_signals

        signal_matrix = baseline_model.build_signal_matrix()

        detector = CalibratedWellnessDetector(
            IsolationForest(n_estimators=100, contamination=0.1, random_state=42)
        )
        detector.fit_calibrate(signal_matrix)

        # Extreme anomaly: mood=1, no screen time, no calls
        anomalous = {
            "date": "2025-09-01",
            "mood_score": 1.0,
            "gds3_score": 3.0,
            "entertainment_min": 0.0,
            "social_min": 0.0,
            "total_screen_min": 5.0,
            "call_count": 0,
            "call_duration_min": 0.0,
            "first_unlock_hour": 11.0,
        }
        baseline = baseline_model.compute_baseline()
        delta = baseline_model.compute_delta(anomalous, baseline)
        today_vector = np.array(list(delta.values()))

        prediction, confidence = detector.predict_with_confidence(today_vector)
        assert prediction == -1, "Expected anomaly prediction"

    def test_normal_day_not_flagged(self):
        signals = generate_signals(25)
        baseline_model = UserBaseline("test_uid")
        baseline_model.signals = signals
        signal_matrix = baseline_model.build_signal_matrix()

        detector = CalibratedWellnessDetector(
            IsolationForest(n_estimators=100, contamination=0.1, random_state=42)
        )
        detector.fit_calibrate(signal_matrix)

        normal = make_normal_signal("2025-09-01")
        baseline = baseline_model.compute_baseline()
        delta = baseline_model.compute_delta(normal, baseline)
        today_vector = np.array(list(delta.values()))

        prediction, _ = detector.predict_with_confidence(today_vector)
        assert prediction == 1, "Normal day should not be flagged"


class TestConformalCoverage:
    def test_false_positive_rate_acceptable(self):
        """On held-out normal days, false positive rate < 0.15."""
        all_signals = generate_signals(35)
        baseline_model = UserBaseline("test_uid")
        baseline_model.signals = all_signals[:28]
        baseline = baseline_model.compute_baseline()
        signal_matrix = baseline_model.build_signal_matrix()

        detector = CalibratedWellnessDetector(
            IsolationForest(n_estimators=100, contamination=0.1, random_state=42)
        )
        detector.fit_calibrate(signal_matrix)

        false_positives = 0
        held_out = all_signals[28:]
        for signal in held_out:
            delta = baseline_model.compute_delta(signal, baseline)
            vec = np.array(list(delta.values()))
            pred, conf = detector.predict_with_confidence(vec)
            if pred == -1 and conf < 0.1:
                false_positives += 1

        fpr = false_positives / max(len(held_out), 1)
        assert fpr < 0.15, f"False positive rate too high: {fpr:.2f}"


class TestAlertTierLogic:
    def _make_score(self, prediction: int, confidence: float = 0.95) -> dict:
        return {"prediction": prediction, "confidence": confidence, "date": "2025-09-01"}

    def test_tier_1_after_3_consecutive(self):
        from backend.app.api.alerts import _count_consecutive_anomalies, _determine_tier
        from backend.app.core.config import get_settings
        settings = get_settings()

        scores = [self._make_score(-1)] * 3
        consecutive = _count_consecutive_anomalies(scores)
        assert consecutive == 3
        assert _determine_tier(consecutive, settings) == 1

    def test_tier_2_after_7_consecutive(self):
        from backend.app.api.alerts import _count_consecutive_anomalies, _determine_tier
        from backend.app.core.config import get_settings
        settings = get_settings()

        scores = [self._make_score(-1)] * 7
        consecutive = _count_consecutive_anomalies(scores)
        assert _determine_tier(consecutive, settings) == 2

    def test_tier_3_after_14_consecutive(self):
        from backend.app.api.alerts import _count_consecutive_anomalies, _determine_tier
        from backend.app.core.config import get_settings
        settings = get_settings()

        scores = [self._make_score(-1)] * 14
        consecutive = _count_consecutive_anomalies(scores)
        assert _determine_tier(consecutive, settings) == 3

    def test_counter_resets_after_normal_day(self):
        from backend.app.api.alerts import _count_consecutive_anomalies
        # 2 anomalies, 1 normal, 2 anomalies → consecutive = 2, not 4
        scores = [
            self._make_score(-1),
            self._make_score(-1),
            self._make_score(1),
            self._make_score(-1),
            self._make_score(-1),
        ]
        # Scores come newest-first
        consecutive = _count_consecutive_anomalies(list(reversed(scores)))
        assert consecutive == 2
