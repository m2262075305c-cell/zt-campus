package cn.ztu.campus.data;

import android.content.Context;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 首页「常用服务」的本地使用统计；排序委托给纯逻辑的 HomeServiceRanker。 */
public final class HomeServiceUsage {
    private static final String PREFIX_COUNT = "home_use_count_";
    private static final String PREFIX_TIME = "home_use_time_";

    private HomeServiceUsage() { }

    public static void record(Context context, String key) {
        if (key == null || key.isEmpty()) return;
        LocalStore store = new LocalStore(context.getApplicationContext());
        int count = 1;
        try {
            count = Integer.parseInt(store.getString(PREFIX_COUNT + key, "0")) + 1;
        } catch (Exception ignored) { }
        store.putString(PREFIX_COUNT + key, String.valueOf(count));
        store.putString(PREFIX_TIME + key, String.valueOf(System.currentTimeMillis() / 1000));
    }

    public static List<String> ranked(Context context, List<String> defaults) {
        LocalStore store = new LocalStore(context.getApplicationContext());
        Map<String, int[]> stats = new LinkedHashMap<>();
        for (String key : defaults) {
            int count = 0;
            long last = 0;
            try {
                count = Integer.parseInt(store.getString(PREFIX_COUNT + key, "0"));
                last = Long.parseLong(store.getString(PREFIX_TIME + key, "0"));
            } catch (Exception ignored) { }
            stats.put(key, new int[]{count, (int) Math.min(Integer.MAX_VALUE, last)});
        }
        return HomeServiceRanker.rank(defaults, stats, System.currentTimeMillis());
    }
}
