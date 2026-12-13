package cn.ztu.campus.net;

import cn.ztu.campus.data.SessionRenewalPolicy;

/**
 * 移动平台会话静默续期协调器（1.9.49）。
 *
 * 触发点：{@link ApiClient} 发现业务接口返回 1000/0006（见
 * {@link SessionRenewalPolicy#isSessionExpired}）时调用 {@link #tryRenew(ApiConfig)}，
 * 成功后由调用方原样重试一次请求。
 *
 * 行为约束：
 * <ul>
 *   <li>单飞：静态锁保证同一时刻只有一次续期，并发线程排队后走「新鲜窗口」直接复用；</li>
 *   <li>冷却：每次尝试（无论成败）都记录时间，{@link SessionRenewalPolicy#DEFAULT_COOLDOWN_MS}
 *       内不再发起，密码已改等场景下不会反复撞登录接口；</li>
 *   <li>无凭据即拒：用户未勾选自动续期、已退出登录（密码已随会话清除）时直接返回 false，
 *       界面维持原有「未登录」提示，不伪造任何状态；</li>
 *   <li>只覆盖移动平台会话；教务（CAS）会话不续——教务密码从不落盘。</li>
 * </ul>
 */
public final class SessionRenewer {
    private static final Object LOCK = new Object();
    private static long lastAttemptMs;
    private static long lastSuccessMs;
    /** 最近一次续期拿到的会话，供「新鲜窗口」内的并发调用方就地换用。 */
    private static Session lastSession;

    private SessionRenewer() { }

    /**
     * 尝试用已存凭据重新登录并刷新传入的配置对象。
     *
     * @return true 表示 config 里的会话已是新的（本次刚登录，或另一线程刚登录并复用），
     *         调用方应重试原请求；false 表示无法续期，按原来的未登录流程处理。
     */
    public static boolean tryRenew(ApiConfig config) {
        if (config == null) return false;
        synchronized (LOCK) {
            long now = System.currentTimeMillis();
            // 另一线程刚刚续期成功：直接把新会话换给这个 config，不再打登录接口。
            if (SessionRenewalPolicy.isFresh(now, lastSuccessMs,
                    SessionRenewalPolicy.DEFAULT_FRESH_MS) && lastSession != null) {
                config.applySession(lastSession);
                return true;
            }
            if (!config.canAutoRelogin()) return false;
            if (!SessionRenewalPolicy.cooldownElapsed(now, lastAttemptMs,
                    SessionRenewalPolicy.DEFAULT_COOLDOWN_MS)) {
                return false;
            }
            lastAttemptMs = now;
        }

        // 登录本身走网络，放到锁外，避免阻塞其他只想读新鲜窗口的线程。
        // 竞争后果只是同一窗口内可能多打一次登录，服务端允许，代价可接受。
        ApiClient client = new ApiClient(config).suppressingRenewal();
        SchoolApi api = new SchoolApi(client);
        ApiResult result = api.loginAndCapture(config, config.sessionUserId,
                config.loginPassword, config.schoolId);
        Session session = SchoolApi.parseSession(result);
        if (session == null || session.sessionKey == null || session.sessionKey.isEmpty()) {
            return false;
        }
        synchronized (LOCK) {
            lastSuccessMs = System.currentTimeMillis();
            lastSession = session;
        }
        // loginAndCapture 已成功时会 applySession+save；这里显式再确认一次，兜底字段缺失路径。
        if (!session.sessionKey.equals(config.sessionKey)) {
            config.applySession(session);
        }
        android.util.Log.i("ZTC-Session", "移动平台会话已静默续期");
        return true;
    }

    /** 退出登录等场景调用：清掉内存里的新鲜窗口，避免把上一个账号的会话续给下一个。 */
    public static void reset() {
        synchronized (LOCK) {
            lastAttemptMs = 0L;
            lastSuccessMs = 0L;
            lastSession = null;
        }
    }
}
