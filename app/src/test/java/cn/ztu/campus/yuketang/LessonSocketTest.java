package cn.ztu.campus.yuketang;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

import java.util.Arrays;

/** 传输层换成 Java-WebSocket 后，原课堂事件解析契约不变。 */
public class LessonSocketTest {

    @Test public void unlockProblemKeepsPayloadAndPage() {
        RecordingListener listener = new RecordingListener();
        LessonSocket socket = socket(listener);
        socket.handleMessage("{\"op\":\"unlockproblem\",\"presentation\":\"p1\","
                + "\"problem\":{\"prob\":\"12345\",\"pres\":\"p2\",\"si\":7}}");
        assertEquals(12345L, listener.problemId);
        assertEquals("p2", listener.presentationId);
        assertEquals(7, listener.pageIndex);
        assertFalse(listener.extended);
        assertEquals("p2", socket.presentationId());
        assertEquals(7, socket.pageIndex());
    }

    @Test public void extendTimeAndSlideNavigationStayDistinct() {
        RecordingListener listener = new RecordingListener();
        LessonSocket socket = socket(listener);
        socket.handleMessage("{\"op\":\"extendtime\",\"problem\":{\"prob\":88,\"pres\":\"p3\",\"si\":4}}");
        assertEquals(88L, listener.problemId);
        assertTrue(listener.extended);
        socket.handleMessage("{\"op\":\"slidenav\",\"slide\":{\"pres\":\"p4\",\"si\":9}}");
        assertEquals("p4", listener.presentationId);
        assertEquals(9, listener.pageIndex);
    }

    @Test public void timelineUsesLastPresentationAndIdsRemainOrdered() throws Exception {
        RecordingListener listener = new RecordingListener();
        LessonSocket socket = socket(listener);
        JSONObject message = new JSONObject("{\"op\":\"fetchtimeline\",\"slideindex\":3,"
                + "\"timeline\":[{\"pres\":\"a\"},{\"pres\":\"b\"},{\"pres\":\"a\"}]}");
        socket.handleMessage(message.toString());
        assertEquals("a", socket.presentationId());
        assertEquals(Arrays.asList("a", "b"), LessonSocket.presentationIds(message));
        assertEquals(3, socket.pageIndex());
    }

    private static LessonSocket socket(RecordingListener listener) {
        return new LessonSocket(new YuketangHttp("example.invalid"), new YklLesson(), listener);
    }

    private static final class RecordingListener implements LessonSocket.Listener {
        long problemId;
        String presentationId = "";
        int pageIndex;
        boolean extended;

        @Override public void onPresentation(String id, int page) {
            presentationId = id;
            pageIndex = page;
        }

        @Override public void onProblemUnlocked(long id, String presentation, int page,
                                                boolean isExtend) {
            problemId = id;
            presentationId = presentation;
            pageIndex = page;
            extended = isExtend;
        }

        @Override public void onDisconnected(String reason) { }
    }
}
