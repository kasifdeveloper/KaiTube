package com.kaitube;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.media.audiofx.BassBoost;
import android.media.audiofx.Equalizer;
import android.view.Gravity;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Built-in Android AudioFX Equalizer + BassBoost attached to Media3's audioSessionId.
 * Includes 10 Flow-inspired presets + interactive band sliders + persistent settings.
 */
public final class MusicEqualizerManager {

    private static final String PREFS = "kaitube_music_eq";
    private static final String KEY_ENABLED = "eq_enabled";
    private static final String KEY_PRESET = "eq_preset";
    private static final String KEY_BASS = "eq_bass";

    public static final String[] PRESET_NAMES = {
            "Flat", "Bass Boost", "Pop", "Rock", "Hip-Hop",
            "Electronic", "Acoustic", "Classical", "Jazz", "Vocal"
    };

    // Normalized 5-band curves in dB (-6 to +6 dB, mapped onto device band range)
    private static final float[][] PRESET_DB = {
            {0f, 0f, 0f, 0f, 0f},          // Flat
            {6f, 3.5f, 0f, 0.5f, 1.5f},    // Bass Boost
            {-1f, 2f, 4f, 2f, -1f},        // Pop
            {4.5f, 2f, -1.5f, 3f, 5f},     // Rock
            {5.5f, 4f, 0f, 1.5f, 3.5f},    // Hip-Hop
            {5f, 1.5f, -1f, 3f, 5f},       // Electronic
            {2.5f, 1f, 0f, 2f, 3f},        // Acoustic
            {3f, 1f, -1.5f, 2f, 3.5f},     // Classical
            {3f, 1.5f, -1f, 2.5f, 3.5f},   // Jazz
            {-2f, 0f, 4f, 3.5f, 1f}        // Vocal
    };

    private static volatile MusicEqualizerManager instance;
    private final Context appCtx;
    private final SharedPreferences prefs;

    private Equalizer equalizer;
    private BassBoost bassBoost;
    private int attachedSessionId = -1;

    public static MusicEqualizerManager get(Context ctx) {
        if (instance == null) {
            synchronized (MusicEqualizerManager.class) {
        if (instance == null) {
                    instance = new MusicEqualizerManager(ctx.getApplicationContext());
                }
                }
                }
        return instance;
                }

    private MusicEqualizerManager(Context ctx) {
        this.appCtx = ctx;
        this.prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
                }

    public boolean isEnabled() {
        return prefs.getBoolean(KEY_ENABLED, false);
                }

    public int getPresetIndex() {
        return prefs.getInt(KEY_PRESET, 0);
                }

    public int getBassStrength() {
        return prefs.getInt(KEY_BASS, 0);
                }

    public synchronized void attachToSession(int audioSessionId) {
        if (audioSessionId <= 0) return;
        if (audioSessionId == attachedSessionId && equalizer != null) {
            applySavedSettings();
            return;
                }
        release();
        try {
            equalizer = new Equalizer(0, audioSessionId);
            bassBoost = new BassBoost(0, audioSessionId);
            attachedSessionId = audioSessionId;
            applySavedSettings();
        } catch (Throwable ignored) {
        release();
                }
                }

    public synchronized void applySavedSettings() {
        if (equalizer == null) return;
        try {
            boolean enabled = isEnabled();
            equalizer.setEnabled(enabled);
            int preset = getPresetIndex();
            short bands = equalizer.getNumberOfBands();
            short[] range = equalizer.getBandLevelRange();
            short minMb = range[0];
            short maxMb = range[1];

            for (short b = 0; b < bands; b++) {
                short savedMb;
                if (preset >= 0 && preset < PRESET_DB.length) {
                    float[] curve = PRESET_DB[preset];
                    int ci = Math.min(curve.length - 1, (b * curve.length) / Math.max(1, bands));
                    int mb = Math.round(curve[ci] * 100f);
                    savedMb = (short) Math.max(minMb, Math.min(maxMb, mb));
                } else {
                    savedMb = (short) prefs.getInt("band_" + b, 0);
                    savedMb = (short) Math.max(minMb, Math.min(maxMb, savedMb));
                }
                equalizer.setBandLevel(b, savedMb);
                }

            if (bassBoost != null) {
                int bass = getBassStrength();
                bassBoost.setEnabled(enabled && bass > 0);
                if (bassBoost.getStrengthSupported()) {
                    bassBoost.setStrength((short) Math.max(0, Math.min(1000, bass)));
                }
                }
        } catch (Throwable ignored) {}
                }

    public synchronized void setEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_ENABLED, enabled).apply();
            applySavedSettings();
                }

    public synchronized void applyPreset(int presetIdx) {
        prefs.edit().putInt(KEY_PRESET, presetIdx).apply();
            applySavedSettings();
                }

    public synchronized void setBandLevel(short band, short levelMb) {
        prefs.edit().putInt(KEY_PRESET, -1).putInt("band_" + band, levelMb).apply();
        if (equalizer != null) {
        try {
                equalizer.setBandLevel(band, levelMb);
        } catch (Throwable ignored) {}
                }
                }

    public synchronized void setBassStrength(int strength0To1000) {
        int clamped = Math.max(0, Math.min(1000, strength0To1000));
        prefs.edit().putInt(KEY_BASS, clamped).apply();
            if (bassBoost != null) {
        try {
                bassBoost.setEnabled(isEnabled() && clamped > 0);
                if (bassBoost.getStrengthSupported()) {
                    bassBoost.setStrength((short) clamped);
                }
        } catch (Throwable ignored) {}
                }
                }

    public synchronized void release() {
        try {
            if (equalizer != null) equalizer.release();
        } catch (Throwable ignored) {}
        try {
            if (bassBoost != null) bassBoost.release();
        } catch (Throwable ignored) {}
        equalizer = null;
        bassBoost = null;
        attachedSessionId = -1;
                }

    // ==================== INTERACTIVE EQUALIZER SHEET ====================

    public static void showEqualizerSheet(final Activity act, int audioSessionId) {
        final MusicEqualizerManager mgr = get(act);
        mgr.attachToSession(audioSessionId);

        if (mgr.equalizer == null) {
            Toast.makeText(act, "Start playing a song to adjust the Equalizer", Toast.LENGTH_SHORT).show();
            return;
                }

        final short numBands = mgr.equalizer.getNumberOfBands();
        final short[] range = mgr.equalizer.getBandLevelRange();
        final short minMb = range[0];
        final short maxMb = range[1];
        final int spanMb = Math.max(1, maxMb - minMb);

        UiKit.showBottomSheet(act, "Equalizer & Bass Boost", "AudioFX Studio",
                new UiKit.SheetContentBuilder() {
                    @Override
                    public void build(final LinearLayout body, final Dialog dialog) {
                        // 1. Master Enable Toggle
                        body.addView(UiKit.settingToggleRow(act, "Enable Equalizer",
                                "Apply EQ presets and bass boost to music playback",
                                mgr.isEnabled(), new UiKit.ToggleCallback() {
                    @Override
                                    public void onChanged(boolean value) {
                                        mgr.setEnabled(value);
                }
                                }));

                        // 2. Preset Chips Strip
                        final LinearLayout chipRow = new LinearLayout(act);
                        chipRow.setOrientation(LinearLayout.HORIZONTAL);
                        chipRow.setPadding(UiKit.dp(act, 4), UiKit.dp(act, 8), UiKit.dp(act, 4), UiKit.dp(act, 10));
                        HorizontalScrollView chipScroll = new HorizontalScrollView(act);
                        chipScroll.setHorizontalScrollBarEnabled(false);
                        chipScroll.addView(chipRow);
                        body.addView(chipScroll);

                        final SeekBar[] bandBars = new SeekBar[numBands];
                        final TextView[] bandVals = new TextView[numBands];

                        final Runnable[] refreshChips = new Runnable[1];
                        refreshChips[0] = new Runnable() {
                    @Override
                            public void run() {
                                chipRow.removeAllViews();
                                int activePreset = mgr.getPresetIndex();
                                for (int i = 0; i < PRESET_NAMES.length; i++) {
                                    final int idx = i;
                                    TextView chip = UiKit.chip(act, PRESET_NAMES[i], idx == activePreset,
                                            new Runnable() {
                    @Override
                            public void run() {
                                                    if (!mgr.isEnabled()) mgr.setEnabled(true);
                                                    mgr.applyPreset(idx);
                                                    refreshChips[0].run();
                                                    // Sync band sliders visually
                                                    for (short b = 0; b < numBands; b++) {
        try {
                                                            short cur = mgr.equalizer.getBandLevel(b);
                                                            if (bandBars[b] != null) {
                                                                bandBars[b].setProgress(cur - minMb);
                }
                                                            if (bandVals[b] != null) {
                                                                bandVals[b].setText(formatDb(cur));
                }
        } catch (Throwable ignored) {}
                }
                }
                                            });
                                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                                            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                                    lp.setMarginEnd(UiKit.dp(act, 8));
                                    chipRow.addView(chip, lp);
                }
                }
    };
                                                    refreshChips[0].run();

                        // 3. Band Sliders
                                                    for (short b = 0; b < numBands; b++) {
                            final short band = b;
                            int hz = 0;
                            short curLevel = 0;
        try {
                                hz = mgr.equalizer.getCenterFreq(band) / 1000;
                                curLevel = mgr.equalizer.getBandLevel(band);
        } catch (Throwable ignored) {}

                            LinearLayout row = new LinearLayout(act);
                            row.setOrientation(LinearLayout.HORIZONTAL);
                            row.setGravity(Gravity.CENTER_VERTICAL);
                            row.setPadding(UiKit.dp(act, 4), UiKit.dp(act, 6), UiKit.dp(act, 4), UiKit.dp(act, 6));

                            String freqLabel = hz >= 1000 ? ((hz / 1000) + " kHz") : (hz + " Hz");
                            TextView fTv = UiKit.label(act, freqLabel, 12f,
                                    ThemeManager.textMuted(act), UiKit.fontSemiBold(act));
                            row.addView(fTv, new LinearLayout.LayoutParams(
                                    UiKit.dp(act, 56), LinearLayout.LayoutParams.WRAP_CONTENT));

                            SeekBar sb = new SeekBar(act);
                            sb.setMax(spanMb);
                            sb.setProgress(Math.max(0, curLevel - minMb));
                            sb.setProgressTintList(ColorStateList.valueOf(ThemeManager.accent(act)));
                            sb.setThumbTintList(ColorStateList.valueOf(ThemeManager.accent(act)));
                            bandBars[b] = sb;

                            final TextView vTv = UiKit.label(act, formatDb(curLevel), 11.5f,
                                    ThemeManager.textPrimary(act), UiKit.fontMedium(act));
                            vTv.setGravity(Gravity.END);
                            bandVals[b] = vTv;

                            sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                    @Override
                                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                                    if (!fromUser) return;
                                    short lvl = (short) (minMb + progress);
                                    vTv.setText(formatDb(lvl));
                                                    if (!mgr.isEnabled()) mgr.setEnabled(true);
                                    mgr.setBandLevel(band, lvl);
                                                    refreshChips[0].run();
                }
                    @Override
                                public void onStartTrackingTouch(SeekBar seekBar) {}
                    @Override
                                public void onStopTrackingTouch(SeekBar seekBar) {}
                                            });

                            row.addView(sb, new LinearLayout.LayoutParams(
                                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                            row.addView(vTv, new LinearLayout.LayoutParams(
                                    UiKit.dp(act, 52), LinearLayout.LayoutParams.WRAP_CONTENT));
                            body.addView(row);
                }

                        // 4. Bass Boost Slider
                        LinearLayout bassRow = new LinearLayout(act);
                        bassRow.setOrientation(LinearLayout.HORIZONTAL);
                        bassRow.setGravity(Gravity.CENTER_VERTICAL);
                        bassRow.setPadding(UiKit.dp(act, 4), UiKit.dp(act, 12), UiKit.dp(act, 4), UiKit.dp(act, 6));

                        TextView bassLbl = UiKit.label(act, "Bass", 13f,
                                ThemeManager.textPrimary(act), UiKit.fontSemiBold(act));
                        bassRow.addView(bassLbl, new LinearLayout.LayoutParams(
                                    UiKit.dp(act, 56), LinearLayout.LayoutParams.WRAP_CONTENT));

                        SeekBar bassBar = new SeekBar(act);
                        bassBar.setMax(1000);
                        bassBar.setProgress(mgr.getBassStrength());
                        bassBar.setProgressTintList(ColorStateList.valueOf(ThemeManager.accent(act)));
                        bassBar.setThumbTintList(ColorStateList.valueOf(ThemeManager.accent(act)));

                        final TextView bassPct = UiKit.label(act, (mgr.getBassStrength() / 10) + "%", 12f,
                                ThemeManager.accent(act), UiKit.fontBold(act));
                        bassPct.setGravity(Gravity.END);

                        bassBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                    @Override
                                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                                    if (!fromUser) return;
                                bassPct.setText((progress / 10) + "%");
                                                    if (!mgr.isEnabled()) mgr.setEnabled(true);
                                mgr.setBassStrength(progress);
                }
                    @Override
                                public void onStartTrackingTouch(SeekBar seekBar) {}
                    @Override
                                public void onStopTrackingTouch(SeekBar seekBar) {}
                                            });

                        bassRow.addView(bassBar, new LinearLayout.LayoutParams(
                                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                        bassRow.addView(bassPct, new LinearLayout.LayoutParams(
                                    UiKit.dp(act, 52), LinearLayout.LayoutParams.WRAP_CONTENT));
                        body.addView(bassRow);
                }
                                            });
                }

    private static String formatDb(short mb) {
        float db = mb / 100f;
        return (db > 0 ? "+" : "") + String.format(java.util.Locale.US, "%.1f dB", db);
                }
                }
