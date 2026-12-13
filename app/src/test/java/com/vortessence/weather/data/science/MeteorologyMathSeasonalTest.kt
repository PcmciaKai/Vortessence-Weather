package com.vortessence.weather.data.science

import com.vortessence.weather.data.science.MeteorologyMath.SeasonalEventType
import com.vortessence.weather.ui.weather.components.TimeFormatHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale
import kotlin.math.abs

class MeteorologyMathSeasonalTest {

    private data class ExpectedSeasonalInstant(
        val year: Int,
        val type: SeasonalEventType,
        val epochSec: Long,
    )

    private fun utcEpoch(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        ZonedDateTime.of(year, month, day, hour, minute, 0, 0, ZoneId.of("UTC")).toEpochSecond()

    @Test
    fun seasonalEventEpochSecMatchesUsnoTimestampsWithinTwoMinutes() {
        // Authoritative USNO / NASA UTC instants for 2024–2028
        val expected = listOf(
            ExpectedSeasonalInstant(2024, SeasonalEventType.MARCH_EQUINOX, utcEpoch(2024, 3, 20, 3, 6)),
            ExpectedSeasonalInstant(2024, SeasonalEventType.JUNE_SOLSTICE, utcEpoch(2024, 6, 20, 20, 51)),
            ExpectedSeasonalInstant(2024, SeasonalEventType.SEPTEMBER_EQUINOX, utcEpoch(2024, 9, 22, 12, 44)),
            ExpectedSeasonalInstant(2024, SeasonalEventType.DECEMBER_SOLSTICE, utcEpoch(2024, 12, 21, 9, 20)),

            ExpectedSeasonalInstant(2025, SeasonalEventType.MARCH_EQUINOX, utcEpoch(2025, 3, 20, 9, 1)),
            ExpectedSeasonalInstant(2025, SeasonalEventType.JUNE_SOLSTICE, utcEpoch(2025, 6, 21, 2, 42)),
            ExpectedSeasonalInstant(2025, SeasonalEventType.SEPTEMBER_EQUINOX, utcEpoch(2025, 9, 22, 18, 19)),
            ExpectedSeasonalInstant(2025, SeasonalEventType.DECEMBER_SOLSTICE, utcEpoch(2025, 12, 21, 15, 3)),

            ExpectedSeasonalInstant(2026, SeasonalEventType.MARCH_EQUINOX, utcEpoch(2026, 3, 20, 14, 46)),
            ExpectedSeasonalInstant(2026, SeasonalEventType.JUNE_SOLSTICE, utcEpoch(2026, 6, 21, 8, 24)),
            ExpectedSeasonalInstant(2026, SeasonalEventType.SEPTEMBER_EQUINOX, utcEpoch(2026, 9, 23, 0, 5)),
            ExpectedSeasonalInstant(2026, SeasonalEventType.DECEMBER_SOLSTICE, utcEpoch(2026, 12, 21, 20, 50)),

            ExpectedSeasonalInstant(2027, SeasonalEventType.MARCH_EQUINOX, utcEpoch(2027, 3, 20, 20, 24)),
            ExpectedSeasonalInstant(2027, SeasonalEventType.JUNE_SOLSTICE, utcEpoch(2027, 6, 21, 14, 10)),
            ExpectedSeasonalInstant(2027, SeasonalEventType.SEPTEMBER_EQUINOX, utcEpoch(2027, 9, 23, 6, 1)),
            ExpectedSeasonalInstant(2027, SeasonalEventType.DECEMBER_SOLSTICE, utcEpoch(2027, 12, 22, 2, 42)),

            ExpectedSeasonalInstant(2028, SeasonalEventType.MARCH_EQUINOX, utcEpoch(2028, 3, 20, 2, 17)),
            ExpectedSeasonalInstant(2028, SeasonalEventType.JUNE_SOLSTICE, utcEpoch(2028, 6, 20, 20, 2)),
            ExpectedSeasonalInstant(2028, SeasonalEventType.SEPTEMBER_EQUINOX, utcEpoch(2028, 9, 22, 11, 45)),
            ExpectedSeasonalInstant(2028, SeasonalEventType.DECEMBER_SOLSTICE, utcEpoch(2028, 12, 21, 8, 19)),
        )

        for (case in expected) {
            val actual = MeteorologyMath.seasonalEventEpochSec(case.year, case.type)
            val diffSec = abs(actual - case.epochSec)
            assertTrue(
                "Expected ${case.year} ${case.type} within 120s of ${Instant.ofEpochSecond(case.epochSec)}, " +
                    "got ${Instant.ofEpochSecond(actual)} (diff=${diffSec}s)",
                diffSec <= 120L,
            )
        }
    }

    @Test
    fun upcomingSeasonalEventsRespectsLocalTimezoneCalendarDateAndDstOffset() {
        // 2026 September equinox occurs at 2026-09-23 00:05 UTC:
        // - In Europe/Berlin (UTC+2 CEST): 2026-09-23 02:05 (Sep 23)
        // - In America/New_York (UTC-4 EDT): 2026-09-22 20:05 (Sep 22)
        // - In Pacific/Kiritimati (UTC+14): 2026-09-23 14:05 (Sep 23)
        val sepEquinox2026 = MeteorologyMath.seasonalEventEpochSec(2026, SeasonalEventType.SEPTEMBER_EQUINOX)
        assertEquals(LocalDate.of(2026, 9, 23), Instant.ofEpochSecond(sepEquinox2026).atZone(ZoneId.of("Europe/Berlin")).toLocalDate())
        assertEquals(LocalDate.of(2026, 9, 22), Instant.ofEpochSecond(sepEquinox2026).atZone(ZoneId.of("America/New_York")).toLocalDate())
        assertEquals(LocalDate.of(2026, 9, 23), Instant.ofEpochSecond(sepEquinox2026).atZone(ZoneId.of("Pacific/Kiritimati")).toLocalDate())

        // 2026 June solstice (08:24 UTC) in Europe/Berlin is CEST (UTC+2 -> 10:2x),
        // while 2026 Dec solstice (20:50 UTC) in Europe/Berlin is CET (UTC+1 -> 21:5x).
        val junSolstice2026 = MeteorologyMath.seasonalEventEpochSec(2026, SeasonalEventType.JUNE_SOLSTICE)
        val decSolstice2026 = MeteorologyMath.seasonalEventEpochSec(2026, SeasonalEventType.DECEMBER_SOLSTICE)
        assertEquals(10, Instant.ofEpochSecond(junSolstice2026).atZone(ZoneId.of("Europe/Berlin")).hour)
        assertEquals(21, Instant.ofEpochSecond(decSolstice2026).atZone(ZoneId.of("Europe/Berlin")).hour)

        // 2026 Dec solstice (20:50 UTC on Dec 21) shifts to Dec 22 in Pacific/Kiritimati (UTC+14)
        // and stays Dec 21 in Pacific/Pago_Pago (UTC-11).
        assertEquals(LocalDate.of(2026, 12, 22), Instant.ofEpochSecond(decSolstice2026).atZone(ZoneId.of("Pacific/Kiritimati")).toLocalDate())
        assertEquals(LocalDate.of(2026, 12, 21), Instant.ofEpochSecond(decSolstice2026).atZone(ZoneId.of("Pacific/Pago_Pago")).toLocalDate())

        // On Sep 23 in New York, the Sep 22 equinox has already passed -> next is Dec solstice 2026
        val nyEvents = MeteorologyMath.upcomingSeasonalEvents(LocalDate.of(2026, 9, 23), "America/New_York")
        assertEquals(4, nyEvents.size)
        assertEquals(SeasonalEventType.DECEMBER_SOLSTICE, nyEvents[0].type)
        assertEquals(SeasonalEventType.SEPTEMBER_EQUINOX, nyEvents[3].type)

        // On Sep 23 in Berlin, it's STILL equinox day -> Sep equinox 2026 stays first ("Today")
        val berlinEvents = MeteorologyMath.upcomingSeasonalEvents(LocalDate.of(2026, 9, 23), "Europe/Berlin")
        assertEquals(4, berlinEvents.size)
        assertEquals(SeasonalEventType.SEPTEMBER_EQUINOX, berlinEvents[0].type)
        assertEquals("Today", TimeFormatHelper.formatDaysUntilRelative(berlinEvents[0].epochSec, LocalDate.of(2026, 9, 23), "Europe/Berlin"))
    }

    @Test
    fun upcomingSeasonalEventsRollsAcrossYearBoundaryAndKeepsAllFourUniqueTypes() {
        // Dec 13, 2026 -> Dec 2026, Mar 2027, Jun 2027, Sep 2027
        val dec13 = MeteorologyMath.upcomingSeasonalEvents(LocalDate.of(2026, 12, 13), "Europe/Berlin")
        assertEquals(
            listOf(
                SeasonalEventType.DECEMBER_SOLSTICE,
                SeasonalEventType.MARCH_EQUINOX,
                SeasonalEventType.JUNE_SOLSTICE,
                SeasonalEventType.SEPTEMBER_EQUINOX,
            ),
            dec13.map(MeteorologyMath.SeasonalEvent::type),
        )
        assertEquals("In 8 days", TimeFormatHelper.formatDaysUntilRelative(dec13[0].epochSec, LocalDate.of(2026, 12, 13), "Europe/Berlin"))
        assertEquals("21 Dec 2026", TimeFormatHelper.formatDateWithYearFromEpoch(dec13[0].epochSec, "Europe/Berlin", Locale.US))
        assertEquals("20 Mar 2027", TimeFormatHelper.formatDateWithYearFromEpoch(dec13[1].epochSec, "Europe/Berlin", Locale.US))

        // Dec 21, 2026 late evening (23:55 UTC, AFTER 20:50 UTC solstice instant) still shows Dec solstice as Today
        val lateSolsticeDay = MeteorologyMath.upcomingSeasonalEvents(
            referenceEpochSec = utcEpoch(2026, 12, 21, 23, 55),
            timezoneId = "UTC",
        )
        assertEquals(SeasonalEventType.DECEMBER_SOLSTICE, lateSolsticeDay[0].type)
        assertEquals(LocalDate.of(2026, 12, 21), Instant.ofEpochSecond(lateSolsticeDay[0].epochSec).atZone(ZoneId.of("UTC")).toLocalDate())

        // Dec 22, 2026 -> advances cleanly to all 4 events of 2027
        val dec22 = MeteorologyMath.upcomingSeasonalEvents(LocalDate.of(2026, 12, 22), "Europe/Berlin")
        assertEquals(
            listOf(
                SeasonalEventType.MARCH_EQUINOX,
                SeasonalEventType.JUNE_SOLSTICE,
                SeasonalEventType.SEPTEMBER_EQUINOX,
                SeasonalEventType.DECEMBER_SOLSTICE,
            ),
            dec22.map(MeteorologyMath.SeasonalEvent::type),
        )
        assertEquals("22 Dec 2027", TimeFormatHelper.formatDateWithYearFromEpoch(dec22[3].epochSec, "Europe/Berlin", Locale.US))
        // Strictly chronological
        for (i in 0 until dec22.lastIndex) {
            assertTrue(dec22[i].epochSec < dec22[i + 1].epochSec)
        }
    }

    @Test
    fun upcomingSeasonalEventsHandlesInvalidTimezoneAndExtremeYearsGracefully() {
        val fallback = MeteorologyMath.upcomingSeasonalEvents(LocalDate.of(2026, 6, 1), "Not/A_Zone")
        assertEquals(4, fallback.size)
        assertEquals(SeasonalEventType.JUNE_SOLSTICE, fallback[0].type)
        assertEquals(4, fallback.map(MeteorologyMath.SeasonalEvent::type).toSet().size)

        val year3000 = MeteorologyMath.upcomingSeasonalEvents(LocalDate.of(3000, 12, 31), "UTC")
        assertEquals(4, year3000.size)
        assertEquals(4, year3000.map(MeteorologyMath.SeasonalEvent::type).toSet().size)

        val year9999 = MeteorologyMath.upcomingSeasonalEvents(LocalDate.of(9999, 12, 25), "UTC")
        assertEquals(4, year9999.size)
        assertEquals(4, year9999.map(MeteorologyMath.SeasonalEvent::type).toSet().size)
    }

    @Test
    fun seasonalEventDisplayNameFlipsForSouthernHemisphere() {
        assertEquals("Spring equinox", MeteorologyMath.seasonalEventDisplayName(SeasonalEventType.MARCH_EQUINOX, southernHemisphere = false))
        assertEquals("Summer solstice", MeteorologyMath.seasonalEventDisplayName(SeasonalEventType.JUNE_SOLSTICE, southernHemisphere = false))
        assertEquals("Autumn equinox", MeteorologyMath.seasonalEventDisplayName(SeasonalEventType.SEPTEMBER_EQUINOX, southernHemisphere = false))
        assertEquals("Winter solstice", MeteorologyMath.seasonalEventDisplayName(SeasonalEventType.DECEMBER_SOLSTICE, southernHemisphere = false))

        assertEquals("Autumn equinox", MeteorologyMath.seasonalEventDisplayName(SeasonalEventType.MARCH_EQUINOX, southernHemisphere = true))
        assertEquals("Winter solstice", MeteorologyMath.seasonalEventDisplayName(SeasonalEventType.JUNE_SOLSTICE, southernHemisphere = true))
        assertEquals("Spring equinox", MeteorologyMath.seasonalEventDisplayName(SeasonalEventType.SEPTEMBER_EQUINOX, southernHemisphere = true))
        assertEquals("Summer solstice", MeteorologyMath.seasonalEventDisplayName(SeasonalEventType.DECEMBER_SOLSTICE, southernHemisphere = true))
    }

    @Test
    fun formatDaysUntilRelativeHandlesTodayTomorrowAndDstTransitions() {
        // Europe/Berlin springs forward on last Sunday of March (2026-03-29).
        // Between 2026-03-20 and 2026-06-21 is 93 calendar days regardless of DST 23h day.
        val junSolstice2026 = MeteorologyMath.seasonalEventEpochSec(2026, SeasonalEventType.JUNE_SOLSTICE)
        assertEquals(
            "In 93 days",
            TimeFormatHelper.formatDaysUntilRelative(junSolstice2026, LocalDate.of(2026, 3, 20), "Europe/Berlin"),
        )
        assertEquals(
            "Tomorrow",
            TimeFormatHelper.formatDaysUntilRelative(junSolstice2026, LocalDate.of(2026, 6, 20), "Europe/Berlin"),
        )
        assertEquals(
            "Today",
            TimeFormatHelper.formatDaysUntilRelative(junSolstice2026, LocalDate.of(2026, 6, 21), "Europe/Berlin"),
        )
        // Past event clamps to Today (0 days), never negative
        assertEquals(
            "Today",
            TimeFormatHelper.formatDaysUntilRelative(junSolstice2026, LocalDate.of(2026, 6, 25), "Europe/Berlin"),
        )
    }
}
