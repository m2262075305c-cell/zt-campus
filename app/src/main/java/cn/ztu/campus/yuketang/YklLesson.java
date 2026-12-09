package cn.ztu.campus.yuketang;

import org.json.JSONObject;

/**
 * 一个雨课堂课堂（正在上课的 lesson）。
 *
 * <p>字段来自 {@code GET /api/v3/classroom/on-lesson-upcoming-exam} 的
 * {@code data.onLessonClassrooms[]}。签到后还会补齐 token 三件套。
 */
public final class YklLesson {
    public long lessonId;
    public long classroomId;
    public String classroomName = "";
    public String courseName = "";
    public String title = "";
    /** 毫秒时间戳；服务端没给就是 0，UI 要按「—」显示而不是 1970。 */
    public long startTime;

    /** 签到后得到：WebSocket hello 的 auth。 */
    public String lessonToken = "";
    /** 签到后得到：WebSocket hello 的 userid。 */
    public String identityId = "";
    /**
     * 签到响应头 {@code Set-Auth}，PPT / 答题接口的 {@code Authorization: Bearer ...}。
     * 每次响应都可能刷新，调用方要持续覆盖。
     */
    public String authorization = "";

    public boolean isSignedIn() {
        return !lessonToken.isEmpty() && !identityId.isEmpty();
    }

    public static YklLesson fromJson(JSONObject obj) {
        if (obj == null) return null;
        YklLesson lesson = new YklLesson();
        lesson.lessonId = obj.optLong("lessonId", 0);
        lesson.classroomId = obj.optLong("classroomId", 0);
        lesson.classroomName = optText(obj, "classroomName");
        lesson.courseName = optText(obj, "courseName");
        lesson.title = optText(obj, "title");
        lesson.startTime = obj.optLong("startTime", 0);
        if (lesson.lessonId == 0) return null;
        return lesson;
    }

    static String optText(JSONObject obj, String key) {
        if (obj == null || obj.isNull(key)) return "";
        String value = obj.optString(key, "");
        return "null".equals(value) ? "" : value;
    }

    /** 展示名：优先课程名，其次班级名，最后兜底。 */
    public String displayName() {
        if (!courseName.isEmpty()) return courseName;
        if (!classroomName.isEmpty()) return classroomName;
        return "课堂 " + lessonId;
    }

    @Override
    public String toString() {
        return displayName() + " (lessonId=" + lessonId + ")";
    }
}
