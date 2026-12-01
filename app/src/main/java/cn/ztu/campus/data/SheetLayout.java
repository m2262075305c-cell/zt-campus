package cn.ztu.campus.data;

/**
 * 课表长图（分享用）的排版尺寸，纯整数 dp 计算，不依赖 android.*，可被 JVM 单测覆盖。
 *
 * 原来宽度写死 360dp、列宽写死 46dp：5 列（不含周末）时右边空一大块，
 * 7 列时又只有 46dp 一列、9sp 的字挤成一团。改成按天数反推列宽与图宽。
 */
public final class SheetLayout {
    /** 左右内边距各 10dp。 */
    public static final int PADDING_DP = 10;
    /** 左侧节次槽宽度。 */
    public static final int GUTTER_DP = 16;
    /** 行高（一节课）。 */
    public static final int ROW_DP = 48;

    private SheetLayout() {}

    /** 每周列宽：5 列 64dp、6 列 52dp、7 列 46dp。 */
    public static int columnDp(int dayCount) {
        if (dayCount <= 5) return 64;
        if (dayCount == 6) return 52;
        return 46;
    }

    /** 列里文字字号（sp）：列越宽字越大。 */
    public static int fontSp(int columnDp) {
        if (columnDp >= 60) return 11;
        if (columnDp >= 50) return 10;
        return 9;
    }

    /** 长图总宽（dp）= 左右内边距 + 节次槽 + 天数 × 列宽。 */
    public static int widthDp(int dayCount) {
        int days = Math.max(1, dayCount);
        return PADDING_DP * 2 + GUTTER_DP + days * columnDp(days);
    }
}