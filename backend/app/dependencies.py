import hmac
from fastapi import Depends, HTTPException, status
from fastapi.security import HTTPBearer, HTTPAuthorizationCredentials
from sqlalchemy.orm import Session
import jwt
from app.database import get_db
from app.models import User, Membership
from app.security import decode_access_token, password_fingerprint

bearer = HTTPBearer(auto_error=False)

def get_current_user(credentials: HTTPAuthorizationCredentials | None = Depends(bearer), db: Session = Depends(get_db)) -> User:
    if not credentials:
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="Authentication required")
    try:
        payload = decode_access_token(credentials.credentials)
        user_id = payload.get("sub")
        if not user_id or payload.get("type") != "access":
            raise ValueError("Invalid access token")
    except (jwt.PyJWTError, ValueError):
        raise HTTPException(status_code=401, detail="Invalid or expired token")
    user = db.get(User, user_id)
    if not user or not user.is_active or not hmac.compare_digest(str(payload.get("pwd", "")), password_fingerprint(user.password_hash)):
        raise HTTPException(status_code=401, detail="User is unavailable")
    return user

def require_business_membership(business_id: str, user: User, db: Session) -> Membership:
    membership = db.query(Membership).filter_by(business_id=business_id, user_id=user.id).first()
    if not membership:
        raise HTTPException(status_code=404, detail="Business not found")
    return membership
