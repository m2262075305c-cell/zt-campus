package cn.ztu.campus.data;

import org.json.JSONArray;
import org.json.JSONObject;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import cn.ztu.campus.net.HotWaterConfig;

/** 趣智校园充值协议纯逻辑；金额、签名和支付结果均可脱离 Android 单测。 */
public final class RechargePolicy {
    private RechargePolicy() { }

    public static final class Options {
        public final boolean alipayEnabled;
        public final String notice;

        Options(boolean alipayEnabled, String notice) {
            this.alipayEnabled = alipayEnabled;
            this.notice = notice;
        }
    }

    public static final class RechargePackage {
        public final long id;
        public final String amount;
        public final String bonus;

        RechargePackage(long id, String amount, String bonus) {
            this.id = id;
            this.amount = amount;
            this.bonus = bonus;
        }
    }

    /** 与参考源码一致：0.01 到 10000 元，最多两位小数，不使用科学计数法。 */
    public static String normalizeAmount(String raw) {
        String text = raw == null ? null : raw.trim();
        if (text == null || !text.matches("\\d{1,7}(\\.\\d{1,2})?")) return null;
        try {
            BigDecimal value = new BigDecimal(text);
            if (value.compareTo(new BigDecimal("0.01")) < 0
                    || value.compareTo(new BigDecimal("10000")) > 0) return null;
            return value.stripTrailingZeros().toPlainString();
        } catch (Exception ignored) {
            return null;
        }
    }

    /** 只有服务端 payWay 中包含 2 时才开放支付宝。 */
    public static Options options(JSONObject payload) {
        requireSuccess(payload);
        JSONObject data = payload.optJSONObject("data");
        if (data == null) throw new IllegalArgumentException("未获取到支付方式");
        JSONArray ways = data.optJSONArray("payWay");
        boolean enabled = false;
        if (ways != null) {
            for (int i = 0; i < ways.length(); i++) {
                if ("2".equals(ways.optString(i).trim())) {
                    enabled = true;
                    break;
                }
            }
        }
        return new Options(enabled, HotWaterPolicy.text(data, "noSaveMessage"));
    }

    /** 只接受服务端返回的合法档位，并按 typeId 去重。 */
    public static List<RechargePackage> packages(JSONObject payload) {
        requireSuccess(payload);
        JSONArray data = payload.optJSONArray("data");
        if (data == null) throw new IllegalArgumentException("未获取到充值金额");
        List<RechargePackage> result = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (int i = 0; i < data.length(); i++) {
            JSONObject row = data.optJSONObject(i);
            if (row == null) continue;
            long id = row.optLong("typeId", -1);
            String amount = normalizeAmount(row.optString("amount", ""));
            if (id < 0 || amount == null || !seen.add(id)) continue;
            result.add(new RechargePackage(id, amount,
                    normalizeAmount(row.optString("givenMoney", ""))));
        }
        return result;
    }

    /**
     * 下单签名只覆盖 loginCode、payWay、rechargeMoney、telPhone，顺序不能改变。
     * 返回小写 MD5；其余账号字段不参与签名。
     */
    public static String orderSignature(HotWaterConfig config, String amount) {
        String normalized = normalizeAmount(amount);
        if (config == null || normalized == null) {
            throw new IllegalArgumentException("请选择有效充值金额");
        }
        String input = "loginCode" + config.loginCode
                + "payWay2"
                + "rechargeMoney" + normalized
                + "telPhone" + config.telephone
                + "sign-kailu=";
        try {
            byte[] digest = MessageDigest.getInstance("MD5")
                    .digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte value : digest) hex.append(String.format("%02x", value & 0xff));
            return hex.toString();
        } catch (Exception error) {
            throw new IllegalStateException("无法生成充值签名", error);
        }
    }

    /** 支付宝订单串原样交给官方 SDK；URL、空值和缺少 sign 的响应一律拒绝。 */
    public static String orderInfo(JSONObject payload) {
        requireSuccess(payload);
        Object data = payload.opt("data");
        String info = null;
        if (data instanceof String) {
            info = (String) data;
        } else if (data instanceof JSONObject) {
            Object value = ((JSONObject) data).opt("orderInfo");
            if (value instanceof String) info = (String) value;
        }
        if (info == null || info.trim().isEmpty()) {
            throw new IllegalArgumentException("未获取到支付宝订单，请稍后再试");
        }
        String trimmed = info.trim();
        if (trimmed.regionMatches(true, 0, "http", 0, 4) || !info.contains("sign=")) {
            throw new IllegalArgumentException("服务器未返回有效的支付宝订单");
        }
        return info;
    }

    /** SDK 返回码只用于展示结果，绝不据此直接增加本地余额。 */
    public static String paymentMessage(String code) {
        String value = code == null ? "" : code.trim();
        switch (value) {
            case "9000": return "支付宝支付成功，正在刷新余额";
            case "8000": return "支付处理中，请稍后刷新余额确认到账";
            case "6001": return "已取消支付";
            case "6002": return "网络异常，支付结果尚未确认，请先刷新余额核实";
            case "4000": return "支付未完成，可查看支付宝账单后重试";
            case "5000": return "重复的支付请求，请先刷新余额确认是否到账";
            default: return "支付结果尚未确认，请先刷新余额或查看支付宝账单，避免重复充值";
        }
    }

    private static void requireSuccess(JSONObject payload) {
        String error = HotWaterPolicy.errorOf(payload);
        if (error != null) throw new IllegalArgumentException(error);
    }
}
