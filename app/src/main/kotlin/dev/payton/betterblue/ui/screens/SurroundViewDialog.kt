package dev.payton.betterblue.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.ZoomOutMap
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import dev.payton.betterblue.bridge.SurroundViewCaptureDto
import dev.payton.betterblue.bridge.SurroundViewTileDto
import dev.payton.betterblue.ui.components.AdaptiveDialog
import dev.payton.betterblue.ui.components.TooltipIconButton
import dev.payton.betterblue.ui.components.TouchTargetFilterChip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun SurroundViewDialog(
    captures: List<SurroundViewCaptureDto>,
    isLoading: Boolean,
    isRequestingCapture: Boolean,
    supportsCaptureRequest: Boolean,
    onRefreshCaptures: () -> Unit,
    onLoadImagery: (SurroundViewCaptureDto) -> Unit,
    onRequestNewCapture: () -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedCaptureIndex by remember { mutableIntStateOf(0) }
    var selectedTileIndex by remember { mutableIntStateOf(0) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var decodedBitmap by remember { mutableStateOf<ImageBitmap?>(null) }

    val activeCapture = captures.getOrNull(selectedCaptureIndex) ?: captures.firstOrNull()
    val tiles = activeCapture?.tiles.orEmpty()
    val activeTile = tiles.getOrNull(selectedTileIndex)

    LaunchedEffect(activeCapture?.id, activeCapture?.isLoaded) {
        if (activeCapture != null && !activeCapture.isLoaded) {
            onLoadImagery(activeCapture)
        }
    }

    LaunchedEffect(activeCapture?.id, activeCapture?.framesBase64, selectedTileIndex) {
        zoom = 1f
        pan = Offset.Zero
        decodedBitmap = if (activeCapture != null && activeCapture.framesBase64.isNotEmpty()) {
            withContext(Dispatchers.Default) {
                decodeAndCropTile(activeCapture, activeTile)
            }
        } else {
            null
        }
    }

    val dateFormatter = remember { SimpleDateFormat("MMM d, HH:mm", Locale.US) }

    AdaptiveDialog(
        title = "360° Surround View",
        onDismiss = onDismiss,
        actions = {
            if (supportsCaptureRequest) {
                FilledTonalButton(
                    onClick = onRequestNewCapture,
                    enabled = !isRequestingCapture,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .pointerHoverIcon(PointerIcon.Hand),
                ) {
                    if (isRequestingCapture) {
                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                    } else {
                        Icon(Icons.Outlined.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                    }
                    Text("New Capture", maxLines = 1, softWrap = false)
                }
                Spacer(Modifier.width(8.dp))
            }
            TextButton(
                onClick = onRefreshCaptures,
                enabled = !isLoading,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .pointerHoverIcon(PointerIcon.Hand),
            ) {
                Text("Refresh", maxLines = 1, softWrap = false)
            }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = onDismiss,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .pointerHoverIcon(PointerIcon.Hand),
            ) {
                Text("Close", maxLines = 1, softWrap = false)
            }
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (captures.size > 1) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 2.dp),
                ) {
                    itemsIndexed(captures) { index, capture ->
                        val label = capture.capturedAtMs?.let { dateFormatter.format(Date(it)) } ?: "Capture #${index + 1}"
                        TouchTargetFilterChip(
                            selected = index == selectedCaptureIndex,
                            label = label,
                            onClick = {
                                selectedCaptureIndex = index
                                selectedTileIndex = 0
                            },
                        )
                    }
                }
            }

            if (tiles.size > 1) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 2.dp),
                ) {
                    itemsIndexed(tiles) { index, tile ->
                        TouchTargetFilterChip(
                            selected = index == selectedTileIndex,
                            label = tile.displayName,
                            onClick = { selectedTileIndex = index },
                        )
                    }
                }
            }

            // Zoomable image viewport (strictly clipped to bounds)
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(280.dp)
                    .clip(MaterialTheme.shapes.medium)
                    .clipToBounds()
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent()
                                if (event.type == PointerEventType.Scroll && event.keyboardModifiers.isCtrlPressed) {
                                    val scrollY = event.changes.firstOrNull()?.scrollDelta?.y ?: 0f
                                    val factor = if (scrollY < 0f) 1.15f else 0.87f
                                    zoom = (zoom * factor).coerceIn(1f, 4f)
                                    if (zoom <= 1.01f) pan = Offset.Zero
                                }
                            }
                        }
                    }
                    .pointerInput(Unit) {
                        detectTransformGestures { _, panChange, zoomChange, _ ->
                            val newZoom = (zoom * zoomChange).coerceIn(1f, 4f)
                            zoom = newZoom
                            pan = if (newZoom > 1f) pan + panChange else Offset.Zero
                        }
                    },
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    val image = decodedBitmap
                    when {
                        image != null -> {
                            Image(
                                bitmap = image,
                                contentDescription = activeTile?.displayName ?: "360 Surround View",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer(
                                        scaleX = zoom,
                                        scaleY = zoom,
                                        translationX = pan.x,
                                        translationY = pan.y,
                                    ),
                            )
                            if (zoom > 1.05f) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(6.dp)
                                        .background(
                                            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
                                            MaterialTheme.shapes.small,
                                        ),
                                ) {
                                    TooltipIconButton(
                                        tooltip = "Reset zoom",
                                        icon = Icons.Outlined.ZoomOutMap,
                                        onClick = {
                                            zoom = 1f
                                            pan = Offset.Zero
                                        },
                                    )
                                }
                            }
                        }
                        isLoading -> {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                CircularProgressIndicator()
                                Text(
                                    text = "Loading camera imagery…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        else -> {
                            Text(
                                text = "No 360° captures available yet. Request a new capture to take photos from your vehicle.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(20.dp),
                            )
                        }
                    }
                }
            }

            if (activeCapture != null) {
                val metaParts = buildList {
                    activeCapture.capturedAtMs?.let { add(dateFormatter.format(Date(it))) }
                    activeCapture.doorOpen?.let { add("Doors: ${it.summary}") }
                    activeCapture.trunkOpen?.let { add(if (it) "Trunk open" else "Trunk closed") }
                    if (activeCapture.byteCount > 0) add("${activeCapture.byteCount / 1024} KB")
                }
                if (metaParts.isNotEmpty()) {
                    Text(
                        text = metaParts.joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private fun decodeAndCropTile(
    capture: SurroundViewCaptureDto,
    tile: SurroundViewTileDto?,
): ImageBitmap? {
    val frameIndex = tile?.frameIndex ?: 0
    val base64 = capture.framesBase64.getOrNull(frameIndex) ?: capture.framesBase64.firstOrNull() ?: return null
    val bytes = runCatching { Base64.decode(base64, Base64.DEFAULT) }.getOrNull() ?: return null
    val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
    val crop = tile?.crop ?: return decoded.asImageBitmap()
    val x = crop.originX.coerceIn(0, (decoded.width - 1).coerceAtLeast(0))
    val y = crop.originY.coerceIn(0, (decoded.height - 1).coerceAtLeast(0))
    val w = crop.width.coerceIn(1, (decoded.width - x).coerceAtLeast(1))
    val h = crop.height.coerceIn(1, (decoded.height - y).coerceAtLeast(1))
    return runCatching {
        Bitmap.createBitmap(decoded, x, y, w, h).asImageBitmap()
    }.getOrElse { decoded.asImageBitmap() }
}
