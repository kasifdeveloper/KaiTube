package com.kaitube;

import android.app.Activity;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.util.SizeF;
import android.view.View;
import android.widget.RemoteViews;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Unified 12-Style Edge-to-Edge Responsive Home Screen Widget Engine for KaiTube (v8.34.1):
 *  - Every style fills its launcher grid cell edge-to-edge with zero extra gap and zero shrinking
 *    across ALL 5 sizes: 4x2 (and 3x2), 4x1, 3x1, 2x1, and 2x2.
 *  - Zero <View> tags in layouts + compact Binder-safe bitmaps eliminate "Can't load widget".
 */
public final class KaiTubeWidgetHelper {

    public static final String ACTION_WIDGET_PLAY_PAUSE = "com.kaitube.WIDGET_PLAY_PAUSE";
    public static final String ACTION_WIDGET_NEXT = "com.kaitube.WIDGET_NEXT";
    public static final String ACTION_WIDGET_PREV = "com.kaitube.WIDGET_PREV";
    public static final String ACTION_WIDGET_LIKE = "com.kaitube.WIDGET_LIKE";
    public static final String ACTION_WIDGET_REPEAT = "com.kaitube.WIDGET_REPEAT";
    public static final String ACTION_WIDGET_SEEK = "com.kaitube.WIDGET_SEEK";
    public static final String ACTION_WIDGET_SHUFFLE = "com.kaitube.WIDGET_SHUFFLE";
    public static final String ACTION_WIDGET_VOL_UP = "com.kaitube.WIDGET_VOL_UP";
    public static final String ACTION_WIDGET_VOL_DOWN = "com.kaitube.WIDGET_VOL_DOWN";
    public static final String ACTION_WIDGET_QUEUE_PLAY = "com.kaitube.WIDGET_QUEUE_PLAY";

    public static final String EXTRA_SEEK_FRACTION = "seek_fraction";
    public static final String EXTRA_QUEUE_INDEX = "queue_index";

    public static final String EXTRA_WIDGET_TARGET = "widget_target";
    public static final String EXTRA_WIDGET_VIDEO_ID = "widget_video_id";
    public static final String EXTRA_MOOD_QUERY = "widget_mood_query";

    public static final String TARGET_RESUME = "resume";
    public static final String TARGET_PLAY_TRACK = "play_track";
    public static final String TARGET_LIKED = "liked";
    public static final String TARGET_OFFLINE = "offline";
    public static final String TARGET_HISTORY = "history";
    public static final String TARGET_SEARCH = "search";
    public static final String TARGET_MOOD_PLAY = "mood_play";
    public static final String TARGET_SHUFFLE_ALL = "shuffle_all";

    private static final int SIZE_4X2 = 0;
    private static final int SIZE_4X1 = 1;
    private static final int SIZE_2X2 = 2;
    private static final int SIZE_3X1 = 3;
    private static final int SIZE_2X1 = 4;

    private static final int[] SEEK_ZONE_IDS = {
            R.id.widget_seek_1,
            R.id.widget_seek_2,
            R.id.widget_seek_3,
            R.id.widget_seek_4,
            R.id.widget_seek_5
    };
    private static final float[] SEEK_ZONE_FRACS = { 0.12f, 0.32f, 0.52f, 0.72f, 0.90f };

    private KaiTubeWidgetHelper() {}

    public static boolean hasActiveWidgets(Context ctx) {
        if (ctx == null) return false;
        try {
            Context app = ctx.getApplicationContext();
            AppWidgetManager mgr = AppWidgetManager.getInstance(app);
            if (mgr == null) return false;
            int[] ids = mgr.getAppWidgetIds(new ComponentName(app, KaiTubeMusicWidget.class));
            return ids != null && ids.length > 0;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void pushUpdate(Context ctx) {
        if (ctx == null) return;
        final Context app = ctx.getApplicationContext();
        final AppWidgetManager mgr = AppWidgetManager.getInstance(app);
        if (mgr == null) return;

        final int[] ids = mgr.getAppWidgetIds(new ComponentName(app, KaiTubeMusicWidget.class));
        if (ids == null || ids.length == 0) return;

        final WidgetStateStore.Snapshot snap = WidgetStateStore.load(app);
        for (int id : ids) {
            try {
                mgr.updateAppWidget(id, buildResponsive(ctx, app, mgr, id, snap));
            } catch (Throwable ignored) {}
        }
    }

    private static RemoteViews buildResponsive(Context resCtx, Context app, AppWidgetManager mgr,
                                               int widgetId, WidgetStateStore.Snapshot snap) {
        if (Build.VERSION.SDK_INT >= 31) {
            Map<SizeF, RemoteViews> map = new HashMap<>();
            map.put(new SizeF(110f, 56f), bindStyleForSize(resCtx, app, snap, SIZE_2X1));
            map.put(new SizeF(190f, 56f), bindStyleForSize(resCtx, app, snap, SIZE_3X1));
            map.put(new SizeF(260f, 56f), bindStyleForSize(resCtx, app, snap, SIZE_4X1));
            map.put(new SizeF(130f, 120f), bindStyleForSize(resCtx, app, snap, SIZE_2X2));
            map.put(new SizeF(255f, 125f), bindStyleForSize(resCtx, app, snap, SIZE_4X2));
            return new RemoteViews(map);
        }
        Bundle opts = mgr.getAppWidgetOptions(widgetId);
        int minW = opts != null ? opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 280) : 280;
        int minH = opts != null ? opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 140) : 140;
        int sizeMode;
        if (minH < 100) {
            sizeMode = (minW < 180) ? SIZE_2X1 : (minW < 250 ? SIZE_3X1 : SIZE_4X1);
        } else {
            sizeMode = (minW < 210) ? SIZE_2X2 : SIZE_4X2;
        }
        return bindStyleForSize(resCtx, app, snap, sizeMode);
    }

    private static RemoteViews bindStyleForSize(Context resCtx, Context app,
                                                WidgetStateStore.Snapshot snap, int sizeMode) {
        switch (snap.style) {
            case WidgetStateStore.STYLE_NT01_BIG_TYPE:    return bindNt01BigType(resCtx, app, snap, sizeMode);
            case WidgetStateStore.STYLE_NT03_WAVY_SEEK:   return bindNt03WavySeek(resCtx, app, snap, sizeMode);
            case WidgetStateStore.STYLE_NT05_MEGA_PLAY:   return bindNt05MegaPlay(resCtx, app, snap, sizeMode);
            case WidgetStateStore.STYLE_NT06_CONTROL_PAD: return bindNt06ControlPad(resCtx, app, snap, sizeMode);
            case WidgetStateStore.STYLE_NT07_PROG_PILL:   return bindNt07ProgressPill(resCtx, app, snap, sizeMode);
            case WidgetStateStore.STYLE_NT08_MOOD_CHIPS:  return bindNt08MoodChips(resCtx, app, snap, sizeMode);
            case WidgetStateStore.STYLE_NT09_CLOCK_MUSIC: return bindNt09ClockMusic(resCtx, app, snap, sizeMode);
            case WidgetStateStore.STYLE_NT10_SEARCH_BAR:  return bindNt10SearchBar(resCtx, app, snap, sizeMode);
            case WidgetStateStore.STYLE_NT12_VOLUME:      return bindNt12Volume(resCtx, app, snap, sizeMode);
            case WidgetStateStore.STYLE_NT16_TIMELINE:    return bindNt16Timeline(resCtx, app, snap, sizeMode);
            case WidgetStateStore.STYLE_NT18_ARC:         return bindNt18Arc(resCtx, app, snap, sizeMode);
            case WidgetStateStore.STYLE_MY_EXPRESSIVE:
            default:                                      return bindStyle0MyExpressive(resCtx, app, snap, sizeMode);
        }
    }

    private static boolean isOneRow(int sizeMode) {
        return sizeMode == SIZE_4X1 || sizeMode == SIZE_3X1 || sizeMode == SIZE_2X1;
    }

    private static boolean isNarrowPill(int sizeMode) {
        return sizeMode == SIZE_3X1 || sizeMode == SIZE_2X1;
    }

    // Shared themed 1-row compact bar for NT styles
    private static RemoteViews bindNtCompactOneRow(Context app, WidgetStateStore.Snapshot snap, int sizeMode,
                                                   int cardBg, int ink, int playBg, int onPlay, int reqBase) {
        RemoteViews rv = new RemoteViews(app.getPackageName(), R.layout.widget_nt_compact_4x1);
        rv.setInt(R.id.widget_card_bg, "setColorFilter", cardBg);

        if (isNarrowPill(sizeMode)) {
            rv.setViewVisibility(R.id.widget_info_wrap, View.GONE);
            rv.setViewVisibility(R.id.widget_mini_spacer, View.VISIBLE);
            rv.setViewVisibility(R.id.widget_mini_spacer_end, View.VISIBLE);
        } else {
            rv.setViewVisibility(R.id.widget_info_wrap, View.VISIBLE);
            rv.setViewVisibility(R.id.widget_mini_spacer, View.GONE);
            rv.setViewVisibility(R.id.widget_mini_spacer_end, View.GONE);
            rv.setTextViewText(R.id.widget_title, snap.title);
            rv.setTextColor(R.id.widget_title, ink);
            rv.setTextViewText(R.id.widget_subtitle, snap.artist);
            rv.setTextColor(R.id.widget_subtitle, withAlpha(ink, 0xCC));
        }

        rv.setViewVisibility(R.id.widget_prev, sizeMode == SIZE_2X1 ? View.GONE : View.VISIBLE);
        rv.setInt(R.id.widget_prev_icon, "setColorFilter", ink);
        rv.setOnClickPendingIntent(R.id.widget_prev, actionBroadcast(app, ACTION_WIDGET_PREV, reqBase + 1));

        rv.setInt(R.id.widget_play_bg, "setColorFilter", playBg);
        rv.setImageViewResource(R.id.widget_play_icon, snap.isPlaying ? R.drawable.ic_pause : R.drawable.ic_play);
        rv.setInt(R.id.widget_play_icon, "setColorFilter", onPlay);
        rv.setOnClickPendingIntent(R.id.widget_play_pause, actionBroadcast(app, ACTION_WIDGET_PLAY_PAUSE, reqBase + 2));

        rv.setInt(R.id.widget_next_icon, "setColorFilter", ink);
        rv.setOnClickPendingIntent(R.id.widget_next, actionBroadcast(app, ACTION_WIDGET_NEXT, reqBase + 3));

        rv.setOnClickPendingIntent(R.id.widget_info_wrap, openPlayerOrAppIntent(app, snap, reqBase + 9));
        return rv;
    }

    // =========================================================================
    // STYLE 0: MATERIAL YOU EXPRESSIVE (WIDGET 1 — EDGE-TO-EDGE)
    // =========================================================================
    private static RemoteViews bindStyle0MyExpressive(Context resCtx, Context app,
                                                      WidgetStateStore.Snapshot snap, int sizeMode) {
        int layout = isOneRow(sizeMode) ? R.layout.widget_s0_my_expr_4x1
                : (sizeMode == SIZE_2X2 ? R.layout.widget_s0_my_expr_2x2 : R.layout.widget_s0_my_expr_4x2);
        RemoteViews rv = new RemoteViews(app.getPackageName(), layout);

        boolean adapt = snap.adaptiveWallpaper;
        int cardBg = adapt ? resCtx.getColor(R.color.widget_monet_surface) : 0xFFCDEAE7;
        int ink = adapt ? resCtx.getColor(R.color.widget_monet_on_surface) : 0xFF00201F;
        int subInk = withAlpha(ink, 0xCC);
        int pillBg = adapt ? resCtx.getColor(R.color.widget_monet_surface_alt) : 0xFFA9D5D1;
        int playBg = adapt ? resCtx.getColor(R.color.widget_monet_accent) : 0xFF00504E;
        int onPlay = adapt ? resCtx.getColor(R.color.widget_monet_on_accent) : 0xFFFFFFFF;
        int waveRest = adapt ? resCtx.getColor(R.color.widget_monet_wave_rest) : 0xFF8FBFBB;

        int emblemStart = adapt ? playBg : 0xFF0B7A75;
        int emblemEnd = adapt ? darken(playBg, 0.68f) : 0xFF003B39;

        rv.setInt(R.id.widget_card_bg, "setColorFilter", cardBg);
        rv.setImageViewBitmap(R.id.widget_art,
                WidgetArtworkRenderer.makeLeafMusicBadge(112, emblemStart, emblemEnd, onPlay));

        if (isNarrowPill(sizeMode)) {
            rv.setViewVisibility(R.id.widget_info_wrap, View.GONE);
            rv.setViewVisibility(R.id.widget_mini_spacer, View.VISIBLE);
        } else {
            if (sizeMode == SIZE_4X1) {
                rv.setViewVisibility(R.id.widget_info_wrap, View.VISIBLE);
                rv.setViewVisibility(R.id.widget_mini_spacer, View.GONE);
            }
            rv.setTextViewText(R.id.widget_title, snap.title);
            rv.setTextColor(R.id.widget_title, ink);
            rv.setTextViewText(R.id.widget_subtitle, snap.artist);
            rv.setTextColor(R.id.widget_subtitle, subInk);
        }

        rv.setInt(R.id.widget_play_bg, "setColorFilter", playBg);
        rv.setImageViewResource(R.id.widget_play_icon, snap.isPlaying ? R.drawable.ic_pause : R.drawable.ic_play);
        rv.setInt(R.id.widget_play_icon, "setColorFilter", onPlay);
        rv.setOnClickPendingIntent(R.id.widget_play_pause, actionBroadcast(app, ACTION_WIDGET_PLAY_PAUSE, 102));

        rv.setInt(R.id.widget_next_bg, "setColorFilter", pillBg);
        rv.setInt(R.id.widget_next_icon, "setColorFilter", ink);
        rv.setOnClickPendingIntent(R.id.widget_next, actionBroadcast(app, ACTION_WIDGET_NEXT, 103));

        if (sizeMode != SIZE_2X2) {
            rv.setViewVisibility(R.id.widget_prev, sizeMode == SIZE_2X1 ? View.GONE : View.VISIBLE);
            rv.setInt(R.id.widget_prev_bg, "setColorFilter", pillBg);
            rv.setInt(R.id.widget_prev_icon, "setColorFilter", ink);
            rv.setOnClickPendingIntent(R.id.widget_prev, actionBroadcast(app, ACTION_WIDGET_PREV, 101));
        }
        if (!isOneRow(sizeMode)) {
            rv.setImageViewResource(R.id.widget_like, snap.isLiked ? R.drawable.ic_heart_filled : R.drawable.ic_heart);
            rv.setInt(R.id.widget_like, "setColorFilter", snap.isLiked ? playBg : ink);
            rv.setOnClickPendingIntent(R.id.widget_like, actionBroadcast(app, ACTION_WIDGET_LIKE, 104));
            rv.setImageViewBitmap(R.id.widget_wave_progress,
                    WidgetArtworkRenderer.makeSquigglyProgress(snap.progress, playBg, waveRest));
            bindSeekZones(app, rv, 1000);
        }

        PendingIntent openPi = openPlayerOrAppIntent(app, snap, 109);
        rv.setOnClickPendingIntent(R.id.widget_info_wrap, openPi);
        rv.setOnClickPendingIntent(R.id.widget_art, openPi);
        return rv;
    }

    // =========================================================================
    // STYLE 1: NT 1 • BIG TYPE (DEDICATED 4x2 + 2x2 + 1-ROW)
    // =========================================================================
    private static RemoteViews bindNt01BigType(Context resCtx, Context app,
                                               WidgetStateStore.Snapshot snap, int sizeMode) {
        boolean adapt = snap.adaptiveWallpaper;
        int cardBg = adapt ? resCtx.getColor(R.color.widget_monet_surface) : 0xFF9DF1EC;
        int ink = adapt ? resCtx.getColor(R.color.widget_monet_on_surface) : 0xFF002020;
        int playBg = adapt ? resCtx.getColor(R.color.widget_monet_accent) : 0xFF00504E;
        int onPlay = adapt ? resCtx.getColor(R.color.widget_monet_on_accent) : 0xFFFFFFFF;

        if (isOneRow(sizeMode)) {
            return bindNtCompactOneRow(app, snap, sizeMode, cardBg, ink, playBg, onPlay, 1110);
        }
        int layout = (sizeMode == SIZE_2X2) ? R.layout.widget_nt01_big_type_2x2 : R.layout.widget_nt01_big_type;
        RemoteViews rv = new RemoteViews(app.getPackageName(), layout);
        rv.setInt(R.id.widget_card_bg, "setColorFilter", cardBg);
        rv.setImageViewBitmap(R.id.widget_nt_hero_title,
                WidgetArtworkRenderer.makeBigTypeTitleBitmap(resCtx, snap.title, ink));
        rv.setTextViewText(R.id.widget_subtitle, snap.artist);
        rv.setTextColor(R.id.widget_subtitle, ink);

        rv.setInt(R.id.widget_next_icon, "setColorFilter", ink);
        rv.setOnClickPendingIntent(R.id.widget_next, actionBroadcast(app, ACTION_WIDGET_NEXT, 1103));

        rv.setInt(R.id.widget_play_bg, "setColorFilter", playBg);
        rv.setImageViewResource(R.id.widget_play_icon, snap.isPlaying ? R.drawable.ic_pause : R.drawable.ic_play);
        rv.setInt(R.id.widget_play_icon, "setColorFilter", onPlay);
        rv.setOnClickPendingIntent(R.id.widget_play_pause, actionBroadcast(app, ACTION_WIDGET_PLAY_PAUSE, 1102));

        PendingIntent openPi = openPlayerOrAppIntent(app, snap, 1109);
        rv.setOnClickPendingIntent(R.id.widget_nt_hero_title, openPi);
        rv.setOnClickPendingIntent(R.id.widget_subtitle, openPi);
        return rv;
    }

    // =========================================================================
    // STYLE 2: NT 3 • WAVY SEEK (DEDICATED 4x2 + 2x2 + 1-ROW)
    // =========================================================================
    private static RemoteViews bindNt03WavySeek(Context resCtx, Context app,
                                                WidgetStateStore.Snapshot snap, int sizeMode) {
        boolean adapt = snap.adaptiveWallpaper;
        int cardBg = adapt ? resCtx.getColor(R.color.widget_monet_surface) : 0xFFF4FBF9;
        int ink = adapt ? resCtx.getColor(R.color.widget_monet_on_surface) : 0xFF161D1C;
        int subInk = adapt ? withAlpha(ink, 0xCC) : 0xFF3F4948;
        int playBg = adapt ? resCtx.getColor(R.color.widget_monet_accent) : 0xFF00504E;
        int onPlay = adapt ? resCtx.getColor(R.color.widget_monet_on_accent) : 0xFFFFFFFF;
        int waveRest = adapt ? resCtx.getColor(R.color.widget_monet_wave_rest) : 0xFFB8D4D1;

        if (isOneRow(sizeMode)) {
            return bindNtCompactOneRow(app, snap, sizeMode, cardBg, ink, playBg, onPlay, 1310);
        }
        boolean is2x2 = (sizeMode == SIZE_2X2);
        RemoteViews rv = new RemoteViews(app.getPackageName(),
                is2x2 ? R.layout.widget_nt03_wavy_seek_2x2 : R.layout.widget_nt03_wavy_seek);
        rv.setInt(R.id.widget_card_bg, "setColorFilter", cardBg);
        rv.setTextViewText(R.id.widget_title, snap.title);
        rv.setTextColor(R.id.widget_title, ink);
        rv.setTextViewText(R.id.widget_subtitle, snap.artist);
        rv.setTextColor(R.id.widget_subtitle, subInk);

        rv.setImageViewBitmap(R.id.widget_wave_progress,
                WidgetArtworkRenderer.makeSquigglyProgress(snap.progress, playBg, waveRest));
        bindSeekZones(app, rv, 1300);

        if (!is2x2) {
            rv.setTextViewText(R.id.widget_time_cur, formatTimeMs(snap.positionMs));
            rv.setTextColor(R.id.widget_time_cur, ink);
            rv.setTextViewText(R.id.widget_time_dur, formatTimeMs(snap.durationMs));
            rv.setTextColor(R.id.widget_time_dur, ink);
            rv.setInt(R.id.widget_prev_icon, "setColorFilter", ink);
            rv.setOnClickPendingIntent(R.id.widget_prev, actionBroadcast(app, ACTION_WIDGET_PREV, 1301));
        }

        rv.setInt(R.id.widget_play_bg, "setColorFilter", playBg);
        rv.setImageViewResource(R.id.widget_play_icon, snap.isPlaying ? R.drawable.ic_pause : R.drawable.ic_play);
        rv.setInt(R.id.widget_play_icon, "setColorFilter", onPlay);
        rv.setOnClickPendingIntent(R.id.widget_play_pause, actionBroadcast(app, ACTION_WIDGET_PLAY_PAUSE, 1302));

        rv.setInt(R.id.widget_next_icon, "setColorFilter", ink);
        rv.setOnClickPendingIntent(R.id.widget_next, actionBroadcast(app, ACTION_WIDGET_NEXT, 1303));

        rv.setOnClickPendingIntent(R.id.widget_info_wrap, openPlayerOrAppIntent(app, snap, 1309));
        return rv;
    }

    // =========================================================================
    // STYLE 3: NT 5 • MEGA PLAY
    // =========================================================================
    private static RemoteViews bindNt05MegaPlay(Context resCtx, Context app,
                                                WidgetStateStore.Snapshot snap, int sizeMode) {
        boolean adapt = snap.adaptiveWallpaper;
        int starBg = adapt ? resCtx.getColor(R.color.widget_monet_accent) : 0xFF00504E;
        int starIcon = adapt ? resCtx.getColor(R.color.widget_monet_on_accent) : 0xFF9DF1EC;
        int pillBg = adapt ? resCtx.getColor(R.color.widget_monet_surface) : 0xFFF4FBF9;
        int pillInk = adapt ? resCtx.getColor(R.color.widget_monet_on_surface) : 0xFF161D1C;

        if (isOneRow(sizeMode)) {
            int rowCard = adapt ? pillBg : 0xFF00504E;
            int rowInk = adapt ? pillInk : 0xFFFFFFFF;
            int rowPlay = adapt ? starBg : 0xFF9DF1EC;
            int rowOnPlay = adapt ? starIcon : 0xFF002020;
            return bindNtCompactOneRow(app, snap, sizeMode, rowCard, rowInk, rowPlay, rowOnPlay, 1510);
        }
        RemoteViews rv = new RemoteViews(app.getPackageName(), R.layout.widget_nt05_mega_play);
        rv.setImageViewBitmap(R.id.widget_play_pause,
                WidgetArtworkRenderer.makeMegaPlayStarburst(snap.isPlaying, starBg, starIcon));
        rv.setOnClickPendingIntent(R.id.widget_play_pause, actionBroadcast(app, ACTION_WIDGET_PLAY_PAUSE, 1502));

        rv.setInt(R.id.widget_pill_bg, "setColorFilter", pillBg);
        String label = (sizeMode == SIZE_2X2) ? snap.title : (snap.title + " · " + snap.artist);
        rv.setTextViewText(R.id.widget_title, label);
        rv.setTextColor(R.id.widget_title, pillInk);
        rv.setOnClickPendingIntent(R.id.widget_info_wrap, openPlayerOrAppIntent(app, snap, 1509));
        return rv;
    }

    // =========================================================================
    // STYLE 4: NT 6 • CONTROL PAD
    // =========================================================================
    private static RemoteViews bindNt06ControlPad(Context resCtx, Context app,
                                                  WidgetStateStore.Snapshot snap, int sizeMode) {
        boolean adapt = snap.adaptiveWallpaper;
        int surface = adapt ? resCtx.getColor(R.color.widget_monet_surface) : 0xFFF4FBF9;
        int surfaceAlt = adapt ? resCtx.getColor(R.color.widget_monet_surface_alt) : 0xFF9DF1EC;
        int secCont = adapt ? resCtx.getColor(R.color.widget_monet_secondary_container) : 0xFFD3E4FF;
        int terCont = adapt ? resCtx.getColor(R.color.widget_monet_tertiary_container) : 0xFFFFD8E4;
        int ink = adapt ? resCtx.getColor(R.color.widget_monet_on_surface) : 0xFF161D1C;
        int playBg = adapt ? resCtx.getColor(R.color.widget_monet_accent) : 0xFF00504E;
        int onPlay = adapt ? resCtx.getColor(R.color.widget_monet_on_accent) : 0xFFFFFFFF;

        if (isOneRow(sizeMode)) {
            int rowCard = adapt ? surface : 0xFFE3EEEC;
            int rowInk = adapt ? ink : 0xFF002020;
            return bindNtCompactOneRow(app, snap, sizeMode, rowCard, rowInk, playBg, onPlay, 1610);
        }
        RemoteViews rv = new RemoteViews(app.getPackageName(), R.layout.widget_nt06_control_pad);
        rv.setInt(R.id.widget_play_bg, "setColorFilter", playBg);
        rv.setImageViewResource(R.id.widget_play_icon, snap.isPlaying ? R.drawable.ic_pause : R.drawable.ic_play);
        rv.setInt(R.id.widget_play_icon, "setColorFilter", onPlay);
        rv.setOnClickPendingIntent(R.id.widget_play_pause, actionBroadcast(app, ACTION_WIDGET_PLAY_PAUSE, 1602));

        rv.setInt(R.id.widget_next_bg, "setColorFilter", surfaceAlt);
        rv.setInt(R.id.widget_next_icon, "setColorFilter", adapt ? ink : 0xFF002020);
        rv.setOnClickPendingIntent(R.id.widget_next, actionBroadcast(app, ACTION_WIDGET_NEXT, 1603));

        rv.setInt(R.id.widget_prev_bg, "setColorFilter", secCont);
        rv.setInt(R.id.widget_prev_icon, "setColorFilter", adapt ? ink : 0xFF041C35);
        rv.setOnClickPendingIntent(R.id.widget_prev, actionBroadcast(app, ACTION_WIDGET_PREV, 1601));

        rv.setInt(R.id.widget_like_bg, "setColorFilter", terCont);
        rv.setImageViewResource(R.id.widget_like_icon, snap.isLiked ? R.drawable.ic_heart_filled : R.drawable.ic_heart);
        int likeTint = adapt ? (snap.isLiked ? playBg : ink) : (snap.isLiked ? 0xFFB3261E : 0xFF31111D);
        rv.setInt(R.id.widget_like_icon, "setColorFilter", likeTint);
        rv.setOnClickPendingIntent(R.id.widget_like, actionBroadcast(app, ACTION_WIDGET_LIKE, 1604));

        rv.setInt(R.id.widget_pill_bg, "setColorFilter", surface);
        rv.setTextViewText(R.id.widget_title, snap.title);
        rv.setTextColor(R.id.widget_title, ink);
        rv.setOnClickPendingIntent(R.id.widget_info_wrap, openPlayerOrAppIntent(app, snap, 1609));
        return rv;
    }

    // =========================================================================
    // STYLE 5: NT 7 • PROGRESS PILL (COMPACT CENTERED ALL 5 SIZES)
    // =========================================================================
    private static RemoteViews bindNt07ProgressPill(Context resCtx, Context app,
                                                    WidgetStateStore.Snapshot snap, int sizeMode) {
        boolean adapt = snap.adaptiveWallpaper;
        int restBg = adapt ? resCtx.getColor(R.color.widget_monet_surface) : 0xFFF4FBF9;
        int fillBg = adapt ? resCtx.getColor(R.color.widget_monet_surface_alt) : 0xFF9DF1EC;
        int ink = adapt ? resCtx.getColor(R.color.widget_monet_on_surface) : 0xFF002020;
        int subInk = withAlpha(ink, 0xCC);
        int playBg = adapt ? resCtx.getColor(R.color.widget_monet_accent) : 0xFF00504E;
        int onPlay = adapt ? resCtx.getColor(R.color.widget_monet_on_accent) : 0xFFFFFFFF;

        RemoteViews rv = new RemoteViews(app.getPackageName(), R.layout.widget_nt07_progress_pill);
        rv.setImageViewBitmap(R.id.widget_nt_pill_bg_img,
                WidgetArtworkRenderer.makeProgressPillBg(snap.progress, fillBg, restBg));

        boolean hideText = isNarrowPill(sizeMode) || sizeMode == SIZE_2X2;
        if (hideText) {
            rv.setViewVisibility(R.id.widget_info_wrap, View.GONE);
            rv.setViewVisibility(R.id.widget_mini_spacer, View.VISIBLE);
            rv.setViewVisibility(R.id.widget_mini_spacer_end, View.VISIBLE);
        } else {
            rv.setViewVisibility(R.id.widget_info_wrap, View.VISIBLE);
            rv.setViewVisibility(R.id.widget_mini_spacer, View.GONE);
            rv.setViewVisibility(R.id.widget_mini_spacer_end, View.GONE);
            rv.setTextViewText(R.id.widget_title, snap.title);
            rv.setTextColor(R.id.widget_title, ink);
            rv.setTextViewText(R.id.widget_subtitle, snap.artist);
            rv.setTextColor(R.id.widget_subtitle, subInk);
        }

        rv.setInt(R.id.widget_play_bg, "setColorFilter", playBg);
        rv.setImageViewResource(R.id.widget_play_icon, snap.isPlaying ? R.drawable.ic_pause : R.drawable.ic_play);
        rv.setInt(R.id.widget_play_icon, "setColorFilter", onPlay);
        rv.setOnClickPendingIntent(R.id.widget_play_pause, actionBroadcast(app, ACTION_WIDGET_PLAY_PAUSE, 1702));

        rv.setInt(R.id.widget_next_icon, "setColorFilter", ink);
        rv.setOnClickPendingIntent(R.id.widget_next, actionBroadcast(app, ACTION_WIDGET_NEXT, 1703));

        rv.setOnClickPendingIntent(R.id.widget_info_wrap, openPlayerOrAppIntent(app, snap, 1709));
        return rv;
    }

    // =========================================================================
    // STYLE 6: NT 8 • MOOD CHIPS (FLEXIBLE WEIGHTS — ZERO CLIPPING)
    // =========================================================================
    private static RemoteViews bindNt08MoodChips(Context resCtx, Context app,
                                                 WidgetStateStore.Snapshot snap, int sizeMode) {
        boolean adapt = snap.adaptiveWallpaper;
        int cardBg = adapt ? resCtx.getColor(R.color.widget_monet_surface) : 0xFFE3EEEC;
        int ink = adapt ? resCtx.getColor(R.color.widget_monet_on_surface) : 0xFF161D1C;
        int playBg = adapt ? resCtx.getColor(R.color.widget_monet_accent) : 0xFF00504E;
        int onPlay = adapt ? resCtx.getColor(R.color.widget_monet_on_accent) : 0xFFFFFFFF;
        int c1 = adapt ? resCtx.getColor(R.color.widget_monet_surface_alt) : 0xFF9DF1EC;
        int c2 = adapt ? resCtx.getColor(R.color.widget_monet_secondary_container) : 0xFFD3E4FF;
        int c3 = adapt ? resCtx.getColor(R.color.widget_monet_tertiary_container) : 0xFFFFD8E4;
        int c4 = adapt ? resCtx.getColor(R.color.widget_monet_tertiary_container) : 0xFFFFE08C;
        int c5 = adapt ? resCtx.getColor(R.color.widget_monet_surface_alt) : 0xFFE8DEF8;
        int c6 = adapt ? resCtx.getColor(R.color.widget_monet_secondary_container) : 0xFFC4EFBD;

        if (isOneRow(sizeMode)) {
            RemoteViews rv = new RemoteViews(app.getPackageName(), R.layout.widget_nt08_mood_4x1);
            rv.setInt(R.id.widget_card_bg, "setColorFilter", cardBg);
            bindMoodChip(app, rv, R.id.widget_mood_chill, R.id.widget_mood_chill_bg, R.id.widget_mood_chill_txt, c1, ink, "chill lofi hindi songs", 1811);
            bindMoodChip(app, rv, R.id.widget_mood_focus, R.id.widget_mood_focus_bg, R.id.widget_mood_focus_txt, c2, ink, "focus instrumental study music", 1812);
            bindMoodChip(app, rv, R.id.widget_mood_gym, R.id.widget_mood_gym_bg, R.id.widget_mood_gym_txt, c3, ink, "gym workout energetic bollywood punjabi songs", 1813);

            rv.setViewVisibility(R.id.widget_mood_gym, (sizeMode == SIZE_4X1) ? View.VISIBLE : View.GONE);
            rv.setViewVisibility(R.id.widget_mood_focus, (sizeMode == SIZE_2X1) ? View.GONE : View.VISIBLE);

            rv.setInt(R.id.widget_play_bg, "setColorFilter", playBg);
            rv.setInt(R.id.widget_shuffle_icon, "setColorFilter", onPlay);
            rv.setOnClickPendingIntent(R.id.widget_shuffle_all, openTargetIntent(app, TARGET_SHUFFLE_ALL, null, 1817));
            return rv;
        }

        RemoteViews rv = new RemoteViews(app.getPackageName(), R.layout.widget_nt08_mood_chips);
        rv.setInt(R.id.widget_card_bg, "setColorFilter", cardBg);
        rv.setTextColor(R.id.widget_title, ink);

        bindMoodChip(app, rv, R.id.widget_mood_chill, R.id.widget_mood_chill_bg, R.id.widget_mood_chill_txt, c1, ink, "chill lofi hindi songs", 1801);
        bindMoodChip(app, rv, R.id.widget_mood_focus, R.id.widget_mood_focus_bg, R.id.widget_mood_focus_txt, c2, ink, "focus instrumental study music", 1802);
        bindMoodChip(app, rv, R.id.widget_mood_gym, R.id.widget_mood_gym_bg, R.id.widget_mood_gym_txt, c3, ink, "gym workout energetic bollywood punjabi songs", 1803);
        bindMoodChip(app, rv, R.id.widget_mood_safar, R.id.widget_mood_safar_bg, R.id.widget_mood_safar_txt, c4, ink, "hindi travel road trip safar songs", 1804);
        bindMoodChip(app, rv, R.id.widget_mood_romantic, R.id.widget_mood_romantic_bg, R.id.widget_mood_romantic_txt, c5, ink, "romantic hindi love songs", 1805);
        bindMoodChip(app, rv, R.id.widget_mood_party, R.id.widget_mood_party_bg, R.id.widget_mood_party_txt, c6, ink, "bollywood party dance hits", 1806);

        if (sizeMode == SIZE_2X2) {
            rv.setViewVisibility(R.id.widget_mood_gym, View.GONE);
            rv.setViewVisibility(R.id.widget_mood_party, View.GONE);
            rv.setViewVisibility(R.id.widget_shuffle_txt, View.GONE);
        } else {
            rv.setViewVisibility(R.id.widget_mood_gym, View.VISIBLE);
            rv.setViewVisibility(R.id.widget_mood_party, View.VISIBLE);
            rv.setViewVisibility(R.id.widget_shuffle_txt, View.VISIBLE);
        }

        rv.setInt(R.id.widget_play_bg, "setColorFilter", playBg);
        rv.setInt(R.id.widget_shuffle_icon, "setColorFilter", onPlay);
        rv.setTextColor(R.id.widget_shuffle_txt, onPlay);
        rv.setOnClickPendingIntent(R.id.widget_shuffle_all, openTargetIntent(app, TARGET_SHUFFLE_ALL, null, 1807));
        return rv;
    }

    private static void bindMoodChip(Context app, RemoteViews rv, int containerId, int bgId,
                                     int txtId, int bgColor, int txtColor, String query, int reqCode) {
        rv.setInt(bgId, "setColorFilter", bgColor);
        rv.setTextColor(txtId, txtColor);
        rv.setOnClickPendingIntent(containerId, openTargetIntent(app, TARGET_MOOD_PLAY, query, reqCode));
    }

    // =========================================================================
    // STYLE 7: NT 9 • CLOCK + MUSIC (DEDICATED 4x2 + 2x2 + 1-ROW)
    // =========================================================================
    private static RemoteViews bindNt09ClockMusic(Context resCtx, Context app,
                                                  WidgetStateStore.Snapshot snap, int sizeMode) {
        boolean adapt = snap.adaptiveWallpaper;
        int cardBg = adapt ? resCtx.getColor(R.color.widget_monet_surface) : 0xFF102524;
        int pillBg = adapt ? resCtx.getColor(R.color.widget_monet_surface_alt) : 0xFF243B3A;
        int clockCol = adapt ? resCtx.getColor(R.color.widget_monet_accent) : 0xFF9DF1EC;
        int ink = adapt ? resCtx.getColor(R.color.widget_monet_on_surface) : 0xFFDDE4E2;
        int subInk = withAlpha(ink, 0xCC);
        int playBg = adapt ? resCtx.getColor(R.color.widget_monet_accent) : 0xFF9DF1EC;
        int onPlay = adapt ? resCtx.getColor(R.color.widget_monet_on_accent) : 0xFF002020;

        if (isOneRow(sizeMode)) {
            RemoteViews rv = new RemoteViews(app.getPackageName(), R.layout.widget_nt09_clock_4x1);
            rv.setInt(R.id.widget_card_bg, "setColorFilter", cardBg);
            rv.setTextColor(R.id.widget_clock_time, clockCol);

            if (isNarrowPill(sizeMode)) {
                rv.setViewVisibility(R.id.widget_info_wrap, View.GONE);
                rv.setViewVisibility(R.id.widget_mini_spacer, View.VISIBLE);
            } else {
                rv.setViewVisibility(R.id.widget_info_wrap, View.VISIBLE);
                rv.setViewVisibility(R.id.widget_mini_spacer, View.GONE);
                rv.setTextViewText(R.id.widget_title, snap.title);
                rv.setTextColor(R.id.widget_title, ink);
                rv.setTextViewText(R.id.widget_subtitle, snap.artist);
                rv.setTextColor(R.id.widget_subtitle, subInk);
            }

            rv.setInt(R.id.widget_play_bg, "setColorFilter", playBg);
            rv.setImageViewResource(R.id.widget_play_icon, snap.isPlaying ? R.drawable.ic_pause : R.drawable.ic_play);
            rv.setInt(R.id.widget_play_icon, "setColorFilter", onPlay);
            rv.setOnClickPendingIntent(R.id.widget_play_pause, actionBroadcast(app, ACTION_WIDGET_PLAY_PAUSE, 1912));

            rv.setViewVisibility(R.id.widget_next, sizeMode == SIZE_2X1 ? View.GONE : View.VISIBLE);
            rv.setInt(R.id.widget_next_icon, "setColorFilter", ink);
            rv.setOnClickPendingIntent(R.id.widget_next, actionBroadcast(app, ACTION_WIDGET_NEXT, 1913));

            rv.setOnClickPendingIntent(R.id.widget_info_wrap, openPlayerOrAppIntent(app, snap, 1919));
            return rv;
        }

        boolean is2x2 = (sizeMode == SIZE_2X2);
        RemoteViews rv = new RemoteViews(app.getPackageName(),
                is2x2 ? R.layout.widget_nt09_clock_2x2 : R.layout.widget_nt09_clock_music);
        rv.setInt(R.id.widget_card_bg, "setColorFilter", cardBg);
        rv.setInt(R.id.widget_pill_bg, "setColorFilter", pillBg);
        rv.setTextColor(R.id.widget_clock_time, clockCol);
        rv.setTextColor(R.id.widget_clock_date, ink);

        rv.setTextViewText(R.id.widget_title, snap.title);
        rv.setTextColor(R.id.widget_title, ink);
        if (!is2x2) {
            rv.setTextViewText(R.id.widget_subtitle, snap.artist);
            rv.setTextColor(R.id.widget_subtitle, subInk);
            rv.setInt(R.id.widget_prev_icon, "setColorFilter", ink);
            rv.setOnClickPendingIntent(R.id.widget_prev, actionBroadcast(app, ACTION_WIDGET_PREV, 1901));
        }

        rv.setInt(R.id.widget_play_bg, "setColorFilter", playBg);
        rv.setImageViewResource(R.id.widget_play_icon, snap.isPlaying ? R.drawable.ic_pause : R.drawable.ic_play);
        rv.setInt(R.id.widget_play_icon, "setColorFilter", onPlay);
        rv.setOnClickPendingIntent(R.id.widget_play_pause, actionBroadcast(app, ACTION_WIDGET_PLAY_PAUSE, 1902));

        rv.setInt(R.id.widget_next_icon, "setColorFilter", ink);
        rv.setOnClickPendingIntent(R.id.widget_next, actionBroadcast(app, ACTION_WIDGET_NEXT, 1903));

        rv.setOnClickPendingIntent(R.id.widget_info_wrap, openPlayerOrAppIntent(app, snap, 1909));
        return rv;
    }

    // =========================================================================
    // STYLE 8: NT 10 • SEARCH BAR (DEDICATED 1-ROW + FLEXIBLE 2-ROW)
    // =========================================================================
    private static RemoteViews bindNt10SearchBar(Context resCtx, Context app,
                                                 WidgetStateStore.Snapshot snap, int sizeMode) {
        boolean adapt = snap.adaptiveWallpaper;
        int cardBg = adapt ? resCtx.getColor(R.color.widget_monet_surface) : 0xFFEEF6F4;
        int ink = adapt ? resCtx.getColor(R.color.widget_monet_on_surface) : 0xFF161D1C;
        int playBg = adapt ? resCtx.getColor(R.color.widget_monet_accent) : 0xFF00504E;
        int onPlay = adapt ? resCtx.getColor(R.color.widget_monet_on_accent) : 0xFFFFFFFF;
        int chipBg = adapt ? resCtx.getColor(R.color.widget_monet_surface_alt) : 0xFF9DF1EC;
        int chipInk = adapt ? ink : 0xFF002020;

        if (isOneRow(sizeMode)) {
            RemoteViews rv = new RemoteViews(app.getPackageName(), R.layout.widget_nt10_search_4x1);
            rv.setInt(R.id.widget_card_bg, "setColorFilter", cardBg);
            rv.setInt(R.id.widget_k_bg, "setColorFilter", playBg);
            rv.setTextColor(R.id.widget_k_txt, onPlay);
            rv.setTextColor(R.id.widget_search_bar, ink);

            rv.setOnClickPendingIntent(R.id.widget_k_badge, openPlayerOrAppIntent(app, snap, 2010));
            rv.setOnClickPendingIntent(R.id.widget_search_bar, openTargetIntent(app, TARGET_SEARCH, null, 2011));

            rv.setViewVisibility(R.id.widget_k_badge, sizeMode == SIZE_2X1 ? View.GONE : View.VISIBLE);
            rv.setViewVisibility(R.id.widget_shuffle, sizeMode == SIZE_4X1 ? View.VISIBLE : View.GONE);

            rv.setInt(R.id.widget_shuffle_icon, "setColorFilter", snap.isShuffle ? playBg : ink);
            rv.setOnClickPendingIntent(R.id.widget_shuffle, actionBroadcast(app, ACTION_WIDGET_SHUFFLE, 2012));

            rv.setInt(R.id.widget_play_bg, "setColorFilter", playBg);
            rv.setImageViewResource(R.id.widget_play_icon, snap.isPlaying ? R.drawable.ic_pause : R.drawable.ic_play);
            rv.setInt(R.id.widget_play_icon, "setColorFilter", onPlay);
            rv.setOnClickPendingIntent(R.id.widget_play_pause, actionBroadcast(app, ACTION_WIDGET_PLAY_PAUSE, 2013));
            return rv;
        }

        RemoteViews rv = new RemoteViews(app.getPackageName(), R.layout.widget_nt10_search_bar);
        rv.setInt(R.id.widget_card_bg, "setColorFilter", cardBg);
        rv.setInt(R.id.widget_k_bg, "setColorFilter", playBg);
        rv.setTextColor(R.id.widget_k_txt, onPlay);
        rv.setTextColor(R.id.widget_search_bar, ink);

        rv.setOnClickPendingIntent(R.id.widget_k_badge, openPlayerOrAppIntent(app, snap, 2000));
        rv.setOnClickPendingIntent(R.id.widget_search_bar, openTargetIntent(app, TARGET_SEARCH, null, 2001));

        boolean compact2x2 = (sizeMode == SIZE_2X2);
        rv.setViewVisibility(R.id.widget_shuffle, compact2x2 ? View.GONE : View.VISIBLE);
        rv.setInt(R.id.widget_shuffle_icon, "setColorFilter", snap.isShuffle ? playBg : ink);
        rv.setOnClickPendingIntent(R.id.widget_shuffle, actionBroadcast(app, ACTION_WIDGET_SHUFFLE, 2002));

        rv.setInt(R.id.widget_play_bg, "setColorFilter", playBg);
        rv.setImageViewResource(R.id.widget_play_icon, snap.isPlaying ? R.drawable.ic_pause : R.drawable.ic_play);
        rv.setInt(R.id.widget_play_icon, "setColorFilter", onPlay);
        rv.setOnClickPendingIntent(R.id.widget_play_pause, actionBroadcast(app, ACTION_WIDGET_PLAY_PAUSE, 2003));

        rv.setViewVisibility(R.id.widget_quick_mixes, compact2x2 ? View.GONE : View.VISIBLE);
        rv.setViewVisibility(R.id.widget_quick_liked_txt, compact2x2 ? View.GONE : View.VISIBLE);
        rv.setViewVisibility(R.id.widget_quick_saved_txt, compact2x2 ? View.GONE : View.VISIBLE);

        rv.setInt(R.id.widget_quick_liked_bg, "setColorFilter", chipBg);
        rv.setInt(R.id.widget_quick_liked_icon, "setColorFilter", chipInk);
        rv.setTextColor(R.id.widget_quick_liked_txt, chipInk);
        rv.setOnClickPendingIntent(R.id.widget_quick_liked, openTargetIntent(app, TARGET_LIKED, null, 2004));

        rv.setInt(R.id.widget_quick_saved_bg, "setColorFilter", chipBg);
        rv.setInt(R.id.widget_quick_saved_icon, "setColorFilter", chipInk);
        rv.setTextColor(R.id.widget_quick_saved_txt, chipInk);
        rv.setOnClickPendingIntent(R.id.widget_quick_saved, openTargetIntent(app, TARGET_OFFLINE, null, 2005));

        rv.setInt(R.id.widget_quick_mixes_bg, "setColorFilter", chipBg);
        rv.setInt(R.id.widget_quick_mixes_icon, "setColorFilter", chipInk);
        rv.setTextColor(R.id.widget_quick_mixes_txt, chipInk);
        rv.setOnClickPendingIntent(R.id.widget_quick_mixes, openTargetIntent(app, TARGET_HISTORY, null, 2006));
        return rv;
    }

    // =========================================================================
    // STYLE 9: NT 12 • VOLUME DECK (DEDICATED 1-ROW + COMPACT 2-ROW)
    // =========================================================================
    private static RemoteViews bindNt12Volume(Context resCtx, Context app,
                                              WidgetStateStore.Snapshot snap, int sizeMode) {
        boolean adapt = snap.adaptiveWallpaper;
        int cardBg = adapt ? resCtx.getColor(R.color.widget_monet_surface) : 0xFF9DF1EC;
        int ink = adapt ? resCtx.getColor(R.color.widget_monet_on_surface) : 0xFF002020;
        int btnBg = adapt ? resCtx.getColor(R.color.widget_monet_surface_alt) : 0xFFF4FBF9;
        int btnIcon = adapt ? ink : 0xFF00504E;
        int playBg = adapt ? resCtx.getColor(R.color.widget_monet_accent) : 0xFF00504E;
        int onPlay = adapt ? resCtx.getColor(R.color.widget_monet_on_accent) : 0xFFFFFFFF;
        int barRest = adapt ? resCtx.getColor(R.color.widget_monet_wave_rest) : 0xFF6FC9C4;

        int volPct = readMediaVolumePct(app);
        if (isOneRow(sizeMode)) {
            RemoteViews rv = new RemoteViews(app.getPackageName(), R.layout.widget_nt12_volume_4x1);
            rv.setInt(R.id.widget_card_bg, "setColorFilter", cardBg);
            rv.setViewVisibility(R.id.widget_vol_pct, sizeMode == SIZE_2X1 ? View.GONE : View.VISIBLE);
            rv.setTextViewText(R.id.widget_vol_pct, volPct + "%");
            rv.setTextColor(R.id.widget_vol_pct, ink);

            rv.setInt(R.id.widget_vol_down_bg, "setColorFilter", btnBg);
            rv.setInt(R.id.widget_vol_down_icon, "setColorFilter", btnIcon);
            rv.setOnClickPendingIntent(R.id.widget_vol_down, actionBroadcast(app, ACTION_WIDGET_VOL_DOWN, 2211));

            rv.setInt(R.id.widget_play_bg, "setColorFilter", playBg);
            rv.setImageViewResource(R.id.widget_play_icon, snap.isPlaying ? R.drawable.ic_pause : R.drawable.ic_play);
            rv.setInt(R.id.widget_play_icon, "setColorFilter", onPlay);
            rv.setOnClickPendingIntent(R.id.widget_play_pause, actionBroadcast(app, ACTION_WIDGET_PLAY_PAUSE, 2212));

            rv.setInt(R.id.widget_vol_up_bg, "setColorFilter", btnBg);
            rv.setInt(R.id.widget_vol_up_icon, "setColorFilter", btnIcon);
            rv.setOnClickPendingIntent(R.id.widget_vol_up, actionBroadcast(app, ACTION_WIDGET_VOL_UP, 2213));
            return rv;
        }

        RemoteViews rv = new RemoteViews(app.getPackageName(), R.layout.widget_nt12_volume);
        rv.setInt(R.id.widget_card_bg, "setColorFilter", cardBg);
        rv.setViewVisibility(R.id.widget_vol_label, sizeMode == SIZE_2X2 ? View.GONE : View.VISIBLE);
        rv.setTextColor(R.id.widget_vol_label, ink);
        rv.setTextViewText(R.id.widget_vol_pct, volPct + "%");
        rv.setTextColor(R.id.widget_vol_pct, ink);
        rv.setImageViewBitmap(R.id.widget_nt_vol_img,
                WidgetArtworkRenderer.makeVolumeBars(volPct, playBg, barRest));

        rv.setInt(R.id.widget_vol_down_bg, "setColorFilter", btnBg);
        rv.setInt(R.id.widget_vol_down_icon, "setColorFilter", btnIcon);
        rv.setOnClickPendingIntent(R.id.widget_vol_down, actionBroadcast(app, ACTION_WIDGET_VOL_DOWN, 2201));

        rv.setInt(R.id.widget_play_bg, "setColorFilter", playBg);
        rv.setImageViewResource(R.id.widget_play_icon, snap.isPlaying ? R.drawable.ic_pause : R.drawable.ic_play);
        rv.setInt(R.id.widget_play_icon, "setColorFilter", onPlay);
        rv.setOnClickPendingIntent(R.id.widget_play_pause, actionBroadcast(app, ACTION_WIDGET_PLAY_PAUSE, 2202));

        rv.setInt(R.id.widget_vol_up_bg, "setColorFilter", btnBg);
        rv.setInt(R.id.widget_vol_up_icon, "setColorFilter", btnIcon);
        rv.setOnClickPendingIntent(R.id.widget_vol_up, actionBroadcast(app, ACTION_WIDGET_VOL_UP, 2203));
        return rv;
    }

    // =========================================================================
    // STYLE 10: NT 16 • QUEUE TIMELINE
    // =========================================================================
    private static RemoteViews bindNt16Timeline(Context resCtx, Context app,
                                                WidgetStateStore.Snapshot snap, int sizeMode) {
        boolean adapt = snap.adaptiveWallpaper;
        int cardBg = adapt ? resCtx.getColor(R.color.widget_monet_surface) : 0xFFF4FBF9;
        int ink = adapt ? resCtx.getColor(R.color.widget_monet_on_surface) : 0xFF161D1C;
        int subInk = withAlpha(ink, 0xBB);
        int playBg = adapt ? resCtx.getColor(R.color.widget_monet_accent) : 0xFF00504E;
        int onPlay = adapt ? resCtx.getColor(R.color.widget_monet_on_accent) : 0xFFFFFFFF;

        if (isOneRow(sizeMode)) {
            return bindNtCompactOneRow(app, snap, sizeMode, cardBg, ink, playBg, onPlay, 2610);
        }
        RemoteViews rv = new RemoteViews(app.getPackageName(), R.layout.widget_nt16_timeline);
        rv.setInt(R.id.widget_card_bg, "setColorFilter", cardBg);
        rv.setTextColor(R.id.widget_header_title, ink);

        boolean is2x2 = (sizeMode == SIZE_2X2);
        int maxRows = is2x2 ? 2 : 3;
        List<QueueEntry> rows = resolveUpcomingEntries(app, snap, maxRows);
        int[] rowIds = { R.id.widget_q_row_1, R.id.widget_q_row_2, R.id.widget_q_row_3 };
        int[] dotIds = { R.id.widget_q_dot_1, R.id.widget_q_dot_2, R.id.widget_q_dot_3 };
        int[] titleIds = { R.id.widget_q_title_1, R.id.widget_q_title_2, R.id.widget_q_title_3 };
        int[] artistIds = { R.id.widget_q_artist_1, R.id.widget_q_artist_2, R.id.widget_q_artist_3 };
        int[] durIds = { R.id.widget_q_dur_1, R.id.widget_q_dur_2, R.id.widget_q_dur_3 };
        int[] playIds = { R.id.widget_q_play_1, R.id.widget_q_play_2, R.id.widget_q_play_3 };
        int[] playIconIds = { R.id.widget_q_play_icon_1, R.id.widget_q_play_icon_2, R.id.widget_q_play_icon_3 };

        for (int i = 0; i < 3; i++) {
            rv.setInt(dotIds[i], "setColorFilter", playBg);
            rv.setInt(playIconIds[i], "setColorFilter", ink);
            rv.setTextColor(titleIds[i], ink);
            rv.setTextColor(artistIds[i], subInk);
            rv.setTextColor(durIds[i], ink);
            rv.setViewVisibility(durIds[i], is2x2 ? View.GONE : View.VISIBLE);
            if (i >= maxRows) {
                rv.setViewVisibility(rowIds[i], View.GONE);
            } else if (i < rows.size()) {
                QueueEntry e = rows.get(i);
                rv.setViewVisibility(rowIds[i], View.VISIBLE);
                rv.setTextViewText(titleIds[i], e.title);
                rv.setTextViewText(artistIds[i], e.artist);
                rv.setTextViewText(durIds[i], e.durText);
                PendingIntent pi = e.queueIndex >= 0
                        ? queuePlayBroadcast(app, e.queueIndex, 2600 + i)
                        : openPlayTrackIntent(app, e.videoId, 2620 + i);
                rv.setOnClickPendingIntent(playIds[i], pi);
                rv.setOnClickPendingIntent(rowIds[i], pi);
            } else {
                rv.setViewVisibility(rowIds[i], View.INVISIBLE);
            }
        }
        return rv;
    }

    // =========================================================================
    // STYLE 11: NT 18 • ARC GAUGE (DEDICATED 4x2 + 2x2 + 1-ROW)
    // =========================================================================
    private static RemoteViews bindNt18Arc(Context resCtx, Context app,
                                           WidgetStateStore.Snapshot snap, int sizeMode) {
        boolean adapt = snap.adaptiveWallpaper;
        int cardBg = adapt ? resCtx.getColor(R.color.widget_monet_surface) : 0xFF1A2120;
        int ink = adapt ? resCtx.getColor(R.color.widget_monet_on_surface) : 0xFFDDE4E2;
        int subInk = withAlpha(ink, 0xBB);
        int playBg = adapt ? resCtx.getColor(R.color.widget_monet_accent) : 0xFF81D5D0;
        int onPlay = adapt ? resCtx.getColor(R.color.widget_monet_on_accent) : 0xFF003735;
        int arcRest = adapt ? resCtx.getColor(R.color.widget_monet_wave_rest) : 0xFF334240;

        if (isOneRow(sizeMode)) {
            return bindNtCompactOneRow(app, snap, sizeMode, cardBg, ink, playBg, onPlay, 2820);
        }
        boolean is2x2 = (sizeMode == SIZE_2X2);
        RemoteViews rv = new RemoteViews(app.getPackageName(),
                is2x2 ? R.layout.widget_nt18_arc_2x2 : R.layout.widget_nt18_arc);
        rv.setInt(R.id.widget_card_bg, "setColorFilter", cardBg);
        rv.setImageViewBitmap(R.id.widget_nt_arc_img,
                WidgetArtworkRenderer.makeArcGauge(resCtx, snap.progress,
                        formatTimeMs(snap.positionMs), formatTimeMs(snap.durationMs),
                        playBg, arcRest, ink));
        bindSeekZones(app, rv, 2800);

        rv.setTextViewText(R.id.widget_title, snap.title);
        rv.setTextColor(R.id.widget_title, ink);
        if (!is2x2) {
            rv.setTextViewText(R.id.widget_subtitle, snap.artist);
            rv.setTextColor(R.id.widget_subtitle, subInk);
            rv.setInt(R.id.widget_prev_icon, "setColorFilter", ink);
            rv.setOnClickPendingIntent(R.id.widget_prev, actionBroadcast(app, ACTION_WIDGET_PREV, 2811));
        }

        rv.setInt(R.id.widget_play_bg, "setColorFilter", playBg);
        rv.setImageViewResource(R.id.widget_play_icon, snap.isPlaying ? R.drawable.ic_pause : R.drawable.ic_play);
        rv.setInt(R.id.widget_play_icon, "setColorFilter", onPlay);
        rv.setOnClickPendingIntent(R.id.widget_play_pause, actionBroadcast(app, ACTION_WIDGET_PLAY_PAUSE, 2812));

        rv.setInt(R.id.widget_next_icon, "setColorFilter", ink);
        rv.setOnClickPendingIntent(R.id.widget_next, actionBroadcast(app, ACTION_WIDGET_NEXT, 2813));

        rv.setOnClickPendingIntent(R.id.widget_info_wrap, openPlayerOrAppIntent(app, snap, 2819));
        return rv;
    }

    // =========================================================================
    // QUEUE & HISTORY HELPERS
    // =========================================================================
    private static final class QueueEntry {
        String videoId = "";
        String title = "";
        String artist = "";
        String durText = "";
        int queueIndex = -1;
    }

    private static List<QueueEntry> resolveUpcomingEntries(Context app, WidgetStateStore.Snapshot snap, int max) {
        List<QueueEntry> out = new ArrayList<>();
        try {
            PlayerEngine eng = PlayerEngine.get(app);
            List<KaiTubeModels.VideoItem> up = eng.getQueue();
            if (up != null) {
                for (int i = 0; i < up.size() && out.size() < max; i++) {
                    KaiTubeModels.VideoItem v = up.get(i);
                    if (v == null || v.id == null) continue;
                    QueueEntry e = new QueueEntry();
                    e.videoId = v.id;
                    e.title = (v.title != null && !v.title.isEmpty()) ? v.title : "KaiTube Track";
                    e.artist = WidgetStateStore.cleanArtist(v.channelName, true);
                    e.durText = v.durationSec > 0 ? formatTimeMs(v.durationSec * 1000L) : "";
                    e.queueIndex = i;
                    out.add(e);
                }
            }
        } catch (Throwable ignored) {}
        if (out.size() < max) {
            List<QueueEntry> fallback = resolveHistoryOrLikedEntries(app, max);
            for (QueueEntry f : fallback) {
                if (out.size() >= max) break;
                out.add(f);
            }
        }
        return out;
    }

    private static List<QueueEntry> resolveHistoryOrLikedEntries(Context app, int max) {
        List<QueueEntry> out = new ArrayList<>();
        try {
            List<MusicModels.Track> hist = KaiTubeDb.get(app).getMusicHistory(max);
            if (hist == null || hist.isEmpty()) hist = KaiTubeDb.get(app).getLikedSongs();
            if (hist != null) {
                for (int i = 0; i < hist.size() && out.size() < max; i++) {
                    MusicModels.Track t = hist.get(i);
                    if (t == null || t.videoId == null) continue;
                    QueueEntry e = new QueueEntry();
                    e.videoId = t.videoId;
                    e.title = (t.title != null && !t.title.isEmpty()) ? t.title : "KaiTube Track";
                    e.artist = WidgetStateStore.cleanArtist(t.artist, true);
                    e.durText = (t.durationText != null && !t.durationText.isEmpty())
                            ? t.durationText : (t.durationSec > 0 ? formatTimeMs(t.durationSec * 1000L) : "");
                    e.queueIndex = -1;
                    out.add(e);
                }
            }
        } catch (Throwable ignored) {}
        return out;
    }

    // =========================================================================
    // PENDING INTENT & FORMAT HELPERS
    // =========================================================================
    private static void bindSeekZones(Context app, RemoteViews rv, int baseReqCode) {
        for (int i = 0; i < SEEK_ZONE_IDS.length; i++) {
            rv.setOnClickPendingIntent(SEEK_ZONE_IDS[i],
                    seekBroadcast(app, SEEK_ZONE_FRACS[i], baseReqCode + i));
        }
    }

    private static PendingIntent seekBroadcast(Context app, float fraction, int reqCode) {
        Intent i = new Intent(app, KaiTubeMusicWidget.class);
        i.setAction(ACTION_WIDGET_SEEK);
        i.putExtra(EXTRA_SEEK_FRACTION, fraction);
        return PendingIntent.getBroadcast(app, reqCode, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static PendingIntent queuePlayBroadcast(Context app, int queueIdx, int reqCode) {
        Intent i = new Intent(app, KaiTubeMusicWidget.class);
        i.setAction(ACTION_WIDGET_QUEUE_PLAY);
        i.putExtra(EXTRA_QUEUE_INDEX, queueIdx);
        return PendingIntent.getBroadcast(app, reqCode, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static PendingIntent actionBroadcast(Context app, String action, int reqCode) {
        Intent i = new Intent(app, KaiTubeMusicWidget.class);
        i.setAction(action);
        return PendingIntent.getBroadcast(app, reqCode, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static PendingIntent openTargetIntent(Context app, String target, String moodQuery, int reqCode) {
        Intent i = new Intent(app, MainActivity.class);
        i.putExtra(EXTRA_WIDGET_TARGET, target);
        if (moodQuery != null && !moodQuery.isEmpty()) {
            i.putExtra(EXTRA_MOOD_QUERY, moodQuery);
        }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(app, reqCode, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static PendingIntent openPlayTrackIntent(Context app, String videoId, int reqCode) {
        Intent i = new Intent(app, MainActivity.class);
        i.putExtra(EXTRA_WIDGET_TARGET, TARGET_PLAY_TRACK);
        i.putExtra(EXTRA_WIDGET_VIDEO_ID, videoId != null ? videoId : "");
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(app, reqCode, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static PendingIntent openPlayerOrAppIntent(Context app, WidgetStateStore.Snapshot snap, int reqCode) {
        PlayerEngine eng = PlayerEngine.get(app);
        Intent i;
        if (eng.getCurrentVideo() != null) {
            i = new Intent(app, eng.isMusicSession() ? MusicPlayerActivity.class : PlayerActivity.class);
        } else {
            i = new Intent(app, MainActivity.class);
            if (snap.videoId != null && !snap.videoId.isEmpty()) {
                i.putExtra(EXTRA_WIDGET_TARGET, TARGET_RESUME);
            }
        }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(app, reqCode, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static int readMediaVolumePct(Context app) {
        try {
            AudioManager am = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) {
                int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                int cur = am.getStreamVolume(AudioManager.STREAM_MUSIC);
                if (max > 0) return Math.round((cur * 100f) / max);
            }
        } catch (Throwable ignored) {}
        return 60;
    }

    private static String formatTimeMs(long ms) {
        long sec = Math.max(0L, ms / 1000L);
        long m = sec / 60L;
        long s = sec % 60L;
        return String.format(Locale.US, "%d:%02d", m, s);
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | ((alpha & 0xFF) << 24);
    }

    private static int darken(int color, float factor) {
        int a = (color >>> 24) & 0xFF;
        int r = Math.min(255, Math.max(0, Math.round(((color >>> 16) & 0xFF) * factor)));
        int g = Math.min(255, Math.max(0, Math.round(((color >>> 8) & 0xFF) * factor)));
        int b = Math.min(255, Math.max(0, Math.round((color & 0xFF) * factor)));
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    // =========================================================================
    // ACTION DISPATCHER (ALL 12 STYLES FULLY FUNCTIONAL)
    // =========================================================================
    public static void handleAction(Context ctx, Intent intent) {
        if (ctx == null || intent == null || intent.getAction() == null) return;
        String action = intent.getAction();
        Context app = ctx.getApplicationContext();
        PlayerEngine eng = PlayerEngine.get(app);
        KaiTubeModels.VideoItem cur = eng.getCurrentVideo();

        if (ACTION_WIDGET_SEEK.equals(action)) {
            float frac = intent.getFloatExtra(EXTRA_SEEK_FRACTION, -1f);
            if (cur != null && frac >= 0f && frac <= 1f) {
                long dur = eng.getDurationMs();
                if (dur > 1000L) {
                    eng.seekTo((long) (dur * frac));
                    pushUpdate(ctx);
                }
            }
            return;
        }

        if (ACTION_WIDGET_PLAY_PAUSE.equals(action)) {
            if (cur != null) {
                eng.togglePlayPause();
                pushUpdate(ctx);
            } else {
                Intent i = new Intent(app, MainActivity.class);
                i.putExtra(EXTRA_WIDGET_TARGET, TARGET_RESUME);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                app.startActivity(i);
            }
            return;
        }

        if (ACTION_WIDGET_NEXT.equals(action)) {
            if (cur != null) {
                eng.playNextInQueue();
                pushUpdate(ctx);
            }
            return;
        }

        if (ACTION_WIDGET_PREV.equals(action)) {
            if (cur != null) {
                eng.playPrevious();
                pushUpdate(ctx);
            }
            return;
        }

        if (ACTION_WIDGET_LIKE.equals(action)) {
            WidgetStateStore.Snapshot snap = WidgetStateStore.load(app);
            if (snap.videoId != null && !snap.videoId.isEmpty()) {
                KaiTubeDb db = KaiTubeDb.get(app);
                MusicModels.Track t = new MusicModels.Track();
                t.videoId = snap.videoId;
                t.title = snap.title;
                t.artist = snap.artist;
                t.thumb = snap.thumbUrl;
                boolean nowLiked = db.toggleMusicLike(t);
                WidgetStateStore.save(app, snap.videoId, snap.title, snap.artist,
                        snap.thumbUrl, snap.isMusic, nowLiked, snap.repeatMode, snap.progress);
                pushUpdate(ctx);
            }
            return;
        }

        if (ACTION_WIDGET_REPEAT.equals(action)) {
            if (cur != null) {
                if (eng.isMusicSession()) eng.cycleMusicRepeatMode();
                else eng.setLoopVideo(!eng.isLoopVideo());
                pushUpdate(ctx);
            }
            return;
        }

        if (ACTION_WIDGET_SHUFFLE.equals(action)) {
            if (cur != null) {
                eng.toggleMusicShuffle();
                pushUpdate(ctx);
            } else {
                Intent i = new Intent(app, MainActivity.class);
                i.putExtra(EXTRA_WIDGET_TARGET, TARGET_SHUFFLE_ALL);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                app.startActivity(i);
            }
            return;
        }

        if (ACTION_WIDGET_VOL_UP.equals(action) || ACTION_WIDGET_VOL_DOWN.equals(action)) {
            try {
                AudioManager am = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
                if (am != null) {
                    int dir = ACTION_WIDGET_VOL_UP.equals(action) ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER;
                    am.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, 0);
                }
            } catch (Throwable ignored) {}
            pushUpdate(ctx);
            return;
        }

        if (ACTION_WIDGET_QUEUE_PLAY.equals(action)) {
            int qIdx = intent.getIntExtra(EXTRA_QUEUE_INDEX, -1);
            if (qIdx >= 0) {
                eng.playQueueIndex(qIdx);
                pushUpdate(ctx);
            }
        }
    }

    // =========================================================================
    // WIDGET PINNING & 12-STYLE STUDIO PICKER
    // =========================================================================
    public static void requestPinWidget(Activity act) {
        requestPinWidget(act, true);
    }

    public static void requestPinWidget(Activity act, boolean ignoredLegacyFlag) {
        if (act == null) return;
        AppWidgetManager mgr = AppWidgetManager.getInstance(act);
        ComponentName cn = new ComponentName(act, KaiTubeMusicWidget.class);
        if (mgr != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && mgr.isRequestPinAppWidgetSupported()) {
            try {
                mgr.requestPinAppWidget(cn, null, null);
                return;
            } catch (Throwable ignored) {}
        }
        Toast.makeText(act, "Long-press Home Screen → Widgets → KaiTube Music", Toast.LENGTH_LONG).show();
    }

    public static void showWidgetStudioSheet(final Activity act, final Runnable onStyleChanged) {
        if (act == null) return;
        UiKit.showSheet(act, "Widget Style (12 Styles)",
                new UiKit.SheetContentBuilder() {
                    @Override
                    public void build(android.widget.LinearLayout body, final android.app.Dialog dialog) {
                        final int cur = WidgetStateStore.getStyle(act);
                        final boolean adaptOn = WidgetStateStore.isAdaptiveWallpaper(act);

                        body.addView(UiKit.sheetRow(act, R.drawable.ic_sun,
                                "Adaptive Wallpaper",
                                null,
                                adaptOn ? "ON" : "OFF",
                                adaptOn,
                                new Runnable() {
                                    @Override
                                    public void run() {
                                        boolean next = !WidgetStateStore.isAdaptiveWallpaper(act);
                                        WidgetStateStore.setAdaptiveWallpaper(act, next);
                                        pushUpdate(act);
                                        dialog.dismiss();
                                        if (onStyleChanged != null) onStyleChanged.run();
                                    }
                                }));
                        body.addView(UiKit.divider(act));

                        int[] icons = {
                                R.drawable.ic_sun,      // 0: Material You Expressive
                                R.drawable.ic_music,    // 1: NT 1 • Big Type
                                R.drawable.ic_audio,    // 2: NT 3 • Wavy Seek
                                R.drawable.ic_play,     // 3: NT 5 • Mega Play
                                R.drawable.ic_album,    // 4: NT 6 • Control Pad
                                R.drawable.ic_music,    // 5: NT 7 • Progress Pill
                                R.drawable.ic_shuffle,  // 6: NT 8 • Mood Chips
                                R.drawable.ic_timer,    // 7: NT 9 • Clock + Music
                                R.drawable.ic_search,   // 8: NT 10 • Search Bar
                                R.drawable.ic_audio,    // 9: NT 12 • Volume Deck
                                R.drawable.ic_queue,    // 10: NT 16 • Queue Timeline
                                R.drawable.ic_speed     // 11: NT 18 • Arc Gauge
                        };

                        for (int i = 0; i < WidgetStateStore.STYLE_COUNT; i++) {
                            final int styleId = i;
                            body.addView(UiKit.sheetRow(act, icons[i],
                                    WidgetStateStore.getStyleName(styleId),
                                    null,
                                    cur == styleId ? "Active" : null,
                                    cur == styleId,
                                    new Runnable() {
                                        @Override
                                        public void run() {
                                            WidgetStateStore.setStyle(act, styleId);
                                            pushUpdate(act);
                                            dialog.dismiss();
                                            if (onStyleChanged != null) onStyleChanged.run();
                                        }
                                    }));
                            if (i < WidgetStateStore.STYLE_COUNT - 1) body.addView(UiKit.divider(act));
                        }

                        body.addView(UiKit.divider(act));
                        body.addView(UiKit.sheetRow(act, R.drawable.ic_pin,
                                "Add to Home Screen",
                                null,
                                null, false, new Runnable() {
                                    @Override
                                    public void run() {
                                        dialog.dismiss();
                                        requestPinWidget(act);
                                    }
                                }));
                    }
                });
    }
}
