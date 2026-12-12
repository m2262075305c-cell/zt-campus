package cn.ztu.campus.ui;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.HashMap;
import java.util.Map;

import cn.ztu.campus.net.ApiClient;
import cn.ztu.campus.net.ApiConfig;

/**
 * 通用 H5 容器：承载 i昭院 应用页里的在线服务（办事大厅/学工大厅等）。
 *
 * 这些服务本身是学校部署的网页，原生侧只负责打开与登录态。
 * 与 i昭院 一致使用 Android WebView，并开启 Cookie，让网页能复用
 * 设备上已有的学校域会话。
 */
public class H5Activity extends Activity {
    public static final String EXTRA_TITLE = "title";
    public static final String EXTRA_URL = "url";

    private WebView webView;
    private ProgressBar progress;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.init(this);
        String title = getIntent().getStringExtra(EXTRA_TITLE);
        String url = getIntent().getStringExtra(EXTRA_URL);
        if (title == null) title = "服务";
        if (url == null) url = "";

        LinearLayout root = Ui.linear(this, true);
        root.setBackground(Ui.pageBackground());
        FrameLayout top = new FrameLayout(this);
        LinearLayout bar = Ui.topBar(this, title, this::finish);
        top.addView(bar, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 2), Gravity.BOTTOM);
        top.addView(progress, plp);
        root.addView(top, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        webView = new WebView(this);
        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setSupportZoom(true);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        s.setUserAgentString(s.getUserAgentString() + " ZTCampus");
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true);

        webView.setWebChromeClient(new WebChromeClient() {
            @Override public void onProgressChanged(WebView view, int newProgress) {
                progress.setProgress(newProgress);
                progress.setVisibility(newProgress >= 100 ? View.GONE : View.VISIBLE);
            }
        });
        webView.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, String u) {
                view.loadUrl(u);
                return true;
            }
        });
        root.addView(webView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(root);
        // 与昭院通共用同一套 WebView Cookie；需要登录的页面会显示学校自己的登录页。
        webView.loadUrl(url);
    }

    /**
     * 与 i昭院 一致：H5 首次加载时注入 Access-Token / Unique-Code / AppType 三个请求头，
     * 服务端据此识别登录态并下发 Cookie，后续同域请求自动复用。
     */
    private static String safe(String v) {
        return v == null ? "" : v.replace("\"", "");
    }

    private void loadWithSession(String url) {
        Map<String, String> headers = new HashMap<>();
        try {
            ApiConfig config = new ApiConfig(this);
            ApiClient client = new ApiClient(config);
            // 与 i昭院 HeadParamsEntity 一致的 4 字段：userId/userType/sessionKey/xxdm
            String token = "{"
                    + "\"userId\":\"" + safe(config.sessionUserId) + "\","
                    + "\"userType\":\"" + safe(config.sessionUserType) + "\","
                    + "\"sessionKey\":\"" + safe(config.sessionKey) + "\","
                    + "\"xxdm\":\"" + safe(config.schoolId) + "\""
                    + "}";
            if (config.useEncryption && client.canEncrypt() && !token.isEmpty()) {
                try { token = client.encrypt(token); } catch (Exception ignored) { }
            }
            if (token != null && !token.isEmpty()) headers.put("Access-Token", token);
            if (config.uniqueCode != null && !config.uniqueCode.isEmpty()) {
                headers.put("Unique-Code", config.uniqueCode);
            }
            headers.put("AppType", "ydxy");
        } catch (Exception ignored) { }
        webView.loadUrl(url, headers);
    }

    @Override public void onBackPressed() {
        if (webView != null && webView.canGoBack()) {
            webView.goBack();
        } else {
            super.onBackPressed();
        }
    }

    @Override protected void onDestroy() {
        if (webView != null) {
            webView.loadUrl("about:blank");
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }
}
