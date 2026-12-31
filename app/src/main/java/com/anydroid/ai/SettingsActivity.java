package com.anydroid.ai;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import com.anydroid.ai.agent.PromptDefaults;
import com.anydroid.ai.exec.PlatformBridge;
import com.anydroid.ai.model.ApiProvider;
import com.anydroid.ai.net.ModelFetcher;
import com.anydroid.ai.net.OpenAiClient;
import com.anydroid.ai.net.OpenAiResponse;
import com.anydroid.ai.net.ProviderPresets;
import com.anydroid.ai.net.SmartConfigParser;
import com.anydroid.ai.storage.ConfigExchange;
import com.anydroid.ai.storage.ProfileStore;
import com.anydroid.ai.ui.FloatingStopBar;
import com.anydroid.ai.ui.LocaleHelper;
import com.anydroid.ai.ui.ThemePalette;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public class SettingsActivity extends Activity {
    private ProfileStore store;
    private ThemePalette palette = ThemePalette.DARK;

    private View rootSettings;
    private View settingsHeader;
    private View divSettingsTop;
    private TextView btnBack;
    private TextView tvSettingsTitle;
    private TextView btnAddProfile;
    private TextView btnImportProviders;
    private TextView btnExportProviders;
    private LinearLayout containerProfiles;
    private View cardAppearance;
    private View cardControls;
    private TextView btnToggleAdvanced;
    private View containerAdvanced;
    private boolean advancedExpanded = false;
    private RadioGroup rgTheme;
    private RadioGroup rgFont;
    private RadioGroup rgLang;
    private RadioGroup rgExecMode;
    private CheckBox cbFloatingBar;
    private TextView btnOverlayPerm;
    private TextView btnResetPrompt;
    private TextView btnSaveGeneral;
    private EditText etMaxSteps;
    private EditText etTimeout;
    private EditText etMaxOutput;
    private EditText etSystemPrompt;
    private boolean bindingControls = false;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleHelper.wrap(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);

        store = new ProfileStore(this);
        rootSettings = findViewById(R.id.rootSettings);
        settingsHeader = findViewById(R.id.settingsHeader);
        divSettingsTop = findViewById(R.id.divSettingsTop);
        btnBack = (TextView) findViewById(R.id.btnBack);
        tvSettingsTitle = (TextView) findViewById(R.id.tvSettingsTitle);
        btnAddProfile = (TextView) findViewById(R.id.btnAddProfile);
        btnImportProviders = (TextView) findViewById(R.id.btnImportProviders);
        btnExportProviders = (TextView) findViewById(R.id.btnExportProviders);
        containerProfiles = (LinearLayout) findViewById(R.id.containerProfiles);
        cardAppearance = findViewById(R.id.cardAppearance);
        cardControls = findViewById(R.id.cardControls);
        btnToggleAdvanced = (TextView) findViewById(R.id.btnToggleAdvanced);
        containerAdvanced = findViewById(R.id.containerAdvanced);
        btnToggleAdvanced.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                advancedExpanded = !advancedExpanded;
                containerAdvanced.setVisibility(advancedExpanded ? View.VISIBLE : View.GONE);
                btnToggleAdvanced.setText(advancedExpanded ? R.string.sec_advanced_expanded : R.string.sec_advanced_collapsed);
            }
        });
        rgTheme = (RadioGroup) findViewById(R.id.rgTheme);
        rgFont = (RadioGroup) findViewById(R.id.rgFont);
        rgLang = (RadioGroup) findViewById(R.id.rgLang);
        rgExecMode = (RadioGroup) findViewById(R.id.rgExecMode);
        cbFloatingBar = (CheckBox) findViewById(R.id.cbFloatingBar);
        btnOverlayPerm = (TextView) findViewById(R.id.btnOverlayPerm);
        btnResetPrompt = (TextView) findViewById(R.id.btnResetPrompt);
        btnSaveGeneral = (TextView) findViewById(R.id.btnSaveGeneral);
        etMaxSteps = (EditText) findViewById(R.id.etMaxSteps);
        etTimeout = (EditText) findViewById(R.id.etTimeout);
        etMaxOutput = (EditText) findViewById(R.id.etMaxOutput);
        etSystemPrompt = (EditText) findViewById(R.id.etSystemPrompt);

        if (!PlatformBridge.supportsShizuku()) {
            View rbShizuku = findViewById(R.id.rbShizuku);
            if (rbShizuku != null) rbShizuku.setVisibility(View.GONE);
        }

        btnBack.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        btnAddProfile.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showEditProviderDialog(null); }
        });
        btnImportProviders.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showImportDialog(); }
        });
        btnExportProviders.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showExportDialog(); }
        });
        btnOverlayPerm.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { checkOrRequestOverlay(); }
        });
        btnResetPrompt.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                etSystemPrompt.setText(PromptDefaults.getDefaultSystemPromptTemplate());
            }
        });
        btnSaveGeneral.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { saveGeneralSettings(); }
        });

        loadGeneralSettings();
        bindAppearanceListeners();
        applyTheme();
        renderProviders();
    }

    private void loadGeneralSettings() {
        bindingControls = true;
        String theme = store.getThemeMode();
        if (ProfileStore.THEME_LIGHT.equals(theme)) rgTheme.check(R.id.rbThemeLight);
        else if (ProfileStore.THEME_OLED.equals(theme)) rgTheme.check(R.id.rbThemeOled);
        else rgTheme.check(R.id.rbThemeDark);

        String font = store.getFontScale();
        if (ProfileStore.FONT_SMALL.equals(font)) rgFont.check(R.id.rbFontSmall);
        else if (ProfileStore.FONT_LARGE.equals(font)) rgFont.check(R.id.rbFontLarge);
        else rgFont.check(R.id.rbFontMedium);

        String lang = store.getAppLanguage();
        if (ProfileStore.LANG_ZH.equals(lang)) rgLang.check(R.id.rbLangZh);
        else if (ProfileStore.LANG_EN.equals(lang)) rgLang.check(R.id.rbLangEn);
        else rgLang.check(R.id.rbLangSystem);

        String mode = store.getExecMode();
        if (ProfileStore.EXEC_ROOT.equals(mode)) rgExecMode.check(R.id.rbRoot);
        else if (ProfileStore.EXEC_SHIZUKU.equals(mode) && PlatformBridge.supportsShizuku()) rgExecMode.check(R.id.rbShizuku);
        else rgExecMode.check(R.id.rbAuto);

        cbFloatingBar.setChecked(store.isFloatingBarEnabled());
        etMaxSteps.setText(String.valueOf(store.getMaxSteps()));
        etTimeout.setText(String.valueOf(store.getDefaultTimeoutSec()));
        etMaxOutput.setText(String.valueOf(store.getMaxOutputChars()));
        etSystemPrompt.setText(store.getSystemPrompt());
        bindingControls = false;
    }

    private void bindAppearanceListeners() {
        rgTheme.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(RadioGroup group, int checkedId) {
                if (bindingControls) return;
                if (checkedId == R.id.rbThemeLight) store.setThemeMode(ProfileStore.THEME_LIGHT);
                else if (checkedId == R.id.rbThemeOled) store.setThemeMode(ProfileStore.THEME_OLED);
                else store.setThemeMode(ProfileStore.THEME_DARK);
                applyTheme();
                renderProviders();
            }
        });
        rgFont.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(RadioGroup group, int checkedId) {
                if (bindingControls) return;
                if (checkedId == R.id.rbFontSmall) store.setFontScale(ProfileStore.FONT_SMALL);
                else if (checkedId == R.id.rbFontLarge) store.setFontScale(ProfileStore.FONT_LARGE);
                else store.setFontScale(ProfileStore.FONT_MEDIUM);
            }
        });
        rgLang.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(RadioGroup group, int checkedId) {
                if (bindingControls) return;
                String target = ProfileStore.LANG_SYSTEM;
                if (checkedId == R.id.rbLangZh) target = ProfileStore.LANG_ZH;
                else if (checkedId == R.id.rbLangEn) target = ProfileStore.LANG_EN;
                if (!target.equals(store.getAppLanguage())) {
                    store.setAppLanguage(target);
                    recreate();
                }
            }
        });
    }

    private void applyTheme() {
        palette = ThemePalette.of(store.getThemeMode());
        rootSettings.setBackgroundColor(palette.bgMain);
        settingsHeader.setBackgroundColor(palette.bgBar);
        divSettingsTop.setBackgroundColor(palette.divider);
        tvSettingsTitle.setTextColor(palette.textPrimary);

        btnBack.setBackground(ThemePalette.rounded(this, palette.bgPill, palette.border, 10f));
        btnBack.setTextColor(palette.textPrimary);
        btnAddProfile.setBackground(ThemePalette.rounded(this, palette.bgBubbleUser, 0, 10f));
        btnImportProviders.setBackground(ThemePalette.rounded(this, palette.bgPill, palette.border, 10f));
        btnImportProviders.setTextColor(palette.textPrimary);
        btnExportProviders.setBackground(ThemePalette.rounded(this, palette.bgPill, palette.border, 10f));
        btnExportProviders.setTextColor(palette.textPrimary);

        cardAppearance.setBackground(ThemePalette.rounded(this, palette.bgCardTool, palette.border, 10f));
        btnToggleAdvanced.setBackground(ThemePalette.rounded(this, palette.bgCardTool, palette.border, 10f));
        btnToggleAdvanced.setTextColor(palette.accent);
        rgExecMode.setBackground(ThemePalette.rounded(this, palette.bgCardTool, palette.border, 10f));
        cardControls.setBackground(ThemePalette.rounded(this, palette.bgCardTool, palette.border, 10f));
        btnOverlayPerm.setBackground(ThemePalette.rounded(this, palette.bgPill, palette.border, 10f));
        btnOverlayPerm.setTextColor(palette.textPrimary);
        btnResetPrompt.setBackground(ThemePalette.rounded(this, palette.bgPill, palette.border, 10f));
        btnResetPrompt.setTextColor(palette.textPrimary);
        btnSaveGeneral.setBackground(ThemePalette.rounded(this, palette.bgBubbleUser, 0, 12f));

        styleRadioGroup(rgTheme);
        styleRadioGroup(rgFont);
        styleRadioGroup(rgLang);
        styleRadioGroup(rgExecMode);
        cbFloatingBar.setTextColor(palette.textPrimary);
        styleEditText(etMaxSteps);
        styleEditText(etTimeout);
        styleEditText(etMaxOutput);
        styleEditText(etSystemPrompt);
    }

    private void styleRadioGroup(RadioGroup rg) {
        for (int i = 0; i < rg.getChildCount(); i++) {
            View child = rg.getChildAt(i);
            if (child instanceof RadioButton) {
                ((RadioButton) child).setTextColor(palette.textPrimary);
            }
        }
    }

    private void styleEditText(EditText et) {
        et.setBackground(ThemePalette.rounded(this, palette.bgInput, palette.border, 10f));
        et.setTextColor(palette.textPrimary);
        et.setHintTextColor(palette.textMuted);
    }

    private void saveGeneralSettings() {
        int checked = rgExecMode.getCheckedRadioButtonId();
        if (checked == R.id.rbRoot) store.setExecMode(ProfileStore.EXEC_ROOT);
        else if (checked == R.id.rbShizuku && PlatformBridge.supportsShizuku()) store.setExecMode(ProfileStore.EXEC_SHIZUKU);
        else store.setExecMode(ProfileStore.EXEC_AUTO);

        store.setFloatingBarEnabled(cbFloatingBar.isChecked());
        store.setMaxSteps(parseIntOr(etMaxSteps.getText().toString(), 0));
        store.setDefaultTimeoutSec(parseIntOr(etTimeout.getText().toString(), 30));
        store.setMaxOutputChars(parseIntOr(etMaxOutput.getText().toString(), 12000));
        store.setSystemPrompt(etSystemPrompt.getText().toString());
        Toast.makeText(this, R.string.toast_saved, Toast.LENGTH_SHORT).show();
    }

    private void renderProviders() {
        containerProfiles.removeAllViews();
        List<ApiProvider> providers = store.getProviders();
        ApiProvider active = store.getActiveProvider();
        String activeId = active != null ? active.id : "";
        float d = getResources().getDisplayMetrics().density;

        for (final ApiProvider p : providers) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(ThemePalette.rounded(this, palette.bgCardTool, palette.border, 10f));
            int pad = (int) (10 * d);
            card.setPadding(pad, pad, pad, pad);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = (int) (8 * d);
            card.setLayoutParams(lp);

            TextView title = new TextView(this);
            boolean isActive = p.id.equals(activeId);
            int modelCount = p.models != null ? p.models.size() : 0;
            title.setText((isActive ? "● " : "") + p.name + "  [" + modelCount + " models · " + p.getEffectiveModel() + "]");
            title.setTextColor(isActive ? palette.green : palette.textPrimary);
            title.setTextSize(13.5f);
            card.addView(title);

            TextView sub = new TextView(this);
            String keyHint = (p.apiKey != null && p.apiKey.length() >= 4)
                    ? "Key: ****" + p.apiKey.substring(p.apiKey.length() - 4)
                    : "Key: (empty)";
            sub.setText(p.baseUrl + "\n" + keyHint);
            sub.setTextColor(palette.textMuted);
            sub.setTextSize(11.5f);
            card.addView(sub);

            LinearLayout actions = new LinearLayout(this);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            alp.topMargin = (int) (8 * d);
            actions.setLayoutParams(alp);

            actions.addView(makeActionChip(getString(R.string.btn_use), new View.OnClickListener() {
                @Override public void onClick(View v) {
                    store.setActiveSelection(p.id, p.getEffectiveModel());
                    renderProviders();
                }
            }));
            actions.addView(makeActionChip(getString(R.string.btn_edit), new View.OnClickListener() {
                @Override public void onClick(View v) { showEditProviderDialog(p); }
            }));
            actions.addView(makeActionChip(getString(R.string.btn_test), new View.OnClickListener() {
                @Override public void onClick(View v) { testProvider(p); }
            }));
            actions.addView(makeActionChip(getString(R.string.btn_delete), new View.OnClickListener() {
                @Override public void onClick(View v) {
                    store.deleteProvider(p.id);
                    renderProviders();
                }
            }));
            card.addView(actions);
            containerProfiles.addView(card);
        }
    }

    private TextView makeActionChip(String label, View.OnClickListener onClick) {
        float d = getResources().getDisplayMetrics().density;
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextColor(palette.textPrimary);
        tv.setTextSize(11.5f);
        tv.setBackground(ThemePalette.rounded(this, palette.bgPill, palette.border, 9f));
        tv.setPadding((int) (10 * d), (int) (5 * d), (int) (10 * d), (int) (5 * d));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = (int) (6 * d);
        tv.setLayoutParams(lp);
        tv.setOnClickListener(onClick);
        return tv;
    }

    private void showEditProviderDialog(final ApiProvider existing) {
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_profile_edit, null);
        LinearLayout presetRow = (LinearLayout) view.findViewById(R.id.containerPresets);
        Button btnSmartPaste = (Button) view.findViewById(R.id.btnSmartPaste);
        final EditText etName = (EditText) view.findViewById(R.id.etProfName);
        final EditText etUrl = (EditText) view.findViewById(R.id.etProfBaseUrl);
        final EditText etKey = (EditText) view.findViewById(R.id.etProfApiKey);
        Button btnPasteKey = (Button) view.findViewById(R.id.btnPasteKey);
        Button btnToggleKeyVis = (Button) view.findViewById(R.id.btnToggleKeyVis);
        final EditText etModels = (EditText) view.findViewById(R.id.etProfModel);
        Button btnFetchModels = (Button) view.findViewById(R.id.btnFetchModels);
        final EditText etTemp = (EditText) view.findViewById(R.id.etProfTemp);
        final EditText etMax = (EditText) view.findViewById(R.id.etProfMaxTokens);
        final EditText etQuota = (EditText) view.findViewById(R.id.etProfDailyQuota);

        // Quick vendor presets
        float d = getResources().getDisplayMetrics().density;
        for (final ProviderPresets.Preset preset : ProviderPresets.all()) {
            TextView chip = new TextView(this);
            chip.setText(preset.name);
            chip.setTextSize(11.5f);
            chip.setTextColor(palette.textPrimary);
            chip.setBackground(ThemePalette.rounded(this, palette.bgPill, palette.border, 10f));
            chip.setPadding((int) (9 * d), (int) (5 * d), (int) (9 * d), (int) (5 * d));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = (int) (6 * d);
            chip.setLayoutParams(lp);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    etName.setText(preset.name);
                    etUrl.setText(preset.baseUrl);
                    etModels.setText(preset.defaultModel);
                }
            });
            presetRow.addView(chip);
        }

        if (existing != null) {
            etName.setText(existing.name);
            etUrl.setText(existing.baseUrl);
            etKey.setText(existing.apiKey);
            etModels.setText(joinModels(existing.models));
            if (existing.temperature != null) etTemp.setText(String.valueOf(existing.temperature));
            if (existing.maxTokens != null) etMax.setText(String.valueOf(existing.maxTokens));
            if (existing.dailyQuotaTokens != null) etQuota.setText(com.anydroid.ai.ui.UsageDashboardDialog.formatLongTokens(existing.dailyQuotaTokens));
        }

        btnSmartPaste.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String clip = readClipboardText();
                if (clip.isEmpty()) {
                    Toast.makeText(SettingsActivity.this, "Clipboard is empty", Toast.LENGTH_SHORT).show();
                    return;
                }
                SmartConfigParser.ParsedConfig parsed = SmartConfigParser.parse(clip);
                if (parsed.isEmpty()) {
                    Toast.makeText(SettingsActivity.this, "No URL / Key / Model detected", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (!parsed.baseUrl.isEmpty()) etUrl.setText(parsed.baseUrl);
                if (!parsed.apiKey.isEmpty()) etKey.setText(parsed.apiKey);
                if (!parsed.model.isEmpty()) etModels.setText(parsed.model);
                Toast.makeText(SettingsActivity.this, "Parsed from clipboard ✓", Toast.LENGTH_SHORT).show();
            }
        });

        btnPasteKey.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String clip = readClipboardText();
                if (!clip.isEmpty()) {
                    SmartConfigParser.ParsedConfig parsed = SmartConfigParser.parse(clip);
                    etKey.setText(!parsed.apiKey.isEmpty() ? parsed.apiKey : clip.trim());
                }
            }
        });

        final boolean[] keyVisible = new boolean[]{false};
        btnToggleKeyVis.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                keyVisible[0] = !keyVisible[0];
                etKey.setInputType(keyVisible[0]
                        ? (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)
                        : (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD));
                etKey.setSelection(etKey.getText().length());
            }
        });

        btnFetchModels.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final String url = etUrl.getText().toString().trim();
                final String key = etKey.getText().toString().trim();
                if (url.isEmpty()) {
                    Toast.makeText(SettingsActivity.this, "Fill Base URL first", Toast.LENGTH_SHORT).show();
                    return;
                }
                Toast.makeText(SettingsActivity.this, "Fetching /models …", Toast.LENGTH_SHORT).show();
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        final ModelFetcher.FetchResult res = ModelFetcher.fetchModels(url, key);
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                if (!res.success || res.models.isEmpty()) {
                                    Toast.makeText(SettingsActivity.this,
                                            res.success ? "No models returned" : "Fetch failed: " + res.errorMessage,
                                            Toast.LENGTH_LONG).show();
                                    return;
                                }
                                showSearchableModelPicker(res.models, splitModels(etModels.getText().toString()), etModels);
                            }
                        });
                    }
                }, "ad-fetch-models").start();
            }
        });

        new AlertDialog.Builder(this)
                .setTitle(existing == null ? R.string.dlg_add_provider : R.string.dlg_edit_provider)
                .setView(view)
                .setPositiveButton(R.string.btn_save, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String id = existing != null ? existing.id : UUID.randomUUID().toString();
                        String name = etName.getText().toString().trim();
                        if (name.isEmpty()) name = "Custom API";
                        List<String> modelList = splitModels(etModels.getText().toString());
                        String selected = (existing != null && modelList.contains(existing.selectedModel))
                                ? existing.selectedModel
                                : (!modelList.isEmpty() ? modelList.get(0) : "");
                        ApiProvider saved = new ApiProvider(
                                id, name,
                                etUrl.getText().toString().trim(),
                                etKey.getText().toString().trim(),
                                modelList, selected,
                                parseDoubleOrNull(etTemp.getText().toString()),
                                parseIntOrNull(etMax.getText().toString()),
                                ApiProvider.parseQuotaShorthand(etQuota.getText().toString()),
                                existing != null ? existing.pricePerMillionInput : null,
                                existing != null ? existing.pricePerMillionOutput : null
                        );
                        store.saveProvider(saved);
                        renderProviders();
                    }
                })
                .setNegativeButton(R.string.btn_cancel, null)
                .show();
    }

    private void showSearchableModelPicker(final List<String> allModels, List<String> currentlySelected,
                                           final EditText targetEditText) {
        final Set<String> selected = new LinkedHashSet<>(currentlySelected);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        float d = getResources().getDisplayMetrics().density;
        int pad = (int) (12 * d);
        box.setPadding(pad, pad, pad, pad);

        final EditText search = new EditText(this);
        search.setHint("Filter models (" + allModels.size() + ")…");
        search.setSingleLine(true);
        box.addView(search);

        ScrollView scroll = new ScrollView(this);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, (int) (300 * d));
        slp.topMargin = (int) (8 * d);
        scroll.setLayoutParams(slp);

        final LinearLayout listContainer = new LinearLayout(this);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(listContainer);
        box.addView(scroll);

        final Runnable renderFilter = new Runnable() {
            @Override
            public void run() {
                listContainer.removeAllViews();
                String q = search.getText().toString().trim().toLowerCase();
                int shown = 0;
                for (final String model : allModels) {
                    if (!q.isEmpty() && !model.toLowerCase().contains(q)) continue;
                    CheckBox cb = new CheckBox(SettingsActivity.this);
                    cb.setText(model);
                    cb.setChecked(selected.contains(model));
                    cb.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            if (((CheckBox) v).isChecked()) selected.add(model);
                            else selected.remove(model);
                        }
                    });
                    listContainer.addView(cb);
                    if (++shown >= 120) break;
                }
            }
        };
        renderFilter.run();
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { renderFilter.run(); }
            @Override public void afterTextChanged(Editable s) {}
        });

        new AlertDialog.Builder(this)
                .setTitle(R.string.btn_fetch_models)
                .setView(box)
                .setPositiveButton(R.string.btn_save, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        targetEditText.setText(joinModels(new ArrayList<>(selected)));
                    }
                })
                .setNegativeButton(R.string.btn_cancel, null)
                .show();
    }

    private void showExportDialog() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.dlg_export_title)
                .setItems(new String[]{
                        getString(R.string.dlg_export_with_key),
                        getString(R.string.dlg_export_redacted)
                }, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        try {
                            String json = ConfigExchange.exportProvidersJson(store.getProviders(), which == 0);
                            copyToClipboard(json);
                        } catch (Throwable t) {
                            Toast.makeText(SettingsActivity.this, "Export failed: " + t.getMessage(), Toast.LENGTH_LONG).show();
                        }
                    }
                })
                .show();
    }

    private void showImportDialog() {
        final EditText input = new EditText(this);
        input.setMinLines(4);
        input.setMaxLines(10);
        input.setHint("Paste exported JSON here…");
        String clip = readClipboardText();
        if (clip.trim().startsWith("{") || clip.trim().startsWith("[")) {
            input.setText(clip);
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.dlg_import_title)
                .setView(input)
                .setPositiveButton(R.string.btn_import, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        try {
                            List<ApiProvider> imported = ConfigExchange.importProvidersJson(input.getText().toString());
                            if (imported.isEmpty()) {
                                Toast.makeText(SettingsActivity.this, "No valid providers found", Toast.LENGTH_SHORT).show();
                                return;
                            }
                            store.mergeImportedProviders(imported);
                            renderProviders();
                            Toast.makeText(SettingsActivity.this, "Imported " + imported.size() + " provider(s) ✓", Toast.LENGTH_SHORT).show();
                        } catch (Throwable t) {
                            Toast.makeText(SettingsActivity.this, "Import error: " + t.getMessage(), Toast.LENGTH_LONG).show();
                        }
                    }
                })
                .setNegativeButton(R.string.btn_cancel, null)
                .show();
    }

    private void testProvider(final ApiProvider p) {
        Toast.makeText(this, "Testing " + p.name + " …", Toast.LENGTH_SHORT).show();
        new Thread(new Runnable() {
            @Override
            public void run() {
                final OpenAiResponse r = new OpenAiClient().testConnection(p.toApiProfile());
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        String reply = (r.assistantText != null && !r.assistantText.trim().isEmpty())
                                ? r.assistantText
                                : (r.reasoningText != null && !r.reasoningText.isEmpty() ? "(Thinking) " + r.reasoningText : "(empty)");
                        String stats = r.success
                                ? "\n" + r.durationMs + "ms · ↑" + r.promptTokens + " ↓" + r.completionTokens
                                : "";
                        String msg = r.success
                                ? "OK (HTTP " + r.httpCode + "): " + reply + stats
                                : "Failed: " + r.errorMessage;
                        new AlertDialog.Builder(SettingsActivity.this)
                                .setTitle("API Test")
                                .setMessage(msg)
                                .setPositiveButton(R.string.btn_close, null)
                                .show();
                    }
                });
            }
        }, "ad-api-test").start();
    }

    private void checkOrRequestOverlay() {
        if (FloatingStopBar.canDraw(this)) {
            Toast.makeText(this, "Overlay permission granted ✓", Toast.LENGTH_SHORT).show();
            return;
        }
        if (Build.VERSION.SDK_INT >= 23) {
            try {
                Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName()));
                startActivity(i);
            } catch (Throwable t) {
                Toast.makeText(this, "Please grant overlay permission in system settings", Toast.LENGTH_LONG).show();
            }
        }
    }

    private String readClipboardText() {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null && cm.hasPrimaryClip()) {
                ClipData cd = cm.getPrimaryClip();
                if (cd != null && cd.getItemCount() > 0) {
                    CharSequence cs = cd.getItemAt(0).coerceToText(this);
                    return cs != null ? cs.toString() : "";
                }
            }
        } catch (Throwable ignored) {
        }
        return "";
    }

    private void copyToClipboard(String text) {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("AnyDroidAI", text != null ? text : ""));
                Toast.makeText(this, R.string.toast_copied, Toast.LENGTH_SHORT).show();
            }
        } catch (Throwable ignored) {
        }
    }

    private static List<String> splitModels(String raw) {
        List<String> out = new ArrayList<>();
        if (raw == null) return out;
        String[] parts = raw.split("[,\\n]+");
        for (String part : parts) {
            String m = part.trim();
            if (!m.isEmpty() && !out.contains(m)) {
                out.add(m);
            }
        }
        return out;
    }

    private static String joinModels(List<String> models) {
        if (models == null || models.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < models.size(); i++) {
            if (i > 0) sb.append(", ");
            sb.append(models.get(i));
        }
        return sb.toString();
    }

    private static int parseIntOr(String s, int def) {
        try { return Integer.parseInt(s.trim()); } catch (Throwable t) { return def; }
    }

    private static Integer parseIntOrNull(String s) {
        if (s == null || s.trim().isEmpty()) return null;
        try { return Integer.parseInt(s.trim()); } catch (Throwable t) { return null; }
    }

    private static Double parseDoubleOrNull(String s) {
        if (s == null || s.trim().isEmpty()) return null;
        try { return Double.parseDouble(s.trim()); } catch (Throwable t) { return null; }
    }
}
