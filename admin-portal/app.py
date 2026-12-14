import streamlit as st

from api_client import DEFAULT_API_BASE, api_request

st.set_page_config(
    page_title="DNC AI Language — Cổng Giảng viên & Quản trị",
    page_icon="🎓",
    layout="wide",
)

st.title("🎓 Cổng Quản trị & Chấm điểm Song song (Co-Grading)")
st.caption("Hệ thống Học Ngoại ngữ Cá nhân hóa Tích hợp Trí tuệ Nhân tạo — ĐH Nam Cần Thơ")

with st.sidebar:
    st.subheader("Cấu hình Kết nối")
    api_url = st.text_input("FastAPI Base URL", value=st.session_state.get("api_base_url", DEFAULT_API_BASE))
    st.session_state["api_base_url"] = api_url

    if st.session_state.get("user"):
        u = st.session_state["user"]
        st.success(f"Đã đăng nhập: **{u['full_name']}** (`{u['role']}`)")
        if st.button("Đăng xuất"):
            st.session_state.pop("access_token", None)
            st.session_state.pop("user", None)
            st.rerun()

if not st.session_state.get("access_token"):
    st.subheader("Đăng nhập Giảng viên / Quản trị viên")
    with st.form("login_form"):
        email = st.text_input("Email")
        password = st.text_input("Mật khẩu", type="password")
        submitted = st.form_submit_button("Đăng nhập")

    if submitted:
        try:
            resp = api_request(
                "POST",
                "/auth/login",
                json={"email": email, "password": password},
                with_auth=False,
            )
            if resp.status_code == 200:
                data = resp.json()
                role = data["user"]["role"]
                if role not in ("LECTURER", "ADMIN"):
                    st.error("Chỉ tài khoản LECTURER hoặc ADMIN được phép truy cập cổng này.")
                else:
                    st.session_state["access_token"] = data["access_token"]
                    st.session_state["user"] = data["user"]
                    st.rerun()
            else:
                st.error(f"Đăng nhập thất bại ({resp.status_code}): {resp.text}")
        except Exception as exc:
            st.error(f"Không thể kết nối Backend API: {exc}")
else:
    user = st.session_state["user"]
    col1, col2, col3 = st.columns(3)
    col1.metric("Vai trò", user["role"])
    col2.metric("Email", user["email"])
    col3.metric("Trạng thái", "Đang hoạt động" if user["is_active"] else "Bị khóa")

    st.info(
        "Chọn các phân hệ ở thanh bên trái:\n"
        "- **1_Assignments**: Quản lý ngân hàng bài tập 4 kỹ năng (Nghe – Nói – Đọc – Viết).\n"
        "- **2_Co_Grading**: Duyệt hàng đợi chấm song song `AI_PROCESSED`.\n"
        "- **3_Analytics**: Theo dõi MAE, độ lệch AI và tỷ lệ đồng thuận (mục tiêu ≥ 85%).\n"
        "- **4_Users**: Quản lý tài khoản & phân quyền (chỉ dành cho `ADMIN`)."
    )
