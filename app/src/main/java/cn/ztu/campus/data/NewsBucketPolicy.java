package cn.ztu.campus.data;

import java.util.ArrayList;
import java.util.List;

/**
 * 快讯分桶展示策略（纯逻辑，无 Android 依赖，可 JVM 单测）。
 *
 * 1.8.7 的缺陷：当前 tab 的桶为空时回退全局 news 桶，切到未缓存的新 tab 会先显示旧 tab 的列表。
 * 1.8.8 起语义固定：
 * - 展示只认当前 tab 的桶，空就是空态，不回退全局桶；
 * - 全局桶只在升级时一次性迁移进默认 tab 的桶，迁移完不再写、不再读。
 */
public final class NewsBucketPolicy {
    private NewsBucketPolicy() { }

    /**
     * 页面该显示哪份列表：只看当前 tab 桶；空桶返回空列表，绝不回退全局桶。
     */
    public static List<Models.News> displayFor(List<Models.News> tabBucket) {
        return tabBucket == null ? new ArrayList<Models.News>() : tabBucket;
    }

    /**
     * 是否需要把旧版全局桶迁移到默认 tab 桶。
     * 条件：没迁移过 + 目标桶为空 + 旧桶确有数据。三者缺一不可。
     */
    public static boolean needsMigration(boolean migrated, boolean targetBucketEmpty, boolean legacyHasData) {
        return !migrated && targetBucketEmpty && legacyHasData;
    }
}
