package com.anydroid.ai.agent;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import com.anydroid.ai.MainActivity;
import com.anydroid.ai.R;
import com.anydroid.ai.exec.CommandGuard;
import com.anydroid.ai.exec.ExecResult;
import com.anydroid.ai.exec.ExecutorManager;
import com.anydroid.ai.exec.OutputTruncator;
import com.anydroid.ai.exec.PersistentShellSession;
import com.anydroid.ai.exec.SandboxPolicy;
import com.anydroid.ai.exec.ShellExecutor;
import com.anydroid.ai.exec.ToolboxManager;
import com.anydroid.ai.model.ApiProfile;
import com.anydroid.ai.model.ChatMessage;
import com.anydroid.ai.net.OpenAiClient;
import com.anydroid.ai.storage.ChatDbHelper;
import com.anydroid.ai.storage.ProfileStore;
import com.anydroid.ai.storage.SkillStore;
import com.anydroid.ai.ui.FloatingStopBar;
import java.io.File;
import java.security.SecureRandom;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

public class AgentService extends Service {
    public static final String ACTION_RUN = "com.anydroid.ai.action.RUN";
    public static final String ACTION_DIRECT_SHELL = "com.anydroid.ai.action.DIRECT_SHELL";
    public static final String ACTION_STOP = "com.anydroid.ai.action.STOP";
    public static final String EXTRA_SESSION_ID = "session_id";
    public static final String EXTRA_PROMPT = "prompt";

    private static final String CHANNEL_ID = "anydroid_agent";
    private static final int NOTIF_ID = 1001;

    public interface UiListener {
        void onRunningChanged(boolean running, int step, int maxSteps);
        void onMessageAdded(long sessionId, ChatMessage msg);
        void onStreamUpdate(long sessionId, String reasoningSoFar, String contentSoFar);
        void onToolRunning(long sessionId, String command);
        void onApprovalRequested(int requestId, String command, String riskReason, int sandboxLevel);
        void onTaskFinished(long sessionId, String statusText);
    }

    private static final class PendingApproval {
        final CountDownLatch latch = new CountDownLatch(1);
        volatile boolean approved = false;
    }

    private static volatile UiListener uiListener;
    private static volatile boolean running = false;
    private static volatile int currentStep = 0;
    private static volatile int currentMaxSteps = 0;
    private static final PersistentShellSession SHARED_SHELL_SESSION = new PersistentShellSession();
    private static final AtomicInteger APPROVAL_SEQ = new AtomicInteger(1);
    private static final Map<Integer, PendingApproval> PENDING_APPROVALS = new ConcurrentHashMap<>();

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final AtomicBoolean cancelFlag = new AtomicBoolean(false);
    private final OpenAiClient openAiClient = new OpenAiClient();
    private final ExecutorManager executorManager = new ExecutorManager();
    private FloatingStopBar floatingBar;
    private ClipBroadcastReceiver clipReceiver;
    private Thread workerThread;

    public static void setUiListener(UiListener listener) { uiListener = listener; }
    public static boolean isRunning() { return running; }
    public static int getCurrentStep() { return currentStep; }
    public static int getCurrentMaxSteps() { return currentMaxSteps; }
    public static PersistentShellSession getSharedShellSession() { return SHARED_SHELL_SESSION; }

    public static void resolveApproval(int requestId, boolean approved) {
        PendingApproval pa = PENDING_APPROVALS.remove(requestId);
        if (pa != null) {
            pa.approved = approved;
            pa.latch.countDown();
        }
    }

    public static void startTask(Context context, long sessionId, String prompt) {
        Intent i = new Intent(context, AgentService.class);
        i.setAction(ACTION_RUN);
        i.putExtra(EXTRA_SESSION_ID, sessionId);
        i.putExtra(EXTRA_PROMPT, prompt);
        startCompat(context, i);
    }

    public static void runDirectShell(Context context, long sessionId, String rawCommand) {
        Intent i = new Intent(context, AgentService.class);
        i.setAction(ACTION_DIRECT_SHELL);
        i.putExtra(EXTRA_SESSION_ID, sessionId);
        i.putExtra(EXTRA_PROMPT, rawCommand);
        startCompat(context, i);
    }

    public static void stopTask(Context context) {
        Intent i = new Intent(context, AgentService.class);
        i.setAction(ACTION_STOP);
        context.startService(i);
    }

    private static void startCompat(Context context, Intent i) {
        if (Build.VERSION.SDK_INT >= 26) {
            context.startForegroundService(i);
        } else {
            context.startService(i);
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        floatingBar = new FloatingStopBar(this);
        SHARED_SHELL_SESSION.setExtraPathPrefix(ToolboxManager.buildExtraPathPrefix(this));
        ensureNotificationChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) return START_NOT_STICKY;
        String action = intent.getAction();
        if (ACTION_STOP.equals(action)) {
            triggerStop();
            return START_NOT_STICKY;
        }
        if (ACTION_RUN.equals(action) || ACTION_DIRECT_SHELL.equals(action)) {
            if (running) return START_NOT_STICKY;
            final long sessionId = intent.getLongExtra(EXTRA_SESSION_ID, -1L);
            final String prompt = intent.getStringExtra(EXTRA_PROMPT);
            if (sessionId <= 0 || prompt == null || prompt.trim().isEmpty()) {
                stopSelf();
                return START_NOT_STICKY;
            }
            if (ACTION_DIRECT_SHELL.equals(action)) {
                beginDirectShell(sessionId, prompt.trim());
            } else {
                beginTask(sessionId, prompt.trim());
            }
        }
        return START_NOT_STICKY;
    }

    private void triggerStop() {
        cancelFlag.set(true);
        for (Integer id : PENDING_APPROVALS.keySet()) {
            resolveApproval(id, false);
        }
        openAiClient.abortCurrentRequest();
        if (workerThread != null) {
            workerThread.interrupt();
        }
    }

    private void beginDirectShell(final long sessionId, final String rawCmd) {
        final ProfileStore store = new ProfileStore(this);
        final ChatDbHelper db = ChatDbHelper.getInstance(this);
        final String execModePref = store.getExecMode();
        final int timeoutSec = store.getDefaultTimeoutSec();
        final int maxOutput = store.getMaxOutputChars();

        cancelFlag.set(false);
        running = true;
        currentStep = 1;
        currentMaxSteps = 1;
        notifyRunning(true, 1, 1);
        startFg("$ " + rawCmd);

        workerThread = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    ChatMessage u = ChatMessage.user(sessionId, "!" + rawCmd);
                    db.insertMessage(u);
                    postMessage(sessionId, u);

                    String blockReason = CommandGuard.check(rawCmd);
                    ChatMessage toolMsg;
                    if (blockReason != null) {
                        ExecResult blocked = ExecResult.blocked(blockReason);
                        db.recordAudit(SandboxPolicy.LEVEL_UNRESTRICTED, "DIRECT_BLOCKED", rawCmd, -2, 0L);
                        toolMsg = ChatMessage.tool(sessionId, "direct", "direct_shell", rawCmd, blocked.output, blocked.exitCode);
                    } else {
                        ShellExecutor ex = executorManager.detectActiveExecutor(execModePref);
                        if (ex == null) {
                            toolMsg = ChatMessage.tool(sessionId, "direct", "direct_shell", rawCmd,
                                    "[ERROR] No Root / Shizuku / A11y privilege available", -1);
                        } else {
                            postToolRunning(sessionId, rawCmd);
                            ExecResult r = SHARED_SHELL_SESSION.exec(ex, rawCmd, timeoutSec, cancelFlag);
                            db.recordAudit(SandboxPolicy.LEVEL_UNRESTRICTED, "DIRECT", rawCmd, r.exitCode, r.durationMs);
                            String out = OutputTruncator.truncate(r.output, maxOutput);
                            toolMsg = ChatMessage.tool(sessionId, "direct", "direct_shell", rawCmd,
                                    "exit_code=" + r.exitCode + " (" + r.durationMs + "ms, cwd="
                                            + SHARED_SHELL_SESSION.getCurrentDir() + ")\n" + out, r.exitCode);
                        }
                    }
                    db.insertMessage(toolMsg);
                    postMessage(sessionId, toolMsg);
                } catch (Throwable t) {
                    ChatMessage err = ChatMessage.assistantText(sessionId, "Direct shell error: " + t.getMessage());
                    db.insertMessage(err);
                    postMessage(sessionId, err);
                } finally {
                    running = false;
                    mainHandler.post(new Runnable() {
                        @Override public void run() {
                            notifyRunning(false, 0, 1);
                            UiListener l = uiListener;
                            if (l != null) {
                                l.onToolRunning(sessionId, null);
                                l.onTaskFinished(sessionId, "");
                            }
                        }
                    });
                    stopForeground(true);
                    stopSelf();
                }
            }
        }, "ad-direct-shell");
        workerThread.start();
    }

    private void beginTask(final long sessionId, final String prompt) {
        final ProfileStore store = new ProfileStore(this);
        final ChatDbHelper db = ChatDbHelper.getInstance(this);
        final ApiProfile profile = store.getActiveProfile();
        final int maxSteps = store.getMaxSteps();
        final int defaultTimeout = store.getDefaultTimeoutSec();
        final int maxOutputChars = store.getMaxOutputChars();
        final String execModePref = store.getExecMode();
        final String customPrompt = store.getSystemPrompt();
        final String thinkingLevel = store.getThinkingLevel();
        final int sandboxLevel = store.getSandboxLevel();
        final boolean showFloat = store.isFloatingBarEnabled();

        cancelFlag.set(false);
        running = true;
        currentStep = 1;
        currentMaxSteps = maxSteps;
        notifyRunning(true, 1, maxSteps);

        startFg(getString(R.string.notif_running_init));
        if (showFloat) {
            mainHandler.post(new Runnable() {
                @Override public void run() {
                    floatingBar.show(new Runnable() {
                        @Override public void run() { triggerStop(); }
                    });
                }
            });
        }

        final String clipNonce = generateNonce();
        registerClipReceiver(clipNonce);

        workerThread = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    List<ChatMessage> history = db.getMessages(sessionId);
                    if (history.isEmpty()) {
                        db.updateSessionTitle(sessionId, prompt);
                    }
                    ShellExecutor executor = executorManager.detectActiveExecutor(execModePref);
                    String modeName = executor != null ? executor.getModeName() : null;

                    if (executor != null && sandboxLevel == SandboxPolicy.LEVEL_SANDBOX) {
                        executor.exec("mkdir -p " + SandboxPolicy.SANDBOX_DIR, 4, cancelFlag);
                    }

                    SkillStore skillStore = new SkillStore(new File(getFilesDir(), "skills"));
                    String toolboxSummary = (executor != null && !"A11y".equals(modeName))
                            ? ToolboxManager.probeAvailableSummary(AgentService.this, executor) : "";
                    String skillsPrompt = skillStore.buildEnabledFullPrompt();

                    String sysPrompt = PromptDefaults.buildSystemPrompt(
                            customPrompt, modeName, getPackageName(), clipNonce,
                            Build.VERSION.SDK_INT, toolboxSummary, skillsPrompt);

                    AgentEngine engine = new AgentEngine(openAiClient);
                    engine.setShellSession(SHARED_SHELL_SESSION);
                    engine.setSandboxLevel(sandboxLevel);
                    engine.setApprovalHandler(new AgentEngine.ApprovalHandler() {
                        @Override
                        public boolean requestApproval(final String command, final String riskReason, final int level) {
                            final UiListener l = uiListener;
                            if (l == null) {
                                return false; // Background safety: deny unapproved high-risk action when UI absent
                            }
                            final int reqId = APPROVAL_SEQ.getAndIncrement();
                            PendingApproval pa = new PendingApproval();
                            PENDING_APPROVALS.put(reqId, pa);
                            mainHandler.post(new Runnable() {
                                @Override public void run() {
                                    UiListener cur = uiListener;
                                    if (cur != null) cur.onApprovalRequested(reqId, command, riskReason, level);
                                    else resolveApproval(reqId, false);
                                }
                            });
                            try {
                                pa.latch.await(60, TimeUnit.SECONDS);
                            } catch (InterruptedException ignored) {
                            } finally {
                                PENDING_APPROVALS.remove(reqId);
                            }
                            return pa.approved;
                        }
                    });

                    final long[] lastStreamPostMs = new long[]{0L};
                    engine.setLiveListener(new AgentEngine.LiveListener() {
                        @Override
                        public void onStreamUpdate(final String reasoningSoFar, final String contentSoFar) {
                            long now = System.currentTimeMillis();
                            if (now - lastStreamPostMs[0] < 80L) return;
                            lastStreamPostMs[0] = now;
                            mainHandler.post(new Runnable() {
                                @Override public void run() {
                                    UiListener l = uiListener;
                                    if (l != null) l.onStreamUpdate(sessionId, reasoningSoFar, contentSoFar);
                                }
                            });
                        }

                        @Override
                        public void onStreamClear() {
                            mainHandler.post(new Runnable() {
                                @Override public void run() {
                                    UiListener l = uiListener;
                                    if (l != null) l.onStreamUpdate(sessionId, null, null);
                                }
                            });
                        }

                        @Override
                        public void onToolRunning(final String command) {
                            postToolRunning(sessionId, command);
                        }

                        @Override
                        public void onUsageLogged(int promptTokens, int completionTokens, long durationMs) {
                            if (profile != null) {
                                db.recordUsage(profile.id, profile.name, profile.model, promptTokens, completionTokens, durationMs);
                            }
                        }

                        @Override
                        public void onAuditLogged(int level, String decision, String command, int exitCode, long durationMs) {
                            db.recordAudit(level, decision, command, exitCode, durationMs);
                        }
                    });

                    engine.runTask(profile, sessionId, history, prompt, executor,
                            maxSteps, defaultTimeout, maxOutputChars, sysPrompt, thinkingLevel, cancelFlag,
                            new AgentCallback() {
                                @Override
                                public void onStepStart(final int step, final int max) {
                                    currentStep = step;
                                    currentMaxSteps = max;
                                    String label = max > 0
                                            ? getString(R.string.notif_running_step, step, max)
                                            : getString(R.string.notif_running_step_unlimited, step);
                                    updateNotif(label);
                                    mainHandler.post(new Runnable() {
                                        @Override public void run() {
                                            floatingBar.updateStep(step, max);
                                            notifyRunning(true, step, max);
                                        }
                                    });
                                }

                                @Override
                                public void onMessageAppended(final ChatMessage msg) {
                                    db.insertMessage(msg);
                                    postToolRunning(sessionId, null);
                                    postMessage(sessionId, msg);
                                }

                                @Override
                                public void onFinished(final String statusText) {
                                    mainHandler.post(new Runnable() {
                                        @Override public void run() {
                                            UiListener l = uiListener;
                                            if (l != null) {
                                                l.onStreamUpdate(sessionId, null, null);
                                                l.onToolRunning(sessionId, null);
                                                l.onTaskFinished(sessionId, statusText);
                                            }
                                        }
                                    });
                                }
                            });
                } catch (Throwable t) {
                    final String errText = "Error: " + t.getMessage();
                    final ChatMessage errMsg = ChatMessage.assistantText(sessionId, errText);
                    db.insertMessage(errMsg);
                    postMessage(sessionId, errMsg);
                    mainHandler.post(new Runnable() {
                        @Override public void run() {
                            UiListener l = uiListener;
                            if (l != null) l.onTaskFinished(sessionId, errText);
                        }
                    });
                } finally {
                    unregisterClipReceiver();
                    running = false;
                    mainHandler.post(new Runnable() {
                        @Override public void run() {
                            floatingBar.hide();
                            notifyRunning(false, 0, maxSteps);
                        }
                    });
                    stopForeground(true);
                    stopSelf();
                }
            }
        }, "ad-agent-worker");
        workerThread.start();
    }

    private void postMessage(final long sessionId, final ChatMessage msg) {
        mainHandler.post(new Runnable() {
            @Override public void run() {
                UiListener l = uiListener;
                if (l != null) l.onMessageAdded(sessionId, msg);
            }
        });
    }

    private void postToolRunning(final long sessionId, final String command) {
        mainHandler.post(new Runnable() {
            @Override public void run() {
                UiListener l = uiListener;
                if (l != null) l.onToolRunning(sessionId, command);
            }
        });
    }

    private void registerClipReceiver(String nonce) {
        try {
            clipReceiver = new ClipBroadcastReceiver(nonce);
            IntentFilter filter = new IntentFilter(getPackageName() + ".CLIP");
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(clipReceiver, filter, Context.RECEIVER_EXPORTED);
            } else {
                registerReceiver(clipReceiver, filter);
            }
        } catch (Throwable ignored) {}
    }

    private void unregisterClipReceiver() {
        if (clipReceiver != null) {
            try { unregisterReceiver(clipReceiver); } catch (Throwable ignored) {}
            clipReceiver = null;
        }
    }

    private void notifyRunning(boolean isRun, int step, int max) {
        UiListener l = uiListener;
        if (l != null) l.onRunningChanged(isRun, step, max);
    }

    private void ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) {
                NotificationChannel ch = new NotificationChannel(
                        CHANNEL_ID, getString(R.string.notif_channel_name), NotificationManager.IMPORTANCE_LOW);
                nm.createNotificationChannel(ch);
            }
        }
    }

    private Notification buildNotification(String text) {
        int piFlags = Build.VERSION.SDK_INT >= 23
                ? PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
                : PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent openPi = PendingIntent.getActivity(
                this, 0, new Intent(this, MainActivity.class), piFlags);
        Intent stopIntent = new Intent(this, AgentService.class);
        stopIntent.setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(this, 1, stopIntent, piFlags);

        Notification.Builder b = (Build.VERSION.SDK_INT >= 26)
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        b.setContentTitle(getString(R.string.app_name))
                .setContentText(text)
                .setSmallIcon(android.R.drawable.stat_notify_sync)
                .setOngoing(true)
                .setContentIntent(openPi)
                .addAction(android.R.drawable.ic_media_pause, getString(R.string.btn_stop), stopPi);
        return b.build();
    }

    private void startFg(String text) {
        Notification n = buildNotification(text);
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIF_ID, n);
        }
    }

    private void updateNotif(String text) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) nm.notify(NOTIF_ID, buildNotification(text));
    }

    private static String generateNonce() {
        byte[] bytes = new byte[8];
        new SecureRandom().nextBytes(bytes);
        StringBuilder sb = new StringBuilder();
        for (byte b : bytes) sb.append(String.format("%02x", b));
        return sb.toString();
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override
    public void onDestroy() {
        triggerStop();
        unregisterClipReceiver();
        if (floatingBar != null) floatingBar.hide();
        super.onDestroy();
    }
}
