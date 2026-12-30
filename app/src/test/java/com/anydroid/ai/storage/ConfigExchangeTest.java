package com.anydroid.ai.storage;

import com.anydroid.ai.model.ApiProvider;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class ConfigExchangeTest {

    @Test
    public void testExportAndImportWithSecretsAndRedacted() throws Exception {
        ApiProvider p1 = new ApiProvider("p1", "DeepSeek", "https://api.deepseek.com/v1",
                "sk-secret-12345678", Arrays.asList("deepseek-chat", "deepseek-reasoner"),
                "deepseek-reasoner", 0.5, null);

        String withKeyJson = ConfigExchange.exportProvidersJson(Arrays.asList(p1), true);
        assertTrue(withKeyJson.contains("sk-secret-12345678"));
        List<ApiProvider> imported = ConfigExchange.importProvidersJson(withKeyJson);
        assertEquals(1, imported.size());
        assertEquals("sk-secret-12345678", imported.get(0).apiKey);
        assertEquals(2, imported.get(0).models.size());
        assertEquals("deepseek-reasoner", imported.get(0).selectedModel);

        String redactedJson = ConfigExchange.exportProvidersJson(Arrays.asList(p1), false);
        assertFalse("Redacted export MUST NOT leak apiKey", redactedJson.contains("sk-secret-12345678"));
        List<ApiProvider> importedRedacted = ConfigExchange.importProvidersJson(redactedJson);
        assertEquals(1, importedRedacted.size());
        assertEquals("", importedRedacted.get(0).apiKey);
    }

    @Test
    public void testMigratesLegacyV1ProfilesIntoGroupedProviders() throws Exception {
        String legacyJson = "["
                + "{\"id\":\"a\",\"name\":\"七牛\",\"baseUrl\":\"https://api.qnaigc.com/v1\",\"apiKey\":\"sk-q1\",\"model\":\"qiniu/conatus-free\"},"
                + "{\"id\":\"b\",\"name\":\"七牛2\",\"baseUrl\":\"https://api.qnaigc.com/v1/\",\"apiKey\":\"sk-q1\",\"model\":\"deepseek-v3\"}"
                + "]";
        List<ApiProvider> migrated = ConfigExchange.migrateLegacyProfilesJson(legacyJson);
        assertEquals("Same baseUrl + apiKey should merge into one provider with 2 models", 1, migrated.size());
        assertEquals(2, migrated.get(0).models.size());
        assertTrue(migrated.get(0).models.contains("qiniu/conatus-free"));
        assertTrue(migrated.get(0).models.contains("deepseek-v3"));
    }
}
