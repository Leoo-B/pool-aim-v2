package com.example.poolassistant.vision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class YoloDecoderTest {
    private fun grid(vararg anchors: FloatArray): Array<Array<FloatArray>> {
        val rows = Array(11) { FloatArray(anchors.size) }
        anchors.forEachIndexed { index, values ->
            for (row in 0 until 11) rows[row][index] = values[row]
        }
        return arrayOf(rows)
    }

    private fun anchor(cx: Float, cy: Float, w: Float, h: Float, classIndex: Int, score: Float): FloatArray {
        val values = FloatArray(11)
        values[0] = cx; values[1] = cy; values[2] = w; values[3] = h
        values[4 + classIndex] = score
        return values
    }

    @Test
    fun picksBestClassAndSuppressesDuplicates() {
        val output = grid(
            anchor(100f, 100f, 20f, 20f, YoloDecoder.CLASS_WHITE, .9f),
            anchor(101f, 101f, 20f, 20f, YoloDecoder.CLASS_WHITE, .8f),
            anchor(300f, 200f, 40f, 40f, YoloDecoder.CLASS_PLAY_AREA, .7f),
            anchor(400f, 200f, 10f, 10f, YoloDecoder.CLASS_BALL, .1f)
        )
        val detections = YoloDecoder.decode(output)
        assertEquals(2, detections.size)
        assertEquals(YoloDecoder.CLASS_WHITE, detections[0].label)
        assertEquals(.9f, detections[0].score, .0001f)
        assertEquals(YoloDecoder.CLASS_PLAY_AREA, detections[1].label)
    }

    @Test
    fun filtersInvalidBoxes() {
        val output = grid(anchor(50f, 50f, 0f, 20f, YoloDecoder.CLASS_HOLE, .95f))
        assertTrue(YoloDecoder.decode(output).isEmpty())
    }
}
