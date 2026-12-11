package cn.ztu.campus.yuketang;

/**
 * 登录二维码。
 *
 * <p>{@code ticket} 是微信 {@code showqrcode} 的图片直链，UI 直接加载即可，
 * 不需要自己生成二维码。{@code qrcode} 是被扫码后跳转的短链，可用于「在微信里打开」。
 */
public final class QrTicket {
    public boolean ok;
    /** 二维码图片地址 */
    public String ticket = "";
    /** 微信短链（可选） */
    public String qrcode = "";
    /** 服务端登录 id，同一二维码多端轮询时可用来对账 */
    public String loginId = "";
    /** App 扫码登录长轮询令牌，仅存于内存。 */
    public String token = "";
    /** 有效期秒数，默认 60 */
    public int expireSeconds = YuketangProtocol.QR_EXPIRE_SECONDS;
    public String error;
}
