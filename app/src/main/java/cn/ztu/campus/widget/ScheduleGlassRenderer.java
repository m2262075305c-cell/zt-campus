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
 * 设计参考（GitHub）：
 *  - QWEA0/Liquid-Glass-Android：iOS 26 液态玻璃的镜面高光、边缘色散、内圆角
 *  - qiqqqqq517/shangkeschedule：课表小组件的「今日」信息层级、进行中/下一节状态
 *
 * RemoteViews 无法实时采样壁纸，用多层 Canvas 渐变 + 高光 + 阴影复刻玻璃质感。
 * 行高不足时自动切换为「单行紧凑」布局，避免文字互相压住。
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

        float radius = 22 * d;
        RectF card = new RectF(2 * d, 5 * d, w - 2 * d, h - 3 * d);
        Path clip = new Path();
        clip.addRoundRect(card, radius, radius, Path.Direction.CW);

        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        // 外阴影
        paint.setColor(Color.argb(60, 0, 0, 0));
        paint.setShadowLayer(16 * d, 0, 6 * d, Color.argb(90, 0, 0, 0));
        canvas.drawRoundRect(card, radius, radius, paint);
        paint.clearShadowLayer();

        canvas.save();
        canvas.clipPath(clip);

        // 玻璃底
        paint.setShader(new LinearGradient(card.left, card.top, card.right, card.bottom,
                new int[]{Color.argb(238, 38, 42, 50), Color.argb(228, 25, 28, 34),
                        Color.argb(244, 14, 16, 20)},
                new float[]{0f, .55f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(card, paint);
        paint.setShader(null);

        // 左上主光
        paint.setShader(new RadialGradient(w * .18f, h * .05f, Math.max(w, h) * .7f,
                new int[]{Color.argb(92, 255, 255, 255), Color.argb(16, 255, 255, 255),
                        Color.TRANSPARENT},
                new float[]{0f, .45f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(card, paint);
        paint.setShader(null);

        // 青/靛色散
        paint.setShader(new RadialGradient(w * .92f, h * .1f, Math.max(w, h) * .5f,
                new int[]{Color.argb(54, 96, 214, 224), Color.TRANSPARENT},
                new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(card, paint);
        paint.setShader(new RadialGradient(w * .05f, h * .98f, Math.max(w, h) * .55f,
                new int[]{Color.argb(42, 124, 140, 255), Color.TRANSPARENT},
                new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(card, paint);
        paint.setShader(null);

        // 顶部镜面条
        paint.setShader(new LinearGradient(0, card.top, 0, card.top + card.height() * .26f,
                new int[]{Color.argb(76, 255, 255, 255), Color.TRANSPARENT},
                new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(card.left, card.top, card.right, card.top + card.height() * .26f, paint);
        paint.setShader(null);
        canvas.restore();

        // 白色细边
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, 1.1f * d));
        paint.setColor(Color.argb(120, 255, 255, 255));
        canvas.drawRoundRect(card, radius, radius, paint);
        paint.setStyle(Paint.Style.FILL);

        float pad = 18 * d;
        TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        text.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        text.setTextSize(10.5f * d);
        text.setColor(Color.argb(185, 232, 242, 255));
        canvas.drawText("昭院通 · 今日课表", pad, 28 * d, text);

        text.setTextAlign(Paint.Align.RIGHT);
        text.setColor(Color.argb(155, 224, 238, 255));
        canvas.drawText(dateLabel, w - pad - 44 * d, 28 * d, text);
        text.setTextAlign(Paint.Align.LEFT);

        text.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        text.setTextSize(22 * d);
        text.setColor(Color.rgb(246, 250, 255));
        String headline = model.entries.isEmpty() ? "今日课表" : "今天 " + model.totalToday + " 门课";
        canvas.drawText(headline, pad, 58 * d, text);

        String week = model.weekKnown ? "第 " + model.week + " 周" : "周次未同步";
        text.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        text.setTextSize(9.5f * d);
        float pw = text.measureText(week);
        RectF pill = new RectF(pad, 68 * d, pad + pw + 14 * d, 87 * d);
        paint.setColor(Color.argb(24, 255, 255, 255));
        canvas.drawRoundRect(pill, 9 * d, 9 * d, paint);
        text.setColor(Color.argb(200, 226, 240, 255));
        canvas.drawText(week, pad + 7 * d, 82 * d, text);

        if (model.entries.isEmpty()) {
            text.setTextSize(14 * d);
            text.setColor(Color.argb(225, 240, 247, 255));
            String[] lines = model.emptyMessage.split("\n");
            float y = Math.max(120 * d, h * .55f);
            for (String line : lines) {
                canvas.drawText(line, pad, y, text);
                y += 23 * d;
            }
        } else {
            int count = model.entries.size();
            float top = 98 * d;
            float bottom = 24 * d;
            float slot = (h - top - bottom) / Math.max(1, count);
            float rowH = Math.max(34 * d, Math.min(74 * d, slot - 6 * d));

            for (int i = 0; i < count; i++) {
                ScheduleWidgetModel.Entry entry = model.entries.get(i);
                float y = top + i * slot;
                RectF row = new RectF(pad - 9 * d, y, w - pad + 9 * d, y + rowH);
                boolean now = entry.status == ScheduleWidgetModel.STATUS_NOW;
                boolean next = entry.status == ScheduleWidgetModel.STATUS_NEXT;

                paint.setColor(Color.argb(now ? 36 : (next ? 24 : 15), 255, 255, 255));
                canvas.drawRoundRect(row, 13 * d, 13 * d, paint);
                if (now) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(1.1f * d);
                    paint.setColor(Color.argb(120, 120, 226, 214));
                    canvas.drawRoundRect(row, 13 * d, 13 * d, paint);
                    paint.setStyle(Paint.Style.FILL);
                }

                float cy = row.centerY();
                paint.setColor(accent(entry.colorIndex));
                canvas.drawCircle(row.left + 12 * d, cy, 3.2f * d, paint);

                String timing = entry.period + (entry.time.isEmpty() ? "" : "  " + entry.time);
                boolean compact = rowH < 50 * d;

                if (compact) {
                    text.setTextSize(9 * d);
                    text.setColor(Color.argb(165, 220, 236, 255));
                    float tw = text.measureText(timing);
                    canvas.drawText(timing, row.left + 21 * d, cy + 3.2f * d, text);

                    text.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                    text.setTextSize(14.5f * d);
                    text.setColor(Color.rgb(248, 251, 255));
                    float left = row.left + 21 * d + tw + 12 * d;
                    float nameMax = w - pad - 12 * d - left - ((now || next) ? 52 * d : 0);
                    CharSequence name = TextUtils.ellipsize(entry.name, text,
                            Math.max(24, nameMax), TextUtils.TruncateAt.END);
                    canvas.drawText(name.toString(), left, cy + 4.6f * d, text);

                    // 同一行尾部补地点，信息密度更高（空间不够时自动省略）。
                    if (!entry.room.isEmpty()) {
                        float nameW = text.measureText(name.toString());
                        float roomLeft = left + nameW + 10 * d;
                        float roomMax = w - pad - 10 * d - roomLeft;
                        if (roomMax > 40 * d) {
                            text.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
                            text.setTextSize(9 * d);
                            text.setColor(Color.argb(140, 210, 228, 255));
                            CharSequence room = TextUtils.ellipsize(entry.room, text,
                                    roomMax, TextUtils.TruncateAt.END);
                            canvas.drawText(room.toString(), roomLeft, cy + 3.4f * d, text);
                        }
                    }
                } else {
                    text.setTextSize(9.5f * d);
                    text.setColor(Color.argb(168, 220, 236, 255));
                    canvas.drawText(timing, row.left + 21 * d, row.top + 14 * d, text);

                    text.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                    text.setTextSize(15.5f * d);
                    text.setColor(Color.rgb(248, 251, 255));
                    float nameMax = w - pad * 2 - 30 * d - ((now || next) ? 52 * d : 0);
                    CharSequence name = TextUtils.ellipsize(entry.name, text,
                            Math.max(24, nameMax), TextUtils.TruncateAt.END);
                    canvas.drawText(name.toString(), row.left + 21 * d, row.top + 35 * d, text);

                    if (!entry.room.isEmpty() && rowH >= 62 * d) {
                        text.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
                        text.setTextSize(9.5f * d);
                        text.setColor(Color.argb(150, 214, 230, 255));
                        CharSequence room = TextUtils.ellipsize(entry.room, text,
                                Math.max(24, w - pad * 2 - 30 * d), TextUtils.TruncateAt.END);
                        canvas.drawText(room.toString(), row.left + 21 * d, row.top + 51 * d, text);
                    }
                }

                if (now || next) {
                    String label = now ? "进行中" : "下一节";
                    text.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
                    text.setTextSize(8.5f * d);
                    float lw = text.measureText(label);
                    float lx = w - pad - lw - 12 * d;
                    RectF chip = new RectF(lx - 6 * d, cy - 8 * d, w - pad + 1 * d, cy + 9 * d);
                    paint.setColor(now ? Color.argb(52, 120, 226, 214) : Color.argb(36, 146, 186, 255));
                    canvas.drawRoundRect(chip, 7 * d, 7 * d, paint);
                    text.setColor(now ? Color.rgb(150, 240, 226) : Color.rgb(176, 206, 255));
                    canvas.drawText(label, lx, cy + 3.2f * d, text);
                }
            }
        }

        text.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        text.setTextSize(9 * d);
        text.setColor(Color.argb(125, 214, 230, 255));
        String footer = model.overflowCount() > 0
                ? "另有 " + model.overflowCount() + " 门 · 点卡片查看完整课表"
                : "点卡片查看完整课表";
        canvas.drawText(footer, pad, h - 9 * d, text);
        return bitmap;
    }

    private static int accent(int index) {
        int[] colors = {Color.rgb(122, 228, 214), Color.rgb(148, 188, 255),
                Color.rgb(255, 200, 132), Color.rgb(208, 172, 255), Color.rgb(255, 166, 188),
                Color.rgb(166, 230, 152)};
        return colors[Math.floorMod(index, colors.length)];
    }
}
