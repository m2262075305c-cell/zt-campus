# 界面主题与灵动状态条

更新日期：2026-12-05。版本保持 1.9.20 / versionCode 51。

整体功能分布、搜索、统一返回、无障碍和滚动位置优化见 `docs/UX-REVIEW.md`。

## 用户入口

「我的 → 偏好设置 → 界面主题」提供带色板预览的即时切换：

| 主题 | 视觉 |
|---|---|
| 液态玻璃 | 蓝紫环境光、半透明卡片、渐变高光描边、浮动玻璃底栏 |
| 清爽浅色 | 浅灰页面、纯白卡片、清晰边界与轻阴影 |
| 静谧深色 | 墨青低亮度背景、深色卡片与导航、提高文字对比度 |

「首页灵动状态条」可独立关闭。它是应用首页内部的胶囊控件，不申请悬浮窗权限；
点按后展开真实教务连接、教学周和最近同步摘要，再次点按收起，宽高、详情透明度和
箭头有过渡动画。未连接时不伪造在线状态。

主题和状态条开关保存在全局 `zt_campus_ui` 偏好，不按账号分区，冷启动后保留。
旧的 `glass_enabled` 偏好会自动迁移为新主题；新主题同时回写该键以兼容旧版本。

## 实现位置

- `ui/Ui.java`：主题 ID、语义色、课程配色、偏好持久化和公共控件。
- `ui/AmbientBackgroundDrawable.java`：纵向渐变与径向柔光，不做昂贵的实时像素采样。
- `ui/GlassDrawable.java`：半透明面板、五段描边和上下边缘高光，支持明暗材质。
- `ui/DynamicIslandView.java`：应用内灵动状态条及展开/收起动画。
- `ui/HomePage.java`：接入真实教务状态与同步摘要。
- `ui/ProfilePage.java`：主题预览选择器和状态条开关。
- `MainActivity.java`：即时重建当前页、底栏与系统栏。

本轮效果由 Android SDK 自绘完成，未新增外部运行时依赖；后续可以在此基础上接入
实时背景模糊或动效库，但要保留 Android 12 与低性能设备的回退路径。

## 真机验收

Android 12 模拟器，debug 与 release 均已安装验证：

- 三套主题逐一点击切换，冷启动后仍保持所选主题。
- 灵动状态条展开/收起正常，展示真实教务同步摘要。
- 深色首页、课表、成绩、主题弹窗、我的和空教室原生页文字/卡片对比正常。
- release/R8 下玻璃首页、主题选择器和空教室原生页正常，logcat 无关键异常。
- JVM 回归：`OK (169 tests)`；`git diff --check` 通过。

截图位于 `artifacts/`：`theme-glass-home.png`、`theme-island-expanded.png`、
`theme-light-home.png`、`theme-dark-home.png`、`theme-dark-schedule.png`、
`theme-dark-grades.png`、`theme-dark-picker.png`、`theme-dark-native.png`、
`theme-release-glass-home.png`、`theme-release-picker.png`、`theme-release-native.png`。

release APK：`artifacts/ZTCampus-1.9.20.apk`（1,090,366 字节），
dex/清单 SHA-256：`b41e96ccbc7c4c43325b712580bb6bd2eff35797f01b0c6278a82c7b5717f7db`。
