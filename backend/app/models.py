from __future__ import annotations

from pydantic import BaseModel, Field


class MarketStatus(BaseModel):
    is_open: bool
    session_name: str
    timezone: str = "Asia/Karachi"
    current_pkt_time: str
    elapsed_minutes: int
    total_session_minutes: int
    time_fraction: float
    next_open_pkt: str
    note: str


class IndicatorSnapshot(BaseModel):
    rsi_14: float
    stoch_k: float
    stoch_d: float
    macd: float
    macd_signal: float
    macd_hist: float
    vwap: float
    rvol: float
    obv: float
    obv_slope_pct: float
    cmf_20: float
    ema_9: float
    ema_21: float
    ema_50: float
    bb_upper: float
    bb_middle: float
    bb_lower: float
    bb_percent_b: float
    atr_14: float
    adx_14: float
    plus_di: float
    minus_di: float
    pivot: float
    r1: float
    r2: float
    s1: float
    s2: float


class ScoreBreakdown(BaseModel):
    total_score: float = Field(..., ge=0.0, le=100.0)
    week_52_low_proximity_score: float = Field(..., ge=0.0, le=30.0)
    volume_vwap_score: float = Field(..., ge=0.0, le=30.0)
    oscillators_score: float = Field(..., ge=0.0, le=25.0)
    risk_reward_score: float = Field(..., ge=0.0, le=15.0)


class TradePlan(BaseModel):
    entry: float
    stop_loss: float
    take_profit_1: float
    take_profit_2: float
    risk_reward_ratio: float
    upper_lock: float
    lower_lock: float
    clamped_to_circuit: bool


class StockRecommendation(BaseModel):
    rank: int
    symbol: str
    company_name: str
    sector: str
    is_shariah: bool
    current_price: float
    ldcp: float
    open_price: float
    high_price: float
    low_price: float
    change_pkr: float
    change_pct: float
    volume: int
    week_52_low: float
    week_52_high: float
    week_52_position_pct: float
    score: ScoreBreakdown
    trade_plan: TradePlan
    indicators: IndicatorSnapshot
    signals: list[str]


class RecommendationsResponse(BaseModel):
    generated_at_pkt: str
    shariah_only: bool
    limit: int
    total_screened: int
    total_eligible: int
    market_status: MarketStatus
    recommendations: list[StockRecommendation]


class HealthResponse(BaseModel):
    status: str
    market_status: MarketStatus
    cache_path: str
