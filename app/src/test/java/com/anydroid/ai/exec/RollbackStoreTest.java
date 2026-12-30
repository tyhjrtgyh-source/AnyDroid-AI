package com.anydroid.ai.exec;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class RollbackStoreTest {
    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    @Test
    public void testSnapshotBackupAndRestoreContent() throws Exception {
        File backupDir = tmp.newFolder("rollback");
        RollbackStore store = new RollbackStore(backupDir);

        RollbackStore.Snapshot snap = store.saveSnapshot("/data/adb/service.d/99-charge.sh", "#!/system/bin/sh\necho old\n");
        assertNotNull(snap);
        assertTrue(snap.id.length() > 4);

        List<RollbackStore.Snapshot> list = store.listSnapshots();
        assertEquals(1, list.size());
        assertEquals("/data/adb/service.d/99-charge.sh", list.get(0).targetPath);

        String restored = store.readSnapshotContent(snap.id);
        assertEquals("#!/system/bin/sh\necho old\n", restored);
    }
}
