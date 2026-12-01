package cn.ztu.campus.net;

import android.text.TextUtils;

import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;

/**
 * 设备密钥握手（对应原版 GetKeyUtil / SecretUtil 的真实实现）。
 *
 * 流程：
 *   ① GET  {BASE}/open/security/asym/key     头 Asym-Key: public、AppType: ydxy
 *      → data = Base64(X509 SPKI)，本校实例为 1024 位 RSA
 *   ② sk = Base64(16 字节随机值)
 *   ③ POST {BASE}/open/security/asym/key     头 Asym-Key: private、AppType: ydxy、
 *                                          Content-Type: text/plain     ← 这一步是成败关键
 *      body = Base64( RSA/ECB/PKCS1Padding( {"sk":"…"} 的 UTF-8 字节 ) )
 *      注：原版在 Gson 之后套了一层 Base64 又立刻 decodeBase64 回来，等价于直接用 JSON 字节。
 *   ④ data = AES/ECB/PKCS5_decrypt(响应 data, sk) → onlyCode
 *
 * 成功后：Unique-Code = onlyCode，AES 密钥 = sk。服务端会把这对值绑定在该设备上。
 */
public final class Handshake {

    /** 握手结果。 */
    public static final class Outcome {
        public final boolean ok;
        public final String onlyCode;
        public final String aesKeyBase64;
        public final String detail;
        public final String raw;

        Outcome(boolean ok, String onlyCode, String aesKeyBase64, String detail, String raw) {
            this.ok = ok;
            this.onlyCode = onlyCode;
            this.aesKeyBase64 = aesKeyBase64;
            this.detail = detail;
            this.raw = raw;
        }
    }

    private Handshake() {
    }

    public static Outcome run(ApiClient client) {
        try {
            ApiResult pub = client.getRaw(cn.ztu.campus.security.SecureStrings.s(7),
                    ApiClient.headers("Asym-Key", "public", "AppType", "ydxy"));
            if (pub.code == null || !"0".equals(pub.code) || TextUtils.isEmpty(pub.data)) {
                return new Outcome(false, null, null,
                        "取公钥失败：HTTP " + pub.status + " code=" + pub.code + " msg=" + pub.msg, pub.raw);
            }
            PublicKey publicKey = loadPublicKey(pub.data);

            byte[] skBytes = new byte[16];
            new SecureRandom().nextBytes(skBytes);
            String skBase64 = Base64.getEncoder().encodeToString(skBytes);

            String plain = "{\"sk\":\"" + skBase64 + "\"}";
            String body = Base64.getEncoder().encodeToString(rsaEncrypt(publicKey, plain.getBytes(StandardCharsets.UTF_8)));

            ApiResult uploaded = client.postRaw(cn.ztu.campus.security.SecureStrings.s(7), body,
                    ApiClient.headers("Asym-Key", "private", "AppType", "ydxy"), "text/plain");
            if (uploaded.code == null || !"0".equals(uploaded.code)) {
                return new Outcome(false, null, skBase64,
                        "上传密钥失败：HTTP " + uploaded.status + " code=" + uploaded.code + " msg=" + uploaded.msg,
                        uploaded.raw);
            }
            if (TextUtils.isEmpty(uploaded.data)) {
                return new Outcome(false, null, skBase64, "上传成功但没有返回 data", uploaded.raw);
            }

            String onlyCode = aesDecrypt(skBytes, uploaded.data.trim());
            if (TextUtils.isEmpty(onlyCode) || onlyCode.length() < 8) {
                return new Outcome(false, null, skBase64, "onlyCode 解密结果不合法：" + onlyCode, uploaded.raw);
            }
            return new Outcome(true, onlyCode.trim(), skBase64,
                    "握手成功：onlyCode=" + onlyCode.trim(), uploaded.raw);
        } catch (Exception exc) {
            return new Outcome(false, null, null,
                    "握手异常：" + exc.getClass().getSimpleName() + ": " + exc.getMessage(), null);
        }
    }

    /** 握手结果写回配置：Unique-Code + AES 密钥 + 开启加密。 */
    public static void apply(ApiConfig config, Outcome outcome) {
        if (config == null || outcome == null || !outcome.ok) return;
        config.uniqueCode = outcome.onlyCode;
        config.aesKeyBase64 = outcome.aesKeyBase64;
        config.useEncryption = true;
        config.accessToken = "";
        config.save();
    }

    private static PublicKey loadPublicKey(String base64Der) throws Exception {
        byte[] der = Base64.getDecoder().decode(base64Der.trim());
        return KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(der));
    }

    /** 与客户端一致：1024 位密钥按 117 字节分块，RSA/ECB/PKCS1Padding。 */
    private static byte[] rsaEncrypt(PublicKey key, byte[] plain) throws Exception {
        Cipher cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding");
        cipher.init(Cipher.ENCRYPT_MODE, key);
        int block = Math.max(1, ((java.security.interfaces.RSAPublicKey) key).getModulus().bitLength() / 8 - 11);
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        for (int i = 0; i < plain.length; i += block) {
            out.write(cipher.doFinal(plain, i, Math.min(block, plain.length - i)));
        }
        return out.toByteArray();
    }

    private static String aesDecrypt(byte[] key, String base64) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/ECB/PKCS5Padding");
        cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"));
        byte[] plain = cipher.doFinal(Base64.getDecoder().decode(base64));
        return new String(plain, StandardCharsets.UTF_8);
    }

    /** 供诊断页展示服务端返回的原始报文。 */
    public static String describe(Outcome outcome) {
        if (outcome == null) return "(null)";
        StringBuilder sb = new StringBuilder(outcome.detail == null ? "" : outcome.detail);
        if (!TextUtils.isEmpty(outcome.raw)) sb.append("\n    原始：").append(outcome.raw);
        return sb.toString();
    }

    /** 便捷解析：把服务端 data 里可能嵌套的 JSON 打平，供调试。 */
    public static String preview(String data) {
        if (TextUtils.isEmpty(data)) return "";
        try {
            return new JSONObject(data).toString();
        } catch (Exception ignored) {
            return data;
        }
    }
}