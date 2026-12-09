package cn.ztu.campus.electric;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;
import java.util.TreeMap;

import cn.ztu.campus.BuildConfig;

/** 临时调试工具：只保留字段结构与必要的业务值，绝不记录 token 或完整响应。 */
final class ElectricResponseProbe {

    private static final Set<String> BUSINESS_VALUES = new HashSet<>(Arrays.asList(
            "electricBalance", "electricBatteryPower", "rate", "chargeTimes",
            "chargeAmount", "rechargeAmount", "amount", "payAmount", "price", "money",
            "createTime", "rechargeTime", "payTime", "time", "createDate",
            "statusName", "status", "state", "payStatusName", "rechargeStatus"));

    private ElectricResponseProbe() { }

    static void write(Context context, String endpoint, JSONObject content) {
        if (!BuildConfig.DEBUG || content == null) return;
        File dir = context.getExternalFilesDir(null);
        if (dir == null) return;
        File out = new File(dir, "electric-" + endpoint + "-probe.json");
        try (OutputStreamWriter writer = new OutputStreamWriter(
                new FileOutputStream(out), StandardCharsets.UTF_8)) {
            writer.write(sanitize(content, "", 0).toString());
        } catch (Exception ignored) {
            // 诊断失败不能影响真实查询。
        }
    }

    private static Object sanitize(Object value, String key, int depth) {
        if (value == null || value == JSONObject.NULL) return "<null>";
        if (value instanceof JSONObject) {
            if (depth >= 8) return "<object:max-depth>";
            JSONObject source = (JSONObject) value;
            TreeMap<String, Object> sorted = new TreeMap<>();
            Iterator<String> keys = source.keys();
            while (keys.hasNext()) {
                String childKey = keys.next();
                sorted.put(childKey, sanitize(source.opt(childKey), childKey, depth + 1));
            }
            return new JSONObject(sorted);
        }
        if (value instanceof JSONArray) {
            JSONArray source = (JSONArray) value;
            JSONArray result = new JSONArray();
            for (int i = 0; i < Math.min(source.length(), 2); i++) {
                result.put(sanitize(source.opt(i), key, depth + 1));
            }
            return result;
        }
        if (BUSINESS_VALUES.contains(key)) return value;
        if (value instanceof String) return "<string>";
        if (value instanceof Number) return "<number>";
        if (value instanceof Boolean) return "<boolean>";
        return "<" + value.getClass().getSimpleName() + ">";
    }
}
