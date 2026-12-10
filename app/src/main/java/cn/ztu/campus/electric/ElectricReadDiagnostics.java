package cn.ztu.campus.electric;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 无障碍读屏的诊断记录。
 *
 * <p><b>为什么需要它</b>：release 包会把 {@code Log.d} 之类全部剥离（见
 * proguard-rules.pro 的 assumenosideeffects），真机上出问题时看不到任何内部状态。
 * 而无障碍读屏的失败点有三层，必须区分：
 * <ol>
 *   <li>钉钉的界面事件根本没送到本服务（WebView 不暴露内容）</li>
 *   <li>事件到了、能拿到文字，但不像电费页（判定逻辑问题）</li>
 *   <li>判定通过，但解析不出余额（字段识别问题）</li>
 * </ol>
 * 三种情况要改的地方完全不同，所以必须落一份可读的现场记录。
 *
 * <p><b>隐私</b>：只记录<b>钉钉包名</b>下的事件，且只留前若干条文本片段用于判断
 * 「有没有拿到文字」，不做长期保存、不上传。文件在应用私有外部目录，
 * 卸载即清除，用户可自行删除。
 */
final class ElectricReadDiagnostics {

    private static final String FILE_NAME = "electric-read-diag.txt";
    /** 单次最多记录多少条文本片段。 */
    private static final int MAX_SNIPPETS = 40;
    /** 每条片段最多保留多少字符。 */
    private static final int MAX_SNIPPET_LEN = 60;

    private ElectricReadDiagnostics() {
    }

    static File file(Context context) {
        File dir = context.getExternalFilesDir(null);
        if (dir == null) dir = context.getFilesDir();
        return new File(dir, FILE_NAME);
    }

    /** 清空上一次记录，便于「只记录一次操作」。 */
    static void reset(Context context) {
        try {
            File f = file(context);
            if (f.exists()) f.delete();
        } catch (Exception ignored) {
        }
    }

    /** 追加一条诊断。 */
    static void append(Context context, String tag, String detail) {
        try {
            File f = file(context);
            File parent = f.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            String time = new SimpleDateFormat("HH:mm:ss.SSS", Locale.CHINA)
                    .format(new Date());
            try (OutputStreamWriter writer = new OutputStreamWriter(
                    new FileOutputStream(f, true), StandardCharsets.UTF_8)) {
                writer.write(time);
                writer.write(" [");
                writer.write(tag);
                writer.write("] ");
                writer.write(detail == null ? "" : detail);
                writer.write('\n');
            }
        } catch (Exception ignored) {
            // 诊断失败不能影响服务本身
        }
    }

    /** 记录一次事件到达。 */
    static void event(Context context, int eventType, String className,
                      int nodeCount, int textCount) {
        append(context, "EVENT",
                "type=" + eventType
                        + " class=" + safe(className)
                        + " nodes=" + nodeCount
                        + " texts=" + textCount);
    }

    /** 记录收集到的文本片段，用来判断「文字有没有暴露出来」。 */
    static void snippets(Context context, List<String> texts) {
        if (texts == null) return;
        append(context, "TEXTS", "count=" + texts.size());
        int limit = Math.min(texts.size(), MAX_SNIPPETS);
        for (int i = 0; i < limit; i++) {
            String raw = texts.get(i);
            if (raw == null) continue;
            String t = raw.length() > MAX_SNIPPET_LEN
                    ? raw.substring(0, MAX_SNIPPET_LEN) + "…" : raw;
            append(context, "T", i + ": " + t.replace("\n", "\\n"));
        }
        if (texts.size() > limit) {
            append(context, "TEXTS", "…另有 " + (texts.size() - limit) + " 条未记录");
        }
    }

    /** 记录判定与解析结果。 */
    static void outcome(Context context, boolean looksLikePage,
                        ElectricScreenParser.Result result) {
        String r = result == null ? "null"
                : ("balance=" + result.balance
                + " battery=" + result.battery
                + " room=" + result.room);
        append(context, "OUTCOME",
                "looksLikePage=" + looksLikePage + " " + r);
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}