package com.anydroid.ai.exec;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

public final class CommandGuard {
    private static final Pattern DD_BLOCK_PATTERN = Pattern.compile(
            "(?:^|[\\s/])dd\\s+.*of=(?:/dev/block(?:/|$|\\s)|/dev/mmcblk|/dev/sd)", Pattern.CASE_INSENSITIVE);
    private static final Pattern MKFS_PATTERN = Pattern.compile(
            "(?:^|[\\s/])(?:mkfs(?:\\.[a-z0-9]+)?|mke2fs|blkdiscard|wipefs|flash_image)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern FASTBOOT_DANGEROUS = Pattern.compile(
            "(?:^|[\\s/])fastboot\\s+(?:erase|flash|format)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern WIPE_PATTERN = Pattern.compile(
            "--wipe_data|--wipe_cache|recovery\\s+--wipe", Pattern.CASE_INSENSITIVE);

    private static final Set<String> PROTECTED_ROOT_DIRS = new HashSet<>(Arrays.asList(
            "/", "/system", "/vendor", "/data", "/boot", "/sdcard", "/storage/emulated/0", "/product", "/odm"
    ));

    private CommandGuard() {}

    /**
     * Returns null if allowed, or a concise Chinese reason if blocked by anti-brick rules.
     */
    public static String check(String command) {
        if (command == null || command.trim().isEmpty()) {
            return null;
        }
        // Strip quotes and backslash escapes (e.g. r\m, /\data), then split on shell control/subshell delimiters
        String cleaned = command.replace("\\", "").replace("\"", "").replace("'", "");
        String[] segments = cleaned.split("[;\\n|&()`{}]+");
        for (String seg : segments) {
            String s = seg.trim().replaceAll("\\s+", " ");
            if (s.isEmpty()) continue;

            if (DD_BLOCK_PATTERN.matcher(s).find()) {
                return "禁止使用 dd 直接写入底层块设备分区";
            }
            if (MKFS_PATTERN.matcher(s).find()) {
                return "禁止格式化或擦除块设备";
            }
            if (FASTBOOT_DANGEROUS.matcher(s).find()) {
                return "禁止执行高危 fastboot 擦写命令";
            }
            if (WIPE_PATTERN.matcher(s).find()) {
                return "禁止触发恢复出厂擦除指令";
            }

            String rmReason = checkRecursiveRm(s);
            if (rmReason != null) {
                return rmReason;
            }
        }
        return null;
    }

    private static String checkRecursiveRm(String segment) {
        String[] tokens = segment.split(" ");
        int rmIdx = -1;
        for (int i = 0; i < tokens.length; i++) {
            String t = tokens[i];
            if ("rm".equals(t) || t.endsWith("/rm")) {
                rmIdx = i;
                break;
            }
        }
        if (rmIdx < 0) return null;

        boolean hasRecursive = false;
        for (int i = rmIdx + 1; i < tokens.length; i++) {
            String t = tokens[i];
            if (t.startsWith("-") && !t.equals("--")) {
                if (t.toLowerCase(Locale.US).contains("r")) {
                    hasRecursive = true;
                }
            }
        }
        if (!hasRecursive) return null;

        for (int i = rmIdx + 1; i < tokens.length; i++) {
            String t = tokens[i];
            if (t.startsWith("-")) continue;
            String norm = canonicalizeTarget(t);
            if (PROTECTED_ROOT_DIRS.contains(norm)) {
                return "禁止递归删除根目录或核心系统分区 (" + t + ")";
            }
            if (norm.endsWith("/*")) {
                String dir = norm.substring(0, norm.length() - 2);
                if (dir.isEmpty()) dir = "/";
                if (PROTECTED_ROOT_DIRS.contains(dir)) {
                    return "禁止递归删除根目录或核心系统分区 (" + t + ")";
                }
            }
        }
        return null;
    }

    private static String canonicalizeTarget(String raw) {
        String s = raw.replaceAll("/{2,}", "/");
        while (s.endsWith("/.") && s.length() > 2) {
            s = s.substring(0, s.length() - 2);
        }
        if (s.equals("/.")) return "/";
        if (s.length() > 1 && s.endsWith("/")) {
            s = s.replaceAll("/+$", "");
            if (s.isEmpty()) s = "/";
        }
        return s;
    }
}
