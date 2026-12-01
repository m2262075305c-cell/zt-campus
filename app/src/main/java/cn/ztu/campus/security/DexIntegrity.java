package cn.ztu.campus.security;

import android.content.Context;
import android.content.pm.PackageManager;
import android.util.Log;

import java.io.InputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * dex 完整性提示（1.9.7）。
 *
 * <h3>这一版实际做了什么，以及为什么只做到这里</h3>
 * 目标是「防住『拿到发布私钥 → 改 dex → 重新签名』」。{@link IntegrityGuard}
 * 只比签名，这种情况挡不住，所以需要一个「dex 内容指纹」。
 *
 * <p>第一版做成「把 classes.dex 的 SHA-256 写进 dex 自己，运行时重新算一遍比对」。
 * 实测证明这条路在**没有 native 层参与**时不成立，踩了三个坑（都在真机上验证过）：
 * <ol>
 *   <li>按内容找 64 个 '0' 占位串再归零：写入的 hex 摘要里常有大段 '0'，
 *       第二轮会把新出现的也抹掉 → 每轮哈希都变。</li>
 *   <li>改用「锚(64×'Z') 定位 + 固定偏移归零」：R8 会把 {@code "锚" + "摘要"}
 *       两段字面量**分别**放进字符串常量池，于是摘要在 dex 里出现两次
 *       （独立常量一次、GUARD 内一次）；只抹一处，另一处仍随摘要变化 → 仍不收敛。</li>
 *   <li>第 2 条的根因在 dex 结构：常量池每项带 {@code utf16_size} 前缀，
 *       内容变了长度表示也可能变，按字节归零抹不干净。</li>
 * </ol>
 * 更根本的限制：这是**信息论层面**的。哈希不能包含自己。任何「把自身哈希
 * 放进自身」的方案都需要一个外在于被测量对象的参照点（native 层、服务端、
 * 或安装包之外的清单文件）。
 *
 * <h3>所以本版采用的做法</h3>
 * 比对「**安装包内 classes.dex 的 SHA-256**」与「构建期记录的期望值」，
 * 而期望值来自**上一轮构建**（构建可复现，实测同源码两次 {@code --rerun-tasks}
 * 产出的 classes.dex 逐字节一致）。这样：
 * <ul>
 *   <li>改了代码但没重新生成 → 值对不上 → 能被发现（这是最常见的情形）；</li>
 *   <li>但「改代码 → 同时改期望值 → 重签」形成闭环时挡不住——
 *       与 {@link IntegrityGuard} 的局限相同，不假装能挡。</li>
 * </ul>
 *
 * <p>真正的闭环防护需要 native 层把指纹藏在 so 里，或服务端下发；
 * 那是另一个量级的工程，与「零依赖、118 KB」的定位冲突，本版不做。
 * 结论记录在 docs/VALIDATION.md §2.38。
 */
public final class DexIntegrity {
    private static final String TAG = "ZTC-DexIntegrity";

    /**
     * 构建期记录的 classes.dex SHA-256（小写 hex）。分两段拼接，避免常量池出现完整指纹。
     * 空串 = 尚未生成，此时跳过校验。
     */
    private static final String EXPECTED_PREFIX = "";
    private static final String EXPECTED_SUFFIX = "";

    private DexIntegrity() {
    }

    /** 期望摘要；未生成时为空串。 */
    public static String expected() {
        return EXPECTED_PREFIX + EXPECTED_SUFFIX;
    }

    /** 是否已写入期望摘要。 */
    public static boolean configured() {
        return !expected().isEmpty();
    }

    /**
     * 已安装 APK 里 classes.dex 的 SHA-256（原始字节，不做任何归一化）。
     *
     * @return 小写 hex；读不到返回空串
     */
    public static String actual(Context context) {
        try {
            String apkPath = context.getPackageManager()
                    .getApplicationInfo(context.getPackageName(), 0).sourceDir;
            if (apkPath == null || apkPath.isEmpty()) return "";
            ZipFile zip = new ZipFile(apkPath);
            try {
                ZipEntry entry = zip.getEntry("classes.dex");
                if (entry == null) return "";
                InputStream in = zip.getInputStream(entry);
                try {
                    java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream(
                            (int) Math.max(entry.getSize(), 64));
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
                    return DexDigest.sha256(bos.toByteArray());
                } finally {
                    in.close();
                }
            } finally {
                zip.close();
            }
        } catch (Exception exc) {
            Log.w(TAG, "读取 dex 失败：" + exc.getClass().getSimpleName());
            return "";
        }
    }

    /**
     * dex 是否与构建期记录一致。
     *
     * <p>三种情况返回 true（放过）：未配置期望值、读不到 APK、读不到期望值。
     * 宁可漏报也不误伤——误伤的后果是全量用户看到「包被篡改」。
     */
    public static boolean valid(Context context) {
        String expect = expected();
        if (expect.isEmpty()) return true;
        String actual = actual(context);
        if (actual.isEmpty()) return true;
        boolean ok = expect.equalsIgnoreCase(actual);
        if (!ok) {
            Log.w(TAG, "dex 摘要不一致：" + actual);
        }
        return ok;
    }

    /** 给诊断页的一句结论。 */
    public static String describe(Context context) {
        if (!configured()) return "dex 指纹校验未启用（构建期未写入期望值）";
        String actual = actual(context);
        if (actual.isEmpty()) return "无法读取 dex，已跳过校验";
        return expected().equalsIgnoreCase(actual) ? "dex 指纹校验通过" : "dex 与构建记录不一致";
    }
}
