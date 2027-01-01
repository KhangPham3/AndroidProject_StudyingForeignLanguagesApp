import streamlit as st

from api_client import extract_api_error, require_lecturer_session, safe_api_request, safe_json
from theme import apply_studio_theme, render_avatar_row

st.set_page_config(page_title="Quản lý Tài khoản", layout="wide")
current_user = require_lecturer_session()

if current_user.get("role") != "ADMIN":
    st.error("Chỉ tài khoản có vai trò ADMIN mới được phép quản lý người dùng.")
    st.stop()

apply_studio_theme("Quản lý Tài khoản & Phân quyền")

CEFR_LEVELS = ["A1", "A2", "B1", "B2", "C1", "C2"]
ROLES = ["LEARNER", "LECTURER", "ADMIN"]
GENDER_OPTIONS = {"": "—", "MALE": "Nam", "FEMALE": "Nữ", "OTHER": "Khác"}
GENDER_KEYS = list(GENDER_OPTIONS.keys())

with st.expander("➕ Thêm tài khoản mới", expanded=False):
    with st.form("admin_create_user_form", clear_on_submit=False):
        r1c1, r1c2 = st.columns(2)
        with r1c1:
            new_full_name = st.text_input("Họ và tên *", placeholder="VD: Nguyễn Minh Anh")
            new_username = st.text_input("Tên đăng nhập *", placeholder="VD: lecturer4")
            new_email = st.text_input("Email *", placeholder="VD: lecturer4@dnc.edu.vn")
        with r1c2:
            new_password = st.text_input("Mật khẩu *", type="password", placeholder="Tối thiểu 6 ký tự")
            new_role = st.selectbox("Vai trò", ROLES, index=1)
            new_level = st.selectbox("Trình độ cao nhất (CEFR)", CEFR_LEVELS, index=5)
        r2c1, r2c2 = st.columns(2)
        with r2c1:
            new_gender = st.selectbox(
                "Giới tính",
                GENDER_KEYS,
                format_func=lambda k: GENDER_OPTIONS[k],
            )
        with r2c2:
            new_active = st.toggle("Kích hoạt tài khoản ngay", value=True)
        create_clicked = st.form_submit_button("Tạo tài khoản", type="primary", use_container_width=True)

    if create_clicked:
        cleaned_name = new_full_name.strip()
        cleaned_username = new_username.strip().lower()
        cleaned_email = new_email.strip().lower()
        if len(cleaned_name) < 2:
            st.error("Họ và tên phải có ít nhất 2 ký tự.")
        elif len(cleaned_username) < 3:
            st.error("Tên đăng nhập phải có ít nhất 3 ký tự.")
        elif "@" not in cleaned_email:
            st.error("Vui lòng nhập email hợp lệ.")
        elif len(new_password) < 6:
            st.error("Mật khẩu phải có ít nhất 6 ký tự.")
        else:
            payload = {
                "full_name": cleaned_name,
                "username": cleaned_username,
                "email": cleaned_email,
                "password": new_password,
                "role": new_role,
                "current_level": new_level,
                "is_active": new_active,
            }
            if new_gender:
                payload["gender"] = new_gender
            created_resp = safe_api_request("POST", "/admin/users", json=payload)
            if created_resp is not None:
                if created_resp.status_code == 201:
                    st.success(f"Đã tạo tài khoản @{cleaned_username} ({new_role}).")
                    st.rerun()
                else:
                    st.error(f"Không thể tạo tài khoản: {extract_api_error(created_resp)}")

resp = safe_api_request("GET", "/admin/users")
if resp is None:
    st.stop()
if resp.status_code != 200:
    st.error(f"Không thể tải danh sách người dùng: {resp.text}")
    st.stop()

users = safe_json(resp, default=None)
if not isinstance(users, list):
    st.error("Phản hồi danh sách người dùng từ máy chủ không hợp lệ.")
    st.stop()
fc1, fc2 = st.columns([2.2, 1.0])
with fc1:
    search_q = st.text_input(
        "Tìm theo tên, @username hoặc email...",
        placeholder="Nhập tên, username hoặc email...",
    ).strip().lower()
with fc2:
    role_filter = st.selectbox("Lọc theo vai trò", ["Tất cả"] + ROLES, index=0)

filtered = [
    u for u in users
    if (role_filter == "Tất cả" or u.get("role") == role_filter)
    and (
        not search_q
        or search_q in u["email"].lower()
        or search_q in u["full_name"].lower()
        or search_q in (u.get("username") or "").lower()
    )
]
st.caption(f"Hiển thị {len(filtered)} / {len(users)} tài khoản")

for u in filtered:
    with st.container(border=True):
        is_staff = u.get("role") in ("ADMIN", "LECTURER")
        c1, c2 = st.columns([3.5, 1.0], vertical_alignment="center")
        with c1:
            meta_parts = []
            if u.get("username"):
                meta_parts.append(f"@{u['username']}")
            meta_parts.append(u["email"])
            if is_staff:
                meta_parts.append(f"Trình độ cao nhất: {u.get('current_level', 'C2')}")
            else:
                if u.get("occupation"):
                    meta_parts.append(u["occupation"])
                if u.get("target_level"):
                    meta_parts.append(f"Mục tiêu {u['target_level']}")
            st.markdown(
                render_avatar_row(u["full_name"], " • ".join(meta_parts), u["role"], u["current_level"]),
                unsafe_allow_html=True,
            )
        with c2:
            status_text = "Hoạt động" if u["is_active"] else "Đã khóa"
            st.caption(f"Trạng thái: **{status_text}**")

        with st.expander("Chỉnh sửa thông tin tài khoản", expanded=False):
            ec1, ec2, ec3 = st.columns(3)
            with ec1:
                edit_name = st.text_input("Họ và tên", value=u["full_name"], key=f"name_{u['user_id']}")
                edit_username = st.text_input(
                    "Tên đăng nhập",
                    value=u.get("username") or "",
                    key=f"username_{u['user_id']}",
                )
            with ec2:
                edit_email = st.text_input("Email", value=u["email"], key=f"email_{u['user_id']}")
                edit_password = st.text_input(
                    "Mật khẩu mới (để trống nếu giữ nguyên)",
                    type="password",
                    key=f"pw_{u['user_id']}",
                )
            with ec3:
                edit_role = st.selectbox(
                    "Vai trò",
                    ROLES,
                    index=ROLES.index(u["role"]),
                    key=f"role_{u['user_id']}",
                )
                cur_lvl = (u.get("current_level") or "A1").upper()
                edit_level = st.selectbox(
                    "Trình độ cao nhất (CEFR)",
                    CEFR_LEVELS,
                    index=CEFR_LEVELS.index(cur_lvl) if cur_lvl in CEFR_LEVELS else 0,
                    key=f"level_{u['user_id']}",
                )
            ec4, ec5, ec6 = st.columns([1.2, 1.2, 1.0], vertical_alignment="center")
            with ec4:
                cur_gender = (u.get("gender") or "").upper()
                edit_gender = st.selectbox(
                    "Giới tính",
                    GENDER_KEYS,
                    index=GENDER_KEYS.index(cur_gender) if cur_gender in GENDER_KEYS else 0,
                    format_func=lambda k: GENDER_OPTIONS[k],
                    key=f"gender_{u['user_id']}",
                )
            with ec5:
                edit_active = st.toggle("Hoạt động", value=u["is_active"], key=f"active_{u['user_id']}")
            with ec6:
                save_clicked = st.button(
                    "Lưu thay đổi",
                    key=f"save_{u['user_id']}",
                    type="primary",
                    use_container_width=True,
                )

            if save_clicked:
                cleaned_name = edit_name.strip()
                cleaned_username = edit_username.strip().lower()
                cleaned_email = edit_email.strip().lower()
                if len(cleaned_name) < 2:
                    st.error("Họ và tên phải có ít nhất 2 ký tự.")
                elif len(cleaned_username) < 3:
                    st.error("Tên đăng nhập phải có ít nhất 3 ký tự.")
                elif "@" not in cleaned_email:
                    st.error("Email không hợp lệ.")
                elif edit_password and len(edit_password) < 6:
                    st.error("Mật khẩu mới phải có ít nhất 6 ký tự.")
                else:
                    upd_payload = {
                        "full_name": cleaned_name,
                        "username": cleaned_username,
                        "email": cleaned_email,
                        "role": edit_role,
                        "is_active": edit_active,
                        "current_level": edit_level,
                        "gender": edit_gender if edit_gender else None,
                    }
                    if edit_password:
                        upd_payload["password"] = edit_password
                    upd = safe_api_request("PUT", f"/admin/users/{u['user_id']}", json=upd_payload)
                    if upd and upd.status_code == 200:
                        updated_user = safe_json(upd, default=None)
                        st.session_state.pop(f"pw_{u['user_id']}", None)
                        if isinstance(updated_user, dict) and str(u["user_id"]) == str(current_user.get("user_id")):
                            st.session_state["user"] = updated_user
                        st.success("Đã cập nhật tài khoản.")
                        st.rerun()
                    elif upd is not None:
                        st.error(extract_api_error(upd))
