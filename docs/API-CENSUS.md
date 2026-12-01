# 3.2.0 接口普查（实测版，2026-11-29）

> 账号 202500000001 登录移动平台后，用 --es mode apiprobe 把 138 条候选路径全打了一遍，
> 记录 HTTP 状态 + code + 原始报文前缀。判定标准就此确定：
>
> | 现象 | 含义 |
> |---|---|
> | http=200 code=0 | 路由存在且当前可直接返回数据 |
> | http=200 code=0001 | 路由存在，但本次调用参数/报文不对（本校兜底异常码） |
> | http=404 + HTML 错误页 | 路由不存在（本校服务端没开） |
> | http=400 | 路由存在但需要 multipart（上传类） |
>
> 之前以为「404 判存在性」在未登录时也能用——不行：未登录时服务端在路由前就校验密文，
> 任何路径都回 200+0006。登录后才有真 404。

## 一、总账

| 结果 | 条数 |
|---|---|
| 存在（HTTP 200） | 74 |
| 不存在（HTTP 404） | 63 |
| 需 multipart（HTTP 400） | 1（/ydxy_commonmodule/open/uploadFile） |
| 合计 | 138 |

## 二、现在就能用的（code=0 且有数据）

| 端点 | 实测数据 | 能补什么 |
|---|---|---|
| /api/schedule/termInfo | dqxq=1 ksrq=2026-08-31 jsrq=2027-01-17 | 已用 |
| /api/schedule/termParams | 学期数组，含 scheduleEnableAddClass=1、scheduleMaxClassNum=19 | 自定义课程上限可用学校配置（现在没有上限约束） |
| /api/schedule/courseSections | 12 节（djj/sksj/xksj） | 已用 |
| /api/schedule/getGradeList | [{njmc:大一,nj:2026},{大二,2025},{大三,2024},{大四,2023}] | 成绩页的学年下拉，不用再猜 xn 字符串 |
| /api/schedule/getCkColleges | 学院列表（xydm/xymc/tjcs，如 29 化学化工学院） | 重修/补考页的学院选择 |
| /api/newstab/getNewsTab | tabId=4 appId=rssNews tabName=rss新闻 … | 首页快讯按学校配置的 Tab 分组（现在是单一列表） |
| /open/getTouristTabs、/open/getTouristNewsTabs | 与登录后同一套导航结构 | 未登录时的首页导航 |
| /api/addressbook/getInitData | 校园黄页/常用联系人/班级通讯录三块 | 已用 |
| /api/grade/time、/api/getUserTabs、/open/common/getPassTips、/api/schedule/searchSchedule | code=0（searchSchedule 回的是字段说明 “课程名称,老师,教室”） | 工具/校区信息 |

## 三、路由存在但本校没数据 / 参数未解（code=0001）

这些不是不能补，是还没拿到正确参数；再往下要读官方 App 的请求实体（jadx 里的 *Entity）：

| 端点 | 试过的参数 | 结果 |
|---|---|---|
| /api/schedule/freeCourseParticulars | {xn,xq}、+xqj、+djz、+xqh_id、{xn,xq,ksjc,jsjc,xqj} | 全部 200 code=0 data=null —— 接口活着，本校无空教室数据 |
| /api/homepageModule/getSchedule、getTabsNews、getUnifiedTodoConfig | {}、{xn,xq} | 0001 |
| /api/library/getBorrowList | {}、{xn,xq} | 0001（本校图书馆未对接） |
| /api/campus/circleOpen/getCircleList、getHotCircleList | {page,pageSize}、{pageNum,pageSize}、{} | 0001（校园圈未开） |
| /api/app/getDialog、/api/app/global/search、/api/java/todoitem/getUrgentList | 常见参数 | 0001（本校未配） |

## 四、确认不存在（HTTP 404，补齐无意义）

~~~text
/api/schedule/getScheduleList
/api/schedule/getClassList
/api/schedule/saveCustomCourse
/api/avgCheck/avgCheck
/open/addressbook/getInitData
/api/homePage/index
/api/information/listFromPortal
/api/information/detailFromPortal
/api/information/setRead
/api/todo/client/list
/api/todo/client/getTabCount
/api/todo/client/setTodoRead
/api/todo/client/deleteDraftItems
/api/circle/circle
/api/circle/comments
/api/circle/likes
/api/circle/post
/api/circle/postInfo
/api/circle/hotCircleList
/api/circle/getHotCircleList
/api/circle/getSomeoneCircleList
/api/circle/freshNewList
/api/circle/getCircleRecentlyPic
/api/circle/likeOperator
/api/circle/sendComment
/api/circle/deleteComment
/api/circle/deleteCircle
/api/circle/reportCircle
/api/circle/hideCircle
/api/circle/hideComment
/api/circle/stickCircle
/api/circle/concernCircleList
/api/systemSwitch/getSystemSwitch
/api/meeting/list
/api/messageShow/list
/api/scan/getScanResult
/api/select/list
/api/staff/list
/api/docNum/list
/api/dormitoryCheck/list
/api/attendanceByMonth/list
/api/campusView/stat
/api/userplace/get
/api/superviseListen/list
/api/bindDevice/bind
/api/bindPhone/bind
/api/ratepaying/list
/api/yiban/list
/api/g/rq
/api/v2/rq
/api/v2/al
/api/v2/evt
/api/card/getCardInfo
/api/classroom/emptyList
/api/calendar/getCalendar
/open/auth/user
/open/meeting/share
/open/download/list
/open/feedback/submit
/open/schoolIntro/detail
/open/schoolMap/map
/open/market/list
/open/cloudApp/list
~~~

其中三条值得单独记：

- /api/schedule/getScheduleList 404 —— docs/API.md §3 里把它记为「存在」，SchoolApi.scheduleOfWeek() 也在调它。实际本校没有这个路由；
  App 主链路用的是 scheduleOfTerm（231 条），所以一直没暴露。方法留着但已标 404，别当可用。
- /api/card/*、/api/calendar/*、/api/systemSwitch/*、/api/meeting/list、/api/todo/client/* 全 404 —— 校园卡/校历/系统开关/会议/待办本校都没开。
- /api/circle/*（22 个）全 404，但 /api/campus/circleOpen/*（10 个）全 200 —— 社交圈只有 campus 版。

## 五、结论：按性价比排的补齐清单

| 优先级 | 做什么 | 依赖 |
|---|---|---|
| P1 | 成绩页学年下拉改用 api/schedule/getGradeList（学校给的年级/学年），去掉手填 xn | 已可用 |
| P1 | 首页快讯按 newstab/getNewsTab 的 tab 分组 | 已可用 |
| P1 | 自定义课程上限用 termParams.scheduleMaxClassNum（=19），新增课程时提示 | 已可用 |
| P2 | 未登录首页导航用 /open/getTouristTabs | 已可用 |
| P2 | 重修/补考页（ckControl + getCkColleges + getCkMajors + searchCollegeCourses） | 学院列表可用，专业/课程参数未解 |
| P3 | 空教室页 | 接口存在但本校 data=null，先不做 |
| ✗ | 校园卡、校历、会议、待办、校园圈、图书馆借阅 | 本校 404 或未配 |

## 六、复跑

~~~powershell
# 登录（账号密码只从环境变量传，不要写进仓库）
adb shell am broadcast -n cn.ztu.campus/.DebugTrigger --es mode login --es user $env:ZTU_USER --es pass $env:ZTU_PASS
adb shell am broadcast -n cn.ztu.campus/.DebugTrigger --es mode apiprobe    # 138 条路由普查
adb shell am broadcast -n cn.ztu.campus/.DebugTrigger --es mode apidata     # 重点端点取数
adb shell am broadcast -n cn.ztu.campus/.DebugTrigger --es mode apiparam    # 参数试探
adb shell su -c "cat /sdcard/Android/data/cn.ztu.campus/files/debug_run.txt"
~~~