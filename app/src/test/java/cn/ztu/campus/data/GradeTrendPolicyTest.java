package cn.ztu.campus.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class GradeTrendPolicyTest {

    @Test public void sortsSemestersAndCalculatesWeightedGpa() {
        Map<String, List<Models.Grade>> data = new LinkedHashMap<>();
        data.put("2025-2026-2", Arrays.asList(grade("2025-2026-2", 80, 2)));
        data.put("2024-2025-1", Arrays.asList(
                grade("2024-2025-1", 90, 4), grade("2024-2025-1", 70, 2)));
        List<GradeTrendPolicy.Point> points = GradeTrendPolicy.build(data);
        assertEquals(2, points.size());
        assertEquals("2024-2025-1", points.get(0).semester);
        assertEquals(3.3333333333, points.get(0).gpa, 0.0001);
        assertEquals("2025-2026-2", points.get(1).semester);
        assertEquals(3.0, points.get(1).gpa, 0.0001);
    }

    @Test public void emptyAndUncomputableTermsAreSkippedNotZero() {
        Map<String, List<Models.Grade>> data = new LinkedHashMap<>();
        data.put("2024-2025-1", new ArrayList<Models.Grade>());
        data.put("2025-2026-1", Arrays.asList(new Models.Grade(
                "2025-2026-1", "待出分", "必修", 3, 0)));
        data.put("2025-2026-2", Arrays.asList(grade("2025-2026-2", 90, 3)));
        List<GradeTrendPolicy.Point> points = GradeTrendPolicy.build(data);
        assertEquals(1, points.size());
        assertEquals("2025-2026-2", points.get(0).semester);
        assertTrue(Double.isNaN(GradeTrendPolicy.summarize(data.get("2024-2025-1")).gpa));
        assertEquals(0, GradeTrendPolicy.summarize(data.get("2025-2026-1")).credits, 0.0);
    }

    @Test public void schoolPointTakesPriorityIncludingRealZero() {
        Models.Grade grade = grade("2025-2026-1", 95, 3);
        grade.schoolPoint = 0;
        GradeTrendPolicy.Summary summary = GradeTrendPolicy.summarize(Arrays.asList(grade));
        assertEquals(0, summary.gpa, 0.0);
        assertEquals(3, summary.credits, 0.0);
        assertFalse(summary.estimated);
    }

    @Test public void mixedSchoolAndEstimatedPointsAreMarked() {
        Models.Grade school = grade("2025-2026-1", 90, 2);
        school.schoolPoint = 3.7;
        GradeTrendPolicy.Summary summary = GradeTrendPolicy.summarize(Arrays.asList(
                school, grade("2025-2026-1", 80, 2)));
        assertEquals(3.35, summary.gpa, 0.0001);
        assertTrue(summary.estimated);
    }

    @Test public void gradeOnlyCourseWithoutSchoolPointIsNotFakeZero() {
        Models.Grade grade = new Models.Grade("2025-2026-1", "劳动教育", "必修", 1, 0);
        grade.scoreText = "合格";
        assertEquals(0, GradeTrendPolicy.summarize(Arrays.asList(grade)).credits, 0.0);
    }

    @Test public void shortLabelsFitTwoLines() {
        assertEquals("25-26\n秋", GradeTrendPolicy.shortLabel("2025-2026-1"));
        assertEquals("25-26\n春", GradeTrendPolicy.shortLabel("2025-2026-2"));
        assertEquals("25-26\n短", GradeTrendPolicy.shortLabel("2025-2026-3"));
        assertEquals("unknown", GradeTrendPolicy.shortLabel("unknown"));
    }

    @Test public void malformedKeysHaveStableOrdering() {
        assertTrue(GradeTrendPolicy.compareSemesters("2025-2026-2", "bad") < 0);
        assertTrue(GradeTrendPolicy.compareSemesters("2025-2026-2", "2025-2026-10") < 0);
        assertEquals(0, GradeTrendPolicy.compareSemesters("bad", "bad"));
    }

    private static Models.Grade grade(String semester, int score, double credit) {
        return new Models.Grade(semester, "课程", "必修", credit, score);
    }
}
