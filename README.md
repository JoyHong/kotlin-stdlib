# kotlin-stdlib

面向 Android 项目的 Kotlin 扩展与工具库，最低支持 API 23。[library](library) 提供 AAR，[app](app) 演示接入方式。下表和示例对应当前源码，使用已发布版本时请对照相应标签。

## 按功能查找

包名前缀为 `org.justalk.kotlin.stdlib`。基础扩展按接收类型归类，图片、音频、视频等操作按功能归类。

| 包 | 主要用途 | 常用入口 |
| --- | --- | --- |
| `app` | Activity、Fragment、画中画 | `setImmersiveMode()`、`viewDataBindingDelegate()` |
| `context` | 上下文和主题属性 | `getActivity()`、`getAttrColor()`、`getAttrDimension()` |
| `graphics` | 尺寸、颜色、位图 | `24.dp`、`24.dp(context)`、`16.sp(context)`、`Bitmap.toTempFile()` |
| `view` | 点击、热区、窗口及布局 | `setOnThrottleClickListener()`、`expand()`、`applyWindowInsets()` |
| `navigation` | 页面导航 | `NavController.safeNavigate()` |
| `concurrent` | 线程判断和协程作用域 | `isMainThread`、`AppCoroutineScope` |
| `io` | 文件、Uri、分享与公共存储 | `copyTo()`、`moveTo()`、`share()`、`saveToPublicStorage()`、[RefFileStore](docs/ref-file-store.md) |
| `media.image` | 图片信息、解码与压缩 | `getImageSize()`、`toBitmap()`、`ImageUtil.compress()` |
| `media.audio` | 音频合并 | `AudioUtil.mergeFiles()` |
| `media.video` | 视频信息与快速起播 | `Uri.getVideoMetadata()`、`QtFastStart` |
| `media.sensitive` | 图片、视频及实时流检测 | `SensitiveDetector` |
| `text` | 展示时隔离双向文本 | `name.isolateBidi()`、`phone.isolateBidi(forceLtr = true)` |
| `time` | 时间单位和时区 | `5.minutes`、`TimeZoneUtils` |
| `bluetooth`、`location`、`maps` | 蓝牙、定位、地图标记 | `BluetoothUtil`、`CurrentLocationUtil`、`MarkerAnimation` |

## 使用示例

外屏或多显示器场景请传入目标 View 的 Context。无参数的尺寸属性使用系统默认显示参数。

```kotlin
import android.view.View
import org.justalk.kotlin.stdlib.graphics.dp
import org.justalk.kotlin.stdlib.view.expand
import org.justalk.kotlin.stdlib.view.setOnThrottleClickListener

fun bindButton(button: View, onClick: () -> Unit) {
    val padding = 8.dp(button.context)
    button.setPadding(padding, padding, padding, padding)
    button.expand()
    button.setOnThrottleClickListener { onClick() }
}
```

在工作线程同步读取视频信息。原始尺寸由 `width`、`height` 提供，显示尺寸已考虑旋转。读取失败时由调用方处理空结果。

```kotlin
import android.content.Context
import android.net.Uri
import android.util.Size
import org.justalk.kotlin.stdlib.media.video.getVideoMetadata

fun videoSize(context: Context, uri: Uri): Size? {
    val video = uri.getVideoMetadata(context) ?: return null
    return Size(video.displayWidth, video.displayHeight)
}
```

## 宿主配置

- 基础扩展无需统一初始化。部分图片、文件和检测接口通过 `ContextUtils.getApplication()` 获取应用实例，应在 Application 可用后调用。该方法依赖系统内部 API，获取失败时可能返回 null。
- `File.share()` 和 `File.open()` 需要宿主配置 FileProvider，授权标识为 `${applicationId}.fileprovider`，路径只覆盖需要共享的文件。保存到公共存储时，Android 9 及以下需要写入外部存储权限。
- 使用定位或地图时，宿主按需提供 Google Play services 的 Location、Maps 及协程适配依赖，并申请相应权限。可选依赖见 [library/build.gradle](library/build.gradle) 中的 `compileOnly` 声明。
- 使用图片和视频审查时，宿主须提供运行库及模型，详见下文。

## 从 2.2.71 迁移

本次包结构调整移除了旧入口。请更新导入和 Java 静态调用，并重新编译所有直接使用这些接口的模块。下表省略包名前缀 `org.justalk.kotlin.stdlib`。

| 原入口 | Kotlin 新入口 | Java 新入口 |
| --- | --- | --- |
| `Utils.isMainThread` | `concurrent.isMainThread` | `concurrent.ThreadKt.isMainThread()` |
| `activity` 下的 Activity 扩展 | `app` 下的同名扩展 | `app.ActivityKt` |
| `net.copyTo` | `io.copyTo` | `io.UriKt.copyTo` |
| `io` 或 `net` 下的 `getImageSize`、`getImageMimeType`、`isGif` | `media.image` 下的同名扩展 | `media.image.ImageMetadataKt` |
| `io.toBitmap`、`net.toBitmap` | `media.image.toBitmap` | `media.image.ImageDecoderKt.toBitmap` |
| `media.ImageUtil`、`media.AudioUtil` | `media.image.ImageUtil`、`media.audio.AudioUtil` | 与 Kotlin 相同 |
| `io.FileKt.share`、`io.FileKt.open` | 仍使用 `io.share`、`io.open` | `io.FileSharingKt.share`、`io.FileSharingKt.open` |
| `io.FileKt.saveToPublicStorage` | 仍使用 `io.saveToPublicStorage` | `io.PublicStorageKt.saveToPublicStorage` |

## 图片与视频审查

宿主提供兼容的 ONNX Runtime 和 XS 模型。库的 AAR 不包含模型。建议将仅权重 INT8 模型放在宿主的 `app/src/main/assets/xs-weight-int8.onnx`，在提交媒体前初始化一次。

```kotlin
if (SensitiveDetector.isSupported()) {
    SensitiveDetector.initialize(modelPath = "file:///android_asset/xs-weight-int8.onnx")
}
```

`isSupported()` 检查 API 26+、ARM64 进程和运行库。首次检测时从宿主 assets 加载模型，无需复制到私有目录。`modelPath` 也支持宿主已校验的本地文件绝对路径。

图片和视频共用 `SensitiveConfig`。NSFW 和 NSFL 默认阈值均为 0.75，任一分数达到对应阈值即判为敏感。视频最多采样 120 帧。

图片、视频文件和实时流统一按短边等比缩放到 224 像素，居中裁剪为 224×224 后送入模型。仅位于裁剪区域外的内容可能漏检。实时流回调仍交付完整画面。0.75 是本库的默认阈值。[XS 官方 ONNX 示例](https://huggingface.co/OwenElliott/image-safety-classifier-xs#usage) 直接缩放至正方形，按三个类别中概率最高的一项分类。

Demo 通过 `runtimeOnly` 引入 `app/libs/onnxruntime-arm64.aar`，Debug 和 Release 共用 `app/src/main/assets/xs-weight-int8.onnx`。运行 `:app`，打开「图片与视频审查」并选择媒体。

### 实时视频流审查

完成上面的初始化后，为本地和每路远端画面分配不同的 `streamId`。推荐在主线程注册和注销，和回调按顺序执行。

```kotlin
SensitiveDetector.registerStream(streamId) { bitmap ->
    handleSensitiveFrame(streamId, bitmap)
}

// 每次收到有效视频帧时调用，返回后宿主可以立即复用 buffer。
SensitiveDetector.analyzeFrame(streamId, buffer, width, height, rotation)

// 关闭摄像头、成员离开或通话结束时注销对应流。
SensitiveDetector.unregisterStream(streamId)
```

- 从 ByteBuffer 当前 position 开始读取紧密排列的 Y、U、V 三个平面，宽高为旋转前的正偶数，无行填充。按 BT.601 有限范围转换。rotation 为顺时针校正角度，支持 0（默认）、90、180、270。停止渲染事件不送帧。
- 每路在第 30、60、90… 帧同步复制样本。所有实时流共用独立于文件检测的 Session，后台轮流处理，每路只保留最新待检样本。空闲 60 秒释放 Session。
- 与文件检测共用阈值。每路连续 3 次有效抽检均有任一分数达到对应阈值才停止检测，未达标时清零该路连续计数。主线程交付第 3 次抽检时校正方向后的原分辨率 Bitmap，由宿主管理。重新注册同一 ID 会替换旧注册并从头计数。注销后尚未交付的结果丢弃。
- 配置 `SensitiveLogSink` 后，确认命中并交付回调前仅记录一次 INFO 日志。最高分和有效抽检数按本次注册累计，`totalMs` 包含等待新帧的时间，`queueMs` 只统计等待模型队列的时间。
- 坏帧、模型加载或推理失败时，通过 `SensitiveLogSink` 记录错误并继续抽检。未配置时写入 Logcat。未收到命中回调不能作为画面安全的证明。
