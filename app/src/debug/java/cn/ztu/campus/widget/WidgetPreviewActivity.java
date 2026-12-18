package cn.ztu.campus.widget;

import android.app.Activity;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;

import java.util.ArrayList;
import java.util.List;

import cn.ztu.campus.data.Models;

/** 仅 debug：用固定样例渲染桌面课表卡片，方便截图核对排版，绝不进 release。 */
public class WidgetPreviewActivity extends Activity {
    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Models.clearSectionTimes();
        Models.setSectionTime(1, "08:00", "08:45");
        Models.setSectionTime(2, "08:55", "09:40");
        Models.setSectionTime(3, "10:00", "10:45");
        Models.setSectionTime(4, "10:55", "11:40");
        Models.setSectionTime(5, "14:30", "15:15");
        Models.setSectionTime(6, "15:25", "16:10");

        List<Models.Course> list = new ArrayList<>();
        list.add(course("大学英语（三）", "韶华楼多媒体403", 5, 1, 2, 0));
        list.add(course("教育心理学", "韶华楼416", 5, 3, 4, 1));
        list.add(course("艺术鉴赏", "韶华楼多媒体203", 5, 5, 6, 2));

        ScheduleWidgetModel model = ScheduleWidgetModel.build(list, 16, true, 5, 6, 8 * 60 + 30);
        int w = getResources().getDisplayMetrics().widthPixels - dp(30);
        Bitmap bitmap = ScheduleGlassRenderer.render(this, w, dp(230), "12月18日 周五", model);

        ImageView view = new ImageView(this);
        view.setImageBitmap(bitmap);
        view.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout root = new LinearLayout(this);
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(0xFF0B1220);
        root.addView(view, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        setContentView(root);
    }

    private Models.Course course(String name, String room, int day, int start, int end, int color) {
        Models.Course c = new Models.Course("preview-" + start, name, "", room, day,
                Math.max(0, start - 1), 1, 20, color, true);
        c.startSection = start;
        c.endSection = end;
        return c;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
