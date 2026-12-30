package com.anydroid.ai.net;

import com.anydroid.ai.model.ToolCall;
import java.util.Collections;
import java.util.List;

public class OpenAiResponse {
    public final boolean success;
    public final int httpCode;
    public final String errorMessage;
    public final String assistantText;
    public final String reasoningText;
    public final String rawMessageJson;
    public final List<ToolCall> toolCalls;
    public final int promptTokens;
    public final int completionTokens;
    public final long durationMs;

    private OpenAiResponse(boolean success, int httpCode, String errorMessage,
                           String assistantText, String reasoningText,
                           String rawMessageJson, List<ToolCall> toolCalls,
                           int promptTokens, int completionTokens, long durationMs) {
        this.success = success;
        this.httpCode = httpCode;
        this.errorMessage = errorMessage;
        this.assistantText = assistantText != null ? assistantText : "";
        this.reasoningText = reasoningText != null ? reasoningText : "";
        this.rawMessageJson = rawMessageJson;
        this.toolCalls = toolCalls != null ? toolCalls : Collections.<ToolCall>emptyList();
        this.promptTokens = Math.max(0, promptTokens);
        this.completionTokens = Math.max(0, completionTokens);
        this.durationMs = Math.max(0L, durationMs);
    }

    public static OpenAiResponse ok(int httpCode, String assistantText, String reasoningText,
                                    String rawMessageJson, List<ToolCall> toolCalls) {
        return ok(httpCode, assistantText, reasoningText, rawMessageJson, toolCalls, 0, 0, 0L);
    }

    public static OpenAiResponse ok(int httpCode, String assistantText, String reasoningText,
                                    String rawMessageJson, List<ToolCall> toolCalls,
                                    int promptTokens, int completionTokens, long durationMs) {
        return new OpenAiResponse(true, httpCode, null, assistantText, reasoningText,
                rawMessageJson, toolCalls, promptTokens, completionTokens, durationMs);
    }

    public static OpenAiResponse error(int httpCode, String errorMessage) {
        return new OpenAiResponse(false, httpCode, errorMessage, "", "", null,
                Collections.<ToolCall>emptyList(), 0, 0, 0L);
    }
}
