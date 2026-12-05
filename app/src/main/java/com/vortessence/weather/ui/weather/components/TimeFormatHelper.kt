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

object TimeFormatHelper {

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
        val zone = runCatching { ZoneId.of(timezoneId) }.getOrDefault(ZoneId.of("UTC"))
        val zdt = Instant.ofEpochSecond(epochSec).atZone(zone)
        val pattern = if (use24Hour) "HH:mm" else "ha"
        return zdt.format(DateTimeFormatter.ofPattern(pattern, locale)).lowercase(locale)
    }

    fun formatTime(
        epochSec: Long,
        timezoneId: String,
        use24Hour: Boolean,
        locale: Locale = Locale.getDefault(),
    ): String {
        val zone = runCatching { ZoneId.of(timezoneId) }.getOrDefault(ZoneId.of("UTC"))
        val zdt = Instant.ofEpochSecond(epochSec).atZone(zone)
        val pattern = if (use24Hour) "HH:mm" else "h:mm a"
        return zdt.format(DateTimeFormatter.ofPattern(pattern, locale))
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
        return parsed.format(DateTimeFormatter.ofPattern("d MMM", locale))
    }

    fun formatDateShortFromEpoch(
        epochSec: Long,
        timezoneId: String,
        locale: Locale = Locale.getDefault(),
    ): String {
        val zone = runCatching { ZoneId.of(timezoneId) }.getOrDefault(ZoneId.of("UTC"))
        val zdt = Instant.ofEpochSecond(epochSec).atZone(zone)
        return zdt.format(DateTimeFormatter.ofPattern("d MMM", locale))
    }

    fun formatDurationHoursMinutes(durationSec: Long): String {
        val totalMinutes = (durationSec / 60L).coerceAtLeast(0L)
        val hours = totalMinutes / 60L
        val minutes = totalMinutes % 60L
        return "${hours}h ${minutes}m"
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
}
