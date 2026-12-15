package org.justalk.kotlin.stdlib.media.sensitive

import ai.onnxruntime.OrtException
import ai.onnxruntime.OrtSession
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
    private var session: OrtSession? = null
    private var idleRelease: Job? = null
    private var pending = 0

    // Keep the caller's Job while waiting and processing the entire file.
    suspend fun run(detect: suspend (session: () -> OrtSession) -> Boolean): Boolean {
        currentCoroutineContext().ensureActive()
        submitted()
        try {
            return files.withLock {
                withContext(Dispatchers.IO) {
                    try {
                        detect {
                            ensureActive()
                            val active = session ?: openSession(modelPath).also { session = it }
                            ensureActive()
                            active
                        }.also { ensureActive() }
                    } catch (error: OrtException) {
                        // The host may replace an incompatible model at the same path.
                        val failed = session
                        session = null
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

    // Count waiters too, including a file waiting for a close already in progress.
    @Synchronized
    private fun submitted() {
        pending++
        idleRelease?.cancel()
        idleRelease = null
    }

    @Synchronized
    private fun finished() {
        pending--
        if (pending != 0 || session == null) return
        idleRelease = cleanupScope.launch {
            delay(60_000)
            files.withLock {
                val expired = synchronized(this@DetectionQueue) {
                    ensureActive()
                    session.also { session = null }
                }
                try {
                    expired?.close()
                } catch (_: OrtException) {
                    // No caller remains. Never reuse a session after a failed close.
                }
            }
        }
    }
}
