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
 * 输出的 JSON 含：url、完整渲染后 DOM、全部表格、表单控件与脚本地址。</p>
 */
public class JwxtDomProbeActivity extends Activity {
    public static final String EXTRA_PATH = "path";
    /** 可选：页面稳定后点击一个 CSS 选择器，用于触发「查询」。 */
    public static final String EXTRA_CLICK = "click";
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
        // 登录页会留下一个 path=/ 的匿名同名 JSESSIONID；与真实会话一起发送时，
        // 学校会误判未登录。与正式 WebView 容器保持一致，加载前先清掉匿名 Cookie。
        CookieManager.getInstance().setCookie("https://jwxt.ztu.edu.cn",
                "JSESSIONID=; Max-Age=0; path=/");
        CookieManager.getInstance().flush();

        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView view, String url) {
                // 给页面 JS 留时间跑完 AJAX；查询页可先点击真实按钮，再等结果渲染。
                String click = getIntent().getStringExtra(EXTRA_CLICK);
                if (click == null || click.trim().isEmpty()) {
                    view.postDelayed(JwxtDomProbeActivity.this::dump, 6000);
                } else {
                    view.postDelayed(() -> {
                        String js = "(function(){var e=document.querySelector(" + jsonString(click)
                                + ");if(e){e.click();return true;}return false;})()";
                        view.evaluateJavascript(js, null);
                        view.postDelayed(JwxtDomProbeActivity.this::dump, 6000);
                    }, 4000);
                }
            }
        });
        web.loadUrl(path.startsWith("http") ? path : "https://jwxt.ztu.edu.cn" + path);
    }

    /** 把 CSS 选择器安全地放进 JS 字符串（探针参数只来自本机 adb）。 */
    private static String jsonString(String value) {
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    private void dump() {
        String js =
            "(function(){"
          + "var out={};"
          + "out.url=location.href;"
          + "out.text=document.body.innerText;"
          + "out.html=document.documentElement.outerHTML;"
          + "var tables=document.querySelectorAll('table');"
          + "out.tables=[];"
          + "for(var i=0;i<tables.length;i++){"
          + "  var rows=tables[i].querySelectorAll('tr');"
          + "  var rs=[];"
          + "  for(var j=0;j<rows.length;j++){"
          + "    var cells=rows[j].querySelectorAll('th,td');"
          + "    var cs=[];"
          + "    for(var k=0;k<cells.length;k++){ cs.push(cells[k].innerText.trim()); }"
          + "    if(cs.join('').length>0) rs.push(cs);"
          + "  }"
          + "  out.tables.push(rs);"
          + "}"
          + "out.fields=[];"
          + "var fields=document.querySelectorAll('input,select,textarea,button');"
          + "for(var i=0;i<fields.length;i++){var e=fields[i];"
          + "  var options=[];if(e.tagName==='SELECT'){for(var j=0;j<e.options.length;j++){"
          + "    options.push({value:e.options[j].value,text:e.options[j].text,selected:e.options[j].selected});}}"
          + "  out.fields.push({tag:e.tagName,type:e.type,id:e.id,name:e.name,value:e.value,"
          + "    text:e.innerText||'',placeholder:e.placeholder||'',options:options});}"
          + "out.scripts=[];var scripts=document.querySelectorAll('script[src]');"
          + "for(var i=0;i<scripts.length;i++){out.scripts.push(scripts[i].src);}"
          + "out.scriptTexts=[];"
          + "for(var i=0;i<scripts.length;i++){var src=scripts[i].src;"
          + "  if(src.indexOf('/jwglxt/js/comp/')>=0){try{var xhr=new XMLHttpRequest();"
          + "    xhr.open('GET',src,false);xhr.send(null);"
          + "    if(xhr.status===200){out.scriptTexts.push({url:src,text:xhr.responseText});}"
          + "  }catch(e){}}}"
          + "out.resources=[];var resources=performance.getEntriesByType('resource');"
          + "for(var i=0;i<resources.length;i++){out.resources.push(resources[i].name);}"
          + "out.links=[];var links=document.querySelectorAll('a[href]');"
          + "for(var i=0;i<links.length;i++){out.links.push({text:links[i].innerText.trim(),href:links[i].href});}"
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
