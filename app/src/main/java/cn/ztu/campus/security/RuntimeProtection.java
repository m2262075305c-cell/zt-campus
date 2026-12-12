package cn.ztu.campus.security;

import android.app.Activity;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.os.Debug;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.InputStreamReader;

import cn.ztu.campus.BuildConfig;

/** 启动及敏感操作前执行的分层运行时校验。 */
public final class RuntimeProtection {
    private RuntimeProtection() { }

    public static ProtectionPolicy.Result inspect(Context context) {
        if (BuildConfig.DEBUG) {
            return ProtectionPolicy.evaluate(true, false, false,
                    false, false, false, false, 0);
        }
        Context app = context.getApplicationContext();
        String signature = IntegrityGuard.actual(app);
        boolean signatureKnown = !signature.isEmpty();
        boolean signatureValid = signatureKnown
                && IntegrityGuard.expected().equalsIgnoreCase(signature);
        boolean manifestPresent = ReleaseManifest.present(app);
        ReleaseManifest.Result manifest = ReleaseManifest.verify(app);

        boolean debuggable = false;
        try {
            ApplicationInfo info = app.getPackageManager()
                    .getApplicationInfo(app.getPackageName(), 0);
            debuggable = (info.flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0;
        } catch (Exception ignored) {
            // 正式版无法确认可调试状态时按可调试处理，不默认放行。
            debuggable = true;
        }
        return ProtectionPolicy.evaluate(false, signatureKnown, signatureValid,
                manifestPresent, manifest.verified, debuggable,
                Debug.isDebuggerConnected(), readTracerPid(), HookDetect.detected(app));
    }

    /** 敏感 Activity 或真实资金/设备操作前的门禁；失败时不继续执行调用方代码。 */
    public static boolean gate(Activity activity) {
        ProtectionPolicy.Result result = inspect(activity);
        if (result.allowed) return true;
        Toast.makeText(activity, result.message, Toast.LENGTH_LONG).show();
        activity.finishAffinity();
        return false;
    }

    /**
     * Linux 的 TracerPid 可发现已经附加的 ptrace 调试器。
     * 读取失败返回 -1；它不证明环境绝对安全，因此只作为正向检测信号。
     */
    static int readTracerPid() {
        BufferedReader reader = null;
        try {
            reader = new BufferedReader(new InputStreamReader(
                    new FileInputStream("/proc/self/status")));
            String line;
            while ((line = reader.readLine()) != null) {
                if (!line.startsWith("TracerPid:")) continue;
                return Integer.parseInt(line.substring(10).trim());
            }
        } catch (Exception ignored) {
            return -1;
        } finally {
            if (reader != null) {
                try {
                    reader.close();
                } catch (Exception ignored) { }
            }
        }
        return -1;
    }
}
