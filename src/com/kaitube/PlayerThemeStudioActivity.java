package com.kaitube;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.graphics.PorterDuff;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Visual Player Theme Studio & Extra Customization Screen:
 *  - 2-column gallery of all 10 V2 Player Themes rendered live in your current App Theme colors
 *  - Custom HD Gallery Wallpaper (Zoom, Pan, Blur, Dim)
 *  - Tap-to-Zoom High-Quality Live Video Background controls
 *  - App-Theme-Synced SeekBar Style & Lyrics Style pickers
 */
public class PlayerThemeStudioActivity extends Activity {

    private LinearLayout bodyCol;
    private boolean skipFirstResume = true;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ThemeManager.styleWindow(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(ThemeManager.bgColor(this));

        // Top App Bar
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(UiKit.dp(this, 10), UiKit.statusBarHeight(this) + UiKit.dp(this, 8),
                UiKit.dp(this, 16), UiKit.dp(this, 10));

        ImageView backBtn = UiKit.iconButton(this, R.drawable.ic_back, 22, 42,
                ThemeManager.textPrimary(this), new Runnable() {
    @Override
                    public void run() {
                        finish();
                        AnimKit.transitionPop(PlayerThemeStudioActivity.this);
                    }
                });
        topBar.addView(backBtn);

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.setPadding(UiKit.dp(this, 6), 0, 0, 0);
        titleCol.addView(UiKit.label(this, "Player Themes", 20f,
                ThemeManager.textPrimary(this), UiKit.fontBold(this)));
        // Clean luxury header without extra subtitle hint
        topBar.addView(titleCol, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        root.addView(topBar, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        bodyCol = new LinearLayout(this);
        bodyCol.setOrientation(LinearLayout.VERTICAL);
        bodyCol.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 4), UiKit.dp(this, 14), UiKit.dp(this, 40));
        scroll.addView(bodyCol);

        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        // Build cleanly once on create; skip redundant duplicate rebuild in immediate onResume()
        rebuildUi();
                    }

    @Override
    protected void onResume() {
        super.onResume();
        if (skipFirstResume) {
            skipFirstResume = false;
            return;
                    }
        if (bodyCol != null) rebuildUi();
                    }

    @Override
    public void onBackPressed() {
        super.onBackPressed();
        AnimKit.transitionPop(this);
                    }

    private void rebuildUi() {
        bodyCol.removeAllViews();
        final int activeTheme = MusicPlayerStylePrefs.getTheme(this);
        final int accent = ThemeManager.accent(this);

        // Section 1: 10 Visual Player Themes (2-Column Grid)
        TextView sec1 = UiKit.label(this, "THEMES", 11.5f, accent, UiKit.fontBold(this));
        sec1.setLetterSpacing(0.08f);
        sec1.setPadding(UiKit.dp(this, 4), UiKit.dp(this, 4), 0, UiKit.dp(this, 10));
        bodyCol.addView(sec1);

        int count = MusicPlayerStylePrefs.THEME_NAMES.length;
        for (int i = 0; i < count; i += 2) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = UiKit.dp(this, 10);

            LinearLayout leftCard = buildThemeCard(i, i == activeTheme);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            llp.setMarginEnd(UiKit.dp(this, 5));
            row.addView(leftCard, llp);

            if (i + 1 < count) {
                LinearLayout rightCard = buildThemeCard(i + 1, (i + 1) == activeTheme);
                LinearLayout.LayoutParams crlp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                crlp.setMarginStart(UiKit.dp(this, 5));
                row.addView(rightCard, crlp);
            } else {
                row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
                    }
            bodyCol.addView(row, rlp);
                    }

        // Section 2: Extra Customization (Wallpaper, Video BG, SeekBar, Lyrics)
        TextView sec2 = UiKit.label(this, "EXTRA CUSTOMIZATION", 11.5f, accent, UiKit.fontBold(this));
        sec2.setLetterSpacing(0.08f);
        sec2.setPadding(UiKit.dp(this, 4), UiKit.dp(this, 16), 0, UiKit.dp(this, 10));
        bodyCol.addView(sec2);

        // 2.0. Smart Auto Mood-Adaptive Player UI Toggle
        final boolean autoMood = MusicPlayerStylePrefs.isAutoMoodThemeEnabled(this);
        bodyCol.addView(toggleOptionCard(R.drawable.ic_music, 0xFFA855F7,
                "Auto Mood-Adaptive UI",
                null,
                autoMood,
                null,
                new UiKit.OnToggleListener() {
    @Override
                    public void onToggle(boolean checked) {
                        MusicPlayerStylePrefs.setAutoMoodThemeEnabled(PlayerThemeStudioActivity.this, checked);
                    }
                }));

        // 2.0b. Dynamic Song Accent Toggle (adapts SeekBar, Play, Like, Download Ring, Lyrics & Sheets to song cover)
        final boolean dynAccent = MusicPlayerStylePrefs.isDynamicSongAccentEnabled(this);
        bodyCol.addView(toggleOptionCard(R.drawable.ic_sun, 0xFFEC4899,
                "Dynamic Song Accent",
                null,
                dynAccent,
                null,
                new UiKit.OnToggleListener() {
    @Override
                    public void onToggle(boolean checked) {
                        MusicPlayerStylePrefs.setDynamicSongAccentEnabled(PlayerThemeStudioActivity.this, checked);
                    }
                }));

        // 2a. Custom High-Quality Gallery Wallpaper
        boolean hasWp = MusicPlayerStylePrefs.hasCustomWallpaper(this);
        String wpSub = hasWp
                ? String.format(java.util.Locale.US, "%.1fx • %d%% Blur • %d%% Dim",
                MusicPlayerStylePrefs.getWallpaperZoom(this),
                MusicPlayerStylePrefs.getWallpaperBlur(this),
                MusicPlayerStylePrefs.getWallpaperDim(this))
                : null;
        bodyCol.addView(optionCard(R.drawable.ic_sun, 0xFFF59E0B,
                "Custom Gallery Wallpaper", wpSub,
                null,
                new Runnable() {
    @Override
                    public void run() {
                        startActivity(new Intent(PlayerThemeStudioActivity.this, PlayerWallpaperEditorActivity.class));
                        AnimKit.transitionPush(PlayerThemeStudioActivity.this);
                    }
                }));

        // 2b. Background Mode
        int bgMode = MusicPlayerStylePrefs.getBgMode(this);
        bodyCol.addView(optionCard(R.drawable.ic_explore, 0xFF8B5CF6,
                "Player Background Mode",
                MusicPlayerStylePrefs.BG_MODE_LABELS[bgMode],
                null,
                new Runnable() {
    @Override
                    public void run() {
                        pickOption("Player Background Mode",
                                MusicPlayerStylePrefs.BG_MODE_LABELS,
                null,
                                MusicPlayerStylePrefs.getBgMode(PlayerThemeStudioActivity.this),
                                new OnIdx() {
    @Override
                                    public void onPick(int idx) {
                                        if (idx == MusicPlayerStylePrefs.BG_CUSTOM_WALLPAPER
                                                && !MusicPlayerStylePrefs.hasCustomWallpaper(PlayerThemeStudioActivity.this)) {
                        startActivity(new Intent(PlayerThemeStudioActivity.this, PlayerWallpaperEditorActivity.class));
                        AnimKit.transitionPush(PlayerThemeStudioActivity.this);
            return;
                    }
                                        MusicPlayerStylePrefs.setBgMode(PlayerThemeStudioActivity.this, idx);
        rebuildUi();
                    }
                });
                    }
                }));

        // 2c. Tap-to-Zoom High-Quality Live Video Background
        boolean vidTapBg = MusicPlayerStylePrefs.isVideoTapBgEnabled(this);
        bodyCol.addView(toggleOptionCard(R.drawable.ic_fullscreen, 0xFFEC4899,
                "Tap Video → HD Background",
                vidTapBg ? (MusicPlayerStylePrefs.getVideoBgDim(this) + "% dim") : null,
                vidTapBg,
                new Runnable() {
    @Override
                    public void run() {
                        showVideoBgSettingsSheet();
                    }
                },
                new UiKit.OnToggleListener() {
    @Override
                    public void onToggle(boolean checked) {
                        MusicPlayerStylePrefs.setVideoTapBgEnabled(PlayerThemeStudioActivity.this, checked);
                    }
                }));

        // 2d. Custom SeekBar Studio
        int sbStyle = MusicPlayerStylePrefs.getSeekBarStyle(this);
        bodyCol.addView(optionCard(R.drawable.ic_equalizer, accent,
                "SeekBar Style Studio",
                MusicPlayerStylePrefs.SEEKBAR_LABELS[sbStyle],
                null,
                new Runnable() {
    @Override
                    public void run() {
                        showSeekBarStyleSheet();
                    }
                }));

        // 2d2. Play/Pause Button Studio
        int pbStyle = MusicPlayerStylePrefs.getPlayBtnStyle(this);
        bodyCol.addView(optionCard(R.drawable.ic_play, 0xFFEC4899,
                "Play / Pause Button Style",
                MusicPlayerStylePrefs.PLAY_BTN_LABELS[pbStyle],
                null,
                new Runnable() {
    @Override
                    public void run() {
                        showPlayButtonStyleSheet();
                    }
                }));

        // 2e. Lyrics Style
        int lyrStyle = MusicPlayerStylePrefs.getLyricsStyle(this);
        bodyCol.addView(optionCard(R.drawable.ic_subtitles, 0xFF10B981,
                "Lyrics Look & Style",
                MusicPlayerStylePrefs.LYRICS_LABELS[lyrStyle],
                null,
                new Runnable() {
    @Override
                    public void run() {
                        pickOption("Lyrics Look & Style",
                                MusicPlayerStylePrefs.LYRICS_LABELS,
                null,
                                MusicPlayerStylePrefs.getLyricsStyle(PlayerThemeStudioActivity.this),
                                new OnIdx() {
    @Override
                                    public void onPick(int idx) {
                                        MusicPlayerStylePrefs.setLyricsStyle(PlayerThemeStudioActivity.this, idx);
        rebuildUi();
                    }
                });
                    }
                }));

        // 2f. Reset All
        bodyCol.addView(optionCard(R.drawable.ic_trash, 0xFFEF4444,
                "Reset Player Studio",
                null,
                null,
                new Runnable() {
    @Override
                    public void run() {
                        MusicPlayerStylePrefs.resetDefaults(PlayerThemeStudioActivity.this);
                        Toast.makeText(PlayerThemeStudioActivity.this, "Player studio reset to defaults", Toast.LENGTH_SHORT).show();
        rebuildUi();
                    }
                }));
                    }

    private void showVideoBgSettingsSheet() {
        UiKit.showBottomSheet(this, "HD Live Video Background",
                null,
                new UiKit.SheetContentBuilder() {
    @Override
                    public void build(LinearLayout body, final Dialog d) {
                        body.addView(UiKit.settingToggleRow(PlayerThemeStudioActivity.this,
                                "Tap Video to Zoom to Background",
                null,
                                MusicPlayerStylePrefs.isVideoTapBgEnabled(PlayerThemeStudioActivity.this),
                new UiKit.OnToggleListener() {
    @Override
                    public void onToggle(boolean checked) {
                        MusicPlayerStylePrefs.setVideoTapBgEnabled(PlayerThemeStudioActivity.this, checked);
        rebuildUi();
                    }
                }));

                        body.addView(UiKit.settingToggleRow(PlayerThemeStudioActivity.this,
                                "Prefer High Quality (720p/1080p)",
                null,
                                MusicPlayerStylePrefs.isVideoBgHqPreferred(PlayerThemeStudioActivity.this),
                new UiKit.OnToggleListener() {
    @Override
                    public void onToggle(boolean checked) {
                                        MusicPlayerStylePrefs.setVideoBgHqPreferred(PlayerThemeStudioActivity.this, checked);
        rebuildUi();
                    }
                }));

                        final int[] dims = {30, 48, 65};
                        final String[] labels = {"Light Dim (30%)", "Balanced Dim (48%)", "Deep Contrast (65%)"};
                        int cur = MusicPlayerStylePrefs.getVideoBgDim(PlayerThemeStudioActivity.this);
                        for (int i = 0; i < dims.length; i++) {
                            final int val = dims[i];
                            boolean sel = Math.abs(cur - val) <= 8;
                            body.addView(UiKit.sheetRow(PlayerThemeStudioActivity.this,
                                    sel ? R.drawable.ic_check : R.drawable.ic_sun,
                                    labels[i], null, null, sel, new Runnable() {
    @Override
                    public void run() {
                                            MusicPlayerStylePrefs.setVideoBgDim(PlayerThemeStudioActivity.this, val);
                                            d.dismiss();
        rebuildUi();
                    }
                }));
                    }
                    }
                });
                    }

    private LinearLayout buildThemeCard(final int themeIdx, boolean active) {
        int accent = ThemeManager.accent(this);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 10), UiKit.dp(this, 10), UiKit.dp(this, 10));
        card.setBackground(UiKit.roundedRect(
                ThemeManager.surfaceColor(this),
                UiKit.dp(this, 18),
                active ? accent : ThemeManager.lineColor(this),
                active ? UiKit.dp(this, 2) : 1));

        // Live wireframe preview colored in active App Theme
        FrameLayout previewWrap = new FrameLayout(this);
        ThemePreviewView preview = new ThemePreviewView(this, themeIdx);
        previewWrap.addView(preview, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, UiKit.dp(this, 152)));

        if (active) {
            int ink = MusicHubController.contrastInkFor(accent);
            TextView badge = UiKit.label(this, "ACTIVE", 9.5f, ink, UiKit.fontBold(this));
            badge.setPadding(UiKit.dp(this, 7), UiKit.dp(this, 3), UiKit.dp(this, 7), UiKit.dp(this, 3));
            badge.setBackground(UiKit.roundedRect(accent, UiKit.dp(this, 10), 0, 0));
            FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
            blp.gravity = Gravity.TOP | Gravity.END;
            blp.setMargins(0, UiKit.dp(this, 6), UiKit.dp(this, 6), 0);
            previewWrap.addView(badge, blp);
                    }
        card.addView(previewWrap);

        TextView nameTv = UiKit.label(this, (themeIdx + 1) + " · " + MusicPlayerStylePrefs.THEME_NAMES[themeIdx],
                13.5f, ThemeManager.textPrimary(this), UiKit.fontBold(this));
        nameTv.setSingleLine(true);
        nameTv.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        nlp.topMargin = UiKit.dp(this, 8);
        card.addView(nameTv, nlp);

        // Minimalist theme card: title + live wireframe preview only

        card.setOnClickListener(new View.OnClickListener() {
    @Override
            public void onClick(View v) {
                MusicPlayerStylePrefs.setTheme(PlayerThemeStudioActivity.this, themeIdx);
                if (MusicPlayerStylePrefs.isAutoMoodThemeEnabled(PlayerThemeStudioActivity.this)) {
                    MusicPlayerStylePrefs.setAutoMoodThemeEnabled(PlayerThemeStudioActivity.this, false);
                    }
                Toast.makeText(PlayerThemeStudioActivity.this,
                        "Applied " + MusicPlayerStylePrefs.THEME_NAMES[themeIdx], Toast.LENGTH_SHORT).show();
        rebuildUi();
                    }
                });
        AnimKit.applyPressScale(card);
        return card;
                    }

    private LinearLayout optionCard(int iconRes, int badgeBg, String title, String subtitle,
                                    String pillText, final Runnable onClick) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(UiKit.roundedRect(
                ThemeManager.surfaceColor(this), UiKit.dp(this, 16), ThemeManager.lineColor(this), 1));
        card.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 12), UiKit.dp(this, 12), UiKit.dp(this, 12));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        clp.bottomMargin = UiKit.dp(this, 8);
        card.setLayoutParams(clp);

        FrameLayout badge = new FrameLayout(this);
        badge.setBackground(UiKit.roundedRect(badgeBg, UiKit.dp(this, 12), 0, 0));
        ImageView iv = UiKit.iconView(this, iconRes, 20, MusicHubController.contrastInkFor(badgeBg));
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(UiKit.dp(this, 20), UiKit.dp(this, 20));
        ilp.gravity = Gravity.CENTER;
        badge.addView(iv, ilp);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(UiKit.dp(this, 42), UiKit.dp(this, 42));
        blp.setMarginEnd(UiKit.dp(this, 12));
        card.addView(badge, blp);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(UiKit.label(this, title, 14.5f, ThemeManager.textPrimary(this), UiKit.fontSemiBold(this)));
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView s = UiKit.label(this, subtitle, 12f, ThemeManager.textMuted(this), UiKit.fontRegular(this));
            s.setMaxLines(1);
            s.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(s);
                    }
        card.addView(col, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        if (pillText != null && !pillText.isEmpty()) {
        int accent = ThemeManager.accent(this);
            TextView pill = UiKit.label(this, pillText, 10.5f,
                    MusicHubController.contrastInkFor(accent), UiKit.fontBold(this));
            pill.setPadding(UiKit.dp(this, 9), UiKit.dp(this, 4), UiKit.dp(this, 9), UiKit.dp(this, 4));
            pill.setBackground(UiKit.roundedRect(accent, UiKit.dp(this, 10), 0, 0));
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            plp.setMarginStart(UiKit.dp(this, 6));
            card.addView(pill, plp);
            } else {
            card.addView(UiKit.iconView(this, R.drawable.ic_chevron_right, 18, ThemeManager.textMuted(this)));
                    }

        card.setOnClickListener(new View.OnClickListener() {
    @Override
            public void onClick(View v) {
                if (onClick != null) onClick.run();
                    }
                });
        AnimKit.applyPressScale(card);
        return card;
                    }

    private LinearLayout toggleOptionCard(int iconRes, int badgeBg, String title, String subtitle,
                                          boolean initial, final Runnable onCardClick,
                                          final UiKit.OnToggleListener onToggle) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(UiKit.roundedRect(
                ThemeManager.surfaceColor(this), UiKit.dp(this, 16), ThemeManager.lineColor(this), 1));
        card.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 12), UiKit.dp(this, 12), UiKit.dp(this, 12));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        clp.bottomMargin = UiKit.dp(this, 8);
        card.setLayoutParams(clp);

        FrameLayout badge = new FrameLayout(this);
        badge.setBackground(UiKit.roundedRect(badgeBg, UiKit.dp(this, 12), 0, 0));
        ImageView iv = UiKit.iconView(this, iconRes, 20, MusicHubController.contrastInkFor(badgeBg));
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(UiKit.dp(this, 20), UiKit.dp(this, 20));
        ilp.gravity = Gravity.CENTER;
        badge.addView(iv, ilp);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(UiKit.dp(this, 42), UiKit.dp(this, 42));
        blp.setMarginEnd(UiKit.dp(this, 12));
        card.addView(badge, blp);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(UiKit.label(this, title, 14.5f, ThemeManager.textPrimary(this), UiKit.fontSemiBold(this)));
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView s = UiKit.label(this, subtitle, 12f, ThemeManager.textMuted(this), UiKit.fontRegular(this));
            s.setMaxLines(1);
            s.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(s);
                    }
        card.addView(col, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        final FrameLayout sw = UiKit.toggleSwitch(this, initial, onToggle);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(UiKit.dp(this, 48), UiKit.dp(this, 28));
        slp.setMarginStart(UiKit.dp(this, 10));
        card.addView(sw, slp);

        card.setOnClickListener(new View.OnClickListener() {
    @Override
            public void onClick(View v) {
                if (onCardClick != null) {
                    onCardClick.run();
            } else {
                    sw.performClick();
                    }
                    }
                });
        AnimKit.applyPressScale(card);
        return card;
                    }

    private void showSeekBarStyleSheet() {
        final int curStyle = MusicPlayerStylePrefs.getSeekBarStyle(this);
        final int accent = ThemeManager.accent(this);
        final int trackBg = ThemeManager.isLight(this) ? 0x26000000 : 0x38FFFFFF;

        UiKit.showBottomSheet(this, "SeekBar Style Studio",
                "",
                new UiKit.SheetContentBuilder() {
    @Override
                    public void build(LinearLayout body, final Dialog d) {
                        for (int i = 0; i < MusicPlayerStylePrefs.SEEKBAR_LABELS.length; i++) {
                            final int idx = i;
                            boolean sel = (idx == curStyle);
                            LinearLayout card = new LinearLayout(PlayerThemeStudioActivity.this);
        card.setOrientation(LinearLayout.VERTICAL);
                            card.setPadding(UiKit.dp(PlayerThemeStudioActivity.this, 14),
                                    UiKit.dp(PlayerThemeStudioActivity.this, 11),
                                    UiKit.dp(PlayerThemeStudioActivity.this, 14),
                                    UiKit.dp(PlayerThemeStudioActivity.this, 11));
        card.setBackground(UiKit.roundedRect(
                                    sel ? ThemeManager.surface2Color(PlayerThemeStudioActivity.this)
                                            : ThemeManager.surfaceColor(PlayerThemeStudioActivity.this),
                                    UiKit.dp(PlayerThemeStudioActivity.this, 16),
                                    sel ? 2 : 1,
                                    sel ? accent : ThemeManager.lineColor(PlayerThemeStudioActivity.this)));

                            LinearLayout topRow = new LinearLayout(PlayerThemeStudioActivity.this);
                            topRow.setOrientation(LinearLayout.HORIZONTAL);
                            topRow.setGravity(Gravity.CENTER_VERTICAL);
                            TextView tTv = UiKit.label(PlayerThemeStudioActivity.this,
                                    MusicPlayerStylePrefs.SEEKBAR_LABELS[idx], 14f,
                                    sel ? accent : ThemeManager.textPrimary(PlayerThemeStudioActivity.this),
                                    UiKit.fontBold(PlayerThemeStudioActivity.this));
                            topRow.addView(tTv, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                            if (sel) {
                                TextView badge = UiKit.label(PlayerThemeStudioActivity.this, "ACTIVE", 9.5f,
                                        MusicHubController.contrastInkFor(accent), UiKit.fontBold(PlayerThemeStudioActivity.this));
                                badge.setPadding(UiKit.dp(PlayerThemeStudioActivity.this, 8),
                                        UiKit.dp(PlayerThemeStudioActivity.this, 3),
                                        UiKit.dp(PlayerThemeStudioActivity.this, 8),
                                        UiKit.dp(PlayerThemeStudioActivity.this, 3));
                                badge.setBackground(UiKit.roundedRect(accent, UiKit.dp(PlayerThemeStudioActivity.this, 10), 0, 0));
                                topRow.addView(badge);
                    }
                            card.addView(topRow);

                            // Ultra-clean SeekBar card: title + live preview without extra hint prose

                            // Live miniature SeekBar preview
                            CustomPlayerSeekBar preview = new CustomPlayerSeekBar(PlayerThemeStudioActivity.this);
                            int previewStyle = (idx == MusicPlayerStylePrefs.SEEKBAR_THEME_DEFAULT)
                                    ? MusicPlayerStylePrefs.SEEKBAR_GENTLE_WAVE : idx;
                            preview.setStyle(previewStyle);
                            preview.setColors(accent, trackBg);
                            preview.setProgress(620);
                            preview.setPreviewMode(true);
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                                    LinearLayout.LayoutParams.MATCH_PARENT, UiKit.dp(PlayerThemeStudioActivity.this, 44));
                            plp.topMargin = UiKit.dp(PlayerThemeStudioActivity.this, 6);
                            card.addView(preview, plp);

        card.setOnClickListener(new View.OnClickListener() {
    @Override
            public void onClick(View v) {
                                    MusicPlayerStylePrefs.setSeekBarStyle(PlayerThemeStudioActivity.this, idx);
                                            d.dismiss();
        rebuildUi();
                    }
                });
        AnimKit.applyPressScale(card);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                            clp.bottomMargin = UiKit.dp(PlayerThemeStudioActivity.this, 8);
                            body.addView(card, clp);
                    }
                    }
                });
                    }

    private void showPlayButtonStyleSheet() {
        final int curStyle = MusicPlayerStylePrefs.getPlayBtnStyle(this);
        final int accent = ThemeManager.accent(this);
        final int accentInk = MusicHubController.contrastInkFor(accent);
        final boolean isLight = ThemeManager.isLight(this);

        UiKit.showBottomSheet(this, "Play / Pause Button Style",
                "",
                new UiKit.SheetContentBuilder() {
    @Override
                    public void build(LinearLayout body, final Dialog d) {
                        for (int i = 0; i < MusicPlayerStylePrefs.PLAY_BTN_LABELS.length; i++) {
                            final int idx = i;
                            boolean sel = (idx == curStyle);
                            LinearLayout card = new LinearLayout(PlayerThemeStudioActivity.this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
                            card.setPadding(UiKit.dp(PlayerThemeStudioActivity.this, 14),
                                    UiKit.dp(PlayerThemeStudioActivity.this, 10),
                                    UiKit.dp(PlayerThemeStudioActivity.this, 14),
                                    UiKit.dp(PlayerThemeStudioActivity.this, 10));
        card.setBackground(UiKit.roundedRect(
                                    sel ? ThemeManager.surface2Color(PlayerThemeStudioActivity.this)
                                            : ThemeManager.surfaceColor(PlayerThemeStudioActivity.this),
                                    UiKit.dp(PlayerThemeStudioActivity.this, 16),
                                    sel ? 2 : 1,
                                    sel ? accent : ThemeManager.lineColor(PlayerThemeStudioActivity.this)));

                            // Live miniature Play button preview
                            int previewStyle = (idx == MusicPlayerStylePrefs.PLAY_BTN_THEME_DEFAULT)
                                    ? MusicPlayerStylePrefs.PLAY_BTN_CIRCLE : idx;
                            FrameLayout prevBtn = new FrameLayout(PlayerThemeStudioActivity.this);
                            int pw = UiKit.dp(PlayerThemeStudioActivity.this,
                                    previewStyle == MusicPlayerStylePrefs.PLAY_BTN_CAPSULE ? 60 : 44);
                            int ph = UiKit.dp(PlayerThemeStudioActivity.this,
                                    previewStyle == MusicPlayerStylePrefs.PLAY_BTN_CAPSULE ? 40 : 44);
                            prevBtn.setBackground(MusicPlayerStylePrefs.buildPlayButtonDrawable(
                                    PlayerThemeStudioActivity.this, previewStyle, accent, isLight));

                            ImageView pIcon = new ImageView(PlayerThemeStudioActivity.this);
                            pIcon.setImageResource(R.drawable.ic_play);
                            int icColor = MusicPlayerStylePrefs.resolvePlayButtonIconColor(
                                    previewStyle, accent, accentInk, isLight);
                            pIcon.setColorFilter(icColor, PorterDuff.Mode.SRC_IN);
                            FrameLayout.LayoutParams pilp = new FrameLayout.LayoutParams(
                                    UiKit.dp(PlayerThemeStudioActivity.this, 20),
                                    UiKit.dp(PlayerThemeStudioActivity.this, 20));
                            pilp.gravity = Gravity.CENTER;
                            prevBtn.addView(pIcon, pilp);

                            FrameLayout previewSlot = new FrameLayout(PlayerThemeStudioActivity.this);
                            FrameLayout.LayoutParams pblp = new FrameLayout.LayoutParams(pw, ph);
                            pblp.gravity = Gravity.CENTER;
                            previewSlot.addView(prevBtn, pblp);
                            LinearLayout.LayoutParams slotLp = new LinearLayout.LayoutParams(
                                    UiKit.dp(PlayerThemeStudioActivity.this, 64),
                                    UiKit.dp(PlayerThemeStudioActivity.this, 48));
                            slotLp.setMarginEnd(UiKit.dp(PlayerThemeStudioActivity.this, 12));
                            card.addView(previewSlot, slotLp);

                            TextView tTv = UiKit.label(PlayerThemeStudioActivity.this,
                                    MusicPlayerStylePrefs.PLAY_BTN_LABELS[idx], 14.5f,
                                    sel ? accent : ThemeManager.textPrimary(PlayerThemeStudioActivity.this),
                                    UiKit.fontBold(PlayerThemeStudioActivity.this));
                            card.addView(tTv, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

                            if (sel) {
                                TextView badge = UiKit.label(PlayerThemeStudioActivity.this, "ACTIVE", 9.5f,
                                        accentInk, UiKit.fontBold(PlayerThemeStudioActivity.this));
                                badge.setPadding(UiKit.dp(PlayerThemeStudioActivity.this, 8),
                                        UiKit.dp(PlayerThemeStudioActivity.this, 3),
                                        UiKit.dp(PlayerThemeStudioActivity.this, 8),
                                        UiKit.dp(PlayerThemeStudioActivity.this, 3));
                                badge.setBackground(UiKit.roundedRect(accent, UiKit.dp(PlayerThemeStudioActivity.this, 10), 0, 0));
                                card.addView(badge);
                    }

        card.setOnClickListener(new View.OnClickListener() {
    @Override
            public void onClick(View v) {
                                    MusicPlayerStylePrefs.setPlayBtnStyle(PlayerThemeStudioActivity.this, idx);
                                            d.dismiss();
        rebuildUi();
                    }
                });
        AnimKit.applyPressScale(card);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                            clp.bottomMargin = UiKit.dp(PlayerThemeStudioActivity.this, 8);
                            body.addView(card, clp);
                    }
                    }
                });
                    }

    private interface OnIdx {
        void onPick(int idx);
                    }

    private void pickOption(String title, final String[] labels, final String[] descs,
                            final int currentIdx, final OnIdx onPick) {
        UiKit.showBottomSheet(this, title, null, new UiKit.SheetContentBuilder() {
    @Override
                    public void build(LinearLayout body, final Dialog d) {
                for (int i = 0; i < labels.length; i++) {
                            final int idx = i;
                    boolean sel = (idx == currentIdx);
                    String desc = (descs != null && idx < descs.length) ? descs[idx] : null;
                            body.addView(UiKit.sheetRow(PlayerThemeStudioActivity.this,
                                    sel ? R.drawable.ic_check : R.drawable.ic_sun,
                            labels[i], desc, null, sel, new Runnable() {
    @Override
                    public void run() {
                                            d.dismiss();
                                    if (onPick != null) onPick.onPick(idx);
                    }
                }));
                    }
                    }
                });
                    }

/**
     * Live mini wireframe preview for each of the 10 V2 Player Themes,
     * painted dynamically using KaiTube's active App Theme colors.
 */
    private static final class ThemePreviewView extends View {
        private final int themeIdx;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rf = new RectF();

        ThemePreviewView(Context ctx, int themeIdx) {
            super(ctx);
            this.themeIdx = themeIdx;
                    }

    @Override
        protected void onDraw(Canvas c) {
            super.onDraw(c);
            float w = getWidth();
            float h = getHeight();
            if (w <= 0 || h <= 0) return;

            int bg = ThemeManager.bgColor(getContext());
            int sf = ThemeManager.surface2Color(getContext());
            int ac = ThemeManager.accent(getContext());
            int fg = ThemeManager.textPrimary(getContext());
            int mu = ThemeManager.textMuted(getContext());
            int acSoft = Color.argb(72, Color.red(ac), Color.green(ac), Color.blue(ac));

            // Mini phone frame
            p.setStyle(Paint.Style.FILL);
            p.setColor(bg);
            rf.set(0, 0, w, h);
            c.drawRoundRect(rf, 24, 24, p);

            // Top pill indicator
            p.setColor(sf);
            rf.set(w * 0.30f, h * 0.06f, w * 0.70f, h * 0.13f);
            c.drawRoundRect(rf, 12, 12, p);
            p.setColor(ac);
            rf.set(w * 0.31f, h * 0.07f, w * 0.50f, h * 0.12f);
            c.drawRoundRect(rf, 10, 10, p);

            switch (themeIdx) {
                case MusicPlayerStylePrefs.THEME_CLASSIC:
                    // Original KaiTube Classic: clean square rounded art + ambient glow + crisp controls
                    p.setColor(acSoft);
                    rf.set(w * 0.16f, h * 0.17f, w * 0.84f, h * 0.57f);
                    c.drawRoundRect(rf, 16, 16, p);
                    p.setColor(fg);
                    rf.set(w * 0.14f, h * 0.62f, w * 0.62f, h * 0.655f);
                    c.drawRoundRect(rf, 4, 4, p);
                    drawMiniSeekAndPlay(c, w, h, ac, sf, fg, 0.70f, 0.81f, true);
                    break;

                case MusicPlayerStylePrefs.THEME_BLOB:
                    // Organic soft oval art + centered bars + pill play
                    p.setColor(acSoft);
                    rf.set(w * 0.24f, h * 0.18f, w * 0.76f, h * 0.56f);
                    c.drawOval(rf, p);
            p.setColor(ac);
                    c.drawCircle(w * 0.22f, h * 0.44f, 4, p);
                    drawMiniSeekAndPlay(c, w, h, ac, sf, fg, 0.66f, 0.78f, true);
                    break;

                case MusicPlayerStylePrefs.THEME_CINE:
                    // Full-bleed top hero art + 2-line lyrics
                    p.setColor(acSoft);
                    rf.set(0, 0, w, h * 0.52f);
            c.drawRoundRect(rf, 24, 24, p);
                    drawMiniSeekAndPlay(c, w, h, ac, sf, fg, 0.60f, 0.72f, true);
                    p.setColor(fg);
                    rf.set(w * 0.24f, h * 0.85f, w * 0.76f, h * 0.88f);
                    c.drawRoundRect(rf, 4, 4, p);
                    break;

                case MusicPlayerStylePrefs.THEME_SPEC:
                    // Rounded art + bottom spectrum bars
                    p.setColor(acSoft);
                    rf.set(w * 0.22f, h * 0.17f, w * 0.78f, h * 0.54f);
                    c.drawRoundRect(rf, 18, 18, p);
                    drawMiniSeekAndPlay(c, w, h, ac, sf, fg, 0.62f, 0.73f, true);
            p.setColor(ac);
                    for (int b = 0; b < 9; b++) {
                        float bx = w * (0.10f + b * 0.095f);
                        float bh = h * (0.06f + ((b * 37) % 10) * 0.008f);
                        rf.set(bx, h - bh - 4, bx + w * 0.055f, h - 4);
                    c.drawRoundRect(rf, 4, 4, p);
                    }
                    break;

                case MusicPlayerStylePrefs.THEME_GLASS:
                    // Tall frosted artwork + glass dock
                    p.setColor(acSoft);
                    rf.set(w * 0.14f, h * 0.16f, w * 0.86f, h * 0.58f);
                    c.drawRoundRect(rf, 22, 22, p);
                    drawMiniSeekAndPlay(c, w, h, ac, sf, fg, 0.66f, 0.77f, true);
            p.setColor(sf);
                    rf.set(w * 0.12f, h * 0.87f, w * 0.88f, h * 0.95f);
                    c.drawRoundRect(rf, 14, 14, p);
                    break;

                case MusicPlayerStylePrefs.THEME_ARC:
                    // Small circle art + semicircular arc dial around play button
                    p.setColor(acSoft);
                    c.drawCircle(w * 0.50f, h * 0.34f, w * 0.20f, p);
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(5);
            p.setColor(sf);
                    rf.set(w * 0.18f, h * 0.55f, w * 0.82f, h * 0.96f);
                    c.drawArc(rf, 180, 180, false, p);
            p.setColor(ac);
                    c.drawArc(rf, 180, 95, false, p);
            p.setStyle(Paint.Style.FILL);
                    c.drawCircle(w * 0.50f, h * 0.78f, w * 0.11f, p);
                    break;

                case MusicPlayerStylePrefs.THEME_CARDS:
                    // 3-card depth stack
            p.setColor(sf);
                    rf.set(w * 0.04f, h * 0.24f, w * 0.34f, h * 0.52f);
            c.drawRoundRect(rf, 12, 12, p);
                    rf.set(w * 0.66f, h * 0.24f, w * 0.96f, h * 0.52f);
            c.drawRoundRect(rf, 12, 12, p);
                    p.setColor(acSoft);
                    rf.set(w * 0.22f, h * 0.18f, w * 0.78f, h * 0.56f);
                    c.drawRoundRect(rf, 16, 16, p);
                    drawMiniSeekAndPlay(c, w, h, ac, sf, fg, 0.66f, 0.78f, false);
                    break;

                case MusicPlayerStylePrefs.THEME_SHEET:
                    // Floating art + bottom curved sheet + heart badge
                    p.setColor(acSoft);
                    rf.set(w * 0.26f, h * 0.16f, w * 0.74f, h * 0.46f);
                    c.drawRoundRect(rf, 14, 14, p);
            p.setColor(sf);
                    rf.set(0, h * 0.52f, w, h);
            c.drawRoundRect(rf, 24, 24, p);
            p.setColor(ac);
                    c.drawCircle(w * 0.50f, h * 0.52f, 9, p);
                    drawMiniSeekAndPlay(c, w, h, ac, bg, fg, 0.68f, 0.81f, true);
                    break;

                case MusicPlayerStylePrefs.THEME_STAGE:
                    // Mini header + 3 giant lyrics lines + bottom capsule
                    p.setColor(acSoft);
                    rf.set(w * 0.12f, h * 0.17f, w * 0.28f, h * 0.27f);
                    c.drawRoundRect(rf, 8, 8, p);
                    p.setColor(mu);
                    rf.set(w * 0.12f, h * 0.35f, w * 0.65f, h * 0.39f);
                    c.drawRoundRect(rf, 4, 4, p);
            p.setColor(ac);
                    rf.set(w * 0.12f, h * 0.44f, w * 0.86f, h * 0.52f);
                    c.drawRoundRect(rf, 6, 6, p);
                    p.setColor(mu);
                    rf.set(w * 0.12f, h * 0.57f, w * 0.70f, h * 0.61f);
                    c.drawRoundRect(rf, 4, 4, p);
            p.setColor(sf);
                    rf.set(w * 0.08f, h * 0.70f, w * 0.92f, h * 0.92f);
                    c.drawRoundRect(rf, 18, 18, p);
            p.setColor(ac);
                    c.drawCircle(w * 0.50f, h * 0.82f, 10, p);
                    break;

                case MusicPlayerStylePrefs.THEME_SLEEVE:
                    // Centered spinning vinyl disc with circular album art inside
                    p.setColor(0xFF14161D);
                    c.drawCircle(w * 0.50f, h * 0.37f, w * 0.27f, p);
                    p.setColor(acSoft);
                    c.drawCircle(w * 0.50f, h * 0.37f, w * 0.16f, p);
            p.setColor(bg);
                    c.drawCircle(w * 0.50f, h * 0.37f, w * 0.035f, p);
                    drawMiniSeekAndPlay(c, w, h, ac, sf, fg, 0.70f, 0.81f, true);
                    break;

                case MusicPlayerStylePrefs.THEME_RETRO:
                    // Retro Party: dark synthwave canvas + multi-color glowing RGB frame + RGB wave
                    p.setColor(0xFF0A0618);
            rf.set(0, 0, w, h);
            c.drawRoundRect(rf, 24, 24, p);
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(3.5f);
                    p.setColor(0xFFFF007F);
                    rf.set(w * 0.17f, h * 0.16f, w * 0.83f, h * 0.56f);
                    c.drawRoundRect(rf, 16, 16, p);
            p.setStyle(Paint.Style.FILL);
                    p.setColor(0x4400F0FF);
                    c.drawRoundRect(rf, 16, 16, p);
                    // Multi-color RGB seekbar preview bars
                    int[] retroCols = {0xFFFF007F, 0xFFA855F7, 0xFF00F0FF, 0xFF39FF14, 0xFFFFE600};
                    for (int ri = 0; ri < 10; ri++) {
                        p.setColor(retroCols[ri % retroCols.length]);
                        float rx = w * (0.14f + ri * 0.072f);
                        float rh = h * (0.04f + (ri % 3) * 0.025f);
                        rf.set(rx, h * 0.70f - rh, rx + w * 0.042f, h * 0.70f + rh);
                        c.drawRoundRect(rf, 3, 3, p);
                    }
                    p.setColor(0xFFFF007F);
                    c.drawCircle(w * 0.5f, h * 0.83f, w * 0.095f, p);
                    break;

                case MusicPlayerStylePrefs.THEME_BENTO:
                    // Modular Bento grid tiles
                    p.setColor(acSoft);
                    rf.set(w * 0.10f, h * 0.16f, w * 0.90f, h * 0.48f);
                    c.drawRoundRect(rf, 16, 16, p);
            p.setColor(sf);
                    rf.set(w * 0.10f, h * 0.52f, w * 0.62f, h * 0.64f);
            c.drawRoundRect(rf, 12, 12, p);
                    rf.set(w * 0.66f, h * 0.52f, w * 0.90f, h * 0.64f);
            c.drawRoundRect(rf, 12, 12, p);
                    rf.set(w * 0.10f, h * 0.68f, w * 0.90f, h * 0.86f);
                    c.drawRoundRect(rf, 14, 14, p);
            p.setColor(ac);
                    rf.set(w * 0.43f, h * 0.72f, w * 0.57f, h * 0.82f);
                    c.drawRoundRect(rf, 6, 6, p);
                    break;
                    }
                    }

        private void drawMiniSeekAndPlay(Canvas c, float w, float h, int ac, int sf, int fg,
                                         float barY, float playY, boolean roundPlay) {
            p.setColor(sf);
            rf.set(w * 0.14f, h * barY, w * 0.86f, h * barY + 5);
                        c.drawRoundRect(rf, 3, 3, p);
            p.setColor(ac);
            rf.set(w * 0.14f, h * barY, w * 0.48f, h * barY + 5);
                        c.drawRoundRect(rf, 3, 3, p);
            if (roundPlay) {
                c.drawCircle(w * 0.50f, h * playY, 11, p);
            } else {
                rf.set(w * 0.50f - 11, h * playY - 11, w * 0.50f + 11, h * playY + 11);
                c.drawRoundRect(rf, 7, 7, p);
                    }
                    p.setColor(fg);
            c.drawCircle(w * 0.28f, h * playY, 4, p);
            c.drawCircle(w * 0.72f, h * playY, 4, p);
                    }
                    }
                    }
