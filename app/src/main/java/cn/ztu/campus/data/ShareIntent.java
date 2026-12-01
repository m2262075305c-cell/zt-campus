package cn.ztu.campus.data;

import android.content.ClipData;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import java.io.File;

/**
 * 分享 Intent 的唯一组装处：EXTRA_STREAM + ClipData + FLAG_GRANT_READ_URI_PERMISSION。
 *
 * 为什么必须三样都给：URI 读权限是按 Intent 的 data/ClipData 授的，不是按 EXTRA_STREAM；
 * 只写 extra 时，framework 只有在 ChooserActivity 才会补 ClipData（Intent.migrateExtraStreamToClipData），
 * 目标 App 若读 ClipData 就落空。显式 setClipData 才是可靠路径（同 androidx FileProvider 的授权模型）。
 *
 * 抽成一个类的第二个原因：调试自检要验证「真的投递给第三方 App」，必须走和生产完全相同的组装代码。
 */
public final class ShareIntent {
    private ShareIntent() {}

    /** 带文件的分享 Intent（日历 / 长图 / JSON 都走这里）。 */
    public static Intent forFile(Context context, File file, String mimeType, String subject) {
        Uri uri = ShareProvider.uriFor(context, file);
        Intent share = new Intent(Intent.ACTION_SEND);
        share.setType(mimeType);
        share.putExtra(Intent.EXTRA_STREAM, uri);
        share.putExtra(Intent.EXTRA_SUBJECT, subject);
        // getContentResolver 需要 Context；用 application context 即可，不必是 Activity。
        ContentResolver resolver = context.getContentResolver();
        share.setClipData(ClipData.newUri(resolver, file.getName(), uri));
        share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        return share;
    }
}