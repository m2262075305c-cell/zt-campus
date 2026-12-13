package cn.ztu.campus.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import cn.ztu.campus.R;

/** 无依赖的启动动画：柔光背景、图标渐入与标题上浮，动画结束不循环耗电。 */
public final class StartupSplashView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Drawable icon;
    private ValueAnimator animator;
    private LinearGradient background;
    private float progress;

    public StartupSplashView(Context context) {
        super(context);
        icon = context.getDrawable(R.mipmap.ic_launcher);
        setContentDescription("昭院通正在启动");
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(1800L);
        animator.setInterpolator(new DecelerateInterpolator());
        animator.addUpdateListener(animation -> {
            progress = (float) animation.getAnimatedValue();
            invalidate();
        });
        animator.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
        super.onDetachedFromWindow();
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        background = new LinearGradient(0, 0, width, height,
                new int[]{Ui.BG, Ui.SURFACE, Ui.BG}, null, Shader.TileMode.CLAMP);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int width = getWidth();
        int height = getHeight();
        if (width == 0 || height == 0) return;
        // 上一帧的文字绘制会把 paint 的 alpha 留在低值，底色渐变前先恢复不透明。
        paint.setAlpha(255);
        paint.setShader(background);
        canvas.drawRect(0, 0, width, height, paint);
        paint.setShader(null);

        // 两团很淡的柔光只做一次位移动画，不创建粒子或持续循环任务。
        paint.setColor(Ui.withAlpha(Ui.PRIMARY, Ui.isDark() ? 30 : 18));
        canvas.drawCircle(width * 0.18f + progress * dp(14), height * 0.18f,
                dp(116), paint);
        paint.setColor(Ui.withAlpha(Ui.ACCENT, Ui.isDark() ? 22 : 13));
        canvas.drawCircle(width * 0.88f - progress * dp(12), height * 0.78f,
                dp(138), paint);

        float eased = Math.max(0f, Math.min(1f, progress));
        float centerX = width / 2f;
        float centerY = height * 0.42f + (1f - eased) * dp(18);
        float haloRadius = dp(68) * (0.84f + eased * 0.16f);
        paint.setColor(Ui.withAlpha(Ui.PRIMARY, (int) (28 * eased)));
        canvas.drawCircle(centerX, centerY, haloRadius, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(1));
        paint.setColor(Ui.withAlpha(Ui.PRIMARY, (int) (70 * eased)));
        canvas.drawCircle(centerX, centerY, haloRadius, paint);
        paint.setStyle(Paint.Style.FILL);

        if (icon != null) {
            float size = dp(88) * (0.84f + eased * 0.16f);
            int left = (int) (centerX - size / 2f);
            int top = (int) (centerY - size / 2f);
            icon.setAlpha((int) (255 * eased));
            icon.setBounds(left, top, (int) (left + size), (int) (top + size));
            icon.draw(canvas);
        }

        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        paint.setTextSize(sp(28));
        paint.setColor(withAlpha(Ui.TEXT, eased));
        canvas.drawText("昭院通", centerX, centerY + dp(83), paint);

        paint.setTypeface(Typeface.DEFAULT);
        paint.setTextSize(sp(14));
        paint.setColor(withAlpha(Ui.MUTED, eased));
        canvas.drawText("校园服务，一触即达", centerX, centerY + dp(113), paint);
        paint.setTextSize(sp(12));
        canvas.drawText("正在安全启动…", centerX, height * 0.84f, paint);
    }

    private static int withAlpha(int color, float fraction) {
        return Color.argb((int) (Color.alpha(color) * fraction),
                Color.red(color), Color.green(color), Color.blue(color));
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    private float sp(float value) {
        return value * getResources().getDisplayMetrics().scaledDensity;
    }
}
