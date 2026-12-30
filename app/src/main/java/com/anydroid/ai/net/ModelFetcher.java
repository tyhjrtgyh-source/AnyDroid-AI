package com.anydroid.ai.net;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONArray;
import org.json.JSONObject;

public final class ModelFetcher {
    private static final int CONNECT_TIMEOUT_MS = 15000;
    private static final int READ_TIMEOUT_MS = 30000;
    private static final int MAX_BYTES = 2 * 1024 * 1024;

    public static final class FetchResult {
        public final boolean success;
        public final List<String> models;
        public final String errorMessage;

        private FetchResult(boolean success, List<String> models, String errorMessage) {
            this.success = success;
            this.models = models != null ? models : Collections.<String>emptyList();
            this.errorMessage = errorMessage;
        }

        public static FetchResult ok(List<String> models) {
            return new FetchResult(true, models, null);
        }

        public static FetchResult error(String msg) {
            return new FetchResult(false, Collections.<String>emptyList(), msg);
        }
    }

    private ModelFetcher() {}

    public static String normalizeModelsUrl(String baseUrl) {
        if (baseUrl == null) return "";
        String u = baseUrl.trim();
        while (u.endsWith("/")) {
            u = u.substring(0, u.length() - 1);
        }
        if (u.endsWith("/chat/completions")) {
            u = u.substring(0, u.length() - "/chat/completions".length());
        }
        if (u.endsWith("/models")) {
            return u;
        }
        int schemeIdx = u.indexOf("://");
        String afterHost = schemeIdx >= 0 ? u.substring(schemeIdx + 3) : u;
        if (afterHost.contains("/")) {
            return u + "/models";
        }
        return u + "/v1/models";
    }

    public static FetchResult fetchModels(String baseUrl, String apiKey) {
        if (baseUrl == null || baseUrl.trim().isEmpty()) {
            return FetchResult.error("Base URL is empty");
        }
        HttpURLConnection conn = null;
        try {
            URL url = new URL(normalizeModelsUrl(baseUrl));
            conn = (HttpURLConnection) url.openConnection();
            if (conn instanceof HttpsURLConnection) {
                TlsProvider.configureConnection((HttpsURLConnection) conn);
            }
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setRequestProperty("Accept", "application/json");
            if (apiKey != null && !apiKey.trim().isEmpty()) {
                conn.setRequestProperty("Authorization", "Bearer " + apiKey.trim());
            }

            int code = conn.getResponseCode();
            InputStream stream = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
            String body = readStream(stream);
            if (code < 200 || code >= 300) {
                String snippet = body.length() > 200 ? body.substring(0, 200) : body;
                return FetchResult.error("HTTP " + code + ": " + snippet);
            }

            List<String> ids = new ArrayList<>();
            JSONObject root = new JSONObject(body);
            JSONArray data = root.optJSONArray("data");
            if (data == null) {
                data = root.optJSONArray("models");
            }
            if (data != null) {
                for (int i = 0; i < data.length(); i++) {
                    JSONObject item = data.optJSONObject(i);
                    String id = item != null ? item.optString("id", item.optString("name", "")).trim() : data.optString(i, "").trim();
                    if (!id.isEmpty() && !ids.contains(id)) {
                        ids.add(id);
                    }
                }
            }
            Collections.sort(ids, String.CASE_INSENSITIVE_ORDER);
            return FetchResult.ok(ids);
        } catch (Throwable t) {
            return FetchResult.error(t.getClass().getSimpleName() + ": " + t.getMessage());
        } finally {
            if (conn != null) {
                try { conn.disconnect(); } catch (Throwable ignored) {}
            }
        }
    }

    private static String readStream(InputStream is) throws IOException {
        if (is == null) return "";
        try (InputStream in = is; ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int total = 0;
            int n;
            while ((n = in.read(buf)) != -1) {
                int remain = MAX_BYTES - total;
                if (remain <= 0) break;
                int take = Math.min(n, remain);
                baos.write(buf, 0, take);
                total += take;
            }
            return new String(baos.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
