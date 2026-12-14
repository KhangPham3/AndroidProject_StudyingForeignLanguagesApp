import json

import streamlit as st

from api_client import api_request, require_lecturer_session

st.set_page_config(page_title="Quản lý Bài tập", page_icon="📚", layout="wide")
require_lecturer_session()

st.title("📚 Quản lý Ngân hàng Bài tập (4 Kỹ năng)")

SKILLS = ["SPEAKING", "LISTENING", "READING", "WRITING"]

with st.expander("➕ Tạo bài tập mới", expanded=False):
    with st.form("create_assignment_form"):
        skill_type = st.selectbox("Kỹ năng", SKILLS)
        title = st.text_input("Tiêu đề bài tập")
        content_prompt = st.text_area("Đề bài / Nội dung")
        media_url = st.text_input("Media URL (tùy chọn cho Nghe/Nói)")
        ref_json_str = st.text_area(
            "Đáp án mẫu / Rubric (JSON)",
            value='{"accepted_answers": [], "topic": ""}',
        )
        create_btn = st.form_submit_button("Lưu bài tập")

    if create_btn:
        try:
            ref_dict = json.loads(ref_json_str) if ref_json_str.strip() else {}
            resp = api_request(
                "POST",
                "/admin/assignments",
                json={
                    "skill_type": skill_type,
                    "title": title,
                    "content_prompt": content_prompt,
                    "media_url": media_url or None,
                    "reference_answers": ref_dict,
                },
            )
            if resp.status_code == 201:
                st.success("Đã tạo bài tập mới!")
                st.rerun()
            else:
                st.error(f"Lỗi ({resp.status_code}): {resp.text}")
        except json.JSONDecodeError:
            st.error("Đáp án mẫu phải là JSON hợp lệ.")

filter_skill = st.selectbox("Lọc theo kỹ năng", ["ALL", *SKILLS])
params = {"skill_type": filter_skill} if filter_skill != "ALL" else None
list_resp = api_request("GET", "/assignments", params=params)

if list_resp.status_code != 200:
    st.error(f"Không thể tải danh sách bài tập: {list_resp.text}")
else:
    assignments = list_resp.json()
    st.write(f"Tổng số bài tập: **{len(assignments)}**")
    for item in assignments:
        with st.container(border=True):
            cols = st.columns([5, 1])
            with cols[0]:
                st.markdown(f"**[{item['skill_type']}] {item['title']}**")
                st.write(item["content_prompt"])
                st.caption(f"ID: `{item['assignment_id']}` | Reference: `{json.dumps(item['reference_answers'], ensure_ascii=False)}`")
            with cols[1]:
                if st.button("Xóa", key=f"del_{item['assignment_id']}"):
                    del_resp = api_request("DELETE", f"/admin/assignments/{item['assignment_id']}")
                    if del_resp.status_code == 204:
                        st.success("Đã xóa")
                        st.rerun()
                    else:
                        st.error(del_resp.text)
