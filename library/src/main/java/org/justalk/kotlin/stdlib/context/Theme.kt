package org.justalk.kotlin.stdlib.context

import android.content.Context
import android.util.TypedValue
import androidx.annotation.AnyRes
import androidx.annotation.AttrRes
import androidx.annotation.ColorInt
import androidx.annotation.Px

/** 按当前主题解析引用，调用方应传入已定义且类型匹配的属性。 */
private fun Context.resolveAttr(@AttrRes attr: Int) = TypedValue().also {
    theme.resolveAttribute(attr, it, true)
}

/** 读取主题的单色值。 */
@ColorInt
fun Context.getAttrColor(@AttrRes attr: Int): Int = resolveAttr(attr).data

/** 读取主题的整数值。 */
fun Context.getAttrInt(@AttrRes attr: Int): Int = resolveAttr(attr).data

/** 读取主题的浮点值。 */
fun Context.getAttrFloat(@AttrRes attr: Int): Float = resolveAttr(attr).float

/** 读取主题的字符串值，沿用原接口未命中时返回字符串 "null" 的约定。 */
fun Context.getAttrString(@AttrRes attr: Int): String = resolveAttr(attr).string.toString()

/** 读取主题的布尔值。 */
fun Context.getAttrBool(@AttrRes attr: Int): Boolean = resolveAttr(attr).data != 0

/** 按当前屏幕的显示参数读取主题尺寸，返回像素。 */
@Px
fun Context.getAttrDimension(@AttrRes attr: Int): Float =
    resolveAttr(attr).getDimension(resources.displayMetrics)

/** 读取主题属性引用的资源 ID，无引用时返回 0。 */
@AnyRes
fun Context.getAttrResId(@AttrRes attr: Int): Int = resolveAttr(attr).resourceId
