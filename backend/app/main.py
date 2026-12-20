from contextlib import asynccontextmanager
from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware
from app.config import settings
from app.database import Base, engine
from app import models  # noqa: F401 — register SQLAlchemy models
from app.routers import auth, businesses, ai, admin, integrations, billing

@asynccontextmanager
async def lifespan(app: FastAPI):
    if settings.app_env.lower() == "production" and (len(settings.jwt_secret) < 32 or settings.jwt_secret.startswith("CHANGE_THIS")):
        raise RuntimeError("Production requires a strong JWT_SECRET of at least 32 characters")
    # Production schema changes are applied by Alembic before the web process starts.
    if settings.app_env.lower() != "production":
        Base.metadata.create_all(bind=engine)
    yield

app = FastAPI(title=settings.app_name, version="0.1.0", lifespan=lifespan)
app.add_middleware(CORSMiddleware, allow_origins=settings.cors_origin_list, allow_credentials=True, allow_methods=["GET", "POST", "PUT", "PATCH", "DELETE"], allow_headers=["Authorization", "Content-Type"])
app.include_router(auth.router, prefix=settings.api_v1_prefix)
app.include_router(businesses.router, prefix=settings.api_v1_prefix)
app.include_router(ai.router, prefix=settings.api_v1_prefix)
app.include_router(admin.router, prefix=settings.api_v1_prefix)
app.include_router(integrations.router, prefix=settings.api_v1_prefix)
app.include_router(billing.router, prefix=settings.api_v1_prefix)

@app.get("/health", tags=["System"])
def health():
    return {"status": "healthy", "service": "market-ai-api", "version": "0.1.0"}
