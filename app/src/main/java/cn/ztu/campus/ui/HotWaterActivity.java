package cn.ztu.campus.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import cn.ztu.campus.data.HotWaterStore;
import cn.ztu.campus.net.HotWaterApi;
import cn.ztu.campus.net.HotWaterConfig;

/**
 * 热水控制页：登录趣智校园 → 查余额/设备状态 → 开关热水。
 * 全程只用一个学号+密码登录；设备码扫码或手动输入。
 */
public class HotWaterActivity extends Activity {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private HotWaterStore store;
    private HotWaterConfig config;
    private TextView balanceText;
    private TextView statusText;
    private TextView hintText;
    private TextView toggleButton;
    private boolean running;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Ui.init(this);
        store = new HotWaterStore(this);
        config = store.load();

        LinearLayout root = Ui.linear(this, true);
        root.setBackground(Ui.pageBackground());
        ScrollView scroll = new ScrollView(this);
        LinearLayout body = Ui.linear(this, true);
        int pad = Ui.pagePadding(this);
        body.setPadding(pad, Ui.dp(this, 20), pad, Ui.dp(this, 24));
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(root);

        body.addView(Ui.title(this, "热水"));
        TextView subtitle = Ui.caption(this, "登录趣智校园账号，查询余额并控制热水设备。");
        subtitle.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 16));
        body.addView(subtitle);

        // 账户卡
        LinearLayout accountCard = Ui.card(this);
        TextView accountTitle = Ui.bold(this, config.isComplete() ? "已登录 · " + mask(config.telephone) : "未登录趣智校园", 15, Ui.TEXT);
        accountTitle.setPadding(0, 0, 0, Ui.dp(this, 8));
        accountCard.addView(accountTitle);
        TextView loginBtn = Ui.button(this, config.isComplete() ? "重新登录" : "登录趣智校园");
        loginBtn.setOnClickListener(v -> showLogin());
        accountCard.addView(loginBtn);
        body.addView(accountCard);
        body.addView(Ui.space(this, 12));

        // 设备卡
        LinearLayout deviceCard = Ui.card(this);
        TextView deviceTitle = Ui.bold(this, "热水设备", 15, Ui.TEXT);
        deviceTitle.setPadding(0, 0, 0, Ui.dp(this, 8));
        deviceCard.addView(deviceTitle);
        TextView deviceCode = Ui.caption(this, config.snCode.isEmpty() ? "未绑定设备" : "设备码 " + config.snCode);
        deviceCard.addView(deviceCode);
        TextView bindBtn = Ui.outlineButton(this, config.snCode.isEmpty() ? "绑定设备" : "更换设备");
        bindBtn.setOnClickListener(v -> showBind());
        LinearLayout.LayoutParams bindLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bindLp.setMargins(0, Ui.dp(this, 8), 0, 0);
        deviceCard.addView(bindBtn, bindLp);
        body.addView(deviceCard);
        body.addView(Ui.space(this, 12));

        // 状态卡
        LinearLayout statusCard = Ui.card(this);
        balanceText = Ui.bold(this, "余额：--", 20, Ui.TEXT);
        balanceText.setGravity(Gravity.CENTER);
        balanceText.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
        statusCard.addView(balanceText);
        statusText = Ui.caption(this, "状态：未查询");
        statusText.setGravity(Gravity.CENTER);
        statusCard.addView(statusText);
        hintText = Ui.caption(this, "");
        hintText.setGravity(Gravity.CENTER);
        hintText.setPadding(0, Ui.dp(this, 6), 0, 0);
        statusCard.addView(hintText);
        toggleButton = Ui.button(this, "开热水");
        toggleButton.setEnabled(false);
        toggleButton.setOnClickListener(v -> toggle());
        LinearLayout.LayoutParams toggleLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        toggleLp.setMargins(0, Ui.dp(this, 12), 0, 0);
        statusCard.addView(toggleButton, toggleLp);
        body.addView(statusCard);
        body.addView(Ui.space(this, 12));

        TextView refresh = Ui.button(this, "刷新余额与状态");
        refresh.setOnClickListener(v -> refresh());
        body.addView(refresh);

        if (config.isComplete()) refresh();
    }

    private void showLogin() {
        LinearLayout box = Ui.linear(this, true);
        box.setPadding(Ui.dp(this, 22), Ui.dp(this, 12), Ui.dp(this, 22), 0);
        EditText phone = Ui.input(this, "趣智校园手机号");
        phone.setInputType(InputType.TYPE_CLASS_PHONE);
        phone.setText(config.telephone);
        EditText pass = Ui.input(this, "密码");
        pass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        // 验证码行（默认隐藏）
        LinearLayout smsRow = Ui.linear(this, false);
        EditText sms = Ui.input(this, "6 位验证码");
        sms.setInputType(InputType.TYPE_CLASS_NUMBER);
        sms.setVisibility(View.GONE);
        TextView sendBtn = Ui.outlineButton(this, "获取验证码");
        sendBtn.setVisibility(View.GONE);
        smsRow.addView(sms, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        smsRow.addView(sendBtn);
        box.addView(phone);
        box.addView(Ui.space(this, 8));
        box.addView(pass);
        box.addView(smsRow);
        // 切换：密码 / 验证码
        final boolean[] smsMode = {false};
        TextView switchBtn = Ui.caption(this, "使用验证码登录");
        switchBtn.setPadding(0, Ui.dp(this, 8), 0, 0);
        switchBtn.setOnClickListener(v -> {
            smsMode[0] = !smsMode[0];
            if (smsMode[0]) {
                pass.setVisibility(View.GONE);
                sms.setVisibility(View.VISIBLE);
                sendBtn.setVisibility(View.VISIBLE);
                switchBtn.setText("使用密码登录");
            } else {
                pass.setVisibility(View.VISIBLE);
                sms.setVisibility(View.GONE);
                sendBtn.setVisibility(View.GONE);
                switchBtn.setText("使用验证码登录");
            }
        });
        box.addView(switchBtn);
        // 发送验证码
        sendBtn.setOnClickListener(v -> {
            final String tel = phone.getText().toString().trim();
            if (!HotWaterApi.isValidTelephone(tel)) { phone.setError("手机号格式不对"); return; }
            sendBtn.setEnabled(false);
            sendBtn.setText("已发送");
            runBusy("正在发送验证码…");
            worker.execute(() -> {
                final String err = HotWaterApi.sendSmsCode(tel);
                ui.post(() -> {
                    busy = false;
                    sendBtn.setEnabled(true);
                    sendBtn.setText("获取验证码");
                    Toast.makeText(this, err == null ? "验证码已发送" : err, err == null ? Toast.LENGTH_SHORT : Toast.LENGTH_LONG).show();
                });
            });
        });
        new AlertDialog.Builder(this).setTitle("登录趣智校园").setView(box)
                .setNegativeButton("取消", null)
                .setPositiveButton("登录", (d, w) -> {
                    final String tel = phone.getText().toString().trim();
                    if (!HotWaterApi.isValidTelephone(tel)) { phone.setError("手机号格式不对"); return; }
                    hideKeyboard(phone);
                    runBusy("正在登录…");
                    if (smsMode[0]) {
                        final String code = sms.getText().toString().trim();
                        if (!code.matches("^[0-9]{6}$")) { sms.setError("请输入 6 位验证码"); busy = false; return; }
                        worker.execute(() -> {
                            HotWaterApi.LoginResult result = HotWaterApi.loginBySms(tel, code);
                            ui.post(() -> handleLoginResult(result));
                        });
                    } else {
                        final String pwd = pass.getText().toString();
                        if (pwd.isEmpty()) { pass.setError("请输入密码"); busy = false; return; }
                        worker.execute(() -> {
                            HotWaterApi.LoginResult result = HotWaterApi.login(tel, pwd);
                            ui.post(() -> handleLoginResult(result));
                        });
                    }
                }).show();
    }

    private void handleLoginResult(HotWaterApi.LoginResult result) {
        busy = false;
        if (result.ok) {
            config = result.config;
            store.save(config);
            Toast.makeText(this, "登录成功", Toast.LENGTH_SHORT).show();
            refresh();
        } else {
            Toast.makeText(this, result.message, Toast.LENGTH_LONG).show();
        }
    }

    private void showBind() {
        LinearLayout box = Ui.linear(this, true);
        box.setPadding(Ui.dp(this, 22), Ui.dp(this, 12), Ui.dp(this, 22), 0);
        EditText sn = Ui.input(this, "设备码（SN，贴在设备上或扫码获取）");
        sn.setText(config.snCode);
        box.addView(sn);
        new AlertDialog.Builder(this).setTitle("绑定热水设备").setView(box)
                .setNegativeButton("取消", null)
                .setPositiveButton("保存", (d, w) -> {
                    String code = sn.getText().toString().trim().replace(":", "").toUpperCase();
                    if (code.isEmpty()) { sn.setError("请输入设备码"); return; }
                    config.snCode = code;
                    store.saveDeviceCode(code, code);
                    Toast.makeText(this, "设备已绑定", Toast.LENGTH_SHORT).show();
                    refresh();
                }).show();
    }

    private void refresh() {
        if (!config.isComplete()) {
            balanceText.setText("余额：--");
            statusText.setText("请先登录并绑定设备");
            toggleButton.setEnabled(false);
            return;
        }
        runBusy("正在刷新…");
        worker.execute(() -> {
            final double balance = HotWaterApi.balance(config);
            final JSONObject status = HotWaterApi.status(config);
            final JSONObject device = HotWaterApi.deviceInfo(config);
            ui.post(() -> {
                busy = false;
                balanceText.setText(balance >= 0 ? String.format("余额：¥%.2f", balance) : "余额：查询失败");
                String state = describeDevice(device);
                statusText.setText("状态：" + state);
                boolean online = isOnline(device);
                toggleButton.setEnabled(online);
                toggleButton.setText(isUsing(status) ? "关热水" : "开热水");
                if (!online) hintText.setText("设备离线或未连接");
            });
        });
    }

    private String currentOrderNo = "";
    private void toggle() {
        if (currentOrderNo.isEmpty()) {
            runBusy("正在开阀…");
            worker.execute(() -> {
                final JSONObject result = HotWaterApi.open(config);
                ui.post(() -> {
                    busy = false;
                    if (result != null) {
                        currentOrderNo = result.optString("data", "").isEmpty() ? "" : String.valueOf(result.opt("data"));
                        Toast.makeText(this, "已发送开阀请求", Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(this, "开阀失败", Toast.LENGTH_LONG).show();
                    }
                    refresh();
                });
            });
        } else {
            runBusy("正在关阀…");
            worker.execute(() -> {
                final JSONObject result = HotWaterApi.close(config, currentOrderNo);
                ui.post(() -> {
                    busy = false;
                    currentOrderNo = "";
                    Toast.makeText(this, result != null ? "已发送关阀请求" : "关阀失败", Toast.LENGTH_SHORT).show();
                    refresh();
                });
            });
        }
    }

    private boolean busy;
    private void runBusy(String msg) {
        if (running) return;
        busy = true;
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    private String describeDevice(JSONObject device) {
        if (device == null) return "查询失败";
        JSONObject data = device.optJSONObject("data");
        if (data == null) return "查询失败";
        String state = data.optString("state", data.optString("status", ""));
        return state.isEmpty() ? "未知" : state;
    }

    private boolean isOnline(JSONObject device) {
        if (device == null) return false;
        JSONObject data = device.optJSONObject("data");
        if (data == null) return false;
        String state = data.optString("state", data.optString("status", ""));
        return state.contains("在线") || state.contains("空闲") || state.contains("已连接") || state.contains("online");
    }

    private boolean isUsing(JSONObject status) {
        if (status == null) return false;
        JSONObject data = status.optJSONObject("data");
        if (data == null) return false;
        return data.optBoolean("using", false) || data.has("orderNo");
    }

    private static String mask(String phone) {
        if (TextUtils.isEmpty(phone) || phone.length() < 7) return phone;
        return phone.substring(0, 3) + "****" + phone.substring(phone.length() - 4);
    }

    private void hideKeyboard(View view) {
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(view.getWindowToken(), 0);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        worker.shutdownNow();
    }
}