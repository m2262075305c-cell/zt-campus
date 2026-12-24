# 雨课堂接入（1.9.39）

> 初次接入于 2026-12-09，登录流程于 2026-12-11 更新。
> 结论先说：**二维码获取与保存、三种登录入口及腾讯安全验证页已实测；真实账号的登录确认、课堂列表、签到、答题和课堂 WebSocket 仍需账号本人验证。**

---

## 一、为什么是「长江雨课堂」

不是猜的，学校两处官方文件互相印证：

1. [昭通学院雨课堂教学服务单一来源采购公示](https://www.ztu.edu.cn/info/1042/14611.htm)（2026-05-15）
   - 「学校自 2020 年引入雨课堂教学服务平台……每学期服务师生 1 万余人次，累计支撑教学活动 14.75 万余次」
   - 「**仅北京慕华信息科技有限公司可满足本项目需求**」
2. [教务处网络在线教学质量报告](http://jwc.ztu.edu.cn/tkbtx.pdf)
   - 「经多次调试后**启动了「长江雨课堂」分中心**」

所以租户域名是 `changjiang.yuketang.cn`，不是通用版 `www.yuketang.cn`。
`YuketangSession.domain()` 固定返回前者，后者作为 `domainGeneric()` 备选保留。

---

## 二、实测结论（2026-12-09）

| 项目 | 结果 |
|---|---|
| `wss://changjiang.yuketang.cn/wsapp/` 握手 | **HTTP 101**，通过 |
| 发 `requestlogin` 拿二维码 | **成功**，返回 `mp.weixin.qq.com/cgi-bin/showqrcode` 直链 |
| 返回字段 | `op, loginid, expire_seconds=60, ticket, qrcode, isReply` |
| 无 cookie 访问 `/api/v3/*` | HTTP **200** + `{"code":50000,"msg":"UNAUTHENTICATED"}` |
| 无 cookie 访问 `/v2/api/web/courses/list` | HTTP **401** |
| 无 cookie 访问 `/pc/web_login` | HTTP 200 但返回 **HTML 登录页**，不是 JSON |
| `cas.ztu.edu.cn` | 存在（Apereo CAS + 钉钉/微信登录），但**与雨课堂无信任关系** |

### 从实测反推出来的两条硬规则

1. **不能靠 HTTP 状态码判断成功**。`/api/v3/*` 鉴权失败也是 200，
   必须看 body 的 `code`。→ `YuketangHttp.Response.isBusinessOk()`
2. **换 cookie 后必须显式校验 `sessionid` 是否真的出现**。旧网页接口失败时可能返回
   HTML 而不报错，App 接口也可能只返回业务成功。当前所有登录成功分支都在
   `YuketangSession.finishLogin()` 统一检查 `sessionid`，不能只相信 HTTP 状态码。

---

## 三、协议清单

### 登录（2026-12-11 更新）

```
GET  /api/v3/user/login/pre-info
  ← data.{qrImage,qrContent,token}
POST /api/v3/user/login {"token":"..."}       // 长轮询，扫码确认后写 sessionid

POST /api/v3/user/code/send                   // 手机验证码发码
POST /api/v3/user/code/verify                 // 先校验短信验证码
POST /api/v3/user/login/app                   // type=1 手机密码 / 2 邮箱密码 / 3 短信验证码
GET  /v/course_meta/user_info                 // App 用户信息
```

App 登录请求带 `x-client=app`、`xtbz=ykt` 等雨课堂 Android 请求头。
发送短信验证码和密码登录需要腾讯安全验证的 `ticket/rand`；验证码登录先调
`code/verify`，再调 `login/app`。密码、验证码和验证票据都不落盘，只有会话 Cookie
通过 `SecurePrefs` 保存。

**纠正旧结论**：此前只测试了旧版 `/pc/login/verify_pwd_login/`，该网页接口返回 HTML
并不能证明 App 登录不可用。参考项目的 `RCLoginApi` 使用上述独立 App 协议。
**没有 CAS 打通**：雨课堂不接受学校 CAS ticket。

二维码有效期约 60 秒。用户可主动把已下载的二维码原图保存到系统相册，功能不依赖
截屏；保存行为不关闭 `FLAG_SECURE`，也不读取相册已有内容。

### 课堂

| 用途 | 方法 | 路径 |
|---|---|---|
| 在上的课 | GET | `/api/v3/classroom/on-lesson-upcoming-exam` → `data.onLessonClassrooms[]` |
| 签到 | POST | `/api/v3/lesson/checkin` |
| 拉课件 | GET | `/api/v3/lesson/presentation/fetch?presentation_id={id}` |
| 交卷 | POST | `/api/v3/lesson/problem/answer` |
| cookie 有效性 | GET | `/api/v3/user/basic-info` |

签到载荷：

```json
{"source": 21, "lessonId": "123456", "joinIfNotIn": true}
```

`source`：`5`=公众号/网页 `14`=课堂暗号 `21`=二维码 `22`=暗号 `23`=APP。
本工程默认用 `SOURCE_QRCODE`（21），与用户手动扫码等价。

返回里拿三样东西：
- `data.lessonToken` → WebSocket hello 的 `auth`
- `data.identityId` → WebSocket hello 的 `userid`
- 响应头 `Set-Auth` → 后续接口的 `Authorization: Bearer ...`（每次响应都可能刷新）

### 动态二维码签到

**注意**：这里有一条容易搞错的岔路。雨课堂有两套签到，靠 `checkin` 的返回码区分：

| 场景 | checkin 返回 | 做法 |
| --- | --- | --- |
| 普通签到 | `code=0` | 直接拿到 `lessonToken`，结束 |
| 教师开了动态二维码 | **`50070`** | 必须扫教师端二维码 |
| 动态码已过期 | **`51203`** | 请教师刷新 |

收到 `50070` 时，**不是**去解码二维码图片，而是把二维码里的 URL 原样提交：

```
扫教师端二维码 → 得到 URL
POST /api/v3/app/scan  {"url": "https://{tenant}/api/v3/lesson/check-in/dynamic-qr-code?..."}
  → {"code":0,"data":{"value":"<lessonId>"}}
→ 再用这个 lessonId 走普通 checkin({"source":21,"lessonId":x})
```

两个要点：

1. URL 的 query 里有签名参数，**不能改写、不能 URL 解码**，原样提交。
2. 只放行同时含 `/api/v3/lesson/check-in/dynamic-qr-code` 与 `.yuketang.cn` 的 URL，
   别把无关站点交给学校服务器（见 `YuketangQrRoute`）。

后台自动签到遇到 `50070` 时不做重试——重试再多次也签不上，改为发通知让用户手动扫一次。

### 位置签到

与普通签到是不同接口，`source` 用 **27** 而不是 21：

```
GET  /api/v3/lesson/location-checkin/eligibility   （先查是否需要位置签到）
     → data.needLocationSignIn / data.session{centerLat,centerLng,radiusM,...}
POST /api/v3/lesson/location-checkin/submit
     {"lat":"..","lng":"..","lessonId":"..","source":27,"address":".."}
```

### 重答

已提交过的题要改答案，走另一个接口，载荷包一层：

```
POST /api/v3/lesson/problem/retry
     {"problems":[{"problemId":..,"dt":..,"problemType":..,"retry_times":null,"result":..}]}
```
### 课堂 WebSocket

```
WS wss://{domain}/wsapp/
  → {"op":"hello","userid":..,"role":"student","auth":lessonToken,"lessonid":..}
```

| op | 含义 |
|---|---|
| `hello` / `fetchtimeline` | 首包，`timeline[]` 里有历史课件 |
| `showpresentation` / `presentationupdated` / `presentationcreated` / `showfinished` | 换课件 |
| `slidenav` | 老师翻页 |
| **`unlockproblem`** | **发题**，`problem.prob` 是题目 id |
| `extendtime` | 延长答题时间 |

### 答题载荷

```json
{"dt": 1700000000000, "problemId": 123, "problemType": 1, "result": ["A"]}
```

- `dt` 要减一个 0~1000 的随机数，否则同秒重复提交会被判重
- 主观题（type=5）的 `result` 是对象：`{"content":"...","pics":[{"pic":"","thumb":""}]}`
- 填空题的 `result` 长度必须等于 `blanks` 数组长度

### 题干解析的坑

`problem.body` 为空时题干藏在 `slide.shapes[]`，要取 `Left` 最小的 shape 的 `Text`。
这是雨课堂把题干当画布对象渲染的历史遗留。→ `YklProblem.bodyFromShapes()`

---

## 三点五、1.9.52 新增（课堂动态 + 就地作答）

- 课堂 WebSocket 事件不再只写状态栏：课件、发题、延长、签到、断线都会进「课堂动态」流水。
- `unlockproblem` 触发后自动 `fetchPresentation`，用 `findByProblemId` 取题并渲染卡片；
  选择题点选、主观题输入，提交走 `answerProblem`，失败可重试，已提交可重答。
- 仅支持单选/多选/投票/判断/主观；填空题提示到官方客户端完成（多空载荷未验证）。
- 参考 course_helper 1.2.8 的题目模型与签到类型划分，协议仍以本工程实测为准。

## 四、代码结构

```
app/src/main/java/cn/ztu/campus/yuketang/
├── YuketangProtocol.java   常量、题型、错误码
├── YuketangSession.java    会话：登录态 + 全部业务接口
├── YuketangHttp.java       HTTP 客户端（HttpURLConnection）
├── CookieJar.java          cookie 容器
├── MiniWebSocket.java      旧版 WebSocket 客户端（保留作历史兼容，不再接入课堂）
├── LessonSocket.java       课堂实时监听（Java-WebSocket 传输 + 原消息解析）
├── YklLesson.java          课堂模型
├── YklProblem.java         习题模型 + shapes 兜底
├── YklPresentation.java    课件模型
└── QrTicket.java           二维码模型
```

UI：`app/src/main/java/cn/ztu/campus/ui/YuketangActivity.java`

**WebSocket 传输（1.9.64 起）**：使用仓库内置的 Java-WebSocket 1.5.7 纯 Java jar，
保持离线可构建、无 AndroidX。`LessonSocket` 仍负责 hello、课件、翻页、发题与延时事件，
保留 15 秒握手超时、90 秒连接丢失检测、主动离页关闭及原有回调语义。

**为什么自己写 HTTP**：同理，用 `HttpURLConnection`。没有 OkHttp。

---

## 五、刻意不做的部分

这三条是设计决定，不是没做完：

1. **不自动签到**。签到是写操作且在教师端可见。必须用户点击并二次确认。
   未确认就替用户签到，一旦本人不在场，责任在 App。
2. **不自动答题**。本轮只做到「收到发题就提示」，答题入口留给后续独立页面。
   自动提交错误答案比不提交更糟。
3. **不做后台常驻**。课堂 WebSocket 只在本页可见时连接，`onDestroy` 立即断开。
   常驻会被国产 ROM 杀、耗电，且没有真实收益（用户不看页面时发题提醒也没意义）。

另外：**不做全校通讯录、不枚举 bjid**，与工程既有约束一致——本页只访问登录账号自己的课堂。

---

## 六、安全处理

1. **`FLAG_SECURE`**：本页显示登录二维码（等同凭证）与个人课程信息，禁止截屏录屏。
   独立安全验证页与二维码对话框同样设置，没有为了调试而关闭。
2. **域名进 `SecureStrings`**：新增索引 59~68，走既有的 XOR+Base64 常量池，
   `strings classes.dex` 捞不到 `changjiang.yuketang.cn` 与各接口路径。
3. **cookie 走 `SecurePrefs`**：与 sessionKey 同等待遇，Android Keystore 加密后落盘，
   不是明文 XML。
4. **二维码图片请求不带 cookie**：`downloadBitmap()` 单独开连接，不附带雨课堂 cookie，
   避免把登录态发给微信域名。
5. **账号密码只用于当次请求**：登录表单不把密码、短信验证码、腾讯验证票据写入
   SharedPreferences 或日志；独立验证页只通过 ActivityResult 把票据交回登录页。
6. **相册只写不读**：Android 10+ 通过 MediaStore 保存到 `Pictures/昭院通`，无需存储
   权限；Android 8/9 只在用户点击保存时申请 `WRITE_EXTERNAL_STORAGE`。

---

## 七、验证状态

### 已验证

- [x] `wss://changjiang.yuketang.cn/wsapp/` 握手 101
- [x] 旧 `requestlogin` 与当前 App `pre-info` 均能返回真实微信二维码
- [x] 各接口鉴权行为（200 + code 50000 / 401 / HTML）已实测
- [x] 雨课堂模块 JVM 编译通过（`javac` exit=0）
- [x] 全量 Gradle 编译通过
- [x] 单测 305 项通过（未新增失败）
- [x] MuMu 覆盖安装，`firstInstallTime` 未变
- [x] 登录二维码作为 430×430 PNG 保存到系统 `Pictures/昭院通`
- [x] 密码、短信入口可加载真实腾讯安全验证，取消后回到原表单

### 未验证（需要真实账号，本轮未做）

- [ ] 扫码确认、密码和短信登录是否最终建立有效会话（**未使用真实账号登录**）
- [ ] 签到写操作是否成功（**未实际提交签到**）
- [ ] 课堂 WebSocket 收到 `unlockproblem` 的实际时序
- [ ] 答题提交是否被接受（**未提交任何答案**）
- [ ] cookie 2 天有效期的真实边界

**不要把这些写成已验证。** 下一次有真实账号时逐项补。

---

## 八、已知风险

1. **协议随时会变**。雨课堂没有版本化 API 契约。参考项目记录过
   「2024.10 服务端修复了网页端返回答案的 feature，答案提示功能直接失效」。
   → 所有调用按「失败可降级」写：失败时 UI 显示明确原因，不崩、不显示假数据。
2. **扫码仍需微信确认**。二维码不是 OAuth 授权链接，App 内无法直接唤起微信授权。
   → 缓解：可一键保存二维码原图，再在微信「扫一扫」中从相册识别；cookie 有效期内
   不用重复扫。保存不关闭截屏保护。
3. **`Set-Auth` 会刷新**。调用方必须每次用最新的，本工程把 `lesson.authorization`
   作为可变字段持续覆盖。
