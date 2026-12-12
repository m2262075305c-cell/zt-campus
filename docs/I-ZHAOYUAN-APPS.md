# i昭院「应用」页服务清单（逆向解析，真实接口 /api/app/allList）

共 221 项，按学校配置的 YYFL 分类码分组。ZT=1 启用 / ZT=0 停用。


## 通用服务（YYFL=111111）— 启用 85/87

| 状态 | 名称 | YYID | 打开方式 | URL |
|---|---|---|---|---|
| 启用 | 业务申请 | businessApply | 0 |  |
| 停用 | 会议安排 | meetingPlan | 0 |  |
| 启用 | 议题征集 | topic | 0 |  |
| 启用 | 评教结果 | pjjg | 0 | http://10.20.20.83:8090/thirdpart_ydxy/ydxy/evaluateResult/index |
| 启用 | 思想教育 | sxjy | 0 | http://10.20.20.83:8090http://gqlmyp.s1.natapp.cc/gqt/dektgl/fbgl/sq/index.do?loginYdxy= |
| 启用 | 通知/投票 | vote | 1 | http://mobile.ztu.edu.cn/mobileapi_ydxy/api/html/vote/index |
| 启用 | 会议纪要 | meetingSummary | 0 | http://10.20.20.83:8090/thirdpart_ydxy/meeting_summary/index |
| 启用 | 消费报告 | spendingReport | 1 | http://10.20.20.83:8090/mobileapi_ydxy/api/onecard/spendingReport |
| 启用 | 奕课堂点名 | YiClassroom | 1 | http://10.20.20.83:8090/ykt_mobileapi/open/access/ybg_3 |
| 启用 | 公共信息新 | common_publicInfo | 1 | http://10.20.20.83:8090/ydxy_commonmodule/thirdAuth |
| 启用 | 我的活动 | activity | 0 |  |
| 启用 | 督导听课 | listen | 0 |  |
| 启用 | 项目报销 | projectRreimbursement | 0 |  |
| 启用 | 校内邮件 | common_innerMail | 1 | http://10.20.20.83:8090/ydxy_commonmodule/thirdAuth |
| 启用 | 添加数据 | ces_date | 0 | http://10.20.20.83:8090/mobileapi_ydxy/api/avgCheck/test |
| 启用 | 事务办理（新OA） | todoAffair | 1 | http://10.20.20.83:8090/thirdpart_ydxy/affairCentre/index |
| 启用 | 信息公开（新OA） | information | 1 | http://10.20.20.83:8090/thirdpart_ydxy/affairCentre/index |
| 启用 | 业务申请（新OA） | newTransaction | 1 | http://10.20.20.83:8090/thirdpart_ydxy/affairCentre/index |
| 启用 | 会议（新OA） | meeting | 1 | http://10.20.20.83:8090/thirdpart_ydxy/affairCentre/index |
| 启用 | 移动迎新 | ydyxTeacher | 1 | http://10.20.20.83:8090/thirdpart_ydxy/affairCentre/index |
| 启用 | 移动离校 | ydlx | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index |
| 启用 | 移动迎新 | ydyxStudent | 1 | http://10.20.20.83:8090/thirdpart_ydxy/affairCentre/index |
| 启用 | 我的缴费 | charge | 0 | http://10.20.20.83:8090/thirdpart_ydxy/ydxy/charge |
| 启用 | 督查督办（新OA） | supervise | 1 | http://10.20.20.83:8090/thirdpart_ydxy/affairCentre/index |
| 启用 | 我的消费 | common_wechat_oneCard | 1 | http://10.20.20.83:8090/ydxy_commonmodule/thirdAuth |
| 启用 | 我的借阅 | common_wechat_myLibrary | 1 | http://10.20.20.83:8090/ydxy_commonmodule/thirdAuth |
| 启用 | 黄页 | common_wechat_yellowpage | 1 | http://10.20.20.83:8090/ydxy_commonmodule/thirdAuth |
| 启用 | 校园概况 | common_profile | 1 | http://10.20.20.83:8090/ydxy_commonmodule/thirdAuth |
| 启用 | 校历 | common_wechat_calendar | 1 | http://10.20.20.83:8090/ydxy_commonmodule/thirdAuth |
| 启用 | 消费报告 | common_consumeReport | 1 | http://10.20.20.83:8090/ydxy_commonmodule/thirdAuth |
| 启用 | 阅读报告 | common_libraryReport | 1 | http://10.20.20.83:8090/ydxy_commonmodule/thirdAuth |
| 启用 | 学习报告 | common_general_gradeReport | 1 | http://10.20.20.83:8090/ydxy_commonmodule/thirdAuth |
| 启用 | 消费排行 | common_consumeRank | 1 | http://10.20.20.83:8090/ydxy_commonmodule/thirdAuth |
| 启用 | 绩点排行 | common_gradeRank | 1 | http://10.20.20.83:8090/ydxy_commonmodule/thirdAuth |
| 启用 | 教师画像 | common_teacherPortrait | 1 | http://10.20.20.83:8090/ydxy_commonmodule/thirdAuth |
| 启用 | 学生画像 | common_studentPortrait | 1 | http://10.20.20.83:8090/ydxy_commonmodule/thirdAuth |
| 启用 | 请假 | dayoff | 1 | http://10.20.20.83:8090/ydxy_commonmodule/thirdAuth |
| 启用 | 周程计划 | common_weekPlan | 1 | http://10.20.20.83:8090/ydxy_commonmodule/thirdAuth |
| 启用 | 校内邮件 | mail | 1 | http://10.20.20.83:8090/ydxy_commonmodule/thirdAuth |
| 启用 | 成绩统计 | gradeCount | 0 | http://10.20.20.83:8090/thirdpart_ydxy/gradeStatistics/index |
| 启用 | 消费排行 | onecardReport | 1 |  |
| 启用 | 奕报告 | yibaogao | 0 |  |
| 启用 | 教师查询表3 | chartThree | 0 | http://10.20.20.83:8090/mobileapi_ydxy/api/avgCheck/chartTh |
| 启用 | 网易邮箱 | NetEaseMailbox | 0 | http://10.20.20.83:8090/thirdpart_ydxy/netEaseMailbox/index |
| 启用 | 我的成绩 | common_wechat_score | 0 | http://10.20.20.83:8090/ydxy_commonmodule/thirdAuth |
| 启用 | 周程会议 | weekPlan | 1 | http://10.20.20.83:8090/platform_thirdpartlogin/openmodule/ydxy3Thirdpart/jump |
| 启用 | 早餐排行 | breakfast | 1 |  |
| 启用 | 资产管理 | zcgl | 1 | http://10.20.20.83:8090/mobileapi_ydxy/api/getAssetHomePage |
| 启用 | 议题通知 | topic_notice | 0 |  |
| 启用 | 教师查询表1 | chartTwo | 0 | http://10.20.20.83:8090/mobileapi_ydxy/api/avgCheck/hasSubject |
| 启用 | 教师成绩查询2 | chartOne | 0 | http://10.20.20.83:8090/mobileapi_ydxy/api/avgCheck/chartTwo |
| 启用 | 我的考试 | common_wechat_exam | 0 | http://10.20.20.83:8090/ydxy_commonmodule/thirdAuth |
| 启用 | 水电费查询 | gzgm_electricity | 0 | http://mobile.ztu.edu.cn/ydxy_commonmodule/thirdAuth |
| 启用 | 办事指南 | wordGuita | 1 | http://10.20.20.83:8090/thirdpart_ydxy/guide/index |
| 启用 | 课堂考勤 | signin | 1 | http://10.20.20.83:8090/thirdpart/signIn/index |
| 启用 | 我的消费 | WDXF | 1 | http://10.20.20.83:8090/mobileapi/api/onecard/mySpending |
| 启用 | 值班安排 | duty | 0 | http://10.20.20.83:8090/platform_thirdpartlogin/openmodule/ydxy3Thirdpart/jump |
| 启用 | 网络报修 | networkMaintenance | 0 | http://10.20.20.83:8090http://cn.mikecrm.com/4oRRoja |
| 启用 | 校园活动 | schoolActivity | 0 | http://10.20.20.83:8090/ydxy_commonmodule/thirdAuth |
| 启用 | 校园新闻 | schoolNews | 1 | http://10.20.20.83/thirdpart_ydxy/boda/news/index?owner=1600774354&contentId=231401&title=校园新闻 |
| 启用 | 今日日程 | schedule | 0 |  |
| 启用 | 学生离校 | leavingSchool | 0 | http://10.20.20.83:8090/mobileapi_ydxy/api/html/levaing/studentPage |
| 启用 | 蜗牛课堂 | 10000 | 0 | http://10.20.20.83:8090http://www.wonewclass.com/app/sso/ydxy |
| 启用 | 访问第三方 | accessThird | 0 | http://10.20.20.83:8090/mobileapi_ydxy/api/accessThirdPart |
| 启用 | 个人资产 | PersonalAssets | 0 | http://10.20.20.83:8090/thirdpart_ydxy/PersonalAssets/index |
| 启用 | 移动迎新 | dsfqyy | 0 | http://10.20.20.83:8090http://gqlmyp.s1.natapp.cc/yxh5/login.do?loginYdxy= |
| 启用 | 收文浏览（新） | common_received_Document | 1 | http://10.20.20.83:8090/ydxy_commonmodule/thirdAuth |
| 启用 | 发文浏览 | common_send_document | 1 | http://10.20.20.83:8090/ydxy_commonmodule/thirdAuth |
| 启用 | 通知公告 | common_anouncement | 1 | http://10.20.20.83:8090/ydxy_commonmodule/thirdAuth |
| 启用 | 电费查询 | oldElectricity | 0 | http://10.20.20.83:8090/mobileapi_ydxy/api/html/electricity/index |
| 启用 | 维修申请 | common_repair_apply | 0 | http://10.20.20.83:8090/ydxy_commonmodule/thirdAuth |
| 启用 | 学习通 | study | 0 | http://10.20.20.83:8090 |
| 启用 | 学校班车 | schoolBus | 0 | http://mobile.ztu.edu.cn/thirdpart_ydxy/schoolBus/index |
| 启用 | 黄页 | yellowPage | 0 |  |
| 启用 | 空闲教室 | common_freeclassroom | 1 | http://mobile.ztu.edu.cn/ydxy_commonmodule/thirdAuth |
| 启用 | 校历 | xiaoli | 1 | http://10.20.20.83:8090/xiaoli/tab.html |
| 启用 | QQ邮箱 | qq_email | 1 | http://10.20.20.83:8090/thirdpart_ydxy/qq_eamil/index |
| 启用 | 维修受理 | common_repair_accept | 0 | http://10.20.20.83:8090/ydxy_commonmodule/thirdAuth |
| 启用 | 公用房查询 | publicHousing | 1 | http://10.20.20.83:8090/thirdpart/publicHousing/index |
| 启用 | 卫生检查 | dormcheck | 0 |  |
| 启用 | 科研信息 | scientiProject | 1 | http://10.20.20.83:8090/thirdpart/scientiProject/index |
| 启用 | 我的自习 | selfstudy | 1 | http://10.20.20.83:8090/thirdpart/selfstudy/index |
| 启用 | 待办事项 | todoitem | 0 |  |
| 停用 | 数智昭院 | zsxy | 1 | http://mobile.ztu.edu.cn/ydxy_commonmodule/thirdAuth |
| 启用 | 课表 | schoolTimetable | 0 | http://mobile.ztu.edu.cn/thirdpart_ydxy/schedule/index |
| 启用 | 办事大厅 | swzx_ydxy | 0 | http://mobile.ztu.edu.cn/thirdpart_ydxy/cas/index?lightUrl=https%3A%2F%2Fehall.ztu.edu.cn%2Fswzxm%2F |
| 启用 | 系统填写 | ybt-xxaq | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index |

## 校园生活（YYFL=333333）— 启用 2/11

| 状态 | 名称 | YYID | 打开方式 | URL |
|---|---|---|---|---|
| 停用 | 校园概况 | schoolIntro | 0 |  |
| 停用 | 校园地图 | schoolMap | 0 |  |
| 停用 | 校历 | schoolCalendar | 0 | http://mobile.ztu.edu.cn/thirdpart_ydxy/schoolCalendar/index |
| 启用 | 校园风光 | campusView | 0 |  |
| 停用 | 校圈 | SchoolCircle | 0 | https://www.yibaogao.com |
| 启用 | 失物招领 | common_lost_found | 0 | http://mobile.ztu.edu.cn/ydxy_commonmodule/thirdAuth |
| 停用 | 意见通 | push_to_talk | 1 | http://mobile.ztu.edu.cn/ydxy_commonmodule/front_end_separation |
| 停用 | 通知公告 | bodaNews | 0 | http://mobile.ztu.edu.cn/thirdpart_ydxy/sdmu/news/index |
| 停用 | 校园风光 | campus_scenery_new | 0 | http://mobile.ztu.edu.cn/ydxy_commonmodule/front_end_separation |
| 停用 | 综合服务 | zonghexinwen | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/sdmu/news/index?xlh=3 |
| 停用 | 教务通知 | xstz | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/sdmu/news/index?xlh=4 |

## 移动查寝（YYFL=444444）— 启用 1/1

| 状态 | 名称 | YYID | 打开方式 | URL |
|---|---|---|---|---|
| 启用 | 移动查寝 | checkRoom | 1 | http://mobile.ztu.edu.cn/mobileapi_ydxy/api/html/checkRoom/index |

## 办事大厅（YYFL=555555）— 启用 10/14

| 状态 | 名称 | YYID | 打开方式 | URL |
|---|---|---|---|---|
| 停用 | 办事大厅 | swzx-ydxy | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index |
| 启用 | 后勤报修 | ztxybxd | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index |
| 启用 | 健康自测填报 | ybt-jkzc | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/cas/index?lightUrl=http%3A%2F%2Fybt.ztu.edu.cn%3A15095%2F%23%2Fmobile%2Forglist%2Fcyclicity%2F729 |
| 启用 | 健康自测填报 | ybt-jsjkzc | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/cas/index?lightUrl=http%3A%2F%2Fybt.ztu.edu.cn%3A15095%2F%23%2Fmobile%2Forglist%2Fcyclicity%2F728 |
| 启用 | 返校申请 | swzx-xsfx | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index |
| 停用 | 我的申请 | swzx-wdsq | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index |
| 启用 | 我的待办 | swzx-wddb | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index |
| 启用 | 干部及领导班子测评 | ybt-zccp | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/cas/index?lightUrl=http%3A%2F%2Fybt.ztu.edu.cn%3A15095%2F%23%2Fmobile%2FmobileFilling%2F82a7a5cda4244eeea3b90ab29ce875eb%2F0 |
| 停用 | 入校审批 | swzx-rxsp | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index |
| 启用 | 外出报备 | swzx-wcbb | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index |
| 启用 | 干部外出统计 | ybt-gbwctj | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/cas/index?lightUrl=https%3A%2F%2Fehall.ztu.edu.cn%2Fabi%2Feqbibase%2Fshowqboardrpt.do%3Fbanretain%3Dtrue%26resid%3DEANA%25242%25249%25241%2524f3a8b8953bfe4cfc98aca0a429a69084%252455fe9e1f0b144d1182d97e6cecf1e758%26calcnow%3Dtrue |
| 停用 | 报修统计 | bxtj | 1 | http://ehall.ztu.edu.cn:1540/bpm/page?wf_num=P_TYSWTJ_002&processid=5ca7304a011fd0448b08f17021b47fac1d36 |
| 启用 | 返校凭证 | swzx-fxpz | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index |
| 启用 | 访客入校统计 | swzx-rxtj | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index |

## 数据应用（YYFL=0555556）— 启用 7/13

| 状态 | 名称 | YYID | 打开方式 | URL |
|---|---|---|---|---|
| 启用 | 我的图书 | myLibrary | 0 |  |
| 停用 | 成绩查询（教师） | cjcxjsb | 0 |  |
| 启用 | 事务通知 | leavingTask | 0 | http://mobile.ztu.edu.cn/mobileapi_ydxy/api/html/task/teacherIndex |
| 启用 | 一卡通查询 | common_ybg_onecard | 1 | http://mobile.ztu.edu.cn/ydxy_commonmodule/thirdAuth |
| 启用 | 我的工资 | common_wechat_mywages | 1 | http://mobile.ztu.edu.cn/ydxy_commonmodule/thirdAuth |
| 启用 | 我的成绩 | score | 1 |  |
| 停用 | 我的课表 | timetable | 1 |  |
| 停用 | 工作量统计 | workload | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/courseAnalyse/index |
| 启用 | 校园风光2 | h5_campus_scenery | 0 | http://mobile.ztu.edu.cn/ydxy_commonmodule/front_end_separation |
| 停用 | 教师工作量 | ybt-jsgzl | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/cas/index?lightUrl=https%3A%2F%2Fehall.ztu.edu.cn%2Ftbpt%2F%23%2Fmobile%2Fbddetail%2F50dd81feaa8f49dfbe33aac7885e318b |
| 停用 | 我的图书 | tsg_wdts | 0 | http://mobile.ztu.edu.cn/thirdpart_ydxy/cas/index?lightUrl=https%3A%2F%2Funified-auth.chaoxing.com%2Flogin_auth%2Fv2%2Fztu%2Finit%3Frefer%3Dhttps%3A%2F%2Ffindztu.libsp.cn%2Ffind%2Fsso%2Flogin%2Fztu%2F1%0A |
| 停用 | 干部队伍 | ybt-gbjg | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index |
| 启用 | 缴费统计 | ybt-jftj | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/cas/index?lightUrl=http%3A%2F%2Fybt.ztu.edu.cn%3A15095%2F%23%2FshareTable%3Ftype%3D2%26bbh%3D08c9dcc2b6e94d6cabbe0100871b72d7%26ztj%3D6ed0136d780f44508877e17776542646%26lx%3D9 |

## 数据报告（YYFL=0555558）— 启用 4/15

| 状态 | 名称 | YYID | 打开方式 | URL |
|---|---|---|---|---|
| 启用 | 学习报告 | studyReport | 1 |  |
| 停用 | 学生消费报告 | common_student_consumeReport | 1 | http://mobile.ztu.edu.cn/ydxy_commonmodule/thirdAuth |
| 启用 | 学生成绩报告 | common_student_gradeReport | 1 | http://mobile.ztu.edu.cn/ydxy_commonmodule/thirdAuth |
| 停用 | 学生借阅报告 | common_student_libraryReport | 1 | http://mobile.ztu.edu.cn/ydxy_commonmodule/thirdAuth |
| 停用 | 个人借阅报告 | common_general_libraryReport | 1 | http://mobile.ztu.edu.cn/ydxy_commonmodule/thirdAuth |
| 停用 | 教师借阅报告 | common_teacher_libraryReport | 0 | http://mobile.ztu.edu.cn/ydxy_commonmodule/thirdAuth |
| 停用 | 教师消费报告 | common_tearcher_consumeReport | 0 | http://mobile.ztu.edu.cn/ydxy_commonmodule/thirdAuth |
| 停用 | 教师多维度分析 | common_teacher_analyse | 1 | http://mobile.ztu.edu.cn/ydxy_commonmodule/thirdAuth |
| 停用 | 学生多维度分析 | common_student_analyse | 0 | http://mobile.ztu.edu.cn/ydxy_commonmodule/thirdPartAuth |
| 启用 | 绩点排行 | gradeReport | 1 | /mobileapi/api/rank/gradeReport?isShare=1 |
| 启用 | 月度消费报告 | common_ReportBymonth | 0 | http://mobile.ztu.edu.cn/ydxy_commonmodule/thirdAuth |
| 停用 | 年度借阅报告 | common_yearBorrowReport | 0 | http://mobile.ztu.edu.cn/ydxy_commonmodule/thirdAuth |
| 停用 | 借阅排行 | common_readRank | 1 | http://mobile.ztu.edu.cn/ydxy_commonmodule/thirdAuth |
| 停用 | 智慧驾驶舱 | sjzl-jsc | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/cas/index?lightUrl=https%3A%2F%2Fehall.ztu.edu.cn%2Fjsc%2F%23%2FleaderCockpit%2Fmobile%2Fhome |
| 停用 | 我的课表 | common_wechat_timetable | 1 | http://mobile.ztu.edu.cn/ydxy_commonmodule/thirdAuth |

## 学业（YYFL=0555557）— 启用 2/2

| 状态 | 名称 | YYID | 打开方式 | URL |
|---|---|---|---|---|
| 启用 | 学生成绩 | studentGrade | 0 | http://mobile.ztu.edu.cn/thirdpart_ydxy/teachSubjectGrade/index |
| 启用 | 早餐排行 | common_breakfastRank | 0 | http://mobile.ztu.edu.cn/ydxy_commonmodule/thirdAuth |

## 迎新（YYFL=001）— 启用 12/12

| 状态 | 名称 | YYID | 打开方式 | URL |
|---|---|---|---|---|
| 启用 | 毕业生缴费信息 | common_graduatePayment | 0 | http://portal.ly-sky.com:349/ydxy_commonmodule/thirdAuth |
| 启用 | 到校信息（金智） | wayToSchool | 0 | http://portal.ly-sky.com:349/ydxy_commonmodule/front_end_separation |
| 启用 | 到校统计（金智） | to_school_statistics | 0 | http://192.168.2.199/ydxy_commonmodule/front_end_separation |
| 启用 | 报到进度 ( 前后端分离 ) | report_statistics | 0 | http://192.168.8.95:8080/ydxy_commonmodule/front_end_separation |
| 启用 | 报到统计（金智） | report_chart | 0 | http://192.168.8.95:8080/ydxy_commonmodule/front_end_separation |
| 启用 | 个人信息填写 | personal_details | 1 | http://portal.ly-sky.com:349/ydxy_commonmodule/thirdAuth |
| 启用 | 兵役登记 | gzcj_militaryServiceRegister | 0 | http://portal.ly-sky.com:349/ydxy_commonmodule/thirdAuth |
| 启用 | 绿色通道 | green_channel | 0 | http://192.168.8.95:8080/ydxy_commonmodule/thirdAuth |
| 启用 | 找班级 | common_check_class | 0 | http://portal.ly-sky.com:349/ydxy_commonmodule/thirdAuth |
| 启用 | 找宿舍 | common_check_room | 0 | http://portal.ly-sky.com:349/ydxy_commonmodule/thirdAuth |
| 启用 | 迎新交通路线 | traffic_route | 0 | http://portal.ly-sky.com:349/ydxy_commonmodule/thirdAuth |
| 启用 | 奕迎新(前端分离) | welcome | 1 | http://portal.ly-sky.com:349/ydxy_commonmodule/front_end_separation |

## 移动应用（YYFL=0555559）— 启用 5/20

| 状态 | 名称 | YYID | 打开方式 | URL |
|---|---|---|---|---|
| 停用 | 失物招领 | h5_lost_and_found | 0 | http://mobile.ztu.edu.cn/ydxy_commonmodule/front_end_separation |
| 启用 | OA办公 | oa_ydxy | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/cas/index?lightUrl=http%3A%2F%2Foa.ztu.edu.cn%2Fbsys%2Fsystem%2FappThopen |
| 停用 | 投票/问卷 | new_vote | 0 | http://mobile.ztu.edu.cn/ydxy_commonmodule/front_end_separation |
| 停用 | 资产系统 | dsf-zcxt | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/cas/index?lightUrl=%E2%80%85https%3A%2F%2Fzcpt.ztu.edu.cn%2Fztu%2Fcas%2Flogin%3FtoPage%3Dassets |
| 停用 | 财务系统 | cwxt | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/cas/index?lightUrl=https%3A%2F%2Fcwfw.ztu.edu.cn%2Frender%2Fsso_ly.asp |
| 停用 | 教师听评课填报 | ybt-tpk | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/cas/index?lightUrl=https%3A%2F%2Fehall.ztu.edu.cn%2Fybtm%2FBpmui%2F%23%2FformRender%2Frun%3FprocessId%3D6973b3cd0376e04f180a06d0060b7a67f6e6 |
| 停用 | 可信电子凭证 | kxdzpzxt | 0 | http://mobile.ztu.edu.cn/thirdpart_ydxy/cas/index?lightUrl=https%3A%2F%2Feps.ztu.edu.cn%2Fapi%2Fengine-system%2Fcas%2Fh5Login |
| 启用 | 数据填报平台（旧） | ybt-ydxy | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/cas/index?lightUrl=https%3A%2F%2Fehall.ztu.edu.cn%2Ftbpt%2F%23%2Fmobile |
| 启用 | 一卡通充值消费 | ykt-csym | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/cas/index?lightUrl=https%3A%2F%2Fwebapp.xiaofubao.com%2Fcard%2Fcard_home.shtml%3Fplatform%3DLIANYI%26schoolCode%3D10683%26authAppid%3D44910683 |
| 停用 | 数据填报平台 | tbpt_ydxy | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index |
| 停用 | 图书馆座位预约 | dsf-zwyy | 1 | weixin://dl/business/?appid=wx21d53f76fd9a7c86&path=pages/login/login&query=&env_version=release |
| 停用 | 人事系统 | dsf-rsxt | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/cas/index?lightUrl=http%3A%2F%2F10.20.20.234%2F%23%2Fhall%2Fztxy |
| 停用 | 安全中心 | aqzx | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/cas/index?lightUrl=https%3A%2F%2Fcas.ztu.edu.cn%2Fydaq%2F%23%2Fhome |
| 启用 | 一卡通充值消费 | ykt-csym_zoomin | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/cas/index?lightUrl=https%3A%2F%2Fwebapp.xiaofubao.com%2Fcard%2Fcard_home.shtml%3Fplatform%3DLIANYI%26schoolCode%3D10683%26authAppid%3D44910683 |
| 停用 | 实验室管理 | dsf-sssgl | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/cas/index?lightUrl=https%3A%2F%2Flab.ztu.edu.cn%2Fcentral-login |
| 停用 | 云考平台 | dsf-rzyk | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/cas/index?lightUrl=https%3A%2F%2Fexam.ztu.edu.cn%2Fadmin%2Findex.php%3Fact%3Dcaslogin%26mark%3DZTUU%26platform%3Dwap |
| 停用 | 教务系统 | dsf-jwxt | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/cas/index?lightUrl=http%3A%2F%2Fjwxt.ztu.edu.cn%2Fsso%2Flyiotlogin |
| 停用 | 融媒体平台 | dsf-rmt | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/cas/index?lightUrl=https%3A%2F%2Frmt.ztu.edu.cn%2Fdynamic%2Fcm-sites-sys%2Fv3%2Fcaslogin |
| 停用 | 实践教学管理系统 | dsf-xjjxglxt | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/cas/index?lightUrl=https%3A%2F%2Fsxpt.ztu.edu.cn%2Fsso%2Flyiotlogin%2Fdgsx%20 |
| 启用 | 采购一体化平台 | dsf-cggl | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/cas/index?lightUrl=https%3A%2F%2Fepro.ztu.edu.cn%2Fsso%2Findex.htm |

## 学工大厅（YYFL=0555560）— 启用 12/32

| 状态 | 名称 | YYID | 打开方式 | URL |
|---|---|---|---|---|
| 停用 | 毕业离校服务 | lxfw | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index |
| 停用 | 我的待办 | ydxg-wddb | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index |
| 停用 | 请假凭证 | ydxg-qjpz | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index |
| 停用 | 违纪处分 | ydxg-wjcf | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index |
| 停用 | 农行卡号采集确认 | ydxg-xxcj | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index |
| 停用 | 住宿情况统计 | swzx-gytj | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index |
| 停用 | 贫困认定查询 | ydxg-knsxs | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index |
| 启用 | 新生困难补助申请 | ydxg-knbzsq | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index |
| 启用 | 假期留校申请 | ydxg-jqlx | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index |
| 启用 | 参军意愿问卷 | ybt-cjyy | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/cas/index?lightUrl=https%3A%2F%2Fehall.ztu.edu.cn%2Ftbpt%2F%23%2Fwrite%2F623%2F0 |
| 启用 | 自选宿舍 | ydxg_zxss | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index |
| 停用 | 心理服务系统.用户端 | dsf-xlcpyhd | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/cas/index?lightUrl=https%3A%2F%2Fxljk.ztu.edu.cn%2Fuser%2Fweb-v2%2Fsso |
| 停用 | 心理服务系统.管理端 | dsf-xlcpgld | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/cas/index?lightUrl=https%3A%2F%2Fxljk.ztu.edu.cn%2Fadmin%2Fweb%2Fsso |
| 启用 | 个人信息 | ydxg-zpcj | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index |
| 停用 | 迎新服务 | yxfw | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/cas/index?lightUrl=https%3A%2F%2Fehall.ztu.edu.cn%2Fydyx%2F |
| 停用 | 迎新服务 | yxfw-js | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/cas/index?lightUrl=https%3A%2F%2Fehall.ztu.edu.cn%2Fydyx%2F%23%2Fteacher |
| 停用 | 移动学工 | ydxg | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index |
| 停用 | 请假申请 | ydxg-xsqj | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index |
| 停用 | 助学金查询 | ydxg-zxjxs | 0 | http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index |
| 启用 | 贫困认定申请 | ydxg-knssq | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index |
| 停用 | 请假统计 | ydxg-qjtj | 0 | http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index |
| 停用 | 请假管理 | ydxg-xsqjgl | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index |
| 停用 | 助学金统计 | ydxg-zxj | 0 | http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index |
| 启用 | 假期离校登记 | ydxg-lxcj | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index |
| 启用 | 自愿返乡申请 | ybt-zyfx | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/cas/index?lightUrl=http%3A%2F%2Fybt.ztu.edu.cn%3A15095%2F%23%2Fwrite%2F683%2F0 |
| 启用 | 助学金申请 | ydxg-zxjsq | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index |
| 启用 | 国家励志奖学金申请 | ydxg-glsq | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index |
| 启用 | 省励志奖学金申请 | ydxg-slsq | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index |
| 停用 | 奖学金统计 | ydxg-jxj | 0 | http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index |
| 停用 | 奖学金查询 | ydxg-jxjxs | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index |
| 停用 | 勤工助学 | ydxg-qgzx | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index |
| 启用 | 新生心理健康普查 | ybt-xlcp | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/cas/index?lightUrl=http%3A%2F%2Fybt.ztu.edu.cn%3A15095%2F%23%2Fwrite%2F2941%2F0 |

## 办事大厅(网信)（YYFL=0555561）— 启用 13/14

| 状态 | 名称 | YYID | 打开方式 | URL |
|---|---|---|---|---|
| 启用 | 一卡通临时卡办理服务 | swzx-lsk | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index |
| 启用 | VPN开通服务 | swzx-vpnsq | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index |
| 启用 | 校园网访客管理权限开通 | swzx-xywfk | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index |
| 启用 | 网站群管理维护、开通服务 | swzx-wzq | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index |
| 启用 | 校外人员入网服务 | swzx-xyw | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index |
| 启用 | 核心机房出入申请 | swzx-hejf | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index |
| 启用 | 服务器托管、虚拟机资源服务 | swzx-fwq | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index |
| 启用 | 校园网固定IP、子系统部署服务 | swzx-gdip | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index |
| 启用 | 网信报修 | swzx-wxbx | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index |
| 停用 | 邮箱服务 | dsf-yxkt | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/cas/index?lightUrl=https%3A%2F%2Fcas.ztu.edu.cn%2FlyuapServer%2Flogin%3Fservice%3Dhttps%3A%2F%2Femail.ztu.edu.cn%2Fapi%2Fauth%2Fcas%2Fcallback |
| 启用 | 新增固定电话申请 | swzx-gddh | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index |
| 启用 | 系统上线检测服务 | swzx-xtsx | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index |
| 启用 | 信息系统数据使用申请服务 | swzx-sjsq | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index |
| 启用 | 站群等媒体管理变更登记 | swzx_mtbg | 1 | http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index |
