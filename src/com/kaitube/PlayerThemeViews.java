package com.kaitube;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.RadialGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.view.MotionEvent;
import android.view.View;

/**
 * Custom pure-Canvas interactive & animated views for KaiTube's Adaptive Player Themes.
 * Every view dynamically inherits its active color from ThemeManager.accent(ctx).
 */
public final class PlayerThemeViews {

    private PlayerThemeViews() {}

/**
     * Theme 5 (Arc Dial): Interactive semicircular progress dial wrapping above Play/Pause.
 */
    public static final class ArcDialSeekView extends View {
        public interface OnSeekListener {
            void onSeeking(int progress);
            void onSeekFinished(int progress);
        }

        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint activePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint knobPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint knobRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF arcRect = new RectF();
        private int progress = 0;
        private int accentColor = 0xFFFF3D57;
        private int trackColor = 0x33FFFFFF;
        private OnSeekListener listener;

        public ArcDialSeekView(Context ctx) {
            super(ctx);
            float sw = UiKit.dp(ctx, 6);
            trackPaint.setStyle(Paint.Style.STROKE);
            trackPaint.setStrokeWidth(sw);
            trackPaint.setStrokeCap(Paint.Cap.ROUND);

            activePaint.setStyle(Paint.Style.STROKE);
            activePaint.setStrokeWidth(sw);
            activePaint.setStrokeCap(Paint.Cap.ROUND);

            knobPaint.setStyle(Paint.Style.FILL);
            knobRingPaint.setStyle(Paint.Style.STROKE);
            knobRingPaint.setStrokeWidth(UiKit.dp(ctx, 2.5f));
            knobRingPaint.setColor(Color.WHITE);
        }

        public void setColors(int accent, int track) {
            this.accentColor = accent;
            this.trackColor = track;
            trackPaint.setColor(trackColor);
            activePaint.setColor(accentColor);
            knobPaint.setColor(accentColor);
            invalidate();
        }

        public void setProgress(int p) {
            this.progress = Math.max(0, Math.min(1000, p));
            invalidate();
        }

        public void setOnSeekListener(OnSeekListener l) {
            this.listener = l;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            if (w <= 0 || h <= 0) return;

            float pad = UiKit.dp(getContext(), 18);
            float radius = Math.min((w - pad * 2f) * 0.5f, h - pad);
            float cx = w * 0.5f;
            float cy = h - UiKit.dp(getContext(), 10);
            arcRect.set(cx - radius, cy - radius, cx + radius, cy + radius);

            canvas.drawArc(arcRect, 180f, 180f, false, trackPaint);

            float sweep = 180f * (progress / 1000f);
            canvas.drawArc(arcRect, 180f, sweep, false, activePaint);

            double rad = Math.toRadians(180.0 + sweep);
            float kx = cx + (float) (Math.cos(rad) * radius);
            float ky = cy + (float) (Math.sin(rad) * radius);
            float kr = UiKit.dp(getContext(), 7.5f);
            canvas.drawCircle(kx, ky, kr, knobPaint);
            canvas.drawCircle(kx, ky, kr, knobRingPaint);
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            float w = getWidth();
            float h = getHeight();
            float cx = w * 0.5f;
            float cy = h - UiKit.dp(getContext(), 10);
            float dx = ev.getX() - cx;
            float dy = ev.getY() - cy;
            double angle = Math.toDegrees(Math.atan2(dy, dx));
            if (angle > 0) angle = (dx < 0) ? -180.0 : 0.0;
            float frac = (float) ((angle + 180.0) / 180.0);
            int p = Math.round(Math.max(0f, Math.min(1f, frac)) * 1000f);

            int a = ev.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_MOVE) {
                progress = p;
                if (listener != null) listener.onSeeking(p);
            invalidate();
                return true;
            } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                progress = p;
                if (listener != null) listener.onSeekFinished(p);
            invalidate();
                return true;
        }
            return super.onTouchEvent(ev);
        }
        }

/**
     * Theme 3 (Spectrum Bars): Real-time audio-reactive bottom spectrum wave colored with App Theme accent.
 */
    public static final class SpectrumWaveView extends View {
        private static final int BAR_COUNT = AudioReactiveEngine.BAND_COUNT;
        private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rf = new RectF();
        private final float[] heights = new float[BAR_COUNT];
        private int accentColor = 0xFFFF3D57;
        private boolean playing = false;
        private boolean studioColorMode = false;
        private boolean hasExternalBands = false;
        private float tick = 0f;

        public SpectrumWaveView(Context ctx) {
            super(ctx);
            barPaint.setStyle(Paint.Style.FILL);
            for (int i = 0; i < BAR_COUNT; i++) heights[i] = 0.14f;
        }

        public void setAccentColor(int color) {
            this.accentColor = color;
            invalidate();
        }

        public void setStudioColorMode(boolean enabled) {
            if (this.studioColorMode != enabled) {
                this.studioColorMode = enabled;
            invalidate();
        }
        }

        public void setPlaying(boolean isPlaying) {
            if (this.playing != isPlaying) {
                this.playing = isPlaying;
            invalidate();
        }
        }

/**
         * Feeds live FFT band magnitudes from AudioReactiveEngine directly into the spectrum bars.
 */
        public void updateAudioBands(float[] bands, boolean isPlaying) {
                this.playing = isPlaying;
            if (bands != null && bands.length > 0) {
                this.hasExternalBands = true;
                int n = Math.min(BAR_COUNT, bands.length);
                for (int i = 0; i < n; i++) {
                    // Mirror slightly for symmetric visual balance while preserving real frequency dynamics
                    float v = Math.max(0.10f, Math.min(0.98f, bands[i]));
                    heights[i] += (v - heights[i]) * 0.45f;
        }
        }
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            if (w <= 0 || h <= 0) return;

            if (studioColorMode) {
                int[] studioColors = {0xEEFF007F, 0xEEA855F7, 0xEE00F0FF, 0xEE39FF14, 0xEEFFE600, 0xEEFF007F};
                barPaint.setShader(new LinearGradient(0, 0, w, 0, studioColors, null, Shader.TileMode.CLAMP));
            } else {
                int topC = Color.argb(195, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor));
                int botC = Color.argb(245, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor));
                barPaint.setShader(new LinearGradient(0, 0, 0, h, topC, botC, Shader.TileMode.CLAMP));
        }

            float slotW = w / BAR_COUNT;
            float barW = slotW * 0.56f;
            float r = barW * 0.5f;

            for (int i = 0; i < BAR_COUNT; i++) {
                if (!hasExternalBands) {
                    float target = playing
                            ? Math.max(0.16f, Math.min(0.92f,
                            0.46f + 0.25f * (float) Math.sin(tick * 1.6 + i * 0.45)
                                    + 0.16f * (float) Math.cos(tick * 2.3 - i * 0.72)))
                            : 0.14f;
                    heights[i] += (target - heights[i]) * 0.24f;
        }
                float bh = Math.max(barW, h * heights[i]);
                float left = i * slotW + (slotW - barW) * 0.5f;
                rf.set(left, h - bh, left + barW, h + r);
                canvas.drawRoundRect(rf, r, r, barPaint);
        }

            if (playing && !hasExternalBands) {
                tick += 0.085f;
                postInvalidateOnAnimation();
        }
        }
        }

/**
     * Theme 9 (Vinyl Disc): Premium centered spinning grooved vinyl record with the song's
     * circular album artwork clipped cleanly inside the disc + glossy sheen & chrome spindle hole.
 */
    public static final class VinylDiscView extends View {
        private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint discPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint groovePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint outerRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint artPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint labelRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint holePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint spindleRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Matrix shaderMatrix = new Matrix();

        private int accentColor = 0xFFFF3D57;
        private Bitmap artBitmap;
        private BitmapShader artShader;

        public VinylDiscView(Context ctx) {
            super(ctx);
            shadowPaint.setStyle(Paint.Style.FILL);
            shadowPaint.setColor(0x55000000);

            discPaint.setStyle(Paint.Style.FILL);
            discPaint.setColor(0xFF0E1016);

            sheenPaint.setStyle(Paint.Style.FILL);

            groovePaint.setStyle(Paint.Style.STROKE);
            groovePaint.setStrokeWidth(UiKit.dp(ctx, 0.9f));
            groovePaint.setColor(0x26FFFFFF);

            outerRimPaint.setStyle(Paint.Style.STROKE);
            outerRimPaint.setStrokeWidth(UiKit.dp(ctx, 1.5f));
            outerRimPaint.setColor(0x33FFFFFF);

            labelRingPaint.setStyle(Paint.Style.STROKE);
            labelRingPaint.setStrokeWidth(UiKit.dp(ctx, 2.5f));

            holePaint.setStyle(Paint.Style.FILL);
            holePaint.setColor(0xFF0A0B0E);

            spindleRimPaint.setStyle(Paint.Style.STROKE);
            spindleRimPaint.setStrokeWidth(UiKit.dp(ctx, 1.8f));
            spindleRimPaint.setColor(0x99E5E7EB);
        }

        public void setAccentColor(int color) {
            this.accentColor = color;
            labelRingPaint.setColor(color);
            invalidate();
        }

        public void setArtBitmap(Bitmap bmp) {
            this.artBitmap = bmp;
            if (bmp != null && !bmp.isRecycled()) {
                this.artShader = new BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                artPaint.setShader(artShader);
            } else {
                this.artShader = null;
                artPaint.setShader(null);
        }
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float cx = getWidth() * 0.5f;
            float cy = getHeight() * 0.5f;
            float r = Math.min(cx, cy) - UiKit.dp(getContext(), 4);
            if (r <= 8f) return;

            // 1. Soft outer drop halo & obsidian vinyl body
            canvas.drawCircle(cx, cy + UiKit.dp(getContext(), 2), r, shadowPaint);
            canvas.drawCircle(cx, cy, r, discPaint);

            // 2. Realistic vinyl specular light reflection
            sheenPaint.setShader(new SweepGradient(cx, cy,
                    new int[]{0x00FFFFFF, 0x22FFFFFF, 0x00FFFFFF, 0x1AFFFFFF, 0x00FFFFFF},
                    new float[]{0f, 0.14f, 0.36f, 0.64f, 1f}));
            canvas.drawCircle(cx, cy, r * 0.98f, sheenPaint);

            // 3. Concentric fine vinyl grooves
            float artRadius = r * 0.56f;
            float step = Math.max(UiKit.dp(getContext(), 3.6f), 4f);
            for (float gr = artRadius + UiKit.dp(getContext(), 6); gr < r * 0.95f; gr += step) {
                canvas.drawCircle(cx, cy, gr, groovePaint);
        }
            canvas.drawCircle(cx, cy, r * 0.98f, outerRimPaint);

            // 4. Circular Album Artwork right inside the vinyl center
            if (artShader != null && artBitmap != null && !artBitmap.isRecycled()) {
                float bw = artBitmap.getWidth();
                float bh = artBitmap.getHeight();
                float diam = artRadius * 2f;
                float scale = Math.max(diam / bw, diam / bh);
                shaderMatrix.reset();
                shaderMatrix.setScale(scale, scale);
                shaderMatrix.postTranslate(cx - (bw * scale) * 0.5f, cy - (bh * scale) * 0.5f);
                artShader.setLocalMatrix(shaderMatrix);
                canvas.drawCircle(cx, cy, artRadius, artPaint);
            } else {
                Paint fallback = new Paint(Paint.ANTI_ALIAS_FLAG);
                fallback.setColor(accentColor);
                canvas.drawCircle(cx, cy, artRadius, fallback);
        }

            // 5. Accent rim framing the circular artwork + center spindle hole
            labelRingPaint.setColor(Color.argb(200, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)));
            canvas.drawCircle(cx, cy, artRadius, labelRingPaint);

            float holeR = r * 0.085f;
            canvas.drawCircle(cx, cy, holeR, holePaint);
            canvas.drawCircle(cx, cy, holeR + UiKit.dp(getContext(), 1), spindleRimPaint);
        }
        }

/**
     * Theme 11 (Retro Party): Animated rotating multi-color RGB neon border framing the artwork,
     * with real-time bass/beat reactive glow intensity.
 */
    public static final class RetroRgbFrameView extends View {
        private static final int[] RGB_COLORS = {
                0xFFFF007F, 0xFFA855F7, 0xFF00F0FF, 0xFF39FF14, 0xFFFFE600, 0xFFFF007F
        };
        private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rf = new RectF();
        private final Matrix rotMatrix = new Matrix();
        private SweepGradient sweep;
        private float angle = 0f;
        private float beatEnergy = 0f;
        private boolean playing = false;

        public RetroRgbFrameView(Context ctx) {
            super(ctx);
            glowPaint.setStyle(Paint.Style.STROKE);
            glowPaint.setStrokeWidth(UiKit.dp(ctx, 10));
            borderPaint.setStyle(Paint.Style.STROKE);
            borderPaint.setStrokeWidth(UiKit.dp(ctx, 3.2f));
        }

        public void setPlaying(boolean isPlaying) {
            if (this.playing != isPlaying) {
                this.playing = isPlaying;
            invalidate();
        }
        }

        public void setBeatEnergy(float beat) {
            this.beatEnergy = Math.max(0f, Math.min(1f, beat));
            invalidate();
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w > 0 && h > 0) {
                sweep = new SweepGradient(w * 0.5f, h * 0.5f, RGB_COLORS, null);
                glowPaint.setShader(sweep);
                borderPaint.setShader(sweep);
        }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            if (w <= 0 || h <= 0 || sweep == null) return;

            rotMatrix.setRotate(angle, w * 0.5f, h * 0.5f);
            sweep.setLocalMatrix(rotMatrix);

            float pad = UiKit.dp(getContext(), 6);
            float rad = UiKit.dp(getContext(), 22);
            rf.set(pad, pad, w - pad, h - pad);

            glowPaint.setAlpha(Math.min(220, Math.round(95 + beatEnergy * 120)));
            glowPaint.setStrokeWidth(UiKit.dp(getContext(), 8f + beatEnergy * 6f));
            canvas.drawRoundRect(rf, rad, rad, glowPaint);

            borderPaint.setAlpha(255);
            canvas.drawRoundRect(rf, rad, rad, borderPaint);

            if (playing) {
                angle = (angle + 1.8f + beatEnergy * 2.5f) % 360f;
                postInvalidateOnAnimation();
        }
        }
        }

/**
     * Full-screen music-reactive Studio Lighting gradient backdrop.
     * Animated multi-spot studio beams shift, orbit, and pulse dynamically with live ExoPlayer PCM bass, mid, treble & beat energy.
 */
    public static final class StudioLightingBackdropView extends View {
        private final Paint spotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint beamPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float bass = 0.2f;
        private float mid = 0.2f;
        private float treble = 0.2f;
        private float beat = 0f;
        private float phase = 0f;
        private boolean playing = false;

        /** Pauses/resumes the backdrop animation without new audio data. */
        public void setPlaying(boolean isPlaying) {
                this.playing = isPlaying;
            invalidate();
        }

        public StudioLightingBackdropView(Context ctx) {
            super(ctx);
        }

        public void updateAudio(float[] bands, float beatEnergy, boolean isPlaying) {
                this.playing = isPlaying;
            this.beat += (Math.max(0f, Math.min(1f, beatEnergy)) - this.beat) * 0.42f;
            if (bands != null && bands.length >= 16) {
                float bSum = 0f, mSum = 0f, tSum = 0f;
                for (int i = 0; i < 5; i++) bSum += bands[i];
                for (int i = 5; i < 14; i++) mSum += bands[i];
                for (int i = 14; i < bands.length; i++) tSum += bands[i];
                float bAvg = bSum / 5f;
                float mAvg = mSum / 9f;
                float tAvg = tSum / Math.max(1, bands.length - 14);
                this.bass += (bAvg - this.bass) * 0.36f;
                this.mid += (mAvg - this.mid) * 0.32f;
                this.treble += (tAvg - this.treble) * 0.32f;
        }
            if (isPlaying) {
                phase += 0.028f + this.beat * 0.055f;
                if (phase > 628.3f) phase -= 628.3f;
        }
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            if (w <= 0 || h <= 0) return;

            canvas.drawColor(0xFF070511);

            float effBass = playing ? Math.min(1f, bass * 1.15f + beat * 0.45f) : 0.22f;
            float effMid = playing ? Math.min(1f, mid * 1.1f + beat * 0.25f) : 0.18f;
            float effTreble = playing ? Math.min(1f, treble * 1.2f) : 0.16f;

            // Spotlight 1 (Top-Left Magenta/Pink Studio Wash - driven by Bass & Beat)
            float x1 = w * (0.20f + 0.14f * (float) Math.sin(phase * 0.7f));
            float y1 = h * (0.16f + 0.08f * (float) Math.cos(phase * 0.5f));
            float r1 = Math.max(w, h) * (0.48f + effBass * 0.24f);
            int a1 = Math.min(220, Math.round(92 + effBass * 118));
            spotPaint.setShader(new RadialGradient(x1, y1, r1,
                    new int[]{Color.argb(a1, 255, 0, 128), Color.argb(a1 / 3, 168, 85, 247), 0x00000000},
                    new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(x1, y1, r1, spotPaint);

            // Spotlight 2 (Top-Right Electric Cyan Studio Wash - driven by Mid/Vocals)
            float x2 = w * (0.82f + 0.13f * (float) Math.cos(phase * 0.65f));
            float y2 = h * (0.24f + 0.10f * (float) Math.sin(phase * 0.8f));
            float r2 = Math.max(w, h) * (0.46f + effMid * 0.22f);
            int a2 = Math.min(210, Math.round(82 + effMid * 115));
            spotPaint.setShader(new RadialGradient(x2, y2, r2,
                    new int[]{Color.argb(a2, 0, 236, 255), Color.argb(a2 / 3, 59, 130, 246), 0x00000000},
                    new float[]{0f, 0.50f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(x2, y2, r2, spotPaint);

            // Spotlight 3 (Lower-Center Warm Amber/Violet Stage Uplight - driven by Treble & Beat)
            float x3 = w * (0.50f + 0.18f * (float) Math.sin(phase * 0.9f + 1.4f));
            float y3 = h * (0.76f + 0.06f * (float) Math.cos(phase * 0.6f));
            float r3 = Math.max(w, h) * (0.42f + (effTreble + beat * 0.35f) * 0.20f);
            int a3 = Math.min(195, Math.round(70 + (effTreble * 0.6f + beat * 0.5f) * 110));
            spotPaint.setShader(new RadialGradient(x3, y3, r3,
                    new int[]{Color.argb(a3, 180, 60, 255), Color.argb(a3 / 3, 255, 190, 20), 0x00000000},
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(x3, y3, r3, spotPaint);

            if (playing && beat > 0.35f) {
                int flashA = Math.min(48, Math.round((beat - 0.35f) * 70f));
                beamPaint.setShader(new LinearGradient(0, 0, w, h,
                        Color.argb(flashA, 255, 40, 160), Color.argb(flashA, 0, 240, 255), Shader.TileMode.CLAMP));
                canvas.drawRect(0, 0, w, h, beamPaint);
        }
            spotPaint.setShader(null);
            beamPaint.setShader(null);
        }
        }

    // ==================== PREMIUM DOWNLOAD PROGRESS RING VIEW ====================
/**
     * Premium circular progress ring & completed badge for MusicPlayerActivity's 1-tap offline download button.
     * Supports dynamic accent color matching (song cover art or App Theme).
 */
    public static class DownloadProgressRingView extends View {
        public static final int STATE_IDLE = 0;
        public static final int STATE_DOWNLOADING = 1;
        public static final int STATE_DONE = 2;

        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint arcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF arcBounds = new RectF();
        private int state = STATE_IDLE;
        private int progress = 0;
        private int accentColor = 0xFFFF2D55;
        private boolean lightCanvas = false;

        public DownloadProgressRingView(Context ctx) {
            super(ctx);
            trackPaint.setStyle(Paint.Style.STROKE);
            trackPaint.setStrokeWidth(dp(2.4f));
            arcPaint.setStyle(Paint.Style.STROKE);
            arcPaint.setStrokeCap(Paint.Cap.ROUND);
            arcPaint.setStrokeWidth(dp(2.6f));
            fillPaint.setStyle(Paint.Style.FILL);
        }

        public void setDownloadState(int state, int progressPct, int accent, boolean light) {
            this.state = state;
            this.progress = Math.max(0, Math.min(100, progressPct));
            this.accentColor = accent;
            this.lightCanvas = light;
            invalidate();
        }

        private float dp(float v) {
            return v * getResources().getDisplayMetrics().density;
        }

        @Override
        protected void onDraw(Canvas c) {
            super.onDraw(c);
            if (state == STATE_IDLE) return;
            float w = getWidth();
            float h = getHeight();
            if (w <= 0f || h <= 0f) return;
            float cx = w * 0.5f;
            float cy = h * 0.5f;
            int rC = Color.red(accentColor);
            int gC = Color.green(accentColor);
            int bC = Color.blue(accentColor);

            if (state == STATE_DOWNLOADING) {
                float r = Math.min(dp(13.5f), Math.min(w, h) * 0.5f - dp(5f));
                if (r <= 2f) return;
                fillPaint.setColor(Color.argb(lightCanvas ? 20 : 28, rC, gC, bC));
                c.drawCircle(cx, cy, r, fillPaint);

                trackPaint.setColor(lightCanvas ? 0x24000000 : 0x30FFFFFF);
                c.drawCircle(cx, cy, r, trackPaint);

                arcBounds.set(cx - r, cy - r, cx + r, cy + r);
                arcPaint.setColor(accentColor);
                float sweep = Math.max(18f, (progress / 100f) * 360f);
                c.drawArc(arcBounds, -90f, sweep, false, arcPaint);
            } else if (state == STATE_DONE) {
                // Minimal, compact 21dp solid premium badge matching the Heart icon's exact optical size
                float r = Math.min(dp(10.5f), Math.min(w, h) * 0.5f - dp(6f));
                if (r <= 2f) return;
                fillPaint.setColor(accentColor);
                c.drawCircle(cx, cy, r, fillPaint);
        }
        }
        }
        }
