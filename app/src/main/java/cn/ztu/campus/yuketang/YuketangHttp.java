package cn.ztu.campus.yuketang;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.net.ssl.HttpsURLConnection;

/**
 * 雨课堂 HTTP 客户端。
 *
 * <p>只用 {@link HttpURLConnection}，不引三方库——与工程「离线可构建」的约束一致。
 *
 * <p><b>两个必须记住的服务端行为</b>（2026-12-09 实测）：
 * <ol>
 *   <li>{@code /api/v3/*} 鉴权失败也返回 <b>HTTP 200</b>，body 是
 *       {@code {"code":50000,"msg":"UNAUTHENTICATED"}}。判定成功只能看 body 的 code，
 *       不能用 HTTP 状态码。</li>
 *   <li>{@code /pc/web_login} 在无 cookie 时返回 <b>HTML 登录页</b>而不是 JSON。
 *       所以换 cookie 后必须显式校验是否真的拿到了 sessionid，否则会静默失败。</li>
 * </ol>
 */
public final class YuketangHttp {

    private static final int TIMEOUT_MS = 15000;

    /** 统一响应：HTTP 状态 + 解析后的 JSON（解析失败时 json 为 null）。 */
    public static final class Response {
        public final int status;
        public final String raw;
        public final JSONObject json;
        public final Map<String, List<String>> headers;

        Response(int status, String raw, JSONObject json, Map<String, List<String>> headers) {
            this.status = status;
            this.raw = raw;
            this.json = json;
            this.headers = headers;
        }

        public boolean isNetworkOk() {
            return status >= 200 && status < 400;
        }

        /** 雨课堂语义上的成功：body code == 0。 */
        public boolean isBusinessOk() {
            return json != null && json.optInt("code", -1) == YuketangProtocol.CODE_OK;
        }

        /** 网页端接口（/v2/api/web/*）的成功判定：成功字段是 errcode==0（App 端才是 code==0），两种都认。 */
        public boolean isWebBusinessOk() {
            if (json == null) return false;
            if (json.has("errcode")) return json.optInt("errcode", -1) == YuketangProtocol.CODE_OK;
            return json.optInt("code", -1) == YuketangProtocol.CODE_OK;
        }

        public boolean isUnauthenticated() {
            return json != null && json.optInt("code", 0) == YuketangProtocol.CODE_UNAUTHENTICATED;
        }

        public String message() {
            if (json != null) {
                String msg = json.optString("msg", "");
                if (msg.isEmpty()) msg = json.optString("errmsg", "");
                if (!msg.isEmpty() && !"null".equals(msg)) return msg;
            }
            if (!isNetworkOk()) return "HTTP " + status;
            return "";
        }

        /** data 字段：可能是对象、数组或字符串，统一取已解出来的 JSON。 */
        public JSONObject dataObject() {
            return json == null ? null : json.optJSONObject("data");
        }

        /** data 的直接字符串形态（便于透传给 UI）。 */
        public String dataText() {
            if (json == null || json.isNull("data")) return "";
            Object value = json.opt("data");
            return value == null ? "" : String.valueOf(value);
        }
    }

    private final String domain;
    private final CookieJar jar = new CookieJar();

    public YuketangHttp(String domain) {
        this.domain = domain;
    }

    public String domain() {
        return domain;
    }

    public CookieJar cookies() {
        return jar;
    }

    public void restoreCookies(String raw) {
        jar.load(raw);
    }

    public String cookieHeader() {
        return jar.header();
    }

    /** 带 Authorization 的业务 GET。 */
    public Response get(String path, String authorization) {
        return request("GET", path, null, authorization, null);
    }

    /**
     * 网页端接口 GET（/v2/api/web/*、/mooc-api/*、/c27/*）。
     *
     * <p>比 {@link #get} 多带三个网页端请求头：{@code xtbz: ykt}（/mooc-api 与 /c27
     * 缺了直接报 40000「XTBZ IS REQUIRED」）、从 csrftoken cookie 取值的
     * {@code x-csrftoken}、以及指向网页版首页的 Referer。
     * 依据：yuketang-ddl-helper 的 API_RESEARCH 与 ScriptCat 长江雨课堂抓取助手。
     */
    public Response getWeb(String path) {
        return request("GET", path, null, null, null, false, "", TIMEOUT_MS, true);
    }

    /** 带 Authorization 的业务 POST。 */
    public Response post(String path, JSONObject body, String authorization) {
        return request("POST", path, body == null ? null : body.toString(), authorization, null);
    }

    /** 雨课堂 App 登录接口使用独立请求头；deviceId 仅作为本次登录的设备标识。 */
    public Response getApp(String path, String deviceId) {
        return appRequest("GET", path, null, deviceId, TIMEOUT_MS);
    }

    public Response postApp(String path, JSONObject body, String deviceId) {
        return postApp(path, body, deviceId, TIMEOUT_MS);
    }

    public Response postApp(String path, JSONObject body, String deviceId, int readTimeoutMs) {
        return appRequest("POST", path, body == null ? null : body.toString(),
                deviceId, readTimeoutMs);
    }

    private Response appRequest(String method, String path, String body,
                                String deviceId, int readTimeoutMs) {
        return request(method, path, body, null, null, true, deviceId, readTimeoutMs);
    }

    /**
     * 底层请求。
     *
     * @param path          以 / 开头的路径
     * @param authorization 可空；有值时作为 Bearer
     * @param referer       可空；雨课堂部分接口校验来源页
     */
    public Response request(String method, String path, String body,
                            String authorization, String referer) {
        return request(method, path, body, authorization, referer,
                false, "", TIMEOUT_MS);
    }

    private Response request(String method, String path, String body,
                             String authorization, String referer, boolean appHeaders,
                             String deviceId, int readTimeoutMs) {
        return request(method, path, body, authorization, referer,
                appHeaders, deviceId, readTimeoutMs, false);
    }

    private Response request(String method, String path, String body,
                             String authorization, String referer, boolean appHeaders,
                             String deviceId, int readTimeoutMs, boolean webHeaders) {
        String urlString = "https://" + domain + (path.startsWith("/") ? path : "/" + path);
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(urlString).openConnection();
            if (conn instanceof HttpsURLConnection) {
                ((HttpsURLConnection) conn).setSSLSocketFactory(
                        (javax.net.ssl.SSLSocketFactory) javax.net.ssl.SSLSocketFactory.getDefault());
            }
            conn.setRequestMethod(method);
            conn.setConnectTimeout(TIMEOUT_MS);
            conn.setReadTimeout(readTimeoutMs);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", YuketangProtocol.UA);
            conn.setRequestProperty("Accept", "application/json, text/plain, */*");
            conn.setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9");
            if (appHeaders) {
                // 与雨课堂 Android 客户端一致。旧网页密码接口不能替代这条协议。
                conn.setRequestProperty("User-Agent", "Android");
                conn.setRequestProperty("Accept", "application/json");
                conn.setRequestProperty("brand", "google Pixel 9 Pro");
                conn.setRequestProperty("uuid", deviceId == null ? "" : deviceId);
                conn.setRequestProperty("buildnumber", "1610");
                conn.setRequestProperty("xtua", "client=app&tag=1.3.3&platform=Android");
                conn.setRequestProperty("systemversion", "16");
                conn.setRequestProperty("incremental", "14624737");
                conn.setRequestProperty("isphysicaldevice", "true");
                conn.setRequestProperty("xtbz", "ykt");
                conn.setRequestProperty("x-client", "app");
            }
            if (webHeaders) {
                // 网页端接口的固定请求头（见 getWeb 注释）。
                conn.setRequestProperty("xtbz", "ykt");
                String csrfGet = jar.csrfToken();
                if (!csrfGet.isEmpty()) conn.setRequestProperty("x-csrftoken", csrfGet);
                conn.setRequestProperty("Referer", "https://" + domain + "/v2/web/index");
            }

            String cookie = jar.header();
            if (!cookie.isEmpty()) conn.setRequestProperty("Cookie", cookie);
            if (authorization != null && !authorization.isEmpty()) {
                conn.setRequestProperty("Authorization", authorization);
            }
            if (referer != null && !referer.isEmpty()) {
                conn.setRequestProperty("Referer", referer);
            }

            if (body != null) {
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                String csrf = jar.csrfToken();
                if (!csrf.isEmpty()) conn.setRequestProperty("x-csrftoken", csrf);
                try (OutputStream out = conn.getOutputStream()) {
                    out.write(body.getBytes(StandardCharsets.UTF_8));
                }
            }

            int status = conn.getResponseCode();
            captureCookies(conn);
            InputStream stream = status >= 400 ? conn.getErrorStream() : conn.getInputStream();
            String raw = stream == null ? "" : readAll(stream);
            JSONObject json = parse(raw);
            return new Response(status, raw, json, conn.getHeaderFields());
        } catch (Exception exc) {
            // 网络异常不抛出：调用方按 null json + 非 2xx 处理，UI 显示失败态
            return new Response(-1, "", null, new LinkedHashMap<>());
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    /**
     * 从响应头收集 Set-Cookie。
     *
     * <p>注意 {@code getHeaderFields()} 的 key 大小写不固定，且同名头会合并成 List，
     * 不能只取第一个。
     */
    private void captureCookies(HttpURLConnection conn) {
        Map<String, List<String>> fields = conn.getHeaderFields();
        if (fields == null) return;
        for (Map.Entry<String, List<String>> entry : fields.entrySet()) {
            String key = entry.getKey();
            if (key == null || !"set-cookie".equalsIgnoreCase(key)) continue;
            List<String> values = entry.getValue();
            if (values == null) continue;
            for (String value : values) {
                jar.applySetCookie(value);
            }
        }
    }

    private static JSONObject parse(String raw) {
        if (raw == null) return null;
        String text = raw.trim();
        if (text.isEmpty() || !text.startsWith("{")) return null;
        try {
            return new JSONObject(text);
        } catch (Exception exc) {
            return null;
        }
    }

    private static String readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int read;
        while ((read = in.read(buffer)) > 0) {
            out.write(buffer, 0, read);
        }
        return out.toString("UTF-8");
    }
}
