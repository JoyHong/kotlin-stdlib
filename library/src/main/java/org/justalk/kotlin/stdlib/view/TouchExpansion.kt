package org.justalk.kotlin.stdlib.view

import android.graphics.Rect
import android.view.MotionEvent
import android.view.TouchDelegate
import android.view.View
import android.view.ViewGroup
import org.justalk.kotlin.stdlib.R
import org.justalk.kotlin.stdlib.graphics.dp
import java.lang.ref.WeakReference

/**
 * 扩大触摸范围，各方向单位为像素。未指定的方向按最小 48dp 补齐，start/end 跟随布局方向。
 * 默认使用直接父容器，也可指定祖先容器。重复调用以第一次配置为准。
 */
@JvmOverloads
fun View.expand(
    start: Int = Int.MAX_VALUE,
    top: Int = Int.MAX_VALUE,
    end: Int = Int.MAX_VALUE,
    bottom: Int = Int.MAX_VALUE,
    delegateParent: ViewGroup? = null
) {
    if (getTag(R.id.stdlib_touch_expansion) != null) return
    val expansion = TouchExpansion(start, top, end, bottom, delegateParent)
    setTag(R.id.stdlib_touch_expansion, expansion)
    addOnAttachStateChangeListener(expansion)
    if (isAttachedToWindow) expansion.onViewAttachedToWindow(this)
}

/** 跟随控件挂载周期注册热区，避免被复用的控件持有旧容器。 */
private class TouchExpansion(
    /** 逻辑起始侧扩展量。 */
    private val start: Int,
    /** 顶部扩展量。 */
    private val top: Int,
    /** 逻辑结束侧扩展量。 */
    private val end: Int,
    /** 底部扩展量。 */
    private val bottom: Int,
    delegateParent: ViewGroup?
) : View.OnAttachStateChangeListener {
    /** 显式指定的祖先失效时，不将坐标误用于其他容器。 */
    private val ancestor = delegateParent?.let { WeakReference(it) }
    /** 仅在挂载期间持有代理。 */
    private var delegate: TouchGroup? = null

    /** 同一个宿主的多个子控件共享代理。 */
    override fun onViewAttachedToWindow(v: View) {
        val host = if (ancestor == null) v.parent as? ViewGroup else ancestor.get()
        host ?: return
        var parent = v.parent
        while (parent !== host) parent = parent?.parent ?: return
        val group = host.touchDelegate as? TouchGroup
            ?: TouchGroup(host, host.touchDelegate).also { host.touchDelegate = it }
        group.targets[v] = this
        delegate = group
    }

    /** 离开窗口后解除旧宿主对控件的引用。 */
    override fun onViewDetachedFromWindow(v: View) {
        delegate?.remove(v)
        delegate = null
    }

    /** 按下时重新换算到宿主坐标，覆盖布局、滚动及屏幕密度变化。 */
    fun bounds(host: ViewGroup, view: View): Rect {
        val rect = Rect(0, 0, view.width, view.height)
        host.offsetDescendantRectToMyCoords(view, rect)
        val minimum = 48.dp(view.context)
        val dx = ((minimum - rect.width()).coerceAtLeast(0) + 1) / 2
        val dy = ((minimum - rect.height()).coerceAtLeast(0) + 1) / 2
        val left = if (view.isLayoutRtl()) end else start
        val right = if (view.isLayoutRtl()) start else end
        rect.left -= if (left == Int.MAX_VALUE) dx else left
        rect.top -= if (top == Int.MAX_VALUE) dy else top
        rect.right += if (right == Int.MAX_VALUE) dx else right
        rect.bottom += if (bottom == Int.MAX_VALUE) dy else bottom
        return rect
    }
}

/** 按注册顺序命中一个热区，一次手势由同一个系统 TouchDelegate 处理。 */
private class TouchGroup(
    /** 触摸坐标所属的宿主。 */
    private val host: ViewGroup,
    /** 接管前已有的代理，未命中扩展区域时仍由它处理。 */
    private val previous: TouchDelegate?
) : TouchDelegate(Rect(), host) {
    /** 仅包含当前挂载的控件。 */
    val targets = linkedMapOf<View, TouchExpansion>()
    /** 本次手势命中的子控件。 */
    private var target: View? = null
    /** 当前手势的转发对象。 */
    private var active: TouchDelegate? = null

    /** 注销最后一个控件时恢复原代理，不覆盖外部后续设置的代理。 */
    fun remove(view: View) {
        targets.remove(view)
        if (target === view) {
            target = null
            active = null
        }
        if (targets.isEmpty() && host.touchDelegate === this) host.touchDelegate = previous
    }

    /** 只在按下时选择目标，避免手指移动到相邻按钮后触发另一次点击。 */
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            target = null
            active = previous
            for ((view, expansion) in targets) {
                if (!view.isShown || !view.isEnabled || view.width == 0 || view.height == 0) continue
                val bounds = expansion.bounds(host, view)
                if (bounds.contains(event.x.toInt(), event.y.toInt())) {
                    target = view
                    active = TouchDelegate(bounds, view)
                    break
                }
            }
        }
        val current = active ?: return false
        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
            target = null
            active = null
        }
        // 系统代理会改写事件坐标，保留宿主收到的原始事件。
        val copy = MotionEvent.obtain(event)
        return try {
            current.onTouchEvent(copy)
        } finally {
            copy.recycle()
        }
    }
}
