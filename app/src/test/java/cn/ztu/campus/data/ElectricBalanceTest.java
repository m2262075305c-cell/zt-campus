package cn.ztu.campus.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.List;

import cn.ztu.campus.electric.ElectricBalance;
import cn.ztu.campus.electric.ElectricProtocol;
import cn.ztu.campus.electric.ElectricRecord;

/**
 * 电费余额解析的回归测试。
 *
 * <p>核心保护的是<b>「缺数据显示 — 而不是 0」</b>这条规则：
 * 余额显示成 0 会让用户以为欠费断电，属于错误信息，比不显示更糟。
 */
public class ElectricBalanceTest {

    private static JSONObject json(String text) throws Exception {
        return new JSONObject(text);
    }

    @Test
    public void parsesFullBalance() throws Exception {
        ElectricBalance b = ElectricBalance.fromJson(json(
                "{\"roomId\":\"302\",\"roomName\":\"1号楼302\",\"terminalName\":\"电表A\","
                        + "\"terminalGuid\":\"tg-1\",\"electricBalance\":25.5,"
                        + "\"electricBatteryPower\":51.0,\"rate\":0.5,\"chargeTimes\":3}"));
        assertEquals("302", b.roomId);
        assertEquals("1号楼302", b.roomName);
        assertEquals("tg-1", b.terminalGuid);
        assertEquals(25.5, b.balance, 0.001);
        assertEquals(51.0, b.batteryPower, 0.001);
        assertEquals(0.5, b.rate, 0.001);
        assertEquals(3, b.chargeTimes);
        assertTrue(b.hasBalance());
        assertEquals("25.50", b.balanceText());
    }

    @Test
    public void nullBalanceShowsDashNotZero() throws Exception {
        ElectricBalance b = ElectricBalance.fromJson(json(
                "{\"roomId\":\"302\",\"electricBalance\":null}"));
        assertFalse(b.hasBalance());
        assertEquals("—", b.balanceText());
    }

    @Test
    public void missingBalanceShowsDash() throws Exception {
        ElectricBalance b = ElectricBalance.fromJson(json("{\"roomId\":\"302\"}"));
        assertFalse(b.hasBalance());
        assertEquals("—", b.balanceText());
    }

    @Test
    public void emptyStringBalanceShowsDash() throws Exception {
        ElectricBalance b = ElectricBalance.fromJson(json("{\"electricBalance\":\"\"}"));
        assertFalse(b.hasBalance());
        assertEquals("—", b.balanceText());
    }

    @Test
    public void stringNumberIsParsed() throws Exception {
        // 服务端有的接口给字符串
        ElectricBalance b = ElectricBalance.fromJson(json("{\"electricBalance\":\"12.34\"}"));
        assertEquals(12.34, b.balance, 0.001);
    }

    @Test
    public void zeroBalanceIsRealValue() throws Exception {
        // 0 是真的 0（欠费），必须原样显示，不能当成缺失
        ElectricBalance b = ElectricBalance.fromJson(json("{\"electricBalance\":0}"));
        assertTrue(b.hasBalance());
        assertEquals("0.00", b.balanceText());
        assertTrue(b.isLow());
    }

    @Test
    public void lowBalanceThreshold() throws Exception {
        assertTrue(ElectricBalance.fromJson(json("{\"electricBalance\":9.99}")).isLow());
        assertFalse(ElectricBalance.fromJson(json("{\"electricBalance\":10.0}")).isLow());
        // 未知余额不应误报低余额
        assertFalse(ElectricBalance.fromJson(json("{}")).isLow());
    }

    @Test
    public void nullJsonIsSafe() {
        ElectricBalance b = ElectricBalance.fromJson(null);
        assertFalse(b.hasBalance());
        assertEquals("—", b.balanceText());
        assertEquals("—", b.batteryText());
        assertEquals("—", b.rateText());
    }

    @Test
    public void recordParses() throws Exception {
        ElectricRecord r = ElectricRecord.fromJson(json(
                "{\"chargeAmount\":\"50.0\",\"createTime\":1765000000000,"
                        + "\"statusName\":\"充值成功\",\"roomId\":\"302\"}"));
        assertEquals(50.0, r.amount, 0.001);
        assertEquals(1765000000000L, r.time);
        assertEquals("充值成功", r.status);
        assertEquals("50.00 元", r.amountText());
    }

    @Test
    public void recordNormalizesSecondTimestamps() {
        // 秒级时间戳要被放大到毫秒，否则时间显示成 1970
        assertEquals(1765000000000L, ElectricRecord.normalize(1765000000L));
        assertEquals(1765000000000L, ElectricRecord.normalize(1765000000000L));
    }

    @Test
    public void recordMissingAmountShowsDash() throws Exception {
        ElectricRecord r = ElectricRecord.fromJson(json("{\"createTime\":1765000000000}"));
        assertEquals("—", r.amountText());
    }

    @Test
    public void recordListIsEmptyNotNull() {
        List<ElectricRecord> list = ElectricRecord.parseList(null);
        assertTrue(list.isEmpty());
        assertEquals(0, ElectricRecord.parseList(new JSONArray()).size());
    }

    @Test
    public void recordListSkipsNullEntries() throws Exception {
        JSONArray array = new JSONArray();
        array.put(JSONObject.NULL);
        array.put(json("{\"chargeAmount\":10}"));
        assertEquals(1, ElectricRecord.parseList(array).size());
    }

    @Test
    public void protocolCodesAndHints() {
        assertEquals(ElectricProtocol.CODE_OK, 200);
        assertFalse(ElectricProtocol.codeHint(ElectricProtocol.CODE_TOKEN_INVALID).isEmpty());
        assertFalse(ElectricProtocol.codeHint(ElectricProtocol.CODE_TOKEN_EXPIRED).isEmpty());
        assertFalse(ElectricProtocol.codeHint(ElectricProtocol.CODE_UNIT_NOT_FOUND).isEmpty());
        // 成功码不需要提示
        assertTrue(ElectricProtocol.codeHint(ElectricProtocol.CODE_OK).isEmpty());
    }

    @Test
    public void authFailuresCoverBothInvalidAndExpired() {
        // 实测：带假 token → 102；不带 token → 103。两者都要引导重新授权
        assertTrue(ElectricProtocol.isAuthFailure(ElectricProtocol.CODE_TOKEN_INVALID));
        assertTrue(ElectricProtocol.isAuthFailure(ElectricProtocol.CODE_TOKEN_EXPIRED));
        assertTrue(ElectricProtocol.isAuthFailure(ElectricProtocol.CODE_UNAUTHORIZED));
        // 业务错误不能误判成凭证问题，否则会无故清掉用户 token
        assertFalse(ElectricProtocol.isAuthFailure(ElectricProtocol.CODE_BUSINESS_ERROR));
        assertFalse(ElectricProtocol.isAuthFailure(ElectricProtocol.CODE_OK));
    }

    // ------------------------------------------------------------------
    // 免登响应里取 token（自动刷新的关键一步）
    // ------------------------------------------------------------------

    @Test
    public void tokenFromTopLevelKeys() throws Exception {
        assertEquals("abcdefghijklmnop1234",
                ElectricProtocol.tokenFrom(json("{\"token\":\"abcdefghijklmnop1234\"}")));
        assertEquals("abcdefghijklmnop1234",
                ElectricProtocol.tokenFrom(json("{\"accessToken\":\"abcdefghijklmnop1234\"}")));
    }

    @Test
    public void tokenFromNestedOrMissing() throws Exception {
        assertEquals("abcdefghijklmnop1234",
                ElectricProtocol.tokenFrom(json("{\"user\":{\"token\":\"abcdefghijklmnop1234\"}}")));
        // 没有就是没有，返回空串让上层报「接口可能改版」，不能返一个空 token 去发请求
        assertEquals("", ElectricProtocol.tokenFrom(json("{\"userName\":\"张三\"}")));
        assertEquals("", ElectricProtocol.tokenFrom(null));
        // 短值多半是状态标记，不能当凭证
        assertEquals("", ElectricProtocol.tokenFrom(json("{\"token\":\"1\"}")));
    }

    @Test
    public void apiBaseHasNoTrailingSlash() {
        // 路径以 / 开头拼接，base 结尾不能有斜杠，否则变成 //
        assertFalse(ElectricProtocol.API_BASE.endsWith("/"));
        assertTrue(ElectricProtocol.API_BASE.startsWith("https://"));
    }
}
