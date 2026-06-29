import numpy as np
from sklearn.ensemble import IsolationForest
from typing import Optional


class WellnessAnomalyDetector:
    def __init__(self, contamination: float = 0.1):
        self.contamination = contamination
        self.models: dict[str, IsolationForest] = {}

    def fit(self, elder_uid: str, signal_matrix: np.ndarray) -> None:
        model = IsolationForest(
            n_estimators=100,
            contamination=self.contamination,
            random_state=42
        )
        model.fit(signal_matrix)
        self.models[elder_uid] = model

    def score(self, elder_uid: str, today_vector: np.ndarray) -> float:
        """Lower = more anomalous (IsolationForest convention)."""
        model = self.models[elder_uid]
        return float(model.decision_function([today_vector])[0])

    def predict(self, elder_uid: str, today_vector: np.ndarray) -> int:
        """-1 = anomaly, 1 = normal."""
        return int(self.models[elder_uid].predict([today_vector])[0])

    def feature_importances(self, elder_uid: str) -> dict[str, float]:
        """Approximate feature importances via mean depth in trees."""
        model = self.models.get(elder_uid)
        if model is None:
            return {}
        depths = np.mean(
            [tree.decision_path(np.zeros((1, model.n_features_in_))).toarray().sum(axis=1)
             for tree in model.estimators_],
            axis=0
        )
        return {f"feature_{i}": float(d) for i, d in enumerate(depths)}
