package cn.ztu.campus.ui;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import cn.ztu.campus.data.JwxtAcademicParser;
import cn.ztu.campus.net.JwxtClient;

/**
 * 学业概况（原生界面）。
 *
 * <p>数据来源：教务「学生学业情况查询」页 <b>服务端渲染的 HTML 摘要</b>，
 * 由 {@link JwxtAcademicParser} 解析。这是唯一能从静态 HTML 稳定取到的部分。</p>
 *
 * <p><b>为什么不全部原生</b>：实测这 9 个教务页面的明细数据（分类学分树、评教列表、
 * 空教室结果等）都是页面 JS 通过 AJAX 动态拉取的，端点藏在压缩过的外部 JS 里，
 * 逐个反查成本高、且学校改版就失效。所以原生界面只做摘要；
 * 需要看明细时走「教务网页」入口（JwxtPageActivity），那边是真正的页面。</p>
 */
public class JwxtAcademicActivity extends Activity {
    /** 学业情况页的完整路径（带菜单码，缺了会 500）。 */
    private static final String PAGE =
            "/jwglxt/xsxy/xsxyqk_cxXsxyqkIndex.html?gnmkdm=N105515&layout=default";

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());

    private LinearLayout body;
    private TextView hint;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.init(this);

        LinearLayout root = Ui.linear(this, true);
        root.setBackground(Ui.pageBackground());
        ScrollView scroll = new ScrollView(this);
        body = Ui.linear(this, true);
        int pad = Ui.pagePadding(this);
        body.setPadding(pad, Ui.dp(this, 14), pad, Ui.dp(this, 24));
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(root);

        body.addView(Ui.title(this, "学业概况"));
        TextView sub = Ui.caption(this, "来自教务「学生学业情况查询」，统计口径以学校为准。");
        sub.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 12));
        body.addView(sub);

        TextView refresh = Ui.button(this, "刷新");
        refresh.setOnClickListener(v -> load(true));
        body.addView(refresh);

        hint = Ui.caption(this, "");
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, Ui.dp(this, 12), 0, 0);
        body.addView(hint);

        load(false);
    }

    private void load(boolean force) {
        hint.setText("正在加载…");
        worker.execute(() -> {
            final String html = JwxtClient.fetchPageHtml(PAGE);
            final JwxtAcademicParser.Summary s =
                    html == null ? null : JwxtAcademicParser.parse(html);
            ui.post(() -> render(s, html == null));
        });
    }

    private void render(JwxtAcademicParser.Summary s, boolean fetchFailed) {
        // 清掉上次渲染的卡片（保留标题/说明/按钮/提示）
        while (body.getChildCount() > 4) {
            body.removeViewAt(body.getChildCount() - 1);
        }

        if (fetchFailed) {
            hint.setText("加载失败：教务会话可能已失效，请到「我的 → 统一身份认证登录教务」重新登录。");
            return;
        }
        if (s == null || !s.hasAny()) {
            hint.setText("没有取到学业数据。可能是教务未同步，或页面结构有变化。");
            return;
        }
        hint.setText("");

        // 主卡片：GPA 大数字 + 修读明细
        LinearLayout card = Ui.card(this);
        if (!TextUtils.isEmpty(s.name)) {
            card.addView(Ui.bold(this, s.name + " 同学", 16, Ui.TEXT));
        }

        LinearLayout gpaRow = Ui.linear(this, false);
        gpaRow.setGravity(Gravity.CENTER_VERTICAL);
        gpaRow.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 4));
        LinearLayout gpaBox = Ui.linear(this, true);
        gpaBox.setGravity(Gravity.CENTER);
        gpaBox.addView(Ui.bold(this, s.gpa == null ? "—" : s.gpa, 34, Ui.PRIMARY));
        gpaBox.addView(Ui.text(this, "平均学分绩点 GPA", 11, Ui.MUTED));
        gpaRow.addView(gpaBox, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        card.addView(gpaRow);

        if (!TextUtils.isEmpty(s.statTime)) {
            TextView t = Ui.caption(this, "统计时间 " + s.statTime);
            t.setGravity(Gravity.CENTER);
            card.addView(t);
        }
        body.addView(card);
        body.addView(Ui.space(this, 12));

        // 修读门数明细
        LinearLayout grid = Ui.card(this);
        grid.addView(Ui.bold(this, "课程修读情况", 14, Ui.TEXT));
        grid.addView(metricRow("计划总课程", s.totalCourses, Ui.TEXT));
        grid.addView(metricRow("已通过", s.passed, Ui.GREEN));
        grid.addView(metricRow("未通过", s.failed, s.failed > 0 ? Ui.RED : Ui.MUTED));
        grid.addView(metricRow("未修", s.notTaken, Ui.MUTED));
        grid.addView(metricRow("在读", s.reading, Ui.BLUE));
        body.addView(grid);
        body.addView(Ui.space(this, 12));

        // 明细入口：跳网页版
        TextView more = Ui.outlineButton(this, "查看各课程类别明细（网页版）");
        more.setOnClickListener(v -> {
            android.content.Intent it = new android.content.Intent(this, JwxtPageActivity.class);
            it.putExtra(JwxtPageActivity.EXTRA_TITLE, "学业明细");
            it.putExtra(JwxtPageActivity.EXTRA_PATH, PAGE);
            startActivity(it);
        });
        body.addView(more);

        TextView note = Ui.caption(this,
                "明细（各课程类别学分要求、每门课状态）由学校页面动态加载，请用上面的网页版查看。");
        note.setPadding(0, Ui.dp(this, 10), 0, 0);
        body.addView(note);
    }

    /** 一行指标：左标签右数值。取不到（-1）显示「—」，不显示 0。 */
    private View metricRow(String label, int value, int valueColor) {
        LinearLayout row = Ui.linear(this, false);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Ui.dp(this, 10), 0, 0);
        row.addView(Ui.text(this, label, 14, Ui.MUTED),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        String text = value < 0 ? "—" : (value + " 门");
        row.addView(Ui.bold(this, text, 15, value < 0 ? Ui.MUTED : valueColor));
        return row;
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        worker.shutdownNow();
    }
}
