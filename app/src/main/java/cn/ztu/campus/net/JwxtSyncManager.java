package cn.ztu.campus.net;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.webkit.CookieManager;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import cn.ztu.campus.data.Repository;
import cn.ztu.campus.reminder.ReminderHelper;
import cn.ztu.campus.widget.ScheduleWidgetProvider;

/**
 * 应用进程级教务同步：Activity 关闭后仍继续，重复请求合并串行执行。
 * 只持有 ApplicationContext；页面监听器可移除，不阻止用户切换 Tab 或浏览其他服务。
 */
public final class JwxtSyncManager {
    public interface Listener {
        void onFinished(JwxtClient.Result result);
    }

    private enum Mode { ALL, LIGHT, SCHEDULE }
    private static final Object LOCK = new Object();
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "jwxt-background-sync");
        t.setDaemon(true);
        return t;
    });
    private static final Handler UI = new Handler(Looper.getMainLooper());
    private static final List<Listener> LISTENERS = new ArrayList<>();
    private static boolean running;
    private static Mode pendingMode;
    private static long generation;

    private JwxtSyncManager() { }

    public static boolean isRunning() {
        synchronized (LOCK) { return running || pendingMode != null; }
    }

    public static void requestAll(Context context, Listener listener) {
        request(context, Mode.ALL, listener, 0L);
    }

    /** CAS 刚跳转到教务时使用：等待 Cookie 落盘后同步，但排队后立即允许页面后台化。 */
    public static void requestAllAfterCookie(Context context, Listener listener, long delayMs) {
        request(context, Mode.ALL, listener, delayMs);
    }

    /** 日常刷新用：只拉当前学期课表 + 考试，成绩等完整数据留给完整同步。 */
    public static void requestLight(Context context, Listener listener) {
        request(context, Mode.LIGHT, listener, 0L);
    }

    public static void requestSchedule(Context context, Listener listener) {
        request(context, Mode.SCHEDULE, listener, 0L);
    }

    public static void addListener(Listener listener) {
        if (listener == null) return;
        synchronized (LOCK) {
            if (!LISTENERS.contains(listener)) LISTENERS.add(listener);
        }
    }

    public static void removeListener(Listener listener) {
        if (listener == null) return;
        synchronized (LOCK) { LISTENERS.remove(listener); }
    }

    /** 退出/换账号后使旧任务的完成回调失效。 */
    public static void invalidate() {
        synchronized (LOCK) {
            generation++;
        }
    }

    private static int rank(Mode mode) {
        if (mode == Mode.ALL) return 3;
        if (mode == Mode.LIGHT) return 2;
        return 1;
    }

    private static void request(Context context, Mode mode, Listener listener, long delayMs) {
        if (context == null) return;
        final Context app = context.getApplicationContext();
        synchronized (LOCK) {
            if (listener != null && !LISTENERS.contains(listener)) LISTENERS.add(listener);
            if (running) {
                // ALL > LIGHT > SCHEDULE；连续点击最多保留一次补跑。
                if (pendingMode == null || rank(mode) > rank(pendingMode)) pendingMode = mode;
                return;
            }
            running = true;
            pendingMode = mode;
        }
        WORKER.execute(() -> drain(app, delayMs));
    }

    private static void drain(Context app, long initialDelayMs) {
        long delay = initialDelayMs;
        while (true) {
            Mode mode;
            long ticket;
            synchronized (LOCK) {
                mode = pendingMode;
                pendingMode = null;
                if (mode == null) {
                    // 在锁内同时判空和清除 running：新请求要么看到 running=true 留下补跑，
                    // 要么看到 false 新排一个 worker，不会丢失收尾窗口里的请求。
                    running = false;
                    return;
                }
                ticket = generation;
            }
            if (delay > 0) {
                try { Thread.sleep(delay); } catch (InterruptedException ignored) { }
            }
            delay = 0;
            try { CookieManager.getInstance().flush(); } catch (Throwable ignored) { }
            JwxtClient.Result result;
            try {
                if (mode == Mode.SCHEDULE) {
                    result = JwxtClient.syncSchedule(app, false);
                } else {
                    result = JwxtClient.syncAll(app, mode == Mode.ALL);
                }
            } catch (Throwable exc) {
                result = JwxtClient.Result.fail("后台同步异常：" + exc.getClass().getSimpleName());
            }
            synchronized (LOCK) {
                if (ticket != generation) continue;
            }
            try {
                new Repository(app).cacheMeta("教务后台同步 · " + result.message);
                ReminderHelper.rescheduleAll(app, new Repository(app).getExams());
                // 课前提醒也随新课表重排今明两天。
                cn.ztu.campus.reminder.CourseReminderHelper.rescheduleUpcoming(app);
                // 上课进行态随新课表重排今天的边界。
                cn.ztu.campus.reminder.ClassProgressHelper.rescheduleToday(app);
            } catch (Throwable ignored) { }
            ScheduleWidgetProvider.updateAll(app);
            if (JwxtClient.hasSession()) {
                JwxtKeepAliveService.ensureScheduled(app);
            }
            notifyResult(result);
        }
    }

    private static void notifyResult(JwxtClient.Result result) {
        List<Listener> listeners;
        synchronized (LOCK) { listeners = new ArrayList<>(LISTENERS); }
        UI.post(() -> {
            for (Listener listener : listeners) {
                try { listener.onFinished(result); } catch (Throwable ignored) { }
            }
        });
    }
}
