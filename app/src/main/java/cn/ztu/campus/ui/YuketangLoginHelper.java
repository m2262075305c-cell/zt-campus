package cn.ztu.campus.ui;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import cn.ztu.campus.yuketang.QrTicket;
import cn.ztu.campus.yuketang.YuketangLoginPolicy;
import cn.ztu.campus.yuketang.YuketangProtocol;
import cn.ztu.campus.yuketang.YuketangQrSaver;
import cn.ztu.campus.yuketang.YuketangSession;

/**
 * 雨课堂登录流程的自包含宿主：扫码 / 手机验证码 / 账号密码三种方式，
 * 与 {@link YuketangActivity} 的登录逻辑同源，但独立于它——
 * 雨课堂页（含隐藏签到功能）不因此改动。
 *
 * <p>宿主 Activity 的职责（以雨课堂作业页为例）：
 * <ul>
 *   <li>把 {@link #loginCard()} 加进自己的布局；</li>
 *   <li>转发 {@link #onActivityResult(int, int, Intent)} 与
 *       {@link #onRequestPermissionsResult(int, String[], int[])}；</li>
 *   <li>在 onDestroy 调 {@link #destroy()}；</li>
 *   <li>实现 {@link Callback}：收到 {@link Callback#onLoginSuccess()} 后刷新自己的页面。</li>
 * </ul>
 *
 * <p>密码和短信验证码只用于当次登录，不会保存；登录二维码与验证码对话框
 * 均加 FLAG_SECURE（等同登录凭证）。安全验证由腾讯验证码服务完成。
 */
public final class YuketangLoginHelper {

    /** 登录过程的状态与结果回调。 */
    public interface Callback {
        void onStatus(String text);
        void onLoginSuccess();
    }

    private interface CaptchaCallback {
        void onComplete(String ticket, String rand, String error);
    }

    private static final int REQUEST_CAPTCHA = 3101;
    private static final int REQUEST_SAVE_QR = 3102;

    private final Activity activity;
    private final YuketangSession session;
    private final Callback callback;
    // 扫码长轮询与二维码下载需要并行，helper 自持线程池，不占用宿主（可能是单线程）的执行器。
    private final ExecutorService worker = Executors.newFixedThreadPool(2);
    private final Handler ui;

    private boolean busy;
    private TextView qrButton;
    private TextView smsButton;
    private TextView passwordButton;
    private Bitmap pendingQrSave;
    private CaptchaCallback pendingCaptchaCallback;

    public YuketangLoginHelper(Activity activity, Callback callback) {
        this.activity = activity;
        this.session = new YuketangSession(activity);
        this.callback = callback;
        this.ui = new Handler(activity.getMainLooper());
    }

    /** 释放线程池；宿主 onDestroy 时调用。 */
    public void destroy() {
        worker.shutdownNow();
    }

    // ==================================================================
    // 登录卡片
    // ==================================================================

    /** 三个登录入口的卡片视图。 */
    public View loginCard() {
        LinearLayout card = Ui.card(activity);
        card.addView(Ui.bold(activity, "登录雨课堂", 16, Ui.TEXT));
        TextView hint = Ui.caption(activity,
                "支持微信扫码、手机验证码和雨课堂账号密码。雨课堂与学校统一身份认证是两套账号体系。");
        hint.setPadding(0, Ui.dp(activity, 8), 0, Ui.dp(activity, 14));
        card.addView(hint);

        qrButton = Ui.button(activity, busy ? "正在获取…" : "微信扫码登录");
        qrButton.setEnabled(!busy);
        qrButton.setOnClickListener(v -> startQrLogin());
        card.addView(qrButton);

        smsButton = Ui.outlineButton(activity, "手机验证码登录");
        smsButton.setEnabled(!busy);
        smsButton.setOnClickListener(v -> showSmsLogin());
        LinearLayout.LayoutParams smsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        smsLp.topMargin = Ui.dp(activity, 8);
        card.addView(smsButton, smsLp);

        passwordButton = Ui.outlineButton(activity, "账号密码登录");
        passwordButton.setEnabled(!busy);
        passwordButton.setOnClickListener(v -> showPasswordLogin());
        LinearLayout.LayoutParams passwordLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        passwordLp.topMargin = Ui.dp(activity, 8);
        card.addView(passwordButton, passwordLp);

        TextView note = Ui.caption(activity,
                "登录状态约 2 天失效。密码和短信验证码只用于当次登录，不会保存；"
                        + "安全验证由腾讯验证码服务完成。");
        note.setPadding(0, Ui.dp(activity, 12), 0, 0);
        card.addView(note);
        return card;
    }

    private void setBusy(boolean value) {
        busy = value;
        if (qrButton != null) {
            qrButton.setEnabled(!value);
            qrButton.setText(value ? "正在获取…" : "微信扫码登录");
        }
        if (smsButton != null) smsButton.setEnabled(!value);
        if (passwordButton != null) passwordButton.setEnabled(!value);
    }

    private void setStatus(String text) {
        callback.onStatus(text);
    }

    // ==================================================================
    // 账号密码 / 手机验证码
    // ==================================================================

    private void showPasswordLogin() {
        LinearLayout box = loginForm();
        EditText account = Ui.input(activity, "雨课堂手机号或邮箱");
        account.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        EditText password = Ui.input(activity, "雨课堂密码");
        password.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        box.addView(account);
        box.addView(Ui.space(activity, 8));
        box.addView(password);
        TextView note = Ui.caption(activity, "这里使用雨课堂账号密码，不是学校统一身份认证密码。");
        note.setPadding(0, Ui.dp(activity, 10), 0, 0);
        box.addView(note);

        android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(activity)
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
                        if (error != null) {
                            Toast.makeText(activity, error, Toast.LENGTH_SHORT).show();
                        }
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
        EditText phone = Ui.input(activity, "雨课堂绑定手机号");
        phone.setInputType(InputType.TYPE_CLASS_PHONE);
        LinearLayout codeRow = Ui.linear(activity, false);
        EditText code = Ui.input(activity, "6 位短信验证码");
        code.setInputType(InputType.TYPE_CLASS_NUMBER);
        TextView send = Ui.outlineButton(activity, "获取验证码");
        codeRow.addView(code, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        codeRow.addView(send);
        box.addView(phone);
        box.addView(Ui.space(activity, 8));
        box.addView(codeRow);
        TextView note = Ui.caption(activity, "获取验证码和登录前需要完成安全验证。验证码不要告诉他人。");
        note.setPadding(0, Ui.dp(activity, 10), 0, 0);
        box.addView(note);

        final String[] captchaTicket = {""};
        final String[] captchaRand = {""};
        final boolean[] active = {true};
        android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(activity)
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
                    if (error != null) {
                        Toast.makeText(activity, error, Toast.LENGTH_SHORT).show();
                    }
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
                            Toast.makeText(activity, result.message, Toast.LENGTH_LONG).show();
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
                    Toast.makeText(activity, "请先在本页获取短信验证码", Toast.LENGTH_SHORT).show();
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
        LinearLayout box = Ui.linear(activity, true);
        box.setPadding(Ui.dp(activity, 22), Ui.dp(activity, 12), Ui.dp(activity, 22), 0);
        return box;
    }

    private void performAccountLogin(int type, String account, String secret,
                                     String ticket, String rand,
                                     android.app.AlertDialog dialog, View action) {
        if (busy) {
            action.setEnabled(true);
            return;
        }
        setBusy(true);
        setStatus("正在登录雨课堂…");
        worker.execute(() -> {
            YuketangSession.AuthResult result = type == 3
                    ? session.loginWithSms(account, secret, ticket, rand)
                    : session.loginWithPassword(account, secret, ticket, rand);
            ui.post(() -> {
                setBusy(false);
                if (activity.isDestroyed()) return;
                if (result.ok) {
                    dialog.dismiss();
                    setStatus("登录成功");
                    callback.onLoginSuccess();
                } else {
                    action.setEnabled(true);
                    setStatus("登录失败：" + result.message);
                    Toast.makeText(activity, result.message, Toast.LENGTH_LONG).show();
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

    private void showTencentCaptcha(CaptchaCallback captchaCallback) {
        if (pendingCaptchaCallback != null) return;
        pendingCaptchaCallback = captchaCallback;
        try {
            activity.startActivityForResult(
                    new Intent(activity, YuketangCaptchaActivity.class), REQUEST_CAPTCHA);
        } catch (Exception exc) {
            pendingCaptchaCallback = null;
            captchaCallback.onComplete(null, null, "无法启动安全验证");
        }
    }

    // ==================================================================
    // 扫码登录
    // ==================================================================

    private void startQrLogin() {
        if (busy) return;
        setBusy(true);
        setStatus("正在申请二维码…");

        worker.execute(() -> {
            QrTicket ticket = session.requestQrCode();
            ui.post(() -> {
                setBusy(false);
                if (!ticket.ok) {
                    setStatus("获取二维码失败：" + (ticket.error == null ? "未知原因" : ticket.error));
                    return;
                }
                setStatus("");
                showQrDialog(ticket);
            });
        });
    }

    private void showQrDialog(QrTicket ticket) {
        LinearLayout box = Ui.linear(activity, true);
        box.setPadding(Ui.dp(activity, 4), Ui.dp(activity, 4),
                Ui.dp(activity, 4), Ui.dp(activity, 4));

        FrameLayout holder = Ui.frame(activity);
        final Bitmap[] qrBitmap = {null};
        int size = Ui.dp(activity, 240);
        LinearLayout.LayoutParams holderLp = new LinearLayout.LayoutParams(size, size);
        holderLp.gravity = Gravity.CENTER_HORIZONTAL;
        ImageView image = new ImageView(activity);
        holder.addView(image, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        TextView placeholder = Ui.caption(activity, "二维码加载中…");
        placeholder.setGravity(Gravity.CENTER);
        holder.addView(placeholder, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        box.addView(holder, holderLp);

        TextView save = Ui.outlineButton(activity, "保存二维码到相册");
        save.setContentDescription("将当前登录二维码原图保存到系统相册");
        save.setEnabled(false);
        save.setAlpha(0.5f);
        save.setOnClickListener(v -> {
            if (qrBitmap[0] != null) saveQrImage(qrBitmap[0]);
        });
        LinearLayout.LayoutParams saveLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        saveLp.topMargin = Ui.dp(activity, 8);
        box.addView(save, saveLp);

        TextView countdown = Ui.caption(activity, "");
        countdown.setGravity(Gravity.CENTER);
        countdown.setPadding(0, Ui.dp(activity, 10), 0, 0);
        box.addView(countdown);

        TextView tip = Ui.caption(activity,
                "用微信「扫一扫」扫描上方二维码并在手机上确认登录。"
                        + "二维码 " + ticket.expireSeconds + " 秒内有效。");
        tip.setPadding(0, Ui.dp(activity, 8), 0, 0);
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
                    // 下载失败时给出可操作的兜底：短链能用微信直接打开。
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
                        callback.onLoginSuccess();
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

        android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(activity)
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
                && activity.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            pendingQrSave = bitmap;
            activity.requestPermissions(
                    new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE},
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
                YuketangQrSaver.save(activity.getApplicationContext(), bitmap);
            } catch (Exception exc) {
                error = exc.getMessage();
            }
            final String message = error;
            ui.post(() -> {
                if (message == null) {
                    setStatus("二维码已保存到相册");
                    Toast.makeText(activity, "已保存到相册的「昭院通」相册", Toast.LENGTH_LONG).show();
                } else {
                    setStatus("二维码保存失败");
                    Toast.makeText(activity, "保存失败：" + message, Toast.LENGTH_LONG).show();
                }
            });
        });
    }

    /**
     * 下载二维码图片，带重试：{@code mp.weixin.qq.com} 在部分网络环境会出现
     * 间歇性 TLS 失败，实测同一 URL 连续请求 3 次里会有 1~2 次成功。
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

    /** 图片下载失败时的兜底：二维码短链可以直接在微信里打开完成扫码。 */
    private void showFallbackActions(LinearLayout box, QrTicket ticket) {
        TextView open = Ui.outlineButton(activity, "在微信打开扫码");
        open.setContentDescription("用微信打开二维码短链完成扫码登录");
        open.setOnClickListener(v -> openInWechat(ticket));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(activity, 10);
        box.addView(open, lp);
    }

    /** 用微信打开二维码短链。失败则退回系统默认处理方式。 */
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
            activity.startActivity(intent);
        } catch (Exception exc) {
            setStatus("无法打开链接：" + exc.getClass().getSimpleName());
        }
    }

    // ==================================================================
    // 宿主转发
    // ==================================================================

    /** 宿主 Activity 的 onActivityResult 转发到这里；返回 true 表示已消费。 */
    public boolean onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode != REQUEST_CAPTCHA) return false;
        CaptchaCallback captchaCallback = pendingCaptchaCallback;
        pendingCaptchaCallback = null;
        if (captchaCallback == null) return true;
        if (resultCode == Activity.RESULT_OK && data != null) {
            captchaCallback.onComplete(data.getStringExtra(YuketangCaptchaActivity.EXTRA_TICKET),
                    data.getStringExtra(YuketangCaptchaActivity.EXTRA_RAND), null);
        } else {
            captchaCallback.onComplete(null, null,
                    data == null ? null : data.getStringExtra(YuketangCaptchaActivity.EXTRA_ERROR));
        }
        return true;
    }

    /** 宿主 Activity 的 onRequestPermissionsResult 转发到这里；返回 true 表示已消费。 */
    public boolean onRequestPermissionsResult(int requestCode, int[] grantResults) {
        if (requestCode != REQUEST_SAVE_QR) return false;
        if (pendingQrSave != null && grantResults.length > 0
                && grantResults[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            saveQrBitmap(pendingQrSave);
        } else {
            setStatus("未授予存储权限，二维码未保存");
        }
        pendingQrSave = null;
        return true;
    }

    private void secureDialog(android.app.Dialog dialog) {
        if (dialog.getWindow() != null) {
            dialog.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        }
    }

    private void hideKeyboard() {
        View focused = activity.getCurrentFocus();
        if (focused == null) return;
        android.view.inputmethod.InputMethodManager keyboard =
                (android.view.inputmethod.InputMethodManager)
                        activity.getSystemService(Activity.INPUT_METHOD_SERVICE);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(focused.getWindowToken(), 0);
    }
}
