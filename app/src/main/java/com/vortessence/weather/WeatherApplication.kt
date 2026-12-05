package com.vortessence.weather

import android.app.Application
import com.vortessence.weather.core.AppContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class WeatherApplication : Application() {

    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)

        appScope.launch {
            container.settingsRepository.settings
                .map { it.backgroundRefreshEnabled }
                .distinctUntilChanged()
                .collect { enabled ->
                    if (enabled) {
                        container.syncScheduler.ensureHourlySyncScheduled()
                    } else {
                        container.syncScheduler.cancelHourlySync()
                    }
                }
        }
    }
}
