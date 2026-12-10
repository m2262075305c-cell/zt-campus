package cn.ztu.campus.ui;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/** 尊贵金的棕金玻璃，以及星曜暗金的黑金玻璃，共用金属边缘绘制。 */
public final class GoldGlassDrawable extends Drawable {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float radius;
    private final float strokeWidth;
    private final boolean obsidian;
    private final RectF rect = new RectF();
    private final Path outer = new Path();
    private final Path inner = new Path();

    public GoldGlassDrawable(float radiusPx, float strokeWidthPx) {
        this(radiusPx, strokeWidthPx, false);
    }

    public GoldGlassDrawable(float radiusPx, float strokeWidthPx, boolean obsidian) {
        radius = radiusPx;
        strokeWidth = Math.max(1f, strokeWidthPx);
        this.obsidian = obsidian;
    }

    @Override protected void onBoundsChange(Rect bounds) {
        super.onBoundsChange(bounds);
        float inset = strokeWidth * 0.5f;
        rect.set(bounds.left + inset, bounds.top + inset,
                bounds.right - inset, bounds.bottom - inset);
        outer.reset();
        outer.addRoundRect(rect, radius, radius, Path.Direction.CW);
        float edge = LiquidGlassPhysics.edgeWidth(rect.width(), rect.height(), radius, strokeWidth);
        RectF inside = new RectF(rect.left + edge, rect.top + edge,
                rect.right - edge, rect.bottom - edge);
        inner.reset();
        inner.addRoundRect(inside, Math.max(0f, radius - edge),
                Math.max(0f, radius - edge), Path.Direction.CW);
    }

    @Override public void draw(Canvas canvas) {
        if (rect.width() <= 0f || rect.height() <= 0f) return;

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(strokeWidth * 2.4f);
        paint.setColor(0x85000000);
        canvas.drawRoundRect(offset(rect, 0f, strokeWidth * 1.5f), radius, radius, paint);

        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new LinearGradient(rect.left, rect.top, rect.right * 0.4f, rect.bottom,
                obsidian
                        ? new int[]{0xED242119, 0xD912120F, 0xE61C1912}
                        : new int[]{0xE064461D, 0xC43D2A10, 0xDA503715},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(rect, radius, radius, paint);

        // 细边缘带用明暗错位模拟金属厚度，不使用彩色色散。
        paint.setShader(null);
        int count = canvas.save();
        canvas.clipPath(outer);
        canvas.clipPath(inner, android.graphics.Region.Op.DIFFERENCE);
        paint.setShader(new LinearGradient(rect.left, rect.top, rect.right, rect.bottom,
                obsidian
                        ? new int[]{0x66D8C08A, 0x38614D28, 0x20A9853F, 0x508B6B32, 0x66D8C08A}
                        : new int[]{0x88F7E7B2, 0x48A87B32, 0x30D4AF37, 0x70D5AC5F, 0x88F7E7B2},
                new float[]{0f, 0.25f, 0.50f, 0.76f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(rect, paint);
        canvas.restoreToCount(count);

        count = canvas.save();
        canvas.clipPath(outer);
        paint.setShader(new RadialGradient(rect.left + rect.width() * 0.22f, rect.top,
                Math.max(rect.width(), rect.height()) * 0.62f,
                obsidian ? 0x24E7D3A4 : 0x48FFF3D0,
                Color.TRANSPARENT, Shader.TileMode.CLAMP));
        canvas.drawRect(rect, paint);
        canvas.restoreToCount(count);

        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(strokeWidth);
        paint.setShader(new LinearGradient(rect.left, rect.top, rect.right, rect.bottom,
                obsidian
                        ? new int[]{0xB0D8C08A, 0x48A9853F, 0x608B6B32, 0x88E7D3A4, 0x48614D28}
                        : new int[]{0xE0F6E3AE, 0x60D4AF37, 0x88C99B45, 0xB0F8E9C1, 0x70965F25},
                new float[]{0f, 0.30f, 0.56f, 0.80f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawPath(outer, paint);

        paint.setShader(new LinearGradient(rect.left, rect.top, rect.right, rect.bottom,
                Color.TRANSPARENT, 0x90000000, Shader.TileMode.CLAMP));
        paint.setStrokeWidth(strokeWidth * 0.75f);
        canvas.drawPath(outer, paint);
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
    }

    private static RectF offset(RectF source, float dx, float dy) {
        return new RectF(source.left + dx, source.top + dy,
                source.right + dx, source.bottom + dy);
    }

    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
