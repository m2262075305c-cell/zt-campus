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

import java.util.Random;

/** 星曜暗金：黑曜石底、低饱和暗金光晕与固定细碎星光，不做持续动画。 */
public final class ObsidianGoldBackgroundDrawable extends Drawable {
    private static final int STAR_COUNT = 32;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int drawableAlpha = 255;
    private final float[] starX = new float[STAR_COUNT];
    private final float[] starY = new float[STAR_COUNT];
    private final float[] starRadius = new float[STAR_COUNT];

    public ObsidianGoldBackgroundDrawable() {
        // 固定种子让页面重建后的星光位置不变，也避免逐帧随机造成闪烁。
        Random random = new Random(0x5A17D4L);
        for (int i = 0; i < STAR_COUNT; i++) {
            starX[i] = random.nextFloat();
            starY[i] = random.nextFloat();
            starRadius[i] = 0.45f + random.nextFloat() * 0.85f;
        }
    }

    @Override public void draw(Canvas canvas) {
        float w = getBounds().width();
        float h = getBounds().height();
        if (w <= 0f || h <= 0f) return;
        // 星光会把 paint 的 alpha 留在低值，下一帧底色渐变必须先恢复不透明。
        paint.setAlpha(drawableAlpha);
        paint.setShader(new LinearGradient(0f, 0f, w * 0.16f, h,
                new int[]{0xFF070807, 0xFF12110D, 0xFF080908},
                new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(getBounds(), paint);

        glow(canvas, w * 0.04f, h * 0.02f, Math.max(w, h) * 0.58f, 0x38A9853F);
        glow(canvas, w * 0.98f, h * 0.30f, Math.max(w, h) * 0.48f, 0x2C8B6B32);
        glow(canvas, w * 0.12f, h * 0.96f, Math.max(w, h) * 0.42f, 0x20614D28);

        paint.setShader(null);
        float scale = Math.max(0.7f, Math.min(w, h) / 720f);
        for (int i = 0; i < STAR_COUNT; i++) {
            int alpha = 28 + (i % 4) * 12;
            paint.setColor(i % 3 == 0
                    ? Color.argb(alpha, 237, 220, 174)
                    : Color.argb(alpha, 169, 133, 63));
            float x = getBounds().left + starX[i] * w;
            float y = getBounds().top + starY[i] * h;
            float radius = starRadius[i] * scale;
            canvas.drawCircle(x, y, radius, paint);
            if (i % 9 == 0) {
                paint.setStrokeWidth(Math.max(0.6f, radius * 0.45f));
                canvas.drawLine(x - radius * 2.4f, y, x + radius * 2.4f, y, paint);
                canvas.drawLine(x, y - radius * 2.4f, x, y + radius * 2.4f, paint);
            }
        }
    }

    private void glow(Canvas canvas, float x, float y, float radius, int color) {
        paint.setShader(new RadialGradient(x, y, radius, color,
                Color.TRANSPARENT, Shader.TileMode.CLAMP));
        canvas.drawRect(getBounds(), paint);
    }

    @Override public void setAlpha(int alpha) { drawableAlpha = alpha; paint.setAlpha(alpha); invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
