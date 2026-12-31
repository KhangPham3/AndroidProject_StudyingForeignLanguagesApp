from functools import lru_cache
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    """Application settings loaded from environment variables or .env."""

    model_config = SettingsConfigDict(
        env_file=".env",
        env_file_encoding="utf-8",
        extra="ignore",
    )

    PROJECT_NAME: str = "English For Everyone — AI Language Learning API"
    API_V1_PREFIX: str = "/api/v1"

    # Database (host port 5433 avoids conflicting with local PostgreSQL on 5432)
    DATABASE_URL: str = "postgresql+asyncpg://ailang_user:change_me_in_local_env@localhost:5433/ailang_db"
    DATABASE_SYNC_URL: str = "postgresql+psycopg://ailang_user:change_me_in_local_env@localhost:5433/ailang_db"

    # Redis & Celery
    REDIS_URL: str = "redis://localhost:6379/0"
    CELERY_BROKER_URL: str = "redis://localhost:6379/0"
    CELERY_RESULT_BACKEND: str = "redis://localhost:6379/1"

    # Security (must be overridden in .env for production)
    JWT_SECRET_KEY: str = "dev-insecure-secret-override-in-env"
    JWT_ALGORITHM: str = "HS256"
    ACCESS_TOKEN_EXPIRE_MINUTES: int = 43200  # 30 days for mobile app sessions

    # AI Engine
    USE_MOCK_AI: bool = True
    AI_DEVICE: str = "cpu"
    WHISPER_COMPUTE_TYPE: str = "int8"
    WHISPER_MODEL_SIZE: str = "small.en"
    WAV2VEC2_MODEL_NAME: str = "facebook/wav2vec2-lv-60-espeak-cv-ft"
    DEBERTA_MODEL_NAME: str = "microsoft/deberta-v3-small"
    ENABLE_DEBERTA_AES: bool = False
    DEBERTA_AES_CHECKPOINT: str = ""
    SENTENCE_TRANSFORMER_MODEL: str = "sentence-transformers/all-MiniLM-L6-v2"
    GOP_LIGHTGBM_PATH: str = "models_weights/gop_lightgbm_model.pkl"

    # Firebase Cloud Messaging
    FCM_CREDENTIALS_PATH: str = ""

    # Gmail API (OAuth 2.0) for Forgot Password OTP
    GMAIL_CLIENT_ID: str = ""
    GMAIL_CLIENT_SECRET: str = ""
    GMAIL_REFRESH_TOKEN: str = ""
    GMAIL_SENDER_EMAIL: str = ""
    GMAIL_SENDER_NAME: str = "English For Everyone"

    # Celery eager execution for local testing without Redis broker
    CELERY_TASK_ALWAYS_EAGER: bool = False

    # CORS (comma-separated origins; "*" disables allow_credentials)
    CORS_ALLOW_ORIGINS: str = "http://localhost:8501,http://127.0.0.1:8501"

    # Rate limiting (toggleable for automated tests)
    DISABLE_RATE_LIMIT: bool = False


@lru_cache
def get_settings() -> Settings:
    return Settings()
