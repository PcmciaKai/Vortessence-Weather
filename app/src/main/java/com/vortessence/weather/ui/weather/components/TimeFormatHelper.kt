package com.vortessence.weather.ui.weather.components

import android.content.Context
import android.text.format.DateFormat
import com.vortessence.weather.core.model.TimeFormatPreference
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

object TimeFormatHelper {

    private val utcZone: ZoneId = ZoneId.of("UTC")
    private val zoneCache = ConcurrentHashMap<String, ZoneId>()
    private val formatterCache = ConcurrentHashMap<String, DateTimeFormatter>()

    private fun resolveZone(timezoneId: String): ZoneId =
        zoneCache.computeIfAbsent(timezoneId) { key ->
            runCatching { ZoneId.of(key) }.getOrDefault(utcZone)
        }

    private fun cachedFormatter(pattern: String, locale: Locale): DateTimeFormatter {
        val key = "$pattern|${locale.toLanguageTag()}"
        return formatterCache.computeIfAbsent(key) {
            DateTimeFormatter.ofPattern(pattern, locale)
        }
    }

    fun is24Hour(context: Context, preference: TimeFormatPreference): Boolean = when (preference) {
        TimeFormatPreference.HOUR_24 -> true
        TimeFormatPreference.HOUR_12 -> false
        TimeFormatPreference.SYSTEM -> DateFormat.is24HourFormat(context)
    }

    fun formatHourShort(
        epochSec: Long,
        timezoneId: String,
        use24Hour: Boolean,
        locale: Locale = Locale.getDefault(),
    ): String {
        val zone = resolveZone(timezoneId)
        val zdt = Instant.ofEpochSecond(epochSec).atZone(zone)
        val pattern = if (use24Hour) "HH:mm" else "ha"
        return zdt.format(cachedFormatter(pattern, locale)).lowercase(locale)
    }

    fun formatTime(
        epochSec: Long,
        timezoneId: String,
        use24Hour: Boolean,
        locale: Locale = Locale.getDefault(),
    ): String {
        val zone = resolveZone(timezoneId)
        val zdt = Instant.ofEpochSecond(epochSec).atZone(zone)
        val pattern = if (use24Hour) "HH:mm" else "h:mm a"
        return zdt.format(cachedFormatter(pattern, locale))
    }

    fun formatDayLabel(
        localDateIso: String,
        todayDateIso: String,
        locale: Locale = Locale.getDefault(),
    ): String {
        if (localDateIso == todayDateIso) return "Today"
        val parsed = runCatching { LocalDate.parse(localDateIso) }.getOrNull() ?: return localDateIso
        val today = runCatching { LocalDate.parse(todayDateIso) }.getOrNull()
        if ((today != null) && (parsed == today.plusDays(1))) return "Tomorrow"
        return parsed.dayOfWeek.getDisplayName(TextStyle.SHORT, locale)
    }

    fun formatDayShortDate(
        localDateIso: String,
        locale: Locale = Locale.getDefault(),
    ): String {
        val parsed = runCatching { LocalDate.parse(localDateIso) }.getOrNull() ?: return localDateIso
        return parsed.format(cachedFormatter("d MMM", locale))
    }

    fun formatDateShortFromEpoch(
        epochSec: Long,
        timezoneId: String,
        locale: Locale = Locale.getDefault(),
    ): String {
        val zone = resolveZone(timezoneId)
        val zdt = Instant.ofEpochSecond(epochSec).atZone(zone)
        return zdt.format(cachedFormatter("d MMM", locale))
    }

    fun formatDateWithYearFromEpoch(
        epochSec: Long,
        timezoneId: String,
        locale: Locale = Locale.getDefault(),
    ): String {
        val zone = resolveZone(timezoneId)
        val zdt = Instant.ofEpochSecond(epochSec).atZone(zone)
        return zdt.format(cachedFormatter("d MMM yyyy", locale))
    }

    /**
     * Formats calendar days remaining until a future event relative to [referenceDate]
     * (`"Today"`, `"Tomorrow"`, `"In 8 days"`).
     */
    fun formatDaysUntilRelative(
        targetEpochSec: Long,
        referenceDate: LocalDate,
        timezoneId: String,
    ): String {
        val zone = resolveZone(timezoneId)
        val targetDate = Instant.ofEpochSecond(targetEpochSec).atZone(zone).toLocalDate()
        return when (val days = java.time.temporal.ChronoUnit.DAYS.between(referenceDate, targetDate).coerceAtLeast(0L)) {
            0L -> "Today"
            1L -> "Tomorrow"
            else -> "In $days days"
        }
    }

    fun formatDurationHoursMinutes(durationSec: Long): String {
        val totalMinutes = (durationSec / 60L).coerceAtLeast(0L)
        val hours = totalMinutes / 60L
        val minutes = totalMinutes % 60L
        return if (minutes < 10L) "${hours}h 0${minutes}m" else "${hours}h ${minutes}m"
    }

    /**
     * Formats an upcoming countdown duration concisely: `"52 min"` under 1 hour, `"1h 29m"` above.
     */
    fun formatCountdown(durationSec: Long): String {
        val totalMinutes = ((durationSec + 30L) / 60L).coerceAtLeast(1L)
        val hours = totalMinutes / 60L
        val minutes = totalMinutes % 60L
        return when {
            hours <= 0L -> "$minutes min"
            minutes == 0L -> "${hours}h"
            else -> "${hours}h ${minutes}m"
        }
    }

    /**
     * Formats a time interval cleanly for both 24-hour (`"07:21–08:45"`) and 12-hour
     * (`"7:21–8:45 AM"` when both share AM/PM, or `"11:45 AM–12:30 PM"` across noon) clocks.
     */
    fun formatTimeRange(
        startEpochSec: Long,
        endEpochSec: Long,
        timezoneId: String,
        use24Hour: Boolean,
        locale: Locale = Locale.getDefault(),
    ): String {
        val zone = resolveZone(timezoneId)
        val startZdt = Instant.ofEpochSecond(startEpochSec).atZone(zone)
        val endZdt = Instant.ofEpochSecond(endEpochSec).atZone(zone)
        if (use24Hour) {
            val fmt = cachedFormatter("HH:mm", locale)
            return "${startZdt.format(fmt)}–${endZdt.format(fmt)}"
        }
        val amPmFmt = cachedFormatter("a", locale)
        val startAmPm = startZdt.format(amPmFmt)
        val endAmPm = endZdt.format(amPmFmt)
        return if (startAmPm == endAmPm) {
            val shortFmt = cachedFormatter("h:mm", locale)
            "${startZdt.format(shortFmt)}–${endZdt.format(shortFmt)} $endAmPm"
        } else {
            val fullFmt = cachedFormatter("h:mm a", locale)
            "${startZdt.format(fullFmt)}–${endZdt.format(fullFmt)}"
        }
    }

    /**
     * Formats days remaining until a future astronomical event (`"Today"`, `"1 day"`, `"3 days"`).
     */
    fun formatDaysUntil(
        targetEpochSec: Long,
        referenceEpochSec: Long,
        timezoneId: String,
    ): String {
        val zone = resolveZone(timezoneId)
        val refDate = Instant.ofEpochSecond(referenceEpochSec).atZone(zone).toLocalDate()
        val targetDate = Instant.ofEpochSecond(targetEpochSec).atZone(zone).toLocalDate()
        val days = java.time.temporal.ChronoUnit.DAYS.between(refDate, targetDate).coerceAtLeast(0L)
        return when (days) {
            0L -> "Today"
            1L -> "1 day"
            else -> "$days days"
        }
    }

    fun formatDeltaMinutes(deltaSec: Long): String {
        val absMinutes = kotlin.math.abs(deltaSec) / 60L
        val absSeconds = kotlin.math.abs(deltaSec) % 60L
        val sign = if (deltaSec >= 0) "+" else "-"
        return when {
            absMinutes >= 1L -> "$sign${absMinutes}m"
            else -> "$sign${absSeconds}s"
        }
    }

    /**
     * Formats a concise human-readable "Updated …" string in the user's local device timezone.
     */
    fun formatLastUpdated(
        fetchedAtEpochSec: Long,
        nowEpochSec: Long,
        use24Hour: Boolean,
        zoneId: ZoneId = ZoneId.systemDefault(),
        locale: Locale = Locale.getDefault(),
    ): String {
        val fetchedZdt = Instant.ofEpochSecond(fetchedAtEpochSec).atZone(zoneId)
        val nowZdt = Instant.ofEpochSecond(nowEpochSec).atZone(zoneId)
        val timePattern = if (use24Hour) "HH:mm" else "h:mm a"
        val timeStr = fetchedZdt.format(cachedFormatter(timePattern, locale))
        val ageSec = (nowEpochSec - fetchedAtEpochSec).coerceAtLeast(0L)
        return when {
            ageSec < 60L -> "Updated just now • $timeStr"
            ageSec < 3600L -> "Updated ${ageSec / 60L}m ago • $timeStr"
            fetchedZdt.toLocalDate() == nowZdt.toLocalDate() -> "Updated $timeStr"
            else -> {
                val dateStr = fetchedZdt.format(cachedFormatter("d MMM", locale))
                "Updated $dateStr, $timeStr"
            }
        }
    }
}
