package cn.ztu.campus.widget;

import android.content.Context;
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

/** 将今日课表画成半透明液态玻璃卡片；RemoteViews 不支持实时背景模糊，故用多层折射高光实现。 */
final class ScheduleGlassRenderer {
    private ScheduleGlassRenderer() { }

    static Bitmap render(Context context, int width, int height, String dateLabel,
                         ScheduleWidgetModel model) {
        int w = Math.max(240, Math.min(1400, width));
        int h = Math.max(180, Math.min(1200, height));
        float density = context.getResources().getDisplayMetrics().density;
        float d = Math.max(1f, Math.min(2f, density));
        Bitmap bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        float radius = 24 * d;
        RectF card = new RectF(2 * d, 2 * d, w - 2 * d, h - 2 * d);
        Path clip = new Path();
        clip.addRoundRect(card, radius, radius, Path.Direction.CW);
        canvas.save();
        canvas.clipPath(clip);

        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setShader(new LinearGradient(0, 0, w, h,
                new int[]{Color.argb(224, 20, 48, 73), Color.argb(192, 27, 74, 92),
                        Color.argb(222, 17, 43, 70)},
                new float[]{0f, .48f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(card, paint);
        paint.setShader(null);

        // 两块柔和的折射光斑，以及顶部的玻璃高光。
        paint.setColor(Color.argb(30, 106, 232, 224));
        canvas.drawCircle(w * .88f, h * .12f, Math.min(w, h) * .52f, paint);
        paint.setColor(Color.argb(24, 135, 166, 255));
        canvas.drawCircle(w * .06f, h * .96f, Math.min(w, h) * .55f, paint);
        paint.setShader(new LinearGradient(0, 0, 0, h * .34f,
                Color.argb(44, 255, 255, 255), Color.TRANSPARENT, Shader.TileMode.CLAMP));
        canvas.drawRect(card.left, card.top, card.right, h * .34f, paint);
        paint.setShader(null);
        canvas.restore();

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, d));
        paint.setColor(Color.argb(96, 224, 250, 255));
        canvas.drawRoundRect(card, radius, radius, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(90, 255, 255, 255));
        canvas.drawRoundRect(new RectF(13 * d, 9 * d, w * .55f, 11 * d), d, d, paint);

        float pad = 18 * d;
        TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        text.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        text.setTextSize(12 * d);
        text.setColor(Color.argb(205, 230, 247, 255));
        canvas.drawText("昭院通  ·  今日课表", pad, 29 * d, text);
        text.setTextAlign(Paint.Align.RIGHT);
        text.setTextSize(11 * d);
        canvas.drawText(dateLabel, w - 55 * d, 29 * d, text);
        text.setTextAlign(Paint.Align.LEFT);

        text.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        text.setTextSize(22 * d);
        text.setColor(Color.WHITE);
        String headline = model.entries.isEmpty() ? "课表" : "今天 " + model.totalToday + " 门课";
        canvas.drawText(headline, pad, 60 * d, text);
        text.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        text.setTextSize(11 * d);
        text.setColor(Color.argb(185, 225, 243, 255));
        String week = model.weekKnown ? "第 " + model.week + " 周" : "周次未同步";
        canvas.drawText(week, pad, 80 * d, text);

        if (model.entries.isEmpty()) {
            text.setTextSize(15 * d);
            text.setColor(Color.argb(235, 255, 255, 255));
            String[] lines = model.emptyMessage.split("\n");
            float y = Math.max(116 * d, h * .52f);
            for (String line : lines) {
                canvas.drawText(line, pad, y, text);
                y += 25 * d;
            }
        } else {
            int count = model.entries.size();
            float top = 94 * d;
            float footer = 22 * d;
            float rowH = Math.max(38 * d, Math.min(66 * d, (h - top - footer) / Math.max(1, count)));
            for (int i = 0; i < count; i++) {
                ScheduleWidgetModel.Entry entry = model.entries.get(i);
                float y = top + i * rowH;
                int accent = accent(entry.colorIndex);
                paint.setColor(Color.argb(26, 255, 255, 255));
                canvas.drawRoundRect(new RectF(pad - 7 * d, y - 4 * d, w - pad + 7 * d,
                        y + rowH - 7 * d), 12 * d, 12 * d, paint);
                paint.setColor(accent);
                canvas.drawRoundRect(new RectF(pad, y + 4 * d, pad + 4 * d,
                        y + rowH - 15 * d), 3 * d, 3 * d, paint);
                text.setTextSize(10 * d);
                text.setColor(Color.argb(210, 224, 244, 255));
                String timing = entry.period + (entry.time.isEmpty() ? "" : "  " + entry.time);
                canvas.drawText(timing, pad + 13 * d, y + 15 * d, text);
                text.setTextSize(15 * d);
                text.setColor(Color.WHITE);
                text.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                CharSequence name = TextUtils.ellipsize(entry.name, text,
                        Math.max(30, w - pad * 2 - 30 * d), TextUtils.TruncateAt.END);
                canvas.drawText(name.toString(), pad + 13 * d, y + 36 * d, text);
                if (!entry.room.isEmpty() && rowH >= 54 * d) {
                    text.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
                    text.setTextSize(10 * d);
                    text.setColor(Color.argb(190, 227, 243, 255));
                    CharSequence room = TextUtils.ellipsize(entry.room, text,
                            Math.max(30, w - pad * 2 - 30 * d), TextUtils.TruncateAt.END);
                    canvas.drawText(room.toString(), pad + 13 * d, y + 52 * d, text);
                }
            }
        }
        text.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        text.setTextSize(10 * d);
        text.setColor(Color.argb(165, 226, 244, 255));
        String footer = model.overflowCount() > 0
                ? "另有 " + model.overflowCount() + " 门 · 点卡片查看完整课表"
                : "点卡片查看完整课表";
        canvas.drawText(footer, pad, h - 12 * d, text);
        return bitmap;
    }

    private static int accent(int index) {
        int[] colors = {Color.rgb(112, 225, 210), Color.rgb(137, 181, 255),
                Color.rgb(255, 190, 119), Color.rgb(207, 164, 255), Color.rgb(255, 153, 174),
                Color.rgb(154, 224, 139)};
        return colors[Math.floorMod(index, colors.length)];
    }
}
