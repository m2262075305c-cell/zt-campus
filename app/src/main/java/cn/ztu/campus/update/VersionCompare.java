package cn.ztu.campus.update;

/**
 * 版本号比较（1.9.14）。
 *
 * 刻意做成**零 Android 依赖**的纯类：这样能进 tools/selftest 的 javac 编译范围，
 * 用 JUnit 把「字典序会得出错误结论」这类问题钉死。
 *
 * 反面教材：只要用 String.compareTo 比较 "1.9.9" 与 "1.9.10"，
 * 结果是 "1.9.9" 更大（因为 '9' > '1'），用户会永远收不到 1.9.10 的更新。
 */
public final class VersionCompare {

    private VersionCompare() {
    }

    /** `v1.9.14` / `release-1.9.14` / `1.9.14` 一律取出版本号部分。 */
    public static String normalize(String tag) {
        if (tag == null) return "";
        java.util.regex.Matcher m =
                java.util.regex.Pattern.compile("(\\d+(?:\\.\\d+)*)").matcher(tag);
        return m.find() ? m.group(1) : "";
    }

    /**
     * a 是否比 b 新。逐段按数字比较，段数不同时短的一侧补 0。
     */
    public static boolean isNewer(String a, String b) {
        if (a == null || a.isEmpty()) return false;
        if (b == null || b.isEmpty()) return true;
        String[] pa = a.split("\\.");
        String[] pb = b.split("\\.");
        int n = Math.max(pa.length, pb.length);
        for (int i = 0; i < n; i++) {
            int va = i < pa.length ? parseInt(pa[i]) : 0;
            int vb = i < pb.length ? parseInt(pb[i]) : 0;
            if (va != vb) return va > vb;
        }
        return false;
    }

    private static int parseInt(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (Exception ignored) {
            return 0;
        }
    }
}
