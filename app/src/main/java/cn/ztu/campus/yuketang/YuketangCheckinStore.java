package cn.ztu.campus.yuketang;

import android.content.Context;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.List;

import cn.ztu.campus.data.LocalStore;

/**
 * 自动签到相关的本地状态。
 *
 * <p>存三样东西：
 * <ul>
 *   <li>总开关（用户手动开）</li>
 *   <li>已成功签到的 lessonId 列表（防重复签到）</li>
 *   <li>同一节课的失败计数（避免对失效课堂无限重试）</li>
 * </ul>
 *
 * <p>全部走 {@link LocalStore}，因此天然按账号隔离——换人登录看不到别人的签到记录。
 */
public final class YuketangCheckinStore {

    private static final String KEY_ENABLED = "ykt_auto_checkin_enabled";
    private static final String KEY_SIGNED = "ykt_signed_lessons";
    private static final String KEY_FAIL_COUNT = "ykt_checkin_fail_";
    /** 同一节课最多试 3 次；再多就是课堂本身有问题，重试没意义。 */
    public static final int MAX_FAILURES = 3;

    private final LocalStore store;

    public YuketangCheckinStore(Context context) {
        this.store = new LocalStore(context);
    }

    public boolean isEnabled() {
        return store.getBool(KEY_ENABLED, false);
    }

    public void setEnabled(boolean enabled) {
        store.putBool(KEY_ENABLED, enabled);
    }

    /** 已签到的 lessonId，最近的在末尾。 */
    public List<String> signedLessons() {
        List<String> result = new ArrayList<>();
        String raw = store.getString(KEY_SIGNED, "[]");
        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                String id = array.optString(i, "");
                if (!id.isEmpty()) result.add(id);
            }
        } catch (Exception ignored) {
            // 坏数据按空处理，不影响签到本身
        }
        return result;
    }

    public boolean isSigned(long lessonId) {
        return signedLessons().contains(String.valueOf(lessonId));
    }

    /** 记一次成功；超出上限时自动裁剪最旧的。 */
    public void markSigned(long lessonId) {
        List<String> updated = YuketangCheckinPolicy.pushRecord(
                signedLessons(), String.valueOf(lessonId));
        JSONArray array = new JSONArray();
        for (String id : updated) array.put(id);
        store.putString(KEY_SIGNED, array.toString());
        clearFailures(lessonId);
    }

    public int failures(long lessonId) {
        String raw = store.getString(KEY_FAIL_COUNT + lessonId, "0");
        try {
            return Integer.parseInt(raw.trim());
        } catch (Exception ignored) {
            return 0;
        }
    }

    public void recordFailure(long lessonId) {
        store.putString(KEY_FAIL_COUNT + lessonId, String.valueOf(failures(lessonId) + 1));
    }

    public void clearFailures(long lessonId) {
        store.putString(KEY_FAIL_COUNT + lessonId, "0");
    }

    /** 退出登录时清空，避免把上一账号的记录带到下一账号。 */
    public void clear() {
        store.putString(KEY_SIGNED, "[]");
        store.putBool(KEY_ENABLED, false);
    }
}
