import json
from datetime import datetime, timezone
from typing import Any
from uuid import UUID

from fastapi import HTTPException, status
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.models.enums import SkillType, SubmissionStatus, UserRole
from app.models.models import Assignment, Submission, User
from app.schemas.assignment import AssignmentOut
from app.schemas.auth import UserRecommendationsOut
from app.schemas.placement import (
    PlacementAdjustRequest,
    PlacementAdminRecordOut,
    PlacementQuestionOut,
    PlacementQuestionResultOut,
    PlacementResultOut,
)

PLACEMENT_ASSIGNMENT_ID = UUID("30000000-0000-0000-0000-000000000099")
CEFR_ORDER = ("A1", "A2", "B1", "B2", "C1", "C2")
CEFR_WEIGHTS = {"A1": 1.0, "A2": 1.2, "B1": 1.5, "B2": 1.8, "C1": 2.2, "C2": 2.5}

OCCUPATION_TOPIC_MAP: dict[str, set[str]] = {
    "STUDENT": {"campus", "classroom", "study", "phonetics", "learning_science", "speaking"},
    "WORKING_PROFESSIONAL": {"technology", "innovation", "speaking", "motivation", "study"},
    "FREELANCER": {"daily_routine", "travel", "food_drink", "greetings", "weather", "speaking"},
    "OTHER": {"daily_routine", "travel", "food_drink", "greetings", "weather", "speaking"},
}

OCCUPATION_SKILL_BOOST: dict[str, set[str]] = {
    "STUDENT": {"READING", "WRITING"},
    "WORKING_PROFESSIONAL": {"SPEAKING", "LISTENING", "WRITING"},
    "FREELANCER": {"SPEAKING", "LISTENING"},
    "OTHER": {"SPEAKING", "LISTENING"},
}

GOAL_TOPIC_MAP: dict[str, set[str]] = {
    "COMMUNICATION": {"greetings", "daily_routine", "weather", "food_drink", "speaking", "phonetics"},
    "IELTS_TOEIC": {"study", "learning_science", "academic", "academia", "research", "linguistics"},
    "CAREER": {"technology", "innovation", "motivation", "speaking", "campus"},
    "ACADEMIC": {"research", "linguistics", "academia", "methodology", "neuroscience", "learning_science"},
    "TRAVEL": {"travel", "food_drink", "greetings", "weather", "daily_routine"},
}

GOAL_SKILL_BOOST: dict[str, set[str]] = {
    "COMMUNICATION": {"SPEAKING", "LISTENING"},
    "IELTS_TOEIC": {"READING", "WRITING", "LISTENING"},
    "CAREER": {"SPEAKING", "LISTENING", "WRITING"},
    "ACADEMIC": {"READING", "WRITING"},
    "TRAVEL": {"LISTENING", "SPEAKING"},
}

OCCUPATION_LABELS_VI: dict[str, str] = {
    "STUDENT": "Học sinh / Sinh viên",
    "WORKING_PROFESSIONAL": "Người đi làm",
    "FREELANCER": "Tự do / Freelancer",
    "OTHER": "Khác",
}

GOAL_LABELS_VI: dict[str, str] = {
    "COMMUNICATION": "Giao tiếp tự tin",
    "IELTS_TOEIC": "Chứng chỉ IELTS / TOEIC",
    "CAREER": "Công việc & Phỏng vấn",
    "ACADEMIC": "Học thuật & Nghiên cứu",
    "TRAVEL": "Du lịch & Đời sống",
}


def parse_multi_values(raw: str | None) -> list[str]:
    if not raw:
        return []
    out: list[str] = []
    for part in raw.split(","):
        cleaned = part.strip().upper()
        if cleaned and cleaned not in out:
            out.append(cleaned)
    return out


def compute_bridge_levels(current_level: str, target_level: str) -> tuple[set[str], int]:
    cur = (current_level or "A1").upper()
    cur_idx = CEFR_ORDER.index(cur) if cur in CEFR_ORDER else 0
    targets = [lv for lv in parse_multi_values(target_level) if lv in CEFR_ORDER]
    if not targets:
        targets = ["B2"]
    tgt_idx = max(CEFR_ORDER.index(lv) for lv in targets)
    if tgt_idx <= cur_idx:
        return {CEFR_ORDER[cur_idx]} | set(targets), 0
    bridge = {CEFR_ORDER[cur_idx], CEFR_ORDER[min(tgt_idx, cur_idx + 1)]} | set(targets)
    return bridge, tgt_idx - cur_idx


def compute_focus_topics_for_user(user: User) -> list[str]:
    occ = (user.occupation or "").upper()
    goals = parse_multi_values(user.learning_goal)
    topic_pool = set(OCCUPATION_TOPIC_MAP.get(occ, set()))
    for g in goals:
        topic_pool |= GOAL_TOPIC_MAP.get(g, set())
    topics: list[str] = []
    for t in sorted(topic_pool):
        if t not in topics:
            topics.append(t)
    if not topics:
        topics = ["speaking", "phonetics", "study", "daily_routine"]
    return topics[:6]


def cefr_to_tier(level: str) -> str:
    lv = (level or "B1").upper()
    if lv in ("A1", "A2"):
        return "Easy"
    if lv in ("B1", "B2"):
        return "Normal"
    return "Hard"


PLACEMENT_QUESTIONS: list[dict[str, Any]] = [
    {
        "question_id": "q1",
        "skill_type": "READING",
        "cefr_level": "A1",
        "prompt": "Every morning, Lan ______ coffee before going to work.",
        "options": ["drink", "drinks", "drinking", "drank"],
        "correct_index": 1,
        "explanation": "Chủ ngữ số ít 'Lan' ở thì hiện tại đơn dùng động từ thêm 's' -> 'drinks'.",
    },
    {
        "question_id": "q2",
        "skill_type": "LISTENING",
        "cefr_level": "A1",
        "prompt": "Bạn nghe thấy: \"Excuse me, could you speak a little slower, please?\" Người nói muốn gì?",
        "options": [
            "Muốn người nghe nói chậm lại",
            "Hỏi đường đến nhà ga",
            "Đặt bàn ăn tối",
            "Chào tạm biệt bạn bè",
        ],
        "correct_index": 0,
        "explanation": "'Speak a little slower' nghĩa là nói chậm hơn một chút.",
    },
    {
        "question_id": "q3",
        "skill_type": "SPEAKING",
        "cefr_level": "A2",
        "prompt": "Từ nào có nguyên âm đôi giống từ 'time' (/aɪ/) khi phát âm chuẩn tiếng Anh Mỹ?",
        "options": ["team", "fine", "sit", "late"],
        "correct_index": 1,
        "explanation": "'time' /taɪm/ và 'fine' /faɪn/ đều chứa nguyên âm đôi /aɪ/.",
    },
    {
        "question_id": "q4",
        "skill_type": "WRITING",
        "cefr_level": "A2",
        "prompt": "Chọn câu đúng ngữ pháp để viết trong email lịch sự:",
        "options": [
            "I am look forward to hear from you.",
            "I look forward to hearing from you.",
            "I looking forward hear from you.",
            "I look forward for hear you.",
        ],
        "correct_index": 1,
        "explanation": "Cấu trúc chuẩn là 'look forward to + V-ing' -> 'looking/look forward to hearing'.",
    },
    {
        "question_id": "q5",
        "skill_type": "READING",
        "cefr_level": "B1",
        "prompt": "If our team ______ earlier yesterday, we wouldn't have missed the client call.",
        "options": ["arrives", "arrived", "had arrived", "would arrive"],
        "correct_index": 2,
        "explanation": "Câu điều kiện loại 3 diễn tả giả định trái quá khứ dùng 'If + S + had + V3/ed'.",
    },
    {
        "question_id": "q6",
        "skill_type": "LISTENING",
        "cefr_level": "B1",
        "prompt": "Audio thông báo: \"The 2:15 train to Seattle has been postponed by 20 minutes due to maintenance.\" Tàu khởi hành lúc nào?",
        "options": ["2:15", "2:35", "1:55", "3:00"],
        "correct_index": 1,
        "explanation": "'Postponed by 20 minutes' là hoãn thêm 20 phút -> 2:15 + 20 phút = 2:35.",
    },
    {
        "question_id": "q7",
        "skill_type": "SPEAKING",
        "cefr_level": "B2",
        "prompt": "Trong cặp từ 'think' (/θɪŋk/) và 'this' (/ðɪs/), sự khác biệt chính xác của âm đầu là gì?",
        "options": [
            "/θ/ vô thanh còn /ð/ hữu thanh ở vị trí đầu lưỡi chạm răng",
            "Cả hai đều phát âm giống chữ 't' tiếng Việt",
            "/θ/ là âm mũi còn /ð/ là âm môi",
            "Không có sự khác biệt nào",
        ],
        "correct_index": 0,
        "explanation": "/θ/ (think) là âm xát răng vô thanh; /ð/ (this) dùng cùng khẩu hình nhưng rung dây thanh.",
    },
    {
        "question_id": "q8",
        "skill_type": "WRITING",
        "cefr_level": "B2",
        "prompt": "Chọn từ nối phù hợp nhất: \"Remote work increases flexibility; ______, it requires strong self-discipline.\"",
        "options": ["moreover", "nevertheless", "therefore", "consequently"],
        "correct_index": 1,
        "explanation": "Hai vế mang nghĩa tương phản (linh hoạt vs đòi hỏi kỷ luật cao) -> dùng 'nevertheless' (tuy nhiên).",
    },
    {
        "question_id": "q9",
        "skill_type": "READING",
        "cefr_level": "C1",
        "prompt": "Not only ______ the pronunciation errors, but the AI system also explains how to adjust tongue placement.",
        "options": [
            "it detects",
            "does it detect",
            "detects it",
            "did it detected",
        ],
        "correct_index": 1,
        "explanation": "Đảo ngữ với 'Not only' đứng đầu câu: Not only + trợ động từ + S + V nguyên mẫu -> 'does it detect'.",
    },
    {
        "question_id": "q10",
        "skill_type": "LISTENING",
        "cefr_level": "C1",
        "prompt": "Người nói nhận xét: \"That proposal sounds promising on paper, yet I remain skeptical about its scalability.\" Thái độ của họ là gì?",
        "options": [
            "Hoàn toàn ủng hộ triển khai ngay",
            "Thấy ý tưởng ổn về lý thuyết nhưng còn hoài nghi khả năng mở rộng",
            "Phản đối toàn bộ nội dung đề xuất",
            "Không hiểu nội dung bản đề xuất",
        ],
        "correct_index": 1,
        "explanation": "'On paper' (trên lý thuyết) đi cùng 'skeptical about its scalability' (nghi ngờ khả năng mở rộng).",
    },
    {
        "question_id": "q11",
        "skill_type": "SPEAKING",
        "cefr_level": "C2",
        "prompt": "Hiện tượng nối âm và đồng hóa (assimilation) trong câu nói tự nhiên \"Would you mind\" ở tiếng Anh Mỹ thường đọc thành gì?",
        "options": [
            "/wʊd juː maɪnd/ tách rời hoàn toàn",
            "/wʊdʒə maɪnd/ (/d/ + /j/ -> /dʒ/)",
            "/wʊt ʃuː maɪnd/",
            "/wʊl juː maɪnd/",
        ],
        "correct_index": 1,
        "explanation": "Trong nối âm tự nhiên, /d/ đứng trước /j/ biến đổi thành âm tắc-xát /dʒ/ ('would you' -> /wʊdʒə/).",
    },
    {
        "question_id": "q12",
        "skill_type": "WRITING",
        "cefr_level": "C2",
        "prompt": "Câu nào thể hiện văn phong học thuật súc tích và chính xác nhất?",
        "options": [
            "Spaced repetition is a very good thing that helps learners remember stuff better.",
            "Empirical evidence corroborates the efficacy of spaced repetition in mitigating memory decay.",
            "People use spaced repetition because forgetting is bad for students.",
            "We think flashcards spaced out can be useful sometimes for memory.",
        ],
        "correct_index": 1,
        "explanation": "Sử dụng chính xác cụm học thuật ('empirical evidence', 'corroborates', 'efficacy', 'mitigating memory decay').",
    },
]


def get_placement_questions() -> list[PlacementQuestionOut]:
    return [
        PlacementQuestionOut(
            question_id=q["question_id"],
            skill_type=q["skill_type"],
            cefr_level=q["cefr_level"],
            prompt=q["prompt"],
            options=q["options"],
        )
        for q in PLACEMENT_QUESTIONS
    ]


async def ensure_placement_assignment(db: AsyncSession, fallback_creator_id: UUID) -> Assignment:
    res = await db.execute(select(Assignment).where(Assignment.assignment_id == PLACEMENT_ASSIGNMENT_ID))
    existing = res.scalar_one_or_none()
    if existing is not None:
        return existing

    owner_res = await db.execute(
        select(User.user_id).where(User.role.in_([UserRole.ADMIN, UserRole.LECTURER])).limit(1)
    )
    owner_id = owner_res.scalar_one_or_none() or fallback_creator_id

    assignment = Assignment(
        assignment_id=PLACEMENT_ASSIGNMENT_ID,
        created_by=owner_id,
        skill_type=SkillType.READING,
        title="Placement Test (CEFR A1-C2)",
        content_prompt="Bài đánh giá trình độ 4 kỹ năng giúp AI phân loại cấp độ và gợi ý bài tập.",
        media_url=None,
        reference_answers={"is_placement_test": True, "difficulty_level": "B1"},
    )
    db.add(assignment)
    await db.commit()
    await db.refresh(assignment)
    return assignment


def _compute_recommended_level(weighted_score: float) -> str:
    if weighted_score < 28.0:
        return "A1"
    if weighted_score < 45.0:
        return "A2"
    if weighted_score < 62.0:
        return "B1"
    if weighted_score < 78.0:
        return "B2"
    if weighted_score < 90.0:
        return "C1"
    return "C2"


def _assignment_level(assignment: Assignment) -> str:
    ref = assignment.reference_answers or {}
    raw = str(ref.get("difficulty_level") or "").upper()
    if raw in CEFR_ORDER:
        return raw
    return "C1" if "hard" in assignment.title.lower() else "B1"


async def _pick_recommended_assignments(
    db: AsyncSession,
    effective_level: str,
    skill_scores: dict[str, float],
    explicit_ids: list[str] | None = None,
    user: User | None = None,
) -> list[Assignment]:
    res = await db.execute(
        select(Assignment)
        .where(Assignment.assignment_id != PLACEMENT_ASSIGNMENT_ID)
        .order_by(Assignment.created_at.desc())
    )
    all_assignments = list(res.scalars().all())
    if not all_assignments:
        return []

    if explicit_ids:
        id_map = {str(a.assignment_id): a for a in all_assignments}
        picked = [id_map[aid] for aid in explicit_ids if aid in id_map]
        if picked:
            return picked

    target_tier = cefr_to_tier(effective_level)
    weak_skills = {s for s, sc in skill_scores.items() if sc < 70.0}
    target_lvl = (user.target_level if user and user.target_level else effective_level).upper()
    bridge_levels, _ = compute_bridge_levels(effective_level, target_lvl)
    occ = (user.occupation or "").upper() if user else ""
    goals = parse_multi_values(user.learning_goal) if user else []
    preferred_topics = set(OCCUPATION_TOPIC_MAP.get(occ, set()))
    preferred_skills = set(OCCUPATION_SKILL_BOOST.get(occ, set()))
    for g in goals:
        preferred_topics |= GOAL_TOPIC_MAP.get(g, set())
        preferred_skills |= GOAL_SKILL_BOOST.get(g, set())
    user_age = user.age if user else None

    def sort_key(a: Assignment) -> tuple[int, int, int, int, str]:
        a_lvl = _assignment_level(a)
        if a_lvl in bridge_levels:
            lvl_rank = 0 if a_lvl == effective_level else 1
        elif cefr_to_tier(a_lvl) == target_tier:
            lvl_rank = 2
        else:
            lvl_rank = 3

        ref = a.reference_answers or {}
        tags_text = " ".join(
            [str(t).lower() for t in (ref.get("tags") or [])]
            + [a.title.lower(), a.content_prompt.lower()]
        )
        age_penalty = (
            1
            if (
                user_age is not None
                and user_age <= 17
                and a_lvl in ("C1", "C2")
                and any(k in tags_text for k in ("methodology", "neuroscience", "empirical"))
            )
            else 0
        )

        needs_boost = 0 if a.skill_type.value in weak_skills else 1
        profile_match = (
            0
            if (
                a.skill_type.value in preferred_skills
                or any(topic.replace("_", " ") in tags_text or topic in tags_text for topic in preferred_topics)
            )
            else 1
        )
        return (age_penalty, lvl_rank, needs_boost, profile_match, str(a.assignment_id))

    return sorted(all_assignments, key=sort_key)[:6]


async def build_personalized_recommendations(db: AsyncSession, user: User) -> UserRecommendationsOut:
    """Build AI learning roadmap and assignment recommendations using profile + latest placement test."""
    latest_sub_res = await db.execute(
        select(Submission)
        .where(
            Submission.user_id == user.user_id,
            Submission.assignment_id == PLACEMENT_ASSIGNMENT_ID,
        )
        .order_by(Submission.submitted_at.desc())
        .limit(1)
    )
    latest_sub = latest_sub_res.scalar_one_or_none()
    skill_scores: dict[str, float] = {}
    if latest_sub is not None:
        fb = latest_sub.ai_feedback or {}
        skill_scores = {str(k): float(v) for k, v in (fb.get("skill_scores") or {}).items()}

    current_lvl = (user.current_level or "A1").upper()
    target_levels = sorted(
        {lv for lv in parse_multi_values(user.target_level) if lv in CEFR_ORDER},
        key=lambda lv: CEFR_ORDER.index(lv),
    ) or ["B2"]
    target_lvl_str = ",".join(target_levels)
    goal_codes = parse_multi_values(user.learning_goal)
    bridge_levels, gap_steps = compute_bridge_levels(current_lvl, target_lvl_str)
    focus_topics = compute_focus_topics_for_user(user)
    recommended = await _pick_recommended_assignments(
        db=db,
        effective_level=current_lvl,
        skill_scores=skill_scores,
        explicit_ids=None,
        user=user,
    )

    occ_label = OCCUPATION_LABELS_VI.get((user.occupation or "").upper(), "Người học")
    goal_labels = [GOAL_LABELS_VI.get(g, g) for g in goal_codes]
    goal_label = ", ".join(goal_labels) if goal_labels else "nâng cao tiếng Anh toàn diện"
    target_display = ", ".join(target_levels)
    weak_skills = [s for s, sc in skill_scores.items() if sc < 70.0]
    bridge_str = " → ".join(sorted(bridge_levels, key=lambda x: CEFR_ORDER.index(x) if x in CEFR_ORDER else 0))

    if gap_steps > 0:
        summary = (
            f"Lộ trình AI cho {occ_label} hướng tới mục tiêu {goal_label}: "
            f"từ {current_lvl} lên {target_display} ({gap_steps} bậc CEFR). "
            f"Ưu tiên bài tập dải {bridge_str} và các chủ đề {', '.join(focus_topics[:3])}."
        )
    else:
        summary = (
            f"Lộ trình duy trì & nâng cao cho {occ_label} ({goal_label}) ở trình độ {current_lvl}. "
            f"Tập trung củng cố {', '.join(focus_topics[:3])}."
        )
    if weak_skills:
        summary += f" Nên bồi dưỡng thêm kỹ năng: {', '.join(weak_skills)}."

    return UserRecommendationsOut(
        current_level=current_lvl,
        target_level=target_lvl_str,
        target_levels=target_levels,
        occupation=user.occupation,
        learning_goal=user.learning_goal,
        learning_goals=goal_codes,
        target_gap_steps=gap_steps,
        focus_topics=focus_topics,
        ai_roadmap_summary=summary,
        recommended_assignment_ids=[str(a.assignment_id) for a in recommended],
        recommended_assignments=[AssignmentOut.model_validate(a) for a in recommended],
    )


async def grade_and_persist_placement(
    db: AsyncSession,
    user: User,
    answers: dict[str, int],
) -> PlacementResultOut:
    await ensure_placement_assignment(db, user.user_id)

    question_results: list[PlacementQuestionResultOut] = []
    skill_totals: dict[str, list[float]] = {s.value: [] for s in SkillType}
    earned_weight = 0.0
    total_weight = 0.0
    correct_count = 0

    for q in PLACEMENT_QUESTIONS:
        qid = q["question_id"]
        selected = answers.get(qid)
        correct_idx = int(q["correct_index"])
        is_correct = selected is not None and int(selected) == correct_idx
        if is_correct:
            correct_count += 1

        w = CEFR_WEIGHTS.get(q["cefr_level"], 1.0)
        total_weight += w
        if is_correct:
            earned_weight += w

        skill_totals.setdefault(q["skill_type"], []).append(100.0 if is_correct else 0.0)
        question_results.append(
            PlacementQuestionResultOut(
                question_id=qid,
                skill_type=q["skill_type"],
                cefr_level=q["cefr_level"],
                prompt=q["prompt"],
                options=q["options"],
                selected_index=selected,
                correct_index=correct_idx,
                is_correct=is_correct,
                explanation=q["explanation"],
            )
        )

    weighted_score = round((earned_weight / total_weight) * 100.0, 1) if total_weight > 0 else 0.0
    skill_scores = {
        sk: round(sum(vals) / len(vals), 1) if vals else 0.0
        for sk, vals in skill_totals.items()
    }
    ai_level = _compute_recommended_level(weighted_score)
    recommended = await _pick_recommended_assignments(db, ai_level, skill_scores, user=user)
    rec_ids = [str(a.assignment_id) for a in recommended]

    feedback_payload: dict[str, Any] = {
        "method": "placement_test_v1",
        "score_percent": weighted_score,
        "correct_count": correct_count,
        "total_questions": len(PLACEMENT_QUESTIONS),
        "ai_recommended_level": ai_level,
        "lecturer_adjusted_level": None,
        "skill_scores": skill_scores,
        "recommended_assignment_ids": rec_ids,
        "question_results": [qr.model_dump() for qr in question_results],
    }

    now = datetime.now(timezone.utc)
    submission = Submission(
        user_id=user.user_id,
        assignment_id=PLACEMENT_ASSIGNMENT_ID,
        student_answer=json.dumps(answers, ensure_ascii=False),
        ai_score=weighted_score,
        ai_feedback=feedback_payload,
        lecturer_score=None,
        lecturer_feedback=None,
        final_score=weighted_score,
        status=SubmissionStatus.AI_PROCESSED,
        submitted_at=now,
    )
    user.current_level = ai_level
    db.add(submission)
    await db.commit()
    await db.refresh(submission)

    return PlacementResultOut(
        submission_id=submission.submission_id,
        user_id=user.user_id,
        score_percent=weighted_score,
        correct_count=correct_count,
        total_questions=len(PLACEMENT_QUESTIONS),
        ai_recommended_level=ai_level,
        effective_level=user.current_level,
        effective_tier=cefr_to_tier(user.current_level),
        lecturer_adjusted_level=None,
        lecturer_note=None,
        skill_scores=skill_scores,
        question_results=question_results,
        recommended_assignments=[AssignmentOut.model_validate(a) for a in recommended],
        submitted_at=submission.submitted_at,
        approved_at=submission.approved_at,
    )


def _parse_question_results(fb: dict[str, Any]) -> list[PlacementQuestionResultOut]:
    raw_list = fb.get("question_results") or []
    parsed: list[PlacementQuestionResultOut] = []
    for item in raw_list:
        if isinstance(item, dict):
            parsed.append(PlacementQuestionResultOut(**item))
    return parsed


async def get_latest_placement_for_user(db: AsyncSession, user: User) -> PlacementResultOut | None:
    res = await db.execute(
        select(Submission)
        .where(
            Submission.user_id == user.user_id,
            Submission.assignment_id == PLACEMENT_ASSIGNMENT_ID,
        )
        .order_by(Submission.submitted_at.desc())
        .limit(1)
    )
    submission = res.scalar_one_or_none()
    if submission is None:
        return None

    fb = submission.ai_feedback or {}
    skill_scores = {str(k): float(v) for k, v in (fb.get("skill_scores") or {}).items()}
    explicit_ids = [str(x) for x in (fb.get("recommended_assignment_ids") or [])]
    effective_level = user.current_level or str(
        fb.get("lecturer_adjusted_level") or fb.get("ai_recommended_level") or "A1"
    )
    recommended = await _pick_recommended_assignments(
        db, effective_level, skill_scores, explicit_ids=explicit_ids, user=user
    )

    return PlacementResultOut(
        submission_id=submission.submission_id,
        user_id=user.user_id,
        score_percent=float(fb.get("score_percent", submission.ai_score or 0.0)),
        correct_count=int(fb.get("correct_count", 0)),
        total_questions=int(fb.get("total_questions", len(PLACEMENT_QUESTIONS))),
        ai_recommended_level=str(fb.get("ai_recommended_level", effective_level)),
        effective_level=effective_level,
        effective_tier=cefr_to_tier(effective_level),
        lecturer_adjusted_level=fb.get("lecturer_adjusted_level"),
        lecturer_note=submission.lecturer_feedback,
        skill_scores=skill_scores,
        question_results=_parse_question_results(fb),
        recommended_assignments=[AssignmentOut.model_validate(a) for a in recommended],
        submitted_at=submission.submitted_at,
        approved_at=submission.approved_at,
    )


async def list_all_placement_results(
    db: AsyncSession,
    limit: int = 100,
    offset: int = 0,
) -> list[PlacementAdminRecordOut]:
    res = await db.execute(
        select(Submission, User)
        .join(User, Submission.user_id == User.user_id)
        .where(Submission.assignment_id == PLACEMENT_ASSIGNMENT_ID)
        .order_by(Submission.submitted_at.desc())
        .offset(offset)
        .limit(limit)
    )
    rows = res.all()
    records: list[PlacementAdminRecordOut] = []
    for sub, student in rows:
        fb = sub.ai_feedback or {}
        records.append(
            PlacementAdminRecordOut(
                submission_id=sub.submission_id,
                user_id=student.user_id,
                full_name=student.full_name,
                email=student.email,
                current_level=student.current_level,
                score_percent=float(fb.get("score_percent", sub.ai_score or 0.0)),
                correct_count=int(fb.get("correct_count", 0)),
                total_questions=int(fb.get("total_questions", len(PLACEMENT_QUESTIONS))),
                ai_recommended_level=str(fb.get("ai_recommended_level", student.current_level)),
                lecturer_adjusted_level=fb.get("lecturer_adjusted_level"),
                lecturer_note=sub.lecturer_feedback,
                skill_scores={str(k): float(v) for k, v in (fb.get("skill_scores") or {}).items()},
                recommended_assignment_ids=[str(x) for x in (fb.get("recommended_assignment_ids") or [])],
                question_results=_parse_question_results(fb),
                submitted_at=sub.submitted_at,
                approved_at=sub.approved_at,
            )
        )
    return records


async def adjust_placement_result(
    db: AsyncSession,
    submission_id: UUID,
    reviewer: User,
    payload: PlacementAdjustRequest,
) -> PlacementAdminRecordOut:
    adjusted = payload.adjusted_level.strip().upper()
    if adjusted not in CEFR_ORDER:
        raise HTTPException(
            status_code=status.HTTP_422_UNPROCESSABLE_ENTITY,
            detail="adjusted_level must be one of A1, A2, B1, B2, C1, C2",
        )

    res = await db.execute(
        select(Submission).where(
            Submission.submission_id == submission_id,
            Submission.assignment_id == PLACEMENT_ASSIGNMENT_ID,
        )
    )
    sub = res.scalar_one_or_none()
    if sub is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Placement submission not found")

    student_res = await db.execute(select(User).where(User.user_id == sub.user_id))
    student = student_res.scalar_one_or_none()
    if student is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Student not found")

    fb = dict(sub.ai_feedback or {})
    skill_scores = {str(k): float(v) for k, v in (fb.get("skill_scores") or {}).items()}
    if payload.recommended_assignment_ids is not None:
        rec_ids = [str(x) for x in payload.recommended_assignment_ids]
    else:
        picked = await _pick_recommended_assignments(db, adjusted, skill_scores)
        rec_ids = [str(a.assignment_id) for a in picked]

    fb["lecturer_adjusted_level"] = adjusted
    fb["recommended_assignment_ids"] = rec_ids

    sub.ai_feedback = fb
    sub.lecturer_feedback = payload.lecturer_note.strip() or None
    sub.reviewed_by = reviewer.user_id
    sub.status = SubmissionStatus.ADMIN_APPROVED
    sub.approved_at = datetime.now(timezone.utc)
    student.current_level = adjusted

    await db.commit()
    await db.refresh(sub)
    await db.refresh(student)

    return PlacementAdminRecordOut(
        submission_id=sub.submission_id,
        user_id=student.user_id,
        full_name=student.full_name,
        email=student.email,
        current_level=student.current_level,
        score_percent=float(fb.get("score_percent", sub.ai_score or 0.0)),
        correct_count=int(fb.get("correct_count", 0)),
        total_questions=int(fb.get("total_questions", len(PLACEMENT_QUESTIONS))),
        ai_recommended_level=str(fb.get("ai_recommended_level", adjusted)),
        lecturer_adjusted_level=adjusted,
        lecturer_note=sub.lecturer_feedback,
        skill_scores=skill_scores,
        recommended_assignment_ids=rec_ids,
        question_results=_parse_question_results(fb),
        submitted_at=sub.submitted_at,
        approved_at=sub.approved_at,
    )
