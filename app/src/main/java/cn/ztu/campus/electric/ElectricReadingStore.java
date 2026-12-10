package cn.ztu.campus.electric;

import android.content.Context;

import cn.ztu.campus.data.LocalStore;

/**
 * 保存「自动读取」抓到的电费数据。
 *
 * <p>为什么单独存一份，而不是写进 {@link ElectricSession}：
 * 这份数据来自<b>屏幕识别</b>，不是接口查询，来源和可信度不同。
 * 混在一起会让 UI 分不清「这是实时接口数据」还是「刚才屏幕上看到的数字」。
 *
 * <p>UI 必须明确标注来源与时间——用户看到「余额 25.50 元」时有权知道
 * 这是刚查的，还是昨天看屏幕记下的。
 */
public final class ElectricReadingStore {

    private static final String K_BALANCE = "electric_reading_balance";
    private static final String K_BATTERY = "electric_reading_battery";
    private static final String K_ROOM = "electric_reading_room";
    private static final String K_AT = "electric_reading_at";

    /** 手动录入（兜底方案）单独存一份，不与读屏结果互相覆盖。 */
    private static final String K_MANUAL_BALANCE = "electric_manual_balance";
    private static final String K_MANUAL_BATTERY = "electric_manual_battery";
    private static final String K_MANUAL_AT = "electric_manual_at";

    private final LocalStore store;

    public ElectricReadingStore(Context context) {
        this.store = new LocalStore(context);
    }

    /** 保存一次识别结果。只保存识别到的字段，识别不到的不覆盖已有值。 */
    public void save(Double balance, Double battery, String room) {
        if (balance != null) {
            store.putString(K_BALANCE, String.valueOf(balance));
        }
        if (battery != null) {
            store.putString(K_BATTERY, String.valueOf(battery));
        }
        if (room != null && !room.isEmpty()) {
            store.putString(K_ROOM, room);
        }
        store.putString(K_AT, String.valueOf(System.currentTimeMillis()));
    }

    public Double balance() {
        return parse(store.getString(K_BALANCE, ""));
    }

    public Double battery() {
        return parse(store.getString(K_BATTERY, ""));
    }

    public String room() {
        return store.getString(K_ROOM, "");
    }

    /** 读取时间（毫秒）；0 表示从未读取过。 */
    public long readAt() {
        String raw = store.getString(K_AT, "0");
        try {
            return Long.parseLong(raw.trim());
        } catch (Exception exc) {
            return 0L;
        }
    }

    public boolean hasReading() {
        return balance() != null;
    }

    // ------------------------------------------------------------------
    // 手动录入（兜底方案）
    //
    // 读屏在钉钉 H5 上可能永远拿不到文字，这条路径不依赖任何权限：
    // 用户照着自己看到的数字填一次，用于低余额提醒。
    // 与读屏结果分开存，UI 上各自标注来源，不会把两者混成一个数。
    // ------------------------------------------------------------------

    /** 保存一次手动录入。balance 为 null 时不写（保留旧值由调用方决定）。 */
    public void saveManual(Double balance, Double battery) {
        if (balance != null) {
            store.putString(K_MANUAL_BALANCE, String.valueOf(balance));
        }
        if (battery != null) {
            store.putString(K_MANUAL_BATTERY, String.valueOf(battery));
        }
        store.putString(K_MANUAL_AT, String.valueOf(System.currentTimeMillis()));
    }

    public Double manualBalance() {
        return parse(store.getString(K_MANUAL_BALANCE, ""));
    }

    public Double manualBattery() {
        return parse(store.getString(K_MANUAL_BATTERY, ""));
    }

    public long manualAt() {
        try {
            return Long.parseLong(store.getString(K_MANUAL_AT, "0").trim());
        } catch (Exception exc) {
            return 0L;
        }
    }

    public boolean hasManual() {
        return manualBalance() != null;
    }

    public String manualAtText() {
        long at = manualAt();
        if (at <= 0) return "";
        java.text.SimpleDateFormat fmt =
                new java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.CHINA);
        return fmt.format(new java.util.Date(at));
    }

    public void clearManual() {
        store.putString(K_MANUAL_BALANCE, "");
        store.putString(K_MANUAL_BATTERY, "");
        store.putString(K_MANUAL_AT, "0");
    }

    public void clear() {
        store.putString(K_BALANCE, "");
        store.putString(K_BATTERY, "");
        store.putString(K_ROOM, "");
        store.putString(K_AT, "0");
    }

    private static Double parse(String raw) {
        if (raw == null || raw.trim().isEmpty()) return null;
        try {
            return Double.parseDouble(raw.trim());
        } catch (Exception exc) {
            return null;
        }
    }

    /** 读取时间的人话描述，用于 UI 标注数据新鲜度。 */
    public String readAtText() {
        long at = readAt();
        if (at <= 0) return "";
        java.text.SimpleDateFormat fmt =
                new java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.CHINA);
        return fmt.format(new java.util.Date(at));
    }
}
