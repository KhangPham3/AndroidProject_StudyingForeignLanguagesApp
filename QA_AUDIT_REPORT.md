# BÁO CÁO KIỂM TOÁN QA & BẢO MẬT TOÀN DIỆN (`QA_AUDIT_REPORT.md`)

- **Dự án:** Hệ thống Học Ngoại ngữ Cá nhân hóa Tích hợp Trí tuệ Nhân tạo (*English For Everyone*)
- **Repository kiểm toán:** `d:\IT\PJ\DoAnCS2\DuAn`
- **Vai trò:** Principal QA Automation Engineer & Security Auditor
- **Phạm vi thực hiện:** Kiểm toán tĩnh toàn bộ các tầng (Database SQL, Backend FastAPI/Celery/AI, Android Native Kotlin/Compose/Room, Streamlit Admin Portal, Docker/CI/Security) kết hợp kiểm thử động (`pytest`, Gradle `testDebugUnitTest`, `git check-ignore`, kiểm chứng `bcrypt` 5.1.0).
- **Cam kết chỉ đọc:** Tuyệt đối **không** sửa đổi bất kỳ dòng code, cấu hình, hoặc dữ liệu CSDL nào trong lượt kiểm toán này. Không in secret/password thật ra báo cáo.

---

## 1. Tổng quan & Bảng Phân loại Lỗi

| Mức độ | Ý nghĩa | Số lượng | Mã lỗi |
| :--- | :--- | :---: | :--- |
| **[P0 - Blocker]** | Crash app/server, mất dữ liệu, lỗ hổng bảo mật nghiêm trọng, hỏng luồng demo chính | **11** | `QA-001` – `QA-011` |
| **[P1 - High]** | Sai logic nghiệp vụ, lệch hợp đồng API/DB, lỗi đồng bộ offline | **13** | `QA-012` – `QA-024` |
| **[P2 - Medium]** | Lỗi edge-case, thiếu validate, thiếu CRUD phụ | **12** | `QA-025` – `QA-036` |
| **[P3 - Polish]** | Lỗi giao diện nhẹ, code thừa, cảnh báo nhỏ | **5** | `QA-037` – `QA-041` |
| **Tổng cộng** | | **41** | **`QA-001` – `QA-041`** |

---

## 2. Tóm tắt Đối chiếu 6 Hạng mục Kiểm toán

### Hạng mục 1: Đối chiếu Hợp đồng Dữ liệu (Cross-Layer Contract Audit)
Đã đối chiếu toàn bộ 8 bảng trong [init_database.sql](file:///d:/IT/PJ/DoAnCS2/DuAn/database/init_database.sql) với:
- SQLAlchemy ORM: [models.py](file:///d:/IT/PJ/DoAnCS2/DuAn/backend-server/app/models/models.py) & [enums.py](file:///d:/IT/PJ/DoAnCS2/DuAn/backend-server/app/models/enums.py)
- Pydantic schemas: [auth.py](file:///d:/IT/PJ/DoAnCS2/DuAn/backend-server/app/schemas/auth.py), [study.py](file:///d:/IT/PJ/DoAnCS2/DuAn/backend-server/app/schemas/study.py), [assignment.py](file:///d:/IT/PJ/DoAnCS2/DuAn/backend-server/app/schemas/assignment.py), [placement.py](file:///d:/IT/PJ/DoAnCS2/DuAn/backend-server/app/schemas/placement.py), [speech.py](file:///d:/IT/PJ/DoAnCS2/DuAn/backend-server/app/schemas/speech.py)
- Android Room & Retrofit: [Entities.kt](file:///d:/IT/PJ/DoAnCS2/DuAn/android-client/app/src/main/java/com/dnc/ailang/data/local/Entities.kt), [DtoModels.kt](file:///d:/IT/PJ/DoAnCS2/DuAn/android-client/app/src/main/java/com/dnc/ailang/data/remote/DtoModels.kt), [ApiService.kt](file:///d:/IT/PJ/DoAnCS2/DuAn/android-client/app/src/main/java/com/dnc/ailang/data/remote/ApiService.kt)
- Streamlit Admin Portal: [api_client.py](file:///d:/IT/PJ/DoAnCS2/DuAn/admin-portal/api_client.py), [app.py](file:///d:/IT/PJ/DoAnCS2/DuAn/admin-portal/app.py), `pages/*.py`

- **Điểm ĐẠT:** Không có lệch tên trường `admin_score` vs `lecturer_score`. Toàn bộ các tầng đều thống nhất tên `lecturer_score`, `lecturer_feedback`, `reviewed_by`, `final_score`, `inter_rater_agreement`, `ai_score`, `ai_feedback` và 3 enum `user_role` (`LEARNER`/`LECTURER`/`ADMIN`), `skill_type` (`SPEAKING`/`LISTENING`/`READING`/`WRITING`), `submission_status` (`SUBMITTED`/`AI_PROCESSED`/`ADMIN_APPROVED`). Đường dẫn REST & HTTP method chính đều khớp giữa Retrofit, Streamlit và FastAPI.
- **Điểm LỆCH / LỖI phát hiện:** `QA-013`, `QA-014`, `QA-019`, `QA-021`, `QA-023`, `QA-031`, `QA-036`.

### Hạng mục 2: Backend FastAPI, AI Pipelines & Concurrency
- **Auth & RBAC:** Các route `/admin/*` đều gắn `require_roles(UserRole.LECTURER)` hoặc `require_roles(UserRole.ADMIN)` (`LEARNER` không gọi lén được); JWT hết hạn/sai định dạng bắt `JWTError` → `ValueError` → trả `401` (không văng 500). Tuy nhiên, `bcrypt` 5.1.0 crash 500 khi mật khẩu > 72 bytes (`QA-002`).
- **Speech WebSocket & AI:** Lỗi tràn RAM vô hạn trong `stream_state["pcm"]` (`QA-003`), race condition `Silero VAD ONNX` & `EspeakBackend` khi 2–3 luồng WS chạy đồng thời (`QA-004`).
- **NLP & Celery:** Kẹt vĩnh viễn `SUBMITTED` khi Redis/Celery chết và race condition Celery chạy trễ ghi đè `ADMIN_APPROVED` (`QA-011`); thiếu giới hạn độ dài `student_answer` và thiếu kiểm soát bài chỉ toàn khoảng trắng/emoji (`QA-018`, `QA-029`).
- **FSRS & Co-Grading:** `compute_agreement_analytics()` **không** lỗi chia cho 0 khi DB trống (có guard `if not approved:` và `if count == 0:`), nhưng trả sai ngữ nghĩa `agreement_rate_percent=100.0` (`QA-027`). `/sync/batch` chưa idempotent thực sự trước race condition & bỏ sót xử lý `user_id` ownership khi trùng `log_id`/`submission_id` (`QA-013`, `QA-015`).

### Hạng mục 3: Android Native (Offline-First, Lifecycle & UI)
- **Offline & Sync:** Mất vĩnh viễn dữ liệu offline chưa sync khi Đăng xuất hoặc hết phiên (`QA-005`), race condition sync/UI (`QA-012`, `QA-016`, `QA-024`), Room `fallbackToDestructiveMigration(true)` (`QA-032`).
- **Audio & Quyền thiết bị:** Thiếu xử lý `SecurityException`/`IllegalStateException`, thiếu dừng thu âm khi `ON_STOP`, dùng chung singleton `speechWebSocketClient` giữa 2 tab (`QA-010`), thiếu kiểm soát AudioFocus/rút tai nghe (`QA-028`), rò rỉ `AudioRecord` / vòng đời TTS.
- **Auth & Điều hướng:**
  - *Đăng xuất chủ động:* `AuthViewModel.kt:59-61` có cờ `manualLogoutInProgress` nên **không hiện nhầm thông báo "Phiên hết hạn"**.
  - *Tuy nhiên:* Vướng race condition hồi sinh token khi silent re-login chạy song song lúc logout (`QA-022`), và `LogoutConfirmDialog` báo sai về dữ liệu offline (`QA-005`). Ngoài ra, thiếu `BackHandler` khi đang làm bài tập / Placement Test / hồ sơ staff (`QA-037`).
- **UI/UX:** Các lỗi double-click gửi trùng request, thiếu `enabled = false` khi loading, nguy cơ overflow/thiếu trạng thái rỗng/lỗi (`QA-017`, `QA-038`, `QA-039`, `QA-040`).

### Hạng mục 4: Cổng Web Admin (Streamlit)
- Crash `KeyError: 'user'` khi Backend trả 401 ở trang chủ (`QA-007`), Stored XSS / HTML injection (`QA-009`), thiếu chức năng CRUD sửa `LearningItem` dù Backend đã có `PUT /admin/learning-items/{item_id}` (`QA-023`), thiếu đổi `current_level` ở trang `4_Users.py` (`QA-025`), xử lý rỗng/timeout chưa đồng đều (`QA-026`, `QA-041`).

### Hạng mục 5: Bảo mật, Cấu hình & Đóng gói Demo
- Lộ mật khẩu 6 chữ số thật trong `.env.example:3` (`QA-001`), LAN MITM/Server Hijack (`QA-006`), CORS `*` + `allow_credentials=True` + Redis không mật khẩu + Android `allowBackup="true"` + JWT plaintext + log token ra Logcat (`QA-008`), phụ thuộc tunnel tạm `loca.lt` (`QA-020`).
- **Kết quả kiểm tra `.gitignore` bằng `git check-ignore -v`:**
  - `.env` → **ĐÃ CHẶN** (`.gitignore:2:.env`)
  - `android-client/release-keystore.jks` → **ĐÃ CHẶN** (`.gitignore:58:*.jks`)
  - `android-client/keystore.properties` → **ĐÃ CHẶN** (`.gitignore:10:android-client/keystore.properties`)
  - `android-client/local.properties` → **ĐÃ CHẶN** (`.gitignore:7:local.properties`)
  - `backend-server/firebase-credentials.json` → **ĐÃ CHẶN** (`.gitignore:4:firebase-credentials.json`)
  - `android-client/app/google-services.json` → **ĐÃ CHẶN** (`.gitignore:6:android-client/app/google-services.json`)
  - `backend-server/service-account.json` → **CHƯA CHẶN** (`QA-035`)
  - `backend-server/firebase-adminsdk.json` → **CHƯA CHẶN** (`QA-035`)

### Hạng mục 6: Kết quả Kiểm thử Động (Dynamic Verification)

#### 6.1. Backend `pytest`
Lệnh: `d:\IT\PJ\DoAnCS2\DuAn\backend-server\.venv\Scripts\python.exe -m pytest -v --tb=short`
Môi trường: `platform win32 -- Python 3.14.6, pytest-9.2.0, pluggy-1.7.0`
**Tổng kết nguyên văn:** `16 passed, 1 skipped, 1 warning in 5.81s` (`PYTEST_EXIT_CODE=0`)

| Test Case | Kết quả |
| :--- | :---: |
| `tests/test_ai_engines.py::test_fsrs_retrievability_formula` | `PASSED [  5%]` |
| `tests/test_ai_engines.py::test_fsrs_v6_progression` | `PASSED [ 11%]` |
| `tests/test_ai_engines.py::test_fsrs_14_day_simulation_and_lapse` | `PASSED [ 17%]` |
| `tests/test_ai_engines.py::test_gop_color_classification` | `PASSED [ 23%]` |
| `tests/test_ai_engines.py::test_mock_speech_assessor_pcm_chunk` | `PASSED [ 29%]` |
| `tests/test_ai_engines.py::test_mock_speech_assessor_silence_returns_zero` | `PASSED [ 35%]` |
| `tests/test_ai_engines.py::test_speech_content_match_calibration` | `PASSED [ 41%]` |
| `tests/test_ai_engines.py::test_rapidfuzz_90_percent_threshold` | `PASSED [ 47%]` |
| `tests/test_ai_engines.py::test_calibrated_writing_rubric_scoring` | `PASSED [ 52%]` |
| `tests/test_ai_engines.py::test_speech_40_feature_schema_and_edit_ops` | `PASSED [ 58%]` |
| `tests/test_api_e2e.py::test_auth_register_login_fcm_and_rbac` | `PASSED [ 64%]` |
| `tests/test_api_e2e.py::test_fsrs_daily_plan_review_and_idempotent_sync` | `PASSED [ 70%]` |
| `tests/test_api_e2e.py::test_assignments_submission_202_and_cograding_flow` | `PASSED [ 76%]` |
| `tests/test_api_e2e.py::test_learning_items_crud_and_offline_submission_sync` | `PASSED [ 82%]` |
| `tests/test_api_e2e.py::test_speech_websocket_realtime` | `PASSED [ 88%]` |
| `tests/test_api_e2e.py::test_speaking_assignment_websocket_creates_cograding_submission` | `PASSED [ 94%]` |
| `tests/test_real_ai_benchmark.py::test_real_ai_singleton_and_latency` | `SKIPPED [100%]` |

- **Lý do SKIP:** `USE_MOCK_AI=true` (test Real AI chỉ chạy khi `USE_MOCK_AI=false` và có đủ AI deps).
- **Cảnh báo nguyên văn:**
  `StarletteDeprecationWarning: Using httpx with starlette.testclient is deprecated; install httpx2 instead.`

#### 6.2. Android Gradle Unit Tests
- **Lần 1 (biến môi trường mặc định máy):** `FAIL` (`GRADLE_EXIT_CODE=1`)
  `ERROR: JAVA_HOME is set to an invalid directory: C:\Program Files\Java\jdk-26.0.2.1\[java-path]`
- **Lần 2 (`JAVA_HOME=C:\Program Files\Android\Android Studio\jbr`, OpenJDK 25.0.4):**
  `BUILD SUCCESSFUL in 39s` (`GRADLE_EXIT_CODE=0`)
  File báo cáo: `TEST-com.dnc.ailang.ContractAndAudioSpecTest.xml` — **tests="2" skipped="0" failures="0" errors="0"**:
  - `audioRecorder_matchesPcm16kHzMono30msContract`: `PASSED` (0.002s)
  - `domainEnums_matchPostgreSqlAndApiContract`: `PASSED` (0.015s)

#### 6.3. Kiểm chứng động `bcrypt` 5.1.0
- Phiên bản: `bcrypt: 5.1.0`, `fastapi: 0.165.0`, `starlette: 1.10.0`
- Lệnh: `bcrypt.hashpw(b'a'*73, bcrypt.gensalt())`
- Kết quả nguyên văn: `bcrypt >72 RAISED: ValueError password cannot be longer than 72 bytes, truncate manually if necessary (e.g. my_password[:72])`

#### 6.4. Đánh giá Script Benchmark (`benchmark_thesis_metrics.py`, `speech_fixture.py`, `test_real_ai_benchmark.py`)
- **Không** dùng âm thanh im lặng hoặc dữ liệu rỗng: `speech_fixture.py` tổng hợp giọng nói tiếng Anh bằng `espeak-ng + ffmpeg` (PCM 16-bit, Mono, 16 kHz, `>= 1.5s`), và cả `benchmark_thesis_metrics.py` lẫn `test_real_ai_benchmark.py` đều `assert res.overall > 15.0`.
- **Hạn chế:** Dữ liệu vẫn là giọng tổng hợp TTS (không phải giọng người học thật như SpeechOcean762) và hardcode đường dẫn `/tmp/...` nên lỗi trên Windows khi chạy ngoài Docker (`QA-033`). Ngoài ra, bộ `pytest` mặc định đang test 100% trên SQLite + Mock AI nên bỏ lọt nhiều bug PostgreSQL/Real AI.

---

## 3. Danh sách Chi tiết 41 Lỗi

### 3.1. [P0 - Blocker] (11 lỗi)

| Mã lỗi | Mức độ | File & Dòng | Mô tả & Cách tái hiện | Đề xuất cách vá tối thiểu |
| :--- | :---: | :--- | :--- | :--- |
| `QA-001` | **[P0 - Blocker]** | `.env.example:3, 8-9` | **Lộ mật khẩu thật trong file mẫu được commit lên Git & lệch với `DATABASE_URL`.** Dòng 3 chứa `<redacted 6-digit password>` thay vì placeholder, trong khi dòng 8–9 dùng `change_me_in_local_env`. Tái hiện: mở `.env.example` trên Git history. | Thay giá trị `POSTGRES_PASSWORD` ở dòng 3 bằng `change_me_in_local_env`, đồng bộ với dòng 8–9 và đổi mật khẩu DB thật trên máy dev/demo. |
| `QA-002` | **[P0 - Blocker]** | `backend-server/app/core/security.py:10-19`<br>`backend-server/app/schemas/auth.py:31, 44` | **Crash HTTP 500 khi mật khẩu > 72 bytes trên `bcrypt 5.1.0`.** `RegisterRequest.password` cho phép tối đa `max_length=128`, `LoginRequest.password` không giới hạn `max_length`. Khi gọi `hash_password()` hoặc `verify_password()` với chuỗi > 72 bytes UTF-8 (ví dụ 73 ký tự ASCII hoặc 25 ký tự tiếng Việt/emoji), `bcrypt` ném `ValueError` chưa được bắt → 500. Đã xác nhận động với `bcrypt 5.1.0`. | Giới hạn `max_length=72` (và validate `len(v.encode("utf-8")) <= 72`) trong `RegisterRequest`, hoặc băm SHA-256 trước khi truyền vào `bcrypt`; đồng thời bắt `ValueError` trong `verify_password()` trả về `False`. |
| `QA-003` | **[P0 - Blocker]** | `backend-server/app/api/v1/speech_ws.py:68-75, 118, 206`<br>`backend-server/app/ai/speech_pipeline.py:428-438` | **Tràn RAM vô hạn trên `stream_state["pcm"]`, không timeout WebSocket & giữ DB session suốt phiên WS.** Dù `speech_ws.py` có giới hạn `audio_buffer` theo `MAX_PCM_BUFFER_BYTES` (960,000B), nhưng `assessor.process_chunk()` vẫn `pcm_buf.extend(pcm_chunk)` không giới hạn. Đồng thời `websocket.receive()` không có timeout và `Depends(get_db)` giữ nguyên connection PostgreSQL mở trong suốt thời gian user nói/treo mạng → cạn connection pool & OOM. | Áp dụng giới hạn `MAX_PCM_BUFFER_BYTES` cho `stream_state["pcm"]` (chỉ giữ cửa sổ trượt 4s / 128,000B), thêm `asyncio.wait_for(websocket.receive(), timeout=35.0)`, và mở `AsyncSessionLocal()` ngắn hạn thay vì giữ `Depends(get_db)` suốt phiên WS. |
| `QA-004` | **[P0 - Blocker]** | `backend-server/app/ai/speech_pipeline.py:303, 322, 344-350, 478-484, 513-516, 567-569` | **Race condition khi 2–3 luồng Speech WebSocket chạy đồng thời.** `RealSpeechAssessor` dùng chung 1 instance singleton giữa mọi kết nối WS nhưng gọi `self._vad_model` (Silero VAD ONNX stateful), `self._espeak_backend` (thư viện C espeak-ng không thread-safe), và `self._executor` (tạo 2 worker dùng chung) song song qua `asyncio.to_thread()` → có thể sai điểm VAD, segfault hoặc treo thread. | Bảo vệ lời gọi `_vad_model`, `_espeak_backend`/`_phonemizer_fn`, và `_wav2vec_model` bằng `threading.Lock()` riêng (hoặc Semaphore giới hạn đồng thời) trong `RealSpeechAssessor`. |
| `QA-005` | **[P0 - Blocker]** | `android-client/.../data/repository/AuthRepositoryImpl.kt:212-215, 283-287`<br>`android-client/.../presentation/auth/AuthViewModel.kt:48-55`<br>`android-client/.../presentation/components/StudioComponents.kt:374` | **Mất vĩnh viễn dữ liệu offline chưa đồng bộ khi Đăng xuất hoặc hết phiên.** `AuthRepositoryImpl.logout()` gọi `clearUserScopedRoomData()` xóa sạch `review_logs` và `submissions` (kể cả dòng `isSynced = 0`). Trái ngược hoàn toàn với `LogoutConfirmDialog` khẳng định *"Dữ liệu học ngoại tuyến chưa đồng bộ vẫn được lưu an toàn trên thiết bị"*. Tái hiện: tắt mạng → chấm thẻ FSRS/nộp bài nháp → bấm Đăng xuất → mở lại → mất sạch dữ liệu. | Khi logout chỉ xóa `memory_states` và các bản ghi `isSynced = 1` (hoặc cảnh báo rõ còn N bản ghi chưa đồng bộ và chặn xóa `isSynced = 0`, gắn `userId` khi sync). |
| `QA-006` | **[P0 - Blocker]** | `android-client/.../data/remote/ServerAutoDiscoverer.kt:67-96`<br>`android-client/.../data/remote/DynamicBaseUrlInterceptor.kt:22-39` | **Lỗ hổng LAN MITM / Server Hijack.** Khi backend chính lỗi/timeout, app tự quét 254 IP LAN cổng 8000 (HTTP cleartext) và chấp nhận bất kỳ host nào trả JSON chứa chuỗi `"status"`, `"ok"`, `"mock_ai"` rồi ghi đè `server_base_url` trong `TokenStore` → kẻ tấn công cùng Wi-Fi dựng HTTP server giả có thể đánh cắp JWT và mật khẩu (qua silent re-login). | Không tự quét/đổi server sang HTTP IP lạ trên bản release; chỉ cho phép auto-discovery trong `BuildConfig.DEBUG` hoặc xác thực chứng chỉ/HTTPS pinning/HMAC challenge trước khi chuyển URL. |
| `QA-007` | **[P0 - Blocker]** | `admin-portal/api_client.py:29-31`<br>`admin-portal/app.py:61-108` | **Crash `KeyError: 'user'` trên trang chủ Admin Portal khi gặp HTTP 401.** Khi token hết hạn, lời gọi đầu tiên (`safe_api_request("GET", "/assignments")` ở dòng 61) nhận 401 → `api_request()` tự động `pop("access_token")` và `pop("user")` khỏi `st.session_state`, nhưng code tiếp tục chạy xuống dòng 108 `u = st.session_state["user"]` → sập trang với traceback `KeyError`. | Sau khi `api_request()` xóa session vì 401, gọi `st.rerun()` (hoặc kiểm tra `if "user" not in st.session_state: st.rerun()` ở dòng 106–108). |
| `QA-008` | **[P0 - Blocker]** | `backend-server/app/main.py:33-39`<br>`docker-compose.yml:22-26`<br>`android-client/app/src/main/AndroidManifest.xml:11`<br>`android-client/.../data/local/TokenStore.kt:17`<br>`android-client/.../AilangApplication.kt:71-78` | **Tổ hợp lỗ hổng cấu hình bảo mật mặc định:** (1) FastAPI bật `allow_origins=["*"]` đi kèm `allow_credentials=True`; (2) Redis cổng `6379:6379` expose ra `0.0.0.0` không mật khẩu; (3) Android đặt `allowBackup="true"` + lưu JWT plaintext trong `SharedPreferences` (`ailang_auth_prefs`) + `usesCleartextTraffic="true"`; (4) `HttpLoggingInterceptor(Level.BASIC)` bật vô điều kiện kể cả bản release → in nguyên URL WebSocket có `?token=<JWT>` ra Logcat. | Tắt `allow_credentials=True` hoặc cấu hình danh sách origin từ `.env`; bind Redis nội bộ (`127.0.0.1:6379:6379` hoặc bỏ `ports`); đặt `allowBackup="false"`, mã hóa token bằng Keystore/`EncryptedSharedPreferences`; chỉ bật `HttpLoggingInterceptor` khi `BuildConfig.DEBUG` và redact query `token`. |
| `QA-009` | **[P0 - Blocker]** | `admin-portal/pages/1_Assignments.py:106-116, 223-227`<br>`admin-portal/app.py:98-100` | **Stored XSS / HTML Injection trên Streamlit Admin Portal.** Các trường do người dùng/giảng viên nhập (`item['title']`, `ex_type`, `tags`, `li['content_text']`, `li['topic_tag']`, `a_info['title']`) được nhúng trực tiếp vào `st.markdown(..., unsafe_allow_html=True)` mà không gọi `html.escape()`. Tái hiện: tạo bài tập có tiêu đề `<img src=x onerror=alert(1)>` hoặc tag chứa HTML độc hại. | Bọc toàn bộ chuỗi động bằng `html.escape(str(...))` trước khi ghép vào HTML template tại `app.py` và `1_Assignments.py`. |
| `QA-010` | **[P0 - Blocker]** | `android-client/.../data/audio/AudioRecorderManager.kt:56-77`<br>`android-client/.../presentation/MainNavHost.kt:230, 253`<br>`android-client/.../presentation/study/DailyStudyScreen.kt`<br>`android-client/.../presentation/assignments/AssignmentsScreen.kt` | **Crash `AudioRecord`, không dừng thu âm khi vào nền & xung đột singleton WebSocket.** `AudioRecorderManager.startStreaming()` không bọc `try/catch` cho `SecurityException`/`IllegalStateException` khi tạo `AudioRecord` hoặc gọi `startRecording()`. App không lắng nghe `Lifecycle.Event.ON_STOP` để dừng thu âm khi bấm Home/khóa màn hình/nhận cuộc gọi. Đồng thời `StudyViewModel` và `AssignmentsViewModel` dùng chung 1 singleton `app.speechWebSocketClient`, nếu chuyển tab khi đang chờ kết quả sẽ đóng/ghi đè socket của tab kia. | Bọc `AudioRecord` init/`startRecording()` trong `try/catch` và `release()` an toàn; dùng `LifecycleEventEffect(Lifecycle.Event.ON_STOP)` để dừng thu âm & phát lại; cấp riêng 1 `SpeechWebSocketClient` cho mỗi ViewModel thay vì dùng chung singleton. |
| `QA-011` | **[P0 - Blocker]** | `backend-server/app/api/v1/submissions.py:36-41`<br>`backend-server/app/workers/tasks.py:45-59`<br>`backend-server/app/services/co_grading_service.py:26-34`<br>`admin-portal/pages/2_Co_Grading.py:127` | **Kẹt vĩnh viễn ở `SUBMITTED` khi Redis/Celery chết & Race Condition ghi đè ngược `ADMIN_APPROVED`.** (1) `create_submission()` gọi `grade_submission_task.delay(...)` không có `try/except`, không fallback hay recovery job → Redis sập gây HTTP 500 hoặc bài kẹt mãi ở `SUBMITTED`; (2) `grade_submission_task` khai báo `max_retries=2` nhưng không hề gọi `self.retry()`; (3) Nếu Celery worker chạy trễ sau khi Giảng viên đã duyệt (`2_Co_Grading.py:127` cho phép duyệt cả `SUBMITTED`), task vẫn ghi đè `status = SubmissionStatus.AI_PROCESSED` và `ai_score`, phá hủy trạng thái đã duyệt. | Bọc `.delay()` trong `try/except` và ghi log/cờ cảnh báo; gọi `self.retry(exc=exc, countdown=5)` khi lỗi tạm thời; trong `grade_submission_with_session()` bỏ qua cập nhật `status`/`ai_score` nếu `submission.status == SubmissionStatus.ADMIN_APPROVED`. |

---

### 3.2. [P1 - High] (13 lỗi)

| Mã lỗi | Mức độ | File & Dòng | Mô tả & Cách tái hiện | Đề xuất cách vá tối thiểu |
| :--- | :---: | :--- | :--- | :--- |
| `QA-012` | **[P1 - High]** | `android-client/.../data/repository/StudyRepositoryImpl.kt:133-163`<br>`android-client/.../data/repository/AssignmentRepositoryImpl.kt:162-182` | **Nguy cơ gửi trùng bản ghi / tạo 2 dòng khi nộp bài hoặc review online timeout.** App sinh `logId`/`submissionId` ở local, gọi `POST /study/review` hoặc `POST /submissions` nhưng **không gửi** ID client lên server. Nếu request tới server thành công nhưng response bị rớt mạng, app đánh dấu `isSynced = false`, sau đó `SyncWorker` đẩy lại qua `/sync/batch` bằng UUID local → tạo bản ghi trùng lặp (submission đôi / tính FSRS 2 lần). | Truyền `log_id` / `submission_id` tùy chọn từ client lên `POST /study/review` và `POST /submissions` để đảm bảo idempotency end-to-end. |
| `QA-013` | **[P1 - High]** | `backend-server/app/services/sync_service.py:29-33, 56-60` | **Lỗ hổng IDOR/chiếm quyền & crash `IntegrityError` trong `/sync/batch`.** Khi `ReviewLog.log_id` hoặc `Submission.submission_id` đã tồn tại trong DB, code không kiểm tra bản ghi đó có thuộc `user_id` hiện tại không mà vẫn trả về trong `synced_*_ids` (và rò rỉ `updated_states` liên quan). Ngoài ra kiểm tra check-then-insert không bắt `IntegrityError` khi 2 request `/sync/batch` gửi đồng thời → 500. | Lọc/kiểm tra `existing.user_id == user_id`, dùng `ON CONFLICT DO NOTHING` hoặc bắt `IntegrityError` và `rollback()` an toàn từng item. |
| `QA-014` | **[P1 - High]** | `android-client/.../data/repository/StudyRepositoryImpl.kt:95-115` | **Xóa mất `memory_state` cục bộ / lệch dữ liệu khi lọc `daily-plan` hoặc `refreshDailyPlan()` trả thiếu item.** `StudyRepositoryImpl.refreshDailyPlan()` chạy `deleteLearningItemsNotIn(keepItemIds)` dựa trên kết quả `/study/daily-plan`. Thực tế backend chỉ trả thẻ **đến hạn + chưa học** — mọi thẻ đã ôn xong có `due_date > NOW()` sẽ biến mất khỏi danh sách, dẫn đến Room xóa luôn `LearningItemEntity` và kéo theo hiển thị thống kê *"Đã ôn X/Y thẻ"* bị sai/tụt về 0. | Tách API/lưu danh sách toàn bộ `learning_items` từ `GET /api/v1/learning-items` khi sync metadata, chỉ cập nhật `due_date`/trạng thái từ `/study/daily-plan` thay vì xóa thẻ chưa đến hạn. |
| `QA-015` | **[P1 - High]** | `backend-server/app/services/fsrs_service.py:131-165`<br>`backend-server/app/services/sync_service.py:40-48` | **Lệch thứ tự lịch sử FSRS khi offline sync có `reviewed_at` quá khứ & không bảo toàn `elapsed_days`.** Khi người học ôn 1 thẻ cũ offline lúc `t1` rồi online lúc `t2`, `record_review()` lấy `last_log` mới nhất theo DB (`t2`) rồi tính `max(0.0, t1 - t2) = 0.0` ngày thay vì replay theo đúng timeline; ngoài ra `BatchSyncReviewItem.elapsed_days` nhận từ client nhưng bị bỏ qua hoàn toàn. | Ghi nhận `reviewed_at` theo thứ tự và tính lại `elapsed_days` từ bản ghi gần nhất trước `review_time`, hoặc cảnh báo xung đột/replay chuỗi log khi `review_time < last_review_at`. |
| `QA-016` | **[P1 - High]** | `android-client/.../worker/SyncWorker.kt:18-62`<br>`android-client/.../data/repository/AssignmentRepositoryImpl.kt:190-200` | **`SyncWorker` retry vô hạn với lỗi 4xx (401/400/422) & không lọc `userId` khi đọc bản ghi unsynced.** `doWork()` trả `Result.retry()` cho mọi `!resp.isSuccessful`, kể cả 401/403/400 → WorkManager loop retry + gọi `serverAutoDiscoverer.discoverAndSave()` liên tục gây hao pin và lag mạng. Thêm nữa `getUnsyncedReviewLogs()`/`getUnsyncedSubmissions()` không lọc theo `userId` đang đăng nhập. | Chỉ trả `Result.retry()` với lỗi mạng / 5xx / 429; với 401/403/400 trả `Result.failure()`. Lọc query unsynced theo `userId = tokenStore.getUserId()`. |
| `QA-017` | **[P1 - High]** | `android-client/.../presentation/assignments/AssignmentsScreen.kt:854-861`<br>`android-client/.../presentation/study/DailyStudyScreen.kt:495-531`<br>`android-client/.../presentation/admin/AdminDashboardScreen.kt:842-852, 1020-1035` | **Double-click gửi trùng request ở các nút chính.** Các nút `Nộp bài` (`AssignmentsScreen`), 4 nút đánh giá FSRS (`Again`/`Hard`/`Good`/`Easy`), nút `Duyệt điểm chính thức`, `Lưu bài tập`, và `Lưu điều chỉnh trình độ` không khóa (`enabled = !isLoading`) khi đang xử lý bất đồng bộ → bấm nhanh 2 lần tạo 2 bài nộp hoặc 2 review log giống hệt nhau. | Thêm cờ trạng thái `isSubmitting`/`isRating` trong ViewModel, disable nút và hiển thị loading ngay khi nhấn cho tới khi coroutine hoàn tất. |
| `QA-018` | **[P1 - High]** | `backend-server/app/ai/nlp_pipeline.py:16-35, 58-97`<br>`backend-server/app/schemas/assignment.py:42`<br>`admin-portal/pages/2_Co_Grading.py:24-39` | **Chưa chặn bài nộp rỗng/chỉ khoảng trắng/emoji/quá dài.** `SubmissionCreate.student_answer` chỉ đặt `min_length=1` (chấp nhận `"   "` hoặc `"😀😀😀"` hoặc chuỗi 10MB). Trên `RealNLPGrader`, bài viết 10MB làm nghẽn LanguageTool & SentenceTransformer gây treo worker/OOM; bài chỉ gồm tiếng Việt/emoji cho `word_count = 0` nhưng vẫn được chấm điểm `length_score = 0` + `semantic_score` sai lệch. | Thêm validator `student_answer.strip() != ""` và `max_length=15000` trong `SubmissionCreate` & `BatchSyncSubmissionItem`; trả điểm `0.0` kèm ghi chú rõ ràng khi `word_count == 0` ở kỹ năng Writing. |
| `QA-019` | **[P1 - High]** | `backend-server/app/api/v1/admin.py:194-212`<br>`backend-server/app/schemas/auth.py:130-134`<br>`backend-server/app/services/placement_service.py:665-670` | **Lệch & thiếu kiểm soát dữ liệu khi Admin cập nhật `current_level` hoặc tự khóa chính mình.** `UserAdminUpdateRequest.current_level` không validate thuộc tập CEFR (`A1`..`C2`), chấp nhận chuỗi rác như `"XYZ"` khiến frontend/ranking sai. `update_user_admin()` cũng không chặn Admin tự đặt `is_active = False` hoặc hạ quyền `role` của chính mình (khóa mất quyền quản trị hệ thống). | Validate `current_level` thuộc `CEFR_ORDER` trong `update_user_admin` (hoặc schema) và chặn `user_id == current_user.user_id` khi tắt `is_active` hoặc đổi `role`. |
| `QA-020` | **[P1 - High]** | `docker-compose.yml:114-129`<br>`tunnel/entrypoint.sh:1-82`<br>`.github/workflows/release-apk.yml:12, 51` | **Phụ thuộc cứng vào `localtunnel` (`loca.lt`) công cộng dễ chết/bị chiếm subdomain khi demo.** Demo trên mạng 4G/Wi-Fi trường dựa vào subdomain miễn phí `efe-dnc-api-2026.loca.lt`. Nếu `localtunnel` gián đoạn hoặc có người chiếm subdomain, healthcheck Docker fail liên tục và APK release mất kết nối. | Chuẩn bị phương án dự phòng LAN IP trực tiếp hoặc Cloudflare Tunnel ổn định trong kịch bản demo và tài liệu `sync_public_tunnel.ps1`. |
| `QA-021` | **[P1 - High]** | `backend-server/app/api/v1/speech_ws.py:171-185`<br>`backend-server/app/services/fsrs_service.py:124-136` | **Speech WebSocket flashcard gửi điểm `0.0` (im lặng) vẫn tự động ghi nhận FSRS `rating=1 (AGAIN)`.** Khi người dùng vô tình chạm mic im lặng hoặc micro bị rè, `speech_assess_ws()` vẫn gọi `record_review(..., rating=1)` và hạ Stability của thẻ dù không phát hiện giọng nói. | Chỉ gọi `record_review()` khi `result.overall > 0` và `result.transcript.strip() != ""` (hoặc `result.phonemes` không rỗng). |
| `QA-022` | **[P1 - High]** | `android-client/.../data/remote/AuthInterceptor.kt:45-70`<br>`android-client/.../presentation/auth/AuthViewModel.kt:212-227` | **Race condition hồi sinh JWT sau khi Đăng xuất chủ động.** Khi người dùng bấm Đăng xuất đúng lúc 1 request cũ nhận 401 và đang chạy `attemptSilentRelogin()` trong `AuthInterceptor`, thread đó có thể hoàn tất và gọi `tokenStore.saveAuth(...)` **sau khi** `authRepository.logout()` đã gọi `tokenStore.clear()` → token cũ bị lưu lại âm thầm dù UI đã quay về màn hình Login. | Dùng cờ/generation counter (`sessionVersion`) tăng mỗi khi `logout()` hoặc `saveAuth()` được gọi; trong `attemptSilentRelogin()`, nếu `sessionVersion` đã thay đổi trước khi ghi token thì hủy ghi. |
| `QA-023` | **[P1 - High]** | `android-client/.../data/remote/ApiService.kt:94-99`<br>`admin-portal/pages/1_Assignments.py:211-238`<br>`android-client/.../presentation/admin/AdminDashboardScreen.kt:1123-1166` | **Lệch chức năng CRUD giữa Backend và Client: thiếu Sửa `LearningItem`.** Backend có sẵn `PUT /api/v1/admin/learning-items/{item_id}` (`admin.py:48-65`), nhưng cả `ApiService.kt` (Android Admin), `AdminDashboardScreen.kt`, và `admin-portal/pages/1_Assignments.py` (tab Học liệu IPA) đều chỉ có Thêm/Xóa, không có nút/form Chỉnh sửa. | Bổ sung `updateAdminLearningItem` trong `ApiService.kt`/`AdminRepositoryImpl.kt` và form chỉnh sửa `LearningItem` trong tab Học liệu IPA của Streamlit & Android Admin. |
| `QA-024` | **[P1 - High]** | `android-client/.../data/repository/AssignmentRepositoryImpl.kt:127-149`<br>`android-client/.../data/repository/StudyRepositoryImpl.kt:117-130` | **Xử lý lỗi `refreshMySubmissions()`/`refreshDailyPlan()` nuốt lỗi silent & ghi đè timestamp/state cục bộ.** Khi `AssignmentsViewModel.submitAnswer()` xong, gọi `refreshSubmissions()` mà không kiểm tra thất bại; trong `AuthRepositoryImpl.logout()`, không hủy các `WorkManager` sync đang chạy (`ailang_offline_sync`) nên worker có thể chạy tiếp với token trống hoặc của user kế tiếp. | Gọi `WorkManager.getInstance(context).cancelUniqueWork("ailang_offline_sync")` cẩn thận hoặc kiểm tra `userId` khớp trước khi đánh dấu/xóa trong `SyncWorker`. |

---

### 3.3. [P2 - Medium] (12 lỗi)

| Mã lỗi | Mức độ | File & Dòng | Mô tả & Cách tái hiện | Đề xuất cách vá tối thiểu |
| :--- | :---: | :--- | :--- | :--- |
| `QA-025` | **[P2 - Medium]** | `admin-portal/pages/4_Users.py:55-70` | **Thiếu chỉnh sửa `current_level` ở trang Quản lý Tài khoản Streamlit.** API `PUT /admin/users/{user_id}` hỗ trợ sửa `role`, `is_active`, `current_level` (Android Admin có đủ 3 trường), nhưng `4_Users.py` chỉ có selectbox `Vai trò` và toggle `Hoạt động`. | Thêm selectbox `CEFR` (`A1`..`C2`) trên từng hàng user và gửi kèm `current_level` trong payload `PUT /admin/users/{user_id}`. |
| `QA-026` | **[P2 - Medium]** | `admin-portal/pages/2_Co_Grading.py:216-237`<br>`admin-portal/pages/1_Assignments.py:124-129` | **Streamlit `st.multiselect` / `st.form` giữ state cũ & thiếu xác nhận trước khi Xóa.** Nút `Xóa` bài tập và học liệu IPA thực thi `DELETE` ngay lập tức chỉ với 1 click (không có bước xác nhận); ngoài ra `st.selectbox` độ khó/loại bài trong `1_Assignments.py` không có template động theo `skill_type` nên dễ nhập sai cấu trúc JSON `reference_answers`. | Thêm bước xác nhận xóa (popover/checkbox confirm) và validate tối thiểu các khóa JSON bắt buộc (`expected_text` cho SPEAKING, `accepted_answers` cho READING/LISTENING). |
| `QA-027` | **[P2 - Medium]** | `backend-server/app/services/co_grading_service.py:72-102` | **Sai ngữ nghĩa metric khi DB chưa có bài duyệt.** Khi `total_approved == 0`, `compute_agreement_analytics()` trả `agreement_rate_percent = 100.0` (không chia cho 0, nhưng hiển thị *"Đạt mục tiêu >= 85%"* màu xanh lá trên dashboard khi thực tế chưa có dữ liệu nào). | Khi `total_approved == 0`, trả `0.0` (hoặc `None` kèm UI hiển thị `"—"` / *"Chưa có dữ liệu"* ở cả Streamlit và Android). |
| `QA-028` | **[P2 - Medium]** | `android-client/.../data/audio/AudioRecorderManager.kt:85-100`<br>`android-client/.../data/audio/PcmAudioPlayer.kt:35-65` | **Chưa xử lý `AudioFocus` và sự kiện rút tai nghe / đổi thiết bị âm thanh.** Khi đang thu âm hoặc phát lại giọng mẫu mà rút tai nghe Bluetooth/3.5mm hoặc có cuộc gọi đến, app không lắng nghe `ACTION_AUDIO_BECOMING_NOISY` / `AudioFocusChangeListener`. | Đăng ký yêu cầu `AudioFocus` ngắn hạn khi phát/thu và dừng phát khi mất focus hoặc nhận broadcast `ACTION_AUDIO_BECOMING_NOISY`. |
| `QA-029` | **[P2 - Medium]** | `backend-server/app/ai/nlp_pipeline.py:42-97`<br>`backend-server/app/core/migrations.py:102-106` | **Thiếu validate regex/tiếng Việt trong Writing & migration startup nuốt lỗi im lặng.** `compute_calibrated_writing_score()` dùng regex `[A-Za-z']+` nên nếu học viên viết tiếng Việt sẽ đếm sai từ và tính điểm ảo. `run_startup_migrations()` bắt `Exception` và chỉ `logger.warning(...)`, khiến server vẫn khởi động bình thường trên schema lỗi. | Phát hiện ký tự ngoài bảng chữ cái Latin trong bài Writing để cảnh báo học viên; ở `run_startup_migrations()`, fail-fast hoặc ghi log `ERROR` rõ khi thiếu cột bắt buộc. |
| `QA-030` | **[P2 - Medium]** | `android-client/.../data/local/TokenStore.kt:132-160`<br>`android-client/.../presentation/auth/LoginScreen.kt:534` | **Mặc định ghép cổng `8000` khi nhập URL HTTP không có cổng & không kiểm tra đường dẫn.** Nếu người dùng nhập reverse proxy `http://api.example.com`, `saveServerBaseUrl()` tự ép thêm `:8000` gây lỗi kết nối. Đồng thời `serverUrl` có placeholder ví dụ IP LAN `192.168.1.15:8000` dễ gây nhầm lẫn. | Chỉ tự ghép `:8000` khi host là IPv4 nội bộ hoặc `localhost`, không ép cổng với tên miền. |
| `QA-031` | **[P2 - Medium]** | `android-client/.../data/repository/AdminRepositoryImpl.kt:405, 417, 452`<br>`android-client/.../data/repository/AssignmentRepositoryImpl.kt:47, 71` | **Lệch an toàn kiểu Enum (có thể crash `IllegalArgumentException`).** Khác với `AuthRepositoryImpl` và `PlacementRepositoryImpl` dùng `runCatching { ...valueOf(...) }.getOrDefault(...)`, các hàm `toDomain()` ở `AdminRepositoryImpl` và `AssignmentRepositoryImpl` gọi trực tiếp `SkillType.valueOf(...)`, `SubmissionStatus.valueOf(...)`, `UserRole.valueOf(...)`. Nếu backend thêm giá trị enum mới hoặc DB có dữ liệu cũ, app sẽ crash. | Bọc toàn bộ `valueOf()` bằng `runCatching { ... }.getOrDefault(...)` đồng bộ giữa các repository. |
| `QA-032` | **[P2 - Medium]** | `android-client/.../data/local/AilangDatabase.kt:33` | **Room bật `fallbackToDestructiveMigration(true)` không kèm Migration.** Khi nâng cấp version CSDL cục bộ ở bản cập nhật APK mới, toàn bộ `review_logs` và `submissions` offline chưa kịp sync sẽ bị xóa sạch mà không có cảnh báo. | Viết `Migration(from, to)` rõ ràng cho mỗi thay đổi schema Room và đặt `exportSchema = true`. |
| `QA-033` | **[P2 - Medium]** | `backend-server/tests/speech_fixture.py:29-33`<br>`backend-server/tests/benchmark_thesis_metrics.py:224`<br>`backend-server/tests/test_real_ai_benchmark.py:34` | **Hardcode đường dẫn `/tmp/...` trong test/benchmark script.** Khi chạy trực tiếp trên Windows (ngoài container Linux), đường dẫn `/tmp/benchmark_speech_en_16k.wav` không hợp lệ/trỏ nhầm gốc ổ đĩa. | Dùng `tempfile.gettempdir()` kết hợp `pathlib.Path` thay cho chuỗi cứng `/tmp/...`. |
| `QA-034` | **[P2 - Medium]** | `backend-server/app/api/v1/auth.py:72-88`<br>`backend-server/app/api/v1/placement.py:39-44`<br>`backend-server/app/services/placement_service.py:482-490` | **Thiếu rate limiting trên `/auth/login`, `/auth/register`, và `placement/submit`.** Cho phép brute-force mật khẩu hoặc spam tạo submission liên tục gây nghẽn hàng đợi Celery và phình DB. | Bổ sung middleware/dependency rate limit nhẹ dựa trên Redis (ví dụ `slowapi` hoặc token bucket theo IP/user) cho các endpoint nhạy cảm. |
| `QA-035` | **[P2 - Medium]** | `.gitignore:1-12` | **`.gitignore` thiếu mẫu chặn file khóa dịch vụ Firebase biến thể.** `git check-ignore -v` xác nhận `backend-server/service-account.json` và `backend-server/firebase-adminsdk.json` **không** được chặn bởi `.gitignore`. | Thêm `*firebase-adminsdk*.json` và `*service-account*.json` vào `.gitignore`. |
| `QA-036` | **[P2 - Medium]** | `backend-server/app/schemas/auth.py:130-134`<br>`backend-server/app/api/v1/assignments.py:20-66`<br>`backend-server/app/api/v1/admin.py:152-186` | **Thiếu phân trang (`limit`/`offset`) ở các endpoint danh sách lớn.** `/learning-items`, `/assignments`, `/submissions/me`, `/admin/submissions`, `/admin/users`, `/admin/placement-results` đều trả về **toàn bộ** bảng không giới hạn → chậm và dễ OOM/timeout khi dữ liệu demo/sản xuất tăng lên. | Thêm query params `limit: int = Query(default=100, ge=1, le=500)` và `offset: int = Query(default=0, ge=0)` cho các endpoint list. |

---

### 3.4. [P3 - Polish] (5 lỗi)

| Mã lỗi | Mức độ | File & Dòng | Mô tả & Cách tái hiện | Đề xuất cách vá tối thiểu |
| :--- | :---: | :--- | :--- | :--- |
| `QA-037` | **[P3 - Polish]** | `android-client/.../presentation/MainNavHost.kt:150-200`<br>`android-client/.../presentation/assignments/AssignmentsScreen.kt:183-196`<br>`android-client/.../presentation/placement/PlacementTestScreen.kt:103-112` | **Thiếu `BackHandler` trên các màn hình con trong Compose.** Khi đang mở chi tiết bài tập (`AssignmentWorkspace`), đang làm bài Placement Test (`PlacementRunner`), hoặc đang mở hồ sơ nhân viên (`showStaffProfile`), bấm nút Back hệ thống thoát thẳng app thay vì quay về danh sách/màn trước đó. | Thêm `BackHandler(enabled = ...) { ... }` tương ứng ở từng màn hình con. |
| `QA-038` | **[P3 - Polish]** | `android-client/.../presentation/assignments/AssignmentsScreen.kt:648-655, 760-765`<br>`android-client/.../presentation/study/DailyStudyScreen.kt:230-260` | **Nguy cơ tràn chữ (overflow) & thiếu trạng thái lỗi/thử lại rõ ràng.** Một số dòng `Text` ghép nhiều `SoftPill` + tiêu đề trong `Row` không đặt `maxLines`/`overflow = TextOverflow.Ellipsis` trên màn hình nhỏ (360dp, cỡ chữ lớn). Màn `DailyStudyScreen` không phân biệt rõ trạng thái *"đang tải lần đầu"* với *"đã hoàn thành buổi hôm nay"* và không hiển thị nút Retry khi lỗi mạng. | Rà soát thêm `maxLines = 1, overflow = TextOverflow.Ellipsis` và phân biệt rõ 3 trạng thái Loading / Empty / Error + nút Thử lại. |
| `QA-039` | **[P3 - Polish]** | `android-client/.../presentation/admin/AdminDashboardScreen.kt:1098-1110` | **Khi mở form sửa bài tập trên Android Admin, ô `refText` bị reset về chuỗi rỗng `""`.** Dòng 1106 gán `refText = ""` khi bấm icon Sửa → nếu admin chỉ muốn đổi tiêu đề/tag và bấm Cập nhật, `buildAssignmentRefMap()` sẽ ghi đè mất `reference_answers`/`expected_text`/`accepted_answers`/`sample_essay` gốc trong DB. | Parse lại giá trị `expected_text` / `accepted_answers[0]` / `topic` từ `asg.referenceAnswersJson` khi mở form sửa (hoặc giữ nguyên các key cũ chưa chỉnh sửa). |
| `QA-040` | **[P3 - Polish]** | `android-client/.../worker/AilangFirebaseMessagingService.kt:50`<br>`android-client/.../worker/StudyReminderWorker.kt:63` | **Notification icon chưa tối ưu & thiếu xử lý permission Android 13+ trên bản debug/test.** `AilangFirebaseMessagingService` dùng icon hệ thống `android.R.drawable.ic_dialog_info`; `StudyReminderWorker` dùng `R.drawable.ic_launcher_foreground` (dễ hiển thị ô trắng đơn sắc trên một số máy Android) và bỏ qua im lặng nếu chưa được cấp `POST_NOTIFICATIONS`. | Tạo vector drawable monochrome chuẩn cho notification icon và kiểm tra trạng thái quyền trước khi gọi `manager.notify()`. |
| `QA-041` | **[P3 - Polish]** | `backend-server/tests/conftest.py:67-70`<br>`admin-portal/pages/3_Analytics.py:38-55` | **Cảnh báo deprecation & nguy cơ hiển thị biểu đồ trống khi `ai_score`/`lecturer_score` có giá trị `None`.** `pytest` ghi nhận `StarletteDeprecationWarning` từ `fastapi.testclient`. Ở `3_Analytics.py`, `raw_df[["ai_score", "lecturer_score"]]` không lọc `dropna()` nên có thể gây cảnh báo hoặc vẽ cột trống nếu DB có bài duyệt thiếu điểm AI. | Lọc `raw_df.dropna(subset=["ai_score", "lecturer_score"])` trước khi vẽ `st.bar_chart()`, và theo dõi nâng cấp `httpx2` khi môi trường test hỗ trợ. |

---

## 4. Khuyến nghị Thứ tự Vá trước Demo

1. **Ưu tiên số 1 (Bảo mật & Không sập hệ thống):** `QA-001` (xóa mật khẩu thật trong `.env.example`), `QA-002` (vá `bcrypt > 72 bytes`), `QA-007` (sập `KeyError: 'user'` Admin Portal), `QA-009` (XSS Admin Portal), `QA-008` (CORS/Redis/Logcat/Backup).
2. **Ưu tiên số 2 (Ổn định Demo Speech AI & Co-Grading):** `QA-003` (giới hạn RAM `stream_state["pcm"]` + timeout WS), `QA-004` (Lock cho Silero VAD/Espeak), `QA-010` (Lifecycle `ON_STOP` & tách `SpeechWebSocketClient`), `QA-011` (Celery fallback & chặn ghi đè `ADMIN_APPROVED`).
3. **Ưu tiên số 3 (Tính toàn vẹn Offline-First & Dữ liệu):** `QA-005` (không mất dữ liệu offline khi logout), `QA-006` (khóa Auto-Discover LAN trên bản release), `QA-012`–`QA-014`, `QA-039` (không làm mất `reference_answers` khi sửa bài tập trên Android Admin).

---

## 5. Kết quả Tái kiểm toán QA (Re-Audit)

- **Ngày hoàn tất:** 26/12/2026
- **Người tái kiểm toán:** `Independent QA Re-Auditor` (chế độ chỉ đọc độc lập)
- **Kết quả cuối cùng:** **`PASS: 41/41 | FAIL: 0/41 | New Defects: 0`**
- **Tổng hợp lỗi tồn đọng:** **`0 P0, 0 P1, 0 P2, 0 P3`**

### 5.1. Vòng 1 → Vòng 2 (Khép kín 3 mục residual & 5 phát hiện mới)
| Mã | Mức độ | Xử lý đã kiểm chứng | Trạng thái |
| :--- | :---: | :--- | :---: |
| `QA-009` | P2 residual | Bọc `html.escape()` cho cả `tier` và `lvl` trong `render_difficulty_pill()` (`admin-portal/pages/1_Assignments.py:26-29`). | **PASS** |
| `QA-015` | P1 | Bổ sung `is_new_state` & `is_latest` trong `record_review()` (`backend-server/app/services/fsrs_service.py:121-180`) để review cũ không ghi đè DSR mới và thẻ mới luôn lưu DSR khởi tạo. Đã thêm `test_qa015_out_of_order_review_preserves_newer_dsr`. | **PASS** |
| `QA-028` | P2 | Thêm `AudioFocusRequest` (`AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE`) và giải phóng an toàn trong `AudioRecorderManager.kt` (truyền `app` từ `MainNavHost.kt`). | **PASS** |
| `ND-001` | P2 | Dùng `AtomicLong playbackGen` trong `PcmAudioPlayer.kt` tránh coroutine cũ bị hủy xóa nhầm focus/receiver/track của lượt phát mới. | **PASS** |
| `ND-002` | P3 | Bắt `IntegrityError` khi 2 request `POST /submissions` trùng `submission_id` chạy đồng thời (`submissions.py:78-98`). | **PASS** |
| `ND-003` | P3 | Truyền `BackgroundTasks` vào `process_batch_sync()` và gọi fallback chấm điểm khi Celery lỗi trong `/sync/batch` (`study.py:85-96`, `sync_service.py:19-28,130-141`). | **PASS** |
| `ND-004` | P3 | Lọc `observeMySubmissions()` theo `tokenStore.getUserId()` (`AssignmentRepositoryImpl.kt:59-83`). | **PASS** |
| `ND-005` | P3 | Cập nhật `test_qa002_password_over_72_bytes_never_500` gửi trực tiếp chuỗi UTF-8 30 ký tự / 90 byte (`"ệ" * 30`) và kiểm tra `422` (`test_qa_regressions.py:57-70`). | **PASS** |

### 5.2. Log Kiểm thử Động Sau Vá lỗi
- **Backend Docker (`ailang-backend`):** `BACKEND_HEALTH=200 {"status":"ok","mock_ai":"false"}`
- **Admin Portal (`ailang-admin-portal`):** `ADMIN_PY_COMPILE=0`, `STREAMLIT_HEALTH=200 ok`
- **Redis (`ailang-redis`):** bind nội bộ `127.0.0.1:6379->6379/tcp` (healthy)
- **`.gitignore` (`git check-ignore -v`):** chặn đủ 6/6 file nhạy cảm (`service-account.json`, `firebase-adminsdk.json`, `.env`, `release-keystore.jks`, `keystore.properties`, `local.properties`)
- **Backend `pytest -m "not real_ai" -v tests`:** **`23 passed, 1 deselected in 14.89s`** (bao gồm toàn bộ 7 test hồi quy trong `tests/test_qa_regressions.py`)
- **Real AI Benchmark (`tests/test_real_ai_benchmark.py`):** **`1 passed in 59.84s`** (`speech_warm=4.153s`, `overall=84.1`, `transcript='I think this weather is wonderful today.'`, `nlp=7.270s`, `score=86.3`)
- **Thesis Metrics Benchmark (`tests/benchmark_thesis_metrics.py`):**
  - REST API Latency (n=30): Mean `5.8 ms` | Median `5.1 ms` | P95 `18.5 ms` — **PASS**
  - Real Speech AI Direct (Warm CPU, n=5): Mean `3.241 s` | Median `3.178 s` | P95 `3.793 s` (`overall=84.1/100`) — **PASS**
  - Celery Writing E2E (n=5): `5/5 AI_PROCESSED`, Mean `2.001 s` | Median `0.775 s` | P95 `6.320 s`, `0/5` errors — **PASS**
  - 3 Concurrent Speech WS (Real WAV): `0/3` errors, scores `[84.4, 84.4, 84.4]`, Mean `9.921 s` | Median `9.918 s` | P95 `11.837 s` (wall `11.853 s`) — **PASS**
  - AI–Lecturer Co-Grading Agreement: **`90.9%`** (`n=11`, `MAE=3.72`) — **PASS**
  - GOP LightGBM Regressor: `LGBMRegressor (trees=217, features=40)` — **LOADED**
- **CSDL PostgreSQL live:** `e2e_left = 0`, `total_submissions = 16`
- **Android Native (`JAVA_HOME=Android Studio jbr`):**
  - `.\gradlew.bat assembleDebug testDebugUnitTest --no-daemon`: **`BUILD SUCCESSFUL in 48s`**
  - `.\gradlew.bat assembleRelease --no-daemon` (gồm `lintVitalRelease`): **`BUILD SUCCESSFUL in 1m 11s`**
  - `apksigner.bat verify --verbose app-release.apk`: **`Verifies`** (`APK Signature Scheme v2: true`, `Number of signers: 1`)

> *Ghi chú hardening tùy chọn (không chặn bàn giao):* đổi mật khẩu DB cục bộ nếu từng lộ trên lịch sử Git cũ; cân nhắc thêm mật khẩu Redis hoặc HTTPS-only manifest cho bản production thực thụ; theo dõi nâng cấp `httpx2` khi môi trường test hỗ trợ để xóa `StarletteDeprecationWarning`.
