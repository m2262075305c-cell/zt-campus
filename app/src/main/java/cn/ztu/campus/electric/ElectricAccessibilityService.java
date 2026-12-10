package cn.ztu.campus.electric;

import android.accessibilityservice.AccessibilityService;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayList;
import java.util.List;

/**
 * 电费余额自动读取（无障碍服务）。
 *
 * <p><b>为什么要有这个服务</b>：电费接口只认钉钉免登身份，而钉钉的登录态存在它
 * 自己 WebView 的私有存储里，App 读不到。让用户开 USB 调试、chrome://inspect、
 * 复制 token —— 那不是给普通用户用的。
 *
 * <p>所以改用读屏：用户在钉钉里打开电费页，本服务读取屏幕上的文字，
 * 解析出余额。用户只需在系统设置里授权一次，之后全自动。
 *
 * <p><b>安全边界（重要）</b>：
 * <ul>
 *   <li><b>只读不写</b>：全程不调用 {@code performAction}，不点击、不滑动、不输入。
 *       服务没有任何能力改变钉钉里的任何状态。</li>
 *   <li><b>只认钉钉的包名</b>：其它应用的事件直接忽略，不收集。</li>
 *   <li><b>只认电费页</b>：靠 {@link ElectricScreenParser#looksLikeElectricPage}
 *       判断，不像电费页就丢弃，不保存任何其它页面内容。</li>
 *   <li><b>不落敏感信息</b>：只保存识别出的余额/电量/房间，不保存整页文本。</li>
 * </ul>
 *
 * <p><b>已知不确定</b>：钉钉的 WebView 是否把 DOM 文本完整暴露到无障碍树，
 * 取决于钉钉实现。这一点无法在没有真实钉钉设备的情况下验证。
 * 若读不到，服务会安静地不产生结果，不会报错或崩溃。
 */
public final class ElectricAccessibilityService extends AccessibilityService {

    /** 钉钉的包名。 */
    private static final String DINGTALK_PACKAGE = "com.alibaba.android.rimet";

    /** 同一窗口的事件去抖间隔，避免滚动时反复解析。 */
    private static final long DEBOUNCE_MS = 800L;

    private ElectricReadingStore store;
    private long lastHandledAt;
    private int lastWindowId = -1;

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        store = new ElectricReadingStore(this);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || store == null) return;

        // 不额外加「应用内开关」：用户在系统设置里勾选本服务，本身就是明确的同意。
        // 多一个开关只会让用户多一步、还可能忘了开而误以为功能坏了。

        CharSequence pkg = event.getPackageName();
        if (pkg == null || !DINGTALK_PACKAGE.contentEquals(pkg)) return;

        int type = event.getEventType();
        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                && type != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            return;
        }

        long now = System.currentTimeMillis();
        if (event.getWindowId() == lastWindowId && now - lastHandledAt < DEBOUNCE_MS) {
            return;
        }

        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) {
            ElectricReadDiagnostics.append(this, "NOROOT",
                    "getRootInActiveWindow 返回 null");
            return;
        }

        try {
            List<String> texts = new ArrayList<>();
            collect(root, texts, 0);

            List<String> cleaned = ElectricScreenParser.clean(texts);
            boolean looksOk = ElectricScreenParser.looksLikeElectricPage(cleaned);

            // 落诊断：每次事件都记，用来判断「文字到底有没有暴露」
            ElectricReadDiagnostics.event(this, type,
                    event.getClassName() == null ? "" : event.getClassName().toString(),
                    texts.size(), cleaned.size());
            ElectricReadDiagnostics.snippets(this, cleaned);

            // 只有「像电费页」才记完整判定，避免刷屏
            if (!looksOk) return;

            ElectricScreenParser.Result result = ElectricScreenParser.parse(cleaned);
            ElectricReadDiagnostics.outcome(this, true, result);
            if (!result.hasAnything()) return;

            lastWindowId = event.getWindowId();
            lastHandledAt = now;
            store.save(result.balance, result.battery, result.room);
        } catch (Exception exc) {
            // 无障碍树在页面切换时可能瞬时失效，忽略即可，不能让服务崩
            ElectricReadDiagnostics.append(this, "EXC",
                    exc.getClass().getSimpleName() + ": " + exc.getMessage());
        } finally {
            // root 由 getRootInActiveWindow 返回，调用方需释放
            try {
                root.recycle();
            } catch (Exception ignored) {
            }
        }
    }

    /** 递归收集节点文本。设深度上限，避免极端页面导致递归过深。 */
    private void collect(AccessibilityNodeInfo node, List<String> out, int depth) {
        if (node == null || depth > 40) return;
        CharSequence text = node.getText();
        if (text != null && text.length() > 0) {
            out.add(text.toString());
        }
        CharSequence desc = node.getContentDescription();
        if (desc != null && desc.length() > 0) {
            out.add(desc.toString());
        }
        int count = node.getChildCount();
        for (int i = 0; i < count; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            try {
                collect(child, out, depth + 1);
            } finally {
                try {
                    child.recycle();
                } catch (Exception ignored) {
                }
            }
        }
    }

    @Override
    public void onInterrupt() {
        // 无需处理：本服务不主动打断任何操作
    }
}
