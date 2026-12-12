package cn.ztu.campus.ui;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import cn.ztu.campus.data.CampusApps;
import cn.ztu.campus.net.ApiClient;
import cn.ztu.campus.net.ApiConfig;
import cn.ztu.campus.net.ApiResult;

/**
 * 学工大厅 / 办事大厅：从 /api/app/allList 拉取真实服务清单并按分类展示。
 *
 * 数据全部来自学校接口，不写死服务项；取不到时显示真实空态，不伪造内容。
 * 点击服务进入 H5 容器（事务中心免登）。清单解析在 {@link CampusApps}。
 */
public class CampusHallActivity extends Activity {
    public static final String EXTRA_CATEGORY = "category";

    private String category;
    private LinearLayout list;
    private TextView status;
    private GlassBadge countBadge;
    private List<CampusApps.App> allApps = new ArrayList<>();
    private String query = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.init(this);
        // 服务大厅含个人待办与申请信息，禁止截屏。
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        String c = getIntent().getStringExtra(EXTRA_CATEGORY);
        category = c == null ? CampusApps.CAT_SERVICE : c;

        LinearLayout root = Ui.linear(this, true);
        root.setBackground(Ui.pageBackground());
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout body = Ui.linear(this, true);
        int pad = Ui.pagePadding(this);
        body.setPadding(pad, Ui.dp(this, 12), pad, Ui.dp(this, 26));
        scroll.addView(body);
        root.addView(scroll);
        setContentView(root);

        body.addView(Ui.topBar(this, category, this::finish));

        // 提醒：涉及截图的申请建议在 i昭院 内办理
        body.addView(noticeCard());

        // 搜索框（玻璃输入）
        GlassInput search = new GlassInput(this, "搜索服务名称");
        LinearLayout.LayoutParams searchLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 46));
        searchLp.topMargin = Ui.dp(this, 6);
        body.addView(search, searchLp);
        search.editText().addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(android.text.Editable s) {
                query = s.toString().trim().toLowerCase(Locale.CHINA);
                render(false, null);
            }
        });

        LinearLayout headRow = Ui.linear(this, false);
        headRow.setGravity(Gravity.CENTER_VERTICAL);
        headRow.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 4));
        countBadge = new GlassBadge(this);
        countBadge.setText("加载中");
        headRow.addView(countBadge);
        body.addView(headRow);

        status = Ui.caption(this, "");
        body.addView(status);
        list = Ui.linear(this, true);
        body.addView(list);

        load();
    }

    /** 提醒卡片：需截图的申请建议去 i昭院 办理。 */
    private View noticeCard() {
        LinearLayout card = Ui.card(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 8);
        card.setLayoutParams(lp);
        TextView title = Ui.bold(this, "关于需要上传截图的申请", 13, Ui.TEXT);
        card.addView(title);
        TextView body = Ui.caption(this,
                "部分申请（如请假、奖助学金、贫困认定等）需要按要求上传截图或佐证材料。"
                        + "此类申请建议在「i昭院」内完成并截图，材料格式与要求以学校通知为准。");
        body.setPadding(0, Ui.dp(this, 6), 0, 0);
        card.addView(body);
        return card;
    }

    private void load() {
        final ApiConfig config = new ApiConfig(this);
        new Thread(() -> {
            List<CampusApps.App> apps = new ArrayList<>();
            String error = null;
            try {
                ApiResult result = new ApiClient(config).get("/api/app/allList");
                if (result != null && result.isSuccess()) {
                    apps = CampusApps.parse(result.data);
                } else {
                    error = result == null ? "网络异常" : result.summary();
                }
            } catch (Exception e) {
                error = "网络异常";
            }
            final List<CampusApps.App> finalApps = apps;
            final String finalError = error;
            runOnUiThread(() -> { allApps = finalApps; render(true, finalError); });
        }).start();
    }

    private void render(boolean resetBadge, String error) {
        list.removeAllViews();
        if (error != null && allApps.isEmpty()) {
            if (countBadge != null) countBadge.setText("离线");
            status.setText("暂时取不到服务清单（" + error + "），请稍后重试");
            TextView retry = Ui.outlineButton(this, "重新加载");
            retry.setOnClickListener(v -> { status.setText("正在加载…"); load(); });
            list.addView(retry);
            return;
        }
        List<CampusApps.App> shown = CampusApps.filter(allApps, category);
        if (!query.isEmpty()) {
            List<CampusApps.App> filtered = new ArrayList<>();
            for (CampusApps.App a : shown) {
                if ((a.name + " " + a.summary).toLowerCase(Locale.CHINA).contains(query)) filtered.add(a);
            }
            shown = filtered;
        }
        if (countBadge != null) countBadge.setText(shown.size() + " 项");
        status.setText(shown.isEmpty() ? "没有匹配的服务" : "");

        for (CampusApps.App app : shown) {
            list.addView(row(app));
        }
    }

    private View row(CampusApps.App app) {
        LinearLayout card = Ui.card(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, Ui.dp(this, 5), 0, Ui.dp(this, 5));
        card.setLayoutParams(lp);

        LinearLayout line = Ui.linear(this, false);
        line.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout text = Ui.linear(this, true);
        text.addView(Ui.bold(this, app.name, 15, Ui.TEXT));
        if (app.summary != null && !app.summary.isEmpty() && !app.summary.equals(app.name)) {
            text.addView(Ui.caption(this, app.summary));
        }
        line.addView(text, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        boolean openable = CampusApps.openable(app);
        line.addView(Ui.text(this, openable ? "›" : "—", 22,
                openable ? Ui.MUTED : Ui.BORDER));
        card.addView(line);
        card.setContentDescription(app.name);
        if (openable) {
            card.setOnClickListener(v -> open(app));
            Ui.selectable(card);
        } else {
            card.setAlpha(0.55f);
        }
        return card;
    }

    private void open(CampusApps.App app) {
        // 都用大厅级 yyid 进入事务中心对应首页，再在大厅内选择具体事项，
        // 避免部分事项 id 不能直接拼 URL 导致白屏。
        String yyid = CampusApps.CAT_SERVICE.equals(category) ? "swzx-ydxy" : "ydxg";
        startActivity(new Intent(this, H5Activity.class)
                .putExtra(H5Activity.EXTRA_TITLE, app.name)
                .putExtra(H5Activity.EXTRA_URL, app.url)
                .putExtra(H5Activity.EXTRA_YYID, yyid));
    }
}
