package com.example.poolassistant.vision

import com.example.poolassistant.core.Vec2
import kotlin.math.hypot

object GuidelineReader {
    private const val MIN_BRIGHT_PIXELS = 8
    private const val BRIGHT_LUMINANCE = 145f
    private const val MAX_SATURATION = 60f
    private const val FAR_PERCENTILE = 0.85
    private const val MIN_EXTENT = 6f

    fun readDirection(pixels: IntArray, width: Int, height: Int, cueInRegion: Vec2): Vec2? {
        if (width < 8 || height < 8 || pixels.size < width * height) return null
        val xs = FloatArray(width * height / 4)
        val ys = FloatArray(xs.size)
        val distances = FloatArray(xs.size)
        var count = 0
        for (y in 0 until height) {
            for (x in 0 until width) {
                if (count >= xs.size) break
                val color = pixels[y * width + x]
                val red = (color shr 16) and 0xFF
                val green = (color shr 8) and 0xFF
                val blue = color and 0xFF
                val luminance = (red + green + blue) / 3f
                val saturation = maxOf(red, green, blue) - minOf(red, green, blue)
                if (luminance < BRIGHT_LUMINANCE || saturation > MAX_SATURATION) continue
                xs[count] = x.toFloat()
                ys[count] = y.toFloat()
                distances[count] = hypot(x - cueInRegion.x, y - cueInRegion.y)
                count++
            }
        }
        if (count < MIN_BRIGHT_PIXELS) return null
        val used = distances.copyOfRange(0, count).sorted()
        val cutoff = used[(used.size * FAR_PERCENTILE).toInt().coerceIn(0, used.size - 1)]
            .coerceAtLeast(MIN_EXTENT)
        var sumX = 0f
        var sumY = 0f
        var farCount = 0
        for (i in 0 until count) {
            if (distances[i] >= cutoff) {
                sumX += xs[i]
                sumY += ys[i]
                farCount++
            }
        }
        if (farCount == 0) return null
        val farPoint = Vec2(sumX / farCount - cueInRegion.x, sumY / farCount - cueInRegion.y)
        if (farPoint.length() < MIN_EXTENT) return null
        return farPoint.normalized()
    }
}
