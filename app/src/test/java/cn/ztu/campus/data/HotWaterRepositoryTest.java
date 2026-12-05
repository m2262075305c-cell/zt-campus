package cn.ztu.campus.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

import cn.ztu.campus.net.HotWaterConfig;

import org.junit.Test;

/** 不访问网络的开关水状态机回归测试。 */
public class HotWaterRepositoryTest {

    @Test
    public void refreshRecoversServerOrderAndCloseUsesItAfterRestart() {
        FakeStore store = new FakeStore();
        FakeRemote remote = new FakeRemote();
        remote.status = obj("{\"success\":true,\"errorCode\":0,\"data\":{\"orderNo\":\"ORDER-A\"}}");
        HotWaterRepository.Result refreshed = repository(remote, store).refresh();
        assertEquals(HotWaterRepository.Action.CLOSE, refreshed.action);
        assertEquals("ORDER-A", store.orderNo);

        // 模拟 Activity 被杀后重建：内存里的 Repository 消失，但订单仍在 Store。
        remote.closeResponse = obj("{\"success\":true}");
        remote.closeResult = confirmed();
        remote.consumeResult = consumption("0.35");
        HotWaterRepository.Result closed = repository(remote, store).close();
        assertEquals("ORDER-A", remote.lastCloseOrder);
        assertEquals(0.35, closed.consumptionYuan, 0.0001);
        assertEquals("", store.orderNo);
        assertTrue(store.pending.isEmpty());
    }

    @Test
    public void openPersistsOrderBeforeUnconfirmedPollingFinishes() {
        FakeRemote remote = idleRemote();
        remote.openResponse = obj("{\"success\":true,\"data\":{\"orderNo\":\"ORDER-OPEN\"}}");
        HotWaterRepository.Result result = repository(remote, new FakeStore()).open();
        assertEquals(HotWaterRepository.State.OPEN_PENDING, result.state);
        assertEquals(HotWaterRepository.Action.CLOSE, result.action);
        assertEquals(1, remote.openCalls);
    }

    @Test
    public void openResultOrderIsAvailableEvenWhenProcessWasKilledDuringPolling() {
        FakeStore store = new FakeStore();
        FakeRemote remote = idleRemote();
        remote.openResponse = obj("{\"success\":true,\"data\":{\"orderNo\":\"ORDER-SAVED\"}}");
        repository(remote, store).open();
        assertEquals("ORDER-SAVED", store.orderNo);
        assertEquals(5, remote.openResultCalls);
    }

    @Test
    public void existingServerOrderNeverOpensAgain() {
        FakeStore store = new FakeStore();
        FakeRemote remote = new FakeRemote();
        remote.status = obj("{\"success\":true,\"errorCode\":0,\"data\":{\"orderNo\":\"ALREADY\"}}");
        HotWaterRepository.Result result = repository(remote, store).open();
        assertEquals(0, remote.openCalls);
        assertEquals(HotWaterRepository.Action.CLOSE, result.action);
        assertEquals("ALREADY", store.orderNo);
    }

    @Test
    public void acceptedButUnconfirmedCloseKeepsOrderAndStopAction() {
        FakeStore store = activeStore("ORDER-PENDING");
        FakeRemote remote = activeRemote("ORDER-PENDING");
        remote.closeResponse = obj("{\"success\":true}");
        remote.closeResult = obj("{\"success\":false,\"errorCode\":500}");
        HotWaterRepository.Result result = repository(remote, store).close();
        assertEquals(HotWaterRepository.State.CLOSE_PENDING, result.state);
        assertEquals(HotWaterRepository.Action.CLOSE, result.action);
        assertEquals("ORDER-PENDING", store.orderNo);
        assertEquals(1, store.pending.size());
        assertFalse(store.pending.get(0).closeConfirmed);
    }

    @Test
    public void rejectedCloseAlsoKeepsOrder() {
        FakeStore store = activeStore("ORDER-RETRY");
        FakeRemote remote = activeRemote("ORDER-RETRY");
        remote.closeResponse = obj("{\"success\":false,\"errorCode\":500}");
        HotWaterRepository.Result result = repository(remote, store).close();
        assertEquals(HotWaterRepository.Action.CLOSE, result.action);
        assertEquals("ORDER-RETRY", store.orderNo);
        assertEquals(5, remote.closeResultCalls);
    }

    @Test
    public void retryCloseDoesNotSendDuplicateWhenReconciliationAlreadyConfirmed() {
        FakeStore store = activeStore("ORDER-CONFIRMED");
        store.pending.add(new HotWaterRepository.PendingSettlement(
                "ORDER-CONFIRMED", 1, true, false, null));
        FakeRemote remote = activeRemote("ORDER-CONFIRMED");
        remote.closeResult = confirmed();
        remote.consumeResult = consumption("0.80");
        HotWaterRepository.Result result = repository(remote, store).close();
        assertEquals(0, remote.closeCalls);
        assertEquals(0.80, result.consumptionYuan, 0.0001);
        assertEquals("", store.orderNo);
        assertTrue(store.pending.isEmpty());
    }

    @Test
    public void confirmedCloseClearsActiveButKeepsUnknownSettlement() {
        FakeStore store = activeStore("ORDER-SETTLE");
        FakeRemote remote = activeRemote("ORDER-SETTLE");
        remote.closeResponse = obj("{\"success\":true}");
        remote.closeResult = confirmed();
        remote.consumeResult = confirmed();
        HotWaterRepository.Result result = repository(remote, store).close();
        assertEquals(HotWaterRepository.State.SETTLING, result.state);
        assertEquals("", store.orderNo);
        assertEquals(1, store.pending.size());
        assertTrue(store.pending.get(0).closeConfirmed);
    }

    @Test
    public void zeroConsumptionIsFinalAndNotDisplayedAsUnknown() {
        FakeStore store = activeStore("ORDER-ZERO");
        FakeRemote remote = activeRemote("ORDER-ZERO");
        remote.closeResponse = obj("{\"success\":true}");
        remote.closeResult = confirmed();
        remote.consumeResult = consumption("0");
        HotWaterRepository.Result result = repository(remote, store).close();
        assertEquals(0.0, result.consumptionYuan, 0.0001);
        assertEquals(HotWaterRepository.State.IDLE, result.state);
        assertTrue(store.pending.isEmpty());
    }

    @Test
    public void settlementContinuesOnLaterRefresh() {
        FakeStore store = new FakeStore();
        store.pending.add(new HotWaterRepository.PendingSettlement(
                "OLD-ORDER", 1, true, true, null));
        FakeRemote remote = idleRemote();
        remote.consumeResult = confirmed();
        HotWaterRepository.Result waiting = repository(remote, store).refresh();
        assertEquals(HotWaterRepository.State.SETTLING, waiting.state);
        assertEquals(1, store.pending.size());

        remote.consumeResult = consumption("1.25");
        HotWaterRepository.Result completed = repository(remote, store).refresh();
        assertEquals(HotWaterRepository.State.IDLE, completed.state);
        assertTrue(store.pending.isEmpty());
    }

    @Test
    public void serverConfirmedNoActiveOrderDoesNotSendRedundantClose() {
        FakeStore store = activeStore("AUTO-CLOSED");
        FakeRemote remote = idleRemote();
        remote.consumeResult = consumption("0.20");
        HotWaterRepository.Result result = repository(remote, store).close();
        assertEquals(0, remote.closeCalls);
        assertEquals("AUTO-CLOSED", remote.lastConsumeOrder);
        assertEquals("", store.orderNo);
    }

    @Test
    public void recentlyClearedOrderCannotBeResurrectedByStaleStatus() {
        FakeStore store = activeStore("STALE-ORDER");
        FakeRemote remote = activeRemote("STALE-ORDER");
        remote.closeResponse = obj("{\"success\":true}");
        remote.closeResult = confirmed();
        remote.consumeResult = consumption("0.10");
        repository(remote, store).close();

        HotWaterRepository.Result refreshed = repository(remote, store).refresh();
        assertEquals("", store.orderNo);
        assertEquals(HotWaterRepository.Action.NONE, refreshed.action);
        assertEquals(HotWaterRepository.State.SETTLING, refreshed.state);
        repository(remote, store).close();
        assertEquals(1, remote.closeCalls);
    }

    @Test
    public void busyByOtherCannotOpenOrClose() {
        FakeStore store = new FakeStore();
        FakeRemote remote = new FakeRemote();
        remote.status = obj("{\"success\":false,\"errorCode\":307,"
                + "\"errorMessage\":\"设备正在使用\",\"data\":{\"isOwner\":false}}");
        HotWaterRepository.Result result = repository(remote, store).open();
        assertEquals(HotWaterRepository.State.BUSY, result.state);
        assertEquals(HotWaterRepository.Action.NONE, result.action);
        assertEquals(0, remote.openCalls);
        assertEquals(0, remote.closeCalls);
    }

    @Test
    public void offlineDeviceDoesNotOpen() {
        FakeRemote remote = new FakeRemote();
        remote.status = obj("{\"success\":false,\"errorCode\":306,\"errorMessage\":\"设备不在线\"}");
        HotWaterRepository.Result result = repository(remote, new FakeStore()).open();
        assertEquals(HotWaterRepository.State.OFFLINE, result.state);
        assertEquals(0, remote.openCalls);
    }

    @Test
    public void failedOpenWithoutOrderDoesNotInventSession() {
        FakeStore store = new FakeStore();
        FakeRemote remote = idleRemote();
        remote.openResponse = obj("{\"success\":true}");
        HotWaterRepository.Result result = repository(remote, store).open();
        assertEquals(HotWaterRepository.Action.NONE, result.action);
        assertEquals("", store.orderNo);
    }

    private HotWaterRepository repository(FakeRemote remote, FakeStore store) {
        HotWaterConfig config = new HotWaterConfig();
        config.projectId = 1;
        config.userId = 2;
        config.accountId = 3;
        config.telephone = "13800000000";
        config.loginCode = "test-only";
        config.snCode = "A1B2C3D4E5F6";
        return new HotWaterRepository(config, store, remote, () -> 100_000L, millis -> { });
    }

    private static FakeRemote idleRemote() {
        FakeRemote remote = new FakeRemote();
        remote.status = confirmed();
        return remote;
    }

    private static FakeRemote activeRemote(String orderNo) {
        FakeRemote remote = new FakeRemote();
        remote.status = obj("{\"success\":true,\"errorCode\":0,\"data\":{\"orderNo\":\""
                + orderNo + "\"}}");
        return remote;
    }

    private static FakeStore activeStore(String orderNo) {
        FakeStore store = new FakeStore();
        store.orderNo = orderNo;
        store.startedAt = 1;
        return store;
    }

    private static JSONObject confirmed() {
        return obj("{\"success\":true,\"errorCode\":0,\"data\":{}}");
    }

    private static JSONObject consumption(String yuan) {
        return obj("{\"success\":true,\"errorCode\":0,\"data\":{\"consumeMoneyStr\":\""
                + yuan + "\"}}");
    }

    private static JSONObject obj(String json) {
        try {
            return new JSONObject(json);
        } catch (Exception e) {
            throw new IllegalArgumentException(e);
        }
    }

    private static final class FakeRemote implements HotWaterRepository.Remote {
        JSONObject status;
        JSONObject openResponse;
        JSONObject closeResponse;
        JSONObject closeResult;
        JSONObject consumeResult;
        int openCalls;
        int openResultCalls;
        int closeCalls;
        int closeResultCalls;
        String lastCloseOrder = "";
        String lastConsumeOrder = "";

        @Override public JSONObject status(HotWaterConfig config) { return status; }
        @Override public JSONObject open(HotWaterConfig config) {
            openCalls++;
            return openResponse;
        }
        @Override public JSONObject openResult(HotWaterConfig config, String orderNo) {
            openResultCalls++;
            return null;
        }
        @Override public JSONObject close(HotWaterConfig config, String orderNo) {
            closeCalls++;
            lastCloseOrder = orderNo;
            return closeResponse;
        }
        @Override public JSONObject closeResult(HotWaterConfig config, String orderNo) {
            closeResultCalls++;
            return closeResult;
        }
        @Override public JSONObject consumeResult(HotWaterConfig config, String orderNo) {
            lastConsumeOrder = orderNo;
            return consumeResult;
        }
    }

    private static final class FakeStore implements HotWaterRepository.Store {
        String orderNo = "";
        long startedAt;
        long clearedAt;
        String lastCleared = "";
        final List<HotWaterRepository.PendingSettlement> pending = new ArrayList<>();

        @Override public String loadOrderNo() { return orderNo; }
        @Override public long loadOrderStartedAt() { return startedAt; }
        @Override public void saveOpenedOrder(String value, long time) {
            orderNo = value;
            startedAt = time;
            clearedAt = 0;
            lastCleared = "";
        }
        @Override public boolean saveRecoveredOrder(String value, long now) {
            if (value.equals(orderNo)) return true;
            for (HotWaterRepository.PendingSettlement item : pending) {
                if (item.orderNo.equals(value)) return false;
            }
            if (value.equals(lastCleared) && now - clearedAt < 12_000L) return false;
            orderNo = value;
            startedAt = now;
            return true;
        }
        @Override public void clearOrderNo(long time) {
            lastCleared = orderNo;
            orderNo = "";
            startedAt = 0;
            clearedAt = time;
        }
        @Override public List<HotWaterRepository.PendingSettlement> loadPendingSettlements() {
            return new ArrayList<>(pending);
        }
        @Override public void savePendingSettlement(HotWaterRepository.PendingSettlement value) {
            pending.removeIf(item -> item.orderNo.equals(value.orderNo));
            pending.add(value);
        }
        @Override public void removePendingSettlement(String value) {
            pending.removeIf(item -> item.orderNo.equals(value));
        }
    }
}
