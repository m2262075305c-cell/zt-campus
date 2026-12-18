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
 * 视觉规范对齐「LiquidGlass-Vue 液态玻璃组件库」(https://www.shenduzhiyou.com/)：
 * 深色底（#111112）、深色半透明玻璃卡、白色高光细边（约 45%）、20dp 圆角、
 * 极淡的彩色折射光斑、近白主文字与 60% 白副文字。RemoteViews 不能实时采样壁纸，
 * 这里用多层 Canvas 渐变复刻同样的质感，文字仍由位图绘制但保持高对比与清晰。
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

        float radius = 20 * d;
        RectF card = new RectF(2 * d, 2 * d, w - 2 * d, h - 2 * d);
        Path clip = new Path();
        clip.addRoundRect(card, radius, radius, Path.Direction.CW);

        canvas.save();
        canvas.clipPath(clip);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        // 深色玻璃底：接近组件库 #262A30 / 64% 的观感，但提高不透明度保证桌面可读。
        paint.setShader(new LinearGradient(card.left, card.top, card.right, card.bottom,
                new int[]{Color.argb(232, 40, 44, 52), Color.argb(222, 26, 29, 35),
                        Color.argb(238, 17, 19, 23)},
                new float[]{0f, .55f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(card, paint);
        paint.setShader(null);

        // 两处极淡的折射光斑（青 / 靛），对应组件库的流动玻璃高光。
        paint.setShader(new RadialGradient(w * .86f, h * .10f, Math.max(w, h) * .55f,
                new int[]{Color.argb(58, 96, 214, 224), Color.TRANSPARENT},
                new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(card, paint);
        paint.setShader(new RadialGradient(w * .08f, h * .96f, Math.max(w, h) * .58f,
                new int[]{Color.argb(46, 124, 140, 255), Color.TRANSPARENT},
                new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(card, paint);
        paint.setShader(null);

        // 顶部镜面高光
        paint.setShader(new LinearGradient(0, card.top, 0, card.top + (card.height() * .42f),
                new int[]{Color.argb(60, 255, 255, 255), Color.argb(0, 255, 255, 255)},
                new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(card.left, card.top, card.right, card.top + card.height() * .42f, paint);
        paint.setShader(null);
        canvas.restore();

        // 玻璃细边：白色约 42%，与组件库 border-white/32~45% 对齐。
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, 1.1f * d));
        paint.setColor(Color.argb(112, 255, 255, 255));
        canvas.drawRoundRect(card, radius, radius, paint);
        paint.setStyle(Paint.Style.FILL);

        float pad = 18 * d;
        TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        text.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        text.setTextSize(12 * d);
        text.setColor(Color.argb(200, 236, 244, 255));
        canvas.drawText("昭院通  ·  今日课表", pad, 28 * d, text);
        text.setTextAlign(Paint.Align.RIGHT);
        text.setTextSize(11 * d);
        text.setColor(Color.argb(170, 232, 242, 255));
        // 右上角留给系统的「刷新」按钮（约 48dp），日期左移避免与它重叠。
        canvas.drawText(dateLabel, w - pad - 44 * d, 28 * d, text);
        text.setTextAlign(Paint.Align.LEFT);

        text.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        text.setTextSize(22 * d);
        text.setColor(Color.rgb(244, 248, 255));
        String headline = model.entries.isEmpty() ? "今日课表" : "今天 " + model.totalToday + " 门课";
        canvas.drawText(headline, pad, 60 * d, text);
        text.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        text.setTextSize(11 * d);
        text.setColor(Color.argb(150, 224, 238, 255));
        String week = model.weekKnown ? "第 " + model.week + " 周" : "周次未同步";
        canvas.drawText(week, pad, 80 * d, text);

        if (model.entries.isEmpty()) {
            text.setTextSize(15 * d);
            text.setColor(Color.argb(220, 240, 247, 255));
            String[] lines = model.emptyMessage.split("\n");
            float y = Math.max(120 * d, h * .52f);
            for (String line : lines) {
                canvas.drawText(line, pad, y, text);
                y += 25 * d;
            }
        } else {
            int count = model.entries.size();
            float top = 94 * d;
            float bottom = 24 * d;
            float rowH = Math.max(38 * d, Math.min(68 * d, (h - top - bottom) / Math.max(1, count)));
            for (int i = 0; i < count; i++) {
                ScheduleWidgetModel.Entry entry = model.entries.get(i);
                float y = top + i * rowH;
                RectF row = new RectF(pad - 8 * d, y - 3 * d, w - pad + 8 * d, y + rowH - 7 * d);
                // 行底：白色 6% 的玻璃薄层
                paint.setColor(Color.argb(15, 255, 255, 255));
                canvas.drawRoundRect(row, 12 * d, 12 * d, paint);
                // 课程强调色细条
                paint.setColor(accent(entry.colorIndex));
                canvas.drawRoundRect(new RectF(row.left + 8 * d, row.top + 8 * d,
                        row.left + 11 * d, row.bottom - 8 * d), 2 * d, 2 * d, paint);

                text.setTextSize(10 * d);
                text.setColor(Color.argb(165, 224, 238, 255));
                String timing = entry.period + (entry.time.isEmpty() ? "" : "  " + entry.time);
                canvas.drawText(timing, pad + 16 * d, y + 15 * d, text);

                text.setTextSize(15 * d);
                text.setColor(Color.rgb(248, 251, 255));
                text.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                CharSequence name = TextUtils.ellipsize(entry.name, text,
                        Math.max(30, w - pad * 2 - 34 * d), TextUtils.TruncateAt.END);
                canvas.drawText(name.toString(), pad + 16 * d, y + 36 * d, text);

                if (!entry.room.isEmpty() && rowH >= 54 * d) {
                    text.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
                    text.setTextSize(10 * d);
                    text.setColor(Color.argb(150, 216, 232, 255));
                    CharSequence room = TextUtils.ellipsize(entry.room, text,
                            Math.max(30, w - pad * 2 - 34 * d), TextUtils.TruncateAt.END);
                    canvas.drawText(room.toString(), pad + 16 * d, y + 52 * d, text);
                }
            }
        }

        text.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        text.setTextSize(10 * d);
        text.setColor(Color.argb(135, 216, 232, 255));
        String footer = model.overflowCount() > 0
                ? "另有 " + model.overflowCount() + " 门 · 点卡片查看完整课表"
                : "点卡片查看完整课表";
        canvas.drawText(footer, pad, h - 11 * d, text);
        return bitmap;
    }

    /** 与组件库玻璃下的彩色折射一致：低饱和、偏亮，保证压在深色玻璃上仍清晰。 */
    private static int accent(int index) {
        int[] colors = {Color.rgb(120, 226, 214), Color.rgb(146, 186, 255),
                Color.rgb(255, 198, 128), Color.rgb(206, 170, 255), Color.rgb(255, 164, 186),
                Color.rgb(164, 228, 150)};
        return colors[Math.floorMod(index, colors.length)];
    }
}
