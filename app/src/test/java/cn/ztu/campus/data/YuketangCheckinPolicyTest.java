package cn.ztu.campus.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import cn.ztu.campus.yuketang.YklLesson;
import cn.ztu.campus.yuketang.YuketangCheckinPolicy;
import cn.ztu.campus.yuketang.YuketangProtocol;

/**
 * 自动签到策略的回归测试。
 *
 * <p>这些用例保护的是「不重复签到」这条底线：签到接口每调一次，
 * 教师端就多一条记录。策略写错会直接把学生的考勤搞乱。
 */
public class YuketangCheckinPolicyTest {

    private static YklLesson lesson(long id, long startTime) {
        YklLesson lesson = new YklLesson();
        lesson.lessonId = id;
        lesson.classroomName = "班级" + id;
        lesson.courseName = "课程" + id;
        lesson.startTime = startTime;
        return lesson;
    }

    @Test
    public void nullLessonIsIgnored() {
        assertEquals(YuketangCheckinPolicy.Outcome.IGNORE,
                YuketangCheckinPolicy.decide(null, null, null, null, 3));
    }

    @Test
    public void zeroLessonIdIsIgnored() {
        YklLesson broken = lesson(0, 0);
        assertEquals(YuketangCheckinPolicy.Outcome.IGNORE,
                YuketangCheckinPolicy.decide(broken, null, null, null, 3));
    }

    @Test
    public void freshLessonShouldSign() {
        YklLesson target = lesson(1001, 0);
        assertEquals(YuketangCheckinPolicy.Outcome.SHOULD_SIGN,
                YuketangCheckinPolicy.decide(target,
                        Collections.<String>emptyList(), null, null, 3));
    }

    @Test
    public void alreadySignedIsSkipped() {
        YklLesson target = lesson(1001, 0);
        List<String> signed = Arrays.asList("1001");
        assertEquals(YuketangCheckinPolicy.Outcome.ALREADY_SIGNED,
                YuketangCheckinPolicy.decide(target, signed, null, null, 3));
    }

    @Test
    public void differentLessonIdIsNotTreatedAsSigned() {
        YklLesson target = lesson(1002, 0);
        List<String> signed = Arrays.asList("1001");
        assertEquals(YuketangCheckinPolicy.Outcome.SHOULD_SIGN,
                YuketangCheckinPolicy.decide(target, signed, null, null, 3));
    }

    @Test
    public void failuresBelowCapStillRetry() {
        YklLesson target = lesson(1001, 0);
        List<String> keys = Arrays.asList("1001");
        int[] counts = {2};
        assertEquals(YuketangCheckinPolicy.Outcome.SHOULD_SIGN,
                YuketangCheckinPolicy.decide(target,
                        Collections.<String>emptyList(), keys, counts, 3));
    }

    @Test
    public void failuresAtCapGiveUp() {
        YklLesson target = lesson(1001, 0);
        List<String> keys = Arrays.asList("1001");
        int[] counts = {3};
        assertEquals(YuketangCheckinPolicy.Outcome.GAVE_UP,
                YuketangCheckinPolicy.decide(target,
                        Collections.<String>emptyList(), keys, counts, 3));
    }

    @Test
    public void zeroMaxFailuresDisablesCap() {
        YklLesson target = lesson(1001, 0);
        List<String> keys = Arrays.asList("1001");
        int[] counts = {99};
        assertEquals(YuketangCheckinPolicy.Outcome.SHOULD_SIGN,
                YuketangCheckinPolicy.decide(target,
                        Collections.<String>emptyList(), keys, counts, 0));
    }

    @Test
    public void candidatesSkipSignedAndSortByStartTime() {
        List<YklLesson> lessons = new ArrayList<>();
        lessons.add(lesson(3, 3000));
        lessons.add(lesson(1, 1000));
        lessons.add(lesson(2, 2000));
        List<YklLesson> picked = YuketangCheckinPolicy.candidates(
                lessons, Arrays.asList("2"));

        assertEquals(2, picked.size());
        assertEquals(1L, picked.get(0).lessonId);
        assertEquals(3L, picked.get(1).lessonId);
    }

    @Test
    public void candidatesHandlesNullList() {
        assertTrue(YuketangCheckinPolicy.candidates(null, null).isEmpty());
    }

    @Test
    public void intervalSwitchesByLessonPresence() {
        assertEquals(YuketangCheckinPolicy.INTERVAL_WITH_LESSON_MS,
                YuketangCheckinPolicy.nextInterval(true));
        assertEquals(YuketangCheckinPolicy.INTERVAL_IDLE_MS,
                YuketangCheckinPolicy.nextInterval(false));
        // 有课必须比无课更频繁，否则会漏签
        assertTrue(YuketangCheckinPolicy.INTERVAL_WITH_LESSON_MS
                < YuketangCheckinPolicy.INTERVAL_IDLE_MS);
    }

    @Test
    public void autoSignSourceIsQrcode() {
        assertEquals(YuketangProtocol.SOURCE_QRCODE,
                YuketangCheckinPolicy.autoSignSource());
    }

    @Test
    public void pushRecordKeepsMostRecentAtEnd() {
        List<String> base = Arrays.asList("1", "2");
        List<String> updated = YuketangCheckinPolicy.pushRecord(base, "3");
        assertEquals(Arrays.asList("1", "2", "3"), updated);
    }

    @Test
    public void pushRecordDeduplicates() {
        List<String> base = Arrays.asList("1", "2", "3");
        List<String> updated = YuketangCheckinPolicy.pushRecord(base, "2");
        assertEquals(Arrays.asList("1", "3", "2"), updated);
        assertEquals(3, updated.size());
    }

    @Test
    public void pushRecordIgnoresEmptyInput() {
        List<String> base = Arrays.asList("1");
        assertEquals(Arrays.asList("1"),
                YuketangCheckinPolicy.pushRecord(base, ""));
        assertTrue(YuketangCheckinPolicy.pushRecord(null, null).isEmpty());
    }

    @Test
    public void pushRecordTrimsToCapacity() {
        List<String> base = new ArrayList<>();
        for (int i = 0; i < YuketangCheckinPolicy.MAX_RECORDS; i++) base.add(String.valueOf(i));
        List<String> updated = YuketangCheckinPolicy.pushRecord(base, "new");
        assertEquals(YuketangCheckinPolicy.MAX_RECORDS, updated.size());
        // 最旧的（"0"）被裁掉，最新的在末尾
        assertFalse(updated.contains("0"));
        assertEquals("new", updated.get(updated.size() - 1));
    }

    @Test
    public void lessonDisplayNamePrefersCourseName() {
        YklLesson target = lesson(1, 0);
        assertEquals("课程1", target.displayName());

        YklLesson noCourse = lesson(2, 0);
        noCourse.courseName = "";
        assertEquals("班级2", noCourse.displayName());

        YklLesson bare = new YklLesson();
        bare.lessonId = 9;
        assertEquals("课堂 9", bare.displayName());
    }

    @Test
    public void signedStateRequiresBothTokens() {
        YklLesson target = lesson(1, 0);
        assertFalse(target.isSignedIn());
        target.lessonToken = "token";
        assertFalse(target.isSignedIn());
        target.identityId = "100";
        assertTrue(target.isSignedIn());
    }
}
