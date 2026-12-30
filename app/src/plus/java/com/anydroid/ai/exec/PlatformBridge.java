package com.anydroid.ai.exec;

import android.content.pm.PackageManager;
import rikka.shizuku.Shizuku;

/**
 * Edition-specific platform capability bridge for Plus (Android 8.0 - 16).
 */
public final class PlatformBridge {
    private static Shizuku.OnRequestPermissionResultListener activeListener;

    private PlatformBridge() {}

    public static String getEditionCode() {
        return "plus";
    }

    public static boolean supportsShizuku() {
        return true;
    }

    public static boolean supportsAccessibilityFallback() {
        return true;
    }

    public static ShellExecutor createShizukuExecutor() {
        return new ShizukuBridge();
    }

    public static boolean isShizukuBinderAlive() {
        return ShizukuBridge.isBinderAlive();
    }

    public static boolean requestShizukuPermission(int requestCode) {
        return ShizukuBridge.requestPermissionIfNeeded(requestCode);
    }

    public static void registerShizukuPermissionListener(final Runnable onResult) {
        unregisterShizukuPermissionListener();
        try {
            activeListener = new Shizuku.OnRequestPermissionResultListener() {
                @Override
                public void onRequestPermissionResult(int requestCode, int grantResult) {
                    if (onResult != null && grantResult == PackageManager.PERMISSION_GRANTED) {
                        onResult.run();
                    }
                }
            };
            Shizuku.addRequestPermissionResultListener(activeListener);
        } catch (Throwable ignored) {
        }
    }

    public static void unregisterShizukuPermissionListener() {
        if (activeListener != null) {
            try {
                Shizuku.removeRequestPermissionResultListener(activeListener);
            } catch (Throwable ignored) {
            }
            activeListener = null;
        }
    }

    public static ShellExecutor createAccessibilityExecutor() {
        return new com.anydroid.ai.plus.AccessibilityShellExecutor();
    }

    public static void openAccessibilitySettings(android.content.Context ctx) {
        try {
            android.content.Intent i = new android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS);
            i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
        } catch (Throwable ignored) {
        }
    }
}
