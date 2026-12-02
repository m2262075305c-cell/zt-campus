package cn.ztu.campus.data;

import java.util.Locale;

/**
 * 热水设备二维码解析（纯逻辑，无 Android 依赖，可 JVM 单测）。
 *
 * <p>趣智校园设备码的两种来源：</p>
 * <ul>
 *   <li><b>二维码</b>：内容是逗号分隔的文本，形如
 *       {@code KLCXKJ-Water,<项目信息>,<设备码>}，取<b>最后一个字段</b>；</li>
 *   <li><b>蓝牙广播</b>：设备名含 {@code KLCXKJ-Water}，MAC 地址即设备码。</li>
 * </ul>
 *
 * <p>设备码本身固定为 <b>12 位十六进制</b>（大写，无分隔符）。
 * 手输时用户可能带冒号（{@code AA:BB:CC:DD:EE:FF}）或小写，统一归一化。</p>
 *
 * <p>唯一的服务端判据是 {@code GET /device/info/mac?macAddress=<code>}：
 * 只有它返回了数据，才说明这台设备真的存在且当前账号可用。</p>
 */
public final class QrCodeParser {
    /** 二维码首字段固定标识。 */
    public static final String QR_PREFIX = "KLCXKJ-Water";
    /** 蓝牙广播里也带这个名。 */
    public static final String BLE_NAME_HINT = "KLCXKJ-Water";

    /** 设备码：12 位十六进制。 */
    private static final int CODE_LENGTH = 12;

    private QrCodeParser() { }

    /**
     * 归一化设备码：去空白、去冒号/连字符、转大写。
     *
     * @return 合法则返回 12 位大写十六进制；否则返回 null
     */
    public static String normalizeSnCode(String raw) {
        if (raw == null) return null;
        String s = raw.trim().replace(":", "").replace("-", "").replace(" ", "");
        if (s.length() != CODE_LENGTH) return null;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            boolean hex = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
            if (!hex) return null;
        }
        return s.toUpperCase(Locale.ROOT);
    }

    /**
     * 解析二维码原文。
     *
     * <p>格式：{@code KLCXKJ-Water,<任意中间字段>,<设备码>}。
     * 中间字段可能包含逗号，所以取<b>最后一个</b>非空字段。</p>
     *
     * @return 合法设备码；不是本产品的码、字段不足、或末字段不是 12 位十六进制时返回 null
     */
    public static String parseSnCode(String rawValue) {
        if (rawValue == null) return null;
        String text = rawValue.trim();
        // 有些扫码器会在开头带 BOM
        if (!text.isEmpty() && text.charAt(0) == '\uFEFF') text = text.substring(1);
        if (text.isEmpty()) return null;

        String[] fields = text.split(",");
        if (fields.length < 3) {
            // 也接受「用户直接粘了一串设备码」的情况
            return normalizeSnCode(text);
        }
        if (!fields[0].trim().equalsIgnoreCase(QR_PREFIX)) return null;

        for (int i = fields.length - 1; i >= 1; i--) {
            String candidate = normalizeSnCode(fields[i]);
            if (candidate != null) return candidate;
        }
        return null;
    }

    /**
     * 蓝牙扫描判据：设备名包含 {@code KLCXKJ-Water} 且 MAC 可归一化。
     *
     * @return 可用的设备码；不匹配返回 null
     */
    public static String fromBleDevice(String deviceName, String macAddress) {
        if (deviceName == null || !deviceName.toLowerCase(Locale.ROOT)
                .contains(BLE_NAME_HINT.toLowerCase(Locale.ROOT))) {
            return null;
        }
        return normalizeSnCode(macAddress);
    }

    /** 展示用：AA:BB:CC:DD:EE:FF 这种分组，方便和机器上印的号对照。 */
    public static String formatForDisplay(String snCode) {
        String code = normalizeSnCode(snCode);
        if (code == null) return snCode == null ? "" : snCode;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < code.length(); i += 2) {
            if (i > 0) sb.append(':');
            sb.append(code, i, Math.min(i + 2, code.length()));
        }
        return sb.toString();
    }
}
