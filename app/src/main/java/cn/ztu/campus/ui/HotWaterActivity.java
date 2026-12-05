package cn.ztu.campus.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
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
import cn.ztu.campus.data.NearbyDeviceScanner;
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

        body.addView(Ui.topBar(this, "热水", this::finish));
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

        // 设备卡：扫码 / 附近蓝牙 / 手动输入 三条绑定路径
        LinearLayout deviceCard = Ui.card(this);
        TextView deviceTitle = Ui.bold(this, "热水设备", 15, Ui.TEXT);
        deviceTitle.setPadding(0, 0, 0, Ui.dp(this, 8));
        deviceCard.addView(deviceTitle);
        TextView deviceCode = Ui.caption(this, config.snCode.isEmpty()
                ? "未绑定设备：扫设备上的二维码，或用「附近设备」自动发现"
                : "设备码 " + cn.ztu.campus.data.QrCodeParser.formatForDisplay(config.snCode));
        deviceCode.setPadding(0, 0, 0, Ui.dp(this, 10));
        deviceCard.addView(deviceCode);

        // 主入口：扫码
        TextView scanBtn = Ui.button(this, config.snCode.isEmpty() ? "扫码绑定设备" : "扫码更换设备");
        scanBtn.setOnClickListener(v -> startScan());
        deviceCard.addView(scanBtn);

        // 次入口：附近设备（BLE）
        TextView nearbyBtn = Ui.outlineButton(this, "搜索附近的热水器");
        nearbyBtn.setOnClickListener(v -> startNearbyScan());
        LinearLayout.LayoutParams nearLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nearLp.setMargins(0, Ui.dp(this, 8), 0, 0);
        deviceCard.addView(nearbyBtn, nearLp);

        // 兜底：手动输入（设备上印的码磨掉了也能用）
        TextView manualBtn = Ui.caption(this, "手动输入设备码");
        manualBtn.setGravity(Gravity.CENTER);
        manualBtn.setPadding(0, Ui.dp(this, 12), 0, 0);
        manualBtn.setOnClickListener(v -> showBind(null));
        deviceCard.addView(manualBtn);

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
        body.addView(Ui.space(this, 16));

        // 更多功能：账单 / 消息 / 账户
        body.addView(Ui.section(this, "更多"));
        LinearLayout moreCard = Ui.card(this);
        moreCard.addView(actionRow("账单记录", "按月查看用水消费", this::showBills));
        moreCard.addView(Ui.divider(this));
        moreCard.addView(actionRow("消息通知", "系统公告与停水通知", this::showMessages));
        moreCard.addView(Ui.divider(this));
        moreCard.addView(actionRow("账户信息", "余额、绑定手机与项目信息", this::showAccount));
        moreCard.addView(Ui.divider(this));
        moreCard.addView(actionRow("充值", "查看充值档位（不在本 App 内付款）", this::showRecharge));
        body.addView(moreCard);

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

    /* ---------------- 扫码 / 蓝牙 / 手动绑定 ---------------- */

    /** 打开扫码页。 */
    private void startScan() {
        try {
            startActivityForResult(new Intent(this, ScanActivity.class), REQ_SCAN);
        } catch (Exception exc) {
            Toast.makeText(this, "无法打开相机：" + exc.getMessage(), Toast.LENGTH_LONG).show();
            showBind(null);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_SCAN) {
            if (resultCode == RESULT_OK && data != null) {
                String sn = data.getStringExtra(ScanActivity.EXTRA_SN_CODE);
                if (sn != null && !sn.isEmpty()) bindByCode(sn);
            } else {
                // 用户取消或选择手动：给个对话框兜底
                showBind(null);
            }
        }
    }

    /** 搜索附近的热水器（BLE）。 */
    private void startNearbyScan() {
        if (!NearbyDeviceScanner.hasPermission(this)) {
            requestPermissions(NearbyDeviceScanner.requiredPermissions(), REQ_BLE);
            return;
        }
        runNearbyScan();
    }

    private void runNearbyScan() {
        final ProgressDialog dialog = new ProgressDialog(this);
        dialog.setMessage("正在搜索附近的热水器…");
        dialog.setCancelable(true);
        dialog.setOnCancelListener(d -> { if (nearby != null) nearby.stop(); });
        dialog.show();

        final java.util.List<NearbyDeviceScanner.Device> found = new java.util.ArrayList<>();
        nearby = new NearbyDeviceScanner(this, new NearbyDeviceScanner.Callback() {
            @Override public void onFound(NearbyDeviceScanner.Device device) {
                found.add(device);
            }
            @Override public void onFinished() {
                if (isFinishing()) return;
                dialog.dismiss();
                if (found.isEmpty()) {
                    Toast.makeText(HotWaterActivity.this,
                            "附近没有发现热水器。可以走近一点重试，或用扫码绑定",
                            Toast.LENGTH_LONG).show();
                } else {
                    showNearbyList(found);
                }
            }
            @Override public void onError(String message) {
                if (isFinishing()) return;
                dialog.dismiss();
                new AlertDialog.Builder(HotWaterActivity.this)
                        .setTitle("无法搜索附近设备")
                        .setMessage(message)
                        .setPositiveButton("改用扫码", (d, w) -> startScan())
                        .setNegativeButton("手动输入", (d, w) -> showBind(null))
                        .show();
            }
        });
        nearby.start();
    }

    /** 列出发现的设备，点一个去绑定。 */
    private void showNearbyList(final java.util.List<NearbyDeviceScanner.Device> devices) {
        String[] labels = new String[devices.size()];
        for (int i = 0; i < devices.size(); i++) {
            NearbyDeviceScanner.Device d = devices.get(i);
            labels[i] = d.displayName() + "\n"
                    + cn.ztu.campus.data.QrCodeParser.formatForDisplay(d.snCode)
                    + "  ·  信号 " + d.rssi + "dBm";
        }
        new AlertDialog.Builder(this)
                .setTitle("发现 " + devices.size() + " 台设备")
                .setItems(labels, (d, which) -> {
                    final String sn = devices.get(which).snCode;
                    confirmBind(sn, devices.get(which).displayName());
                })
                .setPositiveButton("重新搜索", (d, w) -> runNearbyScan())
                .setNegativeButton("取消", null)
                .show();
    }

    /** 蓝牙发现的设备要先让用户确认，再走服务端校验。 */
    private void confirmBind(final String sn, String name) {
        new AlertDialog.Builder(this)
                .setTitle("绑定这台设备？")
                .setMessage(name + "\n设备码 " + cn.ztu.campus.data.QrCodeParser.formatForDisplay(sn)
                        + "\n\n绑定后开/关热水都会作用到这台设备。")
                .setPositiveButton("绑定", (d, w) -> bindByCode(sn))
                .setNegativeButton("取消", null)
                .show();
    }

    /**
     * 绑定：先用服务端校验设备码，确认这台设备真实存在再落盘。
     *
     * <p>为什么必须校验：二维码内容和蓝牙广播都能伪造，只有
     * {@code /device/info/mac} 返回了数据，才说明设备真实存在且当前账号可用。</p>
     */
    private void bindByCode(final String rawSn) {
        final String sn = cn.ztu.campus.data.QrCodeParser.normalizeSnCode(rawSn);
        if (sn == null) {
            Toast.makeText(this, "设备码格式不对（应为 12 位十六进制）", Toast.LENGTH_LONG).show();
            showBind(rawSn);
            return;
        }
        if (!config.isLoggedIn()) {
            Toast.makeText(this, "请先登录趣智校园账号", Toast.LENGTH_LONG).show();
            return;
        }
        runBusy("正在校验设备…");
        worker.execute(() -> {
            final JSONObject info = HotWaterApi.deviceInfoForMac(config, sn);
            ui.post(() -> {
                busy = false;
                // 源码 NearbyDevicePayload.parseBinding：
                // ① 先判 success；② data 必须是 JSONObject；
                // ③ 权威设备码取 data.snCode / data.deviceSnCode（不是我们传进去的那个）；
                // ④ 名称取 deviceName。
                String apiErr = apiError(info);
                JSONObject payload = info == null ? null : info.optJSONObject("data");
                String authoritative = null;
                if (payload != null) authoritative = authoritativeSn(payload);
                if (apiErr != null || payload == null || authoritative == null) {
                    String reason = apiErr != null ? apiErr
                            : "服务端没有返回该设备码对应的热水器，或设备码不兼容。";
                    new AlertDialog.Builder(this)
                            .setTitle("没有找到这台设备")
                            .setMessage(reason + "\n\n请确认扫的是热水器上的二维码，或走到设备旁边重试。")
                            .setPositiveButton("重新扫码", (d, w) -> startScan())
                            .setNegativeButton("手动输入", (d, w) -> showBind(rawSn))
                            .show();
                    return;
                }
                String name = cn.ztu.campus.data.HotWaterPolicy.deviceName(payload);
                config.snCode = authoritative;
                store.saveDeviceCode(authoritative, name);
                Toast.makeText(this, "已绑定：" + name, Toast.LENGTH_SHORT).show();
                refresh();
            });
        });
    }

    /** 手动输入设备码（扫码/蓝牙都不可用时的兜底）。 */
    private void showBind(String preset) {
        LinearLayout box = Ui.linear(this, true);
        box.setPadding(Ui.dp(this, 22), Ui.dp(this, 12), Ui.dp(this, 22), 0);
        EditText sn = Ui.input(this, "设备码（12 位，如 A1B2C3D4E5F6）");
        if (preset != null && !preset.isEmpty()) sn.setText(preset);
        else if (!config.snCode.isEmpty()) sn.setText(config.snCode);
        box.addView(sn);
        TextView tip = Ui.caption(this, "支持直接粘贴二维码里的整段文字，会自动取出设备码。");
        tip.setPadding(0, Ui.dp(this, 8), 0, 0);
        box.addView(tip);
        new AlertDialog.Builder(this).setTitle("绑定热水设备").setView(box)
                .setNegativeButton("取消", null)
                .setPositiveButton("绑定", (d, w) -> {
                    String raw = sn.getText().toString();
                    // 允许用户粘贴整段二维码文本
                    String parsed = cn.ztu.campus.data.QrCodeParser.parseSnCode(raw);
                    String code = parsed != null ? parsed
                            : cn.ztu.campus.data.QrCodeParser.normalizeSnCode(raw);
                    if (code == null) {
                        sn.setError("设备码应为 12 位十六进制");
                        return;
                    }
                    bindByCode(code);
                }).show();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == REQ_BLE) {
            boolean granted = results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED;
            if (granted) runNearbyScan();
            else Toast.makeText(this, "没有蓝牙权限，可以改用扫码或手动输入", Toast.LENGTH_LONG).show();
        }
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

    private static final int REQ_SCAN = 3001;
    private static final int REQ_BLE = 3002;
    private NearbyDeviceScanner nearby;

    /* ---------------- 账单 / 消息 / 账户 / 充值 ---------------- */

    private View actionRow(String title, String subtitle, Runnable onClick) {
        LinearLayout row = Ui.linear(this, false);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 12));
        LinearLayout texts = Ui.linear(this, true);
        texts.addView(Ui.text(this, title, 15, Ui.TEXT));
        texts.addView(Ui.text(this, subtitle, 12, Ui.MUTED));
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView arrow = Ui.text(this, "›", 18, Ui.MUTED);
        row.addView(arrow);
        row.setOnClickListener(v -> onClick.run());
        Ui.selectable(row);
        return row;
    }

    /**
     * 账单记录。
     *
     * <p>解析严格按源码 ServerBillParser.parse：
     * ① 先判 success/errorCode；② data 可能是数组，也可能是 {list}/{records}；
     * ③ 条目可能包一层 consumeBillDTO；④ consumeMoney 是【元】不是毫元，不除 1000；
     * ⑤ 时间字段是 consumeDate，描述字段是 description。</p>
     */
    private void showBills() {
        if (!config.isLoggedIn()) { Toast.makeText(this, "请先登录趣智校园账号", Toast.LENGTH_SHORT).show(); return; }
        final java.util.Calendar cal = java.util.Calendar.getInstance();
        final String month = String.format(java.util.Locale.CHINA, "%02d", cal.get(java.util.Calendar.MONTH) + 1);
        runBusy("正在查询账单…");
        worker.execute(() -> {
            final JSONObject json = HotWaterApi.billList(config, month);
            ui.post(() -> {
                busy = false;
                StringBuilder sb = new StringBuilder();
                sb.append(month).append(" 月账单\n\n");
                String apiError = apiError(json);
                if (apiError != null) {
                    sb.append(apiError);
                } else {
                    org.json.JSONArray list = arrayField(json, "data", "list", "records");
                    if (list == null || list.length() == 0) {
                        sb.append("本月没有消费记录。");
                    } else {
                        double total = 0;
                        for (int i = 0; i < list.length(); i++) {
                            JSONObject row = list.optJSONObject(i);
                            if (row == null) continue;
                            // 源码：item 可能把真正字段包在 consumeBillDTO 里
                            JSONObject bill = row.optJSONObject("consumeBillDTO");
                            if (bill == null) bill = row;
                            String date = text(bill, "consumeDate");
                            String desc = text(bill, "description");
                            if (desc.isEmpty()) desc = "热水消费";
                            String moneyText = text(bill, "consumeMoney");
                            double money = parseMoneyYuan(moneyText);
                            total += money;
                            sb.append(desc).append("  ").append(String.format(java.util.Locale.CHINA, "%.2f 元", money));
                            if (!date.isEmpty()) sb.append("\n  ").append(date);
                            sb.append('\n');
                        }
                        sb.append(String.format(java.util.Locale.CHINA, "\n本月合计 %.2f 元", total));
                    }
                }
                new AlertDialog.Builder(this).setTitle("账单记录").setMessage(sb.toString())
                        .setPositiveButton("知道了", null).show();
            });
        });
    }

    /**
     * 消息通知。
     *
     * <p>解析严格按源码 ServerMessageParser.parse：
     * ① 先判 success；② data 直接是 JSONArray（不是 {list}）；
     * ③ 字段是 pushTitle / pushTime / pushContent（不是 title/createTime）。</p>
     */
    private void showMessages() {
        if (!config.isLoggedIn()) { Toast.makeText(this, "请先登录趣智校园账号", Toast.LENGTH_SHORT).show(); return; }
        runBusy("正在拉取消息…");
        worker.execute(() -> {
            final JSONObject json = HotWaterApi.messageList(config);
            ui.post(() -> {
                busy = false;
                StringBuilder sb = new StringBuilder();
                String apiError = apiError(json);
                if (apiError != null) {
                    sb.append(apiError);
                } else {
                    // 源码：val rows = payload.optJSONArray("data")
                    org.json.JSONArray rows = json == null ? null : json.optJSONArray("data");
                    if (rows == null || rows.length() == 0) {
                        sb.append("暂无消息。");
                    } else {
                        for (int i = 0; i < Math.min(rows.length(), 12); i++) {
                            JSONObject row = rows.optJSONObject(i);
                            if (row == null) continue;
                            String title = cn.ztu.campus.data.HotWaterPolicy.messageTitle(row);
                            String time = text(row, "pushTime");
                            String content = text(row, "pushContent");
                            sb.append("· ").append(title);
                            if (!time.isEmpty()) sb.append("\n  ").append(time);
                            if (!content.isEmpty()) sb.append("\n  ").append(content);
                            sb.append('\n');
                        }
                    }
                }
                new AlertDialog.Builder(this).setTitle("消息通知").setMessage(sb.toString())
                        .setPositiveButton("知道了", null).show();
            });
        });
    }

    private void showAccount() {
        if (!config.isLoggedIn()) { Toast.makeText(this, "请先登录趣智校园账号", Toast.LENGTH_SHORT).show(); return; }
        runBusy("正在查询账户…");
        worker.execute(() -> {
            final JSONObject info = HotWaterApi.accountInfo(config);
            final JSONObject project = HotWaterApi.projectInfo(config);
            ui.post(() -> {
                busy = false;
                StringBuilder sb = new StringBuilder();
                JSONObject data = info == null ? null : info.optJSONObject("data");
                if (data == null) {
                    sb.append("查询失败，请稍后重试。");
                } else {
                    String tel = data.optString("telephone", config.telephone);
                    sb.append("绑定手机：").append(mask(tel)).append('\n');
                    double money = data.optDouble("accountRealMoney", data.optDouble("accountMoney", 0)) / 1000.0;
                    sb.append(String.format(java.util.Locale.CHINA, "账户余额：%.2f 元%n", money));
                    String status = data.optString("accountStatus", "");
                    if (!status.isEmpty()) sb.append("账户状态：").append("1".equals(status) ? "正常" : status).append('\n');
                }
                JSONObject pdata = project == null ? null : project.optJSONObject("data");
                if (pdata != null) {
                    String pname = pdata.optString("projectName", "");
                    if (!pname.isEmpty()) sb.append("\n项目：").append(pname);
                }
                sb.append("\n\n修改密码与换绑手机请到趣智校园官方渠道办理。");
                new AlertDialog.Builder(this).setTitle("账户信息").setMessage(sb.toString())
                        .setPositiveButton("知道了", null).show();
            });
        });
    }

    /**
     * 充值档位（只读）。
     *
     * <p>解析严格按源码 RechargeProtocol.packages：
     * data 直接是 JSONArray；字段 typeId / amount / givenMoney；
     * amount 是元字符串，不除 1000。</p>
     */
    private void showRecharge() {
        if (!config.isLoggedIn()) { Toast.makeText(this, "请先登录趣智校园账号", Toast.LENGTH_SHORT).show(); return; }
        runBusy("正在查询充值档位…");
        worker.execute(() -> {
            final JSONObject json = HotWaterApi.rechargePackages(config);
            ui.post(() -> {
                busy = false;
                StringBuilder sb = new StringBuilder();
                String apiError = apiError(json);
                if (apiError != null) {
                    sb.append(apiError);
                } else {
                    // 源码：val data = payload.optJSONArray("data")
                    org.json.JSONArray list = json == null ? null : json.optJSONArray("data");
                    if (list == null || list.length() == 0) {
                        sb.append("暂未取到充值档位。");
                    } else {
                        for (int i = 0; i < list.length(); i++) {
                            JSONObject item = list.optJSONObject(i);
                            if (item == null) continue;
                            String amount = text(item, "amount");
                            String gift = text(item, "givenMoney");
                            if (amount.isEmpty()) continue;
                            sb.append("· ").append(amount).append(" 元");
                            if (!gift.isEmpty() && !"0".equals(gift)) sb.append("（赠 ").append(gift).append(" 元）");
                            sb.append('\n');
                        }
                    }
                }
                sb.append("\n充值涉及资金，请到趣智校园官方 App 或学校指定渠道完成。");
                new AlertDialog.Builder(this).setTitle("充值档位").setMessage(sb.toString())
                        .setPositiveButton("知道了", null).show();
            });
        });
    }

    /** 当前订单号：从服务端响应深度查找得到（源码用 store 持久化，这里内存缓存 + 启动时从 status 恢复）。 */
    private String currentOrderNo = "";

    /**
     * 开/关热水，严格按源码 openLocked/closeLocked 的流程：
     * 开阀：open → 深度查找 orderNo → 轮询 openResult（5 次 × 2 秒）→
     *       确认 success + errorCode=0 + state=1 + result=0；
     * 关阀：close(orderNo) → 轮询 closeResult（5 次 × 600ms）→ 确认后清订单号。
     *
     * <p>旧实现只发一次请求、把 data 当订单号，既拿不到正确 orderNo，
     * 也不确认结果，表现就是「点了没反应」。</p>
     */
    private void toggle() {
        if (busy) return;
        if (currentOrderNo.isEmpty()) {
            runBusy("正在开热水…");
            worker.execute(() -> {
                try {
                    JSONObject openResp = HotWaterApi.open(config);
                    Object found = HotWaterApi.findNestedValue(openResp, "orderNo");
                    String orderNo = found == null ? "" : String.valueOf(found).trim();
                    boolean confirmed = false;
                    for (int i = 0; i < 5; i++) {
                        try { Thread.sleep(2000); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); break; }
                        JSONObject result = HotWaterApi.openResult(config, orderNo);
                        if (result == null) continue;
                        Object r = HotWaterApi.findNestedValue(result, "orderNo");
                        if (orderNo.isEmpty() && r != null) orderNo = String.valueOf(r).trim();
                        if (HotWaterApi.isOpenConfirmed(result, orderNo)) { confirmed = true; break; }
                    }
                    final String finalOrder = orderNo;
                    final boolean ok = confirmed;
                    ui.post(() -> {
                        busy = false;
                        if (!finalOrder.isEmpty()) currentOrderNo = finalOrder;
                        if (ok && !finalOrder.isEmpty()) {
                            Toast.makeText(this, "热水已打开", Toast.LENGTH_SHORT).show();
                        } else {
                            Toast.makeText(this,
                                    finalOrder.isEmpty() ? "开阀失败：未拿到订单号" : "开阀请求已发送，但尚未确认，请刷新状态",
                                    Toast.LENGTH_LONG).show();
                        }
                        refresh();
                    });
                } catch (Exception exc) {
                    ui.post(() -> { busy = false; Toast.makeText(this, "开阀异常：" + exc.getMessage(), Toast.LENGTH_LONG).show(); refresh(); });
                }
            });
        } else {
            runBusy("正在关热水…");
            final String order = currentOrderNo;
            worker.execute(() -> {
                try {
                    JSONObject closeResp = HotWaterApi.close(config, order);
                    boolean confirmed = closeResp != null && closeResp.optBoolean("success", false);
                    for (int i = 0; i < 5 && !confirmed; i++) {
                        try { Thread.sleep(600); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); break; }
                        JSONObject r = HotWaterApi.closeResult(config, order);
                        if (r != null && r.optBoolean("success", false)) { confirmed = true; break; }
                    }
                    final boolean ok = confirmed;
                    ui.post(() -> {
                        busy = false;
                        currentOrderNo = "";
                        Toast.makeText(this, ok ? "热水已关闭" : "关阀请求已发送，请刷新确认", Toast.LENGTH_SHORT).show();
                        refresh();
                    });
                } catch (Exception exc) {
                    ui.post(() -> { busy = false; Toast.makeText(this, "关阀异常：" + exc.getMessage(), Toast.LENGTH_LONG).show(); refresh(); });
                }
            });
        }
    }

    private boolean busy;
    private void runBusy(String msg) {
        // 之前误写成了 if (running)，但 running 从未被赋值，
        // 导致防重复点击形同虚设：连点会并发发多个开/关阀请求。
        if (busy) return;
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

    /* ---- 响应解析工具（严格对齐源码 QzxyLoginProtocol / ServerBillParser / ServerMessageParser）---- */

    /** 源码 requireSuccessfulResponse：success 为 true 且 errorCode 非 0 即失败。 */
    private static String apiError(JSONObject json) {
        return cn.ztu.campus.data.HotWaterPolicy.errorOf(json);
    }

    /** 源码 text()：null 安全 + trim。 */
    private static String text(JSONObject json, String key) {
        return cn.ztu.campus.data.HotWaterPolicy.text(json, key);
    }

    /**
     * 源码 ServerBillParser：data 可以是 JSONArray，也可以是含 list/records 的 JSONObject。
     *
     * @param root 顶层响应
     * @param outer 外层字段名（如 "data"）
     * @param inner1/inner2 内层候选字段名
     */
    private static org.json.JSONArray arrayField(JSONObject root, String outer, String inner1, String inner2) {
        if ("data".equals(outer)) return cn.ztu.campus.data.HotWaterPolicy.billArray(root);
        return null;
    }

    /** 源码 QrCodeParser.normalizeSnCode：非法返回 null。 */
    private static String normalizeOrNull(String raw) {
        return cn.ztu.campus.data.QrCodeParser.normalizeSnCode(raw);
    }

    /** 源码 authoritativeSnCode：权威设备码取服务端返回的 snCode/deviceSnCode。 */
    private static String authoritativeSn(JSONObject data) {
        return cn.ztu.campus.data.HotWaterPolicy.authoritativeSnCode(data);
    }

    /** 源码 parseAmount：consumeMoney 是元字符串，直接 BigDecimal 解析（不除 1000）。 */
    private static double parseMoneyYuan(String raw) {
        return cn.ztu.campus.data.HotWaterPolicy.amountYuan(raw);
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
        if (nearby != null) { nearby.stop(); nearby = null; }
        worker.shutdownNow();
    }
}
