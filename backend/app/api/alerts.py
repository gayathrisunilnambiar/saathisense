from fastapi import APIRouter, Header, HTTPException
from ..core.supabase import get_db, verify_token
from ..core.firebase import send_fcm_message
from ..models.alert import Alert
from ..models.score import WellnessScore
from ..core.config import get_settings
from datetime import datetime, timezone
import logging

router = APIRouter()
logger = logging.getLogger(__name__)


@router.get("/api/alerts/{elder_uid}")
async def get_alerts(
    elder_uid: str,
    authorization: str = Header(...)
):
    verify_token(authorization)  # raises 401 on failure

    db = get_db()
    resp = (
        db.table("alerts")
        .select("*")
        .eq("elder_id", elder_uid)
        .order("created_at", desc=True)
        .limit(50)
        .execute()
    )
    return resp.data


def check_and_trigger_alert(elder_uid: str, today_score: WellnessScore, db) -> None:
    settings = get_settings()
    if today_score.confidence < settings.alert_confidence_threshold:
        return
    if today_score.prediction != -1:
        return

    recent_scores = _fetch_recent_scores(elder_uid, db, n=14)
    consecutive = _count_consecutive_anomalies(recent_scores)

    # Update consecutive count on today's wellness_score row.
    db.table("wellness_scores").update(
        {"consecutive_anomalous_days": consecutive}
    ).eq("elder_id", elder_uid).eq("date", today_score.date).execute()

    tier = _determine_tier(consecutive, settings)
    if tier is None:
        return

    last_alert = _fetch_last_alert(elder_uid, db)
    if last_alert:
        if last_alert.get("tier") == tier:
            last_created_str = last_alert.get("created_at", "")
            if last_created_str:
                last_created = datetime.fromisoformat(last_created_str)
                delta_days = (datetime.now(timezone.utc) - last_created).days
                if delta_days < settings.alert_cooldown_days:
                    return

    elder_profile = _fetch_elder_profile(elder_uid, db)
    family_uid = elder_profile.get("family_id", "")

    alert = Alert(
        elder_uid=elder_uid,
        tier=tier,
        consecutive_anomalous_days=consecutive,
        top_signal=today_score.top_signal,
        suggested_actions=_generate_suggestions(tier, today_score, elder_profile),
        created_at=datetime.now(timezone.utc),
        status="unread",
    )

    db.table("alerts").insert(
        {
            "elder_id": alert.elder_uid,
            "family_id": family_uid,
            "tier": alert.tier,
            "consecutive_anomalous_days": alert.consecutive_anomalous_days,
            "top_signal": alert.top_signal,
            "suggested_actions": alert.suggested_actions,
            "status": alert.status,
        }
    ).execute()

    if family_uid:
        tokens = _fetch_fcm_tokens(family_uid, db)
        _send_fcm_alert(tokens, alert)


def _fetch_recent_scores(elder_uid: str, db, n: int) -> list[dict]:
    resp = (
        db.table("wellness_scores")
        .select("date,prediction")
        .eq("elder_id", elder_uid)
        .order("date", desc=True)
        .limit(n)
        .execute()
    )
    return resp.data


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
    resp = (
        db.table("alerts")
        .select("tier,created_at")
        .eq("elder_id", elder_uid)
        .order("created_at", desc=True)
        .limit(1)
        .execute()
    )
    return resp.data[0] if resp.data else None


def _fetch_elder_profile(elder_uid: str, db) -> dict:
    user_resp = (
        db.table("users")
        .select("name,family_id")
        .eq("id", elder_uid)
        .maybe_single()
        .execute()
    )
    profile_resp = (
        db.table("elder_profiles")
        .select("interests")
        .eq("elder_id", elder_uid)
        .maybe_single()
        .execute()
    )
    profile: dict = {}
    if user_resp.data:
        profile["name"] = user_resp.data.get("name", "")
        profile["family_id"] = user_resp.data.get("family_id", "")
    if profile_resp.data:
        profile["interests"] = profile_resp.data.get("interests", [])
    return profile


def _generate_suggestions(tier: int, score: WellnessScore, profile: dict) -> list[str]:
    name = profile.get("name", "your elder")
    interests = profile.get("interests", [])
    interest = interests[0] if interests else "their favourite activity"

    base_suggestions = {
        1: [f"Give {name} a call today", "Send a voice note"],
        2: [
            "Plan a visit this weekend",
            f"Arrange an outing — {name} enjoys {interest}",
        ],
        3: [
            f"Visit {name} in person this week",
            f"Mention this to {name}'s doctor at the next appointment",
            "Consider a full GDS-15 screen",
        ],
    }
    return base_suggestions.get(tier, [])


def _fetch_fcm_tokens(family_uid: str, db) -> list[str]:
    resp = (
        db.table("users")
        .select("fcm_tokens")
        .eq("id", family_uid)
        .maybe_single()
        .execute()
    )
    if resp.data:
        return resp.data.get("fcm_tokens") or []
    return []


def _send_fcm_alert(tokens: list[str], alert: Alert) -> None:
    title = alert.get_notification_title()
    body = alert.get_notification_body()
    data = {
        "tier": str(alert.tier),
        "elderUid": alert.elder_uid,
        "title": title,
        "message": body,
    }
    for token in tokens:
        try:
            send_fcm_message(token, title, body, data)
        except Exception as e:
            logger.warning(f"FCM send failed for token ...{token[-6:]}: {e}")
