import html

import streamlit as st

from api_client import cached_api_get, extract_api_error, require_lecturer_session, safe_api_request
from ui_styles import (
    apply_portal_styles,
    flush_toast,
    push_toast,
    render_empty_state,
    render_mini_progress_bar,
    render_page_header,
    render_panel_subhead,
    render_phoneme_chips,
    render_sidebar,
    render_skill_badge,
    render_status_pill,
)

CEFR_LEVELS = ["A1", "A2", "B1", "B2", "C1", "C2"]


def render_highlighted_answer(text: str, grammar_issues: list[dict]) -> str:
    """Highlight grammar/spelling spans returned by LanguageTool using offset & length."""
    if not grammar_issues:
        return html.escape(text)
    parsed_spans: list[tuple[int, int, str]] = []
    for g in grammar_issues:
        if not isinstance(g, dict):
            continue
        try:
            offset = int(g.get("offset", 0))
            length = int(g.get("length", 0))
        except (TypeError, ValueError):
            continue
        if length > 0:
            parsed_spans.append((offset, length, str(g.get("message") or "")))
    spans = sorted(parsed_spans, key=lambda x: x[0])
    parts: list[str] = []
    cursor = 0
    for start, length, msg in spans:
        end = min(len(text), start + length)
        if start < cursor or start >= len(text):
            continue
        parts.append(html.escape(text[cursor:start]))
        seg = html.escape(text[start:end])
        parts.append(
            f"<mark title='{html.escape(msg)}' style='background:#FEE2E2;color:#B91C1C;padding:1px 5px;border-radius:6px;'>{seg}</mark>"
        )
        cursor = end
    parts.append(html.escape(text[cursor:]))
    return "".join(parts)


def _fmt_score(val: object, suffix: str = " đ") -> str:
    if isinstance(val, (int, float)):
        return f"{float(val):.1f}{suffix}"
    return "—"


def render_page(is_online: bool = True, health_label: str = "") -> None:
    require_lecturer_session()
    render_page_header(
        "Co-Grading - Chấm điểm song song & Placement Test",
        subtitle="Đối chiếu trực quan bài làm học viên, phân tích AI và thẩm định của Giảng viên.",
        badge=f"Backend {'Online' if is_online else 'Offline'}",
        badge_online=is_online,
    )
    flush_toast()

    assign_res = cached_api_get("/assignments")
    assign_ok = bool(assign_res is not None and assign_res[0] == 200 and isinstance(assign_res[1], list))
    assign_list = assign_res[1] if assign_ok else []
    assign_map = {
        str(a.get("assignment_id")): a
        for a in assign_list
        if isinstance(a, dict) and a.get("assignment_id")
    }

    tab_subs, tab_placement = st.tabs(["Chấm điểm Bài tập (Co-Grading)", "Phân loại Trình độ (Placement Test)"])

    with tab_subs:
        STATUS_OPTIONS = {
            "AI đã chấm — Chờ duyệt (AI_PROCESSED)": "AI_PROCESSED",
            "Đã duyệt (ADMIN_APPROVED)": "ADMIN_APPROVED",
            "Chờ AI chấm (SUBMITTED)": "SUBMITTED",
        }
        selected_label = st.radio(
            "Trạng thái",
            list(STATUS_OPTIONS.keys()),
            horizontal=True,
            label_visibility="collapsed",
            key="cograding_status_radio",
        )
        status_filter = STATUS_OPTIONS[selected_label]

        subs_res = cached_api_get("/admin/submissions", params={"status": status_filter})
        if subs_res is None:
            st.warning("Chưa thể kết nối Backend để tải hàng đợi chấm điểm.")
        elif subs_res[0] != 200:
            st.error(str(subs_res[1] or "Không thể tải hàng đợi chấm điểm."))
        else:
            submissions = subs_res[1] if isinstance(subs_res[1], list) else []
            valid_subs = [s for s in submissions if isinstance(s, dict) and s.get("submission_id")]
            if not valid_subs:
                st.markdown(
                    render_empty_state(
                        "Chưa có bài nộp ở mục này",
                        f"Hiện không có bài nộp nào ở trạng thái {selected_label}.",
                        icon="⚖️",
                    ),
                    unsafe_allow_html=True,
                )
            else:
                st.caption(f"Tìm thấy {len(valid_subs)} bài nộp")
                for sub in valid_subs:
                    sub_id = str(sub.get("submission_id"))
                    assign_id = str(sub.get("assignment_id") or "")
                    assign_info = assign_map.get(assign_id, {})
                    assign_title = str(assign_info.get("title") or f"Bài tập #{assign_id[:6]}")
                    skill_label = str(assign_info.get("skill_type") or "WRITING")
                    sub_status = str(sub.get("status") or "SUBMITTED")
                    ai_fb = sub.get("ai_feedback") if isinstance(sub.get("ai_feedback"), dict) else {}
                    ai_score_val = sub.get("ai_score")
                    ai_txt = _fmt_score(ai_score_val)

                    with st.container(border=True):
                        st.markdown(
                            f"<div style='display:flex;justify-content:space-between;align-items:center;gap:10px;flex-wrap:wrap;margin-bottom:12px;'>"
                            f"<div>{render_skill_badge(skill_label)} "
                            f"<span style='font-weight:700;font-size:1.05rem;margin-left:6px;color:#0F172A;'>{html.escape(assign_title)}</span></div>"
                            f"<div style='display:flex;align-items:center;gap:8px;'>{render_status_pill(sub_status)} "
                            f"<span class='soft-pill' style='background:#EEF2FF;color:#4338CA;'>AI: {ai_txt}</span></div>"
                            f"</div>",
                            unsafe_allow_html=True,
                        )

                        col_left, col_right = st.columns([1.25, 1], gap="large")

                        with col_left:
                            st.markdown(
                                render_panel_subhead("Bài làm học viên & Phân tích AI", f"Mã: #{sub_id[:8]}", accent="#4F46E5"),
                                unsafe_allow_html=True,
                            )
                            if assign_info.get("content_prompt"):
                                st.caption(str(assign_info["content_prompt"]))

                            issues = ai_fb.get("grammar_issues") if isinstance(ai_fb.get("grammar_issues"), list) else []
                            answer_text = str(sub.get("student_answer") or "")
                            if ai_fb.get("method") == "speech_gop":
                                sp_scores = ai_fb.get("scores") if isinstance(ai_fb.get("scores"), dict) else {}

                                def _sp_num(k: str) -> float:
                                    v = sp_scores.get(k, 0.0)
                                    try:
                                        return float(v)
                                    except (TypeError, ValueError):
                                        return 0.0

                                p1, p2 = st.columns(2)
                                with p1:
                                    st.markdown(render_mini_progress_bar("Accuracy", _sp_num("accuracy"), "#4F46E5", suffix="đ"), unsafe_allow_html=True)
                                    st.markdown(render_mini_progress_bar("Completeness", _sp_num("completeness"), "#10B981", suffix="đ"), unsafe_allow_html=True)
                                with p2:
                                    st.markdown(render_mini_progress_bar("Fluency", _sp_num("fluency"), "#0EA5E9", suffix="đ"), unsafe_allow_html=True)
                                    st.markdown(render_mini_progress_bar("Prosody", _sp_num("prosody"), "#F59E0B", suffix="đ"), unsafe_allow_html=True)
                                if answer_text:
                                    st.markdown(
                                        f"<div style='padding:10px 14px;background:#F8FAFC;border:1px solid #E2E8F0;border-radius:10px;line-height:1.6;'>"
                                        f"{html.escape(answer_text)}</div>",
                                        unsafe_allow_html=True,
                                    )
                                phonemes = ai_fb.get("phonemes") if isinstance(ai_fb.get("phonemes"), list) else []
                                if phonemes:
                                    st.markdown(render_phoneme_chips(phonemes), unsafe_allow_html=True)
                            elif issues:
                                st.markdown(
                                    f"<div style='padding:12px 14px;background:#F8FAFC;border:1px solid #E2E8F0;border-radius:10px;line-height:1.65;'>"
                                    f"{render_highlighted_answer(answer_text, issues)}</div>",
                                    unsafe_allow_html=True,
                                )
                                for iss in issues[:5]:
                                    if not isinstance(iss, dict):
                                        continue
                                    repl_raw = iss.get("replacements")
                                    repl = ", ".join(str(x) for x in repl_raw) if isinstance(repl_raw, list) else ""
                                    st.caption(f"Góp ý: {iss.get('message', '')} → {repl or '—'}")
                            else:
                                st.markdown(
                                    f"<div style='padding:12px 14px;background:#F8FAFC;border:1px solid #E2E8F0;border-radius:10px;line-height:1.6;'>"
                                    f"{html.escape(answer_text) if answer_text else '<em>(Trống)</em>'}</div>",
                                    unsafe_allow_html=True,
                                )

                            with st.expander("Chi tiết kỹ thuật AI (JSON)"):
                                st.json(ai_fb)

                        with col_right:
                            if sub_status != "ADMIN_APPROVED":
                                st.markdown(
                                    render_panel_subhead("Thẩm định của Giảng viên", "Co-Grading", accent="#10B981"),
                                    unsafe_allow_html=True,
                                )
                                default_score = float(ai_score_val) if isinstance(ai_score_val, (int, float)) else 75.0
                                lecturer_score = st.number_input(
                                    "Điểm Giảng viên (0 - 100)",
                                    min_value=0.0,
                                    max_value=100.0,
                                    value=max(0.0, min(100.0, default_score)),
                                    step=0.5,
                                    key=f"score_{sub_id}",
                                )
                                if isinstance(ai_score_val, (int, float)):
                                    preview_delta = abs(float(ai_score_val) - lecturer_score)
                                    badge_bg, badge_fg = ("#DCFCE7", "#15803D") if preview_delta <= 15.0 else ("#FEF3C7", "#B45309")
                                    st.markdown(
                                        f"<span class='soft-pill' style='background:{badge_bg};color:{badge_fg};'>"
                                        f"Độ lệch |AI − GV|: {preview_delta:.1f} đ</span>",
                                        unsafe_allow_html=True,
                                    )
                                    st.markdown("<div style='height:8px;'></div>", unsafe_allow_html=True)

                                lecturer_feedback = st.text_area(
                                    "Nhận xét Giảng viên",
                                    key=f"fb_{sub_id}",
                                    height=98,
                                    placeholder="Nhập góp ý chuyên môn để gửi về ứng dụng học viên...",
                                )
                                if st.button("Phê duyệt & Lưu điểm", type="primary", key=f"btn_{sub_id}", use_container_width=True):
                                    with st.spinner("Đang lưu điểm duyệt & gửi thông báo..."):
                                        app_resp = safe_api_request(
                                            "PUT",
                                            f"/admin/submissions/{sub_id}/approve",
                                            json={
                                                "lecturer_score": lecturer_score,
                                                "lecturer_feedback": lecturer_feedback.strip(),
                                            },
                                        )
                                    if app_resp and app_resp.status_code == 200:
                                        push_toast(f"Đã duyệt điểm {lecturer_score:.1f} đ cho bài #{sub_id[:6]}!", icon="✅")
                                        st.rerun()
                                    elif app_resp is not None:
                                        st.error(extract_api_error(app_resp, "Lỗi duyệt bài."))
                            else:
                                st.markdown(
                                    render_panel_subhead("Kết quả đã phê duyệt", "ADMIN_APPROVED", accent="#15803D"),
                                    unsafe_allow_html=True,
                                )
                                final_score_txt = _fmt_score(sub.get("final_score"))
                                lec_score_txt = _fmt_score(sub.get("lecturer_score"))
                                ira_txt = _fmt_score(sub.get("inter_rater_agreement"))
                                st.markdown(
                                    f"<div style='padding:14px 16px;background:#DCFCE7;border:1px solid #BBF7D0;border-radius:12px;'>"
                                    f"<div style='font-weight:800;font-size:1.15rem;color:#15803D;'>Điểm cuối: {final_score_txt}</div>"
                                    f"<div style='font-size:0.84rem;color:#166534;margin-top:4px;'>Điểm GV: {lec_score_txt} • Độ lệch AI–GV: {ira_txt}</div>"
                                    f"</div>",
                                    unsafe_allow_html=True,
                                )
                                if sub.get("lecturer_feedback"):
                                    st.markdown("<div style='height:8px;'></div>", unsafe_allow_html=True)
                                    st.caption(f"Nhận xét: {sub['lecturer_feedback']}")

    with tab_placement:
        if not assign_ok:
            st.warning("Không tải được danh sách bài tập gợi ý. Vẫn có thể điều chỉnh trình độ CEFR mà không ghi đè bài tập gợi ý hiện tại.")
        pl_res = cached_api_get("/admin/placement-results")
        if pl_res is None:
            st.info("Không kết nối được tới API kết quả kiểm tra.")
        elif pl_res[0] != 200:
            st.error(str(pl_res[1] or "Không thể tải danh sách bài test."))
        else:
            records = pl_res[1] if isinstance(pl_res[1], list) else []
            valid_records = [r for r in records if isinstance(r, dict) and r.get("submission_id")]
            if not valid_records:
                st.markdown(
                    render_empty_state(
                        "Chưa có kết quả Placement Test",
                        "Khi học viên hoàn thành bài kiểm tra phân loại trình độ, kết quả sẽ hiển thị tại đây để bạn điều chỉnh.",
                        icon="🎯",
                    ),
                    unsafe_allow_html=True,
                )
            else:
                all_assign_ids = list(assign_map.keys())
                for rec in valid_records:
                    rec_sub_id = str(rec.get("submission_id"))
                    rec_name = str(rec.get("full_name") or "Học viên")
                    rec_email = str(rec.get("email") or "")
                    rec_ai_lvl = str(rec.get("ai_recommended_level") or "—")
                    rec_cur_lvl = str(rec.get("current_level") or "B1")
                    score_pct = float(rec.get("score_percent") or 0.0)
                    correct_cnt = int(rec.get("correct_count") or 0)
                    total_q = int(rec.get("total_questions") or 0)

                    with st.container(border=True):
                        top_l, top_r = st.columns([3, 1.4])
                        with top_l:
                            st.markdown(f"**{html.escape(rec_name)}** ({html.escape(rec_email)})")
                            st.markdown(
                                f"<span class='soft-pill' style='background:#EEF2FF;color:#4338CA;'>AI đề xuất: {html.escape(rec_ai_lvl)}</span> "
                                f"<span class='soft-pill' style='background:#DCFCE7;color:#15803D;margin-left:6px;'>Level hiện tại: {html.escape(rec_cur_lvl)}</span>",
                                unsafe_allow_html=True,
                            )
                        with top_r:
                            st.metric(
                                "Điểm Test",
                                f"{score_pct:.1f}%",
                                f"{correct_cnt}/{total_q} đúng",
                            )

                        skill_scores = rec.get("skill_scores") if isinstance(rec.get("skill_scores"), dict) else {}
                        if skill_scores:
                            sk_colors = {
                                "SPEAKING": "#0EA5E9",
                                "LISTENING": "#F59E0B",
                                "READING": "#10B981",
                                "WRITING": "#4F46E5",
                            }
                            sk_cols = st.columns(min(4, max(1, len(skill_scores))))
                            for col_obj, (sk, sc) in zip(sk_cols, skill_scores.items()):
                                try:
                                    val_f = float(sc)
                                except (TypeError, ValueError):
                                    val_f = 0.0
                                with col_obj:
                                    st.markdown(
                                        render_mini_progress_bar(str(sk), val_f, sk_colors.get(str(sk).upper(), "#4F46E5"), suffix="%"),
                                        unsafe_allow_html=True,
                                    )

                        with st.expander("Xem chi tiết câu đúng / sai"):
                            q_results = rec.get("question_results") if isinstance(rec.get("question_results"), list) else []
                            for idx, qr in enumerate(q_results, start=1):
                                if not isinstance(qr, dict):
                                    continue
                                mark = "✅" if qr.get("is_correct") else "❌"
                                st.markdown(
                                    f"{mark} **Câu {idx} ({qr.get('skill_type', '')} • {qr.get('cefr_level', '')}):** {qr.get('prompt', '')}"
                                )
                                st.caption(f"Giải thích: {qr.get('explanation', '')}")

                        with st.form(f"adjust_pl_{rec_sub_id}"):
                            c_lv, c_rec = st.columns([1, 2.5])
                            default_lv = str(rec.get("lecturer_adjusted_level") or rec_cur_lvl or "B1").upper()
                            with c_lv:
                                new_level = st.selectbox(
                                    "Điều chỉnh Level",
                                    CEFR_LEVELS,
                                    index=CEFR_LEVELS.index(default_lv) if default_lv in CEFR_LEVELS else 2,
                                    key=f"pl_lv_{rec_sub_id}",
                                )
                            with c_rec:
                                raw_recs = rec.get("recommended_assignment_ids")
                                default_recs = [str(rid) for rid in (raw_recs if isinstance(raw_recs, list) else []) if str(rid) in assign_map]
                                selected_recs = st.multiselect(
                                    "Bài tập gợi ý cho học viên",
                                    options=all_assign_ids,
                                    default=default_recs,
                                    disabled=not assign_ok,
                                    format_func=lambda aid: f"[{assign_map[aid].get('skill_type', '')}] {assign_map[aid].get('title', '')}",
                                    key=f"pl_recs_{rec_sub_id}",
                                )
                            note = st.text_input(
                                "Nhận xét Giảng viên / Admin",
                                value=str(rec.get("lecturer_note") or ""),
                                key=f"pl_note_{rec_sub_id}",
                            )
                            if st.form_submit_button("Lưu điều chỉnh trình độ & gợi ý", type="primary"):
                                payload: dict[str, object] = {
                                    "adjusted_level": new_level,
                                    "lecturer_note": note,
                                }
                                if assign_ok:
                                    payload["recommended_assignment_ids"] = selected_recs or None
                                with st.spinner("Đang cập nhật trình độ học viên..."):
                                    adj_resp = safe_api_request(
                                        "PUT",
                                        f"/admin/placement-results/{rec_sub_id}/adjust",
                                        json=payload,
                                    )
                                if adj_resp and adj_resp.status_code == 200:
                                    st.session_state.pop(f"pl_recs_{rec_sub_id}", None)
                                    push_toast(f"Đã cập nhật trình độ {rec_name} → {new_level}!", icon="🎯")
                                    st.rerun()
                                elif adj_resp is not None:
                                    st.error(extract_api_error(adj_resp, "Lỗi cập nhật trình độ."))


if __name__ == "__main__":
    st.set_page_config(page_title="Co-Grading - Chấm điểm song song", page_icon="⚖️", layout="wide")
    apply_portal_styles()
    _online, _label = render_sidebar(active_page="co_grading")
    render_page(_online, _label)
