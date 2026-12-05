package cn.ztu.campus;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

import cn.ztu.campus.data.Repository;
import cn.ztu.campus.net.ApiClient;
import cn.ztu.campus.net.ApiConfig;
import cn.ztu.campus.net.Handshake;
import cn.ztu.campus.net.SchoolApi;

/**
 * 仅 debug 变体存在的调试触发器：不依赖 UI 直接跑「握手 → 登录 → 同步」，把结果写到外部目录。
 *
 * 用法：
 *   adb shell am broadcast -a cn.ztu.campus.DEBUG_RUN --es user 学号 --es pass 密码 [--es mode login|sync]
 *   adb shell cat /sdcard/Android/data/cn.ztu.campus/files/debug_run.txt
 */
public class DebugTrigger extends BroadcastReceiver {
    private static final String TAG = "ZTCDebug";
    public static final String ACTION = "cn.ztu.campus.DEBUG_RUN";

    @Override
    public void onReceive(Context context, Intent intent) {
        final Bundle extras = intent.getExtras();
        final Context app = context.getApplicationContext();
        final PendingResult pending = goAsync();
        new Thread(() -> {
            StringBuilder out = new StringBuilder();
            try {
                String mode = extras == null ? "login" : String.valueOf(extras.getString("mode", "login"));
                String user = extras == null ? null : extras.getString("user");
                String pass = extras == null ? null : extras.getString("pass");
                ApiConfig config = new ApiConfig(app);

                if ("selfcheck".equals(mode)) {
                    out.append(selfCheck(app));
                    return;
                }

                // 仅 debug：读取已经从真实页面脚本确认的教务端点，供原生解析器取样。
                // 不接收账号密码，不打印 Cookie；POST 表单由本机 adb 参数显式给出。
                if ("jwxtrequest".equals(mode)) {
                    String path = extras.getString("path", "");
                    if (!path.startsWith("/jwglxt/") || path.startsWith("//")) {
                        out.append("ONLY_JWGLXT_RELATIVE_PATH_ALLOWED\n");
                        return;
                    }
                    String form = extras.containsKey("form") ? extras.getString("form", "") : null;
                    String body = form == null
                            ? cn.ztu.campus.net.JwxtClient.fetchPageHtml(path)
                            : cn.ztu.campus.net.JwxtClient.postPageData(path, form);
                    if (body == null) {
                        out.append("REQUEST_FAILED\n");
                    } else {
                        // 响应含学生个人数据，不能走 finally 里的 logcat 全量输出。
                        File dir = app.getExternalFilesDir(null);
                        File response = new File(dir, "jwxt_response.txt");
                        try (FileOutputStream fos = new FileOutputStream(response, false)) {
                            fos.write(body.getBytes(StandardCharsets.UTF_8));
                        }
                        out.append("jwxtrequest bytes=").append(body.length())
                                .append(" file=").append(response.getAbsolutePath()).append('\n');
                    }
                    return;
                }

                if ("reminderarm".equals(mode)) {
                    out.append(reminderArm(app));
                    return;
                }

                if ("remindercheck".equals(mode)) {
                    out.append(reminderCheck(app));
                    return;
                }

                // 提醒去重：弹过一次之后，rescheduleAll（打开 App / 改提前量 / 开机）不许再排同一条。
                if ("reminderdedupe".equals(mode)) {
                    out.append(reminderDedupe(app));
                    return;
                }

                // 教务会话探针：set 一条伪 JSESSIONID 造「已登录」态，验证 CAS 页复用会话不再清 Cookie。
                // 用法：--es mode casprobe --es act set|clear|read
                if ("casprobe".equals(mode)) {
                    String act = extras == null ? "read" : String.valueOf(extras.getString("act", "read"));
                    android.webkit.CookieManager cm = android.webkit.CookieManager.getInstance();
                    cm.setAcceptCookie(true);
                    if ("set".equals(act)) {
                        // path 必须是 /：hasSession() 是按 https://jwxt.ztu.edu.cn 根路径取 Cookie 的。
                        cm.setCookie(cn.ztu.campus.net.JwxtClient.JWXT,
                                "JSESSIONID=PROBE183; path=/");
                        cm.flush();
                    } else if ("clear".equals(act)) {
                        cn.ztu.campus.net.JwxtClient.logout();
                    }
                    out.append("casprobe act=").append(act)
                            .append(" hasSession=").append(cn.ztu.campus.net.JwxtClient.hasSession())
                            .append(" cookie=").append(cm.getCookie(cn.ztu.campus.net.JwxtClient.JWXT))
                            .append(" cookieAtMenu=").append(cm.getCookie(
                                    cn.ztu.campus.net.JwxtClient.JWXT_MENU_URL))
                            .append('\n');
                    return;
                }

        // 诊断：探测通讯录/校园黄页相关端点，确认教师通讯录在哪个路径、结构如何。
        if ("addressbook".equals(mode)) {
            // 诊断：dump getInitData 完整结构（它是数组不是对象），逐个分组打印字段。
            ApiConfig cfg = new ApiConfig(app);
            out.append("mode=addressbook\n");
            if (!cfg.hasSession()) { out.append("NOT_LOGGED_IN\n"); return; }
            cn.ztu.campus.net.ApiResult init =
                    new cn.ztu.campus.net.SchoolApi(new cn.ztu.campus.net.ApiClient(cfg)).addressbookInit();
            out.append("getInitData code=").append(init.code).append('\n');
            String data = init.data == null ? "" : init.data;
            out.append("len=").append(data.length()).append('\n');
            try {
                org.json.JSONArray arr = new org.json.JSONArray(data);
                out.append("groups=").append(arr.length()).append('\n');
                for (int i = 0; i < arr.length(); i++) {
                    org.json.JSONObject g = arr.optJSONObject(i);
                    if (g == null) continue;
                    String type = g.optString("type", "?");
                    String gname = g.optString("name", "?");
                    out.append("\n[group ").append(i).append("] type=").append(type)
                       .append(" name=").append(gname).append('\n');
                    java.util.Iterator<String> it = g.keys();
                    while (it.hasNext()) {
                        String k = it.next();
                        if ("name".equals(k) || "type".equals(k)) continue;
                        Object v = g.opt(k);
                        if (v instanceof org.json.JSONArray) {
                            org.json.JSONArray a = (org.json.JSONArray) v;
                            out.append("  ").append(k).append(": array[").append(a.length()).append("]\n");
                            if (a.length() > 0) {
                                String s0 = String.valueOf(a.opt(0));
                                out.append("    [0]=").append(s0.length() > 500 ? s0.substring(0,500) : s0).append('\n');
                            }
                        } else if (v instanceof org.json.JSONObject) {
                            String s0 = String.valueOf(v);
                            out.append("  ").append(k).append(": obj=").append(s0.length() > 300 ? s0.substring(0,300) : s0).append('\n');
                        } else {
                            out.append("  ").append(k).append(": ").append(String.valueOf(v)).append('\n');
                        }
                    }
                }
            } catch (Exception e) {
                out.append("parse ex: ").append(e.getMessage()).append('\n');
            }
            // 追加：打印 group0（校园黄页）完整原始 JSON，与黄页相关端点探测
            try {
                org.json.JSONArray arr2 = new org.json.JSONArray(data);
                out.append("\n=== group0 raw ===");
                out.append(String.valueOf(arr2.opt(0)));
                out.append("\n");
            } catch (Exception ignored) { }
            cn.ztu.campus.net.ApiClient api2 = new cn.ztu.campus.net.ApiClient(cfg);
            String[] yp = {
                "/api/addressbook/getYellowPage",
                "/api/addressbook/yellowPage",
                "/api/addressbook/getYellowPageList",
                "/api/addressbook/getSchoolDepartment",
                "/api/addressbook/getAllContacts"
            };
            for (String u : yp) {
                cn.ztu.campus.net.ApiResult rr = api2.get(u);
                out.append("--- ").append(u).append(" code=").append(rr.code)
                   .append(" len=").append(rr.data == null ? 0 : rr.data.length());
                if ("0".equals(rr.code) && rr.data != null && !rr.data.isEmpty()) {
                    String d0 = rr.data;
                    out.append(" data=").append(d0.length() > 300 ? d0.substring(0,300) : d0);
                }
                out.append('\n');
            }
            // 追加：打印 group4（任课老师）全部条目，确认字段一致性
            try {
                org.json.JSONArray arr4 = new org.json.JSONArray(data);
                for (int i = 0; i < arr4.length(); i++) {
                    org.json.JSONObject g = arr4.optJSONObject(i);
                    if (g == null || !"myCourseTeachers".equals(g.optString("type"))) continue;
                    org.json.JSONArray ts = g.optJSONArray("myCourseTeachers");
                    out.append("\n=== myCourseTeachers ").append(ts == null ? 0 : ts.length()).append(" 条 ===\n");
                    if (ts != null) for (int k = 0; k < ts.length(); k++) {
                        out.append("  [").append(k).append("] ").append(String.valueOf(ts.opt(k))).append('\n');
                    }
                }
            } catch (Exception ignored) { }
            // 探测：有没有「按学号/姓名查单个学生」的独立接口
            cn.ztu.campus.net.ApiClient apiS = new cn.ztu.campus.net.ApiClient(new ApiConfig(app));
            String[] stuProbes = {
                "/api/addressbook/getStudentInfo",
                "/api/addressbook/searchStudent",
                "/api/addressbook/getStudentByNo",
                "/api/addressbook/queryStudent",
                "/api/student/info",
                "/api/student/search"
            };
            out.append("\n=== 学生查询端点探测 ===\n");
            for (String u : stuProbes) {
                cn.ztu.campus.net.ApiResult rr = apiS.get(u);
                out.append("--- ").append(u).append(" code=").append(rr.code)
                   .append(" len=").append(rr.data == null ? 0 : rr.data.length()).append('\n');
            }
            return;
        }
        if ("jwxtmenu".equals(mode)) {
            // 诊断：抓教务首页菜单树，找出所有功能入口（含可能的教师查询）。
            out.append("mode=jwxtmenu\n");
            android.webkit.CookieManager cm = android.webkit.CookieManager.getInstance();
            cm.setAcceptCookie(true);
            cm.flush();
            String cookie = cm.getCookie("https://jwxt.ztu.edu.cn");
            String cookie2 = cm.getCookie("http://jwxt.ztu.edu.cn");
            String cookie3 = cm.getCookie("https://jwxt.ztu.edu.cn/jwglxt/xtgl/index_initMenu.html");
            out.append("cookie[1]=").append(cookie == null ? "null" : cookie.replaceAll("(?<==)[^;]{6,}", "***")).append('\n');
            out.append("cookie[2]=").append(cookie2 == null ? "null" : "len=" + cookie2.length()).append('\n');
            out.append("cookie[3]=").append(cookie3 == null ? "null" : "len=" + cookie3.length()).append('\n');
            if (cookie == null || cookie.isEmpty() || !cookie.toLowerCase().contains("jsessionid")) {
                if (cookie3 != null && !cookie3.isEmpty()) cookie = cookie3;
                else if (cookie2 != null && !cookie2.isEmpty()) cookie = cookie2;
            }
            out.append("hasCookie=").append(cookie != null && !cookie.isEmpty()).append('\n');
            if (cookie == null || cookie.isEmpty()) {
                out.append("NO_JWXT_COOKIE\n");
                return;
            }
            try {
                java.net.URL u = new java.net.URL(cn.ztu.campus.net.JwxtClient.JWXT_MENU_URL);
                java.net.HttpURLConnection c = (java.net.HttpURLConnection) u.openConnection();
                c.setRequestProperty("Cookie", cookie);
                c.setConnectTimeout(20000);
                c.setReadTimeout(20000);
                c.setInstanceFollowRedirects(false);
                int st = c.getResponseCode();
                out.append("menu http=").append(st).append('\n');
                out.append("cookieLen=").append(cookie.length()).append('\n');
                out.append("cookieNames=");
                for (String seg : cookie.split(";")) {
                    int eq = seg.indexOf('=');
                    out.append(eq > 0 ? seg.substring(0, eq).trim() : seg.trim()).append(' ');
                }
                out.append('\n');
                String loc = c.getHeaderField("Location");
                out.append("302-> ").append(loc == null ? "(none)" : loc).append('\n');
                if (st == 200) {
                    java.io.InputStream in = c.getInputStream();
                    java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                    byte[] buf = new byte[8192]; int n;
                    while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                    in.close();
                    String html = bo.toString("UTF-8");
                    out.append("htmlLen=").append(html.length()).append('\n');
                    // 提取所有 clickMenu 与 href，找出功能入口
                    java.util.regex.Matcher m1 = java.util.regex.Pattern
                            .compile("clickMenu\\(\\s*['\"]([A-Za-z0-9_]+)['\"]\\s*,\\s*['\"]([^'\"]*)['\"]").matcher(html);
                    int cnt = 0;
                    while (m1.find() && cnt < 120) {
                        // 取 clickMenu 之前最近的可见文本作为菜单名（HTML 里通常是 <span>名称</span> 或 a 标签文字）
                        int startPos = Math.max(0, m1.start() - 500);
                        String before = html.substring(startPos, m1.start());
                        String label = "";
                        java.util.regex.Matcher lm = java.util.regex.Pattern
                                .compile(">([^<>]{2,20})</(?:span|a)>[^<]*$").matcher(before);
                        if (lm.find()) label = lm.group(1).trim();
                        out.append("MENU ").append(m1.group(1)).append(" | ").append(label)
                           .append(" | ").append(m1.group(2)).append('\n');
                        cnt++;
                    }
                    out.append("menuCount=").append(cnt).append('\n');
                    // 找含「教师/老师/教职工」的链接
                    out.append("--- 含教师关键字的片段 ---\n");
                    java.util.regex.Matcher m2 = java.util.regex.Pattern
                            .compile("['\"]([^'\"]{0,60}(?:教师|老师|教职工)[^'\"]{0,60})['\"]").matcher(html);
                    int c2 = 0;
                    while (m2.find() && c2 < 40) {
                        out.append("  KW ").append(m2.group(1)).append('\n');
                        c2++;
                    }
                }
            } catch (Exception e) {
                out.append("EX ").append(e.getClass().getSimpleName()).append(' ').append(e.getMessage()).append('\n');
            }
            return;
        }
        if ("jwxtprobe".equals(mode)) {
            // 诊断：逐个访问教务菜单里的学生功能页，确认账号真的能打开（不是只有菜单声明）。
            android.webkit.CookieManager cm = android.webkit.CookieManager.getInstance();
            cm.flush();
            String cookie = cm.getCookie("https://jwxt.ztu.edu.cn/jwglxt/");
            if (cookie == null || !cookie.toLowerCase().contains("jsessionid")) {
                cookie = cm.getCookie("https://jwxt.ztu.edu.cn");
            }
            out.append("cookieLen=").append(cookie == null ? 0 : cookie.length()).append('\n');
            if (cookie == null || !cookie.toLowerCase().contains("jsessionid")) {
                out.append("NO_JWXT_SESSION\n");
                return;
            }
            String base = "https://jwxt.ztu.edu.cn/jwglxt";
            String[][] pages = {
                {"/xsxk/zzxkyzb_cxZzxkYzbIndex.html?gnmkdm=N253512&layout=default", "选课-志愿选课"},
                {"/xkcx/xkmdcx_cxXkmdcxIndex.html?gnmkdm=N255010&layout=default", "选课结果查询"},
                {"/jcdggl/jcck_cxXstssqIndex.html?gnmkdm=N824203&layout=default", "空教室查询"},
                {"/xspyfagl/xspyfaxxwh_cxXsPyfaxxwhIndex.html?gnmkdm=N1532&layout=default", "培养方案"},
                {"/xspjgl/xspj_cxXspjIndex.html?gnmkdm=N401605&layout=default", "学生评教"},
                {"/xsxxxggl/xsgrxxwh_cxXsgrxx.html?gnmkdm=N100801&layout=default", "学籍信息"},
                {"/kbcx/xskbcx_cxXskbcxIndex.html?gnmkdm=N253508&layout=default", "课表(对照)"},
                {"/cjcx/cjcx_cxDgXscj.html?gnmkdm=N305005&layout=default", "成绩(对照)"}
            };
            for (String[] pg : pages) {
                String url = base + pg[0];
                try {
                    java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
                    c.setRequestProperty("Cookie", cookie);
                    c.setConnectTimeout(15000);
                    c.setReadTimeout(15000);
                    c.setInstanceFollowRedirects(false);
                    int st = c.getResponseCode();
                    java.io.InputStream in = st == 200 ? c.getInputStream() : c.getErrorStream();
                    int len = 0;
                    String head = "";
                    if (in != null) {
                        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                        byte[] b = new byte[8192]; int n;
                        while ((n = in.read(b)) > 0) bo.write(b, 0, n);
                        in.close();
                        byte[] raw = bo.toByteArray();
                        len = raw.length;
                        String body = new String(raw, "UTF-8");
                        head = body.replaceAll("\\s+", " ").substring(0, Math.min(160, body.length()));
                    }
                    out.append(String.format("%-26s %-28s HTTP %-3d len=%-7d %s\n",
                            pg[1], pg[0], st, len, head));
                } catch (Exception e) {
                    out.append(pg[1]).append(" ").append(pg[0]).append(" EX ").append(e.getMessage()).append('\n');
                }
            }
            return;
        }
        if ("jwxttitles".equals(mode)) {
            // 诊断：逐个抓教务菜单页的 <title>，用页面自称的名字，而不是靠路径缩写猜。
            android.webkit.CookieManager cm2 = android.webkit.CookieManager.getInstance();
            cm2.flush();
            String ck2 = cm2.getCookie("https://jwxt.ztu.edu.cn/jwglxt/");
            if (ck2 == null || !ck2.toLowerCase().contains("jsessionid")) { out.append("NO_SESSION\n"); return; }
            String base2 = "https://jwxt.ztu.edu.cn";
            String[][] ms = {
                {"N824203","/jwglxt/jcdggl/jcck_cxXstssqIndex.html?gnmkdm=N824203&layout=default"},
                {"N255010","/jwglxt/xkcx/xkmdcx_cxXkmdcxIndex.html?gnmkdm=N255010&layout=default"},
                {"N1532","/jwglxt/xspyfagl/xspyfaxxwh_cxXsPyfaxxwhIndex.html?gnmkdm=N1532&layout=default"},
                {"N401605","/jwglxt/xspjgl/xspj_cxXspjIndex.html?gnmkdm=N401605&layout=default"},
                {"N100801","/jwglxt/xsxxxggl/xsgrxxwh_cxXsgrxx.html?gnmkdm=N100801&layout=default"},
                {"N253512","/jwglxt/xsxk/zzxkyzb_cxZzxkYzbIndex.html?gnmkdm=N253512&layout=default"},
                {"N255720","/jwglxt/cxkccx/cxkccx_cxCxkccxIndex.html?gnmkdm=N255720&layout=default"},
                {"N253520","/jwglxt/xsxk/tjxkyzb_cxXkResultTjxkYzb.html?gnmkdm=N253520&layout=default"},
                {"N401650","/jwglxt/xspjgl/kcgcpj_cxKcgcpjxxIndex.html?gnmkdm=N401650&layout=default"},
                {"N105505","/jwglxt/xjyj/xjyj_cxXjyjIndex.html?gnmkdm=N105505&layout=default"},
                {"N155015","/jwglxt/jsjxrl/jsjxrl_cxJsjxrlCkIndex.html?gnmkdm=N155015&layout=default"},
                {"N402505","/jwglxt/wjdcgl/wjdc_cxWjdcIndex.html?gnmkdm=N402505&layout=default"},
                {"N2155","/jwglxt/cdjy/cdjy_cxKxcdlb.html?gnmkdm=N2155&layout=default"},
                {"N105515","/jwglxt/xsxy/xsxyqk_cxXsxyqkIndex.html?gnmkdm=N105515&layout=default"}
            };
            for (String[] m : ms) {
                try {
                    java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(base2 + m[1]).openConnection();
                    c.setRequestProperty("Cookie", ck2);
                    c.setConnectTimeout(15000); c.setReadTimeout(15000);
                    int st = c.getResponseCode();
                    java.io.InputStream in = st == 200 ? c.getInputStream() : c.getErrorStream();
                    String title = "?";
                    if (in != null) {
                        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                        byte[] b = new byte[8192]; int n;
                        while ((n = in.read(b)) > 0) bo.write(b, 0, n);
                        in.close();
                        String body = new String(bo.toByteArray(), "UTF-8");
                        // title 是 &nbsp;，改取正文里第一个像标题的中文串
                        String noTag = body.replaceAll("<script[\\s\\S]*?</script>", " ")
                                            .replaceAll("<style[\\s\\S]*?</style>", " ")
                                            .replaceAll("<[^>]+>", " ")
                                            .replaceAll("&nbsp;", " ")
                                            .replaceAll("\\s+", " ")
                                            .trim();
                        java.util.regex.Matcher tm = java.util.regex.Pattern
                                .compile("[\\u4e00-\\u9fa5][\\u4e00-\\u9fa5（）()、·]{2,24}").matcher(noTag);
                        if (tm.find()) title = tm.group().trim();
                        // 只保留前 120 字，便于判断
                        if (title.length() > 60) title = title.substring(0, 60);
                    }
                    out.append(m[0]).append(" | ").append(title).append(" | ").append(m[1]).append('\n');
                } catch (Exception e) {
                    out.append(m[0]).append(" | EX ").append(e.getMessage()).append('\n');
                }
            }
            return;
        }
        if ("jwxtdump".equals(mode)) {
            // 把指定教务页的 HTML 原文写到外部目录，供本地分析结构（写原生解析器前必做）。
            String pth = extras == null ? null : extras.getString("path");
            if (pth == null) { out.append("need --es path\n"); return; }
            android.webkit.CookieManager cm = android.webkit.CookieManager.getInstance();
            cm.flush();
            String ck = cm.getCookie("https://jwxt.ztu.edu.cn/jwglxt/");
            if (ck == null || !ck.toLowerCase().contains("jsessionid")) { out.append("NO_SESSION\n"); return; }
            try {
                java.net.HttpURLConnection c = (java.net.HttpURLConnection)
                        new java.net.URL("https://jwxt.ztu.edu.cn" + pth).openConnection();
                c.setRequestProperty("Cookie", ck);
                c.setConnectTimeout(20000); c.setReadTimeout(20000);
                int st = c.getResponseCode();
                java.io.InputStream in = st == 200 ? c.getInputStream() : c.getErrorStream();
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                if (in != null) { byte[] b = new byte[8192]; int n;
                    while ((n = in.read(b)) > 0) bo.write(b, 0, n); in.close(); }
                java.io.File dir = app.getExternalFilesDir(null);
                java.io.File f = new java.io.File(dir, "dump.html");
                java.io.FileOutputStream fo = new java.io.FileOutputStream(f, false);
                fo.write(bo.toByteArray()); fo.close();
                out.append("status=").append(st).append(" bytes=").append(bo.size()).append("\n");
                out.append("file=").append(f.getAbsolutePath()).append("\n");
            } catch (Exception e) { out.append("EX ").append(e.getMessage()).append('\n'); }
            return;
        }
        if ("news".equals(mode)) {
                    cn.ztu.campus.data.NewsSource source = new cn.ztu.campus.data.NewsSource(app);
                    String tabsMessage = source.syncTabs();
                    String syncMessage = source.sync(source.currentTabId());
                    out.append("news\n");
                    out.append("  syncTabs=" ).append(tabsMessage).append('\n');
                    out.append("  tabId=").append(source.currentTabId())
                            .append(" name=").append(source.currentTabName()).append('\n');
                    out.append("  sync=").append(syncMessage).append('\n');
                    out.append("  cached=").append(source.cachedFor(source.currentTabId()).size()).append('\n');
                    return;
                }

                // 分享真投递：用生产同一份 ShareIntent 组装，显式发给探针 App，由探针回读内容。
                if ("shareprobe".equals(mode)) {
                    out.append(shareProbe(app));
                    return;
                }

                // B-5 年级过滤回归：上下文变化即清空，UI 给出过滤说明。
                if ("gradefilter".equals(mode)) {
                    out.append(gradeFilter(app));
                    return;
                }

                // B-8 文案回归：schedule() 返回值决定「立即触发 / 已去重不再触发」的文案。
                if ("remindercopy".equals(mode)) {
                    out.append(reminderCopy(app));
                    return;
                }

                // B-1/B-7 快讯分桶回归：造两个 tab，验证新 tab 空桶不会回退全局桶。
                if ("newsbucket".equals(mode)) {
                    out.append(newsBucket(app));
                    return;
                }

                // 校历来源回归用：--es mode termrange --es act set|clear [--es source 用户|教务]
                // --es start 2026-09-01 --es end 2027-01-18
                if ("termrange".equals(mode)) {
                    Repository repo = new Repository(app);
                    String act = extras == null ? "clear" : String.valueOf(extras.getString("act", "clear"));
                    if ("set".equals(act)) {
                        String start = String.valueOf(extras.getString("start", "2026-09-01"));
                        String end = String.valueOf(extras.getString("end", "2027-01-18"));
                        String source = String.valueOf(extras.getString("source", Repository.SOURCE_USER));
                        repo.saveTermRange(start, end, source);
                    } else if ("clear".equals(act)) {
                        app.getSharedPreferences("remote_cache", Context.MODE_PRIVATE).edit()
                                .remove("termStart").remove("termEnd").remove("termStartSource").apply();
                    }
                    out.append("termrange: act=").append(act)
                            .append(" hasTermRange=").append(repo.hasTermRange())
                            .append(" source=").append(repo.termRangeSource())
                            .append(" fromUser=").append(repo.termRangeFromUser())
                            .append(" week=").append(repo.weekLabel()).append('\n');
                    out.append("caption=").append(repo.termRangeCaption()).append('\n');
                    return;
                }

                if ("reset".equals(mode)) {
                    config.uniqueCode = "";
                    config.aesKeyBase64 = "";
                    config.clearSession();
                    config.save();
                    // 连教务身份一起清掉，才能验证「未登录」空态（姓名/班级/学号都不出现）。
                    cn.ztu.campus.data.Identity.clear(app);
                    cn.ztu.campus.net.JwxtClient.logout();
                    out.append("reset: cleared device identity and session\n");
                }

                ApiClient client = new ApiClient(config);
                SchoolApi api = new SchoolApi(client);

                if (!"sync".equals(mode)) {
                    if (config.uniqueCode.isEmpty() || !client.canEncrypt()) {
                        Handshake.Outcome hs = api.handshake();
                        out.append("handshake: ").append(hs.ok ? "ok" : "fail").append('\n');
                        out.append("  detail: ").append(hs.detail).append('\n');
                        Handshake.apply(config, hs);
                    } else {
                        out.append("handshake: skipped (device key present ").append(config.uniqueCode).append(")\n");
                    }
                    if (user != null && pass != null) {
                        Object result = api.loginAndCapture(config, user, pass, config.schoolId);
                        cn.ztu.campus.net.ApiResult r = (cn.ztu.campus.net.ApiResult) result;
                        out.append("login: HTTP ").append(r.status).append(" code=").append(r.code)
                                .append(" msg=").append(r.msg).append('\n');
                        // 1.9.5：自检结果会写到 /sdcard（任何有存储权限的应用都能读），
                // sessionKey 拿到就能冒用身份，这里只报打码值。
                out.append("  sessionKey=").append(cn.ztu.campus.data.SecretMask.of(config.sessionKey)).append('\n');
                        out.append("  data=").append(trim(r.data, 200)).append('\n');
                    }
                }

                Repository.SyncReport report = new Repository(app).sync();
                out.append("\nsync:\n").append(report.text());
                Repository repo = new Repository(app);
                out.append("\ncontacts: ").append(repo.syncContacts()).append('\n');
                out.append("  cached=").append(repo.getContacts().size()).append(" 人, meta=")
                        .append(repo.contactsMeta()).append('\n');
                out.append("  first=");
                java.util.List<cn.ztu.campus.data.Models.Contact> cs = repo.getContacts();
                if (!cs.isEmpty()) {
                    cn.ztu.campus.data.Models.Contact c0 = cs.get(0);
                    out.append(c0.name).append('/').append(c0.userId).append('/').append(c0.phone);
                }
                out.append('\n');
                out.append("\ncourses cached=").append(new Repository(app).getCourses(app).size()).append('\n');
                out.append("identity: name=").append(cn.ztu.campus.data.Identity.name(app))
                        .append(" class=").append(cn.ztu.campus.data.Identity.className(app))
                        .append(" dept=").append(cn.ztu.campus.data.Identity.department(app))
                        .append(" real=").append(cn.ztu.campus.data.Identity.isReal(app)).append('\n');
                // uniqueCode 是设备码，配合会话可直接复用；同样打码。
                out.append("config: uniqueCode=").append(cn.ztu.campus.data.SecretMask.of(config.uniqueCode))
                        .append(" schoolId=").append(config.schoolId)
                        .append(" session=").append(config.hasSession()).append('\n');
            } catch (Throwable exc) {
                out.append("EXCEPTION ").append(exc.getClass().getSimpleName()).append(": ")
                        .append(exc.getMessage()).append('\n');
            } finally {
                Log.i(TAG, out.toString());
                try {
                    File dir = app.getExternalFilesDir(null);
                    if (dir != null) {
                        File file = new File(dir, "debug_run.txt");
                        try (FileOutputStream fos = new FileOutputStream(file, false)) {
                            fos.write(out.toString().getBytes(StandardCharsets.UTF_8));
                        }
                    }
                } catch (Exception ignored) {
                }
                pending.finish();
            }
        }, "ztc-debug-run").start();
    }

    /**
     * mode=selfcheck：不联网，用 push 到设备上的真实抓包样本回归课表/成绩解析器，
     * 并把解析结果写进 Repository 的按学期缓存再读回来，验证缓存链路。
     *
     * 样本目录：/sdcard/Android/data/cn.ztu.campus/files/fixtures/
     *   schedule_result.json  grade_result_2026_3.json
     */
    private static String selfCheck(Context app) {
        StringBuilder sb = new StringBuilder("selfcheck\n");
        File dir = new File(app.getExternalFilesDir(null), "fixtures");
        sb.append("fixtures dir=").append(dir.getAbsolutePath())
          .append(" exists=").append(dir.exists()).append('\n');

        String scheduleRaw = readFile(new File(dir, "schedule_result.json"));
        if (scheduleRaw.isEmpty()) {
            sb.append("  MISSING schedule_result.json\n");
        } else {
            java.util.List<cn.ztu.campus.data.Models.Course> courses =
                    cn.ztu.campus.net.JwxtClient.parseScheduleForTest(scheduleRaw);
            sb.append("schedule parsed=").append(courses.size()).append('\n');
            // 身份链路：xsxx -> Repository.saveSchoolIdentity -> Identity.of
            // 走的是和真实同步完全相同的那段代码，验证「登录后自动获取姓名班级」。
            cn.ztu.campus.net.JwxtClient.saveIdentityFromSchedule(app, scheduleRaw);
            cn.ztu.campus.data.Identity.Profile idt = cn.ztu.campus.data.Identity.of(app);
            sb.append("identity: name=").append(idt.name)
              .append(" class=").append(idt.className)
              .append(" dept=").append(idt.department)
              .append(" major=").append(idt.major)
              .append(" sid=").append(idt.studentId)
              .append(" grade=").append(idt.gradeYear)
              .append(" source=").append(idt.source)
              .append(" real=").append(idt.hasName()).append('\n');
            for (int i = 0; i < courses.size(); i++) {
                cn.ztu.campus.data.Models.Course c = courses.get(i);
                sb.append("  ").append(i).append(' ').append(c.name)
                        .append(" d").append(c.dayOfWeek)
                        .append(" sec").append(c.section)
                        .append(" jc").append(c.startSection).append('-').append(c.endSection)
                        .append(" w").append(c.startWeek).append('-').append(c.endWeek)
                        .append(" oe").append(c.oddEven)
                        .append(" weeks=").append(c.weeksText)
                        .append(" label=").append(c.weeksText()).append('\n');
            }
            // 每周应有课的门数与课名，用来肉眼对齐教务课表
            for (int week = 1; week <= 16; week++) {
                int n = 0;
                StringBuilder names = new StringBuilder();
                for (cn.ztu.campus.data.Models.Course c : courses) {
                    if (!c.activeInWeek(week)) continue;
                    n++;
                    if (names.length() < 400) names.append(c.name).append('/');
                }
                sb.append("  week").append(week).append(" = ").append(n)
                  .append(" 门  ").append(names).append('\n');
            }
            // 按学期缓存写回再读：验证 Repository.saveCoursesForSemester / getCoursesForSemester
            Repository repo = new Repository(app);
            repo.saveCoursesForSemester("2026-2027-1", courses, "教务系统");
            java.util.List<cn.ztu.campus.data.Models.Course> back = repo.getCoursesForSemester("2026-2027-1");
            sb.append("semester cache write/read = ").append(courses.size())
              .append(" -> ").append(back.size()).append('\n');
            sb.append("availableSemesters=").append(repo.readAvailableSemesters()).append('\n');
            if (!back.isEmpty()) {
                cn.ztu.campus.data.Models.Course c0 = back.get(0);
                sb.append("  first=").append(c0.name).append(" d").append(c0.dayOfWeek)
                        .append(" ").append(c0.startSection).append('-').append(c0.endSection)
                        .append(" weeks=").append(c0.weeksText)
                        .append(" oe=").append(c0.oddEven).append('\n');
            }
            // 回写主缓存，保持主课表与教务一致
            repo.saveCourses(courses, "教务系统", "2026-2027-1");

            // 学期切换链路：教务一次同步会登记多个学期，只有 2026-2027-1 有课，
            // 切到「有登记但 0 门」的学期必须显示空课表，不能串成别的学期。
            java.util.List<String> semesters = new java.util.ArrayList<>();
            semesters.add("2026-2027-1");
            semesters.add("2026-2027-2");
            semesters.add("2026-2027-3");
            repo.replaceAvailableSemesters(semesters);
            repo.saveTeachingSemester("2026-2027-1");   // 真实教学学期=秋季
            sb.append("teachingSemester=").append(repo.teachingSemester()).append('\n');
            repo.selectSemester("2026-2027-1");
            sb.append("switch[2026-2027-1] courses=").append(repo.getCourses(app).size())
                    .append(" source=").append(repo.coursesSource())
                    .append(" meta=").append(repo.coursesMeta()).append('\n');
            repo.selectSemester("2026-2027-2");
            sb.append("switch[2026-2027-2] courses=").append(repo.getCourses(app).size())
                    .append(" source=").append(repo.coursesSource())
                    .append(" meta=").append(repo.coursesMeta()).append('\n');
            sb.append("  hasSemester(2026-2027-1)=").append(repo.hasSemester("2026-2027-1"))
                    .append(" hasSemester(2025-2026-1)=").append(repo.hasSemester("2025-2026-1")).append('\n');
            // 切到空的 2026-2027-2 时，首页「本周/今日」仍要跟教学学期走，不能变空。
            sb.append("  weekCourses@13=").append(repo.getCoursesForWeek(13).size())
                    .append(" todayCourses=").append(repo.todayCourses(app).size()).append('\n');
            repo.selectSemester("2026-2027-1");
            sb.append("switch back courses=").append(repo.getCourses(app).size())
                    .append(" weekCourses@13=").append(repo.getCoursesForWeek(13).size()).append('\n');

            // 周次来源回归：教务不下发校历时不能编造「第 1 周」，只能如实说未同步。
            android.content.SharedPreferences cache =
                    app.getSharedPreferences("remote_cache", android.content.Context.MODE_PRIVATE);
            String priorStart = cache.getString("termStart", "");
            String priorEnd = cache.getString("termEnd", "");
            String priorSource = cache.getString("termStartSource", "");
            sb.append("weekSource: hasTermRange=").append(repo.hasTermRange())
                    .append(" weekKnown=").append(repo.weekKnown())
                    .append(" currentWeekOrZero=").append(repo.currentWeekOrZero())
                    .append(" currentWeek(fallback)=").append(repo.currentWeek())
                    .append(" label=").append(repo.weekLabel()).append('\n');
            // 校历说明文案（B-1 回归）：三种来源各说各的话，不能再出现「第 1 周从  起算」。
            sb.append("  caption[noRange]=").append(repo.termRangeCaption()).append('\n');
            repo.saveTermRange("2026-09-01", "2027-01-18", Repository.SOURCE_JWXT);
            sb.append("  withTermRange: weekKnown=").append(repo.weekKnown())
                    .append(" week=").append(repo.currentWeekOrZero())
                    .append(" maxWeeks=").append(repo.maxWeeks())
                    .append(" label=").append(repo.weekLabel())
                    .append(" source=").append(repo.termRangeSource()).append('\n');
            sb.append("  caption[jwxt]=").append(repo.termRangeCaption()).append('\n');
            repo.saveTermRange("2026-09-01", "2027-01-18", Repository.SOURCE_USER);
            sb.append("  caption[user]=").append(repo.termRangeCaption())
                    .append(" fromUser=").append(repo.termRangeFromUser()).append('\n');
            if (priorStart.isEmpty()) {
                cache.edit().remove("termStart").remove("termEnd").remove("termStartSource").apply();
            } else {
                cache.edit().putString("termStart", priorStart).putString("termEnd", priorEnd)
                        .putString("termStartSource", priorSource).apply();
            }
            sb.append("  restored: hasTermRange=").append(repo.hasTermRange())
                    .append(" weekKnown=").append(repo.weekKnown())
                    .append(" source=").append(repo.termRangeSource()).append('\n');

            // 按周冲突判定（CourseConflict）：教务 weeks="1-12,14-16" 的第 13 周是空档，
            // 必须在同一时段允许添加；同一门课的第 5 周则必须拦住。
            java.util.List<cn.ztu.campus.data.Models.Course> allCourses = repo.getCourses(app);
            sb.append("conflict fixtures: courses=").append(allCourses.size()).append('\n');
            sb.append("  d1 3-4节 w13 (概率论 1-12,14-16 空档) -> ")
                    .append(cn.ztu.campus.data.CourseConflict.firstConflict(allCourses, 1, 3, 4, 13, 13))
                    .append('\n');
            sb.append("  d1 3-4节 w5  (同一门课有课) -> ")
                    .append(cn.ztu.campus.data.CourseConflict.firstConflict(allCourses, 1, 3, 4, 5, 5))
                    .append('\n');
            sb.append("  d4 10-11节 w9 (概率论 2-16双周，第9周无) -> ")
                    .append(cn.ztu.campus.data.CourseConflict.firstConflict(allCourses, 4, 10, 11, 9, 9))
                    .append('\n');
            sb.append("  d7 1-2节 w13 (周日无课) -> ")
                    .append(cn.ztu.campus.data.CourseConflict.firstConflict(allCourses, 7, 1, 2, 13, 13))
                    .append('\n');
        }

        String gradeRaw = readFile(new File(dir, "grade_result_2026_3.json"));
        if (gradeRaw.isEmpty()) {
            sb.append("  MISSING grade_result_2026_3.json\n");
        } else {
            java.util.List<cn.ztu.campus.data.Models.Grade> grades =
                    cn.ztu.campus.net.JwxtClient.parseGradesForTest(gradeRaw, "2026-2027-1");
            sb.append("grades parsed=").append(grades.size()).append('\n');
            for (cn.ztu.campus.data.Models.Grade g : grades) {
                sb.append("  ").append(g.course).append(" sem=").append(g.semester)
                        .append(" type=").append(g.type).append(" credit=").append(g.credit)
                        .append(" score=").append(g.score).append('\n');
            }
        }

        String sectionRaw = readFile(new File(dir, "schedule_section_time.json"));
        if (!sectionRaw.isEmpty()) {
            java.util.List<cn.ztu.campus.data.Models.SectionTime> times =
                    cn.ztu.campus.net.JwxtClient.parseSectionTimesForTest(sectionRaw);
            sb.append("sectionTimes parsed=").append(times.size()).append('\n');
            // 落盘作息表：让课表左栏节次轴在无网环境下也能显示真实起止时间
            new Repository(app).saveSectionTimes(times);
            sb.append("  saved to cache=").append(new Repository(app).readSectionTimes().size()).append('\n');
            for (cn.ztu.campus.data.Models.SectionTime t : times) {
                sb.append("  jc").append(t.jc).append(' ').append(t.start).append('-').append(t.end)
                        .append('\n');
            }
        }
        return sb.toString();
    }

    /**
     * mode=reminderarm：把考试提醒真的排出闹钟，然后立刻返回
     * （不在这里死等：本进程一旦被 goAsync 的广播挂住，系统闹钟投递会一起被推迟，
     *  那样量到的延迟是测量方式造成的，不是提醒本身的）。
     *
     * 顺带核对六个可选提前量的实际偏移：1/2/6/12/24/48 小时必须正好等于 60/120/360/720/1440/2880 分钟。
     */
    private static String reminderArm(Context app) {
        StringBuilder sb = new StringBuilder("reminderarm\n");
        int priorLead = cn.ztu.campus.reminder.ReminderHelper.leadHours(app);
        long examAt = System.currentTimeMillis() + 3L * 60L * 60L * 1000L;
        cn.ztu.campus.data.Models.Exam probe = new cn.ztu.campus.data.Models.Exam(
                "selfcheck_fire", "高等数学(二)", "期末考试", examAt, "新校区 韶华楼101", "", "");

        sb.append("leadChoices:");
        for (int hours : cn.ztu.campus.reminder.ReminderHelper.LEAD_CHOICES) {
            cn.ztu.campus.reminder.ReminderHelper.setLeadHours(app, hours);
            long trigger = cn.ztu.campus.reminder.ReminderHelper.triggerTimeFor(app, probe);
            sb.append(' ').append(hours).append("h=").append((examAt - trigger) / 60000L).append("min");
        }
        sb.append('\n');
        cn.ztu.campus.reminder.ReminderHelper.setLeadHours(app, priorLead);
        sb.append("lead restored=").append(cn.ztu.campus.reminder.ReminderHelper.leadHours(app))
                .append(" canExact=").append(cn.ztu.campus.reminder.ReminderHelper.canExact(app)).append('\n');

        // 探针考试 60 分钟后开考、提前量 24 小时 -> 触发点已过，schedule() 走「考试还没开始就 5 秒后提醒」分支，
        // 这样不用等一小时也能验证「闹钟到点 -> 广播 -> 通知」整条链。
        android.app.NotificationManager nm =
                (android.app.NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.cancelAll();
        new cn.ztu.campus.data.LocalStore(app).putString("selfcheck_lead_backup", String.valueOf(priorLead));
        cn.ztu.campus.reminder.ReminderHelper.setLeadHours(app, 24);
        cn.ztu.campus.data.Models.Exam soon = new cn.ztu.campus.data.Models.Exam(
                "selfcheck_soon", "高等数学(二)", "期末考试",
                System.currentTimeMillis() + 3600L * 1000L, "新校区 韶华楼101", "", "");
        long armedAt = System.currentTimeMillis();
        // 上次自检可能已经把这条记成「已弹」；先清掉，5 秒补弹分支才能反复验证。
        cn.ztu.campus.reminder.ReminderHelper.clearFiredForId(app, "selfcheck_soon");
        cn.ztu.campus.reminder.ReminderHelper.schedule(app, soon);
        sb.append("armedAt=").append(cn.ztu.campus.data.Times.format(armedAt, "HH:mm:ss"))
                .append(" expectedTrigger=").append(cn.ztu.campus.data.Times.format(armedAt + 5000L, "HH:mm:ss"))
                .append('\n');
        sb.append("exam at +60min, lead=24h -> trigger clamped to armedAt+5s\n");
        return sb.toString();
    }

    /**
     * mode=remindercheck：回读系统通知栏里那条「考试提醒」，验证内容与到达延迟，然后清场。
     * 必须等 reminderarm 之后单独跑，进程才能腾出手来接收闹钟广播。
     */
    private static String reminderCheck(Context app) {
        StringBuilder sb = new StringBuilder("remindercheck\n");
        android.app.NotificationManager nm =
                (android.app.NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
        int seen = 0;
        if (nm != null) {
            for (android.service.notification.StatusBarNotification sbn : nm.getActiveNotifications()) {
                if (sbn == null || sbn.getNotification() == null) continue;
                String t = String.valueOf(sbn.getNotification().extras.getCharSequence(
                        android.app.Notification.EXTRA_TITLE));
                if (!t.startsWith("考试提醒")) continue;
                seen = sbn.getId();
                sb.append("notification: shown id=").append(seen)
                        .append(" postedAt=").append(cn.ztu.campus.data.Times.format(
                                sbn.getNotification().when, "HH:mm:ss")).append('\n');
                sb.append("  title=").append(t).append('\n');
                sb.append("  text=").append(sbn.getNotification().extras.getCharSequence(
                        android.app.Notification.EXTRA_TEXT)).append('\n');
                sb.append("  bigText=").append(String.valueOf(sbn.getNotification().extras.getCharSequence(
                        android.app.Notification.EXTRA_BIG_TEXT)).replace('\n', '|')).append('\n');
                break;
            }
        }
        if (seen == 0) sb.append("notification: MISSING\n");

        cn.ztu.campus.data.Models.Exam soon = new cn.ztu.campus.data.Models.Exam(
                "selfcheck_soon", "高等数学(二)", "期末考试", 0L, "", "", "");
        cn.ztu.campus.reminder.ReminderHelper.cancel(app, soon);
        if (nm != null) nm.cancelAll();
        cn.ztu.campus.data.LocalStore store = new cn.ztu.campus.data.LocalStore(app);
        int backup = cn.ztu.campus.reminder.ReminderHelper.DEFAULT_LEAD_HOURS;
        try {
            backup = Integer.parseInt(store.getString("selfcheck_lead_backup",
                    String.valueOf(cn.ztu.campus.reminder.ReminderHelper.DEFAULT_LEAD_HOURS)).trim());
        } catch (Exception ignored) { }
        cn.ztu.campus.reminder.ReminderHelper.setLeadHours(app, backup);
        cn.ztu.campus.reminder.ReminderHelper.clearFiredForId(app, "selfcheck_soon");
        sb.append("cleaned: alarm cancelled, notification cleared, fired mark cleared, lead=")
                .append(cn.ztu.campus.reminder.ReminderHelper.leadHours(app)).append('\n');
        return sb.toString();
    }

    /**
     * mode=reminderdedupe：把「提前量已过 → 5 秒后补弹」这条路径单独拎出来验证去重。
     * 判定靠 PendingIntent 是否真的存在（FLAG_NO_CREATE），不靠日志。
     */
    private static String reminderDedupe(Context app) {
        StringBuilder sb = new StringBuilder("reminderdedupe\n");
        String id = "selfcheck_dedupe";
        long at = System.currentTimeMillis() + 3600L * 1000L;
        cn.ztu.campus.data.Models.Exam exam = new cn.ztu.campus.data.Models.Exam(
                id, "高等数学(二)", "期末考试", at, "新校区 韶华楼101", "", "");
        cn.ztu.campus.reminder.ReminderHelper.clearFiredForId(app, id);
        long trigger = cn.ztu.campus.reminder.ReminderHelper.triggerTimeFor(app, exam);
        sb.append("lead=").append(cn.ztu.campus.reminder.ReminderHelper.leadHours(app))
                .append("min triggerPast=").append(trigger <= System.currentTimeMillis()).append('\n');
        cn.ztu.campus.reminder.ReminderHelper.schedule(app, exam);
        // 用返回值判定「这一次有没有真的排上」，不能看 PendingIntent 是否存在（cancel 后仍查得到）。
        boolean armedFirst = cn.ztu.campus.reminder.ReminderHelper.schedule(app, exam);
        cn.ztu.campus.reminder.ReminderHelper.cancel(app, exam);
        // 模拟闹钟已经响过：receiver 会写这个标记，这里直接写同一条。
        cn.ztu.campus.reminder.ReminderHelper.markFired(app, id, at,
                cn.ztu.campus.reminder.ReminderHelper.leadHours(app));
        sb.append("fired marked=")
                .append(cn.ztu.campus.reminder.ReminderHelper.alreadyFired(app, exam)).append('\n');
        // 这就是「再打开一次 App」时走的路径：应当因为已弹过而不重排。
        boolean armedAfterFired = cn.ztu.campus.reminder.ReminderHelper.schedule(app, exam);
        sb.append("schedule#1=").append(armedFirst)
                .append(" schedule#2(已弹过)=").append(armedAfterFired).append('\n');
        sb.append("verdict=").append(armedFirst && !armedAfterFired ? "PASS" : "FAIL")
                .append("（应 #1=true、#2=false）\n");
        cn.ztu.campus.reminder.ReminderHelper.cancel(app, exam);
        cn.ztu.campus.reminder.ReminderHelper.clearFiredForId(app, id);
        return sb.toString();
    }

    /**
     * mode=gradefilter（B-5）：验证年级过滤在学期/身份变化时清空，且 UI 有过滤说明。
     * 用真实偏好里的年级字典 + 策略类的纯逻辑，不改任何数据。
     */
    private static String gradeFilter(Context app) {
        StringBuilder sb = new StringBuilder("gradefilter\n");
        cn.ztu.campus.data.Repository repo = new cn.ztu.campus.data.Repository(app);
        java.util.List<String[]> years = repo.gradeYears();
        sb.append("gradeYears=").append(years.size()).append('\n');
        String semester = repo.currentSemesterKey();
        String c1 = cn.ztu.campus.data.GradeFilterPolicy.context("202500000001", "教务", true, semester);
        String cSwitch = cn.ztu.campus.data.GradeFilterPolicy.context("202500000001", "教务", true, "2025-2026-1");
        String cLogout = cn.ztu.campus.data.GradeFilterPolicy.context("202500000001", "教务", false, semester);
        sb.append("切学期应清空=")
          .append(cn.ztu.campus.data.GradeFilterPolicy.shouldReset(c1, cSwitch, "2026")).append('\n');
        sb.append("退出登录应清空=")
          .append(cn.ztu.campus.data.GradeFilterPolicy.shouldReset(c1, cLogout, "2026")).append('\n');
        sb.append("同上下文保留=")
          .append(!cn.ztu.campus.data.GradeFilterPolicy.shouldReset(c1, c1, "2026")).append('\n');
        String name = years.isEmpty() ? "大一" : years.get(0)[0];
        sb.append("过滤态副标题=")
          .append(cn.ztu.campus.data.GradeFilterPolicy.caption(name, "2026")).append('\n');
        boolean pass = cn.ztu.campus.data.GradeFilterPolicy.shouldReset(c1, cSwitch, "2026")
                && cn.ztu.campus.data.GradeFilterPolicy.shouldReset(c1, cLogout, "2026")
                && !cn.ztu.campus.data.GradeFilterPolicy.shouldReset(c1, c1, "2026");
        sb.append("verdict=").append(pass ? "PASS" : "FAIL").append('\n');
        return sb.toString();
    }

    /**
     * mode=newsbucket（B-1/B-7）：纯数据层验证「按 tab 取，空就空态；全局桶只读不写」。
     * 造两个 tab，写入 tab A 一条、tab B 不写；断言 cachedFor(B) 为空且 displayFor 不回退全局。
     * 不联网、不改真实消息内容，结束时恢复原 prefs。
     */
    private static String newsBucket(Context app) {
        StringBuilder sb = new StringBuilder("newsbucket\n");
        android.content.SharedPreferences c =
                app.getSharedPreferences("remote_cache", android.content.Context.MODE_PRIVATE);
        String oldTabs = c.getString("newsTabs", "");
        String oldCur = c.getString("newsCurrentTab", "");
        String oldA = c.getString("news_A", "");
        String oldB = c.getString("news_B", "");
        String oldGlobal = c.getString("news", "");
        try {
            c.edit().putString("newsTabs", "A|测试tabA;B|测试tabB")
                    .putString("newsCurrentTab", "B")
                    .putString("news_A", "[{\"id\":\"a1\",\"title\":\"tabA的快讯\"}]")
                    .remove("news_B")
                    .putString("news", "[{\"id\":\"ghost\",\"title\":\"旧全局桶\"}]")
                    .apply();
            cn.ztu.campus.data.NewsSource s = new cn.ztu.campus.data.NewsSource(app);
            java.util.List<cn.ztu.campus.data.Models.News> a = s.cachedFor("A");
            java.util.List<cn.ztu.campus.data.Models.News> b = s.cachedFor("B");
            java.util.List<cn.ztu.campus.data.Models.News> shown =
                    cn.ztu.campus.data.NewsBucketPolicy.displayFor(b);
            sb.append("cachedFor(A)=").append(a.size())
              .append(" cachedFor(B)=").append(b.size())
              .append(" displayFor(B)=").append(shown.size()).append('\n');
            sb.append("旧逻辑回退全局会显示=").append(s.cached().size()).append(" 条（修复后不应采用）\n");
            sb.append("空桶不串台=").append(a.size() == 1 && shown.isEmpty() ? "PASS" : "FAIL").append('\n');
            // B-7：sync 不再写全局桶——策略层面 displayFor 永不读全局，迁移只读一次。
            sb.append("B-7 全局桶只读迁移: needsMigration(已迁移=true)=")
              .append(cn.ztu.campus.data.NewsBucketPolicy.needsMigration(true, true, true)).append('\n');
        } finally {
            c.edit().putString("newsTabs", oldTabs).putString("newsCurrentTab", oldCur)
                    .putString("news_A", oldA).putString("news_B", oldB)
                    .putString("news", oldGlobal).apply();
        }
        return sb.toString();
    }

    /**
     * mode=remindercopy（B-8）：用同一场「提前量已过、已弹过」的考试，
     * 断言 schedule() 第二次返回 false，文案应走「不会重复提醒」分支。
     */
    private static String reminderCopy(Context app) {
        StringBuilder sb = new StringBuilder("remindercopy\n");
        String id = "selfcheck_copy";
        long at = System.currentTimeMillis() + 3600L * 1000L;
        cn.ztu.campus.data.Models.Exam exam = new cn.ztu.campus.data.Models.Exam(
                id, "高等数学(二)", "期末考试", at, "新校区 韶华楼101", "", "");
        cn.ztu.campus.reminder.ReminderHelper.clearFiredForId(app, id);
        boolean first = cn.ztu.campus.reminder.ReminderHelper.schedule(app, exam);
        cn.ztu.campus.reminder.ReminderHelper.markFired(app, id, at,
                cn.ztu.campus.reminder.ReminderHelper.leadHours(app));
        boolean second = cn.ztu.campus.reminder.ReminderHelper.schedule(app, exam);
        sb.append("schedule#1=").append(first).append(" schedule#2(已弹过)=").append(second).append('\n');
        String copy = !second ? "该提醒已触发过或考试已结束，不会重复提醒" : "提醒将在几秒后触发";
        sb.append("文案(second)=").append(copy).append('\n');
        sb.append("verdict=").append(first && !second ? "PASS" : "FAIL").append('\n');
        cn.ztu.campus.reminder.ReminderHelper.cancel(app, exam);
        cn.ztu.campus.reminder.ReminderHelper.clearFiredForId(app, id);
        return sb.toString();
    }

    /**
     * mode=shareprobe：把课表 .ics 用「生产同一份」ShareIntent 组装，显式投递给探针 App。
     * 探针（独立包 cn.ztu.shareprobe）会把 type / ClipData / 实际读到的字节数与内容写进它自己的外部目录，
     * 这样才真正验证「EXTRA_STREAM + ClipData + 授权」这条链在跨进程时成立。
     */
    private static String shareProbe(Context app) {
        StringBuilder sb = new StringBuilder("shareprobe\n");
        Repository repo = new Repository(app);
        java.util.List<cn.ztu.campus.data.Models.Course> courses = repo.getCourses(app);
        java.util.Date start = cn.ztu.campus.data.Exporter.parseDate(repo.termStartText());
        if (start == null) start = cn.ztu.campus.data.Exporter.parseDate("2026-09-01");
        String ics = cn.ztu.campus.data.Exporter.toIcs(courses, start,
                repo.semesterLabel(repo.currentSemesterKey()));
        File dir = new File(app.getCacheDir(), "share");
        if (!dir.exists()) dir.mkdirs();
        File file = new File(dir, "schedule.ics");
        try (FileOutputStream fos = new FileOutputStream(file)) {
            fos.write(ics.getBytes(StandardCharsets.UTF_8));
        } catch (Exception exc) {
            sb.append("write file failed: ").append(exc).append('\n');
            return sb.toString();
        }
        sb.append("courses=").append(courses.size())
          .append(" ics bytes=").append(file.length()).append('\n');
        // 折行自检：最长物理行必须 <= 75 八位组
        int maxOctets = 0;
        for (String line : ics.split("\r\n", -1)) {
            int octets = line.getBytes(StandardCharsets.UTF_8).length;
            if (octets > maxOctets) maxOctets = octets;
        }
        sb.append("ics max line octets=").append(maxOctets).append("（应 <= 75）\n");

        Intent share = cn.ztu.campus.data.ShareIntent.forFile(app, file, "text/calendar", "昭院通课表");
        sb.append("intent type=").append(share.getType())
          .append(" flags=0x").append(Integer.toHexString(share.getFlags()))
          .append(" clipData=").append(share.getClipData() == null ? "null"
                  : share.getClipData().getItemAt(0).getUri()).append('\n');
        share.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        share.setComponent(new android.content.ComponentName(
                "cn.ztu.shareprobe", "cn.ztu.shareprobe.ShareProbeActivity"));
        try {
            app.startActivity(share);
            sb.append("dispatched to cn.ztu.shareprobe/.ShareProbeActivity\n");
        } catch (Exception exc) {
            sb.append("dispatch failed: ").append(exc).append('\n');
        }
        return sb.toString();
    }

    private static String readFile(File file) {
        if (file == null || !file.exists()) return "";
        try {
            byte[] buf = java.nio.file.Files.readAllBytes(file.toPath());
            return new String(buf, StandardCharsets.UTF_8);
        } catch (Exception exc) {
            return "";
        }
    }

    private static String trim(String value, int max) {
        if (value == null) return "(null)";
        return value.length() <= max ? value : value.substring(0, max) + "…";
    }

    /** 诊断辅助：打印 JSON 结构（顶层 key、数组长度、首条样本）。 */
    private static void dumpStructure(StringBuilder out, String data) {
        if (data == null || data.isEmpty()) { out.append("  (empty)\n"); return; }
        try {
            org.json.JSONObject o = new org.json.JSONObject(data);
            java.util.Iterator<String> it = o.keys();
            while (it.hasNext()) {
                String k = it.next();
                Object v = o.opt(k);
                if (v instanceof org.json.JSONArray) {
                    org.json.JSONArray a = (org.json.JSONArray) v;
                    out.append("  ").append(k).append(": array[").append(a.length()).append("]\n");
                    if (a.length() > 0) {
                        String s0 = String.valueOf(a.opt(0));
                        out.append("    [0]=").append(s0.length() > 400 ? s0.substring(0, 400) : s0).append('\n');
                    }
                } else if (v instanceof org.json.JSONObject) {
                    out.append("  ").append(k).append(": object -> ");
                    org.json.JSONObject sub = (org.json.JSONObject) v;
                    java.util.Iterator<String> it2 = sub.keys();
                    while (it2.hasNext()) out.append(it2.next()).append(' ');
                    out.append('\n');
                } else {
                    out.append("  ").append(k).append(": ").append(String.valueOf(v)).append('\n');
                }
            }
        } catch (Exception e) {
            out.append("  not-json head=").append(data.length() > 300 ? data.substring(0, 300) : data).append('\n');
        }
    }
}
