package org.justalk.kotlin.stdlib.graphics

import android.annotation.SuppressLint
import android.graphics.Bitmap
import org.justalk.kotlin.stdlib.context.ContextUtils
import java.io.File
import java.io.IOException

/**
 * 将 Bitmap 保存为临时文件，不回收原图。写入失败时尝试删除未完成的文件。
 *
 * 特性：
 * 1. 保存位置：context.cacheDir (内部缓存目录)。
 * 2. 清理机制：
 * - 调用了 deleteOnExit()，JVM 正常退出时会尝试删除。
 * - 即使 deleteOnExit 失效（如进程被杀），系统也会在存储空间不足时优先清理 cacheDir。
 * - 也可以在 App 下次启动时手动清理缓存目录。
 *
 * @param format 图片格式，默认 JPEG
 * @param quality 压缩质量 (0-100)，默认 100
 * @return 生成的临时文件 File 对象，如果失败返回 null
 */
@SuppressLint("NewApi")
@JvmOverloads
fun Bitmap.toTempFile(
    folderName: String? = null,
    format: Bitmap.CompressFormat = Bitmap.CompressFormat.JPEG,
    quality: Int = 100
): File? {
    var tempFile: File? = null
    var completed = false
    return try {
        // 1. 确定文件后缀
        val extension = when (format) {
            Bitmap.CompressFormat.PNG -> ".png"
            Bitmap.CompressFormat.WEBP,
            Bitmap.CompressFormat.WEBP_LOSSY,
            Bitmap.CompressFormat.WEBP_LOSSLESS -> ".webp"
            else -> ".jpg"
        }
        // 2. 创建临时文件
        // createTempFile 会自动在文件名后生成随机数，保证唯一性
        // 存放目录：context.cacheDir
        val cacheDir = ContextUtils.getApplication().cacheDir
        val targetDir = folderName?.takeIf { it.isNotEmpty() }?.let { File(cacheDir, it) } ?: cacheDir
        if (!targetDir.exists()) targetDir.mkdirs()
        tempFile = File.createTempFile("temp_img_", extension, targetDir)
        // 3. 注册 JVM 退出时的删除钩子 (满足你的“退出后清理”需求)
        // 注意：如果是 Force Stop 或 Crash，这个可能不会触发，但放在 cacheDir 里是安全的
        tempFile.deleteOnExit()
        // 关闭输出流成功后才标记完成，避免把部分写入的文件交给调用方。
        completed = tempFile.outputStream().use { compress(format, quality, it) }
        if (completed) tempFile else null
    } catch (e: IOException) {
        e.printStackTrace()
        null
    } finally {
        if (!completed) tempFile?.delete()
    }
}
