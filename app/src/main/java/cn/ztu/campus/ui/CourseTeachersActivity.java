package cn.ztu.campus.ui;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import cn.ztu.campus.data.Models;
import cn.ztu.campus.data.Repository;

/**
 * 任课教师（本学期）。
 *
 * <p>数据来自 {@code /api/addressbook/getInitData} 里 {@code type=myCourseTeachers} 那一组，
 * 字段：userName 姓名 / phone 手机号 / course 任教课程 / sex 性别 / userId 工号。</p>
 *
 * <p><b>范围</b>：只有本学期在上的课的老师（实测 15 位）。
 * 学校接口<b>没有</b>全校教师通讯录——校园黄页（yellowPage）是空壳，
 * 多个候选端点（getTeacherAddressbook / getAllTeacher / getYellowPage 等）实测均返回 null。
 * 页面顶部把这句话写出来，不暗示能拿到更多。</p>
 */
public class CourseTeachersActivity extends Activity {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    /** 不能在这里 new：字段初始化早于 attach，getApplicationContext() 会是 null。 */
    private Repository repository;

    private LinearLayout list;
    private TextView meta;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.init(this);
        repository = new Repository(this);

        LinearLayout root = Ui.linear(this, true);
        root.setBackground(Ui.pageBackground());
        ScrollView scroll = new ScrollView(this);
        LinearLayout body = Ui.linear(this, true);
        int pad = Ui.pagePadding(this);
        body.setPadding(pad, Ui.dp(this, 14), pad, Ui.dp(this, 24));
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(root);

        body.addView(Ui.topBar(this, "任课教师", this::finish));
        TextView hint = Ui.caption(this, "本学期在上的课的老师。学校接口不提供全校教师通讯录。");
        hint.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 8));
        body.addView(hint);

        meta = Ui.caption(this, "尚未同步");
        meta.setPadding(0, 0, 0, Ui.dp(this, 8));
        body.addView(meta);

        TextView refresh = Ui.button(this, "同步任课教师");
        refresh.setOnClickListener(v -> refresh(true));
        body.addView(refresh);

        list = Ui.linear(this, true);
        list.setPadding(0, Ui.dp(this, 12), 0, 0);
        body.addView(list);

        render(repository.getCourseTeachers());
        refresh(false);
    }

    private void refresh(boolean force) {
        if (!force && !repository.getCourseTeachers().isEmpty()) return;
        meta.setText("正在同步…");
        worker.execute(() -> {
            final String result = repository.syncCourseTeachers();
            final List<Models.CourseTeacher> teachers = repository.getCourseTeachers();
            final String stamp = repository.courseTeachersMeta();
            ui.post(() -> {
                meta.setText(stamp + " · " + result);
                render(teachers);
            });
        });
    }

    /** 按课程分组展示（一门课可能有多位老师，如形势与政策）。 */
    private void render(List<Models.CourseTeacher> teachers) {
        list.removeAllViews();
        if (teachers.isEmpty()) {
            LinearLayout card = Ui.card(this);
            card.addView(Ui.bold(this, "还没有任课教师数据", 15, Ui.TEXT));
            card.addView(Ui.caption(this, "登录移动平台后点「同步任课教师」即可拉取本学期课表里的老师。"));
            list.addView(card);
            return;
        }

        Map<String, List<Models.CourseTeacher>> byCourse = new LinkedHashMap<>();
        for (Models.CourseTeacher t : teachers) {
            String key = t.displayCourse();
            if (key.isEmpty()) key = "（未标注课程）";
            List<Models.CourseTeacher> bucket = byCourse.get(key);
            if (bucket == null) {
                bucket = new ArrayList<>();
                byCourse.put(key, bucket);
            }
            bucket.add(t);
        }

        for (Map.Entry<String, List<Models.CourseTeacher>> e : byCourse.entrySet()) {
            TextView section = Ui.section(this, e.getKey());
            section.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 6));
            list.addView(section);
            for (Models.CourseTeacher t : e.getValue()) {
                list.addView(row(t));
            }
        }
    }

    private View row(Models.CourseTeacher t) {
        LinearLayout card = Ui.card(this);
        LinearLayout line = Ui.linear(this, false);
        line.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout info = Ui.linear(this, true);
        info.addView(Ui.bold(this, t.displayName(), 15, Ui.TEXT));
        StringBuilder sub = new StringBuilder();
        if (!TextUtils.isEmpty(t.userId)) sub.append("工号 ").append(t.userId);
        if (!TextUtils.isEmpty(t.sex)) {
            if (sub.length() > 0) sub.append(" · ");
            sub.append(t.sex);
        }
        if (sub.length() > 0) info.addView(Ui.caption(this, sub.toString()));
        if (!TextUtils.isEmpty(t.phone)) info.addView(Ui.caption(this, t.phone));
        line.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        if (!TextUtils.isEmpty(t.phone)) {
            TextView call = Ui.outlineButton(this, "拨打");
            call.setOnClickListener(v -> dial(t.phone));
            line.addView(call);
        }

        card.addView(line);
        return card;
    }

    private void dial(String phone) {
        try {
            startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + phone)));
        } catch (Exception exc) {
            Toast.makeText(this, "无法打开拨号：" + exc.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        worker.shutdownNow();
    }
}
