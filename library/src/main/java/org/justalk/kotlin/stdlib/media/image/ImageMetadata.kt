package org.justalk.kotlin.stdlib.media.image

import android.content.ContentResolver
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Size
import androidx.core.net.toFile
import androidx.documentfile.provider.DocumentFile
import androidx.exifinterface.media.ExifInterface
import org.justalk.kotlin.stdlib.context.ContextUtils
import java.io.File
import java.io.IOException
import java.util.Locale

/**
 * 获取图片文件的尺寸（已根据 EXIF 方向信息修正宽高）。
 *
 * 不会解码完整 Bitmap，仅读取图片头信息和 EXIF，非常轻量。
 *
 * @return 修正方向后的图片尺寸 [Size]（width, height）
 * @throws IOException 无法打开文件对应的 InputStream（文件不存在、已删除、磁盘错误等）
 * @throws SecurityException 无权限读取该文件
 * @throws RuntimeException 图片头信息解析失败，无法获取有效尺寸
 * @see [Uri.getImageSize]
 */
@Throws(IOException::class, SecurityException::class, RuntimeException::class)
fun File.getImageSize(): Size = Uri.fromFile(this).getImageSize()

/**
 * 读取图片头信息获取实际 MIME 类型，不依赖文件后缀，也不解码完整 Bitmap。
 *
 * 本函数同步执行文件读取和图片头解析，不会自动切换线程。
 * 虽然不加载完整像素数据，仍可能阻塞调用线程，建议在 Dispatchers.IO 中调用，避免主线程卡顿。
 *
 * 支持的图片格式取决于当前 Android 系统的 BitmapFactory 解码能力。
 *
 * @return 图片的 MIME 类型（如 image/jpeg、image/png、image/webp）；
 * 文件不存在、无法读取、不是图片或格式无法识别时返回 null
 * @see BitmapFactory.Options.inJustDecodeBounds
 * @see BitmapFactory.Options.outMimeType
 */
fun File.getImageMimeType(): String? {
    val options = BitmapFactory.Options().also { it.inJustDecodeBounds = true }
    BitmapFactory.decodeFile(absolutePath, options)
    return options.outMimeType
}

/**
 * 获取 Uri 对应图片的尺寸（已根据 EXIF 方向信息修正宽高）。
 *
 * 不会解码完整 Bitmap，仅读取图片头信息和 EXIF，非常轻量。
 *
 * @return 修正方向后的图片尺寸 [Size]（width, height）
 * @throws IOException 无法打开 Uri 对应的 InputStream（文件不存在、已删除、磁盘错误等）
 * @throws SecurityException 无权限读取该 Uri （缺少 READ_EXTERNAL_STORAGE 或未授予 URI 权限）
 * @throws RuntimeException 图片头信息解析失败，无法获取有效尺寸
 */
@Throws(IOException::class, SecurityException::class, RuntimeException::class)
fun Uri.getImageSize(): Size {
    val resolver = ContextUtils.getApplication().contentResolver

    // 1. 读取原始宽高（不解码 Bitmap）
    val options = BitmapFactory.Options().also { opts ->
        opts.inJustDecodeBounds = true
        val stream = resolver.openInputStream(this)
            ?: throw IOException("Could not open InputStream: $this")
        stream.use { BitmapFactory.decodeStream(it, null, opts) }
    }
    val rawWidth = options.outWidth
    val rawHeight = options.outHeight
    if (rawWidth <= 0 || rawHeight <= 0) {
        throw RuntimeException("Could not read image dimensions: $this")
    }

    // 2. 读取 EXIF 方向，判断是否需要交换宽高
    //    AndroidX ExifInterface 支持 JPEG / WebP / PNG / HEIF 等格式，
    //    对于不含 EXIF 的格式会返回 ORIENTATION_NORMAL，无需额外判断文件类型。
    val needSwap = try {
        resolver.openInputStream(this)?.use { stream ->
            val orientation = ExifInterface(stream)
                .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            orientation == ExifInterface.ORIENTATION_ROTATE_90
                    || orientation == ExifInterface.ORIENTATION_ROTATE_270
                    || orientation == ExifInterface.ORIENTATION_TRANSPOSE
                    || orientation == ExifInterface.ORIENTATION_TRANSVERSE
        } == true
    } catch (e: IOException) {
        // EXIF 解析失败（文件损坏等），降级为不交换宽高
        false
    }

    return if (needSwap) Size(rawHeight, rawWidth) else Size(rawWidth, rawHeight)
}

/**
 * 判断是否是 Gif 格式
 */
fun Uri.isGif(): Boolean {
    val documentFile = if (scheme == ContentResolver.SCHEME_CONTENT) {
        DocumentFile.fromSingleUri(ContextUtils.getApplication(), this)
    } else if (scheme == ContentResolver.SCHEME_FILE) {
        DocumentFile.fromFile(toFile())
    } else {
        null
    }
    return documentFile?.type?.lowercase(Locale.US)?.let { mimeType ->
        mimeType == "image/gif"
    } ?: toString().endsWith(".gif", ignoreCase = true)
}
