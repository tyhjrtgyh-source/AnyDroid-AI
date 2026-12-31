package com.anydroid.ai.agent;

import com.anydroid.ai.exec.ExecResult;
import com.anydroid.ai.exec.ShellExecutor;
import com.anydroid.ai.model.ApiProfile;
import com.anydroid.ai.model.ChatMessage;
import com.anydroid.ai.model.ToolCall;
import com.anydroid.ai.net.OpenAiClient;
import com.anydroid.ai.net.OpenAiResponse;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.JSONArray;
import org.junit.Test;
import static org.junit.Assert.*;

public class AgentEngineTest {

    private static ApiProfile dummyProfile() {
        return new ApiProfile("1", "Mock", "http://localhost", "key", "model", null, null);
    }

    @Test
    public void testMultiStepToolLoopCompletesAndPersistsMessages() {
        final AtomicInteger turn = new AtomicInteger(0);
        OpenAiClient fakeClient = new OpenAiClient() {
            @Override
            public OpenAiResponse chatCompletion(ApiProfile p, JSONArray msgs, boolean includeTools, AtomicBoolean cancel) {
                assertTrue(includeTools);
                int t = turn.getAndIncrement();
                if (t == 0) {
                    ToolCall tc = new ToolCall("call_1", "run_shell", "{\"command\":\"dumpsys battery | grep level\"}");
                    String raw = "{\"role\":\"assistant\",\"content\":null,\"tool_calls\":[{\"id\":\"call_1\",\"type\":\"function\",\"function\":{\"name\":\"run_shell\",\"arguments\":\"{\\\"command\\\":\\\"dumpsys battery | grep level\\\"}\"}}]}";
                    return OpenAiResponse.ok(200, "", "", raw, Collections.singletonList(tc));
                }
                return OpenAiResponse.ok(200, "当前电量 80%。", "", "{\"role\":\"assistant\",\"content\":\"当前电量 80%。\"}", Collections.<ToolCall>emptyList());
            }
        };

        final List<String> executedCmds = new ArrayList<>();
        ShellExecutor fakeExec = new ShellExecutor() {
            @Override public String getModeName() { return "Root"; }
            @Override public boolean isAvailable() { return true; }
            @Override public ExecResult exec(String cmd, int timeoutSec, AtomicBoolean cancelFlag) {
                executedCmds.add(cmd);
                return ExecResult.ok("  level: 80", 12);
            }
        };

        final List<ChatMessage> appended = new ArrayList<>();
        final List<String> finishEvents = new ArrayList<>();
        AgentEngine engine = new AgentEngine(fakeClient);
        engine.runTask(dummyProfile(), 1L, new ArrayList<ChatMessage>(), "查电量", fakeExec,
                15, 15, 8000, "SYS", new AtomicBoolean(false), new AgentCallback() {
                    @Override public void onStepStart(int step, int maxSteps) {}
                    @Override public void onMessageAppended(ChatMessage msg) { appended.add(msg); }
                    @Override public void onFinished(String statusText) { finishEvents.add(statusText); }
                });

        assertEquals(1, executedCmds.size());
        assertEquals("dumpsys battery | grep level", executedCmds.get(0));
        // user + assistant(tool_calls) + tool + assistant(final) = 4
        assertEquals(4, appended.size());
        assertEquals(ChatMessage.ROLE_USER, appended.get(0).role);
        assertEquals(ChatMessage.ROLE_ASSISTANT, appended.get(1).role);
        assertEquals(ChatMessage.ROLE_TOOL, appended.get(2).role);
        assertTrue(appended.get(2).content.contains("level: 80"));
        assertEquals(ChatMessage.ROLE_ASSISTANT, appended.get(3).role);
        assertEquals("当前电量 80%。", appended.get(3).content);
        assertEquals(1, finishEvents.size());
    }

    @Test
    public void testBlockedCommandReturnsStructuredErrorWithoutExecuting() {
        final AtomicInteger turn = new AtomicInteger(0);
        OpenAiClient fakeClient = new OpenAiClient() {
            @Override
            public OpenAiResponse chatCompletion(ApiProfile p, JSONArray msgs, boolean includeTools, AtomicBoolean cancel) {
                if (turn.getAndIncrement() == 0) {
                    ToolCall tc = new ToolCall("call_bad", "run_shell", "{\"command\":\"rm -rf /data\"}");
                    String raw = "{\"role\":\"assistant\",\"content\":null,\"tool_calls\":[{\"id\":\"call_bad\",\"type\":\"function\",\"function\":{\"name\":\"run_shell\",\"arguments\":\"{\\\"command\\\":\\\"rm -rf /data\\\"}\"}}]}";
                    return OpenAiResponse.ok(200, "", "", raw, Collections.singletonList(tc));
                }
                return OpenAiResponse.ok(200, "已被拦截，停止操作。", "", "{\"role\":\"assistant\",\"content\":\"已被拦截，停止操作。\"}", Collections.<ToolCall>emptyList());
            }
        };

        final AtomicBoolean execCalled = new AtomicBoolean(false);
        ShellExecutor fakeExec = new ShellExecutor() {
            @Override public String getModeName() { return "Root"; }
            @Override public boolean isAvailable() { return true; }
            @Override public ExecResult exec(String cmd, int timeoutSec, AtomicBoolean cancelFlag) {
                execCalled.set(true);
                return ExecResult.ok("", 1);
            }
        };

        final List<ChatMessage> appended = new ArrayList<>();
        new AgentEngine(fakeClient).runTask(dummyProfile(), 1L, new ArrayList<ChatMessage>(), "清空", fakeExec,
                10, 15, 8000, "SYS", new AtomicBoolean(false), new AgentCallback() {
                    @Override public void onStepStart(int step, int maxSteps) {}
                    @Override public void onMessageAppended(ChatMessage msg) { appended.add(msg); }
                    @Override public void onFinished(String statusText) {}
                });

        assertFalse("Blocked command MUST NOT invoke ShellExecutor.exec", execCalled.get());
        assertEquals(ChatMessage.ROLE_TOOL, appended.get(2).role);
        assertTrue(appended.get(2).content.startsWith("[BLOCKED]"));
        assertEquals(-2, appended.get(2).exitCode);
    }

    @Test
    public void testUnprivilegedModeOmitsToolsAndRepliesDirectly() {
        final AtomicBoolean sawToolsFlag = new AtomicBoolean(true);
        OpenAiClient fakeClient = new OpenAiClient() {
            @Override
            public OpenAiResponse chatCompletion(ApiProfile p, JSONArray msgs, boolean includeTools, AtomicBoolean cancel) {
                sawToolsFlag.set(includeTools);
                return OpenAiResponse.ok(200, "纯聊天回复", "", "{\"role\":\"assistant\",\"content\":\"纯聊天回复\"}", Collections.<ToolCall>emptyList());
            }
        };

        final List<ChatMessage> appended = new ArrayList<>();
        new AgentEngine(fakeClient).runTask(dummyProfile(), 1L, new ArrayList<ChatMessage>(), "你好", null,
                10, 15, 8000, "SYS", new AtomicBoolean(false), new AgentCallback() {
                    @Override public void onStepStart(int step, int maxSteps) {}
                    @Override public void onMessageAppended(ChatMessage msg) { appended.add(msg); }
                    @Override public void onFinished(String statusText) {}
                });

        assertFalse("Unprivileged mode MUST omit tools", sawToolsFlag.get());
        assertEquals(2, appended.size());
        assertEquals("纯聊天回复", appended.get(1).content);
    }

    @Test
    public void testMaxStepsAndCancelStopLoop() {
        OpenAiClient endlessToolClient = new OpenAiClient() {
            @Override
            public OpenAiResponse chatCompletion(ApiProfile p, JSONArray msgs, boolean includeTools, AtomicBoolean cancel) {
                ToolCall tc = new ToolCall("c", "run_shell", "{\"command\":\"echo loop\"}");
                String raw = "{\"role\":\"assistant\",\"content\":null,\"tool_calls\":[{\"id\":\"c\",\"type\":\"function\",\"function\":{\"name\":\"run_shell\",\"arguments\":\"{\\\"command\\\":\\\"echo loop\\\"}\"}}]}";
                return OpenAiResponse.ok(200, "", "", raw, Collections.singletonList(tc));
            }
        };
        ShellExecutor fakeExec = new ShellExecutor() {
            @Override public String getModeName() { return "Root"; }
            @Override public boolean isAvailable() { return true; }
            @Override public ExecResult exec(String cmd, int timeoutSec, AtomicBoolean cancelFlag) {
                return ExecResult.ok("loop", 1);
            }
        };

        final AtomicInteger stepsSeen = new AtomicInteger(0);
        new AgentEngine(endlessToolClient).runTask(dummyProfile(), 1L, new ArrayList<ChatMessage>(), "loop", fakeExec,
                2, 15, 8000, "SYS", new AtomicBoolean(false), new AgentCallback() {
                    @Override public void onStepStart(int step, int maxSteps) { stepsSeen.incrementAndGet(); }
                    @Override public void onMessageAppended(ChatMessage msg) {}
                    @Override public void onFinished(String statusText) {}
                });
        assertEquals(2, stepsSeen.get());

        // Test immediate cancel
        final AtomicBoolean cancel = new AtomicBoolean(true);
        final AtomicInteger stepsAfterCancel = new AtomicInteger(0);
        new AgentEngine(endlessToolClient).runTask(dummyProfile(), 1L, new ArrayList<ChatMessage>(), "loop", fakeExec,
                5, 15, 8000, "SYS", cancel, new AgentCallback() {
                    @Override public void onStepStart(int step, int maxSteps) { stepsAfterCancel.incrementAndGet(); }
                    @Override public void onMessageAppended(ChatMessage msg) {}
                    @Override public void onFinished(String statusText) {}
                });
        assertEquals(0, stepsAfterCancel.get());
    }

    @Test
    public void testCancelMidMultiToolCallEmitsCancelledStubForRemainingCalls() {
        final AtomicBoolean cancel = new AtomicBoolean(false);
        OpenAiClient multiToolClient = new OpenAiClient() {
            @Override
            public OpenAiResponse chatCompletion(ApiProfile p, JSONArray msgs, boolean includeTools, AtomicBoolean c) {
                List<ToolCall> calls = Arrays.asList(
                        new ToolCall("c1", "run_shell", "{\"command\":\"echo 1\"}"),
                        new ToolCall("c2", "run_shell", "{\"command\":\"echo 2\"}")
                );
                String raw = "{\"role\":\"assistant\",\"content\":null,\"tool_calls\":["
                        + "{\"id\":\"c1\",\"type\":\"function\",\"function\":{\"name\":\"run_shell\",\"arguments\":\"{\\\"command\\\":\\\"echo 1\\\"}\"}},"
                        + "{\"id\":\"c2\",\"type\":\"function\",\"function\":{\"name\":\"run_shell\",\"arguments\":\"{\\\"command\\\":\\\"echo 2\\\"}\"}}]}";
                return OpenAiResponse.ok(200, "", "", raw, calls);
            }
        };
        ShellExecutor cancellingExec = new ShellExecutor() {
            @Override public String getModeName() { return "Root"; }
            @Override public boolean isAvailable() { return true; }
            @Override public ExecResult exec(String cmd, int timeoutSec, AtomicBoolean cancelFlag) {
                cancel.set(true); // user taps stop during first tool
                return ExecResult.ok("1", 5);
            }
        };

        final List<ChatMessage> appended = new ArrayList<>();
        new AgentEngine(multiToolClient).runTask(dummyProfile(), 1L, new ArrayList<ChatMessage>(), "two", cancellingExec,
                5, 15, 8000, "SYS", cancel, new AgentCallback() {
                    @Override public void onStepStart(int step, int maxSteps) {}
                    @Override public void onMessageAppended(ChatMessage msg) { appended.add(msg); }
                    @Override public void onFinished(String statusText) {}
                });

        // Must have user + assistant + tool(c1) + cancelled stub tool(c2) so session is never poisoned!
        assertEquals(4, appended.size());
        assertEquals("c1", appended.get(2).toolCallId);
        assertEquals("c2", appended.get(3).toolCallId);
        assertTrue(appended.get(3).content.contains("CANCELLED"));
    }

    @Test
    public void testAggregatesUsageTokensAndReasoningAcrossMultiStepToolLoop() {
        final AtomicInteger turn = new AtomicInteger(0);
        OpenAiClient fakeClient = new OpenAiClient() {
            @Override
            public OpenAiResponse chatCompletion(ApiProfile p, JSONArray msgs, boolean includeTools,
                                                 String thinkingLevel, AtomicBoolean cancel) {
                assertEquals("low", thinkingLevel);
                if (turn.getAndIncrement() == 0) {
                    ToolCall tc = new ToolCall("c1", "run_shell", "{\"command\":\"id\"}");
                    String raw = "{\"role\":\"assistant\",\"content\":null,\"tool_calls\":[{\"id\":\"c1\",\"type\":\"function\",\"function\":{\"name\":\"run_shell\",\"arguments\":\"{\\\"command\\\":\\\"id\\\"}\"}}]}";
                    return OpenAiResponse.ok(200, "", "step1 thinking", raw, Collections.singletonList(tc), 100, 20, 500L);
                }
                return OpenAiResponse.ok(200, "uid=0", "final thinking", "{\"role\":\"assistant\",\"content\":\"uid=0\"}",
                        Collections.<ToolCall>emptyList(), 250, 45, 700L);
            }
        };
        ShellExecutor fakeExec = new ShellExecutor() {
            @Override public String getModeName() { return "Root"; }
            @Override public boolean isAvailable() { return true; }
            @Override public ExecResult exec(String cmd, int timeoutSec, AtomicBoolean cancelFlag) {
                return ExecResult.ok("uid=0", 10);
            }
        };

        final List<ChatMessage> appended = new ArrayList<>();
        new AgentEngine(fakeClient).runTask(dummyProfile(), 1L, new ArrayList<ChatMessage>(), "check id", fakeExec,
                10, 15, 8000, "SYS", "low", new AtomicBoolean(false), new AgentCallback() {
                    @Override public void onStepStart(int step, int maxSteps) {}
                    @Override public void onMessageAppended(ChatMessage msg) { appended.add(msg); }
                    @Override public void onFinished(String statusText) {}
                });

        ChatMessage finalMsg = appended.get(appended.size() - 1);
        assertEquals("uid=0", finalMsg.content);
        assertEquals("final thinking", finalMsg.reasoningText);
        assertEquals(350, finalMsg.promptTokens);
        assertEquals(65, finalMsg.completionTokens);
        assertEquals(1200L, finalMsg.durationMs);
    }

    @Test
    public void testUnlimitedStepsWhenMaxStepsIsZeroRunsBeyondTwentySteps() {
        final AtomicInteger turn = new AtomicInteger(0);
        OpenAiClient longTaskClient = new OpenAiClient() {
            @Override
            public OpenAiResponse chatCompletion(ApiProfile p, JSONArray msgs, boolean includeTools, AtomicBoolean cancel) {
                int t = turn.incrementAndGet();
                if (t <= 22) {
                    String id = "call_" + t;
                    ToolCall tc = new ToolCall(id, "run_shell", "{\"command\":\"echo step" + t + "\"}");
                    String raw = "{\"role\":\"assistant\",\"content\":null,\"tool_calls\":[{\"id\":\"" + id
                            + "\",\"type\":\"function\",\"function\":{\"name\":\"run_shell\",\"arguments\":\"{\\\"command\\\":\\\"echo step" + t + "\\\"}\"}}]}";
                    return OpenAiResponse.ok(200, "", "", raw, Collections.singletonList(tc));
                }
                return OpenAiResponse.ok(200, "22步任务全部完成", "", "{\"role\":\"assistant\",\"content\":\"22步任务全部完成\"}",
                        Collections.<ToolCall>emptyList());
            }
        };
        ShellExecutor fakeExec = new ShellExecutor() {
            @Override public String getModeName() { return "Root"; }
            @Override public boolean isAvailable() { return true; }
            @Override public ExecResult exec(String cmd, int timeoutSec, AtomicBoolean cancelFlag) {
                return ExecResult.ok("ok", 2);
            }
        };

        final List<ChatMessage> appended = new ArrayList<>();
        new AgentEngine(longTaskClient).runTask(dummyProfile(), 1L, new ArrayList<ChatMessage>(), "long autonomous task", fakeExec,
                0, 30, 12000, "SYS", new AtomicBoolean(false), new AgentCallback() {
                    @Override public void onStepStart(int step, int maxSteps) {}
                    @Override public void onMessageAppended(ChatMessage msg) { appended.add(msg); }
                    @Override public void onFinished(String statusText) {}
                });

        assertEquals(23, turn.get());
        assertEquals("22步任务全部完成", appended.get(appended.size() - 1).content);
    }

    @Test
    public void testSandboxApprovalRejectsHighRiskCommandWhenUserDenies() {
        final AtomicInteger turn = new AtomicInteger(0);
        OpenAiClient fakeClient = new OpenAiClient() {
            @Override
            public OpenAiResponse chatCompletion(ApiProfile p, JSONArray msgs, boolean includeTools, AtomicBoolean cancel) {
                if (turn.getAndIncrement() == 0) {
                    ToolCall tc = new ToolCall("c_un", "run_shell", "{\"command\":\"pm uninstall com.example.app\"}");
                    String raw = "{\"role\":\"assistant\",\"content\":null,\"tool_calls\":[{\"id\":\"c_un\",\"type\":\"function\",\"function\":{\"name\":\"run_shell\",\"arguments\":\"{\\\"command\\\":\\\"pm uninstall com.example.app\\\"}\"}}]}";
                    return OpenAiResponse.ok(200, "", "", raw, Collections.singletonList(tc));
                }
                return OpenAiResponse.ok(200, "已按你的决定取消卸载。", "", "{\"role\":\"assistant\",\"content\":\"已按你的决定取消卸载。\"}",
                        Collections.<ToolCall>emptyList());
            }
        };
        final AtomicBoolean execInvoked = new AtomicBoolean(false);
        ShellExecutor fakeExec = new ShellExecutor() {
            @Override public String getModeName() { return "Root"; }
            @Override public boolean isAvailable() { return true; }
            @Override public ExecResult exec(String cmd, int timeoutSec, AtomicBoolean cancelFlag) {
                execInvoked.set(true);
                return ExecResult.ok("Success", 5);
            }
        };

        final List<ChatMessage> appended = new ArrayList<>();
        AgentEngine engine = new AgentEngine(fakeClient);
        engine.setSandboxLevel(com.anydroid.ai.exec.SandboxPolicy.LEVEL_ADMIN);
        engine.setApprovalHandler(new AgentEngine.ApprovalHandler() {
            @Override
            public boolean requestApproval(String command, String riskReason, int level) {
                return false; // user denies
            }
        });

        engine.runTask(dummyProfile(), 1L, new ArrayList<ChatMessage>(), "uninstall app", fakeExec,
                0, 30, 12000, "SYS", new AtomicBoolean(false), new AgentCallback() {
                    @Override public void onStepStart(int step, int maxSteps) {}
                    @Override public void onMessageAppended(ChatMessage msg) { appended.add(msg); }
                    @Override public void onFinished(String statusText) {}
                });

        assertFalse("Denied command MUST NOT execute", execInvoked.get());
        assertEquals(ChatMessage.ROLE_TOOL, appended.get(2).role);
        assertTrue(appended.get(2).content.contains("DENIED"));
    }
}
