package cn.ztu.campus.data;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

import cn.ztu.campus.net.HotWaterConfig;

/** 按账号 + 项目 + 设备隔离的订单与待结算存储。 */
public final class HotWaterSessionStore implements HotWaterRepository.Store {
    private static final String PREFS = "hot_water_sessions";
    private static final Object LOCK = new Object();
    private static final long RECOVERY_GRACE_MS = 12_000L;
    private static final int MAX_PENDING = 10;

    private final SharedPreferences prefs;
    private final String prefix;

    /** 用户明确选择“重置所有数据”时清除全部账号和设备的本地订单状态。 */
    public static void clearAll(Context context) {
        synchronized (LOCK) {
            context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit().clear().commit();
        }
    }

    public HotWaterSessionStore(Context context, HotWaterConfig config) {
        prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String sn = config.snCode == null ? "" : config.snCode.trim().toUpperCase(java.util.Locale.ROOT);
        prefix = "p" + config.projectId + "_u" + config.userId + "_a" + config.accountId
                + "_s" + sn + ".";
    }

    @Override public String loadOrderNo() {
        synchronized (LOCK) { return prefs.getString(prefix + "orderNo", "").trim(); }
    }

    @Override public long loadOrderStartedAt() {
        synchronized (LOCK) { return prefs.getLong(prefix + "startedAt", 0L); }
    }

    @Override public void saveOpenedOrder(String orderNo, long startedAtMillis) {
        if (orderNo == null || orderNo.trim().isEmpty()) return;
        synchronized (LOCK) {
            prefs.edit()
                    .putString(prefix + "orderNo", orderNo.trim())
                    .putLong(prefix + "startedAt", startedAtMillis)
                    .putLong(prefix + "clearedAt", 0L)
                    .remove(prefix + "lastClearedOrder")
                    .commit();
        }
    }

    @Override public boolean saveRecoveredOrder(String orderNo, long nowMillis) {
        if (orderNo == null || orderNo.trim().isEmpty()) return false;
        String order = orderNo.trim();
        synchronized (LOCK) {
            if (order.equals(loadOrderNo())) return true;
            for (HotWaterRepository.PendingSettlement pending : loadPendingSettlements()) {
                if (order.equals(pending.orderNo)) return false;
            }
            long clearedAt = prefs.getLong(prefix + "clearedAt", 0L);
            String lastCleared = prefs.getString(prefix + "lastClearedOrder", "");
            if (order.equals(lastCleared) && nowMillis - clearedAt >= 0
                    && nowMillis - clearedAt < RECOVERY_GRACE_MS) return false;
            prefs.edit().putString(prefix + "orderNo", order)
                    .putLong(prefix + "startedAt", nowMillis).commit();
            return true;
        }
    }

    @Override public void clearOrderNo(long clearedAtMillis) {
        synchronized (LOCK) {
            String order = loadOrderNo();
            prefs.edit().remove(prefix + "orderNo").remove(prefix + "startedAt")
                    .putLong(prefix + "clearedAt", clearedAtMillis)
                    .putString(prefix + "lastClearedOrder", order).commit();
        }
    }

    @Override public List<HotWaterRepository.PendingSettlement> loadPendingSettlements() {
        synchronized (LOCK) {
            List<HotWaterRepository.PendingSettlement> result = new ArrayList<>();
            try {
                JSONArray array = new JSONArray(prefs.getString(prefix + "pending", "[]"));
                for (int i = 0; i < array.length(); i++) {
                    HotWaterRepository.PendingSettlement pending =
                            HotWaterRepository.PendingSettlement.fromJson(array.optJSONObject(i));
                    if (pending != null) result.add(pending);
                }
            } catch (Exception ignored) {
                // 损坏的单条本地状态不能影响账号配置和其它设备。
            }
            return result;
        }
    }

    @Override public void savePendingSettlement(HotWaterRepository.PendingSettlement settlement) {
        if (settlement == null || settlement.orderNo.isEmpty()) return;
        synchronized (LOCK) {
            List<HotWaterRepository.PendingSettlement> all = loadPendingSettlements();
            List<HotWaterRepository.PendingSettlement> kept = new ArrayList<>();
            for (HotWaterRepository.PendingSettlement item : all) {
                if (!settlement.orderNo.equals(item.orderNo)) kept.add(item);
            }
            kept.add(settlement);
            if (kept.size() > MAX_PENDING) kept = kept.subList(kept.size() - MAX_PENDING, kept.size());
            JSONArray array = new JSONArray();
            for (HotWaterRepository.PendingSettlement item : kept) array.put(item.toJson());
            prefs.edit().putString(prefix + "pending", array.toString()).commit();
        }
    }

    @Override public void removePendingSettlement(String orderNo) {
        synchronized (LOCK) {
            List<HotWaterRepository.PendingSettlement> all = loadPendingSettlements();
            JSONArray array = new JSONArray();
            for (HotWaterRepository.PendingSettlement item : all) {
                if (!item.orderNo.equals(orderNo)) array.put(item.toJson());
            }
            prefs.edit().putString(prefix + "pending", array.toString()).commit();
        }
    }
}
