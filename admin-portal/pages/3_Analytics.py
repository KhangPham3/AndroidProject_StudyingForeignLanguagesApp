import pandas as pd
import streamlit as st

from api_client import api_request, require_lecturer_session

st.set_page_config(page_title="Thống kê Độ lệch AI", page_icon="📊", layout="wide")
require_lecturer_session()

st.title("📊 Thống kê Độ lệch & Đồng thuận AI – Giảng viên")

analytics_resp = api_request("GET", "/admin/analytics/agreement")
if analytics_resp.status_code != 200:
    st.error(f"Không thể tải thống kê: {analytics_resp.text}")
    st.stop()

stats = analytics_resp.json()
c1, c2, c3, c4 = st.columns(4)
c1.metric("Số bài đã duyệt", stats["total_approved"])
c2.metric("MAE (|AI - GV|)", f"{stats['mean_absolute_error']:.2f}")
c3.metric("Độ lệch có dấu (Bias)", f"{stats['mean_signed_bias']:+.2f}")
c4.metric(
    "Tỷ lệ đồng thuận (≤ 15đ)",
    f"{stats['agreement_rate_percent']:.1f}%",
    delta="Đạt mục tiêu ≥ 85%" if stats["agreement_rate_percent"] >= 85.0 else "Dưới ngưỡng 85%",
)

subs_resp = api_request("GET", "/admin/submissions", params={"status": "ADMIN_APPROVED"})
if subs_resp.status_code == 200 and subs_resp.json():
    df = pd.DataFrame(subs_resp.json())
    cols = ["submission_id", "ai_score", "lecturer_score", "final_score", "inter_rater_agreement", "approved_at"]
    available_cols = [c for c in cols if c in df.columns]
    st.subheader("Chi tiết các bài đã chấm song song")
    st.dataframe(df[available_cols], use_container_width=True)
    if "ai_score" in df.columns and "lecturer_score" in df.columns:
        st.subheader("So sánh Điểm AI vs Điểm Giảng viên")
        st.bar_chart(df[["ai_score", "lecturer_score"]])
else:
    st.info("Chưa có bài nộp nào ở trạng thái ADMIN_APPROVED để vẽ biểu đồ.")
