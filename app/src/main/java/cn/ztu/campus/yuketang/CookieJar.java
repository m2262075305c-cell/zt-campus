package cn.ztu.campus.yuketang;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 雨课堂侧的 Cookie 容器。
 *
 * <p>雨课堂独立于学校统一身份认证，支持扫码、短信验证码和账号密码登录，登录态是一组 cookie
 * （关键项 {@code sessionid}、{@code csrftoken}），有效期约 2 天。
 *
 * <p>持久化格式沿用「{@code k=v; k=v}」单行字符串，便于塞进 SecurePrefs 加密存盘。
 */
public final class CookieJar {
    private final Map<String, String> cookies = new LinkedHashMap<>();

    public synchronized void put(String name, String value) {
        if (name == null || name.isEmpty()) return;
        cookies.put(name, value == null ? "" : value);
    }

    public synchronized String get(String name) {
        return cookies.get(name);
    }

    public synchronized String csrfToken() {
        String token = cookies.get("csrftoken");
        return token == null ? "" : token;
    }

    public synchronized boolean isEmpty() {
        return cookies.isEmpty();
    }

    /** 组装成请求头用的单行 Cookie。 */
    public synchronized String header() {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> entry : cookies.entrySet()) {
            if (sb.length() > 0) sb.append("; ");
            sb.append(entry.getKey()).append('=').append(entry.getValue());
        }
        return sb.toString();
    }

    /** 解析响应头里的单条 Set-Cookie（已剥离属性）。 */
    public synchronized void applySetCookie(String setCookieValue) {
        if (setCookieValue == null || setCookieValue.isEmpty()) return;
        int semicolon = setCookieValue.indexOf(';');
        String pair = semicolon >= 0 ? setCookieValue.substring(0, semicolon) : setCookieValue;
        int equals = pair.indexOf('=');
        if (equals <= 0) return;
        String name = pair.substring(0, equals).trim();
        String value = pair.substring(equals + 1).trim();
        // 服务端用空值 + 过期时间删 cookie，这里同步删除
        if (value.isEmpty()) {
            cookies.remove(name);
        } else {
            cookies.put(name, value);
        }
    }

    /** 从保存的单行字符串恢复。 */
    public synchronized void load(String raw) {
        cookies.clear();
        if (raw == null || raw.trim().isEmpty()) return;
        for (String part : raw.split(";")) {
            String piece = part.trim();
            if (piece.isEmpty()) continue;
            int equals = piece.indexOf('=');
            if (equals <= 0) continue;
            cookies.put(piece.substring(0, equals).trim(), piece.substring(equals + 1).trim());
        }
    }

    public synchronized List<String> names() {
        return new ArrayList<>(cookies.keySet());
    }

    public synchronized void clear() {
        cookies.clear();
    }
}
