import os
import math
import json
from datetime import datetime, timezone
from dateutil import parser as dtparse
from collections import Counter, defaultdict

import numpy as np
import pandas as pd
import plotly.express as px
import plotly.graph_objects as go
import streamlit as st

# -----------------------------
# BRAND & THEME (your colors)
# -----------------------------
BRAND = {
    "med_red": "#d9212d",     # Mediterranean Red
    "deep_black": "#010101",
    "warm_white": "#f9f9f9",
    "beige": "#f5e6d3",
    "charcoal": "#333333",
    "olive": "#556b2f",
    "saffron": "#f4b400",
}

APP_BG = BRAND["warm_white"]
CARD_BG = BRAND["beige"]
TEXT = BRAND["charcoal"]
ACCENT = BRAND["med_red"]
OK = BRAND["olive"]
WARN = BRAND["saffron"]

st.set_page_config(
    page_title="Restaurant Review Dashboard",
    page_icon="🍽️",
    layout="wide"
)

# Inject minimal CSS for brand feel
st.markdown(f"""
<style>
:root {{
  --bg: {APP_BG};
  --card: {CARD_BG};
  --text: {TEXT};
  --accent: {ACCENT};
  --ok: {OK};
  --warn: {WARN};
}}
html, body, [class*="css"]  {{
  background-color: var(--bg) !important;
  color: var(--text) !important;
}}
.block-container {{
  padding-top: 1rem;
  padding-bottom: 2rem;
}}
div[data-testid="stMetricValue"] {{
  color: var(--deep_black);
}}
.metric-card {{
  background: var(--card);
  padding: 1rem 1.25rem;
  border-radius: 1rem;
  border: 1px solid rgba(0,0,0,0.05);
  box-shadow: 0 2px 10px rgba(0,0,0,0.04);
}}
.section-title {{
  font-weight: 700;
  font-size: 1.2rem;
  margin: 1rem 0 0.25rem 0;
}}
hr {{
  border: none;
  border-top: 1px solid rgba(0,0,0,.08);
  margin: .75rem 0 1rem 0;
}}
.badge {{
  display:inline-block;
  font-size:.75rem;
  padding:.15rem .5rem;
  border-radius:.5rem;
  background: rgba(0,0,0,.06);
  margin-left:.5rem;
}}
.platform-badge {{
  background: {BRAND["saffron"]}20;
  color: {BRAND["saffron"]};
}}
.positive {{ color: {OK}; }}
.negative {{ color: {ACCENT}; }}
.neutral  {{ color: {TEXT}; }}
.small-note {{ font-size: .8rem; opacity: .7; }}
</style>
""", unsafe_allow_html=True)

# -----------------------------
# LOAD DATA
# -----------------------------
HISTORY_CSV = os.path.join("..", "history", "history.csv")
AI_CSV = os.path.join("..", "analysis", "ai_sentiment_results.csv")

if not os.path.exists(HISTORY_CSV):
    st.error(f"history.csv not found at {HISTORY_CSV}")
    st.stop()

df = pd.read_csv(HISTORY_CSV)

# Ensure required columns exist
required_cols = [
    "review_id","rating","date","iso_date","iso_date_of_last_edit","user_name",
    "user_link","contributor_id","local_guide","reviews_count","photos_count",
    "source","link","review_text","response_snippet","response_iso_date"
]
missing = [c for c in required_cols if c not in df.columns]
if missing:
    st.warning(f"Missing columns in history.csv: {missing}. The app will degrade gracefully.")

# Normalize types
def parse_dt_safe(s):
    try:
        return dtparse.parse(s)
    except Exception:
        return pd.NaT

if "iso_date" in df.columns:
    df["iso_date_parsed"] = df["iso_date"].apply(parse_dt_safe)
else:
    df["iso_date_parsed"] = pd.NaT

if "response_iso_date" in df.columns:
    df["response_iso_parsed"] = df["response_iso_date"].apply(parse_dt_safe)
else:
    df["response_iso_parsed"] = pd.NaT

if "rating" in df.columns:
    df["rating"] = pd.to_numeric(df["rating"], errors="coerce")

# Platform (default Google if absent)
if "source" not in df.columns:
    df["source"] = "Google"

# -----------------------------
# FILTERS (date range, rating)
# -----------------------------
with st.sidebar:
    st.header("🔎 Filters")
    min_date = df["iso_date_parsed"].min()
    max_date = df["iso_date_parsed"].max()
    if pd.isna(min_date) or pd.isna(max_date):
        # fallback if no parsed dates
        date_range = st.slider("Date range", 0, len(df), (0, len(df)))
        mask = np.full(len(df), True)
    else:
        start, end = st.date_input(
            "Date range (by review date)",
            value=[min_date.date(), max_date.date()]
        )
        start_dt = datetime.combine(start, datetime.min.time()).replace(tzinfo=timezone.utc)
        end_dt = datetime.combine(end, datetime.max.time()).replace(tzinfo=timezone.utc)
        mask = (df["iso_date_parsed"] >= start_dt) & (df["iso_date_parsed"] <= end_dt)

    rating_filter = st.multiselect("Ratings", [5,4,3,2,1], default=[5,4,3,2,1])
    mask = mask & df["rating"].isin(rating_filter)

    search_text = st.text_input("Search text (in review)", "")
    if search_text.strip() and "review_text" in df.columns:
        mask = mask & df["review_text"].fillna("").str.contains(search_text, case=False, na=False)

    st.caption("Filters apply to all sections below.")

fdf = df[mask].copy()

# -----------------------------
# TOP-LEVEL METRICS
# -----------------------------
def avg_rating(d: pd.DataFrame) -> float:
    return float(d["rating"].dropna().mean()) if "rating" in d else float("nan")

def trend_pct(current: float, previous: float) -> float:
    if pd.isna(previous) or previous == 0:
        return np.nan
    return ((current - previous) / previous) * 100.0

# Trend over last 30 days vs previous 30
today = df["iso_date_parsed"].max()
if pd.isna(today):
    # fallback: no date info
    last30 = fdf
    prev30 = df.iloc[0:0]
else:
    last_30_start = today - pd.Timedelta(days=30)
    prev_30_start = today - pd.Timedelta(days=60)
    last30 = fdf[(fdf["iso_date_parsed"] > last_30_start)]
    prev30 = df[(df["iso_date_parsed"] > prev_30_start) & (df["iso_date_parsed"] <= last_30_start)]

cur_avg = avg_rating(last30) if len(last30) else avg_rating(fdf)
prev_avg = avg_rating(prev30)
delta = trend_pct(cur_avg, prev_avg)

total_reviews = len(fdf)
overall_avg = avg_rating(fdf)

# Response stats
if "response_snippet" in fdf.columns:
    responded = fdf["response_snippet"].notna() & (fdf["response_snippet"].astype(str).str.strip() != "")
    response_rate = (responded.sum() / len(fdf) * 100.0) if len(fdf) else 0.0
else:
    responded = pd.Series([False]*len(fdf), index=fdf.index)
    response_rate = 0.0

# Avg response time
def hours_between(a, b):
    if pd.isna(a) or pd.isna(b):
        return np.nan
    return (b - a).total_seconds() / 3600.0

if "response_iso_parsed" in fdf.columns:
    resp_hours = fdf.apply(lambda r: hours_between(r.get("iso_date_parsed"), r.get("response_iso_parsed")), axis=1)
    avg_resp_hours = np.nanmean(resp_hours) if len(resp_hours) else np.nan
else:
    avg_resp_hours = np.nan

c1, c2, c3, c4, c5 = st.columns(5)
with c1:
    st.markdown('<div class="metric-card">', unsafe_allow_html=True)
    st.metric("⭐ Overall Avg", f"{overall_avg:.2f}" if not math.isnan(overall_avg) else "—")
    st.markdown('</div>', unsafe_allow_html=True)
with c2:
    st.markdown('<div class="metric-card">', unsafe_allow_html=True)
    st.metric("🧮 Total Reviews", f"{total_reviews:,}")
    st.markdown('</div>', unsafe_allow_html=True)
with c3:
    st.markdown('<div class="metric-card">', unsafe_allow_html=True)
    arrow = "🔺" if (delta is not None and not math.isnan(delta) and delta >= 0) else "🔻"
    st.metric("📈 30d Avg Trend", f"{arrow} {delta:.1f}%" if delta==delta else "—")
    st.markdown('</div>', unsafe_allow_html=True)
with c4:
    st.markdown('<div class="metric-card">', unsafe_allow_html=True)
    st.metric("💬 Response Rate", f"{response_rate:.1f}%")
    st.caption('<span class="small-note">%(responded)d responded</span>'.replace("%(responded)d", str(int(responded.sum()))), unsafe_allow_html=True)
    st.markdown('</div>', unsafe_allow_html=True)
with c5:
    st.markdown('<div class="metric-card">', unsafe_allow_html=True)
    st.metric("⏱️ Avg Response Time", f"{avg_resp_hours:.1f} h" if avg_resp_hours==avg_resp_hours else "—")
    st.markdown('</div>', unsafe_allow_html=True)

st.markdown("### Platform Comparison")
plat = fdf.groupby("source").agg(avg=("rating","mean"), cnt=("rating","count")).reset_index()
pc1, pc2 = st.columns([2,3])
with pc1:
    st.dataframe(plat.style.format({"avg":"{:.2f}", "cnt":"{:d}"}), use_container_width=True)
with pc2:
    fig = px.bar(plat, x="source", y="avg", color="source", title="Average Rating by Platform", text=plat["cnt"])
    fig.update_layout(showlegend=False, yaxis_range=[0,5])
    st.plotly_chart(fig, use_container_width=True)

st.markdown("### Rating Distribution")
hist = fdf["rating"].value_counts().reindex([5,4,3,2,1]).fillna(0)
fig2 = px.bar(hist, title="Count by Star Rating", labels={"index":"Stars", "value":"Count"})
st.plotly_chart(fig2, use_container_width=True)

# -----------------------------
# SENTIMENT (Optional AI merge)
# -----------------------------
st.markdown("### Sentiment Analysis (AI)")
ai_df = None
if os.path.exists(AI_CSV):
    try:
        ai_df = pd.read_csv(AI_CSV)
    except Exception:
        ai_df = None

if ai_df is not None and not ai_df.empty:
    # Try to align on review_id if present in AI; otherwise fallback to text context
    # We’ll just show sentiment distribution from AI results.
    possible_cols = [c for c in ai_df.columns if c.lower() in ["sentiment","analysis","raw_ai_output"]]
    sentiment_col = "sentiment" if "sentiment" in ai_df.columns else None
    if sentiment_col:
        dist = ai_df[sentiment_col].fillna("Unknown").value_counts()
        fig3 = px.pie(values=dist.values, names=dist.index, title="AI Sentiment Split")
        st.plotly_chart(fig3, use_container_width=True)
    else:
        st.info("AI results found, but no 'sentiment' column. Displaying raw table below.")
        st.dataframe(ai_df.head(50), use_container_width=True)
else:
    st.caption("No AI sentiment file found (analysis/ai_sentiment_results.csv). You can still use all other insights.")

# -----------------------------
# TIMELINE: volume + avg rating
# -----------------------------
st.markdown("### Review Timeline")
if "iso_date_parsed" in fdf.columns:
    times = fdf.dropna(subset=["iso_date_parsed"]).copy()
    if not times.empty:
        times["date_day"] = times["iso_date_parsed"].dt.date
        g = times.groupby("date_day").agg(count=("review_id","count"), avg=("rating","mean")).reset_index()
        c_left, c_right = st.columns(2)
        with c_left:
            fig4 = px.line(g, x="date_day", y="count", title="Review Volume Over Time")
            st.plotly_chart(fig4, use_container_width=True)
        with c_right:
            fig5 = px.line(g, x="date_day", y="avg", title="Average Rating Over Time")
            fig5.update_yaxes(range=[0,5])
            st.plotly_chart(fig5, use_container_width=True)
    else:
        st.info("No parsable dates for timeline.")
else:
    st.info("No date column available for timeline.")

# -----------------------------
# RECENT REVIEWS FEED
# -----------------------------
st.markdown("### Recent Reviews Feed")
feed = fdf.sort_values("iso_date_parsed", ascending=False).head(30)
for _, r in feed.iterrows():
    stars = int(r.get("rating", 0)) if not pd.isna(r.get("rating", np.nan)) else 0
    review_txt = str(r.get("review_text", ""))[:400]
    src = r.get("source", "Google")
    link = r.get("link", "")
    dt_disp = r.get("date", r.get("iso_date", ""))
    badge = f'<span class="badge platform-badge">{src}</span>'
    st.markdown(f"**{'⭐'*stars}** {badge}  \n*{dt_disp}*  \n{review_txt}")
    if isinstance(r.get("response_snippet", None), str) and r["response_snippet"].strip():
        st.markdown(f'<span class="small-note">↪ Owner response:</span> {r["response_snippet"]}', unsafe_allow_html=True)
    if isinstance(link, str) and link.strip():
        st.markdown(f"[Open on Google Maps]({link})")
    st.write("---")

# -----------------------------
# ACTIONABLE INSIGHTS (heuristics)
# -----------------------------
st.markdown("### Actionable Insights")
insights = []

# Example heuristic insights without AI:
low_star = fdf[fdf["rating"] <= 3] if "rating" in fdf.columns else fdf.iloc[0:0]
high_star = fdf[fdf["rating"] >= 4] if "rating" in fdf.columns else fdf.iloc[0:0]

if len(low_star) >= 5:
    insights.append("Increase outreach on 1–3★ reviews: consider quick response templates to improve public perception.")

if response_rate < 60:
    insights.append("Boost response rate. Aim for >80% responses to build trust and improve conversion.")

if not math.isnan(avg_resp_hours) and avg_resp_hours > 48:
    insights.append("Reduce average response time. Target <24h for timely engagement.")

# Simple keyword surfacing from existing text (if present)
if "review_text" in fdf.columns:
    words = []
    fdf["review_text"] = fdf["review_text"].fillna("")
    for t in fdf["review_text"]:
        t = t.lower()
        for w in ["gyro","shawarma","hummus","service","price","ambiance","portion","wait","clean","staff","pita","falafel","coffee","baklava"]:
            if w in t:
                words.append(w)
    if words:
        common = Counter(words).most_common(8)
        ranked = ", ".join([f"{w} ({c})" for w,c in common])
        insights.append(f"Top mentioned menu/aspect keywords: {ranked}")

if not insights:
    st.info("No immediate heuristics fired. Add AI analysis later for deeper insights.")
else:
    for tip in insights:
        st.markdown(f"• {tip}")

# -----------------------------
# EXPORT CONTROLS
# -----------------------------
st.markdown("### Export")
colA, colB = st.columns(2)
with colA:
    st.download_button(
        "Download Filtered Reviews (CSV)",
        data=fdf.to_csv(index=False).encode("utf-8"),
        file_name="filtered_reviews.csv",
        mime="text/csv"
    )
with colB:
    # Small snapshot of metrics
    snapshot = {
        "overall_average": round(overall_avg, 3) if not math.isnan(overall_avg) else None,
        "total_reviews": int(total_reviews),
        "avg_30d": round(cur_avg, 3) if cur_avg==cur_avg else None,
        "trend_30d_pct": round(delta, 2) if delta==delta else None,
        "response_rate_pct": round(response_rate, 1),
        "avg_response_time_hours": round(avg_resp_hours, 1) if avg_resp_hours==avg_resp_hours else None
    }
    st.download_button(
        "Download Snapshot (JSON)",
        data=json.dumps(snapshot, indent=2).encode("utf-8"),
        file_name="dashboard_snapshot.json",
        mime="application/json"
    )