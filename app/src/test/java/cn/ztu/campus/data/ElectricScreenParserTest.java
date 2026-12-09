package cn.ztu.campus.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import cn.ztu.campus.electric.ElectricScreenParser;

/**
 * 屏幕文本识别的回归测试。
 *
 * <p>这组用例保护的核心是「<b>宁可不认，也不认错</b>」：
 * 屏幕文字的顺序和格式完全不受我们控制，一旦把房间号认成余额，
 * 用户会据此判断要不要充值，后果比不显示严重得多。
 */
public class ElectricScreenParserTest {

    @Test
    public void parsesLabelAndValueInSameNode() {
        ElectricScreenParser.Result r = ElectricScreenParser.parse(Arrays.asList(
                "宿舍电费", "账户余额：25.50 元", "剩余电量 51.2 度"));
        assertEquals(25.50, r.balance, 0.001);
        assertEquals(51.2, r.battery, 0.001);
    }

    @Test
    public void parsesLabelAndValueInSeparateNodes() {
        // 常见的「标签一行、数值一行」布局
        ElectricScreenParser.Result r = ElectricScreenParser.parse(Arrays.asList(
                "账户余额", "25.50", "剩余电量", "51.2", "电价", "0.50"));
        assertEquals(25.50, r.balance, 0.001);
    }

    @Test
    public void parsesValueWithUnitInSeparateNode() {
        ElectricScreenParser.Result r = ElectricScreenParser.parse(Arrays.asList(
                "余额", "¥ 12.30", "电量", "8 度"));
        assertEquals(12.30, r.balance, 0.001);
        assertEquals(8.0, r.battery, 0.001);
    }

    @Test
    public void doesNotTreatRoomNumberAsBalance() {
        // 房间号 302 不能被当成余额
        ElectricScreenParser.Result r = ElectricScreenParser.parse(Arrays.asList(
                "房间号：302", "楼栋：1号楼"));
        assertNull(r.balance);
    }

    @Test
    public void doesNotTreatBuildingDescriptionAsBalance() {
        // 「3 号楼 302」这种混合文本不能被 parsePlainNumber 接受
        ElectricScreenParser.Result r = ElectricScreenParser.parse(Arrays.asList(
                "余额", "3 号楼 302"));
        assertNull(r.balance);
    }

    @Test
    public void returnsNullWhenNoBalancePresent() {
        ElectricScreenParser.Result r = ElectricScreenParser.parse(Arrays.asList(
                "电费充值", "充值记录", "去充值"));
        assertNull(r.balance);
        assertNull(r.battery);
        assertFalse(r.hasAnything());
    }

    @Test
    public void emptyInputIsSafe() {
        assertFalse(ElectricScreenParser.parse(null).hasAnything());
        assertFalse(ElectricScreenParser.parse(new ArrayList<String>()).hasAnything());
        assertFalse(ElectricScreenParser.parse(Arrays.asList("", "  ", null)).hasAnything());
    }

    @Test
    public void rejectsAbsurdlyLargeNumbers() {
        // 学号、身份证号之类不能被当成余额
        ElectricScreenParser.Result r = ElectricScreenParser.parse(Arrays.asList(
                "余额：202514090116"));
        assertNull(r.balance);
    }

    @Test
    public void acceptsSmallBalance() {
        // 0.05 元是真实可能的余额，不能被过滤掉
        ElectricScreenParser.Result r = ElectricScreenParser.parse(Arrays.asList(
                "余额：0.05 元"));
        assertEquals(0.05, r.balance, 0.001);
    }

    @Test
    public void acceptsZeroBalance() {
        ElectricScreenParser.Result r = ElectricScreenParser.parse(Arrays.asList(
                "余额：0.00 元"));
        assertEquals(0.0, r.balance, 0.001);
    }

    @Test
    public void handlesThousandsSeparator() {
        ElectricScreenParser.Result r = ElectricScreenParser.parse(Arrays.asList(
                "余额：1,234.50 元"));
        assertEquals(1234.50, r.balance, 0.001);
    }

    @Test
    public void doesNotJumpAcrossFields() {
        // 「余额」后面先是「电价」标签，不能把电价的数字当余额
        ElectricScreenParser.Result r = ElectricScreenParser.parse(Arrays.asList(
                "余额", "电价", "0.50"));
        assertNull(r.balance);
    }

    @Test
    public void extractsRoomWhenPresent() {
        ElectricScreenParser.Result r = ElectricScreenParser.parse(Arrays.asList(
                "房间号：302", "余额：10.00 元"));
        assertEquals("房间号：302", r.room);
        assertEquals(10.0, r.balance, 0.001);
    }

    @Test
    public void recognizesElectricPageByKeywords() {
        assertTrue(ElectricScreenParser.looksLikeElectricPage(Arrays.asList(
                "电控充值", "账户余额", "25.5 元")));
        assertTrue(ElectricScreenParser.looksLikeElectricPage(Arrays.asList(
                "余额", "12.3", "剩余电量", "5.0 度")));
    }

    @Test
    public void rejectsUnrelatedPage() {
        assertFalse(ElectricScreenParser.looksLikeElectricPage(Arrays.asList(
                "消息", "通讯录", "工作台", "我的")));
        // 只有关键词没单位，也可能不是电费页
        assertFalse(ElectricScreenParser.looksLikeElectricPage(Arrays.asList("余额提醒")));
    }

    @Test
    public void cleanRemovesBlankAndNull() {
        List<String> cleaned = ElectricScreenParser.clean(
                Arrays.asList("a", null, "  ", " b "));
        assertEquals(Arrays.asList("a", "b"), cleaned);
    }

    @Test
    public void prefersFirstBalanceOccurrence() {
        // 页面可能同时有「可用余额」和「充值后余额」，取第一个出现的
        ElectricScreenParser.Result r = ElectricScreenParser.parse(Arrays.asList(
                "账户余额：30.00 元", "赠送余额：5.00 元"));
        assertEquals(30.00, r.balance, 0.001);
    }
}
