package cn.ztu.campus.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class LoginInputPolicyTest {
    @Test public void validatesPhoneWithoutGuessingIdentity() {
        assertTrue(LoginInputPolicy.isPhone("13800138000"));
        assertTrue(LoginInputPolicy.isPhone(" 13800138000 "));
        assertFalse(LoginInputPolicy.isPhone("202514090116"));
        assertFalse(LoginInputPolicy.isPhone("1380013800"));
        assertFalse(LoginInputPolicy.isPhone("1380013800x"));
    }

    @Test public void acceptsSchoolSmsCodeLengths() {
        assertTrue(LoginInputPolicy.isSmsCode("1234"));
        assertTrue(LoginInputPolicy.isSmsCode("123456"));
        assertTrue(LoginInputPolicy.isSmsCode("12345678"));
        assertFalse(LoginInputPolicy.isSmsCode("123"));
        assertFalse(LoginInputPolicy.isSmsCode("12345a"));
    }

    @Test public void countdownRoundsUpAndStopsAtZero() {
        assertEquals(60, LoginInputPolicy.remainingSeconds(1000, 60001));
        assertEquals(1, LoginInputPolicy.remainingSeconds(1000, 1001));
        assertEquals(0, LoginInputPolicy.remainingSeconds(2000, 1000));
        assertEquals("获取验证码", LoginInputPolicy.sendButtonText(0));
        assertEquals("59 秒后重发", LoginInputPolicy.sendButtonText(59));
    }
}
