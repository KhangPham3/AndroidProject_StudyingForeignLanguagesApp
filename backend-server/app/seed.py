import asyncio
import os

from sqlalchemy import select

from app.core.database import AsyncSessionLocal
from app.core.security import hash_password
from app.models.enums import SkillType, UserRole
from app.models.models import Assignment, LearningItem, User


async def seed_dev_data() -> None:
    """Seed initial learning items and optional dev accounts from env vars."""
    async with AsyncSessionLocal() as db:
        admin_email = os.getenv("SEED_ADMIN_EMAIL", "admin@dnc.edu.vn")
        admin_password = os.getenv("SEED_ADMIN_PASSWORD")
        lecturer_email = os.getenv("SEED_LECTURER_EMAIL", "lecturer@dnc.edu.vn")
        lecturer_password = os.getenv("SEED_LECTURER_PASSWORD")

        admin_user = (
            await db.execute(select(User).where(User.email == admin_email))
        ).scalar_one_or_none()
        if admin_user is None and admin_password:
            admin_user = User(
                email=admin_email,
                password_hash=hash_password(admin_password),
                full_name="System Admin",
                role=UserRole.ADMIN,
                current_level="C2",
            )
            db.add(admin_user)
            await db.flush()

        lecturer_user = (
            await db.execute(select(User).where(User.email == lecturer_email))
        ).scalar_one_or_none()
        if lecturer_user is None and lecturer_password:
            lecturer_user = User(
                email=lecturer_email,
                password_hash=hash_password(lecturer_password),
                full_name="English Lecturer",
                role=UserRole.LECTURER,
                current_level="C2",
            )
            db.add(lecturer_user)
            await db.flush()

        sample_items = [
            ("I think this weather is wonderful.", "/aɪ θɪŋk ðɪs ˈwɛðər ɪz ˈwʌndərfəl/", "A2", "weather"),
            ("She sells seashells by the seashore.", "/ʃi sɛlz ˈsiˌʃɛlz baɪ ðə ˈsiˌʃɔr/", "B1", "phonetics"),
            ("Could you please repeat that sentence?", "/kʊd ju pliz rɪˈpit ðæt ˈsɛntəns/", "A1", "classroom"),
            ("Artificial intelligence personalizes learning.", "/ˌɑrtɪˈfɪʃəl ɪnˈtɛlɪdʒəns ˈpɜrsənəˌlaɪzɪz ˈlɜrnɪŋ/", "B2", "technology"),
        ]
        existing_items = (await db.execute(select(LearningItem.content_text))).scalars().all()
        existing_set = set(existing_items)
        for text, ipa, level, topic in sample_items:
            if text not in existing_set:
                db.add(
                    LearningItem(
                        content_text=text,
                        ipa_transcription=ipa,
                        difficulty_level=level,
                        topic_tag=topic,
                    )
                )

        owner = lecturer_user or admin_user
        if owner is not None:
            existing_assigns = (await db.execute(select(Assignment.title))).scalars().all()
            if "Essay: Benefits of Spaced Repetition" not in set(existing_assigns):
                db.add(
                    Assignment(
                        created_by=owner.user_id,
                        skill_type=SkillType.WRITING,
                        title="Essay: Benefits of Spaced Repetition",
                        content_prompt="Write 80-150 words explaining how spaced repetition helps vocabulary retention.",
                        reference_answers={"topic": "Spaced repetition improves long-term memory retention."},
                    )
                )
            if "Listening Gap-Fill: Daily Routine" not in set(existing_assigns):
                db.add(
                    Assignment(
                        created_by=owner.user_id,
                        skill_type=SkillType.LISTENING,
                        title="Listening Gap-Fill: Daily Routine",
                        content_prompt="Type the exact phrase you hear: 'Every morning I review my flashcards.'",
                        reference_answers={"accepted_answers": ["Every morning I review my flashcards"]},
                    )
                )

        await db.commit()


if __name__ == "__main__":
    asyncio.run(seed_dev_data())
