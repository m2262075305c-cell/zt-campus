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

/** 「竹青」主题的页面与品牌头：浅竹青渐变、柔光和固定竹叶，不做持续动画。 */
public final class BambooBackgroundDrawable extends Drawable {
    private static final int LEAF_COUNT = 14;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int drawableAlpha = 255;
    private final boolean brand;
    private final float[] corners;
    private final float[] leafX = new float[LEAF_COUNT];
    private final float[] leafY = new float[LEAF_COUNT];
    private final float[] leafSize = new float[LEAF_COUNT];
    private final float[] leafAngle = new float[LEAF_COUNT];
    private final Path clipPath = new Path();

    public BambooBackgroundDrawable() {
        this(false, null);
    }

    public BambooBackgroundDrawable(float cornerRadius) {
        this(false, allCorners(cornerRadius));
    }

    public BambooBackgroundDrawable(boolean brand, float[] corners) {
        this.brand = brand;
        this.corners = corners;
        Random random = new Random(0xBA8804L);
        for (int i = 0; i < LEAF_COUNT; i++) {
            leafX[i] = random.nextFloat();
            leafY[i] = random.nextFloat();
            leafSize[i] = 4.5f + random.nextFloat() * 5.0f;
            // 竹叶偏细长，角度聚集在 ±60° 附近更像自然下垂。
            leafAngle[i] = -60f + random.nextFloat() * 120f;
        }
    }

    private static float[] allCorners(float radius) {
        return new float[]{radius, radius, radius, radius, radius, radius, radius, radius};
    }

    @Override public void draw(Canvas canvas) {
        float w = getBounds().width();
        float h = getBounds().height();
        if (w <= 0f || h <= 0f) return;
        // 竹叶会把 paint 的 alpha 留在低值，下一帧底色渐变必须先恢复不透明，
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
                        ? new int[]{0xFF0F5B42, 0xFF1B805D, 0xFF2F946E}
                        : new int[]{0xFFDFF0E5, 0xFFE9F5EE, 0xFFF6FBF7},
                new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(getBounds(), paint);

        glow(canvas, w * 0.10f, h * 0.05f, Math.max(w, h) * 0.55f,
                brand ? 0x34D9F2E2 : 0x66FFFFFF);
        glow(canvas, w * 0.94f, h * 0.42f, Math.max(w, h) * 0.44f,
                brand ? 0x26A8DDBD : 0x4DC9E8D4);

        paint.setShader(null);
        float scale = brand
                ? Math.max(0.75f, Math.min(w, h) / 360f)
                : Math.max(0.8f, Math.min(w, h) / 720f);
        // 两片主叶：品牌头右上、页面左上各一组，低对比不抢内容。
        drawLeafCluster(canvas, w * 0.88f, h * (brand ? 0.24f : 0.12f),
                20f * scale, brand ? 0x4CD8F2E2 : 0x5CFFFFFF);
        drawLeafCluster(canvas, w * 0.08f, h * (brand ? 0.86f : 0.78f),
                13f * scale, brand ? 0x2ECDEEDB : 0x42A9D6BB);

        int count = brand ? 7 : LEAF_COUNT;
        for (int i = 0; i < count; i++) {
            boolean paleGreen = i % 4 == 3;
            paint.setColor(brand
                    ? Color.argb(24 + (i % 3) * 9, 226, 246, 236)
                    : paleGreen ? Color.argb(30 + (i % 3) * 8, 150, 205, 175)
                            : Color.argb(38 + (i % 3) * 9, 255, 255, 255));
            float x = getBounds().left + leafX[i] * w;
            float y = getBounds().top + leafY[i] * h;
            drawLeaf(canvas, x, y, leafSize[i] * scale, leafAngle[i]);
        }
        canvas.restoreToCount(save);
    }

    private void glow(Canvas canvas, float x, float y, float radius, int color) {
        paint.setShader(new RadialGradient(x, y, radius, color,
                Color.TRANSPARENT, Shader.TileMode.CLAMP));
        canvas.drawRect(getBounds(), paint);
    }

    /** 一簇三片叶子，朝向略不同，像竹枝末端的小叶组。 */
    private void drawLeafCluster(Canvas canvas, float x, float y, float len, int color) {
        paint.setShader(null);
        paint.setColor(color);
        drawLeaf(canvas, x, y, len, -38f);
        drawLeaf(canvas, x + len * 0.30f, y + len * 0.10f, len * 0.82f, 6f);
        drawLeaf(canvas, x - len * 0.22f, y + len * 0.22f, len * 0.68f, -72f);
    }

    /** 单片竹叶：两段二次曲线合成尖头叶形，中间一条细叶脉。 */
    private void drawLeaf(Canvas canvas, float x, float y, float len, float angle) {
        int save = canvas.save();
        canvas.rotate(angle, x, y);
        float half = len * 0.5f;
        float widen = len * 0.16f;
        Path leaf = new Path();
        leaf.moveTo(x, y - half);
        leaf.quadTo(x + widen, y, x, y + half);
        leaf.quadTo(x - widen, y, x, y - half);
        leaf.close();
        Paint.Style oldStyle = paint.getStyle();
        paint.setStyle(Paint.Style.FILL);
        canvas.drawPath(leaf, paint);
        // 叶脉用同色系更深一点会显脏，直接留白线：把填充色提亮一度画细线。
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(0.6f, len * 0.035f));
        int c = paint.getColor();
        paint.setColor(Color.argb(Math.min(255, Color.alpha(c) + 18),
                Math.min(255, Color.red(c) + 26), Math.min(255, Color.green(c) + 26),
                Math.min(255, Color.blue(c) + 26)));
        canvas.drawLine(x, y - half * 0.72f, x, y + half * 0.72f, paint);
        paint.setColor(c);
        paint.setStyle(oldStyle);
        canvas.restoreToCount(save);
    }

    @Override public void setAlpha(int alpha) { drawableAlpha = alpha; paint.setAlpha(alpha); invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
