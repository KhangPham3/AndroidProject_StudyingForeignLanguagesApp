# Báo Cáo Kiểm Toán QA Toàn Diện & Tự Động Vá Lỗi (Round 2)

- **Dự án:** English For Everyone (`D:\IT\PJ\DoAnCS2\DuAn`)
- **Ngày thực hiện:** 2026-12-31
- **Phạm vi:** Backend FastAPI + AI Services + Celery + Backup/Export + OTP Forgot Password, Android Native (Kotlin/Jetpack Compose), Cổng Web Admin (Streamlit), Hạ tầng Docker & CI/CD.
- **Nguyên tắc an toàn đã tuân thủ:**
  - KHÔNG sửa schema 8 bảng trong `database/init_database.sql`.
  - KHÔNG xóa, tắt hoặc làm yếu test.
  - KHÔNG in/log giá trị `.env`, JWT, mật khẩu, `GMAIL_CLIENT_SECRET`, `GMAIL_REFRESH_TOKEN` hay password hash.
  - KHÔNG sửa/xóa 2 file tài liệu chưa track `EXPORT_01_SRS_AND_ARCHITECTURE.md` và `EXPORT_02_AI_AND_EXPERIMENTS.md`.
  - Chưa commit/push (chờ chủ dự án duyệt).

## Tổng Quan Số Lượng Lỗi

| Mức độ | Phát hiện | Đã tự động vá | Chưa vá / Cần quyết định |
| :--- | :---: | :---: | :---: |
| **[P0 - Blocker]** | 4 | 4 | 0 |
| **[P1 - High]** | 21 | 17 | 4 |
| **[P2 - Medium]** | 19 | 12 | 7 |
| **[P3 - Polish]** | 7 | 3 | 4 |
| **Tổng cộng** | **51** | **36** | **15** |

---

## 1. Bảng lỗi ĐÃ TỰ ĐỘNG VÁ

| Mã lỗi | Mức độ | File & Dòng | Mô tả lỗi | Cách đã vá | Trạng thái Verify |
| :--- | :---: | :--- | :--- | :--- | :---: |
| `QA2-P0-01` | P0 | `backend-server/app/services/auth_service.py` | Race condition (TOCTOU) brute-force OTP khi gửi đồng thời; lỗi hồi sinh TTL khi `remaining_ttl <= 0`; `_redis_init_attempted` bị dính chết không tự kết nối lại Redis. | Thêm `asyncio.Lock` theo email (quản lý qua `WeakKeyDictionary` theo event loop); từ chối và xóa key khi `remaining_ttl <= 0`; sửa `_InMemoryRedisFallback.ttl()` dùng `math.ceil` và trả `-2` khi hết hạn; bổ sung `_safe_redis_call` + tự reconnect Redis mỗi 30 giây. | PASS (`pytest`) |
| `QA2-P0-02` | P0 | `admin-portal/pages/5_Backup_Export.py` | Va chạm `@st.cache_data` theo `token[:16]` giữa các phiên người dùng khác nhau và tự dump toàn bộ DB 5 lần ngay khi mở trang. | Gỡ bỏ `@st.cache_data`; chuyển sang nút sinh file theo yêu cầu và lưu cache theo phiên + `user_id`; đánh version `restore_uploader_version` và reset `confirm_restore_checkbox` sau khi restore. | PASS (`py_compile`) |
| `QA2-P0-03` | P0 | `backend-server/app/api/v1/backup_export.py`; `backend-server/app/services/backup_export_service.py` | Restore JSON chấp nhận `NaN`/`Infinity`; thiếu kiểm tra `math.isfinite()`, định dạng `date` và cấu trúc JSONB; Excel/CSV có nguy cơ formula injection (`=`, `+`, `-`, `@`, `\t`, `\r`). | Thêm `parse_constant=_reject_json_constant` (`400`); kiểm tra `math.isfinite()`, `date.fromisoformat(str(raw_val).strip())`, shape của `fsrs_weights`/`reference_answers`/`ai_feedback`; thêm `_sanitize_spreadsheet_cell()` cho Excel & CSV. | PASS (`pytest`) |
| `QA2-P0-04` | P0 | `docker-compose.yml` | Postgres mở port `5433` trên mọi interface (`0.0.0.0`); `USE_MOCK_AI` mặc định `true`; healthcheck `celery-worker` luôn tự khớp chính nó (tautological). | Bind Postgres về `127.0.0.1:${POSTGRES_HOST_PORT:-5433}:5432`; đổi `USE_MOCK_AI` thành `${USE_MOCK_AI:-false}`; sửa healthcheck `celery-worker` loại trừ `os.getpid()`/`os.getppid()` và kiểm tra tiến trình `celery` + `worker`. | PASS (`docker compose ps`: `healthy`) |
| `QA2-P1-01` | P1 | `backend-server/app/api/v1/auth.py` | Thiếu rate-limit trên `/auth/forgot-password`, `/auth/verify-otp`, `/auth/reset-password`; thiếu kiểm tra tuổi `6..120` khi đăng ký; thiếu bắt `IntegrityError`. | Thêm `rate_limit` (10/60s, 15/60s, 10/60s); kiểm tra `birth_date` tuổi `6..120` (`422`); bắt `IntegrityError` trả `409`. | PASS (`pytest`) |
| `QA2-P1-02` | P1 | `backend-server/app/api/v1/admin.py` | Truyền `null` vào cột `NOT NULL` trong `PUT` gây lỗi `500` và có thể lách kiểm tra tự khóa Admin; thiếu bắt `IntegrityError`. | Chặn tường minh `None` cho cột `NOT NULL` (`422`) tại `update_learning_item`, `update_assignment`, `update_user_admin`; bắt `IntegrityError` trả `409`. | PASS (`pytest`) |
| `QA2-P1-03` | P1 | `backend-server/app/schemas/auth.py` | Cho phép `full_name` chỉ có khoảng trắng hoặc `current_level` ngoài chuẩn CEFR. | Thêm validator chặn `full_name` rỗng/whitespace và validate `current_level` trong `{A1..C2}`. | PASS (`pytest`) |
| `QA2-P1-04` | P1 | `backend-server/app/api/v1/speech_ws.py` | Frame binary lớn có thể đẩy buffer vượt `MAX_PCM_BUFFER_BYTES`; không bắt `(WebSocketDisconnect, RuntimeError)` khi gửi partial và `TypeError` khi parse JWT `sub`. | Cắt slice binary theo `MAX_PCM_BUFFER_BYTES - len(audio_buffer)` và thoát vòng lặp khi đầy; bắt `(WebSocketDisconnect, RuntimeError)` và `TypeError`. | PASS (`pytest`) |
| `QA2-P1-05` | P1 | `backend-server/app/ai/factory.py`; `backend-server/app/ai/nlp_pipeline.py` | Thiếu thread-safety khi lazy-load model AI và gọi `RealNLPGrader.grade()`; lỗi crash khi `accepted_answers` là chuỗi đơn hoặc `min_words`/`max_words` sai kiểu. | Dùng `threading.Lock` + double-checked locking, chỉ gán engine sau khi `.load()` xong, gọi `close()` khi reset; thêm `self._lock` trong `RealNLPGrader.grade()`; chuẩn hóa string `accepted_answers` và `try/except` cho `min_words`/`max_words`. | PASS (`pytest`) |
| `QA2-P1-06` | P1 | `backend-server/app/services/sync_service.py`; `backend-server/app/api/v1/submissions.py`; `backend-server/app/services/co_grading_service.py` | So sánh `datetime` naive vs aware gây `500` trong `/sync/batch`; trùng ID trong response sync; cho phép nộp/duyệt nhầm `PLACEMENT_ASSIGNMENT_ID`. | Thêm `_to_utc()` chuẩn hóa `reviewed_at`/`submitted_at`; loại trùng `synced_log_ids` & `synced_submission_ids`; bỏ qua/chặn `PLACEMENT_ASSIGNMENT_ID` (`400`). | PASS (`pytest`) |
| `QA2-P1-07` | P1 | `backend-server/app/core/deps.py`; `backend-server/app/core/rate_limit.py`; `backend-server/app/services/email_service.py`; `backend-server/app/main.py`; `backend-server/app/workers/celery_app.py` | Thiếu `TypeError` parse JWT `sub`; key rate-limit có thể mất TTL vĩnh viễn; lock Gmail token không gắn theo event loop; CORS wildcard `*` không tắt credentials; Celery thiếu `task_acks_late`. | Bắt `(ValueError, KeyError, TypeError)`; phục hồi TTL nếu `ttl(key) == -1`; chuyển `_token_locks` sang `WeakKeyDictionary`; kiểm tra `"*" in allow_origins` sau split để ép `allow_credentials=False`; bật `task_acks_late=True` & `task_reject_on_worker_lost=True`. | PASS (`pytest`) |
| `QA2-P1-08` | P1 | `admin-portal/api_client.py`; `admin-portal/app.py` | Không kiểm tra URL Backend ở sidebar, không xóa token khi đổi URL, thiếu bắt `InvalidURL`/`ValueError`, thiếu header `Bypass-Tunnel-Reminder`, quên mật khẩu không auto-fill email qua bước 2. | Thêm `validate_api_base_url`, `safe_json`, `extract_api_error`, header `Bypass-Tunnel-Reminder`, bắt `(httpx.RequestError, httpx.InvalidURL, ValueError)`, hiển thị cảnh báo hết phiên, xóa token khi đổi URL và reset trường OTP/password sau khi đặt lại mật khẩu. | PASS (`py_compile`) |
| `QA2-P1-09` | P1 | `admin-portal/pages/1_Assignments.py`; `admin-portal/pages/2_Co_Grading.py` | Gọi `st.stop()` trong tab làm ẩn các tab còn lại; thiếu kiểm tra kiểu `dict`/`list` cho JSON; có thể xóa nhầm `recommended_assignment_ids` khi `/assignments` lỗi; lỗi format `None` score. | Thay `st.stop()` bằng `if/elif/else`; kiểm tra `isinstance(ref_dict, dict)` & `isinstance(raw_tags, list)`; `.strip()` và chặn dữ liệu trống; hiển thị `"—"` cho điểm `None`; ẩn/bỏ gửi `recommended_assignment_ids` nếu không tải được `/assignments`; pop state `pl_recs_{id}` trước `st.rerun()`. | PASS (`py_compile`) |
| `QA2-P1-10` | P1 | `android-client/.../data/remote/AuthInterceptor.kt:65` | Dùng `>=` thay vì `==` khi so sánh `currentSessionVersion()`, có thể bắn sai sự kiện hết phiên khi phiên thay đổi đồng thời. | Đổi thành `tokenStore.currentSessionVersion() == versionSnapshot`. | PASS (`assembleDebug` + unit test) |
| `QA2-P1-11` | P1 | `android-client/.../presentation/auth/AuthViewModel.kt` | Race condition giữa `logout()` và `login()` kế tiếp; `cooldownJob` không hủy khi đóng dialog/quay về bước 1; thiếu guard chống double-click khi `forgotLoading`; không xóa mật khẩu đã lưu sau reset. | Lưu `logoutJob` và gọi `logoutJob?.join()` đầu `login()`; hủy `cooldownJob` và reset `forgotCooldownSec = 0` trong `dismissForgotPasswordDialog()`/`backToForgotEmailStep()`/`logout()`; thêm guard `if (_uiState.value.forgotLoading) return`; xóa remembered credentials khi `saved.rememberMe` sau reset thành công. | PASS (`assembleDebug` + unit test) |
| `QA2-P1-12` | P1 | `android-client/.../data/repository/AuthRepositoryImpl.kt` | Hàng đợi offline được giữ lại sau khi logout nhưng không tự enqueue `SyncWorker` khi đăng nhập lại. | Enqueue `SyncWorker` (`NetworkType.CONNECTED`, `ExistingWorkPolicy.KEEP`, `"ailang_offline_sync"`) ngay sau `tokenStore.saveAuth(...)`. | PASS (`assembleDebug` + unit test) |
| `QA2-P1-13` | P1 | `android-client/.../data/audio/AudioRecorderManager.kt` | Mất Audio Focus (cuộc gọi/app khác) dừng thu âm im lặng mà không báo lỗi cho người dùng. | Thêm `val lostAudioFocus = AtomicBoolean(false)` và gọi `onError("Ghi âm đã dừng do ứng dụng khác sử dụng âm thanh.")` trong `finally` nếu mất focus. | PASS (`assembleDebug` + unit test) |
| `QA2-P1-14` | P1 | `android-client/.../data/remote/SpeechWebSocketClient.kt` | Callback WebSocket cũ hoặc retry chạy trễ sau `close()` có thể ghi đè phiên thu âm mới. | Đánh dấu `@Volatile webSocket`, dùng bộ đếm `AtomicLong` `connectionGen`, lưu & hủy `retryJob` trong `close()`, bỏ qua mọi callback có `myGen != connectionGen.get()`. | PASS (`assembleDebug` + unit test) |
| `QA2-P1-15` | P1 | `android-client/.../presentation/study/DailyStudyScreen.kt`; `android-client/.../presentation/assignments/AssignmentsScreen.kt` | Rời màn hình (dispose Composable) không gọi `stopActiveAudioForBackground()`, nguy cơ rò rỉ micro/WebSocket. | Gọi `viewModel.stopActiveAudioForBackground()` trong `DisposableEffect.onDispose`. | PASS (`assembleDebug` + unit test) |
| `QA2-P1-16` | P1 | `android-client/.../presentation/study/StudyViewModel.kt`; `android-client/.../presentation/assignments/AssignmentsViewModel.kt` | Đổi tier/thẻ/bài tập không dừng phiên ghi âm/WS đang chờ; thiếu re-entry guard; không đóng socket trong `onError`. | Gọi `stopActiveAudioForBackground()` trong `selectTier()`/`rateCurrentCard()`/`selectAssignment()`; thêm guard chặn bấm đúp khi đang ghi âm hoặc chờ kết quả; đóng `speechWebSocketClient.close()` trong `onError`. | PASS (`assembleDebug` + unit test) |
| `QA2-P1-17` | P1 | `android-client/.../data/local/Daos.kt`; `StudyRepositoryImpl.kt`; `AssignmentRepositoryImpl.kt` | Đếm bản ghi chưa đồng bộ không lọc theo `userId`; `observeMySubmissions()` đánh mất cờ `isSynced`; lưu nháp offline ngay cả khi Backend trả lỗi `4xx` (tạo retry lỗi vĩnh viễn). | Thêm `observePendingSubmissionCountForUser(userId)`; lọc theo `tokenStore.getUserId()` ở cả 2 repository; truyền `isSynced = it.isSynced`; chỉ fallback offline khi `IOException` / `5xx` / `429`, báo lỗi trực tiếp cho `4xx`. | PASS (`assembleDebug` + unit test) |
| `QA2-P2-01` | P2 | `admin-portal/pages/3_Analytics.py`; `admin-portal/pages/4_Users.py` | Thiếu hiển thị lỗi khi API fail; `clear_on_submit=True` làm mất dữ liệu khi lỗi; không cập nhật `st.session_state["user"]` khi Admin tự sửa; còn sót password input sau khi cập nhật. | Dùng `safe_json`/`extract_api_error`, báo lỗi rõ; đổi `clear_on_submit=False` ở form tạo user; xóa `pw_{user_id}` và cập nhật session user sau khi tự chỉnh sửa. | PASS (`py_compile`) |
| `QA2-P2-02` | P2 | `backend-server/app/services/co_grading_service.py` | Tính sai `inter_rater_agreement` khi `ai_score is None`; gọi FCM đồng bộ chặn event loop. | Giữ `inter_rater_agreement = None` khi `ai_score is None`; bọc `send_grade_approved_notification` bằng `asyncio.to_thread`. | PASS (`pytest`) |
| `QA2-P2-03` | P2 | `backend-server/app/services/backup_export_service.py` | Lỗi `422` khi restore trả nguyên message ngoại lệ nội bộ cho client. | Làm sạch thông báo trả về HTTP `422` và chỉ ghi chi tiết lỗi vào server log. | PASS (`pytest`) |
| `QA2-P2-04` | P2 | `.gitignore`; `.github/workflows/ci.yml` | `.gitignore` thiếu chặn `*.key`, `*.p8`, file backup/report xuất local; CI thiếu `py_compile` cho `pages/5_Backup_Export.py`. | Bổ sung các pattern vào `.gitignore` và thêm `pages/5_Backup_Export.py` vào bước `py_compile` của CI. | PASS (`git diff`) |
| `QA2-P2-05` | P2 | `android-client/.../data/audio/AmericanTtsManager.kt` | Đọc biến cục bộ `engine` bên trong `OnInitListener` trước khi chắc chắn hoàn tất gán. | Chuyển `tts` sang `@Volatile` và gọi `tts?.setLanguage(Locale.US)` trong callback. | PASS (`assembleDebug` + unit test) |
| `QA2-P2-06` | P2 | `android-client/.../presentation/auth/LoginScreen.kt`; `ProfileScreen.kt`; `AdminDashboardScreen.kt` | Viết hoa trực tiếp trong `onValueChange` làm lệch con trỏ khi gõ tiếng Việt/Telex. | Gỡ `capitalizeWordStartsWhileTyping` khỏi `onValueChange`, giữ `KeyboardCapitalization.Words` và chuẩn hóa bằng `capitalizeEachWord` khi submit. | PASS (`assembleDebug` + unit test) |
| `QA2-P2-07` | P2 | `android-client/.../presentation/auth/LoginScreen.kt` | Các ô `otpInput`/`newPassword`/`confirmPassword` không xóa khi đổi email/bước hoặc resend; có thể nhấn Back thoát giữa lúc gửi request quên mật khẩu. | Key state theo `(email, step)`, xóa `otpInput` khi `cooldownSeconds == 30`, và khóa `BackHandler(enabled = uiState.showForgotFlow && !uiState.forgotLoading)`. | PASS (`assembleDebug` + unit test) |
| `QA2-P2-08` | P2 | `android-client/.../presentation/profile/ProfileScreen.kt`; `ProfileViewModel.kt` | Ép mặc định `gender`/`occupation` thành `MALE`/`STUDENT`; nút `"Lưu hồ sơ"` bấm được khi `user == null`; gọi thừa `fetchRecommendations()` cho `ADMIN`/`LECTURER`; `ThemeMode` chips dùng `Row` dễ tràn chữ. | Giữ `gender`/`occupation` nullable; disable `"Lưu hồ sơ"` khi `user == null || isSaving`; bỏ qua `fetchRecommendations()` với `ADMIN`/`LECTURER`; chuyển `ThemeMode` chips sang `FlowRow`. | PASS (`assembleDebug` + unit test) |
| `QA2-P2-09` | P2 | `android-client/.../presentation/MainNavHost.kt`; `AssignmentsScreen.kt` | Mất trạng thái tab/`showStaffProfile`/`answerText` khi xoay màn hình; tiêu đề TopAppBar Learner thiếu chống tràn chữ. | Dùng `rememberSaveable` cho `selectedTab`, `showStaffProfile`, `answerText`; thêm `maxLines = 1, overflow = TextOverflow.Ellipsis` cho title & subtitle TopAppBar. | PASS (`assembleDebug` + unit test) |
| `QA2-P2-10` | P2 | `android-client/.../presentation/admin/AdminDashboardScreen.kt`; `AdminViewModel.kt` | Thiếu validate `username` regex, `email`, `birthDate` (`YYYY-MM-DD`, tuổi `6..120`) và `password` trong dialog/`updateUser()`; thiếu khóa nút/Switch khi `isLoading` và guard chống double-click. | Thêm validate đầy đủ tại dialog + `AdminViewModel.updateUser()`; truyền `isMutating = uiState.isLoading` vô hiệu hóa nút Sửa/Xóa/Switch; thêm guard `if (_uiState.value.isLoading) return`. | PASS (`assembleDebug` + unit test) |
| `QA2-P2-11` | P2 | `android-client/.../presentation/admin/AdminDashboardScreen.kt` | Xóa bài tập / thẻ IPA không có hộp thoại xác nhận; thiếu thẻ empty-state ở `ContentTab` và `UsersTab`. | Thêm `AlertDialog` xác nhận xóa cho cả Assignment và LearningItem; bổ sung empty-state card khi danh sách trống. | PASS (`assembleDebug` + unit test) |
| `QA2-P2-12` | P2 | `android-client/.../presentation/placement/PlacementTestScreen.kt`; `PlacementViewModel.kt` | Thiếu guard chống bấm đúp `startTest()`/`submitTest()`, cho phép Back khi đang nộp, pill metadata trong `Row` dễ tràn màn hẹp. | Thêm guard in-flight trong `PlacementViewModel`; khóa nút & `BackHandler` khi `isSubmitting`/`isLoading`; chuyển metadata pills sang `FlowRow`. | PASS (`assembleDebug` + unit test) |
| `QA2-P3-01` | P3 | `android-client/.../data/audio/UiSoundManager.kt` | Fallback `AudioTrack` không giới hạn số luồng phát đồng thời. | Thêm `Semaphore(2)` với `tryAcquire()` và `release()` trong `finally`. | PASS (`assembleDebug` + unit test) |
| `QA2-P3-02` | P3 | `android-client/.../presentation/assignments/AssignmentsScreen.kt` | Có 2 `BackHandler` trùng lặp lồng trong `AnimatedContent`. | Gỡ `BackHandler` trùng bên trong. | PASS (`assembleDebug` + unit test) |
| `QA2-P3-03` | P3 | `backend-server/tests/test_qa_regressions.py` | Chưa có bài test hồi quy cho các lỗ hổng bảo mật & edge-case Backend vòng 2. | Thêm `test_qa_audit_round2_backend_security_and_edge_cases` gồm 8 assertion (`PUT null` 422, `birth_date` 422, mixed naive/aware `/sync/batch` + dedup, placement submission 400, CSV formula neutralization, restore `NaN` & JSONB sai kiểu, OTP TTL=0 không hồi sinh, RapidFuzz string & rubric sai kiểu). | PASS (`pytest`) |

---

## 2. Bảng lỗi CHƯA VÁ / CẦN NGƯỜI DÙNG QUYẾT ĐỊNH

| Mã lỗi | Mức độ | File & Dòng | Lý do chưa tự vá | Đề xuất xử lý |
| :--- | :---: | :--- | :--- | :--- |
| `QA2-DEC-01` | P1 | `backend-server/app/services/email_service.py:130-135` | In OTP ra log console khi thiếu biến `GMAIL_*` là fallback phục vụ test local/CI không có OAuth Gmail. | Chặn sau cờ môi trường `DEBUG_LOG_OTP=true` (mặc định `false` khi chạy production/demo). |
| `QA2-DEC-02` | P1 | `backend-server/app/api/v1/speech_ws.py:140, 239` | JWT truyền qua query param `?token=` dễ lộ trong proxy/access log, nhưng đổi giao thức sẽ phá vỡ contract hiện tại với Android client. | Phối hợp đổi cả Backend + Android sang header `Authorization: Bearer ...` hoặc ticket WS dùng một lần. |
| `QA2-DEC-03` | P1 | `docker-compose.yml:120, 131`; `tunnel/entrypoint.sh` | Subdomain công khai cố định `localtunnel` (`efe-dnc-api-2026.loca.lt`) dễ bị chiếm/giả mạo; hiện container `ailang-tunnel` cũng đang ở trạng thái **`unhealthy`**. | Chuyển sang Cloudflare Named Tunnel có token xác thực hoặc reverse proxy HTTPS thật. |
| `QA2-DEC-04` | P1 | `backend-server/app/core/config.py:27` | Giá trị mặc định `JWT_SECRET_KEY` cho môi trường dev vẫn nằm trong code; đổi ép buộc có thể làm lỗi môi trường CI/test nếu chưa cấu hình env. | Thêm kiểm tra fail-fast khi khởi động nếu `USE_MOCK_AI=false` và `JWT_SECRET_KEY` còn là giá trị mặc định. |
| `QA2-DEC-05` | P2 | `backend-server/app/core/rate_limit.py:82` | Khi chạy qua tunnel, mọi user dùng chung `request.client.host`; không thể tin mù `X-Forwarded-For` nếu chưa xác định trusted proxy subnet. | Cấu hình danh sách trusted proxy CIDR trước khi đọc `X-Forwarded-For`. |
| `QA2-DEC-06` | P2 | `backend-server/app/services/backup_export_service.py` | Hiện cho phép restore JSON không có `ADMIN` active (giữ linh hoạt cho test) và `report_type=all` bản CSV chỉ xuất submissions. | Chủ dự án xác nhận có bắt buộc `>= 1` active `ADMIN` khi restore và có cần tách/gộp CSV learner hay không. |
| `QA2-DEC-07` | P2 | `backend-server/app/api/v1/auth.py:124-135` | Trả `404`/`403` trên `/auth/forgot-password` làm lộ email có tồn tại (email enumeration), nhưng đây là UX do chủ dự án chủ động yêu cầu ở lượt trước (*"kiểm tra trực tiếp tại giai đoạn 1"*). | Giữ nguyên nếu ưu tiên UX demo nội bộ; chuyển về trả `200` đồng nhất nếu triển khai public Internet. |
| `QA2-DEC-08` | P2 | `backend-server/app/api/v1/speech_ws.py:296-346` | Audio im lặng hoàn toàn ở bài Speaking vẫn tạo bản ghi submission `0.0` điểm trong hàng đợi Co-Grading. | Xác nhận nghiệp vụ: giữ bản ghi `0.0` để giảng viên thấy hay từ chối lưu và yêu cầu học viên nói lại. |
| `QA2-DEC-09` | P2 | `backend-server/app/workers/tasks.py`; `database/init_database.sql` | `submission_status_enum` không có trạng thái `FAILED` (không thể tự thêm vì ràng buộc không sửa schema 8 bảng). | Nếu mở rộng sau đồ án, thêm migration `ALTER TYPE submission_status_enum ADD VALUE 'FAILED'`. |
| `QA2-DEC-10` | P2 | `backend-server/app/api/v1/admin.py` | Chưa khóa enum allowlist cho `gender` / quy tắc `target_level` ở API admin (quyết định nghiệp vụ). | Thống nhất tập giá trị chuẩn (`MALE`/`FEMALE`/`OTHER`) trước khi ép cứng ở API. |
| `QA2-DEC-11` | P2 | `backend-server/app/ai/fsrs_engine.py:79` | Công thức `retrievability` sau khi ôn tập (`compute_retrievability(elapsed_days, new_s)` vs `0.0`) ảnh hưởng số liệu mô hình AI. | Xác nhận quy ước toán học FSRS trước khi chỉnh thuật toán AI. |
| `QA2-DEC-12` | P3 | `backend-server/Dockerfile`; `admin-portal/Dockerfile` | Container đang chạy user `root` và chưa có `.dockerignore` (tránh thay đổi rủi ro ngay trước demo). | Tối ưu sau bảo vệ: tạo user non-root và thêm `.dockerignore`. |
| `QA2-DEC-13` | P3 | `backend-server/app/services/backup_export_service.py`; `assignments.py` | Export JSON nạp toàn bộ DB vào RAM và lọc assignments trong bộ nhớ (đáp ứng tốt quy mô đồ án). | Chỉ cần chuyển sang streaming/SQL filter khi dữ liệu tăng lớn. |
| `QA2-DEC-14` | P3 | `docker-compose.yml` | Có thể tinh chỉnh thêm `depends_on: condition: service_healthy` cho `admin-portal`/`tunnel` và `start_period` cho `backend`. | Bổ sung nếu muốn tối ưu thứ tự khởi động compose. |
| `QA2-DEC-15` | P3 | `backend-server/app/schemas/speech.py:26-32`; `backend-server/app/api/v1/backup_export.py:91` | `SpeechFinalResultOut` chưa liệt kê `transcript`/`feedback_note`/`submission_id`; `pytest` hiện 5 `StarletteDeprecationWarning` (`HTTP_422_UNPROCESSABLE_ENTITY` → `HTTP_422_UNPROCESSABLE_CONTENT`). | Dọn dẹp nhẹ ở đợt refactor/bảo trì kế tiếp. |

---

## 3. So Sánh Kiểm Thử Động (Trước vs Sau khi vá)

### 3.1. Backend `pytest` (`docker exec ailang-backend pytest -m "not real_ai" -v tests`)

- **Trước khi vá (Baseline):**
  `31 passed, 1 deselected, 1 warning in 25.69s`
- **Sau khi vá (Re-Verification):**
  ```text
  collected 33 items / 1 deselected / 32 selected
  ...
  tests/test_qa_regressions.py::test_full_name_capitalization_and_admin_only_edit PASSED [ 93%]
  tests/test_qa_regressions.py::test_admin_create_and_edit_staff_accounts PASSED [ 96%]
  tests/test_qa_regressions.py::test_qa_audit_round2_backend_security_and_edge_cases PASSED [100%]
  ================ 32 passed, 1 deselected, 5 warnings in 28.99s =================
  ```
  *(5 cảnh báo đều là `StarletteDeprecationWarning: 'HTTP_422_UNPROCESSABLE_ENTITY' is deprecated. Use 'HTTP_422_UNPROCESSABLE_CONTENT' instead.`)*

### 3.2. Streamlit Admin Portal (`py_compile`) & Docker Health

- **Trước khi vá:** `STREAMLIT_PY_COMPILE_OK`
- **Sau khi vá:**
  ```text
  STREAMLIT_PY_COMPILE_OK
  NAME                   IMAGE                COMMAND                  SERVICE         CREATED          STATUS                      PORTS
  ailang-admin-portal    duan-admin-portal    "streamlit run app.p…"   admin-portal    33 seconds ago   Up 25 seconds (healthy)     0.0.0.0:8501->8501/tcp, [::]:8501->8501/tcp
  ailang-backend         duan-backend         "uvicorn app.main:ap…"   backend         37 seconds ago   Up 26 seconds (healthy)     0.0.0.0:8000->8000/tcp, [::]:8000->8000/tcp
  ailang-celery-worker   duan-celery-worker   "celery -A app.worke…"   celery-worker   37 seconds ago   Up 25 seconds (healthy)     8000/tcp
  ailang-postgres        postgres:16-alpine   "docker-entrypoint.s…"   postgres        38 seconds ago   Up 31 seconds (healthy)     127.0.0.1:5433->5432/tcp
  ailang-redis           redis:7-alpine       "docker-entrypoint.s…"   redis           5 days ago       Up 23 minutes (healthy)     127.0.0.1:6379->6379/tcp
  ailang-tunnel          duan-tunnel          "/entrypoint.sh"         tunnel          15 hours ago     Up 23 minutes (unhealthy)
  ```

### 3.3. Android Gradle (`.\gradlew.bat assembleDebug testDebugUnitTest --console=plain`)

- **Trước khi vá:** `testDebugUnitTest` → `BUILD SUCCESSFUL in 21s`
- **Sau khi vá:**
  - Lần 1 phát hiện lỗi biên dịch nhỏ (`@Volatile` gắn trên biến cục bộ trong `AudioRecorderManager.kt:86`), đã sửa ngay sang `AtomicBoolean(false)`.
  - Lần 2:
    ```text
    > Task :app:assembleDebug
    > Task :app:testDebugUnitTest

    BUILD SUCCESSFUL in 1m 16s
    46 actionable tasks: 11 executed, 35 up-to-date
    ```

### 3.4. Danh sách file đã thay đổi (`git diff --stat`)

```text
 .github/workflows/ci.yml                           |   2 +-
 .gitignore                                         |   7 +
 admin-portal/api_client.py                         |  46 +++-
 admin-portal/app.py                                |  98 +++++---
 admin-portal/pages/1_Assignments.py                | 211 +++++++++--------
 admin-portal/pages/2_Co_Grading.py                 | 251 +++++++++++----------
 admin-portal/pages/3_Analytics.py                  |  11 +-
 admin-portal/pages/4_Users.py                      |  25 +-
 admin-portal/pages/5_Backup_Export.py              | 206 +++++++++--------
 .../dnc/ailang/data/audio/AmericanTtsManager.kt    |   6 +-
 .../dnc/ailang/data/audio/AudioRecorderManager.kt  |   7 +-
 .../com/dnc/ailang/data/audio/UiSoundManager.kt    |  93 ++++----
 .../main/java/com/dnc/ailang/data/local/Daos.kt    |   3 +
 .../com/dnc/ailang/data/remote/AuthInterceptor.kt  |   2 +-
 .../ailang/data/remote/SpeechWebSocketClient.kt    |  26 ++-
 .../data/repository/AssignmentRepositoryImpl.kt    |  36 ++-
 .../ailang/data/repository/AuthRepositoryImpl.kt   |  18 ++
 .../ailang/data/repository/StudyRepositoryImpl.kt  |  10 +-
 .../com/dnc/ailang/presentation/MainNavHost.kt     |  10 +-
 .../presentation/admin/AdminDashboardScreen.kt     | 174 +++++++++++---
 .../ailang/presentation/admin/AdminViewModel.kt    |  49 +++-
 .../presentation/assignments/AssignmentsScreen.kt  |  14 +-
 .../assignments/AssignmentsViewModel.kt            |  10 +-
 .../dnc/ailang/presentation/auth/AuthViewModel.kt  |  21 +-
 .../dnc/ailang/presentation/auth/LoginScreen.kt    |  16 +-
 .../presentation/placement/PlacementTestScreen.kt  |  18 +-
 .../presentation/placement/PlacementViewModel.kt   |   4 +-
 .../ailang/presentation/profile/ProfileScreen.kt   |  14 +-
 .../presentation/profile/ProfileViewModel.kt       |   7 +-
 .../ailang/presentation/study/DailyStudyScreen.kt  |   5 +-
 .../ailang/presentation/study/StudyViewModel.kt    |   8 +-
 backend-server/app/ai/factory.py                   |  45 ++--
 backend-server/app/ai/nlp_pipeline.py              |  79 ++++---
 backend-server/app/api/v1/admin.py                 |  43 +++-
 backend-server/app/api/v1/auth.py                  |  39 +++-
 backend-server/app/api/v1/backup_export.py         |   8 +-
 backend-server/app/api/v1/speech_ws.py             |  19 +-
 backend-server/app/api/v1/submissions.py           |   6 +
 backend-server/app/core/deps.py                    |   4 +-
 backend-server/app/core/rate_limit.py              |   2 +-
 backend-server/app/main.py                         |   4 +-
 backend-server/app/schemas/auth.py                 |  58 +++++
 backend-server/app/services/auth_service.py        | 209 +++++++++--------
 .../app/services/backup_export_service.py          |  40 +++-
 backend-server/app/services/co_grading_service.py  |  23 +-
 backend-server/app/services/email_service.py       |  16 +-
 backend-server/app/services/sync_service.py        |  38 +++-
 backend-server/app/workers/celery_app.py           |   2 +
 backend-server/tests/test_qa_regressions.py        | 137 +++++++++++
 docker-compose.yml                                 |   8 +-
 50 files changed, 1509 insertions(+), 679 deletions(-)
```
