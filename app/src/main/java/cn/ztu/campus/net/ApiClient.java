package cn.ztu.campus.net;

import android.text.TextUtils;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;

/**
 * 学校接口客户端。
 *
 * 协议要点（对客户端 3.2.0 反编译 + 服务端实测确认）：
 * 1) 响应统一为 {"code","msg","data"}，code="0" 为成功；0006 在未登录/密文无法解码时出现，
 *    0001 是服务端的统一异常兜底（账号不存在、流程不满足都会落到这里）。
 * 2) 公共头：Access-Token（JSON 或加密后的 base64，需百分号编码）、Unique-Code（设备码）、AppType=ydxy。
 * 3) 加密请求：Access-Token 与报文都走 AES/ECB/PKCS5Padding + Base64，密钥是该设备在服务端登记的 16 字节 sk。
 * 4) GET 带参数时不拼普通查询串，而是把参数 JSON 加密后放进唯一 data 参数（?data=<urlencode(base64)>）。
 * 5) 握手第二步的 POST 必须用 Content-Type: text/plain —— 用 application/json 会被服务端绑定成 JSON
 *    并直接返回 0001；不带 Content-Type 会按表单语义改写密文并返回 0006。
 */
public class ApiClient {
    private static final String UA = "Dalvik/2.1.0 (Linux; U; Android 15; app.ZTCampus)";
    private static final int TIMEOUT = 15000;
    private static final String DEFAULT_CT = "application/json;charset=UTF-8";

    private final ApiConfig config;
    /** 续期器内部发起的登录请求要置 true，避免登录失败又触发续期造成递归。 */
    private boolean suppressRenewal;

    public ApiClient(ApiConfig config) {
        this.config = config;
    }

    /** 仅供 {@link SessionRenewer}：拿到一个不做自动续期的客户端。 */
    ApiClient suppressingRenewal() {
        this.suppressRenewal = true;
        return this;
    }

    public ApiResult get(String path) {
        return request("GET", path, null, null, null, null, true, true, true);
    }

    /** GET 加密参数：参数 JSON → AES → base64 → 放入唯一 data 参数。 */
    public ApiResult getEncrypted(String path, String paramsJson) {
        String query = null;
        try {
            query = "data=" + percentEncode(encrypt(paramsJson == null ? "{}" : paramsJson));
        } catch (Exception ignored) {
            // 密钥不可用时退化为无参数 GET，由服务端返回明确错误。
        }
        return request("GET", path, null, query, null, null, false, true, true);
    }

    public ApiResult postJson(String path, String jsonBody) {
        return request("POST", path, jsonBody, null, null, null, true, true, true);
    }

    /**
     * 明文 JSON POST（不 AES 加密报文，但仍带 Token 头）。
     * 部分 /open/auth/* 端点（短信发码、验证码登录）实测不接受密文 body：
     * 用加密方式时服务端会把 phone/code 当空值，回「输入手机号不合法」「请传入验证码」。
     */
    public ApiResult postJsonPlain(String path, String jsonBody) {
        return request("POST", path, jsonBody, null, null, "application/json;charset=UTF-8",
                false, true, true);
    }

    public ApiResult postForm(String path, String query) {
        return request("POST", path, null, query, null, null, false, true, true);
    }

    /** 握手专用：不做 AES、不带 Token/Unique-Code，只带自定义头。 */
    public ApiResult postRaw(String path, String body, Map<String, String> extraHeaders, String contentType) {
        return request("POST", path, body, null, extraHeaders, contentType, false, false, false);
    }

    /** 握手专用 GET。 */
    public ApiResult getRaw(String path, Map<String, String> extraHeaders) {
        return request("GET", path, null, null, extraHeaders, null, false, false, false);
    }

    private ApiResult request(String method, String path, String body, String query,
                              Map<String, String> extraHeaders, String contentType,
                              boolean encryptBody, boolean sendToken, boolean allowRenewal) {
        String urlString = config.url(path);
        if (query != null && query.length() > 0) {
            urlString += (urlString.contains("?") ? "&" : "?") + query;
        }
        long started = System.currentTimeMillis();
        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlString);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod(method);
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(TIMEOUT);
            conn.setReadTimeout(TIMEOUT);
            conn.setRequestProperty("User-Agent", UA);
            conn.setRequestProperty("AppType", "ydxy");
            if (sendToken) {
                if (!TextUtils.isEmpty(config.uniqueCode)) {
                    conn.setRequestProperty("Unique-Code", config.uniqueCode);
                }
                String token = config.buildToken();
                if (!TextUtils.isEmpty(token)) {
                    conn.setRequestProperty("Access-Token", tokenHeaderValue(token));
                }
            }
            if (extraHeaders != null) {
                for (Map.Entry<String, String> e : extraHeaders.entrySet()) {
                    conn.setRequestProperty(e.getKey(), e.getValue());
                }
            }

            String payload = body;
            boolean encryptedBody = false;
            if (payload != null && encryptBody && config.useEncryption && canEncrypt()) {
                payload = encrypt(payload);
                encryptedBody = true;
            }
            if (payload != null) {
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type",
                        contentType != null ? contentType : (encryptedBody ? "text/plain" : DEFAULT_CT));
                conn.getOutputStream().write(payload.getBytes(StandardCharsets.UTF_8));
            }

            int status = conn.getResponseCode();
            InputStream stream = status >= 400 ? conn.getErrorStream() : conn.getInputStream();
            String raw = stream == null ? "" : readAll(stream);
            long cost = System.currentTimeMillis() - started;

            String code = null, msg = null, data = null;
            try {
                JSONObject obj = new JSONObject(raw);
                code = obj.optString("code", null);
                msg = obj.optString("msg", null);
                Object value = obj.opt("data");
                data = value == null ? null : String.valueOf(value);
                // 登录后的 data 是 AES 加密串，这里自动解开，调用方直接拿到明文。
                if (data != null && !data.isEmpty() && !data.startsWith("{") && !data.startsWith("[")
                        && !"null".equals(data) && canEncrypt()) {
                    try {
                        data = decrypt(data);
                    } catch (Exception ignored) {
                        // 不是密文就原样保留。
                    }
                }
            } catch (Exception ignored) {
                // 非 JSON 响应原样保留，交给诊断页显示。
            }
            ApiResult result = new ApiResult(status >= 200 && status < 400, status, code, msg, raw, data, urlString, cost);
            try { result.location = conn.getHeaderField("Location"); } catch (Exception ignored) { }
            // 会话失效（1000/0006）且本机存了续期凭据：静默重登一次后原样重试。
            // 重试只允许一次（allowRenewal=false 进递归），失败就按未登录原样返回。
            if (allowRenewal && sendToken && !suppressRenewal
                    && cn.ztu.campus.data.SessionRenewalPolicy.isSessionExpired(code)
                    && SessionRenewer.tryRenew(config)) {
                return request(method, path, body, query, extraHeaders, contentType,
                        encryptBody, sendToken, false);
            }
            return result;
        } catch (Exception exc) {
            return new ApiResult(false, -1, null, exc.getClass().getSimpleName() + ": " + exc.getMessage(),
                    null, null, urlString, System.currentTimeMillis() - started);
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    /**
     * 只取一次 302 跳转的 Location，不跟随。用于把 affairCentre 的 accessToken
     * 换成 ehall 的 Authorization 地址，再交给 WebView 打开。
     */
    public String resolveLocation(String fullUrl) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(fullUrl);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(TIMEOUT);
            conn.setReadTimeout(TIMEOUT);
            conn.setRequestProperty("User-Agent", UA);
            conn.setRequestProperty("AppType", "ydxy");
            int status = conn.getResponseCode();
            if (status >= 300 && status < 400) {
                return conn.getHeaderField("Location");
            }
            return null;
        } catch (Exception exc) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    /** Token 头：AES/ECB 后的 base64 原样发出（百分号编码会让服务端解密失败 → 0006）。 */
    private String tokenHeaderValue(String token) {
        if (!config.useEncryption || !canEncrypt()) return token;
        try {
            return encrypt(token);
        } catch (Exception ignored) {
            return token;
        }
    }

    public boolean canEncrypt() {
        return !TextUtils.isEmpty(config.aesKeyBase64) && decodeKey() != null;
    }

    private byte[] decodeKey() {
        try {
            byte[] key = Base64.getDecoder().decode(config.aesKeyBase64.trim());
            return key.length == 16 || key.length == 24 || key.length == 32 ? key : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    public String encrypt(String plain) throws Exception {
        byte[] key = decodeKey();
        if (key == null) throw new IllegalStateException("AES 密钥为空或长度不合法");
        Cipher cipher = Cipher.getInstance("AES/ECB/PKCS5Padding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"));
        return Base64.getEncoder().encodeToString(cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8)));
    }

    public String decrypt(String base64) throws Exception {
        byte[] key = decodeKey();
        if (key == null) throw new IllegalStateException("AES 密钥为空或长度不合法");
        Cipher cipher = Cipher.getInstance("AES/ECB/PKCS5Padding");
        cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"));
        return new String(cipher.doFinal(Base64.getDecoder().decode(base64.trim())), StandardCharsets.UTF_8);
    }

    static String percentEncode(String value) {
        StringBuilder sb = new StringBuilder();
        for (byte b : value.getBytes(StandardCharsets.UTF_8)) {
            int c = b & 0xFF;
            char ch = (char) c;
            if ((ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z') || (ch >= '0' && ch <= '9')
                    || ch == '-' || ch == '_' || ch == '.' || ch == '~') {
                sb.append(ch);
            } else {
                sb.append('%').append(String.format("%02X", c));
            }
        }
        return sb.toString();
    }

    static Map<String, String> headers(String... keyValues) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i + 1 < keyValues.length; i += 2) {
            map.put(keyValues[i], keyValues[i + 1]);
        }
        return map;
    }

    private static String readAll(InputStream in) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        in.close();
        return out.toString("UTF-8");
    }
}
