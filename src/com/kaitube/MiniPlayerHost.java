package com.kaitube;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Outline;
import android.graphics.PorterDuff;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.TextureView;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.WindowInsets;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Reusable global mini-player overlay (both Music mini bar and floating Video PiP mini player)
 * that attaches to any sub-Activity's android.R.id.content FrameLayout so playback controls
 * stay visible across every screen and section in KaiTube.
 */
public final class MiniPlayerHost {

    // Shared floating video mini-player position & size across MainActivity and all sub-screens
    public static boolean sharedDockTop = false;
    public static boolean sharedDockLeft = false;
    public static int sharedMiniWidth = 0;

    private final Activity act;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private FrameLayout overlayHost;

    // Video floating mini-player views
    private FrameLayout miniPlayerWrap;
    private TextureView miniTextureView;
    private ImageView miniThumb;
    private View miniProgFill;
    private ImageView miniPlayBtn;
    private boolean miniPositioned = false;
    private String lastMiniVideoId = "";

    // Music floating mini-bar views
    private FrameLayout musicMiniBar;
    private ImageView musicMiniArt;
    private TextView musicMiniTitle;
    private TextView musicMiniArtist;
    private ImageView musicMiniPlayBtn;
    private View musicMiniProgFill;
    private String lastMusicMiniId = "";

    private int topInsetPx;
    private int bottomInsetPx;
    private boolean resumed = false;

    private final PlayerEngine.TrackPreparingListener preparingListener = new PlayerEngine.TrackPreparingListener() {
        @Override
        public void onTrackPreparing(final KaiTubeModels.VideoItem upcoming) {
            mainHandler.post(new Runnable() {
                @Override
                public void run() {
                    if (!resumed || act.isFinishing() || act.isDestroyed()) return;
                    if (upcoming != null && musicMiniBar != null && PlayerEngine.get(act).isMusicSession()) {
                        musicMiniBar.setVisibility(View.VISIBLE);
                        musicMiniTitle.setText(upcoming.title != null ? upcoming.title : "");
                        musicMiniArtist.setText(upcoming.channelName != null ? upcoming.channelName : "YouTube Music");
                        if (upcoming.thumbnailUrl != null && !upcoming.thumbnailUrl.isEmpty()) {
                            lastMusicMiniId = upcoming.id != null ? upcoming.id : "";
                            ImageLoader.load(musicMiniArt, upcoming.thumbnailUrl);
                        }
                    }
                    refresh();
                }
            });
        }
    };

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (!resumed || act.isFinishing() || act.isDestroyed()) return;
            boolean vidVis = miniPlayerWrap != null && miniPlayerWrap.getVisibility() == View.VISIBLE;
            boolean musVis = musicMiniBar != null && musicMiniBar.getVisibility() == View.VISIBLE;
            boolean hasActive = PlayerEngine.get(act).getCurrentVideo() != null;
            if (vidVis || musVis || hasActive) {
                refresh();
            }
            mainHandler.postDelayed(this, 800);
        }
    };

    private MiniPlayerHost(Activity activity) {
        this.act = activity;
        this.topInsetPx = UiKit.statusBarHeight(activity);
        attachToWindow();
    }

    public static MiniPlayerHost attach(Activity activity) {
        if (activity == null) return null;
        return new MiniPlayerHost(activity);
    }

    private void attachToWindow() {
        View content = act.findViewById(android.R.id.content);
        if (!(content instanceof ViewGroup)) return;
        ViewGroup contentGroup = (ViewGroup) content;

        overlayHost = new FrameLayout(act);
        overlayHost.setClickable(false);
        overlayHost.setFocusable(false);
        overlayHost.setClipChildren(false);
        overlayHost.setClipToPadding(false);

        buildVideoMiniPlayer();
        buildMusicMiniBar();

        contentGroup.addView(overlayHost, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        overlayHost.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Insets bars = insets.getInsets(
                            WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                    topInsetPx = Math.max(UiKit.statusBarHeight(act), bars.top);
                    bottomInsetPx = bars.bottom;
                } else {
                    @SuppressWarnings("deprecation")
                    int t = insets.getSystemWindowInsetTop();
                    @SuppressWarnings("deprecation")
                    int b = insets.getSystemWindowInsetBottom();
                    topInsetPx = Math.max(UiKit.statusBarHeight(act), t);
                    bottomInsetPx = b;
                }
                if (musicMiniBar != null) {
                    FrameLayout.LayoutParams mmLp = (FrameLayout.LayoutParams) musicMiniBar.getLayoutParams();
                    mmLp.bottomMargin = UiKit.dp(act, 14) + bottomInsetPx;
                    musicMiniBar.setLayoutParams(mmLp);
                }
                if (miniPlayerWrap != null && miniPlayerWrap.getVisibility() == View.VISIBLE) {
                    snapVideoMiniPlayer(false);
                }
                return insets;
            }
        });
        overlayHost.requestApplyInsets();
    }

    public void onResume() {
        resumed = true;
        PlayerActivity.dismissPipIfActive();
        if (overlayHost != null) {
            overlayHost.bringToFront();
        }
        refresh();
        PlayerEngine.get(act).setTrackPreparingListener(preparingListener);
        mainHandler.removeCallbacks(ticker);
        mainHandler.postDelayed(ticker, 500);
    }

    public void onPause() {
        resumed = false;
        mainHandler.removeCallbacks(ticker);
        PlayerEngine.get(act).clearTrackPreparingListener(preparingListener);
        if (miniTextureView != null) {
            PlayerEngine.get(act).detachSurface(miniTextureView);
        }
    }

    public void onDestroy() {
        resumed = false;
        mainHandler.removeCallbacks(ticker);
        PlayerEngine.get(act).clearTrackPreparingListener(preparingListener);
        if (miniTextureView != null) {
            PlayerEngine.get(act).detachSurface(miniTextureView);
        }
    }

    public void refresh() {
        if (miniPlayerWrap == null || musicMiniBar == null) return;
        PlayerEngine engine = PlayerEngine.get(act);
        KaiTubeModels.VideoItem cur = engine.getCurrentVideo();
        if (cur == null) {
            miniPlayerWrap.setVisibility(View.GONE);
            musicMiniBar.setVisibility(View.GONE);
            miniPositioned = false;
            return;
        }
        if (engine.isMusicSession()) {
            if (miniTextureView != null) engine.detachSurface(miniTextureView);
            miniPlayerWrap.setVisibility(View.GONE);
            if (musicMiniBar.getVisibility() != View.VISIBLE) {
                AnimKit.animateMiniBarShow(musicMiniBar);
            }
            musicMiniTitle.setText(cur.title != null ? cur.title : "");
            musicMiniArtist.setText(cur.channelName != null ? cur.channelName : "YouTube Music");
            musicMiniPlayBtn.setImageResource(engine.isPlaying() ? R.drawable.ic_pause : R.drawable.ic_play);
            if (cur.thumbnailUrl != null && !cur.thumbnailUrl.isEmpty() && !cur.id.equals(lastMusicMiniId)) {
                lastMusicMiniId = cur.id;
                ImageLoader.load(musicMiniArt, cur.thumbnailUrl);
            }
            long dur = engine.getDurationMs();
            long pos = engine.getPositionMs();
            int w = musicMiniBar.getWidth();
            if (dur > 0 && w > 0) {
                int fillW = (int) ((w * Math.min(pos, dur)) / dur);
                musicMiniProgFill.setLayoutParams(new FrameLayout.LayoutParams(
                        fillW, FrameLayout.LayoutParams.MATCH_PARENT));
            }
            return;
        }

        musicMiniBar.setVisibility(View.GONE);
        boolean wasHidden = miniPlayerWrap.getVisibility() != View.VISIBLE;
        miniPlayerWrap.setVisibility(View.VISIBLE);
        if (miniTextureView != null && !engine.isAudioOnlyMode()) {
            engine.attachSurface(miniTextureView);
        }
        if (cur.thumbnailUrl != null && !cur.thumbnailUrl.isEmpty() && !cur.id.equals(lastMiniVideoId)) {
            lastMiniVideoId = cur.id;
            ImageLoader.load(miniThumb, cur.thumbnailUrl);
        }
        miniPlayBtn.setImageResource(engine.isPlaying() ? R.drawable.ic_pause : R.drawable.ic_play);
        if (wasHidden || !miniPositioned) {
            miniPositioned = true;
            if (sharedMiniWidth > 0) {
                FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) miniPlayerWrap.getLayoutParams();
                if (lp.width != sharedMiniWidth) {
                    lp.width = sharedMiniWidth;
                    lp.height = Math.round(sharedMiniWidth * 9f / 16f);
                    miniPlayerWrap.setLayoutParams(lp);
                }
            }
            miniPlayerWrap.post(new Runnable() {
                @Override
                public void run() {
                    snapVideoMiniPlayer(false);
                }
            });
            miniPlayerWrap.setAlpha(0f);
            miniPlayerWrap.setScaleX(0.88f);
            miniPlayerWrap.setScaleY(0.88f);
            miniPlayerWrap.animate()
                    .alpha(1f).scaleX(1f).scaleY(1f)
                    .setDuration(200)
                    .setInterpolator(new PathInterpolator(0.22f, 1f, 0.36f, 1f))
                    .start();
        }
        long dur = engine.getDurationMs();
        long pos = engine.getPositionMs();
        int width = miniPlayerWrap.getWidth();
        if (dur > 0 && width > 0) {
            int w = (int) ((width * Math.min(pos, dur)) / dur);
            miniProgFill.setLayoutParams(new FrameLayout.LayoutParams(w, FrameLayout.LayoutParams.MATCH_PARENT));
        }
    }

    private void buildVideoMiniPlayer() {
        miniPlayerWrap = new FrameLayout(act);
        miniPlayerWrap.setBackgroundColor(ThemeManager.miniPlayerBg(act));
        miniPlayerWrap.setElevation(UiKit.dp(act, 18));
        miniPlayerWrap.setClipToOutline(true);
        miniPlayerWrap.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), UiKit.dp(act, 14));
            }
        });
        miniPlayerWrap.setVisibility(View.GONE);

        miniThumb = new ImageView(act);
        miniThumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        miniPlayerWrap.addView(miniThumb, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        miniTextureView = new TextureView(act);
        miniPlayerWrap.addView(miniTextureView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        View borderOverlay = new View(act);
        borderOverlay.setBackground(UiKit.roundedRect(0x00000000, UiKit.dp(act, 14), UiKit.dp(act, 1), 0x33FFFFFF));
        miniPlayerWrap.addView(borderOverlay, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        miniPlayBtn = new ImageView(act);
        miniPlayBtn.setImageResource(R.drawable.ic_pause);
        miniPlayBtn.setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);
        miniPlayBtn.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        int btnPad = UiKit.dp(act, 7);
        miniPlayBtn.setPadding(btnPad, btnPad, btnPad, btnPad);
        miniPlayBtn.setBackground(UiKit.roundedRect(0x88000000, UiKit.dp(act, 17), 0, 0));
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(UiKit.dp(act, 34), UiKit.dp(act, 34));
        plp.gravity = Gravity.TOP | Gravity.START;
        plp.setMargins(UiKit.dp(act, 8), UiKit.dp(act, 8), 0, 0);
        miniPlayBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                PlayerEngine.get(act).togglePlayPause();
                refresh();
            }
        });
        AnimKit.applyPressScale(miniPlayBtn);
        miniPlayerWrap.addView(miniPlayBtn, plp);

        ImageView closeBtn = new ImageView(act);
        closeBtn.setImageResource(R.drawable.ic_close);
        closeBtn.setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);
        closeBtn.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        closeBtn.setPadding(btnPad, btnPad, btnPad, btnPad);
        closeBtn.setBackground(UiKit.roundedRect(0x88000000, UiKit.dp(act, 17), 0, 0));
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(UiKit.dp(act, 34), UiKit.dp(act, 34));
        clp.gravity = Gravity.TOP | Gravity.END;
        clp.setMargins(0, UiKit.dp(act, 8), UiKit.dp(act, 8), 0);
        closeBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (miniTextureView != null) {
                    PlayerEngine.get(act).detachSurface(miniTextureView);
                }
                PlayerEngine.get(act).stopAndClear();
                miniPlayerWrap.animate()
                        .alpha(0f).scaleX(0.85f).scaleY(0.85f)
                        .setDuration(160)
                        .withEndAction(new Runnable() {
                            @Override
                            public void run() {
                                miniPlayerWrap.setVisibility(View.GONE);
                                miniPlayerWrap.setAlpha(1f);
                                miniPlayerWrap.setScaleX(1f);
                                miniPlayerWrap.setScaleY(1f);
                                miniPositioned = false;
                            }
                        }).start();
            }
        });
        AnimKit.applyPressScale(closeBtn);
        miniPlayerWrap.addView(closeBtn, clp);

        FrameLayout progTrack = new FrameLayout(act);
        progTrack.setBackgroundColor(0x33FFFFFF);
        FrameLayout.LayoutParams ptlp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, UiKit.dp(act, 2.5f));
        ptlp.gravity = Gravity.BOTTOM;
        miniProgFill = new View(act);
        miniProgFill.setBackgroundColor(ThemeManager.accent(act));
        progTrack.addView(miniProgFill, new FrameLayout.LayoutParams(0, FrameLayout.LayoutParams.MATCH_PARENT));
        miniPlayerWrap.addView(progTrack, ptlp);

        final int touchSlop = ViewConfiguration.get(act).getScaledTouchSlop();
        final boolean[] isPinching = {false};
        final ScaleGestureDetector scaleDetector = new ScaleGestureDetector(act,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override
                    public boolean onScaleBegin(ScaleGestureDetector detector) {
                        isPinching[0] = true;
                        if (sharedMiniWidth <= 0) {
                            sharedMiniWidth = miniPlayerWrap.getWidth();
                        }
                        return true;
                    }

                    @Override
                    public boolean onScale(ScaleGestureDetector detector) {
                        int parentW = overlayHost.getWidth() > 0 ? overlayHost.getWidth() : act.getResources().getDisplayMetrics().widthPixels;
                        int parentH = overlayHost.getHeight() > 0 ? overlayHost.getHeight() : act.getResources().getDisplayMetrics().heightPixels;
                        int marginX = UiKit.dp(act, 8);
                        int minW = (int) (parentW * 0.44f);
                        int maxW = Math.max(minW, parentW - marginX * 2);

                        int oldW = miniPlayerWrap.getLayoutParams().width;
                        int oldH = miniPlayerWrap.getLayoutParams().height;
                        int newW = Math.max(minW, Math.min(maxW, Math.round(oldW * detector.getScaleFactor())));
                        int newH = Math.round(newW * 9f / 16f);

                        if (newW != oldW) {
                            sharedMiniWidth = newW;
                            float cx = miniPlayerWrap.getTranslationX() + oldW * 0.5f;
                            float cy = miniPlayerWrap.getTranslationY() + oldH * 0.5f;

                            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) miniPlayerWrap.getLayoutParams();
                            lp.width = newW;
                            lp.height = newH;
                            miniPlayerWrap.setLayoutParams(lp);

                            float minX = marginX;
                            float maxX = Math.max(minX, parentW - newW - marginX);
                            float minY = topInsetPx + UiKit.dp(act, 8);
                            float maxY = Math.max(minY, parentH - newH - UiKit.dp(act, 14) - bottomInsetPx);
                            miniPlayerWrap.setTranslationX(Math.max(minX, Math.min(maxX, cx - newW * 0.5f)));
                            miniPlayerWrap.setTranslationY(Math.max(minY, Math.min(maxY, cy - newH * 0.5f)));
                        }
                        return true;
                    }

                    @Override
                    public void onScaleEnd(ScaleGestureDetector detector) {
                        int parentW = overlayHost.getWidth() > 0 ? overlayHost.getWidth() : act.getResources().getDisplayMetrics().widthPixels;
                        int parentH = overlayHost.getHeight() > 0 ? overlayHost.getHeight() : act.getResources().getDisplayMetrics().heightPixels;
                        float cx = miniPlayerWrap.getTranslationX() + miniPlayerWrap.getWidth() * 0.5f;
                        float cy = miniPlayerWrap.getTranslationY() + miniPlayerWrap.getHeight() * 0.5f;
                        sharedDockLeft = cx < parentW * 0.5f;
                        sharedDockTop = cy < parentH * 0.5f;
                        snapVideoMiniPlayer(true);
                    }
                });

        final float[] downRaw = {0f, 0f};
        final float[] startTrans = {0f, 0f};
        final boolean[] dragging = {false};

        miniPlayerWrap.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                scaleDetector.onTouchEvent(event);
                int action = event.getActionMasked();
                if (event.getPointerCount() >= 2) {
                    isPinching[0] = true;
                    dragging[0] = false;
                    return true;
                }
                if (action == MotionEvent.ACTION_DOWN) {
                    isPinching[0] = false;
                    dragging[0] = false;
                    downRaw[0] = event.getRawX();
                    downRaw[1] = event.getRawY();
                    startTrans[0] = v.getTranslationX();
                    startTrans[1] = v.getTranslationY();
                    return true;
                } else if (action == MotionEvent.ACTION_MOVE) {
                    if (isPinching[0]) return true;
                    float dx = event.getRawX() - downRaw[0];
                    float dy = event.getRawY() - downRaw[1];
                    if (!dragging[0] && (Math.abs(dx) > touchSlop || Math.abs(dy) > touchSlop)) {
                        dragging[0] = true;
                    }
                    if (dragging[0]) {
                        int parentW = overlayHost.getWidth() > 0 ? overlayHost.getWidth() : act.getResources().getDisplayMetrics().widthPixels;
                        int parentH = overlayHost.getHeight() > 0 ? overlayHost.getHeight() : act.getResources().getDisplayMetrics().heightPixels;
                        float minX = UiKit.dp(act, 8);
                        float maxX = Math.max(minX, parentW - v.getWidth() - UiKit.dp(act, 8));
                        float minY = topInsetPx + UiKit.dp(act, 8);
                        float maxY = Math.max(minY, parentH - v.getHeight() - UiKit.dp(act, 14) - bottomInsetPx);
                        v.setTranslationX(Math.max(minX, Math.min(maxX, startTrans[0] + dx)));
                        v.setTranslationY(Math.max(minY, Math.min(maxY, startTrans[1] + dy)));
                    }
                    return true;
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    if (dragging[0] && !isPinching[0]) {
                        int parentW = overlayHost.getWidth() > 0 ? overlayHost.getWidth() : act.getResources().getDisplayMetrics().widthPixels;
                        int parentH = overlayHost.getHeight() > 0 ? overlayHost.getHeight() : act.getResources().getDisplayMetrics().heightPixels;
                        float dyTotal = event.getRawY() - downRaw[1];
                        float botLimit = parentH - v.getHeight() - UiKit.dp(act, 14) - bottomInsetPx;
                        if (dyTotal > UiKit.dp(act, 95) && v.getTranslationY() >= botLimit - UiKit.dp(act, 10)) {
                            if (miniTextureView != null) {
                                PlayerEngine.get(act).detachSurface(miniTextureView);
                            }
                            PlayerEngine.get(act).stopAndClear();
                            v.animate().translationY(parentH + UiKit.dp(act, 40)).alpha(0f).setDuration(180)
                                    .withEndAction(new Runnable() {
                                        @Override
                                        public void run() {
                                            miniPlayerWrap.setVisibility(View.GONE);
                                            miniPlayerWrap.setAlpha(1f);
                                            miniPositioned = false;
                                        }
                                    }).start();
                        } else {
                            float cx = v.getTranslationX() + v.getWidth() * 0.5f;
                            float cy = v.getTranslationY() + v.getHeight() * 0.5f;
                            sharedDockLeft = cx < parentW * 0.5f;
                            sharedDockTop = cy < parentH * 0.5f;
                            snapVideoMiniPlayer(true);
                        }
                    } else if (!isPinching[0] && action == MotionEvent.ACTION_UP) {
                        KaiTubeModels.VideoItem cur = PlayerEngine.get(act).getCurrentVideo();
                        if (cur != null) {
                            VideoCardBuilder.openPlayer(act, cur);
                        }
                    }
                    dragging[0] = false;
                    isPinching[0] = false;
                    return true;
                }
                return true;
            }
        });

        int screenW = act.getResources().getDisplayMetrics().widthPixels;
        int initW = sharedMiniWidth > 0 ? sharedMiniWidth : (int) (screenW * 0.48f);
        int initH = (int) (initW * 9f / 16f);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(initW, initH);
        lp.gravity = Gravity.TOP | Gravity.START;
        overlayHost.addView(miniPlayerWrap, lp);
    }

    private void snapVideoMiniPlayer(boolean animate) {
        if (miniPlayerWrap == null || overlayHost == null) return;
        int parentW = overlayHost.getWidth() > 0 ? overlayHost.getWidth() : act.getResources().getDisplayMetrics().widthPixels;
        int parentH = overlayHost.getHeight() > 0 ? overlayHost.getHeight() : act.getResources().getDisplayMetrics().heightPixels;
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) miniPlayerWrap.getLayoutParams();
        int w = lp.width > 0 ? lp.width : miniPlayerWrap.getWidth();
        int h = lp.height > 0 ? lp.height : miniPlayerWrap.getHeight();
        int marginX = UiKit.dp(act, 8);
        float topY = topInsetPx + UiKit.dp(act, 10);
        float botY = Math.max(topY, parentH - h - UiKit.dp(act, 14) - bottomInsetPx);
        boolean isNearFull = w >= (parentW - UiKit.dp(act, 32));
        float targetX = isNearFull ? marginX : (sharedDockLeft ? marginX : Math.max(marginX, parentW - w - marginX));
        float targetY = sharedDockTop ? topY : botY;
        if (animate) {
            miniPlayerWrap.animate()
                    .translationX(targetX)
                    .translationY(targetY)
                    .setDuration(240)
                    .setInterpolator(new PathInterpolator(0.22f, 1f, 0.36f, 1f))
                    .start();
        } else {
            miniPlayerWrap.setTranslationX(targetX);
            miniPlayerWrap.setTranslationY(targetY);
        }
    }

    private void buildMusicMiniBar() {
        final int radius = UiKit.dp(act, 14);
        musicMiniBar = new FrameLayout(act);
        musicMiniBar.setBackground(UiKit.roundedRect(
                ThemeManager.navBgColor(act), radius, 1, ThemeManager.lineColor(act)));
        musicMiniBar.setElevation(UiKit.dp(act, 16));
        musicMiniBar.setClipToOutline(true);
        musicMiniBar.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
            }
        });
        musicMiniBar.setVisibility(View.GONE);

        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(UiKit.dp(act, 10), UiKit.dp(act, 6), UiKit.dp(act, 8), UiKit.dp(act, 8));

        final int artRad = UiKit.dp(act, 8);
        musicMiniArt = new ImageView(act);
        musicMiniArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
        musicMiniArt.setBackgroundColor(ThemeManager.surfaceColor(act));
        musicMiniArt.setClipToOutline(true);
        musicMiniArt.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), artRad);
            }
        });
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(UiKit.dp(act, 42), UiKit.dp(act, 42));
        alp.setMarginEnd(UiKit.dp(act, 11));
        row.addView(musicMiniArt, alp);

        LinearLayout info = new LinearLayout(act);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        musicMiniTitle = UiKit.label(act, "", 13.5f, ThemeManager.textPrimary(act), UiKit.fontSemiBold(act));
        musicMiniTitle.setSingleLine(true);
        musicMiniTitle.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(musicMiniTitle);

        musicMiniArtist = UiKit.label(act, "", 11.5f, ThemeManager.textMuted(act), UiKit.fontRegular(act));
        musicMiniArtist.setSingleLine(true);
        musicMiniArtist.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(musicMiniArtist);
        row.addView(info);

        ImageView prevBtn = UiKit.iconButton(act, R.drawable.ic_skip_prev, 19, 34,
                ThemeManager.textPrimary(act), new Runnable() {
                    @Override
                    public void run() {
                        PlayerEngine.get(act).playPrevious();
                        refresh();
                    }
                });
        row.addView(prevBtn);

        musicMiniPlayBtn = UiKit.iconButton(act, R.drawable.ic_pause, 20, 36,
                ThemeManager.textPrimary(act), new Runnable() {
                    @Override
                    public void run() {
                        PlayerEngine.get(act).togglePlayPause();
                        refresh();
                    }
                });
        row.addView(musicMiniPlayBtn);

        ImageView nextBtn = UiKit.iconButton(act, R.drawable.ic_skip_next, 19, 34,
                ThemeManager.textPrimary(act), new Runnable() {
                    @Override
                    public void run() {
                        PlayerEngine.get(act).playNextInQueue();
                        refresh();
                    }
                });
        row.addView(nextBtn);

        ImageView closeBtn = UiKit.iconButton(act, R.drawable.ic_close, 16, 32,
                ThemeManager.textMuted(act), new Runnable() {
                    @Override
                    public void run() {
                        AnimKit.animateMiniBarDismiss(musicMiniBar, new Runnable() {
                            @Override
                            public void run() {
                                PlayerEngine.get(act).stopAndClear();
                            }
                        });
                    }
                });
        row.addView(closeBtn);

        musicMiniBar.addView(row, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        FrameLayout progBg = new FrameLayout(act);
        progBg.setBackgroundColor(ThemeManager.isLight(act) ? 0x1A000000 : 0x22FFFFFF);
        musicMiniProgFill = new View(act);
        musicMiniProgFill.setBackgroundColor(ThemeManager.accent(act));
        progBg.addView(musicMiniProgFill, new FrameLayout.LayoutParams(0, FrameLayout.LayoutParams.MATCH_PARENT));
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, UiKit.dp(act, 2));
        plp.gravity = Gravity.BOTTOM;
        musicMiniBar.addView(progBg, plp);

        final float[] touchDownX = new float[1];
        final float[] touchDownY = new float[1];
        final boolean[] dragging = new boolean[1];
        final int[] dragAxis = new int[1];
        final float touchSlop = UiKit.dp(act, 10);
        final float horizThresh = UiKit.dp(act, 54);
        final float vertDismissThresh = UiKit.dp(act, 42);
        final float vertExpandThresh = UiKit.dp(act, 38);
        musicMiniBar.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent ev) {
                int a = ev.getActionMasked();
                if (a == MotionEvent.ACTION_DOWN) {
                    touchDownX[0] = ev.getRawX();
                    touchDownY[0] = ev.getRawY();
                    dragging[0] = false;
                    dragAxis[0] = 0;
                    v.animate().cancel();
                } else if (a == MotionEvent.ACTION_MOVE) {
                    float dx = ev.getRawX() - touchDownX[0];
                    float dy = ev.getRawY() - touchDownY[0];
                    if (dragAxis[0] == 0 && (Math.abs(dx) > touchSlop || Math.abs(dy) > touchSlop)) {
                        dragAxis[0] = Math.abs(dx) >= Math.abs(dy) ? 1 : 2;
                        dragging[0] = true;
                    }
                    if (dragAxis[0] == 1) {
                        v.setTranslationX(dx * 0.45f);
                        return true;
                    } else if (dragAxis[0] == 2) {
                        if (dy > 0f) {
                            float barH = v.getHeight() > 0 ? v.getHeight() : UiKit.dp(act, 58);
                            v.setTranslationY(dy * 0.65f);
                            float frac = Math.min(1f, dy / (barH * 1.4f));
                            v.setAlpha(1f - frac * 0.6f);
                            v.setScaleX(1f - frac * 0.04f);
                            v.setScaleY(1f - frac * 0.04f);
                        } else {
                            v.setTranslationY(dy * 0.35f);
                        }
                        return true;
                    }
                } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                    float dx = ev.getRawX() - touchDownX[0];
                    float dy = ev.getRawY() - touchDownY[0];
                    if (dragging[0]) {
                        if (a == MotionEvent.ACTION_UP && dragAxis[0] == 1 && Math.abs(dx) > horizThresh) {
                            if (dx < 0) PlayerEngine.get(act).playNextInQueue();
                            else PlayerEngine.get(act).playPrevious();
                            refresh();
                        } else if (a == MotionEvent.ACTION_UP && dragAxis[0] == 2 && dy > vertDismissThresh) {
                            AnimKit.animateMiniBarDismiss(v, new Runnable() {
                                @Override
                                public void run() {
                                    PlayerEngine.get(act).stopAndClear();
                                }
                            });
                            dragging[0] = false;
                            return true;
                        } else if (a == MotionEvent.ACTION_UP && dragAxis[0] == 2 && dy < -vertExpandThresh) {
                            v.animate().translationX(0f).translationY(0f).scaleX(1f).scaleY(1f).alpha(1f).setDuration(140L).start();
                            Intent i = new Intent(act, MusicPlayerActivity.class);
                            i.putExtra(MusicPlayerActivity.EXTRA_RESUME_CURRENT, true);
                            act.startActivity(i);
                            AnimKit.transitionMusicPlayerOpen(act);
                            dragging[0] = false;
                            return true;
                        }
                        v.animate()
                                .translationX(0f)
                                .translationY(0f)
                                .scaleX(1f)
                                .scaleY(1f)
                                .alpha(1f)
                                .setDuration(220L)
                                .setInterpolator(new PathInterpolator(0.34f, 1.40f, 0.64f, 1.0f))
                                .start();
                        dragging[0] = false;
                        return true;
                    }
                }
                return false;
            }
        });
        musicMiniBar.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(act, MusicPlayerActivity.class);
                i.putExtra(MusicPlayerActivity.EXTRA_RESUME_CURRENT, true);
                act.startActivity(i);
                AnimKit.transitionMusicPlayerOpen(act);
            }
        });

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, UiKit.dp(act, 58));
        lp.gravity = Gravity.BOTTOM;
        lp.setMargins(UiKit.dp(act, 14), 0, UiKit.dp(act, 14), UiKit.dp(act, 14));
        overlayHost.addView(musicMiniBar, lp);
    }
}
