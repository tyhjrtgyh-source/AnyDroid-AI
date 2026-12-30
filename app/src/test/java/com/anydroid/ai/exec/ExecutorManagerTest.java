package com.anydroid.ai.exec;

import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.Test;
import static org.junit.Assert.*;

public class ExecutorManagerTest {

    private static ShellExecutor fakeExec(final String name, final boolean avail) {
        return new ShellExecutor() {
            @Override public String getModeName() { return name; }
            @Override public boolean isAvailable() { return avail; }
            @Override public ExecResult exec(String cmd, int timeoutSec, AtomicBoolean cancelFlag) {
                return ExecResult.ok("ok", 1);
            }
        };
    }

    @Test
    public void testNeverLoadsShizukuBelowApi23() {
        final AtomicBoolean shizukuLoaded = new AtomicBoolean(false);
        ExecutorManager mgr = new ExecutorManager(
                fakeExec("Root", false),
                new ExecutorManager.ExecutorSupplier() {
                    @Override public ShellExecutor get() {
                        shizukuLoaded.set(true);
                        return fakeExec("Shizuku", true);
                    }
                }
        );
        assertNull(mgr.detectActiveExecutor("auto", 19));
        assertNull(mgr.detectActiveExecutor("shizuku", 21));
        assertNull(mgr.detectActiveExecutor("shizuku", 23));
        assertFalse("Shizuku MUST NOT be loaded when sdkInt < 24", shizukuLoaded.get());
    }

    @Test
    public void testFallsBackToShizukuOnApi23PlusWhenRootUnavailable() {
        ExecutorManager mgr = new ExecutorManager(
                fakeExec("Root", false),
                new ExecutorManager.ExecutorSupplier() {
                    @Override public ShellExecutor get() {
                        return fakeExec("Shizuku", true);
                    }
                }
        );
        ShellExecutor active = mgr.detectActiveExecutor("auto", 30);
        assertNotNull(active);
        assertEquals("Shizuku", active.getModeName());
    }

    @Test
    public void testReturnsNullWhenNeitherAvailable() {
        ExecutorManager mgr = new ExecutorManager(
                fakeExec("Root", false),
                new ExecutorManager.ExecutorSupplier() {
                    @Override public ShellExecutor get() {
                        return fakeExec("Shizuku", false);
                    }
                }
        );
        assertNull(mgr.detectActiveExecutor("auto", 34));
    }
}
