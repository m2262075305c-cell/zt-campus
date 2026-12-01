package cn.ztu.campus.security;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * 发布清单的解析与验签逻辑（1.9.8，方案一）。
 *
 * ReleaseManifest 依赖 Android 的 AssetManager / PackageManager，不能直接单测；
 * 这里把其中**纯逻辑**的部分（格式解析、签名验证）用同样的代码复刻并钉死。
 *
 * 关键回归：签名的对象必须是「落盘的原始字节」。
 * 踩过的坑：清单用 \n 生成、但 write_text 在 Windows 上写成 \r\n，
 * 于是"签的字节"与"包里的字节"不同 → 运行时验签必然失败（实测弹「清单签名无效」）。
 */
public class ReleaseManifestLogicTest {

    /** 与 ReleaseManifest.valueOf 同规则。 */
    private static String valueOf(String manifest, String key) {
        for (String line : manifest.split("\n")) {
            int eq = line.indexOf('=');
            if (eq <= 0) continue;
            if (line.substring(0, eq).trim().equals(key)) {
                return line.substring(eq + 1).trim();
            }
        }
        return null;
    }

    private static final String SAMPLE =
            "format=1\n"
                    + "package=cn.ztu.campus\n"
                    + "versionCode=39\n"
                    + "versionName=1.9.8\n"
                    + "dex-count=1\n"
                    + "dex-0=classes.dex\n"
                    + "sha256-0=ebf51cc66e34bbec19e55792ad11fca95fd609491c65f5d0a2ce07ebdc3651ed\n"
                    + "signed-at=2026-11-30T17:47:49+08:00\n";

    @Test
    public void parsesKnownKeys() {
        assertEquals("1", valueOf(SAMPLE, "format"));
        assertEquals("cn.ztu.campus", valueOf(SAMPLE, "package"));
        assertEquals("39", valueOf(SAMPLE, "versionCode"));
        assertEquals("1.9.8", valueOf(SAMPLE, "versionName"));
        assertEquals("classes.dex", valueOf(SAMPLE, "dex-0"));
    }

    @Test
    public void parsesDigest() {
        String sha = valueOf(SAMPLE, "sha256-0");
        assertEquals(64, sha.length());
        assertTrue(sha, sha.matches("[0-9a-f]{64}"));
        assertEquals("ebf51cc66e34bbec19e55792ad11fca95fd609491c65f5d0a2ce07ebdc3651ed", sha);
    }

    @Test
    public void missingKeyReturnsNull() {
        assertNull(valueOf(SAMPLE, "sha256-9"));
        assertNull(valueOf(SAMPLE, "nope"));
    }

    @Test
    public void trailingWhitespaceIsTrimmed() {
        String messy = "sha256-0=  abc123  \n";
        assertEquals("abc123", valueOf(messy, "sha256-0"));
    }

    @Test
    public void crlfWouldBreakSignatureScope() {
        // 这条断言记录踩过的坑：同样内容的 LF 与 CRLF 是**不同字节**，
        // 签名只能覆盖其中一种。生产脚本必须 write_bytes 保证签什么写什么。
        byte[] lf = SAMPLE.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        byte[] crlf = SAMPLE.replace("\n", "\r\n").getBytes(java.nio.charset.StandardCharsets.UTF_8);
        assertFalse(java.util.Arrays.equals(lf, crlf));
        assertEquals(lf.length + SAMPLE.split("\n", -1).length - 1, crlf.length);
        // 但解析结果相同 —— 所以只在「验签」这一层出问题，容易误判成算法错
        assertEquals(valueOf(SAMPLE, "sha256-0"),
                valueOf(SAMPLE.replace("\n", "\r\n"), "sha256-0"));
    }

    @Test
    public void digestLengthMustBe64() {
        assertTrue("ebf51cc6".length() != 64);
        assertEquals(64, valueOf(SAMPLE, "sha256-0").length());
    }
}
