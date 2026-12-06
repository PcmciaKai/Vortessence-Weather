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
import com.vortessence.weather.data.provider.SmhiProvider
import com.vortessence.weather.data.radar.RainViewerRadarClient
import com.vortessence.weather.data.radar.SlippyTileCache
import com.vortessence.weather.data.warnings.WarningService
import com.vortessence.weather.widget.WeatherWidgetUpdater

/**
 * Lightweight manual dependency injection container (zero reflection, minimal APK/RAM footprint).
 * All heavy components (OkHttp, WorkManager, SQLite, radar caches) are initialized lazily so
 * [com.vortessence.weather.WeatherApplication.onCreate] stays fast on cold starts.
 */
class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext

    val networkClient: NetworkClient by lazy { NetworkClient(appContext) }
    val database: WeatherDatabase by lazy { WeatherDatabase(appContext, networkClient.json) }
    val settingsRepository: SettingsRepository by lazy { SettingsRepository(appContext, networkClient.json) }
    val syncScheduler: WeatherSyncScheduler by lazy { WeatherSyncScheduler(appContext) }
    val locationProvider: NativeLocationProvider by lazy { NativeLocationProvider(appContext) }

    private val weatherProviders by lazy {
        listOf(
            OpenMeteoProvider(networkClient),
            BrightSkyDwdProvider(networkClient),
            MetNorwayProvider(networkClient),
            SmhiProvider(networkClient),
            NoaaNwsProvider(networkClient),
        )
    }

    val airQualityClient: OpenMeteoAirQualityClient by lazy { OpenMeteoAirQualityClient(networkClient) }
    val warningService: WarningService by lazy { WarningService(networkClient) }
    val geocodingClient: OpenMeteoGeocodingClient by lazy { OpenMeteoGeocodingClient(networkClient) }
    val radarClient: RainViewerRadarClient by lazy { RainViewerRadarClient(networkClient) }
    val tileCache: SlippyTileCache by lazy { SlippyTileCache(networkClient) }

    val weatherRepository: WeatherRepository by lazy {
        WeatherRepository(
            providers = weatherProviders,
            airQualityClient = airQualityClient,
            warningService = warningService,
            geocodingClient = geocodingClient,
            locationProvider = locationProvider,
            database = database,
            settingsRepository = settingsRepository,
        )
    }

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
