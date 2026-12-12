package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class ScanFilterMode(
    val code: String,
    val label: String,
    val shortLabel: String,
) {
    ORIGINAL(
        code = "ORIGINAL",
        label = "Original",
        shortLabel = "Original",
    ),
    MAGIC_COLOR(
        code = "MAGIC_COLOR",
        label = "High-Contrast Magic Color",
        shortLabel = "Magic Color",
    ),
    BW_DOCUMENT(
        code = "BW_DOCUMENT",
        label = "Black & White Document",
        shortLabel = "B&W Document",
    );

    companion object {
        fun fromCode(raw: String?): ScanFilterMode =
            entries.firstOrNull { it.code.equals(raw?.trim(), ignoreCase = true) } ?: ORIGINAL
    }
}

data class IntCropRect(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int,
)

data class NormalizedCropRect(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 1f,
    val bottom: Float = 1f,
) {
    fun normalized(): NormalizedCropRect {
        val clampedLeft = left.coerceIn(0f, 1f - MIN_CROP_FRACTION)
        val clampedTop = top.coerceIn(0f, 1f - MIN_CROP_FRACTION)
        val clampedRight = right.coerceIn(clampedLeft + MIN_CROP_FRACTION, 1f)
        val clampedBottom = bottom.coerceIn(clampedTop + MIN_CROP_FRACTION, 1f)
        return NormalizedCropRect(
            left = clampedLeft,
            top = clampedTop,
            right = clampedRight,
            bottom = clampedBottom,
        )
    }

    fun isFullFrame(): Boolean {
        val norm = normalized()
        return norm.left <= 0.005f &&
            norm.top <= 0.005f &&
            norm.right >= 0.995f &&
            norm.bottom >= 0.995f
    }

    fun toPixelRect(bitmapWidth: Int, bitmapHeight: Int): IntCropRect {
        val safeW = max(1, bitmapWidth)
        val safeH = max(1, bitmapHeight)
        val norm = normalized()
        val leftPx = (norm.left * safeW).roundToInt().coerceIn(0, max(0, safeW - 1))
        val topPx = (norm.top * safeH).roundToInt().coerceIn(0, max(0, safeH - 1))
        val rightPx = (norm.right * safeW).roundToInt().coerceIn(leftPx + 1, safeW)
        val bottomPx = (norm.bottom * safeH).roundToInt().coerceIn(topPx + 1, safeH)
        return IntCropRect(
            left = leftPx,
            top = topPx,
            width = max(1, rightPx - leftPx),
            height = max(1, bottomPx - topPx),
        )
    }

    companion object {
        const val MIN_CROP_FRACTION = 0.12f
        val FULL = NormalizedCropRect(0f, 0f, 1f, 1f)
    }
}

object DocumentScanImageProcessor {

    fun normalizeQuarterTurns(turns: Int): Int = ((turns % 4) + 4) % 4

    fun decodeOrientedBitmap(
        context: Context,
        uri: Uri,
        maxDimensionPx: Int = 1800,
    ): Bitmap? {
        val resolver = context.contentResolver

        val exifOrientation = runCatching {
            resolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
            }
        }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL

        val boundsOpts = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        }
        val rawWidth = boundsOpts.outWidth
        val rawHeight = boundsOpts.outHeight
        if (rawWidth <= 0 || rawHeight <= 0) return null

        val sampleSize = calculateInSampleSize(
            width = rawWidth,
            height = rawHeight,
            maxDimensionPx = maxDimensionPx,
        )
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: return null

        val oriented = applyExifOrientation(decoded, exifOrientation)
        if (oriented !== decoded && !decoded.isRecycled) {
            decoded.recycle()
        }
        return scaleDownIfNeeded(oriented, maxDimensionPx)
    }

    fun decodeFileBitmap(
        filePath: String,
        maxDimensionPx: Int = 1800,
    ): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        BitmapFactory.decodeFile(filePath, boundsOpts)
        val rawWidth = boundsOpts.outWidth
        val rawHeight = boundsOpts.outHeight
        if (rawWidth <= 0 || rawHeight <= 0) return null

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = calculateInSampleSize(rawWidth, rawHeight, maxDimensionPx)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeFile(filePath, decodeOpts) ?: return null
        return scaleDownIfNeeded(decoded, maxDimensionPx)
    }

    fun compressImageFileForChatShare(
        imageFile: File,
        maxLongEdgePx: Int = SharedScanUtils.SHARED_SCAN_LONG_EDGE_PX,
        maxBytes: Int = SharedScanUtils.MAX_SHARED_SCAN_PAGE_BYTES,
    ): Result<CompressedScanPage> {
        if (!imageFile.exists() || !imageFile.isFile) {
            return Result.failure(IllegalStateException("Private scan image file is missing on this device."))
        }
        val bitmap = decodeFileBitmap(
            filePath = imageFile.absolutePath,
            maxDimensionPx = maxLongEdgePx,
        ) ?: return Result.failure(IllegalStateException("Unable to decode scanned image for sharing."))

        return try {
            val w = max(1, bitmap.width)
            val h = max(1, bitmap.height)
            SharedScanUtils.compressJpegUnderLimit(
                maxBytes = maxBytes,
            ) { quality ->
                ByteArrayOutputStream().use { out ->
                    val ok = bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
                    check(ok) { "Failed to encode JPEG image for Team Chat sharing." }
                    out.toByteArray()
                }
            }.map { (bytes, qualityUsed) ->
                CompressedScanPage(
                    jpegBytes = bytes,
                    width = w,
                    height = h,
                    qualityUsed = qualityUsed,
                )
            }
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            if (!bitmap.isRecycled) {
                bitmap.recycle()
            }
        }
    }

    fun rotateBitmapQuarterTurns(source: Bitmap, quarterTurns: Int): Bitmap {
        val turns = normalizeQuarterTurns(quarterTurns)
        if (turns == 0) return source.copy(Bitmap.Config.ARGB_8888, false)
        val matrix = Matrix().apply { postRotate(turns * 90f) }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    fun cropBitmap(source: Bitmap, cropRect: NormalizedCropRect): Bitmap {
        if (cropRect.isFullFrame()) {
            return source.copy(Bitmap.Config.ARGB_8888, false)
        }
        val rect = cropRect.toPixelRect(source.width, source.height)
        return Bitmap.createBitmap(source, rect.left, rect.top, rect.width, rect.height)
    }

    fun processScanForSave(
        source: Bitmap,
        quarterTurns: Int,
        cropRect: NormalizedCropRect,
        filterMode: ScanFilterMode,
        maxOutputDimPx: Int = 1800,
    ): Bitmap {
        val rotated = rotateBitmapQuarterTurns(source, quarterTurns)
        val cropped = try {
            cropBitmap(rotated, cropRect)
        } finally {
            if (rotated !== source && !rotated.isRecycled) {
                rotated.recycle()
            }
        }
        val scaled = scaleDownIfNeeded(cropped, maxOutputDimPx)
        val filtered = try {
            applyScanFilter(scaled, filterMode)
        } finally {
            if (scaled !== cropped && !scaled.isRecycled) {
                scaled.recycle()
            }
            if (!cropped.isRecycled) {
                cropped.recycle()
            }
        }
        return filtered
    }

    fun applyScanFilter(
        source: Bitmap,
        filterMode: ScanFilterMode,
    ): Bitmap {
        if (filterMode == ScanFilterMode.ORIGINAL) {
            return source.copy(Bitmap.Config.ARGB_8888, false)
        }

        val width = max(1, source.width)
        val height = max(1, source.height)
        val count = width * height
        val pixels = IntArray(count)
        source.getPixels(pixels, 0, width, 0, 0, width, height)

        when (filterMode) {
            ScanFilterMode.ORIGINAL -> Unit
            ScanFilterMode.MAGIC_COLOR -> applyMagicColorInPlace(pixels, width, height)
            ScanFilterMode.BW_DOCUMENT -> applyBwDocumentInPlace(pixels, width, height)
        }

        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, width, 0, 0, width, height)
        }
    }

    internal fun applyMagicColorInPlace(
        pixels: IntArray,
        width: Int,
        height: Int,
    ) {
        val integral = buildLuminanceIntegral(pixels, width, height)
        val radius = max(14, min(width, height) / 24)
        val wPlus1 = width + 1

        for (y in 0 until height) {
            val y0 = max(0, y - radius)
            val y1 = min(height - 1, y + radius)
            val rowOffset = y * width
            val topSumOffset = y0 * wPlus1
            val bottomSumOffset = (y1 + 1) * wPlus1

            for (x in 0 until width) {
                val x0 = max(0, x - radius)
                val x1 = min(width - 1, x + radius)
                val area = (x1 - x0 + 1) * (y1 - y0 + 1)
                val localSum = integral[bottomSumOffset + x1 + 1] -
                    integral[topSumOffset + x1 + 1] -
                    integral[bottomSumOffset + x0] +
                    integral[topSumOffset + x0]
                val localMean = (localSum / area).toInt().coerceIn(1, 255)

                val idx = rowOffset + x
                val c = pixels[idx]
                val a = (c ushr 24) and 0xFF
                val r = (c ushr 16) and 0xFF
                val g = (c ushr 8) and 0xFF
                val b = c and 0xFF

                val lum = ((77 * r + 150 * g + 29 * b) shr 8)
                val maxCh = max(r, max(g, b))
                val minCh = min(r, min(g, b))
                val chroma = maxCh - minCh

                // Normalize uneven paper illumination toward clean bright white while boosting ink/color contrast
                val paperGain = 248f / max(96, localMean).toFloat()
                var nr = (r * paperGain).roundToInt().coerceIn(0, 255)
                var ng = (g * paperGain).roundToInt().coerceIn(0, 255)
                var nb = (b * paperGain).roundToInt().coerceIn(0, 255)

                // Crisp contrast curve around midtones + gentle saturation boost for colored stamps/text
                val avg = (nr + ng + nb) / 3f
                val satFactor = if (chroma > 18) 1.24f else 1.04f
                nr = (avg + (nr - avg) * satFactor).roundToInt()
                ng = (avg + (ng - avg) * satFactor).roundToInt()
                nb = (avg + (nb - avg) * satFactor).roundToInt()

                val isPaperBackground = lum >= localMean - 6 && chroma < 24 && lum > 110
                if (isPaperBackground) {
                    nr = max(nr, 246)
                    ng = max(ng, 246)
                    nb = max(nb, 246)
                } else {
                    val contrast = 1.38f
                    val pivot = 148f
                    nr = ((nr - pivot) * contrast + pivot).roundToInt().coerceIn(0, 255)
                    ng = ((ng - pivot) * contrast + pivot).roundToInt().coerceIn(0, 255)
                    nb = ((nb - pivot) * contrast + pivot).roundToInt().coerceIn(0, 255)
                }

                pixels[idx] = (a shl 24) or
                    (nr.coerceIn(0, 255) shl 16) or
                    (ng.coerceIn(0, 255) shl 8) or
                    nb.coerceIn(0, 255)
            }
        }
    }

    internal fun applyBwDocumentInPlace(
        pixels: IntArray,
        width: Int,
        height: Int,
    ) {
        val integral = buildLuminanceIntegral(pixels, width, height)
        val radius = max(12, min(width, height) / 28)
        val wPlus1 = width + 1

        for (y in 0 until height) {
            val y0 = max(0, y - radius)
            val y1 = min(height - 1, y + radius)
            val rowOffset = y * width
            val topSumOffset = y0 * wPlus1
            val bottomSumOffset = (y1 + 1) * wPlus1

            for (x in 0 until width) {
                val x0 = max(0, x - radius)
                val x1 = min(width - 1, x + radius)
                val area = (x1 - x0 + 1) * (y1 - y0 + 1)
                val localSum = integral[bottomSumOffset + x1 + 1] -
                    integral[topSumOffset + x1 + 1] -
                    integral[bottomSumOffset + x0] +
                    integral[topSumOffset + x0]
                val localMean = (localSum / area).toInt()

                val idx = rowOffset + x
                val c = pixels[idx]
                val a = (c ushr 24) and 0xFF
                val r = (c ushr 16) and 0xFF
                val g = (c ushr 8) and 0xFF
                val b = c and 0xFF
                val lum = (77 * r + 150 * g + 29 * b) shr 8

                val threshold = min(215, (localMean * 0.87f).roundToInt() - 4)
                val outTone = when {
                    lum <= 42 -> 12
                    lum >= 228 -> 255
                    lum < threshold -> {
                        val depth = ((threshold - lum) * 3).coerceIn(0, 240)
                        (210 - depth).coerceIn(14, 140)
                    }
                    else -> 255
                }
                pixels[idx] = (a shl 24) or (outTone shl 16) or (outTone shl 8) or outTone
            }
        }
    }

    private fun buildLuminanceIntegral(
        pixels: IntArray,
        width: Int,
        height: Int,
    ): LongArray {
        val wPlus1 = width + 1
        val integral = LongArray(wPlus1 * (height + 1))
        for (y in 0 until height) {
            var rowSum = 0L
            val pixelRow = y * width
            val prevIntegralRow = y * wPlus1
            val currIntegralRow = (y + 1) * wPlus1
            for (x in 0 until width) {
                val c = pixels[pixelRow + x]
                val r = (c ushr 16) and 0xFF
                val g = (c ushr 8) and 0xFF
                val b = c and 0xFF
                val lum = ((77 * r + 150 * g + 29 * b) shr 8).toLong()
                rowSum += lum
                integral[currIntegralRow + x + 1] = integral[prevIntegralRow + x + 1] + rowSum
            }
        }
        return integral
    }

    fun calculateInSampleSize(
        width: Int,
        height: Int,
        maxDimensionPx: Int,
    ): Int {
        var inSampleSize = 1
        val maxSide = max(width, height)
        while (maxSide / (inSampleSize * 2) >= maxDimensionPx) {
            inSampleSize *= 2
        }
        return max(1, inSampleSize)
    }

    private fun scaleDownIfNeeded(
        bitmap: Bitmap,
        maxDimensionPx: Int,
    ): Bitmap {
        val maxSide = max(bitmap.width, bitmap.height)
        if (maxSide <= maxDimensionPx) return bitmap
        val ratio = maxDimensionPx.toFloat() / maxSide.toFloat()
        val targetW = max(1, (bitmap.width * ratio).roundToInt())
        val targetH = max(1, (bitmap.height * ratio).roundToInt())
        val scaled = Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
        if (scaled !== bitmap && !bitmap.isRecycled) {
            bitmap.recycle()
        }
        return scaled
    }

    private fun applyExifOrientation(
        bitmap: Bitmap,
        orientation: Int,
    ): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.preScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.preScale(-1f, 1f)
            }
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }
}
