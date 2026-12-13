package com.vortessence.weather.data.science

import com.vortessence.weather.core.model.PressureTrend
import com.vortessence.weather.core.model.SunMoonData
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToLong
import kotlin.math.sin

/**
 * Pure meteorological and astronomical helper formulas.
 * Canonical units: °C, %, km/h, hPa, UTC epoch seconds.
 */
object MeteorologyMath {

    private const val SYNODIC_MONTH_SECONDS = 2_551_442.8768992 // 29.530588853 days
    // Known New Moon reference: 2000-01-06 18:14:00 UTC
    private const val NEW_MOON_REF_EPOCH_SEC = 947_182_440L
    // J2000.0 epoch: 2000-01-01 12:00:00 UTC
    private const val J2000_EPOCH_SEC = 946_728_000L
    private const val DEG_TO_RAD = PI / 180.0
    private const val RAD_TO_DEG = 180.0 / PI

    /**
     * Dew point (°C) via Magnus-Tetens approximation.
     */
    fun dewPointC(temperatureC: Double, relativeHumidityPercent: Double): Double? {
        if (!temperatureC.isFinite() || !relativeHumidityPercent.isFinite()) return null
        val rh = relativeHumidityPercent.coerceIn(1.0, 100.0)
        val a = 17.625
        val b = 243.04
        val gamma = ln(rh / 100.0) + (a * temperatureC) / (b + temperatureC)
        val denom = a - gamma
        if (denom == 0.0) return null
        return (b * gamma) / denom
    }

    /**
     * Australian Bureau of Meteorology (Steadman) apparent temperature (°C).
     */
    fun apparentTemperatureC(
        temperatureC: Double,
        relativeHumidityPercent: Double?,
        windSpeedKmh: Double?,
    ): Double {
        if (!temperatureC.isFinite()) return temperatureC
        val rh = (relativeHumidityPercent?.takeIf { it.isFinite() } ?: 50.0).coerceIn(0.0, 100.0)
        val windMs = (windSpeedKmh?.takeIf { it.isFinite() } ?: 0.0).coerceAtLeast(0.0) / 3.6
        val vaporPressureHpa = (rh / 100.0) * 6.105 * exp((17.27 * temperatureC) / (237.7 + temperatureC))
        return temperatureC + 0.33 * vaporPressureHpa - 0.70 * windMs - 4.0
    }

    /**
     * Weighted circular mean for wind directions in degrees [0, 360).
     */
    fun weightedCircularMeanDeg(anglesWithWeights: List<Pair<Double, Double>>): Double? {
        var sumSin = 0.0
        var sumCos = 0.0
        var totalWeight = 0.0
        for ((deg, weight) in anglesWithWeights) {
            if (!deg.isFinite() || !weight.isFinite() || weight <= 0.0) continue
            val rad = deg * DEG_TO_RAD
            sumSin += sin(rad) * weight
            sumCos += cos(rad) * weight
            totalWeight += weight
        }
        if (totalWeight <= 0.0) return null
        if (kotlin.math.hypot(sumSin, sumCos) < 1e-9) return null
        val meanDeg = atan2(sumSin, sumCos) * RAD_TO_DEG
        return ((meanDeg % 360.0) + 360.0) % 360.0
    }

    /**
     * Computes meteorological 3-hour pressure tendency.
     * Standard thresholds: >= +1.0 hPa rising, <= -1.0 hPa falling, otherwise steady.
     */
    fun pressureTrend(pressure3HoursAgoHpa: Double?, currentPressureHpa: Double?): PressureTrend {
        if (pressure3HoursAgoHpa == null || currentPressureHpa == null) return PressureTrend.UNKNOWN
        if (!pressure3HoursAgoHpa.isFinite() || !currentPressureHpa.isFinite()) return PressureTrend.UNKNOWN
        val delta = currentPressureHpa - pressure3HoursAgoHpa
        return when {
            delta >= 1.0 -> PressureTrend.RISING
            delta <= -1.0 -> PressureTrend.FALLING
            else -> PressureTrend.STEADY
        }
    }

    /**
     * Moon phase fraction in [0.0, 1.0): 0.0 = New Moon, 0.25 = First Quarter, 0.5 = Full Moon, 0.75 = Last Quarter.
     */
    fun moonPhaseFraction(epochSec: Long): Double {
        val elapsed = (epochSec - NEW_MOON_REF_EPOCH_SEC).toDouble()
        val cycles = elapsed / SYNODIC_MONTH_SECONDS
        val fraction = cycles - kotlin.math.floor(cycles)
        return if (fraction >= 1.0 || fraction < 0.0) 0.0 else fraction
    }

    fun moonIlluminationPercent(phaseFraction: Double): Double {
        val f = ((phaseFraction % 1.0) + 1.0) % 1.0
        return ((1.0 - cos(2.0 * PI * f)) / 2.0 * 100.0).coerceIn(0.0, 100.0)
    }

    fun moonPhaseName(phaseFraction: Double): String {
        val f = ((phaseFraction % 1.0) + 1.0) % 1.0
        return when {
            f < 0.03 || f >= 0.97 -> "New Moon"
            f < 0.22 -> "Waxing Crescent"
            f < 0.28 -> "First Quarter"
            f < 0.47 -> "Waxing Gibbous"
            f < 0.53 -> "Full Moon"
            f < 0.72 -> "Waning Gibbous"
            f < 0.78 -> "Last Quarter"
            else -> "Waning Crescent"
        }
    }

    /**
     * Returns the next upcoming major lunar syzygy: either ("Full Moon", epochSec)
     * or ("New Moon", epochSec), whichever occurs next after [epochSec].
     */
    fun nextMajorMoonPhase(epochSec: Long): Pair<String, Long> {
        val f = moonPhaseFraction(epochSec)
        return if (f < 0.5) {
            val deltaSec = ((0.5 - f) * SYNODIC_MONTH_SECONDS).roundToLong()
            "Full Moon" to (epochSec + deltaSec)
        } else {
            val deltaSec = ((1.0 - f) * SYNODIC_MONTH_SECONDS).roundToLong()
            "New Moon" to (epochSec + deltaSec)
        }
    }

    /**
     * Solar geometric altitude in degrees at [epochSec] for observer ([latDeg], [lonDeg]).
     * Uses low-precision Meeus/NOAA solar ephemeris (~0.01° accuracy, zero dependencies).
     */
    fun solarAltitudeDeg(epochSec: Long, latDeg: Double, lonDeg: Double): Double {
        val d = (epochSec - J2000_EPOCH_SEC).toDouble() / 86_400.0
        val meanAnonRad = normalizeAngleRad((357.5291 + 0.98560028 * d) * DEG_TO_RAD)
        val eqCenter = (1.9148 * sin(meanAnonRad) + 0.02 * sin(2.0 * meanAnonRad) + 0.0003 * sin(3.0 * meanAnonRad)) * DEG_TO_RAD
        val eclipticLon = meanAnonRad + eqCenter + (102.9372 * DEG_TO_RAD) + PI
        val obliquity = 23.4397 * DEG_TO_RAD

        val dec = asin(sin(obliquity) * sin(eclipticLon))
        val ra = atan2(cos(obliquity) * sin(eclipticLon), cos(eclipticLon))

        val gmst = normalizeAngleRad((280.46061837 + 360.98564736629 * d) * DEG_TO_RAD)
        val lst = gmst + lonDeg * DEG_TO_RAD
        val hourAngle = lst - ra

        val latRad = latDeg * DEG_TO_RAD
        val sinAlt = (sin(latRad) * sin(dec) + cos(latRad) * cos(dec) * cos(hourAngle)).coerceIn(-1.0, 1.0)
        return asin(sinAlt) * RAD_TO_DEG
    }

    data class MoonPosition(
        val altitudeDeg: Double,
        val azimuthDeg: Double,
        val distanceKm: Double,
    )

    /**
     * Lunar topocentric horizontal coordinates (altitude, azimuth clockwise from North) and
     * geocentric distance in km at [epochSec] for observer ([latDeg], [lonDeg]).
     * Uses Meeus / Van Flandern-Pulkkinen low-precision lunar theory (~0.25° / ~500 km accuracy).
     */
    fun computeMoonPosition(epochSec: Long, latDeg: Double, lonDeg: Double): MoonPosition {
        val d = (epochSec - J2000_EPOCH_SEC).toDouble() / 86_400.0
        val l = (218.316 + 13.176396 * d) * DEG_TO_RAD  // Mean ecliptic longitude
        val m = (134.963 + 13.064993 * d) * DEG_TO_RAD  // Moon's mean anomaly
        val f = (93.272 + 13.229350 * d) * DEG_TO_RAD   // Mean distance from ascending node
        val elong = (297.850 + 12.190749 * d) * DEG_TO_RAD // Mean elongation from Sun

        val eclLon = l + (
            6.289 * sin(m) +
                1.274 * sin(2.0 * elong - m) +
                0.658 * sin(2.0 * elong)
            ) * DEG_TO_RAD
        val eclLat = (5.128 * sin(f)) * DEG_TO_RAD
        val obliquity = 23.4397 * DEG_TO_RAD

        val sinDec = (sin(eclLat) * cos(obliquity) + cos(eclLat) * sin(obliquity) * sin(eclLon)).coerceIn(-1.0, 1.0)
        val dec = asin(sinDec)
        val ra = atan2(
            sin(eclLon) * cos(obliquity) - kotlin.math.tan(eclLat) * sin(obliquity),
            cos(eclLon),
        )

        val gmst = normalizeAngleRad((280.46061837 + 360.98564736629 * d) * DEG_TO_RAD)
        val lst = gmst + lonDeg * DEG_TO_RAD
        val hourAngle = lst - ra

        val latRad = latDeg * DEG_TO_RAD
        val sinAlt = (sin(latRad) * sin(dec) + cos(latRad) * cos(dec) * cos(hourAngle)).coerceIn(-1.0, 1.0)
        val geoAltRad = asin(sinAlt)

        // Azimuth measured clockwise from true North (0° = N, 90° = E, 180° = S, 270° = W)
        val azY = -sin(hourAngle) * cos(dec)
        val azX = sin(dec) * cos(latRad) - cos(dec) * sin(latRad) * cos(hourAngle)
        val azDeg = (((atan2(azY, azX) * RAD_TO_DEG) % 360.0) + 360.0) % 360.0

        // Geocentric Earth–Moon center distance (km), Meeus Ch. 47 leading terms (~356,400–406,700 km)
        val distanceKm = 385_001.0 -
            20_905.0 * cos(m) -
            3_699.0 * cos(2.0 * elong - m) -
            2_956.0 * cos(2.0 * elong) -
            570.0 * cos(2.0 * m)

        // Topocentric horizontal parallax correction (~0.89°–1.02° at horizon, 0° at zenith)
        val parallaxDeg = (EARTH_MEAN_RADIUS_KM / distanceKm) * RAD_TO_DEG * cos(geoAltRad)
        val altDeg = (geoAltRad * RAD_TO_DEG) - parallaxDeg

        return MoonPosition(
            altitudeDeg = altDeg,
            azimuthDeg = azDeg,
            distanceKm = distanceKm,
        )
    }

    /**
     * Lunar apparent altitude in degrees at [epochSec] for observer ([latDeg], [lonDeg]).
     */
    fun moonAltitudeDeg(epochSec: Long, latDeg: Double, lonDeg: Double): Double =
        computeMoonPosition(epochSec, latDeg, lonDeg).altitudeDeg

    /**
     * Scans `[startEpochSec, endEpochSec]` in 10-minute intervals and bisection-refines
     * the first ascending (rising) or descending (setting) crossing of [thresholdDeg].
     */
    private fun findCrossing(
        startEpochSec: Long,
        endEpochSec: Long,
        thresholdDeg: Double,
        rising: Boolean,
        altitudeFn: (Long) -> Double,
    ): Long? {
        val step = 600L // 10 minutes
        var t0 = startEpochSec
        var a0 = altitudeFn(t0) - thresholdDeg
        while (t0 < endEpochSec) {
            val t1 = (t0 + step).coerceAtMost(endEpochSec)
            val a1 = altitudeFn(t1) - thresholdDeg
            val crossed = if (rising) (a0 < 0.0 && a1 >= 0.0) else (a0 > 0.0 && a1 <= 0.0)
            if (crossed) {
                var lo = t0
                var hi = t1
                var aLo = a0
                repeat(10) {
                    val mid = (lo + hi) / 2L
                    val aMid = altitudeFn(mid) - thresholdDeg
                    val inLower = if (rising) (aLo < 0.0 && aMid >= 0.0) else (aLo > 0.0 && aMid <= 0.0)
                    if (inLower) {
                        hi = mid
                    } else {
                        lo = mid
                        aLo = aMid
                    }
                }
                return (lo + hi) / 2L
            }
            t0 = t1
            a0 = a1
        }
        return null
    }

    private fun normalizeAngleRad(rad: Double): Double {
        val twoPi = 2.0 * PI
        return ((rad % twoPi) + twoPi) % twoPi
    }

    data class SolarStatus(
        val isSunUp: Boolean,
        val altitudeDeg: Double,
        val nextEventLabel: String?,
        val nextEventEpochSec: Long?,
    )

    data class MoonStatus(
        val isMoonUp: Boolean,
        val nextEventIsSet: Boolean,
        val nextEventEpochSec: Long?,
    )

    data class SolarChartWindow(
        val startEpochSec: Long,
        val endEpochSec: Long,
        val tickEpochs: List<Long>,
    )

    /**
     * Computes the live solar elevation, whether the sun is above the horizon, and the next
     * intuitive solar milestone (e.g. Golden hour, Sunset, Blue hour, Full dark, Sunrise).
     */
    fun computeSolarStatus(
        nowEpochSec: Long,
        today: SunMoonData,
        tomorrow: SunMoonData? = null,
        latitude: Double? = null,
        longitude: Double? = null,
    ): SolarStatus {
        val altDeg = if ((latitude != null) && (longitude != null) && latitude.isFinite() && longitude.isFinite()) {
            solarAltitudeDeg(nowEpochSec, latitude, longitude)
        } else {
            if (nowEpochSec in today.sunriseEpochSec..today.sunsetEpochSec) 15.0 else -15.0
        }
        val isSunUp = if (nowEpochSec in (today.sunriseEpochSec - 3600L)..(today.sunsetEpochSec + 3600L)) {
            nowEpochSec in today.sunriseEpochSec..today.sunsetEpochSec
        } else {
            altDeg >= SUN_HORIZON_DEG
        }

        val astroDawn = today.astronomicalDawnEpochSec
        val morningBlueStart = today.morningBlueHourStartEpochSec ?: today.nauticalDawnEpochSec
        val morningGoldenStart = today.morningGoldenHourStartEpochSec ?: today.civilDawnEpochSec
        val eveningGoldenStart = today.eveningGoldenHourStartEpochSec
        val eveningBlueStart = today.eveningGoldenHourEndEpochSec ?: today.civilDuskEpochSec
        val fullDark = today.astronomicalDuskEpochSec

        val (label, epoch) = when {
            // Before morning astronomical dawn -> count down to today's Sunrise
            (astroDawn != null) && (nowEpochSec < astroDawn) ->
                "Sunrise" to today.sunriseEpochSec
            // Between astro dawn and morning blue hour
            (morningBlueStart != null) && (nowEpochSec < morningBlueStart) ->
                "Blue hour" to morningBlueStart
            // In morning blue hour -> count down to Golden hour
            (morningGoldenStart != null) && (nowEpochSec < morningGoldenStart) ->
                "Golden hour" to morningGoldenStart
            // Before sunrise -> count down to Sunrise
            nowEpochSec < today.sunriseEpochSec ->
                "Sunrise" to today.sunriseEpochSec
            // Daytime before evening golden hour -> count down to Golden hour
            (eveningGoldenStart != null) && (nowEpochSec < eveningGoldenStart) ->
                "Golden hour" to eveningGoldenStart
            // In evening golden hour before sunset -> count down to Sunset
            nowEpochSec < today.sunsetEpochSec ->
                "Sunset" to today.sunsetEpochSec
            // Post-sunset golden hour -> count down to Blue hour
            (eveningBlueStart != null) && (nowEpochSec < eveningBlueStart) ->
                "Blue hour" to eveningBlueStart
            // Evening blue/twilight -> count down to Full dark
            (fullDark != null) && (nowEpochSec < fullDark) ->
                "Full dark" to fullDark
            // Full night after astronomical dusk -> count down to tomorrow's Sunrise
            tomorrow != null ->
                "Sunrise" to tomorrow.sunriseEpochSec
            else ->
                null to null
        }

        return SolarStatus(
            isSunUp = isSunUp,
            altitudeDeg = altDeg,
            nextEventLabel = label,
            nextEventEpochSec = epoch?.takeIf { it > nowEpochSec },
        )
    }

    /**
     * Computes whether the moon is currently above the horizon and the next upcoming moonrise or
     * moonset within the next 26 hours.
     */
    fun computeMoonStatus(
        nowEpochSec: Long,
        latitude: Double,
        longitude: Double,
    ): MoonStatus {
        val moonFn: (Long) -> Double = { t -> moonAltitudeDeg(t, latitude, longitude) }
        val isUp = moonFn(nowEpochSec) >= MOON_HORIZON_DEG
        val nextEvent = findCrossing(
            startEpochSec = nowEpochSec,
            endEpochSec = nowEpochSec + 26 * 3600L,
            thresholdDeg = MOON_HORIZON_DEG,
            rising = !isUp,
            altitudeFn = moonFn,
        )
        return MoonStatus(
            isMoonUp = isUp,
            nextEventIsSet = isUp,
            nextEventEpochSec = nextEvent,
        )
    }

    /**
     * Computes a clean daylight+twilight chart time window centered around solar noon with 5
     * evenly-spaced round-hour X-axis tick marks (e.g., 06:00, 09:00, 12:00, 15:00, 18:00).
     */
    fun computeSolarChartWindow(
        sunMoon: SunMoonData,
        timezoneId: String,
    ): SolarChartWindow {
        val zone = runCatching { ZoneId.of(timezoneId) }.getOrDefault(ZoneId.of("UTC"))
        val noonZdt = Instant.ofEpochSecond(sunMoon.solarNoonEpochSec).atZone(zone)
        val localDate = noonZdt.toLocalDate()
        val dayStart = localDate.atStartOfDay(zone).toEpochSecond()
        val dayEnd = localDate.plusDays(1).atStartOfDay(zone).toEpochSecond()

        val earliestEvent = minOf(
            sunMoon.astronomicalDawnEpochSec ?: (sunMoon.sunriseEpochSec - 2 * 3600L),
            sunMoon.sunriseEpochSec - 90 * 60L,
        ).coerceAtLeast(dayStart)
        val latestEvent = maxOf(
            sunMoon.astronomicalDuskEpochSec ?: (sunMoon.sunsetEpochSec + 2 * 3600L),
            sunMoon.sunsetEpochSec + 90 * 60L,
        ).coerceAtMost(dayEnd)

        val coreSpanHours = ((latestEvent - earliestEvent).toDouble() / 3600.0).coerceIn(8.0, 24.0)
        // Pick a clean whole-hour tick spacing for 5 labels (4 intervals)
        val tickStepHours = when {
            coreSpanHours <= 13.5 -> 3
            coreSpanHours <= 17.5 -> 4
            coreSpanHours <= 21.5 -> 5
            else -> 6
        }
        val tickSpanHours = tickStepHours * 4
        val noonHourRounded = ((sunMoon.solarNoonEpochSec - dayStart + 1800L) / 3600L).toInt().coerceIn(0, 23)
        val firstTickHour = (noonHourRounded - (tickSpanHours / 2)).coerceIn(0, (24 - tickSpanHours).coerceAtLeast(0))

        val ticks = (0..4).map { idx ->
            val h = firstTickHour + idx * tickStepHours
            if (h >= 24) {
                dayEnd
            } else {
                localDate.atTime(h, 0).atZone(zone).toEpochSecond()
            }
        }
        // Subtle ~1h breathing margin on either side of the outer ticks so twilight curves fit cleanly
        val marginSec = (tickStepHours * 3600L) / 3L
        val startEpoch = (ticks.first() - marginSec).coerceAtLeast(dayStart)
        val endEpoch = (ticks.last() + marginSec).coerceAtMost(dayEnd)

        return SolarChartWindow(
            startEpochSec = startEpoch,
            endEpochSec = endEpoch.coerceAtLeast(startEpoch + 3600L),
            tickEpochs = ticks,
        )
    }

    fun buildSunMoonData(
        nowEpochSec: Long,
        sunriseEpochSec: Long?,
        sunsetEpochSec: Long?,
        daylightDurationSec: Long?,
        tomorrowDaylightDurationSec: Long?,
        latitude: Double? = null,
        longitude: Double? = null,
        timezoneId: String = "UTC",
    ): SunMoonData? {
        if (sunriseEpochSec == null || sunsetEpochSec == null || sunsetEpochSec <= sunriseEpochSec) {
            return null
        }
        val daylight = daylightDurationSec ?: (sunsetEpochSec - sunriseEpochSec)
        val solarNoon = sunriseEpochSec + (sunsetEpochSec - sunriseEpochSec) / 2L
        val phase = moonPhaseFraction(nowEpochSec)
        val delta = tomorrowDaylightDurationSec?.let { it - daylight }
        val (nextPhaseName, nextPhaseEpoch) = nextMajorMoonPhase(nowEpochSec)

        var astroDawn: Long? = null
        var nauticalDawn: Long? = null
        var morningBlueStart: Long? = null
        var civilDawn: Long? = null
        var morningGoldenStart: Long? = null
        var morningGoldenEnd: Long? = null
        var eveningGoldenStart: Long? = null
        var eveningGoldenEnd: Long? = null
        var civilDusk: Long? = null
        var eveningBlueEnd: Long? = null
        var nauticalDusk: Long? = null
        var astroDusk: Long? = null
        var moonrise: Long? = null
        var moonset: Long? = null

        if ((latitude != null) && (longitude != null) && latitude.isFinite() && longitude.isFinite()) {
            val zone = runCatching { ZoneId.of(timezoneId) }.getOrDefault(ZoneId.of("UTC"))
            val localDate = Instant.ofEpochSecond(sunriseEpochSec).atZone(zone).toLocalDate()
            val dayStart = localDate.atStartOfDay(zone).toEpochSecond()
            val dayEnd = localDate.plusDays(1).atStartOfDay(zone).toEpochSecond()

            val sunFn: (Long) -> Double = { t -> solarAltitudeDeg(t, latitude, longitude) }
            // Search around solar noon so midnight crossings in high-latitude summers are handled cleanly
            val morningWindowStart = solarNoon - 12 * 3600L
            val eveningWindowEnd = solarNoon + 12 * 3600L

            astroDawn = findCrossing(morningWindowStart, solarNoon, -18.0, rising = true, sunFn)
            nauticalDawn = findCrossing(morningWindowStart, solarNoon, -12.0, rising = true, sunFn)
            morningBlueStart = findCrossing(morningWindowStart, solarNoon, -8.0, rising = true, sunFn)
            civilDawn = findCrossing(morningWindowStart, solarNoon, -6.0, rising = true, sunFn)
            morningGoldenStart = findCrossing(morningWindowStart, solarNoon, -4.0, rising = true, sunFn)
            morningGoldenEnd = findCrossing(sunriseEpochSec, solarNoon, 6.0, rising = true, sunFn)
            eveningGoldenStart = findCrossing(solarNoon, sunsetEpochSec, 6.0, rising = false, sunFn)
            eveningGoldenEnd = findCrossing(solarNoon, eveningWindowEnd, -4.0, rising = false, sunFn)
            civilDusk = findCrossing(sunsetEpochSec, eveningWindowEnd, -6.0, rising = false, sunFn)
            eveningBlueEnd = findCrossing(sunsetEpochSec, eveningWindowEnd, -8.0, rising = false, sunFn)
            nauticalDusk = findCrossing(sunsetEpochSec, eveningWindowEnd, -12.0, rising = false, sunFn)
            astroDusk = findCrossing(sunsetEpochSec, eveningWindowEnd, -18.0, rising = false, sunFn)

            // Lunar horizon crossing (-0.833° refraction + semi-diameter; parallax is included in computeMoonPosition)
            val moonFn: (Long) -> Double = { t -> moonAltitudeDeg(t, latitude, longitude) }
            moonrise = findCrossing(dayStart, dayEnd, MOON_HORIZON_DEG, rising = true, moonFn)
            moonset = findCrossing(dayStart, dayEnd, MOON_HORIZON_DEG, rising = false, moonFn)
        }

        return SunMoonData(
            sunriseEpochSec = sunriseEpochSec,
            sunsetEpochSec = sunsetEpochSec,
            solarNoonEpochSec = solarNoon,
            daylightDurationSec = daylight,
            daylightDeltaFromYesterdaySec = delta,
            astronomicalDawnEpochSec = astroDawn,
            nauticalDawnEpochSec = nauticalDawn,
            morningBlueHourStartEpochSec = morningBlueStart,
            civilDawnEpochSec = civilDawn,
            morningGoldenHourStartEpochSec = morningGoldenStart,
            morningGoldenHourEndEpochSec = morningGoldenEnd,
            eveningGoldenHourStartEpochSec = eveningGoldenStart,
            eveningGoldenHourEndEpochSec = eveningGoldenEnd,
            civilDuskEpochSec = civilDusk,
            eveningBlueHourEndEpochSec = eveningBlueEnd,
            nauticalDuskEpochSec = nauticalDusk,
            astronomicalDuskEpochSec = astroDusk,
            moonPhaseFraction = phase,
            moonIlluminationPercent = moonIlluminationPercent(phase),
            moonPhaseName = moonPhaseName(phase),
            moonriseEpochSec = moonrise,
            moonsetEpochSec = moonset,
            nextMajorMoonPhaseName = nextPhaseName,
            nextMajorMoonPhaseEpochSec = nextPhaseEpoch,
        )
    }

    enum class SeasonalEventType {
        MARCH_EQUINOX,
        JUNE_SOLSTICE,
        SEPTEMBER_EQUINOX,
        DECEMBER_SOLSTICE,
    }

    data class SeasonalEvent(
        val type: SeasonalEventType,
        val epochSec: Long,
    )

    private data class SeasonalPeriodicTerm(
        val a: Double,
        val bDeg: Double,
        val cDegPerCentury: Double,
    )

    // Jean Meeus, Astronomical Algorithms (2nd ed.), Chapter 27, Table 27.C (24 periodic terms)
    private val SEASONAL_PERIODIC_TERMS = listOf(
        SeasonalPeriodicTerm(485.0, 324.96, 1_934.136),
        SeasonalPeriodicTerm(203.0, 337.23, 32_964.467),
        SeasonalPeriodicTerm(199.0, 342.08, 20.186),
        SeasonalPeriodicTerm(182.0, 27.85, 445_267.112),
        SeasonalPeriodicTerm(156.0, 73.14, 45_036.886),
        SeasonalPeriodicTerm(136.0, 171.52, 22_518.443),
        SeasonalPeriodicTerm(77.0, 222.54, 65_928.934),
        SeasonalPeriodicTerm(74.0, 296.72, 3_034.906),
        SeasonalPeriodicTerm(70.0, 243.58, 9_037.513),
        SeasonalPeriodicTerm(58.0, 119.81, 33_718.147),
        SeasonalPeriodicTerm(52.0, 297.17, 150.678),
        SeasonalPeriodicTerm(50.0, 21.02, 2_281.226),
        SeasonalPeriodicTerm(45.0, 247.54, 29_929.562),
        SeasonalPeriodicTerm(44.0, 325.15, 31_555.956),
        SeasonalPeriodicTerm(29.0, 60.93, 4_443.417),
        SeasonalPeriodicTerm(18.0, 155.12, 67_555.328),
        SeasonalPeriodicTerm(17.0, 288.79, 4_562.452),
        SeasonalPeriodicTerm(16.0, 198.04, 62_894.029),
        SeasonalPeriodicTerm(14.0, 199.76, 31_436.921),
        SeasonalPeriodicTerm(12.0, 95.39, 14_577.848),
        SeasonalPeriodicTerm(12.0, 287.11, 31_931.756),
        SeasonalPeriodicTerm(12.0, 320.81, 34_777.259),
        SeasonalPeriodicTerm(9.0, 227.73, 1_222.114),
        SeasonalPeriodicTerm(8.0, 15.45, 16_859.074),
    )

    /**
     * Approximate Delta-T (TT - UT) in seconds using NASA/Espenak-Meeus polynomials.
     */
    private fun approximateDeltaTSeconds(year: Int): Double {
        val y = year.toDouble()
        return when (year) {
            in 2005..2050 -> {
                val t = y - 2000.0
                62.92 + 0.32217 * t + 0.005589 * t * t
            }
            in 1986..2004 -> {
                val t = y - 2000.0
                63.86 + 0.3345 * t - 0.060374 * t * t +
                    0.0017275 * t * t * t + 0.000651814 * t * t * t * t +
                    0.00002373599 * t * t * t * t * t
            }
            in 2051..2150 -> {
                val u = (y - 1820.0) / 100.0
                -20.0 + 32.0 * u * u - 0.5628 * (2150.0 - y)
            }
            else -> {
                val u = (y - 1820.0) / 100.0
                -20.0 + 32.0 * u * u
            }
        }
    }

    /**
     * Computes the UTC epoch second of an equinox or solstice in [year] via Meeus Ch. 27
     * (Table 27.B + Table 27.C periodic corrections, accurate to < 1 minute for 1951–2050).
     */
    fun seasonalEventEpochSec(year: Int, type: SeasonalEventType): Long {
        val safeYear = year.coerceIn(1, 10_000)
        val y = (safeYear - 2000.0) / 1000.0
        val y2 = y * y
        val y3 = y2 * y
        val y4 = y2 * y2

        val jde0 = when (type) {
            SeasonalEventType.MARCH_EQUINOX ->
                2_451_623.80984 + 365_242.37404 * y + 0.05169 * y2 - 0.00411 * y3 - 0.00057 * y4
            SeasonalEventType.JUNE_SOLSTICE ->
                2_451_716.56767 + 365_241.62603 * y + 0.00325 * y2 + 0.00888 * y3 - 0.00030 * y4
            SeasonalEventType.SEPTEMBER_EQUINOX ->
                2_451_810.21715 + 365_242.01767 * y - 0.11575 * y2 + 0.00337 * y3 + 0.00078 * y4
            SeasonalEventType.DECEMBER_SOLSTICE ->
                2_451_900.05952 + 365_242.74049 * y - 0.06223 * y2 - 0.00823 * y3 + 0.00032 * y4
        }

        val t = (jde0 - 2_451_545.0) / 36_525.0
        val wRad = (35_999.373 * t - 2.47) * DEG_TO_RAD
        val deltaLambda = 1.0 + 0.0334 * cos(wRad) + 0.0007 * cos(2.0 * wRad)

        val periodicSum = SEASONAL_PERIODIC_TERMS.sumOf { term ->
            term.a * cos((term.bDeg + term.cDegPerCentury * t) * DEG_TO_RAD)
        }

        val jde = jde0 + (0.00001 * periodicSum) / deltaLambda
        val deltaTSec = approximateDeltaTSeconds(safeYear)
        return J2000_EPOCH_SEC + ((jde - 2_451_545.0) * 86_400.0 - deltaTSec).roundToLong()
    }

    /**
     * Returns all four equinoxes and solstices for [year] in chronological order.
     */
    fun seasonalEventsForYear(year: Int): List<SeasonalEvent> =
        SeasonalEventType.entries.map { type ->
            SeasonalEvent(type = type, epochSec = seasonalEventEpochSec(year, type))
        }

    /**
     * Returns the next 4 upcoming equinoxes and solstices (one of each) on or after
     * [referenceDate] in [timezoneId], in chronological order. Keeping events whose local
     * calendar date matches [referenceDate] ensures an equinox or solstice remains listed
     * as "Today" for the full local day even after its exact UTC instant has passed.
     */
    fun upcomingSeasonalEvents(
        referenceDate: LocalDate,
        timezoneId: String,
    ): List<SeasonalEvent> {
        val zone = runCatching { ZoneId.of(timezoneId) }.getOrDefault(ZoneId.of("UTC"))
        val candidates = seasonalEventsForYear(referenceDate.year) + seasonalEventsForYear(referenceDate.year + 1)
        return candidates
            .asSequence()
            .filter { event ->
                val eventDate = Instant.ofEpochSecond(event.epochSec).atZone(zone).toLocalDate()
                !eventDate.isBefore(referenceDate)
            }
            .take(4)
            .toList()
    }

    /**
     * Convenience overload computing [upcomingSeasonalEvents] from a UTC epoch second.
     */
    fun upcomingSeasonalEvents(
        referenceEpochSec: Long,
        timezoneId: String,
    ): List<SeasonalEvent> {
        val zone = runCatching { ZoneId.of(timezoneId) }.getOrDefault(ZoneId.of("UTC"))
        val refDate = Instant.ofEpochSecond(referenceEpochSec).atZone(zone).toLocalDate()
        return upcomingSeasonalEvents(refDate, timezoneId)
    }

    /**
     * Hemisphere-aware display name for an equinox or solstice.
     */
    fun seasonalEventDisplayName(
        type: SeasonalEventType,
        southernHemisphere: Boolean,
    ): String = when (type) {
        SeasonalEventType.MARCH_EQUINOX -> if (southernHemisphere) "Autumn equinox" else "Spring equinox"
        SeasonalEventType.JUNE_SOLSTICE -> if (southernHemisphere) "Winter solstice" else "Summer solstice"
        SeasonalEventType.SEPTEMBER_EQUINOX -> if (southernHemisphere) "Spring equinox" else "Autumn equinox"
        SeasonalEventType.DECEMBER_SOLSTICE -> if (southernHemisphere) "Summer solstice" else "Winter solstice"
    }

    private const val EARTH_MEAN_RADIUS_KM = 6_371.0
    private const val SUN_HORIZON_DEG = -0.833
    private const val MOON_HORIZON_DEG = -0.833
}
