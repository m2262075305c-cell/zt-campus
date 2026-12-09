package cn.ztu.campus.electric;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** 一条电费充值记录。 */
public final class ElectricRecord {

    /** 充值时间（毫秒）。0 表示服务端没给。 */
    public long time;
    /** 充值金额（元）。NaN 表示未知。 */
    public double amount = Double.NaN;
    /** 充值状态文案，如「充值成功」。 */
    public String status = "";
    /** 房间号。 */
    public String roomId = "";
    public JSONObject raw;

    public static ElectricRecord fromJson(JSONObject o) {
        if (o == null) return null;
        ElectricRecord r = new ElectricRecord();
        r.raw = o;
        r.time = firstLong(o, "createTime", "rechargeTime", "payTime", "time", "createDate");
        r.amount = firstNumber(o, "chargeAmount", "rechargeAmount", "amount", "price", "money");
        r.status = firstText(o, "statusName", "status", "state", "payStatusName", "rechargeStatus");
        r.roomId = firstText(o, "roomId", "roomName");
        return r;
    }

    private static String firstText(JSONObject o, String... keys) {
        for (String key : keys) {
            if (o.isNull(key)) continue;
            String v = o.optString(key, "");
            if (!v.isEmpty() && !"null".equals(v)) return v;
        }
        return "";
    }

    private static long firstLong(JSONObject o, String... keys) {
        for (String key : keys) {
            if (o.isNull(key)) continue;
            Object v = o.opt(key);
            if (v instanceof Number) {
                long n = ((Number) v).longValue();
                if (n > 0) return normalize(n);
            }
            try {
                long n = Long.parseLong(String.valueOf(v).trim());
                if (n > 0) return normalize(n);
            } catch (Exception ignored) {
            }
        }
        return 0L;
    }

    /**
     * 时间戳归一化到毫秒。
     *
     * <p>服务端有的接口给秒级、有的给毫秒级，还可能是纯日期字符串。
     * 小于 100000000000（约 1973 年）的按秒处理。
     */
    public static long normalize(long value) {
        return value < 100_000_000_000L ? value * 1000L : value;
    }

    private static double firstNumber(JSONObject o, String... keys) {
        for (String key : keys) {
            if (o.isNull(key)) continue;
            Object v = o.opt(key);
            if (v instanceof Number) return ((Number) v).doubleValue();
            try {
                String s = String.valueOf(v).trim();
                if (!s.isEmpty() && !"null".equals(s)) return Double.parseDouble(s);
            } catch (Exception ignored) {
            }
        }
        return Double.NaN;
    }

    public String amountText() {
        return Double.isNaN(amount)
                ? "—" : String.format(java.util.Locale.CHINA, "%.2f 元", amount);
    }

    public String timeText() {
        if (time <= 0L) return "—";
        return new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm",
                java.util.Locale.CHINA).format(new java.util.Date(time));
    }

    /** 从 data 数组解析。返回空列表而不是 null，UI 直接遍历。 */
    public static List<ElectricRecord> parseList(JSONArray array) {
        List<ElectricRecord> list = new ArrayList<>();
        if (array == null) return list;
        for (int i = 0; i < array.length(); i++) {
            ElectricRecord r = fromJson(array.optJSONObject(i));
            if (r != null) list.add(r);
        }
        return list;
    }
}
