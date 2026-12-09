package com.vortessence.weather

import android.app.Application
import androidx.compose.ui.ComposeUiFlags
import androidx.compose.ui.ExperimentalComposeUiApi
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

    @OptIn(ExperimentalComposeUiApi::class)
    override fun onCreate() {
        ComposeUiFlags.isMediaQueryIntegrationEnabled = true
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
