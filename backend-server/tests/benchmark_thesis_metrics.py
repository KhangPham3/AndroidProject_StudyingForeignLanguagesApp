"""Benchmark script measuring live system KPIs against AGENTS.md targets."""

from __future__ import annotations

import os
import pickle
import statistics
import sys
import time
from pathlib import Path

import httpx

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from app.ai.factory import ai_registry


def percentile(sorted_vals: list[float], pct: float) -> float:
    if not sorted_vals:
        return 0.0
    idx = min(len(sorted_vals) - 1, max(0, int(round((pct / 100.0) * (len(sorted_vals) - 1)))))
    return sorted_vals[idx]


def main() -> None:
    base_url = os.getenv("BENCHMARK_API_URL", "http://127.0.0.1:8000")
    demo_pw = os.getenv("SEED_DEV_PASSWORD", "Demo@123456")

    with httpx.Client(base_url=base_url, timeout=15.0) as client:
        login = client.post(
            "/api/v1/auth/login",
            json={"email": "lecturer@dnc.edu.vn", "password": demo_pw},
        )
        login.raise_for_status()
        lec_headers = {"Authorization": f"Bearer {login.json()['access_token']}"}

        learner_login = client.post(
            "/api/v1/auth/login",
            json={"email": "learner1@dnc.edu.vn", "password": demo_pw},
        )
        learner_login.raise_for_status()
        lrn_headers = {"Authorization": f"Bearer {learner_login.json()['access_token']}"}

        # 1. REST API latency (10 iterations across health, daily-plan, assignments)
        rest_ms: list[float] = []
        for _ in range(10):
            for method, path, hdrs in [
                ("GET", "/health", None),
                ("GET", "/api/v1/study/daily-plan", lrn_headers),
                ("GET", "/api/v1/assignments", lrn_headers),
            ]:
                t0 = time.perf_counter()
                r = client.request(method, path, headers=hdrs)
                r.raise_for_status()
                rest_ms.append((time.perf_counter() - t0) * 1000.0)
        rest_ms.sort()
        rest_median = statistics.median(rest_ms)
        rest_p95 = percentile(rest_ms, 95)

        # 2. Agreement analytics from live DB
        analytics = client.get("/api/v1/admin/analytics/agreement", headers=lec_headers)
        analytics.raise_for_status()
        ag = analytics.json()

    # 3. Warm Real Speech AI latency (2s of 16kHz Mono PCM)
    ai_registry.init_engines(load_speech=True, load_nlp=False)
    assessor = ai_registry.speech_assessor
    assert assessor is not None
    # Warm-up pass
    assessor.assess_utterance(b"\x00" * 32000, "hello", "/həˈloʊ/")
    speech_runs: list[float] = []
    for _ in range(3):
        t0 = time.perf_counter()
        assessor.assess_utterance(
            b"\x00" * 64000,
            "I think this weather is wonderful.",
            "/aɪ θɪŋk ðɪs ˈwɛðər ɪz ˈwʌndərfəl/",
        )
        speech_runs.append(time.perf_counter() - t0)
    speech_avg_s = statistics.mean(speech_runs)

    # 4. Inspect LightGBM weights file
    lgbm_path = Path("models_weights/gop_lightgbm_model.pkl")
    lgbm_info = "Missing"
    if lgbm_path.exists():
        with lgbm_path.open("rb") as fp:
            model = pickle.load(fp)
        booster = getattr(model, "booster_", model)
        trees = booster.num_trees() if hasattr(booster, "num_trees") else "?"
        feats = booster.num_feature() if hasattr(booster, "num_feature") else getattr(model, "n_features_in_", "?")
        lgbm_info = f"{type(model).__name__} (trees={trees}, features={feats})"

    print("\n=== ENGLISH FOR EVERYONE — KPI BENCHMARK SUMMARY ===")
    print("| Metric | Target (`AGENTS.md`) | Measured Value |")
    print("| :--- | :--- | :--- |")
    print(f"| REST API Latency (Median / P95) | < 300 ms | {rest_median:.1f} ms / {rest_p95:.1f} ms |")
    print(f"| Speech WebSocket Assessment (Warm CPU) | < 1.0 s | {speech_avg_s:.3f} s |")
    print(f"| AI-Lecturer Co-Grading Agreement | >= 85.0% | {ag['agreement_rate_percent']:.1f}% (n={ag['total_approved']}, MAE={ag['mean_absolute_error']:.2f}) |")
    print(f"| GOP LightGBM Regressor | PCC >= 0.70 (full SpeechOcean762) | {lgbm_info} |")


if __name__ == "__main__":
    main()
