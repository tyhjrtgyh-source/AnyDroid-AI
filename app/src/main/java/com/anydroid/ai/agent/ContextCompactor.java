package com.anydroid.ai.agent;

import com.anydroid.ai.model.ChatMessage;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

public final class ContextCompactor {
    private ContextCompactor() {}

    public static JSONArray buildApiMessages(String systemPrompt, List<ChatMessage> history,
                                             int maxMessages, int keepRecentToolCount) throws JSONException {
        JSONArray result = new JSONArray();
        if (systemPrompt != null && !systemPrompt.trim().isEmpty()) {
            JSONObject sys = new JSONObject();
            sys.put("role", "system");
            sys.put("content", systemPrompt);
            result.put(sys);
        }
        if (history == null || history.isEmpty()) {
            return result;
        }

        int limit = Math.max(2, maxMessages);
        List<ChatMessage> slice = selectWindowPreservingGoal(history, limit);

        int totalTools = 0;
        for (ChatMessage m : slice) {
            if (ChatMessage.ROLE_TOOL.equals(m.role)) {
                totalTools++;
            }
        }
        int compressBeforeToolIndex = Math.max(0, totalTools - Math.max(0, keepRecentToolCount));
        int seenTools = 0;

        Set<String> pendingToolIds = new LinkedHashSet<>();

        for (ChatMessage m : slice) {
            if (!ChatMessage.ROLE_TOOL.equals(m.role) && !pendingToolIds.isEmpty()) {
                flushInterruptedToolStubs(result, pendingToolIds);
            }

            if (ChatMessage.ROLE_ASSISTANT.equals(m.role)
                    && m.rawMessageJson != null && !m.rawMessageJson.trim().isEmpty()) {
                try {
                    JSONObject rawObj = new JSONObject(m.rawMessageJson);
                    result.put(rawObj);
                    JSONArray tcs = rawObj.optJSONArray("tool_calls");
                    if (tcs != null) {
                        for (int i = 0; i < tcs.length(); i++) {
                            JSONObject tc = tcs.optJSONObject(i);
                            if (tc != null) {
                                String id = tc.optString("id", "");
                                if (!id.isEmpty()) pendingToolIds.add(id);
                            }
                        }
                    }
                    continue;
                } catch (JSONException ignored) {
                }
            }

            JSONObject obj = new JSONObject();
            obj.put("role", m.role);
            if (ChatMessage.ROLE_TOOL.equals(m.role)) {
                String callId = m.toolCallId != null ? m.toolCallId : "";
                pendingToolIds.remove(callId);
                obj.put("tool_call_id", callId);
                String content = m.content != null ? m.content : "";
                if (seenTools < compressBeforeToolIndex && content.length() > 120) {
                    obj.put("content", "[已折叠历史输出，共 " + content.length() + " 字符]");
                } else {
                    obj.put("content", content);
                }
                seenTools++;
            } else {
                obj.put("content", m.content != null ? m.content : "");
            }
            result.put(obj);
        }

        if (!pendingToolIds.isEmpty()) {
            flushInterruptedToolStubs(result, pendingToolIds);
        }
        return result;
    }

    /**
     * Keeps history bounded near `limit` while ALWAYS preserving the active user goal
     * (even during 30+ step autonomous tool loops) and never starting mid-tool-response.
     */
    private static List<ChatMessage> selectWindowPreservingGoal(List<ChatMessage> history, int limit) {
        if (history.size() <= limit) {
            return new ArrayList<>(history);
        }

        int start = history.size() - limit;
        int alignedUser = start;
        while (alignedUser < history.size() && !ChatMessage.ROLE_USER.equals(history.get(alignedUser).role)) {
            alignedUser++;
        }
        if (alignedUser < history.size()) {
            List<ChatMessage> slice = new ArrayList<>();
            for (int i = alignedUser; i < history.size(); i++) {
                slice.add(history.get(i));
            }
            return slice;
        }

        // Single long turn exceeds `limit`: pin the active user message and keep the tail aligned on an assistant turn
        int activeUserIdx = start;
        while (activeUserIdx > 0 && !ChatMessage.ROLE_USER.equals(history.get(activeUserIdx).role)) {
            activeUserIdx--;
        }

        int tailStart = Math.max(activeUserIdx + 1, history.size() - (limit - 1));
        while (tailStart < history.size() && ChatMessage.ROLE_TOOL.equals(history.get(tailStart).role)) {
            tailStart++;
        }

        List<ChatMessage> slice = new ArrayList<>();
        slice.add(history.get(activeUserIdx));
        for (int i = tailStart; i < history.size(); i++) {
            slice.add(history.get(i));
        }
        return slice;
    }

    private static void flushInterruptedToolStubs(JSONArray out, Set<String> pendingIds) throws JSONException {
        for (String id : pendingIds) {
            JSONObject stub = new JSONObject();
            stub.put("role", ChatMessage.ROLE_TOOL);
            stub.put("tool_call_id", id);
            stub.put("content", "[INTERRUPTED] 任务被中断，未返回结果");
            out.put(stub);
        }
        pendingIds.clear();
    }
}
