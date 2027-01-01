import html
import json

import streamlit as st

from api_client import cached_api_get, extract_api_error, require_lecturer_session, safe_api_request
from ui_styles import (
    apply_portal_styles,
    flush_toast,
    push_toast,
    render_empty_state,
    render_page_header,
    render_sidebar,
    render_skill_badge,
)

SKILLS = ["LISTENING", "READING", "WRITING", "SPEAKING"]
CEFR_LEVELS = ["A1", "A2", "B1", "B2", "C1", "C2"]
TIER_LABELS = {
    "A1": ("Easy", "#DCFCE7", "#15803D"),
    "A2": ("Easy", "#DCFCE7", "#15803D"),
    "B1": ("Normal", "#EEF2FF", "#4338CA"),
    "B2": ("Normal", "#EEF2FF", "#4338CA"),
    "C1": ("Hard", "#FEE2E2", "#B91C1C"),
    "C2": ("Hard", "#FEE2E2", "#B91C1C"),
}

SKILL_REF_TEMPLATES = {
    "SPEAKING": '{"expected_text": "I think this weather is wonderful.", "target_phonemes": ["θ", "ð"]}',
    "LISTENING": '{"accepted_answers": ["Every morning I review my flashcards"]}',
    "READING": '{"accepted_answers": ["spaced repetition"]}',
    "WRITING": '{"topic": "Benefits of spaced repetition", "sample_essay": "", "min_words": 60, "max_words": 200}',
}


def render_difficulty_pill(level: str) -> str:
    lvl = (level or "B1").upper()
    tier, bg, fg = TIER_LABELS.get(lvl, ("Normal", "#EEF2FF", "#4338CA"))
    return (
        f"<span class='soft-pill' style='background:{bg};color:{fg};margin-left:6px;'>"
        f"{html.escape(tier)} • {html.escape(lvl)}</span>"
    )


def validate_reference_answers(skill_type: str, ref_dict: dict) -> str | None:
    if skill_type == "SPEAKING" and not str(ref_dict.get("expected_text") or "").strip():
        return "Bài SPEAKING cần khóa JSON 'expected_text' không rỗng."
    if skill_type in ("READING", "LISTENING"):
        accepted = ref_dict.get("accepted_answers")
        if not isinstance(accepted, list) or not any(str(x).strip() for x in accepted):
            return f"Bài {skill_type} cần khóa JSON 'accepted_answers' là danh sách đáp án hợp lệ."
    return None


def render_page(is_online: bool = True, health_label: str = "") -> None:
    require_lecturer_session()
    render_page_header(
        "Assignments - Bài tập & Học liệu IPA",
        subtitle="Quản lý bài tập 4 kỹ năng Nghe–Nói–Đọc–Viết, thẻ tag CEFR và kho câu luyện phát âm IPA.",
        badge=f"Backend {'Online' if is_online else 'Offline'}",
        badge_online=is_online,
    )
    flush_toast()

    tab_assign, tab_items = st.tabs(["Bài tập 4 Kỹ năng", "Học liệu IPA"])

    with tab_assign:
        c_search, c_filter = st.columns([2.2, 1.0], vertical_alignment="bottom")
        with c_search:
            search_assign = st.text_input(
                "Tìm bài tập",
                placeholder="Tìm theo tiêu đề, đề bài hoặc thẻ tag...",
                key="search_assign_input",
            ).strip().lower()
        with c_filter:
            filter_skill = st.selectbox(
                "Lọc kỹ năng",
                ["ALL", *SKILLS],
                format_func=lambda s: "Tất cả kỹ năng" if s == "ALL" else s,
                key="assign_skill_filter",
            )

        with st.expander("➕ Thêm bài tập mới", expanded=False):
            with st.form("create_assignment_form"):
                skill_type = st.selectbox("Kỹ năng", SKILLS)
                c_lv, c_ex = st.columns(2)
                with c_lv:
                    assign_level = st.selectbox(
                        "Độ khó (Level)",
                        CEFR_LEVELS,
                        index=2,
                        format_func=lambda lv: f"{TIER_LABELS[lv][0]} ({lv})",
                    )
                with c_ex:
                    exercise_type = st.text_input("Loại bài", placeholder="VD: Dictation, Gap-Fill, Essay, IPA")
                tags_csv = st.text_input("Thẻ tag (cách nhau dấu phẩy)", placeholder="VD: listening, daily, a2")
                title = st.text_input("Tiêu đề *")
                content_prompt = st.text_area("Đề bài *")
                media_url = st.text_input("Media URL (tùy chọn)")
                ref_json_str = st.text_area("Đáp án / Rubric (JSON)", value=SKILL_REF_TEMPLATES["WRITING"])
                if st.form_submit_button("Lưu bài tập", type="primary", use_container_width=True):
                    try:
                        ref_dict = json.loads(ref_json_str) if ref_json_str.strip() else {}
                        if not isinstance(ref_dict, dict):
                            st.error("Đáp án / Rubric phải là một đối tượng JSON ({...}).")
                        elif not title.strip() or not content_prompt.strip():
                            st.error("Tiêu đề và đề bài không được để trống.")
                        else:
                            validation_err = validate_reference_answers(skill_type, ref_dict)
                            if validation_err:
                                st.error(validation_err)
                            else:
                                ref_dict["difficulty_level"] = assign_level
                                if exercise_type.strip():
                                    ref_dict["exercise_type"] = exercise_type.strip()
                                parsed_tags = [t.strip() for t in tags_csv.split(",") if t.strip()]
                                if parsed_tags:
                                    ref_dict["tags"] = parsed_tags
                                with st.spinner("Đang lưu bài tập mới..."):
                                    resp = safe_api_request(
                                        "POST",
                                        "/admin/assignments",
                                        json={
                                            "skill_type": skill_type,
                                            "title": title.strip(),
                                            "content_prompt": content_prompt.strip(),
                                            "media_url": media_url.strip() or None,
                                            "reference_answers": ref_dict,
                                        },
                                    )
                                if resp and resp.status_code == 201:
                                    push_toast("Đã tạo bài tập mới!", icon="✅")
                                    st.rerun()
                                elif resp is not None:
                                    st.error(extract_api_error(resp, f"Lỗi tạo bài tập ({resp.status_code})"))
                    except json.JSONDecodeError:
                        st.error("JSON không hợp lệ.")

        params = {"skill_type": filter_skill} if filter_skill != "ALL" else None
        list_res = cached_api_get("/assignments", params=params)

        if list_res is not None and list_res[0] == 200:
            assignments = list_res[1] if isinstance(list_res[1], list) else []
            valid_assignments = [a for a in assignments if isinstance(a, dict) and a.get("assignment_id")]
            if search_assign:
                filtered_assignments = []
                for a in valid_assignments:
                    ref_d = a.get("reference_answers") if isinstance(a.get("reference_answers"), dict) else {}
                    raw_t = ref_d.get("tags")
                    tags_str = " ".join(str(x) for x in raw_t) if isinstance(raw_t, list) else ""
                    haystack = f"{a.get('title', '')} {a.get('content_prompt', '')} {tags_str}".lower()
                    if search_assign in haystack:
                        filtered_assignments.append(a)
            else:
                filtered_assignments = valid_assignments

            st.caption(f"Hiển thị {len(filtered_assignments)} / {len(valid_assignments)} bài tập")

            if not filtered_assignments:
                st.markdown(
                    render_empty_state(
                        "Không tìm thấy bài tập phù hợp",
                        "Thử thay đổi bộ lọc kỹ năng, từ khóa tìm kiếm hoặc tạo bài tập mới ở phía trên.",
                        icon="📚",
                    ),
                    unsafe_allow_html=True,
                )
            else:
                for item in filtered_assignments:
                    aid = str(item.get("assignment_id"))
                    a_skill = str(item.get("skill_type") or "WRITING")
                    a_title = str(item.get("title") or "Không tiêu đề")
                    a_prompt = str(item.get("content_prompt") or "")
                    ref_data = item.get("reference_answers") if isinstance(item.get("reference_answers"), dict) else {}
                    diff_lvl = str(ref_data.get("difficulty_level") or "B1")
                    ex_type = str(ref_data.get("exercise_type") or "").strip()
                    raw_tags = ref_data.get("tags")
                    item_tags = [str(t).strip() for t in raw_tags if str(t).strip()] if isinstance(raw_tags, list) else []

                    with st.container(border=True):
                        cols = st.columns([5.3, 1.1])
                        with cols[0]:
                            ex_pill = (
                                f"<span class='soft-pill' style='background:#F1F5F9;color:#475569;margin-left:6px;'>{html.escape(ex_type)}</span>"
                                if ex_type
                                else ""
                            )
                            tags_html = "".join(
                                f"<span class='soft-pill' style='background:#DCFCE7;color:#15803D;margin-left:5px;'>#{html.escape(t)}</span>"
                                for t in item_tags[:4]
                            )
                            st.markdown(
                                f"{render_skill_badge(a_skill)}{render_difficulty_pill(diff_lvl)}{ex_pill}{tags_html} "
                                f"<span style='font-weight:700;font-size:1rem;margin-left:6px;color:#0F172A;'>{html.escape(a_title)}</span>",
                                unsafe_allow_html=True,
                            )
                            st.caption(a_prompt)
                        with cols[1]:
                            confirm_key = f"confirm_del_a_{aid}"
                            if st.session_state.get(confirm_key):
                                if st.button("Xác nhận", key=f"yes_del_a_{aid}", type="primary", use_container_width=True):
                                    with st.spinner("Đang xóa..."):
                                        del_resp = safe_api_request("DELETE", f"/admin/assignments/{aid}")
                                    st.session_state.pop(confirm_key, None)
                                    if del_resp and del_resp.status_code == 204:
                                        push_toast("Đã xóa bài tập.", icon="🗑️")
                                        st.rerun()
                                    elif del_resp is not None:
                                        st.error(extract_api_error(del_resp, f"Lỗi xóa ({del_resp.status_code})"))
                                if st.button("Hủy", key=f"no_del_a_{aid}", use_container_width=True):
                                    st.session_state.pop(confirm_key, None)
                                    st.rerun()
                            elif st.button("Xóa", key=f"del_a_{aid}", use_container_width=True):
                                st.session_state[confirm_key] = True
                                st.rerun()

                        with st.expander("Chỉnh sửa"):
                            with st.form(f"edit_a_{aid}"):
                                ec1, ec2, ec3 = st.columns(3)
                                with ec1:
                                    e_skill = st.selectbox(
                                        "Kỹ năng",
                                        SKILLS,
                                        index=SKILLS.index(a_skill) if a_skill in SKILLS else 0,
                                    )
                                with ec2:
                                    e_level = st.selectbox(
                                        "Level CEFR",
                                        CEFR_LEVELS,
                                        index=CEFR_LEVELS.index(diff_lvl.upper()) if diff_lvl.upper() in CEFR_LEVELS else 2,
                                        format_func=lambda lv: f"{TIER_LABELS[lv][0]} ({lv})",
                                    )
                                with ec3:
                                    e_ex_type = st.text_input("Loại bài", value=ex_type)
                                e_tags = st.text_input("Thẻ tag (dấu phẩy)", value=", ".join(item_tags))
                                e_title = st.text_input("Tiêu đề", value=a_title)
                                e_prompt = st.text_area("Đề bài", value=a_prompt)
                                e_ref = st.text_area(
                                    "Đáp án / Rubric (JSON)",
                                    value=json.dumps(ref_data, ensure_ascii=False),
                                )
                                if st.form_submit_button("Cập nhật", type="primary"):
                                    try:
                                        ref_parsed = json.loads(e_ref) if e_ref.strip() else {}
                                        if not isinstance(ref_parsed, dict):
                                            st.error("Đáp án / Rubric phải là một đối tượng JSON ({...}).")
                                        elif not e_title.strip() or not e_prompt.strip():
                                            st.error("Tiêu đề và đề bài không được để trống.")
                                        else:
                                            validation_err = validate_reference_answers(e_skill, ref_parsed)
                                            if validation_err:
                                                st.error(validation_err)
                                            else:
                                                ref_parsed["difficulty_level"] = e_level
                                                if e_ex_type.strip():
                                                    ref_parsed["exercise_type"] = e_ex_type.strip()
                                                else:
                                                    ref_parsed.pop("exercise_type", None)
                                                parsed_e_tags = [t.strip() for t in e_tags.split(",") if t.strip()]
                                                if parsed_e_tags:
                                                    ref_parsed["tags"] = parsed_e_tags
                                                else:
                                                    ref_parsed.pop("tags", None)
                                                with st.spinner("Đang cập nhật bài tập..."):
                                                    upd = safe_api_request(
                                                        "PUT",
                                                        f"/admin/assignments/{aid}",
                                                        json={
                                                            "skill_type": e_skill,
                                                            "title": e_title.strip(),
                                                            "content_prompt": e_prompt.strip(),
                                                            "reference_answers": ref_parsed,
                                                        },
                                                    )
                                                if upd and upd.status_code == 200:
                                                    push_toast("Đã cập nhật bài tập!", icon="✅")
                                                    st.rerun()
                                                elif upd is not None:
                                                    st.error(extract_api_error(upd, f"Lỗi cập nhật ({upd.status_code})"))
                                    except json.JSONDecodeError:
                                        st.error("JSON không hợp lệ.")
        elif list_res is not None:
            st.error(str(list_res[1] or "Không thể tải bài tập."))

    with tab_items:
        search_item = st.text_input(
            "Tìm học liệu IPA",
            placeholder="Tìm theo từ/câu tiếng Anh, phiên âm IPA hoặc chủ đề...",
            key="search_item_input",
        ).strip().lower()

        with st.expander("➕ Thêm học liệu IPA mới", expanded=False):
            with st.form("create_item_form"):
                i_text = st.text_input("Câu / Từ tiếng Anh *")
                i_ipa = st.text_input("Phiên âm IPA * (VD: /aɪ θɪŋk/)")
                c_lv, c_tp = st.columns(2)
                with c_lv:
                    i_level = st.selectbox(
                        "Trình độ",
                        CEFR_LEVELS,
                        format_func=lambda lv: f"{TIER_LABELS[lv][0]} ({lv})",
                    )
                with c_tp:
                    i_topic = st.text_input("Chủ đề", value="general")
                i_audio = st.text_input("Audio URL (tùy chọn)")
                if st.form_submit_button("Lưu học liệu", type="primary", use_container_width=True):
                    if not i_text.strip() or not i_ipa.strip():
                        st.error("Câu/từ tiếng Anh và phiên âm IPA không được để trống.")
                    else:
                        with st.spinner("Đang lưu học liệu IPA..."):
                            resp = safe_api_request(
                                "POST",
                                "/admin/learning-items",
                                json={
                                    "content_text": i_text.strip(),
                                    "ipa_transcription": i_ipa.strip(),
                                    "difficulty_level": i_level,
                                    "topic_tag": i_topic.strip() or "general",
                                    "sample_audio_url": i_audio.strip() or None,
                                },
                            )
                        if resp and resp.status_code == 201:
                            push_toast("Đã thêm học liệu IPA mới!", icon="✅")
                            st.rerun()
                        elif resp is not None:
                            st.error(extract_api_error(resp, f"Lỗi thêm học liệu ({resp.status_code})"))

        items_res = cached_api_get("/learning-items")
        if items_res is not None and items_res[0] == 200:
            items = items_res[1] if isinstance(items_res[1], list) else []
            valid_items = [li for li in items if isinstance(li, dict) and li.get("item_id")]
            if search_item:
                filtered_items = [
                    li for li in valid_items
                    if search_item in f"{li.get('content_text', '')} {li.get('ipa_transcription', '')} {li.get('topic_tag', '')}".lower()
                ]
            else:
                filtered_items = valid_items

            st.caption(f"Hiển thị {len(filtered_items)} / {len(valid_items)} thẻ học liệu IPA")

            if not filtered_items:
                st.markdown(
                    render_empty_state(
                        "Chưa có học liệu IPA phù hợp",
                        "Thử thay đổi từ khóa tìm kiếm hoặc thêm thẻ học liệu IPA mới.",
                        icon="🗣️",
                    ),
                    unsafe_allow_html=True,
                )
            else:
                for li in filtered_items:
                    li_id = str(li.get("item_id"))
                    li_lvl = str(li.get("difficulty_level") or "A1")
                    li_topic = str(li.get("topic_tag") or "general")
                    li_text = str(li.get("content_text") or "")
                    li_ipa = str(li.get("ipa_transcription") or "")
                    li_audio = str(li.get("sample_audio_url") or "")

                    with st.container(border=True):
                        c1, c2 = st.columns([5.3, 1.1])
                        with c1:
                            st.markdown(
                                f"{render_difficulty_pill(li_lvl)} "
                                f"<span class='soft-pill' style='background:#F1F5F9;color:#475569;margin:0 6px;'>{html.escape(li_topic)}</span>"
                                f"<span style='font-weight:700;color:#0F172A;'>{html.escape(li_text)}</span>",
                                unsafe_allow_html=True,
                            )
                            st.markdown(
                                f"<span class='ipa-code-pill'>{html.escape(li_ipa)}</span>",
                                unsafe_allow_html=True,
                            )
                        with c2:
                            li_confirm_key = f"confirm_del_li_{li_id}"
                            if st.session_state.get(li_confirm_key):
                                if st.button("Xác nhận", key=f"yes_del_li_{li_id}", type="primary", use_container_width=True):
                                    with st.spinner("Đang xóa..."):
                                        d_resp = safe_api_request("DELETE", f"/admin/learning-items/{li_id}")
                                    st.session_state.pop(li_confirm_key, None)
                                    if d_resp and d_resp.status_code == 204:
                                        push_toast("Đã xóa thẻ học liệu IPA.", icon="🗑️")
                                        st.rerun()
                                    elif d_resp is not None:
                                        st.error(extract_api_error(d_resp, f"Lỗi xóa học liệu ({d_resp.status_code})"))
                                if st.button("Hủy", key=f"no_del_li_{li_id}", use_container_width=True):
                                    st.session_state.pop(li_confirm_key, None)
                                    st.rerun()
                            elif st.button("Xóa", key=f"del_li_{li_id}", use_container_width=True):
                                st.session_state[li_confirm_key] = True
                                st.rerun()

                        with st.expander("Chỉnh sửa"):
                            with st.form(f"edit_li_{li_id}"):
                                el_text = st.text_input("Câu / Từ tiếng Anh", value=li_text)
                                el_ipa = st.text_input("Phiên âm IPA", value=li_ipa)
                                el_c1, el_c2 = st.columns(2)
                                with el_c1:
                                    cur_li_lvl = li_lvl.upper()
                                    el_lvl = st.selectbox(
                                        "Trình độ",
                                        CEFR_LEVELS,
                                        index=CEFR_LEVELS.index(cur_li_lvl) if cur_li_lvl in CEFR_LEVELS else 0,
                                        format_func=lambda lv: f"{TIER_LABELS[lv][0]} ({lv})",
                                    )
                                with el_c2:
                                    el_topic = st.text_input("Chủ đề", value=li_topic)
                                el_audio = st.text_input("Audio URL (tùy chọn)", value=li_audio)
                                if st.form_submit_button("Cập nhật học liệu", type="primary"):
                                    if not el_text.strip() or not el_ipa.strip():
                                        st.error("Câu/từ tiếng Anh và phiên âm IPA không được để trống.")
                                    else:
                                        with st.spinner("Đang cập nhật học liệu..."):
                                            upd_li = safe_api_request(
                                                "PUT",
                                                f"/admin/learning-items/{li_id}",
                                                json={
                                                    "content_text": el_text.strip(),
                                                    "ipa_transcription": el_ipa.strip(),
                                                    "difficulty_level": el_lvl,
                                                    "topic_tag": el_topic.strip() or "general",
                                                    "sample_audio_url": el_audio.strip() or None,
                                                },
                                            )
                                        if upd_li and upd_li.status_code == 200:
                                            push_toast("Đã cập nhật học liệu IPA!", icon="✅")
                                            st.rerun()
                                        elif upd_li is not None:
                                            st.error(extract_api_error(upd_li, f"Lỗi cập nhật học liệu ({upd_li.status_code})"))
        elif items_res is not None:
            st.error(str(items_res[1] or "Không thể tải học liệu."))


if __name__ == "__main__":
    st.set_page_config(page_title="Assignments - Bài tập & Học liệu", page_icon="📚", layout="wide")
    apply_portal_styles()
    _online, _label = render_sidebar(active_page="assignments")
    render_page(_online, _label)
