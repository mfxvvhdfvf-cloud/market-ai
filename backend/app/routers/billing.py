from fastapi import APIRouter, Depends
from app.dependencies import get_current_user
from app.models import User
from app.config import settings

router = APIRouter(prefix="/billing", tags=["Billing"])

@router.get("/plans")
def plans(_: User = Depends(get_current_user)):
    return {"currency": settings.billing_currency, "plans": [
        {"id": "free", "name": "Free", "monthly_credits": 100, "price": 0},
        {"id": "starter", "name": "Starter", "monthly_credits": 1000, "price": None},
        {"id": "pro", "name": "Pro", "monthly_credits": 5000, "price": None},
    ], "catalog_status": "draft_examples_only", "payment_status": "not_configured", "note": "Prices and payment activation require an approved payment provider and merchant credentials."}

@router.get("/status")
def status(_: User = Depends(get_current_user)):
    return {"provider": settings.payment_provider or None, "configured": bool(settings.payment_api_key and settings.payment_webhook_secret), "live": False, "credits_ledger": "not_implemented"}
