# 昭院通 ZTCampus

<p align="center">
  <b>面向昭通学院学习场景的独立 Android 校园助手</b><br>
  课表 · 考试 · 成绩 · 通讯录 · 热水，一套账号全打通
</p>

> **本项目非昭通学院官方应用**，与学校无隶属或授权关系。所有数据均来自登录后的学校接口。

---

## 项目简介

这是一个用**纯 Java + 原生 Android SDK** 写的校园助手，不引入 AndroidX 或 Kotlin。

写它的原因很简单：学校的教务系统在手机上体验很差，而市面上的课程表 App 大多要手动录入课表。
这个 App 直接用学校账号登录，自动同步真实课表、成绩、考试安排和班级通讯录。

**核心取舍：宁可显示空状态，也绝不填充任何示例数据。**
所有内容都来自真实接口，未登录时明确显示「未登录」，不会让你误以为看到了自己的课表。

---

## 功能

| 模块 | 说明 |
|---|---|
| **课表** | 按周次网格展示，跨节课自动合并；支持自定义课程（按真实周次判冲突）、.ics 导出、长图分享；液态玻璃今日课表可固定到手机桌面 |
| **考试** | 从教务拉取考试安排，支持提前 1/2/6/12/24/48 小时本地提醒 |
| **成绩** | 按学分加权的 GPA 与加权平均分，等级制成绩不折算（规则写在界面上） |
| **通讯录** | 同步本班同学名单与联系方式 |
| **热水** | 源码风格「用水 / 账单 / 设置」三页，大按钮开关、余额与设备卡、逐笔账单、支付宝充值 |
| **快讯** | 学校发布的公告资讯 |
| **门户与登录** | 今日课程起止时间、高频服务与真实同步；学号密码与短信验证码登录；教务认证后在后台提取数据，可继续浏览其他页面 |
| **应用内更新** | 检查新版本 → App 内下载 → 直接调起安装，不跳浏览器 |
| **启动体验** | 约 2 秒品牌开屏，柔光、图标渐入与标题上浮；安全校验在同一窗口内完成 |

### 登录方式

分两套账号，**互不混用**：

- **移动平台账号**（学号 + 密码）：用于课表、通讯录、快讯
- **手机验证码**：使用学校绑定的手机号，走 i昭院同款 `SendSms` / `loginBySms`；短信码不保存，也不用于自动续期
- **统一身份认证**（教务）：在学校的认证页面里输入，App 不读取、不保存教务密码；课表、成绩与考试改由应用级后台任务提取，不需要停在页面等待

---

## 技术栈

```text
语言          Java 17（无 Kotlin、无 AndroidX；本地 ZXing / 支付宝 SDK）
minSdk        26（Android 8.0）
targetSdk     35（Android 15）
构建          Gradle 8.14.5 + AGP 8.11.1
包体积        约 1.67 MB（release，含混淆与离线语音片段）
持久化        原生 SharedPreferences + JSON
网络           HttpURLConnection + 自建协议加解密
```

### 为什么不用 AndroidX

纯粹是想验证一件事：**不引入任何依赖也能写出完整的现代 Android 应用**。
结果是包体积 851 KB，冷启动没有 dex 加载开销，也没有依赖冲突和供应链风险。
代价是所有 UI 组件都得自己写（包括下拉刷新、玻璃质感卡片等）。

---

## 安全设计

| 措施 | 实现 |
|---|---|
| 凭据加密存储 | Android Keystore 不可导出 AES-256/GCM 密钥，sessionKey/aesKey/Token 均密文落盘 |
| 日志脱敏 | Cookie、密钥、学号全部打码；关键日志在 release 被 R8 剥离 |
| 防截屏 | 登录页与认证页启用 FLAG_SECURE |
| WebView 加固 | 禁用 file/content 访问，使用兼容模式混合内容策略，跳转限制在学校域名内 |
| 防重打包 | APK 签名校验 + **独立密钥签名的发布清单**（能挡住「用官方私钥改 dex 再签」） |
| 运行时保护 | 正式版校验发布清单与 dex 摘要；登录、热水和支付等敏感入口检查签名、调试状态与清单完整性 |
| 协议常量隐藏 | 47 条接口路径与主机名运行时解密，dex 中无明文 |
| 权限最小化 | 仅 5 项：网络、通知、开机自启、精确闹钟 |

### 关于传输安全（重要）

学校移动平台 `mobile.ztu.edu.cn` **只提供 HTTP**，这是服务端限制，客户端无法消除。
App 的处理是：先取学校 RSA 公钥，协商出 16 字节会话密钥，之后报文体与 Token 全部 AES 加密。

但这把 RSA 公钥是明文 HTTP 传下来的，中间人理论上可以替换。
**建议不要在不信任的公共 WiFi 下登录。**

教务系统（jwxt / cas）使用正常 HTTPS，这部分是安全的。

---

## 自行构建

### 环境要求

```text
JDK 17
Android SDK（compileSdk 35 + build-tools 36.0.0）
Gradle 8.14.5（用仓库自带的 gradlew 即可）
```

### 构建命令

```bash
# 设置 SDK 路径（或写进 local.properties）
export ANDROID_HOME=/path/to/android-sdk   # Windows: set ANDROID_HOME=...

# Debug 包（不混淆，带调试触发器）
./gradlew :app:assembleDebug

# Release 包（R8 混淆 + 需配置签名）
./gradlew :app:assembleRelease
```

### 关于应用内更新

本项目已在 `app/build.gradle` 默认配置公开仓库，正常构建即可使用版本检查。
fork 后需要改查自己的仓库时，在项目根目录的 `local.properties` 中覆盖：

```properties
updateOwner=你的GitHub用户名
updateRepo=zt-campus
```

只有显式把 `updateOwner` 设为占位符 `YOUR_GITHUB_NAME` 才会禁用网络请求。
详见 [应用内更新配置](docs/IN-APP-UPDATE.md)。

### 关于签名

release 构建需要你自己的签名密钥。在 `app/build.gradle` 里配置，或命令行传入：

```bash
./gradlew :app:assembleRelease \
  -Pandroid.injected.signing.store.file=/path/to/your.jks \
  -Pandroid.injected.signing.store.password=*** \
  -Pandroid.injected.signing.key.alias=*** \
  -Pandroid.injected.signing.key.password=***
```

> 仓库里**不包含任何签名密钥**。想自己用的话，请生成一把自己的。

### 单元测试

```bash
./gradlew :app:testDebugUnitTest
```

363 项测试，覆盖时间解析、学号脱敏、跳转策略、版本比较、下载镜像与摘要、热水订单状态恢复、充值签名与支付结果、协议字符串、会话续期策略、发布清单与运行时保护逻辑等纯函数。

---

## 项目结构

```text
app/src/main/java/cn/ztu/campus/
├── data/          数据层：Repository、Identity、SecurePrefs、模型与持久化
├── net/           网络层：ApiClient、Handshake、SchoolApi、JwxtClient
├── security/      安全：SecureStrings、IntegrityGuard、ReleaseManifest
├── reminder/      考试提醒：AlarmManager 调度
├── ui/            界面：5 个主页 + 各类自定义组件
└── MainActivity.java

docs/              协议分析、验收记录、设计说明
tools/selftest/    自建单测运行器（不依赖 Gradle test 任务）
```

---

## 文档

- [接口协议分析](docs/API.md) — 握手流程、加解密、字段语义
- [接口清单](docs/API-CENSUS.md) — 所有端点与实测状态
- [验收记录](docs/VALIDATION.md) — 每个版本改了什么、为什么、怎么验的
- [设计说明](docs/DESIGN.md) — 视觉与交互决策
- [应用内更新配置](docs/IN-APP-UPDATE.md) — 发版后如何让老用户收到更新提示
- [安全加固说明](docs/SECURITY-HARDENING.md) — 发布校验、运行时门禁、验证方法与边界

---

## 已知限制

| 限制 | 原因 |
|---|---|
| 移动平台仅 HTTP | 学校服务端限制，客户端无法消除 |
| 平台成绩接口未开放 | 学校侧未开通，成绩只能从教务取 |
| 考试模块常为空 | 学校未录入时确实为空，不是抓取失败 |
| 教务会话会过期 | 需重新登录，界面有明确提示 |
| 部分接口 404 | 空教室、一卡通等接口不存在 |

---

## 免责声明

1. 本项目为个人学习作品，**与昭通学院无任何隶属关系**
2. 所有数据来自学校公开接口，本项目不生成、不修改、不伪造任何学业数据
3. 请使用**本人账号**登录，不要用于批量抓取或影响学校系统正常运行
4. 因使用本软件产生的任何后果由使用者自行承担

### 关于通讯录（请特别阅读）

通讯录接口只按 `bjid`（班级 ID）取数。把参数换成别的班级就能拿到整班的
**姓名 / 学号 / 手机号** —— 这是学校服务端的授权缺陷，**不是本项目授予的能力**。

本项目客户端已做限制：只允许同步登录账号自己所属的班级，其它 `bjid` 一律本地拒绝
（`Repository.syncContacts`）。**请不要用修改版、脚本或任何方式绕过它**。

拿走同学手机号这件事，在法律上属于处理他人个人信息（《个人信息保护法》），
需要合法性基础；在道义上，这不叫技术能力。发现这类缺陷的正当做法是**反馈给学校**。

如果你 fork 本项目：请保留这道限制与这段说明。

---

## License

[MIT](LICENSE)

---

## 致谢

功能设计参考了若干开源校园项目（云岭星球、WakeUp课程表、旦挞等），
但**未复制其源码、名称或图标**，全部为独立实现。

## 合规与声明

本项目是**非官方个人工具**，与昭通学院、长江雨课堂、超星学习通无隶属或授权关系；
仅限本人账号、本人设备、本人学习场景使用，不提供代他人签到、伪造定位、绕过授权等能力。
使用前请确认符合学校规章制度与平台用户协议。

- [免责声明 DISCLAIMER.md](DISCLAIMER.md)
- [隐私说明 PRIVACY.md](PRIVACY.md)
- [安全策略 SECURITY.md](SECURITY.md)
- [许可证 LICENSE](LICENSE)（MIT）
- [第三方参考与许可 docs/THIRD_PARTY_NOTICES.md](docs/THIRD_PARTY_NOTICES.md)
- [GitHub 红线清单 docs/GITHUB-REDLINES.md](docs/GITHUB-REDLINES.md)
