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

    /** 低余额提醒阈值（元）。低于此值时 UI 提示充值。 */
    public static final double LOW_THRESHOLD = 10.0;

    /** 是否低于提醒阈值。NaN 视为未知，不告警。 */
    public boolean isLow() {
        return hasBalance() && balance < LOW_THRESHOLD;
    }

    /** 手动录入的数值上限：超过这个数基本是把学号/房间号填进来了。 */
    private static final double MANUAL_MAX = 100_000.0;

    /**
     * 解析用户手动填写的余额（兜底方案用）。
     *
     * <p>为什么允许带「元」「¥」和千分位：用户是从钉钉页面上照抄的，
     * 复制粘贴时很容易把单位一起带过来。这些都不该让人重填一遍。
     *
     * <p>为什么严格拒绝非法值：宁可让用户看到「请输入数字」，
     * 也不能把解析失败当 0 存下来——余额 0 会让人以为已经欠费断电。
     *
     * @param raw 输入框原文
     * @return 合法数值；空串、非数字、负数、超上限都返回 null
     */
    public static Double parseManualAmount(String raw) {
        return parseManual(raw, 2);
    }

    /** 解析手动填写的剩余电量（度）。规则同 {@link #parseManualAmount}。 */
    public static Double parseManualBattery(String raw) {
        return parseManual(raw, 6);
    }

    private static Double parseManual(String raw, int maxScale) {
        if (raw == null) return null;
        String s = raw.trim()
                .replace("元", "").replace("度", "")
                .replace("￥", "").replace("¥", "")
                .replace(",", "").replace(" ", "");
        if (s.isEmpty()) return null;
        if (!s.matches("^[0-9]+(\\.[0-9]+)?$")) return null;
        try {
            double value = Double.parseDouble(s);
            if (value < 0 || value > MANUAL_MAX) return null;
            // 限制小数位，避免把「25.123456789」原样显示出来
            java.math.BigDecimal rounded = new java.math.BigDecimal(value)
                    .setScale(maxScale, java.math.RoundingMode.HALF_UP);
            return rounded.doubleValue();
        } catch (Exception exc) {
            return null;
        }
    }

    /**
     * 数值文案：null / NaN 显示「—」。
     *
     * <p>手动录入和读屏都可能拿不到值，这时一律显示「—」，
     * 不显示 0——见本类头部的说明。
     */
    public static String amountText(Double value) {
        if (value == null || value.isNaN()) return "—";
        return String.format(java.util.Locale.CHINA, "%.2f", value);
    }
}
