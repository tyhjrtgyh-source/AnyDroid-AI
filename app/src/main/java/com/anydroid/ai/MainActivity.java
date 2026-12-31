package com.anydroid.ai;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import com.anydroid.ai.agent.AgentEngine;
import com.anydroid.ai.agent.AgentService;
import com.anydroid.ai.exec.ExecutorManager;
import com.anydroid.ai.exec.PlatformBridge;
import com.anydroid.ai.exec.ShellExecutor;
import com.anydroid.ai.model.ApiProfile;
import com.anydroid.ai.model.ApiProvider;
import com.anydroid.ai.model.ChatMessage;
import com.anydroid.ai.model.ChatSession;
import com.anydroid.ai.model.QuickChip;
import com.anydroid.ai.model.SkillCard;
import com.anydroid.ai.net.OpenAiClient;
import com.anydroid.ai.storage.ChatDbHelper;
import com.anydroid.ai.storage.ChipStore;
import com.anydroid.ai.storage.ProfileStore;
import com.anydroid.ai.storage.SkillStore;
import com.anydroid.ai.ui.LocaleHelper;
import com.anydroid.ai.ui.MessageAdapter;
import com.anydroid.ai.ui.ThemePalette;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity implements AgentService.UiListener {
    private static final int REQ_SHIZUKU = 2001;
    private static final int REQ_IMPORT_SKILL_FILE = 2003;

    private ProfileStore profileStore;
    private ChatDbHelper dbHelper;
    private SkillStore skillStore;
    private ChipStore chipStore;
    private final ExecutorManager executorManager = new ExecutorManager();

    private View rootMain;
    private View topBar;
    private View bottomBar;
    private View divTop;
    private View divBottom;
    private TextView btnSessions;
    private TextView btnProfile;
    private TextView btnPrivStatus;
    private TextView btnSettings;
    private TextView btnMore;
    private TextView tvRunBanner;
    private ListView listMessages;
    private EditText etInput;
    private TextView btnSend;
    private MessageAdapter adapter;

    private long currentSessionId = -1L;
    private volatile String detectedPrivName = null;
    private volatile boolean privilegeProbed = false;
    private String appliedLang = "";
    private ThemePalette palette = ThemePalette.DARK;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleHelper.wrap(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        profileStore = new ProfileStore(this);
        dbHelper = ChatDbHelper.getInstance(this);
        skillStore = new SkillStore(new File(getFilesDir(), "skills"));
        chipStore = new ChipStore(this);
        appliedLang = profileStore.getAppLanguage();

        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 2002);
        }

        rootMain = findViewById(R.id.rootMain);
        topBar = findViewById(R.id.topBar);
        bottomBar = findViewById(R.id.bottomBar);
        divTop = findViewById(R.id.divTop);
        divBottom = findViewById(R.id.divBottom);
        btnSessions = (TextView) findViewById(R.id.btnSessions);
        btnProfile = (TextView) findViewById(R.id.btnProfile);
        btnPrivStatus = (TextView) findViewById(R.id.btnPrivStatus);
        btnSettings = (TextView) findViewById(R.id.btnSettings);
        btnMore = (TextView) findViewById(R.id.btnMore);
        tvRunBanner = (TextView) findViewById(R.id.tvRunBanner);
        listMessages = (ListView) findViewById(R.id.listMessages);
        etInput = (EditText) findViewById(R.id.etInput);
        btnSend = (TextView) findViewById(R.id.btnSend);

        adapter = new MessageAdapter(this);
        listMessages.setAdapter(adapter);

        btnSessions.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showSessionsDialog(); }
        });
        btnProfile.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showProviderModelPicker(); }
        });
        btnPrivStatus.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showPrivilegeDialog(); }
        });
        btnSettings.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, SettingsActivity.class));
            }
        });
        btnMore.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showQuickMenuDialog(); }
        });
        btnSend.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { onSendOrStopClick(); }
        });

        applyThemeAndTypography();
        loadOrCreateSession();
        handleIncomingShareIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleIncomingShareIntent(intent);
    }

    private void handleIncomingShareIntent(Intent intent) {
        if (intent == null) return;
        if (Intent.ACTION_SEND.equals(intent.getAction()) && "text/plain".equals(intent.getType())) {
            String shared = intent.getStringExtra(Intent.EXTRA_TEXT);
            if (shared != null && !shared.trim().isEmpty()) {
                etInput.setText(shared.trim());
                etInput.setSelection(etInput.getText().length());
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!appliedLang.equals(profileStore.getAppLanguage())) {
            recreate();
            return;
        }
        AgentService.setUiListener(this);
        PlatformBridge.registerShizukuPermissionListener(new Runnable() {
            @Override
            public void run() {
                runOnUiThread(new Runnable() {
                    @Override public void run() { refreshPrivilegeAsync(true); }
                });
            }
        });
        applyThemeAndTypography();
        refreshActiveProfileLabel();
        if (!privilegeProbed) {
            refreshPrivilegeAsync(false);
        } else {
            renderPrivilegeBadge();
        }
        reloadCurrentSessionMessages();
        onRunningChanged(AgentService.isRunning(), AgentService.getCurrentStep(), AgentService.getCurrentMaxSteps());
    }

    @Override
    protected void onPause() {
        super.onPause();
        AgentService.setUiListener(null);
        PlatformBridge.unregisterShizukuPermissionListener();
    }

    private void applyThemeAndTypography() {
        palette = ThemePalette.of(profileStore.getThemeMode());
        float bodySp = ThemePalette.bodySp(profileStore.getFontScale());

        rootMain.setBackgroundColor(palette.bgMain);
        topBar.setBackgroundColor(palette.bgBar);
        bottomBar.setBackgroundColor(palette.bgBar);
        divTop.setBackgroundColor(palette.divider);
        divBottom.setBackgroundColor(palette.divider);

        btnSessions.setBackground(ThemePalette.rounded(this, palette.bgPill, palette.border, 10f));
        btnSessions.setTextColor(palette.textPrimary);
        btnProfile.setBackground(ThemePalette.rounded(this, palette.bgPill, palette.border, 10f));
        btnProfile.setTextColor(palette.textPrimary);
        btnPrivStatus.setBackground(ThemePalette.rounded(this, palette.bgPill, palette.border, 10f));
        btnSettings.setBackground(ThemePalette.rounded(this, palette.bgPill, palette.border, 10f));
        btnSettings.setTextColor(palette.textPrimary);
        btnMore.setBackground(ThemePalette.rounded(this, palette.bgPill, palette.border, 12f));
        btnMore.setTextColor(palette.textPrimary);

        etInput.setBackground(ThemePalette.rounded(this, palette.bgInput, palette.border, 14f));
        etInput.setTextColor(palette.textPrimary);
        etInput.setHintTextColor(palette.textMuted);
        etInput.setTextSize(bodySp);

        adapter.applyTheme(palette, bodySp);
        renderPrivilegeBadge();
        updateSendButtonStyle(AgentService.isRunning());
    }

    private void updateSendButtonStyle(boolean running) {
        if (running) {
            btnSend.setText(R.string.btn_stop);
            btnSend.setBackground(ThemePalette.rounded(this, palette.bgStopBtn, 0, 14f));
        } else {
            btnSend.setText(R.string.btn_send);
            btnSend.setBackground(ThemePalette.rounded(this, palette.bgBubbleUser, 0, 14f));
        }
    }

    /**
     * Single calm "+" drawer keeping the main chat view 100% uncluttered.
     */
    private void showQuickMenuDialog() {
        int msgCount = currentSessionId > 0 ? dbHelper.getSessionMessageCount(currentSessionId) : 0;
        int totalTok = currentSessionId > 0 ? dbHelper.getSessionTokenTotal(currentSessionId) : 0;
        String cwd = AgentService.getSharedShellSession().getCurrentDir();

        String[] items = new String[]{
                getString(R.string.thinking_prefix) + " " + thinkingLabel(profileStore.getThinkingLevel()),
                "⚡ 快捷指令 & !免Token命令",
                getString(R.string.skills_badge_fmt, skillStore.countEnabled()) + " (SKILL.md)",
                getString(R.string.strip_ctx_fmt, Math.min(msgCount, AgentEngine.CONTEXT_MAX_MESSAGES),
                        AgentEngine.CONTEXT_MAX_MESSAGES, MessageAdapter.formatTokenCount(totalTok)),
                "重置终端目录 (当前: " + cwd + ")"
        };
        new AlertDialog.Builder(this)
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (which == 0) showThinkingPicker();
                        else if (which == 1) showQuickChipsDialog();
                        else if (which == 2) showSkillsDialog();
                        else if (which == 3) {
                            Toast.makeText(MainActivity.this, items[3], Toast.LENGTH_SHORT).show();
                        } else if (which == 4) {
                            AgentService.getSharedShellSession().reset();
                            Toast.makeText(MainActivity.this, "CWD reset to /", Toast.LENGTH_SHORT).show();
                        }
                    }
                })
                .show();
    }

    private void showQuickChipsDialog() {
        final List<QuickChip> chips = chipStore.listAll();
        String[] labels = new String[chips.size() + 1];
        for (int i = 0; i < chips.size(); i++) {
            QuickChip c = chips.get(i);
            labels[i] = c.label + "   →   " + (c.prompt.length() > 28 ? c.prompt.substring(0, 28) + "…" : c.prompt);
        }
        labels[chips.size()] = "+ 新增快捷指令";

        new AlertDialog.Builder(this)
                .setTitle("快捷指令（点选填入输入框）")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (which == chips.size()) {
                            showAddChipDialog();
                            return;
                        }
                        final QuickChip chosen = chips.get(which);
                        new AlertDialog.Builder(MainActivity.this)
                                .setTitle(chosen.label)
                                .setItems(new String[]{"填入输入框", "立即发送 / 执行", "删除此指令"}, new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface d, int w) {
                                        if (w == 0) {
                                            etInput.setText(chosen.prompt);
                                            etInput.setSelection(etInput.getText().length());
                                        } else if (w == 1) {
                                            dispatchPromptText(chosen.prompt);
                                        } else {
                                            chipStore.deleteChip(chosen.id);
                                        }
                                    }
                                })
                                .show();
                    }
                })
                .show();
    }

    private void showAddChipDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        float d = getResources().getDisplayMetrics().density;
        int pad = (int) (14 * d);
        box.setPadding(pad, pad, pad, pad);

        final EditText etLabel = new EditText(this);
        etLabel.setHint("名称（如：!查电量 / 电池体检）");
        etLabel.setSingleLine(true);
        box.addView(etLabel);

        final EditText etPrompt = new EditText(this);
        etPrompt.setHint("指令内容（以 ! 开头直接本地免Token执行）");
        etPrompt.setMinLines(2);
        box.addView(etPrompt);

        new AlertDialog.Builder(this)
                .setTitle("+ 新增快捷指令")
                .setView(box)
                .setPositiveButton(R.string.btn_save, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String l = etLabel.getText().toString().trim();
                        String p = etPrompt.getText().toString().trim();
                        if (!l.isEmpty() && !p.isEmpty()) {
                            chipStore.addChip(l, p);
                            Toast.makeText(MainActivity.this, R.string.toast_saved, Toast.LENGTH_SHORT).show();
                        }
                    }
                })
                .setNegativeButton(R.string.btn_cancel, null)
                .show();
    }

    private void loadOrCreateSession() {
        List<ChatSession> sessions = dbHelper.listSessions();
        if (sessions.isEmpty()) {
            ChatSession s = dbHelper.createSession(getString(R.string.new_session_title));
            currentSessionId = s.id;
        } else {
            currentSessionId = sessions.get(0).id;
        }
        reloadCurrentSessionMessages();
    }

    private void reloadCurrentSessionMessages() {
        if (currentSessionId <= 0) return;
        adapter.setMessages(dbHelper.getMessages(currentSessionId));
        scrollToBottom();
    }

    private void scrollToBottom() {
        if (adapter.getCount() > 0) {
            listMessages.post(new Runnable() {
                @Override public void run() {
                    listMessages.setSelection(adapter.getCount() - 1);
                }
            });
        }
    }

    private void refreshActiveProfileLabel() {
        ApiProfile p = profileStore.getActiveProfile();
        if (p == null) {
            btnProfile.setText(R.string.status_unconfigured);
        } else {
            String modelShort = p.model != null ? p.model : "";
            int slash = modelShort.lastIndexOf('/');
            if (slash >= 0 && slash + 1 < modelShort.length()) {
                modelShort = modelShort.substring(slash + 1);
            }
            String suffix = (p.apiKey == null || p.apiKey.trim().isEmpty())
                    ? getString(R.string.status_missing_key) : "";
            btnProfile.setText(p.name + " · " + modelShort + suffix + " ▼");
        }
    }

    private String thinkingLabel(String level) {
        if (OpenAiClient.THINKING_OFF.equals(level)) return getString(R.string.thinking_off);
        if (OpenAiClient.THINKING_LOW.equals(level)) return getString(R.string.thinking_low);
        if (OpenAiClient.THINKING_MEDIUM.equals(level)) return getString(R.string.thinking_medium);
        if (OpenAiClient.THINKING_HIGH.equals(level)) return getString(R.string.thinking_high);
        return getString(R.string.thinking_default);
    }

    private void showThinkingPicker() {
        final String[] codes = new String[]{
                OpenAiClient.THINKING_DEFAULT, OpenAiClient.THINKING_OFF,
                OpenAiClient.THINKING_LOW, OpenAiClient.THINKING_MEDIUM, OpenAiClient.THINKING_HIGH
        };
        String[] labels = new String[]{
                getString(R.string.thinking_default), getString(R.string.thinking_off),
                getString(R.string.thinking_low), getString(R.string.thinking_medium), getString(R.string.thinking_high)
        };
        String cur = profileStore.getThinkingLevel();
        int checked = 0;
        for (int i = 0; i < codes.length; i++) {
            if (codes[i].equals(cur)) { checked = i; break; }
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.dlg_thinking_title)
                .setSingleChoiceItems(labels, checked, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        profileStore.setThinkingLevel(codes[which]);
                        Toast.makeText(MainActivity.this, getString(R.string.thinking_prefix) + " " + labels[which], Toast.LENGTH_SHORT).show();
                        dialog.dismiss();
                    }
                })
                .setNegativeButton(R.string.btn_cancel, null)
                .show();
    }

    private void showSkillsDialog() {
        File extSkills = getExternalFilesDir("skills");
        final List<SkillCard> skills = skillStore.listAllWithExternalDir(extSkills);
        float d = getResources().getDisplayMetrics().density;
        int pad = (int) (12 * d);

        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);
        scroll.addView(root);

        for (final SkillCard s : skills) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, (int) (4 * d), 0, (int) (4 * d));

            CheckBox cb = new CheckBox(this);
            cb.setChecked(s.enabled);
            cb.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    skillStore.setEnabled(s.id, ((CheckBox) v).isChecked());
                }
            });
            row.addView(cb);

            TextView info = new TextView(this);
            info.setText(s.title + (s.builtIn ? "" : " [自定义]") + "\n" + s.summary);
            info.setTextSize(12.5f);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            info.setLayoutParams(lp);
            info.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { showSkillDetailDialog(s); }
            });
            row.addView(info);
            root.addView(row);
        }

        new AlertDialog.Builder(this)
                .setTitle("SKILL.md（默认不勾选，按需启用）")
                .setView(scroll)
                .setPositiveButton("导入 / 新建", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) { showSkillImportActions(); }
                })
                .setNegativeButton(R.string.btn_close, null)
                .show();
    }

    private void showSkillDetailDialog(final SkillCard card) {
        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(card.title)
                .setMessage(card.markdownContent)
                .setPositiveButton("复制分享", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { copyText(SkillStore.exportToMarkdown(card)); }
                })
                .setNegativeButton(R.string.btn_close, null);
        if (!card.builtIn) {
            b.setNeutralButton(R.string.btn_delete, new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface d, int w) {
                    skillStore.deleteCustomSkill(card.id);
                    Toast.makeText(MainActivity.this, "Deleted " + card.id, Toast.LENGTH_SHORT).show();
                }
            });
        }
        b.show();
    }

    private void showSkillImportActions() {
        new AlertDialog.Builder(this)
                .setTitle("添加 SKILL.md")
                .setItems(new String[]{"新建技能卡", "从剪贴板导入", "选择本地 .md 文件导入"}, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (which == 0) {
                            showCreateSkillDialog();
                        } else if (which == 1) {
                            String clip = readClipboard();
                            if (clip.trim().isEmpty()) {
                                Toast.makeText(MainActivity.this, "Clipboard is empty", Toast.LENGTH_SHORT).show();
                                return;
                            }
                            importMarkdownSkill("clip_" + (System.currentTimeMillis() % 10000), clip);
                        } else {
                            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                            i.addCategory(Intent.CATEGORY_OPENABLE);
                            i.setType("*/*");
                            try { startActivityForResult(i, REQ_IMPORT_SKILL_FILE); } catch (Throwable ignored) {}
                        }
                    }
                })
                .show();
    }

    private void showCreateSkillDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        float d = getResources().getDisplayMetrics().density;
        int pad = (int) (12 * d);
        box.setPadding(pad, pad, pad, pad);

        final EditText etTitle = new EditText(this);
        etTitle.setHint("标题");
        box.addView(etTitle);
        final EditText etBody = new EditText(this);
        etBody.setHint("技能说明内容（启用后会附给 AI）");
        etBody.setMinLines(4);
        box.addView(etBody);

        new AlertDialog.Builder(this)
                .setTitle("新建技能卡")
                .setView(box)
                .setPositiveButton(R.string.btn_save, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        try {
                            String title = etTitle.getText().toString().trim();
                            String body = etBody.getText().toString().trim();
                            if (title.isEmpty() || body.isEmpty()) return;
                            skillStore.saveCustomSkill("custom_" + (System.currentTimeMillis() % 100000),
                                    title, body.length() > 40 ? body.substring(0, 40) : body, body, "");
                            Toast.makeText(MainActivity.this, R.string.toast_saved, Toast.LENGTH_SHORT).show();
                        } catch (Throwable t) {
                            Toast.makeText(MainActivity.this, "Save failed: " + t.getMessage(), Toast.LENGTH_LONG).show();
                        }
                    }
                })
                .setNegativeButton(R.string.btn_cancel, null)
                .show();
    }

    private void importMarkdownSkill(String fallbackId, String rawMd) {
        try {
            SkillCard parsed = SkillStore.parseFromMarkdown(fallbackId, rawMd);
            skillStore.saveCustomSkill(parsed.id, parsed.title, parsed.summary, parsed.markdownContent, "");
            Toast.makeText(this, "Imported: " + parsed.title, Toast.LENGTH_SHORT).show();
        } catch (Throwable t) {
            Toast.makeText(this, "Import failed: " + t.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_IMPORT_SKILL_FILE && resultCode == RESULT_OK && data != null && data.getData() != null) {
            Uri uri = data.getData();
            try (InputStream is = getContentResolver().openInputStream(uri);
                 ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
                if (is == null) return;
                byte[] buf = new byte[4096];
                int n;
                while ((n = is.read(buf)) != -1) baos.write(buf, 0, n);
                importMarkdownSkill("file_" + (System.currentTimeMillis() % 10000),
                        new String(baos.toByteArray(), StandardCharsets.UTF_8));
            } catch (Throwable t) {
                Toast.makeText(this, "Read failed: " + t.getMessage(), Toast.LENGTH_LONG).show();
            }
        }
    }

    private void renderPrivilegeBadge() {
        if (!privilegeProbed) {
            btnPrivStatus.setText(R.string.status_probing);
            btnPrivStatus.setTextColor(palette.textMuted);
        } else if (detectedPrivName != null) {
            btnPrivStatus.setText(detectedPrivName + "✓");
            btnPrivStatus.setTextColor(palette.green);
        } else {
            btnPrivStatus.setText(R.string.status_no_priv);
            btnPrivStatus.setTextColor(palette.red);
        }
    }

    private void refreshPrivilegeAsync(boolean showProbing) {
        if (showProbing || !privilegeProbed) {
            btnPrivStatus.setText(R.string.status_probing);
            btnPrivStatus.setTextColor(palette.textMuted);
        }
        final String pref = profileStore.getExecMode();
        new Thread(new Runnable() {
            @Override
            public void run() {
                ShellExecutor ex = executorManager.detectActiveExecutor(pref);
                detectedPrivName = ex != null ? ex.getModeName() : null;
                privilegeProbed = true;
                runOnUiThread(new Runnable() {
                    @Override public void run() { renderPrivilegeBadge(); }
                });
            }
        }, "ad-priv-probe").start();
    }

    private void onSendOrStopClick() {
        if (AgentService.isRunning()) {
            AgentService.stopTask(this);
            Toast.makeText(this, R.string.toast_stopping, Toast.LENGTH_SHORT).show();
            return;
        }
        String text = etInput.getText().toString().trim();
        if (text.isEmpty()) return;
        etInput.setText("");
        dispatchPromptText(text);
    }

    private void dispatchPromptText(String text) {
        if (text == null || text.trim().isEmpty()) return;
        String trimmed = text.trim();
        if (trimmed.startsWith("!") && trimmed.length() > 1) {
            AgentService.runDirectShell(this, currentSessionId, trimmed.substring(1).trim());
            return;
        }
        ApiProfile p = profileStore.getActiveProfile();
        if (p == null || p.baseUrl == null || p.baseUrl.trim().isEmpty()
                || p.model == null || p.model.trim().isEmpty()) {
            Toast.makeText(this, R.string.toast_need_api, Toast.LENGTH_LONG).show();
            startActivity(new Intent(this, SettingsActivity.class));
            return;
        }
        AgentService.startTask(this, currentSessionId, trimmed);
    }

    private void showProviderModelPicker() {
        final List<ApiProvider> providers = profileStore.getProviders();
        if (providers.isEmpty()) {
            startActivity(new Intent(this, SettingsActivity.class));
            return;
        }
        final List<String> labels = new ArrayList<>();
        final List<String> providerIds = new ArrayList<>();
        final List<String> modelIds = new ArrayList<>();

        ApiProvider activeP = profileStore.getActiveProvider();
        String activePid = activeP != null ? activeP.id : "";
        String activeModel = profileStore.getActiveModel();

        for (ApiProvider p : providers) {
            List<String> ms = p.models != null && !p.models.isEmpty()
                    ? p.models : java.util.Collections.singletonList(p.getEffectiveModel());
            for (String m : ms) {
                if (m == null || m.trim().isEmpty()) continue;
                boolean isCur = p.id.equals(activePid) && m.equals(activeModel);
                labels.add((isCur ? "● " : "   ") + p.name + "  /  " + m);
                providerIds.add(p.id);
                modelIds.add(m);
            }
        }
        labels.add(getString(R.string.dlg_manage_providers));

        new AlertDialog.Builder(this)
                .setTitle(R.string.dlg_switch_model)
                .setItems(labels.toArray(new String[0]), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (which == labels.size() - 1) {
                            startActivity(new Intent(MainActivity.this, SettingsActivity.class));
                        } else {
                            profileStore.setActiveSelection(providerIds.get(which), modelIds.get(which));
                            refreshActiveProfileLabel();
                        }
                    }
                })
                .show();
    }

    private void showSessionsDialog() {
        final List<ChatSession> sessions = dbHelper.listSessions();
        String[] items = new String[sessions.size() + 2];
        items[0] = getString(R.string.dlg_new_session);
        items[1] = getString(R.string.dlg_clear_session);
        for (int i = 0; i < sessions.size(); i++) {
            ChatSession s = sessions.get(i);
            items[i + 2] = (s.id == currentSessionId ? "● " : "   ") + s.title;
        }

        new AlertDialog.Builder(this)
                .setTitle(R.string.dlg_sessions_title)
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (which == 0) {
                            ChatSession s = dbHelper.createSession(getString(R.string.new_session_title));
                            currentSessionId = s.id;
                            reloadCurrentSessionMessages();
                        } else if (which == 1) {
                            if (AgentService.isRunning()) {
                                Toast.makeText(MainActivity.this, R.string.toast_stopping, Toast.LENGTH_SHORT).show();
                                return;
                            }
                            dbHelper.clearSession(currentSessionId);
                            reloadCurrentSessionMessages();
                        } else {
                            showSessionActionOrSwitch(sessions.get(which - 2));
                        }
                    }
                })
                .show();
    }

    private void showSessionActionOrSwitch(final ChatSession target) {
        if (target.id == currentSessionId) {
            new AlertDialog.Builder(this)
                    .setTitle(target.title)
                    .setItems(new String[]{getString(R.string.dlg_delete_session)}, new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface d, int w) {
                            if (AgentService.isRunning()) {
                                Toast.makeText(MainActivity.this, R.string.toast_stopping, Toast.LENGTH_SHORT).show();
                                return;
                            }
                            dbHelper.deleteSession(target.id);
                            loadOrCreateSession();
                        }
                    })
                    .show();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(target.title)
                .setItems(new String[]{
                        getString(R.string.dlg_switch_session),
                        getString(R.string.dlg_delete_session)
                }, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        if (w == 0) {
                            currentSessionId = target.id;
                            reloadCurrentSessionMessages();
                        } else {
                            dbHelper.deleteSession(target.id);
                        }
                    }
                })
                .show();
    }

    private void showPrivilegeDialog() {
        String edition = PlatformBridge.getEditionCode().toUpperCase();
        String status = detectedPrivName != null
                ? "[" + edition + "] " + detectedPrivName + " ✓"
                : "[" + edition + "] " + getString(R.string.status_no_priv);
        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(R.string.dlg_priv_title)
                .setMessage(status + "\nMode: " + profileStore.getExecMode()
                        + "\nCWD: " + AgentService.getSharedShellSession().getCurrentDir())
                .setPositiveButton(R.string.btn_reprobe, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { refreshPrivilegeAsync(true); }
                })
                .setNegativeButton(R.string.btn_close, null);

        if (PlatformBridge.supportsAccessibilityFallback() && detectedPrivName == null) {
            b.setNeutralButton("开启无障碍控机", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) { PlatformBridge.openAccessibilitySettings(MainActivity.this); }
            });
        } else if (Build.VERSION.SDK_INT >= 24 && PlatformBridge.supportsShizuku()) {
            b.setNeutralButton(R.string.btn_grant_shizuku, new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface d, int w) {
                    boolean alive = PlatformBridge.isShizukuBinderAlive();
                    if (!alive) {
                        Toast.makeText(MainActivity.this, "Shizuku service not running", Toast.LENGTH_SHORT).show();
                    } else if (PlatformBridge.requestShizukuPermission(REQ_SHIZUKU)) {
                        refreshPrivilegeAsync(true);
                    }
                }
            });
        }
        b.show();
    }

    private String readClipboard() {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip().getItemCount() > 0) {
                CharSequence cs = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
                return cs != null ? cs.toString() : "";
            }
        } catch (Throwable ignored) {}
        return "";
    }

    private void copyText(String text) {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("AnyDroidAI", text != null ? text : ""));
                Toast.makeText(this, R.string.toast_copied, Toast.LENGTH_SHORT).show();
            }
        } catch (Throwable ignored) {}
    }

    @Override
    public void onRunningChanged(boolean running, int step, int maxSteps) {
        updateSendButtonStyle(running);
        if (running) {
            tvRunBanner.setVisibility(View.VISIBLE);
            tvRunBanner.setText(maxSteps > 0
                    ? getString(R.string.banner_running_step, step, maxSteps)
                    : getString(R.string.banner_running_step_unlimited, step));
        } else {
            tvRunBanner.setVisibility(View.GONE);
        }
    }

    @Override
    public void onMessageAdded(long sessionId, ChatMessage msg) {
        if (sessionId == currentSessionId) {
            adapter.appendMessage(msg);
            scrollToBottom();
        }
    }

    @Override
    public void onTaskFinished(long sessionId, String statusText) {
        if (statusText != null && !statusText.isEmpty() && !"执行完成".equals(statusText)) {
            Toast.makeText(this, statusText, Toast.LENGTH_SHORT).show();
        }
    }
}
