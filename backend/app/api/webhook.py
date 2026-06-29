from fastapi import APIRouter, Request, HTTPException
from ..core.firebase import get_db
import logging

router = APIRouter()
logger = logging.getLogger(__name__)

# GDS-3 scoring: Q1 No=1, Q2 Yes=1, Q3 No=1
GDS_SCORING = {
    "1_no": 1,   # Q1: Not satisfied with life
    "1_yes": 0,
    "2_yes": 1,  # Q2: Life feels empty
    "2_no": 0,
    "3_no": 1,   # Q3: Not happy most of the time
    "3_yes": 0,
}


@router.post("/webhook/wati")
async def wati_webhook(request: Request):
    """Receives WhatsApp reply from WATI and stores GDS-3 response."""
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

    # Expected format: gds_{q_num}_{yes/no}_{elder_uid}
    parts = reply_id.split("_")
    if len(parts) < 4:
        return {"status": "ignored"}

    q_num = parts[1]
    answer = parts[2]
    elder_uid = "_".join(parts[3:])

    score_key = f"{q_num}_{answer}"
    score = GDS_SCORING.get(score_key, 0)

    db = get_db()
    from datetime import date
    today = date.today().isoformat()

    doc_ref = db.collection("elders").document(elder_uid) \
        .collection("gds_responses").document(today)

    existing = doc_ref.get()
    current = existing.to_dict() if existing.exists else {}
    current[f"q{q_num}_answer"] = answer
    current[f"q{q_num}_score"] = score
    current["elder_uid"] = elder_uid
    current["date"] = today

    # Compute total when all 3 answers received
    if all(f"q{i}_score" in current for i in range(1, 4)):
        current["total_score"] = sum(current[f"q{i}_score"] for i in range(1, 4))

    doc_ref.set(current, merge=True)
    logger.info(f"GDS response stored for {elder_uid}: Q{q_num}={answer} (score={score})")

    return {"status": "ok"}
