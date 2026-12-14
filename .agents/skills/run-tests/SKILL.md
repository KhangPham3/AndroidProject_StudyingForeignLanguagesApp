---
name: run-tests
description: >-
  Run the backend pytest test suite (with USE_MOCK_AI=true) to verify FastAPI endpoints,
  FSRS v6 scheduling, WebSocket speech streaming, idempotent batch sync, and co-grading.
---

# Run Backend Tests

1. Navigate to `backend-server/`.
2. Activate the virtual environment (or use `.venv/Scripts/python.exe` on Windows).
3. Run pytest:
   ```bash
   USE_MOCK_AI=true pytest -v
   ```
4. Confirm all tests pass with zero failures before finishing backend changes.
