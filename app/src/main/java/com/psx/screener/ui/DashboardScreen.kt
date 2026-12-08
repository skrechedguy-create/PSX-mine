package com.psx.screener.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.psx.screener.data.model.MarketStatusDto
import com.psx.screener.data.repository.DataSourceMode
import com.psx.screener.ui.components.RecommendationCard
import com.psx.screener.ui.components.SettingsDialog
import com.psx.screener.ui.theme.BearishCrimson
import com.psx.screener.ui.theme.BearishCrimsonContainer
import com.psx.screener.ui.theme.BullishEmerald
import com.psx.screener.ui.theme.BullishEmeraldContainer
import com.psx.screener.ui.theme.ObsidianBackground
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

@Composable
fun DashboardScreen(
    state: ScreenerDashboardState,
    onToggleShariah: (Boolean) -> Unit,
    onRefresh: () -> Unit,
    onOpenSettings: () -> Unit,
    onDismissSettings: () -> Unit,
    onSaveBackendUrl: (String) -> Unit,
) {
    if (state.isSettingsOpen) {
        SettingsDialog(
            currentUrl = state.backendUrl,
            onDismiss = onDismissSettings,
            onSave = onSaveBackendUrl,
        )
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = ObsidianBackground,
        contentWindowInsets = WindowInsets.safeDrawing,
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            TerminalSurfaceElevated.copy(alpha = 0.45f),
                            ObsidianBackground,
                            ObsidianBackground,
                        ),
                    ),
                )
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 840.dp)
                    .padding(horizontal = 16.dp),
            ) {
                TopTerminalBar(
                    isRefreshing = state.isRefreshing,
                    onRefresh = onRefresh,
                    onOpenSettings = onOpenSettings,
                )

                if (state.isRefreshing && state.uiState is ScreenerUiState.Success) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp),
                        color = BullishEmerald,
                        trackColor = TerminalBorder,
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                val successState = state.uiState as? ScreenerUiState.Success
                FilterAndStatusStrip(
                    shariahOnly = state.shariahOnly,
                    onToggleShariah = onToggleShariah,
                    sourceMode = successState?.sourceMode,
                    marketStatus = successState?.data?.marketStatus,
                    totalScreened = successState?.data?.totalScreened,
                    totalEligible = successState?.data?.totalEligible,
                )

                Spacer(modifier = Modifier.height(12.dp))

                when (val ui = state.uiState) {
                    is ScreenerUiState.Loading -> {
                        LoadingStateCard(backendUrl = state.backendUrl)
                    }

                    is ScreenerUiState.Error -> {
                        ErrorStateCard(
                            message = ui.message,
                            onRetry = onRefresh,
                            onOpenSettings = onOpenSettings,
                        )
                    }

                    is ScreenerUiState.Success -> {
                        if (ui.data.recommendations.isEmpty()) {
                            EmptyStateCard(
                                marketNote = ui.data.marketStatus.note,
                                onRetry = onRefresh,
                            )
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("recommendations_list"),
                                contentPadding = PaddingValues(bottom = 24.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                items(
                                    items = ui.data.recommendations,
                                    key = { it.symbol },
                                ) { pick ->
                                    RecommendationCard(
                                        pick = pick,
                                        isDirectMode = ui.sourceMode == DataSourceMode.DIRECT_PSX,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TopTerminalBar(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.dashboard_title),
                style = MaterialTheme.typography.headlineLarge,
                color = TextPrimary,
            )
            Text(
                text = stringResource(R.string.dashboard_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = SignalCyan,
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onRefresh,
                enabled = !isRefreshing,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("refresh_button"),
            ) {
                Icon(
                    imageVector = Icons.Filled.Refresh,
                    contentDescription = stringResource(R.string.action_refresh),
                    tint = if (isRefreshing) TextMuted else BullishEmerald,
                )
            }

            IconButton(
                onClick = onOpenSettings,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("settings_button"),
            ) {
                Icon(
                    imageVector = Icons.Filled.Settings,
                    contentDescription = stringResource(R.string.action_settings),
                    tint = TextPrimary,
                )
            }
        }
    }
}

@Composable
private fun FilterAndStatusStrip(
    shariahOnly: Boolean,
    onToggleShariah: (Boolean) -> Unit,
    sourceMode: DataSourceMode?,
    marketStatus: MarketStatusDto?,
    totalScreened: Int?,
    totalEligible: Int?,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = TerminalSurface,
        border = BorderStroke(1.dp, TerminalBorder),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Verified,
                        contentDescription = stringResource(R.string.shariah_filter_label),
                        tint = if (shariahOnly) ShariahGold else TextMuted,
                        modifier = Modifier.size(18.dp),
                    )
                    Column {
                        Text(
                            text = stringResource(R.string.shariah_filter_label),
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary,
                        )
                        Text(
                            text = "Filter Top 3 to KMI-30 compliant equities",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted,
                        )
                    }
                }

                Switch(
                    checked = shariahOnly,
                    onCheckedChange = onToggleShariah,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = ObsidianBackground,
                        checkedTrackColor = ShariahGold,
                        uncheckedThumbColor = TextSecondary,
                        uncheckedTrackColor = TerminalSurfaceElevated,
                        uncheckedBorderColor = TerminalBorder,
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("shariah_toggle"),
                )
            }

            if (marketStatus != null || sourceMode != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (sourceMode != null) {
                            val isBackend = sourceMode == DataSourceMode.LIVE_BACKEND
                            val modeColor = if (isBackend) BullishEmerald else SignalCyan
                            val modeContainer = if (isBackend) BullishEmeraldContainer else SignalCyanContainer
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = modeContainer,
                                border = BorderStroke(0.5.dp, modeColor.copy(alpha = 0.4f)),
                                modifier = Modifier.testTag("data_source_badge"),
                            ) {
                                Text(
                                    text = stringResource(
                                        if (isBackend) R.string.source_live_backend else R.string.source_direct_psx,
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = modeColor,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }

                        if (marketStatus != null) {
                            val openColor = if (marketStatus.isOpen) BullishEmerald else ShariahGold
                            val openContainer = if (marketStatus.isOpen) BullishEmeraldContainer else ShariahGoldContainer

                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = openContainer,
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(openColor),
                                    )
                                    Text(
                                        text = stringResource(
                                            if (marketStatus.isOpen) R.string.market_open else R.string.market_closed,
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = openColor,
                                    )
                                }
                            }
                        }
                    }

                    if (totalScreened != null && totalEligible != null) {
                        Text(
                            text = "$totalEligible/$totalScreened eligible",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LoadingStateCard(backendUrl: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = TerminalSurface,
        border = BorderStroke(1.dp, TerminalBorder),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            CircularProgressIndicator(color = BullishEmerald)
            Text(
                text = "Scanning PSX Market Watch & Technicals…",
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
                textAlign = TextAlign.Center,
            )
            Text(
                text = "Fetching RSI, VWAP, RVOL, MACD, Pivots, and Circuit Limits from $backendUrl",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun ErrorStateCard(
    message: String,
    onRetry: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = TerminalSurface,
        border = BorderStroke(1.dp, BearishCrimson.copy(alpha = 0.5f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(BearishCrimsonContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.CloudOff,
                    contentDescription = stringResource(R.string.error_title),
                    tint = BearishCrimson,
                    modifier = Modifier.size(26.dp),
                )
            }
            Text(
                text = stringResource(R.string.error_title),
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                textAlign = TextAlign.Center,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = onOpenSettings,
                    border = BorderStroke(1.dp, SignalCyan),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("error_settings_button"),
                ) {
                    Text("Server URL", color = SignalCyan)
                }
                Button(
                    onClick = onRetry,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BullishEmerald,
                        contentColor = ObsidianBackground,
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("retry_button"),
                ) {
                    Text(stringResource(R.string.action_retry))
                }
            }
        }
    }
}

@Composable
private fun EmptyStateCard(
    marketNote: String,
    onRetry: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = TerminalSurface,
        border = BorderStroke(1.dp, TerminalBorder),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.Analytics,
                contentDescription = stringResource(R.string.empty_title),
                tint = SignalCyan,
                modifier = Modifier.size(40.dp),
            )
            Text(
                text = stringResource(R.string.empty_title),
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
            )
            Text(
                text = stringResource(R.string.empty_message),
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                textAlign = TextAlign.Center,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Schedule,
                    contentDescription = null,
                    tint = ShariahGold,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = marketNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = ShariahGold,
                    textAlign = TextAlign.Center,
                )
            }
            Button(
                onClick = onRetry,
                colors = ButtonDefaults.buttonColors(
                    containerColor = BullishEmerald,
                    contentColor = ObsidianBackground,
                ),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("empty_retry_button"),
            ) {
                Text(stringResource(R.string.action_refresh))
            }
        }
    }
}
