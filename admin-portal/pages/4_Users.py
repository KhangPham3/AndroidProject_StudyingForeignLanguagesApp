import streamlit as st

from api_client import require_lecturer_session, safe_api_request
from theme import apply_studio_theme, render_avatar_row

st.set_page_config(page_title="Quản lý Tài khoản", layout="wide")
current_user = require_lecturer_session()

if current_user.get("role") != "ADMIN":
    st.error("Chỉ tài khoản có vai trò ADMIN mới được phép quản lý người dùng.")
    st.stop()

apply_studio_theme("Quản lý Tài khoản & Phân quyền")

resp = safe_api_request("GET", "/admin/users")
if resp is None:
    st.stop()
if resp.status_code != 200:
    st.error(f"Không thể tải danh sách người dùng: {resp.text}")
    st.stop()

users = resp.json()
search_q = st.text_input("Tìm theo tên, @username hoặc email...", placeholder="Nhập tên, username hoặc email...").strip().lower()
filtered = [
    u for u in users
    if not search_q
    or search_q in u["email"].lower()
    or search_q in u["full_name"].lower()
    or search_q in (u.get("username") or "").lower()
]
st.caption(f"Hiển thị {len(filtered)} / {len(users)} tài khoản")

CEFR_LEVELS = ["A1", "A2", "B1", "B2", "C1", "C2"]

for u in filtered:
    with st.container(border=True):
        c1, c2, c2b, c3, c4 = st.columns([2.9, 1.3, 0.9, 1.1, 0.9], vertical_alignment="center")
        with c1:
            meta_parts = []
            if u.get("username"):
                meta_parts.append(f"@{u['username']}")
            meta_parts.append(u["email"])
            if u.get("occupation"):
                meta_parts.append(u["occupation"])
            if u.get("target_level"):
                meta_parts.append(f"Mục tiêu {u['target_level']}")
            st.markdown(
                render_avatar_row(u["full_name"], " • ".join(meta_parts), u["role"], u["current_level"]),
                unsafe_allow_html=True,
            )
        with c2:
            new_role = st.selectbox(
                "Vai trò",
                ["LEARNER", "LECTURER", "ADMIN"],
                index=["LEARNER", "LECTURER", "ADMIN"].index(u["role"]),
                key=f"role_{u['user_id']}",
                label_visibility="collapsed",
            )
        with c2b:
            cur_lvl = (u.get("current_level") or "A1").upper()
            new_level = st.selectbox(
                "CEFR",
                CEFR_LEVELS,
                index=CEFR_LEVELS.index(cur_lvl) if cur_lvl in CEFR_LEVELS else 0,
                key=f"level_{u['user_id']}",
                label_visibility="collapsed",
            )
        with c3:
            new_active = st.toggle("Hoạt động", value=u["is_active"], key=f"active_{u['user_id']}")
        with c4:
            save_clicked = st.button("Lưu", key=f"save_{u['user_id']}", type="primary", use_container_width=True)
        new_full_name = st.text_input(
            "Họ và tên (tự viết hoa chữ cái đầu mỗi từ khi lưu)",
            value=u["full_name"],
            key=f"name_{u['user_id']}",
        )
        if save_clicked:
            cleaned_name = new_full_name.strip()
            if len(cleaned_name) < 2:
                st.error("Họ và tên phải có ít nhất 2 ký tự.")
            else:
                upd = safe_api_request(
                    "PUT",
                    f"/admin/users/{u['user_id']}",
                    json={
                        "full_name": cleaned_name,
                        "role": new_role,
                        "is_active": new_active,
                        "current_level": new_level,
                    },
                )
                if upd and upd.status_code == 200:
                    st.success("Đã lưu.")
                    st.rerun()
                elif upd is not None:
                    st.error(upd.text)
