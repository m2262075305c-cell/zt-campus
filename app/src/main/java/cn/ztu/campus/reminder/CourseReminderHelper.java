package cn.ztu.campus.reminder;

import android.app.AlarmManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import cn.ztu.campus.data.CourseReminderPolicy;
import cn.ztu.campus.data.LocalStore;
import cn.ztu.campus.data.Models;
import cn.ztu.campus.data.Repository;
import cn.ztu.campus.data.StableId;

/**
 * 课前提醒（1.9.64）：开课前 15 分钟用系统 AlarmManager 弹本地通知。
 *
 * <p>与考试提醒（ReminderHelper）同构但刻意更简单：</p>
 * <ul>
 *   <li>提前量固定 15 分钟（CourseReminderPolicy.DEFAULT_LEAD_MINUTES），
 *       不提供多档选择——上课提醒的价值在「别错过」，不在提前规划；</li>
 *   <li>只排今天和明天两天。课表会被教务同步/调休/改周次改写，
 *       两天窗口内的数据才是新鲜的；开机、同步完成、进主页都会重排；</li>
 *   <li>不做语音播报：一天可能响好几次，语音太吵（考试一天最多一场才播）；</li>
 *   <li>周次未知（教务没给校历、用户也没手选）时静默不排，
 *       首页已有「周次未同步」提示，不在这里造重复状态。</li>
 * </ul>
 *
 * <p>重排是全量替换：上次排过的键记在 LocalStore（按账号分区），
 * 先撤再排，课表变了不会留下幽灵闹钟。</p>
 */
public final class CourseReminderHelper {

    public static final String CHANNEL_ID = "course_reminders";
    /** 开关偏好键（LocalStore，按账号分区）；默认开启。 */
    public static final String KEY_ENABLED = "course_reminder_enabled";
    /** 上次排过的闹钟键集合（换行分隔），用于全量撤消。 */
    private static final String KEY_SCHEDULED = "course_reminder_scheduled";

    private CourseReminderHelper() {}

    public static void createChannel(Context context) {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager manager = context.getSystemService(NotificationManager.class);
            if (manager == null) return;
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "课前提醒",
                    NotificationManager.IMPORTANCE_HIGH);
            channel.setDescription("开课前 15 分钟的本地提醒（可在「我的 → 偏好设置」关闭）");
            channel.enableVibration(true);
            channel.setShowBadge(true);
            manager.createNotificationChannel(channel);
        }
    }

    public static boolean isEnabled(Context context) {
        return new LocalStore(context).getBool(KEY_ENABLED, true);
    }

    public static void setEnabled(Context context, boolean enabled) {
        new LocalStore(context).putBool(KEY_ENABLED, enabled);
    }

    public static int leadMinutes(Context context) {
        return CourseReminderPolicy.DEFAULT_LEAD_MINUTES;
    }

    /**
     * 重排今明两天的课前提醒：先全量撤掉上次排的，再按当前课表排。
     * 返回这一次新排上的闹钟数量。功能关闭或周次未知时返回 0（且已清空旧闹钟）。
     */
    public static int rescheduleUpcoming(Context context) {
        cancelAll(context);
        if (!isEnabled(context)) return 0;
        Repository repository = new Repository(context);
        if (!repository.weekKnown()) return 0;
        createChannel(context);
        int lead = leadMinutes(context);
        long now = System.currentTimeMillis();
        long today = CourseReminderPolicy.dayStart(now);
        long termStart = repository.termStartMillis();
        int fallbackWeek = repository.currentWeek();
        Set<String> scheduled = new HashSet<>();
        for (int offset = 0; offset <= 1; offset++) {
            long day = today + offset * 24L * 60 * 60 * 1000L;
            int week = CourseReminderPolicy.weekOf(termStart, day, fallbackWeek);
            if (week <= 0) continue;
            int dayOfWeek = CourseReminderPolicy.dayOfWeek(day);
            List<Models.Course> courses = repository.getCoursesForDay(week, dayOfWeek);
            for (Models.Course course : CourseReminderPolicy.pending(courses, day, lead, now)) {
                long trigger = CourseReminderPolicy.triggerAt(day,
                        Models.sectionStart(course.startPeriod()), lead, now);
                if (trigger <= 0) continue;
                String key = CourseReminderPolicy.alarmKey(course, day, lead);
                if (!scheduled.add(key)) continue; // 同格多课（合班）只排一次
                schedule(context, course, day, trigger, lead);
            }
        }
        rememberKeys(context, scheduled);
        return scheduled.size();
    }

    /** 撤掉上次排的所有课前提醒（键记在 LocalStore，跨进程可恢复）。 */
    public static void cancelAll(Context context) {
        AlarmManager alarm = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarm == null) {
            rememberKeys(context, new HashSet<>());
            return;
        }
        for (String key : readKeys(context)) {
            alarm.cancel(pending(context, key, null, 0, 0, 0, PendingIntent.FLAG_UPDATE_CURRENT));
        }
        rememberKeys(context, new HashSet<>());
    }

    private static void schedule(Context context, Models.Course course, long dayMillis,
                                 long trigger, int lead) {
        AlarmManager alarm = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarm == null) return;
        PendingIntent operation = pending(context,
                CourseReminderPolicy.alarmKey(course, dayMillis, lead),
                course, dayMillis, trigger, lead, PendingIntent.FLAG_UPDATE_CURRENT);
        if (ReminderHelper.canExact(context)) {
            if (Build.VERSION.SDK_INT >= 23) {
                alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, operation);
            } else {
                alarm.setExact(AlarmManager.RTC_WAKEUP, trigger, operation);
            }
        } else {
            // 没拿到精确闹钟权限时退回省电闹钟，仍会响，系统可能延后几分钟。
            alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, operation);
        }
    }

    private static PendingIntent pending(Context context, String key, Models.Course course,
                                         long dayMillis, long trigger, int lead, int flags) {
        Intent intent = new Intent(context, CourseReminderReceiver.class);
        intent.putExtra("key", key);
        if (course != null) {
            intent.putExtra("course", course.name == null ? "课程" : course.name);
            intent.putExtra("teacher", course.teacher == null ? "" : course.teacher);
            intent.putExtra("room", course.room == null ? "" : course.room);
            intent.putExtra("section", course.sectionText());
            intent.putExtra("time", Models.sectionStart(course.startPeriod()));
        }
        intent.putExtra("lead", lead);
        intent.putExtra("trigger", trigger);
        return PendingIntent.getBroadcast(context, StableId.of("course_reminder|" + key),
                intent, flags | PendingIntent.FLAG_IMMUTABLE);
    }

    private static Set<String> readKeys(Context context) {
        String raw = new LocalStore(context).getString(KEY_SCHEDULED, "");
        Set<String> keys = new HashSet<>();
        for (String line : raw.split("\n")) {
            String key = line.trim();
            if (!key.isEmpty()) keys.add(key);
        }
        return keys;
    }

    private static void rememberKeys(Context context, Set<String> keys) {
        StringBuilder raw = new StringBuilder();
        for (String key : keys) {
            if (raw.length() > 0) raw.append('\n');
            raw.append(key);
        }
        new LocalStore(context).putString(KEY_SCHEDULED, raw.toString());
    }
}
