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
    val nsfwThreshold: Float = 0.6f,
    val nsflThreshold: Float = 0.6f,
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

    /** Checks the device and the host's ORT installation before initializing inference. */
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

    /** Pass a verified local file path or file:///android_asset/... from the host app. */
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
     * Registers [streamId] for one detection, replacing any previous registration for that ID.
     * Samples every [frameInterval] frames, starting at frame [frameInterval].
     *
     * The first sensitive frame stops detection. The stream is automatically unregistered
     * before [onSensitive] runs on the main thread. The host owns the returned bitmap.
     * Call [registerStream] again to resume detection, or [unregisterStream] to stop early.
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

    /** Packed I420 at the current position. Clockwise rotation in degrees. Safe to reuse on return. */
    fun analyzeFrame(streamId: String, buffer: ByteBuffer, width: Int, height: Int, rotation: Int = 0) {
        streams?.submit(streamId, buffer, width, height, rotation)
    }

    fun unregisterStream(streamId: String) {
        streams?.unregister(streamId)
    }

    suspend fun isSensitiveImage(uri: Uri): Boolean = logDetection(logSink, config, "image", uri) { log ->
        queue.run { session ->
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
                val active = session()
                log?.stage = STAGE_INFERENCE
                val scores = FrameClassifier().classify(image, active)
                log?.stage = "release"
                log?.recordFrame(scores)
                scores.isSensitive(config)
            } finally {
                image.recycle()
            }
        }
    }

    suspend fun isSensitiveVideo(uri: Uri): Boolean = logDetection(logSink, config, "video", uri) { log ->
        queue.run { session ->
            log?.stage = "model"
            detectVideo(uri, session(), config, log)
        }
    }
}
