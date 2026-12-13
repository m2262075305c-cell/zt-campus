package cn.ztu.campus.data;

/**
 * 移动平台会话静默续期的纯判定逻辑（无 Android 依赖，JVM 可测）。
 *
 * 背景：移动平台会话数小时即失效，失效后业务接口返回 1000（用户未登录）；
 * 0006 表示密文/会话无效，未登录时 api/* 也统一返回它。命中这两类 code 且
 * 本机存了加密密码时，可以用保存的账号密码自动重新登录一次并重试原请求，
 * 用户无感知。教务（CAS）会话不适用——教务密码从不落盘。
 *
 * 两个节流参数：
 *  - {@link #DEFAULT_FRESH_MS}：续期成功后这段窗口内的并发请求直接复用新会话，
 *    避免启动时多个接口同时命中过期而并发打登录；
 *  - {@link #DEFAULT_COOLDOWN_MS}：一次续期尝试后这段时间内不再发起下一次，
 *    防止密码已改等场景下反复撞登录接口。
 */
public final class SessionRenewalPolicy {
    private SessionRenewalPolicy() { }

    /** 续期成功后并发请求直接复用的窗口。 */
    public static final long DEFAULT_FRESH_MS = 30_000L;
    /** 两次续期尝试之间的最小间隔。 */
    public static final long DEFAULT_COOLDOWN_MS = 60_000L;

    /** 服务端表示「会话失效」的 code：1000 用户未登录；0006 会话/密文无效。 */
    public static boolean isSessionExpired(String code) {
        return "1000".equals(code) || "0006".equals(code);
    }

    /** 是否允许尝试续期：开关开、有账号、有已存密码、设备密钥可用。 */
    public static boolean canAttempt(boolean enabled, boolean hasAccount,
                                     boolean hasPassword, boolean hasDeviceKey) {
        return enabled && hasAccount && hasPassword && hasDeviceKey;
    }

    /** 距上次尝试已过冷却期才允许再次发起；从未尝试过（lastAttemptMs<=0）直接允许。 */
    public static boolean cooldownElapsed(long nowMs, long lastAttemptMs, long cooldownMs) {
        if (cooldownMs < 0) return false;
        if (lastAttemptMs <= 0) return true;
        return nowMs - lastAttemptMs >= cooldownMs;
    }

    /** 刚续期成功的会话在 freshMs 内视为新鲜，直接复用、不再登录。 */
    public static boolean isFresh(long nowMs, long lastSuccessMs, long freshMs) {
        if (freshMs < 0) return false;
        return lastSuccessMs > 0 && nowMs - lastSuccessMs < freshMs;
    }
}
