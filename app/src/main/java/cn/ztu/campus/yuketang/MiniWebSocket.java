package cn.ztu.campus.yuketang;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * 最小可用 WebSocket 客户端（RFC 6455 子集）。
 *
 * <p><b>为什么自己写</b>：本工程刻意不引入 OkHttp 等三方网络库（保持离线可构建、
 * 无 AndroidX）。而雨课堂的二维码登录与课堂消息都走 WebSocket，framework 里没有客户端，
 * 只能自己实现。
 *
 * <p><b>实现范围</b>：
 * <ul>
 *   <li>仅支持 wss（服务端只提供 TLS 端点），不做 ws 明文</li>
 *   <li>仅支持 text 帧与 ping/pong/close 控制帧</li>
 *   <li>支持分片消息（FIN=0 的续帧）——雨课堂的 timeline 首包可能较大</li>
 *   <li>不做扩展协商（permessage-deflate 协商时直接不请求）</li>
 * </ul>
 *
 * <p><b>线程模型</b>：{@link #connect()} 阻塞直到握手完成；之后由内部单线程读循环分发回调。
 * 所有回调在同一个读线程上串行执行，实现方不必自己做同步。
 */
public final class MiniWebSocket implements AutoCloseable {

    /** 事件回调。全部在读线程上串行调用。 */
    public interface Listener {
        void onOpen();

        void onMessage(String text);

        void onClosed(int code, String reason);
    }

    private static final String WS_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";
    private static final int CONNECT_TIMEOUT_MS = 15000;
    private static final int READ_TIMEOUT_MS = 90000;
    private static final int MAX_MESSAGE_BYTES = 4 * 1024 * 1024;

    private final URI uri;
    private final Listener listener;
    private final SecureRandom random = new SecureRandom();

    private volatile Socket socket;
    private volatile OutputStream output;
    private volatile boolean closed;
    private volatile boolean closingFrameSent;
    private Thread reader;

    public MiniWebSocket(URI uri, Listener listener) {
        this.uri = uri;
        this.listener = listener;
    }

    public boolean isOpen() {
        return socket != null && !closed && socket.isConnected() && !socket.isClosed();
    }

    /**
     * 建立连接并完成握手。阻塞，调用方应在工作线程执行。
     *
     * @throws IOException 握手失败或网络异常
     */
    public void connect() throws IOException {
        String scheme = uri.getScheme();
        if (scheme == null || !scheme.equalsIgnoreCase("wss")) {
            throw new IOException("仅支持 wss");
        }
        String host = uri.getHost();
        if (host == null || host.isEmpty()) throw new IOException("主机名为空");
        int port = uri.getPort() > 0 ? uri.getPort() : 443;
        String path = uri.getRawPath() == null || uri.getRawPath().isEmpty() ? "/" : uri.getRawPath();
        if (uri.getRawQuery() != null) path += "?" + uri.getRawQuery();

        SSLSocket ssl = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault())
                .createSocket(host, port);
        ssl.setSoTimeout(CONNECT_TIMEOUT_MS);
        ssl.startHandshake();

        String key = newKey();
        String request = "GET " + path + " HTTP/1.1\r\n"
                + "Host: " + host + (port == 443 ? "" : ":" + port) + "\r\n"
                + "Upgrade: websocket\r\n"
                + "Connection: Upgrade\r\n"
                + "Sec-WebSocket-Key: " + key + "\r\n"
                + "Sec-WebSocket-Version: 13\r\n"
                + "User-Agent: " + YuketangProtocol.UA + "\r\n"
                + "Origin: https://" + host + "\r\n"
                + "\r\n";
        OutputStream out = ssl.getOutputStream();
        out.write(request.getBytes(StandardCharsets.ISO_8859_1));
        out.flush();

        InputStream in = new BufferedInputStream(ssl.getInputStream());
        Map<String, String> headers = readResponseHeaders(in);
        String status = headers.get(":status");
        if (status == null || !status.contains("101")) {
            closeQuietly(ssl);
            throw new IOException("握手失败: " + status);
        }
        String accept = headers.get("sec-websocket-accept");
        if (accept == null || !accept.equals(expectedAccept(key))) {
            closeQuietly(ssl);
            throw new IOException("握手校验失败: Sec-WebSocket-Accept 不匹配");
        }

        ssl.setSoTimeout(READ_TIMEOUT_MS);
        this.socket = ssl;
        this.output = out;
        this.closed = false;
        this.reader = new Thread(this::readLoop, "ykt-ws-reader");
        this.reader.setDaemon(true);
        this.reader.start();

        listener.onOpen();
    }

    /** 发送一条文本消息。线程安全。 */
    public synchronized void sendText(String text) throws IOException {
        if (!isOpen()) throw new IOException("连接已关闭");
        writeFrame(0x1, text.getBytes(StandardCharsets.UTF_8));
    }

    /** 发送心跳 ping。服务端会回 pong，用来检测半开连接。 */
    public synchronized void sendPing() {
        if (!isOpen()) return;
        try {
            writeFrame(0x9, new byte[0]);
        } catch (IOException ignored) {
            // ping 失败交给读超时处理
        }
    }

    /**
     * 主动关闭：发 close 帧，等读线程结束，再断 socket。
     * 幂等，重复调用安全。
     */
    @Override
    public void close() {
        if (closingFrameSent) {
            closeQuietly(socket);
            return;
        }
        closingFrameSent = true;
        try {
            if (isOpen()) writeFrame(0x8, new byte[]{0x03, (byte) 0xE8});
        } catch (IOException ignored) {
            // 发不出 close 就直接断
        }
        closeQuietly(socket);
        Thread t = reader;
        if (t != null && t != Thread.currentThread()) {
            try {
                t.join(1500);
            } catch (InterruptedException exc) {
                Thread.currentThread().interrupt();
            }
        }
    }

    // ------------------------------------------------------------------
    // 帧编码
    // ------------------------------------------------------------------

    private void writeFrame(int opcode, byte[] payload) throws IOException {
        OutputStream out = output;
        if (out == null) throw new IOException("输出流不可用");
        int length = payload.length;
        ByteArrayOutputStream frame = new ByteArrayOutputStream(length + 14);
        frame.write(0x80 | opcode);          // FIN=1
        if (length < 126) {
            frame.write(0x80 | length);      // mask=1
        } else if (length < 65536) {
            frame.write(0x80 | 126);
            frame.write((length >>> 8) & 0xFF);
            frame.write(length & 0xFF);
        } else {
            frame.write(0x80 | 127);
            for (int shift = 56; shift >= 0; shift -= 8) {
                frame.write((int) (((long) length >>> shift) & 0xFF));
            }
        }
        byte[] mask = new byte[4];
        random.nextBytes(mask);
        frame.write(mask, 0, 4);
        for (int i = 0; i < length; i++) {
            frame.write(payload[i] ^ mask[i & 3]);
        }
        out.write(frame.toByteArray());
        out.flush();
    }

    // ------------------------------------------------------------------
    // 读循环
    // ------------------------------------------------------------------

    private void readLoop() {
        int closeCode = 1006;
        String closeReason = "";
        ByteArrayOutputStream fragments = null;
        int fragmentOpcode = 0;
        try {
            while (!closed) {
                int b0 = readByte();
                int b1 = readByte();
                boolean fin = (b0 & 0x80) != 0;
                int opcode = b0 & 0x0F;
                boolean masked = (b1 & 0x80) != 0;
                long length = b1 & 0x7F;
                if (length == 126) {
                    length = (readByte() << 8) | readByte();
                } else if (length == 127) {
                    length = 0;
                    for (int i = 0; i < 8; i++) length = (length << 8) | readByte();
                }
                if (length < 0 || length > MAX_MESSAGE_BYTES) {
                    throw new IOException("帧过大: " + length);
                }
                byte[] mask = null;
                if (masked) {
                    mask = new byte[4];
                    readFully(mask, 4);
                }
                byte[] payload = new byte[(int) length];
                readFully(payload, (int) length);
                if (mask != null) {
                    for (int i = 0; i < payload.length; i++) payload[i] ^= mask[i & 3];
                }

                switch (opcode) {
                    case 0x1:   // text
                    case 0x0: { // continuation
                        if (opcode == 0x1) {
                            fragments = new ByteArrayOutputStream(payload.length);
                            fragmentOpcode = 0x1;
                        }
                        if (fragments == null) break;   // 没有起始帧的续帧，丢弃
                        fragments.write(payload);
                        if (fragments.size() > MAX_MESSAGE_BYTES) {
                            throw new IOException("消息过大");
                        }
                        if (fin) {
                            String text = new String(fragments.toByteArray(), StandardCharsets.UTF_8);
                            fragments = null;
                            fragmentOpcode = 0;
                            dispatch(text);
                        }
                        break;
                    }
                    case 0x8: {  // close
                        closeCode = payload.length >= 2
                                ? (((payload[0] & 0xFF) << 8) | (payload[1] & 0xFF)) : 1005;
                        if (payload.length > 2) {
                            closeReason = new String(payload, 2, payload.length - 2,
                                    StandardCharsets.UTF_8);
                        }
                        closed = true;
                        break;
                    }
                    case 0x9:    // ping -> pong
                        synchronized (this) {
                            if (isOpen()) writeFrame(0xA, payload);
                        }
                        break;
                    case 0xA:    // pong：读超时已被刷新，无需处理
                        break;
                    default:
                        // 二进制帧（0x2）雨课堂不用，忽略保证前向兼容
                        break;
                }
                if (closed) break;
            }
        } catch (Exception exc) {
            if (!closed) closeReason = exc.getClass().getSimpleName();
        } finally {
            boolean wasClosedByUs = closingFrameSent;
            closed = true;
            closeQuietly(socket);
            // 自己调 close() 的情况不重复通知，避免上层两次收尾
            if (!wasClosedByUs) {
                listener.onClosed(closeCode, closeReason);
            }
        }
    }

    private void dispatch(String text) {
        if (text == null || text.isEmpty()) return;
        try {
            listener.onMessage(text);
        } catch (RuntimeException ignored) {
            // 单条消息处理异常不能中断读循环
        }
    }

    private int readByte() throws IOException {
        int value = input().read();
        if (value < 0) throw new IOException("连接被对端关闭");
        return value;
    }

    private void readFully(byte[] target, int length) throws IOException {
        int offset = 0;
        InputStream in = input();
        while (offset < length) {
            int read = in.read(target, offset, length - offset);
            if (read < 0) throw new IOException("连接被对端关闭");
            offset += read;
        }
    }

    private InputStream input() throws IOException {
        Socket s = socket;
        if (s == null || s.isClosed()) throw new IOException("socket 已关闭");
        return s.getInputStream();
    }

    // ------------------------------------------------------------------
    // 握手辅助
    // ------------------------------------------------------------------

    private static Map<String, String> readResponseHeaders(InputStream in) throws IOException {
        Map<String, String> headers = new LinkedHashMap<>();
        StringBuilder line = new StringBuilder();
        int previous = -1;
        String first = null;
        while (true) {
            int c = in.read();
            if (c < 0) throw new IOException("握手响应不完整");
            if (c == '\n' && previous == '\r') {
                String text = line.toString();
                if (text.isEmpty() && first != null) break;   // 空行 = 头结束
                line.setLength(0);
                if (first == null) {
                    first = text;
                    headers.put(":status", text);
                } else {
                    int colon = text.indexOf(':');
                    if (colon > 0) {
                        headers.put(text.substring(0, colon).trim().toLowerCase(),
                                text.substring(colon + 1).trim());
                    }
                }
                previous = -1;
                continue;
            }
            if (c != '\r') line.append((char) c);
            previous = c;
        }
        return headers;
    }

    private String newKey() {
        byte[] nonce = new byte[16];
        random.nextBytes(nonce);
        return Base64.getEncoder().encodeToString(nonce);
    }

    private static String expectedAccept(String key) {
        try {
            java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-1");
            byte[] hash = digest.digest((key + WS_GUID).getBytes(StandardCharsets.ISO_8859_1));
            return Base64.getEncoder().encodeToString(hash);
        } catch (Exception exc) {
            return "";
        }
    }

    private static void closeQuietly(Socket s) {
        if (s == null) return;
        try {
            s.close();
        } catch (IOException ignored) {
            // 关闭失败无需处理
        }
    }
}
