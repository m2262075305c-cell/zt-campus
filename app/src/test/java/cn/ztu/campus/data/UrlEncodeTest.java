package cn.ztu.campus.data;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import cn.ztu.campus.net.UrlEncode;

/**
 * URL 编码兼容层回归测试。
 *
 * <p>钉死 1.9.19 的 P0 崩溃：{@code URLEncoder.encode(String, Charset)} 是 API 33 才有的
 * 重载，在 Android 12（API 31）上抛 {@code NoSuchMethodError}，而它写在
 * {@code ApiConfig.JWXT_SSO_URL} 静态字段里，导致点图标秒退。</p>
 *
 * <p>本测试在纯 JVM（Java 17）上跑。Java 17 里那个 Charset 重载是存在的，
 * 所以这里测的是「UrlEncode.encode 产出与标准 UTF-8 编码一致」，
 * 保证修复没改变编码语义；兼容性由「源码里不出现该重载」的静态检查保证。</p>
 */
public class UrlEncodeTest {

    @Test
    public void encodesUtf8AsExpected() {
        // CAS 服务参数里会有 https:// 和中文，都要正确编码
        assertEquals("https%3A%2F%2Fjwxt.ztu.edu.cn%2Fsso%2Flyiotlogin",
                UrlEncode.encode("https://jwxt.ztu.edu.cn/sso/lyiotlogin"));
    }

    @Test
    public void encodesChineseCharacters() {
        String out = UrlEncode.encode("中文测试");
        // UTF-8 每个汉字 3 字节，每字节一个 %XX
        assertEquals("%E4%B8%AD%E6%96%87%E6%B5%8B%E8%AF%95", out);
    }

    @Test
    public void encodesQuerySeparators() {
        // 教务表单：xnm=2026-2027&xqm=1
        assertEquals("xnm%3D2026-2027%26xqm%3D1", UrlEncode.encode("xnm=2026-2027&xqm=1"));
    }

    @Test
    public void nullBecomesEmpty() {
        assertEquals("", UrlEncode.encode(null));
        assertEquals("", UrlEncode.encode(""));
    }

    @Test
    public void spacesBecomePlus() {
        // application/x-www-form-urlencoded 语义：空格 -> +
        assertEquals("a+b", UrlEncode.encode("a b"));
    }
}
