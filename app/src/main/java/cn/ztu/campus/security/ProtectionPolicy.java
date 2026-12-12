package cn.ztu.campus.security;

/**
 * 正式版安全门禁的纯逻辑部分。
 *
 * 目标是提高重打包和动态调试成本，不宣称能够阻止所有逆向。读取能力未知的项目
 * 不能算作通过；debug 构建明确豁免，避免影响正常开发。
 */
public final class ProtectionPolicy {
    private ProtectionPolicy() { }

    public static final class Result {
        public final boolean allowed;
        public final String message;

        Result(boolean allowed, String message) {
            this.allowed = allowed;
            this.message = message;
        }
    }

    public static Result evaluate(boolean debugBuild,
                                  boolean signatureKnown,
                                  boolean signatureValid,
                                  boolean manifestPresent,
                                  boolean manifestVerified,
                                  boolean debuggable,
                                  boolean debuggerConnected,
                                  int tracerPid) {
        return evaluate(debugBuild, signatureKnown, signatureValid, manifestPresent,
                manifestVerified, debuggable, debuggerConnected, tracerPid, false);
    }

    public static Result evaluate(boolean debugBuild,
                                  boolean signatureKnown,
                                  boolean signatureValid,
                                  boolean manifestPresent,
                                  boolean manifestVerified,
                                  boolean debuggable,
                                  boolean debuggerConnected,
                                  int tracerPid,
                                  boolean hookDetected) {
        if (debugBuild) return new Result(true, "debug 构建，允许调试");
        if (hookDetected) {
            return new Result(false, "检测到注入或调试框架，请关闭后重新打开");
        }
        if (!signatureKnown || !signatureValid) {
            return new Result(false, "安装包签名无法验证或与发布证书不一致");
        }
        if (!manifestPresent || !manifestVerified) {
            return new Result(false, "安装包完整性校验未通过，请重新安装正式版本");
        }
        if (debuggable) {
            return new Result(false, "正式版本不允许以可调试模式运行");
        }
        if (debuggerConnected || tracerPid > 0) {
            return new Result(false, "检测到调试器或进程跟踪，请关闭后重新打开");
        }
        return new Result(true, "安全校验通过");
    }
}
