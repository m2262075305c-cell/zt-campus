package cn.ztu.campus.data;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class HomeServiceUsageTest {
    private final List<String> defaults = Arrays.asList("a", "b", "c", "d");
    private final long now = 1_800_000_000_000L;

    @Test public void noUsageKeepsDefaultOrder() {
        assertEquals(defaults, HomeServiceRanker.rank(defaults, new HashMap<>(), now));
    }

    @Test public void frequentMovesToFront() {
        Map<String, int[]> stats = new HashMap<>();
        stats.put("c", new int[]{5, (int) (now / 1000)});
        stats.put("a", new int[]{1, (int) (now / 1000)});
        List<String> ranked = HomeServiceRanker.rank(defaults, stats, now);
        assertEquals("c", ranked.get(0));
        assertEquals("a", ranked.get(1));
    }

    @Test public void recencyBreaksTie() {
        Map<String, int[]> stats = new HashMap<>();
        stats.put("b", new int[]{2, (int) (now / 1000)});
        stats.put("d", new int[]{2, (int) (now / 1000 - 40L * 24 * 3600)});
        List<String> ranked = HomeServiceRanker.rank(defaults, stats, now);
        assertEquals("b", ranked.get(0));
        assertEquals("d", ranked.get(1));
    }
}
