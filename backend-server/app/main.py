import logging
from contextlib import asynccontextmanager

from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware

from app.ai.factory import ai_registry
from app.api.v1.router import api_router
from app.api.v1.speech_ws import router as speech_ws_router
from app.core.config import get_settings
from app.core.migrations import run_startup_migrations

logging.basicConfig(level=logging.INFO)


@asynccontextmanager
async def lifespan(_: FastAPI):
    """Run idempotent schema migrations and load Speech AI engine once on startup."""
    await run_startup_migrations()
    ai_registry.init_engines(load_speech=True, load_nlp=False)
    yield
    ai_registry.reset()


def create_app() -> FastAPI:
    settings = get_settings()
    app = FastAPI(
        title=settings.PROJECT_NAME,
        version="1.0.0",
        lifespan=lifespan,
    )

    raw_origins = settings.CORS_ALLOW_ORIGINS.strip()
    if raw_origins == "*":
        allow_origins = ["*"]
        allow_credentials = False
    else:
        allow_origins = [o.strip() for o in raw_origins.split(",") if o.strip()]
        allow_credentials = bool(allow_origins)

    app.add_middleware(
        CORSMiddleware,
        allow_origins=allow_origins,
        allow_credentials=allow_credentials,
        allow_methods=["*"],
        allow_headers=["*"],
    )

    app.include_router(api_router, prefix=settings.API_V1_PREFIX)
    app.include_router(speech_ws_router)

    @app.get("/health", tags=["Health"])
    async def health_check() -> dict[str, str]:
        return {"status": "ok", "mock_ai": str(settings.USE_MOCK_AI).lower()}

    return app


app = create_app()
