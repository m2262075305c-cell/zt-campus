package cn.ztu.campus.update;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.junit.Test;

/** 下载镜像白名单与 Release 摘要校验规则。 */
public class DownloadPolicyTest {
    private static final String OFFICIAL =
            "https://github.com/m2262075305c-cell/zt-campus/releases/download/v1.9.22/app.apk";
    private static final String DIGEST =
            "59fb86ab4207985cc54576af324367bbc98e4279bef63dfa10369912bb281ec3";

    @Test
    public void normalizesGithubDigest() {
        assertEquals(DIGEST, DownloadPolicy.normalizeSha256(" SHA256:" + DIGEST.toUpperCase() + " "));
        assertEquals(DIGEST, DownloadPolicy.normalizeSha256(DIGEST));
    }

    @Test
    public void rejectsMalformedDigest() {
        assertEquals("", DownloadPolicy.normalizeSha256(null));
        assertEquals("", DownloadPolicy.normalizeSha256(""));
        assertEquals("", DownloadPolicy.normalizeSha256("sha256:1234"));
        assertEquals("", DownloadPolicy.normalizeSha256(DIGEST.substring(0, 63) + "g"));
        assertEquals("", DownloadPolicy.normalizeSha256("md5:" + DIGEST));
    }

    @Test
    public void onlyOfficialGithubUrlsGetMirrors() {
        assertTrue(DownloadPolicy.mirrorUrls(OFFICIAL).size() >= 3);
        assertEquals("https://ghfast.top/" + OFFICIAL, DownloadPolicy.mirrorUrl(OFFICIAL));
        assertTrue(DownloadPolicy.mirrorUrls("http://github.com/a/b.apk").isEmpty());
        assertTrue(DownloadPolicy.mirrorUrls("https://example.com/a.apk").isEmpty());
        assertTrue(DownloadPolicy.mirrorUrls(null).isEmpty());
    }

    @Test
    public void fallbackOrderIsStable() {
        List<String> mirrors = DownloadPolicy.mirrorUrls(OFFICIAL);
        assertEquals("https://ghfast.top/" + OFFICIAL, mirrors.get(0));
        assertEquals("https://gh-proxy.com/" + OFFICIAL, mirrors.get(1));
        assertEquals("https://gh.llkk.cc/" + OFFICIAL, mirrors.get(2));
    }

    @Test
    public void mirrorRequiresAValidReleaseDigest() {
        assertTrue(DownloadPolicy.canUseMirror(OFFICIAL, "sha256:" + DIGEST));
        assertFalse(DownloadPolicy.canUseMirror(OFFICIAL, ""));
        assertFalse(DownloadPolicy.canUseMirror(OFFICIAL, "not-a-digest"));
        assertFalse(DownloadPolicy.canUseMirror("https://example.com/a.apk", DIGEST));
    }
}
