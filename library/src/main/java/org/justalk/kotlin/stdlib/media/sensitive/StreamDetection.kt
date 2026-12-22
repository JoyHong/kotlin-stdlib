package org.justalk.kotlin.stdlib.media.sensitive

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.nio.ByteBuffer

internal class StreamDetection(
    private val queue: DetectionQueue,
    private val config: SensitiveConfig,
    private val sink: SensitiveLogSink?,
) {
    private class Stream(
        val id: String,
        val interval: Int,
        val log: DetectionLog?,
        val sensitive: (Bitmap) -> Unit,
    ) {
        var count = 0
        var consecutiveHits = 0
        var stopped = false
        var spare: ByteArray? = null
    }

    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(Dispatchers.Default)
    private val streams = mutableMapOf<String, Stream>()
    private val pending = linkedMapOf<Stream, I420Frame>()
    private var running = false

    @Synchronized
    fun register(id: String, interval: Int, sensitive: (Bitmap) -> Unit) {
        unregister(id)
        streams[id] = Stream(id, interval, sink?.let { DetectionLog(it, "stream") }, sensitive)
    }

    @Synchronized
    fun unregister(id: String) {
        streams.remove(id)?.let { pending.remove(it) }
    }

    @Synchronized
    fun clear() {
        streams.clear()
        pending.clear()
    }

    fun submit(id: String, buffer: ByteBuffer, width: Int, height: Int, rotation: Int) {
        val stream = synchronized(this) { streams[id]?.takeUnless { it.stopped } } ?: return
        synchronized(stream) {
            if (++stream.count < stream.interval) return
            stream.count = 0
            val spare = synchronized(this) { stream.spare.also { stream.spare = null } }
            val frame = try {
                I420Frame(buffer, width, height, rotation, spare)
            } catch (e: IllegalArgumentException) {
                logFailure("input", e)
                return
            }
            synchronized(this) {
                if (streams[id] !== stream || stream.stopped) return
                // 原位替换保留排队顺序，只有被替换或已处理完的帧才能复用。
                pending.put(stream, frame)?.let { stream.spare = it.data }
                if (!running) {
                    running = true
                    scope.launch { drain() }
                }
            }
        }
    }

    private suspend fun drain() {
        while (true) {
            val (stream, frame) = synchronized(this) {
                val first = pending.keys.firstOrNull()
                if (first == null) {
                    running = false
                    return
                }
                first to pending.remove(first)!!
            }
            try {
                detect(stream, frame)
            } catch (e: Exception) {
                stream.log?.stage = "idle"
                logFailure("frame", e)
            } finally {
                synchronized(this) {
                    if (streams[stream.id] === stream && !stream.stopped) stream.spare = frame.data
                }
            }
        }
    }

    private suspend fun detect(stream: Stream, frame: I420Frame) {
        val log = stream.log
        log?.stage = STAGE_DECODE
        val input = frame.bitmap()
        var hit = false
        try {
            log?.stage = STAGE_QUEUE
            val sensitive = queue.run { classifier ->
                log?.stage = "model"
                val active = classifier()
                log?.stage = STAGE_INFERENCE
                val scores = active.classify(input, frame.rotation)
                log?.recordFrame(scores)
                scores.isSensitive(config)
            }
            stream.consecutiveHits = if (sensitive) stream.consecutiveHits + 1 else 0
            hit = stream.consecutiveHits >= 3
        } catch (e: Exception) {
            logFailure("model", e)
            return
        } catch (e: LinkageError) {
            logFailure("model", e)
            return
        } finally {
            log?.stage = "idle"
            if (!hit) input.recycle()
        }
        if (!hit) return
        if (synchronized(this) { streams[stream.id] !== stream }) {
            input.recycle()
            return
        }
        val image = frame.rotateForCallback(input)
        synchronized(this) {
            if (streams[stream.id] !== stream) {
                image.recycle()
                return
            }
            stream.stopped = true
            stream.spare = null
            pending.remove(stream)
        }
        main.post {
            val current = synchronized(this) {
                if (streams[stream.id] !== stream) false
                else {
                    streams.remove(stream.id)
                    true
                }
            }
            if (current) {
                log?.success(true, config, " streamId=${stream.id} consecutiveHits=${stream.consecutiveHits}")
                stream.sensitive(image)
            } else image.recycle()
        }
    }

    private fun logFailure(stage: String, error: Throwable) {
        val message = "media=stream failed stage=$stage"
        val logger = sink
        if (logger == null) {
            Log.e("SensitiveDetector", message, error)
        } else {
            runCatching { logger.log(Log.ERROR, "SensitiveDetector", message, error) }
        }
    }
}
