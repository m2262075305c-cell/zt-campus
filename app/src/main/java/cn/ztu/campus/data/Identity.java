package cn.ztu.campus.data;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import org.json.JSONObject;

import cn.ztu.campus.net.ApiConfig;

/**
 * 学生身份：只认学校登录后返回的数据，本地不再编造姓名、班级、学院、学号。
 *
 * 两个真实来源（优先级从高到低）：
 * <ol>
 *   <li>教务系统个人课表返回的 xsxx（XM 姓名 / BJMC 班级 / ZYMC 专业 / XH 学号 / NJDM_ID 年级），
 *       由 {@code Repository.saveSchoolIdentity} 落盘到 remote_cache 的 schoolIdentity；</li>
 *   <li>学校移动平台 /open/auth/login 的 data（ApiConfig.userName / className / department / classId）。</li>
 * </ol>
 *
 * 未登录时全部字段为空串，页面必须显示「未登录」并引导去登录，不得回落到任何示例身份。
 */
public final class Identity {
    /** 教务身份落盘位置（与 Repository 共用同一个 prefs 文件）。 */
    static final String PREFS = "remote_cache";
    static final String KEY = "schoolIdentity";

    public static final String SOURCE_JWXT = JwxtLoginPolicy.SOURCE_JWXT;
    public static final String SOURCE_API = JwxtLoginPolicy.SOURCE_API;

    private Identity() {
    }

    /** 一次解析出的身份快照；字段取不到时为空串，绝不返回 null 或占位姓名。 */
    public static final class Profile {
        public final String name;
        public final String className;
        public final String department;
        public final String major;
        public final String studentId;
        public final String gradeYear;
        public final String source;

        Profile(String name, String className, String department, String major,
                String studentId, String gradeYear, String source) {
            this.name = safe(name);
            this.className = safe(className);
            this.department = safe(department);
            this.major = safe(major);
            this.studentId = safe(studentId);
            this.gradeYear = safe(gradeYear);
            this.source = safe(source);
        }

        /** 学校是否真的返回了姓名（这是唯一判定「已登录且拿到真实身份」的依据）。 */
        public boolean hasName() {
            return !name.isEmpty();
        }

        /** 姓名后四位打码的学号，用于界面展示。 */
        public String maskedStudentId() {
            if (studentId.length() <= 4) return studentId;
            return studentId.substring(0, studentId.length() - 4) + "****";
        }

        /** 副标题：真实登录显示来源，未登录显示引导。 */
        public String subtitle() {
            if (!hasName()) return "未登录 · 登录后可自动获取姓名、班级与学号";
            StringBuilder sb = new StringBuilder();
            String unit = !major.isEmpty() ? major : department;
            if (!unit.isEmpty()) sb.append(unit).append(" · ");
            sb.append("已登录（").append(source).append("）");
            return sb.toString();
        }
    }

    private static String safe(String value) {
        return value == null ? "" : value.trim();
    }

    /** 解析当前身份：教务 > 移动平台 > 空（未登录）。 */
    public static Profile of(Context context) {
        Context app = context.getApplicationContext();
        Profile saved = readSaved(app);
        if (saved.hasName()) return saved;

        ApiConfig config = new ApiConfig(app);
        String name = safe(config.userName);
        if (config.hasSession() && !name.isEmpty()) {
            String major = safe(config.department);
            return new Profile(name, safe(config.className), major, major, "", "", SOURCE_API);
        }
        return new Profile("", "", "", "", "", "", "");
    }

    private static Profile readSaved(Context app) {
        try {
            SharedPreferences prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            String raw = prefs.getString(KEY, "");
            if (TextUtils.isEmpty(raw)) return new Profile("", "", "", "", "", "", "");
            JSONObject o = new JSONObject(raw);
            return new Profile(o.optString("name"), o.optString("className"), o.optString("department"),
                    o.optString("major"), o.optString("studentId"), o.optString("gradeYear"),
                    o.optString("source"));
        } catch (Exception ignored) {
            return new Profile("", "", "", "", "", "", "");
        }
    }

    /** 是否已经拿到学校返回的真实身份（不是本机填写，也不是默认值）。 */
    public static boolean isReal(Context context) {
        return of(context).hasName();
    }

    /**
     * 身份是否来自教务系统（而不是移动平台）。
     *
     * <p>成绩与考试只可能来自教务，所以「教务是否登录过」必须按来源判定；
     * 只判 {@link #isReal} 会把移动平台登录误认成教务已登录，页面就会挂出
     * 「教务已登录/上次登录已过期」这类与事实不符的说明。</p>
     */
    public static boolean isFromJwxt(Context context) {
        Profile profile = of(context);
        return profile.hasName() && JwxtLoginPolicy.fromJwxt(profile.source);
    }

    public static String name(Context context) {
        return of(context).name;
    }

    public static String className(Context context) {
        return of(context).className;
    }

    public static String department(Context context) {
        return of(context).department;
    }

    public static String studentId(Context context) {
        return of(context).studentId;
    }

    /** 头像首字：没有真实姓名时不冒用任何字，显示「我」。 */
    public static String initial(Context context) {
        String name = name(context);
        return TextUtils.isEmpty(name) ? "我" : name.substring(0, 1);
    }

    /** 问候语用的名字：已登录用真名，未登录用本机昵称，再没有就用「同学」。 */
    public static String greetingName(Context context) {
        String name = name(context);
        if (!TextUtils.isEmpty(name)) return name;
        String nickname = new LocalStore(context).getString("profile_name", "");
        return TextUtils.isEmpty(nickname) ? "同学" : nickname;
    }

    /** 身份 subtitle：真实登录 vs 未登录。 */
    public static String sourceLabel(Context context) {
        return of(context).subtitle();
    }

    /** 清空已落盘的教务身份（退出登录、切换到另一个账号时必须调用）。 */
    public static void clear(Context context) {
        context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().remove(KEY).apply();
    }
}
