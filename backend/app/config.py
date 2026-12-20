from pydantic_settings import BaseSettings, SettingsConfigDict

class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_file=".env", extra="ignore")
    app_name: str = "MARKET AI"
    app_env: str = "development"
    api_v1_prefix: str = "/v1"
    database_url: str = "sqlite:///./market_ai.db"
    jwt_secret: str = "CHANGE_THIS_TO_A_LONG_RANDOM_SECRET_AT_LEAST_32_CHARS"
    jwt_algorithm: str = "HS256"
    access_token_minutes: int = 60
    password_reset_minutes: int = 30
    web_base_url: str = "http://localhost:3000"
    smtp_host: str = ""
    smtp_port: int = 587
    smtp_username: str = ""
    smtp_password: str = ""
    smtp_from_email: str = ""
    smtp_use_tls: bool = True
    cors_origins: str = "http://localhost:3000,http://localhost:8000"
    redis_url: str = "redis://localhost:6379/0"
    ai_api_key: str = ""
    ai_base_url: str = ""
    ai_model: str = ""
    admin_emails: str = ""
    billing_currency: str = "USD"
    payment_provider: str = ""
    payment_api_key: str = ""
    payment_webhook_secret: str = ""
    meta_client_id: str = ""
    meta_redirect_uri: str = ""
    google_client_id: str = ""
    google_redirect_uri: str = ""
    tiktok_client_key: str = ""
    tiktok_redirect_uri: str = ""
    linkedin_client_id: str = ""
    linkedin_redirect_uri: str = ""

    @property
    def cors_origin_list(self) -> list[str]:
        return [x.strip() for x in self.cors_origins.split(",") if x.strip()]

settings = Settings()
