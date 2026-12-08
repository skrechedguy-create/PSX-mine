package com.psx.screener.data.network

import com.psx.screener.data.model.HealthResponseDto
import com.psx.screener.data.model.RecommendationsResponseDto
import retrofit2.http.GET
import retrofit2.http.Query

interface PsxApiService {
    @GET("api/v1/recommendations")
    suspend fun getRecommendations(
        @Query("shariah_only") shariahOnly: Boolean,
        @Query("limit") limit: Int = 3,
        @Query("strict_hours") strictHours: Boolean = false,
    ): RecommendationsResponseDto

    @GET("health")
    suspend fun getHealth(): HealthResponseDto
}
