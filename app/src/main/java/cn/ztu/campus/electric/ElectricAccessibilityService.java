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
    /** 本轮已经见过的事件类型。用于证明钉钉到底抛了哪些类型，而不是靠猜。 */
    private final java.util.HashSet<Integer> seenTypes = new java.util.HashSet<>();

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        store = new ElectricReadingStore(this);
        // 连上就落一行，用户「以为开了其实没开」时这一行就是证据
        ElectricReadDiagnostics.session(this, "service connected");
        ElectricReadDiagnostics.append(this, "CONFIG", configSnapshot());
    }

    /**
     * 运行期无障碍配置快照。
     *
     * <p>XML 里写了 flag 不等于运行时生效：ROM 可能忽略、旧包可能没带新配置。
     * 这里把系统实际交给服务的 {@code AccessibilityServiceInfo} 打出来，
     * 直接排除「配置没生效」这一类误判。
     */
    private String configSnapshot() {
        try {
            android.accessibilityservice.AccessibilityServiceInfo info = getServiceInfo();
            if (info == null) return "serviceInfo=null";
            StringBuilder sb = new StringBuilder();
            sb.append("flags=0x").append(Integer.toHexString(info.flags));
            sb.append(" eventTypes=0x").append(Integer.toHexString(info.eventTypes));
            sb.append(" timeout=").append(info.notificationTimeout);
            sb.append(" retrieveWindows=")
                    .append((info.flags & android.accessibilityservice.AccessibilityServiceInfo
                            .FLAG_RETRIEVE_INTERACTIVE_WINDOWS) != 0);
            sb.append(" includeNotImportant=")
                    .append((info.flags & android.accessibilityservice.AccessibilityServiceInfo
                            .FLAG_INCLUDE_NOT_IMPORTANT_VIEWS) != 0);
            if (info.packageNames != null && info.packageNames.length > 0) {
                sb.append(" packages=");
                for (String n : info.packageNames) sb.append(n).append(',');
            }
            return sb.toString();
        } catch (Exception exc) {
            return "serviceInfo exc=" + exc.getClass().getSimpleName();
        }
    }

    @Override
    public boolean onUnbind(android.content.Intent intent) {
        ElectricReadDiagnostics.session(this, "service unbound");
        return super.onUnbind(intent);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || store == null) return;

        // 不额外加「应用内开关」：用户在系统设置里勾选本服务，本身就是明确的同意。
        // 多一个开关只会让用户多一步、还可能忘了开而误以为功能坏了。

        CharSequence pkg = event.getPackageName();
        if (pkg == null || !DINGTALK_PACKAGE.contentEquals(pkg)) return;

        int type = event.getEventType();
        boolean handled = type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                || type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
                || type == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED;
        if (!handled) {
            // 配置已放到 typeAllMask：别的类型也照实记一笔（每型只记一次），
            // 这样才能区分「钉钉什么都不抛」和「抛的是我们没订阅的类型」。
            if (seenTypes.add(type)) {
                ElectricReadDiagnostics.append(this, "TYPE",
                        "type=" + type + " class="
                                + (event.getClassName() == null ? "" : event.getClassName())
                                + " (未参与解析)");
            }
            return;
        }

        long now = System.currentTimeMillis();
        if (event.getWindowId() == lastWindowId && now - lastHandledAt < DEBOUNCE_MS) {
            return;
        }

        // 关键：遍历【所有】窗口，而不只是 active window。
        // 钉钉的电费页是 H5，可能渲染在子窗口或独立 WebView 里，
        // 只用 getRootInActiveWindow() 会拿不到内容（这是上一版读不到数据的主因之一）。
        Roots roots = collectRoots();
        ElectricReadDiagnostics.windows(this, roots.summaries, roots.viaWindows);
        if (roots.nodes.isEmpty()) {
            ElectricReadDiagnostics.append(this, "NOROOT",
                    "getWindows 与 getRootInActiveWindow 都没拿到根节点");
            return;
        }

        try {
            List<String> texts = new ArrayList<>();
            int nodeCount = 0;
            for (int i = 0; i < roots.nodes.size(); i++) {
                AccessibilityNodeInfo root = roots.nodes.get(i);
                int before = texts.size();
                nodeCount += collect(root, texts, 0);
                // 主动搜索：即便内容被折叠/未触发文本变化事件，也能按关键词捞出来
                searchByKeyword(root, texts, "余额");
                searchByKeyword(root, texts, "电量");
                searchByKeyword(root, texts, "电费");
                searchByKeyword(root, texts, "元");
                ElectricReadDiagnostics.append(this, "ROOT",
                        "i=" + i + " texts=" + (texts.size() - before)
                                + " cls=" + safeText(root.getClassName())
                                + " pkg=" + safeText(root.getPackageName()));
            }

            List<String> cleaned = ElectricScreenParser.clean(texts);
            boolean looksOk = ElectricScreenParser.looksLikeElectricPage(cleaned);

            ElectricReadDiagnostics.event(this, type,
                    event.getClassName() == null ? "" : event.getClassName().toString(),
                    nodeCount, cleaned.size());
            ElectricReadDiagnostics.snippets(this, cleaned, looksOk);

            if (!looksOk) {
                // 之前这里静默 return，导致「判定不通过」和「服务崩了」在日志上长得一样
                ElectricReadDiagnostics.skipped(this, "不像电费页：有 " + cleaned.size() + " 条文本，未命中关键词+单位");
                ElectricReadDiagnostics.outcome(this, false, null);
                return;
            }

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
            for (AccessibilityNodeInfo root : roots.nodes) {
                try {
                    root.recycle();
                } catch (Exception ignored) {
                }
            }
        }
    }

    /** 一次抓取的根节点集合，附带逐窗口的现场描述。 */
    private static final class Roots {
        final List<AccessibilityNodeInfo> nodes = new ArrayList<>();
        final List<String> summaries = new ArrayList<>();
        boolean viaWindows;
    }

    /**
     * 收集所有可交互窗口的根节点。
     *
     * <p>依赖配置里的 {@code flagRetrieveInteractiveWindows}；没有那个 flag 时
     * {@code getWindows()} 会返回空，此时退回 {@code getRootInActiveWindow()}。
     *
     * <p>每个窗口都记一行（类型/层级/根节点包名与类名），因为「窗口在但里面是空的」
     * 和「窗口根本不存在」是两种完全不同的故障，改法不同。
     */
    private Roots collectRoots() {
        Roots out = new Roots();
        try {
            List<android.view.accessibility.AccessibilityWindowInfo> windows = getWindows();
            if (windows != null) {
                for (int i = 0; i < windows.size(); i++) {
                    android.view.accessibility.AccessibilityWindowInfo w = windows.get(i);
                    if (w == null) continue;
                    AccessibilityNodeInfo r = w.getRoot();
                    String head = "idx=" + i + " type=" + w.getType() + " layer=" + w.getLayer();
                    if (r == null) {
                        out.summaries.add(head + " root=null");
                        continue;
                    }
                    out.nodes.add(r);
                    out.summaries.add(head
                            + " pkg=" + safeText(r.getPackageName())
                            + " cls=" + safeText(r.getClassName())
                            + " children=" + r.getChildCount());
                }
            }
        } catch (Exception ignored) {
            // 部分 ROM 上 getWindows 可能受限
        }
        if (!out.nodes.isEmpty()) {
            out.viaWindows = true;
            return out;
        }
        AccessibilityNodeInfo r = getRootInActiveWindow();
        if (r != null) {
            out.nodes.add(r);
            out.summaries.add("active pkg=" + safeText(r.getPackageName())
                    + " cls=" + safeText(r.getClassName())
                    + " children=" + r.getChildCount());
        }
        return out;
    }

    private static String safeText(CharSequence value) {
        return value == null ? "null" : value.toString();
    }

    /**
     * 按关键词主动搜索节点文本。
     *
     * <p>比被动等事件可靠：WebView 里的文本有时不会触发
     * {@code TYPE_WINDOW_CONTENT_CHANGED}，或者触发时内容还没渲染完。
     * 主动搜索能直接命中。
     *
     * <p>同时取父节点的文本——常见布局是「标签」和「数值」在同一个父容器下，
     * 只取命中节点会漏掉数值。
     */
    private void searchByKeyword(AccessibilityNodeInfo root, List<String> out, String keyword) {
        try {
            List<AccessibilityNodeInfo> hits = root.findAccessibilityNodeInfosByText(keyword);
            if (hits == null) return;
            for (AccessibilityNodeInfo node : hits) {
                if (node == null) continue;
                CharSequence text = node.getText();
                if (text != null && text.length() > 0) addUnique(out, text.toString());
                CharSequence desc = node.getContentDescription();
                if (desc != null && desc.length() > 0) addUnique(out, desc.toString());

                AccessibilityNodeInfo parent = node.getParent();
                if (parent != null) {
                    try {
                        CharSequence pt = parent.getText();
                        if (pt != null && pt.length() > 0) addUnique(out, pt.toString());
                        // 父容器的直接子节点也扫一遍，数值往往在同级
                        int n = parent.getChildCount();
                        for (int i = 0; i < n && i < 8; i++) {
                            AccessibilityNodeInfo sib = parent.getChild(i);
                            if (sib == null) continue;
                            try {
                                CharSequence st = sib.getText();
                                if (st != null && st.length() > 0) addUnique(out, st.toString());
                            } finally {
                                try {
                                    sib.recycle();
                                } catch (Exception ignored) {
                                }
                            }
                        }
                    } finally {
                        try {
                            parent.recycle();
                        } catch (Exception ignored) {
                        }
                    }
                }
            }
        } catch (Exception ignored) {
            // 搜索失败不影响已收集的文本
        }
    }

    private static void addUnique(List<String> list, String value) {
        if (value == null) return;
        String v = value.trim();
        if (v.isEmpty()) return;
        if (!list.contains(v)) list.add(v);
    }

    /**
     * 递归收集节点文本，返回遍历到的节点数。
     *
     * <p>返回节点数是为了把「一个节点都没有」（钉钉没暴露内容）和
     * 「有节点但都没有文字」区分开——诊断表里这两行的处置完全不同。
     */
    private int collect(AccessibilityNodeInfo node, List<String> out, int depth) {
        if (node == null || depth > 40) return 0;
        int count = 1;
        CharSequence text = node.getText();
        if (text != null && text.length() > 0) {
            out.add(text.toString());
        }
        CharSequence desc = node.getContentDescription();
        if (desc != null && desc.length() > 0) {
            out.add(desc.toString());
        }
        int childCount = node.getChildCount();
        for (int i = 0; i < childCount; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            try {
                count += collect(child, out, depth + 1);
            } finally {
                try {
                    child.recycle();
                } catch (Exception ignored) {
                }
            }
        }
        return count;
    }

    @Override
    public void onInterrupt() {
        // 无需处理：本服务不主动打断任何操作
    }
}
