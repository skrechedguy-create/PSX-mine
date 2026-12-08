from __future__ import annotations

from datetime import datetime, timedelta

from app.cache import HistoricalBar
from app.indicators import compute_indicators
from app.market_hours import PKT_TZ, get_market_status
from app.scraper import MarketWatchRow, PsxScraper
from app.screener import build_trade_plan, compute_circuit_breakers, is_near_upper_lock, score_candidate


def test_psx_market_hours_schedule():
    # Monday 11:00 PKT -> Open REGULAR
    mon_open = datetime(2026, 12, 7, 11, 0, tzinfo=PKT_TZ)
    st = get_market_status(mon_open)
    assert st.is_open is True
    assert st.session_name == "REGULAR"
    assert st.elapsed_minutes == 90
    assert st.total_session_minutes == 360

    # Friday 11:30 PKT -> Open FRIDAY_MORNING
    fri_am = datetime(2026, 12, 11, 11, 30, tzinfo=PKT_TZ)
    st_am = get_market_status(fri_am)
    assert st_am.is_open is True
    assert st_am.session_name == "FRIDAY_MORNING"

    # Friday 13:00 PKT -> FRIDAY_BREAK (12:00 - 14:30)
    fri_brk = datetime(2026, 12, 11, 13, 0, tzinfo=PKT_TZ)
    st_brk = get_market_status(fri_brk)
    assert st_brk.is_open is False
    assert st_brk.session_name == "FRIDAY_BREAK"

    # Friday 15:30 PKT -> Open FRIDAY_AFTERNOON (14:30 - 16:30)
    fri_pm = datetime(2026, 12, 11, 15, 30, tzinfo=PKT_TZ)
    st_pm = get_market_status(fri_pm)
    assert st_pm.is_open is True
    assert st_pm.session_name == "FRIDAY_AFTERNOON"

    # Saturday -> WEEKEND_CLOSED
    sat = datetime(2026, 12, 12, 12, 0, tzinfo=PKT_TZ)
    st_sat = get_market_status(sat)
    assert st_sat.is_open is False
    assert st_sat.session_name == "WEEKEND_CLOSED"


def test_circuit_breakers_and_clamping():
    # >= 20 PKR uses 7.5%
    lo, hi = compute_circuit_breakers(100.0)
    assert lo == 92.5
    assert hi == 107.5

    # Low price uses PKR 1.00 floor
    lo_small, hi_small = compute_circuit_breakers(10.0)
    assert lo_small == 9.0
    assert hi_small == 11.0

    # Near upper lock skipped
    assert is_near_upper_lock(106.5, 100.0) is True
    assert is_near_upper_lock(101.0, 100.0) is False


def test_indicators_trade_plan_and_scoring():
    base_date = datetime(2026, 9, 1)
    history: list[HistoricalBar] = []
    price = 120.0
    for i in range(60):
        d = (base_date + timedelta(days=i)).strftime("%Y-%m-%d")
        # Mild pullback in last 10 days for oversold-recovery setup
        step = -0.8 if i > 48 else 0.4
        price = max(95.0, price + step)
        history.append(
            HistoricalBar(
                trade_date=d,
                open_price=price - 0.5,
                high_price=price + 1.5,
                low_price=price - 1.5,
                close_price=price,
                volume=600_000 + (i % 5) * 50_000,
            )
        )

    live_row = MarketWatchRow(
        symbol="OGDC",
        company_name="Oil & Gas Development Company",
        sector="OIL & GAS EXPLORATION COMPANIES",
        listed_in="KSE100 KMI30 ALLSHR",
        ldcp=114.0,
        open_price=114.2,
        high_price=116.5,
        low_price=113.5,
        current_price=115.8,
        change_pkr=1.8,
        change_pct=1.58,
        volume=950_000,
        is_shariah=True,
        is_defaulter=False,
    )

    ind = compute_indicators(history, live_row, time_fraction=0.5, today_date_str="2026-12-07")
    assert 0.0 <= ind.rsi_14 <= 100.0
    assert ind.rvol > 1.0
    assert ind.atr_14 > 0

    plan = build_trade_plan(live_row.current_price, live_row.ldcp, ind)
    assert plan.lower_lock <= plan.stop_loss < plan.entry < plan.take_profit_1 <= plan.take_profit_2 <= plan.upper_lock

    score, pos_pct, signals = score_candidate(
        current_price=live_row.current_price,
        week_52_low=105.0,
        week_52_high=165.0,
        indicators=ind,
        trade_plan=plan,
    )
    assert 0.0 <= score.total_score <= 100.0
    assert 0.0 <= pos_pct <= 100.0
    assert len(signals) >= 1


def test_market_watch_html_parser_filters_defaulter():
    html = """
    <table>
      <thead>
        <tr>
          <th>SYMBOL</th><th>SECTOR</th><th>LISTED IN</th>
          <th>LDCP</th><th>OPEN</th><th>HIGH</th><th>LOW</th>
          <th>CURRENT</th><th>CHANGE</th><th>CHANGE (%)</th><th>VOLUME</th>
        </tr>
      </thead>
      <tbody>
        <tr>
          <td><a title="Oil &amp; Gas Dev Co">OGDC</a></td>
          <td>OIL &amp; GAS</td>
          <td>KSE100 KMI30</td>
          <td>114.00</td><td>114.50</td><td>116.00</td><td>113.80</td>
          <td>115.50</td><td>1.50</td><td>1.32%</td><td>1,250,000</td>
        </tr>
        <tr class="defaulter">
          <td><a>BADCO</a></td>
          <td>DEFAULTER SEGMENT</td>
          <td>ALLSHR</td>
          <td>25.00</td><td>25.00</td><td>25.50</td><td>24.50</td>
          <td>25.20</td><td>0.20</td><td>0.80%</td><td>500,000</td>
        </tr>
      </tbody>
    </table>
    """
    rows = PsxScraper.parse_market_watch_html(html)
    assert len(rows) == 2
    assert rows[0].symbol == "OGDC"
    assert rows[0].is_shariah is True
    assert rows[0].is_defaulter is False
    assert rows[1].symbol == "BADCO"
    assert rows[1].is_defaulter is True
