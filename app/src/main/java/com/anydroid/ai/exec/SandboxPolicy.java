package com.anydroid.ai.exec;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;

public final class SandboxPolicy {
    public static final int LEVEL_READONLY = 0;
    public static final int LEVEL_SANDBOX = 1;
    public static final int LEVEL_ADMIN = 2;
    public static final int LEVEL_UNRESTRICTED = 3;

    public static final String SANDBOX_DIR = "/data/local/tmp/anydroid_sandbox";

    public enum Decision {
        ALLOW,
        ASK_APPROVAL,
        DENY
    }

    public static final class EvalResult {
        public final Decision decision;
        public final String reason;

        public EvalResult(Decision decision, String reason) {
            this.decision = decision;
            this.reason = reason != null ? reason : "";
        }
    }

    private static final Set<String> READONLY_BINS = new HashSet<>(Arrays.asList(
            "dumpsys", "getprop", "ls", "cat", "head", "tail", "grep", "egrep", "fgrep",
            "id", "whoami", "uname", "pwd", "ps", "top", "df", "du", "free", "uptime",
            "ip", "ifconfig", "ping", "ss", "netstat", "stat", "find", "wc", "sort",
            "uniq", "tr", "cut", "awk", "date", "which", "command", "echo", "printf",
            "test", "[", "readlink", "realpath", "basename", "dirname", "env", "printenv",
            "logcat", "dmesg", "getenforce", "uiautomator"
    ));

    private static final Pattern HIGH_RISK_PATTERN = Pattern.compile(
            "(?i)(?:^|[;&|]\\s*)(?:"
                    + "pm\\s+(?:uninstall|clear|disable(?:-user)?)|"
                    + "reboot(?:\\s|$)|shutdown(?:\\s|$)|svc\\s+power\\s+shutdown|"
                    + "iptables|ip6tables|tc\\s+|"
                    + "mount\\s+.*remount|"
                    + "rm\\s+-[a-z]*r[a-z]*\\s+|"
                    + "setprop\\s+persist\\.|"
                    + "magisk\\s+--"
                    + ")"
    );

    private static final Pattern SYSTEM_WRITE_PATH_PATTERN = Pattern.compile(
            "(?:>|tee\\s+|cp\\s+.*|mv\\s+.*|chmod\\s+.*|chown\\s+.*)(?:/system/|/vendor/|/data/adb/|/data/system/)"
    );

    private static final Pattern REDIRECT_PATTERN = Pattern.compile("(?<!2)>{1,2}\\s*([^\\s;&|]+)");

    private SandboxPolicy() {}

    public static EvalResult evaluate(int level, String command) {
        if (command == null || command.trim().isEmpty()) {
            return new EvalResult(Decision.DENY, "Empty command");
        }
        String hardBlock = CommandGuard.check(command);
        if (hardBlock != null) {
            return new EvalResult(Decision.DENY, hardBlock);
        }

        if (level >= LEVEL_UNRESTRICTED) {
            return new EvalResult(Decision.ALLOW, "L3 Unrestricted");
        }

        if (level <= LEVEL_READONLY) {
            if (isStrictlyReadOnly(command)) {
                return new EvalResult(Decision.ALLOW, "L0 Read-Only");
            }
            return new EvalResult(Decision.DENY, "L0 只读模式禁止写入或修改系统状态");
        }

        if (level == LEVEL_SANDBOX) {
            if (isStrictlyReadOnly(command) || isSafeSandboxWrite(command)) {
                return new EvalResult(Decision.ALLOW, "L1 Sandbox Safe");
            }
            return new EvalResult(Decision.ASK_APPROVAL, "L1 沙箱外写操作或系统变更需人工审批");
        }

        // LEVEL_ADMIN (default): allow normal operations, require approval for high-risk actions
        if (HIGH_RISK_PATTERN.matcher(command).find() || SYSTEM_WRITE_PATH_PATTERN.matcher(command).find()) {
            return new EvalResult(Decision.ASK_APPROVAL, "L2 高危操作（卸载/重启/防火墙/系统目录写入）需确认");
        }
        return new EvalResult(Decision.ALLOW, "L2 Admin");
    }

    private static boolean isStrictlyReadOnly(String cmd) {
        // Disallow output redirection unless strictly to /dev/null or /data/local/tmp/ui.xml
        java.util.regex.Matcher rm = REDIRECT_PATTERN.matcher(cmd);
        while (rm.find()) {
            String target = rm.group(1).trim();
            if (!"/dev/null".equals(target) && !target.startsWith("&")) {
                return false;
            }
        }
        if (cmd.contains("`") || cmd.contains("$(")) {
            return false;
        }
        String[] segments = cmd.split("(?:&&|\\|\\||;|\\|)");
        for (String seg : segments) {
            String s = seg.trim();
            if (s.isEmpty()) continue;
            String[] parts = s.split("\\s+");
            String bin = parts[0];
            if (bin.contains("/")) {
                bin = bin.substring(bin.lastIndexOf('/') + 1);
            }
            if ("pm".equals(bin)) {
                if (parts.length < 2 || (!"list".equals(parts[1]) && !"path".equals(parts[1]) && !"dump".equals(parts[1]))) {
                    return false;
                }
                continue;
            }
            if ("settings".equals(bin)) {
                if (parts.length < 2 || (!"get".equals(parts[1]) && !"list".equals(parts[1]))) {
                    return false;
                }
                continue;
            }
            if ("wm".equals(bin)) {
                if (parts.length > 2) return false;
                continue;
            }
            if ("sed".equals(bin) && s.contains(" -i")) {
                return false;
            }
            if (!READONLY_BINS.contains(bin)) {
                return false;
            }
        }
        return true;
    }

    private static boolean isSafeSandboxWrite(String cmd) {
        if (HIGH_RISK_PATTERN.matcher(cmd).find()) return false;
        if (!cmd.contains(SANDBOX_DIR)) return false;
        // Every redirect target must stay inside SANDBOX_DIR or /dev/null
        java.util.regex.Matcher rm = REDIRECT_PATTERN.matcher(cmd);
        while (rm.find()) {
            String target = rm.group(1).trim().replace("'", "").replace("\"", "");
            if (!"/dev/null".equals(target) && !target.startsWith("&") && !target.startsWith(SANDBOX_DIR)) {
                return false;
            }
        }
        String lower = cmd.toLowerCase();
        if (lower.contains("settings put") || lower.contains("am force-stop") || lower.contains("pm ")) {
            return false;
        }
        return true;
    }

    public static String levelTag(int level) {
        if (level <= LEVEL_READONLY) return "L0";
        if (level == LEVEL_SANDBOX) return "L1";
        if (level == LEVEL_ADMIN) return "L2";
        return "L3";
    }
}
