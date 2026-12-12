package cn.ztu.campus.data;

import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;

public class CampusAppsTest {

    private static final String SAMPLE = "["
            + "{\"YYID\":\"swzx-wddb\",\"YYMC\":\"我的待办\",\"YYMS\":\"待办\",\"YYFL\":\"555555\",\"URL\":\"http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index\",\"ZT\":\"1\"},"
            + "{\"YYID\":\"ydxg-xsqj\",\"YYMC\":\"请假申请\",\"YYFL\":\"0555560\",\"URL\":\"http://x\",\"ZT\":\"0\"},"
            + "{\"YYID\":\"ydxg-zxjsq\",\"YYMC\":\"助学金申请\",\"YYFL\":\"0555560\",\"URL\":\"http://y\",\"ZT\":\"1\"},"
            + "{\"YYID\":\"swzx-wxbx\",\"YYMC\":\"网信报修\",\"YYFL\":\"0555561\",\"URL\":\"http://z\",\"ZT\":\"1\"},"
            + "{\"YYID\":\"cjcx\",\"YYMC\":\"成绩查询\",\"YYFL\":\"0555556\",\"URL\":\"http://w\",\"ZT\":\"1\"}"
            + "]";

    @Test public void parseCountsAllRows() {
        assertEquals(5, CampusApps.parse(SAMPLE).size());
    }

    @Test public void categoryMapping() {
        assertEquals(CampusApps.CAT_SERVICE, CampusApps.categoryOf("555555"));
        assertEquals(CampusApps.CAT_SERVICE, CampusApps.categoryOf("0555561"));
        assertEquals(CampusApps.CAT_STUDENT, CampusApps.categoryOf("0555560"));
        assertEquals(CampusApps.CAT_OTHER, CampusApps.categoryOf("111111"));
        assertEquals(CampusApps.CAT_OTHER, CampusApps.categoryOf(null));
    }

    @Test public void filterOnlyEnabled() {
        List<CampusApps.App> all = CampusApps.parse(SAMPLE);
        List<CampusApps.App> student = CampusApps.filter(all, CampusApps.CAT_STUDENT);
        // 请假是停用(ZT=0)，只剩助学金
        assertEquals(1, student.size());
        assertEquals("助学金申请", student.get(0).name);
        assertEquals(1, CampusApps.filter(all, CampusApps.CAT_SERVICE).size() - 1); // 待办1 + 网信1 = 2, -1=1
        assertEquals(2, CampusApps.filter(all, CampusApps.CAT_SERVICE).size());
    }

    @Test public void openableRequiresUrlAndEnabled() {
        List<CampusApps.App> all = CampusApps.parse(SAMPLE);
        assertTrue(CampusApps.openable(all.get(0)));
        assertFalse(CampusApps.openable(all.get(1))); // 停用
    }

    @Test public void badJsonReturnsEmpty() {
        assertTrue(CampusApps.parse("not json").isEmpty());
        assertTrue(CampusApps.parse(null).isEmpty());
    }

    @Test public void skipRowsWithoutIdOrName() {
        String bad = "[{\"YYMC\":\"无名\"},{\"YYID\":\"a\"},{\"YYID\":\"x\",\"YYMC\":\"ok\",\"URL\":\"http://a\"}]";
        List<CampusApps.App> list = CampusApps.parse(bad);
        assertEquals(1, list.size());
        assertEquals("x", list.get(0).id);
    }
}
