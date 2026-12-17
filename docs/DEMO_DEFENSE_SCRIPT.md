# Kịch bản Demo 7 Phút & Câu hỏi Phản biện — English For Everyone

---

## Phần A — Kịch bản Trình diễn Trực tiếp (7 Phút)

| Thời lượng | Phân hệ / Công cụ | Thao tác Trình bày | Điểm nhấn Kỹ thuật Cần Nêu |
| :--- | :--- | :--- | :--- |
| **0:00 – 1:00** | Kiến trúc Docker (`docker compose ps`) & Swagger (`/docs`) | Mở terminal kiểm tra 5 container đều `healthy`, `/health` trả `mock_ai: false`. | Toàn bộ 100% mã nguồn mở, chi phí 0 VNĐ; tách tải FastAPI (Speech AI) & Celery Worker (NLP AI); PostgreSQL cổng `5433`. |
| **1:00 – 2:30** | Android (`Luyện tập`) | Chạm nút loa nghe mẫu giọng Mỹ (`1.0x` & `0.75x`), nhấn micro nói câu *"I think this weather is wonderful."* và bấm chấm. | Phát âm mẫu offline bằng `TextToSpeech Locale.US`; thu âm chuẩn **PCM 16-bit, Mono, 16kHz, 30ms (960B)** qua WebSocket; hiển thị vòng điểm + chạm chip IPA xem điểm GOP từng âm vị; tự cập nhật FSRS v6 ($R(t,S) = 0.9^{t/S}$). |
| **2:30 – 4:00** | Android Offline-First + **Android Studio Database Inspector** | Tắt Wi-Fi trên máy/AVD, bấm đánh giá `Good` trên 1 thẻ; mở **Database Inspector** chỉ vào bảng `review_logs` (`isSynced = 0`), rồi bật mạng lại xem `SyncWorker` đẩy lên server. | Kiến trúc CSDL kép PostgreSQL 16 + Room SQLite; đồng bộ hai chiều idempotent qua `WorkManager` (`POST /api/v1/sync/batch`). |
| **4:00 – 5:30** | Android (`Bài tập 4 Kỹ năng`) + Celery | Mở bài **Nghe** phát audio (không lộ đề); nộp bài **Nói** qua WebSocket; nộp bài **Viết** (có 1 lỗi chính tả `teh`) nhận `202 Accepted`. | Chấm bất đồng bộ không nghẽn UI (`202 Accepted`), Celery dùng `all-MiniLM-L6-v2` + `LanguageTool 6.8` trả về `offset` & `length`. |
| **5:30 – 7:00** | Streamlit Admin Portal (`http://localhost:8501`) | Đăng nhập `admin@dnc.edu.vn`, vào **Co Grading** duyệt bài Speaking (hiển thị chip IPA) & bài Writing (highlight lỗi đỏ) $\rightarrow$ sang **Analytics** xem MAE, tỷ lệ đồng thuận & xuất CSV $\rightarrow$ làm mới trên Android xem kết quả cuối. | Human-in-the-Loop Co-Grading tính `inter_rater_agreement = |AI - GV|` giữ chất lượng đánh giá học thuật ($\ge 85\%$ đồng thuận). |

---

## Bảng Tổng hợp Chỉ tiêu Thực nghiệm AI & Hệ thống

| Hạng mục / Mô hình | Tập dữ liệu / Điều kiện Kiểm thử | Chỉ tiêu (`AGENTS.md`) | Kết quả Đo Thực tế | Biểu đồ Minh họa |
| :--- | :--- | :--- | :--- | :--- |
| **Speech GOP + LightGBM (40 đặc trưng CTC/GOP/ASR)** | SpeechOcean762 (`n_train=2.500`, `n_test=2.500`, 5-Fold CV) | `PCC >= 0.70` | **`PCC = 0.7631`** (`Spearman = 0.7416`, `MAE = 7.18`, `RMSE = 10.04`; 5-Fold OOF `PCC = 0.8449`, `217` trees) | [Scatter PCC](./figures/01_speech_pcc_scatter.png), [Top-15 Features](./figures/01_lgbm_feature_importance.png) |
| **FSRS v6 vs SM-2 (DSR 21 trọng số)** | Mô phỏng 100 thẻ hỗn hợp Dễ/TB/Khó trong 90 ngày | Giảm lượt ôn tập dư thừa, giữ recall $\approx 90\%$ | FSRS v6: **`830` lượt / `89.28%` recall** (SM-2: `878` lượt / `84.51%` recall) | [Forgetting Curve](./figures/02_fsrs_forgetting_curve.png), [FSRS vs SM-2](./figures/02_fsrs_vs_sm2_reviews.png) |
| **NLP Co-Grading (`all-MiniLM-L6-v2` + `LanguageTool 6.8`)** | 15 bài Writing A2–C1 đối chiếu điểm Giảng viên | Đồng thuận $\ge 85\%$ | **`93.3%` đồng thuận** ($\le 15$ điểm), `MAE = 7.25`, `Bias = -3.39` | [NLP Co-Grading](./figures/03_nlp_cograding_agreement.png) |
| **Hiệu năng Hệ thống & Co-Grading DB (`ailang-backend`)** | Benchmark nội bộ Real AI + PostgreSQL 16 (`n=12` bài đã duyệt) | REST `< 300 ms`, Speech `< 1.0 s`, Đồng thuận $\ge 85\%$ | REST **`3.3 ms` / `12.4 ms`**; Speech Warm CPU **`0.993 s`**; DB Co-Grading **`91.7%` (`MAE = 3.69`)** | — |

---

## Phần B — 10 Câu hỏi Phản biện & Gợi ý Trả lời Chuẩn

1. **Tại sao dùng cả PostgreSQL và SQLite (Room) thay vì chỉ dùng 1 CSDL?**
   - PostgreSQL 16 (3NF + JSONB) là nguồn dữ liệu chuẩn hóa tập trung trên server cho Co-Grading, FSRS và thống kê Admin; SQLite (Room) lưu cục bộ thẻ học và hàng đợi `review_logs`/`submissions` (`is_synced`) giúp học viên ôn tập không cần Internet và tự đồng bộ idempotent qua `WorkManager` khi có mạng.
2. **Tại sao không dùng lại thuật toán SM-2 cổ điển mà chọn FSRS v6?**
   - FSRS v6 mô hình hóa trí nhớ theo 3 biến trạng thái **DSR** (Difficulty, Stability, Retrievability) với 21 trọng số và hàm quên $R(t,S) = 0.9^{t/S}$, thích ứng chính xác hơn khi người học bỏ quên (lapse) hoặc nhớ tốt, giúp giảm tổng số lượt ôn tập dư thừa mà vẫn giữ xác suất nhớ mục tiêu 90% (xem mô phỏng trong `02_fsrs.ipynb`).
3. **Luồng xử lý âm thanh WebSocket đạt độ trễ thấp bằng cách nào?**
   - Client Android truyền trực tiếp audio thô **PCM 16-bit, Mono, 16kHz** từng frame **30ms (960 bytes)** không qua bước giải mã file nén; Backend load singleton `Silero VAD + Faster-Whisper (int8) + Wav2Vec 2.0 CTC` 1 lần khi khởi động Lifespan + pre-warmup `phonemizer`, đưa tính toán vào `asyncio.to_thread` để không nghẽn event loop.
4. **Tại sao không dùng API OpenAI / Google Speech / Azure Speech cho chính xác cao?**
   - Tuân thủ ràng buộc đề tài **100% mã nguồn mở, chi phí 0 VNĐ**, bảo vệ dữ liệu học tập cục bộ trên hạ tầng tự chủ và chứng minh khả năng triển khai thực tế tại trường đại học không phụ thuộc chi phí token API hàng tháng.
5. **Nếu mô hình AI chấm sai lệch với giảng viên thì xử lý thế nào?**
   - Cơ chế **Co-Grading** tách riêng `ai_score` (trả nhanh cho học viên tham khảo tức thì) và `final_score` (chỉ chốt khi Giảng viên duyệt sang `ADMIN_APPROVED`), đồng thời lưu `inter_rater_agreement = |ai_score - lecturer_score|` để theo dõi **MAE**, **Bias** và cảnh báo bài lệch `> 15 điểm`.
6. **Tại sao bài Writing dùng `all-MiniLM-L6-v2` + `LanguageTool` + Rubric thay vì dùng ngay `DeBERTa` gốc?**
   - Head hồi quy của `DeBERTa-v3-small` chưa fine-tune trên tập bài luận sẽ khởi tạo trọng số ngẫu nhiên; nhóm đã chuẩn hóa pipeline kết hợp **ngữ nghĩa (Cosine Similarity)** + **lỗi ngữ pháp có tọa độ (`offset`/`length`)** + **đa dạng từ vựng & độ dài**, đồng thời vẫn hỗ trợ cờ `ENABLE_DEBERTA_AES` khi nạp checkpoint đã fine-tune.
7. **Cơ chế chống trùng lặp khi Android đồng bộ offline (`WorkManager`) là gì?**
   - Android sinh trước UUID (`log_id`, `submission_id`) cho mỗi hành động offline. Endpoint `POST /api/v1/sync/batch` xử lý **idempotent** theo khóa chính UUID nên dù mạng chập chờn gửi lại nhiều lần vẫn không bị tính trùng điểm hay trùng FSRS review.
8. **Nếu `LanguageTool` kiểm tra chữ `teh` trong bài luận thì highlight trên Streamlit hoạt động ra sao?**
   - Worker lưu danh sách `grammar_issues` chứa `offset`, `length` và `replacements`; Streamlit cắt chính xác từng span ký tự theo `offset:offset+length` để tô màu coral kèm tooltip gợi ý sửa trực tiếp trên bài làm.
9. **Làm sao demo trên điện thoại thật mà không phải sửa code build lại mỗi lần đổi Wi-Fi?**
   - Ứng dụng tích hợp `DynamicBaseUrlInterceptor` đọc cấu hình từ `TokenStore`. Ngay tại màn hình Login chỉ cần bấm nút Cấu hình máy chủ (biểu tượng `Tune`) để đổi IP LAN cho cả REST lẫn WebSocket mà không cần compile lại APK.
10. **Hạn chế hiện tại và hướng phát triển tiếp theo là gì?**
    - Trên CPU không có GPU, Faster-Whisper `small.en` mất ~0.9s cho câu ngắn; nếu mở rộng đa người dùng đồng thời cao cần triển khai GPU (`float16`), mở rộng thêm kho audio bản ngữ thực cho Listening và phân tích tiến trình phát âm dài hạn theo từng âm vị yếu của cá nhân.
