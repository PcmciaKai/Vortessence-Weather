package com.vortessence.weather.ui.weather.components

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale

class TimeFormatHelperTest {

    @Test
    fun formatTime_respectsTimezoneAnd24hMode() {
        val epoch = ZonedDateTime.parse("2026-06-15T12:30:00Z").toEpochSecond()
        // Europe/Berlin in summer is UTC+2 -> 14:30
        assertEquals("14:30", TimeFormatHelper.formatTime(epoch, "Europe/Berlin", use24Hour = true, Locale.US))
        assertEquals("2:30 PM", TimeFormatHelper.formatTime(epoch, "Europe/Berlin", use24Hour = false, Locale.US))
    }

    @Test
    fun formatHourShort_fallsBackToUtcOnInvalidTimezone() {
        val epoch = ZonedDateTime.parse("2026-06-15T09:00:00Z").toEpochSecond()
        assertEquals("09:00", TimeFormatHelper.formatHourShort(epoch, "Invalid/Zone", use24Hour = true, Locale.US))
        assertEquals("9am", TimeFormatHelper.formatHourShort(epoch, "Invalid/Zone", use24Hour = false, Locale.US))
    }

    @Test
    fun formatDayLabel_handlesTodayTomorrowAndWeekday() {
        assertEquals("Today", TimeFormatHelper.formatDayLabel("2026-06-15", "2026-06-15", Locale.US))
        assertEquals("Tomorrow", TimeFormatHelper.formatDayLabel("2026-06-16", "2026-06-15", Locale.US))
        // 2026-06-17 is a Wednesday
        assertEquals("Wed", TimeFormatHelper.formatDayLabel("2026-06-17", "2026-06-15", Locale.US))
    }

    @Test
    fun formatDurationAndDelta_formatsHumanReadableStrings() {
        assertEquals("16h 25m", TimeFormatHelper.formatDurationHoursMinutes(16 * 3600L + 25 * 60L))
        assertEquals("0h 0m", TimeFormatHelper.formatDurationHoursMinutes(-50L))
        assertEquals("+2m", TimeFormatHelper.formatDeltaMinutes(135L))
        assertEquals("-45s", TimeFormatHelper.formatDeltaMinutes(-45L))
    }

    @Test
    fun formatLastUpdated_formatsJustNowMinutesSameDayAndPreviousDay() {
        val zone = ZoneId.of("Europe/Berlin")
        val fetched = ZonedDateTime.parse("2026-06-15T12:30:00Z").toEpochSecond() // 14:30 Berlin

        assertEquals(
            "Updated just now • 14:30",
            TimeFormatHelper.formatLastUpdated(fetched, fetched + 25L, use24Hour = true, zoneId = zone, locale = Locale.US),
        )
        assertEquals(
            "Updated 12m ago • 14:30",
            TimeFormatHelper.formatLastUpdated(fetched, fetched + 12 * 60L, use24Hour = true, zoneId = zone, locale = Locale.US),
        )
        assertEquals(
            "Updated 2:30 PM",
            TimeFormatHelper.formatLastUpdated(fetched, fetched + 2 * 3600L, use24Hour = false, zoneId = zone, locale = Locale.US),
        )
        assertEquals(
            "Updated 15 Jun, 14:30",
            TimeFormatHelper.formatLastUpdated(fetched, fetched + 24 * 3600L, use24Hour = true, zoneId = zone, locale = Locale.US),
        )
    }
}
