package cn.ztu.campus.data;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import cn.ztu.campus.net.ApiClient;
import cn.ztu.campus.net.ApiConfig;
import cn.ztu.campus.net.ApiResult;
import cn.ztu.campus.net.SchoolApi;

/**
 * 数据仓库：只提供学校接口/教务系统同步回来的真实数据。
 *
 * 没有任何内置课程、考试、成绩、资讯：没登录或没同步时一律返回空列表，
 * 页面据此显示「未登录 / 尚未同步」并引导登录，不会用虚构数据填充界面。
 */
public class Repository {
    private static final String PREFS = "remote_cache";
    /** 学期最大周数上限（教务学期普遍 18—22 周，超出按上限处理）。 */
    private static final int MAX_WEEKS = 24;
    /** 校历来源标记：教务下发。 */
    public static final String SOURCE_JWXT = "教务";
    /** 校历来源标记：用户在课表里手填的开学日期。 */
    public static final String SOURCE_USER = "用户";

    private final Context context;
    private final SharedPreferences cache;
    private final ApiConfig config;
    private final LocalStore store;

    public Repository(Context context) {
        this.context = context.getApplicationContext();
        this.cache = this.context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        this.config = new ApiConfig(this.context);
        this.store = new LocalStore(this.context);
    }

    public Context appContext() {
        return context;
    }

    public ApiConfig apiConfig() {
        return config;
    }

    /** 本地偏好存储（自定义课程、开关、最近同步时间戳等）。 */
    public LocalStore store() {
        return store;
    }

    /** 最近一次成功同步的时间戳（毫秒），从未同步为 0。 */
    public long lastSyncAt() {
        try {
            return Long.parseLong(store.getString("last_sync_at", "0"));
        } catch (Exception ignored) {
            return 0L;
        }
    }

    /**
     * 清空远端缓存：课表、成绩、考试、通讯录、快讯、借阅、校历一并删除。
     * 登录会话（api_config）与用户自定义课程（zt_campus_local）不动。
     */
    public void clearRemoteCache() {
        cache.edit().clear().apply();
    }

    /** 记录一次成功同步的时间戳。 */
    public void markSyncedNow() {
        store.putString("last_sync_at", String.valueOf(System.currentTimeMillis()));
    }

    public boolean hasRemoteData() {
        return !TextUtils.isEmpty(cache.getString("courses", ""))
                || !TextUtils.isEmpty(cache.getString("grades", ""));
    }

    /** 是否已经拿到真实成绩（本校平台侧为 0 条，成绩走教务，见 docs/API.md 第 5 节）。 */
    public boolean hasRemoteGrades() {
        return !readGrades().isEmpty();
    }

    /** 教务同步回来的成绩（覆盖缓存，并把学期写进 meta）。 */
    /* ---------------- 学校下发的策略与年级（1.8.6） ---------------- */

    /** 平台允许的自定义课程上限（termParams.scheduleMaxClassNum）；没拉到用 19。 */
    public int maxCustomCourses() {
        return toInt(cache.getString("max_custom_courses", "19"), 19);
    }

    /** 平台是否允许新增自定义课程（termParams.scheduleEnableAddClass）。 */
    public boolean customCourseEnabled() {
        return !"0".equals(cache.getString("custom_enabled", "1"));
    }

    /** 拉 termParams 并落盘当前学期那条策略；当前学期从已保存的 key 读。 */
    public String syncTermPolicy() {
        String xn = "", xq = "";
        String key = currentSemesterKey();
        if (!TextUtils.isEmpty(key)) {
            String[] parts = key.split("-");
            if (parts.length >= 2) {
                xn = parts[0] + "-" + parts[1];
                xq = parts[2];
            }
        }
        return syncTermPolicy(xn, xq);
    }

    /**
     * 拉 termParams 并只落盘当前学期那条；xn/xq 由调用方给出（sync() 里用本轮 termInfo，
     * 避免首次同步时 semester 缓存还没写入导致匹配不到）。
     */
    public String syncTermPolicy(String xn, String xq) {
        ApiResult result = new SchoolApi(new ApiClient(config)).termParams();
        JSONArray array = tryArray(result == null ? null : result.data);
        if (!result.isSuccess() || array == null || array.length() == 0) {
            return result.summary() + "（沿用上次策略：上限 " + maxCustomCourses() + " 门）";
        }
        // termParams 是「每个学期一条」，不能循环覆盖到最后一条（B-2）。
        List<TermPolicy> policies = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) {
            JSONObject item = array.optJSONObject(i);
            if (item == null) continue;
            String rawMax = item.optString("scheduleMaxClassNum", "");
            String rawEnabled = item.optString("scheduleEnableAddClass", "");
            if (TextUtils.isEmpty(rawMax) && TextUtils.isEmpty(rawEnabled)) continue;
            int max = TextUtils.isEmpty(rawMax) ? maxCustomCourses() : toInt(rawMax, maxCustomCourses());
            boolean enabled = TextUtils.isEmpty(rawEnabled)
                    ? customCourseEnabled() : !"0".equals(rawEnabled);
            policies.add(new TermPolicy(first(item, "xn", "xnn", "xnxq"),
                    first(item, "xq", "xqm"), first(item, "dqxq"), max, enabled));
        }
        String label = TextUtils.isEmpty(xn) ? "" : xn + "-" + xq;
        int index = TermPolicy.pickIndex(policies, xn, xq);
        if (index < 0) {
            return "策略数组 " + array.length() + " 条，无当前学期（" + label
                    + "）匹配（沿用上次策略：上限 " + maxCustomCourses() + " 门）";
        }
        TermPolicy current = policies.get(index);
        cache.edit().putString("max_custom_courses", String.valueOf(current.maxCustomCourses))
                .putString("custom_enabled", current.addEnabled ? "1" : "0").apply();
        return "自定义课程上限 " + current.maxCustomCourses + " 门"
                + (current.addEnabled ? "、允许新增" : "、学校已关闭新增")
                + "（学期 " + label + "）";
    }

    /** 全校课表年级字典 [{njmc:大一, nj:2026}, …]；不能当作个人历史成绩年级。 */
    public List<String[]> gradeYears() {
        List<String[]> out = new ArrayList<>();
        String raw = cache.getString("grade_years", "");
        if (TextUtils.isEmpty(raw)) return out;
        for (String part : raw.split(";")) {
            if (TextUtils.isEmpty(part)) continue;
            String[] kv = part.split("\\|");
            if (kv.length == 2 && !TextUtils.isEmpty(kv[0])) out.add(new String[]{kv[0], kv[1]});
        }
        return out;
    }

    /** 拉年级下拉并落盘；返回一行说明。 */
    public String syncGradeYears() {
        ApiResult result = new SchoolApi(new ApiClient(config)).gradeListViaSchedule("");
        JSONArray array = tryArray(result == null ? null : result.data);
        if (!result.isSuccess() || array == null) {
            return result.summary() + "（沿用上次 " + gradeYears().size() + " 个年级）";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < array.length(); i++) {
            JSONObject item = array.optJSONObject(i);
            if (item == null) continue;
            String name = item.optString("njmc", "");
            String year = item.optString("nj", "");
            if (TextUtils.isEmpty(name)) continue;
            if (sb.length() > 0) sb.append(';');
            sb.append(name.replace(';', ' ').replace('|', ' ')).append('|').append(year);
        }
        cache.edit().putString("grade_years", sb.toString()).apply();
        return "年级 " + array.length() + " 个";
    }

    /** 平台返回的 data 可能是 JSON 数组，也可能带前缀（抓包样本有 "STATUS 200" 之类），定位第一个 '[' 再解析。 */
    private static JSONArray tryArray(String data) {
        if (TextUtils.isEmpty(data)) return null;
        String text = data.trim();
        int start = text.indexOf('[');
        if (start < 0) return null;
        try {
            return new JSONArray(text.substring(start));
        } catch (Exception ignored) {
            return null;
        }
    }

    private static int toInt(String raw, int fallback) {
        try {
            return Integer.parseInt(raw.trim());
        } catch (Exception ignored) {
            return fallback;
        }
    }

    public void saveGrades(List<Models.Grade> grades, String semester) {
        if (grades == null || grades.isEmpty()) return;
        cache.edit()
                .putString("grades", toJsonGrades(grades))
                .putString("gradesMeta", new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(new Date())
                        + " · 教务同步 " + grades.size() + " 门" + (semester == null ? "" : " · " + semester))
                .apply();
    }

    public String gradesMeta() {
        return cache.getString("gradesMeta", "");
    }

    /** 教务同步回来的考试安排（覆盖缓存），并记录条数与来源。 */
    public void saveExams(List<Models.Exam> exams, String source) {
        if (exams == null) return;
        cache.edit()
                .putString("exams", toJsonExams(exams))
                .putString("examsMeta", new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(new Date())
                        + " · " + exams.size() + " 场" + (TextUtils.isEmpty(source) ? "" : " · " + source))
                .apply();
    }

    public String examsMeta() {
        return cache.getString("examsMeta", "");
    }

    /** 学期 key（2026-2027-1）转中文标签；解析不了就原样返回，绝不编造学年。 */
    public String semesterLabel(String semester) {
        if (semester == null || semester.length() < 8) return semester == null ? "" : semester;
        String[] parts = semester.split("-");
        if (parts.length < 3) return semester;
        // split("-") 出来的 parts[2] 是 "1"/"2"/"3"，不带前面的短横线；
        // 之前写成 "-2".equals(parts[2]) 永远不成立，三个学期都被标成秋季学期。
        String term = "2".equals(parts[2]) ? "春季学期" : ("3".equals(parts[2]) ? "短学期" : "秋季学期");
        return parts[0] + "-" + parts[1] + "学年 " + term;
    }

    /** 最近一次同步说明；从没同步过时为空串，由页面自己提示「尚未同步」。 */
    public String lastSyncSummary() {
        return cache.getString("meta", "");
    }

    /** 记录最近一次同步说明（启动自动同步、手动同步都会写）。 */
    public void cacheMeta(String text) {
        if (!TextUtils.isEmpty(text)) cache.edit().putString("meta", text).apply();
    }

    /** 同步结果：逐条写入每个接口的真实返回，便于诊断。 */
    public static class SyncReport {
        public final List<String> lines = new ArrayList<>();
        public boolean success;

        public void add(String line) {
            lines.add(line);
        }

        public String text() {
            StringBuilder sb = new StringBuilder();
            for (String line : lines) sb.append(line).append('\n');
            return sb.toString();
        }
    }

    /** 拉取业务数据；失败时保留上次缓存并记录原因。 */
    public SyncReport sync() {
        ApiClient client = new ApiClient(config);
        SchoolApi api = new SchoolApi(client);
        SyncReport report = new SyncReport();

        ApiResult tips = api.passTips();
        report.add("连通性 /open/common/getPassTips -> " + tips.summary() + " (" + tips.costMs + "ms)");

        ApiResult terms = api.termInfo();
        report.add("学期 /api/schedule/termInfo -> " + terms.summary());

        String xn = "", xq = "";
        JSONObject termObj = optObject(terms.data);
        if (termObj != null) {
            xn = termObj.optString("xn", "");
            xq = termObj.optString("xq", "");
            saveTermRange(termObj.optString("ksrq", ""), termObj.optString("jsrq", ""));
            report.add("   当前学期 " + xn + " 第" + xq + "学期  "
                    + termObj.optString("ksrq", "") + " ~ " + termObj.optString("jsrq", "")
                    + (weekKnown() ? "（本周第 " + currentWeek() + " 周）" : "（尚未拿到校历，周次待定）"));
        }

        ApiResult sections = api.courseSections();
        report.add("节次 /api/schedule/courseSections -> " + sections.summary());

        ApiResult schedule = TextUtils.isEmpty(xn) ? null : api.scheduleOfTerm(xn, xq);
        // 1.9.6：诊断日志里不再写死端点路径——那会把常量池加密的效果原样吐回去。
        if (schedule != null) report.add("课表 整学期 -> " + schedule.summary()
                + " · " + countItems(schedule.data) + " 条");

        ApiResult exams = api.exams();
        report.add("考试 /api/exam/beginExamList -> " + exams.summary()
                + " · " + countItems(exams.data) + " 条");

        ApiResult grades = TextUtils.isEmpty(xn) ? null : api.grades(xn);
        if (grades != null) report.add("成绩 平台(" + xn + ") -> " + grades.summary()
                + (grades.msg == null ? "" : " · " + grades.msg));

        // 1.8.8 B-2：用本轮 termInfo 的 xn/xq 选当前学期那条策略，不让别的学期覆盖。
        report.add("策略 /api/schedule/termParams -> " + syncTermPolicy(xn, xq));
        report.add("年级 /api/schedule/getGradeList -> " + syncGradeYears());

        boolean anyOk = false;
        if (schedule != null && schedule.isSuccess()) {
            List<Models.Course> courses = parseCourses(schedule.data);
            if (!courses.isEmpty()) {
                saveCourses(courses, "移动平台", xn + "-" + xq);
                anyOk = true;
            }
        }
        if (exams.isSuccess()) {
            List<Models.Exam> list = parseExams(exams.data);
            if (!list.isEmpty()) {
                cache.edit().putString("exams", toJsonExams(list)).apply();
                anyOk = true;
            }
        }
        if (grades != null && grades.isSuccess()) {
            List<Models.Grade> list = parseGrades(grades.data);
            if (!list.isEmpty()) {
                cache.edit().putString("grades", toJsonGrades(list)).apply();
                anyOk = true;
            }
        }

        report.success = anyOk;
        if (!TextUtils.isEmpty(xn)) saveSemester(xn, xq);
        String meta = new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(new Date())
                + (anyOk ? " · 已同步学校数据" : " · 接口未返回数据");
        cache.edit().putString("meta", meta).apply();
        report.add("");
        if (anyOk) {
            report.add("同步完成：部分或全部数据已更新。");
        } else if ("0006".equals(terms.code)) {
            report.add("服务端返回 0006：当前会话未登录或不完整。\n"
                    + "请先在上方完成登录（成功后会自动保存 sessionKey），再点「仅同步数据」。");
        } else {
            report.add("同步未取到业务数据，请查看上面每一条的 code 与消息。\n"
                    + "成绩为 0 条时，通常是学校未在该接口开放成绩查询（返回 code=3103 / ybg_bs_grade_year）。");
        }
        report.add("界面只展示真实同步到的数据，没有内置示例内容。");
        return report;
    }

    private static JSONObject optObject(String data) {
        if (TextUtils.isEmpty(data)) return null;
        try {
            return new JSONObject(data.trim());
        } catch (Exception ignored) {
            return null;
        }
    }

    /**
     * 数返回里的条目数：接口有时直接给数组，有时包在 {"rows":[...]} / {"list":[...]}
     * 一层对象里，两种都要数到，否则诊断日志会把「8 条」显示成「0 条」。
     */
    private static int countItems(String data) {
        if (TextUtils.isEmpty(data)) return 0;
        String text = data.trim();
        try {
            if (text.startsWith("[")) return new JSONArray(text).length();
            if (!text.startsWith("{")) return 0;
            JSONObject root = new JSONObject(text);
            // 常见容器字段优先，其次取第一个「元素是对象」的数组。
            for (String key : new String[]{"rows", "list", "items", "data", "result", "records"}) {
                JSONArray arr = root.optJSONArray(key);
                if (arr != null) return arr.length();
            }
            java.util.Iterator<String> it = root.keys();
            while (it.hasNext()) {
                JSONArray arr = root.optJSONArray(it.next());
                if (arr != null && arr.length() > 0 && arr.optJSONObject(0) != null) return arr.length();
            }
            Object total = root.opt("total");
            if (total instanceof Number) return ((Number) total).intValue();
            return 0;
        } catch (Exception ignored) {
            return 0;
        }
    }

    /** 拉取班级通讯录并缓存；返回同步说明。 */
    public String syncContacts() {
        ApiConfig cfg = new ApiConfig(context);
        if (!cfg.hasSession()) return "未登录移动平台：请先在「我的」点击「登录并同步」。";
        // 登录返回里没有 bjid 时先反查一次，查不到再如实报缺，不拿别的班级顶替。
        String classId = resolveClassId();
        if (TextUtils.isEmpty(classId)) {
            return "缺少班级 ID（bjid）：登录返回里没有班级，通讯录初始化接口也没匹配到「"
                    + (TextUtils.isEmpty(Identity.of(context).className) ? "本班" : Identity.of(context).className)
                    + "」。";
        }
        // 只允许查「登录返回/接口反查得到的本班 ID」。
        // 这条防护针对的是被改造/被脚本调用的场景：接口本身只校验 bjid 参数，
        // 拿到别的班的 ID 就能取走整班姓名+学号+手机号。这里把 bjid 锁死在 ownClassId 上，
        // 让「换一个 ID 就能查别的班」在本客户端内不成立。
        String ownClassId = cfg.classId == null ? "" : cfg.classId.trim();
        if (!TextUtils.isEmpty(ownClassId) && !ownClassId.equals(classId)) {
            return "已拒绝：只能同步本班通讯录。";
        }
        ApiResult result = new SchoolApi(new ApiClient(cfg)).classAddressbook(ownClassId.isEmpty() ? classId : ownClassId);
        if (!result.isSuccess() || TextUtils.isEmpty(result.data)) {
            return "班级通讯录获取失败：" + result.summary();
        }
        List<Models.Contact> contacts = parseContacts(result.data);
        if (contacts.isEmpty()) return "班级通讯录返回为空（code=" + result.code + "）";
        cache.edit().putString("contacts", toJsonContacts(contacts))
                .putString("contactsMeta", new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(new Date())
                        + " · " + contacts.size() + " 人").apply();
        return "班级通讯录已更新：" + contacts.size() + " 人";
    }

    /**
     * 拉取本学期任课教师。
     *
     * <p>数据在 {@code getInitData} 返回数组里 {@code type=myCourseTeachers} 那一组，
     * 字段 {@code myCourseTeachers}。实测 15 条，含 userName/phone/course/sex/userId。</p>
     *
     * <p><b>范围说明</b>：这是「我这学期在上的课的老师」，不是全校教师。
     * 学校接口没有全校教师通讯录（yellowPage 是空壳，多个候选端点均返回 null）。
     * 实现在这里如实反映这一点，不假装能拿到全量。</p>
     *
     * @return 同步说明（给界面显示用）
     */
    public String syncCourseTeachers() {
        ApiConfig cfg = new ApiConfig(context);
        if (!cfg.hasSession()) return "未登录移动平台：请先登录后再同步。";
        ApiResult result = new SchoolApi(new ApiClient(cfg)).addressbookInit();
        if (!"0".equals(result.code) || TextUtils.isEmpty(result.data)) {
            return "任课教师获取失败：" + result.summary();
        }
        List<Models.CourseTeacher> teachers = parseCourseTeachers(result.data);
        cache.edit()
                .putString("courseTeachers", toJsonCourseTeachers(teachers))
                .putString("courseTeachersMeta", new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA)
                        .format(new Date()) + " · " + teachers.size() + " 位")
                .apply();
        return "任课教师已更新：" + teachers.size() + " 位";
    }

    /** 已落盘的任课教师（不联网）。 */
    public List<Models.CourseTeacher> getCourseTeachers() {
        List<Models.CourseTeacher> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(cache.getString("courseTeachers", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                out.add(new Models.CourseTeacher(o.optString("userId"), o.optString("name"),
                        o.optString("course"), o.optString("phone"), o.optString("sex")));
            }
        } catch (Exception ignored) { }
        return out;
    }

    public String courseTeachersMeta() {
        return cache.getString("courseTeachersMeta", "尚未同步");
    }

    /** 从 getInitData 的数组里取出 myCourseTeachers 组。 */
    private List<Models.CourseTeacher> parseCourseTeachers(String data) {
        List<Models.CourseTeacher> out = new ArrayList<>();
        try {
            JSONArray groups = new JSONArray(data);
            for (int i = 0; i < groups.length(); i++) {
                JSONObject g = groups.optJSONObject(i);
                if (g == null) continue;
                if (!"myCourseTeachers".equals(g.optString("type"))) continue;
                JSONArray list = g.optJSONArray("myCourseTeachers");
                if (list == null) continue;
                for (int k = 0; k < list.length(); k++) {
                    JSONObject t = list.optJSONObject(k);
                    if (t == null) continue;
                    String name = t.optString("userName", "").trim();
                    if (name.isEmpty()) continue;
                    out.add(new Models.CourseTeacher(
                            t.optString("userId", "").trim(),
                            name,
                            t.optString("course", "").trim(),
                            t.optString("phone", "").trim(),
                            t.optString("sex", "").trim()));
                }
            }
        } catch (Exception ignored) { }
        return out;
    }

    private String toJsonCourseTeachers(List<Models.CourseTeacher> teachers) {
        JSONArray arr = new JSONArray();
        for (Models.CourseTeacher t : teachers) {
            try {
                arr.put(new JSONObject()
                        .put("userId", t.userId).put("name", t.name)
                        .put("course", t.course).put("phone", t.phone).put("sex", t.sex));
            } catch (Exception ignored) { }
        }
        return arr.toString();
    }

    public List<Models.Contact> getContacts() {
        List<Models.Contact> result = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(cache.getString("contacts", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                result.add(new Models.Contact(o.optString("id", "c" + i), o.optString("name"),
                        o.optString("userId"), o.optString("department"), o.optString("phone")));
            }
        } catch (Exception ignored) { }
        return result;
    }

    public String contactsMeta() {
        return cache.getString("contactsMeta", "尚未同步");
    }

    private List<Models.Contact> parseContacts(String data) {
        List<Models.Contact> result = new ArrayList<>();
        JSONArray arr = findArray(data);
        if (arr == null) return result;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            String name = first(o, "XM", "xm", "name", "userName");
            if (TextUtils.isEmpty(name)) continue;
            result.add(new Models.Contact(
                    first(o, "XLH", "id", "userId").isEmpty() ? "c" + i : first(o, "XLH", "id", "userId"),
                    name,
                    first(o, "XH", "xh", "userId", "gh"),
                    first(o, "BMMC", "bmmc", "department"),
                    first(o, "SJHM", "sjhm", "phone", "mobileNo")));
        }
        return result;
    }

    private String toJsonContacts(List<Models.Contact> contacts) {
        JSONArray arr = new JSONArray();
        for (Models.Contact c : contacts) {
            JSONObject o = new JSONObject();
            try {
                o.put("id", c.id).put("name", c.name).put("userId", c.userId)
                        .put("department", c.department).put("phone", c.phone);
                arr.put(o);
            } catch (Exception ignored) { }
        }
        return arr.toString();
    }

    /**
     * 班级 ID 反查：登录返回里可能没有 bjid（老账号、教务登录），
     * 这时用 /api/addressbook/getInitData 的班级列表按班名/专业匹配，找到就落盘复用。
     * 返回空串表示确实查不到（调用方如实提示，不猜）。
     */
    public String resolveClassId() {
        String saved = config.classId == null ? "" : config.classId.trim();
        if (!TextUtils.isEmpty(saved)) return saved;
        if (!config.hasSession()) return "";
        ApiResult init = new SchoolApi(new ApiClient(config)).addressbookInit();
        if (!init.isSuccess() || TextUtils.isEmpty(init.data)) return "";
        String className = Identity.of(context).className;
        if (TextUtils.isEmpty(className)) className = config.className;
        String found = findClassId(init.data, className);
        if (!TextUtils.isEmpty(found)) {
            config.classId = found;
            config.save();
        }
        return found;
    }

    /** 在通讯录初始化 JSON 里按班级名找 bjid；找不到返回空串。 */
    private String findClassId(String data, String className) {
        JSONArray arr = findArray(data);
        if (arr == null) return "";
        String target = className == null ? "" : className.trim();
        if (TextUtils.isEmpty(target)) return "";
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            String name = first(o, "BJMC", "bjmc", "className", "bjmcStr", "name");
            String id = first(o, "BJID", "bjid", "classId", "id");
            if (TextUtils.isEmpty(id) || TextUtils.isEmpty(name)) continue;
            if (target.equals(name.trim())) return id;
        }
        return "";
    }

    /** 某天某节次的课（按真实周次 + 单双周判定，避免与教务不一致）。 */
    public Models.Course courseAt(Context context, int day, int section, int week) {
        Models.Course fallback = null;
        for (Models.Course course : getCourses(context)) {
            if (course.dayOfWeek != day || course.section != section) continue;
            if (!course.custom && !course.activeInWeek(week)) continue;
            if (!course.custom) return course;
            if (fallback == null) fallback = course;
        }
        return fallback;
    }

    /** 今日课程：按当前教学周与单双周过滤；没有课就是空列表。 */
    public List<Models.Course> todayCourses(Context context) {
        java.util.Calendar now = java.util.Calendar.getInstance();
        int day = now.get(java.util.Calendar.DAY_OF_WEEK) == java.util.Calendar.SUNDAY ? 7
                : now.get(java.util.Calendar.DAY_OF_WEEK) - 1;
        return getCoursesForDay(currentWeek(), day);
    }

    /** 本周要上的课（供课表页标注用）。 */
    public List<Models.Course> thisWeekCourses() {
        return getCoursesForWeek(currentWeek());
    }

    /**
     * 按学期分别缓存课表：教务一次同步会遍历多个学期（xqm=3/12/16），
     * 每个有课的学期各存一份，切学期时直接读缓存，不必再登一次教务。
     *
     * 注意：这里不覆盖主缓存 "courses"。主缓存由 {@link #saveCourses} 写入当前展示的学期，
     * 否则多个学期轮流写会把主课表刷成最后一个学期的。
     */
    public void saveCoursesForSemester(String semester, List<Models.Course> courses, String source) {
        if (TextUtils.isEmpty(semester) || courses == null || courses.isEmpty()) return;
        String suffix = "_" + semester;
        cache.edit()
                .putString("courses" + suffix, toJsonCourses(courses))
                .putString("coursesSource" + suffix, source == null ? "" : source)
                .putString("coursesMeta" + suffix, new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(new Date())
                        + " · " + courses.size() + " 门 · " + semester)
                .apply();
        List<String> known = readAvailableSemesters();
        if (!known.contains(semester)) {
            known.add(semester);
            saveAvailableSemesters(known);
        }
    }

    /** 读某学期的课表缓存（没有返回空列表，调用方决定是否回落到主缓存）。 */
    public List<Models.Course> getCoursesForSemester(String semester) {
        if (TextUtils.isEmpty(semester)) return new ArrayList<>();
        List<Models.Course> result = readCourses("courses_" + semester);
        loadSectionTimes();
        return result;
    }

    /** 课表来源（按学期）：没有该学期缓存时回落到主来源。 */
    public String coursesSourceOf(String semester) {
        if (TextUtils.isEmpty(semester)) return coursesSource();
        String value = cache.getString("coursesSource_" + semester, "");
        return TextUtils.isEmpty(value) ? coursesSource() : value;
    }

    /** 教务里可切换的学期列表（同步时把 xnm/xqm 能查到的学期都记下来，含无课的学期）。 */
    public void saveAvailableSemesters(List<String> semesters) {
        if (semesters == null || semesters.isEmpty()) return;
        List<String> merged = readAvailableSemesters();
        for (String s : semesters) {
            if (!TextUtils.isEmpty(s) && !merged.contains(s)) merged.add(s);
        }
        cache.edit().putString("availableSemesters", TextUtils.join(",", merged)).apply();
    }

    /** 直接覆盖可切换学期列表（自检/调试用；同步路径仍走合并版 {@link #saveAvailableSemesters}）。 */
    public void replaceAvailableSemesters(List<String> semesters) {
        List<String> merged = new ArrayList<>();
        if (semesters != null) {
            for (String s : semesters) {
                if (!TextUtils.isEmpty(s) && !merged.contains(s)) merged.add(s);
            }
        }
        cache.edit().putString("availableSemesters", TextUtils.join(",", merged)).apply();
    }

    /** 可切换学期列表（按学年由近到远排序）。 */
    public List<String> readAvailableSemesters() {
        List<String> result = new ArrayList<>();
        String raw = cache.getString("availableSemesters", "");
        if (TextUtils.isEmpty(raw)) return result;
        for (String part : raw.split(",")) {
            String s = part.trim();
            if (!s.isEmpty() && !result.contains(s)) result.add(s);
        }
        // 学年由近到远；同一学年内按学期 1 → 2 → 3 正序（秋 → 春 → 短学期）。
        result.sort((a, b) -> {
            String[] pa = a.split("-");
            String[] pb = b.split("-");
            String ya = pa.length > 0 ? pa[0] : "";
            String yb = pb.length > 0 ? pb[0] : "";
            int byYear = yb.compareTo(ya);
            if (byYear != 0) return byYear;
            int ta = pa.length > 2 ? parseIntOr(pa[2], 9) : 9;
            int tb = pb.length > 2 ? parseIntOr(pb[2], 9) : 9;
            return ta - tb;
        });
        return result;
    }

    private static int parseIntOr(String text, int fallback) {
        try {
            return Integer.parseInt(text.trim());
        } catch (Exception ignored) {
            return fallback;
        }
    }

    /**
     * 当前教学学期指针（教务成绩页默认 xqm 对应的学期），与「用户正在看的学期」分开存：
     * 切到往年学期时，「本周」「今日课程」仍按真正的教学学期判断。
     */
    public void saveTeachingSemester(String semester) {
        if (!TextUtils.isEmpty(semester)) cache.edit().putString("teachingSemester", semester).apply();
    }

    public String teachingSemester() {
        String value = cache.getString("teachingSemester", "");
        if (!TextUtils.isEmpty(value)) return value;
        return currentSemesterKey();
    }

    /** 教务同步回来的课表（覆盖缓存），并记录数据来源。 */
    public void saveCourses(List<Models.Course> courses, String source, String semester) {
        if (courses == null || courses.isEmpty()) return;
        cache.edit()
                .putString("courses", toJsonCourses(courses))
                .putString("coursesSource", source == null ? "" : source)
                .putString("coursesMeta", new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(new Date())
                        + " · " + courses.size() + " 门" + (semester == null || semester.isEmpty() ? "" : " · " + semester))
                .apply();
    }

    /** 教务作息时间表（节次→起止时间）：落盘并注册进 Models，供 sectionTime() 使用。 */
    public void saveSectionTimes(List<Models.SectionTime> times) {
        if (times == null || times.isEmpty()) return;
        cache.edit().putString("sectionTimes", toJsonSectionTimes(times)).apply();
        Models.clearSectionTimes();
        for (Models.SectionTime t : times) Models.setSectionTime(t.jc, t.start, t.end);
    }

    public List<Models.SectionTime> readSectionTimes() {
        List<Models.SectionTime> result = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(cache.getString("sectionTimes", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                result.add(new Models.SectionTime(o.optInt("jc", i + 1), o.optString("start"), o.optString("end")));
            }
        } catch (Exception ignored) { }
        return result;
    }

    /** 从缓存把作息时间重新注册进 Models（重启后 sectionTime() 仍可用）。 */
    private void loadSectionTimes() {
        List<Models.SectionTime> times = readSectionTimes();
        if (times.isEmpty()) return;
        Models.clearSectionTimes();
        for (Models.SectionTime t : times) Models.setSectionTime(t.jc, t.start, t.end);
    }

    private String toJsonSectionTimes(List<Models.SectionTime> times) {
        JSONArray arr = new JSONArray();
        for (Models.SectionTime t : times) {
            JSONObject o = new JSONObject();
            try {
                o.put("jc", t.jc).put("start", t.start).put("end", t.end);
                arr.put(o);
            } catch (Exception ignored) { }
        }
        return arr.toString();
    }

    /* ---------------- 学生身份（教务 xsxx） ---------------- */

    /**
     * 保存教务个人课表返回的 xsxx 身份：这是唯一不需要移动平台登录就能拿到的真实姓名/班级/学号。
     * 字段全为空时不写，避免把一次空响应覆盖掉已有身份。
     */
    public void saveSchoolIdentity(String name, String className, String department,
                                   String major, String studentId, String gradeYear) {
        if (TextUtils.isEmpty(name)) return;
        JSONObject o = new JSONObject();
        try {
            o.put("name", name == null ? "" : name.trim());
            o.put("className", className == null ? "" : className.trim());
            o.put("department", department == null ? "" : department.trim());
            o.put("major", major == null ? "" : major.trim());
            o.put("studentId", studentId == null ? "" : studentId.trim());
            o.put("gradeYear", gradeYear == null ? "" : gradeYear.trim());
            o.put("source", Identity.SOURCE_JWXT);
            o.put("savedAt", System.currentTimeMillis());
            cache.edit().putString(Identity.KEY, o.toString()).apply();
        } catch (Exception ignored) { }
    }

    /** 已落盘的教务身份 JSON（没有返回空串）。 */
    public String schoolIdentity() {
        return cache.getString(Identity.KEY, "");
    }

    /** 该学期是否已经在教务同步时登记过（含「确实没课」的学期）。 */
    public boolean hasSemester(String semester) {
        return !TextUtils.isEmpty(semester) && readAvailableSemesters().contains(semester);
    }

    /** 课表来源：教务系统 / 移动平台 / 尚未同步。 */
    public String coursesSource() {
        if (!readCourses().isEmpty()) {
            String key = currentSemesterKey();
            if (!TextUtils.isEmpty(key)) {
                String scoped = cache.getString("coursesSource_" + key, "");
                if (!TextUtils.isEmpty(scoped)) return scoped;
            }
            return cache.getString("coursesSource", "学校数据");
        }
        // 已登记的学期但一门课都没有：来源仍然是教务，只是 0 门。
        if (hasSemester(currentSemesterKey())) return "教务系统";
        return "尚未同步";
    }

    public String coursesMeta() {
        String key = currentSemesterKey();
        if (!TextUtils.isEmpty(key)) {
            String scoped = cache.getString("coursesMeta_" + key, "");
            if (!TextUtils.isEmpty(scoped)) return scoped;
            if (hasSemester(key)) {
                return new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(new Date()) + " · 0 门 · " + key;
            }
        }
        return cache.getString("coursesMeta", "");
    }

    /** 当前学期 key（来自学期接口缓存），教务查询要用。 */
    public String currentSemesterKey() {
        return cache.getString("semester", "");
    }

    public void saveSemester(String xn, String xq) {
        if (TextUtils.isEmpty(xn)) return;
        String key = xn + "-" + xq;
        // 教学学期指针与「正在看的学期」一起初始化；之后切学期只动 semester。
        cache.edit().putString("semester", key).putString("teachingSemester", key).apply();
    }

    /** 切换当前展示学期（只改指针，不动各学期缓存，切回来还是原来那份课表）。 */
    public void selectSemester(String key) {
        if (!TextUtils.isEmpty(key)) cache.edit().putString("semester", key).apply();
    }

    /** 记下学期的起止日期（教务同步来的校历），算教学周用。 */
    public void saveTermRange(String startDate, String endDate) {
        saveTermRange(startDate, endDate, SOURCE_JWXT);
    }

    /**
     * 记下学期的起止日期，并标明来源。
     * 来源决定界面怎么说：教务下发的说「教务校历」，用户手填的说「你填写的开学日期」，
     * 两者都不参与推算时才说「校历未下发」。
     */
    public void saveTermRange(String startDate, String endDate, String source) {
        if (TextUtils.isEmpty(startDate)) return;
        cache.edit().putString("termStart", startDate)
                .putString("termEnd", endDate == null ? "" : endDate)
                .putString("termStartSource", TextUtils.isEmpty(source) ? SOURCE_JWXT : source)
                .apply();
    }

    /** 教务是否下发了学期起止日期（校历）；没有它就算不出真实教学周。 */
    public boolean hasTermRange() {
        return !TextUtils.isEmpty(cache.getString("termStart", ""));
    }

    /** 校历来源：教务下发 / 用户手填 / 空串（未知）。 */
    public String termRangeSource() {
        if (!hasTermRange()) return "";
        return cache.getString("termStartSource", SOURCE_JWXT);
    }

    /** 校历是不是用户手填的（不是教务下发的）。 */
    public boolean termRangeFromUser() {
        return hasTermRange() && SOURCE_USER.equals(termRangeSource());
    }

    /**
     * 课表周次栏下面那行说明的唯一来源。三种真实情况各自如实说：
     * 1) 教务下发了校历 -> 说按教务校历推算；
     * 2) 教务没下发、用户自己填了开学日期 -> 说按你填写的日期推算，并把日期写出来；
     * 3) 两者都没有 -> 说校历未下发，周次只能靠手选。
     * 之前这段在两个页面各写一遍，分支一反就说出「从  起算」这种空日期的话。
     */
    public String termRangeCaption() {
        if (!hasTermRange()) {
            return "教务未下发校历（学期开始日期），只能确定这是课表第几周；选定一次周次后，首页与课表都按你的选择展示。";
        }
        String start = termStartText();
        if (SOURCE_USER.equals(termRangeSource())) {
            return "已按你填写的开学日期推算教学周（第 1 周从 " + start + " 起算）。点「校历」可以改。";
        }
        return "已按教务下发的校历推算教学周（第 1 周从 " + start + " 起算）。";
    }

    /** 学期开始日期原文 yyyy-MM-dd；没有返回空串。 */
    public String termStartText() {
        return cache.getString("termStart", "");
    }

    /** 学期开始日 00:00 的毫秒时间戳；未同步校历或解析失败返回 0（课前提醒据此按日换算教学周）。 */
    public long termStartMillis() {
        String start = termStartText();
        if (TextUtils.isEmpty(start)) return 0;
        try {
            java.text.SimpleDateFormat format = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.CHINA);
            format.setLenient(false);
            java.util.Date begin = format.parse(start.trim());
            return begin == null ? 0 : begin.getTime();
        } catch (Exception ignored) {
            return 0;
        }
    }

    /** 学期结束日期原文 yyyy-MM-dd；没有返回空串。 */
    public String termEndText() {
        return cache.getString("termEnd", "");
    }

    /** 用户在课表里手动选定的教学周（只有用户真正选过才会有值）；没选过返回 0。 */
    public int selectedWeek() {
        try {
            String saved = store.getString("schedule_week", "");
            if (TextUtils.isEmpty(saved)) return 0;
            int value = Integer.parseInt(saved.trim());
            return value >= 1 ? value : 0;
        } catch (Exception ignored) {
            return 0;
        }
    }

    /**
     * 当前教学周：教务给了学期开始日期就按日期推算；
     * 没给校历时退回用户在课表里手动选定的周次（真人选择，不是编出来的）。
     * 两者都没有时返回 0，表示周次未知——界面据此显示「周次未同步」，
     * 不再默认第 1 周冒充真实周次。
     */
    public int currentWeekOrZero() {
        String start = cache.getString("termStart", "");
        if (!TextUtils.isEmpty(start)) {
            try {
                SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd", Locale.CHINA);
                Date begin = format.parse(start);
                if (begin != null) {
                    long days = (System.currentTimeMillis() - begin.getTime()) / (24L * 60 * 60 * 1000);
                    int week = (int) Math.floor(days / 7.0) + 1;
                    return Math.max(1, Math.min(maxWeeks(), week));
                }
            } catch (Exception ignored) { }
        }
        int manual = selectedWeek();
        if (manual >= 1) return Math.max(1, Math.min(maxWeeks(), manual));
        return 0;
    }

    /** 周次是否已知（教务校历或用户手选其一）。 */
    public boolean weekKnown() {
        return currentWeekOrZero() > 0;
    }

    /** 界面用的周次文案：知道就是「第 N 周」，不知道就如实说明还没同步。 */
    public String weekLabel() {
        int week = currentWeekOrZero();
        return week > 0 ? "第 " + week + " 周" : "周次未同步";
    }

    /** 当前教学周；周次未知时按第 1 周渲染表格，但界面不会把它当成真实本周。 */
    public int currentWeek() {
        int week = currentWeekOrZero();
        return week > 0 ? week : 1;
    }

    /**
     * 本学期总教学周数：优先用教务下发的学期起止日期算出的周数，
     * 其次用课表里出现的最大结束周，都没有则按常见 20 周。
     */
    public int maxWeeks() {
        String start = cache.getString("termStart", "");
        String end = cache.getString("termEnd", "");
        if (!TextUtils.isEmpty(start) && !TextUtils.isEmpty(end)) {
            try {
                SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd", Locale.CHINA);
                Date begin = format.parse(start);
                Date finish = format.parse(end);
                if (begin != null && finish != null && finish.after(begin)) {
                    long days = (finish.getTime() - begin.getTime()) / (24L * 60 * 60 * 1000);
                    int weeks = (int) Math.ceil(days / 7.0);
                    if (weeks > 0) return Math.max(1, Math.min(MAX_WEEKS, weeks));
                }
            } catch (Exception ignored) { }
        }
        int weeks = 0;
        for (Models.Course course : readCoursesFor(teachingSemester())) {
            weeks = Math.max(weeks, course.endWeek);
        }
        if (weeks > 0) return Math.max(1, Math.min(MAX_WEEKS, weeks));
        return 20;
    }

    /**
     * 读指定学期的课表：该学期已在教务登记过就精确返回（0 门就是 0 门），
     * 否则回落到主缓存。用于「今日课程/本周」这类必须跟着教学学期走的场景——
     * 用户手动切到往年学期时，首页不能跟着串。
     */
    public List<Models.Course> readCoursesFor(String semester) {
        if (TextUtils.isEmpty(semester)) return getCourses(context);
        if (readAvailableSemesters().contains(semester)) {
            loadSectionTimes();
            return withCustom(readCourses("courses_" + semester));
        }
        List<Models.Course> scoped = readCourses("courses_" + semester);
        if (!scoped.isEmpty()) {
            loadSectionTimes();
            return withCustom(scoped);
        }
        return getCourses(context);
    }

    /**
     * 把本地自定义课程并进教务课表。
     * 自定义课程只存在本机、不属于任何学期，所以不分学期，始终追加在末尾。
     */
    private List<Models.Course> withCustom(List<Models.Course> base) {
        List<Models.Course> merged = new ArrayList<>(base);
        List<Models.Course> custom = new LocalStore(context).getCustomCourses();
        if (!custom.isEmpty()) {
            Set<String> seen = new HashSet<>();
            for (Models.Course course : merged) {
                seen.add(course.dayOfWeek + ":" + course.startPeriod() + ":" + course.name);
            }
            for (Models.Course course : custom) {
                if (seen.add(course.dayOfWeek + ":" + course.startPeriod() + ":" + course.name)) {
                    merged.add(course);
                }
            }
        }
        return merged;
    }

    /** 本周要上的课（按单双周与周次范围过滤），始终用教学学期的课表。 */
    public List<Models.Course> getCoursesForWeek(int week) {
        List<Models.Course> result = new ArrayList<>();
        for (Models.Course course : readCoursesFor(teachingSemester())) {
            if (course.custom || course.activeInWeek(week)) result.add(course);
        }
        return result;
    }

    /** 某一天（1=周一）本周要上的课。 */
    public List<Models.Course> getCoursesForDay(int week, int dayOfWeek) {
        List<Models.Course> result = new ArrayList<>();
        for (Models.Course course : getCoursesForWeek(week)) {
            if (course.dayOfWeek == dayOfWeek) result.add(course);
        }
        return result;
    }

    /* ---------------- 真实数据（无内置回落） ---------------- */

    /** 当前学期的课；没同步过就是空列表（自定义课程仍会并进来）。 */
    public List<Models.Course> getCourses(Context ctx) {
        List<Models.Course> remote = readCourses();
        loadSectionTimes();
        return withCustom(remote);
    }

    /** 考试安排：只来自学校接口，没有就返回空列表。 */
    public List<Models.Exam> getExams() {
        return readExams();
    }

    /** 指定学期的成绩：只来自教务/平台同步。 */
    public List<Models.Grade> getGrades(String semester) {
        List<Models.Grade> result = new ArrayList<>();
        if (semester == null) return result;
        for (Models.Grade grade : readGrades()) {
            if (semester.equals(grade.semester)) result.add(grade);
        }
        return result;
    }

    /**
     * 可切换的学期：教务同步登记过的学期（含无课的），再并上真实成绩里出现过的学期。
     * 完全没有数据时返回空列表，由页面提示「尚未同步」。
     */
    public List<String> semesters() {
        List<String> result = new ArrayList<>(readAvailableSemesters());
        for (Models.Grade grade : readGrades()) {
            if (!TextUtils.isEmpty(grade.semester) && !result.contains(grade.semester)) {
                result.add(grade.semester);
            }
        }
        String current = currentSemesterKey();
        if (!TextUtils.isEmpty(current) && !result.contains(current)) result.add(current);
        return result;
    }

    /* ---------------- 解析：结构未知时宽松降级 ---------------- */

    /** 课表条目（实测字段）：kcmc 课程名、skdx 教师、skdd 地点、xqj 星期(1-7)、
     *  ksjc/jsjc 起止节次、qsjsz 周范围("1-16")、djz 单双周。 */
    private List<Models.Course> parseCourses(String data) {
        List<Models.Course> result = new ArrayList<>();
        JSONArray arr = findArray(data);
        if (arr == null) return result;
        // 服务端按「周次段/单双周」拆行（如 1-16、17-18、单周），同一门课会出现多条。
        // 合并键必须带上真实节次范围与单双周，否则会把不同课次并成一门，和教务对不上。
        java.util.LinkedHashMap<String, Models.Course> merged = new java.util.LinkedHashMap<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            String name = first(o, "kcmc", "courseName", "course_name", "name");
            if (TextUtils.isEmpty(name)) continue;
            if ("cancel".equalsIgnoreCase(o.optString("type", ""))) continue;

            int day = o.optInt("xqj", o.optInt("dayOfWeek", o.optInt("week", 1)));
            day = Math.max(1, Math.min(7, day));

            int startSection = o.optInt("ksjc", 0);
            int endSection = o.optInt("jsjc", 0);
            int section = startSection > 0
                    ? Math.max(0, Math.min(4, (startSection - 1) / 2))
                    : Math.max(0, Math.min(4, o.optInt("section", 0)));

            int oddEven = o.optInt("dsz", o.optInt("oddEven", 0));   // dsz: 0 每周 / 1 单周 / 2 双周
            if (oddEven < 0 || oddEven > 2) oddEven = 0;

            int startWeek = 1, endWeek = 18;
            String weeks = o.optString("qsjsz", "");
            if (!TextUtils.isEmpty(weeks)) {
                String[] parts = weeks.replace("周", "").split("-");
                try {
                    startWeek = Integer.parseInt(parts[0].trim());
                    endWeek = parts.length > 1 ? Integer.parseInt(parts[1].trim()) : startWeek;
                } catch (Exception ignored) { }
            }

            String teacher = first(o, "skdx", "teacher", "teacherName", "skjs");
            String room = first(o, "skdd", "room", "classRoom", "cdmc");
            // djz 是节次索引，不参与合并键；单双周用 dsz。
            String key = name + "|" + teacher + "|" + room + "|" + day + "|" + startSection + "-" + endSection
                    + "|" + oddEven;

            Models.Course existing = merged.get(key);
            if (existing != null) {
                existing.startWeek = Math.min(existing.startWeek, startWeek);
                existing.endWeek = Math.max(existing.endWeek, endWeek);
                if (!TextUtils.isEmpty(weeks)) {
                    existing.weeksText = TextUtils.isEmpty(existing.weeksText)
                            ? weeks : (existing.weeksText.contains(weeks) ? existing.weeksText : existing.weeksText + "," + weeks);
                }
                continue;
            }
            Models.Course course = new Models.Course(
                    "remote_" + merged.size() + "_" + o.optString("xlh", String.valueOf(i)),
                    name, teacher, room, day, section, startWeek, endWeek,
                    merged.size() % 6, false);
            course.startSection = startSection;
            course.endSection = endSection > 0 ? endSection : (startSection > 0 ? startSection + 1 : 0);
            course.oddEven = oddEven;
            course.weeksText = TextUtils.isEmpty(weeks) ? "" : weeks;
            merged.put(key, course);
        }
        result.addAll(merged.values());
        return result;
    }

    private List<Models.Exam> parseExams(String data) {
        List<Models.Exam> result = new ArrayList<>();
        JSONArray arr = findArray(data);
        if (arr == null) return result;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            long time = o.optLong("examTime", o.optLong("time", 0L));
            if (time <= 0) time = parseDateTime(first(o, "kssj", "ksrq", "examDate", "date"));
            if (time <= 0) continue;
            Models.Exam exam = new Models.Exam("remote_exam_" + i,
                    first(o, "kcmc", "courseName", "name"),
                    first(o, "ksmc", "examType", "type"),
                    time,
                    first(o, "skdd", "ksdd", "room", "cdmc"),
                    first(o, "zwh", "seat"),
                    first(o, "bz", "note", ""));
            // kssj 若是 "09:00~11:00" 这样的时段文本，把终点解析出来；给的是毫秒则没有区间，返回 0。
            exam.endMillis = Times.parseExamEndMoment(first(o, "ksrq", "examDate", "date"),
                    first(o, "kssj", "kskssj", ""));
            result.add(exam);
        }
        return result;
    }

    /** 解析 "2026-12-07 09:00" 这类时间串。 */
    private static long parseDateTime(String text) {
        if (TextUtils.isEmpty(text)) return 0L;
        String value = text.trim().replace("/", "-").replace("T", " ");
        String[] patterns = {"yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd HH:mm", "yyyy-MM-dd"};
        for (String pattern : patterns) {
            try {
                SimpleDateFormat format = new SimpleDateFormat(pattern, Locale.CHINA);
                Date date = format.parse(value);
                if (date != null) return date.getTime();
            } catch (Exception ignored) { }
        }
        return 0L;
    }

    private List<Models.Grade> parseGrades(String data) {
        List<Models.Grade> result = new ArrayList<>();
        JSONArray arr = findArray(data);
        if (arr == null) return result;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            String course = first(o, "kcmc", "courseName", "name");
            if (TextUtils.isEmpty(course)) continue;
            Models.Grade grade = new Models.Grade(
                    first(o, "xn", "xq", "semester", "term"),
                    course,
                    first(o, "kcxz", "type", "courseType"),
                    o.optDouble("xf", o.optDouble("credit", 0)),
                    o.optInt("zscj", o.optInt("cj", o.optInt("score", 0))));
            String rawScore = first(o, "zscj", "cj", "score", "bfzcj");
            if (!TextUtils.isEmpty(rawScore)) grade.scoreText = rawScore.trim();
            grade.examType = first(o, "ksxz", "examType");
            double jd = o.optDouble("jd", -1);
            if (jd < 0) jd = o.optDouble("jdzy", -1);
            grade.schoolPoint = jd;
            grade.creditPoint = o.optDouble("xfjd", -1);
            result.add(grade);
        }
        return result;
    }

    /** data 可能是数组、对象或加密串；统一找到第一个「元素是对象」的数组。 */
    private JSONArray findArray(String data) {
        if (TextUtils.isEmpty(data)) return null;
        String text = data.trim();
        if (!text.startsWith("[") && !text.startsWith("{")) {
            try {
                text = new ApiClient(new ApiConfig(context)).decrypt(data.trim());
            } catch (Exception ignored) {
                return null;
            }
        }
        try {
            Object root = text.startsWith("[") ? new JSONArray(text) : new JSONObject(text);
            return locateArray(root);
        } catch (Exception ignored) {
            return null;
        }
    }

    private JSONArray locateArray(Object node) {
        if (node instanceof JSONArray) {
            JSONArray arr = (JSONArray) node;
            if (arr.length() > 0 && arr.optJSONObject(0) != null) return arr;
            for (int i = 0; i < arr.length(); i++) {
                JSONArray found = locateArray(arr.opt(i));
                if (found != null) return found;
            }
            return null;
        }
        if (node instanceof JSONObject) {
            JSONObject obj = (JSONObject) node;
            java.util.Iterator<String> it = obj.keys();
            while (it.hasNext()) {
                JSONArray found = locateArray(obj.opt(it.next()));
                if (found != null) return found;
            }
        }
        return null;
    }

    private static String first(JSONObject o, String... keys) {
        for (String key : keys) {
            String v = o.optString(key, null);
            if (!TextUtils.isEmpty(v) && !"null".equals(v)) return v;
        }
        return "";
    }

    private String toJsonCourses(List<Models.Course> courses) {
        JSONArray arr = new JSONArray();
        for (Models.Course c : courses) {
            JSONObject o = new JSONObject();
            try {
                o.put("name", c.name).put("teacher", c.teacher).put("room", c.room)
                        .put("day", c.dayOfWeek).put("section", c.section)
                        .put("startWeek", c.startWeek).put("endWeek", c.endWeek).put("color", c.colorIndex)
                        .put("startSection", c.startSection).put("endSection", c.endSection)
                        .put("oddEven", c.oddEven).put("weeks", c.weeksText == null ? "" : c.weeksText);
                arr.put(o);
            } catch (Exception ignored) { }
        }
        return arr.toString();
    }

    private String toJsonExams(List<Models.Exam> exams) {
        JSONArray arr = new JSONArray();
        for (Models.Exam e : exams) {
            JSONObject o = new JSONObject();
            try {
                o.put("id", e.id).put("course", e.course).put("type", e.type)
                        .put("time", e.timeMillis).put("end", e.endMillis)
                        .put("room", e.room).put("seat", e.seat).put("note", e.note);
                arr.put(o);
            } catch (Exception ignored) { }
        }
        return arr.toString();
    }

    private String toJsonGrades(List<Models.Grade> grades) {
        JSONArray arr = new JSONArray();
        for (Models.Grade g : grades) {
            JSONObject o = new JSONObject();
            try {
                o.put("semester", g.semester).put("course", g.course).put("type", g.type)
                        .put("credit", g.credit).put("score", g.score)
                        .put("scoreText", g.scoreText == null ? "" : g.scoreText)
                        .put("examType", g.examType == null ? "" : g.examType)
                        .put("schoolPoint", g.schoolPoint)
                        .put("creditPoint", g.creditPoint)
                        .put("usualScore", g.usualScore)
                        .put("finalScore", g.finalScore)
                        .put("rank", g.rank == null ? "" : g.rank);
                arr.put(o);
            } catch (Exception ignored) { }
        }
        return arr.toString();
    }

    /**
     * 读课表：优先读「当前学期」那一份（教务同步按学期各自缓存），
     * 没有该学期的缓存时回落到主缓存 "courses"。
     */
    private List<Models.Course> readCourses() {
        String key = currentSemesterKey();
        if (!TextUtils.isEmpty(key)) {
            // 该学期在教务里确实存在（同步时登记过）：即使一门课都没有，也返回空课表，
            // 不能回落成别的学期的课，否则切到空学期还显示上学期课程。
            if (readAvailableSemesters().contains(key)) return readCourses("courses_" + key);
            List<Models.Course> scoped = readCourses("courses_" + key);
            if (!scoped.isEmpty()) return scoped;
        }
        return readCourses("courses");
    }

    /** 从指定 key 读课表缓存（主缓存 "courses" 或按学期的 "courses_<key>"）。 */
    private List<Models.Course> readCourses(String key) {
        List<Models.Course> result = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(cache.getString(key, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Models.Course course = new Models.Course("remote_" + i, o.getString("name"), o.optString("teacher"),
                        o.optString("room"), o.optInt("day", 1), o.optInt("section", 0),
                        o.optInt("startWeek", 1), o.optInt("endWeek", 18), o.optInt("color", i % 6), false);
                course.startSection = o.optInt("startSection", 0);
                course.endSection = o.optInt("endSection", 0);
                course.oddEven = o.optInt("oddEven", 0);
                course.weeksText = o.optString("weeks", "");
                result.add(course);
            }
        } catch (Exception ignored) { }
        return result;
    }

    private List<Models.Exam> readExams() {
        List<Models.Exam> result = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(cache.getString("exams", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Models.Exam exam = new Models.Exam(o.optString("id", "remote_" + i), o.optString("course"),
                        o.optString("type"), o.optLong("time", 0), o.optString("room"),
                        o.optString("seat"), o.optString("note"));
                exam.endMillis = o.optLong("end", 0); // 旧缓存没有该字段时为 0，状态判定走默认时长
                result.add(exam);
            }
        } catch (Exception ignored) { }
        return result;
    }

    private List<Models.Grade> readGrades() {
        List<Models.Grade> result = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(cache.getString("grades", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Models.Grade grade = new Models.Grade(o.optString("semester"), o.optString("course"),
                        o.optString("type"), o.optDouble("credit", 0), o.optInt("score", 0));
                grade.scoreText = o.optString("scoreText", grade.scoreText);
                grade.examType = o.optString("examType", "");
                grade.schoolPoint = o.optDouble("schoolPoint", -1);
                grade.creditPoint = o.optDouble("creditPoint", -1);
                grade.usualScore = o.optDouble("usualScore", -1);
                grade.finalScore = o.optDouble("finalScore", -1);
                grade.rank = o.optString("rank", "");
                result.add(grade);
            }
        } catch (Exception ignored) { }
        return result;
    }
}
