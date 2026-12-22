package cn.ztu.campus.data;

import java.util.List;

/** 应用内使用的简单数据模型，避免引入第三方序列化库。 */
public final class Models {
    private Models() {}

    // —— 作息时间表（教务权威） ——
    // 节次 → 起止时间，由 JwxtClient 从教务 `/kbcx/xskbcx_cxRjc.html` 拉取并写入。
    // 各类只在这里取时间，不再各自硬编码五个时间段。
    private static String[] jcStart = new String[16]; // 下标 = 节次（1 起）
    private static String[] jcEnd = new String[16];
    private static int maxJc = 11;                    // 最后一节节次号（无数据时默认 11，对应「9-11节」）

    public static class SectionTime {
        public final int jc;        // 节次，1 起
        public final String start;  // 起始时间 "HH:mm"
        public final String end;    // 结束时间 "HH:mm"

        public SectionTime(int jc, String start, String end) {
            this.jc = jc;
            this.start = start == null ? "" : start;
            this.end = end == null ? "" : end;
        }
    }

    public static void clearSectionTimes() {
        jcStart = new String[16];
        jcEnd = new String[16];
        maxJc = 11;
    }

    public static void setSectionTime(int jc, String start, String end) {
        if (jc <= 0 || jc >= jcStart.length) return;
        jcStart[jc] = (start == null ? "" : start).trim();
        jcEnd[jc] = (end == null ? "" : end).trim();
        if (jc > maxJc) maxJc = jc;
    }

    public static int maxSection() {
        return maxJc;
    }

    public static boolean hasSectionTimes() {
        for (String s : jcStart) if (s != null && !s.isEmpty()) return true;
        return false;
    }

    /** 单节开始时间 "HH:mm"；取不到返回空串。 */
    public static String sectionStart(int jc) {
        if (jc < 1 || jc >= jcStart.length) return "";
        return jcStart[jc] == null ? "" : jcStart[jc];
    }

    /** 单节结束时间 "HH:mm"；取不到返回空串。 */
    public static String sectionEnd(int jc) {
        if (jc < 1 || jc >= jcEnd.length) return "";
        return jcEnd[jc] == null ? "" : jcEnd[jc];
    }

    /** 节次 from..to 的时间段文本，如 "08:00-09:40"；取不到时返回空串（不返回 null）。 */
    public static String sectionTimeText(int from, int to) {
        if (from < 1 || from >= jcStart.length || to < 1 || to >= jcEnd.length) return "";
        String s = jcStart[from];
        String e = jcEnd[to];
        if (s == null || s.isEmpty() || e == null || e.isEmpty()) return "";
        return s + "-" + e;
    }

    public static class Course {
        public String id;
        public String name;
        public String teacher;
        public String room;
        public int dayOfWeek; // 1=周一，7=周日
        public int section;   // 0=1-2节，1=3-4节，2=5-6节，3=7-8节，4=9-11节（课表格子定位用）
        public int startWeek;
        public int endWeek;
        public int colorIndex;
        public boolean custom;
        /** 真实起止节次（来自教务/接口的 ksjc-jsjc），0 表示未知，用 section 兜底。 */
        public int startSection;
        public int endSection;
        /** 单双周：0=每周，1=单周，2=双周。 */
        public int oddEven;
        /** 原始周次文本（如 "1-16"），用于详情展示。 */
        public String weeksText;

        public Course(String id, String name, String teacher, String room, int dayOfWeek,
                      int section, int startWeek, int endWeek, int colorIndex, boolean custom) {
            this.id = id;
            this.name = name;
            this.teacher = teacher;
            this.room = room;
            this.dayOfWeek = dayOfWeek;
            this.section = section;
            this.startWeek = startWeek;
            this.endWeek = endWeek;
            this.colorIndex = colorIndex;
            this.custom = custom;
        }

        /** 起始节次（1 起）：优先真实节次，缺失时按档位推导。 */
        public int startPeriod() {
            if (startSection > 0) return startSection;
            return Math.max(1, section * 2 + 1);
        }

        /** 结束节次（1 起）：优先真实节次，缺失时末档按作息表最大节次换算。 */
        public int endPeriod() {
            if (startSection > 0 && endSection >= startSection) return endSection;
            int from = Math.max(1, section * 2 + 1);
            return section >= 4 ? Math.max(from, Models.maxSection()) : from + 1;
        }

        public String sectionText() {
            if (startSection > 0 && endSection >= startSection) {
                return startSection == endSection ? startSection + "节" : startSection + "-" + endSection + "节";
            }
            // 未拿到真实节次时，按课表档位推导（1-2 / 3-4 / 5-6 / 7-8 / 9-末节）
            int from = Math.max(1, section * 2 + 1);
            int to = section >= 4 ? Models.maxSection() : from + 1;
            return from == to ? from + "节" : from + "-" + to + "节";
        }

        /** 本节次时间段（来自教务作息表），取不到时返回空串。 */
        public String sectionTime() {
            int from;
            int to;
            if (startSection > 0 && endSection >= startSection) {
                from = startSection;
                to = endSection;
            } else {
                from = Math.max(1, section * 2 + 1);
                to = section >= 4 ? Models.maxSection() : from + 1;
            }
            return Models.sectionTimeText(from, to);
        }

        /**
         * 这一周是否要上这门课（含单双周与周次范围判断）。
         * weeksText 支持 "1-16" / "1-12,14-16" / "9"（单周一次）/ "11-15" 四种形态，
         * 为空时才回落到 startWeek/endWeek。
         */
        public boolean activeInWeek(int week) {
            if (oddEven == 1 && week % 2 == 0) return false;
            if (oddEven == 2 && week % 2 == 1) return false;
            String text = weeksText == null ? "" : weeksText.trim();
            if (!text.isEmpty()) {
                for (String part : text.split("[,，]")) {
                    String p = part.trim();
                    if (p.isEmpty()) continue;
                    String[] range = p.split("-");
                    try {
                        int from = Integer.parseInt(range[0].trim());
                        int to = range.length > 1 ? Integer.parseInt(range[1].trim()) : from;
                        if (week >= from && week <= to) return true;
                    } catch (Exception ignored) { }
                }
                return false;
            }
            return week >= startWeek && week <= endWeek;
        }

        public String oddEvenText() {
            return oddEven == 1 ? "单周" : oddEven == 2 ? "双周" : "";
        }

        /**
         * 展示用的周次文本。缓存里存的是纯数字形态（"1-12,14-16" / "9"），
         * 这里统一渲染成教务习惯的「第1-12周,14-16周」/「第9周」，单双周补在后面。
         */
        public String weeksText() {
            String base;
            if (weeksText == null || weeksText.trim().isEmpty()) {
                base = startWeek == endWeek ? "第" + startWeek + "周" : "第" + startWeek + "-" + endWeek + "周";
            } else if (weeksText.contains("第")) {
                base = weeksText;
            } else {
                // 教务的写法是「第1-12周,14-16周」：只给第一段加「第」，后面各段直接接「周」。
                StringBuilder sb = new StringBuilder();
                for (String part : weeksText.split("[,，]")) {
                    String p = part.trim();
                    if (p.isEmpty()) continue;
                    if (sb.length() > 0) {
                        sb.append(',').append(p).append('周');
                    } else {
                        sb.append('第').append(p).append('周');
                    }
                }
                base = sb.length() == 0 ? weeksText : sb.toString();
            }
            String oe = oddEvenText();
            return oe.isEmpty() ? base : base + "（" + oe + "）";
        }
    }

    public static class Exam {
        public String id;
        public String course;
        public String type;
        public long timeMillis;
        public String room;
        public String seat;
        public String note;
        /** 考试结束时刻（从教务时段区间解析）；0 = 教务没给，状态判定走 Times.examEndMillis 默认时长。 */
        public long endMillis;

        public Exam(String id, String course, String type, long timeMillis, String room, String seat, String note) {
            this.id = id;
            this.course = course;
            this.type = type;
            this.timeMillis = timeMillis;
            this.room = room;
            this.seat = seat;
            this.note = note;
        }
    }

    public static class Grade {
        /** 学期 key，如 2026-2027-1。 */
        public String semester;
        public String course;
        /** 课程性质（kcxzmc / kclbmc）：学科基础课、必修课…… */
        public String type;
        public double credit;
        /** 数值总评；等级制成绩（优/合格/通过）没有数值时保持 0。 */
        public int score;
        /** 教务原始成绩文本（"86" / "优" / "合格"），只用于展示，不做任何换算。 */
        public String scoreText = "";
        /** 考核方式（ksxz）：考试 / 考查 / 补考一 / 重修，教务原样保留。 */
        public String examType = "";
        /** 教务给的绩点（jd）。教务没给时为 -1，不再用公式猜一个出来。 */
        public double schoolPoint = -1;
        /** 平时成绩（pscj），没有为 -1。 */
        public double usualScore = -1;
        /** 期末成绩（qmcj），没有为 -1。 */
        public double finalScore = -1;
        /** 排名（pm），教务原样文本。 */
        public String rank = "";
        /** 学分绩（xfjd = 绩点 × 学分），教务原样下发，没有为 -1。 */
        public double creditPoint = -1;

        public Grade(String semester, String course, String type, double credit, int score) {
            this.semester = semester;
            this.course = course;
            this.type = type;
            this.credit = credit;
            this.score = score;
            this.scoreText = score > 0 ? String.valueOf(score) : "";
        }

        /** 是否有可用于加权统计的数值成绩：等级制成绩不参与，避免把「优」编成 90 分。 */
        public boolean hasNumericScore() {
            return score > 0;
        }

        /** 教务是否下发了真实绩点。 */
        public boolean hasSchoolPoint() {
            return schoolPoint >= 0;
        }

        /** 教务是否下发了学分绩（绩点×学分）。 */
        public boolean hasCreditPoint() {
            return creditPoint >= 0;
        }

        /** 学分绩：优先教务下发值，没有时用 绩点×学分 现算（同一口径），仍不可得返回 -1。 */
        public double creditPointOrCompute() {
            if (hasCreditPoint()) return creditPoint;
            if (credit <= 0) return -1;
            if (!hasSchoolPoint() && !hasNumericScore()) return -1;
            return gradePoint() * credit;
        }

        /** 展示用成绩文本；教务没给成绩时返回「—」。 */
        public String scoreDisplay() {
            if (scoreText != null && !scoreText.trim().isEmpty()) return scoreText.trim();
            return score > 0 ? String.valueOf(score) : "—";
        }

        /**
         * 绩点：优先用教务下发的 jd；教务没给时按分数做线性估算，
         * 调用方通过 {@link #hasSchoolPoint()} 区分「真实绩点」与「估算绩点」。
         */
        public double gradePoint() {
            if (hasSchoolPoint()) return schoolPoint;
            if (!hasNumericScore()) return 0;
            return Math.min(4.0, Math.max(0.0, (score - 50) / 10.0));
        }
    }


    /** 班级通讯录条目（实测字段：XM 姓名、XH 学号、BMMC 部门、SJHM 手机、BJID 班级）。 */
    /**
     * 任课教师（本学期）。
     *
     * <p>数据来源：{@code /api/addressbook/getInitData} 返回数组里
     * {@code type=myCourseTeachers} 那一组的 {@code myCourseTeachers} 字段。
     * 实测字段：userName 姓名 / phone 手机号 / course 任教课程 / sex 性别 / userId 工号。</p>
     *
     * <p>范围：只有本学期在上的课的老师（实测 15 位），不是全校教师。
     * 学校接口没有提供全校教师通讯录（校园黄页 yellowPage 是空壳）。</p>
     */
    public static class CourseTeacher {
        public String userId;
        public String name;
        public String course;
        public String phone;
        public String sex;

        public CourseTeacher(String userId, String name, String course, String phone, String sex) {
            this.userId = userId;
            this.name = name;
            this.course = course;
            this.phone = phone;
            this.sex = sex;
        }

        /** 展示用：姓名（空则"未命名"）。 */
        public String displayName() {
            return name == null || name.trim().isEmpty() ? "未命名教师" : name.trim();
        }

        /** 展示用：课程（去掉尾部空格）。 */
        public String displayCourse() {
            return course == null ? "" : course.trim();
        }
    }

    public static class Contact {
        public String id;
        public String name;
        public String userId;
        public String department;
        public String phone;

        public Contact(String id, String name, String userId, String department, String phone) {
            this.id = id;
            this.name = name;
            this.userId = userId;
            this.department = department;
            this.phone = phone;
        }
    }

    public static class News {
        public String id;
        public String title;
        public String category;
        public String date;
        public String summary;
        public String content;
        public int readCount;

        public News(String id, String title, String category, String date, String summary, String content, int readCount) {
            this.id = id;
            this.title = title;
            this.category = category;
            this.date = date;
            this.summary = summary;
            this.content = content;
            this.readCount = readCount;
        }
    }
}
