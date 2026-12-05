package cn.ztu.campus.ui;

import android.app.Activity;
import android.widget.ScrollView;
import android.widget.TextView;

/** 登录页与「我的」共用的离线协议阅读器。 */
public final class AgreementDialog {
    private static final String PRIVACY_ASSET = "agreement/privacy-policy.txt";
    private static final String USER_ASSET = "agreement/user-agreement.txt";

    private AgreementDialog() { }

    public static void showPrivacy(Activity activity) {
        show(activity, "隐私政策", PRIVACY_ASSET);
    }

    public static void showUserAgreement(Activity activity) {
        show(activity, "用户使用协议", USER_ASSET);
    }

    private static void show(Activity activity, String title, String asset) {
        TextView text = Ui.text(activity, readAsset(activity, asset), 14, Ui.TEXT);
        text.setTextIsSelectable(true);
        int padding = Ui.dp(activity, 20);
        text.setPadding(padding, 0, padding, padding);
        text.setLineSpacing(0, 1.15f);

        ScrollView scroll = new ScrollView(activity);
        scroll.addView(text);
        new android.app.AlertDialog.Builder(activity)
                .setTitle(title)
                .setView(scroll)
                .setPositiveButton("我知道了", null)
                .show();
    }

    /** 协议随 APK 离线分发，查看正文不需要联网。 */
    private static String readAsset(Activity activity, String name) {
        try {
            java.io.InputStream in = activity.getAssets().open(name);
            try {
                java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                byte[] buffer = new byte[4096];
                int count;
                while ((count = in.read(buffer)) > 0) out.write(buffer, 0, count);
                return out.toString("UTF-8");
            } finally {
                in.close();
            }
        } catch (Exception error) {
            return "协议正文加载失败，请稍后重试。";
        }
    }
}
