package cn.ztu.campus.ui;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/** 第四主题的静态环境光：鲜亮但不持续动画，低端机也只需几次渐变绘制。 */
public final class RefractionBackgroundDrawable extends Drawable {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int top;
    private final int middle;
    private final int bottom;

    public RefractionBackgroundDrawable(int top, int middle, int bottom) {
        this.top = top;
        this.middle = middle;
        this.bottom = bottom;
    }

    @Override public void draw(Canvas canvas) {
        float w = getBounds().width();
        float h = getBounds().height();
        if (w <= 0f || h <= 0f) return;
        paint.setShader(new LinearGradient(0f, 0f, w * 0.25f, h,
                new int[]{top, middle, bottom}, new float[]{0f, 0.46f, 1f},
                Shader.TileMode.CLAMP));
        canvas.drawRect(getBounds(), paint);

        glow(canvas, w * 0.03f, h * 0.04f, Math.max(w, h) * 0.58f, 0x384493F8);
        glow(canvas, w * 0.99f, h * 0.28f, Math.max(w, h) * 0.48f, 0x2A8954F8);
        glow(canvas, w * 0.12f, h * 0.94f, Math.max(w, h) * 0.46f, 0x243FB950);
        paint.setShader(null);
    }

    private void glow(Canvas canvas, float x, float y, float radius, int color) {
        paint.setShader(new RadialGradient(x, y, radius, color,
                Color.TRANSPARENT, Shader.TileMode.CLAMP));
        canvas.drawRect(getBounds(), paint);
    }

    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
