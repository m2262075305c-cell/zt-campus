package cn.ztu.campus.reminder;

import android.app.AlarmManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.util.List;

import cn.ztu.campus.data.LocalStore;
import cn.ztu.campus.data.StableId;
import cn.ztu.campus.yuketang.YuketangHomework;

/**
 * 雨课堂作业截止提醒：截止前 24 小时与 3 小时各弹一次通知。
 *
 * <p>与考试提醒同构：AlarmManager 精确闹钟 + 「已弹过」落盘去重。
 * 只对「未交且有截止时间」的作业排闹钟；已交、已截止、无截止的不排。
 */
public final class HomeworkReminderHelper {

    public static final String CHANNEL_ID = "homework_reminders";
    /** 「这条提醒已弹过」落盘前缀。 */
    private static final String KEY_FIRED_PREFIX = "hw_reminder_fired_";
    /** 提醒总开关偏好键；默认开启。 */
    public static final String KEY_ENABLED = "hw_reminder_enabled";

    private HomeworkReminderHelper() {}

    public static void createChannel(Context context) {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager manager = context.getSystemService(NotificationManager.class);
            if (manager == null) return;
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "作业提醒",
                    NotificationManager.IMPORTANCE_HIGH);
            channel.setDescription("雨课堂作业截止前的本地提醒（截止前 24 小时与 3 小时各一次）");
            channel.enableVibration(true);
            channel.setShowBadge(true);
            manager.createNotificationChannel(channel);
        }
    }

    public static boolean enabled(Context context) {
        return new LocalStore(context).getBool(KEY_ENABLED, true);
    }

    public static void setEnabled(Context context, boolean value) {
        new LocalStore(context).putBool(KEY_ENABLED, value);
    }

    /** 为一份作业排所有里程碑闹钟；返回实际排上的数量。 */
    public static int schedule(Context context, YuketangHomework hw) {
        if (hw == null || hw.submitted || hw.deadlineMillis <= 0L) return 0;
        createChannel(context);
        AlarmManager alarm = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarm == null) return 0;
        long now = System.currentTimeMillis();
        int count = 0;
        for (long leadMs : YuketangHomework.REMIND_LEAD_MS) {
            long trigger = hw.deadlineMillis - leadMs;
            int leadHours = (int) (leadMs / YuketangHomework.HOUR_MS);
            if (trigger <= now) {
                // 里程碑已过但作业还没截止：补弹一次（只补一次，靠 fired 标记去重）。
                if (hw.deadlineMillis <= now) continue;
                if (alreadyFired(context, hw.id, hw.deadlineMillis, leadHours)) continue;
                trigger = now + 5000L;
            }
            PendingIntent operation = pending(context, hw, leadHours, PendingIntent.FLAG_UPDATE_CURRENT);
            if (Build.VERSION.SDK_INT >= 23 && canExact(context)) {
                alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, operation);
            } else if (Build.VERSION.SDK_INT >= 23) {
                alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, operation);
            } else if (canExact(context)) {
                alarm.setExact(AlarmManager.RTC_WAKEUP, trigger, operation);
            } else {
                alarm.set(AlarmManager.RTC_WAKEUP, trigger, operation);
            }
            count++;
        }
        return count;
    }

    /** 取消一份作业的所有里程碑闹钟。 */
    public static void cancel(Context context, YuketangHomework hw) {
        AlarmManager alarm = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarm == null || hw == null) return;
        for (long leadMs : YuketangHomework.REMIND_LEAD_MS) {
            alarm.cancel(pending(context, hw, (int) (leadMs / YuketangHomework.HOUR_MS),
                    PendingIntent.FLAG_UPDATE_CURRENT));
        }
    }

    /** 同步到一批新数据后整体重排；已交/已截止的跳过。 */
    public static int rescheduleAll(Context context, List<YuketangHomework> items) {
        if (!enabled(context)) return 0;
        if (items == null || items.isEmpty()) return 0;
        long now = System.currentTimeMillis();
        int count = 0;
        for (YuketangHomework hw : items) {
            if (hw.deadlineMillis <= now) continue;
            count += schedule(context, hw);
        }
        return count;
    }

    static boolean canExact(Context context) {
        if (Build.VERSION.SDK_INT < 31) return true;
        AlarmManager alarm = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        return alarm != null && alarm.canScheduleExactAlarms();
    }

    /** 一条提醒的唯一键：作业 id + 截止时刻 + 提前量。 */
    public static String firedKey(String hwId, long deadlineMillis, int leadHours) {
        String id = hwId == null ? "" : hwId.replaceAll("[^A-Za-z0-9_|]", "");
        return KEY_FIRED_PREFIX + StableId.of(id + "|" + deadlineMillis + "|" + leadHours);
    }

    public static boolean alreadyFired(Context context, String hwId, long deadlineMillis, int leadHours) {
        return new LocalStore(context).getBool(firedKey(hwId, deadlineMillis, leadHours), false);
    }

    public static void markFired(Context context, String hwId, long deadlineMillis, int leadHours) {
        new LocalStore(context).putBool(firedKey(hwId, deadlineMillis, leadHours), true);
    }

    private static PendingIntent pending(Context context, YuketangHomework hw, int leadHours, int flags) {
        Intent intent = new Intent(context, HomeworkReminderReceiver.class);
        intent.putExtra("hwId", hw.id);
        intent.putExtra("title", hw.title);
        intent.putExtra("course", hw.courseName);
        intent.putExtra("deadline", hw.deadlineMillis);
        intent.putExtra("lead", leadHours);
        return PendingIntent.getBroadcast(context,
                StableId.of("hw|" + hw.id + "|" + leadHours), intent,
                flags | PendingIntent.FLAG_IMMUTABLE);
    }
}
