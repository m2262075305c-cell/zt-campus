package cn.ztu.campus.electric;

import org.json.JSONObject;

/** 房间电费余额与电表状态。字段对应 {@code user-room-electric-terminal-search} 的返回。 */
public final class ElectricBalance {

    /** 房间号 */
    public String roomId = "";
    /** 房间名称，如「1 号楼 302」 */
    public String roomName = "";
    /** 电表名称 */
    public String terminalName = "";
    /** 电表编号，开电/查在线状态要用 */
    public String terminalGuid = "";
    /** 剩余金额，单位元。NaN 表示服务端没给（UI 显示「—」而不是 0）。 */
    public double balance = Double.NaN;
    /** 剩余电量，单位度。NaN 同上。 */
    public double batteryPower = Double.NaN;
    /** 电价（元/度）。NaN 同上。 */
    public double rate = Double.NaN;
    /** 已充值次数，下单时要带回去。 */
    public int chargeTimes;

    /** 原始返回，便于排查协议变化。 */
    public JSONObject raw;

    public static ElectricBalance fromJson(JSONObject o) {
        ElectricBalance b = new ElectricBalance();
        if (o == null) return b;
        b.raw = o;
        b.roomId = text(o, "roomId");
        b.roomName = text(o, "roomName");
        b.terminalName = text(o, "terminalName");
        b.terminalGuid = text(o, "terminalGuid");
        b.balance = number(o, "electricBalance");
        b.batteryPower = number(o, "electricBatteryPower");
        b.rate = number(o, "rate");
        b.chargeTimes = o.optInt("chargeTimes", 0);
        if (b.roomName.isEmpty()) b.roomName = text(o, "name");
        return b;
    }

    private static String text(JSONObject o, String key) {
        if (o == null || o.isNull(key)) return "";
        String v = o.optString(key, "");
        return "null".equals(v) ? "" : v;
    }

    /**
     * 取数值，缺失时返回 NaN。
     *
     * <p>关键：服务端可能返回 null 或空串。<b>不能当 0 处理</b>——
     * 余额显示成 0 会让用户以为欠费，这是错误信息。UI 按 NaN 显示「—」。
     */
    private static double number(JSONObject o, String key) {
        if (o == null || o.isNull(key)) return Double.NaN;
        Object v = o.opt(key);
        if (v instanceof Number) return ((Number) v).doubleValue();
        try {
            String s = String.valueOf(v).trim();
            if (s.isEmpty() || "null".equals(s)) return Double.NaN;
            return Double.parseDouble(s);
        } catch (Exception exc) {
            return Double.NaN;
        }
    }

    public boolean hasBalance() {
        return !Double.isNaN(balance);
    }

    /** 余额文案：有值显示两位小数，无值显示「—」。 */
    public String balanceText() {
        return hasBalance() ? String.format(java.util.Locale.CHINA, "%.2f", balance) : "—";
    }

    public String batteryText() {
        return Double.isNaN(batteryPower)
                ? "—" : String.format(java.util.Locale.CHINA, "%.2f", batteryPower);
    }

    public String rateText() {
        return Double.isNaN(rate)
                ? "—" : String.format(java.util.Locale.CHINA, "%.2f", rate);
    }

    /** 是否低于提醒阈值（10 元）。NaN 视为未知，不告警。 */
    public boolean isLow() {
        return hasBalance() && balance < 10.0;
    }
}
