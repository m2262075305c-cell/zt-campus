package cn.ztu.campus.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

import cn.ztu.campus.data.Models;

public class ScheduleWidgetModelTest {
    private Models.Course course(String name, int day, int from, boolean custom) {
        Models.Course c = new Models.Course(name, name, "教师", "韶华楼422", day, 0, 1, 20, 0, custom);
        c.startSection = from;
        c.endSection = from + 1;
        c.weeksText = "1-20";
        return c;
    }

    @Test public void filtersRealWeekAndSortsByPeriod() {
        Models.Course late = course("晚课", 1, 5, false);
        Models.Course early = course("早课", 1, 1, false);
        Models.Course otherDay = course("明天", 2, 1, false);
        ScheduleWidgetModel m = ScheduleWidgetModel.build(Arrays.asList(late, otherDay, early), 4, true, 1, 3);
        assertEquals(2, m.totalToday);
        assertEquals("早课", m.entries.get(0).name);
        assertEquals("1-2节", m.entries.get(0).period);
        assertEquals("晚课", m.entries.get(1).name);
    }

    @Test public void oddEvenAndOutOfWeekAreExcluded() {
        Models.Course c = course("单周课", 1, 1, false);
        c.oddEven = 1;
        assertEquals(0, ScheduleWidgetModel.build(Arrays.asList(c), 2, true, 1, 3).totalToday);
        assertEquals(1, ScheduleWidgetModel.build(Arrays.asList(c), 3, true, 1, 3).totalToday);
        c.startWeek = 8; c.endWeek = 10; c.weeksText = "8-10"; c.oddEven = 0;
        assertEquals(0, ScheduleWidgetModel.build(Arrays.asList(c), 3, true, 1, 3).totalToday);
    }

    @Test public void unknownWeekNeverPretendsWeekOne() {
        Models.Course remote = course("教务课", 1, 1, false);
        ScheduleWidgetModel m = ScheduleWidgetModel.build(Arrays.asList(remote), 0, false, 1, 3);
        assertEquals(0, m.totalToday);
        assertTrue(m.emptyMessage.contains("周次尚未确定"));
        Models.Course custom = course("我的课", 1, 2, true);
        m = ScheduleWidgetModel.build(Arrays.asList(remote, custom), 0, false, 1, 3);
        assertEquals(1, m.totalToday);
        assertEquals("我的课", m.entries.get(0).name);
    }

    @Test public void overflowAndEmptyStatesAreHonest() {
        List<Models.Course> list = new ArrayList<>();
        for (int i = 0; i < 5; i++) list.add(course("课程" + i, 1, i + 1, false));
        ScheduleWidgetModel m = ScheduleWidgetModel.build(list, 4, true, 1, 3);
        assertEquals(3, m.entries.size());
        assertEquals(2, m.overflowCount());
        assertTrue(m.accessibilityText().contains("另有2门课"));
        m = ScheduleWidgetModel.build(new ArrayList<>(), 4, true, 1, 3);
        assertTrue(m.emptyMessage.contains("尚未同步课表"));
        m = ScheduleWidgetModel.build(Arrays.asList(course("明天", 2, 1, false)), 4, true, 1, 3);
        assertEquals("今天没有课", m.emptyMessage);
    }


    @Test public void parseSpan_readsClockRange() {
        int[] s = ScheduleWidgetModel.parseSpan("08:00-09:40");
        assertEquals(480, s[0]);
        assertEquals(580, s[1]);
        assertEquals(-1, ScheduleWidgetModel.parseSpan("")[0]);
        assertEquals(-1, ScheduleWidgetModel.parseSpan("bad")[1]);
    }

    @Test public void status_marksCurrentAndNext() {
        cn.ztu.campus.data.Models.clearSectionTimes();
        cn.ztu.campus.data.Models.setSectionTime(1, "08:00", "08:45");
        cn.ztu.campus.data.Models.setSectionTime(2, "08:55", "09:40");
        cn.ztu.campus.data.Models.setSectionTime(3, "10:00", "10:45");
        cn.ztu.campus.data.Models.setSectionTime(4, "10:55", "11:40");
        Models.Course first = course("第一门", 1, 1, false);
        Models.Course second = course("第二门", 1, 3, false);
        List<Models.Course> list = Arrays.asList(first, second);

        ScheduleWidgetModel during = ScheduleWidgetModel.build(list, 4, true, 1, 3, 9 * 60);
        assertEquals(ScheduleWidgetModel.STATUS_NOW, during.entries.get(0).status);
        assertEquals(ScheduleWidgetModel.STATUS_NEXT, during.entries.get(1).status);

        ScheduleWidgetModel between = ScheduleWidgetModel.build(list, 4, true, 1, 3, 9 * 60 + 50);
        assertEquals(ScheduleWidgetModel.STATUS_NONE, between.entries.get(0).status);
        assertEquals(ScheduleWidgetModel.STATUS_NEXT, between.entries.get(1).status);

        ScheduleWidgetModel after = ScheduleWidgetModel.build(list, 4, true, 1, 3, 12 * 60);
        assertEquals(ScheduleWidgetModel.STATUS_NONE, after.entries.get(0).status);
        assertEquals(ScheduleWidgetModel.STATUS_NONE, after.entries.get(1).status);
        cn.ztu.campus.data.Models.clearSectionTimes();
    }
}
