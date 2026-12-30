package com.anydroid.ai.exec;

import org.junit.Test;
import static org.junit.Assert.*;

public class BackgroundJobManagerTest {

    @Test
    public void testStartListLogsAndKillJob() throws Exception {
        BackgroundJobManager mgr = new BackgroundJobManager();
        String[] cmd = isWindows()
                ? new String[]{"cmd.exe", "/c", "echo hello_bg && ping -n 6 127.0.0.1 >nul"}
                : new String[]{"sh", "-c", "echo hello_bg; sleep 5"};

        BackgroundJobManager.JobInfo job = mgr.startRawProcess(cmd, "test bg");
        assertNotNull(job);
        assertNotNull(job.id);
        Thread.sleep(300);

        String list = mgr.formatJobList();
        assertTrue(list.contains(job.id));

        String logs = mgr.getJobLogs(job.id);
        assertTrue("Background job stdout should be captured: " + logs, logs.contains("hello_bg"));

        boolean killed = mgr.killJob(job.id);
        assertTrue(killed);
    }

    private static boolean isWindows() {
        String os = System.getProperty("os.name", "").toLowerCase();
        return os.contains("win");
    }
}
