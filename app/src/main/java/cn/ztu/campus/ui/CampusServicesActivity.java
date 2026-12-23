package cn.ztu.campus.ui;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import cn.ztu.campus.MainActivity;
import cn.ztu.campus.BuildConfig;
import cn.ztu.campus.data.JwxtFeatures;

/** 全部校园服务：分类、搜索和统一跳转，避免功能埋在一屏长列表里。 */
public final class CampusServicesActivity extends Activity {
    private final List<Service> services = new ArrayList<>();
    private LinearLayout results;
    private TextView summary;
    private EditText search;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.init(this);
        buildServices();

        LinearLayout root = Ui.linear(this, true);
        root.setBackground(Ui.pageBackground());
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout body = Ui.linear(this, true);
        int pad = Ui.pagePadding(this);
        body.setPadding(pad, Ui.dp(this, 12), pad, Ui.dp(this, 26));
        scroll.addView(body);
        root.addView(scroll);
        setContentView(root);

        body.addView(Ui.topBar(this, "全部服务", this::finish));
        TextView subtitle = Ui.caption(this, "按分类查找，或输入名称快速定位");
        subtitle.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 12));
        body.addView(subtitle);
        search = Ui.input(this, "搜索服务，如：空教室、成绩、热水");
        search.setSingleLine(true);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                hideKeyboard();
                return true;
            }
            return false;
        });
        body.addView(search);
        summary = Ui.caption(this, "");
        summary.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        summary.setPadding(0, Ui.dp(this, 10), 0, 0);
        body.addView(summary);
        results = Ui.linear(this, true);
        body.addView(results);

        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                render(s.toString());
            }
            @Override public void afterTextChanged(Editable s) { }
        });
        render("");
    }

    private void buildServices() {
        services.add(new Service("办事与学工", "办事大厅", "事务办理、网信报修、一卡通等在线服务", "办", "hall:办事大厅", "办事 事务 报修 大厅"));
        services.add(new Service("办事与学工", "学工大厅", "请假、奖助学金、贫困认定、迎新离校等", "学", "hall:学工大厅", "学工 请假 奖助 资助 大厅"));
        // ---- 学工大厅内的事项（进入学工大厅办理）----
        services.add(new Service("学工服务", "我的待办", "查看待办与待阅事务", "待", "h5|我的待办|http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index|ydxg-wddb", "待办 我的 事务"));
        services.add(new Service("学工服务", "请假申请", "提交请假申请", "假", "h5|请假申请|http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index|ydxg-xsqj", "请假 申请"));
        services.add(new Service("学工服务", "请假管理", "查看与管理请假记录", "理", "h5|请假管理|http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index|ydxg-xsqjgl", "请假 管理"));
        services.add(new Service("学工服务", "请假凭证", "查看请假凭证", "证", "h5|请假凭证|http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index|ydxg-qjpz", "请假 凭证"));
        services.add(new Service("学工服务", "助学金查询", "查询助学金发放情况", "助", "h5|助学金查询|http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index|ydxg-zxjxs", "助学金 查询"));
        services.add(new Service("学工服务", "奖学金查询", "查询奖学金获得情况", "奖", "h5|奖学金查询|http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index|ydxg-jxjxs", "奖学金 查询"));
        services.add(new Service("学工服务", "贫困认定查询", "查询贫困认定结果", "困", "h5|贫困认定查询|http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index|ydxg-knsxs", "贫困 认定 查询"));
        services.add(new Service("学工服务", "勤工助学", "勤工助学岗位与申请", "勤", "h5|勤工助学|http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index|ydxg-qgzx", "勤工 助学"));
        services.add(new Service("学工服务", "违纪处分", "查看违纪处分信息", "纪", "h5|违纪处分|http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index|ydxg-wjcf", "违纪 处分"));
        // ---- 第三方系统（1.9.49 起先走移动平台 cas 中介换票免登；失败回退系统自身登录页）----
        // 动作格式：h5|标题|中介地址（含 lightUrl）|yyid|回退地址
        services.add(new Service("第三方系统", "心理服务系统", "学校账号免登；失败时打开系统登录页", "心", "h5|心理服务系统|http://mobile.ztu.edu.cn/thirdpart_ydxy/cas/index?lightUrl=https%3A%2F%2Fxljk.ztu.edu.cn%2Fuser%2Fweb-v2%2Fsso|dsf-xlcpyhd|https://xljk.ztu.edu.cn/user/web-v2/sso", "心理 健康 咨询"));
        services.add(new Service("第三方系统", "安全中心", "学校账号免登；失败时打开系统登录页", "安", "h5|安全中心|http://mobile.ztu.edu.cn/thirdpart_ydxy/cas/index?lightUrl=https%3A%2F%2Fcas.ztu.edu.cn%2Fydaq%2F%23%2Fhome|aqzx|https://cas.ztu.edu.cn/ydaq/#/home", "安全 密码 中心"));
        services.add(new Service("第三方系统", "实验室安全管理", "学校账号免登；失败时打开系统登录页", "实", "h5|实验室安全管理|http://mobile.ztu.edu.cn/thirdpart_ydxy/cas/index?lightUrl=https%3A%2F%2Flab.ztu.edu.cn%2Fcentral-login|dsf-sssgl|https://lab.ztu.edu.cn/central-login", "实验室 安全"));
        services.add(new Service("第三方系统", "云考平台", "学校账号免登；失败时打开系统登录页", "考", "h5|云考平台|http://mobile.ztu.edu.cn/thirdpart_ydxy/cas/index?lightUrl=https%3A%2F%2Fexam.ztu.edu.cn%2Fadmin%2Findex.php%3Fact%3Dcaslogin%26mark%3DZTUU%26platform%3Dwap|dsf-rzyk|https://exam.ztu.edu.cn/admin/index.php?act=caslogin&mark=ZTUU&platform=wap", "云考 考试"));
        services.add(new Service("第三方系统", "实践教学管理系统", "学校账号免登；失败时打开系统登录页", "践", "h5|实践教学管理系统|http://mobile.ztu.edu.cn/thirdpart_ydxy/cas/index?lightUrl=https%3A%2F%2Fsxpt.ztu.edu.cn%2Fsso%2Flyiotlogin%2Fdgsx|dsf-xjjxglxt|https://sxpt.ztu.edu.cn/sso/lyiotlogin/dgsx", "实践 教学 实习"));
        services.add(new Service("第三方系统", "数据填报平台", "移动端数据填报（在事务中心内免登打开）", "填", "h5|数据填报平台|http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index|tbpt_ydxy", "数据 填报"));
        services.add(new Service("校园生活", "校园地图", "标准地图与卫星实景，定位昭通学院", "图", "map", "地图 校园 卫星 实景 位置"));
        services.add(new Service("校园生活", "校园风光", "校园实景风光", "景", "h5|校园风光|http://mobile.ztu.edu.cn/h5_separation/campus_scenery/index.html|campus_scenery_new", "校园 风光 实景 图片"));
        services.add(new Service("校园生活", "意见通", "校内意见建议反馈", "意", "h5|意见通|http://mobile.ztu.edu.cn/h5_separation/push_to_talk/index.html|push_to_talk", "意见 反馈 建议 信箱"));
        // 失物招领/校园风光/意见通 指向 ydxy 通用模块（front_end_separation / thirdAuth），
        // 实测返回 400 系统异常，进不去，故不展示，避免点了报错。
        services.add(new Service("第三方系统", "校历", "学校校历查询", "历", "h5|校历|http://mobile.ztu.edu.cn/thirdpart_ydxy/schoolCalendar/index", "校历 日历"));

        services.add(new Service("学习", "周课表", "查看整周课程、切换教学周", "▦", "tab_schedule", "课表 课程 周次"));
        services.add(new Service("学习", "成绩查询", "按学期查看成绩、GPA 与分布", "↗", "tab_grades", "成绩 分数 绩点"));
        services.add(new Service("学习", "考试安排", "考试时间、地点与本地提醒", "◷", "tab_exam", "考试 考场 提醒"));
        services.add(new Service("学习", "学业概况", "GPA、课程修读门数与学分统计", "学", "academic", "学业 学分 GPA"));
        services.add(new Service("学习", "雨课堂作业", "雨课堂作业列表与截止提醒", "课", "ykthomework", "雨课堂 作业 截止 提醒"));
        for (JwxtFeatures.Feature feature : JwxtFeatures.all()) {
            services.add(new Service("教务服务", feature.title, feature.summary,
                    glyph(feature.code), "jwxt:" + feature.code,
                    feature.title + " " + feature.summary + " 教务"));
        }
        services.add(new Service("生活服务", "热水", "余额查询、设备绑定与开关热水", "水", "hotwater", "热水 趣智 余额 设备"));
        if (BuildConfig.FEATURE_ELECTRIC) {
            services.add(new Service("生活服务", "电费", "查看宿舍电费余额与充值记录",
                    "电", "electric", "电费 电表 余额 充值 宿舍"));
        }
        services.add(new Service("生活服务", "班级通讯录", "本班同学名单与联系方式", "讯", "contacts", "通讯录 班级 同学 电话"));
        services.add(new Service("生活服务", "任课教师", "本学期任课教师与联系方式", "师", "teachers", "教师 老师 电话"));
        services.add(new Service("账号与数据", "统一身份认证登录教务", "登录后同步真实课表、成绩与考试", "登", "cas", "登录 教务 认证 同步"));
    }

    private static String glyph(String code) {
        if ("N2155".equals(code)) return "室";
        if ("N401605".equals(code)) return "评";
        if ("N105505".equals(code)) return "警";
        if ("N253512".equals(code)) return "选";
        return "务";
    }

    private void render(String query) {
        String needle = query.trim().toLowerCase(Locale.CHINA);
        results.removeAllViews();
        String category = "";
        int count = 0;
        for (Service service : services) {
            if (!needle.isEmpty() && !(service.title + " " + service.subtitle + " "
                    + service.keywords).toLowerCase(Locale.CHINA).contains(needle)) continue;
            if (!service.category.equals(category)) {
                category = service.category;
                results.addView(Ui.section(this, category));
            }
            results.addView(serviceCard(service));
            count++;
        }
        summary.setText(needle.isEmpty() ? "共 " + services.size() + " 项服务"
                : "找到 " + count + " 项相关服务");
        if (count == 0) {
            LinearLayout empty = Ui.card(this);
            TextView title = Ui.bold(this, "没有找到相关服务", 16, Ui.TEXT);
            title.setGravity(Gravity.CENTER);
            empty.addView(title);
            TextView hint = Ui.caption(this, "试试更短的关键词，或清空搜索后按分类浏览。");
            hint.setGravity(Gravity.CENTER);
            empty.addView(hint);
            TextView clear = Ui.outlineButton(this, "清空搜索");
            clear.setOnClickListener(v -> search.setText(""));
            LinearLayout.LayoutParams clearLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clearLp.topMargin = Ui.dp(this, 12);
            empty.addView(clear, clearLp);
            results.addView(empty);
        }
    }

    private View serviceCard(Service service) {
        LinearLayout card = Ui.card(this);
        LinearLayout row = Ui.linear(this, false);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int colorIndex = services.indexOf(service);
        TextView icon = Ui.bold(this, service.glyph, 18, Ui.courseFg(colorIndex));
        icon.setGravity(Gravity.CENTER);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        icon.setBackground(Ui.round(this, Ui.courseBg(colorIndex), 16));
        row.addView(icon, new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)));
        LinearLayout labels = Ui.linear(this, true);
        labels.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 8), 0);
        labels.addView(Ui.bold(this, service.title, 15, Ui.TEXT));
        labels.addView(Ui.caption(this, service.subtitle));
        row.addView(labels, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row.addView(Ui.text(this, "›", 24, Ui.MUTED));
        card.addView(row);
        card.setContentDescription(service.title + "，" + service.subtitle);
        card.setOnClickListener(v -> open(service));
        Ui.selectable(card);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(this, 9);
        card.setLayoutParams(lp);
        return card;
    }

    private void open(Service service) {
        hideKeyboard();
        String action = service.action;
        if ("map".equals(action)) {
            startActivity(new Intent(this, CampusMapActivity.class));
            return;
        }
        if (action.startsWith("h5|")) {
            String[] p = action.split("\\|", 5);
            if (p.length >= 3) {
                Intent intent = new Intent(this, H5Activity.class)
                        .putExtra(H5Activity.EXTRA_TITLE, p[1])
                        .putExtra(H5Activity.EXTRA_URL, p[2]);
                if (p.length == 4) intent.putExtra(H5Activity.EXTRA_YYID, p[3]);
                if (p.length == 5) {
                    intent.putExtra(H5Activity.EXTRA_YYID, p[3]);
                    intent.putExtra(H5Activity.EXTRA_FALLBACK_URL, p[4]);
                }
                startActivity(intent);
            }
            return;
        }
        if (action.startsWith("hall:")) {
            startActivity(new Intent(this, CampusHallActivity.class)
                    .putExtra(CampusHallActivity.EXTRA_CATEGORY, action.substring(5)));
            return;
        }
        if (action.startsWith("tab_")) {
            int tab = "tab_schedule".equals(action) ? 1 : "tab_exam".equals(action) ? 2 : 3;
            Intent intent = new Intent(this, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra("open_tab", tab);
            startActivity(intent);
            finish();
        } else if (action.startsWith("jwxt:")) {
            startActivity(new Intent(this, JwxtNativeActivity.class)
                    .putExtra(JwxtNativeActivity.EXTRA_CODE, action.substring(5)));
        } else if ("academic".equals(action)) {
            startActivity(new Intent(this, JwxtAcademicActivity.class));
        } else if ("hotwater".equals(action)) {
            startActivity(new Intent(this, HotWaterActivity.class));
        } else if (BuildConfig.FEATURE_ELECTRIC && "electric".equals(action)) {
            startActivity(new Intent(this, ElectricActivity.class));
        } else if ("contacts".equals(action)) {
            startActivity(new Intent(this, ContactsActivity.class));
        } else if ("ykthomework".equals(action)) {
            startActivity(new Intent(this, YuketangHomeworkActivity.class));
        } else if ("teachers".equals(action)) {
            startActivity(new Intent(this, CourseTeachersActivity.class));
        } else if ("cas".equals(action)) {
            startActivity(new Intent(this, CasLoginActivity.class));
        }
    }

    private void hideKeyboard() {
        InputMethodManager keyboard = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        View focused = getCurrentFocus();
        if (keyboard != null && focused != null) {
            keyboard.hideSoftInputFromWindow(focused.getWindowToken(), 0);
            focused.clearFocus();
        }
    }

    private static final class Service {
        final String category;
        final String title;
        final String subtitle;
        final String glyph;
        final String action;
        final String keywords;

        Service(String category, String title, String subtitle, String glyph,
                String action, String keywords) {
            this.category = category;
            this.title = title;
            this.subtitle = subtitle;
            this.glyph = glyph;
            this.action = action;
            this.keywords = keywords;
        }
    }
}
