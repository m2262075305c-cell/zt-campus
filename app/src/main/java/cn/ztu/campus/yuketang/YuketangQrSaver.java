package cn.ztu.campus.yuketang;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.IOException;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** 把已经下载的登录二维码原图写入系统相册，不依赖截屏或读取相册。 */
public final class YuketangQrSaver {
    private YuketangQrSaver() {
    }

    public static boolean needsStoragePermission() {
        return Build.VERSION.SDK_INT <= Build.VERSION_CODES.P;
    }

    public static Uri save(Context context, Bitmap bitmap) throws IOException {
        if (bitmap == null || bitmap.isRecycled()) throw new IOException("二维码图片不可用");
        ContentResolver resolver = context.getContentResolver();
        ContentValues values = new ContentValues();
        values.put(MediaStore.Images.Media.DISPLAY_NAME, fileName(System.currentTimeMillis()));
        values.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.put(MediaStore.Images.Media.RELATIVE_PATH,
                    Environment.DIRECTORY_PICTURES + "/昭院通");
            values.put(MediaStore.Images.Media.IS_PENDING, 1);
        }

        Uri collection = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                ? MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                : MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
        Uri item = resolver.insert(collection, values);
        if (item == null) throw new IOException("无法创建相册图片");
        boolean complete = false;
        try (OutputStream out = resolver.openOutputStream(item, "w")) {
            if (out == null) throw new IOException("无法写入相册图片");
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                throw new IOException("二维码图片编码失败");
            }
            out.flush();
            complete = true;
        } finally {
            if (!complete) resolver.delete(item, null, null);
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContentValues ready = new ContentValues();
            ready.put(MediaStore.Images.Media.IS_PENDING, 0);
            resolver.update(item, ready, null, null);
        }
        return item;
    }

    static String fileName(long millis) {
        String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
                .format(new Date(millis));
        return "YuketangLogin_" + stamp + ".png";
    }
}
