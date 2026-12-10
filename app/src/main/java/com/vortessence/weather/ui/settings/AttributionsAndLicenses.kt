package com.vortessence.weather.ui.settings

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import com.vortessence.weather.BuildConfig
import com.vortessence.weather.ui.adaptive.handPointer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object AttributionNotices {
    const val APP_COPYRIGHT = "Copyright © 2026 PcmciaKai"
    const val APP_REPO_URL = "https://github.com/PcmciaKai/Vortessence-Weather"
    const val GPL_V3_URL = "https://www.gnu.org/licenses/gpl-3.0.html"
    const val APACHE_2_URL = "https://www.apache.org/licenses/LICENSE-2.0"
    const val CC_BY_4_URL = "https://creativecommons.org/licenses/by/4.0/"
    const val CC_BY_4_SE_URL = "https://creativecommons.org/licenses/by/4.0/deed.en"
    const val NLOD_2_URL = "https://data.norge.no/nlod/en/2.0"
    const val OPEN_METEO_URL = "https://open-meteo.com/"
    const val MET_NORWAY_URL = "https://api.met.no/"
    const val SMHI_URL = "https://opendata.smhi.se/"
    const val BRIGHT_SKY_URL = "https://brightsky.dev/"
    const val DWD_URL = "https://www.dwd.de/"
    const val NOAA_NWS_URL = "https://www.weather.gov/"
    const val METEO_ALARM_URL = "https://www.meteoalarm.org/"
    const val RAIN_VIEWER_URL = "https://www.rainviewer.com/"
    const val ARCGIS_URL = "https://www.arcgis.com/"

    const val GPL_V3_ASSET = "licenses/GPL-3.0.txt"
    const val APACHE_2_ASSET = "licenses/APACHE-2.0.txt"

    const val ESRI_ATTRIBUTION =
        "Powered by Esri • Sources: Esri, HERE, Garmin, © OpenStreetMap contributors, and the GIS User Community"
    const val RADAR_ATTRIBUTION = "Radar: RainViewer • $ESRI_ATTRIBUTION"

    const val METEO_ALARM_DISCLAIMER =
        "Time delays between this app and the www.meteoalarm.org website are possible. " +
            "For the most up-to-date awareness information as published by the participating " +
            "National Meteorological and Hydrological Services, please refer to www.meteoalarm.org."

    const val DWD_WARNING_DISCLAIMER =
        "Weather alerts are refreshed periodically rather than pushed immediately. " +
            "For official, real-time warnings in Germany, refer directly to Deutscher Wetterdienst (www.dwd.de)."
}

fun openExternalUrl(context: Context, url: String) {
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW, url.toUri()).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}

private data class NoticeLink(
    val label: String,
    val url: String,
)

private data class DataSourceCredit(
    val name: String,
    val license: String,
    val details: String,
    val links: List<NoticeLink>,
)

private data class LibraryCredit(
    val name: String,
    val artifact: String,
    val copyright: String,
    val license: String = "Apache License 2.0",
)

private enum class ActiveLegalSheet {
    DATA_SOURCES,
    LIBRARIES,
    GPL_V3,
    APACHE_2,
}

private val DATA_SOURCE_CREDITS = listOf(
    DataSourceCredit(
        name = "Open-Meteo",
        license = "CC BY 4.0 (free hosted API: non-commercial use only)",
        details = "Forecast models, air quality, pollen, and geocoding. Forecast values are combined " +
            "and modified across enabled providers in ensemble mode. Upstream sources include " +
            "ECMWF (IFS HRES 9 km & AIFS, CC BY 4.0), UK Met Office (CC BY-SA), DWD ICON " +
            "(CC BY 4.0 / GeoNutzV), NOAA GFS & AIGFS (public domain), Canada GEM (ECCC), " +
            "Météo-France (AROME / ARPEGE), MeteoSwiss ICON-CH (CC BY 4.0), KNMI HARMONIE-AROME " +
            "(CC BY 4.0), JMA MSM, Copernicus CAMS (air quality & pollen), and GeoNames (CC BY 4.0).",
        links = listOf(
            NoticeLink("open-meteo.com", AttributionNotices.OPEN_METEO_URL),
            NoticeLink("CC BY 4.0", AttributionNotices.CC_BY_4_URL),
        ),
    ),
    DataSourceCredit(
        name = "MET Norway",
        license = "NLOD 2.0 / CC BY 4.0",
        details = "Based on data from MET Norway (The Norwegian Meteorological Institute, " +
            "Locationforecast 2.0 / MEPS), combined/modified in ensemble mode. This app is not " +
            "affiliated with or endorsed by MET Norway, NRK, or Yr.",
        links = listOf(
            NoticeLink("api.met.no", AttributionNotices.MET_NORWAY_URL),
            NoticeLink("NLOD 2.0", AttributionNotices.NLOD_2_URL),
            NoticeLink("CC BY 4.0", AttributionNotices.CC_BY_4_URL),
        ),
    ),
    DataSourceCredit(
        name = "SMHI Open Data",
        license = "CC BY 4.0 SE",
        details = "Data from SMHI (SNOW1g forecast model), combined/modified in ensemble mode.",
        links = listOf(
            NoticeLink("opendata.smhi.se", AttributionNotices.SMHI_URL),
            NoticeLink("CC BY 4.0", AttributionNotices.CC_BY_4_SE_URL),
        ),
    ),
    DataSourceCredit(
        name = "Bright Sky & Deutscher Wetterdienst (DWD)",
        license = "Bright Sky: MIT • DWD data: GeoNutzV / CC BY 4.0",
        details = "Datenbasis: Deutscher Wetterdienst, Einzelwerte gemittelt / eigene Elemente ergänzt " +
            "(unmodified station observations: Quelle: Deutscher Wetterdienst), accessed via the " +
            "Bright Sky open-source API. ${AttributionNotices.DWD_WARNING_DISCLAIMER}",
        links = listOf(
            NoticeLink("brightsky.dev", AttributionNotices.BRIGHT_SKY_URL),
            NoticeLink("dwd.de", AttributionNotices.DWD_URL),
            NoticeLink("CC BY 4.0", AttributionNotices.CC_BY_4_URL),
        ),
    ),
    DataSourceCredit(
        name = "NOAA / National Weather Service",
        license = "Public domain",
        details = "United States forecasts (NDFD) and active weather alerts provided by NOAA / NWS.",
        links = listOf(
            NoticeLink("weather.gov", AttributionNotices.NOAA_NWS_URL),
        ),
    ),
    DataSourceCredit(
        name = "EUMETNET – MeteoAlarm",
        license = "CC BY 4.0 equivalent (with redistribution conditions)",
        details = "European weather awareness information issued by participating National " +
            "Meteorological and Hydrological Services. ${AttributionNotices.METEO_ALARM_DISCLAIMER}",
        links = listOf(
            NoticeLink("meteoalarm.org", AttributionNotices.METEO_ALARM_URL),
        ),
    ),
    DataSourceCredit(
        name = "RainViewer",
        license = "RainViewer Weather Maps API Terms (personal / non-commercial tier)",
        details = "Precipitation radar overlay tiles retrieved from the RainViewer Weather Maps API " +
            "and color-enhanced client-side for readability.",
        links = listOf(
            NoticeLink("rainviewer.com", AttributionNotices.RAIN_VIEWER_URL),
        ),
    ),
    DataSourceCredit(
        name = "Esri ArcGIS Online Basemaps",
        license = "Esri Master Agreement & Data Terms",
        details = "${AttributionNotices.ESRI_ATTRIBUTION}. World Light Gray Canvas and World Dark " +
            "Gray Canvas tiles. Boundary alignments are shown as provided by data vendors and do " +
            "not imply endorsement.",
        links = listOf(
            NoticeLink("arcgis.com", AttributionNotices.ARCGIS_URL),
        ),
    ),
)

private val LIBRARY_CREDITS = listOf(
    LibraryCredit(
        name = "AndroidX / Jetpack",
        artifact = "androidx.* (Activity, Compose, Core, DataStore, Glance, Graphics Shapes, " +
            "Lifecycle, Navigation 3, NavigationEvent, Room/SQLite, Window, WorkManager)",
        copyright = "Copyright The Android Open Source Project",
    ),
    LibraryCredit(
        name = "Guava ListenableFuture",
        artifact = "com.google.guava:listenablefuture",
        copyright = "Copyright The Guava Authors",
    ),
    LibraryCredit(
        name = "OkHttp",
        artifact = "com.squareup.okhttp3:okhttp, okhttp-android",
        copyright = "Copyright Square, Inc.",
    ),
    LibraryCredit(
        name = "Okio",
        artifact = "com.squareup.okio:okio, okio-jvm",
        copyright = "Copyright Square, Inc.",
    ),
    LibraryCredit(
        name = "Kotlin Standard Library",
        artifact = "org.jetbrains.kotlin:kotlin-stdlib",
        copyright = "Copyright JetBrains s.r.o. and Kotlin Programming Language contributors",
    ),
    LibraryCredit(
        name = "Kotlinx Libraries",
        artifact = "org.jetbrains.kotlinx:kotlinx-coroutines, kotlinx-serialization, atomicfu",
        copyright = "Copyright JetBrains s.r.o. and contributors",
    ),
    LibraryCredit(
        name = "JetBrains Annotations",
        artifact = "org.jetbrains:annotations",
        copyright = "Copyright JetBrains s.r.o.",
    ),
    LibraryCredit(
        name = "JSpecify Annotations",
        artifact = "org.jspecify:jspecify",
        copyright = "Copyright The JSpecify Authors",
    ),
)

@Composable
internal fun AboutAndLicensesSection() {
    val context = LocalContext.current
    var activeSheet by rememberSaveable { mutableStateOf<ActiveLegalSheet?>(null) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "Weather ${BuildConfig.VERSION_NAME}",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = AttributionNotices.APP_COPYRIGHT,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Free and open-source software licensed under the GNU General Public License " +
                "v3.0 or later. This program comes with ABSOLUTELY NO WARRANTY. External weather " +
                "and map data are governed by their respective providers' licenses and terms.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider()

        LegalNavigationRow(
            title = "Data sources & attributions",
            subtitle = "Weather models, alerts, air quality, pollen & radar credits",
            onClick = { activeSheet = ActiveLegalSheet.DATA_SOURCES },
        )
        HorizontalDivider()
        LegalNavigationRow(
            title = "Open-source libraries",
            subtitle = "Third-party runtime dependencies & Apache 2.0 notice",
            onClick = { activeSheet = ActiveLegalSheet.LIBRARIES },
        )
        HorizontalDivider()
        LegalNavigationRow(
            title = "App license (GNU GPL v3.0)",
            subtitle = "View full license text offline",
            onClick = { activeSheet = ActiveLegalSheet.GPL_V3 },
        )
        HorizontalDivider()
        LegalNavigationRow(
            title = "Source code",
            subtitle = "github.com/PcmciaKai/Vortessence-Weather",
            onClick = { openExternalUrl(context, AttributionNotices.APP_REPO_URL) },
        )
    }

    when (activeSheet) {
        ActiveLegalSheet.DATA_SOURCES -> DataSourcesSheet(
            onDismiss = { activeSheet = null },
        )
        ActiveLegalSheet.LIBRARIES -> OpenSourceLibrariesSheet(
            onViewApacheLicense = { activeSheet = ActiveLegalSheet.APACHE_2 },
            onDismiss = { activeSheet = null },
        )
        ActiveLegalSheet.GPL_V3 -> LicenseTextSheet(
            title = "GNU GPL v3.0",
            assetPath = AttributionNotices.GPL_V3_ASSET,
            fallbackUrl = AttributionNotices.GPL_V3_URL,
            onDismiss = { activeSheet = null },
        )
        ActiveLegalSheet.APACHE_2 -> LicenseTextSheet(
            title = "Apache License 2.0",
            assetPath = AttributionNotices.APACHE_2_ASSET,
            fallbackUrl = AttributionNotices.APACHE_2_URL,
            onDismiss = { activeSheet = null },
        )
        null -> Unit
    }
}

@Composable
private fun LegalNavigationRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .handPointer()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DataSourcesSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
        ) {
            SheetHeader(title = "Data Sources & Attributions", onDismiss = onDismiss)
            Spacer(modifier = Modifier.height(6.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    text = "GNU GPL v3.0 applies only to this app's source code. Remote weather, " +
                        "warning, geocoding, radar, and basemap services remain subject to their " +
                        "own licenses and terms of use.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                DATA_SOURCE_CREDITS.forEachIndexed { index, credit ->
                    if (index > 0) HorizontalDivider()
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = credit.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = credit.license,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = credit.details,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            credit.links.forEach { link ->
                                TextButton(
                                    onClick = { openExternalUrl(context, link.url) },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                                    modifier = Modifier.handPointer(),
                                ) {
                                    Text(text = link.label, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OpenSourceLibrariesSheet(
    onViewApacheLicense: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
        ) {
            SheetHeader(title = "Open-Source Libraries", onDismiss = onDismiss)
            Spacer(modifier = Modifier.height(6.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "All runtime libraries bundled in this app are licensed under the " +
                        "Apache License, Version 2.0.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FilledTonalButton(
                    onClick = onViewApacheLicense,
                    modifier = Modifier.handPointer(),
                ) {
                    Text("View full Apache License 2.0")
                }
                HorizontalDivider()
                LIBRARY_CREDITS.forEachIndexed { index, lib ->
                    if (index > 0) HorizontalDivider()
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = lib.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = lib.artifact,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "${lib.copyright} • ${lib.license}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LicenseTextSheet(
    title: String,
    assetPath: String,
    fallbackUrl: String,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var licenseText by remember(assetPath) { mutableStateOf<String?>(null) }
    var loadFailed by remember(assetPath) { mutableStateOf(false) }

    LaunchedEffect(assetPath) {
        loadFailed = false
        licenseText = null
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                context.assets.open(assetPath).bufferedReader(Charsets.UTF_8).use { it.readText() }
            }.getOrNull()
        }
        if (loaded != null) {
            licenseText = loaded
        } else {
            loadFailed = true
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
        ) {
            SheetHeader(title = title, onDismiss = onDismiss)
            Spacer(modifier = Modifier.height(8.dp))
            when {
                licenseText != null -> {
                    SelectionContainer {
                        Text(
                            text = licenseText.orEmpty(),
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                lineHeight = 16.sp,
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState()),
                        )
                    }
                }
                loadFailed -> {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Unable to load bundled license text.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        FilledTonalButton(
                            onClick = { openExternalUrl(context, fallbackUrl) },
                            modifier = Modifier.handPointer(),
                        ) {
                            Text("Open license online")
                        }
                    }
                }
                else -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetHeader(
    title: String,
    onDismiss: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        IconButton(
            onClick = onDismiss,
            modifier = Modifier.handPointer(),
        ) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = "Close",
            )
        }
    }
}
