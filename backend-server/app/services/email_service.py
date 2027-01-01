import asyncio
import base64
import logging
import time
import weakref
from email.header import Header
from email.mime.multipart import MIMEMultipart
from email.mime.text import MIMEText
from email.utils import formataddr

import httpx

from app.core.config import Settings, get_settings

logger = logging.getLogger(__name__)

GOOGLE_OAUTH_TOKEN_URL = "https://oauth2.googleapis.com/token"
GMAIL_SEND_URL = "https://gmail.googleapis.com/gmail/v1/users/me/messages/send"

_token_locks: weakref.WeakKeyDictionary[asyncio.AbstractEventLoop, asyncio.Lock] = (
    weakref.WeakKeyDictionary()
)
_cached_access_token: str | None = None
_cached_expires_at: float = 0.0


def _get_token_lock() -> asyncio.Lock:
    loop = asyncio.get_running_loop()
    lock = _token_locks.get(loop)
    if lock is None:
        lock = asyncio.Lock()
        _token_locks[loop] = lock
    return lock


def reset_email_token_cache() -> None:
    """Clear in-memory cached Gmail OAuth access token (for automated tests)."""
    global _cached_access_token, _cached_expires_at
    _cached_access_token = None
    _cached_expires_at = 0.0


def _is_gmail_configured(settings: Settings) -> bool:
    return all(
        (
            settings.GMAIL_CLIENT_ID.strip(),
            settings.GMAIL_CLIENT_SECRET.strip(),
            settings.GMAIL_REFRESH_TOKEN.strip(),
            settings.GMAIL_SENDER_EMAIL.strip(),
        )
    )


def _build_otp_raw_message(sender_name: str, sender_email: str, to_email: str, otp: str) -> str:
    msg = MIMEMultipart("alternative")
    encoded_sender = str(Header(sender_name or "English For Everyone", "utf-8"))
    msg["From"] = formataddr((encoded_sender, sender_email))
    msg["To"] = to_email
    msg["Subject"] = Header("Mã OTP đặt lại mật khẩu — English For Everyone", "utf-8")

    plain_body = (
        "Xin chào,\n\n"
        "Bạn vừa yêu cầu đặt lại mật khẩu cho tài khoản English For Everyone.\n"
        f"Mã OTP xác nhận của bạn là: {otp}\n\n"
        "Mã này có hiệu lực trong 5 phút.\n"
        "Lưu ý bảo mật: Tuyệt đối không chia sẻ mã này cho bất kỳ ai.\n"
        "Nếu bạn không thực hiện yêu cầu này, vui lòng bỏ qua email.\n\n"
        "Trân trọng,\n"
        "Đội ngũ English For Everyone"
    )

    html_body = f"""\
<!DOCTYPE html>
<html lang="vi">
<body style="margin:0;padding:24px;background:#f4f7fb;font-family:Arial,Helvetica,sans-serif;color:#1e293b;">
  <div style="max-width:480px;margin:0 auto;background:#ffffff;border-radius:14px;border:1px solid #e2e8f0;padding:28px;">
    <h2 style="margin:0 0 12px;color:#1d4ed8;font-size:20px;">Đặt lại mật khẩu</h2>
    <p style="margin:0 0 16px;font-size:14px;line-height:1.6;">
      Xin chào,<br/>
      Bạn vừa yêu cầu đặt lại mật khẩu cho tài khoản <strong>English For Everyone</strong>.
      Vui lòng nhập mã OTP gồm 6 chữ số dưới đây vào ứng dụng:
    </p>
    <div style="margin:20px 0;padding:16px;background:#eff6ff;border:1px dashed #2563eb;border-radius:10px;text-align:center;">
      <span style="font-size:32px;font-weight:700;letter-spacing:8px;color:#1e40af;">{otp}</span>
    </div>
    <p style="margin:0 0 10px;font-size:13px;color:#475569;">
      Mã có hiệu lực trong <strong>5 phút</strong>.
    </p>
    <p style="margin:0 0 16px;font-size:13px;color:#b91c1c;background:#fef2f2;padding:10px 12px;border-radius:8px;">
      Cảnh báo bảo mật: Tuyệt đối không chia sẻ mã OTP này cho bất kỳ ai, kể cả nhân viên hỗ trợ.
    </p>
    <p style="margin:0;font-size:12px;color:#64748b;">
      Nếu bạn không yêu cầu đặt lại mật khẩu, hãy bỏ qua email này.
    </p>
  </div>
</body>
</html>
"""

    msg.attach(MIMEText(plain_body, "plain", "utf-8"))
    msg.attach(MIMEText(html_body, "html", "utf-8"))
    return base64.urlsafe_b64encode(msg.as_bytes()).decode("ascii")


async def _fetch_access_token(
    client: httpx.AsyncClient,
    settings: Settings,
    force_refresh: bool = False,
) -> str:
    global _cached_access_token, _cached_expires_at
    async with _get_token_lock():
        if not force_refresh and _cached_access_token and time.monotonic() < (_cached_expires_at - 60.0):
            return _cached_access_token

        resp = await client.post(
            GOOGLE_OAUTH_TOKEN_URL,
            data={
                "client_id": settings.GMAIL_CLIENT_ID.strip(),
                "client_secret": settings.GMAIL_CLIENT_SECRET.strip(),
                "refresh_token": settings.GMAIL_REFRESH_TOKEN.strip(),
                "grant_type": "refresh_token",
            },
        )
        resp.raise_for_status()
        data = resp.json()
        token = data.get("access_token")
        if not token or not isinstance(token, str):
            raise RuntimeError("Missing access_token in Google OAuth response")
        expires_in = int(data.get("expires_in", 3500))
        _cached_access_token = token
        _cached_expires_at = time.monotonic() + max(expires_in, 120)
        return token


async def send_reset_otp_email(to_email: str, otp: str) -> bool:
    """Send 6-digit password reset OTP email via Gmail REST API (OAuth 2.0).

    Falls back to console logging when Gmail credentials are missing so local/CI tests never fail.
    Never logs OAuth secrets or access tokens.
    """
    settings = get_settings()
    if not _is_gmail_configured(settings):
        logger.warning(
            "[EMAIL FALLBACK] Gmail API chưa được cấu hình. Mã OTP đặt lại mật khẩu cho %s là: %s (hiệu lực 5 phút)",
            to_email,
            otp,
        )
        return False

    try:
        raw_message = _build_otp_raw_message(
            sender_name=settings.GMAIL_SENDER_NAME,
            sender_email=settings.GMAIL_SENDER_EMAIL.strip(),
            to_email=to_email,
            otp=otp,
        )
        async with httpx.AsyncClient(timeout=10.0) as client:
            access_token = await _fetch_access_token(client, settings, force_refresh=False)
            resp = await client.post(
                GMAIL_SEND_URL,
                headers={"Authorization": f"Bearer {access_token}"},
                json={"raw": raw_message},
            )
            if resp.status_code == 401:
                access_token = await _fetch_access_token(client, settings, force_refresh=True)
                resp = await client.post(
                    GMAIL_SEND_URL,
                    headers={"Authorization": f"Bearer {access_token}"},
                    json={"raw": raw_message},
                )
            resp.raise_for_status()
        logger.info("Đã gửi email OTP đặt lại mật khẩu tới %s qua Gmail API.", to_email)
        return True
    except Exception as exc:
        logger.error(
            "Không thể gửi email OTP qua Gmail API tới %s: %s",
            to_email,
            type(exc).__name__,
        )
        return False
