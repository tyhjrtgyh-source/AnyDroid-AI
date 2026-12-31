package com.anydroid.ai.net;

import com.anydroid.ai.model.ApiProfile;
import com.anydroid.ai.model.ToolCall;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

public class OpenAiClient {
    public static final String THINKING_DEFAULT = "default";
    public static final String THINKING_OFF = "off";
    public static final String THINKING_LOW = "low";
    public static final String THINKING_MEDIUM = "medium";
    public static final String THINKING_HIGH = "high";

    public interface StreamListener {
        void onReasoningDelta(String delta);
        void onContentDelta(String delta);
    }

    private static final int CONNECT_TIMEOUT_MS = 20000;
    private static final int READ_TIMEOUT_MS = 120000;
    private static final int MAX_RESPONSE_BYTES = 2 * 1024 * 1024;
    private final AtomicReference<HttpURLConnection> activeConn = new AtomicReference<>();

    public void abortCurrentRequest() {
        final HttpURLConnection conn = activeConn.getAndSet(null);
        if (conn != null) {
            Thread t = new Thread(new Runnable() {
                @Override
                public void run() {
                    try { conn.disconnect(); } catch (Throwable ignored) {}
                }
            }, "ad-http-abort");
            t.setDaemon(true);
            t.start();
        }
    }

    public static String normalizeChatUrl(String baseUrl) {
        if (baseUrl == null) return "";
        String u = baseUrl.trim();
        while (u.endsWith("/")) {
            u = u.substring(0, u.length() - 1);
        }
        if (u.endsWith("/chat/completions")) {
            return u;
        }
        if (u.endsWith("/v1") || u.endsWith("/v1beta") || u.endsWith("/compatible-mode/v1")) {
            return u + "/chat/completions";
        }
        int schemeIdx = u.indexOf("://");
        String afterHost = schemeIdx >= 0 ? u.substring(schemeIdx + 3) : u;
        if (afterHost.contains("/")) {
            return u + "/chat/completions";
        }
        return u + "/v1/chat/completions";
    }

    public static JSONArray buildRunShellToolSpec() throws JSONException {
        JSONObject cmdProp = new JSONObject()
                .put("type", "string")
                .put("description", "Full sh command string (supports pipes, scripts, cd, background nohup, etc.)");
        JSONObject timeoutProp = new JSONObject()
                .put("type", "integer")
                .put("description", "Command timeout in seconds (default 30, max 300)");
        JSONObject props = new JSONObject()
                .put("command", cmdProp)
                .put("timeout_sec", timeoutProp);
        JSONObject params = new JSONObject()
                .put("type", "object")
                .put("properties", props)
                .put("required", new JSONArray().put("command"));
        JSONObject fn = new JSONObject()
                .put("name", "run_shell")
                .put("description", "Run any administrator sh command on this Android device (Root / Shizuku / A11y). Working directory is preserved across calls.")
                .put("parameters", params);
        return new JSONArray().put(new JSONObject().put("type", "function").put("function", fn));
    }

    public OpenAiResponse testConnection(ApiProfile profile) {
        try {
            JSONArray msgs = new JSONArray()
                    .put(new JSONObject().put("role", "user").put("content", "Reply with OK only."));
            ApiProfile probe = new ApiProfile(profile.id, profile.name, profile.baseUrl,
                    profile.apiKey, profile.model, null, null);
            return chatCompletion(probe, msgs, false, THINKING_DEFAULT, new AtomicBoolean(false));
        } catch (Throwable t) {
            return OpenAiResponse.error(0, "Test request failed: " + t.getMessage());
        }
    }

    public OpenAiResponse chatCompletion(ApiProfile profile, JSONArray messages,
                                         boolean includeTools, AtomicBoolean cancelFlag) {
        return chatCompletion(profile, messages, includeTools, THINKING_DEFAULT, cancelFlag);
    }

    public OpenAiResponse chatCompletion(ApiProfile profile, JSONArray messages,
                                         boolean includeTools, String thinkingLevel,
                                         AtomicBoolean cancelFlag) {
        return executeRequest(profile, messages, includeTools, thinkingLevel, false, cancelFlag, null);
    }

    public OpenAiResponse chatCompletionStream(ApiProfile profile, JSONArray messages,
                                               boolean includeTools, String thinkingLevel,
                                               AtomicBoolean cancelFlag, StreamListener listener) {
        return executeRequest(profile, messages, includeTools, thinkingLevel, true, cancelFlag, listener);
    }

    private OpenAiResponse executeRequest(ApiProfile profile, JSONArray messages,
                                          boolean includeTools, String thinkingLevel,
                                          boolean stream, AtomicBoolean cancelFlag,
                                          StreamListener listener) {
        if (profile == null || profile.baseUrl == null || profile.baseUrl.trim().isEmpty()) {
            return OpenAiResponse.error(0, "API Base URL is empty");
        }
        if (profile.model == null || profile.model.trim().isEmpty()) {
            return OpenAiResponse.error(0, "Model name is empty");
        }
        if (cancelFlag != null && cancelFlag.get()) {
            return OpenAiResponse.error(0, "Request cancelled");
        }

        long startMs = System.currentTimeMillis();
        HttpURLConnection conn = null;
        try {
            JSONObject body = new JSONObject();
            body.put("model", profile.model.trim());
            body.put("messages", messages);
            body.put("stream", stream);
            if (stream) {
                body.put("stream_options", new JSONObject().put("include_usage", true));
            }
            if (profile.temperature != null) {
                body.put("temperature", profile.temperature.doubleValue());
            }
            if (profile.maxTokens != null && profile.maxTokens > 0) {
                body.put("max_tokens", profile.maxTokens.intValue());
            }
            applyThinkingLevel(body, thinkingLevel);
            if (includeTools) {
                body.put("tools", buildRunShellToolSpec());
                body.put("tool_choice", "auto");
            }

            URL url = new URL(normalizeChatUrl(profile.baseUrl));
            conn = (HttpURLConnection) url.openConnection();
            activeConn.set(conn);
            if (cancelFlag != null && cancelFlag.get()) {
                return OpenAiResponse.error(0, "Request cancelled");
            }
            if (conn instanceof HttpsURLConnection) {
                TlsProvider.configureConnection((HttpsURLConnection) conn);
            }
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            conn.setRequestProperty("Accept", stream ? "text/event-stream, application/json" : "application/json");
            if (profile.apiKey != null && !profile.apiKey.trim().isEmpty()) {
                conn.setRequestProperty("Authorization", "Bearer " + profile.apiKey.trim());
            }

            byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(payload);
                os.flush();
            }

            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                String errText = readStream(conn.getErrorStream());
                String snippet = errText.length() > 300 ? errText.substring(0, 300) : errText;
                return OpenAiResponse.error(code, "HTTP " + code + ": " + snippet);
            }

            if (stream) {
                return parseSseOrFallbackJson(code, conn.getInputStream(), startMs, cancelFlag, listener);
            }

            String respText = readStream(conn.getInputStream());
            long elapsedMs = System.currentTimeMillis() - startMs;
            return parseNonStreamJson(code, respText, elapsedMs);
        } catch (Throwable t) {
            if (cancelFlag != null && cancelFlag.get()) {
                return OpenAiResponse.error(0, "Request cancelled");
            }
            return OpenAiResponse.error(0, "Network/Parse error: " + t.getClass().getSimpleName() + ": " + t.getMessage());
        } finally {
            activeConn.compareAndSet(conn, null);
            if (conn != null) {
                try { conn.disconnect(); } catch (Throwable ignored) {}
            }
        }
    }

    private OpenAiResponse parseSseOrFallbackJson(int code, InputStream is, long startMs,
                                                  AtomicBoolean cancelFlag, StreamListener listener) throws Exception {
        StringBuilder contentBuf = new StringBuilder();
        StringBuilder reasoningBuf = new StringBuilder();
        StringBuilder nonSseBuf = new StringBuilder();
        Map<Integer, ToolCallAcc> toolAccMap = new TreeMap<>();
        int promptTokens = 0;
        int completionTokens = 0;
        boolean sawSseLine = false;

        try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                if (cancelFlag != null && cancelFlag.get()) {
                    return OpenAiResponse.error(0, "Request cancelled");
                }
                String trimmed = line.trim();
                if (trimmed.isEmpty()) continue;

                if (trimmed.startsWith("data:")) {
                    sawSseLine = true;
                    String data = trimmed.substring(5).trim();
                    if ("[DONE]".equals(data) || data.isEmpty()) {
                        if ("[DONE]".equals(data)) break;
                        continue;
                    }
                    try {
                        JSONObject chunk = new JSONObject(data);
                        JSONObject usage = chunk.optJSONObject("usage");
                        if (usage != null) {
                            int pt = usage.optInt("prompt_tokens", usage.optInt("input_tokens", 0));
                            int ct = usage.optInt("completion_tokens", usage.optInt("output_tokens", 0));
                            if (pt > 0) promptTokens = pt;
                            if (ct > 0) completionTokens = ct;
                        }
                        JSONArray choices = chunk.optJSONArray("choices");
                        if (choices != null && choices.length() > 0) {
                            JSONObject c0 = choices.optJSONObject(0);
                            JSONObject delta = c0 != null ? c0.optJSONObject("delta") : null;
                            if (delta != null) {
                                String rd = delta.isNull("reasoning_content") ? "" : delta.optString("reasoning_content", "");
                                if (rd.isEmpty() && !delta.isNull("reasoning")) {
                                    rd = delta.optString("reasoning", "");
                                }
                                if (!rd.isEmpty()) {
                                    reasoningBuf.append(rd);
                                    if (listener != null) listener.onReasoningDelta(rd);
                                }
                                String cd = delta.isNull("content") ? "" : delta.optString("content", "");
                                if (!cd.isEmpty()) {
                                    contentBuf.append(cd);
                                    if (listener != null) listener.onContentDelta(cd);
                                }
                                JSONArray tcs = delta.optJSONArray("tool_calls");
                                if (tcs != null) {
                                    for (int i = 0; i < tcs.length(); i++) {
                                        JSONObject tc = tcs.optJSONObject(i);
                                        if (tc == null) continue;
                                        int idx = tc.optInt("index", i);
                                        ToolCallAcc acc = toolAccMap.get(idx);
                                        if (acc == null) {
                                            acc = new ToolCallAcc();
                                            toolAccMap.put(idx, acc);
                                        }
                                        String id = tc.optString("id", "");
                                        if (!id.isEmpty()) acc.id = id;
                                        JSONObject fn = tc.optJSONObject("function");
                                        if (fn != null) {
                                            String name = fn.optString("name", "");
                                            if (!name.isEmpty()) acc.name.append(name);
                                            String args = fn.optString("arguments", "");
                                            if (!args.isEmpty()) acc.args.append(args);
                                        }
                                    }
                                }
                            }
                        }
                    } catch (JSONException ignored) {
                    }
                } else if (!sawSseLine) {
                    nonSseBuf.append(line).append('\n');
                    if (nonSseBuf.length() > MAX_RESPONSE_BYTES) break;
                }
            }
        }

        long elapsedMs = System.currentTimeMillis() - startMs;
        if (!sawSseLine && nonSseBuf.length() > 0) {
            OpenAiResponse fallback = parseNonStreamJson(code, nonSseBuf.toString(), elapsedMs);
            if (fallback.success && listener != null) {
                if (!fallback.reasoningText.isEmpty()) listener.onReasoningDelta(fallback.reasoningText);
                if (!fallback.assistantText.isEmpty()) listener.onContentDelta(fallback.assistantText);
            }
            return fallback;
        }

        List<ToolCall> calls = new ArrayList<>();
        JSONObject reconstructed = new JSONObject();
        reconstructed.put("role", "assistant");
        String finalText = contentBuf.toString();
        String finalReason = reasoningBuf.toString();
        reconstructed.put("content", finalText.isEmpty() && !toolAccMap.isEmpty() ? JSONObject.NULL : finalText);
        if (!finalReason.isEmpty()) {
            reconstructed.put("reasoning_content", finalReason);
        }
        if (!toolAccMap.isEmpty()) {
            JSONArray tcOut = new JSONArray();
            int n = 0;
            for (ToolCallAcc acc : toolAccMap.values()) {
                String id = (acc.id != null && !acc.id.isEmpty()) ? acc.id : ("call_" + n++);
                String name = acc.name.toString();
                String args = acc.args.length() > 0 ? acc.args.toString() : "{}";
                calls.add(new ToolCall(id, name, args));
                tcOut.put(new JSONObject()
                        .put("id", id)
                        .put("type", "function")
                        .put("function", new JSONObject().put("name", name).put("arguments", args)));
            }
            reconstructed.put("tool_calls", tcOut);
        }
        return OpenAiResponse.ok(code, finalText, finalReason, reconstructed.toString(), calls,
                promptTokens, completionTokens, elapsedMs);
    }

    private static OpenAiResponse parseNonStreamJson(int code, String respText, long elapsedMs) throws JSONException {
        JSONObject root = new JSONObject(respText);
        int promptTokens = 0;
        int completionTokens = 0;
        JSONObject usage = root.optJSONObject("usage");
        if (usage != null) {
            promptTokens = usage.optInt("prompt_tokens", usage.optInt("input_tokens", 0));
            completionTokens = usage.optInt("completion_tokens", usage.optInt("output_tokens", 0));
        }

        JSONArray choices = root.optJSONArray("choices");
        if (choices == null || choices.length() == 0) {
            String snippet = respText.length() > 300 ? respText.substring(0, 300) : respText;
            return OpenAiResponse.error(code, "Missing choices in response: " + snippet);
        }
        JSONObject msg = choices.getJSONObject(0).optJSONObject("message");
        if (msg == null) {
            return OpenAiResponse.error(code, "Missing message in response");
        }

        String assistantText = msg.isNull("content") ? "" : msg.optString("content", "");
        String reasoning = msg.isNull("reasoning_content") ? "" : msg.optString("reasoning_content", "");
        if (reasoning.isEmpty() && !msg.isNull("reasoning")) {
            reasoning = msg.optString("reasoning", "");
        }

        List<ToolCall> calls = new ArrayList<>();
        JSONArray tcArr = msg.optJSONArray("tool_calls");
        if (tcArr != null) {
            for (int i = 0; i < tcArr.length(); i++) {
                JSONObject tc = tcArr.optJSONObject(i);
                if (tc == null) continue;
                String id = tc.optString("id", "call_" + i);
                JSONObject fn = tc.optJSONObject("function");
                if (fn != null) {
                    String name = fn.optString("name", "");
                    String args = fn.optString("arguments", "{}");
                    calls.add(new ToolCall(id, name, args));
                }
            }
        }
        return OpenAiResponse.ok(code, assistantText, reasoning, msg.toString(), calls,
                promptTokens, completionTokens, elapsedMs);
    }

    private static final class ToolCallAcc {
        String id = "";
        final StringBuilder name = new StringBuilder();
        final StringBuilder args = new StringBuilder();
    }

    private static void applyThinkingLevel(JSONObject body, String level) throws JSONException {
        if (level == null) return;
        String norm = level.trim().toLowerCase();
        if (norm.isEmpty() || THINKING_DEFAULT.equals(norm)) {
            return;
        }
        if (THINKING_OFF.equals(norm)) {
            body.put("enable_thinking", false);
        } else if (THINKING_LOW.equals(norm) || THINKING_MEDIUM.equals(norm) || THINKING_HIGH.equals(norm)) {
            body.put("reasoning_effort", norm);
        }
    }

    private static String readStream(InputStream is) throws IOException {
        if (is == null) return "";
        try (InputStream in = is; ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int total = 0;
            int n;
            while ((n = in.read(buf)) != -1) {
                int remain = MAX_RESPONSE_BYTES - total;
                if (remain <= 0) break;
                int take = Math.min(n, remain);
                baos.write(buf, 0, take);
                total += take;
            }
            return new String(baos.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
