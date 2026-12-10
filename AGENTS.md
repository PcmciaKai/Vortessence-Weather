# Project Notes

## Planned Replacement: Radar Basemap (Before December 2029)

As of December 2026, the radar screen intentionally keeps Esri ArcGIS Online's legacy unauthenticated raster canvas layers (`World_Light_Gray_Base`, `World_Light_Gray_Reference`, `World_Dark_Gray_Base`, and `World_Dark_Gray_Reference`).

### Why this must be replaced
- These four global legacy raster canvas services are in Esri **Mature Support** (no longer updated) and are scheduled to **retire in December 2029** (Phase 2 of Esri's legacy raster basemap sunset; December 31, 2029 for `World_Light_Gray_Base` and `World_Light_Gray_Reference`).
- They are proprietary tiles governed by Esri's terms rather than open basemaps, so they should be replaced well ahead of retirement (or sooner if access or terms change).

### Why Esri was kept in December 2026
- **No APK size penalty:** The app renders 256×256 raster tiles directly in its pure-Kotlin Compose renderer (`RadarMapCanvas`).
- **Keyless muted raster alternatives were limited:**
  - CARTO (`basemaps.cartocdn.com`) stopped serving keyless raster tiles in September 2026 (API key required; unsuitable to commit in a public GPL repository).
  - OpenStreetMap standard raster tiles are visually noisy behind precipitation overlays and lack a native muted light/dark pair and separate top label layer.
- **Open vector tiles existed, at a size cost:** OpenFreeMap (`tiles.openfreemap.org`, e.g. `positron` and `dark`) with MapLibre Native Android (`org.maplibre.gl:android-sdk` / `android-sdk-opengl`) worked without API keys and closely matched the visual style, but added roughly 10–13.5 MB per ABI (~3.5–4.5 MB compressed download) to the APK via `libmaplibre.so` (and required ABI splits for APK builds to avoid ~40–55 MB uncompressed universal APKs).

### What to do when revisiting
Before implementing a replacement, **re-evaluate the ecosystem** — look for a leaner, fully FOSS renderer or an open, keyless muted light/dark raster provider (ideally with a separate label overlay or clean dark styling) compatible with GPLv3, no embedded proprietary API keys, and no Google Play Services. If MapLibre Native + OpenFreeMap (or another OpenMapTiles/Shortbread vector provider) is still the best option, stick to a single graphics backend and configure per-ABI splits for APK builds (GitHub Releases / F-Droid) alongside AAB delivery for Google Play; also consider exposing a user-configurable style URL.

### Files to update during migration
- `app/src/main/java/com/vortessence/weather/data/radar/RainViewerRadarClient.kt` — `basemapTileUrl` and `labelsTileUrl`
- `app/src/main/java/com/vortessence/weather/ui/radar/RadarMapCanvas.kt` — tile rendering and seamless ocean fallback backdrop colors
- `app/src/main/java/com/vortessence/weather/ui/radar/RadarScreen.kt` and `app/src/main/java/com/vortessence/weather/ui/radar/RadarPreviewCard.kt` — callers of `RadarMapCanvas` (primarily relevant if migrating away from Compose Canvas raster rendering, e.g., to a vector map view/snapshotter)
- `app/src/main/java/com/vortessence/weather/ui/settings/AttributionsAndLicenses.kt` — `AttributionNotices.ESRI_ATTRIBUTION`, `AttributionNotices.RADAR_ATTRIBUTION`, the `Esri ArcGIS Online Basemaps` entry in `DataSourcesSheet`, plus any new bundled library licenses/notices
- `app/src/test/java/com/vortessence/weather/data/radar/RadarMathAndParsingTest.kt` — `basemapAndLabelsTileUrls_useKeylessEsriGrayCanvasWithZYXOrder`
- `README.md` — `Features` radar bullet and `Data Sources` radar basemap entry
- Remove or update this section once the migration is complete.
