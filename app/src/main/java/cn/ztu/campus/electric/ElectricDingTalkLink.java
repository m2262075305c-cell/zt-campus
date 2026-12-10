package cn.ztu.campus.electric;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 钉钉电费页的链接解析与跳转构造。
 *
 * <p><b>为什么需要让用户提供一次链接</b>：电费页的免登逻辑强依赖 URL 里的
 * {@code corpId}：
 * <pre>
 * let {corpId:e, dingUserId:t} = this.$route.query;
 * if ("notInDingTalk" != env.platform &amp;&amp; e &amp;&amp; !t) t = await this.getDingUserId(e);
 * </pre>
 * {@code corpId} 为空时这段被整段跳过，页面会卡在「正在登录中」然后失败。
 * 而 corpId 是学校在钉钉后台配的组织 ID，App 无法凭空知道，也探测不出来
 * （服务端对假 corpId 返回「单位不存在」）。
 *
 * <p>所以由用户从钉钉里复制一次真实链接，App 记住 corpId 与路径，
 * 之后就能一键直达。这是一次性成本，之后全自动。
 *
 * <p>本类只做字符串解析，不碰 Android API，可在 JVM 上单测。
 */
public final class ElectricDingTalkLink {

    /**
     * 昭通学院钉钉组织的 corpId（2026-12-10 真机验证）。
     *
     * <p>来源：电费站点前端 JS 里硬编码的 4 个 corpId 之一。用它 + 钉钉深链，
     * 在 HONOR JLH-AN00（钉钉 9.0.17）上直接打开了「电控充值」页并完成免登
     * （页面显示真实姓名）。所以不需要用户再去复制链接拿 corpId。
     *
     * <p>另一个用它的原因：这个 corpId 配上 {@code /ding/V4LoginByDingUserId}
     * 时服务端返回「该用户不存在企业中」而不是「单位不存在」，说明组织本身是对的。
     */
    public static final String DEFAULT_CORP_ID = "ding0ba060b6d1464565a1320dcb25e91351";

    /** 钉钉企业组织 ID：ding + 32 位十六进制。 */
    private static final Pattern CORP_ID = Pattern.compile("ding[a-fA-F0-9]{32}");

    /** 电费页的 hash 路由。 */
    private static final String ELECTRIC_ROUTE = "/electricManageCharge";

    /** 承办电费页的域名特征。 */
    private static final String DOMAIN = "am.ztu.edu.cn";

    /** 钉钉内打开网页的 scheme。 */
    private static final String DINGTALK_LINK_SCHEME =
            "dingtalk://dingtalkclient/page/link?url=";

    /** 解析结果。 */
    public static final class Parsed {
        /** 提取到的 corpId；为空表示没找到。 */
        public String corpId = "";
        /** 是否是能识别的电费页链接。 */
        public boolean electric = false;
        /** 原始链接（已 trim）。 */
        public String raw = "";
        /** 不可用的原因；为空表示可用。 */
        public String error = "";

        public boolean ok() {
            return error.isEmpty() && !corpId.isEmpty() && electric;
        }
    }

    private ElectricDingTalkLink() {
    }

    /**
     * 解析用户粘贴的链接。
     *
     * <p>接受的形态：
     * <ul>
     *   <li>{@code https://am.ztu.edu.cn/parent/?corpId=ding...#/electricManageCharge}</li>
     *   <li>{@code https://am.ztu.edu.cn/parent/#/electricManageCharge?corpId=ding...}</li>
     *   <li>{@code dingtalk://dingtalkclient/action/open_app?corpId=ding...&url=...}</li>
     *   <li>只粘了 corpId 本身（ding + 32 位）</li>
     * </ul>
     */
    public static Parsed parse(String input) {
        Parsed result = new Parsed();
        if (input == null) {
            result.error = "链接为空";
            return result;
        }
        String text = input.trim();
        result.raw = text;
        if (text.isEmpty()) {
            result.error = "链接为空";
            return result;
        }

        Matcher corp = CORP_ID.matcher(text);
        if (corp.find()) {
            result.corpId = corp.group();
        }

        // 只粘了 corpId
        if (result.corpId.equals(text)) {
            result.electric = true;
            return result;
        }

        boolean isOurDomain = text.contains(DOMAIN);
        boolean isDingScheme = text.toLowerCase().startsWith("dingtalk://");
        if (!isOurDomain && !isDingScheme) {
            result.error = "这不是钉钉或电费页的链接";
            return result;
        }

        if (text.contains(ELECTRIC_ROUTE) || text.contains("电费") || text.contains("电控")) {
            result.electric = true;
        }

        if (result.corpId.isEmpty()) {
            result.error = "链接里没有 corpId，请在钉钉里点「···→复制链接」再粘";
            return result;
        }
        if (!result.electric) {
            result.error = "链接里没看到电费页，请在电费页面复制链接";
            return result;
        }
        return result;
    }

    /**
     * 从任意粘贴内容里提取 corpId（不校验域名，供「绑定钉钉身份」用）。
     *
     * <p>与 {@link #parse} 的区别：这里不要求是一条完整链接。
     * 用户从控制台复制出来的可能是一整段 JSON 或 URL，只关心里面有没有组织 ID。
     */
    public static String extractCorpId(String input) {
        if (input == null) return "";
        Matcher matcher = CORP_ID.matcher(input);
        return matcher.find() ? matcher.group() : "";
    }

    /**
     * 从粘贴内容里提取钉钉用户 id（dingUserId）。
     *
     * <p>两种常见形态都要吃下：
     * <ul>
     *   <li>URL 查询串：{@code ?corpId=ding...&dingUserId=123456}</li>
     *   <li>控制台输出：{@code {"dingUserId":"123456","corpId":"ding..."}}</li>
     * </ul>
     *
     * <p>之所以要它：{@code /ding/V4LoginByDingUserId} 只认「企业 + 用户」，
     * 拿到这两个值就能随时换新 token（2026-12-10 实测，假 dingUserId 返回
     * 「该用户不存在企业中」而不是「单位不存在」）。所以它是自动刷新的钥匙。
     */
    public static String extractDingUserId(String input) {
        if (input == null) return "";
        String text = input.trim();
        if (text.isEmpty()) return "";
        String[] patterns = {
                "dingUserId[\"']?\\s*[=:]\\s*[\"']?([A-Za-z0-9_\\-]+)",
                "userId[\"']?\\s*[=:]\\s*[\"']?([A-Za-z0-9_\\-]{6,})",
        };
        for (String pattern : patterns) {
            Matcher matcher = Pattern.compile(pattern).matcher(text);
            if (matcher.find()) return matcher.group(1);
        }
        return "";
    }

    /**
     * 构造最终可用的电费页地址。
     *
     * <p>无论用户粘的是钉钉内部链接还是网页链接，都统一成「带 corpId 的电费页 URL」，
     * 这样再用钉钉打开时能正常走免登。
     */
    public static String buildPageUrl(String corpId) {
        if (corpId == null || corpId.isEmpty()) return "";
        return "https://" + DOMAIN + "/parent/?corpId=" + corpId + "#" + ELECTRIC_ROUTE;
    }

    /**
     * 构造钉钉内打开链接。
     *
     * <p>{@code dingtalkclient/page/link} 是钉钉通用的「在钉钉内打开网页」入口，
     * 用它打开后 WebView 会注入 {@code dd} 对象，免登 JSAPI 才可用。
     *
     * <p>这里刻意不用 {@code android.net.Uri.encode}——那样整个类就无法在 JVM 上
     * 单测了（纯 JVM 里 Android API 是 stub，会抛异常）。用本类的 {@link #encode}。
     */
    public static String buildDingTalkUri(String corpId) {
        String page = buildPageUrl(corpId);
        if (page.isEmpty()) return "";
        return DINGTALK_LINK_SCHEME + encode(page) + "&pc_slide=false";
    }

    /**
     * 纯 Java 的百分号编码。
     *
     * <p>保留 URL 结构字符（{@code / : ? = & # ~ - _ .}），只转义中文等不安全字符。
     * 这样构造出的链接对钉钉足够，也不依赖 Android。
     */
    public static String encode(String value) {
        if (value == null) return "";
        StringBuilder sb = new StringBuilder();
        for (byte b : value.getBytes(java.nio.charset.StandardCharsets.UTF_8)) {
            int c = b & 0xFF;
            char ch = (char) c;
            boolean safe = (ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z')
                    || (ch >= '0' && ch <= '9') || ch == '-' || ch == '_' || ch == '.'
                    || ch == '~' || ch == '/' || ch == ':' || ch == '?' || ch == '='
                    || ch == '&' || ch == '#';
            if (safe) {
                sb.append(ch);
            } else {
                sb.append('%').append(String.format("%02X", c));
            }
        }
        return sb.toString();
    }
}
