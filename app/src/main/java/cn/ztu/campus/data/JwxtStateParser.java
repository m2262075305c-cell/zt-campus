package cn.ztu.campus.data;

/** 培养方案、自主选课等学校服务端状态页的正文解析。 */
public final class JwxtStateParser {
    private JwxtStateParser() { }

    public static String parseMessage(String html) {
        if (html == null || html.trim().isEmpty()) return "";
        String text = html.replaceAll("(?is)<script[\\s\\S]*?</script>", " ")
                .replaceAll("(?is)<style[\\s\\S]*?</style>", " ")
                .replaceAll("(?is)<!--[\\s\\S]*?-->", " ")
                .replaceAll("(?s)<[^>]+>", " ")
                .replace("&nbsp;", " ").replace("&amp;", "&")
                .replace("&quot;", "\"").replace("&#39;", "'")
                .replaceAll("\\s+", " ").trim();
        if (text.contains("没有个人培养方案")) return "没有个人培养方案";
        if (text.contains("当前不属于选课阶段")) {
            return "当前不属于选课阶段，如有需要，请与管理员联系";
        }
        return text;
    }

    /** 查询页里的学校开放状态提示，例如「注：【2026-2027学年2学期】选课名单查询未开放！」。 */
    public static String parseNotice(String html) {
        if (html == null) return "";
        String text = html.replaceAll("(?is)<script[\\s\\S]*?</script>", " ")
                .replaceAll("(?is)<style[\\s\\S]*?</style>", " ")
                .replaceAll("(?s)<[^>]+>", " ").replace("&nbsp;", " ")
                .replaceAll("\\s+", " ").trim();
        java.util.regex.Matcher matcher = java.util.regex.Pattern
                .compile("注：【[^】]+】[^！]*未开放！").matcher(text);
        return matcher.find() ? matcher.group() : "";
    }
}
