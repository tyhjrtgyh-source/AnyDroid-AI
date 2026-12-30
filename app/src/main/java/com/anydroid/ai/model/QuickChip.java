package com.anydroid.ai.model;

import org.json.JSONException;
import org.json.JSONObject;

public class QuickChip {
    public String id;
    public String label;
    public String prompt;

    public QuickChip(String id, String label, String prompt) {
        this.id = id != null ? id : "";
        this.label = label != null ? label : "";
        this.prompt = prompt != null ? prompt : "";
    }

    public JSONObject toJson() throws JSONException {
        return new JSONObject()
                .put("id", id)
                .put("label", label)
                .put("prompt", prompt);
    }

    public static QuickChip fromJson(JSONObject o) {
        return new QuickChip(
                o.optString("id", ""),
                o.optString("label", ""),
                o.optString("prompt", ""));
    }
}
