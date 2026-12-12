package cn.ztu.campus.net;

/** 统一的接口返回封装：保留原始报文，便于诊断页直接展示。 */
public class ApiResult {
    public final boolean httpOk;
    public final int status;
    public final String code;
    public final String msg;
    public final String raw;
    public final String data;
    public final String url;
    public final long costMs;
    /** 3xx 响应的 Location（不跟随重定向时可用）。 */
    public String location;

    public ApiResult(boolean httpOk, int status, String code, String msg, String raw,
                     String data, String url, long costMs) {
        this.httpOk = httpOk;
        this.status = status;
        this.code = code;
        this.msg = msg;
        this.raw = raw;
        this.data = data;
        this.url = url;
        this.costMs = costMs;
    }

    public boolean isSuccess() {
        return httpOk && ("0".equals(code) || "0000".equals(code));
    }

    public String summary() {
        if (!httpOk) return "HTTP " + status + " · " + (msg == null ? "" : msg);
        return "code=" + code + " · " + (msg == null ? "" : msg);
    }
}