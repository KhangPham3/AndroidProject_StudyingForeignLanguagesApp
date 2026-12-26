import os
from pathlib import Path
from typing import AsyncGenerator

import pytest
from fastapi.testclient import TestClient
from httpx import ASGITransport, AsyncClient
from sqlalchemy import create_engine
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker, create_async_engine
from sqlalchemy.orm import sessionmaker

os.environ.setdefault("USE_MOCK_AI", "true")
os.environ.setdefault("DISABLE_RATE_LIMIT", "true")
os.environ["CELERY_TASK_ALWAYS_EAGER"] = "true"
os.environ["JWT_SECRET_KEY"] = "test-secret-key-for-pytest-only-do-not-use-in-prod"

from app.ai.factory import ai_registry  # noqa: E402
from app.core.config import get_settings  # noqa: E402
from app.core.database import Base, get_db  # noqa: E402
from app.main import create_app  # noqa: E402
import app.workers.tasks as worker_tasks  # noqa: E402


@pytest.fixture
async def test_env(tmp_path: Path):
    """Create isolated SQLite async + sync DB engines per test."""
    os.environ["USE_MOCK_AI"] = "true"
    get_settings.cache_clear()
    db_file = tmp_path / "test_ailang.db"
    async_url = f"sqlite+aiosqlite:///{db_file.as_posix()}"
    sync_url = f"sqlite:///{db_file.as_posix()}"

    async_eng = create_async_engine(async_url, echo=False)
    sync_eng = create_engine(sync_url, echo=False)

    async with async_eng.begin() as conn:
        await conn.run_sync(Base.metadata.create_all)

    TestAsyncSession = async_sessionmaker(bind=async_eng, class_=AsyncSession, expire_on_commit=False)
    TestSyncSession = sessionmaker(bind=sync_eng, expire_on_commit=False)

    orig_sync_session = worker_tasks.SyncSessionLocal
    worker_tasks.SyncSessionLocal = TestSyncSession

    app = create_app()

    async def override_get_db() -> AsyncGenerator[AsyncSession, None]:
        async with TestAsyncSession() as session:
            yield session

    app.dependency_overrides[get_db] = override_get_db
    ai_registry.init_engines()

    yield app, TestAsyncSession

    worker_tasks.SyncSessionLocal = orig_sync_session
    ai_registry.reset()
    await async_eng.dispose()
    sync_eng.dispose()


@pytest.fixture
async def client(test_env) -> AsyncGenerator[AsyncClient, None]:
    app, _ = test_env
    async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as ac:
        yield ac


@pytest.fixture
def sync_test_client(test_env) -> TestClient:
    app, _ = test_env
    return TestClient(app)
