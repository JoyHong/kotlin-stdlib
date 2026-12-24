package org.justalk.kotlin.stdlib.io

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import org.justalk.kotlin.stdlib.context.ContextUtils
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * 将当前 File 保存到系统公共存储区。
 *
 * 功能点：
 * 1. Android 10+ (API 29+) 使用 MediaStore，无需存储权限。
 * 2. Android 9- (API < 29) 使用 File 操作 + MediaScanner，需要 WRITE_EXTERNAL_STORAGE 权限。
 * 3. 自动处理文件名冲突（API 29+ 系统处理，API < 29 代码处理）。
 * 4. 支持 WebP 转 JPG。
 *
 * @param folderName 自定义子文件夹名称 (例如 "MyAppImages")
 * @param forceDownloadFolder 是否强制保存到系统的 Download 目录。
 *                            默认为 false (自动归类到 Pictures/Movies 等)。
 *                            设为 true 时忽略 folderName，统一保存到下载目录。
 * @param defaultMimeType 当无法从文件后缀识别 MimeType 时的默认值 (例如 "image/jpeg")。
 * @param supportWebp 是否支持保存为 WebP 格式。默认为 false，源文件为 WebP 时尝试转码为 JPG。
 * @return 保存成功后的 Uri
 *
 * @throws NoSuchFileException 当源文件不存在时抛出
 * @throws IOException 当文件读写失败（如磁盘已满、无权限、MediaStore插入失败）时抛出
 */
@JvmOverloads
@Throws(NoSuchFileException::class, IOException::class)
fun File.saveToPublicStorage(
    folderName: String? = null,
    forceDownloadFolder: Boolean = false,
    defaultMimeType: String? = null,
    supportWebp: Boolean = false
): Uri {
    if (!exists()) {
        throw NoSuchFileException(file = this, reason = "The source file doesn't exist.")
    }

    // --- 1. 预处理：WebP 转码检查 ---
    // 定义最终要保存的“源文件”和“文件名/MimeType”
    // 如果发生了转码，sourceFileToSave 会指向一个临时的 JPG 文件
    var sourceFileToSave = this
    var finalFileName = name
    var finalMimeType = mimeType()
    if (finalMimeType == "*/*" && defaultMimeType.isNullOrEmpty().not()) {
        finalMimeType = defaultMimeType
        MimeTypeMap.getSingleton().getExtensionFromMimeType(defaultMimeType)?.takeIf { it.isNotEmpty() }?.let { extension ->
            finalFileName = "${nameWithoutExtension}.$extension"
        }
    }

    val isOriginalWebp = extension.equals("webp", ignoreCase = true) || finalMimeType.contains("webp")
    val needConversion = isOriginalWebp && !supportWebp

    // 用于记录临时文件，以便最后删除
    var tempConvertedFile: File? = null

    if (needConversion) {
        try {
            // 在缓存目录创建一个临时的 .jpg 文件
            val newName = "${nameWithoutExtension}.jpg"
            val tempFile = File(ContextUtils.getApplication().cacheDir, newName)
            // 执行转码：WebP File -> Bitmap -> JPG File
            val bitmap = BitmapFactory.decodeFile(absolutePath)
            if (bitmap != null) {
                FileOutputStream(tempFile).use { output ->
                    // 质量设为 100，或者是你想要的压缩率
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 100, output)
                }
                bitmap.recycle() // 释放内存
                // 更新后续逻辑使用的变量
                sourceFileToSave = tempFile
                finalFileName = newName
                finalMimeType = "image/jpeg" // 强制修正 MimeType
                tempConvertedFile = tempFile
            } else {
                // 如果解码失败（比如坏文件），依然尝试按原样保存，或者直接 return null
                // 这里选择按原样保存作为兜底
            }
        } catch (e: Exception) {
            e.printStackTrace()
            // 转码失败，降级为保存原文件
        }
    }

    // --- 2. 准备路径参数 ---
    val isImage = !forceDownloadFolder && finalMimeType.startsWith("image") == true
    val isVideo = !forceDownloadFolder && !isImage && finalMimeType.startsWith("video") == true
    val isAudio = !forceDownloadFolder && !isImage && !isVideo && finalMimeType.startsWith("audio") == true

    try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // ================== Android 10+ (API 29+) ==================
            val contentValues = ContentValues().also { values ->
                values.put(MediaStore.MediaColumns.DISPLAY_NAME, finalFileName)
                values.put(MediaStore.MediaColumns.MIME_TYPE, finalMimeType)
                val relativePath = when {
                    isImage -> Environment.DIRECTORY_PICTURES
                    isVideo -> Environment.DIRECTORY_MOVIES
                    isAudio -> Environment.DIRECTORY_MUSIC
                    else -> Environment.DIRECTORY_DOWNLOADS
                } + (folderName?.takeIf { !forceDownloadFolder && it.isNotEmpty() }?.let { "/$it" } ?: "")
                values.put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                values.put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val collection = when {
                isImage -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                isVideo -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                isAudio -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                else -> MediaStore.Downloads.EXTERNAL_CONTENT_URI
            }
            val resolver = ContextUtils.getApplication().contentResolver
            val uri = resolver.insert(collection, contentValues)
                ?: throw IOException("Failed to create MediaStore record. Uri is null.")
            return try {
                sourceFileToSave.copyTo(uri)
                contentValues.clear()
                contentValues.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, contentValues, null, null)
                uri
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw IOException("Failed to write data to MediaStore uri.", e)
            }
        }
        // ================== Android 9- (API < 29) ==================
        val targetRoot = when {
            isImage -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
            isVideo -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
            isAudio -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
            else -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        }
        val targetDir = if (!forceDownloadFolder && folderName != null) File(targetRoot, folderName) else targetRoot
        if (!targetDir.exists() && !targetDir.mkdirs()) {
            throw IOException("Failed to create directory: ${targetDir.absolutePath}")
        }
        // 使用 finalFileName (如果是转码过的，这里已经是 .jpg 结尾了)
        val initialTargetFile = File(targetDir, finalFileName)
        // 处理冲突：如果有同名文件，获取 _1, _2 新路径
        val finalTargetFile = initialTargetFile.getUniqueFile()
        return try {
            sourceFileToSave.copyTo(finalTargetFile, overwrite = true)
            MediaScannerConnection.scanFile(
                ContextUtils.getApplication(),
                arrayOf(finalTargetFile.absolutePath),
                arrayOf(finalMimeType)
            ) { _, uri -> }
            Uri.fromFile(finalTargetFile)
        } catch (e: IOException) {
            e.printStackTrace()
            throw e
        }
    } finally {
        // --- 3. 清理 ---
        // 如果生成了临时 JPG 文件，使用完后删除它，避免占用缓存空间
        try {
            tempConvertedFile?.delete()
        } catch (_: Exception) {
            // ignore
        }
    }
}
