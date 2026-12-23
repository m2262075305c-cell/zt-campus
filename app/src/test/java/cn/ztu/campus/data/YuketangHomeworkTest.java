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

    // 2026-12-23 长江雨课堂实盘格式：成功字段是 errcode/errmsg，时间戳是 13 位毫秒，
    // type 19 的 content 不下发 is_assessed；type 5 是试卷/测验形式的作业。
    private static final String COURSES_ERRCODE = "{\"errcode\":0,\"errmsg\":\"Success\",\"data\":{\"list\":["
            + "{\"name\":\"周五 班\",\"classroom_id\":26770181,"
            + "\"course\":{\"id\":3700272,\"name\":\"2026年秋 艺术鉴赏\"}}"
            + "]}}";

    private static final String LOGS_ERRCODE_MS = "{\"errcode\":0,\"errmsg\":\"Success\",\"data\":{"
            + "\"activities\":["
            + "{\"type\":19,\"id\":36563738,\"title\":\"第四次作业\",\"create_time\":1797255160000,"
            + "\"content\":{\"leaf_id\":52706373,\"score_d\":1797609599000}},"
            + "{\"type\":5,\"id\":35400634,\"title\":\"马原第四次作业\",\"create_time\":1793607550000,"
            + "\"deadline\":1798678800000,\"problem_count\":72,\"progress\":72},"
            + "{\"type\":5,\"id\":35602719,\"title\":\"期末测试\",\"create_time\":1794194840000,"
            + "\"deadline\":0,\"problem_count\":40,\"progress\":40},"
            + "{\"type\":5,\"id\":36322264,\"title\":\"英语听写2\",\"create_time\":1796342492000,"
            + "\"deadline\":1797639300000,\"problem_count\":10,\"progress\":3},"
            + "{\"type\":14,\"id\":35110252,\"title\":\"PPT-10书法艺术\",\"create_time\":1792737026000}"
            + "],\"has_more\":false}}";

    @Test
    public void parseCoursesReadsErrcodeFormat() {
        List<YuketangHomework.Course> courses = YuketangHomework.parseCourses(COURSES_ERRCODE);
        assertEquals(1, courses.size());
        assertEquals("26770181", courses.get(0).classroomId);
        assertEquals("3700272", courses.get(0).courseId);
        assertEquals("2026年秋 艺术鉴赏", courses.get(0).name);
    }

    @Test
    public void parseLogsReadsErrcodeMillisAndQuiz() {
        List<YuketangHomework> items = YuketangHomework.parseLogs(
                LOGS_ERRCODE_MS, "25176137", "马克思主义基本原理");
        // type 19 作业 + type 5 有截止的 2 条试卷；无截止的试卷和课件被排除。
        assertEquals(3, items.size());
        YuketangHomework hw = items.get(0);
        assertEquals("36563738", hw.id);
        assertEquals("第四次作业", hw.title);
        assertEquals(1797609599000L, hw.deadlineMillis); // 毫秒原样保留
        assertEquals(1797255160000L, hw.publishMillis);
        assertEquals(YuketangHomework.KIND_HOMEWORK, hw.kind);
        assertFalse(hw.submitted); // is_assessed 没下发时不猜
        YuketangHomework quizDone = items.get(1);
        assertEquals(YuketangHomework.KIND_QUIZ, quizDone.kind);
        assertEquals(1798678800000L, quizDone.deadlineMillis);
        assertTrue(quizDone.submitted); // progress == problem_count
        YuketangHomework quizOpen = items.get(2);
        assertEquals("36322264", quizOpen.id);
        assertFalse(quizOpen.submitted); // progress 3/10
        assertFalse(YuketangHomework.hasMore(LOGS_ERRCODE_MS));
    }

    @Test
    public void jsonRoundTripKeepsKind() {
        List<YuketangHomework> items = new ArrayList<>();
        YuketangHomework quiz = hw("q1", "测验Q", 1798678800000L, false);
        quiz.kind = YuketangHomework.KIND_QUIZ;
        items.add(quiz);
        List<YuketangHomework> back = YuketangHomework.fromJson(YuketangHomework.toJson(items));
        assertEquals(1, back.size());
        assertEquals(YuketangHomework.KIND_QUIZ, back.get(0).kind);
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
