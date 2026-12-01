package cn.ztu.campus.data;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * 重定向降级判定的等价逻辑（1.9.5）。
 *
 * 生产代码里这段是 JwxtClient 的私有方法 isDowngrade（依赖 HttpURLConnection 的上下文，
 * 不能直接单测），这里用同样的判定规则把「哪些跳转必须拒」钉死，
 * 防止以后有人为了「让某个跳转能过」把判定改宽。
 */
public class RedirectPolicyTest {

    /** 与 JwxtClient.isDowngrade 完全一致的规则。 */
    private static boolean isDowngrade(String from, String to) {
        return from != null && to != null
                && from.trim().toLowerCase().startsWith("https://")
                && to.trim().toLowerCase().startsWith("http://");
    }

    @Test
    public void httpsToHttpIsRejected() {
        assertTrue(isDowngrade("https://jwxt.ztu.edu.cn/jwglxt/xtgl/index_initMenu.html",
                "http://jwxt.ztu.edu.cn/jwglxt/xtgl/index_initMenu.html"));
        // 大小写混写也要拦
        assertTrue(isDowngrade("HTTPS://jwxt.ztu.edu.cn/", "HTTP://jwxt.ztu.edu.cn/"));
    }

    @Test
    public void httpToHttpsUpgradeIsAllowed() {
        // CAS 回跳 http → 301 → https 是正常链路，必须放行
        assertFalse(isDowngrade("http://jwxt.ztu.edu.cn/sso/lyiotlogin",
                "https://jwxt.ztu.edu.cn/sso/lyiotlogin"));
    }

    @Test
    public void sameSchemeRedirectsAreAllowed() {
        assertFalse(isDowngrade("https://cas.ztu.edu.cn/a", "https://cas.ztu.edu.cn/b"));
        assertFalse(isDowngrade("http://jwxt.ztu.edu.cn/a", "http://jwxt.ztu.edu.cn/b"));
    }

    @Test
    public void nullsAreNotTreatedAsDowngrade() {
        assertFalse(isDowngrade(null, "http://x"));
        assertFalse(isDowngrade("https://x", null));
    }
}
