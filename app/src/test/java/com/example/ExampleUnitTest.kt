package com.example

import com.example.core.model.DocumentFilterType
import com.example.core.model.DocumentQuad
import com.example.core.vision.DocumentQuadDetector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {
    @Test
    fun `yPlane edge detector locates centered white document quad`() {
        val w = 240
        val h = 320
        val yBytes = ByteArray(w * h) { 35.toByte() }
        for (y in 44 until 276) {
            for (x in 36 until 204) {
                yBytes[y * w + x] = 240.toByte()
            }
        }
        val quad = DocumentQuadDetector.detectFromYPlane(
            yBytes = yBytes,
            width = w,
            height = h,
            rowStride = w,
            rotationDegrees = 0
        )
        assertNotNull(quad)
        val q = quad!!
        assertTrue(q.topLeft.x < 0.25f)
        assertTrue(q.topRight.x > 0.75f)
        assertTrue(q.bottomRight.y > 0.75f)
    }

    @Test
    fun `document quad and filter enum defaults are consistent`() {
        assertEquals(4, DocumentQuad.DEFAULT.asList().size)
        assertEquals(DocumentFilterType.MAGIC_COLOR, DocumentFilterType.fromName("unknown"))
        assertEquals(DocumentFilterType.BW_ADAPTIVE, DocumentFilterType.fromName("BW_ADAPTIVE"))
    }
}
