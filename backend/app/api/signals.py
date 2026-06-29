from fastapi import APIRouter, Header, HTTPException, BackgroundTasks
from ..models.signal import SignalBatchRequest
from ..core.firebase import get_db, verify_firebase_token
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
    try:
        uid = verify_firebase_token(authorization)
    except Exception:
        raise HTTPException(status_code=401, detail="Invalid token")

    db = get_db()
    settings = get_settings()

    elder_uids = set()
    for signal in request.signals:
        if signal.elder_uid != uid:
            raise HTTPException(status_code=403, detail="Cannot upload signals for another user")

        signal_dict = signal.model_dump()
        db.collection("elders").document(signal.elder_uid) \
            .collection("signals").document(signal.date) \
            .set(signal_dict)
        elder_uids.add(signal.elder_uid)

    # Trigger ML pipeline for each elder in the background
    for elder_uid in elder_uids:
        signal_count = len(
            db.collection("elders").document(elder_uid)
            .collection("signals").get()
        )
        if signal_count >= settings.baseline_window_days:
            background_tasks.add_task(run_ml_for_elder, elder_uid)

    return {"status": "ok", "processed": len(request.signals)}


def run_ml_for_elder(elder_uid: str):
    try:
        from .ml_pipeline import run_wellness_pipeline
        db = get_db()
        run_wellness_pipeline(elder_uid, db)
    except Exception as e:
        logger.error(f"ML pipeline failed for {elder_uid}: {e}")
