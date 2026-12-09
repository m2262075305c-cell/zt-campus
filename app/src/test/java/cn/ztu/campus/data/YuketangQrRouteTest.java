package cn.ztu.campus.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import cn.ztu.campus.yuketang.YuketangProtocol;
import cn.ztu.campus.yuketang.YuketangQrRoute;

/**
 * 动态二维码签到路由的回归测试。
 *
 * <p>这里保护的是一条容易搞错的分叉：雨课堂「普通签到」和「动态二维码签到」
 * 是两条不同路径，靠 checkin 的返回码（50070）区分。判错的后果是：
 * 该扫码的没扫 → 签不上；不该扫码的乱扫 → 把无关 URL 发给学校服务器。
 */
public class YuketangQrRouteTest {

    private static final String DYNAMIC =
            "https://changjiang.yuketang.cn/api/v3/lesson/check-in/dynamic-qr-code"
                    + "?lessonId=123&sign=abc&ts=1765000000";
    private static final String DYNAMIC_PRO =
            "https://pro.yuketang.cn/api/v3/lesson/check-in/dynamic-qr-code?x=1";
    private static final String STATIC_WECHAT = "https://weixin.qq.com/q/02abcDEF";

    @Test
    public void classifiesDynamicQr() {
        assertEquals(YuketangQrRoute.Kind.DYNAMIC_QR, YuketangQrRoute.classify(DYNAMIC));
    }

    @Test
    public void classifiesDynamicQrOnOtherTenant() {
        assertEquals(YuketangQrRoute.Kind.DYNAMIC_QR, YuketangQrRoute.classify(DYNAMIC_PRO));
    }

    @Test
    public void classifiesWechatShortLinkAsStatic() {
        assertEquals(YuketangQrRoute.Kind.STATIC_QR, YuketangQrRoute.classify(STATIC_WECHAT));
    }

    @Test
    public void wechatLinkWinsEvenIfPathLooksDynamic() {
        // 微信短链优先级更高：它本来就是静态码，不该交给 app/scan
        String mixed = "https://weixin.qq.com/q/abc?next=/api/v3/lesson/check-in/dynamic-qr-code";
        assertEquals(YuketangQrRoute.Kind.STATIC_QR, YuketangQrRoute.classify(mixed));
    }

    @Test
    public void unknownForNullOrEmpty() {
        assertEquals(YuketangQrRoute.Kind.UNKNOWN, YuketangQrRoute.classify(null));
        assertEquals(YuketangQrRoute.Kind.UNKNOWN, YuketangQrRoute.classify(""));
        assertEquals(YuketangQrRoute.Kind.UNKNOWN, YuketangQrRoute.classify("   "));
    }

    @Test
    public void unknownForUnrelatedUrl() {
        assertEquals(YuketangQrRoute.Kind.UNKNOWN,
                YuketangQrRoute.classify("https://example.com/foo"));
    }

    @Test
    public void unknownWhenMarkerPresentButNotYuketang() {
        // 有路径片段但不是雨课堂域名，不能放行
        assertEquals(YuketangQrRoute.Kind.UNKNOWN,
                YuketangQrRoute.classify("https://evil.example/api/v3/lesson/check-in/dynamic-qr-code"));
    }

    @Test
    public void scannableOnlyForDynamicQr() {
        assertTrue(YuketangQrRoute.isScannable(DYNAMIC));
        assertFalse(YuketangQrRoute.isScannable(STATIC_WECHAT));
        assertFalse(YuketangQrRoute.isScannable("https://example.com"));
    }

    @Test
    public void normalizeTrimsButKeepsQuery() {
        String padded = "  " + DYNAMIC + "  ";
        assertEquals(DYNAMIC, YuketangQrRoute.normalize(padded));
        // 签名参数在 query 里，不能被改写
        assertTrue(YuketangQrRoute.normalize(padded).contains("sign=abc"));
    }

    @Test
    public void normalizeHandlesNull() {
        assertEquals("", YuketangQrRoute.normalize(null));
    }

    @Test
    public void freshnessWindow() {
        long now = 1_700_000_000_000L;
        assertTrue(YuketangQrRoute.isFresh(now - 60_000L, now));
        assertTrue(YuketangQrRoute.isFresh(now, now));
        // 超过窗口（4分30秒）
        assertFalse(YuketangQrRoute.isFresh(now - 5 * 60_000L, now));
        // 未来时间视为无效
        assertFalse(YuketangQrRoute.isFresh(now + 10_000L, now));
        // 未记录
        assertFalse(YuketangQrRoute.isFresh(0, now));
    }

    @Test
    public void ttlLeavesMarginUnderFiveMinutes() {
        // 官方 5 分钟，留余量避免贴边缘提交被判过期
        assertTrue(YuketangQrRoute.DYNAMIC_QR_TTL_MS < 5 * 60_000L);
        assertTrue(YuketangQrRoute.DYNAMIC_QR_TTL_MS > 4 * 60_000L);
    }

    @Test
    public void protocolCodesAreDistinct() {
        assertTrue(YuketangProtocol.CODE_NEED_DYNAMIC_QR != YuketangProtocol.CODE_OK);
        assertTrue(YuketangProtocol.CODE_QR_EXPIRED != YuketangProtocol.CODE_NEED_DYNAMIC_QR);
        assertTrue(YuketangProtocol.SOURCE_LOCATION != YuketangProtocol.SOURCE_QRCODE);
    }

    @Test
    public void codeHintsAreNonEmptyForKnownCodes() {
        assertFalse(YuketangProtocol.codeHint(YuketangProtocol.CODE_NEED_DYNAMIC_QR).isEmpty());
        assertFalse(YuketangProtocol.codeHint(YuketangProtocol.CODE_QR_EXPIRED).isEmpty());
        assertFalse(YuketangProtocol.codeHint(YuketangProtocol.CODE_UNAUTHENTICATED).isEmpty());
        // 成功码不需要提示
        assertTrue(YuketangProtocol.codeHint(YuketangProtocol.CODE_OK).isEmpty());
    }
}
