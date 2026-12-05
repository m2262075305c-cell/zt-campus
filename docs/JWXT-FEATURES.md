# 教务学生功能原生界面核对表

核对日期：2026-12-04。包名 `cn.ztu.campus`，基线版本 1.9.20 / versionCode 51。

## 实现范围

入口由首页高频服务、`CampusServicesActivity` 和 `ProfilePage` 进入
`JwxtNativeActivity`。8 个剩余功能不再打开 `JwxtPageActivity`；界面使用原生
Spinner、EditText、卡片和分页按钮。「学生学业情况查询」由独立的学业概况页承接，
不在服务中心重复出现。

- `JwxtFormParser`：读取学校服务端 HTML 中的 select / option，不硬编码学期、学院、专业字典。
- `JwxtGridParser` + `JwxtFeatureParser`：解析已核实端点的 jqGrid JSON 与业务字段。
- `JwxtWarningParser`：解析学籍预警节点与嵌套课程。
- `JwxtStateParser`：解析学校明确返回的无培养方案、非选课阶段和未开放提示。
- `JwxtClient.postPageData`：复用 `/jwglxt/` 会话发送真实表单；无响应、错误页与真实空数组分开处理。

所有入口 URL 均保留 `?gnmkdm=<菜单码>&layout=default`。查询端点不是按路径缩写猜测，
而是从本次渲染后 DOM 引用的校方业务脚本中逐条核实。

## 逐页核对

| 功能 | 菜单码 | 已核实数据端点 | 真实数据核对 |
|---|---|---|---|
| 查询空闲教室 | N2155 | `/jwglxt/cdjy/cdjy_cxKxcdlb.html?doType=query` | 2026-2027-1、新校区、第 1 周、星期一、第 1 节：450 条 |
| 选课名单查询 | N255010 | `/jwglxt/xkcx/xkmdcx_cxXkmdcxIndex.html?doType=query` | 当前学期 0 条；页面原文提示「选课名单查询未开放」 |
| 自主选课 | N253512 | 状态由入口 HTML 返回 | 「当前不属于选课阶段，如有需要，请与管理员联系」 |
| 个人培养方案 | N1532 | 状态由入口 HTML 返回 | 「没有个人培养方案」 |
| 学籍预警查询 | N105505 | `/jwglxt/xjyj/xjyj_cxXjyjjdlb.html` | 当前学生 11 个培养要求节点，含嵌套课程与已获学分 |
| 学生评价 | N401605 | `/jwglxt/xspjgl/xspj_cxXspjIndex.html?doType=query` | 16 条；教师、课程、教学班、状态与校方脚本一致 |
| 重修课程查询 | N255720 | `/jwglxt/cxkccx/cxkccx_cxCxkccxIndex.html?doType=query` | 默认条件 613 条，原生分页读取 |
| 教学日历查看 | N155015 | `/jwglxt/jsjxrl/jsjxrl_cxJsjxrlCkIndex.html?doType=query` | 默认条件真实 0 条；保留全部查询条件与字段映射 |

空教室的节次不是硬编码：`/jwglxt/cdjy/cdjy_cxXqjc.html` 返回 `jcList`，
本次为 1–14 节，含上午/中午/下午/晚上与起止时间。周次、星期、节次为必选项；
缺少这些参数时学校会返回「系统运行异常」，原生页在本地先校验。

## 数据真实性

- HTTP/结构错误进入失败态，不能当作 0 条。
- `items: []` 且结构有效才显示真实空结果。
- `totalResult` 缺失时为未知，不写成 0；分页仍可按本页是否取满继续。
- 字段缺失统一显示 `—`；学籍预警的课程数组缺失时已获学分为未知，空数组才累计为 0。
- 不把当前未开放、非选课阶段、无培养方案改写成伪造列表。
- 测试 fixture 只保留真实结构与必要字段，教师、学生等个人信息脱敏；原始抓取保存在忽略的 `.tmp/probes/`。

## 回归测试

`JwxtNativeParsersTest` 覆盖评价、空教室、选课名单、重修、教学日历、表单、状态、
学籍预警和节次字典；同时覆盖错误页、未知总数、真实空数组、字段缺失与状态分支。

## 最终验收

- JVM 单测：`OK (169 tests)`。
- 8 页均已在 Android 12 模拟器上用真实教务会话核对，截图位于
  `artifacts/jwxt-native/`：`free-room-final.png`、`roster.png`、
  `course-selection.png`、`training-plan.png`、`warning.png`、
  `evaluation-final.png`、`retake.png`、`calendar.png`。
- `release.ps1` 构建、签名与 dex/清单指纹复核通过，release APK 为
  `artifacts/ZTCampus-1.9.20.apk`，dex/清单 SHA-256：
  `b41e96ccbc7c4c43325b712580bb6bd2eff35797f01b0c6278a82c7b5717f7db`（当前包）。
- 已安装 release 包并从「我的」真实入口复验：空教室 450 条、第一页 50 条；
  学生评价 16 条。截图分别为 `release-free-room.png`、`release-evaluation.png`，
  logcat 无崩溃、类缺失或方法缺失异常。
- 学生评价详情入口实测返回「已过评价时间」，因此原生页只展示真实评价数据，
  不提供伪造的评价提交操作。
- 主题改造后的 release 包再次从真实入口打开空教室，原生数据页正常；主题验收详见
  `docs/UI-THEMES.md`。
- 整体 UX 改造后的 release/R8 又通过首页、服务搜索与空教室真实数据复验。最新
  dex/清单 SHA-256 为
  `b41e96ccbc7c4c43325b712580bb6bd2eff35797f01b0c6278a82c7b5717f7db`，详见
  `docs/UX-REVIEW.md`。
- 成绩页个人年级已改为按真实入学年计算；release/R8 真机验证大一=2025-2026、
  大二=2026-2027，学期切换不再清除年级筛选。
