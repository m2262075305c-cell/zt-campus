package cn.ztu.campus.data;

import java.util.ArrayList;
import java.util.List;

/**
 * 教务学生功能清单（真实名称 + 路径 + 菜单码）。
 *
 * <p><b>名称全部来自实测</b>：把每个页面抓下来、取正文里第一个中文标题，
 * 不是按路径缩写猜的。这一点很重要——之前按 `cxXstssq` 猜成「空教室查询」，
 * 实际是「学生退书申请」；真正的空教室是 `cdjy_cxKxcdlb`（查询空闲教室）。</p>
 *
 * <p><b>为什么 URL 必须带 {@code ?gnmkdm=<菜单码>&layout=default}</b>：
 * 实测缺这个参数时正方返回 HTTP 500「系统维护页面」，连已实现的课表/成绩也会 500。</p>
 *
 * <p><b>范围</b>：这些都是<b>学生本人</b>有权访问的功能页，不含任何他人数据。</p>
 *
 * <p>核对记录（2026-12-04，模拟器 + 真实账号，逐页取正文标题）：
 * N2155 查询空闲教室 / N255010 选课名单查询 / N253512 自主选课 /
 * N1532 个人培养方案 / N401605 学生评价 / N100801 查询个人信息 /
 * N105515 学生学业情况查询 / N105505 学籍预警查询 / N255720 重修课程查询 /
 * N155015 教学日历查看 / N824203 学生退书申请 / N253520 教材预订。</p>
 */
public final class JwxtFeatures {
    /** 一个教务功能页。 */
    public static final class Feature {
        public final String code;
        public final String title;
        public final String path;
        public final String summary;

        Feature(String code, String title, String path, String summary) {
            this.code = code;
            this.title = title;
            this.path = path;
            this.summary = summary;
        }
    }

    private JwxtFeatures() { }

    private static final String B = "/jwglxt";

    /**
     * 学生功能清单，按实用性排序。
     * 每条都实测过 HTTP 200 且正文标题与 title 一致。
     */
    public static List<Feature> all() {
        List<Feature> list = new ArrayList<>();
        list.add(new Feature("N2155", "查询空闲教室",
                B + "/cdjy/cdjy_cxKxcdlb.html?gnmkdm=N2155&layout=default",
                "按学年学期查哪间教室没课"));
        list.add(new Feature("N255010", "选课名单查询",
                B + "/xkcx/xkmdcx_cxXkmdcxIndex.html?gnmkdm=N255010&layout=default",
                "查看本学期已选课程"));
        list.add(new Feature("N253512", "自主选课",
                B + "/xsxk/zzxkyzb_cxZzxkYzbIndex.html?gnmkdm=N253512&layout=default",
                "选课期间提交志愿"));
        list.add(new Feature("N1532", "个人培养方案",
                B + "/xspyfagl/xspyfaxxwh_cxXsPyfaxxwhIndex.html?gnmkdm=N1532&layout=default",
                "查看专业培养方案与学分要求"));
        list.add(new Feature("N105515", "学生学业情况查询",
                B + "/xsxy/xsxyqk_cxXsxyqkIndex.html?gnmkdm=N105515&layout=default",
                "已修学分与成绩统计"));
        list.add(new Feature("N105505", "学籍预警查询",
                B + "/xjyj/xjyj_cxXjyjIndex.html?gnmkdm=N105505&layout=default",
                "学籍与学业预警信息"));
        list.add(new Feature("N401605", "学生评价",
                B + "/xspjgl/xspj_cxXspjIndex.html?gnmkdm=N401605&layout=default",
                "期末对任课教师评教"));
        list.add(new Feature("N255720", "重修课程查询",
                B + "/cxkccx/cxkccx_cxCxkccxIndex.html?gnmkdm=N255720&layout=default",
                "可重修的课程与安排"));
        list.add(new Feature("N100801", "查询个人信息",
                B + "/xsxxxggl/xsgrxxwh_cxXsGrxx.html?gnmkdm=N100801&layout=default",
                "学号、专业、入学年月等"));
        list.add(new Feature("N155015", "教学日历查看",
                B + "/jsjxrl/jsjxrl_cxJsjxrlCkIndex.html?gnmkdm=N155015&layout=default",
                "查看教学日历与周次安排"));
        return list;
    }
}
