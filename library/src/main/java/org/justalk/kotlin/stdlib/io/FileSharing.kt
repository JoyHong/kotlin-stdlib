package org.justalk.kotlin.stdlib.io

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.FileProvider
import java.io.File

/**
 * 分享文件到第三方应用
 *
 * @param context 上下文
 * @param title 分享弹窗的标题
 *
 * @throws NoSuchFileException 当文件不存在时抛出
 * @throws IllegalArgumentException 当 FileProvider 配置错误（manifest没配或paths没包含该路径）时抛出
 * @throws ActivityNotFoundException 当手机上没有 APP 能处理分享请求时抛出
 *
 * <provider
 *         android:name="androidx.core.content.FileProvider"
 *         android:authorities="${applicationId}.fileprovider"
 *         android:exported="false"
 *         android:grantUriPermissions="true">
 *         <meta-data
 *             android:name="android.support.FILE_PROVIDER_PATHS"
 *             android:resource="@xml/file_paths" />
 *     </provider>
 *
 *     <?xml version="1.0" encoding="utf-8"?>
 * <paths>
 *     <external-cache-path name="my_external_cache" path="." />
 *     <external-files-path name="my_external_files" path="." />
 *     <cache-path name="my_cache" path="." />
 *     <files-path name="my_files" path="." />
 *     <external-path name="external_root" path="." />
 * </paths>
 */
@Throws(
    NoSuchFileException::class,
    IllegalArgumentException::class,
    ActivityNotFoundException::class
)
fun File.share(context: Context, title: CharSequence) {
    if (!exists()) {
        throw NoSuchFileException(file = this, reason = "The source file doesn't exist.")
    }
    val authority = "${context.packageName}.fileprovider"
    val contentUri = FileProvider.getUriForFile(context, authority, this)
    val shareIntent = Intent(Intent.ACTION_SEND).also { intent ->
        intent.type = mimeType()
        intent.putExtra(Intent.EXTRA_STREAM, contentUri)
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val intent = Intent.createChooser(shareIntent, title).also { intent ->
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(intent)
}

/**
 * 使用第三方应用打开此文件(不支持文件夹) apk 安装包需要申明权限 <uses-permission android:name="android.permission.REQUEST_INSTALL_PACKAGES" />
 *
 * @param context 上下文
 *
 * @throws NoSuchFileException 当文件不存在时抛出
 * @throws IllegalArgumentException 当传入的是文件夹，或者 FileProvider 配置错误时抛出
 * @throws ActivityNotFoundException 当系统找不到能打开该文件类型的 App 时抛出
 * @throws SecurityException 当文件是 APK 且 App 没有“安装未知应用”权限时抛出 (Android 8.0+)
 */
@Throws(
    NoSuchFileException::class,
    IllegalArgumentException::class,
    ActivityNotFoundException::class,
    SecurityException::class
)
fun File.open(context: Context) {
    if (!exists()) {
        throw NoSuchFileException(file = this, reason = "The source file doesn't exist.")
    }
    if (isDirectory) {
        throw IllegalArgumentException("Directory file is not supported.")
    }
    val mimeType = mimeType()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        if (mimeType == "application/vnd.android.package-archive") {
            // 检查是否有安装权限
            if (!context.packageManager.canRequestPackageInstalls()) {
                throw SecurityException("Permission REQUEST_INSTALL_PACKAGES not granted.")
            }
        }
    }
    val authority = "${context.packageName}.fileprovider"
    val contentUri = FileProvider.getUriForFile(context, authority, this)
    val intent = Intent(Intent.ACTION_VIEW).also { intent ->
        intent.setDataAndType(contentUri, mimeType)
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(intent)
}
