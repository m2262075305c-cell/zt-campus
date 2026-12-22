package cn.ztu.campus.net;

import android.content.Context;
import android.text.TextUtils;
import android.util.Log;
import android.webkit.CookieManager;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.json.JSONArray;
import org.json.JSONObject;

import cn.ztu.campus.BuildConfig;
import cn.ztu.campus.data.Models;
import cn.ztu.campus.data.Times;

/**
 * 教务系统（正方「教学管理信息服务平台」）成绩读取。
 *
 * 前提：用户已经在 App 内的统一身份认证页面登录过（CasLoginActivity），
 * CookieManager 里持有 cas / jwxt 域的会话 Cookie，这里复用同一套 Cookie 直接访问教务。
 *
 * 实测依据（docs/API.md §5）：移动平台侧没有成绩数据，真实成绩只在教务。
 */
public final class JwxtClient {
    // 1.9.6：主机名运行时解密，不再以明文留在常量池。
    public static final String JWXT = S(3);
    public static final String CAS = S(4);
    /** 统一身份认证 → 教务的入口（与 i昭院 内打开的一致）。 */
    public static final String CAS_LOGIN_URL = CAS + S(5) + URLEncoder.encode(JWXT + S(6));
    /** 教务真实业务挂在 /jwglxt/ 下（不是 /xtgl/）。 */
    public static final String JWXT_MENU_URL = JWXT + S(35);

    private static final int TIMEOUT = 20000;
    /** 短别名：常量池加密后取值变长，收一下可读性。 */
    private static String S(int index) {
        return cn.ztu.campus.security.SecureStrings.s(index);
    }

    private static final String GRADE_URL = S(36) + "?gnmkdm=N305005&layout=default";
    private static final String SCHEDULE_URL = S(37) + "?gnmkdm=N253508&layout=default";
    /** 成绩查询的真实数据端点（学生角色 jqGrid 查询）。 */
    private static final String GRADE_QUERY_URL = S(38) + "?doType=query";
    /** 个人课表的真实数据端点（返回 JSON，字段 kbList）。 */
    private static final String SCHEDULE_QUERY_URL = S(39);
    /** 教务休息时间（节次→起止时间）：前端 kbrjc 数组，字段 qssj/jssj/jcmc。 */
    private static final String SCHEDULE_SECTION_TIME_URL = S(40);
    /** 教务日时段结构（kbrsd，字段 kbsfxs 等）。 */
    private static final String SCHEDULE_SEGMENT_URL = S(41);
    private static final String TAG = "ZTC-JWXT";
    private static File dumpDir;

    private JwxtClient() {
    }

    public static final class Result {
        public boolean ok;
        public String message = "";
        public int count;
        public String semester = "";

        static Result fail(String msg) {
            Result r = new Result();
            r.ok = false;
            r.message = msg;
            return r;
        }
    }

    /** 一次完整同步：课表（含历史学期）+ 成绩 + 考试。 */
    public static Result syncAll(Context context) {
        return syncAll(context, true);
    }

    /**
     * @param full true=完整同步（多学期课表+成绩+考试）；false=轻量同步（只拉当前学期课表+考试），
     *             用于日常刷新与保活，避免每次都打 12 次课表请求。
     */
    public static Result syncAll(Context context, boolean full) {
        Result schedule = syncSchedule(context, full);
        Result grades;
        if (full) {
            grades = syncGrades(context);
        } else {
            grades = new Result();
            grades.ok = true;
            grades.message = "轻量同步跳过成绩";
        }
        Result exams = syncExams(context);
        Result merged = new Result();
        merged.ok = schedule.ok || grades.ok || exams.ok;
        merged.count = schedule.count + grades.count + exams.count;
        merged.semester = schedule.ok && !schedule.semester.isEmpty() ? schedule.semester : grades.semester;
        merged.message = "课表：" + (schedule.ok ? schedule.count + " 门" : schedule.message)
                + "；成绩：" + (grades.ok ? grades.count + " 条" : grades.message)
                + "；考试：" + (exams.ok ? exams.count + " 场" : exams.message);
        return merged;
    }

    /**
     * 会话保活：访问一次教学菜单，让服务端的空闲计时重新开始。
     * 只发 1 个请求，不解析、不写缓存，失败即视为已失效。
     */
    public static boolean touchSession() {
        try {
            Resp menu = get(JWXT_MENU_URL);
            boolean alive = menu.status == 200 && !menu.body.contains("login_slogin");
            if (alive) {
                try {
                    android.webkit.CookieManager.getInstance().flush();
                } catch (Throwable ignored) { }
            }
            Log.i(TAG, "keep-alive status=" + menu.status + " alive=" + alive);
            return alive;
        } catch (Exception exc) {
            Log.w(TAG, "keep-alive failed: " + exc.getMessage());
            return false;
        }
    }

    /** 是否已登录教务（Cookie 存在且能进教学菜单）。 */
    public static boolean hasSession() {
        // CookieManager.getCookie() 是【按路径匹配】的，不是按域返回全部。
        // 正方的 JSESSIONID 带的 path 是 /jwglxt，所以传根地址 JWXT（https://jwxt.ztu.edu.cn）
        // 只能拿到 route 这种 path=/ 的 Cookie，永远看不到 JSESSIONID ——
        // 结果就是教务明明登录成功、数据也同步了，hasSession() 却恒为 false，
        // 页面显示「教务未登录」，同步还会错走移动平台分支（1.9.21 修）。
        String cookie = CookieManager.getInstance().getCookie(JWXT + "/jwglxt/");
        if (TextUtils.isEmpty(cookie)) {
            // 兜底：某些 ROM 对路径匹配更严格，退回域根再试一次。
            cookie = CookieManager.getInstance().getCookie(JWXT);
        }
        return !TextUtils.isEmpty(cookie) && cookie.toLowerCase().contains("jsessionid");
    }

    /** 退出教务：清掉 cas / jwxt 两个域的 Cookie，后续请求会重新走登录。 */
    public static void logout() {
        JwxtSyncManager.invalidate();
        try {
            CookieManager manager = CookieManager.getInstance();
            manager.removeAllCookies(null);
            manager.flush();
        } catch (Exception exc) {
            Log.w(TAG, "清除 Cookie 失败：" + exc.getMessage());
        }
    }

    /**
     * 从课表接口返回的 xsxx 里取出学生身份（姓名/班级/专业/学号/年级）并落盘。
     *
     * 教务登录一次就能拿到真实身份，不需要用户再手填；字段缺失时跳过，不写空值覆盖已有数据。
     * 实测样本：{"XM":"某同学","BJMC":"25级计算机科学与技术1班","ZYMC":"计算机科学与技术",
     *           "XH":"202500000001","NJDM_ID":"2025"}
     */
    public static void saveIdentityFromSchedule(Context context, String body) {
        if (TextUtils.isEmpty(body) || context == null) return;
        try {
            // 抓包/落盘样本可能带 "STATUS 200" 之类的前缀，定位第一个 '{' 再解析。
            String t = body.trim();
            int brace = t.indexOf('{');
            if (brace < 0) return;
            JSONObject obj = new JSONObject(t.substring(brace));
            JSONObject xsxx = obj.optJSONObject("xsxx");
            if (xsxx == null) return;
            String name = xsxx.optString("XM", "").trim();
            if (name.isEmpty()) return;
            String className = pick(xsxx, "BJMC", "BJ");
            String major = pick(xsxx, "ZYMC", "ZYM");
            String department = pick(xsxx, "YXMC", "YXSH", "XXMC");
            String studentId = pick(xsxx, "XH", "XH_ID");
            String gradeYear = pick(xsxx, "NJDM_ID", "NJDM");
            new cn.ztu.campus.data.Repository(context).saveSchoolIdentity(name, className,
                    department, major, studentId, gradeYear);
            Log.i(TAG, "identity from jwxt: " + name + " / " + className + " / " + studentId);
        } catch (Exception exc) {
            Log.w(TAG, "身份解析跳过：" + exc.getClass().getSimpleName() + ": " + exc.getMessage());
        }
    }

    /** 依次尝试多个候选字段名，取第一个非空值。 */
    private static String pick(JSONObject object, String... keys) {
        if (object == null || keys == null) return "";
        for (String key : keys) {
            if (key == null) continue;
            String value = object.optString(key, "").trim();
            if (!value.isEmpty()) return value;
        }
        return "";
    }

    /**
     * 拉取并解析成绩：进入教学菜单 → 发现成绩查询入口 → 按学年/学期查询 → 解析表格。
     */
    public static Result syncGrades(Context context) {
        try {
            ensureDumpDir(context);
            Resp menu = get(JWXT_MENU_URL);
            dump("menu.html", menu);
            if (menu.status == 302 || menu.status == 301 || menu.status == 303) {
                return Result.fail("还没完成统一身份认证登录，请在上面的页面里输入账号密码");
            }
            if (menu.status != 200) {
                return Result.fail("教务首页 HTTP " + menu.status + "（可能未登录或网络不可达）");
            }
            if (menu.body.contains("login_slogin")) {
                return Result.fail("教务会话已失效，请重新用统一身份认证登录");
            }

            String gradeUrl = findGradeUrl(menu.body);
            if (gradeUrl == null) {
                return Result.fail("教务菜单里没找到成绩查询入口（可能未开权限）");
            }

            Resp form = get(JWXT + gradeUrl);
            dump("grade_form.html", form);

            List<Models.Grade> grades = new ArrayList<>();
            String year = selectedYear(form.body);
            String term = selectedTerm(form.body);
            String semesterKey = semesterKeyOf(year, term);
            Log.i(TAG, "grade selected year=" + year + " term=" + term + " -> " + semesterKey);

            // 逐年逐学期查（成绩下拉里有历年选项）：这样成绩页的学期切换才有真实历史，
            // 而不是只有表单默认的那一学期。
            List<String> terms = findTerms(form.body);
            List<String> order = new ArrayList<>();
            if (!order.contains(term)) order.add(term);
            for (String t : terms) if (!order.contains(t)) order.add(t);
            for (String t : new String[]{"3", "12", "16"}) if (!order.contains(t)) order.add(t);
            List<String> years = scheduleYears(form.body, year, GRADE_HISTORY_YEARS);

            for (String y : years) {
                for (String t : order) {
                    String sem = semesterKeyOf(y, t);
                    List<Models.Grade> parsed = fetchGradePages(y, t, sem, y.equals(year));
                    Log.i(TAG, "grade try xnm=" + y + " xqm=" + t + " -> " + parsed.size() + " 条");
                    if (!parsed.isEmpty()) grades.addAll(parsed);
                }
            }
            if (grades.isEmpty()) {
                grades.addAll(fetchGradePages("", "", semesterKey, false));
            }
            // 同一门课可能因补考/重修在同一学期出现多行：保留教务原样行（考核方式不同），
            // 但完全重复的行（同课程+同成绩+同考核）去掉，避免统计被重复计入。
            grades = dedupeGrades(grades);
            if (grades.isEmpty()) {
                return Result.fail("教务能登录，但成绩查询返回 0 条（可能学期未开放或页面结构变化）");
            }
            Repository_save(context, grades, semesterKey);
            Result ok = new Result();
            ok.ok = true;
            ok.count = grades.size();
            ok.semester = semesterKey;
            ok.message = "已从教务同步 " + grades.size() + " 条成绩";
            return ok;
        } catch (Exception exc) {
            return Result.fail("教务读取异常：" + exc.getClass().getSimpleName() + ": " + exc.getMessage());
        }
    }

    /** 单页成绩条数上限；教务 jqGrid 默认 10，这里显式放大以减少请求次数。 */
    private static final int GRADE_PAGE_SIZE = 200;
    /** 兜底页数上限，防止 totalResult 异常时无限翻页。 */
    private static final int GRADE_MAX_PAGES = 10;

    /**
     * 按分页拉取某学年学期的全部成绩。
     *
     * 教务 jqGrid 返回 {"items":[...],"totalResult":N}：N 大于单页条数时只取第一页会漏成绩，
     * 所以这里读 totalResult 逐页取完。totalResult 缺失时按「本页没取满」判断结束。
     */
    private static List<Models.Grade> fetchGradePages(String year, String term, String semester, boolean dumpIt) {
        List<Models.Grade> all = new ArrayList<>();
        for (int page = 1; page <= GRADE_MAX_PAGES; page++) {
            String body = "xnm=" + URLEncoder.encode(year) + "&xqm=" + URLEncoder.encode(term)
                    + "&sy_id=&sq_id=&pkey=&_search=false&nd=0"
                    + "&queryModel.currentPage=" + page
                    + "&queryModel.showCount=" + GRADE_PAGE_SIZE
                    + "&queryModel.sortName=&queryModel.sortOrder=asc";
            Resp r;
            try {
                r = post(JWXT + GRADE_QUERY_URL, body);
            } catch (Exception exc) {
                // 翻页途中网络断掉：保留已拿到的页，不要把整次同步判成失败。
                Log.i(TAG, "grade page " + page + " 请求失败：" + exc.getMessage());
                break;
            }
            if (r == null || TextUtils.isEmpty(r.body)) break;
            if (dumpIt && page == 1) dump("grade_result_" + sanitize(year) + "_" + sanitize(term) + ".json", r);
            List<Models.Grade> pageGrades = parseGradeTable(r.body, semester);
            if (pageGrades.isEmpty()) break;
            all.addAll(pageGrades);
            int total = totalResultOf(r.body);
            if (total <= 0 || all.size() >= total || pageGrades.size() < GRADE_PAGE_SIZE) break;
        }
        return all;
    }

    /** jqGrid 的 totalResult（总条数）；取不到返回 0。 */
    private static int totalResultOf(String body) {
        if (TextUtils.isEmpty(body)) return 0;
        try {
            String t = body.trim();
            int brace = t.indexOf('{');
            if (brace < 0) return 0;
            JSONObject obj = new JSONObject(t.substring(brace));
            return obj.optInt("totalResult", obj.optInt("totalCount", 0));
        } catch (Exception ignored) {
            return 0;
        }
    }

    /** 去掉完全重复的成绩行（同课程+同成绩+同考核方式），补考/重修行彼此保留。 */
    private static List<Models.Grade> dedupeGrades(List<Models.Grade> grades) {
        java.util.LinkedHashMap<String, Models.Grade> unique = new java.util.LinkedHashMap<>();
        for (Models.Grade g : grades) {
            String key = g.semester + "|" + g.course + "|" + g.scoreText + "|" + g.examType + "|" + g.credit;
            if (!unique.containsKey(key)) unique.put(key, g);
        }
        return new ArrayList<>(unique.values());
    }

    /* ---------------- 考试（教务为准） ---------------- */

    /** 教务「考试信息查询」入口（菜单 clickMenu('N358105', ...)）。 */
    private static final String EXAM_URL = S(42) + "?gnmkdm=N358105&layout=default";
    /**
     * 考试查询真实数据端点（jqGrid）。
     *
     * 1.9.4 修正：原来写成 kscx_cxXsksxx.html，那是猜的路径，教务回的是
     * 「请求的方法cxXsksxx在对象KwxxglAction中未定义」的 HTML 警告页（HTTP 200，体是 HTML），
     * 解析器拿不到 JSON 就恒返回 0 场，页面永远「暂无考试安排」。
     * 真实端点由校方前端 JS 明确给出（/jwglxt/js/comp/jwglxt/ksgl/kwgl/cxXsksxxIndex.js）：
     *   url: _path + '/kwgl/kscx_cxXsksxxIndex.html?doType=query'
     * 即查询与入口是同一个 Index 动作，只是多了 doType=query。
     */
    private static final String EXAM_QUERY_URL = S(42) + "?doType=query";

    /**
     * 从教务拉考试安排：进入考试页 → 按学年/学期查询 → 解析 → 落盘。
     *
     * 教务没公布考试时返回 0 场，调用方保留旧缓存，页面显示「暂无考试安排」。
     */
    public static Result syncExams(Context context) {
        try {
            ensureDumpDir(context);
            Resp menu = get(JWXT_MENU_URL);
            dump("menu.html", menu);
            if (menu.status == 302 || menu.status == 301 || menu.status == 303) {
                return Result.fail("还没登录教务");
            }
            if (menu.status != 200 || menu.body.contains("login_slogin")) {
                return Result.fail("教务会话已失效");
            }
            Resp page = get(JWXT + EXAM_URL);
            dump("exam_form.html", page);
            if (page.status != 200) return Result.fail("考试查询页 HTTP " + page.status);

            String year = selectedYear(page.body);
            String term = selectedTerm(page.body);
            List<String> years = scheduleYears(page.body, year, 2);
            List<String> terms = new ArrayList<>();
            if (!terms.contains(term)) terms.add(term);
            for (String t : new String[]{"3", "12", "16"}) if (!terms.contains(t)) terms.add(t);

            List<Models.Exam> exams = new ArrayList<>();
            boolean dumped = false;
            for (String y : years) {
                for (String t : terms) {
                    String form = "xnm=" + URLEncoder.encode(y) + "&xqm=" + URLEncoder.encode(t)
                            + "&_search=false&nd=0&queryModel.currentPage=1&queryModel.showCount=200"
                            + "&queryModel.sortName=&queryModel.sortOrder=asc";
                    Resp r = post(JWXT + EXAM_QUERY_URL, form);
                    if (r == null || TextUtils.isEmpty(r.body)) continue;
                    if (!dumped && y.equals(year) && t.equals(term)) {
                        dump("exam_result_" + sanitize(y) + "_" + sanitize(t) + ".json", r);
                        dumped = true;
                    }
                    // 1.9.4：正方对「不存在的 action 方法」也回 HTTP 200，体是一张 HTML 警告页
                    // （"请求的方法xxx在对象yyyAction中未定义"）。这种回包必须单独识别，
                    // 否则会被当成「查到 0 场」，端点写错也看不出来——这正是 1.9.3 那次漏掉的原因。
                    String broken = actionBroken(r.body);
                    if (broken != null) {
                        Log.w(TAG, "exam query hit broken action: " + broken);
                        return Result.fail("教务考试接口路径不对（服务端报「" + broken + "」）");
                    }
                    List<Models.Exam> parsed = parseExamRows(r.body);
                    Log.i(TAG, "exam try xnm=" + y + " xqm=" + t + " -> " + parsed.size() + " 场");
                    if (!parsed.isEmpty()) exams.addAll(parsed);
                }
            }
            exams = dedupeExams(exams);
            if (exams.isEmpty()) {
                return Result.fail("教务暂未返回考试安排（通常考前几周才公布）");
            }
            java.util.Collections.sort(exams, (a, b) -> Long.compare(a.timeMillis, b.timeMillis));
            new cn.ztu.campus.data.Repository(context).saveExams(exams, "教务系统");
            Result ok = new Result();
            ok.ok = true;
            ok.count = exams.size();
            ok.message = "已从教务同步 " + exams.size() + " 场考试";
            return ok;
        } catch (Exception exc) {
            return Result.fail("教务考试读取异常：" + exc.getClass().getSimpleName() + ": " + exc.getMessage());
        }
    }

    /**
     * 识别「正方 action 方法不存在」的伪成功回包：HTTP 200 + HTML 警告页。
     *
     * 这类回包以前会被当作「查到 0 条」静默吞掉，害得端点写错也查不出来。
     * 命中时把服务端那句话原样带回，写进同步结果里。
     *
     * @return 非 null 表示命中，值是服务端提示的原文（截断过）；正常 JSON 回 null
     */
    private static String actionBroken(String body) {
        if (TextUtils.isEmpty(body)) return null;
        String t = body.trim();
        // 真数据一定是 JSON；先看开头，别对 JSON 做字符串搜索。
        int brace = t.indexOf('{');
        int bracket = t.indexOf('[');
        boolean looksJson = (brace >= 0 && brace <= 2) || (bracket >= 0 && bracket <= 2);
        if (looksJson) return null;
        if (!t.contains("error_text0") && !t.contains("未定义")) return null;
        int start = t.indexOf("请求的方法");
        if (start < 0) return "action 未定义";
        int end = t.indexOf('<', start);
        String raw = end > start ? t.substring(start, end) : t.substring(start);
        raw = raw.trim();
        return raw.length() > 80 ? raw.substring(0, 80) : raw;
    }

    /** 解析教务考试表格：jqGrid 的 rows/items，字段名各校略有差异，全部按候选名取。 */
    private static List<Models.Exam> parseExamRows(String body) {
        List<Models.Exam> result = new ArrayList<>();
        if (TextUtils.isEmpty(body)) return result;
        try {
            String t = body.trim();
            int brace = t.indexOf('{');
            int bracket = t.indexOf('[');
            JSONArray rows = null;
            if (bracket >= 0 && (brace < 0 || bracket < brace)) {
                rows = new JSONArray(t.substring(bracket));
            } else if (brace >= 0) {
                JSONObject obj = new JSONObject(t.substring(brace));
                rows = obj.optJSONArray("rows");
                if (rows == null) rows = obj.optJSONArray("items");
            }
            if (rows == null) return result;
            for (int i = 0; i < rows.length(); i++) {
                JSONObject o = rows.optJSONObject(i);
                if (o == null) continue;
                String course = pick(o, "kcmc", "kcbm", "courseName");
                long time = examTimeOf(o);
                if (TextUtils.isEmpty(course) || time <= 0) continue;
                String type = pick(o, "ksmc", "ksxz", "ksfsmc", "ksmc_name");
                if (TextUtils.isEmpty(type)) type = "考试";
                String room = pick(o, "cdmc", "ksdd", "skdd", "jsmc");
                String seat = pick(o, "zwh", "zw", "seat");
                String note = pick(o, "bz", "ksbz");
                String id = "jwxt_exam_" + course + "_" + time;
                Models.Exam exam = new Models.Exam(id, course, type, time, room, seat, note);
                exam.endMillis = examEndOf(o);
                result.add(exam);
            }
        } catch (Exception ignored) { }
        return result;
    }

    /**
     * 考试结束时刻：kssj 常带时段区间（"09:00~11:00"），终点由 Times.parseExamEndMoment 解析；
     * 教务没给区间就返回 0，状态判定走默认时长（Times.examEndMillis），不编造结束时间。
     */
    private static long examEndOf(JSONObject o) {
        String date = pick(o, "ksrq", "ksdate", "rq", "examDate", "date");
        String clock = pick(o, "kssj", "kskssj", "startTime", "sksj", "examTime");
        return Times.parseExamEndMoment(date, clock);
    }

    /**
     * 考试时间：日期与开始时间通常分两个字段给（ksrq / kssj），也可能其中一个自带完整时间。
     *
     * 1.9.4 修正：原来先把 kssj 整体当完整时间解析，失败再退回 ksrq + kssj 拼接；
     * 而 kssj 常是 "09:00" 这种只有时分的形态，第一次必然失败、第二次也拼不出，
     * 最后只能落到 "yyyy-MM-dd" 那条固定 +8.5 小时的兜底——真实开考时刻被统一改成 08:30。
     * 现在把这段判定收进 data/Times.parseExamMoment（纯逻辑，有单测 TimesTest）。
     */
    private static long examTimeOf(JSONObject o) {
        String date = pick(o, "ksrq", "ksdate", "rq", "examDate", "date");
        String clock = pick(o, "kssj", "kskssj", "startTime", "sksj", "examTime");
        long moment = Times.parseExamMoment(date, clock);
        if (moment > 0) return moment;
        // 少数学校只给一个 "examTime" 毫秒/文本字段。
        for (String key : new String[]{"examTime", "kssjmc"}) {
            long v = parseTimeSafe(pick(o, key));
            if (v > 0) return v;
        }
        return 0;
    }

    private static long parseTimeSafe(String text) {
        if (TextUtils.isEmpty(text)) return 0;
        String value = text.trim().replace("/", "-").replace("T", " ");
        // 只给了日期时按 08:30 起考（教务上午第一场），并在提示里体现为「某日」。
        String[] patterns = {"yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd HH:mm", "yyyy-MM-dd", "MM-dd HH:mm"};
        for (String pattern : patterns) {
            try {
                java.text.SimpleDateFormat format =
                        new java.text.SimpleDateFormat(pattern, java.util.Locale.CHINA);
                format.setLenient(false);
                if (pattern.equals("MM-dd HH:mm")) {
                    format = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.CHINA);
                    value = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR) + "-" + value;
                }
                java.util.Date date = format.parse(value);
                if (date != null) {
                    long ms = date.getTime();
                    if (pattern.equals("yyyy-MM-dd")) ms += 8.5 * 60 * 60 * 1000;
                    return ms;
                }
            } catch (Exception ignored) { }
        }
        return 0;
    }

    private static List<Models.Exam> dedupeExams(List<Models.Exam> exams) {
        java.util.LinkedHashMap<String, Models.Exam> unique = new java.util.LinkedHashMap<>();
        for (Models.Exam exam : exams) {
            if (!unique.containsKey(exam.id)) unique.put(exam.id, exam);
        }
        return new ArrayList<>(unique.values());
    }

    private static void Repository_save(Context context, List<Models.Grade> grades, String semester) {
        new cn.ztu.campus.data.Repository(context).saveGrades(grades, semester);
    }

    private static void ensureDumpDir(Context context) {
        if (!BuildConfig.DEBUG) { dumpDir = null; return; }
        try {
            File f = new File(context.getFilesDir(), "jwxt_dump");
            if (!f.exists()) f.mkdirs();
            dumpDir = f;
        } catch (Exception ignored) {
            dumpDir = null;
        }
    }

    private static void dump(String name, Resp resp) {
        if (!BuildConfig.DEBUG || dumpDir == null || resp == null) return;
        try {
            File f = new File(dumpDir, name);
            FileOutputStream out = new FileOutputStream(f);
            out.write(("STATUS " + resp.status + "\n\n" + (resp.body == null ? "" : resp.body))
                    .getBytes(StandardCharsets.UTF_8));
            out.close();
            Log.i(TAG, "dump -> " + f.getAbsolutePath() + " (status=" + resp.status
                    + ", " + (resp.body == null ? 0 : resp.body.length()) + " bytes)");
        } catch (Exception ignored) {
            Log.w(TAG, "dump fail: " + ignored.getMessage());
        }
    }

    private static String sanitize(String s) {
        return (s == null ? "" : s).replaceAll("[^0-9A-Za-z_-]", "_");
    }

    /* ---------------- 课表（教务为准） ---------------- */

    /** 从教务拉课表：菜单找课表入口 → 学年/学期查询 → 解析表格 → 写缓存。 */
    public static Result syncSchedule(Context context) {
        return syncSchedule(context, true);
    }

    /** @param full false 时只查当前教学学期，避免 12 次历史学期请求。 */
    public static Result syncSchedule(Context context, boolean full) {
        try {
            ensureDumpDir(context);
            Resp menu = get(JWXT_MENU_URL);
            dump("menu.html", menu);
            if (menu.status == 302 || menu.status == 301 || menu.status == 303) {
                return Result.fail("还没登录教务");
            }
            if (menu.status != 200 || menu.body.contains("login_slogin")) {
                return Result.fail("教务会话已失效");
            }
            String kbUrl = findScheduleUrl(menu.body);
            if (kbUrl == null) return Result.fail("教务菜单里没找到课表入口");

            Resp page = get(JWXT + kbUrl);
            dump("schedule_form.html", page);
            List<String> terms = findTerms(page.body);

            cn.ztu.campus.data.Repository repo = new cn.ztu.campus.data.Repository(context);
            List<Models.Course> courses = new ArrayList<>();
            String year = selectedYear(page.body);
            String defaultTerm = selectedTerm(page.body);

            // 表单默认项往往是「选课学期」（课表页默认第二学期 12），并非当前教学学期（3）。
            // 依次尝试各学期：每个有课的学期都独立缓存（供学期切换），不再只取一个。
            List<String> order = new ArrayList<>();
            if (!order.contains(defaultTerm)) order.add(defaultTerm);
            for (String t : terms) if (!order.contains(t)) order.add(t);
            for (String t : new String[]{"3", "12", "16"}) if (!order.contains(t)) order.add(t);

            // 学年下拉里有历年选项（实测 2012-2031）。往前多取几年，
            // 学期切换才拿得到真实历史课表，而不是只有当前学年三格空壳。
            List<String> years = full
                    ? scheduleYears(page.body, year, SCHEDULE_HISTORY_YEARS)
                    : java.util.Collections.singletonList(year);
            if (!full) {
                // 轻量模式只保留当前教学学期（没有记录时退回表单默认学期）。
                cn.ztu.campus.data.Repository repo0 = new cn.ztu.campus.data.Repository(context);
                String teaching = repo0.teachingSemester();
                String pick = defaultTerm;
                if (teaching != null && teaching.contains("-")) {
                    String[] parts = teaching.split("-");
                    if (parts.length >= 3) pick = parts[2];
                }
                order.clear();
                order.add(pick);
            }
            List<String> available = new ArrayList<>();
            for (String y : years) {
                for (String t : order) {
                    String s = semesterKeyOf(y, t);
                    if (!available.contains(s)) available.add(s);
                }
            }

            String term = defaultTerm;
            String semester = semesterKeyOf(year, defaultTerm);
            Resp posted = null;
            Resp primaryPosted = null;
            for (String y : years) {
                for (String candidate : order) {
                    String form = "xnm=" + URLEncoder.encode(y) + "&xqm=" + URLEncoder.encode(candidate)
                            + "&kzlx=ck&xsdm=&kclbdm=&kclxdm=";
                    Resp r = post(JWXT + SCHEDULE_QUERY_URL, form);
                    // 只给教学学年存抓包，历史学年不覆盖调试题材
                    if (y.equals(year)) dump("schedule_result_" + sanitize(candidate) + ".json", r);
                    List<Models.Course> parsed = parseScheduleTable(r.body);
                    Log.i(TAG, "schedule try xnm=" + y + " xqm=" + candidate + " -> " + parsed.size() + " 门");
                    if (!parsed.isEmpty()) {
                        String sem = semesterKeyOf(y, candidate);
                        repo.saveCoursesForSemester(sem, parsed, "教务系统");
                        if (primaryPosted == null) {
                            term = candidate;
                            semester = sem;
                            courses = parsed;
                            primaryPosted = r;
                        }
                    }
                    if (posted == null) posted = r;
                }
            }
            // 即使某学期暂无课，也列入可切换列表（切换后显示空课表）。
            repo.saveAvailableSemesters(available);
            // 教学学期指针 = 真正查到课的那个学期（表单默认的 12 是「选课学期」，不是教学学期）。
            repo.saveTeachingSemester(courses.isEmpty() ? semesterKeyOf(year, defaultTerm) : semester);
            // 调试题材固定存「真正有课的那份」，不是第一个候选（12 是选课学期，常为空）。
            if (primaryPosted != null) dump("schedule_result.json", primaryPosted);
            else if (posted != null) dump("schedule_result.json", posted);
            Log.i(TAG, "schedule selected year=" + year + " term=" + term + " -> " + semester);

            // 身份：教务 xsxx 里就有姓名/班级/专业/学号，登录一次即自动写入，
            // 「我的」页面不需要用户再手填，也不会显示任何虚构身份。
            try {
                Resp identitySource = primaryPosted != null ? primaryPosted : posted;
                if (identitySource != null) saveIdentityFromSchedule(context, identitySource.body);
                if (primaryPosted == null) saveIdentityFromSchedule(context, page.body);
            } catch (Exception exc) {
                Log.w(TAG, "身份写入异常：" + exc.getClass().getSimpleName() + ": " + exc.getMessage());
            }

            // 作息时间（节次→起止时间）：按校区 xqh_id 取，替换 APP 里原先硬编码的五个时间段。
            try {
                Resp base = primaryPosted != null ? primaryPosted : posted;
                String xqhId = base == null ? "" : scheduleCampusId(base.body);
                if (TextUtils.isEmpty(xqhId)) xqhId = scheduleCampusId(page.body);
                List<Models.SectionTime> times = fetchSectionTimes(year, term, xqhId);
                if (!times.isEmpty()) {
                    repo.saveSectionTimes(times);
                    Log.i(TAG, "作息时间表 " + times.size() + " 节 (xqh_id=" + xqhId + ")");
                } else {
                    Log.w(TAG, "作息时间表为空 (xqh_id=" + xqhId + ")，时间段将回退为空");
                }
            } catch (Exception exc) {
                Log.w(TAG, "作息时间表读取异常：" + exc.getClass().getSimpleName() + ": " + exc.getMessage());
            }

            if (courses.isEmpty()) {
                courses = parseScheduleTable(primaryPosted == null
                        ? (posted == null ? "" : posted.body) : primaryPosted.body);
            }
            if (courses.isEmpty()) {
                courses = parseScheduleTable(page.body);
            }
            if (courses.isEmpty()) {
                // 列表式没解析出来，退回网格式课表（节次×星期）
                courses = buildScheduleFromGrid(page.body);
            }
            if (courses.isEmpty()) {
                return Result.fail("教务课表查询返回 0 门（可能学期未开放或页面结构变化）");
            }
            repo.saveCourses(courses, "教务系统", semester);
            Result ok = new Result();
            ok.ok = true;
            ok.count = courses.size();
            ok.semester = semester;
            ok.message = "已从教务同步课表 " + courses.size() + " 门";
            return ok;
        } catch (Exception exc) {
            return Result.fail("教务课表读取异常：" + exc.getClass().getSimpleName() + ": " + exc.getMessage());
        }
    }

    private static String findScheduleUrl(String menuHtml) {
        // 顶部导航确认：个人课表查询 -> /jwglxt/kbcx/xskbcx_cxXskbcxIndex.html?gnmkdm=N253508
        return SCHEDULE_URL;
    }

    /* ---------------- 作息时间表（节次→起止时间） ---------------- */

    /** 从课表 JSON（kbList 或 xsxx）里取校区号 xqh_id；作息时间按校区不同。 */
    private static String scheduleCampusId(String body) {
        if (TextUtils.isEmpty(body)) return "";
        try {
            String t = body.trim();
            if (t.startsWith("{")) {
                JSONObject obj = new JSONObject(t);
                JSONArray kb = obj.optJSONArray("kbList");
                if (kb != null) {
                    for (int i = 0; i < kb.length(); i++) {
                        String v = kb.optJSONObject(i) == null ? "" : kb.optJSONObject(i).optString("xqh_id", "").trim();
                        if (!v.isEmpty()) return v;
                    }
                }
                JSONObject xsxx = obj.optJSONObject("xsxx");
                if (xsxx != null) {
                    String v = xsxx.optString("xqh_id", "").trim();
                    if (!v.isEmpty()) return v;
                }
            }
        } catch (Exception ignored) { }
        return "";
    }

    /** 拉取教务作息表并解析为节次→起止时间。 */
    private static List<Models.SectionTime> fetchSectionTimes(String year, String term, String xqhId) {
        List<Models.SectionTime> result = new ArrayList<>();
        try {
            String form = "xnm=" + URLEncoder.encode(year)
                    + "&xqm=" + URLEncoder.encode(term)
                    + "&xqh_id=" + URLEncoder.encode(xqhId == null ? "" : xqhId);
            Resp posted = post(JWXT + SCHEDULE_SECTION_TIME_URL, form);
            dump("schedule_section_time.json", posted);
            result = parseSectionTimes(posted.body);
        } catch (Exception exc) {
            Log.w(TAG, "fetchSectionTimes exception: " + exc.getMessage());
        }
        return result;
    }

    /** 解析节次时间数组：优先字段 qssj/jssj，节次号取 jc/djjc/xh，缺失则按顺序号。 */
    static List<Models.SectionTime> parseSectionTimes(String body) {
        List<Models.SectionTime> result = new ArrayList<>();
        if (TextUtils.isEmpty(body)) return result;
        String t = body.trim();
        JSONArray arr = null;
        try {
            if (t.startsWith("[")) {
                arr = new JSONArray(t);
            } else if (t.startsWith("{")) {
                JSONObject obj = new JSONObject(t);
                for (String key : new String[]{"rows", "items", "list", "data", "kbrjc", "result"}) {
                    Object v = obj.opt(key);
                    if (v instanceof JSONArray) { arr = (JSONArray) v; break; }
                }
            }
        } catch (Exception ignored) { }
        if (arr == null) return result;

        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            String start = firstNonEmpty(o, "qssj", "startTime", "start", "kssj", "sksj");
            String end = firstNonEmpty(o, "jssj", "endTime", "end", "jzxsj");
            if (start.isEmpty() && end.isEmpty()) continue;
            // 节次号：实测 jcmc 是字符串 "1".."14"（不是数字），所以先按字符串取再转，
            // 否则 optInt 会静默回落到数组下标（碰巧 1 起顺序正确，一旦乱序就错）。
            int jc = parseIntSafe(o.optString("jcmc", ""), -1);
            if (jc <= 0) jc = parseIntSafe(o.optString("jc", ""), -1);
            if (jc <= 0) jc = parseIntSafe(o.optString("djjc", ""), -1);
            if (jc <= 0) jc = parseIntSafe(o.optString("xh", ""), -1);
            if (jc <= 0) jc = i + 1;
            result.add(new Models.SectionTime(jc, start, end));
        }
        return result;
    }

    private static String firstNonEmpty(JSONObject o, String... keys) {
        for (String key : keys) {
            String v = o.optString(key, "").trim();
            if (!v.isEmpty() && !"null".equals(v)) return v;
        }
        return "";
    }

    /** 列表式课表：课程名称 / 上课时间 / 上课地点 / 教师。 */
    static List<Models.Course> parseScheduleTable(String html) {
        List<Models.Course> result = new ArrayList<>();
        if (TextUtils.isEmpty(html)) return result;

        JSONArray kb = jsonArrayField(html, "kbList");
        if (kb != null) {
            for (int i = 0; i < kb.length(); i++) {
                try {
                    JSONObject o = kb.optJSONObject(i);
                    if (o == null) continue;
                    String name = o.optString("kcmc", "").trim();
                    if (name.isEmpty()) continue;
                    String teacher = o.optString("xm", "").trim();
                    String room = o.optString("cdmc", "").trim();
                    String campus = o.optString("xqmc", "").trim();
                    String place = room.isEmpty() ? campus : (campus.isEmpty() ? room : campus + " " + room);
                    int day = Math.max(1, Math.min(7, parseIntSafe(o.optString("xqj", "1"), 1)));
                    String jc = o.optString("jc", "");
                    int startSection = sectionStartOf(jc);
                    int endSection = sectionEndOf(jc, startSection);
                    int section = Math.max(0, Math.min(4, (startSection - 1) / 2));
                    String zcd = o.optString("zcd", "");
                    int[] weeks = weeksRangeOf(zcd);
                    Models.Course c = new Models.Course("jwxt_" + i + "_" + name, name, teacher, place,
                            day, section, weeks[0], weeks[1], i % 6, false);
                    c.startSection = startSection;
                    c.endSection = Math.max(startSection, endSection);
                    c.weeksText = cleanWeeks(zcd);
                    c.oddEven = oddEvenOf(zcd);
                    result.add(c);
                } catch (Exception ignored) { }
            }
            if (!result.isEmpty()) return result;
        }

        Matcher tm = Pattern.compile("<table[^>]*>(.*?)</table>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE).matcher(html);
        while (tm.find()) {
            String body = tm.group(1);
            if (!body.contains("课程") || !(body.contains("节") || body.contains("星期"))) continue;

            List<List<String>> rows = new ArrayList<>();
            Matcher rm = Pattern.compile("<tr[^>]*>(.*?)</tr>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE).matcher(body);
            while (rm.find()) {
                List<String> cells = new ArrayList<>();
                Matcher cm = Pattern.compile("<t[dh][^>]*>(.*?)</t[dh]>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE)
                        .matcher(rm.group(1));
                while (cm.find()) cells.add(stripTags(cm.group(1)));
                if (!cells.isEmpty()) rows.add(cells);
            }
            if (rows.size() < 2) continue;

            int nameCol = -1, timeCol = -1, placeCol = -1, teacherCol = -1;
            int headerIndex = -1;
            for (int i = 0; i < rows.size() && nameCol < 0; i++) {
                List<String> head = rows.get(i);
                for (int c = 0; c < head.size(); c++) {
                    String h = head.get(c);
                    if (nameCol < 0 && h.contains("课程名称")) nameCol = c;
                    if (timeCol < 0 && (h.contains("上课时间") || h.contains("时间"))) timeCol = c;
                    if (placeCol < 0 && (h.contains("上课地点") || h.contains("地点") || h.contains("教室"))) placeCol = c;
                    if (teacherCol < 0 && (h.contains("教师") || h.contains("老师"))) teacherCol = c;
                }
                if (nameCol >= 0) {
                    headerIndex = i;
                    break;
                }
            }
            if (nameCol < 0 || timeCol < 0) {
                if (!rows.isEmpty()) Log.i(TAG, "schedule headers: " + String.join(" | ", rows.get(0)));
                continue;
            }

            for (int i = headerIndex + 1; i < rows.size(); i++) {
                List<String> cells = rows.get(i);
                if (cells.size() <= Math.max(nameCol, timeCol)) continue;
                String name = cells.get(nameCol).trim();
                String timeText = cells.get(timeCol);
                if (name.isEmpty() || name.contains("课程名称")) continue;

                int day = dayOfWeek(timeText);
                int[] sections = sectionsOf(timeText);
                int[] weeks = weeksOf(timeText);
                if (day < 1) continue;
                String place = placeCol >= 0 && cells.size() > placeCol ? cells.get(placeCol).trim() : "";
                String teacher = teacherCol >= 0 && cells.size() > teacherCol ? cells.get(teacherCol).trim() : "";

                int startSection = sections[0];
                int section = Math.max(0, Math.min(4, (startSection - 1) / 2));
                result.add(new Models.Course("jwxt_" + result.size() + "_" + name, name, teacher, place,
                        day, section, weeks[0], weeks[1], result.size() % 6, false));
            }
            if (!result.isEmpty()) return result;
        }
        return result;
    }

    /** 网格式课表（节次×星期）作为兜底。 */
    static List<Models.Course> buildScheduleFromGrid(String html) {
        List<Models.Course> result = new ArrayList<>();
        if (TextUtils.isEmpty(html)) return result;
        Matcher tm = Pattern.compile("<table[^>]*id=[\"']kbtable[\"'][^>]*>(.*?)</table>",
                Pattern.DOTALL | Pattern.CASE_INSENSITIVE).matcher(html);
        if (!tm.find()) return result;
        Matcher rm = Pattern.compile("<tr[^>]*>(.*?)</tr>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE).matcher(tm.group(1));
        int sectionRow = 0;
        while (rm.find()) {
            sectionRow++;
            List<String> cells = new ArrayList<>();
            Matcher cm = Pattern.compile("<td[^>]*>(.*?)</td>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE)
                    .matcher(rm.group(1));
            while (cm.find()) cells.add(stripTags(cm.group(1)));
            // 第 0 列是节次文字，其余 7 列对应周一..周日
            for (int day = 1; day <= Math.min(7, cells.size() - 1); day++) {
                String text = cells.get(day);
                if (TextUtils.isEmpty(text) || text.length() < 2) continue;
                String[] lines = cells.get(day).split("\\s{2,}|\\n");
                String name = lines.length > 0 ? lines[0].trim() : "";
                if (name.isEmpty()) continue;
                String teacher = lines.length > 1 ? lines[1].trim() : "";
                String place = lines.length > 2 ? lines[2].trim() : "";
                int section = Math.max(0, Math.min(4, (Math.max(1, sectionRow) - 1) / 2));
                result.add(new Models.Course("jwxtgrid_" + result.size() + "_" + name, name, teacher, place,
                        day, section, 1, 18, result.size() % 6, false));
            }
        }
        return result;
    }

    private static int dayOfWeek(String text) {
        String[] names = {"一", "二", "三", "四", "五", "六", "日", "天"};
        for (int i = 0; i < names.length; i++) {
            if (text.contains("星期" + names[i]) || text.contains("周" + names[i])) return Math.min(7, i + 1);
        }
        return -1;
    }

    private static int[] sectionsOf(String text) {
        Matcher m = Pattern.compile("第?\\s*(\\d{1,2})\\s*-\\s*(\\d{1,2})\\s*节").matcher(text);
        if (m.find()) {
            return new int[]{parseIntSafe(m.group(1), 1), parseIntSafe(m.group(2), 2)};
        }
        Matcher single = Pattern.compile("第?\\s*(\\d{1,2})\\s*节").matcher(text);
        if (single.find()) {
            int s = parseIntSafe(single.group(1), 1);
            return new int[]{s, s + 1};
        }
        return new int[]{1, 2};
    }

    private static int[] weeksOf(String text) {
        Matcher m = Pattern.compile("(\\d{1,2})\\s*-\\s*(\\d{1,2})\\s*周").matcher(text);
        if (m.find()) {
            return new int[]{parseIntSafe(m.group(1), 1), parseIntSafe(m.group(2), 18)};
        }
        Matcher single = Pattern.compile("(\\d{1,2})\\s*周").matcher(text);
        if (single.find()) {
            int w = parseIntSafe(single.group(1), 1);
            return new int[]{w, w};
        }
        return new int[]{1, 18};
    }

    private static int parseIntSafe(String text, int fallback) {
        try {
            return Integer.parseInt(text.trim());
        } catch (Exception ignored) {
            return fallback;
        }
    }

    /* ---------------- HTML 解析 ---------------- */

    private static String findGradeUrl(String menuHtml) {
        // 顶部导航确认：学生成绩查询 -> /jwglxt/cjcx/cjcx_cxDgXscj.html?gnmkdm=N305005
        return GRADE_URL;
    }

    /** 正方本学期选项：3=第一学期，12=第二学期；也兼容 1/2 与 秋/春 文案。 */
    private static List<String> findTerms(String html) {
        List<String> out = new ArrayList<>();
        Pattern p = Pattern.compile("value=[\"'](3|12|1|2)[\"'][^>]*>([^<]*)<");
        Matcher m = p.matcher(html);
        while (m.find()) {
            String label = m.group(2);
            if (label.contains("学") || label.contains("秋") || label.contains("春") || label.contains("学期")) {
                String code = m.group(1);
                if (!out.contains(code)) out.add(code);
            }
        }
        if (out.isEmpty()) {
            out.add("3");   // 秋季
            out.add("12");  // 春季
        }
        return out;
    }


    /** term: 正方学期码 3=第一学期(秋), 12=第二学期(春), 16=第三学期(短)。 */
    private static String semesterKeyOf(String year, String term) {
        int y = parseIntSafe(year, 2026);
        String part;
        if ("12".equals(term) || "2".equals(term)) part = "2";
        else if ("16".equals(term)) part = "3";
        else part = "1";
        return y + "-" + (y + 1) + "-" + part;
    }

    /** 往前同步几个学年的课表（含当前学年）。 */
    private static final int SCHEDULE_HISTORY_YEARS = 4;
    /** 成绩往前同步几个学年（含当前学年）。 */
    private static final int GRADE_HISTORY_YEARS = 4;

    /**
     * 课表表单里的学年候选：当前学年 + 更早的学年，最多 max 个。
     * 下拉框选项文字形如 "2026-2027"，value 是起始年 4 位。
     */
    private static List<String> scheduleYears(String html, String current, int max) {
        List<String> out = new ArrayList<>();
        if (!TextUtils.isEmpty(current)) out.add(current);
        int base = parseIntSafe(current, 2026);
        // 实测表单：<option value="2026" selected>2026-2027</option>
        // value 是起始年，选项文字才是 "2026-2027"，所以按「选项文字含 4-4」来筛。
        List<Integer> starts = new ArrayList<>();
        Matcher m = Pattern.compile("<option[^>]*value=[\"'](\\d{4})[\"'][^>]*>\\s*(\\d{4})-(\\d{4})\\s*<")
                .matcher(html);
        while (m.find()) {
            int y = parseIntSafe(m.group(1), -1);
            if (y > 0 && y <= base && !starts.contains(y)) starts.add(y);
        }
        starts.sort((a, b) -> b - a);
        for (Integer y : starts) {
            String v = String.valueOf(y);
            if (!out.contains(v)) out.add(v);
            if (out.size() >= max) break;
        }
        return out;
    }

    /** 表单里当前选中的学年代码（4 位）。 */
    private static String selectedYear(String html) {
        Matcher m = Pattern.compile("<option[^>]*value=[\"'](\\d{4})[\"'][^>]*selected[^>]*>").matcher(html);
        if (m.find()) return m.group(1);
        Matcher any = Pattern.compile("<select[^>]*name=[\"']xnm[\"'][^>]*>.*?<option[^>]*value=[\"'](\\d{4})[\"']", Pattern.DOTALL).matcher(html);
        if (any.find()) return any.group(1);
        return "2026";
    }

    /** 表单里当前选中的学期代码（3/12/16）。 */
    private static String selectedTerm(String html) {
        Matcher m = Pattern.compile("<option[^>]*value=[\"'](\\d{1,2})[\"'][^>]*selected[^>]*>").matcher(html);
        if (m.find()) return m.group(1);
        return "3";
    }

    /** 从 JSON 文本里取 key 对应的数组；body 本身是数组时直接返回。 */
    private static JSONArray jsonArrayField(String body, String... keys) {
        if (TextUtils.isEmpty(body)) return null;
        try {
            String t = body.trim();
            if (t.startsWith("[")) return new JSONArray(t);
            if (t.startsWith("{")) {
                JSONObject obj = new JSONObject(t);
                for (String key : keys) {
                    Object v = obj.opt(key);
                    if (v instanceof JSONArray) return (JSONArray) v;
                }
            }
        } catch (Exception ignored) { }
        return null;
    }

    /**
     * 成绩文本 → 数值分。只接受真实数字：等级制（优/良/合格/通过）返回 0，
     * 表示「无数值成绩」，由界面原样显示文本，绝不折算成分数。
     */
    private static int numericScore(String text) {
        if (text == null) return 0;
        String s = text.trim();
        if (s.isEmpty()) return 0;
        // 特判「100」「86.5」这类；含非数字字符（等级制）一律当没有数值。
        if (!s.matches("^-?\\d+(\\.\\d+)?$")) return 0;
        try { return (int) Math.round(Double.parseDouble(s)); } catch (Exception ignored) { return 0; }
    }

    /** 文本 → double；空串或非数值返回 fallback（用于 jd / pscj / qmcj 这类可为空的字段）。 */
    private static double numericOr(String text, double fallback) {
        if (text == null) return fallback;
        String s = text.trim();
        if (s.isEmpty() || "null".equalsIgnoreCase(s)) return fallback;
        try { return Double.parseDouble(s); } catch (Exception ignored) { return fallback; }
    }

    private static double parseDoubleSafe(String text) {
        if (text == null) return 0;
        String s = text.trim().replaceAll("[^0-9.]", "");
        if (s.isEmpty()) return 0;
        try { return Double.parseDouble(s); } catch (Exception ignored) { return 0; }
    }

    /** 节次文本 "1-2" / "3-4" / "1" → 起始节。 */
    private static int sectionStartOf(String jc) {
        Matcher m = Pattern.compile("(\\d{1,2})\\s*-\\s*(\\d{1,2})").matcher(jc);
        if (m.find()) return parseIntSafe(m.group(1), 1);
        Matcher single = Pattern.compile("(\\d{1,2})").matcher(jc);
        if (single.find()) return parseIntSafe(single.group(1), 1);
        return 1;
    }

    private static int sectionEndOf(String jc, int fallback) {
        Matcher m = Pattern.compile("(\\d{1,2})\\s*-\\s*(\\d{1,2})").matcher(jc);
        if (m.find()) return parseIntSafe(m.group(2), fallback);
        return fallback;
    }

    /**
     * 周次文本 → [起, 止]，支持多段与单周：
     * "1-16周" → [1,16]；"1-12周,14-16周" → [1,16]；"第9周" → [9,9]。
     * 多段时取所有段的最小起点与最大终点，跨段周次靠 weeksText 精确判定。
     */
    private static int[] weeksRangeOf(String zcd) {
        String s = zcd == null ? "" : zcd.replaceAll("[^0-9\\-,]", "");
        int from = Integer.MAX_VALUE, to = Integer.MIN_VALUE;
        Matcher m = Pattern.compile("(\\d{1,2})\\s*-\\s*(\\d{1,2})").matcher(s);
        while (m.find()) {
            int a = parseIntSafe(m.group(1), 1);
            int b = parseIntSafe(m.group(2), a);
            from = Math.min(from, a);
            to = Math.max(to, b);
        }
        if (from != Integer.MAX_VALUE) return new int[]{from, to};
        Matcher n = Pattern.compile("(\\d{1,2})").matcher(s);
        while (n.find()) {
            int w = parseIntSafe(n.group(1), 1);
            from = Math.min(from, w);
            to = Math.max(to, w);
        }
        if (from != Integer.MAX_VALUE) return new int[]{from, to};
        return new int[]{1, 18};
    }

    /** 单双周：1=单，2=双，0=每周。 */
    private static int oddEvenOf(String zcd) {
        if (zcd == null) return 0;
        if (zcd.contains("单")) return 1;
        if (zcd.contains("双")) return 2;
        return 0;
    }

    /**
     * 周次展示文本：把教务的 "1-16周" / "1-12周,14-16周" / "第9周" / "11-15周(单)"
     * 统一成 Models.Course.activeInWeek 能吃下的 "1-16" / "1-12,14-16" / "9" / "11-15"。
     * 单双周另存 oddEven，这里只留数字与逗号。
     */
    private static String cleanWeeks(String zcd) {
        if (zcd == null) return "";
        String s = zcd.replace("（单）", "").replace("（双）", "")
                .replace("(单)", "").replace("(双)", "")
                .replace("单周", "").replace("双周", "")
                .replace("周", "")
                .replace("第", "")
                .replace("，", ",")
                .replaceAll("\\s+", "");
        // 只保留数字、短横与逗号，去掉 "第" 之类的残留
        s = s.replaceAll("[^0-9\\-,]", "");
        // 去空段与重复逗号
        StringBuilder sb = new StringBuilder();
        for (String part : s.split(",")) {
            String p = part.trim();
            if (p.isEmpty()) continue;
            if (sb.length() > 0) sb.append(',');
            sb.append(p);
        }
        return sb.toString();
    }

    /** 按表头定位列名后逐行解析；解析不到就返回空。 */
    static List<Models.Grade> parseGradeTable(String html, String semester) {
        List<Models.Grade> result = new ArrayList<>();
        if (TextUtils.isEmpty(html)) return result;

        JSONArray items = jsonArrayField(html, "items", "rows", "list", "data");
        if (items != null) {
            for (int i = 0; i < items.length(); i++) {
                try {
                    JSONObject o = items.optJSONObject(i);
                    if (o == null) continue;
                    String name = o.optString("kcmc", "").trim();
                    if (name.isEmpty()) name = o.optString("kch", "").trim();
                    if (name.isEmpty()) continue;
                    double credit = parseDoubleSafe(o.optString("xf", ""));
                    // 原始成绩文本原样保留：教务给「优/合格」时不再折成 90/60 分。
                    String scoreText = o.optString("bfzcj", "").trim();
                    if (scoreText.isEmpty()) scoreText = o.optString("cj", "").trim();
                    if (scoreText.isEmpty()) scoreText = o.optString("zscj", "").trim();
                    int score = numericScore(scoreText);
                    // 课程性质与考核方式是两个字段，不能互相顶替。
                    String type = o.optString("kcxzmc", "").trim();
                    if (type.isEmpty()) type = o.optString("kclbmc", "").trim();
                    if (type.isEmpty()) type = "课程";
                    String examType = o.optString("ksxz", "").trim();
                    if (examType.isEmpty()) examType = o.optString("ksxzmc", "").trim();
                    Models.Grade grade = new Models.Grade(semester, name, type, credit, score);
                    grade.scoreText = scoreText;
                    grade.examType = examType;
                    grade.schoolPoint = numericOr(o.optString("jd", ""), -1);
                    grade.creditPoint = numericOr(o.optString("xfjd", ""), -1);
                    grade.usualScore = numericOr(o.optString("pscj", ""), -1);
                    grade.finalScore = numericOr(o.optString("qmcj", ""), -1);
                    grade.rank = o.optString("pm", "").trim();
                    result.add(grade);
                } catch (Exception ignored) { }
            }
            if (!result.isEmpty()) return result;
        }

        Pattern table = Pattern.compile("<table[^>]*>(.*?)</table>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
        Matcher tm = table.matcher(html);
        while (tm.find()) {
            String body = tm.group(1);
            if (!body.contains("课程") && !body.contains("成绩")) continue;
            List<List<String>> rows = new ArrayList<>();
            Matcher rm = Pattern.compile("<tr[^>]*>(.*?)</tr>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE).matcher(body);
            while (rm.find()) {
                List<String> cells = new ArrayList<>();
                Matcher cm = Pattern.compile("<t[dh][^>]*>(.*?)</t[dh]>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE)
                        .matcher(rm.group(1));
                while (cm.find()) cells.add(stripTags(cm.group(1)));
                if (!cells.isEmpty()) rows.add(cells);
            }
            if (rows.size() < 2) continue;

            int nameCol = -1, creditCol = -1, scoreCol = -1, typeCol = -1, pointCol = -1, examCol = -1, rankCol = -1;
            for (int i = 0; i < rows.size() && nameCol < 0; i++) {
                List<String> head = rows.get(i);
                for (int c = 0; c < head.size(); c++) {
                    String h = head.get(c);
                    if (nameCol < 0 && (h.contains("课程名称") || h.equals("课程"))) nameCol = c;
                    if (creditCol < 0 && h.contains("学分")) creditCol = c;
                    if (scoreCol < 0 && (h.contains("成绩") || h.contains("总评"))) scoreCol = c;
                    if (typeCol < 0 && (h.contains("性质") || h.contains("类别"))) typeCol = c;
                    if (pointCol < 0 && h.contains("绩点")) pointCol = c;
                    if (examCol < 0 && (h.contains("考核") || h.contains("考试方式"))) examCol = c;
                    if (rankCol < 0 && h.contains("排名")) rankCol = c;
                }
                if (nameCol >= 0) {
                    rows = rows.subList(i + 1, rows.size());
                    break;
                }
            }
            if (nameCol < 0 || scoreCol < 0) {
                if (!rows.isEmpty()) Log.i(TAG, "grade headers: " + String.join(" | ", rows.get(0)));
                continue;
            }

            for (List<String> cells : rows) {
                if (cells.size() <= Math.max(nameCol, scoreCol)) continue;
                String name = cells.get(nameCol).trim();
                if (name.isEmpty() || name.contains("课程名称")) continue;
                // 教务成绩列可能是数字也可能是「优/合格」，原样保留，不折算。
                String scoreText = cells.get(scoreCol).trim();
                if (scoreText.isEmpty() || "—".equals(scoreText) || "-".equals(scoreText)) continue;
                double credit = 0;
                if (creditCol >= 0 && cells.size() > creditCol) {
                    String creditText = cells.get(creditCol).replaceAll("[^0-9.]", "");
                    if (!creditText.isEmpty()) {
                        try {
                            credit = Double.parseDouble(creditText);
                        } catch (Exception ignored) { }
                    }
                }
                String type = typeCol >= 0 && cells.size() > typeCol ? cells.get(typeCol).trim() : "课程";
                if (type.isEmpty()) type = "课程";
                Models.Grade grade = new Models.Grade(semester, name, type, credit, numericScore(scoreText));
                grade.scoreText = scoreText;
                if (examCol >= 0 && cells.size() > examCol) grade.examType = cells.get(examCol).trim();
                if (pointCol >= 0 && cells.size() > pointCol) {
                    String pointText = cells.get(pointCol).replaceAll("[^0-9.]", "");
                    if (!pointText.isEmpty()) {
                        try {
                            grade.schoolPoint = Double.parseDouble(pointText);
                        } catch (Exception ignored) { }
                    }
                }
                // 排名原样保留（可能是 "3" 也可能是 "3/45"），不做数值清洗。
                if (rankCol >= 0 && cells.size() > rankCol) grade.rank = cells.get(rankCol).trim();
                result.add(grade);
            }
            if (!result.isEmpty()) return result;
        }
        return result;
    }

    /* ---------------- 仅调试：用真实抓包样本回归解析器 ---------------- */

    /**
     * 丢掉 dump() 写文件时加的 "STATUS 200\n\n" 头，拿到纯响应体。
     * 抓包样本被直接 push 回设备时，解析器拿到的就是这种带头文本。
     */
    public static String stripDump(String raw) {
        if (raw == null) return "";
        String s = raw.startsWith("\ufeff") ? raw.substring(1) : raw;
        if (s.startsWith("STATUS ")) {
            int eol = s.indexOf('\n');
            if (eol > 0) {
                s = s.substring(eol + 1);
                while (s.startsWith("\r") || s.startsWith("\n")) s = s.substring(1);
            }
        }
        return s;
    }

    /** 仅调试：用真实样本回归课表解析（含 BOM 与 STATUS 头）。 */
    public static List<Models.Course> parseScheduleForTest(String raw) {
        return BuildConfig.DEBUG ? parseScheduleTable(stripDump(raw)) : new ArrayList<Models.Course>();
    }

    /** 仅调试：用真实样本回归成绩解析。 */
    public static List<Models.Grade> parseGradesForTest(String raw, String semester) {
        return BuildConfig.DEBUG ? parseGradeTable(stripDump(raw), semester) : new ArrayList<Models.Grade>();
    }

    /** 仅调试：用真实样本回归节次时间解析。 */
    public static List<Models.SectionTime> parseSectionTimesForTest(String raw) {
        return BuildConfig.DEBUG ? parseSectionTimes(stripDump(raw)) : new ArrayList<Models.SectionTime>();
    }

    private static String stripTags(String html) {
        return html.replaceAll("<[^>]+>", "")
                .replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&#39;", "'")
                .replace("&quot;", "\"")
                .trim();
    }

    /* ---------------- HTTP ---------------- */

    private static final class Resp {
        int status;
        String body = "";
    }

    /**
     * 取任意教务页面的 HTML 原文（登录态下）。
     *
     * <p>用于原生界面解析：有些页面的数据是服务端渲染在 HTML 里的
     * （例如学业情况页的 GPA/门数摘要），没有独立 JSON 端点。</p>
     *
     * @param path 形如 {@code /jwglxt/xsxy/xsxyqk_cxXsxyqkIndex.html?gnmkdm=N105515&layout=default}
     * @return 页面 HTML；失败返回 null
     */
    public static String fetchPageHtml(String path) {
        if (TextUtils.isEmpty(path)) return null;
        try {
            String url = path.startsWith("http") ? path : JWXT + path;
            Resp resp = get(url);
            if (resp == null || resp.status != 200) {
                Log.w(TAG, "fetchPageHtml 非 200: " + shortUrl(url) + " status=" + (resp == null ? -1 : resp.status));
                return null;
            }
            // 落到登录页说明会话失效
            if (resp.body != null && resp.body.contains("login_slogin")) {
                Log.w(TAG, "fetchPageHtml 命中登录页，会话已失效");
                return null;
            }
            return resp.body;
        } catch (Exception exc) {
            Log.w(TAG, "fetchPageHtml 异常: " + exc.getClass().getSimpleName());
            return null;
        }
    }

    /**
     * 向已核实的教务业务端点提交表单并返回响应体。
     *
     * <p>只负责传输与登录态检查，字段解析留在 data 包的纯 Java 解析器中。
     * 调用方必须先从页面业务脚本确认 URL 和参数，不得按路径缩写猜端点。</p>
     */
    public static String postPageData(String path, String form) {
        if (TextUtils.isEmpty(path)) return null;
        try {
            String url = path.startsWith("http") ? path : JWXT + path;
            Resp resp = post(url, form == null ? "" : form);
            if (resp == null || resp.status != 200 || TextUtils.isEmpty(resp.body)) return null;
            if (resp.body.contains("login_slogin")) return null;
            return resp.body;
        } catch (Exception exc) {
            Log.w(TAG, "postPageData 异常: " + exc.getClass().getSimpleName());
            return null;
        }
    }

    private static Resp get(String url) throws Exception {
        return request(url, null);
    }

    private static Resp post(String url, String form) throws Exception {
        return request(url, form);
    }

    private static Resp request(String url, String form) throws Exception {
        String currentUrl = url;
        for (int hop = 0; hop < 7; hop++) {
            HttpURLConnection conn = (HttpURLConnection) new URL(currentUrl).openConnection();
            try {
                conn.setConnectTimeout(TIMEOUT);
                conn.setReadTimeout(TIMEOUT);
                conn.setInstanceFollowRedirects(false);
                conn.setRequestProperty("User-Agent",
                        "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36");
                conn.setRequestProperty("Accept", "text/html,application/xhtml+xml");

                String cookie = CookieManager.getInstance().getCookie(currentUrl);
                if (TextUtils.isEmpty(cookie)) cookie = CookieManager.getInstance().getCookie(JWXT);
                if (TextUtils.isEmpty(cookie)) cookie = CookieManager.getInstance().getCookie(CAS);
                if (!TextUtils.isEmpty(cookie)) conn.setRequestProperty("Cookie", cookie);
                // 1.9.5：不再打印 Cookie 原文。JSESSIONID 就是会话凭证，
                // logcat 在部分 ROM 上任何应用都能读，等于把会话贴到公告栏。
                // 排查只需要知道「有没有带 Cookie」，长度足够。
                Log.i(TAG, "hop" + hop + " " + (form != null && hop == 0 ? "POST" : "GET") + " "
                        + shortUrl(currentUrl) + " cookie=" + maskCookie(cookie));

                if (form != null && hop == 0) {
                    conn.setRequestMethod("POST");
                    conn.setDoOutput(true);
                    conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
                    conn.getOutputStream().write(form.getBytes(StandardCharsets.UTF_8));
                } else {
                    conn.setRequestMethod("GET");
                }

                int status = conn.getResponseCode();
                String loc = conn.getHeaderField("Location");
                Log.i(TAG, "hop" + hop + " resp " + status + " loc=" + loc);

                // 把服务端新下发的 Cookie 写回 CookieManager，后续请求才能复用。
                Map<String, List<String>> headers = conn.getHeaderFields();
                List<String> setCookies = headers.get("Set-Cookie");
                if (setCookies == null) setCookies = headers.get("set-cookie");
                if (setCookies != null) {
                    for (String sc : setCookies) CookieManager.getInstance().setCookie(currentUrl, sc);
                }

                if ((status == 301 || status == 302 || status == 303 || status == 307 || status == 308)
                        && loc != null && !loc.isEmpty()) {
                    String next = new URL(new URL(currentUrl), loc).toString();
                    // 1.9.5 安全修复：禁止 https → http 降级重定向。
                    // 原来是「Location 说去哪就去哪」，中间人只要回一个
                    // 302 Location: http://jwxt.ztu.edu.cn/... 就能把后续请求（连同 Cookie）
                    // 全部拽到明文链路上。教务/CAS 现在都只认 https，
                    // 唯一合法的 http 目标是「CAS 回跳 http://jwxt... 再 301 回 https」这一跳，
                    // 而那一跳只出现在 WebView 里，不走这里。
                    if (isDowngrade(currentUrl, next)) {
                        Log.w(TAG, "拒绝 https→http 降级重定向：" + shortUrl(next));
                        Resp blocked = new Resp();
                        blocked.status = 403;
                        blocked.body = "refused insecure redirect";
                        return blocked;
                    }
                    conn.disconnect();
                    currentUrl = next;
                    continue;
                }

                Resp resp = new Resp();
                resp.status = status;
                InputStream in = status >= 400 ? conn.getErrorStream() : conn.getInputStream();
                resp.body = in == null ? "" : readAll(in);
                return resp;
            } finally {
                conn.disconnect();
            }
        }
        Resp tooMany = new Resp();
        tooMany.status = 302;
        tooMany.body = "";
        return tooMany;
    }

    private static String shortUrl(String url) {
        return url.length() <= 100 ? url : url.substring(url.length() - 100);
    }

    /**
     * Cookie 打码：只保留「有几个字段、多长」，不保留任何可用的会话值。
     *
     * 形如 {@code 2 项/74B}。既够判断「带没带上」，又不泄露 JSESSIONID。
     */
    /** 从一个 https URL 跳到 http URL 视为降级；其余（http→http、http→https、https→https）放行。 */
    private static boolean isDowngrade(String from, String to) {
        return from != null && to != null
                && from.trim().toLowerCase().startsWith("https://")
                && to.trim().toLowerCase().startsWith("http://");
    }

    private static String maskCookie(String cookie) {
        if (TextUtils.isEmpty(cookie)) return "(无)";
        int count = 0;
        for (String part : cookie.split(";")) {
            if (!part.trim().isEmpty()) count++;
        }
        return count + " 项/" + cookie.length() + "B";
    }

    private static String readAll(InputStream in) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        in.close();
        return out.toString("UTF-8");
    }

    /** 展示用：学期 key → 中文标签。 */
    public static String semesterLabel(String key) {
        if (TextUtils.isEmpty(key)) return "";
        String[] parts = key.split("-");
        if (parts.length < 3) return key;
        // split("-") 出来的 parts[2] 是 "1"/"2"/"3"，不带前面的短横线；
        // 之前写成 "-2".equals(parts[2]) 永远不成立，三个学期都被标成秋季学期。
        String term = "2".equals(parts[2]) ? "春季学期" : ("3".equals(parts[2]) ? "短学期" : "秋季学期");
        return parts[0] + "-" + parts[1] + "学年 " + term;
    }

    /** 便于统计：学期 → 课程数。 */
    public static Map<String, Integer> countBySemester(List<Models.Grade> grades) {
        Map<String, Integer> map = new LinkedHashMap<>();
        for (Models.Grade g : grades) {
            Integer old = map.get(g.semester);
            map.put(g.semester, old == null ? 1 : old + 1);
        }
        return map;
    }
}
