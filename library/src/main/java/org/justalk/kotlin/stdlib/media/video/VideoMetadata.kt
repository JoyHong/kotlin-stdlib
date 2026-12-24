package org.justalk.kotlin.stdlib.media.video

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.annotation.WorkerThread
import java.io.IOException

/** 视频原始尺寸及播放信息，尺寸单位为像素。 */
data class VideoMetadata(
    /** 未应用旋转的编码宽度。 */
    val width: Int,
    /** 未应用旋转的编码高度。 */
    val height: Int,
    /** 顺时针旋转角度，未提供时为 0。 */
    val rotation: Int,
    /** 视频时长（毫秒），未提供时为 0。 */
    val durationMs: Long,
    /** 媒体容器类型，未提供时为 null。 */
    val mimeType: String?
) {
    /** 竖横轴是否因旋转互换。 */
    private val swapsAxes get() = rotation == 90 || rotation == 270

    /** 应用旋转后的显示宽度。 */
    val displayWidth get() = if (swapsAxes) height else width

    /** 应用旋转后的显示高度。 */
    val displayHeight get() = if (swapsAxes) width else height
}

/** 同步读取视频元数据。无法访问、数据格式无效或无有效视频尺寸时返回 null。 */
@WorkerThread
fun Uri.getVideoMetadata(context: Context): VideoMetadata? {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(context, this)
        val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toInt() ?: return null
        val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toInt() ?: return null
        if (width <= 0 || height <= 0) return null
        VideoMetadata(
            width, height,
            rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toInt() ?: 0,
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong() ?: 0L,
            mimeType = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
        )
    } catch (_: RuntimeException) {
        null
    } catch (_: IOException) {
        null
    } finally {
        // 释放失败不覆盖已经读取的结果。
        try {
            retriever.release()
        } catch (_: IOException) {
        }
    }
}
