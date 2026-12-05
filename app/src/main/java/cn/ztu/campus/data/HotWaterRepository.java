package cn.ztu.campus.data;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

import cn.ztu.campus.net.HotWaterConfig;

/**
 * 热水控制核心。Activity 只提交开/关意图并展示这里返回的同一个 Result。
 *
 * <p>订单号在轮询前持久化；关水未确认时保留订单和关水入口；关水确认后，
 * 活动订单与待结算记录分开保存。这样杀进程、断网或页面重进都不会把
 * 「使用中」误判成可以再次开水。</p>
 *
 * <p>本类不依赖 Android，可通过内存 Store/Remote 做完整 JVM 状态机测试。</p>
 */
public final class HotWaterRepository {
    public enum State { IDLE, OPEN_PENDING, USING, CLOSE_PENDING, SETTLING, BUSY, OFFLINE, ERROR }
    public enum Action { OPEN, CLOSE, NONE }

    public static final class Result {
        public final State state;
        public final Action action;
        public final String message;
        public final Double consumptionYuan;

        Result(State state, Action action, String message, Double consumptionYuan) {
            this.state = state;
            this.action = action;
            this.message = message;
            this.consumptionYuan = consumptionYuan;
        }

        static Result of(State state, Action action, String message) {
            return new Result(state, action, message, null);
        }
    }

    /** 一条已发起关水、但仍需确认设备结果或消费金额的订单。 */
    public static final class PendingSettlement {
        public final String orderNo;
        public final long closedAtMillis;
        public final boolean closeAccepted;
        public final boolean closeConfirmed;
        public final Double consumptionYuan;

        public PendingSettlement(String orderNo, long closedAtMillis, boolean closeAccepted,
                                 boolean closeConfirmed, Double consumptionYuan) {
            this.orderNo = orderNo == null ? "" : orderNo.trim();
            this.closedAtMillis = closedAtMillis;
            this.closeAccepted = closeAccepted;
            this.closeConfirmed = closeConfirmed;
            this.consumptionYuan = consumptionYuan;
        }

        PendingSettlement confirmed() {
            return new PendingSettlement(orderNo, closedAtMillis, true, true, consumptionYuan);
        }

        public JSONObject toJson() {
            JSONObject json = new JSONObject();
            try {
                json.put("orderNo", orderNo);
                json.put("closedAtMillis", closedAtMillis);
                json.put("closeAccepted", closeAccepted);
                json.put("closeConfirmed", closeConfirmed);
                json.put("consumptionYuan", consumptionYuan == null
                        ? JSONObject.NULL : consumptionYuan);
            } catch (Exception ignored) {
                // org.json 的 put 在这些基本类型上不会失败。
            }
            return json;
        }

        public static PendingSettlement fromJson(JSONObject json) {
            if (json == null) return null;
            String orderNo = json.optString("orderNo", "").trim();
            if (orderNo.isEmpty()) return null;
            Double consumption = null;
            if (json.has("consumptionYuan") && !json.isNull("consumptionYuan")) {
                double value = json.optDouble("consumptionYuan", Double.NaN);
                if (Double.isFinite(value) && value >= 0) consumption = value;
            }
            return new PendingSettlement(orderNo, json.optLong("closedAtMillis", 0),
                    json.optBoolean("closeAccepted", false),
                    json.optBoolean("closeConfirmed", false), consumption);
        }
    }

    public interface Store {
        String loadOrderNo();
        long loadOrderStartedAt();
        void saveOpenedOrder(String orderNo, long startedAtMillis);
        boolean saveRecoveredOrder(String orderNo, long nowMillis);
        void clearOrderNo(long clearedAtMillis);
        List<PendingSettlement> loadPendingSettlements();
        void savePendingSettlement(PendingSettlement settlement);
        void removePendingSettlement(String orderNo);
    }

    public interface Remote {
        JSONObject status(HotWaterConfig config);
        JSONObject open(HotWaterConfig config);
        JSONObject openResult(HotWaterConfig config, String orderNo);
        JSONObject close(HotWaterConfig config, String orderNo);
        JSONObject closeResult(HotWaterConfig config, String orderNo);
        JSONObject consumeResult(HotWaterConfig config, String orderNo);
    }

    interface Clock { long now(); }
    interface Sleeper { void sleep(long millis) throws InterruptedException; }

    private final HotWaterConfig config;
    private final Store store;
    private final Remote remote;
    private final Clock clock;
    private final Sleeper sleeper;

    public HotWaterRepository(HotWaterConfig config, Store store, Remote remote) {
        this(config, store, remote, System::currentTimeMillis, Thread::sleep);
    }

    HotWaterRepository(HotWaterConfig config, Store store, Remote remote,
                       Clock clock, Sleeper sleeper) {
        this.config = config;
        this.store = store;
        this.remote = remote;
        this.clock = clock;
        this.sleeper = sleeper;
    }

    /** 刷新时先恢复待确认关水/消费结果，再读取服务端当前订单。 */
    public Result refresh() {
        try {
            reconcilePendingSettlements(true);
            return snapshot(remote.status(config));
        } catch (Exception failure) {
            return failure("状态查询失败，请稍后重试");
        }
    }

    /** 开水前必须先查当前订单，服务端已有订单时绝不重复开水。 */
    public Result open() {
        try {
            reconcilePendingSettlements(true);
            Result current = snapshot(remote.status(config));
            if (current.action != Action.OPEN) {
                return current;
            }
            JSONObject response = remote.open(config);
            if (!HotWaterPolicy.isAccepted(response)) {
                return failure(messageOr(response, "开水请求未被受理"));
            }
            String orderNo = HotWaterPolicy.orderNo(response);
            if (orderNo.isEmpty()) return failure("开水响应缺少订单号，请刷新状态");

            // 必须先落盘再轮询：轮询期间杀进程也不能丢掉关水所需的订单。
            store.saveOpenedOrder(orderNo, clock.now());
            for (int i = 0; i < 5; i++) {
                if (!pause(2000)) return using(orderNo, "开水结果确认中断，订单已保存");
                JSONObject result = remote.openResult(config, orderNo);
                if (HotWaterPolicy.isOpenConfirmed(result, orderNo)) {
                    return using(orderNo, "热水已打开");
                }
            }
            return new Result(State.OPEN_PENDING, Action.CLOSE,
                    "开水请求已受理，等待设备确认；订单已保存", null);
        } catch (Exception failure) {
            return failure("开水异常，请刷新状态后重试");
        }
    }

    /** 关水会重新从服务端恢复订单；未确认时绝不丢弃订单或改成开水按钮。 */
    public Result close() {
        try {
            String orderBeforeReconcile = store.loadOrderNo().trim();
            PendingSettlement pendingBefore = findPending(orderBeforeReconcile);
            if (pendingBefore == null) pendingBefore = latestUnconfirmedClose();
            // 这里先恢复关水确认，再由下面的 settleConfirmed 统一读取消费金额，
            // 避免对账阶段已清除记录，却无法把本次消费金额带回界面。
            reconcilePendingSettlements(false);
            if (pendingBefore != null) {
                PendingSettlement reconciled = findPending(pendingBefore.orderNo);
                if (reconciled == null) {
                    if (pendingBefore.orderNo.equals(store.loadOrderNo().trim())) {
                        store.clearOrderNo(clock.now());
                    }
                    return Result.of(State.IDLE, Action.OPEN, "热水已关闭，消费结果已同步");
                }
                if (reconciled.closeConfirmed) {
                    if (reconciled.orderNo.equals(store.loadOrderNo().trim())) {
                        store.clearOrderNo(clock.now());
                    }
                    return settleConfirmed(reconciled);
                }
            }
            JSONObject status = remote.status(config);
            if (HotWaterPolicy.isBusyByOther(status)) {
                store.clearOrderNo(clock.now());
                return Result.of(State.BUSY, Action.NONE, "已有他人正在使用这台设备，请稍后再试");
            }
            String serverOrder = HotWaterPolicy.orderNo(status);
            String cachedOrder = store.loadOrderNo().trim();
            String orderNo = !serverOrder.isEmpty() ? serverOrder : cachedOrder;
            PendingSettlement pending = findPending(orderNo);
            if (orderNo.isEmpty()) {
                PendingSettlement unconfirmed = latestUnconfirmedClose();
                if (unconfirmed != null) {
                    orderNo = unconfirmed.orderNo;
                    pending = unconfirmed;
                }
            }
            if (orderNo.isEmpty()) return failure("未找到可关闭的用水订单，请刷新状态");

            if (!serverOrder.isEmpty() && !serverOrder.equals(cachedOrder)) {
                boolean recovered = store.saveRecoveredOrder(serverOrder, clock.now());
                if (!recovered && pending == null) {
                    return Result.of(State.SETTLING, Action.NONE,
                            "正在同步上一次用水状态，请稍后刷新");
                }
            }
            if (pending != null && pending.closeConfirmed) {
                store.clearOrderNo(clock.now());
                return settleConfirmed(pending);
            }

            // 服务端明确无活动订单，而本机仍有缓存：设备可能已自动关水。
            // 不再发送一次无意义的开/关请求，转入消费结果恢复。
            if (serverOrder.isEmpty() && HotWaterPolicy.isConfirmed(status)) {
                PendingSettlement automatic = pending == null
                        ? new PendingSettlement(orderNo, clock.now(), true, true, null)
                        : pending.confirmed();
                store.savePendingSettlement(automatic);
                store.clearOrderNo(clock.now());
                return settleConfirmed(automatic);
            }

            JSONObject response = remote.close(config, orderNo);
            boolean accepted = HotWaterPolicy.isAccepted(response);
            boolean confirmed = false;
            if (accepted) {
                pending = new PendingSettlement(orderNo, clock.now(), true, false, null);
                // 受理后先持久化，再确认结果；这里不能清活动订单。
                store.savePendingSettlement(pending);
                if (cachedOrder.isEmpty()) store.saveOpenedOrder(orderNo, clock.now());
            } else {
                for (int i = 0; i < 5; i++) {
                    if (!pause(600)) break;
                    JSONObject result = remote.closeResult(config, orderNo);
                    if (HotWaterPolicy.isConfirmed(result)) {
                        accepted = true;
                        confirmed = true;
                        break;
                    }
                }
            }

            if (accepted && !confirmed) {
                confirmed = HotWaterPolicy.isConfirmed(remote.closeResult(config, orderNo));
            }
            if (confirmed) {
                pending = new PendingSettlement(orderNo, clock.now(), true, true, null);
                store.savePendingSettlement(pending);
                store.clearOrderNo(clock.now());
                return settleConfirmed(pending);
            }
            if (accepted) {
                return new Result(State.CLOSE_PENDING, Action.CLOSE,
                        "关水请求已受理，等待设备确认；订单已保留", null);
            }
            return new Result(State.USING, Action.CLOSE,
                    "关水结果尚未确认，请重试；订单已保留", null);
        } catch (Exception failure) {
            return failure("关水异常，订单仍保留，请重试");
        }
    }

    private Result snapshot(JSONObject status) {
        if (HotWaterPolicy.isBusyByOther(status)) {
            if (!store.loadOrderNo().trim().isEmpty()) store.clearOrderNo(clock.now());
            return Result.of(State.BUSY, Action.NONE, "已有他人正在使用这台设备，请稍后再试");
        }
        String cachedOrder = store.loadOrderNo().trim();
        if (HotWaterPolicy.isOffline(status)) {
            return Result.of(State.OFFLINE, Action.NONE,
                    cachedOrder.isEmpty() ? "热水器不在线，请确认供电和网络"
                            : "设备离线，订单已保留；恢复在线后可继续关水");
        }
        String serverOrder = HotWaterPolicy.orderNo(status);
        boolean recoveryRejected = false;
        if (!serverOrder.isEmpty()) {
            boolean recovered = serverOrder.equals(cachedOrder)
                    || store.saveRecoveredOrder(serverOrder, clock.now());
            if (recovered) {
                PendingSettlement pending = findPending(serverOrder);
                if (pending != null && !pending.closeConfirmed) {
                    return Result.of(State.CLOSE_PENDING, Action.CLOSE, "关水结果待确认，可重试关热水");
                }
                return using(serverOrder, cachedOrder.isEmpty()
                        ? "已恢复正在使用的订单，点击可关热水" : "热水使用中");
            }
            recoveryRejected = true;
        }

        String error = HotWaterPolicy.errorOf(status);
        if (error != null) {
            return new Result(State.ERROR, cachedOrder.isEmpty() ? Action.NONE : Action.CLOSE,
                    error, null);
        }
        if (!cachedOrder.isEmpty()) {
            PendingSettlement pending = findPending(cachedOrder);
            if (pending != null && pending.closeConfirmed) {
                store.clearOrderNo(clock.now());
                return settleConfirmed(pending);
            }
            if (pending != null) {
                return Result.of(State.CLOSE_PENDING, Action.CLOSE, "关水结果待确认，可重试关热水");
            }
            return using(cachedOrder, "已恢复本机订单；若设备已自动关水，点击后将核对结果");
        }
        PendingSettlement unconfirmed = latestUnconfirmedClose();
        if (unconfirmed != null) {
            return new Result(State.CLOSE_PENDING, Action.CLOSE,
                    "关水结果待确认，订单 " + unconfirmed.orderNo + " 已保留", null);
        }
        PendingSettlement settling = latestSettling();
        if (settling != null) {
            return Result.of(State.SETTLING, Action.OPEN, "热水已关闭，上一笔消费金额待同步");
        }
        if (recoveryRejected) {
            return Result.of(State.SETTLING, Action.NONE, "正在同步上一次用水状态，请稍后刷新");
        }
        return Result.of(State.IDLE, Action.OPEN, "设备空闲，可以开热水");
    }

    private Result settleConfirmed(PendingSettlement pending) {
        Double amount = completeConsumption(pending);
        if (amount != null) {
            String message = "热水已关闭，本次消费 " + formatYuan(amount) + " 元";
            return new Result(State.IDLE, Action.OPEN, message, amount);
        }
        return new Result(State.SETTLING, Action.OPEN,
                "热水已关闭，消费金额待同步", null);
    }

    /** 返回明确消费金额（包括 0）；null 表示仍需保留待结算记录。 */
    private Double completeConsumption(PendingSettlement pending) {
        if (pending == null) return null;
        if (pending.consumptionYuan != null) {
            store.removePendingSettlement(pending.orderNo);
            return pending.consumptionYuan;
        }
        JSONObject result = remote.consumeResult(config, pending.orderNo);
        Double amount = HotWaterPolicy.consumptionYuan(result);
        if (amount != null) {
            store.removePendingSettlement(pending.orderNo);
            return amount;
        }
        store.savePendingSettlement(pending);
        return null;
    }

    private void reconcilePendingSettlements(boolean resolveConsumption) {
        List<PendingSettlement> copy = new ArrayList<>(store.loadPendingSettlements());
        for (PendingSettlement original : copy) {
            PendingSettlement pending = original;
            if (!pending.closeConfirmed) {
                JSONObject close = remote.closeResult(config, pending.orderNo);
                if (HotWaterPolicy.isConfirmed(close)) {
                    pending = pending.confirmed();
                    store.savePendingSettlement(pending);
                }
            }
            if (pending.closeConfirmed) {
                if (pending.orderNo.equals(store.loadOrderNo().trim())) {
                    store.clearOrderNo(clock.now());
                }
                if (resolveConsumption) completeConsumption(pending);
            }
        }
    }

    private PendingSettlement findPending(String orderNo) {
        if (orderNo == null || orderNo.trim().isEmpty()) return null;
        for (PendingSettlement pending : store.loadPendingSettlements()) {
            if (orderNo.trim().equals(pending.orderNo)) return pending;
        }
        return null;
    }

    private PendingSettlement latestUnconfirmedClose() {
        PendingSettlement latest = null;
        for (PendingSettlement pending : store.loadPendingSettlements()) {
            if (!pending.closeConfirmed && (latest == null
                    || pending.closedAtMillis > latest.closedAtMillis)) latest = pending;
        }
        return latest;
    }

    private PendingSettlement latestSettling() {
        PendingSettlement latest = null;
        for (PendingSettlement pending : store.loadPendingSettlements()) {
            if (pending.closeConfirmed && pending.consumptionYuan == null
                    && (latest == null || pending.closedAtMillis > latest.closedAtMillis)) {
                latest = pending;
            }
        }
        return latest;
    }

    private Result using(String orderNo, String message) {
        return Result.of(State.USING, Action.CLOSE, message);
    }

    private Result failure(String fallback) {
        String orderNo = store.loadOrderNo().trim();
        PendingSettlement unconfirmed = latestUnconfirmedClose();
        Action action = !orderNo.isEmpty() || unconfirmed != null ? Action.CLOSE : Action.NONE;
        return Result.of(State.ERROR, action, fallback);
    }

    private boolean pause(long millis) throws InterruptedException {
        sleeper.sleep(millis);
        return !Thread.currentThread().isInterrupted();
    }

    private static String messageOr(JSONObject json, String fallback) {
        String error = HotWaterPolicy.errorOf(json);
        return error == null || error.isEmpty() ? fallback : error;
    }

    private static String formatYuan(double value) {
        return String.format(java.util.Locale.CHINA, "%.2f", value);
    }
}
