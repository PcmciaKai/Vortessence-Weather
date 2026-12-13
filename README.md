[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)
[![Platform](https://img.shields.io/badge/Platform-Android-green.svg)](https://developer.android.com)
[![Ko-fi](https://img.shields.io/badge/Ko--fi-Support%20me-FF5E5B?logo=ko-fi&logoColor=white)](https://ko-fi.com/pcmciakai)

A free and open-source weather app for Android that blends global physics, AI, and regional meteorological models into a single ensemble forecast — with uncertainty ranges, animated rain radar, severe weather alerts, air quality and pollen tracking, and Material 3 Expressive home screen widgets.

## Features
- **Multi-model weighted ensemble:** Combines up to 16 forecast sources (14 enabled by default) across global physics models (ECMWF IFS HRES 9 km, UK Met Office, DWD ICON, NOAA GFS, Canada GEM, Météo-France AROME/ARPEGE), AI models (ECMWF AIFS, optional NOAA AIGFS), and auto-filtered regional/national services (DWD MOSMIX via Bright Sky with live station observations, MeteoSwiss ICON-CH, KNMI HARMONIE-AROME, MET Norway MEPS, SMHI SNOW1g, NOAA/NWS NDFD, JMA MSM), plus an optional Open-Meteo Best Match fallback
- **Lineage balancing & uncertainty bands:** Adjustable per-provider weights with optional lineage balancing so related models do not double-count, paired with weighted-median values, selectable variation bands (min–max range or ±1σ standard deviation), and hierarchical 3-tier weather condition consensus
- **Interactive hourly & multi-day graphs:** Swipeable 24-hour and 48-hour charts (Temperature, Precipitation, Wind, UV, and Pressure) and up to 10-day daily forecast charts (Temperature, Precipitation, Wind, and UV) with ensemble spread overlays and haptic scrubbing
- **Current conditions, sun & moon:** At-a-glance humidity, UV index, wind speed/direction, and sea-level pressure with trend indicator, expandable to dew point, visibility, wind gusts, and cloud cover — plus a daylight arc, twilight phases, golden hour, and moon phases for today and tomorrow
- **Animated rain radar:** Interactive precipitation radar powered by RainViewer over switchable light and dark Esri Gray Canvas basemaps, showing the past 2 hours of observed radar (and forecast frames when available) with zoom, pan, recenter, and timeline playback controls
- **Official weather warnings:** Automatic location-based severe weather alerts (with manual source override or off toggle) from DWD via Bright Sky (Germany), NOAA/NWS (United States), and MeteoAlarm (Europe)
- **Air quality & pollen tracking:** European and US AQI ratings with 24-hour trends and pollutant details (PM2.5, PM10, NO₂, O₃, SO₂, CO), plus European CAMS pollen forecasts across 6 species (Alder, Birch, Olive, Grass, Mugwort, Ragweed) with optional per-species allergy sensitivity scaling (Mild, Moderate, Severe)
- **Customizable layout & units:** Drag-and-drop or arrow-button reordering and visibility toggles for forecast panels (skipping air quality, pollen, or warning requests when hidden), plus configurable units for temperature (`°C`, `°F`, `K`), wind (`km/h`, `m/s`, `mph`, `kn`), precipitation (`mm`, `in`), pressure (`hPa`, `mbar`, `inHg`, `mmHg`), visibility (`km`, `mi`), AQI scale, and clock format (system, 12-hour, 24-hour)
- **Saved places & coarse location:** Worldwide city search and temporary preview via Open-Meteo Geocoding, pinned fixed home place, or optional city-level current location using Android's native `LocationManager`
- **Material 3 Expressive widgets:** Two Jetpack Glance home screen widgets — *Weather Expressive* (7 customizable shapes: Rounded Square, Circle, Cookie, Clover, Soft Burst, Pill, and Soft Gem) and a freely resizable diagonal *Weather Pill* — with per-widget place selection, scaling, light/dark override, and 5 surface styles (Tinted, Solid, Accent, Weather Sky, and Transparent)
- **Offline cache & background sync:** Local SQLite snapshot cache with stale-while-revalidate loading for quick startup and offline fallback, alongside optional hourly background refresh via WorkManager
- **Adaptive UI & visual polish:** Animated stylized sky backgrounds with a reduced-motion setting, Material 3 Expressive dynamic theming, and responsive layouts with hover tooltips, pointer icons, and hardware keyboard shortcuts for tablets, foldables, and desktop windows

No ads, no tracking, no accounts required, and no Google Play Services.

## Data Sources
The app retrieves weather, map, and alert data at runtime from third-party public endpoints. **The GPLv3 license below applies only to this repository's source code** — each external data source and hosted API remains subject to its own license and terms of use (including non-commercial limits noted below; if you redistribute a commercial version, swap endpoints or obtain appropriate commercial/authenticated access):

- **Forecasts, air quality, pollen & geocoding:** [Open-Meteo](https://open-meteo.com/) ([CC BY 4.0](https://creativecommons.org/licenses/by/4.0/); data combined/processed across upstream services including ECMWF, UK Met Office, DWD, NOAA, ECCC, Météo-France, MeteoSwiss, KNMI, JMA, Copernicus CAMS, and GeoNames — free hosted tier is for non-commercial use only; upstream licenses such as UK Met Office CC BY-SA may apply)
- **Nordic & Arctic forecasts:** Based on data from [MET Norway](https://api.met.no/) (NLOD 2.0 / CC BY 4.0) and [SMHI](https://opendata.smhi.se/) (CC BY 4.0 SE)
- **Germany & Central Europe forecasts & alerts:** [Bright Sky](https://brightsky.dev/) (MIT), serving Deutscher Wetterdienst ([DWD](https://www.dwd.de/)) open data (GeoNutzV / CC BY 4.0; blended in ensemble mode)
- **United States forecasts & alerts:** [NOAA / National Weather Service](https://www.weather.gov/) (public domain)
- **European weather warnings:** EUMETNET – [MeteoAlarm](https://www.meteoalarm.org/) (CC BY 4.0 equivalent with additional redistribution terms). *Time delays between this app and www.meteoalarm.org are possible. For the most up-to-date awareness information as published by the participating National Meteorological and Hydrological Services, please refer to www.meteoalarm.org.*
- **Rain radar overlay:** [RainViewer](https://www.rainviewer.com/) Weather Maps API (free public tier is for personal, educational, and small-scale non-commercial use)
- **Radar basemap:** Powered by Esri (`Sources: Esri, HERE, Garmin, © OpenStreetMap contributors, and the GIS User Community` — governed by Esri's terms of use; legacy unauthenticated [ArcGIS Online](https://www.arcgis.com/) canvas tiles, scheduled for retirement in December 2029 and planned to be replaced with an open basemap — see [AGENTS.md](AGENTS.md))

## Screenshots

<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.jpg" width="250"  alt="Screenshot 1"/>
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.jpg" width="250"  alt="Screenshot 2"/>
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.jpg" width="250"  alt="Screenshot 3"/>
</p>


## Requirements
- Android 11 (API 30) or newer

## Building
The project uses Gradle 9.6 with the included wrapper and is configured with the Gradle daemon JVM toolchain targeting **JDK 25** (`gradle/gradle-daemon-jvm.properties`), targeting Android compile/target SDK 37.

```sh
# Debug build
./gradlew assembleDebug

# Release build (unsigned)
./gradlew assembleRelease

# Run unit tests and checks
./gradlew check
```

The APK is written to `app/build/outputs/apk/`.

## AI Disclosure
The majority of this project's source code was written with the help of AI tools. Because the code is largely AI-generated, it builds on the collective work of countless developers who share their knowledge openly — and it should give back in the same way. For this reason, this project is and must always remain open source.

## License
Copyright (C) 2026 PcmciaKai

This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.

This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See [LICENSE](LICENSE) for details.
