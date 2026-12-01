package cn.ztu.campus.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * 「教务是否登录过」判定：钉死 1.9.15 修掉的那个误判。
 *
 * <p>回归点：只登录移动平台时 {@code Identity.isReal()} 为 true，但用户从未登录过教务，
 * 页面不得显示「教务已登录」或「上次登录已过期」。</p>
 */
public class JwxtLoginPolicyTest {

    private static final String LOGGED_IN = "教务已登录，正在自动导出成绩…若没出来，点下面重新同步。";
    private static final String EXPIRED = "上次登录已过期，重新登录后会从教务拉取考试安排。";
    private static final String NEVER = "考试数据来自学校教务系统，需要用统一身份认证登录后才会显示。";

    @Test
    public void mobileSourceIsNotJwxt() {
        assertFalse(JwxtLoginPolicy.fromJwxt(JwxtLoginPolicy.SOURCE_API));
        assertFalse("null 来源不得算作教务", JwxtLoginPolicy.fromJwxt(null));
        assertFalse("空串不得算作教务", JwxtLoginPolicy.fromJwxt(""));
        assertFalse("带空白的移动平台来源", JwxtLoginPolicy.fromJwxt("  移动平台  "));
    }

    @Test
    public void jwxtSourceIsRecognised() {
        assertTrue(JwxtLoginPolicy.fromJwxt(JwxtLoginPolicy.SOURCE_JWXT));
        assertTrue("首尾空白仍应识别", JwxtLoginPolicy.fromJwxt(" " + JwxtLoginPolicy.SOURCE_JWXT + " "));
    }

    @Test
    public void onlyMobilePlatformNeverSaysJwxtLoggedIn() {
        // 关键回归：Cookie 没有 + 身份来自移动平台 → 只能落到「从未登录教务」。
        assertEquals(NEVER, JwxtLoginPolicy.emptyCaption(false, JwxtLoginPolicy.SOURCE_API, LOGGED_IN, EXPIRED, NEVER));
        assertFalse(JwxtLoginPolicy.everLoggedIn(false, JwxtLoginPolicy.SOURCE_API));
    }

    @Test
    public void expiredSessionSaysExpired() {
        assertEquals(EXPIRED, JwxtLoginPolicy.emptyCaption(false, JwxtLoginPolicy.SOURCE_JWXT, LOGGED_IN, EXPIRED, NEVER));
        assertTrue(JwxtLoginPolicy.everLoggedIn(false, JwxtLoginPolicy.SOURCE_JWXT));
    }

    @Test
    public void liveCookieWinsOverSource() {
        // Cookie 在时，即使身份还没落盘成教务来源，也算当前可访问。
        assertEquals(LOGGED_IN, JwxtLoginPolicy.emptyCaption(true, "", LOGGED_IN, EXPIRED, NEVER));
        assertTrue(JwxtLoginPolicy.everLoggedIn(true, JwxtLoginPolicy.SOURCE_API));
    }

    @Test
    public void nothingLoggedInAtAll() {
        assertEquals(NEVER, JwxtLoginPolicy.emptyCaption(false, "", LOGGED_IN, EXPIRED, NEVER));
        assertFalse(JwxtLoginPolicy.everLoggedIn(false, ""));
    }
}
