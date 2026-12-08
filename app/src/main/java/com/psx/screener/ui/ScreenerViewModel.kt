package com.psx.screener.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.psx.screener.data.model.RecommendationsResponseDto
import com.psx.screener.data.network.RetrofitClient
import com.psx.screener.data.preferences.SettingsRepository
import com.psx.screener.data.repository.DataSourceMode
import com.psx.screener.data.repository.ScreenerRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface ScreenerUiState {
    data object Loading : ScreenerUiState
    data class Success(
        val data: RecommendationsResponseDto,
        val sourceMode: DataSourceMode,
    ) : ScreenerUiState
    data class Error(val message: String, val backendUrl: String) : ScreenerUiState
}

data class ScreenerDashboardState(
    val uiState: ScreenerUiState = ScreenerUiState.Loading,
    val shariahOnly: Boolean = false,
    val backendUrl: String = RetrofitClient.DEFAULT_BASE_URL,
    val isRefreshing: Boolean = false,
    val isSettingsOpen: Boolean = false,
)

class ScreenerViewModel(
    private val settingsRepository: SettingsRepository,
    private val screenerRepository: ScreenerRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(ScreenerDashboardState())
    val state: StateFlow<ScreenerDashboardState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val prefs = settingsRepository.preferencesFlow.first()
            _state.update {
                it.copy(
                    backendUrl = prefs.backendUrl,
                    shariahOnly = prefs.shariahOnly,
                )
            }
            loadRecommendations(showFullLoading = true)
        }
    }

    fun refresh() {
        loadRecommendations(showFullLoading = _state.value.uiState !is ScreenerUiState.Success)
    }

    fun toggleShariah(enabled: Boolean) {
        if (_state.value.shariahOnly == enabled) return
        _state.update { it.copy(shariahOnly = enabled) }
        viewModelScope.launch {
            settingsRepository.setShariahOnly(enabled)
            loadRecommendations(showFullLoading = false)
        }
    }

    fun openSettings() {
        _state.update { it.copy(isSettingsOpen = true) }
    }

    fun closeSettings() {
        _state.update { it.copy(isSettingsOpen = false) }
    }

    fun saveBackendUrl(rawUrl: String) {
        val normalized = RetrofitClient.normalizeBaseUrl(rawUrl.ifBlank { RetrofitClient.DEFAULT_BASE_URL })
        _state.update {
            it.copy(
                backendUrl = normalized,
                isSettingsOpen = false,
            )
        }
        viewModelScope.launch {
            settingsRepository.setBackendUrl(normalized)
            loadRecommendations(showFullLoading = true)
        }
    }

    private fun loadRecommendations(showFullLoading: Boolean) {
        viewModelScope.launch {
            val currentUrl = _state.value.backendUrl
            val shariah = _state.value.shariahOnly

            _state.update {
                it.copy(
                    uiState = if (showFullLoading) ScreenerUiState.Loading else it.uiState,
                    isRefreshing = true,
                )
            }

            val result = screenerRepository.fetchTopRecommendations(
                baseUrl = currentUrl,
                shariahOnly = shariah,
                limit = 3,
            )

            result.fold(
                onSuccess = { fetchResult ->
                    _state.update {
                        it.copy(
                            uiState = ScreenerUiState.Success(
                                data = fetchResult.response,
                                sourceMode = fetchResult.sourceMode,
                            ),
                            isRefreshing = false,
                        )
                    }
                },
                onFailure = { throwable ->
                    _state.update {
                        it.copy(
                            uiState = ScreenerUiState.Error(
                                message = throwable.localizedMessage
                                    ?: "Unable to fetch PSX market data.",
                                backendUrl = currentUrl,
                            ),
                            isRefreshing = false,
                        )
                    }
                },
            )
        }
    }

    class Factory(
        private val settingsRepository: SettingsRepository,
        private val screenerRepository: ScreenerRepository = ScreenerRepository(),
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ScreenerViewModel(
                settingsRepository = settingsRepository,
                screenerRepository = screenerRepository,
            ) as T
        }
    }
}
