package com.kaitube;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Dedicated Multi-Card Music Settings Hub for KaiTube:
 *  - Audio & 4K Music Video Quality + Offline Download Quality / Wi-Fi Only
 *  - Music Brain Engine + Custom Canvas Visual Taste Graph (Top Artists + Time-of-Day Vibe)
 *  - Studio Sound & 5-Band Equalizer shortcut
 *  - Isolated Offline Music Storage Manager
 *  - Player, Instant Pre-Cache, Lyrics & Ambient Color preferences
 *  - Music-Only JSON Backup & Restore (Liked Songs, Playlists, History, Brain Profile, EQ)
 */
public class MusicSettingsActivity extends Activity {

    private static final String MUSIC_PREFS = "kaitube_music_settings_v1";
    public static final String KEY_AUDIO_STREAM_QUALITY = "audio_stream_quality"; // 0=High, 1=Standard, 2=Data Saver
    public static final String KEY_VIDEO_QUALITY = "music_video_quality";         // 2160, 1440, 1080, 720, 480
    public static final String KEY_INFINITE_RADIO = "music_infinite_radio";
    public static final String KEY_PRECACHE_NEXT = "music_precache_next";
    public static final String KEY_LYRICS_AUTOSCROLL = "music_lyrics_autoscroll";
    public static final String KEY_AMBIENT_COLOR = "music_ambient_color";

    private static final int REQ_EXPORT_BACKUP = 7101;
    private static final int REQ_IMPORT_BACKUP = 7102;
    private static final int REQ_IMPORT_EXTERNAL = 7103;

    private static final String[] AUDIO_QUALITIES = {
            "High (Best Available)", "Standard (128 kbps)", "Data Saver (Low)"
    };
    private static final int[] VIDEO_QUALITY_VALUES = {2160, 1440, 1080, 720, 480};
    private static final String[] VIDEO_QUALITY_LABELS = {
            "4K Ultra HD (2160p)", "2K Quad HD (1440p)", "Full HD (1080p)", "HD (720p)", "Standard (480p)"
    };

    private LinearLayout contentCol;
    private MiniPlayerHost miniPlayerHost;
    private SharedPreferences musicPrefs;
    private boolean skipFirstResume = true;
    private final java.util.concurrent.ExecutorService statsIo = java.util.concurrent.Executors.newSingleThreadExecutor();
    private final android.os.Handler uiHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private int rebuildSeq = 0;

    public static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(MUSIC_PREFS, Context.MODE_PRIVATE);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ThemeManager.styleWindow(this);
        musicPrefs = prefs(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(ThemeManager.bgColor(this));

        // Top Bar
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        int topPad = UiKit.statusBarHeight(this) + UiKit.dp(this, 8);
        topBar.setPadding(UiKit.dp(this, 10), topPad, UiKit.dp(this, 14), UiKit.dp(this, 10));

        ImageView backBtn = UiKit.iconButton(this, R.drawable.ic_back, 22, 42,
                ThemeManager.textPrimary(this), new Runnable() {
    @Override
                    public void run() {
                        finish();
                        AnimKit.transitionPop(MusicSettingsActivity.this);
    }
                });
        topBar.addView(backBtn);

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.setPadding(UiKit.dp(this, 6), 0, 0, 0);
        TextView title = UiKit.label(this, "Music Settings", 20f,
                ThemeManager.textPrimary(this), UiKit.fontBold(this));
        TextView sub = UiKit.label(this, "KaiTube Music • v8.31.0", 12f,
                ThemeManager.textMuted(this), UiKit.fontRegular(this));
        titleCol.addView(title);
        titleCol.addView(sub);
        topBar.addView(titleCol, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        // Quick jump to general App / Video Settings
        TextView appBtn = UiKit.label(this, "App Theme", 12f,
                ThemeManager.textPrimary(this), UiKit.fontSemiBold(this));
        appBtn.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 7), UiKit.dp(this, 12), UiKit.dp(this, 7));
        appBtn.setBackground(UiKit.roundedRect(ThemeManager.surface2Color(this),
                UiKit.dp(this, 16), ThemeManager.lineColor(this), 1));
        appBtn.setOnClickListener(new View.OnClickListener() {
    @Override
            public void onClick(View v) {
                startActivity(new Intent(MusicSettingsActivity.this, SettingsActivity.class));
                AnimKit.transitionPush(MusicSettingsActivity.this);
    }
                });
        AnimKit.applyPressScale(appBtn);
        topBar.addView(appBtn);

        root.addView(topBar, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        contentCol = new LinearLayout(this);
        contentCol.setOrientation(LinearLayout.VERTICAL);
        contentCol.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 6), UiKit.dp(this, 16), UiKit.dp(this, 96));
        scroll.addView(contentCol);

        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        miniPlayerHost = MiniPlayerHost.attach(this);
        rebuildCards();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (miniPlayerHost != null) miniPlayerHost.onResume();
        if (skipFirstResume) {
            skipFirstResume = false;
            return;
        }
        if (contentCol != null) rebuildCards();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (miniPlayerHost != null) miniPlayerHost.onPause();
    }

    @Override
    protected void onDestroy() {
        if (miniPlayerHost != null) miniPlayerHost.onDestroy();
        statsIo.shutdownNow();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        super.onBackPressed();
        AnimKit.transitionPop(this);
    }

    private void rebuildCards() {
        final int seq = ++rebuildSeq;
        statsIo.execute(new Runnable() {
    @Override
                    public void run() {
                final MusicBrainEngine brain = MusicBrainEngine.get(MusicSettingsActivity.this);
                final MusicBrainEngine.BrainSnapshot snap = brain.getSnapshot();
                final MusicDownloadManager dlMgr = MusicDownloadManager.get(MusicSettingsActivity.this);
                final MusicEqualizerManager eqMgr = MusicEqualizerManager.get(MusicSettingsActivity.this);
                final KaiTubeDb db = KaiTubeDb.get(MusicSettingsActivity.this);

                final List<MusicModels.Track> offlineTracks = dlMgr.getOfflineTracks();
                final long offlineBytes = dlMgr.getTotalOfflineBytes();
                final int likedCount = db.getLikedSongs().size();
                final int playlistCount = db.getMusicPlaylists().size();

                uiHandler.post(new Runnable() {
    @Override
                    public void run() {
                        if (isFinishing() || contentCol == null || seq != rebuildSeq) return;
                        renderCardsUi(snap, dlMgr, eqMgr, offlineTracks, offlineBytes, likedCount, playlistCount);
    }
                });
    }
                });
    }

    private void renderCardsUi(final MusicBrainEngine.BrainSnapshot snap,
                               final MusicDownloadManager dlMgr,
                               final MusicEqualizerManager eqMgr,
                               List<MusicModels.Track> offlineTracks,
                               long offlineBytes,
                               int likedCount,
                               int playlistCount) {
        contentCol.removeAllViews();

        // 0. Live Stats Hero Strip (Songs Played | Listen Time | Offline Songs)
        LinearLayout statRow = new LinearLayout(this);
        statRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams srLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        srLp.bottomMargin = UiKit.dp(this, 14);

        statRow.addView(miniStatTile(String.valueOf(snap.totalSongsPlayed), "Songs Played", ThemeManager.accent(this)),
                weightedStatLp(0, 6));
        statRow.addView(miniStatTile(formatListenTime(snap.totalListenSec), "Listen Time", 0xFF6366F1),
                weightedStatLp(3, 3));
        statRow.addView(miniStatTile(String.valueOf(offlineTracks.size()), "Offline Songs", 0xFF10B981),
                weightedStatLp(6, 0));
        contentCol.addView(statRow, srLp);

        // 0b. Card: Player Themes & Studio
        contentCol.addView(settingsCard(
                R.drawable.ic_sun, 0xFFF59E0B,
                "Player Themes & Studio",
                MusicPlayerStylePrefs.summary(this),
                null,
                new Runnable() {
    @Override
                    public void run() {
                        startActivity(new Intent(MusicSettingsActivity.this, PlayerThemeStudioActivity.class));
                AnimKit.transitionPush(MusicSettingsActivity.this);
    }
                }));

        // 0b2. Card: Home Screen Widgets (3-Style Adaptive + 1-Tap Pin)
        contentCol.addView(settingsCard(
                R.drawable.ic_home, 0xFF14B8A6,
                "Home Screen Widgets",
                WidgetStateStore.getStyleSummary(this),
                null,
                new Runnable() {
    @Override
                    public void run() {
                        KaiTubeWidgetHelper.showWidgetStudioSheet(MusicSettingsActivity.this, new Runnable() {
                            @Override
                            public void run() {
                                rebuildCards();
                            }
                        });
    }
                }));

        // 0c. Card: System & Lyrics Fonts (Global App Font + Hindi/English Lyrics Fonts)
        contentCol.addView(settingsCard(
                R.drawable.ic_music, 0xFF6366F1,
                "Fonts & Lyrics Typography",
                ThemeManager.getAppFontName(this) + " • Lyrics: " + MusicPlayerStylePrefs.getLyricsFontName(this),
                null,
                new Runnable() {
    @Override
                    public void run() {
                        showFontsStudioSheet();
    }
                }));

        // 1. Card: Audio & 4K Video Quality
        int aqIdx = musicPrefs.getInt(KEY_AUDIO_STREAM_QUALITY, 0);
        int vqVal = musicPrefs.getInt(KEY_VIDEO_QUALITY, ThemeManager.defaultQuality(this));
        String vqLabel = vqVal >= 2160 ? "4K" : (vqVal + "p");
        contentCol.addView(settingsCard(
                R.drawable.ic_audio, 0xFFEC4899,
                "Audio & 4K Video Quality",
                "Audio: " + shortQuality(aqIdx) + " • Video: " + vqLabel
                        + " • Download: " + shortQuality(dlMgr.getDownloadQuality()),
                vqLabel,
                new Runnable() {
    @Override
                    public void run() {
                        showQualitySheet();
    }
                }));

        // 2. Card: Music Brain & Visual Taste Graph
        String topArtistPreview = snap.topArtists.isEmpty()
                ? null
                : ("Top: " + snap.topArtists.get(0).displayName);
        contentCol.addView(settingsCard(
                R.drawable.ic_explore, 0xFF8B5CF6,
                "Recommendation Engine & Taste Graph",
                topArtistPreview,
                null,
                new Runnable() {
    @Override
                    public void run() {
                        showTasteGraphSheet();
    }
                }));

        // 3. Card: Studio Equalizer & Bass Boost
        String eqPreset = eqMgr.getPresetIndex() >= 0 && eqMgr.getPresetIndex() < MusicEqualizerManager.PRESET_NAMES.length
                ? MusicEqualizerManager.PRESET_NAMES[eqMgr.getPresetIndex()] : "Flat";
        contentCol.addView(settingsCard(
                R.drawable.ic_equalizer, 0xFFF59E0B,
                "Studio Equalizer & Bass Boost",
                eqMgr.isEnabled() ? (eqPreset + " • Bass " + (eqMgr.getBassStrength() / 10) + "%") : null,
                null,
                new Runnable() {
    @Override
                    public void run() {
                        MusicEqualizerManager.showEqualizerSheet(
                                MusicSettingsActivity.this, PlayerEngine.get(MusicSettingsActivity.this).getAudioSessionId());
    }
                }));

        // 4. Card: Offline Music & Storage
        String storageSub = offlineTracks.isEmpty()
                ? "No offline songs yet"
                : offlineTracks.size() + (offlineTracks.size() == 1 ? " song" : " songs")
                  + " • " + UiKit.formatBytes(offlineBytes) + " used";
        contentCol.addView(settingsCard(
                R.drawable.ic_download, 0xFF10B981,
                "Offline Music & Storage",
                storageSub,
                offlineBytes > 0 ? UiKit.formatBytes(offlineBytes) : "0 B",
                new Runnable() {
    @Override
                    public void run() {
                        showOfflineStorageSheet();
    }
                }));

        // 5. Card: Player, Instant Pre-Cache & Lyrics
        contentCol.addView(settingsCard(
                R.drawable.ic_music, 0xFF3B82F6,
                "Player, Instant Skip & Lyrics",
                null,
                null,
                new Runnable() {
    @Override
                    public void run() {
                        showPlayerPrefsSheet();
    }
                }));

        // 6. Card: Backup & Restore (Music Only JSON)
        contentCol.addView(settingsCard(
                R.drawable.ic_library, 0xFF06B6D4,
                "Backup & Restore Music Data",
                likedCount + " liked • " + playlistCount + " playlists",
                null,
                new Runnable() {
    @Override
                    public void run() {
                        showBackupRestoreSheet();
    }
                }));
    }

    // ==================== CARD 1: AUDIO & 4K VIDEO QUALITY ====================

    private void showWidgetsSheet() {
        UiKit.showSheet(this, "Home Screen Widgets",
                new UiKit.SheetContentBuilder() {
                    @Override
                    public void build(LinearLayout body, final android.app.Dialog dialog) {
                        body.addView(UiKit.sheetRow(MusicSettingsActivity.this, R.drawable.ic_play,
                                "Now Playing Bar (4×1)",
                                "Compact ambient bar with album art & playback controls",
                                null, false, new Runnable() {
                                    @Override
                                    public void run() {
                                        dialog.dismiss();
                                        KaiTubeWidgetHelper.requestPinWidget(MusicSettingsActivity.this, false);
                                    }
                                }));
                        body.addView(UiKit.divider(MusicSettingsActivity.this));
                        body.addView(UiKit.sheetRow(MusicSettingsActivity.this, R.drawable.ic_music,
                                "Music Studio Card (4×2)",
                                "Full-bleed ambient art, Like, Repeat & Quick-Launch pills",
                                null, false, new Runnable() {
                                    @Override
                                    public void run() {
                                        dialog.dismiss();
                                        KaiTubeWidgetHelper.requestPinWidget(MusicSettingsActivity.this, true);
                                    }
                                }));
                    }
                });
    }

    private void showQualitySheet() {
        final MusicDownloadManager dlMgr = MusicDownloadManager.get(this);
        UiKit.showBottomSheet(this, "Audio & 4K Video Quality",
                null,
                new UiKit.SheetContentBuilder() {
    @Override
                    public void build(final LinearLayout body, final Dialog dialog) {
                        int aq = musicPrefs.getInt(KEY_AUDIO_STREAM_QUALITY, 0);
                        body.addView(UiKit.sheetRow(MusicSettingsActivity.this, R.drawable.ic_audio,
                                "Audio Streaming Quality", AUDIO_QUALITIES[Math.max(0, Math.min(2, aq))],
                                shortQuality(aq), false, new Runnable() {
    @Override
                    public void run() {
                                        dialog.dismiss();
                                        showAudioStreamPicker();
    }
                }));

                        int vq = musicPrefs.getInt(KEY_VIDEO_QUALITY, ThemeManager.defaultQuality(MusicSettingsActivity.this));
                        body.addView(UiKit.sheetRow(MusicSettingsActivity.this, R.drawable.ic_fullscreen,
                                "Music video quality",
                null,
                                vq >= 2160 ? "4K" : (vq + "p"), false, new Runnable() {
    @Override
                    public void run() {
                                        dialog.dismiss();
                                        showVideoQualityPicker();
    }
                }));

                        int dq = dlMgr.getDownloadQuality();
                        body.addView(UiKit.sheetRow(MusicSettingsActivity.this, R.drawable.ic_download,
                                "Offline Download Quality",
                                MusicDownloadManager.QUALITY_LABELS[Math.max(0, Math.min(2, dq))],
                                shortQuality(dq), false, new Runnable() {
    @Override
                    public void run() {
                                        dialog.dismiss();
                                        showDownloadQualityPicker();
    }
                }));

                        body.addView(UiKit.settingToggleRow(MusicSettingsActivity.this,
                                "Download Over Wi-Fi Only",
                null,
                                dlMgr.isWifiOnly(),
                                new UiKit.ToggleCallback() {
    @Override
                                    public void onChanged(boolean value) {
                                        dlMgr.setWifiOnly(value);
        rebuildCards();
    }
                }));
    }
                });
    }

    private void showAudioStreamPicker() {
        final int cur = musicPrefs.getInt(KEY_AUDIO_STREAM_QUALITY, 0);
        UiKit.showBottomSheet(this, "Audio Streaming Quality", null,
                new UiKit.SheetContentBuilder() {
    @Override
                    public void build(LinearLayout body, final Dialog dialog) {
                        for (int i = 0; i < AUDIO_QUALITIES.length; i++) {
                            final int idx = i;
                            body.addView(UiKit.sheetRow(MusicSettingsActivity.this,
                                    cur == idx ? R.drawable.ic_check : R.drawable.ic_audio,
                                    AUDIO_QUALITIES[i], null, null, cur == idx, new Runnable() {
    @Override
                    public void run() {
                                        dialog.dismiss();
                                            musicPrefs.edit().putInt(KEY_AUDIO_STREAM_QUALITY, idx).apply();
        rebuildCards();
                                            Toast.makeText(MusicSettingsActivity.this,
                                                    "Audio quality: " + AUDIO_QUALITIES[idx], Toast.LENGTH_SHORT).show();
    }
                }));
    }
    }
                });
    }

    private void showVideoQualityPicker() {
        final int cur = musicPrefs.getInt(KEY_VIDEO_QUALITY, ThemeManager.defaultQuality(this));
        UiKit.showBottomSheet(this, "Music Video Quality", null,
                new UiKit.SheetContentBuilder() {
    @Override
                    public void build(LinearLayout body, final Dialog dialog) {
                        for (int i = 0; i < VIDEO_QUALITY_VALUES.length; i++) {
                            final int val = VIDEO_QUALITY_VALUES[i];
                            final String lbl = VIDEO_QUALITY_LABELS[i];
                            boolean sel = cur == val;
                            body.addView(UiKit.sheetRow(MusicSettingsActivity.this,
                                    sel ? R.drawable.ic_check : R.drawable.ic_fullscreen,
                                    lbl, null, val >= 2160 ? "4K" : null, sel, new Runnable() {
    @Override
                    public void run() {
                                        dialog.dismiss();
                                            musicPrefs.edit().putInt(KEY_VIDEO_QUALITY, val).apply();
                                            getSharedPreferences("kaitube_prefs", Context.MODE_PRIVATE)
                                                    .edit().putInt(ThemeManager.KEY_DEFAULT_QUALITY, val).apply();
        rebuildCards();
                                            Toast.makeText(MusicSettingsActivity.this,
                                                    "Music Video quality set to " + lbl, Toast.LENGTH_SHORT).show();
    }
                }));
    }
    }
                });
    }

    private void showDownloadQualityPicker() {
        final MusicDownloadManager dlMgr = MusicDownloadManager.get(this);
        final int cur = dlMgr.getDownloadQuality();
        UiKit.showBottomSheet(this, "Offline Download Quality", null,
                new UiKit.SheetContentBuilder() {
    @Override
                    public void build(LinearLayout body, final Dialog dialog) {
                        for (int i = 0; i < MusicDownloadManager.QUALITY_LABELS.length; i++) {
                            final int idx = i;
                            body.addView(UiKit.sheetRow(MusicSettingsActivity.this,
                                    cur == idx ? R.drawable.ic_check : R.drawable.ic_download,
                                    MusicDownloadManager.QUALITY_LABELS[i], null, null, cur == idx, new Runnable() {
    @Override
                    public void run() {
                                        dialog.dismiss();
                                            dlMgr.setDownloadQuality(idx);
        rebuildCards();
                                            Toast.makeText(MusicSettingsActivity.this,
                                                    "Download quality updated", Toast.LENGTH_SHORT).show();
    }
                }));
    }
    }
                });
    }

    // ==================== CARD 2: MUSIC BRAIN & VISUAL TASTE GRAPH ====================

    private void showTasteGraphSheet() {
        final MusicBrainEngine brain = MusicBrainEngine.get(this);
                final MusicBrainEngine.BrainSnapshot snap = brain.getSnapshot();

        UiKit.showBottomSheet(this, "Recommendations & Stats",
                snap.totalSongsPlayed + " plays",
                new UiKit.SheetContentBuilder() {
    @Override
                    public void build(LinearLayout body, final Dialog dialog) {
                        // Learning Toggle
                        body.addView(UiKit.settingToggleRow(MusicSettingsActivity.this,
                                "Personalize recommendations",
                null,
                                snap.learningEnabled,
                                new UiKit.ToggleCallback() {
    @Override
                                    public void onChanged(boolean value) {
                                        brain.setLearningEnabled(value);
        rebuildCards();
    }
                }));

                        // Song Languages quick picker
                        List<String> langs = brain.getPreferredLanguages();
                        String langSub = langs.isEmpty()
                                ? "Choose song languages (Hindi, Punjabi, English...)"
                                : android.text.TextUtils.join(", ", langs);
                        body.addView(UiKit.sheetRow(MusicSettingsActivity.this, R.drawable.ic_explore,
                                "Song Languages",
                                langSub,
                                langs.isEmpty() ? "SET" : String.valueOf(langs.size()), false, new Runnable() {
    @Override
                    public void run() {
                                        dialog.dismiss();
                                        MusicTasteOnboarding.showLanguagesSheet(MusicSettingsActivity.this, new Runnable() {
    @Override
                    public void run() {
                                                MusicHubController.markTasteDirty();
        rebuildCards();
    }
                });
    }
                }));

                        // Personalize Artists, Languages & Moods (re-open full onboarding anytime)
                        int prefA = brain.getPreferredArtists().size();
                        int prefM = brain.getPreferredMoods().size();
                        int prefL = langs.size();
                        String tasteSub = (prefA == 0 && prefM == 0 && prefL == 0)
                                ? "Pick languages, artists & moods"
                                : (prefL + " languages • " + prefA + " artists • " + prefM + " moods");
                        body.addView(UiKit.sheetRow(MusicSettingsActivity.this, R.drawable.ic_music,
                                "Artists, Languages & Moods",
                                tasteSub,
                                "EDIT", false, new Runnable() {
    @Override
                    public void run() {
                                        dialog.dismiss();
                                        MusicTasteOnboarding.show(MusicSettingsActivity.this, false, new Runnable() {
    @Override
                    public void run() {
                                                MusicHubController.markTasteDirty();
        rebuildCards();
    }
                });
    }
                }));

                        // Graph 1: Top Artists Horizontal Bar Chart
                        TextView g1 = UiKit.label(MusicSettingsActivity.this,
                                "TOP ARTISTS AFFINITY GRAPH", 11.5f,
                                ThemeManager.textMuted(MusicSettingsActivity.this), UiKit.fontBold(MusicSettingsActivity.this));
                        g1.setLetterSpacing(0.08f);
                        g1.setPadding(UiKit.dp(MusicSettingsActivity.this, 4), UiKit.dp(MusicSettingsActivity.this, 12),
                                0, UiKit.dp(MusicSettingsActivity.this, 6));
                        body.addView(g1);

                        if (snap.topArtists.isEmpty()) {
                            TextView empty = UiKit.label(MusicSettingsActivity.this,
                                    "Listen to a few songs to populate your live artist taste bars.",
                                    13f, ThemeManager.textMuted(MusicSettingsActivity.this),
                                    UiKit.fontRegular(MusicSettingsActivity.this));
                            empty.setPadding(UiKit.dp(MusicSettingsActivity.this, 8), UiKit.dp(MusicSettingsActivity.this, 10),
                                    UiKit.dp(MusicSettingsActivity.this, 8), UiKit.dp(MusicSettingsActivity.this, 12));
                            body.addView(empty);
                        } else {
                            int rows = Math.min(6, snap.topArtists.size());
                            TopArtistsGraphView artistGraph = new TopArtistsGraphView(MusicSettingsActivity.this, snap.topArtists);
                            artistGraph.setBackground(UiKit.roundedRect(
                                    ThemeManager.surface2Color(MusicSettingsActivity.this),
                                    UiKit.dp(MusicSettingsActivity.this, 14),
                                    ThemeManager.lineColor(MusicSettingsActivity.this), 1));
                            LinearLayout.LayoutParams agLp = new LinearLayout.LayoutParams(
                                    LinearLayout.LayoutParams.MATCH_PARENT,
                                    UiKit.dp(MusicSettingsActivity.this, rows * 36 + 22));
                            agLp.bottomMargin = UiKit.dp(MusicSettingsActivity.this, 12);
                            body.addView(artistGraph, agLp);
    }

                        // Graph 2: Time-of-Day Listening Vibe Chart
                        TextView g2 = UiKit.label(MusicSettingsActivity.this,
                                "LISTENING RHYTHM BY TIME OF DAY", 11.5f,
                                ThemeManager.textMuted(MusicSettingsActivity.this), UiKit.fontBold(MusicSettingsActivity.this));
                        g2.setLetterSpacing(0.08f);
                        g2.setPadding(UiKit.dp(MusicSettingsActivity.this, 4), UiKit.dp(MusicSettingsActivity.this, 6),
                                0, UiKit.dp(MusicSettingsActivity.this, 6));
                        body.addView(g2);

                        TimeVibeGraphView vibeGraph = new TimeVibeGraphView(MusicSettingsActivity.this, snap.timeBuckets);
                        vibeGraph.setBackground(UiKit.roundedRect(
                                    ThemeManager.surface2Color(MusicSettingsActivity.this),
                                    UiKit.dp(MusicSettingsActivity.this, 14),
                                    ThemeManager.lineColor(MusicSettingsActivity.this), 1));
                        LinearLayout.LayoutParams vgLp = new LinearLayout.LayoutParams(
                                    LinearLayout.LayoutParams.MATCH_PARENT,
                                UiKit.dp(MusicSettingsActivity.this, 148));
                        vgLp.bottomMargin = UiKit.dp(MusicSettingsActivity.this, 12);
                        body.addView(vibeGraph, vgLp);

                        // Reset Music Brain
                        body.addView(UiKit.sheetRow(MusicSettingsActivity.this, R.drawable.ic_trash,
                                "Reset recommendations",
                null,
                                null, false, new Runnable() {
    @Override
                    public void run() {
                                        dialog.dismiss();
                                        brain.resetBrain();
        rebuildCards();
                                            Toast.makeText(MusicSettingsActivity.this,
                                                "Recommendations reset", Toast.LENGTH_SHORT).show();
    }
                }));
    }
                });
    }

    // ==================== CARD 4: OFFLINE MUSIC STORAGE ====================

    private void showOfflineStorageSheet() {
        final MusicDownloadManager dlMgr = MusicDownloadManager.get(this);
        final List<MusicModels.Track> offline = dlMgr.getOfflineTracks();
        final long bytes = dlMgr.getTotalOfflineBytes();

        UiKit.showBottomSheet(this, "Offline Music Storage",
                offline.size() + " songs • " + UiKit.formatBytes(bytes),
                new UiKit.SheetContentBuilder() {
    @Override
                    public void build(LinearLayout body, final Dialog dialog) {
                        body.addView(UiKit.sheetRow(MusicSettingsActivity.this, R.drawable.ic_music,
                                "Open Offline Music Library",
                null,
                                String.valueOf(offline.size()), false, new Runnable() {
    @Override
                    public void run() {
                                        dialog.dismiss();
                                        Intent i = new Intent(MusicSettingsActivity.this, MusicCollectionActivity.class);
                                        i.putExtra(MusicCollectionActivity.EXTRA_LOCAL_MODE, "offline");
                                        startActivity(i);
                AnimKit.transitionPush(MusicSettingsActivity.this);
    }
                }));

                        body.addView(UiKit.sheetRow(MusicSettingsActivity.this, R.drawable.ic_trash,
                                "Clear All Offline Music",
                                UiKit.formatBytes(bytes),
                                null, false, new Runnable() {
    @Override
                    public void run() {
                                        dialog.dismiss();
                                        dlMgr.clearAllOfflineMusic();
        rebuildCards();
                                            Toast.makeText(MusicSettingsActivity.this,
                                                "All Offline Music cleared", Toast.LENGTH_SHORT).show();
    }
                }));
    }
                });
    }

    // ==================== CARD 0c: SYSTEM & LYRICS FONTS STUDIO ====================

    private void showFontsStudioSheet() {
        UiKit.showBottomSheet(this, "Fonts & Lyrics Typography",
                null,
                new UiKit.SheetContentBuilder() {
    @Override
                    public void build(final LinearLayout body, final Dialog dialog) {
                        // 1. Global App System Font (Both Video & Music tabs)
                        body.addView(UiKit.sectionHeader(MusicSettingsActivity.this, "App System Font (Video & Music)"));
                        int curAppFont = ThemeManager.getAppFont(MusicSettingsActivity.this);
                        for (int i = 0; i < ThemeManager.APP_FONT_NAMES.length; i++) {
                            final int fId = i;
                            boolean sel = (fId == curAppFont);
                            LinearLayout row = new LinearLayout(MusicSettingsActivity.this);
                            row.setOrientation(LinearLayout.HORIZONTAL);
                            row.setGravity(Gravity.CENTER_VERTICAL);
                            row.setPadding(UiKit.dp(MusicSettingsActivity.this, 14), UiKit.dp(MusicSettingsActivity.this, 11),
                                    UiKit.dp(MusicSettingsActivity.this, 14), UiKit.dp(MusicSettingsActivity.this, 11));
                            row.setBackground(UiKit.roundedRect(
                                    sel ? ThemeManager.surfaceAltColor(MusicSettingsActivity.this) : ThemeManager.surfaceColor(MusicSettingsActivity.this),
                                    UiKit.dp(MusicSettingsActivity.this, 14),
                                    sel ? UiKit.dp(MusicSettingsActivity.this, 1) : 1,
                                    sel ? ThemeManager.accent(MusicSettingsActivity.this) : ThemeManager.lineColor(MusicSettingsActivity.this)));

                            LinearLayout col = new LinearLayout(MusicSettingsActivity.this);
                            col.setOrientation(LinearLayout.VERTICAL);
                            col.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                            col.addView(UiKit.label(MusicSettingsActivity.this, ThemeManager.APP_FONT_NAMES[i], 14.5f,
                                    sel ? ThemeManager.accent(MusicSettingsActivity.this) : ThemeManager.textPrimary(MusicSettingsActivity.this),
                                    UiKit.resolveFontForId(MusicSettingsActivity.this, fId, 3)));
                            col.addView(UiKit.label(MusicSettingsActivity.this, "KaiTube • Video & Music", 11.5f,
                                    ThemeManager.textMuted(MusicSettingsActivity.this),
                                    UiKit.resolveFontForId(MusicSettingsActivity.this, fId, 0)));
                            row.addView(col);

                            if (sel) {
                                row.addView(UiKit.iconView(MusicSettingsActivity.this, R.drawable.ic_check, 18,
                                        ThemeManager.accent(MusicSettingsActivity.this)));
    }
                            row.setOnClickListener(new View.OnClickListener() {
    @Override
            public void onClick(View v) {
                                    ThemeManager.setAppFont(MusicSettingsActivity.this, fId);
                                        dialog.dismiss();
        rebuildCards();
    }
                });
                            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                            rlp.bottomMargin = UiKit.dp(MusicSettingsActivity.this, 7);
                            body.addView(row, rlp);
    }

                        // 2. Hindi & English Lyrics Fonts with live bilingual preview
                        body.addView(UiKit.sectionHeader(MusicSettingsActivity.this, "Lyrics Fonts (Hindi & English)"));
                        int curLyrFont = MusicPlayerStylePrefs.getLyricsFont(MusicSettingsActivity.this);
                        for (int i = 0; i < MusicPlayerStylePrefs.LYRICS_FONT_NAMES.length; i++) {
                            final int lfId = i;
                            boolean sel = (lfId == curLyrFont);
                            LinearLayout card = new LinearLayout(MusicSettingsActivity.this);
                            card.setOrientation(LinearLayout.VERTICAL);
                            card.setPadding(UiKit.dp(MusicSettingsActivity.this, 14), UiKit.dp(MusicSettingsActivity.this, 11),
                                    UiKit.dp(MusicSettingsActivity.this, 14), UiKit.dp(MusicSettingsActivity.this, 11));
                            card.setBackground(UiKit.roundedRect(
                                    sel ? ThemeManager.surfaceAltColor(MusicSettingsActivity.this) : ThemeManager.surfaceColor(MusicSettingsActivity.this),
                                    UiKit.dp(MusicSettingsActivity.this, 14),
                                    sel ? UiKit.dp(MusicSettingsActivity.this, 1) : 1,
                                    sel ? ThemeManager.accent(MusicSettingsActivity.this) : ThemeManager.lineColor(MusicSettingsActivity.this)));

                            LinearLayout top = new LinearLayout(MusicSettingsActivity.this);
                            top.setOrientation(LinearLayout.HORIZONTAL);
                            top.setGravity(Gravity.CENTER_VERTICAL);
                            TextView nameTv = UiKit.label(MusicSettingsActivity.this,
                                    MusicPlayerStylePrefs.LYRICS_FONT_NAMES[i], 13.5f,
                                    sel ? ThemeManager.accent(MusicSettingsActivity.this) : ThemeManager.textPrimary(MusicSettingsActivity.this),
                                    UiKit.fontBold(MusicSettingsActivity.this));
                            top.addView(nameTv, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                            if (sel) {
                                top.addView(UiKit.iconView(MusicSettingsActivity.this, R.drawable.ic_check, 17,
                                        ThemeManager.accent(MusicSettingsActivity.this)));
    }
                            card.addView(top);

                            TextView hiPrev = UiKit.label(MusicSettingsActivity.this,
                                    "तुम ही हो, अब तुम ही हो...", 15.5f,
                                    ThemeManager.textPrimary(MusicSettingsActivity.this),
                                    MusicPlayerStylePrefs.resolveLyricsTypeface(MusicSettingsActivity.this, lfId, true));
                            hiPrev.setPadding(0, UiKit.dp(MusicSettingsActivity.this, 4), 0, UiKit.dp(MusicSettingsActivity.this, 2));
                            card.addView(hiPrev);

                            TextView enPrev = UiKit.label(MusicSettingsActivity.this,
                                    "You are the melody in every beat...", 13.5f,
                                    ThemeManager.textMuted(MusicSettingsActivity.this),
                                    MusicPlayerStylePrefs.resolveLyricsTypeface(MusicSettingsActivity.this, lfId, false));
                            card.addView(enPrev);

                            card.setOnClickListener(new View.OnClickListener() {
    @Override
            public void onClick(View v) {
                                    MusicPlayerStylePrefs.setLyricsFont(MusicSettingsActivity.this, lfId);
                                        dialog.dismiss();
        rebuildCards();
    }
                });
                            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                            clp.bottomMargin = UiKit.dp(MusicSettingsActivity.this, 8);
                            body.addView(card, clp);
    }
    }
                });
    }

    // ==================== CARD 5: PLAYER, PRE-CACHE & LYRICS ====================

    private void showPlayerPrefsSheet() {
        UiKit.showBottomSheet(this, "Player, Instant Skip & Lyrics",
                null,
                new UiKit.SheetContentBuilder() {
    @Override
                    public void build(LinearLayout body, final Dialog dialog) {
                        body.addView(UiKit.settingToggleRow(MusicSettingsActivity.this,
                                "Zero-Delay 3-Track Pre-Cache",
                null,
                                musicPrefs.getBoolean(KEY_PRECACHE_NEXT, true),
                                new UiKit.ToggleCallback() {
    @Override
                                    public void onChanged(boolean value) {
                                        musicPrefs.edit().putBoolean(KEY_PRECACHE_NEXT, value).apply();
    }
                }));

                        body.addView(UiKit.settingToggleRow(MusicSettingsActivity.this,
                                "Deep Infinite Radio",
                null,
                                musicPrefs.getBoolean(KEY_INFINITE_RADIO, true),
                                new UiKit.ToggleCallback() {
    @Override
                                    public void onChanged(boolean value) {
                                        musicPrefs.edit().putBoolean(KEY_INFINITE_RADIO, value).apply();
    }
                }));

                        body.addView(UiKit.settingToggleRow(MusicSettingsActivity.this,
                                "Synced Lyrics Auto-Scroll",
                null,
                                musicPrefs.getBoolean(KEY_LYRICS_AUTOSCROLL, true),
                                new UiKit.ToggleCallback() {
    @Override
                                    public void onChanged(boolean value) {
                                        musicPrefs.edit().putBoolean(KEY_LYRICS_AUTOSCROLL, value).apply();
    }
                }));

                        body.addView(UiKit.settingToggleRow(MusicSettingsActivity.this,
                                "Lock-Screen Live Lyrics",
                null,
                                MusicPlayerStylePrefs.isLockScreenLyricsEnabled(MusicSettingsActivity.this),
                                new UiKit.ToggleCallback() {
    @Override
                                    public void onChanged(boolean value) {
                                        MusicPlayerStylePrefs.setLockScreenLyricsEnabled(MusicSettingsActivity.this, value);
                                        if (PlayerEngine.get(MusicSettingsActivity.this).getCurrentVideo() != null) {
                                            try {
                                                Intent refresh = new Intent(MusicSettingsActivity.this, PlaybackService.class);
                                                refresh.setAction(PlaybackService.ACTION_REFRESH);
                                                startService(refresh);
                                            } catch (Throwable ignored) {}
    }
    }
                }));

                        body.addView(UiKit.settingToggleRow(MusicSettingsActivity.this,
                                "Dynamic Ambient Artwork Glow",
                null,
                                musicPrefs.getBoolean(KEY_AMBIENT_COLOR, true),
                                new UiKit.ToggleCallback() {
    @Override
                                    public void onChanged(boolean value) {
                                        musicPrefs.edit().putBoolean(KEY_AMBIENT_COLOR, value).apply();
    }
                }));
    }
                });
    }

    // ==================== CARD 6: BACKUP & RESTORE (MUSIC JSON) ====================

    private void showBackupRestoreSheet() {
        UiKit.showBottomSheet(this, "Backup & Restore Music Data",
                null,
                new UiKit.SheetContentBuilder() {
    @Override
                    public void build(LinearLayout body, final Dialog dialog) {
                        body.addView(UiKit.sheetRow(MusicSettingsActivity.this, R.drawable.ic_share,
                                "Export Music Backup (.json)",
                null,
                                null, false, new Runnable() {
    @Override
                    public void run() {
                                        dialog.dismiss();
                                        launchExportBackup();
    }
                }));

                        body.addView(UiKit.sheetRow(MusicSettingsActivity.this, R.drawable.ic_download,
                                "Restore Music Backup (.json)",
                null,
                                null, false, new Runnable() {
    @Override
                    public void run() {
                                        dialog.dismiss();
                                        launchImportBackup();
    }
                }));

                        body.addView(UiKit.sheetRow(MusicSettingsActivity.this, R.drawable.ic_queue,
                                "Import YouTube Music Playlist (URL)",
                                "Paste public or unlisted playlist link",
                                null, false, new Runnable() {
    @Override
                    public void run() {
                                        dialog.dismiss();
                                        showImportPlaylistUrlDialog();
    }
                }));

                        body.addView(UiKit.sheetRow(MusicSettingsActivity.this, R.drawable.ic_library,
                                "Import CSV / M3U Playlist",
                                "Google Takeout, Spotify, OuterTune, M3U8",
                                null, false, new Runnable() {
    @Override
                    public void run() {
                                        dialog.dismiss();
                                        launchImportExternalFile();
    }
                }));
    }
                });
    }

    private void showImportPlaylistUrlDialog() {
        final boolean[] saveToLiked = new boolean[]{false};
        UiKit.showBottomSheet(this, "Import YouTube Music Playlist",
                "Paste a public or unlisted YouTube / YouTube Music playlist URL",
                new UiKit.SheetContentBuilder() {
    @Override
                    public void build(LinearLayout body, final Dialog dialog) {
                        final EditText urlInput = new EditText(MusicSettingsActivity.this);
                        urlInput.setHint("https://music.youtube.com/playlist?list=...");
                        urlInput.setHintTextColor(ThemeManager.textMuted(MusicSettingsActivity.this));
                        urlInput.setTextColor(ThemeManager.textPrimary(MusicSettingsActivity.this));
                        urlInput.setTextSize(14f);
                        urlInput.setSingleLine(true);
                        int pad = UiKit.dp(MusicSettingsActivity.this, 14);
                        urlInput.setPadding(pad, pad, pad, pad);
                        urlInput.setBackground(UiKit.roundedRect(
                                    ThemeManager.surface2Color(MusicSettingsActivity.this),
                                UiKit.dp(MusicSettingsActivity.this, 14)));
                        LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                        ulp.bottomMargin = UiKit.dp(MusicSettingsActivity.this, 10);
                        body.addView(urlInput, ulp);

                        final EditText nameInput = new EditText(MusicSettingsActivity.this);
                        nameInput.setHint("Playlist name (optional)");
                        nameInput.setHintTextColor(ThemeManager.textMuted(MusicSettingsActivity.this));
                        nameInput.setTextColor(ThemeManager.textPrimary(MusicSettingsActivity.this));
                        nameInput.setTextSize(14f);
                        nameInput.setSingleLine(true);
                        nameInput.setPadding(pad, pad, pad, pad);
                        nameInput.setBackground(UiKit.roundedRect(
                                    ThemeManager.surface2Color(MusicSettingsActivity.this),
                                UiKit.dp(MusicSettingsActivity.this, 14)));
                        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                        nlp.bottomMargin = UiKit.dp(MusicSettingsActivity.this, 8);
                        body.addView(nameInput, nlp);

                        body.addView(UiKit.settingToggleRow(MusicSettingsActivity.this,
                                "Import into Liked Songs",
                                "Add all songs directly to Liked Songs instead of a new playlist",
                                false,
                                new UiKit.ToggleCallback() {
    @Override
                                    public void onChanged(boolean value) {
                                        saveToLiked[0] = value;
    }
                }));

                        TextView importBtn = UiKit.pillButton(MusicSettingsActivity.this, "Import Playlist", true);
                        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                        blp.topMargin = UiKit.dp(MusicSettingsActivity.this, 12);
                        importBtn.setGravity(Gravity.CENTER);
                        importBtn.setOnClickListener(new View.OnClickListener() {
    @Override
            public void onClick(View v) {
                                final String rawUrl = urlInput.getText() != null ? urlInput.getText().toString().trim() : "";
                                final String customName = nameInput.getText() != null ? nameInput.getText().toString().trim() : "";
                                if (rawUrl.isEmpty()) {
                                            Toast.makeText(MusicSettingsActivity.this,
                                            "Please paste a YouTube Music playlist link", Toast.LENGTH_SHORT).show();
            return;
    }
                                        dialog.dismiss();
                                            Toast.makeText(MusicSettingsActivity.this,
                                        "Importing playlist...", Toast.LENGTH_SHORT).show();
                                final boolean toLiked = saveToLiked[0];
        statsIo.execute(new Runnable() {
    @Override
                    public void run() {
                                        final MusicDataImporter.ImportResult res = MusicDataImporter
                                                .importFromPlaylistUrl(MusicSettingsActivity.this, rawUrl, customName, toLiked);
                uiHandler.post(new Runnable() {
    @Override
                    public void run() {
                                                if (isFinishing()) return;
                                                if (res.error != null) {
                                                    Toast.makeText(MusicSettingsActivity.this, res.error, Toast.LENGTH_LONG).show();
                        } else {
                                                    String dest = res.savedToLiked ? "Liked Songs" : ("" + res.playlistName + "");
                                            Toast.makeText(MusicSettingsActivity.this,
                                                            "Imported " + res.importedCount + " songs into " + dest,
                                                            Toast.LENGTH_LONG).show();
        rebuildCards();
    }
    }
                });
    }
                });
    }
                });
                        body.addView(importBtn, blp);
    }
                });
    }

    private void launchImportExternalFile() {
                                            try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            startActivityForResult(intent, REQ_IMPORT_EXTERNAL);
        } catch (Throwable t) {
            Toast.makeText(this, "Could not open file picker: " + t.getMessage(), Toast.LENGTH_SHORT).show();
    }
    }

    private void importExternalMusicFileFromUri(final Uri uri) {
        Toast.makeText(this, "Importing songs from file... please wait", Toast.LENGTH_SHORT).show();
        statsIo.execute(new Runnable() {
    @Override
                    public void run() {
                                        final MusicDataImporter.ImportResult res = MusicDataImporter
                        .importFromFileUri(MusicSettingsActivity.this, uri);
                uiHandler.post(new Runnable() {
    @Override
                    public void run() {
                                                if (isFinishing()) return;
                                                if (res.error != null) {
                                                    Toast.makeText(MusicSettingsActivity.this, res.error, Toast.LENGTH_LONG).show();
                        } else {
                                                    String dest = res.savedToLiked ? "Liked Songs" : ("" + res.playlistName + "");
                                            Toast.makeText(MusicSettingsActivity.this,
                                                            "Imported " + res.importedCount + " songs into " + dest,
                                                            Toast.LENGTH_LONG).show();
        rebuildCards();
    }
    }
                });
    }
                });
    }

    private void launchExportBackup() {
                                            try {
            Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("application/json");
            intent.putExtra(Intent.EXTRA_TITLE, "kaitube_music_backup.json");
            startActivityForResult(intent, REQ_EXPORT_BACKUP);
        } catch (Throwable t) {
            Toast.makeText(this, "Could not open file picker: " + t.getMessage(), Toast.LENGTH_SHORT).show();
    }
    }

    private void launchImportBackup() {
                                            try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            startActivityForResult(intent, REQ_IMPORT_BACKUP);
        } catch (Throwable t) {
            Toast.makeText(this, "Could not open file picker: " + t.getMessage(), Toast.LENGTH_SHORT).show();
    }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (requestCode == REQ_EXPORT_BACKUP) {
            exportMusicBackupToUri(uri);
        } else if (requestCode == REQ_IMPORT_BACKUP) {
            importMusicBackupFromUri(uri);
        } else if (requestCode == REQ_IMPORT_EXTERNAL) {
            importExternalMusicFileFromUri(uri);
    }
    }

    private void exportMusicBackupToUri(Uri uri) {
                                            try {
            KaiTubeDb db = KaiTubeDb.get(this);
            MusicEqualizerManager eq = MusicEqualizerManager.get(this);
            JSONObject root = new JSONObject();
            root.put("format", "kaitube_music_backup_v2");
            root.put("exportedAt", System.currentTimeMillis());

            // 1. Liked Songs
            JSONArray likedArr = new JSONArray();
            for (MusicModels.Track t : db.getLikedSongs()) {
                likedArr.put(trackToJson(t));
    }
            root.put("likedSongs", likedArr);

            // 2. Local Music Playlists
            JSONArray plArr = new JSONArray();
            for (MusicModels.MusicPlaylist pl : db.getMusicPlaylists()) {
                JSONObject po = new JSONObject();
                po.put("name", pl.name);
                JSONArray tracks = new JSONArray();
                for (MusicModels.Track t : db.getMusicPlaylistTracks(pl.id)) {
                    tracks.put(trackToJson(t));
    }
                po.put("tracks", tracks);
                plArr.put(po);
    }
            root.put("playlists", plArr);

            // 3. Followed / Subscribed Artists
            JSONArray subArtistsArr = new JSONArray();
            for (MusicModels.SubscribedArtist a : db.getSubscribedArtists()) {
                JSONObject ao = new JSONObject();
                ao.put("id", a.artistId);
                ao.put("name", a.name);
                ao.put("thumb", a.thumb);
                ao.put("subtitle", a.subtitle);
                subArtistsArr.put(ao);
    }
            root.put("subscribedArtists", subArtistsArr);

            // 4. Saved Online Albums & Playlists
            JSONArray savedPlArr = new JSONArray();
            for (MusicModels.SavedPlaylist sp : db.getSavedPlaylists()) {
                JSONObject spo = new JSONObject();
                spo.put("browseId", sp.browseId);
                spo.put("title", sp.title);
                spo.put("subtitle", sp.subtitle);
                spo.put("thumb", sp.thumb);
                spo.put("itemType", sp.itemType);
                savedPlArr.put(spo);
    }
            root.put("savedOnlineCollections", savedPlArr);

            // 5. Recent Music History
            JSONArray histArr = new JSONArray();
            for (MusicModels.Track t : db.getMusicHistory(KaiTubeDb.MAX_MUSIC_HISTORY)) {
                histArr.put(trackToJson(t));
    }
            root.put("history", histArr);

            // 6. Music Brain V2 Profile (Languages, Artists, Moods, Affinities, Stats)
            root.put("musicBrain", new JSONObject(MusicBrainEngine.get(this).exportJson()));

            // 7. Equalizer settings
            JSONObject eqObj = new JSONObject();
            eqObj.put("enabled", eq.isEnabled());
            eqObj.put("preset", eq.getPresetIndex());
            eqObj.put("bass", eq.getBassStrength());
            root.put("equalizer", eqObj);

            // 8. ALL App Themes, Adaptive Wallpaper, Player Styles & Music Settings
            root.put("appPrefs", exportPrefsToJson(getSharedPreferences("kaitube_prefs", MODE_PRIVATE)));
            root.put("playerStylePrefs", exportPrefsToJson(getSharedPreferences("kaitube_music_player_style_v2", MODE_PRIVATE)));
            root.put("musicSettingsPrefs", exportPrefsToJson(getSharedPreferences("kaitube_music_settings_v1", MODE_PRIVATE)));

            OutputStream os = getContentResolver().openOutputStream(uri);
            if (os != null) {
                os.write(root.toString(2).getBytes(StandardCharsets.UTF_8));
                os.flush();
                os.close();
                Toast.makeText(this, "Full Backup exported (" + likedArr.length()
                        + " liked, " + subArtistsArr.length() + " artists, "
                        + plArr.length() + " playlists, themes & settings)", Toast.LENGTH_LONG).show();
    }
        } catch (Throwable t) {
            Toast.makeText(this, "Backup export failed: " + t.getMessage(), Toast.LENGTH_LONG).show();
    }
    }

    private void importMusicBackupFromUri(Uri uri) {
                                            try {
            InputStream is = getContentResolver().openInputStream(uri);
            if (is == null) return;
            BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line).append('\n');
            br.close();

            JSONObject root = new JSONObject(sb.toString());
            String fmt = root.optString("format", "");
            if (!"kaitube_music_backup_v1".equals(fmt) && !"kaitube_music_backup_v2".equals(fmt)
                    && !"kaitube_full_backup_v2".equals(fmt)) {
                Toast.makeText(this, "Invalid KaiTube backup file", Toast.LENGTH_LONG).show();
            return;
    }

            KaiTubeDb db = KaiTubeDb.get(this);
            int restoredLikes = 0;
            JSONArray likedArr = root.optJSONArray("likedSongs");
            if (likedArr != null) {
                for (int i = 0; i < likedArr.length(); i++) {
                    MusicModels.Track t = jsonToTrack(likedArr.optJSONObject(i));
                    if (t != null && !db.isMusicLiked(t.videoId)) {
                        db.toggleMusicLike(t);
                        restoredLikes++;
    }
    }
    }

            int restoredPlaylists = 0;
            JSONArray plArr = root.optJSONArray("playlists");
            if (plArr != null) {
                for (int i = 0; i < plArr.length(); i++) {
                    JSONObject po = plArr.optJSONObject(i);
                    if (po == null) continue;
                    String name = po.optString("name", "");
                    if (name.isEmpty()) continue;
                    long pid = db.createMusicPlaylist(name);
                    if (pid > 0) {
                        restoredPlaylists++;
                        JSONArray tracks = po.optJSONArray("tracks");
                        if (tracks != null) {
                            for (int j = 0; j < tracks.length(); j++) {
                                MusicModels.Track t = jsonToTrack(tracks.optJSONObject(j));
                                if (t != null) db.addTrackToMusicPlaylist(pid, t);
    }
    }
    }
    }
    }

            int restoredArtists = 0;
            JSONArray subArtistsArr = root.optJSONArray("subscribedArtists");
            if (subArtistsArr != null) {
                for (int i = 0; i < subArtistsArr.length(); i++) {
                    JSONObject ao = subArtistsArr.optJSONObject(i);
                    if (ao == null) continue;
                    String aid = ao.optString("id", "");
                    if (!aid.isEmpty() && !db.isArtistSubscribed(aid)) {
                        db.toggleSubscribeArtist(aid, ao.optString("name", ""),
                                ao.optString("thumb", ""), ao.optString("subtitle", ""));
                        restoredArtists++;
    }
    }
    }

            JSONArray savedPlArr = root.optJSONArray("savedOnlineCollections");
            if (savedPlArr != null) {
                for (int i = 0; i < savedPlArr.length(); i++) {
                    JSONObject spo = savedPlArr.optJSONObject(i);
                    if (spo == null) continue;
                    String bid = spo.optString("browseId", "");
                    if (!bid.isEmpty() && !db.isPlaylistSaved(bid)) {
                        db.toggleSavePlaylist(bid, spo.optString("title", ""),
                                spo.optString("subtitle", ""), spo.optString("thumb", ""),
                                spo.optInt("itemType", MusicModels.TYPE_PLAYLIST));
    }
    }
    }

            JSONArray histArr = root.optJSONArray("history");
            if (histArr != null) {
                for (int i = histArr.length() - 1; i >= 0; i--) {
                    MusicModels.Track t = jsonToTrack(histArr.optJSONObject(i));
                    if (t != null) db.recordMusicPlay(t);
    }
    }

            JSONObject brainObj = root.optJSONObject("musicBrain");
            if (brainObj != null) {
                MusicBrainEngine.get(this).importJson(brainObj.toString());
                MusicBrainEngine.get(this).markOnboardingDone(true);
    }

            JSONObject eqObj = root.optJSONObject("equalizer");
            if (eqObj != null) {
            MusicEqualizerManager eq = MusicEqualizerManager.get(this);
                eq.setEnabled(eqObj.optBoolean("enabled", false));
                eq.applyPreset(eqObj.optInt("preset", 0));
                eq.setBassStrength(eqObj.optInt("bass", 0));
    }

            importPrefsFromJson(getSharedPreferences("kaitube_prefs", MODE_PRIVATE), root.optJSONObject("appPrefs"));
            importPrefsFromJson(getSharedPreferences("kaitube_music_player_style_v2", MODE_PRIVATE), root.optJSONObject("playerStylePrefs"));
            importPrefsFromJson(getSharedPreferences("kaitube_music_settings_v1", MODE_PRIVATE), root.optJSONObject("musicSettingsPrefs"));

            MusicFeedSnapshotStore.markTasteChanged(this);
                                                MusicHubController.markTasteDirty();
        rebuildCards();
            Toast.makeText(this, "Restored " + restoredLikes + " liked, "
                    + restoredArtists + " artists, " + restoredPlaylists + " playlists, themes & settings",
                                                            Toast.LENGTH_LONG).show();
        } catch (Throwable t) {
            Toast.makeText(this, "Restore failed: " + t.getMessage(), Toast.LENGTH_LONG).show();
    }
    }

    public static JSONObject exportPrefsToJson(SharedPreferences sp) {
        JSONObject out = new JSONObject();
        if (sp == null) return out;
                                            try {
            for (java.util.Map.Entry<String, ?> e : sp.getAll().entrySet()) {
                Object v = e.getValue();
                if (v == null) continue;
                JSONObject item = new JSONObject();
                if (v instanceof Boolean) {
                    item.put("t", "b"); item.put("v", v);
                } else if (v instanceof Integer) {
                    item.put("t", "i"); item.put("v", v);
                } else if (v instanceof Long) {
                    item.put("t", "l"); item.put("v", v);
                } else if (v instanceof Float) {
                    item.put("t", "f"); item.put("v", ((Float) v).doubleValue());
                } else if (v instanceof String) {
                    item.put("t", "s"); item.put("v", v);
                        } else {
                    continue;
    }
                out.put(e.getKey(), item);
    }
                                            } catch (Throwable ignored) {}
        return out;
    }

    public static void importPrefsFromJson(SharedPreferences sp, JSONObject obj) {
        if (sp == null || obj == null) return;
        SharedPreferences.Editor ed = sp.edit();
        java.util.Iterator<String> keys = obj.keys();
        while (keys.hasNext()) {
            String k = keys.next();
            JSONObject item = obj.optJSONObject(k);
            if (item == null) continue;
            String t = item.optString("t", "");
            if ("b".equals(t)) ed.putBoolean(k, item.optBoolean("v", false));
            else if ("i".equals(t)) ed.putInt(k, item.optInt("v", 0));
            else if ("l".equals(t)) ed.putLong(k, item.optLong("v", 0L));
            else if ("f".equals(t)) ed.putFloat(k, (float) item.optDouble("v", 0.0));
            else if ("s".equals(t)) ed.putString(k, item.optString("v", ""));
    }
        ed.apply();
    }

    private static JSONObject trackToJson(MusicModels.Track t) throws Exception {
        JSONObject o = new JSONObject();
        o.put("id", t.videoId);
        o.put("title", t.title);
        o.put("artist", t.artist);
        o.put("artistId", t.artistId);
        o.put("album", t.album);
        o.put("thumb", t.thumb);
        o.put("dur", t.durationSec);
        return o;
    }

    private static MusicModels.Track jsonToTrack(JSONObject o) {
        if (o == null) return null;
        String id = o.optString("id", "");
        if (id.isEmpty()) return null;
        MusicModels.Track t = new MusicModels.Track();
        t.videoId = id;
        t.title = o.optString("title", "Unknown");
        t.artist = o.optString("artist", "");
        t.artistId = o.optString("artistId", "");
        t.album = o.optString("album", "");
        t.thumb = o.optString("thumb", "");
        t.durationSec = o.optLong("dur", 0L);
        return t;
    }

    // ==================== UI BUILDER HELPERS ====================

    private LinearLayout.LayoutParams weightedStatLp(int startDp, int endDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMarginStart(UiKit.dp(this, startDp));
        lp.setMarginEnd(UiKit.dp(this, endDp));
        return lp;
    }

    private LinearLayout miniStatTile(String value, String label, int accentColor) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 14), UiKit.dp(this, 10), UiKit.dp(this, 14));
        box.setBackground(UiKit.roundedRect(ThemeManager.surfaceColor(this),
                UiKit.dp(this, 16), ThemeManager.lineColor(this), 1));

        TextView v = UiKit.label(this, value, 19f, accentColor, UiKit.fontBold(this));
        v.setSingleLine(true);
        TextView l = UiKit.label(this, label, 11.5f, ThemeManager.textMuted(this), UiKit.fontMedium(this));
        l.setSingleLine(true);
        l.setPadding(0, UiKit.dp(this, 3), 0, 0);
        box.addView(v);
        box.addView(l);
        return box;
    }

    private LinearLayout settingsCard(int iconRes, int badgeColor, String title,
                                      String subtitle, String pillText, final Runnable onClick) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 14), UiKit.dp(this, 14), UiKit.dp(this, 14));
        card.setBackground(UiKit.roundedRect(ThemeManager.surfaceColor(this),
                UiKit.dp(this, 18), ThemeManager.lineColor(this), 1));
                            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        clp.bottomMargin = UiKit.dp(this, 10);
        card.setLayoutParams(clp);

        // Colored Icon Pill
        LinearLayout iconBox = new LinearLayout(this);
        iconBox.setGravity(Gravity.CENTER);
        iconBox.setBackground(UiKit.roundedRect(badgeColor, UiKit.dp(this, 13), 0, 0));
        ImageView iv = new ImageView(this);
        iv.setImageResource(iconRes);
        iv.setColorFilter(Color.WHITE);
        iconBox.addView(iv, new LinearLayout.LayoutParams(UiKit.dp(this, 21), UiKit.dp(this, 21)));
        card.addView(iconBox, new LinearLayout.LayoutParams(UiKit.dp(this, 44), UiKit.dp(this, 44)));

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tlp.setMarginStart(UiKit.dp(this, 14));
        tlp.setMarginEnd(UiKit.dp(this, 8));

        TextView t = UiKit.label(this, title, 15f, ThemeManager.textPrimary(this), UiKit.fontSemiBold(this));
        textCol.addView(t);
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView s = UiKit.label(this, subtitle, 12.2f, ThemeManager.textMuted(this), UiKit.fontRegular(this));
            s.setMaxLines(1);
            s.setPadding(0, UiKit.dp(this, 2), 0, 0);
            textCol.addView(s);
    }
        card.addView(textCol, tlp);

        if (pillText != null && !pillText.isEmpty()) {
            TextView pill = UiKit.label(this, pillText, 10.5f, badgeColor, UiKit.fontBold(this));
            pill.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 4), UiKit.dp(this, 8), UiKit.dp(this, 4));
            pill.setBackground(UiKit.roundedRect((badgeColor & 0x00FFFFFF) | 0x22000000,
                    UiKit.dp(this, 10), 0, 0));
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            plp.setMarginEnd(UiKit.dp(this, 4));
            card.addView(pill, plp);
    }

        ImageView chev = new ImageView(this);
        chev.setImageResource(R.drawable.ic_chevron_right);
        chev.setColorFilter(ThemeManager.textMuted(this));
        card.addView(chev, new LinearLayout.LayoutParams(UiKit.dp(this, 18), UiKit.dp(this, 18)));

                            card.setOnClickListener(new View.OnClickListener() {
    @Override
            public void onClick(View v) {
                if (onClick != null) onClick.run();
    }
                });
        AnimKit.applyPressScale(card);
        return card;
    }

    private static String shortQuality(int idx) {
        if (idx == 1) return "Standard";
        if (idx == 2) return "Saver";
        return "High";
    }

    private static String formatListenTime(long sec) {
        if (sec < 60) return sec + "s";
        long mins = sec / 60;
        if (mins < 60) return mins + "m";
        long hrs = mins / 60;
        long rem = mins % 60;
        return hrs + "h " + rem + "m";
    }

    // ==================== CUSTOM CANVAS VISUAL GRAPHS ====================

    private static final class TopArtistsGraphView extends View {
        private final List<MusicBrainEngine.ArtistStat> stats;
        private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint namePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint metaPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final int accent;
        private final float dp;

        TopArtistsGraphView(Context ctx, List<MusicBrainEngine.ArtistStat> stats) {
            super(ctx);
            this.stats = stats;
            this.accent = ThemeManager.accent(ctx);
            this.dp = ctx.getResources().getDisplayMetrics().density;
            trackPaint.setColor(ThemeManager.isLight(ctx) ? 0x18000000 : 0x1FFFFFFF);
            namePaint.setColor(ThemeManager.textPrimary(ctx));
            namePaint.setTextSize(12.2f * dp);
            namePaint.setTypeface(UiKit.fontSemiBold(ctx));
            metaPaint.setColor(ThemeManager.textMuted(ctx));
            metaPaint.setTextSize(10.8f * dp);
            metaPaint.setTextAlign(Paint.Align.RIGHT);
    }

    @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (stats == null || stats.isEmpty()) return;
            int count = Math.min(6, stats.size());
            int maxPlays = 0;
            int totalPlays = 0;
            float maxScore = 1f;
            for (int i = 0; i < count; i++) {
                int pl = stats.get(i).plays;
                if (pl > maxPlays) maxPlays = pl;
                totalPlays += pl;
                if (stats.get(i).score > maxScore) maxScore = stats.get(i).score;
    }
            float padX = 14f * dp;
            float y = 14f * dp;
            float rowH = 36f * dp;
            float barW = getWidth() - padX * 2f;
            float barH = 9f * dp;

            for (int i = 0; i < count; i++) {
                MusicBrainEngine.ArtistStat st = stats.get(i);
                String name = st.displayName != null ? st.displayName : st.key;
                if (name.length() > 22) name = name.substring(0, 21) + "…";
                canvas.drawText((i + 1) + ". " + name, padX, y + 11f * dp, namePaint);
                String metaTxt = maxPlays > 0
                        ? (st.plays + (st.plays == 1 ? " play" : " plays")
                           + (totalPlays > 0 ? (" • " + Math.round((st.plays * 100f) / totalPlays) + "%") : ""))
                        : "Preferred";
                canvas.drawText(metaTxt, getWidth() - padX, y + 11f * dp, metaPaint);

                float barTop = y + 17f * dp;
                rect.set(padX, barTop, padX + barW, barTop + barH);
                canvas.drawRoundRect(rect, barH / 2f, barH / 2f, trackPaint);

                float frac = maxPlays > 0
                        ? Math.max(0.08f, Math.min(1f, (float) st.plays / maxPlays))
                        : Math.max(0.08f, Math.min(1f, st.score / maxScore));
                float fillRight = padX + barW * frac;
                barPaint.setShader(new LinearGradient(padX, barTop, fillRight, barTop,
                        accent, 0xFF8B5CF6, Shader.TileMode.CLAMP));
                rect.set(padX, barTop, fillRight, barTop + barH);
                canvas.drawRoundRect(rect, barH / 2f, barH / 2f, barPaint);
                y += rowH;
    }
    }
    }

    private static final class TimeVibeGraphView extends View {
        private static final String[] LABELS = {"Morning", "Afternoon", "Evening", "Night"};
        private final int[] buckets;
        private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint lblPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint valPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final int activeBucket;
        private final int accent;
        private final float dp;

        TimeVibeGraphView(Context ctx, int[] buckets) {
            super(ctx);
            this.buckets = buckets != null && buckets.length == 4 ? buckets : new int[]{0, 0, 0, 0};
            this.activeBucket = MusicBrainEngine.currentTimeBucket();
            this.accent = ThemeManager.accent(ctx);
            this.dp = ctx.getResources().getDisplayMetrics().density;
            bgPaint.setColor(ThemeManager.isLight(ctx) ? 0x16000000 : 0x1AFFFFFF);
            lblPaint.setColor(ThemeManager.textMuted(ctx));
            lblPaint.setTextSize(11f * dp);
            lblPaint.setTextAlign(Paint.Align.CENTER);
            valPaint.setColor(ThemeManager.textPrimary(ctx));
            valPaint.setTextSize(11f * dp);
            valPaint.setTypeface(UiKit.fontBold(ctx));
            valPaint.setTextAlign(Paint.Align.CENTER);
    }

    @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            int max = 1;
            for (int v : buckets) if (v > max) max = v;

            float w = getWidth();
            float h = getHeight();
            float colW = w / 4f;
            float barW = Math.min(34f * dp, colW * 0.44f);
            float topY = 26f * dp;
            float botY = h - 28f * dp;
            float maxH = Math.max(12f * dp, botY - topY);

            for (int i = 0; i < 4; i++) {
                float cx = colW * i + colW / 2f;
                float left = cx - barW / 2f;
                float right = cx + barW / 2f;

                rect.set(left, topY, right, botY);
                canvas.drawRoundRect(rect, 8f * dp, 8f * dp, bgPaint);

                float frac = buckets[i] == 0 ? 0.08f : Math.max(0.14f, (float) buckets[i] / max);
                float fillTop = botY - maxH * frac;
                int c1 = (i == activeBucket) ? accent : 0xFF6366F1;
                int c2 = (i == activeBucket) ? 0xFFEC4899 : 0xFF3B82F6;
                barPaint.setShader(new LinearGradient(left, fillTop, left, botY, c1, c2, Shader.TileMode.CLAMP));
                rect.set(left, fillTop, right, botY);
                canvas.drawRoundRect(rect, 8f * dp, 8f * dp, barPaint);

                canvas.drawText(String.valueOf(buckets[i]), cx, fillTop - 6f * dp, valPaint);
                lblPaint.setTypeface(i == activeBucket ? UiKit.fontBold(getContext()) : UiKit.fontRegular(getContext()));
                canvas.drawText(LABELS[i], cx, h - 10f * dp, lblPaint);
    }
    }
    }
    }
