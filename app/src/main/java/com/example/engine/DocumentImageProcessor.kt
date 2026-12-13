package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import android.util.Base64
import com.example.model.EnhancementFilter
import com.example.model.NormalizedPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class EdgeDetectionResult(
    val corners: List<NormalizedPoint>,
    val confidence: Float
)

object DocumentImageProcessor {

    private fun scansDir(context: Context): File =
        File(context.filesDir, "scans").apply { mkdirs() }

    suspend fun copyUriToLocalImage(context: Context, uri: Uri): File? = withContext(Dispatchers.IO) {
        try {
            val bitmap = decodeSampledBitmapFromUri(context, uri, 2200, 2200) ?: return@withContext null
            val outFile = File(scansDir(context), "scan_${UUID.randomUUID()}.jpg")
            FileOutputStream(outFile).use { fos ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 92, fos)
            }
            bitmap.recycle()
            outFile
        } catch (_: Exception) {
            null
        }
    }

    fun saveBitmapToScanFile(context: Context, bitmap: Bitmap, quality: Int = 92, prefix: String = "proc"): File {
        val outFile = File(scansDir(context), "${prefix}_${UUID.randomUUID()}.jpg")
        FileOutputStream(outFile).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, fos)
        }
        return outFile
    }

    fun decodeSampledBitmap(path: String, maxWidth: Int = 1800, maxHeight: Int = 1800): Bitmap? {
        val file = File(path)
        if (!file.exists()) return null
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, options)
        options.inSampleSize = calculateInSampleSize(options, maxWidth, maxHeight)
        options.inJustDecodeBounds = false
        options.inPreferredConfig = Bitmap.Config.ARGB_8888
        return BitmapFactory.decodeFile(path, options)
    }

    private fun decodeSampledBitmapFromUri(context: Context, uri: Uri, maxWidth: Int, maxHeight: Int): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        }
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = calculateInSampleSize(boundsOpts, maxWidth, maxHeight)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        }
    }

    private fun calculateInSampleSize(options: BitmapFactory.Options, reqWidth: Int, reqHeight: Int): Int {
        val (height, width) = options.outHeight to options.outWidth
        var inSampleSize = 1
        if (height > reqHeight || width > reqWidth) {
            val halfHeight = height / 2
            val halfWidth = width / 2
            while (halfHeight / inSampleSize >= reqHeight && halfWidth / inSampleSize >= reqWidth) {
                inSampleSize *= 2
            }
        }
        return max(1, inSampleSize)
    }

    fun detectDocumentCorners(bitmap: Bitmap): EdgeDetectionResult {
        val targetW = 140
        val targetH = max(80, (bitmap.height.toFloat() / max(1, bitmap.width) * targetW).roundToInt())
        val small = Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
        val pixels = IntArray(targetW * targetH)
        small.getPixels(pixels, 0, targetW, 0, 0, targetW, targetH)
        if (small != bitmap) small.recycle()

        val lum = IntArray(targetW * targetH)
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            lum[i] = (r * 30 + g * 59 + b * 11) / 100
        }

        // Compute horizontal & vertical edge gradients
        val grad = IntArray(targetW * targetH)
        var strongCount = 0
        for (y in 1 until targetH - 1) {
            val row = y * targetW
            for (x in 1 until targetW - 1) {
                val gx = abs(lum[row + x + 1] - lum[row + x - 1])
                val gy = abs(lum[(y + 1) * targetW + x] - lum[(y - 1) * targetW + x])
                val g = gx + gy
                grad[row + x] = g
                if (g > 45) strongCount++
            }
        }

        // Scan inward from each quadrant to find document corner transitions
        fun findCorner(xRange: IntProgression, yRange: IntProgression): NormalizedPoint {
            var bestScore = -1f
            var bestX = xRange.first
            var bestY = yRange.first
            val cx = targetW * 0.5f
            val cy = targetH * 0.5f

            for (y in yRange) {
                for (x in xRange) {
                    val g = grad[y * targetW + x]
                    if (g > 42) {
                        val distFromCenter = hypot((x - cx).toDouble(), (y - cy).toDouble()).toFloat()
                        val score = g * 0.6f + distFromCenter * 1.4f
                        if (score > bestScore) {
                            bestScore = score
                            bestX = x
                            bestY = y
                        }
                    }
                }
            }
            return if (bestScore > 0f) {
                NormalizedPoint(
                    (bestX.toFloat() / targetW).coerceIn(0.03f, 0.97f),
                    (bestY.toFloat() / targetH).coerceIn(0.03f, 0.97f)
                )
            } else {
                NormalizedPoint(
                    (xRange.first.toFloat() / targetW).coerceIn(0.08f, 0.92f),
                    (yRange.first.toFloat() / targetH).coerceIn(0.08f, 0.92f)
                )
            }
        }

        val halfW = targetW / 2
        val halfH = targetH / 2
        val tl = findCorner(4 until halfW, 4 until halfH)
        val tr = findCorner((targetW - 5) downTo halfW, 4 until halfH)
        val br = findCorner((targetW - 5) downTo halfW, (targetH - 5) downTo halfH)
        val bl = findCorner(4 until halfW, (targetH - 5) downTo halfH)

        // Check geometric sanity (quadrilateral area & convexity)
        val widthTop = tr.x - tl.x
        val widthBot = br.x - bl.x
        val heightLeft = bl.y - tl.y
        val heightRight = br.y - tr.y
        val validQuad = widthTop > 0.30f && widthBot > 0.30f && heightLeft > 0.30f && heightRight > 0.30f

        val edgeDensity = strongCount.toFloat() / (targetW * targetH)
        val confidence = if (validQuad) (edgeDensity * 8f).coerceIn(0.25f, 0.98f) else 0.15f

        val finalCorners = if (validQuad) {
            listOf(tl, tr, br, bl)
        } else {
            listOf(
                NormalizedPoint(0.08f, 0.08f),
                NormalizedPoint(0.92f, 0.08f),
                NormalizedPoint(0.92f, 0.92f),
                NormalizedPoint(0.08f, 0.92f)
            )
        }
        return EdgeDetectionResult(finalCorners, confidence)
    }

    fun warpPerspective(
        source: Bitmap,
        corners: List<NormalizedPoint>,
        rotationDegrees: Int = 0
    ): Bitmap {
        val pts = if (corners.size == 4) corners else listOf(
            NormalizedPoint(0f, 0f),
            NormalizedPoint(1f, 0f),
            NormalizedPoint(1f, 1f),
            NormalizedPoint(0f, 1f)
        )
        val w = source.width.toFloat()
        val h = source.height.toFloat()

        val srcPts = floatArrayOf(
            pts[0].x * w, pts[0].y * h,
            pts[1].x * w, pts[1].y * h,
            pts[2].x * w, pts[2].y * h,
            pts[3].x * w, pts[3].y * h
        )

        val topW = hypot((srcPts[2] - srcPts[0]).toDouble(), (srcPts[3] - srcPts[1]).toDouble())
        val botW = hypot((srcPts[4] - srcPts[6]).toDouble(), (srcPts[5] - srcPts[7]).toDouble())
        val leftH = hypot((srcPts[6] - srcPts[0]).toDouble(), (srcPts[7] - srcPts[1]).toDouble())
        val rightH = hypot((srcPts[4] - srcPts[2]).toDouble(), (srcPts[5] - srcPts[3]).toDouble())

        val dstW = max(200, max(topW, botW).roundToInt()).coerceAtMost(2000)
        val dstH = max(200, max(leftH, rightH).roundToInt()).coerceAtMost(2600)

        val dstPts = floatArrayOf(
            0f, 0f,
            dstW.toFloat(), 0f,
            dstW.toFloat(), dstH.toFloat(),
            0f, dstH.toFloat()
        )

        val matrix = Matrix()
        matrix.setPolyToPoly(srcPts, 0, dstPts, 0, 4)

        val warped = Bitmap.createBitmap(dstW, dstH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(warped)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(source, matrix, paint)

        val normRot = ((rotationDegrees % 360) + 360) % 360
        if (normRot == 0) return warped

        val rotMatrix = Matrix().apply { postRotate(normRot.toFloat()) }
        val rotated = Bitmap.createBitmap(warped, 0, 0, warped.width, warped.height, rotMatrix, true)
        if (rotated != warped) warped.recycle()
        return rotated
    }

    suspend fun applyEnhancement(
        source: Bitmap,
        filter: EnhancementFilter,
        brightness: Float = 0f,
        contrast: Float = 1.0f,
        sharpness: Float = 0f
    ): Bitmap = withContext(Dispatchers.Default) {
        val w = source.width
        val h = source.height
        var working = when (filter) {
            EnhancementFilter.ORIGINAL -> source.copy(Bitmap.Config.ARGB_8888, true)
            EnhancementFilter.GRAYSCALE -> applyColorMatrix(source, saturation = 0f, contrast = 1.15f, brightness = 8f)
            EnhancementFilter.HIGH_CONTRAST -> applyColorMatrix(source, saturation = 1.05f, contrast = 1.48f, brightness = -12f)
            EnhancementFilter.AUTO_ENHANCE -> {
                val deshadowed = removeShadowsAndNormalize(source, strength = 0.55f)
                val enhanced = applyColorMatrix(deshadowed, saturation = 1.15f, contrast = 1.24f, brightness = 6f)
                deshadowed.recycle()
                enhanced
            }
            EnhancementFilter.MAGIC_COLOR -> {
                val deshadowed = removeShadowsAndNormalize(source, strength = 0.75f)
                val magic = applyColorMatrix(deshadowed, saturation = 1.45f, contrast = 1.32f, brightness = 10f)
                deshadowed.recycle()
                magic
            }
            EnhancementFilter.DOC_CLARITY -> {
                val deshadowed = removeShadowsAndNormalize(source, strength = 0.85f)
                val clear = applyColorMatrix(deshadowed, saturation = 1.05f, contrast = 1.38f, brightness = 12f)
                deshadowed.recycle()
                val sharp = applySharpen(clear, 0.55f)
                clear.recycle()
                sharp
            }
            EnhancementFilter.REMOVE_SHADOWS -> removeShadowsAndNormalize(source, strength = 0.95f)
            EnhancementFilter.BLACK_WHITE -> adaptiveThresholdScan(source)
            EnhancementFilter.REMOVE_NOISE -> applyDenoise(source)
        }

        if (abs(brightness) > 0.5f || abs(contrast - 1.0f) > 0.02f) {
            val adjusted = applyColorMatrix(working, saturation = 1f, contrast = contrast, brightness = brightness)
            if (adjusted != working) working.recycle()
            working = adjusted
        }

        if (sharpness > 0.05f) {
            val sharpened = applySharpen(working, sharpness.coerceIn(0f, 1.5f))
            if (sharpened != working) working.recycle()
            working = sharpened
        }

        working
    }

    private fun applyColorMatrix(
        src: Bitmap,
        saturation: Float,
        contrast: Float,
        brightness: Float
    ): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val cm = ColorMatrix()
        if (abs(saturation - 1f) > 0.01f) {
            val satMatrix = ColorMatrix().apply { setSaturation(saturation) }
            cm.postConcat(satMatrix)
        }
        val translate = (-0.5f * contrast + 0.5f) * 255f + brightness
        val contrastMatrix = ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, translate,
                0f, contrast, 0f, 0f, translate,
                0f, 0f, contrast, 0f, translate,
                0f, 0f, 0f, 1f, 0f
            )
        )
        cm.postConcat(contrastMatrix)
        val paint = Paint().apply { colorFilter = ColorMatrixColorFilter(cm) }
        canvas.drawBitmap(src, 0f, 0f, paint)
        return out
    }

    private fun removeShadowsAndNormalize(src: Bitmap, strength: Float): Bitmap {
        val w = src.width
        val h = src.height
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)

        val lum = IntArray(w * h)
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            lum[i] = max(r, max(g, b))
        }

        // Fast integral image for local illumination estimation
        val integral = LongArray((w + 1) * (h + 1))
        for (y in 1..h) {
            var rowSum = 0L
            for (x in 1..w) {
                rowSum += lum[(y - 1) * w + (x - 1)]
                integral[y * (w + 1) + x] = integral[(y - 1) * (w + 1) + x] + rowSum
            }
        }

        val radius = max(16, min(w, h) / 14)
        val outPixels = IntArray(w * h)
        for (y in 0 until h) {
            val y1 = max(0, y - radius)
            val y2 = min(h - 1, y + radius)
            for (x in 0 until w) {
                val x1 = max(0, x - radius)
                val x2 = min(w - 1, x + radius)
                val area = (x2 - x1 + 1) * (y2 - y1 + 1)
                val sum = integral[(y2 + 1) * (w + 1) + (x2 + 1)] -
                    integral[y1 * (w + 1) + (x2 + 1)] -
                    integral[(y2 + 1) * (w + 1) + x1] +
                    integral[y1 * (w + 1) + x1]
                val localBg = max(48f, sum.toFloat() / area)
                val gain = (245f / localBg).coerceIn(0.85f, 2.8f)
                val blendedGain = 1f + (gain - 1f) * strength

                val c = pixels[y * w + x]
                val r = (((c shr 16) and 0xFF) * blendedGain).roundToInt().coerceIn(0, 255)
                val g = (((c shr 8) and 0xFF) * blendedGain).roundToInt().coerceIn(0, 255)
                val b = ((c and 0xFF) * blendedGain).roundToInt().coerceIn(0, 255)
                outPixels[y * w + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return Bitmap.createBitmap(outPixels, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun adaptiveThresholdScan(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)

        val gray = IntArray(w * h)
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            gray[i] = (r * 30 + g * 59 + b * 11) / 100
        }

        val integral = LongArray((w + 1) * (h + 1))
        for (y in 1..h) {
            var rowSum = 0L
            for (x in 1..w) {
                rowSum += gray[(y - 1) * w + (x - 1)]
                integral[y * (w + 1) + x] = integral[(y - 1) * (w + 1) + x] + rowSum
            }
        }

        val radius = max(10, min(w, h) / 24)
        val outPixels = IntArray(w * h)
        for (y in 0 until h) {
            val y1 = max(0, y - radius)
            val y2 = min(h - 1, y + radius)
            for (x in 0 until w) {
                val x1 = max(0, x - radius)
                val x2 = min(w - 1, x + radius)
                val area = (x2 - x1 + 1) * (y2 - y1 + 1)
                val sum = integral[(y2 + 1) * (w + 1) + (x2 + 1)] -
                    integral[y1 * (w + 1) + (x2 + 1)] -
                    integral[(y2 + 1) * (w + 1) + x1] +
                    integral[y1 * (w + 1) + x1]
                val mean = sum.toFloat() / area
                val px = gray[y * w + x]
                val v = if (px < mean - 11f) 18 else 252
                outPixels[y * w + x] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
            }
        }
        return Bitmap.createBitmap(outPixels, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyDenoise(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)
        val out = pixels.clone()
        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                var sr = 0; var sg = 0; var sb = 0; var weightSum = 0
                val center = pixels[y * w + x]
                val cr = (center shr 16) and 0xFF
                val cg = (center shr 8) and 0xFF
                val cb = center and 0xFF
                for (dy in -1..1) {
                    for (dx in -1..1) {
                        val n = pixels[(y + dy) * w + (x + dx)]
                        val nr = (n shr 16) and 0xFF
                        val ng = (n shr 8) and 0xFF
                        val nb = n and 0xFF
                        val diff = abs(nr - cr) + abs(ng - cg) + abs(nb - cb)
                        val wgt = if (diff < 55) 2 else 0
                        if (wgt > 0) {
                            sr += nr * wgt; sg += ng * wgt; sb += nb * wgt; weightSum += wgt
                        }
                    }
                }
                if (weightSum > 0) {
                    out[y * w + x] = (0xFF shl 24) or ((sr / weightSum) shl 16) or ((sg / weightSum) shl 8) or (sb / weightSum)
                }
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applySharpen(src: Bitmap, amount: Float): Bitmap {
        val w = src.width
        val h = src.height
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)
        val out = pixels.clone()
        val k = amount.coerceIn(0f, 1.5f)
        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                val c = pixels[y * w + x]
                val top = pixels[(y - 1) * w + x]
                val bot = pixels[(y + 1) * w + x]
                val left = pixels[y * w + x - 1]
                val right = pixels[y * w + x + 1]

                fun sharpenChannel(shift: Int): Int {
                    val cv = (c shr shift) and 0xFF
                    val avg = (((top shr shift) and 0xFF) + ((bot shr shift) and 0xFF) +
                        ((left shr shift) and 0xFF) + ((right shr shift) and 0xFF)) / 4f
                    return (cv + k * (cv - avg)).roundToInt().coerceIn(0, 255)
                }
                out[y * w + x] = (0xFF shl 24) or (sharpenChannel(16) shl 16) or (sharpenChannel(8) shl 8) or sharpenChannel(0)
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    fun bitmapToThumbnailBase64(bitmap: Bitmap, maxDim: Int = 240): String {
        val ratio = min(maxDim.toFloat() / max(1, bitmap.width), maxDim.toFloat() / max(1, bitmap.height))
        val tw = max(40, (bitmap.width * ratio).roundToInt())
        val th = max(40, (bitmap.height * ratio).roundToInt())
        val thumb = Bitmap.createScaledBitmap(bitmap, tw, th, true)
        val baos = ByteArrayOutputStream()
        thumb.compress(Bitmap.CompressFormat.JPEG, 72, baos)
        if (thumb != bitmap) thumb.recycle()
        return Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
    }

    fun base64ToBitmap(base64: String): Bitmap? {
        if (base64.isBlank()) return null
        return try {
            val bytes = Base64.decode(base64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (_: Exception) {
            null
        }
    }
}
