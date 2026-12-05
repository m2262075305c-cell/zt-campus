package cn.ztu.campus.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * 热水响应解析规则回归测试。
 *
 * <p>全部规则来自 quzhi-campus-third-party-4.0.0 源码。
 * 1.9.18 的热水解析几乎全错（端点、字段名、金额单位、data 类型），
 * 这里把每条规则钉死，防止再改回去。</p>
 */
public class HotWaterPolicyTest {

    /* ---------------- 成功判据（源码 QzxyLogin.kt 232） ---------------- */

    @Test
    public void successTrueWithoutErrorCodeIsOk() {
        assertNull(HotWaterPolicy.errorOf(obj("{\"success\":true,\"data\":{}}")));
    }

    @Test
    public void successTrueWithZeroErrorCodeIsOk() {
        assertNull(HotWaterPolicy.errorOf(obj("{\"success\":true,\"errorCode\":0,\"data\":{}}")));
    }

    @Test
    public void successFalseIsError() {
        String e = HotWaterPolicy.errorOf(obj("{\"success\":false,\"errorMessage\":\"账号已过期\"}"));
        assertNotNull(e);
        assertTrue(e.contains("账号已过期"));
    }

    @Test
    public void nonZeroErrorCodeIsError() {
        String e = HotWaterPolicy.errorOf(obj("{\"success\":true,\"errorCode\":1001,\"msg\":\"余额不足\"}"));
        assertNotNull(e);
        assertTrue(e.contains("余额不足"));
        assertTrue(e.contains("1001"));
    }

    @Test
    public void missingSuccessFieldIsError() {
        // 服务端没给 success 时不能当成功——否则解析空 data 会显示成"暂无数据"
        assertNotNull(HotWaterPolicy.errorOf(obj("{\"data\":[]}")));
    }

    @Test
    public void nullResponseIsError() {
        assertNotNull(HotWaterPolicy.errorOf(null));
    }

    @Test
    public void balanceUsesFormattedYuanBeforeMilliYuan() {
        assertEquals(4.52, HotWaterPolicy.balanceYuan(obj(
                "{\"data\":{\"accountRealMoneyStr\":\"4.52\",\"accountRealMoney\":0}}")), 0.0001);
        assertEquals(4.52, HotWaterPolicy.balanceYuan(obj(
                "{\"data\":{\"accountRealMoney\":4520}}")), 0.0001);
        assertEquals(4.52, HotWaterPolicy.balanceYuan(obj(
                "{\"data\":{\"wallet\":{\"accountMoneyStr\":\"¥4.52\"}}}")), 0.0001);
    }

    @Test
    public void missingBalanceIsUnknownNotZero() {
        assertNull(HotWaterPolicy.balanceYuan(obj("{\"data\":{}}")));
        assertNull(HotWaterPolicy.balanceYuan(null));
        assertEquals(0.0, HotWaterPolicy.balanceYuan(obj(
                "{\"data\":{\"accountRealMoneyStr\":\"0.00\"}}")), 0.0001);
    }

    /* ---------------- 账单（源码 ServerBills.kt） ---------------- */

    @Test
    public void billQueryIncludesYearAndZeroPaddedMonth() {
        assertEquals("2026-12", HotWaterPolicy.billQueryMonth(2026, 12));
        assertEquals("2027-01", HotWaterPolicy.billQueryMonth(2027, 1));
    }

    @Test(expected = IllegalArgumentException.class)
    public void billQueryRejectsInvalidMonth() {
        HotWaterPolicy.billQueryMonth(2026, 13);
    }

    @Test
    public void billDataMayBeArray() {
        JSONArray arr = HotWaterPolicy.billArray(obj("{\"success\":true,\"data\":[{\"consumeMoney\":\"1.50\"}]}"));
        assertNotNull(arr);
        assertEquals(1, arr.length());
    }

    @Test
    public void billDataMayBeObjectWithList() {
        JSONArray arr = HotWaterPolicy.billArray(obj("{\"success\":true,\"data\":{\"list\":[{\"x\":1}]}}"));
        assertNotNull(arr);
        assertEquals(1, arr.length());
    }

    @Test
    public void billDataMayBeObjectWithRecords() {
        JSONArray arr = HotWaterPolicy.billArray(obj("{\"success\":true,\"data\":{\"records\":[{\"x\":1}]}}"));
        assertNotNull(arr);
        assertEquals(1, arr.length());
    }

    @Test
    public void billItemMayWrapConsumeBillDto() {
        JSONObject row = obj("{\"consumeBillDTO\":{\"consumeMoney\":\"2.50\",\"consumeDate\":\"2026-07-01 10:00\"}}");
        JSONObject bill = HotWaterPolicy.billOf(row);
        assertNotNull(bill);
        assertEquals("2.50", HotWaterPolicy.text(bill, "consumeMoney"));
        assertEquals("2026-07-01 10:00", HotWaterPolicy.text(bill, "consumeDate"));
    }

    @Test
    public void billItemWithoutWrapperUsesItself() {
        JSONObject row = obj("{\"consumeMoney\":\"3.00\"}");
        assertEquals("3.00", HotWaterPolicy.text(HotWaterPolicy.billOf(row), "consumeMoney"));
    }

    @Test
    public void consumeMoneyIsYuanNotMilliYuan() {
        // 源码 parseAmount 用 movePointRight(3)，说明服务端给的是元。
        // 1.9.19 之前除了 1000，1.50 元会显示成 0.0015 元。
        assertEquals("1.50", HotWaterPolicy.amountYuan("1.50").toPlainString());
        assertEquals("28.80", HotWaterPolicy.amountYuan("28.80").toPlainString());
        assertEquals("0", HotWaterPolicy.amountYuan("0").toPlainString());
        assertNull(HotWaterPolicy.amountYuan(""));
        assertNull(HotWaterPolicy.amountYuan(null));
        assertNull(HotWaterPolicy.amountYuan("not-a-number"));
    }

    @Test
    public void billTotalUsesDecimalArithmeticAndRejectsUnknownAmounts() {
        JSONArray rows = new JSONArray();
        String[] amounts = {"0.10", "0.19", "3.10", "0.43", "0.26", "0.34", "0.36", "0.22"};
        for (String amount : amounts) {
            rows.put(obj("{\"consumeMoney\":\"" + amount + "\"}"));
        }
        assertEquals("5.00", HotWaterPolicy.billTotalYuan(rows).toPlainString());
        rows.put(obj("{\"consumeMoney\":\"\"}"));
        assertNull(HotWaterPolicy.billTotalYuan(rows));
    }

    /* ---------------- 消息（源码 ServerMessages.kt） ---------------- */

    @Test
    public void messageDataIsPlainArray() {
        JSONArray arr = HotWaterPolicy.messageArray(obj("{\"success\":true,\"data\":[{\"pushId\":\"7\"}]}"));
        assertNotNull(arr);
        assertEquals(1, arr.length());
    }

    @Test
    public void messageTitleFallsBackToDefault() {
        assertEquals("校园通知", HotWaterPolicy.messageTitle(obj("{\"pushId\":\"7\"}")));
        assertEquals("停水通知", HotWaterPolicy.messageTitle(obj("{\"pushTitle\":\"停水通知\"}")));
    }

    @Test
    public void messageUsesPushFieldsNotTitleFields() {
        // 1.9.19 用的是 title/createTime，源码是 pushTitle/pushTime
        JSONObject row = obj("{\"pushTitle\":\"A\",\"pushTime\":\"2026-07-01\",\"pushContent\":\"正文\"}");
        assertEquals("A", HotWaterPolicy.messageTitle(row));
        assertEquals("2026-07-01", HotWaterPolicy.text(row, "pushTime"));
        assertEquals("正文", HotWaterPolicy.text(row, "pushContent"));
    }

    /* ---------------- 充值档位（源码 RechargeProtocol.kt） ---------------- */

    @Test
    public void packageDataIsPlainArray() {
        JSONArray arr = HotWaterPolicy.packageArray(obj("{\"success\":true,\"data\":[{\"amount\":\"10\"}]}"));
        assertNotNull(arr);
        assertEquals(1, arr.length());
    }

    @Test
    public void packageBonusIgnoresZero() {
        assertEquals("", HotWaterPolicy.packageBonus(obj("{\"givenMoney\":\"0\"}")));
        assertEquals("", HotWaterPolicy.packageBonus(obj("{\"givenMoney\":\"\"}")));
        assertEquals("2", HotWaterPolicy.packageBonus(obj("{\"givenMoney\":\"2\"}")));
    }

    /* ---------------- 绑定校验（源码 NearbyDevicePayload.kt） ---------------- */

    @Test
    public void authoritativeCodeComesFromSnCode() {
        assertEquals("A1B2C3D4E5F6",
                HotWaterPolicy.authoritativeSnCode(obj("{\"snCode\":\"a1b2c3d4e5f6\"}")));
    }

    @Test
    public void authoritativeCodeFallsBackToDeviceSnCode() {
        assertEquals("A1B2C3D4E5F6",
                HotWaterPolicy.authoritativeSnCode(obj("{\"deviceSnCode\":\"A1B2C3D4E5F6\"}")));
    }

    @Test
    public void authoritativeCodeAbsentIsNull() {
        // 服务端没给兼容设备码就不能绑定——源码明确不许从广播地址推断
        assertNull(HotWaterPolicy.authoritativeSnCode(obj("{\"deviceName\":\"热水器\"}")));
        assertNull(HotWaterPolicy.authoritativeSnCode(null));
    }

    @Test
    public void deviceNameFallsBackToDefault() {
        assertEquals("校园热水器", HotWaterPolicy.deviceName(obj("{}")));
        assertEquals("三楼热水器", HotWaterPolicy.deviceName(obj("{\"deviceName\":\"三楼热水器\"}")));
    }

    @Test
    public void busyByOtherRequiresOwnerFalse() {
        assertTrue(HotWaterPolicy.isBusyByOther(obj(
                "{\"success\":false,\"errorCode\":307,\"data\":{\"isOwner\":false}}")));
        assertTrue(!HotWaterPolicy.isBusyByOther(obj(
                "{\"success\":false,\"errorCode\":307,\"data\":{\"isOwner\":true}}")));
    }

    @Test
    public void offlineUsesErrorCodeAndReportedState() {
        assertTrue(HotWaterPolicy.isOffline(obj("{\"success\":false,\"errorCode\":306}")));
        assertTrue(HotWaterPolicy.isOffline(obj("{\"success\":true,\"data\":{\"isOnline\":false}}")));
        assertTrue(!HotWaterPolicy.isOffline(obj("{\"success\":true,\"data\":{\"isOnline\":true}}")));
    }

    @Test
    public void openConfirmationMustMatchOrderAndState() {
        assertTrue(HotWaterPolicy.isOpenConfirmed(obj("{\"success\":true,\"errorCode\":0,"
                + "\"data\":{\"orderNo\":\"A\",\"state\":1,\"result\":0}}"), "A"));
        assertTrue(!HotWaterPolicy.isOpenConfirmed(obj("{\"success\":true,\"errorCode\":0,"
                + "\"data\":{\"orderNo\":\"B\",\"state\":1,\"result\":0}}"), "A"));
        assertTrue(!HotWaterPolicy.isOpenConfirmed(obj("{\"success\":true,"
                + "\"data\":{\"orderNo\":\"A\",\"state\":1,\"result\":0}}"), "A"));
    }

    @Test
    public void consumptionSupportsYuanMilliYuanAndZero() {
        assertEquals(0.35, HotWaterPolicy.consumptionYuan(obj("{\"success\":true,"
                + "\"errorCode\":0,\"data\":{\"consumeMoneyStr\":\"0.35\"}}")), 0.0001);
        assertEquals(1.25, HotWaterPolicy.consumptionYuan(obj("{\"success\":true,"
                + "\"errorCode\":0,\"data\":{\"consumeMoney\":1250}}")), 0.0001);
        assertEquals(0.0, HotWaterPolicy.consumptionYuan(obj("{\"success\":true,"
                + "\"errorCode\":0,\"data\":{\"consumeMoneyStr\":\"0\"}}")), 0.0001);
        assertNull(HotWaterPolicy.consumptionYuan(obj("{\"success\":true,\"errorCode\":0,\"data\":{}}")));
    }

    /* ---------------- 工具 ---------------- */

    private static JSONObject obj(String json) {
        try {
            return new JSONObject(json);
        } catch (Exception e) {
            throw new IllegalArgumentException(e);
        }
    }
}
