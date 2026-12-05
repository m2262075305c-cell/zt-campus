package cn.ztu.campus.update;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * 版本比较逻辑（1.9.14）。
 *
 * 这里必须用单测钉死，因为「字符串比较」在这类场景会给出致命错判：
 *   字典序下 "1.9.9" > "1.9.10"，用户会永远收不到 1.9.10 的更新提示。
 */
public class UpdateCheckerTest {

    // ── isNewer ──────────────────────────────────────────────

    @Test
    public void patchLevelIsNumericNotLexical() {
        // 核心回归：字符串比较会在这里得出 false
        assertTrue(VersionCompare.isNewer("1.9.10", "1.9.9"));
        assertTrue(VersionCompare.isNewer("1.10.0", "1.9.99"));
        assertTrue(VersionCompare.isNewer("2.0.0", "1.99.99"));
    }

    @Test
    public void sameOrOlderIsNotNewer() {
        assertFalse(VersionCompare.isNewer("1.9.13", "1.9.13"));
        assertFalse(VersionCompare.isNewer("1.9.12", "1.9.13"));
        assertFalse(VersionCompare.isNewer("1.8.99", "1.9.0"));
    }

    @Test
    public void missingSegmentsCountAsZero() {
        assertTrue(VersionCompare.isNewer("1.9.14", "1.9"));
        assertFalse(VersionCompare.isNewer("1.9", "1.9.0"));
        assertTrue(VersionCompare.isNewer("1.9.1", "1.9"));
    }

    @Test
    public void handlesEmptyAndNull() {
        assertFalse(VersionCompare.isNewer("", "1.9.13"));
        assertFalse(VersionCompare.isNewer(null, "1.9.13"));
        assertTrue(VersionCompare.isNewer("1.9.13", ""));
        assertTrue(VersionCompare.isNewer("1.9.13", null));
    }

    @Test
    public void garbledSegmentsTreatedAsZero() {
        // 远端 tag 写错时不能让比较抛异常，最坏情况是「不提示更新」
        assertFalse(VersionCompare.isNewer("1.x.13", "1.9.13"));
        assertTrue(VersionCompare.isNewer("1.9.13", "1.x.13"));
    }

    // ── normalizeVersion ─────────────────────────────────────

    @Test
    public void extractsVersionFromTag() {
        assertEquals("1.9.14", VersionCompare.normalize("v1.9.14"));
        assertEquals("1.9.14", VersionCompare.normalize("1.9.14"));
        assertEquals("1.9.14", VersionCompare.normalize("release-1.9.14"));
        assertEquals("1.9.14", VersionCompare.normalize("昭院通 v1.9.14 正式版"));
        assertEquals("2.0", VersionCompare.normalize("v2.0"));
    }

    @Test
    public void normalizeReturnsEmptyForGarbage() {
        assertEquals("", VersionCompare.normalize(""));
        assertEquals("", VersionCompare.normalize(null));
        assertEquals("", VersionCompare.normalize("latest"));
    }

    // ── 组合：真实发布场景 ────────────────────────────────────

    @Test
    public void realReleaseScenario() {
        String tag = "v1.9.14";
        String remote = VersionCompare.normalize(tag);
        // 当前 1.9.13 的用户应当收到提示
        assertTrue(VersionCompare.isNewer(remote, "1.9.13"));
        // 已经是 1.9.14 的用户不该再被提示
        assertFalse(VersionCompare.isNewer(remote, "1.9.14"));
    }

    @Test
    public void nineteenCanDiscoverTwentyAndTwentyOne() {
        assertTrue(VersionCompare.isNewer(
                VersionCompare.normalize("v1.9.20"), "1.9.19"));
        assertTrue(VersionCompare.isNewer(
                VersionCompare.normalize("v1.9.21"), "1.9.20"));
        assertFalse(VersionCompare.isNewer("1.9.21", "1.9.21"));
    }

    @Test
    public void futureTwoDigitPatchStillWorks() {
        // 1.9.9 → 1.9.10 → 1.9.11 … 直到 1.9.100 都要正常
        assertTrue(VersionCompare.isNewer("1.9.100", "1.9.99"));
        assertTrue(VersionCompare.isNewer("1.9.99", "1.9.10"));
    }
}
