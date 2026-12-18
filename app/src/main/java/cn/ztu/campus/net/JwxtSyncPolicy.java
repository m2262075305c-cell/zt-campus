package cn.ztu.campus.net;

/** 教务同步频率策略（纯逻辑，可 JVM 测试）：日常轻量、完整同步各自独立的 TTL。 */
public final class JwxtSyncPolicy {
    /** 日常轻量同步（当前学期课表+考试）最小间隔。 */
    public static final long LIGHT_TTL_MS = 6L * 60 * 60 * 1000;
    /** 完整同步（历史学期+成绩+考试）最小间隔。 */
    public static final long FULL_TTL_MS = 24L * 60 * 60 * 1000;
    /** 失败后的短冷却，避免弱网下每次启动都重试。 */
    public static final long FAILURE_COOLDOWN_MS = 10L * 60 * 1000;

    private JwxtSyncPolicy() { }

    public static boolean shouldLight(long lastLightMs, long nowMs, boolean lastFailed) {
        long ttl = lastFailed ? FAILURE_COOLDOWN_MS : LIGHT_TTL_MS;
        return lastLightMs <= 0 || nowMs - lastLightMs >= ttl;
    }

    public static boolean shouldFull(long lastFullMs, long nowMs) {
        return lastFullMs <= 0 || nowMs - lastFullMs >= FULL_TTL_MS;
    }

    /** 保活间隔：45 分钟一次，远小于服务端常见的 30~60 分钟空闲失效。 */
    public static final long KEEP_ALIVE_INTERVAL_MS = 45L * 60 * 1000;

    /** 保活只在有会话且距上次保活超过间隔时执行。 */
    public static boolean shouldKeepAlive(long lastKeepAliveMs, long nowMs) {
        return nowMs - lastKeepAliveMs >= KEEP_ALIVE_INTERVAL_MS || lastKeepAliveMs <= 0;
    }
}
