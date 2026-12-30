package com.anydroid.ai.plus;

import android.accessibilityservice.AccessibilityService;
import com.anydroid.ai.exec.ExecResult;
import com.anydroid.ai.exec.ShellExecutor;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Rootless / Shizuku-less UI automation fallback for Plus edition (Android 8.0+).
 * Translates common UI shell patterns (uiautomator dump, input tap/swipe/keyevent) into Accessibility actions.
 */
public class AccessibilityShellExecutor implements ShellExecutor {

    @Override
    public String getModeName() {
        return "A11y";
    }

    @Override
    public boolean isAvailable() {
        return AnyDroidAccessibilityService.getInstance() != null;
    }

    @Override
    public ExecResult exec(String command, int timeoutSec, AtomicBoolean cancelFlag) {
        long start = System.currentTimeMillis();
        AnyDroidAccessibilityService svc = AnyDroidAccessibilityService.getInstance();
        if (svc == null) {
            return new ExecResult(-1, "[ERROR] Accessibility service not enabled", 0L, false, false, null);
        }
        String cmd = command != null ? command.trim() : "";
        if (cmd.contains("uiautomator") || cmd.startsWith("ui_dump")) {
            return ExecResult.ok(svc.dumpUiSummary(), System.currentTimeMillis() - start);
        }
        if (cmd.startsWith("input tap ")) {
            String[] parts = cmd.split("\\s+");
            if (parts.length >= 4) {
                try {
                    boolean ok = svc.tap(Float.parseFloat(parts[2]), Float.parseFloat(parts[3]));
                    return ok ? ExecResult.ok("Tapped (" + parts[2] + "," + parts[3] + ")", System.currentTimeMillis() - start)
                            : new ExecResult(-1, "Gesture rejected", System.currentTimeMillis() - start, false, false, null);
                } catch (Throwable ignored) {
                }
            }
        }
        if (cmd.startsWith("input swipe ")) {
            String[] parts = cmd.split("\\s+");
            if (parts.length >= 6) {
                try {
                    long dur = parts.length >= 7 ? Long.parseLong(parts[6]) : 260L;
                    boolean ok = svc.swipe(Float.parseFloat(parts[2]), Float.parseFloat(parts[3]),
                            Float.parseFloat(parts[4]), Float.parseFloat(parts[5]), dur);
                    return ok ? ExecResult.ok("Swiped", System.currentTimeMillis() - start)
                            : new ExecResult(-1, "Swipe rejected", System.currentTimeMillis() - start, false, false, null);
                } catch (Throwable ignored) {
                }
            }
        }
        if (cmd.contains("input keyevent 4")) {
            svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
            return ExecResult.ok("Global BACK performed", System.currentTimeMillis() - start);
        }
        if (cmd.contains("input keyevent 3")) {
            svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME);
            return ExecResult.ok("Global HOME performed", System.currentTimeMillis() - start);
        }
        if (cmd.contains("input keyevent 187")) {
            svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS);
            return ExecResult.ok("Global RECENTS performed", System.currentTimeMillis() - start);
        }
        return new ExecResult(-1,
                "[A11y Mode] Root/Shizuku unavailable. Supported rootless UI commands: ui_dump / uiautomator dump, input tap x y, input swipe x1 y1 x2 y2 [ms], input keyevent 3|4|187.",
                System.currentTimeMillis() - start, false, false, null);
    }
}
