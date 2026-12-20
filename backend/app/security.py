from datetime import datetime, timedelta, timezone
import hashlib
import hmac
import jwt
from argon2 import PasswordHasher
from argon2.exceptions import VerifyMismatchError, InvalidHashError
from app.config import settings

password_hasher = PasswordHasher()

def password_fingerprint(password_hash: str) -> str:
    return hmac.new(settings.jwt_secret.encode(), password_hash.encode(), hashlib.sha256).hexdigest()

def hash_password(password: str) -> str:
    return password_hasher.hash(password)

def verify_password(password: str, hashed: str) -> bool:
    try:
        return password_hasher.verify(hashed, password)
    except (VerifyMismatchError, InvalidHashError):
        return False

def create_access_token(subject: str, password_hash: str) -> str:
    expires = datetime.now(timezone.utc) + timedelta(minutes=settings.access_token_minutes)
    return jwt.encode({"sub": subject, "type": "access", "pwd": password_fingerprint(password_hash), "exp": expires}, settings.jwt_secret, algorithm=settings.jwt_algorithm)

def create_password_reset_token(subject: str, password_hash: str) -> str:
    expires = datetime.now(timezone.utc) + timedelta(minutes=settings.password_reset_minutes)
    return jwt.encode({"sub": subject, "type": "password_reset", "pwd": password_fingerprint(password_hash), "exp": expires}, settings.jwt_secret, algorithm=settings.jwt_algorithm)

def decode_access_token(token: str) -> dict:
    return jwt.decode(token, settings.jwt_secret, algorithms=[settings.jwt_algorithm])
