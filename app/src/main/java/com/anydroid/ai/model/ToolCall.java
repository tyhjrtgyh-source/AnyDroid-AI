package com.anydroid.ai.model;

public class ToolCall {
    public final String id;
    public final String name;
    public final String argumentsJson;

    public ToolCall(String id, String name, String argumentsJson) {
        this.id = id != null ? id : "";
        this.name = name != null ? name : "";
        this.argumentsJson = argumentsJson != null ? argumentsJson : "{}";
    }
}
