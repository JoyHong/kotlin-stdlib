package org.justalk.kotlin.stdlib.media.sensitive

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Process
import dalvik.system.BaseDexClassLoader
import org.justalk.kotlin.stdlib.context.ContextUtils
import java.io.IOException
import java.nio.ByteBuffer

internal val mediaResolver: ContentResolver
    get() = checkNotNull(ContextUtils.getApplication()) { "Application is unavailable" }.contentResolver

data class SensitiveConfig(
    val nsfwThreshold: Float = 0.75f,
    val nsflThreshold: Float = 0.75f,
    val maxVideoSamples: Int = 120,
) {
    init {
        require(maxVideoSamples > 0) { "maxVideoSamples must be positive" }
    }
}

object SensitiveDetector {
    @Volatile private var streams: StreamDetection? = null
    private lateinit var queue: DetectionQueue
    private lateinit var config: SensitiveConfig
    private var logSink: SensitiveLogSink? = null

    /** 初始化前检查设备和宿主提供的 ONNX Runtime。 */
    fun isSupported(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || !Process.is64Bit() ||
            Build.SUPPORTED_64_BIT_ABIS.firstOrNull() != "arm64-v8a"
        ) return false
        val loader = SensitiveDetector::class.java.classLoader as? BaseDexClassLoader ?: return false
        if (loader.findLibrary("onnxruntime4j_jni") == null) return false
        return try {
            Class.forName("ai.onnxruntime.OrtEnvironment", false, loader)
            true
        } catch (_: ClassNotFoundException) {
            false
        } catch (_: LinkageError) {
            false
        }
    }

    /** 传入宿主已校验的本地文件路径或 file:///android_asset/...。 */
    fun initialize(
        modelPath: String,
        config: SensitiveConfig = SensitiveConfig(),
        logSink: SensitiveLogSink? = null,
    ) {
        check(isSupported()) { "Sensitive detection requires API 26+, an ARM64 process and ONNX Runtime" }
        this.queue = DetectionQueue(modelPath)
        this.config = config
        this.logSink = logSink
        streams?.clear()
        streams = StreamDetection(DetectionQueue(modelPath), config, logSink)
    }

    /**
     * 注册实时视频流，覆盖同一 [streamId] 的旧注册，从第 [frameInterval] 帧开始每隔 [frameInterval] 帧抽检一次。
     *
     * 连续 3 次有效抽检达到任一分类阈值后自动注销，主线程回调 [onSensitive]，第 3 帧的 Bitmap 由宿主管理。
     * 重新调用 [registerStream] 可恢复检测，调用 [unregisterStream] 可提前停止。
     */
    fun registerStream(
        streamId: String,
        frameInterval: Int = 30,
        onSensitive: (Bitmap) -> Unit,
    ) {
        require(frameInterval > 0) { "frameInterval must be positive" }
        checkNotNull(streams) { "Initialize SensitiveDetector first" }
            .register(streamId, frameInterval, onSensitive)
    }

    /** 从当前位置读取紧密排列的 I420 数据，旋转角度按顺时针计，返回后可立即复用缓冲区。 */
    fun analyzeFrame(streamId: String, buffer: ByteBuffer, width: Int, height: Int, rotation: Int = 0) {
        streams?.submit(streamId, buffer, width, height, rotation)
    }

    fun unregisterStream(streamId: String) {
        streams?.unregister(streamId)
    }

    suspend fun isSensitiveImage(uri: Uri): Boolean = logDetection(logSink, config, "image", uri) { log ->
        queue.run { classifier ->
            val options = BitmapFactory.Options()
            fun decode(): Bitmap? {
                log?.stage = "open"
                val stream = mediaResolver.openInputStream(uri)
                    ?: throw IOException("Cannot open image")
                log?.stage = STAGE_DECODE
                return stream.use { BitmapFactory.decodeStream(it, null, options) }
            }

            options.inJustDecodeBounds = true
            decode()
            val shortSide = minOf(options.outWidth, options.outHeight)
            options.inSampleSize = Integer.highestOneBit(shortSide / INPUT_SIZE).coerceAtLeast(1)
            options.inJustDecodeBounds = false
            val image = decode()
                ?: throw IOException("Cannot decode image")
            try {
                log?.stage = "model"
                val active = classifier()
                log?.stage = STAGE_INFERENCE
                val scores = active.classify(image)
                log?.stage = "release"
                log?.recordFrame(scores)
                scores.isSensitive(config)
            } finally {
                image.recycle()
            }
        }
    }

    suspend fun isSensitiveVideo(uri: Uri): Boolean = logDetection(logSink, config, "video", uri) { log ->
        queue.run { classifier ->
            log?.stage = "model"
            detectVideo(uri, classifier(), config, log)
        }
    }
}
