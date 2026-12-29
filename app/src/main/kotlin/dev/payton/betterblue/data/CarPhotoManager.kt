package dev.payton.betterblue.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import android.net.Uri
import androidx.annotation.DrawableRes
import androidx.exifinterface.media.ExifInterface
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import dev.payton.betterblue.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Matches a vehicle model + fuel type to one of the bundled transparent studio renders.
 */
object VehicleImageMatcher {
    @DrawableRes
    fun resolveDrawableRes(model: String, fuelType: String): Int {
        val m = model.lowercase()
        val isElectric = !fuelType.equals("gas", ignoreCase = true)
        return when {
            // Flagship / 3-row & boxy SUVs
            listOf(
                "ev9", "palisade", "telluride", "santa fe", "santafe",
                "tucson", "sportage", "sorento", "gv70", "gv80", "carnival", "seltos", "venue",
            ).any { it in m } -> R.drawable.car_suv

            // Sleek EV streamliners
            listOf("ioniq 6", "ioniq6", "ev4").any { it in m } -> R.drawable.car_ev_sedan

            // Angular EV crossovers / hatchbacks
            listOf(
                "ioniq 5", "ioniq5", "ioniq", "ev6", "ev5", "ev3",
                "kona", "niro", "gv60", "soul",
            ).any { it in m } -> R.drawable.car_ev_crossover

            // Sedans
            listOf(
                "elantra", "sonata", "k5", "k4", "forte", "stinger",
                "g70", "g80", "g90", "accent", "rio",
            ).any { it in m } -> R.drawable.car_sedan

            // Fallback based on fuel type
            isElectric -> R.drawable.car_ev_crossover
            else -> R.drawable.car_sedan
        }
    }
}

/**
 * Normalized [0..1] crop region relative to the currently displayed source image.
 */
data class NormalizedCropRect(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 1f,
    val bottom: Float = 1f,
) {
    val isFullImage: Boolean
        get() = left <= 0.002f && top <= 0.002f && right >= 0.998f && bottom >= 0.998f

    fun coerceValid(): NormalizedCropRect {
        val l = left.coerceIn(0f, 0.95f)
        val t = top.coerceIn(0f, 0.95f)
        val r = right.coerceIn(l + 0.05f, 1f)
        val b = bottom.coerceIn(t + 0.05f, 1f)
        return NormalizedCropRect(l, t, r, b)
    }
}

enum class MaskBrushAction {
    ERASE,
    RESTORE,
}

/**
 * A single draw-to-erase or restore brush stroke stored in normalized [0..1] image coordinates,
 * allowing resolution-independent preview rendering, instant undo, and full-res commit.
 */
data class MaskBrushStroke(
    val action: MaskBrushAction,
    val radiusFraction: Float,
    val points: List<Pair<Float, Float>>,
)

/**
 * Result of running on-device background removal during editing:
 * [cutoutPath] (transparent PNG) and [alignedBasePath] (1:1 pixel-aligned RGB base for Restore brush).
 */
data class CutoutPreviewResult(
    val cutoutPath: String,
    val alignedBasePath: String,
)

/**
 * Pure geometry helper that converts a pan/zoom viewport transform back into the
 * normalized [0..1] crop rectangle of the underlying image.
 *
 * @param fitInside `true` matches [ContentScale.Fit] (`min`), `false` matches [ContentScale.Crop] (`max`).
 */
fun computeVisibleCropRect(
    imageWidth: Int,
    imageHeight: Int,
    viewportWidth: Float,
    viewportHeight: Float,
    scale: Float,
    offsetX: Float,
    offsetY: Float,
    fitInside: Boolean,
): NormalizedCropRect {
    if (imageWidth <= 0 || imageHeight <= 0 || viewportWidth <= 0f || viewportHeight <= 0f) {
        return NormalizedCropRect()
    }
    val imgW = imageWidth.toFloat()
    val imgH = imageHeight.toFloat()
    val baseScale = if (fitInside) {
        min(viewportWidth / imgW, viewportHeight / imgH)
    } else {
        max(viewportWidth / imgW, viewportHeight / imgH)
    }
    val effectiveScale = (baseScale * scale.coerceAtLeast(1f)).coerceAtLeast(0.0001f)
    val left = ((imgW / 2f) + (-viewportWidth / 2f - offsetX) / effectiveScale) / imgW
    val right = ((imgW / 2f) + (viewportWidth / 2f - offsetX) / effectiveScale) / imgW
    val top = ((imgH / 2f) + (-viewportHeight / 2f - offsetY) / effectiveScale) / imgH
    val bottom = ((imgH / 2f) + (viewportHeight / 2f - offsetY) / effectiveScale) / imgH
    return NormalizedCropRect(
        left = left.coerceIn(0f, 1f),
        top = top.coerceIn(0f, 1f),
        right = right.coerceIn(0f, 1f),
        bottom = bottom.coerceIn(0f, 1f),
    ).coerceValid()
}

/**
 * Converts a touch/pointer point `(vx, vy)` inside the crop viewport into normalized `[0..1]`
 * coordinates on the underlying image, accounting for current zoom and pan offset.
 */
fun viewportPointToNormalizedImage(
    vx: Float,
    vy: Float,
    imageWidth: Int,
    imageHeight: Int,
    viewportWidth: Float,
    viewportHeight: Float,
    scale: Float,
    offsetX: Float,
    offsetY: Float,
    fitInside: Boolean,
): Pair<Float, Float>? {
    if (imageWidth <= 0 || imageHeight <= 0 || viewportWidth <= 0f || viewportHeight <= 0f) {
        return null
    }
    val imgW = imageWidth.toFloat()
    val imgH = imageHeight.toFloat()
    val baseScale = if (fitInside) {
        min(viewportWidth / imgW, viewportHeight / imgH)
    } else {
        max(viewportWidth / imgW, viewportHeight / imgH)
    }
    val effectiveScale = (baseScale * scale.coerceAtLeast(1f)).coerceAtLeast(0.0001f)
    val nx = ((imgW / 2f) + (vx - viewportWidth / 2f - offsetX) / effectiveScale) / imgW
    val ny = ((imgH / 2f) + (vy - viewportHeight / 2f - offsetY) / effectiveScale) / imgH
    if (nx !in -0.15f..1.15f || ny !in -0.15f..1.15f) return null
    return nx.coerceIn(0f, 1f) to ny.coerceIn(0f, 1f)
}

/**
 * Applies [strokes] onto a mutable ARGB_8888 copy of [startingBitmap], erasing to transparent
 * (`PorterDuff.Mode.CLEAR`) or restoring original pixels from [baseBitmap] via `BitmapShader`.
 */
fun applyMaskStrokes(
    baseBitmap: Bitmap,
    startingBitmap: Bitmap,
    strokes: List<MaskBrushStroke>,
): Bitmap {
    val w = startingBitmap.width
    val h = startingBitmap.height
    val out = startingBitmap.copy(Bitmap.Config.ARGB_8888, true)
    if (strokes.isEmpty()) return out

    val alignedBase = if (baseBitmap.width == w && baseBitmap.height == h) {
        baseBitmap
    } else {
        Bitmap.createScaledBitmap(baseBitmap, w, h, true)
    }
    val canvas = Canvas(out)
    val minDim = min(w, h).toFloat().coerceAtLeast(1f)
    val erasePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    val restorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = BitmapShader(alignedBase, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC)
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    for (stroke in strokes) {
        drawMaskStrokeOnCanvas(canvas, w, h, minDim, stroke, erasePaint, restorePaint)
    }
    return out
}

internal fun drawMaskStrokeOnCanvas(
    canvas: Canvas,
    width: Int,
    height: Int,
    minDim: Float,
    stroke: MaskBrushStroke,
    erasePaint: Paint,
    restorePaint: Paint,
) {
    if (stroke.points.isEmpty()) return
    val paint = if (stroke.action == MaskBrushAction.ERASE) erasePaint else restorePaint
    val radiusPx = (stroke.radiusFraction * minDim).coerceAtLeast(2f)
    paint.strokeWidth = radiusPx * 2f
    if (stroke.points.size == 1) {
        val (nx, ny) = stroke.points[0]
        val px = nx * width
        val py = ny * height
        canvas.drawLine(px, py, px + 0.1f, py + 0.1f, paint)
    } else {
        val path = Path()
        val (x0, y0) = stroke.points[0]
        path.moveTo(x0 * width, y0 * height)
        for (i in 1 until stroke.points.size) {
            val (nx, ny) = stroke.points[i]
            path.lineTo(nx * width, ny * height)
        }
        canvas.drawPath(path, paint)
    }
}

interface CarPhotoProcessor {
    /** Decodes and EXIF-normalizes a gallery URI into a temporary draft file for crop/cutout editing. */
    suspend fun stageDraftPhoto(vin: String, sourceUri: String): Result<String>

    /** Returns the pixel-aligned RGB base file for an existing cutout if one was saved alongside it. */
    fun existingCutoutBasePath(vin: String): String? = null

    /** Runs on-device ML Kit Subject Segmentation on [sourcePath] (optionally cropped first) to produce an untrimmed transparent PNG + aligned RGB base. */
    suspend fun removeBackground(
        vin: String,
        sourcePath: String,
        cropRect: NormalizedCropRect = NormalizedCropRect(),
        isDraft: Boolean = true,
    ): Result<CutoutPreviewResult>

    /** Crops, applies any Erase/Restore brush [maskStrokes], and persists the final car photo for [vin]. */
    suspend fun commitEditedPhoto(
        vin: String,
        sourcePath: String,
        cropRect: NormalizedCropRect,
        removeBackground: Boolean,
        previewCutoutPath: String? = null,
        alignedBasePath: String? = null,
        maskStrokes: List<MaskBrushStroke> = emptyList(),
    ): Result<CustomCarPhoto>

    /** Removes temporary draft files when the user cancels editing. */
    suspend fun discardDraft(vin: String)

    /** Removes all saved custom car photos and drafts for [vin]. */
    suspend fun deletePhotos(vin: String)
}

class AndroidCarPhotoProcessor(
    private val appContext: Context,
) : CarPhotoProcessor {

    private companion object {
        const val MAX_DIMENSION_PX = 1600
    }

    private fun photosDir(): File = File(appContext.filesDir, "car_photos").apply { mkdirs() }

    private fun safeKey(vin: String): String =
        vin.filter { it.isLetterOrDigit() }.ifBlank { "vehicle" }

    override fun existingCutoutBasePath(vin: String): String? {
        val file = File(photosDir(), "${safeKey(vin)}_cutout_base.jpg")
        return file.takeIf { it.exists() }?.absolutePath
    }

    override suspend fun stageDraftPhoto(vin: String, sourceUri: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val bitmap = decodeAndNormalizeUri(Uri.parse(sourceUri))
                    ?: error("Could not decode the selected image.")
                val key = safeKey(vin)
                val draftFile = File(photosDir(), "${key}_draft.jpg")
                FileOutputStream(draftFile).use { stream ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 92, stream)
                }
                File(photosDir(), "${key}_draft_cutout.png").delete()
                File(photosDir(), "${key}_draft_base.jpg").delete()
                draftFile.absolutePath
            }
        }

    override suspend fun removeBackground(
        vin: String,
        sourcePath: String,
        cropRect: NormalizedCropRect,
        isDraft: Boolean,
    ): Result<CutoutPreviewResult> = withContext(Dispatchers.Default) {
        runCatching {
            val decoded = BitmapFactory.decodeFile(sourcePath)
                ?: error("Source car photo is missing.")
            val source = cropBitmapNormalized(decoded, cropRect)
            val options = SubjectSegmenterOptions.Builder()
                .enableForegroundBitmap()
                .build()
            val segmenter = SubjectSegmentation.getClient(options)
            try {
                val input = InputImage.fromBitmap(source, 0)
                val result = segmenter.process(input).await()
                val foreground = result.foregroundBitmap
                    ?: error("Could not isolate the vehicle from the background.")
                val key = safeKey(vin)
                val outFile = File(photosDir(), "${key}${if (isDraft) "_draft_cutout.png" else "_cutout.png"}")
                val baseFile = File(photosDir(), "${key}${if (isDraft) "_draft_base.jpg" else "_cutout_base.jpg"}")
                withContext(Dispatchers.IO) {
                    // Save 1:1 pixel-aligned RGB base alongside untrimmed foreground so Restore brush aligns exactly
                    FileOutputStream(baseFile).use { stream ->
                        source.compress(Bitmap.CompressFormat.JPEG, 92, stream)
                    }
                    FileOutputStream(outFile).use { stream ->
                        foreground.compress(Bitmap.CompressFormat.PNG, 100, stream)
                    }
                }
                CutoutPreviewResult(
                    cutoutPath = outFile.absolutePath,
                    alignedBasePath = baseFile.absolutePath,
                )
            } finally {
                segmenter.close()
            }
        }
    }

    override suspend fun commitEditedPhoto(
        vin: String,
        sourcePath: String,
        cropRect: NormalizedCropRect,
        removeBackground: Boolean,
        previewCutoutPath: String?,
        alignedBasePath: String?,
        maskStrokes: List<MaskBrushStroke>,
    ): Result<CustomCarPhoto> = withContext(Dispatchers.IO) {
        runCatching {
            val key = safeKey(vin)
            val origOut = File(photosDir(), "${key}_orig.jpg")
            val cutoutOut = File(photosDir(), "${key}_cutout.png")
            val cutoutBaseOut = File(photosDir(), "${key}_cutout_base.jpg")
            val draftFile = File(photosDir(), "${key}_draft.jpg")
            val draftCutoutFile = File(photosDir(), "${key}_draft_cutout.png")
            val draftBaseFile = File(photosDir(), "${key}_draft_base.jpg")

            val sourceBitmap = BitmapFactory.decodeFile(sourcePath)
                ?: error("Edited car photo could not be read.")

            val hasManualErase = maskStrokes.any { it.action == MaskBrushAction.ERASE }
            val producesTransparentCutout = removeBackground || hasManualErase

            val finalCutoutPath: String?
            if (producesTransparentCutout) {
                // Keep clean source image as original so re-editing later can switch back to opaque photo
                if (sourcePath != origOut.absolutePath) {
                    FileOutputStream(origOut).use { stream ->
                        sourceBitmap.compress(Bitmap.CompressFormat.JPEG, 92, stream)
                    }
                }
                val baseBitmap = alignedBasePath?.let { File(it) }?.takeIf { it.exists() }
                    ?.let { BitmapFactory.decodeFile(it.absolutePath) }
                    ?: sourceBitmap
                val startingBitmap = if (removeBackground) {
                    val cutoutFile = previewCutoutPath?.let { File(it) }?.takeIf { it.exists() }
                    if (cutoutFile != null) {
                        BitmapFactory.decodeFile(cutoutFile.absolutePath)
                            ?: error("Could not read background-removed preview.")
                    } else {
                        val generated = removeBackground(vin, sourcePath, cropRect, isDraft = false).getOrThrow()
                        BitmapFactory.decodeFile(generated.cutoutPath)
                            ?: error("Could not decode generated cutout.")
                    }
                } else {
                    sourceBitmap
                }

                val masked = applyMaskStrokes(baseBitmap, startingBitmap, maskStrokes)
                val croppedMasked = cropBitmapNormalized(masked, cropRect)
                val croppedBase = cropBitmapNormalized(
                    if (baseBitmap.width == masked.width && baseBitmap.height == masked.height) {
                        baseBitmap
                    } else {
                        Bitmap.createScaledBitmap(baseBitmap, masked.width, masked.height, true)
                    },
                    cropRect,
                )

                val trimBounds = computeTrimTransparentBounds(croppedMasked)
                val finalCutout = if (trimBounds != null) {
                    Bitmap.createBitmap(
                        croppedMasked,
                        trimBounds.x,
                        trimBounds.y,
                        trimBounds.width,
                        trimBounds.height,
                    )
                } else {
                    croppedMasked
                }
                val finalAlignedBase = if (trimBounds != null) {
                    Bitmap.createBitmap(
                        croppedBase,
                        trimBounds.x.coerceIn(0, (croppedBase.width - 1).coerceAtLeast(0)),
                        trimBounds.y.coerceIn(0, (croppedBase.height - 1).coerceAtLeast(0)),
                        trimBounds.width.coerceIn(1, (croppedBase.width - trimBounds.x).coerceAtLeast(1)),
                        trimBounds.height.coerceIn(1, (croppedBase.height - trimBounds.y).coerceAtLeast(1)),
                    )
                } else {
                    croppedBase
                }

                FileOutputStream(cutoutOut).use { stream ->
                    finalCutout.compress(Bitmap.CompressFormat.PNG, 100, stream)
                }
                FileOutputStream(cutoutBaseOut).use { stream ->
                    finalAlignedBase.compress(Bitmap.CompressFormat.JPEG, 92, stream)
                }
                finalCutoutPath = cutoutOut.absolutePath
            } else {
                val croppedOrig = cropBitmapNormalized(sourceBitmap, cropRect)
                FileOutputStream(origOut).use { stream ->
                    croppedOrig.compress(Bitmap.CompressFormat.JPEG, 92, stream)
                }
                if (!cropRect.isFullImage || sourcePath != origOut.absolutePath) {
                    cutoutOut.delete()
                    cutoutBaseOut.delete()
                    finalCutoutPath = null
                } else {
                    finalCutoutPath = cutoutOut.takeIf { it.exists() }?.absolutePath
                }
            }

            draftFile.delete()
            draftCutoutFile.delete()
            draftBaseFile.delete()

            CustomCarPhoto(
                originalPath = origOut.absolutePath,
                cutoutPath = finalCutoutPath,
                removeBackground = producesTransparentCutout && !finalCutoutPath.isNullOrBlank(),
                updatedAtMs = System.currentTimeMillis(),
            )
        }
    }

    override suspend fun discardDraft(vin: String) {
        withContext(Dispatchers.IO) {
            val key = safeKey(vin)
            File(photosDir(), "${key}_draft.jpg").delete()
            File(photosDir(), "${key}_draft_cutout.png").delete()
            File(photosDir(), "${key}_draft_base.jpg").delete()
        }
    }

    override suspend fun deletePhotos(vin: String) {
        withContext(Dispatchers.IO) {
            val key = safeKey(vin)
            File(photosDir(), "${key}_orig.jpg").delete()
            File(photosDir(), "${key}_cutout.png").delete()
            File(photosDir(), "${key}_cutout_base.jpg").delete()
            File(photosDir(), "${key}_draft.jpg").delete()
            File(photosDir(), "${key}_draft_cutout.png").delete()
            File(photosDir(), "${key}_draft_base.jpg").delete()
        }
    }

    private fun cropBitmapNormalized(bitmap: Bitmap, cropRect: NormalizedCropRect): Bitmap {
        val valid = cropRect.coerceValid()
        if (valid.isFullImage) return bitmap
        val x = (valid.left * bitmap.width).roundToInt().coerceIn(0, (bitmap.width - 1).coerceAtLeast(0))
        val y = (valid.top * bitmap.height).roundToInt().coerceIn(0, (bitmap.height - 1).coerceAtLeast(0))
        val w = ((valid.right - valid.left) * bitmap.width).roundToInt()
            .coerceIn(1, (bitmap.width - x).coerceAtLeast(1))
        val h = ((valid.bottom - valid.top) * bitmap.height).roundToInt()
            .coerceIn(1, (bitmap.height - y).coerceAtLeast(1))
        return Bitmap.createBitmap(bitmap, x, y, w, h)
    }

    private fun decodeAndNormalizeUri(uri: Uri): Bitmap? {
        val resolver = appContext.contentResolver
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, boundsOpts) }
        val srcW = boundsOpts.outWidth
        val srcH = boundsOpts.outHeight
        if (srcW <= 0 || srcH <= 0) return null

        var sampleSize = 1
        while (max(srcW, srcH) / sampleSize > MAX_DIMENSION_PX * 2) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val raw = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, decodeOpts) }
            ?: return null

        val orientation = resolver.openInputStream(uri)?.use { stream ->
            runCatching {
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        } ?: ExifInterface.ORIENTATION_NORMAL

        val rotationDegrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        val scale = (MAX_DIMENSION_PX.toFloat() / max(raw.width, raw.height).toFloat()).coerceAtMost(1f)
        if (rotationDegrees == 0f && scale >= 0.99f) return raw

        val matrix = Matrix().apply {
            if (rotationDegrees != 0f) postRotate(rotationDegrees)
            if (scale < 0.99f) postScale(scale, scale)
        }
        return Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
    }

    private data class PixelTrimRect(val x: Int, val y: Int, val width: Int, val height: Int)

    private fun computeTrimTransparentBounds(bitmap: Bitmap): PixelTrimRect? {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1
        for (y in 0 until h) {
            val rowOffset = y * w
            for (x in 0 until w) {
                val alpha = (pixels[rowOffset + x] ushr 24) and 0xFF
                if (alpha > 16) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        if (maxX <= minX || maxY <= minY) return null
        val pad = max(8, min(w, h) / 40)
        val x0 = (minX - pad).coerceAtLeast(0)
        val y0 = (minY - pad).coerceAtLeast(0)
        val x1 = (maxX + pad).coerceAtMost(w - 1)
        val y1 = (maxY + pad).coerceAtMost(h - 1)
        return PixelTrimRect(x0, y0, x1 - x0 + 1, y1 - y0 + 1)
    }
}
