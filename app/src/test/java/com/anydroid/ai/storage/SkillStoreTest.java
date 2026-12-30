package com.anydroid.ai.storage;

import com.anydroid.ai.model.SkillCard;
import java.io.File;
import java.util.List;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class SkillStoreTest {
    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    @Test
    public void testLoadsFiveBuiltInSkillsAndSupportsAiSavedSkillAndMarkdownRoundTrip() throws Exception {
        File root = tmp.newFolder("skills");
        SkillStore store = new SkillStore(root);

        List<SkillCard> all = store.listAll();
        assertTrue("Must include 5 built-in admin skills", all.size() >= 5);
        assertNotNull(store.findById("app-governance"));
        assertNotNull(store.findById("battery-magisk"));
        assertNotNull(store.findById("system-deep-control"));
        assertNotNull(store.findById("net-firewall-diag"));
        assertNotNull(store.findById("legacy-kitkat-rescue"));

        // AI saves a newly discovered skill with script
        SkillCard saved = store.saveCustomSkill("mi4-boost", "小米4省电包", "关闭动画并冻结闲置应用",
                "# 小米4省电步骤\n1. settings put global window_animation_scale 0",
                "#!/system/bin/sh\nsettings put global window_animation_scale 0\n");
        assertNotNull(saved);
        assertTrue(saved.enabled);
        assertNotNull(store.findById("mi4-boost"));
        assertTrue(store.getScriptFile("mi4-boost").exists());

        // Progressive disclosure catalog stays compact (summary only, not full markdown body)
        String catalog = store.buildEnabledCatalogPrompt();
        assertTrue(catalog.contains("mi4-boost"));
        assertTrue(catalog.contains("关闭动画并冻结闲置应用"));
        assertFalse("Catalog should not dump full markdown body", catalog.contains("# 小米4省电步骤"));

        // Export & re-import SKILL.md round-trip
        String md = SkillStore.exportToMarkdown(saved);
        SkillCard parsed = SkillStore.parseFromMarkdown("imported-1", md);
        assertEquals("小米4省电包", parsed.title);
        assertEquals("关闭动画并冻结闲置应用", parsed.summary);
        assertTrue(parsed.markdownContent.contains("window_animation_scale"));
    }
}
