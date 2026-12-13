package cn.ztu.campus.reminder;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import java.util.Locale;

import cn.ztu.campus.R;
import cn.ztu.campus.data.ExamSpeech;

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

        // 语音播报：走系统 TextToSpeech（手机自带语音引擎），App 不内置语音包、不联网合成。
        if (ReminderHelper.voiceEnabled(context)) {
            speak(context, ExamSpeech.buildSpeech(course, time, room, lead));
        }
    }

    /**
     * 系统 TTS 播报。引擎初始化是异步的，必须在 OnInitListener 里设置语言并播报，
     * 提前调用 speak 会被丢弃；播完或出错立刻 shutdown 释放引擎连接。
     * 没有任何可用语音引擎时静默跳过（通知此时已经弹出，不受影响）。
     */
    private static void speak(Context context, final String text) {
        final Context app = context.getApplicationContext();
        try {
            // 数组持有器：OnInitListener 回调在构造返回后才触发，那时引用已就位。
            final TextToSpeech[] holder = new TextToSpeech[1];
            holder[0] = new TextToSpeech(app, status -> {
                final TextToSpeech tts = holder[0];
                if (tts == null) return;
                if (status != TextToSpeech.SUCCESS) {
                    // 引擎没起来：连接也要释放，否则每次提醒都会泄漏一个绑定。
                    tts.shutdown();
                    return;
                }
                int lang = tts.setLanguage(Locale.CHINESE);
                if (lang == TextToSpeech.LANG_MISSING_DATA || lang == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts.shutdown();
                    return;
                }
                tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "exam_reminder");
            });
            holder[0].setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String utteranceId) { }
                @Override public void onDone(String utteranceId) { if (holder[0] != null) holder[0].shutdown(); }
                @Override public void onError(String utteranceId) { if (holder[0] != null) holder[0].shutdown(); }
            });
        } catch (Exception ignored) {
            // 引擎不可用：静默跳过。
        }
    }
}
