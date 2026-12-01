package cn.ztu.campus.data;

/**
 * 成绩页年级过滤的生命周期策略（纯逻辑，无 Android 依赖，可 JVM 单测）。
 *
 * 1.8.7 的缺陷：gradeFilter 一旦选中，切学期、退出登录、教务重同步后如果还能匹配到学期，
 * 界面会一直停在该年级上，用户看不出被过滤。1.8.8 起把过滤绑定到「身份 + 学期」上下文：
 * 上下文一变就清空，并在 UI 上明示当前过滤。
 */
public final class GradeFilterPolicy {
    private GradeFilterPolicy() { }

    /**
     * 上下文：学号 + 身份来源 + 教务会话 + 当前学期。任一变化都要让过滤失效。
     * 参数允许为 null，统一按空串处理。
     */
    public static String context(String studentId, String source, boolean jwxtSession, String semester) {
        return (studentId == null ? "" : studentId.trim()) + "|"
                + (source == null ? "" : source.trim()) + "|"
                + (jwxtSession ? "1" : "0") + "|"
                + (semester == null ? "" : semester.trim());
    }

    /** 过滤非空且记录的上下文与当前不一致时，必须清空。 */
    public static boolean shouldReset(String storedContext, String currentContext, String gradeFilter) {
        if (gradeFilter == null || gradeFilter.trim().isEmpty()) return false;
        String stored = storedContext == null ? "" : storedContext;
        return !stored.equals(currentContext == null ? "" : currentContext);
    }

    /** UI 上的当前过滤说明；没有过滤时返回空串由调用方显示默认副标题。 */
    public static String caption(String gradeName, String gradeFilter) {
        if (gradeFilter == null || gradeFilter.trim().isEmpty()) return "";
        String name = gradeName == null || gradeName.trim().isEmpty() ? gradeFilter : gradeName.trim();
        return "已按「" + name + "」筛选 · 选「全部」清除";
    }
}
