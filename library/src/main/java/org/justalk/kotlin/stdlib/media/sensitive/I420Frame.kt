package org.justalk.kotlin.stdlib.media.sensitive

import android.graphics.Bitmap
import android.graphics.Matrix
import java.nio.ByteBuffer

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

    // 保留原分辨率，由 FrameClassifier 一次完成旋转和等比缩放。
    fun bitmap(): Bitmap {
        val plane = width * height
        val image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val row = IntArray(width)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val uv = plane + y / 2 * (width / 2) + x / 2
                // 按 BT.601 有限范围转换 I420。
                val luma = 298 * ((data[y * width + x].toInt() and 255) - 16) + 128
                val u = (data[uv].toInt() and 255) - 128
                val v = (data[uv + plane / 4].toInt() and 255) - 128
                val r = ((luma + 409 * v) shr 8).coerceIn(0, 255)
                val g = ((luma - 100 * u - 208 * v) shr 8).coerceIn(0, 255)
                val b = ((luma + 516 * u) shr 8).coerceIn(0, 255)
                row[x] = (255 shl 24) or (r shl 16) or (g shl 8) or b
            }
            image.setPixels(row, 0, width, 0, y, width, 1)
        }
        return image
    }

    fun rotateForCallback(image: Bitmap): Bitmap {
        if (rotation == 0) return image
        val matrix = Matrix().apply { setRotate(rotation.toFloat()) }
        return Bitmap.createBitmap(image, 0, 0, width, height, matrix, false).also { image.recycle() }
    }
}
