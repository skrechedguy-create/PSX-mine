from __future__ import annotations

import numpy as np
import pandas as pd

from app.cache import HistoricalBar
from app.models import IndicatorSnapshot
from app.scraper import MarketWatchRow


def _wilder_rma(series: pd.Series, period: int) -> pd.Series:
    return series.ewm(alpha=1.0 / period, adjust=False, min_periods=period).mean()


def compute_indicators(
    history: list[HistoricalBar],
    live_row: MarketWatchRow,
    time_fraction: float,
    today_date_str: str,
) -> IndicatorSnapshot:
    """
    Merge historical daily bars with today's live intraday bar and compute:
      RSI(14), Stochastic(14,3,3), MACD(12,26,9), VWAP, time-normalized RVOL,
      OBV/CMF(20), EMA(9/21/50), Bollinger(20,2), ATR(14), ADX(14), Pivot Points.
    """
    records = [
        {
            "date": b.trade_date,
            "open": b.open_price,
            "high": b.high_price,
            "low": b.low_price,
            "close": b.close_price,
            "volume": float(b.volume),
        }
        for b in history
        if b.trade_date < today_date_str
    ]

    # Previous completed session for Floor Pivot Points
    prev_bar = records[-1] if records else {
        "high": live_row.high_price,
        "low": live_row.low_price,
        "close": live_row.ldcp if live_row.ldcp > 0 else live_row.current_price,
    }

    records.append(
        {
            "date": today_date_str,
            "open": live_row.open_price if live_row.open_price > 0 else live_row.current_price,
            "high": max(live_row.high_price, live_row.current_price),
            "low": min(live_row.low_price, live_row.current_price) if live_row.low_price > 0 else live_row.current_price,
            "close": live_row.current_price,
            "volume": float(max(live_row.volume, 1)),
        }
    )

    df = pd.DataFrame(records)
    high = df["high"].astype(float)
    low = df["low"].astype(float)
    close = df["close"].astype(float)
    volume = df["volume"].astype(float).clip(lower=0.0)

    # RSI(14) via Wilder smoothing
    delta = close.diff()
    gain = delta.clip(lower=0.0)
    loss = (-delta).clip(lower=0.0)
    avg_gain = _wilder_rma(gain, 14)
    avg_loss = _wilder_rma(loss, 14)
    rs = avg_gain / avg_loss.replace(0.0, np.nan)
    rsi_series = 100.0 - (100.0 / (1.0 + rs))
    rsi_14 = float(np.nan_to_num(rsi_series.iloc[-1], nan=50.0))

    # Stochastic(14, 3, 3)
    lowest_14 = low.rolling(14, min_periods=1).min()
    highest_14 = high.rolling(14, min_periods=1).max()
    denom = (highest_14 - lowest_14).replace(0.0, np.nan)
    raw_k = ((close - lowest_14) / denom) * 100.0
    stoch_k_series = raw_k.rolling(3, min_periods=1).mean()
    stoch_d_series = stoch_k_series.rolling(3, min_periods=1).mean()
    stoch_k = float(np.nan_to_num(stoch_k_series.iloc[-1], nan=50.0))
    stoch_d = float(np.nan_to_num(stoch_d_series.iloc[-1], nan=50.0))

    # MACD(12, 26, 9)
    ema_12 = close.ewm(span=12, adjust=False).mean()
    ema_26 = close.ewm(span=26, adjust=False).mean()
    macd_line = ema_12 - ema_26
    macd_signal_line = macd_line.ewm(span=9, adjust=False).mean()
    macd_hist_line = macd_line - macd_signal_line

    # EMA(9, 21, 50)
    ema_9 = float(close.ewm(span=9, adjust=False).mean().iloc[-1])
    ema_21 = float(close.ewm(span=21, adjust=False).mean().iloc[-1])
    ema_50 = float(close.ewm(span=50, adjust=False).mean().iloc[-1])

    # Bollinger Bands(20, 2)
    bb_mid_series = close.rolling(20, min_periods=1).mean()
    bb_std_series = close.rolling(20, min_periods=1).std(ddof=0).fillna(0.0)
    bb_upper_series = bb_mid_series + (2.0 * bb_std_series)
    bb_lower_series = bb_mid_series - (2.0 * bb_std_series)
    bb_upper = float(bb_upper_series.iloc[-1])
    bb_middle = float(bb_mid_series.iloc[-1])
    bb_lower = float(bb_lower_series.iloc[-1])
    bb_width = bb_upper - bb_lower
    bb_percent_b = float((close.iloc[-1] - bb_lower) / bb_width) if bb_width > 1e-6 else 0.5

    # VWAP (Intraday typical price proxy anchored with current bar H/L/C;
    # when multi-tick intraday data isn't published by market-watch, typical price (H+L+C)/3
    # represents session volume-weighted average price cleanly)
    typical_price = (high + low + close) / 3.0
    intraday_vwap = float(typical_price.iloc[-1])

    # Time-normalized RVOL against prior 20 trading days
    prior_volumes = volume.iloc[:-1].tail(20)
    avg_20d_vol = float(prior_volumes.mean()) if len(prior_volumes) > 0 else float(volume.iloc[-1])
    expected_vol_so_far = max(avg_20d_vol * max(time_fraction, 0.05), 1.0)
    rvol = float(volume.iloc[-1] / expected_vol_so_far)

    # OBV & 5-day OBV slope %
    direction = np.sign(close.diff().fillna(0.0))
    obv_series = (direction * volume).cumsum()
    obv_now = float(obv_series.iloc[-1])
    obv_5d_ago = float(obv_series.iloc[-6]) if len(obv_series) >= 6 else float(obv_series.iloc[0])
    obv_denom = max(abs(obv_5d_ago), 1.0)
    obv_slope_pct = ((obv_now - obv_5d_ago) / obv_denom) * 100.0

    # CMF(20)
    hl_range = (high - low).replace(0.0, np.nan)
    mfm = (((close - low) - (high - close)) / hl_range).fillna(0.0)
    mfv = mfm * volume
    cmf_vol_sum = volume.rolling(20, min_periods=1).sum().replace(0.0, np.nan)
    cmf_series = (mfv.rolling(20, min_periods=1).sum() / cmf_vol_sum).fillna(0.0)
    cmf_20 = float(cmf_series.iloc[-1])

    # ATR(14) & ADX(14)
    prev_close = close.shift(1).fillna(close.iloc[0])
    tr = pd.concat(
        [
            high - low,
            (high - prev_close).abs(),
            (low - prev_close).abs(),
        ],
        axis=1,
    ).max(axis=1)
    atr_series = _wilder_rma(tr, 14)
    atr_14 = float(np.nan_to_num(atr_series.iloc[-1], nan=float(tr.tail(14).mean())))

    up_move = high.diff().fillna(0.0)
    down_move = (-low.diff()).fillna(0.0)
    plus_dm = np.where((up_move > down_move) & (up_move > 0.0), up_move, 0.0)
    minus_dm = np.where((down_move > up_move) & (down_move > 0.0), down_move, 0.0)
    atr_safe = atr_series.replace(0.0, np.nan)
    plus_di_series = 100.0 * (_wilder_rma(pd.Series(plus_dm, index=df.index), 14) / atr_safe)
    minus_di_series = 100.0 * (_wilder_rma(pd.Series(minus_dm, index=df.index), 14) / atr_safe)
    di_sum = (plus_di_series + minus_di_series).replace(0.0, np.nan)
    dx_series = 100.0 * ((plus_di_series - minus_di_series).abs() / di_sum)
    adx_series = _wilder_rma(dx_series.fillna(0.0), 14)

    adx_14 = float(np.nan_to_num(adx_series.iloc[-1], nan=20.0))
    plus_di = float(np.nan_to_num(plus_di_series.iloc[-1], nan=20.0))
    minus_di = float(np.nan_to_num(minus_di_series.iloc[-1], nan=20.0))

    # Standard Floor Pivot Points from prior session
    ph = float(prev_bar["high"])
    pl = float(prev_bar["low"])
    pc = float(prev_bar["close"])
    pivot = (ph + pl + pc) / 3.0
    r1 = (2.0 * pivot) - pl
    s1 = (2.0 * pivot) - ph
    r2 = pivot + (ph - pl)
    s2 = pivot - (ph - pl)

    return IndicatorSnapshot(
        rsi_14=round(rsi_14, 2),
        stoch_k=round(stoch_k, 2),
        stoch_d=round(stoch_d, 2),
        macd=round(float(macd_line.iloc[-1]), 4),
        macd_signal=round(float(macd_signal_line.iloc[-1]), 4),
        macd_hist=round(float(macd_hist_line.iloc[-1]), 4),
        vwap=round(intraday_vwap, 2),
        rvol=round(rvol, 2),
        obv=round(obv_now, 0),
        obv_slope_pct=round(obv_slope_pct, 2),
        cmf_20=round(cmf_20, 4),
        ema_9=round(ema_9, 2),
        ema_21=round(ema_21, 2),
        ema_50=round(ema_50, 2),
        bb_upper=round(bb_upper, 2),
        bb_middle=round(bb_middle, 2),
        bb_lower=round(bb_lower, 2),
        bb_percent_b=round(bb_percent_b, 4),
        atr_14=round(max(atr_14, 0.01), 2),
        adx_14=round(adx_14, 2),
        plus_di=round(plus_di, 2),
        minus_di=round(minus_di, 2),
        pivot=round(pivot, 2),
        r1=round(r1, 2),
        r2=round(r2, 2),
        s1=round(s1, 2),
        s2=round(s2, 2),
    )
