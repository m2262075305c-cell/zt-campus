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
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.Locale;

import cn.ztu.campus.data.HotWaterRepository;
import cn.ztu.campus.data.HotWaterSessionStore;
import cn.ztu.campus.data.HotWaterStore;
import cn.ztu.campus.data.NearbyDeviceScanner;
import cn.ztu.campus.net.HotWaterApi;
import cn.ztu.campus.net.HotWaterConfig;

/**
 * 热水控制页：登录趣智校园 → 查余额/设备状态 → 开关热水。
 * 使用趣智校园手机号和密码或验证码登录；设备码支持附近设备、扫码或手动输入。
 */
public class HotWaterActivity extends Activity {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private HotWaterStore store;
    private HotWaterConfig config;
    private TextView accountTitle;
    private TextView settingsAccountText;
    private TextView loginButton;
    private TextView deviceCodeText;
    private TextView settingsDeviceText;
    private TextView connectionText;
    private View connectionDot;
    private TextView balanceText;
    private TextView statusText;
    private TextView hintText;
    private HotWaterPowerButton toggleButton;
    private ImageView refreshButton;
    private View[] tabPages;
    private LinearLayout[] dockItems;
    private int currentTab;
    private TextView billMonth;
    private TextView billSummary;
    private TextView billMeta;
    private TextView billsStatus;
    private LinearLayout billList;
    private boolean billsLoaded;
    private boolean powerBusy;
    private HotWaterRepository.Action currentAction = HotWaterRepository.Action.NONE;
    private int generation;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (!cn.ztu.campus.security.RuntimeProtection.gate(this)) return;
        Ui.init(this);
        // 本页包含热水密码弹窗、余额、设备码与订单状态，禁止截屏/录屏。
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        store = new HotWaterStore(this);
        config = store.load();

        LinearLayout root = Ui.linear(this, true);
        root.setBackground(Ui.pageBackground());
        int pad = Ui.pagePadding(this);

        LinearLayout header = Ui.linear(this, true);
        header.setPadding(pad, Ui.dp(this, 8), pad, Ui.dp(this, 8));
        LinearLayout headerActions = Ui.linear(this, false);
        headerActions.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = Ui.bold(this, "‹", 30, Ui.PRIMARY);
        back.setGravity(Gravity.CENTER);
        back.setContentDescription("返回");
        back.setBackground(Ui.round(this, Ui.withAlpha(Ui.PRIMARY, Ui.isDark() ? 38 : 18), 22));
        back.setOnClickListener(v -> onBackPressed());
        headerActions.addView(back, new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));
        headerActions.addView(Ui.space(this, 1), new LinearLayout.LayoutParams(0, 1, 1));
        ImageView messages = circleButton(cn.ztu.campus.R.drawable.ic_hotwater_bell, "消息通知", false);
        messages.setOnClickListener(v -> showMessages());
        headerActions.addView(messages, new LinearLayout.LayoutParams(Ui.dp(this, 46), Ui.dp(this, 46)));
        header.addView(headerActions);
        boolean compact = getResources().getDisplayMetrics().heightPixels
                / getResources().getDisplayMetrics().density < 650f;
        TextView title = Ui.bold(this, "趣智校园热水", compact ? 26 : 30, Ui.TEXT);
        title.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 8));
        header.addView(title);
        LinearLayout connection = Ui.linear(this, false);
        connection.setGravity(Gravity.CENTER_VERTICAL);
        connection.setPadding(Ui.dp(this, 10), Ui.dp(this, 5), Ui.dp(this, 12), Ui.dp(this, 5));
        connectionDot = new View(this);
        connection.addView(connectionDot, new LinearLayout.LayoutParams(Ui.dp(this, 8), Ui.dp(this, 8)));
        connectionText = Ui.bold(this, "未完成配置", 12, Ui.MUTED);
        connectionText.setPadding(Ui.dp(this, 7), 0, 0, 0);
        connection.addView(connectionText);
        header.addView(connection, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(header);

        FrameLayout content = new FrameLayout(this);
        tabPages = new View[]{operationsPage(), billsPage(), settingsPage()};
        for (View page : tabPages) content.addView(page);
        root.addView(content, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        LinearLayout dock = Ui.linear(this, false);
        dock.setGravity(Gravity.CENTER);
        dock.setPadding(Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6));
        dock.setBackground(Ui.navigationBackground(this));
        dock.setElevation(Ui.dp(this, 8));
        dockItems = new LinearLayout[]{
                dockItem(cn.ztu.campus.R.drawable.ic_hotwater_water, "用水", 0),
                dockItem(cn.ztu.campus.R.drawable.ic_hotwater_bill, "账单", 1),
                dockItem(cn.ztu.campus.R.drawable.ic_hotwater_settings, "设置", 2)
        };
        for (LinearLayout item : dockItems) {
            dock.addView(item, new LinearLayout.LayoutParams(0, Ui.dp(this, 58), 1));
        }
        LinearLayout.LayoutParams dockLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dockLp.setMargins(Ui.dp(this, 20), 0, Ui.dp(this, 20), Ui.dp(this, 12));
        root.addView(dock, dockLp);
        setContentView(root);
        syncConfigViews();
        selectTab(0);
        refresh();
    }

    private View operationsPage() {
        boolean compact = getResources().getDisplayMetrics().heightPixels
                / getResources().getDisplayMetrics().density < 650f;
        LinearLayout body = Ui.linear(this, true);
        LinearLayout balanceCard = Ui.card(this);
        int cardPadding = Ui.dp(this, compact ? 14 : 18);
        balanceCard.setPadding(cardPadding, cardPadding, cardPadding, cardPadding);
        if (Ui.glassEnabled) {
            balanceCard.setBackground(new GlassDrawable(Ui.dp(this, 24), Ui.dp(this, 1)));
        }

        LinearLayout top = Ui.linear(this, false);
        top.setGravity(Gravity.TOP);
        LinearLayout balanceColumn = Ui.linear(this, true);
        balanceColumn.addView(Ui.caption(this, "可用余额"));
        balanceText = Ui.bold(this, "¥ --", compact ? 30 : 34, Ui.TEXT);
        balanceText.setPadding(0, Ui.dp(this, 2), 0, 0);
        balanceColumn.addView(balanceText);
        top.addView(balanceColumn, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        ImageView recharge = circleButton(cn.ztu.campus.R.drawable.ic_hotwater_wallet, "充值", true);
        recharge.setOnClickListener(v -> showRecharge());
        top.addView(recharge, new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));
        refreshButton = circleButton(cn.ztu.campus.R.drawable.ic_hotwater_refresh, "刷新余额", false);
        refreshButton.setOnClickListener(v -> refresh());
        LinearLayout.LayoutParams refreshLp = new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44));
        refreshLp.setMargins(Ui.dp(this, 8), 0, 0, 0);
        top.addView(refreshButton, refreshLp);
        balanceCard.addView(top);

        statusText = Ui.text(this, "请先登录并绑定设备", 11, Ui.TEXT);
        statusText.setPadding(Ui.dp(this, 10), Ui.dp(this, 5), Ui.dp(this, 10), Ui.dp(this, 5));
        LinearLayout.LayoutParams statusLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        statusLp.setMargins(0, Ui.dp(this, 10), 0, Ui.dp(this, 12));
        balanceCard.addView(statusText, statusLp);

        LinearLayout deviceRow = Ui.linear(this, false);
        deviceRow.setGravity(Gravity.CENTER_VERTICAL);
        deviceCodeText = Ui.text(this, "设备：—", 12, Ui.MUTED);
        deviceRow.addView(deviceCodeText, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView switchDevice = Ui.pill(this, "切换设备",
                Ui.withAlpha(Ui.PRIMARY, Ui.isDark() ? 48 : 24), Ui.PRIMARY);
        switchDevice.setOnClickListener(v -> showDevicePicker());
        deviceRow.addView(switchDevice);
        balanceCard.addView(deviceRow);
        accountTitle = Ui.caption(this, "账号：未登录");
        accountTitle.setPadding(0, Ui.dp(this, 8), 0, 0);
        accountTitle.setOnClickListener(v -> {
            if (config.isLoggedIn()) showAccount(); else showLogin();
        });
        balanceCard.addView(accountTitle);
        body.addView(balanceCard);

        FrameLayout powerArea = new FrameLayout(this);
        toggleButton = new HotWaterPowerButton(this);
        toggleButton.setOnClickListener(v -> toggle());
        int powerSize = compact ? 172 : 236;
        FrameLayout.LayoutParams powerLp = new FrameLayout.LayoutParams(
                Ui.dp(this, powerSize), Ui.dp(this, powerSize));
        powerLp.gravity = Gravity.CENTER;
        powerArea.addView(toggleButton, powerLp);
        body.addView(powerArea, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, compact ? 192 : 276)));
        hintText = Ui.caption(this, "");
        hintText.setGravity(Gravity.CENTER);
        hintText.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), 0);
        body.addView(hintText);
        updatePowerButton();
        return page(body);
    }

    private View billsPage() {
        LinearLayout body = Ui.linear(this, true);
        LinearLayout heading = Ui.linear(this, false);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        heading.addView(Ui.bold(this, "账单", 26, Ui.TEXT), new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView reload = Ui.pill(this, "刷新", Ui.withAlpha(Ui.PRIMARY, 20), Ui.PRIMARY);
        reload.setOnClickListener(v -> loadBills());
        heading.addView(reload);
        body.addView(heading);
        billMonth = Ui.bold(this, "", 17, Ui.TEXT);
        billMonth.setPadding(0, Ui.dp(this, 14), 0, Ui.dp(this, 8));
        body.addView(billMonth);
        LinearLayout summary = Ui.card(this);
        summary.addView(Ui.caption(this, "本月消费"));
        billSummary = Ui.bold(this, "¥ —", 30, Ui.TEXT);
        billSummary.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
        summary.addView(billSummary);
        billMeta = Ui.caption(this, "消费笔数 —");
        summary.addView(billMeta);
        body.addView(summary);
        billsStatus = Ui.caption(this, "进入账单页后自动查询本月记录");
        billsStatus.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 8));
        body.addView(billsStatus);
        billList = Ui.linear(this, true);
        body.addView(billList);
        return page(body);
    }

    private View settingsPage() {
        LinearLayout body = Ui.linear(this, true);
        TextView title = Ui.bold(this, "设置", 26, Ui.TEXT);
        title.setPadding(0, 0, 0, Ui.dp(this, 14));
        body.addView(title);

        LinearLayout accountCard = Ui.card(this);
        accountCard.addView(Ui.bold(this, "趣智校园账号", 17, Ui.TEXT));
        settingsAccountText = Ui.caption(this, "未登录");
        settingsAccountText.setPadding(0, Ui.dp(this, 5), 0, Ui.dp(this, 12));
        accountCard.addView(settingsAccountText);
        loginButton = Ui.button(this, "登录趣智校园");
        loginButton.setOnClickListener(v -> showLogin());
        accountCard.addView(loginButton);
        body.addView(accountCard);
        body.addView(Ui.space(this, 12));

        LinearLayout deviceCard = Ui.card(this);
        deviceCard.addView(Ui.bold(this, "设备绑定", 17, Ui.TEXT));
        settingsDeviceText = Ui.caption(this, "未绑定设备");
        settingsDeviceText.setPadding(0, Ui.dp(this, 5), 0, Ui.dp(this, 10));
        deviceCard.addView(settingsDeviceText);
        TextView nearby = Ui.button(this, "搜索附近设备");
        nearby.setOnClickListener(v -> startNearbyScan());
        deviceCard.addView(nearby);
        TextView scan = Ui.outlineButton(this, "扫码绑定 / 更换设备");
        scan.setOnClickListener(v -> startScan());
        LinearLayout.LayoutParams scanLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        scanLp.setMargins(0, Ui.dp(this, 8), 0, 0);
        deviceCard.addView(scan, scanLp);
        TextView manual = Ui.caption(this, "手动输入设备码");
        manual.setGravity(Gravity.CENTER);
        manual.setPadding(0, Ui.dp(this, 12), 0, 0);
        manual.setOnClickListener(v -> showBind(null));
        deviceCard.addView(manual);
        body.addView(deviceCard);

        body.addView(Ui.section(this, "账户与服务"));
        LinearLayout more = Ui.card(this);
        more.addView(actionRow("消息通知", "系统公告与停水通知", this::showMessages));
        more.addView(Ui.divider(this));
        more.addView(actionRow("账户信息", "余额、绑定手机与项目信息", this::showAccount));
        more.addView(Ui.divider(this));
        more.addView(actionRow("账户充值", "支付宝充值与到账查询", this::showRecharge));
        body.addView(more);
        TextView safety = Ui.caption(this, "设备切换会经过服务端校验；用水或关水待确认时不可切换。");
        safety.setPadding(0, Ui.dp(this, 12), 0, 0);
        body.addView(safety);
        return page(body);
    }

    private ScrollView page(LinearLayout body) {
        int pad = Ui.pagePadding(this);
        body.setPadding(pad, Ui.dp(this, 10), pad, Ui.dp(this, 24));
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.addView(body);
        return scroll;
    }

    private ImageView circleButton(int icon, String description, boolean accent) {
        ImageView button = new ImageView(this);
        button.setImageResource(icon);
        button.setColorFilter(accent ? Ui.WHITE : Ui.PRIMARY);
        button.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
        button.setBackground(Ui.round(this, accent ? Ui.PRIMARY
                : Ui.withAlpha(Ui.PRIMARY, Ui.isDark() ? 48 : 24), 24));
        button.setContentDescription(description);
        Ui.selectable(button);
        return button;
    }

    private LinearLayout dockItem(int icon, String label, int index) {
        LinearLayout item = Ui.linear(this, true);
        item.setGravity(Gravity.CENTER);
        ImageView image = new ImageView(this);
        image.setImageResource(icon);
        item.addView(image, new LinearLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22)));
        TextView text = Ui.bold(this, label, 11, Ui.MUTED);
        text.setGravity(Gravity.CENTER);
        item.addView(text);
        item.setOnClickListener(v -> selectTab(index));
        item.setContentDescription(label);
        return item;
    }

    private void selectTab(int index) {
        currentTab = index;
        for (int i = 0; i < tabPages.length; i++) tabPages[i].setVisibility(i == index ? View.VISIBLE : View.GONE);
        for (int i = 0; i < dockItems.length; i++) {
            boolean selected = i == index;
            int color = selected ? Ui.PRIMARY : Ui.MUTED;
            LinearLayout item = dockItems[i];
            item.setBackground(selected ? Ui.round(this,
                    Ui.withAlpha(Ui.PRIMARY, Ui.isDark() ? 48 : 22), 24) : null);
            ((ImageView) item.getChildAt(0)).setColorFilter(color);
            ((TextView) item.getChildAt(1)).setTextColor(color);
        }
        if (index == 1 && !billsLoaded) loadBills();
    }

    private void updateConnection(String label, int color) {
        connectionText.setText(label);
        connectionText.setTextColor(color);
        connectionDot.setBackground(Ui.round(this, color, 8));
        ((View) connectionText.getParent()).setBackground(Ui.round(this,
                Ui.withAlpha(color, Ui.isDark() ? 42 : 24), 20));
    }

    private void updatePowerButton() {
        if (toggleButton == null) return;
        toggleButton.setState(currentAction == HotWaterRepository.Action.CLOSE, powerBusy);
        toggleButton.setEnabled(currentAction != HotWaterRepository.Action.NONE && !powerBusy);
        if (refreshButton != null) {
            refreshButton.setEnabled(!powerBusy);
            refreshButton.setAlpha(powerBusy ? 0.45f : 1f);
        }
    }

    private void showDevicePicker() {
        if (busy) {
            Toast.makeText(this, "请等待当前热水操作完成", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!config.isLoggedIn()) {
            Toast.makeText(this, "请先登录趣智校园账号", Toast.LENGTH_SHORT).show();
            showLogin();
            return;
        }
        if (hasUnfinishedOrder()) {
            Toast.makeText(this, "当前设备仍有未结束订单，请先完成关水再切换",
                    Toast.LENGTH_LONG).show();
            return;
        }
        String[] actions = {"搜索附近设备", "扫码绑定 / 更换设备", "手动输入设备码"};
        new AlertDialog.Builder(this).setTitle("切换热水设备")
                .setItems(actions, (dialog, which) -> {
                    if (which == 0) startNearbyScan();
                    else if (which == 1) startScan();
                    else showBind(null);
                }).show();
    }

    @Override
    public void onBackPressed() {
        if (currentTab != 0) selectTab(0);
        else super.onBackPressed();
    }

    private void showLogin() {
        if (busy) {
            Toast.makeText(this, "请等待当前热水操作完成", Toast.LENGTH_SHORT).show();
            return;
        }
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
            if (hasUnfinishedOrder() && !config.telephone.equals(result.config.telephone)) {
                Toast.makeText(this, "当前账号仍有未确认结束的用水订单，请先关水再换账号",
                        Toast.LENGTH_LONG).show();
                return;
            }
            // 同一手机号重新登录只轮换凭据，不应丢掉设备绑定和活动订单。
            if (config.telephone.equals(result.config.telephone)) {
                result.config.snCode = config.snCode;
                result.config.macAddress = config.macAddress;
            }
            generation++;
            config = result.config;
            store.save(config);
            syncConfigViews();
            currentAction = HotWaterRepository.Action.NONE;
            toggleButton.setEnabled(false);
            Toast.makeText(this, "登录成功", Toast.LENGTH_SHORT).show();
            refresh();
        } else {
            Toast.makeText(this, result.message, Toast.LENGTH_LONG).show();
        }
    }

    /* ---------------- 扫码 / 蓝牙 / 手动绑定 ---------------- */

    /** 打开扫码页。 */
    private void startScan() {
        if (busy) {
            Toast.makeText(this, "请等待当前热水操作完成", Toast.LENGTH_SHORT).show();
            return;
        }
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
        if (requestCode == REQ_RECHARGE) {
            if (resultCode == RESULT_OK && config.isComplete()) refresh();
            return;
        }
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
        if (busy) {
            Toast.makeText(this, "请等待当前热水操作完成", Toast.LENGTH_SHORT).show();
            return;
        }
        if (hasUnfinishedOrder()) {
            Toast.makeText(this, "当前设备仍有未结束订单，请先完成关水再切换",
                    Toast.LENGTH_LONG).show();
            return;
        }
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
        if (busy) {
            Toast.makeText(this, "请等待当前热水操作完成", Toast.LENGTH_SHORT).show();
            return;
        }
        if (hasUnfinishedOrder()) {
            Toast.makeText(this, "当前设备仍有用水或关水待确认订单，请先完成关水再更换设备",
                    Toast.LENGTH_LONG).show();
            return;
        }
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
                generation++;
                config.snCode = authoritative;
                store.saveDeviceCode(authoritative, name);
                syncConfigViews();
                currentAction = HotWaterRepository.Action.NONE;
                toggleButton.setEnabled(false);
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
            powerBusy = false;
            balanceText.setText("¥ --");
            statusText.setText(config.isLoggedIn() ? "账号已登录，请绑定热水设备" : "请先登录并绑定设备");
            statusText.setBackground(Ui.round(this, Ui.withAlpha(Ui.MUTED, 22), 10));
            updateConnection(config.isLoggedIn() ? "等待绑定设备" : "未完成配置", Ui.MUTED);
            hintText.setText("");
            currentAction = HotWaterRepository.Action.NONE;
            updatePowerButton();
            return;
        }
        if (busy) return;
        powerBusy = true;
        updatePowerButton();
        runBusy("正在刷新…");
        final int requestGeneration = generation;
        final HotWaterConfig requestConfig = config;
        final HotWaterRepository repository = repositoryFor(requestConfig);
        worker.execute(() -> {
            final double balance = HotWaterApi.balance(requestConfig);
            final HotWaterRepository.Result result = repository.refresh();
            ui.post(() -> {
                if (requestGeneration != generation || isFinishing()) return;
                busy = false;
                powerBusy = false;
                balanceText.setText(balance >= 0
                        ? String.format(Locale.CHINA, "¥ %.2f", balance) : "¥ --");
                applyResult(result);
            });
        });
    }

    private static final int REQ_SCAN = 3001;
    private static final int REQ_BLE = 3002;
    private static final int REQ_RECHARGE = 3003;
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

    /** 本月账单：源码同款汇总卡 + 逐笔记录；金额单位始终是服务端返回的元。 */
    private void loadBills() {
        if (!config.isLoggedIn()) {
            billsStatus.setText("请先登录趣智校园账号");
            billSummary.setText("¥ —");
            billMeta.setText("消费笔数 —");
            Toast.makeText(this, "请先登录趣智校园账号", Toast.LENGTH_SHORT).show();
            return;
        }
        if (busy) return;
        final java.util.Calendar cal = java.util.Calendar.getInstance();
        final int year = cal.get(java.util.Calendar.YEAR);
        final int month = cal.get(java.util.Calendar.MONTH) + 1;
        final String queryMonth = cn.ztu.campus.data.HotWaterPolicy.billQueryMonth(year, month);
        final int requestGeneration = generation;
        final HotWaterConfig requestConfig = config;
        billMonth.setText(year + "年" + month + "月");
        billsStatus.setText("正在查询本月账单…");
        runBusy("正在查询账单…");
        worker.execute(() -> {
            final JSONObject json = HotWaterApi.billList(requestConfig, queryMonth);
            ui.post(() -> {
                if (requestGeneration != generation || isFinishing()) return;
                busy = false;
                renderBills(json);
            });
        });
    }

    private void renderBills(JSONObject json) {
        billList.removeAllViews();
        String error = apiError(json);
        if (error != null) {
            billsLoaded = false;
            billSummary.setText("¥ —");
            billMeta.setText("消费笔数 —");
            billsStatus.setText(error);
            return;
        }
        org.json.JSONArray rows = arrayField(json, "data", "list", "records");
        int count = rows == null ? 0 : rows.length();
        java.math.BigDecimal total = rows == null ? null
                : cn.ztu.campus.data.HotWaterPolicy.billTotalYuan(rows);
        billSummary.setText(count == 0 || total == null ? "¥ —" : "¥ " + total.setScale(2,
                java.math.RoundingMode.HALF_UP).toPlainString());
        billMeta.setText(count == 0 ? "暂无消费记录" : "消费笔数 " + count + " 笔");
        billsStatus.setText(count == 0 ? "本月没有消费记录" : "本月记录已同步");
        billsLoaded = true;
        if (rows == null) return;
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row == null) continue;
            JSONObject bill = row.optJSONObject("consumeBillDTO");
            if (bill == null) bill = row;
            String date = text(bill, "consumeDate");
            String description = text(bill, "description");
            if (description.isEmpty()) description = "热水消费";
            java.math.BigDecimal money = parseMoneyYuan(text(bill, "consumeMoney"));

            LinearLayout card = Ui.card(this);
            LinearLayout line = Ui.linear(this, false);
            line.setGravity(Gravity.CENTER_VERTICAL);
            line.addView(Ui.bold(this, description, 15, Ui.TEXT), new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            line.addView(Ui.bold(this, money == null ? "—" : "¥ " + money.setScale(2,
                    java.math.RoundingMode.HALF_UP).toPlainString(), 16, Ui.RED));
            card.addView(line);
            if (!date.isEmpty()) {
                TextView time = Ui.caption(this, date);
                time.setPadding(0, Ui.dp(this, 6), 0, 0);
                card.addView(time);
            }
            LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cardLp.setMargins(0, 0, 0, Ui.dp(this, 10));
            billList.addView(card, cardLp);
        }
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
        if (busy) { Toast.makeText(this, "请等待当前热水操作完成", Toast.LENGTH_SHORT).show(); return; }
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
        if (busy) { Toast.makeText(this, "请等待当前热水操作完成", Toast.LENGTH_SHORT).show(); return; }
        runBusy("正在查询账户…");
        worker.execute(() -> {
            final JSONObject info = HotWaterApi.accountInfo(config);
            final double balance = HotWaterApi.balance(config);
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
                    String status = data.optString("accountStatus", "");
                    if (!status.isEmpty()) sb.append("账户状态：").append("1".equals(status) ? "正常" : status).append('\n');
                }
                sb.append("账户余额：");
                if (balance >= 0) {
                    sb.append(String.format(java.util.Locale.CHINA, "%.2f 元", balance));
                } else {
                    sb.append("—");
                }
                sb.append('\n');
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

    /** 充值独立成 Activity，确保支付宝调用与结果由完整页面生命周期持有。 */
    private void showRecharge() {
        if (!config.isLoggedIn()) { Toast.makeText(this, "请先登录趣智校园账号", Toast.LENGTH_SHORT).show(); return; }
        if (busy) { Toast.makeText(this, "请等待当前热水操作完成", Toast.LENGTH_SHORT).show(); return; }
        startActivityForResult(new Intent(this, HotWaterRechargeActivity.class), REQ_RECHARGE);
    }

    /** 按钮显示与实际操作共用 Repository.Result.action，杜绝显示关水却走进开水分支。 */
    private void toggle() {
        if (!cn.ztu.campus.security.RuntimeProtection.gate(this)) return;
        if (busy || currentAction == HotWaterRepository.Action.NONE) return;
        final HotWaterRepository.Action action = currentAction;
        final int requestGeneration = generation;
        final HotWaterRepository repository = repositoryFor(config);
        powerBusy = true;
        updatePowerButton();
        runBusy(action == HotWaterRepository.Action.CLOSE ? "正在关热水…" : "正在开热水…");
        worker.execute(() -> {
            HotWaterRepository.Result result = action == HotWaterRepository.Action.CLOSE
                    ? repository.close() : repository.open();
            ui.post(() -> {
                if (requestGeneration != generation || isFinishing()) return;
                busy = false;
                powerBusy = false;
                balanceText.setText("¥ --");
                applyResult(result);
                Toast.makeText(this, result.message, Toast.LENGTH_LONG).show();
            });
        });
    }

    private void applyResult(HotWaterRepository.Result result) {
        currentAction = result.action;
        statusText.setText(result.message);
        int statusColor;
        if (result.state == HotWaterRepository.State.OFFLINE
                || result.state == HotWaterRepository.State.ERROR) {
            statusColor = Ui.RED;
            updateConnection("连接异常", Ui.RED);
        } else if (result.state == HotWaterRepository.State.BUSY) {
            statusColor = Ui.ACCENT;
            updateConnection("设备占用", Ui.ACCENT);
        } else if (result.state == HotWaterRepository.State.OPEN_PENDING
                || result.state == HotWaterRepository.State.USING
                || result.state == HotWaterRepository.State.CLOSE_PENDING) {
            statusColor = Ui.BLUE;
            updateConnection("正在使用", Ui.BLUE);
        } else {
            statusColor = Ui.GREEN;
            updateConnection("已连接", Ui.GREEN);
        }
        statusText.setBackground(Ui.round(this, Ui.withAlpha(statusColor,
                Ui.isDark() ? 48 : 24), 10));
        updatePowerButton();
        if (result.state == HotWaterRepository.State.SETTLING) {
            hintText.setText("关水已确认；金额未返回时显示待同步，不会按 0 元处理");
        } else if (result.state == HotWaterRepository.State.OPEN_PENDING) {
            hintText.setText("订单已保存。无论是否收到确认，都保留关热水入口");
        } else if (result.state == HotWaterRepository.State.CLOSE_PENDING) {
            hintText.setText("请勿重复开水；可重试关热水或稍后刷新");
        } else {
            hintText.setText("");
        }
    }

    private HotWaterRepository repositoryFor(final HotWaterConfig target) {
        return new HotWaterRepository(target, new HotWaterSessionStore(this, target),
                new HotWaterRepository.Remote() {
                    @Override public JSONObject status(HotWaterConfig c) { return HotWaterApi.status(c); }
                    @Override public JSONObject open(HotWaterConfig c) { return HotWaterApi.open(c); }
                    @Override public JSONObject openResult(HotWaterConfig c, String orderNo) {
                        return HotWaterApi.openResult(c, orderNo);
                    }
                    @Override public JSONObject close(HotWaterConfig c, String orderNo) {
                        return HotWaterApi.close(c, orderNo);
                    }
                    @Override public JSONObject closeResult(HotWaterConfig c, String orderNo) {
                        return HotWaterApi.closeResult(c, orderNo);
                    }
                    @Override public JSONObject consumeResult(HotWaterConfig c, String orderNo) {
                        return HotWaterApi.consumeResult(c, orderNo);
                    }
                });
    }

    private void syncConfigViews() {
        String account = config.isLoggedIn() ? mask(config.telephone) : "未登录";
        accountTitle.setText("账号：" + account);
        settingsAccountText.setText(config.isLoggedIn()
                ? "已登录 · " + account : "未登录趣智校园");
        loginButton.setText(config.isLoggedIn() ? "重新登录" : "登录趣智校园");
        String device = config.snCode.isEmpty() ? "未绑定"
                : cn.ztu.campus.data.QrCodeParser.formatForDisplay(config.snCode);
        deviceCodeText.setText("设备：" + device);
        settingsDeviceText.setText(config.snCode.isEmpty()
                ? "未绑定：可搜索附近设备、扫码或手动输入" : "设备码 " + device);
        billsLoaded = false;
    }

    private boolean hasUnfinishedOrder() {
        if (config == null || !config.isLoggedIn()) return false;
        HotWaterSessionStore sessions = new HotWaterSessionStore(this, config);
        if (!sessions.loadOrderNo().isEmpty()) return true;
        for (HotWaterRepository.PendingSettlement pending : sessions.loadPendingSettlements()) {
            if (!pending.closeConfirmed) return true;
        }
        return false;
    }

    private boolean busy;
    private void runBusy(String msg) {
        // 之前误写成了 if (running)，但 running 从未被赋值，
        // 导致防重复点击形同虚设：连点会并发发多个开/关阀请求。
        if (busy) return;
        busy = true;
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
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
    private static java.math.BigDecimal parseMoneyYuan(String raw) {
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
        generation++;
        if (nearby != null) { nearby.stop(); nearby = null; }
        worker.shutdownNow();
    }
}
