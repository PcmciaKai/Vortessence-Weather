package com.vortessence.weather.data.warnings

import com.vortessence.weather.core.model.WarningSeverity
import com.vortessence.weather.core.model.WarningSourcePreference
import com.vortessence.weather.core.model.WeatherPlace
import com.vortessence.weather.core.model.WeatherWarning
import com.vortessence.weather.core.network.NetworkClient
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.time.Instant
import java.time.OffsetDateTime
import java.util.Locale

class WarningService(
    private val networkClient: NetworkClient,
) {

    suspend fun fetchWarnings(
        place: WeatherPlace,
        preference: WarningSourcePreference,
        nowEpochSec: Long = Instant.now().epochSecond,
    ): List<WeatherWarning> {
        val rawWarnings = try {
            when (preference) {
                WarningSourcePreference.OFF -> return emptyList()
                WarningSourcePreference.DWD -> fetchBrightSkyDwdWarnings(place)
                WarningSourcePreference.NOAA_NWS -> fetchNoaaNwsWarnings(place)
                WarningSourcePreference.METEO_ALARM -> fetchMeteoAlarmWarnings(place)
                WarningSourcePreference.AUTO -> fetchAutoWarnings(place)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }

        return filterAndSort(rawWarnings, nowEpochSec)
    }

    private suspend fun fetchAutoWarnings(place: WeatherPlace): List<WeatherWarning> {
        val country = place.countryCode?.uppercase(Locale.US)
        return when {
            country == "DE" || (country == null && isInGermanyBbox(place)) -> {
                fetchBrightSkyDwdWarnings(place)
            }
            country == "US" || (country == null && isInUsBbox(place)) -> {
                fetchNoaaNwsWarnings(place)
            }
            country != null && METEO_ALARM_COUNTRIES.containsKey(country) -> {
                fetchMeteoAlarmWarnings(place)
            }
            else -> emptyList()
        }
    }

    private suspend fun fetchBrightSkyDwdWarnings(place: WeatherPlace): List<WeatherWarning> {
        val lat = String.format(Locale.US, "%.4f", place.latitude)
        val lon = String.format(Locale.US, "%.4f", place.longitude)
        val url = "https://api.brightsky.dev/alerts?lat=$lat&lon=$lon"
        val body = networkClient.getString(url)
        val dto = networkClient.json.decodeFromString<BrightSkyAlertsResponseDto>(body)
        return mapBrightSkyAlerts(dto, Locale.getDefault())
    }

    private suspend fun fetchNoaaNwsWarnings(place: WeatherPlace): List<WeatherWarning> {
        val lat = String.format(Locale.US, "%.4f", place.latitude)
        val lon = String.format(Locale.US, "%.4f", place.longitude)
        val url = "https://api.weather.gov/alerts/active?point=$lat,$lon"
        val body = networkClient.getString(url, mapOf("Accept" to "application/geo+json"))
        val dto = networkClient.json.decodeFromString<NwsAlertsResponseDto>(body)
        return mapNwsAlerts(dto)
    }

    private suspend fun fetchMeteoAlarmWarnings(place: WeatherPlace): List<WeatherWarning> {
        val slug = place.countryCode?.uppercase(Locale.US)?.let { METEO_ALARM_COUNTRIES[it] }
            ?: return emptyList()
        val url = "https://feeds.meteoalarm.org/feeds/meteoalarm-legacy-atom-$slug"
        val xml = networkClient.getString(url, mapOf("Accept" to "application/atom+xml, application/xml"))
        return parseMeteoAlarmAtom(xml, place)
    }

    companion object {
        internal fun filterAndSort(
            warnings: List<WeatherWarning>,
            nowEpochSec: Long,
        ): List<WeatherWarning> = warnings
            .filter { warning ->
                val expires = warning.expiresEpochSec
                expires == null || expires > nowEpochSec
            }
            .distinctBy { it.id }
            .sortedWith(
                compareByDescending<WeatherWarning> { it.severity.rank }
                    .thenBy { it.onsetEpochSec ?: Long.MAX_VALUE },
            )

        internal fun mapBrightSkyAlerts(
            dto: BrightSkyAlertsResponseDto,
            locale: Locale,
        ): List<WeatherWarning> {
            val preferGerman = locale.language.equals("de", ignoreCase = true)
            return dto.alerts.mapNotNull { alert ->
                val headline = if (preferGerman) {
                    alert.headlineDe ?: alert.headlineEn
                } else {
                    alert.headlineEn ?: alert.headlineDe
                } ?: return@mapNotNull null

                val description = if (preferGerman) {
                    alert.descriptionDe ?: alert.descriptionEn
                } else {
                    alert.descriptionEn ?: alert.descriptionDe
                }.orEmpty()

                val instruction = if (preferGerman) {
                    alert.instructionDe ?: alert.instructionEn
                } else {
                    alert.instructionEn ?: alert.instructionDe
                }

                val event = if (preferGerman) {
                    alert.eventDe ?: alert.eventEn
                } else {
                    alert.eventEn ?: alert.eventDe
                }.orEmpty()

                WeatherWarning(
                    id = alert.alertId ?: "dwd_${alert.id ?: headline.hashCode()}",
                    title = capitalizeSentenceStart(event.ifBlank { headline }, locale),
                    headline = capitalizeSentenceStart(headline, locale),
                    description = description,
                    instruction = instruction?.takeIf { it.isNotBlank() },
                    severity = parseSeverity(alert.severity),
                    eventType = event,
                    // Omit direct DWD warning source credit when immediate push delivery is not guaranteed.
                    issuer = "Weather alert via Bright Sky (periodic refresh)",
                    effectiveEpochSec = parseIsoEpoch(alert.effective),
                    onsetEpochSec = parseIsoEpoch(alert.onset),
                    expiresEpochSec = parseIsoEpoch(alert.expires),
                    webUrl = "https://www.dwd.de/",
                )
            }
        }

        internal fun mapNwsAlerts(dto: NwsAlertsResponseDto): List<WeatherWarning> {
            return dto.features.mapNotNull { feature ->
                val p = feature.properties ?: return@mapNotNull null
                val headline = p.headline ?: p.event ?: return@mapNotNull null
                WeatherWarning(
                    id = p.id ?: feature.id ?: "nws_${headline.hashCode()}",
                    title = capitalizeSentenceStart(p.event ?: headline, Locale.US),
                    headline = capitalizeSentenceStart(headline, Locale.US),
                    description = p.description.orEmpty(),
                    instruction = p.instruction?.takeIf { it.isNotBlank() },
                    severity = parseSeverity(p.severity),
                    eventType = p.event.orEmpty(),
                    issuer = p.senderName ?: "NOAA / National Weather Service",
                    effectiveEpochSec = parseIsoEpoch(p.effective),
                    onsetEpochSec = parseIsoEpoch(p.onset),
                    expiresEpochSec = parseIsoEpoch(p.expires),
                    webUrl = "https://www.weather.gov/",
                )
            }
        }

        internal fun parseMeteoAlarmAtom(xml: String, place: WeatherPlace): List<WeatherWarning> {
            val factory = XmlPullParserFactory.newInstance()
            factory.isNamespaceAware = false
            val parser = factory.newPullParser()
            parser.setInput(StringReader(xml))

            val warnings = mutableListOf<WeatherWarning>()
            var inEntry = false
            var currentTag = ""
            var id = ""
            var title = ""
            var summary = ""
            var areaDesc = ""
            var severity = ""
            var event = ""
            var sent = ""
            var published = ""
            var updated = ""
            var onset = ""
            var expires = ""
            var sender = ""

            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT) {
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        val name = parser.name.lowercase(Locale.US)
                        if (name == "entry") {
                            inEntry = true
                            id = ""
                            title = ""
                            summary = ""
                            areaDesc = ""
                            severity = ""
                            event = ""
                            sent = ""
                            published = ""
                            updated = ""
                            onset = ""
                            expires = ""
                            sender = ""
                        } else if (inEntry) {
                            currentTag = name
                        }
                    }
                    XmlPullParser.TEXT -> {
                        if (inEntry && currentTag.isNotEmpty()) {
                            val text = parser.text.orEmpty()
                            when (currentTag) {
                                "id" -> id += text
                                "title" -> title += text
                                "summary" -> summary += text
                                "cap:areadesc", "areadesc" -> areaDesc += text
                                "cap:severity", "severity" -> severity += text
                                "cap:event", "event" -> event += text
                                "cap:sent", "sent" -> sent += text
                                "published" -> published += text
                                "updated" -> updated += text
                                "cap:onset", "onset" -> onset += text
                                "cap:expires", "expires" -> expires += text
                                "author", "name" -> if (sender.isEmpty()) sender += text
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        val name = parser.name.lowercase(Locale.US)
                        if (name == "entry" && inEntry) {
                            inEntry = false
                            val matchesArea = areaDesc.isBlank() ||
                                areaDesc.contains(place.name, ignoreCase = true) ||
                                (place.adminRegion != null && areaDesc.contains(place.adminRegion, ignoreCase = true))
                            if (matchesArea && title.isNotBlank()) {
                                val locale = Locale.getDefault()
                                val issuedIso = sent.trim()
                                    .ifBlank { published.trim() }
                                    .ifBlank { updated.trim() }
                                warnings += WeatherWarning(
                                    id = id.trim().ifBlank { "meteoalarm_${title.hashCode()}" },
                                    title = capitalizeSentenceStart(event.trim().ifBlank { title.trim() }, locale),
                                    headline = capitalizeSentenceStart(title.trim(), locale),
                                    description = summary.trim(),
                                    severity = parseSeverity(severity.trim()),
                                    eventType = event.trim(),
                                    issuer = sender.trim().ifBlank { "EUMETNET – MeteoAlarm" },
                                    effectiveEpochSec = parseIsoEpoch(issuedIso),
                                    onsetEpochSec = parseIsoEpoch(onset.trim()),
                                    expiresEpochSec = parseIsoEpoch(expires.trim()),
                                    webUrl = "https://www.meteoalarm.org/",
                                )
                            }
                        }
                        currentTag = ""
                    }
                }
                eventType = parser.next()
            }
            return warnings
        }

        internal fun capitalizeSentenceStart(raw: String, locale: Locale = Locale.getDefault()): String {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return trimmed
            return trimmed.replaceFirstChar { ch ->
                if (ch.isLowerCase()) ch.titlecase(locale) else ch.toString()
            }
        }

        private fun parseSeverity(raw: String?): WarningSeverity = when (raw?.trim()?.lowercase(Locale.US)) {
            "extreme" -> WarningSeverity.EXTREME
            "severe" -> WarningSeverity.SEVERE
            "moderate" -> WarningSeverity.MODERATE
            "minor" -> WarningSeverity.MINOR
            else -> WarningSeverity.UNKNOWN
        }

        private fun parseIsoEpoch(iso: String?): Long? {
            if (iso.isNullOrBlank()) return null
            return runCatching { OffsetDateTime.parse(iso).toEpochSecond() }.getOrNull()
        }

        private fun isInGermanyBbox(place: WeatherPlace): Boolean =
            place.latitude in 47.2..55.1 && place.longitude in 5.8..15.1

        private fun isInUsBbox(place: WeatherPlace): Boolean =
            place.latitude in 18.0..72.0 && place.longitude in -180.0..-65.0

        private val METEO_ALARM_COUNTRIES = mapOf(
            "AT" to "austria",
            "BE" to "belgium",
            "BG" to "bulgaria",
            "CH" to "switzerland",
            "CY" to "cyprus",
            "CZ" to "czechia",
            "DE" to "germany",
            "DK" to "denmark",
            "EE" to "estonia",
            "ES" to "spain",
            "FI" to "finland",
            "FR" to "france",
            "GB" to "united-kingdom",
            "GR" to "greece",
            "HR" to "croatia",
            "HU" to "hungary",
            "IE" to "ireland",
            "IS" to "iceland",
            "IT" to "italy",
            "LT" to "lithuania",
            "LU" to "luxembourg",
            "LV" to "latvia",
            "NL" to "netherlands",
            "NO" to "norway",
            "PL" to "poland",
            "PT" to "portugal",
            "RO" to "romania",
            "SE" to "sweden",
            "SI" to "slovenia",
            "SK" to "slovakia",
        )
    }
}

@Serializable
internal data class BrightSkyAlertsResponseDto(
    val alerts: List<BrightSkyAlertDto> = emptyList(),
)

@Serializable
internal data class BrightSkyAlertDto(
    val id: Long? = null,
    @SerialName("alert_id") val alertId: String? = null,
    val severity: String? = null,
    val effective: String? = null,
    val onset: String? = null,
    val expires: String? = null,
    @SerialName("event_de") val eventDe: String? = null,
    @SerialName("event_en") val eventEn: String? = null,
    @SerialName("headline_de") val headlineDe: String? = null,
    @SerialName("headline_en") val headlineEn: String? = null,
    @SerialName("description_de") val descriptionDe: String? = null,
    @SerialName("description_en") val descriptionEn: String? = null,
    @SerialName("instruction_de") val instructionDe: String? = null,
    @SerialName("instruction_en") val instructionEn: String? = null,
)

@Serializable
internal data class NwsAlertsResponseDto(
    val features: List<NwsAlertFeatureDto> = emptyList(),
)

@Serializable
internal data class NwsAlertFeatureDto(
    val id: String? = null,
    val properties: NwsAlertPropertiesDto? = null,
)

@Serializable
internal data class NwsAlertPropertiesDto(
    val id: String? = null,
    val event: String? = null,
    val headline: String? = null,
    val description: String? = null,
    val instruction: String? = null,
    val severity: String? = null,
    val senderName: String? = null,
    val effective: String? = null,
    val onset: String? = null,
    val expires: String? = null,
)
