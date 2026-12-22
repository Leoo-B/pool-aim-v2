package com.example.poolassistant.vision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetReaderTest {
    private fun region(width: Int, height: Int, colorAt: (x: Int, y: Int) -> Int): IntArray =
        IntArray(width * height) { index -> colorAt(index % width, index / width) }

    private fun lum(value: Int) = (0xFF shl 24) or (value shl 16) or (value shl 8) or value

    @Test
    fun readsVerticalBarFilledFromBottom() {
        val pixels = region(20, 100) { _, y -> lum(if (y >= 55) 200 else 40) }
        val power = WidgetReader.readPower(pixels, 20, 100)
        assertEquals(0.45f, power!!, 0.08f)
    }

    @Test
    fun readsHorizontalBarFilledFromLeft() {
        val pixels = region(100, 20) { x, _ -> lum(if (x < 60) 200 else 40) }
        val power = WidgetReader.readPower(pixels, 100, 20)
        assertEquals(0.60f, power!!, 0.08f)
    }

    @Test
    fun rejectsLowContrastRegion() {
        val pixels = region(20, 100) { _, _ -> lum(50) }
        assertNull(WidgetReader.readPower(pixels, 20, 100))
    }

    @Test
    fun rejectsFillThatTouchesNoEdge() {
        val pixels = region(20, 100) { _, y -> lum(if (y in 40..60) 200 else 40) }
        assertNull(WidgetReader.readPower(pixels, 20, 100))
    }

    @Test
    fun rejectsTinyOrEmptyInput() {
        assertNull(WidgetReader.readPower(IntArray(0), 0, 0))
        assertNull(WidgetReader.readPower(IntArray(4), 2, 2))
    }

    @Test
    fun spinTopIsFollow() {
        val pixels = region(40, 40) { x, y ->
            if (x in 17..23 && y in 3..9) lum(30) else lum(250)
        }
        assertEquals(2, WidgetReader.readSpin(pixels, 40, 40))
    }

    @Test
    fun spinBottomIsDraw() {
        val pixels = region(40, 40) { x, y ->
            if (x in 17..23 && y in 30..36) lum(30) else lum(250)
        }
        assertEquals(-2, WidgetReader.readSpin(pixels, 40, 40))
    }

    @Test
    fun spinCenterIsStun() {
        val pixels = region(40, 40) { x, y ->
            if (x in 17..23 && y in 17..23) lum(30) else lum(250)
        }
        assertEquals(0, WidgetReader.readSpin(pixels, 40, 40))
    }

    @Test
    fun spinMildOffsetIsLevelOne() {
        val pixels = region(40, 40) { x, y ->
            if (x in 17..23 && y in 14..20) lum(30) else lum(250)
        }
        assertEquals(1, WidgetReader.readSpin(pixels, 40, 40))
    }

    @Test
    fun spinWithoutMarkerIsStun() {
        val pixels = region(40, 40) { _, _ -> lum(250) }
        assertEquals(0, WidgetReader.readSpin(pixels, 40, 40))
    }
}
