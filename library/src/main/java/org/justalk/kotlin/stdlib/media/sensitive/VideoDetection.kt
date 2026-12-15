package org.justalk.kotlin.stdlib.media.sensitive

import ai.onnxruntime.OrtSession
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.Closeable
import java.io.IOException

private const val VIDEO_SAMPLE_INTERVAL_US = 500_000L

internal suspend fun detectVideo(
    uri: Uri,
    session: OrtSession,
    config: SensitiveConfig,
    log: DetectionLog?,
): Boolean {
    log?.stage = "open"
    val retriever = MediaMetadataRetriever()
    // MediaMetadataRetriever.close() requires API 29. Keep the original failure if release also fails.
    Closeable { retriever.release() }.use {
        val source = mediaResolver.openAssetFileDescriptor(uri, "r")
            ?: throw IOException("Cannot open video")
        source.use {
            if (it.declaredLength < 0) {
                retriever.setDataSource(it.fileDescriptor)
            } else {
                retriever.setDataSource(it.fileDescriptor, it.startOffset, it.declaredLength)
            }
        }
        val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            ?.toLongOrNull()?.takeIf { it > 0 } ?: throw IOException("Invalid video duration")
        val durationUs = durationMs * 1000L
        val limit = config.maxVideoSamples
        val jobContext = currentCoroutineContext()
        val classifier = FrameClassifier()
        var hasValidFrame = false
        var extractionFailure: RuntimeException? = null
        for (index in 0 until limit) {
            jobContext.ensureActive()
            val timeUs = if (durationUs <= limit * VIDEO_SAMPLE_INTERVAL_US) {
                index * VIDEO_SAMPLE_INTERVAL_US
            } else {
                // floor(durationUs * index / limit) without overflowing the intermediate product.
                durationUs / limit * index + durationUs % limit * index / limit
            }
            if (timeUs >= durationUs) break
            log?.stage = STAGE_DECODE
            val frame = try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    // Keep the short side at least 224 px for common ratios up to 2:1.
                    retriever.getScaledFrameAtTime(
                        timeUs, MediaMetadataRetriever.OPTION_CLOSEST, INPUT_SIZE * 2, INPUT_SIZE * 2
                    )
                } else {
                    retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: RuntimeException) {
                extractionFailure = e
                null
            }
            if (frame == null) {
                if (log != null) log.failedExtractions++
                continue
            }

            val scores = try {
                jobContext.ensureActive()
                log?.stage = STAGE_INFERENCE
                classifier.classify(frame, session).also { log?.stage = "release" }
            } finally {
                frame.recycle()
            }
            jobContext.ensureActive()
            hasValidFrame = true
            log?.recordFrame(scores)
            if (scores.isSensitive(config)) return true
        }
        jobContext.ensureActive()
        if (!hasValidFrame) {
            throw extractionFailure ?: IOException("Cannot extract any video frame")
        }
        log?.stage = "release"
        return false
    }
}
