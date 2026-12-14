import json

import streamlit as st

from api_client import api_request, require_lecturer_session

st.set_page_config(page_title="Chấm điểm Song song", page_icon="📝", layout="wide")
require_lecturer_session()

st.title("📝 Hàng đợi Chấm điểm Song song (AI + Giảng viên)")

status_filter = st.selectbox(
    "Trạng thái bài nộp",
    ["AI_PROCESSED", "SUBMITTED", "ADMIN_APPROVED"],
    index=0,
)

resp = api_request("GET", "/admin/submissions", params={"status": status_filter})
if resp.status_code != 200:
    st.error(f"Không thể tải hàng đợi: {resp.text}")
    st.stop()

submissions = resp.json()
if not submissions:
    st.info(f"Không có bài nộp nào ở trạng thái `{status_filter}`.")
else:
    for sub in submissions:
        with st.expander(
            f"Submission `{sub['submission_id'][:8]}...` | AI Score: {sub.get('ai_score')} | Status: {sub['status']}",
            expanded=(status_filter == "AI_PROCESSED"),
        ):
            col1, col2 = st.columns(2)
            with col1:
                st.markdown("**Bài làm của học viên:**")
                st.write(sub["student_answer"])
                st.caption(f"Assignment ID: `{sub['assignment_id']}` | Learner ID: `{sub['user_id']}`")
            with col2:
                st.markdown("**Đánh giá tự động từ AI:**")
                st.metric("Điểm AI (ai_score)", sub.get("ai_score") if sub.get("ai_score") is not None else "Chưa chấm")
                st.json(sub.get("ai_feedback") or {})

            if sub["status"] != "ADMIN_APPROVED":
                with st.form(f"approve_{sub['submission_id']}"):
                    default_score = float(sub["ai_score"]) if sub.get("ai_score") is not None else 75.0
                    lecturer_score = st.number_input(
                        "Điểm Giảng viên (0 - 100)",
                        min_value=0.0,
                        max_value=100.0,
                        value=default_score,
                        step=0.5,
                    )
                    lecturer_feedback = st.text_area("Nhận xét của Giảng viên")
                    approve_btn = st.form_submit_button("✅ Duyệt & Gửi thông báo (ADMIN_APPROVED)")

                if approve_btn:
                    app_resp = api_request(
                        "PUT",
                        f"/admin/submissions/{sub['submission_id']}/approve",
                        json={
                            "lecturer_score": lecturer_score,
                            "lecturer_feedback": lecturer_feedback,
                        },
                    )
                    if app_resp.status_code == 200:
                        approved = app_resp.json()
                        st.success(
                            f"Đã duyệt! Final Score = {approved['final_score']} | "
                            f"Độ lệch |AI - GV| = {approved['inter_rater_agreement']}"
                        )
                        st.rerun()
                    else:
                        st.error(f"Lỗi duyệt bài: {app_resp.text}")
            else:
                st.success(
                    f"Đã duyệt — Final Score: **{sub.get('final_score')}** | "
                    f"Độ lệch AI-GV: **{sub.get('inter_rater_agreement')}**"
                )
                st.write(f"Nhận xét GV: {sub.get('lecturer_feedback') or ''}")
