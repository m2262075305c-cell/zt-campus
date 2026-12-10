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

/**
 * liquid-glass-react 的原生视觉适配：清晰中心、边缘折射带、色散和双层 rim 高光。
 *
 * <p>Android Canvas 没有 SVG feDisplacementMap。这里不对整页做昂贵截图和像素搬运，
 * 而是把位移限制在几何边缘带，用方向相反的冷暖色边与渐变高光表达折射。
 * 内容始终由上层原生 View 清晰绘制。参考项目：https://github.com/rdev/liquid-glass-react（MIT）。
 */
public final class RefractionGlassDrawable extends Drawable {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float radius;
    private final float strokeWidth;
    private final RectF rect = new RectF();
    private final Path outer = new Path();
    private final Path inner = new Path();

    public RefractionGlassDrawable(float radiusPx, float strokeWidthPx) {
        radius = radiusPx;
        strokeWidth = Math.max(1f, strokeWidthPx);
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

        // 外阴影只画在轮廓外缘，不把阴影叠到文字下面。
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(strokeWidth * 2.2f);
        paint.setColor(0x78000000);
        canvas.drawRoundRect(offset(rect, 0f, strokeWidth * 1.4f), radius, radius, paint);

        // 半透明底只提供轻微雾化，中心不会采样或扭曲。
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new LinearGradient(rect.left, rect.top, rect.right * 0.35f, rect.bottom,
                new int[]{0xE0161B22, 0xB0161B22, 0xD00D1117},
                new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(rect, radius, radius, paint);

        paint.setShader(null);
        int count = canvas.save();
        canvas.clipPath(outer);
        canvas.clipPath(inner, android.graphics.Region.Op.DIFFERENCE);
        // 折射带：冷色与暖色沿对角错开，模拟位移图中的 X/Y 方向变化。
        paint.setShader(new LinearGradient(rect.left, rect.top, rect.right, rect.bottom,
                new int[]{0x78F0F6FC, 0x484493F8, 0x18FFFFFF, 0x528954F8, 0x68F0F6FC},
                new float[]{0f, 0.24f, 0.49f, 0.76f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(rect, paint);
        paint.setShader(null);
        canvas.restoreToCount(count);

        // 顶部光源：类似参考项目的 hover radial highlight，静态时也保留环境反光。
        count = canvas.save();
        canvas.clipPath(outer);
        paint.setShader(new RadialGradient(rect.left + rect.width() * 0.24f, rect.top,
                Math.max(rect.width(), rect.height()) * 0.62f,
                0x30FFFFFF, Color.TRANSPARENT, Shader.TileMode.CLAMP));
        canvas.drawRect(rect, paint);
        paint.setShader(null);
        canvas.restoreToCount(count);

        // 第一层 screen 感高光与第二层 overlay 感边缘。
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(strokeWidth);
        paint.setShader(new LinearGradient(rect.left, rect.top, rect.right, rect.bottom,
                new int[]{0xA0F0F6FC, 0x28F0F6FC, 0x684493F8, 0x88F0F6FC, 0x503D444D},
                new float[]{0f, 0.30f, 0.57f, 0.79f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawPath(outer, paint);
        paint.setShader(null);

        // 极轻的色散：只在左上/右下偏移半像素级，不污染中心文本。
        paint.setStrokeWidth(Math.max(1f, strokeWidth * 0.55f));
        paint.setColor(0x4058A6FF);
        canvas.drawRoundRect(offset(rect, -strokeWidth * 0.32f, 0f), radius, radius, paint);
        paint.setColor(0x388954F8);
        canvas.drawRoundRect(offset(rect, strokeWidth * 0.32f, strokeWidth * 0.15f),
                radius, radius, paint);

        // 底部暗 rim 表现玻璃厚度。
        paint.setStrokeWidth(strokeWidth * 0.8f);
        paint.setShader(new LinearGradient(rect.left, rect.top, rect.right, rect.bottom,
                Color.TRANSPARENT, 0x90000000, Shader.TileMode.CLAMP));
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
