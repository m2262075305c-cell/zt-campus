package cn.ztu.campus.data;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** 会话静默续期判定逻辑：失效码识别、冷却节流、新鲜窗口与前置条件。 */
public class SessionRenewalPolicyTest {

    @Test
    public void expiredCodesAreRecognized() {
        assertTrue(SessionRenewalPolicy.isSessionExpired("1000"));
        assertTrue(SessionRenewalPolicy.isSessionExpired("0006"));
    }

    @Test
    public void otherCodesDoNotTriggerRenewal() {
        assertFalse(SessionRenewalPolicy.isSessionExpired(null));
        assertFalse(SessionRenewalPolicy.isSessionExpired(""));
        assertFalse(SessionRenewalPolicy.isSessionExpired("0"));
        assertFalse(SessionRenewalPolicy.isSessionExpired("0001"));
        assertFalse(SessionRenewalPolicy.isSessionExpired("3103"));
        assertFalse(SessionRenewalPolicy.isSessionExpired("100"));
        assertFalse(SessionRenewalPolicy.isSessionExpired("10000"));
    }

    @Test
    public void canAttemptRequiresAllPreconditions() {
        assertTrue(SessionRenewalPolicy.canAttempt(true, true, true, true));
        assertFalse(SessionRenewalPolicy.canAttempt(false, true, true, true));
        assertFalse(SessionRenewalPolicy.canAttempt(true, false, true, true));
        assertFalse(SessionRenewalPolicy.canAttempt(true, true, false, true));
        assertFalse(SessionRenewalPolicy.canAttempt(true, true, true, false));
    }

    @Test
    public void cooldownAllowsFirstAttempt() {
        assertTrue(SessionRenewalPolicy.cooldownElapsed(1000L, 0L, 60_000L));
        assertTrue(SessionRenewalPolicy.cooldownElapsed(1000L, -5L, 60_000L));
    }

    @Test
    public void cooldownBlocksUntilIntervalPasses() {
        long attempt = 10_000L;
        assertFalse(SessionRenewalPolicy.cooldownElapsed(attempt + 1, attempt, 60_000L));
        assertFalse(SessionRenewalPolicy.cooldownElapsed(attempt + 59_999L, attempt, 60_000L));
        assertTrue(SessionRenewalPolicy.cooldownElapsed(attempt + 60_000L, attempt, 60_000L));
        assertTrue(SessionRenewalPolicy.cooldownElapsed(attempt + 120_000L, attempt, 60_000L));
    }

    @Test
    public void freshWindowOnlyAfterSuccess() {
        assertFalse(SessionRenewalPolicy.isFresh(5_000L, 0L, 30_000L));
        assertTrue(SessionRenewalPolicy.isFresh(5_000L, 1_000L, 30_000L));
        assertFalse(SessionRenewalPolicy.isFresh(31_000L, 1_000L, 30_000L));
        assertTrue(SessionRenewalPolicy.isFresh(30_999L, 1_000L, 30_000L));
    }

    @Test
    public void negativeIntervalsDisableThemselves() {
        assertFalse(SessionRenewalPolicy.cooldownElapsed(100L, 0L, -1L));
        assertFalse(SessionRenewalPolicy.isFresh(100L, 50L, -1L));
    }
}
