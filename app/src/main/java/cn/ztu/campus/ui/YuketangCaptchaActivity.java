package cn.ztu.campus.ui;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.LinearLayout;

import org.json.JSONObject;

import cn.ztu.campus.security.SecureStrings;

/** 雨课堂登录所需的腾讯安全验证。票据只通过本次 ActivityResult 返回，不写盘。 */
public final class YuketangCaptchaActivity extends Activity {
    public static final String EXTRA_TICKET = "ticket";
    public static final String EXTRA_RAND = "rand";
    public static final String EXTRA_ERROR = "error";

    private WebView web;
    private boolean finished;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (!cn.ztu.campus.security.RuntimeProtection.gate(this)) return;
        Ui.init(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);

        LinearLayout root = Ui.linear(this, true);
        root.setBackground(Ui.pageBackground());
        root.addView(Ui.topBar(this, "安全验证", this::finish));
        web = new WebView(this);
        root.addView(web, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(root);
        configureWebView();
        web.loadUrl("file:///android_asset/yuketang-captcha.html");
    }

    @android.annotation.SuppressLint("SetJavaScriptEnabled")
    private void configureWebView() {
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setJavaScriptCanOpenWindowsAutomatically(true);
        web.getSettings().setAllowFileAccess(true);
        web.getSettings().setAllowFileAccessFromFileURLs(true);
        web.getSettings().setAllowUniversalAccessFromFileURLs(false);
        web.getSettings().setAllowContentAccess(false);
        web.getSettings().setMixedContentMode(android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
        WebView.setWebContentsDebuggingEnabled(false);
        web.setBackgroundColor(Color.WHITE);
        web.addJavascriptInterface(new CaptchaBridge(), "YuketangCaptcha");
        web.setWebViewClient(new WebViewClient() {
            private boolean started;

            @Override
            public void onPageFinished(WebView view, String url) {
                if (started || !url.startsWith("file:///android_asset/")) return;
                started = true;
                String appId = JSONObject.quote(SecureStrings.s(87));
                view.evaluateJavascript("window._verify(" + appId + ")", null);
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                // 验证页只需要本地模板；外部页面一律不在此容器内导航。
                return !request.getUrl().toString().startsWith("file:///android_asset/");
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request,
                                        android.webkit.WebResourceError error) {
                if (request.isForMainFrame()) finishWithError("安全验证页面加载失败，请检查网络");
            }
        });
        web.requestFocus();
    }

    private void finishWithResult(String ticket, String rand) {
        if (finished) return;
        finished = true;
        Intent result = new Intent();
        result.putExtra(EXTRA_TICKET, ticket);
        result.putExtra(EXTRA_RAND, rand);
        setResult(RESULT_OK, result);
        finish();
    }

    private void finishWithError(String message) {
        if (finished) return;
        finished = true;
        Intent result = new Intent();
        if (message != null) result.putExtra(EXTRA_ERROR, message);
        setResult(RESULT_CANCELED, result);
        finish();
    }

    @Override
    protected void onDestroy() {
        if (web != null) {
            web.removeJavascriptInterface("YuketangCaptcha");
            web.stopLoading();
            web.destroy();
        }
        super.onDestroy();
    }

    private final class CaptchaBridge {
        @JavascriptInterface
        public void onResult(String raw) {
            runOnUiThread(() -> {
                if (finished) return;
                try {
                    JSONObject result = new JSONObject(raw);
                    String serviceError = result.optString("errorMessage", "");
                    if (!serviceError.isEmpty()) {
                        finishWithError("安全验证不可用：" + serviceError);
                        return;
                    }
                    int ret = result.optInt("ret", -1);
                    if (ret == 2) {
                        finishWithError(null);
                        return;
                    }
                    if (ret != 0) {
                        finishWithError("安全验证未完成，请重试");
                        return;
                    }
                    String ticket = result.optString("ticket", "");
                    String rand = result.optString("randstr", "");
                    if (ticket.isEmpty() || rand.isEmpty()) {
                        finishWithError("安全验证未返回有效凭证");
                        return;
                    }
                    finishWithResult(ticket, rand);
                } catch (Exception exc) {
                    finishWithError("安全验证响应格式异常");
                }
            });
        }
    }
}
