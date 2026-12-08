from __future__ import annotations

import logging
from datetime import datetime

from app.cache import HistoricalBar
from app.config import settings
from app.indicators import compute_indicators
from app.market_hours import PKT_TZ, get_market_status
from app.models import (
    IndicatorSnapshot,
    MarketStatus,
    RecommendationsResponse,
    ScoreBreakdown,
    StockRecommendation,
    TradePlan,
)
from app.scraper import MarketWatchRow, PsxScraper

logger = logging.getLogger(__name__)


def compute_circuit_breakers(ldcp: float) -> tuple[float, float]:
    """
    PSX Circuit Breaker rule: +/- 7.5% or PKR 1.00, whichever is greater.
    """
    base = max(ldcp, 0.01)
    band = max(round(base * 0.075, 2), 1.00)
    upper_lock = round(base + band, 2)
    lower_lock = round(max(0.01, base - band), 2)
    return lower_lock, upper_lock


def is_near_upper_lock(current_price: float, ldcp: float) -> bool:
    if ldcp <= 0:
        return False
    _, upper_lock = compute_circuit_breakers(ldcp)
    return current_price >= (upper_lock * settings.upper_lock_skip_ratio)


def build_trade_plan(
    current_price: float,
    ldcp: float,
    indicators: IndicatorSnapshot,
) -> TradePlan:
    lower_lock, upper_lock = compute_circuit_breakers(ldcp if ldcp > 0 else current_price)
    atr = max(indicators.atr_14, 0.05)

    # Pullback-aware entry near current/VWAP
    if current_price > indicators.vwap * 1.01:
        raw_entry = round((current_price + indicators.vwap) / 2.0, 2)
    else:
        raw_entry = round(current_price, 2)

    # Stop loss anchored below S1 or 1.25x ATR
    atr_sl = raw_entry - (1.25 * atr)
    if indicators.s1 < raw_entry and (raw_entry - indicators.s1) <= (2.2 * atr):
        raw_sl = min(atr_sl, indicators.s1 - (0.15 * atr))
    else:
        raw_sl = atr_sl
    raw_sl = round(min(raw_sl, raw_entry - 0.5 * atr), 2)

    # Take profits anchored to Pivot R1/R2 and ATR multiples
    tp1_pivot = indicators.r1 if indicators.r1 > raw_entry + (0.8 * atr) else (raw_entry + 1.8 * atr)
    raw_tp1 = round(max(raw_entry + 1.6 * atr, tp1_pivot), 2)

    tp2_pivot = indicators.r2 if indicators.r2 > raw_tp1 + (0.5 * atr) else (raw_entry + 3.0 * atr)
    raw_tp2 = round(max(raw_tp1 + 1.0 * atr, tp2_pivot), 2)

    # Clamp all levels strictly within PSX circuit breakers
    def clamp(val: float) -> float:
        return round(max(lower_lock, min(upper_lock, val)), 2)

    entry = clamp(raw_entry)
    sl = clamp(raw_sl)
    tp1 = clamp(raw_tp1)
    tp2 = clamp(raw_tp2)

    clamped = (entry != raw_entry) or (sl != raw_sl) or (tp1 != raw_tp1) or (tp2 != raw_tp2)

    # Preserve ordering inside circuit bounds
    if sl >= entry:
        sl = clamp(entry - max(0.25, round(0.5 * atr, 2)))
    if tp1 <= entry:
        tp1 = upper_lock
    if tp2 < tp1:
        tp2 = upper_lock

    risk = max(entry - sl, 0.01)
    reward = max(tp1 - entry, 0.0)
    rr = round(reward / risk, 2)

    return TradePlan(
        entry=entry,
        stop_loss=sl,
        take_profit_1=tp1,
        take_profit_2=tp2,
        risk_reward_ratio=rr,
        upper_lock=upper_lock,
        lower_lock=lower_lock,
        clamped_to_circuit=clamped,
    )


def score_candidate(
    current_price: float,
    week_52_low: float,
    week_52_high: float,
    indicators: IndicatorSnapshot,
    trade_plan: TradePlan,
) -> tuple[ScoreBreakdown, float, list[str]]:
    signals: list[str] = []

    span = max(week_52_high - week_52_low, 0.01)
    pos_pct = max(0.0, min(100.0, ((current_price - week_52_low) / span) * 100.0))

    # 1. 52W Low Proximity (30%) -> 0..30
    if pos_pct <= 25.0:
        w52_score = 24.0 + 6.0 * (1.0 - abs(pos_pct - 12.5) / 12.5)
        signals.append(f"Near 52W low ({pos_pct:.1f}% of range)")
    elif pos_pct <= 60.0:
        w52_score = 24.0 - ((pos_pct - 25.0) / 35.0) * 16.0
    else:
        w52_score = max(0.0, 8.0 - ((pos_pct - 60.0) / 40.0) * 8.0)

    # 2. Volume / VWAP (30%) -> 0..30
    if indicators.rvol >= 1.0:
        rvol_pts = min(14.0, (indicators.rvol / 2.5) * 14.0)
    else:
        rvol_pts = max(0.0, indicators.rvol * 6.0)
    if indicators.rvol >= 1.4:
        signals.append(f"High time-normalized RVOL ({indicators.rvol:.2f}x)")

    vwap_diff_pct = ((current_price - indicators.vwap) / max(indicators.vwap, 0.01)) * 100.0
    if -0.5 <= vwap_diff_pct <= 2.5:
        vwap_pts = 8.0
        signals.append(f"Holding near VWAP (PKR {indicators.vwap:.2f})")
    elif -2.5 <= vwap_diff_pct < -0.5:
        vwap_pts = 5.5
    elif 2.5 < vwap_diff_pct <= 4.5:
        vwap_pts = 4.0
    else:
        vwap_pts = 2.0

    cmf_pts = max(0.0, min(4.0, (indicators.cmf_20 + 0.1) * 13.3))
    obv_pts = 4.0 if indicators.obv_slope_pct > 1.0 else (2.5 if indicators.obv_slope_pct >= 0 else 0.5)
    if indicators.cmf_20 > 0.05:
        signals.append(f"Positive CMF(20) {indicators.cmf_20:+.2f}")

    vol_vwap_score = min(30.0, rvol_pts + vwap_pts + cmf_pts + obv_pts)

    # 3. Oscillators (25%) -> 0..25
    rsi = indicators.rsi_14
    if 35.0 <= rsi <= 55.0:
        rsi_pts = 8.0
        signals.append(f"RSI(14) recovery zone ({rsi:.1f})")
    elif 25.0 <= rsi < 35.0:
        rsi_pts = 6.5
        signals.append(f"RSI(14) oversold ({rsi:.1f})")
    elif 55.0 < rsi <= 68.0:
        rsi_pts = 5.0
    else:
        rsi_pts = 1.5

    if indicators.stoch_k > indicators.stoch_d and indicators.stoch_k <= 75.0:
        stoch_pts = 6.0 if indicators.stoch_k <= 40.0 else 4.5
        signals.append(f"Stochastic bullish cross ({indicators.stoch_k:.0f}/{indicators.stoch_d:.0f})")
    elif indicators.stoch_k <= 25.0:
        stoch_pts = 4.0
    else:
        stoch_pts = 1.5

    if indicators.macd > indicators.macd_signal and indicators.macd_hist > 0:
        macd_pts = 6.0
        signals.append("MACD bullish momentum")
    elif indicators.macd_hist > 0 or indicators.macd > indicators.macd_signal:
        macd_pts = 4.0
    else:
        macd_pts = 1.5

    trend_pts = 0.0
    if indicators.ema_9 >= indicators.ema_21:
        trend_pts += 2.0
    if indicators.bb_percent_b <= 0.65:
        trend_pts += 1.5
    if indicators.adx_14 >= 18.0 and indicators.plus_di >= indicators.minus_di:
        trend_pts += 1.5

    osc_score = min(25.0, rsi_pts + stoch_pts + macd_pts + trend_pts)

    # 4. Risk / Reward (15%) -> 0..15
    rr = trade_plan.risk_reward_ratio
    if rr >= 2.5:
        rr_score = 15.0
    elif rr >= 2.0:
        rr_score = 13.0
    elif rr >= 1.5:
        rr_score = 10.5
    elif rr >= 1.1:
        rr_score = 7.0
    else:
        rr_score = max(1.0, rr * 5.0)
    if rr >= 1.8:
        signals.append(f"Favorable R:R ({rr:.2f}:1)")

    total = round(min(100.0, w52_score + vol_vwap_score + osc_score + rr_score), 2)
    breakdown = ScoreBreakdown(
        total_score=total,
        week_52_low_proximity_score=round(w52_score, 2),
        volume_vwap_score=round(vol_vwap_score, 2),
        oscillators_score=round(osc_score, 2),
        risk_reward_score=round(rr_score, 2),
    )
    return breakdown, round(pos_pct, 2), signals


def _heuristic_pre_rank(row: MarketWatchRow) -> float:
    """
    Lightweight pre-ranking on Market Watch metrics so we politely enrich the most
    promising liquid candidates with /company and /historical calls.
    """
    vol_score = min(row.volume / 1_000_000.0, 10.0)
    # Prefer constructive non-extended moves (-2.5% to +4.5%)
    move_bonus = 3.0 if -2.5 <= row.change_pct <= 4.5 else 0.5
    return vol_score + move_bonus


class ScreenerService:
    def __init__(self, scraper: PsxScraper) -> None:
        self.scraper = scraper

    async def get_recommendations(
        self,
        shariah_only: bool = False,
        limit: int = 3,
        strict_hours: bool = False,
    ) -> RecommendationsResponse:
        now_pkt = datetime.now(PKT_TZ)
        today_str = now_pkt.strftime("%Y-%m-%d")
        market_status: MarketStatus = get_market_status(now_pkt)

        if strict_hours and not market_status.is_open:
            return RecommendationsResponse(
                generated_at_pkt=now_pkt.isoformat(),
                shariah_only=shariah_only,
                limit=limit,
                total_screened=0,
                total_eligible=0,
                market_status=market_status,
                recommendations=[],
            )

        rows = await self.scraper.fetch_market_watch(is_market_open=market_status.is_open)
        total_screened = len(rows)

        # Base filters: Price >= 20 PKR, Volume >= 250,000, exclude DEFAULTER/NON-COMPLIANT,
        # optional Shariah (KMI-30), and skip stocks near PSX Upper Lock
        eligible_rows: list[MarketWatchRow] = []
        for row in rows:
            if row.is_defaulter:
                continue
            if row.current_price < settings.min_price_pkr:
                continue
            if row.volume < settings.min_volume:
                continue
            if shariah_only and not row.is_shariah:
                continue
            if is_near_upper_lock(row.current_price, row.ldcp):
                continue
            eligible_rows.append(row)

        total_eligible = len(eligible_rows)
        eligible_rows.sort(key=_heuristic_pre_rank, reverse=True)
        shortlist = eligible_rows[: settings.max_candidates_to_enrich]

        scored_candidates: list[StockRecommendation] = []
        for row in shortlist:
            try:
                profile = await self.scraper.fetch_company_profile(row.symbol, row)
                if profile.is_defaulter:
                    continue
                if shariah_only and not (row.is_shariah or profile.is_shariah):
                    continue

                history: list[HistoricalBar] = await self.scraper.fetch_historical_bars(
                    row.symbol, min_bars=settings.min_history_bars
                )
                if not history:
                    continue

                hist_lows = [b.low_price for b in history] + [row.low_price]
                hist_highs = [b.high_price for b in history] + [row.high_price]
                week_52_low = profile.week_52_low or min(hist_lows)
                week_52_high = profile.week_52_high or max(hist_highs)
                if week_52_high < week_52_low:
                    week_52_low, week_52_high = week_52_high, week_52_low

                indicators = compute_indicators(
                    history=history,
                    live_row=row,
                    time_fraction=market_status.time_fraction,
                    today_date_str=today_str,
                )
                ldcp = row.ldcp if row.ldcp > 0 else row.current_price
                trade_plan = build_trade_plan(
                    current_price=row.current_price,
                    ldcp=ldcp,
                    indicators=indicators,
                )
                score, pos_pct, signals = score_candidate(
                    current_price=row.current_price,
                    week_52_low=week_52_low,
                    week_52_high=week_52_high,
                    indicators=indicators,
                    trade_plan=trade_plan,
                )

                scored_candidates.append(
                    StockRecommendation(
                        rank=0,
                        symbol=row.symbol,
                        company_name=profile.company_name or row.symbol,
                        sector=profile.sector or row.sector,
                        is_shariah=row.is_shariah or profile.is_shariah,
                        current_price=round(row.current_price, 2),
                        ldcp=round(ldcp, 2),
                        open_price=round(row.open_price, 2),
                        high_price=round(row.high_price, 2),
                        low_price=round(row.low_price, 2),
                        change_pkr=round(row.change_pkr, 2),
                        change_pct=round(row.change_pct, 2),
                        volume=row.volume,
                        week_52_low=round(week_52_low, 2),
                        week_52_high=round(week_52_high, 2),
                        week_52_position_pct=pos_pct,
                        score=score,
                        trade_plan=trade_plan,
                        indicators=indicators,
                        signals=signals[:5],
                    )
                )
            except Exception as exc:
                logger.warning("Skipping %s due to evaluation error: %s", row.symbol, exc)
                continue

        scored_candidates.sort(
            key=lambda c: (c.score.total_score, c.indicators.rvol, c.volume),
            reverse=True,
        )
        top_picks = scored_candidates[:limit]
        ranked = [
            rec.model_copy(update={"rank": idx + 1}) for idx, rec in enumerate(top_picks)
        ]

        return RecommendationsResponse(
            generated_at_pkt=now_pkt.isoformat(),
            shariah_only=shariah_only,
            limit=limit,
            total_screened=total_screened,
            total_eligible=total_eligible,
            market_status=market_status,
            recommendations=ranked,
        )
