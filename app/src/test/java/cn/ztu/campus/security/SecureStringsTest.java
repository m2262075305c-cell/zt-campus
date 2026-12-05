package cn.ztu.campus.security;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * 常量池字符串保护（1.9.6）。
 *
 * 这些断言守两件事：
 * 1. 加解密是同一套算法，decode(encode(x)) == x（否则运行时全是空串）；
 * 2. 关键协议路径**确实**能从密文表里解出来（下标没写错）。
 *
 * 第 2 条特别重要：下标错位不会编译报错，只会在运行时静默拿到空串或别的路径，
 * 表现成「所有接口 404」。所以每个用到的下标都要有一条断言。
 */
public class SecureStringsTest {

    @Test
    public void roundTrip() {
        String[] samples = {
                "http://mobile.ztu.edu.cn",
                "/api/schedule/scheduleOfTerm",
                "https://jwxt.ztu.edu.cn",
                "/",
                "ztu",
        };
        for (String s : samples) {
            assertEquals(s, SecureStrings.decode(SecureStrings.encode(s)));
        }
    }

    @Test
    public void emptyAndNullAreSafe() {
        assertEquals("", SecureStrings.decode(null));
        assertEquals("", SecureStrings.decode(""));
        assertEquals("", SecureStrings.encode(null));
        assertEquals("", SecureStrings.encode(""));
    }

    @Test
    public void outOfRangeIndexReturnsEmpty() {
        // 越界不抛异常：宁可少一个 URL 也不能让 App 启动就崩
        assertEquals("", SecureStrings.s(-1));
        assertEquals("", SecureStrings.s(0));
        assertEquals("", SecureStrings.s(9999));
    }

    @Test
    public void hostsDecryptToExpectedValues() {
        assertEquals("http://mobile.ztu.edu.cn", SecureStrings.s(1));
        assertEquals("mobileapi_ydxy", SecureStrings.s(2));
        assertEquals("https://jwxt.ztu.edu.cn", SecureStrings.s(3));
        assertEquals("https://cas.ztu.edu.cn", SecureStrings.s(4));
        assertEquals("https://v3-api.china-qzxy.cn", SecureStrings.s(24));
        assertEquals("ztu", SecureStrings.s(34));
    }

    @Test
    public void endpointsDecryptToExpectedValues() {
        assertEquals("/open/security/asym/key", SecureStrings.s(7));
        assertEquals("/open/auth/login", SecureStrings.s(8));
        assertEquals("/api/schedule/scheduleOfTerm", SecureStrings.s(14));
        assertEquals("/api/grade/gradeList", SecureStrings.s(18));
        assertEquals("/settlement/recharge/package/list", SecureStrings.s(55));
        assertEquals("/settlement/recharge/pay/mode", SecureStrings.s(56));
        assertEquals("/settlement/alipay/recharge/balance", SecureStrings.s(58));
        // 1.9.4 修过的考试端点，别被改回 404 的那个
        assertEquals("/jwglxt/kwgl/kscx_cxXsksxxIndex.html", SecureStrings.s(42));
    }

    @Test
    public void domainConstantsDecryptToExpectedValues() {
        assertEquals("ztu.edu.cn", SecureStrings.s(43));
        assertEquals(".ztu.edu.cn", SecureStrings.s(44));
        assertEquals("jwxt.ztu.edu.cn", SecureStrings.s(45));
        assertEquals("cas.ztu.edu.cn", SecureStrings.s(46));
    }

    @Test
    public void ciphertextDoesNotContainPlaintext() {
        // 密文里若还能看出明文，说明根本没加密
        String cipher = SecureStrings.encode("/api/schedule/scheduleOfTerm");
        assertNotNull(cipher);
        assertFalse(cipher.contains("schedule"));
        assertFalse(cipher.contains("api"));
        assertTrue(cipher.length() > 8);
    }
}
