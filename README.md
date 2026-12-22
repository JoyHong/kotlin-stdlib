# kotlin-stdlib
使用 Kotlin 开发 App，提供的快速搭建工具类

- [RefFileStore 接入说明](docs/ref-file-store.md)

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
