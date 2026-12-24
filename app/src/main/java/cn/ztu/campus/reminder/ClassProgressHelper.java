package cn.ztu.campus.reminder;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import cn.ztu.campus.R;
import cn.ztu.campus.data.ClassProgressPolicy;
import cn.ztu.campus.data.CourseReminderPolicy;
import cn.ztu.campus.data.LocalStore;
import cn.ztu.campus.data.Models;
import cn.ztu.campus.data.Repository;
import cn.ztu.campus.data.StableId;

/**
 * 上课进行态（1.9.64）：上课期间在通知栏常驻一条「课程 · 还剩 N 分钟」的进度通知。
 *
 * <p>刻意<strong>不用前台服务</strong>：通知的倒数交给系统 Chronometer
 * （setUsesChronometer + setChronometerCountDown），系统自己每秒刷新；
 * App 只在「上课 / 下课」两个边界各排一次 AlarmManager 闹钟，
 * 进程被杀也无所谓——闹钟照样到点，通知由系统托管。默认关闭，
 * 在「我的 → 偏好设置 → 上课进行态」里开启。</p>
 *
 * <p>与课前提醒（CourseReminderHelper）共用「今明两天、全量替换、键记 LocalStore」
 * 的重排模型；键空间独立（class_progress 前缀），互不影响。</p>
 */
public final class ClassProgressHelper {

    public static final String CHANNEL_ID = "class_progress";
    /** 开关偏好键（LocalStore，按账号分区）；默认关闭——常驻通知不该强加给任何人。 */
    public static final String KEY_ENABLED = "class_progress_enabled";
    /** 常驻通知固定 id：同一时刻最多一节课在进行，一条通知就够。 */
    public static final int NOTIFICATION_ID = 91001;
    private static final String KEY_SCHEDULED = "class_progress_scheduled";

    private ClassProgressHelper() {}

    public static void createChannel(Context context) {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager manager = context.getSystemService(NotificationManager.class);
            if (manager == null) return;
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "上课进行态",
                    NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("上课期间常驻显示剩余时间（可在偏好设置关闭）");
            // 常驻卡不该响铃震动；用户可在系统设置里自行调整。
            channel.enableVibration(false);
            channel.setShowBadge(false);
            manager.createNotificationChannel(channel);
        }
    }

    public static boolean isEnabled(Context context) {
        return new LocalStore(context).getBool(KEY_ENABLED, false);
    }

    public static void setEnabled(Context context, boolean enabled) {
        new LocalStore(context).putBool(KEY_ENABLED, enabled);
    }

    /**
     * 重排今天的上课/下课边界闹钟：先全量撤，再按当前课表排。
     * 只排今天——明天由下一次重排接管（开机/同步/进主页/明天凌晨的课程变化）。
     * 返回新排上的边界闹钟数量。
     */
    public static int rescheduleToday(Context context) {
        cancelAll(context);
        if (!isEnabled(context)) return 0;
        Repository repository = new Repository(context);
        if (!repository.weekKnown()) return 0;
        createChannel(context);
        long now = System.currentTimeMillis();
        long today = CourseReminderPolicy.dayStart(now);
        int week = CourseReminderPolicy.weekOf(repository.termStartMillis(), today,
                repository.currentWeek());
        if (week <= 0) return 0;
        List<Models.Course> courses = repository.getCoursesForDay(week,
                CourseReminderPolicy.dayOfWeek(today));
        Set<String> scheduled = new HashSet<>();
        for (ClassProgressPolicy.Session session : ClassProgressPolicy.sessionsOf(courses, today)) {
            if (ClassProgressPolicy.isOngoing(session.startMillis, session.endMillis, now)) {
                // 已经在上课：不排上课闹钟，直接展示常驻卡；下课闹钟照排。
                showProgress(context, session);
            } else if (session.startMillis > now) {
                String key = ClassProgressPolicy.alarmKey(true, session.course, today);
                if (scheduled.add(key)) {
                    schedule(context, true, session, session.startMillis, key);
                }
            }
            if (session.endMillis > now) {
                String key = ClassProgressPolicy.alarmKey(false, session.course, today);
                if (scheduled.add(key)) {
                    schedule(context, false, session, session.endMillis, key);
                }
            }
        }
        rememberKeys(context, scheduled);
        return scheduled.size();
    }

    /** 展示（或更新）常驻进度卡；倒数由系统 Chronometer 刷新。 */
    public static void showProgress(Context context, ClassProgressPolicy.Session session) {
        if (Build.VERSION.SDK_INT >= 33
                && context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            return;
        }
        createChannel(context);
        long now = System.currentTimeMillis();
        int left = ClassProgressPolicy.minutesLeft(session.endMillis, now);
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(context, CHANNEL_ID)
                : new Notification.Builder(context);
        Notification notification = builder.setSmallIcon(R.drawable.ic_stat_course)
                .setContentTitle("上课进行中 · " + ClassProgressPolicy.title(session.course))
                .setContentText(left > 0 ? "还剩 " + left + " 分钟下课" : "即将下课")
                // 倒计时文本由系统按 endMillis 每秒刷新，不需要 App 定时更新。
                .setWhen(session.endMillis)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
                .setProgress(100, ClassProgressPolicy.progressPercent(
                        session.startMillis, session.endMillis, now), false)
                .setContentIntent(PendingIntent.getActivity(context,
                        StableId.of("class_progress_tap"),
                        new Intent(context, cn.ztu.campus.MainActivity.class)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                                        | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                                .putExtra("open_tab", 1),
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .build();
        NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null) manager.notify(NOTIFICATION_ID, notification);
    }

    /** 撤掉常驻卡（下课边界 / 关闭开关 / 全量重排前）。 */
    public static void hide(Context context) {
        NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null) manager.cancel(NOTIFICATION_ID);
    }

    /** 撤掉上次排的所有边界闹钟；常驻卡一并撤。 */
    public static void cancelAll(Context context) {
        AlarmManager alarm = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarm != null) {
            for (String key : readKeys(context)) {
                alarm.cancel(pending(context, true, null, key, PendingIntent.FLAG_UPDATE_CURRENT));
            }
        }
        rememberKeys(context, new HashSet<>());
        hide(context);
    }

    private static void schedule(Context context, boolean start, ClassProgressPolicy.Session session,
                                 long trigger, String key) {
        AlarmManager alarm = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarm == null) return;
        PendingIntent operation = pending(context, start, session, key,
                PendingIntent.FLAG_UPDATE_CURRENT);
        if (ReminderHelper.canExact(context)) {
            if (Build.VERSION.SDK_INT >= 23) {
                alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, operation);
            } else {
                alarm.setExact(AlarmManager.RTC_WAKEUP, trigger, operation);
            }
        } else {
            alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, operation);
        }
    }

    private static PendingIntent pending(Context context, boolean start,
                                         ClassProgressPolicy.Session session,
                                         String key, int flags) {
        Intent intent = new Intent(context, ClassProgressReceiver.class);
        intent.setAction(start ? ClassProgressReceiver.ACTION_START : ClassProgressReceiver.ACTION_END);
        if (session != null) {
            Models.Course course = session.course;
            intent.putExtra("course", course.name == null ? "课程" : course.name);
            intent.putExtra("room", course.room == null ? "" : course.room);
            intent.putExtra("courseId", course.id == null ? "" : course.id);
            intent.putExtra("start", session.startMillis);
            intent.putExtra("end", session.endMillis);
        }
        return PendingIntent.getBroadcast(context, StableId.of("class_progress|" + key),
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
