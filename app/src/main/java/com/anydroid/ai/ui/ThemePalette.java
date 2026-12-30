package com.anydroid.ai.ui;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import com.anydroid.ai.storage.ProfileStore;

public final class ThemePalette {
    public final int bgMain;
    public final int bgBar;
    public final int bgStrip;
    public final int bgInput;
    public final int bgPill;
    public final int bgBubbleUser;
    public final int bgBubbleAi;
    public final int bgCardTool;
    public final int bgCodeBlock;
    public final int bgStopBtn;
    public final int divider;
    public final int border;
    public final int textPrimary;
    public final int textMuted;
    public final int textCode;
    public final int accent;
    public final int green;
    public final int red;
    public final int amber;
    public final boolean isLight;

    private ThemePalette(int bgMain, int bgBar, int bgStrip, int bgInput, int bgPill,
                         int bgBubbleUser, int bgBubbleAi, int bgCardTool, int bgCodeBlock,
                         int bgStopBtn, int divider, int border, int textPrimary, int textMuted,
                         int textCode, int accent, int green, int red, int amber, boolean isLight) {
        this.bgMain = bgMain;
        this.bgBar = bgBar;
        this.bgStrip = bgStrip;
        this.bgInput = bgInput;
        this.bgPill = bgPill;
        this.bgBubbleUser = bgBubbleUser;
        this.bgBubbleAi = bgBubbleAi;
        this.bgCardTool = bgCardTool;
        this.bgCodeBlock = bgCodeBlock;
        this.bgStopBtn = bgStopBtn;
        this.divider = divider;
        this.border = border;
        this.textPrimary = textPrimary;
        this.textMuted = textMuted;
        this.textCode = textCode;
        this.accent = accent;
        this.green = green;
        this.red = red;
        this.amber = amber;
        this.isLight = isLight;
    }

    public static final ThemePalette DARK = new ThemePalette(
            0xFF121418, 0xFF181C24, 0xFF151922, 0xFF1E2430, 0xFF222938,
            0xFF2B6EF3, 0xFF1D222D, 0xFF171C26, 0xFF0D1016, 0xFFD93B4E,
            0xFF262D3D, 0xFF2D3648, 0xFFEAECEF, 0xFF8E99AD, 0xFFD8E2F2,
            0xFF4C8DFF, 0xFF3DD598, 0xFFFF6B7A, 0xFFF7B955, false
    );

    public static final ThemePalette LIGHT = new ThemePalette(
            0xFFF4F6FA, 0xFFFFFFFF, 0xFFEDF1F7, 0xFFF0F3F8, 0xFFE8EEF6,
            0xFF2563EB, 0xFFFFFFFF, 0xFFECEFF5, 0xFFE2E8F0, 0xFFDC2626,
            0xFFD8E0EC, 0xFFCBD5E1, 0xFF1A2230, 0xFF607085, 0xFF1E293B,
            0xFF2563EB, 0xFF159E6A, 0xFFDC2626, 0xFFD97706, true
    );

    public static final ThemePalette OLED = new ThemePalette(
            0xFF000000, 0xFF080A0E, 0xFF05070A, 0xFF11151E, 0xFF151A24,
            0xFF2463E0, 0xFF10131B, 0xFF0C0F16, 0xFF06080C, 0xFFC83244,
            0xFF1D222E, 0xFF232A38, 0xFFF1F4F8, 0xFF7D889B, 0xFFD0DCF0,
            0xFF4C8DFF, 0xFF3DD598, 0xFFFF6B7A, 0xFFF7B955, false
    );

    public static ThemePalette of(String mode) {
        if (ProfileStore.THEME_LIGHT.equals(mode)) return LIGHT;
        if (ProfileStore.THEME_OLED.equals(mode)) return OLED;
        return DARK;
    }

    public static float bodySp(String fontScale) {
        if (ProfileStore.FONT_SMALL.equals(fontScale)) return 13.0f;
        if (ProfileStore.FONT_LARGE.equals(fontScale)) return 16.5f;
        return 14.5f;
    }

    public static GradientDrawable rounded(Context ctx, int fillColor, int strokeColor, float radiusDp) {
        float d = ctx.getResources().getDisplayMetrics().density;
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(fillColor);
        gd.setCornerRadius(radiusDp * d);
        if (strokeColor != 0) {
            gd.setStroke(Math.max(1, (int) (1 * d)), strokeColor);
        }
        return gd;
    }
}
