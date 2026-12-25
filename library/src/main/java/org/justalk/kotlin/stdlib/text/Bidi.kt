package org.justalk.kotlin.stdlib.text

/**
 * 将动态文本按段落隔离，避免插入句子时与周围的数字、标点相互影响。输入为 `null` 或空串时返回空串。
 *
 * 昵称、消息和商店价格默认按首个强方向字符判向。手机号和固定 LTR 的 ID 使用 [forceLtr]。
 * 仅在展示时对参数调用一次。存储、复制、请求和支付仍使用原值。
 */
@JvmOverloads
fun String?.isolateBidi(forceLtr: Boolean = false): String {
    if (isNullOrEmpty()) return ""

    val start = if (forceLtr) '\u2066' else '\u2068' // LRI 或 FSI
    val end = '\u2069' // PDI
    return buildString(length + 2) {
        var depth = 0
        for (char in this@isolateBidi) {
            // Unicode 双向算法在段落边界重置，分隔符保留在隔离范围外。
            if (Character.getDirectionality(char) == Character.DIRECTIONALITY_PARAGRAPH_SEPARATOR) {
                repeat(depth) { append(end) }
                depth = 0
                append(char)
                continue
            }
            if (depth == 0) {
                append(start)
                depth = 1
            }
            // 保留内部嵌套，忽略会提前结束外层隔离的 PDI。
            when (char) {
                '\u2066', '\u2067', '\u2068' -> depth++
                end -> if (depth == 1) continue else depth--
            }
            append(char)
        }
        repeat(depth) { append(end) }
    }
}
