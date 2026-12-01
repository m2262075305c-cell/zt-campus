package cn.ztu.campus.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** termParams「每个学期一条」必须按当前学期取，不能后值覆盖前值（B-2）。 */
public class TermPolicyTest {

    private static TermPolicy policy(String xn, String xq, String dqxq, int max) {
        return new TermPolicy(xn, xq, dqxq, max, true);
    }

    @Test
    public void 按学年加学期精确匹配当前学期那条() {
        List<TermPolicy> items = Arrays.asList(
                policy("2025-2026", "1", "1", 12),
                policy("2026-2027", "2", "2", 19),
                policy("2026-2027", "1", "1", 30));
        // 当前是 2026-2027-1：应取第 3 条（30），而不是最后一条（19 那条在前面也不覆盖）。
        assertEquals(2, TermPolicy.pickIndex(items, "2026-2027", "1"));
    }

    @Test
    public void 后值覆盖前值的情况下最后一条是别的学期不能再被采用() {
        List<TermPolicy> items = Arrays.asList(
                policy("2026-2027", "1", "1", 19),
                policy("2026-2027", "2", "2", 5));
        int index = TermPolicy.pickIndex(items, "2026-2027", "1");
        assertTrue(index >= 0);
        assertEquals(19, items.get(index).maxCustomCourses);
    }

    @Test
    public void 学年缺失时按学期序号匹配() {
        List<TermPolicy> items = Arrays.asList(
                policy("", "", "1", 8),
                policy("", "", "2", 19));
        assertEquals(1, TermPolicy.pickIndex(items, "2026-2027", "2"));
    }

    @Test
    public void 没有匹配时返回负一由调用方沿用旧值() {
        // 学年、学期号、dqxq 全都对不上当前 2026-2027-1：只能返回 -1 沿用旧值。
        List<TermPolicy> items = Arrays.asList(
                policy("2025-2026", "2", "2", 10),
                policy("2025-2026", "3", "3", 11));
        assertEquals(-1, TermPolicy.pickIndex(items, "2026-2027", "1"));
        assertEquals(-1, TermPolicy.pickIndex(new ArrayList<TermPolicy>(), "2026-2027", "1"));
    }

    @Test
    public void 只按学期号兜底匹配() {
        List<TermPolicy> items = Arrays.asList(
                policy("2024-2025", "", "", 7),
                policy("2023-2024", "", "", 9));
        // 学期号 1 匹配不到（xq 为空），只有 dqxq/xq 命中才返回；这里期望 -1 而非乱取。
        assertEquals(-1, TermPolicy.pickIndex(items, "2026-2027", "1"));
    }
}
