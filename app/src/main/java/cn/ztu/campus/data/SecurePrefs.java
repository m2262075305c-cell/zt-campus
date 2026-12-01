package cn.ztu.campus.data;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import android.util.Log;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * 凭据落盘保护（1.9.5）。
 *
 * 为什么需要：会话密钥（sessionKey）、设备 AES 密钥（aesKey）、Access-Token 原来以**明文**
 * 写在 SharedPreferences 里。SharedPreferences 是普通文件，只要设备 root、或被 adb backup /
 * 第三方"手机管家"类工具读到 /data/data 目录就能直接拿走，配合抓包即可长期冒用会话。
 *
 * 做法：用 Android Keystore 生成一把**不可导出**的 AES-256 密钥（私钥材料留在 TEE/StrongBox，
 * 进程外拿不到），敏感字段先 AES/GCM 加密再落盘，读出时解密。GCM 自带完整性校验，
 * 密文被篡改会解密失败而不是返回垃圾数据。
 *
 * 迁移：老版本写的是明文，读取时识别不出 {@link #PREFIX} 前缀就按明文返回，
 * 下一次 save() 自然写成密文——不需要单独的迁移脚本，也不会因为升级丢登录态。
 *
 * 失败兜底：Keystore 不可用（极少数定制 ROM / 密钥被系统重置）时退化为明文读写，
 * 并打一条警告日志。宁可降级也不能让用户登录不进。
 */
public final class SecurePrefs {
    private static final String TAG = "ZTC-Secure";
    private static final String ANDROID_KEYSTORE = "AndroidKeyStore";
    private static final String KEY_ALIAS = "ztcampus_prefs_v1";
    /** 密文前缀：用来区分「已加密」与「老版本明文」。改格式必须同时改这个前缀。 */
    private static final String PREFIX = "enc1:";
    private static final int GCM_TAG_BITS = 128;
    private static final int GCM_IV_BYTES = 12;

    private final SharedPreferences prefs;

    public SecurePrefs(Context context, String name) {
        this.prefs = context.getApplicationContext()
                .getSharedPreferences(name, Context.MODE_PRIVATE);
    }

    /** 公用的底层 prefs（非敏感字段直接走它，省一次加解密）。 */
    public SharedPreferences raw() {
        return prefs;
    }

    /** 读敏感字段：自动识别密文/明文，解密失败返回默认值。 */
    public String getSecret(String key, String fallback) {
        String stored;
        try {
            stored = prefs.getString(key, null);
        } catch (Exception exc) {
            return fallback;
        }
        if (stored == null) return fallback;
        if (!stored.startsWith(PREFIX)) return stored;   // 老版本明文，原样返回
        String plain = decrypt(stored.substring(PREFIX.length()));
        return plain == null ? fallback : plain;
    }

    /** 写敏感字段：加密后落盘；加密不可用时退化明文（并已打警告）。 */
    public void putSecret(SharedPreferences.Editor editor, String key, String value) {
        if (editor == null) return;
        String plain = value == null ? "" : value;
        String cipher = encrypt(plain);
        if (cipher == null) {
            editor.putString(key, plain);
        } else {
            editor.putString(key, PREFIX + cipher);
        }
    }

    /** 当前是否已有 Keystore 密钥（只查不建，诊断页用）。 */
    public static boolean available() {
        return secretKey(false) != null;
    }

    /**
     * 确保 Keystore 里有可用密钥（没有就生成），返回是否可用。
     *
     * 迁移路径必须用这个而不是 {@link #available()}：
     * available() 是 create=false，首次运行时密钥还不存在，直接返回 false，
     * 迁移就被永久跳过了（这个坑实际踩过一次，升级后明文一直没转密文）。
     */
    public static boolean ensureAvailable() {
        return secretKey(true) != null;
    }

    private String encrypt(String plain) {
        SecretKey key = secretKey(true);
        if (key == null) return null;
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key);
            byte[] iv = cipher.getIV();
            byte[] body = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            byte[] joined = new byte[iv.length + body.length];
            System.arraycopy(iv, 0, joined, 0, iv.length);
            System.arraycopy(body, 0, joined, iv.length, body.length);
            return Base64.encodeToString(joined, Base64.NO_WRAP);
        } catch (Exception exc) {
            Log.w(TAG, "凭据加密失败，本字段按明文落盘：" + exc.getClass().getSimpleName());
            return null;
        }
    }

    private String decrypt(String base64) {
        SecretKey key = secretKey(false);
        if (key == null) return null;
        try {
            byte[] joined = Base64.decode(base64, Base64.NO_WRAP);
            if (joined.length <= GCM_IV_BYTES) return null;
            byte[] iv = new byte[GCM_IV_BYTES];
            byte[] body = new byte[joined.length - GCM_IV_BYTES];
            System.arraycopy(joined, 0, iv, 0, GCM_IV_BYTES);
            System.arraycopy(joined, GCM_IV_BYTES, body, 0, body.length);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_BITS, iv));
            return new String(cipher.doFinal(body), StandardCharsets.UTF_8);
        } catch (Exception exc) {
            // 密钥被系统重置 / 文件被篡改：当作没有，让用户重新登录，而不是崩掉。
            Log.w(TAG, "凭据解密失败：" + exc.getClass().getSimpleName());
            return null;
        }
    }

    /**
     * 取（必要时创建）Keystore 里的 AES 密钥。
     *
     * @param create true=没有就生成；false=只查（诊断用，不产生副作用）
     */
    private static SecretKey secretKey(boolean create) {
        try {
            KeyStore store = KeyStore.getInstance(ANDROID_KEYSTORE);
            store.load(null);
            if (store.containsAlias(KEY_ALIAS)) {
                java.security.Key key = store.getKey(KEY_ALIAS, null);
                if (key instanceof SecretKey) return (SecretKey) key;
            }
            if (!create) return null;
            KeyGenerator generator = KeyGenerator.getInstance(
                    KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE);
            generator.init(new KeyGenParameterSpec.Builder(KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    // 不用 setUserAuthenticationRequired：后台同步/开机恢复提醒时也要能解密，
                    // 要求每次解锁会把这些路径全部打断。
                    .build());
            return generator.generateKey();
        } catch (Exception exc) {
            Log.w(TAG, "Keystore 不可用：" + exc.getClass().getSimpleName() + ": " + exc.getMessage());
            return null;
        }
    }

    private SecurePrefs() {
        throw new AssertionError("no instances without context");
    }
}
