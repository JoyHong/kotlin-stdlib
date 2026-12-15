package org.justalk.kotlin.stdlib.media.sensitive

import android.graphics.Bitmap
import android.graphics.Matrix
import java.nio.ByteBuffer

internal class I420Frame(buffer: ByteBuffer, private val width: Int, private val height: Int, private val rotation: Int) {
    private val data: ByteArray

    init {
        require(width > 0 && height > 0 && width % 2 == 0 && height % 2 == 0) { "Expected even I420 dimensions" }
        require(rotation == 0 || rotation == 90 || rotation == 180 || rotation == 270) { "Invalid rotation" }
        val size = width.toLong() * height * 3 / 2
        require(size <= buffer.remaining()) { "Incomplete I420 frame" }
        data = ByteArray(size.toInt())
        buffer.duplicate().get(data)
    }

    // Reduce before RGB conversion. Only a confirmed hit needs the full resolution.
    fun bitmap(fullSize: Boolean): Bitmap {
        val w = if (fullSize) width else minOf(width, INPUT_SIZE * 2)
        val h = if (fullSize) height else minOf(height, INPUT_SIZE * 2)
        val plane = width * height
        val image = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val row = IntArray(w)
        for (y in 0 until h) {
            val sy = if (fullSize) y else ((y + 0.5) * height / h).toInt()
            for (x in 0 until w) {
                val sx = if (fullSize) x else ((x + 0.5) * width / w).toInt()
                val uv = plane + sy / 2 * (width / 2) + sx / 2
                // I420, limited-range BT.601.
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
        if (rotation == 0) return image
        val matrix = Matrix().apply { setRotate(rotation.toFloat()) }
        return Bitmap.createBitmap(image, 0, 0, w, h, matrix, false).also { image.recycle() }
    }
}
