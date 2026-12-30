package com.anydroid.ai.ui;

import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.os.Build;
import com.anydroid.ai.storage.ProfileStore;
import java.util.Locale;

public final class LocaleHelper {
    private LocaleHelper() {}

    public static Context wrap(Context base) {
        if (base == null) return null;
        String lang = new ProfileStore(base).getAppLanguage();
        if (ProfileStore.LANG_SYSTEM.equals(lang) || lang == null || lang.isEmpty()) {
            return base;
        }
        Locale locale = ProfileStore.LANG_ZH.equals(lang) ? Locale.SIMPLIFIED_CHINESE : Locale.ENGLISH;
        Locale.setDefault(locale);
        Resources res = base.getResources();
        Configuration config = new Configuration(res.getConfiguration());
        if (Build.VERSION.SDK_INT >= 17) {
            config.setLocale(locale);
            return base.createConfigurationContext(config);
        } else {
            config.locale = locale;
            res.updateConfiguration(config, res.getDisplayMetrics());
            return base;
        }
    }
}
