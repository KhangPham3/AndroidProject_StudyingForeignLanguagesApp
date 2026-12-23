# Thiết kế Giao diện, App Icon & Mockup — English For Everyone

Tài liệu tổng hợp bộ nhận diện, Adaptive App Icon Android, nâng cấp chuyển cảnh/animation trong Jetpack Compose và file Mockup trưng bày sản phẩm cho **English For Everyone** (*Hệ thống Học Ngoại ngữ Cá nhân hóa Tích hợp AI*).

---

## 1. Tài nguyên Icon & Product Showcase Mockup

- **App Icon Vector (SVG 512×512 — kéo thẳng vào Canva / Figma / slide báo cáo):**  
  `docs/mockup/app_icon_english_for_everyone.svg`
- **Product Showcase Mockup 16:9 (HTML + inline SVG tự chứa — mở trực tiếp bằng Chrome/Edge để xem hoặc in PDF / chụp ảnh 1440×810 đưa vào báo cáo):**  
  `docs/mockup/EnglishForEveryone_Mockup.html`
- **Adaptive App Icon thật đã tích hợp vào APK Android:**
  - Nền gradient chéo Cobalt Deep → Cobalt → Sky Blue + ánh sáng mềm: `android-client/app/src/main/res/drawable/ic_launcher_background.xml`
  - Tiền cảnh bong bóng hội thoại trắng + 5 thanh sóng âm + sao AI Amber `#F59E0B`: `android-client/app/src/main/res/drawable/ic_launcher_foreground.xml`
  - Cấu hình Adaptive Icon (Android 8+ & Monochrome): `android-client/app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml`, `ic_launcher_round.xml`
  - Khai báo Manifest: `android-client/app/src/main/AndroidManifest.xml` (`android:icon` và `android:roundIcon`)

> [!NOTE]
> **Về Canva MCP:** Tài khoản Canva hiện tại kết nối thành công nhưng quản trị viên Canva Team đã tắt công cụ tạo thiết kế tự động (`create-design: Your team admin has disabled this tool`). Hai file vector chuẩn (`app_icon_english_for_everyone.svg` và `EnglishForEveryone_Mockup.html`) được xuất sẵn để bạn có thể dùng ngay trong báo cáo hoặc kéo thả trực tiếp file `.svg` vào Canva để chỉnh sửa thủ công nếu muốn.

---

## 2. Hệ thống Màu sắc (*Airy Pearl & Cobalt*)

| Vai trò | Tên token (`AilangPalette`) | Mã màu Hex | Ứng dụng |
| :--- | :--- | :---: | :--- |
| Nền tổng thể | `PearlCanvas` | `#F5F7FB` | Nền toàn màn hình dịu mắt |
| Thẻ nổi | `PureWhite` | `#FFFFFF` | Card nội dung, TopAppBar, BottomBar |
| Xanh dương chủ đạo | `Cobalt` / `CobaltDeep` | `#2563EB` / `#1D4ED8` | Nút chính, tab đang chọn, icon app |
| Xanh trời phụ trợ | `SkyBlue` / `SkyInk` | `#0EA5E9` / `#0369A1` | Gradient nút/logo, phiên âm IPA |
| Xanh ngọc (Đạt / Đọc) | `Mint` / `Teal` | `#10B981` / `#0D9488` | Phát âm chuẩn, điểm >= 80, kỹ năng Nghe |
| Chàm (Kỹ năng Đọc) | `Indigo` | `#4F46E5` | Nhấn tách biệt khu vực Reading |
| Vàng hổ phách (Lưu ý / Viết) | `Amber` | `#F59E0B` | Điểm trung bình, cảnh báo sync, Writing |
| San hô (Cần cải thiện) | `Coral` | `#F43F5E` | Âm vị sai, ghi âm đang hoạt động, đăng xuất |

---

## 3. Các nâng cấp Giao diện & Animation trong Android

1. **Chuyển cảnh Đăng nhập / Đăng xuất mượt mà (`MainNavHost.kt`):**
   - `AnimatedContent` điều khiển `RootStage` (`LOGIN` / `LEARNER` / `STAFF`) với `fadeIn + slideInVertically + scaleIn` khi đăng nhập và `fadeOut + slideOutVertically` khi đăng xuất.
   - Hộp thoại `LogoutConfirmDialog` xác nhận an toàn trước khi đăng xuất, giữ dữ liệu ngoại tuyến chưa đồng bộ.
2. **Màn hình Đăng nhập (`LoginScreen.kt`):**
   - Logo `AppBrandBadge` đồng bộ với icon app ngoài launcher, có phản hồi nhấn nảy lò xo (`0.91f`) và giữ thao tác chạm 5 lần để mở cấu hình Server ẩn.
   - Hiệu ứng xuất hiện lần lượt (staggered) cho phần đầu và thẻ biểu mẫu; `ModeSegment` đổi màu mượt (`animateColorAsState`) + nhấn nảy; trượt ngang giữa Đăng nhập ↔ Đăng ký; nút hiện/ẩn mật khẩu; nút gradient `BouncyPrimaryButton`.
3. **Phản hồi tương tác & Phân tách khu vực (`StudioComponents.kt`, `DailyStudyScreen.kt`, `AssignmentsScreen.kt`, `AdminDashboardScreen.kt`):**
   - `SoftCard` có `onClick` tự động nảy mềm (`0.975f`) bằng `Spring.DampingRatioMediumBouncy`.
   - `SectionHeader` + `HorizontalDivider` phân tách rõ từng khối: *Tiến độ FSRS*, *Câu mẫu & Phiên âm IPA*, *Luyện phát âm AI*, *Đánh giá ghi nhớ*, *Đề bài* và *Bài làm của bạn*.
   - Chuyển tab bottom bar (`Learner` & `Admin/Lecturer`), chuyển danh sách bài tập ↔ bài đã nộp, và mở màn hình làm bài đều dùng `AnimatedContent` trượt ngang theo hướng điều hướng.
   - 4 kỹ năng trong màn hình Bài tập dùng 4 cặp màu riêng biệt dễ quét nhanh: Speaking (Cobalt), Listening (Teal), Reading (Indigo), Writing (Amber).
