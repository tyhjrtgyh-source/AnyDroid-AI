package com.anydroid.ai.exec;

import android.content.pm.PackageManager;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;
import rikka.shizuku.Shizuku;

/**
 * Isolated behind Build.VERSION.SDK_INT >= 23 in ExecutorManager so Android 4.4 / 5.x
 * never loads this class or any rikka.shizuku bytecode.
 */
public class ShizukuBridge implements ShellExecutor {

    @Override
    public String getModeName() {
        return "Shizuku";
    }

    @Override
    public boolean isAvailable() {
        try {
            return Shizuku.pingBinder()
                    && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean isBinderAlive() {
        try {
            return Shizuku.pingBinder();
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean requestPermissionIfNeeded(int requestCode) {
        try {
            if (!Shizuku.pingBinder()) return false;
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) return true;
            if (!Shizuku.shouldShowRequestPermissionRationale()) {
                Shizuku.requestPermission(requestCode);
            } else {
                Shizuku.requestPermission(requestCode);
            }
            return false;
        } catch (Throwable t) {
            return false;
        }
    }

    @Override
    public ExecResult exec(String command, int timeoutSec, AtomicBoolean cancelFlag) {
        long start = System.currentTimeMillis();
        int safeTimeout = Math.max(1, Math.min(300, timeoutSec));
        Process proc = null;
        try {
            // Invoke Shizuku.newProcess via reflection to remain compatible across Shizuku 13.x versions
            Method m = Shizuku.class.getDeclaredMethod("newProcess", String[].class, String[].class, String.class);
            m.setAccessible(true);
            proc = (Process) m.invoke(null, new String[]{"sh"}, null, null);
            if (proc == null) {
                return new ExecResult(-1, "Shizuku 创建进程返回空", System.currentTimeMillis() - start, false, false, null);
            }
            OutputStream os = proc.getOutputStream();
            os.write((command + "\nexit $?\n").getBytes(StandardCharsets.UTF_8));
            os.flush();
            os.close();
            return RootExecutor.waitAndCapture(proc, start, safeTimeout, cancelFlag);
        } catch (Throwable t) {
            return new ExecResult(-1, "Shizuku 执行失败: " + t.getMessage(),
                    System.currentTimeMillis() - start, false, false, null);
        } finally {
            if (proc != null) {
                try { proc.destroy(); } catch (Throwable ignored) {}
            }
        }
    }
}
