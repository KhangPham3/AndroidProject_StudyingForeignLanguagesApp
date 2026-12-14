# Streamlit Admin & Co-Grading Portal Rules

1. **Framework:** Use Python Streamlit exclusively in `admin-portal/` (no separate React/Vue/Angular frontend).
2. **API-Only Access:** Communicate with the backend exclusively through FastAPI REST endpoints (`/api/v1/...`) using JWT authentication (`LECTURER` or `ADMIN`). Never connect directly to PostgreSQL from Streamlit.
3. **Co-Grading Workflow:** Support `AI_PROCESSED` queue inspection, lecturer score & feedback submission (`PUT /api/v1/admin/submissions/{id}/approve`), agreement analytics (`GET /api/v1/admin/analytics/agreement`), assignment CRUD, and user management (`ADMIN` only).
