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
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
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
    public static final String EXTRA_GATE = "login_gate";

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private ApiConfig config;
    private EditText account;
    private EditText password;
    private Button login;
    private LinearLayout progressRow;
    private ProgressBar progressBar;
    private TextView progress;
    private TextView error;
    private TextView passwordToggle;
    private TextView accountCaption;
    private TextView passwordCaption;
    private TextView loginModeTitle;
    private TextView loginModeSubtitle;
    private TextView privacyNote;
    private View reloginContainer;
    private TextView smsToggle;
    private boolean smsMode;
    private boolean sendingCode;
    private long smsCooldownUntil;
    private final Runnable cooldownTick = new Runnable() {
        @Override public void run() {
            updateSendCodeState();
            if (smsMode && smsCooldownUntil > System.currentTimeMillis()) ui.postDelayed(this, 1000L);
        }
    };

    private TextView advanced;
    private GlassCheckbox agreement;
    private GlassCheckbox relogin;
    private boolean running;

    /** 已同意的协议版本号；条款正文有实质变更时递增，用户需重新勾选。 */
    private static final int AGREEMENT_VERSION = 4;
    private static final String KEY_AGREEMENT = "agreement_version";

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (!cn.ztu.campus.security.RuntimeProtection.gate(this)) return;
        Ui.init(this);
        // 1.9.5：登录页禁止截屏/录屏投屏。本页有明文学号密码，
        // 截屏会被系统相册长期保留，录屏/投屏则等于当场广播。
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        config = new ApiConfig(this);

        LinearLayout root = Ui.linear(this, true);
        root.setBackground(Ui.pageBackground());
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        LinearLayout body = Ui.linear(this, true);
        int pad = Ui.pagePadding(this);
        body.setPadding(0, 0, 0, Ui.dp(this, 24));
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(root);

        body.addView(buildHeader());

        LinearLayout form = Ui.card(this);
        form.setPadding(Ui.dp(this, 20), Ui.dp(this, 20), Ui.dp(this, 20), Ui.dp(this, 20));
        LinearLayout formTitle = Ui.linear(this, false);
        formTitle.setGravity(Gravity.CENTER_VERTICAL);
        loginModeTitle = Ui.bold(this, "账号登录", 18, Ui.TEXT);
        formTitle.addView(loginModeTitle,
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        formTitle.addView(Ui.pill(this, "移动平台", Ui.withAlpha(Ui.PRIMARY, 20), Ui.PRIMARY));
        form.addView(formTitle);
        TextView formSubtitle = Ui.caption(this, "使用学号或手机号与学校移动平台密码");
        loginModeSubtitle = formSubtitle;
        formSubtitle.setPadding(0, Ui.dp(this, 3), 0, Ui.dp(this, 12));
        form.addView(formSubtitle);

        account = field(form, "学号", "请输入学号", InputType.TYPE_CLASS_TEXT);
        account.setInputType(InputType.TYPE_CLASS_NUMBER);
        account.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        account.setAutofillHints(android.view.View.AUTOFILL_HINT_USERNAME);
        String savedUser = getIntent().getStringExtra(EXTRA_USER);
        if (TextUtils.isEmpty(savedUser)) savedUser = config.sessionUserId;
        account.setText(savedUser == null ? "" : savedUser);
        account.setSelection(account.getText().length());

        password = passwordField(form);
        password.setAutofillHints(android.view.View.AUTOFILL_HINT_PASSWORD);
        password.setImeOptions(EditorInfo.IME_ACTION_DONE);
        password.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                if (login.isEnabled()) loginAndSync();
                else hideKeyboard();
                return true;
            }
            return false;
        });
        // 只在 debug 的自动化登录里传入；正式界面不预填密码，也不保存密码。
        if (cn.ztu.campus.BuildConfig.DEBUG) {
            String probePass = getIntent().getStringExtra(EXTRA_PASS);
            if (!TextUtils.isEmpty(probePass)) password.setText(probePass);
        }

        privacyNote = Ui.caption(this,
                "勾选「自动续期」后，密码仅用 Android Keystore 加密保存在本机，"
                        + "用于会话过期后自动重新登录；不勾选则密码只用于本次登录，不会保存。");
        privacyNote.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 4));
        form.addView(privacyNote);
        reloginContainer = reloginRow();
        form.addView(reloginContainer);
        form.addView(agreementRow());

        login = new Button(this);
        login.setText("登录并同步");
        login.setTextSize(15);
        login.setAllCaps(false);
        login.setTextColor(Ui.WHITE);
        login.setGravity(Gravity.CENTER);
        login.setMinHeight(Ui.dp(this, 48));
        login.setPadding(Ui.dp(this, 16), Ui.dp(this, 10),
                Ui.dp(this, 16), Ui.dp(this, 10));
        login.setBackground(Ui.round(this, Ui.PRIMARY, 14));
        login.setOnClickListener(v -> loginAndSync());
        LinearLayout.LayoutParams loginLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        loginLp.topMargin = Ui.dp(this, 12);
        form.addView(login, loginLp);

        LinearLayout alternatives = Ui.linear(this, false);
        alternatives.setGravity(Gravity.CENTER);
        alternatives.setPadding(0, Ui.dp(this, 12), 0, 0);
        smsToggle = Ui.text(this, "短信验证码登录", 14, Ui.PRIMARY);
        smsToggle.setGravity(Gravity.CENTER);
        smsToggle.setContentDescription("切换到短信验证码登录");
        smsToggle.setOnClickListener(v -> setSmsMode(!smsMode));
        alternatives.addView(smsToggle, new LinearLayout.LayoutParams(0, Ui.dp(this, 48), 1));
        form.addView(alternatives);
        applyLoginMode();
        updateLoginState();

        progressRow = Ui.linear(this, false);
        progressRow.setGravity(Gravity.CENTER);
        progressRow.setPadding(0, Ui.dp(this, 12), 0, 0);
        progressBar = new ProgressBar(this);
        progressRow.addView(progressBar, new LinearLayout.LayoutParams(
                Ui.dp(this, 20), Ui.dp(this, 20)));
        progress = Ui.text(this, "", 13, Ui.PRIMARY);
        progress.setPadding(Ui.dp(this, 8), 0, 0, 0);
        progressRow.addView(progress);
        progressRow.setVisibility(View.GONE);
        form.addView(progressRow);
        error = Ui.text(this, "", 13, Ui.RED);
        error.setGravity(Gravity.CENTER);
        error.setPadding(0, Ui.dp(this, 8), 0, 0);
        error.setVisibility(View.GONE);
        error.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        form.addView(error);
        LinearLayout.LayoutParams formLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        formLp.setMargins(pad, Ui.dp(this, -28), pad, 0);
        body.addView(form, formLp);

        LinearLayout help = Ui.card(this);
        LinearLayout helpRow = Ui.linear(this, false);
        helpRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout helpText = Ui.linear(this, true);
        helpText.addView(Ui.bold(this, "账号或密码无法登录？", 14, Ui.TEXT));
        helpText.addView(Ui.caption(this, "查看学校登录提示与两种账号的区别"));
        helpRow.addView(helpText, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        helpRow.addView(Ui.text(this, "›", 24, Ui.PRIMARY));
        help.addView(helpRow);
        help.setContentDescription("查看登录提示与账号区别");
        help.setOnClickListener(v -> showPasswordTips());
        Ui.selectable(help);
        LinearLayout.LayoutParams helpLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        helpLp.setMargins(pad, Ui.dp(this, 14), pad, 0);
        body.addView(help, helpLp);

        // 「高级设置与诊断」只给开发者：仅 debug 变体显示。
        if (cn.ztu.campus.BuildConfig.DEBUG) {
            advanced = Ui.outlineButton(this, "高级设置与诊断");
            advanced.setOnClickListener(v -> {
                startActivity(new android.content.Intent(this, ApiSettingsActivity.class));
            });
            LinearLayout.LayoutParams advancedLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            advancedLp.setMargins(pad, Ui.dp(this, 14), pad, 0);
            body.addView(advanced, advancedLp);
        }

    }

    /** 与门户一致的品牌区；首次启动的登录门禁页没有误导性的返回箭头。 */
    private View buildHeader() {
        LinearLayout header = Ui.linear(this, true);
        int pad = Ui.pagePadding(this);
        header.setPadding(pad, Ui.dp(this, 18), pad, Ui.dp(this, 42));
        android.graphics.drawable.GradientDrawable background =
                new android.graphics.drawable.GradientDrawable(
                        android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                        new int[]{Ui.PRIMARY_DARK, Ui.PRIMARY, Ui.GRADIENT_END});
        background.setCornerRadii(new float[]{0, 0, 0, 0,
                Ui.dp(this, 28), Ui.dp(this, 28), Ui.dp(this, 28), Ui.dp(this, 28)});
        header.setBackground(background);

        if (!getIntent().getBooleanExtra(EXTRA_GATE, isTaskRoot())) {
            LinearLayout backRow = Ui.linear(this, false);
            android.widget.ImageView back = Ui.backButton(this, this::finish, true);
            backRow.addView(back, new LinearLayout.LayoutParams(
                    Ui.dp(this, 48), Ui.dp(this, 48)));
            header.addView(backRow);
        }

        LinearLayout brand = Ui.linear(this, false);
        brand.setGravity(Gravity.CENTER_VERTICAL);
        TextView logo = Ui.bold(this, "昭", 21, Ui.PRIMARY);
        logo.setGravity(Gravity.CENTER);
        logo.setBackground(Ui.round(this, Ui.WHITE, 15));
        brand.addView(logo, new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)));
        LinearLayout names = Ui.linear(this, true);
        names.setPadding(Ui.dp(this, 12), 0, 0, 0);
        names.addView(Ui.bold(this, "昭院通", 22, Ui.WHITE));
        names.addView(Ui.text(this, "ZHAOTONG UNIVERSITY", 9, Ui.withAlpha(Ui.WHITE, 190)));
        brand.addView(names);
        header.addView(brand);

        TextView welcome = Ui.bold(this, "欢迎回来", 25, Ui.WHITE);
        welcome.setPadding(0, Ui.dp(this, 18), 0, 0);
        header.addView(welcome);
        TextView subtitle = Ui.text(this, "登录后同步你的课表、通讯录与校园快讯", 13,
                Ui.withAlpha(Ui.WHITE, 210));
        subtitle.setPadding(0, Ui.dp(this, 4), 0, 0);
        header.addView(subtitle);
        return header;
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

        agreement = new GlassCheckbox(this);
        agreement.setChecked(getPreferences(Context.MODE_PRIVATE).getInt(KEY_AGREEMENT, 0) >= AGREEMENT_VERSION);
        LinearLayout.LayoutParams checkLp = new LinearLayout.LayoutParams(
                Ui.dp(this, 22), Ui.dp(this, 22));
        checkLp.rightMargin = Ui.dp(this, 8);
        row.addView(agreement, checkLp);

        agreement.setContentDescription("同意隐私政策和用户使用协议");
        LinearLayout text = Ui.linear(this, true);
        text.addView(Ui.caption(this, "已阅读并同意以下协议"));
        LinearLayout links = Ui.linear(this, false);
        links.addView(linkText("《隐私政策》", this::showPrivacyPolicy));
        links.addView(linkText("《用户使用协议》", this::showUserAgreement));
        text.addView(links);
        row.addView(text, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row.setOnClickListener(v -> {
            // 点整行 = 切换勾选，扩大点击区域；点协议名时不触发（linkText 自己消费事件）。
            agreement.toggle();
        });

        // 未勾选时登录按钮置灰；勾选/取消都要同步
        agreement.setOnCheckedChangeListener((b, checked) -> updateLoginState());
        return row;
    }

    private void updateLoginState() {
        if (login == null) return;
        boolean enabled = agreement != null && agreement.isChecked() && !running && !sendingCode;
        login.setEnabled(enabled);
        login.setAlpha(enabled ? 1f : 0.46f);
        login.setText(running ? "正在登录…" : (smsMode ? "验证码登录并同步" : "登录并同步"));
        updateSendCodeState();
    }

    /** 自动续期勾选：默认开；勾选即授权把密码加密留在本机用于静默重登。 */
    private View reloginRow() {
        LinearLayout row = Ui.linear(this, false);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, Ui.dp(this, 8), 0, 0);
        row.setLayoutParams(lp);

        relogin = new GlassCheckbox(this);
        relogin.setChecked(config.autoRelogin);
        LinearLayout.LayoutParams checkLp = new LinearLayout.LayoutParams(
                Ui.dp(this, 22), Ui.dp(this, 22));
        checkLp.rightMargin = Ui.dp(this, 8);
        row.addView(relogin, checkLp);

        relogin.setContentDescription("自动续期，保存密码以便会话过期后自动重新登录");
        LinearLayout text = Ui.linear(this, true);
        text.addView(Ui.caption(this, "自动续期（推荐）"));
        text.addView(Ui.caption(this, "会话过期后自动重新登录，省去反复输密码"));
        row.addView(text, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row.setOnClickListener(v -> relogin.toggle());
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
        AgreementDialog.showPrivacy(this);
    }

    private void showUserAgreement() {
        AgreementDialog.showUserAgreement(this);
    }

    // ───────────────────────── 表单 ─────────────────────────

    private EditText field(LinearLayout parent, String label, String hint, int inputType) {
        TextView caption = Ui.bold(this, label, 13, Ui.TEXT);
        if ("学号".equals(label)) accountCaption = caption;
        caption.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 7));
        parent.addView(caption);
        GlassInput glassInput = new GlassInput(this, hint);
        glassInput.editText().setId(View.generateViewId());
        caption.setLabelFor(glassInput.editText().getId());
        glassInput.setInputType(inputType);
        parent.addView(glassInput);
        return glassInput.editText();
    }

    /** 密码框右侧提供 48dp 的明文/密文切换，切换时保留光标位置。 */
    private EditText passwordField(LinearLayout parent) {
        TextView caption = Ui.bold(this, "密码", 13, Ui.TEXT);
        passwordCaption = caption;
        caption.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 7));
        parent.addView(caption);

        FrameLayout box = Ui.frame(this);
        EditText input = Ui.input(this, "请输入学校账号密码");
        input.setId(View.generateViewId());
        caption.setLabelFor(input.getId());
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        input.setMaxLines(1);
        // 数字键盘（短信验证码）会重置 EditText 的测量高度，导致输入框塌成一行文字；
        // 固定最小高度并垂直居中，保证两种模式高度一致。
        input.setMinHeight(Ui.dp(this, 46));
        input.setMinimumHeight(Ui.dp(this, 46));
        input.setGravity(Gravity.CENTER_VERTICAL);
        input.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 62), 0);
        box.addView(input, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        passwordToggle = Ui.bold(this, "显示", 12, Ui.PRIMARY);
        passwordToggle.setGravity(Gravity.CENTER);
        passwordToggle.setContentDescription("显示密码");
        passwordToggle.setOnClickListener(v -> {
            if (smsMode) sendSmsCode(); else togglePasswordVisibility(input);
        });
        FrameLayout.LayoutParams toggleLp = new FrameLayout.LayoutParams(
                Ui.dp(this, 56), Ui.dp(this, 48), Gravity.END | Gravity.CENTER_VERTICAL);
        box.addView(passwordToggle, toggleLp);
        parent.addView(box);
        return input;
    }

    private void setSmsMode(boolean enabled) {
        if (running || sendingCode || smsMode == enabled) return;
        smsMode = enabled;
        String currentAccount = account.getText().toString().trim();
        if (enabled && !cn.ztu.campus.data.LoginInputPolicy.isPhone(currentAccount)) account.setText("");
        if (!enabled && cn.ztu.campus.data.LoginInputPolicy.isPhone(currentAccount)) account.setText("");
        password.setText("");
        password.setError(null);
        account.setError(null);
        error.setVisibility(View.GONE);
        hideKeyboard();
        applyLoginMode();
    }

    private void applyLoginMode() {
        if (accountCaption == null || passwordCaption == null) return;
        loginModeTitle.setText(smsMode ? "短信登录" : "账号登录");
        loginModeSubtitle.setText(smsMode ? "使用学校绑定的手机号和短信验证码"
                : "使用学号或手机号与学校移动平台密码");
        accountCaption.setText(smsMode ? "手机号" : "学号 / 手机号");
        account.setHint(smsMode ? "请输入学校绑定的手机号" : "请输入学号或绑定手机号");
        account.setInputType(smsMode ? InputType.TYPE_CLASS_PHONE : InputType.TYPE_CLASS_NUMBER);
        account.setSelection(account.getText().length());
        passwordCaption.setText(smsMode ? "短信验证码" : "密码");
        password.setHint(smsMode ? "请输入短信验证码" : "请输入学校账号密码");
        if (smsMode) {
            password.setInputType(InputType.TYPE_CLASS_NUMBER);
            password.setTypeface(android.graphics.Typeface.DEFAULT);
        } else {
            applyPasswordVisibility(password, false);
        }
        // setInputType 会重建输入法/布局参数，这里每次把最小高度补回去（1.9.49 同类问题）。
        password.setMinHeight(Ui.dp(this, 46));
        password.setMinimumHeight(Ui.dp(this, 46));
        password.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout.LayoutParams toggleLp = (FrameLayout.LayoutParams) passwordToggle.getLayoutParams();
        toggleLp.width = Ui.dp(this, smsMode ? 104 : 56);
        passwordToggle.setLayoutParams(toggleLp);
        password.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, smsMode ? 110 : 62), 0);
        privacyNote.setText(smsMode
                ? "验证码只用于本次登录，不会保存。请使用学校账号已绑定的手机号；短信登录不提供密码自动续期。"
                : "勾选「自动续期」后，密码仅用 Android Keystore 加密保存在本机，用于会话过期后自动重新登录；不勾选则密码只用于本次登录，不会保存。");
        reloginContainer.setVisibility(smsMode ? View.GONE : View.VISIBLE);
        smsToggle.setText(smsMode ? "返回账号密码登录" : "短信验证码登录");
        smsToggle.setContentDescription(smsMode ? "返回账号密码登录" : "切换到短信验证码登录");
        updateSendCodeState();
        updateLoginState();
    }

    private void updateSendCodeState() {
        if (passwordToggle == null) return;
        if (!smsMode) {
            passwordToggle.setEnabled(!running);
            boolean showing = password.getInputType() == (InputType.TYPE_CLASS_TEXT
                    | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
            passwordToggle.setText(showing ? "隐藏" : "显示");
            passwordToggle.setContentDescription(showing ? "隐藏密码" : "显示密码");
            return;
        }
        int seconds = cn.ztu.campus.data.LoginInputPolicy.remainingSeconds(
                System.currentTimeMillis(), smsCooldownUntil);
        passwordToggle.setText(cn.ztu.campus.data.LoginInputPolicy.sendButtonText(seconds));
        passwordToggle.setContentDescription(seconds > 0 ? "短信验证码已发送，" + seconds + "秒后可重发" : "获取短信验证码");
        passwordToggle.setTextSize(seconds > 0 ? 10 : 11);
        passwordToggle.setEnabled(!running && !sendingCode && seconds == 0);
        passwordToggle.setAlpha(passwordToggle.isEnabled() ? 1f : .5f);
    }

    private void sendSmsCode() {
        if (running || sendingCode) return;
        if (!agreement.isChecked()) {
            Toast.makeText(this, "请先阅读并勾选《隐私政策》和《用户使用协议》", Toast.LENGTH_SHORT).show();
            return;
        }
        String phone = account.getText().toString().trim();
        if (!cn.ztu.campus.data.LoginInputPolicy.isPhone(phone)) {
            account.setError("请输入学校绑定的 11 位手机号");
            account.requestFocus();
            return;
        }
        sendingCode = true;
        updateLoginState();
        error.setVisibility(View.GONE);
        progressRow.setVisibility(View.VISIBLE);
        progress.setText("正在请求学校发送短信…");
        updateSendCodeState();
        worker.execute(() -> {
            // 验证码发码要求设备已有有效登录会话：本机若存了自动续期凭据，
            // 先恢复会话再发码；否则服务端会回「输入手机号不合法」。
            if (!config.hasSession() || TextUtils.isEmpty(config.sessionUserId)) {
                if (TextUtils.isEmpty(config.sessionUserId)) {
                    String sid = cn.ztu.campus.data.Identity.of(this).studentId;
                    if (!TextUtils.isEmpty(sid)) {
                        config.sessionUserId = sid;
                        config.save();
                    }
                }
                if (config.canAutoRelogin()) {
                    cn.ztu.campus.net.SessionRenewer.reset();
                    boolean renewed = cn.ztu.campus.net.SessionRenewer.tryRenew(config);
                    android.util.Log.i("ZTC-SMS", "renew=" + renewed + " hasSession=" + config.hasSession());
                }
            }
            if (cn.ztu.campus.BuildConfig.DEBUG
                    && getIntent().getBooleanExtra("fresh_device", false)) {
                // 诊断：丢弃旧设备密钥并重新握手，验证“旧配对失效”是否导致发码被拒。
                config.uniqueCode = "";
                config.aesKeyBase64 = "";
                config.save();
            }
            ApiClient client = new ApiClient(config);
            SchoolApi api = new SchoolApi(client);
            if (TextUtils.isEmpty(config.uniqueCode) || !client.canEncrypt()) {
                Handshake.Outcome outcome = api.handshake();
                if (!outcome.ok) {
                    ui.post(() -> {
                        sendingCode = false;
                        updateLoginState();
                        progressRow.setVisibility(View.GONE);
                        error.setText("暂时连不上学校服务，请检查网络后重试");
                        error.setVisibility(View.VISIBLE);
                        updateSendCodeState();
                    });
                    return;
                }
                Handshake.apply(config, outcome);
                api = new SchoolApi(new ApiClient(config));
            }
            // debug 诊断：只查手机号绑定状态，不真正发短信。
            boolean checkOnly = cn.ztu.campus.BuildConfig.DEBUG
                    && getIntent().getBooleanExtra("sms_check_only", false);
            ApiResult result = checkOnly ? api.checkLoginPhone(phone) : api.sendSmsCode(phone);
            ui.post(() -> {
                sendingCode = false;
                updateLoginState();
                progressRow.setVisibility(View.GONE);
                if (result.isSuccess()) {
                    smsCooldownUntil = System.currentTimeMillis() + 60000L;
                    Toast.makeText(this, "验证码已发送，请查收学校短信", Toast.LENGTH_LONG).show();
                    password.requestFocus();
                } else {
                    error.setText(smsFailureText(result));
                    error.setVisibility(View.VISIBLE);
                }
                updateSendCodeState();
                ui.postDelayed(cooldownTick, 1000L);
            });
        });
    }

    private String smsFailureText(ApiResult result) {
        String msg = result == null || result.msg == null ? "" : result.msg;
        if (msg.contains("未绑定")) {
            return "该手机号还未绑定学校账号。请先用学号密码登录，"
                    + "或到「网上昭院 / i昭院」绑定手机号后再使用验证码登录。";
        }
        if (msg.contains("不合法")) {
            return "学校服务端未接受该手机号。请确认号码已绑定学校账号，"
                    + "并先在本机用学号密码登录过一次——验证码发送依赖设备的登录会话。";
        }
        return "验证码发送失败：" + (result == null ? "未知错误" : result.summary());
    }

    private String smsLoginFailureText(ApiResult result) {
        String msg = result == null || result.msg == null ? "" : result.msg;
        if (msg.contains("验证码")) return "验证码不正确或已过期，请重新获取。";
        if (msg.contains("未绑定")) return "该手机号还未绑定学校账号，请改用学号密码登录。";
        return "验证码登录未成功：" + (result == null ? "未知错误" : result.summary());
    }

    private void togglePasswordVisibility(EditText input) {
        boolean show = !"隐藏".contentEquals(passwordToggle.getText());
        applyPasswordVisibility(input, show);
    }

    private void applyPasswordVisibility(EditText input, boolean show) {
        int selection = input.getSelectionStart();
        input.setInputType(InputType.TYPE_CLASS_TEXT | (show
                ? InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                : InputType.TYPE_TEXT_VARIATION_PASSWORD));
        input.setTypeface(android.graphics.Typeface.DEFAULT);
        input.setSelection(Math.max(0, Math.min(selection, input.getText().length())));
        passwordToggle.setText(show ? "隐藏" : "显示");
        passwordToggle.setContentDescription(show ? "隐藏密码" : "显示密码");
    }

    private void loginAndSync() {
        if (running || sendingCode) return;
        if (!cn.ztu.campus.security.RuntimeProtection.gate(this)) return;
        if (!agreement.isChecked()) {
            Toast.makeText(this, "请先阅读并勾选《隐私政策》和《用户使用协议》", Toast.LENGTH_SHORT).show();
            return;
        }
        final String user = account.getText().toString().trim();
        final String pass = password.getText().toString();
        if (smsMode && !cn.ztu.campus.data.LoginInputPolicy.isPhone(user)) {
            account.setError("请输入学校绑定的 11 位手机号");
            account.requestFocus();
            return;
        }
        if (!smsMode && TextUtils.isEmpty(user)) {
            account.setError("请输入学号");
            account.requestFocus();
            return;
        }
        if (smsMode && !cn.ztu.campus.data.LoginInputPolicy.isSmsCode(pass)) {
            password.setError("请输入短信验证码");
            password.requestFocus();
            return;
        }
        if (!smsMode && TextUtils.isEmpty(pass)) {
            password.setError("请输入密码");
            password.requestFocus();
            return;
        }
        running = true;
        login.setEnabled(false);
        if (advanced != null) advanced.setEnabled(false);
        account.setEnabled(false);
        password.setEnabled(false);
        passwordToggle.setEnabled(false);
        agreement.setEnabled(false);
        relogin.setEnabled(false);
        error.setText("");
        error.setVisibility(View.GONE);
        hideKeyboard();
        progressRow.setVisibility(View.VISIBLE);
        progress.setText("正在登录，请稍候…");
        updateLoginState();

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
            progress(smsMode ? "正在验证手机号与短信验证码…" : "正在验证账号…");
            ApiResult loginResult = smsMode
                    ? api.loginBySmsAndCapture(config, user, pass)
                    : api.loginAndCapture(config, user, pass, config.schoolId);
            if (!loginResult.isSuccess()) {
                finishFailure(smsMode ? smsLoginFailureText(loginResult)
                                : "登录未成功，请检查账号、密码和网络后重试",
                        "登录返回 HTTP " + loginResult.status + " · " + loginResult.summary());
                return;
            }
            Session session = SchoolApi.parseSession(loginResult);
            if (session == null || TextUtils.isEmpty(session.sessionKey)) {
                finishFailure("登录未成功，请稍后重试", "登录成功但响应中没有 sessionKey");
                return;
            }
            // 登录成功才落续期凭据。短信验证码绝不保存，也不能被后续续期器当成密码使用。
            if (smsMode) {
                config.loginPassword = "";
                config.save();
            } else {
                config.applyReloginPreference(relogin.isChecked(), pass);
            }
            cn.ztu.campus.net.SessionRenewer.reset();
            Repository repository = new Repository(this);
            progress("正在同步课表…");
            Repository.SyncReport report = repository.sync();
            progress("正在同步通讯录…");
            String contacts = repository.syncContacts();
            String news = new NewsSource(this).syncTabs();
            cn.ztu.campus.widget.ScheduleWidgetProvider.updateAll(this);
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
            if (progress != null) {
                progressRow.setVisibility(View.VISIBLE);
                progress.setText(message);
            }
        });
    }

    private void finishFailure(String message, String diagnostic) {
        android.util.Log.i("ZTC-Login", "login failed: " + diagnostic);
        ui.post(() -> {
            running = false;
            updateLoginState();
            if (advanced != null) advanced.setEnabled(true);
            account.setEnabled(true);
            password.setEnabled(true);
            passwordToggle.setEnabled(true);
            agreement.setEnabled(true);
            relogin.setEnabled(true);
            progressRow.setVisibility(View.GONE);
            error.setText(message);
            error.setVisibility(View.VISIBLE);
            password.setText("");
            if (smsMode) password.setInputType(InputType.TYPE_CLASS_NUMBER);
            else applyPasswordVisibility(password, false);
            updateSendCodeState();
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
        ui.removeCallbacks(cooldownTick);
    }
}
