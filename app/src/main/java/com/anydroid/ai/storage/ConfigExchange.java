package com.anydroid.ai.storage;

import com.anydroid.ai.model.ApiProvider;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

public final class ConfigExchange {
    private ConfigExchange() {}

    public static String exportProvidersJson(List<ApiProvider> providers, boolean includeSecrets) throws JSONException {
        JSONObject root = new JSONObject();
        root.put("format", "anydroid-providers-v2");
        JSONArray arr = new JSONArray();
        if (providers != null) {
            for (ApiProvider p : providers) {
                if (p != null) {
                    arr.put(p.toJson(includeSecrets));
                }
            }
        }
        root.put("providers", arr);
        return root.toString(2);
    }

    public static List<ApiProvider> importProvidersJson(String rawJson) throws JSONException {
        List<ApiProvider> result = new ArrayList<>();
        if (rawJson == null || rawJson.trim().isEmpty()) {
            return result;
        }
        String trimmed = rawJson.trim();
        JSONArray arr;
        if (trimmed.startsWith("[")) {
            arr = new JSONArray(trimmed);
        } else {
            JSONObject obj = new JSONObject(trimmed);
            if (obj.has("providers")) {
                arr = obj.getJSONArray("providers");
            } else {
                arr = new JSONArray().put(obj);
            }
        }
        for (int i = 0; i < arr.length(); i++) {
            JSONObject item = arr.optJSONObject(i);
            if (item != null) {
                result.add(ApiProvider.fromJson(item));
            }
        }
        return result;
    }

    public static List<ApiProvider> migrateLegacyProfilesJson(String legacyArrayJson) throws JSONException {
        List<ApiProvider> rawList = new ArrayList<>();
        if (legacyArrayJson == null || legacyArrayJson.trim().isEmpty()) {
            return rawList;
        }
        JSONArray arr = new JSONArray(legacyArrayJson);
        Map<String, ApiProvider> grouped = new LinkedHashMap<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject obj = arr.optJSONObject(i);
            if (obj == null) continue;
            ApiProvider parsed = ApiProvider.fromJson(obj);
            String normUrl = trimTrailingSlashes(parsed.baseUrl);
            String groupKey = normUrl + "|" + (parsed.apiKey != null ? parsed.apiKey.trim() : "");
            ApiProvider existing = grouped.get(groupKey);
            if (existing == null) {
                parsed.baseUrl = normUrl;
                grouped.put(groupKey, parsed);
            } else {
                for (String m : parsed.models) {
                    existing.addModel(m);
                }
            }
        }
        return new ArrayList<>(grouped.values());
    }

    private static String trimTrailingSlashes(String url) {
        if (url == null) return "";
        String u = url.trim();
        while (u.endsWith("/")) {
            u = u.substring(0, u.length() - 1);
        }
        return u;
    }
}
