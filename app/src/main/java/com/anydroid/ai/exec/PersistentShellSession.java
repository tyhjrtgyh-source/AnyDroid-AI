package com.anydroid.ai.exec;

import java.util.concurrent.atomic.AtomicBoolean;

public class PersistentShellSession {
    private static final String CWD_MARKER = "__ANYDROID_CWD__:";

    private volatile String currentDir = "/";
    private volatile String extraPathPrefix = "";

    public synchronized String getCurrentDir() {
        return currentDir;
    }

    public synchronized void setExtraPathPrefix(String prefix) {
        this.extraPathPrefix = prefix != null ? prefix.trim() : "";
    }

    public synchronized void reset() {
        this.currentDir = "/";
    }

    public ExecResult exec(ShellExecutor executor, String rawCommand, int timeoutSec, AtomicBoolean cancelFlag) {
        if (executor == null) {
            return new ExecResult(-1, "[ERROR] No active privilege executor", 0L, false, false, null);
        }
        String cwd = getCurrentDir();
        String pathPrefix = extraPathPrefix;
        StringBuilder wrapped = new StringBuilder();
        if (pathPrefix != null && !pathPrefix.isEmpty()) {
            wrapped.append("export PATH=\"").append(pathPrefix.replace("\"", "")).append(":$PATH\"; ");
        }
        if (cwd != null && !cwd.isEmpty() && !"/".equals(cwd)) {
            wrapped.append("cd '").append(cwd.replace("'", "'\\''")).append("' 2>/dev/null; ");
        }
        wrapped.append("{\n").append(rawCommand).append("\n}; __ad_rc=$?; printf '\\n")
                .append(CWD_MARKER).append("%s\\n' \"$PWD\"; exit $__ad_rc");

        ExecResult res = executor.exec(wrapped.toString(), timeoutSec, cancelFlag);
        String out = res.output != null ? res.output : "";
        int idx = out.lastIndexOf(CWD_MARKER);
        if (idx >= 0) {
            String after = out.substring(idx + CWD_MARKER.length()).trim();
            int nl = after.indexOf('\n');
            String parsedDir = (nl >= 0 ? after.substring(0, nl) : after).trim();
            if (!parsedDir.isEmpty() && parsedDir.startsWith("/")) {
                synchronized (this) {
                    this.currentDir = parsedDir;
                }
            }
            String cleaned = out.substring(0, idx);
            while (cleaned.endsWith("\n") || cleaned.endsWith("\r")) {
                cleaned = cleaned.substring(0, cleaned.length() - 1);
            }
            return new ExecResult(res.exitCode, cleaned, res.durationMs, res.timedOut, res.blocked, res.blockReason);
        }
        return res;
    }
}
