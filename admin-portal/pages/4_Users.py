import re

import streamlit as st

from api_client import cached_api_get, extract_api_error, require_lecturer_session, safe_api_request, safe_json
from ui_styles import (
    apply_portal_styles,
    flush_toast,
    navigate_to,
    push_toast,
    render_avatar_row,
    render_empty_state,
    render_kpi_card,
    render_page_header,
    render_sidebar,
)

CEFR_LEVELS = ["A1", "A2", "B1", "B2", "C1", "C2"]
ROLES = ["LEARNER", "LECTURER", "ADMIN"]
GENDER_OPTIONS = {"": "—", "MALE": "Nam", "FEMALE": "Nữ", "OTHER": "Khác"}
GENDER_KEYS = list(GENDER_OPTIONS.keys())
USERNAME_PATTERN = re.compile(r"^[A-Za-z0-9_.-]{3,32}$")


def render_page(is_online: bool = True, health_label: str = "") -> None:
    current_user = require_lecturer_session()

    if current_user.get("role") != "ADMIN":
        st.error("403 — Chỉ tài khoản có vai trò ADMIN mới được phép quản lý người dùng.")
        if st.button("← Quay lại Overview - Tổng quan", key="users_403_back"):
            navigate_to("overview")
        return

    render_page_header(
        "Users - Quản lý Tài khoản & Phân quyền",
        subtitle="Tìm kiếm, chỉnh sửa hồ sơ, khóa/mở tài khoản và cấp mới tài khoản ADMIN / LECTURER / LEARNER.",
        badge=f"Backend {'Online' if is_online else 'Offline'}",
        badge_online=is_online,
    )
    flush_toast()

    users_res = cached_api_get("/admin/users")
    if users_res is None:
        return
    if users_res[0] == 403:
        st.error("403 — Bạn không có quyền truy cập danh sách người dùng.")
        return
    if users_res[0] != 200:
        st.error(f"Không thể tải danh sách người dùng ({users_res[0]}): {users_res[1]}")
        return

    users_raw = users_res[1]
    if not isinstance(users_raw, list):
        st.error("Phản hồi danh sách người dùng từ máy chủ không hợp lệ.")
        return
    users = [u for u in users_raw if isinstance(u, dict) and u.get("user_id")]

    admin_count = sum(1 for u in users if u.get("role") == "ADMIN")
    lecturer_count = sum(1 for u in users if u.get("role") == "LECTURER")
    learner_count = sum(1 for u in users if u.get("role") == "LEARNER")
    active_count = sum(1 for u in users if u.get("is_active"))

    k1, k2, k3, k4 = st.columns(4)
    k1.markdown(render_kpi_card("Tổng tài khoản", len(users), f"{active_count} đang hoạt động", "#4F46E5", "👥", "#EEF2FF", delay_idx=1), unsafe_allow_html=True)
    k2.markdown(render_kpi_card("Admin", admin_count, "Quản trị hệ thống", "#0EA5E9", "🛡️", "#E0F2FE", delay_idx=2), unsafe_allow_html=True)
    k3.markdown(render_kpi_card("Giảng viên", lecturer_count, "Chấm điểm Co-Grading", "#F59E0B", "🎓", "#FEF3C7", delay_idx=3), unsafe_allow_html=True)
    k4.markdown(render_kpi_card("Học viên", learner_count, "Ứng dụng Android", "#10B981", "📱", "#DCFCE7", delay_idx=4), unsafe_allow_html=True)

    st.markdown("<div style='height:14px;'></div>", unsafe_allow_html=True)

    tab_list, tab_create = st.tabs(["Danh sách tài khoản", "➕ Thêm tài khoản mới"])

    with tab_list:
        fc1, fc2 = st.columns([2.2, 1.0])
        with fc1:
            search_q = st.text_input(
                "Tìm theo tên, @username hoặc email...",
                placeholder="Nhập tên, username hoặc email...",
                key="users_search_q",
            ).strip().lower()
        with fc2:
            role_filter = st.selectbox("Lọc theo vai trò", ["Tất cả"] + ROLES, index=0, key="users_role_filter")

        filtered = [
            u for u in users
            if (role_filter == "Tất cả" or u.get("role") == role_filter)
            and (
                not search_q
                or search_q in str(u.get("email") or "").lower()
                or search_q in str(u.get("full_name") or "").lower()
                or search_q in str(u.get("username") or "").lower()
            )
        ]
        st.caption(f"Hiển thị {len(filtered)} / {len(users)} tài khoản")

        if not filtered:
            st.markdown(
                render_empty_state(
                    "Không tìm thấy tài khoản nào",
                    "Thử thay đổi từ khóa tìm kiếm hoặc bộ lọc vai trò.",
                    icon="👥",
                ),
                unsafe_allow_html=True,
            )
        else:
            for u in filtered:
                uid = str(u.get("user_id"))
                u_name = str(u.get("full_name") or "Người dùng")
                u_username = str(u.get("username") or "")
                u_email = str(u.get("email") or "")
                u_role = str(u.get("role") or "LEARNER")
                u_level = str(u.get("current_level") or "A1")
                u_active = bool(u.get("is_active", True))
                is_staff = u_role in ("ADMIN", "LECTURER")

                with st.container(border=True):
                    c1, c2 = st.columns([3.5, 1.0], vertical_alignment="center")
                    with c1:
                        meta_parts = []
                        if u_username:
                            meta_parts.append(f"@{u_username}")
                        if u_email:
                            meta_parts.append(u_email)
                        if is_staff:
                            meta_parts.append(f"Trình độ cao nhất: {u_level}")
                        else:
                            if u.get("occupation"):
                                meta_parts.append(str(u["occupation"]))
                            if u.get("target_level"):
                                meta_parts.append(f"Mục tiêu {u['target_level']}")
                        st.markdown(
                            render_avatar_row(u_name, " • ".join(meta_parts), u_role, u_level),
                            unsafe_allow_html=True,
                        )
                    with c2:
                        if u_active:
                            st.markdown(
                                "<div style='text-align:right;'><span class='soft-pill' style='background:#DCFCE7;color:#15803D;'>Hoạt động</span></div>",
                                unsafe_allow_html=True,
                            )
                        else:
                            st.markdown(
                                "<div style='text-align:right;'><span class='soft-pill' style='background:#FEE2E2;color:#B91C1C;'>Đã khóa</span></div>",
                                unsafe_allow_html=True,
                            )

                    with st.expander("Chỉnh sửa thông tin tài khoản", expanded=False):
                        ec1, ec2, ec3 = st.columns(3)
                        with ec1:
                            edit_name = st.text_input("Họ và tên", value=u_name, key=f"name_{uid}")
                            edit_username = st.text_input(
                                "Tên đăng nhập",
                                value=u_username,
                                key=f"username_{uid}",
                            )
                        with ec2:
                            edit_email = st.text_input("Email", value=u_email, key=f"email_{uid}")
                            edit_password = st.text_input(
                                "Mật khẩu mới (để trống nếu giữ nguyên)",
                                type="password",
                                key=f"pw_{uid}",
                            )
                        with ec3:
                            edit_role = st.selectbox(
                                "Vai trò",
                                ROLES,
                                index=ROLES.index(u_role) if u_role in ROLES else 0,
                                key=f"role_{uid}",
                            )
                            cur_lvl = u_level.upper()
                            edit_level = st.selectbox(
                                "Trình độ cao nhất (CEFR)",
                                CEFR_LEVELS,
                                index=CEFR_LEVELS.index(cur_lvl) if cur_lvl in CEFR_LEVELS else 0,
                                key=f"level_{uid}",
                            )
                        ec4, ec5, ec6 = st.columns([1.2, 1.2, 1.0], vertical_alignment="center")
                        with ec4:
                            cur_gender = str(u.get("gender") or "").upper()
                            edit_gender = st.selectbox(
                                "Giới tính",
                                GENDER_KEYS,
                                index=GENDER_KEYS.index(cur_gender) if cur_gender in GENDER_KEYS else 0,
                                format_func=lambda k: GENDER_OPTIONS[k],
                                key=f"gender_{uid}",
                            )
                        with ec5:
                            edit_active = st.toggle("Hoạt động", value=u_active, key=f"active_{uid}")
                        with ec6:
                            save_clicked = st.button(
                                "Lưu thay đổi",
                                key=f"save_{uid}",
                                type="primary",
                                use_container_width=True,
                            )

                        if save_clicked:
                            cleaned_name = edit_name.strip()
                            cleaned_username = edit_username.strip().lower()
                            cleaned_email = edit_email.strip().lower()
                            if len(cleaned_name) < 2:
                                st.error("Họ và tên phải có ít nhất 2 ký tự.")
                            elif not USERNAME_PATTERN.match(cleaned_username):
                                st.error("Tên đăng nhập gồm 3–32 ký tự không dấu (chữ, số, _, ., -).")
                            elif "@" not in cleaned_email or "." not in cleaned_email:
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
                                with st.spinner("Đang cập nhật tài khoản..."):
                                    upd = safe_api_request("PUT", f"/admin/users/{uid}", json=upd_payload)
                                if upd and upd.status_code == 200:
                                    updated_user = safe_json(upd, default=None)
                                    st.session_state.pop(f"pw_{uid}", None)
                                    if isinstance(updated_user, dict) and uid == str(current_user.get("user_id")):
                                        st.session_state["user"] = updated_user
                                    push_toast(f"Đã cập nhật tài khoản @{cleaned_username}!", icon="✅")
                                    st.rerun()
                                elif upd is not None:
                                    st.error(extract_api_error(upd))

    with tab_create:
        with st.container(border=True):
            st.subheader("Cấp tài khoản mới")
            st.caption("Tạo nhanh tài khoản Quản trị viên, Giảng viên hoặc Học viên.")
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
                elif not USERNAME_PATTERN.match(cleaned_username):
                    st.error("Tên đăng nhập gồm 3–32 ký tự không dấu (chữ, số, _, ., -).")
                elif "@" not in cleaned_email or "." not in cleaned_email:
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
                    with st.spinner("Đang tạo tài khoản..."):
                        created_resp = safe_api_request("POST", "/admin/users", json=payload)
                    if created_resp is not None:
                        if created_resp.status_code == 201:
                            push_toast(f"Đã tạo tài khoản @{cleaned_username} ({new_role})!", icon="🎉")
                            st.rerun()
                        else:
                            st.error(f"Không thể tạo tài khoản: {extract_api_error(created_resp)}")


if __name__ == "__main__":
    st.set_page_config(page_title="Users - Quản lý tài khoản", page_icon="👥", layout="wide")
    apply_portal_styles()
    _online, _label = render_sidebar(active_page="users")
    render_page(_online, _label)
