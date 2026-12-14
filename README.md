# Hệ thống Học Ngoại ngữ Cá nhân hóa Tích hợp Trí tuệ Nhân tạo

Đồ án Cơ sở 2 — Khoa CNTT, Trường ĐH Nam Cần Thơ.  
Tài liệu kiến trúc chuẩn nguồn sự thật duy nhất xem tại [`AGENTS.md`](./AGENTS.md).

## 1. Khởi chạy Toàn Hệ thống bằng Docker Compose
```bash
cp .env.example .env
docker compose up --build -d
```
- **FastAPI Backend & Swagger:** `http://localhost:8000/docs`
- **WebSocket Luyện Nói:** `ws://localhost:8000/ws/v1/speech/assess/{item_id}?token=<JWT>`
- **Streamlit Admin & Co-Grading Portal:** `http://localhost:8501`
- **PostgreSQL 16:** Tự động khởi tạo 8 bảng cốt lõi từ `database/init_database.sql`.

## 2. Phát triển & Kiểm thử Cục bộ (Backend)
```bash
cd backend-server
python -m venv .venv
.venv\Scripts\activate      # Windows
pip install -r requirements.txt
pytest -v
```
> Mặc định `USE_MOCK_AI=true` cho phép phát triển & chạy kiểm thử nhanh không cần GPU hay tải trọng số nặng. Khi triển khai AI thực, đặt `USE_MOCK_AI=false` và cài đặt `requirements-ai.txt`.

## 3. Cổng Quản trị & Chấm Song song (Streamlit)
```bash
cd admin-portal
pip install -r requirements.txt
streamlit run app.py
```

## 4. Ứng dụng Android (Kotlin + Jetpack Compose)
Mở thư mục `android-client/` bằng Android Studio hoặc build từ CLI:
```bash
cd android-client
./gradlew assembleDebug
```
