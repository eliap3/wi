package com.wifilogger.app.util

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Formattazione di date, coordinate e testi ricorrenti. Formatter riutilizzati (thread-safe). */
object Formatters {

    private val dateTime = DateTimeFormatter.ofPattern("dd/MM/yy HH:mm", Locale.ITALY)
    private val fullDateTime = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss", Locale.ITALY)
    private val shortDateTime = DateTimeFormatter.ofPattern("dd/MM HH:mm", Locale.ITALY)
    private val time = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ITALY)
    private val dayMonth = DateTimeFormatter.ofPattern("dd/MM", Locale.ITALY)
    private val fileStamp = DateTimeFormatter.ofPattern("yyyyMMdd_HHmm", Locale.ROOT)

    private fun zoned(ms: Long): ZonedDateTime = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())

    fun dateTime(ms: Long): String = dateTime.format(zoned(ms))
    fun fullDateTime(ms: Long): String = fullDateTime.format(zoned(ms))
    fun shortDateTime(ms: Long): String = shortDateTime.format(zoned(ms))
    fun time(ms: Long): String = time.format(zoned(ms))
    fun iso(ms: Long): String = DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(zoned(ms))
    fun fileStamp(ms: Long): String = fileStamp.format(zoned(ms))

    /** Converte "yyyy-MM-dd" (output di SQLite) in "dd/MM". */
    fun dayLabel(isoDay: String): String =
        runCatching { dayMonth.format(LocalDate.parse(isoDay)) }.getOrDefault(isoDay)

    fun coordinates(lat: Double?, lon: Double?): String =
        if (lat == null || lon == null) "—" else String.format(Locale.US, "%.5f, %.5f", lat, lon)

    fun ssid(ssid: String): String = ssid.ifEmpty { HIDDEN_SSID }

    fun relative(ms: Long, now: Long = System.currentTimeMillis()): String {
        val diffSec = ((now - ms) / 1000).coerceAtLeast(0)
        return when {
            diffSec < 10 -> "adesso"
            diffSec < 60 -> "$diffSec s fa"
            diffSec < 3600 -> "${diffSec / 60} min fa"
            diffSec < 86_400 -> "${diffSec / 3600} h fa"
            else -> dateTime(ms)
        }
    }

    const val HIDDEN_SSID = "<rete nascosta>"
}

object TimeUtils {
    fun startOfToday(): Long = startOfDayDaysAgo(0)

    fun startOfDayDaysAgo(days: Long): Long =
        LocalDate.now().minusDays(days).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
}
