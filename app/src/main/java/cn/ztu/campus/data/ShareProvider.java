package cn.ztu.campus.data;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;

/**
 * 极简文件 Provider：把 cache 下受控子目录里的文件通过 content:// 暴露出去。
 *
 * 两个用途：
 *   cache/share   —— 分享课表 .ics / 长图（1.4.x）
 *   cache/update  —— 应用内更新下载的 APK，交给系统安装器（1.9.14）
 *
 * 不引入 AndroidX 的 FileProvider，只实现这两个场景真正用到的 openFile / query。
 * 只允许访问白名单子目录，且拒绝任何带路径分隔符或 .. 的段，避免目录穿越。
 */
public class ShareProvider extends ContentProvider {
    private static final String SUFFIX = ".files";

    /** 文件所在的 cache 子目录；也兼作 content:// 的第一段路径。 */
    private static final String DIR_SHARE = "share";
    private static final String DIR_UPDATE = "update";
    private static final String[] DIRS = {DIR_SHARE, DIR_UPDATE};

    /** 把本地文件转成可访问的 content:// URI（自动识别它属于哪个子目录）。 */
    public static Uri uriFor(Context context, File file) {
        String dir = DIR_SHARE;
        File parent = file.getParentFile();
        if (parent != null && DIR_UPDATE.equals(parent.getName())) dir = DIR_UPDATE;
        return new Uri.Builder()
                .scheme("content")
                .authority(context.getPackageName() + SUFFIX)
                .appendPath(dir)
                .appendPath(file.getName())
                .build();
    }

    private File resolve(Uri uri) {
        Context context = getContext();
        if (context == null) return null;
        java.util.List<String> segs = uri.getPathSegments();
        if (segs.size() != 2) return null;
        String dir = segs.get(0);
        String name = segs.get(1);
        boolean dirOk = false;
        for (String allowed : DIRS) {
            if (allowed.equals(dir)) { dirOk = true; break; }
        }
        if (!dirOk) return null;
        if (name.contains("/") || name.contains("..") || name.isEmpty()) return null;
        File file = new File(new File(context.getCacheDir(), dir), name);
        return file.exists() ? file : null;
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws java.io.FileNotFoundException {
        File file = resolve(uri);
        if (file == null) throw new java.io.FileNotFoundException(String.valueOf(uri));
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] args, String sort) {
        File file = resolve(uri);
        if (file == null) return null;
        String[] columns = projection != null ? projection
                : new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        MatrixCursor cursor = new MatrixCursor(columns, 1);
        Object[] row = new Object[columns.length];
        for (int i = 0; i < columns.length; i++) {
            if (OpenableColumns.SIZE.equals(columns[i])) row[i] = file.length();
            else row[i] = file.getName();
        }
        cursor.addRow(row);
        return cursor;
    }

    @Override
    public String getType(Uri uri) {
        String name = uri.getLastPathSegment();
        if (name == null) return "application/octet-stream";
        if (name.endsWith(".apk")) return "application/vnd.android.package-archive";
        if (name.endsWith(".ics")) return "text/calendar";
        if (name.endsWith(".png")) return "image/png";
        if (name.endsWith(".json")) return "application/json";
        return "application/octet-stream";
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] args) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] args) {
        return 0;
    }
}
