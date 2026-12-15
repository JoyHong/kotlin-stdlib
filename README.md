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

图片和视频共用 `SensitiveConfig`。NSFW 和 NSFL 默认阈值均为 0.60，任一分数达到对应阈值即判为敏感。视频最多采样 120 帧。

Demo 通过 `runtimeOnly` 引入 `app/libs/onnxruntime-arm64.aar`，Debug 和 Release 共用 `app/src/main/assets/xs-weight-int8.onnx`。运行 `:app`，打开「图片与视频审查」并选择媒体。
