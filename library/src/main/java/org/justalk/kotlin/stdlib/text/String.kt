package org.justalk.kotlin.stdlib.text

/** 用于昵称等展示文本，除空白外还识别格式控制符和常见的不可见占位符。 */
fun Char.isVisuallyEmpty(): Boolean =
    isWhitespace() || category == CharCategory.FORMAT || when (this) {
        '\u034F', '\u115F', '\u1160', '\u17B4', '\u17B5', '\u2800', '\u3164', '\uFFA0' -> true
        else -> false
    }

/** null、空串或仅含视觉空白字符时返回 true。 */
fun CharSequence?.isVisuallyEmpty(): Boolean = this == null || all(Char::isVisuallyEmpty)

/** 只清理首尾的视觉空白，保留文本内部的连接符和组合 Emoji。 */
fun String.trimToVisualBounds(): String = trim(Char::isVisuallyEmpty)
