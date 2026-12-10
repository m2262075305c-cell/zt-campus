package cn.ztu.campus.ui;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import cn.ztu.campus.data.LocalStore;
import cn.ztu.campus.electric.ElectricBalance;
import cn.ztu.campus.electric.ElectricDingTalkLink;
import cn.ztu.campus.electric.ElectricProtocol;
import cn.ztu.campus.electric.ElectricReadingStore;
import cn.ztu.campus.electric.ElectricRecord;
import cn.ztu.campus.electric.ElectricSession;

/**
 * 电费余额页。
 *
 * <p><b>本页只读</b>：查余额与充值记录，<b>不做支付</b>。
 * 充值需要资金操作（下单、支付、退款），风险与本页不是一个量级，
 * 需要单独一轮做，且必须加金额二次确认与结果回查。
 *
 * <p>余额不足时提供「去充值」入口，跳到官方页面由用户自己完成——
 * 这样钱的操作始终在官方页面上，本 App 不碰。
 *
 * <p><b>关于 token</b>：电费接口需要钉钉免登换来的 token。钉钉的
 * {@code requestAuthCode} 只能在钉钉容器内运行，普通 App 里拿不到。
 * 所以本期提供「手动粘贴 token」作为过渡（文案里写清获取步骤），
 * 后续接入钉钉开放平台 SDK 后只需替换 {@link ElectricSession.TokenProvider}。
 */
public final class ElectricActivity extends Activity {

    private static final String KEY_ROOM = "electric_room_id";

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());

    private ElectricSession session;
    private LocalStore store;

    private LinearLayout content;
    private TextView statusText;
    private boolean busy;
    private String roomId = "";

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (!cn.ztu.campus.security.RuntimeProtection.gate(this)) return;
        Ui.init(this);
        // 本页显示住宿房间与消费信息，禁止截屏录屏
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);

        session = new ElectricSession(this);
        store = new LocalStore(this);
        roomId = store.getString(KEY_ROOM, "");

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

        body.addView(Ui.topBar(this, "电费", this::finish));
        TextView subtitle = Ui.caption(this, "查询宿舍电费余额与充值记录 · 不含支付");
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
        worker.shutdownNow();
        super.onDestroy();
    }

    // ==================================================================
    // 渲染
    // ==================================================================

    private void render() {
        content.removeAllViews();
        if (!session.hasToken()) {
            renderNeedAuth();
        } else {
            content.addView(accountCard(), cardParams());
            content.addView(roomCard(), cardParams());
            content.addView(balanceCard(), cardParams());
            loadBalance();
            loadRecords();
            // 已授权时把自动读取也带上，两种数据互为参考
            content.addView(autoReadCard(), cardParams());
            // 兜底：读屏这条路不通时，用户还能自己填一次
            content.addView(manualCard(), cardParams());
        }
    }

    /**
     * 「自动记录余额」卡片（已授权登录时显示）。
     *
     * <p>未授权时它的等价内容在 {@link #primaryReadCard()} 里，那是主入口。
     * 这里保留一份是为了让接口数据和屏幕读数能对照——两者不一致时
     * 说明其中一路有问题，用户能看出来。
     */
    private View autoReadCard() {
        LinearLayout card = Ui.card(this);
        boolean enabled = isAccessibilityServiceEnabled();
        ElectricReadingStore readings = new ElectricReadingStore(this);

        card.addView(Ui.bold(this, "屏幕读数", 15, Ui.TEXT));

        if (enabled) {
            if (readings.hasReading()) {
                String amount = String.format(java.util.Locale.CHINA, "%.2f",
                        readings.balance());
                card.addView(Ui.caption(this,
                        "最近读到 " + amount + " 元（" + readings.readAtText() + "）"));
            } else {
                card.addView(Ui.caption(this,
                        "已开启，但还没读到数据。去钉钉打开一次电费页即可。"));
            }
        } else {
            card.addView(Ui.caption(this,
                    "开启后可在钉钉打开电费页时自动记下余额。"));
            TextView go = Ui.outlineButton(this, "去系统设置开启");
            go.setContentDescription("打开系统无障碍设置以启用余额读取");
            go.setOnClickListener(v -> openAccessibilitySettings());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Ui.dp(this, 10);
            card.addView(go, lp);
        }
        return card;
    }

    /**
     * 本应用的无障碍服务是否已在系统里启用。
     *
     * <p>用 {@link android.view.accessibility.AccessibilityManager} 而不是读
     * {@code Settings.Secure}：后者在部分 ROM 上返回值不可靠（实测模拟器上
     * 写完 set 后读出来是 null），前者是官方给应用查询「哪些服务正在运行」的接口。
     * 两条路都试，任一为真就算启用。
     */
    private boolean isAccessibilityServiceEnabled() {
        // 路径一：官方接口
        try {
            android.view.accessibility.AccessibilityManager am =
                    (android.view.accessibility.AccessibilityManager)
                            getSystemService(ACCESSIBILITY_SERVICE);
            if (am != null) {
                java.util.List<android.accessibilityservice.AccessibilityServiceInfo> list =
                        am.getEnabledAccessibilityServiceList(
                                android.accessibilityservice.AccessibilityServiceInfo
                                        .FEEDBACK_ALL_MASK);
                if (list != null) {
                    for (android.accessibilityservice.AccessibilityServiceInfo info : list) {
                        String id = info.getId();
                        if (id != null && id.contains("ElectricAccessibilityService")) {
                            return true;
                        }
                    }
                }
            }
        } catch (Exception ignored) {
            // 某些 ROM 上这个接口可能受限，继续走路径二
        }

        // 路径二：读系统设置（部分 ROM 上 AccessibilityManager 返回不全，用它兜底）
        try {
            String enabled = android.provider.Settings.Secure.getString(
                    getContentResolver(),
                    android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (enabled == null || enabled.isEmpty()) return false;
            return enabled.contains("ElectricAccessibilityService");
        } catch (Exception exc) {
            return false;
        }
    }

    private void openAccessibilitySettings() {
        try {
            startActivity(new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS));
            setStatus("在列表里找到「昭院通」，打开开关后返回");
        } catch (Exception exc) {
            setStatus("无法打开系统设置：" + exc.getClass().getSimpleName());
        }
    }

    /**
     * 未授权时的主路径：一键跳转钉钉官方电费页。
     *
     * <p>这是给普通用户的路——点一下就到钉钉里，余额直接看得见。
     * 不需要 token、不需要 USB 调试、不需要无障碍。
     *
     * <p>唯一的一次性成本是绑定 corpId：电费页的免登 JS 要求 URL 带 corpId，
     * 否则卡在「正在登录」。corpId 只能在钉钉里看到，所以让用户复制一次链接。
     */
    /**
     * 未授权时的主路径：靠无障碍读屏自动记录余额。
     *
     * <p><b>为什么不用「绑定链接 + 一键跳转」了</b>：那条路要求用户从钉钉复制
     * 电费页链接以取得 corpId，但「数智昭院」是钉钉微应用，真机上取不到可复制的
     * URL（2026-12-10 实测失败）。所以改成不依赖 corpId 的方案：
     * 用户在钉钉里正常打开电费页，本应用读屏幕。
     *
     * <p>用户只需：授权一次 → 平时怎么看电费就怎么看 → 回到本页就有数字。
     */
    private void renderNeedAuth() {
        content.addView(primaryReadCard(), cardParams());
        content.addView(manualCard(), cardParams());
        content.addView(advancedCard(), cardParams());
    }

    /** 主入口：自动读取余额。 */
    private View primaryReadCard() {
        LinearLayout card = Ui.card(this);
        boolean a11y = isAccessibilityServiceEnabled();
        ElectricReadingStore readings = new ElectricReadingStore(this);

        card.addView(Ui.bold(this, "查看电费余额", 16, Ui.TEXT));

        if (a11y) {
            card.addView(Ui.caption(this,
                    "怎么用：在钉钉里打开电费页看一眼，余额会自动记到这里。"));

            LinearLayout steps = Ui.linear(this, true);
            steps.setPadding(0, Ui.dp(this, 10), 0, 0);
            addStep(steps, 1, "点下面按钮打开钉钉");
            addStep(steps, 2, "进入「数智昭院」→ 电费/电控充值");
            addStep(steps, 3, "回到本页，余额已自动记录");
            card.addView(steps);

            TextView open = Ui.button(this, "打开钉钉");
            open.setContentDescription("打开钉钉，之后自行进入数智昭院的电费页");
            open.setOnClickListener(v -> openDingTalkApp());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Ui.dp(this, 12);
            card.addView(open, lp);

            // 已读到的数据
            if (readings.hasReading()) {
                String amount = String.format(java.util.Locale.CHINA, "%.2f",
                        readings.balance());
                TextView value = Ui.bold(this, amount + " 元", 24, Ui.TEXT);
                value.setPadding(0, Ui.dp(this, 14), 0, 0);
                card.addView(value);
                String extra = "";
                if (readings.battery() != null) {
                    extra = "剩余 " + String.format(java.util.Locale.CHINA, "%.2f",
                            readings.battery()) + " 度 · ";
                }
                card.addView(Ui.caption(this,
                        extra + "读取于 " + readings.readAtText()));
            } else {
                // 读屏还没出数时，把手动记录顶上来——否则用户看到的是「什么都没有」，
                // 而实际上他昨天填过一次
                ElectricReadingStore manual = new ElectricReadingStore(this);
                if (manual.hasManual()) {
                    TextView value = Ui.bold(this,
                            ElectricBalance.amountText(manual.manualBalance()) + " 元", 24, Ui.TEXT);
                    value.setPadding(0, Ui.dp(this, 14), 0, 0);
                    card.addView(value);
                    card.addView(Ui.caption(this,
                            "手动录入于 " + manual.manualAtText() + "（读屏尚未读到，见下方输入框可更新）"));
                } else {
                    card.addView(Ui.caption(this,
                            "还没有读到数据，去钉钉打开一次电费页即可；"
                                    + "或者直接在下面手动填一次。"));
                }
            }
        } else {
            card.addView(Ui.caption(this,
                    "需要开启一次「余额读取」权限。开启后不用再管，"
                            + "你在钉钉看电费时本应用会自动记下余额。"));

            LinearLayout steps = Ui.linear(this, true);
            steps.setPadding(0, Ui.dp(this, 10), 0, 0);
            addStep(steps, 1, "点下面按钮进入系统无障碍设置");
            addStep(steps, 2, "找到「昭院通 · 电费余额读取」，打开开关");
            addStep(steps, 3, "返回本页，之后就能自动记录");
            card.addView(steps);

            TextView go = Ui.button(this, "去系统设置开启");
            go.setContentDescription("打开系统无障碍设置以启用余额读取");
            go.setOnClickListener(v -> openAccessibilitySettings());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Ui.dp(this, 12);
            card.addView(go, lp);

            card.addView(Ui.caption(this,
                    "只读取钉钉界面的文字，不点击、不修改任何东西，"
                            + "也不会读取其它应用的界面。"));
        }
        return card;
    }

    /**
     * 手动录入余额（兜底方案）。
     *
     * <p><b>为什么要有它</b>：读屏依赖钉钉把 H5 的文字暴露给无障碍，
     * 这一点不受我们控制（三条技术路线都试过，见 docs/HANDOFF.md §4）。
     * 手动录入零权限依赖，即使读屏永远拿不到数据，用户也能得到
     * 「余额 23.50 元，低于 10 元会提醒」这个最核心的价值。
     *
     * <p><b>为什么不自动刷新</b>：没有任何接口能替用户拿到最新余额，
     * 所以这里只做「用户看到什么就填什么」。卡片上必须写清录入时间，
     * 否则三天前的数字会被当成实时余额——那比不显示更危险。
     */
    private View manualCard() {
        LinearLayout card = Ui.card(this);
        ElectricReadingStore readings = new ElectricReadingStore(this);

        card.addView(Ui.bold(this, "自己填一次余额", 16, Ui.TEXT));
        card.addView(Ui.caption(this,
                "读屏读不到时用它：照着钉钉里看到的数字填一次。"
                        + "只存在本机用于低余额提醒，不上传、不参与支付。"));

        if (readings.hasManual()) {
            Double amount = readings.manualBalance();
            TextView value = Ui.bold(this,
                    ElectricBalance.amountText(amount) + " 元", 24, Ui.TEXT);
            value.setPadding(0, Ui.dp(this, 12), 0, 0);
            card.addView(value);

            String extra = "";
            if (readings.manualBattery() != null) {
                extra = "剩余 " + ElectricBalance.amountText(readings.manualBattery()) + " 度 · ";
            }
            card.addView(Ui.caption(this,
                    extra + "手动录入于 " + readings.manualAtText()));

            if (amount != null && amount < ElectricBalance.LOW_THRESHOLD) {
                TextView warn = Ui.text(this,
                        "余额低于 " + (int) ElectricBalance.LOW_THRESHOLD + " 元，建议尽快充值。",
                        14, Ui.RED);
                warn.setPadding(0, Ui.dp(this, 8), 0, 0);
                card.addView(warn);
            }

            TextView clear = Ui.caption(this, "清除这条记录 ›");
            clear.setPadding(0, Ui.dp(this, 10), 0, 0);
            clear.setOnClickListener(v -> {
                new ElectricReadingStore(this).clearManual();
                setStatus("已清除手动记录");
                render();
            });
            card.addView(clear);
        }

        EditText amountInput = Ui.input(this, "余额（元），如 25.50");
        amountInput.setSingleLine(true);
        amountInput.setInputType(InputType.TYPE_CLASS_NUMBER
                | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        LinearLayout.LayoutParams amountLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        amountLp.topMargin = Ui.dp(this, 12);
        card.addView(amountInput, amountLp);

        EditText batteryInput = Ui.input(this, "剩余电量（度），可不填");
        batteryInput.setSingleLine(true);
        batteryInput.setInputType(InputType.TYPE_CLASS_NUMBER
                | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        LinearLayout.LayoutParams batteryLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        batteryLp.topMargin = Ui.dp(this, 8);
        card.addView(batteryInput, batteryLp);

        TextView save = Ui.button(this, "保存余额");
        save.setContentDescription("保存手动填写的电费余额");
        save.setOnClickListener(v -> {
            String rawAmount = amountInput.getText().toString().trim();
            Double amount = ElectricBalance.parseManualAmount(rawAmount);
            if (amount == null) {
                // 三种失败分开说，否则「填了个 999999」会被当成「格式不对」，用户不知道该改哪
                if (rawAmount.isEmpty()) {
                    setStatus("请先填余额");
                } else if (rawAmount.replaceAll("[^0-9]", "").length() > 0) {
                    setStatus("余额超出合理范围（0 ~ 100000 元），请核对");
                } else {
                    setStatus("余额请填数字，例如 25.50");
                }
                amountInput.requestFocus();
                return;
            }
            String rawBattery = batteryInput.getText().toString().trim();
            Double battery = null;
            if (!rawBattery.isEmpty()) {
                battery = ElectricBalance.parseManualBattery(rawBattery);
                if (battery == null) {
                    boolean numeric = rawBattery.replaceAll("[^0-9]", "").length() > 0;
                    setStatus(numeric
                            ? "电量超出合理范围（0 ~ 100000 度），请核对"
                            : "电量请填数字，例如 51.2；不想填就留空");
                    batteryInput.requestFocus();
                    return;
                }
            }
            new ElectricReadingStore(this).saveManual(amount, battery);
            setStatus("已记录 " + ElectricBalance.amountText(amount) + " 元");
            render();
        });
        LinearLayout.LayoutParams saveLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        saveLp.topMargin = Ui.dp(this, 12);
        card.addView(save, saveLp);

        TextView open = Ui.outlineButton(this, "打开钉钉看余额");
        open.setContentDescription("打开钉钉，之后自行进入数智昭院的电费页查看余额");
        open.setOnClickListener(v -> openDingTalkApp());
        LinearLayout.LayoutParams openLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        openLp.topMargin = Ui.dp(this, 8);
        card.addView(open, openLp);

        return card;
    }

    /** 打开钉钉。不做深链跳转——钉钉微应用取不到 URL，跳不到具体页面。 */
    private void openDingTalkApp() {
        try {
            Intent intent = getPackageManager()
                    .getLaunchIntentForPackage("com.alibaba.android.rimet");
            if (intent == null) {
                setStatus("未安装钉钉");
                return;
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
            setStatus("在钉钉里进入数智昭院 → 电费，回来即可");
        } catch (Exception exc) {
            setStatus("无法打开钉钉：" + exc.getClass().getSimpleName());
        }
    }

    /** 进阶：凭证方式，只给愿意折腾的用户，文案如实写清难度。 */
    private View advancedCard() {
        LinearLayout advanced = Ui.card(this);
        advanced.addView(Ui.bold(this, "让本页自动查询（需要凭证）", 16, Ui.TEXT));
        advanced.addView(Ui.caption(this,
                "电费接口只认钉钉免登身份。凭证存在钉钉自己的网页存储里，"
                        + "与外部浏览器互不相通，要取到必须用电脑配合调试。"));

        LinearLayout steps = Ui.linear(this, true);
        steps.setPadding(0, Ui.dp(this, 10), 0, 0);
        addStep(steps, 1, "手机连电脑，打开 USB 调试");
        addStep(steps, 2, "电脑 Chrome 访问 chrome://inspect，找到钉钉的 WebView");
        addStep(steps, 3, "在控制台执行 localStorage.getItem('token')，复制结果");
        addStep(steps, 4, "回到本页粘贴");
        advanced.addView(steps);

        advanced.addView(Ui.caption(this,
                "凭证等同登录态，有效期约数小时。请不要发给他人，"
                        + "本机用 Keystore 加密保存。"));

        TextView paste = Ui.outlineButton(this, "我已有凭证，粘贴使用");
        paste.setContentDescription("粘贴从钉钉调试控制台取得的凭证");
        paste.setOnClickListener(v -> showTokenDialog());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 10);
        advanced.addView(paste, lp);

        // 手动指定 corpId：钉钉微应用通常取不到链接，所以这条一般用不上，
        // 只在能从别的渠道拿到组织 ID 时才需要
        TextView corpLink = Ui.caption(this, "如果知道学校钉钉的 corpId，点这里手动指定 ›");
        corpLink.setPadding(0, Ui.dp(this, 12), 0, 0);
        corpLink.setOnClickListener(v -> showLinkDialog());
        advanced.addView(corpLink);
        return advanced;
    }

    /** 手动指定 corpId（一般用不到，见 advancedCard 里的说明）。 */
    private void showLinkDialog() {
        EditText input = Ui.input(this, "粘贴钉钉链接或直接填 corpId");
        input.setSingleLine(false);
        input.setMinLines(3);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);

        LinearLayout box = Ui.linear(this, true);
        box.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
        box.addView(input);

        new android.app.AlertDialog.Builder(this)
                .setTitle("指定钉钉 corpId")
                .setMessage("钉钉微应用一般取不到可复制的链接。"
                        + "如果你从学校通知或同学那里拿到了 corpId（ding 开头 32 位），可以填在这里。")
                .setView(box)
                .setPositiveButton("保存", (d, w) -> {
                    String value = input.getText().toString().trim();
                    ElectricDingTalkLink.Parsed parsed = ElectricDingTalkLink.parse(value);
                    if (!parsed.ok()) {
                        new android.app.AlertDialog.Builder(this)
                                .setTitle("不可用")
                                .setMessage(parsed.error)
                                .setPositiveButton("重试", (dd, ww) -> showLinkDialog())
                                .setNegativeButton("取消", null)
                                .show();
                        return;
                    }
                    session.saveDingCorpId(parsed.corpId);
                    setStatus("已保存，点「打开钉钉电费页」试试");
                    render();
                    // 保存后直接尝试跳转，省一步
                    openElectricInDingTalk(parsed.corpId);
                })
                .setNegativeButton("取消", null)
                .show();
    }

    /**
     * 跳转到钉钉内的官方电费页。
     *
     * <p>用 {@code dingtalkclient/page/link} 让钉钉用自己的 WebView 打开，
     * 这样才会注入 {@code dd} 对象、免登 JSAPI 才可用。
     * 若设备没装钉钉，如实提示——不要静默失败让用户以为点了没反应。
     */
    private void openElectricInDingTalk(String corpId) {
        String page = ElectricDingTalkLink.buildPageUrl(corpId);
        String uri = ElectricDingTalkLink.buildDingTalkUri(corpId);
        if (page.isEmpty() || uri.isEmpty()) {
            setStatus("绑定信息不完整，请重新绑定");
            return;
        }
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(uri));
            intent.setPackage("com.alibaba.android.rimet");
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
            setStatus("已打开钉钉，页面上会显示余额");
        } catch (Exception exc) {
            // 没装钉钉：给出可操作的替代，而不是只报错
            new android.app.AlertDialog.Builder(this)
                    .setTitle("未找到钉钉")
                    .setMessage("跳转需要安装钉钉。也可以复制链接，在手机浏览器或电脑上打开。")
                    .setPositiveButton("复制链接", (d, w) -> copyToClipboard("电费页链接", page))
                    .setNegativeButton("取消", null)
                    .show();
        }
    }

    private void copyToClipboard(String label, String text) {
        try {
            android.content.ClipboardManager cm = (android.content.ClipboardManager)
                    getSystemService(android.content.Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(android.content.ClipData.newPlainText(label, text));
                setStatus("已复制到剪贴板");
            }
        } catch (Exception exc) {
            setStatus("复制失败");
        }
    }

    /** 分步指引的一行。 */
    private void addStep(LinearLayout parent, int index, String text) {
        LinearLayout row = Ui.linear(this, false);
        row.setGravity(Gravity.TOP);
        TextView badge = Ui.bold(this, String.valueOf(index), 12, Ui.PRIMARY);
        badge.setGravity(Gravity.CENTER);
        badge.setBackground(Ui.round(this, Ui.withAlpha(Ui.PRIMARY, Ui.isDark() ? 46 : 22), 11));
        row.addView(badge, new LinearLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22)));
        TextView label = Ui.caption(this, text);
        LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        labelLp.leftMargin = Ui.dp(this, 8);
        row.addView(label, labelLp);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = Ui.dp(this, 8);
        parent.addView(row, rowLp);
    }

    private void showTokenDialog() {
        EditText input = Ui.input(this, "粘贴凭证");
        input.setSingleLine(false);
        input.setMinLines(3);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        LinearLayout box = Ui.linear(this, true);
        box.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
        box.addView(input);

        new android.app.AlertDialog.Builder(this)
                .setTitle("粘贴钉钉凭证")
                .setView(box)
                .setPositiveButton("保存", (d, w) -> {
                    String value = input.getText().toString().trim();
                    if (value.isEmpty()) {
                        setStatus("凭证为空");
                        return;
                    }
                    saveAndVerifyToken(value);
                })
                .setNegativeButton("取消", null)
                .show();
    }

    /**
     * 保存凭证并立即校验。
     *
     * <p><b>为什么要校验</b>：token 是从浏览器复制来的长串，很容易漏字符、
     * 多带引号、或者复制到已经过期的旧值。不校验的话用户会看到「凭证已保存」，
     * 然后一查询就 102，误以为是接口坏了。
     *
     * <p>校验方式：`checkToken()` 用一个轻量请求探测，只有 102/103 才算无效。
     * 无效时<b>不保存</b>并说明原因，避免把坏 token 落盘。
     */
    private void saveAndVerifyToken(String value) {
        setStatus("正在校验凭证…");
        worker.execute(() -> {
            // 先临时存到内存里才能发请求；校验失败再清掉
            session.saveToken(value);
            boolean ok = session.checkToken();
            ui.post(() -> {
                if (ok) {
                    setStatus("凭证有效，已保存");
                    render();
                } else {
                    session.clear();
                    setStatus("凭证无效或已过期");
                    new android.app.AlertDialog.Builder(this)
                            .setTitle("凭证不可用")
                            .setMessage("服务端拒绝了这串凭证，可能原因：\n\n"
                                    + "1. 复制不完整（漏字符或多带引号）\n"
                                    + "2. 凭证已过期（重新登录钉钉再取一次）\n"
                                    + "3. 复制的是别的站点或别的账号的凭证\n\n"
                                    + "请回到钉钉重新打开电费页，再取一次。")
                            .setPositiveButton("重新粘贴", (dd, ww) -> showTokenDialog())
                            .setNegativeButton("取消", null)
                            .show();
                }
            });
        });
    }

    private View accountCard() {
        LinearLayout card = Ui.card(this);
        LinearLayout row = Ui.linear(this, false);
        row.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout texts = Ui.linear(this, true);
        String name = session.userName().isEmpty() ? "已授权" : session.userName();
        texts.addView(Ui.bold(this, name, 16, Ui.TEXT));
        texts.addView(Ui.caption(this, "钉钉免登身份"));
        row.addView(texts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        TextView logout = Ui.outlineButton(this, "解绑");
        logout.setOnClickListener(v -> confirmClear());
        row.addView(logout, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        card.addView(row);
        return card;
    }

    private void confirmClear() {
        new android.app.AlertDialog.Builder(this)
                .setTitle("解绑")
                .setMessage("将清除本机保存的凭证，下次需要重新粘贴。")
                .setPositiveButton("解绑", (d, w) -> {
                    session.clear();
                    setStatus("已解绑");
                    render();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private View roomCard() {
        LinearLayout card = Ui.card(this);
        card.addView(Ui.bold(this, "宿舍房间", 16, Ui.TEXT));

        EditText input = Ui.input(this, "房间号，如 302");
        input.setText(roomId);
        input.setSingleLine(true);
        LinearLayout.LayoutParams inputLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        inputLp.topMargin = Ui.dp(this, 10);
        card.addView(input, inputLp);

        TextView query = Ui.button(this, busy ? "正在查询…" : "查询余额");
        query.setEnabled(!busy);
        query.setOnClickListener(v -> {
            String value = input.getText().toString().trim();
            if (value.isEmpty()) {
                setStatus("请先填写房间号");
                return;
            }
            roomId = value;
            store.putString(KEY_ROOM, value);
            loadBalance();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 10);
        card.addView(query, lp);
        return card;
    }

    /** 余额展示区。内容由 loadBalance 填充。 */
    private View balanceCard() {
        LinearLayout card = Ui.card(this);
        card.addView(Ui.bold(this, "账户余额", 16, Ui.TEXT));
        LinearLayout holder = Ui.linear(this, true);
        holder.setId(BALANCE_HOLDER_ID);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 10);
        card.addView(holder, lp);
        return card;
    }

    private static final int BALANCE_HOLDER_ID = 0x7f0f0001;

    // ==================================================================
    // 数据
    // ==================================================================

    private void loadBalance() {
        if (busy || roomId.isEmpty()) return;
        if (!session.hasToken()) {
            render();
            return;
        }
        busy = true;
        setStatus("正在查询余额…");

        worker.execute(() -> {
            ElectricSession.Result<ElectricBalance> result = session.balance(roomId);
            ui.post(() -> {
                busy = false;
                LinearLayout holder = content.findViewById(BALANCE_HOLDER_ID);
                if (holder == null) return;
                holder.removeAllViews();

                if (!result.ok) {
                    setStatus(result.message);
                    if (result.tokenExpired) {
                        session.clear();
                        render();
                        return;
                    }
                    holder.addView(Ui.caption(this, "查询失败：" + result.message));
                    return;
                }

                ElectricBalance b = result.value;
                setStatus("");
                holder.addView(balanceRow("余额", b.balanceText() + " 元",
                        b.isLow() ? Ui.PRIMARY : Ui.TEXT, 26));
                holder.addView(balanceRow("剩余电量", b.batteryText() + " 度", Ui.TEXT, 15));
                holder.addView(balanceRow("电价", b.rateText() + " 元/度", Ui.TEXT, 15));
                if (!b.roomName.isEmpty()) {
                    holder.addView(balanceRow("房间", b.roomName, Ui.MUTED, 14));
                }
                if (b.isLow()) {
                    holder.addView(Ui.caption(this, "余额低于 10 元，建议及时充值。"));
                }

                TextView go = Ui.button(this, "去充值（官方页面）");
                go.setOnClickListener(v -> openChargePage());
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.topMargin = Ui.dp(this, 12);
                holder.addView(go, lp);
                holder.addView(Ui.caption(this,
                        "充值在官方页面完成，本应用不参与支付。"));
            });
        });
    }

    private View balanceRow(String label, String value, int color, int sizeSp) {
        LinearLayout row = Ui.linear(this, false);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(Ui.caption(this, label), new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row.addView(Ui.bold(this, value, sizeSp, color));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 6);
        row.setLayoutParams(lp);
        return row;
    }

    private void loadRecords() {
        if (!session.hasToken()) return;
        worker.execute(() -> {
            ElectricSession.Result<List<ElectricRecord>> result = session.records(1, 10);
            ui.post(() -> {
                if (!result.ok || result.value == null) return;
                content.addView(recordsCard(result.value), cardParams());
            });
        });
    }

    private View recordsCard(List<ElectricRecord> records) {
        LinearLayout card = Ui.card(this);
        card.addView(Ui.bold(this, "最近充值", 16, Ui.TEXT));
        if (records.isEmpty()) {
            card.addView(Ui.caption(this, "暂无充值记录"));
            return card;
        }
        for (ElectricRecord r : records) {
            LinearLayout row = Ui.linear(this, false);
            row.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout texts = Ui.linear(this, true);
            texts.addView(Ui.text(this, r.timeText(), 14, Ui.TEXT));
            if (!r.status.isEmpty()) texts.addView(Ui.caption(this, r.status));
            row.addView(texts, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            row.addView(Ui.bold(this, r.amountText(), 15, Ui.TEXT));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Ui.dp(this, 10);
            card.addView(row, lp);
        }
        return card;
    }

    private void openChargePage() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW,
                    android.net.Uri.parse(ElectricProtocol.CHARGE_PAGE)));
        } catch (Exception exc) {
            setStatus("无法打开充值页面：" + exc.getClass().getSimpleName());
        }
    }

    // ==================================================================
    // 工具
    // ==================================================================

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
}
