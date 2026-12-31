package com.kaitube;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

/**
 * Flagship custom Canvas SeekBar for KaiTube Music.
 * - 100% App Theme Accent colored (ThemeManager.accent(ctx)).
 * - Edgeless (zero knob/blob) on Equalizer & Live Song Waves SeekBars.
 * - Reference medical-neon Heartbeat (ECG) with double-glow P-QRS-T spikes & tiny spark tip.
 * - Real-time audio-reactive via ExoPlayer's zero-permission LivePcmAudioProcessor.
 * - Floating scrub timestamp bubble + subtle haptic ticks while dragging.
 */
public final class CustomPlayerSeekBar extends View {

    public interface OnSeekListener {
        void onSeeking(int progress);
        void onSeekFinished(int progress);
    }

    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint activePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint coreBrightPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint knobHaloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint knobPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint knobCorePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bubbleBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bubbleTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path wavePath = new Path();
    private final Path waterPath = new Path();
    private final RectF rf = new RectF();

    private int style = MusicPlayerStylePrefs.SEEKBAR_MINIMAL;
    private int progress = 0; // 0..1000
    private long totalDurationMs = 0L;
    private int accentColor = 0xFFFF3D57;
    private int trackColor = 0x38FFFFFF;
    private boolean playing = false;
    private boolean dragging = false;
    private boolean previewMode = false;
    private int lastHapticBucket = -1;

    private float phase = 0f;
    private float liveBeat = 0f;
    private final float[] audioBands = new float[AudioReactiveEngine.BAND_COUNT];
    private boolean hasAudioBands = false;
    private OnSeekListener listener;

    public CustomPlayerSeekBar(Context ctx) {
        super(ctx);
        trackPaint.setStyle(Paint.Style.STROKE);
        trackPaint.setStrokeCap(Paint.Cap.ROUND);

        activePaint.setStyle(Paint.Style.STROKE);
        activePaint.setStrokeCap(Paint.Cap.ROUND);
        activePaint.setStrokeJoin(Paint.Join.ROUND);

        glowPaint.setStyle(Paint.Style.STROKE);
        glowPaint.setStrokeCap(Paint.Cap.ROUND);
        glowPaint.setStrokeJoin(Paint.Join.ROUND);

        coreBrightPaint.setStyle(Paint.Style.STROKE);
        coreBrightPaint.setStrokeCap(Paint.Cap.ROUND);
        coreBrightPaint.setStrokeJoin(Paint.Join.ROUND);
        coreBrightPaint.setColor(0xCCFFFFFF);

        fillPaint.setStyle(Paint.Style.FILL);
        knobHaloPaint.setStyle(Paint.Style.FILL);
        knobPaint.setStyle(Paint.Style.FILL);
        knobCorePaint.setStyle(Paint.Style.FILL);
        knobCorePaint.setColor(0x66FFFFFF);

        bubbleBgPaint.setStyle(Paint.Style.FILL);
        bubbleBgPaint.setColor(0xDD111319);
        bubbleTextPaint.setColor(Color.WHITE);
        bubbleTextPaint.setTextAlign(Paint.Align.CENTER);
        bubbleTextPaint.setTextSize(dp(11f));
        bubbleTextPaint.setTypeface(UiKit.fontBold(ctx));

        for (int i = 0; i < audioBands.length; i++) {
            float p = (float) i / Math.max(1, audioBands.length - 1);
            audioBands[i] = 0.22f + 0.58f * (float) Math.abs(Math.sin(i * 0.72 + 0.5)) * (0.65f + 0.35f * (float) Math.sin(p * Math.PI));
    }
    }

    public static boolean isTallStyle(int seekBarStyle) {
        return seekBarStyle == MusicPlayerStylePrefs.SEEKBAR_HEARTBEAT
                || seekBarStyle == MusicPlayerStylePrefs.SEEKBAR_HEARTBEAT_SOLID
                || seekBarStyle == MusicPlayerStylePrefs.SEEKBAR_SONG_WAVES
                || seekBarStyle == MusicPlayerStylePrefs.SEEKBAR_CAPSULE_EQ
                || seekBarStyle == MusicPlayerStylePrefs.SEEKBAR_RETRO_RGB;
    }

    public static boolean isAudioReactiveStyle(int seekBarStyle) {
        return seekBarStyle == MusicPlayerStylePrefs.SEEKBAR_SONG_WAVES
                || seekBarStyle == MusicPlayerStylePrefs.SEEKBAR_CAPSULE_EQ
                || seekBarStyle == MusicPlayerStylePrefs.SEEKBAR_RETRO_RGB;
    }

    public void setStyle(int seekBarStyle) {
        this.style = seekBarStyle;
        invalidate();
    }

    public void setColors(int accent, int track) {
        this.accentColor = accent;
        this.trackColor = track;
        invalidate();
    }

    public void setProgress(int p) {
        this.progress = Math.max(0, Math.min(1000, p));
        invalidate();
    }

    public void setTotalDurationMs(long durMs) {
        this.totalDurationMs = Math.max(0L, durMs);
    }

    public void setPlaying(boolean isPlaying) {
        if (this.playing != isPlaying) {
            this.playing = isPlaying;
        invalidate();
    }
    }

    public void setPreviewMode(boolean preview) {
        this.previewMode = preview;
        this.playing = preview;
        invalidate();
    }

    public void updateAudioState(float[] bands, float beatEnergy, boolean isPlaying) {
            this.playing = isPlaying;
        this.liveBeat = Math.max(0f, Math.min(1f, beatEnergy));
        if (bands != null && bands.length > 0) {
            this.hasAudioBands = true;
            int n = Math.min(audioBands.length, bands.length);
            for (int i = 0; i < n; i++) {
                audioBands[i] += (bands[i] - audioBands[i]) * 0.62f;
    }
    }
        invalidate();
    }

    public void setOnSeekListener(OnSeekListener l) {
        this.listener = l;
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;

        boolean edgeless = (style == MusicPlayerStylePrefs.SEEKBAR_SONG_WAVES
                || style == MusicPlayerStylePrefs.SEEKBAR_CAPSULE_EQ
                || style == MusicPlayerStylePrefs.SEEKBAR_RETRO_RGB);
        float padX = edgeless ? dp(2f) : dp(previewMode ? 8f : 10f);
        float usableW = Math.max(1f, w - padX * 2f);
        float cy = h * 0.5f;
        float frac = progress / 1000f;
        float thumbX = padX + usableW * frac;

        int rA = Color.red(accentColor);
        int gA = Color.green(accentColor);
        int bA = Color.blue(accentColor);

        switch (style) {
            case MusicPlayerStylePrefs.SEEKBAR_GENTLE_WAVE:
                drawGentleWave(canvas, padX, w - padX, cy, thumbX);
                drawRoundKnob(canvas, thumbX, cy, rA, gA, bA);
                break;
            case MusicPlayerStylePrefs.SEEKBAR_HEARTBEAT:
                drawHeartbeatEcg(canvas, padX, w - padX, cy, h, thumbX, rA, gA, bA);
                // Reference ECG uses a tiny glowing spark star at tip, NOT a bulky round blob
                drawEcgSparkTip(canvas, thumbX, cy, rA, gA, bA);
                break;
            case MusicPlayerStylePrefs.SEEKBAR_HEARTBEAT_SOLID:
                drawHeartbeatMinimal(canvas, padX, w - padX, cy, h, thumbX);
                drawMinimalSolidDot(canvas, thumbX, cy);
                break;
            case MusicPlayerStylePrefs.SEEKBAR_WATER:
                drawWaterWave(canvas, padX, w - padX, cy, thumbX, rA, gA, bA);
                drawRoundKnob(canvas, thumbX, cy, rA, gA, bA);
                break;
            case MusicPlayerStylePrefs.SEEKBAR_SONG_WAVES:
                // 100% EDGELESS — zero blob/knob!
                drawSongWaves(canvas, padX, w - padX, cy, h, thumbX);
                break;
            case MusicPlayerStylePrefs.SEEKBAR_CAPSULE_EQ:
                // 100% EDGELESS — stacked LED equalizer columns, zero blob/knob!
                drawCapsuleEq(canvas, padX, w - padX, cy, h, thumbX, rA, gA, bA);
                break;
            case MusicPlayerStylePrefs.SEEKBAR_NEON_GLOW:
                drawNeonGlow(canvas, padX, w - padX, cy, thumbX, rA, gA, bA);
                drawRoundKnob(canvas, thumbX, cy, rA, gA, bA);
                break;
            case MusicPlayerStylePrefs.SEEKBAR_RETRO_RGB:
                // 100% EDGELESS multi-color glowing RGB party soundwave!
                drawRetroRgbWave(canvas, padX, w - padX, cy, h, thumbX);
                break;
            case MusicPlayerStylePrefs.SEEKBAR_MINIMAL:
            default:
                drawCleanMinimal(canvas, padX, w - padX, cy, thumbX);
                drawRoundKnob(canvas, thumbX, cy, rA, gA, bA);
                break;
    }

        // Sleek floating scrub timestamp bubble while dragging (auto-vanishes on finger lift)
        if (dragging && !previewMode && totalDurationMs > 0L) {
            String timeTxt = MusicModels.formatTimeCode((totalDurationMs * progress / 1000L) / 1000L);
            float bw = Math.max(dp(44f), bubbleTextPaint.measureText(timeTxt) + dp(16f));
            float bh = dp(20f);
            float bx = Math.max(bw * 0.5f + dp(4f), Math.min(w - bw * 0.5f - dp(4f), thumbX));
            float by = dp(2f);
            rf.set(bx - bw * 0.5f, by, bx + bw * 0.5f, by + bh);
            canvas.drawRoundRect(rf, bh * 0.5f, bh * 0.5f, bubbleBgPaint);
            canvas.drawText(timeTxt, bx, by + bh * 0.72f, bubbleTextPaint);
    }

        boolean selfAnimated = (style == MusicPlayerStylePrefs.SEEKBAR_GENTLE_WAVE
                || style == MusicPlayerStylePrefs.SEEKBAR_WATER
                || (previewMode && isAudioReactiveStyle(style)));
        if (playing && selfAnimated) {
            phase += (style == MusicPlayerStylePrefs.SEEKBAR_WATER ? 0.085f : 0.055f);
            if (phase > 6283f) phase = 0f;
            postInvalidateOnAnimation();
    }
    }

    private void drawRoundKnob(Canvas c, float thumbX, float cy, int rA, int gA, int bA) {
        float baseR = dp(previewMode ? 5.0f : 6.6f);
        float knobR = dragging ? baseR * 1.28f : baseR;
        knobHaloPaint.setColor(Color.argb(dragging ? 105 : 64, rA, gA, bA));
        c.drawCircle(thumbX, cy, knobR * 1.65f, knobHaloPaint);

        knobPaint.setColor(accentColor);
        c.drawCircle(thumbX, cy, knobR, knobPaint);
        c.drawCircle(thumbX - knobR * 0.22f, cy - knobR * 0.22f, knobR * 0.32f, knobCorePaint);
    }

    private void drawEcgSparkTip(Canvas c, float x, float y, int rA, int gA, int bA) {
        // Crisp, solid, compact edge bubble (no faded halo blur)
        float baseR = dp(previewMode ? 3.2f : 4.2f);
        float r = dragging ? baseR * 1.25f : baseR;
        knobPaint.setColor(accentColor);
        c.drawCircle(x, y, r, knobPaint);
        knobCorePaint.setColor(Color.WHITE);
        c.drawCircle(x, y, r * 0.42f, knobCorePaint);
    }

    private void drawMinimalSolidDot(Canvas c, float x, float y) {
        float baseR = dp(previewMode ? 3.0f : 4.0f);
        float r = dragging ? baseR * 1.2f : baseR;
        knobPaint.setColor(accentColor);
        c.drawCircle(x, y, r, knobPaint);
    }

    private void drawCleanMinimal(Canvas c, float startX, float endX, float cy, float thumbX) {
        trackPaint.setColor(trackColor);
        trackPaint.setStrokeWidth(dp(previewMode ? 3f : 3.8f));
        c.drawLine(startX, cy, endX, cy, trackPaint);

        activePaint.setColor(accentColor);
        activePaint.setStrokeWidth(dp(previewMode ? 3.4f : 4.2f));
        c.drawLine(startX, cy, thumbX, cy, activePaint);
    }

    private void drawGentleWave(Canvas c, float startX, float endX, float cy, float thumbX) {
        trackPaint.setColor(trackColor);
        trackPaint.setStrokeWidth(dp(previewMode ? 2.6f : 3.2f));
        c.drawLine(thumbX, cy, endX, cy, trackPaint);

        activePaint.setColor(accentColor);
        activePaint.setStrokeWidth(dp(previewMode ? 3.0f : 3.6f));

        float wavelength = dp(previewMode ? 34f : 48f);
        float amp = dp(playing ? (previewMode ? 3.6f : 4.4f) : 1.0f);
        wavePath.reset();
        float x = startX;
        boolean first = true;
        float step = Math.max(2f, dp(2f));
        while (x <= thumbX) {
            float edge = Math.min(1f, Math.min((x - startX) / dp(14f), (thumbX - x) / dp(12f)));
            float y = cy + (float) Math.sin((x / wavelength) * Math.PI * 2.0 - phase) * amp * Math.max(0f, edge);
            if (first) { wavePath.moveTo(x, y); first = false; }
            else wavePath.lineTo(x, y);
            x += step;
    }
        if (first) { wavePath.moveTo(startX, cy); wavePath.lineTo(thumbX, cy); }
        else wavePath.lineTo(thumbX, cy);
        c.drawPath(wavePath, activePaint);
    }

/**
     * Reference-inspired dramatic medical neon Heartbeat (ECG) with tall glowing P-QRS-T spikes
     * and generous flat resting intervals, pulsing dynamically with live song beat energy.
 */
    private void drawHeartbeatEcg(Canvas c, float startX, float endX, float cy, float h, float thumbX, int rA, int gA, int bA) {
        trackPaint.setColor(trackColor);
        trackPaint.setStrokeWidth(dp(previewMode ? 1.8f : 2.2f));
        c.drawLine(thumbX, cy, endX, cy, trackPaint);

        float period = dp(previewMode ? 76f : 104f);
        float maxUp = Math.min(h * 0.44f, dp(previewMode ? 16.5f : 22.0f));
        // Stable static ECG waveform (does not bounce with audio/EQ; only Studio Heartbeat is reactive)
        float beatBoost = 0.88f;

        wavePath.reset();
        float x = startX;
        boolean first = true;
        float step = Math.max(1.2f, dp(1.2f));
        while (x <= thumbX) {
            float u = ((x - startX) % period) / period;
            float ecg = 0f;
            if (u >= 0.14f && u < 0.21f) {
                // Smooth P wave
                ecg = -0.17f * (float) Math.sin(((u - 0.14f) / 0.07f) * Math.PI);
            } else if (u >= 0.24f && u < 0.275f) {
                // Sharp Q dip
                ecg = 0.24f * (float) Math.sin(((u - 0.24f) / 0.035f) * Math.PI);
            } else if (u >= 0.275f && u < 0.34f) {
                // Tall dramatic R spike (just like reference image!)
                ecg = -1.0f * (float) Math.sin(((u - 0.275f) / 0.065f) * Math.PI);
            } else if (u >= 0.34f && u < 0.39f) {
                // Deep S dip below baseline
                ecg = 0.56f * (float) Math.sin(((u - 0.34f) / 0.05f) * Math.PI);
            } else if (u >= 0.43f && u < 0.54f) {
                // Graceful T wave
                ecg = -0.34f * (float) Math.sin(((u - 0.43f) / 0.11f) * Math.PI);
    }
            float edge = Math.min(1f, (thumbX - x) / dp(10f));
            float y = cy + ecg * maxUp * beatBoost * Math.max(0f, edge);
            if (first) { wavePath.moveTo(x, y); first = false; }
            else wavePath.lineTo(x, y);
            x += step;
    }
        if (first) { wavePath.moveTo(startX, cy); wavePath.lineTo(thumbX, cy); }
        else wavePath.lineTo(thumbX, cy);

        // Outer neon bloom glow
        glowPaint.setColor(Color.argb(90, rA, gA, bA));
        glowPaint.setStrokeWidth(dp(previewMode ? 6.0f : 7.8f));
        c.drawPath(wavePath, glowPaint);

        // Crisp accent stroke
        activePaint.setColor(accentColor);
        activePaint.setStrokeWidth(dp(previewMode ? 2.2f : 2.8f));
        c.drawPath(wavePath, activePaint);

        // Electric bright inner filament
        coreBrightPaint.setStrokeWidth(dp(previewMode ? 0.9f : 1.1f));
        c.drawPath(wavePath, coreBrightPaint);
    }

/**
     * Ultra-minimalist solid P-QRS-T heartbeat waveform: exact same ECG shape
     * as Heartbeat (ECG) with pure solid accent stroke, zero glow, and zero fade.
 */
    private void drawHeartbeatMinimal(Canvas c, float startX, float endX, float cy, float h, float thumbX) {
        trackPaint.setColor(trackColor);
        trackPaint.setStrokeWidth(dp(previewMode ? 1.8f : 2.2f));
        c.drawLine(thumbX, cy, endX, cy, trackPaint);

        float period = dp(previewMode ? 76f : 104f);
        float maxUp = Math.min(h * 0.44f, dp(previewMode ? 16.5f : 22.0f));
        float beatBoost = 0.88f;

        wavePath.reset();
        float x = startX;
        boolean first = true;
        float step = Math.max(1.2f, dp(1.2f));
        while (x <= thumbX) {
            float u = ((x - startX) % period) / period;
            float ecg = 0f;
            if (u >= 0.14f && u < 0.21f) {
                ecg = -0.17f * (float) Math.sin(((u - 0.14f) / 0.07f) * Math.PI);
            } else if (u >= 0.24f && u < 0.275f) {
                ecg = 0.24f * (float) Math.sin(((u - 0.24f) / 0.035f) * Math.PI);
            } else if (u >= 0.275f && u < 0.34f) {
                ecg = -1.0f * (float) Math.sin(((u - 0.275f) / 0.065f) * Math.PI);
            } else if (u >= 0.34f && u < 0.39f) {
                ecg = 0.56f * (float) Math.sin(((u - 0.34f) / 0.05f) * Math.PI);
            } else if (u >= 0.43f && u < 0.54f) {
                ecg = -0.34f * (float) Math.sin(((u - 0.43f) / 0.11f) * Math.PI);
    }
            float edge = Math.min(1f, (thumbX - x) / dp(10f));
            float y = cy + ecg * maxUp * beatBoost * Math.max(0f, edge);
            if (first) { wavePath.moveTo(x, y); first = false; }
            else wavePath.lineTo(x, y);
            x += step;
    }
        if (first) { wavePath.moveTo(startX, cy); wavePath.lineTo(thumbX, cy); }
        else wavePath.lineTo(thumbX, cy);

        activePaint.setColor(accentColor);
        activePaint.setStrokeWidth(dp(previewMode ? 2.1f : 2.6f));
        c.drawPath(wavePath, activePaint);
    }

    private void drawWaterWave(Canvas c, float startX, float endX, float cy, float thumbX, int rA, int gA, int bA) {
        trackPaint.setColor(trackColor);
        trackPaint.setStrokeWidth(dp(previewMode ? 2.8f : 3.4f));
        c.drawLine(startX, cy, endX, cy, trackPaint);
        if (thumbX <= startX + 2f) return;

        float baseBottom = cy + dp(previewMode ? 5.5f : 6.8f);
        float wl1 = dp(previewMode ? 26f : 38f);
        float wl2 = dp(previewMode ? 18f : 26f);
        float amp1 = dp(playing ? (previewMode ? 3.2f : 4.2f) : 1.4f);
        float amp2 = dp(playing ? (previewMode ? 2.2f : 2.8f) : 0.9f);
        float step = Math.max(2f, dp(2f));

        waterPath.reset();
        waterPath.moveTo(startX, baseBottom);
        for (float x = startX; x <= thumbX; x += step) {
            float y = cy - dp(0.8f) + (float) Math.sin((x / wl2) * Math.PI * 2.0 + phase * 1.25f) * amp2;
            waterPath.lineTo(x, y);
    }
        waterPath.lineTo(thumbX, baseBottom);
        waterPath.close();
        fillPaint.setColor(Color.argb(95, rA, gA, bA));
        c.drawPath(waterPath, fillPaint);

        waterPath.reset();
        wavePath.reset();
        waterPath.moveTo(startX, baseBottom);
        boolean first = true;
        for (float x = startX; x <= thumbX; x += step) {
            float y = cy + (float) Math.sin((x / wl1) * Math.PI * 2.0 - phase) * amp1;
            waterPath.lineTo(x, y);
            if (first) { wavePath.moveTo(x, y); first = false; }
            else wavePath.lineTo(x, y);
    }
        waterPath.lineTo(thumbX, baseBottom);
        waterPath.close();
        fillPaint.setColor(Color.argb(180, rA, gA, bA));
        c.drawPath(waterPath, fillPaint);

        activePaint.setColor(accentColor);
        activePaint.setStrokeWidth(dp(previewMode ? 2.0f : 2.4f));
        c.drawPath(wavePath, activePaint);
    }

/**
     * 100% EDGELESS Live Song Waves: 40 tall vertical sound bars dancing powerfully
     * to real ExoPlayer PCM audio frequencies. Zero knob/blob!
 */
    private void drawSongWaves(Canvas c, float startX, float endX, float cy, float h, float thumbX) {
        int bars = previewMode ? 32 : 42;
        float span = endX - startX;
        float slot = span / bars;
        float barW = Math.max(dp(2.2f), slot * 0.56f);
        float maxHalfH = Math.min(h * 0.44f, dp(previewMode ? 15.5f : 21.0f));

        for (int i = 0; i < bars; i++) {
            float bx = startX + i * slot + (slot - barW) * 0.5f;
            float centerX = bx + barW * 0.5f;

            float energy;
            if (hasAudioBands && !previewMode) {
                int bandIdx = Math.min(audioBands.length - 1, (i * audioBands.length) / bars);
                energy = Math.min(1.0f, audioBands[bandIdx] * 1.15f + liveBeat * 0.14f);
            } else {
                float p = (float) i / Math.max(1, bars - 1);
                float env = 0.45f + 0.55f * (float) Math.sin(p * Math.PI);
                float dyn = 0.25f + 0.52f * (float) Math.abs(Math.sin(phase * 1.9 + i * 0.52))
                        + 0.23f * (float) Math.abs(Math.cos(phase * 2.8 - i * 0.88));
                energy = Math.max(0.14f, Math.min(1.0f, dyn * env));
    }

            float halfH = Math.max(dp(2.5f), maxHalfH * energy);
            boolean lit = centerX <= thumbX;
            fillPaint.setColor(lit ? accentColor : trackColor);
            rf.set(bx, cy - halfH, bx + barW, cy + halfH);
            c.drawRoundRect(rf, barW * 0.5f, barW * 0.5f, fillPaint);
    }
    }

/**
     * 100% EDGELESS Capsule EQ: 28 tall stacked LED equalizer columns pulsing live
     * to the song's real audio energy. Distinct hi-fi look, zero knob/blob!
 */
    private void drawCapsuleEq(Canvas c, float startX, float endX, float cy, float h, float thumbX, int rA, int gA, int bA) {
        int cols = previewMode ? 22 : 28;
        float span = endX - startX;
        float slot = span / cols;
        float colW = Math.max(dp(3.4f), slot * 0.62f);
        int maxSegs = previewMode ? 5 : 6;
        float segH = dp(previewMode ? 2.6f : 3.2f);
        float segGap = dp(previewMode ? 1.8f : 2.2f);
        float totalBlockH = maxSegs * segH + (maxSegs - 1) * segGap;
        float bottomY = cy + totalBlockH * 0.5f;

        for (int i = 0; i < cols; i++) {
            float bx = startX + i * slot + (slot - colW) * 0.5f;
            float centerX = bx + colW * 0.5f;
            boolean lit = centerX <= thumbX;

            float energy;
            if (hasAudioBands && !previewMode) {
                int bandIdx = Math.min(audioBands.length - 1, (i * audioBands.length) / cols);
                energy = audioBands[bandIdx];
            } else {
                energy = 0.22f + 0.72f * (float) Math.abs(Math.sin(phase * 1.4 + i * 0.62 + 0.3));
    }
            int activeSegs = Math.max(1, Math.min(maxSegs, Math.round(energy * maxSegs)));

            for (int s = 0; s < maxSegs; s++) {
                float top = bottomY - (s + 1) * segH - s * segGap;
                if (s < activeSegs) {
                    if (lit) {
                        int alpha = (s == activeSegs - 1) ? 255 : Math.max(150, 235 - s * 14);
                        fillPaint.setColor(Color.argb(alpha, rA, gA, bA));
            } else {
                        fillPaint.setColor(trackColor);
    }
                    rf.set(bx, top, bx + colW, top + segH);
                    c.drawRoundRect(rf, dp(1.5f), dp(1.5f), fillPaint);
    }
    }
    }
    }

    private void drawNeonGlow(Canvas c, float startX, float endX, float cy, float thumbX, int rA, int gA, int bA) {
        trackPaint.setColor(trackColor);
        trackPaint.setStrokeWidth(dp(previewMode ? 2.2f : 2.6f));
        c.drawLine(startX, cy, endX, cy, trackPaint);

        glowPaint.setColor(Color.argb(85, rA, gA, bA));
        glowPaint.setStrokeWidth(dp(previewMode ? 8.5f : 11f));
        c.drawLine(startX, cy, thumbX, cy, glowPaint);

        activePaint.setColor(accentColor);
        activePaint.setStrokeWidth(dp(previewMode ? 2.6f : 3.2f));
        c.drawLine(startX, cy, thumbX, cy, activePaint);

        coreBrightPaint.setStrokeWidth(dp(1.0f));
        c.drawLine(startX, cy, thumbX, cy, coreBrightPaint);
    }

/**
     * 100% EDGELESS Multi-Color Glowing Retro RGB Party Soundwave.
 */
    private void drawRetroRgbWave(Canvas c, float startX, float endX, float cy, float h, float thumbX) {
        // Colorful Full-Glow Studio Heartbeat (ECG) SeekBar
        trackPaint.setColor(trackColor);
        trackPaint.setStrokeWidth(dp(previewMode ? 1.8f : 2.2f));
        c.drawLine(thumbX, cy, endX, cy, trackPaint);

        float period = dp(previewMode ? 76f : 102f);
        float maxUp = Math.min(h * 0.44f, dp(previewMode ? 16.5f : 22.0f));
        float beatBoost = previewMode
                ? (0.88f + 0.16f * (float) Math.sin(phase * 2.2))
                : (playing ? (0.60f + 0.65f * liveBeat) : 0.44f);

        wavePath.reset();
        float x = startX;
        boolean first = true;
        float step = Math.max(1.2f, dp(1.2f));
        while (x <= thumbX) {
            float u = ((x - startX) % period) / period;
            float ecg = 0f;
            if (u >= 0.14f && u < 0.21f) {
                ecg = -0.18f * (float) Math.sin(((u - 0.14f) / 0.07f) * Math.PI);
            } else if (u >= 0.24f && u < 0.275f) {
                ecg = 0.25f * (float) Math.sin(((u - 0.24f) / 0.035f) * Math.PI);
            } else if (u >= 0.275f && u < 0.34f) {
                ecg = -1.0f * (float) Math.sin(((u - 0.275f) / 0.065f) * Math.PI);
            } else if (u >= 0.34f && u < 0.39f) {
                ecg = 0.58f * (float) Math.sin(((u - 0.34f) / 0.05f) * Math.PI);
            } else if (u >= 0.43f && u < 0.54f) {
                ecg = -0.35f * (float) Math.sin(((u - 0.43f) / 0.11f) * Math.PI);
    }
            float edge = Math.min(1f, (thumbX - x) / dp(10f));
            float y = cy + ecg * maxUp * beatBoost * Math.max(0f, edge);
            if (first) { wavePath.moveTo(x, y); first = false; }
            else wavePath.lineTo(x, y);
            x += step;
    }
        if (first) { wavePath.moveTo(startX, cy); wavePath.lineTo(thumbX, cy); }
        else wavePath.lineTo(thumbX, cy);

        int[] glowColors = {0x99FF007F, 0x99A855F7, 0x9900F0FF, 0x9939FF14, 0x99FFE600, 0x99FF007F};
        int[] coreColors = {0xFFFF007F, 0xFFA855F7, 0xFF00F0FF, 0xFF39FF14, 0xFFFFE600, 0xFFFF007F};
        float spanEnd = Math.max(startX + dp(40f), endX);
        LinearGradient glowGrad = new LinearGradient(startX, cy, spanEnd, cy, glowColors, null, Shader.TileMode.CLAMP);
        LinearGradient coreGrad = new LinearGradient(startX, cy, spanEnd, cy, coreColors, null, Shader.TileMode.CLAMP);

        // Wide multi-color neon outer bloom
        glowPaint.setShader(glowGrad);
        glowPaint.setStrokeWidth(dp(previewMode ? 7.0f : 9.8f));
        c.drawPath(wavePath, glowPaint);
        glowPaint.setShader(null);

        // Crisp glowing multi-color ECG line
        activePaint.setShader(coreGrad);
        activePaint.setStrokeWidth(dp(previewMode ? 2.4f : 3.1f));
        c.drawPath(wavePath, activePaint);
        activePaint.setShader(null);

        // Bright white electric inner filament
        coreBrightPaint.setStrokeWidth(dp(previewMode ? 0.9f : 1.15f));
        c.drawPath(wavePath, coreBrightPaint);

        // Crisp, solid, small edge bubble at playhead tip (no faded halo)
        float dotR = dragging ? dp(5.2f) : dp(previewMode ? 3.2f : 4.2f);
        thumbPaint.setColor(0xFF00F0FF);
        c.drawCircle(thumbX, cy, dotR, thumbPaint);
        thumbPaint.setColor(Color.WHITE);
        c.drawCircle(thumbX, cy, dotR * 0.45f, thumbPaint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (previewMode) return false;
        boolean edgeless = (style == MusicPlayerStylePrefs.SEEKBAR_SONG_WAVES
                || style == MusicPlayerStylePrefs.SEEKBAR_CAPSULE_EQ
                || style == MusicPlayerStylePrefs.SEEKBAR_RETRO_RGB);
        float padX = edgeless ? dp(2f) : dp(10f);
        float usableW = Math.max(1f, getWidth() - padX * 2f);
        float frac = (ev.getX() - padX) / usableW;
        int p = Math.round(Math.max(0f, Math.min(1f, frac)) * 1000f);

        int a = ev.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) {
            dragging = true;
            lastHapticBucket = p / 50;
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            progress = p;
            if (listener != null) listener.onSeeking(p);
        invalidate();
            return true;
        } else if (a == MotionEvent.ACTION_MOVE) {
            int bucket = p / 50;
            if (bucket != lastHapticBucket) {
                lastHapticBucket = bucket;
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
    }
            progress = p;
            if (listener != null) listener.onSeeking(p);
        invalidate();
            return true;
        } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
            dragging = false;
            lastHapticBucket = -1;
            progress = p;
            if (listener != null) listener.onSeekFinished(p);
        invalidate();
            return true;
    }
        return super.onTouchEvent(ev);
    }
    }
