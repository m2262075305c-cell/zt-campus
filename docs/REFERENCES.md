# GitHub 校园项目调研与借鉴点

## 1. 云岭星球（changli-planet-app）

- 仓库：https://github.com/CreaMakers/changli-planet-app
- 许可证：MIT（以原仓库 LICENSE 为准）
- 观察点：将课表、成绩、考试安排作为核心功能；成绩数据仅保存在本地；离线查看课表。
- 昭院通中的落地：五个 Tab 的功能划分、离线优先、数据源与页面解耦。
- 未采用：其源码、名称、品牌、图片和界面资源。

## 2. WakeUp 课程表（WakeupSchedule_Kotlin）

- 仓库：https://github.com/gitleon/WakeupSchedule_Kotlin
- 上游项目：https://github.com/YZune/WakeupSchedule_Kotlin
- 许可证：Apache License 2.0（以原仓库 LICENSE 为准）
- 观察点：周课表、课程导入导出、备份恢复、课程分享。
- 昭院通中的落地：周次切换、课程详情、自定义课程、JSON 分享。
- 未采用：教务网页解析代码、Kotlin 业务代码、第三方 UI 组件和图标。

## 3. 旦挞（DanXi）

- 仓库：https://github.com/DanXi-Dev/DanXi
- 许可证：以原仓库 LICENSE 为准
- 观察点：一站式校园服务、空教室、校历、考试与成绩、通知等高频入口。
- 昭院通中的落地：首页服务网格、空教室/校历/图书馆/校园地图演示入口。
- 未采用：Flutter 工程、复旦大学相关数据、名称、品牌、图片和业务实现。

## 4. AndroidLiquidGlass / Backdrop（Kyant）

- 仓库：https://github.com/Kyant0/AndroidLiquidGlass
- 许可证：Apache License 2.0（以原仓库 LICENSE 为准）
- 观察点：以「背景先画到离屏层、玻璃只读这一层」为核心的液态玻璃实现——背景采样、模糊、圆角附近的折射（SDF）、
  按通道的色散、以及高光与描边。
- 昭院通中的落地：**1.9.0 按这套手法做过一版，1.9.1 已整段撤回**。做过的东西记在这里供以后复查：
  离屏快照（根视图 → ARGB_8888 半尺寸 → 三级降采样当模糊 → `int[]` 采样）、圆角 SDF 折射
  `t = 1 - clamp(d/bandPx)` + 位移 `strength*t²`、按通道的色散（R/G/B ×1.12/×1.00/×0.88）、白色雾层 + 斜向高光 + 1dp 渐变描边。
  参数曾取 `BAND_DP = 26`、`REFRACT_DP = 7`、`TINT = 0.16`。
- 撤回原因：浅灰蓝底上透出的还是浅灰蓝，卡片失去边界；雾层压不住时文字对比度不足，压得重又退回「半透明白块」。
  实机观感偏灰发雾，不如白卡清晰。手法留在本文档，代码不再保留。
- 未采用：`io.github.kyant0:backdrop` 这一个 Compose Multiplatform 构件本身（会拉进 `kotlin-stdlib 2.4.10`、
  `foundation-android 1.12.0`、`ui-android 1.12.0`），与「零依赖、无 AndroidX」的项目规则冲突；
  也未使用其示例界面、图片与命名。

## 5. AndroidX / Jetpack

- 仓库：https://github.com/androidx/androidx
- 许可证：Apache License 2.0
- 观察点：Compose 的界面与动画组织方式、Activity/Lifecycle 的生命周期划分方式、WorkManager 的任务重试语义、
  CameraX 的预览控制方式、AppCompat 的主题兼容策略、Security Crypto 的密钥封装边界。
- 昭院通中的落地：只取**分工方式**，实现全部走平台 API —— 页面用自定义 `Page` 基类 + `View` 组合，
  后台同步用 `Thread` + `Handler`，加密用平台 `Cipher`（AES/ECB），主题用 `android:style/Theme.Material.Light.NoActionBar` 手写。
- 未采用：整条 AndroidX 依赖链（`androidx.*` 一个都没有进 `build.gradle`）。

## 6. Material Components for Android

- 仓库：https://github.com/material-components/material-components-android
- 许可证：Apache License 2.0
- 观察点：Material 的层次与高度表达、状态层（state layer）的透明叠加方式、主题属性的组织方式。
- 昭院通中的落地：卡片层次用「白底 + 1dp 描边 + 2dp 高度」表达（而不是阴影堆叠），
  按钮与开关的按下态用透明度叠加（`Ui.withAlpha`），主题色集中在 `res/values/colors.xml` + `Ui` 常量。
- 未采用：`com.google.android.material` 依赖与其组件（`MaterialButton`、`MaterialCardView` 等）。

## 结论

本项目采用的是「功能模式调研 → 独立数据模型 → 独立 UI 与代码」的路径，不是 Fork 或换皮。后续如果引入上述项目的任何代码、图片、字体或其他素材，必须再次审查对应许可证，并保留版权与许可证文本。
