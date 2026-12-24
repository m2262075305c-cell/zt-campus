package cn.ztu.campus.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import cn.ztu.campus.data.GradeTrendPolicy;

/** 无图表依赖的 GPA 折线图；所有颜色在绘制时读取，随八套主题即时切换。 */
public final class GradeTrendView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final List<GradeTrendPolicy.Point> points = new ArrayList<>();
    private String selectedSemester = "";

    public GradeTrendView(Context context) {
        super(context);
        setMinimumHeight(Ui.dp(context, 210));
    }

    public void setData(List<GradeTrendPolicy.Point> data, String selected) {
        points.clear();
        if (data != null) points.addAll(data);
        selectedSemester = selected == null ? "" : selected;
        StringBuilder description = new StringBuilder("GPA 趋势，");
        for (int i = 0; i < points.size(); i++) {
            GradeTrendPolicy.Point point = points.get(i);
            if (i > 0) description.append("，");
            description.append(point.shortLabel.replace('\n', ' '))
                    .append(String.format(Locale.CHINA, " %.2f", point.gpa));
            if (point.semester.equals(selectedSemester)) description.append("，当前查看");
        }
        setContentDescription(description.toString());
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (points.size() < 2) return;
        float density = getResources().getDisplayMetrics().density;
        float scaledDensity = getResources().getDisplayMetrics().scaledDensity;
        float left = 34 * density;
        float right = getWidth() - 14 * density;
        float top = 28 * density;
        float bottom = getHeight() - 45 * density;
        if (right <= left || bottom <= top) return;

        double maxGpa = 4.0;
        for (GradeTrendPolicy.Point point : points) maxGpa = Math.max(maxGpa, point.gpa);
        maxGpa = Math.ceil(maxGpa);

        paint.setStrokeWidth(density);
        paint.setTextSize(10 * scaledDensity);
        for (int i = 0; i < 3; i++) {
            float fraction = i / 2f;
            float y = top + (bottom - top) * fraction;
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(Ui.BORDER);
            canvas.drawLine(left, y, right, y, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Ui.MUTED);
            paint.setTextAlign(Paint.Align.RIGHT);
            String tick = String.format(Locale.CHINA, "%.1f", maxGpa * (1 - fraction));
            canvas.drawText(tick, left - 6 * density, y + 3 * density, paint);
        }

        float[] xs = new float[points.size()];
        float[] ys = new float[points.size()];
        path.rewind();
        for (int i = 0; i < points.size(); i++) {
            GradeTrendPolicy.Point point = points.get(i);
            xs[i] = left + (right - left) * i / (points.size() - 1f);
            ys[i] = (float) (bottom - (point.gpa / maxGpa) * (bottom - top));
            if (i == 0) path.moveTo(xs[i], ys[i]);
            else path.lineTo(xs[i], ys[i]);
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2.5f * density);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setColor(Ui.PRIMARY);
        canvas.drawPath(path, paint);

        for (int i = 0; i < points.size(); i++) {
            GradeTrendPolicy.Point point = points.get(i);
            boolean selected = point.semester.equals(selectedSemester);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(selected ? Ui.ACCENT : Ui.PRIMARY);
            canvas.drawCircle(xs[i], ys[i], (selected ? 6 : 4.5f) * density, paint);
            paint.setColor(Ui.SURFACE);
            canvas.drawCircle(xs[i], ys[i], 2 * density, paint);

            paint.setColor(selected ? Ui.ACCENT : Ui.TEXT);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setFakeBoldText(selected);
            paint.setTextSize(11 * scaledDensity);
            canvas.drawText(String.format(Locale.CHINA, "%.2f", point.gpa),
                    xs[i], Math.max(12 * density, ys[i] - 10 * density), paint);
            paint.setFakeBoldText(false);
            paint.setColor(selected ? Ui.TEXT : Ui.MUTED);
            paint.setTextSize(10 * scaledDensity);
            String[] labels = point.shortLabel.split("\n");
            for (int line = 0; line < labels.length; line++) {
                canvas.drawText(labels[line], xs[i], bottom + (17 + line * 13) * density, paint);
            }
        }
    }
}
