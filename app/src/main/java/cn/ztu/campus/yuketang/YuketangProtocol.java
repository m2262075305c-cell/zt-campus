package cn.ztu.campus.yuketang;

/**
 * 雨课堂协议常量与题型枚举。
 *
 * <p>协议来源：雨课堂网页端与移动端实际使用的私有接口（无官方开放 API）。
 * 长江雨课堂租户域名见 {@link YuketangSession#domain()}。
 *
 * <p><b>重要</b>：这些接口随时可能变更。所有调用方都必须按「失败可降级」设计，
 * 不允许因为协议字段变化导致主流程崩溃。
 */
public final class YuketangProtocol {
    private YuketangProtocol() {
    }

    /** 请求头 User-Agent。用移动端 UA，PC UA 会让部分接口返回不同结构。 */
    public static final String UA =
            "Mozilla/5.0 (Linux; Android 14; ZTCampus) AppleWebKit/537.36 "
                    + "(KHTML, like Gecko) Chrome/141.0.0.0 Mobile Safari/537.36";

    /** 签到来源标识。不同来源在教师端显示为不同签到方式。 */
    public static final int SOURCE_WEB = 5;
    public static final int SOURCE_INVITE_CODE = 14;
    public static final int SOURCE_QRCODE = 21;
    public static final int SOURCE_APP = 23;

    /** 二维码有效期（服务端回包 expire_seconds 的兜底值）。 */
    public static final int QR_EXPIRE_SECONDS = 60;

    /** 题型：1单选 2多选 3投票 4填空 5主观 6判断 */
    public static final int TYPE_SINGLE = 1;
    public static final int TYPE_MULTIPLE = 2;
    public static final int TYPE_VOTE = 3;
    public static final int TYPE_BLANK = 4;
    public static final int TYPE_SUBJECTIVE = 5;
    public static final int TYPE_JUDGE = 6;

    public static String typeName(int type) {
        switch (type) {
            case TYPE_SINGLE: return "单选题";
            case TYPE_MULTIPLE: return "多选题";
            case TYPE_VOTE: return "投票题";
            case TYPE_BLANK: return "填空题";
            case TYPE_SUBJECTIVE: return "主观题";
            case TYPE_JUDGE: return "判断题";
            default: return "其它题型";
        }
    }

    /**
     * 雨课堂的鉴权失败统一返回 HTTP 200 + {@code code=50000}（msg=UNAUTHENTICATED）。
     * 只看 HTTP 状态码会全部误判为成功，所以必须判 body 里的 code。
     */
    public static final int CODE_UNAUTHENTICATED = 50000;
    public static final int CODE_OK = 0;

    /**
     * 该课堂已开启动态二维码签到，必须先扫码才能进班。
     *
     * <p>{@code checkin} 返回这个码时，说明服务端拒绝直接签到——必须把教师端二维码
     * 里的 URL 提交给 {@code /api/v3/app/scan} 换取 lessonId 后才能签到。
     * 这与「普通签到」是两条不同路径，不能混用。
     */
    public static final int CODE_NEED_DYNAMIC_QR = 50070;

    /** 动态二维码已过期（默认 5 分钟），需要请教师刷新。 */
    public static final int CODE_QR_EXPIRED = 51203;

    /**
     * 位置签到的 source 值。与普通签到的 21 不同，位置签到用 27。
     */
    public static final int SOURCE_LOCATION = 27;

    /** 将服务端返回的 code 翻译成可读文案。空串表示无需特别提示。 */
    public static String codeHint(int code) {
        switch (code) {
            case CODE_NEED_DYNAMIC_QR:
                return "该课堂已开启动态二维码签到，需要先扫码";
            case CODE_QR_EXPIRED:
                return "动态二维码已过期，请教师刷新后重扫";
            case CODE_UNAUTHENTICATED:
                return "登录已失效，请重新扫码登录";
            default:
                return "";
        }
    }
}
