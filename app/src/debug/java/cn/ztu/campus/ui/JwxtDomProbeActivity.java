package cn.ztu.campus.ui;

import android.app.Activity;
import android.os.Bundle;
import android.util.Log;
import android.webkit.CookieManager;
import android.webkit.ValueCallback;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.io.File;
import java.io.FileOutputStream;

/**
 * 仅 debug：把一个教务页面加载进 WebView，等学校 JS 渲染完，再把渲染后的
 * DOM 结构 dump 到外部文件，供写原生解析器前分析用。
 *
 * <p>为什么需要它：实测教务那 9 个功能页的明细数据（分类学分树、评教列表、
 * 空教室结果等）都是页面 JS 通过 AJAX 拉取的，直接抓 HTML 里没有数据
 * （tbody 为空、treeview 为空）。必须让页面自己跑完 JS 才能看到真实结构。</p>
 *
 * <p>用法：
 * <pre>
 *   adb shell am start -n cn.ztu.campus/.ui.JwxtDomProbeActivity \
 *       --es path '/jwglxt/xspjgl/xspj_cxXspjIndex.html?gnmkdm=N401605&layout=default'
 *   # 等约 10 秒后
 *   adb pull /sdcard/Android/data/cn.ztu.campus/files/dom.json
 * </pre>
 * 输出的 JSON 含：url、body 文本前 4000 字、前 4 张表的每行单元格。</p>
 */
public class JwxtDomProbeActivity extends Activity {
    public static final String EXTRA_PATH = "path";
    private static final String TAG = "ZTC-DomProbe";

    private WebView web;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        String path = getIntent().getStringExtra(EXTRA_PATH);
        if (path == null) { finish(); return; }

        web = new WebView(this);
        setContentView(web);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);

        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView view, String url) {
                // 给页面 JS 留时间跑完 AJAX
                view.postDelayed(JwxtDomProbeActivity.this::dump, 6000);
            }
        });
        web.loadUrl("https://jwxt.ztu.edu.cn" + path);
    }

    private void dump() {
        String js =
            "(function(){"
          + "var out={};"
          + "out.url=location.href;"
          + "out.text=document.body.innerText.replace(/\\s+/g,' ').slice(0,4000);"
          + "var tables=document.querySelectorAll('table');"
          + "out.tables=[];"
          + "for(var i=0;i<tables.length && i<4;i++){"
          + "  var rows=tables[i].querySelectorAll('tr');"
          + "  var rs=[];"
          + "  for(var j=0;j<rows.length && j<25;j++){"
          + "    var cells=rows[j].querySelectorAll('th,td');"
          + "    var cs=[];"
          + "    for(var k=0;k<cells.length && k<10;k++){ cs.push(cells[k].innerText.trim()); }"
          + "    if(cs.join('').length>0) rs.push(cs);"
          + "  }"
          + "  out.tables.push(rs);"
          + "}"
          + "return JSON.stringify(out);"
          + "})()";
        web.evaluateJavascript(js, new ValueCallback<String>() {
            @Override public void onReceiveValue(String value) {
                try {
                    File f = new File(getExternalFilesDir(null), "dom.json");
                    FileOutputStream fo = new FileOutputStream(f, false);
                    fo.write(value.getBytes("UTF-8"));
                    fo.close();
                    Log.i(TAG, "dumped bytes=" + f.length());
                } catch (Exception e) {
                    Log.w(TAG, "dump fail " + e.getMessage());
                }
                finish();
            }
        });
    }

    @Override protected void onDestroy() {
        if (web != null) { web.destroy(); web = null; }
        super.onDestroy();
    }
}
