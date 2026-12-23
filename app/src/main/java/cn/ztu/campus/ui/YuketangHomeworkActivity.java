package cn.ztu.campus.ui;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import cn.ztu.campus.reminder.HomeworkReminderHelper;
import cn.ztu.campus.yuketang.YuketangHomework;
import cn.ztu.campus.yuketang.YuketangHomeworkClient;
import cn.ztu.campus.yuketang.YuketangSession;

/**
 * 雨课堂作业列表：盯截止时间，临近截止用系统通知提醒（前 24h / 前 3h 各一次）。
 *
 * <p>数据来自雨课堂只读接口（课程列表 + 学习日志），不伪造：
 * 会话失效、接口失败都如实显示，拿不到的作业不会出现。
 *
 * <p>未登录或会话失效时，本页内嵌雨课堂登录（{@link YuketangLoginHelper}，
 * 扫码 / 验证码 / 密码三种方式），登录成功自动同步作业；
 * 隐藏的签到功能（雨课堂页）不受影响，也不从本页暴露入口。
 */
public final class YuketangHomeworkActivity extends Activity {

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private LinearLayout content;
    private TextView statusText;
    private boolean busy;
    private YuketangLoginHelper loginHelper;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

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

        body.addView(Ui.topBar(this, "雨课堂作业", this::finish));
        TextView subtitle = Ui.caption(this, "截止前 24 小时与 3 小时各提醒一次（系统通知）");
        subtitle.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 12));
        body.addView(subtitle);

        statusText = Ui.caption(this, "");
        statusText.setPadding(0, 0, 0, Ui.dp(this, 10));
        body.addView(statusText);

        TextView refresh = Ui.button(this, "刷新作业列表");
        refresh.setOnClickListener(v -> sync(true));
        LinearLayout.LayoutParams refreshLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        refreshLp.bottomMargin = Ui.dp(this, 10);
        body.addView(refresh, refreshLp);

        content = Ui.linear(this, true);
        body.addView(content);

        loginHelper = new YuketangLoginHelper(this, new YuketangLoginHelper.Callback() {
            @Override
            public void onStatus(String text) {
                setStatus(text);
            }

            @Override
            public void onLoginSuccess() {
                setStatus("登录成功");
                renderCached();
                sync(true);
            }
        });

        renderCached();
        sync(false);
    }

    @Override
    protected void onDestroy() {
        loginHelper.destroy();
        worker.shutdownNow();
        super.onDestroy();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode,
                                    android.content.Intent data) {
        if (loginHelper != null
                && loginHelper.onActivityResult(requestCode, resultCode, data)) return;
        super.onActivityResult(requestCode, resultCode, data);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        if (loginHelper != null
                && loginHelper.onRequestPermissionsResult(requestCode, grantResults)) return;
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
    }

    /** 先展示缓存，避免白屏；再决定是否联网刷新。 */
    private void renderCached() {
        List<YuketangHomework> cached = YuketangHomeworkClient.cached(this);
        long syncAt = YuketangHomeworkClient.lastSyncAt(this);
        if (!cached.isEmpty()) {
            renderList(cached);
            if (syncAt > 0L) {
                setStatus("上次更新 " + new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(new Date(syncAt)));
            }
        } else if (!new YuketangSession(this).hasCookie()) {
            renderLogin();
        }
    }

    /** 未登录 / 会话失效：内嵌登录卡片，登录成功自动同步。 */
    private void renderLogin() {
        content.removeAllViews();
        content.addView(loginHelper.loginCard(), cardParams());
    }

    private void sync(boolean manual) {
        if (busy) return;
        busy = true;
        setStatus("正在同步作业…");
        worker.execute(() -> {
            YuketangHomeworkClient.Result result = YuketangHomeworkClient.fetch(this);
            ui.post(() -> {
                busy = false;
                if (!result.ok) {
                    setStatus(result.message);
                    if (result.unauthenticated) {
                        // 未登录/会话失效必须给登录入口，即使有缓存也不能只晾着旧数据。
                        renderLogin();
                    } else if (YuketangHomeworkClient.cached(this).isEmpty()) {
                        renderEmpty("同步失败", result.message);
                    }
                    return;
                }
                setStatus("已同步 " + result.courses + " 门课 · "
                        + new SimpleDateFormat("HH:mm", Locale.CHINA).format(new Date()));
                if (result.items.isEmpty()) {
                    renderEmpty("暂无作业", "各门课程当前都没有作业活动，到了截止前会自动提醒你。");
                } else {
                    renderList(result.items);
                }
                if (manual) {
                    android.widget.Toast.makeText(this, "作业已刷新", android.widget.Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    private void renderEmpty(String title, String detail) {
        content.removeAllViews();
        LinearLayout card = Ui.card(this);
        card.addView(Ui.bold(this, title, 15, Ui.TEXT));
        card.addView(Ui.caption(this, detail));
        content.addView(card, cardParams());
    }

    private void renderList(List<YuketangHomework> items) {
        content.removeAllViews();
        long now = System.currentTimeMillis();
        int pending = 0;
        for (YuketangHomework hw : items) {
            if (!hw.submitted && hw.deadlineMillis > now) pending++;
            content.addView(homeworkCard(hw, now), cardParams());
        }
        if (pending == 0) {
            LinearLayout card = Ui.card(this);
            card.addView(Ui.caption(this, "没有待交的作业。"));
            content.addView(card, 0, cardParams());
        }
    }

    private View homeworkCard(YuketangHomework hw, long now) {
        LinearLayout card = Ui.card(this);
        LinearLayout row = Ui.linear(this, false);
        row.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout info = Ui.linear(this, true);
        info.addView(Ui.bold(this, hw.title, 15, Ui.TEXT));
        StringBuilder meta = new StringBuilder();
        if (!hw.courseName.isEmpty()) meta.append(hw.courseName);
        if (YuketangHomework.KIND_QUIZ.equals(hw.kind)) {
            if (meta.length() > 0) meta.append(" · ");
            meta.append("试卷/测验");
        }
        if (hw.deadlineMillis > 0L) {
            if (meta.length() > 0) meta.append(" · ");
            meta.append(YuketangHomework.formatDeadline(hw.deadlineMillis)).append(" 截止");
        }
        if (meta.length() > 0) info.addView(Ui.caption(this, meta.toString()));
        row.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        // 右侧状态徽标：已交 / 紧急 / 警告 / 安全 / 已截止 / 截止待定
        int urgency = hw.submitted ? -1 : YuketangHomework.urgency(hw.deadlineMillis, now);
        String badgeText;
        int badgeBg;
        int badgeFg = Ui.WHITE;
        if (hw.submitted) {
            badgeText = "已交";
            badgeBg = Ui.withAlpha(Ui.GREEN, 40);
            badgeFg = Ui.GREEN;
        } else if (urgency == YuketangHomework.URGENCY_OVERDUE) {
            badgeText = "已截止";
            badgeBg = Ui.withAlpha(Ui.MUTED, 40);
            badgeFg = Ui.MUTED;
        } else if (urgency == YuketangHomework.URGENCY_CRITICAL) {
            badgeText = YuketangHomework.remainText(hw.deadlineMillis, now);
            badgeBg = Ui.RED;
        } else if (urgency == YuketangHomework.URGENCY_WARNING) {
            badgeText = YuketangHomework.remainText(hw.deadlineMillis, now);
            badgeBg = Ui.ACCENT;
        } else if (urgency == YuketangHomework.URGENCY_NO_DEADLINE) {
            badgeText = "截止待定";
            badgeBg = Ui.withAlpha(Ui.MUTED, 40);
            badgeFg = Ui.MUTED;
        } else {
            badgeText = YuketangHomework.remainText(hw.deadlineMillis, now);
            badgeBg = Ui.withAlpha(Ui.GREEN, 40);
            badgeFg = Ui.GREEN;
        }
        TextView badge = Ui.pill(this, badgeText, badgeBg, badgeFg);
        row.addView(badge);
        card.addView(row);

        if (!hw.submitted && hw.deadlineMillis > now) {
            boolean reminding = HomeworkReminderHelper.enabled(this);
            card.addView(Ui.caption(this, reminding
                    ? "已开启截止提醒（前 24 小时 / 前 3 小时通知）"
                    : "作业提醒已关闭，可到设置里打开"));
        }
        return card;
    }

    private LinearLayout.LayoutParams cardParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(this, 10);
        return lp;
    }

    private void setStatus(String text) {
        statusText.setText(text == null ? "" : text);
    }
}
