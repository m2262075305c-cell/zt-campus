package cn.ztu.campus.ui;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * 玻璃对话框（GlassDialog 原生移植）。
 * 磨砂遮罩 + 玻璃卡片 + 焦点管理。
 */
public class GlassDialog extends Dialog {
    private final LinearLayout card;
    private final LinearLayout body;

    public GlassDialog(Context context) {
        super(context, android.R.style.Theme_Dialog);
        Window window = getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setDimAmount(0.5f);
            WindowManager.LayoutParams lp = window.getAttributes();
            lp.width = (int)(context.getResources().getDisplayMetrics().widthPixels * 0.85);
            lp.gravity = Gravity.CENTER;
            window.setAttributes(lp);
        }
        card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Ui.dp(context, 20), Ui.dp(context, 20),
                Ui.dp(context, 20), Ui.dp(context, 16));
        card.setBackground(Ui.glassSurface(context, 22, 1));
        body = new LinearLayout(context);
        body.setOrientation(LinearLayout.VERTICAL);
        setContentView(card);
    }

    public GlassDialog title(String text) {
        TextView tv = Ui.bold(getContext(), text, 17, Ui.TEXT);
        tv.setPadding(0, 0, 0, Ui.dp(getContext(), 12));
        card.addView(tv, 0);
        return this;
    }

    public GlassDialog body(View view) {
        body.addView(view);
        return this;
    }

    public GlassDialog bodyText(String text) {
        TextView tv = Ui.text(getContext(), text, 14, Ui.TEXT);
        tv.setLineSpacing(Ui.dp(getContext(), 4), 1f);
        body.addView(tv);
        return this;
    }

    public GlassDialog actions(View... buttons) {
        LinearLayout row = Ui.linear(getContext(), false);
        row.setGravity(Gravity.END);
        row.setPadding(0, Ui.dp(getContext(), 16), 0, 0);
        for (View b : buttons) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.leftMargin = Ui.dp(getContext(), 10);
            row.addView(b, lp);
        }
        card.addView(row);
        return this;
    }

    @Override public void show() {
        if (body.getChildCount() > 0 && body.getParent() == null) card.addView(body);
        super.show();
    }
}
