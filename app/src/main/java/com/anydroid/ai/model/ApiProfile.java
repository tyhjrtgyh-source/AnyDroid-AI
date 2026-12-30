package com.anydroid.ai.model;

import org.json.JSONException;
import org.json.JSONObject;

public class ApiProfile {
    public String id;
    public String name;
    public String baseUrl;
    public String apiKey;
    public String model;
    public Double temperature; // nullable; omitted from request when null
    public Integer maxTokens;  // nullable; omitted from request when null

    public ApiProfile() {}

    public ApiProfile(String id, String name, String baseUrl, String apiKey, String model,
                      Double temperature, Integer maxTokens) {
        this.id = id;
        this.name = name;
        this.baseUrl = baseUrl;
        this.apiKey = apiKey;
        this.model = model;
        this.temperature = temperature;
        this.maxTokens = maxTokens;
    }

    public JSONObject toJson() throws JSONException {
        JSONObject obj = new JSONObject();
        obj.put("id", id != null ? id : "");
        obj.put("name", name != null ? name : "");
        obj.put("baseUrl", baseUrl != null ? baseUrl : "");
        obj.put("apiKey", apiKey != null ? apiKey : "");
        obj.put("model", model != null ? model : "");
        if (temperature != null) {
            obj.put("temperature", temperature);
        }
        if (maxTokens != null) {
            obj.put("maxTokens", maxTokens);
        }
        return obj;
    }

    public static ApiProfile fromJson(JSONObject obj) {
        ApiProfile p = new ApiProfile();
        p.id = obj.optString("id", "");
        p.name = obj.optString("name", "");
        p.baseUrl = obj.optString("baseUrl", "");
        p.apiKey = obj.optString("apiKey", "");
        p.model = obj.optString("model", "");
        if (obj.has("temperature") && !obj.isNull("temperature")) {
            p.temperature = obj.optDouble("temperature");
        }
        if (obj.has("maxTokens") && !obj.isNull("maxTokens")) {
            p.maxTokens = obj.optInt("maxTokens");
        }
        return p;
    }
}
