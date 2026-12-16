"""Generate verifiable vector SVG report figures directly from live FSRS v6 calculations."""

from __future__ import annotations

import random
from datetime import datetime, timezone
from pathlib import Path

from fsrs import Card, Rating, Scheduler

ROOT_DIR = Path(__file__).resolve().parents[1]
FIG_DIR = ROOT_DIR / "docs" / "figures"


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


def simulate_fsrs_vs_sm2() -> dict[str, float]:
    """Compare FSRS v6 vs SM-2 under the identical true memory decay physics R(t) = 0.9^(t / S_true)."""
    rng = random.Random(42)
    start = datetime(2026, 1, 1, tzinfo=timezone.utc)
    sched = Scheduler(desired_retention=0.9, enable_fuzzing=False)
    fsrs_total = 0
    fsrs_recall_hits = 0
    sm2_total = 0
    sm2_recall_hits = 0

    for _ in range(100):
        init_s = rng.uniform(1.5, 4.5)
        gain = rng.uniform(1.8, 2.6)

        # FSRS v6 using same true memory stability dynamics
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
                rating = Rating.Good
            else:
                s_true = max(1.0, s_true * 0.45)
                rating = Rating.Again
            last_t = day_now
            c, _ = sched.review_card(c, rating, t)
            t = c.due
            fsrs_total += 1

        # Classic SM-2 using exact same true memory stability dynamics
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
                s_true = max(1.0, s_true * 0.45)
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
        f"90-Day Simulation (100 Cards): FSRS ({fsrs_acc:.1f}% Recall) vs SM-2 ({sm2_acc:.1f}% Recall)",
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


def main() -> None:
    FIG_DIR.mkdir(parents=True, exist_ok=True)
    c1 = generate_fsrs_forgetting_curve_svg()
    sim = simulate_fsrs_vs_sm2()
    print(f"Generated: {c1}")
    print(f"Generated: {sim}")


if __name__ == "__main__":
    main()
