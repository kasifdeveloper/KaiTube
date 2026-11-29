package com.kaitube;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.os.Build;
import android.view.View;
import android.view.Window;

/**
 * Centralized design tokens & user preferences matching KaiTube UI Design:
 *  - 4 theme modes: Light, Dark (#0F0F12), OLED (#000000), System
 *  - 8 accent colors (Classic Red #FF2B3D default + 7 alternates)
 *  - Card corner radius, title text size, subtitle styling, gestures, playback & privacy prefs
 */
public final class ThemeManager {

    public static final int THEME_LIGHT = 0;
    public static final int THEME_DARK = 1;
    public static final int THEME_OLED = 2;
    public static final int THEME_SYSTEM = 3;

    public static final String[] THEME_NAMES = {"Light", "Dark", "OLED", "System"};

    public static final String[] ACCENT_NAMES = {
            "Classic red", "Ocean", "Emerald", "Royal", "Amber", "Cyan", "Rose", "Incognito"
    };
    public static final int[] ACCENT_COLORS = {
            0xFFFF2B3D, 0xFF1E88E5, 0xFF2E7D32, 0xFF8E24AA,
            0xFFF57C00, 0xFF00ACC1, 0xFFE91E63, 0xFF7C5CFF
    };

    private static final String PREFS = "kaitube_prefs";
    public static final String KEY_ONBOARDED = "onboarded";
    public static final String KEY_THEME = "theme_mode";
    public static final String KEY_ACCENT = "accent_index";
    public static final String KEY_CORNER_DP = "card_corner_dp";
    public static final String KEY_TITLE_SP = "title_text_sp";
    public static final String KEY_INCOGNITO = "incognito";
    public static final String KEY_BG_PLAY = "background_play";
    public static final String KEY_PIP = "pip_enabled";
    public static final String KEY_AUTOPLAY = "autoplay_next";
    public static final String KEY_DEFAULT_QUALITY = "default_quality";
    public static final String KEY_DEFAULT_SPEED = "default_speed";
    public static final String KEY_WIFI_ONLY_DL = "wifi_only_dl";
    public static final String KEY_LEARN_INTERESTS = "learn_interests";
    public static final String KEY_SUB_SIZE = "sub_font_sp";
    public static final String KEY_SUB_OPACITY = "sub_bg_opacity";
    public static final String KEY_GESTURE_SEEK = "gesture_double_tap";
    public static final String KEY_GESTURE_VOL = "gesture_volume";
    public static final String KEY_GESTURE_BRIGHT = "gesture_brightness";
    public static final String KEY_GESTURE_PINCH = "gesture_pinch";
    public static final String KEY_SLEEP_MIN = "sleep_timer_min";
    public static final String KEY_DECODER_MODE = "decoder_mode";
    public static final int DECODER_HW_PLUS = 0;
    public static final int DECODER_HW = 1;
    public static final int DECODER_SW = 2;
    public static final String[] DECODER_NAMES = {"HW+ (Hybrid)", "HW (Hardware)", "SW (Software)"};

    private ThemeManager() {
    }

    public static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static int getThemeMode(Context ctx) {
        return prefs(ctx).getInt(KEY_THEME, THEME_DARK);
    }

    public static boolean isLight(Context ctx) {
        int mode = getThemeMode(ctx);
        if (mode == THEME_LIGHT) {
            return true;
        }
        if (mode == THEME_SYSTEM) {
            int night = ctx.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
            return night != Configuration.UI_MODE_NIGHT_YES;
        }
        return false;
    }

    public static boolean isOled(Context ctx) {
        return getThemeMode(ctx) == THEME_OLED;
    }

    public static int bgColor(Context ctx) {
        if (isLight(ctx)) {
            return 0xFFFFFFFF;
        }
        return isOled(ctx) ? 0xFF000000 : 0xFF0F0F12;
    }

    public static int surfaceColor(Context ctx) {
        if (isLight(ctx)) {
            return 0xFFF3F3F7;
        }
        return isOled(ctx) ? 0xFF0E0E12 : 0xFF1A1A1F;
    }

    public static int surface2Color(Context ctx) {
        if (isLight(ctx)) {
            return 0xFFE8E8EE;
        }
        return isOled(ctx) ? 0xFF18181E : 0xFF242429;
    }

    public static int navBgColor(Context ctx) {
        if (isLight(ctx)) {
            return 0xEBFFFFFF;
        }
        return isOled(ctx) ? 0xEB0C0C10 : 0xE218181D;
    }

    public static int textPrimary(Context ctx) {
        return isLight(ctx) ? 0xFF0F0F12 : 0xFFF3F3F5;
    }

    public static int textMuted(Context ctx) {
        return isLight(ctx) ? 0xFF5F5F6B : 0xFF9C9CA6;
    }

    public static int lineColor(Context ctx) {
        return isLight(ctx) ? 0x16000000 : 0x18FFFFFF;
    }

    public static int accent(Context ctx) {
        if (isIncognito(ctx)) {
            return 0xFF8B5CF6;
        }
        int idx = prefs(ctx).getInt(KEY_ACCENT, 0);
        if (idx < 0 || idx >= ACCENT_COLORS.length) {
            idx = 0;
        }
        return ACCENT_COLORS[idx];
    }

    public static int getAccentIndex(Context ctx) {
        int idx = prefs(ctx).getInt(KEY_ACCENT, 0);
        return (idx < 0 || idx >= ACCENT_COLORS.length) ? 0 : idx;
    }

    public static int cardCornerDp(Context ctx) {
        return prefs(ctx).getInt(KEY_CORNER_DP, 14);
    }

    public static float titleTextSp(Context ctx) {
        return prefs(ctx).getFloat(KEY_TITLE_SP, 15f);
    }

    public static boolean isIncognito(Context ctx) {
        return prefs(ctx).getBoolean(KEY_INCOGNITO, false);
    }

    public static boolean isBgPlay(Context ctx) {
        return prefs(ctx).getBoolean(KEY_BG_PLAY, true);
    }

    public static boolean isPipEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_PIP, true);
    }

    public static boolean isAutoplay(Context ctx) {
        return prefs(ctx).getBoolean(KEY_AUTOPLAY, true);
    }

    public static boolean isWifiOnlyDownloads(Context ctx) {
        return prefs(ctx).getBoolean(KEY_WIFI_ONLY_DL, false);
    }

    public static int defaultQuality(Context ctx) {
        return prefs(ctx).getInt(KEY_DEFAULT_QUALITY, 1080);
    }

    public static float defaultSpeed(Context ctx) {
        return prefs(ctx).getFloat(KEY_DEFAULT_SPEED, 1.0f);
    }

    public static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | ((Math.max(0, Math.min(255, alpha))) << 24);
    }

    public static void styleWindow(Activity activity) {
        Window w = activity.getWindow();
        int bg = bgColor(activity);
        boolean light = isLight(activity);
        if (Build.VERSION.SDK_INT < 35) {
            @SuppressWarnings("deprecation")
            int s = Color.TRANSPARENT;
            w.setStatusBarColor(s);
            w.setNavigationBarColor(bg);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            w.setDecorFitsSystemWindows(false);
        }
        View decor = w.getDecorView();
        decor.setBackgroundColor(bg);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            @SuppressWarnings("deprecation")
            int vis = decor.getSystemUiVisibility();
            if (light) {
                vis |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            } else {
                vis &= ~(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
            }
            @SuppressWarnings("deprecation")
            int finalVis = vis;
            decor.setSystemUiVisibility(finalVis);
        }
    }

    public static int chipActiveBg(Context ctx) {
        return isLight(ctx) ? 0xFF0F0F12 : 0xFFF3F3F5;
    }

    public static int chipActiveText(Context ctx) {
        return isLight(ctx) ? 0xFFFFFFFF : 0xFF0B0B0E;
    }

    public static String getInterests(Context ctx) {
        return prefs(ctx).getString("interests", "");
    }

    public static int defaultQualityHeight(Context ctx) {
        return defaultQuality(ctx);
    }

    public static boolean isBackgroundPlayEnabled(Context ctx) {
        return isBgPlay(ctx);
    }

    public static boolean isOnboardingDone(Context ctx) {
        return prefs(ctx).getBoolean(KEY_ONBOARDED, false);
    }

    public static int getDecoderMode(Context ctx) {
        int m = prefs(ctx).getInt(KEY_DECODER_MODE, DECODER_HW_PLUS);
        return (m < 0 || m > 2) ? DECODER_HW_PLUS : m;
    }

    public static void setDecoderMode(Context ctx, int mode) {
        prefs(ctx).edit().putInt(KEY_DECODER_MODE, mode).apply();
    }

}
