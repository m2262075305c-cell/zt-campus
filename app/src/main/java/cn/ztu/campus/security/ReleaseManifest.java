package cn.ztu.campus.security;

import android.content.Context;
import android.content.res.AssetManager;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * 发布清单校验（1.9.8）——方案一：用「独立于 APK 签名的密钥」为 dex 指纹背书。
 *
 * <h3>为什么这样能解决 1.9.7 的死结</h3>
 * 1.9.7 证明了「dex 校验自身哈希」在纯 Java 下不成立——哈希不能包含自己，
 * 必须有一个**外在于被测量对象**的参照点。方案一选的是「安装包里的一个签名清单」：
 *
 * <pre>
 *   构建时：  dex 指纹 ──写入──▶ assets/release-manifest.txt
 *            清单 ──用清单私钥签名──▶ assets/release-manifest.sig
 *   运行时：  读清单 → 用内置的清单公钥验签 → 比对手算的 dex 指纹
 * </pre>
 *
 * 这解决了自指，因为**验签用的公钥不是 dex 指纹的函数**：
 * 清单内容是「上一轮构建的 dex 指纹」，它写在 dex 之外（assets 里），
 * 校验时不需要把结果写回 dex，也就不存在「写入改变了被校验对象」。
 *
 * <h3>关键的密钥分离</h3>
 * 清单用**独立的密钥对**（`.tools/signing/manifest-signing.jks`）签名，
 * 与 APK 签名密钥（`zt-campus-release.jks`）不是同一把。这是本方案成立的前提：
 * <ul>
 *   <li>只泄露 APK 私钥 → 攻击者能重签 APK，但**签不出**有效清单 → dex 校验失败；</li>
 *   <li>只泄露清单私钥 → 能伪造清单，但改过的 APK 签名对不上 → 签名校验失败；</li>
 *   <li>两把都泄露 → 才失守。风险从「单点」变成「两点」，且清单私钥可以离线保存、
 *       只在发版机器上用一次，暴露面远小于每天参与打包的 APK 私钥。</li>
 * </ul>
 *
 * <h3>清单格式</h3>
 * 纯文本，一行一个 `key=value`，最后一行是签名覆盖范围的结束标记：
 * <pre>
 *   format=1
 *   package=cn.ztu.campus
 *   versionCode=39
 *   versionName=1.9.8
 *   dex-count=1
 *   dex-0=classes.dex
 *   sha256-0=&lt;64 hex&gt;
 *   signed-at=2026-11-30T17:30:00+08:00
 * </pre>
 * 签名对象 = 上述文本（不含 sig 文件）的 UTF-8 字节；算法 SHA256withRSA。
 *
 * <h3>失败策略：正式版闭环</h3>
 * <ul>
 *   <li>debug 构建跳过，保留正常开发调试；</li>
 *   <li>正式版必须同时通过签名、清单验签、版本绑定和 dex 指纹校验；</li>
 *   <li>缺失、读取失败或内容不符均不算通过，由 RuntimeProtection 阻止敏感功能。</li>
 * </ul>
 */
public final class ReleaseManifest {
    private static final String TAG = "ZTC-Manifest";

    /** 清单与签名在 assets 里的固定路径。 */
    private static final String MANIFEST_ASSET = "release-manifest.txt";
    private static final String SIGNATURE_ASSET = "release-manifest.sig";

    /**
     * 清单验签公钥（X.509 SubjectPublicKeyInfo，Base64）。
     *
     * 对应 .tools/signing/manifest-signing.jks 的 manifest 别名。
     * **这把密钥与 APK 签名密钥不同**，换了 APK 证书不需要换它。
     * 分多段拼接，避免常量池里出现完整公钥（同 SecureStrings 的思路）。
     */
    private static final String[] PUBLIC_KEY_PARTS = {
            "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAjlr5HEUGpOZWX/ly",
            "T9/F+pLthJiODYYfko/ykQMRwA+y5lkeAyU09+KFg3Kejw2ArTuKzYwQjGZf",
            "wjJrzhgmm9I7BCGuqaFnJ9Y91FCd7UosGx1CPsWFAsmTMYiZWdIsnBGpLCEL",
            "LsFh+SSdCQYB85ouGK5KUraJJJ8w4M35BjboZDeYmFzkMK2sMW8bznEliWtp",
            "ZriFYKyP1DTWgLghaMWb+2I5Yhf8szhMSfx0GKBgzpV1sXqkn/QtuG6gRMA7",
            "n3GoHAQ3rFLrUc6F6lf920uTtpnEgCanpfU/d6XzjtcmKElr2aLDkvhQuzfO",
            "/cmuXGJmt7V1xPQ4rDVCXcA2NwIDAQAB"
    };

    private ReleaseManifest() {
    }

    /**
     * 当前构建是否是 debug 变体。
     *
     * debug 包**不参与**清单校验：清单记录的是 release 的 dex 指纹，而 debug 不混淆、
     * dex 天然不同（实测 release ebf51cc6… vs debug 5609c262…）。
     * 若不区分，本地调试每次启动都会看到「dex 被修改过」的假警报——
     * 这是 1.9.8 首发即踩到的缺陷，已修。
     *
     * 注意：debug 包仍然做**签名**校验（同一把发布密钥，所以能覆盖安装）。
     */
    private static boolean isDebugBuild() {
        return cn.ztu.campus.BuildConfig.DEBUG;
    }

    /** 校验结论。 */
    public static final class Result {
        public final boolean ok;
        /** 只有验签、版本绑定和实际 dex 比对全部成功才为 true。 */
        public final boolean verified;
        /** 人话结论，可直接显示。 */
        public final String message;
        /** 是否需要当成「被篡改」来提示；清单缺失时为 false（跳过）。 */
        public final boolean tampered;

        Result(boolean ok, boolean verified, boolean tampered, String message) {
            this.ok = ok;
            this.verified = verified;
            this.tampered = tampered;
            this.message = message;
        }
    }

    /** assets 里有没有清单（没有说明这个包没走清单流程）。 */
    public static boolean present(Context context) {
        try {
            AssetManager am = context.getAssets();
            InputStream in = am.open(MANIFEST_ASSET);
            in.close();
            return true;
        } catch (Exception exc) {
            return false;
        }
    }

    /**
     * 校验发布清单。
     *
     * @return 结论；正式版门禁必须检查 {@link Result#verified}
     */
    public static Result verify(Context context) {
        if (isDebugBuild()) {
            // debug 变体不参与：清单只对 release 的 dex 指纹有意义。
            return new Result(true, false, false, "debug 构建，跳过发布清单校验");
        }
        String manifest;
        byte[] signature;
        try {
            manifest = readAsset(context, MANIFEST_ASSET);
            signature = readAssetBytes(context, SIGNATURE_ASSET);
        } catch (Exception exc) {
            // 正式版读取失败不能视为通过；debug 分支已在上方返回。
            return new Result(false, false, false, "缺少发布清单");
        }
        if (manifest == null || manifest.trim().isEmpty()) {
            return new Result(false, false, true, "发布清单为空");
        }
        if (signature == null || signature.length == 0) {
            // 有清单没签名：构建流程出错，按篡改处理（宁可严格）
            return new Result(false, false, true, "发布清单缺少签名");
        }

        // 1) 验签
        String verifyError = verifySignature(manifest.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                signature);
        if (verifyError != null) {
            Log.w(TAG, "清单验签失败：" + verifyError);
            return new Result(false, false, true, "发布清单签名无效（清单不是官方签发）");
        }

        // 2) 取清单里记录的期望指纹
        String expected = valueOf(manifest, "sha256-0");
        if (expected == null || expected.length() != 64) {
            return new Result(false, false, true, "发布清单格式异常（缺少 sha256-0）");
        }

        // 3) 防止把旧版或其它包的「dex + 合法清单」混进当前安装包。
        String manifestPackage = valueOf(manifest, "package");
        String manifestCode = valueOf(manifest, "versionCode");
        String manifestName = valueOf(manifest, "versionName");
        String dexCount = valueOf(manifest, "dex-count");
        String dexName = valueOf(manifest, "dex-0");
        if (!context.getPackageName().equals(manifestPackage)
                || !String.valueOf(cn.ztu.campus.BuildConfig.VERSION_CODE).equals(manifestCode)
                || !cn.ztu.campus.BuildConfig.VERSION_NAME.equals(manifestName)
                || !"1".equals(dexCount) || !"classes.dex".equals(dexName)) {
            return new Result(false, false, true, "发布清单与当前应用版本不一致");
        }

        // 4) 取实际 APK 里 classes.dex 的指纹
        String actual = dexSha256(context);
        if (actual == null || actual.isEmpty()) {
            return new Result(false, false, true, "无法读取 dex，完整性校验未完成");
        }

        // 5) 比对
        if (!expected.equalsIgnoreCase(actual)) {
            Log.w(TAG, "dex 与清单不符：expect=" + expected + " actual=" + actual);
            return new Result(false, false, true, "程序体与官方发布不一致（dex 被修改过）");
        }
        return new Result(true, true, false, "发布清单校验通过");
    }

    /** 给诊断页的简短结论。 */
    public static String describe(Context context) {
        if (isDebugBuild()) return "debug 构建（不做发布清单校验）";
        if (!present(context)) return "未附带发布清单";
        return verify(context).message;
    }

    /* ---------------- 内部实现 ---------------- */

    private static String verifySignature(byte[] data, byte[] signature) {
        try {
            byte[] keyBytes = Base64.getDecoder().decode(String.join("", PUBLIC_KEY_PARTS));
            PublicKey key = KeyFactory.getInstance("RSA")
                    .generatePublic(new X509EncodedKeySpec(keyBytes));
            Signature verifier = Signature.getInstance("SHA256withRSA");
            verifier.initVerify(key);
            verifier.update(data);
            return verifier.verify(signature) ? null : "签名不匹配";
        } catch (Exception exc) {
            return exc.getClass().getSimpleName() + ": " + exc.getMessage();
        }
    }

    /** 从清单文本里取某个 key 的值；没有返回 null。 */
    private static String valueOf(String manifest, String key) {
        for (String line : manifest.split("\n")) {
            int eq = line.indexOf('=');
            if (eq <= 0) continue;
            if (line.substring(0, eq).trim().equals(key)) {
                return line.substring(eq + 1).trim();
            }
        }
        return null;
    }

    private static String readAsset(Context context, String name) throws Exception {
        byte[] bytes = readAssetBytes(context, name);
        return new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
    }

    private static byte[] readAssetBytes(Context context, String name) throws Exception {
        InputStream in = context.getAssets().open(name);
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toByteArray();
        } finally {
            in.close();
        }
    }

    /** 已安装 APK 里 classes.dex 的 SHA-256（小写 hex）。 */
    static String dexSha256(Context context) {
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
                    ByteArrayOutputStream out = new ByteArrayOutputStream(
                            (int) Math.max(entry.getSize(), 64));
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                    return DexDigest.sha256(out.toByteArray());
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
}
