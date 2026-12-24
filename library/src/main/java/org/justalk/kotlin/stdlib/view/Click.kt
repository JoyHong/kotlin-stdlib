package org.justalk.kotlin.stdlib.view

import android.os.SystemClock
import android.view.View
import org.justalk.kotlin.stdlib.R

/** 两次有效点击的默认最小间隔（毫秒）。 */
private const val DEFAULT_CLICK_THROTTLE_MS = 500L

/** 每个 View 独立计时，窗口内的点击不延长窗口，非正间隔不限制点击。 */
@JvmOverloads
fun View.tryConsumeThrottleClick(intervalMs: Long = DEFAULT_CLICK_THROTTLE_MS): Boolean {
    if (intervalMs <= 0L) return true
    val now = SystemClock.elapsedRealtime()
    val lastClick = getTag(R.id.stdlib_last_click_elapsed_ms) as? Long
    if (lastClick != null && now - lastClick in 0 until intervalMs) return false
    setTag(R.id.stdlib_last_click_elapsed_ms, now)
    return true
}

/** 仅响应每个时间窗口内的第一次点击，重新设置监听器时保留该 View 的计时。 */
@JvmOverloads
fun View.setOnThrottleClickListener(
    intervalMs: Long = DEFAULT_CLICK_THROTTLE_MS,
    listener: View.OnClickListener
) {
    setOnClickListener { if (it.tryConsumeThrottleClick(intervalMs)) listener.onClick(it) }
}
