package com.anydroid.ai.agent;

import com.anydroid.ai.exec.BackgroundJobManager;
import com.anydroid.ai.exec.CommandGuard;
import com.anydroid.ai.exec.ExecResult;
import com.anydroid.ai.exec.OutputTruncator;
import com.anydroid.ai.exec.PersistentShellSession;
import com.anydroid.ai.exec.RollbackStore;
import com.anydroid.ai.exec.ShellExecutor;
import com.anydroid.ai.model.ApiProfile;
import com.anydroid.ai.model.ChatMessage;
import com.anydroid.ai.model.SkillCard;
import com.anydroid.ai.model.ToolCall;
import com.anydroid.ai.net.OpenAiClient;
import com.anydroid.ai.net.OpenAiResponse;
import com.anydroid.ai.storage.SkillStore;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONArray;
import org.json.JSONObject;

public class AgentEngine {
    public static final int CONTEXT_MAX_MESSAGES = 20;
    private static final int CONTEXT_KEEP_RECENT_TOOLS = 6;

    private final OpenAiClient client;
    private PersistentShellSession shellSession;
    private BackgroundJobManager bgJobManager;
    private RollbackStore rollbackStore;
    private SkillStore skillStore;

    public AgentEngine(OpenAiClient client) {
        this.client = client;
    }

    public void setAdminContext(PersistentShellSession shellSession,
                                BackgroundJobManager bgJobManager,
                                RollbackStore rollbackStore,
                                SkillStore skillStore) {
        this.shellSession = shellSession;
        this.bgJobManager = bgJobManager;
        this.rollbackStore = rollbackStore;
        this.skillStore = skillStore;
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
        int safeMaxSteps = Math.max(1, maxSteps);
        int totalPromptTokens = 0;
        int totalCompletionTokens = 0;
        long totalDurationMs = 0L;

        for (int step = 1; step <= safeMaxSteps; step++) {
            if (cancelFlag != null && cancelFlag.get()) {
                finish(callback, "已手动停止");
                return;
            }
            if (callback != null) callback.onStepStart(step, safeMaxSteps);

            JSONArray apiMessages;
            try {
                apiMessages = ContextCompactor.buildApiMessages(
                        systemPrompt, working, CONTEXT_MAX_MESSAGES, CONTEXT_KEEP_RECENT_TOOLS);
            } catch (Throwable t) {
                appendAssistantNotice(working, sessionId, "上下文序列化失败: " + t.getMessage(), callback);
                finish(callback, "上下文异常");
                return;
            }

            OpenAiResponse resp = (thinkingLevel == null || OpenAiClient.THINKING_DEFAULT.equals(thinkingLevel))
                    ? client.chatCompletion(profile, apiMessages, allowTools, cancelFlag)
                    : client.chatCompletion(profile, apiMessages, allowTools, thinkingLevel, cancelFlag);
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

        appendAssistantNotice(working, sessionId, "已达到单任务最大步数上限（" + safeMaxSteps + " 步），自动停止。", callback);
        finish(callback, "达到步数上限");
    }

    private ChatMessage executeSingleTool(long sessionId, ToolCall tc, ShellExecutor executor,
                                          int defaultTimeoutSec, int maxOutputChars, AtomicBoolean cancelFlag) {
        JSONObject args;
        try {
            args = new JSONObject(tc.argumentsJson != null && !tc.argumentsJson.trim().isEmpty() ? tc.argumentsJson : "{}");
        } catch (Throwable t) {
            return ChatMessage.tool(sessionId, tc.id, tc.name, tc.argumentsJson,
                    "[ERROR] 工具参数 JSON 解析失败: " + t.getMessage(), -1);
        }

        if ("run_shell".equals(tc.name)) {
            return handleRunShell(sessionId, tc, args, executor, defaultTimeoutSec, maxOutputChars, cancelFlag);
        }
        if ("bg_job".equals(tc.name)) {
            return handleBgJob(sessionId, tc, args);
        }
        if ("read_file".equals(tc.name)) {
            return handleReadFile(sessionId, tc, args, executor, defaultTimeoutSec, maxOutputChars, cancelFlag);
        }
        if ("write_file".equals(tc.name)) {
            return handleWriteFile(sessionId, tc, args, executor, defaultTimeoutSec, cancelFlag);
        }
        if ("rollback_action".equals(tc.name)) {
            return handleRollback(sessionId, tc, args, executor, defaultTimeoutSec, cancelFlag);
        }
        if ("read_skill".equals(tc.name)) {
            return handleReadSkill(sessionId, tc, args);
        }
        if ("save_skill".equals(tc.name)) {
            return handleSaveSkill(sessionId, tc, args);
        }

        return ChatMessage.tool(sessionId, tc.id, tc.name, tc.argumentsJson,
                "[ERROR] 不支持的工具名: " + tc.name, -1);
    }

    private ChatMessage handleRunShell(long sessionId, ToolCall tc, JSONObject args,
                                       ShellExecutor executor, int defaultTimeoutSec,
                                       int maxOutputChars, AtomicBoolean cancelFlag) {
        String command = args.optString("command", "");
        int timeoutSec = defaultTimeoutSec;
        if (args.has("timeout_sec") && !args.isNull("timeout_sec")) {
            timeoutSec = Math.max(1, Math.min(60, args.optInt("timeout_sec", defaultTimeoutSec)));
        }
        boolean background = args.optBoolean("background", false);

        if (command.trim().isEmpty()) {
            return ChatMessage.tool(sessionId, tc.id, tc.name, command, "[ERROR] command 参数为空", -1);
        }
        String blockReason = CommandGuard.check(command);
        if (blockReason != null) {
            ExecResult blocked = ExecResult.blocked(blockReason);
            return ChatMessage.tool(sessionId, tc.id, tc.name, command, blocked.output, blocked.exitCode);
        }
        if (executor == null) {
            return ChatMessage.tool(sessionId, tc.id, tc.name, command, "[ERROR] 当前无可用 Root 或 Shizuku 执行权限", -1);
        }

        if (background) {
            if (bgJobManager == null) {
                return ChatMessage.tool(sessionId, tc.id, tc.name, command, "[ERROR] 后台任务管理器未就绪", -1);
            }
            try {
                boolean asRoot = "Root".equalsIgnoreCase(executor.getModeName());
                String cwd = shellSession != null ? shellSession.getCurrentDir() : "/";
                BackgroundJobManager.JobInfo job = bgJobManager.startShellJob(asRoot, command, cwd, "");
                return ChatMessage.tool(sessionId, tc.id, tc.name, "[BG] " + command,
                        "Started background job: " + job.id + " (use bg_job logs/kill)", 0);
            } catch (Throwable t) {
                return ChatMessage.tool(sessionId, tc.id, tc.name, "[BG] " + command,
                        "[ERROR] 启动后台任务失败: " + t.getMessage(), -1);
            }
        }

        ExecResult res = (shellSession != null)
                ? shellSession.exec(executor, command, timeoutSec, cancelFlag)
                : executor.exec(command, timeoutSec, cancelFlag);
        String truncated = OutputTruncator.truncate(res.output, maxOutputChars);
        String formatted = "exit_code=" + res.exitCode + " (" + res.durationMs + "ms)\n" + truncated;
        return ChatMessage.tool(sessionId, tc.id, tc.name, command, formatted.trim(), res.exitCode);
    }

    private ChatMessage handleBgJob(long sessionId, ToolCall tc, JSONObject args) {
        if (bgJobManager == null) {
            return ChatMessage.tool(sessionId, tc.id, tc.name, args.toString(), "[ERROR] 后台任务管理器未初始化", -1);
        }
        String action = args.optString("action", "list").trim().toLowerCase();
        String jobId = args.optString("job_id", "").trim();
        if ("list".equals(action)) {
            return ChatMessage.tool(sessionId, tc.id, tc.name, "bg_job list", bgJobManager.formatJobList(), 0);
        }
        if ("logs".equals(action)) {
            return ChatMessage.tool(sessionId, tc.id, tc.name, "bg_job logs " + jobId, bgJobManager.getJobLogs(jobId), 0);
        }
        if ("kill".equals(action)) {
            boolean ok = bgJobManager.killJob(jobId);
            return ChatMessage.tool(sessionId, tc.id, tc.name, "bg_job kill " + jobId,
                    ok ? "Killed " + jobId : "[ERROR] Unknown job_id: " + jobId, ok ? 0 : -1);
        }
        return ChatMessage.tool(sessionId, tc.id, tc.name, action, "[ERROR] Unknown action: " + action, -1);
    }

    private ChatMessage handleReadFile(long sessionId, ToolCall tc, JSONObject args,
                                       ShellExecutor executor, int defaultTimeoutSec,
                                       int maxOutputChars, AtomicBoolean cancelFlag) {
        String path = args.optString("path", "").trim();
        if (path.isEmpty() || !path.startsWith("/")) {
            return ChatMessage.tool(sessionId, tc.id, tc.name, path, "[ERROR] path 必须是绝对路径", -1);
        }
        int maxBytes = Math.max(256, Math.min(maxOutputChars, args.optInt("max_bytes", 8000)));
        if (executor == null) {
            return ChatMessage.tool(sessionId, tc.id, tc.name, "read " + path, "[ERROR] 无高权限执行器", -1);
        }
        String cmd = "head -c " + maxBytes + " '" + path.replace("'", "'\\''") + "' 2>&1";
        ExecResult res = executor.exec(cmd, defaultTimeoutSec, cancelFlag);
        return ChatMessage.tool(sessionId, tc.id, tc.name, "read_file " + path,
                OutputTruncator.truncate(res.output, maxOutputChars), res.exitCode);
    }

    private ChatMessage handleWriteFile(long sessionId, ToolCall tc, JSONObject args,
                                        ShellExecutor executor, int defaultTimeoutSec,
                                        AtomicBoolean cancelFlag) {
        String path = args.optString("path", "").trim();
        String content = args.optString("content", "");
        boolean backup = args.optBoolean("backup", true);
        if (path.isEmpty() || !path.startsWith("/")) {
            return ChatMessage.tool(sessionId, tc.id, tc.name, path, "[ERROR] path 必须是绝对路径", -1);
        }
        if (path.startsWith("/dev/block") || path.startsWith("/proc/") || "/".equals(path)) {
            return ChatMessage.tool(sessionId, tc.id, tc.name, "write " + path, "[BLOCKED] 禁止直接覆写敏感系统设备路径", -2);
        }
        if (executor == null) {
            return ChatMessage.tool(sessionId, tc.id, tc.name, "write " + path, "[ERROR] 无高权限执行器", -1);
        }

        String snapNote = "";
        String quoted = "'" + path.replace("'", "'\\''") + "'";
        if (backup && rollbackStore != null) {
            ExecResult oldRes = executor.exec("test -f " + quoted + " && cat " + quoted, 5, cancelFlag);
            if (oldRes.exitCode == 0) {
                try {
                    RollbackStore.Snapshot snap = rollbackStore.saveSnapshot(path, oldRes.output);
                    snapNote = " (backup snapshot=" + snap.id + ")";
                } catch (Throwable ignored) {
                }
            }
        }

        String b64 = encodeBase64(content.getBytes(StandardCharsets.UTF_8));
        String writeCmd = "printf '%s' '" + b64 + "' | base64 -d > " + quoted + " 2>&1";
        ExecResult res = executor.exec(writeCmd, defaultTimeoutSec, cancelFlag);
        if (res.exitCode != 0) {
            // Fallback for minimal Android 4.4 toolbox without base64 applet
            String eof = "ANYDROID_EOF_" + System.currentTimeMillis();
            String fallback = "cat << '" + eof + "' > " + quoted + "\n" + content + "\n" + eof + "\n";
            res = executor.exec(fallback, defaultTimeoutSec, cancelFlag);
        }
        String msg = (res.exitCode == 0 ? "Wrote " + content.length() + " chars to " + path + snapNote
                : "Write failed (exit=" + res.exitCode + "): " + res.output);
        return ChatMessage.tool(sessionId, tc.id, tc.name, "write_file " + path, msg, res.exitCode);
    }

    private ChatMessage handleRollback(long sessionId, ToolCall tc, JSONObject args,
                                       ShellExecutor executor, int defaultTimeoutSec,
                                       AtomicBoolean cancelFlag) {
        if (rollbackStore == null) {
            return ChatMessage.tool(sessionId, tc.id, tc.name, "rollback", "[ERROR] 回滚存储未初始化", -1);
        }
        String action = args.optString("action", "list").trim().toLowerCase();
        if ("list".equals(action)) {
            List<RollbackStore.Snapshot> list = rollbackStore.listSnapshots();
            if (list.isEmpty()) {
                return ChatMessage.tool(sessionId, tc.id, tc.name, "rollback list", "(no backup snapshots)", 0);
            }
            StringBuilder sb = new StringBuilder();
            for (RollbackStore.Snapshot s : list) {
                sb.append(s.id).append(" -> ").append(s.targetPath).append('\n');
            }
            return ChatMessage.tool(sessionId, tc.id, tc.name, "rollback list", sb.toString().trim(), 0);
        }
        if ("restore".equals(action)) {
            String id = args.optString("snapshot_id", "").trim();
            RollbackStore.Snapshot snap = rollbackStore.findSnapshot(id);
            String orig = rollbackStore.readSnapshotContent(id);
            if (snap == null || orig == null) {
                return ChatMessage.tool(sessionId, tc.id, tc.name, "rollback " + id, "[ERROR] Snapshot not found: " + id, -1);
            }
            try {
                JSONObject wArgs = new JSONObject()
                        .put("path", snap.targetPath)
                        .put("content", orig)
                        .put("backup", false);
                return handleWriteFile(sessionId, tc, wArgs, executor, defaultTimeoutSec, cancelFlag);
            } catch (Throwable t) {
                return ChatMessage.tool(sessionId, tc.id, tc.name, "rollback " + id, "[ERROR] " + t.getMessage(), -1);
            }
        }
        return ChatMessage.tool(sessionId, tc.id, tc.name, action, "[ERROR] Unknown rollback action: " + action, -1);
    }

    private ChatMessage handleReadSkill(long sessionId, ToolCall tc, JSONObject args) {
        if (skillStore == null) {
            return ChatMessage.tool(sessionId, tc.id, tc.name, "read_skill", "[ERROR] 技能库未初始化", -1);
        }
        String id = args.optString("id", "").trim();
        SkillCard card = skillStore.findById(id);
        if (card == null) {
            return ChatMessage.tool(sessionId, tc.id, tc.name, "read_skill " + id, "[ERROR] 未找到技能: " + id, -1);
        }
        StringBuilder sb = new StringBuilder();
        sb.append("# ").append(card.title).append(" (").append(card.id).append(")\n");
        sb.append(card.markdownContent);
        File sh = skillStore.getScriptFile(card.id);
        if (sh.isFile()) {
            sb.append("\n\n[Associated Script] ").append(sh.getAbsolutePath());
        }
        return ChatMessage.tool(sessionId, tc.id, tc.name, "read_skill " + id, sb.toString(), 0);
    }

    private ChatMessage handleSaveSkill(long sessionId, ToolCall tc, JSONObject args) {
        if (skillStore == null) {
            return ChatMessage.tool(sessionId, tc.id, tc.name, "save_skill", "[ERROR] 技能库未初始化", -1);
        }
        String id = args.optString("id", "");
        String title = args.optString("title", id);
        String desc = args.optString("description", "");
        String content = args.optString("content", "");
        String scriptSh = args.optString("script_sh", "");
        if (id.trim().isEmpty() || content.trim().isEmpty()) {
            return ChatMessage.tool(sessionId, tc.id, tc.name, "save_skill", "[ERROR] id 与 content 不能为空", -1);
        }
        try {
            SkillCard saved = skillStore.saveCustomSkill(id, title, desc, content, scriptSh);
            return ChatMessage.tool(sessionId, tc.id, tc.name, "save_skill " + saved.id,
                    "Saved SKILL.md [" + saved.id + "] (" + saved.title + ")", 0);
        } catch (Throwable t) {
            return ChatMessage.tool(sessionId, tc.id, tc.name, "save_skill " + id,
                    "[ERROR] 保存技能失败: " + t.getMessage(), -1);
        }
    }

    // Pure Java Base64 encoder so unit tests on desktop JVM never hit android.util.Base64 stubs
    private static String encodeBase64(byte[] data) {
        final char[] table = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".toCharArray();
        StringBuilder out = new StringBuilder((data.length + 2) / 3 * 4);
        for (int i = 0; i < data.length; i += 3) {
            int b = (data[i] & 0xFF) << 16;
            if (i + 1 < data.length) b |= (data[i + 1] & 0xFF) << 8;
            if (i + 2 < data.length) b |= (data[i + 2] & 0xFF);
            out.append(table[(b >> 18) & 0x3F]);
            out.append(table[(b >> 12) & 0x3F]);
            out.append(i + 1 < data.length ? table[(b >> 6) & 0x3F] : '=');
            out.append(i + 2 < data.length ? table[b & 0x3F] : '=');
        }
        return out.toString();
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
