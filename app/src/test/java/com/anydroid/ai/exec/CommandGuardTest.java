package com.anydroid.ai.exec;

import org.junit.Test;
import static org.junit.Assert.*;

public class CommandGuardTest {

    @Test
    public void testBlocksDestructiveBlockWritesAndFormats() {
        assertNotNull(CommandGuard.check("dd if=/dev/zero of=/dev/block/mmcblk0 bs=1M"));
        assertNotNull(CommandGuard.check("dd  if=/dev/zero   of=\"/dev/block/sda\""));
        assertNotNull(CommandGuard.check("mkfs.ext4 /dev/block/sda1"));
        assertNotNull(CommandGuard.check("blkdiscard /dev/block/mmcblk0"));
        assertNotNull(CommandGuard.check("recovery --wipe_data"));
    }

    @Test
    public void testBlocksRootAndCorePartitionRecursiveDeletesIncludingChained() {
        assertNotNull(CommandGuard.check("rm -rf /"));
        assertNotNull(CommandGuard.check("rm -rf /*"));
        assertNotNull(CommandGuard.check("rm -fr /system"));
        assertNotNull(CommandGuard.check("echo ok; rm -rf \"/data\""));
        assertNotNull(CommandGuard.check("ls && rm -rf /sdcard/"));
        assertNotNull(CommandGuard.check("rm -r -f /vendor"));
        assertNotNull(CommandGuard.check("rm -rf /boot"));
        assertNotNull(CommandGuard.check("echo $(rm -rf /data)"));
        assertNotNull(CommandGuard.check("(rm -rf /system)"));
        assertNotNull(CommandGuard.check("`rm -rf /data`"));
        assertNotNull(CommandGuard.check("r\\m -rf /data"));
        assertNotNull(CommandGuard.check("rm -rf //data/."));
        assertNotNull(CommandGuard.check("/system/bin/dd if=/dev/zero of=/dev/block/mmcblk0"));
        assertNotNull(CommandGuard.check("/system/bin/mkfs.ext4 /dev/block/sda1"));
        assertNotNull(CommandGuard.check("dd if=/dev/zero of=/dev/block"));
    }

    @Test
    public void testAllowsNormalAndSafeTempCommands() {
        assertNull(CommandGuard.check("rm -rf /data/local/tmp/ui.xml"));
        assertNull(CommandGuard.check("rm -f /sdcard/Download/test.txt"));
        assertNull(CommandGuard.check("dumpsys battery | grep level"));
        assertNull(CommandGuard.check("settings put system screen_brightness 128"));
        assertNull(CommandGuard.check("pm list packages -3"));
        assertNull(CommandGuard.check("uiautomator dump /data/local/tmp/ui.xml"));
    }
}
