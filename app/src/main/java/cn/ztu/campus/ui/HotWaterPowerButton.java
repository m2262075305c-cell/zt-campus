package cn.ztu.campus.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;

/** 趣智校园源码风格的大圆角水阀开关；仅负责视觉和点击，不直接发起业务请求。 */
public final class HotWaterPowerButton extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path wave = new Path();
    private final RectF arcBounds = new RectF();
    private ValueAnimator loadingAnimator;
    private boolean closeMode;
    private boolean loading;
    private float rotation;

    public HotWaterPowerButton(Context context) {
        super(context);
        setLayerType(LAYER_TYPE_SOFTWARE, null);
        setClickable(true);
        setFocusable(true);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        updateDescription();
    }

    public void setState(boolean close, boolean busy) {
        boolean changed = closeMode != close || loading != busy;
        closeMode = close;
        loading = busy;
        updateDescription();
        if (busy && isAttachedToWindow()) startLoading();
        if (!busy) stopLoading();
        if (changed) invalidate();
    }

    @Override
    public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        invalidate();
    }

    private void updateDescription() {
        setContentDescription(loading
                ? (closeMode ? "正在关闭热水" : "正在开启热水")
                : (closeMode ? "关闭热水" : "开启热水"));
    }

    @Override
    public boolean performClick() {
        performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
        return super.performClick();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (loading) startLoading();
    }

    @Override
    protected void onDetachedFromWindow() {
        stopLoading();
        super.onDetachedFromWindow();
    }

    private void startLoading() {
        if (loadingAnimator != null) return;
        loadingAnimator = ValueAnimator.ofFloat(0f, 360f);
        loadingAnimator.setDuration(1500L);
        loadingAnimator.setRepeatCount(ValueAnimator.INFINITE);
        loadingAnimator.setInterpolator(new AccelerateDecelerateInterpolator());
        loadingAnimator.addUpdateListener(animation -> {
            rotation = (float) animation.getAnimatedValue();
            invalidate();
        });
        loadingAnimator.start();
    }

    private void stopLoading() {
        if (loadingAnimator != null) {
            loadingAnimator.cancel();
            loadingAnimator = null;
        }
        rotation = 0f;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float width = getWidth();
        float height = getHeight();
        if (width <= 0f || height <= 0f) return;
        float side = Math.min(width, height);
        float left = (width - side) / 2f;
        float top = (height - side) / 2f;
        float centerX = width / 2f;
        float centerY = height / 2f;
        int accent = closeMode ? Ui.RED : Ui.PRIMARY;
        int ink = closeMode ? Ui.RED : Ui.PRIMARY;
        float enabledAlpha = isEnabled() ? 1f : 0.42f;

        paint.setShader(null);
        paint.setShadowLayer(0, 0, 0, Color.TRANSPARENT);
        paint.setColor(Ui.withAlpha(accent, Math.round((Ui.isDark() ? 24 : 18) * enabledAlpha)));
        canvas.drawRoundRect(left, top, left + side, top + side, dp(82), dp(82), paint);
        float innerInset = dp(9);
        paint.setColor(Ui.withAlpha(Ui.SURFACE, Math.round((Ui.isDark() ? 90 : 125) * enabledAlpha)));
        canvas.drawRoundRect(left + innerInset, top + innerInset,
                left + side - innerInset, top + side - innerInset, dp(74), dp(74), paint);

        float inset = dp(20);
        RectF button = new RectF(left + inset, top + inset,
                left + side - inset, top + side - inset);
        paint.setShader(new LinearGradient(button.left, button.top, button.right, button.bottom,
                new int[]{Ui.withAlpha(Ui.SURFACE, Math.round(245 * enabledAlpha)),
                        Ui.withAlpha(accent, Math.round((Ui.isDark() ? 55 : 24) * enabledAlpha))},
                null, Shader.TileMode.CLAMP));
        paint.setShadowLayer(dp(14), 0, dp(5),
                Ui.withAlpha(accent, Math.round(42 * enabledAlpha)));
        canvas.drawRoundRect(button, dp(66), dp(66), paint);
        paint.clearShadowLayer();
        paint.setShader(null);
        stroke.setStrokeWidth(dp(1.4f));
        stroke.setColor(Ui.withAlpha(accent, Math.round(70 * enabledAlpha)));
        canvas.drawRoundRect(button, dp(66), dp(66), stroke);

        if (loading) {
            float ringInset = dp(5);
            float diameter = side - ringInset * 2f;
            arcBounds.set(centerX - diameter / 2f, centerY - diameter / 2f,
                    centerX + diameter / 2f, centerY + diameter / 2f);
            stroke.setStrokeWidth(dp(5));
            stroke.setColor(Ui.withAlpha(accent, 100));
            for (int i = 0; i < 10; i++) {
                canvas.drawArc(arcBounds, rotation + i * 36f, 20f, false, stroke);
            }
        }

        stroke.setColor(Ui.withAlpha(ink, Math.round(255 * enabledAlpha)));
        stroke.setStrokeWidth(dp(2.2f));
        float waveWidth = dp(42);
        for (int row = 0; row < 3; row++) {
            float y = centerY - dp(55) + row * dp(6);
            wave.reset();
            wave.moveTo(centerX - waveWidth / 2f, y);
            wave.cubicTo(centerX - dp(14), y - dp(5), centerX - dp(7), y + dp(5), centerX, y);
            wave.cubicTo(centerX + dp(7), y - dp(5), centerX + dp(14), y + dp(5),
                    centerX + waveWidth / 2f, y);
            canvas.drawPath(wave, stroke);
        }

        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        paint.setTextSize(58 * getResources().getDisplayMetrics().scaledDensity);
        paint.setColor(Ui.withAlpha(ink, Math.round(255 * enabledAlpha)));
        Paint.FontMetrics metrics = paint.getFontMetrics();
        float baseline = centerY + dp(40) - (metrics.ascent + metrics.descent) / 2f;
        canvas.drawText(closeMode ? "关" : "开", centerX, baseline, paint);
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }
}
