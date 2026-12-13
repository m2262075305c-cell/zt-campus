package cn.ztu.campus.ui;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;

import org.json.JSONObject;

import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;

import cn.ztu.campus.net.ApiClient;
import cn.ztu.campus.net.ApiConfig;
import cn.ztu.campus.net.ApiResult;

/**
 * 通用 H5 容器：承载 i昭院 应用页里的在线服务（办事大厅/学工大厅等）。
 *
 * 事务中心（affairCentre）的 accessToken 用本机登录握手的 16 字节会话密钥 AES 加密后
 * 拼到 URL；先由原生换取服务端 302 的目标地址（携带 ehall 的 Authorization JWT），
 * 再让 WebView 打开该地址，实现独立免登。
 */
public class H5Activity extends Activity {
    public static final String EXTRA_TITLE = "title";
    public static final String EXTRA_URL = "url";
    public static final String EXTRA_YYID = "yyid";
    /** 免登换票失败时的回退地址（通常是目标系统自己的登录页）。 */
    public static final String EXTRA_FALLBACK_URL = "fallback_url";

    private WebView webView;
    private ProgressBar progress;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.init(this);
        // 事务中心含个人待办与申请，禁止截屏。
        // 仅正式包禁止截屏；debug 构建放开，便于本机排查界面问题。
        if (!cn.ztu.campus.BuildConfig.DEBUG) {
            getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        }
        String title = getIntent().getStringExtra(EXTRA_TITLE);
        String url = getIntent().getStringExtra(EXTRA_URL);
        String yyid = getIntent().getStringExtra(EXTRA_YYID);
        if (title == null) title = "服务";
        if (url == null) url = "";

        LinearLayout root = Ui.linear(this, true);
        root.setBackground(Ui.pageBackground());
        FrameLayout top = new FrameLayout(this);
        top.addView(Ui.topBar(this, title, this::finish), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        top.addView(progress, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 2), Gravity.BOTTOM));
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
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true);
        webView.setWebChromeClient(new WebChromeClient() {
            @Override public void onProgressChanged(WebView view, int p) {
                progress.setProgress(p);
                progress.setVisibility(p >= 100 ? android.view.View.GONE : android.view.View.VISIBLE);
            }
        });
        // 页面加载失败时给出提示，避免白屏被误认为闪退。
        webView.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, String u) {
                if (u != null && (u.startsWith("http://") || u.startsWith("https://"))) {
                    v.loadUrl(u);
                    return true;
                }
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(u)));
                } catch (Throwable ignored) { }
                return true;
            }
            @Override public void onReceivedError(WebView v, android.webkit.WebResourceRequest req,
                                                  android.webkit.WebResourceError err) {
                if (req != null && req.isForMainFrame()) {
                    GlassToast.show(H5Activity.this, "页面加载失败，请检查网络后重试", 2200L);
                }
            }
            /**
             * WebView 渲染进程崩溃时，系统默认会结束整个应用（表现为闪退）。
             * 返回 true 表示已处理，应用继续存活，只提示用户重试。
             */
            @Override public boolean onRenderProcessGone(WebView v,
                                                        android.webkit.RenderProcessGoneDetail detail) {
                // 渲染进程已死，必须立刻移除并销毁该 WebView，
                // 否则后续任何操作（含 Activity onDestroy）都会二次崩溃。
                try {
                    if (v != null) {
                        if (v.getParent() instanceof android.view.ViewGroup) {
                            ((android.view.ViewGroup) v.getParent()).removeView(v);
                        }
                        v.destroy();
                    }
                } catch (Throwable ignored) { }
                if (webView == v) webView = null;
                GlassToast.show(H5Activity.this, "页面渲染异常，请返回后重试", 2400L);
                return true;
            }
        });
        root.addView(webView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(root);
        // 截图要求提醒（一次性轻提示）
        GlassToast.show(this, "请假等需要上传截图的申请，建议在「i昭院」内办理并截图", 2600L);
        loadTarget(url, yyid);
    }

    private void loadTarget(final String url, final String yyid) {
        // 独立 SPA（校园风光/意见通等）：与 i昭院 一致，先请求 springboard，
        // 它返回 302，Location 里已带好本次会话凭据（index.html#/?<token>）。
        if (url != null && url.contains("/h5_separation/")) {
            final String original = url;
            new Thread(() -> {
                String target = null;
                try {
                    ApiConfig cfg = new ApiConfig(this);
                    // 会话可能已过期：先尝试静默续期，再取 springboard。
                    cn.ztu.campus.net.SessionRenewer.tryRenew(cfg);
                    ApiClient client = new ApiClient(cfg);
                    if (cfg.hasSession() && yyid != null && !yyid.isEmpty()) {
                        ApiResult r = client.get("/api/lapp/springboard?yyid="
                                + java.net.URLEncoder.encode(yyid, "UTF-8"));
                        if (r != null && r.location != null && !r.location.isEmpty()) {
                            target = r.location;
                        }
                    }
                } catch (Throwable ignored) { }
                final String finalTarget = target;
                runOnUiThread(() -> {
                    if (isFinishing()) return;
                    webView.loadUrl(finalTarget != null ? finalTarget : original);
                });
            }).start();
            return;
        }
        // 事务中心（affairCentre）与 CAS 中介（cas/index?lightUrl=…）走同一套换票协议：
        // accessToken=AES(JSON{userId,userType,sessionKey,xxdm})，原生 GET 拿 302 Location，
        // 再让 WebView 打开 Location。cas 中介覆盖心理/安全中心/实验室/云考/实践教学等
        // 第三方系统；换票失败时回退到系统自身登录页（EXTRA_FALLBACK_URL）。
        boolean broker = url != null && (url.contains("/thirdpart_ydxy/affairCentre")
                || url.contains("/thirdpart_ydxy/cas/"));
        if (!broker) {
            webView.loadUrl(url);
            return;
        }
        final String original = url;
        final String fallback = getIntent().getStringExtra(EXTRA_FALLBACK_URL);
        new Thread(() -> {
            String target = null;
            try {
                ApiConfig cfg = new ApiConfig(this);
                // 先静默续期（有凭据时），保证 accessToken 里的 sessionKey 是活的。
                cn.ztu.campus.net.SessionRenewer.tryRenew(cfg);
                String path = original.replaceFirst("^https?://[^/]+", "");
                String authed = appendToken(path, yyid);
                if (authed != null) {
                    cn.ztu.campus.net.ApiResult rr = new ApiClient(cfg).getRaw(authed, null);
                    String loc = rr == null ? null : rr.location;
                    if (loc != null && !loc.isEmpty()) {
                        // 少数中介会回相对路径，按本平台主机补全。
                        target = loc.startsWith("/")
                                ? "http://mobile.ztu.edu.cn" + loc : loc;
                    }
                    // 只记成败与状态码，不记 URL（Location 里带会话凭据）。
                    android.util.Log.d("ZTC-H5", "broker yyid=" + yyid
                            + " http=" + (rr == null ? -1 : rr.status)
                            + " ticket=" + (target != null));
                }
            } catch (Throwable ignored) { }
            final String finalTarget = target != null ? target
                    : (fallback != null && !fallback.isEmpty() ? fallback : original);
            runOnUiThread(() -> {
                if (isFinishing()) return;
                webView.loadUrl(finalTarget != null ? finalTarget : original);
            });
        }).start();
    }

    /** 追加 accessToken 等参数。 */
    private String appendToken(String url, String yyid) {
        if (url.contains("accessToken=")) return url;
        try {
            ApiConfig cfg = new ApiConfig(this);
            if (!cfg.hasSession()) return null;
            ApiClient client = new ApiClient(cfg);
            JSONObject four = new JSONObject();
            four.put("userId", cfg.sessionUserId);
            four.put("userType", cfg.sessionUserType);
            four.put("sessionKey", cfg.sessionKey);
            four.put("xxdm", cfg.schoolId);
            String enc = client.encrypt(four.toString());
            String sep = url.contains("?") ? "&" : "?";
            return url + sep
                    + "accessToken=" + URLEncoder.encode(enc, "UTF-8")
                    + "&uniqueCode=" + URLEncoder.encode(cfg.uniqueCode == null ? "" : cfg.uniqueCode, "UTF-8")
                    + "&yyid=" + URLEncoder.encode(yyid == null ? "" : yyid, "UTF-8")
                    + "&client=1&type=ydxy&xxdm=" + URLEncoder.encode(cfg.schoolId == null ? "" : cfg.schoolId, "UTF-8");
        } catch (Throwable t) {
            return null;
        }
    }

    /** 原生跟随一次 302，取 Location（含 JWT）。 */
    private String resolveRedirect(String authedUrl) {
        HttpURLConnection conn = null;
        try {
            URL u = new URL(authedUrl);
            conn = (HttpURLConnection) u.openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(15000);
            conn.setRequestProperty("User-Agent", "Dalvik/2.1.0 (Linux; U; Android 15; app.ZTCampus)");
            conn.setRequestProperty("AppType", "ydxy");
            int status = conn.getResponseCode();
            String loc = conn.getHeaderField("Location");
            android.util.Log.d("ZTC-H5", "resolve status=" + status + " loc=" + loc);
            if (status >= 300 && status < 400 && loc != null && !loc.isEmpty()) {
                return loc;
            }
            return null;
        } catch (Throwable t) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    @Override public void onBackPressed() {
        if (webView != null && webView.canGoBack()) webView.goBack();
        else super.onBackPressed();
    }

    @Override protected void onDestroy() {
        if (webView != null) { webView.loadUrl("about:blank"); webView.destroy(); webView = null; }
        super.onDestroy();
    }
}
