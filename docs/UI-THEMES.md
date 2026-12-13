# 界面主题与灵动状态条

最近更新：2026-12-13，新增「竹青」主题，并修复深色主题切回浅色主题后页面底色发暗的问题。

整体功能分布、搜索、统一返回、无障碍和滚动位置优化见 `docs/UX-REVIEW.md`。

## 用户入口

「我的 → 偏好设置 → 界面主题」提供带色板预览的即时切换：

| 主题 | 视觉 |
|---|---|
| 液态玻璃 | 蓝紫环境光、半透明卡片、渐变高光描边、浮动玻璃底栏 |
| 清爽浅色 | 浅灰页面、纯白卡片、清晰边界与轻阴影 |
| 静谧深色 | 墨青低亮度背景、深色卡片与导航、提高文字对比度 |
| 折射玻璃 | GitHub 深色配色、近白正文、蓝色主操作、边缘折射带与按压回弹 |
| 尊贵金 | 深棕金渐变背景、暖白正文、香槟金描边、棕金卡片与柔和暖光 |
| 星曜暗金 | 星曜石黑底、低饱和暗金、黑金卡片与固定细碎星光 |
| 樱花粉 | 浅樱粉与奶白渐变、樱花瓣装饰、圆润液态玻璃与按压回弹 |
| 竹青 | 浅竹青渐变底、固定竹叶装饰、深竹青品牌头与半透明白玻璃 |

「首页灵动状态条」可独立关闭。它是应用首页内部的胶囊控件，不申请悬浮窗权限；
点按后展开真实教务连接、教学周和最近同步摘要，再次点按收起，宽高、详情透明度和
箭头有过渡动画。未连接时不伪造在线状态。

主题和状态条开关保存在全局 `zt_campus_ui` 偏好，不按账号分区，冷启动后保留。
旧的 `glass_enabled` 偏好会自动迁移为新主题；新主题同时回写该键以兼容旧版本。

## 实现位置

- `ui/Ui.java`：主题 ID、语义色、课程配色、偏好持久化和公共控件。
- `ui/AmbientBackgroundDrawable.java`：纵向渐变与径向柔光，不做昂贵的实时像素采样。
- `ui/GlassDrawable.java`：半透明面板、五段描边和上下边缘高光，支持明暗与樱花粉材质。
- `ui/RefractionBackgroundDrawable.java`：第四主题的静态多色环境光。
- `ui/RefractionGlassDrawable.java`：参考 liquid-glass-react 的原生边缘折射材质。
- `ui/LiquidGlassPhysics.java`：smoothstep、边缘厚度与按压比例的纯 JVM 逻辑。
- `ui/GoldBackgroundDrawable.java`：尊贵金的深棕金渐变与暖色环境光。
- `ui/GoldGlassDrawable.java`：尊贵金与星曜暗金共用的金属玻璃，分别使用棕金和黑金材质。
- `ui/ObsidianGoldBackgroundDrawable.java`：星曜暗金的黑曜石渐变、暗金光晕与固定星光。
- `ui/SakuraBackgroundDrawable.java`：樱花粉的奶白柔光、固定花瓣和品牌头樱花装饰。
- `ui/BambooBackgroundDrawable.java`：竹青的浅绿渐变、柔光和固定竹叶簇（品牌头为深绿变体）。
- `ui/DynamicIslandView.java`：应用内灵动状态条及展开/收起动画。
- `ui/HomePage.java`：接入真实教务状态与同步摘要。
- `ui/ProfilePage.java`：主题预览选择器和状态条开关。
- `MainActivity.java`：即时重建当前页、底栏与系统栏。

本轮效果由 Android SDK 自绘完成，未新增外部运行时依赖；后续可以在此基础上接入
实时背景模糊或动效库，但要保留 Android 12 与低性能设备的回退路径。

第四主题的参考来源与 MIT 许可证见 `docs/THIRD_PARTY_NOTICES.md` 和
`docs/licenses/liquid-glass-react-LICENSE.txt`。它不是 React/WebView 主题，
不增加运行时依赖，也不执行全屏实时像素采样。

### 2026-12-10 第四主题验证

- 主题选择器完整显示液态玻璃、清爽浅色、静谧深色、折射玻璃四项。
- 按「静谧深色 → 清爽浅色 → 液态玻璃 → 折射玻璃」往返切换，选中摘要均正确。
- 覆盖安装后冷启动仍保持「折射玻璃」，首页、课表、我的和主题选择器无崩溃。
- 最终配色采用参考演示的深色环境、近白正文和 GitHub 蓝主操作，不再使用浅紫青底色。
- JVM 回归：`OK (297 tests)`；debug APK 构建、安装成功；crash 日志为空。

验证截图位于 `artifacts/`：`theme-refraction-home.png`、`theme-refraction-schedule.png`、
`theme-refraction-profile.png`、`theme-refraction-picker.png`。截图使用 MuMu 宿主窗口
`PrintWindow`，未关闭 App 的 `FLAG_SECURE`。

### 2026-12-10 第五主题验证

- 主题选择器提供液态玻璃、清爽浅色、静谧深色、折射玻璃、尊贵金五项，可往返切换。
- 按首轮实拍反馈，将尊贵金从近黑底调整为深棕金渐变，增强暖色光晕、棕金卡片填充和香槟金边缘。
- 覆盖安装后冷启动仍保持「尊贵金 · 点击预览并切换」；首页、课表、我的与主题选择器无崩溃。
- JVM 回归：`OK (297 tests)`；Debug APK 构建、覆盖安装成功；`logcat -b crash` 为空。

验证截图位于 `artifacts/`：`theme-gold-home.png`、`theme-gold-schedule.png`、
`theme-gold-profile.png`、`theme-gold-picker.png`。截图继续使用 MuMu 宿主窗口
`PrintWindow`，未关闭 App 的 `FLAG_SECURE`。

### 2026-12-10 第六主题验证

- 主题选择器提供六项；「尊贵金 → 星曜暗金 → 尊贵金 → 星曜暗金」往返切换摘要正确，材质互不串色。
- 星曜暗金采用黑曜石底、低饱和暗金和黑金卡片；星光由固定种子生成，不闪烁、不持续重绘。
- 首页、课表、我的与主题选择器显示正常；覆盖安装并冷启动后仍保持「星曜暗金 · 点击预览并切换」。
- JVM 回归：`OK (297 tests)`；Debug APK 构建、覆盖安装成功；`logcat -b crash` 为空。
- 真机已有 1.9.33 / 64，本轮仅用本地临时 1.9.34 / 65 测试包避免降级，源码发布版本号未改。

验证截图位于 `artifacts/`：`theme-obsidian-gold-home.png`、`theme-obsidian-gold-schedule.png`、
`theme-obsidian-gold-profile.png`、`theme-obsidian-gold-picker.png`。截图未关闭 App 的
`FLAG_SECURE`。

### 2026-12-10 第七主题验证

- 主题选择器提供七项；按反馈将少女粉直接调整为樱花粉，不增加重复主题。
- 最终采用浅樱粉与奶白背景、豆沙粉品牌头、半透明白玻璃与花瓣色高光，减少紫红感。
- 可爱化调整：品牌头加入低对比樱花，页面加入固定花瓣；卡片、按钮和输入框更圆润，首页状态条改为豆沙粉。
- 内部存储键保持 `pink_glass`，上一版选择自动迁移为「樱花粉」，无需重新设置。
- 首页、课表与我的显示正常；覆盖安装并冷启动后保持「樱花粉 · 点击预览并切换」。
- JVM 回归：`OK (297 tests)`；Debug APK 构建、覆盖安装成功；`logcat -b crash` 为空。
- 真机已有上一轮临时 67 测试包，本轮仅用本地临时 1.9.37 / 68 覆盖，源码发布版本号未改。

验证截图位于 `artifacts/`：`theme-sakura-glass-home.png`、`theme-sakura-glass-schedule.png`、
`theme-sakura-glass-profile.png`。截图未关闭 App 的
`FLAG_SECURE`。

### 2026-12-13 第八主题验证

- 主题选择器提供八项；「竹青」内部存储键为 `bamboo_glass`，选择后摘要显示「竹青 · 点击预览并切换」。
- 竹青采用浅竹青页面渐变、固定种子竹叶、深竹青品牌头与绿调玻璃描边；灵动岛胶囊为深绿。
- 首页、课表、我的与主题选择器显示正常；覆盖安装并冷启动后保持所选主题。
- JVM 回归：`OK (343 tests)`；release APK 构建、覆盖安装成功。

#### 背景透明度残留修复（同轮完成）

- 现象：从深色主题直接切换到樱花粉/竹青后，卡片之间区域透出深色窗口底色
  （实测约为 80% 不透明度的 `#0A141C`），分组标题深字压在暗底上几乎不可读。
- 根因：`SakuraBackgroundDrawable` / `BambooBackgroundDrawable` /
  `ObsidianGoldBackgroundDrawable` 的花瓣/竹叶/星光用 `Paint.setColor` 留下低 alpha，
  而下一帧底色渐变只重设 shader 不重设 alpha，导致第二帧起底色只剩约 15%~22% 不透明度。
  浅色窗口下只是底色偏淡不易察觉；深色主题切回浅色时窗口底色还是深色，问题就显形。
  （液态玻璃/折射/尊贵金底色不走 `setColor`，天然免疫；课表页自建背景只画一帧，也不显。）
- 修复：三个背景 Drawable 在 `draw()` 开头恢复保存的不透明度；`StartupSplashView`
  同样修复（动画中途文字留下的低 alpha 会让启动页底色透出窗口）。
- 验证：修复后冷启动尊贵金（深色窗口）→ 内联切竹青，页面底实测 `#EAF5EF`，
  与竹青冷启动完全一致；樱花粉同样路径复核正常。

验证截图位于 `artifacts/`：`theme-bamboo-glass-home.png`、`theme-bamboo-glass-schedule.png`、
`theme-bamboo-glass-profile.png`。截图未关闭 App 的 `FLAG_SECURE`。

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
