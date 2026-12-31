package com.anydroid.ai.net;

import com.anydroid.ai.model.ApiProfile;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import static org.junit.Assert.*;

public class OpenAiClientTest {
    private ServerSocket serverSocket;
    private String baseUrl;
    private volatile int mockStatus = 200;
    private volatile String mockBody = "{}";
    private final AtomicReference<String> capturedBody = new AtomicReference<>();
    private final AtomicReference<String> capturedPath = new AtomicReference<>();

    @Before
    public void setUp() throws Exception {
        serverSocket = new ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"));
        baseUrl = "http://127.0.0.1:" + serverSocket.getLocalPort();
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                while (!serverSocket.isClosed()) {
                    try (Socket s = serverSocket.accept()) {
                        handleSocket(s);
                    } catch (IOException ignored) {
                    }
                }
            }
        });
        t.setDaemon(true);
        t.start();
    }

    private void handleSocket(Socket s) throws IOException {
        InputStream in = new BufferedInputStream(s.getInputStream());
        ByteArrayOutputStream headerBuf = new ByteArrayOutputStream();
        int prev = -1, b;
        int crlfCount = 0;
        while ((b = in.read()) != -1) {
            headerBuf.write(b);
            if (prev == '\r' && b == '\n') {
                crlfCount++;
                if (crlfCount == 2) break;
            } else if (b != '\r') {
                crlfCount = 0;
            }
            prev = b;
        }
        String headers = new String(headerBuf.toByteArray(), StandardCharsets.ISO_8859_1);
        String[] lines = headers.split("\r\n");
        if (lines.length > 0) {
            String[] parts = lines[0].split(" ");
            if (parts.length >= 2) capturedPath.set(parts[1]);
        }
        int contentLen = 0;
        for (String line : lines) {
            if (line.toLowerCase().startsWith("content-length:")) {
                contentLen = Integer.parseInt(line.substring(15).trim());
            }
        }
        byte[] bodyBytes = new byte[contentLen];
        int read = 0;
        while (read < contentLen) {
            int n = in.read(bodyBytes, read, contentLen - read);
            if (n == -1) break;
            read += n;
        }
        capturedBody.set(new String(bodyBytes, StandardCharsets.UTF_8));

        byte[] resp = mockBody.getBytes(StandardCharsets.UTF_8);
        OutputStream out = s.getOutputStream();
        String respHeader = "HTTP/1.1 " + mockStatus + " OK\r\n"
                + "Content-Type: application/json\r\n"
                + "Content-Length: " + resp.length + "\r\n"
                + "Connection: close\r\n\r\n";
        out.write(respHeader.getBytes(StandardCharsets.ISO_8859_1));
        out.write(resp);
        out.flush();
    }

    @After
    public void tearDown() throws Exception {
        if (serverSocket != null) {
            serverSocket.close();
        }
    }

    @Test
    public void testNormalizeChatUrl() {
        assertEquals("https://api.deepseek.com/v1/chat/completions",
                OpenAiClient.normalizeChatUrl("https://api.deepseek.com"));
        assertEquals("https://api.deepseek.com/v1/chat/completions",
                OpenAiClient.normalizeChatUrl("https://api.deepseek.com/v1/"));
        assertEquals("https://x.com/custom/chat/completions",
                OpenAiClient.normalizeChatUrl("https://x.com/custom/chat/completions"));
        assertEquals("https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions",
                OpenAiClient.normalizeChatUrl("https://dashscope.aliyuncs.com/compatible-mode/v1"));
    }

    @Test
    public void testOmitsBlankOptionalParamsAndToolsWhenDisabled() throws Exception {
        mockStatus = 200;
        mockBody = "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"hi\"}}]}";

        ApiProfile p = new ApiProfile("1", "test", baseUrl + "/v1/", "sk-test", "deepseek-chat", null, null);
        JSONArray msgs = new JSONArray().put(new JSONObject().put("role", "user").put("content", "hello"));
        OpenAiResponse r = new OpenAiClient().chatCompletion(p, msgs, false, new AtomicBoolean(false));

        assertTrue(r.success);
        assertEquals("hi", r.assistantText);
        assertEquals("/v1/chat/completions", capturedPath.get());
        JSONObject req = new JSONObject(capturedBody.get());
        assertFalse(req.has("temperature"));
        assertFalse(req.has("max_tokens"));
        assertFalse(req.has("tools"));
    }

    @Test
    public void testParsesMultiToolCallsAndReasoningContent() throws Exception {
        mockStatus = 200;
        mockBody = "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":null,"
                + "\"reasoning_content\":\"thinking step\","
                + "\"extra_content\":{\"google\":{\"thought_signature\":\"sig999\"}},"
                + "\"tool_calls\":["
                + "{\"id\":\"call_a\",\"type\":\"function\",\"function\":{\"name\":\"run_shell\",\"arguments\":\"{\\\"command\\\":\\\"id\\\"}\"}},"
                + "{\"id\":\"call_b\",\"type\":\"function\",\"function\":{\"name\":\"run_shell\",\"arguments\":\"{\\\"command\\\":\\\"uname -a\\\"}\"}}"
                + "]}}]}";

        ApiProfile p = new ApiProfile("1", "test", baseUrl, "sk-test", "deepseek-reasoner", 0.3, 1024);
        JSONArray msgs = new JSONArray().put(new JSONObject().put("role", "user").put("content", "check"));
        OpenAiResponse r = new OpenAiClient().chatCompletion(p, msgs, true, new AtomicBoolean(false));

        assertTrue(r.success);
        assertEquals("thinking step", r.reasoningText);
        assertEquals(2, r.toolCalls.size());
        assertEquals("call_a", r.toolCalls.get(0).id);
        assertEquals("run_shell", r.toolCalls.get(0).name);
        assertTrue(r.rawMessageJson.contains("sig999"));
        assertTrue(r.rawMessageJson.contains("thinking step"));

        JSONObject req = new JSONObject(capturedBody.get());
        assertTrue(req.has("tools"));
        assertEquals("Pure minimal mode exposes only the single universal run_shell tool", 1, req.getJSONArray("tools").length());
        assertEquals("run_shell", req.getJSONArray("tools").getJSONObject(0).getJSONObject("function").getString("name"));
        assertEquals(0.3, req.getDouble("temperature"), 0.001);
        assertEquals(1024, req.getInt("max_tokens"));
    }

    @Test
    public void testHandlesHttp401AndNonJsonErrorGracefully() throws Exception {
        mockStatus = 401;
        mockBody = "<html><body>401 Unauthorized</body></html>";

        ApiProfile p = new ApiProfile("1", "test", baseUrl + "/v1", "bad-key", "m", null, null);
        JSONArray msgs = new JSONArray().put(new JSONObject().put("role", "user").put("content", "hi"));
        OpenAiResponse r = new OpenAiClient().chatCompletion(p, msgs, false, new AtomicBoolean(false));

        assertFalse(r.success);
        assertEquals(401, r.httpCode);
        assertNotNull(r.errorMessage);
        assertTrue(r.errorMessage.contains("401"));
    }

    @Test
    public void testConnectionProbeOmitsMaxTokensForReasoningModelCompatibility() throws Exception {
        mockStatus = 200;
        mockBody = "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"\",\"reasoning_content\":\"OK\"}}]}";

        ApiProfile p = new ApiProfile("1", "reasoner", baseUrl + "/v1", "sk-test", "o3-mini", null, null);
        OpenAiResponse r = new OpenAiClient().testConnection(p);
        assertTrue(r.success);
        JSONObject req = new JSONObject(capturedBody.get());
        assertFalse("testConnection MUST omit max_tokens for reasoning models", req.has("max_tokens"));
    }

    @Test
    public void testParsesUsageTokensAndDurationAndThinkingLevel() throws Exception {
        mockStatus = 200;
        mockBody = "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"done\",\"reasoning_content\":\"plan\"}}],"
                + "\"usage\":{\"prompt_tokens\":320,\"completion_tokens\":85,\"total_tokens\":405}}";

        ApiProfile p = new ApiProfile("1", "test", baseUrl + "/v1", "sk-test", "o3-mini", null, null);
        JSONArray msgs = new JSONArray().put(new JSONObject().put("role", "user").put("content", "hi"));

        // Default thinking level omits extra params
        OpenAiResponse rDef = new OpenAiClient().chatCompletion(p, msgs, false, "default", new AtomicBoolean(false));
        assertTrue(rDef.success);
        assertEquals(320, rDef.promptTokens);
        assertEquals(85, rDef.completionTokens);
        assertTrue(rDef.durationMs >= 0);
        JSONObject reqDef = new JSONObject(capturedBody.get());
        assertFalse(reqDef.has("reasoning_effort"));
        assertFalse(reqDef.has("enable_thinking"));

        // High thinking level sends reasoning_effort="high"
        OpenAiResponse rHigh = new OpenAiClient().chatCompletion(p, msgs, false, "high", new AtomicBoolean(false));
        assertTrue(rHigh.success);
        JSONObject reqHigh = new JSONObject(capturedBody.get());
        assertEquals("high", reqHigh.getString("reasoning_effort"));

        // Off thinking level sends enable_thinking=false
        OpenAiResponse rOff = new OpenAiClient().chatCompletion(p, msgs, false, "off", new AtomicBoolean(false));
        assertTrue(rOff.success);
        JSONObject reqOff = new JSONObject(capturedBody.get());
        assertFalse(reqOff.getBoolean("enable_thinking"));
    }

    @Test
    public void testStreamsSseReasoningContentToolCallsAndUsage() throws Exception {
        mockStatus = 200;
        mockBody = "data: {\"choices\":[{\"delta\":{\"reasoning_content\":\"think1 \"}}]}\n\n"
                + "data: {\"choices\":[{\"delta\":{\"reasoning_content\":\"think2\"}}]}\n\n"
                + "data: {\"choices\":[{\"delta\":{\"content\":\"Hello \"}}]}\n\n"
                + "data: {\"choices\":[{\"delta\":{\"content\":\"World\"}}]}\n\n"
                + "data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"id\":\"call_s1\",\"type\":\"function\",\"function\":{\"name\":\"run_shell\",\"arguments\":\"{\\\"command\\\":\"}}]}}]}\n\n"
                + "data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"function\":{\"arguments\":\"\\\"id\\\"}\"}}]}}]}\n\n"
                + "data: {\"choices\":[],\"usage\":{\"prompt_tokens\":120,\"completion_tokens\":35}}\n\n"
                + "data: [DONE]\n\n";

        final StringBuilder rBuf = new StringBuilder();
        final StringBuilder cBuf = new StringBuilder();
        ApiProfile p = new ApiProfile("1", "stream", baseUrl + "/v1", "sk-test", "deepseek-reasoner", null, null);
        JSONArray msgs = new JSONArray().put(new JSONObject().put("role", "user").put("content", "hi"));

        OpenAiResponse r = new OpenAiClient().chatCompletionStream(p, msgs, true, "default", new AtomicBoolean(false),
                new OpenAiClient.StreamListener() {
                    @Override public void onReasoningDelta(String delta) { rBuf.append(delta); }
                    @Override public void onContentDelta(String delta) { cBuf.append(delta); }
                });

        assertTrue(r.success);
        assertEquals("think1 think2", rBuf.toString());
        assertEquals("Hello World", cBuf.toString());
        assertEquals("think1 think2", r.reasoningText);
        assertEquals("Hello World", r.assistantText);
        assertEquals(1, r.toolCalls.size());
        assertEquals("call_s1", r.toolCalls.get(0).id);
        assertEquals("{\"command\":\"id\"}", r.toolCalls.get(0).argumentsJson);
        assertEquals(120, r.promptTokens);
        assertEquals(35, r.completionTokens);
    }
}
