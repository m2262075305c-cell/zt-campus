package cn.ztu.campus.data;

/**
 * 成绩概览卡的「有数据 / 无数据」区分策略（纯逻辑，无 Android 依赖，可 JVM 单测）。
 *
 * <p>背景（1.9.16）：概览卡原来无条件渲染三个数值指标，学期没有成绩时
 * 加权平均分 / 平均绩点 / 修读学分全是 {@code 0.0}，看起来像一个真实存在的「考了 0 分」学期。
 * 页面其余部分（空态卡片、数据来源说明）都老老实实写着「暂无」，只有这张卡在冒充数据，
 * 与项目「未登录/无数据时一律空态、绝不填充示例数据」的铁律冲突。</p>
 *
 * <p>同理，学期里全是等级制成绩（优/良/合格）时，加权平均分算不出来，
 * 原来也会显示 {@code 0.0}；正确做法是显示占位符并说明原因，而不是报一个假的 0 分。</p>
 *
 * <p>关键区分：**没有记录** 与 **有记录但该指标不适用**，两种都不是 0，但原因不同，
 * 说明文案也必须不同。</p>
 */
public final class GradeSummaryPolicy {
    /** 指标不适用的占位符：全角破折号，比 0.0 明确表示「不是数值」。 */
    public static final String PLACEHOLDER = "—";

    private GradeSummaryPolicy() { }

    /** 该学期是否有任何成绩记录。 */
    public static boolean hasRecords(int total) {
        return total > 0;
    }

    /** 指标是否可计算（分母不为 0）。 */
    public static boolean computable(int denominator) {
        return denominator > 0;
    }

    /** 指标显示值：可计算就显示数值，否则显示占位符，绝不报 0。 */
    public static String metric(boolean computable, String text) {
        return computable ? text : PLACEHOLDER;
    }

    /** 概览卡标题：没记录时不叫「学业概览」，避免暗示已有统计结果。 */
    public static String title(boolean hasRecords) {
        return hasRecords ? "本学期学业概览" : "本学期暂无成绩";
    }

    /**
     * 标题下方的一行说明。
     *
     * @param total   该学期成绩条数
     * @param numeric 其中带数值分数的条数
     * @return 有数值成绩时返回空串（不需要额外说明）
     */
    public static String caption(int total, int numeric) {
        if (total <= 0) return "这个学期还没有成绩记录，暂不计算加权平均分与 GPA。";
        if (numeric <= 0) return "本学期课程均为等级制成绩（优/良/合格），不折算为分数，因此没有加权平均分。";
        return "";
    }

    /** 学期标题下的通过统计：没有记录时不显示「已通过 0/0 门」。 */
    public static String passCaption(String semesterLabel, int passed, int total, int numeric) {
        if (total <= 0) return semesterLabel;
        StringBuilder sb = new StringBuilder(semesterLabel)
                .append(" · 已通过 ").append(passed).append("/").append(total).append(" 门");
        if (numeric < total) sb.append(" · ").append(total - numeric).append(" 门等级制");
        return sb.toString();
    }
}
