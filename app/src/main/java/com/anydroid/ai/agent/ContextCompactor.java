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

        int limit = Math.max(1, maxMessages);
        int start = Math.max(0, history.size() - limit);
        int alignedStart = start;
        while (alignedStart < history.size() && !ChatMessage.ROLE_USER.equals(history.get(alignedStart).role)) {
            alignedStart++;
        }
        if (alignedStart >= history.size()) {
            alignedStart = start;
            while (alignedStart > 0 && !ChatMessage.ROLE_USER.equals(history.get(alignedStart).role)) {
                alignedStart--;
            }
        }

        List<ChatMessage> slice = new ArrayList<>();
        for (int i = alignedStart; i < history.size(); i++) {
            slice.add(history.get(i));
        }

        int totalTools = 0;
        for (ChatMessage m : slice) {
            if (ChatMessage.ROLE_TOOL.equals(m.role)) {
                totalTools++;
            }
        }
        int compressBeforeToolIndex = Math.max(0, totalTools - Math.max(0, keepRecentToolCount));
        int seenTools = 0;

        // Track expected tool_call_ids from the previous assistant(tool_calls) message to prevent dangling HTTP 400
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
