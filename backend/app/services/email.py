from email.message import EmailMessage
import smtplib
import ssl
from app.config import settings

class EmailConfigurationError(Exception):
    pass

def send_password_reset_email(recipient: str, token: str) -> None:
    required = (settings.smtp_host, settings.smtp_from_email)
    if not all(required):
        raise EmailConfigurationError("Password reset email is not configured")
    reset_url = f"{settings.web_base_url.rstrip('/')}/reset-password?token={token}"
    message = EmailMessage()
    message["Subject"] = "Reset your MARKET AI password"
    message["From"] = settings.smtp_from_email
    message["To"] = recipient
    message.set_content(
        "A password reset was requested for your MARKET AI account. "
        f"Open this link within {settings.password_reset_minutes} minutes: {reset_url}\n\n"
        "If you did not request this, you can ignore this email."
    )
    context = ssl.create_default_context()
    if settings.smtp_use_tls:
        with smtplib.SMTP(settings.smtp_host, settings.smtp_port, timeout=20) as server:
            server.starttls(context=context)
            if settings.smtp_username:
                server.login(settings.smtp_username, settings.smtp_password)
            server.send_message(message)
    else:
        with smtplib.SMTP_SSL(settings.smtp_host, settings.smtp_port, context=context, timeout=20) as server:
            if settings.smtp_username:
                server.login(settings.smtp_username, settings.smtp_password)
            server.send_message(message)
