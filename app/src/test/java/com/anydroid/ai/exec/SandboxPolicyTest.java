package com.anydroid.ai.exec;

import org.junit.Test;
import static org.junit.Assert.*;

public class SandboxPolicyTest {

    @Test
    public void testLevel0ReadOnlyAllowsReadsAndBlocksWrites() {
        assertEquals(SandboxPolicy.Decision.ALLOW,
                SandboxPolicy.evaluate(SandboxPolicy.LEVEL_READONLY, "dumpsys battery | grep level").decision);
        assertEquals(SandboxPolicy.Decision.ALLOW,
                SandboxPolicy.evaluate(SandboxPolicy.LEVEL_READONLY, "getprop ro.product.model && pm list packages -3").decision);
        assertEquals(SandboxPolicy.Decision.DENY,
                SandboxPolicy.evaluate(SandboxPolicy.LEVEL_READONLY, "echo hi > /sdcard/a.txt").decision);
        assertEquals(SandboxPolicy.Decision.DENY,
                SandboxPolicy.evaluate(SandboxPolicy.LEVEL_READONLY, "am force-stop com.example.app").decision);
    }

    @Test
    public void testLevel1SandboxAllowsSandboxDirAndAsksApprovalForOutsideOrSystemWrites() {
        assertEquals(SandboxPolicy.Decision.ALLOW,
                SandboxPolicy.evaluate(SandboxPolicy.LEVEL_SANDBOX, "echo test > /data/local/tmp/anydroid_sandbox/note.txt").decision);
        assertEquals(SandboxPolicy.Decision.ALLOW,
                SandboxPolicy.evaluate(SandboxPolicy.LEVEL_SANDBOX, "dumpsys battery").decision);
        assertEquals(SandboxPolicy.Decision.ASK_APPROVAL,
                SandboxPolicy.evaluate(SandboxPolicy.LEVEL_SANDBOX, "settings put global window_animation_scale 0").decision);
        assertEquals(SandboxPolicy.Decision.ASK_APPROVAL,
                SandboxPolicy.evaluate(SandboxPolicy.LEVEL_SANDBOX, "pm uninstall com.example.bloat").decision);
    }

    @Test
    public void testLevel2AdminAllowsNormalOpsAndAsksApprovalForHighRisk() {
        assertEquals(SandboxPolicy.Decision.ALLOW,
                SandboxPolicy.evaluate(SandboxPolicy.LEVEL_ADMIN, "settings put system screen_off_timeout 180000").decision);
        assertEquals(SandboxPolicy.Decision.ALLOW,
                SandboxPolicy.evaluate(SandboxPolicy.LEVEL_ADMIN, "am force-stop com.example.app").decision);
        assertEquals(SandboxPolicy.Decision.ASK_APPROVAL,
                SandboxPolicy.evaluate(SandboxPolicy.LEVEL_ADMIN, "pm uninstall com.example.app").decision);
        assertEquals(SandboxPolicy.Decision.ASK_APPROVAL,
                SandboxPolicy.evaluate(SandboxPolicy.LEVEL_ADMIN, "reboot").decision);
        assertEquals(SandboxPolicy.Decision.ASK_APPROVAL,
                SandboxPolicy.evaluate(SandboxPolicy.LEVEL_ADMIN, "iptables -I OUTPUT -j DROP").decision);
    }

    @Test
    public void testLevel3UnrestrictedAllowsAllExceptHardBrickGuard() {
        assertEquals(SandboxPolicy.Decision.ALLOW,
                SandboxPolicy.evaluate(SandboxPolicy.LEVEL_UNRESTRICTED, "pm uninstall com.example.app").decision);
        assertEquals(SandboxPolicy.Decision.ALLOW,
                SandboxPolicy.evaluate(SandboxPolicy.LEVEL_UNRESTRICTED, "reboot").decision);
        assertEquals(SandboxPolicy.Decision.DENY,
                SandboxPolicy.evaluate(SandboxPolicy.LEVEL_UNRESTRICTED, "rm -rf /").decision);
    }
}
