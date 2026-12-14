# PROJECT CONTEXT: Hệ thống Học Ngoại ngữ Cá nhân hóa Tích hợp Trí tuệ Nhân tạo

> **Hướng dẫn dành cho Agent:** Đây là tài liệu nguồn sự thật duy nhất (*Single Source of Truth*) của dự án. Mọi mã nguồn, lược đồ CSDL, API, giao diện và cấu hình được sinh ra **bắt buộc** phải tuân thủ nghiêm ngặt kiến trúc, tên thực thể, công nghệ và ràng buộc trong file này. Không tự ý thay đổi công nghệ lõi hoặc tên cột CSDL nếu chưa được người dùng phê duyệt.

---

## 1. Tổng quan Dự án & Ràng buộc Bắt buộc
- **Tên đề tài:** Hệ thống Học Ngoại ngữ Cá nhân hóa Tích hợp Trí tuệ Nhân tạo (Đồ án Cơ sở 2 — Khoa CNTT, Trường ĐH Nam Cần Thơ).
- **Mục tiêu:** Xây dựng nền tảng học tiếng Anh chuẩn giọng Mỹ (*General American Accent*, quy chiếu từ điển CMU & phiên âm IPA) cho đủ **4 kỹ năng (Nghe – Nói – Đọc – Viết)** gồm:
  1. Lập lịch lặp lại ngắt quãng thích ứng cá nhân hóa (**FSRS v6**).
  2. Chẩn đoán lỗi phát âm thời gian thực ở cấp độ từng âm vị IPA (**Silero VAD + Faster-Whisper + Wav2Vec 2.0 CTC/GOP + LightGBM**).
  3. Chấm điểm tự động Nghe – Đọc – Viết (**RapidFuzz, Sentence-Transformers, language_tool_python, DeBERTa**) kết hợp **Chấm điểm song song cùng Giảng viên/Admin (Human-in-the-Loop Co-Grading)**.
  4. Hỗ trợ học ngoại tuyến (**Offline-First**) và đồng bộ hai chiều trên thiết bị Android.
- **Ràng buộc chi phí & bản quyền:** **100% Mã nguồn mở, chi phí 0 VNĐ.** Tuyệt đối KHÔNG đề xuất hoặc tích hợp API trả phí (như OpenAI API, Google Cloud Speech trả phí, Azure Speech, SQL Server thương mại).

---

## 2. Cấu trúc Thư mục Monorepo Chuẩn
```text
personalized-language-ai/
├── AGENTS.md                  # File ngữ cảnh gốc này (luôn active trong Antigravity)
├── .agents/
│   ├── rules/                 # Các quy tắc chi tiết theo từng phân hệ (nếu cần tách nhỏ)
│   └── skills/                # Các quy trình lặp lại (migrate DB, chạy test, build)
├── database/
│   └── init_database.sql      # Script DDL PostgreSQL chuẩn 3NF + JSONB (8 bảng cốt lõi)
├── backend-server/            # Python 3.10+ FastAPI + Celery + Redis + AI Pipelines
│   ├── app/
│   │   ├── api/v1/            # REST endpoints & WebSocket routes
│   │   ├── core/              # Config, Security (JWT, Bcrypt), DB Session
│   │   ├── models/            # SQLAlchemy ORM models (khớp 100% init_database.sql)
│   │   ├── schemas/           # Pydantic v2 Request/Response DTOs
│   │   ├── services/          # Business logic (FSRS, Co-grading, Sync)
│   │   ├── ai/                # Speech Pipeline (VAD/Whisper/Wav2Vec2/GOP), NLP Pipeline
│   │   └── workers/           # Celery tasks (chấm Writing/audio dài bất đồng bộ)
│   ├── models_weights/        # Chứa gop_lightgbm_model.pkl (KHÔNG commit file nặng lên Git)
│   ├── tests/                 # Pytest unit & integration tests
│   ├── Dockerfile
│   └── requirements.txt
├── admin-portal/              # Cổng Web Quản trị & Chấm song song bằng Python Streamlit
│   ├── app.py
│   ├── pages/                 # Quản lý bài tập, Chấm song song, Thống kê độ lệch AI, Quản lý user
│   └── requirements.txt
├── android-client/            # Ứng dụng Android Native (Kotlin + Jetpack Compose)
│   └── app/src/main/java/com/dnc/ailang/
│       ├── data/              # Room DB (Entity, DAO), Retrofit API, OkHttp WS, Repository Impl
│       ├── domain/            # Models, Repository Interfaces, UseCases
│       ├── presentation/      # Jetpack Compose Screens, Material 3, ViewModels (StateFlow)
│       └── worker/            # WorkManager (Offline Sync) & FCM Service
├── ai-notebooks/              # 3 Colab Notebooks: 01_speech_gop, 02_fsrs, 03_nlp_grading
├── docker-compose.yml         # PostgreSQL 16 + Redis + FastAPI + Celery Worker + Streamlit
└── .gitignore
```

---

## 3. Ngăn xếp Công nghệ Đã chốt (KHÔNG Tự ý Thay thế)

| Phân hệ | Công nghệ Bắt buộc | Ghi chú / Không dùng |
| :--- | :--- | :--- |
| **Android Mobile** | Kotlin, Jetpack Compose (Material 3), MVVM + Clean Architecture, Coroutines & StateFlow, Room (SQLite), Retrofit2, OkHttp (WebSocket), `AudioRecord` API, WorkManager, Firebase Cloud Messaging (FCM). | Min SDK: 26 (Android 8.0+). Không dùng XML layout cũ, không dùng Flutter/React Native. |
| **Backend & Infra** | Python 3.10+, FastAPI, Uvicorn, WebSockets, Celery, Redis, PostgreSQL 16 (`asyncpg`/`psycopg3`), SQLAlchemy 2.0, Pydantic v2, Docker & Docker Compose. | Không dùng MongoDB, SQL Server, Django hay Flask. |
| **Web Admin Portal** | Python **Streamlit** (giao tiếp qua FastAPI REST API). | Không dựng Frontend React/Vue/Angular riêng. |
| **AI — Lộ trình** | Thư viện `fsrs` (FSRS v6, mô hình DSR với 21 trọng số), NumPy, Pandas. | Không dùng lại SM-2 cổ điển. |
| **AI — Nói (Speech)** | PyTorch ($\ge 2.0$), TorchAudio (`forced_align`), Silero VAD (`onnxruntime`), Faster-Whisper (`CTranslate2`, lượng tử hóa `int8`/`float16`), Wav2Vec 2.0 (`facebook/wav2vec2-lv-60-espeak-cv-ft` hoặc `wav2vec2-xls-r-300m`), GOP + LightGBM, `espeak-ng`, `phonemizer`, CMU Dict, FFmpeg. | Dữ liệu chuẩn hóa: **SpeechOcean762**. Định dạng âm thanh bắt buộc: **WAV/PCM 16-bit, Mono, 16.000 Hz, chunk 30ms**. |
| **AI — Nghe/Đọc/Viết** | `language_tool_python` (ngữ pháp/chính tả trả về `offset`, `length`), `sentence-transformers` (`all-MiniLM-L6-v2` tính Cosine Similarity), `DeBERTa-v3-small` (chấm bài luận AES), `RapidFuzz` (Levenshtein $\ge 90\%$ cho điền khuyết). | Chạy hoàn toàn cục bộ/offline trên Worker. |

---

## 4. Kiến trúc Dữ liệu & Lược đồ CSDL (Single Source of Truth)

### 4.1. Kiến trúc CSDL Kép (Hybrid Database)
- **Server (PostgreSQL 16):** Lưu dữ liệu chính chuẩn **3NF** kết hợp kiểu **JSONB** cho trọng số FSRS, đáp án mẫu và chi tiết phản hồi AI.
- **Mobile (Room SQLite):** Lưu cục bộ thẻ học, tệp audio đệm, `user_memory_states` và hàng đợi `review_logs`/`submissions` có cờ `is_synced: Boolean` để chạy **Offline-First**, đồng bộ ngầm qua **WorkManager** khi có mạng.

### 4.2. Các Kiểu Liệt kê (Enums) Bắt buộc Nhất quán Toàn Hệ thống
- `UserRole`: `LEARNER`, `LECTURER`, `ADMIN` (phản ánh cây kế thừa UML: `CommonUser` $\triangleleft$ `AppGuest` $\triangleleft$ `Learner`; `CommonUser` $\triangleleft$ `Lecturer` $\triangleleft$ `Admin`. `ADMIN` kế thừa toàn bộ quyền của `LECTURER` và có thêm quyền quản lý tài khoản).
- `SkillType`: `SPEAKING`, `LISTENING`, `READING`, `WRITING`.
- `SubmissionStatus`: `SUBMITTED`, `AI_PROCESSED`, `ADMIN_APPROVED`.
- `ReviewRating`: `1` (Again), `2` (Hard), `3` (Good), `4` (Easy).

### 4.3. Danh mục 8 Bảng Cốt lõi trên PostgreSQL (`database/init_database.sql`)
1. `users`: `user_id` (UUID PK), `email` (UNIQUE), `password_hash` (Bcrypt), `full_name`, `role` (`UserRole`), `current_level`, `fcm_token`, `is_active`, `created_at`.
2. `learning_items`: `item_id` (UUID PK), `content_text`, `ipa_transcription`, `sample_audio_url`, `difficulty_level`, `topic_tag`, `created_at`.
3. `user_memory_states`: `state_id` (UUID PK), `user_id` (FK $\rightarrow$ `users`), `item_id` (FK $\rightarrow$ `learning_items`), `difficulty` (FLOAT), `stability` (FLOAT), `retrievability` (FLOAT), `due_date` (TIMESTAMPTZ), `fsrs_weights` (JSONB - 21 tham số), `updated_at`. *(Ràng buộc UNIQUE `(user_id, item_id)`).*
4. `review_logs`: `log_id` (UUID PK), `state_id` (FK $\rightarrow$ `user_memory_states`), `user_id` (FK), `rating` (INT 1..4), `elapsed_days` (FLOAT), `reviewed_at` (TIMESTAMPTZ).
5. `assignments`: `assignment_id` (UUID PK), `created_by` (FK $\rightarrow$ `users`), `skill_type` (`SkillType`), `title`, `content_prompt` (TEXT), `media_url` (TEXT nullable), `reference_answers` (JSONB - đáp án mẫu/rubric), `created_at`.
6. `submissions`: `submission_id` (UUID PK), `user_id` (FK), `assignment_id` (FK), `student_answer` (TEXT hoặc URL audio), `ai_score` (FLOAT), `ai_feedback` (JSONB), `lecturer_score` (FLOAT nullable), `lecturer_feedback` (TEXT nullable), `reviewed_by` (FK $\rightarrow$ `users` nullable), `final_score` (FLOAT nullable), `status` (`SubmissionStatus`), `inter_rater_agreement` (FLOAT nullable $= |Score_{AI} - Score_{Lecturer}|$), `submitted_at`, `approved_at`.
7. `speech_assessments`: `assessment_id` (UUID PK), `submission_id` (FK $\rightarrow$ `submissions` UNIQUE nullable), `user_id` (FK), `item_id` (FK nullable), `accuracy_score`, `fluency_score`, `completeness_score`, `prosody_score`, `overall_score`, `created_at`.
8. `phoneme_diagnostics`: `diagnostic_id` (UUID PK), `assessment_id` (FK $\rightarrow$ `speech_assessments` ON DELETE CASCADE), `word_text`, `expected_phoneme`, `actual_phoneme`, `gop_score` (FLOAT), `start_ts` (FLOAT), `end_ts` (FLOAT), `is_error` (BOOLEAN).

---

## 5. Hợp đồng Giao tiếp (API & WebSocket Contract)

Tất cả REST endpoints có tiền tố `/api/v1`, dùng xác thực `Authorization: Bearer <JWT>`.

### 5.1. RESTful API Endpoints Cốt lõi
- **Auth:**
  - `POST /api/v1/auth/register` — Đăng ký tài khoản `LEARNER`.
  - `POST /api/v1/auth/login` — Trả về `access_token`, `token_type`, `user` (kèm `role`).
  - `PUT /api/v1/users/fcm-token` — Cập nhật token nhận thông báo đẩy.
- **FSRS & Học tập Offline-First:**
  - `GET /api/v1/study/daily-plan` — Trả về danh sách thẻ có `due_date <= NOW()` kèm trạng thái DSR.
  - `POST /api/v1/study/review` — Ghi nhận lượt ôn tập (`item_id`, `rating`), tính lại DSR bằng FSRS v6 ($R(t, S) = 0.9^{t/S}$) và trả về `due_date` mới.
  - `POST /api/v1/sync/batch` — Nhận mảng `review_logs` và bài nộp nháp từ Android WorkManager, xử lý idempotent theo `log_id`/`submission_id` và trả về trạng thái mới nhất từ Server.
- **Bài tập & Chấm điểm Song song:**
  - `GET /api/v1/assignments?skill_type=...` — Lấy danh sách bài tập 4 kỹ năng.
  - `POST /api/v1/submissions` — Học viên nộp bài. Lưu trạng thái `SUBMITTED`, đẩy task vào Celery (`grade_submission_task`), trả về ngay HTTP **`202 Accepted`** kèm `submission_id`.
  - `GET /api/v1/submissions/me` — Xem danh sách bài đã nộp (hiển thị cả `ai_score` tức thì và `final_score` sau khi Giảng viên duyệt).
- **Cổng Giảng viên / Admin (Streamlit gọi vào):**
  - `POST/PUT/DELETE /api/v1/admin/assignments` — CRUD ngân hàng bài tập (`LECTURER`, `ADMIN`).
  - `GET /api/v1/admin/submissions?status=AI_PROCESSED` — Lấy hàng đợi chấm song song.
  - `PUT /api/v1/admin/submissions/{submission_id}/approve` — Nhận `lecturer_score`, `lecturer_feedback`; tính `inter_rater_agreement = abs(ai_score - lecturer_score)`; cập nhật `final_score`, `status = ADMIN_APPROVED`; gửi FCM Notification.
  - `GET /api/v1/admin/analytics/agreement` — Trả về thống kê MAE, độ lệch trung bình và tỷ lệ đồng thuận giữa AI và Giảng viên.
  - `GET/PUT /api/v1/admin/users` — Quản lý tài khoản & phân quyền (chỉ `ADMIN`).

### 5.2. Hợp đồng WebSocket Luyện Nói Thời gian thực
- **Endpoint:** `WS /ws/v1/speech/assess/{item_id}?token=<JWT>`
- **Client $\rightarrow$ Server:**
  - Binary frames: Dữ liệu âm thanh thô **PCM 16-bit, Mono, 16kHz**, mỗi chunk **30ms** (960 bytes/chunk).
  - Text frame kết thúc: `{"action": "END_OF_STREAM"}`.
- **Server $\rightarrow$ Client:**
  - Trong khi nói: `{"type": "partial", "text": "..."}` (từ Silero VAD + Faster-Whisper).
  - Sau khi kết thúc (`< 1.0s`):
    ```json
    {
      "type": "final",
      "scores": {"accuracy": 86.5, "fluency": 82.0, "completeness": 100.0, "prosody": 80.0, "overall": 85.2},
      "phonemes": [
        {"word": "think", "expected": "θ", "actual": "s", "gop": -2.45, "start_ts": 0.12, "end_ts": 0.21, "color": "RED", "is_error": true}
      ],
      "next_due_date": "2026-12-05T10:00:00Z"
    }
    ```
  - Quy ước màu âm vị UI: `GREEN` (chuẩn), `YELLOW` (gần đúng), `RED` (sai âm vị).

---

## 6. Chỉ tiêu Hiệu năng & Quy tắc Lập trình Bắt buộc (Invariants)

### 6.1. Chỉ tiêu Chất lượng & Hiệu năng
- Độ trễ phản hồi chẩn đoán phát âm WebSocket: **$< 1.0\text{ giây}$** (bắt buộc dùng lượng tử hóa `int8` trên CPU hoặc `float16` trên GPU, load model 1 lần khi khởi động FastAPI Lifespan — tuyệt đối không load model trong từng request!).
- Độ trễ chấm bài viết qua Celery Worker: **$2.0 - 5.0\text{ giây}$**.
- Độ trễ REST API thông thường: **$< 300\text{ ms}$**.
- Mô hình phát âm GOP + LightGBM: Hệ số tương quan Pearson **$PCC \ge 0.70$** trên tập SpeechOcean762.
- Độ đồng thuận chấm điểm AI – Giảng viên: **$\ge 85\%$**.

### 6.2. Quy tắc Code & Phối hợp với Agent
1. **Contract-First & Schema-First:** Trước khi tạo hoặc sửa bất kỳ bảng DB hay API endpoint nào, luôn kiểm tra `database/init_database.sql` và đồng bộ đồng thời ở 3 nơi: SQLAlchemy Model $\leftrightarrow$ Pydantic Schema $\leftrightarrow$ Kotlin Data Class / Room Entity.
2. **Tách biệt AI Engine & Web Layer:** Toàn bộ logic PyTorch/Whisper/Wav2Vec2/DeBERTa phải đặt trong `backend-server/app/ai/` với Interface rõ ràng và hỗ trợ chế độ `USE_MOCK_AI=true` trong `.env` để dev/test nhanh giao diện Android & Streamlit mà không cần chờ load GPU.
3. **Clean Architecture trên Android:** Không gọi Retrofit/Room trực tiếp trong `@Composable`. Mọi state UI phải đi qua `ViewModel` dùng `StateFlow`. Mọi tác vụ mạng/ghi âm phải chạy trên `Dispatchers.IO`.
4. **An toàn Dữ liệu & Git:** Không bao giờ hardcode mật khẩu, JWT secret hoặc Firebase credentials vào code; luôn đọc từ `.env` hoặc `local.properties`. Không commit file `.wav`, dataset SpeechOcean762 hay trọng số `.pkl`/`.bin` dung lượng lớn vào Git.
5. **Quy trình kiểm chứng bắt buộc:** Sau mỗi lần tạo/sửa tính năng Backend, chạy `pytest` hoặc test endpoint qua Swagger/HTTP client. Sau mỗi lần sửa Android, kiểm tra compile (`./gradlew assembleDebug`). Luôn báo rõ những file đã sửa và kết quả test trước khi kết thúc tác vụ.
