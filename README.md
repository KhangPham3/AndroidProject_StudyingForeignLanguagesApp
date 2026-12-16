# English For Everyone — Hệ thống Học Ngoại ngữ Cá nhân hóa Tích hợp Trí tuệ Nhân tạo

Đồ án Cơ sở 2 — Khoa CNTT, Trường ĐH Nam Cần Thơ.  
Tài liệu kiến trúc nguồn sự thật duy nhất: [`AGENTS.md`](./AGENTS.md) | Hợp đồng API/WS: [`docs/API_CONTRACT.md`](./docs/API_CONTRACT.md) | Kịch bản E2E: [`docs/E2E_TEST_CHECKLIST.md`](./docs/E2E_TEST_CHECKLIST.md) | Kịch bản Bảo vệ: [`docs/DEMO_DEFENSE_SCRIPT.md`](./docs/DEMO_DEFENSE_SCRIPT.md).

---

## 1. Khởi chạy Toàn Hệ thống bằng Docker Compose

```powershell
Copy-Item .env.example .env
docker compose up -d --build
docker compose ps
```

- **PostgreSQL 16 (3NF + JSONB, 8 bảng):** Host port **`5433:5432`** (tránh đụng PostgreSQL local `5432`). Tự động khởi tạo từ `database/init_database.sql` và dữ liệu mẫu `database/seed_data.sql`.
- **Redis 7:** `localhost:6379` (Broker & Result Backend cho Celery).
- **FastAPI Backend & Swagger UI:** `http://localhost:8000/docs` (Health: `http://localhost:8000/health`).
- **WebSocket Luyện Nói (PCM 16-bit, Mono, 16kHz, 30ms):**
  - Flashcard FSRS: `ws://localhost:8000/ws/v1/speech/assess/{item_id}?token=<JWT>`
  - Speaking Co-Grading: `ws://localhost:8000/ws/v1/speech/assess-assignment/{assignment_id}?token=<JWT>`
- **Streamlit Admin & Co-Grading Portal:** `http://localhost:8501`.

### Tài khoản Demo (Mật khẩu chung khi dev: `Demo@123456`)
| Vai trò | Email | Phạm vi |
| :--- | :--- | :--- |
| `ADMIN` | `admin@dnc.edu.vn` | Toàn quyền Streamlit (bao gồm Quản lý Tài khoản) |
| `LECTURER` | `lecturer@dnc.edu.vn` | Quản lý Bài tập/Học liệu, Chấm song song, Thống kê MAE |
| `LEARNER` | `learner1@dnc.edu.vn`, `learner2@dnc.edu.vn` | Ứng dụng Android Native **English For Everyone** |

---

## 2. Chuyển đổi Chế độ Mock AI ↔ AI Thật
- **Chế độ dev nhanh (`USE_MOCK_AI=true`):** Khởi động tức thì để viết/test logic REST/UI.
- **Chế độ AI thật (`USE_MOCK_AI=false`):**
  1. Đặt `INSTALL_AI_DEPS=true` và `USE_MOCK_AI=false` trong `.env`.
  2. Chạy `ai-notebooks/01_speech_gop.ipynb` trên Google Colab/Kaggle GPU (đủ 5.000 mẫu SpeechOcean762, `PCC >= 0.70`) và đặt `gop_lightgbm_model.pkl` vào `backend-server/models_weights/`.
  3. Rebuild Docker (cache model lưu bền vững trong `hf_cache` và `torch_cache`):
     ```powershell
     docker compose up -d --build backend celery-worker
     ```

---

## 3. Kiểm thử & Benchmark Hiệu năng (Backend)
```powershell
# Unit & E2E Mock AI
backend-server\.venv\Scripts\python.exe -m pytest -m "not real_ai" -v backend-server/tests

# Đo 5 KPI thực tế trong Docker Real AI
docker exec -e USE_MOCK_AI=false ailang-backend python tests/benchmark_thesis_metrics.py
```

---

## 4. Ứng dụng Android Native (`android-client/`) & Android Studio
1. Kiểm tra `android-client/local.properties` trỏ đúng `sdk.dir`.
2. Trên Windows có đường dẫn chứa ký tự tiếng Việt có dấu, tạo ổ đĩa ảo `subst Z: "<đường-dẫn-dự-án>"` và mở **`Z:\android-client`** trong **Android Studio** để dùng Gradle Sync, AVD (`Medium_Phone_API_36.1`) và **App Inspection $\rightarrow$ Database Inspector** (xem trực tiếp 5 bảng SQLite Room).
3. Build Debug / Unit Test / Release APK:
   ```powershell
   $env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
   cd Z:\android-client
   .\gradlew.bat assembleDebug testDebugUnitTest assembleRelease --no-daemon
   ```
4. Khi chạy trên **điện thoại thật qua Wi-Fi LAN**, tại màn hình Login bấm biểu tượng cấu hình góc trên phải (hoặc chạm 3 lần vào biểu tượng ứng dụng) để nhập `<IP_LAN>:8000`.
