package com.vortessence.weather.core.storage

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.core.database.sqlite.transaction
import com.vortessence.weather.core.model.WeatherPlace
import com.vortessence.weather.core.model.WeatherSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

class WeatherDatabase(
    context: Context,
    private val json: Json,
) : SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    private val placesRevision = MutableStateFlow(0L)

    init {
        setWriteAheadLoggingEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_PLACES (
                id TEXT PRIMARY KEY NOT NULL,
                name TEXT NOT NULL,
                admin_region TEXT,
                country TEXT,
                country_code TEXT,
                latitude REAL NOT NULL,
                longitude REAL NOT NULL,
                timezone_id TEXT NOT NULL,
                is_current_location INTEGER NOT NULL DEFAULT 0,
                is_fixed_primary INTEGER NOT NULL DEFAULT 0,
                sort_order INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent(),
        )

        db.execSQL(
            """
            CREATE TABLE $TABLE_CACHE (
                cache_key TEXT PRIMARY KEY NOT NULL,
                place_id TEXT NOT NULL,
                payload_json TEXT NOT NULL,
                fetched_at_epoch_sec INTEGER NOT NULL,
                expires_at_epoch_sec INTEGER NOT NULL
            )
            """.trimIndent(),
        )

        db.execSQL(
            "CREATE INDEX idx_weather_cache_place_id ON $TABLE_CACHE(place_id)",
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Version 1 initial schema; future migrations go here cleanly.
    }

    fun observeSavedPlaces(): Flow<List<WeatherPlace>> = placesRevision
        .map { getSavedPlaces() }

    suspend fun getSavedPlaces(): List<WeatherPlace> = withContext(Dispatchers.IO) {
        val result = mutableListOf<WeatherPlace>()
        readableDatabase.query(
            TABLE_PLACES,
            null,
            null,
            null,
            null,
            null,
            "is_current_location DESC, is_fixed_primary DESC, sort_order ASC, name ASC",
        ).use { cursor ->
            val idxId = cursor.getColumnIndexOrThrow("id")
            val idxName = cursor.getColumnIndexOrThrow("name")
            val idxAdmin = cursor.getColumnIndexOrThrow("admin_region")
            val idxCountry = cursor.getColumnIndexOrThrow("country")
            val idxCountryCode = cursor.getColumnIndexOrThrow("country_code")
            val idxLat = cursor.getColumnIndexOrThrow("latitude")
            val idxLon = cursor.getColumnIndexOrThrow("longitude")
            val idxTz = cursor.getColumnIndexOrThrow("timezone_id")
            val idxCurrent = cursor.getColumnIndexOrThrow("is_current_location")
            val idxFixed = cursor.getColumnIndexOrThrow("is_fixed_primary")
            val idxOrder = cursor.getColumnIndexOrThrow("sort_order")

            while (cursor.moveToNext()) {
                result += WeatherPlace(
                    id = cursor.getString(idxId),
                    name = cursor.getString(idxName),
                    adminRegion = if (cursor.isNull(idxAdmin)) null else cursor.getString(idxAdmin),
                    country = if (cursor.isNull(idxCountry)) null else cursor.getString(idxCountry),
                    countryCode = if (cursor.isNull(idxCountryCode)) null else cursor.getString(idxCountryCode),
                    latitude = cursor.getDouble(idxLat),
                    longitude = cursor.getDouble(idxLon),
                    timezoneId = cursor.getString(idxTz),
                    isCurrentLocation = cursor.getInt(idxCurrent) != 0,
                    isFixedPrimary = cursor.getInt(idxFixed) != 0,
                    sortOrder = cursor.getInt(idxOrder),
                )
            }
        }
        result
    }

    suspend fun upsertPlace(place: WeatherPlace) = withContext(Dispatchers.IO) {
        writableDatabase.transaction(exclusive = false) {
            if (place.isFixedPrimary) {
                clearFixedPrimaryFlag(this)
            }
            val values = ContentValues().apply {
                put("id", place.id)
                put("name", place.name)
                put("admin_region", place.adminRegion)
                put("country", place.country)
                put("country_code", place.countryCode)
                put("latitude", place.latitude)
                put("longitude", place.longitude)
                put("timezone_id", place.timezoneId)
                put("is_current_location", if (place.isCurrentLocation) 1 else 0)
                put("is_fixed_primary", if (place.isFixedPrimary) 1 else 0)
                put("sort_order", place.sortOrder)
            }
            insertWithOnConflict(TABLE_PLACES, null, values, SQLiteDatabase.CONFLICT_REPLACE)
        }
        placesRevision.update { it + 1L }
    }

    suspend fun setFixedPrimaryPlace(placeId: String) = withContext(Dispatchers.IO) {
        writableDatabase.transaction(exclusive = false) {
            clearFixedPrimaryFlag(this)
            val values = ContentValues().apply { put("is_fixed_primary", 1) }
            update(TABLE_PLACES, values, "id = ?", arrayOf(placeId))
        }
        placesRevision.update { it + 1L }
    }

    suspend fun deletePlace(placeId: String) = withContext(Dispatchers.IO) {
        writableDatabase.transaction(exclusive = false) {
            delete(TABLE_PLACES, "id = ?", arrayOf(placeId))
            delete(TABLE_CACHE, "place_id = ?", arrayOf(placeId))
        }
        placesRevision.update { it + 1L }
    }

    suspend fun saveSnapshot(
        cacheKey: String,
        snapshot: WeatherSnapshot,
        ttlSeconds: Long = DEFAULT_CACHE_TTL_SEC,
    ) = withContext(Dispatchers.IO) {
        val payload = json.encodeToString(snapshot)
        val values = ContentValues().apply {
            put("cache_key", cacheKey)
            put("place_id", snapshot.placeId)
            put("payload_json", payload)
            put("fetched_at_epoch_sec", snapshot.fetchedAtEpochSec)
            put("expires_at_epoch_sec", snapshot.fetchedAtEpochSec + ttlSeconds)
        }
        writableDatabase.insertWithOnConflict(
            TABLE_CACHE,
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    suspend fun getSnapshot(cacheKey: String): CachedSnapshot? = withContext(Dispatchers.IO) {
        readableDatabase.query(
            TABLE_CACHE,
            arrayOf("payload_json", "fetched_at_epoch_sec", "expires_at_epoch_sec"),
            "cache_key = ?",
            arrayOf(cacheKey),
            null,
            null,
            null,
        ).use { cursor ->
            if (!cursor.moveToFirst()) return@withContext null
            val raw = cursor.getString(0)
            val fetchedAt = cursor.getLong(1)
            val expiresAt = cursor.getLong(2)
            val snapshot = runCatching { json.decodeFromString<WeatherSnapshot>(raw) }.getOrNull()
                ?: return@withContext null
            CachedSnapshot(
                snapshot = snapshot,
                fetchedAtEpochSec = fetchedAt,
                expiresAtEpochSec = expiresAt,
            )
        }
    }

    /**
     * Last-resort offline fallback returning the newest cached snapshot for [placeId]
     * regardless of provider-weight cache key changes.
     */
    suspend fun getLatestSnapshotForPlace(placeId: String): CachedSnapshot? = withContext(Dispatchers.IO) {
        readableDatabase.query(
            TABLE_CACHE,
            arrayOf("payload_json", "fetched_at_epoch_sec", "expires_at_epoch_sec"),
            "place_id = ?",
            arrayOf(placeId),
            null,
            null,
            "fetched_at_epoch_sec DESC",
            "1",
        ).use { cursor ->
            if (!cursor.moveToFirst()) return@withContext null
            val raw = cursor.getString(0)
            val fetchedAt = cursor.getLong(1)
            val expiresAt = cursor.getLong(2)
            val snapshot = runCatching { json.decodeFromString<WeatherSnapshot>(raw) }.getOrNull()
                ?: return@withContext null
            CachedSnapshot(
                snapshot = snapshot,
                fetchedAtEpochSec = fetchedAt,
                expiresAtEpochSec = expiresAt,
            )
        }
    }

    suspend fun pruneExpiredCache(nowEpochSec: Long) = withContext(Dispatchers.IO) {
        writableDatabase.delete(
            TABLE_CACHE,
            "expires_at_epoch_sec < ?",
            arrayOf(nowEpochSec.toString()),
        )
    }

    private fun clearFixedPrimaryFlag(db: SQLiteDatabase) {
        val clear = ContentValues().apply { put("is_fixed_primary", 0) }
        db.update(TABLE_PLACES, clear, "is_fixed_primary != 0", null)
    }

    companion object {
        private const val DB_NAME = "weather.db"
        private const val DB_VERSION = 1
        private const val TABLE_PLACES = "saved_places"
        private const val TABLE_CACHE = "weather_cache"
        private const val DEFAULT_CACHE_TTL_SEC = 3600L
    }
}

data class CachedSnapshot(
    val snapshot: WeatherSnapshot,
    val fetchedAtEpochSec: Long,
    val expiresAtEpochSec: Long,
) {
    fun isExpired(nowEpochSec: Long): Boolean = nowEpochSec >= expiresAtEpochSec
}
