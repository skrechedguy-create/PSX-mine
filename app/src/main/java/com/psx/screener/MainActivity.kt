package com.psx.screener

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.psx.screener.data.preferences.SettingsRepository
import com.psx.screener.data.repository.ScreenerRepository
import com.psx.screener.ui.DashboardScreen
import com.psx.screener.ui.ScreenerViewModel
import com.psx.screener.ui.theme.ObsidianBackground
import com.psx.screener.ui.theme.PsxScreenerTheme

class MainActivity : ComponentActivity() {

    private val viewModel: ScreenerViewModel by viewModels {
        ScreenerViewModel.Factory(
            settingsRepository = SettingsRepository(applicationContext),
            screenerRepository = ScreenerRepository(),
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(ObsidianBackground.toArgb()),
            navigationBarStyle = SystemBarStyle.dark(ObsidianBackground.toArgb()),
        )
        setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()
            PsxScreenerTheme {
                DashboardScreen(
                    state = state,
                    onToggleShariah = viewModel::toggleShariah,
                    onRefresh = viewModel::refresh,
                    onOpenSettings = viewModel::openSettings,
                    onDismissSettings = viewModel::closeSettings,
                    onSaveBackendUrl = viewModel::saveBackendUrl,
                )
            }
        }
    }
}
