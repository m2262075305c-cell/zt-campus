package cn.ztu.campus.security;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ProtectionPolicyTest {
    @Test
    public void fullyVerifiedReleaseIsAllowed() {
        assertTrue(validRelease().allowed);
    }

    @Test
    public void debugBuildKeepsNormalDebugging() {
        ProtectionPolicy.Result result = ProtectionPolicy.evaluate(true,
                false, false, false, false, true, true, 123);
        assertTrue(result.allowed);
    }

    @Test
    public void unknownOrMismatchedSignatureIsBlocked() {
        assertFalse(ProtectionPolicy.evaluate(false,
                false, false, true, true, false, false, 0).allowed);
        assertFalse(ProtectionPolicy.evaluate(false,
                true, false, true, true, false, false, 0).allowed);
    }

    @Test
    public void missingOrUnverifiedManifestIsBlocked() {
        assertFalse(ProtectionPolicy.evaluate(false,
                true, true, false, false, false, false, 0).allowed);
        assertFalse(ProtectionPolicy.evaluate(false,
                true, true, true, false, false, false, 0).allowed);
    }

    @Test
    public void debuggableReleaseIsBlocked() {
        assertFalse(ProtectionPolicy.evaluate(false,
                true, true, true, true, true, false, 0).allowed);
    }

    @Test
    public void attachedDebuggerIsBlocked() {
        assertFalse(ProtectionPolicy.evaluate(false,
                true, true, true, true, false, true, 0).allowed);
    }

    @Test
    public void tracerPidOnlyBlocksPositiveValues() {
        assertFalse(ProtectionPolicy.evaluate(false,
                true, true, true, true, false, false, 42).allowed);
        assertTrue(ProtectionPolicy.evaluate(false,
                true, true, true, true, false, false, 0).allowed);
        assertTrue(ProtectionPolicy.evaluate(false,
                true, true, true, true, false, false, -1).allowed);
    }

    @Test
    public void blockedResultAlwaysExplainsWhatToDo() {
        ProtectionPolicy.Result result = ProtectionPolicy.evaluate(false,
                false, false, false, false, true, true, 42);
        assertFalse(result.allowed);
        assertTrue(result.message != null && !result.message.trim().isEmpty());
    }

    private static ProtectionPolicy.Result validRelease() {
        return ProtectionPolicy.evaluate(false,
                true, true, true, true, false, false, 0);
    }
}
