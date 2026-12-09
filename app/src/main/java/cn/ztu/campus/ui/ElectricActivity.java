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
import cn.ztu.campus.electric.ElectricProtocol;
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
            return;
        }
        content.addView(accountCard(), cardParams());
        content.addView(roomCard(), cardParams());
        content.addView(balanceCard(), cardParams());
        loadBalance();
        loadRecords();
    }

    /** 未授权：说明 token 从哪来，给粘贴入口。 */
    private void renderNeedAuth() {
        LinearLayout card = Ui.card(this);
        card.addView(Ui.bold(this, "需要先授权钉钉", 16, Ui.TEXT));
        card.addView(Ui.caption(this,
                "电费接口用钉钉免登身份，只能在钉钉里登录。"
                        + "官方页面没有开放接口回调，所以需要你手动取一次凭证。"));

        // 分步指引：写清「在哪取、怎么取」，而不是只说「在本地存储里」
        LinearLayout steps = Ui.linear(this, true);
        steps.setPadding(0, Ui.dp(this, 10), 0, 0);
        addStep(steps, 1, "点下方按钮，在钉钉里打开官方电费页并完成登录");
        addStep(steps, 2, "在钉钉里点右上角「···」→「在浏览器打开」");
        addStep(steps, 3, "在浏览器地址栏输入下面这行并回车，页面会显示一串字符");
        card.addView(steps);

        TextView snippet = Ui.text(this,
                "javascript:alert(localStorage.getItem('token'))", 13, Ui.PRIMARY);
        snippet.setTextIsSelectable(true);
        snippet.setBackground(Ui.round(this, Ui.withAlpha(Ui.PRIMARY, Ui.isDark() ? 38 : 16), 8));
        snippet.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
        snippet.setContentDescription("长按复制这行脚本");
        snippet.setOnClickListener(v -> copySnippet(snippet.getText().toString()));
        LinearLayout.LayoutParams snippetLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        snippetLp.topMargin = Ui.dp(this, 8);
        card.addView(snippet, snippetLp);
        card.addView(Ui.caption(this, "点这段脚本可复制。弹出框里的内容就是凭证。"));

        addStepTo(card, 4, "回到昭院通，点「我已有凭证」粘贴");

        TextView openDingTalk = Ui.button(this, "用钉钉打开电费页");
        openDingTalk.setOnClickListener(v -> openInDingTalk());
        LinearLayout.LayoutParams openLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        openLp.topMargin = Ui.dp(this, 14);
        card.addView(openDingTalk, openLp);

        TextView paste = Ui.outlineButton(this, "我已有凭证，粘贴使用");
        paste.setContentDescription("粘贴从官方页面取得的凭证");
        paste.setOnClickListener(v -> showTokenDialog());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 8);
        card.addView(paste, lp);

        card.addView(Ui.caption(this,
                "凭证等同登录态，有效期约数小时。请不要发给他人，"
                        + "本机用 Keystore 加密保存。"));
        content.addView(card, cardParams());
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

    /** 在卡片末尾追加一步（脚本块之后）。 */
    private void addStepTo(LinearLayout card, int index, String text) {
        LinearLayout holder = Ui.linear(this, true);
        addStep(holder, index, text);
        card.addView(holder);
    }

    private void copySnippet(String text) {
        try {
            android.content.ClipboardManager cm = (android.content.ClipboardManager)
                    getSystemService(android.content.Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(android.content.ClipData.newPlainText("token 脚本", text));
                setStatus("已复制脚本，粘贴到浏览器地址栏");
            }
        } catch (Exception exc) {
            setStatus("复制失败，请长按手动选择");
        }
    }

    /** 通过钉钉容器打开官方页面，使网页能够使用钉钉免登 JSAPI。 */
    private void openInDingTalk() {
        String link = "dingtalk://dingtalkclient/page/link?url="
                + android.net.Uri.encode(ElectricProtocol.CHARGE_PAGE) + "&pc_slide=false";
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(link));
            intent.setPackage("com.alibaba.android.rimet");
            startActivity(intent);
            setStatus("请在钉钉中完成登录，再返回昭院通粘贴凭证");
        } catch (Exception exc) {
            setStatus("未找到钉钉，已改用浏览器打开官方页面");
            openChargePage();
        }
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
