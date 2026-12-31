package com.kaitube;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;

import java.io.File;

/**
 * Unified Player Theme Studio & Customization preferences for KaiTube Music.
 * All 10 V2 Player Themes inherit their colors 100% from KaiTube's active App Theme
 * (Dark/Light + Accent); only layout, geometry, animations, and visual design change.
 */
public final class MusicPlayerStylePrefs {

    private static final String PREFS = "kaitube_music_player_style_v2";
    public static final String WALLPAPER_FILENAME = "kaitube_custom_player_wallpaper.jpg";

    // ---- 11 Adaptive Player Themes (Classic Default + 10 V2 Designs) ----
    public static final String KEY_THEME = "player_theme_v3";
    public static final int THEME_CLASSIC = 0;   // 0 · Classic Default (Original KaiTube)
    public static final int THEME_BLOB = 1;      // 1 · Blob Neumorph
    public static final int THEME_CINE = 2;      // 2 · Cinematic Wave
    public static final int THEME_SPEC = 3;      // 3 · Spectrum Bars
    public static final int THEME_GLASS = 4;     // 4 · Gradient Glass
    public static final int THEME_ARC = 5;       // 5 · Arc Dial
    public static final int THEME_CARDS = 6;     // 6 · Card Stack
    public static final int THEME_SHEET = 7;     // 7 · Sheet + Waveform
    public static final int THEME_STAGE = 8;     // 8 · Lyric Stage
    public static final int THEME_SLEEVE = 9;    // 9 · Vinyl Disc
    public static final int THEME_BENTO = 10;    // 10 · Bento Grid
    public static final int THEME_RETRO = 11;    // 11 · Retro Party (RGB Neon)

    public static final String[] THEME_NAMES = {
            "Classic Default",
            "Blob Neumorph",
            "Cinematic Wave",
            "Spectrum Bars",
            "Gradient Glass",
            "Arc Dial",
            "Card Stack",
            "Sheet + Wave",
            "Lyric Stage",
            "Vinyl Disc",
            "Bento Grid",
            "Studio Lighting"
    };

    public static final String[] THEME_DESCS = {
            "Original KaiTube player with dynamic ambient glow",
            "Organic soft-framed art & tactile pills",
            "Wide hero art & live lyrics preview",
            "Audio-reactive bottom spectrum waves",
            "Frosted glass panels & rounded artwork",
            "Circular art with semicircular arc dial",
            "3-card depth carousel with queue peek",
            "Floating art over curved sheet panel",
            "Giant live 3-line lyrics stage",
            "Spinning grooved vinyl record with art inside",
            "Modular Bento cards & squircle play",
            "Glowing multi-color RGB neon party vibes"
    };

    // ---- 7-Style Custom SeekBar Suite (always uses App Theme Accent + Round Premium Thumb) ----
    public static final String KEY_SEEKBAR = "seekbar_style_v2";
    public static final int SEEKBAR_THEME_DEFAULT = 0;
    public static final int SEEKBAR_MINIMAL = 1;
    public static final int SEEKBAR_GENTLE_WAVE = 2;
    public static final int SEEKBAR_HEARTBEAT = 3;
    public static final int SEEKBAR_WATER = 4;
    public static final int SEEKBAR_SONG_WAVES = 5;
    public static final int SEEKBAR_CAPSULE_EQ = 6;
    public static final int SEEKBAR_NEON_GLOW = 7;
    public static final int SEEKBAR_RETRO_RGB = 8;
    public static final int SEEKBAR_HEARTBEAT_SOLID = 9;

    public static final String[] SEEKBAR_LABELS = {
            "Theme Default",
            "Clean Minimal",
            "Gentle Wave",
            "Heartbeat (ECG)",
            "Liquid Water",
            "Live Song Waves",
            "Capsule EQ",
            "Neon Glow Rail",
            "Studio Heartbeat",
            "Heartbeat Minimal"
    };
    public static final String[] SEEKBAR_DESCS = {
            "Matches active player theme",
            "Sleek accent rail with round knob",
            "Smooth high-wavelength flowing curve",
            "Glowing P-QRS-T heartbeat pulse graph",
            "Dual-layer rippling liquid wave",
            "Edgeless sound bars dancing to live audio",
            "Edgeless stacked LED equalizer columns",
            "Slim glowing accent beam",
            "Edgeless multi-color RGB neon party wave",
            "Solid minimalist P-QRS-T heartbeat, zero glow or fade"
    };

    public static final String KEY_AUTO_MOOD_THEME = "auto_mood_theme_enabled";
    public static final String KEY_DYNAMIC_SONG_ACCENT = "dynamic_song_accent_enabled";
    public static final String KEY_LOCKSCREEN_LYRICS = "lockscreen_live_lyrics_enabled";

    // ---- 6-Style Play/Pause Button Studio ----
    public static final String KEY_PLAY_BTN_STYLE = "play_btn_style_v1";
    public static final int PLAY_BTN_THEME_DEFAULT = 0;
    public static final int PLAY_BTN_CIRCLE = 1;
    public static final int PLAY_BTN_SQUIRCLE = 2;
    public static final int PLAY_BTN_CAPSULE = 3;
    public static final int PLAY_BTN_HALO = 4;
    public static final int PLAY_BTN_GLASS = 5;

    public static final String[] PLAY_BTN_LABELS = {
            "Theme Default",
            "Classic Circle",
            "Soft Squircle",
            "Wide Capsule",
            "Halo Ring",
            "Frosted Glass"
    };

    // ---- Background Mode ----
    public static final String KEY_BG_MODE = "bg_mode";
    public static final int BG_APP_THEME = 0;
    public static final int BG_AMBIENT_GLOW = 1;
    public static final int BG_CUSTOM_WALLPAPER = 2;

    public static final String[] BG_MODE_LABELS = {
            "App Theme Canvas", "Ambient Artwork Glow", "Custom Gallery Wallpaper"
    };
    public static final String[] BG_MODE_DESCS = {
            "Clean solid canvas from your App Theme",
            "Soft tint extracted from album art over App Theme",
            "Your own HD photo with custom zoom, blur & dim"
    };

    // ---- Custom Gallery Wallpaper Parameters ----
    public static final String KEY_WP_ZOOM = "wp_zoom";         // 1.0f .. 3.0f
    public static final String KEY_WP_PAN_X = "wp_pan_x";       // -0.5f .. 0.5f
    public static final String KEY_WP_PAN_Y = "wp_pan_y";       // -0.5f .. 0.5f
    public static final String KEY_WP_BLUR = "wp_blur";         // 0 .. 100
    public static final String KEY_WP_DIM = "wp_dim";           // 0 .. 85

    // ---- Tap-to-Zoom High-Quality Live Video Background ----
    public static final String KEY_VIDEO_TAP_BG = "video_tap_bg_enabled";
    public static final String KEY_VIDEO_BG_HQ = "video_bg_hq_prefer";
    public static final String KEY_VIDEO_BG_DIM = "video_bg_dim"; // 15 .. 80
    public static final String KEY_FS_ASPECT = "fs_video_aspect";
    public static final int FS_ASPECT_FIT = 0;
    public static final int FS_ASPECT_FILL = 1;
    public static final int FS_ASPECT_STRETCH = 2;
    public static final int FS_ASPECT_16_9 = 3;
    public static final String[] FS_ASPECT_LABELS = { "Fit", "Fill", "Stretch", "16:9" };

    // ---- Lyrics Style ----
    public static final String KEY_LYRICS = "lyrics_style";
    public static final int LYRICS_STANDARD = 0;
    public static final int LYRICS_KARAOKE = 1;
    public static final int LYRICS_COMPACT = 2;

    public static final String[] LYRICS_LABELS = {
            "Standard Synced", "Large Karaoke", "Minimal Compact"
    };
    public static final String[] LYRICS_DESCS = {
            "Balanced synced lyrics with smooth scroll",
            "Bold centered large karaoke lyrics",
            "Compact left-aligned dense lyrics view"
    };

    // ---- Compatibility constants for gradual transition in Phases B-D ----
    public static final int LAYOUT_CLASSIC = 0;
    public static final int LAYOUT_FULL_BLEED = 1;
    public static final int LAYOUT_MINIMAL = 2;
    public static final int LAYOUT_VINYL = 3;
    public static final int WALLPAPER_AMBIENT = 0;
    public static final int WALLPAPER_BLURRED = 1;
    public static final int WALLPAPER_AMOLED = 2;
    public static final int WALLPAPER_VIDEO_BG = 3;
    public static final int DOCK_GLASS_PILL = 0;
    public static final int DOCK_MINIMAL_BAR = 1;
    public static final int DOCK_CARD_DOCK = 2;

    private MusicPlayerStylePrefs() {}

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static int getTheme(Context ctx) {
        return clamp(prefs(ctx).getInt(KEY_THEME, THEME_CLASSIC), 0, THEME_NAMES.length - 1);
    }

    public static void setTheme(Context ctx, int theme) {
        prefs(ctx).edit().putInt(KEY_THEME, clamp(theme, 0, THEME_NAMES.length - 1)).apply();
    }

    public static int getSeekBarStyle(Context ctx) {
        return clamp(prefs(ctx).getInt(KEY_SEEKBAR, SEEKBAR_THEME_DEFAULT), 0, SEEKBAR_LABELS.length - 1);
    }

    public static void setSeekBarStyle(Context ctx, int val) {
        prefs(ctx).edit().putInt(KEY_SEEKBAR, clamp(val, 0, SEEKBAR_LABELS.length - 1)).apply();
    }

    public static int getPlayBtnStyle(Context ctx) {
        return clamp(prefs(ctx).getInt(KEY_PLAY_BTN_STYLE, PLAY_BTN_THEME_DEFAULT), 0, PLAY_BTN_LABELS.length - 1);
    }

    public static void setPlayBtnStyle(Context ctx, int val) {
        prefs(ctx).edit().putInt(KEY_PLAY_BTN_STYLE, clamp(val, 0, PLAY_BTN_LABELS.length - 1)).apply();
    }

/**
     * Builds the Play/Pause button background drawable for both live player & Theme Studio previews.
 */
    public static Drawable buildPlayButtonDrawable(Context ctx, int style, int accent, boolean isLight) {
        if (style == PLAY_BTN_SQUIRCLE) {
            return UiKit.roundedRect(accent, UiKit.dp(ctx, 20), 0, 0);
        } else if (style == PLAY_BTN_CAPSULE) {
            return UiKit.roundedRect(accent, UiKit.dp(ctx, 29), 0, 0);
        } else if (style == PLAY_BTN_HALO) {
            GradientDrawable outer = new GradientDrawable();
            outer.setShape(GradientDrawable.OVAL);
            outer.setColor(Color.argb(isLight ? 42 : 52, Color.red(accent), Color.green(accent), Color.blue(accent)));
            outer.setStroke(UiKit.dp(ctx, 1.5f),
                    Color.argb(isLight ? 140 : 175, Color.red(accent), Color.green(accent), Color.blue(accent)));

            GradientDrawable inner = new GradientDrawable();
            inner.setShape(GradientDrawable.OVAL);
            inner.setColor(accent);

            LayerDrawable ld = new LayerDrawable(new Drawable[]{outer, inner});
            int inset = UiKit.dp(ctx, 6);
            ld.setLayerInset(1, inset, inset, inset, inset);
            return ld;
        } else if (style == PLAY_BTN_GLASS) {
            int topC = isLight
                    ? Color.argb(215, 255, 255, 255)
                    : Color.argb(58, Color.red(accent), Color.green(accent), Color.blue(accent));
            int botC = isLight
                    ? Color.argb(185, Color.red(accent) / 6 + 210, Color.green(accent) / 6 + 210, Color.blue(accent) / 6 + 210)
                    : Color.argb(32, 255, 255, 255);
            GradientDrawable gd = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{topC, botC});
            gd.setCornerRadius(UiKit.dp(ctx, 22));
            gd.setStroke(UiKit.dp(ctx, 1.5f), isLight
                    ? Color.argb(175, Color.red(accent), Color.green(accent), Color.blue(accent))
                    : Color.argb(165, 255, 255, 255));
            return gd;
    }
        return UiKit.circle(accent);
    }

/**
     * Resolves high-contrast Play/Pause icon color for a given button style.
 */
    public static int resolvePlayButtonIconColor(int style, int accent, int accentInk, boolean isLight) {
        if (style == PLAY_BTN_GLASS) {
            return isLight ? accent : Color.WHITE;
    }
        return accentInk;
    }

    public static int getBgMode(Context ctx) {
        int m = clamp(prefs(ctx).getInt(KEY_BG_MODE, BG_AMBIENT_GLOW), 0, BG_MODE_LABELS.length - 1);
        if (m == BG_CUSTOM_WALLPAPER && !hasCustomWallpaper(ctx)) return BG_AMBIENT_GLOW;
        return m;
    }

    public static int getFsAspectMode(Context ctx) {
        return clamp(prefs(ctx).getInt(KEY_FS_ASPECT, FS_ASPECT_FIT), 0, FS_ASPECT_LABELS.length - 1);
    }

    public static void setFsAspectMode(Context ctx, int mode) {
        prefs(ctx).edit().putInt(KEY_FS_ASPECT, clamp(mode, 0, FS_ASPECT_LABELS.length - 1)).apply();
    }

    public static void setBgMode(Context ctx, int mode) {
        prefs(ctx).edit().putInt(KEY_BG_MODE, clamp(mode, 0, BG_MODE_LABELS.length - 1)).apply();
    }

    public static File getWallpaperFile(Context ctx) {
        return new File(ctx.getApplicationContext().getFilesDir(), WALLPAPER_FILENAME);
    }

    public static boolean hasCustomWallpaper(Context ctx) {
        File f = getWallpaperFile(ctx);
        return f.exists() && f.length() > 1024;
    }

    public static void clearCustomWallpaper(Context ctx) {
        File f = getWallpaperFile(ctx);
        if (f.exists()) f.delete();
        prefs(ctx).edit()
                .putFloat(KEY_WP_ZOOM, 1.0f)
                .putFloat(KEY_WP_PAN_X, 0f)
                .putFloat(KEY_WP_PAN_Y, 0f)
                .putInt(KEY_WP_BLUR, 18)
                .putInt(KEY_WP_DIM, 45)
                .putInt(KEY_BG_MODE, BG_AMBIENT_GLOW)
                .apply();
    }

    public static float getWallpaperZoom(Context ctx) {
        return Math.max(1.0f, Math.min(3.0f, prefs(ctx).getFloat(KEY_WP_ZOOM, 1.0f)));
    }

    public static float getWallpaperPanX(Context ctx) {
        return Math.max(-0.5f, Math.min(0.5f, prefs(ctx).getFloat(KEY_WP_PAN_X, 0f)));
    }

    public static float getWallpaperPanY(Context ctx) {
        return Math.max(-0.5f, Math.min(0.5f, prefs(ctx).getFloat(KEY_WP_PAN_Y, 0f)));
    }

    public static int getWallpaperBlur(Context ctx) {
        return clamp(prefs(ctx).getInt(KEY_WP_BLUR, 18), 0, 100);
    }

    public static int getWallpaperDim(Context ctx) {
        return clamp(prefs(ctx).getInt(KEY_WP_DIM, 45), 0, 85);
    }

    public static void saveWallpaperEdits(Context ctx, float zoom, float panX, float panY, int blur, int dim) {
        prefs(ctx).edit()
                .putFloat(KEY_WP_ZOOM, Math.max(1.0f, Math.min(3.0f, zoom)))
                .putFloat(KEY_WP_PAN_X, Math.max(-0.5f, Math.min(0.5f, panX)))
                .putFloat(KEY_WP_PAN_Y, Math.max(-0.5f, Math.min(0.5f, panY)))
                .putInt(KEY_WP_BLUR, clamp(blur, 0, 100))
                .putInt(KEY_WP_DIM, clamp(dim, 0, 85))
                .putInt(KEY_BG_MODE, BG_CUSTOM_WALLPAPER)
                .apply();
    }

    public static boolean isAutoMoodThemeEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_AUTO_MOOD_THEME, false);
    }

    public static void setAutoMoodThemeEnabled(Context ctx, boolean enabled) {
        prefs(ctx).edit().putBoolean(KEY_AUTO_MOOD_THEME, enabled).apply();
    }

    public static boolean isDynamicSongAccentEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_DYNAMIC_SONG_ACCENT, false);
    }

    public static void setDynamicSongAccentEnabled(Context ctx, boolean enabled) {
        prefs(ctx).edit().putBoolean(KEY_DYNAMIC_SONG_ACCENT, enabled).apply();
    }

    public static boolean isLockScreenLyricsEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_LOCKSCREEN_LYRICS, true);
    }

    public static void setLockScreenLyricsEnabled(Context ctx, boolean enabled) {
        prefs(ctx).edit().putBoolean(KEY_LOCKSCREEN_LYRICS, enabled).apply();
    }

    public static boolean isVideoTapBgEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_VIDEO_TAP_BG, true);
    }

    public static void setVideoTapBgEnabled(Context ctx, boolean enabled) {
        prefs(ctx).edit().putBoolean(KEY_VIDEO_TAP_BG, enabled).apply();
    }

    public static boolean isVideoBgHqPreferred(Context ctx) {
        return prefs(ctx).getBoolean(KEY_VIDEO_BG_HQ, true);
    }

    public static void setVideoBgHqPreferred(Context ctx, boolean enabled) {
        prefs(ctx).edit().putBoolean(KEY_VIDEO_BG_HQ, enabled).apply();
    }

    public static int getVideoBgDim(Context ctx) {
        return clamp(prefs(ctx).getInt(KEY_VIDEO_BG_DIM, 48), 15, 80);
    }

    public static void setVideoBgDim(Context ctx, int dim) {
        prefs(ctx).edit().putInt(KEY_VIDEO_BG_DIM, clamp(dim, 15, 80)).apply();
    }

    public static int getLyricsStyle(Context ctx) {
        return clamp(prefs(ctx).getInt(KEY_LYRICS, LYRICS_STANDARD), 0, LYRICS_LABELS.length - 1);
    }

    public static void setLyricsStyle(Context ctx, int val) {
        prefs(ctx).edit().putInt(KEY_LYRICS, clamp(val, 0, LYRICS_LABELS.length - 1)).apply();
    }

    public static void resetDefaults(Context ctx) {
        clearCustomWallpaper(ctx);
        prefs(ctx).edit().clear().apply();
    }

    public static String summary(Context ctx) {
        String bg = BG_MODE_LABELS[getBgMode(ctx)];
        return THEME_NAMES[getTheme(ctx)] + " • " + bg;
    }

    // Compatibility getters for existing MusicPlayerActivity until Phase B-D swap
    public static int getLayout(Context ctx) { return LAYOUT_CLASSIC; }
    public static int getWallpaperStyle(Context ctx) { return WALLPAPER_AMBIENT; }
    public static int getDockStyle(Context ctx) { return DOCK_GLASS_PILL; }

/**
     * Loads the saved high-quality custom wallpaper safely within maxDim pixels.
 */
    public static Bitmap loadCustomWallpaperBitmap(Context ctx, int maxDim) {
        File f = getWallpaperFile(ctx);
        if (!f.exists() || f.length() < 1024) return null;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getAbsolutePath(), bounds);
            int sample = 1;
            int maxSide = Math.max(bounds.outWidth, bounds.outHeight);
            while (maxSide / sample > maxDim * 2) sample *= 2;
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
            return BitmapFactory.decodeFile(f.getAbsolutePath(), opts);
        } catch (Throwable t) {
            return null;
    }
    }

/**
     * Fast, zero-dependency smooth blur for any Android version (downscale + multi-pass box blur).
     * blurPercent: 0 (sharp original) to 100 (dreamy heavy blur).
 */
    public static Bitmap buildBlurredBitmap(Bitmap src, int blurPercent) {
        if (src == null || blurPercent <= 0) return src;
        try {
            float factor = Math.max(0.06f, 0.36f - (blurPercent / 100f) * 0.28f);
            int w = Math.max(24, Math.round(src.getWidth() * factor));
            int h = Math.max(24, Math.round(src.getHeight() * factor));
            Bitmap scaled = Bitmap.createScaledBitmap(src, w, h, true);
            int radius = Math.max(1, Math.min(18, Math.round((blurPercent / 100f) * 14f)));
            return fastBoxBlur(scaled, radius);
        } catch (Throwable t) {
            return src;
    }
    }

    private static Bitmap fastBoxBlur(Bitmap bmp, int radius) {
        int w = bmp.getWidth();
        int h = bmp.getHeight();
        int[] pix = new int[w * h];
        bmp.getPixels(pix, 0, w, 0, 0, w, h);
        int[] tmp = new int[w * h];

        int div = radius * 2 + 1;
        // 2 passes (horizontal + vertical) approximates a silky Gaussian blur
        for (int pass = 0; pass < 2; pass++) {
            for (int y = 0; y < h; y++) {
                int rSum = 0, gSum = 0, bSum = 0;
                int row = y * w;
                for (int i = -radius; i <= radius; i++) {
                    int c = pix[row + clamp(i, 0, w - 1)];
                    rSum += (c >> 16) & 0xFF;
                    gSum += (c >> 8) & 0xFF;
                    bSum += c & 0xFF;
    }
                for (int x = 0; x < w; x++) {
                    tmp[row + x] = 0xFF000000 | ((rSum / div) << 16) | ((gSum / div) << 8) | (bSum / div);
                    int add = pix[row + clamp(x + radius + 1, 0, w - 1)];
                    int rem = pix[row + clamp(x - radius, 0, w - 1)];
                    rSum += ((add >> 16) & 0xFF) - ((rem >> 16) & 0xFF);
                    gSum += ((add >> 8) & 0xFF) - ((rem >> 8) & 0xFF);
                    bSum += (add & 0xFF) - (rem & 0xFF);
    }
    }
                for (int x = 0; x < w; x++) {
                int rSum = 0, gSum = 0, bSum = 0;
                for (int i = -radius; i <= radius; i++) {
                    int c = tmp[clamp(i, 0, h - 1) * w + x];
                    rSum += (c >> 16) & 0xFF;
                    gSum += (c >> 8) & 0xFF;
                    bSum += c & 0xFF;
    }
            for (int y = 0; y < h; y++) {
                    pix[y * w + x] = 0xFF000000 | ((rSum / div) << 16) | ((gSum / div) << 8) | (bSum / div);
                    int add = tmp[clamp(y + radius + 1, 0, h - 1) * w + x];
                    int rem = tmp[clamp(y - radius, 0, h - 1) * w + x];
                    rSum += ((add >> 16) & 0xFF) - ((rem >> 16) & 0xFF);
                    gSum += ((add >> 8) & 0xFF) - ((rem >> 8) & 0xFF);
                    bSum += (add & 0xFF) - (rem & 0xFF);
    }
    }
    }
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        out.setPixels(pix, 0, w, 0, 0, w, h);
        return out;
    }


    // ==================== HINDI & ENGLISH LYRICS FONTS ====================
    public static final String KEY_LYRICS_FONT = "lyrics_font_style";
    public static final int LYRICS_FONT_DEFAULT = 0;        // App Default
    public static final int LYRICS_FONT_DEVANAGARI_SERIF = 1; // Kavya Serif (Hindi + English)
    public static final int LYRICS_FONT_EDITORIAL_ITALIC = 2; // Poetic Italic (English + Hindi)
    public static final int LYRICS_FONT_MODERN_SANS = 3;    // Modern Clean Sans
    public static final int LYRICS_FONT_AIRY_LIGHT = 4;     // Airy Light
    public static final int LYRICS_FONT_STAGE_CONDENSED = 5;// Concert Condensed
    public static final int LYRICS_FONT_STUDIO_MONO = 6;    // Studio Typewriter
    public static final int LYRICS_FONT_CASUAL_SCRIPT = 7;  // Soft Casual

    public static final String[] LYRICS_FONT_NAMES = {
            "App Default",
            "Kavya Serif",
            "Poetic Italic",
            "Modern Sans",
            "Airy Light",
            "Concert Condensed",
            "Studio Mono",
            "Soft Casual"
    };

    public static final String[] LYRICS_FONT_LANGS = {
            "EN / HI",
            "Hindi + EN",
            "EN + Hindi",
            "EN / HI",
            "Hindi + EN",
            "Stage",
            "Retro",
            "Expressive"
    };

    public static int getLyricsFont(Context ctx) {
        int v = prefs(ctx).getInt(KEY_LYRICS_FONT, LYRICS_FONT_DEFAULT);
        return (v < 0 || v >= LYRICS_FONT_NAMES.length) ? LYRICS_FONT_DEFAULT : v;
    }

    public static void setLyricsFont(Context ctx, int fontId) {
        int clamped = (fontId < 0 || fontId >= LYRICS_FONT_NAMES.length) ? LYRICS_FONT_DEFAULT : fontId;
        prefs(ctx).edit().putInt(KEY_LYRICS_FONT, clamped).apply();
    }

    public static String getLyricsFontName(Context ctx) {
        return LYRICS_FONT_NAMES[getLyricsFont(ctx)];
    }

    public static Typeface resolveLyricsTypeface(Context ctx, int fontId, boolean bold) {
        int st = bold ? Typeface.BOLD : Typeface.NORMAL;
        switch (fontId) {
            case LYRICS_FONT_DEVANAGARI_SERIF:
                return Typeface.create(Typeface.SERIF, st);
            case LYRICS_FONT_EDITORIAL_ITALIC:
                return Typeface.create(Typeface.SERIF, bold ? Typeface.BOLD_ITALIC : Typeface.ITALIC);
            case LYRICS_FONT_MODERN_SANS:
                return Typeface.create("sans-serif-medium", st);
            case LYRICS_FONT_AIRY_LIGHT:
                return Typeface.create("sans-serif-light", st);
            case LYRICS_FONT_STAGE_CONDENSED:
                return Typeface.create("sans-serif-condensed", st);
            case LYRICS_FONT_STUDIO_MONO:
                return Typeface.create(Typeface.MONOSPACE, st);
            case LYRICS_FONT_CASUAL_SCRIPT:
                return Typeface.create("casual", st);
            case LYRICS_FONT_DEFAULT:
            default:
                return bold ? UiKit.fontBold(ctx) : UiKit.fontSemiBold(ctx);
    }
    }

    public static Typeface getActiveLyricsTypeface(Context ctx, boolean bold) {
        return resolveLyricsTypeface(ctx, getLyricsFont(ctx), bold);
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }
    }
