from fastapi import APIRouter, Request, HTTPException
from ..core.supabase import get_db
from datetime import date
import logging

router = APIRouter()
logger = logging.getLogger(__name__)

# GDS-3 scoring: Q1 No=1, Q2 Yes=1, Q3 No=1
_QUESTION_FIELD = {"1": "q1_yes", "2": "q2_yes", "3": "q3_yes"}


@router.post("/webhook/wati")
async def wati_webhook(request: Request):
    """Receives a WhatsApp button reply from WATI and stores the GDS-3 answer."""
    try:
        payload = await request.json()
    except Exception:
        raise HTTPException(status_code=400, detail="Invalid JSON")

    button_reply = (
        payload.get("interactive", {}).get("button_reply", {})
        or payload.get("button_reply", {})
    )
    reply_id = button_reply.get("id", "")

    if not reply_id.startswith("gds_"):
        return {"status": "ignored"}

    # Expected format: gds_{q_num}_{yes|no}_{elder_uid}
    parts = reply_id.split("_")
    if len(parts) < 4:
        return {"status": "ignored"}

    q_num = parts[1]
    answer = parts[2]
    elder_uid = "_".join(parts[3:])

    field_name = _QUESTION_FIELD.get(q_num)
    if field_name is None:
        return {"status": "ignored"}

    today = date.today().isoformat()
    db = get_db()

    # Upsert the single answered question; other columns keep their existing values.
    db.table("gds_responses").upsert(
        {
            "elder_id": elder_uid,
            "date": today,
            field_name: (answer == "yes"),
        },
        on_conflict="elder_id,date",
    ).execute()

    logger.info(f"GDS response stored for {elder_uid}: Q{q_num}={answer}")
    return {"status": "ok"}
