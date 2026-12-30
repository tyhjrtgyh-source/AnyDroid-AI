package com.anydroid.ai.exec;

import android.content.pm.PackageManager;
import rikka.shizuku.Shizuku;

/**
 * Edition-specific platform capability bridge for Lite (Android 7.0 - 16).
 */
public final class PlatformBridge {
    private static Shizuku.OnRequestPermissionResultListener activeListener;

    private PlatformBridge() {}

    public static String getEditionCode() {
        return "lite";
    }

    public static boolean supportsShizuku() {
        return true;
    }

    public static boolean supportsAccessibilityFallback() {
        return false;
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
        return null;
    }

    public static void openAccessibilitySettings(android.content.Context ctx) {
        // No-op on lite
    }
}
