package cn.ztu.campus.yuketang;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 雨课堂作业模型与解析（纯逻辑，JVM 单测覆盖）。
 *
 * <p>接口口径来自长江雨课堂网页版逆向（ScriptCat「长江雨课堂课件抓取助手」、
 * mashiachers/yuketang-ddl-helper 的 API_RESEARCH，均为公开仓库实盘验证）：
 * <ul>
 *   <li>课程列表 {@code /v2/api/web/courses/list?identity=2} → {@code data.list[]}，
 *       每项 {@code classroom_id}、{@code name}（班级名）、{@code course.{id,name}}。</li>
 *   <li>课程日志 {@code /v2/api/web/logs/learn/{classroom_id}?actype=-1&page={p}&offset={n}&sort=-1}
 *       → {@code data.activities[]}，{@code type == 19} 是作业；
 *       {@code content.leaf_id}、{@code content.score_d}（截止时间，<b>epoch 毫秒</b>，
 *       参考项目文档说是秒，2026-12-23 长江雨课堂实盘是 13 位毫秒，解析时两种都认）、
 *       {@code content.is_assessed}（已交，<b>长江雨课堂实盘可能不下发这个字段</b>，
 *       不下发时提交状态按未知处理，不猜）；{@code data.has_more} 控制翻页，
 *       注意 {@code offset} 是每页条数不是跳过数。</li>
 *   <li>{@code type == 5} 是试卷/测验形式的作业（如「马原第四次作业」），
 *       截止时间在 {@code deadline}（epoch 毫秒，0=没设），
 *       交卷状态用 {@code progress >= problem_count} 判定。</li>
 * </ul>
 * 失败语义：雨课堂用 HTTP 200 + code!=0 表示失败，解析层只认 code==0，
 * 拿不到数据返回空列表，绝不伪造。
 * 注意：/v2/api/web/* 网页端接口的成功字段是 {@code errcode:0}/{@code errmsg}，
 * App 端 /api/v3/* 才是 {@code code:0}/{@code msg}（2026-12-23 真机实盘确认），
 * 解析时两种都认。
 */
public final class YuketangHomework {

    /** 课程日志里「作业」的活动类型。 */
    public static final int TYPE_HOMEWORK = 19;
    /** 课程日志里「试卷/测验形式的作业」的活动类型。 */
    public static final int TYPE_QUIZ = 5;

    /** 作业形态：普通作业。 */
    public static final String KIND_HOMEWORK = "homework";
    /** 作业形态：试卷/测验。 */
    public static final String KIND_QUIZ = "quiz";

    /** 紧急度：已截止。 */
    public static final int URGENCY_OVERDUE = 0;
    /** 紧急度：紧急，距截止不足 3 小时。 */
    public static final int URGENCY_CRITICAL = 1;
    /** 紧急度：警告，距截止不足 24 小时。 */
    public static final int URGENCY_WARNING = 2;
    /** 紧急度：安全。 */
    public static final int URGENCY_SAFE = 3;
    /** 紧急度：老师没设截止时间。 */
    public static final int URGENCY_NO_DEADLINE = 4;

    public static final long HOUR_MS = 60L * 60L * 1000L;
    /** 提醒里程碑：截止前 24 小时与 3 小时各提醒一次。 */
    public static final long[] REMIND_LEAD_MS = {24 * HOUR_MS, 3 * HOUR_MS};

    /** 一门课的最小标识。 */
    public static final class Course {
        public String classroomId = "";
        public String courseId = "";
        /** 课程名（course.name），缺了退回班级名。 */
        public String name = "";
    }

    public String id = "";
    public String classroomId = "";
    public String courseName = "";
    public String title = "";
    /** 截止时间（毫秒）；0 表示老师没设截止。 */
    public long deadlineMillis;
    /** 发布时间（毫秒）。 */
    public long publishMillis;
    /** 是否已交（雨课堂 is_assessed 口径；接口不下发该字段时保持 false，不猜）。 */
    public boolean submitted;
    /** 形态：{@link #KIND_HOMEWORK} 或 {@link #KIND_QUIZ}。 */
    public String kind = KIND_HOMEWORK;

    /** 解析课程列表响应；非业务成功或无数据返回空列表。 */
    public static List<Course> parseCourses(String raw) {
        List<Course> courses = new ArrayList<>();
        JSONObject json = parse(raw);
        if (json == null || !isOk(json)) return courses;
        JSONObject data = json.optJSONObject("data");
        JSONArray list = data == null ? null : data.optJSONArray("list");
        if (list == null) return courses;
        for (int i = 0; i < list.length(); i++) {
            JSONObject row = list.optJSONObject(i);
            if (row == null) continue;
            Course course = new Course();
            course.classroomId = row.optString("classroom_id", "").trim();
            if (course.classroomId.isEmpty() || "null".equals(course.classroomId)) continue;
            String className = row.optString("name", "").trim();
            JSONObject inner = row.optJSONObject("course");
            if (inner != null) {
                course.courseId = inner.optString("id", "").trim();
                course.name = inner.optString("name", "").trim();
            }
            if (course.name.isEmpty()) course.name = className;
            courses.add(course);
        }
        return courses;
    }

    /** 课程日志是否还有下一页。 */
    public static boolean hasMore(String raw) {
        JSONObject json = parse(raw);
        if (json == null || !isOk(json)) return false;
        JSONObject data = json.optJSONObject("data");
        return data != null && data.optBoolean("has_more", false);
    }

    /**
     * 解析一页课程日志里的作业条目。
     *
     * @param classroomId 这门课的班级 id（日志路径里的那个）
     * @param courseName  课程名（来自课程列表，日志本身不带）
     */
    public static List<YuketangHomework> parseLogs(String raw, String classroomId, String courseName) {
        List<YuketangHomework> items = new ArrayList<>();
        JSONObject json = parse(raw);
        if (json == null || !isOk(json)) return items;
        JSONObject data = json.optJSONObject("data");
        JSONArray activities = data == null ? null : data.optJSONArray("activities");
        if (activities == null) return items;
        for (int i = 0; i < activities.length(); i++) {
            JSONObject row = activities.optJSONObject(i);
            if (row == null) continue;
            int type = row.optInt("type", -1);
            if (type != TYPE_HOMEWORK && type != TYPE_QUIZ) continue;
            YuketangHomework hw = new YuketangHomework();
            hw.classroomId = classroomId == null ? "" : classroomId;
            hw.courseName = courseName == null ? "" : courseName;
            hw.id = row.optString("id", "").trim();
            hw.title = stripHtml(row.optString("title", "")).trim();
            if (type == TYPE_QUIZ) {
                // 试卷/测验：只收设了截止时间的（没截止的不存在「提醒」对象）。
                hw.deadlineMillis = toMillis(row.optLong("deadline", 0L));
                if (hw.deadlineMillis <= 0L) continue;
                hw.kind = KIND_QUIZ;
                long problemCount = row.optLong("problem_count", 0L);
                hw.submitted = problemCount > 0L
                        && row.optLong("progress", 0L) >= problemCount;
                if (hw.title.isEmpty()) hw.title = "未命名试卷";
            } else {
                if (hw.title.isEmpty()) hw.title = "未命名作业";
                JSONObject content = row.optJSONObject("content");
                if (content != null) {
                    // score_d 实盘是 13 位毫秒（文档说是秒），两种都认；0 或缺省视为没设截止。
                    hw.deadlineMillis = toMillis(content.optLong("score_d", 0L));
                    hw.submitted = content.optBoolean("is_assessed", false);
                    if (hw.id.isEmpty()) hw.id = content.optString("leaf_id", "").trim();
                }
            }
            hw.publishMillis = toMillis(row.optLong("create_time", 0L));
            if (hw.id.isEmpty()) hw.id = hw.classroomId + "|" + hw.title + "|" + hw.deadlineMillis;
            items.add(hw);
        }
        return items;
    }

    /** 时间戳转毫秒：参考文档说秒、实盘是毫秒，按位数两种都认。 */
    static long toMillis(long epoch) {
        if (epoch <= 0L) return 0L;
        return epoch < 1000000000000L ? epoch * 1000L : epoch;
    }

    /** 紧急度分级（参考 Rain-Classroom 插件阈值：>24h 安全、<24h 警告、<3h 紧急）。 */
    public static int urgency(long deadlineMillis, long nowMillis) {
        if (deadlineMillis <= 0L) return URGENCY_NO_DEADLINE;
        long remain = deadlineMillis - nowMillis;
        if (remain <= 0L) return URGENCY_OVERDUE;
        if (remain < 3 * HOUR_MS) return URGENCY_CRITICAL;
        if (remain < 24 * HOUR_MS) return URGENCY_WARNING;
        return URGENCY_SAFE;
    }

    /** 剩余时间文案：「剩 2 天 3 小时」「剩 45 分钟」「已截止」「截止待定」。 */
    public static String remainText(long deadlineMillis, long nowMillis) {
        if (deadlineMillis <= 0L) return "截止待定";
        long remain = deadlineMillis - nowMillis;
        if (remain <= 0L) return "已截止";
        long minutes = (remain + 59L * 1000L) / (60L * 1000L);
        if (minutes < 60L) return "剩 " + minutes + " 分钟";
        long hours = minutes / 60L;
        if (hours < 24L) return "剩 " + hours + " 小时";
        long days = hours / 24L;
        long restHours = hours % 24L;
        return restHours == 0L ? "剩 " + days + " 天" : "剩 " + days + " 天 " + restHours + " 小时";
    }

    /** 截止时间格式化（MM-dd HH:mm）。 */
    public static String formatDeadline(long deadlineMillis) {
        if (deadlineMillis <= 0L) return "截止待定";
        java.text.SimpleDateFormat format = new java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.CHINA);
        return format.format(new java.util.Date(deadlineMillis));
    }

    /**
     * 排序：未交在前按截止升序（无截止的排未交最后），已交/已截止沉底。
     * 同时按活动 id 去重（多页翻页可能重复返回）。
     */
    public static List<YuketangHomework> dedupAndSort(List<YuketangHomework> items, long nowMillis) {
        Map<String, YuketangHomework> unique = new LinkedHashMap<>();
        if (items != null) {
            for (YuketangHomework hw : items) {
                if (hw == null || hw.id == null || hw.id.isEmpty()) continue;
                YuketangHomework old = unique.get(hw.id);
                // 后抓到的提交状态更可信：已交优先保留。
                if (old == null || (hw.submitted && !old.submitted)) unique.put(hw.id, hw);
            }
        }
        List<YuketangHomework> out = new ArrayList<>(unique.values());
        Collections.sort(out, new Comparator<YuketangHomework>() {
            @Override
            public int compare(YuketangHomework a, YuketangHomework b) {
                int ra = rank(a, nowMillis);
                int rb = rank(b, nowMillis);
                if (ra != rb) return ra - rb;
                return Long.compare(sortKey(a), sortKey(b));
            }
        });
        return out;
    }

    /** 排序档位：0=未交有截止，1=未交无截止，2=已交未截止，3=已截止/已交截止。 */
    private static int rank(YuketangHomework hw, long nowMillis) {
        boolean overdue = hw.deadlineMillis > 0L && hw.deadlineMillis <= nowMillis;
        if (overdue) return 3;
        if (!hw.submitted) return hw.deadlineMillis > 0L ? 0 : 1;
        return 2;
    }

    private static long sortKey(YuketangHomework hw) {
        return hw.deadlineMillis > 0L ? hw.deadlineMillis : Long.MAX_VALUE - hw.publishMillis;
    }

    /** 去掉公告式标题里的 HTML 标签（日志 title 可能带 <b> 等）。 */
    public static String stripHtml(String html) {
        if (html == null) return "";
        return html.replaceAll("<[^>]+>", "").replace("&nbsp;", " ").trim();
    }

    /** 序列化为 JSON 数组字符串（本地缓存用）。 */
    public static String toJson(List<YuketangHomework> items) {
        JSONArray array = new JSONArray();
        if (items != null) {
            for (YuketangHomework hw : items) {
                if (hw == null) continue;
                JSONObject o = new JSONObject();
                try {
                    o.put("id", hw.id);
                    o.put("cid", hw.classroomId);
                    o.put("course", hw.courseName);
                    o.put("title", hw.title);
                    o.put("ddl", hw.deadlineMillis);
                    o.put("pub", hw.publishMillis);
                    o.put("done", hw.submitted);
                    o.put("kind", hw.kind);
                } catch (Exception ignored) {
                    // org.json put 基本不抛；防御性忽略
                }
                array.put(o);
            }
        }
        return array.toString();
    }

    /** 从本地缓存 JSON 还原。 */
    public static List<YuketangHomework> fromJson(String raw) {
        List<YuketangHomework> items = new ArrayList<>();
        if (raw == null || raw.trim().isEmpty()) return items;
        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                JSONObject o = array.optJSONObject(i);
                if (o == null) continue;
                YuketangHomework hw = new YuketangHomework();
                hw.id = o.optString("id", "");
                hw.classroomId = o.optString("cid", "");
                hw.courseName = o.optString("course", "");
                hw.title = o.optString("title", "");
                hw.deadlineMillis = o.optLong("ddl", 0L);
                hw.publishMillis = o.optLong("pub", 0L);
                hw.submitted = o.optBoolean("done", false);
                hw.kind = o.optString("kind", KIND_HOMEWORK);
                if (!hw.id.isEmpty()) items.add(hw);
            }
        } catch (Exception ignored) {
            // 缓存损坏返回空列表，下次同步重建
        }
        return items;
    }

    /** 业务成功判定：网页端 errcode==0，App 端 code==0，两种都认。 */
    static boolean isOk(JSONObject json) {
        if (json == null) return false;
        if (json.has("errcode")) return json.optInt("errcode", -1) == 0;
        return json.optInt("code", -1) == 0;
    }

    private static JSONObject parse(String raw) {
        if (raw == null) return null;
        String text = raw.trim();
        if (text.isEmpty() || !text.startsWith("{")) return null;
        try {
            return new JSONObject(text);
        } catch (Exception exc) {
            return null;
        }
    }

    public YuketangHomework() {}
}
