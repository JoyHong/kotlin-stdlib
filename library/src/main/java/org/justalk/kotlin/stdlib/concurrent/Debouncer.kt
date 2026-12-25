package org.justalk.kotlin.stdlib.concurrent

import android.os.Handler
import android.os.Looper

/**
 * 每次提交重新计时，经过 [delayMillis] 毫秒没有新提交后，在主线程执行最后一个任务。
 * 持有页面引用时，页面销毁前应调用 [cancel]。已开始执行的任务不会被中断。
 */
class Debouncer(private val delayMillis: Long) {
    // 每个实例独占 Handler，取消时不会影响同一 Looper 上的其他任务。
    private val handler = Handler(Looper.getMainLooper())

    @Synchronized
    fun submit(task: Runnable) {
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed(task, delayMillis)
    }

    @Synchronized
    fun cancel() {
        handler.removeCallbacksAndMessages(null)
    }
}
