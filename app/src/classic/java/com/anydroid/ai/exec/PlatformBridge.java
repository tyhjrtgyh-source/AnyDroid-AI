package com.anydroid.ai.exec;

/**
 * Edition-specific platform capability bridge for Classic (Android 4.4 - 7.1).
 * Keeps Shizuku bytecode completely excluded from the Classic APK.
 */
public final class PlatformBridge {
    private PlatformBridge() {}

    public static String getEditionCode() {
        return "classic";
    }

    public static boolean supportsShizuku() {
        return false;
    }

    public static boolean supportsAccessibilityFallback() {
        return false;
    }

    public static ShellExecutor createShizukuExecutor() {
        return null;
    }

    public static boolean isShizukuBinderAlive() {
        return false;
    }

    public static boolean requestShizukuPermission(int requestCode) {
        return false;
    }

    public static void registerShizukuPermissionListener(Runnable onResult) {
        // No-op on classic
    }

    public static void unregisterShizukuPermissionListener() {
        // No-op on classic
    }

    public static ShellExecutor createAccessibilityExecutor() {
        return null;
    }

    public static void openAccessibilitySettings(android.content.Context ctx) {
        // No-op on classic
    }
}
