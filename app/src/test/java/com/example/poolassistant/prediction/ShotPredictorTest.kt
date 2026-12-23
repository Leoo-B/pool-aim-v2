package com.example.poolassistant.prediction

import com.example.poolassistant.core.DetectedBall
import com.example.poolassistant.core.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShotPredictorTest {
    private val bounds = Bounds(0f, 0f, 600f, 300f)
    private val pockets = listOf(
        Vec2(0f, 0f), Vec2(300f, 0f), Vec2(600f, 0f),
        Vec2(0f, 300f), Vec2(300f, 300f), Vec2(600f, 300f)
    )

    private fun ball(id: Int, x: Float, y: Float, cue: Boolean = false) =
        DetectedBall(id, Vec2(x, y), 10f, cue, .9f)

    private fun straightSetup(): List<DetectedBall> = listOf(ball(1, 100f, 150f, cue = true), ball(2, 300f, 150f))

    private fun pathLength(points: List<Vec2>): Float {
        var total = 0f
        for (i in 1 until points.size) total += (points[i] - points[i - 1]).length()
        return total
    }

    @Test
    fun predictsGhostBallAndCutAngleForStraightShot() {
        val shot = ShotPredictor.predict(bounds, pockets, straightSetup(), ball(1, 100f, 150f, cue = true), Vec2(1f, 0f), .5f, 0)!!
        assertTrue("cut ${shot.cutAngleDeg}", shot.cutAngleDeg in 24f..36f)
        assertEquals(20f, (shot.ghost - Vec2(300f, 150f)).length(), 1.5f)
        assertEquals(300f, shot.objectPath.first().x, 1f)
        assertEquals(150f, shot.objectPath.first().y, 1f)
        val last = shot.objectPath.last()
        assertTrue("obj stop in bounds", last.x in 0f..600f && last.y in 0f..300f)
        assertTrue(shot.cueStop.x in 0f..600f && shot.cueStop.y in 0f..300f)
        assertEquals("medium", shot.difficulty)
    }

    @Test
    fun returnsNullWhenNoBallOnAimLine() {
        val shot = ShotPredictor.predict(bounds, pockets, straightSetup(), ball(1, 100f, 150f, cue = true), Vec2(0f, 1f), .5f, 0)
        assertNull(shot)
    }

    @Test
    fun returnsNullForDegenerateInput() {
        assertNull(ShotPredictor.predict(Bounds(0f, 0f, 40f, 40f), pockets, straightSetup(), ball(1, 10f, 20f, cue = true), Vec2(1f, 0f), .5f, 0))
        assertNull(ShotPredictor.predict(bounds, pockets.take(2), straightSetup(), ball(1, 100f, 150f, cue = true), Vec2(1f, 0f), .5f, 0))
    }

    @Test
    fun castPathReflectsOnCushionAndStaysInside() {
        val path = ShotPredictor.castPath(Vec2(50f, 150f), Vec2(1f, 0f), 1200f, bounds, emptyList(), -1)
        assertTrue("points ${path.size}", path.size >= 3)
        for (point in path) {
            assertTrue(point.x in -1f..601f && point.y in -1f..301f)
        }
    }

    @Test
    fun castPathStopsAtBlockingBall() {
        val blocker = ball(9, 300f, 150f)
        val path = ShotPredictor.castPath(Vec2(50f, 150f), Vec2(1f, 0f), 5000f, bounds, listOf(blocker), -1)
        val last = path.last()
        assertTrue("stop x ${last.x}", last.x in 285f..301f)
    }

    @Test
    fun spinChangesCueBallRunout() {
        val follow = ShotPredictor.predict(bounds, pockets, straightSetup(), ball(1, 100f, 150f, cue = true), Vec2(1f, 0f), .6f, 2)!!
        val draw = ShotPredictor.predict(bounds, pockets, straightSetup(), ball(1, 100f, 150f, cue = true), Vec2(1f, 0f), .6f, -2)!!
        assertTrue((follow.cueStop - draw.cueStop).length() > 30f)
        assertEquals("follow 2", follow.spinLabel)
        assertEquals("draw 2", draw.spinLabel)
    }

    @Test
    fun morePowerPushesStopPointsFarther() {
        val soft = ShotPredictor.predict(bounds, pockets, straightSetup(), ball(1, 100f, 150f, cue = true), Vec2(1f, 0f), .1f, 0)!!
        val hard = ShotPredictor.predict(bounds, pockets, straightSetup(), ball(1, 100f, 150f, cue = true), Vec2(1f, 0f), .95f, 0)!!
        assertTrue(pathLength(hard.cuePath) >= pathLength(soft.cuePath))
        assertTrue(pathLength(hard.objectPath) >= pathLength(soft.objectPath))
    }
}
