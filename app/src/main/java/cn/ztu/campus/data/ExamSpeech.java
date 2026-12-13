package cn.ztu.campus.data;

/**
 * 考试提醒的语音播报文案（纯逻辑，可在 JVM 直接测试）。
 *
 * 播报由系统 TextToSpeech 引擎发声（即手机自带的语音助手/语音引擎，
 * 如小米小爱、华为小艺、Google TTS），App 不内置任何语音包，也不联网合成。
 */
public final class ExamSpeech {

    private ExamSpeech() {}

    /** 提前量文案：48 小时说「2 天后」，24 小时说「明天」，其余按小时。与通知文案一致。 */
    public static String leadText(int hours) {
        if (hours == 24) return "明天有考试";
        if (hours == 48) return "后天有考试";
        if (hours % 24 == 0) return (hours / 24) + " 天后有考试";
        return hours + " 小时后有考试";
    }

    /**
     * 组合一段适合朗读的中文提醒。时间直接读「M月d日 周X HH:mm」，
     * 系统语音引擎能正确读出「12月15日 14点」这类数字。
     */
    public static String buildSpeech(String course, String time, String room, int leadHours) {
        String name = (course == null || course.trim().isEmpty()) ? "一门课程" : course.trim();
        String where = (room == null || room.trim().isEmpty()) ? "地点待定" : room.trim();
        String when = (time == null || time.trim().isEmpty()) ? "" : "，时间 " + time.trim();
        return "考试提醒。" + leadText(leadHours) + "，" + name + "考试" + when
                + "，地点 " + where + "。请提前准备好证件与考试用品。";
    }

    /**
     * 试听文案：没有即将到来的考试可念时，试听按钮念这句。
     * 明确声明这是测试，不虚构任何考试安排（遵守「不伪造数据」）。
     */
    public static String testSpeech() {
        return "语音播报测试。考试提醒触发时，会像这样读出课程、时间与地点。";
    }
}
