package com.anydroid.ai.exec;

import android.os.Build;
import com.anydroid.ai.storage.ProfileStore;

public class ExecutorManager {
    public interface ExecutorSupplier {
        ShellExecutor get();
    }

    private final ShellExecutor rootExecutor;
    private final ExecutorSupplier shizukuSupplier;
    private ShellExecutor cachedShizuku;

    public ExecutorManager() {
        this(new RootExecutor(), new ExecutorSupplier() {
            @Override
            public ShellExecutor get() {
                return PlatformBridge.createShizukuExecutor();
            }
        });
    }

    public ExecutorManager(ShellExecutor rootExecutor, ExecutorSupplier shizukuSupplier) {
        this.rootExecutor = rootExecutor;
        this.shizukuSupplier = shizukuSupplier;
    }

    public ShellExecutor detectActiveExecutor(String preferredMode) {
        return detectActiveExecutor(preferredMode, Build.VERSION.SDK_INT);
    }

    public ShellExecutor detectActiveExecutor(String preferredMode, int sdkInt) {
        String mode = preferredMode != null ? preferredMode : ProfileStore.EXEC_AUTO;

        if (ProfileStore.EXEC_ROOT.equals(mode)) {
            return (rootExecutor != null && rootExecutor.isAvailable()) ? rootExecutor : null;
        }
        if (ProfileStore.EXEC_SHIZUKU.equals(mode)) {
            return getAvailableShizuku(sdkInt);
        }
        // Auto: Root first, then Shizuku (API >= 24), then Plus Accessibility fallback
        if (rootExecutor != null && rootExecutor.isAvailable()) {
            return rootExecutor;
        }
        ShellExecutor shizuku = getAvailableShizuku(sdkInt);
        if (shizuku != null) {
            return shizuku;
        }
        if (PlatformBridge.supportsAccessibilityFallback()) {
            ShellExecutor a11y = PlatformBridge.createAccessibilityExecutor();
            if (a11y != null && a11y.isAvailable()) {
                return a11y;
            }
        }
        return null;
    }

    private ShellExecutor getAvailableShizuku(int sdkInt) {
        if (sdkInt < 24) {
            return null;
        }
        if (cachedShizuku == null && shizukuSupplier != null) {
            try {
                cachedShizuku = shizukuSupplier.get();
            } catch (Throwable t) {
                return null;
            }
        }
        return (cachedShizuku != null && cachedShizuku.isAvailable()) ? cachedShizuku : null;
    }
}
