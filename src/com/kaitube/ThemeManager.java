package com.kaitube;

import android.app.Activity;
import android.app.WallpaperColors;
import android.app.WallpaperManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Color;
import android.os.Build;
import android.view.View;
import android.view.Window;

/**
 * Centralized design tokens & user preferences for KaiTube:
 *  - 5 theme modes: Light (Beta), Dark (#0F0F12), OLED (#000000), System, Adaptive (Wallpaper / Material You)
 *  - 8 accent colors (Classic Red #FF2B3D default + 7 alternates) + live wallpaper accent in Adaptive mode
 *  - Card corner radius, title text size, subtitle styling, gestures, playback & privacy prefs
 */
public final class ThemeManager {

    public static final int THEME_LIGHT = 0;
    public static final int THEME_DARK = 1;
    public static final int THEME_OLED = 2;
    public static final int THEME_SYSTEM = 3;
    public static final int THEME_ADAPTIVE = 4;

    public static final String[] THEME_NAMES = {"Light (Beta)", "Dark", "OLED", "System", "Adaptive"};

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
    public static final String KEY_DYNAMIC_ICON = "dynamic_launcher_icon";
    public static final int DECODER_HW_PLUS = 0;
    public static final int DECODER_HW = 1;
    public static final int DECODER_SW = 2;
    public static final String[] DECODER_NAMES = {"HW+ (Hybrid)", "HW (Hardware)", "SW (Software)"};

    private static int cachedWallpaperAccent = 0;
    private static int cachedWallpaperSeed = 0;
    private static boolean cachedWallpaperLight = false;
    private static long cachedWallpaperTs = 0L;

    private ThemeManager() {
    }

    public static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static int getThemeMode(Context ctx) {
        int m = prefs(ctx).getInt(KEY_THEME, THEME_DARK);
        if (m < 0 || m >= THEME_NAMES.length) return THEME_DARK;
        return m;
    }

    public static boolean isAdaptive(Context ctx) {
        return getThemeMode(ctx) == THEME_ADAPTIVE;
    }

    public static boolean isLight(Context ctx) {
        int mode = getThemeMode(ctx);
        if (mode == THEME_LIGHT) {
            return true;
    }
        if (mode == THEME_SYSTEM || mode == THEME_ADAPTIVE) {
            int night = ctx.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
            return night != Configuration.UI_MODE_NIGHT_YES;
    }
        return false;
    }

    public static boolean isOled(Context ctx) {
        return getThemeMode(ctx) == THEME_OLED;
    }

    private static void refreshWallpaperPalette(Context ctx) {
        long now = System.currentTimeMillis();
        boolean light = isLight(ctx);
        if (cachedWallpaperAccent != 0 && cachedWallpaperSeed != 0
                && cachedWallpaperLight == light && (now - cachedWallpaperTs) < 60_000L) {
            return;
    }
        int resolvedAccent = 0;
        int resolvedSeed = 0;
        if (Build.VERSION.SDK_INT >= 31) {
            try {
                resolvedAccent = ctx.getResources().getColor(
                        light ? android.R.color.system_accent1_600 : android.R.color.system_accent1_300,
                        ctx.getTheme());
                resolvedSeed = ctx.getResources().getColor(
                        android.R.color.system_accent1_500, ctx.getTheme());
            } catch (Throwable ignored) {
    }
    }
        if (resolvedAccent == 0 || resolvedSeed == 0) {
            try {
                WallpaperManager wm = WallpaperManager.getInstance(ctx);
                if (wm != null) {
                    WallpaperColors wc = wm.getWallpaperColors(WallpaperManager.FLAG_SYSTEM);
                    if (wc != null && wc.getPrimaryColor() != null) {
                        int argb = wc.getPrimaryColor().toArgb();
                        if (resolvedAccent == 0) resolvedAccent = argb;
                        if (resolvedSeed == 0) resolvedSeed = argb;
    }
    }
            } catch (Throwable ignored) {
    }
    }
        if (resolvedAccent == 0) resolvedAccent = 0xFF5B8CFF;
        if (resolvedSeed == 0) resolvedSeed = resolvedAccent;

        // Optimize Adaptive Dark Mode accent so it stays vibrant & crisp (never muddy or chalky)
        if (!light) {
            float[] hsv = new float[3];
            Color.colorToHSV(resolvedAccent | 0xFF000000, hsv);
            if (hsv[1] > 0.08f) {
                hsv[1] = Math.max(0.42f, Math.min(0.76f, hsv[1] * 1.18f));
    }
            hsv[2] = Math.max(0.84f, Math.min(0.96f, hsv[2]));
            resolvedAccent = Color.HSVToColor(hsv);
    }

        cachedWallpaperAccent = (resolvedAccent | 0xFF000000);
        cachedWallpaperSeed = (resolvedSeed | 0xFF000000);
        cachedWallpaperLight = light;
        cachedWallpaperTs = now;
    }

    public static int adaptiveWallpaperAccent(Context ctx) {
        refreshWallpaperPalette(ctx);
        return cachedWallpaperAccent;
    }

    private static int adaptiveWallpaperSeed(Context ctx) {
        refreshWallpaperPalette(ctx);
        return cachedWallpaperSeed;
    }

    private static int blend(int base, int tint, float ratio) {
        float inv = 1f - ratio;
        int r = (int) (Color.red(base) * inv + Color.red(tint) * ratio);
        int g = (int) (Color.green(base) * inv + Color.green(tint) * ratio);
        int b = (int) (Color.blue(base) * inv + Color.blue(tint) * ratio);
        return Color.rgb(Math.max(0, Math.min(255, r)),
                Math.max(0, Math.min(255, g)),
                Math.max(0, Math.min(255, b)));
    }

    public static int bgColor(Context ctx) {
        if (isAdaptive(ctx)) {
            if (isLight(ctx)) {
                int wall = adaptiveWallpaperAccent(ctx);
        if (Build.VERSION.SDK_INT >= 31) {
            try {
                        return ctx.getResources().getColor(android.R.color.system_neutral1_10, ctx.getTheme());
            } catch (Throwable ignored) {
    }
    }
                return blend(0xFFFDFDFF, wall, 0.05f);
    }
            // Deep obsidian canvas gently infused with wallpaper seed (never muddy gray)
            return blend(0xFF0A0B0E, adaptiveWallpaperSeed(ctx), 0.065f);
    }
            if (isLight(ctx)) {
            return 0xFFFFFFFF;
    }
        return isOled(ctx) ? 0xFF000000 : 0xFF0F0F12;
    }

    public static int surfaceColor(Context ctx) {
        if (isAdaptive(ctx)) {
            if (isLight(ctx)) {
                int wall = adaptiveWallpaperAccent(ctx);
        if (Build.VERSION.SDK_INT >= 31) {
            try {
                        return ctx.getResources().getColor(android.R.color.system_neutral1_50, ctx.getTheme());
            } catch (Throwable ignored) {
    }
    }
                return blend(0xFFF3F4F9, wall, 0.08f);
    }
            // Sleek elevated tonal card surface with clear contrast over bgColor
            return blend(0xFF13151B, adaptiveWallpaperSeed(ctx), 0.105f);
    }
            if (isLight(ctx)) {
            return 0xFFF3F3F7;
    }
        return isOled(ctx) ? 0xFF0E0E12 : 0xFF1A1A1F;
    }

    /** Alternate surface used by selectable chips (alias of surface2Color). */
    public static int surfaceAltColor(Context ctx) {
        return surface2Color(ctx);
    }

    public static int surface2Color(Context ctx) {
        if (isAdaptive(ctx)) {
            if (isLight(ctx)) {
                int wall = adaptiveWallpaperAccent(ctx);
        if (Build.VERSION.SDK_INT >= 31) {
            try {
                        return ctx.getResources().getColor(android.R.color.system_neutral2_100, ctx.getTheme());
            } catch (Throwable ignored) {
    }
    }
                return blend(0xFFE7E9F2, wall, 0.11f);
    }
            // Crisp interactive pill/chip surface in Adaptive Dark
            return blend(0xFF1D202A, adaptiveWallpaperSeed(ctx), 0.145f);
    }
            if (isLight(ctx)) {
            return 0xFFE8E8EE;
    }
        return isOled(ctx) ? 0xFF18181E : 0xFF242429;
    }

    public static int navBgColor(Context ctx) {
        if (isAdaptive(ctx)) {
            if (isLight(ctx)) {
                return withAlpha(surfaceColor(ctx), 242);
    }
            return withAlpha(blend(0xFF12141A, adaptiveWallpaperSeed(ctx), 0.13f), 238);
    }
            if (isLight(ctx)) {
            return 0xF2FFFFFF;
    }
        return isOled(ctx) ? 0xEB0C0C10 : 0xE218181D;
    }

    public static int miniPlayerBg(Context ctx) {
        if (isAdaptive(ctx)) {
            if (isLight(ctx)) return surfaceColor(ctx);
            return blend(0xFF111319, adaptiveWallpaperSeed(ctx), 0.11f);
    }
            if (isLight(ctx)) {
            return 0xFFF6F6FA;
    }
        return isOled(ctx) ? 0xFF0A0A0D : 0xFF141418;
    }

    public static int selectionBorderColor(Context ctx) {
        return isLight(ctx) ? 0xFF0F0F12 : 0xFFFFFFFF;
    }

    public static int onAccentColor(Context ctx) {
        int acc = accent(ctx);
        double lum = (0.299 * Color.red(acc) + 0.587 * Color.green(acc) + 0.114 * Color.blue(acc)) / 255.0;
        return lum > 0.64 ? 0xFF0B0C10 : 0xFFFFFFFF;
    }

    public static int textPrimary(Context ctx) {
        if (isAdaptive(ctx) && !isLight(ctx)) {
            return blend(0xFFF3F4F8, adaptiveWallpaperSeed(ctx), 0.05f);
    }
        return isLight(ctx) ? 0xFF0F0F12 : 0xFFF3F3F5;
    }

    public static int textMuted(Context ctx) {
        if (isAdaptive(ctx) && !isLight(ctx)) {
            return blend(0xFF9E9FA9, adaptiveWallpaperSeed(ctx), 0.14f);
    }
        return isLight(ctx) ? 0xFF5A5A68 : 0xFF9C9CA6;
    }

    public static int lineColor(Context ctx) {
        if (isAdaptive(ctx) && !isLight(ctx)) {
            return withAlpha(blend(0xFFFFFFFF, adaptiveWallpaperSeed(ctx), 0.28f), 28);
    }
        return isLight(ctx) ? 0x1A000000 : 0x18FFFFFF;
    }

    public static int accent(Context ctx) {
        if (isIncognito(ctx)) {
            return 0xFF8B5CF6;
    }
        if (isAdaptive(ctx)) {
            return adaptiveWallpaperAccent(ctx);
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
        styleWindowInternal(activity, isLight(activity));
    }

/**
     * PlayerActivity always has a pitch-black video stage under the top status bar,
     * so status bar icons must ALWAYS stay white even when Light (Beta) theme is active.
 */
    public static void stylePlayerWindow(Activity activity) {
        styleWindowInternal(activity, false);
    }

    public static void styleWindowWithStatusBar(Activity activity, boolean lightStatusBar) {
        styleWindowInternal(activity, lightStatusBar);
    }

    private static void styleWindowInternal(Activity activity, boolean lightStatusBar) {
        Window w = activity.getWindow();
        int bg = bgColor(activity);
        boolean lightNav = isLight(activity);
        if (Build.VERSION.SDK_INT < 35) {
            @SuppressWarnings("deprecation")
            int s = Color.TRANSPARENT;
            w.setStatusBarColor(s);
            w.setNavigationBarColor(bg);
    }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            w.setDecorFitsSystemWindows(false);
            try {
                android.view.WindowInsetsController ctrl = w.getInsetsController();
                if (ctrl != null) {
                    int mask = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                            | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                    int val = (lightStatusBar ? android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS : 0)
                            | (lightNav ? android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS : 0);
                    ctrl.setSystemBarsAppearance(val, mask);
    }
            } catch (Throwable ignored) {
    }
    }
        View decor = w.getDecorView();
        decor.setBackgroundColor(bg);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            @SuppressWarnings("deprecation")
            int vis = decor.getSystemUiVisibility();
            if (lightStatusBar) {
                vis |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            } else {
                vis &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
    }
            if (lightNav) {
                vis |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            } else {
                vis &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
    }
            @SuppressWarnings("deprecation")
            int finalVis = vis;
            decor.setSystemUiVisibility(finalVis);
    }
    }

    public static int chipActiveBg(Context ctx) {
        if (isAdaptive(ctx) && !isLight(ctx)) {
            return blend(0xFFF3F5FB, adaptiveWallpaperSeed(ctx), 0.08f);
    }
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

    // ==================== GLOBAL APP SYSTEM FONTS ====================
    public static final String KEY_APP_FONT = "app_font_style";
    public static final int FONT_INTER = 0;         // KaiTube Default (Inter)
    public static final int FONT_SYSTEM = 1;        // System Default (Roboto / OEM)
    public static final int FONT_CLASSIC_SERIF = 2; // Classic Serif
    public static final int FONT_TECH_MONO = 3;     // Tech Monospace
    public static final int FONT_CLEAN_LIGHT = 4;   // Clean Light Sans
    public static final int FONT_CONDENSED = 5;     // Bold Condensed

    public static final String[] APP_FONT_NAMES = {
            "KaiTube Inter",
            "System Default",
            "Classic Serif",
            "Tech Mono",
            "Clean Light",
            "Condensed Pro"
    };

    public static int getAppFont(Context ctx) {
        int v = prefs(ctx).getInt(KEY_APP_FONT, FONT_INTER);
        return (v < 0 || v >= APP_FONT_NAMES.length) ? FONT_INTER : v;
    }

    public static void setAppFont(Context ctx, int fontId) {
        int clamped = (fontId < 0 || fontId >= APP_FONT_NAMES.length) ? FONT_INTER : fontId;
        prefs(ctx).edit().putInt(KEY_APP_FONT, clamped).apply();
        UiKit.invalidateFontCache();
    }

    public static String getAppFontName(Context ctx) {
        return APP_FONT_NAMES[getAppFont(ctx)];
    }

    // ==================== DYNAMIC LAUNCHER ICON & REDUCE ANIMATIONS ====================
    private static final String[] LAUNCHER_ALIASES = {
            "com.kaitube.LauncherRed",
            "com.kaitube.LauncherOcean",
            "com.kaitube.LauncherEmerald",
            "com.kaitube.LauncherRoyal",
            "com.kaitube.LauncherAmber",
            "com.kaitube.LauncherCyan",
            "com.kaitube.LauncherRose",
            "com.kaitube.LauncherIncognito",
            "com.kaitube.LauncherAdaptive"
    };

    public static boolean isDynamicLauncherIconEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_DYNAMIC_ICON, true);
    }

    public static void setDynamicLauncherIconEnabled(Context ctx, boolean enabled) {
        prefs(ctx).edit().putBoolean(KEY_DYNAMIC_ICON, enabled).apply();
        syncLauncherIcon(ctx);
    }


/**
     * Switches the active home-screen launcher activity-alias to match the active theme/accent
     * (or Material You Adaptive wallpaper alias when Adaptive theme is active).
     * Enables the target alias before disabling others so the icon never disappears from launcher.
 */
    public static boolean isLauncherIconOutOfSync(Context ctx) {
        if (ctx == null) return false;
        try {
            Context appCtx = ctx.getApplicationContext();
            PackageManager pm = appCtx.getPackageManager();
            String pkg = appCtx.getPackageName();
            String target;
            if (!isDynamicLauncherIconEnabled(appCtx)) {
                target = LAUNCHER_ALIASES[0];
            } else if (isIncognito(appCtx)) {
                target = "com.kaitube.LauncherIncognito";
            } else if (isAdaptive(appCtx)) {
                target = "com.kaitube.LauncherAdaptive";
            } else {
                int idx = getAccentIndex(appCtx);
                target = (idx >= 0 && idx < 7) ? LAUNCHER_ALIASES[idx] : LAUNCHER_ALIASES[0];
            }
            int curState = pm.getComponentEnabledSetting(new ComponentName(pkg, target));
            boolean targetEnabled = (curState == PackageManager.COMPONENT_ENABLED_STATE_ENABLED)
                    || (curState == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && target.equals(LAUNCHER_ALIASES[0]));
            if (!targetEnabled) return true;
            for (String alias : LAUNCHER_ALIASES) {
                if (alias.equals(target)) continue;
                int st = pm.getComponentEnabledSetting(new ComponentName(pkg, alias));
                if (st == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                        || (st == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && alias.equals(LAUNCHER_ALIASES[0]))) {
                    return true;
                }
            }
            return false;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void syncLauncherIcon(Context ctx) {
        if (ctx == null) return;
            try {
            Context appCtx = ctx.getApplicationContext();
            PackageManager pm = appCtx.getPackageManager();
            String pkg = appCtx.getPackageName();
            String target;
            if (!isDynamicLauncherIconEnabled(appCtx)) {
                target = LAUNCHER_ALIASES[0];
            } else if (isIncognito(appCtx)) {
                target = "com.kaitube.LauncherIncognito";
            } else if (isAdaptive(appCtx)) {
                target = "com.kaitube.LauncherAdaptive";
            } else {
                int idx = getAccentIndex(appCtx);
                target = (idx >= 0 && idx < 7) ? LAUNCHER_ALIASES[idx] : LAUNCHER_ALIASES[0];
            }

            ComponentName targetCn = new ComponentName(pkg, target);
            int curState = pm.getComponentEnabledSetting(targetCn);
            boolean targetAlreadyEnabled = (curState == PackageManager.COMPONENT_ENABLED_STATE_ENABLED)
                    || (curState == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && target.equals(LAUNCHER_ALIASES[0]));

            boolean othersDisabled = true;
            for (String alias : LAUNCHER_ALIASES) {
                if (alias.equals(target)) continue;
                int st = pm.getComponentEnabledSetting(new ComponentName(pkg, alias));
                if (st == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                        || (st == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && alias.equals(LAUNCHER_ALIASES[0]))) {
                    othersDisabled = false;
                    break;
    }
    }
            if (targetAlreadyEnabled && othersDisabled) {
            return;
    }

            pm.setComponentEnabledSetting(targetCn,
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP);
            for (String alias : LAUNCHER_ALIASES) {
                if (alias.equals(target)) continue;
                pm.setComponentEnabledSetting(new ComponentName(pkg, alias),
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP);
    }
            } catch (Throwable ignored) {
    }
    }
    }
