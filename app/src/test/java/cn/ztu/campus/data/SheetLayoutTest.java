package cn.ztu.campus.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** 长图排版：5/6/7 列各自的列宽、字号与总宽。 */
public class SheetLayoutTest {

    @Test
    public void 列宽随列数递减() {
        assertEquals(64, SheetLayout.columnDp(5));
        assertEquals(52, SheetLayout.columnDp(6));
        assertEquals(46, SheetLayout.columnDp(7));
    }

    @Test
    public void 字号随列宽递增() {
        assertEquals(11, SheetLayout.fontSp(SheetLayout.columnDp(5)));
        assertEquals(10, SheetLayout.fontSp(SheetLayout.columnDp(6)));
        assertEquals(9, SheetLayout.fontSp(SheetLayout.columnDp(7)));
    }

    @Test
    public void 总宽等于内边距加节次槽加列宽乘天数() {
        assertEquals(20 + 16 + 5 * 64, SheetLayout.widthDp(5));
        assertEquals(20 + 16 + 6 * 52, SheetLayout.widthDp(6));
        assertEquals(20 + 16 + 7 * 46, SheetLayout.widthDp(7));
    }

    @Test
    public void 常见五天六天七天都落在360dp附近以便直接分享() {
        for (int days = 5; days <= 7; days++) {
            int width = SheetLayout.widthDp(days);
            assertTrue("days=" + days + " width=" + width, width >= 340 && width <= 380);
        }
    }

    @Test
    public void 任意天数都不会退化成一条窄带() {
        for (int days = 1; days <= 7; days++) {
            assertTrue("days=" + days, SheetLayout.widthDp(days) >= 100);
        }
    }

    @Test
    public void 天数非法时兜底为1() {
        assertEquals(20 + 16 + 64, SheetLayout.widthDp(0));
    }
}