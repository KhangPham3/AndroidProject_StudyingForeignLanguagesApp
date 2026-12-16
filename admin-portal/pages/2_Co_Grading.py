import html

import streamlit as st

from api_client import require_lecturer_session, safe_api_request
from theme import apply_studio_theme, render_phoneme_chips, render_skill_badge, render_status_pill

st.set_page_config(page_title="Chấm điểm Song song", layout="wide")
require_lecturer_session()

apply_studio_theme("Hàng đợi Chấm điểm Song song")


def render_highlighted_answer(text: str, grammar_issues: list[dict]) -> str:
    """Highlight grammar/spelling spans returned by LanguageTool using offset & length."""
    if not grammar_issues:
        return html.escape(text)
    spans = sorted(
        [
            (int(g.get("offset", 0)), int(g.get("length", 0)), str(g.get("message", "")))
            for g in grammar_issues
            if int(g.get("length", 0)) > 0
        ],
        key=lambda x: x[0],
    )
    parts: list[str] = []
    cursor = 0
    for start, length, msg in spans:
        end = min(len(text), start + length)
        if start < cursor or start >= len(text):
            continue
        parts.append(html.escape(text[cursor:start]))
        seg = html.escape(text[start:end])
        parts.append(
            f"<mark title='{html.escape(msg)}' style='background:#FFF1F2;color:#BE123C;padding:1px 5px;border-radius:6px;'>{seg}</mark>"
        )
        cursor = end
    parts.append(html.escape(text[cursor:]))
    return "".join(parts)


STATUS_OPTIONS = {
    "Chờ duyệt (AI_PROCESSED)": "AI_PROCESSED",
    "Đã duyệt (ADMIN_APPROVED)": "ADMIN_APPROVED",
    "Đang chấm (SUBMITTED)": "SUBMITTED",
}
selected_label = st.radio("Trạng thái", list(STATUS_OPTIONS.keys()), horizontal=True, label_visibility="collapsed")
status_filter = STATUS_OPTIONS[selected_label]

assign_resp = safe_api_request("GET", "/assignments")
assign_map = (
    {a["assignment_id"]: a for a in assign_resp.json()}
    if assign_resp and assign_resp.status_code == 200
    else {}
)

resp = safe_api_request("GET", "/admin/submissions", params={"status": status_filter})
if resp is None:
    st.stop()
if resp.status_code != 200:
    st.error(f"Không thể tải hàng đợi: {resp.text}")
    st.stop()

submissions = resp.json()
if not submissions:
    st.info(f"Hiện không có bài nộp nào ở mục {selected_label}.")
else:
    for sub in submissions:
        assign_info = assign_map.get(sub["assignment_id"], {})
        assign_title = assign_info.get("title", f"Bài tập #{sub['assignment_id'][:6]}")
        skill_label = assign_info.get("skill_type", "WRITING")
        ai_fb = sub.get("ai_feedback") or {}

        ai_txt = f"{sub['ai_score']:.1f} đ" if sub.get("ai_score") is not None else "—"
        with st.container(border=True):
            st.markdown(
                f"<div style='display:flex;justify-content:space-between;align-items:center;margin-bottom:10px;'>"
                f"<div>{render_skill_badge(skill_label)} <span style='font-weight:700;font-size:1.05rem;margin-left:6px;'>{html.escape(assign_title)}</span></div>"
                f"<div>{render_status_pill(sub['status'])} <span style='font-weight:700;color:#2563EB;margin-left:8px;'>AI: {ai_txt}</span></div>"
                f"</div>",
                unsafe_allow_html=True,
            )

            col_left, col_right = st.columns([1.2, 1])

            with col_left:
                if assign_info.get("content_prompt"):
                    st.caption(assign_info["content_prompt"])

                issues = ai_fb.get("grammar_issues") or []
                if ai_fb.get("method") == "speech_gop":
                    sp_scores = ai_fb.get("scores") or {}
                    st.markdown(
                        "<div style='display:flex;gap:8px;flex-wrap:wrap;margin:6px 0 10px 0;'>"
                        f"<span class='soft-pill' style='background:#EFF6FF;color:#2563EB;'>Accuracy {sp_scores.get('accuracy', 0.0):.0f}</span>"
                        f"<span class='soft-pill' style='background:#F0F9FF;color:#0369A1;'>Fluency {sp_scores.get('fluency', 0.0):.0f}</span>"
                        f"<span class='soft-pill' style='background:#ECFDF5;color:#047857;'>Completeness {sp_scores.get('completeness', 0.0):.0f}</span>"
                        f"<span class='soft-pill' style='background:#FFFBEB;color:#B45309;'>Prosody {sp_scores.get('prosody', 0.0):.0f}</span>"
                        "</div>",
                        unsafe_allow_html=True,
                    )
                    st.caption(sub["student_answer"])
                    phonemes = ai_fb.get("phonemes") or []
                    if phonemes:
                        st.markdown(render_phoneme_chips(phonemes), unsafe_allow_html=True)
                elif issues:
                    st.markdown(
                        f"<div style='padding:12px 14px;background:#F8FAFC;border-radius:12px;line-height:1.65;'>"
                        f"{render_highlighted_answer(sub['student_answer'], issues)}</div>",
                        unsafe_allow_html=True,
                    )
                    for iss in issues[:5]:
                        repl = ", ".join(iss.get("replacements") or [])
                        st.caption(f"Góp ý: {iss.get('message')} → {repl or '—'}")
                else:
                    st.markdown(
                        f"<div style='padding:12px 14px;background:#F8FAFC;border-radius:12px;line-height:1.6;'>"
                        f"{html.escape(sub['student_answer'])}</div>",
                        unsafe_allow_html=True,
                    )

                with st.expander("Chi tiết kỹ thuật AI"):
                    st.json(ai_fb)

            with col_right:
                if sub["status"] != "ADMIN_APPROVED":
                    default_score = float(sub["ai_score"]) if sub.get("ai_score") is not None else 75.0
                    lecturer_score = st.number_input(
                        "Điểm Giảng viên (0 - 100)",
                        min_value=0.0,
                        max_value=100.0,
                        value=default_score,
                        step=0.5,
                        key=f"score_{sub['submission_id']}",
                    )
                    if sub.get("ai_score") is not None:
                        preview_delta = abs(float(sub["ai_score"]) - lecturer_score)
                        badge_bg, badge_fg = ("#ECFDF5", "#047857") if preview_delta <= 15.0 else ("#FFFBEB", "#B45309")
                        st.markdown(
                            f"<span class='soft-pill' style='background:{badge_bg};color:{badge_fg};'>"
                            f"Độ lệch |AI - GV|: {preview_delta:.1f} đ</span>",
                            unsafe_allow_html=True,
                        )
                        st.markdown("<div style='height:8px;'></div>", unsafe_allow_html=True)

                    lecturer_feedback = st.text_area(
                        "Nhận xét Giảng viên",
                        key=f"fb_{sub['submission_id']}",
                        height=92,
                    )
                    if st.button("Duyệt điểm", type="primary", key=f"btn_{sub['submission_id']}", use_container_width=True):
                        app_resp = safe_api_request(
                            "PUT",
                            f"/admin/submissions/{sub['submission_id']}/approve",
                            json={
                                "lecturer_score": lecturer_score,
                                "lecturer_feedback": lecturer_feedback,
                            },
                        )
                        if app_resp and app_resp.status_code == 200:
                            st.success("Đã duyệt điểm thành công.")
                            st.rerun()
                        elif app_resp is not None:
                            st.error(f"Lỗi duyệt bài: {app_resp.text}")
                else:
                    st.markdown(
                        f"<div style='padding:12px 14px;background:#ECFDF5;border-radius:12px;'>"
                        f"<div style='font-weight:700;color:#047857;'>Điểm cuối: {sub.get('final_score')} đ</div>"
                        f"<div style='font-size:0.84rem;color:#047857;'>Độ lệch AI–GV: {sub.get('inter_rater_agreement')} đ</div>"
                        f"</div>",
                        unsafe_allow_html=True,
                    )
                    if sub.get("lecturer_feedback"):
                        st.caption(f"Nhận xét: {sub['lecturer_feedback']}")
