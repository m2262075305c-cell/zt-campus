package cn.ztu.campus.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Calendar;
import java.util.List;

import org.junit.Test;

/**
 * 兜底语音片段编排（1.9.50）。锁死：提前量措辞与通知一致、时间拼读规则
 * （整点/零几分/周日）、自由文本（课程/地点）的诚实兜底、片段 id 全部合法。
 */
public class VoiceSpeechTest {

    private static long millis(int year, int month1to12, int day, int hour, int minute) {
        Calendar c = Calendar.getInstance();
        c.set(year, month1to12 - 1, day, hour, minute, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    private static int idx(List<String> l, String s) {
        return l.indexOf(s);
    }

    @Test
    public void fullSequence_hasAllPartsInOrder() {
        // 2026-12-15 14:00 是周二（12月18日为周五，见考试页截图）
        List<String> c = VoiceSpeech.buildClips("数据结构", millis(2026, 12, 15, 14, 0), "韶华楼422", 24);
        assertEquals("p_alert", c.get(0));
        assertTrue(idx(c, "p_mingtian") > 0);
        assertTrue(idx(c, "p_yimen") > idx(c, "p_mingtian"));
        assertTrue(idx(c, "p_kaoshi") == idx(c, "p_yimen") + 1);
        assertTrue(idx(c, "p_shijian") > idx(c, "p_kaoshi"));
        // 12月15日
        assertEquals(idx(c, "u_yue"), idx(c, "n12") + 1);
        assertEquals(idx(c, "n15"), idx(c, "u_yue") + 1);
        assertEquals(idx(c, "u_ri"), idx(c, "n15") + 1);
        // 周二
        assertEquals(idx(c, "n2"), idx(c, "u_zhou") + 1);
        // 14点整
        assertEquals(idx(c, "u_dian"), idx(c, "n14") + 1);
        assertEquals(idx(c, "u_zheng"), idx(c, "u_dian") + 1);
        // 有地点但无法拼读 → 引导查看 + 结束语
        assertTrue(c.contains("p_chakan"));
        assertFalse(c.contains("p_daiding"));
        assertEquals("p_zhunbei", c.get(c.size() - 1));
    }

    @Test
    public void minutes_belowTen_speakZeroPadding() {
        List<String> c = VoiceSpeech.buildClips("高数", millis(2026, 12, 15, 9, 5), "", 24);
        assertEquals(idx(c, "u_dian"), idx(c, "n9") + 1);
        assertEquals(idx(c, "n0"), idx(c, "u_dian") + 1);
        assertEquals(idx(c, "n5"), idx(c, "n0") + 1);
        assertEquals(idx(c, "u_fen"), idx(c, "n5") + 1);
        assertFalse(c.contains("u_zheng"));
    }

    @Test
    public void leadWording_matchesNotification() {
        assertTrue(VoiceSpeech.buildClips("x", 0, "", 24).contains("p_mingtian"));
        assertTrue(VoiceSpeech.buildClips("x", 0, "", 48).contains("p_houtian"));
        List<String> three = VoiceSpeech.buildClips("x", 0, "", 72);
        assertEquals(idx(three, "p_tianhou"), idx(three, "n3") + 1);
        List<String> six = VoiceSpeech.buildClips("x", 0, "", 6);
        assertEquals(idx(six, "p_xiaoshi"), idx(six, "n6") + 1);
    }

    @Test
    public void emptyRoom_saysPending_honestly() {
        List<String> c = VoiceSpeech.buildClips("x", 0, null, 24);
        assertEquals(idx(c, "p_daiding"), idx(c, "p_didian") + 1);
        assertFalse(c.contains("p_chakan"));
    }

    @Test
    public void noExamTime_omitsTimePart() {
        List<String> c = VoiceSpeech.buildClips("x", 0, "", 24);
        assertFalse(c.contains("p_shijian"));
        assertFalse(c.contains("u_yue"));
    }

    @Test
    public void testClips_isDemoOnly() {
        assertEquals(1, VoiceSpeech.testClips().size());
        assertEquals("p_test", VoiceSpeech.testClips().get(0));
    }

    @Test
    public void everyProducedClip_isInGenerationTable() {
        long[] times = { millis(2026, 12, 15, 14, 0), millis(2026, 12, 20, 9, 5), millis(2026, 1, 1, 0, 30),
                millis(2026, 12, 31, 23, 59) };
        int[] leads = { 1, 2, 6, 12, 24, 48, 72 };
        String[] rooms = { null, "", "韶华楼422" };
        for (long t : times) for (int lead : leads) for (String room : rooms) {
            for (String clip : VoiceSpeech.buildClips("课程", t, room, lead)) {
                assertTrue("未登记的片段: " + clip, VoiceSpeech.isValidClip(clip));
            }
        }
        assertTrue(VoiceSpeech.isValidClip("p_test"));
    }
}
