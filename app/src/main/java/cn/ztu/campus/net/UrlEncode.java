package cn.ztu.campus.net;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;

/**
 * URL 编码兼容层（1.9.19 修复 P0 启动崩溃）。
 *
 * <p><b>问题</b>：{@code URLEncoder.encode(String, Charset)} 是 <b>API 33</b> 才加入的重载。
 * 本项目 {@code minSdk 26}，在 Android 12（API 31）上首次引用会抛
 * {@code NoSuchMethodError}。而 {@code ApiConfig.JWXT_SSO_URL} 是 static final 字段，
 * 类一初始化就执行——{@code MainActivity.loggedIn()} 第一次碰 ApiConfig 就崩，
 * 表现是「点图标秒退、窗口都没画出来」。</p>
 *
 * <p><b>为什么 try-catch (Exception) 挡不住</b>：{@code NoSuchMethodError} 属于
 * {@link Error}，不是 {@link Exception}。所以必须在源头不用那个重载，
 * 而不是在外面包一层 catch。</p>
 *
 * <p><b>修复</b>：统一走 {@code encode(String, "UTF-8")}，该重载自 <b>API 1</b> 起就存在。
 * "UTF-8" 是 Java 平台强制支持的字符集，{@code UnsupportedEncodingException} 理论上
 * 不会发生；真发生了就抛 {@link AssertionError}（比静默产出错误 URL 好排查）。</p>
 *
 * <p>这个类零 Android 依赖，能被 selftest 直接编译测试。</p>
 */
public final class UrlEncode {
    private UrlEncode() { }

    /** 兼容全版本 Android 的 URL 编码（UTF-8）。 */
    public static String encode(String value) {
        try {
            return URLEncoder.encode(value == null ? "" : value, "UTF-8");
        } catch (UnsupportedEncodingException exc) {
            // UTF-8 必然受支持，走到这里说明运行时环境坏了。
            throw new AssertionError("UTF-8 not supported", exc);
        }
    }
}
