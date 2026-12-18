package cn.ztu.campus.net;

import android.content.Context;
import android.content.SharedPreferences;

import cn.ztu.campus.data.SecurePrefs;

/**
 * 接口配置。默认值来自对学校客户端的协议分析：
 * 服务器 = 学校主机，api 前缀 = mobileapi_ydxy，学校标识 = ztu。
 * 用户可在「高级设置与诊断」里覆盖；密钥与会话只存在本机。
 *
 * 1.9.5 起敏感字段（会话密钥 / 设备 AES 密钥 / 手工 Token）经 {@link SecurePrefs}
 * 用 Android Keystore 的不可导出 AES 密钥加密后落盘，不再是明文 XML。
 */
public class ApiConfig {
    private static final String PREFS = "api_config";
    /** 与校内客户端一致的版本号；Token 与登录报文都用它。 */
    public static final String CLIENT_VERSION = "3.2.0";
    /** 教务系统（正方「教学管理信息服务平台」）统一身份认证入口；成绩只能从这里查。 */
    // 1.9.6：主机名与协议路径改成运行时解密（SecureStrings），
    // 避免 strings classes.dex 一把捞到这套 App 打了哪些接口。
    public static final String JWXT_SSO_URL =
            cn.ztu.campus.security.SecureStrings.s(4)
                    + cn.ztu.campus.security.SecureStrings.s(5)
                    + UrlEncode.encode(
                            cn.ztu.campus.security.SecureStrings.s(3)
                                    + cn.ztu.campus.security.SecureStrings.s(6));
    public static final String JWXT_HOME = cn.ztu.campus.security.SecureStrings.s(3) + "/";

    /*
     * 需要加密落盘的字段（见 save()/构造器）：
     *   sessionKey —— 会话密钥，拿到就能冒用登录态；
     *   aesKey     —— 设备 AES 密钥，能解开全部业务报文；
     *   accessToken —— 手工 Token，等同会话。
     * 其余字段（学号/姓名/班级/服务器地址）加密收益低，且诊断页要读，保持明文。
     */

    public String baseUrl;
    public String apiPrefix;
    public String schoolId;
    public String uniqueCode;
    public String aesKeyBase64;
    /** 手动指定时优先使用；为空则用下面三个字段拼。 */
    public String accessToken;
    public String sessionUserId;
    public String sessionUserType;
    public String sessionKey;
    /** 班级 ID（登录返回 bjid），通讯录要用。 */
    public String classId;
    public String userName;
    public String className;
    public String department;
    public boolean useEncryption;
    /**
     * 登录密码（可选，1.9.49 起用于会话静默续期）。
     *
     * 仅当用户在登录页勾选「自动续期」时才落盘，且只经 {@link SecurePrefs}
     * 用 Keystore 不可导出密钥加密保存，与 sessionKey 同级保护；
     * 退出登录（{@link #clearSession()}）时一并清除，绝不保留。
     */
    public String loginPassword;
    /** 会话过期时是否允许用已存密码自动重新登录（默认开，登录页可关）。 */
    public boolean autoRelogin;
    private final SharedPreferences prefs;
    private final SecurePrefs secure;
    /** 生成设备 Token 需要 ANDROID_ID（与 i昭院 的 r.c(context) 一致）。 */
    private final Context appContext;

    public ApiConfig(Context context) {
        appContext = context.getApplicationContext();
        secure = new SecurePrefs(context, PREFS);
        prefs = secure.raw();
        baseUrl = prefs.getString("baseUrl", cn.ztu.campus.security.SecureStrings.s(1));
        apiPrefix = prefs.getString("apiPrefix", cn.ztu.campus.security.SecureStrings.s(2));
        schoolId = prefs.getString("schoolId", cn.ztu.campus.security.SecureStrings.s(34));
        // 实测服务端取值是小写 ztu（响应里 lyyd3_school_id=ZTXY）
        if ("ZTXY".equalsIgnoreCase(schoolId)) schoolId = cn.ztu.campus.security.SecureStrings.s(34);
        uniqueCode = prefs.getString("uniqueCode", "");
        aesKeyBase64 = secure.getSecret("aesKey", "");
        accessToken = secure.getSecret("accessToken", "");
        sessionUserId = prefs.getString("sessionUserId", "");
        sessionUserType = prefs.getString("sessionUserType", "");
        sessionKey = secure.getSecret("sessionKey", "");
        classId = prefs.getString("classId", "");
        userName = prefs.getString("userName", "");
        className = prefs.getString("className", "");
        department = prefs.getString("department", "");
        useEncryption = prefs.getBoolean("useEncryption", true);
        loginPassword = secure.getSecret("loginPassword", "");
        autoRelogin = prefs.getBoolean("autoRelogin", true);
        migratePlaintextSecrets();
    }

    /**
     * 把老版本留下的明文凭据就地改写成密文。
     *
     * 只读不写的话，升级后旧明文会一直躺在 prefs 里——读路径兼容了，但风险没消除。
     * 这里在构造末尾检查一次：三个敏感字段里只要有一个还是明文，就整体 save() 一次
     * （save 是幂等的，写入的值就是刚读出来的值，不会改动任何状态）。
     */
    private void migratePlaintextSecrets() {
        boolean needSave = false;
        for (String key : new String[]{"sessionKey", "aesKey", "accessToken", "loginPassword"}) {
            String stored;
            try {
                stored = prefs.getString(key, null);
            } catch (Exception exc) {
                continue;
            }
            if (stored == null || stored.isEmpty()) continue;
            if (!stored.startsWith("enc1:")) needSave = true;
        }
        if (!needSave) return;
        // 注意用 ensureAvailable()：首次升级时密钥还不存在，
        // 用只读的 available() 会返回 false，迁移就被永久跳过（踩过一次）。
        if (!SecurePrefs.ensureAvailable()) return;   // Keystore 真不可用时保持原样，下次启动再试
        // 只重写这三个字段，不走 save()：
        // save() 会把内存里的全部字段刷回去，万一某个字段刚因解密失败变成空串，
        // 就会把服务端本来就存着的值抹掉。迁移只做「明文→密文」，不碰别的。
        SharedPreferences.Editor editor = prefs.edit();
        secure.putSecret(editor, "sessionKey", sessionKey);
        secure.putSecret(editor, "aesKey", aesKeyBase64);
        secure.putSecret(editor, "accessToken", accessToken);
        editor.apply();
    }

    public void save() {
        SharedPreferences.Editor editor = prefs.edit();
        editor.putString("baseUrl", baseUrl)
                .putString("apiPrefix", apiPrefix)
                .putString("schoolId", schoolId)
                .putString("uniqueCode", uniqueCode)
                .putString("sessionUserId", sessionUserId == null ? "" : sessionUserId)
                .putString("sessionUserType", sessionUserType == null ? "" : sessionUserType)
                .putString("classId", classId == null ? "" : classId)
                .putString("userName", userName == null ? "" : userName)
                .putString("className", className == null ? "" : className)
                .putString("department", department == null ? "" : department)
                .putBoolean("useEncryption", useEncryption)
                .putBoolean("autoRelogin", autoRelogin);
        secure.putSecret(editor, "aesKey", aesKeyBase64);
        secure.putSecret(editor, "accessToken", accessToken);
        secure.putSecret(editor, "sessionKey", sessionKey);
        secure.putSecret(editor, "loginPassword", loginPassword);
        editor.apply();
    }

    /** 记住/更新自动续期凭据；enabled=false 时把已存密码一起抹掉。 */
    public void applyReloginPreference(boolean enabled, String password) {
        autoRelogin = enabled;
        loginPassword = enabled ? (password == null ? "" : password) : "";
        save();
    }

    /** 是否具备静默续期的全部前提：开关、账号、密码、设备密钥。 */
    public boolean canAutoRelogin() {
        return autoRelogin
                && sessionUserId != null && !sessionUserId.isEmpty()
                && loginPassword != null && !loginPassword.isEmpty()
                && uniqueCode != null && !uniqueCode.isEmpty()
                && aesKeyBase64 != null && !aesKeyBase64.isEmpty();
    }

    public void applySession(Session session) {
        if (session == null) return;
        sessionUserId = session.userId;
        sessionUserType = session.userType;
        sessionKey = session.sessionKey;
        if (session.schoolId != null && !session.schoolId.isEmpty()) schoolId = session.schoolId;
        if (session.classId != null && !session.classId.isEmpty()) classId = session.classId;
        if (session.userName != null && !session.userName.isEmpty()) userName = session.userName;
        if (session.className != null && !session.className.isEmpty()) className = session.className;
        if (session.department != null && !session.department.isEmpty()) department = session.department;
        accessToken = "";
        save();
    }

    public void clearSession() {
        sessionUserId = "";
        sessionUserType = "";
        sessionKey = "";
        accessToken = "";
        // 退出登录必须同时抹掉续期凭据，否则下一次同步会把会话悄悄登回来，
        // 「退出登录」就成了摆设。
        loginPassword = "";
        // 身份字段一起清掉，避免退出登录后「我的」仍显示上一次的姓名/班级/院系。
        userName = "";
        className = "";
        department = "";
        save();
    }

    /** 供需要 ANDROID_ID 的登录报文使用。 */
    public Context context() {
        return appContext;
    }

    public boolean hasSession() {
        return sessionKey != null && !sessionKey.isEmpty();
    }

    /** 有没有可用的 Token（手填的或自动拼的）。 */
    public boolean hasToken() {
        if (accessToken != null && accessToken.trim().length() > 2) return true;
        return hasSession();
    }

    public String buildToken() {
        if (accessToken != null && accessToken.trim().length() > 2) return accessToken.trim();
        if (!hasSession()) {
            if (uniqueCode == null || uniqueCode.isEmpty()) return "";
            // i昭院 冷启动发码（h() 路径）的 Access-Token 明文只有 7 个字段，不含 deviceId；
            // 长度约 140 字节 → Base64 后正好 192 字符，与抓包一致。
            // JSON: {clientVersion,currentTime,deviceModel,sessionKey,userId,userType,xxdm}
            StringBuilder guest = new StringBuilder("{");
            guest.append("\"clientVersion\":\"").append(CLIENT_VERSION).append("\"");
            guest.append(",\"currentTime\":\"").append(System.currentTimeMillis()).append("\"");
            guest.append(",\"deviceModel\":\"");
            guest.append(android.os.Build.MODEL == null ? "" : android.os.Build.MODEL.trim().replace(" ", "_"));
            guest.append("\"");
            guest.append(",\"sessionKey\":\"\"");
            guest.append(",\"userId\":\"\"");
            guest.append(",\"userType\":\"\"");
            guest.append(",\"xxdm\":\"\"");
            guest.append("}");
            return guest.toString();
        }
        StringBuilder sb = new StringBuilder("{");
        sb.append("\"clientVersion\":\"").append(CLIENT_VERSION).append("\"");
        sb.append(",\"deviceModel\":\"");
        sb.append(android.os.Build.MODEL == null ? "" : android.os.Build.MODEL.replace("\"", ""));
        sb.append("\"");
        sb.append(",\"sessionKey\":\"").append(nullToEmpty(sessionKey)).append("\"");
        sb.append(",\"userId\":\"").append(nullToEmpty(sessionUserId)).append("\"");
        sb.append(",\"userType\":\"").append(nullToEmpty(sessionUserType)).append("\"");
        sb.append(",\"xxdm\":\"").append(nullToEmpty(schoolId)).append("\"");
        sb.append(",\"currentTime\":\"").append(System.currentTimeMillis()).append("\"");
        sb.append("}");
        return sb.toString();
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value.replace("\"", "");
    }

    public String url(String path) {
        String base = baseUrl == null ? "" : baseUrl.trim();
        if (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        String p = path.startsWith("/") ? path : "/" + path;
        if (p.startsWith("/open/") || p.startsWith("/api/")) {
            return base + "/" + apiPrefix + p;
        }
        return base + p;
    }
}
