package cn.ztu.campus.update;

import java.util.Locale;

/** 更新界面只展示用户可理解的内容，不透出发布平台、仓库地址或原始网络异常。 */
public final class UpdateDisplayPolicy {
    private UpdateDisplayPolicy() {
    }

    /**
     * 发布正文是外部输入：含平台名称、仓库或 URL 的整行不进入应用界面。
     * 普通的功能更新说明保留，避免更新弹窗变成外部网站入口或技术告示。
     */
    public static String releaseNotes(String raw) {
        if (raw == null || raw.trim().isEmpty()) return "";
        String normalized = raw.replace("\r\n", "\n").replace('\r', '\n');
        StringBuilder out = new StringBuilder();
        for (String line : normalized.split("\n")) {
            String value = line.trim();
            if (value.isEmpty()) continue;
            String lower = value.toLowerCase(Locale.ROOT);
            if (lower.contains("github") || lower.contains("release")
                    || lower.contains("http://") || lower.contains("https://")
                    || value.contains("仓库")) {
                continue;
            }
            if (out.length() > 0) out.append('\n');
            out.append(value);
        }
        return out.toString();
    }

    public static String checkFailureMessage() {
        return "暂时无法检查更新，请检查网络连接后重试";
    }

    public static String downloadFailureMessage() {
        return "暂时无法下载更新，请检查网络连接后重试。"
                + "\n\n重试会优先继续使用已下载的进度，不会打开其他应用。";
    }
}
