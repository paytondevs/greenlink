package dev.payton.betterblue.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.AutoFixNormal
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.CropFree
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.ZoomOut
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.payton.betterblue.data.MaskBrushAction
import dev.payton.betterblue.data.MaskBrushStroke
import dev.payton.betterblue.data.NormalizedCropRect
import dev.payton.betterblue.data.applyMaskStrokes
import dev.payton.betterblue.data.computeVisibleCropRect
import dev.payton.betterblue.data.viewportPointToNormalizedImage
import dev.payton.betterblue.ui.CarPhotoDraft
import dev.payton.betterblue.ui.components.AdaptiveDialog
import dev.payton.betterblue.ui.components.TooltipIconButton
import dev.payton.betterblue.ui.components.TouchTargetFilterChip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.min

private enum class PhotoEditorTool {
    CROP,
    ERASE,
    RESTORE,
}

private data class LoadedEditorBitmaps(
    val starting: Bitmap,
    val restoreBase: Bitmap,
    val restoreBaseImage: ImageBitmap,
)

/**
 * Step 2 of the Vehicle Photo pipeline: interactive crop (pan + pinch/button zoom),
 * on-device ML Kit background removal, and a "Draw to Erase" / "Restore" touch-up brush.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResponsiveCarPhotoEditorSheet(
    isCompact: Boolean,
    draft: CarPhotoDraft,
    onToggleRemoveBackground: (enabled: Boolean, cropRect: NormalizedCropRect) -> Unit,
    onSave: (cropRect: NormalizedCropRect, maskStrokes: List<MaskBrushStroke>) -> Unit,
    onCancel: () -> Unit,
) {
    val activePath = draft.activePreviewPath
    val restoreBasePath = draft.activeRestoreBasePath
    val showingCutout = draft.removeBackground && !draft.cutoutPath.isNullOrBlank()

    // Decode preview-sized working bitmaps (capped <=1024px) for smooth 60fps live brush editing
    val loadedBitmaps by produceState<LoadedEditorBitmaps?>(
        initialValue = null,
        key1 = activePath,
        key2 = restoreBasePath,
        key3 = draft.previewRevision,
    ) {
        value = withContext(Dispatchers.Default) {
            val startBmp = decodePreviewBitmap(activePath, maxDim = 1024) ?: return@withContext null
            val baseBmp = if (restoreBasePath == activePath) {
                startBmp
            } else {
                decodePreviewBitmap(restoreBasePath, maxDim = 1024) ?: startBmp
            }
            LoadedEditorBitmaps(
                starting = startBmp,
                restoreBase = baseBmp,
                restoreBaseImage = baseBmp.asImageBitmap(),
            )
        }
    }

    var activeTool by remember { mutableStateOf(PhotoEditorTool.CROP) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    // Brush state: radius in dp on screen (scales inversely with zoom for surgical zoomed-in touch-ups!)
    var brushRadiusDp by remember { mutableFloatStateOf(20f) }
    var committedStrokes by remember { mutableStateOf<List<MaskBrushStroke>>(emptyList()) }
    var activeStroke by remember { mutableStateOf<MaskBrushStroke?>(null) }
    var activeCursorPos by remember { mutableStateOf<Offset?>(null) }
    var renderEpoch by remember { mutableIntStateOf(0) }

    // Reset crop & strokes whenever switching between original and newly generated cutout
    LaunchedEffect(activePath, draft.previewRevision) {
        scale = 1f
        offset = Offset.Zero
        committedStrokes = emptyList()
        activeStroke = null
        activeCursorPos = null
        renderEpoch++
    }

    val allStrokes = remember(committedStrokes, activeStroke) {
        if (activeStroke != null) committedStrokes + activeStroke!! else committedStrokes
    }
    val hasManualErase = remember(allStrokes) {
        allStrokes.any { it.action == MaskBrushAction.ERASE }
    }
    val showingTransparency = showingCutout || hasManualErase || activeTool != PhotoEditorTool.CROP
    val fitInside = showingCutout

    // Re-render masked preview bitmap whenever strokes change
    val displayImageBitmap = remember(loadedBitmaps, allStrokes, renderEpoch) {
        val loaded = loadedBitmaps ?: return@remember null
        if (allStrokes.isEmpty()) {
            loaded.starting.asImageBitmap()
        } else {
            applyMaskStrokes(loaded.restoreBase, loaded.starting, allStrokes).asImageBitmap()
        }
    }

    val density = LocalDensity.current

    fun clampOffset(candidate: Offset, targetScale: Float): Offset {
        val bmp = loadedBitmaps?.starting ?: return Offset.Zero
        val vw = viewportSize.width.toFloat()
        val vh = viewportSize.height.toFloat()
        if (vw <= 0f || vh <= 0f || bmp.width <= 0 || bmp.height <= 0) return Offset.Zero
        val baseScale = if (fitInside) {
            min(vw / bmp.width.toFloat(), vh / bmp.height.toFloat())
        } else {
            max(vw / bmp.width.toFloat(), vh / bmp.height.toFloat())
        }
        val dispW = bmp.width * baseScale * targetScale
        val dispH = bmp.height * baseScale * targetScale
        val maxX = ((dispW - vw) / 2f).coerceAtLeast(0f)
        val maxY = ((dispH - vh) / 2f).coerceAtLeast(0f)
        return Offset(
            x = candidate.x.coerceIn(-maxX, maxX),
            y = candidate.y.coerceIn(-maxY, maxY),
        )
    }

    fun currentEffectiveScale(): Float {
        val bmp = loadedBitmaps?.starting ?: return 1f
        val vw = viewportSize.width.toFloat()
        val vh = viewportSize.height.toFloat()
        if (vw <= 0f || vh <= 0f || bmp.width <= 0 || bmp.height <= 0) return 1f
        val baseScale = if (fitInside) {
            min(vw / bmp.width.toFloat(), vh / bmp.height.toFloat())
        } else {
            max(vw / bmp.width.toFloat(), vh / bmp.height.toFloat())
        }
        return (baseScale * scale.coerceAtLeast(1f)).coerceAtLeast(0.0001f)
    }

    fun currentCropRect(): NormalizedCropRect {
        val bmp = loadedBitmaps?.starting ?: return NormalizedCropRect()
        return computeVisibleCropRect(
            imageWidth = bmp.width,
            imageHeight = bmp.height,
            viewportWidth = viewportSize.width.toFloat(),
            viewportHeight = viewportSize.height.toFloat(),
            scale = scale,
            offsetX = offset.x,
            offsetY = offset.y,
            fitInside = fitInside,
        )
    }

    fun toNormalizedImagePoint(vp: Offset): Pair<Float, Float>? {
        val bmp = loadedBitmaps?.starting ?: return null
        return viewportPointToNormalizedImage(
            vx = vp.x,
            vy = vp.y,
            imageWidth = bmp.width,
            imageHeight = bmp.height,
            viewportWidth = viewportSize.width.toFloat(),
            viewportHeight = viewportSize.height.toFloat(),
            scale = scale,
            offsetX = offset.x,
            offsetY = offset.y,
            fitInside = fitInside,
        )
    }

    fun currentBrushRadiusFraction(): Float {
        val bmp = loadedBitmaps?.starting ?: return 0.04f
        val brushPx = with(density) { brushRadiusDp.dp.toPx() }
        val imgPx = brushPx / currentEffectiveScale()
        val minImgDim = min(bmp.width, bmp.height).toFloat().coerceAtLeast(1f)
        return (imgPx / minImgDim).coerceIn(0.006f, 0.25f)
    }

    val latestTool by rememberUpdatedState(activeTool)
    val latestIsBusy by rememberUpdatedState(draft.isGeneratingCutout || draft.isSaving)

    val isBusy = draft.isGeneratingCutout || draft.isSaving
    val checkerLight = MaterialTheme.colorScheme.surfaceContainerLowest
    val checkerDark = MaterialTheme.colorScheme.surfaceContainerHigh
    val guideColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
    val cornerColor = MaterialTheme.colorScheme.primary
    val eraseCursorColor = MaterialTheme.colorScheme.error
    val restoreCursorColor = MaterialTheme.colorScheme.primary

    val editorBody: @Composable () -> Unit = {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            // 16:9 interactive crop & magic-eraser canvas
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(MaterialTheme.shapes.large)
                    .clipToBounds()
                    .onSizeChanged { viewportSize = it }
                    .pointerInput(activeTool, loadedBitmaps, fitInside) {
                        if (activeTool == PhotoEditorTool.CROP) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                if (latestIsBusy) return@detectTransformGestures
                                val nextScale = (scale * zoom).coerceIn(1f, 4f)
                                val nextOffset = clampOffset(offset + pan, nextScale)
                                scale = nextScale
                                offset = nextOffset
                            }
                        } else {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                if (latestIsBusy) return@awaitEachGesture
                                down.consume()
                                val action = if (latestTool == PhotoEditorTool.ERASE) {
                                    MaskBrushAction.ERASE
                                } else {
                                    MaskBrushAction.RESTORE
                                }
                                val radiusFraction = currentBrushRadiusFraction()
                                val pts = mutableListOf<Pair<Float, Float>>()
                                activeCursorPos = down.position
                                toNormalizedImagePoint(down.position)?.let { pt ->
                                    pts.add(pt)
                                    activeStroke = MaskBrushStroke(action, radiusFraction, pts.toList())
                                }

                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) {
                                        change.consume()
                                        break
                                    }
                                    change.consume()
                                    activeCursorPos = change.position
                                    toNormalizedImagePoint(change.position)?.let { pt ->
                                        val last = pts.lastOrNull()
                                        val movedEnough = last == null ||
                                            kotlin.math.abs(pt.first - last.first) > 0.002f ||
                                            kotlin.math.abs(pt.second - last.second) > 0.002f
                                        if (movedEnough) {
                                            pts.add(pt)
                                            activeStroke = MaskBrushStroke(action, radiusFraction, pts.toList())
                                        }
                                    }
                                }

                                if (pts.isNotEmpty()) {
                                    committedStrokes = committedStrokes + MaskBrushStroke(
                                        action = action,
                                        radiusFraction = radiusFraction,
                                        points = pts.toList(),
                                    )
                                }
                                activeStroke = null
                                activeCursorPos = null
                            }
                        }
                    }
                    .testTag("car_photo_crop_stage"),
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    // Subtle transparency checkerboard whenever cutouts or erase/restore brush are active
                    if (showingTransparency) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val cell = 12.dp.toPx().coerceAtLeast(6f)
                            val cols = (size.width / cell).toInt() + 1
                            val rows = (size.height / cell).toInt() + 1
                            drawRect(color = checkerLight)
                            for (r in 0 until rows) {
                                for (c in 0 until cols) {
                                    if ((r + c) % 2 == 1) {
                                        drawRect(
                                            color = checkerDark,
                                            topLeft = Offset(c * cell, r * cell),
                                            size = Size(cell, cell),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Faint ghost of original image ONLY while in Restore mode so erased details are visible to paint back
                    val restoreGhost = loadedBitmaps?.restoreBaseImage
                    if (activeTool == PhotoEditorTool.RESTORE && restoreGhost != null) {
                        Image(
                            bitmap = restoreGhost,
                            contentDescription = null,
                            contentScale = if (fitInside) ContentScale.Fit else ContentScale.Crop,
                            alpha = 0.22f,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer(
                                    scaleX = scale,
                                    scaleY = scale,
                                    translationX = offset.x,
                                    translationY = offset.y,
                                ),
                        )
                    }

                    if (displayImageBitmap != null) {
                        Image(
                            bitmap = displayImageBitmap,
                            contentDescription = "Vehicle photo preview",
                            contentScale = if (fitInside) ContentScale.Fit else ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer(
                                    scaleX = scale,
                                    scaleY = scale,
                                    translationX = offset.x,
                                    translationY = offset.y,
                                ),
                        )
                    } else {
                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
                    }

                    // Rule-of-thirds + corner brackets only in Crop mode
                    if (activeTool == PhotoEditorTool.CROP && displayImageBitmap != null && !showingCutout) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val w = size.width
                            val h = size.height
                            if (w <= 0f || h <= 0f) return@Canvas
                            val strokeThin = 1.dp.toPx()
                            drawLine(guideColor, Offset(w / 3f, 0f), Offset(w / 3f, h), strokeWidth = strokeThin)
                            drawLine(guideColor, Offset(w * 2f / 3f, 0f), Offset(w * 2f / 3f, h), strokeWidth = strokeThin)
                            drawLine(guideColor, Offset(0f, h / 3f), Offset(w, h / 3f), strokeWidth = strokeThin)
                            drawLine(guideColor, Offset(0f, h * 2f / 3f), Offset(w, h * 2f / 3f), strokeWidth = strokeThin)

                            val cornerLen = 18.dp.toPx()
                            val inset = 6.dp.toPx()
                            val cornerStroke = 2.5.dp.toPx()
                            drawLine(cornerColor, Offset(inset, inset), Offset(inset + cornerLen, inset), cornerStroke, StrokeCap.Round)
                            drawLine(cornerColor, Offset(inset, inset), Offset(inset, inset + cornerLen), cornerStroke, StrokeCap.Round)
                            drawLine(cornerColor, Offset(w - inset, inset), Offset(w - inset - cornerLen, inset), cornerStroke, StrokeCap.Round)
                            drawLine(cornerColor, Offset(w - inset, inset), Offset(w - inset, inset + cornerLen), cornerStroke, StrokeCap.Round)
                            drawLine(cornerColor, Offset(inset, h - inset), Offset(inset + cornerLen, h - inset), cornerStroke, StrokeCap.Round)
                            drawLine(cornerColor, Offset(inset, h - inset), Offset(inset, h - inset - cornerLen), cornerStroke, StrokeCap.Round)
                            drawLine(cornerColor, Offset(w - inset, h - inset), Offset(w - inset - cornerLen, h - inset), cornerStroke, StrokeCap.Round)
                            drawLine(cornerColor, Offset(w - inset, h - inset), Offset(w - inset, h - inset - cornerLen), cornerStroke, StrokeCap.Round)
                        }
                    }

                    // Live brush cursor ring while painting in Erase or Restore mode
                    val cursor = activeCursorPos
                    if (cursor != null && activeTool != PhotoEditorTool.CROP) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val r = brushRadiusDp.dp.toPx()
                            val ringColor = if (activeTool == PhotoEditorTool.ERASE) {
                                eraseCursorColor
                            } else {
                                restoreCursorColor
                            }
                            drawCircle(
                                color = ringColor.copy(alpha = 0.22f),
                                radius = r,
                                center = cursor,
                            )
                            drawCircle(
                                color = ringColor,
                                radius = r,
                                center = cursor,
                                style = Stroke(width = 2.dp.toPx()),
                            )
                        }
                    }

                    if (isBusy) {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            ) {
                                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                                Text(
                                    text = if (draft.isSaving) "Saving photo…" else "Removing background…",
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            }
                        }
                    }
                }
            }

            // Tool selector row: Crop | Erase | Restore + Undo
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                TouchTargetFilterChip(
                    selected = activeTool == PhotoEditorTool.CROP,
                    label = "Crop",
                    onClick = { activeTool = PhotoEditorTool.CROP },
                    leadingIcon = {
                        Icon(Icons.Outlined.Crop, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    modifier = Modifier.testTag("editor_tool_crop"),
                )
                TouchTargetFilterChip(
                    selected = activeTool == PhotoEditorTool.ERASE,
                    label = "Erase",
                    onClick = { activeTool = PhotoEditorTool.ERASE },
                    leadingIcon = {
                        Icon(Icons.Outlined.AutoFixNormal, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    modifier = Modifier.testTag("editor_tool_erase"),
                )
                TouchTargetFilterChip(
                    selected = activeTool == PhotoEditorTool.RESTORE,
                    label = "Restore",
                    onClick = { activeTool = PhotoEditorTool.RESTORE },
                    leadingIcon = {
                        Icon(Icons.Outlined.Brush, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    modifier = Modifier.testTag("editor_tool_restore"),
                )
                Spacer(Modifier.weight(1f))
                TooltipIconButton(
                    tooltip = "Undo stroke",
                    icon = Icons.AutoMirrored.Outlined.Undo,
                    enabled = !isBusy && committedStrokes.isNotEmpty(),
                    onClick = {
                        if (committedStrokes.isNotEmpty()) {
                            committedStrokes = committedStrokes.dropLast(1)
                        }
                    },
                    modifier = Modifier.testTag("editor_undo_btn"),
                )
            }

            // Contextual controls row: Zoom/Reset in Crop mode, Brush Size + Zoom/Reset in Erase/Restore mode
            if (activeTool == PhotoEditorTool.CROP) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Pinch or drag to crop",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TooltipIconButton(
                            tooltip = "Zoom out",
                            icon = Icons.Outlined.ZoomOut,
                            enabled = !isBusy && scale > 1.01f,
                            onClick = {
                                val next = (scale - 0.35f).coerceIn(1f, 4f)
                                scale = next
                                offset = clampOffset(offset, next)
                            },
                        )
                        TooltipIconButton(
                            tooltip = "Zoom in",
                            icon = Icons.Outlined.ZoomIn,
                            enabled = !isBusy && scale < 3.99f,
                            onClick = {
                                val next = (scale + 0.35f).coerceIn(1f, 4f)
                                scale = next
                                offset = clampOffset(offset, next)
                            },
                        )
                        TooltipIconButton(
                            tooltip = "Reset crop",
                            icon = Icons.Outlined.CropFree,
                            enabled = !isBusy && (scale > 1.01f || offset != Offset.Zero),
                            onClick = {
                                scale = 1f
                                offset = Offset.Zero
                            },
                        )
                    }
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Brush",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Slider(
                        value = brushRadiusDp,
                        onValueChange = { brushRadiusDp = it },
                        valueRange = 8f..44f,
                        enabled = !isBusy,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("editor_brush_size_slider"),
                    )
                    TooltipIconButton(
                        tooltip = "Zoom out",
                        icon = Icons.Outlined.ZoomOut,
                        enabled = !isBusy && scale > 1.01f,
                        onClick = {
                            val next = (scale - 0.5f).coerceIn(1f, 4f)
                            scale = next
                            offset = clampOffset(offset, next)
                        },
                    )
                    TooltipIconButton(
                        tooltip = "Zoom in",
                        icon = Icons.Outlined.ZoomIn,
                        enabled = !isBusy && scale < 3.99f,
                        onClick = {
                            val next = (scale + 0.5f).coerceIn(1f, 4f)
                            scale = next
                            offset = clampOffset(offset, next)
                        },
                    )
                    TooltipIconButton(
                        tooltip = "Clear brush edits",
                        icon = Icons.Outlined.RestartAlt,
                        enabled = !isBusy && committedStrokes.isNotEmpty(),
                        onClick = { committedStrokes = emptyList() },
                        modifier = Modifier.testTag("editor_reset_mask_btn"),
                    )
                }
            }

            // Automatic ML Kit background removal switch
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.medium)
                    .minimumInteractiveComponentSize()
                    .defaultMinSize(minHeight = 56.dp)
                    .toggleable(
                        value = draft.removeBackground,
                        enabled = !isBusy,
                        role = Role.Switch,
                        onValueChange = { enabled ->
                            onToggleRemoveBackground(enabled, currentCropRect())
                        },
                    )
                    .pointerHoverIcon(PointerIcon.Hand)
                    .testTag("editor_remove_background_toggle"),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AutoFixHigh,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Remove background", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "Auto-cutout on-device, then refine with Erase or Restore",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = draft.removeBackground, onCheckedChange = null)
                }
            }

            if (!draft.errorMessage.isNullOrBlank()) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = draft.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
        }
    }

    if (isCompact) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val sheetScope = rememberCoroutineScope()
        val cancelAnimated: () -> Unit = {
            if (!isBusy) {
                sheetScope.launch {
                    try {
                        sheetState.hide()
                    } finally {
                        onCancel()
                    }
                }
            }
        }
        ModalBottomSheet(
            onDismissRequest = { if (!isBusy) onCancel() },
            sheetState = sheetState,
            properties = ModalBottomSheetProperties(shouldDismissOnBackPress = !isBusy),
            modifier = Modifier.testTag("car_photo_editor_sheet"),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
            ) {
                Text("Adjust Vehicle Photo", style = MaterialTheme.typography.headlineSmall)
                editorBody()
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                ) {
                    TextButton(
                        onClick = cancelAnimated,
                        enabled = !isBusy,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Text("Cancel", maxLines = 1, softWrap = false)
                    }
                    Button(
                        onClick = { onSave(currentCropRect(), committedStrokes) },
                        enabled = !isBusy && loadedBitmaps != null,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("save_car_photo_btn"),
                    ) {
                        Text("Save Photo", maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    } else {
        AdaptiveDialog(
            title = "Adjust Vehicle Photo",
            onDismiss = { if (!isBusy) onCancel() },
            modifier = Modifier.testTag("car_photo_editor_sheet"),
            actions = {
                TextButton(
                    onClick = onCancel,
                    enabled = !isBusy,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .pointerHoverIcon(PointerIcon.Hand),
                ) {
                    Text("Cancel", maxLines = 1, softWrap = false)
                }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = { onSave(currentCropRect(), committedStrokes) },
                    enabled = !isBusy && loadedBitmaps != null,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .pointerHoverIcon(PointerIcon.Hand)
                        .testTag("save_car_photo_btn"),
                ) {
                    Text("Save Photo", maxLines = 1, softWrap = false)
                }
            },
        ) {
            editorBody()
        }
    }
}

private fun decodePreviewBitmap(path: String, maxDim: Int): Bitmap? {
    val file = File(path)
    if (!file.exists()) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (max(bounds.outWidth, bounds.outHeight) / sample > maxDim * 2) {
        sample *= 2
    }
    val opts = BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    return BitmapFactory.decodeFile(file.absolutePath, opts)
}
