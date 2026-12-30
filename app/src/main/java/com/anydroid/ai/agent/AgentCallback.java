package com.anydroid.ai.agent;

import com.anydroid.ai.model.ChatMessage;

public interface AgentCallback {
    void onStepStart(int step, int maxSteps);
    void onMessageAppended(ChatMessage message);
    void onFinished(String statusText);
}
