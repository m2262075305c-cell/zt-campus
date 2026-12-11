package cn.ztu.campus.yuketang;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import cn.ztu.campus.data.SecurePrefs;
import cn.ztu.campus.security.SecureStrings;

/**
 * 雨课堂会话：登录态 + 全部业务接口。
 *
 * <p><b>域名</b>：昭通学院用的是<b>长江雨课堂分中心</b>（{@code changjiang.yuketang.cn}）。
 * 依据：学校 2026-05 的单一来源采购公示写明「仅北京慕华信息科技有限公司可满足」，
 * 教务处网络教学质量报告写明「启动了长江雨课堂分中心」。
 *
 * <p><b>三种登录</b>：微信扫码、手机验证码、手机号/邮箱密码。后两种走雨课堂
 * Android App 的 {@code /api/v3/user/login/app}，不是旧版网页密码接口；发送验证码和
 * 密码登录前必须由用户完成腾讯安全验证。学校 CAS 与雨课堂仍是两套独立账号体系。
 *
 * <p><b>cookie 有效期约 2 天</b>，过期后必须重新登录。所有业务调用前应先
 * {@link #checkCookie()}，失败时引导重新登录而不是让页面显示空数据。
 */
public final class YuketangSession {

    private static final String PREFS = "yuketang_session";
    private static final String K_COOKIE = "cookie";
    private static final String K_DOMAIN = "domain";
    private static final String K_USER = "userName";
    private static final String K_SAVED_AT = "savedAt";
    private static final String K_DEVICE_ID = "deviceId";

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

    /** 申请 App 登录二维码。图片直链与长轮询 token 均由雨课堂返回。 */
    public QrTicket requestQrCode() {
        QrTicket result = new QrTicket();
        YuketangHttp.Response response = http.getApp(SecureStrings.s(81), deviceId());
        JSONObject data = response.dataObject();
        if (response.isBusinessOk() && data != null) {
            result.ticket = data.optString("qrImage", "");
            result.qrcode = data.optString("qrContent", "");
            result.token = data.optString("token", "");
            result.ok = !result.ticket.isEmpty() && !result.token.isEmpty();
            if (!result.ok) result.error = "服务端未返回完整二维码信息";
        } else {
            result.error = responseMessage(response, "获取二维码失败");
        }
        return result;
    }

    /** 等待用户扫码确认；该接口通常约 30 秒后返回，超时可用同一 token 再试。 */
    public AuthResult waitForQrLogin(String token) {
        JSONObject body = new JSONObject();
        try {
            body.put("token", token == null ? "" : token);
        } catch (Exception exc) {
            return failed("构造扫码登录请求失败");
        }
        YuketangHttp.Response response = http.postApp(SecureStrings.s(82), body,
                deviceId(), 35000);
        return finishLogin(response);
    }

    /** 发送短信验证码。ticket/rand 是用户刚刚完成腾讯安全验证的凭证。 */
    public AuthResult sendSmsCode(String phone, String ticket, String rand) {
        JSONObject body = new JSONObject();
        try {
            body.put("phoneNumber", phone == null ? "" : phone.trim());
            body.put("email", "");
            body.put("ticket", ticket == null ? "" : ticket);
            body.put("rand", rand == null ? "" : rand);
        } catch (Exception exc) {
            return failed("构造验证码请求失败");
        }
        return authResult(http.postApp(SecureStrings.s(83), body, deviceId()));
    }

    public AuthResult loginWithSms(String phone, String code, String ticket, String rand) {
        JSONObject body = new JSONObject();
        try {
            body.put("phoneNumber", phone == null ? "" : phone.trim());
            body.put("email", "");
            body.put("code", code == null ? "" : code.trim());
        } catch (Exception exc) {
            return failed("构造验证码校验请求失败");
        }
        AuthResult verified = authResult(http.postApp(SecureStrings.s(84), body, deviceId()));
        if (!verified.ok) {
            if (verified.message.isEmpty()) verified.message = "验证码校验失败";
            return verified;
        }
        return loginApp(3, phone, code, ticket, rand);
    }

    public AuthResult loginWithPassword(String account, String password,
                                        String ticket, String rand) {
        return loginApp(YuketangLoginPolicy.passwordLoginType(account),
                account, password, ticket, rand);
    }

    private AuthResult loginApp(int type, String account, String secret,
                                String ticket, String rand) {
        JSONObject body = new JSONObject();
        try {
            String user = account == null ? "" : account.trim();
            body.put("type", type);
            body.put("phoneNumber", type == 2 ? "" : user);
            body.put("password", type == 3 ? "" : (secret == null ? "" : secret));
            body.put("email", type == 2 ? user : "");
            body.put("code", type == 3 ? (secret == null ? "" : secret.trim()) : "");
            body.put("pushDeviceId", deviceId());
            body.put("ticket", ticket == null ? "" : ticket);
            body.put("rand", rand == null ? "" : rand);
        } catch (Exception exc) {
            return failed("构造登录请求失败");
        }
        return finishLogin(http.postApp(SecureStrings.s(85), body, deviceId()));
    }

    private AuthResult finishLogin(YuketangHttp.Response response) {
        AuthResult result = authResult(response);
        if (!result.ok) return result;
        if (TextUtils.isEmpty(http.cookies().get("sessionid"))) {
            result.ok = false;
            result.message = "登录已验证，但服务端未建立会话，请重试";
            return result;
        }
        fetchUserName();
        save();
        result.message = "";
        return result;
    }

    private static AuthResult authResult(YuketangHttp.Response response) {
        AuthResult result = new AuthResult();
        result.status = response.status;
        result.code = response.json == null ? -1 : response.json.optInt("code", -1);
        result.ok = response.isBusinessOk();
        if (!result.ok) result.message = responseMessage(response, "操作失败");
        return result;
    }

    private static AuthResult failed(String message) {
        AuthResult result = new AuthResult();
        result.message = message;
        return result;
    }

    private static String responseMessage(YuketangHttp.Response response, String fallback) {
        if (response == null) return fallback;
        String message = response.message();
        if (!message.isEmpty()) return message;
        if (response.status < 0) return "网络连接失败，请检查网络后重试";
        if (response.status >= 400) return "服务暂时不可用（HTTP " + response.status + "）";
        return fallback;
    }

    private String deviceId() {
        SharedPreferences raw = prefs.raw();
        String value = raw.getString(K_DEVICE_ID, "");
        if (value != null && value.matches("^[0-9a-f]{32}$")) return value;
        value = UUID.randomUUID().toString().replace("-", "");
        raw.edit().putString(K_DEVICE_ID, value).apply();
        return value;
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
        JSONObject appData = response.dataObject();
        JSONObject profile = appData == null ? null : appData.optJSONObject("user_profile");
        if (profile == null) {
            response = http.getApp(SecureStrings.s(86), deviceId());
            appData = response.dataObject();
            profile = appData == null ? null : appData.optJSONObject("user_profile");
        }
        if (profile != null) {
            String name = profile.optString("name", "");
            if (!name.isEmpty() && !"null".equals(name)) {
                userName = name;
                return true;
            }
        }
        return false;
    }

    /** 登录、发码与扫码等待的统一结果；不包含密码、验证码或安全验证票据。 */
    public static final class AuthResult {
        public boolean ok;
        public int code = -1;
        public int status;
        public String message = "";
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
        _fillAuthFromResponse(response, lesson);

        // 先取业务码：50070 表示需要动态二维码，这不是普通失败，要单独区分
        result.code = response.json == null ? -1 : response.json.optInt("code", -1);

        JSONObject data = response.dataObject();
        if (data != null) {
            lesson.lessonToken = data.optString("lessonToken", "");
            lesson.identityId = data.optString("identityId", "");
        }
        result.ok = response.isBusinessOk() && !lesson.lessonToken.isEmpty();
        if (result.ok) {
            result.message = "";
            return result;
        }

        result.needsDynamicQr = result.code == YuketangProtocol.CODE_NEED_DYNAMIC_QR;
        String hint = YuketangProtocol.codeHint(result.code);
        result.message = !hint.isEmpty() ? hint : response.message();
        if (result.message.isEmpty()) {
            result.message = response.isUnauthenticated() ? "登录已失效，请重新登录" : "签到失败";
        }
        return result;
    }

    /** 从响应头捞 Set-Auth 并写到课堂对象上；每次响应都可能刷新。 */
    private static void _fillAuthFromResponse(YuketangHttp.Response response, YklLesson lesson) {
        String setAuth = firstHeader(response, "Set-Auth");
        if (setAuth != null && !setAuth.isEmpty()) {
            lesson.authorization = "Bearer " + setAuth;
        }
    }

    /**
     * 提交扫描到的动态二维码。
     *
     * <p>这是动态码签到的<b>第一步</b>：把教师端二维码里的 URL 交给
     * {@code /api/v3/app/scan}，服务端返回 {@code data.value} 才是真正的 lessonId。
     * 拿到之后再走 {@link #checkin} 完成签到。
     *
     * <p>只接受 {@link YuketangQrRoute#isScannable} 认可的 URL——不把任意链接
     * 交给学校服务器。
     *
     * @return 成功时 {@code lessonId} 有值
     */
    public ScanResult scanQrCode(String scannedUrl) {
        ScanResult result = new ScanResult();
        String url = YuketangQrRoute.normalize(scannedUrl);

        if (url.isEmpty()) {
            result.message = "二维码内容为空";
            return result;
        }
        YuketangQrRoute.Kind kind = YuketangQrRoute.classify(url);
        if (kind == YuketangQrRoute.Kind.STATIC_QR) {
            result.message = "这是雨课堂静态码，从课堂列表直接进入即可，无需扫码";
            return result;
        }
        if (kind != YuketangQrRoute.Kind.DYNAMIC_QR) {
            result.message = "这不是雨课堂的动态签到码";
            return result;
        }

        JSONObject body = new JSONObject();
        try {
            body.put("url", url);
        } catch (Exception exc) {
            result.message = "构造请求失败";
            return result;
        }

        YuketangHttp.Response response = http.post(SecureStrings.s(69), body, null);
        result.code = response.json == null ? -1 : response.json.optInt("code", -1);

        JSONObject data = response.dataObject();
        if (response.isBusinessOk() && data != null) {
            result.lessonId = data.optString("value", "");
            result.ok = !result.lessonId.isEmpty();
            if (!result.ok) result.message = "服务端未返回课堂编号";
            return result;
        }

        result.expired = result.code == YuketangProtocol.CODE_QR_EXPIRED;
        String hint = YuketangProtocol.codeHint(result.code);
        result.message = !hint.isEmpty() ? hint : response.message();
        if (result.message.isEmpty()) result.message = "扫码签到失败";
        return result;
    }

    /**
     * 从动态二维码一步完成签到：扫码 → 换 lessonId → 签到。
     *
     * <p>这是给 UI 用的便捷入口，内部按顺序调 {@link #scanQrCode} 与 {@link #checkin}。
     */
    public CheckinResult checkinByQrCode(String scannedUrl) {
        CheckinResult result = new CheckinResult();
        ScanResult scan = scanQrCode(scannedUrl);
        if (!scan.ok) {
            result.code = scan.code;
            result.expired = scan.expired;
            result.message = scan.message;
            return result;
        }
        YklLesson lesson = new YklLesson();
        try {
            lesson.lessonId = Long.parseLong(scan.lessonId.trim());
        } catch (Exception exc) {
            result.message = "课堂编号格式异常：" + scan.lessonId;
            return result;
        }
        return checkin(lesson, YuketangProtocol.SOURCE_QRCODE);
    }

    /**
     * 位置签到。
     *
     * <p>与普通签到是不同接口：{@code /api/v3/lesson/location-checkin/submit}，
     * {@code source} 用 27 而不是 21，且需要 Bearer token。
     *
     * <p>先调 {@link #locationEligibility()} 确认这个课堂是否要求位置签到、
     * 以及签到中心点与半径。
     */
    public CheckinResult submitLocationCheckin(String lessonId, double latitude, double longitude,
                                               String address, String authorization) {
        CheckinResult result = new CheckinResult();
        JSONObject body = new JSONObject();
        try {
            body.put("lat", String.valueOf(latitude));
            body.put("lng", String.valueOf(longitude));
            body.put("lessonId", lessonId);
            body.put("source", YuketangProtocol.SOURCE_LOCATION);
            body.put("address", address == null ? "" : address);
        } catch (Exception exc) {
            result.message = "构造请求失败";
            return result;
        }

        YuketangHttp.Response response = http.post(SecureStrings.s(71), body, authorization);
        result.status = response.status;
        result.code = response.json == null ? -1 : response.json.optInt("code", -1);
        result.ok = response.isBusinessOk();
        if (!result.ok) {
            String hint = YuketangProtocol.codeHint(result.code);
            result.message = !hint.isEmpty() ? hint : response.message();
            if (result.message.isEmpty()) result.message = "位置签到失败";
        }
        return result;
    }

    /**
     * 查询当前位置签到的资格与要求。
     *
     * <p>返回 {@code needLocationSignIn=true} 时，{@code data.session} 里含中心点坐标、
     * 半径、迟到判定时间等。{@code needLocationSignIn=false} 且 {@code signed=true}
     * 表示已经签过了。
     *
     * @return data 对象；失败返回 null
     */
    public JSONObject locationEligibility(String authorization) {
        YuketangHttp.Response response = http.get(SecureStrings.s(70), authorization);
        return response.dataObject();
    }

    /** 扫码结果。 */
    public static final class ScanResult {
        public boolean ok;
        public boolean expired;
        public int code = -1;
        public String lessonId = "";
        public String message = "";
    }

    /** 签到结果。 */
    public static final class CheckinResult {
        public boolean ok;
        /** 服务端业务码；-1 表示未拿到或网络失败。 */
        public int code = -1;
        /** 需要先扫动态二维码（code=50070）。 */
        public boolean needsDynamicQr;
        /** 动态二维码已过期（code=51203）。 */
        public boolean expired;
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
     *
     * @param problemDt 题目发布时刻；传 &lt;=0 表示用当前时间。
     *                  用发布时间而不是提交时间更接近真实作答——参考实现的
     *                  timeline 事件里带 {@code dt}，答题时透传这个值。
     */
    public boolean answerProblem(long lessonId, YklProblem problem, List<String> keys,
                                 String subjective, String authorization, long problemDt) {
        if (problem == null) return false;
        JSONObject body = new JSONObject();
        try {
            long base = problemDt > 0 ? problemDt : System.currentTimeMillis();
            body.put("dt", base - (long) (Math.random() * 1000));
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
                // 参考实现带 videos 空数组，部分题型校验需要
                content.put("videos", new JSONArray());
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

    /** 兼容旧调用：不指定题目发布时间。 */
    public boolean answerProblem(long lessonId, YklProblem problem, List<String> keys,
                                 String subjective, String authorization) {
        return answerProblem(lessonId, problem, keys, subjective, authorization, 0L);
    }

    /**
     * 重答已提交过的题目。
     *
     * <p>与首次提交是不同接口：{@code /api/v3/lesson/problem/retry}，
     * 载荷包一层 {@code {"problems":[{...}]}} 且带 {@code retry_times}。
     * 只在首次提交失败或想改答案时用。
     */
    public boolean retryProblem(YklProblem problem, List<String> keys, String subjective,
                                String authorization, long problemDt) {
        if (problem == null) return false;
        try {
            JSONObject item = new JSONObject();
            long base = problemDt > 0 ? problemDt : System.currentTimeMillis();
            item.put("dt", base - (long) (Math.random() * 1000));
            item.put("problemId", problem.problemId);
            item.put("problemType", problem.problemType);
            item.put("retry_times", JSONObject.NULL);
            if (problem.problemType == YuketangProtocol.TYPE_SUBJECTIVE) {
                JSONObject content = new JSONObject();
                content.put("content", subjective == null ? "" : subjective);
                JSONArray pics = new JSONArray();
                JSONObject blank = new JSONObject();
                blank.put("pic", "");
                blank.put("thumb", "");
                pics.put(blank);
                content.put("pics", pics);
                content.put("videos", new JSONArray());
                item.put("result", content);
            } else {
                JSONArray array = new JSONArray();
                if (keys != null) {
                    for (String key : keys) array.put(key);
                }
                item.put("result", array);
            }
            JSONObject body = new JSONObject();
            body.put("problems", new JSONArray().put(item));

            YuketangHttp.Response response = http.post(SecureStrings.s(73), body, authorization);
            String msg = response.message();
            return "OK".equalsIgnoreCase(msg) || response.isBusinessOk();
        } catch (Exception exc) {
            return false;
        }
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
