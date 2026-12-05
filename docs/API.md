# 学校接口接入说明（昭院通 1.7.5）

本文记录对「i昭院 3.2.0」的接口分析结果、昭院通实现的协议层，以及实测证据。
2026-11-26 用**本人账号**在服务端与 App 内各跑通一次，结论如下（文中账号、班级 ID、
会话密钥等一律为占位符，不是真实值）。

---

## 使用边界（重要，适用于每一位读者）

本文的协议细节是**为了说明这个 App 怎么工作**，不是一份可以拿去打学校的工具说明。

- **只能用于你自己账号、你自己设备上的学习与调试。**
- **不得**用这些接口批量抓取、遍历他人数据。通讯录接口只接受 `bjid` 参数，
  换成别的班级的 ID 就能取走整班姓名、学号、手机号——**这是学校服务端的授权缺陷，
  不是你被授予的权限**。本项目客户端已在本班 ID 之外一律拒绝（见 `Repository.syncContacts`）。
- **不得**将抓取到的任何他人信息存储、转卖或公开。这类数据受《个人信息保护法》约束，
  处理他人个人信息需要有合法性基础。
- 发现服务端缺陷（明文 HTTP、越权可取他班通讯录等）的**正确做法是反馈给学校**，
  而不是利用它。

如果你fork了这个项目并打算修改它：请保留这条边界。把 `bjid` 改成任意值就能拉全班同学
手机号的能力，用在一个校园 App 里不叫"功能"，叫漏洞。

## 0. 一句话结论

握手与登录都已跑通，课表拿到真实数据（231 条）；成绩接口被学校配置成 0 条；
三个致命坑：**加密 POST 必须 `Content-Type: text/plain`**、**`Access-Token` 不得百分号编码**、
**`xxdm`/`schoolId` 取小写 `ztu`**。

## 1. 已验证的协议

### 1.1 基础

| 项 | 值 |
|---|---|
| 服务器 | `http://mobile.ztu.edu.cn`（当前仅 HTTP，无 TLS） |
| 接口前缀 | `mobileapi_ydxy` |
| 学校标识 | 请求里用 `ztu`（响应里另有 `lyyd3_school_id: ZTXY`） |
| 公共头 | `Access-Token`、`Unique-Code`、`AppType: ydxy` |
| 响应信封 | `{"code":"…","msg":"…","data":…}`，`code=0` 为成功 |

### 1.2 请求加密与三个坑

客户端实现：`C6221f`（NetUtils#setAESEncode）+ `C6501y`（SecretUtil）+ `C6146c`（BaseSecretUtil）。

1. `Access-Token` 与 POST 报文都用 **AES/ECB/PKCS5Padding + Base64**。
2. **坑 1：`Access-Token` 必须原样发 base64**。做百分号编码后服务端解不出来，`api/*` 全部 `0006`。
3. **坑 2：所有加密 POST 的 `Content-Type` 必须是 `text/plain`**。用 `application/json` 服务端会走
   JSON 绑定、吃掉密文，`/open/auth/login` 直接回 `0001`「系统异常」；不设 Content-Type 则按表单语义
   改写密文，回 `0006 RSA私钥解密出错：<回显>`。
4. **坑 3：`xxdm`（Token）与 `schoolId`（登录体）用小写 `ztu`**。
5. GET 参数不拼普通查询串：参数 JSON → AES → Base64 → 放进唯一 `data` 参数，**这个要百分号编码**。
6. 登录后的响应 `data` 也是密文，要用同一把 `sk` 解开。

### 1.3 设备密钥握手（可用，可反复自举）

```
① GET  {BASE}/open/security/asym/key    头 Asym-Key: public, AppType: ydxy
   → data = Base64(X509 SPKI)，本校为 1024 位 RSA
② sk   = Base64(16 字节随机值)
③ POST {BASE}/open/security/asym/key    头 Asym-Key: private, AppType: ydxy, Content-Type: text/plain
   body = Base64( RSA/ECB/PKCS1Padding( {"sk":"…"} 的 UTF-8 字节 ) )     # 1024 位按 117 字节分块
④ onlyCode = AES_ECB_PKCS5_decrypt(响应 data, sk)
   → Unique-Code = onlyCode，AES 密钥 = sk
```

实测三次分别拿到 `fedb2e37-…`、`180e8eb0-…`、`1e9fe4ed-…`，说明新设备能自行注册，不需要先用官方 App 登录。

### 1.4 code 语义（实测修正）

| code | 含义 |
|---|---|
| `0` | 成功 |
| `0001` | 服务端兜底异常（报文形态/Content-Type 不对、内部异常都会落到这里，**不要**当作「账号不存在」） |
| `0006` | 密文/会话无效；Token 被百分号编码、未登录时 `api/*` 的统一返回 |
| `3103` | 业务提示（成绩查询：学校配置 `ybg_bs_grade_year` 限制，返回 0 条） |
| `404` | 路由不存在（可用于判定端点是否存在） |

## 2. 登录

```
POST {BASE}/open/auth/login      Content-Type: text/plain
body = AES( {
  userId, passw, schoolId:"ztu", city:"", province:"",
  clientVersion:"3.2.0", serverApiVersion:"3.2.0", androidClientVersionCode:"9",
  deviceModel, deviceType:"1", deviceVersion,
  latitude:"", longitude:"", imei:<onlyCode>, deviceId:<onlyCode>
} )
头：Access-Token（AES 后原样 base64）/ Unique-Code / AppType
```

成功返回（`data` 解密后）实测字段：

```
userId=202500000001 userName=某同学 className=25级计算机科学与技术1班
userType=1 session_key=<32 位十六进制> schoolId=ztu lyyd3_school_id=ZTXY
bjid=<班级ID> department=物理与信息工程学院 professionName=计算机科学与技术
```

## 3. 业务端点（真实可用/不可用）

| 用途 | 方法 | 路径 | 参数 | 实测 |
|---|---|---|---|---|
| 学期 | GET | `/api/schedule/termInfo` | 无 | `code=0`：`xn=2026-2027 xq=1 xlh=69c47da4… 2026-08-31~2027-01-17` |
| 节次 | GET | `/api/schedule/courseSections` | 无 | `code=0`，12 节时间表 |
| 整学期课表 | GET+data | `/api/schedule/scheduleOfTerm` | `{"xn","xq"}` | `code=0`，**231 条** |
| 单周课表 | GET+data | ~~`/api/schedule/getScheduleList`~~ | `{"xn","xq","bjmc","djz"}` | **HTTP 404，路由不存在**（2026-11-29 登录后实测；不是参数问题）。单周视图改由 `scheduleOfTerm` 返回按周过滤，见 `SchoolApi.scheduleOfWeek()` / `data/ScheduleWeekFilter`。详见 `docs/API-CENSUS.md` 四 |
| 待考 | GET | `/api/exam/beginExamList` | 无 | `code=0`，0 条（本学期未排） |
| 已考 | GET | `/api/exam/endExamList` | 无 | `code=0`，0 条 |
| 成绩 | GET+data | `/api/grade/gradeList` | `{"xn":"2025-2026"}` | `code=3103`，0 条（校方配置限制） |
| 成绩更新时间 | GET | `/api/grade/time` | 无 | `UPDDATE=2026-08-31 12:57:37 ROWSUM=290117` |
| 导航 | GET | `/api/getUserTabs` | 无 | `code=0` |
| 登录提示 | GET | `/open/common/getPassTips` | 无 | `code=0` |
| 通讯录结构 | GET | `/api/addressbook/getInitData` | 无 | `code=0`（校园黄页/常用联系人/班级通讯录） |
| 班级通讯录 | GET+data | `/api/addressbook/getClassAddressbook` | `{"bjid"}` | `code=0`，本班 49 人 |
| 图书馆借阅 | GET | `/api/library/getBorrowList` | 待定 | 存在，参数未明 |

`bjid` 来自登录返回（8 位数字，本班专属）。`/api/card/*`、`/api/classroom/*`、`/api/calendar/*` 均 404，本校未开放这些原生模块（首页对应图标走的是网页/占位）。

课表条目字段（实测）：

```json
{"kcmc":"数据库原理","skdx":"某教师","skdd":"数字媒体技术基础实验室419",
 "xqj":1,"ksjc":1,"jsjc":2,"qsjsz":"1-16","djz":1,"type":"course","xlh":"…"}
```

## 4. 昭院通已实现（1.7.5）

- `net/ApiConfig`：默认 `schoolId=ztu`（旧值 `ZTXY` 自动归一）；会话、班级 ID（bjid）、姓名与班级名一并保存。
- `net/ApiClient`：AES/ECB 加解密；Token **原样 base64**；加密 POST 默认 `text/plain`；
  GET 加密 `data` 参数（百分号编码）；响应 `data` 自动解密；握手用裸 POST。
- `net/Handshake`：完整四步握手。
- `ui/SchedulePage`：学期胶囊 + 选择弹窗（每项带 · N 门）、节次网格课表（行 = 节次，表高随节次增长）、
  自定义课程支持起止节次与冲突拦截。
- `net/SchoolApi`：`termInfo` / `courseSections` / `scheduleOfTerm(xn,xq)` / `exams` /
  `examsFinished` / `grades(xn)` / `userTabs` / `addressbookInit` / `classAddressbook(bjid)` /
  `libraryBorrowList` / `passTips` / `loginAndCapture` / `ensureDeviceKey`。
- `data/Repository`：按真实字段（`kcmc/skdx/skdd/xqj/ksjc/jsjc/qsjsz`）映射课程，
  并把服务端「按周次分段」的多行合并成同一门课（231 行 → 21 门）；通讯录按 `XM/XH/BMMC/SJHM` 映射。
- `ui/ContactsActivity`：班级通讯录页（姓名/学号/院系/手机，点「拨打」走系统拨号）。
- `ui/ApiSettingsActivity`：注册设备密钥（握手自举）、登录并同步、退出、原始报文诊断。
- `net/JwxtClient`：教务（正方）成绩/课表读取；`parseScheduleTable`（kbList）、`parseGradeTable`（jqGrid items）、
  `parseSectionTimes`（kbrjc），按学期分别落盘 `courses_<semester>`，见 §5.2。
- debug 变体额外有 `DebugTrigger` 广播（`cn.ztu.campus.DEBUG_RUN`），用于不依赖 UI 的联调；
  `--es mode selfcheck` 会用抓包 fixtures 离线复跑解析与学期切换回归；release 包不含。

## 5. 成绩：本轮彻底查清（平台侧无数据）

成绩不是移动接口，而是**网页模块**，并且本校这条链上没有数据。四条证据：

| 尝试 | 结果 |
|---|---|
| `/api/grade/gradeList?data={"xn":"2026-2027"}` 与 `2025-2026` | `code=3103`：`…is ybg_bs_grade_year and return size is 0` |
| `/api/grade/courseInfo?data={"xn","xq","kcdm"}` | `code=0`，但 `AVGSCORE=null / SUMNUM=0 / TOP=[]`（没人参考，自然没分） |
| `/api/grade/time` | `code=0`：`UPDDATE=2026-08-31 12:57:37 ROWSUM=290117`（库里有全校数据，但查不到本人） |
| 成绩网页 `/thirdpart_ydxy/teachSubjectGrade/getNewData` | `code=0001`；`/ydxy_commonmodule/thirdAuth` → `1001 身份验证不通过` |

模块清单（`/api/app/allList`）也印证：「学生成绩报告」`USEABLE=0`、「成绩查询（教师）」`ZT=0`，
成绩类模块的 URL 指向校内网段（非公网地址），数据源在教务侧、未同步进联奕平台。

**真实成绩在哪**：

| 系统 | 地址 | 登录方式 |
|---|---|---|
| 教务（正方「教学管理信息服务平台」） | `https://jwxt.ztu.edu.cn` | 统一身份认证 CAS |
| 统一身份认证 | `https://cas.ztu.edu.cn/lyuapServer/login?service=https://jwxt.ztu.edu.cn/sso/lyiotlogin` | 学号 + **教务/门户密码** |

实测用 App 密码调 `POST /lyuapServer/v1/tickets` → `PASSERROR`（**两套系统密码不同**）。
拿到教务密码后，`ztxy_re/tools/jw_grade.py` 可以走完「CAS → 票据 → 教务菜单 → 成绩查询」。

> **1.8.5 普查后更正（2026-11-29，见 `docs/API-CENSUS.md`）**：
> - `/api/schedule/getGradeList` 名字像成绩，实测是**年级字典**（`[{njmc:大一,nj:2026},…]`），
>   表示全校当前课表年级，不返回分数，也不能映射学生个人的历史修读年级。
>   成绩页按教务身份 `NJDM_ID`（入学年）与实际学期换算，例如 2025 级的
>   2025-2026 学年是大一、2026-2027 学年是大二；成绩仍只在教务。
> - `/api/avgCheck/avgCheck` 实测 **HTTP 404**，本校未开，别当可算绩点的接口。
> - 上表 `/api/grade/gradeList` 的 `3103 / 0 条` 与普查一致（校方 `ybg_bs_grade_year` 配置限制）。

App 侧的处理（1.4.1 起，1.7.5 收敛）：成绩页在无数据时显示说明卡与「登录统一身份认证」按钮，
跳 CAS 单点（`ApiConfig.JWXT_SSO_URL`），由用户自己在教务页登录，App 不接触教务密码、也不在页面上放任何占位成绩。

## 5.1 统一身份认证登录教务（1.5.0 新增）

思路与 i昭院 一致：**不把教务密码交给 App**，而是 App 内用 WebView 打开学校自己的认证页，
登录成功后用同一套 Cookie 去教务取成绩。

`
CAS_LOGIN_URL = https://cas.ztu.edu.cn/lyuapServer/login?service=
                urlencode(https://jwxt.ztu.edu.cn/sso/lyiotlogin)
`

流程：

1. ui/CasLoginActivity 打开上面的地址（JS 打开、允许第三方 Cookie、只对 *.ztu.edu.cn 放行自签证书）。
2. 用户在校方页面上输入学号 + 统一身份认证密码；CAS 成功后会 302 到 jwxt.ztu.edu.cn/sso/lyiotlogin，
   再到 /xtgl/index_initMenu.html。
3. 回调命中 jwxt.ztu.edu.cn/**/xtgl/** 后由 `net/JwxtClient.syncAll()` 接手：
   - 用 CookieManager 里的会话 GET `/xtgl/index_initMenu.html`（302 或含 `login_slogin` 判为未登录）；
   - 打开课表表单页 `xskbcx_cxXskbcxIndex.html`，解析学年下拉（value=起始年、文字=`2026-2027`）；
   - POST `xskbcx_cxXsgrkb.html` 拿 **JSON `kbList`**，POST `xskbcx_cxRjc.html` 拿 14 节作息；
   - POST `cjcx_cxXsgrcj.html?doType=query` 拿 **jqGrid JSON `items`**；
   - 逐学年逐学期（近 4 个学年 × {3,12,16}）写到 `courses_<semester>`，并登记 `availableSemesters`；
   - 成绩页/课表页随即切换为「数据来源：教务系统」。

4. 失败时给出可读原因（未登录、无成绩入口、0 条、网络不可达），并提供「改用系统浏览器打开」。

> **1.7.2 更正**：教务返回的是 JSON，不是 HTML 表格。「按表头定位列」的写法在 1.5.0 起就与真实接口不符，
> 字段与端点见 §5.2。

关于密码：App 全程不读取、不保存教务密码；Cookie 存在系统 WebView 的 CookieManager 里，
退出登录可在系统设置清除。

> 实测：CAS 页面在 MuMu 里能正常加载（无 ERR_*），状态提示「请输入学号与统一身份认证密码完成登录」。
> 用 App 密码调 CAS 接口返回 PASSERROR，所以真实成绩需要用户自己的统一身份认证密码在页面上输入。

## 5.2 教务（正方）真实端点与字段（1.7.2 实测）

登录后（Cookie 里带 JSESSIONID）依次打这四个端点，全部是 **POST + UTF-8 form-urlencoded**，
不是 HTML 表格，而是 JSON —— 所以「按表头解析」这个假设从根上就不成立。

| 用途 | 方法与地址 | 返回结构 |
|---|---|---|
| 教学菜单（会话探活） | `GET /jwglxt/xtgl/index_initMenu.html` | 200 正常；302 或含 `login_slogin` = 未登录 |
| 课表表单（学年/学期下拉） | `GET /jwglxt/kbcx/xskbcx_cxXskbcxIndex.html?gnmkdm=N253508&layout=default` | `<option value="2026" selected>2026-2027</option>`，学期 `3/12/16`（文字 1/2/3） |
| 课表数据 | `POST /jwglxt/kbcx/xskbcx_cxXsgrkb.html`，body `xnm=2026&xqm=3&kzlx=ck&xsdm=&kclbdm=&kclxdm=` | JSON `{ "kbList": [...], "xsxx": {...}, "sjkList": [...] }` |
| 节次时间 | `POST /jwglxt/kbcx/xskbcx_cxRjc.html` | `[{"jcmc":"1","qssj":"08:00","jssj":"08:45"}, … 14 条]` |
| 日时段结构 | `POST /jwglxt/kbcx/xskbcx_cxRsd.html` | `kbrsd` 结构数组（kbsfxs 等） |
| 成绩表单 | `GET /jwglxt/cjcx/cjcx_cxDgXscj.html?gnmkdm=N305005&layout=default` | 学年下拉同上；默认 `xnm=2026 selected`、`xqm=3 selected` |
| 成绩数据 | `POST /jwglxt/cjcx/cjcx_cxXsgrcj.html?doType=query`，body 带 `xnm/xqm/_search=false&nd=0&queryModel.currentPage=1&queryModel.showCount=200` | jqGrid：`{ "items": [...], "records": N }` |

`kbList` 单条的真实形状（21 行收敛成 21 个课次、13 门课程）：

```json
{ "kcmc": "马克思主义基本原理", "xm": "某教师", "cdmc": "韶华楼422", "xqj": "4",
  "jc": "3-5节", "zcd": "1-11周,13-16周", "xqmc": "新校区", "xqh_id": "1", "jxbmc": "…" }
```

字段映射（已按真实响应校准，不再是猜的）：

| 教务字段 | App 字段 | 处理 |
|---|---|---|
| `kcmc` | `Course.name` | 去首尾空格 |
| `xm` | `Course.teacher` | 可空 |
| `xqmc + cdmc` | `Course.room` | 拼成「新校区 韶华楼422」 |
| `xqj` (1-7) | `Course.dayOfWeek` | 直接取 |
| `jc` ("3-5节") | `startSection/endSection` | 取首尾数字，**不压缩成 5 档** |
| `zcd` | `weeksText + oddEven` | 去「周」留数字段（`1-11,13-16`）；`(单)`→1、`(双)`→2；`第9周`→`9` |
| `xqh_id` | 作息时间查询参数 | 不同校区作息不同 |

`items` 单条：

```json
{ "kcmc": "高等数学(二)", "xf": "5.0", "bfzcj": "86", "kcxzmc": "学科基础课", "jxbmc": "…" }
```

成绩映射：`bfzcj`→score（等级制优/良/中/及格→90/80/70/60）、`xf`→credit、`kcxzmc`→type。

**学期码**：`xqm` 3=第一学期(秋)、12=第二学期(春)、16=第三学期(短)。
`semesterKey` 统一成 `YYYY-(YYYY+1)-N`（N=1/2/3），展示时 1→秋季、2→春季、3→短学期。

**多学期**：学年下拉实测有 2012–2031（value 是起始年，文字才是 `2026-2027`）。
`syncSchedule`/`syncGrades` 取近 4 个学年 × 学期 {3,12,16}，每个有课的学期独立落盘
（`courses_<semester>`），`availableSemesters` 记全部可切换学期 —— 这就是学期胶囊能列出「· 21 门 / · 0 门」的来源。

**踩坑**：课表表单默认 `xqm=12`（选课学期），成绩表单默认 `xqm=3`（教学学期）。
两者默认值不同，不能拿表单默认值当教学学期；App 以「真正查到课的那个学期」写 `teachingSemester`。

## 6. 安全建议（给学校）

1. 全站启用 HTTPS：账号口令与会话在链路上明文可截获（本次即是在 HTTP 上直接复刻协议）。
2. `0001` 兜底异常把内部错误与业务错误混在一起，排障困难；建议区分错误码并保留 traceId。
3. 客户端把设备密钥写入本地缓存且无设备绑定校验，仅靠对称加密，建议增加时间戳+签名防重放。
