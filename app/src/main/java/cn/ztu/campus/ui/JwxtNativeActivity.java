package cn.ztu.campus.ui;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import cn.ztu.campus.data.JwxtFeatureParser;
import cn.ztu.campus.data.JwxtFeatures;
import cn.ztu.campus.data.JwxtFormParser;
import cn.ztu.campus.data.JwxtGridParser;
import cn.ztu.campus.data.JwxtStateParser;
import cn.ztu.campus.data.JwxtWarningParser;
import cn.ztu.campus.net.JwxtClient;
import cn.ztu.campus.net.UrlEncode;

/** 教务学生功能的原生界面：原生表单、卡片、分页与空态，不内嵌学校网页。 */
public class JwxtNativeActivity extends Activity {
    public static final String EXTRA_CODE = "code";
    private static final int PAGE_SIZE = 50;

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Map<String, Spinner> spinners = new LinkedHashMap<>();
    private final Map<String, EditText> editors = new LinkedHashMap<>();

    private JwxtFeatures.Feature feature;
    private ScrollView scroll;
    private LinearLayout body;
    private LinearLayout results;
    private LinearLayout queryForm;
    private TextView status;
    private List<JwxtFormParser.Select> selects = new ArrayList<>();
    private String pageNotice = "";
    private int page = 1;
    private int total = -1;
    private boolean loading;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.init(this);
        String code = getIntent().getStringExtra(EXTRA_CODE);
        for (JwxtFeatures.Feature item : JwxtFeatures.all()) {
            if (item.code.equals(code)) feature = item;
        }
        if (feature == null) {
            finish();
            return;
        }

        LinearLayout root = Ui.linear(this, true);
        root.setBackground(Ui.pageBackground());
        scroll = new ScrollView(this);
        body = Ui.linear(this, true);
        int pad = Ui.pagePadding(this);
        body.setPadding(pad, Ui.dp(this, 14), pad, Ui.dp(this, 24));
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(root);

        body.addView(Ui.topBar(this, feature.title, this::finish));
        TextView subtitle = Ui.caption(this, feature.summary + " · 数据来自学校教务系统");
        subtitle.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 12));
        body.addView(subtitle);

        if (isStatePage()) {
            addRefresh("刷新", () -> loadState());
            addStatusAndResults();
            loadState();
        } else if ("N401605".equals(feature.code)) {
            addRefresh("刷新", () -> query(1));
            addStatusAndResults();
            query(1);
        } else {
            status = Ui.caption(this, "正在加载查询条件…");
            status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            body.addView(status);
            results = Ui.linear(this, true);
            body.addView(results);
            loadForm();
        }
    }

    private boolean isStatePage() {
        return "N1532".equals(feature.code) || "N253512".equals(feature.code);
    }

    private void addRefresh(String label, Runnable action) {
        TextView button = Ui.button(this, label);
        button.setOnClickListener(v -> action.run());
        body.addView(button);
    }

    private void addStatusAndResults() {
        status = Ui.caption(this, "");
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        status.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 8));
        body.addView(status);
        results = Ui.linear(this, true);
        body.addView(results);
    }

    private void loadState() {
        if (loading) return;
        loading = true;
        status.setText("正在加载…");
        worker.execute(() -> {
            String html = JwxtClient.fetchPageHtml(feature.path);
            String message = html == null ? null : JwxtStateParser.parseMessage(html);
            ui.post(() -> {
                loading = false;
                results.removeAllViews();
                if (message == null || message.isEmpty()) {
                    showFailure("加载失败：教务会话可能已失效，请重新登录后再试。");
                } else {
                    status.setText("学校当前状态");
                    LinearLayout card = Ui.card(this);
                    card.addView(Ui.bold(this, message, 16, Ui.TEXT));
                    results.addView(card);
                }
            });
        });
    }

    private void loadForm() {
        if (loading) return;
        loading = true;
        worker.execute(() -> {
            String html = JwxtClient.fetchPageHtml(feature.path);
            List<JwxtFormParser.Select> parsed = JwxtFormParser.parseSelects(html);
            ui.post(() -> {
                loading = false;
                if (html == null || parsed.isEmpty()) {
                    showFailure("查询条件加载失败：教务会话可能已失效，请重新登录后再试。");
                    return;
                }
                selects = parsed;
                pageNotice = JwxtStateParser.parseNotice(html);
                buildForm();
            });
        });
    }

    private void buildForm() {
        int statusIndex = body.indexOfChild(status);
        LinearLayout form = Ui.card(this);
        queryForm = form;
        form.addView(Ui.bold(this, "查询条件", 15, Ui.TEXT));
        // 状态留在表单上方，加载失败、真实条数与未开放提示无需滚到底部才能看到。
        body.addView(form, Math.min(body.getChildCount(), Math.max(0, statusIndex + 1)));

        switch (feature.code) {
            case "N2155":
                addSelect(form, "dm_cx", "学年学期");
                addSelect(form, "xqh_id", "校区");
                addSelect(form, "lh", "楼号");
                addSelect(form, "cdlb_id", "场地类别");
                addSelect(form, "cdejlb_id", "场地二级类别");
                addText(form, "cdmc", "场地名称", "按名称模糊查询", false);
                addText(form, "qszws", "最少座位数", "不限", true);
                addText(form, "jszws", "最多座位数", "不限", true);
                addOptions(form, "week", "周次（必选）", numberOptions(20, "第", "周"));
                addOptions(form, "weekday", "星期（必选）", numberOptions(7, "星期", ""));
                addOptions(form, "section", "节次（必选）", new ArrayList<>());
                break;
            case "N255010":
                addSelect(form, "xnm", "学年");
                addSelect(form, "xqm", "学期");
                addSelect(form, "kkxy_id", "开课学院");
                addSelect(form, "kclbdm", "课程类别");
                addSelect(form, "kcxzmc", "课程性质");
                addSelect(form, "kklxdm", "开课类型");
                addSelect(form, "kcgsdm", "课程归属");
                addSelect(form, "xdbj", "修读类型");
                addSelect(form, "fxbj", "辅修类型");
                addSelect(form, "cxbj", "是否重修");
                addSelect(form, "zxbj", "是否自修");
                addSelect(form, "kkzt", "开课状态");
                addSelect(form, "xklc", "轮次");
                addSelect(form, "sfytb", "是否已退报");
                addText(form, "kch", "课程", "按课程代码或名称模糊查询", false);
                addText(form, "jxbmc", "教学班", "按教学班名称模糊查询", false);
                addText(form, "jsxx", "任课教师", "按教师姓名或工号模糊查询", false);
                break;
            case "N105505":
                addSelect(form, "jg_id", "学院");
                addSelect(form, "njdm_id", "年级");
                addSelect(form, "zyh_id", "专业");
                break;
            case "N255720":
                addSelect(form, "cxxnm", "重修学年");
                addSelect(form, "cxxqm", "重修学期");
                addSelect(form, "kkbm_id_cx", "开课学院");
                addSelect(form, "kclbdm_cx", "课程类别");
                addSelect(form, "cxzt", "重修状态");
                addText(form, "kcmc_cx", "课程", "按课程代码或名称模糊查询", false);
                break;
            case "N155015":
                addSelect(form, "xnm", "学年");
                addSelect(form, "xqm", "学期");
                addSelect(form, "xqh_id", "校区");
                addSelect(form, "jg_id", "开课学院");
                addSelect(form, "lrzt", "录入状态");
                addText(form, "kcmc", "课程", "按课程代码或名称模糊查询", false);
                addText(form, "jxbmc", "教学班", "按教学班名称模糊查询", false);
                addText(form, "jgh", "教师", "按教师工号或姓名模糊查询", false);
                break;
            default:
                break;
        }

        TextView query = Ui.button(this, "N105505".equals(feature.code) ? "重新查询" : "查询");
        LinearLayout.LayoutParams queryLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        queryLp.topMargin = Ui.dp(this, 12);
        query.setOnClickListener(v -> {
            if ("N105505".equals(feature.code)) queryWarning(); else query(1);
        });
        form.addView(query, queryLp);
        status.setText(pageNotice.isEmpty() ? "查询条件已加载" : pageNotice);
        if ("N2155".equals(feature.code)) {
            loadSections();
        } else if ("N105505".equals(feature.code)) {
            queryWarning();
        } else {
            query(1);
        }
    }

    private void addSelect(LinearLayout form, String id, String label) {
        JwxtFormParser.Select select = JwxtFormParser.find(selects, id);
        if (select == null) return;
        addOptions(form, id, label, select.options);
        Spinner spinner = spinners.get(id);
        int selected = select.selectedIndex();
        if (selected >= 0) spinner.setSelection(selected);
        if ("N2155".equals(feature.code) && ("dm_cx".equals(id) || "xqh_id".equals(id))) {
            spinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
                @Override public void onItemSelected(android.widget.AdapterView<?> parent,
                        View view, int position, long itemId) { loadSections(); }
                @Override public void onNothingSelected(android.widget.AdapterView<?> parent) { }
            });
        }
    }

    private void addOptions(LinearLayout form, String id, String label,
            List<JwxtFormParser.Option> options) {
        TextView caption = Ui.caption(this, label);
        caption.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 3));
        form.addView(caption);
        List<String> labels = new ArrayList<>();
        for (JwxtFormParser.Option option : options) labels.add(option.label);
        if (labels.isEmpty()) labels.add("正在加载…");
        Spinner spinner = Ui.spinner(this, labels.toArray(new String[0]));
        spinner.setId(View.generateViewId());
        spinner.setTag(options);
        caption.setLabelFor(spinner.getId());
        form.addView(spinner, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        spinners.put(id, spinner);
    }

    private void setOptions(String id, List<JwxtFormParser.Option> options) {
        Spinner spinner = spinners.get(id);
        if (spinner == null) return;
        List<String> labels = new ArrayList<>();
        for (JwxtFormParser.Option option : options) labels.add(option.label);
        if (labels.isEmpty()) labels.add("节次加载失败");
        spinner.setTag(options);
        spinner.setAdapter(Ui.spinnerAdapter(this, labels.toArray(new String[0])));
    }

    private void addText(LinearLayout form, String id, String label, String hint, boolean number) {
        TextView caption = Ui.caption(this, label);
        caption.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 3));
        form.addView(caption);
        EditText edit = Ui.input(this, hint);
        if (number) edit.setInputType(InputType.TYPE_CLASS_NUMBER);
        edit.setId(View.generateViewId());
        caption.setLabelFor(edit.getId());
        form.addView(edit, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        editors.put(id, edit);
    }

    private List<JwxtFormParser.Option> numberOptions(int count, String prefix, String suffix) {
        List<JwxtFormParser.Option> options = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            options.add(new JwxtFormParser.Option(String.valueOf(i), prefix + i + suffix, false));
        }
        return options;
    }

    private void loadSections() {
        final String semester = selected("dm_cx");
        final String campus = selected("xqh_id");
        if (semester.isEmpty() || campus.isEmpty()) return;
        final String[] parts = semester.split("-");
        if (parts.length != 2) return;
        worker.execute(() -> {
            String body = JwxtClient.postPageData("/jwglxt/cdjy/cdjy_cxXqjc.html",
                    "xnm=" + parts[0] + "&xqm=" + parts[1] + "&xqh_id=" + UrlEncode.encode(campus));
            List<JwxtFormParser.Option> options = JwxtFeatureParser.parseSections(body);
            ui.post(() -> {
                setOptions("section", options);
                if (!options.isEmpty() && page == 1 && results.getChildCount() == 0) query(1);
            });
        });
    }

    private String selected(String id) {
        Spinner spinner = spinners.get(id);
        if (spinner == null) return "";
        Object tag = spinner.getTag();
        int position = spinner.getSelectedItemPosition();
        if (!(tag instanceof List)) return "";
        List<?> options = (List<?>) tag;
        if (position < 0 || position >= options.size()
                || !(options.get(position) instanceof JwxtFormParser.Option)) return "";
        return ((JwxtFormParser.Option) options.get(position)).value;
    }

    private String text(String id) {
        EditText edit = editors.get(id);
        return edit == null ? "" : edit.getText().toString().trim();
    }

    private void queryWarning() {
        if (loading) return;
        loading = true;
        status.setText("正在查询学籍预警…");
        String form = "jg_id=" + UrlEncode.encode(selected("jg_id"))
                + "&njdm_id=" + UrlEncode.encode(selected("njdm_id"))
                + "&zyh_id=" + UrlEncode.encode(selected("zyh_id"));
        worker.execute(() -> {
            String body = JwxtClient.postPageData("/jwglxt/xjyj/xjyj_cxXjyjjdlb.html", form);
            JwxtWarningParser.Result result = JwxtWarningParser.parse(body);
            ui.post(() -> {
                loading = false;
                renderWarning(result);
            });
        });
    }

    private void query(int requestedPage) {
        if (loading) return;
        if ("N2155".equals(feature.code)
                && (selected("week").isEmpty() || selected("weekday").isEmpty()
                || selected("section").isEmpty())) {
            status.setText("请选择周次、星期和节次；节次为空时请检查网络后重新进入。");
            return;
        }
        loading = true;
        page = requestedPage;
        status.setText("正在查询…");
        Map<String, String> params = parameters();
        params.put("_search", "false");
        params.put("nd", "0");
        params.put("queryModel.currentPage", String.valueOf(page));
        params.put("queryModel.showCount", String.valueOf(PAGE_SIZE));
        params.put("queryModel.sortName", "");
        params.put("queryModel.sortOrder", "asc");
        String endpoint = endpoint(feature.code);
        worker.execute(() -> {
            String body = JwxtClient.postPageData(endpoint, encode(params));
            JwxtGridParser.Table table = JwxtFeatureParser.parse(feature.code, body);
            ui.post(() -> {
                loading = false;
                renderTable(table);
            });
        });
    }

    private static String endpoint(String code) {
        switch (code) {
            case "N2155": return "/jwglxt/cdjy/cdjy_cxKxcdlb.html?doType=query";
            case "N255010": return "/jwglxt/xkcx/xkmdcx_cxXkmdcxIndex.html?doType=query";
            case "N401605": return "/jwglxt/xspjgl/xspj_cxXspjIndex.html?doType=query";
            case "N255720": return "/jwglxt/cxkccx/cxkccx_cxCxkccxIndex.html?doType=query";
            case "N155015": return "/jwglxt/jsjxrl/jsjxrl_cxJsjxrlCkIndex.html?doType=query";
            default: return "";
        }
    }

    private Map<String, String> parameters() {
        Map<String, String> map = new LinkedHashMap<>();
        switch (feature.code) {
            case "N2155": {
                String[] semester = selected("dm_cx").split("-");
                if (semester.length == 2) {
                    map.put("xnm", semester[0]);
                    map.put("xqm", semester[1]);
                }
                putSelected(map, "xqh_id", "lh", "cdlb_id", "cdejlb_id");
                map.put("cdmc", text("cdmc"));
                map.put("qszws", text("qszws"));
                map.put("jszws", text("jszws"));
                map.put("jyfs", "0");
                map.put("zcd", bit(selected("week")));
                map.put("xqj", selected("weekday"));
                map.put("jcd", bit(selected("section")));
                break;
            }
            case "N255010":
                putSelected(map, "xnm", "xqm", "kkxy_id", "kclbdm", "kcxzmc", "kklxdm",
                        "kcgsdm", "xdbj", "fxbj", "cxbj", "zxbj", "kkzt", "xklc", "sfytb");
                // 校方脚本对这三项先 encodeURIComponent，再由 jQuery 编码表单。
                map.put("kch", UrlEncode.encode(text("kch")));
                map.put("jxbmc", UrlEncode.encode(text("jxbmc")));
                map.put("jsxx", UrlEncode.encode(text("jsxx")));
                map.put("cxfs", "");
                break;
            case "N255720":
                putSelected(map, "cxxnm", "cxxqm", "cxzt");
                map.put("kkbm_id", selected("kkbm_id_cx"));
                map.put("kclbdm", selected("kclbdm_cx"));
                map.put("kch", text("kcmc_cx"));
                break;
            case "N155015":
                putSelected(map, "xnm", "xqm", "xqh_id", "jg_id", "lrzt");
                map.put("kcmc", text("kcmc"));
                map.put("jxbmc", text("jxbmc"));
                map.put("jgh", text("jgh"));
                break;
            default:
                break;
        }
        return map;
    }

    private void putSelected(Map<String, String> map, String... ids) {
        for (String id : ids) map.put(id, selected(id));
    }

    private static String bit(String number) {
        try {
            int value = Integer.parseInt(number);
            return value > 0 && value <= 30 ? String.valueOf(1L << (value - 1)) : "";
        } catch (Exception ignored) {
            return "";
        }
    }

    private static String encode(Map<String, String> params) {
        StringBuilder body = new StringBuilder();
        for (Map.Entry<String, String> entry : params.entrySet()) {
            if (body.length() > 0) body.append('&');
            body.append(UrlEncode.encode(entry.getKey())).append('=')
                    .append(UrlEncode.encode(entry.getValue()));
        }
        return body.toString();
    }

    private void renderTable(JwxtGridParser.Table table) {
        results.removeAllViews();
        if (!table.valid) {
            showFailure("查询失败：" + (table.error.isEmpty() ? "请重新登录后再试。" : table.error));
            return;
        }
        total = table.total;
        collapseForm();
        if (queryForm != null) results.addView(modifyQueryButton());
        String summary = "第 " + page + " 页 · 本页 " + table.rows.size() + " 条";
        if (total >= 0) summary += " · 共 " + total + " 条";
        status.setText(summary);
        if (table.rows.isEmpty()) {
            LinearLayout empty = Ui.card(this);
            empty.addView(Ui.bold(this, "没有符合条件的数据", 16, Ui.TEXT));
            empty.addView(Ui.caption(this, pageNotice.isEmpty()
                    ? "这是学校接口返回的真实空结果；可调整条件后重新查询。" : pageNotice));
            results.addView(empty);
        } else {
            List<JwxtGridParser.Column> columns = JwxtFeatureParser.columns(feature.code);
            for (JwxtGridParser.Row row : table.rows) results.addView(tableCard(row, columns));
        }
        addPager(table.rows.size());
    }

    private View tableCard(JwxtGridParser.Row row, List<JwxtGridParser.Column> columns) {
        LinearLayout card = Ui.card(this);
        for (int i = 0; i < columns.size(); i++) {
            JwxtGridParser.Column column = columns.get(i);
            String value = row.get(column.key);
            if (value.isEmpty()) value = "—";
            if (i == 0) {
                card.addView(Ui.bold(this, value, 16, Ui.TEXT));
            } else {
                TextView line = Ui.text(this, column.label + "：" + value, 13, Ui.MUTED);
                line.setPadding(0, Ui.dp(this, 4), 0, 0);
                card.addView(line);
            }
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(this, 8);
        card.setLayoutParams(lp);
        return card;
    }

    private void addPager(int count) {
        if (page <= 1 && ((total >= 0 && total <= count) || count < PAGE_SIZE)) return;
        LinearLayout row = Ui.linear(this, false);
        row.setGravity(Gravity.CENTER);
        if (page > 1) {
            TextView previous = Ui.outlineButton(this, "上一页");
            previous.setOnClickListener(v -> query(page - 1));
            row.addView(previous, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        }
        boolean hasNext = total >= 0 ? page * PAGE_SIZE < total : count >= PAGE_SIZE;
        if (hasNext) {
            TextView next = Ui.outlineButton(this, "下一页");
            next.setOnClickListener(v -> query(page + 1));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            if (page > 1) lp.leftMargin = Ui.dp(this, 8);
            row.addView(next, lp);
        }
        results.addView(row);
    }

    private void renderWarning(JwxtWarningParser.Result result) {
        results.removeAllViews();
        if (!result.valid) {
            showFailure("查询失败：" + (result.error.isEmpty() ? "请重新登录后再试。" : result.error));
            return;
        }
        collapseForm();
        if (queryForm != null) results.addView(modifyQueryButton());
        status.setText("共 " + result.nodes.size() + " 个培养要求节点");
        if (result.nodes.isEmpty()) {
            LinearLayout empty = Ui.card(this);
            empty.addView(Ui.bold(this, "暂无学籍预警数据", 16, Ui.TEXT));
            results.addView(empty);
            return;
        }
        for (JwxtWarningParser.Node node : result.nodes) {
            LinearLayout card = Ui.card(this);
            card.addView(Ui.bold(this, display(node.name), 16, Ui.TEXT));
            String earned = node.earnedCredit == null ? "—" : trimDecimal(node.earnedCredit);
            card.addView(Ui.text(this, "已获学分 " + earned + " / 要求 "
                    + display(node.requiredCredit), 13, Ui.MUTED));
            for (JwxtWarningParser.Course course : node.courses) {
                View divider = Ui.divider(this);
                card.addView(divider);
                card.addView(Ui.bold(this, display(course.name), 14, Ui.TEXT));
                card.addView(Ui.caption(this, "课程代码 " + display(course.code)
                        + " · 学分 " + display(course.credit) + " · 状态 " + display(course.status)));
                card.addView(Ui.caption(this, "建议修读 " + display(course.suggestedTerm)
                        + " · 实际修读 " + display(course.actualTerm)));
                card.addView(Ui.caption(this, "成绩 " + display(course.score)
                        + " · 已获学分 " + display(course.earnedCredit)
                        + " · 备注 " + display(course.note)));
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = Ui.dp(this, 8);
            results.addView(card, lp);
        }
    }

    private void collapseForm() {
        if (queryForm != null) queryForm.setVisibility(View.GONE);
    }

    private View modifyQueryButton() {
        TextView edit = Ui.outlineButton(this, "修改查询条件");
        edit.setOnClickListener(v -> {
            if (queryForm != null) queryForm.setVisibility(View.VISIBLE);
            scroll.post(() -> scroll.smoothScrollTo(0, 0));
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(this, 10);
        edit.setLayoutParams(lp);
        return edit;
    }

    private static String trimDecimal(double value) {
        if (value == Math.rint(value)) return String.valueOf((long) value);
        return String.valueOf(value);
    }

    private static String display(String value) {
        return TextUtils.isEmpty(value) ? "—" : value;
    }

    private void showFailure(String message) {
        status.setText(message);
        results.removeAllViews();
        LinearLayout card = Ui.card(this);
        card.addView(Ui.bold(this, "暂时无法读取教务数据", 16, Ui.TEXT));
        card.addView(Ui.caption(this, message));
        TextView retry = Ui.button(this, "重试");
        retry.setOnClickListener(v -> {
            if (isStatePage()) loadState();
            else if ("N401605".equals(feature.code)) query(1);
            else if (queryForm == null) loadForm();
            else if ("N105505".equals(feature.code)) queryWarning();
            else query(Math.max(1, page));
        });
        card.addView(retry);
        TextView login = Ui.outlineButton(this, "重新登录教务");
        login.setOnClickListener(v -> startActivity(new Intent(this, CasLoginActivity.class)));
        LinearLayout.LayoutParams loginLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        loginLp.topMargin = Ui.dp(this, 8);
        card.addView(login, loginLp);
        results.addView(card);
    }

    @Override
    protected void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }
}
