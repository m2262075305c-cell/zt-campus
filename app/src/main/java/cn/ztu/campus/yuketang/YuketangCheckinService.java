package cn.ztu.campus.yuketang;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.Manifest;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import cn.ztu.campus.R;
import cn.ztu.campus.data.StableId;

/**
 * 自动签到前台服务。
 *
 * <p><b>为什么必须是前台服务</b>：签到要在上课期间持续轮询，而 Android 8 起后台服务会被
 * 限制，Android 12 起还不允许从后台启动前台服务。所以采用「用户手动开启 → 立刻
 * startForeground → 常驻通知」的模式，用户随时能从通知里看到它在跑并一键停止。
 *
 * <p><b>为什么不做得更隐蔽</b>：常驻通知既是系统要求，也是必要的告知。用户必须知道
 * App 正在替他签到，否则出了问题无从追溯。通知文案直白写「正在自动签到」。
 *
 * <p><b>轮询节奏</b>：有课 30 秒，无课 5 分钟（见 {@link YuketangCheckinPolicy}）。
 * 无课时拉长间隔是为了省电，而不是为了隐蔽。
 */
public final class YuketangCheckinService extends Service {

    public static final String ACTION_START = "cn.ztu.campus.action.YKT_CHECKIN_START";
    public static final String ACTION_STOP = "cn.ztu.campus.action.YKT_CHECKIN_STOP";

    private static final String CHANNEL_ID = "yuketang_checkin";
    private static final int NOTIFICATION_ID = 2101;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final AtomicBoolean running = new AtomicBoolean(false);

    private YuketangSession session;
    private YuketangCheckinStore store;
    private volatile boolean stopped;

    /** 最近一次轮询结果，用于通知文案与页面展示。 */
    private volatile String lastStatus = "";

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        session = new YuketangSession(this);
        store = new YuketangCheckinStore(this);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? ACTION_START : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            stopSelfSafely();
            return START_NOT_STICKY;
        }
        if (!store.isEnabled()) {
            stopSelfSafely();
            return START_NOT_STICKY;
        }
        createChannel();
        startForeground(NOTIFICATION_ID, buildNotification("正在等待课堂"));
        if (running.compareAndSet(false, true)) {
            stopped = false;
            schedule(0);
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        stopped = true;
        ui.removeCallbacksAndMessages(null);
        worker.shutdownNow();
        running.set(false);
        stopForegroundCompat();
        super.onDestroy();
    }

    // ==================================================================
    // 轮询
    // ==================================================================

    private void schedule(long delayMs) {
        if (stopped) return;
        ui.postDelayed(this::tick, delayMs);
    }

    private void tick() {
        if (stopped) return;
        worker.execute(() -> {
            boolean sawLesson = false;
            try {
                sawLesson = pollOnce();
            } catch (Exception exc) {
                lastStatus = "轮询异常：" + exc.getClass().getSimpleName();
            } finally {
                long delay = YuketangCheckinPolicy.nextInterval(sawLesson);
                ui.post(() -> {
                    updateNotification();
                    schedule(delay);
                });
            }
        });
    }

    /**
     * 一轮完整轮询：校验登录 → 拉课堂列表 → 逐个签到。
     *
     * @return 本轮是否发现课堂（决定下次间隔）
     */
    private boolean pollOnce() {
        if (!session.hasCookie()) {
            lastStatus = "未登录雨课堂";
            return false;
        }
        if (!session.checkCookie()) {
            lastStatus = "登录已失效，需要重新扫码";
            return false;
        }

        List<YklLesson> lessons = session.onLesson();
        if (lessons.isEmpty()) {
            lastStatus = "当前没有正在进行的课";
            return false;
        }

        List<String> signed = store.signedLessons();
        int handled = 0;
        for (YklLesson lesson : lessons) {
            if (stopped) break;
            String key = String.valueOf(lesson.lessonId);

            if (signed.contains(key)) {
                handled++;
                continue;
            }
            if (store.failures(lesson.lessonId) >= YuketangCheckinStore.MAX_FAILURES) {
                handled++;
                continue;
            }

            YuketangSession.CheckinResult result =
                    session.checkin(lesson, YuketangCheckinPolicy.autoSignSource());
            if (result.ok) {
                store.markSigned(lesson.lessonId);
                signed.add(key);
                handled++;
                lastStatus = "已签到：" + lesson.displayName();
                // 签到成功单独弹一条，让用户明确知道发生了什么
                notifySignSuccess(lesson);
            } else if (result.needsDynamicQr) {
                // 50070：教师开了动态二维码签到，后台无法代替扫码。
                // 不当作失败计数——重试再多次也签不上，必须用户手动扫一次。
                handled++;
                lastStatus = "需要扫码签到：" + lesson.displayName();
                notifyNeedManualScan(lesson);
            } else {
                store.recordFailure(lesson.lessonId);
                lastStatus = "签到失败：" + lesson.displayName() + "（" + result.message + "）";
            }
        }

        if (handled == lessons.size()) {
            lastStatus = lessons.size() == 1
                    ? "本节课已签到：" + lessons.get(0).displayName()
                    : "已签到 " + handled + " 节课";
        }
        return true;
    }

    // ==================================================================
    // 通知
    // ==================================================================

    private void createChannel() {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager == null) return;
        NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "雨课堂自动签到",
                NotificationManager.IMPORTANCE_LOW);
        channel.setDescription("上课期间自动完成雨课堂签到");
        channel.setShowBadge(false);
        channel.enableVibration(false);
        manager.createNotificationChannel(channel);
    }

    /** 常驻通知：低打扰、不可滑掉、带停止入口。 */
    private Notification buildNotification(String text) {
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);

        Intent open = new Intent(this, cn.ztu.campus.ui.YuketangActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openIntent = PendingIntent.getActivity(this, StableId.of("ykt_open"),
                open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent stop = new Intent(this, YuketangCheckinService.class).setAction(ACTION_STOP);
        PendingIntent stopIntent = PendingIntent.getService(this, StableId.of("ykt_stop"),
                stop, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        return builder.setSmallIcon(R.drawable.ic_hotwater_bell)
                .setContentTitle("雨课堂自动签到")
                .setContentText(text)
                .setContentIntent(openIntent)
                .addAction(new Notification.Action.Builder(null, "停止", stopIntent).build())
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setPriority(Notification.PRIORITY_LOW)
                .build();
    }

    private void updateNotification() {
        if (stopped) return;
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (manager == null) return;
        manager.notify(NOTIFICATION_ID, buildNotification(
                lastStatus.isEmpty() ? "正在运行" : lastStatus));
    }

    /** 签到成功时单独弹一条高优先级通知，用户可以明确看到是哪节课。 */
    private void notifySignSuccess(YklLesson lesson) {
        notifyResult("已签到 · " + lesson.displayName(),
                lesson.classroomName.isEmpty() ? "自动签到成功" : lesson.classroomName,
                StableId.of("ykt_sign_" + lesson.lessonId));
    }

    /**
     * 需要用户手动扫码时的通知。
     *
     * <p>这一条不能用「失败」的口径：教师开启动态二维码后，后台无论重试多少次都签不上，
     * 只有用户拿手机扫一次教师端的码才行。所以文案要明确说「需要你扫码」，
     * 而不是「签到失败」——后者会让人以为网络问题。
     */
    private void notifyNeedManualScan(YklLesson lesson) {
        notifyResult("需要扫码签到 · " + lesson.displayName(),
                "该课堂已开启动态二维码签到，请打开晴院通扫码",
                StableId.of("ykt_scan_" + lesson.lessonId));
    }

    /** 发一条普通结果通知。 */
    private void notifyResult(String title, String text, int notificationId) {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (manager == null) return;

        String channelId = CHANNEL_ID + "_result";
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(channelId, "雨课堂签到结果",
                    NotificationManager.IMPORTANCE_DEFAULT);
            channel.setShowBadge(true);
            manager.createNotificationChannel(channel);
        }
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, channelId)
                : new Notification.Builder(this);

        Intent open = new Intent(this, cn.ztu.campus.ui.YuketangActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openIntent = PendingIntent.getActivity(this, notificationId,
                open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification notification = builder
                .setSmallIcon(R.drawable.ic_hotwater_bell)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(openIntent)
                .setAutoCancel(true)
                .setPriority(Notification.PRIORITY_DEFAULT)
                .build();
        manager.notify(notificationId, notification);
    }

    private void stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= 24) {
            stopForeground(STOP_FOREGROUND_REMOVE);
        } else {
            stopForeground(true);
        }
    }

    private void stopSelfSafely() {
        stopped = true;
        ui.removeCallbacksAndMessages(null);
        stopForegroundCompat();
        stopSelf();
    }

    // ==================================================================
    // 外部控制
    // ==================================================================

    /** 开启自动签到。调用前应确保用户已登录且有通知权限。 */
    public static void start(Context context) {
        Intent intent = new Intent(context, YuketangCheckinService.class)
                .setAction(ACTION_START);
        if (Build.VERSION.SDK_INT >= 26) {
            context.startForegroundService(intent);
        } else {
            context.startService(intent);
        }
    }

    public static void stop(Context context) {
        Intent intent = new Intent(context, YuketangCheckinService.class)
                .setAction(ACTION_STOP);
        context.startService(intent);
    }
}
