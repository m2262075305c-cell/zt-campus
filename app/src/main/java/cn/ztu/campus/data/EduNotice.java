package cn.ztu.campus.data;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 教务通知（教务处 RSS）解析，纯逻辑可做 JVM 测试。
 *
 * 数据源：教务处官网 RSS（公开，无需登录）：
 * jwc.ztu.edu.cn/system/resource/code/rss/rssfeed.jsp?type=list&treeid=1290&...
 * 只解析 <item> 内的 title/link/pubDate，不臆造内容。
 */
public final class EduNotice {
    private EduNotice() { }

    public static final String RSS_URL =
            "https://jwc.ztu.edu.cn/system/resource/code/rss/rssfeed.jsp"
                    + "?type=list&treeid=1290&viewid=271239&mode=10&dbname=vsb"
                    + "&owner=1413240410&ownername=jwc&contentid=167830&number=12";

    public static final class Item {
        public final String title;
        public final String link;
        public final String date;
        Item(String title, String link, String date) {
            this.title = title; this.link = link; this.date = date;
        }
    }

    private static final Pattern ITEM = Pattern.compile("<item>(.*?)</item>", Pattern.DOTALL);
    private static final Pattern TITLE = Pattern.compile("<title>\\s*<!\\[CDATA\\[(.*?)\\]\\]>\\s*</title>", Pattern.DOTALL);
    private static final Pattern TITLE_PLAIN = Pattern.compile("<title>(.*?)</title>", Pattern.DOTALL);
    private static final Pattern LINK = Pattern.compile("<link>\\s*<!\\[CDATA\\[(.*?)\\]\\]>\\s*</link>", Pattern.DOTALL);
    private static final Pattern LINK_PLAIN = Pattern.compile("<link>(.*?)</link>", Pattern.DOTALL);
    private static final Pattern DATE = Pattern.compile("<pubDate>(.*?)</pubDate>", Pattern.DOTALL);

    public static List<Item> parse(String xml) {
        List<Item> out = new ArrayList<>();
        if (xml == null || xml.isEmpty()) return out;
        Matcher m = ITEM.matcher(xml);
        while (m.find() && out.size() < 30) {
            String block = m.group(1);
            String title = firstMatch(block, TITLE, TITLE_PLAIN);
            if (title == null || title.trim().isEmpty()) continue;
            String link = firstMatch(block, LINK, LINK_PLAIN);
            String date = firstMatch(block, DATE, null);
            out.add(new Item(title.trim(), link == null ? "" : link.trim(),
                    fmtDate(date)));
        }
        return out;
    }

    private static String firstMatch(String block, Pattern cdata, Pattern plain) {
        Matcher m = cdata.matcher(block);
        if (m.find()) return m.group(1);
        if (plain != null) {
            Matcher p = plain.matcher(block);
            if (p.find()) return p.group(1);
        }
        return null;
    }

    /**
     * 详情链接统一升级为 https：学校 RSS 里给的是明文 http，
     * 而应用的网络安全策略只允许少数主机走明文，直接打开会被系统拦截。
     */
    public static String secureLink(String link) {
        if (link == null) return "";
        String s = link.trim();
        if (s.startsWith("http://")) return "https://" + s.substring(7);
        return s;
    }

    /** RSS 日期形如 "Thu, 3 Dec 2026 07:48:01 GMT"，取 yyyy-MM-dd 展示。 */
    static String fmtDate(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        // 简单取第 2~4 段（日 月 年）
        String[] parts = s.split("[ ,]+");
        if (parts.length >= 4) {
            String day = parts[1];
            String mon = monthNum(parts[2]);
            String year = parts[3];
            if (!mon.isEmpty()) return year + "-" + mon + "-" + (day.length() == 1 ? "0" + day : day);
        }
        return s;
    }

    private static String monthNum(String m) {
        switch (m) {
            case "Jan": return "01"; case "Feb": return "02"; case "Mar": return "03";
            case "Apr": return "04"; case "May": return "05"; case "Jun": return "06";
            case "Jul": return "07"; case "Aug": return "08"; case "Sep": return "09";
            case "Oct": return "10"; case "Nov": return "11"; case "Dec": return "12";
            default: return "";
        }
    }
}
