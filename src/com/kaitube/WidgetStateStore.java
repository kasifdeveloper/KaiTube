package com.kaitube;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.List;

/**
 * Persists last-known track metadata, playback progress, 12-style responsive widget selection
 * (Style 0 Material You Expressive + 11 curated No-Thumbnail designs), and Adaptive Wallpaper preference.
 */
public final class WidgetStateStore {

    private static final String PREFS = "kaitube_widget_state_v4";
    private static final String KEY_VIDEO_ID = "video_id";
    private static final String KEY_TITLE = "title";
    private static final String KEY_ARTIST = "artist";
    private static final String KEY_THUMB = "thumb";
    private static final String KEY_IS_MUSIC = "is_music";
    private static final String KEY_IS_LIKED = "is_liked";
    private static final String KEY_REPEAT = "repeat_mode";
    private static final String KEY_PROGRESS = "progress";
    private static final String KEY_POS_MS = "pos_ms";
    private static final String KEY_DUR_MS = "dur_ms";
    private static final String KEY_STYLE = "widget_style";
    private static final String KEY_ADAPTIVE = "widget_adaptive_wallpaper";

    public static final int STYLE_MY_EXPRESSIVE    = 0;
    public static final int STYLE_NT01_BIG_TYPE    = 1;
    public static final int STYLE_NT03_WAVY_SEEK   = 2;
    public static final int STYLE_NT05_MEGA_PLAY   = 3;
    public static final int STYLE_NT06_CONTROL_PAD = 4;
    public static final int STYLE_NT07_PROG_PILL   = 5;
    public static final int STYLE_NT08_MOOD_CHIPS  = 6;
    public static final int STYLE_NT09_CLOCK_MUSIC = 7;
    public static final int STYLE_NT10_SEARCH_BAR  = 8;
    public static final int STYLE_NT12_VOLUME      = 9;
    public static final int STYLE_NT16_TIMELINE    = 10;
    public static final int STYLE_NT18_ARC         = 11;
    public static final int STYLE_COUNT            = 12;

    public static final class Snapshot {
        public String videoId = "";
        public String title = "KaiTube Music";
        public String artist = "KaiTube";
        public String thumbUrl = "";
        public boolean isMusic = true;
        public boolean isPlaying = false;
        public boolean isLiked = false;
        public boolean isShuffle = false;
        public int repeatMode = 0;
        public float progress = 0.0f;
        public long positionMs = 0L;
        public long durationMs = 0L;
        public int style = STYLE_MY_EXPRESSIVE;
        public boolean adaptiveWallpaper = true;
    }

    private WidgetStateStore() {}

    public static int getStyle(Context ctx) {
        if (ctx == null) return STYLE_MY_EXPRESSIVE;
        int s = ctx.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getInt(KEY_STYLE, STYLE_MY_EXPRESSIVE);
        return (s >= 0 && s < STYLE_COUNT) ? s : STYLE_MY_EXPRESSIVE;
    }

    public static void setStyle(Context ctx, int style) {
        if (ctx == null) return;
        int clamped = (style >= 0 && style < STYLE_COUNT) ? style : STYLE_MY_EXPRESSIVE;
        ctx.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putInt(KEY_STYLE, clamped)
                .apply();
    }

    public static boolean isAdaptiveWallpaper(Context ctx) {
        if (ctx == null) return true;
        return ctx.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEY_ADAPTIVE, true);
    }

    public static void setAdaptiveWallpaper(Context ctx, boolean enabled) {
        if (ctx == null) return;
        ctx.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_ADAPTIVE, enabled)
                .apply();
    }

    public static String getStyleName(int style) {
        switch (style) {
            case STYLE_NT01_BIG_TYPE:    return "NT 1 • Big Type";
            case STYLE_NT03_WAVY_SEEK:   return "NT 3 • Wavy Seek";
            case STYLE_NT05_MEGA_PLAY:   return "NT 5 • Mega Play";
            case STYLE_NT06_CONTROL_PAD: return "NT 6 • Control Pad";
            case STYLE_NT07_PROG_PILL:   return "NT 7 • Progress Pill";
            case STYLE_NT08_MOOD_CHIPS:  return "NT 8 • Mood Chips";
            case STYLE_NT09_CLOCK_MUSIC: return "NT 9 • Clock + Music";
            case STYLE_NT10_SEARCH_BAR:  return "NT 10 • Search Bar";
            case STYLE_NT12_VOLUME:      return "NT 12 • Volume Deck";
            case STYLE_NT16_TIMELINE:    return "NT 16 • Queue Timeline";
            case STYLE_NT18_ARC:         return "NT 18 • Arc Gauge";
            case STYLE_MY_EXPRESSIVE:
            default:                     return "Material You Expressive";
        }
    }

    public static String getStyleSummary(Context ctx) {
        int s = getStyle(ctx);
        return getStyleName(s) + (isAdaptiveWallpaper(ctx) ? " • Adaptive" : " • Signature");
    }

    public static void save(Context ctx, String videoId, String title, String artist,
                            String thumbUrl, boolean isMusic, boolean isLiked, int repeatMode) {
        save(ctx, videoId, title, artist, thumbUrl, isMusic, isLiked, repeatMode, -1f, -1L, -1L);
    }

    public static void save(Context ctx, String videoId, String title, String artist,
                            String thumbUrl, boolean isMusic, boolean isLiked, int repeatMode,
                            float progress) {
        save(ctx, videoId, title, artist, thumbUrl, isMusic, isLiked, repeatMode, progress, -1L, -1L);
    }

    public static void save(Context ctx, String videoId, String title, String artist,
                            String thumbUrl, boolean isMusic, boolean isLiked, int repeatMode,
                            float progress, long posMs, long durMs) {
        if (ctx == null || videoId == null || videoId.isEmpty()) return;
        SharedPreferences p = ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        SharedPreferences.Editor ed = p.edit()
                .putString(KEY_VIDEO_ID, videoId)
                .putString(KEY_TITLE, title != null ? title : "")
                .putString(KEY_ARTIST, artist != null ? artist : "")
                .putString(KEY_THUMB, thumbUrl != null ? thumbUrl : "")
                .putBoolean(KEY_IS_MUSIC, isMusic)
                .putBoolean(KEY_IS_LIKED, isLiked)
                .putInt(KEY_REPEAT, repeatMode);
        if (progress >= 0f && progress <= 1f) ed.putFloat(KEY_PROGRESS, progress);
        if (posMs >= 0L) ed.putLong(KEY_POS_MS, posMs);
        if (durMs >= 0L) ed.putLong(KEY_DUR_MS, durMs);
        ed.apply();
    }

    public static Snapshot load(Context ctx) {
        Snapshot snap = new Snapshot();
        if (ctx == null) return snap;
        Context app = ctx.getApplicationContext();
        SharedPreferences p = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        snap.style = getStyle(app);
        snap.adaptiveWallpaper = isAdaptiveWallpaper(app);

        try {
            PlayerEngine eng = PlayerEngine.get(app);
            KaiTubeModels.VideoItem cur = eng.getCurrentVideo();
            if (cur != null && cur.id != null && !cur.id.isEmpty()) {
                snap.videoId = cur.id;
                snap.title = (cur.title != null && !cur.title.trim().isEmpty())
                        ? cur.title.trim() : "KaiTube Music";
                snap.isMusic = eng.isMusicSession();
                snap.artist = cleanArtist(cur.channelName, snap.isMusic);
                snap.thumbUrl = cur.thumbnailUrl != null ? cur.thumbnailUrl : "";
                snap.isPlaying = eng.isPlaying();
                snap.isShuffle = eng.isMusicShuffleActive();
                snap.isLiked = KaiTubeDb.get(app).isMusicLiked(cur.id);
                snap.repeatMode = snap.isMusic ? eng.getMusicRepeatMode() : (eng.isLoopVideo() ? 2 : 0);
                long dur = eng.getDurationMs();
                long pos = eng.getPositionMs();
                snap.positionMs = Math.max(0L, pos);
                snap.durationMs = Math.max(0L, dur);
                if (dur > 1000L && pos >= 0L) {
                    snap.progress = Math.max(0.0f, Math.min(1.0f, (float) pos / (float) dur));
                } else {
                    snap.progress = 0.0f;
                }
                save(app, snap.videoId, snap.title, snap.artist, snap.thumbUrl,
                        snap.isMusic, snap.isLiked, snap.repeatMode, snap.progress,
                        snap.positionMs, snap.durationMs);
                return snap;
            }
        } catch (Throwable ignored) {}

        String savedId = p.getString(KEY_VIDEO_ID, "");
        if (savedId != null && !savedId.isEmpty()) {
            snap.videoId = savedId;
            snap.title = p.getString(KEY_TITLE, "KaiTube Music");
            snap.artist = p.getString(KEY_ARTIST, "KaiTube");
            snap.thumbUrl = p.getString(KEY_THUMB, "");
            snap.isMusic = p.getBoolean(KEY_IS_MUSIC, true);
            snap.isPlaying = false;
            snap.progress = p.getFloat(KEY_PROGRESS, 0.0f);
            snap.positionMs = p.getLong(KEY_POS_MS, 0L);
            snap.durationMs = p.getLong(KEY_DUR_MS, 0L);
            try {
                snap.isLiked = KaiTubeDb.get(app).isMusicLiked(savedId);
            } catch (Throwable ignored) {
                snap.isLiked = p.getBoolean(KEY_IS_LIKED, false);
            }
            snap.repeatMode = p.getInt(KEY_REPEAT, 0);
            return snap;
        }

        try {
            List<MusicModels.Track> hist = KaiTubeDb.get(app).getMusicHistory(1);
            if (hist != null && !hist.isEmpty()) {
                MusicModels.Track t = hist.get(0);
                if (t != null && t.videoId != null && !t.videoId.isEmpty()) {
                    snap.videoId = t.videoId;
                    snap.title = (t.title != null && !t.title.trim().isEmpty()) ? t.title.trim() : "KaiTube Music";
                    snap.artist = cleanArtist(t.artist, true);
                    snap.thumbUrl = t.thumb != null ? t.thumb : "";
                    snap.isMusic = true;
                    snap.isPlaying = false;
                    snap.isLiked = KaiTubeDb.get(app).isMusicLiked(t.videoId);
                    snap.repeatMode = 0;
                    snap.progress = 0.0f;
                    return snap;
                }
            }
        } catch (Throwable ignored) {}

        return snap;
    }

    public static String cleanArtist(String raw, boolean isMusic) {
        if (raw == null || raw.trim().isEmpty()) {
            return isMusic ? "KaiTube Music" : "KaiTube";
        }
        String a = raw.trim().replaceAll("(?i)\\s*[-–—]\\s*Topic$", "").trim();
        return a.isEmpty() ? (isMusic ? "KaiTube Music" : "KaiTube") : a;
    }
}
