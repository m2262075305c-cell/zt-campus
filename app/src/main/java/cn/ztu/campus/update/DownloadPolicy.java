package cn.ztu.campus.update;

import java.util.Locale;
import java.util.ArrayList;
import java.util.List;

/** 更新下载源与发布摘要规则，纯 Java 以便 JVM 回归测试。 */
public final class DownloadPolicy {
    private static final String GITHUB_PREFIX = "https://github.com/";
    /**
     * 公共加速服务会随运营商、地区和时间变化，不能只依赖一个站点。
     * 顺序就是尝试顺序；每个来源都有独立的残片，失败不会污染其它来源。
     */
    private static final String[] MIRROR_PREFIXES = {
            "https://ghfast.top/",
            "https://gh-proxy.com/",
            "https://gh.llkk.cc/"
    };

    private DownloadPolicy() { }

    /** GitHub 近年的 assets.digest 形如 sha256:<64 位十六进制>。 */
    public static String normalizeSha256(String raw) {
        if (raw == null) return "";
        String value = raw.trim().toLowerCase(Locale.ROOT);
        if (value.startsWith("sha256:")) value = value.substring(7);
        if (!value.matches("^[0-9a-f]{64}$")) return "";
        return value;
    }

    /** 只允许代理公开的 GitHub 正式地址，不把任意第三方 URL 交给镜像。 */
    public static String mirrorUrl(String officialUrl) {
        List<String> urls = mirrorUrls(officialUrl);
        return urls.isEmpty() ? "" : urls.get(0);
    }

    /** 返回全部备用下载地址；非 GitHub 官方地址不生成任何镜像地址。 */
    public static List<String> mirrorUrls(String officialUrl) {
        List<String> urls = new ArrayList<>();
        if (officialUrl == null || !officialUrl.startsWith(GITHUB_PREFIX)) return urls;
        for (String prefix : MIRROR_PREFIXES) urls.add(prefix + officialUrl);
        return urls;
    }

    /** 镜像必须经过 GitHub 摘要校验；没有摘要时只使用官方源。 */
    public static boolean canUseMirror(String officialUrl, String sha256) {
        return !mirrorUrls(officialUrl).isEmpty() && !normalizeSha256(sha256).isEmpty();
    }
}
