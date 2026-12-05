package cn.ztu.campus.data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** 正方 jqGrid JSON 的共用解析器。只认真实 items 数组，不把错误页当作 0 条。 */
public final class JwxtGridParser {
    private JwxtGridParser() { }

    public static final class Column {
        public final String key;
        public final String label;

        public Column(String key, String label) {
            this.key = key;
            this.label = label;
        }
    }

    public static final class Row {
        public final Map<String, String> values = new LinkedHashMap<>();

        public String get(String key) {
            String value = values.get(key);
            return value == null ? "" : value;
        }
    }

    public static final class Table {
        public boolean valid;
        public String error = "";
        /** 未知为 -1；真实 0 条仍为 0。 */
        public int total = -1;
        public final List<Row> rows = new ArrayList<>();
    }

    public static Table parse(String body, List<Column> columns) {
        Table table = new Table();
        if (body == null || body.trim().isEmpty()) {
            table.error = "学校未返回数据";
            return table;
        }
        try {
            String text = body.trim();
            if (text.startsWith("\ufeff")) text = text.substring(1).trim();
            JSONObject object = new JSONObject(text);
            JSONArray items = object.optJSONArray("items");
            if (items == null) {
                table.error = "返回结构中没有 items 列表";
                return table;
            }
            table.total = intOrUnknown(object.opt("totalResult"));
            for (int i = 0; i < items.length(); i++) {
                JSONObject item = items.optJSONObject(i);
                if (item == null) continue;
                Row row = new Row();
                for (Column column : columns) {
                    row.values.put(column.key, stringValue(item.opt(column.key)));
                }
                table.rows.add(row);
            }
            table.valid = true;
        } catch (JSONException exc) {
            table.error = "学校返回的不是有效查询结果";
        }
        return table;
    }

    static String stringValue(Object value) {
        return value == null || value == JSONObject.NULL ? "" : String.valueOf(value).trim();
    }

    static int intOrUnknown(Object value) {
        String text = stringValue(value);
        if (text.isEmpty()) return -1;
        try {
            return Integer.parseInt(text);
        } catch (Exception ignored) {
            return -1;
        }
    }
}
