package cn.ztu.campus.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * 敏感值打码（1.9.5）。
 *
 * 打码函数看着琐碎，但它守的是「诊断/日志里不能出现可用凭据」这条线：
 * 只要有一段原样透出，前面所有加密落盘的工作都白做。所以把行为钉死。
 */
public class SecretMaskTest {

    @Test
    public void nullAndBlankAreReportedAsEmpty() {
        assertEquals("(空)", SecretMask.of(null));
        assertEquals("(空)", SecretMask.of(""));
        assertEquals("(空)", SecretMask.of("   "));
    }

    @Test
    public void longSecretKeepsOnlyHeadAndTail() {
        String raw = "A4F8CF1ED847D649ACE2851655E0C0662343CCF7";
        String masked = SecretMask.of(raw);
        // 首 4 + 尾 2 保留可辨识度
        assertTrue(masked, masked.startsWith("A4F8"));
        assertTrue(masked, masked.endsWith("F7(40B)"));
        // 中段必须消失：否则打码没意义
        assertFalse(masked, masked.contains("D847D649ACE28516"));
    }

    @Test
    public void shortSecretIsFullyHidden() {
        String masked = SecretMask.of("abc12345");
        assertEquals("***( 8B)", masked);
        assertFalse(masked, masked.contains("abc"));
    }

    @Test
    public void byteCountIsUtf8Based() {
        // 4 个汉字 = 12 字节；长度不足 8 字符走全隐藏分支
        assertEquals("***( 12B)", SecretMask.of("临时密钥"));
    }

    @Test
    public void maskedLengthDoesNotLeakRealLength() {
        String a = SecretMask.of("0123456789abcdef0123456789abcdef");   // 32B
        String b = SecretMask.of("0123456789abcdef0123456789abcdefEXTRA"); // 37B
        // 长度信息保留在括号里（这是排错需要的），但串体本身不含密钥内容
        assertFalse(a.contains("cdef0123"));
        assertFalse(b.contains("cdef0123"));
        assertTrue(a.endsWith("(32B)"));
        assertTrue(b.endsWith("(37B)"));
    }
}
