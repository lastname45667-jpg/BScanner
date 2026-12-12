package com.example.core.vision

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import com.example.core.model.DocumentQuad
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

object PerspectiveWarper {

    fun warpDocument(
        source: Bitmap,
        quad: DocumentQuad,
        rotationDegrees: Int = 0
    ): Bitmap {
        val w = source.width.toFloat()
        val h = source.height.toFloat()

        val tlX = quad.topLeft.x * w
        val tlY = quad.topLeft.y * h
        val trX = quad.topRight.x * w
        val trY = quad.topRight.y * h
        val brX = quad.bottomRight.x * w
        val brY = quad.bottomRight.y * h
        val blX = quad.bottomLeft.x * w
        val blY = quad.bottomLeft.y * h

        val topWidth = hypot(trX - tlX, trY - tlY)
        val bottomWidth = hypot(brX - blX, brY - blY)
        val leftHeight = hypot(blX - tlX, blY - tlY)
        val rightHeight = hypot(brX - trX, brY - trY)

        var outW = max(topWidth, bottomWidth).roundToInt().coerceAtLeast(240)
        var outH = max(leftHeight, rightHeight).roundToInt().coerceAtLeast(240)

        val maxSide = 2048
        if (outW > maxSide || outH > maxSide) {
            val scale = maxSide.toFloat() / max(outW, outH)
            outW = (outW * scale).roundToInt().coerceAtLeast(240)
            outH = (outH * scale).roundToInt().coerceAtLeast(240)
        }

        val srcPoints = floatArrayOf(
            tlX, tlY,
            trX, trY,
            brX, brY,
            blX, blY
        )
        val dstPoints = floatArrayOf(
            0f, 0f,
            outW.toFloat(), 0f,
            outW.toFloat(), outH.toFloat(),
            0f, outH.toFloat()
        )

        val matrix = Matrix().apply {
            setPolyToPoly(srcPoints, 0, dstPoints, 0, 4)
        }

        val warped = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(warped)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(source, matrix, paint)

        val normalizedRot = ((rotationDegrees % 360) + 360) % 360
        return if (normalizedRot != 0) {
            val rotated = BitmapLoader.rotateBitmap(warped, normalizedRot)
            if (rotated != warped) warped.recycle()
            rotated
        } else {
            warped
        }
    }
}
