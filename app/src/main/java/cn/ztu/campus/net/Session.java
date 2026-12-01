package cn.ztu.campus.net;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Locale;

/**
 * 会话解析：登录成功后从 data 里自动找出 sessionKey / userId / userType。
 * 学校不同版本字段名不一致，这里做大小写与常见别名的宽松匹配。
 */
public final class Session {
    public String userId;
    public String userType;
    public String sessionKey;
    public String schoolId;
    /** 班级 ID（登录返回的 bjid），通讯录按班级查询要用。 */
    public String classId;
    public String userName;
    public String className;
    /** 院系（登录返回 department）。 */
    public String department;

    private Session() { }

    public static Session fromLoginData(String data) {
        if (data == null || data.trim().isEmpty()) return null;
        Object root;
        try {
            String text = data.trim();
            root = text.startsWith("[") ? new JSONArray(text) : new JSONObject(text);
        } catch (Exception ignored) {
            return null;
        }
        Session session = new Session();
        walk(root, session);
        if (isEmpty(session.sessionKey)) return null;
        return session;
    }

    private static void walk(Object node, Session session) {
        if (node instanceof JSONObject) {
            JSONObject obj = (JSONObject) node;
            java.util.Iterator<String> it = obj.keys();
            while (it.hasNext()) {
                String key = it.next();
                String lower = key.toLowerCase(Locale.ROOT);
                String value = obj.optString(key, "");
                if (!isEmpty(value)) {
                    if (session.sessionKey == null && (lower.equals("sessionkey") || lower.equals("session_key"))) {
                        session.sessionKey = value;
                    } else if (session.userId == null && (lower.equals("userid") || lower.equals("user_id") || lower.equals("zh"))) {
                        session.userId = value;
                    } else if (session.userType == null && (lower.equals("usertype") || lower.equals("user_type"))) {
                        session.userType = value;
                    } else if (session.schoolId == null && (lower.equals("xxdm") || lower.equals("schoolid"))) {
                        session.schoolId = value;
                    } else if (session.classId == null && lower.equals("bjid")) {
                        session.classId = value;
                    } else if (session.userName == null && lower.equals("username")) {
                        session.userName = value;
                    } else if (session.className == null && lower.equals("classname")) {
                        session.className = value;
                    } else if (session.department == null && (lower.equals("department") || lower.equals("bmmc"))) {
                        session.department = value;
                    }
                }
                Object child = obj.opt(key);
                if (child instanceof JSONObject || child instanceof JSONArray) walk(child, session);
            }
        } else if (node instanceof JSONArray) {
            JSONArray arr = (JSONArray) node;
            for (int i = 0; i < arr.length(); i++) {
                Object child = arr.opt(i);
                if (child instanceof JSONObject || child instanceof JSONArray) walk(child, session);
            }
        }
    }

    private static boolean isEmpty(String value) {
        return value == null || value.isEmpty() || "null".equals(value);
    }

    public static String mask(String value) {
        if (isEmpty(value)) return "(无)";
        if (value.length() <= 6) return value.charAt(0) + "***";
        return value.substring(0, 4) + "****" + value.substring(value.length() - 2);
    }
}