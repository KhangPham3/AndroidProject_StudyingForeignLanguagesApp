import html

import streamlit as st


def apply_studio_theme(title: str, badge: str | None = None) -> None:
    """Apply Airy Pearl & Cobalt soft-tech CSS and render a clean compact page header."""
    st.markdown(
        """
        <style>
        @import url('https://fonts.googleapis.com/css2?family=Plus+Jakarta+Sans:wght@400;500;600;700&display=swap');

        @keyframes softRise {
            from { opacity: 0; transform: translateY(10px); }
            to { opacity: 1; transform: translateY(0); }
        }
        @keyframes pulseDot {
            0%, 100% { opacity: 1; transform: scale(1); }
            50% { opacity: 0.45; transform: scale(1.25); }
        }

        html, body, [class*="css"] {
            font-family: 'Plus Jakarta Sans', -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif;
        }
        .stApp {
            background-color: #F5F7FB;
            color: #0F172A;
        }
        section[data-testid="stSidebar"] {
            background-color: #FFFFFF;
            border-right: 1px solid #E8EEF5;
        }
        .block-container {
            padding-top: 1.6rem;
            padding-bottom: 2.5rem;
            max-width: 1180px;
            animation: softRise 0.32s cubic-bezier(0.16, 1, 0.3, 1);
        }

        /* Bordered containers & expanders */
        div[data-testid="stVerticalBlockBorderWrapper"] {
            background-color: #FFFFFF;
            border: 1px solid #E8EEF5;
            border-radius: 18px;
            box-shadow: 0 4px 16px rgba(15, 23, 42, 0.04);
            transition: transform 0.2s cubic-bezier(0.16, 1, 0.3, 1), box-shadow 0.2s ease;
        }
        div[data-testid="stVerticalBlockBorderWrapper"]:hover {
            box-shadow: 0 10px 28px rgba(37, 99, 235, 0.07);
        }
        div[data-testid="stExpander"] {
            background-color: #FFFFFF;
            border: 1px solid #E8EEF5;
            border-radius: 16px;
            box-shadow: 0 3px 12px rgba(15, 23, 42, 0.03);
        }

        /* Pill buttons & inputs */
        .stButton > button, .stDownloadButton > button {
            border-radius: 12px;
            font-weight: 600;
            padding: 0.45rem 1rem;
            transition: transform 0.14s ease, box-shadow 0.18s ease, background-color 0.18s ease;
        }
        .stButton > button:hover, .stDownloadButton > button:hover {
            transform: translateY(-1px);
            box-shadow: 0 6px 16px rgba(37, 99, 235, 0.16);
        }
        .stTextInput input, .stTextArea textarea, .stSelectbox div[data-baseweb="select"] > div {
            border-radius: 12px !important;
            border-color: #E2E8F0 !important;
        }

        /* Header bar */
        .soft-header {
            display: flex;
            align-items: center;
            justify-content: space-between;
            gap: 12px;
            margin-bottom: 18px;
            padding-bottom: 12px;
            border-bottom: 1px solid #E8EEF5;
        }
        .soft-header-title {
            margin: 0;
            font-size: 1.55rem;
            font-weight: 700;
            color: #0F172A;
            letter-spacing: -0.02em;
        }
        .soft-live-badge {
            display: inline-flex;
            align-items: center;
            gap: 7px;
            background: #EFF6FF;
            color: #2563EB;
            font-size: 0.78rem;
            font-weight: 600;
            padding: 5px 12px;
            border-radius: 999px;
            white-space: nowrap;
            flex-shrink: 0;
        }
        .soft-live-dot {
            width: 8px;
            height: 8px;
            border-radius: 999px;
            background: #10B981;
            animation: pulseDot 1.8s ease-in-out infinite;
        }

        /* KPI cards */
        .kpi-card {
            background: #FFFFFF;
            border: 1px solid #E8EEF5;
            border-radius: 18px;
            padding: 16px 18px;
            box-shadow: 0 4px 16px rgba(15, 23, 42, 0.04);
            transition: transform 0.2s cubic-bezier(0.16, 1, 0.3, 1), box-shadow 0.2s ease;
        }
        .kpi-card:hover {
            transform: translateY(-2px);
            box-shadow: 0 10px 26px rgba(37, 99, 235, 0.09);
        }
        .kpi-top {
            display: flex;
            align-items: center;
            justify-content: space-between;
            margin-bottom: 8px;
        }
        .kpi-label {
            font-size: 0.82rem;
            font-weight: 600;
            color: #64748B;
        }
        .kpi-dot {
            width: 10px;
            height: 10px;
            border-radius: 999px;
        }
        .kpi-value {
            font-size: 1.65rem;
            font-weight: 700;
            color: #0F172A;
            line-height: 1.15;
        }
        .kpi-hint {
            margin-top: 4px;
            font-size: 0.76rem;
            color: #64748B;
        }

        /* Soft pills & user rows */
        .soft-pill {
            display: inline-block;
            font-size: 0.74rem;
            font-weight: 600;
            padding: 3px 10px;
            border-radius: 999px;
            line-height: 1.4;
        }
        .avatar-row {
            display: flex;
            align-items: center;
            gap: 12px;
        }
        .avatar-circle {
            width: 40px;
            height: 40px;
            border-radius: 999px;
            background: linear-gradient(135deg, #2563EB, #0EA5E9);
            color: #FFFFFF;
            font-weight: 700;
            font-size: 0.9rem;
            display: flex;
            align-items: center;
            justify-content: center;
            flex-shrink: 0;
        }
        .avatar-name {
            font-weight: 600;
            font-size: 0.95rem;
            color: #0F172A;
        }
        .avatar-email {
            font-size: 0.8rem;
            color: #64748B;
        }

        /* IPA pills */
        .ipa-chip-grid {
            display: flex;
            flex-wrap: wrap;
            gap: 6px;
            margin-top: 8px;
            margin-bottom: 10px;
        }
        .ipa-chip {
            font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
            font-size: 0.78rem;
            font-weight: 600;
            padding: 4px 10px;
            border-radius: 10px;
            cursor: default;
        }
        </style>
        """,
        unsafe_allow_html=True,
    )
    badge_html = (
        f"<span class='soft-live-badge'><span class='soft-live-dot'></span>{html.escape(badge)}</span>"
        if badge
        else ""
    )
    st.markdown(
        f"<div class='soft-header'><h1 class='soft-header-title'>{html.escape(title)}</h1>{badge_html}</div>",
        unsafe_allow_html=True,
    )


def render_kpi_card(label: str, value: str | int, hint: str | None = None, accent: str = "#2563EB") -> str:
    hint_html = f"<div class='kpi-hint'>{html.escape(str(hint))}</div>" if hint else ""
    return (
        f"<div class='kpi-card'>"
        f"<div class='kpi-top'><span class='kpi-label'>{html.escape(label)}</span>"
        f"<span class='kpi-dot' style='background:{html.escape(accent)};'></span></div>"
        f"<div class='kpi-value'>{html.escape(str(value))}</div>"
        f"{hint_html}</div>"
    )


def render_skill_badge(skill: str) -> str:
    styles = {
        "SPEAKING": ("#F0F9FF", "#0369A1", "Nói"),
        "LISTENING": ("#FFFBEB", "#B45309", "Nghe"),
        "READING": ("#ECFDF5", "#047857", "Đọc"),
        "WRITING": ("#EFF6FF", "#2563EB", "Viết"),
    }
    bg, fg, label = styles.get(skill.upper(), ("#EEF3FA", "#0F172A", skill))
    return f"<span class='soft-pill' style='background:{bg};color:{fg};'>{html.escape(label)}</span>"


def render_status_pill(status: str) -> str:
    styles = {
        "SUBMITTED": ("#FFFBEB", "#B45309", "Đang chấm"),
        "AI_PROCESSED": ("#F0F9FF", "#0369A1", "AI đã chấm"),
        "ADMIN_APPROVED": ("#ECFDF5", "#047857", "Đã duyệt"),
    }
    bg, fg, label = styles.get(status.upper(), ("#EEF3FA", "#0F172A", status))
    return f"<span class='soft-pill' style='background:{bg};color:{fg};'>{html.escape(label)}</span>"


def render_avatar_row(name: str, email: str, role: str, level: str) -> str:
    parts = [p for p in name.strip().split() if p]
    initials = "".join(p[0].upper() for p in parts[:2]) or "U"
    role_styles = {
        "ADMIN": ("#EFF6FF", "#2563EB"),
        "LECTURER": ("#F0F9FF", "#0369A1"),
        "LEARNER": ("#ECFDF5", "#047857"),
    }
    r_bg, r_fg = role_styles.get(role.upper(), ("#EEF3FA", "#0F172A"))
    return (
        "<div class='avatar-row'>"
        f"<div class='avatar-circle'>{html.escape(initials)}</div>"
        "<div>"
        f"<div class='avatar-name'>{html.escape(name)} "
        f"<span class='soft-pill' style='background:{r_bg};color:{r_fg};margin-left:6px;'>{html.escape(role)}</span> "
        f"<span class='soft-pill' style='background:#EEF3FA;color:#64748B;'>{html.escape(level)}</span>"
        "</div>"
        f"<div class='avatar-email'>{html.escape(email)}</div>"
        "</div></div>"
    )


def render_phoneme_chips(phonemes: list[dict]) -> str:
    """Render clean IPA pills showing word + target phoneme, with actual/GOP details on hover."""
    palette = {
        "GREEN": ("#ECFDF5", "#047857"),
        "YELLOW": ("#FFFBEB", "#B45309"),
        "RED": ("#FFF1F2", "#BE123C"),
    }
    chips: list[str] = []
    for ph in phonemes:
        color_key = str(ph.get("color", "YELLOW")).upper()
        bg, fg = palette.get(color_key, palette["YELLOW"])
        word = html.escape(str(ph.get("word", "")))
        exp = html.escape(str(ph.get("expected", "")))
        act = html.escape(str(ph.get("actual", "")))
        gop = float(ph.get("gop", 0.0))
        tip = f"{word}: chuẩn /{exp}/ • đọc /{act}/ • GOP {gop:.2f}"
        chips.append(
            f"<span class='ipa-chip' title='{tip}' style='background:{bg};color:{fg};'>"
            f"{word} /{exp}/</span>"
        )
    return f"<div class='ipa-chip-grid'>{''.join(chips)}</div>"
