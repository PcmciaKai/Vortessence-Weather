package com.vortessence.weather.core

import android.content.Context
import com.vortessence.weather.core.location.NativeLocationProvider
import com.vortessence.weather.core.network.NetworkClient
import com.vortessence.weather.core.storage.SettingsRepository
import com.vortessence.weather.core.storage.WeatherDatabase
import com.vortessence.weather.core.work.WeatherSyncRunner
import com.vortessence.weather.core.work.WeatherSyncScheduler
import com.vortessence.weather.data.WeatherRepository
import com.vortessence.weather.data.airquality.OpenMeteoAirQualityClient
import com.vortessence.weather.data.geocoding.OpenMeteoGeocodingClient
import com.vortessence.weather.data.provider.BrightSkyDwdProvider
import com.vortessence.weather.data.provider.MetNorwayProvider
import com.vortessence.weather.data.provider.NoaaNwsProvider
import com.vortessence.weather.data.provider.OpenMeteoProvider
import com.vortessence.weather.data.radar.RainViewerRadarClient
import com.vortessence.weather.data.radar.SlippyTileCache
import com.vortessence.weather.data.warnings.WarningService
import com.vortessence.weather.widget.WeatherWidgetUpdater

/**
 * Lightweight manual dependency injection container (zero reflection, minimal APK/RAM footprint).
 */
class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext

    val networkClient: NetworkClient = NetworkClient(appContext)
    val database: WeatherDatabase = WeatherDatabase(appContext, networkClient.json)
    val settingsRepository: SettingsRepository = SettingsRepository(appContext, networkClient.json)
    val syncScheduler: WeatherSyncScheduler = WeatherSyncScheduler(appContext)
    val locationProvider: NativeLocationProvider = NativeLocationProvider(appContext)

    private val weatherProviders = listOf(
        OpenMeteoProvider(networkClient),
        BrightSkyDwdProvider(networkClient),
        MetNorwayProvider(networkClient),
        NoaaNwsProvider(networkClient),
    )

    val airQualityClient: OpenMeteoAirQualityClient = OpenMeteoAirQualityClient(networkClient)
    val warningService: WarningService = WarningService(networkClient)
    val geocodingClient: OpenMeteoGeocodingClient = OpenMeteoGeocodingClient(networkClient)
    val radarClient: RainViewerRadarClient = RainViewerRadarClient(networkClient)
    val tileCache: SlippyTileCache = SlippyTileCache(networkClient)

    val weatherRepository: WeatherRepository = WeatherRepository(
        providers = weatherProviders,
        airQualityClient = airQualityClient,
        warningService = warningService,
        geocodingClient = geocodingClient,
        locationProvider = locationProvider,
        database = database,
        settingsRepository = settingsRepository,
    )

    /**
     * Executed hourly by [com.vortessence.weather.core.work.WeatherSyncWorker].
     * Refreshes all active places and pushes updated snapshots to all active Glance widgets.
     */
    var syncRunner: WeatherSyncRunner = WeatherSyncRunner {
        val ok = weatherRepository.syncAllActivePlaces()
        WeatherWidgetUpdater.updateAllWeatherWidgets(appContext)
        ok
    }
}
