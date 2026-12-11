package cn.ztu.campus.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.Choreographer;
import android.view.SoundEffectConstants;
import android.view.View;
import android.widget.Checkable;

/**
 * 液态玻璃开关（GlassSwitch 的原生移植）。
 *
 * 交互语义对齐 LiquidGlass-Vue 的 GlassSwitch：
 *  - 滑块由 GlassSpring 驱动，切换时带轻微过冲回弹；
 *  - 轨道在关态是半透明玻璃面（rim 高光 + 渐变描边），开态渐变为主题主色；
 *  - 滑块是带顶部高光和描边的玻璃珠，而不是纯色圆点。
 *
 * 视觉只引用 Ui 语义色，七套主题自动适配；与系统 Switch 相同的
 * setChecked / setOnCheckedChangeListener 用法，可直接替换。
 */
public class GlassSwitch extends View implements Checkable {

    public interface OnCheckedChangeListener {
        void onCheckedChanged(GlassSwitch view, boolean checked);
    }

    private boolean checked;
    private OnCheckedChangeListener listener;

    private final GlassSpring spring = GlassSpring.standard();
    private boolean animating;
    private long lastFrameNanos;

    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint trackStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF trackRect = new RectF();

    private final Choreographer.FrameCallback frameCallback = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long frameTimeNanos) {
            if (!animating) return;
            float dt = lastFrameNanos == 0L ? 1f / 60f
                    : (frameTimeNanos - lastFrameNanos) / 1_000_000_000f;
            lastFrameNanos = frameTimeNanos;
            spring.step(checked ? 1f : 0f, dt);
            if (spring.atRest(checked ? 1f : 0f)) {
                spring.snapTo(checked ? 1f : 0f);
                animating = false;
            } else {
                Choreographer.getInstance().postFrameCallback(this);
            }
            invalidate();
        }
    };

    public GlassSwitch(Context context) {
        super(context);
        setClickable(true);
        setFocusable(true);
        setMinimumHeight(Ui.dp(context, 48));
        setMinimumWidth(Ui.dp(context, 56));
        trackStroke.setStyle(Paint.Style.STROKE);
        thumbStroke.setStyle(Paint.Style.STROKE);
    }

    private int dp(float value) {
        return Ui.dp(getContext(), value);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = resolveSize(dp(52), widthMeasureSpec);
        int h = resolveSize(dp(32), heightMeasureSpec);
        setMeasuredDimension(Math.max(w, dp(48)), Math.max(h, dp(32)));
    }

    @Override
    public boolean isChecked() {
        return checked;
    }

    /** 初始化状态用：立即到位，不播放动画。 */
    @Override
    public void setChecked(boolean value) {
        if (checked == value && spring.position == (value ? 1f : 0f)) return;
        checked = value;
        animating = false;
        Choreographer.getInstance().removeFrameCallback(frameCallback);
        spring.snapTo(value ? 1f : 0f);
        lastFrameNanos = 0L;
        invalidate();
    }

    /** 用户交互切换：弹簧动画滑过去。 */
    @Override
    public void toggle() {
        checked = !checked;
        startSpring();
        if (listener != null) listener.onCheckedChanged(this, checked);
    }

    private void startSpring() {
        if (animating) return;
        animating = true;
        lastFrameNanos = 0L;
        Choreographer.getInstance().postFrameCallback(frameCallback);
    }

    public void setOnCheckedChangeListener(OnCheckedChangeListener value) {
        listener = value;
    }

    @Override
    public boolean performClick() {
        toggle();
        playSoundEffect(SoundEffectConstants.CLICK);
        return super.performClick();
    }

    @Override
    protected void onDetachedFromWindow() {
        animating = false;
        Choreographer.getInstance().removeFrameCallback(frameCallback);
        super.onDetachedFromWindow();
    }

    private static int blend(int from, int to, float t) {
        t = LiquidGlassPhysics.clamp01(t);
        return Color.argb(
                (int) (Color.alpha(from) + (Color.alpha(to) - Color.alpha(from)) * t),
                (int) (Color.red(from) + (Color.red(to) - Color.red(from)) * t),
                (int) (Color.green(from) + (Color.green(to) - Color.green(from)) * t),
                (int) (Color.blue(from) + (Color.blue(to) - Color.blue(from)) * t));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight();
        float inset = dp(1);
        trackRect.set(inset, inset, w - inset, h - inset);
        float radius = trackRect.height() / 2f;
        // 允许滑块轻微过冲出轨道端点，但视觉上限定在轨道内
        float progress = Math.max(-0.04f, Math.min(1.04f, spring.position));

        // 1) 轨道：关态玻璃面 → 开态主色
        int offFill = Ui.isDark() ? Ui.withAlpha(Ui.SURFACE, 110) : Ui.withAlpha(Ui.SURFACE, 190);
        int onFill = Ui.PRIMARY;
        trackPaint.setColor(blend(offFill, onFill, progress));
        canvas.drawRoundRect(trackRect, radius, radius, trackPaint);

        // 2) 轨道描边：开态描边淡出，让颜色更实
        int strokeColor = blend(Ui.withAlpha(Ui.PRIMARY, Ui.isDark() ? 90 : 60),
                Ui.withAlpha(Ui.WHITE, 70), progress);
        trackStroke.setColor(strokeColor);
        trackStroke.setStrokeWidth(Math.max(1f, dp(1)));
        canvas.drawRoundRect(trackRect, radius, radius, trackStroke);

        // 3) 轨道顶部 rim 高光（玻璃感的关键）
        sheenPaint.setShader(new LinearGradient(0, trackRect.top, 0,
                trackRect.top + trackRect.height() * 0.5f,
                blend(Ui.withAlpha(Ui.WHITE, Ui.isDark() ? 36 : 70),
                        Ui.withAlpha(Ui.WHITE, 90), progress),
                Color.TRANSPARENT, Shader.TileMode.CLAMP));
        canvas.save();
        canvas.clipRect(trackRect.left, trackRect.top, trackRect.right,
                trackRect.top + trackRect.height() * 0.5f);
        canvas.drawRoundRect(trackRect, radius, radius, sheenPaint);
        canvas.restore();

        // 4) 滑块：玻璃珠（白面 + 顶部高光 + 细描边 + 轻投影）
        float thumbRadius = radius - dp(3.5f);
        float cx = trackRect.left + radius
                + (trackRect.width() - radius * 2f) * progress;
        float cy = trackRect.centerY();
        shadowPaint.setColor(Ui.withAlpha(Color.BLACK, Ui.isDark() ? 60 : 32));
        canvas.drawCircle(cx, cy + dp(1), thumbRadius, shadowPaint);
        thumbPaint.setColor(Ui.isDark() ? Color.rgb(232, 240, 245) : Color.WHITE);
        canvas.drawCircle(cx, cy, thumbRadius, thumbPaint);
        // 滑块顶部高光
        sheenPaint.setShader(new LinearGradient(0, cy - thumbRadius, 0, cy,
                Ui.withAlpha(Ui.WHITE, 200), Color.TRANSPARENT, Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, thumbRadius, sheenPaint);
        thumbStroke.setColor(Ui.withAlpha(Ui.PRIMARY, 70));
        thumbStroke.setStrokeWidth(Math.max(1f, dp(0.8f)));
        canvas.drawCircle(cx, cy, thumbRadius - thumbStroke.getStrokeWidth() / 2f, thumbStroke);
    }
}
