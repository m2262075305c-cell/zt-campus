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

import cn.ztu.campus.data.CampusApps;

/**
 * 办事大厅 / 学工大厅（纯入口）。
 *
 * 学校事务中心只能按「大厅」进入，无法逐项直达，且 ehall 大厅内实际提供的服务清单
 * 无法从客户端可靠枚举。为避免展示「大厅里其实没有」的功能，本页不再罗列具体事项，
 * 只提供进入大厅的入口，具体可办理事项以进入大厅后看到的为准。
 */
public class CampusHallActivity extends Activity {
    public static final String EXTRA_CATEGORY = "category";

    private String category;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.init(this);
        // 仅正式包禁止截屏；debug 构建放开，便于本机排查界面问题。
        if (!cn.ztu.campus.BuildConfig.DEBUG) {
            getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        }
        String c = getIntent().getStringExtra(EXTRA_CATEGORY);
        category = c == null ? CampusApps.CAT_SERVICE : c;
        final String hallYyid = CampusApps.CAT_SERVICE.equals(category) ? "swzx-ydxy" : "ydxg";

        LinearLayout root = Ui.linear(this, true);
        root.setBackground(Ui.pageBackground());
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout body = Ui.linear(this, true);
        int pad = Ui.pagePadding(this);
        body.setPadding(pad, Ui.dp(this, 16), pad, Ui.dp(this, 26));
        scroll.addView(body);
        root.addView(scroll);
        setContentView(root);

        body.addView(Ui.topBar(this, category, this::finish));

        // 主入口：整块可点，进入大厅
        LinearLayout card = Ui.card(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 10);
        card.setLayoutParams(lp);
        card.addView(Ui.bold(this, "进入" + category, 18, Ui.TEXT));
        TextView desc = Ui.caption(this,
                "点击进入「" + category + "」，在其中选择要办理的事务。");
        desc.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 14));
        card.addView(desc);
        TextView btn = Ui.button(this, "进入" + category);
        btn.setOnClickListener(v -> openHall(hallYyid));
        card.addView(btn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 46)));
        card.setContentDescription("进入" + category);
        Ui.selectable(card);
        card.setOnClickListener(v -> openHall(hallYyid));
        body.addView(card);

        // 截图提醒
        LinearLayout notice = Ui.card(this);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.topMargin = Ui.dp(this, 12);
        notice.setLayoutParams(nlp);
        notice.addView(Ui.bold(this, "关于需要上传截图的申请", 13, Ui.TEXT));
        TextView nb = Ui.caption(this,
                "部分申请（如请假、奖助学金、贫困认定等）需要按要求上传截图或佐证材料。"
                        + "此类申请建议在「i昭院」内完成并截图，材料格式与要求以学校通知为准。");
        nb.setPadding(0, Ui.dp(this, 6), 0, 0);
        notice.addView(nb);
        body.addView(notice);

        TextView foot = Ui.caption(this, "具体可办理事项以进入大厅后显示的为准。");
        foot.setGravity(Gravity.CENTER);
        foot.setPadding(0, Ui.dp(this, 18), 0, 0);
        body.addView(foot);
    }

    private void openHall(String hallYyid) {
        startActivity(new Intent(this, H5Activity.class)
                .putExtra(H5Activity.EXTRA_TITLE, category)
                .putExtra(H5Activity.EXTRA_URL, "http://mobile.ztu.edu.cn/thirdpart_ydxy/affairCentre/index")
                .putExtra(H5Activity.EXTRA_YYID, hallYyid));
    }
}
