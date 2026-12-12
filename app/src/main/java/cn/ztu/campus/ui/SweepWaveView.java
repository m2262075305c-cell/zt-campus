package cn.ztu.campus.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.Choreographer;
import android.view.View;

/**
 * 扫幕过渡（sweepPage 原生移植）。
 * 波面带三色色带从左扫到右，遮住屏幕时切换内容，扫过后露出新页面。
 */
public class SweepWaveView extends View {
    private static final long DURATION = 500;
    private float progress;
    private boolean running;
    private long startTime;
    private boolean midpointFired;
    private Runnable onMidpoint, onComplete;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    public SweepWaveView(Context context) {
        super(context);
        setVisibility(GONE);
    }

    public void startSweep(Runnable onMidpoint, Runnable onComplete) {
        this.onMidpoint = onMidpoint;
        this.onComplete = onComplete;
        midpointFired = false;
        progress = 0f;
        running = true;
        startTime = android.os.SystemClock.uptimeMillis();
        setVisibility(VISIBLE);
        Choreographer.getInstance().postFrameCallback(cb);
    }

    private final Choreographer.FrameCallback cb = new Choreographer.FrameCallback() {
        @Override public void doFrame(long t) {
            if (!running) return;
            progress = (float)(android.os.SystemClock.uptimeMillis() - startTime) / DURATION;
            if (!midpointFired && progress >= 0.5f) {
                midpointFired = true;
                if (onMidpoint != null) onMidpoint.run();
            }
            if (progress >= 1f) {
                running = false;
                setVisibility(GONE);
                if (onComplete != null) onComplete.run();
                return;
            }
            invalidate();
            Choreographer.getInstance().postFrameCallback(this);
        }
    };

    @Override protected void onDraw(Canvas canvas) {
        if (!running || progress <= 0) return;
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        int[] colors = {Ui.PRIMARY, Ui.GRADIENT_END, Ui.ACCENT};
        float waveAmp = w * 0.04f;
        float waveWidth = w * 0.15f;
        for (int i = colors.length - 1; i >= 0; i--) {
            float bandP = Math.max(0f, Math.min(1f, progress * 1.25f - i * 0.1f));
            if (bandP <= 0) continue;
            float frontX = GlassComponentPhysics.sweepFrontX(bandP, w, waveWidth);
            path.reset();
            path.moveTo(0, 0);
            for (float y = 0; y <= h; y += h / 30f) {
                float xOff = GlassComponentPhysics.waveOffset(y, h, waveAmp, 3);
                path.lineTo(frontX + xOff, y);
            }
            path.lineTo(0, h);
            path.close();
            paint.setColor(colors[i]);
            canvas.drawPath(path, paint);
        }
    }
}
