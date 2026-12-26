import logging
import re

from sqlalchemy import text

from app.core.database import async_engine

logger = logging.getLogger(__name__)


def _sanitize_username(email: str) -> str:
    local = (email or "user").split("@", 1)[0].strip().lower()
    cleaned = re.sub(r"[^a-z0-9_.-]+", "_", local).strip("._-")
    if len(cleaned) < 3:
        cleaned = f"{cleaned or 'usr'}_01"
    return cleaned[:32]


async def run_startup_migrations() -> None:
    """Idempotent schema migrations for existing PostgreSQL volumes (zero data loss)."""
    if async_engine.dialect.name != "postgresql":
        return

    try:
        async with async_engine.begin() as conn:
            await conn.execute(text("ALTER TABLE users ADD COLUMN IF NOT EXISTS username VARCHAR(64)"))
            await conn.execute(text("ALTER TABLE users ADD COLUMN IF NOT EXISTS birth_date DATE"))
            await conn.execute(text("ALTER TABLE users ADD COLUMN IF NOT EXISTS age SMALLINT"))
            await conn.execute(text("ALTER TABLE users ADD COLUMN IF NOT EXISTS gender VARCHAR(20)"))
            await conn.execute(text("ALTER TABLE users ADD COLUMN IF NOT EXISTS occupation VARCHAR(50)"))
            await conn.execute(
                text("ALTER TABLE users ADD COLUMN IF NOT EXISTS target_level VARCHAR(100) NOT NULL DEFAULT 'B2'")
            )
            await conn.execute(text("ALTER TABLE users ALTER COLUMN target_level TYPE VARCHAR(100)"))
            await conn.execute(text("ALTER TABLE users ADD COLUMN IF NOT EXISTS learning_goal VARCHAR(255)"))
            await conn.execute(text("ALTER TABLE users ALTER COLUMN learning_goal TYPE VARCHAR(255)"))

            rows = (
                await conn.execute(text("SELECT user_id, email, username FROM users ORDER BY created_at ASC"))
            ).all()
            used_usernames: set[str] = {
                str(r.username).strip().lower()
                for r in rows
                if r.username is not None and str(r.username).strip() != ""
            }
            for row in rows:
                if row.username is not None and str(row.username).strip() != "":
                    continue
                base = _sanitize_username(row.email)
                candidate = base
                suffix = 1
                while candidate in used_usernames:
                    suffix += 1
                    candidate = f"{base[:28]}_{suffix}"
                used_usernames.add(candidate)
                await conn.execute(
                    text("UPDATE users SET username = :u WHERE user_id = :uid"),
                    {"u": candidate, "uid": row.user_id},
                )

            # Backfill profile defaults for seeded learners only when empty
            await conn.execute(
                text(
                    """
                    UPDATE users
                    SET age = 20, gender = 'MALE', occupation = 'STUDENT',
                        target_level = 'B2', learning_goal = 'IELTS_TOEIC'
                    WHERE LOWER(email) = 'learner1@dnc.edu.vn' AND occupation IS NULL
                    """
                )
            )
            await conn.execute(
                text(
                    """
                    UPDATE users
                    SET birth_date = '2006-05-15'
                    WHERE LOWER(email) = 'learner1@dnc.edu.vn' AND birth_date IS NULL
                    """
                )
            )
            await conn.execute(
                text(
                    """
                    UPDATE users
                    SET age = 24, gender = 'FEMALE', occupation = 'WORKING_PROFESSIONAL',
                        target_level = 'C1', learning_goal = 'CAREER'
                    WHERE LOWER(email) = 'learner2@dnc.edu.vn' AND occupation IS NULL
                    """
                )
            )
            await conn.execute(
                text(
                    """
                    UPDATE users
                    SET birth_date = '2002-08-20'
                    WHERE LOWER(email) = 'learner2@dnc.edu.vn' AND birth_date IS NULL
                    """
                )
            )

            await conn.execute(text("ALTER TABLE users ALTER COLUMN username SET NOT NULL"))
            await conn.execute(
                text("CREATE UNIQUE INDEX IF NOT EXISTS idx_users_username_lower ON users (LOWER(username))")
            )
            logger.info("Startup PostgreSQL migrations completed successfully.")
    except Exception as exc:
        logger.error("Startup migration failed: %s", exc, exc_info=True)
        raise
