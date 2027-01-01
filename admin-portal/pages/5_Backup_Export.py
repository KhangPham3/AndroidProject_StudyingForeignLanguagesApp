import json
import re
from typing import Any

import pandas as pd
import streamlit as st

from api_client import extract_api_error, require_lecturer_session, safe_api_request, safe_json
from ui_styles import (
    apply_portal_styles,
    flush_toast,
    push_toast,
    render_page_header,
    render_sidebar,
)


def _extract_filename(content_disposition: str | None, fallback: str) -> str:
    if not content_disposition:
        return fallback
    match = re.search(r'filename="([^"]+)"', content_disposition)
    return match.group(1) if match else fallback


def _fetch_file_on_demand(path: str, params: dict[str, Any], fallback_name: str) -> tuple[bytes | None, str, str | None]:
    resp = safe_api_request("GET", path, params=params, timeout=60.0)
    if resp is None:
        return None, fallback_name, "Không kết nối được tới máy chủ Backend."
    if resp.status_code == 403:
        return None, fallback_name, "403 — Bạn không có quyền thực hiện thao tác này."
    if resp.status_code != 200:
        return None, fallback_name, f"Lỗi ({resp.status_code}): {extract_api_error(resp)}"
    filename = _extract_filename(resp.headers.get("content-disposition"), fallback_name)
    return resp.content, filename, None


def _session_dl_slot(user_id: str, slot_key: str) -> tuple[bytes, str] | None:
    store = st.session_state.get("portal_dl_store", {})
    entry = store.get(f"{user_id}:{slot_key}")
    return entry if isinstance(entry, tuple) and len(entry) == 2 else None


def _save_session_dl_slot(user_id: str, slot_key: str, data: bytes, filename: str) -> None:
    store = dict(st.session_state.get("portal_dl_store", {}))
    store[f"{user_id}:{slot_key}"] = (data, filename)
    st.session_state["portal_dl_store"] = store


def _format_card_header(icon: str, bg: str, title: str, desc: str) -> None:
    st.markdown(
        f"<div class='format-card-head'>"
        f"<div class='format-icon-badge' style='background:{bg};'>{icon}</div>"
        f"<div><div style='font-weight:700;font-size:0.94rem;color:#0F172A;'>{title}</div>"
        f"<div style='font-size:0.78rem;color:#64748B;'>{desc}</div></div>"
        f"</div>",
        unsafe_allow_html=True,
    )


def _render_reports_section(user_id: str) -> None:
    with st.container(border=True):
        st.markdown("**Bộ lọc báo cáo**")
        st.caption(
            "Không chứa dữ liệu nhạy cảm (`password_hash`, `fcm_token`). "
            "File CSV mã hóa UTF-8 BOM mở chuẩn tiếng Việt trên Excel."
        )
        c_skill, c_status = st.columns(2)
        with c_skill:
            skill_choice = st.selectbox(
                "Lọc theo kỹ năng",
                ["Tất cả", "SPEAKING", "LISTENING", "READING", "WRITING"],
                key="bak_filter_skill",
            )
        with c_status:
            status_choice = st.selectbox(
                "Lọc theo trạng thái bài nộp",
                ["Tất cả", "AI_PROCESSED", "ADMIN_APPROVED", "SUBMITTED"],
                key="bak_filter_status",
            )

    filter_params: dict[str, Any] = {}
    if skill_choice != "Tất cả":
        filter_params["skill_type"] = skill_choice
    if status_choice != "Tất cả":
        filter_params["status"] = status_choice

    filter_sig = f"{skill_choice}:{status_choice}"
    st.markdown("<div style='height:10px;'></div>", unsafe_allow_html=True)
    b1, b2, b3 = st.columns(3, gap="medium")

    with b1:
        with st.container(border=True):
            _format_card_header("📗", "#DCFCE7", "Tổng hợp Excel (.xlsx)", "Workbook 3 sheet: Tổng quan, Bài nộp & Tiến độ.")
            slot = f"xlsx:{filter_sig}"
            if st.button("Tạo Excel (.xlsx)", type="primary", use_container_width=True, key="btn_gen_xlsx"):
                with st.spinner("Đang tạo workbook Excel..."):
                    raw, fname, err = _fetch_file_on_demand(
                        "/admin/reports/export",
                        {"format": "xlsx", "report_type": "all", **filter_params},
                        "ailang_report_all.xlsx",
                    )
                if raw is not None:
                    _save_session_dl_slot(user_id, slot, raw, fname)
                    st.toast(f"Đã tạo sẵn {fname}!", icon="📄")
                else:
                    st.error(err or "Không thể tạo file Excel.")
            ready = _session_dl_slot(user_id, slot)
            if ready is not None:
                st.download_button(
                    label=f"⬇ Tải {ready[1]}",
                    data=ready[0],
                    file_name=ready[1],
                    mime="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                    use_container_width=True,
                    key=f"dl_{slot}",
                )

    with b2:
        with st.container(border=True):
            _format_card_header("📄", "#EEF2FF", "Bảng điểm Bài nộp (.csv)", "Chi tiết điểm AI, GV, độ lệch & ngày nộp.")
            slot = f"csv_subs:{filter_sig}"
            if st.button("Tạo CSV Bài nộp", use_container_width=True, key="btn_gen_csv_subs"):
                with st.spinner("Đang tạo CSV bài nộp..."):
                    raw, fname, err = _fetch_file_on_demand(
                        "/admin/reports/export",
                        {"format": "csv", "report_type": "submissions", **filter_params},
                        "ailang_report_submissions.csv",
                    )
                if raw is not None:
                    _save_session_dl_slot(user_id, slot, raw, fname)
                    st.toast(f"Đã tạo sẵn {fname}!", icon="📄")
                else:
                    st.error(err or "Không thể tạo file CSV bài nộp.")
            ready = _session_dl_slot(user_id, slot)
            if ready is not None:
                st.download_button(
                    label=f"⬇ Tải {ready[1]}",
                    data=ready[0],
                    file_name=ready[1],
                    mime="text/csv",
                    use_container_width=True,
                    key=f"dl_{slot}",
                )

    with b3:
        with st.container(border=True):
            _format_card_header("👤", "#E0F2FE", "Tiến độ Học viên (.csv)", "Trình độ CEFR, thẻ FSRS & điểm trung bình.")
            slot = "csv_learners"
            if st.button("Tạo CSV Học viên", use_container_width=True, key="btn_gen_csv_learners"):
                with st.spinner("Đang tạo CSV học viên..."):
                    raw, fname, err = _fetch_file_on_demand(
                        "/admin/reports/export",
                        {"format": "csv", "report_type": "learners"},
                        "ailang_report_learners.csv",
                    )
                if raw is not None:
                    _save_session_dl_slot(user_id, slot, raw, fname)
                    st.toast(f"Đã tạo sẵn {fname}!", icon="📄")
                else:
                    st.error(err or "Không thể tạo file CSV học viên.")
            ready = _session_dl_slot(user_id, slot)
            if ready is not None:
                st.download_button(
                    label=f"⬇ Tải {ready[1]}",
                    data=ready[0],
                    file_name=ready[1],
                    mime="text/csv",
                    use_container_width=True,
                    key=f"dl_{slot}",
                )


def _render_backup_section(user_id: str) -> None:
    col_bak1, col_bak2 = st.columns(2, gap="medium")
    with col_bak1:
        with st.container(border=True):
            _format_card_header("🗂️", "#EEF2FF", "Sao lưu JSON (.json)", "Toàn bộ 8 bảng — dùng để khôi phục 1-click.")
            if st.button("Tạo bản sao lưu JSON", type="primary", use_container_width=True, key="btn_gen_bak_json"):
                with st.spinner("Đang sao lưu 8 bảng ra JSON..."):
                    raw, fname, err = _fetch_file_on_demand(
                        "/admin/backup/download",
                        {"format": "json"},
                        "ailang_backup.json",
                    )
                if raw is not None:
                    _save_session_dl_slot(user_id, "bak_json", raw, fname)
                    st.toast(f"Đã tạo bản sao lưu {fname}!", icon="💾")
                else:
                    st.error(err or "Không thể tạo file backup JSON.")
            ready = _session_dl_slot(user_id, "bak_json")
            if ready is not None:
                st.download_button(
                    label=f"⬇ Tải {ready[1]}",
                    data=ready[0],
                    file_name=ready[1],
                    mime="application/json",
                    use_container_width=True,
                    key="dl_bak_json",
                )

    with col_bak2:
        with st.container(border=True):
            _format_card_header("🛢️", "#FEF3C7", "Sao lưu SQL (.sql)", "Script INSERT chuẩn PostgreSQL/psql.")
            if st.button("Tạo bản sao lưu SQL", use_container_width=True, key="btn_gen_bak_sql"):
                with st.spinner("Đang sao lưu 8 bảng ra SQL..."):
                    raw, fname, err = _fetch_file_on_demand(
                        "/admin/backup/download",
                        {"format": "sql"},
                        "ailang_backup.sql",
                    )
                if raw is not None:
                    _save_session_dl_slot(user_id, "bak_sql", raw, fname)
                    st.toast(f"Đã tạo bản sao lưu {fname}!", icon="💾")
                else:
                    st.error(err or "Không thể tạo file backup SQL.")
            ready = _session_dl_slot(user_id, "bak_sql")
            if ready is not None:
                st.download_button(
                    label=f"⬇ Tải {ready[1]}",
                    data=ready[0],
                    file_name=ready[1],
                    mime="application/sql",
                    use_container_width=True,
                    key="dl_bak_sql",
                )

    st.markdown("<div style='height:12px;'></div>", unsafe_allow_html=True)
    with st.container(border=True):
        _format_card_header("♻️", "#FEE2E2", "Khôi phục CSDL từ file Backup .json", "Thực thi an toàn trong 1 transaction — tự rollback nếu có lỗi.")
        uploader_key = f"restore_json_uploader_{st.session_state['restore_uploader_version']}"
        uploaded = st.file_uploader(
            "Chọn file sao lưu (.json)",
            type=["json"],
            key=uploader_key,
        )

        preview_valid = False
        raw_upload_bytes: bytes | None = None
        if uploaded is not None:
            raw_upload_bytes = uploaded.getvalue()
            try:
                parsed = json.loads(raw_upload_bytes.decode("utf-8"))
                tables = parsed.get("tables") if isinstance(parsed, dict) else None
                metadata = parsed.get("metadata") if isinstance(parsed, dict) else {}
                if not isinstance(tables, dict):
                    st.error("File JSON thiếu đối tượng `tables` hợp lệ.")
                else:
                    counts = (
                        metadata.get("table_counts")
                        if isinstance(metadata, dict) and isinstance(metadata.get("table_counts"), dict)
                        else {k: (len(v) if isinstance(v, list) else 0) for k, v in tables.items()}
                    )
                    if isinstance(metadata, dict):
                        st.caption(
                            f"Xuất lúc: `{metadata.get('exported_at', '—')}` • "
                            f"Bởi: `{metadata.get('exported_by', '—')}` • "
                            f"Phiên bản: `{metadata.get('version', '1.0')}`"
                        )
                    preview_df = pd.DataFrame(
                        [{"Bảng": tbl, "Số bản ghi": cnt} for tbl, cnt in counts.items()]
                    )
                    st.dataframe(preview_df, use_container_width=True, hide_index=True)
                    preview_valid = True
            except (UnicodeDecodeError, json.JSONDecodeError) as exc:
                st.error(f"Không thể đọc file JSON: {exc}")

        confirm_restore = st.checkbox(
            "Tôi hiểu thao tác này sẽ ghi đè toàn bộ dữ liệu hiện tại",
            key="confirm_restore_checkbox",
        )

        if st.button(
            "Khôi phục CSDL",
            type="primary",
            disabled=not (preview_valid and confirm_restore and raw_upload_bytes is not None),
            use_container_width=True,
            key="btn_restore_db",
        ):
            with st.spinner("Đang khôi phục CSDL trong 1 transaction..."):
                resp = safe_api_request(
                    "POST",
                    "/admin/backup/restore",
                    files={"file": (uploaded.name, raw_upload_bytes, "application/json")},
                    timeout=60.0,
                )
            if resp is not None and resp.status_code == 200:
                res_data = safe_json(resp, default={})
                if not isinstance(res_data, dict):
                    res_data = {}
                restored_counts = res_data.get("restored_counts")
                counts_summary = (
                    ", ".join(f"{tbl}: {cnt}" for tbl, cnt in restored_counts.items())
                    if isinstance(restored_counts, dict)
                    else ""
                )
                st.session_state["portal_dl_store"] = {}
                st.session_state["confirm_restore_checkbox"] = False
                st.session_state["restore_uploader_version"] += 1
                notice = f"Khôi phục thành công {res_data.get('total_records', 0)} bản ghi"
                if counts_summary:
                    notice = f"{notice} ({counts_summary})."
                else:
                    notice = f"{notice}."
                st.session_state["backup_restore_notice"] = notice
                push_toast("Khôi phục CSDL thành công!", icon="✅")
                st.rerun()
            elif resp is not None and resp.status_code == 403:
                st.error("403 — Chỉ tài khoản ADMIN mới được phép khôi phục CSDL.")
            elif resp is not None:
                st.error(f"Khôi phục thất bại ({resp.status_code}): {extract_api_error(resp)}")


def render_page(is_online: bool = True, health_label: str = "") -> None:
    current_user = require_lecturer_session()
    is_admin = current_user.get("role") == "ADMIN"
    user_id = str(current_user.get("user_id", ""))

    render_page_header(
        "Backup & Export - Sao lưu & Báo cáo",
        subtitle="Xuất bảng điểm Excel/CSV chuẩn UTF-8 BOM và sao lưu/khôi phục an toàn 8 bảng PostgreSQL.",
        badge=f"Backend {'Online' if is_online else 'Offline'}",
        badge_online=is_online,
    )
    flush_toast()

    if "backup_restore_notice" in st.session_state:
        st.success(st.session_state.pop("backup_restore_notice"))

    st.session_state.setdefault("restore_uploader_version", 0)
    st.session_state.setdefault("portal_dl_store", {})

    if is_admin:
        tab_reports, tab_backup = st.tabs(["Xuất báo cáo Excel / CSV", "Sao lưu & Khôi phục CSDL (ADMIN)"])
        with tab_reports:
            _render_reports_section(user_id)
        with tab_backup:
            _render_backup_section(user_id)
    else:
        _render_reports_section(user_id)


if __name__ == "__main__":
    st.set_page_config(page_title="Backup & Export - Sao lưu & Báo cáo", page_icon="💾", layout="wide")
    apply_portal_styles()
    _online, _label = render_sidebar(active_page="backup_export")
    render_page(_online, _label)
