package cn.ztu.campus.data;

/**
 * 诊断输出用的敏感值打码（1.9.5）。
 *
 * 诊断页与日志要能判断「有没有值、多长、是不是同一把」，但**不能**把凭据原文写出来：
 * AES 密钥能解开全部会话报文，会话密钥能直接冒用身份。这里统一成
 * {@code 前4…后2(24B)} 形态——保留可辨识度，去掉可利用性。
 */
public final class SecretMask {
    private SecretMask() {
    }

    /** 打码任意敏感串；空值返回 {@code (空)}。 */
    public static String of(String secret) {
        if (secret == null || secret.trim().isEmpty()) return "(空)";
        String value = secret.trim();
        int bytes = value.getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
        if (value.length() <= 8) {
            // 太短就完全不露，露出来等于全露。
            return "***( " + bytes + "B)";
        }
        return value.substring(0, 4) + "…" + value.substring(value.length() - 2)
                + "(" + bytes + "B)";
    }
}
