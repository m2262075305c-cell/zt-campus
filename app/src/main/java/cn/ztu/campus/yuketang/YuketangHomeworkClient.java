package cn.ztu.campus.yuketang;

import android.content.Context;

import java.util.ArrayList;
import java.util.List;

import cn.ztu.campus.data.LocalStore;
import cn.ztu.campus.reminder.HomeworkReminderHelper;

/**
 * 雨课堂作业拉取：课程列表 → 逐课学习日志 → 汇总作业（type 19）。
 *
 * <p>只读接口，不产生任何写操作。雨课堂会话独立于学校统一身份认证，
 * 必须先在 App 内登录过雨课堂（{@link YuketangSession#hasCookie()}），
 * 作业页内嵌登录（YuketangLoginHelper）与隐藏的雨课堂页共用同一份会话。
 */
public final class YuketangHomeworkClient {

    /** 本地缓存键（JSON，见 YuketangHomework.toJson/fromJson）。 */
    public static final String STORE_KEY = "ykt_homework_cache";
    /** 上次成功同步时刻。 */
    public static final String STORE_SYNC_AT = "ykt_homework_sync_at";
    /** 每门课最多翻几页日志（作业通常是近期活动，防失控）。 */
    private static final int MAX_PAGES = 3;
    /** 每页条数；注意雨课堂这个接口的 offset 参数实际是 pageSize。 */
    private static final int PAGE_SIZE = 50;

    public static final class Result {
        public boolean ok;
        /** 会话失效（code 50000），需要用户重新登录雨课堂。 */
        public boolean unauthenticated;
        public String message = "";
        public final List<YuketangHomework> items = new ArrayList<>();
        public int courses;
    }

    private YuketangHomeworkClient() {}

    /** 同步拉取全部课程的作业。必须在后台线程调用。 */
    public static Result fetch(Context context) {
        Result result = new Result();
        YuketangSession session = new YuketangSession(context);
        if (!session.hasCookie()) {
            result.unauthenticated = true;
            result.message = "请先登录雨课堂";
            return result;
        }
        YuketangHttp http = session.http();
        YuketangHttp.Response coursesResp = http.getWeb("/v2/api/web/courses/list?identity=2");
        if (isAuthError(coursesResp)) {
            result.unauthenticated = true;
            result.message = "雨课堂登录已失效，请重新登录";
            return result;
        }
        List<YuketangHomework.Course> courses = YuketangHomework.parseCourses(coursesResp.raw);
        if (courses.isEmpty()) {
            // 区分「真没课」与「接口失败」：业务码非 0 一律视为失败，不覆盖旧缓存。
            if (!coursesResp.isWebBusinessOk()) {
                result.message = coursesResp.message().isEmpty() ? "课程列表获取失败" : coursesResp.message();
                return result;
            }
            result.ok = true;
            persist(context, result, System.currentTimeMillis());
            return result;
        }
        result.courses = courses.size();
        long now = System.currentTimeMillis();
        for (YuketangHomework.Course course : courses) {
            for (int page = 0; page < MAX_PAGES; page++) {
                YuketangHttp.Response logs = http.getWeb("/v2/api/web/logs/learn/" + course.classroomId
                        + "?actype=-1&page=" + page + "&offset=" + PAGE_SIZE + "&sort=-1");
                if (isAuthError(logs)) {
                    result.unauthenticated = true;
                    result.message = "雨课堂登录已失效，请重新登录";
                    return result;
                }
                if (!logs.isWebBusinessOk()) break; // 单课失败跳过，不影响其它课
                result.items.addAll(YuketangHomework.parseLogs(logs.raw, course.classroomId, course.name));
                if (!YuketangHomework.hasMore(logs.raw)) break;
            }
        }
        result.ok = true;
        persist(context, result, now);
        return result;
    }

    /** 会话失效判定：业务码 50000（UNAUTHENTICATED）或 401/403。 */
    private static boolean isAuthError(YuketangHttp.Response response) {
        if (response.isUnauthenticated()) return true;
        if (response.status == 401 || response.status == 403) return true;
        if (response.json != null) {
            int code = response.json.optInt("code", 0);
            return code == 401 || code == 403;
        }
        return false;
    }

    /** 成功同步后落盘并重排作业提醒闹钟。 */
    private static void persist(Context context, Result result, long now) {
        List<YuketangHomework> sorted = YuketangHomework.dedupAndSort(result.items, now);
        result.items.clear();
        result.items.addAll(sorted);
        LocalStore store = new LocalStore(context);
        store.putString(STORE_KEY, YuketangHomework.toJson(sorted));
        store.putString(STORE_SYNC_AT, String.valueOf(now));
        HomeworkReminderHelper.rescheduleAll(context, sorted);
    }

    /** 读本地缓存（无网络时用）；没缓存过返回空列表。 */
    public static List<YuketangHomework> cached(Context context) {
        return YuketangHomework.fromJson(new LocalStore(context).getString(STORE_KEY, ""));
    }

    /** 上次成功同步时刻（毫秒）；没同步过返回 0。 */
    public static long lastSyncAt(Context context) {
        String raw = new LocalStore(context).getString(STORE_SYNC_AT, "0");
        try {
            return Long.parseLong(raw.trim());
        } catch (Exception ignored) {
            return 0L;
        }
    }
}
