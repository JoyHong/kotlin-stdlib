package org.justalk.kotlin.stdlib.graphics

import android.content.Context
import android.content.res.Resources
import android.util.TypedValue
import kotlin.math.roundToInt

/**
 * 使用系统默认显示密度将 dp 换算为整数像素，例如 `24.dp`。
 * 外接屏幕或多显示器场景请使用 `24.dp(context)`，传入目标屏幕的 Context。
 */
inline val Int.dp: Int
    get() = (this * Resources.getSystem().displayMetrics.density + 0.5f).toInt()

/**
 * 使用系统默认显示密度将像素换算为整数 dp，例如 `100.pxToDp`。
 * 外接屏幕或多显示器场景请使用 `100.pxToDp(context)`，传入目标屏幕的 Context。
 */
inline val Int.pxToDp: Int
    get() = (this / Resources.getSystem().displayMetrics.density + 0.5f).toInt()

/**
 * 使用系统默认显示密度将 dp 换算为像素，保留小数，适用于 Canvas 绘制或动画，例如 `1.5f.dp`。
 * 外接屏幕或多显示器场景请使用 `1.5f.dp(context)`，传入目标屏幕的 Context。
 */
inline val Float.dp: Float
    get() = this * Resources.getSystem().displayMetrics.density

/**
 * 使用系统默认显示密度将像素换算为 dp，保留小数，例如 `100f.pxToDp`。
 * 外接屏幕或多显示器场景请使用 `100f.pxToDp(context)`，传入目标屏幕的 Context。
 */
inline val Float.pxToDp: Float
    get() = this / Resources.getSystem().displayMetrics.density

/**
 * 使用系统默认显示密度和字体缩放设置将 sp 换算为整数像素，舍去小数部分，例如 `16.sp`。
 * 外接屏幕或多显示器场景请使用 `16.sp(context)`，传入目标屏幕的 Context。
 */
inline val Int.sp: Int
    get() = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, this.toFloat(), Resources.getSystem().displayMetrics).toInt()

/** 根据目标屏幕的 Context 将 dp 换算为整数像素，外屏请传入 Presentation 或 View 的 Context。 */
fun Int.dp(context: Context): Int = toFloat().dp(context).roundToInt()

/** 按目标屏幕密度将 dp 换算为像素，保留小数。 */
fun Float.dp(context: Context): Float = this * context.resources.displayMetrics.density

/** 按目标屏幕密度将像素换算为整数 dp。 */
fun Int.pxToDp(context: Context): Int = toFloat().pxToDp(context).roundToInt()

/** 按目标屏幕密度将像素换算为 dp，保留小数。 */
fun Float.pxToDp(context: Context): Float = this / context.resources.displayMetrics.density

/** 按指定 Context 的显示密度和字体缩放设置将 sp 换算为整数像素，舍去小数部分，例如 `16.sp(context)`。 */
fun Int.sp(context: Context): Int =
    TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, toFloat(), context.resources.displayMetrics).toInt()
