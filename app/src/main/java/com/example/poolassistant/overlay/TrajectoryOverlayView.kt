package com.example.poolassistant.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.view.View
import com.example.poolassistant.core.AssistantSettings
import com.example.poolassistant.core.SegmentKind
import com.example.poolassistant.core.SimulationResult
import com.example.poolassistant.core.TableObservation
import com.example.poolassistant.core.Vec2
import com.example.poolassistant.prediction.ShotPrediction
import com.example.poolassistant.vision.CoordinateMapper

class TrajectoryOverlayView(context: Context) : View(context) {
    var settings = AssistantSettings(); set(value) { field = value; invalidate() }
    var observation: TableObservation? = null; set(value) { field = value; invalidate(); postInvalidateDelayed(1_600) }
    var result: SimulationResult? = null; set(value) { field = value; invalidate() }
    var shot: ShotPrediction? = null; set(value) { field = value; invalidate() }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; textSize = 12f; setShadowLayer(3f, 1f, 1f, Color.BLACK)
    }
    private val hud = StringBuilder()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!settings.linesEnabled || settings.hidden) return
        val obs = observation ?: return
        if (System.nanoTime() - obs.timestampNanos > 1_500_000_000L) return
        val mapper = CoordinateMapper(obs.captureSize.x, obs.captureSize.y, width.toFloat(), height.toFloat())
        val scale = width / obs.captureSize.x.coerceAtLeast(1f)
        val density = resources.displayMetrics.density
        paint.pathEffect = null
        result?.let { simulation -> drawSegments(canvas, mapper, simulation) }
        shot?.let { prediction -> drawShotReadout(canvas, mapper, obs, prediction, scale, density) }
    }

    private fun drawSegments(canvas: Canvas, mapper: CoordinateMapper, simulation: SimulationResult) {
        for (segment in simulation.segments) {
            val start = mapper.captureToOverlay(segment.from); val end = mapper.captureToOverlay(segment.to)
            val lowConfidence = segment.confidence < .55f || !simulation.complete
            paint.color = when {
                lowConfidence -> Color.rgb(255, 183, 77)
                segment.kind == SegmentKind.CUE_INCOMING -> Color.WHITE
                segment.kind == SegmentKind.OBJECT_OUTGOING -> Color.rgb(59, 224, 153)
                segment.kind == SegmentKind.CUE_DEFLECTION -> Color.rgb(54, 171, 255)
                else -> Color.rgb(212, 107, 255)
            }
            paint.alpha = (settings.opacity * 255).toInt().coerceIn(20, 255)
            paint.strokeWidth = settings.thickness * resources.displayMetrics.density
            paint.pathEffect = if (lowConfidence) DashPathEffect(floatArrayOf(14f, 10f), 0f) else null
            canvas.drawLine(start.x, start.y, end.x, end.y, paint)
        }
        paint.pathEffect = null
    }

    private fun drawShotReadout(
        canvas: Canvas,
        mapper: CoordinateMapper,
        obs: TableObservation,
        prediction: ShotPrediction,
        scale: Float,
        density: Float
    ) {
        val cue = obs.balls.firstOrNull { it.cueBall } ?: return
        val cuePos = mapper.captureToOverlay(cue.center)
        val ghost = mapper.captureToOverlay(prediction.ghost)
        val alpha = (settings.opacity * 255).toInt().coerceIn(30, 255)
        val stroke = settings.thickness * density

        paint.pathEffect = null
        paint.color = Color.WHITE
        paint.alpha = alpha
        paint.strokeWidth = stroke
        canvas.drawLine(cuePos.x, cuePos.y, ghost.x, ghost.y, paint)

        paint.strokeWidth = stroke.coerceAtLeast(1.5f * density)
        canvas.drawCircle(ghost.x, ghost.y, cue.radius * scale, paint)

        paint.color = Color.rgb(59, 224, 153)
        paint.strokeWidth = stroke
        var previous = mapper.captureToOverlay(prediction.objectPath.first())
        for (index in 1 until prediction.objectPath.size) {
            val point = mapper.captureToOverlay(prediction.objectPath[index])
            canvas.drawLine(previous.x, previous.y, point.x, point.y, paint)
            previous = point
        }
        drawX(canvas, mapper.captureToOverlay(prediction.objectStop), Color.rgb(255, 82, 82), 5f * density)

        paint.color = Color.rgb(54, 171, 255)
        paint.strokeWidth = stroke
        paint.pathEffect = DashPathEffect(floatArrayOf(10f, 8f), 0f)
        previous = mapper.captureToOverlay(prediction.cuePath.first())
        for (index in 1 until prediction.cuePath.size) {
            val point = mapper.captureToOverlay(prediction.cuePath[index])
            canvas.drawLine(previous.x, previous.y, point.x, point.y, paint)
            previous = point
        }
        paint.pathEffect = null
        drawX(canvas, mapper.captureToOverlay(prediction.cueStop), Color.rgb(54, 171, 255), 5f * density)

        hud.setLength(0)
        hud.append("Cut ").append(prediction.cutAngleDeg.toInt()).append("° ").append(prediction.difficulty)
        if (prediction.powerFraction > 0f) hud.append(" · pwr ").append((prediction.powerFraction * 100).toInt()).append('%')
        hud.append(" · ").append(prediction.spinLabel)
        textPaint.textSize = 11f * density
        textPaint.alpha = alpha.coerceAtLeast(160)
        val tableTop = mapper.captureToOverlay(Vec2(obs.tableBounds.left, obs.tableBounds.top))
        val textY = (tableTop.y - 8f * density).coerceAtLeast(textPaint.textSize + 4f * density)
        canvas.drawText(hud.toString(), tableTop.x.coerceAtLeast(8f * density), textY, textPaint)
    }

    private fun drawX(canvas: Canvas, at: Vec2, color: Int, size: Float) {
        paint.color = color
        paint.strokeWidth = 2.5f
        canvas.drawLine(at.x - size, at.y - size, at.x + size, at.y + size, paint)
        canvas.drawLine(at.x - size, at.y + size, at.x + size, at.y - size, paint)
    }
}
