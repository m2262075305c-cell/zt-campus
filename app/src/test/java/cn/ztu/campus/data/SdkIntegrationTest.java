package cn.ztu.campus.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;

import org.java_websocket.drafts.Draft_6455;
import org.junit.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.StringReader;
import java.net.URI;

/**
 * 1.9.64 新增 SDK（Gson / Java-WebSocket / slf4j-api）接线回归测试。
 *
 * <p>三个 jar 随仓库分发在 app/libs，走 implementation files(...) 接入。
 * 本测试在纯 JVM 上验证：jar 在编译与测试类路径上可用、核心类可实例化、
 * 关键解析语义正确——保证「接线」本身不会因 Gradle/R8 配置漂移而悄悄失效。</p>
 *
 * <p>样例 JSON 取自雨课堂长江租户扫码登录的真实回包结构
 * （见 docs/YUKETANG.md 与《昭院通-雨课堂-可行性分析》）。</p>
 */
public class SdkIntegrationTest {

    /** 雨课堂 requestlogin 回包样例（字段为协议事实）。 */
    private static final String LOGIN_SAMPLE =
            "{\"op\":\"requestlogin\",\"loginid\":\"02f55a80-eb19-4b4f-aeae-cf7010703080\"," +
            "\"expire_seconds\":60,\"qrcode\":\"http://weixin.qq.com/q/021iq1UqCc92_17fsrxHc1\"," +
            "\"isReply\":true}";

    @Test
    public void gsonParsesYuketangLoginPacket() {
        JsonObject obj = JsonParser.parseString(LOGIN_SAMPLE).getAsJsonObject();
        assertEquals("requestlogin", obj.get("op").getAsString());
        assertEquals("02f55a80-eb19-4b4f-aeae-cf7010703080", obj.get("loginid").getAsString());
        assertEquals(60, obj.get("expire_seconds").getAsInt());
        assertTrue(obj.get("isReply").getAsBoolean());
    }

    @Test
    public void gsonRoundTripsModelFields() {
        // 模拟「雨课堂二维码票据」这类简单模型的序列化往返
        JsonObject in = new JsonObject();
        in.addProperty("ticket", "abc123");
        in.addProperty("expireSeconds", 60);
        String json = new Gson().toJson(in);
        JsonObject back = JsonParser.parseString(json).getAsJsonObject();
        assertEquals("abc123", back.get("ticket").getAsString());
        assertEquals(60, back.get("expireSeconds").getAsInt());
    }

    @Test
    public void gsonStreamingReadsNestedField() throws Exception {
        // 大 JSON 里只要一个深字段时走流式，不建整棵树
        String big = "{\"data\":{\"lesson\":{\"id\":\"L-9\",\"title\":\"大学英语\"}},\"code\":0}";
        String title = null;
        try (JsonReader reader = new JsonReader(new StringReader(big))) {
            reader.beginObject();
            while (reader.hasNext()) {
                if ("data".equals(reader.nextName())) {
                    reader.beginObject();
                    while (reader.hasNext()) {
                        if ("lesson".equals(reader.nextName())) {
                            reader.beginObject();
                            while (reader.hasNext()) {
                                if ("title".equals(reader.nextName())) {
                                    title = reader.nextString();
                                } else {
                                    reader.skipValue();
                                }
                            }
                            reader.endObject();
                        } else {
                            reader.skipValue();
                        }
                    }
                    reader.endObject();
                } else {
                    reader.skipValue();
                }
            }
            reader.endObject();
        }
        assertEquals("大学英语", title);
    }

    @Test
    public void javaWebSocketDraftAvailable() {
        // Draft_6455 是 RFC6455 握手实现；可实例化即证明 jar 与依赖完整
        Draft_6455 draft = new Draft_6455();
        assertNotNull(draft);
        assertNotNull(draft.getClass().getName());
    }

    @Test
    public void javaWebSocketClientClassLoadable() throws Exception {
        // WebSocketClient 自 1.9.64 起承载雨课堂课堂长连接。
        Class<?> cls = Class.forName("org.java_websocket.client.WebSocketClient");
        assertNotNull(cls.getConstructor(URI.class));
    }

    @Test
    public void slf4jFacadeSilentWithoutBinding() {
        // 没有绑定实现时 slf4j 1.7.x 退回 NOP，不崩、不产生真实日志输出
        Logger logger = LoggerFactory.getLogger(SdkIntegrationTest.class);
        assertNotNull(logger);
        logger.debug("sdk integration probe");
    }
}
