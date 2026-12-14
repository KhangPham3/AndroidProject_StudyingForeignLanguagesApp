import streamlit as st

from api_client import api_request, require_lecturer_session

st.set_page_config(page_title="Quản lý Tài khoản", page_icon="👥", layout="wide")
current_user = require_lecturer_session()

if current_user.get("role") != "ADMIN":
    st.error("Chỉ tài khoản có vai trò ADMIN mới được phép quản lý người dùng.")
    st.stop()

st.title("👥 Quản lý Người dùng & Phân quyền (ADMIN)")

resp = api_request("GET", "/admin/users")
if resp.status_code != 200:
    st.error(f"Không thể tải danh sách người dùng: {resp.text}")
    st.stop()

users = resp.json()
st.write(f"Tổng số tài khoản: **{len(users)}**")

for u in users:
    with st.container(border=True):
        c1, c2, c3, c4 = st.columns([3, 2, 2, 1])
        with c1:
            st.markdown(f"**{u['full_name']}** ({u['email']})")
            st.caption(f"ID: `{u['user_id']}` | Trình độ: {u['current_level']}")
        with c2:
            new_role = st.selectbox(
                "Vai trò",
                ["LEARNER", "LECTURER", "ADMIN"],
                index=["LEARNER", "LECTURER", "ADMIN"].index(u["role"]),
                key=f"role_{u['user_id']}",
            )
        with c3:
            new_active = st.checkbox("Đang hoạt động", value=u["is_active"], key=f"active_{u['user_id']}")
        with c4:
            if st.button("Cập nhật", key=f"save_{u['user_id']}"):
                upd = api_request(
                    "PUT",
                    f"/admin/users/{u['user_id']}",
                    json={"role": new_role, "is_active": new_active},
                )
                if upd.status_code == 200:
                    st.success("Đã cập nhật")
                    st.rerun()
                else:
                    st.error(upd.text)
