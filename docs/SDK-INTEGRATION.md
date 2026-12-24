# SDK 接入说明（1.9.64）

> 背景：项目原则是**无 AndroidX / 无 Kotlin / 仓库自带依赖离线可构建**。
> 本文件记录「可能用到的 SDK」的接入现状与分层决策。
> 新增二进制依赖必须同时登记 `docs/THIRD_PARTY_NOTICES.md`。

---

## 一、已接入（第一梯队：纯 Java，不破坏原则）

| SDK | 版本 | 位置 | 许可证 | 用途 |
|---|---|---|---|---|
| Gson | 2.11.0 | `app/libs/gson-2.11.0.jar` | Apache-2.0 | JSON 序列化/流式解析；新代码可用，现有 org.json 手写解析不强制迁移 |
| Java-WebSocket | 1.5.7 | `app/libs/Java-WebSocket-1.5.7.jar` | MIT | RFC6455 WebSocket 客户端；1.9.64 起承载雨课堂课堂长连接，`LessonSocket` 保留原有消息解析与事件语义 |
| slf4j-api | 1.7.36 | `app/libs/slf4j-api-1.7.36.jar` | MIT | Java-WebSocket 的日志门面依赖；无绑定实现时静默 NOP，不引入真实日志框架 |

三个 jar 复用自 `D:\学习项目\yuketang-java\lib\`（此前雨课堂协议实验已验证过这三个构件），
均为 Maven Central 官方构件，SHA-256：

- gson-2.11.0.jar：`57928D6E5A6EDEB2ABD3770A8F95BA44DCE45F3B23B7A9DC2B309C581552A78B`
- Java-WebSocket-1.5.7.jar：`28D8392A882660E636603C0A72D3E1ED5DA1993210214645754E93655C0D806A`
- slf4j-api-1.7.36.jar：`D3EF575E3E4979678DC01BF1DCCE51021493B4D11FB7F1BE8AD982877C16A1C0`

### 接线验证

- `app/src/test/java/cn/ztu/campus/data/SdkIntegrationTest.java`：6 项用例覆盖
  Gson 解析雨课堂登录回包样例、模型序列化往返、流式读取深字段、
  Java-WebSocket Draft_6455 可实例化、WebSocketClient 类可加载、slf4j 无绑定时静默。
- 已登记进 `tools/selftest/run.ps1`（$sources 与 JUnitCore 两处），1.9.64 全量回归共 **424 项通过**。
- R8 规则见 `app/proguard-rules.pro` 末尾（整包保留 + dontwarn，与 zxing 同款写法）。

### 体积纪律

没有被代码引用的类在 release 构建时会被 R8 裁掉：SDK「接入了」不等于「包变大」，
只有真正开始用的那部分才进 dex。debug 包会全量带上三个 jar。

## 二、第二梯队（可选：引入 kotlin-stdlib，但不引 AndroidX）

| SDK | 取舍 |
|---|---|
| OkHttp 4.12 + okio 3.6 | 自动连接池/HTTP2/拦截器，但要带 kotlin-stdlib（约 1.7MB）。与「无 Kotlin」原则冲突，且现有 HttpURLConnection + 自建加密协议已稳定；**暂不接**，若未来接口量继续膨胀再评估 |

## 三、第三梯队（需要打破原则或引入隐私面，暂不接，留档）

| SDK | 想要的价值 | 为什么暂不接 |
|---|---|---|
| Glide / Coil | 快讯图片、头像加载 | 传递依赖 AndroidX（annotation/exifinterface），与项目硬约束冲突；可先用系统 BitmapFactory 按需解码 |
| MPAndroidChart / 图表库 | GPA 趋势图 | 依赖 AndroidX；且 DESIGN.md 规划的趋势图可纯 Canvas 自绘，数据量小（学期数 ≤ 8） |
| Lottie | 启动/空态动效 | 依赖 AndroidX + 素材链路；现有 StartupSplashView 自绘已达标 |
| Bugly / Sentry / ACRA | 崩溃收集 | 需要隐私合规评估与第三方数据出境；与「不收集、无中心服务器」定位冲突。坚持 logcat + 用户反馈路线 |
| 推送 SDK（个推/JPush/厂商通道） | 离线消息推送 | 需接入厂商 SDK + 隐私清单；课前提醒用本地闹钟已够，不需要常驻推送 |
| MMKV | 高性能 KV 存储 | native .so + 体积；SecurePrefs（Keystore AES-GCM）已覆盖安全需求 |

## 四、未来要接新 SDK 时的检查清单

1. 是否纯 Java / 不传递 AndroidX、Kotlin？（是 → 第一梯队流程）
2. 官方构件来源与 SHA-256 记录进本文件与 THIRD_PARTY_NOTICES.md。
3. `app/build.gradle` 用 `implementation files(...)` 引入 `app/libs`，保持离线可构建。
4. `app/proguard-rules.pro` 补 keep/dontwarn；用反射的库（如 Gson 映射模型）
   要给业务模型加 `-keepclassmembers <fields>`。
5. 写接线测试并登记 `tools/selftest/run.ps1` 两处。
6. 许可证兼容性核对（Apache-2.0/MIT 与本项目 MIT 兼容；GPL 系谨慎）。
