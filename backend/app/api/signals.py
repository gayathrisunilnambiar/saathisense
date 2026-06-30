from fastapi import APIRouter, Header, HTTPException, BackgroundTasks
from ..models.signal import SignalBatchRequest
from ..core.supabase import get_db, verify_token
from ..core.config import get_settings
import logging

router = APIRouter()
logger = logging.getLogger(__name__)


@router.post("/api/signals/batch")
async def upload_signals(
    request: SignalBatchRequest,
    background_tasks: BackgroundTasks,
    authorization: str = Header(...)
):
    uid = verify_token(authorization)  # raises 401 on failure

    db = get_db()
    settings = get_settings()

    elder_uids = set()
    for signal in request.signals:
        if signal.elder_uid != uid:
            raise HTTPException(status_code=403, detail="Cannot upload signals for another user")

        db.table("daily_signals").upsert(
            {
                "elder_id": signal.elder_uid,
                "date": signal.date,
                "mood_score": signal.mood_score,
                "gds3_score": signal.gds3_score,
                "entertainment_min": signal.entertainment_min,
                "social_min": signal.social_min,
                "total_screen_min": signal.total_screen_min,
                "call_count": signal.call_count,
                "call_duration_min": signal.call_duration_min,
                "first_unlock_hour": signal.first_unlock_hour,
            },
            on_conflict="elder_id,date",
        ).execute()
        elder_uids.add(signal.elder_uid)

    for elder_uid in elder_uids:
        resp = (
            db.table("daily_signals")
            .select("id", count="exact")
            .eq("elder_id", elder_uid)
            .execute()
        )
        if (resp.count or 0) >= settings.baseline_window_days:
            background_tasks.add_task(run_ml_for_elder, elder_uid)

    return {"status": "ok", "processed": len(request.signals)}


def run_ml_for_elder(elder_uid: str):
    try:
        from ..ml_pipeline import run_wellness_pipeline
        db = get_db()
        run_wellness_pipeline(elder_uid, db)
    except Exception as e:
        logger.error(f"ML pipeline failed for {elder_uid}: {e}")
