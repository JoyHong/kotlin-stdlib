package org.justalk.kotlin.stdlib.media.sensitive

import ai.onnxruntime.OrtException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal class DetectionQueue(private val modelPath: String) {
    private val files = Mutex()
    private val cleanupScope = CoroutineScope(Dispatchers.IO)
    private var classifier: FrameClassifier? = null
    private var idleRelease: Job? = null
    private var pending = 0

    // 排队和处理文件期间始终沿用调用方的 Job，便于取消。
    suspend fun run(detect: suspend (classifier: () -> FrameClassifier) -> Boolean): Boolean {
        currentCoroutineContext().ensureActive()
        submitted()
        try {
            return files.withLock {
                withContext(Dispatchers.IO) {
                    try {
                        detect {
                            ensureActive()
                            val active = classifier ?: FrameClassifier(modelPath).also { classifier = it }
                            ensureActive()
                            active
                        }.also { ensureActive() }
                    } catch (error: OrtException) {
                        // 宿主可能在原路径替换不兼容的模型，下次检测时重新加载。
                        val failed = classifier
                        classifier = null
                        try {
                            failed?.close()
                        } catch (closeError: Throwable) {
                            error.addSuppressed(closeError)
                        }
                        throw error
                    }
                }
            }
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            throw e
        } finally {
            finished()
        }
    }

    // 等待上一次关闭完成的任务也计入排队数量。
    @Synchronized
    private fun submitted() {
        pending++
        idleRelease?.cancel()
        idleRelease = null
    }

    @Synchronized
    private fun finished() {
        pending--
        if (pending != 0 || classifier == null) return
        idleRelease = cleanupScope.launch {
            delay(60_000)
            files.withLock {
                val expired = synchronized(this@DetectionQueue) {
                    ensureActive()
                    classifier.also { classifier = null }
                }
                try {
                    expired?.close()
                } catch (_: OrtException) {
                    // 此时已无调用方，关闭失败的 Session 也不再复用。
                }
            }
        }
    }
}
