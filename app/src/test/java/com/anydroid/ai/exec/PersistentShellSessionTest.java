package com.anydroid.ai.exec;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.Test;
import static org.junit.Assert.*;

public class PersistentShellSessionTest {

    @Test
    public void testTracksWorkingDirectoryAndPrependsExtraPaths() {
        final List<String> seenWrapped = new ArrayList<>();
        ShellExecutor fake = new ShellExecutor() {
            @Override public String getModeName() { return "Root"; }
            @Override public boolean isAvailable() { return true; }
            @Override
            public ExecResult exec(String command, int timeoutSec, AtomicBoolean cancelFlag) {
                seenWrapped.add(command);
                if (seenWrapped.size() == 1) {
                    return ExecResult.ok("ok\n__ANYDROID_CWD__:/data/local/tmp", 10);
                }
                return ExecResult.ok("file.txt\n__ANYDROID_CWD__:/data/local/tmp", 8);
            }
        };

        PersistentShellSession session = new PersistentShellSession();
        session.setExtraPathPrefix("/data/local/tmp/anydroid-bin:/data/data/com.termux/files/usr/bin");

        ExecResult r1 = session.exec(fake, "cd /data/local/tmp && echo ok", 15, new AtomicBoolean(false));
        assertEquals(0, r1.exitCode);
        assertEquals("ok", r1.output);
        assertEquals("/data/local/tmp", session.getCurrentDir());
        assertTrue(seenWrapped.get(0).contains("PATH=\"/data/local/tmp/anydroid-bin:/data/data/com.termux/files/usr/bin:$PATH\""));

        ExecResult r2 = session.exec(fake, "ls", 15, new AtomicBoolean(false));
        assertTrue("Second command must cd into tracked cwd", seenWrapped.get(1).contains("cd '/data/local/tmp'"));
        assertEquals("file.txt", r2.output);

        session.reset();
        assertEquals("/", session.getCurrentDir());
    }
}
