package cn.ztu.campus.net;

import android.text.TextUtils;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 趣智校园热水协议客户端（Java 原生，无第三方依赖）。
 *
 * 服务：https://v3-api.china-qzxy.cn（趣智校园云端，昭通学院使用）。
 * 协议参考：quzhi-campus（MIT 上游 LinYu/muguang，已清理作者信息）的 HotWaterApi/QzxyLogin/RechargeProtocol。
 *
 * 登录：手机号 + 密码（MD5 取后 10 位十六进制）→ /user/login → projectId/userId/accountId/loginCode。
 * 业务：查余额 /account/wallet/money、查设备 /device/info/mac、开阀 /order/ali/tcpDevice/downRate/rateOrder、
 *       关阀 /order/tcpDevice/closeOrder、账单 /order/query/account/bill/list。
 */
public class HotWaterApi {
    public static final String BASE_URL = cn.ztu.campus.security.SecureStrings.s(24);
    public static final String CLIENT_VERSION = "1.1.11";
    /** 短信登录/注册用的客户端版本（quzhi QZXY_SMS_LOGIN_CLIENT_VERSION）。 */
    public static final String SMS_LOGIN_CLIENT_VERSION = "6.5.24";
    private static final String UA = "Mozilla/5.0 (Linux; Android 14; AppleWebKit/537.36 Mobile Safari/537.36)";
    private static final int TIMEOUT = 15000;

    /** 登录结果：拿到项目/账号字段。 */
    public static final class LoginResult {
        public final boolean ok;
        public final HotWaterConfig config;
        public final String message;

        LoginResult(boolean ok, HotWaterConfig config, String message) {
            this.ok = ok;
            this.config = config;
            this.message = message;
        }
    }

    /** 密码加密：MD5 十六进制取后 10 位（大写）。 */
    public static String encodePassword(String password) {
        try {
            MessageDigest digest = MessageDigest.getInstance("MD5");
            byte[] bytes = digest.digest(password.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : bytes) sb.append(String.format("%02X", b & 0xFF));
            String hex = sb.toString();
            return hex.length() > 10 ? hex.substring(hex.length() - 10) : hex;
        } catch (Exception e) {
            return "";
        }
    }

    /** 手机号校验：1[3-9] + 9 位数字。 */
    public static boolean isValidTelephone(String telephone) {
        return telephone != null && telephone.trim().matches("^1[3-9][0-9]{9}$");
    }

    /** 密码登录，返回 HotWaterConfig（projectId/userId/accountId/loginCode/telephone）。 */
    public static LoginResult login(String telephone, String password) {
        if (!isValidTelephone(telephone)) {
            return new LoginResult(false, null, "请输入有效的 11 位手机号");
        }
        if (TextUtils.isEmpty(password)) {
            return new LoginResult(false, null, "请输入密码");
        }
        Map<String, String> form = new LinkedHashMap<>();
        form.put("version", CLIENT_VERSION);
        form.put("phoneSystem", "android");
        form.put("telephone", telephone.trim());
        form.put("password", encodePassword(password));
        form.put("type", "0");
        return parseLogin(postForm(cn.ztu.campus.security.SecureStrings.s(25), form), telephone);
    }

    /** 短信验证码登录（type=5，走 /user/registerAndLogin）。 */
    public static LoginResult loginBySms(String telephone, String smsCode) {
        if (!isValidTelephone(telephone)) {
            return new LoginResult(false, null, "请输入有效的 11 位手机号");
        }
        if (smsCode == null || !smsCode.trim().matches("^[0-9]{6}$")) {
            return new LoginResult(false, null, "请输入 6 位短信验证码");
        }
        Map<String, String> form = new LinkedHashMap<>();
        form.put("telephone", telephone.trim());
        form.put("smsCode", smsCode.trim());
        form.put("type", "5");
        form.put("phoneSystem", "android");
        form.put("version", SMS_LOGIN_CLIENT_VERSION);
        return parseLogin(postForm(cn.ztu.campus.security.SecureStrings.s(26), form), telephone);
    }

    /** 发送短信验证码（登录用，typeId=3）。返回 null 表示成功，否则返回错误信息。 */
    public static String sendSmsCode(String telephone) {
        if (!isValidTelephone(telephone)) {
            return "请输入有效的 11 位手机号";
        }
        Map<String, String> query = new LinkedHashMap<>();
        query.put("telephone", telephone.trim());
        query.put("secret", smsSecret(telephone));
        query.put("typeId", "3");
        query.put("platform", "1");
        String raw = get(cn.ztu.campus.security.SecureStrings.s(27), query);
        if (raw == null) return "网络连接失败";
        try {
            JSONObject json = new JSONObject(raw);
            if (!json.optBoolean("success") || json.optInt("errorCode", 0) != 0) {
                return errorMessage(json);
            }
            return null;
        } catch (Exception e) {
            return "发送验证码失败：" + e.getMessage();
        }
    }

    /** 短信验证码签名：MD5(手机号前3位 + 后4位 + "klcx") 十六进制小写。 */
    public static String smsSecret(String telephone) {
        String normalized = telephone == null ? "" : telephone.trim();
        String raw = normalized.substring(0, Math.min(3, normalized.length()))
                + normalized.substring(Math.max(0, normalized.length() - 4)) + "klcx";
        try {
            MessageDigest digest = MessageDigest.getInstance("MD5");
            byte[] bytes = digest.digest(raw.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : bytes) sb.append(String.format("%02x", b & 0xFF));
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    /** 解析登录响应（密码登录与短信登录共用）。 */
    private static LoginResult parseLogin(String raw, String telephone) {
        if (raw == null) return new LoginResult(false, null, "网络连接失败");
        try {
            JSONObject json = new JSONObject(raw);
            if (!json.optBoolean("success") || json.optInt("errorCode", 0) != 0) {
                return new LoginResult(false, null, errorMessage(json));
            }
            JSONObject data = json.optJSONObject("data");
            if (data == null) return new LoginResult(false, null, "登录响应缺少账号信息");
            JSONObject account = data.optJSONObject("userAccount");
            if (account == null) return new LoginResult(false, null, "登录响应缺少账户信息");
            HotWaterConfig config = new HotWaterConfig();
            config.projectId = account.optInt("projectId", 0);
            config.userId = data.optInt("userId", 0);
            config.accountId = account.optInt("accountId", 0);
            config.loginCode = data.optString("loginCode", "");
            config.telephone = data.optString("telephone", telephone.trim());
            if (config.projectId <= 0 || config.userId <= 0 || config.accountId <= 0 || config.loginCode.isEmpty()) {
                return new LoginResult(false, null, "登录响应缺少项目或账户编号");
            }
            return new LoginResult(true, config, "登录成功");
        } catch (Exception e) {
            return new LoginResult(false, null, "登录响应解析失败：" + e.getMessage());
        }
    }

    /** 查询余额（元）。 */
    public static double balance(HotWaterConfig c) {
        Map<String, String> q = baseQuery(c);
        q.put("telPhone", c.telephone);
        q.put("phoneSystem", "android");
        q.put("version", c.version);
        JSONObject json = getJson(cn.ztu.campus.security.SecureStrings.s(28), q);
        if (json == null) return -1;
        return balanceYuan(json);
    }

    /** 查询设备信息。 */
    public static JSONObject deviceInfo(HotWaterConfig c) {
        Map<String, String> q = baseQuery(c);
        q.put("macAddress", c.snCode);
        q.put("phoneSystem", "android");
        q.put("version", c.version);
        return getJson(cn.ztu.campus.security.SecureStrings.s(29), q);
    }

    /** 查询当前是否有正在用的热水（返回原始 JSON，由 UI 解析状态）。 */
    public static JSONObject status(HotWaterConfig c) {
        return postFormJson(cn.ztu.campus.security.SecureStrings.s(30), buildForm(c, null));
    }

    /** 开阀。 */
    public static JSONObject open(HotWaterConfig c) {
        Map<String, String> form = buildForm(c, null);
        form.put("orderAuthCode", "");
        return postFormJson(cn.ztu.campus.security.SecureStrings.s(31), form);
    }

    /** 关阀。 */
    public static JSONObject close(HotWaterConfig c, String orderNo) {
        return postFormJson(cn.ztu.campus.security.SecureStrings.s(32), buildForm(c, orderNo));
    }

    /** 账单列表（month 形如 2026-11）。 */
    public static JSONObject billList(HotWaterConfig c, String month) {
        Map<String, String> q = baseQuery(c);
        q.put("month", month);
        q.put("billRequestType", "2");
        q.put("telPhone", c.telephone);
        q.put("phoneSystem", "android");
        q.put("version", c.version);
        return getJson(cn.ztu.campus.security.SecureStrings.s(33), q);
    }

    /* ---------------- 1.9.18 补齐：设备校验与订单结果 ---------------- */

    /**
     * 按设备码查询设备（扫码/蓝牙绑定后的服务端校验）。
     *
     * <p>这是判断「这台设备是否真实存在、当前账号能否控制」的唯一依据：
     * 二维码内容本身可以被伪造，只有本接口返回了数据才可信。</p>
     *
     * @param config 已登录的配置（snCode 可以是旧的，本方法用传入的 macAddress）
     * @param macAddress 待校验的 12 位设备码
     * @return 设备信息 JSON；失败返回 null
     */
    public static JSONObject deviceInfoForMac(HotWaterConfig config, String macAddress) {
        Map<String, String> q = baseQuery(config);
        q.put("macAddress", macAddress);
        q.put("phoneSystem", "android");
        q.put("version", config.version);
        return getJson(cn.ztu.campus.security.SecureStrings.s(29), q);
    }

    /** 开阀结果：源码 openResult(config, orderNo) → /order/tcpDevice/query/downRateResult。 */
    public static JSONObject openResult(HotWaterConfig c, String orderNo) {
        return postFormJson(cn.ztu.campus.security.SecureStrings.s(47), buildForm(c, orderNo));
    }

    /** 关阀结果：源码 closeResult(config, orderNo) → /order/tcpDevice/closeOrder/result/query。 */
    public static JSONObject closeResult(HotWaterConfig c, String orderNo) {
        return postFormJson(cn.ztu.campus.security.SecureStrings.s(48), buildForm(c, orderNo));
    }

    /** 消费结果（关阀后结算）。 */
    public static JSONObject consumeResult(HotWaterConfig c, String orderNo) {
        return postFormJson(cn.ztu.campus.security.SecureStrings.s(49), buildForm(c, orderNo));
    }

    /* ---------------- 1.9.18 补齐：消息 / 账户 ---------------- */

    /**
     * 源码 accountFields(c)：projectId/userId/accountId/loginCode/telPhone/phoneSystem/version(6.5.28)。
     * 注意是 telPhone（大写 P），version 固定 6.5.28。
     */
    private static Map<String, String> accountFields(HotWaterConfig c) {
        Map<String, String> q = new LinkedHashMap<>();
        q.put("projectId", String.valueOf(c.projectId));
        q.put("userId", String.valueOf(c.userId));
        q.put("accountId", String.valueOf(c.accountId));
        q.put("loginCode", c.loginCode);
        q.put("telPhone", c.telephone);
        q.put("phoneSystem", "android");
        q.put("version", "6.5.28");
        return q;
    }

    /** 消息列表：源码 baseQuery + telephone + phoneSystem。 */
    public static JSONObject messageList(HotWaterConfig c) {
        Map<String, String> q = baseQuery(c);
        q.put("telephone", c.telephone);
        q.put("phoneSystem", "android");
        return getJson(cn.ztu.campus.security.SecureStrings.s(50), q);
    }

    /**
     * 项目信息：源码 accountFields + telephone，并带 accountHeaders。
     * 端点 /project/info/triple 是官方明确要加 Config-Project/Config-Keys 的三个之一。
     */
    public static JSONObject projectInfo(HotWaterConfig c) {
        Map<String, String> q = accountFields(c);
        q.put("telephone", c.telephone);
        return getJsonWithAccount(cn.ztu.campus.security.SecureStrings.s(51), q, String.valueOf(c.projectId));
    }

    /** 账户信息：源码 accountFields + telephone，并带 accountHeaders。 */
    public static JSONObject accountInfo(HotWaterConfig c) {
        Map<String, String> q = accountFields(c);
        q.put("telephone", c.telephone);
        return getJsonWithAccount(cn.ztu.campus.security.SecureStrings.s(52), q, String.valueOf(c.projectId));
    }

    /* ---------------- 充值（只查询，不提交扣款）---------------- */

    /**
     * 源码 RechargeProtocol.auth(config)：8 个字段，version 固定 6.5.28。
     * 注意这里不是 baseQuery —— 源码明确用 auth()，字段更少且没有 orderNo 之类。
     */
    private static Map<String, String> rechargeAuth(HotWaterConfig c) {
        Map<String, String> q = new LinkedHashMap<>();
        q.put("projectId", String.valueOf(c.projectId));
        q.put("accountId", String.valueOf(c.accountId));
        q.put("userId", String.valueOf(c.userId));
        q.put("telephone", c.telephone);
        q.put("telPhone", c.telephone);
        q.put("loginCode", c.loginCode);
        q.put("phoneSystem", "android");
        q.put("version", "6.5.28");
        return q;
    }

    /** 支付方式（源码 rechargeOptions → /settlement/recharge/pay/mode）。 */
    public static JSONObject rechargeOptions(HotWaterConfig c) {
        return getJson(cn.ztu.campus.security.SecureStrings.s(55), rechargeAuth(c));
    }

    /** 充值档位（源码 rechargePackages → /settlement/recharge/package/list）。 */
    public static JSONObject rechargePackages(HotWaterConfig c) {
        return getJson(cn.ztu.campus.security.SecureStrings.s(56), rechargeAuth(c));
    }

    /**
     * 刻意不实现 createRecharge：那会创建真实支付订单并可能扣款。
     * 充值属于资金操作，由用户在学校/趣智官方渠道完成，本 App 只读展示。
     */

    /* ---------------- 响应字段深度查找（源码 HotWaterPayload.findNestedValue）---------------- */

    /** 在 JSONObject/JSONArray 里递归找第一个非 null 的 key。 */
    public static Object findNestedValue(Object value, String keyName) {
        if (value instanceof org.json.JSONObject) {
            org.json.JSONObject o = (org.json.JSONObject) value;
            if (o.has(keyName) && !o.isNull(keyName)) return o.opt(keyName);
            java.util.Iterator<String> it = o.keys();
            while (it.hasNext()) {
                Object found = findNestedValue(o.opt(it.next()), keyName);
                if (found != null) return found;
            }
        } else if (value instanceof org.json.JSONArray) {
            org.json.JSONArray a = (org.json.JSONArray) value;
            for (int i = 0; i < a.length(); i++) {
                Object found = findNestedValue(a.opt(i), keyName);
                if (found != null) return found;
            }
        }
        return null;
    }

    /** 源码 isConfirmedOpenResult：success + errorCode=0 + data.state=1 + data.result=0。 */
    public static boolean isOpenConfirmed(JSONObject payload, String expectedOrderNo) {
        if (payload == null) return false;
        JSONObject data = payload.optJSONObject("data");
        if (data == null) return false;
        String responseOrderNo = textOf(data.opt("orderNo"));
        if (responseOrderNo.isEmpty()) return false;
        if (expectedOrderNo != null && !expectedOrderNo.isEmpty() && !expectedOrderNo.equals(responseOrderNo)) return false;
        if (!payload.optBoolean("success", false)) return false;
        if (!payload.has("errorCode") || payload.isNull("errorCode") || payload.optInt("errorCode", -1) != 0) return false;
        if (!data.has("state") || data.isNull("state") || data.optInt("state", Integer.MIN_VALUE) != 1) return false;
        if (!data.has("result") || data.isNull("result") || data.optInt("result", Integer.MIN_VALUE) != 0) return false;
        return true;
    }

    private static String textOf(Object v) {
        return v == null ? "" : String.valueOf(v).trim();
    }

    /* ---------------- 内部工具 ---------------- */

    private static Map<String, String> baseQuery(HotWaterConfig c) {
        Map<String, String> q = new LinkedHashMap<>();
        q.put("projectId", String.valueOf(c.projectId));
        q.put("userId", String.valueOf(c.userId));
        q.put("loginCode", c.loginCode);
        q.put("accountId", String.valueOf(c.accountId));
        q.put("telephone", c.telephone);
        return q;
    }

    private static Map<String, String> buildForm(HotWaterConfig c, String orderNo) {
        Map<String, String> form = new LinkedHashMap<>();
        form.put("accountId", String.valueOf(c.accountId));
        form.put("loginCode", c.loginCode);
        form.put("phoneSystem", "android");
        form.put("projectId", String.valueOf(c.projectId));
        form.put("snCode", c.snCode);
        form.put("telephone", c.telephone);
        form.put("userId", String.valueOf(c.userId));
        form.put("version", c.version);
        if (orderNo != null && !orderNo.isEmpty()) form.put("orderNo", orderNo);
        return form;
    }

    private static JSONObject getJson(String endpoint, Map<String, String> query) {
        String raw = get(endpoint, query);
        return parse(raw);
    }

    private static JSONObject postFormJson(String endpoint, Map<String, String> form) {
        String raw = postForm(endpoint, form);
        return parse(raw);
    }

    private static JSONObject parse(String raw) {
        if (raw == null || raw.isEmpty()) return null;
        try {
            return new JSONObject(raw);
        } catch (Exception e) {
            return null;
        }
    }

    private static String errorMessage(JSONObject json) {
        String msg = json.optString("errorMessage", "");
        if (msg.isEmpty()) msg = json.optString("message", "");
        if (msg.isEmpty()) msg = json.optString("msg", "");
        if (msg.isEmpty()) msg = "趣智校园请求被拒绝";
        int code = json.optInt("errorCode", 0);
        return code != 0 ? msg + "（错误码 " + code + "）" : msg;
    }

    /** 余额解析：优先 *Str（元），否则 *（毫元 /1000）。 */
    private static double balanceYuan(JSONObject payload) {
        if (payload == null) return -1;
        String[] strKeys = {"accountRealMoneyStr", "accountMoneyStr", "balanceMoneyStr", "realMoneyStr"};
        for (String key : strKeys) {
            Double v = findNumber(payload, key);
            if (v != null) return v;
        }
        String[] milliKeys = {"accountRealMoney", "accountMoney"};
        for (String key : milliKeys) {
            Double v = findNumber(payload, key);
            if (v != null) return v / 1000.0;
        }
        Double v = findNumber(payload, "money");
        if (v == null) v = findNumber(payload, "balance");
        return v == null ? -1 : v;
    }

    /** 深度查找数值字段。 */
    private static Double findNumber(Object value, String key) {
        if (value instanceof JSONObject) {
            JSONObject obj = (JSONObject) value;
            if (obj.has(key) && !obj.isNull(key)) {
                Object v = obj.opt(key);
                return toDouble(v);
            }
            java.util.Iterator<String> it = obj.keys();
            while (it.hasNext()) {
                Double found = findNumber(obj.opt(it.next()), key);
                if (found != null) return found;
            }
            return null;
        } else if (value instanceof org.json.JSONArray) {
            org.json.JSONArray arr = (org.json.JSONArray) value;
            for (int i = 0; i < arr.length(); i++) {
                Double found = findNumber(arr.opt(i), key);
                if (found != null) return found;
            }
            return null;
        }
        return null;
    }

    private static Double toDouble(Object v) {
        if (v == null) return null;
        try {
            if (v instanceof Number) return ((Number) v).doubleValue();
            String s = v.toString().trim().replace("¥", "").replace(",", "");
            if (s.isEmpty()) return null;
            return Double.parseDouble(s);
        } catch (Exception e) {
            return null;
        }
    }

    /* ---------------- HTTP ---------------- */

    /** 源码 accountHeaders：这几个账户类端点必须带 Config-Project / Config-Keys。 */
    private static final String CONFIG_KEYS =
            "module_list,advertise_type,question_list,service_phone_list,banner_list_app,activity_list_app,aliCard_popup_config";

    private static String get(String endpoint, Map<String, String> query) {
        return get(endpoint, query, false);
    }

    private static String get(String endpoint, Map<String, String> query, boolean accountHeaders) {
        StringBuilder url = new StringBuilder(BASE_URL).append(endpoint);
        if (query != null && !query.isEmpty()) {
            url.append('?');
            boolean first = true;
            for (Map.Entry<String, String> e : query.entrySet()) {
                if (!first) url.append('&');
                url.append(e.getKey()).append('=').append(enc(e.getValue()));
                first = false;
            }
        }
        return request("GET", url.toString(), null, "application/x-www-form-urlencoded;charset=UTF-8",
                accountHeaders ? String.valueOf(c_projectId) : null);
    }

    /** 供 accountHeaders 使用的临时 projectId（调用 getJsonWithAccount 前设置）。 */
    private static String c_projectId = "";

    private static JSONObject getJsonWithAccount(String endpoint, Map<String, String> query, String projectId) {
        c_projectId = projectId;
        try {
            return parse(get(endpoint, query, true));
        } finally {
            c_projectId = "";
        }
    }

    private static String postForm(String endpoint, Map<String, String> form) {
        StringBuilder body = new StringBuilder();
        if (form != null) {
            boolean first = true;
            for (Map.Entry<String, String> e : form.entrySet()) {
                if (!first) body.append('&');
                body.append(e.getKey()).append('=').append(enc(e.getValue()));
                first = false;
            }
        }
        return request("POST", BASE_URL + endpoint, body.toString(), "application/x-www-form-urlencoded;charset=UTF-8", null);
    }

    private static String request(String method, String url, String body, String contentType, String configProject) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setRequestMethod(method);
            conn.setConnectTimeout(TIMEOUT);
            conn.setReadTimeout(TIMEOUT);
            conn.setRequestProperty("User-Agent", UA);
            conn.setRequestProperty("Accept", "application/json, text/plain, */*");
            // 源码 accountHeaders：Config-Project 可空，Config-Keys 必须有。
            if (configProject != null) {
                if (!configProject.isEmpty() && !"0".equals(configProject)) {
                    conn.setRequestProperty("Config-Project", configProject);
                }
                conn.setRequestProperty("Config-Keys", CONFIG_KEYS);
            }
            if (body != null) {
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", contentType);
                conn.getOutputStream().write(body.getBytes(StandardCharsets.UTF_8));
            }
            int status = conn.getResponseCode();
            InputStream stream = status >= 400 ? conn.getErrorStream() : conn.getInputStream();
            if (stream == null) return null;
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = stream.read(buf)) > 0) out.write(buf, 0, n);
            stream.close();
            return out.toString("UTF-8");
        } catch (Exception e) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static String enc(String value) {
        try {
            return URLEncoder.encode(value == null ? "" : value, "UTF-8");
        } catch (Exception e) {
            return "";
        }
    }
}