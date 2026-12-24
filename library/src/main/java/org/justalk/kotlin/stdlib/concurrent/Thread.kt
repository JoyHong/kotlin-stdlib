package org.justalk.kotlin.stdlib.concurrent

import android.os.Looper

/** 当前线程是否为 Android 主线程。 */
val isMainThread: Boolean
    get() = Looper.getMainLooper().thread === Thread.currentThread()
