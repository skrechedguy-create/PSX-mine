package com.psx.screener.data.repository

import com.psx.screener.data.direct.DirectPsxScraper
import com.psx.screener.data.model.RecommendationsResponseDto
import com.psx.screener.data.network.PsxApiService
import com.psx.screener.data.network.RetrofitClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class DataSourceMode {
    LIVE_BACKEND,
    DIRECT_PSX,
}

data class ScreenerFetchResult(
    val response: RecommendationsResponseDto,
    val sourceMode: DataSourceMode,
    val fallbackReason: String? = null,
)

class ScreenerRepository(
    private val serviceFactory: (String) -> PsxApiService = { url -> RetrofitClient.createApiService(url) },
    private val directScraper: DirectPsxScraper = DirectPsxScraper(),
) {
    suspend fun fetchTopRecommendations(
        baseUrl: String,
        shariahOnly: Boolean,
        limit: Int = 3,
    ): Result<ScreenerFetchResult> = withContext(Dispatchers.IO) {
        val primaryError: Throwable? = try {
            val api = serviceFactory(baseUrl)
            val response = api.getRecommendations(
                shariahOnly = shariahOnly,
                limit = limit,
                strictHours = false,
            )
            return@withContext Result.success(
                ScreenerFetchResult(
                    response = response,
                    sourceMode = DataSourceMode.LIVE_BACKEND,
                ),
            )
        } catch (t: Throwable) {
            t
        }

        // Primary backend unreachable/timed out -> automatic Direct PSX On-Device Fallback
        val directResult = directScraper.fetchTopRecommendations(
            shariahOnly = shariahOnly,
            limit = limit,
        )

        directResult.fold(
            onSuccess = { directResponse ->
                Result.success(
                    ScreenerFetchResult(
                        response = directResponse,
                        sourceMode = DataSourceMode.DIRECT_PSX,
                        fallbackReason = primaryError?.localizedMessage,
                    ),
                )
            },
            onFailure = { directError ->
                val combinedMessage = buildString {
                    append("Backend ($baseUrl) unreachable")
                    primaryError?.localizedMessage?.let { append(" ($it)") }
                    append(" and Direct PSX fallback failed: ")
                    append(directError.localizedMessage ?: "Network unavailable")
                }
                Result.failure(Exception(combinedMessage, directError))
            },
        )
    }
}
