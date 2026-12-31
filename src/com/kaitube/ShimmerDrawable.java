package com.kaitube;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.animation.LinearInterpolator;

/**
 * Pure-Java port of KaiTube's SkeletonLoader diagonal sweeping LinearGradient shimmer:
 *  - Smooth 1200ms linear diagonal sheen sweeping from -2*width to +2*width
 *  - Subtle translucent highlight (0.05 -> 0.16 -> 0.05 alpha) over dark surface
 *  - Rounded corner support & clean start/stop lifecycle (zero CPU leak after image loads)
 */
public final class ShimmerDrawable extends Drawable {

    private final Paint basePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shimmerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix shaderMatrix = new Matrix();
    private final RectF boundsF = new RectF();
    private final float cornerRadiusPx;
    private final int[] shimmerColors;

    private LinearGradient gradient;
    private ValueAnimator animator;
    private float progress = 0f;

    public ShimmerDrawable(int baseColor, float cornerRadiusPx, boolean isLightTheme) {
        this.cornerRadiusPx = cornerRadiusPx;
        this.basePaint.setColor(baseColor);
        if (isLightTheme) {
            this.shimmerColors = new int[]{0x0A000000, 0x1F000000, 0x0A000000};
        } else {
            this.shimmerColors = new int[]{0x0DFFFFFF, 0x28FFFFFF, 0x0DFFFFFF};
        }
        start();
        }

    public void start() {
        if (animator != null && animator.isRunning()) return;
        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(1200L);
        animator.setRepeatCount(ValueAnimator.INFINITE);
        animator.setRepeatMode(ValueAnimator.RESTART);
        animator.setInterpolator(new LinearInterpolator());
        animator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                progress = (Float) animation.getAnimatedValue();
                invalidateSelf();
        }
        });
        animator.start();
        }

    public void stop() {
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
        }

            @Override
    protected void onBoundsChange(Rect bounds) {
        super.onBoundsChange(bounds);
        boundsF.set(bounds);
        float w = Math.max(1f, bounds.width());
        float h = Math.max(1f, bounds.height());
        gradient = new LinearGradient(
                0f, 0f, w, h,
                shimmerColors,
                new float[]{0f, 0.5f, 1f},
                Shader.TileMode.CLAMP);
        shimmerPaint.setShader(gradient);
        }

            @Override
    public void draw(Canvas canvas) {
        if (boundsF.width() <= 0 || boundsF.height() <= 0) return;
        if (cornerRadiusPx > 0f) {
            canvas.drawRoundRect(boundsF, cornerRadiusPx, cornerRadiusPx, basePaint);
        } else {
            canvas.drawRect(boundsF, basePaint);
        }
        if (gradient != null) {
            float w = boundsF.width();
            float offsetX = (progress * 4f * w) - (2f * w);
            shaderMatrix.setTranslate(offsetX, 0f);
            gradient.setLocalMatrix(shaderMatrix);
        if (cornerRadiusPx > 0f) {
                canvas.drawRoundRect(boundsF, cornerRadiusPx, cornerRadiusPx, shimmerPaint);
        } else {
                canvas.drawRect(boundsF, shimmerPaint);
        }
        }
        }

            @Override
    public void setAlpha(int alpha) {
        basePaint.setAlpha(alpha);
        shimmerPaint.setAlpha(alpha);
        }

            @Override
    public void setColorFilter(ColorFilter colorFilter) {
        shimmerPaint.setColorFilter(colorFilter);
        }

            @Override
    @SuppressWarnings("deprecation")
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
        }
        }
