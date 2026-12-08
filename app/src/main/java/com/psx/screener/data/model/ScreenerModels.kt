package com.psx.screener.data.model

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class MarketStatusDto(
    @Json(name = "is_open") val isOpen: Boolean,
    @Json(name = "session_name") val sessionName: String,
    @Json(name = "timezone") val timezone: String,
    @Json(name = "current_pkt_time") val currentPktTime: String,
    @Json(name = "elapsed_minutes") val elapsedMinutes: Int,
    @Json(name = "total_session_minutes") val totalSessionMinutes: Int,
    @Json(name = "time_fraction") val timeFraction: Double,
    @Json(name = "next_open_pkt") val nextOpenPkt: String,
    @Json(name = "note") val note: String,
)

@JsonClass(generateAdapter = true)
data class IndicatorSnapshotDto(
    @Json(name = "rsi_14") val rsi14: Double,
    @Json(name = "stoch_k") val stochK: Double,
    @Json(name = "stoch_d") val stochD: Double,
    @Json(name = "macd") val macd: Double,
    @Json(name = "macd_signal") val macdSignal: Double,
    @Json(name = "macd_hist") val macdHist: Double,
    @Json(name = "vwap") val vwap: Double,
    @Json(name = "rvol") val rvol: Double,
    @Json(name = "obv") val obv: Double,
    @Json(name = "obv_slope_pct") val obvSlopePct: Double,
    @Json(name = "cmf_20") val cmf20: Double,
    @Json(name = "ema_9") val ema9: Double,
    @Json(name = "ema_21") val ema21: Double,
    @Json(name = "ema_50") val ema50: Double,
    @Json(name = "bb_upper") val bbUpper: Double,
    @Json(name = "bb_middle") val bbMiddle: Double,
    @Json(name = "bb_lower") val bbLower: Double,
    @Json(name = "bb_percent_b") val bbPercentB: Double,
    @Json(name = "atr_14") val atr14: Double,
    @Json(name = "adx_14") val adx14: Double,
    @Json(name = "plus_di") val plusDi: Double,
    @Json(name = "minus_di") val minusDi: Double,
    @Json(name = "pivot") val pivot: Double,
    @Json(name = "r1") val r1: Double,
    @Json(name = "r2") val r2: Double,
    @Json(name = "s1") val s1: Double,
    @Json(name = "s2") val s2: Double,
)

@JsonClass(generateAdapter = true)
data class ScoreBreakdownDto(
    @Json(name = "total_score") val totalScore: Double,
    @Json(name = "week_52_low_proximity_score") val week52LowProximityScore: Double,
    @Json(name = "volume_vwap_score") val volumeVwapScore: Double,
    @Json(name = "oscillators_score") val oscillatorsScore: Double,
    @Json(name = "risk_reward_score") val riskRewardScore: Double,
)

@JsonClass(generateAdapter = true)
data class TradePlanDto(
    @Json(name = "entry") val entry: Double,
    @Json(name = "stop_loss") val stopLoss: Double,
    @Json(name = "take_profit_1") val takeProfit1: Double,
    @Json(name = "take_profit_2") val takeProfit2: Double,
    @Json(name = "risk_reward_ratio") val riskRewardRatio: Double,
    @Json(name = "upper_lock") val upperLock: Double,
    @Json(name = "lower_lock") val lowerLock: Double,
    @Json(name = "clamped_to_circuit") val clampedToCircuit: Boolean,
)

@JsonClass(generateAdapter = true)
data class StockRecommendationDto(
    @Json(name = "rank") val rank: Int,
    @Json(name = "symbol") val symbol: String,
    @Json(name = "company_name") val companyName: String,
    @Json(name = "sector") val sector: String,
    @Json(name = "is_shariah") val isShariah: Boolean,
    @Json(name = "current_price") val currentPrice: Double,
    @Json(name = "ldcp") val ldcp: Double,
    @Json(name = "open_price") val openPrice: Double,
    @Json(name = "high_price") val highPrice: Double,
    @Json(name = "low_price") val lowPrice: Double,
    @Json(name = "change_pkr") val changePkr: Double,
    @Json(name = "change_pct") val changePct: Double,
    @Json(name = "volume") val volume: Long,
    @Json(name = "week_52_low") val week52Low: Double,
    @Json(name = "week_52_high") val week52High: Double,
    @Json(name = "week_52_position_pct") val week52PositionPct: Double,
    @Json(name = "score") val score: ScoreBreakdownDto,
    @Json(name = "trade_plan") val tradePlan: TradePlanDto,
    @Json(name = "indicators") val indicators: IndicatorSnapshotDto,
    @Json(name = "signals") val signals: List<String>,
)

@JsonClass(generateAdapter = true)
data class RecommendationsResponseDto(
    @Json(name = "generated_at_pkt") val generatedAtPkt: String,
    @Json(name = "shariah_only") val shariahOnly: Boolean,
    @Json(name = "limit") val limit: Int,
    @Json(name = "total_screened") val totalScreened: Int,
    @Json(name = "total_eligible") val totalEligible: Int,
    @Json(name = "market_status") val marketStatus: MarketStatusDto,
    @Json(name = "recommendations") val recommendations: List<StockRecommendationDto>,
)

@JsonClass(generateAdapter = true)
data class HealthResponseDto(
    @Json(name = "status") val status: String,
    @Json(name = "market_status") val marketStatus: MarketStatusDto,
    @Json(name = "cache_path") val cachePath: String,
)
