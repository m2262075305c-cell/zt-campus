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
 * 三套可持久化主题共用这里的语义色。页面只引用 PRIMARY / TEXT / SURFACE 等
 * 语义值，切换主题后重建视图即可，不需要每个页面各写一套颜色。
 */
public final class Ui {
    private Ui() {}

    public static final String THEME_GLASS = "glass";
    public static final String THEME_LIGHT = "light";
    public static final String THEME_DARK = "dark";
    public static final String THEME_PREF = "interface_theme";
    public static final String ISLAND_PREF = "dynamic_island_enabled";
    private static final String[] THEME_IDS = {THEME_GLASS, THEME_LIGHT, THEME_DARK};
    private static final String[] THEME_NAMES = {"液态玻璃", "清爽浅色", "静谧深色"};
    private static final String[] THEME_DESCRIPTIONS = {
            "柔光背景、半透明卡片与细腻高光描边",
            "纯白卡片、清晰边界，适合长时间阅读",
            "低亮度墨青背景，夜间查看更舒适"
    };

    public static int PRIMARY = Color.rgb(21, 107, 120);
    public static int PRIMARY_DARK = Color.rgb(14, 78, 89);
    public static int ACCENT = Color.rgb(196, 119, 43);
    public static int BG = Color.rgb(245, 247, 250);
    public static int TEXT = Color.rgb(24, 36, 43);
    public static int MUTED = Color.rgb(105, 123, 133);
    public static int BORDER = Color.rgb(229, 236, 239);
    /** 纯白：品牌渐变上的文字/图标、头像、logo 底色都用它。 */
    public static final int WHITE = Color.WHITE;
    /** 卡片、输入框、导航栏等「面」的底色。 */
    public static int SURFACE = Color.WHITE;
    public static int GREEN = Color.rgb(42, 157, 143);
    public static int RED = Color.rgb(220, 92, 78);
    public static int BLUE = Color.rgb(76, 120, 168);
    /** 课表空格底色：比 BG 略深一档，让网格线和格子分得开。 */
    public static int SHEET = Color.rgb(241, 244, 246);
    /** 品牌渐变的第三段色（首页/成绩/考试/我的四处卡片共用）。 */
    public static int GRADIENT_END = Color.rgb(38, 137, 143);

    /** 保留给旧页面判断；现在由 interface_theme 派生。 */
    public static boolean glassEnabled = true;
    public static boolean dynamicIslandEnabled = true;
    private static String currentTheme = THEME_GLASS;
    /** 玻璃开关持久化键（全局偏好，不按账号分区）。 */
    public static final String GLASS_PREF = "glass_enabled";
    private static final String GLASS_PREFS_FILE = "zt_campus_ui";

    /** 玻璃背景渐变（蓝白渐变，蓝色加深让玻璃卡透色更明显）。 */
    private static int backgroundTop = Color.rgb(222, 235, 252);
    private static int backgroundMid = Color.rgb(230, 240, 252);
    private static int backgroundBottom = Color.rgb(243, 246, 250);

    private static int[] COURSE_BG = {
            Color.rgb(226, 241, 242), Color.rgb(234, 239, 250), Color.rgb(250, 239, 225),
            Color.rgb(237, 231, 248), Color.rgb(229, 243, 232), Color.rgb(250, 232, 235)
    };
    private static int[] COURSE_FG = {
            Color.rgb(20, 113, 122), Color.rgb(67, 91, 158), Color.rgb(183, 111, 39),
            Color.rgb(113, 79, 163), Color.rgb(44, 129, 74), Color.rgb(177, 76, 94)
    };

    /** 所有 Activity 都在构建视图前调用；同时设置系统 AlertDialog 的明暗主题。 */
    public static void init(Context context) {
        try {
            android.content.SharedPreferences prefs = context.getApplicationContext()
                    .getSharedPreferences(GLASS_PREFS_FILE, Context.MODE_PRIVATE);
            String fallback = prefs.getBoolean(GLASS_PREF, true) ? THEME_GLASS : THEME_LIGHT;
            currentTheme = normalizeTheme(prefs.getString(THEME_PREF, fallback));
            dynamicIslandEnabled = prefs.getBoolean(ISLAND_PREF, true);
        } catch (Exception ignored) {
            currentTheme = THEME_GLASS;
            dynamicIslandEnabled = true;
        }
        applyPalette();
        context.setTheme(isDark() ? cn.ztu.campus.R.style.Theme_ZTCampus_Dark
                : cn.ztu.campus.R.style.Theme_ZTCampus);
    }

    /** 兼容旧调用，同时把旧玻璃开关迁移为完整主题。 */
    public static void setGlassEnabled(Context context, boolean enabled) {
        setTheme(context, enabled ? THEME_GLASS : THEME_LIGHT);
    }

    public static void setTheme(Context context, String theme) {
        currentTheme = normalizeTheme(theme);
        applyPalette();
        context.getApplicationContext()
                .getSharedPreferences(GLASS_PREFS_FILE, Context.MODE_PRIVATE)
                .edit().putString(THEME_PREF, currentTheme)
                .putBoolean(GLASS_PREF, glassEnabled).apply();
    }

    public static void setDynamicIslandEnabled(Context context, boolean enabled) {
        dynamicIslandEnabled = enabled;
        context.getApplicationContext()
                .getSharedPreferences(GLASS_PREFS_FILE, Context.MODE_PRIVATE)
                .edit().putBoolean(ISLAND_PREF, enabled).apply();
    }

    public static String theme() { return currentTheme; }
    public static String[] themeIds() { return THEME_IDS.clone(); }

    public static String themeName(String id) {
        int index = themeIndex(id);
        return THEME_NAMES[index];
    }

    public static String themeDescription(String id) {
        return THEME_DESCRIPTIONS[themeIndex(id)];
    }

    public static boolean isDark() { return THEME_DARK.equals(currentTheme); }

    /** 主题选择器的小色板，不修改当前主题。 */
    public static int[] previewColors(String id) {
        String theme = normalizeTheme(id);
        if (THEME_DARK.equals(theme)) {
            return new int[]{Color.rgb(10, 23, 32), Color.rgb(20, 47, 58),
                    Color.rgb(15, 118, 110), Color.rgb(237, 245, 247)};
        }
        if (THEME_LIGHT.equals(theme)) {
            return new int[]{Color.rgb(245, 247, 250), Color.WHITE,
                    Color.rgb(21, 107, 120), Color.rgb(24, 36, 43)};
        }
        return new int[]{Color.rgb(211, 230, 252), Color.rgb(240, 231, 252),
                Color.rgb(21, 107, 120), Color.WHITE};
    }

    private static int themeIndex(String id) {
        String theme = normalizeTheme(id);
        for (int i = 0; i < THEME_IDS.length; i++) if (THEME_IDS[i].equals(theme)) return i;
        return 0;
    }

    private static String normalizeTheme(String id) {
        for (String theme : THEME_IDS) if (theme.equals(id)) return theme;
        return THEME_GLASS;
    }

    private static void applyPalette() {
        glassEnabled = THEME_GLASS.equals(currentTheme);
        if (isDark()) {
            PRIMARY = Color.rgb(45, 157, 151);
            PRIMARY_DARK = Color.rgb(7, 25, 34);
            ACCENT = Color.rgb(244, 177, 109);
            BG = Color.rgb(10, 20, 28);
            TEXT = Color.rgb(237, 245, 247);
            MUTED = Color.rgb(157, 178, 188);
            BORDER = Color.rgb(43, 64, 75);
            SURFACE = Color.rgb(21, 39, 49);
            GREEN = Color.rgb(91, 199, 166);
            RED = Color.rgb(244, 132, 119);
            BLUE = Color.rgb(128, 175, 224);
            SHEET = Color.rgb(16, 33, 43);
            GRADIENT_END = Color.rgb(26, 103, 111);
            backgroundTop = Color.rgb(8, 24, 34);
            backgroundMid = Color.rgb(12, 28, 39);
            backgroundBottom = BG;
            COURSE_BG = new int[]{0xFF173D42, 0xFF202E4B, 0xFF473421,
                    0xFF35294B, 0xFF193D31, 0xFF482B34};
            COURSE_FG = new int[]{0xFF75D8DA, 0xFFAEBFFF, 0xFFFFC47D,
                    0xFFD0B5FF, 0xFF8ADFAE, 0xFFFFA7B8};
            return;
        }
        PRIMARY = Color.rgb(21, 107, 120);
        PRIMARY_DARK = Color.rgb(14, 78, 89);
        ACCENT = Color.rgb(196, 119, 43);
        BG = Color.rgb(245, 247, 250);
        TEXT = Color.rgb(24, 36, 43);
        MUTED = Color.rgb(105, 123, 133);
        BORDER = Color.rgb(229, 236, 239);
        SURFACE = Color.WHITE;
        GREEN = Color.rgb(42, 137, 116);
        RED = Color.rgb(205, 75, 65);
        BLUE = Color.rgb(76, 120, 168);
        SHEET = Color.rgb(241, 244, 246);
        GRADIENT_END = Color.rgb(38, 137, 143);
            COURSE_BG = new int[]{0xFFE2F1F2,
                0xFFEAEFFA, 0xFFFAEFE1, 0xFFEDE7F8, 0xFFE5F3E8, 0xFFFAE8EB};
        COURSE_FG = new int[]{0xFF14717A, 0xFF435B9E, 0xFFB76F27,
                0xFF714FA3, 0xFF2C814A, 0xFFB14C5E};
        backgroundTop = glassEnabled ? Color.rgb(216, 232, 252) : BG;
        backgroundMid = glassEnabled ? Color.rgb(237, 231, 250) : BG;
        backgroundBottom = glassEnabled ? Color.rgb(240, 247, 249) : BG;
    }

    /** 玻璃主题使用柔和的蓝紫环境光，浅色/深色仍保持克制的背景层次。 */
    public static Drawable pageBackground() {
        return new AmbientBackgroundDrawable(backgroundTop, backgroundMid, backgroundBottom,
                withAlpha(PRIMARY, glassEnabled ? 28 : 15),
                withAlpha(isDark() ? BLUE : Color.rgb(151, 125, 211), glassEnabled ? 25 : 10));
    }

    /** 页面背景色（纯色，用于 setBackgroundColor 的地方）。玻璃开时给顶部蓝白色。 */
    public static int pageBackgroundColor() {
        return backgroundTop;
    }

    /** 卡片底色。 */
    public static int cardBg() {
        return SURFACE;
    }

    /** 输入框提示色。 */
    public static int hint() {
        return isDark() ? Color.rgb(124, 148, 159) : Color.rgb(155, 168, 175);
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

    /** 子页面统一顶栏：清晰的返回入口、48dp 触控区与无障碍说明。 */
    public static LinearLayout topBar(Context c, String value, Runnable back) {
        LinearLayout bar = linear(c, false);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        TextView button = bold(c, "‹", 30, PRIMARY);
        button.setGravity(Gravity.CENTER);
        button.setContentDescription("返回");
        button.setBackground(round(c, withAlpha(PRIMARY, isDark() ? 32 : 18), 16));
        button.setOnClickListener(v -> back.run());
        bar.addView(button, new LinearLayout.LayoutParams(dp(c, 48), dp(c, 48)));
        TextView title = title(c, value);
        title.setPadding(dp(c, 14), 0, 0, 0);
        bar.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        return bar;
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
        card.setBackground(round(c, SURFACE, 16, BORDER, isDark() ? 1 : 0));
        card.setElevation(dp(c, isDark() ? 0 : 2));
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

    /** 底部导航与卡片使用同一种材质，避免玻璃页面底部突然出现一块纯白。 */
    public static Drawable navigationBackground(Context c) {
        if (glassEnabled) return new GlassDrawable(dp(c, 22), dp(c, 1));
        return round(c, SURFACE, 0);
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
        tv.setMinHeight(dp(c, 48));
        tv.setMinWidth(dp(c, 48));
        tv.setPadding(dp(c, 14), dp(c, 9), dp(c, 14), dp(c, 9));
        tv.setBackground(round(c, PRIMARY, 12));
        tv.setClickable(true);
        return tv;
    }

    public static TextView outlineButton(Context c, String value) {
        TextView tv = bold(c, value, 13, PRIMARY);
        tv.setGravity(Gravity.CENTER);
        tv.setMinHeight(dp(c, 48));
        tv.setMinWidth(dp(c, 48));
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
        spinner.setAdapter(spinnerAdapter(c, items));
        spinner.setMinimumHeight(dp(c, 48));
        spinner.setPopupBackgroundDrawable(round(c, SURFACE, 12, BORDER, 1));
        return spinner;
    }

    /** 与 {@link #spinner(Context, String[])} 同色的适配器，供异步更新选项时复用。 */
    public static ArrayAdapter<String> spinnerAdapter(Context c, String[] items) {
        final int color = TEXT;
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
                view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                return view;
            }
        };
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        return adapter;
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
        view.setMinimumHeight(dp(view.getContext(), 48));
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
