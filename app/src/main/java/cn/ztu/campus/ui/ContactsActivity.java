package cn.ztu.campus.ui;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import cn.ztu.campus.data.Models;
import cn.ztu.campus.data.Repository;
import cn.ztu.campus.net.ApiConfig;

/** 班级通讯录：数据来自 /api/addressbook/getClassAddressbook（本校实测可用）。 */
public class ContactsActivity extends Activity {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());

    /** 不能在字段初始化时 new：此时 Activity 尚未 attach，applicationContext 仍为 null。 */
    private Repository repository;
    private LinearLayout list;
    private TextView meta;
    private TextView source;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        repository = new Repository(getApplicationContext());
        Ui.init(this);

        LinearLayout root = Ui.linear(this, true);
        root.setBackground(Ui.pageBackground());
        ScrollView scroll = new ScrollView(this);
        LinearLayout body = Ui.linear(this, true);
        int pad = Ui.pagePadding(this);
        body.setPadding(pad, Ui.dp(this, 14), pad, Ui.dp(this, 24));
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(root);

        body.addView(Ui.topBar(this, "班级通讯录", this::finish));
        meta = Ui.caption(this, "尚未同步");
        meta.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 8));
        body.addView(meta);

        TextView refresh = Ui.button(this, "同步通讯录");
        refresh.setOnClickListener(v -> refresh(true));
        body.addView(refresh);

        source = Ui.caption(this, "");
        source.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
        body.addView(source);

        list = Ui.linear(this, true);
        body.addView(list);

        render(repository.getContacts());
        refresh(false);
    }

    private void refresh(boolean forceNetwork) {
        // 是否需要登录由 Repository 判断（它会先尝试用班名反查班级 ID），
        // 这里不再一刀切拦住，避免「已登录但没 bjid」时整个页面对不上。
        if (!forceNetwork && !repository.getContacts().isEmpty()) return;
        meta.setText("正在同步…");
        worker.execute(() -> {
            final String result = repository.syncContacts();
            final List<Models.Contact> contacts = repository.getContacts();
            final String stamp = repository.contactsMeta();
            ui.post(() -> {
                meta.setText(stamp + " · " + result);
                render(contacts);
            });
        });
    }

    private void render(List<Models.Contact> contacts) {
        list.removeAllViews();
        if (contacts.isEmpty()) {
            LinearLayout card = Ui.card(this);
            card.addView(Ui.bold(this, "还没有通讯录数据", 15, Ui.TEXT));
            card.addView(Ui.caption(this, "登录后点「同步通讯录」即可拉取本班名单。"));
            list.addView(card);
            return;
        }
        for (Models.Contact contact : contacts) {
            LinearLayout card = Ui.card(this);
            LinearLayout row = Ui.linear(this, false);
            row.setGravity(android.view.Gravity.CENTER_VERTICAL);

            LinearLayout info = Ui.linear(this, true);
            info.addView(Ui.bold(this, TextUtils.isEmpty(contact.name) ? "（未命名）" : contact.name, 15, Ui.TEXT));
            String sub = join(contact.userId, contact.department);
            if (!TextUtils.isEmpty(sub)) info.addView(Ui.caption(this, sub));
            if (!TextUtils.isEmpty(contact.phone)) info.addView(Ui.caption(this, contact.phone));
            row.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

            if (!TextUtils.isEmpty(contact.phone)) {
                TextView call = Ui.outlineButton(this, "拨打");
                call.setOnClickListener(v -> dial(contact.phone));
                row.addView(call);
            }
            card.addView(row);
            list.addView(card);
        }
    }

    private void dial(String phone) {
        try {
            startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + phone)));
        } catch (Exception exc) {
            Toast.makeText(this, "无法打开拨号：" + exc.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private static String join(String a, String b) {
        if (TextUtils.isEmpty(a)) return b == null ? "" : b;
        if (TextUtils.isEmpty(b)) return a;
        return a + " · " + b;
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        worker.shutdownNow();
    }
}
