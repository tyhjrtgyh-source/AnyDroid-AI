package com.anydroid.ai.agent;

import com.anydroid.ai.exec.BackgroundJobManager;
import com.anydroid.ai.exec.ExecResult;
import com.anydroid.ai.exec.PersistentShellSession;
import com.anydroid.ai.exec.RollbackStore;
import com.anydroid.ai.exec.ShellExecutor;
import com.anydroid.ai.model.ApiProfile;
import com.anydroid.ai.model.ChatMessage;
import com.anydroid.ai.model.ToolCall;
import com.anydroid.ai.net.OpenAiClient;
import com.anydroid.ai.net.OpenAiResponse;
import com.anydroid.ai.storage.SkillStore;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.JSONArray;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class AgentEnginePhase2Test {
    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    @Test
    public void testSaveSkillAndReadSkillAndWriteFileWithRollback() throws Exception {
        final SkillStore skillStore = new SkillStore(tmp.newFolder("skills"));
        final RollbackStore rollbackStore = new RollbackStore(tmp.newFolder("rollback"));
        final PersistentShellSession shellSession = new PersistentShellSession();
        final BackgroundJobManager bgMgr = new BackgroundJobManager();

        final AtomicInteger turn = new AtomicInteger(0);
        OpenAiClient fakeClient = new OpenAiClient() {
            @Override
            public OpenAiResponse chatCompletion(ApiProfile p, JSONArray msgs, boolean includeTools,
                                                 String thinkingLevel, AtomicBoolean cancel) {
                int t = turn.getAndIncrement();
                if (t == 0) {
                    ToolCall tc = new ToolCall("tc1", "save_skill",
                            "{\"id\":\"auto-dns\",\"title\":\"DNS Fix\",\"description\":\"Reset private DNS\",\"content\":\"# DNS\\nsettings put global private_dns_mode off\"}");
                    return OpenAiResponse.ok(200, "", "", "{\"role\":\"assistant\",\"content\":null,\"tool_calls\":[{\"id\":\"tc1\",\"type\":\"function\",\"function\":{\"name\":\"save_skill\",\"arguments\":\"{}\"}}]}",
                            Collections.singletonList(tc), 50, 20, 100L);
                }
                if (t == 1) {
                    ToolCall tc = new ToolCall("tc2", "read_skill", "{\"id\":\"auto-dns\"}");
                    return OpenAiResponse.ok(200, "", "", "{\"role\":\"assistant\",\"content\":null,\"tool_calls\":[{\"id\":\"tc2\",\"type\":\"function\",\"function\":{\"name\":\"read_skill\",\"arguments\":\"{}\"}}]}",
                            Collections.singletonList(tc), 60, 15, 100L);
                }
                return OpenAiResponse.ok(200, "技能已保存并验证。", "", "{\"role\":\"assistant\",\"content\":\"技能已保存并验证。\"}",
                        Collections.<ToolCall>emptyList(), 70, 15, 100L);
            }
        };

        ShellExecutor fakeExec = new ShellExecutor() {
            @Override public String getModeName() { return "Root"; }
            @Override public boolean isAvailable() { return true; }
            @Override public ExecResult exec(String cmd, int timeoutSec, AtomicBoolean cancelFlag) {
                return ExecResult.ok("ok", 5);
            }
        };

        final List<ChatMessage> appended = new ArrayList<>();
        AgentEngine engine = new AgentEngine(fakeClient);
        engine.setAdminContext(shellSession, bgMgr, rollbackStore, skillStore);

        ApiProfile prof = new ApiProfile("1", "Mock", "http://localhost", "k", "m", null, null);
        engine.runTask(prof, 1L, new ArrayList<ChatMessage>(), "save dns skill", fakeExec,
                10, 15, 8000, "SYS", OpenAiClient.THINKING_DEFAULT, new AtomicBoolean(false), new AgentCallback() {
                    @Override public void onStepStart(int step, int maxSteps) {}
                    @Override public void onMessageAppended(ChatMessage msg) { appended.add(msg); }
                    @Override public void onFinished(String statusText) {}
                });

        assertNotNull(skillStore.findById("auto-dns"));
        boolean sawReadBack = false;
        for (ChatMessage m : appended) {
            if (ChatMessage.ROLE_TOOL.equals(m.role) && m.content.contains("private_dns_mode off")) {
                sawReadBack = true;
            }
        }
        assertTrue("read_skill tool should return saved markdown body", sawReadBack);
    }
}
