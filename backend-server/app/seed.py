import asyncio
import os
import uuid

from sqlalchemy import select

from app.core.database import AsyncSessionLocal
from app.core.security import hash_password
from app.models.enums import SkillType, UserRole
from app.models.models import Assignment, LearningItem, User

SEED_USERS = [
    (uuid.UUID("10000000-0000-0000-0000-000000000001"), "admin", "admin@dnc.edu.vn", "System Administrator", UserRole.ADMIN, "C2", None, None, "OTHER", "C2", "ACADEMIC"),
    (uuid.UUID("10000000-0000-0000-0000-000000000002"), "lecturer", "lecturer@dnc.edu.vn", "Dr. Nguyen Minh Chau", UserRole.LECTURER, "C2", None, None, "OTHER", "C2", "ACADEMIC"),
    (uuid.UUID("10000000-0000-0000-0000-000000000003"), "learner1", "learner1@dnc.edu.vn", "Tran Gia Khang", UserRole.LEARNER, "A2", 20, "MALE", "STUDENT", "B2", "IELTS_TOEIC"),
    (uuid.UUID("10000000-0000-0000-0000-000000000004"), "learner2", "learner2@dnc.edu.vn", "Le Thi Thanh Truc", UserRole.LEARNER, "B1", 24, "FEMALE", "WORKING_PROFESSIONAL", "C1", "CAREER"),
]

SEED_LEARNING_ITEMS = [
    ("20000000-0000-0000-0000-000000000001", "I think this weather is wonderful.", "/aɪ θɪŋk ðɪs ˈwɛðər ɪz ˈwʌndərfəl/", "A2", "weather"),
    ("20000000-0000-0000-0000-000000000002", "Could you please repeat that sentence?", "/kʊd ju pliz rɪˈpit ðæt ˈsɛntəns/", "A1", "classroom"),
    ("20000000-0000-0000-0000-000000000003", "She sells seashells by the seashore.", "/ʃi sɛlz ˈsiˌʃɛlz baɪ ðə ˈsiˌʃɔr/", "B1", "phonetics"),
    ("20000000-0000-0000-0000-000000000004", "Artificial intelligence personalizes learning.", "/ˌɑrtɪˈfɪʃəl ɪnˈtɛlɪdʒəns ˈpɜrsənəˌlaɪzɪz ˈlɜrnɪŋ/", "B2", "technology"),
    ("20000000-0000-0000-0000-000000000005", "Thank you very much for your help.", "/θæŋk ju ˈvɛri mʌtʃ fɔr jʊr hɛlp/", "A1", "greetings"),
    ("20000000-0000-0000-0000-000000000006", "This is my brother and my mother.", "/ðɪs ɪz maɪ ˈbrʌðər ænd maɪ ˈmʌðər/", "A1", "family"),
    ("20000000-0000-0000-0000-000000000007", "I drink fresh water every morning.", "/aɪ drɪŋk frɛʃ ˈwɔtər ˈɛvri ˈmɔrnɪŋ/", "A1", "daily_routine"),
    ("20000000-0000-0000-0000-000000000008", "The sheep sleeps on the green ship.", "/ðə ʃip slips ɑn ðə ɡrin ʃɪp/", "A2", "phonetics"),
    ("20000000-0000-0000-0000-000000000009", "Please check the schedule before class.", "/pliz tʃɛk ðə ˈskɛdʒul bɪˈfɔr klæs/", "A2", "campus"),
    ("20000000-0000-0000-0000-000000000010", "We usually measure progress every week.", "/wi ˈjuʒuəli ˈmɛʒər ˈprɑɡrɛs ˈɛvri wik/", "B1", "study"),
    ("20000000-0000-0000-0000-000000000011", "Read the red book on the right desk.", "/rid ðə rɛd bʊk ɑn ðə raɪt dɛsk/", "A2", "phonetics"),
    ("20000000-0000-0000-0000-000000000012", "Clear pronunciation builds strong confidence.", "/klɪr prəˌnʌnsiˈeɪʃən bɪldz strɔŋ ˈkɑnfɪdəns/", "B1", "speaking"),
    ("20000000-0000-0000-0000-000000000013", "Spaced repetition strengthens long-term memory.", "/speɪst ˌrɛpɪˈtɪʃən ˈstrɛŋθənz ˈlɔŋˌtɜrm ˈmɛməri/", "B2", "learning_science"),
    ("20000000-0000-0000-0000-000000000014", "Students practice listening in the language lab.", "/ˈstudənts ˈpræktɪs ˈlɪsənɪŋ ɪn ðə ˈlæŋɡwɪdʒ læb/", "A2", "campus"),
    ("20000000-0000-0000-0000-000000000015", "Three thousand thoughtful thinkers gathered together.", "/θri ˈθaʊzənd ˈθɔtfəl ˈθɪŋkərz ˈɡæðərd təˈɡɛðər/", "B2", "phonetics"),
    ("20000000-0000-0000-0000-000000000016", "Can I order a cup of hot coffee?", "/kæn aɪ ˈɔrdər ə kʌp ʌv hɑt ˈkɔfi/", "A1", "food_drink"),
    ("20000000-0000-0000-0000-000000000017", "The train arrives at seven thirty sharp.", "/ðə treɪn əˈraɪvz æt ˈsɛvən ˈθɜrti ʃɑrp/", "A2", "travel"),
    ("20000000-0000-0000-0000-000000000018", "Consistent daily habits create remarkable results.", "/kənˈsɪstənt ˈdeɪli ˈhæbɪts kriˈeɪt rɪˈmɑrkəbəl rɪˈzʌlts/", "B1", "motivation"),
    ("20000000-0000-0000-0000-000000000019", "Software engineers collaborate to solve complex problems.", "/ˈsɔftwɛr ˌɛndʒɪˈnɪrz kəˈlæbəˌreɪt tu sɑlv ˈkɑmplɛks ˈprɑbləmz/", "B2", "technology"),
    ("20000000-0000-0000-0000-000000000020", "Good feedback helps learners fix small mistakes.", "/ɡʊd ˈfidˌbæk hɛlps ˈlɜrnərz fɪks smɔl mɪˈsteɪks/", "B1", "study"),
]

SEED_ASSIGNMENTS = [
    (
        "30000000-0000-0000-0000-000000000001",
        SkillType.SPEAKING,
        "Speaking: Dental Fricatives (/θ/ & /ð/)",
        'Read the following sentence aloud clearly: "I think this weather is wonderful for studying together."',
        {"expected_text": "I think this weather is wonderful for studying together.", "target_phonemes": ["θ", "ð"]},
    ),
    (
        "30000000-0000-0000-0000-000000000002",
        SkillType.SPEAKING,
        "Speaking: Introduce Your Study Goals",
        "Speak for 20-30 seconds introducing yourself and explaining why you want to improve your English pronunciation.",
        {"topic": "Self introduction and English pronunciation goals", "min_words": 20},
    ),
    (
        "30000000-0000-0000-0000-000000000003",
        SkillType.LISTENING,
        "Listening Gap-Fill: Daily Flashcard Routine",
        "Listen to the American English audio and type the exact sentence you hear (6 words).",
        {"accepted_answers": ["Every morning I review my flashcards", "Every morning I review my flashcards."]},
    ),
    (
        "30000000-0000-0000-0000-000000000004",
        SkillType.LISTENING,
        "Listening Dictation: Campus Library Schedule",
        "Listen to the campus announcement and type the complete sentence you hear (7 words).",
        {"accepted_answers": ["The university library opens at seven thirty", "The university library opens at 7:30"]},
    ),
    (
        "30000000-0000-0000-0000-000000000005",
        SkillType.READING,
        "Reading Gap-Fill: Spaced Repetition",
        'Passage: Reviewing vocabulary right before you forget strengthens memory stability. Fill in the key term (two words): "______ ______"',
        {"accepted_answers": ["spaced repetition"]},
    ),
    (
        "30000000-0000-0000-0000-000000000006",
        SkillType.READING,
        "Reading Vocabulary: Accurate Pronunciation",
        'Passage: Phoneme-level diagnostics help learners correct individual speech sounds. Type the single word meaning "the way in which a word is spoken".',
        {"accepted_answers": ["pronunciation"]},
    ),
    (
        "30000000-0000-0000-0000-000000000007",
        SkillType.WRITING,
        "Essay: Benefits of Spaced Repetition",
        "Write 80-150 words explaining how spaced repetition helps students remember English vocabulary for a long time.",
        {
            "topic": "Spaced repetition improves long-term vocabulary retention by scheduling reviews before forgetting.",
            "sample_essay": "Spaced repetition is one of the most effective strategies for learning English vocabulary. Instead of cramming many words in a single night, learners review each card at increasing intervals based on how well they remember it. When a word feels difficult, the algorithm schedules it sooner to reinforce memory. Over time, stability grows and students can recall vocabulary naturally during speaking and writing.",
            "min_words": 60,
            "max_words": 200,
        },
    ),
    (
        "30000000-0000-0000-0000-000000000008",
        SkillType.WRITING,
        "Paragraph: AI Feedback in Pronunciation Practice",
        "Write 80-150 words describing how real-time AI pronunciation feedback combined with lecturer co-grading helps English learners improve faster.",
        {
            "topic": "Real-time AI pronunciation diagnostics and lecturer feedback help learners identify phoneme errors and build speaking confidence.",
            "sample_essay": "Combining artificial intelligence with lecturer guidance creates a balanced environment for English learners. Real-time speech analysis immediately highlights mispronounced phonemes so students can correct their articulation during daily practice. Meanwhile, lecturers review complex essays and speaking assignments to provide nuanced advice and confirm final scores. Together, instant feedback and human expertise accelerate language mastery.",
            "min_words": 60,
            "max_words": 200,
        },
    ),
]


async def seed_dev_data() -> None:
    """Seed initial accounts, 20 learning items, and 8 assignments (idempotent)."""
    seed_password = os.getenv("SEED_DEV_PASSWORD")
    async with AsyncSessionLocal() as db:
        lecturer_id: uuid.UUID | None = None
        for uid, username, email, full_name, role, level, age, gender, occupation, target_level, learning_goal in SEED_USERS:
            existing_user = (
                await db.execute(select(User).where(User.email == email))
            ).scalar_one_or_none()
            if existing_user is None and seed_password:
                existing_user = User(
                    user_id=uid,
                    username=username,
                    email=email,
                    password_hash=hash_password(seed_password),
                    full_name=full_name,
                    age=age,
                    gender=gender,
                    occupation=occupation,
                    target_level=target_level,
                    learning_goal=learning_goal,
                    role=role,
                    current_level=level,
                    is_active=True,
                )
                db.add(existing_user)
                await db.flush()
            if role == UserRole.LECTURER and existing_user is not None:
                lecturer_id = existing_user.user_id

        existing_item_ids = set((await db.execute(select(LearningItem.item_id))).scalars().all())
        for raw_id, text, ipa, level, topic in SEED_LEARNING_ITEMS:
            item_uuid = uuid.UUID(raw_id)
            if item_uuid not in existing_item_ids:
                db.add(
                    LearningItem(
                        item_id=item_uuid,
                        content_text=text,
                        ipa_transcription=ipa,
                        difficulty_level=level,
                        topic_tag=topic,
                    )
                )

        if lecturer_id is not None:
            existing_assign_ids = set((await db.execute(select(Assignment.assignment_id))).scalars().all())
            for raw_id, skill, title, prompt, ref in SEED_ASSIGNMENTS:
                assign_uuid = uuid.UUID(raw_id)
                if assign_uuid not in existing_assign_ids:
                    db.add(
                        Assignment(
                            assignment_id=assign_uuid,
                            created_by=lecturer_id,
                            skill_type=skill,
                            title=title,
                            content_prompt=prompt,
                            reference_answers=ref,
                        )
                    )

        await db.commit()


if __name__ == "__main__":
    asyncio.run(seed_dev_data())
