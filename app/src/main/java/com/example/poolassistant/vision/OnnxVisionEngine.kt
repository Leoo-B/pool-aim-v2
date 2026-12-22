package com.example.poolassistant.vision

import android.graphics.Bitmap
import android.graphics.RectF
import com.example.poolassistant.core.CalibrationProfile
import com.example.poolassistant.core.DetectedBall
import com.example.poolassistant.core.TableObservation
import com.example.poolassistant.core.Vec2
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.hypot

@Singleton
class OnnxVisionEngine @Inject constructor(private val detector: OnnxDetector) : VisionEngine {
    private val tracked = mutableMapOf<Int, Vec2>()
    private var nextId = 1

    override fun resetTracking() {
        tracked.clear()
        nextId = 1
    }

    override fun analyze(bitmap: Bitmap, calibration: CalibrationProfile, timestampNanos: Long): TableObservation? {
        val scene = detector.detect(bitmap)
        val table = scene.playArea?.takeIf { it.width() / it.height().coerceAtLeast(1f) in 1.2f..3.5f }
            ?: RectF(
                calibration.tableLeft * bitmap.width, calibration.tableTop * bitmap.height,
                calibration.tableRight * bitmap.width, calibration.tableBottom * bitmap.height
            ).takeIf { calibration.tableMarked }
            ?: return null
        val cue = scene.cue?.takeIf { table.contains(it.x, it.y) } ?: return null
        val rawBalls = scene.balls
            .mapIndexed { index, center -> Triple(center, scene.ballRadii.getOrNull(index) ?: 8f, false) }
            .filter { (center, _, _) -> table.contains(center.x, center.y) }
            .filter { (center, _, _) -> (center - cue).length() > 4f }
            .toMutableList()
        rawBalls.add(0, Triple(cue, rawBalls.firstOrNull()?.second ?: 8f, true))
        if (rawBalls.size < 2 || rawBalls.size > 16) return null
        val balls = assignStableIds(rawBalls.map { (center, radius, isCue) ->
            DetectedBall(-1, center, radius.coerceIn(3f, 40f), isCue, .9f)
        })
        val direction = scene.guideline?.let { guide ->
            val target = Vec2(guide.centerX(), guide.centerY())
            (target - cue).normalized().takeIf { (target - cue).length() > 6f }
        } ?: return null
        val holes = scene.holes.filter { table.contains(it.x, it.y) }.take(6)
        val pockets = if (holes.size == 6) holes else listOf(
            Vec2(table.left, table.top), Vec2(table.centerX(), table.top), Vec2(table.right, table.top),
            Vec2(table.left, table.bottom), Vec2(table.centerX(), table.bottom), Vec2(table.right, table.bottom)
        )
        val confidence = if (holes.size == 6) .92f else .74f
        return TableObservation(
            Vec2(bitmap.width.toFloat(), bitmap.height.toFloat()),
            table, pockets, balls, direction, confidence, timestampNanos
        )
    }

    private fun assignStableIds(detections: List<DetectedBall>): List<DetectedBall> {
        val unused = tracked.keys.toMutableSet()
        val result = detections.map { ball ->
            val match = unused.minByOrNull { id -> (tracked.getValue(id) - ball.center).length() }
                ?.takeIf { id -> (tracked.getValue(id) - ball.center).length() < ball.radius * 3f }
            val id = match ?: nextId++
            unused.remove(id)
            tracked[id] = ball.center
            ball.copy(id = id)
        }
        tracked.keys.retainAll(result.mapTo(mutableSetOf()) { it.id })
        return result
    }

    private fun RectF.contains(point: Vec2): Boolean =
        point.x in left - 12f..right + 12f && point.y in top - 12f..bottom + 12f && hypot(point.x - centerX(), point.y - centerY()) >= 0f
}
