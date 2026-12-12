package cn.ztu.campus.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;

/**
 * 玻璃滑杆（GlassSlider 原生移植）。
 * 沿轨道拖动玻璃滑块调节连续值。
 */
public class GlassSlider extends View {
    public interface OnValueChangeListener { void onValueChanged(float value); }

    private float min = 0, max = 100, value = 0;
    private OnValueChangeListener listener;
    private boolean dragging;
    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF trackRect = new RectF();

    public GlassSlider(Context context) {
        super(context);
        textPaint.setTextAlign(Paint.Align.CENTER);
    }

    public void setRange(float min, float max) { this.min = min; this.max = max; invalidate(); }
    public void setValue(float v) { value = Math.max(min, Math.min(max, v)); invalidate(); }
    public float getValue() { return value; }
    public void setOnValueChangeListener(OnValueChangeListener l) { listener = l; }

    @Override protected void onMeasure(int wSpec, int hSpec) {
        setMeasuredDimension(resolveSize(Ui.dp(getContext(), 200), wSpec),
                resolveSize(Ui.dp(getContext(), 48), hSpec));
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_MOVE:
                dragging = true;
                float trackLeft = Ui.dp(getContext(), 20);
                float trackWidth = getWidth() - trackLeft * 2;
                value = GlassComponentPhysics.sliderValue(event.getX(), trackLeft, trackWidth, min, max);
                invalidate();
                if (listener != null) listener.onValueChanged(value);
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                return true;
        }
        return super.onTouchEvent(event);
    }

    @Override protected void onDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight();
        float trackH = Ui.dp(getContext(), 6);
        float trackLeft = Ui.dp(getContext(), 20);
        float trackW = w - trackLeft * 2;
        float cy = h / 2f + Ui.dp(getContext(), 4);
        float ratio = GlassComponentPhysics.sliderRatio(value, min, max);
        // 轨道
        trackRect.set(trackLeft, cy - trackH / 2f, trackLeft + trackW, cy + trackH / 2f);
        trackPaint.setColor(Ui.isDark() ? Ui.withAlpha(Ui.SURFACE, 80) : Ui.withAlpha(Ui.SURFACE, 180));
        canvas.drawRoundRect(trackRect, trackH / 2f, trackH / 2f, trackPaint);
        // 已填充
        fillPaint.setColor(Ui.PRIMARY);
        if (ratio > 0.01f) {
            canvas.drawRoundRect(new RectF(trackLeft, cy - trackH / 2f,
                    trackLeft + trackW * ratio, cy + trackH / 2f), trackH / 2f, trackH / 2f, fillPaint);
        }
        // 滑块
        float thumbR = Ui.dp(getContext(), 10);
        float thumbX = trackLeft + trackW * ratio;
        thumbPaint.setColor(Color.WHITE);
        canvas.drawCircle(thumbX, cy, thumbR, thumbPaint);
        // 滑块高光
        thumbPaint.setShader(new LinearGradient(0, cy - thumbR, 0, cy,
                Ui.withAlpha(Color.WHITE, 200), Color.TRANSPARENT, Shader.TileMode.CLAMP));
        canvas.drawCircle(thumbX, cy, thumbR, thumbPaint);
        thumbPaint.setShader(null);
        // 滑块描边
        thumbPaint.setStyle(Paint.Style.STROKE);
        thumbPaint.setStrokeWidth(Ui.dp(getContext(), 1));
        thumbPaint.setColor(Ui.withAlpha(Ui.PRIMARY, 80));
        canvas.drawCircle(thumbX, cy, thumbR - 0.5f, thumbPaint);
        thumbPaint.setStyle(Paint.Style.FILL);
        // 值标签
        textPaint.setColor(Ui.TEXT);
        textPaint.setTextSize(Ui.dp(getContext(), 12));
        canvas.drawText(String.valueOf((int) value), w / 2f, cy - thumbR - Ui.dp(getContext(), 6), textPaint);
    }
}
