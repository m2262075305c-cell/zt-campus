package cn.ztu.campus.electric;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import org.json.JSONObject;

import java.util.List;

import cn.ztu.campus.data.SecurePrefs;
import cn.ztu.campus.security.SecureStrings;

/**
 * 电费会话：token 持久化 + 业务接口。
 *
 * <p><b>token 从哪来</b>：钉钉免登。链路（2026-12-09 从站点 JS 逆出）：
 * <pre>
 * dd.runtime.permission.requestAuthCode({corpId})   // 只能在钉钉容器内
 *   → {authCode}
 *   → POST /ding/V4Login {authCode, corpId} → {dingUserId}
 *   → POST /ding/V4LoginByDingUserId {dingUserId, corpId} → 用户信息（含 token）
 *   → localStorage.token
 * </pre>
 *
 * <p><b>本类的定位</b>：协议层只负责「拿 token 调接口」。
 * 目前 token 由用户手动粘贴（见 {@link #saveToken}），因为
 * {@code requestAuthCode} 依赖钉钉 JSAPI，在普通 App 里跑不起来。
 * 后续若接入钉钉开放平台 SDK，只需实现 {@link TokenProvider} 替换来源，
 * 本类与 UI 都不用改。
 */
public final class ElectricSession {

    private static final String PREFS = "electric_session";
    private static final String K_TOKEN = "token";
    private static final String K_USER = "userName";
    private static final String K_UNIT = "unitGuid";
    private static final String K_USER_GUID = "userGuid";
    private static final String K_SAVED_AT = "savedAt";
    /** 钉钉企业 corpId：用户从钉钉复制的链接里提取一次，之后一键直达用。 */
    private static final String K_CORP_ID = "dingCorpId";
    /**
     * 钉钉里的用户 id（dingUserId）。
     *
     * <p>它和 corpId 一起构成「可续期的身份」：只要这两个还在，
     * 就能随时调 {@code /ding/V4LoginByDingUserId} 换一张新 token，
     * 不用再去钉钉里翻一次。这是做成「自动刷新」的关键。
     */
    private static final String K_DING_USER_ID = "dingUserId";

    private final SecurePrefs prefs;
    private final SharedPreferences raw;
    private final Context appContext;

    private String token = "";
    private String userName = "";
    private String unitGuid = "";
    private String userGuid = "";
    private long savedAt;

    public ElectricSession(Context context) {
        Context app = context.getApplicationContext();
        this.appContext = app;
        this.prefs = new SecurePrefs(app, PREFS);
        this.raw = prefs.raw();
        this.token = prefs.getSecret(K_TOKEN, "");
        this.userName = raw.getString(K_USER, "");
        this.unitGuid = raw.getString(K_UNIT, "");
        this.userGuid = raw.getString(K_USER_GUID, "");
        this.savedAt = raw.getLong(K_SAVED_AT, 0);
    }

    /** token 来源抽象。将来接钉钉 SDK 时实现它即可。 */
    public interface TokenProvider {
        /** 返回 token；失败返回空串。 */
        String acquire();
    }

    public boolean hasToken() {
        return !TextUtils.isEmpty(token);
    }

    public String userName() {
        return userName;
    }

    public long savedAt() {
        return savedAt;
    }

    /** 保存用户粘贴的 token（或将来 SDK 拿到的 token）。 */
    public void saveToken(String value) {
        this.token = value == null ? "" : value.trim();
        SharedPreferences.Editor editor = raw.edit();
        editor.putLong(K_SAVED_AT, System.currentTimeMillis());
        prefs.putSecret(editor, K_TOKEN, this.token);
        editor.apply();
        this.savedAt = System.currentTimeMillis();
    }

    /**
     * 已绑定的钉钉 corpId；未绑定返回空串。
     *
     * <p>用于「一键打开钉钉电费页」：电费页的免登 JS 要求 URL 带 corpId，
     * 否则会卡在「正在登录」。corpId 由用户从钉钉链接里提供一次。
     */
    public String dingCorpId() {
        String value = raw.getString(K_CORP_ID, "");
        return value == null ? "" : value;
    }

    public void saveDingCorpId(String corpId) {
        raw.edit().putString(K_CORP_ID, corpId == null ? "" : corpId.trim()).apply();
    }

    /** 已绑定的钉钉用户 id；未绑定返回空串。 */
    public String dingUserId() {
        String value = raw.getString(K_DING_USER_ID, "");
        return value == null ? "" : value;
    }

    /**
     * 保存一次性绑定（corpId + dingUserId）。
     *
     * <p>这两个值只用于换 token，本身不是登录凭证；保存后即可长期自动续期。
     */
    public void saveBinding(String corpId, String dingUserId) {
        SharedPreferences.Editor editor = raw.edit();
        editor.putString(K_CORP_ID, corpId == null ? "" : corpId.trim());
        editor.putString(K_DING_USER_ID, dingUserId == null ? "" : dingUserId.trim());
        editor.apply();
    }

    /** 是否具备「自动换 token」的条件（corpId 与 dingUserId 都有）。 */
    public boolean canAutoLogin() {
        return !dingCorpId().isEmpty() && !dingUserId().isEmpty();
    }

    /**
     * 用绑定的 corpId + dingUserId 换一张新 token。
     *
     * <p><b>为什么这条路能走通</b>（2026-12-10 实测）：{@code /ding/V4LoginByDingUserId}
     * 只校验「企业 + 用户」，<b>不需要 authCode</b>。用假 corpId 得到 503「单位不存在」，
     * 用站点硬编码的真实 corpId + 假 dingUserId 得到 500「该用户不存在企业中」——
     * 说明参数名与语义就是这样，只要 dingUserId 是真的就能拿到 token。
     *
     * <p>这一步把「凭证几小时就过期」变成「绑定一次、长期自动续期」，
     * 也是自动刷新能做到的前提。
     */
    public Result<String> acquireToken() {
        if (!canAutoLogin()) {
            return Result.fail("还没绑定钉钉身份（需要 corpId 与 dingUserId）");
        }
        ElectricHttp.Response r = new ElectricHttp("").postPublic(
                SecureStrings.s(77),
                ElectricHttp.content("corpId", dingCorpId(), "dingUserId", dingUserId()));
        ElectricResponseProbe.write(appContext, "dinglogin", r.content);
        if (!r.isOk()) {
            return Result.fail(r.message(), false);
        }
        String fresh = cn.ztu.campus.electric.ElectricProtocol.tokenFrom(r.content);
        if (fresh.isEmpty()) {
            return Result.fail("免登成功但响应里没有 token，接口可能改版");
        }
        saveToken(fresh);
        // 顺手把服务端给的档案字段存下来（有就存，没有不影响）
        if (r.content != null) {
            // 服务端没给就传 null，别用空串把已有档案覆盖掉
            String name = r.content.optString("userName", "");
            String unit = r.content.optString("unitGuid", "");
            String guid = r.content.optString("userGuid", "");
            saveProfile(name.isEmpty() ? null : name,
                    unit.isEmpty() ? null : unit,
                    guid.isEmpty() ? null : guid);
        }
        return Result.ok(fresh);
    }

    public void saveProfile(String name, String unit, String guid) {
        if (name != null) userName = name;
        if (unit != null) unitGuid = unit;
        if (guid != null) userGuid = guid;
        raw.edit()
                .putString(K_USER, userName)
                .putString(K_UNIT, unitGuid)
                .putString(K_USER_GUID, userGuid)
                .apply();
    }

    public void clear() {
        token = "";
        userName = "";
        unitGuid = "";
        userGuid = "";
        savedAt = 0;
        SharedPreferences.Editor editor = raw.edit();
        editor.remove(K_USER).remove(K_UNIT).remove(K_USER_GUID).remove(K_SAVED_AT);
        prefs.putSecret(editor, K_TOKEN, "");
        editor.apply();
    }

    private ElectricHttp http() {
        return new ElectricHttp(token);
    }

    // ==================================================================
    // 业务接口
    // ==================================================================

    /**
     * 查房间电费余额。
     *
     * <p>载荷：{@code {"guardianGuid":..,"unitGuid":..,"userGuid":..,"roomId":"101"}}
     * 服务端用 roomId 定位房间，guardianGuid 是家长身份（学生本人可为空）。
     */
    public Result<ElectricBalance> balance(String roomId) {
        if (!hasToken()) return Result.fail("尚未授权钉钉，请先登录");
        if (roomId == null || roomId.trim().isEmpty()) return Result.fail("请先填写房间号");

        JSONObject body = new JSONObject();
        try {
            body.put("guardianGuid", "");
            body.put("unitGuid", unitGuid);
            body.put("userGuid", userGuid);
            body.put("roomId", roomId.trim());
        } catch (Exception exc) {
            return Result.fail("构造请求失败");
        }

        ElectricHttp.Response r = http().post(SecureStrings.s(78), body);
        if (!r.isOk()) return Result.fail(r.message(), r.isTokenExpired());
        ElectricResponseProbe.write(appContext, "balance", r.content);
        return Result.ok(ElectricBalance.fromJson(r.content));
    }

    /**
     * 查充值记录（第一页）。
     *
     * <p>载荷：{@code {"pageNum":1,"pageSize":10,"searchInfo":{...}}}
     */
    public Result<List<ElectricRecord>> records(int pageNum, int pageSize) {
        if (!hasToken()) return Result.fail("尚未授权钉钉，请先登录");

        JSONObject search = new JSONObject();
        JSONObject body = new JSONObject();
        try {
            search.put("guardianGuid", "");
            search.put("unitGuid", unitGuid);
            search.put("userGuid", userGuid);
            body.put("pageNum", pageNum <= 0 ? 1 : pageNum);
            body.put("pageSize", pageSize <= 0 ? 10 : pageSize);
            body.put("searchInfo", search);
        } catch (Exception exc) {
            return Result.fail("构造请求失败");
        }

        ElectricHttp.Response r = http().post(SecureStrings.s(79), body);
        if (!r.isOk()) return Result.fail(r.message(), r.isTokenExpired());
        ElectricResponseProbe.write(appContext, "records", r.content);
        org.json.JSONArray data = r.content == null ? null : r.content.optJSONArray("data");
        return Result.ok(ElectricRecord.parseList(data));
    }

    /**
     * 校验 token 是否还能用。
     *
     * <p>没有专门的「校验」接口，用一个轻量业务请求探一下：
     * 返回 103/401 就是失效。这里用空 roomId 查余额，服务端会先判 token，
     * token 有效才会报 roomId 错误——足以区分。
     */
    public boolean checkToken() {
        if (!hasToken()) return false;
        ElectricHttp.Response r = http().post(SecureStrings.s(78),
                ElectricHttp.content("guardId", "", "roomId", ""));
        // token 有效时不会返回 103/401，其它任何错误都说明 token 还活着
        return !r.isTokenExpired();
    }

    /** 结果包装。 */
    public static final class Result<T> {
        public final boolean ok;
        public final T value;
        public final String message;
        /** 是否因为 token 失效导致失败（UI 要引导重新授权）。 */
        public final boolean tokenExpired;

        private Result(boolean ok, T value, String message, boolean tokenExpired) {
            this.ok = ok;
            this.value = value;
            this.message = message;
            this.tokenExpired = tokenExpired;
        }

        public static <T> Result<T> ok(T value) {
            return new Result<>(true, value, "", false);
        }

        public static <T> Result<T> fail(String message) {
            return new Result<>(false, null, message, false);
        }

        public static <T> Result<T> fail(String message, boolean tokenExpired) {
            return new Result<>(false, null, message, tokenExpired);
        }
    }
}
