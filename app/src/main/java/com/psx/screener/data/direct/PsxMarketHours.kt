package com.psx.screener.data.direct

import com.psx.screener.data.model.MarketStatusDto
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

object PsxMarketHours {

    private val pktTz: TimeZone = TimeZone.getTimeZone("Asia/Karachi")

    fun currentStatus(nowMillis: Long = System.currentTimeMillis()): MarketStatusDto {
        val cal = Calendar.getInstance(pktTz).apply { timeInMillis = nowMillis }
        val dayOfWeek = cal.get(Calendar.DAY_OF_WEEK)
        val minuteOfDay = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        val isoFormatter = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).apply {
            timeZone = pktTz
        }
        val nowIso = isoFormatter.format(cal.time)

        return when (dayOfWeek) {
            Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY, Calendar.THURSDAY -> {
                val openMin = 9 * 60 + 30
                val closeMin = 15 * 60 + 30
                val totalMin = 360
                if (minuteOfDay in openMin until closeMin) {
                    val elapsed = minuteOfDay - openMin
                    val frac = (elapsed.toDouble() / totalMin).coerceIn(0.05, 1.0)
                    MarketStatusDto(
                        isOpen = true,
                        sessionName = "REGULAR",
                        timezone = "Asia/Karachi",
                        currentPktTime = nowIso,
                        elapsedMinutes = elapsed,
                        totalSessionMinutes = totalMin,
                        timeFraction = frac,
                        nextOpenPkt = nowIso,
                        note = "PSX Regular Session active (Mon–Thu 09:30–15:30 PKT).",
                    )
                } else {
                    MarketStatusDto(
                        isOpen = false,
                        sessionName = if (minuteOfDay < openMin) "PRE_OPEN" else "CLOSED",
                        timezone = "Asia/Karachi",
                        currentPktTime = nowIso,
                        elapsedMinutes = if (minuteOfDay >= closeMin) totalMin else 0,
                        totalSessionMinutes = totalMin,
                        timeFraction = 1.0,
                        nextOpenPkt = nowIso,
                        note = "PSX market is closed; showing latest on-device Market Watch snapshot.",
                    )
                }
            }

            Calendar.FRIDAY -> {
                val amOpen = 9 * 60 + 15
                val amClose = 12 * 60
                val pmOpen = 14 * 60 + 30
                val pmClose = 16 * 60 + 30
                val totalMin = 285
                when {
                    minuteOfDay in amOpen until amClose -> {
                        val elapsed = minuteOfDay - amOpen
                        MarketStatusDto(
                            isOpen = true,
                            sessionName = "FRIDAY_MORNING",
                            timezone = "Asia/Karachi",
                            currentPktTime = nowIso,
                            elapsedMinutes = elapsed,
                            totalSessionMinutes = totalMin,
                            timeFraction = (elapsed.toDouble() / totalMin).coerceIn(0.05, 1.0),
                            nextOpenPkt = nowIso,
                            note = "PSX Friday Morning Session active (09:15–12:00 PKT).",
                        )
                    }
                    minuteOfDay in amClose until pmOpen -> {
                        MarketStatusDto(
                            isOpen = false,
                            sessionName = "FRIDAY_BREAK",
                            timezone = "Asia/Karachi",
                            currentPktTime = nowIso,
                            elapsedMinutes = 165,
                            totalSessionMinutes = totalMin,
                            timeFraction = (165.0 / totalMin).coerceIn(0.05, 1.0),
                            nextOpenPkt = nowIso,
                            note = "PSX Friday break (12:00–14:30 PKT).",
                        )
                    }
                    minuteOfDay in pmOpen until pmClose -> {
                        val elapsed = 165 + (minuteOfDay - pmOpen)
                        MarketStatusDto(
                            isOpen = true,
                            sessionName = "FRIDAY_AFTERNOON",
                            timezone = "Asia/Karachi",
                            currentPktTime = nowIso,
                            elapsedMinutes = elapsed,
                            totalSessionMinutes = totalMin,
                            timeFraction = (elapsed.toDouble() / totalMin).coerceIn(0.05, 1.0),
                            nextOpenPkt = nowIso,
                            note = "PSX Friday Afternoon Session active (14:30–16:30 PKT).",
                        )
                    }
                    else -> {
                        MarketStatusDto(
                            isOpen = false,
                            sessionName = if (minuteOfDay < amOpen) "PRE_OPEN" else "CLOSED",
                            timezone = "Asia/Karachi",
                            currentPktTime = nowIso,
                            elapsedMinutes = if (minuteOfDay >= pmClose) totalMin else 0,
                            totalSessionMinutes = totalMin,
                            timeFraction = 1.0,
                            nextOpenPkt = nowIso,
                            note = "PSX market is closed; showing latest on-device Market Watch snapshot.",
                        )
                    }
                }
            }

            else -> MarketStatusDto(
                isOpen = false,
                sessionName = "WEEKEND_CLOSED",
                timezone = "Asia/Karachi",
                currentPktTime = nowIso,
                elapsedMinutes = 0,
                totalSessionMinutes = 360,
                timeFraction = 1.0,
                nextOpenPkt = nowIso,
                note = "PSX is closed for the weekend; showing latest on-device Market Watch snapshot.",
            )
        }
    }
}
