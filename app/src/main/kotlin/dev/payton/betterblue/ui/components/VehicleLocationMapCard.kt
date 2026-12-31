package dev.payton.betterblue.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.payton.betterblue.ui.theme.tabular
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.tan

/**
 * Pure map preview card for the vehicle's GPS location.
 * Loads a centered OpenStreetMap tile mosaic off the main thread (with a clean vector
 * grid fallback when offline) and opens the user's map app when tapped anywhere on the card.
 */
@Composable
fun VehicleLocationMapCard(
    latitude: Double,
    longitude: Double,
    address: String?,
    vehicleName: String,
    onOpenInMaps: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val mapKey = remember(latitude, longitude) {
        OsmMapBitmapCache.keyFor(latitude, longitude, zoom = 15)
    }
    val cachedMap = remember(mapKey) {
        OsmMapBitmapCache.getMemory(mapKey)?.asImageBitmap()
    }
    val mapBitmap by produceState<ImageBitmap?>(initialValue = cachedMap, key1 = mapKey) {
        if (cachedMap != null) {
            value = cachedMap
            return@produceState
        }
        value = withContext(Dispatchers.IO) {
            OsmMapBitmapCache.loadOrFetch(
                context = context.applicationContext,
                lat = latitude,
                lon = longitude,
                zoom = 15,
            )?.asImageBitmap()
        }
    }

    val label = address
        ?: "${"%.5f".format(latitude)}, ${"%.5f".format(longitude)}"
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    val roadColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier
            .fillMaxWidth()
            .height(176.dp)
            .clip(MaterialTheme.shapes.large)
            .minimumInteractiveComponentSize()
            .defaultMinSize(minHeight = 140.dp)
            .clickable(onClick = onOpenInMaps)
            .pointerHoverIcon(PointerIcon.Hand)
            .semantics { contentDescription = "Open $vehicleName location in Maps: $label" }
            .testTag("location_map_card"),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            val tiles = mapBitmap
            if (tiles != null) {
                Image(
                    bitmap = tiles,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                // Clean vector map grid fallback while loading or offline
                Canvas(modifier = Modifier.fillMaxSize()) {
                    if (size.minDimension <= 0f) return@Canvas
                    val step = 32.dp.toPx()
                    var x = step
                    while (x < size.width) {
                        drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                        x += step
                    }
                    var y = step
                    while (y < size.height) {
                        drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                        y += step
                    }
                    // Subtle stylized road crossbars
                    drawLine(
                        roadColor,
                        Offset(0f, size.height * 0.56f),
                        Offset(size.width, size.height * 0.42f),
                        strokeWidth = 6.dp.toPx(),
                    )
                    drawLine(
                        roadColor,
                        Offset(size.width * 0.44f, 0f),
                        Offset(size.width * 0.56f, size.height),
                        strokeWidth = 5.dp.toPx(),
                    )
                }
            }

            // Center vehicle pin
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                shadowElevation = 4.dp,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(36.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Outlined.LocationOn,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }

            // Subtle floating address pill at bottom-left
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.90f),
                tonalElevation = 2.dp,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium.tabular(),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
    }
}

/**
 * Two-tier (in-memory LRU + cacheDir PNG) cache for cropped 512x288 vehicle
 * location map mosaics, with concurrent 3x3 OSM tile fetching on cache miss.
 */
internal object OsmMapBitmapCache {
    private const val CACHE_DIR_NAME = "osm_map_cache"
    private const val MAX_DISK_FILES = 20
    private const val MAX_MEMORY_ENTRIES = 8
    private val memoryCache = object : LinkedHashMap<String, Bitmap>(MAX_MEMORY_ENTRIES + 1, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?): Boolean =
            size > MAX_MEMORY_ENTRIES
    }

    fun keyFor(lat: Double, lon: Double, zoom: Int): String {
        // Quantize to ~11m (4 decimal places) so minor GPS jitter still hits the cache
        val qLat = (lat * 10_000.0).roundToInt()
        val qLon = (lon * 10_000.0).roundToInt()
        return String.format(Locale.US, "z%d_%d_%d", zoom, qLat, qLon)
    }

    fun getMemory(key: String): Bitmap? = synchronized(memoryCache) {
        memoryCache[key]?.takeIf { !it.isRecycled }
    }

    suspend fun loadOrFetch(context: Context, lat: Double, lon: Double, zoom: Int): Bitmap? {
        val key = keyFor(lat, lon, zoom)
        getMemory(key)?.let { return it }

        val diskFile = File(File(context.cacheDir, CACHE_DIR_NAME), "$key.png")
        if (diskFile.exists() && diskFile.length() > 0L) {
            val fromDisk = runCatching { BitmapFactory.decodeFile(diskFile.absolutePath) }.getOrNull()
            if (fromDisk != null) {
                diskFile.setLastModified(System.currentTimeMillis())
                synchronized(memoryCache) { memoryCache[key] = fromDisk }
                return fromDisk
            }
        }

        val fetched = fetchCenteredOsmMap(lat, lon, zoom) ?: return null
        synchronized(memoryCache) { memoryCache[key] = fetched }
        saveToDisk(diskFile, fetched)
        return fetched
    }

    private fun saveToDisk(target: File, bitmap: Bitmap) {
        runCatching {
            val dir = target.parentFile ?: return
            dir.mkdirs()
            val tmp = File(dir, "${target.name}.tmp")
            FileOutputStream(tmp).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
            pruneOldFiles(dir)
        }
    }

    private fun pruneOldFiles(dir: File) {
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".png") } ?: return
        if (files.size <= MAX_DISK_FILES) return
        files.sortedBy { it.lastModified() }
            .take(files.size - MAX_DISK_FILES)
            .forEach { runCatching { it.delete() } }
    }
}

private suspend fun fetchCenteredOsmMap(lat: Double, lon: Double, zoom: Int): Bitmap? = runCatching {
    val tileSize = 256
    val n = (1 shl zoom).toDouble()
    val exactX = (lon + 180.0) / 360.0 * n
    val latRad = Math.toRadians(lat.coerceIn(-85.0, 85.0))
    val exactY = (1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) / 2.0 * n

    val centerTileX = floor(exactX).toInt()
    val centerTileY = floor(exactY).toInt()
    val fracX = ((exactX - centerTileX) * tileSize).toInt()
    val fracY = ((exactY - centerTileY) * tileSize).toInt()
    val maxIdx = (1 shl zoom)

    val tiles = coroutineScope {
        (-1..1).flatMap { dy ->
            (-1..1).map { dx ->
                async(Dispatchers.IO) {
                    val tx = ((centerTileX + dx) % maxIdx + maxIdx) % maxIdx
                    val ty = (centerTileY + dy).coerceIn(0, maxIdx - 1)
                    Triple(dx, dy, downloadTile(zoom, tx, ty))
                }
            }
        }.awaitAll()
    }

    // Stitch 3x3 grid and crop a 512x288 viewport centered exactly on (lat, lon)
    val mosaic = Bitmap.createBitmap(tileSize * 3, tileSize * 3, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(mosaic)
    var loadedAny = false

    for ((dx, dy, tile) in tiles) {
        if (tile != null) {
            canvas.drawBitmap(tile, ((dx + 1) * tileSize).toFloat(), ((dy + 1) * tileSize).toFloat(), null)
            loadedAny = true
        }
    }
    if (!loadedAny) return null

    val centerPxX = tileSize + fracX
    val centerPxY = tileSize + fracY
    val outW = 512
    val outH = 288
    val x0 = (centerPxX - outW / 2).coerceIn(0, mosaic.width - outW)
    val y0 = (centerPxY - outH / 2).coerceIn(0, mosaic.height - outH)
    Bitmap.createBitmap(mosaic, x0, y0, outW, outH)
}.getOrNull()

private fun downloadTile(z: Int, x: Int, y: Int): Bitmap? = runCatching {
    val conn = (URL("https://tile.openstreetmap.org/$z/$x/$y.png").openConnection() as HttpURLConnection).apply {
        connectTimeout = 3500
        readTimeout = 3500
        setRequestProperty("User-Agent", "GreenlinkAndroid/1.2 (+https://github.com/paytondevs/BetterBlueKit)")
    }
    try {
        if (conn.responseCode == 200) {
            conn.inputStream.use { BitmapFactory.decodeStream(it) }
        } else {
            null
        }
    } finally {
        conn.disconnect()
    }
}.getOrNull()
