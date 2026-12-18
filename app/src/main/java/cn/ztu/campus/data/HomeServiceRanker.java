package cn.ztu.campus.data;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 首页常用服务的纯排序逻辑（无 Android 依赖，可 JVM 测试）。 */
public final class HomeServiceRanker {
    private static final long WEEK_SEC = 7L * 24 * 60 * 60;
    private static final long MONTH_SEC = 30L * 24 * 60 * 60;

    private HomeServiceRanker() { }

    /** stats: key -> [次数, 最近使用时间(秒)]；分数相同按默认顺序，保证稳定。 */
    public static List<String> rank(List<String> defaults, Map<String, int[]> stats, long nowMs) {
        final long nowSec = nowMs / 1000;
        List<String> keys = new ArrayList<>(defaults);
        keys.sort((a, b) -> {
            long sa = score(stats.get(a), nowSec);
            long sb = score(stats.get(b), nowSec);
            if (sa != sb) return Long.compare(sb, sa);
            return Integer.compare(defaults.indexOf(a), defaults.indexOf(b));
        });
        return keys;
    }

    static long score(int[] stat, long nowSec) {
        if (stat == null) return 0;
        int count = stat[0];
        if (count <= 0) return 0;
        long age = Math.max(0, nowSec - stat[1]);
        long recency = age <= WEEK_SEC ? 6 : age <= MONTH_SEC ? 3 : 0;
        return count * 10L + recency;
    }
}
