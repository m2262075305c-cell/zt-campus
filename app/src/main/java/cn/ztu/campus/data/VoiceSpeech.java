package cn.ztu.campus.data;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 兜底语音的片段编排（纯逻辑，可在 JVM 直接测试）。
 *
 * 手机没有可用 TTS 引擎时，改用 App 自带的预置语音片段（assets/voice/*.mp3）
 * 按顺序拼接播放。能预置的只有固定短语和数字读音，所以：
 *   - 课程名/地点是自由文本，无法拼接，分别兜底为「一门课程」和
 *     「课程与地点的详细信息，请打开昭院通查看」——不虚构内容；
 *   - 时间用「数字 + 月/日/周/点/分/整」拼出来（12月15日 周一 14点整）；
 *   - 提前量措辞与 ExamSpeech.leadText 保持一致。
 * 系统 TTS 可用时永远优先走系统引擎（能念出真实课程名），本类只是兜底。
 *
 * 片段 id 与 tools/voicegen.ps1 的生成表一一对应，改动要两边同步。
 */
public final class VoiceSpeech {

    /** assets 下的目录与扩展名。 */
    public static final String DIR = "voice/";
    public static final String EXT = ".mp3";

    /** 片段间的小停顿（约 0.3 秒静音），模拟逗号。 */
    public static final String PAUSE = "pause";

    private static final Set<String> VALID = new HashSet<>(Arrays.asList(
            "p_alert", "p_mingtian", "p_houtian", "p_tianhou", "p_xiaoshi",
            "p_yimen", "p_kaoshi", "p_shijian", "p_didian", "p_daiding",
            "p_zhunbei", "p_chakan", "p_test",
            "u_yue", "u_ri", "u_zhou", "u_dian", "u_fen", "u_zheng",
            PAUSE));

    static {
        for (int i = 0; i <= 59; i++) VALID.add(numId(i));
    }

    private VoiceSpeech() {}

    /**
     * 与 ExamSpeech.buildSpeech 同语义的片段序列。
     * examMillis <= 0 时省略时间部分；room 为空念「地点待定」，非空引导到 App 查看。
     */
    public static List<String> buildClips(String course, long examMillis, String room, int leadHours) {
        List<String> out = new ArrayList<>();
        out.add("p_alert");
        out.add(PAUSE);
        // 提前量：与 ExamSpeech.leadText 措辞一致
        if (leadHours == 24) {
            out.add("p_mingtian");
        } else if (leadHours == 48) {
            out.add("p_houtian");
        } else if (leadHours % 24 == 0 && inRange(leadHours / 24)) {
            out.add(numId(leadHours / 24));
            out.add("p_tianhou");
        } else if (inRange(leadHours)) {
            out.add(numId(leadHours));
            out.add("p_xiaoshi");
        }
        // 课程：自由文本无法拼接，兜底「一门课程考试」
        out.add("p_yimen");
        out.add("p_kaoshi");
        out.add(PAUSE);
        if (examMillis > 0) {
            out.add("p_shijian");
            appendTime(out, examMillis);
            out.add(PAUSE);
        }
        if (room == null || room.trim().isEmpty()) {
            out.add("p_didian");
            out.add("p_daiding");
        } else {
            out.add("p_chakan");
        }
        out.add(PAUSE);
        out.add("p_zhunbei");
        return out;
    }

    /** 试听兜底：与 ExamSpeech.testSpeech 同文案的预置片段。 */
    public static List<String> testClips() {
        return new ArrayList<>(Arrays.asList("p_test"));
    }

    /** 校验用：某个片段 id 是否在生成表内。 */
    public static boolean isValidClip(String id) {
        return VALID.contains(id);
    }

    /** 数字读音片段：n0..n59（覆盖月份/日期/小时/分钟/提前量所需全部数字）。 */
    private static String numId(int n) {
        return "n" + n;
    }

    private static boolean inRange(int n) {
        return n >= 0 && n <= 59;
    }

    /** 时间部分：「12月15日 周一 14点整 / 14点零5分」。分钟 0 念「整」，1~9 补「零」。 */
    private static void appendTime(List<String> out, long millis) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(millis);
        int month = c.get(Calendar.MONTH) + 1;
        int day = c.get(Calendar.DAY_OF_MONTH);
        int hour = c.get(Calendar.HOUR_OF_DAY);
        int minute = c.get(Calendar.MINUTE);
        if (inRange(month)) { out.add(numId(month)); out.add("u_yue"); }
        if (inRange(day))   { out.add(numId(day));   out.add("u_ri"); }
        out.add("u_zhou");
        int dow = c.get(Calendar.DAY_OF_WEEK);
        if (dow == Calendar.SUNDAY) out.add("u_ri");
        else out.add(numId(dow - 1)); // MONDAY=2 → n1
        if (inRange(hour)) { out.add(numId(hour)); out.add("u_dian"); }
        if (minute == 0) {
            out.add("u_zheng");
        } else if (inRange(minute)) {
            if (minute < 10) out.add(numId(0));
            out.add(numId(minute));
            out.add("u_fen");
        }
    }
}
