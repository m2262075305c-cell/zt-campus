package cn.ztu.campus.data;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import cn.ztu.campus.net.JwxtSyncPolicy;

public class JwxtSyncPolicyTest {
    @Test public void lightSyncWaitsSixHours() {
        long now = 1000000000L;
        assertTrue(JwxtSyncPolicy.shouldLight(0, now, false));
        assertFalse(JwxtSyncPolicy.shouldLight(now - 5L * 60 * 60 * 1000, now, false));
        assertTrue(JwxtSyncPolicy.shouldLight(now - 7L * 60 * 60 * 1000, now, false));
    }

    @Test public void failureUsesShortCooldown() {
        long now = 1000000000L;
        assertFalse(JwxtSyncPolicy.shouldLight(now - 60 * 1000, now, true));
        assertTrue(JwxtSyncPolicy.shouldLight(now - 11L * 60 * 1000, now, true));
    }

    @Test public void fullSyncWaitsOneDay() {
        long now = 1000000000L;
        assertTrue(JwxtSyncPolicy.shouldFull(0, now));
        assertFalse(JwxtSyncPolicy.shouldFull(now - 23L * 60 * 60 * 1000, now));
        assertTrue(JwxtSyncPolicy.shouldFull(now - 25L * 60 * 60 * 1000, now));
    }

    @Test public void keepAliveEvery45Minutes() {
        long now = 1000000000L;
        assertTrue(JwxtSyncPolicy.shouldKeepAlive(0, now));
        assertFalse(JwxtSyncPolicy.shouldKeepAlive(now - 30L * 60 * 1000, now));
        assertTrue(JwxtSyncPolicy.shouldKeepAlive(now - 46L * 60 * 1000, now));
    }
}
