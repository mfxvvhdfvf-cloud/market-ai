from fastapi import APIRouter, Depends
from sqlalchemy.orm import Session
from app.database import get_db
from app.models import User, Business, Membership
from app.schemas import BusinessCreate, BusinessOut, BusinessUpdate
from app.dependencies import get_current_user, require_business_membership

router = APIRouter(prefix="/businesses", tags=["Businesses"])

@router.get("", response_model=list[BusinessOut])
def list_businesses(user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    return db.query(Business).join(Membership).filter(Membership.user_id == user.id).order_by(Business.created_at.desc()).all()

@router.post("", response_model=BusinessOut, status_code=201)
def create_business(data: BusinessCreate, user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    business = Business(name=data.name.strip(), industry=data.industry.strip(), country=data.country.strip(), preferred_language=data.preferred_language)
    db.add(business); db.flush()
    db.add(Membership(user_id=user.id, business_id=business.id, role="owner"))
    db.commit(); db.refresh(business)
    return business

@router.get("/{business_id}", response_model=BusinessOut)
def get_business(business_id: str, user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    require_business_membership(business_id, user, db)
    return db.get(Business, business_id)


@router.patch("/{business_id}", response_model=BusinessOut)
def update_business(business_id: str, data: BusinessUpdate, user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    membership = require_business_membership(business_id, user, db)
    if membership.role not in ("owner", "admin"):
        from fastapi import HTTPException
        raise HTTPException(status_code=403, detail="Business owner permission required")
    business = db.get(Business, business_id)
    business.name = data.name.strip()
    business.industry = data.industry.strip()
    business.country = data.country.strip()
    business.preferred_language = data.preferred_language
    db.commit()
    db.refresh(business)
    return business
