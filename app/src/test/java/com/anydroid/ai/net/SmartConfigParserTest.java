package com.anydroid.ai.net;

import org.junit.Test;
import static org.junit.Assert.*;

public class SmartConfigParserTest {

    @Test
    public void testParsesUrlKeyAndModelFromMultiLineSnippet() {
        String text = "Base URL: https://api.qnaigc.com/v1\n"
                + "API Key: sk-fixture-0001\n"
                + "Model ID: qiniu/conatus-free";
        SmartConfigParser.ParsedConfig cfg = SmartConfigParser.parse(text);
        assertEquals("https://api.qnaigc.com/v1", cfg.baseUrl);
        assertEquals("sk-fixture-0001", cfg.apiKey);
        assertEquals("qiniu/conatus-free", cfg.model);
    }

    @Test
    public void testParsesBearerAndChatCompletionsUrl() {
        String text = "curl https://api.deepseek.com/v1/chat/completions -H \"Authorization: Bearer sk-demo-0002\" -d '{\"model\":\"deepseek-reasoner\"}'";
        SmartConfigParser.ParsedConfig cfg = SmartConfigParser.parse(text);
        assertEquals("https://api.deepseek.com/v1", cfg.baseUrl);
        assertEquals("sk-demo-0002", cfg.apiKey);
        assertEquals("deepseek-reasoner", cfg.model);
    }

    @Test
    public void testHandlesKeyOnlyOrEmptyGracefully() {
        SmartConfigParser.ParsedConfig onlyKey = SmartConfigParser.parse("sk-only-0003");
        assertEquals("", onlyKey.baseUrl);
        assertEquals("sk-only-0003", onlyKey.apiKey);
        assertEquals("", onlyKey.model);

        SmartConfigParser.ParsedConfig empty = SmartConfigParser.parse("   ");
        assertEquals("", empty.baseUrl);
        assertEquals("", empty.apiKey);
        assertEquals("", empty.model);
    }
}
