package cn.ztu.campus.ui;

import android.app.Activity;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import cn.ztu.campus.data.Identity;
import cn.ztu.campus.data.Models;
import cn.ztu.campus.data.NewsSource;
import cn.ztu.campus.data.Repository;
import cn.ztu.campus.net.ApiClient;
import cn.ztu.campus.net.ApiConfig;
import cn.ztu.campus.net.ApiResult;
import cn.ztu.campus.net.Handshake;
import cn.ztu.campus.net.SchoolApi;
import cn.ztu.campus.net.Session;

/**
 * 普通用户唯一需要的登录入口：学号 + 密码 → 登录并同步。
 *
 * 设备握手、协议加密、会话保存、业务同步都在后台自动完成，用户不需要理解接口设置。
 * 本页使用移动平台账号密码；教务统一身份认证另在 CasLoginActivity 打开学校页面，
 * 两套密码不混用，App 不读取、不保存教务密码。
 */
public class LoginActivity extends Activity {
    public static final String EXTRA_USER = "login_user";
    public static final String EXTRA_PASS = "login_pass";

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private ApiConfig config;
    private EditText account;
    private EditText password;
    private Button login;
    private TextView progress;
    private TextView error;

    private TextView advanced;
    private CheckBox agreement;
    private boolean running;

    /** 已同意的协议版本号；条款正文有实质变更时递增，用户需重新勾选。 */
    private static final int AGREEMENT_VERSION = 1;
    private static final String KEY_AGREEMENT = "agreement_version";

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Ui.init(this);
        // 1.9.5：登录页禁止截屏/录屏投屏。本页有明文学号密码，
        // 截屏会被系统相册长期保留，录屏/投屏则等于当场广播。
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        config = new ApiConfig(this);

        LinearLayout root = Ui.linear(this, true);
        root.setBackground(Ui.pageBackground());
        ScrollView scroll = new ScrollView(this);
        LinearLayout body = Ui.linear(this, true);
        int pad = Ui.pagePadding(this);
        body.setPadding(pad, Ui.dp(this, 28), pad, Ui.dp(this, 24));
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(root);

        body.addView(Ui.topBar(this, "登录昭院通", this::finish));
        TextView subtitle = Ui.text(this, "使用学校账号登录，课表和通讯录会自动同步。", 15, Ui.TEXT);
        subtitle.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 24));
        body.addView(subtitle);

        LinearLayout form = Ui.card(this);
        form.setPadding(Ui.dp(this, 20), Ui.dp(this, 20), Ui.dp(this, 20), Ui.dp(this, 20));
        account = field(form, "学号", "请输入学号", InputType.TYPE_CLASS_TEXT);
        account.setAutofillHints(android.view.View.AUTOFILL_HINT_USERNAME);
        String savedUser = getIntent().getStringExtra(EXTRA_USER);
        if (TextUtils.isEmpty(savedUser)) savedUser = config.sessionUserId;
        account.setText(savedUser == null ? "" : savedUser);
        account.setSelection(account.getText().length());

        password = field(form, "密码", "请输入学校账号密码",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        password.setAutofillHints(android.view.View.AUTOFILL_HINT_PASSWORD);
        // 只在 debug 的自动化登录里传入；正式界面不预填密码，也不保存密码。
        if (cn.ztu.campus.BuildConfig.DEBUG) {
            String probePass = getIntent().getStringExtra(EXTRA_PASS);
            if (!TextUtils.isEmpty(probePass)) password.setText(probePass);
        }

        TextView privacy = Ui.caption(this, "密码只用于本次登录，不会保存。");
        privacy.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 16));
        form.addView(privacy);
        login = new Button(this);
        login.setText("登录并同步");
        login.setTextSize(15);
        login.setAllCaps(false);
        login.setMinHeight(Ui.dp(this, 48));
        login.setOnClickListener(v -> loginAndSync());
        form.addView(login, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        form.addView(agreementRow());
        progress = Ui.text(this, "", 13, Ui.PRIMARY);
        progress.setGravity(Gravity.CENTER);
        progress.setPadding(0, Ui.dp(this, 12), 0, 0);
        form.addView(progress);
        error = Ui.text(this, "", 13, Ui.RED);
        error.setGravity(Gravity.CENTER);
        error.setPadding(0, Ui.dp(this, 8), 0, 0);
        form.addView(error);
        body.addView(form);

        LinearLayout help = Ui.card(this);
        help.addView(Ui.bold(this, "登录遇到问题？", 14, Ui.TEXT));
        help.addView(Ui.caption(this, "这里使用移动平台账号密码，不是教务统一身份认证密码。"));
        TextView tips = Ui.outlineButton(this, "查看登录提示");
        tips.setOnClickListener(v -> showPasswordTips());
        LinearLayout.LayoutParams tipLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        tipLp.setMargins(0, Ui.dp(this, 10), 0, 0);
        help.addView(tips, tipLp);
        LinearLayout.LayoutParams helpLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        helpLp.setMargins(0, Ui.dp(this, 16), 0, 0);
        body.addView(help, helpLp);

        // 「高级设置与诊断」只给开发者：仅 debug 变体显示。
        if (cn.ztu.campus.BuildConfig.DEBUG) {
            advanced = Ui.outlineButton(this, "高级设置与诊断");
            advanced.setOnClickListener(v -> {
                startActivity(new android.content.Intent(this, ApiSettingsActivity.class));
            });
            LinearLayout.LayoutParams advancedLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            advancedLp.setMargins(0, Ui.dp(this, 18), 0, 0);
            body.addView(advanced, advancedLp);
        }

    }

    // ───────────────────────── 协议勾选 ─────────────────────────

    /**
     * 协议勾选行：一个 CheckBox + 两段可点击的协议名称。
     * 未勾选时登录按钮禁用（而不是只在点击时提示），避免"点了没反应"的困惑。
     */
    private View agreementRow() {
        LinearLayout row = Ui.linear(this, false);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, Ui.dp(this, 8), 0, 0);
        row.setLayoutParams(lp);

        agreement = new CheckBox(this);
        agreement.setChecked(getPreferences(Context.MODE_PRIVATE).getInt(KEY_AGREEMENT, 0) >= AGREEMENT_VERSION);
        row.addView(agreement, new ViewGroup.MarginLayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout text = Ui.linear(this, true);
        text.addView(linkText("《隐私政策》", this::showPrivacyPolicy));
        text.addView(linkText("《用户使用协议》", this::showUserAgreement));
        row.addView(text, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row.setOnClickListener(v -> {
            // 点整行 = 切换勾选，扩大点击区域；点协议名时不触发（linkText 自己消费事件）。
            agreement.setChecked(!agreement.isChecked());
        });

        // 未勾选时登录按钮置灰；勾选/取消都要同步
        agreement.setOnCheckedChangeListener((b, checked) -> login.setEnabled(checked && !running));
        login.setEnabled(agreement.isChecked());
        return row;
    }

    /** 一段带下划线、可点击的协议名称。 */
    private TextView linkText(String label, Runnable open) {
        TextView t = Ui.text(this, label, 13, Ui.PRIMARY);
        t.setPaintFlags(t.getPaintFlags() | android.graphics.Paint.UNDERLINE_TEXT_FLAG);
        t.setPadding(0, Ui.dp(this, 2), Ui.dp(this, 6), Ui.dp(this, 2));
        t.setOnClickListener(v -> open.run());
        return t;
    }

    private void rememberAgreement() {
        getPreferences(Context.MODE_PRIVATE).edit().putInt(KEY_AGREEMENT, AGREEMENT_VERSION).apply();
    }

    private void showPrivacyPolicy() {
        showAgreement("隐私政策", "agreement/privacy-policy.txt");
    }

    private void showUserAgreement() {
        showAgreement("用户使用协议", "agreement/user-agreement.txt");
    }

    private void showAgreement(String title, String asset) {
        TextView text = Ui.text(this, readAsset(asset), 14, Ui.TEXT);
        text.setTextIsSelectable(true);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(text);
        new android.app.AlertDialog.Builder(this).setTitle(title).setView(scroll)
                .setPositiveButton("我知道了", null).show();
    }

    /** 读取 assets 里的协议正文（UTF-8）。协议是长文本，放 assets 而不是 dex 字符串表。 */
    private String readAsset(String name) {
        try {
            java.io.InputStream in = getAssets().open(name);
            try {
                java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                return out.toString("UTF-8");
            } finally {
                in.close();
            }
        } catch (Exception e) {
            return "协议正文加载失败，请稍后重试。";
        }
    }

    // ───────────────────────── 表单 ─────────────────────────

    private EditText field(LinearLayout parent, String label, String hint, int inputType) {
        TextView caption = Ui.bold(this, label, 13, Ui.TEXT);
        caption.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 7));
        parent.addView(caption);
        EditText input = Ui.input(this, hint);
        input.setId(View.generateViewId());
        caption.setLabelFor(input.getId());
        input.setInputType(inputType);
        input.setMaxLines(1);
        parent.addView(input);
        return input;
    }

    private void loginAndSync() {
        if (running) return;
        if (!agreement.isChecked()) {
            Toast.makeText(this, "请先阅读并勾选《隐私政策》和《用户使用协议》", Toast.LENGTH_SHORT).show();
            return;
        }
        final String user = account.getText().toString().trim();
        final String pass = password.getText().toString();
        if (TextUtils.isEmpty(user)) {
            account.setError("请输入学号");
            account.requestFocus();
            return;
        }
        if (TextUtils.isEmpty(pass)) {
            password.setError("请输入密码");
            password.requestFocus();
            return;
        }
        running = true;
        login.setEnabled(false);
        if (advanced != null) advanced.setEnabled(false);
        account.setEnabled(false);
        password.setEnabled(false);
        error.setText("");
        hideKeyboard();
        progress.setText("正在登录，请稍候…");

        worker.execute(() -> {
            // 换账号时清掉上一位同学的身份，避免登录失败仍显示旧姓名。
            if (!TextUtils.isEmpty(config.sessionUserId) && !config.sessionUserId.equals(user)) {
                config.clearSession();
                Identity.clear(this);
            }
            ApiClient client = new ApiClient(config);
            SchoolApi api = new SchoolApi(client);
            if (TextUtils.isEmpty(config.uniqueCode) || !client.canEncrypt()) {
                progress("正在准备设备登录环境…");
                Handshake.Outcome outcome = api.handshake();
                if (!outcome.ok) {
                    finishFailure("暂时连不上学校服务，请检查网络后重试", Handshake.describe(outcome));
                    return;
                }
                Handshake.apply(config, outcome);
                // ApiClient 缓存了握手前的配置，后续请求必须重建。
                client = new ApiClient(config);
                api = new SchoolApi(client);
            }
            progress("正在验证账号…");
            ApiResult loginResult = api.loginAndCapture(config, user, pass, config.schoolId);
            if (!loginResult.isSuccess()) {
                finishFailure("账号或密码不正确，请检查后重试",
                        "登录返回 HTTP " + loginResult.status + " · " + loginResult.summary());
                return;
            }
            Session session = SchoolApi.parseSession(loginResult);
            if (session == null || TextUtils.isEmpty(session.sessionKey)) {
                finishFailure("登录未成功，请稍后重试", "登录成功但响应中没有 sessionKey");
                return;
            }
            Repository repository = new Repository(this);
            progress("正在同步课表…");
            Repository.SyncReport report = repository.sync();
            progress("正在同步通讯录…");
            String contacts = repository.syncContacts();
            String news = new NewsSource(this).syncTabs();
            int courseCount = repository.getCourses(this).size();
            Identity.Profile profile = Identity.of(this);
            String name = profile.hasName() ? "，" + profile.name : "";
            repository.cacheMeta("登录后自动同步 · 课表 " + courseCount + " 门 · 通讯录 "
                    + repository.getContacts().size() + " 人");
            ui.post(() -> {
                running = false;
                if (isFinishing()) return;
                rememberAgreement();
                Toast.makeText(this, "登录成功" + name + "，课表已同步：" + courseCount + " 门",
                        Toast.LENGTH_LONG).show();
                setResult(RESULT_OK);
                finish();
                // 登录成功直接回首页，让用户立刻看到已同步的课表与身份，不再停留在登录页。
                android.content.Intent home = new android.content.Intent(this, cn.ztu.campus.MainActivity.class)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK
                                | android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        .putExtra("open_tab", 0);
                startActivity(home);
            });
            // 同步详情仅供诊断排错，不向普通用户展示接口/会话原文。
            android.util.Log.i("ZTC-Login", "sync success=" + report.success
                    + " courses=" + courseCount + " contacts=" + contacts
                    + " news=" + news);
        });
    }

    private void progress(String message) {
        ui.post(() -> {
            if (progress != null) progress.setText(message);
        });
    }

    private void finishFailure(String message, String diagnostic) {
        android.util.Log.i("ZTC-Login", "login failed: " + diagnostic);
        ui.post(() -> {
            running = false;
            // 重新启用登录按钮时仍要尊重勾选状态：登录过程中用户可能取消了勾选。
            login.setEnabled(agreement.isChecked());
            if (advanced != null) advanced.setEnabled(true);
            account.setEnabled(true);
            password.setEnabled(true);
            progress.setText("");
            error.setText(message);
            password.setText("");
            password.requestFocus();
        });
    }

    private void hideKeyboard() {
        View focused = getCurrentFocus();
        if (focused == null) return;
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(focused.getWindowToken(), 0);
    }

    private void showPasswordTips() {
        TextView loading = Ui.caption(this, "正在读取学校的登录提示…");
        worker.execute(() -> {
            ApiResult result = new SchoolApi(new ApiClient(config)).passTips();
            String text = "请使用学号与移动平台账号密码登录。\n\n如果密码不正确，请到学校账号找回页面处理；"
                    + "教务统一身份认证密码请在教务登录页单独输入。";
            if (result.isSuccess() && !TextUtils.isEmpty(result.data)) {
                try {
                    org.json.JSONObject object = new org.json.JSONObject(result.data);
                    String tip = object.optString("lyyd3_pass_tip", "");
                    if (!TextUtils.isEmpty(tip)) text = tip + "\n\n" + text;
                } catch (Exception ignored) { }
            }
            final String content = text;
            ui.post(() -> new android.app.AlertDialog.Builder(this).setTitle("登录提示")
                    .setMessage(content).setPositiveButton("知道了", null).show());
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        worker.shutdownNow();
    }
}
