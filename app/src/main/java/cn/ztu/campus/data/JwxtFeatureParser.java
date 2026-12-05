package cn.ztu.campus.data;

import java.util.ArrayList;
import java.util.List;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** 各教务功能页的字段映射；字段名均来自 2026-12-04 页面业务脚本和真实 JSON。 */
public final class JwxtFeatureParser {
    private JwxtFeatureParser() { }

    public static JwxtGridParser.Table parse(String code, String body) {
        return JwxtGridParser.parse(body, columns(code));
    }

    public static List<JwxtGridParser.Column> columns(String code) {
        if ("N2155".equals(code)) return columns(
                "cdmc|场地名称", "cdbh|场地编号", "xqmc|校区", "jxlmc|楼号",
                "lch|楼层号", "cdlbmc|场地类别", "zws|座位数", "kszws1|考试座位数", "sfkpk|是否可排课");
        if ("N255010".equals(code)) return columns(
                "kcmc|课程名称", "kch|课程代码", "jxbmc|教学班", "jsxx|任课教师",
                "xh|学号", "xm|姓名", "xnmc|学年", "xqmc|学期", "kkxymc|开课学院",
                "sksj|上课时间", "jxdd|上课地点", "xf|学分", "xkbjmc|选课来源", "sfytb|是否已退报");
        if ("N401605".equals(code)) return columns(
                "kcmc|课程名称", "jzgmc|教师", "tjztmc|评价状态", "jxbmc|教学班",
                "xsmc|学时类型", "jgmc|开课学院", "bfzpf|评价分数", "sksj|上课时间");
        if ("N255720".equals(code)) return columns(
                "kcmc|课程名称", "kch|课程代码", "cxxnmc|重修学年", "cxxqmc|重修学期",
                "xf|学分", "kkbmmc|开课学院", "kclbmc|课程类别", "cxzt|重修状态");
        if ("N155015".equals(code)) return columns(
                "kcmc|课程名称", "kch|课程代码", "jxbmc|教学班", "jsxm|教师姓名",
                "lrztmc|录入状态", "xnmc|学年", "xqmmc|学期", "xqmc|校区",
                "kkxy|开课学院", "kkztmc|开课状态", "kcxzmc|课程性质", "xf|学分",
                "sksj|上课时间", "jxdd|上课地点", "qsz|起始周", "zzz|终止周", "zxs|总学时");
        return new ArrayList<>();
    }

    private static List<JwxtGridParser.Column> columns(String... definitions) {
        List<JwxtGridParser.Column> result = new ArrayList<>();
        for (String definition : definitions) {
            String[] parts = definition.split("\\|", 2);
            result.add(new JwxtGridParser.Column(parts[0], parts[1]));
        }
        return result;
    }

    /** 供页面取卡片标题；每个表格的第一列就是真实主字段。 */
    public static String primaryKey(String code) {
        List<JwxtGridParser.Column> columns = columns(code);
        return columns.isEmpty() ? "" : columns.get(0).key;
    }

    /** 空教室查询的节次字典，来自 cdjy_cxXqjc.html 的 jcList。 */
    public static List<JwxtFormParser.Option> parseSections(String body) {
        List<JwxtFormParser.Option> result = new ArrayList<>();
        if (body == null) return result;
        try {
            JSONArray items = new JSONObject(body).optJSONArray("jcList");
            if (items == null) return result;
            for (int i = 0; i < items.length(); i++) {
                JSONObject item = items.optJSONObject(i);
                if (item == null) continue;
                String value = JwxtGridParser.stringValue(item.opt("JCMC"));
                if (value.isEmpty()) continue;
                String period = JwxtGridParser.stringValue(item.opt("RSDMC"));
                String time = JwxtGridParser.stringValue(item.opt("SJD"));
                String label = "第" + value + "节";
                if (!period.isEmpty()) label += " · " + period;
                if (!time.isEmpty()) label += " " + time;
                result.add(new JwxtFormParser.Option(value, label, false));
            }
        } catch (JSONException ignored) {
            // 调用方以空列表显示「节次字典加载失败」，不伪造节次。
        }
        return result;
    }
}
