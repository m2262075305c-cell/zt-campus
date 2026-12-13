package cn.ztu.campus.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * 应用内的灵动状态条：点击展开真实连接/同步信息，再次点击收起。
 * 不申请悬浮窗权限，也不伪装成系统通知；动画只发生在首页视图内部。
 */
public final class DynamicIslandView extends FrameLayout {
    private final TextView detail;
    private final View liveDot;
    private final TextView chevron;
    private final int collapsedWidth;
    private final int expandedWidth;
    private final int collapsedHeight;
    private final int expandedHeight;
    private boolean expanded;
    private ValueAnimator animator;

    public DynamicIslandView(Context context, String title, String detailText, boolean online) {
        super(context);
        collapsedWidth = Ui.dp(context, 218);
        expandedWidth = Math.min(Ui.dp(context, 330),
                context.getResources().getDisplayMetrics().widthPixels - Ui.dp(context, 40));
        collapsedHeight = Ui.dp(context, 34);
        expandedHeight = Ui.dp(context, 104);

        boolean sakura = Ui.THEME_SAKURA_GLASS.equals(Ui.theme());
        boolean bamboo = Ui.THEME_BAMBOO_GLASS.equals(Ui.theme());
        android.graphics.drawable.Drawable background = Ui.round(context,
                sakura ? Color.rgb(103, 48, 69) : bamboo ? Color.rgb(13, 66, 47)
                        : Color.rgb(8, 15, 20), 28,
                Ui.withAlpha(Color.WHITE, 36), 1);
        setBackground(background);
        setClickable(true);
        setFocusable(true);
        setContentDescription(title + "，点击展开同步状态");

        LinearLayout content = Ui.linear(context, true);
        content.setGravity(Gravity.CENTER);
        content.setPadding(Ui.dp(context, 16), Ui.dp(context, 7),
                Ui.dp(context, 16), Ui.dp(context, 7));
        LinearLayout top = Ui.linear(context, false);
        top.setGravity(Gravity.CENTER_VERTICAL);
        liveDot = new View(context);
        liveDot.setBackground(Ui.round(context, online ? Color.rgb(89, 226, 174)
                : Color.rgb(244, 177, 109), 10));
        top.addView(liveDot, new LinearLayout.LayoutParams(Ui.dp(context, 7), Ui.dp(context, 7)));
        TextView titleView = Ui.bold(context, title, 12, Color.WHITE);
        titleView.setPadding(Ui.dp(context, 8), 0, 0, 0);
        titleView.setMaxLines(1);
        top.addView(titleView, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        chevron = Ui.text(context, "⌄", 14, Ui.withAlpha(Color.WHITE, 180));
        top.addView(chevron);
        content.addView(top);

        detail = Ui.text(context, detailText, 11, Ui.withAlpha(Color.WHITE, 195));
        detail.setGravity(Gravity.CENTER);
        detail.setMaxLines(3);
        detail.setAlpha(0f);
        detail.setVisibility(GONE);
        content.addView(detail);
        addView(content, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        setOnClickListener(v -> toggle());
        liveDot.setAlpha(0.45f);
        liveDot.animate().alpha(1f).setDuration(650).start();
    }

    private void toggle() {
        expanded = !expanded;
        chevron.animate().rotation(expanded ? 180f : 0f).setDuration(220).start();
        if (animator != null) animator.cancel();
        final int fromWidth = getLayoutParams() == null ? collapsedWidth : getLayoutParams().width;
        final int fromHeight = getLayoutParams() == null ? collapsedHeight : getLayoutParams().height;
        final int toWidth = expanded ? expandedWidth : collapsedWidth;
        final int toHeight = expanded ? expandedHeight : collapsedHeight;
        if (expanded) detail.setVisibility(VISIBLE);
        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(280);
        animator.setInterpolator(new DecelerateInterpolator());
        animator.addUpdateListener(animation -> {
            float fraction = animation.getAnimatedFraction();
            ViewGroup.LayoutParams lp = getLayoutParams();
            if (lp == null) return;
            lp.width = Math.round(fromWidth + (toWidth - fromWidth) * fraction);
            lp.height = Math.round(fromHeight + (toHeight - fromHeight) * fraction);
            setLayoutParams(lp);
            detail.setAlpha(expanded ? fraction : 1f - fraction);
        });
        animator.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator animation) {
                if (!expanded) detail.setVisibility(GONE);
                setContentDescription((expanded ? "收起" : "展开") + "同步状态");
            }
        });
        animator.start();
    }

    @Override protected void onDetachedFromWindow() {
        if (animator != null) animator.cancel();
        super.onDetachedFromWindow();
    }
}
