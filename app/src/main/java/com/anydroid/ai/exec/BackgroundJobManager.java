package com.anydroid.ai.exec;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

public class BackgroundJobManager {
    private static final int MAX_LOG_CHARS = 16384;
    private static final AtomicInteger SEQ = new AtomicInteger(1);

    public static final class JobInfo {
        public final String id;
        public final String commandLabel;
        public final long startedAt;
        final Process process;
        final StringBuilder logBuf = new StringBuilder();
        volatile boolean running = true;
        volatile int exitCode = 0;

        JobInfo(String id, String commandLabel, Process process) {
            this.id = id;
            this.commandLabel = commandLabel;
            this.startedAt = System.currentTimeMillis();
            this.process = process;
        }

        synchronized void appendLog(String line) {
            logBuf.append(line).append('\n');
            if (logBuf.length() > MAX_LOG_CHARS) {
                logBuf.delete(0, logBuf.length() - MAX_LOG_CHARS);
            }
        }

        public synchronized String snapshotLog() {
            return logBuf.toString();
        }
    }

    private final Map<String, JobInfo> jobs = new LinkedHashMap<>();

    public synchronized JobInfo startShellJob(boolean asRoot, String command, String cwd, String extraPath) throws Exception {
        StringBuilder full = new StringBuilder();
        if (extraPath != null && !extraPath.isEmpty()) {
            full.append("export PATH=\"").append(extraPath.replace("\"", "")).append(":$PATH\"; ");
        }
        if (cwd != null && !cwd.isEmpty() && !"/".equals(cwd)) {
            full.append("cd '").append(cwd.replace("'", "'\\''")).append("' 2>/dev/null; ");
        }
        full.append(command).append("\nexit $?\n");

        ProcessBuilder pb = asRoot ? new ProcessBuilder("su") : new ProcessBuilder("sh");
        pb.redirectErrorStream(true);
        Process p = pb.start();
        OutputStream os = p.getOutputStream();
        os.write(full.toString().getBytes(StandardCharsets.UTF_8));
        os.flush();
        os.close();
        return registerProcess(p, command);
    }

    public synchronized JobInfo startRawProcess(String[] argv, String label) throws Exception {
        ProcessBuilder pb = new ProcessBuilder(argv);
        pb.redirectErrorStream(true);
        Process p = pb.start();
        return registerProcess(p, label);
    }

    private JobInfo registerProcess(final Process p, String label) {
        String id = "job_" + SEQ.getAndIncrement();
        final JobInfo info = new JobInfo(id, label != null ? label : "", p);
        jobs.put(id, info);
        Thread reader = new Thread(new Runnable() {
            @Override
            public void run() {
                try (BufferedReader br = new BufferedReader(
                        new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = br.readLine()) != null) {
                        info.appendLog(line);
                    }
                } catch (Throwable ignored) {
                } finally {
                    try {
                        info.exitCode = p.waitFor();
                    } catch (Throwable ignored) {
                        info.exitCode = -1;
                    }
                    info.running = false;
                }
            }
        }, "ad-bg-" + id);
        reader.setDaemon(true);
        reader.start();
        return info;
    }

    public synchronized String formatJobList() {
        if (jobs.isEmpty()) return "(no background jobs)";
        StringBuilder sb = new StringBuilder();
        for (JobInfo j : jobs.values()) {
            long sec = Math.max(0L, (System.currentTimeMillis() - j.startedAt) / 1000L);
            sb.append(j.id).append(" | ")
                    .append(j.running ? "RUNNING" : ("EXITED(" + j.exitCode + ")"))
                    .append(" | ").append(sec).append("s | ")
                    .append(j.commandLabel.length() > 60 ? j.commandLabel.substring(0, 60) + "…" : j.commandLabel)
                    .append('\n');
        }
        return sb.toString().trim();
    }

    public synchronized String getJobLogs(String jobId) {
        JobInfo j = jobs.get(jobId);
        if (j == null) return "[ERROR] Unknown job_id: " + jobId;
        String log = j.snapshotLog();
        String state = j.running ? "RUNNING" : ("EXITED(" + j.exitCode + ")");
        return "[" + j.id + " " + state + "]\n" + (log.isEmpty() ? "(no output yet)" : log);
    }

    public synchronized boolean killJob(String jobId) {
        JobInfo j = jobs.get(jobId);
        if (j == null) return false;
        try {
            j.process.destroy();
            try {
                j.process.getClass().getMethod("destroyForcibly").invoke(j.process);
            } catch (Throwable ignored) {
            }
        } catch (Throwable ignored) {
        }
        j.running = false;
        return true;
    }

    public synchronized void killAll() {
        for (String id : jobs.keySet()) {
            killJob(id);
        }
    }
}
