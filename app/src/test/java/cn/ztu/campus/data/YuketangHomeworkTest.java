package cn.ztu.campus.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import cn.ztu.campus.yuketang.YuketangHomework;

/** 雨课堂作业解析与提醒策略（fixture 口径来自长江雨课堂网页版实测结构）。 */
public class YuketangHomeworkTest {

    private static final String COURSES = "{\"code\":0,\"msg\":\"OK\",\"data\":{\"list\":["
            + "{\"classroom_id\":\"cls-1\",\"name\":\"2026秋 数据结构01班\","
            + "\"course\":{\"id\":\"c-1\",\"name\":\"数据结构与算法\"}},"
            + "{\"classroom_id\":\"cls-2\",\"name\":\"计算机网络02班\","
            + "\"course\":{\"id\":\"c-2\",\"name\":\"计算机网络\"}}"
            + "]}}";

    private static final String LOGS = "{\"code\":0,\"msg\":\"OK\",\"data\":{\"has_more\":false,"
            + "\"activities\":["
            + "{\"id\":\"act-1\",\"type\":2,\"title\":\"第01讲课件\",\"create_time\":1763860000},"
            + "{\"id\":\"act-2\",\"type\":19,\"title\":\"<b>章节习题：最短路径</b>\",\"create_time\":1763860000,"
            + "\"content\":{\"leaf_id\":\"leaf-1\",\"score_d\":1765500000,\"is_assessed\":false}},"
            + "{\"id\":\"act-3\",\"type\":19,\"title\":\"作业一\",\"create_time\":1763800000,"
            + "\"content\":{\"leaf_id\":\"leaf-2\",\"score_d\":0,\"is_assessed\":true}}"
            + "]}}";

    @Test
    public void parseCoursesReadsList() {
        List<YuketangHomework.Course> courses = YuketangHomework.parseCourses(COURSES);
        assertEquals(2, courses.size());
        assertEquals("cls-1", courses.get(0).classroomId);
        assertEquals("c-1", courses.get(0).courseId);
        assertEquals("数据结构与算法", courses.get(0).name);
        assertEquals("计算机网络", courses.get(1).name);
    }

    @Test
    public void parseCoursesRejectsFailureCode() {
        assertTrue(YuketangHomework.parseCourses("{\"code\":50000,\"msg\":\"UNAUTHENTICATED\"}").isEmpty());
        assertTrue(YuketangHomework.parseCourses("not json").isEmpty());
        assertTrue(YuketangHomework.parseCourses("").isEmpty());
    }

    @Test
    public void parseLogsPicksHomeworkOnly() {
        List<YuketangHomework> items = YuketangHomework.parseLogs(LOGS, "cls-1", "数据结构与算法");
        assertEquals(2, items.size());
        YuketangHomework hw = items.get(0);
        assertEquals("act-2", hw.id);
        assertEquals("章节习题：最短路径", hw.title); // HTML 标签被剥掉
        assertEquals(1765500000L * 1000L, hw.deadlineMillis); // score_d 秒 → 毫秒
        assertEquals(1763860000L * 1000L, hw.publishMillis);
        assertFalse(hw.submitted);
        assertEquals("cls-1", hw.classroomId);
        assertEquals("数据结构与算法", hw.courseName);
        // 已交 + 无截止
        YuketangHomework done = items.get(1);
        assertTrue(done.submitted);
        assertEquals(0L, done.deadlineMillis);
        assertFalse(YuketangHomework.hasMore(LOGS));
    }

    @Test
    public void parseLogsRejectsNonOk() {
        assertTrue(YuketangHomework.parseLogs("{\"code\":1}", "c", "n").isEmpty());
    }

    @Test
    public void urgencyThresholds() {
        long now = 1_000_000_000_000L;
        assertEquals(YuketangHomework.URGENCY_NO_DEADLINE, YuketangHomework.urgency(0, now));
        assertEquals(YuketangHomework.URGENCY_OVERDUE, YuketangHomework.urgency(now - 1, now));
        assertEquals(YuketangHomework.URGENCY_OVERDUE, YuketangHomework.urgency(now, now));
        assertEquals(YuketangHomework.URGENCY_CRITICAL,
                YuketangHomework.urgency(now + YuketangHomework.HOUR_MS, now));
        assertEquals(YuketangHomework.URGENCY_WARNING,
                YuketangHomework.urgency(now + 5 * YuketangHomework.HOUR_MS, now));
        assertEquals(YuketangHomework.URGENCY_SAFE,
                YuketangHomework.urgency(now + 48 * YuketangHomework.HOUR_MS, now));
    }

    @Test
    public void remainTextFormats() {
        long now = 1_000_000_000_000L;
        assertEquals("截止待定", YuketangHomework.remainText(0, now));
        assertEquals("已截止", YuketangHomework.remainText(now - 1000, now));
        assertEquals("剩 45 分钟", YuketangHomework.remainText(now + 45L * 60 * 1000L - 1L, now));
        assertEquals("剩 5 小时", YuketangHomework.remainText(now + 5L * 3600_000L - 1L, now));
        assertEquals("剩 2 天", YuketangHomework.remainText(now + 2L * 24 * 3600_000L - 1L, now));
        assertEquals("剩 2 天 3 小时", YuketangHomework.remainText(now + (2L * 24 + 3) * 3600_000L - 1L, now));
    }

    @Test
    public void dedupAndSortOrdersAndDedups() {
        long now = 1_000_000_000_000L;
        List<YuketangHomework> items = new ArrayList<>();
        items.add(hw("a", "已交", now + 10 * 3600_000L, true));
        items.add(hw("b", "安全", now + 48 * 3600_000L, false));
        items.add(hw("c", "紧急", now + 2 * 3600_000L, false));
        items.add(hw("b", "安全重复", now + 48 * 3600_000L, false)); // 同 id 去重
        items.add(hw("d", "无截止", 0L, false));
        items.add(hw("e", "已截止", now - 1000, false));
        List<YuketangHomework> sorted = YuketangHomework.dedupAndSort(items, now);
        assertEquals(5, sorted.size());
        assertEquals("c", sorted.get(0).id); // 未交最近截止最前
        assertEquals("b", sorted.get(1).id);
        assertEquals("d", sorted.get(2).id); // 未交无截止次之
        assertEquals("a", sorted.get(3).id); // 已交沉底
        assertEquals("e", sorted.get(4).id); // 已截止最后
    }

    @Test
    public void jsonRoundTrip() {
        long now = 1_000_000_000_000L;
        List<YuketangHomework> items = new ArrayList<>();
        items.add(hw("x", "作业X", now + 3600_000L, false));
        String json = YuketangHomework.toJson(items);
        List<YuketangHomework> back = YuketangHomework.fromJson(json);
        assertEquals(1, back.size());
        assertEquals("x", back.get(0).id);
        assertEquals("作业X", back.get(0).title);
        assertEquals(now + 3600_000L, back.get(0).deadlineMillis);
        assertTrue(YuketangHomework.fromJson("").isEmpty());
        assertTrue(YuketangHomework.fromJson("broken").isEmpty());
    }

    private static YuketangHomework hw(String id, String title, long deadline, boolean submitted) {
        YuketangHomework hw = new YuketangHomework();
        hw.id = id;
        hw.title = title;
        hw.courseName = "课程";
        hw.classroomId = "cls";
        hw.deadlineMillis = deadline;
        hw.submitted = submitted;
        return hw;
    }
}
