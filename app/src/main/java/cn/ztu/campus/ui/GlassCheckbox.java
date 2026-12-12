package cn.ztu.campus.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;
import android.widget.Checkable;

/**
 * 玻璃勾选框（GlassCheckbox 原生移植）。
 * 圆角方形玻璃面 + 弹性对勾。
 */
public class GlassCheckbox extends View implements Checkable {
    public interface OnCheckedChangeListener { void onCheckedChanged(GlassCheckbox v, boolean checked); }

    private boolean checked;
    private OnCheckedChangeListener listener;
    private float checkProgress; // 0..1 对勾绘制进度
    private final GlassSpring spring = GlassSpring.standard();
    private boolean animating;
    private long lastFrame;
    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint checkPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Path checkPath = new Path();

    public GlassCheckbox(Context context) {
        super(context);
        setClickable(true);
        checkPaint.setStyle(Paint.Style.STROKE);
        checkPaint.setStrokeCap(Paint.Cap.ROUND);
        checkPaint.setStrokeJoin(Paint.Join.ROUND);
    }

    public void setOnCheckedChangeListener(OnCheckedChangeListener l) { listener = l; }

    @Override public boolean isChecked() { return checked; }

    @Override public void setChecked(boolean value) {
        if (checked == value) return;
        checked = value;
        animating = false;
        checkProgress = value ? 1f : 0f;
        spring.snapTo(checkProgress);
        invalidate();
    }

    @Override public void toggle() {
        checked = !checked;
        startCheckAnim();
        if (listener != null) listener.onCheckedChanged(this, checked);
    }

    @Override public boolean performClick() {
        toggle();
        return super.performClick();
    }

    private void startCheckAnim() {
        if (animating) return;
        animating = true;
        spring.position = checkProgress;
        spring.velocity = 0;
        lastFrame = 0;
        android.view.Choreographer.getInstance().postFrameCallback(cb);
    }

    private final android.view.Choreographer.FrameCallback cb =
            new android.view.Choreographer.FrameCallback() {
        @Override public void doFrame(long t) {
            if (!animating) return;
            float dt = lastFrame == 0 ? 1f / 60f : (t - lastFrame) / 1e9f;
            lastFrame = t;
            spring.step(checked ? 1f : 0f, dt);
            checkProgress = spring.position;
            if (spring.atRest(checked ? 1f : 0f)) {
                checkProgress = checked ? 1f : 0f;
                animating = false;
            } else android.view.Choreographer.getInstance().postFrameCallback(this);
            invalidate();
        }
    };

    @Override protected void onMeasure(int wSpec, int hSpec) {
        int size = Ui.dp(getContext(), 22);
        setMeasuredDimension(resolveSize(size, wSpec), resolveSize(size, hSpec));
    }

    @Override protected void onDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight();
        float inset = Ui.dp(getContext(), 1);
        rect.set(inset, inset, w - inset, h - inset);
        float radius = Ui.dp(getContext(), 6);
        // 背景
        int bg = checked ? Ui.PRIMARY
                : (Ui.isDark() ? Ui.withAlpha(Ui.SURFACE, 80) : Ui.withAlpha(Ui.SURFACE, 200));
        bgPaint.setColor(bg);
        canvas.drawRoundRect(rect, radius, radius, bgPaint);
        // 描边
        bgPaint.setStyle(Paint.Style.STROKE);
        bgPaint.setStrokeWidth(Ui.dp(getContext(), 1.5f));
        bgPaint.setColor(checked ? Ui.PRIMARY : Ui.BORDER);
        canvas.drawRoundRect(rect, radius, radius, bgPaint);
        bgPaint.setStyle(Paint.Style.FILL);
        // 对勾
        if (checkProgress > 0.01f) {
            checkPaint.setColor(Color.WHITE);
            checkPaint.setStrokeWidth(Ui.dp(getContext(), 2));
            float cx = rect.centerX(), cy = rect.centerY();
            float s = rect.width() * 0.2f;
            checkPath.reset();
            checkPath.moveTo(cx - s, cy);
            checkPath.lineTo(cx - s * 0.2f, cy + s * 0.8f);
            checkPath.lineTo(cx + s, cy - s * 0.7f);
            // 部分绘制
            android.graphics.PathMeasure pm = new android.graphics.PathMeasure(checkPath, false);
            float len = pm.getLength();
            Path partial = new Path();
            pm.getSegment(0, len * checkProgress, partial, true);
            canvas.drawPath(partial, checkPaint);
        }
    }
}
