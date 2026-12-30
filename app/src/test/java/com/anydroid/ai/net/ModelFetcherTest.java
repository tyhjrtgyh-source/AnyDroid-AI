package com.anydroid.ai.net;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import static org.junit.Assert.*;

public class ModelFetcherTest {
    private ServerSocket serverSocket;
    private String baseUrl;
    private volatile int mockStatus = 200;
    private volatile String mockBody = "{}";
    private final AtomicReference<String> capturedPath = new AtomicReference<>();
    private final AtomicReference<String> capturedAuth = new AtomicReference<>();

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
        for (String line : lines) {
            if (line.toLowerCase().startsWith("authorization:")) {
                capturedAuth.set(line.substring(14).trim());
            }
        }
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
        if (serverSocket != null) serverSocket.close();
    }

    @Test
    public void testNormalizeModelsUrl() {
        assertEquals("https://api.deepseek.com/v1/models",
                ModelFetcher.normalizeModelsUrl("https://api.deepseek.com"));
        assertEquals("https://api.deepseek.com/v1/models",
                ModelFetcher.normalizeModelsUrl("https://api.deepseek.com/v1/"));
        assertEquals("https://api.deepseek.com/v1/models",
                ModelFetcher.normalizeModelsUrl("https://api.deepseek.com/v1/chat/completions"));
        assertEquals("https://dashscope.aliyuncs.com/compatible-mode/v1/models",
                ModelFetcher.normalizeModelsUrl("https://dashscope.aliyuncs.com/compatible-mode/v1"));
    }

    @Test
    public void testFetchesAndSortsModels() {
        mockStatus = 200;
        mockBody = "{\"data\":[{\"id\":\"z-model\"},{\"id\":\"a-model\"},{\"id\":\"m-model\"}]}";
        ModelFetcher.FetchResult res = ModelFetcher.fetchModels(baseUrl + "/v1", "sk-test-token");
        assertTrue(res.success);
        assertEquals("/v1/models", capturedPath.get());
        assertEquals("Bearer sk-test-token", capturedAuth.get());
        assertEquals(3, res.models.size());
        assertEquals("a-model", res.models.get(0));
        assertEquals("m-model", res.models.get(1));
        assertEquals("z-model", res.models.get(2));
    }

    @Test
    public void testHandlesHttpErrorGracefully() {
        mockStatus = 403;
        mockBody = "{\"error\":\"forbidden\"}";
        ModelFetcher.FetchResult res = ModelFetcher.fetchModels(baseUrl, "bad");
        assertFalse(res.success);
        assertTrue(res.errorMessage.contains("403"));
    }
}
