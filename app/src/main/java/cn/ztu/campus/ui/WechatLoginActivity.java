package cn.ztu.campus.ui;

import android.app.Activity;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import cn.ztu.campus.net.ApiConfig;
import cn.ztu.campus.net.JwxtClient;
import cn.ztu.campus.net.JwxtSyncManager;

/**
 * 学校统一身份认证的微信快捷登录。
 * i昭院 3.2.0 没有可用的微信原生 OAuth AppID；实际微信入口由学校 CAS 提供。
 * 本页在同源 WebView 中调学校 CreateQRcode / wx/CheckScan / v1/tickets，
 * 二维码与票据均来自学校，扫码确认由用户在微信完成，不伪造授权结果。
 */
public class WechatLoginActivity extends Activity {
    private WebView web;
    private ProgressBar progress;
    private TextView status;
    private boolean completed;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (!cn.ztu.campus.security.RuntimeProtection.gate(this)) return;
        Ui.init(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        WebView.setWebContentsDebuggingEnabled(cn.ztu.campus.BuildConfig.DEBUG);

        LinearLayout root = Ui.linear(this, true);
        root.setBackground(Ui.pageBackground());
        LinearLayout head = Ui.linear(this, true);
        int pad = Ui.pagePadding(this);
        head.setPadding(pad, Ui.dp(this, 12), pad, Ui.dp(this, 8));
        head.addView(Ui.topBar(this, "微信快捷登录", this::finish));
        head.addView(Ui.caption(this,
                "使用学校统一身份认证的微信扫码/授权。首次使用需先在学校账号中绑定微信；"
                        + "认证成功后自动在后台同步课表、成绩与考试；需要移动平台专属服务时可再用短信登录。"));
        status = Ui.caption(this, "正在打开学校微信认证…");
        status.setPadding(0, Ui.dp(this, 6), 0, 0);
        head.addView(status);
        root.addView(head);
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        root.addView(progress, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 4)));
        web = new WebView(this);
        root.addView(web, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(root);
        setupWeb();
        loadWechatQr();
    }

    /** 在学校 CAS 同源上下文加载本 App 的扫码界面；二维码、轮询和票据均由学校接口返回。 */
    private void loadWechatQr() {
        try {
            java.io.InputStream in = getAssets().open("wechat-login.html");
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int n;
            while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
            in.close();
            String service = JwxtClient.JWXT + "/sso/lyiotlogin";
            String base = JwxtClient.CAS + "/lyuapServer/wechat?service="
                    + java.net.URLEncoder.encode(service, "UTF-8");
            web.loadDataWithBaseURL(base, new String(out.toByteArray(), java.nio.charset.StandardCharsets.UTF_8),
                    "text/html", "UTF-8", null);
        } catch (Exception exc) {
            status.setText("微信登录组件加载失败：" + exc.getClass().getSimpleName());
        }
    }

    private void setupWeb() {
        CookieManager cookies = CookieManager.getInstance();
        cookies.setAcceptCookie(true);
        cookies.setAcceptThirdPartyCookies(web, true);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setAllowFileAccessFromFileURLs(false);
        s.setAllowUniversalAccessFromFileURLs(false);
        s.setSaveFormData(false);
        s.setGeolocationEnabled(false);
        s.setMediaPlaybackRequiresUserGesture(true);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        // 学校移动模板只开账号/短信；桌面模板提供微信二维码入口。这里明确使用桌面模板，
        // WebView 缩放后仍可在手机上扫码，二维码本身不读取或保存任何账号信息。
        s.setUserAgentString("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
                + "(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36");
        web.setWebChromeClient(new android.webkit.WebChromeClient() {
            @Override public void onProgressChanged(WebView view, int p) {
                progress.setProgress(p);
            }
        });
        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageStarted(WebView view, String url, Bitmap favicon) {
                progress.setVisibility(View.VISIBLE);
            }

            @Override public void onPageFinished(WebView view, String url) {
                progress.setVisibility(View.GONE);
                if (isJwxtHome(url)) {
                    completeWechatLogin();
                    return;
                }
                if (isSchoolHost(hostOf(url))) {
                    status.setText("用微信扫描页面二维码并确认；认证过程在学校与微信页面完成");
                }
            }

            @Override public boolean shouldOverrideUrlLoading(WebView view, String url) {
                String host = hostOf(url);
                if ((url != null && url.startsWith("https://") && isSchoolHost(host)) || host.equals("open.weixin.qq.com")
                        || host.equals("weixin.qq.com") || host.endsWith(".weixin.qq.com")
                        || host.equals("res.wx.qq.com")) return false;
                try {
                    startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,
                            android.net.Uri.parse(url)));
                } catch (Exception ignored) { }
                return true;
            }

            @Override public void onReceivedSslError(WebView view,
                    android.webkit.SslErrorHandler handler, android.net.http.SslError error) {
                // 微信与统一认证都要求有效 HTTPS；后台/快捷路径不提供跳过证书校验选项。
                handler.cancel();
                status.setText("证书校验失败，已停止本次登录");
            }
        });
    }

    private void completeWechatLogin() {
        if (completed) return;
        completed = true;
        CookieManager.getInstance().flush();
        ApiConfig config = new ApiConfig(this);
        config.markCasQuickLogin();
        JwxtSyncManager.requestAllAfterCookie(getApplicationContext(), null, 1500L);
        status.setText("微信认证成功，正在后台提取教务数据…");
        setResult(RESULT_OK);
        finish();
    }

    private static boolean isJwxtHome(String url) {
        if (url == null) return false;
        String host = hostOf(url);
        return host.equals("jwxt.ztu.edu.cn") && url.contains("/jwglxt/")
                && url.contains("/xtgl/") && !url.contains("login_slogin");
    }

    private static boolean isSchoolHost(String host) {
        return host.equals("ztu.edu.cn") || host.endsWith(".ztu.edu.cn");
    }

    private static String hostOf(String url) {
        try {
            String host = android.net.Uri.parse(url == null ? "" : url).getHost();
            return host == null ? "" : host.toLowerCase(java.util.Locale.ROOT);
        } catch (Exception ignored) { return ""; }
    }

    @Override public void onBackPressed() {
        if (web != null && web.canGoBack() && !completed) web.goBack(); else super.onBackPressed();
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        if (web != null) {
            web.stopLoading();
            web.destroy();
            web = null;
        }
    }
}
