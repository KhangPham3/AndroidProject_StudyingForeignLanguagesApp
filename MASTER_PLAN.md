# Master Implementation Plan — Hệ thống Học Ngoại ngữ Cá nhân hóa Tích hợp Trí tuệ Nhân tạo

> **Thời hạn hoàn thành E2E:** Trước ngày **30/12/2026** (Lộ trình 15 ngày: 15/12 – 29/12/2026)  
> **Đối tượng thực thi:** Tối ưu hóa cho **Hydrogen** thực thi tuần tự từng **Task nguyên tử** (giới hạn 2–5 file/task, không tràn ngữ cảnh, có hợp đồng dữ liệu khớp 100% giữa 3 phân hệ và lệnh kiểm chứng rõ ràng).  
> **Đề xuất sau khi duyệt:** Xuất bản/lưu bản kế hoạch đã phê duyệt thành file `MASTER_PLAN.md` tại thư mục gốc workspace (`d:\IT\PJ\ĐỒ ÁN CS2\DuAn\MASTER_PLAN.md`).

---

## 1. Goal Description & Kết quả Kiểm toán Hiện trạng Mã nguồn (Baseline Audit)

Mục tiêu của kế hoạch là hoàn thiện đồng bộ **3 phân hệ** (100% mã nguồn mở, chi phí **0 VNĐ**):
1. **Backend & AI (`backend-server/`):** FastAPI + PostgreSQL 16 (port host `5433:5432`) + Redis 7 + Celery Worker + 3 AI Engines (`FSRS v6`, `SpeechGOPService`, `NLPGradingService`).
2. **Android Native (`android-client/`):** Kotlin + Jetpack Compose (Material 3) + MVVM/Clean Architecture + Room SQLite Offline-First (`is_synced`) + WorkManager + `AudioRecord` (PCM 16kHz Mono 30ms) + OkHttp WebSocket + FCM.
3. **Admin Portal (`admin-portal/`):** Python Streamlit 2 cột Co-Grading, quản lý học liệu/bài tập, thống kê MAE & Inter-rater Agreement (mục tiêu $\ge 85\%$), quản lý người dùng (`ADMIN`).

```mermaid
flowchart LR
    subgraph Android["Android Native (Kotlin + Compose)"]
        UI["UI Screens + ViewModels"]
        Room["Room SQLite (is_synced)"]
        WM["WorkManager SyncWorker"]
        AR["AudioRecord PCM 16kHz 30ms"]
    end

    subgraph Backend["FastAPI + Celery + AI (Docker)"]
        API["FastAPI REST /api/v1"]
        WS["FastAPI WS /ws/v1/speech/assess/{item_id}"]
        Celery["Celery Worker (NLPGradingService)"]
        Speech["SpeechGOPService (VAD+Whisper+W2V2+LGBM)"]
        FSRS["FSRSService (v6, 21 weights)"]
    end

    subgraph Data["Infra (Docker)"]
        PG[("PostgreSQL 16 (5433:5432)")]
        RD[("Redis 7 (6379)")]
    end

    subgraph Admin["Streamlit Admin Portal (8501)"]
        ST["Co-Grading 2 Cột + Analytics + CRUD"]
    end

    UI --> Room
    Room --> WM -->|POST /sync/batch| API
    UI -->|REST + JWT| API
    AR -->|Binary 960B frames| WS --> Speech --> PG
    API --> FSRS --> PG
    API -->|202 Accepted| RD --> Celery --> PG
    ST -->|REST + JWT| API
    API -.->|FCM Push / Log Fallback| Android
```

### Phát hiện quan trọng từ kiểm toán thực tế Workspace
> [!IMPORTANT]
> Dù `PROJECT_STATUS_AND_PLAN.md` ghi nhận hiện trạng code là `0%`, kiểm tra trực tiếp workspace cho thấy **đã có bộ khung mã nguồn sơ khai (scaffold)** tại `database/`, `backend-server/`, `android-client/`, và `admin-portal/`. Tuy nhiên, qua kiểm toán chi tiết đã phát hiện **9 lỗ hổng & điểm lệch kỹ thuật nghiêm trọng** cần xử lý dứt điểm trong 5 Chặng:
> 1. **Đụng cổng PostgreSQL & thiếu dữ liệu mẫu:** `docker-compose.yml` đang để mặc định `${POSTGRES_PORT:-5432}:5432` (dễ đụng PostgreSQL local), thiếu `.antigravityignore`, thiếu `database/seed_data.sql` (20 từ vựng IPA + 8 bài tập 4 kỹ năng + 4 tài khoản chuẩn) và thiếu Docker Volume cache model AI.
> 2. **Lỗi kẹt hàng đợi khi đồng bộ Offline:** `backend-server/app/services/sync_service.py` lưu bài nộp nháp (`submissions`) từ `/sync/batch` nhưng **quên không gọi `grade_submission_task.delay(...)`**, khiến bài nộp offline bị kẹt vĩnh viễn ở `SUBMITTED`.
> 3. **Thiếu CRUD Học liệu (`learning_items`):** `admin.py` và `admin-portal/pages/1_Assignments.py` mới chỉ có CRUD `assignments`, chưa có CRUD cho `learning_items` (từ vựng/câu luyện nói IPA).
> 4. **Block Event Loop trên WebSocket:** `speech_ws.py` gọi trực tiếp `assessor.assess_utterance(...)` đồng bộ trong coroutine async thay vì `asyncio.to_thread(...)`.
> 5. **Thiếu cấu hình Server IP động trên Android:** `AilangApplication.kt` khóa cứng `BuildConfig.API_BASE_URL` (`10.0.2.2:8000`) khi khởi tạo; `LoginScreen.kt` chưa có ô nhập Server IP ẩn và gọi `onAuthenticated()` trực tiếp trong thân `@Composable` (lỗi side-effect, cần `LaunchedEffect`).
> 6. **Lệch trường nhỏ ở Room Entity:** `SubmissionEntity` thiếu cột `reviewedBy` và `ReviewLogEntity` chưa có cột `stateId` nullable để khớp tuyệt đối bảng PostgreSQL.
> 7. **AI Speech thật chưa hoàn thiện:** `RealSpeechAssessor` chưa tích hợp `Silero VAD` (ONNX), `process_chunk` luôn trả `None` (không có partial transcript thật), cắt frame Wav2Vec2 chia đều ngây thơ thay vì CTC Forced Alignment + GOP, và chưa có file trọng số `gop_lightgbm_model.pkl` huấn luyện trên 5.000 mẫu SpeechOcean762.
> 8. **AI Writing thật đang dùng Regression Head ngẫu nhiên:** `RealNLPGrader` nạp `microsoft/deberta-v3-small` với `num_labels=1` chưa fine-tune (trọng số head khởi tạo ngẫu nhiên).
> 9. **Admin Portal Co-Grading:** `2_Co_Grading.py` mới in raw `st.json(ai_feedback)`, chưa tách rõ giao diện đối chiếu 2 cột (Highlight lỗi ngữ pháp / bảng âm vị IPA vs Form chấm điểm & tính độ lệch trực tiếp).

Vì vậy, mỗi Task dưới đây đều gắn nhãn rõ `[NEW]` hoặc `[MODIFY]` (nâng cấp/vá lỗi/chuẩn hóa trên file đã có) để Hydrogen thực thi chính xác mà không tạo file trùng lặp.

---

## 2. User Review Required & Open Questions

> [!WARNING]
> **Xác nhận 3 quyết định kỹ thuật trước khi giao cho Hydrogen thực thi:**
> 1. **Đường dẫn lưu trọng số `gop_lightgbm_model.pkl`:** `AGENTS.md`, `.gitignore`, `.env.example` và `docker-compose.yml` đều đang dùng `backend-server/models_weights/gop_lightgbm_model.pkl`, trong khi `PROJECT_STATUS_AND_PLAN.md` ghi `backend-server/models/`. Bản kế hoạch này thống nhất giữ **`backend-server/models_weights/gop_lightgbm_model.pkl`** theo Single Source of Truth (`AGENTS.md`). Bạn có đồng ý?
> 2. **Phương án chốt chấm Writing ở Chặng 4 (`T4.2`):** Khi bỏ head ngẫu nhiên của `microsoft/deberta-v3-small`, bạn ưu tiên:
>    - **Phương án A (Khuyến nghị):** Dùng công thức kết hợp có hiệu chuẩn minh bạch từ `all-MiniLM-L6-v2` (Semantic Relevance) + `language_tool_python` (Grammar/Spelling error rate có `offset`/`length`) + Lexical Diversity & Length Rubric + optional fine-tuned AES checkpoint mã nguồn mở từ HuggingFace nếu tải ổn định trên CPU/RAM local.
>    - **Phương án B:** Fine-tune riêng 1 checkpoint DeBERTa-v3-small trên bộ ASAP/IELTS trên Kaggle rồi tải `.safetensors` về `models_weights/`.
> 3. **Lưu file `MASTER_PLAN.md`:** Sau khi bạn phê duyệt Artifact này, tôi có được phép ghi nguyên bản kế hoạch này ra file `MASTER_PLAN.md` ở thư mục gốc dự án để Hydrogen đọc làm nguồn giao việc trực tiếp không?

---

## 3. Khóa Ma trận Đồng bộ Dữ liệu (Single Source of Truth — 3 Phân hệ)

Mọi Task trong 5 Chặng bắt buộc tuân thủ 100% bảng ánh xạ tên cột dưới đây (đặc biệt là 2 bảng hay lệch nhất: **`submissions`** và **`review_logs`**):

| Bảng PostgreSQL (`init_database.sql`) | Tên cột SQL / JSON API (snake_case) | Kiểu SQL / Pydantic | Kotlin Room Entity / DTO (`@SerializedName`) |
| :--- | :--- | :--- | :--- |
| **`users`** | `user_id`, `email`, `password_hash`, `full_name`, `role` (`LEARNER`\|`LECTURER`\|`ADMIN`), `current_level`, `fcm_token`, `is_active`, `created_at` | UUID, VARCHAR, ENUM, TIMESTAMPTZ | `UserDto`: `userId`, `email`, `fullName`, `role`, `currentLevel`, `fcmToken`, `isActive` |
| **`learning_items`** | `item_id`, `content_text`, `ipa_transcription`, `sample_audio_url`, `difficulty_level`, `topic_tag`, `created_at` | UUID, TEXT, VARCHAR, TIMESTAMPTZ | `LearningItemEntity` / `LearningItemDto` (khớp 100%) |
| **`user_memory_states`** | `state_id`, `user_id`, `item_id`, `difficulty`, `stability`, `retrievability`, `due_date`, `fsrs_weights` (JSONB 21 số), `updated_at` — `UNIQUE(user_id, item_id)` | UUID, FLOAT, JSONB, TIMESTAMPTZ | `UserMemoryStateEntity` (`fsrsWeightsJson`), `MemoryStateDto` (`fsrs_weights: List<Double>`) |
| **`review_logs`** | `log_id`, **`state_id`** (FK $\rightarrow$ `user_memory_states`), `user_id`, `rating` (`1..4`), `elapsed_days`, `reviewed_at` | UUID, INT, FLOAT, TIMESTAMPTZ | `ReviewLogEntity`: `logId`, `stateId: String?`, `userId`, `itemId`, `rating`, `elapsedDays`, `reviewedAt`, **`isSynced: Boolean`** |
| **`assignments`** | `assignment_id`, `created_by`, `skill_type` (`SPEAKING`\|`LISTENING`\|`READING`\|`WRITING`), `title`, `content_prompt`, `media_url`, `reference_answers` (JSONB), `created_at` | UUID, ENUM, TEXT, JSONB | `AssignmentEntity` / `AssignmentDto` |
| **`submissions`** | `submission_id`, `user_id`, `assignment_id`, `student_answer`, `ai_score`, `ai_feedback` (JSONB), **`lecturer_score`**, **`lecturer_feedback`**, **`reviewed_by`**, `final_score`, `status` (`SUBMITTED`\|`AI_PROCESSED`\|`ADMIN_APPROVED`), **`inter_rater_agreement`** ($= \|Score_{AI} - Score_{Lecturer}\|$), `submitted_at`, `approved_at` | UUID, TEXT, FLOAT, JSONB, ENUM, TIMESTAMPTZ | `SubmissionEntity` (+ `reviewedBy: String?`, **`isSynced: Boolean`**) / `SubmissionDto` |
| **`speech_assessments`** | `assessment_id`, `submission_id` (UNIQUE NULL), `user_id`, `item_id`, `accuracy_score`, `fluency_score`, `completeness_score`, `prosody_score`, `overall_score`, `created_at` | UUID, FLOAT, TIMESTAMPTZ | WS JSON `scores`: `accuracy`, `fluency`, `completeness`, `prosody`, `overall` |
| **`phoneme_diagnostics`** | `diagnostic_id`, `assessment_id` (ON DELETE CASCADE), `word_text`, `expected_phoneme`, `actual_phoneme`, `gop_score`, `start_ts`, `end_ts`, `is_error` | UUID, VARCHAR, FLOAT, BOOLEAN | WS JSON `phonemes[]`: `word`, `expected`, `actual`, `gop`, `start_ts`, `end_ts`, `color` (`GREEN`\|`YELLOW`\|`RED`), `is_error` |

---

## 4. Lộ trình Thực thi Chi tiết 5 Chặng (21 Atomic Tasks)

---

### CHẶNG 1: Hạ tầng Docker, CSDL 8 bảng & Khóa Hợp đồng (15/12 – 16/12/2026)

#### Task `T1.1` — Thiết lập kỷ luật Workspace & Hạ tầng Docker Compose (PostgreSQL `5433:5432` + Redis 7)
1. **Mục tiêu & Phạm vi file chính xác (4 files):**
   - `[NEW] .antigravityignore`: Chặn Agent đọc file nặng/nhị phân (`*.pkl`, `*.bin`, `*.pt`, `*.onnx`, `*.wav`, `*.apk`, `android-client/.gradle/`, `android-client/app/build/`, `docs/uml/png/`, `speechocean762/`, `.venv/`, `__pycache__/`).
   - `[MODIFY] .gitignore`: Bổ sung loại trừ `*.db`, `*.sqlite`, `android-client/app/google-services.json`, `backend-server/models_weights/*` (trừ `.gitkeep`).
   - `[MODIFY] docker-compose.yml`:
     - Đổi ánh xạ cổng PostgreSQL mặc định sang **`"${POSTGRES_PORT:-5433}:5432"`** để tránh đụng PostgreSQL local cổng 5432.
     - Mount thêm `./database/seed_data.sql:/docker-entrypoint-initdb.d/02_seed_data.sql:ro`.
     - Khai báo sẵn named volumes cache AI (`hf_cache`, `torch_cache`) chuẩn bị cho Chặng 4–5.
     - Đảm bảo `healthcheck` cho `postgres` (`pg_isready`) và `redis` (`redis-cli ping`).
   - `[MODIFY] .env.example`: Cập nhật `POSTGRES_PORT=5433` và các biến cấu hình mẫu (`USE_MOCK_AI=true`, `AI_DEVICE=cpu`, `WHISPER_COMPUTE_TYPE=int8`, `GOP_LIGHTGBM_PATH=models_weights/gop_lightgbm_model.pkl`).
2. **Hợp đồng dữ liệu / Interface:**
   - Nội bộ mạng Docker dùng `postgres:5432` và `redis:6379`.
   - Truy cập từ host Windows (chạy `uvicorn`/`pytest`/`psql` local) dùng `localhost:5433` (PostgreSQL) và `localhost:6379` (Redis).
3. **Ràng buộc kỹ thuật bắt buộc:**
   - Tuyệt đối không hardcode mật khẩu production hoặc `JWT_SECRET_KEY` thật vào `docker-compose.yml` hay `.env.example`.
   - Không chạy lệnh phá hủy volume trừ khi có yêu cầu reset rõ ràng.
4. **Lệnh kiểm chứng (Verification / DoD):**
   ```powershell
   docker compose up -d postgres redis
   docker compose ps
   docker exec ailang-postgres pg_isready -U ailang_user -d ailang_db
   docker exec ailang-redis redis-cli ping
   ```
   *Kỳ vọng:* `ailang-postgres` (port `0.0.0.0:5433->5432/tcp`) và `ailang-redis` (`6379->6379`) đều ở trạng thái `healthy`; Redis trả về `PONG`.

---

#### Task `T1.2` — Kiểm chuẩn DDL 8 bảng 3NF+JSONB & Khởi tạo Dữ liệu Mẫu (`seed_data.sql`)
1. **Mục tiêu & Phạm vi file chính xác (3 files):**
   - `[MODIFY] database/init_database.sql`: Rà soát và đảm bảo khớp 100% 3 ENUM (`user_role`, `skill_type`, `submission_status`), 8 bảng cốt lõi (`users`, `learning_items`, `user_memory_states`, `review_logs`, `assignments`, `submissions`, `speech_assessments`, `phoneme_diagnostics`), ràng buộc `UNIQUE(user_id, item_id)`, `CHECK (rating BETWEEN 1 AND 4)`, `ON DELETE CASCADE` và index truy vấn nhanh.
   - `[NEW] database/seed_data.sql`: Viết script SQL idempotent (`ON CONFLICT DO NOTHING`) nạp dữ liệu chuẩn demo:
     - **4 tài khoản:** 1 `ADMIN` (`admin@dnc.edu.vn`), 1 `LECTURER` (`lecturer@dnc.edu.vn`), 2 `LEARNER` (`learner1@dnc.edu.vn`, `learner2@dnc.edu.vn`) với password hash Bcrypt hợp lệ (mật khẩu dev ghi chú trong `README.md` / `.env.example`, ví dụ `Demo@123456`).
     - **20 `learning_items`:** Từ/câu tiếng Anh chuẩn giọng Mỹ (*General American*) kèm `ipa_transcription` chính xác (bao phủ các âm khó với người Việt như `/θ/`, `/ð/`, `/ʃ/`, `/ʒ/`, `/tʃ/`, `/dʒ/`, `/r/`, `/l/`, nguyên âm căng/lỏng), phân mức `A1`–`B2`.
     - **8 `assignments` (mỗi kỹ năng 2 bài):** 2 `SPEAKING`, 2 `LISTENING` (có `accepted_answers`), 2 `READING` (có `accepted_answers`), 2 `WRITING` (có `topic`, `sample_essay`, `rubric`).
   - `[MODIFY] backend-server/app/seed.py`: Đồng bộ hàm `seed_dev_data()` để chạy đồng nhất khi không dùng Docker init entrypoint.
2. **Hợp đồng dữ liệu / Interface:**
   - Tên cột bảng `submissions` bắt buộc dùng đúng: `lecturer_score`, `lecturer_feedback`, `reviewed_by`, `final_score`, `inter_rater_agreement`, `status`.
   - Tên cột bảng `review_logs` bắt buộc có: `log_id`, `state_id`, `user_id`, `rating`, `elapsed_days`, `reviewed_at`.
   - UUID cố định (deterministic UUIDv4/hex) cho các bản ghi seed để dễ test lặp lại trên Swagger/Android.
3. **Ràng buộc kỹ thuật bắt buộc:**
   - Script `seed_data.sql` phải chạy lại nhiều lần không lỗi (`ON CONFLICT DO NOTHING`).
   - Password hash sinh bằng `bcrypt` tương thích với `backend-server/app/core/security.py`.
4. **Lệnh kiểm chứng (Verification / DoD):**
   ```powershell
   Get-Content database/init_database.sql | docker exec -i ailang-postgres psql -U ailang_user -d ailang_db
   Get-Content database/seed_data.sql | docker exec -i ailang-postgres psql -U ailang_user -d ailang_db
   docker exec ailang-postgres psql -U ailang_user -d ailang_db -c "\dt"
   docker exec ailang-postgres psql -U ailang_user -d ailang_db -c "SELECT 'users' AS tbl, count(*) FROM users UNION ALL SELECT 'learning_items', count(*) FROM learning_items UNION ALL SELECT 'assignments', count(*) FROM assignments;"
   ```
   *Kỳ vọng:* Đủ 8 bảng, `users >= 4`, `learning_items >= 20`, `assignments >= 8`.

---

#### Task `T1.3` — Khóa Hợp đồng API/WebSocket & Cấu hình Kết nối Local
1. **Mục tiêu & Phạm vi file chính xác (2 files):**
   - `[MODIFY] backend-server/app/core/config.py`: Đổi default `DATABASE_URL` & `DATABASE_SYNC_URL` local sang `localhost:5433` (trùng cổng host Docker) để chạy `uvicorn` local không gặp lỗi sai cổng.
   - `[NEW] docs/API_CONTRACT.md`: Khóa cứng toàn bộ danh sách REST endpoints (`/api/v1/...`), WebSocket frame format (`WS /ws/v1/speech/assess/{item_id}?token=<JWT>`), JSON mẫu request/response, mã trạng thái HTTP (`200`, `201`, `202`, `401`, `403`, `409`), và quy ước màu âm vị (`GREEN` $\ge -0.8$, `YELLOW` $\in [-1.8, -0.8)$, `RED` $< -1.8$).
2. **Hợp đồng dữ liệu / Interface:**
   - Khóa toàn bộ hợp đồng endpoints: Auth (`/auth/register`, `/auth/login`, `/users/fcm-token`), Study (`/study/daily-plan`, `/study/review`, `/sync/batch`), Assignments/Submissions (`/assignments`, `/submissions` -> `202`, `/submissions/me`), Admin (`/admin/learning-items`, `/admin/assignments`, `/admin/submissions`, `/admin/submissions/{id}/approve`, `/admin/analytics/agreement`, `/admin/users`), và WebSocket (`/ws/v1/speech/assess/{item_id}`).
3. **Ràng buộc kỹ thuật bắt buộc:**
   - Không có bất kỳ điểm sai lệch tên khóa JSON nào giữa `docs/API_CONTRACT.md`, Pydantic schemas và Kotlin DTOs.
4. **Lệnh kiểm chứng (Verification / DoD):**
   ```powershell
   python -c "import sys; sys.path.insert(0, 'backend-server'); from app.core.config import get_settings; s = get_settings(); print(s.DATABASE_URL, s.USE_MOCK_AI)"
   ```
   *Kỳ vọng:* In đúng chuỗi kết nối DB không lỗi import và `docs/API_CONTRACT.md` đầy đủ mọi endpoint.

> [!IMPORTANT]
> **🛑 CHECKPOINT PHASE 1:** Dừng lại sau `T1.3`. Báo cáo kết quả `docker compose ps`, kết quả đếm bản ghi 8 bảng PostgreSQL và chờ người dùng xác nhận trước khi sang Chặng 2.

---

### CHẶNG 2: Backend FastAPI Core + 3 Mock AI Services (17/12 – 19/12/2026)

#### Task `T2.1` — Kiểm chuẩn SQLAlchemy ORM Models, Auth JWT & Phân quyền RBAC
1. **Mục tiêu & Phạm vi file chính xác (4 files):**
   - `[MODIFY] backend-server/app/models/models.py`: Rà soát đối chiếu từng cột, kiểu dữ liệu, FK, `ondelete`, `UniqueConstraint` khớp 100% `database/init_database.sql`.
   - `[MODIFY] backend-server/app/schemas/auth.py`: Kiểm tra validation email, password (`min_length=6`), `TokenResponse`, `UserOut`, `UserAdminUpdateRequest`, `FcmTokenUpdateRequest`.
   - `[MODIFY] backend-server/app/core/deps.py`: Đảm bảo phân cấp quyền kế thừa UML (`ADMIN` có đầy đủ quyền `LECTURER`; `LEARNER` bị trả `403` trên mọi route `/admin/*`; `LECTURER` bị trả `403` trên `/admin/users`).
   - `[MODIFY] backend-server/app/api/v1/auth.py`: Bổ sung endpoint `GET /api/v1/auth/me` (giúp Android & Streamlit kiểm tra phiên đăng nhập hợp lệ nhanh) bên cạnh `/auth/register`, `/auth/login`, `/users/fcm-token`.
2. **Hợp đồng dữ liệu / Interface:**
   - `POST /api/v1/auth/login` trả `{ "access_token": "...", "token_type": "bearer", "user": { "user_id", "email", "full_name", "role", "current_level", "fcm_token", "is_active" } }`.
3. **Ràng buộc kỹ thuật bắt buộc:**
   - Bắt buộc dùng `bcrypt` hash mật khẩu; JWT ký bằng `JWT_SECRET_KEY` từ `.env`, không hardcode secret.
   - Tài khoản có `is_active = false` không được đăng nhập (`403 Forbidden`).
4. **Lệnh kiểm chứng (Verification / DoD):**
   ```powershell
   cd backend-server; $env:USE_MOCK_AI="true"; pytest tests/test_api_e2e.py -k "test_auth" -v
   ```

---

#### Task `T2.2` — Hoàn thiện CRUD Học liệu (`learning_items`) & Bài tập 4 Kỹ năng (`assignments`)
1. **Mục tiêu & Phạm vi file chính xác (4 files):**
   - `[MODIFY] backend-server/app/schemas/study.py`: Bổ sung `LearningItemCreate`, `LearningItemUpdate` khớp bảng `learning_items`.
   - `[MODIFY] backend-server/app/schemas/assignment.py`: Đảm bảo `AssignmentCreate`, `AssignmentUpdate`, `AssignmentOut` validate `skill_type` đúng Enum 4 kỹ năng.
   - `[MODIFY] backend-server/app/api/v1/assignments.py`: Bổ sung `GET /api/v1/learning-items` (lọc theo `difficulty_level`, `topic_tag`) song song `GET /api/v1/assignments?skill_type=...`.
   - `[MODIFY] backend-server/app/api/v1/admin.py`: Bổ sung đủ bộ `POST/PUT/DELETE /api/v1/admin/learning-items` (quyền `LECTURER`/`ADMIN`) bên cạnh CRUD `/admin/assignments` và quản lý `/admin/users` (`ADMIN`).
2. **Hợp đồng dữ liệu / Interface:**
   - `POST /api/v1/admin/learning-items` nhận `{ content_text, ipa_transcription, sample_audio_url?, difficulty_level, topic_tag }` trả `201 Created`.
   - `PUT/DELETE /api/v1/admin/learning-items/{item_id}` trả `200`/`204`.
3. **Ràng buộc kỹ thuật bắt buộc:**
   - `LEARNER` gọi `/admin/learning-items` hoặc `/admin/assignments` phải trả `403`.
   - Phản hồi REST API thông thường `< 300ms`.
4. **Lệnh kiểm chứng (Verification / DoD):**
   ```powershell
   cd backend-server; $env:USE_MOCK_AI="true"; pytest tests/test_api_e2e.py -v
   ```

---

#### Task `T2.3` — Hoàn thiện FSRS Study Endpoints & Vá lỗi Idempotent `/sync/batch`
1. **Mục tiêu & Phạm vi file chính xác (3 files):**
   - `[MODIFY] backend-server/app/services/fsrs_service.py`: Đảm bảo `get_daily_plan` trả danh sách thẻ `due_date <= NOW()` + thẻ chưa học; `record_review` cập nhật `user_memory_states` (DSR + 21 trọng số) và ghi `review_logs` kèm `state_id` chính xác.
   - `[MODIFY] backend-server/app/services/sync_service.py`: **Vá lỗ hổng quan trọng** — sau khi commit các offline draft `new_submission_ids` trong `process_batch_sync`, bắt buộc gọi **`grade_submission_task.delay(str(sid))`** (bọc `try/except` log cảnh báo nếu broker tạm gián đoạn để không làm hỏng batch response) giúp bài nộp offline tự động được AI chấm ngay sau khi đồng bộ!
   - `[MODIFY] backend-server/app/api/v1/study.py`: Rà soát `/study/daily-plan`, `/study/review`, `/sync/batch`.
2. **Hợp đồng dữ liệu / Interface:**
   - `POST /api/v1/sync/batch` nhận `{ review_logs: [{ log_id, item_id, rating, elapsed_days, reviewed_at }], submissions: [{ submission_id, assignment_id, student_answer, submitted_at }] }` và trả `{ synced_log_ids, synced_submission_ids, updated_states }`.
   - Xử lý **idempotent 100%** theo `log_id` và `submission_id` (gửi lặp 2 lần không tạo bản ghi trùng, không làm sai lệch stability).
3. **Ràng buộc kỹ thuật bắt buộc:**
   - Sắp xếp `review_logs` theo `reviewed_at` tăng dần trước khi replay vào FSRS engine.
   - Mọi bản ghi `review_logs` chèn vào PostgreSQL đều gắn đúng FK `state_id`.
4. **Lệnh kiểm chứng (Verification / DoD):**
   ```powershell
   cd backend-server; $env:USE_MOCK_AI="true"; pytest tests/test_api_e2e.py -k "test_fsrs_daily_plan_review_and_idempotent_sync" -v
   ```

---

#### Task `T2.4` — Hoàn thiện Luồng Submissions `202 Accepted`, Celery Worker, Co-Grading & FCM Fallback
1. **Mục tiêu & Phạm vi file chính xác (5 files):**
   - `[MODIFY] backend-server/app/api/v1/submissions.py`: Xác minh `POST /api/v1/submissions` lưu `SUBMITTED`, đẩy Celery `grade_submission_task.delay(...)` và trả ngay HTTP **`202 Accepted`**; `GET /api/v1/submissions/me` trả đủ `ai_score`, `ai_feedback`, `lecturer_score`, `lecturer_feedback`, `final_score`, `inter_rater_agreement`, `status`.
   - `[MODIFY] backend-server/app/workers/celery_app.py`: Đảm bảo cấu hình serializer JSON, timezone UTC, đọc `CELERY_BROKER_URL`/`CELERY_RESULT_BACKEND`, hỗ trợ `CELERY_TASK_ALWAYS_EAGER` cho pytest.
   - `[MODIFY] backend-server/app/workers/tasks.py`: Đảm bảo Celery worker nạp AI engine 1 lần (Singleton) trên mỗi worker process (hook `worker_process_init` hoặc lazy singleton trong `ai_registry`), cập nhật `ai_score`, `ai_feedback`, `status = AI_PROCESSED`.
   - `[MODIFY] backend-server/app/services/co_grading_service.py`: Xác minh công thức `inter_rater_agreement = round(abs(ai_score - lecturer_score), 2)`, `final_score = lecturer_score`, `reviewed_by = reviewer.user_id`, `status = ADMIN_APPROVED`, `approved_at = NOW()`, và thống kê `MAE`, `mean_signed_bias`, `agreement_rate_percent` (ngưỡng $\le 15$ điểm).
   - `[MODIFY] backend-server/app/services/fcm_service.py`: Đảm bảo **fallback log sạch** khi `FCM_CREDENTIALS_PATH` trống hoặc chưa có file key (không bao giờ làm crash API `/approve`).
2. **Hợp đồng dữ liệu / Interface:**
   - `PUT /api/v1/admin/submissions/{submission_id}/approve` nhận `{ lecturer_score: float (0..100), lecturer_feedback: str }` trả `SubmissionOut` đầy đủ.
   - `GET /api/v1/admin/analytics/agreement` trả `{ total_approved, mean_absolute_error, mean_signed_bias, agreement_rate_percent, threshold_points }`.
3. **Ràng buộc kỹ thuật bắt buộc:**
   - `POST /api/v1/submissions` không bao giờ tự chạy AI grading đồng bộ trên HTTP thread (trừ khi `CELERY_TASK_ALWAYS_EAGER=true` trong unit test).
   - Không nạp lại model AI trong mỗi lần gọi task Celery.
4. **Lệnh kiểm chứng (Verification / DoD):**
   ```powershell
   cd backend-server; $env:USE_MOCK_AI="true"; pytest tests/test_api_e2e.py -k "test_assignments_submission_202_and_cograding_flow" -v
   ```

---

#### Task `T2.5` — Chuẩn hóa 3 Mock AI Services & WebSocket Speech Non-Blocking + Kiểm thử Swagger/Pytest
1. **Mục tiêu & Phạm vi file chính xác (5 files):**
   - `[MODIFY] backend-server/app/ai/interfaces.py`: Khóa cứng abstract interfaces `IFSRSScheduler`, `ISpeechAssessor`, `INLPGrader` và dataclass kết quả (`SpeechAssessmentResult`, `PhonemeResult`, `NLPGradingResult`, `FSRSUpdateResult`).
   - `[MODIFY] backend-server/app/ai/factory.py`: Đảm bảo `AIEngineRegistry` khởi tạo theo mẫu **Singleton** trong FastAPI `lifespan` (1 lần duy nhất), chuyển đổi sạch giữa Mock và Real bằng biến `USE_MOCK_AI`.
   - `[MODIFY] backend-server/app/ai/speech_pipeline.py`: Hoàn thiện `MockSpeechAssessor` trả đủ 3 màu âm vị (`GREEN`, `YELLOW`, `RED`) để Android test trực quan UI tô màu IPA ngay ở Chặng 3.
   - `[MODIFY] backend-server/app/api/v1/speech_ws.py`: Chuyển lệnh gọi CPU-bound `assessor.assess_utterance(...)` sang **`await asyncio.to_thread(...)`** để không chặn asyncio event loop; kiểm tra giới hạn độ dài buffer (tránh OOM nếu client gửi quá lâu, ví dụ tối đa 30 giây = 960KB).
   - `[MODIFY] backend-server/tests/test_api_e2e.py`: Bổ sung test case cho CRUD `/admin/learning-items`, offline draft submission sync gọi grading task, và kiểm tra đủ 3 màu âm vị WebSocket.
2. **Hợp đồng dữ liệu / Interface:**
   - WebSocket `WS /ws/v1/speech/assess/{item_id}?token=<JWT>`:
     - Client $\rightarrow$ Server: Binary frames PCM 16-bit Mono 16kHz (960 bytes/30ms) + Text frame `{"action": "END_OF_STREAM"}`.
     - Server $\rightarrow$ Client: `{"type": "partial", "text": "..."}` và `{"type": "final", "assessment_id": "...", "scores": {"accuracy", "fluency", "completeness", "prosody", "overall"}, "phonemes": [{"word", "expected", "actual", "gop", "start_ts", "end_ts", "color", "is_error"}], "next_due_date": "..."}`.
3. **Ràng buộc kỹ thuật bắt buộc:**
   - Không chạy inference nặng trực tiếp trên event loop của FastAPI (`asyncio.to_thread` bắt buộc).
   - Đảm bảo lưu `speech_assessments` + `phoneme_diagnostics` và tự động cập nhật FSRS `user_memory_states` khi nhận `END_OF_STREAM`.
4. **Lệnh kiểm chứng (Verification / DoD):**
   ```powershell
   cd backend-server; $env:USE_MOCK_AI="true"; pytest -v
   docker compose up -d --build backend celery-worker
   Invoke-RestMethod -Uri "http://localhost:8000/health"
   ```
   *Kỳ vọng:* 100% test `pytest` PASS; `/health` trả `{"status":"ok","mock_ai":"true"}`; mở `http://localhost:8000/docs` gọi thử Login -> Daily Plan -> Submit `202` -> Approve thành công (`< 300ms`).

> [!IMPORTANT]
> **🛑 CHECKPOINT PHASE 2:** Dừng lại sau `T2.5`. Xác nhận toàn bộ `pytest` PASS và Swagger `/docs` + Celery Worker chạy thông suốt ở chế độ `USE_MOCK_AI=true` trước khi chuyển sang Chặng 3 (Android).

---

### CHẶNG 3: Ứng dụng Android Native Offline-First & Luyện Nói IPA (20/12 – 23/12/2026)

#### Task `T3.1` — Đồng bộ Room SQLite Offline-First Entities, DAOs & Domain Models
1. **Mục tiêu & Phạm vi file chính xác (4 files):**
   - `[MODIFY] android-client/app/src/main/java/com/dnc/ailang/data/local/Entities.kt`:
     - Bổ sung `val stateId: String? = null` vào `ReviewLogEntity` (giữ `isSynced: Boolean = false`).
     - Bổ sung `val reviewedBy: String? = null` vào `SubmissionEntity` (giữ `isSynced: Boolean = false`).
   - `[MODIFY] android-client/app/src/main/java/com/dnc/ailang/data/local/Daos.kt`: Bổ sung query đếm số bản ghi chưa đồng bộ (`observePendingSyncCount(): Flow<Int>`) để hiển thị badge trạng thái Offline/Sync trên UI.
   - `[MODIFY] android-client/app/src/main/java/com/dnc/ailang/data/local/AilangDatabase.kt`: Tăng `version = 2` (với `fallbackToDestructiveMigration()` trong giai đoạn dev) tương ứng thay đổi schema Room.
   - `[MODIFY] android-client/app/src/main/java/com/dnc/ailang/domain/model/Models.kt`: Bổ sung `reviewedBy: String? = null` vào domain model `Submission`.
2. **Hợp đồng dữ liệu / Interface:**
   - Khớp 100% tên thực thể và kiểu dữ liệu với bảng `learning_items`, `user_memory_states`, `review_logs`, `assignments`, `submissions` trong `init_database.sql`.
3. **Ràng buộc kỹ thuật bắt buộc:**
   - Mọi truy vấn Room dạng `suspend` hoặc trả `Flow` — tuyệt đối không truy vấn Room trên Main Thread hay trong `@Composable`.
4. **Lệnh kiểm chứng (Verification / DoD):**
   ```powershell
   cd android-client; .\gradlew.bat :app:kspDebugKotlin :app:compileDebugKotlin
   ```

---

#### Task `T3.2` — Cấu hình Dynamic Server IP (Chống hardcode `localhost`), Retrofit2 + JWT & WorkManager `SyncWorker`
1. **Mục tiêu & Phạm vi file chính xác (5 files):**
   - `[MODIFY] android-client/app/src/main/java/com/dnc/ailang/data/local/TokenStore.kt`: Lưu/đọc `serverBaseUrl` (`SharedPreferences`, mặc định `BuildConfig.API_BASE_URL`, chuẩn hóa tự động `http://<ip>:8000/` và suy ra `ws://<ip>:8000/`).
   - `[NEW] android-client/app/src/main/java/com/dnc/ailang/data/remote/DynamicBaseUrlInterceptor.kt`: OkHttp `Interceptor` tự động ghi đè `scheme`, `host`, `port` của mọi request Retrofit dựa theo `tokenStore.getServerBaseUrl()` ngay lập tức mà **không cần khởi động lại ứng dụng**.
   - `[MODIFY] android-client/app/src/main/java/com/dnc/ailang/data/remote/DtoModels.kt`: Bổ sung `@SerializedName("reviewed_by") val reviewedBy: String? = null` vào `SubmissionDto`; rà soát lại 100% `@SerializedName` khớp `docs/API_CONTRACT.md`.
   - `[MODIFY] android-client/app/src/main/java/com/dnc/ailang/AilangApplication.kt`: Gắn `DynamicBaseUrlInterceptor(tokenStore)` vào `OkHttpClient` trước `AuthInterceptor`; truyền `tokenStore` vào `SpeechWebSocketClient` để WebSocket cũng dùng IP động.
   - `[MODIFY] android-client/app/src/main/java/com/dnc/ailang/worker/SyncWorker.kt`: Đảm bảo sau khi `syncBatch` thành công sẽ gọi `refreshMySubmissions()` để kéo trạng thái `AI_PROCESSED`/`ADMIN_APPROVED` mới nhất về Room.
2. **Hợp đồng dữ liệu / Interface:**
   - Nhập `192.168.1.15:8000` hoặc `http://192.168.1.15:8000` $\rightarrow$ REST gọi `http://192.168.1.15:8000/api/v1/...` và WS gọi `ws://192.168.1.15:8000/ws/v1/speech/assess/{itemId}?token=...`.
3. **Ràng buộc kỹ thuật bắt buộc:**
   - **Không hardcode `localhost` hay `10.0.2.2` cố định** trong logic gọi API/WS; điện thoại thật qua Wi-Fi LAN phải đổi được IP Server trực tiếp trên màn hình Login.
   - `SyncWorker` cấu hình `NetworkType.CONNECTED` và `ExistingWorkPolicy.KEEP` + backoff retry.
4. **Lệnh kiểm chứng (Verification / DoD):**
   ```powershell
   cd android-client; .\gradlew.bat assembleDebug
   ```

---

#### Task `T3.3` — Tầng Repository Offline-First & Màn hình Login/Register (Stateless + Ô nhập Server IP ẩn)
1. **Mục tiêu & Phạm vi file chính xác (5 files):**
   - `[MODIFY] android-client/app/src/main/java/com/dnc/ailang/data/repository/StudyRepositoryImpl.kt`: Lưu `stateId` cục bộ nếu đã có trong `user_memory_states`; luôn ghi Room (`isSynced = false`) trước khi thử gửi online; fallback sang `WorkManager` khi mất mạng.
   - `[MODIFY] android-client/app/src/main/java/com/dnc/ailang/data/repository/AssignmentRepositoryImpl.kt`: Map đầy đủ trường `reviewedBy`; đảm bảo nộp bài khi mất mạng lưu Room (`isSynced = false`) và tự đồng bộ qua `SyncWorker` khi có mạng.
   - `[MODIFY] android-client/app/src/main/java/com/dnc/ailang/presentation/auth/AuthViewModel.kt`: Thêm state `serverUrl` và hàm `updateServerUrl(input: String)` lưu vào `TokenStore` (chống crash khi nhập URL sai định dạng).
   - `[MODIFY] android-client/app/src/main/java/com/dnc/ailang/presentation/auth/LoginScreen.kt`:
     - **Sửa lỗi side-effect:** Dùng `LaunchedEffect(uiState.isAuthenticated)` thay vì gọi `onAuthenticated()` trực tiếp khi compose.
     - Tách thành `LoginRoute(viewModel)` (stateful) + `LoginContent(...)` (**Composable stateless** nhận state & lambda callbacks).
     - Thêm **ô nhập Server IP ẩn** (mở rộng khi nhấn biểu tượng cài đặt nhỏ hoặc nhấn đúp/5 lần vào tiêu đề `"DNC AI Language"` hoặc nút `"Cấu hình Server"` gọn ở cuối màn hình) cho phép gõ IP LAN của máy chủ demo.
   - `[MODIFY] android-client/app/src/main/java/com/dnc/ailang/presentation/MainNavHost.kt`: Hiển thị trạng thái kết nối/số mục chờ đồng bộ (`Sync`) trên `TopAppBar` và nút đăng xuất sạch (xóa token).
2. **Hợp đồng dữ liệu / Interface:**
   - Gọi `POST /api/v1/auth/login` và `POST /api/v1/auth/register` qua `AuthRepository`; lưu JWT vào `TokenStore`.
3. **Ràng buộc kỹ thuật bắt buộc:**
   - Tuyệt đối không gọi Retrofit/Room trong `@Composable`.
   - Toàn bộ tác vụ mạng/DB chạy trên `Dispatchers.IO`.
4. **Lệnh kiểm chứng (Verification / DoD):**
   ```powershell
   cd android-client; .\gradlew.bat assembleDebug
   ```

---

#### Task `T3.4` — Màn hình Bài tập 4 Kỹ năng (Nghe–Đọc–Viết) & Lịch sử đối chiếu Co-Grading
1. **Mục tiêu & Phạm vi file chính xác (3 files):**
   - `[MODIFY] android-client/app/src/main/java/com/dnc/ailang/presentation/assignments/AssignmentsViewModel.kt`: Bổ sung cơ chế làm mới trạng thái chấm bài (`refreshSubmissions`), chọn kỹ năng (`SPEAKING`/`LISTENING`/`READING`/`WRITING`), hiển thị rõ thông báo khi nộp offline (`"Đã lưu nháp ngoại tuyến, sẽ tự đồng bộ khi có mạng"`).
   - `[NEW] android-client/app/src/main/java/com/dnc/ailang/presentation/assignments/SubmissionResultCard.kt`: Composable **stateless** hiển thị trực quan thẻ kết quả Co-Grading:
     - Badge trạng thái (`SUBMITTED` / `AI_PROCESSED` / `ADMIN_APPROVED`).
     - So sánh song song **Điểm AI (`aiScore`)**, **Điểm Giảng viên (`lecturerScore`)**, **Điểm chính thức (`finalScore`)**, **Độ lệch (`interRaterAgreement`)**.
     - Parse đẹp JSON `aiFeedbackJson` (hiển thị tỷ lệ khớp RapidFuzz hoặc danh sách lỗi ngữ pháp `grammar_issues` + `lecturerFeedback`).
   - `[MODIFY] android-client/app/src/main/java/com/dnc/ailang/presentation/assignments/AssignmentsScreen.kt`: Tách `AssignmentsRoute` + `AssignmentsContent` stateless; nhúng `SubmissionResultCard`; hiển thị thêm đề bài, nút phát/mở `mediaUrl` (nếu là bài Nghe).
2. **Hợp đồng dữ liệu / Interface:**
   - Tiêu thụ `GET /api/v1/assignments?skill_type=...`, `POST /api/v1/submissions` (`202`), `GET /api/v1/submissions/me`.
3. **Ràng buộc kỹ thuật bắt buộc:**
   - Composable con phải stateless; xử lý an toàn khi `aiFeedbackJson` rỗng hoặc chưa có `lecturerScore`.
4. **Lệnh kiểm chứng (Verification / DoD):**
   ```powershell
   cd android-client; .\gradlew.bat assembleDebug
   ```

---

#### Task `T3.5` — AudioRecord PCM 16kHz Mono 30ms + OkHttp WebSocket + Màn hình Luyện Nói Tô màu IPA & FSRS Dashboard
1. **Mục tiêu & Phạm vi file chính xác (4 files):**
   - `[MODIFY] android-client/app/src/main/java/com/dnc/ailang/data/audio/AudioRecorderManager.kt`:
     - Khóa cứng cấu hình chuẩn: `SAMPLE_RATE_HZ = 16000`, `CHANNEL_IN_MONO`, `ENCODING_PCM_16BIT`, đọc gom đủ chính xác **`960 bytes` (30ms)** mỗi lần đẩy lên WebSocket (xử lý vòng lặp gom buffer nếu `recorder.read()` trả ít hơn 960 bytes).
     - Kiểm tra `recorder.state == AudioRecord.STATE_INITIALIZED` tránh crash trên thiết bị thật; chạy 100% trong `withContext(Dispatchers.IO)`.
   - `[MODIFY] android-client/app/src/main/java/com/dnc/ailang/data/remote/SpeechWebSocketClient.kt`: Lấy dynamic WS URL từ `TokenStore` (`http://` $\rightarrow$ `ws://`, `https://` $\rightarrow$ `wss://`) mỗi lần `connect(...)`; đóng kết nối cũ sạch trước khi mở phiên mới.
   - `[MODIFY] android-client/app/src/main/java/com/dnc/ailang/presentation/study/StudyViewModel.kt`: Quản lý đầy đủ state ghi âm (`isRecordingSpeech`, `isWaitingResult`, `partialTranscript`, `speechResult`, `pendingSyncCount`), đồng bộ lại thẻ từ Room sau khi nhận `next_due_date` từ WebSocket.
   - `[MODIFY] android-client/app/src/main/java/com/dnc/ailang/presentation/study/DailyStudyScreen.kt`: Tách `DailyStudyRoute` + `DailyStudyContent` **stateless**; hiển thị Dashboard tiến độ FSRS (số thẻ đến hạn, Stability, Difficulty), nút 🎙 Luyện nói thời gian thực, thanh điểm 4 tiêu chí (`Accuracy`, `Fluency`, `Completeness`, `Prosody`, `Overall`), và **Chip âm vị IPA tô màu chuẩn (`GREEN` `#DCFCE7` / `YELLOW` `#FEF3C7` / `RED` `#FEE2E2`)** kèm hiển thị `expected → actual` và điểm GOP.
2. **Hợp đồng dữ liệu / Interface:**
   - Binary WebSocket frames: đúng **960 bytes/frame** (PCM 16-bit signed little-endian, Mono, 16.000 Hz).
   - Kết thúc luồng: gửi text frame `{"action":"END_OF_STREAM"}`.
   - Nhận `type: "partial"` và `type: "final"` khớp `docs/API_CONTRACT.md`.
3. **Ràng buộc kỹ thuật bắt buộc:**
   - Xin quyền runtime `RECORD_AUDIO` và `POST_NOTIFICATIONS` (Android 13+) an toàn trong `MainActivity`.
   - Không rò rỉ tài nguyên `AudioRecord` hay `WebSocket` khi thoát màn hình (`onCleared()`).
4. **Lệnh kiểm chứng (Verification / DoD):**
   ```powershell
   cd android-client; .\gradlew.bat assembleDebug testDebugUnitTest
   ```
   *Kiểm thử thực tế trên máy thật / Emulator:*
   1. Nhập IP LAN máy tính tại ô ẩn trên màn hình Login $\rightarrow$ Đăng nhập `learner1@dnc.edu.vn`.
   2. Tải thẻ FSRS & bài tập $\rightarrow$ **Bật Chế độ Máy bay** $\rightarrow$ Ôn tập 3 thẻ + nộp 1 bài nháp $\rightarrow$ **Tắt Chế độ Máy bay** $\rightarrow$ Kiểm tra `review_logs` và `submissions` tự đồng bộ lên PostgreSQL qua `/sync/batch`.
   3. Nhấn 🎙 Luyện nói 3 giây $\rightarrow$ Dừng $\rightarrow$ Kiểm tra hiển thị chip âm vị Xanh/Vàng/Đỏ từ Mock AI.

> [!IMPORTANT]
> **🛑 CHECKPOINT PHASE 3:** Dừng lại sau `T3.5`. Xác nhận `./gradlew assembleDebug` xanh, app chạy ổn định trên điện thoại thật/emulator cả Online (REST + WS) và Offline-First (Chế độ Máy bay $\rightarrow$ WorkManager sync) trước khi sang Chặng 4.

---

### CHẶNG 4: Thay thế Mock bằng 3 AI Services Thật (24/12 – 26/12/2026)

#### Task `T4.1` — Chuẩn hóa `FSRSService` (FSRS v6 với 21 trọng số) & Kiểm thử 14 ngày
1. **Mục tiêu & Phạm vi file chính xác (2 files):**
   - `[MODIFY] backend-server/app/ai/fsrs_engine.py`: Kiểm chuẩn tương thích API thư viện `fsrs>=6.0.0` (21 trọng số mặc định, công thức $R(t, S) = 0.9^{t/S}$, xử lý chính xác 4 mức `Again(1)` / `Hard(2)` / `Good(3)` / `Easy(4)` và chuỗi lặp lại không bị `AttributeError` theo phiên bản gói `fsrs` cài đặt).
   - `[MODIFY] backend-server/tests/test_ai_engines.py`: Bổ sung test mô phỏng lộ trình học 14 ngày (xác nhận `Stability` tăng khi `Good/Easy`, giảm khi `Again`, `Retrievability` giảm theo thời gian trôi qua và nằm trong $[0, 1]$).
2. **Hợp đồng dữ liệu / Interface:**
   - Đầu vào/ra khớp tuyệt đối `IFSRSScheduler.review(...) -> FSRSUpdateResult` (`difficulty`, `stability`, `retrievability`, `due_date`, `elapsed_days`, `weights` độ dài 21).
3. **Ràng buộc kỹ thuật bắt buộc:**
   - Không dùng SM-2 cổ điển; giữ đúng vector 21 tham số lưu dạng JSONB trong `user_memory_states.fsrs_weights`.
4. **Lệnh kiểm chứng (Verification / DoD):**
   ```powershell
   cd backend-server; pytest tests/test_ai_engines.py -k "fsrs" -v
   ```

---

#### Task `T4.2` — Triển khai `RealNLPGrader` Thật (RapidFuzz + MiniLM + LanguageTool + Writing AES Hiệu chuẩn)
1. **Mục tiêu & Phạm vi file chính xác (3 files):**
   - `[MODIFY] backend-server/app/ai/nlp_pipeline.py`:
     - **Nghe/Đọc (`LISTENING`, `READING`):** Giữ `RapidFuzz` (`fuzz.ratio >= 90.0` đạt `100.0`, thấp hơn chấm theo tỷ lệ thực tế).
     - **Viết (`WRITING`):**
       - Nạp Singleton 1 lần trong `load()`: `SentenceTransformer("sentence-transformers/all-MiniLM-L6-v2")`, `language_tool_python.LanguageTool("en-US")`, và (nếu cấu hình fine-tuned AES checkpoint) mô hình DeBERTa AES chạy trong **`with torch.no_grad():`**.
       - **Loại bỏ bẫy regression head ngẫu nhiên:** Nếu không dùng checkpoint DeBERTa đã fine-tune AES riêng, sử dụng công thức chấm điểm kết hợp chuẩn hóa (Semantic Relevance qua Cosine Similarity với `topic`/`sample_essay` + Grammar Accuracy từ `language_tool_python` trả `offset`, `length`, `replacements` + Lexical Diversity & Word Count Rubric) để điểm AI ổn định, tái lập và đạt độ đồng thuận $\ge 85\%$ với Giảng viên.
   - `[MODIFY] backend-server/app/core/config.py`: Thêm cờ `ENABLE_DEBERTA_AES` / đường dẫn checkpoint AES (mặc định an toàn, không dùng head ngẫu nhiên).
   - `[MODIFY] ai-notebooks/03_nlp_grading.ipynb`: Đồng bộ mã hiệu chuẩn chấm Writing & kiểm thử độ đồng thuận mẫu trên notebook.
2. **Hợp đồng dữ liệu / Interface:**
   - Trả `NLPGradingResult(score: float 0..100, feedback: { method, word_count, semantic_similarity, grammar_issues: [{ message, offset, length, replacements }], grammar_penalty, rubric_breakdown })`.
3. **Ràng buộc kỹ thuật bắt buộc:**
   - Chạy 100% cục bộ/offline trong Celery Worker (không gọi API trả phí).
   - Toàn bộ PyTorch inference bọc trong `with torch.no_grad():`, không nạp lại model trong mỗi task.
   - Độ trễ chấm 1 bài luận Writing trên Celery Worker trong ngưỡng **`2.0 – 5.0 giây`**.
4. **Lệnh kiểm chứng (Verification / DoD):**
   ```powershell
   cd backend-server; $env:USE_MOCK_AI="false"; python -c "from app.ai.nlp_pipeline import RealNLPGrader; from app.models.enums import SkillType; g=RealNLPGrader(); g.load(); print(g.grade(SkillType.WRITING, 'Spaced repetition helps learners remember vocabulary for a long time.', {'topic': 'Benefits of spaced repetition'}))"
   ```

---

#### Task `T4.3` — Huấn luyện `gop_lightgbm_model.pkl` ($PCC \ge 0.70$) & Triển khai `RealSpeechAssessor` Thật
1. **Mục tiêu & Phạm vi file chính xác (4 files):**
   - `[MODIFY] ai-notebooks/01_speech_gop.ipynb`: Chạy huấn luyện LightGBM trên **đủ 5.000 mẫu SpeechOcean762** (2.500 train / 2.500 test), xuất `gop_lightgbm_model.pkl` kèm báo cáo chỉ số **Pearson Correlation Coefficient ($PCC \ge 0.70$)** và lưu cấu trúc vector đặc trưng (feature schema) đồng nhất tuyệt đối với `speech_pipeline.py`.
   - `[NEW] backend-server/models_weights/gop_lightgbm_model.pkl`: Chép trọng số đã train từ Kaggle vào máy local (file bị `.gitignore` bỏ qua, không commit Git).
   - `[MODIFY] backend-server/app/ai/speech_pipeline.py`: Nâng cấp `RealSpeechAssessor`:
     - **Nạp Singleton 1 lần trong `load()`:**
       1. **Silero VAD (`onnxruntime` / `silero_vad`):** Lọc khoảng lặng theo chunk 30ms (960 bytes) — cắt phần im lặng đầu/cuối trước khi chạy Whisper & Wav2Vec2.
       2. **Faster-Whisper:** `compute_type="int8"` khi `AI_DEVICE="cpu"` (hoặc `float16` khi `cuda`), phát partial transcript định kỳ (~0.6–1.0s có tiếng nói) và full transcript cuối câu.
       3. **Wav2Vec 2.0 CTC (`facebook/wav2vec2-lv-60-espeak-cv-ft`):** Chạy trong `with torch.no_grad():`, thực hiện **CTC Forced Alignment** (dùng `torchaudio.functional.forced_align` kết hợp ánh xạ âm vị IPA chuẩn Mỹ từ `phonemizer`/`espeak-ng` + CMU Dict) để tính **GOP thực sự cho từng âm vị**: $\text{GOP}(p) = \frac{1}{t_2 - t_1} \sum_{t=t_1}^{t_2} \log P(p \mid x_t) - \max_{q \neq p} \log P(q \mid x_t)$, xác định `actual_phoneme` khi đọc lệch và gán nhãn màu `GREEN`/`YELLOW`/`RED`.
       4. **LightGBM (`gop_lightgbm_model.pkl`):** Dự đoán điểm `accuracy`, `fluency`, `completeness`, `prosody`, `overall` từ vector đặc trưng GOP (có fallback an toàn nếu chưa đặt file `.pkl`).
   - `[MODIFY] backend-server/app/api/v1/speech_ws.py`: Giữ trạng thái VAD buffer riêng theo từng kết nối WebSocket (thread-safe, không chia sẻ trạng thái giữa 2 học viên nói đồng thời!), chạy inference qua `asyncio.to_thread`.
2. **Hợp đồng dữ liệu / Interface:**
   - Đầu ra JSON WebSocket giữ nguyên 100% hợp đồng với Android `SpeechWebSocketClient` (từ Chặng 2–3).
3. **Ràng buộc kỹ thuật bắt buộc:**
   - Bắt buộc bọc toàn bộ PyTorch forward pass trong **`with torch.no_grad():`**.
   - Bắt buộc dùng **`compute_type="int8"`** khi chạy CPU để đạt mục tiêu độ trễ phản hồi sau `END_OF_STREAM` **`< 1.0 giây`**.
   - Không chia sẻ biến buffer mutable trên Singleton `RealSpeechAssessor` giữa nhiều kết nối WebSocket đồng thời (state của phiên phải đặt trong đối tượng session theo từng kết nối).
   - Tuyệt đối không commit `gop_lightgbm_model.pkl` hay file `.wav` lên Git.
4. **Lệnh kiểm chứng (Verification / DoD):**
   ```powershell
   cd backend-server; $env:USE_MOCK_AI="false"; python -c "import time; from app.ai.speech_pipeline import RealSpeechAssessor; a=RealSpeechAssessor(); a.load(); t0=time.perf_counter(); res=a.assess_utterance(b'\x00'*32000, 'I think this weather is wonderful.', '/aɪ θɪŋk ðɪs ˈwɛðər ɪz ˈwʌndərfəl/'); print(f'Latency={time.perf_counter()-t0:.3f}s Overall={res.overall} Phonemes={len(res.phonemes)}')"
   ```

---

#### Task `T4.4` — Kiểm chuẩn Hiệu năng & Độ ổn định AI Thật (`USE_MOCK_AI=false`)
1. **Mục tiêu & Phạm vi file chính xác (2 files):**
   - `[NEW] backend-server/tests/test_real_ai_benchmark.py`: Viết benchmark pytest đánh dấu `@pytest.mark.real_ai` đo và kiểm định:
     - Singleton Lifespan chỉ nạp model 1 lần (lần gọi thứ 2 không tốn thời gian load).
     - Độ trễ `assess_utterance` trên âm thanh 2–3 giây `< 1.0s` (ghi log rõ CPU/GPU).
     - Độ trễ `RealNLPGrader.grade(WRITING, ...)` trong ngưỡng `2.0–5.0s`.
   - `[MODIFY] backend-server/requirements-ai.txt`: Chốt chặt các gói bổ sung nếu thiếu (như `silero-vad`, `cmudict` hoặc `g2p-en`) đảm bảo cài sạch 100% mã nguồn mở trên Python 3.11.
2. **Hợp đồng dữ liệu / Interface:**
   - Không thay đổi API contract; chỉ xác nhận độ chính xác & hiệu năng thực tế.
3. **Ràng buộc kỹ thuật bắt buộc:**
   - Bộ test chuẩn CI (`USE_MOCK_AI=true`) vẫn chạy nhanh `< 5s` bằng cách tách marker `-m "not real_ai"`.
4. **Lệnh kiểm chứng (Verification / DoD):**
   ```powershell
   cd backend-server; $env:USE_MOCK_AI="true"; pytest -m "not real_ai" -v
   cd backend-server; $env:USE_MOCK_AI="false"; pytest tests/test_real_ai_benchmark.py -v -s
   ```

> [!IMPORTANT]
> **🛑 CHECKPOINT PHASE 4:** Dừng lại sau `T4.4`. Xác nhận: (1) $PCC \ge 0.70$ cho `gop_lightgbm_model.pkl`, (2) Nói trên điện thoại thật nhận bảng âm vị IPA thật `< 1.0s`, (3) Nộp bài Writing nhận điểm AI thật sau `2–5s` trước khi sang Chặng 5.

---

### CHẶNG 5: Streamlit Admin Portal, Kiểm thử E2E & Đóng gói Release (27/12 – 29/12/2026)

#### Task `T5.1` — Hoàn thiện Streamlit Auth & Quản lý Học liệu (`learning_items`) + Bài tập (`assignments`)
1. **Mục tiêu & Phạm vi file chính xác (3 files):**
   - `[MODIFY] admin-portal/api_client.py`: Bổ sung xử lý lỗi HTTP rõ ràng (hết hạn JWT `401` tự đẩy về đăng nhập, hiển thị lỗi kết nối backend thân thiện).
   - `[MODIFY] admin-portal/app.py`: Hiển thị thẻ tổng quan nhanh trên Dashboard (tổng bài tập, số bài `AI_PROCESSED` chờ chấm, MAE & Tỷ lệ đồng thuận hiện tại) gọi hoàn toàn qua REST API.
   - `[MODIFY] admin-portal/pages/1_Assignments.py`: Tách thành 2 Tab rõ ràng:
     - **Tab 1 — Ngân hàng Bài tập 4 Kỹ năng (`assignments`):** Tạo mới, Sửa (`PUT /admin/assignments/{id}`), Xóa, Lọc theo `skill_type`, mẫu template JSON `reference_answers` gợi ý sẵn theo từng kỹ năng.
     - **Tab 2 — Ngân hàng Học liệu IPA (`learning_items`):** Tạo/Sửa/Xóa từ vựng/câu luyện nói kèm phiên âm IPA (`/api/v1/admin/learning-items`).
2. **Hợp đồng dữ liệu / Interface:**
   - Giao tiếp 100% qua FastAPI REST API (`/api/v1/...`) kèm `Authorization: Bearer <JWT>`.
3. **Ràng buộc kỹ thuật bắt buộc:**
   - **Tuyệt đối không kết nối trực tiếp PostgreSQL** từ Streamlit (`admin-portal/`).
   - Chặn `LEARNER` ngay lúc đăng nhập Streamlit.
4. **Lệnh kiểm chứng (Verification / DoD):**
   ```powershell
   docker compose up -d --build admin-portal
   Invoke-WebRequest -Uri "http://localhost:8501/_stcore/health" -UseBasicParsing
   ```

---

#### Task `T5.2` — Hoàn thiện Streamlit Co-Grading 2 Cột, Thống kê MAE/Agreement & Quản lý Tài khoản
1. **Mục tiêu & Phạm vi file chính xác (3 files):**
   - `[MODIFY] admin-portal/pages/2_Co_Grading.py`: Nâng cấp giao diện **Chấm điểm Song song 2 cột trực quan**:
     - **Cột trái (Học viên & Đánh giá AI):** Hiển thị đề bài, bài làm học viên, **highlight các lỗi ngữ pháp (`offset`/`length`)** nếu là bài Writing hoặc tỷ lệ khớp RapidFuzz nếu là Nghe/Đọc, điểm AI (`ai_score`) nổi bật.
     - **Cột phải (Giảng viên chấm & Duyệt):** Nhập `lecturer_score` (`0–100`), xem trước trực tiếp độ lệch $|Score_{AI} - Score_{Lecturer}|$ và cảnh báo nếu lệch $> 15$ điểm, nhập `lecturer_feedback`, nút `✅ Duyệt & Gửi thông báo FCM (ADMIN_APPROVED)` gọi `PUT /api/v1/admin/submissions/{id}/approve`.
   - `[MODIFY] admin-portal/pages/3_Analytics.py`: Hiển thị 4 KPI (`total_approved`, `MAE`, `mean_signed_bias`, `agreement_rate_percent` đối chiếu mục tiêu $\ge 85\%$), bảng chi tiết và biểu đồ so sánh Điểm AI vs Điểm Giảng viên + nút xuất báo cáo CSV phục vụ làm báo cáo đồ án.
   - `[MODIFY] admin-portal/pages/4_Users.py`: Kiểm tra chặt quyền `ADMIN` (`LECTURER` nhận thông báo không đủ quyền), hỗ trợ tìm kiếm email, đổi vai trò (`LEARNER`/`LECTURER`/`ADMIN`), khóa/mở `is_active`.
2. **Hợp đồng dữ liệu / Interface:**
   - Khớp 100% các endpoint `/admin/submissions`, `/admin/submissions/{id}/approve`, `/admin/analytics/agreement`, `/admin/users`.
3. **Ràng buộc kỹ thuật bắt buộc:**
   - Mọi phép tính chính thức (`inter_rater_agreement`, `MAE`, `agreement_rate_percent`) lấy từ Backend API — Streamlit chỉ hiển thị và trực quan hóa.
4. **Lệnh kiểm chứng (Verification / DoD):**
   - Đăng nhập `lecturer@dnc.edu.vn` trên `http://localhost:8501`: Duyệt 1 bài `AI_PROCESSED` $\rightarrow$ kiểm tra chuyển sang `ADMIN_APPROVED`, `3_Analytics` cập nhật MAE & tỷ lệ đồng thuận, `4_Users` báo chặn quyền `LECTURER`; đăng nhập `admin@dnc.edu.vn` mở được `4_Users`.

---

#### Task `T5.3` — Tích hợp FCM Thật (Có Fallback Log) & Kiểm thử Toàn trình E2E + Pytest Suite
1. **Mục tiêu & Phạm vi file chính xác (4 files):**
   - `[MODIFY] backend-server/app/services/fcm_service.py`: Đảm bảo gửi Push Notification thành công khi có file `firebase-credentials.json` được gắn qua `FCM_CREDENTIALS_PATH`, và ghi log chi tiết không crash khi chưa gắn file (chế độ fallback).
   - `[MODIFY] android-client/app/build.gradle.kts`: Hỗ trợ tự động kích hoạt plugin `com.google.gms.google-services` **chỉ khi** tồn tại file `app/google-services.json` (để không làm gãy build CI/dev khi chưa có credentials Firebase).
   - `[MODIFY] android-client/app/src/main/java/com/dnc/ailang/worker/AilangFirebaseMessagingService.kt`: Đảm bảo khi đăng nhập thành công trên Android cũng lấy `FirebaseMessaging.getInstance().token` (bọc `runCatching` an toàn nếu không có Google Play Services) và đẩy lên `PUT /api/v1/users/fcm-token`.
   - `[NEW] docs/E2E_TEST_CHECKLIST.md`: Bảng kịch bản kiểm thử E2E 6 bước có biên bản kiểm tra:
     1. Auth & RBAC (Android Learner + Streamlit Lecturer/Admin).
     2. Offline-First FSRS (Chế độ Máy bay $\rightarrow$ ôn tập $\rightarrow$ mở mạng $\rightarrow$ WorkManager `/sync/batch`).
     3. Luyện Nói thời gian thực (Android PCM 16kHz 30ms $\rightarrow$ WS $\rightarrow$ AI IPA thật `< 1.0s` $\rightarrow$ tô màu Xanh/Vàng/Đỏ + cập nhật FSRS).
     4. Nộp bài Writing (`202 Accepted` $\rightarrow$ Celery `2–5s` $\rightarrow$ `AI_PROCESSED`).
     5. Chấm song song 2 cột trên Streamlit (`ADMIN_APPROVED` + tính `inter_rater_agreement`).
     6. Nhận thông báo FCM trên Android (hoặc xác nhận log fallback) + xem điểm chính thức & nhận xét GV trên app.
2. **Hợp đồng dữ liệu / Interface:**
   - `PUT /api/v1/users/fcm-token` nhận `{ "fcm_token": "..." }`.
   - Payload FCM chứa `notification.title`, `notification.body`, `data.assignment_title`, `data.final_score`.
3. **Ràng buộc kỹ thuật bắt buộc:**
   - Tuyệt đối không commit `firebase-credentials.json` và `google-services.json` lên Git.
4. **Lệnh kiểm chứng (Verification / DoD):**
   ```powershell
   cd backend-server; $env:USE_MOCK_AI="true"; pytest -v
   cd android-client; .\gradlew.bat assembleDebug testDebugUnitTest
   ```

---

#### Task `T5.4` — Đóng gói Production Docker (Volume Cache Model AI) & Build Android Release APK
1. **Mục tiêu & Phạm vi file chính xác (4 files):**
   - `[MODIFY] docker-compose.yml`: Gắn named volumes `hf_cache:/root/.cache/huggingface` và `torch_cache:/root/.cache/torch` cho cả `backend` và `celery-worker` (tránh tải lại hàng GB model AI mỗi lần restart container); hỗ trợ build arg `INSTALL_AI_DEPS=${INSTALL_AI_DEPS:-false}`.
   - `[MODIFY] backend-server/Dockerfile`: Tối ưu cache layer pip + thiết lập `HF_HOME=/root/.cache/huggingface`, `TORCH_HOME=/root/.cache/torch` và `HEALTHCHECK` cho `/health`.
   - `[MODIFY] admin-portal/Dockerfile`: Bổ sung `HEALTHCHECK` cho `http://localhost:8501/_stcore/health`.
   - `[MODIFY] README.md`: Cập nhật hướng dẫn chạy hoàn chỉnh từ A–Z (Docker port `5433`, nạp seed, bật `USE_MOCK_AI=false`, cài APK lên điện thoại thật, nhập IP LAN trên màn hình Login, tài khoản demo).
2. **Hợp đồng dữ liệu / Interface:**
   - 5 container chạy ổn định cùng lúc: `ailang-postgres` (`5433:5432`), `ailang-redis` (`6379`), `ailang-backend` (`8000`), `ailang-celery-worker`, `ailang-admin-portal` (`8501`).
   - File cài đặt Android: `android-client/app/build/outputs/apk/release/app-release-unsigned.apk` (hoặc `app-release.apk` đã ký bằng keystore cục bộ không commit Git).
3. **Ràng buộc kỹ thuật bắt buộc:**
   - Không commit `*.apk`, `*.jks`, `*.keystore`, `*.pkl` vào Git.
   - Kiểm tra `git status` sạch, không rò rỉ file `.env` hay credentials.
4. **Lệnh kiểm chứng (Verification / DoD):**
   ```powershell
   docker compose up -d --build
   docker compose ps
   Invoke-RestMethod -Uri "http://localhost:8000/health"
   Invoke-WebRequest -Uri "http://localhost:8501/_stcore/health" -UseBasicParsing
   cd android-client; .\gradlew.bat assembleRelease
   ```
   *Kỳ vọng:* 5 container đều `Up (healthy)`, `app-release*.apk` build thành công, toàn bộ checklist E2E đạt 100% trước ngày **30/12/2026**.

> [!IMPORTANT]
> **🛑 CHECKPOINT PHASE 5 (FINAL RELEASE GATE):** Dừng lại sau `T5.4`. Bàn giao báo cáo tổng kết (Walkthrough Artifact), kết quả toàn bộ kiểm thử tự động & E2E, đường dẫn APK và trạng thái Docker để nghiệm thu đồ án.

---

## 5. Tổng hợp Lịch biểu Thực thi (Timeline 15/12 – 29/12/2026)

| Chặng | Thời gian | Các Task nguyên tử | Sản phẩm bàn giao (DoD chính) |
| :--- | :--- | :--- | :--- |
| **Phase 1** | 15/12 – 16/12 | `T1.1`, `T1.2`, `T1.3` | Docker PG (`5433:5432`) + Redis healthy; 8 bảng + seed (4 users, 20 IPA items, 8 assignments); `API_CONTRACT.md` |
| **Phase 2** | 17/12 – 19/12 | `T2.1`, `T2.2`, `T2.3`, `T2.4`, `T2.5` | FastAPI Core + RBAC + Celery + `/sync/batch` + 3 Mock AI; `pytest` 100% PASS; Swagger `< 300ms` |
| **Phase 3** | 20/12 – 23/12 | `T3.1`, `T3.2`, `T3.3`, `T3.4`, `T3.5` | Android Compose M3 + Room Offline-First + WorkManager + Dynamic Server IP + AudioRecord 16kHz/30ms WS + IPA màu Xanh/Vàng/Đỏ |
| **Phase 4** | 24/12 – 26/12 | `T4.1`, `T4.2`, `T4.3`, `T4.4` | 3 AI Services thật (`FSRS v6`, `RealNLPGrader`, `RealSpeechAssessor` + `gop_lightgbm_model.pkl` $PCC \ge 0.70$); WS `< 1.0s`, Writing `2–5s` |
| **Phase 5** | 27/12 – 29/12 | `T5.1`, `T5.2`, `T5.3`, `T5.4` | Streamlit Co-Grading 2 cột + Analytics $\ge 85\%$ + CRUD Học liệu/Bài tập/User; FCM; E2E 6 bước PASS; Docker Cache Volume + Release APK |
