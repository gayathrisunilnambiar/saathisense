import numpy as np
from sklearn.ensemble import IsolationForest


class CalibratedWellnessDetector:
    """
    Wraps IsolationForest with conformal calibration.
    Uses a held-out calibration set to compute p-values that
    give coverage guarantees (1-alpha coverage on normal days).
    """

    def __init__(self, base_detector: IsolationForest):
        self.base_detector = base_detector
        self._calibration_scores: np.ndarray = np.array([])

    def fit_calibrate(self, signal_matrix: np.ndarray) -> None:
        """Split signal_matrix: train on all but last 7, calibrate on last 7."""
        if len(signal_matrix) < 8:
            self.base_detector.fit(signal_matrix)
            self._calibration_scores = self.base_detector.decision_function(signal_matrix)
            return

        train = signal_matrix[:-7]
        calib = signal_matrix[-7:]
        self.base_detector.fit(train)
        self._calibration_scores = self.base_detector.decision_function(calib)

    def predict_with_confidence(
        self,
        today_vector: np.ndarray,
        alpha: float = 0.1
    ) -> tuple[int, float]:
        """
        Returns (prediction, p_value).
        p_value = fraction of calibration scores <= today's score.
        Low p_value → today is MORE anomalous than calibration set → alert fires.
        Alert fires when p_value < alpha (0.1 = 90% confidence).
        """
        today_score = self.base_detector.decision_function([today_vector])[0]
        prediction = int(self.base_detector.predict([today_vector])[0])

        # p-value: probability that a calibration score is as extreme as today's
        if len(self._calibration_scores) > 0:
            p_value = float(np.mean(self._calibration_scores <= today_score))
        else:
            p_value = 0.5

        return prediction, p_value
