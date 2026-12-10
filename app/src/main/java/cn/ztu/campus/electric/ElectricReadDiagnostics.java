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
    /**
     * 文件体积上限（字节）。
     *
     * <p>WebView 在滚动时会持续抛 {@code TYPE_WINDOW_CONTENT_CHANGED}，
     * 一次操作能写几百上千行。没有上限的话文件会长到几 MB，
     * 用 {@code adb shell cat} 拉回来既不快也不好看，而且最早那几行
     * （往往是「服务刚连上」的关键证据）会被埋掉。超限就轮转。
     */
    private static final long MAX_FILE_BYTES = 512 * 1024;
    /**
     * 文本片段最多记录多少「批」。
     *
     * <p>滚动时每个 content-changed 事件都会带一批文本，一批 40 行。
     * 不设上限的话，用户停 3 秒就能写出几千行，把「service connected」
     * 那几行挤出文件。结构化的行（EVENT/WINDOWS/OUTCOME）照常记，
     * 片段只留前若干批，够判断「文字到底有没有暴露」即可。
     */
    private static final int MAX_PLAIN_BATCHES = 6;
    /** 判定成电费页之后还允许记多少批（这批才是调解析器要看的）。 */
    private static final int MAX_PAGE_BATCHES = 20;

    /** 本次服务生命周期内已经写了多少批片段。 */
    private static int plainBatches;
    private static int pageBatches;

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

    /**
     * 记一条分隔线。
     *
     * <p>用来在文件里划出「本次会话」的起点，避免和上一次安装/启用留下的旧记录混在一起。
     */
    static void session(Context context, String detail) {
        plainBatches = 0;
        pageBatches = 0;
        append(context, "====", detail);
    }

    /** 追加一条诊断。 */
    static void append(Context context, String tag, String detail) {
        try {
            File f = file(context);
            File parent = f.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            if (f.length() > MAX_FILE_BYTES) {
                // 轮转：留下旧的尾部意义不大，直接换新文件并标注断点
                if (f.delete()) {
                    append(context, "ROTATE", "上一份记录超过 " + MAX_FILE_BYTES + " 字节，已轮转");
                }
            }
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

    /**
     * 记录收集到的文本片段，用来判断「文字有没有暴露出来」。
     *
     * <p>配额分两档：普通页面只留前几批，判定成电费页之后再多留一些。
     * 否则用户在钉钉里翻几下消息，配额就被首页和聊天列表吃光了，
     * 真正到电费页时反而没有片段可看。
     *
     * @param looksLikePage 本次文本是否已判定为电费页
     */
    static void snippets(Context context, List<String> texts, boolean looksLikePage) {
        if (texts == null) return;
        int limit = looksLikePage ? MAX_PAGE_BATCHES : MAX_PLAIN_BATCHES;
        int used = looksLikePage ? pageBatches : plainBatches;
        if (used >= limit) return;
        if (looksLikePage) pageBatches++;
        else plainBatches++;
        append(context, "TEXTS", "count=" + texts.size()
                + " batch=" + (used + 1) + "/" + limit
                + (looksLikePage ? " (电费页)" : ""));
        int shown = Math.min(texts.size(), MAX_SNIPPETS);
        for (int i = 0; i < shown; i++) {
            String raw = texts.get(i);
            if (raw == null) continue;
            String t = raw.length() > MAX_SNIPPET_LEN
                    ? raw.substring(0, MAX_SNIPPET_LEN) + "…" : raw;
            append(context, "T", i + ": " + t.replace("\n", "\\n"));
        }
        if (texts.size() > shown) {
            append(context, "TEXTS", "…另有 " + (texts.size() - shown) + " 条未记录");
        }
    }

    /**
     * 记录窗口层信息。
     *
     * <p>「有根节点但一个字符串都没有」和「根节点都没有」是两种完全不同的故障，
     * 靠这一行区分：前者说明窗口在、但钉钉没把 WebView 的 DOM 暴露给无障碍；
     * 后者说明 {@code getWindows()} 本身没拿到东西（flag 或 ROM 限制）。
     */
    static void windows(Context context, List<String> summaries, boolean fromWindowsApi) {
        append(context, "WINDOWS", "roots=" + (summaries == null ? 0 : summaries.size())
                + " via=" + (fromWindowsApi ? "getWindows" : "getRootInActiveWindow"));
        if (summaries == null) return;
        for (String s : summaries) append(context, "W", s);
    }

    /** 记录一次「事件到了但没进解析」的原因，配合判断表使用。 */
    static void skipped(Context context, String why) {
        append(context, "SKIP", why == null ? "" : why);
    }

    /** 记录判定与解析结果。 */
    static void outcome(Context context, boolean looksLikePage,
                        ElectricScreenParser.Result result) {
        String r = result == null ? "null"
                : ("balance=" + result.balance
                + " battery=" + result.battery
                + " room=" + result.room);
        append(context, "OUTCOME",
                "looksLikePage=" + looksLikePage + " " + r
                        + (result == null || !result.hasAnything() ? " (无可用数值)" : ""));
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}