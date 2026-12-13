package cn.ztu.campus.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * 考试提醒的语音播报文案（1.9.50）。
 *
 * 播报走系统 TextToSpeech（手机自带语音引擎），这里锁死拼出来的文案：
 * 提前量措辞、课程/时间/地点的拼接、空字段的兜底，都不能跑偏。
 */
public class ExamSpeechTest {

    @Test
    public void leadText_usesFriendlyWords() {
        assertEquals("明天有考试", ExamSpeech.leadText(24));
        assertEquals("后天有考试", ExamSpeech.leadText(48));
        assertEquals("3 天后有考试", ExamSpeech.leadText(48 + 24));
        assertEquals("6 小时后有考试", ExamSpeech.leadText(6));
        assertEquals("1 小时后有考试", ExamSpeech.leadText(1));
    }

    @Test
    public void buildSpeech_containsCourseTimeRoom() {
        String s = ExamSpeech.buildSpeech("数据结构", "12月15日 周一 14:00", "新校区韶华楼422", 24);
        assertTrue(s.startsWith("考试提醒。"));
        assertTrue(s.contains("明天有考试"));
        assertTrue(s.contains("数据结构考试"));
        assertTrue(s.contains("时间 12月15日 周一 14:00"));
        assertTrue(s.contains("地点 新校区韶华楼422"));
        assertTrue(s.contains("证件"));
    }

    @Test
    public void buildSpeech_emptyFieldsFallBack() {
        String s = ExamSpeech.buildSpeech("", "", "", 6);
        assertTrue(s.contains("一门课程考试"));
        assertTrue(s.contains("地点待定"));
        assertFalse(s.contains("时间 "));
    }

    @Test
    public void buildSpeech_nullSafe() {
        String s = ExamSpeech.buildSpeech(null, null, null, 1);
        assertTrue(s.contains("一门课程考试"));
        assertTrue(s.contains("地点待定"));
        assertTrue(s.endsWith("请提前准备好证件与考试用品。"));
    }

    @Test
    public void buildSpeech_trimsWhitespace() {
        String s = ExamSpeech.buildSpeech("  高等数学  ", "  12月15日 周一 14:00 ", "  考场A ", 12);
        assertTrue(s.contains("高等数学考试"));
        assertTrue(s.contains("地点 考场A"));
    }

    @Test
    public void testSpeech_isHonestDemo() {
        String s = ExamSpeech.testSpeech();
        assertTrue(s.startsWith("语音播报测试"));
        assertTrue(s.contains("课程") && s.contains("时间") && s.contains("地点"));
        // 试听兜底文案不许虚构具体考试：不应出现课程名/地点样的具体内容。
        assertFalse(s.contains("考试，"));
    }
}
