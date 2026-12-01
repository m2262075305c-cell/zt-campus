package cn.ztu.campus.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * 学校主机判定（1.9.5）。
 *
 * 生产实现是 CasLoginActivity 里的私有 isSchoolHost，这里固化同样的规则，
 * 因为它是「允不允许放行证书 / 允不允许在带 Cookie 的 WebView 里打开」的唯一闸门。
 * 写成「包含 ztu.edu.cn」就够被 ztu.edu.cn.evil.com 绕过——这条测试专门盯这个。
 */
public class SchoolHostPolicyTest {

    /** 与 CasLoginActivity.isSchoolHost 完全一致的规则。 */
    private static boolean isSchoolHost(String host) {
        if (host == null) return false;
        String h = host.toLowerCase();
        return h.equals("ztu.edu.cn") || h.endsWith(".ztu.edu.cn");
    }

    @Test
    public void exactDomainAndSubdomainsAreAllowed() {
        assertTrue(isSchoolHost("ztu.edu.cn"));
        assertTrue(isSchoolHost("jwxt.ztu.edu.cn"));
        assertTrue(isSchoolHost("cas.ztu.edu.cn"));
        assertTrue(isSchoolHost("mobile.ztu.edu.cn"));
    }

    @Test
    public void lookalikeDomainsAreRejected() {
        // 「包含」写法会被这些骗过去，后缀匹配不会
        assertFalse(isSchoolHost("ztu.edu.cn.evil.com"));
        assertFalse(isSchoolHost("evil-ztu.edu.cn"));
        assertFalse(isSchoolHost("notztu.edu.cn"));
        assertFalse(isSchoolHost("ztu.edu.com"));
    }

    @Test
    public void nullAndEmptyAreRejected() {
        assertFalse(isSchoolHost(null));
        assertFalse(isSchoolHost(""));
    }

    @Test
    public void uppercaseIsAccepted() {
        assertTrue(isSchoolHost("JWXT.ZTU.EDU.CN"));
    }
}
