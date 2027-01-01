import html

import streamlit as st

from api_client import extract_api_error, require_lecturer_session, safe_api_request, safe_json
from theme import apply_studio_theme, render_phoneme_chips, render_skill_badge, render_status_pill

st.set_page_config(page_title="Chấm điểm Song song & Trình độ", layout="wide")
require_lecturer_session()

apply_studio_theme("Hàng đợi Chấm điểm & Phân loại Trình độ")

CEFR_LEVELS = ["A1", "A2", "B1", "B2", "C1", "C2"]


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


assign_resp = safe_api_request("GET", "/assignments")
assign_ok = bool(assign_resp and assign_resp.status_code == 200)
assign_list = safe_json(assign_resp, []) if assign_ok else []
if not isinstance(assign_list, list):
    assign_list = []
    assign_ok = False
assign_map = {a["assignment_id"]: a for a in assign_list if isinstance(a, dict) and "assignment_id" in a}

tab_subs, tab_placement = st.tabs(["Chấm điểm Bài tập", "Phân loại Trình độ (Placement Test)"])

with tab_subs:
    STATUS_OPTIONS = {
        "Chờ duyệt (AI_PROCESSED)": "AI_PROCESSED",
        "Đã duyệt (ADMIN_APPROVED)": "ADMIN_APPROVED",
        "Đang chấm (SUBMITTED)": "SUBMITTED",
    }
    selected_label = st.radio("Trạng thái", list(STATUS_OPTIONS.keys()), horizontal=True, label_visibility="collapsed")
    status_filter = STATUS_OPTIONS[selected_label]

    resp = safe_api_request("GET", "/admin/submissions", params={"status": status_filter})
    if resp is None:
        st.warning("Chưa thể kết nối Backend để tải hàng đợi chấm điểm.")
    elif resp.status_code != 200:
        st.error(extract_api_error(resp, "Không thể tải hàng đợi chấm điểm."))
    else:
        submissions = safe_json(resp, [])
        if not isinstance(submissions, list):
            submissions = []
        if not submissions:
            st.info(f"Hiện không có bài nộp nào ở mục {selected_label}.")
        else:
            for sub in submissions:
                assign_info = assign_map.get(sub["assignment_id"], {})
                assign_title = assign_info.get("title", f"Bài tập #{str(sub['assignment_id'])[:6]}")
                skill_label = assign_info.get("skill_type", "WRITING")
                ai_fb = sub.get("ai_feedback") if isinstance(sub.get("ai_feedback"), dict) else {}

                ai_txt = f"{float(sub['ai_score']):.1f} đ" if sub.get("ai_score") is not None else "—"
                with st.container(border=True):
                    st.markdown(
                        f"<div style='display:flex;justify-content:space-between;align-items:center;margin-bottom:10px;'>"
                        f"<div>{render_skill_badge(skill_label)} <span style='font-weight:700;font-size:1.05rem;margin-left:6px;'>{html.escape(str(assign_title))}</span></div>"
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
                            st.caption(sub.get("student_answer") or "")
                            phonemes = ai_fb.get("phonemes") or []
                            if phonemes:
                                st.markdown(render_phoneme_chips(phonemes), unsafe_allow_html=True)
                        elif issues:
                            st.markdown(
                                f"<div style='padding:12px 14px;background:#F8FAFC;border-radius:12px;line-height:1.65;'>"
                                f"{render_highlighted_answer(str(sub.get('student_answer') or ''), issues)}</div>",
                                unsafe_allow_html=True,
                            )
                            for iss in issues[:5]:
                                repl = ", ".join(iss.get("replacements") or [])
                                st.caption(f"Góp ý: {iss.get('message')} → {repl or '—'}")
                        else:
                            st.markdown(
                                f"<div style='padding:12px 14px;background:#F8FAFC;border-radius:12px;line-height:1.6;'>"
                                f"{html.escape(str(sub.get('student_answer') or ''))}</div>",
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
                                    st.error(extract_api_error(app_resp, "Lỗi duyệt bài."))
                        else:
                            final_score_txt = f"{float(sub['final_score']):.1f} đ" if sub.get("final_score") is not None else "—"
                            ira_txt = f"{float(sub['inter_rater_agreement']):.1f} đ" if sub.get("inter_rater_agreement") is not None else "—"
                            st.markdown(
                                f"<div style='padding:12px 14px;background:#ECFDF5;border-radius:12px;'>"
                                f"<div style='font-weight:700;color:#047857;'>Điểm cuối: {final_score_txt}</div>"
                                f"<div style='font-size:0.84rem;color:#047857;'>Độ lệch AI–GV: {ira_txt}</div>"
                                f"</div>",
                                unsafe_allow_html=True,
                            )
                            if sub.get("lecturer_feedback"):
                                st.caption(f"Nhận xét: {sub['lecturer_feedback']}")

with tab_placement:
    if not assign_ok:
        st.warning("Không tải được danh sách bài tập gợi ý. Vẫn có thể điều chỉnh trình độ CEFR mà không ghi đè bài tập gợi ý hiện tại.")
    pl_resp = safe_api_request("GET", "/admin/placement-results")
    if pl_resp is None:
        st.info("Không kết nối được tới API kết quả kiểm tra.")
    elif pl_resp.status_code != 200:
        st.error(extract_api_error(pl_resp, "Không thể tải danh sách bài test."))
    else:
        records = safe_json(pl_resp, [])
        if not isinstance(records, list):
            records = []
        if not records:
            st.info("Chưa có học viên nào làm bài test phân loại trình độ.")
        else:
            all_assign_ids = [a["assignment_id"] for a in assign_list]
            for rec in records:
                with st.container(border=True):
                    top_l, top_r = st.columns([3, 1.4])
                    with top_l:
                        st.markdown(
                            f"**{html.escape(str(rec['full_name']))}** ({html.escape(str(rec['email']))})"
                        )
                        st.markdown(
                            f"<span class='soft-pill' style='background:#EFF6FF;color:#2563EB;'>AI đề xuất: {html.escape(str(rec['ai_recommended_level']))}</span> "
                            f"<span class='soft-pill' style='background:#ECFDF5;color:#047857;margin-left:6px;'>Level hiện tại: {html.escape(str(rec['current_level']))}</span>",
                            unsafe_allow_html=True,
                        )
                    with top_r:
                        st.metric(
                            "Điểm Test",
                            f"{rec['score_percent']:.1f}%",
                            f"{rec['correct_count']}/{rec['total_questions']} đúng",
                        )

                    skill_scores = rec.get("skill_scores") or {}
                    if skill_scores:
                        st.caption(
                            " • ".join(f"{sk}: {sc:.0f}%" for sk, sc in skill_scores.items())
                        )

                    with st.expander("Xem chi tiết câu đúng / sai"):
                        for idx, qr in enumerate(rec.get("question_results") or [], start=1):
                            mark = "✅" if qr.get("is_correct") else "❌"
                            st.markdown(
                                f"{mark} **Câu {idx} ({qr.get('skill_type')} • {qr.get('cefr_level')}):** {qr.get('prompt')}"
                            )
                            st.caption(f"Giải thích: {qr.get('explanation')}")

                    with st.form(f"adjust_pl_{rec['submission_id']}"):
                        c_lv, c_rec = st.columns([1, 2.5])
                        default_lv = rec.get("lecturer_adjusted_level") or rec.get("current_level") or "B1"
                        with c_lv:
                            new_level = st.selectbox(
                                "Điều chỉnh Level",
                                CEFR_LEVELS,
                                index=CEFR_LEVELS.index(default_lv) if default_lv in CEFR_LEVELS else 2,
                                key=f"pl_lv_{rec['submission_id']}",
                            )
                        with c_rec:
                            default_recs = [rid for rid in (rec.get("recommended_assignment_ids") or []) if rid in assign_map]
                            selected_recs = st.multiselect(
                                "Bài tập gợi ý cho học viên",
                                options=all_assign_ids,
                                default=default_recs,
                                disabled=not assign_ok,
                                format_func=lambda aid: f"[{assign_map[aid]['skill_type']}] {assign_map[aid]['title']}",
                                key=f"pl_recs_{rec['submission_id']}",
                            )
                        note = st.text_input(
                            "Nhận xét Giảng viên / Admin",
                            value=rec.get("lecturer_note") or "",
                            key=f"pl_note_{rec['submission_id']}",
                        )
                        if st.form_submit_button("Lưu điều chỉnh trình độ & gợi ý", type="primary"):
                            payload = {
                                "adjusted_level": new_level,
                                "lecturer_note": note,
                            }
                            if assign_ok:
                                payload["recommended_assignment_ids"] = selected_recs or None
                            adj_resp = safe_api_request(
                                "PUT",
                                f"/admin/placement-results/{rec['submission_id']}/adjust",
                                json=payload,
                            )
                            if adj_resp and adj_resp.status_code == 200:
                                st.session_state.pop(f"pl_recs_{rec['submission_id']}", None)
                                st.success(f"Đã cập nhật trình độ {rec['full_name']} → {new_level}.")
                                st.rerun()
                            elif adj_resp is not None:
                                st.error(extract_api_error(adj_resp, "Lỗi cập nhật trình độ."))
