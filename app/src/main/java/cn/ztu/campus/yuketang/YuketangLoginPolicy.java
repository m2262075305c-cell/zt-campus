package cn.ztu.campus.yuketang;

/** 雨课堂账号登录的本地输入校验。密码和验证码不会在这里留存。 */
public final class YuketangLoginPolicy {
    private YuketangLoginPolicy() {
    }

    public static boolean isPhone(String value) {
        return value != null && value.trim().matches("^1[0-9]{10}$");
    }

    public static boolean isEmail(String value) {
        return value != null && value.trim().matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    }

    public static boolean isAccount(String value) {
        return isPhone(value) || isEmail(value);
    }

    public static boolean isSmsCode(String value) {
        return value != null && value.trim().matches("^[0-9]{6}$");
    }

    /** 雨课堂 App 协议：1=手机号密码，2=邮箱密码，3=手机验证码。 */
    public static int passwordLoginType(String account) {
        return isEmail(account) ? 2 : 1;
    }
}
