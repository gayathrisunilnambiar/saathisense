import numpy as np
from sklearn.ensemble import IsolationForest
from .models.score import WellnessScore
from .api.alerts import check_and_trigger_alert
from .core.config import get_settings
import sys, os
sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))
from ml.baseline import UserBaseline, SIGNAL_FEATURES
from ml.conformal import CalibratedWellnessDetector
import logging

logger = logging.getLogger(__name__)


def _wellness_label(prediction: int, confidence: float, threshold: float) -> str:
    if prediction == 1:
        return "good"
    return "alert" if confidence >= threshold else "watch"


def run_wellness_pipeline(elder_uid: str, db) -> WellnessScore:
    settings = get_settings()

    baseline_model = UserBaseline(elder_uid)
    baseline_model.load_from_supabase(db)

    if len(baseline_model.signals) < settings.baseline_window_days:
        remaining = settings.baseline_window_days - len(baseline_model.signals)
        score = WellnessScore(
            elder_uid=elder_uid,
            date=baseline_model.signals[-1]["date"] if baseline_model.signals else "",
            prediction=1,
            confidence=0.0,
            delta_vector={},
            top_signal="",
            status="insufficient_data",
            days_remaining=remaining
        )
        return score

    baseline = baseline_model.compute_baseline(window=settings.baseline_window_days)
    today_signal = baseline_model.signals[-1]
    delta_vector = baseline_model.compute_delta(today_signal, baseline)

    signal_matrix = baseline_model.build_signal_matrix()

    base_detector = IsolationForest(
        n_estimators=100,
        contamination=settings.anomaly_contamination,
        random_state=42
    )
    detector = CalibratedWellnessDetector(base_detector)
    detector.fit_calibrate(signal_matrix)

    today_vector = np.array(list(delta_vector.values()))
    prediction, confidence = detector.predict_with_confidence(today_vector, alpha=0.1)

    top_signal = max(delta_vector, key=lambda k: abs(delta_vector[k]))

    score = WellnessScore(
        elder_uid=elder_uid,
        date=today_signal["date"],
        prediction=prediction,
        confidence=confidence,
        delta_vector=delta_vector,
        top_signal=top_signal,
        status="scored"
    )

    db.table("wellness_scores").upsert(
        {
            "elder_id": score.elder_uid,
            "date": score.date,
            "prediction": score.prediction,
            "confidence": score.confidence,
            "label": _wellness_label(
                score.prediction, score.confidence, settings.alert_confidence_threshold
            ),
            "delta_vector": score.delta_vector,
            "top_signal": score.top_signal or "",
            "consecutive_anomalous_days": 0,
        },
        on_conflict="elder_id,date",
    ).execute()

    check_and_trigger_alert(elder_uid, score, db)
    logger.info(
        f"Wellness scored for {elder_uid}: prediction={prediction}, confidence={confidence:.2f}"
    )

    return score
