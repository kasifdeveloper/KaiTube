package com.kaitube;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.view.animation.PathInterpolator;

/**
 * Pure Java 8 Canvas/View animations inspired by Flow's motion language:
 * - PlayingWaveformView: 3-bar live audio equalizer waveform for mini music bar & active rows.
 * - SeekBurstOverlayView: Flow-style translucent seek arc + 3 cascading chevrons + spring-popped label.
 */
public final class FlowMotionViews {

    private FlowMotionViews() {}

    /**
     * 3-bar animated waveform (Flow PlayingWaveform.kt equivalent).
     * Automatically starts/stops its animator on attach/detach and play/pause.
     */
    public static final class PlayingWaveformView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF barRect = new RectF();
        private ValueAnimator animator;
        private float phase = 0f;
        private boolean playing = false;

        public PlayingWaveformView(Context ctx, int color) {
            super(ctx);
            paint.setColor(color);
            paint.setStyle(Paint.Style.FILL);
        }

        public void setBarColor(int color) {
            paint.setColor(color);
            invalidate();
        }

        public void setPlaying(boolean isPlaying) {
            if (this.playing == isPlaying) return;
            this.playing = isPlaying;
            if (isPlaying && isAttachedToWindow()) {
                startAnim();
            } else {
                stopAnim();
                invalidate();
            }
        }

        private void startAnim() {
            if (animator != null && animator.isRunning()) return;
            animator = ValueAnimator.ofFloat(0f, (float) (Math.PI * 2.0));
            animator.setDuration(900L);
            animator.setRepeatCount(ValueAnimator.INFINITE);
            animator.setInterpolator(new LinearInterpolator());
            animator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator anim) {
                    phase = ((Float) anim.getAnimatedValue()).floatValue();
                    invalidate();
                }
            });
            animator.start();
        }

        private void stopAnim() {
            if (animator != null) {
                animator.cancel();
                animator = null;
            }
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (playing) startAnim();
        }

        @Override
        protected void onDetachedFromWindow() {
            stopAnim();
            super.onDetachedFromWindow();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            float barW = w / 5.2f;
            float gap = (w - barW * 3f) / 2f;
            float rad = barW * 0.5f;

            float[] heights = new float[3];
            if (playing) {
                heights[0] = 0.30f + 0.65f * (0.5f + 0.5f * (float) Math.sin(phase));
                heights[1] = 0.30f + 0.68f * (0.5f + 0.5f * (float) Math.sin(phase * 1.35f + 1.9f));
                heights[2] = 0.30f + 0.62f * (0.5f + 0.5f * (float) Math.sin(phase * 1.15f + 3.8f));
            } else {
                heights[0] = 0.28f;
                heights[1] = 0.42f;
                heights[2] = 0.28f;
            }

            for (int i = 0; i < 3; i++) {
                float bh = Math.max(barW, h * heights[i]);
                float left = i * (barW + gap);
                float top = h - bh;
                barRect.set(left, top, left + barW, h);
                canvas.drawRoundRect(barRect, rad, rad, paint);
            }
        }
    }

    /**
     * Flow SeekAnimationOverlay.kt equivalent:
     * Translucent curved arc on left/right half of video stage + 3 cascading chevrons + "+10s" label.
     */
    public static final class SeekBurstOverlayView extends View {
        private static final PathInterpolator DECEL = new PathInterpolator(0.22f, 1.0f, 0.36f, 1.0f);

        private final Paint arcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint chevronPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path chevronPath = new Path();
        private final RectF arcBounds = new RectF();

        private ValueAnimator burstAnim;
        private boolean isRight = true;
        private String label = "+10s";
        private float progress = 0f;

        public SeekBurstOverlayView(Context ctx) {
            super(ctx);
            setVisibility(GONE);
            arcPaint.setStyle(Paint.Style.FILL);
            arcPaint.setColor(0x38FFFFFF);

            chevronPaint.setStyle(Paint.Style.STROKE);
            chevronPaint.setStrokeCap(Paint.Cap.ROUND);
            chevronPaint.setStrokeJoin(Paint.Join.ROUND);
            chevronPaint.setStrokeWidth(UiKit.dp(ctx, 2.6f));
            chevronPaint.setColor(0xFFFFFFFF);

            textPaint.setColor(0xFFFFFFFF);
            textPaint.setTextSize(UiKit.dp(ctx, 15));
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setTypeface(UiKit.fontSemiBold(ctx));
        }

        public void trigger(boolean right, int totalSec) {
            this.isRight = right;
            this.label = right ? ("+" + totalSec + "s") : ("-" + totalSec + "s");
            setVisibility(VISIBLE);
            if (burstAnim != null) burstAnim.cancel();
            burstAnim = ValueAnimator.ofFloat(0f, 1f);
            burstAnim.setDuration(680L);
            burstAnim.setInterpolator(DECEL);
            burstAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator anim) {
                    progress = ((Float) anim.getAnimatedValue()).floatValue();
                    invalidate();
                    if (progress >= 0.995f) {
                        setVisibility(GONE);
                    }
                }
            });
            burstAnim.start();
        }

        @Override
        protected void onDetachedFromWindow() {
            if (burstAnim != null) {
                burstAnim.cancel();
                burstAnim = null;
            }
            super.onDetachedFromWindow();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            float fadeAlpha;
            if (progress < 0.18f) {
                fadeAlpha = progress / 0.18f;
            } else if (progress > 0.72f) {
                fadeAlpha = Math.max(0f, (1f - progress) / 0.28f);
            } else {
                fadeAlpha = 1f;
            }

            // Curved half-oval ripple backdrop on active side
            float rx = w * 0.44f * (0.88f + 0.12f * progress);
            float ry = h * 0.68f;
            float cxArc = isRight ? w : 0f;
            float cy = h * 0.5f;
            arcBounds.set(cxArc - rx, cy - ry, cxArc + rx, cy + ry);
            arcPaint.setAlpha((int) (54 * fadeAlpha));
            canvas.drawOval(arcBounds, arcPaint);

            // Center for chevrons + label
            float centerX = isRight ? w * 0.76f : w * 0.24f;
            float chevSize = UiKit.dp(getContext(), 9);
            float chevStep = UiKit.dp(getContext(), 11);
            float chevY = cy - UiKit.dp(getContext(), 10);
            float dir = isRight ? 1f : -1f;

            for (int i = 0; i < 3; i++) {
                float localP = (progress * 1.45f) - (i * 0.18f);
                float wave = (localP > 0f && localP < 1f)
                        ? (float) Math.sin(localP * Math.PI)
                        : 0.25f;
                chevronPaint.setAlpha((int) (255 * Math.min(1f, Math.max(0.2f, wave)) * fadeAlpha));

                float offset = (i - 1) * chevStep * dir;
                float x = centerX + offset;
                chevronPath.reset();
                chevronPath.moveTo(x - chevSize * 0.45f * dir, chevY - chevSize * 0.65f);
                chevronPath.lineTo(x + chevSize * 0.45f * dir, chevY);
                chevronPath.lineTo(x - chevSize * 0.45f * dir, chevY + chevSize * 0.65f);
                canvas.drawPath(chevronPath, chevronPaint);
            }

            textPaint.setAlpha((int) (255 * fadeAlpha));
            canvas.drawText(label, centerX, cy + UiKit.dp(getContext(), 20), textPaint);
        }
    }
}
