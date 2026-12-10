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

/** 尊贵金：深棕金渐变与香槟金环境光，不做持续动画。 */
public final class GoldBackgroundDrawable extends Drawable {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    @Override public void draw(Canvas canvas) {
        float w = getBounds().width();
        float h = getBounds().height();
        if (w <= 0f || h <= 0f) return;
        paint.setShader(new LinearGradient(0f, 0f, w * 0.18f, h,
                new int[]{0xFF35240E, 0xFF21170B, 0xFF493113},
                new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(getBounds(), paint);

        glow(canvas, w * 0.02f, h * 0.03f, Math.max(w, h) * 0.66f, 0x70E3BC57);
        glow(canvas, w * 0.98f, h * 0.26f, Math.max(w, h) * 0.56f, 0x66C99B45);
        glow(canvas, w * 0.12f, h * 0.96f, Math.max(w, h) * 0.52f, 0x55B7822F);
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
