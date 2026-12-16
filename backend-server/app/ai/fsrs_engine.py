from datetime import datetime, timedelta, timezone
import math

from app.ai.interfaces import FSRSUpdateResult, IFSRSScheduler

# Default FSRS v6 21-parameter weight vector
DEFAULT_FSRS_V6_WEIGHTS: list[float] = [
    0.212, 1.2931, 2.3065, 8.2956,
    6.4133, 0.8334, 3.0194, 0.001,
    1.8722, 0.1666, 0.796, 1.4835,
    0.0614, 0.2629, 1.6483, 0.6014,
    1.8729, 0.5425, 0.0912, 0.0658,
    0.1542,
]


def compute_retrievability(elapsed_days: float, stability: float) -> float:
    """Compute FSRS retrievability R(t, S) = 0.9^(t / S)."""
    if stability <= 0:
        return 0.0
    if elapsed_days <= 0:
        return 1.0
    return float(max(0.0, min(1.0, math.pow(0.9, elapsed_days / stability))))


class FSRSv6Engine(IFSRSScheduler):
    """FSRS v6 DSR scheduler using `fsrs` library when available with exact DSR math."""

    def __init__(self, desired_retention: float = 0.9) -> None:
        self.desired_retention = desired_retention

    def review(
        self,
        difficulty: float,
        stability: float,
        last_review_at: datetime | None,
        reviewed_at: datetime,
        rating: int,
        weights: list[float] | None = None,
    ) -> FSRSUpdateResult:
        if reviewed_at.tzinfo is None:
            reviewed_at = reviewed_at.replace(tzinfo=timezone.utc)

        w = list(weights) if weights and len(weights) == 21 else list(DEFAULT_FSRS_V6_WEIGHTS)
        if last_review_at is not None:
            if last_review_at.tzinfo is None:
                last_review_at = last_review_at.replace(tzinfo=timezone.utc)
            elapsed_days = max(0.0, (reviewed_at - last_review_at).total_seconds() / 86400.0)
        else:
            elapsed_days = 0.0

        # Try official `fsrs` package first
        try:
            from fsrs import Card, Rating, Scheduler, State  # type: ignore

            scheduler = Scheduler(
                parameters=tuple(w),
                desired_retention=self.desired_retention,
                enable_fuzzing=False,
            )
            card = Card()
            if last_review_at is not None and stability > 0:
                card.stability = float(stability)
                card.difficulty = float(max(1.0, min(10.0, difficulty)))
                card.last_review = last_review_at
                card.state = State.Review
                card.step = None
            rating_map = {
                1: Rating.Again,
                2: Rating.Hard,
                3: Rating.Good,
                4: Rating.Easy,
            }
            updated_card, _ = scheduler.review_card(card, rating_map[rating], reviewed_at)
            new_s = float(updated_card.stability or max(0.5, stability))
            new_d = float(updated_card.difficulty or difficulty)
            new_due = updated_card.due
            if new_due.tzinfo is None:
                new_due = new_due.replace(tzinfo=timezone.utc)
            r_now = compute_retrievability(elapsed_days, new_s)
            return FSRSUpdateResult(
                difficulty=round(new_d, 4),
                stability=round(new_s, 4),
                retrievability=round(r_now, 4),
                due_date=new_due,
                elapsed_days=round(elapsed_days, 4),
                weights=w,
            )
        except Exception:
            # Deterministic FSRS v6 DSR fallback formula
            r_prev = compute_retrievability(elapsed_days, max(stability, 0.1))
            # Difficulty update (bounded 1..10)
            delta_d = -w[6] * (rating - 3)
            new_d = max(1.0, min(10.0, difficulty + delta_d))

            if rating == 1:  # Again (lapse)
                new_s = max(0.4, w[11] * (new_d ** -w[12]) * ((stability + 1.0) ** w[13] - 1.0))
                interval_days = max(0.01, new_s * 0.25)
            else:
                hard_penalty = w[15] if rating == 2 else 1.0
                easy_bonus = w[16] if rating == 4 else 1.0
                if last_review_at is None:
                    new_s = max(0.5, w[min(rating - 1, 3)])
                else:
                    s_inc = (
                        math.exp(w[8])
                        * (11.0 - new_d)
                        * (max(stability, 0.1) ** -w[9])
                        * (math.exp(w[10] * (1.0 - r_prev)) - 1.0)
                        * hard_penalty
                        * easy_bonus
                    )
                    new_s = max(0.5, stability * (1.0 + max(0.0, s_inc)))
                interval_days = max(1.0, new_s * (math.log(self.desired_retention) / math.log(0.9)))

            due_date = reviewed_at + timedelta(days=interval_days)
            return FSRSUpdateResult(
                difficulty=round(new_d, 4),
                stability=round(new_s, 4),
                retrievability=round(compute_retrievability(0.0, new_s), 4),
                due_date=due_date,
                elapsed_days=round(elapsed_days, 4),
                weights=w,
            )
