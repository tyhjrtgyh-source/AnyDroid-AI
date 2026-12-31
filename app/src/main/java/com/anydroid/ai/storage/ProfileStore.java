package com.anydroid.ai.storage;

import android.content.Context;
import android.content.SharedPreferences;
import com.anydroid.ai.model.ApiProfile;
import com.anydroid.ai.model.ApiProvider;
import com.anydroid.ai.net.OpenAiClient;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.json.JSONArray;
import org.json.JSONObject;

public class ProfileStore {
    private static final String PREF_NAME = "anydroid_prefs";
    private static final String KEY_PROVIDERS = "providers_v2_json";
    private static final String KEY_LEGACY_PROFILES = "profiles_json";
    private static final String KEY_ACTIVE_PROVIDER_ID = "active_provider_id";
    private static final String KEY_ACTIVE_MODEL_ID = "active_model_id";
    private static final String KEY_EXEC_MODE = "exec_mode";
    private static final String KEY_MAX_STEPS = "max_steps";
    private static final String KEY_TIMEOUT_SEC = "default_timeout_sec";
    private static final String KEY_MAX_OUTPUT_CHARS = "max_output_chars";
    private static final String KEY_FLOATING_BAR = "floating_bar_enabled";
    private static final String KEY_SYSTEM_PROMPT = "custom_system_prompt";
    private static final String KEY_THEME_MODE = "theme_mode";
    private static final String KEY_FONT_SCALE = "font_scale";
    private static final String KEY_APP_LANGUAGE = "app_language";
    private static final String KEY_THINKING_LEVEL = "thinking_level";
    private static final String KEY_CHIPS_VISIBLE = "chips_visible";
    private static final String KEY_SANDBOX_LEVEL = "sandbox_level";

    public static final String EXEC_AUTO = "auto";
    public static final String EXEC_ROOT = "root";
    public static final String EXEC_SHIZUKU = "shizuku";

    public static final String THEME_DARK = "dark";
    public static final String THEME_LIGHT = "light";
    public static final String THEME_OLED = "oled";

    public static final String FONT_SMALL = "small";
    public static final String FONT_MEDIUM = "medium";
    public static final String FONT_LARGE = "large";

    public static final String LANG_SYSTEM = "system";
    public static final String LANG_ZH = "zh";
    public static final String LANG_EN = "en";

    private final SharedPreferences prefs;

    public ProfileStore(Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        ensureDefaults();
    }

    private void ensureDefaults() {
        if (!prefs.contains(KEY_PROVIDERS)) {
            if (prefs.contains(KEY_LEGACY_PROFILES)) {
                try {
                    List<ApiProvider> migrated = ConfigExchange.migrateLegacyProfilesJson(
                            prefs.getString(KEY_LEGACY_PROFILES, "[]"));
                    if (!migrated.isEmpty()) {
                        saveAllProviders(migrated);
                        setActiveSelection(migrated.get(0).id, migrated.get(0).getEffectiveModel());
                        return;
                    }
                } catch (Exception ignored) {
                }
            }
            List<ApiProvider> defaults = new ArrayList<>();
            ApiProvider deepseek = new ApiProvider(
                    "preset_deepseek",
                    "DeepSeek",
                    "https://api.deepseek.com/v1",
                    "",
                    Arrays.asList("deepseek-chat", "deepseek-reasoner"),
                    "deepseek-chat",
                    null,
                    null
            );
            ApiProvider qwen = new ApiProvider(
                    "preset_dashscope",
                    "阿里云百炼",
                    "https://dashscope.aliyuncs.com/compatible-mode/v1",
                    "",
                    Arrays.asList("qwen-plus", "qwen-max"),
                    "qwen-plus",
                    null,
                    null
            );
            defaults.add(deepseek);
            defaults.add(qwen);
            saveAllProviders(defaults);
            setActiveSelection(deepseek.id, deepseek.getEffectiveModel());
        }
    }

    public List<ApiProvider> getProviders() {
        List<ApiProvider> list = new ArrayList<>();
        String raw = prefs.getString(KEY_PROVIDERS, "[]");
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.optJSONObject(i);
                if (obj != null) {
                    list.add(ApiProvider.fromJson(obj));
                }
            }
        } catch (Exception ignored) {
        }
        return list;
    }

    public void saveAllProviders(List<ApiProvider> providers) {
        JSONArray arr = new JSONArray();
        if (providers != null) {
            for (ApiProvider p : providers) {
                try {
                    arr.put(p.toJson(true));
                } catch (Exception ignored) {
                }
            }
        }
        prefs.edit().putString(KEY_PROVIDERS, arr.toString()).apply();
    }

    public void saveProvider(ApiProvider provider) {
        if (provider.id == null || provider.id.trim().isEmpty()) {
            provider.id = UUID.randomUUID().toString();
        }
        List<ApiProvider> list = getProviders();
        boolean replaced = false;
        for (int i = 0; i < list.size(); i++) {
            if (provider.id.equals(list.get(i).id)) {
                list.set(i, provider);
                replaced = true;
                break;
            }
        }
        if (!replaced) {
            list.add(provider);
        }
        saveAllProviders(list);
        if (getActiveProvider() == null) {
            setActiveSelection(provider.id, provider.getEffectiveModel());
        }
    }

    public void mergeImportedProviders(List<ApiProvider> incoming) {
        if (incoming == null || incoming.isEmpty()) return;
        List<ApiProvider> current = getProviders();
        for (ApiProvider inc : incoming) {
            boolean merged = false;
            for (ApiProvider ex : current) {
                if (ex.id.equals(inc.id) || (ex.baseUrl.equalsIgnoreCase(inc.baseUrl) && ex.name.equalsIgnoreCase(inc.name))) {
                    if (inc.apiKey != null && !inc.apiKey.trim().isEmpty()) {
                        ex.apiKey = inc.apiKey.trim();
                    }
                    for (String m : inc.models) {
                        ex.addModel(m);
                    }
                    if (inc.selectedModel != null && !inc.selectedModel.trim().isEmpty()) {
                        ex.selectedModel = inc.selectedModel.trim();
                    }
                    merged = true;
                    break;
                }
            }
            if (!merged) {
                current.add(inc);
            }
        }
        saveAllProviders(current);
        if (getActiveProvider() == null && !current.isEmpty()) {
            setActiveSelection(current.get(0).id, current.get(0).getEffectiveModel());
        }
    }

    public void deleteProvider(String id) {
        List<ApiProvider> list = getProviders();
        for (int i = 0; i < list.size(); i++) {
            if (id != null && id.equals(list.get(i).id)) {
                list.remove(i);
                break;
            }
        }
        saveAllProviders(list);
        if (id != null && id.equals(prefs.getString(KEY_ACTIVE_PROVIDER_ID, ""))) {
            if (list.isEmpty()) {
                setActiveSelection("", "");
            } else {
                setActiveSelection(list.get(0).id, list.get(0).getEffectiveModel());
            }
        }
    }

    public ApiProvider getActiveProvider() {
        String activeId = prefs.getString(KEY_ACTIVE_PROVIDER_ID, "");
        List<ApiProvider> list = getProviders();
        for (ApiProvider p : list) {
            if (activeId.equals(p.id)) {
                return p;
            }
        }
        return list.isEmpty() ? null : list.get(0);
    }

    public String getActiveModel() {
        ApiProvider p = getActiveProvider();
        if (p == null) return "";
        String saved = prefs.getString(KEY_ACTIVE_MODEL_ID, "");
        if (!saved.isEmpty() && p.models.contains(saved)) {
            return saved;
        }
        return p.getEffectiveModel();
    }

    public void setActiveSelection(String providerId, String modelId) {
        prefs.edit()
                .putString(KEY_ACTIVE_PROVIDER_ID, providerId != null ? providerId : "")
                .putString(KEY_ACTIVE_MODEL_ID, modelId != null ? modelId : "")
                .apply();
        if (providerId != null && !providerId.isEmpty() && modelId != null && !modelId.isEmpty()) {
            List<ApiProvider> list = getProviders();
            for (ApiProvider p : list) {
                if (providerId.equals(p.id)) {
                    p.selectedModel = modelId;
                    p.addModel(modelId);
                    saveAllProviders(list);
                    break;
                }
            }
        }
    }

    public ApiProfile getActiveProfile() {
        ApiProvider p = getActiveProvider();
        if (p == null) return null;
        String model = getActiveModel();
        return new ApiProfile(p.id, p.name, p.baseUrl, p.apiKey, model, p.temperature, p.maxTokens);
    }

    // Legacy compatibility helpers
    public List<ApiProfile> getProfiles() {
        List<ApiProfile> out = new ArrayList<>();
        for (ApiProvider p : getProviders()) {
            out.add(p.toApiProfile());
        }
        return out;
    }

    public void setActiveProfileId(String id) {
        for (ApiProvider p : getProviders()) {
            if (id != null && id.equals(p.id)) {
                setActiveSelection(p.id, p.getEffectiveModel());
                return;
            }
        }
    }

    public void saveProfile(ApiProfile profile) {
        if (profile == null) return;
        ApiProvider p = new ApiProvider(profile.id, profile.name, profile.baseUrl, profile.apiKey,
                java.util.Collections.singletonList(profile.model), profile.model,
                profile.temperature, profile.maxTokens);
        saveProvider(p);
    }

    public void deleteProfile(String id) {
        deleteProvider(id);
    }

    public String getExecMode() { return prefs.getString(KEY_EXEC_MODE, EXEC_AUTO); }
    public void setExecMode(String mode) { prefs.edit().putString(KEY_EXEC_MODE, mode != null ? mode : EXEC_AUTO).apply(); }

    public int getMaxSteps() {
        int v = prefs.getInt(KEY_MAX_STEPS, 0);
        return v <= 0 ? 0 : Math.min(v, 500);
    }
    public void setMaxSteps(int steps) {
        int v = steps <= 0 ? 0 : Math.min(steps, 500);
        prefs.edit().putInt(KEY_MAX_STEPS, v).apply();
    }

    public int getDefaultTimeoutSec() { return clamp(prefs.getInt(KEY_TIMEOUT_SEC, 30), 5, 300); }
    public void setDefaultTimeoutSec(int sec) { prefs.edit().putInt(KEY_TIMEOUT_SEC, clamp(sec, 5, 300)).apply(); }

    public int getMaxOutputChars() { return clamp(prefs.getInt(KEY_MAX_OUTPUT_CHARS, 12000), 2000, 64000); }
    public void setMaxOutputChars(int chars) { prefs.edit().putInt(KEY_MAX_OUTPUT_CHARS, clamp(chars, 2000, 64000)).apply(); }

    public boolean isFloatingBarEnabled() { return prefs.getBoolean(KEY_FLOATING_BAR, true); }
    public void setFloatingBarEnabled(boolean enabled) { prefs.edit().putBoolean(KEY_FLOATING_BAR, enabled).apply(); }

    public String getSystemPrompt() { return prefs.getString(KEY_SYSTEM_PROMPT, ""); }
    public void setSystemPrompt(String prompt) { prefs.edit().putString(KEY_SYSTEM_PROMPT, prompt != null ? prompt : "").apply(); }

    public String getThemeMode() { return prefs.getString(KEY_THEME_MODE, THEME_DARK); }
    public void setThemeMode(String mode) { prefs.edit().putString(KEY_THEME_MODE, mode != null ? mode : THEME_DARK).apply(); }

    public String getFontScale() { return prefs.getString(KEY_FONT_SCALE, FONT_MEDIUM); }
    public void setFontScale(String scale) { prefs.edit().putString(KEY_FONT_SCALE, scale != null ? scale : FONT_MEDIUM).apply(); }

    public String getAppLanguage() { return prefs.getString(KEY_APP_LANGUAGE, LANG_SYSTEM); }
    public void setAppLanguage(String lang) { prefs.edit().putString(KEY_APP_LANGUAGE, lang != null ? lang : LANG_SYSTEM).apply(); }

    public String getThinkingLevel() { return prefs.getString(KEY_THINKING_LEVEL, OpenAiClient.THINKING_DEFAULT); }
    public void setThinkingLevel(String level) { prefs.edit().putString(KEY_THINKING_LEVEL, level != null ? level : OpenAiClient.THINKING_DEFAULT).apply(); }

    public boolean isChipsVisible() { return prefs.getBoolean(KEY_CHIPS_VISIBLE, true); }
    public void setChipsVisible(boolean visible) { prefs.edit().putBoolean(KEY_CHIPS_VISIBLE, visible).apply(); }

    public int getSandboxLevel() {
        return clamp(prefs.getInt(KEY_SANDBOX_LEVEL, com.anydroid.ai.exec.SandboxPolicy.LEVEL_ADMIN), 0, 3);
    }
    public void setSandboxLevel(int level) {
        prefs.edit().putInt(KEY_SANDBOX_LEVEL, clamp(level, 0, 3)).apply();
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }
}
