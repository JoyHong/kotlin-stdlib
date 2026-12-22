package org.justalk.kotlin.stdlib.media.sensitive

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import org.justalk.kotlin.stdlib.context.ContextUtils
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal const val INPUT_SIZE = 224
private const val ASSET_PREFIX = "file:///android_asset/"
private const val PLANE = INPUT_SIZE * INPUT_SIZE

internal data class FrameScores(val nsfl: Float, val nsfw: Float) {
    fun isSensitive(config: SensitiveConfig): Boolean =
        nsfw >= config.nsfwThreshold || nsfl >= config.nsflThreshold
}

private fun openSession(modelPath: String): OrtSession =
    OrtSession.SessionOptions().use { options ->
        val environment = OrtEnvironment.getEnvironment()
        if (!modelPath.startsWith(ASSET_PREFIX)) {
            environment.createSession(modelPath, options)
        } else {
            val app = checkNotNull(ContextUtils.getApplication()) { "Application is unavailable" }
            val model = app.assets.open(modelPath.removePrefix(ASSET_PREFIX)).use { it.readBytes() }
            environment.createSession(model, options)
        }
    }

// 每个队列串行复用推理缓冲区，空闲时与 Session 一起释放。
internal class FrameClassifier(modelPath: String) {
    private val pixels = IntArray(PLANE)
    private val rgb = ByteBuffer.allocateDirect(3 * PLANE * Float.SIZE_BYTES)
        .order(ByteOrder.nativeOrder()).asFloatBuffer()
    private val shape = longArrayOf(1, 3, INPUT_SIZE.toLong(), INPUT_SIZE.toLong())

    private val target by lazy { Bitmap.createBitmap(INPUT_SIZE, INPUT_SIZE, Bitmap.Config.ARGB_8888) }
    private val canvas by lazy { Canvas(target) }
    private val bounds = RectF()
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val session = openSession(modelPath)

    fun close() = session.close()

    fun classify(frame: Bitmap, rotation: Int = 0): FrameScores {
        // 保留完整画面，复用目标位图前清空上一帧的内容。
        val center = INPUT_SIZE / 2f
        val scale = center / maxOf(frame.width, frame.height)
        val halfWidth = frame.width * scale
        val halfHeight = frame.height * scale
        bounds.set(center - halfWidth, center - halfHeight, center + halfWidth, center + halfHeight)
        val output = canvas
        output.drawColor(Color.BLACK)
        output.save()
        try {
            output.rotate(rotation.toFloat(), center, center)
            output.drawBitmap(frame, null, bounds, paint)
        } finally {
            output.restore()
        }
        target.getPixels(pixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)
        return infer()
    }

    private fun infer(): FrameScores {
        // XS 模型内部已完成 RGB 归一化和 Softmax 计算。
        for (i in pixels.indices) {
            rgb.put(i, Color.red(pixels[i]).toFloat())
            rgb.put(PLANE + i, Color.green(pixels[i]).toFloat())
            rgb.put(2 * PLANE + i, Color.blue(pixels[i]).toFloat())
        }
        OnnxTensor.createTensor(OrtEnvironment.getEnvironment(), rgb, shape).use { input ->
            session.run(mapOf("image" to input), setOf("probabilities")).use { result ->
                val scores = (result[0].value as Array<*>)[0] as FloatArray
                return FrameScores(nsfl = scores[0], nsfw = scores[1])
            }
        }
    }
}
