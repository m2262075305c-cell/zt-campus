package cn.ztu.campus.security;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * dex 指素材材（1.9.7）。
 *
 * 这里只钉两件确定的事：SHA-256 实现正确、占位识别正确。
 * 「自校验能否闭环」这件事不在测试范围——它在这个工程里是**不成立**的
 * （信息论限制，过程见 docs/VALIDATION.md §3.38），不做假测试来粉饰。
 */
public class DexDigestTest {

    @Test
    public void sha256MatchesKnownVector() {
        // 标准向量：空串
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
                DexDigest.sha256("".getBytes()));
        // 标准向量："abc"
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                DexDigest.sha256("abc".getBytes()));
    }

    @Test
    public void nullInputReturnsEmptyButEmptyArrayDoesNot() {
        // null = 读不到；空数组 = 合法的空内容，有确定的 SHA-256
        assertEquals("", DexDigest.sha256(null));
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
                DexDigest.sha256(new byte[0]));
    }

    @Test
    public void differentContentDifferentDigest() {
        byte[] a = {1, 2, 3};
        byte[] b = {1, 2, 4};
        assertNotEquals(DexDigest.sha256(a), DexDigest.sha256(b));
    }

    @Test
    public void outputIsLowercaseHex64() {
        String h = DexDigest.sha256(new byte[]{0x41});
        assertEquals(64, h.length());
        assertTrue(h, h.matches("[0-9a-f]{64}"));
    }

    @Test
    public void placeholderRecognition() {
        assertTrue(DexDigest.isPlaceholder("0".repeat(64)));
        assertTrue(DexDigest.isPlaceholder(""));
        assertTrue(DexDigest.isPlaceholder(null));
        assertFalse(DexDigest.isPlaceholder(
                "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"));
    }
}
