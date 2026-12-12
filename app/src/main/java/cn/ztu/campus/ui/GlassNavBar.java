package cn.ztu.campus.ui;

import android.content.Context;
import android.view.Choreographer;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

/**
 * 底部导航透镜指示器（GlassTabs 原生移植）。
 * 透镜是一块玻璃面，跟随选中 Tab 滑动，带弹簧回弹。
 */
public class GlassNavBar extends FrameLayout {
    private final View lens;
    private final LinearLayout itemsContainer;
    private final GlassSpring spring = GlassSpring.criticallyDamped();
    private boolean animating;
    private long lastFrame;
    private int selected = -1;
    private int tabCount;

    public GlassNavBar(Context context) {
        super(context);
        lens = new View(context);
        lens.setBackground(Ui.glassSurface(context, 16, 1));
        addView(lens, new LayoutParams(0, 0));
        itemsContainer = new LinearLayout(context);
        itemsContainer.setOrientation(LinearLayout.HORIZONTAL);
        itemsContainer.setGravity(android.view.Gravity.CENTER);
        addView(itemsContainer, new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    public void addTab(View item) {
        itemsContainer.addView(item, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        tabCount++;
    }

    public int tabCount() { return tabCount; }

    public void select(int index, boolean animate) {
        if (index < 0 || index >= tabCount) return;
        selected = index;
        if (animate) startLens(); else { spring.snapTo(index); layoutLens(); }
    }

    public void refreshLens() {
        lens.setBackground(Ui.glassSurface(getContext(), 16, 1));
        layoutLens();
    }

    private void startLens() {
        if (animating) return;
        animating = true;
        lastFrame = 0;
        Choreographer.getInstance().postFrameCallback(cb);
    }

    private final Choreographer.FrameCallback cb = new Choreographer.FrameCallback() {
        @Override public void doFrame(long t) {
            if (!animating) return;
            float dt = lastFrame == 0 ? 1f / 60f : (t - lastFrame) / 1e9f;
            lastFrame = t;
            spring.step(selected, dt);
            if (spring.atRest(selected)) { spring.snapTo(selected); animating = false; }
            else Choreographer.getInstance().postFrameCallback(this);
            layoutLens();
        }
    };

    private void layoutLens() {
        int w = getWidth() - getPaddingLeft() - getPaddingRight();
        int h = getHeight();
        if (w <= 0 || h <= 0 || tabCount <= 0 || selected < 0) return;
        float inset = Ui.dp(getContext(), 4);
        float[] r = GlassComponentPhysics.lensRect(w, h, tabCount, spring.position, inset);
        FrameLayout.LayoutParams lp = (LayoutParams) lens.getLayoutParams();
        lp.width = (int) r[2];
        lp.height = (int) r[3];
        lp.leftMargin = (int) (getPaddingLeft() + r[0]);
        lp.topMargin = (int) r[1];
        lp.gravity = android.view.Gravity.TOP | android.view.Gravity.LEFT;
        lens.setLayoutParams(lp);
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        if (selected >= 0) layoutLens();
    }

    @Override protected void onDetachedFromWindow() {
        animating = false;
        Choreographer.getInstance().removeFrameCallback(cb);
        super.onDetachedFromWindow();
    }
}
