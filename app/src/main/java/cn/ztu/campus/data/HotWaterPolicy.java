package cn.ztu.campus.data;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 热水响应解析策略（纯逻辑，依赖 org.json，可 JVM 单测）。
 *
 * <p>全部字段与规则来自 quzhi-campus-third-party-4.0.0 源码，逐条对应：</p>
 * <ul>
 *   <li>{@code QzxyLogin.requireSuccessfulResponse} → {@link #errorOf}</li>
 *   <li>{@code ServerBillParser.parse} → {@link #billArray}、{@link #billOf}、{@link #amountYuan}</li>
 *   <li>{@code ServerMessageParser.parse} → {@link #messageArray}</li>
 *   <li>{@code RechargeProtocol.packages} → {@link #packageArray}</li>
 *   <li>{@code NearbyDevicePayload.parseBinding} → {@link #authoritativeSnCode}</li>
 * </ul>
 *
 * <p>把这些规则从 Activity 里抽出来，是为了能单测：
 * 1.9.18 那批热水的解析全是错的（端点路径、字段名、金额单位、data 类型），
 * 而当时没有任何一条测试能发现。</p>
 */
public final class HotWaterPolicy {
    private HotWaterPolicy() { }

    /* ---------------- 成功判据（QzxyLogin.kt 232） ---------------- */

    /** 服务端返回的错误说明；null 表示成功。 */
    public static String errorOf(JSONObject json) {
        if (json == null) return "服务器未返回数据";
        boolean hasCode = json.has("errorCode") && !json.isNull("errorCode");
        int code = json.optInt("errorCode", 0);
        if (!json.optBoolean("success", false) || (hasCode && code != 0)) {
            String msg = text(json, "errorMessage");
            if (msg.isEmpty()) msg = text(json, "message");
            if (msg.isEmpty()) msg = text(json, "msg");
            if (msg.isEmpty()) msg = "趣智校园请求被拒绝";
            return hasCode && code != 0 ? msg + "（错误码 " + code + "）" : msg;
        }
        return null;
    }

    /* ---------------- 通用取值（源码 text()） ---------------- */

    /** null 安全 + trim。 */
    public static String text(JSONObject json, String key) {
        if (json == null || json.isNull(key)) return "";
        String s = json.optString(key, "");
        return s == null ? "" : s.trim();
    }

    /* ---------------- 账单（ServerBills.kt parse） ---------------- */

    /**
     * 账单数组：data 可能是 JSONArray，也可能是含 list/records 的 JSONObject。
     *
     * @return 找不到时返回 null（调用方应如实提示"没有数据"）
     */
    public static JSONArray billArray(JSONObject json) {
        return arrayOf(json, "data", "list", "records");
    }

    /**
     * 账单条目：真正的字段可能包在 consumeBillDTO 里。
     */
    public static JSONObject billOf(JSONObject row) {
        if (row == null) return null;
        JSONObject bill = row.optJSONObject("consumeBillDTO");
        return bill != null ? bill : row;
    }

    /**
     * 账单金额（**元**，不是毫元）。
     *
     * <p>源码 parseAmount 用 BigDecimal(value).movePointRight(3) 转成毫元存，
     * 说明服务端给的就是元。1.9.19 之前除了 1000，显示成了实际值的 1/1000。</p>
     */
    public static double amountYuan(String raw) {
        if (raw == null) return 0;
        String s = raw.trim();
        if (s.isEmpty()) return 0;
        try {
            double v = Double.parseDouble(s);
            return v >= 0 ? v : 0;
        } catch (Exception e) {
            return 0;
        }
    }

    /* ---------------- 消息（ServerMessages.kt parse） ---------------- */

    /** 消息数组：data 直接是 JSONArray。 */
    public static JSONArray messageArray(JSONObject json) {
        if (json == null) return null;
        return json.optJSONArray("data");
    }

    /** 消息标题：pushTitle，空则"校园通知"。 */
    public static String messageTitle(JSONObject row) {
        String t = text(row, "pushTitle");
        return t.isEmpty() ? "校园通知" : t;
    }

    /* ---------------- 充值档位（RechargeProtocol.kt packages） ---------------- */

    /** 档位数组：data 直接是 JSONArray。 */
    public static JSONArray packageArray(JSONObject json) {
        if (json == null) return null;
        return json.optJSONArray("data");
    }

    /** 赠送金额：givenMoney，空或 0 视为无赠送。 */
    public static String packageBonus(JSONObject row) {
        String g = text(row, "givenMoney");
        if (g.isEmpty() || "0".equals(g)) return "";
        return g;
    }

    /* ---------------- 绑定校验（NearbyDevicePayload.kt parseBinding） ---------------- */

    /**
     * 权威设备码：取服务端返回的 snCode / deviceSnCode。
     *
     * <p>源码明确：绝不从广播地址推断控制码。服务端没给兼容的设备码就报错。</p>
     *
     * @return 归一化后的 12 位设备码；服务端没给则 null
     */
    public static String authoritativeSnCode(JSONObject data) {
        if (data == null) return null;
        String code = QrCodeParser.normalizeSnCode(text(data, "snCode"));
        if (code == null) code = QrCodeParser.normalizeSnCode(text(data, "deviceSnCode"));
        return code;
    }

    /** 设备名：deviceName，空则"校园热水器"。 */
    public static String deviceName(JSONObject data) {
        String n = text(data, "deviceName");
        return n.isEmpty() ? "校园热水器" : n;
    }

    /* ---------------- 内部 ---------------- */

    private static JSONArray arrayOf(JSONObject root, String outer, String inner1, String inner2) {
        if (root == null) return null;
        Object data = root.opt(outer);
        if (data instanceof JSONArray) return (JSONArray) data;
        if (data instanceof JSONObject) {
            JSONObject o = (JSONObject) data;
            JSONArray a = o.optJSONArray(inner1);
            if (a == null) a = o.optJSONArray(inner2);
            return a;
        }
        return null;
    }
}
