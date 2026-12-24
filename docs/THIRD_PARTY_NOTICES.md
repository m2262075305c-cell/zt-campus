# 第三方声明

## 当前构建产物

昭院通除 Android SDK 与 Java 标准库外，引入以下随仓库分发的二进制依赖：

| 组件 | 版本 | 来源 | 许可证 | 用途 |
|---|---|---|---|---|
| ZXing Core | 3.5.3 | `app/libs/zxing-core-3.5.3.jar`（Maven Central 下载后随仓库分发） | **Apache License 2.0** | 二维码解码（扫码绑定热水设备） |
| 支付宝 Android SDK | 15.8.42 | `app/libs/alipaysdk-android-15.8.42.aar`（Maven Central 官方构件） | 支付宝 SDK 服务条款 | 热水账户 App Pay 充值 |
| Gson | 2.11.0 | `app/libs/gson-2.11.0.jar`（Maven Central 构件随仓库分发） | **Apache License 2.0** | JSON 序列化/流式解析（1.9.64 起可供新代码使用） |
| Java-WebSocket | 1.5.7 | `app/libs/Java-WebSocket-1.5.7.jar`（Maven Central 构件随仓库分发） | **MIT** | RFC6455 WebSocket 客户端（雨课堂课堂长连接，1.9.64 起） |
| slf4j-api | 1.7.36 | `app/libs/slf4j-api-1.7.36.jar`（Maven Central 构件随仓库分发） | **MIT** | Java-WebSocket 的日志门面依赖；无绑定实现时静默（NOP），不引入日志框架 |

**不引入 AndroidX / Kotlin / Flutter**：相机取帧用系统 `Camera2` + `ImageReader` 自己实现，
不使用 `androidx.camera`。ZXing 只用到 `MultiFormatReader` / `HybridBinarizer` /
`PlanarYUVLuminanceSource`，未使用其生成器与 Android 集成包。

Apache License 2.0 与项目自身的 MIT 许可证兼容（Apache-2.0 → MIT 为宽松方向，允许再分发，
需保留版权与许可证声明；本文件与 jar 内 `META-INF` 即为该保留）。

支付宝 SDK 官方文档与条款：<https://opendocs.alipay.com/open/204>。
SDK 的 AAR 自带 Manifest 组件、queries 与 consumer ProGuard 规则；本项目不修改其二进制内容。
SHA-256：`A6C301708B59A3A7CDA843CF02E7B3B0B44AFD96819F0A18890322E9868ABF28`。

应用图标与其余界面均由本项目独立实现。

## 内置语音片段声明（1.9.50 起）

`app/src/main/assets/voice/` 下的 80 个 mp3 片段是考试提醒的兜底语音
（设备无 TTS 引擎时播放）。这些音频在开发机上用微软 Edge 神经语音
`zh-CN-XiaoxiaoNeural`（经 edge-tts 工具）一次性合成，再用 ffmpeg 去首尾静音、
转码为 32kbps 单声道 mp3；生成脚本为 `tools/voicegen.py`（入口 `tools/voicegen.ps1`）。
仅分发合成出的静态音频文件，不包含、也不复制微软的语音引擎或语音数据本身。
edge-tts 与 ffmpeg（gyan.dev builds，GPL/LGPL）都只在开发机上作为生成/转码
工具使用，不随应用打包；应用运行时完全不联网合成语音。

## 折射玻璃视觉参考（liquid-glass-react）

第四主题「折射玻璃」参考 `rdev/liquid-glass-react` 1.1.1 的清晰中心、边缘位移、
色散、双层高光和按压弹性规则。原项目使用 React + SVG filter；昭院通使用 Android
Canvas 独立实现几何边缘带与渐变高光，未引入 React、WebView 或原项目二进制资源。

- 来源：<https://github.com/rdev/liquid-glass-react>
- 许可证：MIT，Copyright 2025 MAX ROVENSKY
- 完整许可证：`docs/licenses/liquid-glass-react-LICENSE.txt`

原生端不声称支持 SVG `feDisplacementMap` 的逐像素等价效果；保留其视觉分层原则，
同时避免实时背景截图与全屏像素处理造成的性能和发雾问题。

## 功能调研声明

项目开发前参考了以下 GitHub 仓库的 README、公开功能说明与信息架构：

- CreaMakers/changli-planet-app（MIT）
- gitleon/WakeupSchedule_Kotlin（Apache-2.0）
- DanXi-Dev/DanXi（许可证以原仓库为准）

热水协议与订单恢复规则对照了 quzhi-campus（趣智校园第三方客户端，4.0.0）的实现，
用于确认端点、参数与扫码格式；昭院通的实现为纯 Java 重写，未复制其 Kotlin 源码。

这些参考不构成代码复制。当前未将上述项目的代码、图片、图标、字体或品牌资源打包进应用。

## 雨课堂协议参考声明（1.9.28 起）

雨课堂相关功能参考了以下开源项目的**协议实现**，用于确认端点、请求头、载荷字段与错误码：

- `AneryCoft/course_helper` 1.2.8（GPL v3）—— 参考其雨课堂签到类型、题目模型与课堂活动交互，
  均为独立 Java 重写，未复制其 Flutter 源码：
  `lib/api/course.dart`、`lib/pages/presentation/`、`lib/models/presentation.dart`。
  2026-12-11 另核对了 `lib/api/login.dart`、`lib/api/api_service.dart` 与
  `lib/pages/login.dart`，用于确认扫码长轮询、验证码/密码 App 登录端点、请求头及
  腾讯安全验证参数。
  该项目的学习通（超星）部分 `lib/api/sign_in.dart` 与 `lib/pages/actives/sign_in/`
  与本项目无关，未参考。
- `dvdsanyi/Yuketang-Helper-Web`（上游声明 MIT）—— 用于确认签到载荷结构。
- `thuhollow2/yuketang`（MIT）—— 用于确认课堂 WebSocket 事件与题干 shapes 兜底规则。

**实现方式为读懂协议后用 Java 独立重写，未复制上述项目的源码。**

独立性核查（2026-12-09）：类名无对应（本项目 `YuketangSession` / `YuketangProtocol` /
`YuketangQrRoute` / `YuketangCheckinPolicy`，对方 `RCCourseApi` / `Api` / `PlatformManager`）；
对方特征标识符 `RCCourseApi`、`_tokens`、`bearerToken` 在本项目中零命中；唯一相同的
`lessonToken` 是服务端 JSON 字段名，属协议事实。

因此本项目代码为独立实现，不构成 GPL v3 意义上的衍生作品，本项目自身许可证不变。

当前未将上述项目的代码、图片、图标、字体或品牌资源打包进应用。

腾讯安全验证页面按其 Web 接入协议加载 `https://turing.captcha.qcloud.com/TCaptcha.js`，
仅在用户主动使用雨课堂验证码或密码登录时访问，不随应用打包腾讯 SDK。
## 移动平台短信登录说明（1.9.51 起）

短信登录协议依据学校 i昭院客户端的协议分析与既有本地样本交叉核对：
`/open/auth/sendSmsCode` 请求仅含 `{phone}`，`/open/auth/loginBySms` 请求仅含
`{userId, code}`；实现为独立 Java 代码，没有复制或打包学校客户端代码、加固库、
图片或品牌资源。

## 后续维护要求

如果未来增加 Retrofit、Room、Glide、Material Components、课程解析器等依赖，需要在本文件补充：组件名、版本、来源、许可证与完整许可证文本，并检查各许可证之间的兼容性。
