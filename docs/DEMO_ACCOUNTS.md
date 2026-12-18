# Tài khoản Demo Hệ thống English For Everyone

Tài liệu này tổng hợp các tài khoản mẫu đã được khởi tạo sẵn trong `database/seed_data.sql` và đã xác thực đăng nhập trực tiếp qua API `POST http://localhost:8000/api/v1/auth/login`.

> [!NOTE]
> Đây là các tài khoản dữ liệu mẫu phục vụ phát triển, kiểm thử và bảo vệ Đồ án Cơ sở 2 (môi trường local/dev). Vui lòng đổi mật khẩu nếu triển khai lên môi trường thực tế.

---

## 1. Danh sách Tài khoản Demo (Android & Web Admin Portal)

| Vai trò (`Role`) | Email | Mật khẩu | Họ và tên | Trình độ | Giao diện sau khi đăng nhập |
| :--- | :--- | :--- | :--- | :---: | :--- |
| **ADMIN** | `admin@dnc.edu.vn` | `Demo@123456` | System Administrator | — | **Android:** Mở **Quản trị Hệ thống** (4 tab: *Tổng quan*, *Duyệt điểm*, *Bài tập*, *Tài khoản*)<br>**Streamlit:** Toàn quyền (*Bài tập*, *Chấm song song*, *Thống kê*, *Quản lý tài khoản*) |
| **LECTURER** | `lecturer@dnc.edu.vn` | `Demo@123456` | Dr. Nguyen Minh Chau | — | **Android:** Mở **Cổng Giảng viên** (3 tab: *Tổng quan*, *Duyệt điểm*, *Bài tập*)<br>**Streamlit:** Quản lý *Bài tập*, *Chấm song song* và *Thống kê* |
| **LEARNER** | `learner1@dnc.edu.vn` | `Demo@123456` | Tran Gia Khang | `A2` | **Android:** Mở giao diện học tập (*Luyện tập FSRS + Phát âm IPA*, *Bài tập 4 kỹ năng*) |
| **LEARNER** | `learner2@dnc.edu.vn` | `Demo@123456` | Le Thi Thanh Truc | `B1` | **Android:** Mở giao diện học tập (*Luyện tập FSRS + Phát âm IPA*, *Bài tập 4 kỹ năng*) |

---

## 2. Địa chỉ Truy cập Nhanh (Local Docker)

- **Cổng Web Quản trị & Chấm song song (Streamlit):** `http://localhost:8501`
- **Tài liệu API tương tác (FastAPI Swagger UI):** `http://localhost:8000/docs`
- **Kiểm tra trạng thái Backend (Health Check):** `http://localhost:8000/health`

---

## 3. Thông số Kết nối pgAdmin 4 vào PostgreSQL Docker

PostgreSQL 16 của dự án chạy trong Docker container (`ailang-postgres`) và ánh xạ ra cổng `5433` để tránh trùng với PostgreSQL cài sẵn trên Windows (cổng `5432`).

| Tham số trong pgAdmin 4 | Giá trị |
| :--- | :--- |
| **Host name / address** | `127.0.0.1` |
| **Port** | `5433` |
| **Maintenance database** | `ailang_db` |
| **Username** | `ailang_user` |
| **Password** | Xem giá trị biến `POSTGRES_PASSWORD` trong file `.env` cục bộ |
