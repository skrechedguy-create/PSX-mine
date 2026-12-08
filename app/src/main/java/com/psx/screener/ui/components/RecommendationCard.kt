package com.psx.screener.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.psx.screener.data.model.StockRecommendationDto
import com.psx.screener.ui.theme.BearishCrimson
import com.psx.screener.ui.theme.BearishCrimsonContainer
import com.psx.screener.ui.theme.BullishEmerald
import com.psx.screener.ui.theme.BullishEmeraldContainer
import com.psx.screener.ui.theme.MonoFontFamily
import com.psx.screener.ui.theme.ShariahGold
import com.psx.screener.ui.theme.ShariahGoldContainer
import com.psx.screener.ui.theme.SignalCyan
import com.psx.screener.ui.theme.SignalCyanContainer
import com.psx.screener.ui.theme.TerminalBorder
import com.psx.screener.ui.theme.TerminalSurface
import com.psx.screener.ui.theme.TerminalSurfaceElevated
import com.psx.screener.ui.theme.TextMuted
import com.psx.screener.ui.theme.TextPrimary
import com.psx.screener.ui.theme.TextSecondary
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecommendationCard(
    pick: StockRecommendationDto,
    isDirectMode: Boolean = false,
    modifier: Modifier = Modifier,
) {
    var expanded by remember(pick.symbol) { mutableStateOf(pick.rank == 1) }

    val isPositive = pick.changePct >= 0.0
    val changeColor = if (isPositive) BullishEmerald else BearishCrimson
    val changeBg = if (isPositive) BullishEmeraldContainer else BearishCrimsonContainer
    val scoreColor = when {
        pick.score.totalScore >= 75.0 -> BullishEmerald
        pick.score.totalScore >= 55.0 -> SignalCyan
        else -> ShariahGold
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("pick_card_${pick.rank}"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = TerminalSurface),
        border = BorderStroke(
            width = 1.dp,
            brush = Brush.linearGradient(
                colors = listOf(
                    if (pick.rank == 1) BullishEmerald.copy(alpha = 0.55f) else TerminalBorder,
                    TerminalBorder,
                ),
            ),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Header Row: Rank, Symbol, Shariah pill, Live Price & % Change
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(
                                if (pick.rank == 1) BullishEmeraldContainer else TerminalSurfaceElevated,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "#${pick.rank}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (pick.rank == 1) BullishEmerald else TextPrimary,
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = pick.symbol,
                                style = MaterialTheme.typography.headlineSmall,
                                color = TextPrimary,
                            )
                            if (pick.isShariah) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = ShariahGoldContainer,
                                    border = BorderStroke(0.5.dp, ShariahGold.copy(alpha = 0.5f)),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Verified,
                                            contentDescription = stringResource(R.string.shariah_badge),
                                            tint = ShariahGold,
                                            modifier = Modifier.size(11.dp),
                                        )
                                        Text(
                                            text = stringResource(R.string.shariah_badge),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ShariahGold,
                                        )
                                    }
                                }
                            }
                        }
                        Text(
                            text = pick.companyName,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "PKR ${formatDecimal(pick.currentPrice)}",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = TextPrimary,
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = changeBg,
                    ) {
                        Text(
                            text = String.format(
                                Locale.US,
                                "%+.2f (%.2f%%)",
                                pick.changePkr,
                                pick.changePct,
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = changeColor,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }

            // Composite Score & 4-Pillar Breakdown
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = TerminalSurfaceElevated,
                border = BorderStroke(0.5.dp, TerminalBorder),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(
                                text = "QUANT SCORE",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted,
                            )
                            Text(
                                text = "Vol ${formatVolume(pick.volume)}  •  RVOL ${formatDecimal(pick.indicators.rvol)}x",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                            )
                        }
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                text = formatDecimal(pick.score.totalScore, 1),
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    fontFamily = MonoFontFamily,
                                ),
                                color = scoreColor,
                            )
                            Text(
                                text = "/100",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted,
                                modifier = Modifier.padding(bottom = 3.dp, start = 2.dp),
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ScorePillar(
                            label = if (isDirectMode) "Bounce" else "52W Low",
                            value = pick.score.week52LowProximityScore,
                            max = 30.0,
                            color = BullishEmerald,
                            modifier = Modifier.weight(1f),
                        )
                        ScorePillar(
                            label = "Vol/VWAP",
                            value = pick.score.volumeVwapScore,
                            max = 30.0,
                            color = SignalCyan,
                            modifier = Modifier.weight(1f),
                        )
                        ScorePillar(
                            label = if (isDirectMode) "Mom." else "Osc",
                            value = pick.score.oscillatorsScore,
                            max = 25.0,
                            color = ShariahGold,
                            modifier = Modifier.weight(1f),
                        )
                        ScorePillar(
                            label = "R:R",
                            value = pick.score.riskRewardScore,
                            max = 15.0,
                            color = BullishEmerald,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            // Trade Execution Matrix (Entry / SL / TP1 / TP2) + PSX Circuit Breaker Limits
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "INTRADAY TRADE PLAN",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                    )
                    Text(
                        text = "R:R ${formatDecimal(pick.tradePlan.riskRewardRatio)}:1",
                        style = MaterialTheme.typography.labelMedium,
                        color = BullishEmerald,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TradeLevelCell(
                        label = "ENTRY",
                        price = pick.tradePlan.entry,
                        accent = SignalCyan,
                        modifier = Modifier.weight(1f),
                    )
                    TradeLevelCell(
                        label = "STOP LOSS",
                        price = pick.tradePlan.stopLoss,
                        accent = BearishCrimson,
                        modifier = Modifier.weight(1f),
                    )
                    TradeLevelCell(
                        label = "TP 1",
                        price = pick.tradePlan.takeProfit1,
                        accent = BullishEmerald,
                        modifier = Modifier.weight(1f),
                    )
                    TradeLevelCell(
                        label = "TP 2",
                        price = pick.tradePlan.takeProfit2,
                        accent = BullishEmerald,
                        modifier = Modifier.weight(1f),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = "PSX circuit limits",
                            tint = TextMuted,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = "Circuit [${formatDecimal(pick.tradePlan.lowerLock)} – ${formatDecimal(pick.tradePlan.upperLock)}]",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                        )
                    }
                    if (pick.tradePlan.clampedToCircuit) {
                        Text(
                            text = "Clamped",
                            style = MaterialTheme.typography.labelSmall,
                            color = ShariahGold,
                        )
                    }
                }
            }

            // Signal Reasons
            if (pick.signals.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    pick.signals.forEach { reason ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = SignalCyanContainer,
                            border = BorderStroke(0.5.dp, SignalCyan.copy(alpha = 0.35f)),
                        ) {
                            Text(
                                text = reason,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextPrimary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }

            // Expandable Technical Indicators Drawer
            HorizontalDivider(color = TerminalBorder, thickness = 0.75.dp)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 4.dp, vertical = 6.dp)
                    .testTag("toggle_indicators_${pick.rank}"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (expanded) "Hide Technical Matrix" else "View 11+ Technical Indicators",
                    style = MaterialTheme.typography.titleSmall,
                    color = SignalCyan,
                )
                Icon(
                    imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = if (expanded) "Collapse indicators" else "Expand indicators",
                    tint = SignalCyan,
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    IndicatorRow(
                        items = listOf(
                            "RSI(14)" to formatDecimal(pick.indicators.rsi14, 1),
                            "Stoch K/D" to "${formatDecimal(pick.indicators.stochK, 0)}/${formatDecimal(pick.indicators.stochD, 0)}",
                            "MACD Hist" to String.format(Locale.US, "%+.2f", pick.indicators.macdHist),
                        ),
                    )
                    IndicatorRow(
                        items = listOf(
                            "VWAP" to formatDecimal(pick.indicators.vwap),
                            "CMF(20)" to String.format(Locale.US, "%+.2f", pick.indicators.cmf20),
                            "OBV Δ5D" to String.format(Locale.US, "%+.1f%%", pick.indicators.obvSlopePct),
                        ),
                    )
                    IndicatorRow(
                        items = listOf(
                            "EMA 9/21" to "${formatDecimal(pick.indicators.ema9, 1)}/${formatDecimal(pick.indicators.ema21, 1)}",
                            "EMA 50" to formatDecimal(pick.indicators.ema50, 1),
                            "BB %B" to formatDecimal(pick.indicators.bbPercentB),
                        ),
                    )
                    IndicatorRow(
                        items = listOf(
                            "ATR(14)" to formatDecimal(pick.indicators.atr14),
                            "ADX(14)" to formatDecimal(pick.indicators.adx14, 1),
                            "52W Pos" to "${formatDecimal(pick.week52PositionPct, 0)}%",
                        ),
                    )
                    IndicatorRow(
                        items = listOf(
                            "Pivot S1" to formatDecimal(pick.indicators.s1),
                            "Pivot P" to formatDecimal(pick.indicators.pivot),
                            "Pivot R1" to formatDecimal(pick.indicators.r1),
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun ScorePillar(
    label: String,
    value: Double,
    max: Double,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val fraction = (value / max).toFloat().coerceIn(0f, 1f)
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
            )
            Text(
                text = formatDecimal(value, 0),
                style = MaterialTheme.typography.labelSmall,
                color = TextPrimary,
            )
        }
        LinearProgressIndicator(
            progress = { fraction },
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp)),
            color = color,
            trackColor = TerminalBorder,
        )
    }
}

@Composable
private fun TradeLevelCell(
    label: String,
    price: Double,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = TerminalSurfaceElevated,
        border = BorderStroke(0.5.dp, accent.copy(alpha = 0.35f)),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
                maxLines = 1,
            )
            Text(
                text = formatDecimal(price),
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = accent,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun IndicatorRow(items: List<Pair<String, String>>) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items.forEach { (label, value) ->
            Surface(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(8.dp),
                color = TerminalSurfaceElevated,
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                        maxLines = 1,
                    )
                    Text(
                        text = value,
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

private fun formatDecimal(value: Double, decimals: Int = 2): String {
    return String.format(Locale.US, "%.${decimals}f", value)
}

private fun formatVolume(volume: Long): String {
    return when {
        volume >= 1_000_000L -> String.format(Locale.US, "%.2fM", volume / 1_000_000.0)
        volume >= 1_000L -> String.format(Locale.US, "%.1fK", volume / 1_000.0)
        else -> volume.toString()
    }
}
