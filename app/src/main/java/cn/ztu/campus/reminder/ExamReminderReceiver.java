package cn.ztu.campus.reminder;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import cn.ztu.campus.R;
import cn.ztu.campus.data.ExamSpeech;
import cn.ztu.campus.data.VoiceSpeech;

/** 接收系统闹钟：弹一条本地通知，并用手机自带的系统语音引擎播报一遍。 */
public class ExamReminderReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (Build.VERSION.SDK_INT >= 33
                && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        String examId = intent.getStringExtra("examId");
        String course = intent.getStringExtra("course");
        String time = intent.getStringExtra("time");
        String room = intent.getStringExtra("room");
        int lead = intent.getIntExtra("lead", ReminderHelper.DEFAULT_LEAD_HOURS);
        long examAt = intent.getLongExtra("examAt", 0L);
        ReminderHelper.createChannel(context);
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(context, ReminderHelper.CHANNEL_ID)
                : new Notification.Builder(context);
        String where = (room == null || room.trim().isEmpty()) ? "地点待定" : room;
        Notification notification = builder.setSmallIcon(R.drawable.ic_stat_exam)
                .setContentTitle("考试提醒 · " + course)
                .setContentText(ExamSpeech.leadText(lead) + " · " + time + " · " + where)
                .setContentIntent(android.app.PendingIntent.getActivity(context,
                        cn.ztu.campus.data.StableId.of(examId == null ? (course == null ? "exam" : course) : examId),
                        new Intent(context, cn.ztu.campus.MainActivity.class)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                                        | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                                .putExtra("open_tab", 2),
                        android.app.PendingIntent.FLAG_UPDATE_CURRENT | android.app.PendingIntent.FLAG_IMMUTABLE))
                .setStyle(new Notification.BigTextStyle().bigText(
                        "考试安排：" + time + "\n地点：" + where + "\n" + ExamSpeech.leadText(lead)
                                + "，请提前准备好证件与考试用品。"))
                .setPriority(Notification.PRIORITY_HIGH)
                .setAutoCancel(true)
                .build();
        NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) return;
        String key = examId == null ? (course == null ? "exam" : course) : examId;
        manager.notify(cn.ztu.campus.data.StableId.of(key), notification);
        // 落盘「这条已弹」，否则下一次 rescheduleAll 会把它当成错过的提醒再补弹一次。
        if (examId != null && examAt > 0L) ReminderHelper.markFired(context, examId, examAt, lead);

        // 语音播报：优先走系统 TextToSpeech（手机自带语音引擎），不联网合成；
        // 设备没有语音引擎时退回 App 自带的预置语音片段，保证提醒能出声。
        if (ReminderHelper.voiceEnabled(context)) {
            ExamSpeaker.speak(context, ExamSpeech.buildSpeech(course, time, room, lead),
                    VoiceSpeech.buildClips(course, examAt, room, lead));
        }
    }
}
