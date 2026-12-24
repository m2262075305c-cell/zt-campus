package cn.ztu.campus.reminder;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import cn.ztu.campus.data.Repository;

/** 开机、时间调整或应用更新后恢复用户已开启的考试提醒。 */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(action)
                && !Intent.ACTION_TIME_CHANGED.equals(action)
                && !Intent.ACTION_TIMEZONE_CHANGED.equals(action)
                && !Intent.ACTION_DATE_CHANGED.equals(action)
                && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) return;
        // 统一走 ReminderHelper.rescheduleAll：只排「用户开启 + 考试未开始 + 触发点未过」的，
        // 并按当前提前量重新计算触发时刻，不会留下旧提前量的闹钟。
        ReminderHelper.rescheduleAll(context, new Repository(context).getExams());
        // 课前提醒：只读本地课表缓存重排今明两天，不在开机广播里联网。
        try {
            CourseReminderHelper.rescheduleUpcoming(context);
        } catch (Throwable ignored) { }
        // 上课进行态：同样只读缓存重排今天的上课/下课边界。
        try {
            ClassProgressHelper.rescheduleToday(context);
        } catch (Throwable ignored) { }
        // 雨课堂作业提醒同样按本地缓存恢复（只读缓存，不在开机广播里联网）。
        HomeworkReminderHelper.rescheduleAll(context,
                cn.ztu.campus.yuketang.YuketangHomeworkClient.cached(context));
        // 跨日/改时区后重算“今天”和教学周；只读已有缓存，不在开机广播里发起网络请求。
        cn.ztu.campus.widget.ScheduleWidgetProvider.updateAll(context);
        // 开机后恢复教务会话保活（有会话才真正生效）。
        if (cn.ztu.campus.net.JwxtClient.hasSession()) {
            cn.ztu.campus.net.JwxtKeepAliveService.ensureScheduled(context);
        }
    }
}
