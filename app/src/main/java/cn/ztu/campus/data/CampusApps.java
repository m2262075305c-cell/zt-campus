package cn.ztu.campus.data;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * i昭院「应用」页服务清单解析（纯逻辑，JVM 可测）。
 *
 * 数据来源：GET /api/app/allList（已实测 code=0）。每个条目字段：
 * YYID 应用ID、YYMC 名称、YYMS 说明、YYFL 分类码、URL 地址、OPENAPPLICATION 打开方式、
 * LX 类型、ZT 状态（1 启用 / 0 停用）、YYTB 图标ID。
 *
 * 分类：学校把服务分成多个 YYFL。本项目只把有确凿依据的两类显式命名：
 *  - 办事大厅：YYFL=555555 / 0555561（事务办理、网信报修等）
 *  - 学工大厅：YYFL=0555560（请假、奖助学金、贫困认定、迎新离校等）
 * 其余 YYFL 统一归入「其他服务」，不臆造名称。
 */
public final class CampusApps {
    private CampusApps() { }

    public static final class App {
        public final String id;
        public final String name;
        public final String summary;
        public final String url;
        public final String category;
        public final boolean enabled;

        App(String id, String name, String summary, String url, String category, boolean enabled) {
            this.id = id;
            this.name = name;
            this.summary = summary;
            this.url = url;
            this.category = category;
            this.enabled = enabled;
        }
    }

    /** 办事大类：事务办理、网信服务。 */
    public static final String CAT_SERVICE = "办事大厅";
    /** 学工大类：请假、奖助、资助、迎新离校、心理普查。 */
    public static final String CAT_STUDENT = "学工大厅";
    /** 其余未明确命名的分类。 */
    public static final String CAT_OTHER = "其他服务";

    public static String categoryOf(String yyfl) {
        if (yyfl == null) return CAT_OTHER;
        switch (yyfl) {
            case "555555":
            case "0555561":
                return CAT_SERVICE;
            case "0555560":
                return CAT_STUDENT;
            default:
                return CAT_OTHER;
        }
    }

    /** 解析 allList 返回的 data 数组。坏行跳过，不抛异常。 */
    public static List<App> parse(String dataJson) {
        List<App> out = new ArrayList<>();
        if (dataJson == null) return out;
        JSONArray array;
        try {
            array = new JSONArray(dataJson);
        } catch (Exception e) {
            return out;
        }
        for (int i = 0; i < array.length(); i++) {
            JSONObject o = array.optJSONObject(i);
            if (o == null) continue;
            String id = o.optString("YYID", "").trim();
            String name = o.optString("YYMC", "").trim();
            if (id.isEmpty() || name.isEmpty()) continue;
            boolean enabled = "1".equals(o.optString("ZT", "1"));
            // 只保留启用且确实有跳转地址的项；停用项不展示，避免点了没反应。
            String url = o.optString("URL", "").trim();
            out.add(new App(id, name, o.optString("YYMS", "").trim(), url,
                    categoryOf(o.optString("YYFL", "")), enabled));
        }
        return out;
    }

    /** 按分类过滤启用项。 */
    public static List<App> filter(List<App> all, String category) {
        List<App> out = new ArrayList<>();
        for (App a : all) {
            if (a.enabled && category.equals(a.category)) out.add(a);
        }
        return out;
    }

    /** 可打开的项：启用且有 URL。 */
    public static boolean openable(App app) {
        return app != null && app.enabled && app.url != null && !app.url.isEmpty()
                && (app.url.startsWith("http://") || app.url.startsWith("https://"));
    }
}
