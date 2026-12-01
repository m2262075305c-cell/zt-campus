package cn.ztu.campus.ui;

import android.view.View;

/** 主页面契约：页面首次创建一次，onShow 负责刷新动态内容。 */
public interface Page {
    View view();
    void onShow();
}
