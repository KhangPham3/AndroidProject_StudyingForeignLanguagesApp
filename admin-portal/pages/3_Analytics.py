import altair as alt
import pandas as pd
import streamlit as st

from api_client import cached_api_get, require_lecturer_session
from ui_styles import (
    apply_portal_styles,
    flush_toast,
    render_empty_state,
    render_kpi_card,
    render_page_header,
    render_sidebar,
)


def render_page(is_online: bool = True, health_label: str = "") -> None:
    require_lecturer_session()
    render_page_header(
        "Analytics - Thống kê & Đồng thuận AI",
        subtitle="Theo dõi sai số tuyệt đối trung bình (MAE), Bias và tỷ lệ đồng thuận sau mỗi đợt duyệt điểm.",
        badge=f"Backend {'Online' if is_online else 'Offline'}",
        badge_online=is_online,
    )
    flush_toast()

    analytics_res = cached_api_get("/admin/analytics/agreement")
    if analytics_res is None:
        return
    if analytics_res[0] != 200:
        st.error(f"Không thể tải thống kê ({analytics_res[0]}): {analytics_res[1]}")
        return

    stats = analytics_res[1] if isinstance(analytics_res[1], dict) else {}

    total_approved = int(stats.get("total_approved") or 0)
    mae = float(stats.get("mean_absolute_error") or 0.0)
    bias = float(stats.get("mean_signed_bias") or 0.0)
    rate = float(stats.get("agreement_rate_percent") or 0.0)

    c1, c2, c3, c4 = st.columns(4)
    c1.markdown(
        render_kpi_card("Bài đã duyệt", total_approved, "Co-Grading hoàn tất", "#4F46E5", "✅", "#EEF2FF", delay_idx=1),
        unsafe_allow_html=True,
    )
    c2.markdown(
        render_kpi_card(
            "MAE |AI − GV|",
            f"{mae:.2f}" if total_approved > 0 else "—",
            "Sai số tuyệt đối TB",
            "#0EA5E9",
            "📏",
            "#E0F2FE",
            delay_idx=2,
        ),
        unsafe_allow_html=True,
    )
    c3.markdown(
        render_kpi_card(
            "Độ lệch Bias",
            f"{bias:+.2f}" if total_approved > 0 else "—",
            "Điểm AI trừ Giảng viên",
            "#F59E0B",
            "⚖️",
            "#FEF3C7",
            delay_idx=3,
        ),
        unsafe_allow_html=True,
    )
    c4.markdown(
        render_kpi_card(
            "Đồng thuận (≤ 15đ)",
            f"{rate:.1f}%" if total_approved > 0 else "—",
            ("Đạt mục tiêu ≥ 85%" if rate >= 85.0 else "Dưới ngưỡng 85%") if total_approved > 0 else "Chưa có dữ liệu",
            ("#10B981" if rate >= 85.0 else "#EF4444") if total_approved > 0 else "#64748B",
            "🎯",
            ("#DCFCE7" if rate >= 85.0 else "#FEE2E2") if total_approved > 0 else "#F1F5F9",
            delay_idx=4,
        ),
        unsafe_allow_html=True,
    )

    st.markdown("<div style='height:18px;'></div>", unsafe_allow_html=True)

    subs_res = cached_api_get("/admin/submissions", params={"status": "ADMIN_APPROVED"})
    if subs_res is not None and subs_res[0] != 200:
        st.error(f"Không thể tải danh sách bài nộp đã duyệt ({subs_res[0]}): {subs_res[1]}")
        return

    subs_data = subs_res[1] if subs_res is not None and subs_res[0] == 200 else None
    if isinstance(subs_data, list) and subs_data:
        valid_rows = [r for r in subs_data if isinstance(r, dict)]
        if not valid_rows:
            st.markdown(
                render_empty_state("Chưa có dữ liệu hợp lệ", "Danh sách bài đã duyệt đang trống.", icon="📊"),
                unsafe_allow_html=True,
            )
            return

        raw_df = pd.DataFrame(valid_rows).reset_index(drop=True)
        for col in ("submission_id", "ai_score", "lecturer_score", "final_score", "inter_rater_agreement"):
            if col not in raw_df.columns:
                raw_df[col] = None

        # Build guaranteed unique x-axis labels (seeded UUIDs share prefix '400000')
        raw_df["full_id"] = raw_df["submission_id"].astype(str)
        raw_df["short_id"] = [
            f"#{i + 1:02d}·{sid[-4:]}" for i, sid in enumerate(raw_df["full_id"].tolist())
        ]
        raw_df["ai_num"] = pd.to_numeric(raw_df["ai_score"], errors="coerce")
        raw_df["gv_num"] = pd.to_numeric(raw_df["lecturer_score"], errors="coerce")
        raw_df["final_num"] = pd.to_numeric(raw_df["final_score"], errors="coerce")
        raw_df["delta_num"] = pd.to_numeric(raw_df["inter_rater_agreement"], errors="coerce")

        display_df = pd.DataFrame(
            {
                "STT": raw_df["short_id"],
                "Mã bài": raw_df["full_id"].str.slice(0, 8) + "…" + raw_df["full_id"].str.slice(-4),
                "Điểm AI": raw_df["ai_num"].round(1),
                "Điểm GV": raw_df["gv_num"].round(1),
                "Điểm cuối": raw_df["final_num"].round(1),
                "Độ lệch": raw_df["delta_num"].round(1),
            }
        )

        chart_src = raw_df.dropna(subset=["ai_num", "gv_num"]).copy()
        ch1, ch2 = st.columns([1.25, 1], gap="medium")

        with ch1:
            with st.container(border=True):
                st.markdown("**So sánh Điểm AI và Điểm Giảng viên**")
                st.caption("Biểu đồ cột nhóm tương tác đối chiếu từng bài đã duyệt.")
                if chart_src.empty:
                    st.markdown(
                        render_empty_state(
                            "Chưa đủ cặp điểm AI–Giảng viên",
                            "Cần ít nhất một bài nộp có cả điểm AI và điểm Giảng viên để vẽ biểu đồ.",
                            icon="📉",
                        ),
                        unsafe_allow_html=True,
                    )
                else:
                    melted = chart_src[["short_id", "full_id", "ai_num", "gv_num"]].melt(
                        id_vars=["short_id", "full_id"],
                        value_vars=["ai_num", "gv_num"],
                        var_name="Nguồn chấm",
                        value_name="Điểm",
                    )
                    melted["Nguồn chấm"] = melted["Nguồn chấm"].map({"ai_num": "AI", "gv_num": "Giảng viên"})
                    bar_chart = (
                        alt.Chart(melted)
                        .mark_bar(cornerRadiusTopLeft=4, cornerRadiusTopRight=4)
                        .encode(
                            x=alt.X(
                                "short_id:N",
                                title="Bài nộp",
                                sort=chart_src["short_id"].tolist(),
                                axis=alt.Axis(labelAngle=-35, labelLimit=80),
                            ),
                            xOffset="Nguồn chấm:N",
                            y=alt.Y("Điểm:Q", title="Điểm (0–100)", stack=None, scale=alt.Scale(domain=[0, 105])),
                            color=alt.Color(
                                "Nguồn chấm:N",
                                scale=alt.Scale(domain=["AI", "Giảng viên"], range=["#4F46E5", "#10B981"]),
                                legend=alt.Legend(orient="top", title=None),
                            ),
                            tooltip=[
                                alt.Tooltip("short_id:N", title="Nhãn"),
                                alt.Tooltip("full_id:N", title="UUID"),
                                alt.Tooltip("Nguồn chấm:N", title="Nguồn"),
                                alt.Tooltip("Điểm:Q", title="Điểm", format=".1f"),
                            ],
                        )
                        .properties(height=300)
                        .configure_view(stroke=None)
                        .configure_axis(gridColor="#EDF2F7", domainColor="#CBD5E1", labelColor="#475569")
                    )
                    st.altair_chart(bar_chart, use_container_width=True)

        with ch2:
            with st.container(border=True):
                st.markdown("**Phân tích Độ lệch |AI − GV|**")
                st.caption("Đường nét đứt đỏ đánh dấu ngưỡng đồng thuận chuẩn (15.0 đ).")
                delta_src = raw_df.dropna(subset=["delta_num"]).copy()
                if delta_src.empty:
                    st.markdown(
                        render_empty_state(
                            "Chưa có dữ liệu độ lệch",
                            "Chưa có bài nộp nào đủ hai điểm để tính độ lệch.",
                            icon="📐",
                        ),
                        unsafe_allow_html=True,
                    )
                else:
                    delta_src["Trạng thái"] = delta_src["delta_num"].apply(
                        lambda v: "Đồng thuận (≤ 15đ)" if v <= 15.0 else "Lệch (> 15đ)"
                    )
                    max_y = max(20.0, float(delta_src["delta_num"].max()) + 4.0)
                    bars = (
                        alt.Chart(delta_src)
                        .mark_bar(cornerRadiusTopLeft=4, cornerRadiusTopRight=4)
                        .encode(
                            x=alt.X(
                                "short_id:N",
                                title="Bài nộp",
                                sort=delta_src["short_id"].tolist(),
                                axis=alt.Axis(labelAngle=-35, labelLimit=80),
                            ),
                            y=alt.Y("delta_num:Q", title="Độ lệch (đ)", stack=None, scale=alt.Scale(domain=[0, max_y])),
                            color=alt.Color(
                                "Trạng thái:N",
                                scale=alt.Scale(
                                    domain=["Đồng thuận (≤ 15đ)", "Lệch (> 15đ)"],
                                    range=["#10B981", "#F59E0B"],
                                ),
                                legend=alt.Legend(orient="top", title=None),
                            ),
                            tooltip=[
                                alt.Tooltip("short_id:N", title="Nhãn"),
                                alt.Tooltip("full_id:N", title="UUID"),
                                alt.Tooltip("delta_num:Q", title="Độ lệch", format=".1f"),
                                alt.Tooltip("Trạng thái:N", title="Đánh giá"),
                            ],
                        )
                    )
                    threshold = (
                        alt.Chart(pd.DataFrame({"y": [15.0]}))
                        .mark_rule(color="#EF4444", strokeDash=[5, 4], strokeWidth=2)
                        .encode(y="y:Q")
                    )
                    delta_chart = (
                        (bars + threshold)
                        .properties(height=300)
                        .configure_view(stroke=None)
                        .configure_axis(gridColor="#EDF2F7", domainColor="#CBD5E1", labelColor="#475569")
                    )
                    st.altair_chart(delta_chart, use_container_width=True)

        st.markdown("<div style='height:12px;'></div>", unsafe_allow_html=True)
        with st.container(border=True):
            tc1, tc2 = st.columns([3.5, 1.35], vertical_alignment="center")
            with tc1:
                st.markdown("**Bảng đối chiếu chi tiết**")
                st.caption(f"Hiển thị {len(display_df)} bài nộp ở trạng thái Đã duyệt.")
            with tc2:
                csv_bytes = display_df.to_csv(index=False).encode("utf-8-sig")
                st.download_button(
                    label="Tải CSV",
                    data=csv_bytes,
                    file_name="co_grading_agreement_report.csv",
                    mime="text/csv",
                    type="primary",
                    icon=":material/download:",
                    use_container_width=True,
                )
            st.dataframe(display_df, use_container_width=True, hide_index=True)
    else:
        st.markdown(
            render_empty_state(
                "Chưa có bài nộp ở trạng thái Đã duyệt",
                "Hãy vào mục Co-Grading - Chấm điểm song song để duyệt điểm và xem biểu đồ đồng thuận tại đây.",
                icon="📊",
            ),
            unsafe_allow_html=True,
        )


if __name__ == "__main__":
    st.set_page_config(page_title="Analytics - Thống kê & Đồng thuận", page_icon="📊", layout="wide")
    apply_portal_styles()
    _online, _label = render_sidebar(active_page="analytics")
    render_page(_online, _label)
