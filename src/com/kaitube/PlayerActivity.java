package com.kaitube;

import android.app.Activity;
import android.app.Dialog;
import android.app.PictureInPictureParams;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.graphics.PorterDuff;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Rational;
import android.view.GestureDetector;
import android.view.ScaleGestureDetector;
import android.text.Html;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.HashSet;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * KaiTube v2.1 Player & Watch Page:
 *  - Fixed 2x long-press speed gesture (clean ACTION_DOWN consumption & guaranteed restore on UP/CANCEL)
 *  - Aspect ratio switcher (Fit default, Fill, 16:9 Zoom, Stretch) using live VideoSize
 *  - Audio track selector (Original default + dubbed tracks)
 *  - Endless scrolling on Up Next related videos below the player
 */
public class PlayerActivity extends Activity {

    public static final String EXTRA_VIDEO = "extra_video";
    public static final String EXTRA_LOCAL_DOWNLOAD = "extra_local_dl";

    private static final int ASPECT_FIT = 0;
    private static final int ASPECT_FILL = 1;
    private static final int ASPECT_ZOOM_16_9 = 2;
    private static final int ASPECT_STRETCH = 3;
    private static final String[] ASPECT_NAMES = {"Fit", "Fill", "16:9 Zoom", "Stretch"};
    private static final String PREF_ASPECT_MODE = "player_aspect_mode";
    private static final String PREF_ZOOM_SCALE = "player_zoom_scale";
    private static final String PREF_BRIGHTNESS = "player_brightness";

    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private PlayerEngine engine;

    private LinearLayout root;
    private FrameLayout videoStage;
    private SurfaceView surfaceView;
    private KaiTubeModels.CommentPage cachedCommentsPage;
    private String cachedCommentsUrl = "";
    private FrameLayout controlsOverlay;
    private LinearLayout topControlsBar;
    private LinearLayout watchHeaderBox;
    private ScrollView watchPageScroll;
    private LinearLayout watchPageBody;
    private final List<SubtitleCue> subtitleCues = new ArrayList<>();
    private static final class SubtitleCue { long startMs, endMs; String text; }
    private LinearLayout relatedListContainer;
    private ProgressBar relatedFooterSpinner;

    private LinearLayout audioOnlyOverlay;
    private LinearLayout unlockPill;
    private LinearLayout landscapeTitleBox;
    private TextView landscapeTitleTv;
    private TextView landscapeChannelTv;
    private ImageView playPauseIcon;
    private FrameLayout bufferingSpinnerWrap;
    private ImageView lockIcon;
    private TextView timeLabel;
    private TextView qualityBadge;
    private TextView downloadPillText;
    private ImageView downloadPillIcon;
    private boolean currentVideoDownloadedInDb = false;
    private Runnable pendingRelatedPrefetch;
    private TextView aspectBadge;
    private TextView gestureBadge;
    private TextView subtitleOverlay;
    private ChapterSeekBarView seekBar;

    private KaiTubeModels.VideoItem videoItem;
    private KaiTubeModels.StreamDetails streamDetails;
    private boolean controlsVisible = true;
    private boolean locked = false;
    private boolean isFullscreen = false;
    private int aspectMode = ASPECT_FIT;

    private float savedSpeedBefore2x = 1.0f;
    private boolean holding2x = false;

    private static final int GESTURE_NONE = 0;
    private static final int GESTURE_BRIGHTNESS = 1;
    private static final int GESTURE_VOLUME = 2;
    private static final int GESTURE_SEEK_H = 3;
    private static final int GESTURE_CENTER_V = 4;
    private static final int GESTURE_CONSUMED = 5;
    private long lastFullscreenToggleMs = 0L;

    private float touchStartX, touchStartY;
    private float startBrightness;
    private int startVolume, maxVolume;
    private int activeGesture = GESTURE_NONE;
    private boolean swipingSide = false;
    private long seekStartPosMs = 0L;
    private long seekTargetPosMs = -1L;
    private float videoZoomScale = 1.0f;

    // Multi-tap cumulative seek state + visual overlays
    private int accumSeekSec = 0;
    private boolean lastSeekRight = true;
    private long lastTapSeekMs = 0L;
    private FrameLayout leftSeekRipple;
    private TextView leftSeekLabel;
    private FrameLayout rightSeekRipple;
    private TextView rightSeekLabel;
    private FlowMotionViews.SeekBurstOverlayView seekBurstOverlay;

    // Vertical glass Brightness / Volume pill bar
    private LinearLayout sideBarOverlay;
    private ImageView sideBarIcon;
    private View sideBarFill;
    private TextView sideBarLabel;

    private KaiTubeModels.FeedPage relatedPage;
    private final Set<String> relatedSeenIds = new HashSet<>();
    private boolean loadingMoreRelated = false;

    private final Runnable progressTicker = new Runnable() {
        @Override
        public void run() {
            if (engine != null && seekBar != null) {
                long pos = engine.getPositionMs();
                long buf = engine.getBufferedMs();
                long dur = engine.getDurationMs();
                seekBar.updateProgress(pos, buf, dur);
                timeLabel.setText(UiKit.formatDuration(pos / 1000L)
                        + " / " + UiKit.formatDuration(dur / 1000L));
                boolean bufNow = engine.isBuffering();
                if (bufferingSpinnerWrap != null) {
                    bufferingSpinnerWrap.setVisibility(bufNow ? View.VISIBLE : View.GONE);
                }
                playPauseIcon.setVisibility(bufNow ? View.INVISIBLE : View.VISIBLE);
                playPauseIcon.setImageResource(engine.isPlaying() ? R.drawable.ic_pause : R.drawable.ic_play);
                updateSubtitleOverlayForPos(pos);
                updateDownloadPillState();

                }
            uiHandler.postDelayed(this, 250);
                }
    };

    private void restoreSavedDisplayPrefs() {
        int savedMode = ThemeManager.prefs(this).getInt(PREF_ASPECT_MODE, ASPECT_FIT);
        if (savedMode < 0 || savedMode >= ASPECT_NAMES.length) savedMode = ASPECT_FIT;
        aspectMode = savedMode;
        float savedZoom = ThemeManager.prefs(this).getFloat(PREF_ZOOM_SCALE, 1.0f);
        if (savedZoom <= 1.03f || savedZoom > 2.5f) savedZoom = 1.0f;
        videoZoomScale = savedZoom;
        applySavedBrightness();
                }

    private void applySavedBrightness() {
        float savedB = ThemeManager.prefs(this).getFloat(PREF_BRIGHTNESS, -1f);
        if (savedB >= 0.05f && savedB <= 1.0f) {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            if (Math.abs(lp.screenBrightness - savedB) > 0.005f) {
                lp.screenBrightness = savedB;
                getWindow().setAttributes(lp);
                }
                }
                }

    private void saveAspectPrefs() {
        ThemeManager.prefs(this).edit()
                .putInt(PREF_ASPECT_MODE, aspectMode)
                .putFloat(PREF_ZOOM_SCALE, videoZoomScale)
                .apply();
                }

    private void saveBrightnessPref(float b) {
        ThemeManager.prefs(this).edit()
                .putFloat(PREF_BRIGHTNESS, b)
                .apply();
                }

    private void updateAspectBadgeText() {
        if (aspectBadge == null) return;
        if (videoZoomScale > 1.03f) {
            aspectBadge.setText(String.format(java.util.Locale.US, "%.1fx", videoZoomScale));
        } else {
            aspectBadge.setText(ASPECT_NAMES[aspectMode].toUpperCase());
                }
                }

        @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ThemeManager.stylePlayerWindow(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        restoreSavedDisplayPrefs();

        engine = PlayerEngine.get(this);
        engine.setMusicSession(false);
        engine.setSubtitleListener(new PlayerEngine.SubtitleListener() {
        @Override
            public void onSubtitleText(final String text) {
                uiHandler.post(new Runnable() {
        @Override
        public void run() {
                        if (subtitleOverlay == null) return;
                        if (text == null || text.trim().isEmpty()) {
                            subtitleOverlay.setVisibility(View.GONE);
        } else {
                            subtitleOverlay.setText(text.trim());
                            subtitleOverlay.setVisibility(View.VISIBLE);
                }
                }
                });
                }
                });
        engine.setTrackChangeListener(new PlayerEngine.TrackChangeListener() {
        @Override
            public void onTrackChanged(final KaiTubeModels.StreamDetails details) {
                runOnUiThread(new Runnable() {
        @Override
        public void run() {
                        if (isFinishing() || details == null) return;
                        streamDetails = details;
                        videoItem = details.video;
                        cachedCommentsPage = null;
                        cachedCommentsUrl = "";
                        KaiTubeModels.StreamFormat curFmt = engine.getCurrentFormat();
                        if (curFmt != null) qualityBadge.setText(curFmt.label.toUpperCase());
                        renderFullWatchPage(details);
                }
                });
                }
                });
        engine.setListener(new PlayerEngine.StateListener() {
        @Override
            public void onPlaybackChanged() {
                applyAspectRatio();
                updateAudioOnlyOverlay();
                if (bufferingSpinnerWrap != null && engine != null) {
                boolean bufNow = engine.isBuffering();
                    bufferingSpinnerWrap.setVisibility(bufNow ? View.VISIBLE : View.GONE);
                    if (playPauseIcon != null) {
                playPauseIcon.setVisibility(bufNow ? View.INVISIBLE : View.VISIBLE);
                }
                }
                if (controlsVisible && !locked && engine != null && engine.isPlaying()) {
                    scheduleAutoHideControls();
                }
                }
                });
        buildLayout();
        handleIntent(getIntent());
                }

    private void buildLayout() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(ThemeManager.bgColor(this));

        int screenW = getResources().getDisplayMetrics().widthPixels;
        int stageH = (screenW * 9) / 16 + UiKit.statusBarHeight(this);
        videoStage = new FrameLayout(this);
        videoStage.setBackgroundColor(0xFF000000);
        videoStage.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, stageH));
        videoStage.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
        @Override
            public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                if ((r - l) != (or - ol) || (b - t) != (ob - ot)) {
                applyAspectRatio();
                }
                }
                });

        surfaceView = new SurfaceView(this);
        FrameLayout.LayoutParams tvLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT);
        tvLp.gravity = Gravity.CENTER;
        videoStage.addView(surfaceView, tvLp);
        engine.attachSurfaceView(surfaceView);

        buildAudioOnlyOverlay();
        videoStage.addView(audioOnlyOverlay, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        buildControlsOverlay();
        videoStage.addView(controlsOverlay, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));



        gestureBadge = UiKit.label(this, "", 12.5f, 0xFFFFFFFF, UiKit.fontSemiBold(this));
        gestureBadge.setBackground(UiKit.roundedRect(0xAA000000, UiKit.dp(this, 18), 1, 0x33FFFFFF));
        gestureBadge.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 6), UiKit.dp(this, 14), UiKit.dp(this, 6));
        gestureBadge.setVisibility(View.GONE);
        FrameLayout.LayoutParams gblp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        gblp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        gblp.topMargin = UiKit.statusBarHeight(this) + UiKit.dp(this, 14);
        videoStage.addView(gestureBadge, gblp);

        // Left & Right Multi-Tap Cumulative Seek Ripple Overlays
        leftSeekRipple = new FrameLayout(this);
        leftSeekRipple.setBackground(UiKit.roundedRect(0x55000000, UiKit.dp(this, 90), 0, 0));
        leftSeekRipple.setVisibility(View.GONE);
        leftSeekLabel = UiKit.label(this, "-10s", 14.5f, 0xFFFFFFFF, UiKit.fontBold(this));
        leftSeekLabel.setGravity(Gravity.CENTER);
        leftSeekRipple.addView(leftSeekLabel, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        FrameLayout.LayoutParams lsrLp = new FrameLayout.LayoutParams(UiKit.dp(this, 140), FrameLayout.LayoutParams.MATCH_PARENT);
        lsrLp.gravity = Gravity.START | Gravity.CENTER_VERTICAL;
        lsrLp.leftMargin = -UiKit.dp(this, 24);
        videoStage.addView(leftSeekRipple, lsrLp);

        rightSeekRipple = new FrameLayout(this);
        rightSeekRipple.setBackground(UiKit.roundedRect(0x55000000, UiKit.dp(this, 90), 0, 0));
        rightSeekRipple.setVisibility(View.GONE);
        rightSeekLabel = UiKit.label(this, "+10s", 14.5f, 0xFFFFFFFF, UiKit.fontBold(this));
        rightSeekLabel.setGravity(Gravity.CENTER);
        rightSeekRipple.addView(rightSeekLabel, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        FrameLayout.LayoutParams rsrLp = new FrameLayout.LayoutParams(UiKit.dp(this, 140), FrameLayout.LayoutParams.MATCH_PARENT);
        rsrLp.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
        rsrLp.rightMargin = -UiKit.dp(this, 24);
        videoStage.addView(rightSeekRipple, rsrLp);

        // Sleek Vertical Glass Brightness / Volume Pill Bar
        sideBarOverlay = new LinearLayout(this);
        sideBarOverlay.setOrientation(LinearLayout.VERTICAL);
        sideBarOverlay.setGravity(Gravity.CENTER_HORIZONTAL);
        sideBarOverlay.setBackground(UiKit.roundedRect(0xBB141418, UiKit.dp(this, 22), 1, 0x33FFFFFF));
        sideBarOverlay.setPadding(UiKit.dp(this, 6), UiKit.dp(this, 11), UiKit.dp(this, 6), UiKit.dp(this, 11));
        sideBarOverlay.setVisibility(View.GONE);

        sideBarIcon = UiKit.iconView(this, R.drawable.ic_sun, 18, 0xFFFFFFFF);
        sideBarOverlay.addView(sideBarIcon);

        FrameLayout barTrack = new FrameLayout(this);
        barTrack.setBackground(UiKit.roundedRect(0x33FFFFFF, UiKit.dp(this, 3), 0, 0));
        LinearLayout.LayoutParams btlp = new LinearLayout.LayoutParams(UiKit.dp(this, 5), UiKit.dp(this, 88));
        btlp.topMargin = UiKit.dp(this, 8);
        btlp.bottomMargin = UiKit.dp(this, 8);
        sideBarFill = new View(this);
        sideBarFill.setBackground(UiKit.roundedRect(ThemeManager.accent(this), UiKit.dp(this, 3), 0, 0));
        FrameLayout.LayoutParams bflp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, UiKit.dp(this, 44));
        bflp.gravity = Gravity.BOTTOM;
        barTrack.addView(sideBarFill, bflp);
        sideBarOverlay.addView(barTrack, btlp);

        sideBarLabel = UiKit.label(this, "50%", 11f, 0xFFFFFFFF, UiKit.fontSemiBold(this));
        sideBarLabel.setSingleLine(true);
        sideBarLabel.setGravity(Gravity.CENTER);
        sideBarOverlay.addView(sideBarLabel);

        FrameLayout.LayoutParams sboLp = new FrameLayout.LayoutParams(
                UiKit.dp(this, 56), FrameLayout.LayoutParams.WRAP_CONTENT);
        sboLp.gravity = Gravity.CENTER_VERTICAL | Gravity.END;
        sboLp.rightMargin = UiKit.dp(this, 22);
        videoStage.addView(sideBarOverlay, sboLp);

        // Sleek centered buffering spinner animation (never freezes UI during buffering)
        bufferingSpinnerWrap = new FrameLayout(this);
        bufferingSpinnerWrap.setBackground(UiKit.circle(0x99000000, 0, 0));
        ProgressBar bufPb = new ProgressBar(this);
        bufPb.getIndeterminateDrawable().setColorFilter(
                ThemeManager.accent(this), PorterDuff.Mode.SRC_IN);
        FrameLayout.LayoutParams bplp = new FrameLayout.LayoutParams(UiKit.dp(this, 34), UiKit.dp(this, 34));
        bplp.gravity = Gravity.CENTER;
        bufferingSpinnerWrap.addView(bufPb, bplp);
        bufferingSpinnerWrap.setVisibility(View.GONE);
        FrameLayout.LayoutParams bswLp = new FrameLayout.LayoutParams(UiKit.dp(this, 56), UiKit.dp(this, 56));
        bswLp.gravity = Gravity.CENTER;
        videoStage.addView(bufferingSpinnerWrap, bswLp);

        // Live WebVTT / TTML Subtitle caption overlay (respects Settings font size & bg opacity)
        float subSp = ThemeManager.prefs(this).getFloat(ThemeManager.KEY_SUB_SIZE, 14f);
        int subAlphaPct = ThemeManager.prefs(this).getInt(ThemeManager.KEY_SUB_OPACITY, 75);
        int subBgColor = ThemeManager.withAlpha(0xFF000000, (subAlphaPct * 255) / 100);
        subtitleOverlay = UiKit.label(this, "", subSp, 0xFFFFFFFF, UiKit.fontSemiBold(this));
        subtitleOverlay.setGravity(Gravity.CENTER);
        subtitleOverlay.setBackground(UiKit.roundedRect(subBgColor, UiKit.dp(this, 6), 0, 0));
        subtitleOverlay.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 4), UiKit.dp(this, 10), UiKit.dp(this, 4));
                            subtitleOverlay.setVisibility(View.GONE);
        FrameLayout.LayoutParams subLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        subLp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        subLp.bottomMargin = UiKit.dp(this, 36);
        subLp.leftMargin = UiKit.dp(this, 18);
        subLp.rightMargin = UiKit.dp(this, 18);
        videoStage.addView(subtitleOverlay, subLp);

        attachGestureLayer();

        // Fresh bulletproof floating Unlock button (added LAST on videoStage + highest Z elevation + direct touch consumption)
        unlockPill = new LinearLayout(this);
        unlockPill.setOrientation(LinearLayout.HORIZONTAL);
        unlockPill.setGravity(Gravity.CENTER);
        unlockPill.setClickable(true);
        unlockPill.setFocusable(true);
        unlockPill.setElevation(UiKit.dp(this, 14));
        unlockPill.setBackground(UiKit.roundedRect(0xE612121A, UiKit.dp(this, 24), UiKit.dp(this, 1.2f), ThemeManager.accent(this)));
        unlockPill.setPadding(UiKit.dp(this, 18), UiKit.dp(this, 10), UiKit.dp(this, 20), UiKit.dp(this, 10));
        ImageView ulIv = UiKit.iconView(this, R.drawable.ic_lock, 16, ThemeManager.accent(this));
        LinearLayout.LayoutParams ulIlp = new LinearLayout.LayoutParams(UiKit.dp(this, 16), UiKit.dp(this, 16));
        ulIlp.setMarginEnd(UiKit.dp(this, 8));
        unlockPill.addView(ulIv, ulIlp);
        unlockPill.addView(UiKit.label(this, "Unlock screen", 13f, 0xFFFFFFFF, UiKit.fontBold(this)));
        unlockPill.setVisibility(View.GONE);
        unlockPill.setOnTouchListener(new View.OnTouchListener() {
        @Override
            public boolean onTouch(View v, MotionEvent event) {
                int act = event.getActionMasked();
                if (act == MotionEvent.ACTION_DOWN) {
                    v.animate().scaleX(0.94f).scaleY(0.94f).setDuration(60).start();
                    return true;
                } else if (act == MotionEvent.ACTION_UP) {
                    v.animate().scaleX(1f).scaleY(1f).setDuration(100).start();
                    unlockScreenNow();
                    return true;
                } else if (act == MotionEvent.ACTION_CANCEL) {
                    v.animate().scaleX(1f).scaleY(1f).setDuration(100).start();
                    return true;
                }
                    return true;
                }
                });
        FrameLayout.LayoutParams ulLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        ulLp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        ulLp.bottomMargin = UiKit.dp(this, 24);
        videoStage.addView(unlockPill, ulLp);

        root.addView(videoStage);

        // Pinned fixed watch header (Title, Channel+Subscribe, Action pills, Description)
        watchHeaderBox = new LinearLayout(this);
        watchHeaderBox.setOrientation(LinearLayout.VERTICAL);
        watchHeaderBox.setPadding(0, UiKit.dp(this, 10), 0, UiKit.dp(this, 4));
        root.addView(watchHeaderBox, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        // Independent scrollable Up Next related videos below pinned header
        watchPageScroll = new ScrollView(this);
        watchPageScroll.setVerticalScrollBarEnabled(false);
        watchPageBody = new LinearLayout(this);
        watchPageBody.setOrientation(LinearLayout.VERTICAL);
        watchPageBody.setPadding(0, UiKit.dp(this, 4), 0, UiKit.dp(this, 48));
        watchPageScroll.addView(watchPageBody);
        root.addView(watchPageScroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        // Endless scroll + 350ms scroll-stop visible prefetch for Up Next related videos
        watchPageScroll.setOnScrollChangeListener(new View.OnScrollChangeListener() {
        @Override
            public void onScrollChange(View v, int scrollX, int scrollY, int oldScrollX, int oldScrollY) {
                if (relatedListContainer != null) {
                    if (pendingRelatedPrefetch != null) uiHandler.removeCallbacks(pendingRelatedPrefetch);
                    pendingRelatedPrefetch = new Runnable() {
        @Override
        public void run() {
                            if (isFinishing() || YouTubeRepository.isPrefetchPaused()) return;
                            List<KaiTubeModels.VideoItem> vis = UiKit.collectVisibleVideos(relatedListContainer, 3);
                            if (!vis.isEmpty()) YouTubeRepository.prefetchViewport(vis);
                }
    };
                    uiHandler.postDelayed(pendingRelatedPrefetch, 200L);
                }
                if (loadingMoreRelated || relatedPage == null || relatedListContainer == null) return;
                int contentH = watchPageBody.getHeight();
                int viewH = watchPageScroll.getHeight();
                if (contentH > 0 && (scrollY + viewH) >= (contentH - UiKit.dp(PlayerActivity.this, 500))) {
                    loadMoreRelatedVideos();
                }
                }
                });

        setContentView(root);
                }

    private void applyAspectRatio() {
        if (videoStage == null || surfaceView == null) return;
        int stageW = videoStage.getWidth();
        int stageH = videoStage.getHeight();
        if (stageW <= 0 || stageH <= 0) return;

        int topPad = isFullscreen ? 0 : UiKit.statusBarHeight(this);
        int availH = Math.max(1, stageH - topPad);

        int vw = engine != null ? engine.getVideoWidth() : 16;
        int vh = engine != null ? engine.getVideoHeight() : 9;
        if (vw <= 0 || vh <= 0) {
            vw = 16;
            vh = 9;
                }
        float videoRatio = vw / (float) vh;
        float stageRatio = stageW / (float) availH;

        int targetW;
        int targetH;
        if (aspectMode == ASPECT_STRETCH) {
            targetW = stageW;
            targetH = availH;
        } else if (aspectMode == ASPECT_FILL) {
            if (videoRatio > stageRatio) {
            targetH = availH;
                targetW = Math.round(availH * videoRatio);
        } else {
            targetW = stageW;
                targetH = Math.round(stageW / videoRatio);
                }
        } else if (aspectMode == ASPECT_ZOOM_16_9) {
            float zoomRatio = 16f / 9f;
            if (zoomRatio > stageRatio) {
            targetH = availH;
                targetW = Math.round(availH * zoomRatio);
        } else {
            targetW = stageW;
                targetH = Math.round(stageW / zoomRatio);
                }
        } else {
            // ASPECT_FIT (default)
            if (videoRatio > stageRatio) {
            targetW = stageW;
                targetH = Math.round(stageW / videoRatio);
        } else {
            targetH = availH;
                targetW = Math.round(availH * videoRatio);
                }
                }

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(targetW, targetH);
        lp.gravity = Gravity.CENTER;
        lp.topMargin = topPad / 2;
        surfaceView.setLayoutParams(lp);
        surfaceView.setScaleX(videoZoomScale);
        surfaceView.setScaleY(videoZoomScale);
                }

    private void buildAudioOnlyOverlay() {
        audioOnlyOverlay = new LinearLayout(this);
        audioOnlyOverlay.setOrientation(LinearLayout.VERTICAL);
        audioOnlyOverlay.setGravity(Gravity.CENTER);
        audioOnlyOverlay.setBackgroundColor(0xFF050507);
        audioOnlyOverlay.setPadding(UiKit.dp(this, 24), UiKit.dp(this, 16), UiKit.dp(this, 24), UiKit.dp(this, 16));
        audioOnlyOverlay.setVisibility(View.GONE);

        // Sleek frosted glass headphones badge
        FrameLayout iconCircle = new FrameLayout(this);
        iconCircle.setBackground(UiKit.circle(0xFF16161C, UiKit.dp(this, 1), 0x2AFFFFFF));
        ImageView audioIv = UiKit.iconView(this, R.drawable.ic_audio, 24, ThemeManager.accent(this));
        FrameLayout.LayoutParams aIlp = new FrameLayout.LayoutParams(UiKit.dp(this, 24), UiKit.dp(this, 24));
        aIlp.gravity = Gravity.CENTER;
        iconCircle.addView(audioIv, aIlp);
        audioOnlyOverlay.addView(iconCircle, new LinearLayout.LayoutParams(UiKit.dp(this, 52), UiKit.dp(this, 52)));

        TextView modeTitle = UiKit.label(this, "Audio-only mode", 14.5f, 0xFFFFFFFF, UiKit.fontBold(this));
        modeTitle.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams mtLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        mtLp.topMargin = UiKit.dp(this, 10);
        audioOnlyOverlay.addView(modeTitle, mtLp);

        // Flagship "Switch to Video" pill button with crisp play icon
        LinearLayout switchBtn = new LinearLayout(this);
        switchBtn.setOrientation(LinearLayout.HORIZONTAL);
        switchBtn.setGravity(Gravity.CENTER);
        switchBtn.setBackground(UiKit.roundedRect(0xFF1B1B22, UiKit.dp(this, 20), UiKit.dp(this, 1), 0x38FFFFFF));
        switchBtn.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 8), UiKit.dp(this, 18), UiKit.dp(this, 8));
        ImageView swIv = UiKit.iconView(this, R.drawable.ic_play, 14, 0xFFFFFFFF);
        LinearLayout.LayoutParams swIlp = new LinearLayout.LayoutParams(UiKit.dp(this, 14), UiKit.dp(this, 14));
        swIlp.setMarginEnd(UiKit.dp(this, 7));
        switchBtn.addView(swIv, swIlp);
        switchBtn.addView(UiKit.label(this, "Switch to Video", 12.5f, 0xFFFFFFFF, UiKit.fontSemiBold(this)));
        switchBtn.setOnClickListener(new View.OnClickListener() {
        @Override
            public void onClick(View v) {
                switchBackToVideoMode();
                }
                });
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        swLp.topMargin = UiKit.dp(this, 12);
        audioOnlyOverlay.addView(switchBtn, swLp);
                }

    private void switchBackToVideoMode() {
        if (engine == null) return;
        if (engine.isAudioOnlyMode()) {
            engine.setAudioOnlyMode(false);
                }
        KaiTubeModels.StreamFormat cur = engine.getCurrentFormat();
        if (cur != null && cur.audioOnly && streamDetails != null) {
            KaiTubeModels.StreamFormat best = pickDefaultFormat(streamDetails);
            if (best != null) {
                long pos = engine.getPositionMs();
                qualityBadge.setText(best.label.toUpperCase());
                engine.playStream(streamDetails, best, pos);
                }
                }
                updateAudioOnlyOverlay();
        showGestureBadge("Switched to Video");
                }

    private final Runnable hideUnlockPillRunnable = new Runnable() {
        @Override
        public void run() {
            if (unlockPill != null) {
                unlockPill.animate().alpha(0f).setDuration(180).withEndAction(new Runnable() {
        @Override
        public void run() {
                        if (unlockPill != null) unlockPill.setVisibility(View.GONE);
                }
                }).start();
                }
                }
    };

    private void unlockScreenNow() {
        locked = false;
        if (lockIcon != null) lockIcon.setColorFilter(0xFFFFFFFF, PorterDuff.Mode.SRC_IN);
        uiHandler.removeCallbacks(hideUnlockPillRunnable);
            if (unlockPill != null) {
            unlockPill.animate().cancel();
        unlockPill.setVisibility(View.GONE);
                }
        showControls(true);
        showGestureBadge("Controls unlocked");
                }

    private void flashUnlockPill() {
        if (unlockPill == null) return;
        uiHandler.removeCallbacks(hideUnlockPillRunnable);
            unlockPill.animate().cancel();
        unlockPill.bringToFront();
        unlockPill.setAlpha(0f);
        unlockPill.setVisibility(View.VISIBLE);
        unlockPill.animate().alpha(1f).setDuration(150).start();
        uiHandler.postDelayed(hideUnlockPillRunnable, 3200);
                }

    private boolean isInAudioOnlyMode() {
        if (engine == null) return false;
        KaiTubeModels.StreamFormat cur = engine.getCurrentFormat();
        return engine.isAudioOnlyMode() || (cur != null && cur.audioOnly);
                }

    private void updateAudioOnlyOverlay() {
        boolean audioMode = isInAudioOnlyMode();
        if (surfaceView != null) {
            surfaceView.setVisibility(audioMode ? View.INVISIBLE : View.VISIBLE);
                }
        if (audioOnlyOverlay == null) return;
        boolean showAudio = audioMode && !controlsVisible;
        audioOnlyOverlay.setVisibility(showAudio ? View.VISIBLE : View.GONE);
                }

    private void updateLandscapeTitle() {
        if (landscapeTitleBox == null) return;
        String t = (videoItem != null && videoItem.title != null) ? videoItem.title : "";
        String ch = (videoItem != null && videoItem.channelName != null) ? videoItem.channelName : "";
        if (landscapeTitleTv != null) landscapeTitleTv.setText(t);
        if (landscapeChannelTv != null) {
            landscapeChannelTv.setText(ch);
            landscapeChannelTv.setVisibility(ch.isEmpty() ? View.GONE : View.VISIBLE);
                }
        // IMPORTANT: Use INVISIBLE (never GONE!) in portrait so weight=1 spacer keeps PiP/Lock/Settings on the far right!
        landscapeTitleBox.setVisibility((isFullscreen && !t.isEmpty()) ? View.VISIBLE : View.INVISIBLE);
                }

    private void buildControlsOverlay() {
        controlsOverlay = new FrameLayout(this);
        controlsOverlay.setBackgroundColor(0x00000000);

        // Cinematic top gradient scrim (clear center, rich dark top edge)
        GradientDrawable topScrim = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xCC000000, 0x55000000, 0x00000000});
        topControlsBar = new LinearLayout(this);
        LinearLayout top = topControlsBar;
        top.setBackground(topScrim);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(UiKit.dp(this, 8), UiKit.statusBarHeight(this) + UiKit.dp(this, 6),
                UiKit.dp(this, 10), UiKit.dp(this, 18));

        top.addView(UiKit.iconButton(this, R.drawable.ic_back, 20, 40, 0xFFFFFFFF, new Runnable() {
        @Override
        public void run() {
                if (isFullscreen) toggleFullscreen();
                else finish();
                }
        }));

        // Landscape top-bar video title + channel subtitle (auto-hidden in portrait)
        landscapeTitleBox = new LinearLayout(this);
        landscapeTitleBox.setOrientation(LinearLayout.VERTICAL);
        landscapeTitleBox.setPadding(UiKit.dp(this, 6), 0, UiKit.dp(this, 12), 0);
        landscapeTitleTv = UiKit.label(this, "", 14.5f, 0xFFFFFFFF, UiKit.fontSemiBold(this));
        landscapeTitleTv.setSingleLine(true);
        landscapeTitleTv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        landscapeTitleTv.setShadowLayer(4f, 0f, 1f, 0x99000000);
        landscapeTitleBox.addView(landscapeTitleTv);
        landscapeChannelTv = UiKit.label(this, "", 11.5f, 0xCCFFFFFF, UiKit.fontRegular(this));
        landscapeChannelTv.setSingleLine(true);
        landscapeChannelTv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        landscapeTitleBox.addView(landscapeChannelTv);
        landscapeTitleBox.setVisibility(View.INVISIBLE);
        top.addView(landscapeTitleBox, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        top.addView(UiKit.iconButton(this, R.drawable.ic_pip, 19, 38, 0xFFFFFFFF, new Runnable() {
        @Override
        public void run() {
                    scheduleAutoHideControls();
                enterPip();
                }
        }));

        lockIcon = UiKit.iconButton(this, R.drawable.ic_lock, 19, 38, 0xFFFFFFFF, new Runnable() {
        @Override
        public void run() {
                locked = !locked;
                lockIcon.setColorFilter(locked ? ThemeManager.accent(PlayerActivity.this) : 0xFFFFFFFF,
                        PorterDuff.Mode.SRC_IN);
                if (locked) {
                    hideControls();
                    flashUnlockPill();
        } else {
                        if (unlockPill != null) unlockPill.setVisibility(View.GONE);
        showControls(true);
        showGestureBadge("Controls unlocked");
                }
                }
                });
        top.addView(lockIcon);

        top.addView(UiKit.iconButton(this, R.drawable.ic_settings, 19, 38, 0xFFFFFFFF, new Runnable() {
        @Override
        public void run() {
                    scheduleAutoHideControls();
                showPlayerSettingsSheet();
                }
        }));

        FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        tlp.gravity = Gravity.TOP;
        controlsOverlay.addView(top, tlp);

        // Center flagship frosted-glass transport controls
        LinearLayout center = new LinearLayout(this);
        center.setOrientation(LinearLayout.HORIZONTAL);
        center.setGravity(Gravity.CENTER);

        center.addView(circleIconControl(R.drawable.ic_skip_prev, 22, 46, 0x7A101016, new Runnable() {
        @Override
        public void run() {
                if (!locked) {
                    scheduleAutoHideControls();
                    engine.playPrevious();
                    showGestureBadge("Previous");
                }
                }
        }));

        FrameLayout ppWrap = new FrameLayout(this);
        ppWrap.setBackground(UiKit.circle(0xA6101016, UiKit.dp(this, 1), 0x33FFFFFF));
        LinearLayout.LayoutParams pplp = new LinearLayout.LayoutParams(UiKit.dp(this, 60), UiKit.dp(this, 60));
        pplp.setMargins(UiKit.dp(this, 28), 0, UiKit.dp(this, 28), 0);
        ppWrap.setLayoutParams(pplp);
        playPauseIcon = UiKit.iconView(this, R.drawable.ic_pause, 26, 0xFFFFFFFF);
        FrameLayout.LayoutParams ppIconLp = new FrameLayout.LayoutParams(UiKit.dp(this, 26), UiKit.dp(this, 26));
        ppIconLp.gravity = Gravity.CENTER;
        ppWrap.addView(playPauseIcon, ppIconLp);
        ppWrap.setOnClickListener(new View.OnClickListener() {
        @Override
            public void onClick(View v) {
                if (!locked) {
                    engine.togglePlayPause();
                    boolean playingNow = engine.isPlaying();
                    playPauseIcon.setImageResource(playingNow ? R.drawable.ic_pause : R.drawable.ic_play);
                    if (playingNow) scheduleAutoHideControls();
                    else uiHandler.removeCallbacks(autoHideControlsRunnable);
                }
                }
                });
        center.addView(ppWrap);

        center.addView(circleIconControl(R.drawable.ic_skip_next, 22, 46, 0x7A101016, new Runnable() {
        @Override
        public void run() {
                if (!locked) {
                    scheduleAutoHideControls();
                    if (engine.playNextInQueue()) {
                        showGestureBadge("Next video");
        } else {
                        showGestureBadge("No next video");
                }
                }
                }
        }));

        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        clp.gravity = Gravity.CENTER;
        controlsOverlay.addView(center, clp);

        // Cinematic bottom gradient scrim
        GradientDrawable bottomScrim = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x00000000, 0x70000000, 0xDC000000});
        LinearLayout bottom = new LinearLayout(this);
        bottom.setBackground(bottomScrim);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 18), UiKit.dp(this, 14), UiKit.dp(this, 8));

        LinearLayout infoRow = new LinearLayout(this);
        infoRow.setOrientation(LinearLayout.HORIZONTAL);
        infoRow.setGravity(Gravity.CENTER_VERTICAL);

        timeLabel = UiKit.label(this, "0:00 / 0:00", 12f, 0xFFFFFFFF, UiKit.fontSemiBold(this));
        timeLabel.setShadowLayer(3f, 0f, 1f, 0x88000000);
        infoRow.addView(timeLabel);

        View sp2 = new View(this);
        sp2.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
        infoRow.addView(sp2);

        aspectBadge = UiKit.label(this, "FIT", 10.5f, 0xFFFFFFFF, UiKit.fontBold(this));
        updateAspectBadgeText();
        aspectBadge.setBackground(UiKit.roundedRect(0x7A101016, UiKit.dp(this, 8), UiKit.dp(this, 1), 0x33FFFFFF));
        aspectBadge.setPadding(UiKit.dp(this, 9), UiKit.dp(this, 4), UiKit.dp(this, 9), UiKit.dp(this, 4));
        aspectBadge.setOnClickListener(new View.OnClickListener() {
        @Override
            public void onClick(View v) {
                    scheduleAutoHideControls();
                showAspectRatioSheet();
                }
                });
        LinearLayout.LayoutParams ablp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        ablp.setMarginEnd(UiKit.dp(this, 7));
        infoRow.addView(aspectBadge, ablp);

        qualityBadge = UiKit.label(this, "AUTO", 10.5f, 0xFFFFFFFF, UiKit.fontBold(this));
        qualityBadge.setBackground(UiKit.roundedRect(0x7A101016, UiKit.dp(this, 8), UiKit.dp(this, 1), 0x33FFFFFF));
        qualityBadge.setPadding(UiKit.dp(this, 9), UiKit.dp(this, 4), UiKit.dp(this, 9), UiKit.dp(this, 4));
        qualityBadge.setOnClickListener(new View.OnClickListener() {
        @Override
            public void onClick(View v) {
                    scheduleAutoHideControls();
                showQualitySheet();
                }
                });
        LinearLayout.LayoutParams qblp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        qblp.setMarginEnd(UiKit.dp(this, 7));
        infoRow.addView(qualityBadge, qblp);

        infoRow.addView(UiKit.iconButton(this, R.drawable.ic_fullscreen, 18, 36, 0xFFFFFFFF, new Runnable() {
        @Override
        public void run() {
                    scheduleAutoHideControls();
                toggleFullscreen();
                }
        }));
        bottom.addView(infoRow);

        seekBar = new ChapterSeekBarView(this);
        seekBar.setAccentColor(ThemeManager.accent(this));
        seekBar.setOnSeekListener(new ChapterSeekBarView.OnSeekListener() {
        @Override
            public void onSeekTo(long posMs) {
                engine.seekTo(posMs);
                    scheduleAutoHideControls();
                }
                });
        bottom.addView(seekBar, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, UiKit.dp(this, 26)));

        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        blp.gravity = Gravity.BOTTOM;
        controlsOverlay.addView(bottom, blp);
                }

    private FrameLayout circleIconControl(int iconRes, int iconDp, int circleDp, int bgColor, final Runnable onClick) {
        FrameLayout wrap = new FrameLayout(this);
        wrap.setBackground(UiKit.circle(bgColor, UiKit.dp(this, 1), 0x2EFFFFFF));
        wrap.setLayoutParams(new LinearLayout.LayoutParams(UiKit.dp(this, circleDp), UiKit.dp(this, circleDp)));
        ImageView iv = UiKit.iconView(this, iconRes, iconDp, 0xFFFFFFFF);
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(UiKit.dp(this, iconDp), UiKit.dp(this, iconDp));
        ilp.gravity = Gravity.CENTER;
        wrap.addView(iv, ilp);
        wrap.setOnClickListener(new View.OnClickListener() {
        @Override
            public void onClick(View v) {
                if (onClick != null) onClick.run();
                }
                });
        return wrap;
                }

/**
     * Fixed 2x speed gesture:
     * Always consumes ACTION_DOWN (returns true) so ACTION_UP / ACTION_CANCEL are guaranteed
     * to fire and restore normal playback speed cleanly without hanging.
 */
    private void attachGestureLayer() {
        final AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        final ScaleGestureDetector scaleDetector = new ScaleGestureDetector(this,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
        @Override
                    public boolean onScale(ScaleGestureDetector d) {
                        if (locked) return false;
                        float nextScale = Math.max(1.0f, Math.min(2.5f, videoZoomScale * d.getScaleFactor()));
                        if (Math.abs(nextScale - videoZoomScale) > 0.005f) {
                            boolean crossedReset = (videoZoomScale > 1.04f && nextScale <= 1.04f);
                            videoZoomScale = nextScale;
                            if (videoZoomScale <= 1.03f) {
                                videoZoomScale = 1.0f;
                                aspectMode = ASPECT_FIT;
        updateAspectBadgeText();
                                surfaceView.setScaleX(1.0f);
                                surfaceView.setScaleY(1.0f);
                                saveAspectPrefs();
                                showGestureBadge("Original Fit");
                                if (crossedReset) videoStage.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        } else {
        surfaceView.setScaleX(videoZoomScale);
        surfaceView.setScaleY(videoZoomScale);
                                String lbl = String.format(java.util.Locale.US, "%.1fx", videoZoomScale);
                                aspectBadge.setText(lbl);
                                saveAspectPrefs();
                                showGestureBadge("Zoom " + lbl);
                }
                    return true;
                }
                        return false;
                }
                });

        final GestureDetector detector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
        @Override
            public boolean onDown(MotionEvent e) {
                    return true;
                }

        @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                if (locked) {
                    flashUnlockPill();
                } else if (controlsVisible) {
                    hideControls();
        } else {
        showControls(true);
                }
                    return true;
                }

        @Override
            public boolean onDoubleTap(MotionEvent e) {
                if (locked) {
                    flashUnlockPill();
                    return true;
                }
                boolean right = e.getX() > videoStage.getWidth() * 0.5f;
                long now = System.currentTimeMillis();
                if (now - lastTapSeekMs < 750L && right == lastSeekRight) {
                    accumSeekSec += 10;
        } else {
                    accumSeekSec = 10;
                }
                lastSeekRight = right;
                lastTapSeekMs = now;
                engine.seekBy(right ? 10000L : -10000L);
                videoStage.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                showSeekRipple(right, accumSeekSec);
                    return true;
                }

        @Override
            public void onLongPress(MotionEvent e) {
                if (locked || activeGesture != GESTURE_NONE || holding2x) return;
                savedSpeedBefore2x = engine.getSpeed();
                holding2x = true;
                engine.setSpeed(2.0f);
                videoStage.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                uiHandler.removeCallbacks(hideGestureBadge);
                gestureBadge.setText("2.0x speed");
                gestureBadge.setAlpha(0f);
                gestureBadge.setVisibility(View.VISIBLE);
                gestureBadge.animate().alpha(1f).setDuration(140).start();
                }
                });

        videoStage.setOnTouchListener(new View.OnTouchListener() {
        @Override
            public boolean onTouch(View v, MotionEvent event) {
                int action = event.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    touchStartX = event.getX();
                    touchStartY = event.getY();
                    activeGesture = GESTURE_NONE;
                    swipingSide = false;
                    seekTargetPosMs = -1L;
                    seekStartPosMs = engine.getPositionMs();
                    float curB = getWindow().getAttributes().screenBrightness;
                    startBrightness = curB < 0 ? 0.5f : curB;
                    if (am != null) {
                        startVolume = am.getStreamVolume(AudioManager.STREAM_MUSIC);
                        maxVolume = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                }
                    detector.onTouchEvent(event);
                    return true;
                }

                scaleDetector.onTouchEvent(event);
                if (event.getPointerCount() >= 2) {
                    activeGesture = GESTURE_NONE;
                    return true;
                }
                    detector.onTouchEvent(event);

                if (action == MotionEvent.ACTION_MOVE && !locked && !holding2x) {
                    float dx = event.getX() - touchStartX;
                    float dy = touchStartY - event.getY(); // positive = swipe UP
                    float absDx = Math.abs(dx);
                    float absDy = Math.abs(dy);
                    int stageW = Math.max(1, videoStage.getWidth());
                    int stageH = Math.max(1, videoStage.getHeight());

                    if (activeGesture == GESTURE_CONSUMED) {
                    return true;
                }
                    if (activeGesture == GESTURE_NONE && (System.currentTimeMillis() - lastFullscreenToggleMs) >= 450L) {
                        if (absDx > UiKit.dp(PlayerActivity.this, 22) && absDx > absDy * 1.35f) {
                            activeGesture = GESTURE_SEEK_H;
                            swipingSide = true;
                        } else if (absDy > UiKit.dp(PlayerActivity.this, 22) && absDy > absDx * 1.35f) {
                            if (!isFullscreen) {
                                // Portrait mode: brightness & volume disabled; vertical swipe anywhere minimizes or enters fullscreen
                                activeGesture = GESTURE_CENTER_V;
                            swipingSide = true;
        } else {
                                // Fullscreen mode: when controls are visible, disable brightness & volume drags!
                                float xFrac = touchStartX / stageW;
                                if (!controlsVisible && xFrac < 0.34f) {
                                    activeGesture = GESTURE_BRIGHTNESS;
                            swipingSide = true;
                                } else if (!controlsVisible && xFrac > 0.66f) {
                                    activeGesture = GESTURE_VOLUME;
                            swipingSide = true;
                                } else if (xFrac >= 0.34f && xFrac <= 0.66f) {
                                activeGesture = GESTURE_CENTER_V;
                            swipingSide = true;
                }
                }
                }
                }

                    if (activeGesture == GESTURE_BRIGHTNESS) {
                        float delta = dy / Math.max(1f, stageH * 0.78f);
                        float nb = Math.max(0.05f, Math.min(1.0f, startBrightness + delta));
            WindowManager.LayoutParams lp = getWindow().getAttributes();
                        lp.screenBrightness = nb;
                getWindow().setAttributes(lp);
                        saveBrightnessPref(nb);
                        showSideBar(true, Math.round(nb * 100));
                    } else if (activeGesture == GESTURE_VOLUME && am != null && maxVolume > 0) {
                        float delta = dy / Math.max(1f, stageH * 0.78f);
                        int nv = Math.max(0, Math.min(maxVolume, Math.round(startVolume + delta * maxVolume)));
                        am.setStreamVolume(AudioManager.STREAM_MUSIC, nv, 0);
                        showSideBar(false, Math.round((nv * 100f) / maxVolume));
                    } else if (activeGesture == GESTURE_SEEK_H) {
                long dur = engine.getDurationMs();
                        if (dur > 0) {
                            long deltaMs = (long) ((dx / stageW) * 90_000L);
                            seekTargetPosMs = Math.max(0L, Math.min(dur, seekStartPosMs + deltaMs));
                            long diffSec = (seekTargetPosMs - seekStartPosMs) / 1000L;
                            String sign = diffSec >= 0 ? "+" : "-";
                            showGestureBadge(sign + Math.abs(diffSec) + "s  \u00B7  "
                                    + UiKit.formatDuration(seekTargetPosMs / 1000L)
                        + " / " + UiKit.formatDuration(dur / 1000L));
                }
                    } else if (activeGesture == GESTURE_CENTER_V) {
                        if (dy > UiKit.dp(PlayerActivity.this, 48) && !isFullscreen) {
                            activeGesture = GESTURE_CONSUMED;
                            lastFullscreenToggleMs = System.currentTimeMillis();
                videoStage.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                toggleFullscreen();
                        } else if (dy < -UiKit.dp(PlayerActivity.this, 48)) {
                            activeGesture = GESTURE_CONSUMED;
                            lastFullscreenToggleMs = System.currentTimeMillis();
                videoStage.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                            if (isFullscreen) {
                toggleFullscreen();
        } else {
                                finish();
                                AnimKit.transitionPlayerClose(PlayerActivity.this);
                }
                }
                }
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    if (activeGesture == GESTURE_SEEK_H && seekTargetPosMs >= 0L) {
                        engine.seekTo(seekTargetPosMs);
                    seekTargetPosMs = -1L;
                }
                    if (holding2x) {
                        holding2x = false;
                        engine.setSpeed(savedSpeedBefore2x);
        gestureBadge.setVisibility(View.GONE);
                }
                    activeGesture = GESTURE_NONE;
                    swipingSide = false;
                }
                    return true;
                }
                });
                }

    private void showSeekRipple(boolean right, int totalSec) {
        if (seekBurstOverlay == null && videoStage != null) {
            seekBurstOverlay = new FlowMotionViews.SeekBurstOverlayView(this);
            videoStage.addView(seekBurstOverlay, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        }
        if (leftSeekRipple != null) leftSeekRipple.setVisibility(View.GONE);
        if (rightSeekRipple != null) rightSeekRipple.setVisibility(View.GONE);
        if (seekBurstOverlay != null) {
            seekBurstOverlay.trigger(right, totalSec);
        }
        uiHandler.removeCallbacks(hideSeekRipple);
        uiHandler.postDelayed(hideSeekRipple, 720);
                }

    private final Runnable hideSeekRipple = new Runnable() {
        @Override
        public void run() {
            if (leftSeekRipple != null) leftSeekRipple.setVisibility(View.GONE);
            if (rightSeekRipple != null) rightSeekRipple.setVisibility(View.GONE);
            accumSeekSec = 0;
                }
    };

    private void showSideBar(boolean isBrightness, int pct) {
        int clamped = Math.max(0, Math.min(100, pct));
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) sideBarOverlay.getLayoutParams();
        lp.gravity = Gravity.CENTER_VERTICAL | (isBrightness ? Gravity.END : Gravity.START);
        lp.leftMargin = isBrightness ? 0 : UiKit.dp(this, 22);
        lp.rightMargin = isBrightness ? UiKit.dp(this, 22) : 0;
        sideBarOverlay.setLayoutParams(lp);

        sideBarIcon.setImageResource(isBrightness ? R.drawable.ic_sun : R.drawable.ic_audio);
        sideBarLabel.setText(clamped + "%");
        int trackH = UiKit.dp(this, 88);
        int fillH = Math.max(UiKit.dp(this, 4), (trackH * clamped) / 100);
        FrameLayout.LayoutParams flp = (FrameLayout.LayoutParams) sideBarFill.getLayoutParams();
        flp.height = fillH;
        sideBarFill.setLayoutParams(flp);

        sideBarOverlay.setVisibility(View.VISIBLE);
        uiHandler.removeCallbacks(hideSideBar);
        uiHandler.postDelayed(hideSideBar, 950);
                }

    private final Runnable hideSideBar = new Runnable() {
        @Override
        public void run() {
            if (sideBarOverlay != null) sideBarOverlay.setVisibility(View.GONE);
                }
    };

    private void showGestureBadge(String txt) {
        gestureBadge.setText(txt);
        gestureBadge.setAlpha(1f);
                gestureBadge.setVisibility(View.VISIBLE);
                uiHandler.removeCallbacks(hideGestureBadge);
        uiHandler.postDelayed(hideGestureBadge, 1200);
                }

    private final Runnable hideGestureBadge = new Runnable() {
        @Override
        public void run() {
        gestureBadge.setVisibility(View.GONE);
                }
    };

    private final Runnable autoHideControlsRunnable = new Runnable() {
        @Override
        public void run() {
            if (!controlsVisible || locked || engine == null) return;
            if (engine.isPlaying()) {
                    hideControls();
            } else if (engine.isBuffering()) {
                uiHandler.postDelayed(this, 1200);
                }
                }
    };

    private void showControls(boolean autoHide) {
        controlsVisible = true;
                updateAudioOnlyOverlay();
        if (controlsOverlay != null) {
            controlsOverlay.animate().cancel();
            controlsOverlay.setVisibility(View.VISIBLE);
            controlsOverlay.animate().alpha(1f).setDuration(180).start();
                }
        if (autoHide) {
                    scheduleAutoHideControls();
        } else {
            uiHandler.removeCallbacks(autoHideControlsRunnable);
                }
                }

    private void hideControls() {
        controlsVisible = false;
            uiHandler.removeCallbacks(autoHideControlsRunnable);
        if (controlsOverlay != null) {
            controlsOverlay.animate().cancel();
            controlsOverlay.animate().alpha(0f).setDuration(200).withEndAction(new Runnable() {
        @Override
        public void run() {
                    if (!controlsVisible && controlsOverlay != null) {
                        controlsOverlay.setVisibility(View.GONE);
                updateAudioOnlyOverlay();
                }
                }
                }).start();
        } else {
                updateAudioOnlyOverlay();
                }
                }

    private void scheduleAutoHideControls() {
            uiHandler.removeCallbacks(autoHideControlsRunnable);
        if (controlsVisible && !locked) {
            uiHandler.postDelayed(autoHideControlsRunnable, 2800);
                }
                }

    private void handleIntent(Intent intent) {
        if (intent == null) return;
        engine.setMusicSession(false);
        KaiTubeModels.DownloadItem localDl =
                (KaiTubeModels.DownloadItem) intent.getSerializableExtra(EXTRA_LOCAL_DOWNLOAD);
        if (localDl != null) {
            engine.setAudioOnlyFlagOnly(localDl.audioOnly);
            KaiTubeModels.VideoItem vi = new KaiTubeModels.VideoItem();
            vi.id = localDl.videoId;
            vi.url = localDl.videoUrl;
            vi.title = localDl.title;
            vi.channelName = localDl.channelName;
            vi.thumbnailUrl = localDl.thumbnailUrl;
            vi.durationSec = localDl.durationSec;
            videoItem = vi;
            qualityBadge.setText(localDl.qualityLabel + " OFFLINE");
            long savedLocalPos = KaiTubeDb.get(this).getResumePositionMs(localDl.videoId);
            long localDurMs = localDl.durationSec * 1000L;
            if (savedLocalPos < 5000L || (localDurMs > 15000L && savedLocalPos > localDurMs - 10000L)) {
                savedLocalPos = 0L;
                }
            engine.playLocalFile(localDl, savedLocalPos);
            renderBasicWatchPage(vi, "Playing offline file: " + localDl.localPath);
            return;
                }

        KaiTubeModels.VideoItem vi = (KaiTubeModels.VideoItem) intent.getSerializableExtra(EXTRA_VIDEO);
        if (vi != null) {
            KaiTubeModels.VideoItem activeVid = engine.getCurrentVideo();
            KaiTubeModels.StreamDetails activeDet = engine.getCurrentDetails();
            if (activeVid != null && activeVid.id != null && activeVid.id.equals(vi.id) && activeDet != null) {
                // Already playing this exact video (e.g. tapped Mini-Player or Notification): resume seamlessly!
                videoItem = activeVid;
                streamDetails = activeDet;
                seekBar.setChapters(activeDet.chapters);
                KaiTubeModels.StreamFormat cf = engine.getCurrentFormat();
                if (cf != null) qualityBadge.setText(cf.label.toUpperCase());
        engine.attachSurfaceView(surfaceView);
                renderFullWatchPage(activeDet);
                    scheduleAutoHideControls();
            return;
                }
            // Fresh YouTube video playback always starts in normal video mode (never stuck in Music audio-only)
            engine.setAudioOnlyFlagOnly(false);
            updateAudioOnlyOverlay();
            videoItem = vi;
            KaiTubeModels.StreamDetails cachedDet = YouTubeRepository.getCachedStreamDetails(vi.url);
            if (cachedDet != null && !cachedDet.formats.isEmpty()) {
                streamDetails = cachedDet;
                videoItem = cachedDet.video;
                subtitleCues.clear();
                if (subtitleOverlay != null) subtitleOverlay.setVisibility(View.GONE);
                seekBar.setChapters(cachedDet.chapters);
        engine.attachSurfaceView(surfaceView);
                KaiTubeModels.StreamFormat best = pickDefaultFormat(cachedDet);
            if (best != null) {
                qualityBadge.setText(best.label.toUpperCase());
                    long savedPos = KaiTubeDb.get(PlayerActivity.this).getResumePositionMs(cachedDet.video.id);
                    long durMs = cachedDet.video.durationSec * 1000L;
                    if (savedPos < 5000L || (durMs > 15000L && savedPos > durMs - 10000L)) savedPos = 0L;
                    engine.playStream(cachedDet, best, savedPos);
                    scheduleAutoHideControls();
                }
                final KaiTubeModels.StreamDetails detRef = cachedDet;
                uiHandler.postDelayed(new Runnable() {
        @Override
        public void run() {
                        if (!isFinishing()) renderFullWatchPage(detRef);
                }
                }, 240L);
                uiHandler.postDelayed(new Runnable() {
        @Override
        public void run() {
                        YouTubeRepository.resumePrefetchAfterActiveLoad();
                }
                }, 2200L);
                scheduleDelayedRelatedPrefetch(cachedDet.related);
                RecommendationEngine.harvestRelatedPool(PlayerActivity.this, cachedDet.related);
            return;
                }
        engine.attachSurfaceView(surfaceView);
            renderBasicWatchPage(vi, "Loading streams...");
            loadStreams(vi.url);
            return;
                }
        // Opened from notification tap without extras: attach to currently playing video!
        if (intent.getAction() == null && engine.getCurrentVideo() != null && engine.getCurrentDetails() != null) {
            videoItem = engine.getCurrentVideo();
            streamDetails = engine.getCurrentDetails();
            seekBar.setChapters(streamDetails.chapters);
                KaiTubeModels.StreamFormat cf = engine.getCurrentFormat();
                if (cf != null) qualityBadge.setText(cf.label.toUpperCase());
        engine.attachSurfaceView(surfaceView);
            renderFullWatchPage(streamDetails);
            return;
                }

        // Handle Share-to-KaiTube (ACTION_SEND) or direct YouTube links (ACTION_VIEW)
        String sharedUrl = null;
        if (Intent.ACTION_SEND.equals(intent.getAction())) {
            String txt = intent.getStringExtra(Intent.EXTRA_TEXT);
            if (txt != null) {
                Matcher m = Pattern.compile("https?://(?:www\\.|m\\.)?(?:youtube\\.com/watch\\?[^\\s]+|youtu\\.be/[^\\s]+|youtube\\.com/shorts/[^\\s]+)").matcher(txt);
                if (m.find()) sharedUrl = m.group(0);
                }
        } else if (Intent.ACTION_VIEW.equals(intent.getAction()) && intent.getData() != null) {
            sharedUrl = intent.getData().toString();
                }
        if (sharedUrl != null && !sharedUrl.isEmpty()) {
            engine.setAudioOnlyFlagOnly(false);
            updateAudioOnlyOverlay();
            KaiTubeModels.VideoItem ext = new KaiTubeModels.VideoItem();
            ext.url = sharedUrl;
            ext.id = YouTubeRepository.extractId(sharedUrl);
            ext.title = "Opening shared video...";
            videoItem = ext;
            renderBasicWatchPage(ext, "Loading streams...");
            loadStreams(sharedUrl);
                }
                }

    private void scheduleDelayedRelatedPrefetch(final List<KaiTubeModels.VideoItem> related) {
                    if (pendingRelatedPrefetch != null) uiHandler.removeCallbacks(pendingRelatedPrefetch);
        if (related == null || related.isEmpty()) return;
                    pendingRelatedPrefetch = new Runnable() {
        @Override
        public void run() {
                if (!isFinishing()) {
                    YouTubeRepository.prefetchViewport(related);
                }
                }
    };
        // Wait 4.5s so active video fills its initial buffer with 100% uncontested bandwidth!
        uiHandler.postDelayed(pendingRelatedPrefetch, 2500L);
                }

    private void loadStreams(final String videoUrl) {
        // Pause background prefetch so 100% network bandwidth goes to the tapped video
        YouTubeRepository.pausePrefetchForActiveLoad(6000L);
        // Single coalesced stream resolution path (joins ACTION_DOWN / viewport prefetch in 0ms,
        // plays verified WebM VP9 + Opus streams cleanly ONCE with zero 403 retry spin or double-play pause).
        YouTubeRepository.fetchVideoDetails(videoUrl, new YouTubeRepository.Callback<KaiTubeModels.StreamDetails>() {
        @Override
            public void onSuccess(KaiTubeModels.StreamDetails details) {
                if (isFinishing()) return;
                if (videoItem != null && videoItem.url != null && !videoUrl.equals(videoItem.url)) return;
                        streamDetails = details;
                        videoItem = details.video;
                subtitleCues.clear();
                if (subtitleOverlay != null) subtitleOverlay.setVisibility(View.GONE);
                seekBar.setChapters(details.chapters);
                KaiTubeModels.StreamFormat best = pickDefaultFormat(details);
            if (best != null) {
                qualityBadge.setText(best.label.toUpperCase());
                    long savedPos = KaiTubeDb.get(PlayerActivity.this).getResumePositionMs(details.video.id);
                    long durMs = details.video.durationSec * 1000L;
                    if (savedPos < 5000L || (durMs > 15000L && savedPos > durMs - 10000L)) {
                        savedPos = 0L;
                }
                    engine.playStream(details, best, savedPos);
                    scheduleAutoHideControls();
        } else {
                    Toast.makeText(PlayerActivity.this, "No playable stream found", Toast.LENGTH_LONG).show();
                }
                final KaiTubeModels.StreamDetails detFinal = details;
                uiHandler.postDelayed(new Runnable() {
        @Override
        public void run() {
                        if (!isFinishing()) renderFullWatchPage(detFinal);
                }
                }, 240L);
                // Resume background prefetch 2.2s after playback starts so initial ExoPlayer burst stays uncontested
                uiHandler.postDelayed(new Runnable() {
        @Override
        public void run() {
                        YouTubeRepository.resumePrefetchAfterActiveLoad();
                }
                }, 2200L);
                scheduleDelayedRelatedPrefetch(details.related);
                RecommendationEngine.harvestRelatedPool(PlayerActivity.this, details.related);
                }

        @Override
            public void onError(final String message) {
                        YouTubeRepository.resumePrefetchAfterActiveLoad();
                if (isFinishing()) return;
                Toast.makeText(PlayerActivity.this, "Stream error: " + message, Toast.LENGTH_LONG).show();
                if (videoItem != null) {
                    renderBasicWatchPage(videoItem, "Could not load stream (" + message + "). Tap Retry or toggle Airplane Mode for 5s if your mobile IP was rate-limited.");
                    TextView retryBtn = UiKit.pillButton(PlayerActivity.this, "Retry stream", true);
                    LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                    rlp.setMargins(UiKit.dp(PlayerActivity.this, 14), UiKit.dp(PlayerActivity.this, 4), 0, 0);
                    retryBtn.setOnClickListener(new View.OnClickListener() {
        @Override
            public void onClick(View v) {
                            renderBasicWatchPage(videoItem, "Retrying streams...");
                            loadStreams(videoItem.url);
                }
                });
                    watchHeaderBox.addView(retryBtn, rlp);
                }
                }
                });
                }

    private KaiTubeModels.StreamFormat pickDefaultFormat(KaiTubeModels.StreamDetails details) {
        int prefH = ThemeManager.defaultQualityHeight(this);
        KaiTubeModels.StreamFormat bestUnderOrEqual = null;
        KaiTubeModels.StreamFormat lowestAbove = null;
        for (KaiTubeModels.StreamFormat f : details.formats) {
            if (f.audioOnly) continue;
            if (f.height <= prefH) {
                if (bestUnderOrEqual == null || f.height > bestUnderOrEqual.height) {
                    bestUnderOrEqual = f;
                }
        } else {
                if (lowestAbove == null || f.height < lowestAbove.height) {
                    lowestAbove = f;
                }
                }
                }
        if (bestUnderOrEqual != null) return bestUnderOrEqual;
        if (lowestAbove != null) return lowestAbove;
        return details.formats.isEmpty() ? null : details.formats.get(0);
                }

    private void renderBasicWatchPage(KaiTubeModels.VideoItem item, String status) {
        updateLandscapeTitle();
                updateAudioOnlyOverlay();
        if (bufferingSpinnerWrap != null) bufferingSpinnerWrap.setVisibility(View.VISIBLE);
        watchHeaderBox.removeAllViews();
        watchPageBody.removeAllViews();
        relatedListContainer = null;
        relatedPage = null;
        relatedSeenIds.clear();

        TextView title = UiKit.label(this, item.title, 16.5f,
                ThemeManager.textPrimary(this), UiKit.fontBold(this));
        title.setLineSpacing(UiKit.dp(this, 2), 1.0f);
        title.setPadding(UiKit.dp(this, 14), 0, UiKit.dp(this, 14), UiKit.dp(this, 6));
        watchHeaderBox.addView(title);

        // Flagship diagonal shimmer metadata skeleton while stream details resolve
        boolean isLight = ThemeManager.isLight(this);
        int baseCol = isLight ? 0xFFE6E6EC : 0xFF1A1A21;

        LinearLayout skCh = new LinearLayout(this);
        skCh.setOrientation(LinearLayout.HORIZONTAL);
        skCh.setGravity(Gravity.CENTER_VERTICAL);
        skCh.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 6), UiKit.dp(this, 14), UiKit.dp(this, 14));
        View skAv = new View(this);
        skAv.setBackground(new ShimmerDrawable(baseCol, UiKit.dp(this, 18), isLight));
        skCh.addView(skAv, new LinearLayout.LayoutParams(UiKit.dp(this, 36), UiKit.dp(this, 36)));

        LinearLayout skCol = new LinearLayout(this);
        skCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams sclp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        sclp.setMarginStart(UiKit.dp(this, 12));
        View skL1 = new View(this);
        skL1.setBackground(new ShimmerDrawable(baseCol, UiKit.dp(this, 4), isLight));
        skCol.addView(skL1, new LinearLayout.LayoutParams(UiKit.dp(this, 140), UiKit.dp(this, 14)));
        View skL2 = new View(this);
        skL2.setBackground(new ShimmerDrawable(baseCol, UiKit.dp(this, 4), isLight));
        LinearLayout.LayoutParams l2lp = new LinearLayout.LayoutParams(UiKit.dp(this, 90), UiKit.dp(this, 11));
        l2lp.topMargin = UiKit.dp(this, 6);
        skCol.addView(skL2, l2lp);
        skCh.addView(skCol, sclp);

        View skSub = new View(this);
        skSub.setBackground(new ShimmerDrawable(baseCol, UiKit.dp(this, 18), isLight));
        skCh.addView(skSub, new LinearLayout.LayoutParams(UiKit.dp(this, 92), UiKit.dp(this, 34)));
        watchHeaderBox.addView(skCh);

        LinearLayout skPills = new LinearLayout(this);
        skPills.setOrientation(LinearLayout.HORIZONTAL);
        skPills.setPadding(UiKit.dp(this, 14), 0, UiKit.dp(this, 14), UiKit.dp(this, 12));
        for (int pi = 0; pi < 4; pi++) {
            View spv = new View(this);
            spv.setBackground(new ShimmerDrawable(baseCol, UiKit.dp(this, 18), isLight));
            LinearLayout.LayoutParams splp = new LinearLayout.LayoutParams(UiKit.dp(this, 78), UiKit.dp(this, 34));
            splp.setMarginEnd(UiKit.dp(this, 8));
            skPills.addView(spv, splp);
                }
        watchHeaderBox.addView(skPills);
                }

    private void renderFullWatchPage(final KaiTubeModels.StreamDetails details) {
        updateLandscapeTitle();
                updateAudioOnlyOverlay();
        watchHeaderBox.removeAllViews();
        watchPageBody.removeAllViews();
        relatedSeenIds.clear();
        relatedSeenIds.add(details.video.id);
        relatedPage = details.relatedPage;
        final KaiTubeDb db = KaiTubeDb.get(this);
        currentVideoDownloadedInDb = false;
        for (KaiTubeModels.DownloadItem d : db.getDownloads()) {
            if (details.video.id.equals(d.videoId) && d.status == KaiTubeModels.DownloadItem.STATUS_COMPLETED) {
                currentVideoDownloadedInDb = true;
                break;
                }
                }

        LinearLayout titleMetaBox = new LinearLayout(this);
        titleMetaBox.setOrientation(LinearLayout.VERTICAL);
        titleMetaBox.setPadding(UiKit.dp(this, 14), 0, UiKit.dp(this, 14), UiKit.dp(this, 12));

        TextView title = UiKit.label(this, details.video.title, 16.5f,
                ThemeManager.textPrimary(this), UiKit.fontBold(this));
        title.setLineSpacing(UiKit.dp(this, 2), 1.0f);
        title.setPadding(0, 0, 0, UiKit.dp(this, 5));
        titleMetaBox.addView(title);

        SpannableStringBuilder metaSb = new SpannableStringBuilder();
        String baseMeta = details.video.metaLine();
        if (baseMeta != null && !baseMeta.isEmpty()) {
            metaSb.append(baseMeta).append("  ");
                }
        int moreStart = metaSb.length();
        metaSb.append("...more");
        metaSb.setSpan(new ForegroundColorSpan(ThemeManager.textPrimary(this)),
                moreStart, metaSb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        metaSb.setSpan(new StyleSpan(android.graphics.Typeface.BOLD),
                moreStart, metaSb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

        TextView meta = new TextView(this);
        meta.setText(metaSb);
        meta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        meta.setTextColor(ThemeManager.textMuted(this));
        meta.setTypeface(UiKit.fontRegular(this));
        titleMetaBox.addView(meta);

        titleMetaBox.setOnClickListener(new View.OnClickListener() {
        @Override
            public void onClick(View v) {
                showDescriptionSheet(details);
                }
                });
        watchHeaderBox.addView(titleMetaBox);

        // Channel bar + Subscribe pill
        LinearLayout chBar = new LinearLayout(this);
        chBar.setOrientation(LinearLayout.HORIZONTAL);
        chBar.setGravity(Gravity.CENTER_VERTICAL);
        chBar.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 2), UiKit.dp(this, 14), UiKit.dp(this, 14));
        chBar.addView(UiKit.channelAvatarView(this, details.video.channelName, details.video.channelAvatarUrl, 36));

        LinearLayout chInfo = new LinearLayout(this);
        chInfo.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams cilp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        cilp.setMarginStart(UiKit.dp(this, 11));
        chInfo.setLayoutParams(cilp);
        chInfo.addView(UiKit.label(this, details.video.channelName, 14f,
                ThemeManager.textPrimary(this), UiKit.fontSemiBold(this)));
        if (details.subscriberCount > 0) {
            TextView subCount = UiKit.label(this,
                    UiKit.formatViews(details.subscriberCount).replace("views", "subscribers"),
                    11.5f, ThemeManager.textMuted(this), UiKit.fontRegular(this));
            subCount.setPadding(0, UiKit.dp(this, 2), 0, 0);
            chInfo.addView(subCount);
                }
        chInfo.setOnClickListener(new View.OnClickListener() {
        @Override
            public void onClick(View v) {
                VideoCardBuilder.openChannel(PlayerActivity.this,
                        details.video.channelUrl, details.video.channelName);
                }
                });
        chBar.addView(chInfo);

        final boolean[] subbed = {db.isSubscribed(details.video.channelUrl)};
        final TextView subBtn = UiKit.label(this, subbed[0] ? "Subscribed" : "Subscribe", 12.5f,
                subbed[0] ? ThemeManager.textPrimary(this) : ThemeManager.chipActiveText(this),
                UiKit.fontBold(this));
        subBtn.setBackground(UiKit.roundedRect(
                subbed[0] ? ThemeManager.surface2Color(this) : ThemeManager.chipActiveBg(this),
                UiKit.dp(this, 18), 0, 0));
        subBtn.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 9), UiKit.dp(this, 16), UiKit.dp(this, 9));
        subBtn.setOnClickListener(new View.OnClickListener() {
        @Override
            public void onClick(View v) {
                subbed[0] = !subbed[0];
                db.setSubscribed(details.video.channelUrl, details.video.channelName, details.video.channelAvatarUrl, subbed[0]);
                subBtn.setText(subbed[0] ? "Subscribed" : "Subscribe");
                subBtn.setTextColor(subbed[0] ? ThemeManager.textPrimary(PlayerActivity.this)
                        : ThemeManager.chipActiveText(PlayerActivity.this));
        subBtn.setBackground(UiKit.roundedRect(
                        subbed[0] ? ThemeManager.surface2Color(PlayerActivity.this)
                                : ThemeManager.chipActiveBg(PlayerActivity.this),
                        UiKit.dp(PlayerActivity.this, 18), 0, 0));
                }
                });
        chBar.addView(subBtn);
        watchHeaderBox.addView(chBar);

        // Action Pills Row
        HorizontalScrollView actScroll = new HorizontalScrollView(this);
        actScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setPadding(UiKit.dp(this, 14), 0, UiKit.dp(this, 14), UiKit.dp(this, 14));

        final String likeTxt = details.likeCount > 0
                ? UiKit.formatViews(details.likeCount).replace(" views", "") : "Like";
        final boolean[] isLiked = {db.isVideoLiked(details.video.id)};
        final LinearLayout[] likePillHolder = {null};
        likePillHolder[0] = UiKit.actionPill(this, R.drawable.ic_like, likeTxt, isLiked[0], new Runnable() {
        @Override
        public void run() {
                isLiked[0] = db.toggleLikeVideo(details.video);
                int idx = actions.indexOfChild(likePillHolder[0]);
                if (idx >= 0) {
                    actions.removeViewAt(idx);
                    LinearLayout updated = UiKit.actionPill(PlayerActivity.this, R.drawable.ic_like, likeTxt, isLiked[0], null);
                    updated.setOnClickListener(new View.OnClickListener() {
        @Override
            public void onClick(View v) {
                            likePillHolder[0].performClick();
                }
                });
                    // Rebind directly to toggle again cleanly
                    final LinearLayout nextPill = UiKit.actionPill(PlayerActivity.this, R.drawable.ic_like,
                            isLiked[0] ? "Liked" : likeTxt, isLiked[0], new Runnable() {
        @Override
        public void run() {
                isLiked[0] = db.toggleLikeVideo(details.video);
                                    Toast.makeText(PlayerActivity.this,
                                            isLiked[0] ? "Added to Liked Videos" : "Removed from Liked Videos",
                                            Toast.LENGTH_SHORT).show();
                        renderFullWatchPage(details);
                }
                });
                    likePillHolder[0] = nextPill;
                    actions.addView(nextPill, idx);
                }
                                    Toast.makeText(PlayerActivity.this,
                                            isLiked[0] ? "Added to Liked Videos" : "Removed from Liked Videos",
                                            Toast.LENGTH_SHORT).show();
                }
                });
        actions.addView(likePillHolder[0]);
        LinearLayout dlPill = UiKit.actionPill(this, R.drawable.ic_download, "Download", false, new Runnable() {
        @Override
        public void run() {
                showDownloadSheet(details);
                }
                });
        downloadPillIcon = (dlPill.getChildCount() > 0 && dlPill.getChildAt(0) instanceof ImageView)
                ? (ImageView) dlPill.getChildAt(0) : null;
        downloadPillText = (dlPill.getChildCount() > 1 && dlPill.getChildAt(1) instanceof TextView)
                ? (TextView) dlPill.getChildAt(1) : null;
        actions.addView(dlPill);
                updateDownloadPillState();
        actions.addView(UiKit.actionPill(this, R.drawable.ic_bookmark, "Save", false, new Runnable() {
        @Override
        public void run() {
                showSavePlaylistSheet(details.video);
                }
        }));
        actions.addView(UiKit.actionPill(this, R.drawable.ic_audio, "Audio", false, new Runnable() {
        @Override
        public void run() {
                showAudioTrackSheet();
                }
        }));
        actions.addView(UiKit.actionPill(this, R.drawable.ic_share, "Share", false, new Runnable() {
        @Override
        public void run() {
                Intent share = new Intent(Intent.ACTION_SEND);
                share.setType("text/plain");
                share.putExtra(Intent.EXTRA_TEXT, details.video.title + "\n" + details.video.url);
                startActivity(Intent.createChooser(share, "Share video"));
                }
        }));
        actions.addView(UiKit.actionPill(this, R.drawable.ic_comment, "Comments", false, new Runnable() {
        @Override
        public void run() {
                showCommentsSheet(details.video.url);
                }
        }));
        actions.addView(UiKit.actionPill(this, R.drawable.ic_queue, "Queue", false, new Runnable() {
        @Override
        public void run() {
                showQueueSheet();
                }
        }));
        actScroll.addView(actions);
        watchHeaderBox.addView(actScroll);

        // Compact Comments preview card (replaces old description box; description moved to title ...more)
        final LinearLayout commentsCard = new LinearLayout(this);
        commentsCard.setOrientation(LinearLayout.VERTICAL);
        commentsCard.setBackground(UiKit.roundedRect(ThemeManager.surfaceColor(this),
                UiKit.dp(this, 14), 1, ThemeManager.lineColor(this)));
        commentsCard.setPadding(UiKit.dp(this, 13), UiKit.dp(this, 10), UiKit.dp(this, 13), UiKit.dp(this, 11));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        clp.setMargins(UiKit.dp(this, 14), 0, UiKit.dp(this, 14), UiKit.dp(this, 12));

        LinearLayout cHeader = new LinearLayout(this);
        cHeader.setOrientation(LinearLayout.HORIZONTAL);
        cHeader.setGravity(Gravity.CENTER_VERTICAL);
        TextView cTitle = UiKit.label(this, "Comments", 13f,
                ThemeManager.textPrimary(this), UiKit.fontSemiBold(this));
        cHeader.addView(cTitle);
        final TextView cCount = UiKit.label(this, "", 11.5f,
                ThemeManager.textMuted(this), UiKit.fontRegular(this));
        cCount.setPadding(UiKit.dp(this, 8), 0, 0, 0);
        cHeader.addView(cCount);
        commentsCard.addView(cHeader);

        final LinearLayout cPreviewRow = new LinearLayout(this);
        cPreviewRow.setOrientation(LinearLayout.HORIZONTAL);
        cPreviewRow.setGravity(Gravity.CENTER_VERTICAL);
        cPreviewRow.setPadding(0, UiKit.dp(this, 7), 0, 0);

        final FrameLayout cAvatarSlot = new FrameLayout(this);
        LinearLayout.LayoutParams avLp = new LinearLayout.LayoutParams(UiKit.dp(this, 24), UiKit.dp(this, 24));
        avLp.setMarginEnd(UiKit.dp(this, 9));
        cAvatarSlot.addView(UiKit.channelAvatarView(this, "C", "", 24));
        cPreviewRow.addView(cAvatarSlot, avLp);

        final TextView cPreviewTxt = UiKit.label(this, "Tap to view comments...", 12.2f,
                ThemeManager.textMuted(this), UiKit.fontRegular(this));
        cPreviewTxt.setMaxLines(2);
        cPreviewTxt.setEllipsize(TextUtils.TruncateAt.END);
        cPreviewTxt.setLineSpacing(UiKit.dp(this, 1.5f), 1.0f);
        cPreviewTxt.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        cPreviewRow.addView(cPreviewTxt);
        commentsCard.addView(cPreviewRow);

        commentsCard.setOnClickListener(new View.OnClickListener() {
        @Override
            public void onClick(View v) {
                showCommentsSheet(details.video.url);
                }
                });
        AnimKit.applyPressScale(commentsCard);
        watchHeaderBox.addView(commentsCard, clp);

        final String curVideoUrl = details.video.url;
                uiHandler.postDelayed(new Runnable() {
        @Override
        public void run() {
                if (isFinishing() || videoItem == null || !curVideoUrl.equals(videoItem.url)) return;
                YouTubeRepository.fetchCommentsPaged(curVideoUrl, new YouTubeRepository.Callback<KaiTubeModels.CommentPage>() {
        @Override
            public void onSuccess(KaiTubeModels.CommentPage page) {
                if (isFinishing() || page == null || page.items == null || page.items.isEmpty()) {
                    cPreviewTxt.setText("No comments yet");
            return;
                }
                cachedCommentsPage = page;
                cachedCommentsUrl = curVideoUrl;
                KaiTubeModels.CommentItem top = page.items.get(0);
                cCount.setText(page.items.size() + (page.nextPage != null ? "+" : ""));
                cAvatarSlot.removeAllViews();
                cAvatarSlot.addView(UiKit.channelAvatarView(PlayerActivity.this, top.author, "", 24));
                String cleaned = cleanHtmlText(top.text);
                cPreviewTxt.setText(cleaned.isEmpty() ? "Tap to view comments" : cleaned);
                cPreviewTxt.setTextColor(ThemeManager.textPrimary(PlayerActivity.this));
                }

        @Override
            public void onError(String message) {
                cPreviewTxt.setText("Tap to load comments");
                }
                });
                }
        }, 900L);

        // Chapters strip
        if (!details.chapters.isEmpty()) {
            watchPageBody.addView(UiKit.sectionHeader(this, "Chapters"));
            HorizontalScrollView chScroll = new HorizontalScrollView(this);
            chScroll.setHorizontalScrollBarEnabled(false);
            LinearLayout chRow = new LinearLayout(this);
            chRow.setOrientation(LinearLayout.HORIZONTAL);
            chRow.setPadding(UiKit.dp(this, 14), 0, UiKit.dp(this, 14), UiKit.dp(this, 10));
            for (final KaiTubeModels.ChapterItem c : details.chapters) {
                chRow.addView(UiKit.chip(this, UiKit.formatDuration(c.startSec) + "  " + c.title, false, new Runnable() {
        @Override
        public void run() {
                        engine.seekTo(c.startSec * 1000L);
                }
        }));
                }
            chScroll.addView(chRow);
            watchPageBody.addView(chScroll);
                }

        // Up Next related queue with endless scrolling
        watchHeaderBox.addView(UiKit.divider(this));
        watchPageBody.addView(UiKit.sectionHeader(this, "Up next"));
        relatedListContainer = new LinearLayout(this);
        relatedListContainer.setOrientation(LinearLayout.VERTICAL);
        watchPageBody.addView(relatedListContainer);

        relatedFooterSpinner = new ProgressBar(this);
        relatedFooterSpinner.setVisibility(View.GONE);
        LinearLayout.LayoutParams rflp = new LinearLayout.LayoutParams(UiKit.dp(this, 26), UiKit.dp(this, 26));
        rflp.gravity = Gravity.CENTER_HORIZONTAL;
        rflp.topMargin = UiKit.dp(this, 14);
        watchPageBody.addView(relatedFooterSpinner, rflp);

        for (KaiTubeModels.VideoItem rel : details.related) {
            if (relatedSeenIds.add(rel.id)) {
                View row = VideoCardBuilder.compactRow(this, rel, 0, relatedVideoActions);
                row.setTag(rel.id);
                relatedListContainer.addView(row);
            }
        }
                }

    private final VideoCardBuilder.VideoActions relatedVideoActions = new VideoCardBuilder.VideoActions() {
        @Override
        public void onPlay(KaiTubeModels.VideoItem item) {
            videoItem = item;
            watchPageScroll.scrollTo(0, 0);
            renderBasicWatchPage(item, "Loading streams...");
            loadStreams(item.url);
                }

        @Override
        public void onMore(final KaiTubeModels.VideoItem item) {
            DownloadPickerHelper.showVideoActionMenu(PlayerActivity.this, item, new Runnable() {
                @Override
                public void run() {
                    if (relatedListContainer == null || item == null || item.id == null) return;
                    for (int i = relatedListContainer.getChildCount() - 1; i >= 0; i--) {
                        final View child = relatedListContainer.getChildAt(i);
                        if (item.id.equals(child.getTag())) {
                            child.animate().alpha(0f).setDuration(160).withEndAction(new Runnable() {
                                @Override
                                public void run() {
                                    if (relatedListContainer != null) {
                                        relatedListContainer.removeView(child);
                                    }
                                }
                            }).start();
                        }
                    }
                }
            });
        }

        @Override
        public void onChannel(KaiTubeModels.VideoItem item) {
            VideoCardBuilder.openChannel(PlayerActivity.this, item.channelUrl, item.channelName);
                }
    };

    private void loadMoreRelatedVideos() {
                if (loadingMoreRelated || relatedPage == null || relatedListContainer == null) return;
        loadingMoreRelated = true;
        if (relatedFooterSpinner != null) relatedFooterSpinner.setVisibility(View.VISIBLE);

        String chName = videoItem != null ? videoItem.channelName : "";
        YouTubeRepository.fetchMoreRelated(relatedPage, chName, relatedSeenIds,
                new YouTubeRepository.Callback<KaiTubeModels.FeedPage>() {
        @Override
                    public void onSuccess(KaiTubeModels.FeedPage next) {
                        loadingMoreRelated = false;
                        if (relatedFooterSpinner != null) relatedFooterSpinner.setVisibility(View.GONE);
                        relatedPage = next;
                        if (relatedListContainer == null) return;
                        for (KaiTubeModels.VideoItem v : next.items) {
                            if (relatedSeenIds.add(v.id)) {
                                View row = VideoCardBuilder.compactRow(
                                        PlayerActivity.this, v, 0, relatedVideoActions);
                                row.setTag(v.id);
                                relatedListContainer.addView(row);
                            }
                        }
                }

        @Override
            public void onError(String message) {
                        loadingMoreRelated = false;
                        if (relatedFooterSpinner != null) relatedFooterSpinner.setVisibility(View.GONE);
                }
                });
                }

    // ==================== CUSTOM KAITUBE GLASS BOTTOM SHEETS ====================

    private void showPlayerSettingsSheet() {
        String curAudio = streamDetails != null ? streamDetails.selectedAudioLabel : "Original";
        UiKit.showBottomSheet(this, "Playback settings", null, new UiKit.SheetContentBuilder() {
        @Override
            public void build(LinearLayout body, final Dialog dialog) {
                body.addView(UiKit.sheetRow(PlayerActivity.this, R.drawable.ic_settings,
                        "Quality", null, qualityBadge.getText().toString(), false, new Runnable() {
        @Override
        public void run() {
                                dialog.dismiss();
                showQualitySheet();
                }
        }));
                body.addView(UiKit.sheetRow(PlayerActivity.this, R.drawable.ic_audio,
                        "Audio track", null, curAudio, false, new Runnable() {
        @Override
        public void run() {
                                dialog.dismiss();
                showAudioTrackSheet();
                }
        }));
                body.addView(UiKit.sheetRow(PlayerActivity.this, R.drawable.ic_fullscreen,
                        "Aspect ratio", null, ASPECT_NAMES[aspectMode], false, new Runnable() {
        @Override
        public void run() {
                                dialog.dismiss();
                showAspectRatioSheet();
                }
        }));
                body.addView(UiKit.sheetRow(PlayerActivity.this, R.drawable.ic_speed,
                        "Playback speed", null, engine.getSpeed() + "x", false, new Runnable() {
        @Override
        public void run() {
                                dialog.dismiss();
                                showSpeedSheet();
                }
        }));
                body.addView(UiKit.sheetRow(PlayerActivity.this, R.drawable.ic_subtitles,
                        "Subtitles / CC", null, null, false, new Runnable() {
        @Override
        public void run() {
                                dialog.dismiss();
                                showSubtitlesSheet();
                }
        }));
                body.addView(UiKit.sheetRow(PlayerActivity.this, R.drawable.ic_timer,
                        "Sleep timer", null, null, false, new Runnable() {
        @Override
        public void run() {
                                dialog.dismiss();
                                showSleepTimerSheet();
                }
        }));
                body.addView(UiKit.settingToggleRow(PlayerActivity.this,
                        "Loop video", null, engine.isLoopVideo(), new UiKit.OnToggleListener() {
        @Override
                            public void onToggle(boolean checked) {
                                engine.setLoopVideo(checked);
                                showGestureBadge(checked ? "Loop ON" : "Loop OFF");
                }
        }));
                body.addView(UiKit.settingToggleRow(PlayerActivity.this,
                        "Audio-only background mode", null, engine.isAudioOnlyMode(), new UiKit.OnToggleListener() {
        @Override
                            public void onToggle(boolean checked) {
                                engine.setAudioOnlyMode(checked);
                                if (checked) hideControls();
                updateAudioOnlyOverlay();
                                showGestureBadge(checked ? "Audio-only ON" : "Video ON");
                }
        }));
                }
                });
                }

    private void showAspectRatioSheet() {
        UiKit.showBottomSheet(this, "Aspect ratio", "Default is Fit (original proportions)", new UiKit.SheetContentBuilder() {
        @Override
            public void build(LinearLayout body, final Dialog dialog) {
                String[] descs = {
                        "Show full video without cropping",
                        "Crop edges to fill video frame",
                        "Crop to widescreen 16:9",
                        "Stretch to fill screen"
    };
                for (int i = 0; i < ASPECT_NAMES.length; i++) {
                    final int mode = i;
                body.addView(UiKit.sheetRow(PlayerActivity.this, R.drawable.ic_fullscreen,
                            ASPECT_NAMES[i], descs[i], null, aspectMode == i, new Runnable() {
        @Override
        public void run() {
                                    aspectMode = mode;
                                videoZoomScale = 1.0f;
                                saveAspectPrefs();
        updateAspectBadgeText();
                applyAspectRatio();
                                    showGestureBadge("Aspect: " + ASPECT_NAMES[mode]);
                                dialog.dismiss();
                }
        }));
                }
                }
                });
                }

    private void showAudioTrackSheet() {
        if (streamDetails == null || streamDetails.audioTracks.isEmpty()) {
            Toast.makeText(this, "Original audio track active", Toast.LENGTH_SHORT).show();
            return;
                }
        UiKit.showBottomSheet(this, "Audio track", "Default is Original audio", new UiKit.SheetContentBuilder() {
        @Override
            public void build(LinearLayout body, final Dialog dialog) {
                for (final KaiTubeModels.AudioTrackInfo t : streamDetails.audioTracks) {
                    boolean sel = t.label.equals(streamDetails.selectedAudioLabel);
                    String sub = t.isOriginal ? "Default original track" : "Dubbed audio track";
                body.addView(UiKit.sheetRow(PlayerActivity.this, R.drawable.ic_audio,
                            t.label, sub, null, sel, new Runnable() {
        @Override
        public void run() {
                                    engine.switchAudioTrack(t);
                                    showGestureBadge("Audio: " + t.label);
                                dialog.dismiss();
                }
        }));
                }
                }
                });
                }

    private void showQualitySheet() {
        if (streamDetails == null || streamDetails.formats.isEmpty()) return;
        String currentQ = qualityBadge.getText().toString();
        UiKit.showBottomSheet(this, "Video quality", "Select resolution or audio-only", new UiKit.SheetContentBuilder() {
        @Override
            public void build(LinearLayout body, final Dialog dialog) {
                for (final KaiTubeModels.StreamFormat f : streamDetails.formats) {
                    String sub = f.audioOnly ? "M4A audio stream"
                            : ("m3u8".equalsIgnoreCase(f.ext) ? "HLS HD stream"
                            : (f.audioUrl.isEmpty() ? "Progressive MP4" : "DASH HD + Audio"));
                    boolean sel = f.label.equalsIgnoreCase(currentQ);
                    body.addView(UiKit.sheetRow(PlayerActivity.this,
                            f.audioOnly ? R.drawable.ic_audio : R.drawable.ic_settings,
                            f.label, sub, null, sel, new Runnable() {
        @Override
        public void run() {
                long pos = engine.getPositionMs();
                                    qualityBadge.setText(f.label.toUpperCase());
                                    engine.playStream(streamDetails, f, pos);
                                    if (f.audioOnly) hideControls();
                updateAudioOnlyOverlay();
                                dialog.dismiss();
                }
        }));
                }
                }
                });
                }

    private void showSpeedSheet() {
        final float[] speeds = {0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f};
        float cur = engine.getSpeed();
        UiKit.showBottomSheet(this, "Playback speed", null, new UiKit.SheetContentBuilder() {
        @Override
            public void build(LinearLayout body, final Dialog dialog) {
                for (final float s : speeds) {
                    String lbl = (s == 1.0f) ? "Normal (1.0x)" : (s + "x");
                    boolean sel = Math.abs(cur - s) < 0.01f;
                body.addView(UiKit.sheetRow(PlayerActivity.this, R.drawable.ic_speed,
                            lbl, null, null, sel, new Runnable() {
        @Override
        public void run() {
                                    engine.setSpeed(s);
                                    showGestureBadge("Speed " + s + "x");
                                dialog.dismiss();
                }
        }));
                }
                }
                });
                }

    private void showSubtitlesSheet() {
        if (streamDetails == null || streamDetails.subtitles.isEmpty()) {
            Toast.makeText(this, "No subtitles available for this video", Toast.LENGTH_SHORT).show();
            return;
                }
        final KaiTubeModels.SubtitleTrack curSub = engine.getActiveSubtitle();
        UiKit.showBottomSheet(this, "Subtitles / CC", "Live captions overlay", new UiKit.SheetContentBuilder() {
        @Override
            public void build(LinearLayout body, final Dialog dialog) {
                body.addView(UiKit.sheetRow(PlayerActivity.this, R.drawable.ic_close,
                        "Off", "Disable captions", null, curSub == null, new Runnable() {
        @Override
        public void run() {
                                engine.setActiveSubtitle(null);
                subtitleCues.clear();
                if (subtitleOverlay != null) subtitleOverlay.setVisibility(View.GONE);
                                showGestureBadge("Subtitles OFF");
                                dialog.dismiss();
                }
        }));
                for (final KaiTubeModels.SubtitleTrack st : streamDetails.subtitles) {
                    boolean sel = curSub != null && st.language.equals(curSub.language);
                body.addView(UiKit.sheetRow(PlayerActivity.this, R.drawable.ic_subtitles,
                            st.language, "WebVTT captions", null, sel, new Runnable() {
        @Override
        public void run() {
                                    engine.setActiveSubtitle(st);
                                    loadSubtitleTrackAsync(st);
                                    showGestureBadge("CC: " + st.language);
                                dialog.dismiss();
                }
        }));
                }
                }
                });
                }

    private void showSleepTimerSheet() {
        final int[] mins = {0, 15, 30, 45, 60};
        UiKit.showBottomSheet(this, "Sleep timer", "Pause playback automatically", new UiKit.SheetContentBuilder() {
        @Override
            public void build(LinearLayout body, final Dialog dialog) {
                for (final int m : mins) {
                    String lbl = (m == 0) ? "Off" : (m + " minutes");
                body.addView(UiKit.sheetRow(PlayerActivity.this, R.drawable.ic_timer,
                            lbl, null, null, false, new Runnable() {
        @Override
        public void run() {
                                    engine.setSleepTimerMinutes(m);
                                    showGestureBadge(m == 0 ? "Sleep timer off" : "Sleep in " + m + "m");
                                dialog.dismiss();
                }
        }));
                }
                }
                });
                }

    private void updateDownloadPillState() {
        if (downloadPillText == null || videoItem == null || videoItem.id == null) return;
        DownloadService.LiveProgress live = DownloadService.getLiveProgress(videoItem.id);
        if (live != null && live.status == KaiTubeModels.DownloadItem.STATUS_DOWNLOADING) {
            int pct = live.totalBytes > 0 ? (int) Math.min(99, (live.downloadedBytes * 100L) / live.totalBytes) : 0;
            String lbl = (live.stage != null && live.stage.startsWith("Muxing")) ? "Muxing" : ("Downloading " + pct + "%");
            downloadPillText.setText(lbl);
            downloadPillText.setTextColor(ThemeManager.accent(this));
            if (downloadPillIcon != null) {
                downloadPillIcon.setImageResource(R.drawable.ic_download);
                downloadPillIcon.setColorFilter(ThemeManager.accent(this), PorterDuff.Mode.SRC_IN);
                }
            return;
                }
        boolean isDone = currentVideoDownloadedInDb || DownloadService.isRecentlyCompleted(videoItem.id);
        if (isDone) {
            downloadPillText.setText("Downloaded");
            downloadPillText.setTextColor(ThemeManager.accent(this));
            if (downloadPillIcon != null) {
                downloadPillIcon.setImageResource(R.drawable.ic_check);
                downloadPillIcon.setColorFilter(ThemeManager.accent(this), PorterDuff.Mode.SRC_IN);
                }
        } else {
            downloadPillText.setText("Download");
            downloadPillText.setTextColor(ThemeManager.textPrimary(this));
            if (downloadPillIcon != null) {
                downloadPillIcon.setImageResource(R.drawable.ic_download);
                downloadPillIcon.setColorFilter(ThemeManager.textPrimary(this), PorterDuff.Mode.SRC_IN);
                }
                }
                }

    private void showDownloadSheet(final KaiTubeModels.StreamDetails details) {
        if (details.formats.isEmpty() && details.audioTracks.isEmpty()) return;
        UiKit.showBottomSheet(this, "Download", details.video.title, new UiKit.SheetContentBuilder() {
        @Override
            public void build(LinearLayout body, final Dialog dialog) {
                final boolean[] isAudioTab = {false};
                final boolean[] saveToPhone = {false};

                final LinearLayout tabBar = new LinearLayout(PlayerActivity.this);
                tabBar.setOrientation(LinearLayout.HORIZONTAL);
                tabBar.setBackground(UiKit.roundedRect(ThemeManager.surface2Color(PlayerActivity.this), UiKit.dp(PlayerActivity.this, 12), 0, 0));
                tabBar.setPadding(UiKit.dp(PlayerActivity.this, 4), UiKit.dp(PlayerActivity.this, 4),
                        UiKit.dp(PlayerActivity.this, 4), UiKit.dp(PlayerActivity.this, 4));
                LinearLayout.LayoutParams tblp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                tblp.setMargins(UiKit.dp(PlayerActivity.this, 10), UiKit.dp(PlayerActivity.this, 4),
                        UiKit.dp(PlayerActivity.this, 10), UiKit.dp(PlayerActivity.this, 10));
                body.addView(tabBar, tblp);

                final LinearLayout destWrap = new LinearLayout(PlayerActivity.this);
                destWrap.setOrientation(LinearLayout.VERTICAL);
                destWrap.setPadding(UiKit.dp(PlayerActivity.this, 10), 0, UiKit.dp(PlayerActivity.this, 10), UiKit.dp(PlayerActivity.this, 10));
                body.addView(destWrap);

                final LinearLayout listWrap = new LinearLayout(PlayerActivity.this);
                listWrap.setOrientation(LinearLayout.VERTICAL);
                body.addView(listWrap);

                final Runnable[] renderSheet = new Runnable[1];
                renderSheet[0] = new Runnable() {
        @Override
        public void run() {
                        tabBar.removeAllViews();
                        String[] tabs = {"Video", "Audio"};
                        for (int i = 0; i < 2; i++) {
                            final boolean audioMode = (i == 1);
                            boolean active = (isAudioTab[0] == audioMode);
                            TextView t = UiKit.label(PlayerActivity.this, tabs[i], 13f,
                                    active ? ThemeManager.onAccentColor(PlayerActivity.this) : ThemeManager.textMuted(PlayerActivity.this),
                                    active ? UiKit.fontBold(PlayerActivity.this) : UiKit.fontMedium(PlayerActivity.this));
                            t.setGravity(Gravity.CENTER);
                            t.setPadding(0, UiKit.dp(PlayerActivity.this, 8), 0, UiKit.dp(PlayerActivity.this, 8));
                            if (active) {
                                t.setBackground(UiKit.roundedRect(ThemeManager.accent(PlayerActivity.this), UiKit.dp(PlayerActivity.this, 9), 0, 0));
                }
                            t.setOnClickListener(new View.OnClickListener() {
        @Override
            public void onClick(View v) {
                                    isAudioTab[0] = audioMode;
                                    renderSheet[0].run();
                }
                });
                            tabBar.addView(t, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                }

                        destWrap.removeAllViews();
                        if (isAudioTab[0]) {
                            TextView note = UiKit.label(PlayerActivity.this,
                                    "Audio saves directly to Phone Storage (Music/KaiTube)", 12f,
                                    ThemeManager.textMuted(PlayerActivity.this), UiKit.fontMedium(PlayerActivity.this));
                            note.setBackground(UiKit.roundedRect(ThemeManager.surface2Color(PlayerActivity.this), UiKit.dp(PlayerActivity.this, 10), 1, ThemeManager.lineColor(PlayerActivity.this)));
                            note.setPadding(UiKit.dp(PlayerActivity.this, 12), UiKit.dp(PlayerActivity.this, 9),
                                    UiKit.dp(PlayerActivity.this, 12), UiKit.dp(PlayerActivity.this, 9));
                            destWrap.addView(note);
        } else {
                            LinearLayout seg = new LinearLayout(PlayerActivity.this);
                            seg.setOrientation(LinearLayout.HORIZONTAL);
                            seg.setBackground(UiKit.roundedRect(ThemeManager.surface2Color(PlayerActivity.this), UiKit.dp(PlayerActivity.this, 10), 1, ThemeManager.lineColor(PlayerActivity.this)));
                            seg.setPadding(UiKit.dp(PlayerActivity.this, 3), UiKit.dp(PlayerActivity.this, 3),
                                    UiKit.dp(PlayerActivity.this, 3), UiKit.dp(PlayerActivity.this, 3));
                            String[] dLabels = {"Save In-App", "Phone Storage"};
                        for (int i = 0; i < 2; i++) {
                                final boolean toPhone = (i == 1);
                                boolean active = (saveToPhone[0] == toPhone);
                                TextView opt = UiKit.label(PlayerActivity.this, dLabels[i], 12f,
                                        active ? ThemeManager.textPrimary(PlayerActivity.this) : ThemeManager.textMuted(PlayerActivity.this),
                                        active ? UiKit.fontSemiBold(PlayerActivity.this) : UiKit.fontMedium(PlayerActivity.this));
                                opt.setGravity(Gravity.CENTER);
                                opt.setPadding(0, UiKit.dp(PlayerActivity.this, 7), 0, UiKit.dp(PlayerActivity.this, 7));
                            if (active) {
                                    opt.setBackground(UiKit.roundedRect(ThemeManager.surfaceColor(PlayerActivity.this), UiKit.dp(PlayerActivity.this, 8), 1, ThemeManager.accent(PlayerActivity.this)));
                }
                                opt.setOnClickListener(new View.OnClickListener() {
        @Override
            public void onClick(View v) {
                                        saveToPhone[0] = toPhone;
                                    renderSheet[0].run();
                }
                });
                                seg.addView(opt, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                }
                            destWrap.addView(seg);
                }

                        listWrap.removeAllViews();
                        if (isAudioTab[0]) {
                            boolean addedAny = false;
                            if (!details.audioFormats.isEmpty()) {
                                for (final KaiTubeModels.StreamFormat af : details.audioFormats) {
                                    if (af.url == null || af.url.isEmpty()) continue;
                                    addedAny = true;
                                    listWrap.addView(UiKit.sheetRow(PlayerActivity.this, R.drawable.ic_audio,
                                            af.label, "Phone Storage (Music/KaiTube)", null, false, new Runnable() {
        @Override
        public void run() {
                                                    KaiTubeModels.DownloadItem task = new KaiTubeModels.DownloadItem();
                                                    task.videoId = details.video.id;
                                                    task.videoUrl = details.video.url;
                                                    task.title = details.video.title;
                                                    task.channelName = details.video.channelName;
                                                    task.thumbnailUrl = details.video.thumbnailUrl;
                                                    task.qualityLabel = af.label;
                                                    task.videoStreamUrl = af.url;
                                                    task.audioStreamUrl = "";
                                                    task.audioOnly = true;
                                                    task.saveToPhoneStorage = true;
                                                    task.durationSec = details.video.durationSec;
                                                    DownloadService.enqueue(PlayerActivity.this, task);
                updateDownloadPillState();
                                    Toast.makeText(PlayerActivity.this,
                                                            "Downloading " + af.label + " to Phone Storage...", Toast.LENGTH_SHORT).show();
                                dialog.dismiss();
                }
        }));
                }
                }
                            if (!addedAny && details.bestAudioUrl != null && !details.bestAudioUrl.isEmpty()) {
                                    listWrap.addView(UiKit.sheetRow(PlayerActivity.this, R.drawable.ic_audio,
                                        "Best Audio (M4A)", "Phone Storage (Music/KaiTube)", null, false, new Runnable() {
        @Override
        public void run() {
                                                    KaiTubeModels.DownloadItem task = new KaiTubeModels.DownloadItem();
                                                    task.videoId = details.video.id;
                                                    task.videoUrl = details.video.url;
                                                    task.title = details.video.title;
                                                    task.channelName = details.video.channelName;
                                                    task.thumbnailUrl = details.video.thumbnailUrl;
                                                task.qualityLabel = "Audio M4A";
                                                task.videoStreamUrl = details.bestAudioUrl;
                                                    task.audioStreamUrl = "";
                                                    task.audioOnly = true;
                                                    task.saveToPhoneStorage = true;
                                                    task.durationSec = details.video.durationSec;
                                                    DownloadService.enqueue(PlayerActivity.this, task);
                updateDownloadPillState();
                                    Toast.makeText(PlayerActivity.this,
                                                        "Downloading audio to Phone Storage...", Toast.LENGTH_SHORT).show();
                                dialog.dismiss();
                }
        }));
                }
        } else {
                            for (final KaiTubeModels.StreamFormat f : details.formats) {
            if (f.audioOnly) continue;
                                String sub = saveToPhone[0]
                                        ? "Phone Storage (Movies/KaiTube)"
                                        : "In-App Offline (KaiTube Downloads)";
                                listWrap.addView(UiKit.sheetRow(PlayerActivity.this, R.drawable.ic_download,
                                        f.label, sub, null, false, new Runnable() {
        @Override
        public void run() {
                                                    KaiTubeModels.DownloadItem task = new KaiTubeModels.DownloadItem();
                                                    task.videoId = details.video.id;
                                                    task.videoUrl = details.video.url;
                                                    task.title = details.video.title;
                                                    task.channelName = details.video.channelName;
                                                    task.thumbnailUrl = details.video.thumbnailUrl;
                                                task.qualityLabel = f.label;
                                                task.videoStreamUrl = f.url;
                                                task.audioStreamUrl = f.audioUrl;
                                                task.audioOnly = false;
                                                task.saveToPhoneStorage = saveToPhone[0];
                                                    task.durationSec = details.video.durationSec;
                                                    DownloadService.enqueue(PlayerActivity.this, task);
                updateDownloadPillState();
                                    Toast.makeText(PlayerActivity.this,
                                                        "Downloading " + f.label + (saveToPhone[0] ? " to Phone Storage..." : " in KaiTube..."),
                                            Toast.LENGTH_SHORT).show();
                                dialog.dismiss();
                }
        }));
                }
                }
                }
    };
                                    renderSheet[0].run();
                }
                });
                }

    private void showSavePlaylistSheet(final KaiTubeModels.VideoItem item) {
        final KaiTubeDb db = KaiTubeDb.get(this);
        final List<KaiTubeModels.PlaylistData> pls = db.getPlaylists();
        UiKit.showBottomSheet(this, "Save to playlist", null, new UiKit.SheetContentBuilder() {
        @Override
            public void build(LinearLayout body, final Dialog dialog) {
                for (final KaiTubeModels.PlaylistData pl : pls) {
                    body.addView(UiKit.sheetRow(PlayerActivity.this, R.drawable.ic_bookmark,
                            pl.name, pl.videoCount + " videos", null, false, new Runnable() {
        @Override
        public void run() {
                                    db.addToPlaylist(pl.id, item);
                                    Toast.makeText(PlayerActivity.this, "Saved to " + pl.name, Toast.LENGTH_SHORT).show();
                                dialog.dismiss();
                }
        }));
                }
                }
                });
                }

    private static String cleanHtmlText(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        try {
            String plain = Html.fromHtml(raw, Html.FROM_HTML_MODE_LEGACY).toString();
            return plain.replace('\u00A0', ' ').replaceAll("[ \t]+", " ").trim();
        } catch (Throwable t) {
            return raw.replaceAll("<[^>]+>", " ").replace("&nbsp;", " ").replace("&amp;", "&").trim();
                }
                }

    private void showDescriptionSheet(final KaiTubeModels.StreamDetails details) {
        UiKit.showBottomSheet(this, "Description", details.video.channelName, new UiKit.SheetContentBuilder() {
        @Override
            public void build(LinearLayout body, final Dialog dialog) {
                TextView t = UiKit.label(PlayerActivity.this, details.video.title, 15f,
                        ThemeManager.textPrimary(PlayerActivity.this), UiKit.fontBold(PlayerActivity.this));
                t.setPadding(UiKit.dp(PlayerActivity.this, 10), UiKit.dp(PlayerActivity.this, 4),
                        UiKit.dp(PlayerActivity.this, 10), UiKit.dp(PlayerActivity.this, 10));
                body.addView(t);

                LinearLayout statsCard = new LinearLayout(PlayerActivity.this);
                statsCard.setOrientation(LinearLayout.HORIZONTAL);
                statsCard.setBackground(UiKit.roundedRect(ThemeManager.surface2Color(PlayerActivity.this),
                        UiKit.dp(PlayerActivity.this, 12), 1, ThemeManager.lineColor(PlayerActivity.this)));
                statsCard.setPadding(UiKit.dp(PlayerActivity.this, 10), UiKit.dp(PlayerActivity.this, 10),
                        UiKit.dp(PlayerActivity.this, 10), UiKit.dp(PlayerActivity.this, 10));
                LinearLayout.LayoutParams sclp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                sclp.setMargins(UiKit.dp(PlayerActivity.this, 10), 0, UiKit.dp(PlayerActivity.this, 10), UiKit.dp(PlayerActivity.this, 12));

                String[] sVals = {
                        details.likeCount > 0 ? UiKit.formatViews(details.likeCount).replace(" views", "") : "-",
                        details.video.viewCount > 0 ? UiKit.formatViews(details.video.viewCount).replace(" views", "") : "-",
                        (details.uploadDateExact != null && !details.uploadDateExact.isEmpty())
                                ? details.uploadDateExact
                                : (details.video.uploadDate != null && !details.video.uploadDate.isEmpty() ? details.video.uploadDate : "-")
    };
                String[] sLbls = {"Likes", "Views", "Uploaded"};
                for (int si = 0; si < 3; si++) {
                    LinearLayout sc = new LinearLayout(PlayerActivity.this);
                    sc.setOrientation(LinearLayout.VERTICAL);
                    sc.setGravity(Gravity.CENTER_HORIZONTAL);
                    TextView svTxt = UiKit.label(PlayerActivity.this, sVals[si], si == 2 ? 11.5f : 14f,
                        ThemeManager.textPrimary(PlayerActivity.this), UiKit.fontBold(PlayerActivity.this));
                    svTxt.setGravity(Gravity.CENTER);
                    svTxt.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
                    TextView slTxt = UiKit.label(PlayerActivity.this, sLbls[si], 11f,
                            ThemeManager.textMuted(PlayerActivity.this), UiKit.fontRegular(PlayerActivity.this));
                    slTxt.setGravity(Gravity.CENTER);
                    slTxt.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
                    slTxt.setPadding(0, UiKit.dp(PlayerActivity.this, 3), 0, 0);
                    sc.addView(svTxt);
                    sc.addView(slTxt);
                    statsCard.addView(sc, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, si == 2 ? 1.5f : 1f));
                }
                body.addView(statsCard, sclp);

                String cleanDesc = cleanHtmlText(details.description);
                // Extract clickable timestamps (e.g. 02:35 or 1:05:10) as quick-seek chips
                Matcher m = Pattern.compile("\\b(?:(\\d{1,2}):)?(\\d{1,2}):(\\d{2})\\b").matcher(cleanDesc);
                HorizontalScrollView tsScroll = new HorizontalScrollView(PlayerActivity.this);
                tsScroll.setHorizontalScrollBarEnabled(false);
                LinearLayout tsRow = new LinearLayout(PlayerActivity.this);
                tsRow.setOrientation(LinearLayout.HORIZONTAL);
                tsRow.setPadding(UiKit.dp(PlayerActivity.this, 10), 0, UiKit.dp(PlayerActivity.this, 10), UiKit.dp(PlayerActivity.this, 10));
                int tsCount = 0;
                while (m.find() && tsCount < 15) {
                    final String label = m.group(0);
                    int hh = m.group(1) != null ? Integer.parseInt(m.group(1)) : 0;
                    int mm = Integer.parseInt(m.group(2));
                    int ss = Integer.parseInt(m.group(3));
                    final long sec = hh * 3600L + mm * 60L + ss;
                    tsRow.addView(UiKit.chip(PlayerActivity.this, label, false, new Runnable() {
        @Override
        public void run() {
                            engine.seekTo(sec * 1000L);
                                dialog.dismiss();
                }
        }));
                    tsCount++;
                }
                if (tsCount > 0) {
                    tsScroll.addView(tsRow);
                    body.addView(tsScroll);
                }

                TextView fullDesc = UiKit.label(PlayerActivity.this, "", 13f,
                            ThemeManager.textMuted(PlayerActivity.this), UiKit.fontRegular(PlayerActivity.this));
                fullDesc.setLineSpacing(UiKit.dp(PlayerActivity.this, 2), 1.0f);
                fullDesc.setPadding(UiKit.dp(PlayerActivity.this, 10), UiKit.dp(PlayerActivity.this, 4),
                        UiKit.dp(PlayerActivity.this, 10), UiKit.dp(PlayerActivity.this, 16));
                RichLinkHelper.apply(PlayerActivity.this, fullDesc,
                        details.description != null ? details.description : cleanDesc,
                        new RichLinkHelper.OnTimestampClickListener() {
                            @Override
                            public void onTimestampClick(long seconds, String label) {
                                engine.seekTo(seconds * 1000L);
                                Toast.makeText(PlayerActivity.this, "Jumped to " + label, Toast.LENGTH_SHORT).show();
                                dialog.dismiss();
                            }
                        },
                        new Runnable() {
                            @Override
                            public void run() {
                                dialog.dismiss();
                            }
                        });
                body.addView(fullDesc);
                }
                });
                }

    private void showQueueSheet() {
        final List<KaiTubeModels.VideoItem> q = engine.getQueue();
        UiKit.showBottomSheet(this, "Up Next Queue (" + q.size() + ")",
                q.isEmpty() ? "Tap 3-dots on any video to add it to queue" : "Tap to play or remove",
                new UiKit.SheetContentBuilder() {
        @Override
            public void build(LinearLayout body, final Dialog dialog) {
                        if (!q.isEmpty()) {
                            LinearLayout topBtns = new LinearLayout(PlayerActivity.this);
                            topBtns.setOrientation(LinearLayout.HORIZONTAL);
                            topBtns.setPadding(UiKit.dp(PlayerActivity.this, 10), 0,
                        UiKit.dp(PlayerActivity.this, 10), UiKit.dp(PlayerActivity.this, 10));
                            TextView shuf = UiKit.pillButton(PlayerActivity.this, "Shuffle", false);
                            shuf.setOnClickListener(new View.OnClickListener() {
        @Override
            public void onClick(View v) {
                                    engine.shuffleQueue();
                                dialog.dismiss();
                showQueueSheet();
                }
                });
                            topBtns.addView(shuf);
                            TextView clr = UiKit.pillButton(PlayerActivity.this, "Clear all", false);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                            clp.setMarginStart(UiKit.dp(PlayerActivity.this, 8));
                            clr.setOnClickListener(new View.OnClickListener() {
        @Override
            public void onClick(View v) {
                                    engine.clearQueue();
                                dialog.dismiss();
                }
                });
                            topBtns.addView(clr, clp);
                            body.addView(topBtns);
                }
                        for (int i = 0; i < q.size(); i++) {
                            final KaiTubeModels.VideoItem item = q.get(i);
                            body.addView(UiKit.sheetRow(PlayerActivity.this, R.drawable.ic_play,
                                    item.title, item.channelName, "Remove", false, new Runnable() {
        @Override
        public void run() {
                                            q.remove(item);
                                dialog.dismiss();
            videoItem = item;
            renderBasicWatchPage(item, "Loading streams...");
            loadStreams(item.url);
                }
        }));
                }
                }
                });
                }

    private void showCommentsSheet(final String videoUrl) {
        if (cachedCommentsPage != null && videoUrl != null && videoUrl.equals(cachedCommentsUrl)) {
            openCommentsBottomSheet(videoUrl, cachedCommentsPage);
            return;
                }
        Toast.makeText(this, "Loading comments...", Toast.LENGTH_SHORT).show();
        YouTubeRepository.fetchCommentsPaged(videoUrl, new YouTubeRepository.Callback<KaiTubeModels.CommentPage>() {
        @Override
            public void onSuccess(final KaiTubeModels.CommentPage firstPage) {
                cachedCommentsPage = firstPage;
                cachedCommentsUrl = videoUrl;
                openCommentsBottomSheet(videoUrl, firstPage);
                }

        @Override
            public void onError(String message) {
                Toast.makeText(PlayerActivity.this, "Comments unavailable: " + message, Toast.LENGTH_SHORT).show();
                }
                });
                }

    private void openCommentsBottomSheet(final String videoUrl, final KaiTubeModels.CommentPage firstPage) {
                final KaiTubeModels.CommentPage[] pageHolder = {firstPage};
                UiKit.showBottomSheet(PlayerActivity.this, "Comments", "Tap Load more for full thread",
                new UiKit.SheetContentBuilder() {
        @Override
                            public void build(final LinearLayout body, final Dialog dialog) {
                final LinearLayout listWrap = new LinearLayout(PlayerActivity.this);
                listWrap.setOrientation(LinearLayout.VERTICAL);
                body.addView(listWrap);

                                for (KaiTubeModels.CommentItem c : firstPage.items) {
                                    addCommentRow(listWrap, videoUrl, c, false, dialog);
                }

                                final TextView loadMoreBtn = UiKit.pillButton(PlayerActivity.this, "Load more comments", false);
                                LinearLayout.LayoutParams lmlp = new LinearLayout.LayoutParams(
                                        LinearLayout.LayoutParams.MATCH_PARENT, UiKit.dp(PlayerActivity.this, 42));
                                lmlp.setMargins(UiKit.dp(PlayerActivity.this, 10), UiKit.dp(PlayerActivity.this, 10),
                                        UiKit.dp(PlayerActivity.this, 10), UiKit.dp(PlayerActivity.this, 6));
                                loadMoreBtn.setLayoutParams(lmlp);
                                loadMoreBtn.setVisibility(firstPage.nextPage != null ? View.VISIBLE : View.GONE);
                                loadMoreBtn.setOnClickListener(new View.OnClickListener() {
        @Override
            public void onClick(View v) {
                                        loadMoreBtn.setText("Loading...");
                                        loadMoreBtn.setEnabled(false);
                                        YouTubeRepository.fetchMoreComments(pageHolder[0],
                                                new YouTubeRepository.Callback<KaiTubeModels.CommentPage>() {
        @Override
                                                    public void onSuccess(KaiTubeModels.CommentPage next) {
                                                        pageHolder[0] = next;
                                                        for (KaiTubeModels.CommentItem c : next.items) {
                                    addCommentRow(listWrap, videoUrl, c, false, dialog);
                }
                                                        loadMoreBtn.setEnabled(true);
                                                        loadMoreBtn.setText("Load more comments");
                                                        if (next.nextPage == null || next.items.isEmpty()) {
                                                            loadMoreBtn.setVisibility(View.GONE);
                }
                }

        @Override
            public void onError(String message) {
                                                        loadMoreBtn.setEnabled(true);
                                                        loadMoreBtn.setText("Load more comments");
                }
                });
                }
                });
                                body.addView(loadMoreBtn);
                }
                });
                }
    

    private static String formatCommentCount(int count, String textual) {
        if (textual != null && !textual.trim().isEmpty()) return textual.trim();
        if (count <= 0) return "";
        if (count >= 1_000_000) return String.format(java.util.Locale.US, "%.1fM", count / 1_000_000f);
        if (count >= 1_000) return String.format(java.util.Locale.US, "%.1fK", count / 1_000f);
        return String.valueOf(count);
    }

    private void addCommentRow(LinearLayout parent, final String videoUrl,
                               final KaiTubeModels.CommentItem c, boolean isReply,
                               final Dialog hostDialog) {
        boolean isLight = ThemeManager.isLight(this);
        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        int leftPad = isReply ? UiKit.dp(this, 10) : UiKit.dp(this, 12);
        int topPad = isReply ? UiKit.dp(this, 8) : UiKit.dp(this, 12);
        int botPad = isReply ? UiKit.dp(this, 8) : UiKit.dp(this, 12);
        row.setPadding(leftPad, topPad, UiKit.dp(this, 12), botPad);

        if (!isReply && c.isPinned) {
            int pinBg = isLight ? 0x0D000000 : 0x14FFFFFF;
            row.setBackground(UiKit.roundedRect(pinBg, UiKit.dp(this, 12), 1,
                    isLight ? 0x18000000 : 0x1EFFFFFF));
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            rlp.setMargins(UiKit.dp(this, 6), UiKit.dp(this, 4), UiKit.dp(this, 6), UiKit.dp(this, 6));
            row.setLayoutParams(rlp);
        }

        // Real commenter DP (with automatic letter fallback) + tap to open channel
        FrameLayout avatar = UiKit.channelAvatarView(this, c.author, c.avatarUrl, isReply ? 26 : 34);
        if (c.authorUrl != null && !c.authorUrl.isEmpty()) {
            avatar.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (hostDialog != null) hostDialog.dismiss();
                    VideoCardBuilder.openChannel(PlayerActivity.this, c.authorUrl, c.author);
                }
            });
        }
        row.addView(avatar);

        final LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        clp.setMarginStart(UiKit.dp(this, 11));
        col.setLayoutParams(clp);

        // Pinned comment badge row
        if (c.isPinned) {
            LinearLayout pinRow = new LinearLayout(this);
            pinRow.setOrientation(LinearLayout.HORIZONTAL);
            pinRow.setGravity(Gravity.CENTER_VERTICAL);
            pinRow.setPadding(0, 0, 0, UiKit.dp(this, 4));
            ImageView pinIc = UiKit.iconView(this, R.drawable.ic_pin, 12, ThemeManager.accent(this));
            LinearLayout.LayoutParams pilp = new LinearLayout.LayoutParams(UiKit.dp(this, 12), UiKit.dp(this, 12));
            pilp.setMarginEnd(UiKit.dp(this, 5));
            pinRow.addView(pinIc, pilp);
            pinRow.addView(UiKit.label(this, "Pinned", 11f, ThemeManager.accent(this), UiKit.fontSemiBold(this)));
            col.addView(pinRow);
        }

        // Author + Verified + Time header
        LinearLayout headerRow = new LinearLayout(this);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);

        String authorDisplay = c.author + (c.isVerified ? " ✓" : "");
        TextView authorTv = UiKit.label(this, authorDisplay, 12f,
                ThemeManager.textPrimary(this), UiKit.fontSemiBold(this));
        authorTv.setSingleLine(true);
        authorTv.setEllipsize(TextUtils.TruncateAt.END);
        if (c.authorUrl != null && !c.authorUrl.isEmpty()) {
            authorTv.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (hostDialog != null) hostDialog.dismiss();
                    VideoCardBuilder.openChannel(PlayerActivity.this, c.authorUrl, c.author);
                }
            });
        }
        headerRow.addView(authorTv);

        if (c.published != null && !c.published.isEmpty()) {
            TextView pubTv = UiKit.label(this, "  ·  " + c.published, 11.2f,
                    ThemeManager.textMuted(this), UiKit.fontRegular(this));
            pubTv.setSingleLine(true);
            headerRow.addView(pubTv);
        }
        col.addView(headerRow);

        // Rich clickable comment body (links, timestamps, hashtags, @handles)
        TextView txt = UiKit.label(this, "", 13.2f, ThemeManager.textPrimary(this), UiKit.fontRegular(this));
        txt.setLineSpacing(UiKit.dp(this, 2.5f), 1.0f);
        txt.setPadding(0, UiKit.dp(this, 4), 0, 0);
        RichLinkHelper.apply(this, txt, c.text,
                new RichLinkHelper.OnTimestampClickListener() {
                    @Override
                    public void onTimestampClick(long seconds, String label) {
                        engine.seekTo(seconds * 1000L);
                        Toast.makeText(PlayerActivity.this, "Jumped to " + label, Toast.LENGTH_SHORT).show();
                        if (hostDialog != null) hostDialog.dismiss();
                    }
                },
                new Runnable() {
                    @Override
                    public void run() {
                        if (hostDialog != null) hostDialog.dismiss();
                    }
                });
        col.addView(txt);

        // Organized Action Row: Like icon + count | Reply icon + count | Creator Heart
        LinearLayout actRow = new LinearLayout(this);
        actRow.setOrientation(LinearLayout.HORIZONTAL);
        actRow.setGravity(Gravity.CENTER_VERTICAL);
        actRow.setPadding(0, UiKit.dp(this, 8), 0, UiKit.dp(this, 2));

        ImageView likeIc = UiKit.iconView(this, R.drawable.ic_like, 14, ThemeManager.textMuted(this));
        LinearLayout.LayoutParams likLp = new LinearLayout.LayoutParams(UiKit.dp(this, 14), UiKit.dp(this, 14));
        likLp.setMarginEnd(UiKit.dp(this, 5));
        actRow.addView(likeIc, likLp);

        String likeStr = formatCommentCount(c.likeCount, c.textualLikeCount);
        TextView likeTv = UiKit.label(this, likeStr.isEmpty() ? "0" : likeStr, 11.5f,
                ThemeManager.textMuted(this), UiKit.fontMedium(this));
        actRow.addView(likeTv);

        final LinearLayout replyStatWrap = new LinearLayout(this);
        replyStatWrap.setOrientation(LinearLayout.HORIZONTAL);
        replyStatWrap.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rsLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rsLp.setMarginStart(UiKit.dp(this, 18));
        replyStatWrap.setLayoutParams(rsLp);

        ImageView repIc = UiKit.iconView(this, R.drawable.ic_comment, 14, ThemeManager.textMuted(this));
        LinearLayout.LayoutParams rIcLp = new LinearLayout.LayoutParams(UiKit.dp(this, 14), UiKit.dp(this, 14));
        rIcLp.setMarginEnd(UiKit.dp(this, 5));
        replyStatWrap.addView(repIc, rIcLp);
        replyStatWrap.addView(UiKit.label(this,
                c.replyCount > 0 ? String.valueOf(c.replyCount) : "0",
                11.5f, ThemeManager.textMuted(this), UiKit.fontMedium(this)));
        actRow.addView(replyStatWrap);

        if (c.isHearted) {
            LinearLayout heartPill = new LinearLayout(this);
            heartPill.setOrientation(LinearLayout.HORIZONTAL);
            heartPill.setGravity(Gravity.CENTER_VERTICAL);
            heartPill.setBackground(UiKit.roundedRect(0x22FF3B5C, UiKit.dp(this, 10), 0, 0));
            heartPill.setPadding(UiKit.dp(this, 7), UiKit.dp(this, 2), UiKit.dp(this, 7), UiKit.dp(this, 2));
            LinearLayout.LayoutParams hpLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            hpLp.setMarginStart(UiKit.dp(this, 14));
            ImageView hIc = UiKit.iconView(this, R.drawable.ic_heart_filled, 11, 0xFFFF3B5C);
            LinearLayout.LayoutParams hiLp = new LinearLayout.LayoutParams(UiKit.dp(this, 11), UiKit.dp(this, 11));
            hiLp.setMarginEnd(UiKit.dp(this, 4));
            heartPill.addView(hIc, hiLp);
            heartPill.addView(UiKit.label(this, "Creator", 10.5f, 0xFFFF3B5C, UiKit.fontSemiBold(this)));
            actRow.addView(heartPill, hpLp);
        }

        col.addView(actRow);

        // Expandable Replies section with subtle vertical thread line
        if (c.replyCount > 0 && c.repliesPage != null) {
            final LinearLayout repliesContainer = new LinearLayout(this);
            repliesContainer.setOrientation(LinearLayout.HORIZONTAL);
            repliesContainer.setVisibility(View.GONE);
            LinearLayout.LayoutParams rcLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            rcLp.topMargin = UiKit.dp(this, 4);
            repliesContainer.setLayoutParams(rcLp);

            View threadLine = new View(this);
            threadLine.setBackgroundColor(isLight ? 0x22000000 : 0x26FFFFFF);
            LinearLayout.LayoutParams tlLp = new LinearLayout.LayoutParams(
                    UiKit.dp(this, 2), LinearLayout.LayoutParams.MATCH_PARENT);
            tlLp.setMargins(UiKit.dp(this, 2), UiKit.dp(this, 4), UiKit.dp(this, 4), UiKit.dp(this, 4));
            repliesContainer.addView(threadLine, tlLp);

            final LinearLayout repliesHost = new LinearLayout(this);
            repliesHost.setOrientation(LinearLayout.VERTICAL);
            repliesHost.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            repliesContainer.addView(repliesHost);

            final String showLabel = "View " + c.replyCount + (c.replyCount == 1 ? " reply" : " replies");
            final String hideLabel = "Hide replies";
            final boolean[] loaded = {false};
            final boolean[] expanded = {false};

            final LinearLayout viewRepRow = new LinearLayout(this);
            viewRepRow.setOrientation(LinearLayout.HORIZONTAL);
            viewRepRow.setGravity(Gravity.CENTER_VERTICAL);
            viewRepRow.setPadding(0, UiKit.dp(this, 6), 0, UiKit.dp(this, 4));

            final ImageView chevIc = UiKit.iconView(this, R.drawable.ic_chevron_down, 14, ThemeManager.accent(this));
            LinearLayout.LayoutParams chLp = new LinearLayout.LayoutParams(UiKit.dp(this, 14), UiKit.dp(this, 14));
            chLp.setMarginEnd(UiKit.dp(this, 5));
            viewRepRow.addView(chevIc, chLp);

            final TextView viewRep = UiKit.label(this, showLabel,
                    12f, ThemeManager.accent(this), UiKit.fontSemiBold(this));
            viewRepRow.addView(viewRep);

            View.OnClickListener toggleReplies = new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (loaded[0]) {
                        expanded[0] = !expanded[0];
                        repliesContainer.setVisibility(expanded[0] ? View.VISIBLE : View.GONE);
                        viewRep.setText(expanded[0] ? hideLabel : showLabel);
                        chevIc.setRotation(expanded[0] ? 180f : 0f);
                        return;
                    }
                    viewRep.setText("Loading replies...");
                    viewRepRow.setEnabled(false);
                    YouTubeRepository.fetchCommentReplies(videoUrl, c.repliesPage,
                            new YouTubeRepository.Callback<List<KaiTubeModels.CommentItem>>() {
                                @Override
                                public void onSuccess(List<KaiTubeModels.CommentItem> list) {
                                    loaded[0] = true;
                                    expanded[0] = true;
                                    viewRepRow.setEnabled(true);
                                    viewRep.setText(hideLabel);
                                    chevIc.setRotation(180f);
                                    repliesHost.removeAllViews();
                                    for (KaiTubeModels.CommentItem r : list) {
                                        addCommentRow(repliesHost, videoUrl, r, true, hostDialog);
                                    }
                                    repliesContainer.setVisibility(View.VISIBLE);
                                }

                                @Override
                                public void onError(String message) {
                                    viewRepRow.setEnabled(true);
                                    viewRep.setText(showLabel);
                                    Toast.makeText(PlayerActivity.this, "Replies unavailable", Toast.LENGTH_SHORT).show();
                                }
                            });
                }
            };
            viewRepRow.setOnClickListener(toggleReplies);
            replyStatWrap.setOnClickListener(toggleReplies);

            col.addView(viewRepRow);
            col.addView(repliesContainer);
        }

        row.addView(col);
        outer.addView(row);

        // Subtle divider between top-level comments
        if (!isReply && !c.isPinned) {
            View div = new View(this);
            div.setBackgroundColor(isLight ? 0x12000000 : 0x14FFFFFF);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 1);
            dlp.setMargins(UiKit.dp(this, 57), 0, UiKit.dp(this, 12), 0);
            outer.addView(div, dlp);
        }

        parent.addView(outer);
    }

    private void toggleFullscreen() {
        isFullscreen = !isFullscreen;
        setRequestedOrientation(isFullscreen
                ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                : ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        applyStageSizing();
                }

    private void applyStageSizing() {
        applySystemBarsForFullscreen(isFullscreen);
        if (topControlsBar != null) {
            int topPad = isFullscreen ? UiKit.dp(this, 10) : (UiKit.statusBarHeight(this) + UiKit.dp(this, 6));
            topControlsBar.setPadding(UiKit.dp(this, 8), topPad, UiKit.dp(this, 10), UiKit.dp(this, 18));
                }
        updateLandscapeTitle();
                            if (isFullscreen) {
            watchHeaderBox.setVisibility(View.GONE);
            watchPageScroll.setVisibility(View.GONE);
        videoStage.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT));
        } else {
            watchHeaderBox.setVisibility(View.VISIBLE);
            watchPageScroll.setVisibility(View.VISIBLE);
        int screenW = getResources().getDisplayMetrics().widthPixels;
        videoStage.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, (screenW * 9) / 16 + UiKit.statusBarHeight(this)));
                }
        videoStage.post(new Runnable() {
        @Override
        public void run() {
                applyAspectRatio();
                }
                });
                }

    private void applySystemBarsForFullscreen(boolean hideBars) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.layoutInDisplayCutoutMode = hideBars
                    ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT;
                getWindow().setAttributes(lp);
                }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowInsetsController ctrl = getWindow().getInsetsController();
            if (ctrl != null) {
                if (hideBars) {
                    ctrl.hide(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
                    ctrl.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        } else {
                    ctrl.show(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
                }
                }
        } else {
            @SuppressWarnings("deprecation")
            int flags = hideBars
                    ? (View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    | View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE)
                    : View.SYSTEM_UI_FLAG_LAYOUT_STABLE;
            getWindow().getDecorView().setSystemUiVisibility(flags);
            if (!hideBars) ThemeManager.stylePlayerWindow(this);
                }
                }

    private void enterPip() {
        if (!ThemeManager.isPipEnabled(this)) {
            Toast.makeText(this, "Picture-in-picture is turned off in Settings", Toast.LENGTH_SHORT).show();
            return;
                }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            PictureInPictureParams params = new PictureInPictureParams.Builder()
                    .setAspectRatio(new Rational(16, 9))
                    .build();
            enterPictureInPictureMode(params);
                }
                }

        @Override
    protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (ThemeManager.isPipEnabled(this) && PlayerEngine.get(this).isPlaying()
                && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !isInPictureInPictureMode()) {
                enterPip();
                }
                }

    private static volatile boolean pipActive = false;
    private static java.lang.ref.WeakReference<PlayerActivity> activePipRef;
    private boolean handoffToInAppMiniPlayer = false;

    public static boolean dismissPipIfActive() {
        if (!pipActive || activePipRef == null) return false;
        PlayerActivity act = activePipRef.get();
        if (act == null || act.isFinishing() || act.isDestroyed()) {
            pipActive = false;
                        return false;
                }
        boolean inPip = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && act.isInPictureInPictureMode();
        if (!inPip) {
            pipActive = false;
                        return false;
                }
        act.handoffToInAppMiniPlayer = true;
            pipActive = false;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                act.finishAndRemoveTask();
        } else {
                act.finish();
                }
        } catch (Throwable t) {
            try { act.finish(); } catch (Throwable ignored) {}
                }
                    return true;
                }

        @Override
    protected void onStop() {
        super.onStop();
        if (!handoffToInAppMiniPlayer && !ThemeManager.isBgPlay(this) && !isChangingConfigurations()
                && !(Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isInPictureInPictureMode())) {
            PlayerEngine.get(this).pause();
                }
                }

        @Override
    public void onPictureInPictureModeChanged(boolean isInPictureInPictureMode, Configuration newConfig) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig);
        pipActive = isInPictureInPictureMode;
        if (isInPictureInPictureMode) {
            activePipRef = new java.lang.ref.WeakReference<>(this);
        } else if (activePipRef != null && activePipRef.get() == this) {
            activePipRef = null;
                }
        controlsOverlay.setVisibility(isInPictureInPictureMode ? View.GONE : View.VISIBLE);
        int vis = (isInPictureInPictureMode || isFullscreen) ? View.GONE : View.VISIBLE;
        watchHeaderBox.setVisibility(vis);
        watchPageScroll.setVisibility(vis);
                updateAudioOnlyOverlay();
                applyAspectRatio();
                }

        @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        isFullscreen = newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE;
        applyStageSizing();
                }

        @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
                }

        @Override
    protected void onResume() {
        super.onResume();
        handoffToInAppMiniPlayer = false;
        applySavedBrightness();
        updateAspectBadgeText();
                updateAudioOnlyOverlay();
        engine.attachSurfaceView(surfaceView);
        uiHandler.post(progressTicker);
                }

        @Override
    protected void onPause() {
        super.onPause();
        uiHandler.removeCallbacks(progressTicker);
        if (videoItem != null && engine != null) {
            if (!ThemeManager.isIncognito(this)) {
                long posNow = engine.getPositionMs();
                long durNow = Math.max(1L, engine.getDurationMs());
                KaiTubeDb.get(this).recordHistory(videoItem, posNow);
                RecommendationEngine.recordWatchSignal(this, videoItem, posNow / (float) durNow);
                }
                }
        if (!handoffToInAppMiniPlayer && !ThemeManager.isBackgroundPlayEnabled(this) && !isInPictureInPictureMode()) {
            engine.pause();
                }
                }

        @Override
    protected void onDestroy() {
        if (activePipRef != null && activePipRef.get() == this) {
            activePipRef = null;
            pipActive = false;
                }
        super.onDestroy();
                }


    private void updateSubtitleOverlayForPos(long posMs) {
                        if (subtitleOverlay == null) return;
        if (subtitleCues.isEmpty()) return;
        String activeText = "";
        for (int i = 0; i < subtitleCues.size(); i++) {
            SubtitleCue c = subtitleCues.get(i);
            if (posMs >= c.startMs && posMs <= c.endMs) {
                activeText = c.text;
                break;
                }
                }
        if (activeText.isEmpty()) {
                            subtitleOverlay.setVisibility(View.GONE);
        } else {
            subtitleOverlay.setText(activeText);
                            subtitleOverlay.setVisibility(View.VISIBLE);
                }
                }

    private void loadSubtitleTrackAsync(final KaiTubeModels.SubtitleTrack track) {
        if (track == null || track.url == null || track.url.isEmpty()) return;
        new Thread(new Runnable() {
        @Override
        public void run() {
                okhttp3.Response resp = null;
        try {
                    String u = track.url;
                    if (!u.contains("fmt=")) u += (u.contains("?") ? "&fmt=vtt" : "?fmt=vtt");
                    okhttp3.Request req = new okhttp3.Request.Builder().url(u).build();
                    resp = YouTubeRepository.getDownloader().getClient().newCall(req).execute();
                    if (!resp.isSuccessful() || resp.body() == null) return;
                    String raw = resp.body().string();
                    final List<SubtitleCue> parsed = parseSubtitles(raw);
                uiHandler.post(new Runnable() {
        @Override
        public void run() {
                subtitleCues.clear();
                            subtitleCues.addAll(parsed);
                            if (parsed.isEmpty()) {
                                Toast.makeText(PlayerActivity.this, "Subtitles empty", Toast.LENGTH_SHORT).show();
                }
                }
                });
                } catch (Throwable ignored) {
                } finally {
                    if (resp != null) resp.close();
                }
                }
                }).start();
                }

    private static List<SubtitleCue> parseSubtitles(String raw) {
        List<SubtitleCue> out = new ArrayList<>();
        if (raw == null || raw.isEmpty()) return out;
        // 1) WebVTT format: 00:01:02.500 --> 00:01:05.000
        if (raw.contains("-->")) {
            String[] lines = raw.replace("\r", "").split("\n");
            for (int i = 0; i < lines.length; i++) {
                String line = lines[i].trim();
                if (line.contains("-->")) {
                    String[] parts = line.split("-->");
                    if (parts.length >= 2) {
                        long st = parseVttTimeMs(parts[0].trim());
                        long en = parseVttTimeMs(parts[1].trim().split("\\s+")[0]);
                        StringBuilder txt = new StringBuilder();
                        while (i + 1 < lines.length && !lines[i + 1].trim().isEmpty()) {
                            i++;
                            String l = lines[i].replaceAll("<[^>]+>", "").trim();
                            if (!l.isEmpty()) {
                                if (txt.length() > 0) txt.append("\n");
                                txt.append(l);
                }
                }
                        if (txt.length() > 0 && en > st) {
                            SubtitleCue c = new SubtitleCue();
                            c.startMs = st;
                            c.endMs = en;
                            c.text = unescapeHtml(txt.toString());
                            out.add(c);
                }
                }
                }
                }
        } else if (raw.contains("<text")) {
            // 2) YouTube XML format: <text start="1.2" dur="3.4">...</text>
            Matcher m = Pattern.compile("<text[^>]*start=\"([0-9.]+)\"[^>]*dur=\"([0-9.]+)\"[^>]*>(.*?)</text>", Pattern.DOTALL).matcher(raw);
            while (m.find()) {
        try {
                    long st = (long) (Double.parseDouble(m.group(1)) * 1000.0);
                    long dur = (long) (Double.parseDouble(m.group(2)) * 1000.0);
                    String txt = unescapeHtml(m.group(3).replaceAll("<[^>]+>", "")).trim();
                    if (!txt.isEmpty()) {
                            SubtitleCue c = new SubtitleCue();
                            c.startMs = st;
                        c.endMs = st + Math.max(500L, dur);
                        c.text = txt;
                            out.add(c);
                }
                } catch (Throwable ignored) {
                }
                }
                }
        return out;
                }

    private static long parseVttTimeMs(String t) {
        try {
            String[] p = t.replace(',', '.').split(":");
            if (p.length == 3) {
                return (long) ((Integer.parseInt(p[0]) * 3600 + Integer.parseInt(p[1]) * 60 + Double.parseDouble(p[2])) * 1000.0);
            } else if (p.length == 2) {
                return (long) ((Integer.parseInt(p[0]) * 60 + Double.parseDouble(p[1])) * 1000.0);
                }
                } catch (Throwable ignored) {
                }
        return 0L;
                }

    private static String unescapeHtml(String s) {
        return s.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
                .replace("&quot;", "\"").replace("&#39;", "\'");
                }

        @Override
    public void finish() {
        super.finish();
        AnimKit.transitionPlayerClose(this);
                }
                }
