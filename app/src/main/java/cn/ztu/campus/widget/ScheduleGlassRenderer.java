package cn.ztu.campus.widget;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.TextUtils;

/**
 * 今日课表桌面卡片。
 *
 * 设计参考 GitHub 上的极简日程/课表组件（如 shangkeschedule 的「今日」小组件、
 * dayGLANCE 的时间轴列表）：不再做液态玻璃，改成干净的纸质日程卡——
 * 大日期、清晰时间栏、细分隔线、单色强调点，深浅色随系统切换。
 */
final class ScheduleGlassRenderer {
    private ScheduleGlassRenderer() { }

    static Bitmap render(Context context, int width, int height, String dateLabel,
                         ScheduleWidgetModel model) {
        int w = Math.max(240, Math.min(1400, width));
        int h = Math.max(180, Math.min(1200, height));
        float d = Math.max(1f, Math.min(2f, context.getResources().getDisplayMetrics().density));
        boolean dark = (context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;

        int bgTop = dark ? Color.rgb(28, 30, 36) : Color.rgb(255, 255, 252);
        int bgBottom = dark ? Color.rgb(18, 20, 24) : Color.rgb(243, 247, 244);
        int ink = dark ? Color.rgb(246, 247, 243) : Color.rgb(24, 30, 27);
        int muted = dark ? Color.rgb(154, 163, 175) : Color.rgb(122, 133, 128);
        int lineColor = dark ? Color.rgb(48, 52, 60) : Color.rgb(230, 235, 230);
        int chipBg = dark ? Color.rgb(42, 46, 54) : Color.rgb(240, 244, 240);

        Bitmap bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        float radius = 28 * d;
        RectF card = new RectF(3 * d, 4 * d, w - 3 * d, h - 4 * d);

        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(dark ? Color.argb(60, 0, 0, 0) : Color.argb(26, 30, 40, 35));
        paint.setShadowLayer(14 * d, 0, 5 * d,
                dark ? Color.argb(110, 0, 0, 0) : Color.argb(30, 30, 40, 35));
        canvas.drawRoundRect(card, radius, radius, paint);
        paint.clearShadowLayer();

        Path clip = new Path();
        clip.addRoundRect(card, radius, radius, Path.Direction.CW);
        canvas.save();
        canvas.clipPath(clip);
        paint.setShader(new LinearGradient(card.left, card.top, card.left, card.bottom,
                new int[]{bgTop, bgBottom}, new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(card, paint);
        paint.setShader(null);
        canvas.restore();

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, 1f * d));
        paint.setColor(dark ? Color.rgb(44, 48, 56) : Color.rgb(230, 235, 229));
        canvas.drawRoundRect(card, radius, radius, paint);
        paint.setStyle(Paint.Style.FILL);

        float pad = 20 * d;
        TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        text.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        text.setTextSize(10 * d);
        text.setColor(muted);
        canvas.drawText("今日课表", pad, 30 * d, text);

        text.setTextAlign(Paint.Align.RIGHT);
        canvas.drawText(dateLabel, w - pad - 40 * d, 30 * d, text);
        text.setTextAlign(Paint.Align.LEFT);

        // 大数字：3 门课
        text.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        text.setTextSize(30 * d);
        text.setColor(ink);
        String countText = model.entries.isEmpty() ? "—" : String.valueOf(model.totalToday);
        canvas.drawText(countText, pad, 68 * d, text);
        float countW = text.measureText(countText);
        text.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        text.setTextSize(13 * d);
        text.setColor(muted);
        canvas.drawText("门课", pad + countW + 6 * d, 66 * d, text);

        // 周次（右侧小胶囊）
        String week = model.weekKnown ? "第 " + model.week + " 周" : "周次未同步";
        text.setTextSize(9.5f * d);
        float weekW = text.measureText(week);
        RectF weekRect = new RectF(w - pad - weekW - 16 * d, 48 * d, w - pad, 70 * d);
        paint.setColor(chipBg);
        canvas.drawRoundRect(weekRect, 11 * d, 11 * d, paint);
        text.setColor(muted);
        canvas.drawText(week, weekRect.left + 8 * d, 63 * d, text);

        float top = 86 * d;
        float bottom = 20 * d;

        if (model.entries.isEmpty()) {
            text.setTextSize(14 * d);
            text.setColor(ink);
            String[] lines = model.emptyMessage.split("\n");
            float y = Math.max(120 * d, h * .55f);
            for (String line : lines) {
                canvas.drawText(line, pad, y, text);
                y += 24 * d;
            }
        } else {
            int count = model.entries.size();
            float slot = (h - top - bottom) / Math.max(1, count);
            float rowH = Math.min(72 * d, slot);

            for (int i = 0; i < count; i++) {
                ScheduleWidgetModel.Entry entry = model.entries.get(i);
                float y = top + i * slot;
                boolean now = entry.status == ScheduleWidgetModel.STATUS_NOW;
                boolean next = entry.status == ScheduleWidgetModel.STATUS_NEXT;

                if (i > 0) {
                    paint.setColor(lineColor);
                    canvas.drawRect(pad, y - 1 * d, w - pad, y, paint);
                }

                // 时间栏
                text.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                text.setTextSize(11 * d);
                text.setColor(now ? accent(entry.colorIndex, dark) : ink);
                String start = startOf(entry.time);
                String end = endOf(entry.time);
                canvas.drawText(start, pad, y + 16 * d, text);
                text.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
                text.setTextSize(8.5f * d);
                text.setColor(muted);
                if (!end.isEmpty()) canvas.drawText(end, pad, y + 28 * d, text);

                float x = pad + 48 * d;
                // 强调点
                paint.setColor(accent(entry.colorIndex, dark));
                canvas.drawCircle(x, y + 14 * d, 2.8f * d, paint);

                text.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                text.setTextSize(15 * d);
                text.setColor(ink);
                float nameMax = w - pad - 12 * d - (x + 12 * d) - ((now || next) ? 54 * d : 0);
                CharSequence name = TextUtils.ellipsize(entry.name, text,
                        Math.max(24, nameMax), TextUtils.TruncateAt.END);
                canvas.drawText(name.toString(), x + 12 * d, y + 18 * d, text);

                if (!entry.room.isEmpty() && rowH >= 44 * d) {
                    text.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
                    text.setTextSize(9.5f * d);
                    text.setColor(muted);
                    CharSequence room = TextUtils.ellipsize(entry.room, text,
                            Math.max(24, w - pad * 2 - 60 * d), TextUtils.TruncateAt.END);
                    canvas.drawText(room.toString(), x + 12 * d, y + 33 * d, text);
                }

                if (now || next) {
                    String label = now ? "进行中" : "下一节";
                    text.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
                    text.setTextSize(8.5f * d);
                    float lw = text.measureText(label);
                    float lx = w - pad - lw - 8 * d;
                    RectF chip = new RectF(lx - 6 * d, y + 6 * d, w - pad, y + 22 * d);
                    paint.setColor(now ? withAlpha(accent(entry.colorIndex, dark), 36) : chipBg);
                    canvas.drawRoundRect(chip, 8 * d, 8 * d, paint);
                    text.setColor(now ? accent(entry.colorIndex, dark) : muted);
                    canvas.drawText(label, lx, y + 17 * d, text);
                }
            }
        }

        text.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        text.setTextSize(8.5f * d);
        text.setColor(muted);
        String footer = model.overflowCount() > 0
                ? "另有 " + model.overflowCount() + " 门 · 点开查看完整课表"
                : "点开查看完整课表";
        canvas.drawText(footer, pad, h - 8 * d, text);
        return bitmap;
    }

    private static String startOf(String time) {
        if (time == null) return "";
        int dash = time.indexOf('-');
        return dash > 0 ? time.substring(0, dash).trim() : time.trim();
    }

    private static String endOf(String time) {
        if (time == null) return "";
        int dash = time.indexOf('-');
        return dash > 0 && dash + 1 < time.length() ? time.substring(dash + 1).trim() : "";
    }

    private static int accent(int index, boolean dark) {
        int[] light = {Color.rgb(31, 138, 112), Color.rgb(45, 105, 180),
                Color.rgb(190, 120, 30), Color.rgb(120, 90, 190), Color.rgb(190, 80, 100),
                Color.rgb(60, 140, 70)};
        int[] night = {Color.rgb(96, 220, 180), Color.rgb(130, 180, 255),
                Color.rgb(255, 200, 120), Color.rgb(190, 160, 255), Color.rgb(255, 150, 170),
                Color.rgb(150, 220, 150)};
        return (dark ? night : light)[Math.floorMod(index, 6)];
    }

    private static int withAlpha(int color, int alpha) {
        return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color));
    }
}
