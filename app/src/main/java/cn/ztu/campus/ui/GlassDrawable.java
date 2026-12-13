package cn.ztu.campus.ui;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/**
 * 液态玻璃卡片背景（参考 quzhi 的 GlassMaterial.kt 手法，纯 Java Canvas 复刻）。
 *
 * quzhi 浅色玻璃的核心（不是全页背景采样，那会发雾）是「半透明白面 + 5 段渐变描边 + 上下 rim 高光」：
 *  - 面板面：0x99FFFFFF（60% 白，半透明玻璃感）
 *  - borderHi：0x90FFFFFF（顶部高光描边）
 *  - borderLo：0x24416B9A（底部蓝灰暗描边）
 *  - innerHighlight：0x60FFFFFF（内高光）
 *  - outerShadow：0x30466F9D（外阴影，蓝灰）
 *
 * 描边是 5 段渐变（顶亮→中淡→底暗→再亮→暗），不是单色；上边缘画一条细高光弧线（0.65dp），
 * 下边缘一条暗弧线模拟玻璃厚度。这就是「液态玻璃」和「磨砂白卡」的分界。
 *
 * 1.9.0 那次做的是「离屏采样 + 折射 + 色散」，在浅色扁平底上三条硬伤（发雾/找不到边界/品牌色渗入），
 * 已回滚。本实现刻意不做背景采样，只做 quzhi 的 rim 描边手法，因此不会发雾。
 */
public class GlassDrawable extends Drawable {
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float radius;
    private final float strokeWidth;
    private final int surface;
    private final int borderHi;
    private final int borderLo;
    private final int innerHighlight;
    private final int outerShadow;

    private final RectF rect = new RectF();

    public GlassDrawable(float radiusPx) {
        this(radiusPx, 1f);
    }

    public GlassDrawable(float radiusPx, float strokeDp) {
        this(radiusPx, strokeDp, Ui.isDark(), Ui.THEME_SAKURA_GLASS.equals(Ui.theme()),
                Ui.THEME_BAMBOO_GLASS.equals(Ui.theme()));
    }

    public GlassDrawable(float radiusPx, float strokeDp, boolean dark, boolean sakura) {
        this(radiusPx, strokeDp, dark, sakura, false);
    }

    public GlassDrawable(float radiusPx, float strokeDp, boolean dark, boolean sakura,
                         boolean bamboo) {
        this.radius = radiusPx;
        // strokeDp 在构造时是像素值（调用方已 dp 转换）
        this.strokeWidth = Math.max(1f, strokeDp);
        fillPaint.setStyle(Paint.Style.FILL);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeWidth(strokeWidth);
        surface = dark ? Ui.withAlpha(Ui.SURFACE, 220)
                : sakura ? 0xB8FFFAFC : bamboo ? 0xB8FCFEFC : 0xB8FFFFFF;
        borderHi = dark ? 0x70D8F3FF : 0xA0FFFFFF;
        borderLo = dark ? 0x50000000 : sakura ? 0x48B66583 : bamboo ? 0x483A7A5E : 0x40416B9A;
        innerHighlight = dark ? 0x50D8F3FF : sakura ? 0x78FFF4F8 : bamboo ? 0x78F2FBF6 : 0x70FFFFFF;
        outerShadow = dark ? 0x70000000 : sakura ? 0x40B86E88 : bamboo ? 0x403C6B52 : 0x38466F9D;
    }

    @Override
    protected void onBoundsChange(android.graphics.Rect bounds) {
        super.onBoundsChange(bounds);
        rect.set(bounds.left, bounds.top, bounds.right, bounds.bottom);
    }

    @Override
    public void draw(Canvas canvas) {
        final float inset = strokeWidth / 2f;
        final float w = rect.width();
        final float h = rect.height();

        // 1) 半透明白面（60% 白，让页面底微微透上来，但不发雾）
        fillPaint.setColor(surface);
        canvas.drawRoundRect(rect, radius, radius, fillPaint);

        // 2) 内高光：顶部一条极淡白渐变（模拟玻璃反光）
        Paint sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
        float sheenH = h * 0.24f;
        sheen.setShader(new LinearGradient(rect.left, rect.top, rect.left, rect.top + sheenH,
                innerHighlight, Color.TRANSPARENT, Shader.TileMode.CLAMP));
        canvas.save();
        Path clip = new Path();
        clip.addRoundRect(rect, radius, radius, Path.Direction.CW);
        canvas.clipPath(clip);
        canvas.drawRect(rect.left, rect.top, rect.right, rect.top + sheenH, sheen);
        canvas.restore();

        // 3) 5 段渐变描边（quzhi border 的核心：顶亮→中淡→底暗→再亮→暗）
        int hi = borderHi, lo = borderLo;
        Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
        border.setStyle(Paint.Style.STROKE);
        border.setStrokeWidth(strokeWidth);
        border.setShader(new LinearGradient(rect.left, rect.top, rect.left + w * 0.65f, rect.bottom,
                new int[]{hi, withAlpha(hi, 0.45f), withAlpha(lo, 0.5f), withAlpha(hi, 0.3f), lo},
                new float[]{0f, 0.22f, 0.58f, 0.8f, 1f},
                Shader.TileMode.CLAMP));
        canvas.drawRoundRect(new RectF(rect.left + inset, rect.top + inset,
                rect.right - inset, rect.bottom - inset), Math.max(0, radius - inset),
                Math.max(0, radius - inset), border);

        // 4) 上边缘高光弧线（rim light：左右淡、中间亮）
        Paint rimLight = new Paint(Paint.ANTI_ALIAS_FLAG);
        rimLight.setStyle(Paint.Style.STROKE);
        rimLight.setStrokeCap(Paint.Cap.ROUND);
        float rimW = Math.max(1f, strokeWidth * 0.65f);
        rimLight.setStrokeWidth(rimW);
        rimLight.setShader(new LinearGradient(rect.left, rect.top, rect.right, rect.top,
                new int[]{withAlpha(innerHighlight, 0.12f), innerHighlight,
                        withAlpha(innerHighlight, 0.6f), withAlpha(innerHighlight, 0.04f)},
                new float[]{0f, 0.22f, 0.58f, 1f},
                Shader.TileMode.CLAMP));
        float curve = Math.max(0, radius - inset);
        Path upperRim = new Path();
        float y = inset + rimW / 2f;
        upperRim.moveTo(inset, y + curve);
        if (curve > 0f) upperRim.arcTo(new RectF(inset, inset, inset + curve * 2f, inset + curve * 2f), 180f, 90f, false);
        upperRim.lineTo(rect.right - curve - inset, y);
        if (curve > 0f) upperRim.arcTo(new RectF(rect.right - curve * 2f - inset, inset, rect.right - inset, inset + curve * 2f), 270f, 90f, false);
        canvas.drawPath(upperRim, rimLight);

        // 5) 下边缘暗弧线（模拟玻璃厚度）
        Paint rimDark = new Paint(Paint.ANTI_ALIAS_FLAG);
        rimDark.setStyle(Paint.Style.STROKE);
        rimDark.setStrokeCap(Paint.Cap.ROUND);
        rimDark.setStrokeWidth(rimW);
        rimDark.setColor(withAlpha(outerShadow, 0.35f));
        Path lowerRim = new Path();
        float by = rect.bottom - inset - rimW / 2f;
        lowerRim.moveTo(inset, by - curve);
        if (curve > 0f) lowerRim.arcTo(new RectF(inset, by - curve * 2f, inset + curve * 2f, by), 180f, -90f, false);
        lowerRim.lineTo(rect.right - curve - inset, by);
        if (curve > 0f) lowerRim.arcTo(new RectF(rect.right - curve * 2f - inset, by - curve * 2f, rect.right - inset, by), 90f, -90f, false);
        canvas.drawPath(lowerRim, rimDark);
    }

    private static int withAlpha(int color, float scale) {
        int alpha = (int) (Color.alpha(color) * scale);
        return Color.argb(Math.max(0, Math.min(255, alpha)),
                Color.red(color), Color.green(color), Color.blue(color));
    }

    @Override
    public void setAlpha(int alpha) {
        fillPaint.setAlpha(alpha);
        invalidateSelf();
    }

    @Override
    public void setColorFilter(ColorFilter colorFilter) {
        fillPaint.setColorFilter(colorFilter);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
