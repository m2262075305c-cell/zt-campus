package cn.ztu.campus.data;

import android.content.Context;
import android.content.SharedPreferences;

import cn.ztu.campus.net.HotWaterConfig;

/**
 * 趣智校园热水配置持久化：账号字段与设备码分开存，密码不落盘。
 *
 * 1.9.5：loginCode 就是趣智校园的会话凭证（拿到能直接查余额/开关阀），
 * telephone 是账号，两者改走 {@link SecurePrefs}（Keystore AES/GCM）加密落盘。
 * 老版本存的是明文，读取时自动兼容，下次 save() 自动转密文。
 */
public class HotWaterStore {
    private static final String PREFS = "hot_water";
    private final SharedPreferences prefs;
    private final SecurePrefs secure;

    public HotWaterStore(Context context) {
        secure = new SecurePrefs(context, PREFS);
        prefs = secure.raw();
    }

    public HotWaterConfig load() {
        HotWaterConfig c = new HotWaterConfig();
        c.projectId = prefs.getInt("projectId", 0);
        c.userId = prefs.getInt("userId", 0);
        c.accountId = prefs.getInt("accountId", 0);
        c.loginCode = secure.getSecret("loginCode", "");
        c.telephone = secure.getSecret("telephone", "");
        c.snCode = prefs.getString("snCode", "");
        c.macAddress = prefs.getString("macAddress", "");
        c.phoneSystem = prefs.getString("phoneSystem", "android");
        c.version = prefs.getString("version", "1.1.11");
        return c;
    }

    public void save(HotWaterConfig c) {
        if (c == null) return;
        SharedPreferences.Editor editor = prefs.edit();
        editor.putInt("projectId", c.projectId)
                .putInt("userId", c.userId)
                .putInt("accountId", c.accountId)
                .putString("snCode", safe(c.snCode))
                .putString("macAddress", safe(c.macAddress))
                .putString("phoneSystem", safe(c.phoneSystem))
                .putString("version", safe(c.version));
        secure.putSecret(editor, "loginCode", c.loginCode);
        secure.putSecret(editor, "telephone", c.telephone);
        editor.apply();
    }

    /** 只保存设备码（扫码/手动绑定后调用）。 */
    public void saveDeviceCode(String snCode, String macAddress) {
        prefs.edit()
                .putString("snCode", safe(snCode))
                .putString("macAddress", safe(macAddress))
                .apply();
    }

    public boolean hasConfig() {
        return load().isComplete();
    }

    public void clear() {
        prefs.edit().clear().apply();
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }
}
