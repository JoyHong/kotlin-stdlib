package org.justalk.kotlin.stdlib.app

import androidx.databinding.ViewDataBinding
import androidx.fragment.app.Fragment
import kotlin.properties.ReadOnlyProperty

/**
 * ViewDataBinding 代理
 */
@Suppress("unused")
inline fun <reified T : ViewDataBinding> Fragment.viewDataBindingDelegate(): ReadOnlyProperty<Fragment, T> {
    return FragmentViewDataBindingProperty()
}

/** 从最近的父 Fragment 逐级向上查找 [T]，最后检查 Activity，未找到时返回 null。 */
inline fun <reified T : Any> Fragment.findHost(): T? {
    var parent = parentFragment
    while (parent != null) {
        if (parent is T) return parent
        parent = parent.parentFragment
    }
    return activity as? T
}
