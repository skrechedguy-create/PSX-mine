package com.psx.screener.data.direct

import com.psx.screener.data.model.IndicatorSnapshotDto
import com.psx.screener.data.model.RecommendationsResponseDto
import com.psx.screener.data.model.ScoreBreakdownDto
import com.psx.screener.data.model.StockRecommendationDto
import com.psx.screener.data.model.TradePlanDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

data class DirectMarketWatchRow(
    val symbol: String,
    val companyName: String,
    val sector: String,
    val listedIn: String,
    val ldcp: Double,
    val openPrice: Double,
    val highPrice: Double,
    val lowPrice: Double,
    val currentPrice: Double,
    val changePkr: Double,
    val changePct: Double,
    val volume: Long,
    val isShariah: Boolean,
    val isDefaulter: Boolean,
)

class DirectPsxScraper(
    private val httpClient: OkHttpClient = defaultHttpClient,
) {
    companion object {
        const val PSX_MARKET_WATCH_URL = "https://dps.psx.com.pk/market-watch"
        private const val MIN_PRICE_PKR = 20.0
        private const val MIN_VOLUME = 250_000L
        private const val UPPER_LOCK_SKIP_RATIO = 0.985

        private val EXCLUDED_KEYWORDS = listOf(
            "DEFAULTER",
            "NON-COMPLIANT",
            "NON COMPLIANT",
            "SUSPENDED",
            "DELISTED",
        )

        private val KMI30_FALLBACK_SYMBOLS = setOf(
            "OGDC", "PPL", "MARI", "POL", "HUBC", "KEL", "KAPCO", "ENGRO",
            "EFERT", "FFC", "LUCK", "DGKC", "MLCF", "CHCC", "PIOC", "FCCL",
            "KOHC", "PSO", "SNGP", "SSGC", "ATRL", "PRL", "SYS", "AVN", "TRG",
            "MEBL", "FABL", "INIL", "MUGHAL", "ISL", "SEARL", "GLAXO", "HCAR",
            "INDU", "MTL", "UNITY", "CNERGY", "PAEL", "TGL", "GHNI", "SAZEW",
        )

        private val defaultHttpClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(25, TimeUnit.SECONDS)
                .build()
        }
    }

    suspend fun fetchTopRecommendations(
        shariahOnly: Boolean,
        limit: Int = 3,
    ): Result<RecommendationsResponseDto> = withContext(Dispatchers.IO) {
        try {
            val html = fetchMarketWatchHtml()
            val allRows = parseMarketWatchHtml(html)
            if (allRows.isEmpty()) {
                return@withContext Result.failure(
                    IOException("PSX Market Watch returned no parseable stock rows."),
                )
            }
            Result.success(
                scoreAndRankRows(
                    rows = allRows,
                    shariahOnly = shariahOnly,
                    limit = limit,
                ),
            )
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private fun fetchMarketWatchHtml(): String {
        val request = Request.Builder()
            .url(PSX_MARKET_WATCH_URL)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/129.0.0.0 Mobile Safari/537.36",
            )
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .get()
            .build()

        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("PSX Market Watch returned HTTP ${response.code}")
            }
            return response.body?.string()
                ?: throw IOException("Empty response body from PSX Market Watch")
        }
    }

    fun parseMarketWatchHtml(html: String): List<DirectMarketWatchRow> {
        val doc = Jsoup.parse(html)
        val table = doc.selectFirst("table") ?: return emptyList()
        val headers = table.select("thead th, thead td")
            .map { it.text().trim().uppercase(Locale.US) }

        fun findCol(vararg names: String): Int? {
            headers.forEachIndexed { index, header ->
                if (names.any { header.contains(it) }) return index
            }
            return null
        }

        val idxSymbol = findCol("SYMBOL") ?: 0
        val idxSector = findCol("SECTOR") ?: 1
        val idxListed = findCol("LISTED") ?: 2
        val idxLdcp = findCol("LDCP") ?: 3
        val idxOpen = findCol("OPEN") ?: 4
        val idxHigh = findCol("HIGH") ?: 5
        val idxLow = findCol("LOW") ?: 6
        val idxCurrent = findCol("CURRENT") ?: 7
        val idxChange = findCol("CHANGE") ?: 8
        val idxChangePct = findCol("CHANGE (%)", "CHANGE%", "%") ?: 9
        val idxVolume = findCol("VOLUME") ?: 10

        val bodyRows = table.select("tbody tr").ifEmpty { table.select("tr") }
        val parsed = mutableListOf<DirectMarketWatchRow>()

        for (tr in bodyRows) {
            val cells = tr.select("td")
            if (cells.size < 8) continue

            fun cellText(index: Int): String =
                if (index in cells.indices) cells[index].text().trim() else ""

            val symbolCell = cells[idxSymbol]
            val anchor = symbolCell.selectFirst("a")
            val rawSymbol = (anchor?.text() ?: symbolCell.text()).trim()
            val symbol = rawSymbol.uppercase(Locale.US).replace(Regex("[^A-Z0-9.\\-]"), "")
            if (symbol.isBlank()) continue

            val companyName = anchor?.attr("data-tippy")?.trim()?.takeIf { it.isNotEmpty() }
                ?: anchor?.attr("title")?.trim()?.takeIf { it.isNotEmpty() }
                ?: symbol

            val sector = cellText(idxSector)
            val listedIn = cellText(idxListed)

            val ldcp = parseDouble(cellText(idxLdcp)) ?: 0.0
            val openP = parseDouble(cellText(idxOpen)) ?: ldcp
            val highP = parseDouble(cellText(idxHigh)) ?: max(openP, ldcp)
            val lowP = parseDouble(cellText(idxLow)) ?: min(openP, ldcp)
            val currentP = parseDouble(cellText(idxCurrent)) ?: 0.0
            val changePkr = parseDouble(cellText(idxChange))
                ?: if (ldcp > 0.0) round2(currentP - ldcp) else 0.0
            val changePct = parseDouble(cellText(idxChangePct))
                ?: if (ldcp > 0.0) round2(((currentP - ldcp) / ldcp) * 100.0) else 0.0
            val volume = parseLong(cellText(idxVolume))

            val rowMeta = "$rawSymbol $companyName $sector $listedIn ${tr.text()} ${tr.className()}"
                .uppercase(Locale.US)
            val isDefaulter = EXCLUDED_KEYWORDS.any { rowMeta.contains(it) }
            val isShariah = rowMeta.contains("KMI30") ||
                rowMeta.contains("KMI-30") ||
                rowMeta.contains("SHARIAH") ||
                symbol in KMI30_FALLBACK_SYMBOLS

            parsed.add(
                DirectMarketWatchRow(
                    symbol = symbol,
                    companyName = companyName,
                    sector = sector,
                    listedIn = listedIn,
                    ldcp = ldcp,
                    openPrice = openP,
                    highPrice = highP,
                    lowPrice = lowP,
                    currentPrice = currentP,
                    changePkr = changePkr,
                    changePct = changePct,
                    volume = volume,
                    isShariah = isShariah,
                    isDefaulter = isDefaulter,
                ),
            )
        }
        return parsed
    }

    fun scoreAndRankRows(
        rows: List<DirectMarketWatchRow>,
        shariahOnly: Boolean,
        limit: Int = 3,
        nowMillis: Long = System.currentTimeMillis(),
    ): RecommendationsResponseDto {
        val marketStatus = PsxMarketHours.currentStatus(nowMillis)

        val eligible = rows.filter { row ->
            !row.isDefaulter &&
                row.currentPrice >= MIN_PRICE_PKR &&
                row.volume >= MIN_VOLUME &&
                (!shariahOnly || row.isShariah) &&
                !isNearUpperLock(row.currentPrice, row.ldcp)
        }

        val sortedVolumes = eligible.map { it.volume }.sorted()
        val medianVolume = if (sortedVolumes.isNotEmpty()) {
            sortedVolumes[sortedVolumes.size / 2].toDouble().coerceAtLeast(1.0)
        } else {
            MIN_VOLUME.toDouble()
        }
        val maxVolume = sortedVolumes.lastOrNull()?.toDouble()?.coerceAtLeast(1.0) ?: 1.0

        val candidates = eligible.map { row ->
            evaluateRow(
                row = row,
                medianVolume = medianVolume,
                maxVolume = maxVolume,
                timeFraction = marketStatus.timeFraction,
            )
        }.sortedWith(
            compareByDescending<StockRecommendationDto> { it.score.totalScore }
                .thenByDescending { it.volume },
        )

        val ranked = candidates.take(limit).mapIndexed { idx, rec ->
            rec.copy(rank = idx + 1)
        }

        return RecommendationsResponseDto(
            generatedAtPkt = marketStatus.currentPktTime,
            shariahOnly = shariahOnly,
            limit = limit,
            totalScreened = rows.size,
            totalEligible = eligible.size,
            marketStatus = marketStatus,
            recommendations = ranked,
        )
    }

    private fun evaluateRow(
        row: DirectMarketWatchRow,
        medianVolume: Double,
        maxVolume: Double,
        timeFraction: Double,
    ): StockRecommendationDto {
        val ldcp = if (row.ldcp > 0.0) row.ldcp else row.currentPrice
        val high = max(row.highPrice, row.currentPrice)
        val low = if (row.lowPrice > 0.0) min(row.lowPrice, row.currentPrice) else row.currentPrice
        val current = row.currentPrice
        val vwapProxy = round2((high + low + current) / 3.0)
        val intradaySpan = max(high - low, current * 0.012)

        // PSX circuit breakers: +/- 7.5% or PKR 1.00
        val (lowerLock, upperLock) = computeCircuitBreakers(ldcp)

        // Trade plan clamped strictly to circuit bounds
        val rawEntry = if (current > vwapProxy * 1.01) {
            round2((current + vwapProxy) / 2.0)
        } else {
            round2(current)
        }
        val rawSl = round2(min(low - 0.15 * intradaySpan, rawEntry - 0.90 * intradaySpan))
        val rawTp1 = round2(rawEntry + 1.60 * intradaySpan)
        val rawTp2 = round2(rawEntry + 2.75 * intradaySpan)

        fun clamp(v: Double): Double = round2(min(upperLock, max(lowerLock, v)))

        val entry = clamp(rawEntry)
        var sl = clamp(rawSl)
        var tp1 = clamp(rawTp1)
        var tp2 = clamp(rawTp2)
        val clamped = (entry != rawEntry) || (sl != rawSl) || (tp1 != rawTp1) || (tp2 != rawTp2)

        if (sl >= entry) sl = clamp(entry - max(0.25, round2(0.5 * intradaySpan)))
        if (tp1 <= entry) tp1 = upperLock
        if (tp2 < tp1) tp2 = upperLock

        val risk = max(entry - sl, 0.01)
        val reward = max(tp1 - entry, 0.0)
        val rrRatio = round2(reward / risk)

        // 1. Intraday Range Recovery (30%) -> 0..30
        val rangePos = ((current - low) / max(high - low, 0.01)).coerceIn(0.0, 1.0)
        // Reward constructive bounce off intraday low (sweet spot 35% - 82% of day's range)
        val recoveryScore = when {
            rangePos in 0.35..0.82 -> 25.0 + 5.0 * (1.0 - abs(rangePos - 0.60) / 0.25).coerceIn(0.0, 1.0)
            rangePos > 0.82 -> 21.0
            else -> 10.0 + (rangePos / 0.35) * 14.0
        }.coerceIn(0.0, 30.0)

        // 2. Volume Rank & VWAP Proxy (30%) -> 0..30
        val logVolNorm = (ln(row.volume.toDouble()) / ln(maxVolume.coerceAtLeast(MIN_VOLUME + 1.0)))
            .coerceIn(0.0, 1.0)
        val volRankPts = 8.0 + (logVolNorm * 10.0) // up to 18 pts
        val vwapDiffPct = ((current - vwapProxy) / max(vwapProxy, 0.01)) * 100.0
        val vwapPts = when {
            vwapDiffPct in -0.4..2.5 -> 12.0
            vwapDiffPct in -1.5..-0.4 -> 8.0
            vwapDiffPct > 2.5 -> 6.0
            else -> 3.0
        }
        val volVwapScore = (volRankPts + vwapPts).coerceIn(0.0, 30.0)

        // 3. LDCP vs Current Momentum (25%) -> 0..25
        val pct = row.changePct
        val momentumScore = when {
            pct in 0.25..4.5 -> 20.0 + 5.0 * (1.0 - abs(pct - 2.0) / 2.5).coerceIn(0.0, 1.0)
            pct in -1.5..0.25 -> 16.0
            pct > 4.5 -> 13.0
            else -> max(4.0, 12.0 + pct * 1.5)
        }.coerceIn(0.0, 25.0)

        // 4. Risk / Reward (15%) -> 0..15
        val rrScore = when {
            rrRatio >= 2.5 -> 15.0
            rrRatio >= 2.0 -> 13.0
            rrRatio >= 1.5 -> 10.5
            rrRatio >= 1.1 -> 7.0
            else -> max(1.0, rrRatio * 5.0)
        }.coerceIn(0.0, 15.0)

        val totalScore = round2(min(100.0, recoveryScore + volVwapScore + momentumScore + rrScore))

        val rvolProxy = round2(row.volume.toDouble() / max(medianVolume * timeFraction, 1.0))
        val pivot = round2((high + low + ldcp) / 3.0)
        val r1 = round2((2.0 * pivot) - low)
        val s1 = round2((2.0 * pivot) - high)
        val r2 = round2(pivot + (high - low))
        val s2 = round2(pivot - (high - low))

        // Intraday oscillator proxies when historical bars aren't loaded on-device
        val rsiProxy = round2((35.0 + rangePos * 30.0 + (pct.coerceIn(-5.0, 5.0) * 1.5)).coerceIn(20.0, 80.0))
        val stochProxy = round2((rangePos * 100.0).coerceIn(5.0, 95.0))

        val signals = buildList {
            add("Direct PSX Intraday")
            if (rangePos >= 0.45) add("Intraday rebound (${(rangePos * 100).toInt()}% of range)")
            if (current >= vwapProxy * 0.996) add("Above VWAP proxy (PKR $vwapProxy)")
            if (rvolProxy >= 1.3) add("Active liquidity (${rvolProxy}x median)")
            if (rrRatio >= 1.6) add("Favorable R:R ($rrRatio:1)")
        }

        return StockRecommendationDto(
            rank = 0,
            symbol = row.symbol,
            companyName = row.companyName,
            sector = row.sector,
            isShariah = row.isShariah,
            currentPrice = round2(current),
            ldcp = round2(ldcp),
            openPrice = round2(row.openPrice),
            highPrice = round2(high),
            lowPrice = round2(low),
            changePkr = round2(row.changePkr),
            changePct = round2(row.changePct),
            volume = row.volume,
            week52Low = round2(low),
            week52High = round2(high),
            week52PositionPct = round2(rangePos * 100.0),
            score = ScoreBreakdownDto(
                totalScore = totalScore,
                week52LowProximityScore = round2(recoveryScore),
                volumeVwapScore = round2(volVwapScore),
                oscillatorsScore = round2(momentumScore),
                riskRewardScore = round2(rrScore),
            ),
            tradePlan = TradePlanDto(
                entry = entry,
                stopLoss = sl,
                takeProfit1 = tp1,
                takeProfit2 = tp2,
                riskRewardRatio = rrRatio,
                upperLock = upperLock,
                lowerLock = lowerLock,
                clampedToCircuit = clamped,
            ),
            indicators = IndicatorSnapshotDto(
                rsi14 = rsiProxy,
                stochK = stochProxy,
                stochD = round2((stochProxy * 0.92).coerceIn(5.0, 95.0)),
                macd = round2(current - ldcp),
                macdSignal = round2((current - row.openPrice) * 0.7),
                macdHist = round2((current - vwapProxy) * 0.5),
                vwap = vwapProxy,
                rvol = rvolProxy,
                obv = row.volume.toDouble() * (if (pct >= 0) 1.0 else -1.0),
                obvSlopePct = round2(pct),
                cmf20 = round2(((current - low) - (high - current)) / max(high - low, 0.01)),
                ema9 = round2((current + vwapProxy) / 2.0),
                ema21 = vwapProxy,
                ema50 = round2(ldcp),
                bbUpper = round2(vwapProxy + intradaySpan),
                bbMiddle = vwapProxy,
                bbLower = round2(max(0.01, vwapProxy - intradaySpan)),
                bbPercentB = round2(rangePos),
                atr14 = round2(intradaySpan),
                adx14 = round2((18.0 + abs(pct) * 2.5).coerceIn(12.0, 45.0)),
                plusDi = if (pct >= 0) 26.0 else 16.0,
                minusDi = if (pct < 0) 26.0 else 16.0,
                pivot = pivot,
                r1 = r1,
                r2 = r2,
                s1 = s1,
                s2 = s2,
            ),
            signals = signals,
        )
    }

    fun computeCircuitBreakers(ldcp: Double): Pair<Double, Double> {
        val base = max(ldcp, 0.01)
        val band = max(round2(base * 0.075), 1.00)
        val upperLock = round2(base + band)
        val lowerLock = round2(max(0.01, base - band))
        return lowerLock to upperLock
    }

    fun isNearUpperLock(currentPrice: Double, ldcp: Double): Boolean {
        if (ldcp <= 0.0) return false
        val (_, upperLock) = computeCircuitBreakers(ldcp)
        return currentPrice >= (upperLock * UPPER_LOCK_SKIP_RATIO)
    }

    private fun parseDouble(raw: String): Double? {
        val cleaned = raw.trim()
            .replace(",", "")
            .replace("%", "")
            .replace("PKR", "", ignoreCase = true)
            .trim()
        if (cleaned.isEmpty() || cleaned == "-" || cleaned == "--" || cleaned.equals("N/A", true)) {
            return null
        }
        return cleaned.toDoubleOrNull()
            ?: Regex("-?\\d+(?:\\.\\d+)?").find(cleaned)?.value?.toDoubleOrNull()
    }

    private fun parseLong(raw: String): Long {
        return parseDouble(raw)?.let { round(it).toLong() } ?: 0L
    }

    private fun round2(value: Double): Double = round(value * 100.0) / 100.0
}
