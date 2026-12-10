package cn.ztu.campus.electric;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 电费接口客户端。
 *
 * <p>只用 {@link HttpURLConnection}，与本工程不引三方库的约定一致。
 *
 * <p><b>两个必须记住的服务端行为</b>（2026-12-09 实测）：
 * <ol>
 *   <li>业务失败<b>也返回 HTTP 200</b>，要看 body 里的 {@code messageCode}。
 *       无 token 调业务接口返回 {@code {"messageCode":103,"errorMessage":"登录凭证已过期"}}。</li>
 *   <li>鉴权头是 {@code authorization: <token>}，<b>不带 Bearer 前缀</b>——
 *       这点和雨课堂不同，写错了会一直 103。</li>
 * </ol>
 *
 * <p>所有请求体都要包一层 {@code {"messageContent": {...}}}。
 */
public final class ElectricHttp {

    private static final int TIMEOUT_MS = 15000;

    /** 统一响应。 */
    public static final class Response {
        public final int httpStatus;
        public final int messageCode;
        public final String errorMessage;
        public final JSONObject content;
        public final String raw;

        Response(int httpStatus, int messageCode, String errorMessage,
                 JSONObject content, String raw) {
            this.httpStatus = httpStatus;
            this.messageCode = messageCode;
            this.errorMessage = errorMessage == null ? "" : errorMessage;
            this.content = content;
            this.raw = raw;
        }

        public boolean isOk() {
            return messageCode == ElectricProtocol.CODE_OK;
        }

        /** 凭证不可用（102 无效 / 103 过期 / 401 未授权）。UI 要清 token 并引导重新授权。 */
        public boolean isTokenExpired() {
            return ElectricProtocol.isAuthFailure(messageCode);
        }

        /** 失败原因：优先服务端文案，其次通用文案。 */
        public String message() {
            if (isOk()) return "";
            if (!errorMessage.isEmpty()) return errorMessage;
            String hint = ElectricProtocol.codeHint(messageCode);
            return hint.isEmpty() ? ("请求失败（" + messageCode + "）") : hint;
        }

        static Response failure(String message) {
            return new Response(-1, -1, message, null, "");
        }
    }

    private final String token;

    public ElectricHttp(String token) {
        this.token = token == null ? "" : token.trim();
    }

    public boolean hasToken() {
        return !token.isEmpty();
    }

    /**
     * POST 一个业务接口。
     *
     * @param path         以 / 开头的路径，如 {@code /terminal/electric/...}
     * @param messageContent 业务参数，会包进 messageContent；传 null 表示空对象
     */
    public Response post(String path, JSONObject messageContent) {
        if (!hasToken()) return Response.failure("尚未授权钉钉，请先登录");

        JSONObject body = new JSONObject();
        try {
            body.put(ElectricProtocol.WRAP_KEY,
                    messageContent == null ? new JSONObject() : messageContent);
        } catch (Exception exc) {
            return Response.failure("构造请求失败");
        }

        String urlString = ElectricProtocol.API_BASE + path;
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(urlString).openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(TIMEOUT_MS);
            conn.setReadTimeout(TIMEOUT_MS);
            conn.setDoOutput(true);
            conn.setRequestProperty("User-Agent", ElectricProtocol.UA);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            conn.setRequestProperty("Accept", "application/json, text/plain, */*");
            // 注意：不带 Bearer 前缀
            conn.setRequestProperty("authorization", token);

            try (OutputStream out = conn.getOutputStream()) {
                out.write(body.toString().getBytes(StandardCharsets.UTF_8));
            }

            int status = conn.getResponseCode();
            InputStream stream = status >= 400 ? conn.getErrorStream() : conn.getInputStream();
            String raw = stream == null ? "" : readAll(stream);
            return parse(status, raw);
        } catch (Exception exc) {
            return Response.failure(exc.getClass().getSimpleName() + "：" + exc.getMessage());
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    /**
     * POST 一个<b>不需要登录态</b>的接口（免登链里的 {@code /ding/*}）。
     *
     * <p>与 {@link #post} 的唯一区别：不要求本地有 token，也不发 authorization 头。
     * 带上一个空 token 头会被服务端判成 102，反而看不清真实错误。
     */
    public Response postPublic(String path, JSONObject messageContent) {
        JSONObject body = new JSONObject();
        try {
            body.put(ElectricProtocol.WRAP_KEY,
                    messageContent == null ? new JSONObject() : messageContent);
        } catch (Exception exc) {
            return Response.failure("构造请求失败");
        }

        String urlString = ElectricProtocol.API_BASE + path;
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(urlString).openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(TIMEOUT_MS);
            conn.setReadTimeout(TIMEOUT_MS);
            conn.setDoOutput(true);
            conn.setRequestProperty("User-Agent", ElectricProtocol.UA);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            conn.setRequestProperty("Accept", "application/json, text/plain, */*");

            try (OutputStream out = conn.getOutputStream()) {
                out.write(body.toString().getBytes(StandardCharsets.UTF_8));
            }

            int status = conn.getResponseCode();
            InputStream stream = status >= 400 ? conn.getErrorStream() : conn.getInputStream();
            String raw = stream == null ? "" : readAll(stream);
            return parse(status, raw);
        } catch (Exception exc) {
            return Response.failure(exc.getClass().getSimpleName() + "：" + exc.getMessage());
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static Response parse(int status, String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return Response.failure("服务端返回空响应（HTTP " + status + "）");
        }
        try {
            JSONObject o = new JSONObject(raw);
            int code = o.optInt("messageCode", -1);
            String err = o.optString("errorMessage", "");
            JSONObject content = o.optJSONObject("messageContent");
            return new Response(status, code, err, content, raw);
        } catch (Exception exc) {
            // 返回 HTML 说明打到了错误路径（前缀拼错时会这样）
            String preview = raw.length() > 80 ? raw.substring(0, 80) : raw;
            return Response.failure("响应不是 JSON（HTTP " + status + "）：" + preview);
        }
    }

    private static String readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int read;
        while ((read = in.read(buffer)) > 0) out.write(buffer, 0, read);
        return out.toString("UTF-8");
    }

    /** 便捷方法：构造 messageContent。 */
    public static JSONObject content(String... keyValues) {
        JSONObject o = new JSONObject();
        for (int i = 0; i + 1 < keyValues.length; i += 2) {
            try {
                o.put(keyValues[i], keyValues[i + 1]);
            } catch (Exception ignored) {
            }
        }
        return o;
    }

    static Map<String, String> emptyMap() {
        return new LinkedHashMap<>();
    }
}
