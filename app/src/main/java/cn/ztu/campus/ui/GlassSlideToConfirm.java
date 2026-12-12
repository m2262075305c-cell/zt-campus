package cn.ztu.campus.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.View;

/**
 * 滑动确认（GlassSlideToConfirm 原生移植）。
 * 拖动滑块到轨道末端确认，提前松手弹回。
 */
public class GlassSlideToConfirm extends View {
    public interface OnConfirmListener { void onConfirmed(); }

    private String label = "滑动确认";
    private OnConfirmListener listener;
    private float thumbPos; // 0..1
    private boolean dragging;
    private boolean confirmed;
    private float dragStartX, dragStartPos;
    private final GlassSpring spring = GlassSpring.standard();
    private boolean animating;
    private long lastFrame;
    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arrowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF trackRect = new RectF();

    public GlassSlideToConfirm(Context context) {
        super(context);
        textPaint.setTextAlign(Paint.Align.CENTER);
        arrowPaint.setStyle(Paint.Style.STROKE);
        arrowPaint.setStrokeCap(Paint.Cap.ROUND);
    }

    public void setLabel(String value) { label = value; invalidate(); }
    public void setOnConfirmListener(OnConfirmListener l) { listener = l; }

    @Override protected void onMeasure(int wSpec, int hSpec) {
        setMeasuredDimension(resolveSize(Ui.dp(getContext(), 260), wSpec),
                resolveSize(Ui.dp(getContext(), 52), hSpec));
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (confirmed) return true;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                dragging = true;
                animating = false;
                Choreographer.getInstance().removeFrameCallback(cb);
                dragStartX = event.getX();
                dragStartPos = thumbPos;
                return true;
            case MotionEvent.ACTION_MOVE:
                if (dragging) {
                    float range = getWidth() - trackHeight() * 1.0f;
                    thumbPos = LiquidGlassPhysics.clamp01(
                            dragStartPos + (event.getX() - dragStartX) / Math.max(1f, range));
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                if (GlassComponentPhysics.slideConfirmed(thumbPos, 0.85f)) {
                    confirmed = true;
                    thumbPos = 1f;
                    invalidate();
                    if (listener != null) listener.onConfirmed();
                } else {
                    startSpringBack();
                }
                return true;
        }
        return super.onTouchEvent(event);
    }

    private void startSpringBack() {
        if (animating) return;
        animating = true;
        spring.position = thumbPos;
        spring.velocity = 0;
        lastFrame = 0;
        Choreographer.getInstance().postFrameCallback(cb);
    }

    private final Choreographer.FrameCallback cb = new Choreographer.FrameCallback() {
        @Override public void doFrame(long t) {
            if (!animating) return;
            float dt = lastFrame == 0 ? 1f / 60f : (t - lastFrame) / 1e9f;
            lastFrame = t;
            spring.step(0f, dt);
            thumbPos = spring.position;
            if (spring.atRest(0f)) { thumbPos = 0f; animating = false; }
            else Choreographer.getInstance().postFrameCallback(this);
            invalidate();
        }
    };

    private float trackHeight() { return getHeight() - Ui.dp(getContext(), 4); }

    @Override protected void onDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight();
        float inset = Ui.dp(getContext(), 2);
        trackRect.set(inset, inset, w - inset, h - inset);
        float radius = trackRect.height() / 2f;
        // 轨道
        trackPaint.setColor(Ui.isDark() ? Ui.withAlpha(Ui.SURFACE, 100) : Ui.withAlpha(Ui.SURFACE, 180));
        canvas.drawRoundRect(trackRect, radius, radius, trackPaint);
        // 轨道描边
        trackPaint.setStyle(Paint.Style.STROKE);
        trackPaint.setStrokeWidth(Ui.dp(getContext(), 1));
        trackPaint.setColor(Ui.withAlpha(Ui.PRIMARY, 60));
        canvas.drawRoundRect(trackRect, radius, radius, trackPaint);
        trackPaint.setStyle(Paint.Style.FILL);
        // 文字（随滑块淡出）
        textPaint.setColor(Ui.MUTED);
        textPaint.setTextSize(Ui.dp(getContext(), 13));
        textPaint.setAlpha((int)(255 * (1f - thumbPos * 1.5f)));
        canvas.drawText(confirmed ? "已确认" : label,
                trackRect.centerX(), trackRect.centerY() + textPaint.getTextSize() * 0.35f, textPaint);
        // 滑块
        float thumbR = radius - Ui.dp(getContext(), 4);
        float cx = trackRect.left + radius + (trackRect.width() - radius * 2f) * thumbPos;
        float cy = trackRect.centerY();
        thumbPaint.setColor(Ui.PRIMARY);
        canvas.drawCircle(cx, cy, thumbR, thumbPaint);
        // 滑块高光
        thumbPaint.setShader(new LinearGradient(0, cy - thumbR, 0, cy,
                Ui.withAlpha(Color.WHITE, 100), Color.TRANSPARENT, Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, thumbR, thumbPaint);
        thumbPaint.setShader(null);
        // 箭头
        arrowPaint.setColor(Color.WHITE);
        arrowPaint.setStrokeWidth(Ui.dp(getContext(), 2));
        float a = thumbR * 0.3f;
        canvas.drawLine(cx - a * 0.3f, cy - a, cx + a * 0.7f, cy, arrowPaint);
        canvas.drawLine(cx + a * 0.7f, cy, cx - a * 0.3f, cy + a, arrowPaint);
    }
}
