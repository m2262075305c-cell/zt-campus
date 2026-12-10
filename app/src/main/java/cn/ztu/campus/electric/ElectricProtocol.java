package cn.ztu.campus.electric;

/**
 * 电费模块的协议常量与响应码。
 *
 * <p><b>站点</b>：{@code https://am.ztu.edu.cn/parent/} 是「数据校园」SaaS 的家长端，
 * 学校买了它的服务。因为是通用产品而非学校自建，协议规整且不随学校变化。
 *
 * <p><b>API 前缀</b>：页面在 {@code /parent/}，但接口在 {@code /main}，
 * 这是两件不同的事，别拼错。
 *
 * <p><b>统一响应格式</b>：
 * <pre>
 * {"messageCode":200,"errorMessage":null,"messageContent":{...}}
 * </pre>
 * 注意是 {@code messageCode} 而不是 {@code code}，且<b>恒为 HTTP 200</b>，
 * 必须看 body。
 */
public final class ElectricProtocol {

    private ElectricProtocol() {
    }

    /** 接口根地址。已实测 {@code https://am.ztu.edu.cn/main} + 路径可通。 */
    public static final String API_BASE = cn.ztu.campus.security.SecureStrings.s(75);

    /** 电控充值入口页（给用户手动跳转用）。 */
    public static final String CHARGE_PAGE = "https://am.ztu.edu.cn/parent/#/electricManageCharge";

    /** 请求体统一包一层 messageContent。 */
    public static final String WRAP_KEY = "messageContent";

    // ---------------- 响应码 ----------------
    /** 成功。 */
    public static final int CODE_OK = 200;
    /** 未授权（缺 token）。 */
    public static final int CODE_UNAUTHORIZED = 401;
    /**
     * 登录凭证异常。实测：带了 authorization 头但 token 无效时返回这个。
     * 与 103 的区别是「103 是没带/已过期，102 是带了但不对」，两者的处理一样：
     * 清掉本地 token 让用户重新授权。
     */
    public static final int CODE_TOKEN_INVALID = 102;
    /** 登录凭证已过期。实测无 token 调业务接口返回这个。 */
    public static final int CODE_TOKEN_EXPIRED = 103;
    /** 通用业务错误，errorMessage 里有原因。 */
    public static final int CODE_BUSINESS_ERROR = 500;
    /** 单位不存在（实测假 corpId 调 V4Login 返回这个）。 */
    public static final int CODE_UNIT_NOT_FOUND = 503;

    /** 是否是「凭证不可用」类错误——这类要清本地 token 并引导重新授权。 */
    public static boolean isAuthFailure(int code) {
        return code == CODE_TOKEN_INVALID
                || code == CODE_TOKEN_EXPIRED
                || code == CODE_UNAUTHORIZED;
    }

    /** 把响应码翻译成可读文案；空串表示无需提示。 */
    public static String codeHint(int code) {
        switch (code) {
            case CODE_TOKEN_INVALID:
                return "登录凭证异常，请重新授权钉钉";
            case CODE_TOKEN_EXPIRED:
                return "登录凭证已过期，请重新授权钉钉";
            case CODE_UNAUTHORIZED:
                return "未授权，请先授权钉钉";
            case CODE_UNIT_NOT_FOUND:
                return "单位不存在，钉钉组织信息不匹配";
            default:
                return "";
        }
    }

    /**
     * 从 {@code /ding/V4LoginByDingUserId} 的 {@code messageContent} 里取出 token。
     *
     * <p><b>为什么按多个键名找</b>：这个响应只逆向到「含 token」，没抓到真实样本。
     * SaaS 的字段命名在不同版本里出现过 {@code token} / {@code accessToken} /
     * {@code Token}，也可能嵌在 {@code user} 下。与其猜一个写死，不如按序找，
     * 都找不到就返回空串，由上层报「响应里没有 token」而不是存个空值进去。
     *
     * <p>取值要求长度 ≥ 16：真实凭证是长串，短值多半是状态标记（如 "1"），
     * 拿它当 token 会让后续请求全部 102。
     *
     * @param content 响应里的 messageContent（可为 null）
     * @return token 字符串；找不到返回空串
     */
    public static String tokenFrom(org.json.JSONObject content) {
        if (content == null) return "";
        String[] keys = {"token", "accessToken", "access_token", "Token", "Authorization"};
        for (String key : keys) {
            String value = content.optString(key, "");
            if (isLikelyToken(value)) return value.trim();
        }
        // 再找一层：{user:{token:...}} / {data:{token:...}}
        String[] nested = {"user", "data", "userInfo"};
        for (String key : nested) {
            org.json.JSONObject inner = content.optJSONObject(key);
            if (inner == null) continue;
            for (String tokenKey : keys) {
                String value = inner.optString(tokenKey, "");
                if (isLikelyToken(value)) return value.trim();
            }
        }
        return "";
    }

    private static boolean isLikelyToken(String value) {
        if (value == null) return false;
        String v = value.trim();
        return v.length() >= 16 && !"null".equals(v);
    }

    /** 统一的浏览器 UA。服务端对 UA 不敏感，但带一个稳定的值便于排查。 */
    public static final String UA =
            "Mozilla/5.0 (Linux; Android 14; ZTCampus) AppleWebKit/537.36 "
                    + "(KHTML, like Gecko) Chrome/141.0.0.0 Mobile Safari/537.36";
}
