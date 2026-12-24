package org.justalk.kotlin.stdlib.io

import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.core.net.toUri
import org.justalk.kotlin.stdlib.context.ContextUtils
import java.io.File
import java.io.IOException

/**
 * 根据文件名后缀推断 MIME 类型，不区分后缀大小写。
 *
 * 不读取文件头或文件内容，也不检查文件是否存在，结果可能与文件的实际类型不一致。
 * 如需通过图片头识别实际 MIME 类型，请使用 [org.justalk.kotlin.stdlib.media.image.getImageMimeType]。
 *
 * @return 后缀对应的 MIME 类型；后缀为空或无法识别时返回 <code>&#42;/&#42;</code>
 */
fun File.mimeType(): String {
    val extension = extension
    return MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension.lowercase()) ?: "*/*"
}

/**
 * 确保当前目录下存在 .nomedia 文件。
 *
 * Android 的 MediaScanner 只扫描外部存储（如 getExternalFilesDir()、/sdcard/ 等路径）。
 *
 * @return true 表示操作成功（文件已存在或创建成功）；
 * false 表示操作失败（例如当前对象是文件而非目录、创建目录失败、或无写入权限）。
 */
fun File.ensureNomedia(): Boolean {
    if (!exists() && !mkdirs()) {
        return false
    }
    if (!isDirectory) {
        return false
    }
    val nomediaFile = File(this, ".nomedia")
    if (nomediaFile.exists()) {
        return true
    }
    return try {
        nomediaFile.createNewFile()
    } catch (e: IOException) {
        e.printStackTrace()
        false
    }
}

/**
 * 获取不冲突的文件对象
 * 如果当前文件已存在, 会自动在文件名后追加序号（如 "name_1.jpg", "name_2.jpg"）, 直到找到一个尚不存在的文件路径。
 *
 * @return 一个不存在于文件系统的 File 对象
 */
fun File.getUniqueFile(): File {
    // 如果当前文件本来就不存在, 则直接返回自己
    if (!exists()) return this
    val parent = parentFile
    val originalName = nameWithoutExtension
    val ext = extension // 自动去掉开头的点, 例如 "jpg"
    var file = this
    var counter = 1
    // 循环检查, 直到找到一个不存在的文件名
    while (file.exists()) {
        val newName = if (ext.isNotEmpty()) {
            "${originalName}_${counter}.$ext"
        } else {
            "${originalName}_${counter}"
        }
        file = File(parent, newName)
        counter++
    }
    return file
}

/**
 * 将当前文件的内容拷贝到目标 Uri (通常是 MediaStore Uri)
 *
 * @param target 目标文件的 Uri
 * @return 返回目标 Uri (方便链式调用)
 *
 * @throws NoSuchFileException 当源文件不存在时抛出
 * @throws IOException 当读写过程中发生错误（如：目标 Uri 无法打开、磁盘空间不足、IO中断）时抛出
 */
@Throws(NoSuchFileException::class, IOException::class)
fun File.copyTo(target: Uri): Uri {
    if (!this.exists()) {
        throw NoSuchFileException(file = this, reason = "The source file doesn't exist.")
    }
    this.inputStream().use { input ->
        val output = ContextUtils.getApplication().contentResolver.openOutputStream(target)
            ?: throw IOException("Failed to open output stream for target Uri: $target")
        output.use { output ->
            input.copyTo(output)
        }
    }
    return target
}

/**
 * 将当前文件的内容拷贝到目标 File
 *
 * 内部通过 [Uri.copyTo] 实现, 会先创建临时文件再重命名, 保证写入的原子性。
 *
 * @param target 目标文件
 * @return 返回目标 File (方便链式调用)
 *
 * @throws NoSuchFileException 当源文件不存在时抛出
 * @throws Exception 当读写过程中发生错误时抛出
 */
@Throws(NoSuchFileException::class, Exception::class)
fun File.copyTo(target: File): File {
    if (!this.exists()) {
        throw NoSuchFileException(file = this, reason = "The source file doesn't exist.")
    }
    return toUri().copyTo(target)
}

/**
 * 将当前文件移动到目标路径
 *
 * 内部使用 [File.renameTo] 实现, 如果目标目录不存在会自动创建。
 * 注意: renameTo 在跨文件系统/跨挂载点时可能失败, 此时返回 null。
 *
 * @param target 目标文件
 * @return 移动成功返回目标 File, 失败返回 null
 */
fun File.moveTo(target: File): File? {
    target.parentFile?.takeIf { !it.exists() }?.mkdirs()
    return if (renameTo(target)) {
        target
    } else {
        null
    }
}

/**
 * 根据路径返回有效的后缀
 */
fun String.extension(): String {
    // 1. 去掉查询参数（如 ..mp4?token=123）
    val path = this.substringBefore('?')
    // 2. 获取最后一个点之后的内容
    val ext = path.substringAfterLast('.', "")
    // 3. 规避路径中有点但文件名没点的情况（如 /folder.name/file）
    return if (ext.contains('/')) "" else ext
}
