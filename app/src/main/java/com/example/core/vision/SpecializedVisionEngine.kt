package com.example.core.vision

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import androidx.exifinterface.media.ExifInterface
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.objects.ObjectDetection
import com.google.mlkit.vision.objects.defaults.ObjectDetectorOptions
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

enum class IdPhotoBackground(val label: String, val argb: Int) {
    WHITE("Studio White", Color.WHITE),
    PASSPORT_BLUE("Passport Blue", Color.rgb(29, 78, 216)),
    VISA_RED("Visa Red", Color.rgb(220, 38, 38))
}

enum class IdPhotoRatio(val label: String, val ratio: Float) {
    US_2X2("US 2×2 in (1:1)", 1.0f),
    EU_35X45("EU 35×45 mm", 35f / 45f),
    CHINA_33X48("Visa 33×48 mm", 33f / 48f)
}

object SpecializedVisionEngine {

    private val barcodeScanner by lazy { BarcodeScanning.getClient() }
    private val selfieSegmenter by lazy {
        Segmentation.getClient(
            SelfieSegmenterOptions.Builder()
                .setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE)
                .build()
        )
    }
    private val objectDetector by lazy {
        ObjectDetection.getClient(
            ObjectDetectorOptions.Builder()
                .setDetectorMode(ObjectDetectorOptions.SINGLE_IMAGE_MODE)
                .enableMultipleObjects()
                .enableClassification()
                .build()
        )
    }

    /**
     * Module A.3: Book Scan Mode — splits dual-page spread along spine into two separate flattened pages.
     */
    fun splitBookSpread(spread: Bitmap): Pair<Bitmap, Bitmap> {
        val midX = spread.width / 2
        val spineMargin = (spread.width * 0.015f).toInt().coerceAtLeast(2)
        val leftW = (midX - spineMargin).coerceAtLeast(16)
        val rightStart = (midX + spineMargin).coerceAtMost(spread.width - 16)
        val rightW = (spread.width - rightStart).coerceAtLeast(16)

        val left = Bitmap.createBitmap(spread, 0, 0, leftW, spread.height)
        val right = Bitmap.createBitmap(spread, rightStart, 0, rightW, spread.height)
        return left to right
    }

    /**
     * Module A.4: ID Card & Passport Mode — composites front and back onto a printable A4 sheet.
     */
    fun compositeIdCardA4(front: Bitmap, back: Bitmap?): Bitmap {
        val a4W = 1240
        val a4H = 1754
        val out = Bitmap.createBitmap(a4W, a4H, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)

        val cardW = a4W * 0.72f
        val cardH = cardW / 1.586f // Standard ISO/IEC 7810 ID-1 ratio

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(180, 192, 208)
            style = Paint.Style.STROKE
            strokeWidth = 3f
            pathEffect = DashPathEffect(floatArrayOf(14f, 10f), 0f)
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(71, 85, 105)
            textSize = 26f
            textAlign = Paint.Align.CENTER
        }

        val left = (a4W - cardW) / 2f
        val top1 = a4H * 0.16f
        val dst1 = RectF(left, top1, left + cardW, top1 + cardH)
        canvas.drawBitmap(front, null, dst1, Paint(Paint.FILTER_BITMAP_FLAG))
        canvas.drawRoundRect(dst1, 14f, 14f, borderPaint)
        canvas.drawText("FRONT", a4W / 2f, top1 - 18f, labelPaint)

        if (back != null) {
            val top2 = top1 + cardH + a4H * 0.10f
            val dst2 = RectF(left, top2, left + cardW, top2 + cardH)
            canvas.drawBitmap(back, null, dst2, Paint(Paint.FILTER_BITMAP_FLAG))
            canvas.drawRoundRect(dst2, 14f, 14f, borderPaint)
            canvas.drawText("BACK", a4W / 2f, top2 - 18f, labelPaint)
        }
        return out
    }

    /**
     * Module A.5: Mega Scan (Panorama Stitching) — blends overlapping tiles into one high-res image.
     */
    fun stitchPanoramaTiles(tiles: List<Bitmap>, horizontal: Boolean): Bitmap {
        require(tiles.isNotEmpty()) { "At least one tile required" }
        if (tiles.size == 1) return tiles.first().copy(Bitmap.Config.ARGB_8888, false)

        return if (horizontal) {
            val targetH = 1200
            val overlapFrac = 0.08f
            val scaled = tiles.map { bmp ->
                val w = (bmp.width * (targetH.toFloat() / bmp.height.coerceAtLeast(1))).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(bmp, w, targetH, true)
            }
            val totalW = scaled.mapIndexed { idx, b ->
                if (idx == 0) b.width else (b.width * (1f - overlapFrac)).toInt()
            }.sum().coerceIn(200, 12_000)

            val result = Bitmap.createBitmap(totalW, targetH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(result)
            canvas.drawColor(Color.WHITE)
            var x = 0f
            scaled.forEachIndexed { idx, bmp ->
                val overlapPx = if (idx == 0) 0f else bmp.width * overlapFrac
                val drawX = (x - overlapPx).coerceAtLeast(0f)
                canvas.drawBitmap(bmp, drawX, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
                x = drawX + bmp.width
                bmp.recycle()
            }
            result
        } else {
            val targetW = 1200
            val overlapFrac = 0.08f
            val scaled = tiles.map { bmp ->
                val h = (bmp.height * (targetW.toFloat() / bmp.width.coerceAtLeast(1))).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(bmp, targetW, h, true)
            }
            val totalH = scaled.mapIndexed { idx, b ->
                if (idx == 0) b.height else (b.height * (1f - overlapFrac)).toInt()
            }.sum().coerceIn(200, 12_000)

            val result = Bitmap.createBitmap(targetW, totalH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(result)
            canvas.drawColor(Color.WHITE)
            var y = 0f
            scaled.forEachIndexed { idx, bmp ->
                val overlapPx = if (idx == 0) 0f else bmp.height * overlapFrac
                val drawY = (y - overlapPx).coerceAtLeast(0f)
                canvas.drawBitmap(bmp, 0f, drawY, Paint(Paint.FILTER_BITMAP_FLAG))
                y = drawY + bmp.height
                bmp.recycle()
            }
            result
        }
    }

    /**
     * Module A.6: ID Photo Maker — ML Kit Selfie Segmentation background swap + passport/visa aspect crop.
     */
    suspend fun makeIdPhotoWithMlKit(
        portrait: Bitmap,
        backgroundColorArgb: Int,
        targetAspectRatio: Float
    ): Bitmap = withContext(Dispatchers.Default) {
        val inputImage = InputImage.fromBitmap(portrait, 0)
        val mask = suspendCancellableCoroutine { cont ->
            selfieSegmenter.process(inputImage)
                .addOnSuccessListener { result ->
                    if (cont.isActive) cont.resume(result)
                }
                .addOnFailureListener { e ->
                    if (cont.isActive) cont.resumeWithException(e)
                }
        }

        val maskW = mask.width
        val maskH = mask.height
        val buffer = mask.buffer
        buffer.rewind()

        val scaledPortrait = if (portrait.width != maskW || portrait.height != maskH) {
            Bitmap.createScaledBitmap(portrait, maskW, maskH, true)
        } else portrait

        val fgPixels = IntArray(maskW * maskH)
        scaledPortrait.getPixels(fgPixels, 0, maskW, 0, 0, maskW, maskH)
        if (scaledPortrait !== portrait) scaledPortrait.recycle()

        val bgR = Color.red(backgroundColorArgb)
        val bgG = Color.green(backgroundColorArgb)
        val bgB = Color.blue(backgroundColorArgb)

        val outPixels = IntArray(maskW * maskH)
        for (i in outPixels.indices) {
            val conf = buffer.float.coerceIn(0f, 1f)
            val alpha = ((conf - 0.35f) / 0.45f).coerceIn(0f, 1f)
            val px = fgPixels[i]
            val r = (Color.red(px) * alpha + bgR * (1f - alpha)).roundToInt().coerceIn(0, 255)
            val g = (Color.green(px) * alpha + bgG * (1f - alpha)).roundToInt().coerceIn(0, 255)
            val b = (Color.blue(px) * alpha + bgB * (1f - alpha)).roundToInt().coerceIn(0, 255)
            outPixels[i] = Color.rgb(r, g, b)
        }

        val composited = Bitmap.createBitmap(maskW, maskH, Bitmap.Config.ARGB_8888)
        composited.setPixels(outPixels, 0, maskW, 0, 0, maskW, maskH)

        // Crop to target ID aspect ratio centered around upper-center portrait area
        val curRatio = maskW.toFloat() / maskH.toFloat()
        val cropW: Int
        val cropH: Int
        if (curRatio > targetAspectRatio) {
            cropH = maskH
            cropW = (cropH * targetAspectRatio).roundToInt().coerceAtMost(maskW)
        } else {
            cropW = maskW
            cropH = (cropW / targetAspectRatio).roundToInt().coerceAtMost(maskH)
        }
        val cropX = ((maskW - cropW) / 2).coerceIn(0, maskW - cropW)
        val cropY = ((maskH - cropH) / 3).coerceIn(0, maskH - cropH)
        val cropped = Bitmap.createBitmap(composited, cropX, cropY, cropW, cropH)
        composited.recycle()

        val finalOut = Bitmap.createScaledBitmap(
            cropped,
            600,
            (600f / targetAspectRatio).roundToInt().coerceAtLeast(100),
            true
        )
        cropped.recycle()
        finalOut
    }

    /**
     * Module B.13: Error Level Analysis (ELA) heatmap + EXIF forensic extraction.
     */
    suspend fun computeElaHeatmap(context: Context, imageFile: File): Pair<Bitmap, String> =
        withContext(Dispatchers.Default) {
            val orig = BitmapLoader.loadBitmapFromFile(imageFile.absolutePath)
                ?: throw IllegalStateException("Cannot load image for ELA analysis")
            val maxDim = 900
            val sample = if (maxOf(orig.width, orig.height) > maxDim) {
                val r = maxDim.toFloat() / maxOf(orig.width, orig.height)
                Bitmap.createScaledBitmap(
                    orig,
                    (orig.width * r).toInt().coerceAtLeast(1),
                    (orig.height * r).toInt().coerceAtLeast(1),
                    true
                ).also { orig.recycle() }
            } else orig

            val jpegBytes = ByteArrayOutputStream().use { bos ->
                sample.compress(Bitmap.CompressFormat.JPEG, 75, bos)
                bos.toByteArray()
            }
            val recompressed = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size)
            val w = sample.width
            val h = sample.height
            val p1 = IntArray(w * h)
            val p2 = IntArray(w * h)
            sample.getPixels(p1, 0, w, 0, 0, w, h)
            recompressed.getPixels(p2, 0, w, 0, 0, w, h)
            sample.recycle()
            recompressed.recycle()

            val elaPixels = IntArray(w * h)
            val scale = 14
            for (i in elaPixels.indices) {
                val c1 = p1[i]
                val c2 = p2[i]
                val dr = (abs(Color.red(c1) - Color.red(c2)) * scale).coerceIn(0, 255)
                val dg = (abs(Color.green(c1) - Color.green(c2)) * scale).coerceIn(0, 255)
                val db = (abs(Color.blue(c1) - Color.blue(c2)) * scale).coerceIn(0, 255)
                elaPixels[i] = Color.rgb(dr, dg, db)
            }
            val heatmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            heatmap.setPixels(elaPixels, 0, w, 0, 0, w, h)

            val exifSummary = runCatching {
                val exif = ExifInterface(imageFile)
                val software = exif.getAttribute(ExifInterface.TAG_SOFTWARE) ?: "None"
                val make = exif.getAttribute(ExifInterface.TAG_MAKE) ?: "Unknown"
                val model = exif.getAttribute(ExifInterface.TAG_MODEL) ?: "Unknown"
                val dt = exif.getAttribute(ExifInterface.TAG_DATETIME) ?: "Unrecorded"
                "Software=$software, Device=$make $model, Date=$dt"
            }.getOrDefault("No EXIF metadata available")

            heatmap to exifSummary
        }

    /**
     * Module A.8: Scan barcodes/QR via ML Kit.
     */
    suspend fun scanBarcodes(bitmap: Bitmap): List<Pair<String, String>> = withContext(Dispatchers.Default) {
        val image = InputImage.fromBitmap(bitmap, 0)
        val barcodes = suspendCancellableCoroutine { cont ->
            barcodeScanner.process(image)
                .addOnSuccessListener { list -> if (cont.isActive) cont.resume(list) }
                .addOnFailureListener { e -> if (cont.isActive) cont.resumeWithException(e) }
        }
        barcodes.mapNotNull { b ->
            val raw = b.rawValue?.trim().orEmpty()
            if (raw.isEmpty()) null
            else formatBarcodeType(b.valueType) to raw
        }
    }

    /**
     * Module A.8: Generate crisp QR Bitmap via ZXing.
     */
    fun generateQrBitmap(payload: String, sizePx: Int = 768): Bitmap {
        val writer = QRCodeWriter()
        val hints = mapOf(EncodeHintType.MARGIN to 2)
        val matrix = writer.encode(payload, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val w = matrix.width
        val h = matrix.height
        val pixels = IntArray(w * h)
        for (y in 0 until h) {
            val offset = y * w
            for (x in 0 until w) {
                pixels[offset + x] = if (matrix[x, y]) Color.rgb(15, 23, 42) else Color.WHITE
            }
        }
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, w, 0, 0, w, h)
        }
    }

    /**
     * Local ML Kit Object Detection assist (pairs with Gemini AI CountCam).
     */
    suspend fun detectObjectsMlKit(bitmap: Bitmap): List<Pair<Float, Float>> = withContext(Dispatchers.Default) {
        val w = bitmap.width.toFloat().coerceAtLeast(1f)
        val h = bitmap.height.toFloat().coerceAtLeast(1f)
        val image = InputImage.fromBitmap(bitmap, 0)
        val objects = suspendCancellableCoroutine { cont ->
            objectDetector.process(image)
                .addOnSuccessListener { list -> if (cont.isActive) cont.resume(list) }
                .addOnFailureListener { e -> if (cont.isActive) cont.resumeWithException(e) }
        }
        objects.map { obj ->
            val box = obj.boundingBox
            (box.exactCenterX() / w).coerceIn(0f, 1f) to (box.exactCenterY() / h).coerceIn(0f, 1f)
        }
    }

    private fun formatBarcodeType(type: Int): String = when (type) {
        com.google.mlkit.vision.barcode.common.Barcode.TYPE_URL -> "URL"
        com.google.mlkit.vision.barcode.common.Barcode.TYPE_WIFI -> "Wi-Fi"
        com.google.mlkit.vision.barcode.common.Barcode.TYPE_EMAIL -> "Email"
        com.google.mlkit.vision.barcode.common.Barcode.TYPE_PHONE -> "Phone"
        com.google.mlkit.vision.barcode.common.Barcode.TYPE_CONTACT_INFO -> "Contact"
        else -> "QR / Barcode"
    }
}
