"""
Pilot setup utilities for SaathiSense research.
Run these scripts from the research/ directory with Firebase Admin SDK configured.
"""

import os
import csv
import json
import random
import string
from datetime import date, datetime
from pathlib import Path

# Initialise Firebase Admin
import firebase_admin
from firebase_admin import credentials, firestore, auth

_db = None


def init_firebase(service_account_path: str):
    global _db
    cred = credentials.Certificate(service_account_path)
    firebase_admin.initialize_app(cred)
    _db = firestore.client()
    print("Firebase initialised.")
    return _db


def get_db():
    if _db is None:
        raise RuntimeError("Call init_firebase() first")
    return _db


# --- 1. Participant Enrollment ---

def enroll_participant(
    participant_id: str,
    elder_name: str,
    elder_age: int,
    family_contact_email: str,
    family_contact_phone: str,
    languages: list[str],
    neighbourhood: str,
    interests: list[str]
) -> dict:
    """
    Creates Firebase accounts for a participant family and elder.
    Returns enrollment record with join code.
    """
    db = get_db()

    # Create family account
    family_user = auth.create_user(
        email=family_contact_email,
        email_verified=False,
        display_name=f"Family-{participant_id}"
    )

    # Write family document
    db.collection("users").document(family_user.uid).set({
        "role": "FAMILY",
        "email": family_contact_email,
        "participantId": participant_id,
        "createdAt": datetime.utcnow().isoformat()
    })

    # Generate join code
    join_code = _generate_code()
    elder_profile = {
        "name": elder_name,
        "age": elder_age,
        "phone": family_contact_phone,
        "languages": languages,
        "neighbourhood": neighbourhood,
        "interests": interests,
        "mobilityLevel": "Mobile"
    }

    db.collection("family_links").document(join_code).set({
        "familyUid": family_user.uid,
        "elderName": elder_name,
        "elderProfile": elder_profile,
        "createdAt": datetime.utcnow().isoformat(),
        "used": False
    })

    # Write research metadata
    db.collection("research").document(participant_id).set({
        "participantId": participant_id,
        "familyUid": family_user.uid,
        "elderName": elder_name,
        "enrolledAt": datetime.utcnow().isoformat(),
        "pilotWeek": 0,
        "gds15Collected": []
    })

    record = {
        "participant_id": participant_id,
        "family_uid": family_user.uid,
        "join_code": join_code,
        "elder_name": elder_name,
        "enrolled_at": date.today().isoformat()
    }

    # Append to enrollment CSV
    _append_to_csv("data/enrollment.csv", record)
    print(f"Enrolled participant {participant_id} — join code: {join_code}")
    return record


# --- 2. GDS-15 Collection ---

GDS15_QUESTIONS = [
    "Are you basically satisfied with your life?",
    "Have you dropped many of your activities and interests?",
    "Do you feel that your life is empty?",
    "Do you often get bored?",
    "Are you in good spirits most of the time?",
    "Are you afraid that something bad is going to happen to you?",
    "Do you feel happy most of the time?",
    "Do you often feel helpless?",
    "Do you prefer to stay at home rather than going out and doing new things?",
    "Do you feel you have more problems with memory than most?",
    "Do you think it is wonderful to be alive now?",
    "Do you feel pretty worthless the way you are now?",
    "Do you feel full of energy?",
    "Do you feel that your situation is hopeless?",
    "Do you think that most people are better off than you are?",
]

# GDS-15 scoring: answers indicating depression
GDS15_DEPRESSED_ANSWERS = {
    1: "no", 2: "yes", 3: "yes", 4: "yes", 5: "no",
    6: "yes", 7: "no", 8: "yes", 9: "yes", 10: "yes",
    11: "no", 12: "yes", 13: "no", 14: "yes", 15: "yes"
}


def collect_gds15_manual(participant_id: str, week: int, answers: list[str]) -> int:
    """
    Stores GDS-15 responses and computes score.
    answers: list of 15 "yes"/"no" strings.
    Returns total score (0-15; >=5 suggests depression).
    """
    if len(answers) != 15:
        raise ValueError("Exactly 15 answers required")

    db = get_db()
    score = sum(
        1 for i, ans in enumerate(answers, start=1)
        if ans.lower() == GDS15_DEPRESSED_ANSWERS[i]
    )

    responses = {f"q{i}": ans for i, ans in enumerate(answers, start=1)}
    responses["total_score"] = score
    responses["week"] = week
    responses["collected_at"] = datetime.utcnow().isoformat()

    db.collection("research").document(participant_id) \
        .collection("gds15").document(f"week_{week}") \
        .set(responses)

    db.collection("research").document(participant_id).update({
        "gds15Collected": firestore.ArrayUnion([f"week_{week}"])
    })

    print(f"GDS-15 stored for {participant_id} week {week}: score={score}/15")
    return score


# --- 3. Data Export ---

def export_pilot_data(output_path: str = "data/pilot_export.csv") -> None:
    """
    Exports all signals + wellness scores + GDS ground truth for analysis.
    Anonymises: uses participant_id, not elder_uid.
    """
    db = get_db()
    Path("data").mkdir(exist_ok=True)

    rows = []
    research_docs = db.collection("research").stream()

    for research_doc in research_docs:
        participant_id = research_doc.id
        data = research_doc.to_dict()
        family_uid = data.get("familyUid", "")

        # Get elder UID
        family_doc = db.collection("users").document(family_uid).get()
        if not family_doc.exists:
            continue
        elder_uid = family_doc.to_dict().get("elderUid", "")
        if not elder_uid:
            continue

        # Fetch signals
        signals = {
            doc.id: doc.to_dict()
            for doc in db.collection("elders").document(elder_uid)
            .collection("signals").stream()
        }

        # Fetch wellness scores
        scores = {
            doc.id: doc.to_dict()
            for doc in db.collection("elders").document(elder_uid)
            .collection("wellness_scores").stream()
        }

        # Fetch GDS-15 per week
        gds15 = {
            doc.id: doc.to_dict()
            for doc in db.collection("research").document(participant_id)
            .collection("gds15").stream()
        }

        for date_str, signal in sorted(signals.items()):
            score = scores.get(date_str, {})
            # Find GDS-15 for this date's pilot week (rough mapping)
            gds15_score = _find_gds15_for_date(date_str, gds15)

            rows.append({
                "date": date_str,
                "participant_id": participant_id,
                "mood_score": signal.get("mood_score", -1),
                "gds3_score": signal.get("gds3_score", -1),
                "entertainment_min": signal.get("entertainment_min", 0),
                "social_min": signal.get("social_min", 0),
                "call_count": signal.get("call_count", 0),
                "first_unlock_hour": signal.get("first_unlock_hour", -1),
                "wellness_score": score.get("confidence", None),
                "anomaly_flag": 1 if score.get("prediction") == -1 else 0,
                "gds15_score_week": gds15_score
            })

    if not rows:
        print("No data to export.")
        return

    with open(output_path, "w", newline="", encoding="utf-8") as f:
        writer = csv.DictWriter(f, fieldnames=rows[0].keys())
        writer.writeheader()
        writer.writerows(rows)

    print(f"Exported {len(rows)} rows to {output_path}")


def _find_gds15_for_date(date_str: str, gds15: dict) -> int | None:
    """Map a signal date to the most recent GDS-15 score."""
    try:
        target = date.fromisoformat(date_str)
        for week_key in sorted(gds15.keys(), reverse=True):
            collected_str = gds15[week_key].get("collected_at", "")
            if collected_str:
                collected = date.fromisoformat(collected_str[:10])
                if collected <= target:
                    return gds15[week_key].get("total_score")
    except Exception:
        pass
    return None


def _generate_code(length: int = 6) -> str:
    return "".join(random.choices(string.digits, k=length))


def _append_to_csv(path: str, record: dict) -> None:
    Path(path).parent.mkdir(parents=True, exist_ok=True)
    file_exists = Path(path).exists()
    with open(path, "a", newline="", encoding="utf-8") as f:
        writer = csv.DictWriter(f, fieldnames=record.keys())
        if not file_exists:
            writer.writeheader()
        writer.writerow(record)


if __name__ == "__main__":
    import argparse
    parser = argparse.ArgumentParser(description="SaathiSense pilot setup")
    parser.add_argument("--service-account", required=True)
    parser.add_argument("--action", choices=["export"], default="export")
    args = parser.parse_args()

    init_firebase(args.service_account)
    if args.action == "export":
        export_pilot_data()
