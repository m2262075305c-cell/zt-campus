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
import cn.ztu.campus.yuketang.YuketangHomework;

/** 雨课堂作业截止提醒的通知发出。 */
public class HomeworkReminderReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (Build.VERSION.SDK_INT >= 33
                && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        String hwId = intent.getStringExtra("hwId");
        String title = intent.getStringExtra("title");
        String course = intent.getStringExtra("course");
        long deadline = intent.getLongExtra("deadline", 0L);
        int lead = intent.getIntExtra("lead", 24);
        if (deadline <= 0L) return;
        long now = System.currentTimeMillis();
        if (deadline <= now) return; // 已经过了截止就不弹了

        HomeworkReminderHelper.createChannel(context);
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(context, HomeworkReminderHelper.CHANNEL_ID)
                : new Notification.Builder(context);
        String leadText = lead >= 24 ? "截止前 " + (lead / 24) + " 天" : "截止前 " + lead + " 小时";
        String headline = "作业提醒 · " + (course == null || course.isEmpty() ? "雨课堂" : course);
        String summary = (title == null || title.isEmpty() ? "作业" : title)
                + " · " + YuketangHomework.remainText(deadline, now)
                + "（" + YuketangHomework.formatDeadline(deadline) + " 截止）";
        Notification notification = builder.setSmallIcon(R.drawable.ic_stat_exam)
                .setContentTitle(headline)
                .setContentText(leadText + " · " + summary)
                .setStyle(new Notification.BigTextStyle().bigText(
                        summary + "\n" + leadText + "，打开雨课堂尽快完成提交。"))
                .setContentIntent(PendingIntent.getActivity(context,
                        StableId.of("hwopen|" + hwId),
                        new Intent(context, cn.ztu.campus.ui.YuketangHomeworkActivity.class)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP),
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE))
                .setPriority(Notification.PRIORITY_HIGH)
                .setAutoCancel(true)
                .build();
        NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) return;
        manager.notify(StableId.of("hw|" + hwId + "|" + lead), notification);
        HomeworkReminderHelper.markFired(context, hwId, deadline, lead);
    }
}
