package org.justalk.kotlin.stdlib.media.sensitive

import android.net.Uri
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.CancellationException
import java.util.concurrent.atomic.AtomicLong

/** Receives Android Log priorities and complete media URIs. Avoid retaining an Activity. */
fun interface SensitiveLogSink {
    fun log(priority: Int, tag: String, message: String, throwable: Throwable?)
}

private val nextTaskId = AtomicLong()
private const val STAGE_QUEUE = "queue"
internal const val STAGE_DECODE = "decode"
internal const val STAGE_INFERENCE = "inference"

// Wrap the entire submission, including time waiting for a worker and delivery to the caller.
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
        // Exclude the host's start callback from queue wait time.
        stageStartNs = SystemClock.elapsedRealtimeNanos()
    }

    // Record each successful inference before checking for an early exit.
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
            // A host logger must never replace a result, failure or cancellation.
        }
    }
}
