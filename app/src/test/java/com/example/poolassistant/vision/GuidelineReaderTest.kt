package com.example.poolassistant.vision

import com.example.poolassistant.core.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GuidelineReaderTest {
    private fun argb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    @Test
    fun followsBrightLineAwayFromCue() {
        val width = 60
        val height = 20
        val pixels = IntArray(width * height) { index ->
            val x = index % width
            val y = index / width
            if (y == 10 && x in 8..50) argb(255, 255, 255) else argb(20, 20, 30)
        }
        val direction = GuidelineReader.readDirection(pixels, width, height, Vec2(4f, 10f))
        assertTrue(direction != null)
        assertEquals(1f, direction!!.x, 0.05f)
        assertEquals(0f, direction.y, 0.05f)
    }

    @Test
    fun returnsNullWithoutBrightPixels() {
        val pixels = IntArray(60 * 20) { argb(20, 20, 30) }
        assertNull(GuidelineReader.readDirection(pixels, 60, 20, Vec2(4f, 10f)))
    }

    @Test
    fun rejectsSaturatedColors() {
        val width = 60
        val height = 20
        val pixels = IntArray(width * height) { index ->
            val x = index % width
            val y = index / width
            if (y == 10 && x in 8..50) argb(255, 255, 0) else argb(20, 20, 30)
        }
        assertNull(GuidelineReader.readDirection(pixels, width, height, Vec2(4f, 10f)))
    }

    @Test
    fun rejectsTooFewBrightPixels() {
        val width = 60
        val height = 20
        val pixels = IntArray(width * height) { argb(20, 20, 30) }.also {
            it[10 * width + 8] = argb(255, 255, 255)
            it[10 * width + 9] = argb(255, 255, 255)
        }
        assertNull(GuidelineReader.readDirection(pixels, width, height, Vec2(4f, 10f)))
    }

    @Test
    fun rejectsDegenerateInput() {
        assertNull(GuidelineReader.readDirection(IntArray(0), 0, 0, Vec2(0f, 0f)))
    }
}
