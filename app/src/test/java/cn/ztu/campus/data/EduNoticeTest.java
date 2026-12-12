package cn.ztu.campus.data;

import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;

public class EduNoticeTest {

    private static final String SAMPLE =
            "<rss><channel><title><![CDATA[频道]]></title>"
            + "<item><title><![CDATA[关于开展实验安全培训的通知]]></title>"
            + "<link><![CDATA[http://jwc.ztu.edu.cn/info/1193/5124.htm]]></link>"
            + "<pubDate>Thu, 3 Dec 2026 07:48:01 GMT</pubDate></item>"
            + "<item><title><![CDATA[关于领取普通话证书的通知]]></title>"
            + "<link><![CDATA[http://jwc.ztu.edu.cn/info/1193/5000.htm]]></link>"
            + "<pubDate>Fri, 25 Nov 2026 14:30:00 GMT</pubDate></item>"
            + "</channel></rss>";

    @Test public void parseItems() {
        List<EduNotice.Item> items = EduNotice.parse(SAMPLE);
        assertEquals(2, items.size());
        assertEquals("关于开展实验安全培训的通知", items.get(0).title);
        assertEquals("http://jwc.ztu.edu.cn/info/1193/5124.htm", items.get(0).link);
    }

    @Test public void dateFormatted() {
        List<EduNotice.Item> items = EduNotice.parse(SAMPLE);
        assertEquals("2026-12-03", items.get(0).date);
        assertEquals("2026-11-25", items.get(1).date);
    }

    @Test public void emptyAndNull() {
        assertTrue(EduNotice.parse(null).isEmpty());
        assertTrue(EduNotice.parse("").isEmpty());
        assertTrue(EduNotice.parse("<rss></rss>").isEmpty());
    }

    @Test public void titleInChannelIgnored() {
        // 频道标题不应被当成通知
        List<EduNotice.Item> items = EduNotice.parse(
                "<rss><channel><title><![CDATA[频道]]></title></channel></rss>");
        assertTrue(items.isEmpty());
    }
}
