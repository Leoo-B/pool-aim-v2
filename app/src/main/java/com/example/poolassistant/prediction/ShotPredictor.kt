package com.example.poolassistant.prediction

import com.example.poolassistant.core.DetectedBall
import com.example.poolassistant.core.Vec2
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

data class Bounds(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width get() = right - left
    val height get() = bottom - top
    val centerX get() = (left + right) / 2f
    val centerY get() = (top + bottom) / 2f
}

data class ShotPrediction(
    val ghost: Vec2,
    val cutAngleDeg: Float,
    val powerFraction: Float,
    val spin: Int,
    val objectPath: List<Vec2>,
    val objectStop: Vec2,
    val cuePath: List<Vec2>,
    val cueStop: Vec2,
    val confidence: Float
) {
    val difficulty: String get() = when {
        cutAngleDeg < 15f -> "easy"
        cutAngleDeg < 35f -> "medium"
        cutAngleDeg < 55f -> "hard"
        else -> "very hard"
    }
    val spinLabel: String get() = when {
        spin < 0 -> "draw ${-spin}"
        spin > 0 -> "follow $spin"
        else -> "stun"
    }
}

object ShotPredictor {
    private const val MAX_CUT_DEG = 80.0
    private const val STEP_PX = 3.0
    private const val CUSHION_DECAY = 0.62

    fun predict(
        bounds: Bounds,
        pockets: List<Vec2>,
        balls: List<DetectedBall>,
        cue: DetectedBall,
        aimDirection: Vec2,
        powerFraction: Float,
        spin: Int,
        maxBanks: Int = 1
    ): ShotPrediction? {
        val aim = aimDirection.normalized()
        if (aim.length() < .5f || pockets.size < 6 || bounds.width < 80f || bounds.height < 80f) return null
        val target = balls.filter { it.id != cue.id }.mapNotNull { ball ->
            val delta = ball.center - cue.center
            val forward = delta.x * aim.x + delta.y * aim.y
            val perpendicular = abs(delta.x * aim.y - delta.y * aim.x)
            if (forward > 0f && perpendicular <= cue.radius + ballRadius(ball)) ball to forward else null
        }.minByOrNull { it.second }?.first ?: return null

        val contactRadius = cue.radius + target.radius
        val railSets = mutableListOf<IntArray>()
        repeat(4) { railSets += intArrayOf(it) }
        for (a in 0 until 4) for (b in 0 until 4) if (a != b) railSets += intArrayOf(a, b)
        val clampedBanks = maxBanks.coerceIn(0, 2)
        var bestScore = Double.POSITIVE_INFINITY
        var bestGhost: Vec2? = null
        var bestAngle = 0f
        var bestObjectPath: List<Vec2> = emptyList()

        for (bankCount in 0..clampedBanks) {
            val from = if (bankCount <= 1) 0 else 4
            val to = when (bankCount) {
                0 -> 1
                1 -> 4
                else -> railSets.size
            }
            for (s in from until to) {
                val rails = railSets[s].copyOfRange(0, bankCount)
                for (pocket in pockets) {
                    var mirrored = pocket
                    for (i in rails.indices.reversed()) mirrored = mirror(mirrored, rails[i], bounds)
                    val traced = tracePath(target.center, mirrored, rails, bounds) ?: continue
                    val first = traced[1]
                    val dir = (first - target.center).normalized()
                    val ghost = target.center - dir * contactRadius
                    val cueTravel = (ghost - cue.center).normalized()
                    val dot = (cueTravel.x * dir.x + cueTravel.y * dir.y).coerceIn(-1f, 1f)
                    val cutAngle = (acos(dot.toDouble()) * 180.0 / Math.PI).toFloat()
                    if (cutAngle > MAX_CUT_DEG) continue
                    val aimLength = (cue.center - ghost).length()
                    if (aimLength < 1f) continue
                    val score = (aimLength + pathLength(traced) + cutAngle * 0.6f).toDouble()
                    if (score < bestScore) {
                        bestScore = score
                        bestGhost = ghost
                        bestAngle = cutAngle
                        bestObjectPath = traced
                    }
                }
            }
        }
        val ghost = bestGhost ?: return null
        val pocket = bestObjectPath.last()
        val objectDir = (pocket - target.center).normalized()
        var tangent = Vec2(-objectDir.y, objectDir.x)
        val cueApproach = (cue.center - ghost).normalized()
        if (tangent.x * cueApproach.x + tangent.y * cueApproach.y < 0f) tangent = tangent * -1f
        val clampedSpin = spin.coerceIn(-2, 2)
        tangent = (tangent + objectDir * (clampedSpin * 0.35f)).normalized()

        val scale = bounds.width / 700f
        val energy = powerFraction.coerceIn(0f, 1f)
        val angleRad = bestAngle * Math.PI.toFloat() / 180f
        val objectBudget = (40f + energy * 260f * cos(angleRad)) * scale
        val cueBudget = (70f + energy * 820f) * (0.3f + 0.7f * sin(angleRad)) *
            (1f - 0.12f * abs(clampedSpin)) * scale
        val objectRun = castPath(pocket, objectDir, objectBudget, bounds, balls, target.id, scale)
        val cueRun = castPath(ghost, tangent, cueBudget, bounds, balls, target.id, scale)
        return ShotPrediction(
            ghost, bestAngle, energy, clampedSpin,
            bestObjectPath + objectRun.drop(1), objectRun.last(),
            cueRun, cueRun.last(),
            (.82f - bestAngle / 400f).coerceIn(.45f, .92f)
        )
    }

    fun castPath(
        from: Vec2,
        direction: Vec2,
        budget: Float,
        bounds: Bounds,
        balls: List<DetectedBall>,
        skipId: Int,
        scale: Float = 1f,
        maxPoints: Int = 64
    ): List<Vec2> {
        val step = STEP_PX * scale
        var x = from.x.toDouble()
        var y = from.y.toDouble()
        val startDir = direction.normalized()
        var dx = startDir.x.toDouble()
        var dy = startDir.y.toDouble()
        var left = budget.toDouble()
        val leftPlane = bounds.left.toDouble()
        val rightPlane = bounds.right.toDouble()
        val topPlane = bounds.top.toDouble()
        val bottomPlane = bounds.bottom.toDouble()
        val points = mutableListOf(from)
        while (left > step && points.size < maxPoints - 1) {
            x += dx * step; y += dy * step; left -= step
            if (x < leftPlane) {
                x = leftPlane + (leftPlane - x); dx = -dx
                points += Vec2(x.toFloat(), y.toFloat()); left *= CUSHION_DECAY
            }
            if (x > rightPlane) {
                x = rightPlane - (x - rightPlane); dx = -dx
                points += Vec2(x.toFloat(), y.toFloat()); left *= CUSHION_DECAY
            }
            if (y < topPlane) {
                y = topPlane + (topPlane - y); dy = -dy
                points += Vec2(x.toFloat(), y.toFloat()); left *= CUSHION_DECAY
            }
            if (y > bottomPlane) {
                y = bottomPlane - (y - bottomPlane); dy = -dy
                points += Vec2(x.toFloat(), y.toFloat()); left *= CUSHION_DECAY
            }
            val hit = balls.firstOrNull { ball ->
                if (ball.id == skipId) return@firstOrNull false
                val ddx = ball.center.x - x; val ddy = ball.center.y - y
                val r = ball.radius + 2f * scale
                ddx * ddx + ddy * ddy < r * r
            }
            if (hit != null) {
                points += Vec2(x.toFloat(), y.toFloat())
                return points
            }
        }
        points += Vec2(x.toFloat(), y.toFloat())
        return points
    }

    private fun ballRadius(ball: DetectedBall) = ball.radius.coerceIn(3f, 40f)

    private fun pathLength(points: List<Vec2>): Float {
        var total = 0f
        for (i in 1 until points.size) total += (points[i] - points[i - 1]).length()
        return total
    }

    private fun mirror(point: Vec2, rail: Int, bounds: Bounds): Vec2 = when (rail) {
        0 -> Vec2(2 * bounds.left - point.x, point.y)
        1 -> Vec2(2 * bounds.right - point.x, point.y)
        2 -> Vec2(point.x, 2 * bounds.top - point.y)
        else -> Vec2(point.x, 2 * bounds.bottom - point.y)
    }

    private fun tracePath(
        from: Vec2,
        target: Vec2,
        rails: IntArray,
        bounds: Bounds
    ): List<Vec2>? {
        var px = from.x.toDouble(); var py = from.y.toDouble()
        var dx = (target.x - from.x).toDouble(); var dy = (target.y - from.y).toDouble()
        val len = hypot(dx, dy)
        if (len < 1e-6) return null
        dx /= len; dy /= len
        val points = mutableListOf(from)
        for (rail in rails) {
            val vertical = rail < 2
            val denom = if (vertical) dx else dy
            if (abs(denom) < 1e-6) return null
            val plane = when (rail) {
                0 -> bounds.left; 1 -> bounds.right; 2 -> bounds.top; else -> bounds.bottom
            }.toDouble()
            val origin = if (vertical) px else py
            val t = (plane - origin) / denom
            if (t <= 1.0) return null
            px += dx * t; py += dy * t
            points += Vec2(px.toFloat(), py.toFloat())
            when (rail) {
                0, 1 -> dx = -dx
                else -> dy = -dy
            }
            val nl = hypot(dx, dy)
            dx /= nl; dy /= nl
        }
        points += target
        return points
    }
}
