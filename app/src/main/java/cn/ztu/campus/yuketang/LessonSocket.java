package cn.ztu.campus.yuketang;

import org.json.JSONArray;
import org.json.JSONObject;
import org.java_websocket.client.WebSocketClient;
import org.java_websocket.drafts.Draft_6455;
import org.java_websocket.handshake.ServerHandshake;

import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import cn.ztu.campus.security.SecureStrings;

/**
 * 课堂实时监听。
 *
 * <p>连上 {@code wss://{domain}/wsapp/}，发 {@code role=student} 的 hello，
 * 之后持续收事件。这是「上课期间」才建立的连接，下课要主动断开，
 * 不能常驻——既耗电也会被国产 ROM 杀进程。
 *
 * <p>事件表（服务端下发的 {@code op}）：
 * <table>
 *   <tr><td>hello / fetchtimeline</td><td>首包，带 timeline（历史课件列表）</td></tr>
 *   <tr><td>showpresentation / presentationupdated / presentationcreated / showfinished</td>
 *       <td>换课件</td></tr>
 *   <tr><td>slidenav</td><td>老师翻页</td></tr>
 *   <tr><td>unlockproblem</td><td><b>发题了</b>，这是答题的唯一触发点</td></tr>
 *   <tr><td>extendtime</td><td>延长答题时间，可重答</td></tr>
 * </table>
 */
public final class LessonSocket implements AutoCloseable {

    /** 事件回调。全部在 WebSocket 读线程上串行调用，实现方不要做长耗时操作。 */
    public interface Listener {
        /** 课件变化。presentationId 可能为空（还没拿到课件）。 */
        void onPresentation(String presentationId, int pageIndex);

        /** 老师发题。 */
        void onProblemUnlocked(long problemId, String presentationId, int pageIndex,
                               boolean isExtend);

        /** 连接关闭或出错。 */
        void onDisconnected(String reason);

        /** 连接建立。 */
        default void onConnected() {
        }

        /** 原始消息，调试用。 */
        default void onRaw(JSONObject message) {
        }
    }

    private final YuketangHttp http;
    private final YklLesson lesson;
    private final Listener listener;

    private volatile WebSocketClient socket;
    private volatile String presentationId = "";
    private volatile int pageIndex = 0;
    private volatile boolean closing;
    private final AtomicBoolean disconnectNotified = new AtomicBoolean();

    public LessonSocket(YuketangHttp http, YklLesson lesson, Listener listener) {
        this.http = http;
        this.lesson = lesson;
        this.listener = listener;
    }

    public String presentationId() {
        return presentationId;
    }

    public int pageIndex() {
        return pageIndex;
    }

    public boolean isConnected() {
        WebSocketClient ws = socket;
        return ws != null && ws.isOpen() && !closing;
    }

    /** 建立课堂连接。阻塞握手，应在工作线程调用。 */
    public void connect() {
        if (!lesson.isSignedIn()) {
            listener.onDisconnected("未签到，无法连接课堂");
            return;
        }
        URI uri = URI.create("wss://" + http.domain() + SecureStrings.s(61));
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("User-Agent", YuketangProtocol.UA);
        headers.put("Origin", "https://" + http.domain());

        final WebSocketClient ws = new WebSocketClient(uri, new Draft_6455(), headers, 15000) {
            @Override
            public void onOpen(ServerHandshake handshake) {
                JSONObject hello = new JSONObject();
                try {
                    hello.put("op", "hello");
                    hello.put("userid", lesson.identityId);
                    hello.put("role", "student");
                    hello.put("auth", lesson.lessonToken);
                    hello.put("lessonid", lesson.lessonId);
                    send(hello.toString());
                } catch (Exception ignored) {
                    notifyDisconnected("课堂 hello 发送失败");
                    return;
                }
                if (!closing) listener.onConnected();
            }

            @Override
            public void onMessage(String text) {
                handleMessage(text);
            }

            @Override
            public void onClose(int code, String reason, boolean remote) {
                if (closing) return;
                notifyDisconnected(reason == null || reason.isEmpty()
                        ? "连接已关闭（" + code + "）" : reason);
            }

            @Override
            public void onError(Exception exc) {
                if (closing) return;
                notifyDisconnected("连接失败：" + (exc == null
                        ? "未知错误" : exc.getClass().getSimpleName()));
            }
        };
        ws.setConnectionLostTimeout(90);
        this.socket = ws;
        try {
            boolean connected = ws.connectBlocking(15, TimeUnit.SECONDS);
            if (!connected) notifyDisconnected("连接失败：握手超时");
        } catch (InterruptedException exc) {
            Thread.currentThread().interrupt();
            notifyDisconnected("连接已中断");
        } catch (Exception exc) {
            notifyDisconnected("连接失败：" + exc.getClass().getSimpleName());
        }
    }

    /** 发送心跳，保持连接活着的低成本方式。 */
    public void ping() {
        WebSocketClient ws = socket;
        if (ws != null && ws.isOpen() && !closing) {
            try {
                ws.sendPing();
            } catch (RuntimeException ignored) {
                // 心跳失败交给连接丢失超时处理
            }
        }
    }

    @Override
    public void close() {
        if (closing) return;
        closing = true;
        WebSocketClient ws = socket;
        socket = null;
        if (ws != null) ws.close();
    }

    private void notifyDisconnected(String reason) {
        if (!closing && disconnectNotified.compareAndSet(false, true)) {
            listener.onDisconnected(reason);
        }
    }

    // ------------------------------------------------------------------

    void handleMessage(String text) {
        JSONObject msg;
        try {
            msg = new JSONObject(text);
        } catch (Exception exc) {
            return;
        }
        listener.onRaw(msg);

        String op = msg.optString("op", "");
        if (op.isEmpty()) return;

        switch (op) {
            case "hello":
            case "fetchtimeline": {
                String fromTimeline = presentationFromTimeline(msg);
                if (!fromTimeline.isEmpty()) presentationId = fromTimeline;
                String direct = msg.optString("presentation", "");
                if (!direct.isEmpty() && !"null".equals(direct)) presentationId = direct;
                pageIndex = msg.optInt("slideindex", pageIndex);
                listener.onPresentation(presentationId, pageIndex);
                break;
            }
            case "showpresentation":
            case "presentationupdated":
            case "presentationcreated":
            case "showfinished": {
                updateFromFields(msg);
                listener.onPresentation(presentationId, pageIndex);
                break;
            }
            case "slidenav": {
                JSONObject slide = msg.optJSONObject("slide");
                if (slide != null) {
                    String pres = slide.optString("pres", "");
                    if (!pres.isEmpty() && !"null".equals(pres)) presentationId = pres;
                    pageIndex = slide.optInt("si", pageIndex);
                }
                listener.onPresentation(presentationId, pageIndex);
                break;
            }
            case "unlockproblem":
            case "extendtime": {
                JSONObject problem = msg.optJSONObject("problem");
                if (problem == null) break;
                updateFromFields(msg);
                String pres = problem.optString("pres", "");
                if (!pres.isEmpty() && !"null".equals(pres)) presentationId = pres;
                pageIndex = problem.optInt("si", pageIndex);
                long problemId = parseLong(problem.opt("prob"));
                if (problemId > 0) {
                    listener.onProblemUnlocked(problemId, presentationId, pageIndex,
                            "extendtime".equals(op));
                }
                break;
            }
            default:
                break;
        }
    }

    private void updateFromFields(JSONObject msg) {
        String pres = msg.optString("presentation", "");
        if (!pres.isEmpty() && !"null".equals(pres)) presentationId = pres;
        pageIndex = msg.optInt("slideindex", pageIndex);
    }

    /** 从 timeline 里取最后一个带 pres 的条目作为当前课件。 */
    private static String presentationFromTimeline(JSONObject msg) {
        JSONArray timeline = msg.optJSONArray("timeline");
        if (timeline == null) return "";
        for (int i = timeline.length() - 1; i >= 0; i--) {
            JSONObject item = timeline.optJSONObject(i);
            if (item == null) continue;
            String pres = item.optString("pres", "");
            if (!pres.isEmpty() && !"null".equals(pres)) return pres;
        }
        return "";
    }

    /** timeline 里出现过的所有课件 id，按出现顺序去重。 */
    public static List<String> presentationIds(JSONObject msg) {
        List<String> ids = new ArrayList<>();
        JSONArray timeline = msg.optJSONArray("timeline");
        if (timeline == null) return ids;
        for (int i = 0; i < timeline.length(); i++) {
            JSONObject item = timeline.optJSONObject(i);
            if (item == null) continue;
            String pres = item.optString("pres", "");
            if (!pres.isEmpty() && !"null".equals(pres) && !ids.contains(pres)) ids.add(pres);
        }
        return ids;
    }

    private static long parseLong(Object value) {
        if (value == null) return 0;
        if (value instanceof Number) return ((Number) value).longValue();
        try {
            return Long.parseLong(String.valueOf(value).trim());
        } catch (Exception exc) {
            return 0;
        }
    }
}
