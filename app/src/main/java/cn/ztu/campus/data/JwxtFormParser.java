package cn.ztu.campus.data;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 从教务服务端 HTML 读取下拉框及其真实选项，避免硬编码学期、学院等字典。 */
public final class JwxtFormParser {
    private JwxtFormParser() { }

    public static final class Option {
        public final String value;
        public final String label;
        public final boolean selected;

        public Option(String value, String label, boolean selected) {
            this.value = value;
            this.label = label;
            this.selected = selected;
        }
    }

    public static final class Select {
        public final String id;
        public final List<Option> options = new ArrayList<>();

        Select(String id) { this.id = id; }

        public int selectedIndex() {
            for (int i = 0; i < options.size(); i++) if (options.get(i).selected) return i;
            return options.isEmpty() ? -1 : 0;
        }

        public String selectedValue() {
            int index = selectedIndex();
            return index < 0 ? "" : options.get(index).value;
        }
    }

    private static final Pattern SELECT = Pattern.compile(
            "(?is)<select\\b([^>]*)>([\\s\\S]*?)</select>");
    private static final Pattern OPTION = Pattern.compile(
            "(?is)<option\\b([^>]*)>([\\s\\S]*?)</option>");

    public static List<Select> parseSelects(String html) {
        List<Select> result = new ArrayList<>();
        if (html == null) return result;
        Matcher sm = SELECT.matcher(html);
        while (sm.find()) {
            String id = attribute(sm.group(1), "id");
            if (id.isEmpty()) continue;
            Select select = new Select(id);
            Matcher om = OPTION.matcher(sm.group(2));
            while (om.find()) {
                String attrs = om.group(1);
                String label = text(om.group(2));
                String value = attribute(attrs, "value");
                // value="" 是「全部」等选项的真实空值，不能误换成显示文字。
                if (!attrPresent(attrs, "value")) value = label;
                select.options.add(new Option(value, label,
                        attrPresent(attrs, "selected")));
            }
            result.add(select);
        }
        return result;
    }

    public static Select find(List<Select> selects, String id) {
        for (Select select : selects) if (select.id.equals(id)) return select;
        return null;
    }

    private static String attribute(String attrs, String name) {
        Matcher matcher = Pattern.compile("(?is)\\b" + Pattern.quote(name)
                + "\\s*=\\s*(['\"])(.*?)\\1").matcher(attrs);
        return matcher.find() ? text(matcher.group(2)) : "";
    }

    private static boolean attrPresent(String attrs, String name) {
        return Pattern.compile("(?is)\\b" + Pattern.quote(name) + "(?:\\s|=|>|$)")
                .matcher(attrs).find();
    }

    private static String text(String html) {
        return html.replaceAll("(?s)<[^>]+>", "").replace("&nbsp;", " ")
                .replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")
                .replaceAll("\\s+", " ").trim();
    }
}
