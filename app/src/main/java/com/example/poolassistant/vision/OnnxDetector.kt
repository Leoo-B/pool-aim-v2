package com.example.poolassistant.vision

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import com.example.poolassistant.core.Vec2
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.nio.FloatBuffer
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.min

data class OnnxScene(
    val playArea: RectF?,
    val holes: List<Vec2>,
    val balls: List<Vec2>,
    val ballRadii: List<Float>,
    val cue: Vec2?,
    val guideline: RectF?,
    val force: RectF?,
    val spin: RectF?,
    val inferenceMs: Float
)

@Singleton
class OnnxDetector @Inject constructor(@ApplicationContext private val context: Context) {
    private val env = OrtEnvironment.getEnvironment()
    private var session: OrtSession? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    @Synchronized
    fun detect(bitmap: Bitmap): OnnxScene {
        val started = System.nanoTime()
        val session = ensureSession() ?: return OnnxScene(null, emptyList(), emptyList(), emptyList(), null, null, null, null, -1f)
        val size = YoloDecoder.INPUT_SIZE
        val scale = min(size.toFloat() / bitmap.width, size.toFloat() / bitmap.height)
        val drawWidth = bitmap.width * scale
        val drawHeight = bitmap.height * scale
        val padX = (size - drawWidth) / 2f
        val padY = (size - drawHeight) / 2f
        val input = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(size * size)
        var tensor: OnnxTensor? = null
        var result: OrtSession.Result? = null
        try {
            val canvas = Canvas(input)
            canvas.drawColor(Color.rgb(114, 114, 114))
            canvas.drawBitmap(bitmap, null, RectF(padX, padY, padX + drawWidth, padY + drawHeight), paint)
            input.getPixels(pixels, 0, size, 0, 0, size, size)
            val buffer = FloatBuffer.allocate(3 * size * size)
            for (channel in 0 until 3) {
                for (y in 0 until size) {
                    val row = y * size
                    for (x in 0 until size) {
                        val pixel = pixels[row + x]
                        val value = when (channel) {
                            0 -> (pixel shr 16) and 0xFF
                            1 -> (pixel shr 8) and 0xFF
                            else -> pixel and 0xFF
                        }
                        buffer.put(value / 255f)
                    }
                }
            }
            buffer.rewind()
            tensor = OnnxTensor.createTensor(env, buffer, longArrayOf(1, 3, size.toLong(), size.toLong()))
            val name = session.inputNames.first()
            result = session.run(mapOf(name to tensor))
            @Suppress("UNCHECKED_CAST")
            val raw = result.get(0).value as Array<Array<FloatArray>>
            val detections = YoloDecoder.decode(raw)
            fun point(x: Float, y: Float) = Vec2((x - padX) / scale, (y - padY) / scale)
            fun box(d: YoloDetection) = RectF(
                point(d.cx - d.width / 2f, d.cy - d.height / 2f).x,
                point(d.cx - d.width / 2f, d.cy - d.height / 2f).y,
                point(d.cx + d.width / 2f, d.cy + d.height / 2f).x,
                point(d.cx + d.width / 2f, d.cy + d.height / 2f).y
            )
            val play = detections.filter { it.label == YoloDecoder.CLASS_PLAY_AREA }
                .maxByOrNull { it.width * it.height }?.let(::box)
            val holes = detections.filter { it.label == YoloDecoder.CLASS_HOLE }
                .map { point(it.cx, it.cy) }
            val balls = detections.filter { it.label == YoloDecoder.CLASS_BALL }
                .map { point(it.cx, it.cy) }
            val radii = detections.filter { it.label == YoloDecoder.CLASS_BALL }
                .map { min(it.width, it.height) / 2f / scale }
            val cue = detections.filter { it.label == YoloDecoder.CLASS_WHITE }
                .maxByOrNull { it.score }?.let { point(it.cx, it.cy) }
            fun largest(label: Int) = detections.filter { it.label == label }
                .maxByOrNull { it.width * it.height }?.let(::box)
            return OnnxScene(
                play, holes, balls, radii, cue,
                largest(YoloDecoder.CLASS_GUIDELINE),
                largest(YoloDecoder.CLASS_FORCE),
                largest(YoloDecoder.CLASS_SPIN),
                (System.nanoTime() - started) / 1_000_000f
            )
        } finally {
            result?.close()
            tensor?.close()
            input.recycle()
        }
    }

    @Synchronized
    fun close() {
        session?.close()
        session = null
    }

    private fun ensureSession(): OrtSession? {
        session?.let { return it }
        val model = File(context.filesDir, "pool-detector.onnx")
        if (!model.exists() || model.length() < 1_000_000L) {
            context.assets.open("best.onnx").use { input ->
                model.outputStream().use { output -> input.copyTo(output) }
            }
        }
        val options = OrtSession.SessionOptions().apply { setNumThreads(2) }
        return try {
            OrtEnvironment.getEnvironment().createSession(model.absolutePath, options).also { session = it }
        } catch (error: Exception) {
            model.delete()
            null
        }
    }
}
