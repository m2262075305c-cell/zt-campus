package cn.ztu.campus.yuketang;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * 随堂习题。
 *
 * <p>字段对应 {@code /api/v3/lesson/presentation/fetch} 里 {@code slide.problem}。
 * body 为空时题干藏在 {@code slide.shapes[]}，要取 Left 最小的那个 shape 的 Text——
 * 这是雨课堂把题干画在画布上的历史遗留，不能当成「没有题目」。
 */
public final class YklProblem {
    public long problemId;
    public int problemType;
    public String body = "";
    /** 这道题在课件的第几页。 */
    public int pageIndex;
    public double score;
    /** 填空题的空数；其它题型为 0。 */
    public int blankCount;
    public final List<Option> options = new ArrayList<>();

    /** 题目正文是不是从 shapes 兜底出来的（用于判断是否可能解析不完整）。 */
    public boolean bodyFromShapes;

    public static final class Option {
        public String key = "";
        public String value = "";
        /** 服务端回包偶尔带正确答案（课后复盘场景），课堂上一般没有。 */
        public boolean correct;

        @Override
        public String toString() {
            return key + ". " + value;
        }
    }

    public String typeName() {
        return YuketangProtocol.typeName(problemType);
    }

    public boolean isChoice() {
        return problemType == YuketangProtocol.TYPE_SINGLE
                || problemType == YuketangProtocol.TYPE_MULTIPLE
                || problemType == YuketangProtocol.TYPE_VOTE
                || problemType == YuketangProtocol.TYPE_JUDGE;
    }

    /** 有没有可以直接用的正确答案（少数场景服务端会下发）。 */
    public List<String> correctKeys() {
        List<String> keys = new ArrayList<>();
        for (Option option : options) {
            if (option.correct) keys.add(option.key);
        }
        return keys;
    }

    /**
     * 从课件 slide 里解析题目。
     *
     * @param problem  slide.problem 对象
     * @param slide    整个 slide，用来做 shapes 兜底
     * @param pageIndex 页码
     */
    public static YklProblem fromSlide(JSONObject problem, JSONObject slide, int pageIndex) {
        if (problem == null) return null;
        YklProblem result = new YklProblem();
        result.problemId = problem.optLong("problemId", problem.optLong("id", 0));
        result.problemType = problem.optInt("problemType", 0);
        result.body = YklLesson.optText(problem, "body");
        result.pageIndex = pageIndex;
        result.score = problem.optDouble("score", 0);

        JSONArray options = problem.optJSONArray("options");
        if (options != null) {
            for (int i = 0; i < options.length(); i++) {
                JSONObject raw = options.optJSONObject(i);
                if (raw == null) continue;
                Option option = new Option();
                option.key = YklLesson.optText(raw, "key");
                option.value = YklLesson.optText(raw, "value");
                option.correct = raw.optBoolean("isCorrect", false);
                if (!option.key.isEmpty()) result.options.add(option);
            }
        }

        JSONArray blanks = problem.optJSONArray("blanks");
        result.blankCount = blanks == null ? 0 : blanks.length();

        if (result.body.isEmpty()) {
            result.body = bodyFromShapes(slide);
            result.bodyFromShapes = !result.body.isEmpty();
        }
        if (result.body.isEmpty()) result.body = "（题干未能解析）";

        if (result.problemId == 0 && result.options.isEmpty()) return null;
        return result;
    }

    /**
     * 题干兜底：取 Left 最小的 shape 的 Text。
     * 与 Python 版实现一致——雨课堂把题干作为画布文本对象渲染。
     */
    static String bodyFromShapes(JSONObject slide) {
        if (slide == null) return "";
        JSONArray shapes = slide.optJSONArray("shapes");
        if (shapes == null || shapes.length() == 0) return "";
        JSONObject leftmost = null;
        double best = Double.MAX_VALUE;
        for (int i = 0; i < shapes.length(); i++) {
            JSONObject shape = shapes.optJSONObject(i);
            if (shape == null) continue;
            double left = shape.optDouble("Left", Double.MAX_VALUE);
            if (left < best) {
                best = left;
                leftmost = shape;
            }
        }
        if (leftmost == null) return "";
        String text = YklLesson.optText(leftmost, "Text");
        return text.trim();
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();
        sb.append("第").append(pageIndex).append("页 ").append(typeName());
        if (score > 0) sb.append(' ').append(formatScore(score)).append("分");
        sb.append('\n').append(body);
        for (Option option : options) {
            sb.append("\n  ").append(option.key).append(". ").append(option.value);
        }
        return sb.toString();
    }

    /** 分数去掉无意义的 .0，避免「2.0分」这种显示。 */
    static String formatScore(double score) {
        if (score == Math.floor(score) && !Double.isInfinite(score)) {
            return String.valueOf((long) score);
        }
        return String.valueOf(score);
    }
}
