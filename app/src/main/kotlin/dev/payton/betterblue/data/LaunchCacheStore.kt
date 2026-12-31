package dev.payton.betterblue.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import dev.payton.betterblue.bridge.Brand
import dev.payton.betterblue.bridge.EvTripSummaryDto
import dev.payton.betterblue.bridge.Region
import dev.payton.betterblue.bridge.VehicleDto
import dev.payton.betterblue.bridge.VehicleStatusDto
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

internal val LaunchCacheJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = false
}

/**
 * Cached reverse-geocoded street address paired with the coordinates it was
 * resolved for so subsequent refreshes skip Geocoder IPC when the car has
 * not moved.
 */
@Serializable
data class CachedAddress(
    val address: String,
    val latitude: Double,
    val longitude: Double,
) {
    fun isNear(lat: Double, lng: Double, maxMeters: Double = 50.0): Boolean {
        val earthRadiusM = 6_371_000.0
        val dLat = Math.toRadians(lat - latitude)
        val dLng = Math.toRadians(lng - longitude)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(latitude)) * cos(Math.toRadians(lat)) *
            sin(dLng / 2) * sin(dLng / 2)
        val c = 2 * atan2(sqrt(a), sqrt((1.0 - a).coerceAtLeast(0.0)))
        return earthRadiusM * c <= maxMeters
    }
}

/**
 * Non-secret per-account startup cache. Secrets (Keystore ciphertext, access/
 * refresh/remember-me tokens) remain exclusively in [SessionRepository].
 */
@Serializable
data class CachedAccountSnapshot(
    val accountKey: String,
    val brand: Brand,
    val region: Region,
    val username: String,
    val staySignedIn: Boolean = true,
    val hasPersistentAuth: Boolean = false,
    val authTokenExpiresAtMs: Long? = null,
    val vehicles: List<VehicleDto> = emptyList(),
    val selectedVin: String? = null,
    val vehiclesUpdatedAtMs: Long = 0L,
    val statusesByVin: Map<String, VehicleStatusDto> = emptyMap(),
    val addressesByVin: Map<String, CachedAddress> = emptyMap(),
    val tripsByVin: Map<String, List<EvTripSummaryDto>> = emptyMap(),
    val optionalFeatures: Set<String> = emptySet(),
) {
    fun canAutoResume(nowMs: Long = System.currentTimeMillis()): Boolean =
        hasPersistentAuth || (authTokenExpiresAtMs != null && nowMs < (authTokenExpiresAtMs - TOKEN_SKEW_MS))

    fun isVehiclesFresh(
        nowMs: Long = System.currentTimeMillis(),
        ttlMs: Long = VEHICLES_REFRESH_TTL_MS,
    ): Boolean = vehicles.isNotEmpty() && vehiclesUpdatedAtMs > 0L && (nowMs - vehiclesUpdatedAtMs) < ttlMs

    companion object {
        const val TOKEN_SKEW_MS = 300_000L
        const val VEHICLES_REFRESH_TTL_MS = 6L * 60L * 60L * 1000L
    }
}

@Serializable
data class LaunchCacheSnapshot(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val activeAccountKey: String? = null,
    val knownEmptyAccounts: Boolean = false,
    val preferences: AppPreferences = AppPreferences(),
    val accounts: Map<String, CachedAccountSnapshot> = emptyMap(),
) {
    val activeAccount: CachedAccountSnapshot?
        get() = activeAccountKey?.let { accounts[it] } ?: accounts.values.firstOrNull()

    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
    }
}

/**
 * Fast startup cache for synchronous Frame-0 UI hydration.
 */
interface LaunchCacheStore {
    /**
     * Synchronously returns the cached startup snapshot if available (in-memory
     * hit if preloaded in Application.onCreate, otherwise a single fast disk read).
     */
    fun peekSync(): LaunchCacheSnapshot?

    /**
     * Warms the in-memory cache from disk; safe to call on a background thread
     * in [android.app.Application.onCreate].
     */
    fun preload(): LaunchCacheSnapshot?

    /**
     * Updates the in-memory copy immediately and persists atomically to disk.
     */
    fun save(snapshot: LaunchCacheSnapshot)

    /**
     * Clears both in-memory and persisted cache state.
     */
    fun clear()
}

/**
 * Atomic UTF-8 JSON startup cache stored under [Context.getNoBackupFilesDir].
 */
class FileLaunchCacheStore(
    private val appContext: Context,
    private val fileName: String = DEFAULT_FILE_NAME,
) : LaunchCacheStore {

    private companion object {
        const val DEFAULT_FILE_NAME = "greenlink_launch_cache_v1.json"
    }

    private val lock = Any()

    @Volatile
    private var loadedFromDisk = false

    @Volatile
    private var memoryCache: LaunchCacheSnapshot? = null

    private fun targetFile(): File {
        val dir = runCatching { appContext.noBackupFilesDir }.getOrNull() ?: appContext.filesDir
        return File(dir, fileName)
    }

    override fun peekSync(): LaunchCacheSnapshot? {
        if (loadedFromDisk) return memoryCache
        synchronized(lock) {
            if (loadedFromDisk) return memoryCache
            val file = targetFile()
            memoryCache = if (file.exists() && file.length() > 0L) {
                runCatching {
                    val decoded = LaunchCacheJson.decodeFromString<LaunchCacheSnapshot>(file.readText(Charsets.UTF_8))
                    decoded.takeIf { it.schemaVersion == LaunchCacheSnapshot.CURRENT_SCHEMA_VERSION }
                }.getOrNull()
            } else {
                null
            }
            loadedFromDisk = true
            return memoryCache
        }
    }

    override fun preload(): LaunchCacheSnapshot? = peekSync()

    override fun save(snapshot: LaunchCacheSnapshot) {
        synchronized(lock) {
            memoryCache = snapshot
            loadedFromDisk = true
            runCatching {
                val target = targetFile()
                target.parentFile?.mkdirs()
                val tmp = File(target.parentFile, "$fileName.tmp")
                val encoded = LaunchCacheJson.encodeToString(snapshot)
                tmp.writeText(encoded, Charsets.UTF_8)
                if (!tmp.renameTo(target)) {
                    target.writeText(encoded, Charsets.UTF_8)
                    tmp.delete()
                }
            }
        }
    }

    override fun clear() {
        synchronized(lock) {
            memoryCache = null
            loadedFromDisk = true
            runCatching {
                val target = targetFile()
                if (target.exists()) target.delete()
            }
        }
    }
}

/**
 * Process-wide in-memory bitmap cache for custom vehicle photos so the hero
 * showcase renders on Frame 0 without flashing the bundled stock studio render.
 */
object CarPhotoBitmapCache {
    private const val MAX_ENTRIES = 4
    private val cache = object : LinkedHashMap<String, Bitmap>(MAX_ENTRIES + 1, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?): Boolean =
            size > MAX_ENTRIES
    }

    private fun keyFor(path: String, updatedAtMs: Long): String = "$path|$updatedAtMs"

    fun get(path: String, updatedAtMs: Long): Bitmap? = synchronized(cache) {
        cache[keyFor(path, updatedAtMs)]?.takeIf { !it.isRecycled }
    }

    fun getOrDecode(path: String, updatedAtMs: Long): Bitmap? {
        get(path, updatedAtMs)?.let { return it }
        val file = File(path)
        if (!file.exists()) return null
        val decoded = runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull() ?: return null
        synchronized(cache) {
            cache[keyFor(path, updatedAtMs)] = decoded
        }
        return decoded
    }

    fun evictPath(path: String) {
        synchronized(cache) {
            val iter = cache.keys.iterator()
            while (iter.hasNext()) {
                if (iter.next().startsWith("$path|")) {
                    iter.remove()
                }
            }
        }
    }

    fun clear() {
        synchronized(cache) {
            cache.clear()
        }
    }
}
