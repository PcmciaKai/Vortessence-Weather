package com.vortessence.weather.ui.radar

import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vortessence.weather.core.model.UnitPreferences
import com.vortessence.weather.data.radar.RainViewerRadarClient
import com.vortessence.weather.data.radar.SlippyTileCache
import com.vortessence.weather.ui.adaptive.handPointer
import com.vortessence.weather.ui.settings.AttributionNotices
import com.vortessence.weather.ui.weather.components.TimeFormatHelper
import kotlinx.coroutines.CancellationException
import java.util.Locale

/**
 * Compact static (non-moving) rain radar card displayed on the home screen.
 * Shows only the single latest observed frame with zero animation overhead; tapping opens
 * the full interactive radar screen with past-hours and forecast animation controls.
 */
@Composable
fun RadarPreviewCard(
    latitude: Double,
    longitude: Double,
    timezoneId: String,
    units: UnitPreferences,
    radarClient: RainViewerRadarClient?,
    tileCache: SlippyTileCache?,
    cardColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    refreshKey: Long = 0L,
    use24HourOverride: Boolean? = null,
    localeOverride: Locale? = null,
) {
    var timeline by remember(radarClient) { mutableStateOf(radarClient?.peekCachedTimeline()) }

    LaunchedEffect(radarClient, refreshKey) {
        if (radarClient != null) {
            val loaded = try {
                radarClient.getTimeline(forceRefresh = false)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (loaded != null) {
                timeline = loaded
            }
        }
    }

    val latestFrame = timeline?.latestObservedFrame
    val locale = localeOverride ?: LocalLocale.current.platformLocale
    val use24Hour = use24HourOverride ?: run {
        val context = LocalContext.current
        remember(context, units.timeFormat) { TimeFormatHelper.is24Hour(context, units.timeFormat) }
    }
    val darkBasemap = isSystemInDarkTheme()

    Card(
        modifier = modifier
            .fillMaxWidth()
            .handPointer()
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = cardColor),
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Rain Radar",
                    style = MaterialTheme.typography.titleMedium,
                    color = contentColor,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 12.dp),
                )
                Text(
                    text = "Open →",
                    style = MaterialTheme.typography.labelLarge,
                    color = contentColor,
                    maxLines = 1,
                )
            }

            if (tileCache != null) {
                Spacer(modifier = Modifier.height(12.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(164.dp)
                        .clip(MaterialTheme.shapes.medium),
                ) {
                    RadarMapCanvas(
                        centerLat = latitude,
                        centerLon = longitude,
                        zoom = DEFAULT_RADAR_ZOOM,
                        pinLat = latitude,
                        pinLon = longitude,
                        radarHost = timeline?.host,
                        radarFrame = latestFrame,
                        tileCache = tileCache,
                        darkBasemap = darkBasemap,
                        interactive = false,
                        modifier = Modifier.fillMaxSize(),
                    )

                    latestFrame?.let { frame ->
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = Color.Black.copy(alpha = 0.62f),
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(10.dp),
                        ) {
                            Text(
                                text = "Latest • ${TimeFormatHelper.formatTime(frame.epochSec, timezoneId, use24Hour, locale)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = AttributionNotices.RADAR_ATTRIBUTION,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        lineHeight = 13.sp,
                    ),
                    color = contentColor.copy(alpha = 0.72f),
                )
            }
        }
    }
}
