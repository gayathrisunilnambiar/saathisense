from fastapi import APIRouter, Header, HTTPException
from ..core.supabase import get_db, verify_token

router = APIRouter()


@router.get("/api/scores/{elder_uid}")
async def get_scores(
    elder_uid: str,
    authorization: str = Header(...)
):
    uid = verify_token(authorization)  # raises 401 on failure

    db = get_db()

    # Verify the requester is the family member linked to this elder.
    user_resp = (
        db.table("users")
        .select("role,elder_id")
        .eq("id", uid)
        .maybe_single()
        .execute()
    )
    user = user_resp.data
    if not user or user.get("role") != "FAMILY" or user.get("elder_id") != elder_uid:
        raise HTTPException(status_code=403, detail="Forbidden")

    resp = (
        db.table("wellness_scores")
        .select("*")
        .eq("elder_id", elder_uid)
        .order("date", desc=True)
        .limit(30)
        .execute()
    )
    return resp.data
