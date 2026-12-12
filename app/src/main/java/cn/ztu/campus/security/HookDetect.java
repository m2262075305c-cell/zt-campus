package cn.ztu.campus.security;

import android.content.Context;

import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.net.InetSocketAddress;
import java.net.Socket;

import cn.ztu.campus.BuildConfig;

/**
 * 动态注入/调试框架检测：识别 Frida、Xposed、Substrate 等 hook 框架。
 *
 * 只作为「正向检测信号」：命中即视为不安全；检测不到不代表绝对安全。
 * debug 构建直接跳过，避免影响正常开发与本机调试。
 */
public final class HookDetect {
    private HookDetect() { }

    /** Frida 默认监听端口。 */
    private static final int[] FRIDA_PORTS = {27042, 27043};

    public static boolean detected(Context context) {
        if (BuildConfig.DEBUG) return false;
        try {
            if (hasSuspiciousMap(readSelfMaps())) return true;
        } catch (Throwable ignored) { }
        for (int port : FRIDA_PORTS) {
            if (portOpen(port)) return true;
        }
        return false;
    }

    /** 纯逻辑：进程内存映射里出现已知 hook 框架的库或特征即判为可疑，便于 JVM 测试。 */
    static boolean hasSuspiciousMap(String maps) {
        if (maps == null || maps.isEmpty()) return false;
        String lower = maps.toLowerCase();
        String[] signatures = {
                "frida", "gum-js-loop", "gum-ios", "xposed", "edxposed", "lsposed",
                "substrate", "libsubstrate", "libhook", "magisk", "riru", "zygisk",
                "libriru", "sandhook", "epic.so", "whale"
        };
        for (String s : signatures) {
            if (lower.contains(s)) return true;
        }
        return false;
    }

    private static String readSelfMaps() {
        BufferedReader reader = null;
        try {
            reader = new BufferedReader(new InputStreamReader(
                    new FileInputStream("/proc/self/maps")));
            StringBuilder sb = new StringBuilder();
            String line;
            int lines = 0;
            while ((line = reader.readLine()) != null && lines < 4000) {
                sb.append(line).append('\n');
                lines++;
            }
            return sb.toString();
        } catch (Throwable t) {
            return "";
        } finally {
            if (reader != null) {
                try { reader.close(); } catch (Throwable ignored) { }
            }
        }
    }

    private static boolean portOpen(int port) {
        Socket socket = new Socket();
        try {
            socket.connect(new InetSocketAddress("127.0.0.1", port), 120);
            return true;
        } catch (Throwable t) {
            return false;
        } finally {
            try { socket.close(); } catch (Throwable ignored) { }
        }
    }
}
