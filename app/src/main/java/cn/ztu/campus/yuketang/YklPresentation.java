package cn.ztu.campus.yuketang;

import java.util.ArrayList;
import java.util.List;

/** 一次课件（presentation）的全部内容：所有页与所有题目。 */
public final class YklPresentation {
    public String presentationId = "";
    public final List<Slide> slides = new ArrayList<>();
    public final List<YklProblem> problems = new ArrayList<>();

    public static final class Slide {
        public String id = "";
        public int pageIndex;
        /** 课件页渲染图 URL；服务端只给图，不给原始 pptx。 */
        public String cover = "";
        public YklProblem problem;
    }

    public YklProblem findByProblemId(long problemId) {
        for (YklProblem problem : problems) {
            if (problem.problemId == problemId) return problem;
        }
        return null;
    }

    public YklProblem findByPage(int pageIndex) {
        for (YklProblem problem : problems) {
            if (problem.pageIndex == pageIndex) return problem;
        }
        return null;
    }

    /** 有题目页码的集合，用于讲义目录标注。 */
    public List<Integer> problemPages() {
        List<Integer> pages = new ArrayList<>();
        for (YklProblem problem : problems) pages.add(problem.pageIndex);
        return pages;
    }

    public boolean isEmpty() {
        return slides.isEmpty();
    }
}
