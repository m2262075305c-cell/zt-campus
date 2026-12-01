package cn.ztu.campus.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;
import android.widget.Space;
import android.widget.Spinner;
import android.widget.TextView;

/**
 * 轻量 UI 工具：统一间距、字体、卡片与配色，不依赖第三方控件库。
 *
 * 配色固定为浅色一套（用户明确不要深色），不再读取系统的深色开关。
 * 卡片是白底 + 16dp 圆角 + 2dp 高度，不描边：白卡与浅灰蓝页面底靠明度差分层，
 * 与 1.8.x 的观感一致（1.9.0 玻璃、1.9.1 描边白卡都已撤回）。
 */
public final class Ui {
    private Ui() {}

    public static final int PRIMARY = Color.rgb(21, 107, 120);
    public static final int PRIMARY_DARK = Color.rgb(14, 78, 89);
    public static final int ACCENT = Color.rgb(244, 162, 97);
    public static final int BG = Color.rgb(245, 247, 250);
    public static final int TEXT = Color.rgb(24, 36, 43);
    public static final int MUTED = Color.rgb(105, 123, 133);
    public static final int BORDER = Color.rgb(229, 236, 239);
    /** 纯白：品牌渐变上的文字/图标、头像、logo 底色都用它。 */
    public static final int WHITE = Color.WHITE;
    /** 卡片、输入框、导航栏等「面」的底色。 */
    public static final int SURFACE = Color.WHITE;
    public static final int GREEN = Color.rgb(42, 157, 143);
    public static final int RED = Color.rgb(220, 92, 78);
    public static final int BLUE = Color.rgb(76, 120, 168);
    /** 课表空格底色：比 BG 略深一档，让网格线和格子分得开。 */
    public static final int SHEET = Color.rgb(241, 244, 246);
    /** 品牌渐变的第三段色（首页/成绩/考试/我的四处卡片共用）。 */
    public static final int GRADIENT_END = Color.rgb(38, 137, 143);

    /** 液态玻璃全局开关：true 时 card() 走玻璃样式，false 回纯白卡。 */
    public static boolean glassEnabled = true;
    /** 玻璃开关持久化键（全局偏好，不按账号分区）。 */
    public static final String GLASS_PREF = "glass_enabled";
    private static final String GLASS_PREFS_FILE = "zt_campus_ui";

    /** 玻璃背景渐变（蓝白渐变，蓝色加深让玻璃卡透色更明显）。 */
    private static final int GLASS_BG_TOP = Color.rgb(222, 235, 252);     // 更蓝
    private static final int GLASS_BG_MID = Color.rgb(230, 240, 252);
    private static final int GLASS_BG_BOTTOM = Color.rgb(243, 246, 250); // 底部浅灰收尾

    private static final int[] COURSE_BG = {
            Color.rgb(226, 241, 242), Color.rgb(234, 239, 250), Color.rgb(250, 239, 225),
            Color.rgb(237, 231, 248), Color.rgb(229, 243, 232), Color.rgb(250, 232, 235)
    };
    private static final int[] COURSE_FG = {
            Color.rgb(20, 113, 122), Color.rgb(67, 91, 158), Color.rgb(183, 111, 39),
            Color.rgb(113, 79, 163), Color.rgb(44, 129, 74), Color.rgb(177, 76, 94)
    };

    /**
     * 配色入口：整套颜色已固定为浅色常量，这里不再有分支。
     * 保留方法是为了让各 Activity/页面在构建视图前有统一的一行调用点，
     * 将来若要重新支持主题切换，只在这里扩展即可。
     */
    public static void init(Context context) {
        // 固定浅色，无须按系统深色开关换色。
        // 玻璃开关持久化：从全局 UI 偏好读取（默认开）。
        try {
            glassEnabled = context.getApplicationContext()
                    .getSharedPreferences(GLASS_PREFS_FILE, Context.MODE_PRIVATE)
                    .getBoolean(GLASS_PREF, true);
        } catch (Exception ignored) {
            glassEnabled = true;
        }
    }

    /** 写玻璃开关（全局）。 */
    public static void setGlassEnabled(Context context, boolean enabled) {
        glassEnabled = enabled;
        context.getApplicationContext()
                .getSharedPreferences(GLASS_PREFS_FILE, Context.MODE_PRIVATE)
                .edit().putBoolean(GLASS_PREF, enabled).apply();
    }

    /** 页面背景：玻璃开时用蓝白渐变（让玻璃卡透出色彩），关时纯 BG。 */
    public static Drawable pageBackground() {
        if (!glassEnabled) {
            GradientDrawable d = new GradientDrawable();
            d.setColor(BG);
            return d;
        }
        GradientDrawable d = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{GLASS_BG_TOP, GLASS_BG_MID, GLASS_BG_BOTTOM});
        return d;
    }

    /** 页面背景色（纯色，用于 setBackgroundColor 的地方）。玻璃开时给顶部蓝白色。 */
    public static int pageBackgroundColor() {
        return glassEnabled ? GLASS_BG_TOP : BG;
    }

    /** 卡片底色。 */
    public static int cardBg() {
        return SURFACE;
    }

    /** 输入框提示色。 */
    public static int hint() {
        return Color.rgb(155, 168, 175);
    }

    public static int dp(Context c, float value) {
        return Math.round(value * c.getResources().getDisplayMetrics().density);
    }

    /** 页面左右留白：手机 16dp，sw600dp 起 28dp（见 values-sw600dp/dimens.xml）。 */
    public static int pagePadding(Context c) {
        return c.getResources().getDimensionPixelSize(cn.ztu.campus.R.dimen.page_padding);
    }

    /**
     * 平板/折叠屏的正文宽度收敛：把整页塞进一个居中、最宽 content_max_width 的容器里。
     * 手机（宽度小于上限）时容器就是 MATCH_PARENT，行为与原来完全一致。
     */
    public static View contentWidth(Context c, View page) {
        int max = c.getResources().getDimensionPixelSize(cn.ztu.campus.R.dimen.content_max_width);
        int screen = c.getResources().getDisplayMetrics().widthPixels;
        if (screen <= max) return page;
        FrameLayout wrap = new FrameLayout(c);
        wrap.setBackgroundColor(BG);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(max,
                ViewGroup.LayoutParams.MATCH_PARENT);
        lp.gravity = Gravity.CENTER_HORIZONTAL | Gravity.TOP;
        wrap.addView(page, lp);
        return wrap;
    }


    public static LinearLayout linear(Context c, boolean vertical) {
        LinearLayout layout = new LinearLayout(c);
        layout.setOrientation(vertical ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        return layout;
    }

    public static FrameLayout frame(Context c) {
        return new FrameLayout(c);
    }

    public static TextView text(Context c, String value, float sp, int color) {
        TextView tv = new TextView(c);
        tv.setText(value);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        tv.setTextColor(color);
        tv.setGravity(Gravity.CENTER_VERTICAL);
        tv.setLineSpacing(dp(c, 2), 1f);
        tv.setFontFeatureSettings("kern");
        return tv;
    }

    public static TextView bold(Context c, String value, float sp, int color) {
        TextView tv = text(c, value, sp, color);
        tv.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return tv;
    }

    public static TextView title(Context c, String value) {
        return bold(c, value, 20, TEXT);
    }

    public static TextView section(Context c, String value) {
        TextView tv = bold(c, value, 17, TEXT);
        tv.setPadding(0, dp(c, 8), 0, dp(c, 8));
        return tv;
    }

    public static TextView caption(Context c, String value) {
        return text(c, value, 12, MUTED);
    }

    public static EditText input(Context c, String hint) {
        EditText input = new EditText(c);
        input.setHint(hint);
        input.setHintTextColor(hint());
        input.setTextColor(TEXT);
        input.setTextSize(14);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setPadding(dp(c, 12), 0, dp(c, 12), 0);
        input.setBackground(round(c, SURFACE, 10, BORDER, 1));
        input.setMinHeight(dp(c, 46));
        return input;
    }

    /** 卡片：玻璃开关打开时用液态玻璃样式，否则纯白卡。 */
    public static LinearLayout card(Context c) {
        if (glassEnabled) return glassCard(c);
        LinearLayout card = linear(c, true);
        card.setPadding(dp(c, 16), dp(c, 16), dp(c, 16), dp(c, 16));
        card.setBackground(round(c, SURFACE, 16));
        card.setElevation(dp(c, 2));
        return card;
    }

    /**
     * 液态玻璃卡片：quzhi 风格的半透明白面 + 渐变 rim 描边 + 上下高光弧线。
     * 不做背景采样（那是 1.9.0 发雾的根因），只做 rim 描边手法，浅色扁平底上不发雾。
     */
    public static LinearLayout glassCard(Context c) {
        LinearLayout card = linear(c, true);
        card.setPadding(dp(c, 16), dp(c, 16), dp(c, 16), dp(c, 16));
        card.setBackground(new GlassDrawable(dp(c, 16), dp(c, 1)));
        // 玻璃本身有外阴影语义（下边缘暗弧线），不再叠系统 elevation。
        return card;
    }

    public static GradientDrawable round(int color, float radiusDp, Integer strokeColor, int strokeDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radiusDp);
        if (strokeColor != null && strokeDp > 0) drawable.setStroke(strokeDp, strokeColor);
        return drawable;
    }

    public static Drawable round(Context c, int color, float radiusDp) {
        return round(color, dp(c, radiusDp), null, 0);
    }

    public static Drawable round(Context c, int color, float radiusDp, int strokeColor, float strokeDp) {
        return round(color, dp(c, radiusDp), strokeColor, dp(c, strokeDp));
    }

    public static TextView pill(Context c, String value, int bg, int fg) {
        TextView tv = bold(c, value, 11, fg);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(c, 10), dp(c, 4), dp(c, 10), dp(c, 4));
        tv.setBackground(round(c, bg, 30));
        return tv;
    }

    public static TextView button(Context c, String value) {
        TextView tv = bold(c, value, 14, Color.WHITE);
        tv.setGravity(Gravity.CENTER);
        tv.setMinHeight(dp(c, 44));
        tv.setPadding(dp(c, 14), dp(c, 9), dp(c, 14), dp(c, 9));
        tv.setBackground(round(c, PRIMARY, 12));
        tv.setClickable(true);
        return tv;
    }

    public static TextView outlineButton(Context c, String value) {
        TextView tv = bold(c, value, 13, PRIMARY);
        tv.setGravity(Gravity.CENTER);
        tv.setMinHeight(dp(c, 40));
        tv.setPadding(dp(c, 12), dp(c, 8), dp(c, 12), dp(c, 8));
        tv.setBackground(round(c, SURFACE, 12, BORDER, 1));
        tv.setClickable(true);
        return tv;
    }

    /**
     * 页面内的下拉框：默认 Spinner 用系统浅色主题的深灰字，深色模式下几乎看不见，
     * 这里统一按当前配色的 TEXT 上色，和周围文字一致。
     */
    public static Spinner spinner(Context c, String[] items) {
        Spinner spinner = new Spinner(c);
        final int color = TEXT;
        final int surface = Color.WHITE;
        ArrayAdapter<String> adapter = new ArrayAdapter<String>(c, android.R.layout.simple_spinner_item, items) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                TextView view = (TextView) super.getView(position, convertView, parent);
                view.setTextColor(color);
                view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                return view;
            }

            @Override
            public View getDropDownView(int position, View convertView, ViewGroup parent) {
                TextView view = (TextView) super.getDropDownView(position, convertView, parent);
                view.setTextColor(color);
                view.setBackgroundColor(surface);
                view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                return view;
            }
        };
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        return spinner;
    }

    public static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(BORDER);
        v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(c, 1)));
        return v;
    }

    public static Space space(Context c, int heightDp) {
        Space space = new Space(c);
        space.setLayoutParams(new LinearLayout.LayoutParams(1, dp(c, heightDp)));
        return space;
    }

    public static void add(ViewGroup parent, View child, int width, int height,
                           int left, int top, int right, int bottom) {
        ViewGroup.MarginLayoutParams lp;
        if (parent instanceof LinearLayout) lp = new LinearLayout.LayoutParams(width, height);
        else if (parent instanceof FrameLayout) lp = new FrameLayout.LayoutParams(width, height);
        else lp = new ViewGroup.MarginLayoutParams(width, height);
        lp.setMargins(left, top, right, bottom);
        parent.addView(child, lp);
    }

    public static void addWeighted(LinearLayout parent, View child, int height, float weight) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, height, weight);
        parent.addView(child, lp);
    }

    public static void margins(View view, int left, int top, int right, int bottom) {
        ViewGroup.LayoutParams raw = view.getLayoutParams();
        if (raw instanceof ViewGroup.MarginLayoutParams) {
            ((ViewGroup.MarginLayoutParams) raw).setMargins(left, top, right, bottom);
            view.setLayoutParams(raw);
        }
    }

    public static void selectable(View view) {
        TypedValue out = new TypedValue();
        view.getContext().getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, out, true);
        view.setForeground(view.getContext().getDrawable(out.resourceId));
        view.setClickable(true);
    }

    public static int courseBg(int index) {
        return COURSE_BG[Math.floorMod(index, COURSE_BG.length)];
    }

    public static int courseFg(int index) {
        return COURSE_FG[Math.floorMod(index, COURSE_FG.length)];
    }

    public static int withAlpha(int color, int alpha) {
        return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color));
    }

    public static ColorStateList tint(int color) {
        return ColorStateList.valueOf(color);
    }
}
