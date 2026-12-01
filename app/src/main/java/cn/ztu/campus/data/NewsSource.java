package cn.ztu.campus.data;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import cn.ztu.campus.net.ApiClient;
import cn.ztu.campus.net.ApiConfig;
import cn.ztu.campus.net.ApiResult;
import cn.ztu.campus.net.SchoolApi;

/**
 * 校园快讯：只来自学校移动平台的资讯接口（/api/newstab/getNewsListByYYID）。
 *
 * 没有任何内置示例资讯：未登录 / 请求失败 / 返回 0 条时列表为空，首页显示空状态。
 * 「未登录」特指移动平台既没有 sessionKey 也没有 accessToken；只有教务 Cookie 不算，
 * 这种情况要明确提示去移动平台登录，而不是含糊地说「接口没返回」。
 */
public class NewsSource {
    private static final String PREFS = "remote_cache";
    private static final String KEY = "news";
    private static final String KEY_META = "newsMeta";
    /** 学校配置的资讯 tab（newstab/getNewsTab），格式 "4|rss新闻;…"。 */
    private static final String KEY_TABS = "newsTabs";
    /** 当前选中的 tab（默认取平台第一个）。 */
    private static final String KEY_CURRENT_TAB = "newsCurrentTab";
    /**
     * 1.8.6 及以前只有全局 KEY 一个桶；1.8.7 起改为按 tab 分桶。
     * 这个标记保证「旧版全局桶 → 默认 tab 桶」只迁移一次，迁移后全局桶不再参与展示。
     */
    private static final String KEY_LEGACY_MIGRATED = "newsLegacyMigrated";

    private final Context context;
    private final SharedPreferences cache;

    public NewsSource(Context context) {
        this.context = context.getApplicationContext();
        this.cache = this.context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /**
     * 旧版全局桶（1.8.6 及以前唯一的 news 桶）。
     * 只用于 {@link #migrateLegacyOnce()} 的一次性升级迁移；展示一律走 {@link #cachedFor(String)}，
     * 不要再把这个桶当作回退数据源——那会把上一个 tab 的列表串到新 tab 上。
     */
    public List<Models.News> cached() {
        List<Models.News> result = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(cache.getString(KEY, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                result.add(new Models.News(o.optString("id", "n" + i), o.optString("title"),
                        o.optString("category"), o.optString("date"), o.optString("summary"),
                        o.optString("content"), o.optInt("readCount", 0)));
            }
        } catch (Exception ignored) { }
        return result;
    }

    public String meta() {
        return cache.getString(KEY_META, "");
    }

    /** 学校配置的资讯 tab：[tabId, tabName]。没拉到过就是空列表。 */
    public List<String[]> tabs() {
        List<String[]> out = new ArrayList<>();
        String raw = cache.getString(KEY_TABS, "");
        if (TextUtils.isEmpty(raw)) return out;
        for (String part : raw.split(";")) {
            if (TextUtils.isEmpty(part)) continue;
            String[] kv = part.split("\\|");
            if (kv.length >= 2 && !TextUtils.isEmpty(kv[0])) out.add(new String[]{kv[0], kv[1]});
        }
        return out;
    }

    /** 拉学校配置的资讯 tab 并落盘；返回一行说明。 */
    public String syncTabs() {
        ApiConfig config = new ApiConfig(context);
        if (!config.hasSession() && !config.hasToken()) return null;
        ApiResult result = new SchoolApi(new ApiClient(config)).newsTabs();
        if (!result.isSuccess() || TextUtils.isEmpty(result.data)) {
            return "资讯 tab 获取失败：" + result.summary();
        }
        StringBuilder sb = new StringBuilder();
        try {
            JSONArray arr = new JSONArray(result.data.trim());
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String id = o.optString("tabId", "");
                String name = o.optString("tabName", "");
                if (TextUtils.isEmpty(id)) continue;
                if (sb.length() > 0) sb.append(';');
                sb.append(id.replace(';', ' ').replace('|', ' ')).append('|')
                  .append(name.replace(';', ' ').replace('|', ' '));
            }
        } catch (Exception ignored) {
            return "资讯 tab 解析失败";
        }
        cache.edit().putString(KEY_TABS, sb.toString()).apply();
        return "资讯 tab " + tabs().size() + " 个";
    }

    /** 当前要拉取的 tab：选中过就用它，否则用平台第一个，都没有才退回旧值 "1"。 */
    public String currentTabId() {
        String saved = cache.getString(KEY_CURRENT_TAB, "");
        if (!TextUtils.isEmpty(saved)) return saved;
        List<String[]> list = tabs();
        return list.isEmpty() ? "1" : list.get(0)[0];
    }

    public String currentTabName() {
        String id = currentTabId();
        for (String[] tab : tabs()) {
            if (id.equals(tab[0])) return tab[1];
        }
        return "";
    }

    /** 切换当前 tab（只落偏好，不联网）。 */
    public void selectTab(String tabId) {
        if (!TextUtils.isEmpty(tabId)) cache.edit().putString(KEY_CURRENT_TAB, tabId).apply();
    }

    /**
     * 1.8.6 及以前的全局 news 桶 → 默认 tab 桶，一次性升级迁移。
     * 标记落盘后全局桶既不再写、也不再参与展示；之后一律按 tab 取，空桶就是空态。
     * 目标桶已有数据时绝不覆盖（用户可能已经同步过新 tab）。
     */
    public void migrateLegacyOnce() {
        boolean migrated = cache.getBoolean(KEY_LEGACY_MIGRATED, false);
        List<Models.News> legacy = migrated ? new ArrayList<Models.News>() : cached();
        String target = currentTabId();
        if (TextUtils.isEmpty(target)) target = "1";
        if (NewsBucketPolicy.needsMigration(migrated, cachedFor(target).isEmpty(), !legacy.isEmpty())) {
            saveFor(target, legacy);
        }
        // 无论有没有可迁移的数据都打标记：避免每次进首页都去读一遍旧桶。
        cache.edit().putBoolean(KEY_LEGACY_MIGRATED, true).apply();
    }

    /** 按 tab 分桶缓存：切 tab 不会把另一个 tab 的列表覆盖掉。 */
    public List<Models.News> cachedFor(String tabId) {
        return readList(KEY + "_" + tabId);
    }

    private List<Models.News> readList(String key) {
        List<Models.News> result = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(cache.getString(key, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                result.add(new Models.News(o.optString("id", "n" + i), o.optString("title"),
                        o.optString("category"), o.optString("date"), o.optString("summary"),
                        o.optString("content"), o.optInt("readCount", 0)));
            }
        } catch (Exception ignored) { }
        return result;
    }

    /**
     * 拉取资讯。资讯接口挂在移动平台上，需要移动平台会话（sessionKey）或 accessToken；
     * 两者都没有时返回 null 表示「没有发请求」，由调用方提示去登录移动平台。
     * 只有教务 Cookie（CAS 登录）时不要误报成「接口返回 0 条」。
     */
    public String sync(String yyid) {
        ApiConfig config = new ApiConfig(context);
        if (!config.hasSession() && !config.hasToken()) return null;
        ApiResult result = new SchoolApi(new ApiClient(config)).news(yyid);
        if (!result.isSuccess()) return "校园快讯获取失败：" + result.summary();
        List<Models.News> news = parse(result.data);
        // 0 条也写进当前 tab 的桶：这个 tab 的空态不能沿用别的 tab 的旧列表。
        // 全局 news 桶只作旧版本兼容读，从这里起不再写（B-7），避免「分桶空 / 全局也空 / 逻辑却回退」。
        saveFor(yyid, news);
        return news.isEmpty()
                ? "校园快讯接口返回 0 条（code=" + result.code + "，tab=" + yyid + "）"
                : "校园快讯已更新：" + news.size() + " 条";
    }

    /** 按 tab 落盘，并刷新展示用的 meta；不再写全局 KEY。 */
    private void saveFor(String tabId, List<Models.News> news) {
        cache.edit()
                .putString(KEY + "_" + tabId, toJson(news))
                .putString(KEY_META, new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(new Date())
                        + " · " + news.size() + " 条")
                .apply();
    }

    private String toJson(List<Models.News> news) {
        JSONArray arr = new JSONArray();
        for (Models.News n : news) {
            JSONObject o = new JSONObject();
            try {
                o.put("id", n.id).put("title", n.title).put("category", n.category)
                        .put("date", n.date).put("summary", n.summary).put("content", n.content)
                        .put("readCount", n.readCount);
                arr.put(o);
            } catch (Exception ignored) { }
        }
        return arr.toString();
    }

    private List<Models.News> parse(String data) {
        List<Models.News> result = new ArrayList<>();
        if (TextUtils.isEmpty(data)) return result;
        JSONArray arr = locate(data.trim());
        if (arr == null) return result;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            String title = first(o, "title", "bt", "xwbt", "name");
            if (TextUtils.isEmpty(title)) continue;
            result.add(new Models.News(
                    first(o, "id", "xwid", "newsId").isEmpty() ? "n" + i : first(o, "id", "xwid", "newsId"),
                    title,
                    first(o, "typeName", "lmmc", "category", "type").isEmpty() ? "校园快讯"
                            : first(o, "typeName", "lmmc", "category", "type"),
                    first(o, "publishTime", "fbsj", "date", "createTime"),
                    first(o, "summary", "zy", "abstracts", "description"),
                    first(o, "content", "nr", "body"),
                    o.optInt("readCount", o.optInt("ydcs", 0))));
        }
        return result;
    }

    private static JSONArray locate(String text) {
        if (text.startsWith("[")) {
            try {
                return new JSONArray(text);
            } catch (Exception ignored) {
                return null;
            }
        }
        try {
            return find(new JSONObject(text));
        } catch (Exception ignored) {
            return null;
        }
    }

    private static JSONArray find(Object node) {
        if (node instanceof JSONArray) {
            JSONArray arr = (JSONArray) node;
            if (arr.length() > 0 && arr.optJSONObject(0) != null) return arr;
            for (int i = 0; i < arr.length(); i++) {
                JSONArray found = find(arr.opt(i));
                if (found != null) return found;
            }
            return null;
        }
        if (node instanceof JSONObject) {
            JSONObject obj = (JSONObject) node;
            java.util.Iterator<String> it = obj.keys();
            while (it.hasNext()) {
                JSONArray found = find(obj.opt(it.next()));
                if (found != null) return found;
            }
        }
        return null;
    }

    private static String first(JSONObject o, String... keys) {
        for (String key : keys) {
            String v = o.optString(key, "");
            if (!TextUtils.isEmpty(v) && !"null".equals(v)) return v;
        }
        return "";
    }
}
