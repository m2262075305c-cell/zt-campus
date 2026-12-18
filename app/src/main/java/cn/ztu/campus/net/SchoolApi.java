package cn.ztu.campus.net;

import android.os.Build;
import android.text.TextUtils;

import org.json.JSONObject;

/**
 * 学校接口清单：只保留昭院通真正使用、且在本校服务端实测可用的端点。
 *
 * 2026-11-30 清理：1.8.5 接口普查补的 57 个「本校 404 / 未配 / 无调用方」方法已删除，
 * 普查结论归档在 docs/API-CENSUS.md，需要恢复某个端点时按该文档重新实现即可。
 */
public class SchoolApi {
    private final ApiClient client;

    public SchoolApi(ApiClient client) {
        this.client = client;
    }

    /** 登录提示（无需登录、明文即可，用于连通性自检）。 */
    public ApiResult passTips() {
        return client.get(cn.ztu.campus.security.SecureStrings.s(10));
    }

    /** 设备密钥握手：拿到 onlyCode 与 sk（服务端为该校实例真实可用）。 */
    public Handshake.Outcome handshake() {
        return Handshake.run(client);
    }

    /** 没有设备密钥时先握手，握手结果直接写进配置。返回 null 表示已有可用密钥。 */
    public Handshake.Outcome ensureDeviceKey(ApiConfig config) {
        if (config == null) return null;
        if (!TextUtils.isEmpty(config.uniqueCode) && client.canEncrypt()) return null;
        Handshake.Outcome outcome = Handshake.run(client);
        Handshake.apply(config, outcome);
        return outcome;
    }

    /** 账号密码登录（报文必须带全设备字段，缺字段会落到 0001）。 */
    public ApiResult login(String userId, String password, String schoolId, String deviceCode) {
        try {
            JSONObject body = new JSONObject();
            body.put("userId", userId);
            body.put("passw", password);
            body.put("schoolId", schoolId);
            body.put("city", "");
            body.put("province", "");
            body.put("clientVersion", ApiConfig.CLIENT_VERSION);
            body.put("serverApiVersion", ApiConfig.CLIENT_VERSION);
            body.put("androidClientVersionCode", "9");
            body.put("deviceModel", Build.MODEL == null ? "" : Build.MODEL);
            body.put("deviceType", "1");
            body.put("deviceVersion", Build.VERSION.RELEASE == null ? "" : Build.VERSION.RELEASE);
            body.put("latitude", "");
            body.put("longitude", "");
            body.put("imei", deviceCode == null ? "" : deviceCode);
            body.put("deviceId", deviceCode == null ? "" : deviceCode);
            return client.postJson(cn.ztu.campus.security.SecureStrings.s(8), body.toString());
        } catch (Exception exc) {
            return new ApiResult(false, -1, null, "构造登录报文失败: " + exc.getMessage(), null, null, "", 0);
        }
    }

    /**
     * 发送短信验证码。
     *
     * 2026-12-18 在 MuMu 上对真实服务端逐步验证：
     *   /open/auth/sendSmsCode → HTTP 404（不是服务端路径）
     *   /open/auth/SendSms     → 200，报文必须 AES 加密（明文回 0006「AES解密密文」）
     *   /open/auth/checkLoginPhone → 200，未绑定号码明确回「您的手机号还未绑定，请使用账号登录」
     *
     * 结论：先查手机号是否绑定，未绑定直接把它返回给界面，不再发一条注定失败的短信；
     * 已绑定才走 SendSms。请求体按服务端协议只带 {phone}。
     */
    public ApiResult sendSmsCode(String phone) {
        try {
            String value = phone == null ? "" : phone.trim();
            // 运行时 Hook OpenSSL 抓到的官方明文是 {"phoneNum":"..."}，不是 phone。
            // 之前一直回「输入手机号不合法」就是因为服务端读不到 phoneNum。
            JSONObject body = new JSONObject();
            body.put("phoneNum", value);
            ApiResult result = client.postJson("/open/auth/SendSms", body.toString());
            android.util.Log.i("ZTC-SMS", "sendSms " + result.summary() + " data=" + result.data);
            return result;
        } catch (Exception exc) {
            return new ApiResult(false, -1, null, "构造短信请求失败: " + exc.getMessage(), null, null, "", 0);
        }
    }

    /** 检查手机号是否已登记（协议与 i昭院一致，仅用于登录前诊断，不猜测绑定状态）。 */
    public ApiResult checkLoginPhone(String phone) {
        try {
            JSONObject body = new JSONObject();
            body.put("phone", phone == null ? "" : phone.trim());
            body.put("schoolId", cn.ztu.campus.security.SecureStrings.s(34));
            body.put("clientVersion", cn.ztu.campus.net.ApiConfig.CLIENT_VERSION);
            return client.postJson("/open/auth/checkLoginPhone", body.toString());
        } catch (Exception exc) {
            return new ApiResult(false, -1, null, "构造手机号校验失败: " + exc.getMessage(), null, null, "", 0);
        }
    }

    /**
     * 手机验证码登录。i昭院 3.2.0 的端点和字段为 {userId:手机号, code:短信码}；
     * 与密码登录一样从成功 data 中捕获 sessionKey，验证码本身绝不落盘。
     */
    public ApiResult loginBySmsAndCapture(ApiConfig config, String phone, String code) {
        try {
            JSONObject body = new JSONObject();
            String phoneValue = phone == null ? "" : phone.trim();
            String codeValue = code == null ? "" : code.trim();
            // 官方明文字段（EVP Hook 抓取，一字不差）：
            // {"passw":"","schoolId":"ZTXY","userId":"","androidClientVersionCode":"9",
            //  "checkCode":"<验证码>","city":"","clientVersion":"3.2.0","deviceId":"<androidId>",
            //  "deviceModel":"<MODEL>","deviceType":"1","deviceVersion":"<RELEASE>",
            //  "imei":"<androidId>","latitude":"","longitude":"","phoneNum":"<手机号>",
            //  "province":"","serverApiVersion":"3.2.0"}
            String androidId = "";
            try {
                androidId = android.provider.Settings.Secure.getString(
                        config.context().getContentResolver(), "android_id");
            } catch (Exception ignored) { }
            if (androidId == null) androidId = "";
            body.put("passw", "");
            body.put("schoolId", "ZTXY");
            body.put("userId", "");
            body.put("androidClientVersionCode", "9");
            body.put("checkCode", codeValue);
            body.put("city", "");
            body.put("clientVersion", ApiConfig.CLIENT_VERSION);
            body.put("deviceId", androidId);
            body.put("deviceModel", android.os.Build.MODEL == null ? "" : android.os.Build.MODEL);
            body.put("deviceType", "1");
            body.put("deviceVersion", android.os.Build.VERSION.RELEASE == null ? "" : android.os.Build.VERSION.RELEASE);
            body.put("imei", androidId);
            body.put("latitude", "");
            body.put("longitude", "");
            body.put("phoneNum", phoneValue);
            body.put("province", "");
            body.put("serverApiVersion", ApiConfig.CLIENT_VERSION);
            ApiResult result = client.postJson("/open/auth/loginBySms", body.toString());
            if (result.isSuccess()) {
                Session session = Session.fromLoginData(result.data);
                if (session != null) config.applySession(session);
            }
            return result;
        } catch (Exception exc) {
            return new ApiResult(false, -1, null, "构造验证码登录报文失败: " + exc.getMessage(), null, null, "", 0);
        }
    }

    /**
     * 设备（游客）登录：官方客户端在真正登录前先用设备码换一个匿名会话，
     * 之后 checkLoginPhone / SendSms 的 Access-Token 就是这枚会话签出来的。
     * 我们原来没做这一步，服务端把发码请求当成非法设备，回「输入手机号不合法」。
     */
    public ApiResult loginByDeviceAndCapture(ApiConfig config, String deviceCode) {
        try {
            JSONObject body = new JSONObject();
            body.put("deviceId", deviceCode == null ? "" : deviceCode);
            body.put("imei", deviceCode == null ? "" : deviceCode);
            body.put("schoolId", cn.ztu.campus.security.SecureStrings.s(34));
            body.put("clientVersion", ApiConfig.CLIENT_VERSION);
            body.put("deviceType", "1");
            ApiResult result = client.postJson("/open/auth/loginByDevice", body.toString());
            if (result.isSuccess()) {
                Session session = Session.fromLoginData(result.data);
                if (session != null) config.applySession(session);
            }
            android.util.Log.i("ZTC-SMS", "loginByDevice " + result.summary());
            return result;
        } catch (Exception exc) {
            return new ApiResult(false, -1, null, "构建设备登录报文失败: " + exc.getMessage(), null, null, "", 0);
        }
    }

    /** 退出登录。 */
    public ApiResult logout() {
        return client.postJson(cn.ztu.campus.security.SecureStrings.s(9), "{}");
    }

    /** 登录并自动捕获会话（成功时把 sessionKey 等写入配置）。 */
    public ApiResult loginAndCapture(ApiConfig config, String userId, String password, String schoolId) {
        ApiResult result = login(userId, password, schoolId, config.uniqueCode);
        if (result.isSuccess()) {
            Session session = Session.fromLoginData(result.data);
            if (session != null) config.applySession(session);
        }
        return result;
    }

    /** 从登录返回里解析会话，供界面展示。 */
    public static Session parseSession(ApiResult result) {
        return result != null && result.isSuccess() ? Session.fromLoginData(result.data) : null;
    }

    /* ---------------- 业务数据（登录后） ---------------- */

    /** 当前学期：{"xn":"2026-2027","xq":"1","xlh":"…","ksrq":"…","jsrq":"…"} */
    public ApiResult termInfo() {
        return client.get(cn.ztu.campus.security.SecureStrings.s(11));
    }

    public ApiResult termParams() {
        return client.get(cn.ztu.campus.security.SecureStrings.s(12));
    }

    /** 节次时间表。 */
    public ApiResult courseSections() {
        return client.get(cn.ztu.campus.security.SecureStrings.s(13));
    }

    /** 整学期课表：参数 xn/xq 放进加密 data。 */
    public ApiResult scheduleOfTerm(String xn, String xq) {
        return client.getEncrypted(cn.ztu.campus.security.SecureStrings.s(14),
                "{\"xn\":\"" + safe(xn) + "\",\"xq\":\"" + safe(xq) + "\"}");
    }

    /** 待考（本学期）。 */
    public ApiResult exams() {
        return client.get(cn.ztu.campus.security.SecureStrings.s(16));
    }

    /** 成绩：参数 xn（如 2025-2026）。本校该接口当前返回 0 条（服务端配置限制）。 */
    public ApiResult grades(String xn) {
        return client.getEncrypted(cn.ztu.campus.security.SecureStrings.s(18), "{\"xn\":\"" + safe(xn) + "\"}");
    }

    public ApiResult news(String yyid) {
        return client.postJson(cn.ztu.campus.security.SecureStrings.s(20), "{\"yyid\":\"" + yyid + "\",\"page\":1,\"pageSize\":20}");
    }

    /* ---------------- 通讯录（实测可用） ---------------- */

    /** 通讯录首页结构：校园黄页 / 常用联系人 / 班级通讯录。 */
    public ApiResult addressbookInit() {
        return client.get(cn.ztu.campus.security.SecureStrings.s(21));
    }

    /** 班级通讯录：bjid 来自登录返回。返回姓名/学号/部门/手机号等。 */
    public ApiResult classAddressbook(String classId) {
        return client.getEncrypted(cn.ztu.campus.security.SecureStrings.s(22),
                "{\"bjid\":\"" + safe(classId) + "\"}");
    }

    /** 快讯 Tab 列表（学校配置的资讯分组）。 */
    public ApiResult newsTabs() {
        return client.get(cn.ztu.campus.security.SecureStrings.s(19));
    }

    /** 课表模块下的成绩入口（与平台成绩同源，官方 App 用这个）。 */
    public ApiResult gradeListViaSchedule(String xn) {
        return client.getEncrypted(cn.ztu.campus.security.SecureStrings.s(15),
                "{\"xn\":\"" + safe(xn) + "\"}");
    }

    private static String safe(String value) {
        return value == null ? "" : value.replace("\"", "");
    }
}