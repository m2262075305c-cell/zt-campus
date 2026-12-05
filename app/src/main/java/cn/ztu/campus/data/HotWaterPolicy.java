package cn.ztu.campus.data;

import org.json.JSONArray;
import org.json.JSONObject;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Iterator;
import java.util.Locale;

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

    /** 请求已被服务端受理；closeOrder 的受理不等于设备已经确认关水。 */
    public static boolean isAccepted(JSONObject json) {
        if (json == null || !json.optBoolean("success", false)) return false;
        return !json.has("errorCode") || json.isNull("errorCode")
                || json.optInt("errorCode", -1) == 0;
    }

    /** 结果查询的明确成功判据：success=true 且 errorCode=0。 */
    public static boolean isConfirmed(JSONObject json) {
        return json != null && json.optBoolean("success", false)
                && json.has("errorCode") && !json.isNull("errorCode")
                && json.optInt("errorCode", -1) == 0;
    }

    /** 从任意嵌套层级取订单号，空值统一归一为字符串空串。 */
    public static String orderNo(JSONObject json) {
        Object value = findNested(json, "orderNo");
        return value == null ? "" : String.valueOf(value).trim();
    }

    /** 开水结果必须匹配订单号，并且 state=1、result=0。 */
    public static boolean isOpenConfirmed(JSONObject json, String expectedOrderNo) {
        if (!isConfirmed(json)) return false;
        JSONObject data = json.optJSONObject("data");
        if (data == null) return false;
        String actual = text(data, "orderNo");
        if (actual.isEmpty()) return false;
        if (expectedOrderNo != null && !expectedOrderNo.isEmpty()
                && !expectedOrderNo.equals(actual)) return false;
        return data.has("state") && !data.isNull("state")
                && data.optInt("state", Integer.MIN_VALUE) == 1
                && data.has("result") && !data.isNull("result")
                && data.optInt("result", Integer.MIN_VALUE) == 0;
    }

    /** 307 且 isOwner=false 才是他人占用；isOwner=true 仍可能是自己的订单。 */
    public static boolean isBusyByOther(JSONObject json) {
        if (json == null || json.optInt("errorCode", -1) != 307) return false;
        JSONObject data = json.optJSONObject("data");
        if (data != null && data.has("isOwner") && !data.isNull("isOwner")) {
            return !data.optBoolean("isOwner", true);
        }
        return text(json, "errorMessage").contains("设备正在使用");
    }

    /** 306、明确离线文案，或服务端在线字段明确为 false。 */
    public static boolean isOffline(JSONObject json) {
        if (json == null) return false;
        String message = text(json, "errorMessage");
        if (json.optInt("errorCode", -1) == 306
                || message.contains("设备不在线") || message.contains("设备离线")) return true;
        Boolean online = reportedOnline(json);
        return online != null && !online;
    }

    /**
     * 消费结果金额。带 Str 后缀的字段单位是元；不带 Str 的字段按源码是毫元。
     * 返回 null 表示尚未结算或字段无法识别；0 是有效的零消费结果。
     */
    public static Double consumptionYuan(JSONObject json) {
        if (!isConfirmed(json)) return null;
        Double formatted = firstNumber(json, true,
                "consumeMoneyStr", "consumptionMoneyStr", "actualConsumeMoneyStr",
                "actualMoneyStr", "useMoneyStr", "costMoneyStr");
        Double milli = firstNumber(json, false,
                "consumeMoney", "consumptionMoney", "actualConsumeMoney",
                "actualMoney", "useMoney", "costMoney");
        Double value = formatted != null && formatted > 0 ? formatted
                : milli != null && milli > 0 ? milli
                : formatted != null ? formatted : milli;
        if (value == null || !Double.isFinite(value) || value < 0) return null;
        return BigDecimal.valueOf(value).setScale(3, RoundingMode.HALF_UP).doubleValue();
    }

    /**
     * 账户余额（元）。带 Str 后缀的字段单位是元，不带 Str 的账户字段单位是毫元。
     * 返回 null 表示服务端没有可识别的余额，调用方必须显示“—”，不能当成 0。
     */
    public static Double balanceYuan(JSONObject payload) {
        Double value = firstNumber(payload, true,
                "accountRealMoneyStr", "accountMoneyStr", "balanceMoneyStr", "realMoneyStr");
        if (value != null) return value;
        value = firstNumber(payload, false, "accountRealMoney", "accountMoney");
        if (value != null) return value;
        return firstNumber(payload, true, "money", "balance");
    }

    private static Boolean reportedOnline(JSONObject json) {
        String[] keys = {"isOnline", "online", "deviceOnline", "onlineStatus", "tcpDeviceOnline"};
        for (String key : keys) {
            Object value = findNested(json, key);
            if (value == null) continue;
            if (value instanceof Boolean) return (Boolean) value;
            if (value instanceof Number) return ((Number) value).intValue() != 0;
            String text = String.valueOf(value).trim().toLowerCase(Locale.ROOT);
            if (text.equals("online") || text.equals("connected")
                    || text.equals("true") || text.equals("1")) return true;
            if (text.equals("offline") || text.equals("disconnected")
                    || text.equals("false") || text.equals("0")) return false;
        }
        return null;
    }

    private static Double firstNumber(JSONObject json, boolean yuan, String... keys) {
        for (String key : keys) {
            Object raw = findNested(json, key);
            if (raw == null) continue;
            try {
                String value = String.valueOf(raw).trim().replace("¥", "").replace(",", "");
                if (value.isEmpty()) continue;
                BigDecimal number = new BigDecimal(value);
                if (!yuan) number = number.movePointLeft(3);
                double result = number.setScale(3, RoundingMode.HALF_UP).doubleValue();
                if (Double.isFinite(result)) return result;
            } catch (Exception ignored) {
                // 继续尝试其它兼容字段；全都无法识别时返回 null。
            }
        }
        return null;
    }

    private static Object findNested(Object value, String key) {
        if (value instanceof JSONObject) {
            JSONObject object = (JSONObject) value;
            if (object.has(key) && !object.isNull(key)) return object.opt(key);
            Iterator<String> keys = object.keys();
            while (keys.hasNext()) {
                Object found = findNested(object.opt(keys.next()), key);
                if (found != null) return found;
            }
        } else if (value instanceof JSONArray) {
            JSONArray array = (JSONArray) value;
            for (int i = 0; i < array.length(); i++) {
                Object found = findNested(array.opt(i), key);
                if (found != null) return found;
            }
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

    /** 账单接口要求完整的 yyyy-MM，不能只传两位月份。 */
    public static String billQueryMonth(int year, int month) {
        if (year < 1 || month < 1 || month > 12) {
            throw new IllegalArgumentException("Invalid bill month");
        }
        return String.format(Locale.CHINA, "%04d-%02d", year, month);
    }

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
    public static BigDecimal amountYuan(String raw) {
        if (raw == null) return null;
        String s = raw.trim();
        if (s.isEmpty()) return null;
        try {
            BigDecimal value = new BigDecimal(s);
            return value.signum() >= 0 ? value : null;
        } catch (Exception e) {
            return null;
        }
    }

    /** 用十进制求和，避免二进制浮点误差让总额少显示一分钱。 */
    public static BigDecimal billTotalYuan(JSONArray list) {
        if (list == null) return null;
        BigDecimal total = BigDecimal.ZERO;
        for (int i = 0; i < list.length(); i++) {
            BigDecimal amount = amountYuan(text(billOf(list.optJSONObject(i)), "consumeMoney"));
            if (amount == null) return null;
            total = total.add(amount);
        }
        return total;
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
