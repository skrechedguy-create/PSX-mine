package com.psx.screener

import com.psx.screener.data.direct.DirectPsxScraper
import com.psx.screener.data.model.HealthResponseDto
import com.psx.screener.data.model.RecommendationsResponseDto
import com.psx.screener.data.network.PsxApiService
import com.psx.screener.data.network.RetrofitClient
import com.psx.screener.data.repository.DataSourceMode
import com.psx.screener.data.repository.ScreenerRepository
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class ScreenerTest {

    private val sampleMarketWatchHtml = """
        <table>
          <thead>
            <tr>
              <th>SYMBOL</th><th>SECTOR</th><th>LISTED IN</th>
              <th>LDCP</th><th>OPEN</th><th>HIGH</th><th>LOW</th>
              <th>CURRENT</th><th>CHANGE</th><th>CHANGE (%)</th><th>VOLUME</th>
            </tr>
          </thead>
          <tbody>
            <tr>
              <td><a title="Oil &amp; Gas Dev Co">OGDC</a></td>
              <td>OIL &amp; GAS</td>
              <td>KSE100 KMI30</td>
              <td>110.00</td><td>110.50</td><td>114.00</td><td>109.50</td>
              <td>112.50</td><td>2.50</td><td>2.27%</td><td>1,450,000</td>
            </tr>
            <tr>
              <td><a title="Meezan Bank">MEBL</a></td>
              <td>COMMERCIAL BANKS</td>
              <td>KSE100 KMI30</td>
              <td>210.00</td><td>211.00</td><td>216.00</td><td>208.00</td>
              <td>214.00</td><td>4.00</td><td>1.90%</td><td>900,000</td>
            </tr>
            <tr>
              <td><a title="Systems Limited">SYS</a></td>
              <td>TECHNOLOGY</td>
              <td>KSE100 KMI30</td>
              <td>400.00</td><td>402.00</td><td>412.00</td><td>398.00</td>
              <td>407.00</td><td>7.00</td><td>1.75%</td><td>550,000</td>
            </tr>
            <tr>
              <td><a title="Habib Bank Limited">HBL</a></td>
              <td>COMMERCIAL BANKS</td>
              <td>KSE100</td>
              <td>150.00</td><td>150.00</td><td>154.00</td><td>149.00</td>
              <td>152.50</td><td>2.50</td><td>1.67%</td><td>1,100,000</td>
            </tr>
            <tr>
              <td><a>UPPERLOCK</a></td>
              <td>CEMENT</td>
              <td>KSE100</td>
              <td>100.00</td><td>105.00</td><td>107.50</td><td>104.00</td>
              <td>107.00</td><td>7.00</td><td>7.00%</td><td>2,000,000</td>
            </tr>
            <tr>
              <td><a>PENNY</a></td>
              <td>TEXTILE</td>
              <td>ALLSHR</td>
              <td>12.00</td><td>12.00</td><td>12.50</td><td>11.80</td>
              <td>12.20</td><td>0.20</td><td>1.67%</td><td>800,000</td>
            </tr>
            <tr class="defaulter">
              <td><a>BADCO</a></td>
              <td>DEFAULTER SEGMENT</td>
              <td>ALLSHR</td>
              <td>35.00</td><td>35.00</td><td>36.00</td><td>34.50</td>
              <td>35.50</td><td>0.50</td><td>1.43%</td><td>600,000</td>
            </tr>
          </tbody>
        </table>
    """.trimIndent()

    @Test
    fun `normalizeBaseUrl adds http scheme and trailing slash when missing`() {
        assertEquals(
            "http://192.168.1.10:8000/",
            RetrofitClient.normalizeBaseUrl("192.168.1.10:8000"),
        )
        assertEquals(
            "https://psx.example.com/",
            RetrofitClient.normalizeBaseUrl("https://psx.example.com"),
        )
        assertEquals(
            "http://10.0.2.2:8000/",
            RetrofitClient.normalizeBaseUrl("  http://10.0.2.2:8000/  "),
        )
    }

    @Test
    fun `direct scraper parses market watch filters defaulters upper locks and clamps circuit levels`() {
        val scraper = DirectPsxScraper()
        val parsed = scraper.parseMarketWatchHtml(sampleMarketWatchHtml)
        assertEquals(7, parsed.size)

        val result = scraper.scoreAndRankRows(
            rows = parsed,
            shariahOnly = true,
            limit = 3,
        )

        assertEquals(3, result.recommendations.size)
        val symbols = result.recommendations.map { it.symbol }
        assertFalse(symbols.contains("BADCO"))
        assertFalse(symbols.contains("PENNY"))
        assertFalse(symbols.contains("UPPERLOCK"))
        assertFalse(symbols.contains("HBL")) // not KMI-30 when shariahOnly = true

        result.recommendations.forEach { pick ->
            assertTrue(pick.isShariah)
            assertTrue(pick.score.totalScore in 0.0..100.0)
            assertTrue(pick.tradePlan.lowerLock <= pick.tradePlan.stopLoss)
            assertTrue(pick.tradePlan.stopLoss < pick.tradePlan.entry)
            assertTrue(pick.tradePlan.entry < pick.tradePlan.takeProfit1)
            assertTrue(pick.tradePlan.takeProfit1 <= pick.tradePlan.takeProfit2)
            assertTrue(pick.tradePlan.takeProfit2 <= pick.tradePlan.upperLock)
        }
    }

    @Test
    fun `hybrid repository automatically falls back to direct psx when backend is unreachable`() = runTest {
        val failingApi = object : PsxApiService {
            override suspend fun getRecommendations(
                shariahOnly: Boolean,
                limit: Int,
                strictHours: Boolean,
            ): RecommendationsResponseDto {
                throw IOException("Connection refused")
            }

            override suspend fun getHealth(): HealthResponseDto {
                throw IOException("Connection refused")
            }
        }

        val fakePsxClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req: Request = chain.request()
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(sampleMarketWatchHtml.toResponseBody("text/html".toMediaType()))
                    .build()
            }
            .build()

        val repo = ScreenerRepository(
            serviceFactory = { failingApi },
            directScraper = DirectPsxScraper(httpClient = fakePsxClient),
        )

        val result = repo.fetchTopRecommendations(
            baseUrl = "http://10.0.2.2:8000/",
            shariahOnly = false,
            limit = 3,
        )

        assertTrue(result.isSuccess)
        val fetchResult = result.getOrThrow()
        assertEquals(DataSourceMode.DIRECT_PSX, fetchResult.sourceMode)
        assertEquals(3, fetchResult.response.recommendations.size)
    }
}
