package com.anydroid.ai.exec;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;

public class RootExecutor implements ShellExecutor {
    private static final int MAX_CAPTURE_CHARS = 65536;

    @Override
    public String getModeName() {
        return "Root";
    }

    @Override
    public boolean isAvailable() {
        ExecResult r = exec("id", 4, new AtomicBoolean(false));
        return r.exitCode == 0 && r.output.contains("uid=0");
    }

    @Override
    public ExecResult exec(String command, int timeoutSec, AtomicBoolean cancelFlag) {
        long start = System.currentTimeMillis();
        int safeTimeout = Math.max(1, Math.min(300, timeoutSec));
        Process proc = null;
        try {
            ProcessBuilder pb = new ProcessBuilder("su", "-c", "sh");
            pb.redirectErrorStream(true);
            proc = pb.start();
            OutputStream os = proc.getOutputStream();
            os.write((command + "\nexit $?\n").getBytes(StandardCharsets.UTF_8));
            os.flush();
            os.close();

            return waitAndCapture(proc, start, safeTimeout, cancelFlag);
        } catch (Throwable t) {
            return new ExecResult(-1, "Root 执行失败: " + t.getMessage(),
                    System.currentTimeMillis() - start, false, false, null);
        } finally {
            if (proc != null) {
                try { proc.destroy(); } catch (Throwable ignored) {}
            }
        }
    }

    static ExecResult waitAndCapture(final Process proc, long startMs, int timeoutSec, AtomicBoolean cancelFlag) {
        final StringBuilder out = new StringBuilder();
        Thread reader = new Thread(new Runnable() {
            @Override
            public void run() {
                try (BufferedReader br = new BufferedReader(
                        new InputStreamReader(proc.getInputStream(), StandardCharsets.UTF_8))) {
                    char[] buf = new char[2048];
                    int n;
                    while ((n = br.read(buf)) != -1) {
                        synchronized (out) {
                            if (out.length() < MAX_CAPTURE_CHARS) {
                                int allow = Math.min(n, MAX_CAPTURE_CHARS - out.length());
                                out.append(buf, 0, allow);
                            }
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
        }, "ms-shell-reader");
        reader.setDaemon(true);
        reader.start();

        long deadline = startMs + timeoutSec * 1000L;
        while (true) {
            if (cancelFlag != null && cancelFlag.get()) {
                terminateProcess(proc);
                try { reader.join(300); } catch (InterruptedException ignored) {}
                return ExecResult.cancelled(snapshot(out), System.currentTimeMillis() - startMs);
            }
            try {
                int code = proc.exitValue();
                try { reader.join(500); } catch (InterruptedException ignored) {}
                return new ExecResult(code, snapshot(out), System.currentTimeMillis() - startMs, false, false, null);
            } catch (IllegalThreadStateException stillRunning) {
                if (System.currentTimeMillis() >= deadline) {
                    terminateProcess(proc);
                    try { reader.join(300); } catch (InterruptedException ignored) {}
                    return ExecResult.timeout(snapshot(out), System.currentTimeMillis() - startMs, timeoutSec);
                }
                try { Thread.sleep(80); } catch (InterruptedException ie) {
                    terminateProcess(proc);
                    try { reader.join(300); } catch (InterruptedException ignored) {}
                    return ExecResult.cancelled(snapshot(out), System.currentTimeMillis() - startMs);
                }
            }
        }
    }

    private static void terminateProcess(Process proc) {
        try { proc.destroy(); } catch (Throwable ignored) {}
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            try {
                if (proc.isAlive()) {
                    proc.destroyForcibly();
                }
            } catch (Throwable ignored) {}
        }
        try { proc.getInputStream().close(); } catch (Throwable ignored) {}
        try { proc.getErrorStream().close(); } catch (Throwable ignored) {}
    }

    private static String snapshot(StringBuilder sb) {
        synchronized (sb) {
            return sb.toString();
        }
    }
}
