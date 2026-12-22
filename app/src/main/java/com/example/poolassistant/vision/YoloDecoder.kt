package com.example.poolassistant.vision

data class YoloDetection(
    val label: Int,
    val score: Float,
    val cx: Float,
    val cy: Float,
    val width: Float,
    val height: Float
)

object YoloDecoder {
    const val INPUT_SIZE = 640
    const val CLASS_COUNT = 7
    const val CLASS_BALL = 0
    const val CLASS_FORCE = 1
    const val CLASS_GUIDELINE = 2
    const val CLASS_HOLE = 3
    const val CLASS_PLAY_AREA = 4
    const val CLASS_SPIN = 5
    const val CLASS_WHITE = 6

    fun decode(
        output: Array<Array<FloatArray>>,
        confidence: Float = 0.25f,
        iouThreshold: Float = 0.45f,
        maxDetections: Int = 48
    ): List<YoloDetection> {
        val grid = output.firstOrNull() ?: return emptyList()
        if (grid.size < 4 + CLASS_COUNT || grid[0].isEmpty()) return emptyList()
        val count = grid[0].size
        val candidates = ArrayList<YoloDetection>()
        for (i in 0 until count) {
            var bestLabel = -1
            var bestScore = confidence
            for (c in 0 until CLASS_COUNT) {
                val score = grid[4 + c][i]
                if (score > bestScore) { bestScore = score; bestLabel = c }
            }
            if (bestLabel < 0) continue
            val w = grid[2][i]
            val h = grid[3][i]
            if (w <= 0f || h <= 0f) continue
            candidates += YoloDetection(bestLabel, bestScore, grid[0][i], grid[1][i], w, h)
        }
        return nms(candidates, iouThreshold, maxDetections)
    }

    fun nms(items: List<YoloDetection>, threshold: Float, limit: Int): List<YoloDetection> {
        val sorted = items.sortedByDescending { it.score }
        val keep = ArrayList<YoloDetection>()
        for (item in sorted) {
            if (keep.size >= limit) break
            if (keep.none { overlap(it, item) > threshold }) keep += item
        }
        return keep
    }

    private fun overlap(a: YoloDetection, b: YoloDetection): Float {
        if (a.label != b.label) return 0f
        val ax1 = a.cx - a.width / 2f; val ax2 = a.cx + a.width / 2f
        val ay1 = a.cy - a.height / 2f; val ay2 = a.cy + a.height / 2f
        val bx1 = b.cx - b.width / 2f; val bx2 = b.cx + b.width / 2f
        val by1 = b.cy - b.height / 2f; val by2 = b.cy + b.height / 2f
        val w = maxOf(0f, minOf(ax2, bx2) - maxOf(ax1, bx1))
        val h = maxOf(0f, minOf(ay2, by2) - maxOf(ay1, by1))
        val intersection = w * h
        if (intersection <= 0f) return 0f
        val union = a.width * a.height + b.width * b.height - intersection
        return intersection / union.coerceAtLeast(1f)
    }
}
