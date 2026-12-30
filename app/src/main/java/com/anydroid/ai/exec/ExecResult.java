package com.anydroid.ai.exec;

public class ExecResult {
    public final int exitCode;
    public final String output;
    public final long durationMs;
    public final boolean timedOut;
    public final boolean blocked;
    public final String blockReason;

    public ExecResult(int exitCode, String output, long durationMs,
                      boolean timedOut, boolean blocked, String blockReason) {
        this.exitCode = exitCode;
        this.output = output != null ? output : "";
        this.durationMs = durationMs;
        this.timedOut = timedOut;
        this.blocked = blocked;
        this.blockReason = blockReason;
    }

    public static ExecResult ok(String output, long durationMs) {
        return new ExecResult(0, output, durationMs, false, false, null);
    }

    public static ExecResult blocked(String reason) {
        return new ExecResult(-2, "[BLOCKED] 命令命中防变砖安全黑名单，已拒绝执行：" + reason, 0, false, true, reason);
    }

    public static ExecResult timeout(String partialOutput, long durationMs, int timeoutSec) {
        String out = (partialOutput != null ? partialOutput : "")
                + "\n[TIMEOUT] 命令超过 " + timeoutSec + " 秒已强制终止。";
        return new ExecResult(-1, out.trim(), durationMs, true, false, null);
    }

    public static ExecResult cancelled(String partialOutput, long durationMs) {
        String out = (partialOutput != null ? partialOutput : "")
                + "\n[CANCELLED] 用户已手动中止执行。";
        return new ExecResult(-3, out.trim(), durationMs, false, false, null);
    }
}
