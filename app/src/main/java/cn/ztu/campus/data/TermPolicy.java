package cn.ztu.campus.data;

import java.util.List;

/**
 * 学校 termParams 的「按学期匹配」策略（纯逻辑，无 Android 依赖，可 JVM 单测）。
 *
 * termParams 实测是「每个学期一条」的数组（1.8.7 以前 Repository 循环到最后一条，
 * 把别的学期的 scheduleMaxClassNum 写进来）。1.8.8 起只取当前学期那一条：
 * 1) xn + xq 完全匹配；2) dqxq（学期序号）等于当前 xq；3) 仅 xq 匹配。
 * 三者都不匹配时返回 -1，由调用方沿用上次策略，绝不用别的学期覆盖。
 */
public final class TermPolicy {
    public final String xn;
    public final String xq;
    /** 服务端学期序号（dqxq），可能是 "1"/"2"/"3"，也可能为空。 */
    public final String dqxq;
    public final int maxCustomCourses;
    public final boolean addEnabled;

    public TermPolicy(String xn, String xq, String dqxq, int maxCustomCourses, boolean addEnabled) {
        this.xn = xn == null ? "" : xn.trim();
        this.xq = xq == null ? "" : xq.trim();
        this.dqxq = dqxq == null ? "" : dqxq.trim();
        this.maxCustomCourses = maxCustomCourses;
        this.addEnabled = addEnabled;
    }

    /** 返回当前学期那条的下标；没有匹配返回 -1。 */
    public static int pickIndex(List<TermPolicy> items, String xn, String xq) {
        if (items == null || items.isEmpty()) return -1;
        String curXn = xn == null ? "" : xn.trim();
        String curXq = xq == null ? "" : xq.trim();
        // 1) 学年 + 学期号完全匹配（最可靠）
        for (int i = 0; i < items.size(); i++) {
            TermPolicy p = items.get(i);
            if (eq(p.xn, curXn) && eq(p.xq, curXq)) return i;
        }
        // 2) dqxq 是学期序号，等于当前 xq 也算命中
        if (!curXq.isEmpty()) {
            for (int i = 0; i < items.size(); i++) {
                TermPolicy p = items.get(i);
                if (eq(p.dqxq, curXq)) return i;
            }
        }
        // 3) 只按学期号匹配（学年字段缺失时兜底）
        if (!curXq.isEmpty()) {
            for (int i = 0; i < items.size(); i++) {
                if (eq(items.get(i).xq, curXq)) return i;
            }
        }
        return -1;
    }

    private static boolean eq(String a, String b) {
        return a != null && b != null && !a.isEmpty() && a.equals(b);
    }
}
