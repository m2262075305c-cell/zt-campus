package cn.ztu.campus.ui;

import android.app.Activity;
import android.graphics.Bitmap;
import android.net.http.SslError;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.SslErrorHandler;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import cn.ztu.campus.net.JwxtClient;

/**
 * 统一身份认证登录教务（与 i昭院 里打开教务的方式一致）。
 *
 * 做法：App 内用 WebView 打开学校自己的统一身份认证页，由用户在校方页面输入密码；
 * 登录成功跳到教务后，用同一套 Cookie 去取成绩。App 不接触、不保存教务密码。
 */
public class CasLoginActivity extends Activity {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());

    private WebView web;
    private ProgressBar bar;
    private TextView status;
    private TextView retry;
    private TextView relogin;
    private TextView browse;
    private boolean fetching;
    private boolean backgrounded;
    private boolean syncQueued;
    /** 只有「刚完成学校页认证」才自动回首页；复用旧会话时停留在本页，避免闪一下就消失。 */
    private boolean autoContinue;
    private final cn.ztu.campus.net.JwxtSyncManager.Listener syncListener = this::onSyncFinished;
    /** 进来时教务会话仍有效：这时不清 Cookie，也不逼用户重新输密码。 */
    private boolean keepSession;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (!cn.ztu.campus.security.RuntimeProtection.gate(this)) return;
        WebView.setWebContentsDebuggingEnabled(cn.ztu.campus.BuildConfig.DEBUG);
        // 统一走一次配色入口，再建视图。
        Ui.init(this);
        // 1.9.5：本页承载统一身份认证密码输入，禁止截屏/录屏/投屏。
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        // 会话还在就直接复用：原来每次进本页都 removeAllCookies，等于每次都要重输密码。
        // 想换账号时点「换个账号登录」带上 force_relogin=true 才会清。
        keepSession = !getIntent().getBooleanExtra("force_relogin", false)
                && JwxtClient.hasSession();

        LinearLayout root = Ui.linear(this, true);
        root.setBackground(Ui.pageBackground());

        LinearLayout head = Ui.linear(this, true);
        int pad = Ui.pagePadding(this);
        head.setPadding(pad, Ui.dp(this, 14), pad, Ui.dp(this, 10));
        head.addView(Ui.topBar(this, "统一身份认证登录教务", this::onBackPressed));
        head.addView(Ui.caption(this,
                "在下面完成学校统一身份认证。认证成功后课表、成绩与考试会自动在后台提取，"
                        + "你可以立即返回首页浏览其他内容。密码只输入在学校页面上，本 App 不读取、不保存。"));
        status = Ui.caption(this, "正在打开认证页面…");
        status.setPadding(0, Ui.dp(this, 8), 0, 0);
        head.addView(status);
        root.addView(head);

        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        root.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 4)));

        // 某些机型/ROM 的 WebView 被禁用、正在更新或缺少 provider，new WebView() 会直接抛异常。
        // 这里必须兜住，否则用户点「统一身份认证登录教务」就是闪退；失败时退回系统浏览器。
        try {
            web = new WebView(this);
            root.addView(web, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        } catch (Throwable webError) {
            web = null;
            TextView fallback = Ui.caption(this,
                    "系统 WebView 暂时不可用（可能被禁用或正在更新）。\n"
                            + "可以点下面的按钮用系统浏览器完成统一身份认证，登录后回到 App 同步。");
            fallback.setPadding(0, Ui.dp(this, 20), 0, Ui.dp(this, 20));
            root.addView(fallback, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        }

        retry = Ui.button(this, "改用系统浏览器打开");
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        retry.setVisibility(View.GONE);
        retry.setOnClickListener(v -> openInBrowser());
        root.addView(retry, lp);

        // 复用会话时给一个明确的出口：真的想换账号，点这里清 Cookie 重新认证。
        relogin = Ui.button(this, "换个账号登录");
        relogin.setVisibility(keepSession ? View.VISIBLE : View.GONE);
        relogin.setOnClickListener(v -> {
            JwxtClient.logout();
            startActivity(new android.content.Intent(this, CasLoginActivity.class)
                    .putExtra("force_relogin", true));
            finish();
        });
        root.addView(relogin, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        browse = Ui.button(this, "后台提取，浏览其他内容");
        browse.setVisibility(View.GONE);
        browse.setOnClickListener(v -> continueBrowsing());
        root.addView(browse, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        setContentView(root);
        if (web == null) {
            status.setText("WebView 不可用，已切换为系统浏览器");
            retry.setVisibility(View.VISIBLE);
            return;
        }
        setupWeb();
        android.util.Log.i("ZTC-CAS", "keepSession=" + keepSession
                + " hasSession=" + JwxtClient.hasSession()
                + " clearCookies=" + !keepSession);
        try {
            if (keepSession) {
                // 会话有效：直接落到教务首页（用户能自己确认登录状态），后台立刻同步。
                status.setText("教务会话仍有效，正在读取课表与成绩…");
                web.loadUrl(JwxtClient.JWXT_MENU_URL);
                syncGrades(false);
            } else {
                web.loadUrl(JwxtClient.CAS_LOGIN_URL);
            }
        } catch (Throwable loadError) {
            status.setText("认证页加载失败：" + loadError.getClass().getSimpleName()
                    + "，可点下面按钮用系统浏览器打开");
            retry.setVisibility(View.VISIBLE);
        }
    }

    private void setupWeb() {
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
        // 只在「会话已失效 / 用户明确要换账号」时清 Cookie：
        // 有效旧会话会让 CAS 直接跳服务、看不到认证表单，所以失效时必须清；
        // 但会话有效时也无条件清，等于每次进来都强制重输密码（1.8.4 修）。
        if (!keepSession) {
            CookieManager.getInstance().removeAllCookies(null);
            CookieManager.getInstance().flush();
        }

        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        // 1.9.5：把 WebView 的默认开口都收紧。本页只加载学校认证页，用不到这些能力，
        // 留着只会在地票被 XSS 时扩大损失面。
        settings.setAllowFileAccess(false);              // 禁止 file:// 读取本地文件
        settings.setAllowContentAccess(false);           // 禁止 content:// 读取别的应用数据
        settings.setAllowFileAccessFromFileURLs(false);  // 禁止 file 页跨源读文件
        settings.setAllowUniversalAccessFromFileURLs(false);
        settings.setSaveFormData(false);                 // 不缓存表单（含密码框）内容
        settings.setGeolocationEnabled(false);
        settings.setMediaPlaybackRequiresUserGesture(true);
        // 混合内容：认证页全站 https，不允许降到明文子资源。
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setUserAgentString("Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36");

        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                bar.setVisibility(View.VISIBLE);
                bar.setProgress(0);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                bar.setVisibility(View.GONE);
                boolean onJwxtHome = url != null && url.contains(S(45))
                        && url.contains("/xtgl/") && !url.contains("login_slogin");
                if (onJwxtHome && !fetching) {
                    status.setText("已进入教务，正在读取成绩…");
                    syncGrades(true);
                } else if (url != null && url.contains("login_slogin")) {
                    status.setText("教务显示了自己的登录页：可以直接在这里输入账号密码，或返回用统一身份认证登录");
                } else if (url != null && url.contains(S(45)) && !url.contains("lyiotlogin")) {
                    status.setText("已进入教务，继续完成认证…");
                } else if (url != null && url.contains(S(46))) {
                    status.setText("请输入学号与统一身份认证密码完成登录");
                }
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                // 1.9.5：原来是 return false（任何地址都放行），
                // 认证页里一旦出现外链（版权页、帮助页、被注入的跳转），
                // WebView 就会在带 Cookie 的上下文里把它打开。
                // 现在只允许留在学校域内，外部链接交给系统浏览器。
                String host = hostOf(url);
                if (isSchoolHost(host)) return false;
                try {
                    startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,
                            android.net.Uri.parse(url)));
                } catch (Exception ignored) {
                }
                return true;
            }

            @Override
            public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
                // 1.9.5 安全修复：原来对 *.ztu.edu.cn 一律 handler.proceed()，等于关掉了证书校验。
                // 2026-11-30 实测 jwxt/cas 的证书链都是有效的（curl ssl_verify_result=0），
                // 也就是说这段放行从来没有必要，却给了中间人「换一张任意证书」的通行证——
                // 而本页正是用户输入统一身份认证密码的地方，放行 SSL 错误 = 明文交密码。
                //
                // 现在的策略：
                //   1) 默认 cancel（任何证书错误都不放行）；
                //   2) 只对「学校域名 + 主错误是证书过期/域名不匹配」这种可恢复情形给一次明确提示，
                //      由用户自行决定，而不是代码静默放行；
                //   3) 主机名必须严格后缀匹配（见 isSchoolHost），避免 ztu.edu.cn.evil.com。
                String host = error == null ? "" : hostOf(String.valueOf(error.getUrl()));
                if (!isSchoolHost(host)) {
                    handler.cancel();
                    return;
                }
                int primary = error == null ? -1 : error.getPrimaryError();
                boolean recoverable = primary == SslError.SSL_EXPIRED
                        || primary == SslError.SSL_IDMISMATCH
                        || primary == SslError.SSL_DATE_INVALID
                        || primary == SslError.SSL_NOTYETVALID;
                if (!recoverable) {
                    // 自签 / 不受信任的根：这是典型劫持特征，直接拒绝，不给选项。
                    handler.cancel();
                    status.setText("证书不受信任，已阻止连接：" + describeSslError(primary));
                    return;
                }
                // 可恢复的过期/域名不符：让用户看见并自己确认，绝不静默通过。
                new android.app.AlertDialog.Builder(CasLoginActivity.this)
                        .setTitle("证书提示")
                        .setMessage("学校服务器 " + host + " 的证书有问题：" + describeSslError(primary)
                                + "\n\n继续访问可能让你的账号密码被第三方看到。")
                        .setPositiveButton("仍然继续", (d, w) -> handler.proceed())
                        .setNegativeButton("取消", (d, w) -> handler.cancel())
                        .setCancelable(false)
                        .show();
            }
        });
        web.setWebChromeClient(new android.webkit.WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                bar.setProgress(newProgress);
            }

            @Override
            public void onReceivedTitle(WebView view, String title) {
                android.util.Log.i("ZTC-CAS", "page title=" + title);
                view.evaluateJavascript(
                        "(document.title||'') + '||' + (document.body? document.body.innerText.replace(/\\s+/g,' ').slice(0,120) : 'no-body')",
                        value -> android.util.Log.i("ZTC-CAS", "dom=" + value));
            }
        });
    }

    /** 短别名：常量池加密后取值变长，收一下可读性。 */
    private static String S(int index) {
        return cn.ztu.campus.security.SecureStrings.s(index);
    }

    /** 严格后缀匹配学校域名，避免 ztu.edu.cn.evil.com 这种「包含」绕过。 */
    private static boolean isSchoolHost(String host) {
        if (host == null) return false;
        String h = host.toLowerCase();
        return h.equals(S(43)) || h.endsWith(S(44));
    }

    /** 从 URL 里取主机名；解析失败返回空串（会被 isSchoolHost 判否）。 */
    private static String hostOf(String url) {
        if (url == null) return "";
        try {
            String host = android.net.Uri.parse(url).getHost();
            return host == null ? "" : host;
        } catch (Exception exc) {
            return "";
        }
    }

    private static String describeSslError(int primary) {
        switch (primary) {
            case SslError.SSL_EXPIRED: return "证书已过期";
            case SslError.SSL_IDMISMATCH: return "证书与域名不符";
            case SslError.SSL_NOTYETVALID: return "证书尚未生效";
            case SslError.SSL_DATE_INVALID: return "证书日期无效";
            case SslError.SSL_UNTRUSTED: return "证书颁发机构不受信任";
            case SslError.SSL_INVALID: return "证书格式错误";
            default: return "证书校验失败";
        }
    }

    private void syncGrades(boolean autoContinue) {
        if (syncQueued) return;
        this.autoContinue = autoContinue;
        fetching = true;
        syncQueued = true;
        // 会话 Cookie 立即落盘；完整课表/成绩/考试提取归应用级任务，不再归这个页面所有。
        CookieManager.getInstance().flush();
        cn.ztu.campus.net.JwxtSyncManager.requestAllAfterCookie(
                getApplicationContext(), syncListener, 1500L);
        status.setText("教务已连接，正在后台提取课表、成绩与考试…");
        browse.setVisibility(View.VISIBLE);
        // 只有刚完成学校页认证才自动回首页；复用旧会话时停在当前页，
        // 否则用户点「统一身份认证」会看到页面闪一下就回到首页，像闪退。
        if (autoContinue) continueBrowsing();
    }

    private void continueBrowsing() {
        backgrounded = true;
        try {
            startActivity(new android.content.Intent(this, cn.ztu.campus.MainActivity.class)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                            | android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra("open_tab", 0));
        } catch (Exception ignored) { }
    }

    private void onSyncFinished(JwxtClient.Result result) {
        if (isFinishing() || isDestroyed()) return;
        fetching = false;
        if (result.ok) {
            status.setText(result.message + "（" + result.semester + "）");
            setResult(RESULT_OK);
            if (!backgrounded) Toast.makeText(this, "教务数据已同步", Toast.LENGTH_LONG).show();
            if (backgrounded || autoContinue) finish();
            else browse.setVisibility(View.VISIBLE);
        } else if (result.message.startsWith("还没完成") && !backgrounded) {
            status.setText("请在上方页面完成统一身份认证");
            syncQueued = false;
        } else {
            status.setText("后台读取失败：" + result.message + "；已保留上次缓存");
            retry.setVisibility(backgrounded ? View.GONE : View.VISIBLE);
            if (backgrounded) finish();
        }
    }

    private void openInBrowser() {
        try {
            startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,
                    android.net.Uri.parse(JwxtClient.CAS_LOGIN_URL)));
        } catch (Exception exc) {
            Toast.makeText(this, "没有可用的浏览器：" + exc.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public void onBackPressed() {
        if (!syncQueued && web != null && web.canGoBack()) {
            web.goBack();
            return;
        }
        if (syncQueued) {
            continueBrowsing();
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        worker.shutdownNow();
        cn.ztu.campus.net.JwxtSyncManager.removeListener(syncListener);
        if (web != null) {
            web.destroy();
            web = null;
        }
    }
}
