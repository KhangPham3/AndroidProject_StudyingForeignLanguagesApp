import pandas as pd
import streamlit as st

from api_client import extract_api_error, require_lecturer_session, safe_api_request, safe_json
from theme import apply_studio_theme, render_kpi_card

st.set_page_config(page_title="Thống kê Độ lệch AI", layout="wide")
require_lecturer_session()

apply_studio_theme("Thống kê Độ lệch & Đồng thuận AI – Giảng viên")

analytics_resp = safe_api_request("GET", "/admin/analytics/agreement")
if analytics_resp is None:
    st.stop()
if analytics_resp.status_code != 200:
    st.error(f"Không thể tải thống kê: {analytics_resp.text}")
    st.stop()

stats = safe_json(analytics_resp, default={}) or {}
total_approved = int(stats.get("total_approved", 0))
c1, c2, c3, c4 = st.columns(4)
c1.markdown(render_kpi_card("Bài đã duyệt", total_approved, "Co-Grading hoàn tất", "#2563EB"), unsafe_allow_html=True)
c2.markdown(render_kpi_card("MAE (|AI - GV|)", f"{stats['mean_absolute_error']:.2f}" if total_approved > 0 else "—", "Sai số tuyệt đối TB", "#0EA5E9"), unsafe_allow_html=True)
c3.markdown(render_kpi_card("Độ lệch Bias", f"{stats['mean_signed_bias']:+.2f}" if total_approved > 0 else "—", "AI trừ Giảng viên", "#F59E0B"), unsafe_allow_html=True)
rate = float(stats["agreement_rate_percent"])
c4.markdown(
    render_kpi_card(
        "Đồng thuận (<= 15đ)",
        f"{rate:.1f}%" if total_approved > 0 else "—",
        ("Đạt mục tiêu >= 85%" if rate >= 85.0 else "Dưới ngưỡng 85%") if total_approved > 0 else "Chưa có dữ liệu",
        ("#10B981" if rate >= 85.0 else "#F43F5E") if total_approved > 0 else "#64748B",
    ),
    unsafe_allow_html=True,
)

st.markdown("<div style='height:16px;'></div>", unsafe_allow_html=True)

subs_resp = safe_api_request("GET", "/admin/submissions", params={"status": "ADMIN_APPROVED"})
subs_data = safe_json(subs_resp, default=None) if subs_resp and subs_resp.status_code == 200 else None
if subs_resp is not None and subs_resp.status_code != 200:
    st.error(f"Không thể tải danh sách bài nộp đã duyệt ({subs_resp.status_code}): {extract_api_error(subs_resp)}")
elif isinstance(subs_data, list) and subs_data:
    raw_df = pd.DataFrame(subs_data)
    display_df = pd.DataFrame(
        {
            "Mã bài": raw_df["submission_id"].astype(str).str.slice(0, 8),
            "Điểm AI": raw_df["ai_score"],
            "Điểm GV": raw_df["lecturer_score"],
            "Điểm cuối": raw_df["final_score"],
            "Độ lệch": raw_df["inter_rater_agreement"],
        }
    )

    col_chart, col_table = st.columns([1.1, 1])
    with col_chart:
        with st.container(border=True):
            st.markdown("**So sánh Điểm AI và Điểm Giảng viên**")
            chart_df = raw_df.dropna(subset=["ai_score", "lecturer_score"])
            if chart_df.empty:
                st.caption("Chưa có dữ liệu đủ điểm AI và điểm Giảng viên để vẽ biểu đồ.")
            else:
                st.bar_chart(chart_df[["ai_score", "lecturer_score"]].rename(columns={"ai_score": "AI", "lecturer_score": "Giảng viên"}))

    with col_table:
        with st.container(border=True):
            st.markdown("**Bảng đối chiếu chi tiết**")
            st.dataframe(display_df, use_container_width=True, hide_index=True)
            csv_bytes = display_df.to_csv(index=False).encode("utf-8-sig")
            st.download_button(
                label="Xuất báo cáo CSV",
                data=csv_bytes,
                file_name="co_grading_agreement_report.csv",
                mime="text/csv",
                type="primary",
                use_container_width=True,
            )
else:
    st.info("Chưa có bài nộp nào ở trạng thái ADMIN_APPROVED để vẽ biểu đồ.")
