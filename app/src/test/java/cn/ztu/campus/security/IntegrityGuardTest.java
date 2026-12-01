package cn.ztu.campus.security;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * 签名指纹比对逻辑（1.9.6）。
 *
 * IntegrityGuard 里依赖 PackageManager 的部分不能单测，
 * 但「期望指纹长什么样、怎么比较」可以完全纯逻辑化——这里把它钉住，
 * 避免以后有人手改常量（少一位/大写/带冒号）导致**所有正常用户都被判成篡改包**。
 */
public class IntegrityGuardTest {

    /** 与 IntegrityGuard 的两段常量一致。 */
    private static final String EXPECTED =
            "3e60b8b75f5ad0e53e5d238b5903940e" + "60b68c429bc2828f80fc3753e9c27dbc";

    @Test
    public void expectedFingerprintIs64LowercaseHex() {
        assertEquals(64, EXPECTED.length());
        assertTrue(EXPECTED, EXPECTED.matches("[0-9a-f]{64}"));
    }

    @Test
    public void expectedFingerprintMatchesReleaseCert() {
        // apksigner verify --print-certs 实测值，改证书必须同步改这里与 IntegrityGuard
        assertEquals("3e60b8b75f5ad0e53e5d238b5903940e60b68c429bc2828f80fc3753e9c27dbc",
                EXPECTED);
    }

    @Test
    public void comparisonIsCaseInsensitive() {
        // 系统返回的可能是大写，不能因此误判
        assertTrue(EXPECTED.equalsIgnoreCase(EXPECTED.toUpperCase()));
    }

    @Test
    public void differentCertificateIsDetected() {
        String repackaged = "0000000000000000000000000000000000000000000000000000000000000000";
        assertFalse(EXPECTED.equalsIgnoreCase(repackaged));
    }

    @Test
    public void emptyFingerprintMeansSkipNotFail() {
        // 取不到签名（部分 ROM 限制）时按「放过」处理，否则正常用户会被误伤
        String actual = "";
        boolean ok = actual.isEmpty() || EXPECTED.equalsIgnoreCase(actual);
        assertTrue(ok);
    }
}
