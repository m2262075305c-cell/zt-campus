package cn.ztu.campus.data;

/** 登录页短信输入与倒计时文案（纯逻辑）。 */
public final class LoginInputPolicy {
    private LoginInputPolicy() { }

    public static boolean isPhone(String value) {
        if (value == null) return false;
        String phone = value.trim();
        return phone.matches("1\\d{10}");
    }

    public static boolean isSmsCode(String value) {
        return value != null && value.trim().matches("\\d{4,8}");
    }

    public static int remainingSeconds(long nowMs, long cooldownUntilMs) {
        if (cooldownUntilMs <= nowMs) return 0;
        return (int) Math.ceil((cooldownUntilMs - nowMs) / 1000.0);
    }

    public static String sendButtonText(int seconds) {
        return seconds > 0 ? seconds + " 秒后重发" : "获取验证码";
    }
}
