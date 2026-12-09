package cn.ztu.campus.yuketang;

import java.util.ArrayList;
import java.util.List;

/**
 * 自动签到的判定策略。
 *
 * <p>纯逻辑、不碰网络与 Android API，便于在 JVM 上单测。真实签到动作由
 * {@link YuketangCheckinService} 执行。
 *
 * <p><b>为什么要防重</b>：签到接口每调一次都会在教师端留一条记录。轮询是定时的，
 * 同一节课会被反复发现，如果没有本地去重，一节课能签几十次，异常得离谱。
 * 所以「已签到」按 lessonId 持久化。
 *
 * <p><b>为什么用 lessonId 而不是课堂名</b>：同一门课一周多次上课，
 * 课堂名相同但 lessonId 不同；反过来同一 lessonId 只对应一次授课，是最小唯一单元。
 */
public final class YuketangCheckinPolicy {

    /** 轮询间隔（毫秒）。 */
    /** 有课在上的时候：30 秒一轮，签到要快。 */
    public static final long INTERVAL_WITH_LESSON_MS = 30_000L;
    /** 没课的时候：5 分钟一轮，省电省流量。 */
    public static final long INTERVAL_IDLE_MS = 5 * 60_000L;

    /** 一次签到尝试的结果分类，决定要不要重试、要不要打扰用户。 */
    public enum Outcome {
        /** 应该签到，且之前没签过 */
        SHOULD_SIGN,
        /** 这节课已经签过了 */
        ALREADY_SIGNED,
        /** 课堂已结束/无效，不签 */
        IGNORE,
        /** 签过了但失败次数已达上限，放弃这一节 */
        GAVE_UP,
        /**
         * 需要用户手动扫动态二维码。
         *
         * <p>教师开启「动态二维码签到」后，普通签到会返回 50070。这种情况
         * <b>不是失败</b>：重试一百次也签不上，只能让用户扫一次教师端的码。
         * 所以既不计失败次数，也不自动重试，只提示。
         */
        NEED_MANUAL_SCAN
    }

    private YuketangCheckinPolicy() {
    }

    /** 已记录「需要手动扫码」的 lessonId，避免每次都弹通知打扰用户。 */
    public static final String KEY_NEED_SCAN_PREFIX = "ykt_need_scan_";

    /**
     * 判定是否该对这节课发起签到。
     *
     * @param lesson        候选课堂
     * @param signedIds     已成功签到的 lessonId 集合
     * @param failedCounts  失败次数表 key=lessonId value=次数
     * @param maxFailures   同一节课允许的最大失败次数
     */
    public static Outcome decide(YklLesson lesson, List<String> signedIds,
                                 List<String> failedKeys, int[] failedCounts,
                                 int maxFailures) {
        if (lesson == null || lesson.lessonId <= 0) return Outcome.IGNORE;
        String key = String.valueOf(lesson.lessonId);
        if (signedIds != null && signedIds.contains(key)) return Outcome.ALREADY_SIGNED;

        int failures = lookup(failedKeys, failedCounts, key);
        if (maxFailures > 0 && failures >= maxFailures) return Outcome.GAVE_UP;
        return Outcome.SHOULD_SIGN;
    }

    /**
     * 服务端返回 50070 之后，是否还值得继续尝试自动签到。
     *
     * <p>答案是「不值得」：动态二维码每次由教师端生成，后台拿不到，重试只会
     * 白白增加请求。所以一旦确认需要扫码，这一节课就交给用户手动处理。
     */
    public static Outcome afterDynamicQrRequired() {
        return Outcome.NEED_MANUAL_SCAN;
    }

    private static int lookup(List<String> keys, int[] counts, String key) {
        if (keys == null || counts == null) return 0;
        for (int i = 0; i < keys.size() && i < counts.length; i++) {
            if (key.equals(keys.get(i))) return counts[i];
        }
        return 0;
    }

    /**
     * 从课堂列表里筛出本轮要签到的候选。
     *
     * <p>顺序上先排 startTime 早的：同一次轮询里若有多节课，先处理刚开始的那节。
     */
    public static List<YklLesson> candidates(List<YklLesson> lessons, List<String> signedIds) {
        List<YklLesson> result = new ArrayList<>();
        if (lessons == null) return result;
        for (YklLesson lesson : lessons) {
            if (lesson == null || lesson.lessonId <= 0) continue;
            String key = String.valueOf(lesson.lessonId);
            if (signedIds != null && signedIds.contains(key)) continue;
            result.add(lesson);
        }
        result.sort((a, b) -> Long.compare(a.startTime, b.startTime));
        return result;
    }

    /** 按上一轮是否发现课堂决定下一次轮询间隔。 */
    public static long nextInterval(boolean sawLesson) {
        return sawLesson ? INTERVAL_WITH_LESSON_MS : INTERVAL_IDLE_MS;
    }

    /**
     * 签到来源。自动签到固定用 21（二维码）。
     *
     * <p>这不是「假装扫码」的文字游戏：服务端只把 source 当作签到方式标记，
     * 请求体里不含任何二维码内容（见 docs/YUKETANG.md）。用 21 的目的是让教师端
     * 显示的签到方式与常见情况一致，不额外引起注意。
     */
    public static int autoSignSource() {
        return YuketangProtocol.SOURCE_QRCODE;
    }

    /**
     * 已签到集合的容量上限。超过就丢最旧的，避免无限增长。
     * 一学期按 200 次课算，512 足够覆盖，且 SharedPreferences 里体积可控。
     */
    public static final int MAX_RECORDS = 512;

    /** 把新的 lessonId 追加进记录，超出上限时从头部裁剪。 */
    public static List<String> pushRecord(List<String> existing, String lessonId) {
        List<String> result = new ArrayList<>();
        if (existing != null) result.addAll(existing);
        if (lessonId == null || lessonId.isEmpty()) return result;
        result.remove(lessonId);
        result.add(lessonId);
        while (result.size() > MAX_RECORDS) result.remove(0);
        return result;
    }
}
