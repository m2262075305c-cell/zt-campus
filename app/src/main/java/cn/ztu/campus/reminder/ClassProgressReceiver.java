package cn.ztu.campus.reminder;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import cn.ztu.campus.data.ClassProgressPolicy;
import cn.ztu.campus.data.Models;

/**
 * 上课/下课边界广播（1.9.64）：上课边界弹出常驻进度卡，下课边界撤掉。
 *
 * <p>防御一层「幽灵闹钟」：广播到点时先复核开关与课程是否仍存在，
 * 关掉开关或删掉课程后残留的闹钟不会弹出误导性的进行态卡片。</p>
 */
public class ClassProgressReceiver extends BroadcastReceiver {

    public static final String ACTION_START = "cn.ztu.campus.action.CLASS_PROGRESS_START";
    public static final String ACTION_END = "cn.ztu.campus.action.CLASS_PROGRESS_END";

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        if (action == null) return;
        if (ACTION_END.equals(action)) {
            ClassProgressHelper.hide(context);
            return;
        }
        if (!ACTION_START.equals(action)) return;
        // 开关已关（闹钟残留）：不响铃，也不弹卡。
        if (!ClassProgressHelper.isEnabled(context)) return;
        String courseId = intent.getStringExtra("courseId");
        Models.Course probe = new Models.Course(courseId, intent.getStringExtra("course"),
                "", intent.getStringExtra("room"), 0, 0, 0, 0, 0, false);
        long start = intent.getLongExtra("start", 0L);
        long end = intent.getLongExtra("end", 0L);
        // 到点时必须真的还在上课（用户可能改过时间/时区）。
        if (!ClassProgressPolicy.isOngoing(start, end, System.currentTimeMillis())) return;
        ClassProgressHelper.showProgress(context,
                new ClassProgressPolicy.Session(probe, start, end));
    }
}
