package cn.ztu.campus.ui;

import android.Manifest;
import android.app.AlertDialog;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import cn.ztu.campus.MainActivity;
import cn.ztu.campus.data.ExamSpeech;
import cn.ztu.campus.data.LocalStore;
import cn.ztu.campus.data.Models;
import cn.ztu.campus.data.Repository;
import cn.ztu.campus.data.Times;
import cn.ztu.campus.data.VoiceSpeech;
import cn.ztu.campus.reminder.ExamSpeaker;
import cn.ztu.campus.reminder.ReminderHelper;

/**
 * 考试安排：倒计时卡片、地点座位信息与本地系统提醒。
 *
 * 考试只能来自学校接口同步（Repository.getExams），没有数据时显示空状态并引导登录，
 * 不会出现任何虚构的考试安排。
 */
public class ExamPage implements Page {
    public static final int REQUEST_NOTIFICATIONS = 4102;
    private final MainActivity activity;
    private final Repository repository;
    private final LocalStore store;
    private FrameLayout root;
    private RefreshLayout refresh;
    private ScrollView contentScroll;
    private Models.Exam pendingExam;
    /** 状态自动翻转定时器：开考/结束/跨午夜到点自动重绘，不用等教务同步。 */
    private final Handler tickHandler = new Handler(Looper.getMainLooper());
    private Runnable tickRunnable;

    public ExamPage(MainActivity activity, Repository repository) {
        this.activity = activity;
        this.repository = repository;
        this.store = new LocalStore(activity);
    }

    @Override
    public View view() {
        if (root == null) root = new FrameLayout(activity);
        return root;
    }

    @Override
    public void onShow() {
        final int scrollY = contentScroll == null ? 0 : contentScroll.getScrollY();
        root.removeAllViews();
        refresh = new RefreshLayout(activity);
        refresh.setContent(build());
        refresh.setOnRefresh(() -> activity.forceSync(() -> {
            if (refresh != null) refresh.finishRefresh();
        }));
        root.addView(refresh, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        if (contentScroll != null) contentScroll.post(() -> contentScroll.scrollTo(0, scrollY));
    }

    private View build() {
        LinearLayout main = Ui.linear(activity, true);
        List<Models.Exam> exams = repository.getExams();

        LinearLayout toolbar = Ui.linear(activity, false);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setPadding(Ui.dp(activity, 18), Ui.dp(activity, 14), Ui.dp(activity, 18), Ui.dp(activity, 8));
        LinearLayout titles = Ui.linear(activity, true);
        titles.addView(Ui.title(activity, "考试安排"));
        titles.addView(Ui.caption(activity, semesterCaption()));
        toolbar.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        toolbar.addView(Ui.pill(activity, exams.isEmpty() ? "暂无" : exams.size() + " 场",
                Ui.withAlpha(Ui.PRIMARY, 22), Ui.PRIMARY));
        main.addView(toolbar);

        ScrollView scroll = new ScrollView(activity);
        contentScroll = scroll;
        LinearLayout list = Ui.linear(activity, true);
        list.setPadding(Ui.dp(activity, 16), 0, Ui.dp(activity, 16), Ui.dp(activity, 20));
        scroll.addView(list);

        if (exams.isEmpty()) {
            list.addView(emptyState());
        } else {
            long now = System.currentTimeMillis();
            Models.Exam next = null;
            for (Models.Exam exam : exams) {
                if (Times.examState(exam.timeMillis, exam.endMillis, now) != Times.EXAM_ENDED) {
                    next = exam;
                    break;
                }
            }
            if (next != null) list.addView(nextExam(next));
            list.addView(reminderPanel(exams));
            list.addView(Ui.section(activity, "全部考试"));
            for (Models.Exam exam : exams) {
                list.addView(examCard(exam));
                list.addView(Ui.space(activity, 10));
            }
            TextView note = Ui.caption(activity, "提醒由系统闹钟在本机触发，App 不需要后台常驻；"
                    + "系统省电策略仍可能让它晚几分钟。");
            note.setGravity(Gravity.CENTER);
            note.setPadding(0, Ui.dp(activity, 10), 0, 0);
            list.addView(note);
        }
        scheduleStatusTick(exams);
        main.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        return main;
    }

    /**
     * 挂一个一次性定时器：在最近的开考/结束/跨午夜时刻自动重绘本页，
     * 「N 天后」「考试中」「已结束」全部按本机时钟即时翻转，与教务是否同步无关。
     * 页面不可见时不做事（下次 onShow 会重算），避免后台白白刷新。
     */
    private void scheduleStatusTick(List<Models.Exam> exams) {
        if (tickRunnable != null) tickHandler.removeCallbacks(tickRunnable);
        long now = System.currentTimeMillis();
        long[] starts = new long[exams.size()];
        long[] ends = new long[exams.size()];
        for (int i = 0; i < exams.size(); i++) {
            starts[i] = exams.get(i).timeMillis;
            ends[i] = exams.get(i).endMillis;
        }
        long flip = Times.nextStatusFlip(now, starts, ends);
        if (flip <= 0) return;
        tickRunnable = () -> {
            if (root != null && root.isShown()) onShow();
        };
        tickHandler.postDelayed(tickRunnable, flip - now + 1000);
    }

    /**
     * 提醒设置面板：显示当前提前量和下一次会响的时间，可随时改提前量。
     * 没有权限/精确闹钟被系统关闭时，在这里给出可点的修复入口。
     */
    private View reminderPanel(List<Models.Exam> exams) {
        LinearLayout card = Ui.card(activity);
        int lead = ReminderHelper.leadHours(activity);
        long nextTrigger = ReminderHelper.nextTrigger(activity, exams);

        LinearLayout row = Ui.linear(activity, false);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout info = Ui.linear(activity, true);
        info.addView(Ui.bold(activity, "提醒提前量", 14, Ui.TEXT));
        info.addView(Ui.caption(activity, leadCaption(lead)
                + (nextTrigger > 0
                ? " · 下次 " + new SimpleDateFormat("M月d日 HH:mm", Locale.CHINA).format(new Date(nextTrigger))
                : " · 还没有开启任何提醒")));
        row.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView change = Ui.outlineButton(activity, "修改");
        change.setOnClickListener(v -> chooseLead());
        row.addView(change);
        card.addView(row);

        // 语音播报开关：开启后，闹钟触发时除了弹通知，还会用系统语音引擎读一遍。
        LinearLayout voiceRow = Ui.linear(activity, false);
        voiceRow.setGravity(Gravity.CENTER_VERTICAL);
        voiceRow.setPadding(0, Ui.dp(activity, 10), 0, 0);
        LinearLayout voiceInfo = Ui.linear(activity, true);
        voiceInfo.addView(Ui.bold(activity, "语音播报", 14, Ui.TEXT));
        voiceInfo.addView(Ui.caption(activity, "提醒触发时用手机自带语音引擎读出考试信息"));
        voiceRow.addView(voiceInfo, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        // 试听：马上念一遍。有即将到来的考试就念最近一场（与真实提醒同一条
        // 文案与发声路径），没有就念测试说明，不虚构考试安排。
        // 1.9.64：试听从独立一行收进语音播报行内，消掉卡片下半段的大片留白。
        TextView testVoice = Ui.outlineButton(activity, "试听");
        testVoice.setContentDescription("试听播报");
        LinearLayout.LayoutParams testLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        testLp.rightMargin = Ui.dp(activity, 8);
        voiceRow.addView(testVoice, testLp);
        testVoice.setOnClickListener(v -> {
            long now = System.currentTimeMillis();
            Models.Exam upcoming = null;
            for (Models.Exam exam : exams) {
                if (Times.examState(exam.timeMillis, exam.endMillis, now) == Times.EXAM_UPCOMING) {
                    upcoming = exam;
                    break;
                }
            }
            String text = upcoming == null
                    ? ExamSpeech.testSpeech()
                    : ExamSpeech.buildSpeech(upcoming.course, Times.formatExamTime(upcoming.timeMillis),
                            upcoming.room, ReminderHelper.leadHours(activity));
            java.util.List<String> clips = upcoming == null
                    ? VoiceSpeech.testClips()
                    : VoiceSpeech.buildClips(upcoming.course, upcoming.timeMillis,
                            upcoming.room, ReminderHelper.leadHours(activity));
            ExamSpeaker.speak(activity, text, clips);
            GlassToast.show(activity, "正在播报…");
        });
        GlassSwitch voiceToggle = new GlassSwitch(activity);
        voiceToggle.setContentDescription("语音播报");
        voiceToggle.setChecked(ReminderHelper.voiceEnabled(activity));
        voiceToggle.setOnCheckedChangeListener((button, checked) -> {
            ReminderHelper.setVoiceEnabled(activity, checked);
            GlassToast.show(activity, checked ? "已开启语音播报" : "已关闭语音播报");
        });
        voiceRow.addView(voiceToggle);
        card.addView(voiceRow);

        if (!ReminderHelper.canExact(activity)) {
            card.addView(Ui.space(activity, 10));
            TextView tip = Ui.text(activity, "系统未允许「闹钟和提醒」精确调度，提醒可能延后几分钟。", 12, Ui.ACCENT);
            card.addView(tip);
            TextView fix = Ui.outlineButton(activity, "去系统设置允许");
            fix.setOnClickListener(v -> {
                if (!ReminderHelper.openExactAlarmSettings(activity)) {
                    Toast.makeText(activity, "该系统版本没有此设置项", Toast.LENGTH_SHORT).show();
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, Ui.dp(activity, 8), 0, 0);
            card.addView(fix, lp);
        }
        return card;
    }

    private String leadCaption(int hours) {
        if (hours == 24) return "考前一天";
        if (hours == 48) return "考前两天";
        if (hours % 24 == 0) return "考前 " + (hours / 24) + " 天";
        return "考前 " + hours + " 小时";
    }

    /** 提前量选择：改完立刻按新值重排所有已开启的提醒。 */
    private void chooseLead() {
        final int[] choices = ReminderHelper.LEAD_CHOICES;
        String[] labels = new String[choices.length];
        int current = ReminderHelper.leadHours(activity);
        int checked = 0;
        for (int i = 0; i < choices.length; i++) {
            labels[i] = leadCaption(choices[i]);
            if (choices[i] == current) checked = i;
        }
        new AlertDialog.Builder(activity)
                .setTitle("考试提醒提前量")
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    ReminderHelper.setLeadHours(activity, choices[which]);
                    int count = ReminderHelper.rescheduleAll(activity, repository.getExams());
                    dialog.dismiss();
                    Toast.makeText(activity, count == 0
                                    ? "已改为" + leadCaption(choices[which]) + "提醒（当前没有待提醒的考试）"
                                    : "已改为" + leadCaption(choices[which]) + "提醒，重排 " + count + " 场",
                            Toast.LENGTH_SHORT).show();
                    onShow();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    /** 顶部学期说明：用真实学期，没有就直说尚未同步。 */
    private String semesterCaption() {
        String key = repository.currentSemesterKey();
        if (key == null || key.isEmpty()) return "尚未同步学期信息";
        return repository.semesterLabel(key);
    }

    private View emptyState() {
        // 考试只来自教务：当前登录态看 Cookie（会随重启失效），历史登录看「身份是否来自教务」。
        // 别用 Identity.isReal —— 移动平台登录后它同样为 true，会把「没登录过教务」说成
        // 「上次登录已过期」（1.9.15 修）。
        boolean loggedIn = cn.ztu.campus.net.JwxtClient.hasSession();
        String identitySource = cn.ztu.campus.data.Identity.of(activity).source;
        boolean everJwxt = cn.ztu.campus.data.JwxtLoginPolicy.everLoggedIn(loggedIn, identitySource);
        LinearLayout card = Ui.card(activity);
        TextView title = Ui.bold(activity, "暂无考试安排", 16, Ui.TEXT);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, Ui.dp(activity, 8), 0, Ui.dp(activity, 4));
        card.addView(title);
        TextView desc = Ui.text(activity, loggedIn
                ? "教务已登录，但学校接口暂未返回考试安排（通常考前几周才会公布）。"
                : (everJwxt
                ? "上次登录已过期，重新登录后会从教务拉取考试安排。"
                : "考试数据来自学校教务系统，需要用统一身份认证登录后才会显示。"), 13, Ui.MUTED);
        desc.setGravity(Gravity.CENTER);
        desc.setPadding(0, 0, 0, Ui.dp(activity, 12));
        card.addView(desc);
        TextView login = Ui.button(activity, loggedIn ? "重新从教务同步" : "登录统一身份认证");
        login.setOnClickListener(v -> {
            if (loggedIn) {
                syncNow();
            } else {
                activity.startActivity(new android.content.Intent(activity, CasLoginActivity.class));
            }
        });
        card.addView(login);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, Ui.dp(activity, 12), 0, 0);
        TextView other = Ui.outlineButton(activity, "去「我的」同步数据");
        other.setOnClickListener(v -> activity.switchTab(4));
        card.addView(other, lp);
        return card;
    }

    /** 手动同步考试（走教务）；没有网络权限等问题时给出提示。 */
    private void syncNow() {
        Toast.makeText(activity, "正在从教务同步…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            final cn.ztu.campus.net.JwxtClient.Result result =
                    cn.ztu.campus.net.JwxtClient.syncAll(activity);
            activity.runOnUiThread(() -> {
                Toast.makeText(activity, result.message, Toast.LENGTH_LONG).show();
                onShow();
            });
        }, "exam-sync").start();
    }

    private View nextExam(Models.Exam exam) {
        LinearLayout card = Ui.linear(activity, true);
        card.setPadding(Ui.dp(activity, 20), Ui.dp(activity, 20), Ui.dp(activity, 20), Ui.dp(activity, 20));
        card.setBackground(Ui.brandBackground(activity, 20));
        long now = System.currentTimeMillis();
        int state = Times.examState(exam.timeMillis, exam.endMillis, now);
        LinearLayout row = Ui.linear(activity, false);
        row.setGravity(Gravity.CENTER_VERTICAL);
        if (state == Times.EXAM_ONGOING) {
            card.addView(Ui.text(activity, "正在进行", 13, Ui.withAlpha(Ui.WHITE, 200)));
            row.addView(Ui.bold(activity, "考试中", 40, Ui.WHITE));
            // 配重：把右侧课程胶囊推到行尾，与其它分支对齐。
            row.addView(new View(activity), new LinearLayout.LayoutParams(0, 1, 1));
        } else {
            card.addView(Ui.text(activity, "距离下一场考试", 13, Ui.withAlpha(Ui.WHITE, 200)));
            int days = Times.examCountdownDays(exam.timeMillis, now);
            if (days <= 0) {
                row.addView(Ui.bold(activity, "今天", 40, Ui.WHITE));
                TextView when = Ui.text(activity, " " + Times.format(exam.timeMillis, "HH:mm") + " 开考",
                        16, Ui.WHITE);
                when.setPadding(Ui.dp(activity, 8), Ui.dp(activity, 14), 0, 0);
                row.addView(when, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            } else {
                row.addView(Ui.bold(activity, String.valueOf(days), 46, Ui.WHITE));
                TextView unit = Ui.text(activity, " 天", 18, Ui.WHITE);
                unit.setPadding(Ui.dp(activity, 6), Ui.dp(activity, 18), 0, 0);
                row.addView(unit, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            }
        }
        row.addView(Ui.pill(activity, exam.course, Ui.withAlpha(Ui.WHITE, 35), Ui.WHITE));
        card.addView(row);
        String place = (exam.room == null || exam.room.trim().isEmpty()) ? "地点待定" : exam.room;
        String line = Times.formatExamTime(exam.timeMillis) + " · " + place;
        if (state == Times.EXAM_ONGOING) {
            line = Times.formatExamTime(exam.timeMillis) + " 开考 · 预计 "
                    + Times.format(Times.examEndMillis(exam.timeMillis, exam.endMillis), "HH:mm") + " 结束 · " + place;
        }
        card.addView(Ui.text(activity, line, 13, Ui.withAlpha(Ui.WHITE, 215)));
        return card;
    }

    private View examCard(Models.Exam exam) {
        LinearLayout card = Ui.card(activity);
        LinearLayout top = Ui.linear(activity, false);
        top.setGravity(Gravity.CENTER_VERTICAL);
        // 状态先算出来：已结束的考试整卡降级（灰日期块 + 降不透明度），
        // 不再用彩色日期块抢占视觉重心——参考主流课表「已结课灰色弱化」的共识。
        long now = System.currentTimeMillis();
        int state = Times.examState(exam.timeMillis, exam.endMillis, now);
        boolean ended = state == Times.EXAM_ENDED;
        int dateBg = ended ? Ui.withAlpha(Ui.MUTED, 26) : Ui.courseBg(exam.id.hashCode());
        int dateFg = ended ? Ui.MUTED : Ui.courseFg(exam.id.hashCode());
        LinearLayout dateBox = Ui.linear(activity, true);
        dateBox.setGravity(Gravity.CENTER);
        dateBox.setBackground(Ui.round(activity, dateBg, 12));
        Date date = new Date(exam.timeMillis);
        dateBox.addView(Ui.bold(activity, new SimpleDateFormat("dd", Locale.CHINA).format(date), 22,
                dateFg));
        dateBox.addView(Ui.text(activity, new SimpleDateFormat("M月", Locale.CHINA).format(date), 11,
                dateFg));
        top.addView(dateBox, new LinearLayout.LayoutParams(Ui.dp(activity, 58), Ui.dp(activity, 62)));
        LinearLayout info = Ui.linear(activity, true);
        info.setPadding(Ui.dp(activity, 12), 0, Ui.dp(activity, 8), 0);
        info.addView(Ui.bold(activity, exam.course, 16, Ui.TEXT));
        info.addView(Ui.caption(activity, exam.type));
        top.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        String badgeText;
        int badgeColor;
        if (state == Times.EXAM_ENDED) {
            badgeText = "已结束";
            badgeColor = Ui.MUTED;
        } else if (state == Times.EXAM_ONGOING) {
            badgeText = "考试中";
            badgeColor = Ui.RED;
        } else {
            int days = Times.examCountdownDays(exam.timeMillis, now);
            badgeText = days <= 0 ? "今天" : days + "天后";
            badgeColor = days <= 7 ? Ui.RED : Ui.PRIMARY;
        }
        top.addView(Ui.pill(activity, badgeText, Ui.withAlpha(badgeColor, 22), badgeColor));
        card.addView(top);
        card.addView(Ui.space(activity, 12));

        StringBuilder detail = new StringBuilder();
        detail.append("时间  ").append(Times.formatExamTime(exam.timeMillis));
        if (exam.room != null && !exam.room.trim().isEmpty()) detail.append("\n地点  ").append(exam.room);
        if (exam.seat != null && !exam.seat.trim().isEmpty()) detail.append(" · 座位 ").append(exam.seat);
        if (exam.note != null && !exam.note.trim().isEmpty()) detail.append("\n提示  ").append(exam.note);
        card.addView(Ui.text(activity, detail.toString(), 13, Ui.MUTED));
        card.addView(Ui.space(activity, 12));

        Set<String> reminders = store.getReminders();
        boolean enabled = reminders.contains(exam.id);
        int lead = ReminderHelper.leadHours(activity);
        TextView remind = enabled
                ? Ui.button(activity, "✓ 已设置" + leadCaption(lead) + "提醒")
                : Ui.outlineButton(activity, "＋ " + leadCaption(lead) + "提醒我");
        remind.setOnClickListener(v -> toggleReminder(exam));
        // 开考之后再设提醒没有意义：进行中与已结束都禁用。
        if (state != Times.EXAM_UPCOMING) {
            remind.setEnabled(false);
            remind.setAlpha(0.5f);
        }
        card.addView(remind);
        // 已结束的考试整卡降级：提醒按钮在 0.5 基础上再降，一眼区分「归档」与「待考」。
        if (ended) card.setAlpha(0.62f);
        return card;
    }

    private void toggleReminder(Models.Exam exam) {
        boolean enabled = store.getReminders().contains(exam.id);
        if (enabled) {
            ReminderHelper.cancel(activity, exam);
            store.setReminder(exam.id, false);
            Toast.makeText(activity, "已取消考试提醒", Toast.LENGTH_SHORT).show();
            onShow();
            return;
        }
        if (Build.VERSION.SDK_INT >= 33
                && activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            pendingExam = exam;
            store.putString("pending_exam_id", exam.id);
            activity.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQUEST_NOTIFICATIONS);
            return;
        }
        enableReminder(exam);
    }

    private void enableReminder(Models.Exam exam) {
        // B-8：schedule() 在 1.8.3 去重后，若已弹过/考试已结束会返回 false，不再排闹钟。
        // 文案必须跟这个返回值走，不能再只看「触发点是否已过」就说「提醒已立即触发」。
        boolean armed = ReminderHelper.schedule(activity, exam);
        store.setReminder(exam.id, true);
        store.putString("pending_exam_id", "");
        pendingExam = null;
        long trigger = ReminderHelper.triggerTimeFor(activity, exam);
        String when;
        if (!armed) {
            when = "该提醒已触发过或考试已结束，不会重复提醒";
        } else if (trigger <= System.currentTimeMillis()) {
            when = "考试即将开始，提醒将在几秒后触发";
        } else {
            when = new SimpleDateFormat("M月d日 HH:mm", Locale.CHINA).format(new Date(trigger)) + " 提醒你";
        }
        Toast.makeText(activity, when, Toast.LENGTH_LONG).show();
        onShow();
    }

    public void onNotificationPermissionResult(boolean granted) {
        if (pendingExam == null) {
            String pendingId = store.getString("pending_exam_id", "");
            for (Models.Exam exam : repository.getExams()) {
                if (exam.id.equals(pendingId)) { pendingExam = exam; break; }
            }
        }
        if (pendingExam == null) return;
        if (granted) enableReminder(pendingExam);
        else {
            Toast.makeText(activity, "未开启通知权限，可在系统设置中重新开启", Toast.LENGTH_LONG).show();
            pendingExam = null;
            store.putString("pending_exam_id", "");
        }
    }
}
