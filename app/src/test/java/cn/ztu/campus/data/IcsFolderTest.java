package cn.ztu.campus.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.nio.charset.StandardCharsets;

import org.junit.Test;

/** iCalendar 折行与稳定 id：都是纯 JVM 逻辑，不依赖 android.*。 */
public class IcsFolderTest {

    private static final String CN = "数据库原理与概率论与数理统计（含实验课·双语教学班）";

    @Test
    public void 每条物理行都不超过75个八位组() {
        StringBuilder sb = new StringBuilder();
        sb.append("BEGIN:VCALENDAR\r\n");
        for (int i = 0; i < 6; i++) {
            sb.append("SUMMARY:").append(CN).append(" 第").append(i).append("周\r\n");
            sb.append("DESCRIPTION:第").append(i).append("周 3-5节 · 某教师 · 新校区 韶华楼422 · 自定义课程备注很长很长\r\n");
        }
        sb.append("END:VCALENDAR\r\n");

        String folded = IcsFolder.fold(sb.toString());
        for (String line : folded.split("\r\n", -1)) {
            int bytes = line.getBytes(StandardCharsets.UTF_8).length;
            assertTrue("行超长(" + bytes + "): " + line, bytes <= IcsFolder.FOLD_LIMIT);
        }
    }

    @Test
    public void 折行可无损还原() {
        String plain = "SUMMARY:" + CN + "\r\nLOCATION:新校区 韶华楼422\r\n";
        String restored = IcsFolder.fold(plain).replace("\r\n ", "");
        assertEquals(plain, restored);
    }

    @Test
    public void 短行与空行原样保留() {
        String plain = "BEGIN:VEVENT\r\n\r\nEND:VEVENT\r\n";
        assertEquals(plain, IcsFolder.fold(plain));
    }

    @Test
    public void 续行以一个空格开头() {
        String folded = IcsFolder.fold("DESCRIPTION:" + CN + CN + "\r\n");
        assertTrue(folded.contains("\r\n "));
        assertEquals(' ', folded.charAt(folded.indexOf("\r\n") + 2));
    }

    @Test
    public void 中文不会被拆成半个字() {
        String folded = IcsFolder.fold("SUMMARY:" + CN + "\r\n");
        String restored = folded.replace("\r\n ", "");
        assertEquals("SUMMARY:" + CN, restored.trim());
        // 还原后每个字仍完整：字符串长度（char 数）应与原文一致
        assertEquals(("SUMMARY:" + CN).length(), restored.trim().length());
    }

    @Test
    public void 稳定id非负且同键同值() {
        int a = StableId.of("selfcheck_soon");
        int b = StableId.of("selfcheck_soon");
        assertEquals(a, b);
        assertTrue(a >= 0);
        assertTrue(StableId.of(null) >= 0);
        assertTrue(StableId.of("exam-1") != StableId.of("exam-2"));
    }
}