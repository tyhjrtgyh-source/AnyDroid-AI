package com.anydroid.ai.net;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class SmartConfigParser {
    public static final class ParsedConfig {
        public final String baseUrl;
        public final String apiKey;
        public final String model;

        public ParsedConfig(String baseUrl, String apiKey, String model) {
            this.baseUrl = baseUrl != null ? baseUrl : "";
            this.apiKey = apiKey != null ? apiKey : "";
            this.model = model != null ? model : "";
        }

        public boolean isEmpty() {
            return baseUrl.isEmpty() && apiKey.isEmpty() && model.isEmpty();
        }
    }

    private static final Pattern URL_PATTERN = Pattern.compile("(https?://[^\\s\"'<>`]+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern BEARER_PATTERN = Pattern.compile("Bearer\\s+([A-Za-z0-9._\\-]{8,})", Pattern.CASE_INSENSITIVE);
    private static final Pattern SK_KEY_PATTERN = Pattern.compile("\\b((?:sk|gsk|xai|AIza|nvapi|ms|ark)-[A-Za-z0-9._\\-]{8,})");
    private static final Pattern KEY_LABEL_PATTERN = Pattern.compile("(?i)(?:api[_\\s-]*key|token|密钥)\\s*[:=]\\s*[\"'`]?([A-Za-z0-9._\\-]{8,})[\"'`]?");
    private static final Pattern JSON_MODEL_PATTERN = Pattern.compile("\"(?:model|model_id)\"\\s*:\\s*\"([^\"]+)\"");
    private static final Pattern LABEL_MODEL_PATTERN = Pattern.compile("(?im)^\\s*(?:model(?:\\s*id)?|模型(?:\\s*id)?)\\s*[:=]\\s*[\"'`]?([A-Za-z0-9._:/\\-]+)[\"'`]?\\s*$");

    private SmartConfigParser() {}

    public static ParsedConfig parse(String rawText) {
        if (rawText == null || rawText.trim().isEmpty()) {
            return new ParsedConfig("", "", "");
        }
        String text = rawText.trim();

        String baseUrl = extractUrl(text);
        String apiKey = extractKey(text);
        String model = extractModel(text);
        return new ParsedConfig(baseUrl, apiKey, model);
    }

    private static String extractUrl(String text) {
        Matcher m = URL_PATTERN.matcher(text);
        if (!m.find()) return "";
        String url = m.group(1);
        while (url.endsWith(",") || url.endsWith(";") || url.endsWith(")") || url.endsWith(".")) {
            url = url.substring(0, url.length() - 1);
        }
        if (url.endsWith("/chat/completions")) {
            url = url.substring(0, url.length() - "/chat/completions".length());
        } else if (url.endsWith("/models")) {
            url = url.substring(0, url.length() - "/models".length());
        }
        while (url.endsWith("/")) {
            url = url.substring(0, url.length() - 1);
        }
        return url;
    }

    private static String extractKey(String text) {
        Matcher m = BEARER_PATTERN.matcher(text);
        if (m.find()) return m.group(1).trim();

        m = SK_KEY_PATTERN.matcher(text);
        if (m.find()) return m.group(1).trim();

        m = KEY_LABEL_PATTERN.matcher(text);
        if (m.find()) return m.group(1).trim();

        if (!text.contains(" ") && !text.contains("\n") && !text.startsWith("http") && text.length() >= 16) {
            return text;
        }
        return "";
    }

    private static String extractModel(String text) {
        Matcher m = JSON_MODEL_PATTERN.matcher(text);
        if (m.find()) return m.group(1).trim();

        m = LABEL_MODEL_PATTERN.matcher(text);
        if (m.find()) return m.group(1).trim();

        return "";
    }
}
