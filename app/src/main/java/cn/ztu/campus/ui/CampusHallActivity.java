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

import cn.ztu.campus.data.CampusApps;
import cn.ztu.campus.net.ApiClient;
import cn.ztu.campus.net.ApiConfig;
import cn.ztu.campus.net.ApiResult;

/**
 * 学工大厅 / 办事大厅：从 /api/app/allList 拉取真实服务清单并按分类展示。
 *
 * 数据全部来自学校接口，不写死服务项；取不到时显示真实空态，不伪造内容。
 * 点击服务进入 H5 容器。清单解析在 {@link CampusApps}（纯逻辑，已 JVM 测试）。
 */
public class CampusHallActivity extends Activity {
    public static final String EXTRA_CATEGORY = "category";

    private String category;
    private LinearLayout list;
    private TextView status;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.init(this);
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
        status = Ui.caption(this, "正在加载…");
        status.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
        body.addView(status);
        list = Ui.linear(this, true);
        body.addView(list);

        load();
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
            runOnUiThread(() -> render(finalApps, finalError));
        }).start();
    }

    private void render(List<CampusApps.App> apps, String error) {
        list.removeAllViews();
        if (error != null) {
            status.setText("暂时取不到服务清单（" + error + "），请稍后重试");
            TextView retry = Ui.outlineButton(this, "重新加载");
            retry.setOnClickListener(v -> { status.setText("正在加载…"); load(); });
            list.addView(retry, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return;
        }
        List<CampusApps.App> shown = CampusApps.filter(apps, category);
        if (shown.isEmpty()) {
            status.setText("当前账号暂无「" + category + "」下的可用服务");
            return;
        }
        status.setText("共 " + shown.size() + " 项服务");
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
