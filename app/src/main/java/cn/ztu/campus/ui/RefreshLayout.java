package cn.ztu.campus.ui;

import android.content.Context;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * 极简下拉刷新容器（不引入 AndroidX 的 SwipeRefreshLayout）。
 *
 * 只处理一种手势：内容已经滚到顶部时继续往下拖 → 松手触发刷新。
 * 拖动不足阈值就回弹，不影响正常点击与滚动。
 */
public class RefreshLayout extends FrameLayout {
    /** 触发刷新所需的下拉距离（dp）。 */
    private static final int THRESHOLD_DP = 68;
    /** 超过这个位移才认定为「下拉」而不是「点击」。 */
    private static final int SLOP_DP = 12;

    private final int threshold;
    private final int slop;
    private final int tipHeight;
    private final TextView tip;
    private Runnable onRefresh;
    private float startY = -1;
    private boolean dragging;
    private boolean refreshing;

    public RefreshLayout(Context context) {
        super(context);
        threshold = Ui.dp(context, THRESHOLD_DP);
        slop = Ui.dp(context, SLOP_DP);
        tipHeight = Ui.dp(context, 44);

        tip = new TextView(context);
        tip.setText("下拉刷新");
        tip.setTextSize(12);
        tip.setTextColor(Ui.MUTED);
        tip.setGravity(Gravity.CENTER);
        tip.setAlpha(0f);
        tip.setTranslationY(-tipHeight);
        addView(tip, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                tipHeight, Gravity.TOP));
    }

    /** 设置真正的内容：内容铺满，提示条浮在顶部，初始不可见。 */
    public void setContent(View view) {
        removeAllViews();
        addView(view, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        addView(tip, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                tipHeight, Gravity.TOP));
        tip.setAlpha(0f);
        tip.setTranslationY(-tipHeight);
    }

    public void setOnRefresh(Runnable runnable) {
        this.onRefresh = runnable;
    }

    /** 供页面里的「同步」按钮复用下拉刷新的状态与回调，避免重复触发。 */
    public void startRefresh() {
        if (refreshing) return;
        refreshing = true;
        dragging = false;
        startY = -1;
        tip.setAlpha(1f);
        tip.setTranslationY(0);
        tip.setText("正在同步…");
        if (onRefresh != null) onRefresh.run();
    }

    /** 刷新结束：收起提示条。 */
    public void finishRefresh() {
        refreshing = false;
        tip.setAlpha(0f);
        tip.setTranslationY(-tipHeight);
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            startY = event.getY();
            dragging = false;
            return false;
        }
        if (event.getActionMasked() == MotionEvent.ACTION_MOVE) {
            if (refreshing || startY < 0) return false;
            float dy = event.getY() - startY;
            if (dy > slop && !canScrollUp()) {
                dragging = true;
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (startY < 0) return super.onTouchEvent(event);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_MOVE: {
                float dy = Math.max(0, event.getY() - startY);
                // 阻尼：拖得越远越吃力，视觉上不会拉飞。
                float shown = Math.min(threshold * 1.4f, dy * 0.5f);
                tip.setTranslationY(shown - tipHeight);
                tip.setAlpha(Math.min(1f, shown / (float) threshold));
                tip.setText(shown >= threshold ? "松手刷新" : "下拉刷新");
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                float dy = Math.max(0, event.getY() - startY);
                boolean fire = dragging && dy * 0.5f >= threshold;
                dragging = false;
                startY = -1;
                if (fire) {
                    startRefresh();
                } else {
                    tip.setAlpha(0f);
                    tip.setTranslationY(-tipHeight);
                }
                return true;
            }
            default:
                return super.onTouchEvent(event);
        }
    }

    /** 内容还能往上滚吗？能就不抢手势，交给 ScrollView 正常滚动。 */
    private boolean canScrollUp() {
        ScrollView scroll = findScroll(this);
        return scroll != null && scroll.getScrollY() > 0;
    }

    private static ScrollView findScroll(ViewGroup group) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child instanceof ScrollView) return (ScrollView) child;
            if (child instanceof ViewGroup) {
                ScrollView found = findScroll((ViewGroup) child);
                if (found != null) return found;
            }
        }
        return null;
    }
}
