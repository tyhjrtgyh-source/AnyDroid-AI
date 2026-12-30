package com.anydroid.ai.net;

import com.anydroid.ai.model.ApiProfile;
import com.anydroid.ai.model.ToolCall;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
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
        JSONArray tools = new JSONArray();

        // 1. run_shell (with persistent cwd & optional background mode)
        tools.put(makeTool("run_shell",
                "Run an administrator sh command via Root or Shizuku (preserves working directory across calls).",
                new JSONObject()
                        .put("command", new JSONObject().put("type", "string").put("description", "Full sh command string"))
                        .put("timeout_sec", new JSONObject().put("type", "integer").put("description", "Timeout seconds (default 15, max 60)"))
                        .put("background", new JSONObject().put("type", "boolean").put("description", "Set true to run long task in background and return job_id")),
                new JSONArray().put("command")));

        // 2. bg_job
        tools.put(makeTool("bg_job",
                "Manage background shell jobs: list running jobs, inspect logs, or kill a job.",
                new JSONObject()
                        .put("action", new JSONObject().put("type", "string").put("description", "list | logs | kill"))
                        .put("job_id", new JSONObject().put("type", "string").put("description", "Target job_id for logs/kill")),
                new JSONArray().put("action")));

        // 3. read_file
        tools.put(makeTool("read_file",
                "Safely read a text file on the device with administrator privileges.",
                new JSONObject()
                        .put("path", new JSONObject().put("type", "string").put("description", "Absolute file path"))
                        .put("max_bytes", new JSONObject().put("type", "integer").put("description", "Max bytes to read (default 8000)")),
                new JSONArray().put("path")));

        // 4. write_file
        tools.put(makeTool("write_file",
                "Safely write UTF-8 text content to a file without shell escaping issues; auto-saves rollback snapshot first.",
                new JSONObject()
                        .put("path", new JSONObject().put("type", "string").put("description", "Absolute file path"))
                        .put("content", new JSONObject().put("type", "string").put("description", "Full file content"))
                        .put("backup", new JSONObject().put("type", "boolean").put("description", "Auto-backup existing file before overwrite (default true)")),
                new JSONArray().put("path").put("content")));

        // 5. rollback_action
        tools.put(makeTool("rollback_action",
                "List file backup snapshots or restore a previous snapshot by snapshot_id.",
                new JSONObject()
                        .put("action", new JSONObject().put("type", "string").put("description", "list | restore"))
                        .put("snapshot_id", new JSONObject().put("type", "string").put("description", "Snapshot ID to restore")),
                new JSONArray().put("action")));

        // 6. read_skill
        tools.put(makeTool("read_skill",
                "Read full SKILL.md instructions and script path for a skill from the catalog.",
                new JSONObject()
                        .put("id", new JSONObject().put("type", "string").put("description", "Skill ID from catalog")),
                new JSONArray().put("id")));

        // 7. save_skill
        tools.put(makeTool("save_skill",
                "Save a reusable SKILL.md (and optional .sh script) into the local skill library.",
                new JSONObject()
                        .put("id", new JSONObject().put("type", "string").put("description", "Short kebab-case skill ID"))
                        .put("title", new JSONObject().put("type", "string").put("description", "Human-readable title"))
                        .put("description", new JSONObject().put("type", "string").put("description", "One-line summary"))
                        .put("content", new JSONObject().put("type", "string").put("description", "Markdown instructions"))
                        .put("script_sh", new JSONObject().put("type", "string").put("description", "Optional sh script content")),
                new JSONArray().put("id").put("title").put("description").put("content")));

        return tools;
    }

    private static JSONObject makeTool(String name, String desc, JSONObject props, JSONArray required) throws JSONException {
        JSONObject params = new JSONObject()
                .put("type", "object")
                .put("properties", props)
                .put("required", required);
        JSONObject fn = new JSONObject()
                .put("name", name)
                .put("description", desc)
                .put("parameters", params);
        return new JSONObject()
                .put("type", "function")
                .put("function", fn);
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
            body.put("stream", false);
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
            conn.setRequestProperty("Accept", "application/json");
            if (profile.apiKey != null && !profile.apiKey.trim().isEmpty()) {
                conn.setRequestProperty("Authorization", "Bearer " + profile.apiKey.trim());
            }

            byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(payload);
                os.flush();
            }

            int code = conn.getResponseCode();
            InputStream stream = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
            String respText = readStream(stream);
            long elapsedMs = System.currentTimeMillis() - startMs;

            if (code < 200 || code >= 300) {
                String snippet = respText.length() > 300 ? respText.substring(0, 300) : respText;
                return OpenAiResponse.error(code, "HTTP " + code + ": " + snippet);
            }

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
