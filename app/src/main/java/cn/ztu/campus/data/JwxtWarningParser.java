package cn.ztu.campus.data;

import java.util.ArrayList;
import java.util.List;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** 学籍预警：培养要求节点及嵌套课程列表。 */
public final class JwxtWarningParser {
    private JwxtWarningParser() { }

    public static final class Course {
        public String code = "";
        public String name = "";
        public String credit = "";
        public String earnedCredit = "";
        public String suggestedTerm = "";
        public String actualTerm = "";
        public String required = "";
        public String score = "";
        public String status = "";
        public String note = "";
    }

    public static final class Node {
        public String name = "";
        public String requiredCredit = "";
        /** null 表示课程数组缺失；空数组的真实已获学分才是 0。 */
        public Double earnedCredit;
        public final List<Course> courses = new ArrayList<>();
    }

    public static final class Result {
        public boolean valid;
        public String error = "";
        public final List<Node> nodes = new ArrayList<>();
    }

    public static Result parse(String body) {
        Result result = new Result();
        if (body == null || body.trim().isEmpty()) {
            result.error = "学校未返回数据";
            return result;
        }
        try {
            JSONArray array = new JSONArray(body.trim());
            for (int i = 0; i < array.length(); i++) {
                JSONObject source = array.optJSONObject(i);
                if (source == null) continue;
                Node node = new Node();
                node.name = value(source, "xfyqjdmc");
                node.requiredCredit = value(source, "yqzdxf");
                JSONArray courses = source.optJSONArray("kcList");
                if (courses != null) {
                    double earned = 0;
                    for (int j = 0; j < courses.length(); j++) {
                        JSONObject item = courses.optJSONObject(j);
                        if (item == null) continue;
                        Course course = new Course();
                        course.code = value(item, "kch");
                        course.name = value(item, "kcmc");
                        course.credit = value(item, "xf");
                        course.earnedCredit = value(item, "yxxf");
                        course.suggestedTerm = join(value(item, "jyxdxnmc"), value(item, "jyxdxqmc"));
                        course.actualTerm = join(value(item, "xnmc"), value(item, "xqmc"));
                        course.required = value(item, "xbx");
                        course.score = value(item, "cj");
                        course.note = value(item, "bz");
                        course.status = status(item);
                        node.courses.add(course);
                        earned += doubleOrZero(course.earnedCredit);
                    }
                    node.earnedCredit = earned;
                }
                result.nodes.add(node);
            }
            result.valid = true;
        } catch (JSONException exc) {
            result.error = "学校返回的不是有效学籍预警数据";
        }
        return result;
    }

    /** 与校方 cxXjyj.js 的图标分支保持一致。 */
    private static String status(JSONObject item) {
        if ("1".equals(value(item, "tdbj"))) return "课程替代";
        String original = value(item, "bfzcj");
        String actualTerm = value(item, "xnmc");
        if (original.isEmpty()) return actualTerm.isEmpty() ? "未选" : "已选";
        try {
            return Double.parseDouble(original) >= 60 ? "通过" : "不及格";
        } catch (Exception ignored) {
            return "—";
        }
    }

    private static double doubleOrZero(String value) {
        if (value == null || value.isEmpty()) return 0;
        try { return Double.parseDouble(value); } catch (Exception ignored) { return 0; }
    }

    private static String join(String year, String term) {
        if (year.isEmpty() && term.isEmpty()) return "";
        return (year + " " + term).trim();
    }

    private static String value(JSONObject object, String key) {
        return JwxtGridParser.stringValue(object.opt(key));
    }
}
