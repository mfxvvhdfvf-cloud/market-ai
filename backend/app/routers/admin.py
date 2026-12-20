from fastapi import APIRouter, Depends, HTTPException
from sqlalchemy.orm import Session
from sqlalchemy import func
from app.config import settings
from app.database import get_db
from app.dependencies import get_current_user
from app.models import User, Business, Membership

router = APIRouter(prefix="/admin", tags=["Administration"])

def require_admin(user: User = Depends(get_current_user)) -> User:
    allowed = {item.strip().lower() for item in settings.admin_emails.split(",") if item.strip()}
    if user.email.lower() not in allowed:
        raise HTTPException(status_code=403, detail="Administrator access required")
    return user

@router.get("/overview")
def overview(_: User = Depends(require_admin), db: Session = Depends(get_db)):
    return {
        "users": db.query(func.count(User.id)).scalar() or 0,
        "active_users": db.query(func.count(User.id)).filter(User.is_active.is_(True)).scalar() or 0,
        "businesses": db.query(func.count(Business.id)).scalar() or 0,
        "memberships": db.query(func.count(Membership.id)).scalar() or 0,
        "mode": "live_database",
    }

@router.get("/users")
def users(_: User = Depends(require_admin), db: Session = Depends(get_db)):
    return [{"id": u.id, "email": u.email, "full_name": u.full_name, "is_active": u.is_active, "created_at": u.created_at} for u in db.query(User).order_by(User.created_at.desc()).limit(200).all()]

@router.patch("/users/{user_id}/status")
def set_user_status(user_id: str, is_active: bool, admin: User = Depends(require_admin), db: Session = Depends(get_db)):
    user = db.get(User, user_id)
    if not user:
        raise HTTPException(status_code=404, detail="User not found")
    if user.id == admin.id and not is_active:
        raise HTTPException(status_code=400, detail="You cannot disable your own account")
    user.is_active = is_active
    db.commit()
    return {"id": user.id, "is_active": user.is_active}
