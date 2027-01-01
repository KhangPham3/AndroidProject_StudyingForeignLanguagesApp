import html
import json

import streamlit as st

from api_client import extract_api_error, require_lecturer_session, safe_api_request, safe_json
from theme import apply_studio_theme, render_skill_badge

st.set_page_config(page_title="Bài tập & Học liệu", layout="wide")
require_lecturer_session()

apply_studio_theme("Ngân hàng Bài tập & Học liệu IPA")

SKILLS = ["LISTENING", "READING", "WRITING", "SPEAKING"]
CEFR_LEVELS = ["A1", "A2", "B1", "B2", "C1", "C2"]
TIER_LABELS = {
    "A1": ("Easy", "#ECFDF5", "#047857"),
    "A2": ("Easy", "#ECFDF5", "#047857"),
    "B1": ("Normal", "#EFF6FF", "#2563EB"),
    "B2": ("Normal", "#EFF6FF", "#2563EB"),
    "C1": ("Hard", "#FFF1F2", "#BE123C"),
    "C2": ("Hard", "#FFF1F2", "#BE123C"),
}


def render_difficulty_pill(level: str) -> str:
    lvl = (level or "B1").upper()
    tier, bg, fg = TIER_LABELS.get(lvl, ("Normal", "#EFF6FF", "#2563EB"))
    return f"<span class='soft-pill' style='background:{bg};color:{fg};margin-left:6px;'>{html.escape(tier)} • {html.escape(lvl)}</span>"


def validate_reference_answers(skill_type: str, ref_dict: dict) -> str | None:
    if skill_type == "SPEAKING" and not str(ref_dict.get("expected_text") or "").strip():
        return "Bài SPEAKING cần khóa JSON 'expected_text' không rỗng."
    if skill_type in ("READING", "LISTENING"):
        accepted = ref_dict.get("accepted_answers")
        if not isinstance(accepted, list) or not any(str(x).strip() for x in accepted):
            return f"Bài {skill_type} cần khóa JSON 'accepted_answers' là danh sách đáp án hợp lệ."
    return None


SKILL_REF_TEMPLATES = {
    "SPEAKING": '{"expected_text": "I think this weather is wonderful.", "target_phonemes": ["θ", "ð"]}',
    "LISTENING": '{"accepted_answers": ["Every morning I review my flashcards"]}',
    "READING": '{"accepted_answers": ["spaced repetition"]}',
    "WRITING": '{"topic": "Benefits of spaced repetition", "sample_essay": "", "min_words": 60, "max_words": 200}',
}

tab_assign, tab_items = st.tabs(["Bài tập 4 Kỹ năng", "Học liệu IPA"])

with tab_assign:
    c_filter, c_add = st.columns([2, 1])
    with c_filter:
        filter_skill = st.selectbox("Kỹ năng", ["ALL", *SKILLS], label_visibility="collapsed")
    with c_add:
        with st.expander("Thêm bài tập mới", expanded=False):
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
                title = st.text_input("Tiêu đề")
                content_prompt = st.text_area("Đề bài")
                media_url = st.text_input("Media URL (tùy chọn)")
                ref_json_str = st.text_area("Đáp án / Rubric (JSON)", value=SKILL_REF_TEMPLATES["WRITING"])
                if st.form_submit_button("Lưu bài tập", type="primary"):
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
                                    st.success("Đã tạo bài tập.")
                                    st.rerun()
                                elif resp is not None:
                                    st.error(extract_api_error(resp, f"Lỗi tạo bài tập ({resp.status_code})"))
                    except json.JSONDecodeError:
                        st.error("JSON không hợp lệ.")

    params = {"skill_type": filter_skill} if filter_skill != "ALL" else None
    list_resp = safe_api_request("GET", "/assignments", params=params)

    if list_resp and list_resp.status_code == 200:
        assignments = safe_json(list_resp, [])
        if not isinstance(assignments, list):
            assignments = []
        st.caption(f"Hiển thị {len(assignments)} bài tập")
        for item in assignments:
            with st.container(border=True):
                cols = st.columns([5.5, 1])
                with cols[0]:
                    ref_data = item.get("reference_answers") if isinstance(item.get("reference_answers"), dict) else {}
                    diff_lvl = str(ref_data.get("difficulty_level") or "B1")
                    ex_type = str(ref_data.get("exercise_type") or "").strip()
                    raw_tags = ref_data.get("tags")
                    item_tags = [str(t).strip() for t in raw_tags if str(t).strip()] if isinstance(raw_tags, list) else []
                    ex_pill = (
                        f"<span class='soft-pill' style='background:#EEF3FA;color:#475569;margin-left:6px;'>{html.escape(ex_type)}</span>"
                        if ex_type
                        else ""
                    )
                    tags_html = "".join(
                        f"<span class='soft-pill' style='background:#F0FDF4;color:#047857;margin-left:5px;'>#{html.escape(t)}</span>"
                        for t in item_tags[:4]
                    )
                    st.markdown(
                        f"{render_skill_badge(item['skill_type'])}{render_difficulty_pill(diff_lvl)}{ex_pill}{tags_html} "
                        f"<span style='font-weight:600;font-size:1rem;margin-left:6px;'>{html.escape(str(item['title']))}</span>",
                        unsafe_allow_html=True,
                    )
                    st.caption(item["content_prompt"])
                with cols[1]:
                    confirm_key = f"confirm_del_a_{item['assignment_id']}"
                    if st.session_state.get(confirm_key):
                        if st.button("Xác nhận", key=f"yes_del_a_{item['assignment_id']}", type="primary", use_container_width=True):
                            del_resp = safe_api_request("DELETE", f"/admin/assignments/{item['assignment_id']}")
                            st.session_state.pop(confirm_key, None)
                            if del_resp and del_resp.status_code == 204:
                                st.rerun()
                            elif del_resp is not None:
                                st.error(extract_api_error(del_resp, f"Lỗi xóa ({del_resp.status_code})"))
                        if st.button("Hủy", key=f"no_del_a_{item['assignment_id']}", use_container_width=True):
                            st.session_state.pop(confirm_key, None)
                            st.rerun()
                    elif st.button("Xóa", key=f"del_a_{item['assignment_id']}", use_container_width=True):
                        st.session_state[confirm_key] = True
                        st.rerun()

                with st.expander("Chỉnh sửa"):
                    with st.form(f"edit_a_{item['assignment_id']}"):
                        ec1, ec2, ec3 = st.columns(3)
                        with ec1:
                            e_skill = st.selectbox(
                                "Kỹ năng",
                                SKILLS,
                                index=SKILLS.index(item["skill_type"]) if item["skill_type"] in SKILLS else 0,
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
                        e_title = st.text_input("Tiêu đề", value=item["title"])
                        e_prompt = st.text_area("Đề bài", value=item["content_prompt"])
                        e_ref = st.text_area(
                            "Đáp án / Rubric (JSON)",
                            value=json.dumps(item["reference_answers"], ensure_ascii=False),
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
                                        upd = safe_api_request(
                                            "PUT",
                                            f"/admin/assignments/{item['assignment_id']}",
                                            json={
                                                "skill_type": e_skill,
                                                "title": e_title.strip(),
                                                "content_prompt": e_prompt.strip(),
                                                "reference_answers": ref_parsed,
                                            },
                                        )
                                        if upd and upd.status_code == 200:
                                            st.success("Đã cập nhật.")
                                            st.rerun()
                                        elif upd is not None:
                                            st.error(extract_api_error(upd, f"Lỗi cập nhật ({upd.status_code})"))
                            except json.JSONDecodeError:
                                st.error("JSON không hợp lệ.")
    elif list_resp is not None:
        st.error(extract_api_error(list_resp, "Không thể tải bài tập."))

with tab_items:
    with st.expander("Thêm học liệu IPA mới", expanded=False):
        with st.form("create_item_form"):
            i_text = st.text_input("Câu / Từ tiếng Anh")
            i_ipa = st.text_input("Phiên âm IPA (VD: /aɪ θɪŋk/)")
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
            if st.form_submit_button("Lưu học liệu", type="primary"):
                if not i_text.strip() or not i_ipa.strip():
                    st.error("Câu/từ tiếng Anh và phiên âm IPA không được để trống.")
                else:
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
                        st.success("Đã thêm học liệu.")
                        st.rerun()
                    elif resp is not None:
                        st.error(extract_api_error(resp, f"Lỗi thêm học liệu ({resp.status_code})"))

    items_resp = safe_api_request("GET", "/learning-items")
    if items_resp and items_resp.status_code == 200:
        items = safe_json(items_resp, [])
        if not isinstance(items, list):
            items = []
        st.caption(f"Tổng số {len(items)} thẻ học liệu IPA")
        for li in items:
            with st.container(border=True):
                c1, c2 = st.columns([5.5, 1])
                with c1:
                    st.markdown(
                        f"{render_difficulty_pill(li['difficulty_level'])} "
                        f"<span class='soft-pill' style='background:#EEF3FA;color:#64748B;margin:0 6px;'>{html.escape(str(li['topic_tag']))}</span>"
                        f"<span style='font-weight:600;'>{html.escape(str(li['content_text']))}</span>",
                        unsafe_allow_html=True,
                    )
                    st.caption(li["ipa_transcription"])
                with c2:
                    li_confirm_key = f"confirm_del_li_{li['item_id']}"
                    if st.session_state.get(li_confirm_key):
                        if st.button("Xác nhận", key=f"yes_del_li_{li['item_id']}", type="primary", use_container_width=True):
                            d_resp = safe_api_request("DELETE", f"/admin/learning-items/{li['item_id']}")
                            st.session_state.pop(li_confirm_key, None)
                            if d_resp and d_resp.status_code == 204:
                                st.rerun()
                            elif d_resp is not None:
                                st.error(extract_api_error(d_resp, f"Lỗi xóa học liệu ({d_resp.status_code})"))
                        if st.button("Hủy", key=f"no_del_li_{li['item_id']}", use_container_width=True):
                            st.session_state.pop(li_confirm_key, None)
                            st.rerun()
                    elif st.button("Xóa", key=f"del_li_{li['item_id']}", use_container_width=True):
                        st.session_state[li_confirm_key] = True
                        st.rerun()

                with st.expander("Chỉnh sửa"):
                    with st.form(f"edit_li_{li['item_id']}"):
                        el_text = st.text_input("Câu / Từ tiếng Anh", value=li["content_text"])
                        el_ipa = st.text_input("Phiên âm IPA", value=li["ipa_transcription"])
                        el_c1, el_c2 = st.columns(2)
                        with el_c1:
                            cur_li_lvl = str(li["difficulty_level"]).upper()
                            el_lvl = st.selectbox(
                                "Trình độ",
                                CEFR_LEVELS,
                                index=CEFR_LEVELS.index(cur_li_lvl) if cur_li_lvl in CEFR_LEVELS else 0,
                                format_func=lambda lv: f"{TIER_LABELS[lv][0]} ({lv})",
                            )
                        with el_c2:
                            el_topic = st.text_input("Chủ đề", value=li["topic_tag"])
                        el_audio = st.text_input("Audio URL (tùy chọn)", value=li.get("sample_audio_url") or "")
                        if st.form_submit_button("Cập nhật học liệu", type="primary"):
                            if not el_text.strip() or not el_ipa.strip():
                                st.error("Câu/từ tiếng Anh và phiên âm IPA không được để trống.")
                            else:
                                upd_li = safe_api_request(
                                    "PUT",
                                    f"/admin/learning-items/{li['item_id']}",
                                    json={
                                        "content_text": el_text.strip(),
                                        "ipa_transcription": el_ipa.strip(),
                                        "difficulty_level": el_lvl,
                                        "topic_tag": el_topic.strip() or "general",
                                        "sample_audio_url": el_audio.strip() or None,
                                    },
                                )
                                if upd_li and upd_li.status_code == 200:
                                    st.success("Đã cập nhật học liệu.")
                                    st.rerun()
                                elif upd_li is not None:
                                    st.error(extract_api_error(upd_li, f"Lỗi cập nhật học liệu ({upd_li.status_code})"))
    elif items_resp is not None:
        st.error(extract_api_error(items_resp, "Không thể tải học liệu."))
