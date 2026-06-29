from fastapi import APIRouter, Header, HTTPException
from ..core.firebase import get_db, verify_firebase_token
from ..models.alert import Alert
from ..models.score import WellnessScore
from ..core.config import get_settings
from firebase_admin import messaging
from datetime import datetime, timezone
import logging

router = APIRouter()
logger = logging.getLogger(__name__)


@router.get("/api/alerts/{elder_uid}")
async def get_alerts(
    elder_uid: str,
    authorization: str = Header(...)
):
    try:
        uid = verify_firebase_token(authorization)
    except Exception:
        raise HTTPException(status_code=401, detail="Invalid token")

    db = get_db()
    alerts_ref = db.collection("alerts") \
        .where("elder_uid", "==", elder_uid) \
        .order_by("created_at", direction="DESCENDING") \
        .limit(50)

    return [doc.to_dict() | {"id": doc.id} for doc in alerts_ref.stream()]


def check_and_trigger_alert(elder_uid: str, today_score: WellnessScore, db) -> None:
    settings = get_settings()
    if today_score.confidence < settings.alert_confidence_threshold:
        return
    if today_score.prediction != -1:
        return

    recent_scores = _fetch_recent_scores(elder_uid, db, n=14)
    consecutive = _count_consecutive_anomalies(recent_scores)

    tier = _determine_tier(consecutive, settings)
    if tier is None:
        return

    last_alert = _fetch_last_alert(elder_uid, db)
    if last_alert:
        last_tier = last_alert.get("tier")
        last_created = last_alert.get("created_at")
        if last_tier == tier and last_created:
            if isinstance(last_created, datetime):
                delta = (datetime.now(timezone.utc) - last_created.replace(tzinfo=timezone.utc)).days
            else:
                delta = (datetime.now(timezone.utc).timestamp() - last_created.timestamp()) / 86400
            if delta < settings.alert_cooldown_days:
                return

    elder_profile = _fetch_elder_profile(elder_uid, db)
    alert = Alert(
        elder_uid=elder_uid,
        tier=tier,
        consecutive_anomalous_days=consecutive,
        top_signal=today_score.top_signal,
        suggested_actions=_generate_suggestions(tier, today_score, elder_profile),
        created_at=datetime.now(timezone.utc),
        status="unread"
    )

    alert_ref = db.collection("alerts").add(alert.model_dump(mode="json"))

    family_uid = elder_profile.get("familyUid", "")
    if family_uid:
        tokens = _fetch_fcm_tokens(family_uid, db)
        _send_fcm_alert(tokens, alert)


def _fetch_recent_scores(elder_uid: str, db, n: int) -> list[dict]:
    docs = db.collection("elders").document(elder_uid) \
        .collection("wellness_scores") \
        .order_by("date", direction="DESCENDING") \
        .limit(n).stream()
    return [doc.to_dict() for doc in docs]


def _count_consecutive_anomalies(scores: list[dict]) -> int:
    count = 0
    for score in sorted(scores, key=lambda s: s.get("date", ""), reverse=True):
        if score.get("prediction") == -1:
            count += 1
        else:
            break
    return count


def _determine_tier(consecutive: int, settings) -> int | None:
    if consecutive >= settings.tier3_consecutive_days:
        return 3
    if consecutive >= settings.tier2_consecutive_days:
        return 2
    if consecutive >= settings.tier1_consecutive_days:
        return 1
    return None


def _fetch_last_alert(elder_uid: str, db) -> dict | None:
    docs = list(
        db.collection("alerts")
        .where("elder_uid", "==", elder_uid)
        .order_by("created_at", direction="DESCENDING")
        .limit(1).stream()
    )
    return docs[0].to_dict() if docs else None


def _fetch_elder_profile(elder_uid: str, db) -> dict:
    doc = db.collection("users").document(elder_uid).get()
    if doc.exists:
        data = doc.to_dict()
        profile = data.get("profile", {})
        profile["familyUid"] = data.get("familyUid", "")
        profile["name"] = data.get("name", "")
        return profile
    return {}


def _generate_suggestions(tier: int, score: WellnessScore, profile: dict) -> list[str]:
    name = profile.get("name", "your elder")
    interests = profile.get("interests", [])
    interest = interests[0] if interests else "their favourite activity"

    base_suggestions = {
        1: [f"Give {name} a call today", "Send a voice note"],
        2: [
            f"Plan a visit this weekend",
            f"Arrange an outing — {name} enjoys {interest}",
        ],
        3: [
            f"Visit {name} in person this week",
            f"Mention this to {name}'s doctor at the next appointment",
            "Consider a full GDS-15 screen",
        ]
    }
    return base_suggestions.get(tier, [])


def _fetch_fcm_tokens(family_uid: str, db) -> list[str]:
    tokens_ref = db.collection("users").document(family_uid) \
        .collection("fcmTokens").stream()
    return [doc.to_dict().get("token") for doc in tokens_ref if doc.to_dict().get("token")]


def _send_fcm_alert(tokens: list[str], alert: Alert) -> None:
    for token in tokens:
        try:
            message = messaging.Message(
                data={
                    "alertId": str(id(alert)),
                    "tier": str(alert.tier),
                    "elderUid": alert.elder_uid,
                    "message": alert.get_notification_body(),
                    "title": alert.get_notification_title(),
                },
                android=messaging.AndroidConfig(
                    priority="high",
                    notification=messaging.AndroidNotification(
                        title=alert.get_notification_title(),
                        body=alert.get_notification_body(),
                        color="#D4380D" if alert.tier == 3 else "#D46B08"
                    )
                ),
                token=token
            )
            messaging.send(message)
        except messaging.UnregisteredError:
            _remove_stale_token(token)
        except Exception as e:
            logger.warning(f"FCM send failed: {e}")


def _remove_stale_token(token: str) -> None:
    db = get_db()
    # Find and delete stale token across all users
    # In production, maintain a token index for efficient deletion
    pass
