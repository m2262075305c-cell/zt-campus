package cn.ztu.campus.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import cn.ztu.campus.yuketang.YuketangLoginPolicy;

public class YuketangLoginPolicyTest {
    @Test
    public void validatesPhoneWithoutKeepingFormatting() {
        assertTrue(YuketangLoginPolicy.isPhone("13800138000"));
        assertTrue(YuketangLoginPolicy.isPhone(" 13800138000 "));
        assertFalse(YuketangLoginPolicy.isPhone("23800138000"));
        assertFalse(YuketangLoginPolicy.isPhone("1380013800"));
        assertFalse(YuketangLoginPolicy.isPhone("138-0013-8000"));
        assertFalse(YuketangLoginPolicy.isPhone(null));
    }

    @Test
    public void validatesEmailAndAccount() {
        assertTrue(YuketangLoginPolicy.isEmail("student@example.com"));
        assertTrue(YuketangLoginPolicy.isAccount("student@example.com"));
        assertFalse(YuketangLoginPolicy.isEmail("student@example"));
        assertFalse(YuketangLoginPolicy.isAccount("student"));
    }

    @Test
    public void validatesSixDigitSmsCode() {
        assertTrue(YuketangLoginPolicy.isSmsCode("123456"));
        assertFalse(YuketangLoginPolicy.isSmsCode("12345"));
        assertFalse(YuketangLoginPolicy.isSmsCode("1234567"));
        assertFalse(YuketangLoginPolicy.isSmsCode("12a456"));
    }

    @Test
    public void selectsProtocolLoginType() {
        assertEquals(1, YuketangLoginPolicy.passwordLoginType("13800138000"));
        assertEquals(2, YuketangLoginPolicy.passwordLoginType("student@example.com"));
    }
}
