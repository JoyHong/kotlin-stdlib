# kotlin-stdlib
使用 Kotlin 开发 App，提供的快速搭建工具类

- [RefFileStore 接入说明](docs/ref-file-store.md)

## 图片与视频审查

审查 API 随 `library` 的 AAR 交付。宿主提供兼容的 ONNX Runtime 和已校验的本地 XS 模型。调用 `SensitiveDetector.isSupported()` 检查 API 26+、ARM64 进程和运行库，再初始化审查。

Demo 的 Debug 包内置 `app/libs/onnxruntime-arm64.aar` 和 `app/src/debug/assets/xs.onnx`。运行 `:app`，打开「图片与视频审查」并选择媒体。首次检测时，若私有目录中缺少 `files/xs.onnx`，Demo 会自动复制并校验模型。已有模型只校验，不覆盖。
