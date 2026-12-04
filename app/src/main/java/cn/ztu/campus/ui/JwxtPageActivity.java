package cn.ztu.campus.ui;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

/**
 * 教务功能页容器（WebView）。
 *
 * <p>为什么用 WebView 而不是原生界面：这些页面（选课、空教室、培养方案、评教、学籍）
 * 是正方系统的完整 HTML 页，每个都有独立的结构与查询表单。逐个写解析器成本极高
 * （成绩那种 jqGrid 解析就花了整轮），而且学校改版就失效。用 WebView 直接加载，
 * 数据永远跟学校一致，也不用维护解析逻辑。</p>
 *
 * <p><b>关键：必须带 {@code ?gnmkdm=<菜单码>&layout=default}</b>。
 * 实测缺这个参数时正方返回 HTTP 500「系统维护页面」——
 * 连已实现的课表/成绩也会 500，加了才 200。这不是登录问题，是正方前端路由的要求。</p>
 *
 * <p>会话复用：教务已登录时，CookieManager 里的 JSESSIONID 会自动带上，
 * 页面直接打开；未登录会跳转到校方登录页，由用户自己输密码 —— 本 App 不读取、不保存。</p>
 */
public class JwxtPageActivity extends Activity {
    /** 传递页面路径与标题。 */
    public static final String EXTRA_PATH = "path";
    public static final String EXTRA_TITLE = "title";

    /** 教务主页根（用于判断是否需要跳登录）。 */
    private static final String JWXT_ROOT = "https://jwxt.ztu.edu.cn";

    private WebView web;
    private ProgressBar progress;
    private LinearLayout expiredBox;
    private TextView hint;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.init(this);

        String path = getIntent().getStringExtra(EXTRA_PATH);
        String title = getIntent().getStringExtra(EXTRA_TITLE);
        if (TextUtils.isEmpty(path)) {
            Toast.makeText(this, "缺少页面地址", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        if (TextUtils.isEmpty(title)) title = "教务";

        LinearLayout root = Ui.linear(this, true);
        root.setBackground(Ui.pageBackground());

        // 顶部条：标题 + 返回
        LinearLayout bar = Ui.linear(this, false);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 8));
        TextView back = Ui.text(this, "‹", 26, Ui.TEXT);
        back.setPadding(0, 0, Ui.dp(this, 12), 0);
        back.setOnClickListener(v -> finish());
        bar.addView(back);
        bar.addView(Ui.bold(this, title, 17, Ui.TEXT),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView reload = Ui.outlineButton(this, "刷新");
        reload.setOnClickListener(v -> web.reload());
        bar.addView(reload);
        root.addView(bar);

        // 加载进度
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setVisibility(View.GONE);
        root.addView(progress, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 3)));

        // 提示行（出错时显示原因）
        hint = Ui.caption(this, "");
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(Ui.dp(this, 14), Ui.dp(this, 6), Ui.dp(this, 14), Ui.dp(this, 6));
        hint.setVisibility(View.GONE);
        root.addView(hint);

        web = new WebView(this);
        configureWeb();
        root.addView(web, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(root);

        // 关键：清掉服务端在登录页分配的那个匿名 JSESSIONID（path=/）。
        // 它与真实会话（path=/jwglxt）同名，WebView 会把两个都发出去，
        // 服务端取到匿名那个就会判定未登录（实测踩过）。
        CookieManager.getInstance().setCookie(JWXT_ROOT, "JSESSIONID=; Max-Age=0; path=/");
        CookieManager.getInstance().flush();

        String url = path.startsWith("http") ? path : JWXT_ROOT + path;
        String ck = CookieManager.getInstance().getCookie("https://jwxt.ztu.edu.cn/jwglxt/");
        android.util.Log.i("ZTC-Jwxt", "loadUrl=" + url);
        android.util.Log.i("ZTC-Jwxt", "cookie=" + (ck == null ? "null" : ck.replaceAll("(?<==)[^;]{8,}", "***")));
        web.loadUrl(url);
    }

    private void configureWeb() {
        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(web, true);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setSupportZoom(true);
        // 正方页面是 http 回跳，明文必须放行（network_security_config 已对 ztu.edu.cn 放行）
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                // 只在本实例内跳转，不开外部浏览器
                view.loadUrl(url);
                return true;
            }

            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                android.util.Log.i("ZTC-Jwxt", "onPageStarted: " + url);
                progress.setVisibility(View.VISIBLE);
                hint.setVisibility(View.GONE);
                // 落到登录页说明会话失效，如实提示
                if (url != null && url.contains("login_slogin")) {
                    showSessionExpired();
                }
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                progress.setVisibility(View.GONE);
            }

            @Override
            public void onReceivedError(WebView view, int errorCode, String description, String failingUrl) {
                progress.setVisibility(View.GONE);
                hint.setText("页面加载失败：" + description);
                hint.setVisibility(View.VISIBLE);
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                progress.setProgress(newProgress);
                progress.setVisibility(newProgress >= 100 ? View.GONE : View.VISIBLE);
            }
        });
    }

    /**
     * 会话失效：隐藏 WebView，给出直接去登录的按钮。
     *
     * <p>正方教务的登录状态约 1 小时过期。失效时服务端会分配一个匿名 JSESSIONID（path=/），
     * 与真实会话（path=/jwglxt）同名并存，可能互相干扰。这里提示用户重新登录，
     * 密码仍只在学校自己的页面上输入。</p>
     */
    private void showSessionExpired() {
        progress.setVisibility(View.GONE);
        hint.setVisibility(View.GONE);
        web.setVisibility(View.GONE);

        if (expiredBox == null) {
            expiredBox = Ui.linear(this, true);
            expiredBox.setGravity(Gravity.CENTER);
            expiredBox.setPadding(Ui.dp(this, 30), Ui.dp(this, 60), Ui.dp(this, 30), Ui.dp(this, 30));
            expiredBox.addView(Ui.bold(this, "教务会话已失效", 18, Ui.TEXT));
            TextView desc = Ui.text(this,
                    "正方教务的登录状态约 1 小时后过期。重新登录一次即可，密码只在学校自己的认证页面上输入，本 App 不读取、不保存。",
                    13, Ui.MUTED);
            desc.setGravity(Gravity.CENTER);
            desc.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 22));
            expiredBox.addView(desc);

            TextView go = Ui.button(this, "去登录教务");
            go.setOnClickListener(v -> {
                try {
                    startActivity(new android.content.Intent(this, cn.ztu.campus.ui.CasLoginActivity.class));
                } catch (Exception exc) {
                    Toast.makeText(this, "无法打开登录页：" + exc.getMessage(), Toast.LENGTH_LONG).show();
                }
            });
            expiredBox.addView(go);

            TextView retry = Ui.outlineButton(this, "我已在别处登录，重试");
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Ui.dp(this, 10);
            retry.setOnClickListener(v -> {
                expiredBox.setVisibility(View.GONE);
                web.setVisibility(View.VISIBLE);
                web.reload();
            });
            expiredBox.addView(retry, lp);

            ViewGroup parent = (ViewGroup) web.getParent();
            parent.addView(expiredBox, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        }
        expiredBox.setVisibility(View.VISIBLE);
    }

    @Override
    public void onBackPressed() {
        if (web != null && web.canGoBack()) {
            web.goBack();
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        if (web != null) {
            web.stopLoading();
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }
}
