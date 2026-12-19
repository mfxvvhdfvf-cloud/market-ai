import hmac
import jwt
from fastapi import APIRouter, Depends, HTTPException
from sqlalchemy.orm import Session
from app.database import get_db
from app.models import User
from app.schemas import RegisterIn, LoginIn, TokenOut, UserOut, PasswordResetRequestIn, PasswordResetConfirmIn, UserProfileUpdate
from app.security import hash_password, verify_password, create_access_token, create_password_reset_token, decode_access_token, password_fingerprint
from app.dependencies import get_current_user
from app.config import settings
from app.services.email import send_password_reset_email, EmailConfigurationError

router = APIRouter(prefix="/auth", tags=["Authentication"])

@router.post("/register", response_model=TokenOut, status_code=201)
def register(data: RegisterIn, db: Session = Depends(get_db)):
    email = data.email.lower()
    if db.query(User).filter_by(email=email).first():
        raise HTTPException(status_code=409, detail="Email is already registered")
    user = User(email=email, full_name=data.full_name.strip(), password_hash=hash_password(data.password))
    db.add(user); db.commit(); db.refresh(user)
    return TokenOut(access_token=create_access_token(user.id, user.password_hash), expires_in=settings.access_token_minutes * 60, user=user)

@router.post("/login", response_model=TokenOut)
def login(data: LoginIn, db: Session = Depends(get_db)):
    user = db.query(User).filter_by(email=data.email.lower()).first()
    if not user or not verify_password(data.password, user.password_hash):
        raise HTTPException(status_code=401, detail="Incorrect email or password")
    if not user.is_active:
        raise HTTPException(status_code=403, detail="Account is disabled")
    return TokenOut(access_token=create_access_token(user.id, user.password_hash), expires_in=settings.access_token_minutes * 60, user=user)

@router.post("/password-reset/request")
def request_password_reset(data: PasswordResetRequestIn, db: Session = Depends(get_db)):
    # Always return the same response for known and unknown accounts.
    if not (settings.smtp_host and settings.smtp_from_email):
        raise HTTPException(status_code=503, detail="Password reset email service is not configured")
    user = db.query(User).filter_by(email=data.email.lower(), is_active=True).first()
    if user:
        token = create_password_reset_token(user.id, user.password_hash)
        try:
            send_password_reset_email(user.email, token)
        except (EmailConfigurationError, OSError, RuntimeError) as exc:
            raise HTTPException(status_code=503, detail="Password reset email could not be sent") from exc
    return {"message": "If the account exists, password reset instructions have been sent."}

@router.post("/password-reset/confirm")
def confirm_password_reset(data: PasswordResetConfirmIn, db: Session = Depends(get_db)):
    try:
        payload = decode_access_token(data.token)
        if payload.get("type") != "password_reset" or not payload.get("sub"):
            raise ValueError("Invalid reset token")
    except (jwt.PyJWTError, ValueError):
        raise HTTPException(status_code=400, detail="Invalid or expired password reset token")
    user = db.get(User, payload["sub"])
    if not user or not user.is_active:
        raise HTTPException(status_code=400, detail="Invalid or expired password reset token")
    if not hmac.compare_digest(str(payload.get("pwd", "")), password_fingerprint(user.password_hash)):
        raise HTTPException(status_code=400, detail="Invalid or expired password reset token")
    user.password_hash = hash_password(data.new_password)
    db.commit()
    return {"message": "Password has been reset successfully"}

@router.get("/me", response_model=UserOut)
def me(user: User = Depends(get_current_user)):
    return user


@router.patch("/me", response_model=UserOut)
def update_me(data: UserProfileUpdate, user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    user.full_name = data.full_name.strip()
    db.commit()
    db.refresh(user)
    return user
