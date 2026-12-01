package cn.ztu.campus.data;

/**
 * 「教务是否登录过」的判定策略（纯逻辑，无 Android 依赖，可 JVM 单测）。
 *
 * <p>背景（1.9.15 修）：成绩页与考试页的空态文案原来用 {@code Identity.isReal()} 判断
 * 「教务已登录」。但 {@code isReal()} 只表示「学校返回过姓名」，移动平台登录同样满足，
 * 于是只登录移动平台的用户会看到「教务已登录，正在自动导出成绩」「上次登录已过期」——
 * 两句都与事实不符。成绩和考试只来自教务，判定必须按身份来源 + 教务 Cookie 走。</p>
 *
 * <p>三种状态各有各的措辞，别合并：</p>
 * <ul>
 *   <li>cookie 在：教务当前可访问；</li>
 *   <li>cookie 没了但身份来自教务：登录过一次、会话已过期；</li>
 *   <li>其余：从未登录过教务，只可能在用移动平台。</li>
 * </ul>
 */
public final class JwxtLoginPolicy {
    /** 身份来源标记：教务系统（成绩/考试的唯一来源）。 */
    public static final String SOURCE_JWXT = "教务系统";
    /** 身份来源标记：学校移动平台。 */
    public static final String SOURCE_API = "移动平台";

    private JwxtLoginPolicy() { }

    /** 身份来源是否等于「教务系统」。null / 空串 / 移动平台都算否。 */
    public static boolean fromJwxt(String source) {
        return source != null && SOURCE_JWXT.equals(source.trim());
    }

    /** 是否登录过教务：当前会话可用，或身份本来就来自教务。 */
    public static boolean everLoggedIn(boolean jwxtSession, String source) {
        return jwxtSession || fromJwxt(source);
    }

    /** 需要从教务拿数据的页面（成绩/考试）在空态时该说哪句话。 */
    public static String emptyCaption(boolean jwxtSession, String source, String loggedInText,
                                      String expiredText, String neverText) {
        if (jwxtSession) return loggedInText;
        if (fromJwxt(source)) return expiredText;
        return neverText;
    }
}
