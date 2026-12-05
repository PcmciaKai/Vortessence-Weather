package com.vortessence.weather.ui.radar

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.vortessence.weather.R
import com.vortessence.weather.core.model.UnitPreferences
import com.vortessence.weather.data.radar.RadarFrame
import com.vortessence.weather.data.radar.RadarFrameKind
import com.vortessence.weather.data.radar.RainViewerRadarClient
import com.vortessence.weather.data.radar.SlippyTileCache
import com.vortessence.weather.data.radar.TileLayer
import com.vortessence.weather.data.radar.WebMercatorMath
import com.vortessence.weather.ui.weather.components.TimeFormatHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.time.Duration.Companion.milliseconds

private const val DEFAULT_RADAR_ZOOM = 6.0

/**
 * Full-screen interactive Rain Radar.
 * - Starts on the **static (non-moving)** latest observed radar frame by default.
 * - Optional Play/Pause + timeline scrubber animates past hours and short-term forecast frames
 *   when available, prefetching the upcoming frame's tiles for smooth playback.
 */
@Composable
fun RadarScreen(
    placeName: String,
    latitude: Double,
    longitude: Double,
    timezoneId: String,
    units: UnitPreferences,
    radarClient: RainViewerRadarClient,
    tileCache: SlippyTileCache,
    onBack: () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    var darkBasemap by remember(systemDark) { mutableStateOf(value = systemDark) }

    var centerLat by remember(latitude, longitude) { mutableDoubleStateOf(latitude) }
    var centerLon by remember(latitude, longitude) { mutableDoubleStateOf(longitude) }
    var zoom by remember { mutableDoubleStateOf(DEFAULT_RADAR_ZOOM) }
    var mapViewport by remember { mutableStateOf(IntSize.Zero) }

    val initialTimeline = remember(radarClient) { radarClient.peekCachedTimeline() }
    var timeline by remember(radarClient) { mutableStateOf(initialTimeline) }
    var isLoading by remember(radarClient) { mutableStateOf(value = initialTimeline == null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var reloadNonce by remember { mutableIntStateOf(0) }

    // Non-moving by default
    var isPlaying by remember { mutableStateOf(value = false) }
    var selectedFrameIndex by remember(radarClient) { mutableIntStateOf(initialTimeline?.latestObservedIndex ?: 0) }

    val context = LocalContext.current
    val locale = LocalLocale.current.platformLocale
    val density = LocalDensity.current.density
    val tileDisplaySizePx = remember(density) { radarTileDisplaySizePx(density) }
    val use24Hour = remember(units.timeFormat) { TimeFormatHelper.is24Hour(context, units.timeFormat) }

    // Load radar frame timeline
    LaunchedEffect(reloadNonce) {
        isLoading = true
        errorMessage = null
        try {
            val loaded = radarClient.getTimeline(forceRefresh = reloadNonce > 0)
            timeline = loaded
            selectedFrameIndex = loaded.latestObservedIndex
            isPlaying = false
            isLoading = false
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            isLoading = false
            errorMessage = "Could not load radar frames. Check your internet connection."
        }
    }

    val frames = timeline?.frames.orEmpty()
    val clampedIndex = if (frames.isEmpty()) 0 else selectedFrameIndex.coerceIn(0, frames.lastIndex)
    val currentFrame: RadarFrame? = frames.getOrNull(clampedIndex)
    val latestObservedEpochSec = timeline?.latestObservedFrame?.epochSec

    val latestCenterLat by rememberUpdatedState(centerLat)
    val latestCenterLon by rememberUpdatedState(centerLon)
    val latestZoom by rememberUpdatedState(zoom)
    val latestViewport by rememberUpdatedState(mapViewport)
    val latestTileDisplaySizePx by rememberUpdatedState(tileDisplaySizePx)

    // Playback loop (only active when user taps Play) with bounded next-frame tile prefetching.
    // Keyed only on (isPlaying, timeline) so panning/zooming does not reset the frame timer.
    LaunchedEffect(isPlaying, timeline) {
        val activeTimeline = timeline ?: return@LaunchedEffect
        if ((!isPlaying) || (activeTimeline.frames.size <= 1)) return@LaunchedEffect

        while (true) {
            val current = selectedFrameIndex.coerceIn(0, activeTimeline.frames.lastIndex)
            val next = if (current >= activeTimeline.frames.lastIndex) 0 else current + 1
            val nextFrame = activeTimeline.frames[next]

            // Prefetch next frame's radar tiles while waiting so transitions don't flicker
            val prefetchJob = launch {
                val vp = latestViewport
                if ((vp.width > 0) && (vp.height > 0)) {
                    val tiles = WebMercatorMath.computeVisibleTiles(
                        centerLat = latestCenterLat,
                        centerLon = latestCenterLon,
                        zoomFloat = latestZoom,
                        viewportWidthPx = vp.width.toFloat(),
                        viewportHeightPx = vp.height.toFloat(),
                        tileDisplaySizePx = latestTileDisplaySizePx,
                    )
                    val urls = tiles.asSequence()
                        .map { t ->
                            val src = WebMercatorMath.mapToRadarTileSource(t.z, t.x, t.y)
                            RainViewerRadarClient.radarTileUrl(activeTimeline.host, nextFrame, src.zoom, src.x, src.y)
                        }
                        .distinct()
                        .toList()
                    coroutineScope {
                        for (url in urls) {
                            if (tileCache.getCached(url, TileLayer.RADAR) == null) {
                                launch { tileCache.fetchTile(url, TileLayer.RADAR) }
                            }
                        }
                    }
                }
            }

            val holdDuration = if (current == activeTimeline.frames.lastIndex) 1200.milliseconds else 650.milliseconds
            delay(holdDuration)
            // Bound wait so a single slow/stalled tile never freezes playback
            withTimeoutOrNull(1500.milliseconds) { prefetchJob.join() }
            selectedFrameIndex = next
        }
    }

    val overlayContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.93f)
    val overlayContentColor = MaterialTheme.colorScheme.onSurface

    // Root Surface establishes proper LocalContentColor for dark and light themes
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = overlayContentColor,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { mapViewport = it },
        ) {
            RadarMapCanvas(
                centerLat = centerLat,
                centerLon = centerLon,
                zoom = zoom,
                pinLat = latitude,
                pinLon = longitude,
                radarHost = timeline?.host,
                radarFrame = currentFrame,
                tileCache = tileCache,
                darkBasemap = darkBasemap,
                interactive = true,
                reloadNonce = reloadNonce,
                onTransform = { newLat, newLon, newZoom ->
                    centerLat = newLat
                    centerLon = newLon
                    zoom = newZoom
                },
                modifier = Modifier.fillMaxSize(),
            )

            // Subtle top readability gradient
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(112.dp)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.45f), Color.Transparent),
                        ),
                    ),
            )

            // Top overlay header bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    shape = MaterialTheme.shapes.extraLarge,
                    color = overlayContainerColor,
                    contentColor = overlayContentColor,
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                }

                Surface(
                    shape = MaterialTheme.shapes.extraLarge,
                    color = overlayContainerColor,
                    contentColor = overlayContentColor,
                    modifier = Modifier.weight(1f),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = placeName,
                                style = MaterialTheme.typography.titleMedium,
                                color = overlayContentColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val subtitle = currentFrame?.let { frame ->
                                val timeStr = TimeFormatHelper.formatTime(frame.epochSec, timezoneId, use24Hour, locale)
                                val rel = formatRelativeRadarOffset(frame, latestObservedEpochSec)
                                "$timeStr • $rel"
                            } ?: if (isLoading) "Loading radar…" else "Rain Radar"
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        currentFrame?.let { frame ->
                            val isForecast = frame.kind == RadarFrameKind.FORECAST
                            val isLatest = clampedIndex == timeline?.latestObservedIndex
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = when {
                                    isForecast -> MaterialTheme.colorScheme.tertiaryContainer
                                    isLatest -> MaterialTheme.colorScheme.primaryContainer
                                    else -> MaterialTheme.colorScheme.secondaryContainer
                                },
                            ) {
                                Text(
                                    text = when {
                                        isForecast -> "Forecast"
                                        isLatest -> "Latest"
                                        else -> "Past"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = when {
                                        isForecast -> MaterialTheme.colorScheme.onTertiaryContainer
                                        isLatest -> MaterialTheme.colorScheme.onPrimaryContainer
                                        else -> MaterialTheme.colorScheme.onSecondaryContainer
                                    },
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                }

                Surface(
                    shape = MaterialTheme.shapes.extraLarge,
                    color = overlayContainerColor,
                    contentColor = overlayContentColor,
                ) {
                    IconButton(onClick = { reloadNonce++ }) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Refresh radar",
                        )
                    }
                }
            }

            // Right-side map controls (Zoom +, Zoom −, Re-center, Light/Dark basemap)
            Column(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SmallFloatingActionButton(
                    onClick = {
                        val clamped = WebMercatorMath.clampCameraToBounds(
                            centerLat = centerLat,
                            centerLon = centerLon,
                            zoom = zoom + 1.0,
                            viewportWidthPx = mapViewport.width.toDouble(),
                            viewportHeightPx = mapViewport.height.toDouble(),
                            tileDisplaySizePx = tileDisplaySizePx,
                        )
                        centerLat = clamped.first
                        centerLon = clamped.second
                        zoom = clamped.third
                    },
                    containerColor = overlayContainerColor,
                    contentColor = overlayContentColor,
                ) {
                    Icon(Icons.Filled.Add, contentDescription = "Zoom in")
                }
                SmallFloatingActionButton(
                    onClick = {
                        val clamped = WebMercatorMath.clampCameraToBounds(
                            centerLat = centerLat,
                            centerLon = centerLon,
                            zoom = zoom - 1.0,
                            viewportWidthPx = mapViewport.width.toDouble(),
                            viewportHeightPx = mapViewport.height.toDouble(),
                            tileDisplaySizePx = tileDisplaySizePx,
                        )
                        centerLat = clamped.first
                        centerLon = clamped.second
                        zoom = clamped.third
                    },
                    containerColor = overlayContainerColor,
                    contentColor = overlayContentColor,
                ) {
                    MinusGlyph(color = overlayContentColor)
                }
                SmallFloatingActionButton(
                    onClick = {
                        val clamped = WebMercatorMath.clampCameraToBounds(
                            centerLat = latitude,
                            centerLon = longitude,
                            zoom = DEFAULT_RADAR_ZOOM,
                            viewportWidthPx = mapViewport.width.toDouble(),
                            viewportHeightPx = mapViewport.height.toDouble(),
                            tileDisplaySizePx = tileDisplaySizePx,
                        )
                        centerLat = clamped.first
                        centerLon = clamped.second
                        zoom = clamped.third
                    },
                    containerColor = overlayContainerColor,
                    contentColor = overlayContentColor,
                ) {
                    Icon(Icons.Filled.LocationOn, contentDescription = "Re-center on $placeName")
                }
                SmallFloatingActionButton(
                    onClick = { darkBasemap = !darkBasemap },
                    containerColor = overlayContainerColor,
                    contentColor = overlayContentColor,
                    modifier = Modifier.semantics {
                        contentDescription = if (darkBasemap) "Switch to light map" else "Switch to dark map"
                    },
                ) {
                    if (darkBasemap) {
                        SunGlyph(color = overlayContentColor)
                    } else {
                        MoonGlyph(color = overlayContentColor)
                    }
                }
            }

            // Center loading / error overlay if timeline hasn't loaded
            if (isLoading && (timeline == null)) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            } else if ((errorMessage != null) && (timeline == null)) {
                Card(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = overlayContentColor,
                    ),
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = overlayContentColor,
                            textAlign = TextAlign.Center,
                        )
                        FilledTonalButton(onClick = { reloadNonce++ }) {
                            Icon(Icons.Filled.Refresh, contentDescription = null)
                            Text("Retry", modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
            }

            // Bottom floating playback & timeline scrubber card
            Card(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                shape = MaterialTheme.shapes.extraLarge,
                colors = CardDefaults.cardColors(
                    containerColor = overlayContainerColor,
                    contentColor = overlayContentColor,
                ),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Precipitation intensity color legend matching enhanced Universal Blue ramp
                    RadarIntensityLegend()

                    if (frames.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            FilledTonalIconButton(
                                onClick = { isPlaying = !isPlaying },
                                enabled = frames.size > 1,
                            ) {
                                if (isPlaying) {
                                    PauseGlyph(color = MaterialTheme.colorScheme.onSecondaryContainer)
                                } else {
                                    Icon(Icons.Filled.PlayArrow, contentDescription = "Play radar animation")
                                }
                            }

                            if (frames.size > 1) {
                                RadarTimelineSlider(
                                    frameCount = frames.size,
                                    selectedIndex = clampedIndex,
                                    onScrub = { newIdx ->
                                        isPlaying = false
                                        selectedFrameIndex = newIdx
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            } else {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = TimeFormatHelper.formatTime(frames.first().epochSec, timezoneId, use24Hour, locale),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                            val scopeLabel = if (timeline?.hasForecastFrames == true) {
                                "Past & Forecast • Esri / OSM / RainViewer"
                            } else {
                                "Past 2h • Esri / OSM / RainViewer"
                            }
                            Text(
                                text = scopeLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 8.dp),
                            )
                            Text(
                                text = TimeFormatHelper.formatTime(frames.last().epochSec, timezoneId, use24Hour, locale),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RadarTimelineSlider(
    frameCount: Int,
    selectedIndex: Int,
    onScrub: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val maxIdx = (frameCount - 1).coerceAtLeast(1)
    val sliderState = rememberSliderState(
        value = selectedIndex.toFloat().coerceIn(0f, maxIdx.toFloat()),
        steps = (maxIdx - 1).coerceAtLeast(0),
        trackRange = 0f..maxIdx.toFloat(),
    )
    LaunchedEffect(selectedIndex, maxIdx) {
        val target = selectedIndex.toFloat().coerceIn(0f, maxIdx.toFloat())
        if (abs(sliderState.value - target) > 0.01f) {
            sliderState.value = target
        }
    }

    Slider(
        state = sliderState,
        onValueChange = { raw ->
            sliderState.value = raw
            onScrub(raw.roundToInt().coerceIn(0, maxIdx))
        },
        modifier = modifier,
    )
}

@Composable
private fun RadarIntensityLegend() {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "Light",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Canvas(
            modifier = Modifier
                .weight(1f)
                .height(6.dp),
        ) {
            val r = CornerRadius(size.height / 2f, size.height / 2f)
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    listOf(
                        Color(0xFF70D4FF),
                        Color(0xFF00A3E0),
                        Color(0xFF1054A1),
                        Color(0xFFFFEE00),
                        Color(0xFFFF8C00),
                        Color(0xFFFF3B00),
                        Color(0xFFFF4EFF),
                    ),
                ),
                cornerRadius = r,
            )
        }
        Text(
            text = "Heavy",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PauseGlyph(color: Color) {
    Canvas(modifier = Modifier.size(18.dp)) {
        val barW = size.width * 0.26f
        val barH = size.height * 0.72f
        val top = (size.height - barH) * 0.5f
        val corner = CornerRadius(barW * 0.4f, barW * 0.4f)
        drawRoundRect(color, Offset(size.width * 0.20f, top), Size(barW, barH), corner)
        drawRoundRect(color, Offset(size.width * 0.54f, top), Size(barW, barH), corner)
    }
}

@Composable
private fun MinusGlyph(color: Color) {
    Canvas(modifier = Modifier.size(18.dp)) {
        val cy = size.height * 0.5f
        drawLine(
            color = color,
            start = Offset(size.width * 0.18f, cy),
            end = Offset(size.width * 0.82f, cy),
            strokeWidth = size.height * 0.14f,
            cap = StrokeCap.Round,
        )
    }
}

@Composable
private fun SunGlyph(color: Color) {
    Canvas(modifier = Modifier.size(20.dp)) {
        val center = Offset(size.width * 0.5f, size.height * 0.5f)
        val coreR = size.minDimension * 0.22f
        val rayInner = size.minDimension * 0.34f
        val rayOuter = size.minDimension * 0.46f
        val strokeW = size.minDimension * 0.10f
        drawCircle(color = color, radius = coreR, center = center)
        for (i in 0 until 8) {
            val angle = i * (PI / 4.0)
            val dx = cos(angle).toFloat()
            val dy = sin(angle).toFloat()
            drawLine(
                color = color,
                start = Offset(center.x + dx * rayInner, center.y + dy * rayInner),
                end = Offset(center.x + dx * rayOuter, center.y + dy * rayOuter),
                strokeWidth = strokeW,
                cap = StrokeCap.Round,
            )
        }
    }
}

@Composable
private fun MoonGlyph(color: Color) {
    Canvas(modifier = Modifier.size(20.dp)) {
        val r = size.minDimension * 0.34f
        val strokeW = size.minDimension * 0.11f
        drawArc(
            color = color,
            startAngle = 35f,
            sweepAngle = 250f,
            useCenter = false,
            topLeft = Offset(size.width * 0.5f - r, size.height * 0.5f - r),
            size = Size(r * 2f, r * 2f),
            style = Stroke(width = strokeW, cap = StrokeCap.Round),
        )
    }
}

internal fun formatRelativeRadarOffset(
    frame: RadarFrame,
    latestObservedEpochSec: Long?,
): String {
    if (latestObservedEpochSec == null) {
        return if (frame.kind == RadarFrameKind.FORECAST) "Forecast" else "Observed"
    }
    val deltaMin = ((frame.epochSec - latestObservedEpochSec) / 60L).toInt()
    return when {
        deltaMin == 0 -> "Latest observed"
        deltaMin > 0 -> "+${deltaMin}m forecast"
        else -> "${deltaMin}m ago"
    }
}
