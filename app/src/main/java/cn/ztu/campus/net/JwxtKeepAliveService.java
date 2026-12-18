package cn.ztu.campus.net;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.util.Log;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 教务会话保活：每 45 分钟访问一次教学菜单，让服务端的空闲计时重新开始。
 * 只发 1 个请求，不解析、不写缓存；会话失效后自动停止，不打扰用户、不弹登录。
 */
public class JwxtKeepAliveService extends JobService {
    private static final String TAG = "ZTC-JWXT";
    private static final int JOB_ID = 7301;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();

    public static void ensureScheduled(Context context) {
        try {
            JobScheduler scheduler = (JobScheduler) context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (scheduler == null) return;
            JobInfo job = new JobInfo.Builder(JOB_ID,
                    new ComponentName(context, JwxtKeepAliveService.class))
                    .setPeriodic(JwxtSyncPolicy.KEEP_ALIVE_INTERVAL_MS)
                    .setPersisted(true)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .build();
            scheduler.schedule(job);
        } catch (Throwable ignored) {
            // 保活失败不影响主流程。
        }
    }

    public static void cancel(Context context) {
        try {
            JobScheduler scheduler = (JobScheduler) context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (scheduler != null) scheduler.cancel(JOB_ID);
        } catch (Throwable ignored) { }
    }

    @Override
    public boolean onStartJob(JobParameters params) {
        worker.execute(() -> {
            boolean alive = JwxtClient.hasSession() && JwxtClient.touchSession();
            Log.i(TAG, "keep-alive job alive=" + alive);
            jobFinished(params, false);
        });
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return true;
    }
}
