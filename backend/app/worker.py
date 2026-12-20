from celery import Celery
from app.config import settings

celery_app = Celery("market_ai", broker=settings.redis_url, backend=settings.redis_url)
celery_app.conf.update(task_serializer="json", accept_content=["json"], result_serializer="json", timezone="UTC", enable_utc=True)

@celery_app.task(name="market_ai.health_check")
def health_check():
    return {"status": "ok"}
