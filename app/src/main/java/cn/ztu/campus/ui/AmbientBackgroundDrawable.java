package cn.ztu.campus.ui;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/**
 * 轻量环境光背景：纵向渐变叠加两团径向柔光。
 * 不做实时模糊或像素采样，在 Android 12 模拟器与低端设备上也只有几次 draw 调用。
 */
public final class AmbientBackgroundDrawable extends Drawable {
    private final int top;
    private final int middle;
    private final int bottom;
    private final int glowPrimary;
    private final int glowSecondary;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public AmbientBackgroundDrawable(int top, int middle, int bottom,
                                     int glowPrimary, int glowSecondary) {
        this.top = top;
        this.middle = middle;
        this.bottom = bottom;
        this.glowPrimary = glowPrimary;
        this.glowSecondary = glowSecondary;
    }

    @Override
    public void draw(Canvas canvas) {
        int width = getBounds().width();
        int height = getBounds().height();
        if (width <= 0 || height <= 0) return;
        paint.setShader(new LinearGradient(0, 0, 0, height,
                new int[]{top, middle, bottom}, new float[]{0f, 0.42f, 1f},
                Shader.TileMode.CLAMP));
        canvas.drawRect(getBounds(), paint);

        float radius = Math.max(width, height) * 0.52f;
        paint.setShader(new RadialGradient(width * 0.08f, height * 0.08f, radius,
                glowPrimary, 0, Shader.TileMode.CLAMP));
        canvas.drawRect(getBounds(), paint);
        paint.setShader(new RadialGradient(width * 0.94f, height * 0.36f, radius * 0.86f,
                glowSecondary, 0, Shader.TileMode.CLAMP));
        canvas.drawRect(getBounds(), paint);
        paint.setShader(null);
    }

    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
