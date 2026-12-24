package cn.ztu.campus.data;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 本地持久化：只保存用户主动添加的数据和偏好，不保存账号密码。
 *
 * 数据按账号分命名空间（学号优先，其次移动平台 userId）：换人登录后看到的是自己的
 * 自定义课程、周次与提醒，不会串到上一个账号。未登录时用无前缀的「游客」空间；
 * 从游客升级到登录用户时，会把旧的无前缀数据迁移一次过去，不会丢。
 */
public class LocalStore {
    private static final String PREFS = "zt_campus_local";
    private static final String KEY_COURSES = "custom_courses";
    private static final String KEY_REMINDERS = "exam_reminders";
    private final SharedPreferences prefs;
    private final Context appContext;
    /** 账号命名空间前缀（形如 "u202500000001_"）；未登录为空串。 */
    private final String prefix;

    public LocalStore(Context context) {
        appContext = context.getApplicationContext();
        prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        prefix = accountPrefix(context);
    }

    /** 账号标识：优先真实学号，其次移动平台 userId；都没有就是游客。 */
    private static String accountPrefix(Context context) {
        if (context == null) return "";
        String id = "";
        try {
            id = Identity.of(context).studentId;
        } catch (Exception ignored) { }
        if (id == null || id.trim().isEmpty()) {
            try {
                id = new cn.ztu.campus.net.ApiConfig(context).sessionUserId;
            } catch (Exception ignored) { }
        }
        if (id == null) return "";
        String clean = id.trim().replaceAll("[^A-Za-z0-9]", "");
        return clean.isEmpty() ? "" : "u" + clean + "_";
    }

    /** 带命名空间的键。 */
    private String key(String name) {
        return prefix.isEmpty() ? name : prefix + name;
    }

    /**
     * 读字符串：优先本账号；本账号没有而同名旧键存在（登录前的游客数据）时迁移过来。
     * 迁移只做一次，之后两个账号互不影响。
     */
    public String getString(String key, String fallback) {
        String scoped = key(key);
        if (scoped.equals(key) || prefs.contains(scoped)) return prefs.getString(scoped, fallback);
        if (prefs.contains(key)) {
            String legacy = prefs.getString(key, fallback);
            if (legacy != null) prefs.edit().putString(scoped, legacy).apply();
            return legacy == null ? fallback : legacy;
        }
        return fallback;
    }

    public void putString(String key, String value) {
        prefs.edit().putString(key(key), value).apply();
    }

    public boolean getBool(String key, boolean fallback) {
        String scoped = key(key);
        if (scoped.equals(key) || prefs.contains(scoped)) return prefs.getBoolean(scoped, fallback);
        if (prefs.contains(key)) {
            boolean legacy = prefs.getBoolean(key, fallback);
            prefs.edit().putBoolean(scoped, legacy).apply();
            return legacy;
        }
        return fallback;
    }

    public void putBool(String key, boolean value) {
        prefs.edit().putBoolean(key(key), value).apply();
    }

    public List<Models.Course> getCustomCourses() {
        List<Models.Course> result = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(getString(KEY_COURSES, "[]"));
            for (int i = 0; i < array.length(); i++) {
                try {
                    JSONObject o = array.getJSONObject(i);
                    Models.Course course = new Models.Course(
                        o.getString("id"), o.getString("name"), o.getString("teacher"),
                        o.getString("room"), o.getInt("day"), o.getInt("section"),
                        o.getInt("startWeek"), o.getInt("endWeek"), o.optInt("color", 0), true);
                        course.startSection = o.optInt("startSection", 0);
                        course.endSection = o.optInt("endSection", 0);
                        course.oddEven = o.optInt("oddEven", 0);
                        course.weeksText = o.optString("weeksText", "");
                        result.add(course);
                } catch (JSONException ignored) {
                    // 单条损坏只跳过该条，不影响其它自定义课程。
                }
            }
        } catch (JSONException ignored) {
            // 损坏的自定义数据不阻塞内置课表。
        }
        return result;
    }

    public void addCourse(Models.Course course) {
        List<Models.Course> all = getCustomCourses();
        all.add(course);
        saveCourses(all);
    }

    public void deleteCourse(String id) {
        List<Models.Course> all = getCustomCourses();
        List<Models.Course> kept = new ArrayList<>();
        for (Models.Course course : all) {
            if (!course.id.equals(id)) kept.add(course);
        }
        saveCourses(kept);
    }

    public void clearCustomCourses() {
        prefs.edit().remove(key(KEY_COURSES)).apply();
        cn.ztu.campus.widget.ScheduleWidgetProvider.updateAll(appContext);
        // 课前提醒：课表变了要重排，否则已删课程的闹钟会变成幽灵闹钟。
        try {
            cn.ztu.campus.reminder.CourseReminderHelper.rescheduleUpcoming(appContext);
            cn.ztu.campus.reminder.ClassProgressHelper.rescheduleToday(appContext);
        } catch (Throwable ignored) { }
    }

    private void saveCourses(List<Models.Course> courses) {
        JSONArray array = new JSONArray();
        for (Models.Course c : courses) {
            JSONObject o = new JSONObject();
            try {
                o.put("id", c.id);
                o.put("name", c.name);
                o.put("teacher", c.teacher);
                o.put("room", c.room);
                o.put("day", c.dayOfWeek);
                o.put("section", c.section);
                o.put("startWeek", c.startWeek);
                o.put("endWeek", c.endWeek);
                o.put("color", c.colorIndex);
                o.put("startSection", c.startSection);
                o.put("endSection", c.endSection);
                o.put("oddEven", c.oddEven);
                o.put("weeksText", c.weeksText == null ? "" : c.weeksText);
                array.put(o);
            } catch (JSONException ignored) { }
        }
        String previous = getString(KEY_COURSES, "[]");
        prefs.edit().putString(key(KEY_COURSES) + "_backup", previous)
                .putString(key(KEY_COURSES), array.toString()).apply();
        cn.ztu.campus.widget.ScheduleWidgetProvider.updateAll(appContext);
        // 课前提醒：新增/删除自定义课程都走到这里，统一重排今明两天的闹钟。
        try {
            cn.ztu.campus.reminder.CourseReminderHelper.rescheduleUpcoming(appContext);
            cn.ztu.campus.reminder.ClassProgressHelper.rescheduleToday(appContext);
        } catch (Throwable ignored) { }
    }

    public Set<String> getReminders() {
        String scoped = key(KEY_REMINDERS);
        if (scoped.equals(KEY_REMINDERS) || prefs.contains(scoped)) {
            return new HashSet<>(prefs.getStringSet(scoped, new HashSet<>()));
        }
        // 游客时期设过的提醒迁移到当前账号。
        Set<String> legacy = new HashSet<>(prefs.getStringSet(KEY_REMINDERS, new HashSet<>()));
        if (!legacy.isEmpty()) prefs.edit().putStringSet(scoped, legacy).apply();
        return legacy;
    }

    public void setReminder(String examId, boolean enabled) {
        Set<String> values = getReminders();
        if (enabled) values.add(examId); else values.remove(examId);
        prefs.edit().putStringSet(key(KEY_REMINDERS), new HashSet<>(values)).apply();
    }

    /**
     * 重置：清掉本账号命名空间下的全部键（含自定义课程、偏好、提醒），
     * 以及未分命名空间的旧数据；其他账号的数据保持不动。
     */
    public void wipeAll() {
        SharedPreferences.Editor editor = prefs.edit();
        for (String name : prefs.getAll().keySet()) {
            if (name.isEmpty()) continue;
            boolean mine = !prefix.isEmpty() && name.startsWith(prefix);
            boolean legacy = !isScoped(name);
            if (mine || legacy) editor.remove(name);
        }
        editor.apply();
    }

    /**
     * 删掉本账号命名空间下以 prefix 开头的键，返回删除条数。
     * 用于「提醒已弹」这类会随考试增多的短命标记：考试取消或提前量改了要能一次清干净。
     */
    public int clearByPrefix(String prefix) {
        if (prefix == null || prefix.isEmpty()) return 0;
        String scoped = key(prefix);
        SharedPreferences.Editor editor = prefs.edit();
        int removed = 0;
        for (String name : prefs.getAll().keySet()) {
            if (name != null && name.startsWith(scoped)) {
                editor.remove(name);
                removed++;
            }
        }
        if (removed > 0) editor.apply();
        return removed;
    }

    /** 判断某个键是否已被某个账号命名空间占用（uXXXX_ 形式）。 */
    private static boolean isScoped(String name) {
        return name.matches("^u[A-Za-z0-9]+_.+");
    }

    /** 导出课表 JSON；学期标签由调用方传真实学期，避免写死学年。 */
    public String exportCourses(List<Models.Course> courses, String semesterLabel) {
        JSONArray array = new JSONArray();
        for (Models.Course c : courses) {
            JSONObject o = new JSONObject();
            try {
                o.put("name", c.name);
                o.put("teacher", c.teacher);
                o.put("room", c.room);
                o.put("dayOfWeek", c.dayOfWeek);
                o.put("section", c.sectionText());
                o.put("weeks", c.startWeek + "-" + c.endWeek);
                array.put(o);
            } catch (JSONException ignored) { }
        }
        JSONObject root = new JSONObject();
        try {
            root.put("app", "昭院通");
            root.put("formatVersion", 1);
            root.put("semester", semesterLabel == null ? "" : semesterLabel);
            root.put("courses", array);
        } catch (JSONException ignored) { }
        return root.toString();
    }
}
