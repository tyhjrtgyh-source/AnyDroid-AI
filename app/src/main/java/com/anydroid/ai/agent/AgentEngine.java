package com.anydroid.ai.agent;

import com.anydroid.ai.exec.ExecResult;
import com.anydroid.ai.exec.OutputTruncator;
import com.anydroid.ai.exec.PersistentShellSession;
import com.anydroid.ai.exec.SandboxPolicy;
import com.anydroid.ai.exec.ShellExecutor;
import com.anydroid.ai.model.ApiProfile;
import com.anydroid.ai.model.ChatMessage;
import com.anydroid.ai.model.ToolCall;
import com.anydroid.ai.net.OpenAiClient;
import com.anydroid.ai.net.OpenAiResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONArray;
import org.json.JSONObject;

public class AgentEngine {
    public static final int CONTEXT_MAX_MESSAGES = 60;
    private static final int CONTEXT_KEEP_RECENT_TOOLS = 10;
    private static final int MAX_CMD_TIMEOUT_SEC = 300;

    public interface ApprovalHandler {
        boolean requestApproval(String command, String riskReason, int sandboxLevel);
    }

    public interface LiveListener {
        void onStreamUpdate(String reasoningSoFar, String contentSoFar);
        void onStreamClear();
        void onToolRunning(String command);
        void onUsageLogged(int promptTokens, int completionTokens, long durationMs);
        void onAuditLogged(int sandboxLevel, String decision, String command, int exitCode, long durationMs);
    }

    private final OpenAiClient client;
    private PersistentShellSession shellSession;
    private int sandboxLevel = SandboxPolicy.LEVEL_ADMIN;
    private ApprovalHandler approvalHandler;
    private LiveListener liveListener;

    public AgentEngine(OpenAiClient client) {
        this.client = client;
    }

    public void setShellSession(PersistentShellSession shellSession) {
        this.shellSession = shellSession;
    }

    public void setSandboxLevel(int sandboxLevel) {
        this.sandboxLevel = sandboxLevel;
    }

    public void setApprovalHandler(ApprovalHandler approvalHandler) {
        this.approvalHandler = approvalHandler;
    }

    public void setLiveListener(LiveListener liveListener) {
        this.liveListener = liveListener;
    }

    public void runTask(ApiProfile profile, long sessionId, List<ChatMessage> existingHistory,
                        String userPrompt, ShellExecutor executorOrNull,
                        int maxSteps, int defaultTimeoutSec, int maxOutputChars,
                        String systemPrompt, AtomicBoolean cancelFlag, AgentCallback callback) {
        runTask(profile, sessionId, existingHistory, userPrompt, executorOrNull,
                maxSteps, defaultTimeoutSec, maxOutputChars, systemPrompt,
                OpenAiClient.THINKING_DEFAULT, cancelFlag, callback);
    }

    public void runTask(ApiProfile profile, long sessionId, List<ChatMessage> existingHistory,
                        String userPrompt, ShellExecutor executorOrNull,
                        int maxSteps, int defaultTimeoutSec, int maxOutputChars,
                        String systemPrompt, String thinkingLevel,
                        AtomicBoolean cancelFlag, AgentCallback callback) {
        List<ChatMessage> working = new ArrayList<>();
        if (existingHistory != null) {
            working.addAll(existingHistory);
        }

        ChatMessage userMsg = ChatMessage.user(sessionId, userPrompt);
        working.add(userMsg);
        if (callback != null) callback.onMessageAppended(userMsg);

        boolean allowTools = (executorOrNull != null);
        boolean unlimited = (maxSteps <= 0);
        int reportedMax = unlimited ? 0 : maxSteps;
        int totalPromptTokens = 0;
        int totalCompletionTokens = 0;
        long totalDurationMs = 0L;

        for (int step = 1; unlimited || step <= maxSteps; step++) {
            if (cancelFlag != null && cancelFlag.get()) {
                finish(callback, "已手动停止");
                return;
            }
            if (callback != null) callback.onStepStart(step, reportedMax);

            JSONArray apiMessages;
            try {
                apiMessages = ContextCompactor.buildApiMessages(
                        systemPrompt, working, CONTEXT_MAX_MESSAGES, CONTEXT_KEEP_RECENT_TOOLS);
            } catch (Throwable t) {
                appendAssistantNotice(working, sessionId, "上下文序列化失败: " + t.getMessage(), callback);
                finish(callback, "上下文异常");
                return;
            }

            OpenAiResponse resp = callModel(profile, apiMessages, allowTools, thinkingLevel, cancelFlag);
            if (liveListener != null) liveListener.onStreamClear();

            if (cancelFlag != null && cancelFlag.get()) {
                finish(callback, "已手动停止");
                return;
            }
            if (!resp.success) {
                appendAssistantNotice(working, sessionId, "API 请求失败：" + resp.errorMessage, callback);
                finish(callback, "请求失败");
                return;
            }

            totalPromptTokens += resp.promptTokens;
            totalCompletionTokens += resp.completionTokens;
            totalDurationMs += resp.durationMs;
            if (liveListener != null && (resp.promptTokens > 0 || resp.completionTokens > 0 || resp.durationMs > 0)) {
                liveListener.onUsageLogged(resp.promptTokens, resp.completionTokens, resp.durationMs);
            }

            if (resp.toolCalls == null || resp.toolCalls.isEmpty()) {
                String text = resp.assistantText;
                String reasoning = resp.reasoningText != null ? resp.reasoningText : "";
                if ((text == null || text.trim().isEmpty()) && !reasoning.isEmpty()) {
                    text = reasoning;
                    reasoning = "";
                }
                ChatMessage reply = ChatMessage.assistantRaw(
                        sessionId,
                        text != null ? text : "",
                        reasoning,
                        resp.rawMessageJson,
                        totalPromptTokens,
                        totalCompletionTokens,
                        totalDurationMs);
                working.add(reply);
                if (callback != null) callback.onMessageAppended(reply);
                finish(callback, "执行完成");
                return;
            }

            ChatMessage assistantCallMsg = ChatMessage.assistantRaw(
                    sessionId, resp.assistantText, resp.reasoningText, resp.rawMessageJson, 0, 0, 0L);
            working.add(assistantCallMsg);
            if (callback != null) callback.onMessageAppended(assistantCallMsg);

            for (int i = 0; i < resp.toolCalls.size(); i++) {
                ToolCall tc = resp.toolCalls.get(i);
                if (cancelFlag != null && cancelFlag.get()) {
                    for (int j = i; j < resp.toolCalls.size(); j++) {
                        ToolCall skipped = resp.toolCalls.get(j);
                        ChatMessage stub = ChatMessage.tool(sessionId, skipped.id, skipped.name,
                                skipped.argumentsJson, "[CANCELLED] 用户已手动中止执行。", -3);
                        working.add(stub);
                        if (callback != null) callback.onMessageAppended(stub);
                    }
                    finish(callback, "已手动停止");
                    return;
                }
                ChatMessage toolMsg = executeSingleTool(sessionId, tc, executorOrNull, defaultTimeoutSec, maxOutputChars, cancelFlag);
                working.add(toolMsg);
                if (callback != null) callback.onMessageAppended(toolMsg);
            }
        }

        appendAssistantNotice(working, sessionId, "已达到步数上限（" + maxSteps + " 步）。发送「继续」可接着执行，或在高级设置中将步数设为 0（不限）。", callback);
        finish(callback, "达到步数上限");
    }

    private OpenAiResponse callModel(ApiProfile profile, JSONArray apiMessages, boolean allowTools,
                                     String thinkingLevel, AtomicBoolean cancelFlag) {
        if (liveListener != null) {
            final StringBuilder rBuf = new StringBuilder();
            final StringBuilder cBuf = new StringBuilder();
            return client.chatCompletionStream(profile, apiMessages, allowTools, thinkingLevel, cancelFlag,
                    new OpenAiClient.StreamListener() {
                        @Override
                        public void onReasoningDelta(String delta) {
                            rBuf.append(delta);
                            liveListener.onStreamUpdate(rBuf.toString(), cBuf.toString());
                        }

                        @Override
                        public void onContentDelta(String delta) {
                            cBuf.append(delta);
                            liveListener.onStreamUpdate(rBuf.toString(), cBuf.toString());
                        }
                    });
        }
        return (thinkingLevel == null || OpenAiClient.THINKING_DEFAULT.equals(thinkingLevel))
                ? client.chatCompletion(profile, apiMessages, allowTools, cancelFlag)
                : client.chatCompletion(profile, apiMessages, allowTools, thinkingLevel, cancelFlag);
    }

    private ChatMessage executeSingleTool(long sessionId, ToolCall tc, ShellExecutor executor,
                                          int defaultTimeoutSec, int maxOutputChars, AtomicBoolean cancelFlag) {
        if (!"run_shell".equals(tc.name)) {
            return ChatMessage.tool(sessionId, tc.id, tc.name, tc.argumentsJson,
                    "[ERROR] 仅提供自由万能工具 run_shell，不支持: " + tc.name, -1);
        }
        String command = "";
        int timeoutSec = defaultTimeoutSec;
        try {
            JSONObject args = new JSONObject(tc.argumentsJson != null && !tc.argumentsJson.trim().isEmpty() ? tc.argumentsJson : "{}");
            command = args.optString("command", "");
            if (args.has("timeout_sec") && !args.isNull("timeout_sec")) {
                timeoutSec = Math.max(1, Math.min(MAX_CMD_TIMEOUT_SEC, args.optInt("timeout_sec", defaultTimeoutSec)));
            }
        } catch (Throwable t) {
            return ChatMessage.tool(sessionId, tc.id, tc.name, tc.argumentsJson,
                    "[ERROR] 工具参数 JSON 解析失败: " + t.getMessage(), -1);
        }

        if (command.trim().isEmpty()) {
            return ChatMessage.tool(sessionId, tc.id, tc.name, command, "[ERROR] command 参数为空", -1);
        }

        SandboxPolicy.EvalResult eval = SandboxPolicy.evaluate(sandboxLevel, command);
        if (eval.decision == SandboxPolicy.Decision.DENY) {
            logAudit("DENY", command, -2, 0L);
            ExecResult blocked = ExecResult.blocked(eval.reason);
            return ChatMessage.tool(sessionId, tc.id, tc.name, command, blocked.output, blocked.exitCode);
        }

        if (eval.decision == SandboxPolicy.Decision.ASK_APPROVAL) {
            boolean approved = approvalHandler != null && approvalHandler.requestApproval(command, eval.reason, sandboxLevel);
            if (!approved) {
                logAudit("USER_DENIED", command, -2, 0L);
                return ChatMessage.tool(sessionId, tc.id, tc.name, command,
                        "[DENIED] 用户拒绝执行此敏感命令（" + eval.reason + "）", -2);
            }
        }

        if (executor == null) {
            return ChatMessage.tool(sessionId, tc.id, tc.name, command, "[ERROR] 当前无可用高权限执行器", -1);
        }

        if (liveListener != null) {
            liveListener.onToolRunning(command);
        }
        ExecResult res = (shellSession != null)
                ? shellSession.exec(executor, command, timeoutSec, cancelFlag)
                : executor.exec(command, timeoutSec, cancelFlag);
        logAudit(eval.decision == SandboxPolicy.Decision.ASK_APPROVAL ? "APPROVED" : "ALLOW",
                command, res.exitCode, res.durationMs);
        String truncated = OutputTruncator.truncate(res.output, maxOutputChars);
        String formatted = "exit_code=" + res.exitCode + " (" + res.durationMs + "ms)\n" + truncated;
        return ChatMessage.tool(sessionId, tc.id, tc.name, command, formatted.trim(), res.exitCode);
    }

    private void logAudit(String decision, String command, int exitCode, long durationMs) {
        if (liveListener != null) {
            liveListener.onAuditLogged(sandboxLevel, decision, command, exitCode, durationMs);
        }
    }

    private static void appendAssistantNotice(List<ChatMessage> working, long sessionId, String text, AgentCallback cb) {
        ChatMessage m = ChatMessage.assistantText(sessionId, text);
        working.add(m);
        if (cb != null) cb.onMessageAppended(m);
    }

    private static void finish(AgentCallback cb, String status) {
        if (cb != null) cb.onFinished(status);
    }
}
