package com.anydroid.ai.model;

public class ChatMessage {
    public static final String ROLE_USER = "user";
    public static final String ROLE_ASSISTANT = "assistant";
    public static final String ROLE_TOOL = "tool";

    public long id;
    public long sessionId;
    public String role;
    public String content;
    public String rawMessageJson;
    public String reasoningText;
    public String toolCallId;
    public String toolName;
    public String toolArgs;
    public int exitCode;
    public int promptTokens;
    public int completionTokens;
    public long durationMs;
    public long createdAt;

    public ChatMessage() {
        this.createdAt = System.currentTimeMillis();
    }

    public static ChatMessage user(long sessionId, String content) {
        ChatMessage m = new ChatMessage();
        m.sessionId = sessionId;
        m.role = ROLE_USER;
        m.content = content != null ? content : "";
        return m;
    }

    public static ChatMessage assistantText(long sessionId, String content) {
        ChatMessage m = new ChatMessage();
        m.sessionId = sessionId;
        m.role = ROLE_ASSISTANT;
        m.content = content != null ? content : "";
        return m;
    }

    public static ChatMessage assistantRaw(long sessionId, String visibleContent, String rawMessageJson) {
        return assistantRaw(sessionId, visibleContent, "", rawMessageJson, 0, 0, 0L);
    }

    public static ChatMessage assistantRaw(long sessionId, String visibleContent, String reasoningText,
                                           String rawMessageJson, int promptTokens, int completionTokens,
                                           long durationMs) {
        ChatMessage m = new ChatMessage();
        m.sessionId = sessionId;
        m.role = ROLE_ASSISTANT;
        m.content = visibleContent != null ? visibleContent : "";
        m.reasoningText = reasoningText != null ? reasoningText : "";
        m.rawMessageJson = rawMessageJson;
        m.promptTokens = Math.max(0, promptTokens);
        m.completionTokens = Math.max(0, completionTokens);
        m.durationMs = Math.max(0L, durationMs);
        return m;
    }

    public static ChatMessage tool(long sessionId, String toolCallId, String toolName,
                                   String toolArgs, String output, int exitCode) {
        ChatMessage m = new ChatMessage();
        m.sessionId = sessionId;
        m.role = ROLE_TOOL;
        m.toolCallId = toolCallId != null ? toolCallId : "";
        m.toolName = toolName != null ? toolName : "";
        m.toolArgs = toolArgs != null ? toolArgs : "";
        m.content = output != null ? output : "";
        m.exitCode = exitCode;
        return m;
    }
}
