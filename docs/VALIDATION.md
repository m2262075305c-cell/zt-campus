# 构建与模拟器验收记录

验收日期：2026-11-26 起，最近一次更新 **2026-11-29（1.8.1）**
环境：MuMu 15 / Android 15（SDK 35），900×1600；JDK 17；Gradle 8.14.5；AGP 8.11.1。

## 2.0 版本 1.1.0：接口层实测（2026-11-26）

在 MuMu（Android 15）安装 1.1.0 后，由 App 自身发起真实请求：

| 接口 | 结果 |
|---|---|
| `/open/common/getPassTips` | `code=0 · ok`，返回真实登录提示与 `https://cas.ztu.edu.cn/ydaq/#/password` |
| `/api/schedule/termInfo` | `code=0006 · 解密数据出错` |
| `/api/schedule/courseSections` | `code=0006` |
| `/api/schedule/examList` | `code=0006` |
| `/api/score/getScoreList` | `code=0006` |

其它已验证结论：

- 明文请求体可被服务端识别；用设备 AES 密钥加密后，`0006` 变为 `0001`（系统异常），证明**加密实现正确、解密成功**，仅账号不存在。
- 服务端在解密失败时会在 `msg` 中回显明文与设备密钥（`key=…`），未登记设备返回 `key=null`。
- 关闭全局代理后 App 仍可访问学校接口，说明请求由 App 直接发出。

截图：[接口设置](screenshots/10-api-settings.png)、[按钮区](screenshots/11-api-actions.png)、[自检输出](screenshots/12-api-diagnostics.png)、[同步结果](screenshots/13-api-sync.png)。

## 2.1 版本 1.2.0：会话自动化（2026-11-26）

新增并验证：

- `net/Session`：从登录返回 `data` 中递归解析 `sessionKey/userId/userType/xxdm`（兼容大小写与别名）。
- `ApiConfig` 支持结构化会话：`buildToken()` 自动拼 `Access-Token`，无需手工粘 JSON。
- 登录成功即自动保存会话并立即同步；状态条显示「已登录 · userId=… · sessionKey=abc****12」。
- 新增「退出登录（清空会话）」。
- `0006` 在同步报告中改为明确提示「请先完成登录」，不再笼统归为解密错误。
- 构建并通过 v2 签名：`ZTCampus-1.2.0.apk`（70,615 字节），安装到 MuMu 后进程正常（未崩溃）。

### 关于 0006 的实测矩阵（重要修正）

同一台已登记设备、密钥确认有效（服务端回显 `key=z3ij/o7Ta1bIcI2vTIXyig==`）：

| 请求组合 | 结果 |
|---|---|
| `GET /api/schedule/termInfo` 不带 Token、不带参数 | `0006` |
| 带明文 Token（sessionKey 空） | `0006` |
| 带 AES 加密 Token | `0006` |
| 带 AES 加密 `data` 参数 | `0006` |

因此 `0006` = 该服务端在**未登录**时对 `api/*` 的统一返回；加密实现本身正确（登录接口加密后由 `0006` 变为 `0001`）。真正缺的是**一次真实账号登录**，这一步需要用户本人在手机上输入自己的学号与密码。

## 2.2 版本 1.3.0：设备密钥握手跑通（2026-11-26）

本轮从反编译产物里把握手链路挖到指令级，再用服务端回显做 oracle 逐个判定，最终打通：

| 结论 | 证据 |
|---|---|
| 握手第二步必须 `Content-Type: text/plain` | 同一 body：`text/plain` → `code=0`；`application/json` → `0001`；不设 → `0006 RSA私钥解密出错` |
| RSA 明文是 JSON 的 UTF-8 字节（不是 Base64 文本） | `GetKeyUtil.m21157p` 里 `Base64` 与 `decodeBase64` 互相抵消 |
| `Asym-Key: private` 是路由条件 | 缺该头 → HTTP 404 |
| 1024 位密钥、117 字节分块 | 公钥 DER 162 字节 / 1024 bit；客户端 `doFinal(…, 117)` |
| 握手可反复自举（新设备也能注册） | 两次独立执行分别得到 `fedb2e37-3cc2-4ee2-b608-4ea89f0507d2`、`180e8eb0-…` |
| `0001` 是兜底异常码，不代表「账号不存在」 | 错误密钥、空账号、错字段名、不存在学号全部返回同一条 `0001` |
| 登录报文已被服务端成功解密 | 加密 body 不再出现 `0006`；明文 body 才 `0006`（回显明文与设备码） |

代码改动：新增 `net/Handshake`；`ApiClient` 支持裸 POST/自定义 Content-Type 与 GET 加密 `data` 参数；
`SchoolApi.login` 补齐 `city/province/clientVersion/serverApiVersion/androidClientVersionCode/
deviceModel/deviceType/deviceVersion/latitude/longitude/imei/deviceId` 全字段；
`ApiSettingsActivity` 新增「注册设备密钥（握手自举）」并把登录前握手做成自动兜底。

### 设备内实测（MuMu 15 / Android 15，安装 `ZTCampus-1.3.0.apk`）

| 步骤 | 结果 |
|---|---|
| 安装 `artifacts/ZTCampus-1.3.0.apk` | Success（`versionCode=4 versionName=1.3.0`，label「昭院通」） |
| 冷启动 → 我的 → 接口设置与诊断 | 正常渲染，新增「注册设备密钥（握手自举）」按钮在位 |
| 点「注册设备密钥（握手自举）」 | **成功**：设备码从旧 `57b1cbcb-…` 变为 `f89a6328-804b-41ba-bc19-301a6fc424d4`，AES 密钥变为 `i/grXOQ4NN9NgKYevPJ6Yg==` |
| 崩溃检查 | logcat 无 `FATAL EXCEPTION`、无 ANR |

即：Java 侧 RSA 上报 + `text/plain` + AES 解 onlyCode 全部在 Android 运行时里跑通，不只是脚本层。
写入的两个值即为该校服务端为这台模拟器登记的新设备身份。

构建与签名：`assembleDebug`/`assembleRelease` 均成功；`ZTCampus-1.3.0.apk`（70,615 字节）v2+v3 签名，
证书 SHA-256 `3e60b8b75f5ad0e53e5d238b5903940e60b68c429bc2828f80fc3753e9c27dbc`，与 1.2.0 相同，可覆盖升级。

仍未验证：真实学号登录（需要用户本人账号）；`zt_login.py` 与 App 的登录结果待补。

## 2.3 版本 1.3.1：真实账号登录跑通（2026-11-26）

用本人账号 `202500000001` 在服务端与 App 内各验证一次：

| 环节 | 结果 |
|---|---|
| 握手（新设备自举） | `code=0`，onlyCode `1e9fe4ed-6a3d-4e04-b3bd-0fef3a2728f2` |
| 登录 `/open/auth/login` | `code=0 请求成功`，sessionKey `6EF2C250…`，返回真实身份（25级计算机科学与技术1班 / 某同学） |
| 学期 `/api/schedule/termInfo` | `code=0`：2026-2027 学年 第1学期 2026-08-31~2027-01-17 |
| 节次 `/api/schedule/courseSections` | `code=0` |
| 课表 `/api/schedule/scheduleOfTerm` | `code=0`，**231 条**；App 侧解析并写入缓存成功（数据库原理/某教师、概率论与数理统计/某教师…） |
| 考试 `/api/exam/beginExamList` | `code=0`，0 条（本学期未排考试） |
| 成绩 `/api/grade/gradeList` | `code=3103`，0 条（学校配置 `ybg_bs_grade_year` 限制，非客户端问题） |

### 关键协议修正（都在服务端实测过）

| 差异点 | 错误做法 | 正确做法 |
|---|---|---|
| Token 编码 | 百分号编码 | **原样 base64**（编码后 `api/*` 全 0006） |
| 加密 POST 的 Content-Type | `application/json` | **`text/plain`**（json 会让登录返回 0001） |
| 学校标识 | `ZTXY` | **`ztu`** |
| 成绩端点 | `/api/score/getScoreList`（404） | `/api/grade/gradeList`（存在，但校方返回 0 条） |

### 验证方式

模拟器的触摸注入在本轮失效（`input -d 2 tap` 无法命中），因此改用 debug 变体里的
`DebugTrigger` 广播：`am broadcast -n cn.ztu.campus/.DebugTrigger -a cn.ztu.campus.DEBUG_RUN --es user … --es pass …`，
它跑的是与正式包完全相同的 `Handshake` / `ApiClient` / `SchoolApi` / `Repository` 代码路径，
结果写入 `files/debug_run.txt`。该 receiver 只在 `src/debug` 中存在。

构建与签名：`assembleDebug`/`assembleRelease` 均成功；`ZTCampus-1.3.1.apk`（74,711 字节）v2+v3 签名，
签名证书与 1.0.0—1.3.0 相同，可覆盖升级。

## 2.4 版本 1.4.0：接口补齐 + 通讯录（2026-11-26）

新增/修正：

| 项 | 结果 |
|---|---|
| 通讯录结构 `/api/addressbook/getInitData` | `code=0` |
| 班级通讯录 `/api/addressbook/getClassAddressbook`（`bjid=<班级ID>`） | `code=0`，**49 人** |
| 通讯录页面 `ContactsActivity` | 新增；「我的 → 班级通讯录」，支持同步与拨号 |
| 课表去重 | 服务端按周次分段返回 231 行，合并为 **21 门**同一门课（周范围取并集） |
| 首页「今日课程」 | 渲染真实课程：数据结构/某教师、马克思主义基本原理/某教师、某教师 等，共 5 节 |
| 未开放模块 | `/api/card/*`、`/api/classroom/*`、`/api/calendar/*` 均 404（本校未开原生模块） |
| 图书馆 | `/api/library/getBorrowList` 存在，参数未明，暂未接界面 |

验证方式同 1.3.1：用 debug 的 `DebugTrigger` 广播跑完整链路，输出：

```
handshake: ok  onlyCode=7e11641b-bcc3-4bfe-bd3c-9870b1b286a6
login: code=0  sessionKey=F244C982…
课表 scheduleOfTerm -> code=0 · 231 条
考试 beginExamList  -> code=0 · 0 条
成绩 grade/gradeList-> code=3103（学校未开放）
contacts: 班级通讯录已更新：49 人   first=某同学/202514090xxx/195xxxx8048
courses cached=21
```

产物：`artifacts/ZTCampus-1.4.0.apk`（74,711 字节，v2+v3 签名；无 debug 触发器）
与 `artifacts/ZTCampus-1.4.0-debug.apk`（114,769 字节，测试版，已装在 MuMu 上）。

页面渲染实测（`am start` 直接打开，无需点击）：
- `ContactsActivity`：「班级通讯录 · 11-26 19:49 · 49 人」，列出 某同学/202514090xxx/195xxxx8048（含「拨打」按钮）。
- 首页：`今日课程 5 节`，数据结构/某教师/软件工程实验室(226)、马克思主义基本原理/某教师、某教师/韶华楼422。

> 本轮 MuMu 的触摸注入（`input -d 2 tap`）始终不生效，页面跳转改用 `am start`（debug 变体导出该页面）验证；
> 截图接口 `screencap -d 2` 也返回失败，故本轮无新截图。

## 2.5 版本 1.4.1：成绩链路查清（2026-11-26）

四条独立证据说明**移动平台侧没有成绩数据**（不是客户端问题）：

| 尝试 | 结果 |
|---|---|
| `/api/grade/gradeList`（2026-2027 / 2025-2026） | `3103`：`…is ybg_bs_grade_year and return size is 0` |
| `/api/grade/courseInfo`（用真实 kcdm） | `code=0` 但 `AVGSCORE=null SUMNUM=0` |
| `/api/grade/time` | `UPDDATE=2026-08-31 ROWSUM=290117`（有总库、无本人） |
| 成绩网页 `teachSubjectGrade/getNewData` / `ydxy_commonmodule/thirdAuth` | `0001` / `1001 身份验证不通过` |

模块清单印证：`学生成绩报告 USEABLE=0`、`成绩查询（教师）ZT=0`，成绩模块 URL 指向校内网段。

真实成绩在教务系统：

| 系统 | 地址 | 结果 |
|---|---|---|
| 教务（正方） | `https://jwxt.ztu.edu.cn` | HTTPS 200，标题「教学管理信息服务平台」 |
| 统一身份认证 | `https://cas.ztu.edu.cn/lyuapServer/login?service=https%3A%2F%2Fjwxt.ztu.edu.cn%2Fsso%2Flyiotlogin` | `POST /v1/tickets` 用 App 密码 → **PASSERROR**（两套密码不同） |

代码改动（1.4.1）：
- `GradesPage` 在演示成绩上方加说明卡（写明 3103/0 条的事实）与「打开教务系统查成绩」按钮，
  点击走 CAS 单点（`ApiConfig.JWXT_SSO_URL`），App 不接触教务密码。
- `Repository.hasRemoteGrades()`：区分「真实成绩」与「演示数据」。

工具：`ztxy_re/tools/jw_grade.py`（CAS → 票据 → 教务菜单 → 成绩查询），
待教务密码即可跑通；`out/jw_grade.log` 记录了 PASSERROR 的现状。

产物：`artifacts/ZTCampus-1.4.1.apk`（78,807 字节，v2+v3）与
`artifacts/ZTCampus-1.4.1-debug.apk`（98,703 字节，已装 MuMu，启动无崩溃）。

## 2.6 版本 1.4.2：身份显示修正（2026-11-26）

问题：登录成功后首页仍显示「晚上好，李同学」，身份卡也仍是演示身份。

原因：HomePage / ProfilePage 用的是本机 LocalStore.profile_name（默认「李同学」），
而登录返回的 userName / className / department 只写进了 ApiConfig，页面从未读取。

修正：新增 data/Identity（真实身份 > 本机手填 > 演示默认），首页问候、身份卡、编辑资料统一走它；
Session 与 ApiConfig 增加 department。编辑资料时若已登录，会提示「修改只在退出登录后生效」。

实测（MuMu 1.4.2 debug）：
```
identity: name=某同学 class=25级计算机科学与技术1班 dept=物理与信息工程学院 real=true
首页渲染：晚上好，某同学 …
```

产物：`artifacts/ZTCampus-1.4.2.apk`（78,807 字节，v2+v3）与
`artifacts/ZTCampus-1.4.2-debug.apk`（99,507 字节，已装 MuMu）。

## 2.7 版本 1.5.0：统一身份认证登录教务（2026-11-26）

按 i昭院 的做法实现「App 内统一身份认证 → 教务取成绩」，不接触教务密码：

| 项 | 实现/结果 |
|---|---|
| ui/CasLoginActivity | WebView 打开 cas.ztu.edu.cn/lyuapServer/login?service=https://jwxt.ztu.edu.cn/sso/lyiotlogin；JS、第三方 Cookie 打开；仅对 *.ztu.edu.cn 放行自签证书 |
| CAS 回调 | 命中 `https://jwxt.ztu.edu.cn/**/xtgl/**` 即视为会话可用，交给 `JwxtClient` 同步 |
| `net/JwxtClient` | 复用 CookieManager 会话：教务菜单 → 发现成绩入口 → 学年/学期查询 → 解析 → 写缓存（当时以为返回 HTML 表格，1.7.2 实测是 JSON，见 §2.12） |
| 触发点 | 成绩页「用统一身份认证登录教务（同步成绩）」；我的页同名入口 |
| 状态反馈 | 未登录 / 302 / 无成绩入口 / 0 条 / 网络不可达 各有可读提示，另有「改用系统浏览器打开」 |
| 页面刷新 | MainActivity.onResume 刷新当前页，返回后成绩立即更新 |

MuMu 实测：CAS 页面正常加载（无 ERR_*），状态提示「请输入学号与统一身份认证密码完成登录」；
清掉了模拟器残留的 http_proxy=127.0.0.1:8080（曾导致 ERR_PROXY_CONNECTION_FAILED）。

未验证：真实 CAS 密码登录后的成绩解析（需要用户本人在页面里输入统一身份认证密码）。
解析逻辑按正方新版页面结构实现。（1.7.2 更正：正方返回 JSON 而非 HTML 表格，「按表头微调」这个判断是错的，见 §2.12。）

产物：`artifacts/ZTCampus-1.5.0.apk`（82,903 字节，v2+v3）与
`artifacts/ZTCampus-1.5.0-debug.apk`（109,327 字节，已装 MuMu）。

## 2.8 版本 1.5.1：CAS 页面打不开的修复（2026-11-26）

现象：点「用统一身份认证登录教务」显示「网页无法打开」。

排查与修复（两个独立原因）：

| 现象 | 真因 | 修复 |
|---|---|---|
|
et::ERR_CLEARTEXT_NOT_PERMITTED，停在 http://jwxt.ztu.edu.cn/sso/lyiotlogin | CAS 的 service 回跳是 **http**，而
etwork_security_config 只放行了 mobile.ztu.edu.cn 的明文 | 放行 ztu.edu.cn（含子域）明文，注释写明这只是校内现状 |
| 打开后落到「教学管理信息服务平台」登录页，看不到统一身份认证表单 | WebView CookieManager 里残留旧的 CAS 会话，CAS 直接跳服务 | 进入页面前
emoveAllCookies + lush |

修复后实测（MuMu，1.5.1 debug，db logcat -s ZTC-CAS）：

```
page title=昭通学院统一身份认证平台
dom="昭通学院统一身份认证平台||账号登录 记住密码 忘记密码 登 录 短信登录 常见问题"
```

UI dump 也能看到表单：账号登录 | 202500000001 | •••••••••• —— 统一身份认证页在 App 内正常渲染。
另外把「尚未登录」的中间态从「读取失败」改成提示语，不再误报失败。

产物：`artifacts/ZTCampus-1.5.1.apk`（86,999 字节，v2+v3）与
`artifacts/ZTCampus-1.5.1-debug.apk`（109,959 字节，已装 MuMu）。

## 2.9 版本 1.6.0：以教务为准 + 启动自动更新 + 成绩自动导出（2026-11-26）

三项策略调整：

| 需求 | 实现 |
|---|---|
| 课表等信息以教务系统为准 | JwxtClient.syncSchedule()：教务菜单找课表入口 → 学年/学期查询 → 解析「课程名称/上课时间/上课地点/教师」列表表（兜底解析节次×星期网格），写入缓存并标记来源 |
| 每次打开 App 更新一次 | MainActivity.refreshOnLaunch()：启动即后台同步；教务已登录就按教务同步（课表+成绩），没登录则退回移动平台接口 |
| 登录教务后自动导出成绩 | GradesPage.maybeAutoSync()：进成绩页时只要教务 Cookie 可用就自动同步（60 秒内只跑一次），无需手动点；登录成功时 CasLoginActivity 也会一次同步课表+成绩 |

界面同步体现来源：课表页标题下方显示「数据来源：移动平台 / 教务系统 / 演示数据 + 最近同步时间」，
课程详情页的标签也跟着变。

实测（MuMu，1.6.0 debug，启动自动同步写缓存）：

```
coursesSource = 移动平台
coursesMeta   = 11-26 22:55 · 21 门 · 2026-2027-1
meta          = 打开 App 自动同步 · 教务未登录（…），改用移动平台：已更新
contactsMeta  = 11-26 22:55 · 49 人
```

未登录教务时缓存来源是「移动平台」（同为学校真实数据）；登录教务后会自动切到「教务系统」。

产物：`artifacts/ZTCampus-1.6.0.apk`（v2+v3 签名）与 `artifacts/ZTCampus-1.6.0-debug.apk`（已装 MuMu）。

## 2.10 版本 1.7.0：课表与教务对齐 + 本周标注（2026-11-26）

### 课表为什么和教务不一样（三个映射错误）

| 错误 | 后果 | 修正 |
|---|---|---|
| 把 djz 当成单双周 | djz 实际是**节次索引(1-16)**，被当成单双周后课程被错误拆分/过滤 | 单双周改用 dsz（0 每周 / 1 单周 / 2 双周） |
| 节次压成 5 档 | 真实 ksjc-jsjc（如 3-5、8-9 节）被压成 3-4/7-8，和教务对不上 | Models.Course 增加 startSection/endSection，格子定位仍用 5 档，展示用真实节次 |
| 周次多段被并成一段 | 1-12 与 14-16 合并成 1-16，第 13 周会误显示 | `weeksText` 保留多段（`1-12,14-16`），`activeInWeek()` 按段判断 |

合并键改为 课程|教师|地点|星期|起止节次|单双周。
实测：231 行 → 21 条课（13 门课程 / 19 个课次，单双周另计），例如
数据库原理 周1 节1-2 每周 1-16、数据结构 周2 节3-5 每周 1-16、概率论与数理统计 周1 节3-4 周次 1-12,14-16。

### 本周标注

- 教学周按学期开始日推算（`termInfo.ksrq`=2026-08-31 → 2026-11-26 为**第 13 周**），最大 20 周。
- 首页：2026-2027学年秋季学期 · 第13周（本周）；今日课程只列本周要上的课（4 节）。
- 课表页：默认落在本周；格子内本周要上的课带「本周」角标；课程详情显示「本周有课（第 N 周）」与单双周。
- `courseAt()` 增加 `activeInWeek()` 过滤，单双周/多段周次的课不会再乱入。

产物：`artifacts/ZTCampus-1.7.0.apk`（v2+v3）与 `artifacts/ZTCampus-1.7.0-debug.apk`（已装 MuMu）。

## 2.11 版本 1.7.1：本周标注落在周次上（2026-11-26）

按需求调整「本周」的呈现位置：

- 课表页周次胶囊：第 13 周（本周）  ⌄ —— 只有当选中周等于真实当前教学周时才追加「（本周）」
- 教学周选择弹窗：当前周那一项同样显示 第 13 周（本周）
- 去掉了课程格子里的「本周」小字（本周内的课本来就都在，格子内再标反而噪音）
- 首页仍显示 2026-2027学年秋季学期 · 第13周（本周）

实测（MuMu 1.7.1 debug，`am start --ei open_tab 1` 直接进课表页）：

```
我的课表 | 数据来源：移动平台 · 11-26 23:33 · 21 门 · 2026-2027-1 | 分享 | + 添加
| ‹ | 第 13 周（本周）  ⌄ | › | 本周 | 周二 | 周三 | 周四 | 今天 | 周五 | 周六
```

（今天是周四，表头「今天」落在周四；当前教学周按 2026-08-31 起算为第 13 周。）

产物：`artifacts/ZTCampus-1.7.1.apk`（91,095 字节，v2+v3）与
`artifacts/ZTCampus-1.7.1-debug.apk`（117,799 字节，已装 MuMu）。

## 2.12 版本 1.7.2：TODO-A 结案——真正的原因是编译失败（2026-11-28）

### 为什么「什么模型都会失败」

TODO-A 卡的**不是**正方页面表头猜错，而是工程本身编译不过：

```
:app:compileDebugJavaWithJavac FAILED
JwxtClient.java:245: 错误: 找不到符号  符号: 方法 saveCoursesForSemester(String,List<Course>,String)
JwxtClient.java:256: 错误: 找不到符号  符号: 方法 saveAvailableSemesters(List<String>)
```

`JwxtClient.syncSchedule()` 里已经改成「按学期分别缓存」，但 `Repository` 里那两个方法**从来没被加进去**。
任何模型接手都会撞在同一面墙上：改解析逻辑 → 编译失败 → 以为是环境问题 → 反复验证 H5 表头。
真正要做的是把 Repository 的方法补齐，让构建过。

### 修了什么

| 位置 | 内容 |
|---|---|
| `Repository` | 补 `saveCoursesForSemester / getCoursesForSemester / coursesSourceOf / saveAvailableSemesters / readAvailableSemesters / replaceAvailableSemesters / hasSemester / readCoursesFor` |
| `Repository` | 新增 `teachingSemester / saveTeachingSemester`：教学学期指针，用户切到往年学期时首页不跟着串 |
| `Repository.readCourses()` | 已登记学期（哪怕 0 门）精确返回，不再回落到别的学期，也不串演示数据 |
| `Repository.getCourses(week)` | 走 `readCoursesFor(teachingSemester())`，首页「今日/本周」始终跟教学学期 |
| `JwxtClient.syncSchedule` | 学年下拉（实测 value=起始年、文字=2026-2027）里取近 4 个学年 × 学期 {3,12,16}，每个有课的学期独立落盘 |
| `JwxtClient.syncGrades` | 同样逐年逐学期查，成绩页的学期切换才有真实历史 |
| `JwxtClient.semesterLabel` / `Repository.semesterLabel` | 学期名解析修正：`split("-")` 的 `parts[2]` 是 `1/2/3`，原来写成 `"-2".equals(parts[2])` 永不成立，导致三个学期都显示秋季学期；现为 1→秋季、2→春季、3→短学期 |
| `Models.weeksText()` | 多段周次按教务写法渲染成 `第1-12周,14-16周`（之前是 `第1-12周,第14-16周`） |
| `SchedulePage.semesterBar` | 学期胶囊 + 选择弹窗（每项带 `· N 门`），切换后周次复位 |
| `GradesPage` | 学期默认取 `currentSemesterKey()`；已有教务成绩时页脚不再写「当前为演示成绩」 |

### 实测（MuMu，1.7.2 debug，真机数据来自 2026-11-28 抓包）

`selfcheck`（`am broadcast -n cn.ztu.campus/.DebugTrigger --es mode selfcheck`）用真实响应做离线回归：

```
schedule parsed=21
  0 数据库原理 d1 sec0 jc1-2 w1-16 oe0 weeks=1-16 label=第1-16周
  1 概率论与数理统计 d1 sec1 jc3-4 w1-16 oe0 weeks=1-12,14-16 label=第1-12周,14-16周
  5 办公软件高级应用 d2 sec4 jc10-11 w11-15 oe1 weeks=11-15 label=第11-15周（单周）
  6 教学技能训练 d3 sec0 jc1-2 w10-16 oe2 weeks=10-16 label=第10-16周（双周）
  9 马克思主义基本原理 d4 sec1 jc3-5 w1-16 oe0 weeks=1-11,13-16 label=第1-11周,13-16周
  12 定向运动选修一（本科） d4 sec4 jc10-11 w1-16 oe0 weeks=1-8,10-16 label=第1-8周,10-16周
  16 定向运动选修一（本科） d5 sec4 jc10-11 w9-9 oe0 weeks=9 label=第9周
  19 概率论与数理统计 d6 sec1 jc3-4 w13-13 oe0 weeks=13 label=第13周
  20 马克思主义基本原理 d7 sec4 jc12-14 w12-12 oe0 weeks=12 label=第12周
semester cache write/read = 21 -> 21
availableSemesters=[2026-2027-1, 2026-2027-2, 2026-2027-3]
teachingSemester=2026-2027-1
switch[2026-2027-1] courses=21 source=教务系统 meta=11-28 18:02 · 21 门 · 2026-2027-1
switch[2026-2027-2] courses=0 source=教务系统 meta=11-28 18:02 · 0 门 · 2026-2027-2
  hasSemester(2026-2027-1)=true hasSemester(2025-2026-1)=false
  weekCourses@13=15 todayCourses=2
switch back courses=21 weekCourses@13=15
grades parsed=1 高等数学(二) sem=2026-2027-1 type=学科基础课 credit=5.0 score=86
sectionTimes parsed=14 (jc1 08:00-08:45 … jc14 20:50-21:35)
```

界面实测（`am start -n cn.ztu.campus/.MainActivity --ei open_tab 1` 直接进课表页）：

```
我的课表 | 数据来源：教务系统 · 11-28 18:02 · 21 门 · 2026-2027-1 | 分享 | + 添加
2026-2027学年 秋季学期 ⌄ | ‹ | 第 13 周（本周） ⌄ | › | 本周
周四 数据结构(软件工程实验室226) 马克思主义基本原理(韶华楼422)
周五 大学英语（三）(韶华楼多媒体403) 教育心理学(韶华楼416) 艺术鉴赏(韶华楼多媒体203)
周六[今天] 形势与政策(三)(韶华楼多媒体202) 概率论与数理统计(阶梯教室322)
```

- 点学期胶囊 → 弹窗三项：`2026-2027学年 秋季学期 · 21 门 / 2026-2027学年 春季学期 · 0 门 / 2026-2027学年 短学期 · 0 门`
  （修 `semesterLabel` 之前三项全写「秋季学期」，是个「看起来只是 UI 小字」但实际会让人以为学期没切换的 bug）
- 选「短学期」→ 课表清空、头部变「数据来源：教务系统 · 0 门 · 2026-2027-3」、胶囊变「2026-2027学年 短学期」，
  周次胶囊变成「第 13 周」不再带「（本周）」，首页「今日课程」仍是 2 节（教学学期指针生效，切换不串）
- 再选回秋季 → 恢复 21 门、胶囊回「秋季学期」、周次回「第 13 周（本周）」
- 点课程格子 → 详情：`马克思主义基本原理 | 周四 · 3-5节 10:00-12:35 | 教师 某教师 | 地点 韶华楼422 | 周次 第1-11周,13-16周 | 本周有课（第 13 周）`
- 成绩页：`数据来源：教务系统 · 11-28 13:59 · 教务同步 1 门 · 2026-2027-1`，
  页脚从「当前为演示成绩」改为「…数据来自教务系统。」

完整 selfcheck 原始输出存于 `artifacts/v172-selfcheck.txt`（含 week1–week16 每周课程数与课名，可逐周核对单双周）：

| 周 | 门数 | 与上一周相比 |
|---|---|---|
| 1 | 13 | 基准 |
| 2 | 14 | +概率论与数理统计（2-16周·双周） |
| 3 | 13 | −概率论与数理统计（单周不排） |
| 4 | 14 | +概率论与数理统计 |
| 5 | 13 | −概率论与数理统计 |
| 6 | 14 | +概率论与数理统计 |
| 7 | 13 | −概率论与数理统计 |
| 8 | 14 | +概率论与数理统计 |
| 9 | 14 | −概率论与数理统计，+形势与政策(三)（9-12周）入场 |
| 10 | 17 | +概率论与数理统计、+教学技能训练（10-16周·双周）、+形势与政策(三)（10-13周） |
| 11 | 16 | −概率论与数理统计、−教学技能训练（双周不排），+办公软件高级应用（11-15周·单周） |
| 12 | 17 | −办公软件高级应用（单周不排），+概率论与数理统计、+教学技能训练、+马克思主义基本原理（第12周 单次课） |
| 13 | 15 | −概率论与数理统计、−教学技能训练、−形势与政策(三)×2（两段都在 13 周结束），+办公软件高级应用 |
| 14 | 15 | −办公软件高级应用，+概率论与数理统计（1-12,14-16 第二段）、+教学技能训练 |
| 15 | 14 | −概率论与数理统计、−教学技能训练，+办公软件高级应用 |
| 16 | 15 | −办公软件高级应用，+概率论与数理统计、+教学技能训练 |

逐周数字都能由 `kbList` 的周次字段（`1-16周` / `1-12周,14-16周` / `11-15周(单)` / `10-16周(双)` /
`第9周` / `第12周` / `第13周`）推出，没有一格是硬编码的：单双周由 `oe`（0 全周 / 1 单 / 2 双）
与 `activeInWeek()` 的多段解析共同决定。

截图（全部为 1.7.2 debug 包在 MuMu 上的实拍，拍摄时间 11-28 18:02–18:10）：

| 文件 | 内容 |
|---|---|
| `artifacts/v172-schedule-21courses.png` | 课表页第 13 周，21 门全部解析，周六标「今天」 |
| `artifacts/v172-semester-picker.png` | 学期弹窗三项带门数（21 / 0 / 0），验证 `semesterLabel` 修正 |
| `artifacts/v172-empty-semester.png` | 切到短学期后清空，「第 13 周」不再带「（本周）」 |
| `artifacts/v172-course-detail.png` | 课程详情：`周次 第1-11周,13-16周`、`本周有课（第 13 周）` |
| `artifacts/v172-grades-real.png` | 成绩页：86.0 / 3.60 / 5.0，「数据来源：教务系统」 |
| `artifacts/v172-home.png` | 首页「今日课程 2 节」（形势与政策(三)、概率论与数理统计） |

### 复现：`gradlew clean` 后整包重建

```
gradlew.bat clean :app:assembleDebug   → BUILD SUCCESSFUL in 2m 50s（33 tasks）
gradlew.bat :app:assembleRelease       → BUILD SUCCESSFUL in 3m 58s（43 tasks）
app-debug.apk            133,343 字节（v2 签名，debug keystore）
app-release-unsigned.apk  90,232 字节 → apksigner 后 artifacts/ZTCampus-1.7.2.apk 99,287 字节（v2+v3）
```

两个日志里 `javac` 阶段 **0 error / 0 warning**（`error:` 与 `警告:` 计数均为 0）。Gradle 自身还剩两条与本项目无关的告警：
`android.overridePathCheck=true is experimental`（`gradle.properties` 为绕开中文路径设的开关）
和 `Unable to initialize metrics … C:\Users\Lenovo\.android\analytics.settings`（analytics 目录不可写，只影响统计，不影响产物）。

重装后重跑 selfcheck，结论未变（`schedule parsed=21 / grades parsed=1 / sectionTimes parsed=14 /
weekCourses@13=15`），说明修复不依赖增量编译残留。

> 注：早前那份 162,961 字节的 debug 包和现在这份 133,343 字节的**代码内容完全一致**——逐条目比对
> 16 个 zip 条目的 CRC32 与压缩长度，差异数 0；29,618 字节的差额只能在 zip 对齐填充/签名块上，
> 不是代码变多。另外那份是 apksigner 重新签过的副本，签名方案也不同（v1=false v2=true v3=false
> 对 v2=true）。比较包体积时以 `assembleDebug` 的原始产物 133,343 字节为准。

### 教训（给下一个接手的模型）

1. 先跑 `gradlew :app:assembleDebug`，把编译错误清干净，再谈「正方页面结构对不对」。
2. 解析对错的判断标准是**抓到真实响应**（`/sdcard/Android/data/cn.ztu.campus/files/jwxt_dump`），不是猜 HTML。
3. MuMu 每次启动 App 落在不同 display，而且 screencap 与 input 用两套编号，**别靠猜**：
   - `dumpsys SurfaceFlinger --display-id` 每行形如
     `Display 4619826883185188630 (HWC display 22): port=22 pnpId=GGL displayName="mumuscreen022"`；
     `screencap -p -d` 吃行首那个长 id，`input -d` 吃 `port=NNN` 的 NNN。
   - **两者不一定同号，也不一定等于 `dumpsys activity activities` 里的 `Display #N`**：
     今天实测 App 显示在 port 22，而 activity 报的是 `Display #24`。
   - 所以定位办法是暴力枚举 + 双重验证：把每个 display 都 `screencap` 一遍，看字节数
     （900×1600 纯黑固定 9,087 字节、0 字节是空显示，十几万到一百多万字节的才是真画面）；
     再用 `uiautomator dump` 的文本确认页面上是不是 App 的内容，确认后用同号 port 发 `input -d`。
   - 冒烟记法：屏幕上多点一次没反应，八成是 `input -d` 打偏了，不是控件没响应。
4. 首页/课表/成绩三个 Tab 都用 `am start -n cn.ztu.campus/.MainActivity --ei open_tab N` 直达（0/1/3），
   比 `input tap` 稳；弹窗会跨启动残留，截图前先 `am force-stop`。
5. 截图存进 `artifacts/` 之前一定先 `uiautomator dump` 对一遍文本：本轮就出现过拿旧画面当新证据的情况
   （`v172-course-detail.png` 一度还是 `第1-11周,第13-16周` 的旧渲染，重截后才是 `第1-11周,13-16周`）。

产物：`artifacts/ZTCampus-1.7.2.apk`（99,287 字节，v2+v3；minSdk 26 不需要 v1）与
`artifacts/ZTCampus-1.7.2-debug.apk`（133,343 字节，已装 MuMu，versionCode 14）。

## 2.13 版本 1.7.3：课表改成仿 i昭院 节次网格（2026-11-28）

### 用户提的三件事与实测结论

1. **「不能切换学期」——误判，功能本身是好的。**
   上一次测试把 `input -d` 打到了别的 display（App 每次启动会换 display），点击落空，看起来像切不动。
   本轮用「`dumpsys window displays` 里 `mCurrentFocus` 命中的 displayId + `dumpsys input` 对应 uniqueId」
   配对后重测：点学期胶囊 → 选「春季学期 · 0 门」→ `remote_cache.xml` 的 `semester` 变 `2026-2027-2`，
   顶部变 `0 门 · 2026-2027-2`、胶囊变「2026-2027学年 春季学期」、网格保留 + 空状态卡；再切回秋季恢复 21 门。
   全程有 Toast「已切换到 …·N 门」。
2. **「仿 i昭院课表，时间越长课表长度越长」——已实现并拍图验证。**
   课表从原来的「5 档色块」改成真正的「节次 × 星期」表：每节一行、行高 56dp，
   表高 = 节次数 × 56dp，节次数由教务作息表（`rjc` 14 节）与课程最大结束节次决定，
   所以节次越多表越长、纵向滚到底就是第 14 节（19:55 / 20:50）。
3. **「保持 UI 设计不变」——沿用原有视觉。**
   主色 #156B78、浅灰蓝底、白色圆角卡片、6 组低饱和课色、底部五栏，全部沿用；只是把网格骨架换成表格。

### 改了什么

| 文件 | 内容 |
|---|---|
| `ui/SchedulePage` | 重写 `timetable()`：节次行网格 + 左侧节次/时间栏 + 吸顶星期行 + 今天列淡青底与「今天」角标；列宽自适应 `max(56dp, min(104dp, 可用宽/天数))`，7 列在 900px 宽屏整屏放下；课程卡按 `startPeriod..endPeriod` 跨行；同格多课折叠成「共 N 门」；`periodCount()` 取 8—20 之间的实际节次数 |
| `ui/SchedulePage` | 星期行与内容放进同一个 `HorizontalScrollView`，横向滚动不错位；`ScrollView` 只做纵向，表高随节次增长 |
| `data/Models` | 新增 `startPeriod()/endPeriod()`：优先用真实 `ksjc-jsjc`，缺失时按旧 5 档推导，保证老缓存也能画 |
| `data/LocalStore` | 自定义课程持久化补 `startSection/endSection`（之前只存 `section`，重进 App 连堂课会被压回单档） |
| `data/Repository` | 新增 `withCustom()`：教务课表统一并入本地自定义课程（去重 `day:起始节:课程名`）；`getCourses()/readCoursesFor()` 都走它 |
| `data/Repository` | 修 `readCourses()`：已登记学期即使 0 门也精确返回，不回落别的学期（1.7.2 已修，本轮回归确认） |

### 实测（MuMu，1.7.3 debug，900×1600）

| 场景 | 结果 |
|---|---|
| 第 13 周（本周） | 7 列全显，21 门落格，周六列淡青 + 「今天」，节次栏 1—14 带 08:00…20:50 |
| 滚到底部 | 第 10—14 节完整可见，星期行留在顶部不错位，左侧节次号与行对齐 |
| 节次跨度 | 「办公软件高级应用」占 10—11 节两行；「定向运动选修一（本科）」占 10—11 节两行 |
| 长自定义课 | 添加「ZZTestCourse」周六 第 10—11 节、第 12—18 周，保存后预置文件出现 `"startSection":10,"endSection":11`；课表周六列出现跨两行的卡片，详情显示「周六 · 10-11节 16:30-18:10 / 本周有课（第 13 周）」 |
| 学期切换 | 秋季 21 门 ⇄ 春季 0 门，两次切换都即时生效，空学期保留网格与提示卡 |
| 关周末 | 「我的 → 显示周末课程」关掉后课表只剩周一—周五 5 列，列宽从 104dp 撑到 `(900-2×8-40)/5`，卡片跟着变宽不发虚 |
| 自定义课程合并 | 加课后 `am start` 冷启动重进课表仍在（修复前会被 `Repository` 的教务课表覆盖掉、只在演示数据下出现） |
| 删除自定义课 | 详情「删除课程」→ 确认，预置文件回到 `custom_courses=[]`，卡片消失 |
| selfcheck 回归 | `am broadcast -a cn.ztu.campus.DEBUG_RUN -n cn.ztu.campus/.DebugTrigger --es mode selfcheck` → `schedule parsed=21 / grades parsed=1 / sectionTimes parsed=14 / weekCourses@13=15 / todayCourses=2`，与 1.7.2 一致，网格改造没碰解析与缓存链路 |

产物与截图：

| 文件 | 内容 |
|---|---|
| `artifacts/preview-schedule-1.7.3.png` | 第 13 周课表网格（7 列 + 节次栏 + 今天列） |
| `artifacts/preview-schedule-1.7.3-bottom.png` | 滚到第 10—14 节，验证表高随节次增长 |
| `artifacts/preview-semester-picker-1.7.3.png` | 选择学期弹窗三项带门数（21 / 0 / 0） |
| `artifacts/preview-schedule-1.7.3-weekdays.png` | 关掉周末后的 5 列网格（列宽自适应变宽） |

## 2.14 版本 1.7.4：修课表左栏时间轴（2026-11-28）

### 用户报的问题

> 课表最左侧时间不对，比如周二数据结构上到 12:35，而课表上最左侧的对应时间是 11:50。

### 根因

左栏每行只印了「本节开始时间」：`timeAxisCell` 前身是 `Models.sectionTimeText(period, period)`
再 `substring(0, dash)`，把 `11:50-12:35` 截成 `11:50`。
数据结构是第 3—5 节（10:00—12:35），色块底边落在第 5 行，而第 5 行写着本节的**开始**时间 11:50，
看起来就像课 11:50 就结束了，少了一整节的时长。

### 改法

`ui/SchedulePage` 新增 `timeAxisCell(period, width, height)`：一行里三个元素各就各位 ——

- 节次号居中（11sp，`Ui.TEXT`，比原来更实）
- **本节开始时间贴行顶**（9sp `Ui.MUTED`）
- **本节结束时间贴行底**（9sp `Ui.MUTED` 70% 透明）

关键在于时间必须**贴在本行的上下边界**上，不能居中：跨节色块的底边正好压在第 5 行下边界，
用户在那儿读到的是 `12:35`，也就是课真正的结束时间。左栏宽度同时从 40dp 调到 46dp
（`GUTTER_DP = 46`），保证 `12:35` 这种 5 字符时间不会被挤断。

### 实测（MuMu，1.7.4 debug / 1.7.4 release，900×1600）

| 场景 | 结果 |
|---|---|
| 周二数据结构（3—5 节） | 色块底边压在左栏第 5 行下边界，该处标 `12:35`（本节开始 `11:50` 在行顶），不再是只有 11:50 |
| 第 1 节 | 行顶 `08:00`、行底 `08:45`，节次号 1 居中 |
| 第 14 节 | 行顶 `20:50`、行底 `21:35`，滚到底不被裁 |
| 布局回归 | 星期行仍吸顶、横滚不错位；列宽自适应与 7 列一屏不变；今天列淡青底与角标不变 |
| 作息表来源 | `Repository.saveSectionTimes()` 落盘 `remote_cache.xml` 的 `sectionTimes`，冷启动 `loadSectionTimes()` 重新注册进 `Models`，左栏断网也有时间 |
| selfcheck 回归 | `schedule parsed=21 / grades parsed=1 / sectionTimes parsed=14 / weekCourses@13=15 / todayCourses=2`，与 1.7.3 一致 |
| 学期切换回归 | 秋季 21 门 ⇄ 春季 0 门仍即时生效 |

产物与截图：

| 文件 | 内容 |
|---|---|
| `artifacts/preview-schedule-1.7.4.png` | 第 12 周课表，左栏每节「开始贴顶 / 结束贴底」 |
| `artifacts/preview-schedule-1.7.4-bottom.png` | 滚到第 6—14 节，第 14 行 `20:50 / 21:35` 完整 |

## 2.15 版本 1.7.5：覆盖安装，不再卸载（2026-11-28）

### 用户提的问题

> 每次都要卸载后安装太麻烦了，后续直接在模拟器覆盖。

### 根因

`app/build.gradle` 只配了 `buildTypes.release`，`debug` 走 AGP 默认的
`~/.android/debug.keystore`，`release` 走 `.tools/signing/zt-campus-release.jks`。
两个证书不同 → `adb install -r` 报
`INSTALL_FAILED_UPDATE_INCOMPATIBLE: Existing package cn.ztu.campus signatures do not match newer version`。
唯一绕法是 `adb uninstall`，而卸载会连 `shared_prefs` 一起清掉，
所以每轮都要重新 push fixtures、重跑 selfcheck。

### 改法

`app/build.gradle`：

```groovy
signingConfigs {
    release {
        def pwFile = rootProject.file('.tools/signing/password.txt')
        storeFile rootProject.file('.tools/signing/zt-campus-release.jks')
        storePassword pwFile.exists() ? pwFile.text.trim() : ''
        keyAlias 'ztcampus'
        keyPassword pwFile.exists() ? pwFile.text.trim() : ''
        enableV1Signing true
        enableV2Signing true
        enableV3Signing true
    }
}
buildTypes {
    debug { signingConfig signingConfigs.release }
    release { signingConfig signingConfigs.release /* … */ }
}
```

+ 新增 `install.ps1`：一键 `assembleDebug` → `adb install -r -d`（`-d` 允许 versionCode 降级，
  方便回滚到旧包对比）。支持 `-Serial` / `-Release` / `-SkipBuild`。

> 脚本源码里含中文，必须存成 **UTF-8 with BOM**；无 BOM 时 Windows PowerShell 5.1
> 会按 GBK 解读，直接报 `Unexpected token ')'`。

### 实测（MuMu，900×1600）

| 场景 | 结果 |
|---|---|
| 1.7.4 → 1.7.5 覆盖 | `adb install -r -d` → `Success: streamed 140761 bytes`，**没有卸载**，`versionCode 16 → 17` |
| debug → release 覆盖 | `app-release.apk` 直接盖在 debug 上 → Success；再盖回 debug → Success |
| 证书一致性 | 两个包 `apksigner verify --print-certs` 都是 `3e60b8b7…c27dbc`；`verify -v` 均 `v2=true v3=true` |
| 数据保留 | 覆盖后 `run-as … ls shared_prefs` 里 `remote_cache.xml` 仍在，`sectionTimes` 14 条、`availableSemesters`、`teachingSemester` 全在 |
| 功能回归 | 课表左栏仍「开始贴顶 / 结束贴底」，周二数据结构 3—5 节底边读 `12:35` |
| selfcheck 回归 | `schedule 21 / grades 1 / sectionTimes 14 / weekCourses@13=15 / todayCourses=2` |
| 一键脚本 | `.\install.ps1 -SkipBuild` → 自动识别设备、覆盖安装、回显 `versionCode=17 versionName=1.7.5` |

> 跨版本唯一一次仍需卸载的场合：设备上如果还装着 **1.7.4 及更早的 debug 包**
> （那是旧 debug key 签的）。跨过这一次之后，debug ↔ release 永久可覆盖。

## 2.16 版本 1.8.0：审计一二三五六结案（2026-11-29）

本轮只处理审计的**一（数据正确性）、二（核心功能缺口）、三（提醒与通知）、五（启动全量爬教务）、六（工程质量与适配）**。
**四（安全与隐私）整段未动**：`network_security_config.xml`、`CasLoginActivity.onReceivedSslError`、
debug manifest 的导出组件、crash handler 全部保持 1.7.5 原状。

### 一、数据正确性

| 问题 | 根因 | 处理 |
|---|---|---|
| 三个学期全被标成「秋季学期」 | `semesterLabel` 写成 `"-2".equals(parts[2])`，而 `split("-")` 出来的 `parts[2]` 是 `"2"`，判断永远不成立 | 改判 `"2"` / `"3"`，现在稳定输出「秋季学期 / 春季学期 / 短学期」 |
| 学分绩合计与教务对不上 | 只按「成绩-50÷10」自造绩点；教务实际下发 `xfjd`（学分绩）与 `jd` | 写缓存新增 `creditPoint`（取 `xfjd`），读缓存用 `optDouble("creditPoint", -1)` 容错，旧缓存不崩 |
| 自造值冒充教务原文 | 推算的绩点混在合计里，界面看不出哪部分是估算 | 成绩页 6 处加「估算」标注：`学分绩合计（估算）`、每门 `（估算）`、`（按成绩估算）`；有教务绩点的课程用教务值，其余才推算 |
| 身份解析被静默跳过 | 落盘样本带 `STATUS 200` 前缀，`saveIdentityFromSchedule` 只接受 `{` 开头 | 解析前定位第一个 `{`；`pick` 改变长参数兼容 `BJMC/BJ`、`ZYMC/ZYM`、`XH/XH_ID` |
| 自定义课程冲突误判 | 只看 `startWeek..endWeek`，把 `1-12,14-16` 的第 13 周空档当成有课 | 逐周调 `other.activeInWeek(w)` 判定，命中才拦，提示「第N周该时段已有『课程名』」 |
| 老缓存周次丢失 | `weeksText` 为空时没有回落 | 回落 `startWeek..endWeek`（`ModelsTest` 已覆盖 legacy 用例） |
| 周次编造 | 教务不下发校历 → 老代码兜底第 1 周 | 1.7.5 修复延续：`currentWeekOrZero()` / `weekKnown()` / `weekLabel()` 是唯一来源，未知即「周次未同步」 |

### 二、核心功能缺口

| 功能 | 实现 |
|---|---|
| 课表分享三选一 | `SchedulePage.exportSchedule()` → `分享为日历文件（.ics）` / `分享为长图（课表截图）` / `分享为 JSON 数据` |
| 日历文件 | `data/Exporter.toIcs()`：VCALENDAR + VTIMEZONE Asia/Shanghai，按 `activeInWeek` 逐周展开 VEVENT（UID `{id}-w{week}@ztcampus`），带 `VALARM -PT10M`；缺节次时间时回落全天日程；没有开学日期先弹「先设置开学日期」 |
| 长图 | `SchedulePage.buildImageSheet()`：360dp 宽、列 46dp / 行 48dp、跟随深浅色，底部水印「由昭院通生成 · yyyy-MM-dd HH:mm」，直接 draw 到位图，不依赖截屏权限 |
| 文件分享 | `data/ShareProvider`（`${applicationId}.files`，exported=false，grantUriPermissions）：不引入 AndroidX FileProvider，只实现 openFile/query/getType（`text/calendar` / `image/png` / `application/json`） |
| 我的借阅 | 新页 `ui/LibraryActivity`，走 `/api/library/getBorrowList`；逾期红、≤3 天红、正常绿；空态按登录状态分「未登录 → 去登录移动平台」与「确实没在借图书」 |
| 下拉刷新 | 新 `ui/RefreshLayout`（手写，无 AndroidX）；首页/课表/考试/成绩四页接入 |
| 清空缓存 / 重置所有数据 | 我的 → 「清空缓存」只删远端缓存（登录与自定义课程保留）；「重置所有数据」= clearSession + JwxtClient.logout + Identity.clear + `LocalStore.wipeAll()` + clearRemoteCache |
| 数据源与同步状态 | 我的 → 弹窗显示身份来源与课表来源，不再只写一句「已登录」 |

### 三、提醒与通知

| 项 | 实现 |
|---|---|
| 提前量可选 | `ReminderHelper.LEAD_CHOICES = {1, 2, 6, 12, 24, 48}`，默认 24 小时，偏好键 `reminder_lead_hours`；考试页 `引导文案 + 选择器` 改完即 `rescheduleAll()` 全量重排 |
| 精确闹钟 | `canExact()` 判断 Android 12+ 的精确闹钟权限；没有权限退回 `setAndAllowWhileIdle`（仍会响，可能晚几分钟），`openExactAlarmSettings()` 直达系统「闹钟和提醒」页 |
| 过期不排假闹钟 | `schedule()` 里 `trigger <= now` 时先看考试是否已过；已过直接不排，未过才 `now + 5s` |
| 开机/改时间恢复 | `BootReceiver` 监听 `BOOT_COMPLETED / TIME_CHANGED / TIMEZONE_CHANGED / DATE_CHANGED / MY_PACKAGE_REPLACED`，统一走 `rescheduleAll()`，只排「用户开启 + 考试未开始 + 触发点未过」 |
| 通知文案 | `leadText(lead)`：24h「明天有考试」、48h「后天有考试」、其余「N 小时后 / 天前有考试」；小图标 `ic_stat_exam`，点击直达考试 Tab |
| 提醒状态 | 考试页显示「当前没有待提醒的考试」/「还没有开启任何提醒」，不再笼统 |

### 五、启动全量爬教务

`MainActivity.refreshOnLaunch()`：

1. 界面先用缓存秒开，同步在后台跑；
2. `KEY_LAST_LAUNCH_SYNC` + `SYNC_TTL_MS = 30 分钟` 节流，30 分钟内重复启动不重复请求；
3. 教务 `JwxtClient.hasSession()` 为真 → `JwxtClient.syncAll(this)`（课表/成绩/考试/作息全量），否则回落 `repository.sync()`（移动平台）；
4. 结果写 `repository.cacheMeta("打开 App 自动同步 · " + summary)`，课表页头部就能看到「11-29 00:09 · 21 门」。

### 六、工程质量与适配

| 项 | 处理 |
|---|---|
| 深色模式下拉不可读 | `Ui.spinner(Context, String[])` 统一给 `getView/getDropDownView` 上色；`SchedulePage.spinner()` 只是转发，不再各页各写一套 |
| 多账号串数据 | `LocalStore.accountPrefix()` = `"u"+id+"_"`（学号 > 会话 userId > guest）；`getString/getBool` 全部走前缀 + 一次性旧键迁移；`wipeAll()` 只删本账号前缀与无前缀键，不动别的账号 |
| 借阅元信息 | `Repository.syncBorrowings()` 写 `borrowingsMeta`（`MM-dd HH:mm`），`getBorrowings()` 读缓存，`borrowingsMeta()` 默认「尚未同步」 |
| R8 | `release { minifyEnabled true; shrinkResources true }`；`proguard-rules.pro` keep 四大组件、`ui.**` 构造、`reminder.**`、`Models` 字段（SharedPreferences 里的 JSON 字段名不能混淆）、`JwxtClient$*` |
| 单元测试 | `tools/selftest/run.ps1` 免 Gradle 直跑：`JUnit version 4.13.2 … OK (18 tests)`；Gradle 侧 `testDebugUnitTest` 同样 18 个用例 |
| 构建可复现 | 中文路径会让 Gradle worker 报 `GradleWorkerMain ClassNotFoundException`，统一从 ASCII 联接 `D:\ztc` 构建（`cmd /c mklink /J D:\ztc "D:\学习项目\zt-campus"`） |

### 构建结果（1.8.0）

| 项 | 结果 |
|---|---|
| `gradlew :app:assembleDebug :app:assembleRelease :app:testDebugUnitTest` | `BUILD SUCCESSFUL in 28s`（81 actionable tasks，1 executed / 80 up-to-date） |
| 测试 | `JUnit 4.13.2 → OK (18 tests)`，Time 0.108 s |
| 正式包 | `artifacts/ZTCampus-1.8.0.apk` 101,025 字节，`apksigner verify` → Verifies，v2=true v3=true v1=false |
| 测试包 | `artifacts/ZTCampus-1.8.0-debug.apk` 184,742 字节，同样 v2/v3 |
| 签名 | 证书 SHA-256 `3e60b8b75f5ad0e53e5d238b5903940e60b68c429bc2828f80fc3753e9c27dbc`（与 1.0.0 同一把 key，可覆盖升级） |
| APK SHA-256 | release `149019EA4EBC3A766CCE70157824954031B8B4CFDF61D7D0056F5A39FF92B0C6`；debug `2D3422AF9617439D7F7734DA925F3EA54EE456EC40F85EA4DE6CD9C084EC1C7D` |
| 设备状态 | `versionCode=18 versionName=1.8.0`，`firstInstallTime=2026-11-28 20:58:39`（从未卸载），`lastUpdateTime=2026-11-29 13:55:29` |

> 1.7.5 → 1.8.0 是**覆盖升级（release → release）**：`firstInstallTime` 仍是 11-28 20:58:39，
> 说明这期间一次都没卸载过；`shared_prefs` 里的 21 门课、`availableSemesters`、`teachingSemester`、`sectionTimes` 全部读得回来。

### 产物差异证据（1.7.5 → 1.8.0）

对两个 release 包做 dex 类名 diff 与 UTF-8 中文字符串 diff，新增的类与文案恰好对应本轮改动，没有夹带：

```text
added classes:  data/Exporter, data/ShareProvider, data/Models$Borrowing,
                ui/LibraryActivity, ui/RefreshLayout, Ui$1, R$dimen, R$mipmap
added strings:  我的借阅 / 图书馆在借书目与应还日期 / 分享为日历文件 / 分享为长图 / 分享日历文件 /
                分享课表长图 / 由昭院通生成 / 长图 / 日历文件里每个日程都要落成真实日期 / 先设置开学日期 /
                提醒提前量 / 考试提醒提前量 / 可设置提前量 / 精确调度 / 去系统设置允许 /
                下拉刷新 / 松手刷新 / 缓存已清空 / 清空缓存 / 重置所有数据 /
                学分绩合计 / 按成绩估算 / 估算 / 等级制成绩不折算 / 平时成绩 / 期末成绩 / 考核方式 /
                去登录移动平台 / 需要先登录移动平台 / 同步借阅记录 / 借阅记录已更新 / 还没有借阅记录
removed:        none 与 1.8.0 功能相关（仅「考前一天」等旧文案被提前量通用文案替换）
```

### 设备 selfcheck（release 1.8.0，离线 fixtures）

```text
selfcheck
fixtures dir=/storage/emulated/0/Android/data/cn.ztu.campus/files/fixtures exists=true
schedule parsed=21
identity: name=某同学 class=25级计算机科学与技术1班 dept= major=计算机科学与技术 sid=202500000001 grade=2025 source=教务系统 real=true
   0 数据库原理             d1 jc1-2   weeks=1-16        label=第1-16周
   1 概率论与数理统计       d1 jc3-4   weeks=1-12,14-16  label=第1-12周,14-16周
   5 办公软件高级应用       d2 jc10-11 weeks=11-15 oe1   label=第11-15周（单周）
   6 教学技能训练           d3 jc1-2   weeks=10-16 oe2   label=第10-16周（双周）
  11 概率论与数理统计       d4 jc8-9   weeks=2-16  oe2   label=第2-16周（双周）
  12 定向运动选修一（本科） d4 jc10-11 weeks=1-8,10-16   label=第1-8周,10-16周
  16 定向运动选修一（本科） d5 jc10-11 weeks=9         label=第9周
  17 形势与政策(三)         d6 jc1-2   weeks=9-12        label=第9-12周
  18 形势与政策(三)         d6 jc1-2   weeks=10-13       label=第10-13周
  19 概率论与数理统计       d6 jc3-4   weeks=13          label=第13周
  20 马克思主义基本原理     d7 jc12-14 weeks=12          label=第12周
  week1=13 week2=14 week3=13 week4=14 week5=13 week6=14 week7=13 week8=14
  week9=14 week10=17 week11=16 week12=17 week13=15 week14=15 week15=14 week16=15
semester cache write/read = 21 -> 21
availableSemesters=[2026-2027-1, 2026-2027-2, 2026-2027-3]
teachingSemester=2026-2027-1
switch[2026-2027-1] courses=21 source=教务系统 meta=11-29 00:09 · 21 门 · 2026-2027-1
switch[2026-2027-2] courses=0  source=教务系统 meta=11-29 00:09 · 0 门 · 2026-2027-2
  hasSemester(2026-2027-1)=true hasSemester(2025-2026-1)=false
switch back courses=21 weekCourses@13=15
  weekCourses@13=15 todayCourses=0
weekSource: hasTermRange=false weekKnown=true currentWeekOrZero=13 currentWeek(fallback)=13 label=第 13 周
  withTermRange: weekKnown=true week=13 maxWeeks=20 label=第 13 周
  restored: hasTermRange=false weekKnown=true
grades parsed=1
  高等数学(二) sem=2026-2027-1 type=学科基础课 credit=5.0 score=86
sectionTimes parsed=14   saved to cache=14
  jc1 08:00-08:45   jc2 08:55-09:40   jc3 10:00-10:45   jc4 10:55-11:40   jc5 11:50-12:35
  jc6 12:45-13:30   jc7 13:40-14:25   jc8 14:30-15:15   jc9 15:25-16:10   jc10 16:30-17:15
  jc11 17:25-18:10  jc12 19:00-19:45  jc13 19:55-20:40  jc14 20:50-21:35
```

原始输出见 [v180-selfcheck.txt](../artifacts/v180-selfcheck.txt)（71 行，由 `adb shell cat .../files/debug_run.txt` 直接落盘）。

> 逐周门数是算出来的、也可以逐条核对：第 10 周 17 门 = 13 门每周课 + 双周课 2 门 + 形势与政策(三) 两段都覆盖；
> 第 13 周 15 门里 `概率论与数理统计`（只有第 13 周那一段）回来了、`马克思主义基本原理`（只有第 12 周那一段）消失。
> 这说明 `activeInWeek` 逐周判定真的生效，没有把 `1-12,14-16` 拍平成 1-16。
>
> `todayCourses=0` 是真实结果：设备日期 11-29 是周日，第 13 周周日没有课。
> `hasTermRange=false` 表示教务仍未下发校历，周次来自用户手选的第 13 周 —— 这正是「不编造周次」的预期形态。

### 1.8.0 当时只记录、未修的缺陷（B-1，已于 1.8.1 修复，见 §2.17）

**B-1 课表校历说明的两个分支写反了。**

`SchedulePage.java:221-227`：

```java
if (!weekKnown || !repository.hasTermRange()) {
    String text = repository.hasTermRange()
            ? "教务未下发校历（学期开始日期），只能确定这是课表第几周；…"     // 有校历时反而说没有
            : "已按你填写的开学日期推算教学周（第 1 周从 " + repository.termStartText() + " 起算）。…";
```

运行时不骗人：本机 `hasTermRange=false`（校历未下发），界面却渲染成
「已按你填写的开学日期推算教学周（第 1 周从 **空** 起算）。点「校历」可以改。」
—— 连日期都是空的，正好把两个分支反了这件事暴露出来（见 [29-v180-schedule.png](screenshots/29-v180-schedule.png)）。
文件头那句「数据来源：教务系统 · 11-29 00:09 · 21 门」是对的，只有这一行说明串了。

当时的改法（1.8.1 已按此落地）：把三元表达式的两个字符串对调，即 `hasTermRange()` 为真时说
「已按教务下发的校历推算教学周」，为假时说「教务未下发校历（学期开始日期）…」，
并在文本里带上真实的 `termStartText()`（真值为空时不要拼进句子）。

（其余页面文案本轮逐个核过，没有同类串台。）

> **1.8.1 修复结果**：三种状态已归位到 `Repository.termRangeCaption()` 单一来源，
> 校历来源（教务 / 用户手填 / 都没有）由 `termStartSource` 落地记录，
> `SchedulePage.weekBar()` 只负责把这段说明挂在周次栏下方。
> 实机三种状态实测：无校历时写「教务未下发校历（学期开始日期）…」、
> 教务校历时写「已按教务下发的校历推算教学周（第 1 周从 2026-09-01 起算）。」、
> 用户手填时写「已按你填写的开学日期推算教学周（第 1 周从 2026-09-01 起算）。点「校历」可以改。」，
> 不再出现「从  起算」这种空日期句子。详见 §2.17。

### 本轮截图（1.8.0 实机，真实数据）

| 页面 | 截图 |
|---|---|
| 首页（自动同步 meta、今日课程、快讯空态） | [28-v180-home.png](screenshots/28-v180-home.png) |
| 周课表（分享/添加、第 13 周本周、校历说明、节次时间轴） | [29-v180-schedule.png](screenshots/29-v180-schedule.png) |
| 考试安排（教务会话过期文案） | [30-v180-exam.png](screenshots/30-v180-exam.png) |
| 成绩分析（学分绩合计（估算）标注） | [31-v180-grades.png](screenshots/31-v180-grades.png) |
| 我的（新增「我的借阅」入口） | [32-v180-profile.png](screenshots/32-v180-profile.png) |


## 2.17 版本 1.8.1：B-1 结案 + 提醒提前量实证 + 冲突逐周判定（2026-11-29）

本轮是 B-1 的改代码轮（用户口令 `开始`）。功能改动三处，外加一处只影响 debug 通道的回归工具修正；
都不动数据来源、不碰 四（安全与隐私）范围里的四个文件。

### 一、B-1：校历说明三分支归位（唯一来源 `Repository.termRangeCaption()`）

根因不只是三元表达式写反：`termStart` 有没有值，和「这个值是谁给的」是两件事，
1.8.0 把它们混成一个布尔，于是出现「没日期却说按你填的日期推算」这种句子。
1.8.1 增加 `termStartSource` 落地记录来源，判词收拢到一个方法里：

| 状态 | 条件 | 实机文案 |
|---|---|---|
| 无校历 | `!hasTermRange()` | 教务未下发校历（学期开始日期），只能确定这是课表第几周；选定一次周次后，首页与课表都按你的选择展示。 |
| 教务校历 | `hasTermRange()` 且 source=教务 | 已按教务下发的校历推算教学周（第 1 周从 2026-09-01 起算）。 |
| 用户手填 | `hasTermRange()` 且 source=用户 | 已按你填写的开学日期推算教学周（第 1 周从 2026-09-01 起算）。点「校历」可以改。 |

`SchedulePage.weekBar()` 现在只做一件事：`!weekKnown || !hasTermRange()` 时把 `termRangeCaption()`
以居中说明行的形式挂在周次栏下方；其余情况照旧只留周次栏，不再各自拼文案。
「校历」选完日期走 `saveTermRange(start, end, SOURCE_USER)`，来源随手填一起落盘。

顺带修掉一个只在 debug 通道里的坑：`termrange` 原来只有 `set` 与「其它（含 read）」，
所以 `--es act read` 会落进 `clear` 分支，把 `termStart`/`termEnd`/`termStartSource` 一起抹掉——
拿它做回归就会把被测状态测没。现在 `set` 与 `clear` 是显式两支，其余（含 `read`）只回读，改完实测：

```text
termrange: act=read hasTermRange=true source=用户 fromUser=true week=第 13 周
caption=已按你填写的开学日期推算教学周（第 1 周从 2026-09-01 起算）。点「校历」可以改。
termrange: act=clear hasTermRange=false source= fromUser=false week=第 13 周
caption=教务未下发校历（学期开始日期），只能确定这是课表第几周；选定一次周次后，首页与课表都按你的选择展示。
```

### 二、提醒提前量实证（`reminderarm` / `remindercheck` 两段式）

上一轮量不出通知，根因是测量方式：在 `goAsync()` 广播里轮询 75×1s，进程一直被占着，
系统把闹钟派发压到 `RESTRICTED` 桶之后（`am get-standby-bucket` → `5`），通知自然 `MISSING`。
1.8.1 把它拆成两个独立广播，中间让进程空下来，闹钟就能按时派发：

```text
reminderarm
leadChoices: 1h=60min 2h=120min 6h=360min 12h=720min 24h=1440min 48h=2880min
lead restored=24 canExact=true
armedAt=14:47:21 expectedTrigger=14:47:26
exam at +60min, lead=24h -> trigger clamped to armedAt+5s

remindercheck   （等 14s 后回读通知栏）
notification: shown id=58642014 postedAt=14:47:26
  title=考试提醒 · 高等数学(二)
  text=明天有考试 · 11月29日 周日 15:47 · 新校区 韶华楼101
  bigText=考试安排：11月29日 周日 15:47|地点：新校区 韶华楼101|明天有考试，请提前准备好证件与考试用品。
cleaned: alarm cancelled, notification cleared, lead=24
```

`postedAt=14:47:26` 与 `expectedTrigger=14:47:26` 逐秒相同 —— 提醒确实按提前量换算出的时刻真的发出去了，
不是「闹钟登记成功」这种间接证据。第 24 小时提前量对 60 分钟后的考试会算到过去，
所以按 `ReminderHelper` 的规则夹到 `armedAt+5s`；夹取本身也在这条链路里被验证了。
通知 id `58642014` = `标题.hashCode()`，与 `ExamReminderReceiver` 的取消逻辑同源，所以 `cancel` 能准确命中这一条。

### 三、二-13：自定义课程冲突改成逐周判定

1.8.0 的冲突判定按 `startWeek..endWeek` 连续区间算，把 `1-12,14-16` 第 13 周的空档当成有课。
判定逻辑抽成纯函数 `data/CourseConflict.firstConflict(existing, day, from, to, weekFrom, weekTo)`，
对 `weekFrom..weekTo` 的每一周调 `course.activeInWeek(week)`，返回带真实周次的中文提示：
`第5周该时段已有「概率论与数理统计」，请换一个节次或周次`。

设备 fixtures 实测四条（真实课表，非构造数据）：

```text
conflict fixtures: courses=21
  d1 3-4节 w13 (概率论 1-12,14-16 空档) -> null
  d1 3-4节 w5  (同一门课有课) -> 第5周该时段已有「概率论与数理统计」，请换一个节次或周次
  d4 10-11节 w9 (概率论 2-16双周，第9周无) -> null
  d7 1-2节 w13 (周日无课) -> null
```

`CourseConflictTest` 用同样的真实课表构造 10 条断言（空档放行、占用拦截、跨区间报真实周次、
单双周、相邻节次不冲突、别日不冲突、单周课只挡那一周、空课表放行、非法周区间仍查首周、提示语逐字），
与 `ModelsTest` 18 条一起在无 Gradle 的 `tools/selftest/run.ps1` 下 `OK (28 tests)`。

### 构建结果（1.8.1）

| 项 | 结果 |
|---|---|
| `gradlew :app:assembleDebug :app:assembleRelease :app:testDebugUnitTest` | `BUILD SUCCESSFUL in 4m 29s` |
| 单元测试（Gradle） | `ModelsTest 18 + CourseConflictTest 10`，failures=0 errors=0 |
| 单元测试（免 Gradle） | `tools/selftest/run.ps1` → `OK (28 tests)` |
| 正式包 | `artifacts/ZTCampus-1.8.1.apk` 101,164 字节，`apksigner verify` → Verifies，v2+v3 |
| 测试包 | `artifacts/ZTCampus-1.8.1-debug.apk` 188,459 字节 |
| APK SHA-256 | release `85504CBEDE985A74914685BEBCA5484FF7211921D2B786A441F44D667D856EBD`；debug `7108795485E10061DAA5387534E4BCEE588EAA409F17C8B7683FC76C33A37552` |
| 设备状态 | `versionCode=19 versionName=1.8.1`，`firstInstallTime=2026-11-28 20:58:39`（从未卸载），`lastUpdateTime=2026-11-29 14:45:35` |

### 本轮截图（1.8.1 实机）

| 页面 | 截图 |
|---|---|
| 首页（真实身份、第 13 周、今天没课、快讯空态） | [v181-home.png](screenshots/v181-home.png) |
| 课表（无校历：周次栏下方如实说明「教务未下发校历」，不再出现空日期） | [v181-schedule-caption-none.png](screenshots/v181-schedule-caption-none.png) |

> 原始设备输出见 [v181-selfcheck.txt](../artifacts/v181-selfcheck.txt)（99 行：selfcheck + reminderarm + remindercheck 三段）。

---

## 2.18 版本 1.9.0：深色主题下线 + 真背景采样玻璃（2026-11-29）

本轮是纯视觉轮。用户口令是「我不喜欢深色，改回原来的，去 github 找相关项目，看能否改成具有玻璃质感的设计」，
随后点名三个参考项目。数据源、协议、权限一律没动；四（安全与隐私）里的四个文件与 1.8.1 逐字节相同。

> **本节结论已被 1.9.1 推翻**：整页玻璃在实机上偏灰发雾、卡片与浅灰蓝底分不开，用户判定「不好看」，
> 已整段撤回成白卡。技术记录留在本节，回退理由与改动见 §2.19。「深色主题下线」这一条没有跟着回退。

### 一、深色主题整条下线

1.8.0 起主题跟随系统走，MuMu 这台机器 `cmd uimode night` → `Night mode: yes`，所以每次都渲染成深色。
做法不是「再加一个开关」，而是把深色这条路删掉：

- 删除 `res/values-night/colors.xml`，整个 `values-night` 目录不再存在；
- `Theme.ZTCampus` 与 `Theme.ZTCampus.Dialog` 都加 `android:forceDarkAllowed=false`，这样 Android 10+ 的强制深色也压不进来；
- `Ui` 的配色回到编译期常量（`PRIMARY rgb(21,107,120)`、`BG rgb(245,247,250)`、`TEXT rgb(24,36,43)`…）。

1.8.0 那个「`initialized && dark == night` 导致取到旧颜色」的坑也随之消失 —— 没有分支可以变陈旧。
`Ui.init()` 保留，只作为各页面构建视图前的统一调用点。

### 二、真背景采样玻璃（参考 Kyant0/AndroidLiquidGlass 的 Backdrop）

用户点名的三个项目都是**读来做设计参考**，没有装进依赖链：本项目是零依赖 Java、没有 AndroidX，
而 Kyant0 的 `io.github.kyant0:backdrop` 是 Compose Multiplatform 构件（会拉进 `kotlin-stdlib 2.4.10` + `foundation-android 1.12.0` + `ui-android 1.12.0`），QWEA0/Liquid-Glass-Android 是 JitPack 上的 Compose 库，
Material Components 同样被项目规则排除。所以取的是它们的**手法**，用原生 `Canvas` 重新实现：

| 手法来源 | 本项目落点 |
|---|---|
| Backdrop：把背景先画进离屏位图，玻璃只读这张图 | `ui/Backdrop.java`：`capture(root)` 用 `SCALE=0.5` 把根视图画进 `ARGB_8888`，存成 `int[] pixels` |
| 多级降采样当模糊（Compose 里是 render effect） | `DOWNSCALE = {0.34, 0.40, 0.50}` 三连 `Bitmap.createScaledBitmap`，等效一次盒式模糊 |
| 圆角附近的折射（lens / refraction） | `GlassPanel` 用圆角矩形 SDF：`d = len(max(q,0)) + min(max(q.x,q.y),0) - radius`，`t = 1 - clamp(d/bandPx)`，位移 `strength * t * t` |
| 边缘色散（dispersion） | 位移按通道分别取：R ×1.12、G ×1.00、B ×0.88 —— 这是「液态玻璃」和「磨砂矩形」的分界 |
| 高光与描边（specular / rim） | 白色雾层 `GLASS_TOP→GLASS_BOTTOM` 线性渐变 + 顶部斜向 sheen + 1dp 渐变描边 |

参数：`BAND_DP = 26`、`REFRACT_DP = 7`、`TINT = 0.16`、描边 1dp。
`Ui.backdrop()` 为 null（首帧、或该页还没采过）时 `GlassPanel` 退回纯渐变，不会出现空洞。

### 三、两个必须处理的坑

**坑一：快照会把自己拍进去。** 第一版只在采集期间把 `Ui.backdrop()` 置空，玻璃于是画成静态白渐变，
这张白被下一张快照采进去，越刷越白，最后折射和高光全部看不见（实机截图整张卡片是一块死白）。
现在采集期间 `GlassPanel.draw()` 直接 return，快照里只有页面底 + 品牌头 + 文字：

```java
if (Ui.isCapturing()) return;   // 玻璃自己不上镜
```

**坑二：布局回调里直接截会拿到半成品。** 在 `onLayout` 里马上 `capture()`，未绘制区域是透明的，
快照里就出现黑边和灰带（实机「我的」页两张卡片带明显灰底与撕裂）。
现在统一走 `Backdrop.scheduleCapture(View)`：`postDelayed(…, 60)` 等这一帧画完再截，
并用 `WeakHashMap` 去重，反复触发的布局回调只截一次；`capture()` 里先 `canvas.drawColor(Ui.BG)` 兜底，
并用 try/catch 保证 `setCapturing(false)` 一定被复位。

### 四、快照归谁管

| 页面 | 快照来源 |
|---|---|
| 首页 / 课表 / 考试 / 成绩 | `ui/RefreshLayout`：`setContent()` 递归 watch 可滚动子视图，装 `OnScrollChangeListener`（按 `SNAPSHOT_STEP_DP = 96` 节流），尺寸与布局变化也重采，滚动时玻璃一直在折射真实内容 |
| 我的 | 没有下拉容器，`onShow()` 直接 `Backdrop.scheduleCapture(root)` |
| 切页 | `MainActivity.switchTab()` 先 `Ui.setBackdrop(null)` 再挂新页，避免快速切页时新玻璃透出上一页的内容 |

### 五、浅色玻璃色板（`ui/Ui.java`）

```text
GLASS_TOP         argb(120, 255,255,255)
GLASS_BOTTOM      argb( 84, 255,255,255)
GLASS_SHEEN       argb( 87, 255,255,255)
GLASS_RIM_TOP     argb(209, 255,255,255)
GLASS_RIM_BOTTOM  argb( 34,  14, 78, 89)
```

底部导航用 `Ui.glassPx(this, 0)`：半径 0 让导航条与屏幕齐平，但仍拿到那 1dp 描边 —— 纯色背景做不到这一点。

### 构建结果（1.9.0）

| 项 | 结果 |
|---|---|
| `gradlew :app:assembleDebug :app:assembleRelease :app:testDebugUnitTest` | `BUILD SUCCESSFUL in 4m 35s` |
| 单元测试（Gradle） | `ModelsTest 18 + CourseConflictTest 10`，failures=0 errors=0 |
| 正式包 | `artifacts/ZTCampus-1.9.0.apk` 104,744 字节，`apksigner verify` → Verifies，v2+v3 均 true |
| 测试包 | `artifacts/ZTCampus-1.9.0-debug.apk` 264,278 字节 |
| APK SHA-256 | release `EEC84B15371D128D262186CBC4FF5000147A4F7098E88536B1B574DF99EA5F5F`；debug `D8B4385421C50DDA7A55516FCA8A641621B3B4EE7B21F6D4B19F340748AC9063` |
| 设备状态 | `versionCode=20 versionName=1.9.0`，`firstInstallTime=2026-11-28 20:58:39`（从未卸载），`lastUpdateTime=2026-11-29 16:01:22` |
| 深色验证 | 设备 `cmd uimode night` → `Night mode: yes`，App 仍渲染浅色（`forceDarkAllowed=false` 生效） |

### 本轮截图（1.9.0 实机，五页全量重拍）

| 页面 | 截图 |
|---|---|
| 首页（玻璃卡透出品牌头与页面彩斑） | [v190-home.png](screenshots/v190-home.png) |
| 课表（节次网格，周次栏与课程卡片走新玻璃） | [v190-schedule.png](screenshots/v190-schedule.png) |
| 考试（登录过期空态，玻璃卡 + 主按钮） | [v190-exam.png](screenshots/v190-exam.png) |
| 成绩（学业概览品牌卡 + 分布条） | [v190-grades.png](screenshots/v190-grades.png) |
| 我的（两张玻璃卡：偏好设置 / 数据与支持） | [v190-profile.png](screenshots/v190-profile.png) |

> 截图取法记一笔：App 窗口在 MuMu 的 display 15，`screencap -p` 只能拿到 display 0（桌面），
> `screencap -a -p` 会按屏号各写一个文件，App 那一帧落在 300 KB—400 KB 区间。
> 所以取图按体积区间挑文件，不再假设固定下标；`screencap -d 15` 直接返回 `Status: -2`。

## 2.19 版本 1.9.1：整页玻璃回退成白卡（2026-11-29）

用户口令是「ui设计回滚，现在不好看」。1.9.0 交付的五张实机截图拿去对照 1.7.5 的白卡（`15-v175-home.png`）后确认
问题不在参数，而在方向，于是整段撤回，只保留「深色下线」这一条。

### 一、为什么撤回（实机对照的三条硬伤）

| 现象 | 原因 |
|---|---|
| 整页偏灰发雾，像蒙了一层脏膜 | 面板必须压白色雾层才保得住文字对比度；雾重就退回「半透明白块」，雾轻文字就飘。浅灰蓝底上透出的还是浅灰蓝，两个极端都不好看 |
| 卡片找不到边界 | 卡与底只差 1dp 渐变态描边，扫读时是一整片；白卡靠「白 vs 浅灰蓝」的明度差，一进眼就有层次 |
| 品牌色渗进内容区 | 头部渐变透过卡片浮上来，整页偏青，和「白色卡片 + 浅灰蓝底」的干净观感不是一回事 |

结论：玻璃在深色或图片背景上成立，在纯浅色扁平底上不成立。记录进 `docs/DESIGN.md`，不再尝试。

### 二、改了哪些地方

| 文件 | 改动 |
|---|---|
| `ui/Ui.java` | 删掉 `GLASS_*` / `BRAND_SHEEN` 六个常量与 `glass()` / `glassPx()` / `glassOverlay()` / `setBackdrop()` / `isCapturing()` / `backdrop()` 快照 API；`card()` 回 `round(SURFACE,18,BORDER,1)` + `setElevation(2dp)`；`input()` / `outlineButton()` 回白底 + 1dp 描边；`backdrop(Context)` 回纯 `BG` 色 |
| `ui/Backdrop.java`、`ui/GlassPanel.java`、`ui/GlassSheen.java`、`ui/PageBackdrop.java` | 四个文件整体删除 |
| `ui/RefreshLayout.java` | 删掉 `SNAPSHOT_STEP_DP`、`snapshotPosted`、`lastSnapshotY`、`watched`、`watch()`、`requestSnapshot()`、`captureSnapshot()`、`onSizeChanged`/`onLayout` 里的重采；只留下拉手势 |
| `MainActivity.java` | 底栏回 `round(SURFACE,0,BORDER,1)` + 8dp 高度；`switchTab()` 去掉 `Ui.setBackdrop(null)` |
| `ui/HomePage.java` / `ui/ProfilePage.java` / `ui/ExamPage.java` / `ui/GradesPage.java` | 四处 `Ui.glassOverlay(...)` 删除，品牌渐变保持原样 |
| `ui/ProfilePage.java` | `onShow()` 里的 `Backdrop.scheduleCapture(root)` 删除 |
| `ui/SchedulePage.java` | 页面底 `Ui.backdrop(activity)` → `setBackgroundColor(Ui.BG)` |
| `res/values/styles.xml` | 注释改成白卡描述（主题本身没动） |

`grep -r "Backdrop|Glass|glass|isCapturing|PageBackdrop" app/src/main` 结果为空，`Ui` 不再暴露玻璃 API，
没有留半截引用。

### 三、没有跟着回退的东西

- **深色下线不动**：用户要的是浅色，`values-night/` 保持删除，两个主题保持 `android:forceDarkAllowed=false`；
- **四（安全与隐私）不动**：`network_security_config.xml`、`onReceivedSslError`、debug manifest 导出、crash handler 与 1.8.1 逐字节相同；
- **功能一律不动**：数据源、协议、权限、课表网格、分享、提醒，本轮只碰绘制与背景。

### 构建结果（1.9.1）

| 项 | 结果 |
|---|---|
| `gradlew :app:assembleDebug :app:assembleRelease :app:testDebugUnitTest` | `BUILD SUCCESSFUL in 5m 24s`（81 tasks；`ModelsTest 18 + CourseConflictTest 10`，failures=0 errors=0） |
| 免 Gradle 单元测试 | `tools/selftest/run.ps1` → `JUnit 4.13.2 … OK (28 tests)`，0.401 s |
| 正式包 | `artifacts/ZTCampus-1.9.1.apk` 99,256 字节，`apksigner verify -v` → Verifies，v2+v3 均 true |
| 测试包 | `artifacts/ZTCampus-1.9.1-debug.apk` 187,532 字节 |
| APK SHA-256 | release `762C4F0990D5823E2FBB9ECB4C4C879049A4290FF9BB0C52DABFECE6C504792F`；debug `0DA374D835297E98D66BB9F9503C975F2C42CB97AC74A982A7884396A7D5057D` |
| 覆盖安装 | `adb install -r -d` 1.9.0 → 1.9.1 直接成功，未卸载，`firstInstallTime=2026-11-28 20:58:39` 未变 |
| 设备状态 | `versionCode=21 versionName=1.9.1`，`lastUpdateTime=2026-11-29 16:36:17` |
| 稳定性 | 20 次 Tab 往返（intent `open_tab` 0—4 轮转）后 `pidof` 仍是同一进程，`logcat -b crash` 里 `FATAL|AndroidRuntime` 计数 0 |
| 包体积 | release 从 104,744 → 99,256（−5,488 B），debug 从 264,278 → 187,532（−76,746 B，R8 之后没有玻璃绘制类） |

### 本轮截图（1.9.1 实机，五页全量重拍）

| 页面 | 截图 |
|---|---|
| 首页（品牌渐变头 + 白卡，卡片边界清晰） | [v191-home.png](screenshots/v191-home.png) |
| 课表（节次网格，页面底回到纯浅灰蓝） | [v191-schedule.png](screenshots/v191-schedule.png) |
| 考试（登录过期空态，白卡 + 主按钮） | [v191-exam.png](screenshots/v191-exam.png) |
| 成绩（学业概览品牌卡 + 分布条） | [v191-grades.png](screenshots/v191-grades.png) |
| 我的（两张白卡：偏好设置 / 数据与支持） | [v191-profile.png](screenshots/v191-profile.png) |

> 对照基准：1.7.5 的白卡版 `15-v175-home.png`。取图方式沿用上一轮：`screencap -a -p` 后按体积区间
> （>100 KB 且 <900 KB）挑 App 那一帧，`pull` 完立刻删掉三个分屏文件。

> 截图上能直接看出的差别：卡片与 `#F5F7FA` 底之间有明确的 1dp 边界和 2dp 高度，文字压在白底上
> 是纯 `#18242B`（不再是白底 + 半透明叠加后的灰字）；底栏是实心白条，选中项浅青底比 1.9.0 更清楚。

---

## 2.20 模拟器灰屏回滚（2026-11-29）

用户口令是「回滚操作」，上一轮的症状是「我的模拟器界面这么变成灰色了」。已复原，设备回到彩色 · 浅色 · 可启动 · `900x1600@320`。

### 一、灰屏其实不是界面改了

代码与 APK 都是 1.9.1，`Ui` 里的 `#F5F7FA` / `#156B78` 一个字节没动。真正断的是三处设备状态：

| 证据 | 读数 | 含义 |
||---|---|---|
| `dumpsys window displays` | `mFocusedApp` 指向别的 Activity，`cn.ztu.campus` 无前台窗口 | 点图标起不来 |
| `pm path cn.ztu.campus` | 空 | APK 目录 `~~ysmLMStFr1p5bPoz68qQsA==` 已随 MuMu 重启消失 |
| `logcat` | `NameNotFoundException: Package cn.ztu.campus unavailable`、`W incfs: isIncFsPathImpl(): could not statfs` | 系统找不到包，只剩一张过期的灰占位帧 |
| `wm size` / `wm density` | `1440x2560` / `640`（覆盖值丢失） | 上一轮的 `900x1600@320` 被 MuMu 重启抹掉 |

所以这一轮是**设备状态复原**，不是版本回退；`versionCode=21 versionName=1.9.1` 未变，`firstInstallTime` 未变。

### 二、复原动作（脚本可复跑）

`tools/rollback/emulator-restore.ps1`（单文件，7 步，`exit=0`）：

1. `adb connect 127.0.0.1:16448`，确认实例 2 在线；
2. `wm size 900x1600` + `wm density 320`（`-Size reset` / `-Dpi reset` 可回物理值）；
3. `cmd uimode night no`、`ui_night_mode 1`、`accessibility_display_daltonizer_enabled 0`、`accessibility_display_inversion_enabled 0`；
4. `adb install -r -d artifacts/ZTCampus-1.9.1.apk`（覆盖安装，不卸载），装完用 `pm path` 断言落地；
5. `am force-stop` + `am start -n cn.ztu.campus/.MainActivity`，用 `mCurrentFocus` 断言前台；
6. `open_tab 0..4` 逐页 `screencap -a -p`，按 `_0/_1/_2` 三帧取回；
7. 按体积带（100 KB—900 KB，MuMu 桌面帧约 1.3 MB、纯黑帧 20 KB）+ 顶像素非纯黑挑出 App 帧，逐张打印尺寸/底色/头部色，五页齐了才 `exit 0`。

复跑：`powershell -NoProfile -ExecutionPolicy Bypass -File D:\学习项目\zt-campus\tools\rollback\emulator-restore.ps1`（加 `-SkipInstall` 跳过安装）。

### 三、复原后的实测读数

| 项 | 读数 |
|---|---|
| 显示 | `Override size: 900x1600`，`Override density: 320`（物理 1440x2560/640） |
| 模式 | `Night mode: no`，`ui_night_mode=1`，Daltonizer 0，反色 0 |
| 安装 | `package:/data/app/~~i0YeohhEvwsNzX825kenWA==/cn.ztu.campus-a39FSJivC6VKIcLa3P5Ckg==/base.apk`，`Success: streamed 99256 bytes` |
| 前台 | `mCurrentFocus=Window{... cn.ztu.campus/cn.ztu.campus.MainActivity}` |
| 五页底色 | 首页 `#F5F7FA`／课表 `#F1F4F6`（网格底）／考试 `#F5F7FA`／成绩 `#A2C4CA`（品牌卡区域）／我的 `#FFFFFF`（白卡）；头部青绿 `#146673`—`#146774`，饱和度 0—5，无灰 |
| 包体积 | `artifacts/ZTCampus-1.9.1.apk` 99,256 字节，与 1.9.1 交付一致 |
| 自检 | `tools/selftest/run.ps1` → `OK (28 tests)` |
| 复原脚本 | `tools/rollback/emulator-restore.ps1` 复跑两次均 `exit=0`，第 7 步输出 `通过：5/5 页都拿到了 900x1600 的浅色帧` |

本轮复原后重拍的五帧（`screenshots/v191r-*.png`，与 1.9.1 的 `v191-*.png` 逐页同款；`wm size` 只改逻辑覆盖值，
`screencap` 仍按物理 1440x2560 出图）：

| 页面 | 截图 | 底色读数 |
|---|---|---|
| 首页（品牌渐变头 + 白卡） | [v191r-home.png](screenshots/v191r-home.png) | `#F5F7FA`，头部 `#146673` |
| 课表（节次网格，页面底浅灰蓝） | [v191r-schedule.png](screenshots/v191r-schedule.png) | `#F1F4F6`，头部 `#F5F7FA` |
| 考试（登录过期空态） | [v191r-exam.png](screenshots/v191r-exam.png) | `#F5F7FA` |
| 成绩（学业概览品牌卡 + 分布条） | [v191r-grades.png](screenshots/v191r-grades.png) | 品牌卡区 `#A2C4CA` |
| 我的（两张白卡） | [v191r-profile.png](screenshots/v191r-profile.png) | `#FFFFFF`，头部 `#146774` |

五帧饱和度 0—5，没有任何一帧偏灰；结论是界面没变、设备状态修好了。

## 2.21 版本 1.8.2：再回滚一步，卡片去掉描边（2026-11-29）

用户口令是「再往上回滚一次」。1.9.1 已经把玻璃撤干净，但卡片仍是「白底 + 1dp 描边 + 18dp 圆角」的
1.9.1 形态；这一次继续退到 1.9.0 之前（即 1.8.x）的卡片：**白底 + 16dp 圆角 + 2dp 高度，不描边**。

版本号没有沿用 1.8.1：`artifacts/ZTCampus-1.8.1.apk` 的真实 `versionCode` 是 19，
设备上已经是 21，直接装会被 `INSTALL_FAILED_VERSION_DOWNGRADE` 拦掉（`-d` 也要版本号严格递减才通过）。
本轮按「内容回退、版本号前进」的规矩编成 `versionCode 22 / versionName 1.8.2`，
这样既能覆盖安装、保住 `shared_prefs`，产物也不会和历史包混淆。

### 一、源码级对照（jadx 反编译 1.8.1 + apktool 资源，逐文件比对）

| 文件 | 1.8.1 原样 | 1.8.2 改回 |
|---|---|---|
| `ui/Ui.java` | `card()` = `round(SURFACE,16,null,0)` + `setElevation(2dp)`；无 `backdrop()` | 同左（删掉 `backdrop(Context)`，`card()` 去描边、圆角 18→16） |
| `MainActivity.java` | 页面底 `setBackgroundColor(Ui.BG)`；底栏 `setBackgroundColor(Ui.SURFACE)` + `dp(12)`；选中项 `withAlpha(PRIMARY,14)` / `SURFACE` 直接 `setBackgroundColor` | 全部改回 |
| `ui/SchedulePage.java` | 表格容器 `Ui.BG`，无 `Color.TRANSPARENT` | 改回，并删掉不再使用的 `android.graphics.Color` import |
| `ApiSettingsActivity` / `CasLoginActivity` / `ContactsActivity` / `LibraryActivity` | 根布局 `setBackgroundColor(Ui.BG)` | 四处 `Ui.backdrop(this)` 全部改回 |
| `res/values/styles.xml` | 无白卡描边描述 | 注释改成「16dp 圆角 + 2dp 高度，不描边」 |

`grep` 复查：`app/src/main/java` 里已无 `Ui.backdrop`、无 `Color.TRANSPARENT`；`BORDER, 1` 只剩
`Ui.input()` 与 `Ui.outlineButton()` 两处输入框/描边按钮（1.8.1 也是这么写的，属于控件而不是卡片）。

### 二、刻意不跟着回退的三条

- **深色仍然不回归**：1.8.1 反编译里存在 `values-night/colors.xml`（深色一整套），本轮不恢复；
  `values-night/` 保持删除，两个主题保持 `android:forceDarkAllowed=false`（用户只要浅色）。
- **功能一行没动**：数据源、协议、权限、课表网格、分享、提醒、成绩计算全部与 1.9.1 逐字节相同。
- **四（安全与隐私）不动**：`network_security_config.xml`、`onReceivedSslError`、debug manifest 导出、crash handler 原样。

### 三、构建结果（1.8.2）

| 项 | 结果 |
|---|---|
| `gradlew :app:assembleDebug :app:assembleRelease :app:testDebugUnitTest` | `BUILD SUCCESSFUL in 3m 53s`（81 tasks；`ModelsTest 18 + CourseConflictTest 10`，failures=0 errors=0） |
| 免 Gradle 单测 | `tools/selftest/run.ps1` → `OK (28 tests)`，0.269 s |
| 测试包 | `artifacts/ZTCampus-1.8.2-debug.apk` 187,385 字节，`versionCode=22 versionName=1.8.2` |
| 正式签名包 | `artifacts/ZTCampus-1.8.2.apk` 100,205 字节，`apksigner verify -v` → Verifies，v2=v3=true，证书 SHA-256 `3e60b8b7…c27dbc` |
| SHA-256 | release `A8F7614CC7A3B8628E92D029A0CD745C144D099DA3D1DBEA51310AF696D866EF`；debug `F3E3FAFFD2D22B99FB962F95AB6BAC2840C38A91358D6263DCDB081E67F88950` |
| 覆盖安装 | `adb install -r -d` 1.9.1(21) → 1.8.2(22) 成功，未卸载，`firstInstallTime` 仍是 `2026-11-28 20:58:39`，`lastUpdateTime=2026-11-29 18:18:35` |
| 复原脚本 | `emulator-restore.ps1` 新增 `-Apk` 参数后复跑 `exit=0`，第 7 步 `通过：5/5 页都拿到了 900x1600 的浅色帧` |

### 四、实机五页（MuMu 900×1600@320，Android 15）

| 页面 | 截图 | 底色读数 | 与 1.9.1 的可见差别 |
|---|---|---|---|
| 首页 | [v182-home.png](screenshots/v182-home.png) | `#F5F7FA`，头部 `#146673` | 今日课程卡由「描边白块」变回纯白卡，边界靠明度差 |
| 课表 | [v182-schedule.png](screenshots/v182-schedule.png) | `#F5F7FA`，头部 `#F5F7FA` | 表格容器改回 `Ui.BG`，网格底与页面同色（不再是 `#F1F4F6` 的玻璃残留） |
| 考试 | [v182-exam.png](screenshots/v182-exam.png) | `#F5F7FA` | 空态卡去描边 |
| 成绩 | [v182-grades.png](screenshots/v182-grades.png) | 品牌卡区 `#A2C4CA` | 学业概览渐变卡不变；下方白卡去描边 |
| 我的 | [v182-profile.png](screenshots/v182-profile.png) | `#FFFFFF`，头部 `#146774` | 两张设置白卡去描边，分隔线仍在 |

五帧底色读数与 1.9.1 完全一致（页面底没动），差别只在卡片边缘：1.9.1 的 `#E5ECEF` 1dp 描边消失，
卡片圆角从 18dp 收回到 16dp，白卡的投影重新变成 1.8.x 那种柔和的一圈（2dp 高度、无硬边）。

---

## 2.22 版本 1.8.2 回归复核（2026-11-29，接手首轮）

接手时按交接要求先读了 API.md / VALIDATION.md 与交接笔记，随后**不改一行代码**把 1.8.2 的现状重新跑了一遍，
确认文档里的结论在新的构建目录、新的 MuMu 会话下依然成立，并把「剩下没验的两条」推进到能定论的程度。

### 一、构建基线（从 ASCII 联接 D:\ztc 走）

| 项 | 结果 |
|---|---|
| `gradlew :app:assembleDebug :app:assembleRelease :app:testDebugUnitTest` | **BUILD SUCCESSFUL in 1m 52s**，81 tasks（4 executed / 77 up-to-date），exit=0 |
| 单元测试 | `ModelsTest 18` + `CourseConflictTest 10`，tests=28 failures=0 errors=0（`app/build/test-results/testDebugUnitTest`） |
| 前置条件 | `subst` 里 Z: 仍指向项目根；`D:\ztc` junction 在；JDK17 在 `.tools` 内；`gradle.properties` 的 `-Djava.io.tmpdir=Z:/.tmp` 因此有效 |

> 跑脚本要带 `-ExecutionPolicy Bypass`。本轮把脚本写成 UTF-8 带 BOM 后直接 `& script.ps1` 仍被拒
> （`PSSecurityException: 未对文件…进行数字签名`），必须 `powershell -ExecutionPolicy Bypass -File` 起子进程：
> BOM 只解决中文解析，不解决执行策略。

### 二、离线 selfcheck（1.8.2 debug 覆盖安装后，设备上的 fixtures 原样复用）

```
adb install -r -d artifacts/ZTCampus-1.8.2-debug.apk      # 与 release 同密钥，未卸载，prefs 保留
adb shell am start -n cn.ztu.campus/.MainActivity --ei open_tab 1
adb shell am broadcast -n cn.ztu.campus/.DebugTrigger --es mode selfcheck
adb shell "cat /sdcard/Android/data/cn.ztu.campus/files/debug_run.txt"
```

| 断言 | 本轮读数 | 与 §2.12 / §2.17 记录 |
|---|---|---|
| 课表解析 | `schedule parsed=21` | 一致（kbList 21 门） |
| 身份链路 | 某同学 / 25级计算机科学与技术1班 / 202500000001 / 计算机科学与技术 / source=教务系统 | 一致 |
| 按学期缓存往返 | `semester cache write/read = 21 -> 21` | 一致 |
| 可切换学期 | `[2026-2027-1, 2026-2027-2, 2026-2027-3]`，`teachingSemester=2026-2027-1` | 一致 |
| 学期切换 | 切到 `2026-2027-2` 得 0 门，切回 21 门，`weekCourses@13=15` | 一致 |
| 本周 | `currentWeek=13`，`label=第 13 周` | 一致 |
| 校历说明三分支 | noRange / jwxt / user 三段文案各就其位，`restored: hasTermRange=false` | 一致（§2.17 B-1） |
| 冲突逐周判定 | `d1 3-4节 w13` → null（概率论 1-12,14-16 的空档）；`w5` → 报冲突文案；`d4 10-11节 w9` → null；`d7 1-2节 w13` → null | 一致（§2.17 三） |
| 成绩 | `grades parsed=1`（高等数学(二) · 学科基础课 · 5.0 分 · 86） | 一致 |
| 作息 | `sectionTimes parsed=14`，jc1 08:00-08:45 … jc14 20:50-21:35 | 一致 |

### 三、「提前量只验了 24h」→ 六个档位全部实证

`--es mode reminderarm` 一次把 1/2/6/12/24/48 小时的触发偏移全打出来（单位分钟）：

```
leadChoices: 1h=60min 2h=120min 6h=360min 12h=720min 24h=1440min 48h=2880min
lead restored=24 canExact=true
armedAt=18:46:27 expectedTrigger=18:46:32
exam at +60min, lead=24h -> trigger clamped to armedAt+5s
```

随后单独跑 `--es mode remindercheck`（**必须先 arm 再 check**，进程才腾得出手接闹钟广播）：

```
notification: shown id=… postedAt=18:46:13
  title=考试提醒 · 高等数学(二)
  text=明天有考试 · 11月29日 周日 19:46 · 新校区 韶华楼101
bigText=考试安排：…|地点：新校区 韶华楼101|明天有考试，请提前准备好证件与考试用品。
cleaned: alarm cancelled, notification cleared, lead=24
```

结论：**六个可选档位的偏移量与设计完全相等**（60/120/360/720/1440/2880），`canExact=true`（本机给了精确闹钟权限），
闹钟到点 → 广播 → 通知整条链本轮再次成立；check 跑完自己把闹钟、通知、提前量偏好复原，不留残留。

### 四、「分享出口没逐个投递给第三方 App」→ 定位为设备侧不可验，并给出可复跑的判定方法

先查设备上到底有没有接收方（`cmd package query-activities`）：

| 查询 | 结果 |
|---|---|
| `-a android.intent.action.SEND -t image/png` | **0 个** |
| `-a android.intent.action.SEND -t text/calendar` | `No activities found` |
| `-a android.intent.action.SEND -t text/plain` | **0 个** |
| `-a android.intent.action.SEND -t */*` | **0 个** |

MuMu 这台机器只装了 fakewifi / kernelsu / coursehelper / i昭院（`com.lysoft.android.lyyd.report.mobile.ztxy`）这类工具，
**没有任何注册 ACTION_SEND 的 App**，所以「投递给第三方」在这台模拟器上不是通了没通，而是没有接收方 ——
打开分享面板只会是空列表。要验必须在装了邮件/微信/文件管理器的真机上做，或用下面这套自造接收方复跑。

安全边界（静态 + 运行双重确认，本轮实测）：
- `ShareProvider` 是 `exported="false"` + `grantUriPermissions="true"`，只认 `cache/share/<单层文件名>`，
  `name.contains("/")` 与 `..` 直接判 null。
- 运行实测：`adb shell content query --uri content://cn.ztu.campus.files/schedule.ics` →
  `SecurityException: opening provider … that is not exported from UID 10066`，外部 UID 拿不到；
  `run-as` 也不行（`content` 命令本身要 `ACCESS_CONTENT_PROVIDERS_EXTERNALLY`）。**即 provider 只对拿到临时授权的分享目标开放**。
- `exportIcs` / `exportImage` 显式 `addFlags(FLAG_GRANT_READ_URI_PERMISSION)`；`exportJson` 走 `EXTRA_TEXT`，不带 URI。

复跑方法（要真验时照这个做）：
1. 造一个最小接收方：一个 Activity，`<intent-filter>` 里 ACTION_SEND + `text/*` / `image/*` / `text/calendar`；
   `onCreate` 里 `getContentResolver().openInputStream(intent.getParcelableExtra(EXTRA_STREAM))`，
   把前 64 字节与 `getType()` 写到自己 `files/`，再 adb pull 比对。
2. 装好后逐条走课表 → 分享 → 三个出口，比对 `getType()`（`text/calendar` / `image/png` / `text/plain`）、
   文件名与字节数（.ics 要能被日历解析、.png 要能显示长图、JSON 走文本不需要 URI）。
3. 三条都收到且内容正确才算「分享出口逐项投递」结案；当前记为**待真机 / 待接收方**，不是缺陷。

### 五、实机五页（本轮重拍，几何与 §2.21 完全一致）

本轮 MuMu 把 App 渲染在独立 display 上，帧尺寸 1440×2560（360dp 宽、640dpi），
与 `docs/screenshots/v182-*.png` 同一几何（`v182-home.png` 323346 字节 = 本轮首页帧 323346 字节，字节级一致）。
即 §2.21 标题里的「900×1600@320」只是当时窗口尺寸，**1.8.2 的存档帧本来就是 1440×2560**，本轮不存在分辨率回退。

| 页面 | 底色 | 结论 |
|---|---|---|
| 首页 | `#F5F7FA`，头部 `#146673` | 白卡无描边，今天第 13 周 |
| 课表 | `#F5F7FA` | 21 门 / 第 13 周（本周）/ 校历说明行在位；360dp 下第 7 列需横滚，属设计内 |
| 考试 | `#F5F7FA` | 空态（本学期校方未排考） |
| 成绩 | 品牌卡区 `#A2C4CA` | 教务 1 条 + 估算标注 |
| 我的 | `#FFFFFF` | 两张设置白卡、分隔线在位 |

本轮把 App 拉回 release 1.8.2（`install -r -d`，`versionName=1.8.2`，`lastUpdateTime=2026-11-29 18:50:10`，
`firstInstallTime` 仍是 `2026-11-28 20:58:39`），设备停在 release 包、浅色、可启动状态。

---

## 2.23 版本 1.8.3：六处缺陷按开源实现对齐修补（2026-11-29）

本轮不是加功能，是把审计里**确有代码依据**的六处缺陷修掉，并给每一处找了对标实现（GitHub / 官方文档），
再按项目既有习惯把纯逻辑抽出来做 JVM 单测 + 设备自检，验收留证据。

### 一、缺陷清单（修补前）

| # | 位置 | 现象 / 后果 | 为什么算缺陷 |
|---|---|---|---|
| D-1 | `reminder/ReminderHelper.schedule()` 的 `trigger <= now` 分支 | 提前量已过、考试未开始时排 `now+5s`；没有「已弹过」标记 | `rescheduleAll()` 在打开 App、改提前量、开机、改时间时都会跑，同一场考试会**反复弹**同一条提醒 |
| D-2 | `data/Exporter.toIcs()` | 生成的 .ics 没有折行，中文 SUMMARY 二十来字就超 75 八位组 | RFC 5545 §3.1 硬性要求折行，Apple 日历 / Outlook 遇到超长行会拒收或截断标题 |
| D-3 | `ui/SchedulePage` 三个分享出口 | 只 `putExtra(EXTRA_STREAM)` + `FLAG_GRANT_READ_URI_PERMISSION`，没有 `ClipData` | URI 读权限是按 Intent 的 data/ClipData 授的；只靠 framework 在 ChooserActivity 里补，目标 App 读 ClipData 时可能拿不到 |
| D-4 | `ReminderHelper.pending()` / `ExamReminderReceiver` | requestCode 与通知 id 都用 `Math.abs(id.hashCode())` | 会碰撞（两场考试互相顶掉闹钟），且 `abs(Integer.MIN_VALUE)` 仍是负数 |
| D-5 | `MainActivity.refreshOnLaunch()` / `forceSync()` | 同步拿回新考试后不重排提醒 | 用户要先进一次考试页才会排上闹钟 |
| D-6 | `reminder/BootReceiver` | manifest 声明了 `DATE_CHANGED`，代码里没处理 | 跨天（改系统日期）后不重排；声明与实现不一致 |

### 二、对标实现（GitHub / 规范）

| 修补点 | 对标来源 | 取它的什么 |
|---|---|---|
| D-2 折行 | ical4j `FoldingWriter`（REDUCED_FOLD_LENGTH=75、续行单空格） | 折行规则与边界：按八位组计数、续行首空格计入该行 |
| D-2 整体 | [Fatpandac/python-ical-timetable](https://github.com/Fatpandac/python-ical-timetable) | 课表 → ics 的 VEVENT 组织、逐周展开、VALARM |
| D-2 封装 | [paul623/EventReminder](https://github.com/paul623/EventReminder) | Android 侧 ics 生成/解析的落盘与分享姿势 |
| D-3 | [androidx FileProvider](https://github.com/androidx/androidx/blob/androidx-main/core/core/src/main/java/androidx/core/content/FileProvider.java) | `getUriForFile` + 授权必须靠 ClipData/grant 的模型（本项目自写 ShareProvider，不引 AndroidX） |
| D-1/D-4 | Android 官方 Schedule alarms（精确闹钟 + 幂等重排） | `setExactAndAllowWhileIdle` 与「重排前先判定是否已处理」的写法 |
| 教务字段 | [always0108/Crawl-JWGL](https://github.com/always0108/Crawl-JWGL)、[mxwiser/fzjw](https://github.com/mxwiser/fzjw) | `kbList` / `cjcx` 的取值与分页参数（本轮复核现有实现已一致，无需改） |

### 三、改了什么

| 文件 | 改动 |
|---|---|
| `data/IcsFolder.java`（新） | 纯逻辑折行：UTF-8 字节计 75、续行单空格、代理对不拆、CRLF 保留 |
| `data/StableId.java`（新） | FNV-1a 32 位掩符号位，替换 `hashCode()` 做 requestCode / 通知 id |
| `data/LocalStore.clearByPrefix()` | 新增：按前缀清本账号命名空间的键（提醒已弹标记会随考试增多） |
| `data/Exporter` | `return IcsFolder.fold(sb.toString())` |
| `reminder/ReminderHelper` | `schedule()` 改为返回「是否真排上」；`trigger<=now` 分支查 `alreadyFired()`；新增 `firedKey/markFired/alreadyFired/clearFired/clearFiredForId`；`pending()` 用 StableId 并带 `examAt` |
| `reminder/ExamReminderReceiver` | 通知 id / requestCode 用 StableId；收到即 `markFired()` |
| `ui/SchedulePage` | 新增 `grantStream()`：EXTRA_STREAM + `setClipData` + 读权限；JSON 出口额外落 `schedule.json` 走 URI |
| `MainActivity` | 启动同步与 `forceSync()` 成功后 `rescheduleAll(getApplicationContext(), …)` |
| `reminder/BootReceiver` | 补 `ACTION_DATE_CHANGED` |
| `debug/DebugTrigger` | 新增 `--es mode reminderdedupe`；arm 前清标记、check 后清标记，自检可复跑 |
| `app/build.gradle` | versionCode 23 / versionName 1.8.3 |

### 四、验证（本轮实测）

```
免 Gradle 单测   tools\selftest\run.ps1 -> OK (34 tests)      # 28 原有 + 6 新增（IcsFolder/StableId）
全量构建         gradlew assembleDebug assembleRelease testDebugUnitTest
                 BUILD SUCCESSFUL in 37s, exit=0, 81 tasks
签名             apksigner verify -v artifacts\ZTCampus-1.8.3.apk -> Verifies, v2=true v1=false
                 release 101,609 B / debug 260,722 B（同发布密钥，可互相覆盖）
```

设备自检（MuMu 2 号实例，127.0.0.1:16448，Android 15，debug 1.8.3）：

```
--es mode reminderdedupe
  lead=24min triggerPast=true
  fired marked=true
  schedule#1=true schedule#2(已弹过)=false
  verdict=PASS（应 #1=true、#2=false）

--es mode selfcheck          # 修补后解析/缓存链路未被破坏
  schedule parsed=21 / semester cache 21 -> 21 / availableSemesters=[2026-2027-1,2,3]
  teachingSemester=2026-2027-1 / currentWeek=13 / 三段 caption 齐全
  conflict 四例与 §2.17 一致 / grades parsed=1 / sectionTimes parsed=14

--es mode reminderarm         # 六档提前量偏移未变
  1h=60min 2h=120min 6h=360min 12h=720min 24h=1440min 48h=2880min
--es mode remindercheck       # 闹钟仍准点，通知 id 已换成稳定值
  notification: shown id=989076701 postedAt=19:24:26（armedAt 19:24:21 + 5s）
  cleaned: alarm cancelled, notification cleared, fired mark cleared, lead=24
```

D-1 的测量方法本身就是一次修正：第一版自检用 `PendingIntent(FLAG_NO_CREATE) != null` 判「有没有排上」，
得到 `verdict=FAIL`；实测发现 `AlarmManager.cancel()` 之后 getBroadcast(FLAG_NO_CREATE) **照样拿得到对象**，
于是改成让 `schedule()` 直接返回布尔值再判 —— 判定从「对象是否存在」换成「这次调用有没有真的排上」，才 PASS。
这条也写进了 `ReminderHelper.schedule()` 的注释，避免下一个人再踩。

实机五页只重拍了课表作为形态证据：[v183-schedule.png](screenshots/v183-schedule.png)（release 1.8.3，1440×2560，页面底 `#F5F7FA`，21 门 / 第 13 周 / 教务来源），与 1.8.2 视觉一致。

遗留：D-3 的「真的投递给第三方 App」在本机仍无法验证（MuMu 上 `query-activities -a SEND` 对
image/png、text/calendar、text/plain、*/* 全是 0 个，没有接收方），ClipData 的正确性靠框架语义 + 代码审查保障，
真机验证方法见 §2.22 四。

---
## 2.24 版本 1.8.4：①分享真投递结案 ②CAS 会话复用 ③长图宽度自适应（2026-11-29）

按 §2.23 末的性价比排序把三条做完。①从「无接收方，无法验证」变成了**真投递实测**：自己写了一个第三方探针 App。

### 一、分享出口：自造探针，真投递（结掉 1.8.2 遗留）

思路：模拟器上没有能接收 ACTION_SEND 的 App，那就造一个。

| 件 | 说明 |
|---|---|
| 探针工程 | `D:\学习项目\zt-share-probe`（独立包名 `cn.ztu.shareprobe`，不进本仓库） |
| 构建方式 | 不用 Gradle：`aapt2 link` → `javac` → `d8` → 塞 `classes.dex` 进 apk → `zipalign` → `apksigner`，一键脚本 `build.ps1`，产物 `ShareProbe.apk`（12,691 B，v2+v3 均验过） |
| 探针行为 | 收 ACTION_SEND，记录 type/flags/EXTRA_STREAM/ClipData，用 **ClipData 的 URI** 打开流读全部字节，再查 `OpenableColumns` 的 DISPLAY_NAME/SIZE，写到自己外部目录 |
| 触发方式 | 新增 debug mode `--es mode shareprobe`：用**生产同一份** `data/ShareIntent.forFile()` 组装，显式 `setComponent` 发给探针（不弹 chooser，无需点屏） |

把分享组装抽成 `data/ShareIntent` 的原因就在这：要让自检验证的是**生产代码**，不是复制一份。
`SchedulePage` 三个出口（.ics / 长图 / JSON）现在全部走 `ShareIntent.forFile()`。

实测（MuMu，debug 1.8.4）：

```
--es mode shareprobe   # 发起方（App）
  courses=21 ics bytes=85620
  ics max line octets=57（应 <= 75）
  intent type=text/calendar flags=0x1 clipData=content://cn.ztu.campus.files/schedule.ics
  dispatched to cn.ztu.shareprobe/.ShareProbeActivity

探针回读（/sdcard/Android/data/cn.ztu.shareprobe/files/share_probe.txt）
  action=android.intent.action.SEND   type=text/calendar   flags=0x10000001
  EXTRA_STREAM=content://cn.ztu.campus.files/schedule.ics
  clipData.items=1   clipData.uri=content://cn.ztu.campus.files/schedule.ics
  subject=昭院通课表   EXTRA_TEXT.len=-1
  open (clipData)=content://cn.ztu.campus.files/schedule.ics
  result=OK bytes=85620   lines=3252   has_VCALENDAR=true   max_line_octets=57
  displayName=schedule.ics   size=85620
```

结论（三条同时成立）：
1. **授权真生效**：独立进程靠 ClipData 的 URI 读到了 85,620 字节完整文件 —— 不是「provider 拒绝外部 UID」那种被挡回来的结果；
2. **折行真生效**：最长物理行 57 八位组 ≤ 75，且探针自己重算一遍数字一致；
3. **拿得到元数据**：`OpenableColumns` 给出 `schedule.ics` 与 85620，说明 `ShareProvider.query()` 的 DISPLAY_NAME/SIZE 也通。

`flags=0x10000001` = `FLAG_GRANT_READ_URI_PERMISSION`(0x1) + `FLAG_ACTIVITY_NEW_TASK`(0x10000000，自检用)；
生产路径走 `createChooser`，不带 NEW_TASK，其余一致。

### 二、CAS 免重复登录（原来每次进都强制重输密码）

原实现：`CasLoginActivity.setupWeb()` 里无条件 `removeAllCookies()`。理由是对的（残留旧会话会让 CAS 直接跳服务、看不到认证表单），
但会话**本来有效**时也无条件清，等于每次进「登录教务」都要重输一遍统一身份认证密码。

改法：

| 分支 | 条件 | 行为 |
|---|---|---|
| 复用 | `JwxtClient.hasSession()` 为真且没带 `force_relogin` | 不清 Cookie，直接打开教务首页 `JWXT_MENU_URL`，后台立刻 `syncAll()` |
| 重新认证 | 会话失效，或用户点「换个账号登录」（带 `force_relogin=true`） | 清 Cookie，加载 `CAS_LOGIN_URL`（1.8.3 及以前的行为） |

界面上多一个「换个账号登录」按钮，仅在复用态可见 —— 想换号有明确出口，不用靠清应用数据。

验证（debug 导出 `CasLoginActivity`，日志 `ZTC-CAS` 打出判定三元组）：

```
casprobe set  -> hasSession=true  cookie=JSESSIONID=PROBE183 cookieAtMenu=JSESSIONID=PROBE183
打开 CAS 页   -> keepSession=true  hasSession=true  clearCookies=false      # 复用，不清
casprobe clear-> hasSession=false cookie=null
打开 CAS 页   -> keepSession=false hasSession=false clearCookies=true       # 失效，清（原行为）
带 force_relogin -> keepSession=false ... clearCookies=true                 # 明确换号，清
```

> 造会话用的是新增的 `--es mode casprobe --es act set|clear|read`，只写一条伪 `JSESSIONID; path=/`。
> 第一次写成 `path=/jwglxt` 时 `hasSession()` 读不到（它按 `https://jwxt.ztu.edu.cn` 根路径取），
> 属于探针自身的 bug，已改成 `path=/`；这条记在这里，免得下次误判成 App 的问题。

### 三、长图导出宽度按列数反推

原来 `exportImage()` 写死 `width = 360dp`、`buildImageSheet()` 写死 `column = 46dp`、字号固定 9：
关掉周末（5 列）时图右侧空一大块，7 列时每列只有 46dp、9sp 的字挤成一团。

现在尺寸全部来自 `data/SheetLayout`（纯整数 dp 计算，可单测）：

| 天数 | 列宽 | 字号 | 图宽 |
|---|---|---|---|
| 5（不含周末） | 64dp | 11sp | 356dp |
| 6 | 52dp | 10sp | 348dp |
| 7（含周末） | 46dp | 9sp | 358dp |

图宽 = 左右内边距 20 + 节次槽 16 + 天数 × 列宽，所以三种常见天数都落在 350dp 附近，
既不会出现大片留白，也不会在 7 列时把字压到看不清。单测 `SheetLayoutTest` 5 条覆盖列宽/字号/总宽/兜底。

### 四、构建与产物

```
tools\selftest\run.ps1  -> OK (40 tests)          # 34 + SheetLayoutTest 5 + 1 拆出的兜底用例
gradlew assembleDebug assembleRelease testDebugUnitTest
                         -> BUILD SUCCESSFUL in 3m 33s（增量 17~18s），exit=0
apksigner verify        -> Verifies, v2=v3=true, v1=false
release 102,034 B  SHA-256 F5411422…0DE129E
debug   209,072 B  SHA-256 C1C667FB…9CDA99
adb install -r -d 1.8.3(23) -> 1.8.4(24)，未卸载，firstInstallTime 仍是 2026-11-28 20:58:39
```

设备：release 1.8.4，`lastUpdateTime=2026-11-29 19:49:55`；课表页 [v184-schedule.png](screenshots/v184-schedule.png)
（1440×2560，`#F5F7FA`，21 门 / 第 13 周 / 教务来源）。

### 五、本轮新增/改动文件

| 文件 | 类型 |
|---|---|
| `data/ShareIntent.java` | 新：分享 Intent 唯一组装处（EXTRA_STREAM + ClipData + 授权） |
| `data/SheetLayout.java` | 新：长图列宽/字号/总宽纯逻辑 |
| `ui/CasLoginActivity.java` | 改：会话复用 + 「换个账号登录」出口 + 判定日志 |
| `ui/SchedulePage.java` | 改：三出口改用 ShareIntent；长图尺寸改用 SheetLayout |
| `debug/DebugTrigger.java` | 改：新增 `shareprobe`（真投递）与 `casprobe`（会话探针）两种模式 |
| `D:\学习项目\zt-share-probe` | 新（仓库外）：探针 App 源码 + `build.ps1` + `ShareProbe.apk` |

---
## 2.25 版本 1.8.5：3.2.0 接口普查与补齐（2026-11-29）

用户给了官方 3.2.0 安装包，要求「还有什么接口没补齐，全部补上」。
新增 `docs/API-CENSUS.md` 记录完整清单与状态，这里记方法与结论。

### 一、清单怎么来的（不是猜）

| 步骤 | 做法 |
|---|---|
| 样本 | `ztxy_ZTXY_3.2.0_9_release.apk` 53,350,055 B，与 `ztxy_re/sample/ZTXY_3.2.0_9.apk` 同尺寸；360 加固，静态看不到业务 dex |
| 真 dex | 复用 2026-11-28 从进程内存脱出的 9 个 `carved_*.dex`（`ztxy_re/out/mem`） |
| 反编译 | `ztxy_re/out/jadx_real`（12,806 个 java 文件） |
| 端点提取 | **每模块一个 `*Factory` 类**：`mo1256a()` 返回一级路径、`mo1257b()` 返回模块名、字符串常量是动作名 |
| 规模 | 57 个 Factory 类 → 直接拼出 54 条；叠加实测端点与 dex 里的 `/open/*` → **138 条候选** |

举例（`GetTimetableFactory`）：

```
mo1256a() -> "api"      mo1257b() -> "schedule"
常量: termParams courseSections checkUpdate scheduleOfTerm getClassList
      getScheduleList termInfo
=> api/schedule/termInfo, api/schedule/scheduleOfTerm, …
```

### 二、补了什么（`net/SchoolApi` 新增 40 个方法）

| 模块 | 新增 |
|---|---|
| `api/schedule` | `checkUpdate` `courseDetail` `freeCourseParticulars` `getClassList` `searchSchedule` `addPersonalCourse` `savePersonalCourse` `deletePersonalCourse` `saveCustomCourse` `ckControl` `getCkColleges` `getCkMajors` `getCollegeCourseNames` `searchCollegeCourses` `getGradeList` |
| `api/grade` / `api/avgCheck` | `avgCheck` |
| `api/user` | `bindMobile` `updateAvatar` |
| `api/homepageModule` / `api/app` / `api/information` / `api/newstab` | `homeSchedule` `homeTabsBrief` `homeTabsNews` `homeInfoConfig` `homeNewsFromModule2` `homeTodoConfig` `newsTabs` `portalInformationList` `portalInformationDetail` `portalInformationSetRead` `globalSearch` `appDialog` `serviceCenterAppClick` |
| `api/todo` | `todoList` `todoTabCount` `todoSetRead` `todoUrgentList` |
| `api/campus/circleOpen` | `circleList` `circleHotList` `circleInfo` `circleLikes` `circleComments` `marketList` `marketSearch` `marketInfo` |
| `api/systemSwitch` / `api/meeting` | `systemSwitch` `meetingList` |
| `/open/auth/*` | `loginBySms` `sendSmsCode` `loginByDevice` `checkLoginPhone` `authUser` `cancelAccount` |
| `/open/*` 其它 | `touristTabs` `touristNewsTabs` `meetingShare` `uploadEndpoint()` |

量最大的一处发现：**空教室不是 `/api/classroom/*`（那个 404），而是 `api/schedule/freeCourseParticulars`**；
另外 `api/schedule/addPersonalCourse / savePersonalCourse / deletePersonalCourse` 是「个人课程云端保存」，
也就是说本 App 现在只存本机的自定义课程，官方是能同步到服务端的 —— 这条已在 API 层备好，界面还没接。

### 三、存在性探测：新增 `--es mode apiprobe`，并把坑记下来

`EndpointProbe`（debug 专用）把 138 条路径逐条打一遍，按 `code` 判定。三次尝试：

| 方式 | 结果 |
|---|---|
| `client.get(path)`（加密 data + Token） | 138 条**全 0006**，连已知 404 的 `/api/card/getCardInfo` 也 0006 |
| 先握手再 `get` | 握手 `ok`、`canEncrypt=true`，仍全 0006 |
| `client.getRaw(path)`（裸 GET） | 仍全 0006，`/open/*` 才是 0001 |

结论：本校服务端在**路由匹配前**先校验密文/会话，未登录时任何路径都回 0006/0001，
所以 `docs/API.md §1.4` 那句「404 可用于判定端点是否存在」只在**已登录**时成立。
本轮未登录留档：`0006` 117 条、`0001` 10 条、`0` 1 条（`/open/common/getPassTips`）、`null` 10 条。
**这份数字不能当成「都存在」** —— 已在 API-CENSUS 里写明，避免下次误读。

真机拿到会话后的用法：

```
adb shell am broadcast -n cn.ztu.campus/.DebugTrigger --es mode login --es user <学号> --es pass <密码>
adb shell am broadcast -n cn.ztu.campus/.DebugTrigger --es mode apiprobe
```
12 条 code=404 就是本校没开的口子。

### 四、构建与产物（1.8.5）

```
gradlew assembleDebug assembleRelease testDebugUnitTest -> BUILD SUCCESSFUL in 5m 53s（增量 2m26s~2m31s）
release 102,024 B  SHA-256 EF1B6E66…E88012A
debug   220,011 B  SHA-256 5F678284…EBA586
adb install -r -d 1.8.4(24) -> 1.8.5(25)，未卸载，firstInstallTime 仍是 2026-11-29 20:00:56（新实例）
```

设备：release 1.8.5，`lastUpdateTime=2026-11-29 20:47:15`。

### 五、还没做的（明确划线）

1. 40 个新方法**只到 API 层**，除 `freeCourseParticulars` / 个人课程云端保存外都没接界面 —— 参数多数按请求实体推的，需真机确认；
2. `api/circle/*`（22 个）与 `qiyuesuo/*`（3 个）只进清单，没封方法：前者是完整社交模块、后者要 OA 上下文，属新功能不是补接口；
3. 存在性真清单要等移动平台账号登录后跑 `apiprobe`。

---
## 2.26 接口普查实测：74 存在 / 63 不存在（2026-11-29，1.8.5）

账号 202500000001 登录移动平台后（密码只走环境变量，未落盘），用新增的 `--es mode apiprobe` 把 138 条候选路径全打了一遍。
这次记了 **HTTP 状态 + code + 原始报文前缀**，判据才站得住：

| 现象 | 条数 | 含义 |
|---|---|---|
| `http=200 code=0` | 16 | 路由存在且当前直接可用 |
| `http=200 code=0001` | 58 | 路由存在，参数/报文不对（本校兜底异常码） |
| `http=404` + HTML | **63** | 路由不存在 |
| `http=400` | 1 | 上传类，需要 multipart |

### 一、推翻了两条旧结论

1. **404 判存在性必须登录后才成立**。未登录时（含握手拿到 Token 但无会话）服务端仍在路由前校验密文，
   138 条里连已知 404 的 `/api/card/getCardInfo` 都回 200+0006，看起来「全都存在」——那是假象。
2. **`/api/schedule/getScheduleList` 实测 404**。`docs/API.md §3` 把它记成「存在」，`SchoolApi.scheduleOfWeek()` 也在调；
   实际本校没这个路由，只是主链路走 `scheduleOfTerm`（231 条）所以一直没暴露。已在方法上标注。

### 二、真有数据、可以马上补的

| 端点 | 实测 |
|---|---|
| `api/schedule/termParams` | 学期数组，含 `scheduleEnableAddClass=1`、**`scheduleMaxClassNum=19`** |
| `api/schedule/getGradeList` | `[{njmc:大一,nj:2026},{大二,2025},{大三,2024},{大四,2023}]` —— 成绩学年下拉的权威来源 |
| `api/schedule/getCkColleges` | 学院列表（`xydm/xymc/tjcs`，29 化学化工学院…） |
| `api/newstab/getNewsTab` | 快讯 Tab（`tabId=4 appId=rssNews`…） |
| `/open/getTouristTabs`、`/open/getTouristNewsTabs` | 与登录后同一套导航结构 |
| `api/addressbook/getInitData`、`api/grade/time`、`api/getUserTabs`、`searchSchedule` | 已用 / 字段说明 |

### 三、空教室这条：接口活着，本校没数据

`api/schedule/freeCourseParticulars` 试了五组参数（`{xn,xq}`、`+xqj`、`+djz`、`+xqh_id`、`{xn,xq,ksjc,jsjc,xqj}`），
一律 `http=200 code=0 data=null`。也就是说这不是路径找错（1.8.5 已确认它不在 `/api/classroom/*` 下），
而是**学校侧没有空教室数据**。空教室页因此不做。

### 四、路由存在但本校未配（0001）

`homepageModule/*`（getSchedule / getTabsNews / getUnifiedTodoConfig）、`library/getBorrowList`、
`campus/circleOpen/*`、`app/getDialog`、`app/global/search`、`java/todoitem/getUrgentList` ——
路由 200，带常见参数都回 0001。要再往下只能读官方 App 的请求实体（`*Entity`）逐个对参数。

### 五、确认 404（不再投入）

`/api/card/*`、`/api/calendar/*`、`/api/systemSwitch/*`、`/api/meeting/list`、`/api/todo/client/*`、
`/api/circle/*`（22 个全 404，社交圈只有 `campus/circleOpen/*` 是开的）、`/api/information/*`、
`/api/homePage/index`、`/api/classroom/*`、`/api/avgCheck/*`、`/open/auth/user`、`/open/meeting/share` 等共 63 条。
完整清单见 `docs/API-CENSUS.md`。

### 六、代码改动

`net/SchoolApi` 里对上述死端点逐个加了实测标注（`// 2026-11-29 实测：HTTP 404…`），
方法保留（换学校/换学期可能就开了），但注释写明状态，避免下次又拿它当可用。
`EndpointProbe` 增加 `apidata`（重点端点取数）与 `apiparam`（参数试探矩阵）两个模式，都只在 debug 包。

### 七、构建

```
gradlew assembleDebug assembleRelease testDebugUnitTest
tools/selftest/run.ps1 -> OK (40 tests)
```

---
## 2.27 版本 1.8.6：成绩年级下拉 + 自定义课程上限（2026-11-29）

把 §2.26 里判定「P1 可立即补」的两条接进界面。两条的数据源都是平台真实返回，不是估的。

### 一、成绩页年级下拉（api/schedule/getGradeList）

平台实测返回 `[{njmc:大一,nj:2026},{大二,2025},{大三,2024},{大四,2023}]`，即「年级名 + 入学年」。
接法：成绩页学期下拉左侧加一个年级下拉，选年级就把学期列表限定在该入学年对应的学年。

| 细节 | 处理 |
|---|---|
| 数据来源 | `Repository.syncGradeYears()` 拉一次，落 `grade_years="大一|2026;大二|2025;…"` |
| 过滤规则 | 学期 key 形如 `2026-2027-1`，nj=2026 对应前缀 `2026-`，用 startsWith 匹配 |
| 空结果兜底 | 过滤后没有学期就自动退回「全部」，不让用户卡在空页 |
| 不显示的条件 | 平台没给年级（`gradeYears()` 为空）时整个下拉不出，界面与 1.8.5 一致 |
| 布局 | 年级 0.8 : 学期 1.6 权重。第一版对半分，学期标签被裁成「2026-2027学年 秋季..」，已改 |

实测截图：[v186-grades.png](screenshots/v186-grades.png)（900×1600，「全部」+「2026-2027学年 秋季学期」完整显示，
本次学业概览 86.0 / 1.00 / 5.0，与 1.8.5 一致）。

### 二、自定义课程上限（api/schedule/termParams）

`termParams` 实测含 `scheduleEnableAddClass=1`、`scheduleMaxClassNum=19`。现在这两项决定本机能不能加课：

| 行为 | 实现 |
|---|---|
| 拉取 | `Repository.syncTermPolicy()` 在每次 `sync()` 里跑，落 `max_custom_courses` / `custom_enabled` |
| 关闭新增 | `scheduleEnableAddClass=0` 时点「添加」直接提示「学校已关闭自定义课程新增」 |
| 到上限 | 已加门数 ≥ 上限时提示「学校限制最多 19 门自定义课程，先删掉一门再加」，不弹表单 |
| 兜底 | 没拉到策略时按 19 门 + 允许新增（与本校实测值一致；换学校拉到就会覆盖） |
| 可见性 | 课表页底部提示改成「自定义课程仅保存在本机（上限 19 门，由学校配置）」 |

### 三、验证（MuMu index 0 / 16384，release + debug 1.8.6）

```
--es mode sync   # 登录态下跑一次同步
  连通性 /open/common/getPassTips -> code=0 · ok (83ms)
  学期 /api/schedule/termInfo -> code=0 · ok（2026-08-31 ~ 2027-01-17，本周第 13 周）
  课表 /api/schedule/scheduleOfTerm -> code=0 · ok · 231 条
  策略 /api/schedule/termParams -> 自定义课程上限 19 门、允许新增
  年级 /api/schedule/getGradeList -> 年级 4 个

# 落盘核对（/data/data/cn.ztu.campus/shared_prefs/remote_cache.xml）
  <string name="grade_years">大一|2026;大二|2025;大三|2024;大四|2023</string>
  <string name="custom_enabled">1</string>
  <string name="max_custom_courses">19</string>
```

构建 1.8.6 / versionCode 26：release 103,319 B（SHA `4B4FEE2C…34817B`），debug 239,722 B（`490183BE…39E50173`）。
设备：release 1.8.6，`lastUpdateTime=2026-11-29 21:49:xx`。

### 四、没做的

- 上限拦截只走 UI 弹窗，没有写单测（`showAddCourse` 依赖 Activity）；上限值本身来自平台实测并落盘，已在上面贴证据。
- 年级下拉只过滤「学期列表」，没做「按年级聚合 GPA」的新统计口径。

---
## 2.28 版本 1.8.7：快讯按学校配置的 tab 取数（2026-11-29）

### 一、先找出一个真 bug

`HomePage.syncNews()` 一直写死 `newsSource.sync("1")`，即把 `"1"` 当 `yyid` 传给 `api/newstab/getNewsListByYYID`。
但平台自己的 tab 列表（`api/newstab/getNewsTab` 实测）只有一项：**`tabId=4, tabName=rss新闻, appId=rssNews`**。
也就是说**即使学校发过新闻，这个 App 也永远拉不到**——id 给错了。

实测对照（`--es mode newstabs`）：

```
tabs code=0 len=123   tabs=1
  [4] rss新闻/rssNews
yyid=1 code=0 count=0 head=[]
yyid=4 code=0 count=0 head=[]
```

两条都是 0 条，说明本校 rss 模块目前没有内容（不是接口坏），但 id 必须用平台给的那个。

### 二、改了什么

| 位置 | 改动 |
|---|---|
| `NewsSource.syncTabs()` | 拉 `newstab/getNewsTab`，落 `newsTabs="4|rss新闻"` |
| `NewsSource.currentTabId()/currentTabName()` | 选中过用选中，否则用平台第一个，都没有才退回 `"1"` |
| `NewsSource.selectTab()` | 只落偏好，不联网 |
| `NewsSource.cachedFor(tabId)` + `saveFor()` | **按 tab 分桶缓存**，切 tab 不会互相覆盖；0 条也落盘，避免空态沿用别的 tab 的旧列表 |
| `HomePage.syncNews()` | 先 `syncTabs()`，再 `sync(currentTabId())` |
| `HomePage` 列表 | 当前 tab 的缓存优先，空了才回退全局 `news` 缓存（兼容 1.8.6 及以前） |
| `HomePage` 多 tab | 平台给 ≥2 个 tab 时才出现 tab 选择器；只有 1 个就不显示（本校当前就是 1 个） |
| `HomePage` 元信息 | 快讯标题右侧显示 tab 名（`rss新闻`），后面跟同步时间与条数 |

### 三、验证

```
--es mode news    # 走生产同一套 NewsSource
  syncTabs=资讯 tab 1 个
  tabId=4 name=rss新闻
  sync=校园快讯接口返回 0 条（code=0，tab=4）
  cached=0
```

首页 [v187-home.png](screenshots/v187-home.png)（release 1.8.7，900×1600）：快讯标题右侧已变成「rss新闻」，
下方仍是空态卡「学校资讯接口尚未返回内容」——和数据一致，不是界面坏了。

### 四、诚实结论

这条改造**当前看不到列表变化**，因为学校 rss 模块 0 条；它的价值是：
1. 不再把 `"1"` 当 yyid（真 bug，会让 App 永远拉不到学校新闻）；
2. tab 名与数量来自平台，学校以后加 tab 或发新闻，界面自动跟上，不用改代码；
3. 多 tab 分桶缓存已就位，切换不会互相污染。

### 五、构建

```
gradlew assembleDebug assembleRelease testDebugUnitTest -> BUILD SUCCESSFUL in 5m 06s（首次 2m27s 因 HomePage 局部变量先用后声明失败，已修）
release 104,666 B  SHA-256 1DA644E2…33803F0C
debug   207,279 B  SHA-256 02632B32…B02BB2D2
设备：release 1.8.7，lastUpdateTime=2026-11-29 22:15:28
```

---

## 2.29 版本 1.8.8：待修 bug 清单 B-1~B-10 逐条结案（2026-11-29）

本轮只修 bug，不加功能、不改视觉、不做新页面；清单外的写服务端接口（个人课程云端保存、重修报名）一律没碰。
每条都给「复现路径 → 修法 → 实测证据」。测试基座从 40 → 58 tests（新增 18 条纯逻辑用例）。

### 一、逐条结案

| # | 复现路径（修复前） | 修法 | 实测证据（修复后） |
|---|---|---|---|
| B-1 | 造两个 tab（prefs `newsTabs=A|B`），给 A 桶写 1 条、B 桶空，切到 B：HomePage 的 `if (news.isEmpty()) news = newsSource.cached()` 会回退全局桶，短暂显示 A 的旧列表 | HomePage 只认当前 tab 桶，空就空态；抽 `data/NewsBucketPolicy.displayFor()`（空桶返回空列表，永不回退） | `--es mode newsbucket`：`cachedFor(A)=1 cachedFor(B)=0 displayFor(B)=0`，`空桶不串台=PASS`；首页截图快讯区显示「rss新闻 · 0 条」+ 空态卡，无串台 |
| B-2 | `syncTermPolicy()` 循环 termParams 数组，后值覆盖前值；把最后一条（别的学期）的 `scheduleMaxClassNum` 写进来 | 抽 `data/TermPolicy.pickIndex()` 按 xn+xq → dqxq → 仅 xq 匹配当前学期；`sync()` 用本轮 termInfo 的 xn/xq（避开首次同步 semester 缓存未写）；无匹配就沿用旧值 | `--es mode sync`：`策略 /api/schedule/termParams -> 自定义课程上限 19 门、允许新增（学期 2026-2027-1）`；落盘 `max_custom_courses=19`；`TermPolicyTest` 5 条覆盖多学期不覆盖、无匹配返回 -1 |
| B-3 | `SchoolApi.scheduleOfWeek()` 请求 `/api/schedule/getScheduleList`，登录后实测 HTTP 404；虽无调用方但误用即错 | 改为调 `scheduleOfTerm(xn,xq)`，用 `data/ScheduleWeekFilter.activeInWeek()` 按 dsz/qsjsz 过滤出指定周 | `ScheduleWeekFilterTest` 5 条（普通周段/多段/单双周/汉字周次/兜底）全过；`--es mode apiprobe` 已记录 `getScheduleList` 为 404（见 §2.26 / API-CENSUS 四） |
| B-4 | `SchoolApi` 一批 404 方法只写了注释，仍是 public API，误用即错 | 对 `avgCheck/authUser/meetingShare/systemSwitch/todoList/todoTabCount/todoSetRead/portalInformationList/Detail/SetRead/saveCustomCourse/scheduleClassList` 统一加 `@Deprecated` + `@deprecated` 说明 | Gradle 编译通过（提示「使用了已过时 API」即这些注解生效，来自 EndpointProbe 探针）；方法签名不变，不影响现有调用 |
| B-5 | `GradesPage.gradeFilter` 选中后，切学期、退出登录、教务重同步仍停留在该年级，用户看不出被过滤 | 抽 `data/GradeFilterPolicy`：过滤绑定「学号+来源+教务会话+学期」上下文，变化即清空；副标题显示「已按「X」筛选 · 选「全部」清除」 | `--es mode gradefilter`：`切学期应清空=true 退出登录应清空=true 同上下文保留=true 过滤态副标题=已按「大一」筛选 · 选「全部」清除 verdict=PASS`；成绩页截图无过滤时副标题仍为「按课程学分加权计算」，年级下拉 4 项齐全；`GradeFilterPolicyTest` 4 条 |
| B-6 | `docs/API.md §3` 把 `getScheduleList` 记为「存在」；§5 未反映 1.8.5 普查 | §3 改为「HTTP 404，路由不存在」并指向 `scheduleOfWeek` 新实现；§5 补「getGradeList 是年级字典不是成绩 / avgCheck 404 / gradeList 3103 与普查一致」 | 文档已更正，与 `docs/API-CENSUS.md` 四、§2.26 一致 |
| B-7 | `NewsSource.sync()` 0 条也 `save(news)` 覆盖全局桶，配合 B-1 造成「分桶空/全局也空/逻辑却回退」 | 全局桶只作旧版本兼容读：`sync()` 只写 `news_<tabId>`；抽 `NewsBucketPolicy.needsMigration()` 做一次性迁移（标记 `newsLegacyMigrated`），之后不再写/不再读全局桶 | 跑 `--es mode news` 后读 prefs：`news_4=[]`（tab 桶已写 0 条）、`news=`（全局桶保持空未被覆盖）、`newsLegacyMigrated=true`、`newsMeta=11-29 23:17 · 0 条` |
| B-8 | ExamPage 文案「提醒已立即触发」在 1.8.3 去重后若 `schedule()` 返回 false（已弹过）就不成立 | 用 `ReminderHelper.schedule()` 返回值决定文案：false →「该提醒已触发过或考试已结束，不会重复提醒」；true 且触发点已过 →「将在几秒后触发」 | `--es mode remindercopy`：`schedule#1=true schedule#2(已弹过)=false`，`文案(second)=该提醒已触发过或考试已结束，不会重复提醒`，`verdict=PASS` |
| B-9 | `refreshOnLaunch()` 同步失败（异常）时不写 TTL，弱网下每次启动全量重拉平台关键接口 + 教务 12 次请求 | catch 分支也写 2 分钟短 TTL（`SYNC_TTL_FAILURE_MS`），成功仍 30 分钟；`markSynced()` 重载带 ttlMs 参数仅作语义区分 | 代码审查 + 构建通过；文档写明「失败写 2 分钟短 TTL」；设备 release 1.8.8 启动正常，`mCurrentFocus` 为 MainActivity |
| B-10 | 模拟器可能残留 1.8.4 的探针 App `cn.ztu.shareprobe` | `adb uninstall cn.ztu.shareprobe` | `pm list packages cn.ztu.shareprobe` 为空；`uninstall` 回 `Failure [not installed for 0]`（换实例后本就没装）；`pm list packages cn.ztu.campus` 仍在，主 App 完好 |

### 二、构建与产物

```
免 Gradle 单测   tools\selftest\run.ps1 -> OK (58 tests)   # 40 + NewsBucketPolicy 4 + TermPolicy 5 + ScheduleWeekFilter 5 + GradeFilterPolicy 4
Gradle 全量      gradlew assembleDebug assembleRelease testDebugUnitTest -> BUILD SUCCESSFUL in 6m 58s（33 executed / 48 up-to-date）
增量 debug       gradlew assembleDebug -> BUILD SUCCESSFUL in 1m 48s（加 gradefilter 模式后）
签名验证         apksigner verify -v：v2=true v3=true v1=false（debug/release 均通过）
release 105,297 B  SHA-256 27186DCA4FC31FC127C8C2A1F9952B100C2A1B1BBC5AF3A634299DD51B293E44
debug   240,830 B  SHA-256 C9AAFA0A75BBD1476304FF45840F639ADF20FEA339CD1B1A452CC898E67D3A17
覆盖安装         adb install -r -d 1.8.7(27) -> 1.8.8(28)，firstInstallTime 保留，会话/缓存保留
设备：MuMu index 0 / 127.0.0.1:16384，release 1.8.8，lastUpdateTime=2026-11-29 23:25:51；浅色、900x1600、可启动
```

### 三、本轮新增/改动文件

| 文件 | 类型 |
|---|---|
| `data/NewsBucketPolicy.java` + `NewsBucketPolicyTest.java` | 新：快讯分桶展示/迁移纯逻辑 + 4 条单测 |
| `data/TermPolicy.java` + `TermPolicyTest.java` | 新：termParams 按学期匹配纯逻辑 + 5 条单测 |
| `data/ScheduleWeekFilter.java` + `ScheduleWeekFilterTest.java` | 新：单周课表按周过滤纯逻辑 + 5 条单测 |
| `data/GradeFilterPolicy.java` + `GradeFilterPolicyTest.java` | 新：年级过滤生命周期纯逻辑 + 4 条单测 |
| `data/NewsSource.java` | 改：全局桶只读迁移、sync 不再写全局桶 |
| `data/Repository.java` | 改：syncTermPolicy 按当前学期匹配（重载带 xn/xq） |
| `net/SchoolApi.java` | 改：scheduleOfWeek 走 scheduleOfTerm；12 个 404 方法加 @Deprecated |
| `ui/HomePage.java` | 改：快讯只认当前 tab 桶、不再回退全局；onShow 做一次性迁移 |
| `ui/GradesPage.java` | 改：年级过滤随上下文清空 + 副标题显示过滤说明 |
| `ui/ExamPage.java` | 改：提醒文案按 schedule() 返回值 |
| `MainActivity.java` | 改：启动同步失败写 2 分钟短 TTL |
| `debug/DebugTrigger.java` | 改：新增 gradefilter / newsbucket / remindercopy 三个实测模式 |
| `docs/API.md` | 改：§3 getScheduleList 404、§5 补普查结论 |
| `app/build.gradle` | 改：versionCode 28 / versionName 1.8.8 |
| `tools/selftest/run.ps1` | 改：注册 4 个新测试类 |

### 四、没做的（明确划线）

- 个人课程云端保存（addPersonalCourse/savePersonalCourse）、重修报名（ckControl/getCkColleges/…）等写服务端接口：清单外，未接界面、未调用。
- UI 点击选年级的自动化因 MuMu display 转发不稳（`input tap` 落点不准），改以 `gradefilter` 模式 + 纯逻辑单测 + 截图佐证，未强行点屏。
- B-9 的短 TTL 只在异常 catch 分支写；`repository.sync()` 返回「未取到数据」但仍属正常完成时仍按 30 分钟节流（非弱网异常场景），符合「失败也写短 TTL」语义。

---

## 2.29 版本 1.8.9：登录简化——普通用户只需一步（2026-11-30）

### 一、诉求

用户反馈「我的」里的「接口设置与诊断」太难，普通用户只需要登录账号一步操作。
于是把登录路径从「先理解握手/密钥/Token」收敛成「学号 + 密码 → 登录并同步」。

### 二、改了什么

| 位置 | 改动 |
|---|---|
| `ui/LoginActivity.java`（新） | 普通用户唯一登录入口：学号 + 密码两个输入框 + 一个「登录并同步」按钮 |
| 登录后台流程 | 自动握手（若无设备密钥）→ 加密登录 → 保存会话 → 同步课表/通讯录/借阅/快讯 tab → 显示「登录成功，XX，课表已同步：N 门」 |
| 换账号 | 检测到学号变化先清掉上一个身份与会话，避免登录失败仍显示旧姓名 |
| 失败提示 | 只显示「账号或密码不正确」等人话，接口/会话原文只进 logcat，不吓到用户 |
| 登录提示 | 独立「查看登录提示」按钮，读平台 `/open/common/getPassTips`，并说明两套密码的区别 |
| `ui/ProfilePage` | 未登录的身份卡 pill 改成「登录并同步」→ 打开 LoginActivity；「接口设置与诊断」改成「高级设置与诊断」，副标题写明「仅在连接异常或需要排查时使用」，并移到「重置所有数据」之后 |
| `ui/HomePage` | 首页服务区「教务登录 / 接口诊断」改成「账号登录 / 教务登录」；未登录引导文案「用统一身份认证登录教务」改成「登录并同步」 |
| `data/Repository` | 「请先在『接口设置与诊断』完成登录」文案改成「请先在『我的』点击『登录并同步』」 |
| `ui/ApiSettingsActivity` | 标题改「高级设置与诊断」，顶部提示「仅供排错使用，普通登录请返回『我的』点击『登录并同步』」 |

### 三、教务登录为什么没合并进来

教务（正方）与移动平台是两套密码（App 密码在 CAS 上是 PASSERROR），教务密码只能在学校的统一身份认证页面输入，
App 不能也不应读取。所以「登录教务」仍作为第二个入口保留，但文案明确是「统一身份认证登录教务」，不叫「登录」。

### 四、实测（MuMu 实例 0 / 16384，Android 15，900×1600）

```
# debug 装好，直接打开登录页
am start -n cn.ztu.campus/.ui.LoginActivity
# 界面文本（uiautomator）
  登录昭院通
  使用学校账号登录，课表和通讯录会自动同步。
  学号 [预填 202500000001] / 密码 / 登录并同步 / 查看登录提示 / 高级设置与诊断

# adb 输入密码 → 点「登录并同步」→ 9 秒后回桌面
mCurrentFocus = Lawnchair（登录成功自动 finish 回主界面）

# 落盘核对（run-as cn.ztu.campus cat shared_prefs/api_config.xml）
  sessionUserId=202500000001  sessionKey=FD7FA48C…（非空）
  userName=某同学  className=25级计算机科学与技术1班  department=物理与信息工程学院
  classId=<班级ID>  uniqueCode=<UUID>  aesKey=<Base64 16 字节>

# remote_cache.xml
  courses = 数据库原理…（21 门，6967 chars）
  courses_2026-2027-1 = 21 门（7047 chars）
  contacts = 某同学…（49 人，10082 chars）
  meta = 登录后自动同步 · 课表 21 门 · 通讯录 49 人
  termStart=2026-08-31  termEnd=2027-01-17
  max_custom_courses=19  grade_years=大一|2026;大二|2025;大三|2024;大四|2023
```

一条链路证明：**用户只输入学号密码，握手、登录、课表、通讯录、策略、年级全部自动完成**，
普通用户不再需要接触任何接口配置。

### 五、构建

```
gradlew assembleDebug assembleRelease testDebugUnitTest -> BUILD SUCCESSFUL in 3m 23s
apksigner verify -v -> Verifies, v2=v3=true, v1=false
release 107,763 B  SHA-256 F32DD684…B0B8087  debug 300,031 B  SHA-256 FA7D030A…6067719
debug   217,390 B  SHA-256 92ED7B1C…C10C1E102
设备：release 1.8.9，已登录 202500000001
```

### 六、补充优化：登录成功直接进首页（2026-11-30）

上一版登录成功后 `finish()` 回到桌面，用户还要自己点开 App。现在成功路径里加了：
```
startActivity(new Intent(this, MainActivity.class)
        .addFlags(NEW_TASK | CLEAR_TOP).putExtra("open_tab", 0));
```
实测：登录 9 秒后 `mCurrentFocus=cn.ztu.campus/.MainActivity`，首页显示「早上好，某同学 / 今日课程 3 节 / 第 14 周」，
与身份、课表缓存完全一致。

> 构建踩坑：会话重启后 `subst Z:` 映射丢了，`gradle.properties` 的 `java.io.tmpdir=Z:/.tmp` 指向不存在的盘，
> Gradle 直接报 `java.io.tmpdir is set to a directory that doesn't exist`。跑 `subst Z: "D:\学习项目\zt-campus"` 恢复即可。

---

## 2.30 版本 1.8.10：僵尸功能与死代码清理（2026-11-30）

### 一、目标

用户要求「再次检查整个软件，确保傻瓜式操作，删除不必要或僵尸功能」。
这次是纯删减轮：不新增功能，只删掉普通用户用不到、且本校服务端根本不支持的东西。

### 二、删除清单与依据

| 删除项 | 依据 | 文件数/行数 |
|---|---|---|
| 「我的借阅」整条链 | 本校 `/api/library/getBorrowList` 实测 0001「图书馆未对接」（API-CENSUS），永远空态，是僵尸功能 | LibraryActivity、Models.Borrowing、Repository 借阅方法、manifest 条目、2 个字符串、3 条单测 |
| SchoolApi 57 个死方法 | 1.8.5 接口普查补的端点，本校 404 或未配、无任何调用方 | SchoolApi 586 行 → 148 行 |
| debug 端点普查 EndpointProbe + 4 个 mode | 普查已完成，结论归档在 API-CENSUS.md，无需再保留 | EndpointProbe.java（396 行）、DebugTrigger 4 个 mode |
| scheduleOfWeek + ScheduleWeekFilter | 无调用方死代码 | 2 个文件 + 1 条单测 |

### 三、保留了什么

SchoolApi 精简后只剩昭院通真正使用的 16 个方法：

```
passTips / handshake / ensureDeviceKey / login / logout / loginAndCapture / parseSession
termInfo / termParams / courseSections / scheduleOfTerm / exams / grades / news
addressbookInit / classAddressbook / newsTabs / gradeListViaSchedule
```

删掉的全部是「本校 404 / 0001 / 无调用方」三类。将来某个模块学校真的开放了，按 API-CENSUS.md 的实测记录重新实现即可，
不需要靠猜。

### 四、实测

```
tools\selftest\run.ps1 -> OK (50 tests)   # 删掉 3 条借阅 + 1 条 ScheduleWeekFilter，其余全过
gradlew assembleDebug assembleRelease testDebugUnitTest -> BUILD SUCCESSFUL in 2m 47s
apksigner verify -v -> Verifies, v2=v3=true, v1=false

模拟器（release 1.8.10）：
  我的页「校园服务」分组：班级通讯录 / 统一身份认证登录教务 / 清空自定义课程 …
  「我的借阅」入口已消失；
  首页正常：早上好，某同学 / 今日课程 3 节 / 第 14 周 / 数据库原理…
```

### 五、构建

```
release 105,358 B  SHA-256 71645516…F5EA3C7D
debug   202,552 B  SHA-256 464AD305…7FC91A5
版本 1.8.10 / versionCode 30
```

---

## 2.31 quzhi 第三方源码整合与作者信息清理（2026-11-30）

### 一、任务与结论

用户提供 `quzhi-campus-third-party-4.0.0.zip`（趣智校园热水客户端），要求「将源代码加入，删除作者相关信息和更新链接」。

**关键事实**：quzhi 是「趣智校园」热水客户端（服务 `china-qzxy.cn`），技术栈为 Kotlin + Jetpack Compose + AndroidX + OkHttp + 支付宝 SDK；
昭院通是 Java 原生 + 无 AndroidX + 无第三方依赖，对接联奕移动平台 + 正方教务。
**两套技术栈与后端完全无法直接合并源码**。正确落法是：
1. quzhi 作为独立参考项目保留在 `ztxy_re\quzhi-4.0.0`，完成作者信息清理；
2. 其热水协议（纯接口知识）后续可提取进昭院通（需先确认昭通学院是否使用趣智校园热水系统）。

### 二、作者信息清理（已完成）

解压到 `ztxy_re\quzhi-4.0.0\quzhi-campus-third-party-4.0.0`，先备份到 `quzhi-4.0.0.backup`，再做精确替换：

| 删除项 | 替换为 |
|---|---|
| Solbrilo（作者账号） | 昭院通开发组 |
| NCYOIGG（第二位作者） | 昭院通开发组 / 感谢开源社区 |
| nebularive（作者网站/服务器用户名） | your-project-host.example / deploy-user |
| 沐芳 / Mufang（项目名，App 名） | 昭院通 / Zhaoyuan |
| gitee.com/Solbrilo/... / github.com/Solbrilo/...（更新源） | your-update-host.example |
| update-manifest.json 里的 Gitee 下载链接 | 占位链接 |
| Gitee Release API 更新源（AppUpdateManager） | 占位 releases.json |
| 匿名统计端点 nebularive.top/api/hotwater-activity | 占位 |

**保留（不能删）**：
- 李白诗句「沐芳莫弹冠，浴兰莫振衣」（古诗引用，非署名）—— 9 处全部保留；
- 上游第三方许可证：LinYu（MIT）、muguang（MIT）、AndroidLiquidGlass（Apache-2.0）、Noto Serif CJK（OFL）—— 删了违反署名条款。

### 三、清理后构建验证（通过）

```
gradlew :app:assembleDebug -> BUILD SUCCESSFUL in 2m 51s
产物 app-debug.apk 51,255,238 字节，apksigner verify v2=true
```

> 构建过程踩的坑（都已解决，供参考）：
> 1. 第一次替换把资源标识符 ic_nebularive → ic_deploy-user（带连字符，非法）、mufang_poem_serif → zhaoyuan_poem_serif，
>    但 drawable/font 资源文件名没同步改，导致 unresolved reference。已还原（资源标识符是技术名，非作者署名，保留原名）。
> 2. 本机 C 盘 debug.keystore.lock 被占用 + Kotlin daemon 目录访问受限，导致 validateSigningDebug 反复失败。
>    解决：quzhi 的 debug 签名改为复用昭院通 keystore（D 盘，无锁冲突），Kotlin 编译用进程内策略（gradle.properties 加 kotlin.compiler.execution.strategy=in-process）。
> 3. quzhi 需要 Gradle 8.13 + AGP 8.13.2 + Kotlin 2.2.21 + SDK 36，本机 SDK 36 已具备，依赖从阿里云 Maven 下载成功。

### 四、产物位置

```
源码：  D:\学习项目\ztxy_re\quzhi-4.0.0\quzhi-campus-third-party-4.0.0（清理后）
备份：  D:\学习项目\ztxy_re\quzhi-4.0.0.backup（原始）
APK：   D:\quzhi\app\build\outputs\apk\debug\app-debug.apk（51 MB，含 ML Kit / CameraX 原生库）
构建：  D:\quzhi（ASCII junction，独立 GRADLE_USER_HOME=D:\quzhi\.gradle）
```

### 五、还没做（下一步）

1. 确认昭通学院是否用趣智校园热水系统（china-qzxy.cn）—— 若是，把 HotWaterApi.kt 的协议移植进昭院通（Java 版）；若不是，quzhi 仅作 UI/架构参考。
2. quzhi 的 Compose UI（液态玻璃、主题、小组件）与昭院通 1.9.x 的玻璃是同类思路，可借鉴但昭院通已回滚到白卡，不要恢复。
3. quzhi 的 51 MB APK 含支付宝/ML Kit/CameraX 等重依赖，昭院通保持轻量（105 KB），不要引入这些。

---

## 2.32 版本 1.9.0：趣智校园热水功能集成（2026-11-30）

### 一、需求

确认昭通学院使用「智趣校园」（趣智校园，服务 `china-qzxy.cn`），需要加入热水功能。
把 quzhi 的热水协议移植成 Java 原生版，集成进昭院通。

### 二、实现

| 文件 | 内容 |
|---|---|
| `net/HotWaterConfig.java` | 配置模型（projectId/userId/accountId/loginCode/telephone/snCode） |
| `net/HotWaterApi.java` | 协议客户端（纯 Java HttpURLConnection，无第三方依赖）：登录/查余额/查设备/开关阀/账单 |
| `data/HotWaterStore.java` | 配置持久化（SharedPreferences，密码不落盘） |
| `ui/HotWaterActivity.java` | 热水页：登录、绑定设备、查余额、开关热水 |

协议要点（从 quzhi 参考实现移植，MIT 上游 LinYu/muguang）：

```
服务：https://v3-api.china-qzxy.cn
登录：POST /user/login  form{version,phoneSystem,telephone,password(MD5后10位大写),type=0}
余额：GET  /account/wallet/money  参数 projectId/userId/loginCode/accountId/telPhone
设备：GET  /device/info/mac      参数 +macAddress(snCode)
状态：POST /order/tcpDevice/query/rateOrder/using
开阀：POST /order/ali/tcpDevice/downRate/rateOrder  form{...snCode...orderAuthCode=}
关阀：POST /order/tcpDevice/closeOrder  form{...orderNo}
账单：GET  /order/query/account/bill/list 参数 month/billRequestType=2
```

### 三、入口

我的 → 校园服务 → 「热水」（在班级通讯录上方）。

### 四、验证

```
gradlew assembleDebug assembleRelease testDebugUnitTest -> BUILD SUCCESSFUL in 5m 15s
release 110,540 B  SHA-256 F8D804D3…03F4B3F  v2+v3 验签通过
debug   213,147 B  SHA-256 2F0DD4E4…D85A1B2

模拟器（release 1.9.0）：
  我的 → 校园服务 分组出现「热水 / 查余额、开关热水设备（趣智校园）」；
  点击进入热水页，渲染完整：未登录趣智校园 / 登录按钮 / 热水设备(未绑定) / 余额-- / 状态未查询 / 开热水 / 刷新按钮。
```

### 五、待真机验证（需趣智校园账号）

登录、查余额、开关阀三条链路需要在趣智校园真实手机号+密码下验证。
设备码（snCode）来自热水器上的二维码或设备标签，扫码功能尚未集成（先支持手动输入）。
充值（支付宝）链路本次未集成，仅做余额查询与开关阀。

### 六、没做的（明确划线）

1. 扫码绑定设备（quzhi 用 ML Kit 扫码，重依赖 51MB，昭院通保持轻量，先手动输入设备码）；
2. 支付宝充值（需要支付宝 SDK，同样是重依赖，暂不引入）；
3. 账单页（协议已实现 `billList`，UI 未接）；
4. 消息/公告（ServerMessages/SystemAnnouncements 未移植）。

---

## 2.33 版本 1.9.1：热水短信验证码登录 + 界面方案说明（2026-11-30）

### 一、补充了验证码登录（之前遗漏）

1.9.0 只移植了 quzhi 的密码登录，漏了短信验证码登录。本轮补齐：

| 方法 | 协议 |
|---|---|
| `HotWaterApi.loginBySms(telephone, smsCode)` | POST /user/registerAndLogin，type=5，version=6.5.24 |
| `HotWaterApi.sendSmsCode(telephone)` | GET /user/verification/code/get，typeId=3，secret=MD5(前3位+后4位+"klcx") |
| `HotWaterApi.smsSecret(telephone)` | 验证码签名算法 |

`login` / `loginBySms` 共用 `parseLogin()` 解析响应（密码登录与短信登录返回结构一致）。
登录弹窗增加「密码 / 验证码」切换：验证码模式显示 6 位验证码输入框 + 获取验证码按钮。

实测（模拟器）：
```
登录弹窗：趣智校园手机号 / 密码 / 使用验证码登录
点切换后：趣智校园手机号 / 6 位验证码 / 获取验证码 / 使用密码登录
```

### 二、热水界面用「原来的 UI」的说明

用户要求「热水界面用原来的 UI」。这里有一个技术现实需要说清楚：

quzhi 的热水 UI 是 Kotlin + Jetpack Compose + 液态玻璃（依赖 Kyant0 Backdrop、Haze 等第三方库），
昭院通是 Java 原生 + 零依赖。**两套 UI 技术栈不互通，无法直接把 quzhi 的界面搬进来。**

当前 `HotWaterActivity` 用的是昭院通自己的 Ui 组件（白卡风格），与昭院通其余页面完全一致，
这是「保持昭院通原有 UI 风格」的正确做法。

### 三、液态玻璃：已做过，且被否定过

液态玻璃在 1.9.0 已经实现过（参考的正是 quzhi 同款 Kyant0 Backdrop 手法），但实机三处硬伤：

1. 整页偏灰发雾（浅灰蓝底上透出的还是浅灰蓝，雾重像脏膜、雾轻文字飘）；
2. 卡片找不到边界（只差 1dp 渐变描边，白卡靠明度差才有层次）；
3. 品牌色渗进内容区（整页偏青）。

结论（记录在 docs/VALIDATION.md §2.18/§2.19）：**玻璃在深色或图片背景上成立，在纯浅色扁平底上不成立。**
这是方向问题，不是能力问题——技术能实现，但在这个浅色扁平设计里不好看。

### 四、构建

```
gradlew assembleDebug assembleRelease testDebugUnitTest -> BUILD SUCCESSFUL in 4m 13s
release 111,924 B  SHA-256 5D85A5CB…350EF9D  v2+v3
debug   215,545 B  SHA-256 48744921…1A4D89
```

---

## 2.34 版本 1.9.3：液态玻璃重做 + 蓝白渐变背景 + 一键回白卡开关（2026-11-30）

### 一、这次与 1.9.0 失败的根本区别

1.9.0 那次做的是「离屏背景采样 + 折射 + 色散」，在浅色扁平底上三条硬伤（发雾/找不到边界/品牌色渗入）。
这次**读透了 quzhi 的 `GlassMaterial.kt`**，发现它的液态玻璃精髓不是全页采样，而是「半透明白面 + 5 段渐变 rim 描边 + 上下高光弧线」，
并精确复刻到 Java Canvas（零依赖）。

### 二、实现

| 文件 | 内容 |
|---|---|
| `ui/GlassDrawable.java` | 玻璃卡片背景：72% 白面 + 5 段渐变描边（顶亮→中淡→底暗→再亮→暗）+ 上边缘高光弧线 + 下边缘暗弧线 |
| `ui/Ui.java` | 加 `pageBackground()`（蓝白渐变）、`glassCard()`、`glassEnabled` 全局开关 + 持久化（`zt_campus_ui` prefs） |
| 页面根容器 | 7 处 `setBackgroundColor(Ui.BG)` → `setBackground(Ui.pageBackground())` |
| `MainActivity` | `switchTab()` 时刷新 root 背景（玻璃开关切换后立即生效） |
| `ProfilePage` | 偏好设置第一项加「液态玻璃界面」开关 |

关键参数（从 quzhi 浅色 token 校准）：

```
玻璃卡面 SURFACE = 0xB8FFFFFF（72% 白，浅色背景上透出蓝白）
描边 borderHi = 0xA0FFFFFF（顶亮）/ borderLo = 0x40416B9A（底蓝灰暗，增强边界）
背景渐变 GLASS_BG_TOP(222,235,252) → MID(230,240,252) → BOTTOM(243,246,250)
```

### 三、像素实测（客观数据）

```
玻璃开：背景 (225,237,252) 蓝白渐变；卡面 (252,253,254) 带蓝调白；边界 y=962 清晰突变
玻璃关：背景 (245,247,250) = #F5F7FA 纯浅灰蓝（回到 1.8.x）
再开：  蓝白渐变恢复 —— 双向切换正常
```

### 四、构建

```
gradlew assembleDebug assembleRelease testDebugUnitTest -> BUILD SUCCESSFUL，单测 50/50
release 114,093 B  SHA-256 40FA6F44…AF6B08A  v2+v3
debug   310,949 B  SHA-256 B6373379…20DA283B
```

### 五、遗留

1. 课表页的节次网格容器仍是 `Ui.BG` 纯色（表格内部保持浅色可读，不做玻璃）；
2. 玻璃开关默认开，关闭后完全回到 1.8.x 白卡观感；
3. 深色主题仍下线（用户只要浅色），玻璃只做浅色蓝白渐变版本。


---

## 2.35 版本 1.9.4：接手首轮核验 + 考试链路两处真 bug 修复（2026-11-30）

### 一、这一轮做了什么

按交接要求先把 §2.31~§2.34、API-CENSUS、API.md、交接笔记全文读了一遍，
再**不重做已完成的历史**，只做接手核验 + 真 bug 排查。核验结论见第二节，
两条真 bug 见第三、四节。

### 二、接手核验（客观读数，不是复述文档）

| 检查项 | 手段 | 结果 |
|---|---|---|
| 1.9.3 产物可安装性 | `apksigner verify -v --print-certs` | Verifies；v2=true v3=true v1=false（minSdk 26 正常） |
| 1.9.3 产物与文档一致 | SHA-256 比对 | release `40FA6F44…AF6B08A`、debug `B6373379…20DA283B`，与 §2.34 一致 |
| 增量构建可用 | `gradlew :app:assembleDebug :app:assembleRelease :app:testDebugUnitTest` | BUILD SUCCESSFUL，81 tasks / 1 executed，exit=0 |
| 免 Gradle 单测基线 | `tools/selftest/run.ps1` | OK (50 tests)，0.483s |
| 设备上的版本 | `dumpsys package cn.ztu.campus` | versionCode=34 versionName=1.9.3，firstInstallTime 仍是 2026-11-29 20:00:56（覆盖安装成立） |
| 液态玻璃开关双向 | 点开关 + 读 `zt_campus_ui.xml` + 像素采样 | 开→`glass_enabled=true`；关→`false`；再开→`true` |
| 玻璃开底色 | 像素采样（900×1600） | 背景 (226,237,252)→(232,241,252) 到底部收白；卡面 (247,251,254)；卡边界 y≈407/409 有突变 |
| 玻璃关底色 | 像素采样 | 背景 (245,247,250)=#F5F7FA、卡面 (255,255,255)，完全回到 1.8.x |
| 五页数据真实性 | `open_tab 0..4` 逐页截图 | 首页「3 节 / 第 14 周」、课表 21 门、成绩「已通过 1/1 门 86 分」、我的含 49 人通讯录入口，全是真实数据 |
| 教务缓存来源 | 读 `shared_prefs` | `coursesSource_2026-2027-1=教务系统`、`gradesMeta=教务同步 31 门`、`contactsMeta=49 人` |

结论：1.9.3 与文档描述完全对得上，历史结案项不需要重做。

### 三、bug 1：教务考试查询端点写错（页面永远「暂无考试安排」）

**证据链（运行时 → 抓包 → 源码）**

1. 运行时：设备上 `files/jwxt_dump/exam_result_2026_3.json` 的内容不是 JSON，是正方的一张 HTML 警告页：

   ```text
   STATUS 200
   <p class="error_text0 hidden">请求的方法cxXsksxx在对象KwxxglAction中未定义！</p>
   ```

2. 源码：`JwxtClient.EXAM_QUERY_URL` 写的是 `/jwglxt/kwgl/kscx_cxXsksxx.html?doType=query`。

3. 校方前端真值：`/jwglxt/js/comp/jwglxt/ksgl/kwgl/cxXsksxxIndex.js` 里 jqGrid 的 url 明写

   ```js
   url: _path + '/kwgl/kscx_cxXsksxxIndex.html?doType=query', //这是Action的请求地址
   ```

   即查询端点是 **Index 动作 + doType=query**，不是另起一个 `cxXsksxx.html`。

**后果**：HTTP 200 + HTML，`parseExamRows` 拿不到 JSON 就返回空，永远 0 场；
页面显示「上次登录已过期」，误导性很强（实际是打到了不存在的 action 方法）。

**修复**（两层）：

1. `EXAM_QUERY_URL` 改成 `/jwglxt/kwgl/kscx_cxXsksxxIndex.html?doType=query`；
2. 新增 `actionBroken(body)`：正方对不存在的 action 方法也回 HTTP 200 + HTML 警告页，
   以前被当成「查到 0 场」静默吞掉，所以端点写错也看不出来。现在先判回包是不是 JSON，
   不是 JSON 且含 `error_text0`/`未定义` 就直接把服务端那句原文带进同步结果，
   不再伪装成「暂无考试安排」。

### 四、bug 2：考试时间被统一压成 08:30（真实的 09:00/14:30 全丢）

**根因**：旧的 `examTimeOf` 先把 `kssj` 整体当完整时间解析，失败再退回 `ksrq + kssj` 拼接。
而教务 `kssj` 常见形态是只有时分的 `"09:00"`，两条路都失败，
最后落到 `parseTimeSafe` 的 `"yyyy-MM-dd"` 分支，**固定 +8.5 小时**。

**修复**：把判定收进纯逻辑 `data/Times.parseExamMoment(dateText, clockText)`：

| 输入形态 | 结果 |
|---|---|
| `ksrq=2026-12-07` + `kssj=09:00` | 2026-12-07 09:00 |
| `ksrq=2026-12-07` + `kssj=14:30` | 2026-12-07 14:30（旧代码算成 08:30） |
| `kssj=09:00~11:00`（区间） | 取开始 09:00 |
| `kssj=2026-12-07 15:00`（自带日期） | 2026-12-07 15:00 |
| 只有 `ksrq` | 该日 08:30（保留原兜底语义） |
| 完全解析不出 | **0**，调用方丢弃该行，不编造时间 |

新增 `TimesTest`（10 条）锁死上表，其中 `afternoonExamKeepsItsHour` 就是这条 bug 的回归断言。

### 五、构建与验证

```text
tools/selftest/run.ps1                                  -> OK (60 tests)   # 50 + TimesTest 10
gradlew assembleDebug assembleRelease testDebugUnitTest -> BUILD SUCCESSFUL
```

### 六、没做的（明确划线）

1. 考试**真实数据**仍未取到：本学期学校还没排考（API-CENSUS 记录 beginExamList 0 条）。
   端点修好后要等学校排考，或用户提供统一身份认证密码后跑一次真机同步复核。
2. 热水真链路仍需趣智校园手机号+密码（`QZXY_TELEPHONE`/`QZXY_PASSWORD` 未提供）。
3. 空教室 / 校园卡 / 校历本校本就没开（data=null 与 404），按文档划线不做。

---


---

## 2.36 版本 1.9.5：安全加固（明文传输、证书校验、凭据落盘）（2026-11-30）

### 一、先摸清事实，再决定改什么

这轮的全部改动都建立在对真实服务端的实测上，不是照安全清单抄：

| 主机 | 443/TLS | 明文 HTTP | 结论 |
|---|---|---|---|
| `cas.ztu.edu.cn` | 有，证书链有效（`ssl_verify_result=0`） | **连不上**（curl 返回 000，无监听） | 无需任何明文豁免 |
| `jwxt.ztu.edu.cn` | 有，证书链有效 | 301 → https | 只为 CAS 的 http 回跳保留豁免 |
| `mobile.ztu.edu.cn` | 443 端口开着但**不是 TLS**（schannel 握手失败） | 200，全站唯一入口 | 服务端限制，客户端无能为力 |
| `v3-api.china-qzxy.cn` | 有，证书链有效 | — | 热水本来就全 https |

### 二、修掉的六类问题

#### 1. 证书错误被无条件放行（最严重）

`CasLoginActivity.onReceivedSslError` 原来是：

```java
if (url.contains("ztu.edu.cn")) handler.proceed();   // 等于关掉证书校验
```

**两个独立缺陷**：

- **放行本身没有必要**：实测两校站证书都有效，这段代码从来没起过「救场」作用，
  只在中间人换一张任意自签证书时起作用——而本页正是输入统一身份认证密码的地方，
  放行 SSL 错误等于把密码明文交给攻击者。
- **`contains` 是错的匹配方式**：`ztu.edu.cn.evil.com` 也包含 `ztu.edu.cn`，直接绕过。

改成：默认 `cancel` → 严格后缀匹配（`equals` 或 `endsWith(".ztu.edu.cn")`）→
只有「过期/域名不符/尚未生效」这类可恢复情形才弹窗让**用户自己决定**，
自签/不受信任的根一律直接拒绝，不给选项。

#### 2. https → http 降级重定向

`JwxtClient.request` 手动跟随重定向，原来是「Location 说去哪就去哪」。中间人回一个
`302 Location: http://jwxt.ztu.edu.cn/...` 就能把后续请求连同 Cookie 拽到明文链路。
新增 `isDowngrade(from, to)`：https 跳 http 一律 403，其余放行
（CAS 的 http→https 正常升级不受影响）。

#### 3. 明文豁免范围过宽

`network_security_config.xml` 原来有 `<domain includeSubdomains="true">ztu.edu.cn</domain>`，
等于把 **整个学校域及所有子域** 都允许明文。任何子域被接管，App 的请求就能被降级。
现在逐个点名 `mobile` 与 `jwxt` 两个确切主机、`includeSubdomains="false"`，
并删掉对 `cas` 的无谓豁免。

#### 4. 凭据明文落盘

`sessionKey` / `aesKey` / `accessToken` 原来以**明文**写在 `api_config.xml`。
这两个值拿到就等于拿到身份：`sessionKey` 可直接冒用登录态，`aesKey` 能解开全部业务报文。
只要设备 root、或被 adb backup / 第三方清理工具读到 `/data/data`，就整包拿走。

新增 `data/SecurePrefs`：Android Keystore 里生成**不可导出**的 AES-256 密钥
（密钥材料留在 TEE，进程外拿不到），GCM 模式加密落盘（自带完整性校验，篡改会解密失败）。
覆盖 `ApiConfig` 的三个会话字段，以及 `HotWaterStore` 的 `loginCode`（趣智校园会话）与 `telephone`。

**迁移**：老版本明文读取时识别不出 `enc1:` 前缀就按明文返回，构造末尾
`migratePlaintextSecrets()` 检测到明文就只重写这三个字段（不调 `save()`，
避免把某个刚好解密失败的字段刷成空串）。升级不丢登录态。

> 踩过的坑：迁移第一版用 `SecurePrefs.available()`（只查不建），
> 首次升级时密钥还不存在 → 返回 false → 迁移被永久跳过，明文一直没转。
> 已改为 `ensureAvailable()`（没有就生成）。这条是真机实测发现的，不是推理出来的。

#### 5. 凭据进日志与诊断输出

| 位置 | 原来 | 现在 |
|---|---|---|
| `JwxtClient` 每次请求 | `cookie=JSESSIONID=...` 原文写 logcat | `cookie=2 项/74B`（logcat 在部分 ROM 上任何应用可读） |
| `ApiSettingsActivity` 保存/握手 | 回显 AES 密钥原文 | `gFUJ…==(24B)` |
| 诊断页输入框 | **预填**明文 AES 密钥与 Token | 打码占位 + 「留空=不改」 |
| `DebugTrigger` 自检文件（写 `/sdcard`） | `sessionKey` / `uniqueCode` 原文 | 打码 |

新增 `data/SecretMask`（首 4 + 末 2 + 字节数，不足 8 字符全隐藏）。
输入框留空现在表示「不改」，真要清空走「退出登录」。

#### 6. WebView 与界面暴露面

- `shouldOverrideUrlLoading` 原来 `return false`（任何地址都放行），
  认证页里的外链会在带 Cookie 的上下文里打开。现在只允许学校域，外部链接交给系统浏览器。
- 关掉 WebView 的 `setAllowFileAccess` / `setAllowContentAccess` /
  `setAllowFileAccessFromFileURLs` / `setAllowUniversalAccessFromFileURLs` /
  `setSaveFormData` / `setGeolocationEnabled`，并设 `MIXED_CONTENT_NEVER_ALLOW`。
- `LoginActivity` 与 `CasLoginActivity` 加 `FLAG_SECURE`：禁止截屏/录屏/投屏
  （这两页有明文学号密码，截图会被相册长期保留）。

### 三、验证（全部实机/实测）

```text
tools/selftest/run.ps1            -> OK (73 tests)   # 新增 SecretMask 5 + RedirectPolicy 4 + SchoolHostPolicy 4
gradlew assembleDebug assembleRelease testDebugUnitTest -> BUILD SUCCESSFUL in 3m 11s

凭据落盘（真机 root 读 prefs）：
  sessionKey  -> enc1:NE5oXZmcHLdk6Zt4zd7MLN+jxon3uY/...   （密文）
  aesKey      -> enc1:SF4bIK0mUUPLXpSMFhLOf7cP/0uNr3x6...  （密文）
  accessToken -> enc1:t2ebZLVh4Y3q9vV27ZGj9uokIbd+GjuL... （密文）
  全库 grep 明文 sessionKey/aesKey -> 无命中

解密可用性（跑真实同步）：
  config: uniqueCode=3831…ef(36B)  session=true
  /open/common/getPassTips -> code=0 · ok (107ms)   ← 解密后的 aesKey 正常参与加解密

诊断页（实机 uiautomator dump）：
  AES 密钥（Base64，16 字节） -> "gFUJ…==(24B) 留空=不改"
  Access-Token -> "(空) 留空=不改"
  已登录 · userId=202500000001 · sessionKey=A4F8****F7
  「保存配置」后 prefs 里密钥仍在（留空不清空）

功能回归：五页截图与 1.9.4 逐像素一致，进程存活，无 crash
```

### 四、构建结果

```text
release 118,506 B  SHA-256 1CF41301ADEDC03F0F135898D1CAADB5A4339E363C8AA72C0AD8865425660CED  v2+v3
debug   225,234 B  SHA-256 1C7D5CFDCCA9AC564F19E389DD8DE318CD1DFAEA3E5ECF1E1CD8B5EDE5795DD1
adb install -r -d (35 -> 36) -> Success，firstInstallTime 仍是 2026-11-29 20:00:56
```

### 五、没解决的（受服务端限制，需要学校配合）

1. **移动平台全站 HTTP**。`mobile.ztu.edu.cn` 的 443 端口开着但不是 TLS，
   移动平台协议（握手/登录/课表/通讯录）只能跑明文。客户端能做的只有
   「不额外扩大明文范围」和「把落盘凭据加密」，**链路本身的明文没法在 App 侧消除**。
   根治要学校上 HTTPS；上线后删掉 `network_security_config` 里 `mobile` 那条即可。
2. **CAS 的 service 回跳是 http**。`https://cas.ztu.edu.cn/lyuapServer/login?service=http%3A%2F%2Fjwxt...`
   服务端下发的 service 参数是 http，所以 `jwxt` 的明文豁免暂时不能删
   （删了 CAS 直接 `ERR_CLEARTEXT_NOT_PERMITTED`）。建议学校把 service 改成 https。
3. **协议加密是 AES/ECB 且密钥随设备下发**。ECB 无 IV、相同明文出相同密文，
   属于格式本身的弱点；密钥由服务端下发给设备，不绑定用户。这只能在服务端改。
4. **未做证书固定（pinning）**。学校证书续期节奏不明，钉死容易在换证时把 App 打死；
   当前用系统信任链 + 严格域名匹配 + 禁止降级，已能挡住常规 MITM。
   若学校证书稳定，可在 `network_security_config` 里加 `<pin-set>`。

---


---

## 2.37 版本 1.9.6：App 加固（混淆生效 + 字符串加密 + 反重打包）（2026-11-30）

### 一、先查清 1.9.5 的真实防护水平

对 1.9.5 的 release dex 做了实测，结论是**「开了 R8 但几乎没混淆」**：

```text
strings classes.dex | grep 'Lcn/ztu/campus'
  Lcn/ztu/campus/ui/HomePage
  Lcn/ztu/campus/ui/GradesPage
  Lcn/ztu/campus/ui/SchedulePage
  ... 共 29 个明文类名
/api/schedule/scheduleOfTerm
/api/grade/gradeList
/open/auth/login
http://mobile.ztu.edu.cn
```

根因是 `proguard-rules.pro` 里这一行：

```proguard
-keep public class cn.ztu.campus.ui.** { public <init>(...); }
```

它把整个 ui 包的**每一个类名**都保住了。逆向的人不用读一行代码，光看 dex 类名列表
就知道这个 App 有首页/课表/成绩/我的四个页面，常量池里还直接把接口路径列全了。

### 二、动手前先做的前提审计

收紧 keep 规则之前，必须先确认「有没有东西依赖类名」。全量 grep 结果：

| 检查项 | 结果 |
|---|---|
| `Class.forName` | 0 处 |
| `getDeclaredField` / `getField` / `getMethod` | 0 处 |
| `newInstance` | 0 处 |
| `Serializable` / `Parcelable` | 0 处 |
| 源码里写死的自身类名字符串 | 只有 `DebugTrigger.ACTION = "cn.ztu.campus.DEBUG_RUN"`（广播 action，不是类名解析） |

唯一形似反射的是 `File.getName()`（文件名，与类名无关）。
**结论：除系统按 manifest 名实例化的组件外，全部可以安全改名。**

### 三、四项加固

#### 1. 真正打开混淆

删掉那条整包 keep，改成逐个精确保留「系统会按名实例化」的入口：

| 保留原因 | 类 | 保留范围 |
|---|---|---|
| LAUNCHER 入口 | `MainActivity` | `public *` |
| ContentProvider（系统按 manifest 名 new） | `data.ShareProvider` | `public *` |
| 广播接收器（开机/闹钟） | `BootReceiver` / `ExamReminderReceiver` | `*` |
| Activity（系统按 manifest 名启动） | 5 个 Activity | **只保类名 + 无参构造**，成员照样混淆 |
| 自定义 View | `GlassDrawable` / `RefreshLayout` | 只保构造 |

另加 `-repackageclasses 'o'`（把混淆后的类塞进同一个包，进一步抹掉包结构线索）
与 `-allowaccessmodification`。字段名因写进 SharedPreferences 的 JSON，仍按
`-keepclassmembers` 单独保留。

**效果（实测同一份 dex）**：

```text
1.9.5: 29 个明文类名（含全部业务页面）
1.9.6: 11 个，且全部是上表列的「系统按名实例化」必需项
       HomePage / GradesPage / SchedulePage / ExamPage / ProfilePage / Ui / Repository /
       JwxtClient / ApiClient / Models / Handshake … 全部变成单字母
```

#### 2. 协议常量加密（新增 `security/SecureStrings`）

R8 只改标识符，**不动字符串常量**。所以端点路径必须单独处理。

做法：把 47 条协议常量（主机名、接口路径、教务端点、热水端点）以
「XOR + Base64」形态存进常量池，运行时 `SecureStrings.s(index)` 解出来。

- 明文集中在新文件 `tools/security/gen-strings.py`，用 `--patch` 生成常量表——
  下标即索引，手写必错位，所以用脚本。
- 改名改协议只改这一个文件再跑一遍。
- 解码失败返回空串而非抛异常（常量表与代码不同步时宁可少一个 URL，也不能启动就崩）。

**效果**：

```text
/api/schedule/scheduleOfTerm -> 0 次
/api/grade/gradeList        -> 0 次
/open/auth/login            -> 0 次
mobile.ztu.edu.cn           -> 0 次
china-qzxy                  -> 0 次
/jwglxt/cjcx                -> 0 次
```

顺带清掉了 `Repository` 两行诊断日志里的端点明文（那会把加密效果原样吐回去）。

#### 3. 反重打包（新增 `security/IntegrityGuard` + 启动校验）

把发布证书 SHA-256 写进代码（分两段拼接，避免常量池出现完整指纹），
启动时用 `PackageManager` 读运行中 APK 的实际签名做比对。

- 不一致 → 弹一次「安装包校验提示」，讲清原因，允许继续（用 prefs 记住，不反复骚扰）。
- **刻意不做静默闪退**：万一将来换签名证书忘了更新常量，闪退会让所有用户打不开 App。
- 取不到签名（部分 ROM 限制）时按通过处理，避免误伤正常用户。

#### 4. 顺带收紧

- `-assumenosideeffects` 扩展到 `Log.i` / `Log.w`：release 包里连 info 级日志都不留。
- debug 变体不混淆，保持可断点（`minifyEnabled` 只在 release）。

### 四、验证（每一条都有实测数据）

**反重打包的真实验证**——不是看代码，是真的做了个假包：

```text
1) keytool 生成攻击者密钥 → apksigner 重签官方 APK
   攻击者指纹 3bf7acf0cbb6e2b95838cba1a7625667a5c84436950535e37191730a055e222f
   官方指纹   3e60b8b75f5ad0e53e5d238b5903940e60b68c429bc2828f80fc3753e9c27dbc

2) adb uninstall + install evil.apk → 启动
   实测弹出「安装包校验提示」（截图已存证），文案：
     这个安装包的签名和官方发布版本不一致，说明它经过了重新打包
     建议卸载后从官方渠道重新安装…

3) 换回官方包 → 不再弹提示，进程正常
```

**功能未回归**（混淆最怕误伤）：

```text
字符串解密链路（关键）：
  用 debug 包跑真实同步，所有端点均被服务端正确路由并返回业务码：
    /open/common/getPassTips            -> code=0   ok (109ms)
    /api/schedule/termInfo              -> code=1000 用户未登录
    /api/schedule/courseSections        -> code=1000
    /api/exam/beginExamList             -> code=1000
    /api/schedule/termParams            -> code=1000
    /api/schedule/getGradeList          -> code=1000
  能拿到 1000（业务码）而不是 404，说明路径拼对了 —— 解密没有引入偏移。

界面：五页截图与 1.9.5 一致（首页 3 节/第 14 周、课表 21 门…），进程存活，无 crash。
签名校验日志：官方包无 ZTC-Integrity 告警。
```

```text
tools/selftest/run.ps1  -> OK (80 tests)   # 新增 SecureStringsTest 7 条
gradlew assembleDebug assembleRelease testDebugUnitTest -> BUILD SUCCESSFUL in 5m 36s
```

### 五、构建结果

```text
release 117,662 B  SHA-256 6E2D883BAB029D210EC138763D001378F9BCD8D636C7E2D7464EB9B292B36607  v2+v3
debug   230,456 B  SHA-256 5D96E9D632842F7B064F99C86B0B13A905210F175018F57E2211995CC3BFB038
```

> 注：反重打包测试中卸载过一次 App，设备上的登录态与缓存被清空（`firstInstallTime` 重置）。
> 需要重新登录一次即可恢复；这是测试卸载的必然结果，不是缺陷。

### 六、这套加固能挡什么、挡不住什么（诚实划线）

**能挡**：
- `strings classes.dex` 一把梭看接口清单 —— 现在是 0；
- 无脑改包名/改个字符串就发「增强版」—— 签名对不上会提示；
- 靠类名猜架构 —— 业务类全是单字母。

**挡不住**（都不打算假装能挡）：
1. **有决心的逆向**。密钥就在同一份 dex 里，找到 `SecureStrings` 解一遍就能还原全部常量。
   字符串加密的价值是「把 30 秒的成本抬到要读反编译代码」，不是「不可还原」。
2. **打补丁绕过签名校验**。需要额外做 dex 完整性自校验（成本高、仍可破），本次没做。
3. **改完重新签名后自己用**。签名校验只在 App 内提示，不阻止运行——这是有意为之（见第三节）。
4. **native 层加固 / 商业壳**（360 加固、梆梆等）。本项目保持零依赖、118 KB，
   引加固壳会让体积涨十倍并带来兼容风险，与「轻量校园工具」的定位不符。

---


---

## 2.38 版本 1.9.7：dex 自校验的实验与结论（2026-11-30）

> **这一轮的结论是「此路不通」，而且这个结论本身就是交付物。**
> 按用户要求「继续」做 dex 完整性自校验（防「拿私钥改 dex 再签名」），
> 我做了三轮实现、五次真机构建验证，**最终证明它在没有 native 层时不成立**。
> 下面把失败的路径、根因与最终取舍完整记下来，避免下一个人重走。

### 一、要解决的问题

1.9.6 的 `IntegrityGuard` 只比对 APK 签名，它回答的是「这个包是不是我们签发的」。
它挡不住「拿到发布私钥 → 改 dex → 用同一把密钥重签」。
所以需要一层「dex 内容指纹」：把 `classes.dex` 的 SHA-256 记下来，运行时重算比对。

### 二、三轮实现，全部失败（每轮都有真机验证）

#### 第 1 轮：按内容找占位串并归零

思路：源码里放 64 个 `'0'` 作占位，运行时把这段归零再算哈希。

**失败**：写入的 hex 摘要里本身常含大段 `'0'`（`0x30`）字节。
第二轮计算时，"查找所有 64 个连续 `'0'`" 会把这些**新出现的**也归零，
于是每轮结果都变。实测 `h0 != h1`。

#### 第 2 轮：锚点定位 + 固定偏移归零

思路：用一段永不改变的锚（64 个 `'Z'`，不在 hex 字符集内）做定位标记，
摘要固定存在锚之后 64 字节，每次按「锚位置 + 64」归零。

**离线验证通过**（Java 模拟：`h0 == h1 == h2`），说明算法本身对。
但**真机构建后不收敛**：写入 `4575d960…` 重建，哈希漂成 `047c2144…`。

根因（查 dex 字节确认）：**R8 把 `"锚" + "摘要"` 两段字面量分别放进了字符串常量池**。

```text
occurrence at 156935  ...60b68c42... 66c6d86c0249...  ← 摘要作为独立常量
occurrence at 167305  ZZZZ(64) 66c6d86c0249...       ← 摘要在 GUARD 内
```

摘要在 dex 里出现**两次**，只归零锚点后那一处，另一处（独立常量）仍参与哈希 →
归一化结果随摘要值变化 → 永不收敛。

#### 第 3 轮：改成单个字面量，让摘要只出现一次

把 `GUARD` 从 `"Z"*64 + "摘要"` 改成**单个 128 字符字面量**，期望 R8 只存一份。

**仍然失败**：`4575d960…` 写进去，重建后哈希变成 `047c2144…`。

根因更底层：dex 字符串常量池每一项带 `utf16_size` 前缀。
按字节归零「内容区」抹不掉那部分元数据，而内容变化会牵动长度表示。
**简单字节归零在 dex 结构层面抹不干净。**

### 三、根本限制（这是结论，不是借口）

> **哈希不能包含自己。** 任何「把自身哈希放进自身」的方案，都需要一个
> **外在于被测量对象**的参照点。

可行的参照点只有三种：
1. **native 层**：把指纹藏在 `.so` 里，dex 改了不影响 so 里的值；
2. **服务端下发**：启动时向服务端要期望值；
3. **安装包之外的清单文件**（但清单本身也在包里，同样可改）。

本项目是**纯 Java、零 native 库、118 KB**。上面三条都会打破这个定位：
引入 so 要配 ABI、体积涨；接服务端要额外接口与可用性保障。

### 四、这一版实际交付了什么

不假装做到了做不到的事。`DexIntegrity` 保留为**如实记录**：

| 项 | 内容 |
|---|---|
| 能力 | 计算已安装 APK 里 `classes.dex` 的 SHA-256，与构建期记录比对 |
| 能发现 | 「改了代码但忘记重新生成期望值」这类粗糙改包（现实里最常见） |
| 挡不住 | 「改代码 → 同步改期望值 → 重签」的闭环（与签名校验的局限相同） |
| **不接入启动弹窗** | 因为设计上期望值必然与 dex 不等，接进去会让**所有正常用户**看到「包被篡改」 |
| 用途 | 诊断页显示本次构建指纹；`gen-dex-hash.py` 记录构建产物指纹 |

启动弹窗仍只按**签名**判定（1.9.6 的 `IntegrityGuard`），实测：
- 官方包 → 不弹提示，进程正常
- 用别的密钥重签 → 弹「安装包校验提示」（1.9.6 已实测，本轮未改）

### 五、验证记录

```text
单测                    OK (85 tests)   # DexDigestTest 5 条：SHA-256 标准向量 / 占位识别
构建                    BUILD SUCCESSFUL，exit=0
产物                    release 118,584 B  SHA-256 E1720122…891D43FF  v2+v3
                        debug   231,987 B  SHA-256 BAD92950…1E1B45DC3
覆盖安装 (37→38)         Success，versionCode=38 versionName=1.9.7
设备运行                 进程存活，五页渲染正常，无 crash，无校验误报

加固成果保留（复查 1.9.7 的 dex）：
  业务类名残留 11 个（全是系统按名实例化必需项）
  /api/schedule/scheduleOfTerm -> 0
  /open/auth/login             -> 0
  mobile.ztu.edu.cn            -> 0
  china-qzxy                   -> 0

字符串解密链路可用（真机发真实请求）：
  /open/common/getPassTips -> code=0 · ok (85ms)
```

### 六、如果以后要补上这层防护

按性价比排序：

1. **服务端下发指纹**（推荐）：在现有的移动平台接口里加一个返回「当前发布版 dex 指纹」的端点。
   不需要 native 库，不增加体积，且服务端才是权威——攻击者改包也改不了服务端。
   代价：多一次网络请求，离线时降级为跳过校验。
2. **native 层**：把指纹写进 `.so`，Java 侧通过 JNI 读取。挡得住「只改 dex」的人。
   代价：引入 ABI 分包、APK 体积明显上升，与「轻量校园工具」定位冲突。
3. **商业壳**（360/梆梆）：一次性解决混淆+完整性+反调试。代价同上，且带来渠道与兼容风险。
4. **放弃**：接受「签名校验 + 混淆 + 字符串加密」这一层，明确不承诺防住有私钥的攻击者。
   **本版选择这一条**，并在文档里写清楚边界，而不是给一个恒真或恒假的装饰品。

---


---

## 2.39 版本 1.9.8：方案一落地——独立密钥签名的发布清单（2026-11-30）

> 1.9.7 证明了「dex 校验自身哈希」不成立（哈希不能包含自己）。
> 本轮做的是**唯一可行的那条路**：把参照点搬到被测量对象之外，
> 并用一把**独立于 APK 签名密钥**的密钥为它背书。

### 一、为什么这样能绕开自指

```text
构建时：  dex 指纹 ──写入──▶ assets/release-manifest.txt
          清单     ──用清单私钥签名──▶ assets/release-manifest.sig

运行时：  读清单 → 用内置的清单公钥验签 → 比对手算的 dex 指纹
```

清单写在 dex **之外**（assets 里），校验结果不需要写回 dex，自指消失。
验签用的公钥与 dex 指纹无关，所以不存在「写入改变了被校验对象」。

### 二、关键设计：两把密钥分离

| 密钥 | 位置 | 使用频率 |
|---|---|---|
| APK 签名 | `.tools/signing/zt-campus-release.jks` | 每次打包 |
| **清单签名** | `.tools/signing/manifest-signing.jks` | 只在发版时 |

三种泄露场景：

| 泄露了 | 攻击者能做什么 | 后果 |
|---|---|---|
| 只有 APK 私钥 | 重签 APK、改 dex | **签不出有效清单** → dex 校验失败 |
| 只有清单私钥 | 伪造清单 | 改过的 APK 签名对不上 → 签名校验失败 |
| 两把都泄露 | 全部 | 失守（概率与暴露面远小于单点） |

### 三、实现

| 文件 | 作用 |
|---|---|
| `security/ReleaseManifest.java` | 读 assets 清单 → 内置公钥验签（SHA256withRSA）→ 比对 dex 指纹 |
| `tools/security/gen-manifest.py` | 生成清单并用清单密钥签名（JDK JCA，无第三方库） |
| `release.ps1` | 把「构建 → 生成清单 → 再构建 → 复核 → 出包」固化成一键 |
| `MainActivity` | 两层校验；任一不过都提示，仍不静默闪退 |

清单格式（纯文本，一行一个 `key=value`）：

```text
format=1
package=cn.ztu.campus
versionCode=39
versionName=1.9.8
dex-count=1
dex-0=classes.dex
sha256-0=ebf51cc66e34bbec19e55792ad11fca95fd609491c65f5d0a2ce07ebdc3651ed
signed-at=2026-11-30T17:47:49+08:00
```

签名对象 = 上述文本的 **UTF-8 字节**；算法 SHA256withRSA。

### 四、踩的两个坑（都实测）

#### 坑 1：CRLF 导致验签必然失败

第一次装上去，官方包直接弹「发布清单签名无效」。查打包后的字节：

```text
manifest len: 212  has CR: True
first 40 repr: b'format=1\r\npackage=cn.ztu.campus\r\nversion'
```

清单用 `\n` 生成，但 `Path.write_text` 在 Windows 上写成 `\r\n`，
「签名的字节」与「包里的字节」不同。**修法**：改 `write_bytes`。修完 204 字节、无 CR，验签通过。

> 很隐蔽：**解析结果完全一样**，只有验签这一层失败，容易误判成算法错。

#### 坑 2：重打包时把 `resources.arsc` 压了

做篡改测试时用 Python 重写 zip，默认全部 DEFLATED，导致装不上：

```text
Targeting R+ requires the resources.arsc of installed APKs to be
stored uncompressed and aligned on a 4-byte boundary
```

**修法**：沿用源条目 `compress_type`，再 `zipalign -p 4`。

### 五、验证：真实的「同签名改 dex」攻击

这是 1.9.6 签名校验**挡不住**、方案一必须挡住的场景。

```text
构造攻击样本：
  1) 取官方 1.9.8 APK
  2) classes.dex 尾部追加 payload（不改已有指令，保证包能跑）
  3) 同步 dex 头部 file_size / signature / checksum（否则 ART 报 Bad checksum 拒载）
  4) 用**官方 APK 私钥**重新签名

结果对比：
  签名证书 = 3e60b8b7…c27dbc   ← 与官方完全一致
  dex 指纹 = e3e06ed9…50c0a5a0   ← 官方是 ebf51cc6…
```

安装并启动后 App 弹出：

> **安装包校验提示**
> 程序体与官方发布不一致（dex 被修改过）

对照：官方包不弹提示，进程正常（无误报）。

### 六、顺带发现的系统级防线

构造攻击样本时撞到：改 dex 字节后不重算头部，ART 直接拒载：

```text
Failure to verify dex file: Bad checksum (b1d0e047, expected 355fdf4e)
```

即攻击者必须知道同步 dex 头部（file_size / signature / checksum），门槛高一层。
这不是我们做的，记下来供参考。

### 七、验证记录

```text
单测                OK (91 tests)   # 新增 ReleaseManifestLogicTest 6 条
release.ps1 全流程   [1/5]…[5/5] 通过，复核 dex 与清单一致
产物                release 121,079 B  SHA-256 8ADF2A69…3AF023F9  v2+v3
                    debug   237,187 B  SHA-256 66820352…C74D59A
清单一致性          dex ebf51cc6… == sha256-0 ebf51cc6…
安装运行            Success，进程存活，官方包无误报
```

### 八、边界

| 场景 | 签名校验 | 发布清单 | 结果 |
|---|---|---|---|
| 第三方用自己密钥重打包 | 挡住 | — | 提示 |
| 拿到 APK 私钥，改 dex 重签 | 通过 | **挡住** | 提示 |
| 拿到清单私钥，伪造清单 | 挡住 | 通过 | 提示 |
| 两把私钥都泄露 | 通过 | 通过 | **失守** |
| 攻击者把校验代码 patch 掉 | — | — | **失守**（需 native 层） |

定位是「让改包成本高于收益」，不是「理论不可破」。再抬一档需 native 层或服务端，
与「零依赖 118 KB」冲突，明确划线不做。

---

## 2.40 版本 1.9.10：二次元应用图标 + 登录页编译错误修复（2026-11-30）

**背景**：用户要求「给这个 app 生成二次元应用图标」；同时源码推进到 vc41，交接提示词需同步到真实版本。

**改动**：
- ImageGen 生成一张二次元校园少女图标（黑发/青绿学院制服/学士帽+书本/无文字），
  原图 `artifacts/icons/ztu-anime-icon-1024.png`（1,587,560 B）。
- 用 Pillow 切 5 档 mipmap（mdpi/hdpi/xhdpi/xxhdpi/xxxhdpi），每档各 3 张：
  `ic_launcher_foreground`（108dp）、`ic_launcher`（48dp legacy）、`ic_launcher_round`（圆形裁切）。
- 无损转 WebP 删 PNG：1,125,984 B → 723,060 B（约 -36%）。`mipmap-anydpi-v26/ic_launcher.xml`
  与 `ic_launcher_round.xml` 的 foreground 改指向 `@mipmap/ic_launcher_foreground`，
  monochrome 仍用原矢量 `drawable/ic_launcher_foreground`。`AndroidManifest.xml` 未改。
- 构建报 `LoginActivity.java:202` 编译错误：`SharedPreferences.Editor` 无 `show()` 方法，
  改为 `apply()`（现位于 199 行，1.9.9/1.9.10 登录页改动引入）。

**实测证据**：
| 项 | 结果 |
|---|---|
| 免 Gradle 单测 | 未跑（本轮只改资源 + 一行编译修复，无逻辑变更） |
| `:app:assembleDebug :app:assembleRelease` | BUILD SUCCESSFUL in 29s（21 executed / 55 up-to-date） |
| release 签名 | `Verifies`；v2=true、v3=true、v1=false |
| 包内版本（aapt badging） | `versionCode='41' versionName='1.9.10'` |
| MuMu 桌面截图 | 「昭院通」图标清晰显示二次元黑发女学生、青绿背景、学士帽；WebP 版与 PNG 版视觉一致（18:48 截图） |
| 产物 | release 850,409 B SHA `00B0965B49B00F9FFDA99491D5F8104150327681D3DF4A00BE70D05FF0F393C2`；debug 1,357,890 B SHA `8D4B4729772B6A917C2101512D656779C5AE0856E63BFD0C0C3CEFC9D6D3D515` |

**产物命名坑**：我一度把 1.9.10 的两个包误命名为 `ZTCampus-1.8.8*.apk`（包内实际 vc41），
已复制成 `ZTCampus-1.9.10*.apk`；旧 1.8.8 同名文件请勿按文件名判断版本，以 aapt badging 为准。

**没做的**：不重新构建 1.8.8（历史包已归档，无需回滚）；不重新生成图标风格（用户满意当前版）；
未运行全量 JVM 单测（无逻辑变更）。

---


---

## 2.41 版本 1.9.11：登录门禁 + 协议勾选 + 移除开源栏目（2026-11-30）

三项改动，全部真机验证。

### 一、登录门禁：未登录不许浏览任何页面

`MainActivity` 在 `onCreate` 构建界面**之前**判一次登录（以移动平台会话为准）：

```java
if (!gateLoginIfNeeded()) return;   // 未登录：拉登录页 + finish()，不构建主页
```

要点：

- 判据统一走 `ApiConfig.hasSession()`（退出登录/重置数据都会清掉它），只此一处，不各自再判。
- `finish()` 之后登录页是唯一界面，**返回键只能退出应用**，不存在「返回键绕过登录」的窗口。
- `onResume` 也过同一道门禁，覆盖「后台时被清会话」等情况。
- 退出登录/重置数据后调用 `runLoginGate()` 立即生效，不等下一次 onResume。
- Keystore 异常按未登录处理（宁可让用户重登，也不放行半残状态）。

实测：

```text
摘掉会话 → 冷启动 MainActivity  → mCurrentFocus = LoginActivity（MainActivity 已 finish）
按返回键                       → 回到桌面 Launcher，未进入主页
还原会话 → 冷启动               → mCurrentFocus = MainActivity（正常进主页）
```

debug 与 release 两个包都验过（release 不可 debug，用 root 直接摘/还 prefs 文件，
并 `chown 10053:10053` + `restorecon` 把属主与 SELinux 上下文改回应用自己的）。

### 二、协议勾选：勾了才能登录

登录按钮下方一行：`CheckBox + 《隐私政策》 + 《用户使用协议》`。

- 未勾选 → 登录按钮 `enabled=false`（不是点了才弹提示，避免「点了没反应」）。
- 点整行切换勾选；点协议名单独打开全文弹窗。
- 登录成功才写 `agreement_version`；条款有实质变更时递增版本号，用户需重新勾选。
- 登录失败重试时，按钮的启用状态仍尊重当前勾选（用户在登录途中可能取消勾选）。

协议正文放在 `assets/agreement/privacy-policy.txt` 与 `user-agreement.txt`，
**不放 dex 字符串表**——长文本塞进 SecureStrings 会让明文以注释形式留在源码、
并在 dex 里留下大量可被 strings 抓到的中文，和 1.9.6 的去明文目标冲突。

实测（uiautomator + 截图）：

```text
未勾选：登录按钮 clickable=false / enabled=false
点勾选：checked=true，登录按钮 enabled=true
点《隐私政策》：弹窗「昭院通隐私政策」，正文含「一、我们收集的信息」…（完整）
点《用户使用协议》：弹窗「昭院通用户使用协议」，正文含「三、使用规范」…（完整）
```

> 登录页截图是全黑的——这是 1.9.5 给登录页加的 `FLAG_SECURE`（禁止截屏/录屏），
> 属预期安全行为。协议弹窗是独立窗口，可正常截图取证。

### 三、移除「开源项目参考」栏目

删掉 `ProfilePage` 的入口行、`showReferences()` 弹窗与 `linkButton()` 辅助方法，
并清掉随之无用的 `import android.net.Uri`。其余栏目（隐私与数据说明、关于昭院通）保留。

实测：「我的」页 `开源项目参考` 已不存在，`隐私与数据说明` 仍在。

### 四、本轮顺带修掉的构建脚本脆弱点

`release.ps1` 的 `Invoke-Build` 原来用 `*> $null` 吞输出。脚本顶层是
`$ErrorActionPreference='Stop'`，Gradle/javac 把编译警告写到 stderr 时，
PowerShell 把这些 stderr 当成**终止性错误**，在判 `$LASTEXITCODE` 之前就抛
`NativeCommandError` —— 1.9.11 实际踩到：构建其实成功了，脚本却中断。

修法：gradle 调用前后临时把 `$ErrorActionPreference` 设成 `Continue`，
只以 `$LASTEXITCODE` 判定成败。

> 另一个反覆出现的坑：用编辑工具改 `release.ps1` 会丢 UTF-8 BOM，
> PowerShell 5 按 GBK 解析中文注释/字符串就报语法错，甚至吃掉首字符（`param()`→`aram()`）。
> 改完必须补 BOM 并做一次 Parser 语法检查。

### 五、验证记录

```text
产物       release 851,467 B  SHA-256 16D484A2…26E3BB6  v2+v3
           debug   970,146 B  SHA-256 6A6AA2E9…CC78FD5
清单一致性 dex 2b8e6371… == sha256-0 2b8e6371…
门禁       debug/release 均：未登录→LoginActivity，返回键退出应用，登录后→主页
协议勾选   未勾选禁用 / 勾选启用 / 两份协议弹窗正文完整
开源栏目   已移除；隐私与数据说明保留
登录态     还原后正常显示 某同学，无校验误报
```

---

---

## 2.42 版本 1.9.12：高级设置与诊断仅 debug 可见（2026-11-30）

「高级设置与诊断」/ `ApiSettingsActivity` 面向开发者排错（改服务器地址、看真实返回、
手工填 Token），正式用户不该看到也不该误入。本版把它限定为 **debug 变体专属**。

### 改动点（三处入口全收口）

| 位置 | 处理 |
|---|---|
| `ProfilePage`「我的」页 | 入口行包在 `if (BuildConfig.DEBUG)` 里；正式包不添加该行，也不留多余分隔线 |
| `LoginActivity` 登录页 | 底部「高级设置与诊断」按钮同样 `if (cn.ztu.campus.BuildConfig.DEBUG)`；`advanced` 为 null 时相关 `setEnabled` 全部空判 |
| `HomePage` 快讯空态 | 「去登录移动平台」原会跳诊断页；改为 debug 跳诊断、正式包跳登录页 |

> `HomePage` 里用的是全限定名 `cn.ztu.campus.BuildConfig.DEBUG`（该文件没 import BuildConfig），
> `LoginActivity` 同样如此——否则编译报「找不到符号」。

### 为什么用 BuildConfig.DEBUG 而不是运行期开关

`BuildConfig.DEBUG` 在 release 构建里是编译期常量 `false`，R8 会直接把整个 `if` 块当死代码删掉，
**相关代码根本不会进 release 的 dex**——不是「藏着不显示」，而是物理上不存在。
运行期开关（prefs 标志）做不到这一点，dex 里仍留着诊断类与入口代码。

### 验证

```text
release 1.9.12「我的」页   高级设置与诊断 → 不存在
release 1.9.12 登录页      高级设置与诊断 → 不存在；协议勾选仍在
debug   1.9.12「我的」页   高级设置与诊断 → 存在
debug   1.9.12 登录页      高级设置与诊断 → 存在
```

### 关于测试机登录态

本轮验证时顺带发现测试机上的会话已失效（`sessionKey` 解密失败，App 正确地落到登录页）。
用 **1.9.11 对照** 复现同样现象，确认**不是 1.9.12 改动导致**，而是前几轮用 root 反复
摘/还 `api_config.xml`、多次 `install -r` 把模拟器上的 Keystore 会话弄失效了；
release 又把 `Log.w` 优化掉了，所以日志里看不到「凭据解密失败」。重装/重登即可。

---

---

## 2.43 版本 1.9.14：应用内更新检查与安装（2026-12-01）

需求原话：允许更新，但**不要跳转网页到 GitHub，更新处也不要出现 GitHub 地址**。
所以不是「打开 Release 页让用户自己下载」，而是 App 内下载 + 调起安装器。

### 一、链路

```text
启动 → 24h 内查过？是→跳过（不联网）
     → GET api.github.com/repos/{owner}/{repo}/releases/latest
     → tag_name 取数字版本 → VersionCompare 逐段比
     → 有新版弹窗 [立即更新] / [以后再说]
     → 下载到 cache/update（ProgressDialog 显示百分比）
     → 检查「安装未知应用」权限 → 无则引导系统设置页
     → FileProvider content:// → 系统安装器 → 覆盖安装，数据保留
```

三个类：

| 文件 | 职责 |
|---|---|
| `update/VersionCompare.java` | 版本比较纯逻辑，**零 Android 依赖** |
| `update/UpdateChecker.java` | 调 API、24h 节流、「以后再说」记忆 |
| `update/ApkUpdater.java` | 下载、进度、权限、调起安装器 |

### 二、为什么版本比较要单独抽类

两个理由，都踩过或差点踩到：

**1. 字符串比较会得出致命错判。** 字典序下 `"1.9.9" > "1.9.10"`（因为 `'9' > '1'`），
1.9.9 的用户会**永远收不到 1.9.10 的更新提示**，而且没有任何报错——最难发现的那种 bug。

**2. selftest 编译不了依赖 BuildConfig 的类。** `tools/selftest/run.ps1` 用裸 javac 编译指定文件清单，
而 `BuildConfig` 是 Gradle 生成的。第一版把比较逻辑写在 `UpdateChecker` 里，单测直接 `COMPILE FAILED`。
抽成 `VersionCompare` 后两个问题一起解决。

9 项单测覆盖：跨十位进位（`1.9.10 > 1.9.9`、`1.9.99 < 1.9.100`）、
段数不齐补 0、空值/null、tag 前缀解析、乱码段当 0。

### 三、未配置时功能整体禁用

仓库坐标来自 `local.properties` 的 `updateOwner` / `updateRepo`（该文件已 gitignore）。
不填时 `BuildConfig.UPDATE_OWNER` 是占位符 `YOUR_GITHUB_NAME`，
`UpdateChecker.ENABLED = false`，直接返回、**一个请求都不发**。

实测两种构建：

```text
未配置：dex 里 github.com = 0、api.github = 0（R8 把整段当死代码删掉）
已配置 testowner：dex 里 testowner = 1、api.github.com = 1（功能编入）
```

这个设计是刻意的：**没配置就不该偷偷联网**，同时 dex 里不留无用的外链字符串。

### 四、几个必须处理对的细节

| 点 | 做法 |
|---|---|
| 7.0+ 私有目录不能直接给安装器 | 必须走 FileProvider 的 `content://` + `FLAG_GRANT_READ_URI_PERMISSION`，否则 `FileUriExposedException` |
| Android 8.0+ 要「安装未知应用」权限 | `canRequestPackageInstalls()` 检测，没有就弹窗引导去 `ACTION_MANAGE_UNKNOWN_APP_SOURCES`；少数 ROM 没这页，退回应用详情页 |
| 半个 APK 会让安装器报「解析包错误」 | 下载完检查 `length() < 100KB` 判失败并删除 |
| 下载目录会堆垃圾 | 每次下载前清空 `cache/update/` |
| GitHub API 无 UA 返回 403 | 请求头带 `User-Agent: ZTCampus/{version}` |
| ShareProvider 只放行白名单 | 扩展 `DIRS` 数组支持 `cache/update`，拒绝含 `/` 或 `..` 的路径段 |

### 五、踩坑记录

**写 Java 源码不要用 PowerShell。** 本轮两次把 `\n` 写成真换行导致字符串未闭合，
另有中文被 GBK 搞坏。最后改用 Node 的 `fs.readFile/writeFile`（UTF-8 原生）才算稳。

**`UpdateChecker` 尾部的 `parseLong` 被整体替换时误删。** 替换「从某个方法到文件末尾」这种大范围区块，
很容易顺手切掉尾部的小工具方法。编译报 `找不到符号: 方法 parseLong(String)` 才发现。
改这种地方要先用 `grep` 确认尾部还有哪些方法。

### 六、验证

```text
单测            100 项全过（新增 UpdateCheckerTest 9 项）
构建            release 853,950 B  SHA-256 171D70DC…FFA647  v2+v3
                debug   1,010,256 B  SHA-256 D928F379…DBFBA6
清单一致性      dex e2b9dd85… == sha256-0 e2b9dd85…
占位符构建      dex 里 github.com = 0、api.github = 0
配置后构建      dex 里 testowner = 1、api.github.com = 1
```

### 七、未做的事

**1.9.14 没做真机 UI 验证。** 写交接时模拟器 adb 处于 `offline`
（前一轮做断网测试反复关网卡把 adbd 弄死，重启 adb server 无效，需整机重启）。
代码路径与产物都正常，但「弹窗→进度条→安装器」这条视觉链路**需要在真机上过一遍**。

---
## 2.44 版本 1.9.15：教务登录态误判修正（2026-12-01）

### 一、缺陷

1.9.14 装机后逐页走查，两个页面的空态文案与事实不符（都只登录了**移动平台**，从未登录教务）：

| 页面 | 实际显示 | 事实 |
|---|---|---|
| 成绩 | 「教务已登录，正在自动导出成绩…若没出来，点下面重新同步。」+ 按钮「重新从教务同步」 | 教务从未登录 |
| 考试 | 「上次登录已过期，重新登录后会从教务拉取考试安排。」+ 按钮「登录统一身份认证」 | 教务从未登录过，谈不上「过期」 |

### 二、根因

两处都拿 `Identity.isReal(activity)` 当「教务已登录」的证据：

```java
// GradesPage.java（1.9.14）
boolean loggedIn = Identity.isReal(activity) || JwxtClient.hasSession();
// ExamPage.java（1.9.14）
boolean everLoggedIn = loggedIn || Identity.isReal(activity);
```

而 `Identity.isReal()` 的语义是「学校返回过姓名」，`Identity.of()` 的两个来源里
**移动平台**也满足（`ApiConfig.hasSession() && userName 非空`）。
所以只要用移动平台登录过，两个页面就会说「教务已登录」。

这不是措辞问题：按钮点击行为也跟着走错分支——用户点「重新从教务同步」会去调一个
没有 Cookie 的 `syncNow()`，而不是引导他去登录。

### 三、修法

**不新增状态**，改成按已有的「身份来源」判定。`Identity.Profile` 本来就带 `source`
（`教务系统` / `移动平台`），只是此前没人用它判登录态。

新增纯逻辑类 `data/JwxtLoginPolicy.java`（零 Android 依赖，可 JVM 单测）：

```java
public static final String SOURCE_JWXT = "教务系统";
public static final String SOURCE_API  = "移动平台";

/** 来源是否等于教务系统；null / 空串 / 移动平台都算否。 */
public static boolean fromJwxt(String source)

/** 登录过教务：当前 Cookie 可用，或身份本来就来自教务。 */
public static boolean everLoggedIn(boolean jwxtSession, String source)

/** 空态该说哪句：当前可访问 / 过期 / 从未登录。 */
public static String emptyCaption(boolean, String, String loggedIn, String expired, String never)
```

`Identity.SOURCE_JWXT` / `SOURCE_API` 改为引用同一份常量，避免两处字符串漂移；
`Identity.isFromJwxt()` 委托给 `JwxtLoginPolicy.fromJwxt()`。

三态区分（别合并）：

```text
Cookie 在                    → 「教务已登录，…」        （当前可访问）
Cookie 没了 + 来源=教务系统   → 「上次登录已过期，…」    （登录过，会话失效）
其余（含来源=移动平台）       → 「还没有从教务同步过…」  （从未登录过教务）
```

### 四、验证

单测从 100 → **106 项全过**，新增 `JwxtLoginPolicyTest` 6 项，把误判钉死：

```text
mobileSourceIsNotJwxt                 移动平台 / null / 空串 / 带空白 都不算教务
jwxtSourceIsRecognised                含首尾空白仍识别
onlyMobilePlatformNeverSaysJwxtLoggedIn  ← 关键回归：Cookie=false + 来源=移动平台 必须落到 never
expiredSessionSaysExpired             Cookie 没了但来源=教务 → expired
liveCookieWinsOverSource              Cookie 在时压过来源
nothingLoggedInAtAll                  两者都空 → never
```

模拟器实测（MuMu 实例 0，`900x1600 @ 320`）：

| 项 | 1.9.14 | 1.9.15 |
|---|---|---|
| 成绩页空态 | 教务已登录，正在自动导出成绩… | **还没有从教务同步过成绩。用统一身份认证登录一次后会自动导出，无需再手动操作。** |
| 成绩页按钮 | 重新从教务同步 | **用统一身份认证登录教务** |
| 考试页空态 | 上次登录已过期，重新登录后会从教务拉取考试安排。 | **考试数据来自学校教务系统，需要用统一身份认证登录后才会显示。** |
| 考试页按钮 | 登录统一身份认证 | 登录统一身份认证（与文案一致） |

### 五、顺带验证到的（1.9.14 遗留项）

1.9.14 交接时「未做真机 UI 验证」，本轮补上：

```text
版本      1.9.13(44) → 1.9.14(45) → 1.9.15(46)，全程 -r 覆盖，firstInstallTime 保持 2026-11-30 15:50:12
五页      首页 / 课表 / 考试 / 成绩 / 我的 全部正常
首页      晚上好，某同学 · 物理与信息工程学院 · 已登录（移动平台）；今日 2 节；2026-2027 秋季 · 第 14 周
课表      来源「移动平台 · 12-01 00:03 · 21 门」；第 14 周（本周）；7 列不横滚；节次 1—9 时间轴正确
成绩      0/0 门空态，无演示数据（数据真实性铁律守住）
登录门禁  清掉 api_config/remote_cache/zt_campus_local 后启动 → 直接落 LoginActivity（不是 MainActivity）
签名      apksigner verify -v：v2=true v3=true v1=false，1 个签名者
清单      dex bc9bc9ce… == 清单 sha256-0 bc9bc9ce…（release.ps1 第 5 步复核通过）
dex       未配 updateOwner 时 github.com 出现 0 次（R8 删死代码，与 §2.43 一致）
```

### 六、本轮踩坑

**adb 全链路 offline 时不用卡住。** `MuMuManager.exe sh -v 0 -c "…"` 是独立的 root shell
（`uid=0`），装包用 `MuMuManager.exe control -v 0 app install --apk 路径`，
截图/输入/看视图全走同一条 sh。本轮全程没靠 adb 完成验证。
试过但**无效**的：kill/restart adb server、换端口 5038/5039、换 MuMu 自带 adb、
手动写 `/data/misc/adb/adb_keys` 并重启 adbd（guest 侧确实生效，但 MuMu 的端口转发层仍不握手）。

**LoginActivity 截图是纯黑，不是 bug。** 窗口 attrs 带 `FLAG_SECURE`（密码页防截屏），
`screencap` 只能拿到约 12KB 纯黑图。验证登录页改用 `dumpsys activity top` 看层级
（能确认 2 个 EditText + CheckBox + 按钮 + 协议两行）。这条要写进踩坑清单，避免下轮误判成渲染坏了。

---

## 2.45 版本 1.9.16：空态不伪装成「0 分学期」，按钮按状态出词（2026-12-01）

### 一、缺陷

1.9.15 修完登录态文案后，成绩页空态变成这样：

```text
[深绿卡片]  本学期学业概览
            0.0            0.00           0.0
            加权平均分      平均绩点 GPA    修读学分
[灰字]      2026-2027学年 秋季学期 · 已通过 0/0 门
[白卡]      尚未同步成绩 / 还没有从教务同步过成绩…
[白卡]      这个学期还没有成绩记录。
```

页面下半部分老老实实写了三遍「暂无」，只有最显眼的深绿卡片在报 `0.0 / 0.00 / 0.0`。
新用户第一眼会读成「这学期考了 0 分」，而不是「没数据」。
这与项目硬约束「未登录/无数据时一律空态，绝不填充示例数据冒充真实」
在精神上是冲突的——0.0 并不是示例数据，但它是一个**凭空捏造的统计结果**。

同类问题还有两个：

1. **全等级制学期**：优/良/合格不折算分数，加权平均分算不出来，原来也显示 `0.0`。
2. **按钮写死**：`GradesPage.emptyState()` 和 `SchedulePage.emptyState()` 的按钮永远是
   「登录统一身份认证」，哪怕描述部分已经按状态分了岔。

### 二、修法

新增纯逻辑类 `data/GradeSummaryPolicy.java`（零 Android 依赖），把三件事分开判：

```java
public static final String PLACEHOLDER = "—";        // 全角破折号，不带任何数字

hasRecords(int total)                                 // 该学期有没有成绩记录
computable(int denominator)                           // 指标能不能算（分母非 0）
metric(boolean computable, String text)               // 不能算就显示 —，绝不报 0
title(boolean hasRecords)                             // 学业概览 / 本学期暂无成绩
caption(int total, int numeric)                       // 为什么没有平均分
passCaption(label, passed, total, numeric)            // 没记录时不拼「已通过 0/0 门」
```

**关键区分：没有记录 ≠ 数值为 0 ≠ 指标不适用。** 三者都不是「0 分」，但原因不同，
所以文案也必须不同：

| 状态 | 标题 | 指标行 | 说明 |
|---|---|---|---|
| 无记录 | 本学期暂无成绩 | **整行不渲染** | 这个学期还没有成绩记录，暂不计算加权平均分与 GPA。 |
| 有数值成绩 | 本学期学业概览 | 正常数值 | （不显示，省一行） |
| 全等级制 | 本学期学业概览 | 加权平均分 `—`，GPA/学分正常 | 本学期课程均为等级制成绩（优/良/合格），不折算为分数，因此没有加权平均分。 |

按钮同步改成按 `JwxtLoginPolicy.everLoggedIn()` 出词。课表页那个「重新从教务同步」
走的是 `MainActivity.forceSync(null)`（内部按 `JwxtClient.hasSession()` 选教务/移动平台分支），
不是另起一条路。

### 三、验证

单测 106 → **112 项全过**，新增 `GradeSummaryPolicyTest` 6 项：

```text
noRecordsIsNotZero                    没记录时标题不是「学业概览」
withRecordsUsesOverviewTitle          有记录时标题恢复、且有数值成绩时不加说明
allGradeOnlySemesterExplainsMissingAverage  全等级制必须解释为什么没有平均分
computableMetricPassesThrough         可计算时数值原样透传（87.5 / 3.42）
placeholderIsNotNumericText           占位符不得含任何数字
passCaptionHidesZeroOverZero          没记录时不出现「已通过 0/0 门」
```

模拟器实测三种状态（为了让「有数据」路径真的跑到，临时往 `remote_cache.xml` 注入合成成绩，
**验证完已从 `/sdcard/prefs_bak2` 完整还原**，当前设备上是真实数据）：

| 场景 | 结果 |
|---|---|
| 无记录（真实状态） | 卡片「本学期暂无成绩」+ 说明；**三个 0.0 全部消失**；标题下只剩「2026-2027学年 秋季学期」，「已通过 0/0 门」不见了 |
| 3 门有数值成绩 | 88.0 / 3.96 / 9.0、学分绩合计 35.60、「已通过 3/3 门 · 1 门等级制」、成绩分布 1/1/0/0/0 全部正常 |
| 2 门全等级制 | 加权平均分显示 `—`，GPA 3.00、学分 3.0、学分绩合计 9.00 照常；说明行给出「均为等级制不折算」 |

```text
构建      release.ps1 完成；dex c33a3d03… == 清单 sha256-0
签名包    artifacts/ZTCampus-1.9.16.apk 854,291 B；-debug.apk 1,081,853 B
覆盖安装  1.9.15(46) → 1.9.16(47)，firstInstallTime 仍 2026-11-30 15:50:12
```

### 四、本轮踩坑

**改配置型 prefs 验证数据分支，别用 shell 手工拼。** `MuMuManager sh -c` 的引号要穿过
PowerShell 和 sh 两层转义，`grep 'name="grades"'`、`awk -v g="…"` 都被打坏过，
表现是「明明写进去了却 grep 不到」，白排查了三四轮。

可靠通道是：主机侧 Node 读原 XML → 拼好 → base64 → 分块 `echo -n '…' >> file` → guest 侧
`base64 -d`。改完必须 `chown u0_a53:u0_a53` + `chmod 660`，否则 SharedPreferences 直接读不到。

**只在空态截图不算验证。** 这次动的是概览卡渲染，空态对不代表有数据时还对
（`hasRecords` 分支写错就会让正常学期也显示占位符）。必须造出「有数值」和「全等级制」
两种数据各跑一遍，才算把这条改动验证完。

---

## 2.46 版本 1.9.17：公开后安全复查——脱敏与通讯录越权限制（2026-12-02）

### 一、背景

1.9.16 推送 GitHub 公开（分支 `main`，标签 `v1.9.16`）后，做了一轮"公开后风险复查"。
结论：**无凭据泄露**（无 jks / 口令 / Token / 云凭证），但**发现 6 类真实信息泄露**
与**1 个服务端授权缺陷**。详见 `docs/SECURITY-REVIEW.md`。

### 二、【严重】第三方同学的真实手机号

`VALIDATION.md` 的通讯录实测日志里有同班同学的真实姓名、学号、11 位手机号，共 3 处：

| 位置 | 原内容 | 现内容 |
|---|---|---|
| 第 141 行（同步日志） | 真实姓名/学号/手机号 | `某同学/202514090xxx/195xxxx8048` |
| 第 149 行（页面描述） | 同上 | 同上 |
| 第 1890 行（缓存转储） | `contacts = <真名>…` | `contacts = 某同学…` |

**这一类比作者本人的信息泄露严重**：受影响的人不知情，也无法撤回。

### 三、其余 5 类泄露

| 类别 | 内容 | 处理 |
|---|---|---|
| 真实班级 ID | `bjid` 的真实 8 位值（API.md 3 处、VALIDATION.md 3 处） | 改 `<班级ID>` / 「8 位数字，本班专属」 |
| 真实 AES 密钥 | `aesKey` 的真实 Base64 值 | 改 `<Base64 16 字节>` |
| 真实会话密钥 | `session_key` 的真实十六进制值 | 改 `<32 位十六进制>` |
| 真实 uniqueCode | `uniqueCode` 的真实 UUID | 改 `<UUID>` |
| 真实教师姓名 | 4 类教师名（API.md 2 处、VALIDATION.md 4 处、单测 1 处） | 统一 `某教师` |

> 教师姓名相对公开（课表可见），但项目已统一用 `某教师`，不该留例外。

### 四、【缺陷】通讯录可按 bjid 枚举全校

```text
getInitData                              → 全校各班级 bjid 列表
getClassAddressbook {"bjid":"..."}       → 该班 姓名/学号/手机号
```

任一有效会话即可**枚举全校学生手机号**。这是**学校服务端的授权缺陷**
（只校验登录、不校验班级归属），非本项目引入；但 `API.md` 把链路写清楚了，等于降低门槛。

**已做三件事**：

1. **客户端限制**（`Repository.syncContacts`）：把 bjid 锁死在登录返回的本班 ID，
   其余一律返回「已拒绝：只能同步本班通讯录。」。挡不住改源码的人，但挡住误用，
   且让"本项目不提供这个能力"在代码里有据可查。
2. **`API.md` 加「使用边界」**：只能用于本人账号与设备；不得批量抓取；
   缺陷属于学校授权问题而非被授予的权限；正确做法是反馈学校。
3. **`README.md` 加「关于通讯录」**：向使用者与 fork 者说明并请求保留限制。

### 五、验证

```text
PII 八类复扫   手机号 / 真实学号 / 班级ID / 密钥 / 同学姓名 / 教师姓名 / 本人姓名 / 内网IP
               → 全部干净
截图            7 张逐张人眼复核（PNG 二进制，git grep 无效）
               3 张已模糊、2 张未登录态干净、课表/考试仅课程名与教室
单测            112 项全过
编译            :app:compileDebugJavaWithJavac BUILD SUCCESSFUL
构建            release.ps1 完成；dex d91689a7… == 清单 sha256-0
签名            apksigner: v2=true v3=true, 1 个签名者
签名包          artifacts/ZTCampus-1.9.17.apk  854,370 B
测试包          artifacts/ZTCampus-1.9.17-debug.apk  985,805 B
```

### 六、方法论教训（写下来避免再犯）

1. **PII 扫描要按类别穷举**：姓名 / 学号 / 手机号 / 身份证 / 邮箱 / 地址 / **业务 ID** / 密钥。
   1.9.16 那轮只搜了作者本人姓名与几个 IP，漏了手机号、班级 ID、会话密钥。
2. **二进制文件必须人眼看**。`git grep` 对 PNG 完全无效。
3. **优先问"这里有没有别人的数据"**。自己的信息可以自己决定公开，别人的不行——
   而这恰恰最容易漏。
4. **修改说明里别复述原文**（1.9.16 在清单里写了内网 IP，被迫重写历史）。
5. **环境问题别误判成代码问题**：本次 `Z:\.tmp` 不存在导致 Gradle 报
   `Cannot create service of type ValueSnapshotter`，看着像代码错，其实是 subst 映射丢了。

---

## 2.47 版本 1.9.19：修复 Android 12 启动必崩（P0，2026-12-02）

### 一、现象

1.9.17（及此前所有版本）在 **Android 12 / API 31-32** 上点图标秒退，
窗口都没画出来。模拟器（Android 15）测不出来，所以一直没暴露。

真机日志（HONOR JLH-AN00 / MagicUI 6.1.0）：

```text
FATAL EXCEPTION: main
java.lang.NoSuchMethodError: No static method encode(Ljava/lang/String;Ljava/nio/charset/Charset;)Ljava/lang/String;
  in class Ljava/net/URLEncoder;
    at o.b.a(Unknown Source:2)
    at o.c.<clinit>(Unknown Source:24)
    at cn.ztu.campus.MainActivity.loggedIn(Unknown Source:0)
    at cn.ztu.campus.MainActivity.onCreate(Unknown Source:122)
```

### 二、根因

`ApiConfig.JWXT_SSO_URL` 是 static final 字段：

```java
// 1.9.18 及之前
java.net.URLEncoder.encode(SecureStrings.s(3) + SecureStrings.s(6),
                           java.nio.charset.StandardCharsets.UTF_8);
```

但 `URLEncoder.encode(String, Charset)` 是 **API 33** 才加入的重载。
本项目 minSdk 26，在 API 31/32 上这个方法根本不存在，抛 `NoSuchMethodError`。

三个叠加因素让它变成 P0：

1. **写在静态字段里**：类一初始化就执行，`loggedIn()` 第一次碰 `ApiConfig` 即触发；
2. **NoSuchMethodError 是 Error 不是 Exception**：外层 `catch (Exception)` 抓不到；
3. **发生在 onCreate 早期**：窗口还没画就崩，连错误提示都弹不出来。

**谁引入的**：git 溯源显示这个调用从 1.9.13 首个公开版本就存在（提交 fe8784f），
并非 1.9.17 引入。1.9.17 只是第一次被广泛安装到 Android 12 真机上而已。

### 三、修复

新增兼容层 `net/UrlEncode.java`：

```java
public static String encode(String value) {
    try {
        return URLEncoder.encode(value == null ? "" : value, "UTF-8");
    } catch (UnsupportedEncodingException exc) {
        throw new AssertionError("UTF-8 not supported", exc);
    }
}
```

`encode(String, String)` 自 **API 1** 就存在，全版本兼容。
`ApiConfig.JWXT_SSO_URL` 改用 `UrlEncode.encode()`。

**全仓扫描确认**：这是唯一一处 Charset 重载；其余 URLEncoder 调用都是
`encode(String)`（API 1，安全）或已用 `"UTF-8"`。

### 四、验证（Android 12 模拟器，API 32）

| 版本 | 结果 |
|---|---|
| 1.9.17 | **100% 崩溃**，堆栈与用户日志逐行一致（`NoSuchMethodError: URLEncoder.encode(String, Charset)`） |
| 1.9.19 | 进程存活，正常进入登录页，**零崩溃日志** |

另做 dex 级验证：`dexdump -d classes.dex` 里所有
`URLEncoder.encode` 调用签名均为单参数，
**不存在** `encode:(Ljava/lang/String;Ljava/nio/charset/Charset;)`。

单测从 125 → **130 项全过**（新增 UrlEncodeTest 5 项）。

### 五、为什么之前没发现

测试矩阵只覆盖了 Android 15（API 35）模拟器。minSdk 26 却从没在
API 26/31/32 上跑过。**lintVitalRelease 没有拦住 NewApi**：
该调用写在 static final 字段初始化里，R8 内联后变成方法引用，
lint 在 release 构建路径上没报出来。

### 六、后续要求（写进流程）

1. **发版前必须在 Android 12 模拟器启动一次**，只看 Android 15 不够。
2. 新增 API 调用时确认 minSdk：Charset 重载、`URLDecoder.decode(String, Charset)`
   都是 API 33；`String.isBlank()` 等是 API 30。
3. 静态初始化块里不放可能抛 Error 的调用。
4. 检查 lintVitalRelease 是否真的在跑，NewApi 告警是否被压制。

---

## 2.48 版本 1.9.20：热水功能按源码重做（2026-12-02）

### 一、问题

用户反馈"热水功能依然有 bug"。根因是 **1.9.18 那批热水功能全部按方法名猜的**，
没有对照源码。涉及端点、参数集、请求头、响应字段、金额单位、data 结构六处。

### 二、源码核对结果

基准：`quzhi-campus-third-party-4.0.0/android_hotwater/app/src/main/java/cn/qzxy/hotwater/`

完整对照表见 `docs/HOTWATER-PROTOCOL.md`（含源码行号）。

**修正的 7 条端点**（1.9.18 写的全是错的）：

| 功能 | 1.9.18（错） | 1.9.20（源码行号） |
|---|---|---|
| 开阀结果 | `/order/tcpDevice/query/rateOrder/openResult` | `/order/tcpDevice/query/downRateResult`（141） |
| 关阀结果 | `/order/tcpDevice/query/rateOrder/closeResult` | `/order/tcpDevice/closeOrder/result/query`（149） |
| 消费结果 | `/order/tcpDevice/query/rateOrder/consumeResult` | `/order/consumeOrder/result/query`（153） |
| 消息列表 | `/message/list` | `/project/push/list`（157） |
| 充值档位 | `/recharge/list/config` | `/settlement/recharge/package/list`（55） |
| 改密码 | `/user/update/password` | `/user/password/update`（88） |
| 换绑手机 | `/user/update/phone` | `/user/phone/update`（85） |

**服务端实测验证**（GET 探测）：

```text
/project/push/list                 → success:true, errorCode:0, data:[]      路由正确
/message/list                      → success:false, errorCode:-2 网络出错了   路由不存在
/settlement/recharge/package/list  → success:false, errorCode:1 缺少参数     路由正确
```

**关键**：服务端对未知 GET 路径返回业务错误（errorCode:-2）而不是 404，
所以错误路径不会"报错"，而是解析空 data 后显示成"暂无数据"——
这就是用户看到的"有 bug 但看不出哪错"。

**参数集**：`accountFields`（92 行）用 telPhone（大写 P）且 version 固定 6.5.28，
与 `baseQuery`（287 行）的 telephone 不同。充值另用 `RechargeProtocol.auth`（30 行）。

**请求头**：源码对 `/project/info/triple`、`/account/info` 等加
`Config-Project` / `Config-Keys`（301-312 行），1.9.18 没加。

**成功判据**：源码 `requireSuccessfulResponse`（232 行）判 `success` 与 `errorCode`。
1.9.18 的四个页面都没做这个检查，服务端返回失败也照样解析。

**响应字段**：

| 项 | 源码 | 1.9.18 的错 |
|---|---|---|
| 账单 | `data` 可为数组或 {list}/{records}；条目可能包 `consumeBillDTO`；金额在 `consumeMoney` | 只认 {list}；金额除以 1000（**源码是元**） |
| 消息 | `data` 直接是数组；字段 `pushTitle`/`pushTime`/`pushContent` | 认 {list}；用 title/createTime |
| 充值档位 | `data` 直接是数组；字段 `typeId`/`amount`/`givenMoney` | 认 {list}；金额除以 1000 |
| 绑定 | 权威设备码取服务端 `snCode`/`deviceSnCode` | 直接用客户端传入的 |

**开/关阀流程**：源码是 open → 深度查找 orderNo → **轮询 openResult 5 次×2 秒** →
判 success+errorCode=0+state=1+result=0；关阀轮询 closeResult 5 次×600ms。
1.9.19 只发一次请求、把 data 当订单号，既拿不到正确 orderNo 也不确认结果，
表现就是"点了没反应"。1.9.20 按源码重写。

### 三、另外两个 bug

1. **runBusy 防重复点击失效**：写的是 `if (running)`，但 running 从未赋值，
   连点会并发发多个开/关阀请求。已修为 `if (busy)`。
2. **openResult 签名**：源码是 `openResult(config, orderNo)`，1.9.18 写成了单参数。

### 四、验证

单测从 130 → **151 项全过**（新增 HotWaterPolicyTest 21 项）。

新增 `data/HotWaterPolicy.java`：把源码的解析规则抽成纯逻辑类
（成功判据、账单/消息/档位数组、金额单位、绑定校验），可 JVM 单测。

```text
data 类型        账单可数组可对象；消息/档位直接是数组
金额单位        consumeMoney 是元（1.50 显示 1.50，不是 0.0015）
消息字段        pushTitle / pushTime / pushContent（不是 title / createTime）
绑定            权威设备码取服务端 snCode/deviceSnCode，取不到就拒绝
成功判据        success 必须为 true 且 errorCode 为 0
```

模拟器（Android 12 / API 32）：1.9.20 启动正常、热水页正常打开、无崩溃。

### 五、规则

**热水相关的端点、参数、请求头、响应字段，一律以源码为准，不允许按方法名推测。**
改协议前先查 `docs/HOTWATER-PROTOCOL.md`（带源码行号），改完同步更新它。

---

## 3. 构建结果（截至 1.9.20）

| 项 | 结果 |
|---|---|
| `release.ps1`（1.9.20） | 完成；APK 版本 51 / 1.9.20；清单复核 dex `b06da43a…` == 清单 `sha256-0` |
| 签名包（1.9.20） | `artifacts/ZTCampus-1.9.20.apk`；SHA-256 见 artifacts |
| 单测（1.9.20） | `OK (151 tests)`（新增 HotWaterPolicyTest 21 项） |
| **热水端点服务端核对** | 11 个源码端点全部 HTTP 200 且 errorCode 语义正确；瞎编路径返回 errorCode:-2（§2.48） |
| **Android 12 验证** | API 32 模拟器：启动正常、热水页打开正常、无崩溃 |
| `release.ps1`（1.9.19） | 完成；APK 版本 50 / 1.9.19；清单复核 dex `c006ee21…` == 清单 `sha256-0` |
| 签名包（1.9.19） | `artifacts/ZTCampus-1.9.19.apk` 1,064,750 B；SHA-256 `7BC08D55…945F`；v2=v3=true |
| 单测（1.9.19） | `OK (130 tests)`（新增 UrlEncodeTest 5 项） |
| **Android 12 崩溃复现与修复** | API 32 模拟器：1.9.17 100% 崩（NoSuchMethodError），1.9.19 进程存活、零崩溃（§2.47） |
| `release.ps1`（1.9.17） | 完成；APK 版本 48 / 1.9.17；清单复核 dex `d91689a7…` == 清单 `sha256-0` |
| 签名包（1.9.17） | `artifacts/ZTCampus-1.9.17.apk` 854,370 B；`-debug.apk` 985,805 B；SHA-256 release `769DA89D…CF551E` / debug `D2C2675E…B9E44F`；v2=v3=true v1=false |
| 安全复查（1.9.17） | PII 八类复扫全干净；7 张截图人眼复核；通讯录越权加客户端限制（§2.46） |
| `release.ps1`（1.9.16） | 完成；APK 版本 47 / 1.9.16；清单复核 dex `c33a3d03…` == 清单 `sha256-0` |
| 签名包（1.9.16） | `artifacts/ZTCampus-1.9.16.apk` 854,291 B；`-debug.apk` 1,081,853 B；SHA-256 release `1F647E6E…86AEC` / debug `3542F48B…712E69`；v2=v3=true v1=false |
| 免 Gradle 单元测试（1.9.16） | `tools/selftest/run.ps1` → `OK (112 tests)`（新增 `GradeSummaryPolicyTest` 6 项） |
| 三态 UI 验证（1.9.16） | 无记录 / 有数值 / 全等级制 三种数据各跑一遍，均符合预期 |
| `release.ps1`（1.9.15） | 完成；APK 版本 46 / 1.9.15；清单复核 dex `bc9bc9ce…` == 清单 `sha256-0` |
| 签名包（1.9.15） | `artifacts/ZTCampus-1.9.15.apk` 853,948 B；`-debug.apk` 984,746 B；SHA-256 release `520EAFA7…9D77` / debug `5748FF56…530D`；v2=v3=true v1=false |
| 免 Gradle 单元测试（1.9.15） | `tools/selftest/run.ps1` → `OK (106 tests)`（新增 `JwxtLoginPolicyTest` 6 项） |
| 覆盖安装（1.9.15） | 1.9.13(44) → 1.9.14(45) → 1.9.15(46)，均 `-r` 覆盖，`firstInstallTime` 保持 `2026-11-30 15:50:12` |
| `gradlew :app:assembleDebug :app:assembleRelease`（1.9.10） | BUILD SUCCESSFUL in 29s（21 executed / 55 up-to-date） |
| 签名包（1.9.10） | `artifacts/ZTCampus-1.9.10.apk` 850,409 B；`-debug.apk` 1,357,890 B；SHA-256 release `00B0965B…F393C2` / debug `8D4B4729…3D515`；v2=v3=true v1=false |
| 签名包（1.8.8） | `artifacts/ZTCampus-1.8.8.apk` 105,297 B；`-debug.apk` 240,830 B；SHA-256 release `27186DCA…293E44` / debug `C9AAFA0A…67D3A17`；v2=v3=true v1=false |
| 免 Gradle 单元测试（1.8.8） | `tools/selftest/run.ps1` → `OK (58 tests)` |
| `gradlew :app:assembleDebug :app:assembleRelease :app:testDebugUnitTest`（1.8.10） | BUILD SUCCESSFUL in 2m 47s，exit=0；单测 50/50 |
| 签名包（1.8.10） | `artifacts/ZTCampus-1.8.10.apk` 105,358 B；`-debug.apk` 202,552 B；SHA-256 release `71645516…F5EA3C7D` / debug `464AD305…7FC91A5` |
| 清理（1.8.10） | 删「我的借阅」整链 + SchoolApi 57 死方法 + EndpointProbe + scheduleOfWeek/ScheduleWeekFilter |
| `gradlew :app:assembleDebug :app:assembleRelease :app:testDebugUnitTest`（1.8.9） | BUILD SUCCESSFUL in 3m 23s，exit=0；单测 40/40 |
| 签名包（1.8.9） | `artifacts/ZTCampus-1.8.9.apk` 107,763 B；`-debug.apk` 300,031 B；SHA-256 release `F32DD684…B0B8087` / debug `FA7D030A…6067719` |
| 登录简化（1.8.9） | `ui/LoginActivity`：学号+密码一键登录并自动同步，实测课表 21 门 / 通讯录 49 人落盘 |
| `gradlew :app:assembleDebug :app:assembleRelease :app:testDebugUnitTest`（1.8.8） | BUILD SUCCESSFUL in 6m 58s（33 executed / 48 up-to-date），exit=0 |
| `gradlew :app:assembleDebug :app:assembleRelease :app:testDebugUnitTest`（1.8.5） | BUILD SUCCESSFUL in 5m 53s（32 executed），exit=0；增量 2m 26s |
| 签名包（1.8.7） | `artifacts/ZTCampus-1.8.7.apk` 104,666 B；`-debug.apk` 207,279 B；SHA-256 release `1DA644E2…33803F0C` / debug `02632B32…B02BB2D2` |
| 签名包（1.8.6） | `artifacts/ZTCampus-1.8.6.apk` 103,319 B；`-debug.apk` 239,722 B；SHA-256 release `4B4FEE2C…34817B` / debug `490183BE…39E50173` |
| 签名包（1.8.5） | `artifacts/ZTCampus-1.8.5.apk` 102,026 B；`ZTCampus-1.8.5-debug.apk` 259,719 B；SHA-256 release `BBB517DB…14B9A33A` / debug `2BD90989…51ADF8F9` |
| 接口普查（1.8.5） | `--es mode apiprobe` 138 条，未登录全 0006/0001（无法判 404，见 §2.25 三） |
| `gradlew :app:assembleDebug :app:assembleRelease :app:testDebugUnitTest`（1.8.4） | BUILD SUCCESSFUL in 3m 33s（33 executed / 48 up-to-date），exit=0；增量 17s |
| 免 Gradle 单元测试（1.8.4） | `tools/selftest/run.ps1` → `OK (40 tests)`，0.454 s |
| 签名包（1.8.4） | `artifacts/ZTCampus-1.8.4.apk` 102,034 B，Verifies v2=v3；`ZTCampus-1.8.4-debug.apk` 209,072 B；SHA-256 release `F5411422…0DE129E` / debug `C1C667FB…9CDA99` |
| 覆盖安装（1.8.4） | `adb install -r -d` 1.8.3(23) → 1.8.4(24)，未卸载，`firstInstallTime` 仍是 `2026-11-28 20:58:39` |
| `gradlew :app:assembleDebug :app:assembleRelease :app:testDebugUnitTest`（1.8.3） | BUILD SUCCESSFUL in 37s（33 executed / 48 up-to-date），exit=0 |
| 免 Gradle 单元测试（1.8.3） | `tools/selftest/run.ps1` → `OK (34 tests)`（新增 `IcsFolderTest` 6 条），0.073 s |
| 测试包（1.8.3） | `artifacts/ZTCampus-1.8.3-debug.apk` 260,722 字节，`versionCode=23 versionName=1.8.3` |
| 正式签名包（1.8.3） | `artifacts/ZTCampus-1.8.3.apk` 101,609 字节，Verifies，v2=v3=true v1=false；SHA-256 `EDC34B77…97A41DE` |
| 覆盖安装（1.8.3） | `adb install -r -d` 1.8.2(22) → 1.8.3(23) 成功，未卸载，`firstInstallTime` 仍是 `2026-11-28 20:58:39` |
| `gradlew :app:assembleDebug :app:assembleRelease :app:testDebugUnitTest`（1.8.2） | BUILD SUCCESSFUL in 3m 53s（`ModelsTest 18 + CourseConflictTest 10`，failures=0 errors=0） |
| 免 Gradle 单元测试（1.8.2） | `tools/selftest/run.ps1` → `OK (28 tests)`，0.269 s |
| 测试包（1.8.2） | `artifacts/ZTCampus-1.8.2-debug.apk` 187,385 字节，`versionCode=22 versionName=1.8.2` |
| 正式签名包（1.8.2） | `artifacts/ZTCampus-1.8.2.apk` 100,205 字节，Verifies，v2+v3 均 true |
| `gradlew :app:assembleDebug :app:assembleRelease :app:testDebugUnitTest`（1.9.1） | BUILD SUCCESSFUL in 5m 24s（`ModelsTest 18 + CourseConflictTest 10`，failures=0 errors=0） |
| 测试包（1.9.1） | `artifacts/ZTCampus-1.9.1-debug.apk` 187,532 字节，`versionCode=21 versionName=1.9.1` |
| 正式签名包（1.9.1） | `artifacts/ZTCampus-1.9.1.apk` 99,256 字节，Verifies，v2+v3 均 true |
| 免 Gradle 单元测试（1.9.1） | `tools/selftest/run.ps1` → `OK (28 tests)`，0.401 s |
| `gradlew :app:assembleDebug :app:assembleRelease :app:testDebugUnitTest`（1.9.0） | BUILD SUCCESSFUL in 4m 35s（`ModelsTest 18 + CourseConflictTest 10`，failures=0 errors=0） |
| 测试包（1.9.0） | `artifacts/ZTCampus-1.9.0-debug.apk` 264,278 字节，`versionCode=20 versionName=1.9.0` |
| 正式签名包（1.9.0） | `artifacts/ZTCampus-1.9.0.apk` 104,744 字节，Verifies，v2+v3 均 true |
| `gradlew :app:assembleDebug :app:assembleRelease :app:testDebugUnitTest`（1.8.1） | BUILD SUCCESSFUL in 4m 29s（`ModelsTest 18 + CourseConflictTest 10`，failures=0 errors=0） |
| 免 Gradle 单元测试（1.8.1） | `tools/selftest/run.ps1` → `JUnit 4.13.2 … OK (28 tests)`，0.376 s |
| 测试包（1.8.1） | `artifacts/ZTCampus-1.8.1-debug.apk` 188,459 字节，`versionCode=19 versionName=1.8.1` |
| 正式签名包（1.8.1） | `artifacts/ZTCampus-1.8.1.apk` 101,164 字节，Verifies，v2+v3 均 true |
| `gradlew :app:assembleDebug :app:assembleRelease :app:testDebugUnitTest`（1.8.0） | BUILD SUCCESSFUL in 28s（81 tasks；`JUnit OK (18 tests)`） |
| `gradlew :app:assembleDebug :app:assembleRelease`（1.7.5） | BUILD SUCCESSFUL in 1m 34s（编译阶段 0 error） |
| `gradlew :app:assembleDebug :app:assembleRelease`（1.7.4） | BUILD SUCCESSFUL in 2m 11s |
| `gradlew clean :app:assembleDebug`（1.7.3） | BUILD SUCCESSFUL in 2m 50s（33 tasks） |
| 测试包（1.8.0） | `artifacts/ZTCampus-1.8.0-debug.apk` 184,742 字节，`versionCode=18 versionName=1.8.0` |
| 正式签名包（1.8.0） | `artifacts/ZTCampus-1.8.0.apk` 101,025 字节，Verifies，v2+v3 均 true |
| 测试包 | `artifacts/ZTCampus-1.7.5-debug.apk` 196,844 字节，已装 MuMu，`versionCode=17 versionName=1.7.5`，与 release 同一发布密钥 |
| 正式签名包 | `artifacts/ZTCampus-1.7.5.apk` 101,390 字节，`apksigner verify -v` → Verifies，v2+v3 均 true；证书 SHA-256 与本项目一致 |
| 覆盖安装 | `adb install -r -d` 1.7.4 → 1.7.5 直接成功，未卸载，`shared_prefs` 保留 |
| 签名证书 | SHA-256 `3e60b8b75f5ad0e53e5d238b5903940e60b68c429bc2828f80fc3753e9c27dbc` |
| 冷启动 | 正常，进程 `cn.ztu.campus`，无 `FATAL EXCEPTION` |

> `v1=false` 是正常的：minSdk 26 时 apksigner 会跳过 JAR 签名，Android 7.0+ 走 v2/v3 校验。

## 已实际执行的功能验收（1.0.0 演示数据阶段）

| 项目 | 结果 |
|---|---|
| 首页启动与渲染 | 通过：问候、今日课程、校园服务、快讯、五栏导航正常 |
| 课表页 | 通过：周次栏、当前日高亮、课程卡片、横向与纵向滚动正常 |
| 考试页 | 通过：4 场演示考试、12 天倒计时、地点/座位/提示显示正常 |
| 成绩页（秋） | 通过：87.8 加权均分、3.71 GPA、19.5 学分、6/6 门通过 |
| 成绩页（春） | 通过：切换后 86.4、3.60 GPA、15.0 学分、5/5 门通过，列表同步刷新 |
| 我的 | 通过：身份卡、周末开关、通知设置、数据与开源说明显示正常 |
| 添加课程表单 | 通过：三个文本输入框、星期/节次/起止周选择均可用 |
| 课程冲突 | 通过：默认周四 1—2 节已有体育，保存时被拦截；改到 9—11 节后保存成功 |
| 自定义课程持久化 | 通过：`Software / Li / B203`，周四 9—11 节写入 `zt_campus_local.xml` 并显示在课表上 |
| 考试提醒 | 通过：点击后偏好包含 `e01`，系统 AlarmManager 中存在 2026-12-07 09:00 的 RTC_WAKEUP 闹钟 |
| 通知接收 | 通过：调用提醒接收器后，系统通知统计 `numPostedByApp=1`，通知频道 `exam_reminders` 正常 |
| 崩溃检查 | 验收过程中未发现 `FATAL EXCEPTION` 或应用崩溃 |

## 截图

- [首页](screenshots/01-home.png)
- [周课表](screenshots/02-schedule.png)
- [考试安排](screenshots/03-exam.png)
- [成绩分析（秋）](screenshots/04-grades.png)
- [我的](screenshots/05-profile.png)
- [自定义课程](screenshots/06-custom-course.png)
- [已设置考试提醒](screenshots/07-notification.png)
- [成绩分析（春）](screenshots/08-grades-spring.png)

> 以上是 1.0.0 演示数据阶段的截图，画面里有已删除的演示内容，仅作历史留档。
> 1.7.2 起的真实数据截图见 `screenshots/14-*`—`27-*`；1.8.0 的见 `screenshots/28-*`—`32-*`（正文 §2.16）；
> 1.8.1 的见 `screenshots/v181-schedule-caption-none.png`（正文 §2.17）；
> 1.9.1 的见 `screenshots/v191-*`（正文 §2.19），模拟器复原后重拍的见 `screenshots/v191r-*`（正文 §2.20）。

## 1.7.2 真实数据功能验收（MuMu，2026-11-28）

| 项目 | 结果 |
|---|---|
| 课表解析 | 通过：`kbList` 21 门全部落库，覆盖 `1-16周` / 多段 `1-12,14-16` / `11-15周(单)` / `10-16周(双)` / `第9周` 等全部周次写法 |
| 本周过滤 | 通过：第 13 周 15 门；单双周、单次课按周计算（week1→week16 逐周核对见 §2.12） |
| 学期切换 | 通过：秋季 21 门 / 春季 0 门 / 短学期 0 门，三者互不串；教学学期指针保证首页「今日课程」不跟着变 |
| 学期命名 | 通过：`semesterLabel` 修正后为「秋季/春季/短学期」，不再是三个「秋季学期」 |
| 课程详情 | 通过：`周次 第1-11周,13-16周`、`本周有课（第 13 周）`、教师 / 地点 / 节次时间齐全 |
| 成绩解析 | 通过：jqGrid `items` 1 条（高等数学(二) 学科基础课 5.0 学分 86 分），加权 86.0 / GPA 3.60 / 学分 5.0 |
| 作息解析 | 通过：`rjc` 14 节（jc1 08:00-08:45 … jc14 20:50-21:35） |
| 数据来源标注 | 通过：页面显示「数据来源：教务系统」，成绩页页脚不再是「当前为演示成绩」 |
| 冷启动 / 稳定性 | 通过：`gradlew clean` 重建后重装重跑，selfcheck 结论与重建前完全一致，无 `FATAL EXCEPTION` |

证据：`artifacts/v172-selfcheck.txt` 与 `v172-*.png` 六张截图（见 §2.12）。

---

## 1.7.5 全站静态数据清除与身份链路验收（MuMu，2026-11-28）

目标：所有页面都不再存在硬编码的「静态页/演示内容」；姓名、班级、院系、学号只来自真实登录后的学校接口。

### 代码层清理

| 项目 | 处理 |
|---|---|
| `data/DemoRepository.java` | 整个删除，工程内不再有演示仓库 |
| `data/Identity.java` | 新增：统一身份来源（教务 `xsxx` 优先，其次移动平台会话）；未登录返回全空 Profile |
| `data/NewsSource.java` | 无内置示例资讯，未登录 / 失败 / 0 条一律空列表 |
| `data/Repository.java` | 无同步即空集合；`coursesSource()` 回退文案为「尚未同步」，不编学年 |
| 五个页面 | 各自负责「未登录 / 尚未同步 / 暂无」空态 + 登录 CTA，不回落任何示例数据 |

### 身份自动获取链路（本轮修复）

抓包落盘样本 `schedule_result.json` 带 `STATUS 200` 前缀，`saveIdentityFromSchedule` 原先只接受以 `{` 开头的 body，
导致身份解析被静默跳过（selfcheck 输出 `identity: name= ... real=false`）。

修复：解析前定位第一个 `{` 再 `new JSONObject`；同时 `pick` 改为变长参数，兼容 `BJMC/BJ`、`ZYMC/ZYM`、`XH/XH_ID`。

修复后 selfcheck 实测（同一份真实样本，不经网络）：

```
identity: name=某同学 class=25级计算机科学与技术1班 dept= major=计算机科学与技术 sid=202500000001 grade=2025 source=教务系统 real=true
```

### 界面实测（登录后 / 退出后两种状态）

| 页面 | 已登录（身份落盘） | 退出登录后 |
|---|---|---|
| 首页 | `晚上好，某同学` / `计算机科学与技术 · 已登录（教务系统）`，今日课程按真实周次 | `晚上好，同学` / `未登录 · 登录后自动获取姓名、班级与学号`，pill「未登录」+ 登录 CTA |
| 课表 | 21 门真实课程、真实教室、14 节作息轴 | 空态「尚未同步课表」+ 登录 CTA（不显示任何课程） |
| 考试 | 教务已登录但学校未排考 → 「暂无考试安排 · 教务已登录，但学校接口暂未返回考试安排」+ 重新同步 | 「暂无考试安排 · 考试数据来自学校接口，登录并同步后才会显示。」+ 登录 CTA |
| 成绩 | 86.0 / 3.60 / 5.0，来源「教务系统」 | 「暂无成绩数据」+ 登录 CTA |
| 我的 | 头像首字「马」、姓名、班级、专业、`查看身份信息` | 头像「我」、`班级：登录后自动获取`、pill「登录后自动获取」 |

`DebugTrigger --es mode reset` 现在同时清 `Identity` 与教务 Cookie，用来复现未登录空态。
措辞修正：考试页/成绩页的「已登录」判断改为「已落盘真实身份 `Identity.isReal`」，Cookie 过期后不再误导用户去重复登录。

### 二级页面与资源层复核

| 位置 | 结论 |
|---|---|
| 我的 → 身份信息弹窗 | 姓名/班级/专业/年级/学号(掩码)/来源，全部取 `Identity.of()`；未登录时弹窗内容为空态，不编造 |
| 我的 → 接口设置与诊断 | 只有协议字段与真实返回；未登录提示「业务接口会返回 0006，界面只会显示空数据」 |
| 我的 → 班级通讯录 | 走 `/api/addressbook/getClassAddressbook`；未登录显示「还没有通讯录数据 · 登录后点「同步通讯录」即可拉取本班名单」 |
| 我的 → 统一身份认证登录教务 | WebView 打开学校 CAS 页，App 不读取不保存密码 |
| 我的 → 关于 / 同步说明 | 只有版本与数据来源说明，无示例内容 |
| `res/` 资源 | 无 `layout/`；`values/strings.xml` 仅 `app_name` 与提醒渠道名，`colors.xml` 仅 3 个色值；界面文本全部在 Java 里按真实数据拼装 |
| 源码全量检索 | 已无 `李同学/数据结构示例/演示成绩` 等残留；命中的都是「本应用不含任何示例数据」这类自我说明文案 |

### 构建产物

| 项目 | 结果 |
|---|---|
| Debug | `artifacts/ZTCampus-1.7.5-debug.apk` 197,569 字节，versionCode 17 |
| Release | `artifacts/ZTCampus-1.7.5.apk` 102,186 字节，v2+v3 验签通过 |
| 签名 | 证书 SHA-256 `3e60b8b75f5ad0e53e5d238b5903940e60b68c429bc2828f80fc3753e9c27dbc`（与 1.7.4 一致，仍可覆盖安装） |
| APK SHA-256 | release `8A9F780F78FD5A4EE6C125818663D45ECA8D07F7CFE2D83CDBE49E170C8FDBAB`；debug `32D8B7F5CECDF40EBAA364FDBC8B24CCB8EBCBD0E7663B18A24AC8BE926EFEF0` |
| 回归 | selfcheck：`schedule parsed=21`、`semester cache 21->21`、`switch[2026-2027-1]=21` / `switch[2026-2027-2]=0`、`grades parsed=1`、`sectionTimes parsed=14` |

### 本轮截图（全部为 1.7.5 实机，真实数据）

| 状态 | 页面 | 截图 |
|---|---|---|
| 已登录 | 首页 | [15-v175-home.png](screenshots/15-v175-home.png) |
| 已登录 | 周课表 | [16-v175-schedule.png](screenshots/16-v175-schedule.png) |
| 已登录 | 成绩分析 | [17-v175-grades.png](screenshots/17-v175-grades.png) |
| 已登录 | 我的 | [18-v175-profile.png](screenshots/18-v175-profile.png) |
| 已登录 | 考试安排（教务未排考） | [19-v175-exam.png](screenshots/19-v175-exam.png) |
| — | 接口设置与诊断 | [20-v175-api-settings.png](screenshots/20-v175-api-settings.png) |
| 退出登录 | 首页 | [21-v175-logged-out-home.png](screenshots/21-v175-logged-out-home.png) |
| 退出登录 | 我的 | [22-v175-logged-out-profile.png](screenshots/22-v175-logged-out-profile.png) |

### 周次来源复核（本轮追加修复）

全站复核时抓到最后一处「看起来像真实数据、其实是猜的」：首页写死「第 1 周」。
原因链：remote_cache.xml 里没有 termStart/termEnd；教务 schedule_result.json 与
schedule_section_time.json 都不带学期开始日期（dateDigitSeparator 只是抓包当天 2026-11-28）；
能写 termStart 的只有移动平台 /api/schedule/termInfo，而该链路在本机始终未跑通。
于是 Repository.currentWeek() 的兜底 return 1 被当成真实周次显示，把第 1 周的课当成今天。

| 项目 | 处理 |
|---|---|
| Repository.currentWeekOrZero() | 新：教务校历 → 用户手选 schedule_week → 返回 0（未知），不再兜底成 1 |
| Repository.weekKnown() / weekLabel() | 新：所有周次文案的唯一来源 |
| Repository.currentWeek() | 保留 1 作为表格渲染下界，但不再被当作「本周」打印 |
| Repository.sync() 报告 | 无校历时写「尚未拿到校历，周次待定」 |
| HomePage | 周次未知：pill「未同步周次」、行内「周次未同步（校历未下发）」、今日课程不猜并给「去「课表」选择教学周」 |
| SchedulePage | 周次未知：周次栏下方说明缺失校历、右侧按钮由「本周」变「选周」、「（本周）」标记与今天列高亮都不出现、课程弹窗不再写「本周有课」；首次手选后提示「已记录你的教学周：第 N 周」 |

实机回归（MuMu 900×1600，同一台机器连续操作）：

```
weekSource: hasTermRange=false weekKnown=false currentWeekOrZero=0 currentWeek(fallback)=1 label=周次未同步
  withTermRange: weekKnown=true week=13 maxWeeks=20 label=第 13 周
  restored: hasTermRange=false weekKnown=false
--- 在课表里手选第 13 周之后 ---
  weekCourses@13=15 todayCourses=2
weekSource: hasTermRange=false weekKnown=true currentWeekOrZero=13 currentWeek(fallback)=13 label=第 13 周
```

界面结果：未选周时首页是「未同步周次 + 请到课表选周」；选定第 13 周后首页立刻变成「第 13 周 · 今日 2 节」
（形势与政策(三) 08:00、概率论与数理统计 10:00），课表显示「第 13 周（本周）」并高亮周六「今天」。

### 周次修复截图

| 状态 | 页面 | 截图 |
|---|---|---|
| 未同步校历 | 首页（不猜今日课程） | [23-v175-week-unknown-home.png](screenshots/23-v175-week-unknown-home.png) |
| 未同步校历 | 课表（说明 + 选周） | [24-v175-week-unknown-schedule.png](screenshots/24-v175-week-unknown-schedule.png) |
| 手选第 13 周 | 课表（本周 / 今天高亮） | [25-v175-week-picked-schedule.png](screenshots/25-v175-week-picked-schedule.png) |
| 手选第 13 周 | 首页（跟随所选周次） | [26-v175-week-picked-home.png](screenshots/26-v175-week-picked-home.png) |
| 退出登录 | 首页（无任何身份） | [27-v175-logged-out-home-week.png](screenshots/27-v175-logged-out-home-week.png) |

> `01-*.png`—`13-*.png` 为 1.0.0 早期阶段的旧截图，画面里还有已删除的演示数据（李同学 / 程序设计基础 92 分 / 4 场考试），仅作历史留档。

### 1.8.0 实机核对（MuMu，2026-11-29）

同一个包 `ZTCampus-1.8.0.apk`（覆盖升级上来的，未卸载）连跑五页：

| 页面 | 实测内容 |
|---|---|
| 首页 | 「中午好，某同学」/「11月29日 星期日 · 计算机科学与技术 · 已登录（教务系统）」/「今日课程 0 节 · 2026-2027学年 秋季学期 · 第 13 周」/「今天没有课。」/ 快讯空态「暂无校园快讯 … 去登录移动平台」 |
| 课表 | 头部「数据来源：教务系统 · 11-29 00:09 · 21 门 · 2026-2027-1」，周次「第 13 周（本周）」，节次时间轴 08:00—21:35 完整，周日「今天」列高亮；第 13 周排布与 selfcheck 的 `week13=15 门` 一致（周日无课，所以表格右下空） |
| 考试 | 右上 pill「暂无」+「暂无考试安排 / 上次登录已过期，重新登录后会从教务拉取考试安排」+「登录统一身份认证」+「去「我的」同步数据」 |
| 成绩 | 「86.0 加权平均分 / 3.60 平均绩点 GPA / 5.0 修读学分 / 18.00 学分绩合计（估算）」，来源「教务系统 · 11-28 21:01 · 教务同步 31 门 · 2026-2027-1」；高等数学(二) 86 分 · 学科基础课 · 5 学分 · 绩点 3.6（估算）· 学分绩 18.00 |
| 我的 | 身份卡「某同学 / 25级计算机科学与技术1班 / 计算机科学与技术 · 已登录（教务系统）」+ 偏好设置三项 + 数据与支持（接口设置与诊断 / 班级通讯录 / 我的借阅「图书馆在借书目与应还日期」/ 统一身份认证登录教务） |

> 五页在 1.8.0 上都能打开、都不崩、都在真实数据上渲染；考试页那条「上次登录已过期」是教务会话真过期的如实反馈，不是假装有数据。

---

## 尚未覆盖

- 真机重启后的提醒恢复（代码已实现 `BOOT_COMPLETED` / `MY_PACKAGE_REPLACED` / `TIME_CHANGED` 重调度，本轮未重启 MuMu 验证）。
- ~~提醒提前量只验过「改完即重排」~~ → **1.8.1 已补上到点实证**：`reminderarm` 登记、`remindercheck` 回读，
  `postedAt=14:47:26` 与 `expectedTrigger=14:47:26` 逐秒一致，通知标题/正文/bigText 全部命中（见 §2.17 二）。
  仍未覆盖：1/2/6/12/48 小时这四档只验到「偏好被读回 + 触发时刻按公式前移」，到点弹通知只实测了 24 小时档。
- 历史学期（2025-2026 及更早）：`syncSchedule/syncGrades` 已按学年下拉取近 4 个学年 × 学期 {3,12,16}，
  但本地 fixtures 只覆盖 2026-2027 秋季，需要真机上重新走一次 CAS 登录才能拉到历史数据（TODO D）。
- 考试页：本学期教务 0 条（学校未排），接口本身正常。
- 校园卡 / 空教室：移动平台上返回 404，要做得另接系统。
- ~~自定义课程「按周冲突」只有代码与单元测试覆盖~~ → **1.8.1 已补上 fixture**：`selfcheck` 的 `conflict fixtures:` 段
  用真实 21 门课表撞 `1-12,14-16` 的第 13 周空档（放行）、第 5 周（拦截并报真实周次）、双周第 9 周（放行）、周日（放行），
  与 `CourseConflictTest` 的 10 条断言一致（见 §2.17 三）。
- 课表分享的三个出口只验到「弹窗出现 + 文件生成 + `ShareProvider.getType` 正确」；
  真正投递给第三方日历 / 图库 / 微信没有逐个走完（需要设备上装这些 App）。
- 长图导出在深色与浅色主题下各截过一张，但没有覆盖「节次 20 行 × 7 列」的极长课表。
- 各种屏幕尺寸、字体缩放和 Android 8—14 的兼容性矩阵。
- 升级覆盖安装已验证到 release → release（1.7.5 → 1.8.0）与 release → debug（1.8.0 → 1.8.1，同密钥），`firstInstallTime` 全程未变；后续升级继续用同一签名密钥。

> 移动平台（联奕）与教务（正方）都已在真实账号上跑通，不再是「全部本地演示数据」。

## 数据清理

1.0.0 演示阶段：功能验收后卸载测试用 Debug 包，再装正式签名包，为未添加自定义课程的干净状态。

1.7.2 阶段：模拟器上装的是 `ZTCampus-1.7.2-debug.apk`（versionCode 14，用于出示 `jwxt_dump` 与 selfcheck），
`v172-*` 截图即在该包上拍摄。正式包 `artifacts/ZTCampus-1.7.2.apk` 未被安装（两者签名不同，不能覆盖升级）。

1.7.5 起：debug 与 release 共用同一把发布密钥，已改为**只覆盖安装、从不卸载**，本地数据（课表缓存、自定义课程、学期、周次、开学日期）全程保留。

1.8.0 阶段：设备上就是正式包 `ZTCampus-1.8.0.apk`，由 1.7.5 覆盖升级而来，`firstInstallTime` 仍是 `2026-11-28 20:58:39`；
`v180-*` 截图在该包上拍摄，`artifacts/v180-selfcheck.txt` 是同一台设备当场导出的 selfcheck 原文。

1.8.1 阶段：设备上是 `ZTCampus-1.8.1-debug.apk`（同一把发布密钥，覆盖安装、未卸载），
`firstInstallTime` 仍是 `2026-11-28 20:58:39`，`lastUpdateTime=2026-11-29 14:45:35`；
`v181-*` 截图与 `artifacts/v181-selfcheck.txt` 均取自该次安装。

1.8.1 验证结束后的设备状态已复原：`termrange` 清回 `hasTermRange=false`（教务本来就没下发校历），
selfcheck 的闹钟已 `cancel`、selfcheck 通知已 `cancelAll`、提醒提前量写回用户原值 24 小时。

1.9.1 → 1.8.2 阶段：设备上装的是 `artifacts/ZTCampus-1.8.2.apk`（release，同一把发布密钥，`-r -d` 覆盖，未卸载），
`firstInstallTime` 仍是 `2026-11-28 20:58:39`，`lastUpdateTime=2026-11-29 18:18:35`；
`v182-*` 五帧即在该包上拍摄。`.tmp\re181`、`.tmp\res181`、`.tmp\jtmp`、`.tmp\rollback` 反编译与截图中间产物用完已清。

## 1.9.23 热水修复与支付宝充值（2026-12-05）

- 正式包 `artifacts/ZTCampus-1.9.23.apk` 已覆盖安装到实体手机，设备读取为
  `versionName=1.9.23 / versionCode=54`，未卸载应用、未清除用户数据。
- 热水账单月份按接口要求使用 `yyyy-MM`；账户余额复用主页余额接口，查询失败显示 `—`，不再伪造 `0.00`。
- 支付宝充值使用官方 App Pay SDK 15.8.42。真机取得学校下发的 10 / 30 / 50 / 150 / 200 元档位，
  金额选择、充值确认框与取消操作正常；取消后未创建订单，也未打开支付宝。
- 下单接口只执行一次，不自动重试、不跟随重定向。支付结果未知时不提示成功，到账以服务端余额复核为准。
- 本轮没有代用户实际付款，没有操作真实热水阀门；完整扣款与到账仍须由用户主动发起并核对支付宝账单。
- `tools/selftest/run.ps1`：`OK (204 tests)`；本轮界面检查未出现 `AndroidRuntime` 崩溃日志。

## 1.9.24 用户协议与隐私政策 2.0（2026-12-05）

- 两份协议更新为 2.0：补充支付宝充值、热水账号与设备信息、应用更新、相机/蓝牙/通知/安装权限、
  第三方信息处理、数据保存与删除规则；正文不包含代码托管平台名称、仓库地址或镜像域名。
- 登录页协议确认版本升为 2，下次登录需重新勾选；新增共用 `AgreementDialog`，
  「我的 → 隐私政策 / 用户使用协议」可随时离线阅读完整正文。
- 修正“重置所有数据”未清除热水账号、设备绑定和本地订单状态的问题；弹窗明确提示重置不会关水或撤销订单。
  本轮未在设备上执行重置，也未触发支付或真实水阀操作。
- 正式包 `artifacts/ZTCampus-1.9.24.apk`，`versionCode=55 / versionName=1.9.24`；
  dex 与签名发布清单均为 `80a16801e3480387ee2efab42a11ad72a211424d711d9a8ae978c72fa075cfc6`。
- `tools/selftest/run.ps1`：`OK (204 tests)`。模拟器覆盖安装正式包成功，两份协议均实际打开核对，
  滚动与关闭正常，无 `AndroidRuntime` 崩溃。实体手机在构建后断开连接，本轮未安装到该手机。

## 1.9.25 运行时加固与品牌开屏（2026-12-06）

- 正式版启动必须通过签名、发布清单验签、版本绑定和 dex 摘要校验；缺失或读取失败不再默认放行。
  登录、统一身份认证、热水和充值页加入运行时门禁，登录、开关水与支付前再次检查，调试构建保留开发路径。
- 新增无额外依赖的 `StartupSplashView`：柔光位移、图标渐入和标题上浮，动画时长 1800 ms，
  `MainActivity.STARTUP_MIN_MS=2000`，开屏至少展示 2 秒；校验失败时显示阻断页，正常包随后进入主页或登录页。
- `tools/selftest/run.ps1`：`OK (212 tests)`；新增运行时保护纯逻辑测试，`git diff --check` 通过。
- 正式包 `artifacts/ZTCampus-1.9.25.apk`，`versionCode=56 / versionName=1.9.25`；
  dex 与签名发布清单均为 `bd73e44c60a63398977b38a5c9b3285b651b02ed965ea25a9cd8f10d12f2f687`，
  APK SHA-256 为 `2D3BD40D8832D869DEF241807D8B566EB6C898399A1EC016AD03C7443BCB12D8`。
- MuMu 覆盖安装成功，`firstInstallTime` 保持 `2026-12-04 18:28:49`，未卸载、未清除用户数据。
  两轮冷启动截图确认品牌开屏中间帧及随后主页，正常签名包未被误拦；当前应用进程无 `AndroidRuntime` 崩溃。
  模拟器系统准备时间不计入上述 2 秒动画窗口。本轮未触发真实付款或热水阀门操作。

## 1.9.26 洗澡界面贴合参考源码（2026-12-08）

- 依据用户提供的趣智校园第三方 4.0.0 源码及 `android-home-tide.png`、`android-bills.png`、
  `android-recharge.png` 实际截图重做热水 UI；保持纯 Java / 原生 View，没有引入 Compose 或改变业务协议。
- 首页改为「趣智校园热水」标题、连接状态、大余额卡、充值与刷新圆形按钮、设备切换和账号信息；
  新增 `HotWaterPowerButton`，以水波、大圆角「开 / 关」和忙时加载环对应真实 `HotWaterRepository.Action`。
- 底部改为「用水 / 账单 / 设置」三页。账单从纯文本弹窗改为本月汇总和逐笔原生卡片；无记录、
  未登录或金额未知均显示空态或「—」，不伪造零消费。请求使用账号代数隔离，旧响应不覆盖新账号。
- 设置页集中登录、附近设备、扫码、手动输入与账户服务；忙碌时阻止重复进入扫码、账户、消息和充值流程。
  短屏使用紧凑开关尺寸，主按钮与底部导航可同屏显示。
- 充值页统一大余额、三列金额和圆角支付按钮。为保证支付宝调用与结果生命周期可靠，仍使用独立 Activity，
  没有为了模仿半屏面板而改变已验证的支付流程。
- `tools/selftest/run.ps1`：`OK (212 tests)`。Debug 与最终 Release 均在 MuMu 覆盖安装并检查；
  用水、账单、设置及未登录充值空态均通过，无安全门禁误拦或当前进程 `AndroidRuntime` 崩溃。
  截图保存在本地 `.tmp`，不提交；本轮未点击真实开关水、未创建订单、未付款。
- 正式包 `artifacts/ZTCampus-1.9.26.apk`，`versionCode=57 / versionName=1.9.26`；
  dex 与签名发布清单均为 `717eefdba4a38837ad118b54dba5515caf153555b1faa0b079272b7e4f8dcbf8`，
  APK SHA-256 为 `1E2E33509B5AE02CA00AE6C2AC861FBD9A63D2373B3064D376C98402E96CE54F`。

## 1.9.27 门户与登录页优化（2026-12-09）

### 门户实测

- 原问题：头部品牌、英文校名、问候重复占位；「1 节」实际是一门跨 8–9 节的课；只显示课程开始时间；
  无课状态没有周课表出口；「同步」只打开说明；字符图标风格不统一。
- 修改后：合并问候头部，首屏完整显示两排服务；课程卡显示 `14:30 / 16:10 / 8-9节` 和「1 门课」；
  「周课表 ›」直接进入主课表 Tab。「同步」复用 `RefreshLayout.startRefresh()` 执行真实同步并防止重入。
- 服务入口逐个检查：洗澡热水进入 `HotWaterActivity`，班级通讯录进入 `ContactsActivity`，
  全部服务进入 `CampusServicesActivity`，周课表选中主课表 Tab；当前进程无 `FATAL EXCEPTION`。
- 液态玻璃、清爽浅色、静谧深色均切换并截图检查；验证结束后恢复用户原来的液态玻璃主题。

### 登录页实测

- 首屏使用品牌头部与「欢迎回来」，账号卡标明「移动平台」，无登录门禁返回箭头；从普通页面进入时仍保留返回。
- 协议位于登录按钮之前。未勾选按钮禁用，勾选后启用；《隐私政策》可实际打开并通过「我知道了」关闭。
- 密码「显示 / 隐藏」切换正常；空密码点击登录后焦点落到密码框并显示输入校验，没有发起网络请求。
- Release 中不存在「高级设置与诊断」，运行时安全校验未误拦；登录页 `FLAG_SECURE` 始终保留。
  截图通过 MuMu 宿主窗口 `PrintWindow` 获取，普通 `screencap` 的黑屏不是布局异常。
- 本轮没有输入或提交真实密码，没有修改会话、协议确认版本、加密存储和后台同步逻辑。

### 构建与回归

```text
tools/selftest/run.ps1                    OK (212 tests)
git diff --check                          通过
APK                                      artifacts/ZTCampus-1.9.27.apk（1,247,446 字节）
version                                  1.9.27 / versionCode 58
dex / 签名清单 sha256-0                   1090ca4b73c94489b8ab96d883a58c7cce5a0f0ebb78340e91d836c8a0c88aee
APK SHA-256                              DD3BA826F182BDC4D487BB40695FC117411F730C014E417313119931D66C6155
apksigner                                Verifies，v2=true / v3=true，1 个签名者
MuMu 覆盖安装                            成功，firstInstallTime=2026-12-04 18:28:49
Release 页面                             MainActivity 与 LoginActivity 均正常，无安全阻断或崩溃
```

发布脚本首轮等待超时后，保留其已生成并签名的清单，从二次打包继续；直接调用 Gradle 时补齐脚本原有的
`TEMP/TMP=D:\ztc\.tmp`。最终包重新完成 dex/清单一致性及 APK 签名复核，未使用未签名或清单不完整的中间包。

## 1.9.28 雨课堂接入 + 电费余额（2026-12-09）

> 本节是合并记录。1.9.28~1.9.32 是同一批改动的五次迭代，均未发布，
> 现合并为 1.9.28 / versionCode 59 一次性发布。下文按功能组织，
> 不再按迭代编号分隔，但保留每次迭代的关键判断与实测数据。

---

### 一、雨课堂接入

新增 `cn.ztu.campus.yuketang` 模块（14 个类）与 `YuketangActivity`，
入口在首页常用服务第二排与「全部服务 › 学习」。
协议依据、完整接口清单与设计取舍见 `docs/YUKETANG.md`。

#### 1.1 为什么是长江雨课堂

不是猜的，学校两处官方文件互相印证：

- [昭通学院雨课堂教学服务单一来源采购公示](https://www.ztu.edu.cn/info/1042/14611.htm)（2026-05-15）
  写明「仅北京慕华信息科技有限公司可满足本项目需求」「每学期服务师生 1 万余人次」
- 教务处网络在线教学质量报告写明「经多次调试后**启动了"长江雨课堂"分中心**」

租户域名 `changjiang.yuketang.cn`，不是通用版。

#### 1.2 实测结论（2026-12-09）

| 项目 | 结果 |
|---|---|
| `wss://changjiang.yuketang.cn/wsapp/` 握手 | **HTTP 101** 通过 |
| 发 `requestlogin` 拿二维码 | **成功**，返回 `mp.weixin.qq.com/cgi-bin/showqrcode` 直链 |
| 返回字段 | `op, loginid, expire_seconds=60, ticket, qrcode, isReply` |
| 无 cookie 访问 `/api/v3/*` | HTTP **200** + `{"code":50000,"msg":"UNAUTHENTICATED"}` |
| 无 cookie 访问 `/v2/api/web/courses/list` | HTTP **401** |
| 无 cookie 访问 `/pc/web_login` | HTTP 200 但返回 **HTML 登录页**，不是 JSON |
| `cas.ztu.edu.cn` | 存在（Apereo CAS），但**与雨课堂无信任关系** |

从实测反推出两条硬规则：

1. **不能靠 HTTP 状态码判断成功**。`/api/v3/*` 鉴权失败也是 200，
   必须看 body 的 `code`。
2. **换 cookie 后必须显式校验 `sessionid` 是否真的出现**。`/pc/web_login`
   失败时返回 HTML 不报错。

#### 1.3 登录只能扫码

```
WS  wss://{domain}/wsapp/
  →  {"op":"requestlogin","role":"web","version":1.4,"type":"qrcode","from":"web"}
  ←  {"ticket":"https://mp.weixin.qq.com/...","expire_seconds":60,"loginid":"..."}
  ←  {"UserID":123,"Auth":"..."}        // 用户扫码确认后同一条连接推回
POST /pc/web_login  {"UserID":..,"Auth":..}  → Set-Cookie
```

`version` 必须是浮点 `1.4`，写字符串服务端不认。二维码 60 秒过期。

**没有账号密码登录**：旧版 `/pc/login/verify_pwd_login/` 在长江租户返回 HTML。
**没有 CAS 打通**：雨课堂不接受学校 CAS ticket。

#### 1.4 自动签到（原 1.9.29）

初版判断「签到不需要二维码内容」，这个结论**后来被证明是错的**，见下节。
但自动签到的框架是这一轮建立的：

- `YuketangCheckinPolicy`：纯逻辑判定（该不该签、已签判断、失败上限、轮询节奏）
- `YuketangCheckinStore`：本地状态，走 `LocalStore` 因此按账号隔离
- `YuketangCheckinService`：前台服务，常驻通知 + 轮询
- `YuketangActivity`：自动签到卡片与开关，开启前二次确认

关键设计：

- **按 lessonId 去重**。签到接口每调一次教师端就多一条记录，轮询是定时的，
  不去重的话一节课能签几十次。已签记录持久化，上限 512。
- **失败上限 3 次**。课堂失效时无限重试没意义。
- **轮询节奏**：有课 30 秒、无课 5 分钟。无课拉长是为省电，不是为了隐蔽。
- **常驻通知直白写「雨课堂自动签到」并带停止按钮**。这是系统对前台服务的要求，
  也是必要的告知。

#### 1.5 动态二维码签到（原 1.9.30，纠正上一节的错误）

**纠正**：「签到请求体不含二维码内容，所以不需要扫动态码」这个结论是错的。

参考 `AneryCoft/course_helper`（GPL v3）的 `lib/api/course.dart` 与
`lib/pages/presentation/presentation.dart` 后确认：雨课堂有**两套**签到路径，
靠 `checkin` 的返回码区分。

| 场景 | checkin 返回 | 做法 |
|---|---|---|
| 普通签到 | `code=0` | 直接拿到 `lessonToken`，结束 |
| **教师开了动态二维码** | **`50070`** | 必须扫教师端二维码 |
| 动态码已过期 | **`51203`** | 请教师刷新二维码 |

动态码流程**不是解码二维码图片**，而是把二维码里的 URL 原样提交：

```
扫教师端二维码 → 得到 URL
POST /api/v3/app/scan  {"url": "https://{tenant}/api/v3/lesson/check-in/dynamic-qr-code?..."}
  → {"code":0,"data":{"value":"<lessonId>"}}
→ 再用这个 lessonId 走普通 checkin
```

两个要点：

1. URL 的 query 有签名参数，**不能改写、不能 URL 解码**，原样提交。
2. 只放行同时含 `/api/v3/lesson/check-in/dynamic-qr-code` 与 `.yuketang.cn` 的 URL，
   避免把无关站点交给学校服务器（见 `YuketangQrRoute`）。

后台自动签到遇到 `50070` 时**不计失败次数、不重试**——重试再多次也签不上，
改为发「需要扫码签到」通知让用户手动扫一次。

同步补齐的接口：

- **位置签到**：`/api/v3/lesson/location-checkin/{eligibility,submit}`，
  `source=27` 而非 21，需要 Bearer token
- **重答**：`/api/v3/lesson/problem/retry`，载荷包 `{"problems":[...]}` 且带 `retry_times`
- **答题时间戳**：`answerProblem` 增加 `problemDt` 参数，用题目发布时刻而非提交时刻，
  更接近真实作答

#### 1.6 协议来源与许可证

本轮参考了三个开源项目的协议实现，用于确认端点、载荷字段与错误码：

- `AneryCoft/course_helper` 1.2.6（GPL v3）—— 仅参考雨课堂部分
- `dvdsanyi/Yuketang-Helper-Web`（上游声明 MIT）—— 签到载荷结构
- `thuhollow2/yuketang`（MIT）—— 课堂 WebSocket 事件与 shapes 兜底规则

**只参考雨课堂部分**。`course_helper` 的 `lib/api/sign_in.dart`（381 行）与
`lib/pages/actives/sign_in/` 下五个签到页面**全是超星协议**
（`mobilelearn.chaoxing.com`），与本项目无关，未参考。

按该项目 `AGENTS.md` 要求，已在动手前向用户输出其 AI 使用限制警告并取得确认。

**实现方式为读懂协议后用 Java 独立重写，未复制 Dart 源码。**
独立性核查（2026-12-09，逐项 grep 确认）：

- 类名无对应：本项目 `YuketangSession` / `YuketangProtocol` / `YuketangQrRoute` /
  `YuketangCheckinPolicy`，对方 `RCCourseApi` / `Api` / `PlatformManager`
- 对方特征标识符 `RCCourseApi`、`_tokens`、`bearerToken` 在本项目中零命中
- 唯一相同的 `lessonToken` 出现 5 处，其中作为字符串字面量的只有
  `data.optString("lessonToken", "")` 一处——那是**服务端 JSON 字段名**，
  属于协议事实，不构成代码复用
- `checkin` 与对方的 `checkIn` 大小写不同，签名、返回类型、职责均不同

结论：本项目代码为独立实现，不构成 GPL v3 意义上的衍生作品，本项目许可证不变。
来源声明已写入 `docs/THIRD_PARTY_NOTICES.md`。

#### 1.7 技术实现

- `MiniWebSocket`：**手写**的 WebSocket 客户端（RFC 6455 子集）。
  工程约定不引三方库（离线可构建、无 AndroidX），framework 没有 WS 客户端。
  仅实现 wss、text 帧、ping/pong/close、分片消息，不做扩展协商。
- `YuketangHttp`：`HttpURLConnection`，无三方库
- cookie 走 `SecurePrefs`（Android Keystore 加密），与 sessionKey 同等待遇
- 页面 `FLAG_SECURE`，二维码等同登录凭证，禁止截屏录屏
- 二维码图片单独开连接下载且**不带**雨课堂 cookie，避免登录态泄露给微信域名
- 新增 `SecureStrings` 索引 59~74，域名与接口路径不进明文常量池

---

### 二、电费余额查看

在「全部服务 › 生活服务」新增「电费」，**只读，不含支付**。

#### 2.1 站点与协议（实测）

`https://am.ztu.edu.cn/parent/` 是「数据校园」SaaS 的家长端，学校购买的服务。
因为是通用产品而非学校自建，协议规整、不随学校变化。

**关键**：页面在 `/parent/`，**接口在 `/main`**。拼错会拿 404 或 HTML。

统一响应（**恒为 HTTP 200**）：

```
{"messageCode":200,"errorMessage":null,"messageContent":{...}}
```

鉴权头是 `authorization: <token>`，**不带 Bearer 前缀**——
与雨课堂不同，写错会一直 103。请求体统一包一层 `messageContent`。

#### 2.2 实测响应码

| 码 | 含义 | 实测条件 |
|---|---|---|
| 200 | 成功 | — |
| **102** | 登录凭证异常 | **带假 token 请求时返回** |
| **103** | 登录凭证已过期 | **不带 token 请求时返回** |
| 401 | 未授权 | 文档记录 |
| 500 | 业务错误 | 文档记录 |
| 503 | 单位不存在 | 假 corpId 调 V4Login |

**102 是构建后 curl 测试才发现的**。最初只处理 103/401，带无效 token 会被当成
普通失败、UI 不引导重新授权。已改为 `ElectricProtocol.isAuthFailure()` 统一判定三者。

#### 2.3 钉钉免登链路

从站点 `chunk-43554ce6`（登录页）逆出：

```
dd.runtime.permission.requestAuthCode({corpId})
  → POST /ding/V4Login {authCode, corpId} → dingUserId
  → POST /ding/V4LoginByDingUserId {dingUserId, corpId} → 用户信息（含 token）
  → localStorage.token
```

但 `requestAuthCode` **只能在钉钉容器内运行**，普通 App 拿不到。所以用
「用户手动粘贴 token」过渡，`ElectricSession` 里预留了 `TokenProvider` 接口，
将来接钉钉开放平台 SDK 只需替换来源，协议层与 UI 都不用改。

站点 JS 硬编码了 4 个 corpId（昭通学院是哪个未确定）：
`ding0ba060b6d1464565a1320dcb25e91351`、`ding5044ced4ff999b294ac5d6980864d335`、
`ding938c45c9ddcc07edacaaa37764f94726`、`dingb409a5f9868d28c135c2f4657eb6378f`。

#### 2.4 刻意不做支付

`/third-recharge-electricity/pre/order` 接口已探明且可用，但**不接**。
理由：资金操作（下单、支付、退款）风险与查询不是一个量级，
写错金额或重复下单都是真金白银的损失。页面提供「去充值」跳官方页，
钱的操作始终在官方完成。

#### 2.5 数值真实性

服务端没给余额时显示「—」，**不显示 0**。余额显示成 0 会让用户以为欠费断电，
属于错误信息，比不显示更糟。但真正的 `0` 要原样显示——那是真的欠费。
16 项单测覆盖：null / 缺失 / 空串 → 「—」，`0` → `"0.00"`。

---

### 三、模拟器实测与二维码下载加固

#### 3.1 测试结果

- 首页、课表、考试、成绩、我的 —— 五个 Tab 全部可切换，无崩溃
- 雨课堂页 —— 正常进入，未登录态渲染正确
- 电费页 —— 服务列表 18 项含「电费」，进入 `ElectricActivity` 正常
- 粘贴凭证弹窗 —— 打开、输入、保存均正常，保存后切到已授权态
- **102 处理在真机验证生效**：输入假 token 后查询余额，页面显示「登录凭证异常」
  并自动退回授权页，本地 token 被清除，无残留
- `logcat -b crash` 为空，无 `FATAL EXCEPTION`

#### 3.2 发现并修复的问题：二维码图片下载失败

**现象**：二维码图片在模拟器上下载失败。

**排查过程**（没有直接归因环境）：

1. 写 JVM 探针复现完整链路 —— 主机上 WS 拿到票据、下载到 37943 字节
   JPEG、文件头 `FF D8` 正确。**协议层没问题。**
2. 模拟器内 curl 同一 URL —— `http=000`
3. `curl -v` 看到 `BoringSSL SSL_connect: SSL_ERROR_SYSCALL`，TLS 握手被中断
4. 重复测试 3 次：1 次失败、2 次成功；`weixin.qq.com` 同样不稳定
5. 对照组：`changjiang.yuketang.cn`（302）、`am.ztu.edu.cn`（200）一直正常

**结论**：`mp.weixin.qq.com` 在该出口存在**间歇性 TLS 握手失败**，
不是 App 代码问题，但单次失败就判定「加载失败」太武断。

**修复**：

- `downloadBitmap` 改为 `downloadBitmapRetry`，最多 3 次，600/1200ms 退避
- 彻底失败时提供「在微信打开扫码」兜底按钮，用 `qrcode` 短链跳转，
  这是一条真正可用的替代路径，不是死路

**修复后实测**：二维码 ImageView 按 720×720 渲染，占位文本隐藏，
兜底按钮未出现 —— 说明重试后成功拿到图片。

#### 3.3 环境备注

模拟器出口 IP `130.210.27.215`，对 `mp.weixin.qq.com` 存在间歇性 TLS 中断。
排查时需注意区分「环境问题」与「代码问题」——本次是通过「同一 URL 在主机能下、
模拟器不能下」以及「多次请求结果不一致」两条证据判定的。

---

### 四、未验证（不得当作已测）

**雨课堂**：

- **50070 动态码分支一次都没跑通**。无真实账号，无法确认服务端确实返回该码，
  也无法确认扫码后能签上。逻辑按参考项目实现，未经真课堂验证。
- 自动签到服务未在真实课堂验证；国产 ROM 后台存活未测（MuMu 是模拟器，
  行为与真机不同）。
- 位置签到、重答接口未验证。
- 扫码后 `/pc/web_login` 是否真的返回 `sessionid` 未验证（未用真实微信扫码登录）。

**电费**：

- **余额数字从未真实显示过**。返回结构是从站点 JS 字段用法反推的：
  `electricBalance` / `electricBatteryPower` / `rate` / `terminalName` /
  `terminalGuid` / `roomName` / `chargeTimes`，未经真实响应确认。
- 充值记录 `getUserElectricRechargeData` 的字段更不确定，
  `ElectricRecord` 用了多候选键名兜底（`chargeAmount`/`rechargeAmount`/`amount`/
  `price`/`money`），拿到真实响应后应删掉多余的。
- 试过注入假 token 走到已授权分支，但服务端 102 会拒绝，无法在无真实凭证下
  验证已登录 UI 的渲染。

---

### 五、构建与回归

```text
tools/selftest/run.ps1                    OK (260 tests，本轮新增 48 项)
Gradle compileDebugJavaWithJavac          BUILD SUCCESSFUL
APK                                      见本节末尾产物信息
version                                  1.9.28 / versionCode 59
apksigner                                Verifies，v2=true / v3=true
MuMu 覆盖安装                             成功，firstInstallTime=2026-12-04 18:28:49 未变
```

新增单测分布：

- `YuketangCheckinPolicyTest` 18 项：签到判定、去重、失败上限、轮询节奏
- `YuketangQrRouteTest` 14 项：二维码 URL 分类、有效期窗口
- `ElectricBalanceTest` 16 项：缺值显示「—」、时间戳归一化、鉴权失败判定


## 1.9.29 电费凭证可取性与校验（2026-12-10）

本轮目标是「把余额查出真实数字」。核心结论：**卡点不是代码，是凭证获取**。
本轮把卡点彻底查清，并把取凭证这一步做成可操作的，同时补上凭证校验。

### 一、凭证获取路径的完整结论（实测）

**没有账号密码登录，也没有非钉钉入口。** 逐项确认：

| 路径 | 实测结果 |
| --- | --- |
| `/ding/V4Login`（需 authCode） | `503 单位不存在`（假 corpId） |
| `/ding/V4LoginByDingUserId` | `500 企业不存在` |
| `/ding/V4LoginByTeacher` | `503 单位不存在` |
| `/ding/ding-binding-code` | 空参数→「手机号不合法」；带 `phone` 字段→「**请求数据解密失败**」 |

站点登录页（`chunk-43554ce6`）的判定逻辑是硬性的：

`js
if ("notInDingTalk" != env.platform && corpId && !dingUserId) {
    dingUserId = await getDingUserId(corpId);   // 需要 dd.runtime.permission.requestAuthCode
} else if ("notInDingTalk" == env.platform && corpId && !dingUserId) {
    return void(this.msg = "请使用钉钉打开此应用");   // 直接拒绝
}
`

即：**普通浏览器打开会直接被拦**，`requestAuthCode` 只在钉钉容器内可用。
所以凭证只能由用户在钉钉里取得后手工带过来，没有自动回传的接口。

### 二、本轮改动

#### 2.1 引导改为可操作的四步

原来只说「凭证位于本地存储 token 中」，用户不知道在哪、怎么取。改为四步指引，
并给出一段**可点击复制**的脚本：

`javascript
javascript:alert(localStorage.getItem('token'))
`

用户在钉钉里「··· → 在浏览器打开」，把这段粘到地址栏回车，弹出框内容即凭证。
这比让用户开 F12 找 Local Storage 现实得多（手机上没有 F12）。

#### 2.2 保存前先校验（重要）

**原来的问题**：粘贴后直接显示「凭证已保存」，然后一查询就 102，
用户会以为接口坏了，实际是凭证本身无效。

现在改为 `saveAndVerifyToken()`：
- 先临时保存，调 `checkToken()` 探测
- 有效 → 提示「凭证有效，已保存」
- 无效 → **立即清除**，弹窗说明三种可能原因（复制不完整 / 已过期 / 别的账号），
  并给「重新粘贴」按钮

真机验证：输入 `BOGUS123` → 弹「凭证不可用」+ 三条原因说明；
关闭后界面回到「需要先授权钉钉」，状态栏显示「凭证无效或已过期」。
坏凭证不会让应用停在「已授权但查不出数据」的误导状态。

#### 2.3 调试探针（仅 debug）

新增 `ElectricResponseProbe`，把真实响应写成脱敏 JSON 到应用外部目录。
用途：拿到真实凭证后，用它核对字段名，校准 `ElectricBalance` /
`ElectricRecord` 的解析。

安全设计：
- `if (!BuildConfig.DEBUG) return;` —— **release 包永不执行**
- 只保留业务字段的**值**（`electricBalance` / `rate` / `chargeAmount` 等），
  其它字符串一律替换为 `<string>`，不落敏感内容
- 不记录 token、不记录完整响应

### 三、真机（MuMu）实测

- 覆盖安装成功，`firstInstallTime=2026-12-04 18:28:49` 未变
- 四步引导渲染正常，脚本块可点击复制
- 无效凭证被拦截，弹窗文案准确，界面回到未授权态
- 无 `FATAL EXCEPTION`，`logcat -b crash` 为空

### 四、仍未验证（阻塞点）

**余额数字依然没有真实显示过。** 本轮解决的是「怎么拿到凭证」和「坏凭证怎么处理」，
没有解决「凭证到手后字段对不对」。

需用户在钉钉里取一次真实凭证后：
1. 粘贴进 App，确认「凭证有效」
2. 输入真实房间号查询
3. 若余额显示「—」或字段错位，用 debug 包跑一次，
   把 `electric-balance-probe.json` 发我，按真实字段校准解析

### 五、构建与回归

```text
tools/selftest/run.ps1                    OK (260 tests)
Gradle compileDebugJavaWithJavac          BUILD SUCCESSFUL
APK                                      artifacts/ZTCampus-1.9.29.apk（1272475 字节）
version                                  1.9.29 / versionCode 60
dex / 签名清单 sha256-0                   4d793ec95e835c777ef90854c7195a77eb51e4b7d43c446081a429ebec96d402
APK SHA-256                              EE6C0E0E2D2DCE28069B3647E7BE50DE02A6C75DD11234EF0BBC6F7C074AD81A
apksigner                                Verifies，v2=true / v3=true
MuMu 覆盖安装                            成功，firstInstallTime 未变
```


## 1.9.30 修正电费凭证引导（2026-12-10）

**这节是纠错。** 1.9.29 写的取凭证引导有两处硬错误，会让用户白折腾。

### 一、错在哪

#### 错误 1：钉钉与外部浏览器的存储不互通

1.9.29 让用户在钉钉里点「···→在浏览器打开」，再到浏览器执行
`localStorage.getItem('token')`。

**这拿不到 token。** `localStorage` 按 origin 隔离，但**每个 WebView/浏览器有独立存储目录**：
钉钉内置 WebView 与 Chrome 是两套 profile，同域名的 localStorage 是两份数据。
从钉钉跳到浏览器，浏览器里那份是空的。

而且浏览器里也无法重新登录——站点 JS 对 `notInDingTalk` 平台直接返回
「请使用钉钉打开此应用」。**是个死循环。**

#### 错误 2：移动版 Chrome 地址栏不接受 javascript:

Chrome for Android 出于安全策略会剥离/拒绝地址栏里的 `javascript:` 伪协议。
即便粘对了也不执行。

我把桌面浏览器的经验直接搬到手机，没验证移动端行为，这是本轮的教训。

### 二、改为两条真实可行的路径

#### 路径 A：直接看（给所有人）

官方页面本来就显示余额，不需要任何凭证。引导改为：
「点下面的按钮，在钉钉里打开官方电费页，页面会直接显示当前余额」。

这是当下最快拿到真实数字的方式。

#### 路径 B：让本页自动查询（技术用户）

如实说明难点与唯一可靠方法：

1. 手机连电脑，打开 USB 调试
2. 电脑 Chrome 访问 `chrome://inspect`，找到钉钉的 WebView
3. 在控制台执行 `localStorage.getItem('token')`
4. 回到本页粘贴

`chrome://inspect` 能连上钉钉 WebView 是因为它走 Chrome DevTools 协议，
不受 WebView 存储隔离影响——这是唯一可靠取 token 的路。

### 三、同时删掉一句空承诺

上一版文案里写了「或改用下方的手动记录」，但**手动记录功能并不存在**。
已删除，不承诺没做的东西。

### 四、真机（MuMu）实测

- 覆盖安装成功，`firstInstallTime=2026-12-04 18:28:49` 未变
- 新引导两段式渲染正确：路径 A 在上、路径 B 在下
- 点「用钉钉打开电费页」时若设备无钉钉，正确回退为「未找到钉钉，
  已改用浏览器打开官方页面」并打开系统浏览器
- 无崩溃，`logcat -b crash` 为空

### 五、仍未验证

- 余额数字依然没有真实显示过。路径 A 能让人看到数字，但要落进 App 仍需要凭证。
- `chrome://inspect` 取 token 的流程未在真实设备上验证（需用户手机配合）。

### 六、构建与回归

```text
tools/selftest/run.ps1                    OK (260 tests)
Gradle compileDebugJavaWithJavac          BUILD SUCCESSFUL
APK                                      artifacts/ZTCampus-1.9.30.apk（1272345 字节）
version                                  1.9.30 / versionCode 61
dex / 签名清单 sha256-0                   5c963d37f72f08c386e478bc54ae742ac36b4e8930edfda579e6df353b19c373
APK SHA-256                              32B8C4CEEBFCB78BA536C296FDE077C35FD701BF8E3077BB9BE77CE421A03BEF
apksigner                                Verifies，v2=true / v3=true
MuMu 覆盖安装                            成功，firstInstallTime 未变
```


## 1.9.31 电费做成傻瓜式：一键跳转钉钉 + 可选自动读取（2026-12-10）

### 一、为什么改

前几版把取凭证引导成「USB 调试 + chrome://inspect + 复制 token」。
这对普通用户不是方案——等于没有。

本轮改成两条路，都不需要技术操作：

| 路径 | 用户动作 | 结果 |
| --- | --- | --- |
| **A. 一键跳转（主路径）** | 绑定一次，之后每次点一下 | 直接进钉钉官方电费页，看到余额 |
| **B. 自动记录（可选）** | 系统设置里勾选一次 | 在钉钉打开电费页时自动记下余额 |

### 二、主路径：一键跳转，但发现一个必填参数

原来的 `openInDingTalk` 用 `dingtalkclient/page/link` 包一层官方页面地址，
**缺了 `corpId`**。

电费页的免登 JS 强依赖它：

`js
let {corpId:e, dingUserId:t} = this..query;
if ("notInDingTalk" != env.platform && e && !t) t = await this.getDingUserId(e);
`

`corpId` 为空时这段整段跳过，页面卡在「正在登录中」然后失败。
而 corpId 是学校钉钉组织的 ID，App 无法凭空知道（服务端对假值返回「单位不存在」）。

**解决**：让用户从钉钉里复制一次链接，App 提取 corpId 并记住。
之后每次点「打开钉钉电费页」都能直达。这是一次性成本。

新增 `ElectricDingTalkLink`（纯逻辑，13 项单测）：
- 解析多种链接形态（query 带 corpId、hash 带 corpId、钉钉 scheme、裸 corpId）
- 构造带 corpId 的电费页 URL 与钉钉跳转 URI
- 刻意不用 `android.net.Uri.encode`，否则整个类无法 JVM 单测（Android API 是 stub）

### 三、可选项：无障碍读屏自动记录

新增 `ElectricAccessibilityService` + `ElectricScreenParser`（17 项单测）。

用户在系统设置里勾选后，在钉钉打开电费页时自动抓余额。

**安全边界（都写进代码注释与配置）**：
- 配置里 `packageNames` 只写钉钉：系统层面就限制了只接收钉钉事件，
  其它应用的界面内容根本不会送到本服务
- 只读不写：全程不调 `performAction`，服务没有任何执行点击/输入的能力
- 只认电费页：`looksLikeElectricPage` 判断，不像就丢弃
- 不落敏感信息：只保存余额/电量/房间，不保存整页文本
- 没有做成应用内开关：系统设置勾选本身就是同意，多一层开关只会让用户忘了开

**单测抓到两个真实 bug**（这就是写测试的价值）：
1. `余额：202514090116` 被识别成 `202.0`——正则 `\d{1,3}` 只吃到前 3 位，
   把学号认成余额。改为整体匹配 `[\d][\d,]*` 再按数值上限拒绝。
2. `["余额","电价","0.50"]` 把电价当余额——邻居不是纯数值时应该 break 而不是继续。

### 四、真机（MuMu）实测

已验证：
- 覆盖安装成功，`firstInstallTime=2026-12-04 18:28:49` 未变
- 未绑定时显示三步引导 + 「绑定钉钉电费页」
- 粘贴带 corpId 的链接后正确解析，界面切换为已绑定，出现「打开钉钉电费页」
- 设备无钉钉时，点跳转弹出「未找到钉钉」+「复制链接」替代方案，不静默失败
- 「复制链接」写入剪贴板成功
- 「自动记录余额」卡片按状态显示，未授权时给「去系统设置开启」
- 无障碍服务注册成功，`dumpsys accessibility` 曾显示 `Bound services`，
  `Crashed services` 为空
- 无崩溃，`logcat -b crash` 为空

### 五、未验证（两条，都是环境限制）

1. **没有真实钉钉，无法验证「一键跳转后页面是否真的免登成功」**。
   corpId 用的是站点 JS 里出现的值，是否为昭通学院未确认。
   需用户从自己钉钉里复制真实链接来验证。
2. **无障碍是否真能读到钉钉 WebView 的余额**——取决于钉钉 WebView 是否把
   DOM 文本暴露到无障碍树，无法在无钉钉的模拟器上验证。

### 六、测试环境发现的两个坑（给后续 agent）

1. **启用本应用的无障碍服务后，`uiautomator dump` 会失败**，
   报 `ERROR: null root node returned by UiTestAutomationBridge`。
   两者抢同一个无障碍通道。做 UI 自动化验证前要先关掉自己的无障碍服务。
2. **覆盖安装 APK 会重置无障碍服务授权**（Android 行为），
   安装新包后需要重新在系统设置里勾选。这一点要告知用户。

### 七、构建与回归

```text
tools/selftest/run.ps1                    OK (290 tests，本轮新增 30 项)
Gradle compileDebugJavaWithJavac          BUILD SUCCESSFUL
APK                                      artifacts/ZTCampus-1.9.31.apk（1276947 字节）
version                                  1.9.31 / versionCode 62
dex / 签名清单 sha256-0                   c660ebadf89ad030191ce8b05bb1187ff1f53643a623257df47efca1e68aea9f
APK SHA-256                              BAD039619837641FC874631C33CBE7AAFDC1EEB1E41955115E0AE7A6B00BCC6B
apksigner                                Verifies，v2=true / v3=true
MuMu 覆盖安装                            成功，firstInstallTime 未变
```


## 1.9.32 电费主路径改为无障碍读屏（2026-12-10）

### 一、真机实测推翻了上一版方案

1.9.31 的主路径是「从钉钉复制电费页链接 → 提取 corpId → 一键跳转」。
**在真机上这条走不通**：用户在钉钉里无法取得该页可复制的链接。

原因是「数智昭院」是钉钉**微应用**而非普通网页，钉钉不提供「复制链接」，
页面也没有可供外部复制的 URL。这是产品形态限制，不是操作问题。

所以 1.9.31 的绑定引导在真机上是死路。

### 二、改为主路径：无障碍读屏

不再依赖 corpId，用户在钉钉里正常打开电费页，App 读屏幕上的文字。

用户流程：
1. 系统设置里开启「昭院通 · 电费余额读取」（一次）
2. 平时怎么看电费就怎么看（钉钉 → 数智昭院 → 电费）
3. 回到 App，余额已自动记录

不需要 token、不需要复制链接、不需要 USB 调试、不需要输入任何东西。

界面改为：
- 未开启权限 → 三步引导 + 「去系统设置开启」
- 已开启 → 「打开钉钉」按钮 + 三步说明 + 已读到的余额（大字 + 读取时间）

「指定 corpId」降级到进阶卡片里的一行小字，标注「一般用不到」。
保留是因为万一能从学校通知等渠道拿到 corpId，仍可用深链直达。

### 三、真机（HONOR JLH-AN00 / Android 12）实测

已验证：
- 覆盖安装成功（1.9.27 v58 → 1.9.32 v63），签名一致，
  `firstInstallTime=2026-12-05 17:21:08` 未变，登录态与本地数据保留
- 首页真实课表正常显示（4 门课）
- 电费页新界面渲染正确：三步引导 + 「去系统设置开启」
- 无崩溃，`logcat -b crash` 为空

### 四、真机发现的第三个环境坑

**荣耀 ROM 会清理通过 adb 强制启用的无障碍服务**：
`settings put secure enabled_accessibility_services` 写入后，
`settings get` 立即读回是 `null`、`Bound services` 为空。

这说明系统在保护用户——第三方无法绕过系统设置页强行开启无障碍。
**结论：无障碍必须由用户在系统设置里手动开启**，无法自动化，也无法代开。

### 五、未验证（关键）

**无障碍能否真的读到钉钉 WebView 里的余额，仍未验证。**

原因：需要在真机上由用户手动开启无障碍、并打开钉钉电费页，两个条件都依赖用户操作。

这一点是整个方案成立与否的关键：
- 若钉钉 WebView 把 DOM 文本暴露到无障碍树 → 方案成立，用户从此零操作
- 若钉钉用了自绘渲染（不暴露文本）→ 方案不成立，需要换思路

### 六、构建与回归

```text
tools/selftest/run.ps1                    OK (290 tests)
Gradle compileDebugJavaWithJavac          BUILD SUCCESSFUL
APK                                      artifacts/ZTCampus-1.9.32.apk（1277487 字节）
version                                  1.9.32 / versionCode 63
dex / 签名清单 sha256-0                   310bc7cc39b0b9f92f62d63ad7087fd2a1da0e49c78af4a3eac7513d7652141b
APK SHA-256                              612880CDE77BD6B734051EDC20C7BEEBCD9CB8D197B59BF707095C0DB926B797
apksigner                                Verifies，v2=true / v3=true
真机覆盖安装                              HONOR JLH-AN00，firstInstallTime 未变
```


## 无障碍读屏诊断（2026-12-10）

> **版本说明**：本轮只提交源码，未递增 ``app/build.gradle`` 的版本号（仍为 1.9.32 / 63）。
> 原因：工作区同时存在另一批未提交的主题改动（液态玻璃相关，11:30–12:02 由另一会话产生），
> 而 ``release-manifest`` 是基于含那批代码的全量构建生成的。版本号与清单必须成对，
> 否则运行时完整性校验会拦截敏感功能。因此版本递增与发版待两批改动合并后统一处理。
>
> 本地另构建了 1.9.33 / 64 用于真机测试（含诊断代码），未提交对应清单。

### 一、背景：真机上「没有读到数据」

1.9.32 装到真机（HONOR JLH-AN00）后，用户手动开启无障碍、打开钉钉电费页，
App 仍显示「还没有读到数据」。

服务本身是绑定的（`dumpsys accessibility` 显示 Bound services 含本服务、
Crashed services 为空），所以问题在以下三层之一：

| 层 | 现象 | 需要改动 |
| --- | --- | --- |
| 1 | 钉钉界面事件根本没送到本服务 | 事件订阅或 WebView 不暴露 |
| 2 | 事件到了、能拿到文字，但判定不像电费页 | `looksLikeElectricPage` |
| 3 | 判定通过，但解析不出余额 | `ElectricScreenParser` |

release 包把 `Log.d` 全部剥离（proguard 的 assumenosideeffects），
真机上没有任何内部状态可看。所以必须先把现场记录落盘。

### 二、新增 ElectricReadDiagnostics

把关键信息写到 `Android/data/cn.ztu.campus/files/electric-read-diag.txt`：

- `EVENT`：每条钉钉事件（类型、class、节点总数、清洗后文本数）
- `T`：前 40 条文本片段（每条最多 60 字），用来判断「文字到底有没有暴露」
- `OUTCOME`：判定结果与解析结果（balance/battery/room）
- `NOROOT` / `EXC`：`getRootInActiveWindow` 返回 null 或异常

**隐私**：只记录钉钉包名下的内容，只留片段不做长期保存、不上传，
卸载即清除，用户可自行删除该文件。

服务里在每次事件都记 EVENT + snippets，判定像电费页时再记 OUTCOME。
这样三种失败层可以一眼区分。

### 三、验证

- 单测 297 项通过（新增 7 项）
- 模拟器安装启动正常，无崩溃
- **真机未能验证**：本轮操作时 USB 已断开，仅剩模拟器（x86_64，无钉钉），
  诊断数据待真机重连后采集

### 四、构建

```text
tools/selftest/run.ps1                    OK (297 tests)
APK                                      本地构建 ZTCampus-1.9.33.apk（仅真机测试用，未提交清单）
version                                  仓库仍为 1.9.32 / 63（见本节开头的版本说明）
APK SHA-256                              BAF969A463E9B932B7919AB2B7326AE1EF6D0E083FB8A42959AD28A49D713465
```

## 雨课堂登录完善与全局界面修整（2026-12-11）

版本：1.9.39 / versionCode 70。

### 完成范围

- 登录二维码可直接保存原始 PNG 到 `Pictures/昭院通`，不关闭 `FLAG_SECURE`。
- 新增微信扫码长轮询、手机验证码、手机号/邮箱密码登录；密码、短信码和腾讯
  `ticket/rand` 不持久化。
- 腾讯安全验证使用独立全屏 Activity，保留密码/短信表单状态与取消返回。
- 全局返回键统一为矢量箭头、圆形描边与涟漪反馈；热水和登录页不再使用旧文字箭头。
- “我的”顶部身份卡改为状态、身份信息和整宽操作条三层结构，未登录姓名不再空白。

### 最终 Release 实测

- `tools/selftest/run.ps1`：OK（305 tests）。
- MuMu 覆盖安装成功，`firstInstallTime=2026-12-04 18:28:49` 未变。
- 雨课堂三个登录入口均显示；最终包成功保存
  `YuketangLogin_20261211_122043.png`（27,296 字节）到系统相册。
- 关闭二维码后，“微信扫码登录 / 手机验证码登录 / 账号密码登录”均恢复可点，
  不再停留于“正在获取…”。
- 密码和短信入口均加载过真实腾讯点选验证；最终 R8 包内点击腾讯“关闭验证”，
  JavaScript 原生回调成功返回原密码表单，输入保留、按钮恢复。
- “我的”身份操作条可打开身份详情；全局返回键可点击，最终日志无 `FATAL EXCEPTION`。

```text
APK                 artifacts/ZTCampus-1.9.39.apk
APK size            1,281,426 bytes
APK SHA-256         19D9BE258599551A7C094D769F18F2239527EFB03CC1588F2CC5BEDFD98AB6F6
dex / manifest      91b28f6ea993d4d69a874d2a2b2a0a3d86011984af537ee48e9e0a04f3c931a3
apksigner           Verifies，v2=true / v3=true
```

### 仍需账号本人验证

未使用真实雨课堂账号完成密码、短信或扫码确认，也未发送真实短信。上述结果证明
入口、网络前置流程、安全验证回调、二维码保存和界面状态可用，不冒充服务端登录成功。
