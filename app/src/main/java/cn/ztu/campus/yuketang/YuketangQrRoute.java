package cn.ztu.campus.yuketang;

/**
 * 雨课堂动态二维码的 URL 解析。
 *
 * <p><b>动态码到底怎么签到</b>（这一条纠正了早前「不需要二维码内容」的判断）：
 *
 * <p>雨课堂有两套完全不同的签到路径，靠 {@code checkin} 的返回码区分：
 * <ol>
 *   <li><b>普通签到</b>：直接 {@code POST /api/v3/lesson/checkin}
 *       {@code {"source":21,"lessonId":x}}，返回 code=0 即可。</li>
 *   <li><b>动态二维码签到</b>：{@code checkin} 返回 <b>50070</b>，表示教师开了
 *       「动态二维码」签到，服务端拒绝无码直签。此时必须：
 *       <pre>
 *   扫教师端二维码 → 得到 URL
 *   → POST /api/v3/app/scan  {"url": "&lt;二维码里的完整 URL&gt;"}
 *   → 返回 {"code":0,"data":{"value":"&lt;lessonId&gt;"}}
 *   → 再用这个 lessonId 走普通 checkin
 *       </pre>
 *       二维码 5 分钟过期，过期返回 <b>51203</b>。</li>
 * </ol>
 *
 * <p>所以「动态码签到」的核心不是解码二维码图片本身，而是把二维码里的 <b>URL 字符串</b>
 * 交给 {@code /api/v3/app/scan}。URL 形如：
 * <pre>
 * https://changjiang.yuketang.cn/api/v3/lesson/check-in/dynamic-qr-code?...
 * </pre>
 * 或者包含 {@code weixin.qq.com/q/} 的微信短链（后者是静态码，无需扫描）。
 *
 * <p>本类的职责就是判定一个扫描结果该走哪条路，纯逻辑、可单测。
 */
public final class YuketangQrRoute {

    /** 扫描结果的处置方式。 */
    public enum Kind {
        /** 雨课堂动态码，需要 POST /api/v3/app/scan */
        DYNAMIC_QR,
        /** 雨课堂静态码（微信短链），直接进课堂即可，无需扫描 */
        STATIC_QR,
        /** 不是雨课堂的码 */
        UNKNOWN
    }

    /** 动态码 URL 的特征片段。 */
    private static final String DYNAMIC_MARKER = "/api/v3/lesson/check-in/dynamic-qr-code";
    /** 微信短链特征（雨课堂静态码会落到这里）。 */
    private static final String WECHAT_MARKER = "weixin.qq.com/q/";
    /** 雨课堂域名特征。 */
    private static final String DOMAIN_MARKER = ".yuketang.cn";

    private YuketangQrRoute() {
    }

    /**
     * 判定扫描到的内容属于哪种码。
     *
     * @param scanned 扫码得到的原始字符串（可能是纯 URL）
     */
    public static Kind classify(String scanned) {
        if (scanned == null) return Kind.UNKNOWN;
        String text = scanned.trim();
        if (text.isEmpty()) return Kind.UNKNOWN;

        // 微信短链优先判断：它是静态码，即使是雨课堂发的也不需要 app/scan
        if (text.contains(WECHAT_MARKER)) return Kind.STATIC_QR;

        if (text.contains(DYNAMIC_MARKER) && text.contains(DOMAIN_MARKER)) {
            return Kind.DYNAMIC_QR;
        }
        return Kind.UNKNOWN;
    }

    /**
     * 是否可以交给 {@code /api/v3/app/scan}。
     *
     * <p>只放行雨课堂动态码：把任意 URL 提交给服务端既无意义，也会把无关站点
     * 暴露给学校服务器。
     */
    public static boolean isScannable(String scanned) {
        return classify(scanned) == Kind.DYNAMIC_QR;
    }

    /**
     * 规范化待提交的 URL：去掉首尾空白，保留原始 query（签名参数在 query 里）。
     *
     * <p>不做 URL 解码、不重排参数——{@code /api/v3/app/scan} 需要原样的 URL，
     * 任何改写都会让服务端校验失败。
     */
    public static String normalize(String scanned) {
        if (scanned == null) return "";
        return scanned.trim();
    }

    /**
     * 动态码的有效期（毫秒）。官方是 5 分钟，这里留 30 秒余量给网络与手动操作，
     * 避免贴着边缘提交被判过期。
     */
    public static final long DYNAMIC_QR_TTL_MS = 4 * 60_000L + 30_000L;

    /** 距离扫码时刻是否还在可用窗口内。 */
    public static boolean isFresh(long scannedAtMillis, long nowMillis) {
        if (scannedAtMillis <= 0) return false;
        long elapsed = nowMillis - scannedAtMillis;
        return elapsed >= 0 && elapsed <= DYNAMIC_QR_TTL_MS;
    }
}
