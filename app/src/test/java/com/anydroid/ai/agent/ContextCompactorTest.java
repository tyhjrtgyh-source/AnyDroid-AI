package com.anydroid.ai.agent;

import com.anydroid.ai.model.ChatMessage;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public class ContextCompactorTest {

    @Test
    public void testPreservesRawAssistantWithReasoningAndMultiToolCalls() throws Exception {
        List<ChatMessage> history = new ArrayList<>();
        history.add(ChatMessage.user(1L, "check battery and wifi"));

        String rawAssistant = "{\"role\":\"assistant\",\"content\":null,"
                + "\"reasoning_content\":\"Need battery and wifi info\","
                + "\"extra_content\":{\"google\":{\"thought_signature\":\"sig123\"}},"
                + "\"tool_calls\":["
                + "{\"id\":\"call_1\",\"type\":\"function\",\"function\":{\"name\":\"run_shell\",\"arguments\":\"{\\\"command\\\":\\\"dumpsys battery\\\"}\"}},"
                + "{\"id\":\"call_2\",\"type\":\"function\",\"function\":{\"name\":\"run_shell\",\"arguments\":\"{\\\"command\\\":\\\"ip addr\\\"}\"}}"
                + "]}";
        history.add(ChatMessage.assistantRaw(1L, "", rawAssistant));
        history.add(ChatMessage.tool(1L, "call_1", "run_shell", "{\"command\":\"dumpsys battery\"}", "level: 80", 0));
        history.add(ChatMessage.tool(1L, "call_2", "run_shell", "{\"command\":\"ip addr\"}", "192.168.43.117", 0));

        JSONArray msgs = ContextCompactor.buildApiMessages("SYS", history, 20, 6);
        assertEquals(5, msgs.length());
        assertEquals("system", msgs.getJSONObject(0).getString("role"));
        assertEquals("user", msgs.getJSONObject(1).getString("role"));

        JSONObject assistantObj = msgs.getJSONObject(2);
        assertEquals("assistant", assistantObj.getString("role"));
        assertEquals("Need battery and wifi info", assistantObj.getString("reasoning_content"));
        assertEquals("sig123", assistantObj.getJSONObject("extra_content").getJSONObject("google").getString("thought_signature"));
        assertEquals(2, assistantObj.getJSONArray("tool_calls").length());

        assertEquals("tool", msgs.getJSONObject(3).getString("role"));
        assertEquals("call_1", msgs.getJSONObject(3).getString("tool_call_id"));
        assertEquals("tool", msgs.getJSONObject(4).getString("role"));
        assertEquals("call_2", msgs.getJSONObject(4).getString("tool_call_id"));
    }

    @Test
    public void testSlidingWindowAlignsToUserBoundary() throws Exception {
        List<ChatMessage> history = new ArrayList<>();
        // 7 turns x 4 messages = 28 messages (> 20)
        for (int i = 0; i < 7; i++) {
            history.add(ChatMessage.user(1L, "task " + i));
            String raw = "{\"role\":\"assistant\",\"content\":null,\"tool_calls\":[{\"id\":\"c" + i
                    + "\",\"type\":\"function\",\"function\":{\"name\":\"run_shell\",\"arguments\":\"{\\\"command\\\":\\\"echo " + i + "\\\"}\"}}]}";
            history.add(ChatMessage.assistantRaw(1L, "", raw));
            history.add(ChatMessage.tool(1L, "c" + i, "run_shell", "{}", "out " + i, 0));
            history.add(ChatMessage.assistantText(1L, "done " + i));
        }

        JSONArray msgs = ContextCompactor.buildApiMessages("SYS", history, 20, 6);
        // Must have system + <= 20 messages, and first non-system message MUST be user
        assertTrue(msgs.length() <= 21);
        assertEquals("system", msgs.getJSONObject(0).getString("role"));
        assertEquals("user", msgs.getJSONObject(1).getString("role"));
        // Verify no orphan tool messages: every tool message must follow assistant(tool_calls) or tool
        for (int i = 1; i < msgs.length(); i++) {
            if ("tool".equals(msgs.getJSONObject(i).getString("role"))) {
                String prevRole = msgs.getJSONObject(i - 1).getString("role");
                assertTrue("Orphan tool message at index " + i,
                        "assistant".equals(prevRole) || "tool".equals(prevRole));
            }
        }
    }

    @Test
    public void testCompressesOldToolOutputsBeyondRecentWindow() throws Exception {
        List<ChatMessage> history = new ArrayList<>();
        history.add(ChatMessage.user(1L, "long job"));
        String bigOut = new String(new char[500]).replace('\0', 'A');
        for (int i = 0; i < 10; i++) {
            String raw = "{\"role\":\"assistant\",\"content\":null,\"tool_calls\":[{\"id\":\"c" + i
                    + "\",\"type\":\"function\",\"function\":{\"name\":\"run_shell\",\"arguments\":\"{\\\"command\\\":\\\"cmd" + i + "\\\"}\"}}]}";
            history.add(ChatMessage.assistantRaw(1L, "", raw));
            history.add(ChatMessage.tool(1L, "c" + i, "run_shell", "{}", bigOut, 0));
        }

        JSONArray msgs = ContextCompactor.buildApiMessages("SYS", history, 30, 6);
        List<String> toolContents = new ArrayList<>();
        for (int i = 0; i < msgs.length(); i++) {
            JSONObject obj = msgs.getJSONObject(i);
            if ("tool".equals(obj.getString("role"))) {
                toolContents.add(obj.getString("content"));
            }
        }
        assertEquals(10, toolContents.size());
        // First 4 tool outputs should be compressed placeholders
        for (int i = 0; i < 4; i++) {
            assertTrue("Expected compressed placeholder, got: " + toolContents.get(i),
                    toolContents.get(i).contains("已折叠历史输出") && toolContents.get(i).contains("500"));
        }
        // Last 6 tool outputs remain intact
        for (int i = 4; i < 10; i++) {
            assertEquals(bigOut, toolContents.get(i));
        }
    }

    @Test
    public void testRepairsDanglingToolCallsFromInterruptedSession() throws Exception {
        List<ChatMessage> history = new ArrayList<>();
        history.add(ChatMessage.user(1L, "run two commands"));
        String raw = "{\"role\":\"assistant\",\"content\":null,\"tool_calls\":["
                + "{\"id\":\"call_1\",\"type\":\"function\",\"function\":{\"name\":\"run_shell\",\"arguments\":\"{\\\"command\\\":\\\"id\\\"}\"}},"
                + "{\"id\":\"call_2\",\"type\":\"function\",\"function\":{\"name\":\"run_shell\",\"arguments\":\"{\\\"command\\\":\\\"ls\\\"}\"}}]}";
        history.add(ChatMessage.assistantRaw(1L, "", raw));
        // Simulate crash/cancel after call_1 completed, leaving call_2 dangling before next user turn
        history.add(ChatMessage.tool(1L, "call_1", "run_shell", "id", "uid=0", 0));
        history.add(ChatMessage.user(1L, "next question"));

        JSONArray msgs = ContextCompactor.buildApiMessages("SYS", history, 20, 6);
        // Expected: system, user, assistant(2 calls), tool(call_1), synthetic tool(call_2), user(next)
        assertEquals(6, msgs.length());
        assertEquals("tool", msgs.getJSONObject(4).getString("role"));
        assertEquals("call_2", msgs.getJSONObject(4).getString("tool_call_id"));
        assertTrue(msgs.getJSONObject(4).getString("content").contains("INTERRUPTED"));
        assertEquals("user", msgs.getJSONObject(5).getString("role"));
    }

    @Test
    public void testPinsActiveUserGoalDuringVeryLongToolRunWithoutOrphanTools() throws Exception {
        List<ChatMessage> history = new ArrayList<>();
        history.add(ChatMessage.user(1L, "ORIGINAL_GOAL_MUST_NOT_BE_FORGOTTEN"));
        for (int i = 0; i < 35; i++) {
            String cid = "c_" + i;
            String raw = "{\"role\":\"assistant\",\"content\":null,\"tool_calls\":[{\"id\":\"" + cid
                    + "\",\"type\":\"function\",\"function\":{\"name\":\"run_shell\",\"arguments\":\"{\\\"command\\\":\\\"step " + i + "\\\"}\"}}]}";
            history.add(ChatMessage.assistantRaw(1L, "", raw));
            history.add(ChatMessage.tool(1L, cid, "run_shell", "step " + i, "out " + i, 0));
        }

        // 71 messages total, limit 20 -> must keep pinned user goal + recent valid assistant/tool pairs, <= 22 messages total
        JSONArray msgs = ContextCompactor.buildApiMessages("SYS", history, 20, 6);
        assertEquals("system", msgs.getJSONObject(0).getString("role"));
        assertEquals("user", msgs.getJSONObject(1).getString("role"));
        assertEquals("ORIGINAL_GOAL_MUST_NOT_BE_FORGOTTEN", msgs.getJSONObject(1).getString("content"));
        assertTrue("Long tool run should be bounded near limit, got " + msgs.length(), msgs.length() <= 23);
        for (int i = 1; i < msgs.length(); i++) {
            if ("tool".equals(msgs.getJSONObject(i).getString("role"))) {
                String prevRole = msgs.getJSONObject(i - 1).getString("role");
                assertTrue("No orphan tool allowed at " + i, "assistant".equals(prevRole) || "tool".equals(prevRole));
            }
        }
    }
}
