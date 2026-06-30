"""FCM push notifications via the FCM HTTP v1 API.
The service account JSON is the only remaining Firebase credential in the backend.
"""
import httpx
from google.oauth2 import service_account
import google.auth.transport.requests
from .config import get_settings
import logging

logger = logging.getLogger(__name__)

_FCM_SCOPES = ["https://www.googleapis.com/auth/firebase.messaging"]


def _get_access_token() -> str:
    settings = get_settings()
    creds = service_account.Credentials.from_service_account_file(
        settings.firebase_service_account_path,
        scopes=_FCM_SCOPES,
    )
    creds.refresh(google.auth.transport.requests.Request())
    return creds.token


def send_fcm_message(token: str, title: str, body: str, data: dict) -> None:
    """Send a single FCM notification to one device token."""
    settings = get_settings()
    access_token = _get_access_token()
    url = (
        f"https://fcm.googleapis.com/v1/projects/"
        f"{settings.firebase_project_id}/messages:send"
    )
    payload = {
        "message": {
            "token": token,
            "data": {k: str(v) for k, v in data.items()},
            "android": {
                "priority": "high",
                "notification": {
                    "title": title,
                    "body": body,
                    "color": "#D4380D" if str(data.get("tier")) == "3" else "#D46B08",
                },
            },
        }
    }
    with httpx.Client() as client:
        resp = client.post(
            url,
            json=payload,
            headers={"Authorization": f"Bearer {access_token}"},
        )
        resp.raise_for_status()
