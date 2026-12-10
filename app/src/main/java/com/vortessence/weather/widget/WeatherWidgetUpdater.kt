package com.vortessence.weather.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import com.vortessence.weather.WeatherApplication
import com.vortessence.weather.core.model.DailyPoint
import com.vortessence.weather.core.model.HourlyPoint
import com.vortessence.weather.core.model.LocationMode
import com.vortessence.weather.core.model.UnitFormatter
import com.vortessence.weather.core.model.WeatherPlace
import com.vortessence.weather.core.model.WeatherSnapshot
import com.vortessence.weather.data.ensemble.WeightedEnsembleCombiner
import com.vortessence.weather.ui.weather.components.TimeFormatHelper
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Pushes updated weather snapshots from SQLite/repository into active [WeatherGlanceWidget]
 * and [WeatherPillGlanceWidget] DataStore preferences and immediately triggers widget updates
 * so widget UI never stays stale after hourly background syncs or in-app refreshes.
 */
object WeatherWidgetUpdater {

    suspend fun updateAllWeatherWidgets(context: Context) {
        val manager = GlanceAppWidgetManager(context)
        val expressiveIds = runCatching {
            manager.getGlanceIds(WeatherGlanceWidget::class.java)
        }.getOrDefault(emptyList())
        for (glanceId in expressiveIds) {
            runCatching { updateSingleWidget(context, glanceId, isPillWidget = false) }
        }

        val pillIds = runCatching {
            manager.getGlanceIds(WeatherPillGlanceWidget::class.java)
        }.getOrDefault(emptyList())
        for (glanceId in pillIds) {
            runCatching { updateSingleWidget(context, glanceId, isPillWidget = true) }
        }
    }

    /**
     * Updates a single widget instance's DataStore state and triggers a Glance re-render.
     * Returns `true` if a cached weather snapshot was written, `false` if no snapshot exists yet.
     */
    suspend fun updateSingleWidget(
        context: Context,
        glanceId: GlanceId,
        overrideShape: WidgetShapeStyle? = null,
        overrideTheme: WidgetBackgroundTheme? = null,
        overrideThemeMode: WidgetThemeMode? = null,
        overrideSizePercent: Int? = null,
        overridePlaceId: String? = null,
        isPillWidget: Boolean? = null,
    ): Boolean {
        val app = (context.applicationContext as? WeatherApplication) ?: return false
        val container = app.container
        val settings = container.settingsRepository.settings.first()
        val allPlaces = container.database.getSavedPlaces()
        val activePlaces = if (settings.locationMode == LocationMode.FIXED_PLACE) {
            allPlaces.filterNot { it.isCurrentLocation }
        } else {
            allPlaces
        }

        val currentPrefs = runCatching {
            getAppWidgetState(context, PreferencesGlanceStateDefinition, glanceId)
        }.getOrNull()

        val configuredPlaceId = overridePlaceId
            ?: currentPrefs?.get(WidgetPrefsKeys.CONFIGURED_PLACE_ID).orEmpty()

        val targetPlace: WeatherPlace? = if (configuredPlaceId.isNotBlank()) {
            allPlaces.firstOrNull { it.id == configuredPlaceId }
                ?: activePlaces.firstOrNull()
        } else {
            activePlaces.firstOrNull()
        }

        val snapshot: WeatherSnapshot? = targetPlace?.let { place ->
            container.database.getLatestSnapshotForPlace(place.id)?.snapshot
        }

        val units = settings.units
        val use24Hour = TimeFormatHelper.is24Hour(context, units.timeFormat)
        val locale = context.resources.configuration.locales.let { list ->
            if (!list.isEmpty) list[0] else Locale.ROOT
        }

        val resolvedIsPill = isPillWidget ?: runCatching {
            GlanceAppWidgetManager(context)
                .getGlanceIds(WeatherPillGlanceWidget::class.java)
                .contains(glanceId)
        }.getOrDefault(false)

        updateAppWidgetState(context, glanceId) { prefs ->
            prefs[WidgetPrefsKeys.REVISION] = (prefs[WidgetPrefsKeys.REVISION] ?: 0) + 1
            if (overrideShape != null) {
                prefs[WidgetPrefsKeys.SHAPE] = overrideShape.name
            }
            if (overrideTheme != null) {
                prefs[WidgetPrefsKeys.THEME] = overrideTheme.name
            }
            if (overrideThemeMode != null) {
                prefs[WidgetPrefsKeys.THEME_MODE] = overrideThemeMode.name
            }
            if (overrideSizePercent != null) {
                prefs[WidgetPrefsKeys.SIZE_PERCENT] = WidgetPrefsKeys.clampSizePercent(overrideSizePercent)
            }
            if (overridePlaceId != null) {
                prefs[WidgetPrefsKeys.CONFIGURED_PLACE_ID] = overridePlaceId
            }

            if (targetPlace != null && snapshot != null) {
                val current = snapshot.current
                val slice = selectWidgetSnapshotSlice(snapshot, slotCount = 4)
                val today = slice.today
                val upcomingHourly = slice.upcomingHourly
                val tempText = UnitFormatter.formatTemperature(
                    current.temperatureC.weightedMean,
                    units.temperature,
                    locale = locale,
                )
                val feelsText = "Feels ${
                    UnitFormatter.formatTemperature(
                        current.apparentTemperatureC.weightedMean,
                        units.temperature,
                        locale = locale,
                    )
                }"
                val hiLoText = today?.let { d ->
                    val hi = UnitFormatter.formatTemperature(d.temperatureMaxC.weightedMean, units.temperature, locale = locale)
                    val lo = UnitFormatter.formatTemperature(d.temperatureMinC.weightedMean, units.temperature, locale = locale)
                    "H: $hi L: $lo"
                }.orEmpty()

                val precipPct = upcomingHourly.firstOrNull()?.precipitationProbabilityPercent?.weightedMean
                    ?.roundToInt()
                    ?.takeIf { it >= 10 }
                    ?.let { "💧 $it%" }
                    .orEmpty()

                val hourlySlots = upcomingHourly
                    .drop(1)
                    .take(4)
                    .map { pt ->
                        WidgetHourlySlot(
                            timeLabel = TimeFormatHelper.formatHourShort(pt.epochSec, snapshot.timezoneId, use24Hour, locale),
                            tempLabel = UnitFormatter.formatTemperature(pt.temperatureC.weightedMean, units.temperature),
                        )
                    }

                prefs[WidgetPrefsKeys.PLACE_NAME] = targetPlace.name
                prefs[WidgetPrefsKeys.TEMP_TEXT] = tempText
                prefs[WidgetPrefsKeys.FEELS_TEXT] = feelsText
                prefs[WidgetPrefsKeys.HILO_TEXT] = hiLoText
                prefs[WidgetPrefsKeys.CONDITION_CODE] = current.condition.name
                prefs[WidgetPrefsKeys.CONDITION_LABEL] = current.condition.label
                prefs[WidgetPrefsKeys.IS_DAY] = current.isDay
                prefs[WidgetPrefsKeys.PRECIP_TEXT] = precipPct
                prefs[WidgetPrefsKeys.HOURLY_SLOTS] = WidgetPrefsKeys.encodeHourlySlots(hourlySlots)
                prefs[WidgetPrefsKeys.UPDATED_TEXT] = TimeFormatHelper.formatTime(
                    snapshot.fetchedAtEpochSec,
                    snapshot.timezoneId,
                    use24Hour,
                    locale,
                )
                prefs[WidgetPrefsKeys.HAS_DATA] = true
            } else {
                prefs[WidgetPrefsKeys.PLACE_NAME] = targetPlace?.name ?: "Open Weather"
                prefs[WidgetPrefsKeys.TEMP_TEXT] = "--"
                prefs[WidgetPrefsKeys.FEELS_TEXT] = ""
                prefs[WidgetPrefsKeys.HILO_TEXT] = "Tap to set up"
                prefs[WidgetPrefsKeys.CONDITION_LABEL] = ""
                prefs[WidgetPrefsKeys.PRECIP_TEXT] = ""
                prefs[WidgetPrefsKeys.HOURLY_SLOTS] = ""
                prefs[WidgetPrefsKeys.HAS_DATA] = false
            }
        }
        if (resolvedIsPill) {
            WeatherPillGlanceWidget().update(context, glanceId)
        } else {
            WeatherGlanceWidget().update(context, glanceId)
        }
        return (targetPlace != null) && (snapshot != null)
    }

    internal data class WidgetSnapshotSlice(
        val today: DailyPoint?,
        val upcomingHourly: List<HourlyPoint>,
    )

    /**
     * Anchors the widget's "today" daily summary and hourly strip to [WeatherSnapshot.fetchedAtEpochSec]
     * so they stay aligned with the displayed [WeatherSnapshot.current] and updated timestamp when
     * re-rendering a cached snapshot without fetching fresh data.
     */
    internal fun selectWidgetSnapshotSlice(
        snapshot: WeatherSnapshot,
        slotCount: Int = 4,
    ): WidgetSnapshotSlice {
        val anchorEpochSec = snapshot.fetchedAtEpochSec
        val zone = runCatching { ZoneId.of(snapshot.timezoneId) }.getOrDefault(ZoneId.of("UTC"))
        val todayIso = Instant.ofEpochSecond(anchorEpochSec).atZone(zone).toLocalDate().toString()
        val today = snapshot.daily.firstOrNull { it.localDateIso == todayIso } ?: snapshot.daily.firstOrNull()

        val hourly = snapshot.hourly
        if (hourly.isEmpty()) return WidgetSnapshotSlice(today = today, upcomingHourly = emptyList())
        val isSorted = (1 until hourly.size).all { hourly[it].epochSec >= hourly[it - 1].epochSec }
        val sorted = if (isSorted) hourly else hourly.sortedBy { it.epochSec }
        val phaseSec = WeightedEnsembleCombiner.dominantHourPhaseSec(sorted.asSequence().map { it.epochSec })
        val currentHourBucket = WeightedEnsembleCombiner.floorToHourPhase(anchorEpochSec, phaseSec)
        val upcoming = sorted
            .filter { it.epochSec >= currentHourBucket }
            .ifEmpty { sorted.takeLast(slotCount.coerceAtLeast(0) + 1) }
        return WidgetSnapshotSlice(today = today, upcomingHourly = upcoming)
    }
}
