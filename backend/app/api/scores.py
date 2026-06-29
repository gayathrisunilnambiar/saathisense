from fastapi import APIRouter, Header, HTTPException
from ..core.firebase import get_db, verify_firebase_token
from ..models.score import WellnessScore

router = APIRouter()


@router.get("/api/scores/{elder_uid}")
async def get_scores(
    elder_uid: str,
    authorization: str = Header(...)
):
    try:
        uid = verify_firebase_token(authorization)
    except Exception:
        raise HTTPException(status_code=401, detail="Invalid token")

    db = get_db()

    # Verify requester is a family member of this elder
    family_doc = db.collection("users").document(uid).get()
    if not family_doc.exists:
        raise HTTPException(status_code=403, detail="Forbidden")
    if family_doc.get("elderUid") != elder_uid and family_doc.get("role") != "FAMILY":
        raise HTTPException(status_code=403, detail="Forbidden")

    scores_ref = db.collection("elders").document(elder_uid) \
        .collection("wellness_scores") \
        .order_by("date", direction="DESCENDING") \
        .limit(30)

    scores = []
    for doc in scores_ref.stream():
        data = doc.to_dict()
        scores.append(data)

    return scores
