package cn.ztu.campus.reminder;

import android.app.AlarmManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.text.TextUtils;

import java.util.List;

import cn.ztu.campus.data.LocalStore;
import cn.ztu.campus.data.Models;

/** 使用系统 AlarmManager 调度考试提醒，不需要后台常驻服务。 */
public final class ReminderHelper {
    public static final String CHANNEL_ID = "exam_reminders";
    /** 提前量偏好键（小时）；改这里不影响已排的闹钟，重排时按新值算。 */
    public static final String KEY_LEAD_HOURS = "reminder_lead_hours";
    /** 默认提前 24 小时（考前一天）。 */
    public static final int DEFAULT_LEAD_HOURS = 24;
    /** 可选提前量（小时）。 */
    public static final int[] LEAD_CHOICES = {1, 2, 6, 12, 24, 48};
    /** 语音播报开关偏好键；默认开启。 */
    public static final String KEY_VOICE = "reminder_voice";
    /**
     * 「这条提醒已经弹过」的落盘前缀。
     * 没有它的话，schedule() 里「提前量已过 → 5 秒后补弹」这个分支会在每一次
     * 开着 App 启动 / 改提前量 / 开机恢复时重新排一遍，同一场考试反复弹。
     */
    private static final String KEY_FIRED_PREFIX = "reminder_fired_";

    private ReminderHelper() {}

    public static void createChannel(Context context) {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager manager = context.getSystemService(NotificationManager.class);
            if (manager == null) return;
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "考试提醒",
                    NotificationManager.IMPORTANCE_HIGH);
            channel.setDescription("考试前的本地提醒（可设置提前量）");
            channel.enableVibration(true);
            channel.setShowBadge(true);
            // 建过就不覆盖用户改过的设置；createNotificationChannel 对已存在频道是幂等的。
            manager.createNotificationChannel(channel);
        }
    }

    /** 用户设置的提前小时数；没设过返回默认 24。 */
    public static int leadHours(Context context) {
        String raw = new LocalStore(context).getString(KEY_LEAD_HOURS, String.valueOf(DEFAULT_LEAD_HOURS));
        try {
            int hours = Integer.parseInt(raw.trim());
            return hours > 0 && hours <= 24 * 14 ? hours : DEFAULT_LEAD_HOURS;
        } catch (Exception ignored) {
            return DEFAULT_LEAD_HOURS;
        }
    }

    public static void setLeadHours(Context context, int hours) {
        new LocalStore(context).putString(KEY_LEAD_HOURS, String.valueOf(hours));
    }

    /** 是否在弹通知的同时用系统语音引擎播报；默认开启。 */
    public static boolean voiceEnabled(Context context) {
        return new LocalStore(context).getBool(KEY_VOICE, true);
    }

    public static void setVoiceEnabled(Context context, boolean enabled) {
        new LocalStore(context).putBool(KEY_VOICE, enabled);
    }

    /** 该考试按当前提前量应触发的时刻；已过期的返回 0。 */
    public static long triggerTimeFor(Context context, Models.Exam exam) {
        return exam.timeMillis - leadHours(context) * 60L * 60L * 1000L;
    }

    /**
     * 排一次考试提醒。返回值＝这一次是否真的排上了闹钟（false 表示已经弹过、或考试已结束）。
     * 判定不能看 PendingIntent 是否存在：AlarmManager.cancel 之后 getBroadcast(FLAG_NO_CREATE) 照样能拿到对象。
     */
    public static boolean schedule(Context context, Models.Exam exam) {
        createChannel(context);
        AlarmManager alarm = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarm == null) return false;
        long trigger = triggerTimeFor(context, exam);
        long now = System.currentTimeMillis();
        if (trigger <= now) {
            // 提前量已经错过（例如刚设提醒就快考试了）：不排一个「立刻响」的假闹钟，
            // 只有在考试本身还没开始时才允许立即提醒。
            if (exam.timeMillis <= now) return false;
            // 已经补弹过一次就不再排：否则每次打开 App、改提前量、开机恢复都会再弹同一条。
            if (alreadyFired(context, exam)) return false;
            trigger = now + 5000L;
        }
        PendingIntent operation = pending(context, exam, PendingIntent.FLAG_UPDATE_CURRENT);
        if (canExact(context)) {
            if (Build.VERSION.SDK_INT >= 23) {
                alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, operation);
            } else {
                alarm.setExact(AlarmManager.RTC_WAKEUP, trigger, operation);
            }
        } else {
            // 没拿到精确闹钟权限时退回允许空闲的省电闹钟，仍然会响，但系统可能延后几分钟。
            alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, operation);
        }
        return true;
    }

    /** 系统是否允许精确闹钟（Android 12+ 需要用户在系统设置里允许）。 */
    public static boolean canExact(Context context) {
        if (Build.VERSION.SDK_INT < 31) return true;
        AlarmManager alarm = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        return alarm != null && alarm.canScheduleExactAlarms();
    }

    /** 打开系统的「闹钟和提醒」权限页；系统不提供该页面时返回 false。 */
    public static boolean openExactAlarmSettings(Context context) {
        if (Build.VERSION.SDK_INT < 31) return false;
        try {
            Intent intent = new Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM);
            intent.setData(android.net.Uri.parse("package:" + context.getPackageName()));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    public static void cancel(Context context, Models.Exam exam) {
        AlarmManager alarm = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarm == null) return;
        alarm.cancel(pending(context, exam, PendingIntent.FLAG_UPDATE_CURRENT));
    }

    /** 把所有已开启的提醒按当前提前量重排（改提前量、开机、时间变更时调用）。 */
    public static int rescheduleAll(Context context, List<Models.Exam> exams) {
        if (exams == null || exams.isEmpty()) return 0;
        LocalStore store = new LocalStore(context);
        java.util.Set<String> enabled = store.getReminders();
        int count = 0;
        long now = System.currentTimeMillis();
        for (Models.Exam exam : exams) {
            if (!enabled.contains(exam.id)) continue;
            if (exam.timeMillis <= now) continue;
            if (schedule(context, exam)) count++;
        }
        return count;
    }

    /** 下一次会响的提醒时刻（毫秒）；没有未来提醒时返回 0。 */
    public static long nextTrigger(Context context, List<Models.Exam> exams) {
        if (exams == null || exams.isEmpty()) return 0;
        java.util.Set<String> enabled = new LocalStore(context).getReminders();
        long now = System.currentTimeMillis();
        long best = 0;
        for (Models.Exam exam : exams) {
            if (!enabled.contains(exam.id)) continue;
            if (exam.timeMillis <= now) continue;
            long trigger = triggerTimeFor(context, exam);
            if (trigger <= now) trigger = now;
            if (best == 0 || trigger < best) best = trigger;
        }
        return best;
    }

    /**
     * 一条提醒的唯一键：同一场考试 + 同一提前量才算同一条（改过考试时间就是另一条）。
     * 键里保留可读的 examId 前缀，才能按考试整批清（见 clearFiredForId）。
     */
    public static String firedKey(Models.Exam exam, int lead) {
        String id = exam.id == null ? "" : exam.id.replaceAll("[^A-Za-z0-9_]", "");
        return KEY_FIRED_PREFIX + id + "_"
                + cn.ztu.campus.data.StableId.of(id + "|" + exam.timeMillis + "|" + lead);
    }

    /** 这条提醒是否已经弹过（按当前提前量）。 */
    public static boolean alreadyFired(Context context, Models.Exam exam) {
        return new LocalStore(context).getBool(firedKey(exam, leadHours(context)), false);
    }

    /** 广播收到时落盘：考试 id + 开考时刻 + 提前量。 */
    public static void markFired(Context context, String examId, long examAt, int lead) {
        Models.Exam probe = new Models.Exam(examId, "", "", examAt, "", "", "");
        new LocalStore(context).putBool(firedKey(probe, lead), true);
    }

    /** 清掉这场考试的所有「已弹」标记（改提前量、重新开启提醒、自检复用同一时间点时要先清）。 */
    public static int clearFired(Context context, Models.Exam exam) {
        return clearFiredForId(context, exam == null ? null : exam.id);
    }

    /** 按考试 id 清：连同一场考试在不同 examAt / 提前量下的旧标记一起清掉。 */
    public static int clearFiredForId(Context context, String examId) {
        String id = examId == null ? "" : examId.replaceAll("[^A-Za-z0-9_]", "");
        return new LocalStore(context).clearByPrefix(KEY_FIRED_PREFIX + id + "_");
    }

    private static PendingIntent pending(Context context, Models.Exam exam, int flags) {
        Intent intent = new Intent(context, ExamReminderReceiver.class);
        intent.putExtra("examId", exam.id);
        intent.putExtra("course", exam.course);
        intent.putExtra("time", cn.ztu.campus.data.Times.formatExamTime(exam.timeMillis));
        intent.putExtra("room", TextUtils.isEmpty(exam.room) ? "" : exam.room);
        intent.putExtra("lead", leadHours(context));
        intent.putExtra("examAt", exam.timeMillis);
        return PendingIntent.getBroadcast(context, cn.ztu.campus.data.StableId.of(exam.id), intent,
                flags | PendingIntent.FLAG_IMMUTABLE);
    }
}
