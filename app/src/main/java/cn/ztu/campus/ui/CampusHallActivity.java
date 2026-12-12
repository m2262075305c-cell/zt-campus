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
 * 办事大厅 / 学工大厅（统一入口）。
 *
 * 学校事务中心只支持「大厅级」免登入口，无法按单个事项直达（实测各事项 yyid 均返回空）。
 * 因此本页作为大厅入口：展示该大厅可办理的事项清单，点击任意事项统一进入对应大厅，
 * 再在大厅内选择办理，避免「点某事项却进入大厅首页」的标签与内容不一致。
 */
public class CampusHallActivity extends Activity {
    public static final String EXTRA_CATEGORY = "category";

    private String category;
    private String hallYyid;
    private LinearLayout list;
    private TextView status;
    private GlassBadge countBadge;
    private List<CampusApps.App> allApps = new ArrayList<>();
    private String query = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.init(this);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        String c = getIntent().getStringExtra(EXTRA_CATEGORY);
        category = c == null ? CampusApps.CAT_SERVICE : c;
        hallYyid = CampusApps.CAT_SERVICE.equals(category) ? "swzx-ydxy" : "ydxg";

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

        // 统一入口：主按钮直接进入大厅
        body.addView(enterCard());

        // 截图提醒
        body.addView(noticeCard());

        GlassInput search = new GlassInput(this, "搜索本大厅事项");
        LinearLayout.LayoutParams searchLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 46));
        searchLp.topMargin = Ui.dp(this, 8);
        body.addView(search, searchLp);
        search.editText().addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(android.text.Editable s) {
                query = s.toString().trim().toLowerCase(Locale.CHINA);
                render();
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

    /** 主入口：进入大厅首页。 */
    private View enterCard() {
        LinearLayout card = Ui.card(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 8);
        card.setLayoutParams(lp);
        LinearLayout row = Ui.linear(this, false);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout text = Ui.linear(this, true);
        text.addView(Ui.bold(this, "进入" + category, 16, Ui.TEXT));
        text.addView(Ui.caption(this, "在「" + category + "」内统一办理与查询"));
        row.addView(text, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView btn = Ui.button(this, "进入");
        btn.setOnClickListener(v -> openHall());
        row.addView(btn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 40)));
        card.addView(row);
        return card;
    }

    private View noticeCard() {
        LinearLayout card = Ui.card(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 8);
        card.setLayoutParams(lp);
        card.addView(Ui.bold(this, "关于需要上传截图的申请", 13, Ui.TEXT));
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
            runOnUiThread(() -> { allApps = finalApps; renderError(finalError); render(); });
        }).start();
    }

    private void renderError(String error) {
        if (error != null && allApps.isEmpty()) {
            if (countBadge != null) countBadge.setText("离线");
            status.setText("暂时取不到事项清单（" + error + "），可点上方「进入」直接进大厅");
        }
    }

    private void render() {
        list.removeAllViews();
        List<CampusApps.App> shown = CampusApps.filter(allApps, category);
        if (!query.isEmpty()) {
            List<CampusApps.App> filtered = new ArrayList<>();
            for (CampusApps.App a : shown) {
                if ((a.name + " " + a.summary).toLowerCase(Locale.CHINA).contains(query)) filtered.add(a);
            }
            shown = filtered;
        }
        if (countBadge != null) countBadge.setText(shown.size() + " 项");
        if (shown.isEmpty() && allApps.isEmpty()) return;
        TextView hint = Ui.caption(this, "以下为本大厅可办理事项，点击任意事项进入大厅办理：");
        hint.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 2));
        list.addView(hint);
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
        line.addView(Ui.text(this, "进大厅", 12, Ui.MUTED));
        card.addView(line);
        card.setContentDescription(app.name + "，进入" + category + "办理");
        card.setOnClickListener(v -> openHall());
        Ui.selectable(card);
        return card;
    }

    private void openHall() {
        startActivity(new Intent(this, H5Activity.class)
                .putExtra(H5Activity.EXTRA_TITLE, category)
                .putExtra(H5Activity.EXTRA_URL, "http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index")
                .putExtra(H5Activity.EXTRA_YYID, hallYyid));
    }
}
