package cn.ztu.campus.reminder;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import cn.ztu.campus.R;
import cn.ztu.campus.data.StableId;

/**
 * 课前提醒广播（1.9.64）：闹钟到点弹一条本地通知。
 *
 * <p>刻意不做语音播报（一天可能响好几次，太吵；考试一天最多一场才播），
 * 也不在这里重排下一次闹钟——今明两天的课在调度时已经一次排好，
 * 重排统一由开机/同步/进主页触发，避免广播里读课表的重复工作。</p>
 */
public class CourseReminderReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (Build.VERSION.SDK_INT >= 33
                && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        String course = intent.getStringExtra("course");
        String teacher = intent.getStringExtra("teacher");
        String room = intent.getStringExtra("room");
        String section = intent.getStringExtra("section");
        String time = intent.getStringExtra("time");
        int lead = intent.getIntExtra("lead", 15);
        String where = (room == null || room.trim().isEmpty()) ? "地点待定" : room.trim();
        String when = (time == null || time.isEmpty() ? "即将开始" : time + " 开始")
                + (section == null || section.isEmpty() ? "" : "（" + section + "）");

        CourseReminderHelper.createChannel(context);
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(context, CourseReminderHelper.CHANNEL_ID)
                : new Notification.Builder(context);
        String title = "课前提醒 · " + (course == null || course.isEmpty() ? "课程" : course);
        String line1 = lead + " 分钟后上课 · " + when;
        StringBuilder detail = new StringBuilder(line1).append('\n').append("地点：").append(where);
        if (teacher != null && !teacher.trim().isEmpty()) {
            detail.append('\n').append("教师：").append(teacher.trim());
        }
        Notification notification = builder.setSmallIcon(R.drawable.ic_stat_course)
                .setContentTitle(title)
                .setContentText(line1 + " · " + where)
                .setStyle(new Notification.BigTextStyle().bigText(detail.toString()))
                .setContentIntent(PendingIntent.getActivity(context,
                        StableId.of("course_reminder_tap"),
                        new Intent(context, cn.ztu.campus.MainActivity.class)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                                        | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                                .putExtra("open_tab", 0),
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE))
                .setPriority(Notification.PRIORITY_HIGH)
                .setAutoCancel(true)
                .build();
        NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) return;
        String key = intent.getStringExtra("key");
        manager.notify(StableId.of("course_reminder|" + (key == null ? title : key)), notification);
    }
}
