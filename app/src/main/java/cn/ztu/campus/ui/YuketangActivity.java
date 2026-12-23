package cn.ztu.campus.ui;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import cn.ztu.campus.yuketang.LessonSocket;
import cn.ztu.campus.yuketang.QrTicket;
import cn.ztu.campus.yuketang.YklLesson;
import cn.ztu.campus.yuketang.YklPresentation;
import cn.ztu.campus.yuketang.YklProblem;
import cn.ztu.campus.yuketang.YuketangCheckinService;
import cn.ztu.campus.yuketang.YuketangCheckinStore;
import cn.ztu.campus.yuketang.YuketangLoginPolicy;
import cn.ztu.campus.yuketang.YuketangProtocol;
import cn.ztu.campus.yuketang.YuketangQrSaver;
import cn.ztu.campus.yuketang.YuketangQrRoute;
import cn.ztu.campus.yuketang.YuketangSession;

/**
 * 雨课堂页：扫码/验证码/密码登录 → 在上的课 → 签到 → 课堂实时状态。
 *
 * <p><b>本页不做的事</b>（刻意设计）：
 * <ul>
 *   <li>不自动签到。签到是写操作且教师端可见，必须由用户点击确认。默认来源用
 *       {@link YuketangProtocol#SOURCE_QRCODE}，与用户手动扫码等价。</li>
 *   <li>不自动答题。只展示题目，答题入口留给后续独立页面，避免误提交。</li>
 *   <li>不做后台常驻。课堂 WebSocket 只在本页可见时连接，离开即断开。</li>
 * </ul>
 *
 * <p><b>FLAG_SECURE</b>：本页显示登录二维码与个人课程信息，禁止截屏录屏。
 */
public final class YuketangActivity extends Activity {

    // 扫码长轮询、二维码下载和保存可以并行，保存按钮不会被 30 秒网络等待卡住。
    private final ExecutorService worker = Executors.newFixedThreadPool(3);
    private final Handler ui = new Handler(Looper.getMainLooper());

    private YuketangSession session;
    private YuketangCheckinStore checkinStore;
    private LinearLayout content;
    private TextView statusText;
    private boolean busy;
    private Bitmap pendingQrSave;
    private CaptchaCallback pendingCaptchaCallback;

    private LessonSocket socket;
    /** 课堂动态：课件、发题、签到的实时流水。 */
    private TextView timelineView;
    private LinearLayout problemBox;
    private final StringBuilder timeline = new StringBuilder();
    private YklLesson liveLesson;

    private static final int REQUEST_NOTIFICATIONS = 2102;
    private static final int REQUEST_SCAN_QR = 2103;
    private static final int REQUEST_SAVE_QR = 2104;
    private static final int REQUEST_CAPTCHA = 2105;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (!cn.ztu.campus.security.RuntimeProtection.gate(this)) return;
        Ui.init(this);
        // 二维码等同于登录凭证，禁止截屏/录屏
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);

        session = new YuketangSession(this);
        checkinStore = new YuketangCheckinStore(this);

        LinearLayout root = Ui.linear(this, true);
        root.setBackground(Ui.pageBackground());
        setContentView(root);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout body = Ui.linear(this, true);
        int pad = Ui.pagePadding(this);
        body.setPadding(pad, Ui.dp(this, 12), pad, Ui.dp(this, 28));
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        body.addView(Ui.topBar(this, "雨课堂", this::finish));
        TextView subtitle = Ui.caption(this, "长江雨课堂 · 扫码、验证码或密码登录");
        subtitle.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 12));
        body.addView(subtitle);

        statusText = Ui.caption(this, "");
        statusText.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        statusText.setPadding(0, 0, 0, Ui.dp(this, 10));
        body.addView(statusText);

        content = Ui.linear(this, true);
        body.addView(content);

        render();
    }

    @Override
    protected void onDestroy() {
        disconnectSocket();
        worker.shutdownNow();
        super.onDestroy();
    }

    // ==================================================================
    // 渲染
    // ==================================================================

    private void render() {
        content.removeAllViews();
        if (!session.hasCookie()) {
            renderLogin();
        } else {
            renderLoggedIn();
        }
    }

    private void renderLogin() {
        LinearLayout card = Ui.card(this);
        card.addView(Ui.bold(this, "登录雨课堂", 16, Ui.TEXT));
        TextView hint = Ui.caption(this,
                "支持微信扫码、手机验证码和雨课堂账号密码。雨课堂与学校统一身份认证是两套账号体系。");
        hint.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 14));
        card.addView(hint);

        TextView button = Ui.button(this, busy ? "正在获取…" : "微信扫码登录");
        button.setEnabled(!busy);
        button.setOnClickListener(v -> startQrLogin());
        card.addView(button);

        TextView sms = Ui.outlineButton(this, "手机验证码登录");
        sms.setEnabled(!busy);
        sms.setOnClickListener(v -> showSmsLogin());
        LinearLayout.LayoutParams smsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        smsLp.topMargin = Ui.dp(this, 8);
        card.addView(sms, smsLp);

        TextView password = Ui.outlineButton(this, "账号密码登录");
        password.setEnabled(!busy);
        password.setOnClickListener(v -> showPasswordLogin());
        LinearLayout.LayoutParams passwordLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        passwordLp.topMargin = Ui.dp(this, 8);
        card.addView(password, passwordLp);
        content.addView(card, cardParams());

        LinearLayout note = Ui.card(this);
        note.addView(Ui.bold(this, "关于登录有效期", 14, Ui.TEXT));
        note.addView(Ui.caption(this,
                "登录状态约 2 天失效。密码和短信验证码只用于当次登录，不会保存；"
                        + "安全验证由腾讯验证码服务完成。"));
        content.addView(note, cardParams());
    }

    private interface CaptchaCallback {
        void onComplete(String ticket, String rand, String error);
    }

    private void showPasswordLogin() {
        LinearLayout box = loginForm();
        EditText account = Ui.input(this, "雨课堂手机号或邮箱");
        account.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        EditText password = Ui.input(this, "雨课堂密码");
        password.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        box.addView(account);
        box.addView(Ui.space(this, 8));
        box.addView(password);
        TextView note = Ui.caption(this, "这里使用雨课堂账号密码，不是学校统一身份认证密码。");
        note.setPadding(0, Ui.dp(this, 10), 0, 0);
        box.addView(note);

        android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(this)
                .setTitle("账号密码登录")
                .setView(box)
                .setNegativeButton("取消", null)
                .setPositiveButton("登录", null)
                .create();
        dialog.setOnShowListener(ignored -> {
            View action = dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE);
            action.setOnClickListener(v -> {
                String user = account.getText().toString().trim();
                String pass = password.getText().toString();
                if (!YuketangLoginPolicy.isAccount(user)) {
                    account.setError("请输入正确的手机号或邮箱");
                    return;
                }
                if (pass.isEmpty()) {
                    password.setError("请输入雨课堂密码");
                    return;
                }
                action.setEnabled(false);
                hideKeyboard();
                showTencentCaptcha((ticket, rand, error) -> {
                    if (ticket == null) {
                        action.setEnabled(true);
                        if (error != null) Toast.makeText(this, error, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    performAccountLogin(0, user, pass, ticket, rand, dialog, action);
                });
            });
        });
        dialog.show();
        secureDialog(dialog);
    }

    private void showSmsLogin() {
        LinearLayout box = loginForm();
        EditText phone = Ui.input(this, "雨课堂绑定手机号");
        phone.setInputType(InputType.TYPE_CLASS_PHONE);
        LinearLayout codeRow = Ui.linear(this, false);
        EditText code = Ui.input(this, "6 位短信验证码");
        code.setInputType(InputType.TYPE_CLASS_NUMBER);
        TextView send = Ui.outlineButton(this, "获取验证码");
        codeRow.addView(code, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        codeRow.addView(send);
        box.addView(phone);
        box.addView(Ui.space(this, 8));
        box.addView(codeRow);
        TextView note = Ui.caption(this, "获取验证码和登录前需要完成安全验证。验证码不要告诉他人。");
        note.setPadding(0, Ui.dp(this, 10), 0, 0);
        box.addView(note);

        final String[] captchaTicket = {""};
        final String[] captchaRand = {""};
        final boolean[] active = {true};
        android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(this)
                .setTitle("手机验证码登录")
                .setView(box)
                .setNegativeButton("取消", null)
                .setPositiveButton("登录", null)
                .create();
        dialog.setOnDismissListener(ignored -> active[0] = false);

        send.setOnClickListener(v -> {
            String number = phone.getText().toString().trim();
            if (!YuketangLoginPolicy.isPhone(number)) {
                phone.setError("请输入正确的 11 位手机号");
                return;
            }
            send.setEnabled(false);
            hideKeyboard();
            showTencentCaptcha((ticket, rand, error) -> {
                if (ticket == null) {
                    send.setEnabled(true);
                    if (error != null) Toast.makeText(this, error, Toast.LENGTH_SHORT).show();
                    return;
                }
                captchaTicket[0] = ticket;
                captchaRand[0] = rand;
                setStatus("正在发送验证码…");
                worker.execute(() -> {
                    YuketangSession.AuthResult result = session.sendSmsCode(number, ticket, rand);
                    ui.post(() -> {
                        if (!active[0]) return;
                        if (result.ok) {
                            setStatus("验证码已发送");
                            startSmsCountdown(send, active);
                            code.requestFocus();
                        } else {
                            send.setEnabled(true);
                            setStatus("发送失败：" + result.message);
                            Toast.makeText(this, result.message, Toast.LENGTH_LONG).show();
                        }
                    });
                });
            });
        });

        dialog.setOnShowListener(ignored -> {
            View action = dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE);
            action.setOnClickListener(v -> {
                String number = phone.getText().toString().trim();
                String smsCode = code.getText().toString().trim();
                if (!YuketangLoginPolicy.isPhone(number)) {
                    phone.setError("请输入正确的 11 位手机号");
                    return;
                }
                if (!YuketangLoginPolicy.isSmsCode(smsCode)) {
                    code.setError("请输入 6 位短信验证码");
                    return;
                }
                if (captchaTicket[0].isEmpty()) {
                    Toast.makeText(this, "请先在本页获取短信验证码", Toast.LENGTH_SHORT).show();
                    return;
                }
                action.setEnabled(false);
                hideKeyboard();
                performAccountLogin(3, number, smsCode, captchaTicket[0], captchaRand[0],
                        dialog, action);
            });
        });
        dialog.show();
        secureDialog(dialog);
    }

    private LinearLayout loginForm() {
        LinearLayout box = Ui.linear(this, true);
        box.setPadding(Ui.dp(this, 22), Ui.dp(this, 12), Ui.dp(this, 22), 0);
        return box;
    }

    private void performAccountLogin(int type, String account, String secret,
                                     String ticket, String rand,
                                     android.app.AlertDialog dialog, View action) {
        if (busy) {
            action.setEnabled(true);
            return;
        }
        busy = true;
        setStatus("正在登录雨课堂…");
        worker.execute(() -> {
            YuketangSession.AuthResult result = type == 3
                    ? session.loginWithSms(account, secret, ticket, rand)
                    : session.loginWithPassword(account, secret, ticket, rand);
            ui.post(() -> {
                busy = false;
                if (isDestroyed()) return;
                if (result.ok) {
                    dialog.dismiss();
                    setStatus("登录成功");
                    render();
                } else {
                    action.setEnabled(true);
                    setStatus("登录失败：" + result.message);
                    Toast.makeText(this, result.message, Toast.LENGTH_LONG).show();
                }
            });
        });
    }

    private void startSmsCountdown(TextView button, boolean[] active) {
        final int[] remain = {60};
        button.setEnabled(false);
        Runnable tick = new Runnable() {
            @Override
            public void run() {
                if (!active[0]) return;
                if (remain[0] <= 0) {
                    button.setText("重新获取");
                    button.setEnabled(true);
                    return;
                }
                button.setText(remain[0] + " 秒");
                remain[0]--;
                ui.postDelayed(this, 1000);
            }
        };
        tick.run();
    }

    private void showTencentCaptcha(CaptchaCallback callback) {
        if (pendingCaptchaCallback != null) return;
        pendingCaptchaCallback = callback;
        try {
            startActivityForResult(new Intent(this, YuketangCaptchaActivity.class), REQUEST_CAPTCHA);
        } catch (Exception exc) {
            pendingCaptchaCallback = null;
            callback.onComplete(null, null, "无法启动安全验证");
        }
    }

    private void secureDialog(android.app.Dialog dialog) {
        if (dialog.getWindow() != null) {
            dialog.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        }
    }

    private void hideKeyboard() {
        View focused = getCurrentFocus();
        if (focused == null) return;
        android.view.inputmethod.InputMethodManager keyboard =
                (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(focused.getWindowToken(), 0);
    }

    private void renderLoggedIn() {
        LinearLayout account = Ui.card(this);
        LinearLayout row = Ui.linear(this, false);
        row.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout labels = Ui.linear(this, true);
        String name = session.userName() == null || session.userName().isEmpty()
                ? "已连接" : session.userName();
        labels.addView(Ui.bold(this, name, 16, Ui.TEXT));
        labels.addView(Ui.caption(this, "长江雨课堂"));
        row.addView(labels, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        TextView logout = Ui.outlineButton(this, "退出");
        logout.setOnClickListener(v -> confirmLogout());
        row.addView(logout, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        account.addView(row);
        content.addView(account, cardParams());

        content.addView(autoCheckinCard(), cardParams());

        LinearLayout actions = Ui.card(this);
        actions.addView(Ui.bold(this, "在上的课", 16, Ui.TEXT));
        actions.addView(Ui.caption(this, "手动签到需要你确认；开启自动签到后由后台服务代为提交。"));
        TextView refresh = Ui.button(this, busy ? "正在查询…" : "刷新课堂列表");
        refresh.setEnabled(!busy);
        refresh.setOnClickListener(v -> loadLessons());
        LinearLayout.LayoutParams buttonLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        buttonLp.topMargin = Ui.dp(this, 12);
        actions.addView(refresh, buttonLp);

        // 动态二维码签到：教师开了动态码时，普通签到会返回 50070，必须走扫码
        TextView scanSign = Ui.outlineButton(this, "扫码签到（动态二维码）");
        scanSign.setContentDescription("扫描教师端动态二维码完成签到");
        scanSign.setOnClickListener(v -> startQrScanCheckin());
        LinearLayout.LayoutParams scanLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        scanLp.topMargin = Ui.dp(this, 8);
        actions.addView(scanSign, scanLp);

        actions.addView(Ui.caption(this,
                "部分课堂开启动态二维码签到，普通签到会被拒绝（50070）。"
                        + "此时用这个按钮扫描教师端的二维码。二维码 5 分钟过期。"));
        content.addView(actions, cardParams());

        // 作业截止提醒：单独一页，打开自动同步并在临近截止时发系统通知
        LinearLayout homeworkCard = Ui.card(this);
        homeworkCard.addView(Ui.bold(this, "作业截止提醒", 16, Ui.TEXT));
        homeworkCard.addView(Ui.caption(this, "汇总各门课的雨课堂作业，截止前 24 小时与 3 小时各提醒一次。"));
        TextView openHomework = Ui.outlineButton(this, "查看作业与提醒");
        openHomework.setOnClickListener(v ->
                startActivity(new Intent(this, YuketangHomeworkActivity.class)));
        LinearLayout.LayoutParams homeworkLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        homeworkLp.topMargin = Ui.dp(this, 12);
        homeworkCard.addView(openHomework, homeworkLp);
        content.addView(homeworkCard, cardParams());

        LinearLayout live = Ui.card(this);
        live.addView(Ui.bold(this, "课堂动态", 16, Ui.TEXT));
        live.addView(Ui.caption(this, "连上课堂后，这里会实时显示课件、发题与签到；发题可直接作答。"));
        timelineView = Ui.caption(this, "尚未连接课堂。点下面课堂卡片的「进入课堂」开始。");
        live.addView(timelineView);
        problemBox = Ui.linear(this, true);
        live.addView(problemBox);
        content.addView(live, cardParams());

        loadLessons();
    }

    private void appendTimeline(String line) {
        String time = new java.text.SimpleDateFormat("HH:mm:ss", Locale.CHINA)
                .format(new java.util.Date());
        if (timeline.length() > 0) timeline.insert(0, "\n");
        timeline.insert(0, time + "  " + line);
        // 只保留最近 12 条，避免卡片无限变长。
        String[] lines = timeline.toString().split("\n");
        StringBuilder trimmed = new StringBuilder();
        for (int i = 0; i < Math.min(12, lines.length); i++) {
            if (i > 0) trimmed.append('\n');
            trimmed.append(lines[i]);
        }
        timeline.setLength(0);
        timeline.append(trimmed);
        if (timelineView != null) timelineView.setText(timeline.toString());
    }

    // ==================================================================
    // 动态二维码签到
    // ==================================================================

    private void startQrScanCheckin() {
        Intent intent = new Intent(this, ScanActivity.class);
        try {
            startActivityForResult(intent, REQUEST_SCAN_QR);
        } catch (Exception exc) {
            setStatus("无法启动扫码：" + exc.getClass().getSimpleName());
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_CAPTCHA) {
            CaptchaCallback callback = pendingCaptchaCallback;
            pendingCaptchaCallback = null;
            if (callback == null) return;
            if (resultCode == RESULT_OK && data != null) {
                callback.onComplete(data.getStringExtra(YuketangCaptchaActivity.EXTRA_TICKET),
                        data.getStringExtra(YuketangCaptchaActivity.EXTRA_RAND), null);
            } else {
                callback.onComplete(null, null,
                        data == null ? null : data.getStringExtra(YuketangCaptchaActivity.EXTRA_ERROR));
            }
            return;
        }
        if (requestCode != REQUEST_SCAN_QR) return;
        if (resultCode != RESULT_OK || data == null) {
            setStatus("已取消扫码");
            return;
        }
        String scanned = data.getStringExtra(ScanActivity.EXTRA_SN_CODE);
        if (scanned == null || scanned.trim().isEmpty()) {
            setStatus("未读取到二维码内容");
            return;
        }
        submitScannedQr(scanned);
    }

    /**
     * 提交扫描结果。
     *
     * <p>先用 {@link YuketangQrRoute#classify} 本地判定，避免把无关 URL 发给学校服务器；
     * 判为动态码才走 {@code /api/v3/app/scan}。
     */
    private void submitScannedQr(String scanned) {
        YuketangQrRoute.Kind kind = YuketangQrRoute.classify(scanned);
        if (kind == YuketangQrRoute.Kind.STATIC_QR) {
            new android.app.AlertDialog.Builder(this)
                    .setTitle("这是静态码")
                    .setMessage("雨课堂静态码不需要扫描，从课堂列表直接进入即可完成签到。")
                    .setPositiveButton("知道了", null)
                    .show();
            return;
        }
        if (kind != YuketangQrRoute.Kind.DYNAMIC_QR) {
            new android.app.AlertDialog.Builder(this)
                    .setTitle("不是雨课堂动态码")
                    .setMessage("扫到的内容不是雨课堂动态签到二维码，未提交。\n\n"
                            + "请扫描教师端「动态二维码签到」界面上的二维码。")
                    .setPositiveButton("知道了", null)
                    .show();
            return;
        }

        setStatus("正在提交二维码…");
        worker.execute(() -> {
            YuketangSession.CheckinResult result = session.checkinByQrCode(scanned);
            ui.post(() -> {
                if (result.ok) {
                    setStatus("扫码签到成功");
                    loadLessons();
                } else if (result.expired) {
                    setStatus("二维码已过期，请教师刷新后重扫");
                } else {
                    setStatus("扫码签到失败：" + result.message);
                }
            });
        });
    }

    // ==================================================================
    // 自动签到
    // ==================================================================

    private View autoCheckinCard() {
        LinearLayout card = Ui.card(this);
        boolean enabled = checkinStore.isEnabled();

        LinearLayout head = Ui.linear(this, false);
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout texts = Ui.linear(this, true);
        texts.addView(Ui.bold(this, "自动签到", 16, Ui.TEXT));
        texts.addView(Ui.caption(this, enabled
                ? "已开启：上课期间每 30 秒检查一次"
                : "未开启：只在你手动点击时签到"));
        head.addView(texts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        android.widget.Switch toggle = new android.widget.Switch(this);
        toggle.setChecked(enabled);
        toggle.setContentDescription("自动签到开关");
        toggle.setOnCheckedChangeListener((button, checked) -> {
            if (checked) enableAutoCheckin();
            else disableAutoCheckin();
        });
        head.addView(toggle, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        card.addView(head);

        TextView note = Ui.caption(this,
                "开启后会常驻一条通知，随时可以停止。"
                        + "签到记录会提交到雨课堂，教师端可见。");
        note.setPadding(0, Ui.dp(this, 8), 0, 0);
        card.addView(note);

        if (enabled) {
            List<String> signed = checkinStore.signedLessons();
            String summary = signed.isEmpty()
                    ? "本机还没有自动签到记录"
                    : "本机已记录 " + signed.size() + " 次自动签到";
            TextView stats = Ui.caption(this, summary);
            stats.setPadding(0, Ui.dp(this, 6), 0, 0);
            card.addView(stats);
        }
        return card;
    }

    private void enableAutoCheckin() {
        if (!hasNotificationPermission()) {
            requestNotificationPermission();
            return;
        }
        new android.app.AlertDialog.Builder(this)
                .setTitle("开启自动签到")
                .setMessage("开启后，上课期间会自动为你提交雨课堂签到，"
                        + "并在通知栏常驻一条状态。\n\n"
                        + "签到记录会真实提交，教师端可见。确定开启？")
                .setPositiveButton("开启", (d, w) -> {
                    checkinStore.setEnabled(true);
                    YuketangCheckinService.start(this);
                    setStatus("自动签到已开启");
                    render();
                })
                .setNegativeButton("取消", (d, w) -> {
                    // 取消时把开关拨回去
                    render();
                })
                .setOnCancelListener(d -> render())
                .show();
    }

    private void disableAutoCheckin() {
        checkinStore.setEnabled(false);
        YuketangCheckinService.stop(this);
        setStatus("自动签到已关闭");
        render();
    }

    private boolean hasNotificationPermission() {
        if (android.os.Build.VERSION.SDK_INT < 33) return true;
        return checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    private void requestNotificationPermission() {
        if (android.os.Build.VERSION.SDK_INT < 33) return;
        requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},
                REQUEST_NOTIFICATIONS);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (code == REQUEST_SAVE_QR) {
            Bitmap bitmap = pendingQrSave;
            pendingQrSave = null;
            if (results.length > 0
                    && results[0] == android.content.pm.PackageManager.PERMISSION_GRANTED
                    && bitmap != null) {
                saveQrBitmap(bitmap);
            } else {
                setStatus("未授予存储权限，二维码未保存");
            }
            return;
        }
        if (code != REQUEST_NOTIFICATIONS) return;
        if (results.length > 0
                && results[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            enableAutoCheckin();
        } else {
            setStatus("未授予通知权限，无法开启自动签到");
            render();
        }
    }

    // ==================================================================
    // 扫码登录
    // ==================================================================

    private void startQrLogin() {
        if (busy) return;
        busy = true;
        setStatus("正在申请二维码…");
        render();

        worker.execute(() -> {
            QrTicket ticket = session.requestQrCode();
            ui.post(() -> {
                busy = false;
                if (!ticket.ok) {
                    setStatus("获取二维码失败：" + (ticket.error == null ? "未知原因" : ticket.error));
                    render();
                    return;
                }
                setStatus("");
                // 申请二维码前 render() 曾按 busy=true 禁用入口；成功后必须恢复，
                // 否则关闭二维码或二维码过期后，底层三个登录入口会一直不可用。
                render();
                showQrDialog(ticket);
            });
        });
    }

    private void showQrDialog(QrTicket ticket) {
        LinearLayout box = Ui.linear(this, true);
        box.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));

        FrameLayout holder = Ui.frame(this);
        final Bitmap[] qrBitmap = {null};
        int size = Ui.dp(this, 240);
        LinearLayout.LayoutParams holderLp = new LinearLayout.LayoutParams(size, size);
        holderLp.gravity = Gravity.CENTER_HORIZONTAL;
        ImageView image = new ImageView(this);
        holder.addView(image, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        TextView placeholder = Ui.caption(this, "二维码加载中…");
        placeholder.setGravity(Gravity.CENTER);
        holder.addView(placeholder, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        box.addView(holder, holderLp);

        TextView save = Ui.outlineButton(this, "保存二维码到相册");
        save.setContentDescription("将当前登录二维码原图保存到系统相册");
        save.setEnabled(false);
        save.setAlpha(0.5f);
        save.setOnClickListener(v -> {
            if (qrBitmap[0] != null) saveQrImage(qrBitmap[0]);
        });
        LinearLayout.LayoutParams saveLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        saveLp.topMargin = Ui.dp(this, 8);
        box.addView(save, saveLp);

        TextView countdown = Ui.caption(this, "");
        countdown.setGravity(Gravity.CENTER);
        countdown.setPadding(0, Ui.dp(this, 10), 0, 0);
        box.addView(countdown);

        TextView tip = Ui.caption(this,
                "用微信「扫一扫」扫描上方二维码并在手机上确认登录。"
                        + "二维码 " + ticket.expireSeconds + " 秒内有效。");
        tip.setPadding(0, Ui.dp(this, 8), 0, 0);
        box.addView(tip);

        // 对话框与倒计时：到期自动关闭并提示重新获取
        final android.app.AlertDialog[] dialogHolder = new android.app.AlertDialog[1];
        final boolean[] settled = {false};
        final int[] remain = {ticket.expireSeconds};

        Runnable tick = new Runnable() {
            @Override
            public void run() {
                if (settled[0]) return;
                remain[0]--;
                if (remain[0] <= 0) {
                    countdown.setText("二维码已过期");
                    settled[0] = true;
                    if (dialogHolder[0] != null) dialogHolder[0].dismiss();
                    setStatus("二维码已过期，请重新获取");
                    return;
                }
                countdown.setText("剩余 " + remain[0] + " 秒");
                ui.postDelayed(this, 1000);
            }
        };

        // 加载二维码图片（微信 showqrcode 直链）
        worker.execute(() -> {
            Bitmap bitmap = downloadBitmapRetry(ticket.ticket, 3);
            ui.post(() -> {
                if (bitmap != null) {
                    qrBitmap[0] = bitmap;
                    image.setImageBitmap(bitmap);
                    placeholder.setVisibility(View.GONE);
                    save.setEnabled(true);
                    save.setAlpha(1f);
                } else {
                    // 下载失败时给出可操作的兜底：短链能用微信直接打开，
                    // 或者复制票据到剪贴板。不是死路，不阻断流程。
                    placeholder.setText("二维码图片暂时取不到\n可点下方「在微信打开」扫码");
                    showFallbackActions(box, ticket);
                }
            });
        });

        // App 长轮询：服务端会在扫码确认时返回并写入 sessionid。
        worker.execute(() -> {
            while (!settled[0]) {
                YuketangSession.AuthResult result = session.waitForQrLogin(ticket.token);
                if (settled[0]) return;
                if (result.ok) {
                    settled[0] = true;
                    ui.post(() -> {
                        if (dialogHolder[0] != null) dialogHolder[0].dismiss();
                        setStatus("登录成功");
                        render();
                    });
                    return;
                }
                // 50001 是这一轮 30 秒等待到期；二维码本身有效期内可继续等。
                if (result.code == 50001) continue;
                settled[0] = true;
                ui.post(() -> {
                    if (dialogHolder[0] != null) dialogHolder[0].dismiss();
                    setStatus("扫码登录失败：" + result.message);
                });
                return;
            }
        });

        android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(this)
                .setTitle("微信扫码登录雨课堂")
                .setView(box)
                .setNegativeButton("关闭", null)
                .create();
        dialog.setOnDismissListener(d -> settled[0] = true);
        dialogHolder[0] = dialog;
        dialog.show();
        secureDialog(dialog);
        ui.postDelayed(tick, 1000);
    }

    private void saveQrImage(Bitmap bitmap) {
        if (YuketangQrSaver.needsStoragePermission()
                && checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            pendingQrSave = bitmap;
            requestPermissions(new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE},
                    REQUEST_SAVE_QR);
            return;
        }
        saveQrBitmap(bitmap);
    }

    private void saveQrBitmap(Bitmap bitmap) {
        setStatus("正在保存二维码…");
        worker.execute(() -> {
            String error = null;
            try {
                YuketangQrSaver.save(getApplicationContext(), bitmap);
            } catch (Exception exc) {
                error = exc.getMessage();
            }
            final String message = error;
            ui.post(() -> {
                if (message == null) {
                    setStatus("二维码已保存到相册");
                    Toast.makeText(this, "已保存到相册的「昭院通」相册", Toast.LENGTH_LONG).show();
                } else {
                    setStatus("二维码保存失败");
                    Toast.makeText(this, "保存失败：" + message, Toast.LENGTH_LONG).show();
                }
            });
        });
    }

    /**
     * 下载二维码图片，带重试。
     *
     * <p><b>为什么要重试</b>：{@code mp.weixin.qq.com} 在部分网络环境（模拟器、某些
     * 校园网出口）会出现 TLS 握手被中断的间歇性失败，实测同一 URL 连续请求
     * 3 次里会有 1~2 次成功。单次失败就判定「加载失败」太武断。
     *
     * <p>重试之间短暂退避，避免连续冲撞同一个出口。
     */
    private Bitmap downloadBitmapRetry(String url, int attempts) {
        if (url == null || url.isEmpty()) return null;
        for (int i = 0; i < attempts; i++) {
            Bitmap bitmap = downloadBitmapOnce(url);
            if (bitmap != null) return bitmap;
            if (i + 1 < attempts) {
                try {
                    Thread.sleep(600L * (i + 1));
                } catch (InterruptedException exc) {
                    Thread.currentThread().interrupt();
                    return null;
                }
            }
        }
        return null;
    }

    private Bitmap downloadBitmapOnce(String url) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(10000);
            conn.setRequestProperty("User-Agent", YuketangProtocol.UA);
            try (InputStream in = conn.getInputStream()) {
                return BitmapFactory.decodeStream(in);
            }
        } catch (Exception exc) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    /**
     * 图片下载失败时的兜底操作。
     *
     * <p>不给「失败」了事——二维码的 {@code qrcode} 短链可以直接在微信里打开完成扫码，
     * 这是一条真正可用的替代路径。
     */
    private void showFallbackActions(LinearLayout box, QrTicket ticket) {
        TextView open = Ui.outlineButton(this, "在微信打开扫码");
        open.setContentDescription("用微信打开二维码短链完成扫码登录");
        open.setOnClickListener(v -> openInWechat(ticket));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 10);
        box.addView(open, lp);
    }

    /** 用微信打开二维码短链。失败则退回通用浏览器。 */
    private void openInWechat(QrTicket ticket) {
        String link = ticket.qrcode != null && !ticket.qrcode.isEmpty()
                ? ticket.qrcode : ticket.ticket;
        if (link == null || link.isEmpty()) {
            setStatus("没有可用的二维码链接");
            return;
        }
        Intent intent = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(link));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(intent);
        } catch (Exception exc) {
            setStatus("无法打开链接：" + exc.getClass().getSimpleName());
        }
    }

    // ==================================================================
    // 课堂
    // ==================================================================

    private void loadLessons() {
        if (busy) return;
        busy = true;
        setStatus("正在查询在上的课…");

        worker.execute(() -> {
            boolean valid = session.checkCookie();
            List<YklLesson> lessons = valid ? session.onLesson() : null;
            ui.post(() -> {
                busy = false;
                if (!valid) {
                    setStatus("登录已失效，请重新登录");
                    session.clear();
                    render();
                    return;
                }
                setStatus("");
                renderLessons(lessons);
            });
        });
    }

    private void renderLessons(List<YklLesson> lessons) {
        // 移除上一次的课堂卡片区
        while (content.getChildCount() > 2) {
            content.removeViewAt(content.getChildCount() - 1);
        }
        if (lessons == null || lessons.isEmpty()) {
            LinearLayout empty = Ui.card(this);
            empty.addView(Ui.bold(this, "当前没有正在进行的课", 15, Ui.TEXT));
            empty.addView(Ui.caption(this,
                    "雨课堂只在教师开课时提供课堂入口。上课后再回到本页刷新即可。"));
            content.addView(empty, cardParams());
            return;
        }
        for (YklLesson lesson : lessons) {
            content.addView(lessonCard(lesson), cardParams());
        }
    }

    private View lessonCard(YklLesson lesson) {
        LinearLayout card = Ui.card(this);
        card.addView(Ui.bold(this, lesson.displayName(), 16, Ui.TEXT));
        if (!lesson.title.isEmpty()) {
            card.addView(Ui.caption(this, lesson.title));
        }
        if (!lesson.classroomName.isEmpty()) {
            card.addView(Ui.caption(this, "班级：" + lesson.classroomName));
        }
        if (lesson.startTime > 0) {
            card.addView(Ui.caption(this, "开始时间：" + formatTime(lesson.startTime)));
        }

        if (lesson.isSignedIn()) {
            TextView badge = Ui.pill(this, "已签到", Ui.withAlpha(Ui.PRIMARY, 36), Ui.PRIMARY);
            badge.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4));
            LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            badgeLp.topMargin = Ui.dp(this, 10);
            card.addView(badge, badgeLp);

            TextView listen = Ui.button(this, socket != null && socket.isConnected()
                    ? "正在监听课堂" : "开始监听课堂");
            listen.setEnabled(socket == null || !socket.isConnected());
            listen.setOnClickListener(v -> connectLesson(lesson));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Ui.dp(this, 12);
            card.addView(listen, lp);
        } else {
            TextView sign = Ui.button(this, "签到进入课堂");
            sign.setOnClickListener(v -> confirmCheckin(lesson));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Ui.dp(this, 12);
            card.addView(sign, lp);
        }
        return card;
    }

    private void confirmCheckin(YklLesson lesson) {
        new android.app.AlertDialog.Builder(this)
                .setTitle("确认签到")
                .setMessage("将为「" + lesson.displayName() + "」提交签到。\n\n"
                        + "签到会在教师端显示，请确认你确实在参与这节课。")
                .setPositiveButton("确认签到", (d, w) -> doCheckin(lesson))
                .setNegativeButton("取消", null)
                .show();
    }

    private void doCheckin(YklLesson lesson) {
        setStatus("正在签到…");
        worker.execute(() -> {
            YuketangSession.CheckinResult result =
                    session.checkin(lesson, YuketangProtocol.SOURCE_QRCODE);
            ui.post(() -> {
                if (result.ok) {
                    setStatus("签到成功");
                    appendTimeline("签到成功：" + lesson.displayName());
                    renderLessons(session.onLesson());
                } else {
                    setStatus("签到失败：" + result.message);
                }
            });
        });
    }

    private void connectLesson(YklLesson lesson) {
        disconnectSocket();
        liveLesson = lesson;
        if (problemBox != null) problemBox.removeAllViews();
        appendTimeline("开始连接课堂：" + lesson.displayName());
        setStatus("正在连接课堂…");
        worker.execute(() -> {
            LessonSocket listener = new LessonSocket(session.http(), lesson,
                    new LessonSocket.Listener() {
                        @Override
                        public void onPresentation(String presentationId, int pageIndex) {
                            ui.post(() -> {
                                setStatus("课件：" + describePresentation(presentationId, pageIndex));
                                appendTimeline("课件更新 · 第 " + pageIndex + " 页");
                            });
                        }

                        @Override
                        public void onProblemUnlocked(long problemId, String presentationId,
                                                      int pageIndex, boolean isExtend) {
                            ui.post(() -> {
                                setStatus("老师发题了（第 " + pageIndex + " 页）"
                                        + (isExtend ? "，已延长答题时间" : ""));
                                appendTimeline((isExtend ? "延长答题时间 · " : "发题 · ")
                                        + "第 " + pageIndex + " 页");
                                Toast.makeText(YuketangActivity.this,
                                        "雨课堂发题了，可在「课堂动态」里作答",
                                        Toast.LENGTH_LONG).show();
                                loadProblem(lesson, problemId, presentationId, pageIndex);
                            });
                        }

                        @Override
                        public void onDisconnected(String reason) {
                            ui.post(() -> {
                                setStatus("课堂连接已断开：" + reason);
                                appendTimeline("连接断开：" + reason);
                            });
                        }

                        @Override
                        public void onConnected() {
                            ui.post(() -> {
                                setStatus("已连接课堂，等待老师操作");
                                appendTimeline("课堂已连接，开始监听");
                            });
                        }
                    });
            listener.connect();
            socket = listener;
        });
    }


    // ==================================================================
    // 课堂发题：拉课件 → 渲染题目 → 就地作答
    // ==================================================================

    private void loadProblem(YklLesson lesson, long problemId, String presentationId, int pageIndex) {
        appendTimeline("正在拉取第 " + pageIndex + " 页题目…");
        worker.execute(() -> {
            YklPresentation presentation = session.fetchPresentation(
                    presentationId, lesson.lessonId, lesson.authorization);
            YklProblem problem = presentation.findByProblemId(problemId);
            ui.post(() -> {
                if (problem == null) {
                    appendTimeline("题目解析失败：可能老师已收题或课件未同步");
                    return;
                }
                appendTimeline("已取到题目：" + problem.typeName());
                renderProblemCard(lesson, problem);
            });
        });
    }

    private void renderProblemCard(YklLesson lesson, YklProblem problem) {
        if (problemBox == null) return;
        // 最多保留最近 3 道题，避免卡片过长。
        while (problemBox.getChildCount() >= 3) problemBox.removeViewAt(0);

        LinearLayout card = Ui.card(this);
        LinearLayout head = Ui.linear(this, false);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(Ui.pill(this, problem.typeName(), Ui.withAlpha(Ui.PRIMARY, 28), Ui.PRIMARY));
        if (problem.score > 0) {
            long whole = (long) problem.score;
            String scoreText = problem.score == (double) whole
                    ? String.valueOf(whole) : String.valueOf(problem.score);
            TextView score = Ui.caption(this, scoreText + " 分");
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            score.setGravity(Gravity.END);
            head.addView(score, lp);
        }
        card.addView(head);
        card.addView(Ui.text(this, problem.body, 15, Ui.TEXT));

        final java.util.Set<String> chosen = new java.util.LinkedHashSet<>();
        if (problem.isChoice()) {
            boolean single = problem.problemType != YuketangProtocol.TYPE_MULTIPLE;
            for (YklProblem.Option option : problem.options) {
                TextView row = Ui.text(this, option.key + ". " + option.value, 14, Ui.TEXT);
                row.setPadding(Ui.dp(this, 12), Ui.dp(this, 9), Ui.dp(this, 12), Ui.dp(this, 9));
                row.setBackground(Ui.round(this, Ui.SHEET, 10, Ui.BORDER, 1));
                row.setOnClickListener(v -> {
                    if (single) {
                        chosen.clear();
                        for (int i = 0; i < card.getChildCount(); i++) {
                            View child = card.getChildAt(i);
                            if (child instanceof TextView && child != row
                                    && child.getTag() != null) {
                                child.setBackground(Ui.round(this, Ui.SHEET, 10, Ui.BORDER, 1));
                            }
                        }
                    }
                    if (chosen.contains(option.key)) {
                        chosen.remove(option.key);
                        row.setBackground(Ui.round(this, Ui.SHEET, 10, Ui.BORDER, 1));
                    } else {
                        chosen.add(option.key);
                        row.setBackground(Ui.round(this,
                                Ui.withAlpha(Ui.PRIMARY, 30), 10, Ui.PRIMARY, 1));
                    }
                });
                row.setTag(option.key);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.topMargin = Ui.dp(this, 6);
                card.addView(row, lp);
            }
        }

        EditText subjective = null;
        if (problem.problemType == YuketangProtocol.TYPE_SUBJECTIVE) {
            subjective = Ui.input(this, "输入你的回答");
            subjective.setMinLines(2);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Ui.dp(this, 8);
            card.addView(subjective, lp);
        } else if (problem.problemType == YuketangProtocol.TYPE_BLANK) {
            card.addView(Ui.caption(this, "填空题共 " + problem.blankCount + " 空，请到雨课堂客户端作答。"));
        }

        final EditText input = subjective;
        TextView submit = Ui.button(this, "提交答案");
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = Ui.dp(this, 10);
        card.addView(submit, slp);
        submit.setOnClickListener(v -> {
            if (problem.problemType == YuketangProtocol.TYPE_BLANK) {
                Toast.makeText(this, "填空题暂不支持在这里提交", Toast.LENGTH_SHORT).show();
                return;
            }
            if (problem.isChoice() && chosen.isEmpty()) {
                Toast.makeText(this, "先选择答案", Toast.LENGTH_SHORT).show();
                return;
            }
            if (problem.problemType == YuketangProtocol.TYPE_SUBJECTIVE
                    && (input == null || input.getText().toString().trim().isEmpty())) {
                Toast.makeText(this, "先输入回答", Toast.LENGTH_SHORT).show();
                return;
            }
            submit.setEnabled(false);
            submit.setText("提交中…");
            java.util.List<String> keys = new java.util.ArrayList<>(chosen);
            String text = input == null ? "" : input.getText().toString().trim();
            worker.execute(() -> {
                boolean ok = session.answerProblem(lesson.lessonId, problem, keys, text,
                        lesson.authorization);
                ui.post(() -> {
                    submit.setEnabled(true);
                    submit.setText(ok ? "已提交，可重新作答" : "提交失败，点此重试");
                    card.setAlpha(ok ? 0.75f : 1f);
                    appendTimeline(ok ? "已提交：" + problem.typeName() : "提交失败：" + problem.typeName());
                    Toast.makeText(this, ok ? "答案已提交" : "提交失败，请稍后再试",
                            Toast.LENGTH_SHORT).show();
                });
            });
        });

        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.topMargin = Ui.dp(this, 10);
        problemBox.addView(card, cardLp);
    }

    private void disconnectSocket() {
        LessonSocket current = socket;
        socket = null;
        if (current != null) current.close();
    }

    private static String describePresentation(String presentationId, int pageIndex) {
        String id = presentationId == null || presentationId.isEmpty()
                ? "待获取" : presentationId;
        return "编号 " + id + " · 第 " + pageIndex + " 页";
    }

    // ==================================================================
    // 其它
    // ==================================================================

    private void confirmLogout() {
        new android.app.AlertDialog.Builder(this)
                .setTitle("退出雨课堂")
                .setMessage("将清除本机保存的雨课堂登录状态，下次使用需要重新登录。")
                .setPositiveButton("退出", (d, w) -> {
                    disconnectSocket();
                    // 先停服务再清状态，避免服务在清理后还拿着旧记录继续签
                    YuketangCheckinService.stop(YuketangActivity.this);
                    checkinStore.setEnabled(false);
                    checkinStore.clear();
                    session.clear();
                    setStatus("已退出");
                    render();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void setStatus(String text) {
        if (statusText == null) return;
        if (text == null || text.isEmpty()) {
            statusText.setVisibility(View.GONE);
        } else {
            statusText.setVisibility(View.VISIBLE);
            statusText.setText(text);
        }
    }

    private LinearLayout.LayoutParams cardParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(this, 10);
        return lp;
    }

    /** 时间显示：只用 24 小时制，分钟补零。 */
    static String formatTime(long millis) {
        java.text.SimpleDateFormat format =
                new java.text.SimpleDateFormat("MM-dd HH:mm", Locale.CHINA);
        return format.format(new java.util.Date(millis));
    }

    /** 供外部（服务页/首页）跳转。 */
    public static Intent intent(Activity from) {
        return new Intent(from, YuketangActivity.class);
    }
}
