package cn.ztu.campus.ui;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

import java.util.Random;

/** 樱花粉的页面与品牌头：奶白柔光、固定花瓣和低对比樱花，不做持续动画。 */
public final class SakuraBackgroundDrawable extends Drawable {
    private static final int PETAL_COUNT = 18;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int drawableAlpha = 255;
    private final boolean brand;
    private final float[] corners;
    private final float[] petalX = new float[PETAL_COUNT];
    private final float[] petalY = new float[PETAL_COUNT];
    private final float[] petalSize = new float[PETAL_COUNT];
    private final float[] petalAngle = new float[PETAL_COUNT];
    private final Path clipPath = new Path();

    public SakuraBackgroundDrawable() {
        this(false, null);
    }

    public SakuraBackgroundDrawable(float cornerRadius) {
        this(false, allCorners(cornerRadius));
    }

    public SakuraBackgroundDrawable(boolean brand, float[] corners) {
        this.brand = brand;
        this.corners = corners;
        Random random = new Random(0x5A4C04L);
        for (int i = 0; i < PETAL_COUNT; i++) {
            petalX[i] = random.nextFloat();
            petalY[i] = random.nextFloat();
            petalSize[i] = 2.2f + random.nextFloat() * 3.2f;
            petalAngle[i] = random.nextFloat() * 180f;
        }
    }

    private static float[] allCorners(float radius) {
        return new float[]{radius, radius, radius, radius, radius, radius, radius, radius};
    }

    @Override public void draw(Canvas canvas) {
        float w = getBounds().width();
        float h = getBounds().height();
        if (w <= 0f || h <= 0f) return;
        // 花瓣会把 paint 的 alpha 留在低值，下一帧底色渐变必须先恢复不透明，
        // 否则底色会透出窗口底色（深色主题切回浅色时表现为整页发暗）。
        paint.setAlpha(drawableAlpha);
        int save = canvas.save();
        if (corners != null) {
            clipPath.reset();
            clipPath.addRoundRect(new RectF(getBounds()), corners, Path.Direction.CW);
            canvas.clipPath(clipPath);
        }
        paint.setShader(new LinearGradient(0f, 0f, brand ? w : 0f, h,
                brand
                        ? new int[]{0xFF873D59, 0xFFB8577A, 0xFFC06887}
                        : new int[]{0xFFF9D5E1, 0xFFFBE5EC, 0xFFFFF7F9},
                new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(getBounds(), paint);

        glow(canvas, w * 0.08f, h * 0.06f, Math.max(w, h) * 0.56f,
                brand ? 0x38FFDCE8 : 0x65FFFFFF);
        glow(canvas, w * 0.96f, h * 0.40f, Math.max(w, h) * 0.46f,
                brand ? 0x28F8B9D0 : 0x55F0B8CD);

        paint.setShader(null);
        float scale = brand
                ? Math.max(0.75f, Math.min(w, h) / 360f)
                : Math.max(0.8f, Math.min(w, h) / 720f);
        drawFlower(canvas, w * 0.90f, h * (brand ? 0.22f : 0.14f),
                18f * scale, brand ? 0x52FFE4EE : 0x65FFFFFF);
        drawFlower(canvas, w * 0.10f, h * (brand ? 0.88f : 0.76f),
                12f * scale, brand ? 0x30FFF4F8 : 0x48E89AB5);

        int count = brand ? 8 : PETAL_COUNT;
        for (int i = 0; i < count; i++) {
            paint.setColor(brand
                    ? Color.argb(28 + (i % 3) * 10, 255, 236, 243)
                    : Color.argb(35 + (i % 3) * 10, 255, 255, 255));
            float x = getBounds().left + petalX[i] * w;
            float y = getBounds().top + petalY[i] * h;
            drawPetal(canvas, x, y, petalSize[i] * scale, petalAngle[i]);
        }
        canvas.restoreToCount(save);
    }

    private void glow(Canvas canvas, float x, float y, float radius, int color) {
        paint.setShader(new RadialGradient(x, y, radius, color,
                Color.TRANSPARENT, Shader.TileMode.CLAMP));
        canvas.drawRect(getBounds(), paint);
    }

    private void drawFlower(Canvas canvas, float x, float y, float radius, int color) {
        paint.setShader(null);
        paint.setColor(color);
        for (int i = 0; i < 5; i++) {
            int save = canvas.save();
            canvas.rotate(i * 72f, x, y);
            canvas.drawOval(x - radius * 0.28f, y - radius * 0.88f,
                    x + radius * 0.28f, y - radius * 0.08f, paint);
            canvas.restoreToCount(save);
        }
        paint.setColor(brand ? 0x70FFF1CC : 0x80E8A5B9);
        canvas.drawCircle(x, y, Math.max(1f, radius * 0.18f), paint);
    }

    private void drawPetal(Canvas canvas, float x, float y, float size, float angle) {
        int save = canvas.save();
        canvas.rotate(angle, x, y);
        canvas.drawOval(x - size * 0.34f, y - size * 0.62f,
                x + size * 0.34f, y + size * 0.62f, paint);
        canvas.restoreToCount(save);
    }

    @Override public void setAlpha(int alpha) { drawableAlpha = alpha; paint.setAlpha(alpha); invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
