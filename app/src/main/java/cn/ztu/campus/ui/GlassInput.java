package cn.ztu.campus.ui;

import android.content.Context;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;

/**
 * 玻璃输入框（GlassInput 原生移植）。
 * 玻璃底 + 清空按钮 + 聚焦高亮。
 */
public class GlassInput extends FrameLayout {
    private final EditText editText;
    private final ImageView clearButton;

    public GlassInput(Context context, String hint) {
        super(context);
        editText = new EditText(context);
        editText.setHint(hint);
        editText.setHintTextColor(Ui.hint());
        editText.setTextColor(Ui.TEXT);
        editText.setTextSize(14);
        editText.setSingleLine(true);
        editText.setBackground(null);
        editText.setPadding(Ui.dp(context, 14), 0, Ui.dp(context, 40), 0);
        // 与 Ui.input 一致的最小高度：FrameLayout 是 wrap_content，MATCH_PARENT 的
        // 子输入框首轮只按内容高度（约 19dp）测量，必须自己撑到整框高度。
        editText.setMinHeight(Ui.dp(context, 46));
        addView(editText, new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        clearButton = new ImageView(context);
        clearButton.setImageResource(android.R.drawable.ic_delete);
        clearButton.setColorFilter(Ui.MUTED);
        clearButton.setVisibility(GONE);
        clearButton.setContentDescription("清空");
        clearButton.setOnClickListener(v -> editText.setText(""));
        LayoutParams clearLp = new LayoutParams(Ui.dp(context, 36), Ui.dp(context, 36),
                Gravity.END | Gravity.CENTER_VERTICAL);
        clearLp.rightMargin = Ui.dp(context, 4);
        addView(clearButton, clearLp);

        updateBackground(false);
        editText.setOnFocusChangeListener((v, focused) -> updateBackground(focused));
        editText.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) { }
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) { }
            @Override public void afterTextChanged(Editable s) {
                clearButton.setVisibility(s.length() > 0 ? VISIBLE : GONE);
            }
        });
    }

    private void updateBackground(boolean focused) {
        setBackground(Ui.round(getContext(), Ui.SURFACE, 12,
                focused ? Ui.PRIMARY : Ui.BORDER, focused ? 1.5f : 1));
    }

    public EditText editText() { return editText; }
    public String getText() { return editText.getText().toString(); }
    public void setText(String value) { editText.setText(value); }
    public void setInputType(int type) { editText.setInputType(type); }

    @Override protected void onMeasure(int wSpec, int hSpec) {
        super.onMeasure(wSpec, hSpec);
        int min = Ui.dp(getContext(), 46);
        if (getMeasuredHeight() < min) {
            int w = getMeasuredWidth();
            setMeasuredDimension(w, min);
            // 兜底：setMeasuredDimension 发生在 super.onMeasure 之后，MATCH_PARENT 的
            // 子输入框不会自动重测，手动按最终高度补一次，否则框的下半部分点不到输入区。
            editText.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(min, MeasureSpec.EXACTLY));
        }
    }
}
