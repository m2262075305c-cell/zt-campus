package cn.ztu.campus.widget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.View;
import android.widget.RemoteViews;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

import cn.ztu.campus.MainActivity;
import cn.ztu.campus.R;
import cn.ztu.campus.data.Models;
import cn.ztu.campus.data.Repository;

/** 今日课表桌面小组件：只读 App 已同步的真实课表，点击卡片进入完整周课表。 */
public class ScheduleWidgetProvider extends AppWidgetProvider {
    public static final String ACTION_REFRESH = "cn.ztu.campus.widget.REFRESH_SCHEDULE";
    public static final String ACTION_DATA_CHANGED = "cn.ztu.campus.widget.SCHEDULE_DATA_CHANGED";

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        updateAll(context);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager,
                                          int id, Bundle options) {
        render(context, manager, id, options);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        if (intent != null && (ACTION_REFRESH.equals(intent.getAction())
                || ACTION_DATA_CHANGED.equals(intent.getAction())
                || Intent.ACTION_DATE_CHANGED.equals(intent.getAction())
                || Intent.ACTION_TIME_CHANGED.equals(intent.getAction())
                || Intent.ACTION_TIMEZONE_CHANGED.equals(intent.getAction()))) {
            updateAll(context);
        }
    }

    /** 数据保存、课表修改、同步结束及跨日后调用；没有添加组件时是零开销返回。 */
    public static void updateAll(Context context) {
        try {
            AppWidgetManager manager = AppWidgetManager.getInstance(context);
            ComponentName provider = new ComponentName(context, ScheduleWidgetProvider.class);
            int[] ids = manager.getAppWidgetIds(provider);
            if (ids == null) return;
            for (int id : ids) render(context, manager, id, manager.getAppWidgetOptions(id));
        } catch (Throwable ignored) {
            // 小组件渲染失败绝不影响主应用。
        }
    }

    private static void render(Context context, AppWidgetManager manager, int id, Bundle options) {
        float density = context.getResources().getDisplayMetrics().density;
        int widthDp = options == null ? 320 : options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 320);
        int heightDp = options == null ? 220 : options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 220);
        int width = (int) (Math.max(250, widthDp) * density);
        int height = (int) (Math.max(180, heightDp) * density);

        Repository repository = new Repository(context);
        List<Models.Course> courses = repository.readCoursesFor(repository.teachingSemester());
        Calendar now = Calendar.getInstance();
        int day = now.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY ? 7 : now.get(Calendar.DAY_OF_WEEK) - 1;
        int rows = heightDp >= 300 ? 5 : heightDp >= 235 ? 4 : 3;
        ScheduleWidgetModel model = ScheduleWidgetModel.build(courses,
                repository.currentWeekOrZero(), repository.weekKnown(), day, rows);
        String date = new SimpleDateFormat("M月d日 E", Locale.CHINA).format(now.getTime());
        Bitmap bitmap = ScheduleGlassRenderer.render(context, width, height, date, model);

        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_schedule);
        views.setImageViewBitmap(R.id.widget_glass, bitmap);
        views.setContentDescription(R.id.widget_glass, model.accessibilityText());
        views.setViewVisibility(R.id.widget_empty_accessibility, model.entries.isEmpty() ? View.VISIBLE : View.GONE);

        Intent open = new Intent(context, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra("open_tab", 1);
        views.setOnClickPendingIntent(R.id.widget_glass, PendingIntent.getActivity(context, id,
                open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        Intent refresh = new Intent(context, ScheduleWidgetProvider.class).setAction(ACTION_REFRESH);
        views.setOnClickPendingIntent(R.id.widget_refresh, PendingIntent.getBroadcast(context, id,
                refresh, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        manager.updateAppWidget(id, views);
    }
}
