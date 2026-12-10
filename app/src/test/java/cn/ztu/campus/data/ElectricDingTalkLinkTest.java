package cn.ztu.campus.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import cn.ztu.campus.electric.ElectricDingTalkLink;

/**
 * 钉钉电费页链接解析的回归测试。
 *
 * <p>保护的是「一键直达」这条路径：用户在钉钉里复制一次链接，App 记住 corpId，
 * 之后每次点电费都能直接进到官方页面。
 *
 * <p>关键点：电费页的免登 JS 强依赖 URL 里的 corpId，缺了会卡在「正在登录」。
 * 所以解析必须准确取出 corpId，且构造出的 URL 一定要带上它。
 */
public class ElectricDingTalkLinkTest {

    private static final String CORP = "ding0ba060b6d1464565a1320dcb25e91351";

    @Test
    public void parsesUrlWithCorpIdInQuery() {
        String url = "https://am.ztu.edu.cn/parent/?corpId=" + CORP + "#/electricManageCharge";
        ElectricDingTalkLink.Parsed p = ElectricDingTalkLink.parse(url);
        assertTrue(p.ok());
        assertEquals(CORP, p.corpId);
    }

    @Test
    public void parsesUrlWithCorpIdInHashQuery() {
        String url = "https://am.ztu.edu.cn/parent/#/electricManageCharge?corpId=" + CORP;
        ElectricDingTalkLink.Parsed p = ElectricDingTalkLink.parse(url);
        assertTrue(p.ok());
        assertEquals(CORP, p.corpId);
    }

    @Test
    public void parsesDingTalkSchemeUrl() {
        String url = "dingtalk://dingtalkclient/action/open_app?corpId=" + CORP
                + "&url=https%3A%2F%2Fam.ztu.edu.cn%2Fparent%2F%23%2FelectricManageCharge";
        ElectricDingTalkLink.Parsed p = ElectricDingTalkLink.parse(url);
        assertEquals(CORP, p.corpId);
        // 钉钉 scheme 里没有明文路由，靠域名/关键词判断会失败，但 corpId 拿到了
        assertFalse(p.corpId.isEmpty());
    }

    @Test
    public void parsesBareCorpId() {
        ElectricDingTalkLink.Parsed p = ElectricDingTalkLink.parse(CORP);
        assertTrue(p.ok());
        assertEquals(CORP, p.corpId);
    }

    @Test
    public void rejectsUrlWithoutCorpId() {
        ElectricDingTalkLink.Parsed p = ElectricDingTalkLink.parse(
                "https://am.ztu.edu.cn/parent/#/electricManageCharge");
        assertFalse(p.ok());
        assertFalse(p.error.isEmpty());
        assertTrue(p.error.contains("corpId"));
    }

    @Test
    public void rejectsUnrelatedDomain() {
        ElectricDingTalkLink.Parsed p = ElectricDingTalkLink.parse(
                "https://example.com/foo?corpId=" + CORP);
        assertFalse(p.ok());
        assertFalse(p.error.isEmpty());
    }

    @Test
    public void rejectsEmptyInput() {
        assertFalse(ElectricDingTalkLink.parse(null).ok());
        assertFalse(ElectricDingTalkLink.parse("").ok());
        assertFalse(ElectricDingTalkLink.parse("   ").ok());
    }

    @Test
    public void rejectsCorpIdWithWrongLength() {
        // 不是 32 位十六进制的不认
        ElectricDingTalkLink.Parsed p = ElectricDingTalkLink.parse("dingabc123");
        assertFalse(p.ok());
    }

    @Test
    public void buildPageUrlContainsCorpIdAndRoute() {
        String url = ElectricDingTalkLink.buildPageUrl(CORP);
        assertTrue(url.startsWith("https://am.ztu.edu.cn/parent/"));
        assertTrue(url.contains("corpId=" + CORP));
        assertTrue(url.contains("#/electricManageCharge"));
    }

    @Test
    public void buildPageUrlEmptyOnBlankCorpId() {
        assertEquals("", ElectricDingTalkLink.buildPageUrl(""));
        assertEquals("", ElectricDingTalkLink.buildPageUrl(null));
    }

    @Test
    public void buildDingTalkUriWrapsPage() {
        String uri = ElectricDingTalkLink.buildDingTalkUri(CORP);
        assertTrue(uri.startsWith("dingtalk://dingtalkclient/page/link?url="));
        assertTrue(uri.contains(CORP));
        assertTrue(uri.endsWith("&pc_slide=false"));
    }

    @Test
    public void buildDingTalkUriEmptyOnBlankCorpId() {
        assertEquals("", ElectricDingTalkLink.buildDingTalkUri(""));
    }

    // ------------------------------------------------------------------
    // 绑定钉钉身份（corpId + dingUserId）用到的两个提取器
    //
    // 保护的是「自动刷新」的前提：这两个值取错，/ding/V4LoginByDingUserId
    // 就换不到 token，页面退回「需要重新绑定」。
    // ------------------------------------------------------------------

    @Test
    public void extractCorpIdFromAnyText() {
        String url = "https://am.ztu.edu.cn/parent/?corpId=" + CORP + "&dingUserId=1234567890";
        assertEquals(CORP, ElectricDingTalkLink.extractCorpId(url));
        assertEquals(CORP, ElectricDingTalkLink.extractCorpId("{\"corpId\":\"" + CORP + "\"}"));
        assertEquals("", ElectricDingTalkLink.extractCorpId("没有组织标识"));
        assertEquals("", ElectricDingTalkLink.extractCorpId(null));
    }

    @Test
    public void extractDingUserIdFromUrlAndJson() {
        String url = "https://am.ztu.edu.cn/parent/?corpId=" + CORP + "&dingUserId=1234567890";
        assertEquals("1234567890", ElectricDingTalkLink.extractDingUserId(url));

        String json = "{\"corpId\":\"" + CORP + "\",\"dingUserId\":\"ab12cd34-ef56\"}";
        assertEquals("ab12cd34-ef56", ElectricDingTalkLink.extractDingUserId(json));

        // 控制台里常见的赋值语句形态
        String console = "localStorage.dingUserId = 'staff0086'";
        assertEquals("staff0086", ElectricDingTalkLink.extractDingUserId(console));

        assertEquals("", ElectricDingTalkLink.extractDingUserId("只有链接没有用户 id"));
        assertEquals("", ElectricDingTalkLink.extractDingUserId(null));
    }

    @Test
    public void roundTripParseAfterBuild() {
        // App 构造出的链接，再解析一次应能取回同一个 corpId
        String built = ElectricDingTalkLink.buildPageUrl(CORP);
        ElectricDingTalkLink.Parsed p = ElectricDingTalkLink.parse(built);
        assertTrue(p.ok());
        assertEquals(CORP, p.corpId);
    }
}
