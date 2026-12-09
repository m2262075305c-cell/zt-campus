package cn.ztu.campus.ui;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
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
import cn.ztu.campus.yuketang.YuketangCheckinService;
import cn.ztu.campus.yuketang.YuketangCheckinStore;
import cn.ztu.campus.yuketang.YuketangProtocol;
import cn.ztu.campus.yuketang.YuketangQrRoute;
import cn.ztu.campus.yuketang.YuketangSession;

/**
 * 雨课堂页：扫码登录 → 在上的课 → 签到 → 课堂实时状态。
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

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());

    private YuketangSession session;
    private YuketangCheckinStore checkinStore;
    private LinearLayout content;
    private TextView statusText;
    private boolean busy;

    private LessonSocket socket;

    private static final int REQUEST_NOTIFICATIONS = 2102;
    private static final int REQUEST_SCAN_QR = 2103;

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
        TextView subtitle = Ui.caption(this, "长江雨课堂 · 扫码登录后查看在上的课");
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
        card.addView(Ui.bold(this, "首次使用需要扫码", 16, Ui.TEXT));
        TextView hint = Ui.caption(this,
                "雨课堂使用微信扫码登录，与学校统一身份认证是两套体系。"
                        + "点击下方按钮获取二维码，用微信扫一扫确认。");
        hint.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 14));
        card.addView(hint);

        TextView button = Ui.button(this, busy ? "正在获取…" : "获取登录二维码");
        button.setEnabled(!busy);
        button.setOnClickListener(v -> startQrLogin());
        card.addView(button);
        content.addView(card, cardParams());

        LinearLayout note = Ui.card(this);
        note.addView(Ui.bold(this, "关于登录有效期", 14, Ui.TEXT));
        note.addView(Ui.caption(this,
                "登录状态约 2 天失效。失效后本页会提示重新扫码，"
                        + "不会在后台尝试任何自动登录。"));
        content.addView(note, cardParams());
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

        loadLessons();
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
                showQrDialog(ticket);
            });
        });
    }

    private void showQrDialog(QrTicket ticket) {
        LinearLayout box = Ui.linear(this, true);
        box.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));

        FrameLayout holder = Ui.frame(this);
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
                    image.setImageBitmap(bitmap);
                    placeholder.setVisibility(View.GONE);
                } else {
                    // 下载失败时给出可操作的兜底：短链能用微信直接打开，
                    // 或者复制票据到剪贴板。不是死路，不阻断流程。
                    placeholder.setText("二维码图片暂时取不到\n可点下方「在微信打开」扫码");
                    showFallbackActions(box, ticket);
                }
            });
        });

        // 轮询登录结果：每 2 秒查一次 cookie 是否已建立
        worker.execute(() -> {
            for (int i = 0; i < ticket.expireSeconds / 2 + 2 && !settled[0]; i++) {
                try {
                    Thread.sleep(2000);
                } catch (InterruptedException exc) {
                    return;
                }
                if (settled[0]) return;
                // 扫码确认后服务端会建立 session；用 cookie 是否出现作为判据
                if (session.http().cookies().get("sessionid") != null) {
                    boolean ok = session.fetchUserName();
                    session.save();
                    settled[0] = true;
                    ui.post(() -> {
                        if (dialogHolder[0] != null) dialogHolder[0].dismiss();
                        setStatus(ok ? "登录成功" : "登录成功，但用户名获取失败");
                        render();
                    });
                    return;
                }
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
        ui.postDelayed(tick, 1000);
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
                    setStatus("登录已失效，请重新扫码");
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
                    renderLessons(session.onLesson());
                } else {
                    setStatus("签到失败：" + result.message);
                }
            });
        });
    }

    private void connectLesson(YklLesson lesson) {
        disconnectSocket();
        setStatus("正在连接课堂…");
        worker.execute(() -> {
            LessonSocket listener = new LessonSocket(session.http(), lesson,
                    new LessonSocket.Listener() {
                        @Override
                        public void onPresentation(String presentationId, int pageIndex) {
                            ui.post(() -> setStatus("课件：" + describePresentation(
                                    presentationId, pageIndex)));
                        }

                        @Override
                        public void onProblemUnlocked(long problemId, String presentationId,
                                                      int pageIndex, boolean isExtend) {
                            ui.post(() -> {
                                setStatus("老师发题了（第 " + pageIndex + " 页）"
                                        + (isExtend ? "，已延长答题时间" : ""));
                                Toast.makeText(YuketangActivity.this,
                                        "雨课堂发题了，请前往微信或网页作答",
                                        Toast.LENGTH_LONG).show();
                            });
                        }

                        @Override
                        public void onDisconnected(String reason) {
                            ui.post(() -> setStatus("课堂连接已断开：" + reason));
                        }

                        @Override
                        public void onConnected() {
                            ui.post(() -> setStatus("已连接课堂，等待老师操作"));
                        }
                    });
            listener.connect();
            socket = listener;
        });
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
                .setMessage("将清除本机保存的雨课堂登录状态，下次使用需要重新扫码。")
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
