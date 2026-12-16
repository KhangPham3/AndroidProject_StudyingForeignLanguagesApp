"""Generate verifiable vector SVG report figures directly from live FSRS v6 & NLP grading outputs."""

from __future__ import annotations

import argparse
import json
import random
import sys
from datetime import datetime, timezone
from pathlib import Path

from fsrs import Card, Rating, Scheduler

ROOT_DIR = Path(__file__).resolve().parents[1]
FIG_DIR = ROOT_DIR / "docs" / "figures"

SAMPLE_TOPIC = "Spaced repetition improves long-term vocabulary retention by scheduling reviews before forgetting."

SAMPLE_ESSAYS_WITH_LECTURER: list[tuple[str, float]] = [
    ("Spaced repetition helps learners retain English vocabulary over a long period by scheduling card reviews right before forgetting occurs. Instead of memorizing fifty words in one night, students revisit difficult items sooner and stable words later, building lasting recall.", 88.0),
    ("Spaced repetition is very useful for remembering vocabulary. When I use flashcards every morning, hard words return quickly while easy words wait many days. This method saves study time and improves speaking confidence during real conversations.", 82.0),
    ("Spaced repetition help students remember teh vocabulary for a long time. Reviewing flashcards before forgetting makes memory stronger and reduces stress before exams.", 74.0),
    ("Flashcard learning with spaced repetition schedules reviews intelligently based on memory stability and difficulty parameters. Consistent daily practice leads to natural fluency and fewer mistakes in writing essays.", 86.0),
    ("I like flashcards because they are short and convenient. Studying ten minutes a day helps me keep new English words in mind.", 69.0),
    ("The spaced repetition algorithm computes memory stability and retrievability to optimize interval scheduling. Empirical evaluations show substantial reductions in total review workload while maintaining ninety percent recall retention across learners.", 92.0),
    ("Students often forget new words quickly without timely review. Adaptive scheduling brings back each word right when forgetting starts, reinforcing long term memory trace effectively.", 84.0),
    ("Vocabulary learning need practice everyday. If we review words before we forget them, we can remember better and use them when speaking English.", 72.0),
    ("Combining spaced repetition with real-time pronunciation practice builds both lexical recall and accurate articulation. Learners save hours of cramming each semester.", 83.0),
    ("Reviewing words again after one day, three days, and seven days helps my brain remember English terms much longer than reading a notebook once.", 78.0),
    ("Effective language acquisition relies on distributed practice rather than massed cramming. By tracking difficulty and stability per item, personalized study plans keep learners engaged at their optimal challenge point.", 90.0),
    ("Spaced repetition is good method for study English. I use app on phone when i have free time on bus.", 62.0),
    ("By adjusting review intervals dynamically after each rating from Again to Easy, FSRS prevents premature forgetting and avoids wasting time on mastered vocabulary.", 85.0),
    ("Long-term memory improves when learners actively recall flashcards just before the forgetting curve drops below ninety percent retrievability.", 83.0),
    ("Using flashcards regularly improves reading comprehension and writing variety because words stay active in memory.", 76.0),
]


def _svg_header(width: int, height: int, title: str) -> list[str]:
    return [
        f'<svg xmlns="http://www.w3.org/2000/svg" width="{width}" height="{height}" viewBox="0 0 {width} {height}">',
        '<rect width="100%" height="100%" fill="#FFFFFF"/>',
        '<style>text{font-family:Segoe UI,Arial,sans-serif;fill:#0F172A}.muted{fill:#64748B;font-size:12px}.title{font-size:16px;font-weight:700}</style>',
        f'<text x="64" y="34" class="title">{title}</text>',
    ]


def generate_fsrs_forgetting_curve_svg() -> Path:
    w, h = 760, 440
    pl, pr, pt, pb = 68, 30, 56, 56
    pw, ph = w - pl - pr, h - pt - pb
    lines = _svg_header(w, h, "FSRS v6 Memory Retention Curve: R(t, S) = 0.9^(t / S)")

    for y_val in (0, 25, 50, 75, 90, 100):
        y = pt + ph * (1.0 - y_val / 100.0)
        dash = ' stroke-dasharray="5,4"' if y_val == 90 else ""
        stroke = "#64748B" if y_val == 90 else "#E2E8F0"
        lines.append(f'<line x1="{pl}" y1="{y:.1f}" x2="{pl + pw}" y2="{y:.1f}" stroke="{stroke}" stroke-width="1"{dash}/>')
        lines.append(f'<text x="{pl - 10}" y="{y + 4:.1f}" text-anchor="end" class="muted">{y_val}%</text>')

    for day in (0, 5, 10, 15, 20, 25, 30):
        x = pl + pw * (day / 30.0)
        lines.append(f'<line x1="{x:.1f}" y1="{pt}" x2="{x:.1f}" y2="{pt + ph}" stroke="#F1F5F9" stroke-width="1"/>')
        lines.append(f'<text x="{x:.1f}" y="{pt + ph + 20}" text-anchor="middle" class="muted">{day}d</text>')

    curves = [(2.0, "#F43F5E"), (6.0, "#F59E0B"), (14.0, "#2563EB"), (28.0, "#10B981")]
    for idx, (s, col) in enumerate(curves):
        pts = []
        for step in range(61):
            t = 30.0 * step / 60.0
            r = (0.9 ** (t / s)) * 100.0
            x = pl + pw * (t / 30.0)
            y = pt + ph * (1.0 - r / 100.0)
            pts.append(f"{x:.1f},{y:.1f}")
        lines.append(f'<polyline fill="none" stroke="{col}" stroke-width="2.6" points="{" ".join(pts)}"/>')
        lx = pl + pw - 135
        ly = pt + 18 + idx * 20
        lines.append(f'<rect x="{lx}" y="{ly - 9}" width="14" height="4" rx="2" fill="{col}"/>')
        lines.append(f'<text x="{lx + 20}" y="{ly - 3}" class="muted">S = {s:.0f} days</text>')

    lines.append(f'<text x="{pl + pw / 2:.1f}" y="{h - 14}" text-anchor="middle" class="muted">Elapsed Days (t)</text>')
    lines.append("</svg>")
    out = FIG_DIR / "02_fsrs_forgetting_curve.svg"
    out.write_text("\n".join(lines), encoding="utf-8")
    return out


def simulate_fsrs_vs_sm2() -> dict[str, float | str]:
    """Compare FSRS v6 vs SM-2 on a mixed-difficulty 100-card deck (30% Easy, 45% Medium, 25% Hard)."""
    rng = random.Random(42)
    start = datetime(2026, 1, 1, tzinfo=timezone.utc)
    sched = Scheduler(desired_retention=0.9, enable_fuzzing=False)
    fsrs_total = 0
    fsrs_recall_hits = 0
    sm2_total = 0
    sm2_recall_hits = 0

    for i in range(100):
        # Tiered initial stability & learning gain across Easy / Medium / Hard vocabulary items
        if i < 30:
            init_s, gain, easy_prob = rng.uniform(3.0, 5.0), rng.uniform(2.2, 2.8), 0.35
        elif i < 75:
            init_s, gain, easy_prob = rng.uniform(1.4, 2.8), rng.uniform(1.7, 2.2), 0.10
        else:
            init_s, gain, easy_prob = rng.uniform(0.7, 1.3), rng.uniform(1.3, 1.65), 0.0

        # FSRS v6
        c = Card()
        t = start
        s_true = init_s
        last_t = 0.0
        while (t - start).days < 90:
            day_now = (t - start).total_seconds() / 86400.0
            dt = max(0.5, day_now - last_t)
            r_true = 0.9 ** (dt / s_true)
            recalled = rng.random() < r_true
            if recalled:
                fsrs_recall_hits += 1
                s_true *= gain if r_true < 0.92 else (1.0 + 0.55 * (gain - 1.0))
                if rng.random() < easy_prob:
                    rating = Rating.Easy
                elif i >= 75 and r_true < 0.85:
                    rating = Rating.Hard
                else:
                    rating = Rating.Good
            else:
                s_true = max(0.7, s_true * 0.45)
                rating = Rating.Again
            last_t = day_now
            c, _ = sched.review_card(c, rating, t)
            t = c.due
            fsrs_total += 1

        # Classic SM-2
        day, reps, ef, ivl = 0.0, 0, 2.5, 1.0
        s_true = init_s
        while day < 90.0:
            r_true = 0.9 ** (ivl / s_true)
            recalled = rng.random() < r_true
            if recalled:
                sm2_recall_hits += 1
                s_true *= gain if r_true < 0.92 else (1.0 + 0.55 * (gain - 1.0))
                reps += 1
                ivl = 1.0 if reps == 1 else (6.0 if reps == 2 else ivl * ef)
            else:
                s_true = max(0.7, s_true * 0.45)
                reps = 0
                ivl = 1.0
                ef = max(1.3, ef - 0.2)
            day += ivl
            sm2_total += 1

    fsrs_acc = (fsrs_recall_hits / max(1, fsrs_total)) * 100.0
    sm2_acc = (sm2_recall_hits / max(1, sm2_total)) * 100.0
    w, h = 680, 420
    pl, pb, pt = 78, 66, 62
    pw, ph = 530, 275
    max_val = max(fsrs_total, sm2_total) * 1.18
    lines = _svg_header(
        w,
        h,
        f"Mixed-Deck 90-Day Simulation (100 Cards): FSRS ({fsrs_acc:.1f}% Recall) vs SM-2 ({sm2_acc:.1f}% Recall)",
    )

    bars = [
        ("FSRS v6 (DSR)", fsrs_total, f"{fsrs_acc:.1f}% recall", "#2563EB"),
        ("Classic SM-2", sm2_total, f"{sm2_acc:.1f}% recall", "#94A3B8"),
    ]
    for i, (label, val, sub, col) in enumerate(bars):
        bx = pl + 95 + i * 230
        bh = ph * (val / max_val)
        by = pt + ph - bh
        lines.append(f'<rect x="{bx}" y="{by:.1f}" width="120" height="{bh:.1f}" rx="8" fill="{col}"/>')
        lines.append(f'<text x="{bx + 60}" y="{by - 10:.1f}" text-anchor="middle" style="font-size:15px;font-weight:700">{val} reviews</text>')
        lines.append(f'<text x="{bx + 60}" y="{pt + ph + 24}" text-anchor="middle" class="muted">{label}</text>')
        lines.append(f'<text x="{bx + 60}" y="{pt + ph + 42}" text-anchor="middle" class="muted">({sub})</text>')

    lines.append(f'<line x1="{pl}" y1="{pt + ph}" x2="{pl + pw}" y2="{pt + ph}" stroke="#CBD5E1" stroke-width="1.5"/>')
    lines.append("</svg>")
    out = FIG_DIR / "02_fsrs_vs_sm2_reviews.svg"
    out.write_text("\n".join(lines), encoding="utf-8")
    return {
        "fsrs_total": fsrs_total,
        "fsrs_recall_pct": round(fsrs_acc, 2),
        "sm2_total": sm2_total,
        "sm2_recall_pct": round(sm2_acc, 2),
        "path": str(out),
    }


def generate_nlp_cograding_svg(records: list[dict]) -> dict[str, float | str]:
    """Generate grouped AI vs Lecturer SVG chart from real evaluated records."""
    diffs = [abs(r["ai_score"] - r["lecturer_score"]) for r in records]
    signed = [r["ai_score"] - r["lecturer_score"] for r in records]
    mae = sum(diffs) / len(diffs)
    bias = sum(signed) / len(signed)
    agreement_rate = (sum(1 for d in diffs if d <= 15.0) / len(diffs)) * 100.0

    w, h = 880, 440
    pl, pr, pt, pb = 64, 30, 68, 66
    pw, ph = w - pl - pr, h - pt - pb
    lines = _svg_header(
        w,
        h,
        f"Real NLP Grading vs Lecturer (n={len(records)}): MAE={mae:.2f}, Bias={bias:+.2f}, Agreement={agreement_rate:.1f}%",
    )

    for y_val in (0, 25, 50, 75, 100):
        y = pt + ph * (1.0 - y_val / 100.0)
        lines.append(f'<line x1="{pl}" y1="{y:.1f}" x2="{pl + pw}" y2="{y:.1f}" stroke="#E2E8F0" stroke-width="1"/>')
        lines.append(f'<text x="{pl - 10}" y="{y + 4:.1f}" text-anchor="end" class="muted">{y_val}</text>')

    group_w = pw / len(records)
    bar_w = max(10.0, group_w * 0.33)
    for idx, rec in enumerate(records):
        cx = pl + (idx + 0.5) * group_w
        ai_h = ph * (rec["ai_score"] / 100.0)
        lec_h = ph * (rec["lecturer_score"] / 100.0)
        lines.append(
            f'<rect x="{cx - bar_w - 1.5:.1f}" y="{pt + ph - ai_h:.1f}" width="{bar_w:.1f}" height="{ai_h:.1f}" rx="4" fill="#2563EB"/>'
        )
        lines.append(
            f'<rect x="{cx + 1.5:.1f}" y="{pt + ph - lec_h:.1f}" width="{bar_w:.1f}" height="{lec_h:.1f}" rx="4" fill="#10B981"/>'
        )
        lines.append(f'<text x="{cx:.1f}" y="{pt + ph + 20}" text-anchor="middle" class="muted">{rec["sample"]}</text>')

    # Legend
    lines.append(f'<rect x="{pl}" y="{pt - 24}" width="12" height="12" rx="3" fill="#2563EB"/>')
    lines.append(f'<text x="{pl + 18}" y="{pt - 14}" class="muted">Real NLP AI (all-MiniLM-L6-v2 + LanguageTool)</text>')
    lines.append(f'<rect x="{pl + 320}" y="{pt - 24}" width="12" height="12" rx="3" fill="#10B981"/>')
    lines.append(f'<text x="{pl + 338}" y="{pt - 14}" class="muted">Lecturer Score</text>')
    lines.append(f'<line x1="{pl}" y1="{pt + ph}" x2="{pl + pw}" y2="{pt + ph}" stroke="#CBD5E1" stroke-width="1.4"/>')
    lines.append("</svg>")

    out = FIG_DIR / "03_nlp_cograding_agreement.svg"
    out.write_text("\n".join(lines), encoding="utf-8")
    return {
        "n": len(records),
        "mae": round(mae, 2),
        "bias": round(bias, 2),
        "agreement_rate_pct": round(agreement_rate, 1),
        "path": str(out),
    }


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--nlp-json", type=str, default=None, help="Path or '-' for real NLP evaluation JSON records")
    args = parser.parse_args()

    FIG_DIR.mkdir(parents=True, exist_ok=True)
    c1 = generate_fsrs_forgetting_curve_svg()
    sim = simulate_fsrs_vs_sm2()
    print(f"Generated: {c1}")
    print(f"Generated: {sim}")

    if args.nlp_json:
        raw = sys.stdin.read() if args.nlp_json == "-" else Path(args.nlp_json).read_text(encoding="utf-8")
        records = json.loads(raw)
        nlp_summary = generate_nlp_cograding_svg(records)
        print(f"Generated: {nlp_summary}")


if __name__ == "__main__":
    main()
