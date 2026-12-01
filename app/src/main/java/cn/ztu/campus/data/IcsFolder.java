package cn.ztu.campus.data;

/**
 * iCalendar 内容行折行（RFC 5545 §3.1）：一行不得超过 75 个八位组，超出的部分拆成续行，
 * 续行以一个空格开头。原样交给日历 App 的 .ics 一旦有超长行（中文 SUMMARY 三字节一个字，
 * 二十来个字就超），严格解析器会直接判格式错误，所以这里必须折。
 *
 * 纯逻辑、不依赖 android.*，供 Exporter 调用并被 JVM 单测直接覆盖。
 */
public final class IcsFolder {
    /** RFC 5545 规定的物理行上限（不含 CRLF）。 */
    public static final int FOLD_LIMIT = 75;

    private IcsFolder() {}

    /** 把整段 .ics 文本里的每一行折到 75 八位组以内；换行仍是 CRLF，空行原样保留。 */
    public static String fold(String text) {
        if (text == null || text.isEmpty()) return text == null ? "" : text;
        StringBuilder out = new StringBuilder(text.length() + text.length() / 16);
        int start = 0;
        while (start < text.length()) {
            int end = text.indexOf("\r\n", start);
            boolean hasCrlf = end >= 0;
            if (!hasCrlf) end = text.length();
            foldLine(out, text.substring(start, end));
            if (hasCrlf) {
                out.append("\r\n");
                start = end + 2;
            } else {
                start = end;
            }
        }
        return out.toString();
    }

    /** 折单行：按 UTF-8 字节计数，绝不把代理对（emoji / 生僻字）拆到两行。 */
    private static void foldLine(StringBuilder out, String line) {
        if (line.isEmpty()) return;
        int bytes = 0;
        int i = 0;
        while (i < line.length()) {
            int cp = line.codePointAt(i);
            int len = utf8Length(cp);
            // 续行开头那个空格已经占掉 1 个八位组。
            int limit = bytes == 0 ? FOLD_LIMIT : FOLD_LIMIT - 1;
            if (bytes > 0 && bytes + len > limit) {
                out.append("\r\n ");
                bytes = 1;
            }
            out.appendCodePoint(cp);
            bytes += len;
            i += Character.charCount(cp);
        }
    }

    private static int utf8Length(int cp) {
        if (cp < 0x80) return 1;
        if (cp < 0x800) return 2;
        if (cp < 0x10000) return 3;
        return 4;
    }
}