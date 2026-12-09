package cn.ztu.campus.yuketang;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;

import cn.ztu.campus.data.SecurePrefs;
import cn.ztu.campus.security.SecureStrings;

/**
 * 雨课堂会话：登录态 + 全部业务接口。
 *
 * <p><b>域名</b>：昭通学院用的是<b>长江雨课堂分中心</b>（{@code changjiang.yuketang.cn}）。
 * 依据：学校 2026-05 的单一来源采购公示写明「仅北京慕华信息科技有限公司可满足」，
 * 教务处网络教学质量报告写明「启动了长江雨课堂分中心」。
 *
 * <p><b>登录只能扫码</b>：雨课堂没有可用的账号密码接口（旧版
 * {@code /pc/login/verify_pwd_login/} 在长江租户返回 HTML），也没有接受学校 CAS ticket 的入口。
 * 所以登录链路固定为：WebSocket 申请二维码 → 用户微信扫码 → 同连接推回 UserID+Auth →
 * {@code POST /pc/web_login} 换 cookie。
 *
 * <p><b>cookie 有效期约 2 天</b>，过期后必须重新扫码。所有业务调用前应先
 * {@link #checkCookie()}，失败时引导重新登录而不是让页面显示空数据。
 */
public final class YuketangSession {

    private static final String PREFS = "yuketang_session";
    private static final String K_COOKIE = "cookie";
    private static final String K_DOMAIN = "domain";
    private static final String K_USER = "userName";
    private static final String K_SAVED_AT = "savedAt";

    private final Context context;
    private final SecurePrefs prefs;
    private final YuketangHttp http;

    private String userName = "";
    private long savedAt;

    public YuketangSession(Context context) {
        this.context = context.getApplicationContext();
        this.prefs = new SecurePrefs(this.context, PREFS);
        SharedPreferences raw = prefs.raw();
        String domain = raw.getString(K_DOMAIN, "");
        if (domain == null || domain.isEmpty()) domain = domain();
        this.http = new YuketangHttp(domain);
        this.http.restoreCookies(prefs.getSecret(K_COOKIE, ""));
        this.userName = raw.getString(K_USER, "");
        this.savedAt = raw.getLong(K_SAVED_AT, 0);
    }

    /** 长江雨课堂租户域名。常量走 SecureStrings，避免明文主机名进 strings。 */
    public static String domain() {
        return SecureStrings.s(59);
    }

    /** 备用：通用雨课堂域名，部分学校没开分中心时用。 */
    public static String domainGeneric() {
        return SecureStrings.s(60);
    }

    public YuketangHttp http() {
        return http;
    }

    public String userName() {
        return userName;
    }

    public long savedAt() {
        return savedAt;
    }

    /** 本地是否有 cookie（不代表仍有效，需 {@link #checkCookie()} 确认）。 */
    public boolean hasCookie() {
        return !TextUtils.isEmpty(http.cookieHeader());
    }

    public void save() {
        SharedPreferences.Editor editor = prefs.raw().edit();
        editor.putString(K_DOMAIN, http.domain());
        editor.putString(K_USER, userName == null ? "" : userName);
        editor.putLong(K_SAVED_AT, System.currentTimeMillis());
        prefs.putSecret(editor, K_COOKIE, http.cookieHeader());
        editor.apply();
        savedAt = System.currentTimeMillis();
    }

    public void clear() {
        http.cookies().clear();
        userName = "";
        savedAt = 0;
        SharedPreferences.Editor editor = prefs.raw().edit();
        editor.remove(K_USER).remove(K_SAVED_AT);
        prefs.putSecret(editor, K_COOKIE, "");
        editor.apply();
    }

    // ==================================================================
    // 登录
    // ==================================================================

    /**
     * 申请登录二维码。返回 {@link QrTicket}，其中 {@code ticket} 是图片直链，
     * 直接交给 UI 加载即可（微信的 showqrcode 接口）。
     *
     * <p>二维码 {@code expire_seconds} 秒后失效，失效后要重新申请。
     */
    public QrTicket requestQrCode() {
        final QrTicket result = new QrTicket();
        final Object lock = new Object();
        final boolean[] done = {false};
        // 匿名 Listener 需要引用 socket 才能发 hello，而 socket 又要用 Listener 构造，
        // 用一元数组打破这个先后依赖。
        final MiniWebSocket[] holder = new MiniWebSocket[1];

        URI uri = URI.create("wss://" + http.domain() + SecureStrings.s(61));
        final MiniWebSocket socket = new MiniWebSocket(uri, new MiniWebSocket.Listener() {
            @Override
            public void onOpen() {
                JSONObject hello = new JSONObject();
                try {
                    hello.put("op", "requestlogin");
                    hello.put("role", "web");
                    hello.put("version", 1.4);
                    hello.put("type", "qrcode");
                    hello.put("from", "web");
                } catch (Exception ignored) {
                    return;
                }
                try {
                    MiniWebSocket ws = holder[0];
                    if (ws == null) throw new IllegalStateException("socket 未就绪");
                    ws.sendText(hello.toString());
                } catch (Exception exc) {
                    result.error = "发送登录请求失败";
                    signal(lock, done);
                }
            }

            @Override
            public void onMessage(String text) {
                try {
                    JSONObject msg = new JSONObject(text);
                    if (msg.has("ticket")) {
                        result.ticket = msg.optString("ticket", "");
                        result.qrcode = msg.optString("qrcode", "");
                        result.loginId = msg.optString("loginid", "");
                        result.expireSeconds = msg.optInt("expire_seconds",
                                YuketangProtocol.QR_EXPIRE_SECONDS);
                        result.ok = !result.ticket.isEmpty();
                        if (!result.ok) result.error = "服务端未返回二维码";
                    } else {
                        result.error = "二维码响应格式异常";
                    }
                } catch (Exception exc) {
                    result.error = "二维码响应解析失败";
                }
                signal(lock, done);
            }

            @Override
            public void onClosed(int code, String reason) {
                if (!result.ok && result.error == null) {
                    result.error = "连接已关闭" + (reason == null || reason.isEmpty() ? "" : "：" + reason);
                }
                signal(lock, done);
            }
        });

        holder[0] = socket;
        try {
            socket.connect();
            synchronized (lock) {
                if (!done[0]) lock.wait(12000);
            }
        } catch (Exception exc) {
            result.error = "连接失败：" + exc.getClass().getSimpleName();
        } finally {
            socket.close();
        }

        if (!result.ok && result.error == null) result.error = "获取二维码超时";
        return result;
    }

    private static void signal(Object lock, boolean[] done) {
        synchronized (lock) {
            if (done[0]) return;
            done[0] = true;
            lock.notifyAll();
        }
    }

    /**
     * 用 {@code /pc/web_login} 换取 cookie。
     *
     * <p><b>必须校验</b>：该接口失败时返回 HTML 而不是 JSON，
     * 只看 HTTP 状态码会误判成功。
     */
    public boolean completeLogin(String userId, String auth) {
        JSONObject body = new JSONObject();
        try {
            body.put("UserID", userId);
            body.put("Auth", auth);
        } catch (Exception exc) {
            return false;
        }
        YuketangHttp.Response response = http.post(SecureStrings.s(67), body, null);
        if (!response.isNetworkOk()) return false;
        // 核心校验：真的拿到 sessionid 才算成功
        if (TextUtils.isEmpty(http.cookies().get("sessionid"))) return false;
        fetchUserName();
        save();
        return true;
    }

    /** 拉当前用户名；同时可作为 cookie 有效性的二次确认。 */
    public boolean fetchUserName() {
        YuketangHttp.Response response = http.get(SecureStrings.s(68), null);
        JSONObject data = response.dataObject();
        if (data != null) {
            String name = data.optString("name", "");
            if (!name.isEmpty() && !"null".equals(name)) {
                userName = name;
                return true;
            }
        }
        JSONArray array = response.json == null ? null : response.json.optJSONArray("data");
        if (array != null && array.length() > 0) {
            JSONObject first = array.optJSONObject(0);
            if (first != null) {
                String name = first.optString("name", "");
                if (!name.isEmpty() && !"null".equals(name)) {
                    userName = name;
                    return true;
                }
            }
        }
        return false;
    }

    /** cookie 是否仍有效。依据 {@code /api/v3/user/basic-info} 的 code。 */
    public boolean checkCookie() {
        if (!hasCookie()) return false;
        YuketangHttp.Response response = http.get(SecureStrings.s(66), null);
        return response.isBusinessOk();
    }

    // ==================================================================
    // 课堂
    // ==================================================================

    /** 正在进行的课堂列表。失败返回空列表（UI 显示空态，不显示 0 条）。 */
    public List<YklLesson> onLesson() {
        List<YklLesson> lessons = new ArrayList<>();
        YuketangHttp.Response response = http.get(SecureStrings.s(63), null);
        JSONObject data = response.dataObject();
        if (data == null) return lessons;
        JSONArray array = data.optJSONArray("onLessonClassrooms");
        if (array == null) return lessons;
        for (int i = 0; i < array.length(); i++) {
            YklLesson lesson = YklLesson.fromJson(array.optJSONObject(i));
            if (lesson != null) lessons.add(lesson);
        }
        return lessons;
    }

    /**
     * 签到。
     *
     * @param source 见 {@link YuketangProtocol} 的 SOURCE_*；
     *               用 {@link YuketangProtocol#SOURCE_QRCODE} 等价于扫码签到
     * @return 成功时 lesson 里已补齐 token 三件套
     */
    public CheckinResult checkin(YklLesson lesson, int source) {
        CheckinResult result = new CheckinResult();
        if (lesson == null) {
            result.message = "课堂信息为空";
            return result;
        }
        JSONObject body = new JSONObject();
        try {
            body.put("source", source);
            body.put("lessonId", String.valueOf(lesson.lessonId));
            body.put("joinIfNotIn", true);
        } catch (Exception exc) {
            result.message = "构造签到请求失败";
            return result;
        }

        YuketangHttp.Response response = http.post(SecureStrings.s(62), body,
                "https://" + http.domain() + "/lesson/fullscreen/v3/" + lesson.lessonId + "?source=5");

        result.status = response.status;
        String setAuth = firstHeader(response, "Set-Auth");
        if (setAuth != null && !setAuth.isEmpty()) {
            lesson.authorization = "Bearer " + setAuth;
        }

        JSONObject data = response.dataObject();
        if (data != null) {
            lesson.lessonToken = data.optString("lessonToken", "");
            lesson.identityId = data.optString("identityId", "");
        }
        result.ok = response.isBusinessOk() && !lesson.lessonToken.isEmpty();
        result.message = response.message();
        if (!result.ok && result.message.isEmpty()) {
            result.message = response.isUnauthenticated() ? "登录已失效，请重新扫码" : "签到失败";
        }
        return result;
    }

    /** 签到结果。 */
    public static final class CheckinResult {
        public boolean ok;
        public int status;
        public String message = "";
    }

    /**
     * 拉课件。包含所有页与所有题目。
     *
     * @param presentationId 课件 id（来自 WebSocket 的 pres 字段）
     */
    public YklPresentation fetchPresentation(String presentationId, long lessonId,
                                             String authorization) {
        YklPresentation result = new YklPresentation();
        result.presentationId = presentationId == null ? "" : presentationId;
        if (presentationId == null || presentationId.isEmpty()) return result;

        String path = SecureStrings.s(64) + "?presentation_id=" + presentationId;
        YuketangHttp.Response response = http.get(path, authorization);
        JSONObject data = response.dataObject();
        if (data == null) return result;
        JSONArray slides = data.optJSONArray("slides");
        if (slides == null) return result;

        for (int i = 0; i < slides.length(); i++) {
            JSONObject slide = slides.optJSONObject(i);
            if (slide == null) continue;
            YklPresentation.Slide parsed = new YklPresentation.Slide();
            parsed.id = slide.optString("id", "");
            parsed.pageIndex = slide.optInt("index", i + 1);
            parsed.cover = YklLesson.optText(slide, "cover");
            JSONObject problem = slide.optJSONObject("problem");
            if (problem != null) {
                YklProblem item = YklProblem.fromSlide(problem, slide, parsed.pageIndex);
                if (item != null) {
                    parsed.problem = item;
                    result.problems.add(item);
                }
            }
            result.slides.add(parsed);
        }
        return result;
    }

    /**
     * 提交随堂题答案。
     *
     * <p>载荷要点：{@code dt} 是毫秒时间戳且要减一个随机偏移（防同秒重复提交被判重）；
     * 主观题的 {@code result} 是对象而不是数组。
     */
    public boolean answerProblem(long lessonId, YklProblem problem, List<String> keys,
                                 String subjective, String authorization) {
        if (problem == null) return false;
        JSONObject body = new JSONObject();
        try {
            body.put("dt", System.currentTimeMillis() - (long) (Math.random() * 1000));
            body.put("problemId", problem.problemId);
            body.put("problemType", problem.problemType);
            if (problem.problemType == YuketangProtocol.TYPE_SUBJECTIVE) {
                JSONObject content = new JSONObject();
                content.put("content", subjective == null ? "" : subjective);
                JSONArray pics = new JSONArray();
                JSONObject blank = new JSONObject();
                blank.put("pic", "");
                blank.put("thumb", "");
                pics.put(blank);
                content.put("pics", pics);
                body.put("result", content);
            } else {
                JSONArray array = new JSONArray();
                if (keys != null) {
                    for (String key : keys) array.put(key);
                }
                body.put("result", array);
            }
        } catch (Exception exc) {
            return false;
        }
        YuketangHttp.Response response = http.post(SecureStrings.s(65), body, authorization);
        String msg = response.message();
        return "OK".equalsIgnoreCase(msg) || response.isBusinessOk();
    }

    private static String firstHeader(YuketangHttp.Response response, String name) {
        if (response == null || response.headers == null) return null;
        for (java.util.Map.Entry<String, List<String>> entry : response.headers.entrySet()) {
            if (entry.getKey() != null && entry.getKey().equalsIgnoreCase(name)) {
                List<String> values = entry.getValue();
                if (values != null && !values.isEmpty()) return values.get(values.size() - 1);
            }
        }
        return null;
    }
}
