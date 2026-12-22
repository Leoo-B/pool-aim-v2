package com.example.poolassistant.vision

object WidgetReader {
    fun readPower(pixels: IntArray, width: Int, height: Int): Float? {
        if (width < 6 || height < 6 || pixels.size < width * height) return null
        val vertical = height >= width
        val lines = if (vertical) height else width
        val perLine = if (vertical) width else height
        if (lines < 8) return null
        val energy = FloatArray(lines)
        for (line in 0 until lines) {
            var sum = 0f
            for (i in 0 until perLine) {
                val index = if (vertical) line * width + i else i * width + line
                val color = pixels[index]
                val red = (color shr 16) and 0xFF
                val green = (color shr 8) and 0xFF
                val blue = color and 0xFF
                val luminance = (red + green + blue) / 3f
                val saturation = maxOf(red, green, blue) - minOf(red, green, blue)
                sum += luminance + saturation * 1.25f
            }
            energy[line] = sum / perLine
        }
        val peak = energy.max()
        val trough = energy.min()
        if (peak - trough < 55f || peak < 60f) return null
        val threshold = trough + (peak - trough) * 0.45f
        var bestStart = -1
        var bestLength = 0
        var bestEnd = -1
        var runStart = -1
        for (line in 0 until lines) {
            if (energy[line] >= threshold) {
                if (runStart < 0) runStart = line
            } else if (runStart >= 0) {
                val length = line - runStart
                if (length > bestLength) {
                    bestLength = length
                    bestStart = runStart
                    bestEnd = line - 1
                }
                runStart = -1
            }
        }
        if (runStart >= 0 && lines - runStart > bestLength) {
            bestLength = lines - runStart
            bestStart = runStart
            bestEnd = lines - 1
        }
        if (bestStart < 0 || bestLength < lines * 0.05f) return null
        val fromStart = bestStart <= lines * 0.12f
        val fromEnd = bestEnd >= lines * 0.88f
        if (!fromStart && !fromEnd) return null
        val fill = if (fromStart) (bestEnd + 1f) / lines else (lines - bestStart) / lines.toFloat()
        return fill.coerceIn(0.05f, 1f)
    }

    fun readSpin(pixels: IntArray, width: Int, height: Int): Int {
        if (width < 8 || height < 8 || pixels.size < width * height) return 0
        val x0 = (width * 0.08f).toInt()
        val x1 = (width * 0.92f).toInt()
        val y0 = (height * 0.08f).toInt()
        val y1 = (height * 0.92f).toInt()
        if (x1 - x0 < 4 || y1 - y0 < 4) return 0
        var sumX = 0f
        var sumY = 0f
        var count = 0
        for (y in y0 until y1) {
            for (x in x0 until x1) {
                val color = pixels[y * width + x]
                val red = (color shr 16) and 0xFF
                val green = (color shr 8) and 0xFF
                val blue = color and 0xFF
                if ((red + green + blue) / 3f < 110f) {
                    sumX += x
                    sumY += y
                    count++
                }
            }
        }
        val minimum = ((x1 - x0) * (y1 - y0) * 0.004f).toInt().coerceAtLeast(3)
        if (count < minimum) return 0
        val offsetY = (sumY / count - height / 2f) / (height / 2f)
        return when {
            offsetY <= -0.42f -> 2
            offsetY <= -0.14f -> 1
            offsetY >= 0.42f -> -2
            offsetY >= 0.14f -> -1
            else -> 0
        }
    }
}
