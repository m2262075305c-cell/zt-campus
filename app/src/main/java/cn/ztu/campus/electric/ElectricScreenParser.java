package cn.ztu.campus.electric;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 从屏幕文本里识别电费信息。
 *
 * <p><b>为什么需要它</b>：电费接口只认钉钉免登身份，而钉钉的登录态存在它自己
 * WebView 的私有存储里，App 无法读取（见 docs/YUKETANG.md 与 VALIDATION 相关章节）。
 * 让用户开 USB 调试、chrome://inspect、复制 token——那不是给普通用户用的。
 *
 * <p>所以改走无障碍读屏：用户在钉钉里打开电费页，App 读取屏幕上的文字，
 * 把余额抓下来。用户只需授权一次无障碍权限，之后全自动。
 *
 * <p><b>本类只做文本解析</b>，不碰 Android API，因此可以在 JVM 上单测。
 * 这是整个方案里最容易出错、也最该被测试覆盖的部分——屏幕上的文字顺序、
 * 格式都不受我们控制。
 *
 * <p><b>识别策略</b>：
 * <ol>
 *   <li>同一个文本节点里既有「余额」又有数字 → 直接取</li>
 *   <li>某个节点含「余额」，取它后面 1~3 个节点里第一个纯数字 → 这是常见的
 *       「标签一行、数值一行」布局</li>
 *   <li>数字必须在合理范围内（0 ~ 100000），避免把房间号、时间当成余额</li>
 * </ol>
 *
 * <p><b>绝不猜</b>：识别不到就返回 null，宁可让 UI 显示「未识别到」，
 * 也不能填一个看起来像余额的错数字——用户会据此判断要不要充值。
 */
public final class ElectricScreenParser {

    /** 余额上限。超过这个数基本是把房间号/学号当成余额了。 */
    private static final double MAX_REASONABLE = 100_000.0;

    /** 余额关键词。 */
    private static final String[] BALANCE_KEYS = {"余额", "剩余金额", "可用余额", "账户余额"};
    /** 电量关键词。 */
    private static final String[] BATTERY_KEYS = {"剩余电量", "电量"};
    /** 房间关键词。 */
    private static final String[] ROOM_KEYS = {"房间号", "房间", "宿舍"};

    /**
     * 匹配十进制数字，允许带千分位。
     *
     * <p><b>必须整体匹配连续数字</b>：早先写成 ``\d{1,3}(?:,\d{3})*`` 时，
     * 「余额：202514090116」只会匹配到前 3 位 ``202``，然后 202 < 上限被判为合法余额——
     * 把学号认成余额是灾难性的。现在用 ``[\d][\d,]*`` 吃下整串数字，
     * 再由 {@link #toReasonable} 按数值大小拒绝。
     */
    private static final Pattern NUMBER = Pattern.compile("[\\d][\\d,]*(?:\\.\\d+)?");

    /** 解析结果。字段为 null 表示没识别到。 */
    public static final class Result {
        public Double balance;
        public Double battery;
        public String room;

        public boolean hasAnything() {
            return balance != null || battery != null || room != null;
        }

        @Override
        public String toString() {
            return "balance=" + balance + " battery=" + battery + " room=" + room;
        }
    }

    private ElectricScreenParser() {
    }

    /**
     * 从一串屏幕文本里识别电费信息。
     *
     * @param texts 无障碍树里按先后顺序收集到的文本（已去掉 null 与空白）
     */
    public static Result parse(List<String> texts) {
        Result result = new Result();
        if (texts == null || texts.isEmpty()) return result;

        // 第一轮：同一节点里既有标签又有数字
        for (String raw : texts) {
            if (raw == null) continue;
            String text = raw.trim();
            if (text.isEmpty()) continue;

            if (result.balance == null && containsAny(text, BALANCE_KEYS)) {
                Double value = extractNumber(text, true);
                if (value != null) result.balance = value;
            }
            if (result.battery == null && containsAny(text, BATTERY_KEYS)) {
                Double value = extractNumber(text, false);
                if (value != null) result.battery = value;
            }
        }

        // 第二轮：标签与数值分开的布局，取标签后面紧邻的数字节点
        if (result.balance == null) {
            result.balance = valueAfterKey(texts, BALANCE_KEYS, true);
        }
        if (result.battery == null) {
            result.battery = valueAfterKey(texts, BATTERY_KEYS, false);
        }

        // 房间号：优先带「房间」字样的短文本
        for (String raw : texts) {
            if (raw == null) continue;
            String text = raw.trim();
            if (text.isEmpty() || text.length() > 24) continue;
            if (containsAny(text, ROOM_KEYS) && hasDigit(text)) {
                result.room = text;
                break;
            }
        }

        return result;
    }

    /**
     * 找「标签节点」后面紧跟的数值节点。
     *
     * <p>只往后看 3 个节点：再远就会跨到别的字段（比如从「余额」跳到「电价」）。
     */
    private static Double valueAfterKey(List<String> texts, String[] keys, boolean isMoney) {
        for (int i = 0; i < texts.size(); i++) {
            String text = texts.get(i);
            if (text == null) continue;
            String label = text.trim();
            if (label.isEmpty() || !containsAny(label, keys)) continue;
            // 标签本身就带数字的情况第一轮已处理，这里只找纯数值邻居
            if (extractNumber(label, isMoney) != null) continue;

            for (int j = i + 1; j < Math.min(i + 4, texts.size()); j++) {
                String next = texts.get(j);
                if (next == null) continue;
                String candidate = next.trim();
                if (candidate.isEmpty()) continue;
                // 邻居又是个标签，说明这一项没有数值，跳出
                if (containsAny(candidate, BALANCE_KEYS)
                        || containsAny(candidate, BATTERY_KEYS)
                        || containsAny(candidate, ROOM_KEYS)) {
                    break;
                }
                Double value = parsePlainNumber(candidate, isMoney);
                if (value != null) return value;
                // 邻居不是「纯数值 + 可选单位」就停下。
                // 例如 ["余额", "电价", "0.50"]：这里必须 break 而不是继续，
                // 否则会把下一项电价的 0.50 当成余额。
                // 宁可漏认，也不能把别的字段认成余额。
                break;
            }
        }
        return null;
    }

    /** 从一个可能混有中文的文本里抽数字。 */
    private static Double extractNumber(String text, boolean isMoney) {
        Matcher matcher = NUMBER.matcher(text);
        while (matcher.find()) {
            Double value = toReasonable(matcher.group(0), isMoney);
            if (value != null) return value;
        }
        return null;
    }

    /** 整段文本就是一个数字（允许带单位）。 */
    private static Double parsePlainNumber(String text, boolean isMoney) {
        String trimmed = text.trim();
        // 只接受「数字 + 可选单位」的形式，避免把「3 号楼 302」当成余额
        if (!trimmed.matches("^[¥￥]?\\s*\\d{1,3}(?:,\\d{3})*(?:\\.\\d+)?\\s*(?:元|度|kWh|KWH|kwh)?$")) {
            return null;
        }
        Matcher matcher = NUMBER.matcher(trimmed);
        if (!matcher.find()) return null;
        return toReasonable(matcher.group(0), isMoney);
    }

    private static Double toReasonable(String raw, boolean isMoney) {
        try {
            double value = Double.parseDouble(raw.replace(",", ""));
            if (value < 0 || value > MAX_REASONABLE) return null;
            // 电量的整数部分通常不会超过 100000，余额同理；这里不再额外收紧，
            // 避免把小额余额（0.05 元）误判掉
            return value;
        } catch (Exception exc) {
            return null;
        }
    }

    private static boolean containsAny(String text, String[] keys) {
        for (String key : keys) {
            if (text.contains(key)) return true;
        }
        return false;
    }

    private static boolean hasDigit(String text) {
        for (int i = 0; i < text.length(); i++) {
            if (Character.isDigit(text.charAt(i))) return true;
        }
        return false;
    }

    /**
     * 判断这串文本像不像电费页。
     *
     * <p>用来避免在钉钉的其它页面上瞎抓数字。要求同时出现「余额/电量」这类词
     * 和「元/度」这类单位，或者出现明确的电费字样。
     */
    public static boolean looksLikeElectricPage(List<String> texts) {
        if (texts == null || texts.isEmpty()) return false;
        boolean hasKeyword = false;
        boolean hasUnit = false;
        for (String raw : texts) {
            if (raw == null) continue;
            String text = raw.trim();
            if (text.isEmpty()) continue;
            if (text.contains("电费") || text.contains("用电") || text.contains("电控")) {
                hasKeyword = true;
            }
            if (containsAny(text, BALANCE_KEYS) || containsAny(text, BATTERY_KEYS)) {
                hasKeyword = true;
            }
            if (text.contains("元") || text.contains("度") || text.contains("kWh")) {
                hasUnit = true;
            }
        }
        return hasKeyword && hasUnit;
    }

    /** 清洗文本列表：去掉 null 与空白，保留顺序。 */
    public static List<String> clean(List<String> raw) {
        List<String> result = new ArrayList<>();
        if (raw == null) return result;
        for (String item : raw) {
            if (item == null) continue;
            String text = item.trim();
            if (!text.isEmpty()) result.add(text);
        }
        return result;
    }
}
