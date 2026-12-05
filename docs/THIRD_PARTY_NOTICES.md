# 第三方声明

## 当前构建产物

昭院通除 Android SDK 与 Java 标准库外，**仅引入一个第三方库**（1.9.18 起）：

| 组件 | 版本 | 来源 | 许可证 | 用途 |
|---|---|---|---|---|
| ZXing Core | 3.5.3 | `app/libs/zxing-core-3.5.3.jar`（Maven Central 下载后随仓库分发） | **Apache License 2.0** | 二维码解码（扫码绑定热水设备） |

**不引入 AndroidX / Kotlin / Flutter**：相机取帧用系统 `Camera2` + `ImageReader` 自己实现，
不使用 `androidx.camera`。ZXing 只用到 `MultiFormatReader` / `HybridBinarizer` /
`PlanarYUVLuminanceSource`，未使用其生成器与 Android 集成包。

Apache License 2.0 与项目自身的 MIT 许可证兼容（Apache-2.0 → MIT 为宽松方向，允许再分发，
需保留版权与许可证声明；本文件与 jar 内 `META-INF` 即为该保留）。

应用图标与其余界面均由本项目独立实现。

## 功能调研声明

项目开发前参考了以下 GitHub 仓库的 README、公开功能说明与信息架构：

- CreaMakers/changli-planet-app（MIT）
- gitleon/WakeupSchedule_Kotlin（Apache-2.0）
- DanXi-Dev/DanXi（许可证以原仓库为准）

热水协议与订单恢复规则对照了 quzhi-campus（趣智校园第三方客户端，4.0.0）的实现，
用于确认端点、参数与扫码格式；昭院通的实现为纯 Java 重写，未复制其 Kotlin 源码。

这些参考不构成代码复制。当前未将上述项目的代码、图片、图标、字体或品牌资源打包进应用。

## 后续维护要求

如果未来增加 Retrofit、Room、Glide、Material Components、课程解析器等依赖，需要在本文件补充：组件名、版本、来源、许可证与完整许可证文本，并检查各许可证之间的兼容性。
