package cn.ztu.campus.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.alipay.sdk.app.PayTask;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import cn.ztu.campus.data.HotWaterStore;
import cn.ztu.campus.data.RechargePolicy;
import cn.ztu.campus.net.HotWaterApi;
import cn.ztu.campus.net.HotWaterConfig;

/** 热水账户充值：服务端档位 → 用户确认 → 官方支付宝 SDK → 服务端余额复核。 */
public class HotWaterRechargeActivity extends Activity {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final List<RechargePolicy.RechargePackage> packages = new ArrayList<>();

    private HotWaterConfig config;
    private LinearLayout packageList;
    private TextView balanceText;
    private TextView noticeText;
    private TextView statusText;
    private TextView payButton;
    private TextView refreshButton;
    private long selectedId = -1;
    private boolean loading;
    private boolean busy;
    private boolean refreshing;
    private int generation;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (!cn.ztu.campus.security.RuntimeProtection.gate(this)) return;
        Ui.init(this);
        // 充值页包含账户余额、金额与支付状态，禁止截屏/录屏。
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        config = new HotWaterStore(this).load();

        LinearLayout root = Ui.linear(this, true);
        root.setBackground(Ui.pageBackground());
        ScrollView scroll = new ScrollView(this);
        LinearLayout body = Ui.linear(this, true);
        int pad = Ui.pagePadding(this);
        body.setPadding(pad, Ui.dp(this, 20), pad, Ui.dp(this, 24));
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(root);

        body.addView(Ui.topBar(this, "账户充值", this::finish));
        TextView subtitle = Ui.caption(this, "选择学校下发的充值金额，确认后使用支付宝付款。");
        subtitle.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 16));
        body.addView(subtitle);

        LinearLayout account = Ui.card(this);
        account.addView(Ui.caption(this, "当前余额"));
        balanceText = Ui.bold(this, "¥ —", 32, Ui.TEXT);
        account.addView(balanceText);
        noticeText = Ui.caption(this, "");
        noticeText.setPadding(0, Ui.dp(this, 8), 0, 0);
        account.addView(noticeText);
        body.addView(account);

        body.addView(Ui.section(this, "选择金额"));
        packageList = Ui.linear(this, true);
        body.addView(packageList);

        statusText = Ui.text(this, "", 13, Ui.MUTED);
        statusText.setPadding(0, Ui.dp(this, 16), 0, Ui.dp(this, 10));
        body.addView(statusText);

        payButton = Ui.button(this, "正在读取充值金额…");
        payButton.setTextColor(Ui.PRIMARY);
        payButton.setMinHeight(Ui.dp(this, 56));
        payButton.setBackground(Ui.round(this, Ui.SURFACE, 24, Ui.BORDER, 1));
        payButton.setOnClickListener(v -> onPrimaryAction());
        body.addView(payButton);
        body.addView(Ui.space(this, 10));
        refreshButton = Ui.outlineButton(this, "刷新余额");
        refreshButton.setOnClickListener(v -> refreshBalance());
        body.addView(refreshButton);

        TextView safety = Ui.caption(this,
                "付款后自动查询余额。支付结果未知时，请先查看支付宝账单，不要重复充值。");
        safety.setPadding(0, Ui.dp(this, 16), 0, 0);
        body.addView(safety);

        if (!config.isLoggedIn()) {
            statusText.setText("登录已失效或尚未登录，请返回热水页重新登录。");
            updateControls();
        } else {
            load();
        }
    }

    private void load() {
        if (!config.isLoggedIn() || busy || loading) return;
        loading = true;
        packages.clear();
        selectedId = -1;
        statusText.setText("正在读取支付方式与充值金额…");
        renderPackages();
        updateControls();
        final int request = ++generation;
        worker.execute(() -> {
            try {
                JSONObject optionsJson = HotWaterApi.rechargeOptions(config);
                RechargePolicy.Options options = RechargePolicy.options(optionsJson);
                if (!options.alipayEnabled) {
                    throw new IllegalArgumentException("本校暂未开通支付宝充值");
                }
                List<RechargePolicy.RechargePackage> loaded =
                        RechargePolicy.packages(HotWaterApi.rechargePackages(config));
                double balance = HotWaterApi.balance(config);
                ui.post(() -> {
                    if (request != generation || isFinishing()) return;
                    loading = false;
                    packages.addAll(loaded);
                    if (!packages.isEmpty()) selectedId = packages.get(0).id;
                    showBalance(balance);
                    showNotice(options.notice);
                    statusText.setText(packages.isEmpty()
                            ? "暂时没有可选充值金额，请稍后重试" : "请选择充值金额");
                    renderPackages();
                    updateControls();
                });
            } catch (Exception error) {
                ui.post(() -> {
                    if (request != generation || isFinishing()) return;
                    loading = false;
                    statusText.setText(safeMessage(error, "无法读取充值信息，请检查网络后重试"));
                    renderPackages();
                    updateControls();
                });
            }
        });
    }

    private void renderPackages() {
        packageList.removeAllViews();
        LinearLayout row = null;
        for (int i = 0; i < packages.size(); i++) {
            if (i % 3 == 0) {
                row = Ui.linear(this, false);
                row.setGravity(Gravity.CENTER);
                packageList.addView(row, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }
            RechargePolicy.RechargePackage item = packages.get(i);
            TextView option = packageOption(item);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            if (i % 3 != 0) params.setMargins(Ui.dp(this, 8), 0, 0, 0);
            if (i >= 3) params.topMargin = Ui.dp(this, 8);
            row.addView(option, params);
        }
        if (row != null) {
            int remainder = packages.size() % 3;
            if (remainder != 0) {
                for (int i = remainder; i < 3; i++) {
                    View spacer = new View(this);
                    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, 1, 1);
                    params.setMargins(Ui.dp(this, 8), 0, 0, 0);
                    row.addView(spacer, params);
                }
            }
        }
    }

    private TextView packageOption(RechargePolicy.RechargePackage item) {
        boolean selected = item.id == selectedId;
        String text = "¥" + item.amount;
        if (item.bonus != null) text += "\n赠 ¥" + item.bonus;
        TextView option = Ui.bold(this, text, 19, selected ? Ui.PRIMARY : Ui.TEXT);
        option.setGravity(Gravity.CENTER);
        option.setMinHeight(Ui.dp(this, 72));
        option.setPadding(Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10));
        option.setContentDescription("充值 " + item.amount + " 元"
                + (item.bonus == null ? "" : "，赠送 " + item.bonus + " 元"));
        option.setBackground(Ui.round(this,
                selected ? Ui.withAlpha(Ui.PRIMARY, 28) : Ui.SURFACE,
                14, selected ? Ui.PRIMARY : Ui.BORDER, 1));
        option.setOnClickListener(v -> {
            if (busy || loading) return;
            selectedId = item.id;
            renderPackages();
            updateControls();
        });
        Ui.selectable(option);
        return option;
    }

    private void onPrimaryAction() {
        if (!config.isLoggedIn()) {
            finish();
            return;
        }
        RechargePolicy.RechargePackage selected = selectedPackage();
        if (selected == null) {
            if (!loading && !busy) load();
            return;
        }
        if (busy || loading) return;
        new AlertDialog.Builder(this)
                .setTitle("确认充值 ¥" + selected.amount + "？")
                .setMessage("将创建热水账户充值订单并打开支付宝。\n\n实际支付金额以支付宝页面为准，"
                        + (selected.bonus == null ? "本档位无赠送金额。" : "本档位赠送 ¥" + selected.bonus + "。"))
                .setNegativeButton("取消", null)
                .setPositiveButton("确认并打开支付宝", (dialog, which) -> startPayment(selected))
                .show();
    }

    private void startPayment(RechargePolicy.RechargePackage selected) {
        if (busy || selected.id != selectedId) return;
        if (!cn.ztu.campus.security.RuntimeProtection.gate(this)) return;
        busy = true;
        statusText.setText("正在创建充值订单…");
        updateControls();
        final int request = ++generation;
        worker.execute(() -> {
            final String orderInfo;
            try {
                JSONObject response = HotWaterApi.createRecharge(config, selected.amount);
                orderInfo = RechargePolicy.orderInfo(response);
            } catch (Exception error) {
                ui.post(() -> {
                    if (request != generation || isFinishing()) return;
                    busy = false;
                    statusText.setText(safeMessage(error, "未能获取支付订单，请检查网络后重试"));
                    updateControls();
                });
                return;
            }

            ui.post(() -> {
                if (request == generation && !isFinishing()) statusText.setText("正在打开支付宝…");
            });
            String resultCode = null;
            try {
                // 订单串只使用一次且不写日志；SDK 调用期间禁止重复提交。
                Map<String, String> result = new PayTask(this).payV2(orderInfo, true);
                if (result != null) resultCode = result.get("resultStatus");
            } catch (Exception ignored) {
                // SDK 异常无法证明未扣款，必须按结果未知处理。
            }
            final String message = RechargePolicy.paymentMessage(resultCode);
            ui.post(() -> {
                if (request != generation || isFinishing()) return;
                busy = false;
                statusText.setText(message);
                setResult(RESULT_OK);
                updateControls();
                refreshBalance();
            });
        });
    }

    private void refreshBalance() {
        if (!config.isLoggedIn() || busy || loading || refreshing) return;
        refreshing = true;
        refreshButton.setEnabled(false);
        refreshButton.setAlpha(0.5f);
        refreshButton.setText("正在刷新余额…");
        worker.execute(() -> {
            double balance = HotWaterApi.balance(config);
            ui.post(() -> {
                if (isFinishing()) return;
                refreshing = false;
                showBalance(balance);
                if (balance < 0) statusText.setText("余额暂未更新，请稍后刷新或查看支付宝账单");
                refreshButton.setEnabled(true);
                refreshButton.setAlpha(1f);
                refreshButton.setText("刷新余额");
            });
        });
    }

    private RechargePolicy.RechargePackage selectedPackage() {
        for (RechargePolicy.RechargePackage item : packages) {
            if (item.id == selectedId) return item;
        }
        return null;
    }

    private void showBalance(double balance) {
        balanceText.setText(balance >= 0
                ? String.format(Locale.CHINA, "¥ %.2f", balance) : "¥ —");
    }

    private void showNotice(String notice) {
        noticeText.setText(notice == null ? "" : notice);
        noticeText.setVisibility(notice == null || notice.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void updateControls() {
        RechargePolicy.RechargePackage selected = selectedPackage();
        payButton.setEnabled(!loading && !busy);
        payButton.setAlpha(loading || busy ? 0.55f : 1f);
        if (!config.isLoggedIn()) {
            payButton.setText("返回热水页登录");
        } else if (loading) {
            payButton.setText("正在读取充值金额…");
        } else if (busy) {
            payButton.setText("正在等待支付结果…");
        } else if (selected != null) {
            payButton.setText("支付宝充值 ¥" + selected.amount);
        } else {
            payButton.setText("重新加载");
        }
        refreshButton.setEnabled(config.isLoggedIn() && !busy && !loading && !refreshing);
        refreshButton.setAlpha(refreshButton.isEnabled() ? 1f : 0.5f);
    }

    private static String safeMessage(Exception error, String fallback) {
        if (error instanceof IllegalArgumentException) {
            String message = error.getMessage();
            if (message != null && !message.trim().isEmpty()) return message.trim();
        }
        return fallback;
    }

    @Override
    public void onBackPressed() {
        if (busy) {
            Toast.makeText(this, "请等待支付宝返回结果，避免重复充值", Toast.LENGTH_SHORT).show();
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        generation++;
        worker.shutdownNow();
        super.onDestroy();
    }
}
