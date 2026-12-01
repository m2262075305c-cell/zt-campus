package cn.ztu.campus.security;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;
import android.util.Log;

import java.security.MessageDigest;
import java.util.Locale;

/**
 * 重打包检测（1.9.6）。
 *
 * 能挡什么：有人把 APK 反编译、改掉接口地址或植入广告/后门、再用**自己的**证书重新签名发出去。
 * 这种「二次打包」在校园类 App 里很常见（打包成"增强版"骗同学装）。
 *
 * 怎么挡：把本 App 的签名证书指纹写进代码，启动时比对运行中的 APK 实际签名。
 * 对不上说明这个 APK 不是我们签的 —— 也就是被改过。
 *
 * 挡不住什么（诚实说明）：
 * - 有人打补丁把这段检测本身 NOP 掉（需要额外做完整性自校验，成本高且仍可破）。
 * - 用同一把私钥签的包（私钥不外泄的前提下不会发生）。
 * 所以它是「提高门槛」，不是「绝对防护」。配合 R8 混淆 + 字符串加密，
 * 让「改一个判断就过」变成「得先找到这段逻辑」。
 *
 * 策略：只**警告并记录**，不直接杀进程。
 * 理由：万一将来换签名证书忘了更新这里，直接闪退会让所有用户打不开 App（有过先例的灾难）。
 * 所以检测失败时把结论暴露给上层，由调用方决定要不要硬拦。
 */
public final class IntegrityGuard {
    private static final String TAG = "ZTC-Integrity";

    /**
     * 发布证书 SHA-256（小写十六进制，无冒号）。
     *
     * 与 docs/HANDOFF.md §2.2 的「签名证书 SHA-256」一致：
     * 3e60b8b75f5ad0e53e5d238b5903940e60b68c429bc2828f80fc3753e9c27dbc
     * 分两段拼接，避免在常量池里出现完整指纹。
     */
    private static final String EXPECTED_PREFIX = "3e60b8b75f5ad0e53e5d238b5903940e";
    private static final String EXPECTED_SUFFIX = "60b68c429bc2828f80fc3753e9c27dbc";

    private IntegrityGuard() {
    }

    /** 期望的发布证书指纹。 */
    public static String expected() {
        return EXPECTED_PREFIX + EXPECTED_SUFFIX;
    }

    /**
     * 当前运行中的 APK 实际签名指纹（SHA-256，小写十六进制）。
     *
     * @return 取不到时返回空串
     */
    public static String actual(Context context) {
        try {
            PackageManager pm = context.getPackageManager();
            String pkg = context.getPackageName();
            Signature[] signatures;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageInfo info = pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES);
                if (info.signingInfo == null) return "";
                signatures = info.signingInfo.hasMultipleSigners()
                        ? info.signingInfo.getApkContentsSigners()
                        : info.signingInfo.getSigningCertificateHistory();
            } else {
                PackageInfo info = pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES);
                signatures = info.signatures;
            }
            if (signatures == null || signatures.length == 0) return "";
            // 多签名时以第一张为准（本项目单签名）。
            byte[] cert = signatures[0].toByteArray();
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(cert);
            StringBuilder sb = new StringBuilder(hash.length * 2);
            for (byte b : hash) sb.append(String.format(Locale.US, "%02x", b));
            return sb.toString();
        } catch (Exception exc) {
            Log.w(TAG, "读取签名失败：" + exc.getClass().getSimpleName());
            return "";
        }
    }

    /**
     * 签名是否与发布证书一致。
     *
     * debug 包也用同一把发布密钥（见 build.gradle），所以这里不区分 buildType。
     * 取不到签名时返回 true（宁可放过也不要因为 ROM 差异把正常用户判成篡改）。
     */
    public static boolean signatureValid(Context context) {
        String actual = actual(context);
        if (actual.isEmpty()) return true;
        boolean ok = expected().equalsIgnoreCase(actual);
        if (!ok) {
            Log.w(TAG, "签名不一致：apk=" + actual);
        }
        return ok;
    }

    /** 给「关于」页/诊断页用的一句话结论。 */
    public static String describe(Context context) {
        String actual = actual(context);
        if (actual.isEmpty()) return "无法读取签名（系统限制），已跳过校验";
        if (expected().equalsIgnoreCase(actual)) return "签名校验通过";
        return "签名与发布证书不一致：本安装包可能被重新打包";
    }
}
