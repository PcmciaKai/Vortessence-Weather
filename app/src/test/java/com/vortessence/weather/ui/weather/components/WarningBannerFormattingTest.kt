package com.vortessence.weather.ui.weather.components

import com.vortessence.weather.core.model.WarningSeverity
import com.vortessence.weather.core.model.WeatherWarning
import com.vortessence.weather.data.warnings.WarningService
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class WarningBannerFormattingTest {

    private fun warning(id: String, title: String): WeatherWarning = WeatherWarning(
        id = id,
        title = title,
        headline = title,
        description = "",
        severity = WarningSeverity.MINOR,
        eventType = title,
        issuer = "DWD",
    )

    @Test
    fun capitalizesLowercaseWarningTitles() {
        assertEquals("Frost", WarningService.capitalizeSentenceStart("frost", Locale.US))
        assertEquals("Slippery surfaces", formatWarningSentenceStart("  slippery surfaces ", Locale.US))
        assertEquals("Severe Thunderstorm", formatWarningSentenceStart("Severe Thunderstorm", Locale.US))
        assertEquals("", formatWarningSentenceStart("   ", Locale.US))
    }

    @Test
    fun adaptiveBannerShowsAllTitlesWhenSpaceAllows() {
        val warnings = listOf(
            warning("1", "frost"),
            warning("2", "fog"),
            warning("3", "black ice"),
        )
        // Mock width = 10px per char; "Frost • Fog • Black ice" = 23 chars = 230px
        val wide = formatAdaptiveWarningBannerTitle(
            warnings = warnings,
            availableWidthPx = 300f,
            locale = Locale.US,
            measureWidthPx = { it.length * 10f },
        )
        assertEquals("Frost • Fog • Black ice", wide)
    }

    @Test
    fun adaptiveBannerFitsTwoTitlesPlusMoreWhenMediumWidth() {
        val warnings = listOf(
            warning("1", "frost"),
            warning("2", "fog"),
            warning("3", "black ice"),
        )
        // "Frost • Fog (+1 more)" = 21 chars = 210px, while all 3 = 230px
        val medium = formatAdaptiveWarningBannerTitle(
            warnings = warnings,
            availableWidthPx = 220f,
            locale = Locale.US,
            measureWidthPx = { it.length * 10f },
        )
        assertEquals("Frost • Fog (+1 more)", medium)
    }

    @Test
    fun adaptiveBannerFallsBackToSingleTitleWhenNarrow() {
        val warnings = listOf(
            warning("1", "frost"),
            warning("2", "fog"),
            warning("3", "black ice"),
        )
        val narrow = formatAdaptiveWarningBannerTitle(
            warnings = warnings,
            availableWidthPx = 160f,
            locale = Locale.US,
            measureWidthPx = { it.length * 10f },
        )
        assertEquals("Frost (+2 more)", narrow)
    }

    @Test
    fun adaptiveBannerGroupsDuplicateEventTitlesCleanly() {
        val warnings = listOf(
            warning("1", "frost"),
            warning("2", "Frost"),
            warning("3", "slippery roads"),
        )
        val wide = formatAdaptiveWarningBannerTitle(
            warnings = warnings,
            availableWidthPx = 400f,
            locale = Locale.US,
            measureWidthPx = { it.length * 10f },
        )
        assertEquals("Frost (×2) • Slippery roads", wide)
    }
}
