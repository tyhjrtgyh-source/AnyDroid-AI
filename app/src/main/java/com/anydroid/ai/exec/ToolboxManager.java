package com.anydroid.ai.exec;

import android.content.Context;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

public final class ToolboxManager {
    private static final String[] CANDIDATE_DIRS = new String[]{
            "/data/local/tmp/anydroid-bin",
            "/data/adb/magisk",
            "/data/data/com.termux/files/usr/bin",
            "/system/xbin"
    };

    private static final String[] PROBED_TOOLS = new String[]{
            "busybox", "toybox", "sqlite3", "curl", "jq", "iptables", "ss", "python3"
    };

    private ToolboxManager() {}

    public static File getPrivateBinDir(Context ctx) {
        File dir = new File(ctx.getFilesDir(), "bin");
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    public static String buildExtraPathPrefix(Context ctx) {
        List<String> paths = new ArrayList<>();
        if (ctx != null) {
            File priv = getPrivateBinDir(ctx);
            if (priv.isDirectory()) paths.add(priv.getAbsolutePath());
        }
        for (String d : CANDIDATE_DIRS) {
            paths.add(d);
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < paths.size(); i++) {
            if (i > 0) sb.append(':');
            sb.append(paths.get(i));
        }
        return sb.toString();
    }

    public static String probeAvailableSummary(Context ctx, ShellExecutor executor) {
        if (executor == null) return "none (unprivileged)";
        StringBuilder cmd = new StringBuilder();
        cmd.append("export PATH=\"").append(buildExtraPathPrefix(ctx)).append(":$PATH\"; ");
        cmd.append("for t in ");
        for (String t : PROBED_TOOLS) cmd.append(t).append(' ');
        cmd.append("; do command -v $t >/dev/null 2>&1 && printf '%s ' $t; done");
        ExecResult r = executor.exec(cmd.toString(), 5, null);
        String found = r.output != null ? r.output.trim() : "";
        return found.isEmpty() ? "system-sh only" : found;
    }
}
