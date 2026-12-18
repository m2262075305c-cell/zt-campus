package cn.ztu.campus.widget;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.TextUtils;

/**
 * 今日课表桌面卡片的液态玻璃绘制。
 *
 * 视觉参考（GitHub 高星项目）：
 *  - dashersw/liquid-glass-js（2.0k★）：pill/rounded 形状、tintOpacity≈0.3、镜面边缘高光
 *  - sdegenaar/liquid_glass_widgets（968★）：soft rim highlight、frosted depth、lifted lens
 *  - QWEA0/Liquid-Glass-Android：iOS 26 折射与色散
 *
 * 桌面壁纸会透过半透明卡片，导致画面发花；这里把卡片做成接近不透明的深色玻璃，
 * 用自己的 mesh 渐变提供层次，而不是让壁纸透上来。
 */
final class ScheduleGlassRenderer {
    private ScheduleGlassRenderer() { }

    static Bitmap render(Context context, int width, int height, String dateLabel,
                         ScheduleWidgetModel model) {
        int w = Math.max(240, Math.min(1400, width));
        int h = Math.max(180, Math.min(1200, height));
        float d = Math.max(1f, Math.min(2f, context.getResources().getDisplayMetrics().density));
        Bitmap bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);

        float radius = 26 * d;
        RectF card = new RectF(3 * d, 4 * d, w - 3 * d, h - 4 * d);
        Path clip = new Path();
        clip.addRoundRect(card, radius, radius, Path.Direction.CW);

        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        canvas.save();
        canvas.clipPath(clip);

        // 近不透明深色底：不让壁纸透上来
        paint.setShader(new LinearGradient(card.left, card.top, card.right, card.bottom,
                new int[]{Color.rgb(15, 22, 38), Color.rgb(22, 30, 48), Color.rgb(9, 14, 26)},
                new float[]{0f, .5f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(card, paint);
        paint.setShader(null);

        // Mesh 渐变：靛蓝 / 青 / 品红三团柔光，自带层次
        paint.setShader(new RadialGradient(w * .12f, h * .04f, Math.max(w, h) * .62f,
                new int[]{Color.argb(120, 84, 105, 255), Color.TRANSPARENT},
                new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(card, paint);
        paint.setShader(new RadialGradient(w * .96f, h * .18f, Math.max(w, h) * .55f,
                new int[]{Color.argb(96, 34, 211, 238), Color.TRANSPARENT},
                new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(card, paint);
        paint.setShader(new RadialGradient(w * .55f, h * 1.04f, Math.max(w, h) * .6f,
                new int[]{Color.argb(84, 244, 114, 182), Color.TRANSPARENT},
                new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(card, paint);
        paint.setShader(null);

        // 顶部镜面高光（soft rim highlight）
        paint.setShader(new LinearGradient(0, card.top, 0, card.top + card.height() * .3f,
                new int[]{Color.argb(64, 255, 255, 255), Color.TRANSPARENT},
                new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(card.left, card.top, card.right, card.top + card.height() * .3f, paint);
        paint.setShader(null);

        // 边缘色散
        paint.setShader(new LinearGradient(card.left, card.top, card.right, card.bottom,
                new int[]{Color.argb(56, 140, 235, 255), Color.argb(0, 0, 0, 0),
                        Color.argb(48, 180, 150, 255)},
                new float[]{0f, .5f, 1f}, Shader.TileMode.CLAMP));
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2.2f * d);
        canvas.drawRoundRect(card, radius, radius, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(null);
        canvas.restore();

        // 细边
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, 1.1f * d));
        paint.setColor(Color.argb(96, 255, 255, 255));
        canvas.drawRoundRect(card, radius, radius, paint);
        paint.setStyle(Paint.Style.FILL);

        float pad = 20 * d;
        TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        text.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        text.setTextSize(10 * d);
        text.setColor(Color.argb(170, 226, 238, 255));
        canvas.drawText("昭院通 · 今日课表", pad, 30 * d, text);

        text.setTextAlign(Paint.Align.RIGHT);
        text.setColor(Color.argb(150, 220, 235, 255));
        canvas.drawText(dateLabel, w - pad - 42 * d, 30 * d, text);
        text.setTextAlign(Paint.Align.LEFT);

        // 大数字 + 单位
        if (model.entries.isEmpty()) {
            text.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            text.setTextSize(24 * d);
            text.setColor(Color.rgb(248, 251, 255));
            canvas.drawText("今日课表", pad, 66 * d, text);
        } else {
            text.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            text.setTextSize(30 * d);
            text.setColor(Color.rgb(248, 251, 255));
            String num = String.valueOf(model.totalToday);
            canvas.drawText(num, pad, 68 * d, text);
            float numW = text.measureText(num);
            text.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            text.setTextSize(13 * d);
            text.setColor(Color.argb(190, 222, 236, 255));
            canvas.drawText("门课", pad + numW + 6 * d, 66 * d, text);
        }

        // 周次胶囊
        String week = model.weekKnown ? "第 " + model.week + " 周" : "周次未同步";
        text.setTextSize(9.5f * d);
        float pw = text.measureText(week);
        RectF pill = new RectF(pad, 78 * d, pad + pw + 16 * d, 99 * d);
        paint.setColor(Color.argb(30, 255, 255, 255));
        canvas.drawRoundRect(pill, 11 * d, 11 * d, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(0.9f * d);
        paint.setColor(Color.argb(58, 255, 255, 255));
        canvas.drawRoundRect(pill, 11 * d, 11 * d, paint);
        paint.setStyle(Paint.Style.FILL);
        text.setColor(Color.argb(205, 226, 240, 255));
        canvas.drawText(week, pad + 8 * d, 93 * d, text);

        if (model.entries.isEmpty()) {
            text.setTextSize(14 * d);
            text.setColor(Color.argb(220, 240, 247, 255));
            String[] lines = model.emptyMessage.split("\n");
            float y = Math.max(132 * d, h * .58f);
            for (String line : lines) {
                canvas.drawText(line, pad, y, text);
                y += 24 * d;
            }
        } else {
            int count = model.entries.size();
            float top = 112 * d;
            float bottom = 26 * d;
            float slot = (h - top - bottom) / Math.max(1, count);
            float rowH = Math.max(36 * d, Math.min(78 * d, slot - 7 * d));

            for (int i = 0; i < count; i++) {
                ScheduleWidgetModel.Entry entry = model.entries.get(i);
                float y = top + i * slot;
                RectF row = new RectF(pad - 10 * d, y, w - pad + 10 * d, y + rowH);
                boolean now = entry.status == ScheduleWidgetModel.STATUS_NOW;
                boolean next = entry.status == ScheduleWidgetModel.STATUS_NEXT;

                paint.setColor(Color.argb(now ? 40 : (next ? 26 : 16), 255, 255, 255));
                canvas.drawRoundRect(row, 15 * d, 15 * d, paint);
                if (now) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(1.2f * d);
                    paint.setColor(Color.argb(120, 120, 226, 214));
                    canvas.drawRoundRect(row, 15 * d, 15 * d, paint);
                    paint.setStyle(Paint.Style.FILL);
                }

                // 左侧课程色条
                float barLeft = row.left + 9 * d;
                paint.setColor(accent(entry.colorIndex));
                canvas.drawRoundRect(new RectF(barLeft, row.top + 9 * d, barLeft + 3.6f * d,
                        row.bottom - 9 * d), 2 * d, 2 * d, paint);

                float contentLeft = barLeft + 13 * d;
                float cy = row.centerY();
                boolean compact = rowH < 52 * d;
                String timing = entry.period;

                if (compact) {
                    text.setTextSize(9 * d);
                    text.setColor(Color.argb(165, 220, 236, 255));
                    float tw = text.measureText(timing);
                    canvas.drawText(timing, contentLeft, cy + 3.2f * d, text);

                    text.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                    text.setTextSize(15 * d);
                    text.setColor(Color.rgb(250, 252, 255));
                    float left = contentLeft + tw + 12 * d;
                    float nameMax = w - pad - 12 * d - left - ((now || next) ? 52 * d : 0);
                    CharSequence name = TextUtils.ellipsize(entry.name, text,
                            Math.max(24, nameMax), TextUtils.TruncateAt.END);
                    canvas.drawText(name.toString(), left, cy + 4.8f * d, text);

                    if (!entry.room.isEmpty()) {
                        float nameW = text.measureText(name.toString());
                        float roomLeft = left + nameW + 10 * d;
                        float roomMax = w - pad - 10 * d - roomLeft;
                        if (roomMax > 40 * d) {
                            text.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
                            text.setTextSize(9 * d);
                            text.setColor(Color.argb(135, 208, 226, 255));
                            CharSequence room = TextUtils.ellipsize(entry.room, text,
                                    roomMax, TextUtils.TruncateAt.END);
                            canvas.drawText(room.toString(), roomLeft, cy + 3.4f * d, text);
                        }
                    }
                } else {
                    text.setTextSize(9.5f * d);
                    text.setColor(Color.argb(160, 220, 236, 255));
                    canvas.drawText(timing, contentLeft, row.top + 16 * d, text);

                    text.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                    text.setTextSize(16 * d);
                    text.setColor(Color.rgb(250, 252, 255));
                    float nameMax = w - pad * 2 - 30 * d - ((now || next) ? 52 * d : 0);
                    CharSequence name = TextUtils.ellipsize(entry.name, text,
                            Math.max(24, nameMax), TextUtils.TruncateAt.END);
                    canvas.drawText(name.toString(), contentLeft, row.top + 38 * d, text);

                    if (!entry.room.isEmpty() && rowH >= 66 * d) {
                        text.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
                        text.setTextSize(9.5f * d);
                        text.setColor(Color.argb(145, 210, 228, 255));
                        CharSequence room = TextUtils.ellipsize(entry.room, text,
                                Math.max(24, w - pad * 2 - 30 * d), TextUtils.TruncateAt.END);
                        canvas.drawText(room.toString(), contentLeft, row.top + 54 * d, text);
                    }
                }

                if (now || next) {
                    String label = now ? "进行中" : "下一节";
                    text.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
                    text.setTextSize(8.5f * d);
                    float lw = text.measureText(label);
                    float lx = w - pad - lw - 10 * d;
                    RectF chip = new RectF(lx - 6 * d, cy - 8 * d, w - pad + 1 * d, cy + 9 * d);
                    paint.setColor(now ? Color.argb(58, 120, 226, 214) : Color.argb(40, 146, 186, 255));
                    canvas.drawRoundRect(chip, 7 * d, 7 * d, paint);
                    text.setColor(now ? Color.rgb(150, 240, 226) : Color.rgb(176, 206, 255));
                    canvas.drawText(label, lx, cy + 3.2f * d, text);
                }
            }
        }

        text.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        text.setTextSize(9 * d);
        text.setColor(Color.argb(120, 210, 226, 255));
        String footer = model.overflowCount() > 0
                ? "另有 " + model.overflowCount() + " 门 · 点卡片查看完整课表"
                : "点卡片查看完整课表";
        canvas.drawText(footer, pad, h - 11 * d, text);
        return bitmap;
    }

    private static int accent(int index) {
        int[] colors = {Color.rgb(129, 230, 217), Color.rgb(147, 197, 253),
                Color.rgb(253, 186, 116), Color.rgb(196, 181, 253), Color.rgb(251, 113, 133),
                Color.rgb(134, 239, 172)};
        return colors[Math.floorMod(index, colors.length)];
    }
}
