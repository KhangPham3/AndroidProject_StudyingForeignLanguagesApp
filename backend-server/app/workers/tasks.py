import logging
import uuid

from celery.signals import worker_process_init
from sqlalchemy import select
from sqlalchemy.orm import Session

from app.ai.factory import ai_registry
from app.core.database import SyncSessionLocal
from app.models.enums import SubmissionStatus
from app.models.models import Assignment, Submission
from app.workers.celery_app import celery_app

logger = logging.getLogger(__name__)


@worker_process_init.connect
def init_worker_ai_engines(**_kwargs) -> None:
    """Preload singleton NLP AI engine once when each Celery worker process boots."""
    ai_registry.init_engines(load_speech=False, load_nlp=True)


def grade_submission_with_session(submission_id: uuid.UUID, db: Session) -> float:
    """Run NLP grading for a submission using a provided synchronous DB session."""
    ai_registry.init_engines(load_speech=False, load_nlp=True)
    assert ai_registry.nlp_grader is not None

    submission = db.execute(
        select(Submission).where(Submission.submission_id == submission_id)
    ).scalar_one_or_none()
    if submission is None:
        raise ValueError(f"Submission {submission_id} not found")

    if submission.status == SubmissionStatus.ADMIN_APPROVED:
        logger.info("Skipping AI grading for %s: already ADMIN_APPROVED", submission_id)
        return float(submission.ai_score if submission.ai_score is not None else (submission.final_score or 0.0))

    assignment = db.execute(
        select(Assignment).where(Assignment.assignment_id == submission.assignment_id)
    ).scalar_one_or_none()
    if assignment is None:
        raise ValueError(f"Assignment {submission.assignment_id} not found")

    result = ai_registry.nlp_grader.grade(
        skill_type=assignment.skill_type,
        student_answer=submission.student_answer,
        reference_answers=assignment.reference_answers or {},
    )
    # Re-check status before commit to avoid overwriting concurrent lecturer approval
    db.refresh(submission, attribute_names=["status"])
    if submission.status == SubmissionStatus.ADMIN_APPROVED:
        logger.info("Skipping AI overwrite for %s: approved while grading", submission_id)
        return float(submission.ai_score if submission.ai_score is not None else (submission.final_score or 0.0))

    submission.ai_score = result.score
    submission.ai_feedback = result.feedback
    submission.status = SubmissionStatus.AI_PROCESSED
    db.commit()
    return result.score


@celery_app.task(name="app.workers.tasks.grade_submission_task", bind=True, max_retries=2)
def grade_submission_task(self, submission_id_str: str) -> dict:
    """Celery task for asynchronous grading of Writing/Listening/Reading/Speaking submissions."""
    submission_id = uuid.UUID(submission_id_str)
    try:
        with SyncSessionLocal() as db:
            score = grade_submission_with_session(submission_id, db)
    except ValueError:
        raise
    except Exception as exc:
        logger.warning("Transient error grading %s (%s); scheduling retry.", submission_id_str, exc)
        raise self.retry(exc=exc, countdown=5)
    logger.info("Graded submission %s -> ai_score=%.1f", submission_id, score)
    return {"submission_id": submission_id_str, "ai_score": score, "status": SubmissionStatus.AI_PROCESSED.value}
