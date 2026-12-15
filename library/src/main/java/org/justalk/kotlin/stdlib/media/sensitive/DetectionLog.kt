package org.justalk.kotlin.stdlib.media.sensitive

import android.net.Uri
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.CancellationException
import java.util.concurrent.atomic.AtomicLong

/** 接收 Android 日志级别和完整媒体 URI，避免持有 Activity 引用。 */
fun interface SensitiveLogSink {
    fun log(priority: Int, tag: String, message: String, throwable: Throwable?)
}

private val nextTaskId = AtomicLong()
private const val STAGE_QUEUE = "queue"
internal const val STAGE_DECODE = "decode"
internal const val STAGE_INFERENCE = "inference"

// 总耗时包含排队等待和向调用方交付结果的时间。
internal suspend fun logDetection(
    sink: SensitiveLogSink?,
    config: SensitiveConfig,
    media: String,
    uri: Uri,
    detect: suspend (DetectionLog?) -> Boolean,
): Boolean {
    if (sink == null) return detect(null)
    val log = DetectionLog(sink, media)
    log.start(uri)
    val result = try {
        detect(log)
    } catch (error: Throwable) {
        log.failure(error)
        throw error
    }
    log.success(result, config)
    return result
}

internal class DetectionLog(private val sink: SensitiveLogSink, private val media: String) {
    private val task = nextTaskId.incrementAndGet()
    private val startNs = SystemClock.elapsedRealtimeNanos()
    private var stageStartNs = startNs
    private var queueNs = 0L
    private var decodeNs = 0L
    private var inferenceNs = 0L
    private var detectedFrames = 0
    private var maxNsfw = 0f
    private var maxNsfl = 0f
    var failedExtractions = 0

    var stage = STAGE_QUEUE
        set(value) {
            val now = SystemClock.elapsedRealtimeNanos()
            val elapsed = now - stageStartNs
            when (field) {
                STAGE_QUEUE -> queueNs += elapsed
                STAGE_DECODE -> decodeNs += elapsed
                STAGE_INFERENCE -> inferenceNs += elapsed
            }
            stageStartNs = now
            field = value
        }

    fun start(uri: Uri) {
        emit(Log.INFO, "start uri=$uri")
        // 排队耗时不包含宿主处理开始日志的时间。
        stageStartNs = SystemClock.elapsedRealtimeNanos()
    }

    // 提前退出前也要统计本次成功推理。
    fun recordFrame(scores: FrameScores) {
        detectedFrames++
        maxNsfw = maxOf(maxNsfw, scores.nsfw)
        maxNsfl = maxOf(maxNsfl, scores.nsfl)
    }

    fun success(result: Boolean, config: SensitiveConfig) {
        finish(Log.INFO, "success result=$result nsfwThreshold=${config.nsfwThreshold}" +
            " nsflThreshold=${config.nsflThreshold} maxNsfw=$maxNsfw maxNsfl=$maxNsfl")
    }

    fun failure(error: Throwable) {
        if (error is CancellationException) {
            finish(Log.INFO, "cancelled stage=$stage")
        } else {
            finish(Log.ERROR, "failed stage=$stage error=${error.javaClass.name}", error)
        }
    }

    private fun finish(priority: Int, status: String, error: Throwable? = null) {
        stage = "end"
        val frames = if (media == "video") {
            " detectedFrames=$detectedFrames failedExtractions=$failedExtractions"
        } else ""
        emit(priority, "$status$frames queueMs=${queueNs / 1_000_000} decodeMs=${decodeNs / 1_000_000}" +
            " inferenceMs=${inferenceNs / 1_000_000} totalMs=${(stageStartNs - startNs) / 1_000_000}", error)
    }

    private fun emit(priority: Int, message: String, error: Throwable? = null) {
        try {
            sink.log(priority, "SensitiveDetector", "task=$task media=$media $message", error)
        } catch (_: Throwable) {
            // 宿主日志异常不能影响检测结果、异常传递或任务取消。
        }
    }
}
