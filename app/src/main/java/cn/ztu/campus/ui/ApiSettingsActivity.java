package cn.ztu.campus.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import cn.ztu.campus.data.Repository;
import cn.ztu.campus.data.SecretMask;
import cn.ztu.campus.net.ApiClient;
import cn.ztu.campus.net.ApiConfig;
import cn.ztu.campus.net.ApiResult;
import cn.ztu.campus.net.Handshake;
import cn.ztu.campus.net.SchoolApi;
import cn.ztu.campus.net.Session;

/** 接口设置与联调诊断：所有配置只保存在本机，密码不落盘。 */
public class ApiSettingsActivity extends Activity {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());

    private ApiConfig config;
    private EditText baseUrl, schoolId, uniqueCode, aesKey, token, account, password;
    private Switch encryptSwitch;
    private TextView output;
    private TextView sessionView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.init(this);
        config = new ApiConfig(this);

        LinearLayout root = Ui.linear(this, true);
        root.setBackground(Ui.pageBackground());
        ScrollView scroll = new ScrollView(this);
        LinearLayout body = Ui.linear(this, true);
        int pad = Ui.pagePadding(this);
        body.setPadding(pad, Ui.dp(this, 14), pad, Ui.dp(this, 24));
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(root);

        body.addView(Ui.topBar(this, "高级设置与诊断", this::finish));
        TextView hint = Ui.caption(this, "仅供排错使用。普通登录请返回「我的」，点击「登录并同步」。\n配置保存在本机；密码只用于本次登录，不会保存。");
        hint.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 10));
        body.addView(hint);

        LinearLayout form = Ui.card(this);
        baseUrl = field(form, "服务器地址", config.baseUrl);
        schoolId = field(form, "学校标识 schoolId", config.schoolId);
        uniqueCode = field(form, "设备码 Unique-Code", config.uniqueCode);
        // 1.9.5：这两个框**不预填明文**。以前每次都把 AES 密钥/Access-Token 原样铺在屏幕上，
        // 截个图或被人扫一眼就等于交出了设备根凭据。现在只显示打码占位，
        // 留空=保持原值（见 saveConfig），要换才手动输入新值。
        aesKey = field(form, "AES 密钥（Base64，16 字节）", SecretMask.of(config.aesKeyBase64) + " 留空=不改");
        token = field(form, "Access-Token（JSON，可留空）", SecretMask.of(config.accessToken) + " 留空=不改");
        aesKey.setSingleLine(false);
        token.setSingleLine(false);

        encryptSwitch = new Switch(this);
        encryptSwitch.setText("启用请求加密（AES/ECB）");
        encryptSwitch.setChecked(config.useEncryption);
        form.addView(encryptSwitch);
        body.addView(form);

        LinearLayout accountCard = Ui.card(this);
        accountCard.addView(Ui.bold(this, "登录", 15, Ui.TEXT));
        sessionView = Ui.caption(this, "");
        sessionView.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 6));
        accountCard.addView(sessionView);
        account = field(accountCard, "学号 / 工号", "");
        password = field(accountCard, "密码（仅本次使用）", "");
        password.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        body.addView(accountCard);

        LinearLayout actions = Ui.linear(this, true);
        actions.setPadding(0, Ui.dp(this, 12), 0, 0);
        actions.addView(actionButton("保存配置", this::saveConfig));
        actions.addView(actionButton("连通性自检（open 接口）", this::probeTips));
        actions.addView(actionButton("注册设备密钥（握手自举）", this::registerDeviceKey));
        actions.addView(actionButton("登录并同步数据", this::loginAndSync));
        actions.addView(actionButton("用已登记密钥登录", this::loginWithKey));
        actions.addView(actionButton("仅同步数据", this::syncOnly));
        actions.addView(actionButton("退出登录（清空会话）", this::logout));
        body.addView(actions);

        body.addView(Ui.section(this, "诊断输出"));
        output = Ui.text(this, "等待操作…\n", 12, Ui.TEXT);
        output.setTypeface(android.graphics.Typeface.MONOSPACE);
        output.setTextIsSelectable(true);
        LinearLayout outCard = Ui.card(this);
        outCard.addView(output);
        body.addView(outCard);

        LinearLayout tipsCard = Ui.card(this);
        tipsCard.addView(Ui.bold(this, "协议说明", 14, Ui.TEXT));
        tipsCard.addView(Ui.text(this,
                "· 响应统一 {code,msg,data}，code=0 成功；0006=密文/会话无效，0001=服务端统一异常。\n"
                        + "· 头：Access-Token / Unique-Code / AppType=ydxy。\n"
                        + "· 加密请求：AES/ECB/PKCS5 + Base64，密钥是该设备在服务端登记的 16 字节 sk。\n"
                        + "· GET 带参数时把参数 JSON 加密后放进唯一 data 参数（?data=base64）。\n"
                        + "· 设备密钥握手：GET 公钥 → 随机 sk → RSA 上报 → 解出 onlyCode；\n"
                        + "  第二步 POST 必须用 Content-Type: text/plain（换成 application/json 会直接 0001）。", 12, Ui.MUTED));
        LinearLayout.LayoutParams tipsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tipsLp.setMargins(0, Ui.dp(this, 12), 0, 0);
        body.addView(tipsCard, tipsLp);

        refreshSessionView();
    }

    private EditText field(LinearLayout parent, String label, String value) {
        TextView caption = Ui.caption(this, label);
        caption.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 4));
        parent.addView(caption);
        EditText input = Ui.input(this, label);
        input.setId(View.generateViewId());
        caption.setLabelFor(input.getId());
        input.setText(value == null ? "" : value);
        parent.addView(input);
        return input;
    }

    private View space() {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 8), 1));
        return v;
    }

    private View actionButton(String text, Runnable action) {
        Button button = new Button(this);
        button.setText(text);
        button.setAllCaps(false);
        button.setTextSize(14);
        button.setMinHeight(Ui.dp(this, 46));
        button.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, Ui.dp(this, 6), 0, 0);
        button.setLayoutParams(lp);
        return button;
    }

    private void saveConfig() {
        config.baseUrl = baseUrl.getText().toString().trim();
        config.schoolId = schoolId.getText().toString().trim();
        config.uniqueCode = uniqueCode.getText().toString().trim();
        // 留空表示「不改」：输入框不再预填明文，所以空值不能当作清空。
        // 真要清空请点「退出登录（清空会话）」。
        String newKey = aesKey.getText().toString().trim();
        if (!newKey.isEmpty()) config.aesKeyBase64 = newKey;
        String newToken = token.getText().toString().trim();
        if (!newToken.isEmpty()) config.accessToken = newToken;
        config.useEncryption = encryptSwitch.isChecked();
        config.save();
        // 1.9.5：AES 密钥是「能解开全部会话与报文」的根凭据，诊断页不再回显原文，只报长度。
        append("已保存配置：\n  baseUrl=" + config.baseUrl + "\n  apiPrefix=" + config.apiPrefix
                + "\n  schoolId=" + config.schoolId + "\n  uniqueCode=" + config.uniqueCode
                + "\n  key=" + SecretMask.of(config.aesKeyBase64)
                + "\n  加密=" + config.useEncryption);
        Toast.makeText(this, "配置已保存到本机", Toast.LENGTH_SHORT).show();
    }

    private void probeTips() {
        saveConfig();
        append("→ 自检 /open/common/getPassTips …");
        run(() -> {
            ApiResult result = new SchoolApi(new ApiClient(config)).passTips();
            append("   URL: " + result.url + "\n   HTTP " + result.status + "  " + result.costMs + "ms\n   "
                    + truncate(result.raw, 400));
        });
    }

    /** 保留旧名字的兼容入口：现在统一走握手自举。 */
    private void probeKey() {
        registerDeviceKey();
    }

    /**
     * 设备密钥握手自举：GET 公钥 → 随机 sk → RSA 上报（Content-Type: text/plain）→ 解出 onlyCode。
     * 成功后自动写入 Unique-Code 与 AES 密钥，无需先用官方客户端登录。
     */
    private void registerDeviceKey() {
        saveConfig();
        append("→ 注册设备密钥（握手）…");
        run(() -> {
            // 握手不能带旧 Token/旧设备码，先清干净再跑，结束后按结果回填。
            String oldCode = config.uniqueCode;
            String oldKey = config.aesKeyBase64;
            config.uniqueCode = "";
            config.aesKeyBase64 = "";
            Handshake.Outcome outcome = new SchoolApi(new ApiClient(config)).handshake();
            if (!outcome.ok) {
                config.uniqueCode = oldCode;
                config.aesKeyBase64 = oldKey;
                append("   握手失败：" + Handshake.describe(outcome));
                return;
            }
            Handshake.apply(config, outcome);
            append("   成功：Unique-Code = " + outcome.onlyCode
                    + "\n   AES 密钥 = " + SecretMask.of(outcome.aesKeyBase64)
                    + "\n   服务端响应：" + truncate(outcome.raw, 300));
            ui.post(() -> {
                uniqueCode.setText(config.uniqueCode);
                aesKey.setText(config.aesKeyBase64);
                encryptSwitch.setChecked(true);
            });
        });
    }

    /** 登录前兜底：没有设备密钥就先握手。 */
    private boolean ensureDeviceKeySync() {
        if (!TextUtils.isEmpty(config.uniqueCode) && new ApiClient(config).canEncrypt()) return true;
        append("   未检测到设备密钥，先自动握手 …");
        Handshake.Outcome outcome = new SchoolApi(new ApiClient(config)).handshake();
        if (!outcome.ok) {
            append("   自动握手失败：" + Handshake.describe(outcome));
            return false;
        }
        Handshake.apply(config, outcome);
        append("   握手成功：Unique-Code = " + outcome.onlyCode);
        ui.post(() -> {
            uniqueCode.setText(config.uniqueCode);
            aesKey.setText(config.aesKeyBase64);
            encryptSwitch.setChecked(true);
        });
        return true;
    }

    private void loginWithKey() {
        saveConfig();
        String user = account.getText().toString().trim();
        String pass = password.getText().toString();
        if (user.isEmpty() || pass.isEmpty()) {
            Toast.makeText(this, "请输入学号与密码", Toast.LENGTH_SHORT).show();
            return;
        }
        if (TextUtils.isEmpty(config.aesKeyBase64)) {
            Toast.makeText(this, "没有设备密钥：先点「注册设备密钥（握手自举）」", Toast.LENGTH_SHORT).show();
            return;
        }
        append("→ 加密登录 " + user + " …");
        run(() -> {
            ApiResult result = new SchoolApi(new ApiClient(config)).loginAndCapture(config, user, pass, config.schoolId);
            append("   HTTP " + result.status + "  " + result.summary() + "\n   " + truncate(result.raw, 500));
            Session session = SchoolApi.parseSession(result);
            if (session != null) {
                append("   已保存会话 sessionKey=" + Session.mask(session.sessionKey)
                        + "，现在可「仅同步数据」。");
                ui.post(this::refreshSessionView);
            }
        });
    }

    private void logout() {
        append("→ 退出登录（清空本机会话）…");
        run(() -> {
            try {
                new SchoolApi(new ApiClient(config)).logout();
            } catch (Exception ignored) { }
            config.clearSession();
            cn.ztu.campus.net.SessionRenewer.reset();
            cn.ztu.campus.net.JwxtClient.logout();
            cn.ztu.campus.data.Identity.clear(this);
            ui.post(() -> {
                refreshSessionView();
                append("   已清空本机会话与教务 Cookie，身份信息同时清除。");
            });
        });
    }

    /** 会话状态条：显示当前是否已登录及掩码。 */
    private void refreshSessionView() {
        if (sessionView == null) return;
        config = new ApiConfig(this);
        if (config.hasSession()) {
            sessionView.setText("已登录 · userId=" + (config.sessionUserId == null ? "" : config.sessionUserId)
                    + " · sessionKey=" + Session.mask(config.sessionKey));
            sessionView.setTextColor(Ui.PRIMARY);
        } else if (!TextUtils.isEmpty(config.accessToken)) {
            sessionView.setText("使用手动 Token（未自动捕获会话）");
            sessionView.setTextColor(Ui.ACCENT);
        } else {
            sessionView.setText("未登录：业务接口会返回 0006，界面只会显示空数据");
            sessionView.setTextColor(Ui.MUTED);
        }
    }

    private void onSessionRefresh() {
        refreshSessionView();
    }

    private void loginAndSync() {
        saveConfig();
        String user = account.getText().toString().trim();
        String pass = password.getText().toString();
        if (user.isEmpty() || pass.isEmpty()) {
            Toast.makeText(this, "请输入学号与密码", Toast.LENGTH_SHORT).show();
            return;
        }
        append("→ 登录并同步 …");
        run(() -> {
            ApiConfig cfg = config;
            ApiClient client = new ApiClient(cfg);
            SchoolApi api = new SchoolApi(client);
            if (!ensureDeviceKeySync()) {
                append("   没有设备密钥，登录无法进行。");
                return;
            }
            ApiResult login = api.loginAndCapture(cfg, user, pass, cfg.schoolId);
            append("   登录：HTTP " + login.status + " " + login.summary());
            if (!login.isSuccess()) {
                append("   " + truncate(login.raw, 600));
                return;
            }
            Session session = SchoolApi.parseSession(login);
            if (session == null) {
                append("   登录成功，但未能在返回中解析出 sessionKey。\n   data：" + truncate(login.data, 600));
            } else {
                append("   已自动保存会话：\n     userId=" + session.userId
                        + "\n     userType=" + session.userType
                        + "\n     sessionKey=" + Session.mask(session.sessionKey));
            }
            append("");
            append(new Repository(this).sync().text());
            ui.post(this::refreshSessionView);
        });
    }

    private void syncOnly() {
        saveConfig();
        append("→ 同步数据 …");
        run(() -> append(new Repository(this).sync().text()));
    }

    private void run(Runnable action) {
        worker.execute(() -> {
            try {
                action.run();
            } catch (Exception exc) {
                append("异常：" + exc.getClass().getSimpleName() + ": " + exc.getMessage());
            }
        });
    }

    private void append(String text) {
        ui.post(() -> {
            output.append(text + "\n");
        });
    }

    private static String truncate(String value, int max) {
        if (value == null) return "(null)";
        return value.length() <= max ? value : value.substring(0, max) + "…";
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        worker.shutdownNow();
    }
}
