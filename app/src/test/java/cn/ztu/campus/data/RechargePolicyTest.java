package cn.ztu.campus.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

import java.util.List;

import cn.ztu.campus.net.HotWaterConfig;

public class RechargePolicyTest {
    @Test
    public void amountsUseExactYuanAndRejectInvalidValues() {
        assertEquals("10.5", RechargePolicy.normalizeAmount("010.50"));
        assertEquals("10", RechargePolicy.normalizeAmount("10.00"));
        String[] invalid = {null, "0", "-1", "+10", "1e3", "0.001", "10000.01", "NaN"};
        for (String value : invalid) assertNull(RechargePolicy.normalizeAmount(value));
    }

    @Test
    public void orderUsesReferenceSignature() {
        HotWaterConfig config = config();
        assertEquals("a3a9e08d4d5e3a312f91fa3524eb7316",
                RechargePolicy.orderSignature(config, "10.00"));
        config.projectId = 5;
        config.userId = 6;
        config.accountId = 7;
        config.snCode = "AABBCCDDEEFF";
        assertEquals("a3a9e08d4d5e3a312f91fa3524eb7316",
                RechargePolicy.orderSignature(config, "10"));
        config.loginCode = "rotated";
        assertFalse("a3a9e08d4d5e3a312f91fa3524eb7316".equals(
                RechargePolicy.orderSignature(config, "10")));
    }

    @Test
    public void onlyEnabledAlipayAndValidPackagesAreAvailable() {
        assertTrue(RechargePolicy.options(obj(
                "{\"success\":true,\"data\":{\"payWay\":[2,\"26\"]}}")).alipayEnabled);
        assertFalse(RechargePolicy.options(obj(
                "{\"success\":true,\"data\":{\"payWay\":[\"26\"]}}")).alipayEnabled);
        List<RechargePolicy.RechargePackage> packages = RechargePolicy.packages(obj(
                "{\"success\":true,\"data\":["
                        + "{\"typeId\":1,\"amount\":10.0,\"givenMoney\":2.5},"
                        + "{\"typeId\":2,\"amount\":null},"
                        + "{\"typeId\":3,\"amount\":\"1e3\"},"
                        + "{\"typeId\":4,\"amount\":0},{\"amount\":20},"
                        + "{\"typeId\":1,\"amount\":30}]}"));
        assertEquals(1, packages.size());
        assertEquals("10", packages.get(0).amount);
        assertEquals("2.5", packages.get(0).bonus);
    }

    @Test
    public void signedOrderPassesUnchangedAndInvalidResponsesCannotLaunch() {
        String info = "app_id=test&sign=a%2Bb%3D&biz_content=%7B%7D";
        assertEquals(info, RechargePolicy.orderInfo(obj(
                "{\"success\":true,\"data\":\"" + info + "\"}")));
        assertEquals(info, RechargePolicy.orderInfo(obj(
                "{\"success\":true,\"data\":{\"orderInfo\":\"" + info + "\"}}")));
        String[] invalid = {
                "{\"success\":false,\"errorCode\":170,\"errorMessage\":\"签名错误\",\"data\":\"sign=x\"}",
                "{\"success\":true,\"errorCode\":170,\"data\":\"sign=x\"}",
                "{\"success\":true,\"data\":\"https://example.com/?sign=x\"}",
                "{\"success\":true,\"data\":null}"
        };
        for (String value : invalid) {
            boolean rejected = false;
            try {
                RechargePolicy.orderInfo(obj(value));
            } catch (IllegalArgumentException expected) {
                rejected = true;
            }
            assertTrue(rejected);
        }
    }

    @Test
    public void paymentResultNeverTreatsUnknownAsSuccess() {
        assertTrue(RechargePolicy.paymentMessage("9000").contains("成功"));
        assertTrue(RechargePolicy.paymentMessage("6001").contains("取消"));
        for (String code : new String[]{"8000", "6002", "6004", null}) {
            assertFalse(RechargePolicy.paymentMessage(code).contains("支付成功"));
        }
    }

    private static HotWaterConfig config() {
        HotWaterConfig config = new HotWaterConfig();
        config.projectId = 1;
        config.userId = 2;
        config.accountId = 3;
        config.loginCode = "test-session";
        config.telephone = "test-phone";
        return config;
    }

    private static JSONObject obj(String value) {
        try {
            return new JSONObject(value);
        } catch (Exception error) {
            throw new IllegalArgumentException(error);
        }
    }
}
