package cn.ztu.campus.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.Choreographer;
import android.view.View;

/**
 * 异步动作按钮（GlassActionButton 原生移植）。
 * idle → pending → success，弹簧按压反馈。
 */
public class GlassActionButton extends View {
    public enum State { IDLE, PENDING, SUCCESS }

    private State state = State.IDLE;
    private String idleLabel = "同步", pendingLabel = "同步中…", successLabel = "已同步";
    private Runnable action;
    private float spinAngle;
    private boolean spinning;
    private long lastFrame;
    private long successStart;
    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint spinPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    public GlassActionButton(Context context) {
        super(context);
        setClickable(true);
        textPaint.setTextAlign(Paint.Align.CENTER);
        spinPaint.setStyle(Paint.Style.STROKE);
        spinPaint.setStrokeCap(Paint.Cap.ROUND);
    }

    public void setLabels(String idle, String pending, String success) {
        idleLabel = idle; pendingLabel = pending; successLabel = success;
        invalidate();
    }

    public void setAction(Runnable value) { action = value; }

    public State getState() { return state; }

    public void startPending() {
        if (state == State.PENDING) return;
        state = State.PENDING;
        spinning = true;
        lastFrame = 0;
        Choreographer.getInstance().postFrameCallback(cb);
        invalidate();
    }

    public void markSuccess() {
        state = State.SUCCESS;
        successStart = android.os.SystemClock.uptimeMillis();
        invalidate();
    }

    public void reset() {
        state = State.IDLE;
        spinning = false;
        Choreographer.getInstance().removeFrameCallback(cb);
        invalidate();
    }

    @Override public boolean performClick() {
        if (state == State.IDLE && action != null) action.run();
        return super.performClick();
    }

    private final Choreographer.FrameCallback cb = new Choreographer.FrameCallback() {
        @Override public void doFrame(long t) {
            if (!spinning) return;
            float dt = lastFrame == 0 ? 1f / 60f : (t - lastFrame) / 1e9f;
            lastFrame = t;
            spinAngle += dt * 360f;
            if (spinAngle > 360f) spinAngle -= 360f;
            // success 2 秒后自动回 idle
            if (state == State.SUCCESS
                    && android.os.SystemClock.uptimeMillis() - successStart > 2000) {
                reset();
                return;
            }
            invalidate();
            Choreographer.getInstance().postFrameCallback(this);
        }
    };

    @Override protected void onMeasure(int wSpec, int hSpec) {
        setMeasuredDimension(resolveSize(Ui.dp(getContext(), 120), wSpec),
                resolveSize(Ui.dp(getContext(), 44), hSpec));
    }

    @Override protected void onDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight();
        float inset = Ui.dp(getContext(), 1);
        rect.set(inset, inset, w - inset, h - inset);
        float radius = h / 2f;
        // 背景
        int bgColor = state == State.SUCCESS ? Ui.GREEN : Ui.PRIMARY;
        bgPaint.setColor(bgColor);
        canvas.drawRoundRect(rect, radius, radius, bgPaint);
        // 描边
        bgPaint.setStyle(Paint.Style.STROKE);
        bgPaint.setStrokeWidth(Ui.dp(getContext(), 1));
        bgPaint.setColor(Ui.withAlpha(Color.WHITE, 60));
        canvas.drawRoundRect(rect, radius, radius, bgPaint);
        bgPaint.setStyle(Paint.Style.FILL);
        // 内容
        textPaint.setColor(Color.WHITE);
        textPaint.setTextSize(Ui.dp(getContext(), 13));
        float cy = rect.centerY() + textPaint.getTextSize() * 0.35f;
        if (state == State.PENDING) {
            float spinR = Ui.dp(getContext(), 7);
            float spinCx = rect.centerX() - Ui.dp(getContext(), 30);
            spinPaint.setColor(Color.WHITE);
            spinPaint.setStrokeWidth(Ui.dp(getContext(), 2));
            canvas.drawArc(spinCx - spinR, rect.centerY() - spinR,
                    spinCx + spinR, rect.centerY() + spinR, spinAngle, 270, false, spinPaint);
            canvas.drawText(pendingLabel, rect.centerX() + Ui.dp(getContext(), 8), cy, textPaint);
        } else if (state == State.SUCCESS) {
            canvas.drawText("✓ " + successLabel, rect.centerX(), cy, textPaint);
        } else {
            canvas.drawText(idleLabel, rect.centerX(), cy, textPaint);
        }
    }
}
