import html

import streamlit as st

from api_client import check_backend_health, get_api_base, invalidate_api_cache

NAV_PAGES: tuple[tuple[str, str, str, bool], ...] = (
    ("overview", "Overview - Tổng quan", "🏠", False),
    ("assignments", "Assignments - Bài tập & Học liệu", "📚", False),
    ("co_grading", "Co-Grading - Chấm điểm song song", "⚖️", False),
    ("analytics", "Analytics - Thống kê & Đồng thuận", "📊", False),
    ("users", "Users - Quản lý tài khoản", "👥", True),
    ("backup_export", "Backup & Export - Sao lưu & Báo cáo", "💾", False),
)
VALID_PAGE_KEYS = {p[0] for p in NAV_PAGES}


def get_active_page(is_admin: bool = False) -> str:
    """Resolve current SPA page key from session_state or URL query param."""
    if "active_page" not in st.session_state:
        qp_val = str(st.query_params.get("page") or "overview").strip().lower()
        st.session_state["active_page"] = qp_val if qp_val in VALID_PAGE_KEYS else "overview"
    page = str(st.session_state.get("active_page") or "overview")
    if page not in VALID_PAGE_KEYS:
        page = "overview"
    if page == "users" and not is_admin:
        page = "overview"
        st.session_state["active_page"] = page
        st.query_params["page"] = page
    return page


def navigate_to(page_key: str) -> None:
    """Smooth SPA navigation within app.py (no full page reload)."""
    target = page_key if page_key in VALID_PAGE_KEYS else "overview"
    if st.session_state.get("active_page") != target:
        st.session_state["active_page"] = target
        st.query_params["page"] = target
        st.rerun()


def render_brand_logo_svg(size: int = 42, uid: str = "ef") -> str:
    """Exact vector port of the Android app launcher icon (gradient bubble + soundwave + AI sparkle)."""
    safe_uid = "".join(ch for ch in uid if ch.isalnum() or ch == "_") or "ef"
    return (
        f"<svg width='{size}' height='{size}' viewBox='0 0 108 108' xmlns='http://www.w3.org/2000/svg' "
        f"style='border-radius:{int(size * 0.27)}px;display:block;flex-shrink:0;"
        f"box-shadow:0 8px 20px rgba(37,99,235,0.28),0 2px 6px rgba(15,23,42,0.10);'>"
        f"<defs>"
        f"<linearGradient id='{safe_uid}_bg' x1='8' y1='6' x2='102' y2='102' gradientUnits='userSpaceOnUse'>"
        f"<stop offset='0%' stop-color='#1D4ED8'/>"
        f"<stop offset='52%' stop-color='#2563EB'/>"
        f"<stop offset='100%' stop-color='#0EA5E9'/>"
        f"</linearGradient>"
        f"<radialGradient id='{safe_uid}_a1' cx='24' cy='22' r='36' gradientUnits='userSpaceOnUse'>"
        f"<stop offset='0%' stop-color='#FFFFFF' stop-opacity='0.24'/>"
        f"<stop offset='100%' stop-color='#FFFFFF' stop-opacity='0'/>"
        f"</radialGradient>"
        f"<radialGradient id='{safe_uid}_a2' cx='86' cy='88' r='32' gradientUnits='userSpaceOnUse'>"
        f"<stop offset='0%' stop-color='#34D399' stop-opacity='0.22'/>"
        f"<stop offset='100%' stop-color='#34D399' stop-opacity='0'/>"
        f"</radialGradient>"
        f"</defs>"
        f"<rect width='108' height='108' fill='url(#{safe_uid}_bg)'/>"
        f"<circle cx='24' cy='22' r='34' fill='url(#{safe_uid}_a1)'/>"
        f"<circle cx='86' cy='88' r='30' fill='url(#{safe_uid}_a2)'/>"
        f"<path d='M39,30H69C75.627,30 81,35.373 81,42V57C81,63.627 75.627,69 69,69H45L34.5,76.8C33.2,77.77 31.35,76.68 31.68,75.08L33.25,68.2C29.48,66.38 27,62.08 27,57V42C27,35.373 32.373,30 39,30Z' fill='#FFFFFF'/>"
        f"<rect x='38.1' y='44.5' width='3.8' height='10' rx='1.9' fill='#1D4ED8'/>"
        f"<rect x='45.1' y='40.5' width='3.8' height='18' rx='1.9' fill='#2563EB'/>"
        f"<rect x='52.1' y='37.5' width='3.8' height='24' rx='1.9' fill='#0EA5E9'/>"
        f"<rect x='59.1' y='41.0' width='3.8' height='17' rx='1.9' fill='#0EA5E9'/>"
        f"<rect x='66.1' y='44.0' width='3.8' height='11' rx='1.9' fill='#10B981'/>"
        f"<path d='M73,24Q73.6,29.4 79,30Q73.6,30.6 73,36Q72.4,30.6 67,30Q72.4,29.4 73,24Z' fill='#F59E0B'/>"
        f"<circle cx='79.5' cy='36.5' r='1.7' fill='#34D399'/>"
        f"</svg>"
    )


def apply_portal_styles() -> None:
    """Inject refined SaaS design system, uniform SPA sidebar nav & smooth transitions."""
    st.markdown(
        """
        <style>
        @import url('https://fonts.googleapis.com/css2?family=Plus+Jakarta+Sans:wght@400;500;600;700;800&display=swap');

        @keyframes fadeInUp {
            from { opacity: 0; transform: translateY(10px); }
            to { opacity: 1; transform: translateY(0); }
        }
        @keyframes pageSlideFade {
            from { opacity: 0.15; transform: translateY(8px); }
            to { opacity: 1; transform: translateY(0); }
        }
        @keyframes pulseRing {
            0% { box-shadow: 0 0 0 0 rgba(16, 185, 129, 0.55); }
            70% { box-shadow: 0 0 0 7px rgba(16, 185, 129, 0); }
            100% { box-shadow: 0 0 0 0 rgba(16, 185, 129, 0); }
        }
        @keyframes floatSlow {
            0%, 100% { transform: translateY(0px); }
            50% { transform: translateY(-5px); }
        }

        html, body, [class*="css"] {
            font-family: 'Plus Jakarta Sans', -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
            -webkit-font-smoothing: antialiased;
        }
        .stApp {
            background-color: #F4F7FB;
            background-image:
                radial-gradient(at 8% 0%, rgba(79, 70, 229, 0.07) 0px, transparent 42%),
                radial-gradient(at 92% 4%, rgba(14, 165, 233, 0.07) 0px, transparent 38%),
                radial-gradient(at 50% 100%, rgba(16, 185, 129, 0.04) 0px, transparent 45%);
            background-attachment: fixed;
            color: #0F172A;
        }

        /* Eliminate jarring grey stale flash during fast SPA reruns */
        [data-stale="true"],
        .element-container[data-stale="true"],
        div[data-testid="stVerticalBlock"][data-stale="true"] {
            opacity: 0.96 !important;
            transition: opacity 0.12s ease !important;
        }
        /* Keep running indicator unobtrusive */
        div[data-testid="stStatusWidget"] {
            opacity: 0.55;
            transition: opacity 0.2s ease;
        }

        /* Keep Streamlit header visible so sidebar toggle works smoothly */
        header[data-testid="stHeader"] {
            background: rgba(244, 247, 251, 0.72) !important;
            backdrop-filter: blur(10px);
            -webkit-backdrop-filter: blur(10px);
            border-bottom: 1px solid rgba(226, 232, 240, 0.55);
        }
        #MainMenu, footer,
        [data-testid="stDeployButton"],
        [data-testid="stAppDeployButton"],
        [data-testid="stSidebarNav"],
        div[data-testid="stSidebarNav"] {
            display: none !important;
            visibility: hidden !important;
        }

        /* Refined Sidebar */
        section[data-testid="stSidebar"] {
            background: linear-gradient(180deg, #FFFFFF 0%, #F9FBFF 100%);
            border-right: 1px solid #E2E8F0;
            box-shadow: 4px 0 24px rgba(15, 23, 42, 0.035);
            min-width: 288px !important;
            max-width: 304px !important;
        }
        section[data-testid="stSidebar"] > div:first-child {
            padding-top: 0.72rem !important;
            padding-left: 0.72rem !important;
            padding-right: 0.72rem !important;
        }
        section[data-testid="stSidebar"] [data-testid="stSidebarUserContent"] {
            padding-top: 0.45rem !important;
        }

        /* Sidebar brand header at top-left */
        .sb-brand {
            display: flex;
            align-items: center;
            gap: 11px;
            padding: 4px 4px 14px 4px;
            margin-bottom: 10px;
            border-bottom: 1px solid #E8EEF6;
        }
        .sb-brand-title {
            font-size: 0.98rem;
            font-weight: 800;
            color: #0F172A;
            letter-spacing: -0.02em;
            line-height: 1.18;
        }
        .sb-brand-sub {
            font-size: 0.72rem;
            font-weight: 600;
            color: #64748B;
            margin-top: 2px;
            letter-spacing: 0.01em;
        }

        /* User profile card immediately under brand */
        .sb-user-card {
            background: linear-gradient(135deg, #FFFFFF 0%, #F3F6FF 100%);
            border: 1px solid #DBEAFE;
            border-radius: 15px;
            padding: 12px 12px 10px 12px;
            margin-bottom: 10px;
            box-shadow: 0 4px 14px rgba(37, 99, 235, 0.06), inset 0 1px 0 rgba(255, 255, 255, 0.9);
            transition: box-shadow 0.22s ease, transform 0.22s ease;
        }
        .sb-user-card:hover {
            transform: translateY(-1px);
            box-shadow: 0 8px 20px rgba(79, 70, 229, 0.10);
        }
        .sb-user-divider {
            height: 1px;
            background: rgba(203, 213, 225, 0.65);
            margin: 9px 0 7px 0;
        }
        .sb-status-inline {
            display: flex;
            align-items: center;
            gap: 7px;
            font-size: 0.73rem;
            font-weight: 600;
        }
        .sb-status-box {
            display: flex;
            align-items: center;
            gap: 8px;
            padding: 8px 11px;
            border-radius: 11px;
            font-size: 0.76rem;
            font-weight: 600;
            margin-bottom: 10px;
            border: 1px solid transparent;
        }
        .sb-nav-label {
            font-size: 0.68rem;
            font-weight: 700;
            color: #94A3B8;
            letter-spacing: 0.08em;
            text-transform: uppercase;
            padding: 4px 6px 2px 6px;
        }

        /* Uniform tight SPA navigation group (ZERO uneven gaps!) */
        .st-key-sb_nav_group [data-testid="stVerticalBlock"],
        .st-key-sb_nav_group {
            gap: 4px !important;
        }
        .st-key-sb_nav_group [data-testid="stElementContainer"] {
            margin: 0 !important;
            padding: 0 !important;
        }
        .st-key-sb_nav_group .stButton > button {
            width: 100% !important;
            display: flex !important;
            justify-content: flex-start !important;
            align-items: center !important;
            text-align: left !important;
            border-radius: 11px !important;
            padding: 0.50rem 0.68rem !important;
            min-height: 40px !important;
            margin: 0 !important;
            font-size: 0.80rem !important;
            line-height: 1.3 !important;
            white-space: nowrap !important;
            overflow: hidden !important;
            box-shadow: none !important;
            transform: none !important;
            transition: background-color 0.16s ease, color 0.16s ease, border-color 0.16s ease, transform 0.16s cubic-bezier(0.16, 1, 0.3, 1), box-shadow 0.18s ease !important;
        }
        .st-key-sb_nav_group .stButton > button > div {
            width: 100% !important;
            justify-content: flex-start !important;
            gap: 8px !important;
        }
        .st-key-sb_nav_group .stButton > button p {
            font-size: 0.80rem !important;
            margin: 0 !important;
            text-align: left !important;
            white-space: nowrap !important;
            overflow: hidden !important;
            text-overflow: ellipsis !important;
        }
        /* Inactive SPA nav button */
        .st-key-sb_nav_group .stButton > button[kind="secondary"] {
            background: transparent !important;
            border: 1px solid transparent !important;
            border-left: 3.5px solid transparent !important;
            color: #334155 !important;
            font-weight: 500 !important;
        }
        .st-key-sb_nav_group .stButton > button[kind="secondary"]:hover {
            background: #EEF2FF !important;
            border-color: #E0E7FF !important;
            border-left-color: #A5B4FC !important;
            color: #4338CA !important;
            transform: translateX(3px) !important;
        }
        /* Active SPA nav button */
        .st-key-sb_nav_group .stButton > button[kind="primary"] {
            background: linear-gradient(90deg, #EEF2FF 0%, #F5F7FF 100%) !important;
            border: 1px solid #C7D2FE !important;
            border-left: 3.5px solid #4F46E5 !important;
            color: #4338CA !important;
            font-weight: 700 !important;
            filter: none !important;
            box-shadow: 0 3px 10px rgba(79, 70, 229, 0.10) !important;
        }
        .st-key-sb_nav_group .stButton > button[kind="primary"]:hover {
            filter: none !important;
            transform: none !important;
            box-shadow: 0 4px 12px rgba(79, 70, 229, 0.14) !important;
        }

        /* Logout button separated cleanly */
        .st-key-sb_logout_wrap {
            margin-top: 12px;
            padding-top: 12px;
            border-top: 1px solid #E8EEF6;
        }
        .st-key-sb_logout_wrap .stButton > button {
            border-radius: 11px !important;
            border: 1px solid #E2E8F0 !important;
            background: #FFFFFF !important;
            color: #475569 !important;
            font-weight: 600 !important;
            box-shadow: 0 1px 4px rgba(15, 23, 42, 0.03) !important;
        }
        .st-key-sb_logout_wrap .stButton > button:hover {
            border-color: #FECACA !important;
            background: #FEF2F2 !important;
            color: #B91C1C !important;
            box-shadow: 0 4px 12px rgba(239, 68, 68, 0.10) !important;
        }

        /* Main container entrance — explicitly widen Streamlit 1.69 container */
        .block-container,
        [data-testid="stMainBlockContainer"],
        section[data-testid="stMain"] .block-container {
            padding-top: 1.4rem !important;
            padding-bottom: 3rem !important;
            padding-left: 1.85rem !important;
            padding-right: 1.85rem !important;
            max-width: 1360px !important;
            width: 100% !important;
        }

        /* Smooth SPA page content entrance */
        .st-key-spa_view_overview,
        .st-key-spa_view_assignments,
        .st-key-spa_view_co_grading,
        .st-key-spa_view_analytics,
        .st-key-spa_view_users,
        .st-key-spa_view_backup_export {
            animation: pageSlideFade 0.24s cubic-bezier(0.22, 1, 0.36, 1);
        }

        /* Ensure columns stretch evenly so KPI cards align perfectly */
        div[data-testid="stHorizontalBlock"] {
            align-items: stretch;
        }
        div[data-testid="stColumn"] > div > div > div[data-testid="stMarkdown"] {
            height: 100%;
        }

        /* Depth Cards & Expanders */
        div[data-testid="stVerticalBlockBorderWrapper"] {
            background: #FFFFFF;
            border: 1px solid rgba(226, 232, 240, 0.92);
            border-radius: 18px;
            box-shadow:
                0 1px 2px rgba(15, 23, 42, 0.03),
                0 6px 20px rgba(15, 23, 42, 0.045);
            transition: transform 0.22s cubic-bezier(0.16, 1, 0.3, 1),
                        box-shadow 0.22s ease,
                        border-color 0.22s ease;
        }
        div[data-testid="stVerticalBlockBorderWrapper"]:hover {
            border-color: #CBD5E1;
            box-shadow:
                0 2px 4px rgba(15, 23, 42, 0.03),
                0 12px 30px rgba(79, 70, 229, 0.08);
        }
        div[data-testid="stExpander"] {
            background: #FFFFFF;
            border: 1px solid #E2E8F0;
            border-radius: 14px;
            box-shadow: 0 2px 8px rgba(15, 23, 42, 0.025);
            overflow: hidden;
            transition: border-color 0.18s ease, box-shadow 0.18s ease;
        }
        div[data-testid="stExpander"]:hover {
            border-color: #C7D2FE;
        }

        /* Buttons — refined tactile primary gradient & secondary lift */
        .stButton > button,
        .stDownloadButton > button,
        .stFormSubmitButton > button {
            border-radius: 11px !important;
            font-weight: 600 !important;
            padding: 0.48rem 0.95rem !important;
            border: 1px solid #E2E8F0;
            white-space: nowrap !important;
            transition: transform 0.16s cubic-bezier(0.16, 1, 0.3, 1),
                        box-shadow 0.2s ease,
                        filter 0.18s ease !important;
        }
        .stButton > button[kind="primary"],
        .stDownloadButton > button[kind="primary"],
        .stFormSubmitButton > button[kind="primary"] {
            background: linear-gradient(135deg, #4F46E5 0%, #2563EB 100%) !important;
            border: none !important;
            color: #FFFFFF !important;
            box-shadow: 0 4px 14px rgba(79, 70, 229, 0.26);
        }
        .stButton > button:hover,
        .stDownloadButton > button:hover,
        .stFormSubmitButton > button:hover {
            transform: translateY(-2px);
            box-shadow: 0 8px 20px rgba(79, 70, 229, 0.22);
        }
        .stButton > button[kind="primary"]:hover,
        .stFormSubmitButton > button[kind="primary"]:hover {
            filter: brightness(1.05);
            box-shadow: 0 8px 24px rgba(79, 70, 229, 0.34);
        }
        .stButton > button:active,
        .stDownloadButton > button:active,
        .stFormSubmitButton > button:active {
            transform: translateY(0px);
        }

        /* Inputs */
        .stTextInput input,
        .stTextArea textarea,
        .stNumberInput input,
        .stSelectbox div[data-baseweb="select"] > div,
        .stMultiSelect div[data-baseweb="select"] > div {
            border-radius: 11px !important;
            border-color: #CBD5E1 !important;
            background-color: #FFFFFF;
            transition: border-color 0.16s ease, box-shadow 0.16s ease;
        }
        .stTextInput input:focus,
        .stTextArea textarea:focus {
            border-color: #4F46E5 !important;
            box-shadow: 0 0 0 3px rgba(79, 70, 229, 0.13) !important;
        }

        /* Segmented-style Tabs */
        div[data-baseweb="tab-list"] {
            gap: 6px;
            background: #EEF2F7;
            padding: 5px;
            border-radius: 13px;
            border-bottom: none;
            width: fit-content;
            max-width: 100%;
            flex-wrap: wrap;
        }
        button[data-baseweb="tab"] {
            border-radius: 9px !important;
            font-weight: 600 !important;
            font-size: 0.86rem !important;
            padding: 7px 16px !important;
            color: #475569 !important;
            border: none !important;
            transition: all 0.18s ease !important;
        }
        button[data-baseweb="tab"][aria-selected="true"] {
            background: #FFFFFF !important;
            color: #4338CA !important;
            box-shadow: 0 2px 8px rgba(15, 23, 42, 0.08);
        }
        div[data-baseweb="tab-highlight"] {
            display: none !important;
        }

        /* Radio pills */
        div[role="radiogroup"] {
            gap: 8px;
        }
        div[role="radiogroup"] > label {
            background: #FFFFFF;
            border: 1px solid #E2E8F0;
            border-radius: 999px;
            padding: 5px 14px;
            box-shadow: 0 1px 4px rgba(15, 23, 42, 0.03);
            transition: all 0.16s ease;
        }
        div[role="radiogroup"] > label:hover {
            border-color: #A5B4FC;
            background: #F5F7FF;
        }

        /* Hero Banner (Overview) */
        .hero-banner {
            position: relative;
            overflow: hidden;
            background: linear-gradient(125deg, #FFFFFF 0%, #F4F7FF 52%, #EFF6FF 100%);
            border: 1px solid #DBEAFE;
            border-radius: 20px;
            padding: 22px 26px;
            margin-bottom: 18px;
            display: flex;
            align-items: center;
            justify-content: space-between;
            gap: 16px;
            flex-wrap: wrap;
            box-shadow:
                0 1px 2px rgba(15, 23, 42, 0.02),
                0 12px 32px rgba(37, 99, 235, 0.08),
                inset 0 1px 0 rgba(255, 255, 255, 0.95);
        }
        .hero-banner::after {
            content: "";
            position: absolute;
            right: -50px;
            top: -55px;
            width: 210px;
            height: 210px;
            border-radius: 999px;
            background: radial-gradient(circle, rgba(79, 70, 229, 0.14) 0%, transparent 70%);
            pointer-events: none;
        }
        .hero-title {
            margin: 0;
            font-size: 1.56rem;
            font-weight: 800;
            color: #0F172A;
            letter-spacing: -0.025em;
            line-height: 1.22;
        }
        .hero-sub {
            margin: 6px 0 0 0;
            font-size: 0.90rem;
            color: #475569;
            max-width: 680px;
        }
        .hero-eyebrow {
            display: inline-flex;
            align-items: center;
            gap: 6px;
            font-size: 0.72rem;
            font-weight: 700;
            text-transform: uppercase;
            letter-spacing: 0.07em;
            color: #4338CA;
            background: #E0E7FF;
            padding: 3px 10px;
            border-radius: 999px;
            margin-bottom: 8px;
        }

        /* Inner page header */
        .portal-header {
            display: flex;
            align-items: center;
            justify-content: space-between;
            gap: 14px;
            margin-bottom: 18px;
            padding: 16px 20px;
            background: linear-gradient(120deg, #FFFFFF 0%, #F8FAFF 100%);
            border: 1px solid #E2E8F0;
            border-radius: 18px;
            box-shadow: 0 4px 18px rgba(15, 23, 42, 0.04);
            flex-wrap: wrap;
        }
        .portal-header-title {
            margin: 0;
            font-size: 1.44rem;
            font-weight: 800;
            color: #0F172A;
            letter-spacing: -0.025em;
            line-height: 1.2;
        }
        .portal-header-subtitle {
            margin: 4px 0 0 0;
            font-size: 0.86rem;
            color: #64748B;
        }

        /* Status pills & dots */
        .status-badge {
            display: inline-flex;
            align-items: center;
            gap: 8px;
            font-size: 0.77rem;
            font-weight: 600;
            padding: 6px 13px;
            border-radius: 999px;
            white-space: nowrap;
            flex-shrink: 0;
            border: 1px solid transparent;
        }
        .status-badge-online {
            background: #ECFDF5;
            color: #047857;
            border-color: #A7F3D0;
        }
        .status-badge-offline {
            background: #FEF2F2;
            color: #B91C1C;
            border-color: #FECACA;
        }
        .status-dot-online {
            width: 8px;
            height: 8px;
            border-radius: 999px;
            background: #10B981;
            animation: pulseRing 2s ease-out infinite;
            flex-shrink: 0;
        }
        .status-dot-offline {
            width: 8px;
            height: 8px;
            border-radius: 999px;
            background: #EF4444;
            flex-shrink: 0;
        }

        /* Login screen hero */
        .login-hero {
            text-align: center;
            padding: 8px 0 16px 0;
        }
        .login-logo-wrap {
            display: inline-flex;
            justify-content: center;
            margin-bottom: 14px;
            animation: floatSlow 3.8s ease-in-out infinite;
        }
        .login-title {
            margin: 0;
            font-size: clamp(1.24rem, 2.2vw, 1.50rem);
            font-weight: 800;
            color: #0F172A;
            letter-spacing: -0.025em;
            text-align: center !important;
            white-space: nowrap;
        }
        .login-subtitle {
            margin: 5px 0 12px 0;
            font-size: 0.86rem;
            color: #64748B;
        }
        .login-feature-row {
            display: flex;
            justify-content: center;
            gap: 6px;
            flex-wrap: wrap;
        }

        /* KPI cards with icon badge & staggered entrance */
        .kpi-card {
            position: relative;
            overflow: hidden;
            background: #FFFFFF;
            border: 1px solid #E2E8F0;
            border-radius: 18px;
            padding: 18px 18px 16px 18px;
            height: 100%;
            min-height: 136px;
            display: flex;
            flex-direction: column;
            justify-content: space-between;
            box-shadow:
                0 1px 2px rgba(15, 23, 42, 0.03),
                0 6px 20px rgba(15, 23, 42, 0.045);
            opacity: 0;
            animation: fadeInUp 0.34s cubic-bezier(0.16, 1, 0.3, 1) forwards;
            transition: transform 0.22s cubic-bezier(0.16, 1, 0.3, 1),
                        box-shadow 0.22s ease,
                        border-color 0.22s ease;
        }
        .kpi-card:hover {
            transform: translateY(-4px);
            border-color: #C7D2FE;
            box-shadow:
                0 2px 6px rgba(15, 23, 42, 0.03),
                0 16px 32px rgba(79, 70, 229, 0.12);
        }
        .kpi-accent-bar {
            position: absolute;
            left: 0;
            top: 0;
            right: 0;
            height: 3px;
            opacity: 0.85;
        }
        .kpi-top {
            display: flex;
            align-items: flex-start;
            justify-content: space-between;
            gap: 8px;
        }
        .kpi-label {
            font-size: 0.74rem;
            font-weight: 700;
            color: #64748B;
            text-transform: uppercase;
            letter-spacing: 0.035em;
            line-height: 1.3;
            min-height: 2.2em;
        }
        .kpi-icon-box {
            width: 34px;
            height: 34px;
            border-radius: 10px;
            display: flex;
            align-items: center;
            justify-content: center;
            font-size: 1rem;
            flex-shrink: 0;
        }
        .kpi-value {
            font-size: clamp(1.38rem, 1.9vw, 1.78rem);
            font-weight: 800;
            color: #0F172A;
            line-height: 1.15;
            margin: 6px 0 3px 0;
            letter-spacing: -0.025em;
            white-space: nowrap;
        }
        .kpi-hint {
            font-size: 0.76rem;
            font-weight: 500;
            color: #64748B;
        }

        /* Mini progress bars */
        .mini-prog-wrap {
            margin-bottom: 9px;
        }
        .mini-prog-top {
            display: flex;
            justify-content: space-between;
            font-size: 0.80rem;
            font-weight: 600;
            color: #334155;
            margin-bottom: 4px;
        }
        .mini-prog-track {
            width: 100%;
            height: 8px;
            border-radius: 999px;
            background: #EDF2F7;
            overflow: hidden;
        }
        .mini-prog-fill {
            height: 100%;
            border-radius: 999px;
            transition: width 0.5s cubic-bezier(0.16, 1, 0.3, 1);
        }

        /* Co-Grading column subhead */
        .panel-subhead {
            display: flex;
            align-items: center;
            justify-content: space-between;
            gap: 8px;
            padding: 9px 13px;
            border-radius: 11px;
            background: linear-gradient(90deg, #F8FAFC 0%, #FFFFFF 100%);
            border: 1px solid #E2E8F0;
            border-left: 3.5px solid #4F46E5;
            margin-bottom: 11px;
        }
        .panel-subhead-title {
            font-weight: 700;
            font-size: 0.88rem;
            color: #0F172A;
        }
        .panel-subhead-sub {
            font-size: 0.74rem;
            font-weight: 600;
            color: #64748B;
        }

        /* Soft pills & avatars */
        .soft-pill {
            display: inline-block;
            font-size: 0.72rem;
            font-weight: 600;
            padding: 3px 10px;
            border-radius: 999px;
            line-height: 1.4;
            white-space: nowrap;
        }
        .avatar-row {
            display: flex;
            align-items: center;
            gap: 11px;
        }
        .avatar-circle {
            width: 40px;
            height: 40px;
            border-radius: 13px;
            background: linear-gradient(135deg, #4F46E5, #0EA5E9);
            color: #FFFFFF;
            font-weight: 800;
            font-size: 0.86rem;
            display: flex;
            align-items: center;
            justify-content: center;
            flex-shrink: 0;
            box-shadow: 0 4px 12px rgba(79, 70, 229, 0.24);
        }
        .avatar-name {
            font-weight: 700;
            font-size: 0.90rem;
            color: #0F172A;
            line-height: 1.25;
            word-break: break-word;
        }
        .avatar-email {
            font-size: 0.74rem;
            color: #64748B;
            word-break: break-all;
            margin-top: 2px;
        }

        /* IPA pills with hover pop */
        .ipa-chip-grid {
            display: flex;
            flex-wrap: wrap;
            gap: 6px;
            margin-top: 9px;
            margin-bottom: 10px;
        }
        .ipa-chip {
            font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
            font-size: 0.78rem;
            font-weight: 600;
            padding: 5px 11px;
            border-radius: 10px;
            cursor: default;
            border: 1px solid rgba(15, 23, 42, 0.06);
            transition: transform 0.14s ease, box-shadow 0.14s ease;
        }
        .ipa-chip:hover {
            transform: scale(1.05);
            box-shadow: 0 4px 12px rgba(15, 23, 42, 0.10);
        }
        .ipa-code-pill {
            display: inline-block;
            font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
            font-size: 0.84rem;
            font-weight: 600;
            color: #1E3A8A;
            background: #EFF6FF;
            border: 1px solid #DBEAFE;
            padding: 3px 10px;
            border-radius: 8px;
            margin-top: 6px;
        }

        /* Empty state box */
        .empty-state-box {
            text-align: center;
            padding: 32px 20px;
            background: linear-gradient(180deg, #FFFFFF 0%, #F8FAFC 100%);
            border: 1px dashed #CBD5E1;
            border-radius: 16px;
            margin: 8px 0;
            animation: fadeInUp 0.28s ease-out;
        }
        .empty-state-icon {
            font-size: 2.1rem;
            margin-bottom: 6px;
            line-height: 1;
        }
        .empty-state-title {
            font-size: 0.98rem;
            font-weight: 700;
            color: #0F172A;
            margin-bottom: 4px;
        }
        .empty-state-desc {
            font-size: 0.84rem;
            color: #64748B;
            max-width: 460px;
            margin: 0 auto;
        }

        /* Format cards (Backup & Export) */
        .format-card-head {
            display: flex;
            align-items: center;
            gap: 10px;
            margin-bottom: 8px;
        }
        .format-icon-badge {
            width: 36px;
            height: 36px;
            border-radius: 11px;
            display: flex;
            align-items: center;
            justify-content: center;
            font-size: 1.05rem;
            flex-shrink: 0;
        }

        /* Queue row on overview */
        .queue-row {
            display: flex;
            justify-content: space-between;
            align-items: center;
            gap: 10px;
            padding: 10px 8px;
            border-radius: 10px;
            border-bottom: 1px solid #F1F5F9;
            transition: background-color 0.16s ease;
        }
        .queue-row:hover {
            background-color: #F8FAFF;
        }
        .queue-row:last-child {
            border-bottom: none;
        }
        </style>
        """,
        unsafe_allow_html=True,
    )


def push_toast(message: str, icon: str = "✅") -> None:
    """Persist a toast notification across st.rerun()."""
    st.session_state["_portal_toast"] = (message, icon)


def flush_toast() -> None:
    """Display any queued toast message once."""
    toast_data = st.session_state.pop("_portal_toast", None)
    if isinstance(toast_data, tuple) and len(toast_data) == 2:
        msg, icon = toast_data
        st.toast(str(msg), icon=str(icon))


def render_hero_banner(
    eyebrow: str,
    title: str,
    subtitle: str,
    badge: str | None = None,
    badge_online: bool = True,
) -> None:
    if badge:
        cls = "status-badge-online" if badge_online else "status-badge-offline"
        dot = "status-dot-online" if badge_online else "status-dot-offline"
        badge_html = (
            f"<span class='status-badge {cls}'>"
            f"<span class='{dot}'></span>{html.escape(badge)}</span>"
        )
    else:
        badge_html = ""
    st.markdown(
        f"<div class='hero-banner'>"
        f"<div>"
        f"<span class='hero-eyebrow'>{html.escape(eyebrow)}</span>"
        f"<h1 class='hero-title'>{html.escape(title)}</h1>"
        f"<p class='hero-sub'>{html.escape(subtitle)}</p>"
        f"</div>"
        f"{badge_html}"
        f"</div>",
        unsafe_allow_html=True,
    )


def render_page_header(
    title: str,
    subtitle: str | None = None,
    badge: str | None = None,
    badge_online: bool = True,
) -> None:
    sub_html = (
        f"<p class='portal-header-subtitle'>{html.escape(subtitle)}</p>"
        if subtitle
        else ""
    )
    if badge:
        cls = "status-badge-online" if badge_online else "status-badge-offline"
        dot = "status-dot-online" if badge_online else "status-dot-offline"
        badge_html = (
            f"<span class='status-badge {cls}'>"
            f"<span class='{dot}'></span>{html.escape(badge)}</span>"
        )
    else:
        badge_html = ""
    st.markdown(
        f"<div class='portal-header'>"
        f"<div><h1 class='portal-header-title'>{html.escape(title)}</h1>{sub_html}</div>"
        f"{badge_html}</div>",
        unsafe_allow_html=True,
    )


def render_sidebar(active_page: str = "overview") -> tuple[bool, str]:
    """Render uniform SPA sidebar:
    1) Top-left Brand Logo + System Name
    2) Current User Card + Live Backend Status (immediately beneath)
    3) Uniform-gap SPA Navigation Menu ('English - Tiếng Việt')
    4) Logout button (Server config hidden by design)
    """
    api_base = get_api_base()
    is_online, health_label = check_backend_health(api_base)
    user = st.session_state.get("user")
    is_authenticated = bool(isinstance(user, dict) and st.session_state.get("access_token"))
    is_admin = bool(is_authenticated and user.get("role") == "ADMIN")

    with st.sidebar:
        # 1. Logo + System Name (top-left)
        st.markdown(
            f"<div class='sb-brand'>"
            f"{render_brand_logo_svg(size=42, uid='sb')}"
            f"<div style='min-width:0;'>"
            f"<div class='sb-brand-title'>English For Everyone</div>"
            f"<div class='sb-brand-sub'>Quản trị & AI Studio</div>"
            f"</div></div>",
            unsafe_allow_html=True,
        )

        # 2. User info card immediately below logo + name
        if is_authenticated:
            username = str(user.get("username") or "").strip()
            email = str(user.get("email") or "—")
            subtitle = f"@{username} • {email}" if username else email
            if is_online:
                dot_html = "<span class='status-dot-online'></span>"
                status_text = f"<span style='color:#047857;'>Backend Online • {html.escape(health_label)}</span>"
            else:
                dot_html = "<span class='status-dot-offline'></span>"
                status_text = f"<span style='color:#B91C1C;'>Backend Offline • {html.escape(health_label)}</span>"
            st.markdown(
                f"<div class='sb-user-card'>"
                f"{render_avatar_row(str(user.get('full_name') or 'Người dùng'), subtitle, str(user.get('role') or 'LECTURER'), str(user.get('current_level') or 'C2'))}"
                f"<div class='sb-user-divider'></div>"
                f"<div class='sb-status-inline'>{dot_html}{status_text}</div>"
                f"</div>",
                unsafe_allow_html=True,
            )
        else:
            if is_online:
                st.markdown(
                    f"<div class='sb-status-box' style='background:#ECFDF5;color:#047857;border-color:#A7F3D0;'>"
                    f"<span class='status-dot-online'></span>"
                    f"<span>Backend Online • {html.escape(health_label)}</span></div>",
                    unsafe_allow_html=True,
                )
            else:
                st.markdown(
                    f"<div class='sb-status-box' style='background:#FEF2F2;color:#B91C1C;border-color:#FECACA;'>"
                    f"<span class='status-dot-offline'></span>"
                    f"<span>Backend Offline • {html.escape(health_label)}</span></div>",
                    unsafe_allow_html=True,
                )

        if not is_online:
            if st.button("Kiểm tra lại kết nối", key="sb_recheck_health", use_container_width=True):
                check_backend_health.clear()
                st.rerun()

        # 3. Uniform-gap SPA Navigation Menu
        st.markdown("<div class='sb-nav-label'>ĐIỀU HƯỚNG</div>", unsafe_allow_html=True)
        with st.container(key="sb_nav_group"):
            for page_key, label, icon, admin_only in NAV_PAGES:
                if not is_authenticated and page_key != "overview":
                    continue
                if admin_only and not is_admin:
                    continue
                is_active = active_page == page_key
                if st.button(
                    label,
                    key=f"sb_nav_{page_key}",
                    icon=icon,
                    type="primary" if is_active else "secondary",
                    use_container_width=True,
                ):
                    if not is_active:
                        navigate_to(page_key)

        # 4. Logout cleanly separated at bottom
        if is_authenticated:
            with st.container(key="sb_logout_wrap"):
                if st.button("Đăng xuất", key="sb_logout_btn", icon=":material/logout:", use_container_width=True):
                    st.session_state.pop("access_token", None)
                    st.session_state.pop("user", None)
                    st.session_state.pop("portal_dl_store", None)
                    st.session_state.pop("active_page", None)
                    st.query_params.clear()
                    invalidate_api_cache()
                    check_backend_health.clear()
                    push_toast("Đã đăng xuất an toàn.", icon="👋")
                    st.rerun()

    return is_online, health_label


def apply_studio_theme(title: str, badge: str | None = None) -> None:
    """Backward-compatible wrapper combining styles and page header."""
    apply_portal_styles()
    render_page_header(title, badge=badge, badge_online=True)


def render_kpi_card(
    label: str,
    value: str | int,
    hint: str | None = None,
    accent: str = "#4F46E5",
    icon_char: str = "📌",
    icon_bg: str = "#EEF2FF",
    delay_idx: int = 1,
) -> str:
    hint_html = f"<div class='kpi-hint'>{html.escape(str(hint))}</div>" if hint else "<div class='kpi-hint'>&nbsp;</div>"
    delay_ms = max(0, (delay_idx - 1)) * 50 + 30
    return (
        f"<div class='kpi-card' style='animation-delay:{delay_ms}ms;'>"
        f"<div class='kpi-accent-bar' style='background:linear-gradient(90deg,{html.escape(accent)},transparent);'></div>"
        f"<div class='kpi-top'>"
        f"<span class='kpi-label'>{html.escape(str(label))}</span>"
        f"<span class='kpi-icon-box' style='background:{html.escape(icon_bg)};'>{html.escape(icon_char)}</span>"
        f"</div>"
        f"<div class='kpi-value'>{html.escape(str(value))}</div>"
        f"{hint_html}</div>"
    )


def render_mini_progress_bar(label: str, value: float, color: str = "#4F46E5", suffix: str = "%") -> str:
    try:
        numeric = float(value)
    except (TypeError, ValueError):
        numeric = 0.0
    clamped = max(0.0, min(100.0, numeric))
    val_text = f"{numeric:.0f}{suffix}" if suffix else f"{numeric:.0f}"
    return (
        f"<div class='mini-prog-wrap'>"
        f"<div class='mini-prog-top'><span>{html.escape(label)}</span>"
        f"<span style='color:{html.escape(color)};font-weight:700;'>{html.escape(val_text)}</span></div>"
        f"<div class='mini-prog-track'>"
        f"<div class='mini-prog-fill' style='width:{clamped:.1f}%;background:{html.escape(color)};'></div>"
        f"</div></div>"
    )


def render_empty_state(title: str, description: str, icon: str = "📭") -> str:
    return (
        f"<div class='empty-state-box'>"
        f"<div class='empty-state-icon'>{html.escape(icon)}</div>"
        f"<div class='empty-state-title'>{html.escape(str(title))}</div>"
        f"<div class='empty-state-desc'>{html.escape(str(description))}</div>"
        f"</div>"
    )


def render_panel_subhead(title: str, subtitle: str = "", accent: str = "#4F46E5") -> str:
    sub_html = f"<span class='panel-subhead-sub'>{html.escape(subtitle)}</span>" if subtitle else ""
    return (
        f"<div class='panel-subhead' style='border-left-color:{html.escape(accent)};'>"
        f"<span class='panel-subhead-title'>{html.escape(title)}</span>"
        f"{sub_html}</div>"
    )


def render_skill_badge(skill: str) -> str:
    styles = {
        "SPEAKING": ("#E0F2FE", "#0369A1", "Speaking"),
        "LISTENING": ("#FEF3C7", "#B45309", "Listening"),
        "READING": ("#DCFCE7", "#15803D", "Reading"),
        "WRITING": ("#EEF2FF", "#4338CA", "Writing"),
    }
    key = str(skill or "").upper()
    bg, fg, label = styles.get(key, ("#F1F5F9", "#334155", key or "—"))
    return f"<span class='soft-pill' style='background:{bg};color:{fg};'>{html.escape(label)}</span>"


def render_status_pill(status: str) -> str:
    styles = {
        "SUBMITTED": ("#FEF3C7", "#B45309", "Chờ AI chấm"),
        "AI_PROCESSED": ("#DBEAFE", "#1D4ED8", "AI đã chấm"),
        "ADMIN_APPROVED": ("#DCFCE7", "#15803D", "Đã duyệt"),
    }
    key = str(status or "").upper()
    bg, fg, label = styles.get(key, ("#F1F5F9", "#334155", key or "—"))
    return f"<span class='soft-pill' style='background:{bg};color:{fg};'>{html.escape(label)}</span>"


def render_avatar_row(name: str, email: str, role: str, level: str) -> str:
    safe_name = str(name or "Người dùng").strip() or "Người dùng"
    parts = [p for p in safe_name.split() if p]
    initials = "".join(p[0].upper() for p in parts[:2]) or "U"
    role_key = str(role or "").upper()
    role_styles = {
        "ADMIN": ("#EEF2FF", "#4338CA"),
        "LECTURER": ("#E0F2FE", "#0369A1"),
        "LEARNER": ("#DCFCE7", "#15803D"),
    }
    r_bg, r_fg = role_styles.get(role_key, ("#F1F5F9", "#334155"))
    return (
        "<div class='avatar-row'>"
        f"<div class='avatar-circle'>{html.escape(initials)}</div>"
        "<div style='min-width:0;flex:1;'>"
        f"<div class='avatar-name'>{html.escape(safe_name)}</div>"
        f"<div style='margin-top:3px;display:flex;gap:5px;flex-wrap:wrap;'>"
        f"<span class='soft-pill' style='background:{r_bg};color:{r_fg};'>{html.escape(role_key or 'USER')}</span>"
        f"<span class='soft-pill' style='background:#F1F5F9;color:#475569;'>{html.escape(str(level or '—'))}</span>"
        "</div>"
        f"<div class='avatar-email'>{html.escape(str(email or ''))}</div>"
        "</div></div>"
    )


def render_phoneme_chips(phonemes: list[dict]) -> str:
    """Render clean IPA pills showing word + target phoneme, with actual/GOP details on hover."""
    palette = {
        "GREEN": ("#DCFCE7", "#15803D"),
        "YELLOW": ("#FEF3C7", "#B45309"),
        "RED": ("#FEE2E2", "#B91C1C"),
    }
    chips: list[str] = []
    for ph in phonemes:
        if not isinstance(ph, dict):
            continue
        color_key = str(ph.get("color", "YELLOW")).upper()
        bg, fg = palette.get(color_key, palette["YELLOW"])
        word = html.escape(str(ph.get("word", "")))
        exp = html.escape(str(ph.get("expected", "")))
        act = html.escape(str(ph.get("actual", "")))
        try:
            gop = float(ph.get("gop", 0.0))
        except (TypeError, ValueError):
            gop = 0.0
        tip = f"{word}: chuẩn /{exp}/ • đọc /{act}/ • GOP {gop:.2f}"
        chips.append(
            f"<span class='ipa-chip' title='{tip}' style='background:{bg};color:{fg};'>"
            f"{word} /{exp}/</span>"
        )
    return f"<div class='ipa-chip-grid'>{''.join(chips)}</div>"
