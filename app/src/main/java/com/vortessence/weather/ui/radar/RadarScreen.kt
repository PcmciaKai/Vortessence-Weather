package com.vortessence.weather.ui.radar

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalMediaQueryApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.mediaQuery
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vortessence.weather.R
import com.vortessence.weather.core.model.UnitPreferences
import com.vortessence.weather.data.radar.RadarFrame
import com.vortessence.weather.data.radar.RadarFrameKind
import com.vortessence.weather.data.radar.RadarTimeline
import com.vortessence.weather.data.radar.RainViewerRadarClient
import com.vortessence.weather.data.radar.SlippyTileCache
import com.vortessence.weather.data.radar.TileLayer
import com.vortessence.weather.data.radar.WebMercatorMath
import com.vortessence.weather.ui.adaptive.AdaptivePlainTooltip
import com.vortessence.weather.ui.adaptive.GrabPointerIcon
import com.vortessence.weather.ui.adaptive.GrabbingPointerIcon
import com.vortessence.weather.ui.adaptive.WaitPointerIcon
import com.vortessence.weather.ui.adaptive.handPointer
import com.vortessence.weather.ui.adaptive.isFreshKeyDown
import com.vortessence.weather.ui.settings.AttributionNotices
import com.vortessence.weather.ui.weather.components.TimeFormatHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.time.Duration.Companion.milliseconds

/**
 * Interactive Rain Radar screen supporting flat floating overlays (phone/tablet/desktop),
 * desktop mouse/keyboard controls, and foldable tabletop splits.
 * - Starts on the **static (non-moving)** latest observed radar frame by default.
 * - Preserves camera position, zoom, basemap preference, selected frame, and playback state
 *   across configuration changes.
 */
@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMediaQueryApi::class,
)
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
    externalRefreshSignal: Int = 0,
) {
    val systemDark = isSystemInDarkTheme()
    var darkBasemapOverride by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val darkBasemap = darkBasemapOverride ?: systemDark

    var centerLat by rememberSaveable(latitude, longitude) { mutableDoubleStateOf(latitude) }
    var centerLon by rememberSaveable(latitude, longitude) { mutableDoubleStateOf(longitude) }
    var zoom by rememberSaveable(latitude, longitude) { mutableDoubleStateOf(DEFAULT_RADAR_ZOOM) }
    var mapViewport by remember { mutableStateOf(IntSize.Zero) }

    val initialTimeline = remember(radarClient) { radarClient.peekCachedTimeline() }
    var timeline by remember(radarClient) { mutableStateOf(initialTimeline) }
    var isLoading by remember(radarClient) { mutableStateOf(value = initialTimeline == null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var reloadNonce by rememberSaveable { mutableIntStateOf(0) }
    var lastLoadedNonce by rememberSaveable { mutableIntStateOf(-1) }
    var lastExternalRefresh by rememberSaveable { mutableIntStateOf(externalRefreshSignal) }

    // Non-moving by default; sentinel -1 defers selection until first timeline arrives so
    // configuration changes restore the user's scrubbed frame instead of resetting.
    var isPlaying by rememberSaveable { mutableStateOf(value = false) }
    var selectedFrameIndex by rememberSaveable { mutableIntStateOf(-1) }

    LaunchedEffect(externalRefreshSignal) {
        if (externalRefreshSignal != lastExternalRefresh) {
            lastExternalRefresh = externalRefreshSignal
            reloadNonce++
        }
    }

    val context = LocalContext.current
    val locale = LocalLocale.current.platformLocale
    val density = LocalDensity.current.density
    val tileDisplaySizePx = remember(density) { radarTileDisplaySizePx(density) }
    val use24Hour = remember(context, units.timeFormat) { TimeFormatHelper.is24Hour(context, units.timeFormat) }

    // Load radar frame timeline without resetting restored playback/frame on recreation.
    LaunchedEffect(reloadNonce) {
        val isExplicitRefresh = (reloadNonce > 0) && (reloadNonce != lastLoadedNonce)
        if (!isExplicitRefresh && (timeline != null)) {
            if (selectedFrameIndex < 0) {
                selectedFrameIndex = timeline!!.latestObservedIndex
            }
            lastLoadedNonce = reloadNonce
            isLoading = false
            return@LaunchedEffect
        }
        isLoading = true
        errorMessage = null
        try {
            val loaded = radarClient.getTimeline(forceRefresh = isExplicitRefresh)
            timeline = loaded
            selectedFrameIndex = if (isExplicitRefresh || (selectedFrameIndex < 0) || loaded.frames.isEmpty()) {
                loaded.latestObservedIndex
            } else {
                selectedFrameIndex.coerceIn(0, loaded.frames.lastIndex)
            }
            if (isExplicitRefresh) {
                isPlaying = false
            }
            lastLoadedNonce = reloadNonce
            isLoading = false
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            isLoading = false
            errorMessage = "Could not load radar frames. Check your internet connection."
        }
    }

    val frames = timeline?.frames.orEmpty()
    val effectiveIndex = if (selectedFrameIndex >= 0) selectedFrameIndex else (timeline?.latestObservedIndex ?: 0)
    val clampedIndex = if (frames.isEmpty()) 0 else effectiveIndex.coerceIn(0, frames.lastIndex)
    val currentFrame: RadarFrame? = frames.getOrNull(clampedIndex)
    val latestObservedEpochSec = timeline?.latestObservedFrame?.epochSec

    val latestCenterLat by rememberUpdatedState(centerLat)
    val latestCenterLon by rememberUpdatedState(centerLon)
    val latestZoom by rememberUpdatedState(zoom)
    val latestViewport by rememberUpdatedState(mapViewport)
    val latestTileDisplaySizePx by rememberUpdatedState(tileDisplaySizePx)

    // Re-clamp camera when rotating, toggling tabletop posture, or resizing the window so
    // zooming out on a smaller viewport never exposes blank edges on a larger one.
    LaunchedEffect(mapViewport, tileDisplaySizePx) {
        if ((mapViewport.width > 0) && (mapViewport.height > 0)) {
            val clamped = WebMercatorMath.clampCameraToBounds(
                centerLat = latestCenterLat,
                centerLon = latestCenterLon,
                zoom = latestZoom,
                viewportWidthPx = mapViewport.width.toDouble(),
                viewportHeightPx = mapViewport.height.toDouble(),
                tileDisplaySizePx = tileDisplaySizePx,
            )
            if ((clamped.first != latestCenterLat) ||
                (clamped.second != latestCenterLon) ||
                (clamped.third != latestZoom)
            ) {
                centerLat = clamped.first
                centerLon = clamped.second
                zoom = clamped.third
            }
        }
    }

    val applyCamera: (Double, Double, Double) -> Unit = { targetLat, targetLon, targetZoom ->
        if ((mapViewport.width > 0) && (mapViewport.height > 0)) {
            val clamped = WebMercatorMath.clampCameraToBounds(
                centerLat = targetLat,
                centerLon = targetLon,
                zoom = targetZoom,
                viewportWidthPx = mapViewport.width.toDouble(),
                viewportHeightPx = mapViewport.height.toDouble(),
                tileDisplaySizePx = tileDisplaySizePx,
            )
            centerLat = clamped.first
            centerLon = clamped.second
            zoom = clamped.third
        } else {
            centerLat = targetLat
            centerLon = targetLon
            zoom = targetZoom
        }
    }
    val zoomIn = { applyCamera(centerLat, centerLon, zoom + 1.0) }
    val zoomOut = { applyCamera(centerLat, centerLon, zoom - 1.0) }
    val recenter = { applyCamera(latitude, longitude, DEFAULT_RADAR_ZOOM) }
    val toggleBasemap: () -> Unit = { darkBasemapOverride = !darkBasemap }
    val refreshRadar: () -> Unit = { reloadNonce++ }
    val togglePlay: () -> Unit = {
        if (frames.size > 1) {
            isPlaying = !isPlaying
        }
    }
    val stepFrame: (Int) -> Unit = { delta ->
        if (frames.size > 1) {
            isPlaying = false
            selectedFrameIndex = (clampedIndex + delta).coerceIn(0, frames.lastIndex)
        }
    }

    // Playback loop (only active when user taps Play) with bounded next-frame tile prefetching.
    // Keyed only on (isPlaying, timeline) so panning/zooming does not reset the frame timer.
    LaunchedEffect(isPlaying, timeline) {
        val activeTimeline = timeline ?: return@LaunchedEffect
        if ((!isPlaying) || (activeTimeline.frames.size <= 1)) return@LaunchedEffect

        while (true) {
            val base = if (selectedFrameIndex >= 0) selectedFrameIndex else activeTimeline.latestObservedIndex
            val current = base.coerceIn(0, activeTimeline.frames.lastIndex)
            val next = if (current >= activeTimeline.frames.lastIndex) 0 else current + 1
            val nextFrame = activeTimeline.frames[next]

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
                        maxTileZoom = WebMercatorMath.MAX_RADAR_TILE_ZOOM,
                    )
                    val urls = tiles.map { t ->
                        RainViewerRadarClient.radarTileUrl(activeTimeline.host, nextFrame, t.z, t.x, t.y)
                    }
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
            withTimeoutOrNull(1500.milliseconds) { prefetchJob.join() }
            selectedFrameIndex = next
        }
    }

    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    val isTabletop = mediaQuery { windowPosture.isTabletop }
    val windowPosture = currentWindowAdaptiveInfoV2().windowPosture
    val horizontalHingeBounds = remember(windowPosture) {
        windowPosture.hingeList
            .firstOrNull { !it.isVertical && (!it.isFlat || it.isSeparating) }
            ?.bounds
    }
    var hasLayoutPosition by remember { mutableStateOf(value = false) }
    var windowToLocalOffsetY by remember { mutableFloatStateOf(0f) }
    var containerHeightPx by remember { mutableIntStateOf(0) }
    val localHingeTopPx = if (hasLayoutPosition && (horizontalHingeBounds != null)) {
        horizontalHingeBounds.top + windowToLocalOffsetY
    } else {
        -1f
    }
    val localHingeBottomPx = if (hasLayoutPosition && (horizontalHingeBounds != null)) {
        horizontalHingeBounds.bottom + windowToLocalOffsetY
    } else {
        -1f
    }

    val hasValidLocalHinge = isTabletop &&
        (localHingeTopPx > 0f) &&
        (localHingeBottomPx >= localHingeTopPx) &&
        (localHingeBottomPx < containerHeightPx)

    val overlayContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.93f)
    val overlayContentColor = MaterialTheme.colorScheme.onSurface
    val backLabel = stringResource(R.string.action_back)
    val refreshLabel = stringResource(R.string.action_refresh_radar)
    val zoomInLabel = stringResource(R.string.action_zoom_in)
    val zoomOutLabel = stringResource(R.string.action_zoom_out)
    val recenterLabel = stringResource(R.string.action_recenter_place, placeName)
    val basemapLabel = stringResource(
        if (darkBasemap) R.string.action_switch_light_map else R.string.action_switch_dark_map,
    )
    val playPauseLabel = stringResource(
        if (isPlaying) R.string.action_pause_radar else R.string.action_play_radar,
    )

    val subtitle = currentFrame?.let { frame ->
        val timeStr = TimeFormatHelper.formatTime(frame.epochSec, timezoneId, use24Hour, locale)
        val rel = formatRelativeRadarOffset(frame, latestObservedEpochSec)
        "$timeStr • $rel"
    } ?: if (isLoading) "Loading radar…" else "Rain Radar"

    val keyboardModifier = Modifier
        .focusRequester(focusRequester)
        .focusable()
        .pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.changes.any { it.pressed && !it.previousPressed }) {
                        runCatching { focusRequester.requestFocus() }
                    }
                }
            }
        }
        .onPreviewKeyEvent { event ->
            if (!isFreshKeyDown(event)) return@onPreviewKeyEvent false
            val noAltMeta = !event.isAltPressed && !event.isMetaPressed
            val ctrlOnly = event.isCtrlPressed && !event.isShiftPressed && noAltMeta
            val unmodified = !event.isCtrlPressed && !event.isShiftPressed && noAltMeta
            when {
                ctrlOnly && (
                    (event.key == Key.Equals) ||
                        (event.key == Key.Plus) ||
                        (event.key == Key.NumPadAdd)
                    ) -> {
                    zoomIn()
                    true
                }
                ctrlOnly && ((event.key == Key.Minus) || (event.key == Key.NumPadSubtract)) -> {
                    zoomOut()
                    true
                }
                ctrlOnly && ((event.key == Key.Zero) || (event.key == Key.NumPad0)) -> {
                    recenter()
                    true
                }
                (ctrlOnly && (event.key == Key.R)) || (unmodified && (event.key == Key.F5)) -> {
                    refreshRadar()
                    true
                }
                else -> false
            }
        }
        // Bubble phase so focused child controls (e.g., Zoom buttons or Slider) consume Space/arrows first.
        .onKeyEvent { event ->
            if (!isFreshKeyDown(event)) return@onKeyEvent false
            val unmodified = !event.isCtrlPressed && !event.isShiftPressed && !event.isAltPressed && !event.isMetaPressed
            if (!unmodified || (frames.size <= 1)) return@onKeyEvent false
            when (event.key) {
                Key.Spacebar -> {
                    togglePlay()
                    true
                }
                Key.DirectionLeft -> {
                    stepFrame(-1)
                    true
                }
                Key.DirectionRight -> {
                    stepFrame(1)
                    true
                }
                else -> false
            }
        }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .then(keyboardModifier)
            .onGloballyPositioned { coordinates ->
                hasLayoutPosition = true
                containerHeightPx = coordinates.size.height
                windowToLocalOffsetY = coordinates.windowToLocal(Offset.Zero).y
            },
        color = MaterialTheme.colorScheme.background,
        contentColor = overlayContentColor,
    ) {
        if (hasValidLocalHinge) {
            val hingeTop = localHingeTopPx.roundToInt().coerceIn(0, containerHeightPx)
            val hingeBottom = localHingeBottomPx.roundToInt().coerceIn(hingeTop, containerHeightPx)
            TabletopSplitContainer(
                hingeTopPx = hingeTop,
                hingeBottomPx = hingeBottom,
                topContent = {
                    RadarMapViewport(
                        centerLat = centerLat,
                        centerLon = centerLon,
                        zoom = zoom,
                        pinLat = latitude,
                        pinLon = longitude,
                        radarHost = timeline?.host,
                        radarFrame = currentFrame,
                        tileCache = tileCache,
                        darkBasemap = darkBasemap,
                        reloadNonce = reloadNonce,
                        isInitialLoading = isLoading && (timeline == null),
                        errorMessage = if (timeline == null) errorMessage else null,
                        overlayContentColor = overlayContentColor,
                        onViewportChanged = { mapViewport = it },
                        onTransform = { newLat, newLon, newZoom ->
                            centerLat = newLat
                            centerLon = newLon
                            zoom = newZoom
                        },
                        onRetry = refreshRadar,
                        modifier = Modifier.fillMaxSize(),
                    )
                },
                bottomContent = {
                    RadarTabletopControlDeck(
                        placeName = placeName,
                        subtitle = subtitle,
                        currentFrame = currentFrame,
                        isLatest = clampedIndex == timeline?.latestObservedIndex,
                        frames = frames,
                        timeline = timeline,
                        clampedIndex = clampedIndex,
                        timezoneId = timezoneId,
                        use24Hour = use24Hour,
                        locale = locale,
                        isPlaying = isPlaying,
                        isLoading = isLoading,
                        darkBasemap = darkBasemap,
                        backLabel = backLabel,
                        refreshLabel = refreshLabel,
                        zoomInLabel = zoomInLabel,
                        zoomOutLabel = zoomOutLabel,
                        recenterLabel = recenterLabel,
                        basemapLabel = basemapLabel,
                        playPauseLabel = playPauseLabel,
                        onNavAction = onBack,
                        onRefresh = refreshRadar,
                        onZoomIn = zoomIn,
                        onZoomOut = zoomOut,
                        onRecenter = recenter,
                        onToggleBasemap = toggleBasemap,
                        onTogglePlay = togglePlay,
                        onScrub = { newIdx ->
                            isPlaying = false
                            selectedFrameIndex = newIdx
                        },
                    )
                },
            )
        } else {
            Box(modifier = Modifier.fillMaxSize()) {
                RadarMapViewport(
                    centerLat = centerLat,
                    centerLon = centerLon,
                    zoom = zoom,
                    pinLat = latitude,
                    pinLon = longitude,
                    radarHost = timeline?.host,
                    radarFrame = currentFrame,
                    tileCache = tileCache,
                    darkBasemap = darkBasemap,
                    reloadNonce = reloadNonce,
                    isInitialLoading = isLoading && (timeline == null),
                    errorMessage = if (timeline == null) errorMessage else null,
                    overlayContentColor = overlayContentColor,
                    onViewportChanged = { mapViewport = it },
                    onTransform = { newLat, newLon, newZoom ->
                        centerLat = newLat
                        centerLon = newLon
                        zoom = newZoom
                    },
                    onRetry = refreshRadar,
                    modifier = Modifier.fillMaxSize(),
                )

                // Top overlay header bar (centered & width-constrained on tablets/desktop)
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .widthIn(max = 620.dp)
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AdaptivePlainTooltip(
                        text = backLabel,
                        positioning = TooltipAnchorPosition.Below,
                    ) {
                        Surface(
                            shape = MaterialTheme.shapes.extraLarge,
                            color = overlayContainerColor,
                            contentColor = overlayContentColor,
                        ) {
                            IconButton(
                                onClick = onBack,
                                modifier = Modifier.handPointer(),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = backLabel,
                                )
                            }
                        }
                    }

                    Surface(
                        shape = MaterialTheme.shapes.extraLarge,
                        color = overlayContainerColor,
                        contentColor = overlayContentColor,
                        modifier = Modifier.weight(1f),
                    ) {
                        RadarHeaderSummaryRow(
                            placeName = placeName,
                            subtitle = subtitle,
                            currentFrame = currentFrame,
                            isLatest = clampedIndex == timeline?.latestObservedIndex,
                            contentColor = overlayContentColor,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                        )
                    }

                    AdaptivePlainTooltip(
                        text = refreshLabel,
                        shortcutHint = "Ctrl+R",
                        positioning = TooltipAnchorPosition.Below,
                    ) {
                        Surface(
                            shape = MaterialTheme.shapes.extraLarge,
                            color = overlayContainerColor,
                            contentColor = overlayContentColor,
                        ) {
                            IconButton(
                                onClick = refreshRadar,
                                modifier = Modifier.pointerHoverIcon(
                                    if (isLoading) WaitPointerIcon else PointerIcon.Hand,
                                ),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = refreshLabel,
                                )
                            }
                        }
                    }
                }

                // Right-side map controls (Zoom +, Zoom −, Re-center, Light/Dark basemap)
                Column(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.End))
                        .padding(end = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AdaptivePlainTooltip(
                        text = zoomInLabel,
                        shortcutHint = "Ctrl++",
                        positioning = TooltipAnchorPosition.Start,
                    ) {
                        SmallFloatingActionButton(
                            onClick = zoomIn,
                            containerColor = overlayContainerColor,
                            contentColor = overlayContentColor,
                            modifier = Modifier.handPointer(),
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = zoomInLabel)
                        }
                    }
                    AdaptivePlainTooltip(
                        text = zoomOutLabel,
                        shortcutHint = "Ctrl+-",
                        positioning = TooltipAnchorPosition.Start,
                    ) {
                        SmallFloatingActionButton(
                            onClick = zoomOut,
                            containerColor = overlayContainerColor,
                            contentColor = overlayContentColor,
                            modifier = Modifier
                                .handPointer()
                                .semantics { contentDescription = zoomOutLabel },
                        ) {
                            MinusGlyph(color = overlayContentColor)
                        }
                    }
                    AdaptivePlainTooltip(
                        text = recenterLabel,
                        shortcutHint = "Ctrl+0",
                        positioning = TooltipAnchorPosition.Start,
                    ) {
                        SmallFloatingActionButton(
                            onClick = recenter,
                            containerColor = overlayContainerColor,
                            contentColor = overlayContentColor,
                            modifier = Modifier.handPointer(),
                        ) {
                            Icon(Icons.Filled.LocationOn, contentDescription = recenterLabel)
                        }
                    }
                    AdaptivePlainTooltip(
                        text = basemapLabel,
                        positioning = TooltipAnchorPosition.Start,
                    ) {
                        SmallFloatingActionButton(
                            onClick = toggleBasemap,
                            containerColor = overlayContainerColor,
                            contentColor = overlayContentColor,
                            modifier = Modifier
                                .handPointer()
                                .semantics { contentDescription = basemapLabel },
                        ) {
                            if (darkBasemap) {
                                SunGlyph(color = overlayContentColor)
                            } else {
                                MoonGlyph(color = overlayContentColor)
                            }
                        }
                    }
                }

                // Bottom floating playback & timeline scrubber card
                Card(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .widthIn(max = 620.dp)
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    shape = MaterialTheme.shapes.extraLarge,
                    colors = CardDefaults.cardColors(
                        containerColor = overlayContainerColor,
                        contentColor = overlayContentColor,
                    ),
                ) {
                    RadarTimelineContent(
                        frames = frames,
                        timeline = timeline,
                        clampedIndex = clampedIndex,
                        timezoneId = timezoneId,
                        use24Hour = use24Hour,
                        locale = locale,
                        isPlaying = isPlaying,
                        playPauseLabel = playPauseLabel,
                        onTogglePlay = togglePlay,
                        onScrub = { newIdx ->
                            isPlaying = false
                            selectedFrameIndex = newIdx
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun TabletopSplitContainer(
    hingeTopPx: Int,
    hingeBottomPx: Int,
    topContent: @Composable () -> Unit,
    bottomContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Layout(
        content = {
            Box { topContent() }
            Box { bottomContent() }
        },
        modifier = modifier.fillMaxSize(),
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val topHeight = hingeTopPx.coerceIn(0, height)
        val bottomY = hingeBottomPx.coerceIn(topHeight, height)
        val bottomHeight = (height - bottomY).coerceAtLeast(0)

        val topPlaceable = measurables[0].measure(Constraints.fixed(width, topHeight))
        val bottomPlaceable = measurables[1].measure(Constraints.fixed(width, bottomHeight))
        layout(width, height) {
            topPlaceable.placeRelative(0, 0)
            bottomPlaceable.placeRelative(0, bottomY)
        }
    }
}

@Composable
private fun RadarMapViewport(
    centerLat: Double,
    centerLon: Double,
    zoom: Double,
    pinLat: Double,
    pinLon: Double,
    radarHost: String?,
    radarFrame: RadarFrame?,
    tileCache: SlippyTileCache,
    darkBasemap: Boolean,
    reloadNonce: Int,
    isInitialLoading: Boolean,
    errorMessage: String?,
    overlayContentColor: Color,
    onViewportChanged: (IntSize) -> Unit,
    onTransform: (Double, Double, Double) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .onSizeChanged(onViewportChanged)
            .then(if (isInitialLoading) Modifier.pointerHoverIcon(WaitPointerIcon) else Modifier),
    ) {
        RadarMapCanvas(
            centerLat = centerLat,
            centerLon = centerLon,
            zoom = zoom,
            pinLat = pinLat,
            pinLon = pinLon,
            radarHost = radarHost,
            radarFrame = radarFrame,
            tileCache = tileCache,
            darkBasemap = darkBasemap,
            interactive = true,
            reloadNonce = reloadNonce,
            onTransform = onTransform,
            modifier = Modifier.fillMaxSize(),
        )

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

        if (isInitialLoading) {
            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
        } else if (errorMessage != null) {
            Card(
                modifier = Modifier
                    .align(Alignment.Center)
                    .widthIn(max = 420.dp)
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
                        text = errorMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = overlayContentColor,
                        textAlign = TextAlign.Center,
                    )
                    FilledTonalButton(
                        onClick = onRetry,
                        modifier = Modifier.handPointer(),
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null)
                        Text("Retry", modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun RadarHeaderSummaryRow(
    placeName: String,
    subtitle: String,
    currentFrame: RadarFrame?,
    isLatest: Boolean,
    contentColor: Color,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = placeName,
                style = MaterialTheme.typography.titleMedium,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RadarTimelineContent(
    frames: List<RadarFrame>,
    timeline: RadarTimeline?,
    clampedIndex: Int,
    timezoneId: String,
    use24Hour: Boolean,
    locale: Locale,
    isPlaying: Boolean,
    playPauseLabel: String,
    onTogglePlay: () -> Unit,
    onScrub: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RadarIntensityLegend()

        if (frames.isNotEmpty()) {
            val canAnimate = frames.size > 1
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AdaptivePlainTooltip(
                    text = playPauseLabel,
                    shortcutHint = if (canAnimate) "Space" else null,
                ) {
                    FilledTonalIconButton(
                        onClick = onTogglePlay,
                        enabled = canAnimate,
                        modifier = Modifier
                            .handPointer(enabled = canAnimate)
                            .semantics { contentDescription = playPauseLabel },
                    ) {
                        if (isPlaying) {
                            PauseGlyph(color = MaterialTheme.colorScheme.onSecondaryContainer)
                        } else {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null)
                        }
                    }
                }

                if (canAnimate) {
                    RadarTimelineSlider(
                        frameCount = frames.size,
                        selectedIndex = clampedIndex,
                        onScrub = onScrub,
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
                    "Past & Forecast"
                } else {
                    "Past 2h"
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

        Text(
            text = AttributionNotices.RADAR_ATTRIBUTION,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                lineHeight = 13.sp,
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RadarTabletopControlDeck(
    placeName: String,
    subtitle: String,
    currentFrame: RadarFrame?,
    isLatest: Boolean,
    frames: List<RadarFrame>,
    timeline: RadarTimeline?,
    clampedIndex: Int,
    timezoneId: String,
    use24Hour: Boolean,
    locale: Locale,
    isPlaying: Boolean,
    isLoading: Boolean,
    darkBasemap: Boolean,
    backLabel: String,
    refreshLabel: String,
    zoomInLabel: String,
    zoomOutLabel: String,
    recenterLabel: String,
    basemapLabel: String,
    playPauseLabel: String,
    onNavAction: () -> Unit,
    onRefresh: () -> Unit,
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    onRecenter: () -> Unit,
    onToggleBasemap: () -> Unit,
    onTogglePlay: () -> Unit,
    onScrub: (Int) -> Unit,
) {
    val contentColor = MaterialTheme.colorScheme.onSurface
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = contentColor,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                .padding(horizontal = 20.dp, vertical = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AdaptivePlainTooltip(text = backLabel) {
                        IconButton(onClick = onNavAction, modifier = Modifier.handPointer()) {
                            Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = backLabel)
                        }
                    }
                    RadarHeaderSummaryRow(
                        placeName = placeName,
                        subtitle = subtitle,
                        currentFrame = currentFrame,
                        isLatest = isLatest,
                        contentColor = contentColor,
                        modifier = Modifier.weight(1f),
                    )
                }

                RadarTimelineContent(
                    frames = frames,
                    timeline = timeline,
                    clampedIndex = clampedIndex,
                    timezoneId = timezoneId,
                    use24Hour = use24Hour,
                    locale = locale,
                    isPlaying = isPlaying,
                    playPauseLabel = playPauseLabel,
                    onTogglePlay = onTogglePlay,
                    onScrub = onScrub,
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AdaptivePlainTooltip(text = zoomInLabel, shortcutHint = "Ctrl++") {
                        FilledTonalIconButton(onClick = onZoomIn, modifier = Modifier.handPointer()) {
                            Icon(Icons.Filled.Add, contentDescription = zoomInLabel)
                        }
                    }
                    AdaptivePlainTooltip(text = zoomOutLabel, shortcutHint = "Ctrl+-") {
                        FilledTonalIconButton(
                            onClick = onZoomOut,
                            modifier = Modifier
                                .handPointer()
                                .semantics { contentDescription = zoomOutLabel },
                        ) {
                            MinusGlyph(color = MaterialTheme.colorScheme.onSecondaryContainer)
                        }
                    }
                    AdaptivePlainTooltip(text = recenterLabel, shortcutHint = "Ctrl+0") {
                        FilledTonalIconButton(onClick = onRecenter, modifier = Modifier.handPointer()) {
                            Icon(Icons.Filled.LocationOn, contentDescription = recenterLabel)
                        }
                    }
                    AdaptivePlainTooltip(text = basemapLabel) {
                        FilledTonalIconButton(
                            onClick = onToggleBasemap,
                            modifier = Modifier
                                .handPointer()
                                .semantics { contentDescription = basemapLabel },
                        ) {
                            val tint = MaterialTheme.colorScheme.onSecondaryContainer
                            if (darkBasemap) SunGlyph(color = tint) else MoonGlyph(color = tint)
                        }
                    }
                    AdaptivePlainTooltip(text = refreshLabel, shortcutHint = "Ctrl+R") {
                        FilledTonalIconButton(
                            onClick = onRefresh,
                            modifier = Modifier.pointerHoverIcon(
                                if (isLoading) WaitPointerIcon else PointerIcon.Hand,
                            ),
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = refreshLabel)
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
    key(maxIdx) {
        var isScrubbing by remember { mutableStateOf(value = false) }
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
            modifier = modifier
                .pointerHoverIcon(if (isScrubbing) GrabbingPointerIcon else GrabPointerIcon)
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val pressed = event.changes.any { it.pressed }
                            if (isScrubbing != pressed) {
                                isScrubbing = pressed
                            }
                        }
                    }
                },
        )
    }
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
