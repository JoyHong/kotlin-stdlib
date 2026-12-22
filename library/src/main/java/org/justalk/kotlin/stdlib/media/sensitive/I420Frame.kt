package org.justalk.kotlin.stdlib.media.sensitive

import android.graphics.Bitmap
import android.graphics.Matrix
import java.nio.ByteBuffer
import kotlin.math.roundToInt

internal class I420Frame(
    buffer: ByteBuffer,
    private val width: Int,
    private val height: Int,
    val rotation: Int,
    spare: ByteArray?,
) {
    val data: ByteArray

    init {
        require(width > 0 && height > 0 && width % 2 == 0 && height % 2 == 0) { "Expected even I420 dimensions" }
        require(rotation == 0 || rotation == 90 || rotation == 180 || rotation == 270) { "Invalid rotation" }
        val size = width.toLong() * height * 3 / 2
        require(size <= buffer.remaining()) { "Incomplete I420 frame" }
        data = spare?.takeIf { it.size == size.toInt() } ?: ByteArray(size.toInt())
        buffer.duplicate().get(data)
    }

    // 先降采样再转 RGB，仅在命中后生成原分辨率图片。
    fun bitmap(fullSize: Boolean): Bitmap {
        val scale = if (fullSize) 1.0 else minOf(1.0, INPUT_SIZE * 2.0 / maxOf(width, height))
        val w = (width * scale).roundToInt().coerceAtLeast(1)
        val h = (height * scale).roundToInt().coerceAtLeast(1)
        val plane = width * height
        val image = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val row = IntArray(w)
        for (y in 0 until h) {
            val sy = if (fullSize) y else ((y + 0.5) * height / h).toInt()
            for (x in 0 until w) {
                val sx = if (fullSize) x else ((x + 0.5) * width / w).toInt()
                val uv = plane + sy / 2 * (width / 2) + sx / 2
                // 按 BT.601 有限范围转换 I420。
                val luma = 298 * ((data[sy * width + sx].toInt() and 255) - 16) + 128
                val u = (data[uv].toInt() and 255) - 128
                val v = (data[uv + plane / 4].toInt() and 255) - 128
                val r = ((luma + 409 * v) shr 8).coerceIn(0, 255)
                val g = ((luma - 100 * u - 208 * v) shr 8).coerceIn(0, 255)
                val b = ((luma + 516 * u) shr 8).coerceIn(0, 255)
                row[x] = (255 shl 24) or (r shl 16) or (g shl 8) or b
            }
            image.setPixels(row, 0, w, 0, y, w, 1)
        }
        if (!fullSize || rotation == 0) return image
        val matrix = Matrix().apply { setRotate(rotation.toFloat()) }
        return Bitmap.createBitmap(image, 0, 0, w, h, matrix, false).also { image.recycle() }
    }
}
