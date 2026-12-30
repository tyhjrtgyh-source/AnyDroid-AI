package com.anydroid.ai.model;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

public class ApiProvider {
    public String id;
    public String name;
    public String baseUrl;
    public String apiKey;
    public List<String> models;
    public String selectedModel;
    public Double temperature;
    public Integer maxTokens;

    public ApiProvider() {
        this.models = new ArrayList<>();
    }

    public ApiProvider(String id, String name, String baseUrl, String apiKey,
                       List<String> models, String selectedModel,
                       Double temperature, Integer maxTokens) {
        this.id = (id != null && !id.trim().isEmpty()) ? id.trim() : UUID.randomUUID().toString();
        this.name = name != null ? name.trim() : "";
        this.baseUrl = baseUrl != null ? baseUrl.trim() : "";
        this.apiKey = apiKey != null ? apiKey.trim() : "";
        this.models = new ArrayList<>();
        if (models != null) {
            for (String m : models) {
                addModel(m);
            }
        }
        if (selectedModel != null && !selectedModel.trim().isEmpty()) {
            this.selectedModel = selectedModel.trim();
            addModel(this.selectedModel);
        } else if (!this.models.isEmpty()) {
            this.selectedModel = this.models.get(0);
        } else {
            this.selectedModel = "";
        }
        this.temperature = temperature;
        this.maxTokens = maxTokens;
    }

    public void addModel(String model) {
        if (model == null) return;
        String m = model.trim();
        if (m.isEmpty()) return;
        if (!models.contains(m)) {
            models.add(m);
        }
        if (selectedModel == null || selectedModel.trim().isEmpty()) {
            selectedModel = m;
        }
    }

    public String getEffectiveModel() {
        if (selectedModel != null && !selectedModel.trim().isEmpty()) {
            return selectedModel.trim();
        }
        return models != null && !models.isEmpty() ? models.get(0) : "";
    }

    public ApiProfile toApiProfile() {
        return new ApiProfile(id, name, baseUrl, apiKey, getEffectiveModel(), temperature, maxTokens);
    }

    public JSONObject toJson(boolean includeSecret) throws JSONException {
        JSONObject obj = new JSONObject();
        obj.put("id", id != null ? id : "");
        obj.put("name", name != null ? name : "");
        obj.put("baseUrl", baseUrl != null ? baseUrl : "");
        obj.put("apiKey", includeSecret && apiKey != null ? apiKey : "");
        JSONArray arr = new JSONArray();
        if (models != null) {
            for (String m : models) {
                arr.put(m);
            }
        }
        obj.put("models", arr);
        obj.put("selectedModel", getEffectiveModel());
        if (temperature != null) {
            obj.put("temperature", temperature);
        }
        if (maxTokens != null) {
            obj.put("maxTokens", maxTokens);
        }
        return obj;
    }

    public static ApiProvider fromJson(JSONObject obj) {
        String id = obj.optString("id", UUID.randomUUID().toString());
        String name = obj.optString("name", "");
        String baseUrl = obj.optString("baseUrl", "");
        String apiKey = obj.optString("apiKey", "");
        List<String> models = new ArrayList<>();
        JSONArray arr = obj.optJSONArray("models");
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                String m = arr.optString(i, "").trim();
                if (!m.isEmpty() && !models.contains(m)) {
                    models.add(m);
                }
            }
        }
        String single = obj.optString("model", "").trim();
        if (!single.isEmpty() && !models.contains(single)) {
            models.add(single);
        }
        String selected = obj.optString("selectedModel", single);
        Double temp = (obj.has("temperature") && !obj.isNull("temperature")) ? obj.optDouble("temperature") : null;
        Integer maxT = (obj.has("maxTokens") && !obj.isNull("maxTokens")) ? obj.optInt("maxTokens") : null;
        return new ApiProvider(id, name, baseUrl, apiKey, models, selected, temp, maxT);
    }
}
