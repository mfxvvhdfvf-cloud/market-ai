from fastapi import APIRouter, Depends, HTTPException
from sqlalchemy.orm import Session
from app.database import get_db
from app.models import User, Business, ContentGeneration
from app.schemas import ContentGenerateIn
from app.dependencies import get_current_user, require_business_membership
from app.services.ai_provider import generate_marketing_content, AIConfigurationError

router = APIRouter(prefix="/ai", tags=["AI Marketing"])

@router.post("/content/generate")
def generate_content(data: ContentGenerateIn, user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    require_business_membership(data.business_id, user, db)
    business = db.get(Business, data.business_id)
    try:
        result = generate_marketing_content(business_name=business.name, industry=business.industry, platform=data.platform, objective=data.objective, tone=data.tone, language=data.language)
    except AIConfigurationError as exc:
        raise HTTPException(status_code=503, detail=str(exc))
    record = ContentGeneration(user_id=user.id, business_id=business.id, platform=data.platform, objective=data.objective, language=data.language, content=result)
    db.add(record)
    db.commit()
    return {"status": "completed", "id": record.id, "content": result}


@router.get("/content/history")
def content_history(user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    rows = db.query(ContentGeneration).filter(ContentGeneration.user_id == user.id).order_by(ContentGeneration.created_at.desc()).limit(100).all()
    return [{"id": row.id, "business_id": row.business_id, "platform": row.platform, "objective": row.objective, "language": row.language, "content": row.content, "created_at": row.created_at} for row in rows]
