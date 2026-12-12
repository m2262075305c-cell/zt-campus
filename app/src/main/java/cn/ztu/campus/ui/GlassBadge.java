package cn.ztu.campus.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.Choreographer;
import android.view.View;

/**
 * 流动徽标（GlassBadge 原生移植）。
 * 文字沿玻璃徽标流动，边缘折射背景。
 */
public class GlassBadge extends View {
    private String text = "";
    private float scrollOffset;
    private boolean flowing;
    private long lastFrame;
    private long startTime;
    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    public GlassBadge(Context context) {
        super(context);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setFakeBoldText(true);
    }

    public void setText(String value) { text = value == null ? "" : value; requestLayout(); invalidate(); }
    public String getText() { return text; }

    public void startFlow() {
        if (flowing) return;
        flowing = true;
        startTime = android.os.SystemClock.uptimeMillis();
        lastFrame = 0;
        Choreographer.getInstance().postFrameCallback(cb);
    }

    public void stopFlow() {
        flowing = false;
        Choreographer.getInstance().removeFrameCallback(cb);
    }

    private final Choreographer.FrameCallback cb = new Choreographer.FrameCallback() {
        @Override public void doFrame(long t) {
            if (!flowing) return;
            float dt = lastFrame == 0 ? 1f / 60f : (t - lastFrame) / 1e9f;
            lastFrame = t;
            scrollOffset = GlassComponentPhysics.badgeScroll(
                    android.os.SystemClock.uptimeMillis() - startTime, 0.4f);
            invalidate();
            Choreographer.getInstance().postFrameCallback(this);
        }
    };

    @Override protected void onMeasure(int wSpec, int hSpec) {
        textPaint.setTextSize(Ui.dp(getContext(), 11));
        float tw = textPaint.measureText(text) + Ui.dp(getContext(), 24);
        setMeasuredDimension(resolveSize((int) tw, wSpec), resolveSize(Ui.dp(getContext(), 26), hSpec));
    }

    @Override protected void onDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight();
        rect.set(0, 0, w, h);
        float radius = h / 2f;
        // 玻璃底
        bgPaint.setColor(Ui.isDark() ? Ui.withAlpha(Ui.SURFACE, 120) : Ui.withAlpha(Ui.SURFACE, 200));
        canvas.drawRoundRect(rect, radius, radius, bgPaint);
        // 流光
        float shineX = scrollOffset * (w + Ui.dp(getContext(), 60)) - Ui.dp(getContext(), 30);
        shinePaint.setShader(new LinearGradient(shineX - Ui.dp(getContext(), 20), 0,
                shineX + Ui.dp(getContext(), 20), 0,
                Color.TRANSPARENT, Ui.withAlpha(Color.WHITE, Ui.isDark() ? 30 : 60),
                Shader.TileMode.CLAMP));
        canvas.save();
        canvas.clipRect(rect);
        canvas.drawRect(rect, shinePaint);
        canvas.restore();
        // 描边
        bgPaint.setStyle(Paint.Style.STROKE);
        bgPaint.setStrokeWidth(Ui.dp(getContext(), 1));
        bgPaint.setColor(Ui.withAlpha(Ui.PRIMARY, 50));
        canvas.drawRoundRect(rect, radius, radius, bgPaint);
        bgPaint.setStyle(Paint.Style.FILL);
        // 文字
        textPaint.setColor(Ui.PRIMARY);
        textPaint.setTextSize(Ui.dp(getContext(), 11));
        canvas.drawText(text, rect.centerX(), rect.centerY() + textPaint.getTextSize() * 0.35f, textPaint);
    }
}
