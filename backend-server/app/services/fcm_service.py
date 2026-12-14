import logging
from pathlib import Path

from app.core.config import get_settings

logger = logging.getLogger(__name__)
_fcm_initialized = False


def send_grade_approved_notification(
    fcm_token: str | None,
    assignment_title: str,
    final_score: float,
) -> bool:
    """Send FCM push notification when a lecturer/admin approves a submission."""
    global _fcm_initialized
    if not fcm_token:
        return False

    settings = get_settings()
    creds_path = settings.FCM_CREDENTIALS_PATH
    if not creds_path or not Path(creds_path).exists():
        logger.info(
            "FCM credentials not configured; skipped push to token=%s... (title=%s, score=%.1f)",
            fcm_token[:12],
            assignment_title,
            final_score,
        )
        return False

    try:
        import firebase_admin  # type: ignore
        from firebase_admin import credentials, messaging  # type: ignore

        if not _fcm_initialized and not firebase_admin._apps:
            cred = credentials.Certificate(creds_path)
            firebase_admin.initialize_app(cred)
            _fcm_initialized = True

        msg = messaging.Message(
            notification=messaging.Notification(
                title="Bài tập đã được Giảng viên chấm điểm",
                body=f"{assignment_title}: Điểm chính thức {final_score:.1f}/100",
            ),
            data={"assignment_title": assignment_title, "final_score": str(final_score)},
            token=fcm_token,
        )
        messaging.send(msg)
        return True
    except Exception as exc:
        logger.warning("Failed to send FCM notification: %s", exc)
        return False
