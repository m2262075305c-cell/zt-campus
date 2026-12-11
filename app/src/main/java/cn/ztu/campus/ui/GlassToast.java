package cn.ztu.campus.ui;

import android.app.Activity;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * 液态玻璃轻提示（GlassToaster 的原生移植）。
 *
 * 与系统 Toast 的区别：使用当前主题的玻璃卡片材质，从底部居中弹出，
 * 和整体液态玻璃视觉一致。不排队、不阻塞，连点只叠加新提示。
 */
public final class GlassToast {
    private GlassToast() { }

    public static void show(Activity activity, CharSequence message) {
        show(activity, message, 1600L);
    }

    public static void show(Activity activity, CharSequence message, long holdMs) {
        if (activity == null || activity.isFinishing()) return;
        ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
        if (decor == null) return;
        int dp14 = Ui.dp(activity, 14), dp11 = Ui.dp(activity, 11);

        LinearLayout card = Ui.linear(activity, true);
        // 实测：GlassDrawable/GoldGlassDrawable 系列在动态挂到 DecorView 的视图上
        // 不渲染（页面内正常，原因与硬件 clipPath 路径有关），这里用语义色
        // GradientDrawable 保持同样的玻璃药丸观感，七套主题自动适配。
        card.setBackground(Ui.round(activity, Ui.SURFACE, 18, Ui.withAlpha(Ui.PRIMARY, 120), 1));
        card.setPadding(Ui.dp(activity, 18), dp11, Ui.dp(activity, 18), dp11);
        TextView text = Ui.bold(activity, message == null ? "" : message.toString(), 13, Ui.TEXT);
        text.setGravity(Gravity.CENTER);
        card.addView(text);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        lp.bottomMargin = Ui.dp(activity, 96);
        lp.leftMargin = Ui.dp(activity, 32);
        lp.rightMargin = Ui.dp(activity, 32);
        // 注意：这个窗口上 ViewPropertyAnimator 的硬件层合成会导致视图透明不可见，
        // 实测无动画直出最稳定，因此进场直接显示、退场直接移除。
        decor.addView(card, lp);
        card.postDelayed(() -> {
            if (card.isAttachedToWindow()) decor.removeView(card);
        }, holdMs);
    }
}
