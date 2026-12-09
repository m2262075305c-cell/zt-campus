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
        }
        content.addView(autoReadCard(), cardParams());
    }

    /**
     * 「自动记录余额」卡片。
     *
     * <p>这条路径解决的是「打开 App 就能看到数字」：用户在钉钉里打开电费页时，
     * 无障碍服务顺带把余额记下来。勾选一次即生效，不需要 token、不需要输入。
     *
     * <p>没有做成应用内开关：系统设置里的勾选本身就是同意，多一层开关只会
     * 让用户忘了开、然后以为功能坏了。
     */
    private View autoReadCard() {
        LinearLayout card = Ui.card(this);
        boolean enabled = isAccessibilityServiceEnabled();
        ElectricReadingStore readings = new ElectricReadingStore(this);

        card.addView(Ui.bold(this, "自动记录余额", 15, Ui.TEXT));

        if (enabled) {
            card.addView(Ui.caption(this,
                    "已开启。你在钉钉里打开电费页时，会自动记下余额，不用手动输入。"));
            if (readings.hasReading()) {
                String amount = String.format(java.util.Locale.CHINA, "%.2f",
                        readings.balance());
                card.addView(Ui.caption(this,
                        "最近读到：" + amount + " 元（" + readings.readAtText() + "）"));
            } else {
                card.addView(Ui.caption(this,
                        "还没有读到数据。去钉钉打开一次电费页，回来这里就能看到。"));
            }
        } else {
            card.addView(Ui.caption(this,
                    "开启后，你在钉钉里打开电费页时，本应用会自动记下余额。"
                            + "只读取钉钉界面的文字，不点击、不修改任何东西。"));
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
    private void renderNeedAuth() {
        LinearLayout card = Ui.card(this);

        String corpId = session.dingCorpId();
        boolean bound = corpId != null && !corpId.isEmpty();

        card.addView(Ui.bold(this, "查看电费余额", 16, Ui.TEXT));

        if (bound) {
            card.addView(Ui.caption(this,
                    "点下方按钮直接进入钉钉的官方电费页，页面上会显示当前余额。"
                            + "只查看，不做任何修改。"));
            TextView open = Ui.button(this, "打开钉钉电费页");
            open.setContentDescription("跳转到钉钉内的官方电费页面");
            open.setOnClickListener(v -> openElectricInDingTalk(corpId));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Ui.dp(this, 12);
            card.addView(open, lp);

            TextView rebind = Ui.caption(this, "换个账号或链接不对？点这里重新绑定");
            rebind.setTextIsSelectable(false);
            rebind.setPadding(0, Ui.dp(this, 10), 0, 0);
            rebind.setOnClickListener(v -> showLinkDialog());
            card.addView(rebind);
        } else {
            card.addView(Ui.caption(this,
                    "只需绑定一次：在钉钉里打开电费页，点右上角「···」→「复制链接」，"
                            + "回到这里粘贴。之后每次都能一键直达。"));

            LinearLayout steps = Ui.linear(this, true);
            steps.setPadding(0, Ui.dp(this, 10), 0, 0);
            addStep(steps, 1, "打开钉钉 →「数智昭院」→ 找到电费/电控充值");
            addStep(steps, 2, "进入后点右上角「···」→「复制链接」");
            addStep(steps, 3, "回到本页点下方按钮，粘贴刚才复制的链接");
            card.addView(steps);

            TextView bind = Ui.button(this, "绑定钉钉电费页");
            bind.setContentDescription("粘贴从钉钉复制的链接以完成绑定");
            bind.setOnClickListener(v -> showLinkDialog());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Ui.dp(this, 12);
            card.addView(bind, lp);
        }
        content.addView(card, cardParams());

        // 进阶路径：让本页自动查询（需要凭证），折叠在下面
        if (bound) {
            content.addView(advancedCard(), cardParams());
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
        return advanced;
    }

    /** 粘贴钉钉链接完成绑定。 */
    private void showLinkDialog() {
        EditText input = Ui.input(this, "粘贴从钉钉复制的链接");
        input.setSingleLine(false);
        input.setMinLines(3);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);

        LinearLayout box = Ui.linear(this, true);
        box.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
        box.addView(input);

        new android.app.AlertDialog.Builder(this)
                .setTitle("绑定钉钉电费页")
                .setMessage("在钉钉的电费页面点「···→复制链接」，把内容粘到下面。")
                .setView(box)
                .setPositiveButton("绑定", (d, w) -> {
                    String value = input.getText().toString().trim();
                    ElectricDingTalkLink.Parsed parsed = ElectricDingTalkLink.parse(value);
                    if (!parsed.ok()) {
                        new android.app.AlertDialog.Builder(this)
                                .setTitle("链接不可用")
                                .setMessage(parsed.error)
                                .setPositiveButton("重试", (dd, ww) -> showLinkDialog())
                                .setNegativeButton("取消", null)
                                .show();
                        return;
                    }
                    session.saveDingCorpId(parsed.corpId);
                    setStatus("已绑定，下次可一键打开");
                    render();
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
