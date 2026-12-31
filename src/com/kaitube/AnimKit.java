package com.kaitube;

import android.app.Activity;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.PathInterpolator;

/**
 * Flagship-grade 120Hz motion & navigation animation engine for KaiTube v5.0:
 *  - Precision cubic-bezier curves (0.22, 1.0, 0.36, 1.0) matching Pixel/iOS flagship fluidity
 *  - Crisp tab cross-fade + scale + upward glide (200ms)
 *  - Bottom nav micro-spring pop (0.34, 1.56, 0.64, 1.0)
 *  - Silky glass BottomSheet slide-up / slide-down (240ms)
 *  - Tactile 0.965x press-bounce feedback for cards, pills, and buttons
 *  - Ultra-smooth Activity push/pop and Player scale+slide transitions
 */
public final class AnimKit {

    private static final PathInterpolator FLAGSHIP_DECEL = new PathInterpolator(0.22f, 1.0f, 0.36f, 1.0f);
    private static final PathInterpolator FLAGSHIP_EXIT = new PathInterpolator(0.4f, 0.0f, 1.0f, 1.0f);
    private static final PathInterpolator SPRING_POP = new PathInterpolator(0.34f, 1.56f, 0.64f, 1.0f);

    private AnimKit() {
    }

    public static void animateTabEnter(View view) {
        if (view == null) return;
        view.animate().cancel();
        view.setAlpha(0f);
        view.setTranslationY(UiKit.dp(view.getContext(), 8));
        view.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(150)
                .setInterpolator(FLAGSHIP_DECEL)
                .withLayer()
                .start();
    }

    public static void animateNavPop(View icon, View dot) {
        if (icon != null) {
            icon.animate().cancel();
            icon.setScaleX(0.82f);
            icon.setScaleY(0.82f);
            icon.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(240)
                    .setInterpolator(SPRING_POP)
                .start();
    }
        if (dot != null) {
            dot.animate().cancel();
            dot.setScaleX(0.15f);
            dot.setAlpha(0f);
            dot.animate()
                    .scaleX(1f)
                .alpha(1f)
                    .setDuration(210)
                .setInterpolator(FLAGSHIP_DECEL)
                .start();
    }
    }

    public static void animateCardEntrance(View card, int index) {
        if (card == null || index > 4) return;
        card.animate().cancel();
        card.setAlpha(0f);
        card.setTranslationY(UiKit.dp(card.getContext(), 10));
        card.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(index * 16L)
                .setDuration(170)
                .setInterpolator(FLAGSHIP_DECEL)
                .withLayer()
                .start();
    }

    public static void animateSheetOpen(View backdrop, final View sheet) {
        if (backdrop != null) {
            backdrop.setAlpha(0f);
            backdrop.animate()
                .alpha(1f)
                    .setDuration(160)
                .setInterpolator(FLAGSHIP_DECEL)
                .start();
    }
        if (sheet != null) {
            sheet.post(new Runnable() {
                @Override
                public void run() {
                    float h = sheet.getHeight() > 0 ? sheet.getHeight() : UiKit.dp(sheet.getContext(), 320);
                    sheet.setTranslationY(h);
                    sheet.setAlpha(0.95f);
                    sheet.animate()
                .translationY(0f)
                .alpha(1f)
                            .setDuration(200)
                .setInterpolator(FLAGSHIP_DECEL)
                .withLayer()
                .start();
    }
            });
    }
    }

    public static void animateSheetClose(View backdrop, View sheet, final Runnable onEnd) {
        if (backdrop != null) {
            backdrop.animate()
                    .alpha(0f)
                    .setDuration(140)
                    .setInterpolator(FLAGSHIP_EXIT)
                .start();
    }
        if (sheet != null) {
                    float h = sheet.getHeight() > 0 ? sheet.getHeight() : UiKit.dp(sheet.getContext(), 320);
                    sheet.animate()
                    .translationY(h)
                    .alpha(0.9f)
                .setDuration(150)
                    .setInterpolator(FLAGSHIP_EXIT)
                .withLayer()
                    .withEndAction(new Runnable() {
                @Override
                public void run() {
                            if (onEnd != null) onEnd.run();
    }
                    })
                .start();
        } else if (onEnd != null) {
            onEnd.run();
    }
    }

    public static void applyPressScale(final View view) {
        if (view == null) return;
        view.setOnTouchListener(new View.OnTouchListener() {
                @Override
            public boolean onTouch(View v, MotionEvent event) {
                int a = event.getActionMasked();
                if (a == MotionEvent.ACTION_DOWN) {
                    v.animate()
                            .scaleX(0.965f)
                            .scaleY(0.965f)
                            .setDuration(70)
                .setInterpolator(FLAGSHIP_DECEL)
                .start();
                } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                    v.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(160)
                    .setInterpolator(SPRING_POP)
                .start();
    }
                return false;
    }
            });
    }

    @SuppressWarnings("deprecation")
    public static void transitionPush(Activity act) {
        if (act != null) {
            act.overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left_subtle);
    }
    }

    @SuppressWarnings("deprecation")
    public static void transitionPop(Activity act) {
        if (act != null) {
            act.overridePendingTransition(R.anim.slide_in_left_subtle, R.anim.slide_out_right);
    }
    }

    @SuppressWarnings("deprecation")
    public static void transitionPlayerOpen(Activity act) {
        if (act != null) {
            act.overridePendingTransition(R.anim.slide_up_player, R.anim.fade_out_subtle);
    }
    }

    @SuppressWarnings("deprecation")
    public static void transitionPlayerClose(Activity act) {
        if (act != null) {
            act.overridePendingTransition(R.anim.fade_in_subtle, R.anim.slide_down_player);
    }
    }

    @SuppressWarnings("deprecation")
    public static void transitionMusicPlayerOpen(Activity act) {
        if (act != null) {
            act.overridePendingTransition(R.anim.music_sheet_open, R.anim.fade_out_subtle);
        }
    }

    @SuppressWarnings("deprecation")
    public static void transitionMusicPlayerClose(Activity act) {
        if (act != null) {
            act.overridePendingTransition(R.anim.fade_in_subtle, R.anim.music_sheet_close);
        }
    }

    /** Flow FlowNavigationChrome / UnifiedMusicPlayerSheet mini bar appear animation. */
    public static void animateMiniBarShow(View bar) {
        if (bar == null) return;
        bar.animate().cancel();
        float lift = UiKit.dp(bar.getContext(), 28);
        bar.setTranslationY(lift);
        bar.setScaleX(0.95f);
        bar.setScaleY(0.95f);
        bar.setAlpha(0f);
        bar.setVisibility(View.VISIBLE);
        bar.animate()
                .translationY(0f)
                .scaleX(1f)
                .scaleY(1f)
                .alpha(1f)
                .setDuration(260L)
                .setInterpolator(FLAGSHIP_DECEL)
                .withLayer()
                .start();
    }

    /** Flow MINI_BAR_FADE_DISTANCE (0.6x height) sink + scale-down + fade dismiss animation. */
    public static void animateMiniBarDismiss(final View bar, final Runnable onEnd) {
        if (bar == null) {
            if (onEnd != null) onEnd.run();
            return;
        }
        bar.animate().cancel();
        float sink = (bar.getHeight() > 0 ? bar.getHeight() : UiKit.dp(bar.getContext(), 58)) * 0.6f;
        bar.animate()
                .translationY(sink)
                .scaleX(0.94f)
                .scaleY(0.94f)
                .alpha(0f)
                .setDuration(210L)
                .setInterpolator(FLAGSHIP_EXIT)
                .withLayer()
                .withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        bar.setVisibility(View.GONE);
                        bar.setTranslationY(0f);
                        bar.setTranslationX(0f);
                        bar.setScaleX(1f);
                        bar.setScaleY(1f);
                        bar.setAlpha(1f);
                        if (onEnd != null) onEnd.run();
                    }
                })
                .start();
    }
    }
