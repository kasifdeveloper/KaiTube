package com.kaitube;

import android.animation.ArgbEvaluator;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.animation.LinearInterpolator;
import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import java.io.File;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.PorterDuff;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.animation.DecelerateInterpolator;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.content.DialogInterface;
import android.widget.HorizontalScrollView;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Flagship Full-Screen Music Player for KaiTube:
 *  - Dynamic dominant-color ambient gradient canvas (smooth ValueAnimator crossfade)
 *  - Seamless Song <-> Video instant toggle at the exact same timestamp
 *  - Breathing 1:1 rounded-square album art (scales 1.0x playing / 0.90x paused)
 *  - Shuffle, Previous, 64dp Elevated Play/Pause + Buffering Spinner, Next, Repeat (Off/All/One)
 *  - Bottom 3-tab bar: UP NEXT (live queue) | LYRICS (Phase 3 synced LRC) | RELATED (YTM radio)
 */
public class MusicPlayerActivity extends Activity {

    public static final String EXTRA_VIDEO = "extra_video";
    public static final String EXTRA_RESUME_CURRENT = "extra_resume_current";
    public static final String EXTRA_FORCE_LOAD = "extra_force_load";
    private volatile boolean streamResolving = false;
    private volatile int loadRequestSeq = 0;
    private static final java.util.Map<String, String> ARTIST_AVATAR_CACHE = new java.util.concurrent.ConcurrentHashMap<>();

    private static final ExecutorService IO = Executors.newCachedThreadPool();
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final PathInterpolator ease = new PathInterpolator(0.22f, 1f, 0.36f, 1f);

    private PlayerEngine engine;
    private KaiTubeModels.VideoItem currentItem;
    private MusicModels.Track currentTrack;
    private boolean videoMode = false;
    private boolean userSeeking = false;
    private boolean lastBreathingPlaying = false;
    private int currentAmbientColor = 0xFF1F2430;
    private int currentSongAccent = 0;
    private PlayerThemeViews.DownloadProgressRingView quickDlRingView;
    private String lastArtUrl = "";

    private boolean videoFullscreen = false;
    private boolean fsOverlayVisible = true;
    private static final Map<String, List<MusicInnerTubeClient.RadioChip>> RELATED_CHIPS_CACHE = new LinkedHashMap<>();
    private static final Map<String, List<MusicModels.Track>> RELATED_TRACKS_CACHE = new LinkedHashMap<>();
    private static final Map<String, MusicModels.HomeFeed> RELATED_FEED_CACHE = new LinkedHashMap<>();

    private FrameLayout playerBackdropFrame;
    private ImageView blurredBgView;
    private SurfaceView bgVideoSurface;
    private View bgScrimView;
    private View vinylSpindleView;
    private ObjectAnimator vinylSpinAnim;
    private CustomPlayerSeekBar customSeekBar;
    private PlayerThemeViews.ArcDialSeekView arcDialSeekView;
    private PlayerThemeViews.SpectrumWaveView spectrumWaveView;
    private PlayerThemeViews.StudioLightingBackdropView studioLightingView;
    private Bitmap cachedGlassBlurBmp;
    private Bitmap cachedGlassBlurSrc;
    private View cineHeroFadeView;
    private LinearLayout cineLyricsBox;
    private TextView cineLine1Tv;
    private TextView cineLine2Tv;
    private LyricsClient.LyricsResult activeInlineLyrics;
    private String inlineLyricsVid = "";
    private ImageView minBtn;
    private ImageView menuBtn;
    private LinearLayout svPill;
    private LinearLayout infoTextCol;
    private FrameLayout quickDlWrap;
    private FrameLayout playWrap;
    private ImageView prevBtn;
    private ImageView nextBtn;
    private ImageView cardStackLeft;
    private ImageView cardStackRight;
    private PlayerThemeViews.VinylDiscView sleeveVinylView;
    private PlayerThemeViews.RetroRgbFrameView retroRgbFrameView;
    private int activeMoodThemeOverride = -1;
    private String moodAudioRefinedVid = "";
    private LinearLayout stageLyricsBox;
    private TextView stagePrevTv;
    private TextView stageCurrTv;
    private TextView stageNextTv;
    private ImageView stageMiniThumb;
    private TextView bentoNowPlayingBadge;
    private View sheetBackdropView;
    private Bitmap lastLoadedArtBmp;
    private LinearLayout root;
    private LinearLayout topBar;
    private FrameLayout stageWrap;
    private LinearLayout infoRow;
    private LinearLayout timeRow;
    private LinearLayout controls;
    private LinearLayout bottomTabs;
    private TextView songToggleBtn;
    private TextView videoToggleBtn;
    private FrameLayout artCardWrap;
    private ImageView albumArtView;
    private FrameLayout videoCardWrap;
    private SurfaceView videoSurfaceView;
    private LinearLayout videoOverlayBar;
    private TextView qualityBadgeTv;
    private ImageView fullscreenBtn;
    private ImageView fsPlayPauseBtn;
    private FrameLayout fsOverlayLayer;
    private TextView fsTitleTv;
    private TextView fsArtistTv;
    private TextView fsQualityTv;
    private SeekBar fsSeekBar;
    private TextView fsElapsedTv;
    private TextView fsDurationTv;
    private boolean portraitOverlayVisible = true;
    private boolean videoBgZoomActive = false;
    private int portraitTopPad = 0;
    private int fsAspectMode = MusicPlayerStylePrefs.FS_ASPECT_FIT;
    private TextView fsAspectTv;
    private TextView fsAspectHudTv;
    private final Runnable fsAspectHudHide = new Runnable() {
        @Override
        public void run() {
            if (fsAspectHudTv != null) {
                fsAspectHudTv.animate().alpha(0f).setDuration(220).withEndAction(new Runnable() {
                    @Override public void run() {
                        if (fsAspectHudTv != null) fsAspectHudTv.setVisibility(View.GONE);
                    }
                }).start();
                    }
                    }
    };
    private TextView zoomBgChipTv;
    private TextView videoBgExitPill;
    private Bitmap cachedCustomWpBmp;
    private long cachedCustomWpMtime = -1L;
    private int cachedCustomWpBlur = -1;
    private boolean customWpLoading = false;
    private final AudioReactiveEngine audioReactiveEngine = new AudioReactiveEngine();
    private final float[] audioBandsBuf = new float[AudioReactiveEngine.BAND_COUNT];
    private final Runnable audioReactiveTicker = new Runnable() {
        @Override
        public void run() {
            if (isFinishing()) return;
            boolean playing = engine != null && engine.isPlaying();
            audioReactiveEngine.setPlaying(playing);
            boolean needSpec = (spectrumWaveView != null && spectrumWaveView.getVisibility() == View.VISIBLE);
            boolean needStudio = (studioLightingView != null && studioLightingView.getVisibility() == View.VISIBLE);
            boolean needRetro = (retroRgbFrameView != null && retroRgbFrameView.getVisibility() == View.VISIBLE);
            int effSb = resolveEffectiveSeekBarStyle();
            boolean needSeekAudio = (customSeekBar != null && customSeekBar.getVisibility() == View.VISIBLE
                    && CustomPlayerSeekBar.isAudioReactiveStyle(effSb));
            boolean needAudio = needSpec || needStudio || needRetro || needSeekAudio;
            int effTheme = getEffectivePlayerTheme();
            if (needAudio) {
                audioReactiveEngine.getBands(audioBandsBuf);
                float beat = playing ? audioReactiveEngine.getBeatEnergy() : 0f;
                if (needStudio) {
                    studioLightingView.updateAudio(audioBandsBuf, beat, playing);
                    }
                if (needSpec) {
                    spectrumWaveView.updateAudioBands(audioBandsBuf, playing);
                    }
                if (needRetro) {
                    retroRgbFrameView.setPlaying(playing);
                    retroRgbFrameView.setBeatEnergy(beat);
                    }
                if (needSeekAudio) {
                    customSeekBar.updateAudioState(audioBandsBuf, beat, playing);
                    }
                if (playWrap != null) {
                    if (playing && (effTheme == MusicPlayerStylePrefs.THEME_RETRO
                            || effTheme == MusicPlayerStylePrefs.THEME_SPEC)) {
                        float sc = 1.0f + beat * 0.065f;
                        playWrap.setScaleX(sc);
                        playWrap.setScaleY(sc);
                    } else if (playWrap.getScaleX() != 1.0f) {
                        playWrap.setScaleX(1.0f);
                        playWrap.setScaleY(1.0f);
                    }
                    }
            } else if (playWrap != null && playWrap.getScaleX() != 1.0f) {
                        playWrap.setScaleX(1.0f);
                        playWrap.setScaleY(1.0f);
                    }
            uiHandler.postDelayed(this, playing && needAudio ? 22L : 140L);
                    }
    };
    private final Runnable videoOverlayAutoHide = new Runnable() {
        @Override
        public void run() {
            if (isFinishing() || userSeeking || !videoMode) return;
            if (engine != null && !engine.isPlaying()) return;
            if (videoFullscreen) {
                setFsOverlayVisible(false);
            } else {
                setPortraitOverlayVisible(false);
                    }
                    }
    };
    private TextView titleTv;
    private TextView artistTv;
    private ImageView likeBtn;
    private ImageView quickDownloadBtn;
    private TextView quickDlPctTv;
    private final MusicDownloadManager.ProgressListener dlProgressListener = new MusicDownloadManager.ProgressListener() {
        @Override
        public void onMusicDownloadsChanged() {
            uiHandler.post(new Runnable() {
        @Override
        public void run() {
                    if (!isFinishing()) updateQuickDownloadBadge();
                    }
            });
                    }
    };
    private SeekBar seekBar;
    private TextView elapsedTv;
    private TextView durationTv;
    private ImageView shuffleBtn;
    private View shuffleDot;
    private ImageView playPauseIcon;
    private ProgressBar loadingSpinner;
    private ImageView repeatBtn;
    private TextView repeatOneBadge;

    private final Runnable progressTicker = new Runnable() {
        @Override
        public void run() {
            syncUiState();
            uiHandler.postDelayed(this, 450);
                    }
    };

        @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ThemeManager.styleWindowWithStatusBar(this, !isPlayerDarkCanvas());
        getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));

        engine = PlayerEngine.get(this);
        engine.setMusicSession(true);

        buildUi();
        setContentView(playerBackdropFrame);

        handleIntent(getIntent());
                    }

        @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
                    }

    private void handleIntent(Intent intent) {
        if (intent == null) return;
        boolean resumeOnly = intent.getBooleanExtra(EXTRA_RESUME_CURRENT, false);
        KaiTubeModels.VideoItem extra = (KaiTubeModels.VideoItem) intent.getSerializableExtra(EXTRA_VIDEO);

        if (resumeOnly && engine.getCurrentVideo() != null) {
            currentItem = engine.getCurrentVideo();
            currentTrack = MusicModels.Track.fromVideoItem(currentItem);
            videoMode = !engine.isAudioOnlyMode();
            applySongVideoModeUi();
            bindTrackMetadata(currentTrack);
            syncUiState();
            return;
                    }

        if (extra != null) {
            boolean forceLoad = intent.getBooleanExtra(EXTRA_FORCE_LOAD, false);
            KaiTubeModels.VideoItem playing = engine.getCurrentVideo();
            boolean sameTrack = playing != null && playing.id != null && playing.id.equals(extra.id);
            boolean alreadyActive = sameTrack && !forceLoad
                    && (engine.isPlaying() || engine.isBuffering() || engine.getCurrentDetails() != null);
            currentItem = extra;
            currentTrack = MusicModels.Track.fromVideoItem(extra);
            bindTrackMetadata(currentTrack);

            if (!alreadyActive) {
                loadAndPlayItem(extra);
            } else {
            videoMode = !engine.isAudioOnlyMode();
            applySongVideoModeUi();
            syncUiState();
                    }
        } else if (engine.getCurrentVideo() != null) {
            currentItem = engine.getCurrentVideo();
            currentTrack = MusicModels.Track.fromVideoItem(currentItem);
            bindTrackMetadata(currentTrack);
            syncUiState();
                    }
                    }

    private void loadAndPlayItem(final KaiTubeModels.VideoItem item) {
        if (item == null || item.url == null || item.url.isEmpty()) return;
        final int seq = ++loadRequestSeq;
        if (seekBar != null) seekBar.setProgress(0);
        if (customSeekBar != null) customSeekBar.setProgress(0);
        if (elapsedTv != null) elapsedTv.setText("0:00");
        if (durationTv != null) durationTv.setText(MusicModels.formatDuration(item.durationSec));

        // 1. Instant 0ms local offline playback when track is saved in Offline Music
        if (!videoMode && item.id != null) {
            KaiTubeModels.DownloadItem localDl = MusicDownloadManager.get(this)
                    .toLocalDownloadItem(MusicModels.Track.fromVideoItem(item));
            if (localDl != null) {
                streamResolving = false;
                setLoading(false);
        engine.setMusicSession(true);
                engine.setAudioOnlyFlagOnly(true);
                engine.playLocalFile(localDl, 0L);
                int audioSessId = engine.getAudioSessionId();
                MusicEqualizerManager.get(this).attachToSession(audioSessId);
                audioReactiveEngine.attach(audioSessId);
                uiHandler.removeCallbacks(audioReactiveTicker);
                uiHandler.post(audioReactiveTicker);
            syncUiState();
            return;
                    }
                    }

        // 2. Instant <200ms RAM-cache playback if already pre-resolved
        if (!videoMode && item.id != null) {
            KaiTubeModels.StreamDetails cached = engine.consumePreResolved(item.id);
            if (cached != null) {
                streamResolving = false;
        engine.setMusicSession(true);
                engine.setAudioOnlyFlagOnly(true);
                KaiTubeModels.StreamFormat fmt = engine.pickBestFormat(cached,
                        ThemeManager.defaultQuality(MusicPlayerActivity.this));
                engine.playStream(cached, fmt, 0L);
                MusicEqualizerManager.get(MusicPlayerActivity.this).attachToSession(engine.getAudioSessionId());
            syncUiState();
            return;
                    }
                    }

        // 3. Clean network resolve with strict streamResolving guard (zero false Pause flash)
        streamResolving = true;
        setLoading(true);
        YouTubeRepository.fetchVideoDetails(item.url, new YouTubeRepository.Callback<KaiTubeModels.StreamDetails>() {
        @Override
            public void onSuccess(final KaiTubeModels.StreamDetails result) {
            uiHandler.post(new Runnable() {
        @Override
        public void run() {
                        if (isFinishing() || seq != loadRequestSeq) return;
        engine.setMusicSession(true);
                        engine.setAudioOnlyFlagOnly(!videoMode);
                        KaiTubeModels.StreamFormat fmt = engine.pickBestFormat(result,
                        ThemeManager.defaultQuality(MusicPlayerActivity.this));
                        engine.playStream(result, fmt, 0L);
                streamResolving = false;
                MusicEqualizerManager.get(MusicPlayerActivity.this).attachToSession(engine.getAudioSessionId());
                        if (videoMode) {
                            SurfaceView targetSv = (videoBgZoomActive && bgVideoSurface != null) ? bgVideoSurface : videoSurfaceView;
                            if (targetSv != null) engine.attachSurfaceView(targetSv);
                            if (videoBgZoomActive) {
                                layoutBgVideoSurface();
                                uiHandler.postDelayed(new Runnable() {
                                    @Override public void run() { if (!isFinishing() && videoBgZoomActive) layoutBgVideoSurface(); }
                                }, 450);
                    }
                    }
                        if (result.video != null) {
                            mergeFetchedVideoMetadata(result.video);
            bindTrackMetadata(currentTrack);
                    }
            syncUiState();
                    }
            });
                    }

        @Override
            public void onError(final String message) {
            uiHandler.post(new Runnable() {
        @Override
        public void run() {
                        if (isFinishing() || seq != loadRequestSeq) return;
                streamResolving = false;
                setLoading(false);
                        Toast.makeText(MusicPlayerActivity.this,
                                "Playback error: " + message, Toast.LENGTH_SHORT).show();
                    }
            });
                    }
            });
                    }

        @Override
    protected void onResume() {
        super.onResume();
        syncPlayerSystemBars();
        engine.setTrackPreparingListener(new PlayerEngine.TrackPreparingListener() {
        @Override
            public void onTrackPreparing(final KaiTubeModels.VideoItem upcoming) {
            uiHandler.post(new Runnable() {
        @Override
        public void run() {
                        if (isFinishing() || upcoming == null) return;
                        currentItem = upcoming;
                        currentTrack = MusicModels.Track.fromVideoItem(upcoming);
            bindTrackMetadata(currentTrack);
                        seekBar.setProgress(0);
                        elapsedTv.setText("0:00");
                        durationTv.setText(MusicModels.formatDuration(upcoming.durationSec));
        streamResolving = true;
        setLoading(true);
                    }
            });
                    }
            });
                engine.setTrackChangeListener(new PlayerEngine.TrackChangeListener() {
        @Override
            public void onTrackChanged(final KaiTubeModels.StreamDetails details) {
            uiHandler.post(new Runnable() {
        @Override
        public void run() {
                        if (isFinishing() || details == null || details.video == null) return;
                streamResolving = false;
                        mergeFetchedVideoMetadata(details.video);
            bindTrackMetadata(currentTrack);
                        if (videoMode) {
                            SurfaceView targetSv = (videoBgZoomActive && bgVideoSurface != null) ? bgVideoSurface : videoSurfaceView;
                            if (targetSv != null) engine.attachSurfaceView(targetSv);
                            if (videoBgZoomActive) {
                                layoutBgVideoSurface();
                                uiHandler.postDelayed(new Runnable() {
                                    @Override public void run() { if (!isFinishing() && videoBgZoomActive) layoutBgVideoSurface(); }
                                }, 450);
                    }
                    }
            syncUiState();
                    }
            });
                    }
            });
                        if (videoMode) {
                            SurfaceView targetSv = (videoBgZoomActive && bgVideoSurface != null) ? bgVideoSurface : videoSurfaceView;
                            if (targetSv != null) engine.attachSurfaceView(targetSv);
            if (videoBgZoomActive) layoutBgVideoSurface();
                    }
                int audioSessId = engine.getAudioSessionId();
                MusicEqualizerManager.get(this).attachToSession(audioSessId);
                audioReactiveEngine.attach(audioSessId);
                uiHandler.removeCallbacks(audioReactiveTicker);
                uiHandler.post(audioReactiveTicker);
            syncUiState();
        uiHandler.removeCallbacks(progressTicker);
        uiHandler.removeCallbacks(videoOverlayAutoHide);
        uiHandler.post(progressTicker);
        updateVideoQualityBadge();
        updateQuickDownloadBadge();
        if (!MusicPlayerStylePrefs.isAutoMoodThemeEnabled(this)) {
            activeMoodThemeOverride = -1;
        } else if (currentTrack != null && activeMoodThemeOverride < 0) {
            activeMoodThemeOverride = SongMoodThemeMapper.pickTheme(currentTrack, currentAmbientColor);
                    }
        if (MusicPlayerStylePrefs.isDynamicSongAccentEnabled(this) && lastLoadedArtBmp != null && !lastLoadedArtBmp.isRecycled()) {
            currentSongAccent = MusicColorExtractor.extractVibrantAccent(
                    lastLoadedArtBmp, ThemeManager.accent(this), !isPlayerDarkCanvas());
                    }
        applyPlayerStylePrefs();
        MusicDownloadManager.get(this).addProgressListener(dlProgressListener);
                    }

        @Override
    protected void onPause() {
        super.onPause();
        uiHandler.removeCallbacks(progressTicker);
                uiHandler.removeCallbacks(audioReactiveTicker);
        audioReactiveEngine.pauseAnalysis();
        if (customSeekBar != null) customSeekBar.setPlaying(false);
        if (spectrumWaveView != null) spectrumWaveView.setPlaying(false);
        if (studioLightingView != null) studioLightingView.setPlaying(false);
        engine.setTrackPreparingListener(null);
        MusicDownloadManager.get(this).removeProgressListener(dlProgressListener);
        if (vinylSpinAnim != null && vinylSpinAnim.isRunning()) vinylSpinAnim.pause();
                    }

        @Override
    protected void onDestroy() {
        audioReactiveEngine.release();
        super.onDestroy();
                    }

        @Override
    public void onBackPressed() {
            if (videoFullscreen) {
            setVideoFullscreen(false);
            return;
                    }
                            if (videoBgZoomActive) {
            setVideoBgZoomActive(false);
            return;
                    }
        super.onBackPressed();
        AnimKit.transitionMusicPlayerClose(this);
                    }

    // ==================== BUILD FLAGSHIP UI ====================

    private float dismissCornerPx = 0f;

    private boolean isTouchNearView(View v, float rawX, float rawY, int padPx) {
        if (v == null || v.getVisibility() != View.VISIBLE || v.getWidth() <= 0 || v.getHeight() <= 0) return false;
        int[] loc = new int[2];
        v.getLocationOnScreen(loc);
        return rawX >= (loc[0] - padPx) && rawX <= (loc[0] + v.getWidth() + padPx)
                && rawY >= (loc[1] - padPx) && rawY <= (loc[1] + v.getHeight() + padPx);
    }

    private void applyDismissProgress(float dyPx) {
        if (playerBackdropFrame == null) return;
        float w = playerBackdropFrame.getWidth() > 0 ? playerBackdropFrame.getWidth() : getResources().getDisplayMetrics().widthPixels;
        float h = playerBackdropFrame.getHeight() > 0 ? playerBackdropFrame.getHeight() : getResources().getDisplayMetrics().heightPixels;
        float clampedDy = Math.max(0f, dyPx);
        float frac = Math.min(1f, clampedDy / Math.max(1f, h * 0.65f));
        float sc = 1f - frac * 0.08f; // Symmetric 4% inset on left & 4% on right
        playerBackdropFrame.setPivotX(w * 0.5f);
        playerBackdropFrame.setPivotY(0f);
        playerBackdropFrame.setTranslationX(0f);
        playerBackdropFrame.setTranslationY(clampedDy);
        playerBackdropFrame.setScaleX(sc);
        playerBackdropFrame.setScaleY(sc);
        playerBackdropFrame.setAlpha(1f);
        dismissCornerPx = frac * UiKit.dp(this, 32);
        playerBackdropFrame.invalidateOutline();
    }

    private void animateDismissSnapBack() {
        if (playerBackdropFrame == null) return;
        final float startCorner = dismissCornerPx;
        final PathInterpolator spring = new PathInterpolator(0.22f, 1.0f, 0.36f, 1.0f);
        playerBackdropFrame.animate()
                .translationX(0f)
                .translationY(0f)
                .scaleX(1f)
                .scaleY(1f)
                .alpha(1f)
                .setDuration(250L)
                .setInterpolator(spring)
                .start();
        if (startCorner > 0.5f) {
            android.animation.ValueAnimator va = android.animation.ValueAnimator.ofFloat(startCorner, 0f);
            va.setDuration(250L);
            va.setInterpolator(spring);
            va.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(android.animation.ValueAnimator animation) {
                    dismissCornerPx = (Float) animation.getAnimatedValue();
                    if (playerBackdropFrame != null) playerBackdropFrame.invalidateOutline();
                }
            });
            va.start();
        } else {
            dismissCornerPx = 0f;
            playerBackdropFrame.invalidateOutline();
        }
    }

    private void animateDismissClose() {
        if (playerBackdropFrame == null) {
            finish();
            overridePendingTransition(0, 0);
            return;
        }
        float w = playerBackdropFrame.getWidth() > 0 ? playerBackdropFrame.getWidth() : getResources().getDisplayMetrics().widthPixels;
        float h = playerBackdropFrame.getHeight() > 0 ? playerBackdropFrame.getHeight() : getResources().getDisplayMetrics().heightPixels;
        playerBackdropFrame.setPivotX(w * 0.5f);
        playerBackdropFrame.setPivotY(0f);
        dismissCornerPx = UiKit.dp(this, 32);
        playerBackdropFrame.invalidateOutline();
        final PathInterpolator ease = new PathInterpolator(0.22f, 1.0f, 0.36f, 1.0f);
        playerBackdropFrame.animate()
                .translationX(0f)
                .translationY(h)
                .scaleX(0.90f)
                .scaleY(0.90f)
                .alpha(0.85f)
                .setDuration(220L)
                .setInterpolator(ease)
                .withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        finish();
                        overridePendingTransition(0, 0);
                    }
                })
                .start();
    }

    private final class SwipeDismissFrameLayout extends FrameLayout {
        private float downX, downY;
        private boolean tracking = false;
        private boolean draggingDown = false;
        private VelocityTracker vt;
        private final float slopPx;
        private final float dismissDistPx;
        private final float quickFlickDistPx;
        private final int seekPadPx;

        SwipeDismissFrameLayout(android.content.Context ctx) {
            super(ctx);
            slopPx = UiKit.dp(ctx, 12);
            dismissDistPx = UiKit.dp(ctx, 112);
            quickFlickDistPx = UiKit.dp(ctx, 48);
            seekPadPx = UiKit.dp(ctx, 18);
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent ev) {
            if (videoFullscreen) return false;
            int a = ev.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) {
                draggingDown = false;
                downX = ev.getRawX();
                downY = ev.getRawY();
                // Never steal touches from seekbars
                boolean onSeek = isTouchNearView(seekBar, downX, downY, seekPadPx)
                        || isTouchNearView(customSeekBar, downX, downY, seekPadPx);
                tracking = !onSeek;
                if (vt != null) { vt.recycle(); vt = null; }
                if (tracking) {
                    vt = VelocityTracker.obtain();
                    vt.addMovement(ev);
                }
                return false;
            } else if (a == MotionEvent.ACTION_MOVE && tracking) {
                if (vt != null) vt.addMovement(ev);
                float dx = ev.getRawX() - downX;
                float dy = ev.getRawY() - downY;
                if (Math.abs(dx) > slopPx && Math.abs(dx) >= Math.abs(dy)) {
                    // Horizontal gesture (e.g. artwork swipe next/prev) — let child handle it
                    tracking = false;
                    return false;
                }
                if (dy > slopPx && dy > Math.abs(dx) * 1.35f) {
                    draggingDown = true;
                    animate().cancel();
                    return true;
                }
            } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                tracking = false;
                draggingDown = false;
                if (vt != null) { vt.recycle(); vt = null; }
            }
            return false;
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            if (videoFullscreen) return super.onTouchEvent(ev);
            int a = ev.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) {
                downX = ev.getRawX();
                downY = ev.getRawY();
                tracking = !isTouchNearView(seekBar, downX, downY, seekPadPx)
                        && !isTouchNearView(customSeekBar, downX, downY, seekPadPx);
                draggingDown = false;
                if (vt != null) { vt.recycle(); vt = null; }
                if (tracking) {
                    vt = VelocityTracker.obtain();
                    vt.addMovement(ev);
                }
                return tracking;
            } else if (a == MotionEvent.ACTION_MOVE && (tracking || draggingDown)) {
                if (vt != null) vt.addMovement(ev);
                float dx = ev.getRawX() - downX;
                float dy = ev.getRawY() - downY;
                if (!draggingDown && dy > slopPx && dy > Math.abs(dx) * 1.35f) {
                    draggingDown = true;
                    animate().cancel();
                }
                if (draggingDown) {
                    applyDismissProgress(dy);
                    return true;
                }
            } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                if (draggingDown) {
                    float dy = ev.getRawY() - downY;
                    float velY = 0f;
                    if (vt != null) {
                        vt.addMovement(ev);
                        vt.computeCurrentVelocity(1000);
                        velY = vt.getYVelocity();
                        vt.recycle();
                        vt = null;
                    }
                    draggingDown = false;
                    tracking = false;
                    boolean shouldDismiss = (a == MotionEvent.ACTION_UP)
                            && (dy > dismissDistPx || (velY > 1100f && dy > quickFlickDistPx));
                    if (shouldDismiss) {
                        animateDismissClose();
                    } else {
                        animateDismissSnapBack();
                    }
                    return true;
                }
                tracking = false;
                if (vt != null) { vt.recycle(); vt = null; }
            }
            return super.onTouchEvent(ev);
        }
    }

    private void buildUi() {
        playerBackdropFrame = new SwipeDismissFrameLayout(this);
        playerBackdropFrame.setBackgroundColor(0xFF0A0B0E);
        playerBackdropFrame.setClipToOutline(true);
        playerBackdropFrame.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dismissCornerPx);
            }
        });

        blurredBgView = new ImageView(this);
        blurredBgView.setScaleType(ImageView.ScaleType.MATRIX);
        blurredBgView.setVisibility(View.GONE);
        blurredBgView.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
        @Override
            public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int orr, int ob) {
                if ((r - l) != (orr - ol) || (b - t) != (ob - ot)) {
                    applyCustomWallpaperMatrix();
                    }
                    }
            });
        playerBackdropFrame.addView(blurredBgView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        bgVideoSurface = new SurfaceView(this);
        bgVideoSurface.setVisibility(View.GONE);
        FrameLayout.LayoutParams bgVidLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT);
        bgVidLp.gravity = Gravity.CENTER;
        playerBackdropFrame.addView(bgVideoSurface, bgVidLp);
        playerBackdropFrame.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
        @Override
            public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int orr, int ob) {
                if (videoBgZoomActive && ((r - l) != (orr - ol) || (b - t) != (ob - ot))) {
                                layoutBgVideoSurface();
                    }
                    }
            });

        bgScrimView = new View(this);
        bgScrimView.setBackgroundColor(0xAA08090D);
        bgScrimView.setVisibility(View.GONE);
        playerBackdropFrame.addView(bgScrimView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        studioLightingView = new PlayerThemeViews.StudioLightingBackdropView(this);
        studioLightingView.setVisibility(View.GONE);
        playerBackdropFrame.addView(studioLightingView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        spectrumWaveView = new PlayerThemeViews.SpectrumWaveView(this);
        spectrumWaveView.setVisibility(View.GONE);
        FrameLayout.LayoutParams swLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, UiKit.dp(this, 124));
        swLp.gravity = Gravity.BOTTOM;
        playerBackdropFrame.addView(spectrumWaveView, swLp);

        sheetBackdropView = new View(this);
        sheetBackdropView.setVisibility(View.GONE);
        FrameLayout.LayoutParams shBgLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, UiKit.dp(this, 370));
        shBgLp.gravity = Gravity.BOTTOM;
        playerBackdropFrame.addView(sheetBackdropView, shBgLp);

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        playerBackdropFrame.addView(root, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        applyAmbientGradient(currentAmbientColor);

        portraitTopPad = UiKit.statusBarHeight(this) + UiKit.dp(this, 8);
        root.setPadding(UiKit.dp(this, 20), portraitTopPad, UiKit.dp(this, 20), UiKit.dp(this, 20));

        // 1. Top Bar: Minimize Chevron | Song/Video Pill | 3-dot Menu
        topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);

        minBtn = UiKit.iconButton(this, R.drawable.ic_chevron_down, 24, 42,
                Color.WHITE, new Runnable() {
        @Override
        public void run() {
                        finish();
                        AnimKit.transitionMusicPlayerClose(MusicPlayerActivity.this);
                    }
            });
        topBar.addView(minBtn);

        View sp1 = new View(this);
        sp1.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
        topBar.addView(sp1);

        // Song | Video Switch Pill
        svPill = new LinearLayout(this);
        svPill.setOrientation(LinearLayout.HORIZONTAL);
        svPill.setGravity(Gravity.CENTER_VERTICAL);
        svPill.setBackground(UiKit.roundedRect(0x38000000, UiKit.dp(this, 18), 1, 0x26FFFFFF));
        int pp = UiKit.dp(this, 3);
        svPill.setPadding(pp, pp, pp, pp);

        songToggleBtn = makeToggleSegment("Song", true);
        videoToggleBtn = makeToggleSegment("Video", false);
        songToggleBtn.setOnClickListener(new View.OnClickListener() {
        @Override
            public void onClick(View v) {
                switchSongVideo(false);
                    }
            });
        videoToggleBtn.setOnClickListener(new View.OnClickListener() {
        @Override
            public void onClick(View v) {
                switchSongVideo(true);
                    }
            });
        svPill.addView(songToggleBtn);
        svPill.addView(videoToggleBtn);
        topBar.addView(svPill);

        View sp2 = new View(this);
        sp2.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
        topBar.addView(sp2);

        menuBtn = UiKit.iconButton(this, R.drawable.ic_more, 21, 42,
                Color.WHITE, new Runnable() {
        @Override
        public void run() {
                        showPlayerMenu();
                    }
            });
        topBar.addView(menuBtn);

        root.addView(topBar, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        // 2. Center Stage (Breathing 1:1 Album Art OR 16:9 Live Video)
        stageWrap = new FrameLayout(this);
        LinearLayout.LayoutParams stageLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        stageLp.topMargin = UiKit.dp(this, 14);
        stageLp.bottomMargin = UiKit.dp(this, 14);

        int screenW = getResources().getDisplayMetrics().widthPixels;
        int artDim = Math.min(screenW - UiKit.dp(this, 52), UiKit.dp(this, 336));
        final int artRad = UiKit.dp(this, 20);

        artCardWrap = new FrameLayout(this);
        artCardWrap.setBackgroundColor(0xFF16181F);
        artCardWrap.setElevation(UiKit.dp(this, 18));
        artCardWrap.setClipToOutline(true);
        artCardWrap.setOutlineProvider(new ViewOutlineProvider() {
        @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), artRad);
                    }
            });
        albumArtView = new ImageView(this);
        albumArtView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        artCardWrap.addView(albumArtView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        vinylSpindleView = new View(this);
        vinylSpindleView.setBackground(UiKit.circle(0xFF101218, UiKit.dp(this, 3), 0x88FFFFFF));
        vinylSpindleView.setVisibility(View.GONE);
        FrameLayout.LayoutParams vspLp = new FrameLayout.LayoutParams(UiKit.dp(this, 34), UiKit.dp(this, 34));
        vspLp.gravity = Gravity.CENTER;
        artCardWrap.addView(vinylSpindleView, vspLp);

        cineHeroFadeView = new View(this);
        cineHeroFadeView.setVisibility(View.GONE);
        FrameLayout.LayoutParams cfLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, UiKit.dp(this, 96));
        cfLp.gravity = Gravity.BOTTOM;
        artCardWrap.addView(cineHeroFadeView, cfLp);

        final float[] artDownX = {0f};
        final float[] artDownY = {0f};
        final boolean[] artHorizDragging = {false};
        final float swipeThreshPx = UiKit.dp(this, 64);
        final float dragSlopPx = UiKit.dp(this, 10);
        final PathInterpolator flowSpring = new PathInterpolator(0.22f, 1.0f, 0.36f, 1.0f);
        artCardWrap.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent ev) {
                int a = ev.getActionMasked();
                if (a == MotionEvent.ACTION_DOWN) {
                    artDownX[0] = ev.getRawX();
                    artDownY[0] = ev.getRawY();
                    artHorizDragging[0] = false;
                    artCardWrap.animate().cancel();
                    return true;
                } else if (a == MotionEvent.ACTION_MOVE) {
                    float dx = ev.getRawX() - artDownX[0];
                    float dy = ev.getRawY() - artDownY[0];
                    if (!artHorizDragging[0] && Math.abs(dx) > dragSlopPx && Math.abs(dx) >= Math.abs(dy)) {
                        artHorizDragging[0] = true;
                        v.getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    if (artHorizDragging[0]) {
                        artCardWrap.setTranslationX(dx * 0.52f);
                        artCardWrap.setRotation(Math.max(-6f, Math.min(6f, dx * 0.015f)));
                        float sc = Math.max(0.94f, 1f - Math.abs(dx) * 0.00018f);
                        artCardWrap.setScaleX(sc);
                        artCardWrap.setScaleY(sc);
                    }
                    return true;
                } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                    float dx = ev.getRawX() - artDownX[0];
                    artCardWrap.animate()
                            .translationX(0f)
                            .rotation(0f)
                            .scaleX(1f)
                            .scaleY(1f)
                            .setDuration(240L)
                            .setInterpolator(flowSpring)
                            .start();
                    if (a == MotionEvent.ACTION_UP && artHorizDragging[0] && Math.abs(dx) >= swipeThreshPx) {
                        if (dx < 0) {
                            if (!engine.playNextInQueue()) {
                                Toast.makeText(MusicPlayerActivity.this, "End of queue", Toast.LENGTH_SHORT).show();
                            }
                        } else {
                            engine.playPrevious();
                        }
                    }
                    artHorizDragging[0] = false;
                    return true;
                }
                return false;
            }
        });

        // Theme 6 (Card Stack): Left & Right depth-peek cards behind main artwork
        int peekSz = UiKit.dp(this, 196);
        final int peekRad = UiKit.dp(this, 24);
        cardStackLeft = new ImageView(this);
        cardStackLeft.setScaleType(ImageView.ScaleType.CENTER_CROP);
        cardStackLeft.setAlpha(0.55f);
        cardStackLeft.setClipToOutline(true);
        cardStackLeft.setOutlineProvider(new ViewOutlineProvider() {
        @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), peekRad);
                    }
            });
        cardStackLeft.setVisibility(View.GONE);
        FrameLayout.LayoutParams cslLp = new FrameLayout.LayoutParams(peekSz, peekSz);
        cslLp.gravity = Gravity.CENTER_VERTICAL | Gravity.START;
        cslLp.leftMargin = -UiKit.dp(this, 118);
        stageWrap.addView(cardStackLeft, cslLp);

        cardStackRight = new ImageView(this);
        cardStackRight.setScaleType(ImageView.ScaleType.CENTER_CROP);
        cardStackRight.setAlpha(0.55f);
        cardStackRight.setClipToOutline(true);
        cardStackRight.setOutlineProvider(new ViewOutlineProvider() {
        @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), peekRad);
                    }
            });
        cardStackRight.setVisibility(View.GONE);
        FrameLayout.LayoutParams csrLp = new FrameLayout.LayoutParams(peekSz, peekSz);
        csrLp.gravity = Gravity.CENTER_VERTICAL | Gravity.END;
        csrLp.rightMargin = -UiKit.dp(this, 118);
        stageWrap.addView(cardStackRight, csrLp);

        // Theme 9 (Vinyl Disc): Centered spinning grooved vinyl record with circular album art inside
        sleeveVinylView = new PlayerThemeViews.VinylDiscView(this);
        sleeveVinylView.setVisibility(View.GONE);
        int vinylSz = UiKit.dp(this, 268);
        FrameLayout.LayoutParams svLp = new FrameLayout.LayoutParams(vinylSz, vinylSz);
        svLp.gravity = Gravity.CENTER;
        stageWrap.addView(sleeveVinylView, svLp);

        // Theme 10 (Bento Grid): "NOW PLAYING" badge inside artwork tile
        bentoNowPlayingBadge = UiKit.label(this, "NOW PLAYING", 10f, Color.WHITE, UiKit.fontBold(this));
        bentoNowPlayingBadge.setLetterSpacing(0.10f);
        bentoNowPlayingBadge.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 5), UiKit.dp(this, 10), UiKit.dp(this, 5));
        bentoNowPlayingBadge.setBackground(UiKit.roundedRect(0x88000000, UiKit.dp(this, 14), 0, 0));
        bentoNowPlayingBadge.setVisibility(View.GONE);
        FrameLayout.LayoutParams bnLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        bnLp.gravity = Gravity.TOP | Gravity.START;
        bnLp.setMargins(UiKit.dp(this, 12), UiKit.dp(this, 12), 0, 0);
        artCardWrap.addView(bentoNowPlayingBadge, bnLp);

        // Theme 12 (Retro Party): Animated multi-color glowing RGB frame behind artwork
        retroRgbFrameView = new PlayerThemeViews.RetroRgbFrameView(this);
        retroRgbFrameView.setVisibility(View.GONE);
        int rgbPad = UiKit.dp(this, 16);
        FrameLayout.LayoutParams rgbLp = new FrameLayout.LayoutParams(artDim + rgbPad, artDim + rgbPad);
        rgbLp.gravity = Gravity.CENTER;
        stageWrap.addView(retroRgbFrameView, rgbLp);

        FrameLayout.LayoutParams awLp = new FrameLayout.LayoutParams(artDim, artDim);
        awLp.gravity = Gravity.CENTER;
        stageWrap.addView(artCardWrap, awLp);

        // Theme 8 (Lyric Stage): Giant 3-line live synced lyrics stage taking center focus
        stageLyricsBox = new LinearLayout(this);
        stageLyricsBox.setOrientation(LinearLayout.VERTICAL);
        stageLyricsBox.setGravity(Gravity.CENTER_VERTICAL);
        stageLyricsBox.setPadding(UiKit.dp(this, 6), UiKit.dp(this, 12), UiKit.dp(this, 6), UiKit.dp(this, 12));
        stageLyricsBox.setVisibility(View.GONE);

        stagePrevTv = UiKit.label(this, "", 20f, 0x80FFFFFF, UiKit.fontSemiBold(this));
        stagePrevTv.setMaxLines(2);
        stagePrevTv.setEllipsize(TextUtils.TruncateAt.END);
        stagePrevTv.setLineSpacing(0f, 1.1f);
        stageLyricsBox.addView(stagePrevTv);

        stageCurrTv = UiKit.label(this, "Loading synced lyrics...", 30f, Color.WHITE, UiKit.fontBold(this));
        stageCurrTv.setMaxLines(3);
        stageCurrTv.setEllipsize(TextUtils.TruncateAt.END);
        stageCurrTv.setLineSpacing(0f, 1.08f);
        LinearLayout.LayoutParams scLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        scLp.topMargin = UiKit.dp(this, 14);
        scLp.bottomMargin = UiKit.dp(this, 14);
        stageLyricsBox.addView(stageCurrTv, scLp);

        stageNextTv = UiKit.label(this, "", 20f, 0x80FFFFFF, UiKit.fontSemiBold(this));
        stageNextTv.setMaxLines(2);
        stageNextTv.setEllipsize(TextUtils.TruncateAt.END);
        stageNextTv.setLineSpacing(0f, 1.1f);
        stageLyricsBox.addView(stageNextTv);

        stageLyricsBox.setOnClickListener(new View.OnClickListener() {
        @Override
            public void onClick(View v) {
                showLyricsSheet();
                    }
            });
        stageWrap.addView(stageLyricsBox, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // Video Stage (hidden in Song mode)
        int vidW = screenW - UiKit.dp(this, 40);
        int vidH = Math.round(vidW * 9f / 16f);
        videoCardWrap = new FrameLayout(this);
        videoCardWrap.setBackgroundColor(Color.BLACK);
        videoCardWrap.setElevation(UiKit.dp(this, 16));
        videoCardWrap.setClipToOutline(true);
        videoCardWrap.setOutlineProvider(new ViewOutlineProvider() {
        @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), UiKit.dp(MusicPlayerActivity.this, 16));
                    }
            });
        videoSurfaceView = new SurfaceView(this);
        FrameLayout.LayoutParams vsLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT);
        vsLp.gravity = Gravity.CENTER;
        videoCardWrap.addView(videoSurfaceView, vsLp);
        videoCardWrap.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
        @Override
            public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int orr, int ob) {
                if (videoFullscreen && ((r - l) != (orr - ol) || (b - t) != (ob - ot))) {
                    applyFullscreenVideoAspect();
                    }
                    }
            });

        // Portrait Video Overlay Bar (Quality chip + Fullscreen icon, auto-hides after 3s)
        videoOverlayBar = new LinearLayout(this);
        videoOverlayBar.setOrientation(LinearLayout.HORIZONTAL);
        videoOverlayBar.setGravity(Gravity.CENTER_VERTICAL);
        videoOverlayBar.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 4), UiKit.dp(this, 8), UiKit.dp(this, 4));
        videoOverlayBar.setBackground(UiKit.roundedRect(0x99000000, UiKit.dp(this, 18), 0x33FFFFFF, 1));

        qualityBadgeTv = UiKit.label(this, "HD", 11.5f, Color.WHITE, UiKit.fontBold(this));
        qualityBadgeTv.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 4), UiKit.dp(this, 10), UiKit.dp(this, 4));
        qualityBadgeTv.setBackground(UiKit.roundedRect(0x33FFFFFF, UiKit.dp(this, 12), 0, 0));
        qualityBadgeTv.setOnClickListener(new View.OnClickListener() {
        @Override
            public void onClick(View v) {
                scheduleVideoOverlayAutoHide();
                showVideoQualitySheet();
                    }
            });
        AnimKit.applyPressScale(qualityBadgeTv);
        LinearLayout.LayoutParams qbLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        qbLp.setMarginEnd(UiKit.dp(this, 6));
        videoOverlayBar.addView(qualityBadgeTv, qbLp);

        zoomBgChipTv = UiKit.label(this, "BG", 11.5f, Color.WHITE, UiKit.fontBold(this));
        zoomBgChipTv.setPadding(UiKit.dp(this, 9), UiKit.dp(this, 4), UiKit.dp(this, 9), UiKit.dp(this, 4));
        zoomBgChipTv.setBackground(UiKit.roundedRect(0x33FFFFFF, UiKit.dp(this, 12), 0, 0));
        zoomBgChipTv.setOnClickListener(new View.OnClickListener() {
        @Override
            public void onClick(View v) {
                setVideoBgZoomActive(true);
                    }
            });
        AnimKit.applyPressScale(zoomBgChipTv);
        LinearLayout.LayoutParams zbgLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        zbgLp.setMarginEnd(UiKit.dp(this, 4));
        videoOverlayBar.addView(zoomBgChipTv, zbgLp);

        fullscreenBtn = UiKit.iconButton(this, R.drawable.ic_fullscreen, 18, 32, Color.WHITE, new Runnable() {
        @Override
        public void run() {
                setVideoFullscreen(!videoFullscreen);
                    }
            });
        videoOverlayBar.addView(fullscreenBtn);

        FrameLayout.LayoutParams ovLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        ovLp.gravity = Gravity.BOTTOM | Gravity.END;
        ovLp.setMargins(0, 0, UiKit.dp(this, 10), UiKit.dp(this, 10));
        videoCardWrap.addView(videoOverlayBar, ovLp);

        // Fullscreen YouTube-Style Controller Overlay
        fsOverlayLayer = new FrameLayout(this);
        fsOverlayLayer.setBackgroundColor(0x66000000);
        fsOverlayLayer.setVisibility(View.GONE);

        LinearLayout fsTop = new LinearLayout(this);
        fsTop.setOrientation(LinearLayout.HORIZONTAL);
        fsTop.setGravity(Gravity.CENTER_VERTICAL);
        fsTop.setPadding(UiKit.dp(this, 18), UiKit.dp(this, 14), UiKit.dp(this, 18), UiKit.dp(this, 10));

        ImageView fsBackBtn = UiKit.iconButton(this, R.drawable.ic_chevron_down, 22, 40, Color.WHITE, new Runnable() {
        @Override
        public void run() {
            setVideoFullscreen(false);
                    }
            });
        fsTop.addView(fsBackBtn);

        LinearLayout fsTitleCol = new LinearLayout(this);
        fsTitleCol.setOrientation(LinearLayout.VERTICAL);
        fsTitleCol.setPadding(UiKit.dp(this, 8), 0, UiKit.dp(this, 10), 0);
        fsTitleTv = UiKit.label(this, "", 15f, Color.WHITE, UiKit.fontBold(this));
        fsTitleTv.setSingleLine(true);
        fsTitleTv.setEllipsize(TextUtils.TruncateAt.END);
        fsArtistTv = UiKit.label(this, "", 12f, 0xCCFFFFFF, UiKit.fontRegular(this));
        fsArtistTv.setSingleLine(true);
        fsArtistTv.setEllipsize(TextUtils.TruncateAt.END);
        fsTitleCol.addView(fsTitleTv);
        fsTitleCol.addView(fsArtistTv);
        fsTop.addView(fsTitleCol, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        fsQualityTv = UiKit.label(this, "HD", 12f, Color.WHITE, UiKit.fontBold(this));
        fsQualityTv.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 6), UiKit.dp(this, 12), UiKit.dp(this, 6));
        fsQualityTv.setBackground(UiKit.roundedRect(0x44FFFFFF, UiKit.dp(this, 14), 0, 0));
        fsQualityTv.setOnClickListener(new View.OnClickListener() {
        @Override
            public void onClick(View v) {
                scheduleVideoOverlayAutoHide();
                showVideoQualitySheet();
                    }
            });
        AnimKit.applyPressScale(fsQualityTv);
        LinearLayout.LayoutParams fqLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        fqLp.setMarginEnd(UiKit.dp(this, 8));
        fsTop.addView(fsQualityTv, fqLp);

        fsAspectMode = MusicPlayerStylePrefs.getFsAspectMode(this);
        fsAspectTv = UiKit.label(this, MusicPlayerStylePrefs.FS_ASPECT_LABELS[fsAspectMode], 12f, Color.WHITE, UiKit.fontBold(this));
        fsAspectTv.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 6), UiKit.dp(this, 12), UiKit.dp(this, 6));
        fsAspectTv.setBackground(UiKit.roundedRect(0x44FFFFFF, UiKit.dp(this, 14), 0, 0));
        fsAspectTv.setOnClickListener(new View.OnClickListener() {
        @Override
            public void onClick(View v) {
                fsAspectMode = (fsAspectMode + 1) % MusicPlayerStylePrefs.FS_ASPECT_LABELS.length;
                MusicPlayerStylePrefs.setFsAspectMode(MusicPlayerActivity.this, fsAspectMode);
                String lbl = MusicPlayerStylePrefs.FS_ASPECT_LABELS[fsAspectMode];
                fsAspectTv.setText(lbl);
                    applyFullscreenVideoAspect();
                showFsAspectHud("Aspect: " + lbl);
                scheduleVideoOverlayAutoHide();
                    }
            });
        AnimKit.applyPressScale(fsAspectTv);
        fsTop.addView(fsAspectTv);

        FrameLayout.LayoutParams fsTopLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        fsTopLp.gravity = Gravity.TOP;
        fsOverlayLayer.addView(fsTop, fsTopLp);

        LinearLayout fsCenter = new LinearLayout(this);
        fsCenter.setOrientation(LinearLayout.HORIZONTAL);
        fsCenter.setGravity(Gravity.CENTER);

        ImageView fsPrev = UiKit.iconButton(this, R.drawable.ic_skip_prev, 28, 52, Color.WHITE, new Runnable() {
        @Override
        public void run() {
                                engine.playPrevious();
                scheduleVideoOverlayAutoHide();
                    }
            });
        fsPrev.setBackground(UiKit.circle(0x44000000));
        fsCenter.addView(fsPrev, new LinearLayout.LayoutParams(UiKit.dp(this, 52), UiKit.dp(this, 52)));

        fsPlayPauseBtn = UiKit.iconButton(this, R.drawable.ic_pause, 34, 66, Color.WHITE, new Runnable() {
        @Override
        public void run() {
                engine.togglePlayPause();
            syncUiState();
                scheduleVideoOverlayAutoHide();
                    }
            });
        fsPlayPauseBtn.setBackground(UiKit.circle(0x66000000));
        LinearLayout.LayoutParams fppLp = new LinearLayout.LayoutParams(UiKit.dp(this, 66), UiKit.dp(this, 66));
        fppLp.setMargins(UiKit.dp(this, 36), 0, UiKit.dp(this, 36), 0);
        fsCenter.addView(fsPlayPauseBtn, fppLp);

        ImageView fsNext = UiKit.iconButton(this, R.drawable.ic_skip_next, 28, 52, Color.WHITE, new Runnable() {
        @Override
        public void run() {
                engine.playNextInQueue();
                scheduleVideoOverlayAutoHide();
                    }
            });
        fsNext.setBackground(UiKit.circle(0x44000000));
        fsCenter.addView(fsNext, new LinearLayout.LayoutParams(UiKit.dp(this, 52), UiKit.dp(this, 52)));

        FrameLayout.LayoutParams fsCenterLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        fsCenterLp.gravity = Gravity.CENTER;
        fsOverlayLayer.addView(fsCenter, fsCenterLp);

        LinearLayout fsBottom = new LinearLayout(this);
        fsBottom.setOrientation(LinearLayout.HORIZONTAL);
        fsBottom.setGravity(Gravity.CENTER_VERTICAL);
        fsBottom.setPadding(UiKit.dp(this, 18), UiKit.dp(this, 8), UiKit.dp(this, 14), UiKit.dp(this, 14));

        fsElapsedTv = UiKit.label(this, "0:00", 12f, Color.WHITE, UiKit.fontSemiBold(this));
        fsBottom.addView(fsElapsedTv);

        fsSeekBar = new SeekBar(this);
        fsSeekBar.setMax(1000);
        fsSeekBar.setProgressTintList(ColorStateList.valueOf(playerAccent()));
        fsSeekBar.setProgressBackgroundTintList(ColorStateList.valueOf(0x55FFFFFF));
        GradientDrawable fsThumb = new GradientDrawable();
        fsThumb.setShape(GradientDrawable.OVAL);
        fsThumb.setColor(Color.WHITE);
        int fsThumbSz = UiKit.dp(this, 14);
        fsThumb.setSize(fsThumbSz, fsThumbSz);
        fsSeekBar.setThumb(fsThumb);
        fsSeekBar.setThumbOffset(fsThumbSz / 2);
        fsSeekBar.setSplitTrack(false);
        fsSeekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
        @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (fromUser) {
                    long dur = engine.getDurationMs();
                    if (dur > 0) {
                        fsElapsedTv.setText(MusicModels.formatTimeCode((dur * progress / 1000L) / 1000L));
                    }
                    }
                    }
        @Override
            public void onStartTrackingTouch(SeekBar sb) {
                userSeeking = true;
        uiHandler.removeCallbacks(videoOverlayAutoHide);
                    }
        @Override
            public void onStopTrackingTouch(SeekBar sb) {
                userSeeking = false;
                    long dur = engine.getDurationMs();
                    if (dur > 0) {
                    engine.seekTo((dur * sb.getProgress()) / 1000L);
                    }
                scheduleVideoOverlayAutoHide();
                    }
            });
        LinearLayout.LayoutParams fsSbLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        fsSbLp.setMargins(UiKit.dp(this, 8), 0, UiKit.dp(this, 8), 0);
        fsBottom.addView(fsSeekBar, fsSbLp);

        fsDurationTv = UiKit.label(this, "0:00", 12f, 0xCCFFFFFF, UiKit.fontMedium(this));
        fsBottom.addView(fsDurationTv);

        ImageView fsExitBtn = UiKit.iconButton(this, R.drawable.ic_fullscreen, 20, 40, Color.WHITE, new Runnable() {
        @Override
        public void run() {
            setVideoFullscreen(false);
                    }
            });
        fsBottom.addView(fsExitBtn);

        FrameLayout.LayoutParams fsBotLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        fsBotLp.gravity = Gravity.BOTTOM;
        fsOverlayLayer.addView(fsBottom, fsBotLp);

        videoCardWrap.addView(fsOverlayLayer, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        fsAspectHudTv = UiKit.label(this, "Aspect: Fit", 13f, Color.WHITE, UiKit.fontBold(this));
        fsAspectHudTv.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 8), UiKit.dp(this, 16), UiKit.dp(this, 8));
        fsAspectHudTv.setBackground(UiKit.roundedRect(0xAA000000, UiKit.dp(this, 18), 1, 0x44FFFFFF));
        fsAspectHudTv.setVisibility(View.GONE);
        FrameLayout.LayoutParams hudLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        hudLp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        hudLp.topMargin = UiKit.dp(this, 64);
        videoCardWrap.addView(fsAspectHudTv, hudLp);

        final GestureDetector videoGestureDetector = new GestureDetector(this,
                new GestureDetector.SimpleOnGestureListener() {
        @Override
                    public boolean onDown(MotionEvent e) {
                    return true;
                    }
        @Override
                    public boolean onSingleTapConfirmed(MotionEvent e) {
            if (videoFullscreen) {
                            setFsOverlayVisible(!fsOverlayVisible);
                            if (fsOverlayVisible) scheduleVideoOverlayAutoHide();
                        } else if (MusicPlayerStylePrefs.isVideoTapBgEnabled(MusicPlayerActivity.this)) {
                setVideoBgZoomActive(true);
            } else {
                            setPortraitOverlayVisible(!portraitOverlayVisible);
                            if (portraitOverlayVisible) scheduleVideoOverlayAutoHide();
                    }
                    return true;
                    }
        @Override
                    public boolean onDoubleTap(MotionEvent e) {
                        if (videoFullscreen && engine != null) {
                    long dur = engine.getDurationMs();
                            long pos = engine.getPositionMs();
                    if (dur > 0) {
                                boolean leftSide = e.getX() < (videoCardWrap.getWidth() * 0.5f);
                                long targetPos = leftSide
                                        ? Math.max(0L, pos - 10000L)
                                        : Math.min(dur, pos + 10000L);
                                engine.seekTo(targetPos);
                                showFsAspectHud(leftSide ? "\u23EA -10s" : "+10s \u23E9");
                    }
                    return true;
                    }
                return false;
                    }
            });
        videoCardWrap.setOnTouchListener(new View.OnTouchListener() {
        @Override
            public boolean onTouch(View v, MotionEvent event) {
                return videoGestureDetector.onTouchEvent(event);
                    }
            });
        videoCardWrap.setVisibility(View.GONE);

        FrameLayout.LayoutParams vwLp = new FrameLayout.LayoutParams(vidW, vidH);
        vwLp.gravity = Gravity.CENTER;
        stageWrap.addView(videoCardWrap, vwLp);

        videoBgExitPill = UiKit.label(this, "Live Video BG  •  Tap to exit", 12f, Color.WHITE, UiKit.fontSemiBold(this));
        videoBgExitPill.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 8), UiKit.dp(this, 16), UiKit.dp(this, 8));
        videoBgExitPill.setBackground(UiKit.roundedRect(0x66000000, UiKit.dp(this, 20), 1, 0x44FFFFFF));
        videoBgExitPill.setVisibility(View.GONE);
        videoBgExitPill.setOnClickListener(new View.OnClickListener() {
        @Override
            public void onClick(View v) {
            setVideoBgZoomActive(false);
                    }
            });
        AnimKit.applyPressScale(videoBgExitPill);
        FrameLayout.LayoutParams exitLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        exitLp.gravity = Gravity.CENTER;
        stageWrap.addView(videoBgExitPill, exitLp);

        final GestureDetector stageGestureDetector = new GestureDetector(this,
                new GestureDetector.SimpleOnGestureListener() {
        @Override
                    public boolean onDown(MotionEvent e) {
                    return true;
                    }
        @Override
                    public boolean onSingleTapConfirmed(MotionEvent e) {
                            if (videoBgZoomActive) {
            setVideoBgZoomActive(false);
                    return true;
                    }
                return false;
                    }
        @Override
                    public boolean onFling(MotionEvent e1, MotionEvent e2, float vx, float vy) {
                        if (e1 == null || e2 == null || videoMode || videoFullscreen || engine == null) {
                return false;
                    }
                        float dx = e2.getX() - e1.getX();
                        float dy = e2.getY() - e1.getY();
                        if (Math.abs(dx) > Math.abs(dy) && Math.abs(dx) > UiKit.dp(MusicPlayerActivity.this, 56)
                                && Math.abs(vx) > 250f) {
                            if (dx < 0) {
                                if (!engine.playNextInQueue()) {
                                    Toast.makeText(MusicPlayerActivity.this, "End of queue", Toast.LENGTH_SHORT).show();
                    }
            } else {
                                engine.playPrevious();
                    }
                    return true;
                    }
                return false;
                    }
            });
        stageWrap.setOnTouchListener(new View.OnTouchListener() {
        @Override
            public boolean onTouch(View v, MotionEvent event) {
                return stageGestureDetector.onTouchEvent(event);
                    }
            });

        root.addView(stageWrap, stageLp);

        // 3. Track Title + Artist + Animated Heart Like Button
        infoRow = new LinearLayout(this);
        infoRow.setOrientation(LinearLayout.HORIZONTAL);
        infoRow.setGravity(Gravity.CENTER_VERTICAL);

        infoTextCol = new LinearLayout(this);
        infoTextCol.setOrientation(LinearLayout.VERTICAL);
        infoTextCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        titleTv = UiKit.label(this, "Not Playing", 20.5f, Color.WHITE, UiKit.fontBold(this));
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(TextUtils.TruncateAt.MARQUEE);
        titleTv.setMarqueeRepeatLimit(-1);
        titleTv.setSelected(true);
        infoTextCol.addView(titleTv);

        artistTv = UiKit.label(this, "", 14.5f, 0xB8FFFFFF, UiKit.fontMedium(this));
        artistTv.setSingleLine(true);
        artistTv.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams arLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        arLp.topMargin = UiKit.dp(this, 3);
        artistTv.setOnClickListener(new View.OnClickListener() {
        @Override
            public void onClick(View v) {
                openTrackArtistOrPicker(currentTrack);
                    }
            });
        infoTextCol.addView(artistTv, arLp);
        stageMiniThumb = new ImageView(this);
        stageMiniThumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        stageMiniThumb.setClipToOutline(true);
        final int mtRad = UiKit.dp(this, 12);
        stageMiniThumb.setOutlineProvider(new ViewOutlineProvider() {
        @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), mtRad);
                    }
            });
        stageMiniThumb.setVisibility(View.GONE);
        LinearLayout.LayoutParams mtLp = new LinearLayout.LayoutParams(UiKit.dp(this, 48), UiKit.dp(this, 48));
        mtLp.setMarginEnd(UiKit.dp(this, 12));
        infoRow.addView(stageMiniThumb, mtLp);

        infoRow.addView(infoTextCol);

        // 1-Tap Live Offline Download Button (shows live % while downloading, green check when saved)
        quickDlWrap = new FrameLayout(this);
        quickDownloadBtn = UiKit.iconButton(this, R.drawable.ic_download, 21, 42, Color.WHITE, new Runnable() {
        @Override
        public void run() {
                if (currentTrack == null) return;
                MusicDownloadManager dlMgr = MusicDownloadManager.get(MusicPlayerActivity.this);
                if (dlMgr.isDownloaded(currentTrack.videoId)) {
                        Toast.makeText(MusicPlayerActivity.this,
                            "Saved in Offline Music", Toast.LENGTH_SHORT).show();
                } else if (dlMgr.getActiveDownload(currentTrack.videoId) != null) {
                    dlMgr.cancelDownload(currentTrack.videoId);
        updateQuickDownloadBadge();
                        Toast.makeText(MusicPlayerActivity.this,
                            "Download cancelled", Toast.LENGTH_SHORT).show();
            } else {
                    dlMgr.downloadTrack(MusicPlayerActivity.this, currentTrack, new Runnable() {
        @Override
        public void run() {
        updateQuickDownloadBadge();
                    }
            });
        updateQuickDownloadBadge();
                    }
                    }
            });
        quickDlRingView = new PlayerThemeViews.DownloadProgressRingView(this);
        quickDlWrap.addView(quickDlRingView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        FrameLayout.LayoutParams qdIconLp = new FrameLayout.LayoutParams(
                UiKit.dp(this, 42), UiKit.dp(this, 42));
        qdIconLp.gravity = Gravity.CENTER;
        quickDlWrap.addView(quickDownloadBtn, qdIconLp);

        quickDlPctTv = UiKit.label(this, "", 9.5f, playerAccent(), UiKit.fontBold(this));
        quickDlPctTv.setGravity(Gravity.CENTER);
        quickDlPctTv.setVisibility(View.GONE);
        FrameLayout.LayoutParams qdPctLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        qdPctLp.gravity = Gravity.CENTER;
        quickDlWrap.addView(quickDlPctTv, qdPctLp);

        LinearLayout.LayoutParams qdWrapLp = new LinearLayout.LayoutParams(
                UiKit.dp(this, 44), UiKit.dp(this, 44));
        qdWrapLp.setMarginEnd(UiKit.dp(this, 2));
        infoRow.addView(quickDlWrap, qdWrapLp);

        likeBtn = UiKit.iconButton(this, R.drawable.ic_heart, 23, 44, Color.WHITE, new Runnable() {
        @Override
        public void run() {
                if (currentTrack == null) return;
                boolean liked = KaiTubeDb.get(MusicPlayerActivity.this).toggleMusicLike(currentTrack);
                updateLikeIcon(liked, true);
                try {
                    Intent ref = new Intent(MusicPlayerActivity.this, PlaybackService.class);
                    ref.setAction(PlaybackService.ACTION_REFRESH);
                    startService(ref);
                } catch (Throwable ignored) {}
                    }
            });
        infoRow.addView(likeBtn);

        LinearLayout.LayoutParams irLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        irLp.bottomMargin = UiKit.dp(this, 10);
        root.addView(infoRow, irLp);

        // 4. Scrubber + Timestamps (unclipped circular thumb at 0% and 100%)
        root.setClipChildren(false);
        root.setClipToPadding(false);
        seekBar = new SeekBar(this);
        seekBar.setMax(1000);
        seekBar.setProgressTintList(ColorStateList.valueOf(Color.WHITE));
        seekBar.setProgressBackgroundTintList(ColorStateList.valueOf(0x45FFFFFF));
        GradientDrawable thumb = new GradientDrawable();
        thumb.setShape(GradientDrawable.OVAL);
        thumb.setColor(Color.WHITE);
        int thumbSize = UiKit.dp(this, 14);
        thumb.setSize(thumbSize, thumbSize);
        seekBar.setThumb(thumb);
        seekBar.setThumbOffset(thumbSize / 2);
        seekBar.setSplitTrack(false);
        seekBar.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 8), UiKit.dp(this, 10), UiKit.dp(this, 8));
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
        @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (fromUser) {
                    long dur = engine.getDurationMs();
                    if (dur > 0) {
                        elapsedTv.setText(MusicModels.formatTimeCode((dur * progress / 1000L) / 1000L));
                    }
                    }
                    }
        @Override
            public void onStartTrackingTouch(SeekBar sb) {
                userSeeking = true;
                    }
        @Override
            public void onStopTrackingTouch(SeekBar sb) {
                userSeeking = false;
                    long dur = engine.getDurationMs();
                    if (dur > 0) {
                    engine.seekTo((dur * sb.getProgress()) / 1000L);
                    }
                    }
            });
        root.addView(seekBar, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        customSeekBar = new CustomPlayerSeekBar(this);
        customSeekBar.setVisibility(View.VISIBLE);
        customSeekBar.setOnSeekListener(new CustomPlayerSeekBar.OnSeekListener() {
        @Override
            public void onSeeking(int progress) {
                userSeeking = true;
                    long dur = engine.getDurationMs();
                    if (dur > 0) {
                        elapsedTv.setText(MusicModels.formatTimeCode((dur * progress / 1000L) / 1000L));
                    }
                    }
        @Override
            public void onSeekFinished(int progress) {
                userSeeking = false;
                    long dur = engine.getDurationMs();
                    if (dur > 0) {
                    long target = (dur * progress) / 1000L;
                    engine.seekTo(target);
                    updateInlineLyricsLine(target);
                    }
                    }
            });
        root.addView(customSeekBar, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, UiKit.dp(this, 34)));

        timeRow = new LinearLayout(this);
        timeRow.setOrientation(LinearLayout.HORIZONTAL);
        elapsedTv = UiKit.label(this, "0:00", 11.5f, 0x99FFFFFF, UiKit.fontMedium(this));
        durationTv = UiKit.label(this, "0:00", 11.5f, 0x99FFFFFF, UiKit.fontMedium(this));
        View timeSp = new View(this);
        timeSp.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
        timeRow.addView(elapsedTv);
        timeRow.addView(timeSp);
        timeRow.addView(durationTv);
        LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        trLp.bottomMargin = UiKit.dp(this, 14);
        root.addView(timeRow, trLp);

        // Theme 5 (Arc Dial): Interactive semicircular progress dial
        arcDialSeekView = new PlayerThemeViews.ArcDialSeekView(this);
        arcDialSeekView.setVisibility(View.GONE);
        arcDialSeekView.setOnSeekListener(new PlayerThemeViews.ArcDialSeekView.OnSeekListener() {
        @Override
            public void onSeeking(int progress) {
                userSeeking = true;
                    long dur = engine.getDurationMs();
                    if (dur > 0) {
                        elapsedTv.setText(MusicModels.formatTimeCode((dur * progress / 1000L) / 1000L));
                    }
                    }
        @Override
            public void onSeekFinished(int progress) {
                userSeeking = false;
                    long dur = engine.getDurationMs();
                if (dur > 0) engine.seekTo((dur * progress) / 1000L);
                    }
            });
        root.addView(arcDialSeekView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, UiKit.dp(this, 96)));

        // 5. Transport Controls: Shuffle | Prev | 64dp Play/Pause | Next | Repeat
        controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER);

        // Shuffle with active dot
        LinearLayout shufWrap = new LinearLayout(this);
        shufWrap.setOrientation(LinearLayout.VERTICAL);
        shufWrap.setGravity(Gravity.CENTER_HORIZONTAL);
        shuffleBtn = UiKit.iconButton(this, R.drawable.ic_shuffle, 20, 44, 0xB8FFFFFF, new Runnable() {
        @Override
        public void run() {
                engine.toggleMusicShuffle();
                syncTransportBadges();
                        Toast.makeText(MusicPlayerActivity.this,
                        engine.isMusicShuffleActive() ? "Shuffle ON" : "Shuffle OFF",
                        Toast.LENGTH_SHORT).show();
                    }
            });
        shuffleDot = new View(this);
        shuffleDot.setBackground(UiKit.circle(Color.WHITE));
        shuffleDot.setVisibility(View.INVISIBLE);
        shufWrap.addView(shuffleBtn);
        shufWrap.addView(shuffleDot, new LinearLayout.LayoutParams(UiKit.dp(this, 4), UiKit.dp(this, 4)));
        controls.addView(shufWrap, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        // Previous
        prevBtn = UiKit.iconButton(this, R.drawable.ic_skip_prev, 30, 52, Color.WHITE, new Runnable() {
        @Override
        public void run() {
                                engine.playPrevious();
                    }
            });
        controls.addView(prevBtn, new LinearLayout.LayoutParams(0, UiKit.dp(this, 52), 1f));

        // 66dp Elevated White Play/Pause Circle
        playWrap = new FrameLayout(this);
        playWrap.setBackground(UiKit.circle(Color.WHITE));
        playWrap.setElevation(UiKit.dp(this, 10));

        playPauseIcon = new ImageView(this);
        playPauseIcon.setImageResource(R.drawable.ic_play);
        playPauseIcon.setColorFilter(0xFF0E1015, PorterDuff.Mode.SRC_IN);
        playPauseIcon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        FrameLayout.LayoutParams ppLp = new FrameLayout.LayoutParams(UiKit.dp(this, 30), UiKit.dp(this, 30));
        ppLp.gravity = Gravity.CENTER;
        playWrap.addView(playPauseIcon, ppLp);

        loadingSpinner = new ProgressBar(this);
        loadingSpinner.setIndeterminate(true);
        loadingSpinner.setIndeterminateTintList(ColorStateList.valueOf(0xFF0E1015));
        loadingSpinner.setVisibility(View.GONE);
        FrameLayout.LayoutParams spLp = new FrameLayout.LayoutParams(UiKit.dp(this, 28), UiKit.dp(this, 28));
        spLp.gravity = Gravity.CENTER;
        playWrap.addView(loadingSpinner, spLp);

        playWrap.setOnClickListener(new View.OnClickListener() {
        @Override
            public void onClick(View v) {
                engine.togglePlayPause();
            syncUiState();
                    }
            });
        AnimKit.applyPressScale(playWrap);
        LinearLayout.LayoutParams pwLp = new LinearLayout.LayoutParams(UiKit.dp(this, 66), UiKit.dp(this, 66));
        pwLp.setMargins(UiKit.dp(this, 8), 0, UiKit.dp(this, 8), 0);
        controls.addView(playWrap, pwLp);

        // Next
        nextBtn = UiKit.iconButton(this, R.drawable.ic_skip_next, 30, 52, Color.WHITE, new Runnable() {
        @Override
        public void run() {
                                if (!engine.playNextInQueue()) {
                                    Toast.makeText(MusicPlayerActivity.this, "End of queue", Toast.LENGTH_SHORT).show();
                    }
                    }
            });
        controls.addView(nextBtn, new LinearLayout.LayoutParams(0, UiKit.dp(this, 52), 1f));

        // Repeat (Off / All / One)
        FrameLayout repWrap = new FrameLayout(this);
        repeatBtn = UiKit.iconButton(this, R.drawable.ic_repeat, 20, 44, 0xB8FFFFFF, new Runnable() {
        @Override
        public void run() {
                engine.cycleMusicRepeatMode();
                syncTransportBadges();
                int rm = engine.getMusicRepeatMode();
                String msg = rm == PlayerEngine.REPEAT_ONE ? "Repeat One"
                        : rm == PlayerEngine.REPEAT_ALL ? "Repeat All" : "Repeat Off";
                Toast.makeText(MusicPlayerActivity.this, msg, Toast.LENGTH_SHORT).show();
                    }
            });
        FrameLayout.LayoutParams rbLp = new FrameLayout.LayoutParams(UiKit.dp(this, 44), UiKit.dp(this, 44));
        rbLp.gravity = Gravity.CENTER;
        repWrap.addView(repeatBtn, rbLp);

        repeatOneBadge = UiKit.label(this, "1", 9f, Color.WHITE, UiKit.fontBold(this));
        repeatOneBadge.setGravity(Gravity.CENTER);
        repeatOneBadge.setBackground(UiKit.circle(playerAccent()));
        repeatOneBadge.setVisibility(View.GONE);
        FrameLayout.LayoutParams r1Lp = new FrameLayout.LayoutParams(UiKit.dp(this, 14), UiKit.dp(this, 14));
        r1Lp.gravity = Gravity.CENTER;
        r1Lp.setMargins(UiKit.dp(this, 16), 0, 0, UiKit.dp(this, 16));
        repWrap.addView(repeatOneBadge, r1Lp);
        controls.addView(repWrap, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout.LayoutParams ctrlLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        ctrlLp.bottomMargin = UiKit.dp(this, 22);
        root.addView(controls, ctrlLp);

        // Theme 2 (Cinematic Wave): Live 2-Line Synced Lyrics Preview
        cineLyricsBox = new LinearLayout(this);
        cineLyricsBox.setOrientation(LinearLayout.VERTICAL);
        cineLyricsBox.setGravity(Gravity.CENTER_HORIZONTAL);
        cineLyricsBox.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 2), UiKit.dp(this, 8), UiKit.dp(this, 10));
        cineLyricsBox.setVisibility(View.GONE);
        cineLine1Tv = UiKit.label(this, "", 16.5f, Color.WHITE, UiKit.fontBold(this));
        cineLine1Tv.setGravity(Gravity.CENTER_HORIZONTAL);
        cineLine1Tv.setSingleLine(true);
        cineLine1Tv.setEllipsize(TextUtils.TruncateAt.END);
        cineLine2Tv = UiKit.label(this, "", 13.5f, 0x99FFFFFF, UiKit.fontMedium(this));
        cineLine2Tv.setGravity(Gravity.CENTER_HORIZONTAL);
        cineLine2Tv.setSingleLine(true);
        cineLine2Tv.setEllipsize(TextUtils.TruncateAt.END);
        cineLyricsBox.addView(cineLine1Tv);
        cineLyricsBox.addView(cineLine2Tv);
        cineLyricsBox.setOnClickListener(new View.OnClickListener() {
        @Override
            public void onClick(View v) {
                showLyricsSheet();
                    }
            });
        root.addView(cineLyricsBox, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        // 6. Bottom 3-Tab Bar: UP NEXT | LYRICS | RELATED
        bottomTabs = new LinearLayout(this);
        bottomTabs.setOrientation(LinearLayout.HORIZONTAL);
        bottomTabs.setGravity(Gravity.CENTER);
        bottomTabs.setBackground(UiKit.roundedRect(0x28000000, UiKit.dp(this, 18), 1, 0x1FFFFFFF));
        bottomTabs.setPadding(UiKit.dp(this, 6), UiKit.dp(this, 6), UiKit.dp(this, 6), UiKit.dp(this, 6));

        bottomTabs.addView(bottomTabButton("UP NEXT", new Runnable() {
        @Override
        public void run() {
                showUpNextSheet();
                    }
        }), new LinearLayout.LayoutParams(0, UiKit.dp(this, 36), 1f));

        bottomTabs.addView(bottomTabButton("LYRICS", new Runnable() {
        @Override
        public void run() {
                showLyricsSheet();
                    }
        }), new LinearLayout.LayoutParams(0, UiKit.dp(this, 36), 1f));

        bottomTabs.addView(bottomTabButton("RELATED", new Runnable() {
        @Override
        public void run() {
                showRelatedSheet();
                    }
        }), new LinearLayout.LayoutParams(0, UiKit.dp(this, 36), 1f));

        root.addView(bottomTabs, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        applyPlayerStylePrefs();
                    }

    private TextView makeToggleSegment(String text, boolean active) {
        TextView tv = UiKit.label(this, text, 12f,
                active ? Color.WHITE : 0xA8FFFFFF,
                active ? UiKit.fontBold(this) : UiKit.fontMedium(this));
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 5), UiKit.dp(this, 14), UiKit.dp(this, 5));
        if (active) {
            tv.setBackground(UiKit.roundedRect(0x40FFFFFF, UiKit.dp(this, 14), 0, 0));
                    }
        return tv;
                    }

    private TextView bottomTabButton(String label, final Runnable onClick) {
        TextView tv = UiKit.label(this, label, 11.5f, 0xD8FFFFFF, UiKit.fontSemiBold(this));
        tv.setLetterSpacing(0.06f);
        tv.setGravity(Gravity.CENTER);
        tv.setOnClickListener(new View.OnClickListener() {
        @Override
            public void onClick(View v) {
                if (onClick != null) onClick.run();
                    }
            });
        AnimKit.applyPressScale(tv);
        return tv;
                    }

    // ==================== SONG <-> VIDEO INSTANT SWITCH ====================

    private void switchSongVideo(boolean toVideo) {
        if (this.videoMode == toVideo) return;
        if (!toVideo && videoBgZoomActive) {
            setVideoBgZoomActive(false);
                    }
        if (!toVideo && videoFullscreen) {
            setVideoFullscreen(false);
                    }
        this.videoMode = toVideo;
            applySongVideoModeUi();
        if (toVideo && engine.getCurrentDetails() == null && currentItem != null) {
            // Was playing local offline audio; fetch online stream for Video mode
            final long resumePos = engine.getPositionMs();
        setLoading(true);
            YouTubeRepository.fetchVideoDetails(currentItem.url, new YouTubeRepository.Callback<KaiTubeModels.StreamDetails>() {
        @Override
            public void onSuccess(final KaiTubeModels.StreamDetails result) {
            uiHandler.post(new Runnable() {
        @Override
        public void run() {
            if (isFinishing()) return;
                setLoading(false);
                            engine.setAudioOnlyMode(false);
                        KaiTubeModels.StreamFormat fmt = engine.pickBestFormat(result,
                        ThemeManager.defaultQuality(MusicPlayerActivity.this));
                            engine.playStream(result, fmt, resumePos);
                            if (isCustomWallpaperActive() && !videoFullscreen) {
                setVideoBgZoomActive(true);
                            } else if (videoSurfaceView != null) {
                                engine.attachSurfaceView(videoSurfaceView);
                    }
        updateVideoQualityBadge();
                    }
            });
                    }
        @Override
            public void onError(final String message) {
            uiHandler.post(new Runnable() {
        @Override
        public void run() {
            if (isFinishing()) return;
                setLoading(false);
                        Toast.makeText(MusicPlayerActivity.this,
                                    "Connect to internet to watch music video", Toast.LENGTH_SHORT).show();
                            videoMode = false;
            applySongVideoModeUi();
                    }
            });
                    }
            });
            return;
                    }
        engine.setAudioOnlyMode(!toVideo);
        if (toVideo) {
                            if (isCustomWallpaperActive() && !videoFullscreen) {
                setVideoBgZoomActive(true);
                            } else if (videoSurfaceView != null) {
                                engine.attachSurfaceView(videoSurfaceView);
                    }
        updateVideoQualityBadge();
                    }
                    }

    private void updateVideoQualityBadge() {
        KaiTubeModels.StreamFormat fmt = engine != null ? engine.getCurrentFormat() : null;
        String label = "Auto";
        if (fmt != null && fmt.height > 0) {
            if (fmt.height >= 2160) label = "4K";
            else if (fmt.height >= 1440) label = "1440p";
            else label = fmt.height + "p";
                    }
        if (qualityBadgeTv != null) qualityBadgeTv.setText(label);
        if (fsQualityTv != null) fsQualityTv.setText(label);
                    }

    private void setPortraitOverlayVisible(boolean vis) {
        portraitOverlayVisible = vis;
        if (videoOverlayBar == null) return;
        if (vis) {
            videoOverlayBar.setVisibility(View.VISIBLE);
            videoOverlayBar.animate().alpha(1f).setDuration(180).start();
            } else {
            videoOverlayBar.animate().alpha(0f).setDuration(200).withEndAction(new Runnable() {
        @Override
        public void run() {
                    if (!portraitOverlayVisible && videoOverlayBar != null) {
                        videoOverlayBar.setVisibility(View.GONE);
                    }
                    }
                }).start();
                    }
                    }

    private void setFsOverlayVisible(boolean vis) {
        fsOverlayVisible = vis;
        if (fsOverlayLayer == null) return;
        if (vis) {
            fsOverlayLayer.setVisibility(View.VISIBLE);
            fsOverlayLayer.animate().alpha(1f).setDuration(180).start();
            } else {
            fsOverlayLayer.animate().alpha(0f).setDuration(200).withEndAction(new Runnable() {
        @Override
        public void run() {
                    if (!fsOverlayVisible && fsOverlayLayer != null) {
        fsOverlayLayer.setVisibility(View.GONE);
                    }
                    }
                }).start();
                    }
                    }

    private void scheduleVideoOverlayAutoHide() {
        uiHandler.removeCallbacks(videoOverlayAutoHide);
        uiHandler.postDelayed(videoOverlayAutoHide, 3000);
                    }

    private void showVideoQualitySheet() {
        final KaiTubeModels.StreamDetails details = engine.getCurrentDetails();
        if (details == null || details.formats == null || details.formats.isEmpty()) {
            Toast.makeText(this, "Switch to Video mode with internet to change quality", Toast.LENGTH_SHORT).show();
            return;
                    }
        final List<KaiTubeModels.StreamFormat> videoFmts = new ArrayList<>();
        for (KaiTubeModels.StreamFormat f : details.formats) {
            if (f != null && !f.audioOnly && f.height > 0) {
                videoFmts.add(f);
                    }
                    }
        if (videoFmts.isEmpty()) {
            Toast.makeText(this, "No alternate video qualities available", Toast.LENGTH_SHORT).show();
            return;
                    }
        Collections.sort(videoFmts, new Comparator<KaiTubeModels.StreamFormat>() {
        @Override
            public int compare(KaiTubeModels.StreamFormat a, KaiTubeModels.StreamFormat b) {
                return Integer.compare(b.height, a.height);
                    }
            });

        final KaiTubeModels.StreamFormat active = engine.getCurrentFormat();
        UiKit.showBottomSheet(this, "Music Video Quality", "Select video quality",
                new UiKit.SheetContentBuilder() {
        @Override
                    public void build(LinearLayout body, final Dialog dialog) {
                        for (final KaiTubeModels.StreamFormat f : videoFmts) {
                            boolean isCur = active != null && active.height == f.height
                                    && ((active.label == null && f.label == null)
                                    || (active.label != null && active.label.equals(f.label)));
                            String title = f.label != null && !f.label.isEmpty() ? f.label : (f.height + "p");
                            String badge = f.height >= 2160 ? "4K UHD"
                                    : (f.height >= 1440 ? "2K QHD" : (f.height >= 1080 ? "FHD" : null));
                            String sub = f.approxBytes > 0 ? ("Approx. " + UiKit.formatBytes(f.approxBytes)) : (f.height >= 2160 ? "Ultra HD 4K" : "Video stream");
                            body.addView(UiKit.sheetRow(MusicPlayerActivity.this,
                                    isCur ? R.drawable.ic_check : R.drawable.ic_settings,
                                    title, sub, badge, isCur, new Runnable() {
        @Override
        public void run() {
                                            dialog.dismiss();
                            long pos = engine.getPositionMs();
                            engine.setAudioOnlyMode(false);
                                            engine.playStream(details, f, pos);
                            SurfaceView targetSv = (videoBgZoomActive && bgVideoSurface != null) ? bgVideoSurface : videoSurfaceView;
                                            if (targetSv != null) {
                                                engine.attachSurfaceView(targetSv);
                    }
            if (videoBgZoomActive) layoutBgVideoSurface();
        updateVideoQualityBadge();
                        Toast.makeText(MusicPlayerActivity.this,
                                                    "Quality set to " + (f.height >= 2160 ? "4K (2160p)" : f.height + "p"),
                        Toast.LENGTH_SHORT).show();
                    }
                                    }));
                    }
                    }
            });
                    }

    private void setVideoFullscreen(boolean fs) {
        if (this.videoFullscreen == fs) return;
        if (fs && videoBgZoomActive) {
            setVideoBgZoomActive(false);
                    }
        this.videoFullscreen = fs;
        if (fs) {
            if (!videoMode) switchSongVideo(true);
            topBar.setVisibility(View.GONE);
            infoRow.setVisibility(View.GONE);
            seekBar.setVisibility(View.GONE);
            if (customSeekBar != null) customSeekBar.setVisibility(View.GONE);
            timeRow.setVisibility(View.GONE);
            controls.setVisibility(View.GONE);
            bottomTabs.setVisibility(View.GONE);

            root.setPadding(0, 0, 0, 0);
            root.setBackgroundColor(Color.BLACK);

            LinearLayout.LayoutParams sLp = (LinearLayout.LayoutParams) stageWrap.getLayoutParams();
            sLp.topMargin = 0;
            sLp.bottomMargin = 0;
            stageWrap.setLayoutParams(sLp);

            videoCardWrap.setClipToOutline(false);
            FrameLayout.LayoutParams vLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT);
            vLp.gravity = Gravity.CENTER;
            videoCardWrap.setLayoutParams(vLp);

                        videoOverlayBar.setVisibility(View.GONE);
            if (fsTitleTv != null && currentTrack != null) {
                fsTitleTv.setText(currentTrack.title != null ? currentTrack.title : "");
                    }
            if (fsArtistTv != null && currentTrack != null) {
                fsArtistTv.setText(currentTrack.artist != null ? currentTrack.artist : "");
                    }
        updateVideoQualityBadge();
            setFsOverlayVisible(true);
                scheduleVideoOverlayAutoHide();

            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
            getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
            if (fsAspectTv != null) {
        fsAspectMode = MusicPlayerStylePrefs.getFsAspectMode(this);
                fsAspectTv.setText(MusicPlayerStylePrefs.FS_ASPECT_LABELS[fsAspectMode]);
                    }
                    applyFullscreenVideoAspect();
                                uiHandler.postDelayed(new Runnable() {
                @Override public void run() { if (!isFinishing() && videoFullscreen) applyFullscreenVideoAspect(); }
            }, 260);
            } else {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
        syncPlayerSystemBars();

            final int safeTop = portraitTopPad > 0 ? portraitTopPad : (UiKit.statusBarHeight(this) + UiKit.dp(this, 8));
            root.setPadding(UiKit.dp(this, 20), safeTop, UiKit.dp(this, 20), UiKit.dp(this, 20));
            if (videoSurfaceView != null) {
                FrameLayout.LayoutParams resetSv = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT);
                resetSv.gravity = Gravity.CENTER;
                videoSurfaceView.setLayoutParams(resetSv);
                    }

            topBar.setVisibility(View.VISIBLE);
            infoRow.setVisibility(View.VISIBLE);
            timeRow.setVisibility(View.VISIBLE);
            controls.setVisibility(View.VISIBLE);
            bottomTabs.setVisibility(View.VISIBLE);

            LinearLayout.LayoutParams sLp = (LinearLayout.LayoutParams) stageWrap.getLayoutParams();
            sLp.topMargin = UiKit.dp(this, 14);
            sLp.bottomMargin = UiKit.dp(this, 14);
            stageWrap.setLayoutParams(sLp);

            int screenW = Math.min(getResources().getDisplayMetrics().widthPixels,
                    getResources().getDisplayMetrics().heightPixels);
        int vidW = screenW - UiKit.dp(this, 40);
        int vidH = Math.round(vidW * 9f / 16f);
        videoCardWrap.setClipToOutline(true);
            FrameLayout.LayoutParams vLp = new FrameLayout.LayoutParams(vidW, vidH);
            vLp.gravity = Gravity.CENTER;
            videoCardWrap.setLayoutParams(vLp);

            if (fsOverlayLayer != null) fsOverlayLayer.setVisibility(View.GONE);
                        if (fsAspectHudTv != null) fsAspectHudTv.setVisibility(View.GONE);
            fsOverlayVisible = false;
        applyPlayerStylePrefs();
            applySongVideoModeUi();
            setPortraitOverlayVisible(true);
                scheduleVideoOverlayAutoHide();

                                uiHandler.postDelayed(new Runnable() {
        @Override
        public void run() {
                    if (isFinishing() || videoFullscreen) return;
        syncPlayerSystemBars();
                    int tp = portraitTopPad > 0 ? portraitTopPad : (UiKit.statusBarHeight(MusicPlayerActivity.this) + UiKit.dp(MusicPlayerActivity.this, 8));
                    root.setPadding(UiKit.dp(MusicPlayerActivity.this, 20), tp,
                            UiKit.dp(MusicPlayerActivity.this, 20), UiKit.dp(MusicPlayerActivity.this, 20));
        applyPlayerStylePrefs();
            applySongVideoModeUi();
                    }
            }, 160);
                    }
                    }

    private void applyFullscreenVideoAspect() {
        if (!videoFullscreen || videoSurfaceView == null || videoCardWrap == null) return;
        int cw = videoCardWrap.getWidth();
        int ch = videoCardWrap.getHeight();
        if (cw <= 0 || ch <= 0) {
            cw = Math.max(getResources().getDisplayMetrics().widthPixels, getResources().getDisplayMetrics().heightPixels);
            ch = Math.min(getResources().getDisplayMetrics().widthPixels, getResources().getDisplayMetrics().heightPixels);
                    }
        if (cw <= 0 || ch <= 0) return;

        int vw = engine != null ? engine.getVideoWidth() : 0;
        int vh = engine != null ? engine.getVideoHeight() : 0;
        if (vw <= 0 || vh <= 0) {
            vw = 16;
            vh = 9;
                    }
        float videoAspect = (float) vw / (float) vh;
        float boxAspect = (float) cw / (float) ch;

        int tw = cw;
        int th = ch;
        if (fsAspectMode == MusicPlayerStylePrefs.FS_ASPECT_FIT) {
            if (videoAspect > boxAspect) {
                tw = cw;
                th = Math.max(1, Math.round(cw / videoAspect));
            } else {
                th = ch;
                tw = Math.max(1, Math.round(ch * videoAspect));
                    }
        } else if (fsAspectMode == MusicPlayerStylePrefs.FS_ASPECT_FILL) {
            if (videoAspect > boxAspect) {
                th = ch;
                tw = Math.max(1, Math.round(ch * videoAspect));
            } else {
                tw = cw;
                th = Math.max(1, Math.round(cw / videoAspect));
                    }
        } else if (fsAspectMode == MusicPlayerStylePrefs.FS_ASPECT_16_9) {
            float fixedAspect = 16f / 9f;
            if (fixedAspect > boxAspect) {
                tw = cw;
                th = Math.max(1, Math.round(cw / fixedAspect));
            } else {
                th = ch;
                tw = Math.max(1, Math.round(ch * fixedAspect));
                    }
                    }

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(tw, th);
        lp.gravity = Gravity.CENTER;
        videoSurfaceView.setLayoutParams(lp);
                    }

    private void showFsAspectHud(String text) {
        if (fsAspectHudTv == null) return;
        uiHandler.removeCallbacks(fsAspectHudHide);
        fsAspectHudTv.animate().cancel();
        fsAspectHudTv.setText(text);
        fsAspectHudTv.setAlpha(1f);
        fsAspectHudTv.setVisibility(View.VISIBLE);
        uiHandler.postDelayed(fsAspectHudHide, 1100);
                    }

    private void applySongVideoModeUi() {
        int accent = playerAccent();
        int accentInk = MusicHubController.contrastInkFor(accent);
        int inkMuted = themeInkMuted();
        songToggleBtn.setTextColor(!videoMode ? accentInk : inkMuted);
        songToggleBtn.setTypeface(!videoMode ? UiKit.fontBold(this) : UiKit.fontMedium(this));
        songToggleBtn.setBackground(!videoMode
                ? UiKit.roundedRect(accent, UiKit.dp(this, 14), 0, 0) : null);

        videoToggleBtn.setTextColor(videoMode ? accentInk : inkMuted);
        videoToggleBtn.setTypeface(videoMode ? UiKit.fontBold(this) : UiKit.fontMedium(this));
        videoToggleBtn.setBackground(videoMode
                ? UiKit.roundedRect(accent, UiKit.dp(this, 14), 0, 0) : null);

        if (videoMode && videoBgZoomActive && !videoFullscreen) {
            artCardWrap.setVisibility(View.GONE);
        videoCardWrap.setVisibility(View.GONE);
            } else {
            boolean hideArtForWp = !videoMode && isCustomWallpaperActive();
            int curTheme = getEffectivePlayerTheme();
            boolean hideArtForTheme = !videoMode && (curTheme == MusicPlayerStylePrefs.THEME_STAGE
                    || curTheme == MusicPlayerStylePrefs.THEME_SLEEVE);
            artCardWrap.setVisibility((videoMode || hideArtForWp || hideArtForTheme) ? View.GONE : View.VISIBLE);
            videoCardWrap.setVisibility(videoMode ? View.VISIBLE : View.GONE);
            if (videoBgExitPill != null) videoBgExitPill.setVisibility(View.GONE);
            if (videoMode && !videoFullscreen) {
            setPortraitOverlayVisible(true);
                scheduleVideoOverlayAutoHide();
                    }
                    }
                    }

    // ==================== METADATA, AMBIENT COLOR & STATE SYNC ====================

    private void mergeFetchedVideoMetadata(KaiTubeModels.VideoItem fetched) {
        if (fetched == null) return;
        boolean sameId = currentTrack != null && currentTrack.videoId != null
                && !currentTrack.videoId.isEmpty() && currentTrack.videoId.equals(fetched.id);
        if (sameId) {
            if (currentTrack.title == null || currentTrack.title.isEmpty()) {
                currentTrack.title = fetched.title != null ? fetched.title : "";
                    }
            if (currentTrack.durationSec <= 0 && fetched.durationSec > 0) {
                currentTrack.durationSec = fetched.durationSec;
                currentTrack.durationText = MusicModels.formatDuration(fetched.durationSec);
                    }
            if (currentTrack.artist == null || currentTrack.artist.trim().isEmpty()) {
                currentTrack.artist = MusicModels.cleanArtistName(fetched.channelName);
            } else {
                currentTrack.artist = MusicModels.cleanArtistName(currentTrack.artist);
                    }
            if (currentTrack.artistId == null || currentTrack.artistId.isEmpty()) {
                if (fetched.channelUrl != null && fetched.channelUrl.contains("/channel/")) {
                    currentTrack.artistId = fetched.channelUrl.substring(fetched.channelUrl.indexOf("/channel/") + 9);
                    }
                    }
            if (currentTrack.thumb == null || currentTrack.thumb.isEmpty()) {
                currentTrack.thumb = fetched.thumbnailUrl != null ? fetched.thumbnailUrl : "";
                    }
            currentItem = currentTrack.toVideoItem();
            } else {
            currentTrack = MusicModels.Track.fromVideoItem(fetched);
                currentTrack.artist = MusicModels.cleanArtistName(currentTrack.artist);
            currentItem = currentTrack.toVideoItem();
                    }
        if (engine != null && currentItem != null) {
            engine.updateCurrentVideoMetadata(currentItem);
                    }
                    }

    private void openTrackArtistOrPicker(MusicModels.Track track) {
        if (track == null) return;
        final List<String> names = new ArrayList<>();
        final List<String> ids = new ArrayList<>();
        if (!track.artistNames.isEmpty()) {
            for (int i = 0; i < track.artistNames.size(); i++) {
                String n = MusicModels.cleanArtistName(track.artistNames.get(i));
                if (n.isEmpty() || names.contains(n)) continue;
                names.add(n);
                ids.add(i < track.artistIds.size() && track.artistIds.get(i) != null ? track.artistIds.get(i) : "");
                    }
                    }
        if (names.isEmpty()) {
            String raw = MusicModels.cleanArtistName(track.artist);
            if (!raw.isEmpty()) {
                String[] parts = raw.split("(?i)\\s*(?:,|&|\\bfeat\\.?\\b|\\bft\\.?\\b)\\s*");
                for (int i = 0; i < parts.length; i++) {
                    String n = MusicModels.cleanArtistName(parts[i]);
                    if (!n.isEmpty() && !names.contains(n)) {
                names.add(n);
                        ids.add(i == 0 && track.artistId != null ? track.artistId : "");
                    }
                    }
                    }
                    }
        if (names.isEmpty()) return;

        if (names.size() == 1) {
            String id0 = ids.get(0);
            if (id0 != null && !id0.isEmpty()) {
                MusicUiBuilder.openArtist(this, id0, names.get(0));
            } else {
                showArtistQuickSheet(names.get(0));
                    }
            return;
                    }

        final Dialog dlg = UiKit.createBottomSheet(this, "Artists", new UiKit.SheetContentBuilder() {
        @Override
                    public void build(LinearLayout body, final Dialog dialog) {
        int accent = playerAccent();
                int ink = (0.299 * Color.red(accent) + 0.587 * Color.green(accent) + 0.114 * Color.blue(accent)) > 165 ? 0xFF0A0B0E : Color.WHITE;
                for (int i = 0; i < names.size(); i++) {
                    final String aName = names.get(i);
                    final String aId = ids.get(i);

                    LinearLayout card = new LinearLayout(MusicPlayerActivity.this);
                    card.setOrientation(LinearLayout.HORIZONTAL);
                    card.setGravity(Gravity.CENTER_VERTICAL);
                    card.setBackground(UiKit.roundedRect(
                            ThemeManager.surface2Color(MusicPlayerActivity.this),
                            UiKit.dp(MusicPlayerActivity.this, 16),
                            1,
                                                ThemeManager.lineColor(MusicPlayerActivity.this)));
                    card.setPadding(UiKit.dp(MusicPlayerActivity.this, 12), UiKit.dp(MusicPlayerActivity.this, 11),
                            UiKit.dp(MusicPlayerActivity.this, 14), UiKit.dp(MusicPlayerActivity.this, 11));

                    final int avSize = UiKit.dp(MusicPlayerActivity.this, 42);
                    FrameLayout avWrap = new FrameLayout(MusicPlayerActivity.this);
                    avWrap.setClipToOutline(true);
                    avWrap.setOutlineProvider(new ViewOutlineProvider() {
        @Override
            public void getOutline(View view, Outline outline) {
                    outline.setOval(0, 0, view.getWidth(), view.getHeight());
                    }
            });

                                        TextView badge = UiKit.label(MusicPlayerActivity.this,
                            aName.substring(0, 1).toUpperCase(java.util.Locale.US),
                            15f, ink, UiKit.fontBold(MusicPlayerActivity.this));
                    badge.setGravity(Gravity.CENTER);
                    badge.setBackground(UiKit.circle(accent));
                    avWrap.addView(badge, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

                    final ImageView avImg = new ImageView(MusicPlayerActivity.this);
                    avImg.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    avImg.setVisibility(View.GONE);
                    avWrap.addView(avImg, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

                    LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(avSize, avSize);
                    bLp.setMarginEnd(UiKit.dp(MusicPlayerActivity.this, 12));
                    card.addView(avWrap, bLp);

                    // Load real original YouTube Music artist profile photo (instant from cache, or async fetch)
                    final String cacheKey = (aId != null && !aId.isEmpty()) ? aId : aName.toLowerCase(java.util.Locale.US);
                    String cachedUrl = ARTIST_AVATAR_CACHE.get(cacheKey);
                    if (cachedUrl == null || cachedUrl.isEmpty()) {
                try {
                            for (MusicModels.SubscribedArtist sa : KaiTubeDb.get(MusicPlayerActivity.this).getSubscribedArtists()) {
                                if (sa == null || sa.thumb == null || sa.thumb.isEmpty()) continue;
                                if ((aId != null && !aId.isEmpty() && aId.equals(sa.artistId))
                                        || (sa.name != null && sa.name.equalsIgnoreCase(aName))) {
                                    cachedUrl = sa.thumb;
                                    ARTIST_AVATAR_CACHE.put(cacheKey, cachedUrl);
                                                            break;
                    }
                    }
                } catch (Throwable ignored) {}
                    }
                    if (cachedUrl != null && !cachedUrl.isEmpty()) {
                        avImg.setVisibility(View.VISIBLE);
                        ImageLoader.load(avImg, cachedUrl);
            } else {
            IO.execute(new Runnable() {
        @Override
        public void run() {
                                String resolvedThumb = "";
                try {
                            if (aId != null && !aId.isEmpty()) {
                                        MusicModels.CollectionDetails cd = MusicInnerTubeClient.get(MusicPlayerActivity.this)
                                                .fetchCollectionDetails(aId, MusicModels.TYPE_ARTIST);
                                        if (cd != null && cd.thumb != null && !cd.thumb.isEmpty()) {
                                            resolvedThumb = cd.thumb;
                    }
                    }
                                    if (resolvedThumb.isEmpty()) {
                                        MusicModels.SearchResults sr = MusicInnerTubeClient.get(MusicPlayerActivity.this)
                                                .search(aName, MusicInnerTubeClient.FILTER_ARTIST);
                                        if (sr != null && sr.collections != null) {
                                            for (MusicModels.CollectionItem ci : sr.collections) {
                                                if (ci != null && ci.type == MusicModels.TYPE_ARTIST && ci.thumb != null && !ci.thumb.isEmpty()) {
                                                    resolvedThumb = ci.highResThumb();
                                                            break;
                    }
                    }
                    }
                    }
                } catch (Throwable ignored) {}
                                if (!resolvedThumb.isEmpty()) {
                                    ARTIST_AVATAR_CACHE.put(cacheKey, resolvedThumb);
                                    final String finalThumb = resolvedThumb;
            uiHandler.post(new Runnable() {
        @Override
        public void run() {
                                            if (!isFinishing() && dialog.isShowing()) {
                        avImg.setVisibility(View.VISIBLE);
                                                ImageLoader.load(avImg, finalThumb);
                    }
                    }
            });
                    }
                    }
            });
                    }

                    LinearLayout textCol = new LinearLayout(MusicPlayerActivity.this);
                    textCol.setOrientation(LinearLayout.VERTICAL);
                    TextView nameTv = UiKit.label(MusicPlayerActivity.this, aName, 14.5f,
                            ThemeManager.textPrimary(MusicPlayerActivity.this), UiKit.fontSemiBold(MusicPlayerActivity.this));
                    nameTv.setSingleLine(true);
                    nameTv.setEllipsize(TextUtils.TruncateAt.END);
                    TextView subTv = UiKit.label(MusicPlayerActivity.this, "View artist dashboard", 11.5f,
                            ThemeManager.textMuted(MusicPlayerActivity.this), UiKit.fontRegular(MusicPlayerActivity.this));
                    textCol.addView(nameTv);
                    textCol.addView(subTv);
                    card.addView(textCol, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

                    ImageView chev = UiKit.iconView(MusicPlayerActivity.this, R.drawable.ic_subs, 18, accent);
                    card.addView(chev);

                    card.setOnClickListener(new View.OnClickListener() {
        @Override
            public void onClick(View v) {
                                            dialog.dismiss();
                            if (aId != null && !aId.isEmpty()) {
                                MusicUiBuilder.openArtist(MusicPlayerActivity.this, aId, aName);
            } else {
                                showArtistQuickSheet(aName);
                    }
                    }
            });
                    AnimKit.applyPressScale(card);

                    LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                    cLp.bottomMargin = UiKit.dp(MusicPlayerActivity.this, 8);
                    body.addView(card, cLp);
                    }
                    }
            });
        dlg.show();
                    }

    private void bindTrackMetadata(final MusicModels.Track track) {
        if (track == null) return;
        titleTv.setText(track.title);
        String displayArtist = MusicModels.cleanArtistName(track.artist);
        artistTv.setText(!displayArtist.isEmpty() ? displayArtist : "YouTube Music");
        updateLikeIcon(KaiTubeDb.get(this).isMusicLiked(track.videoId), false);

        fetchInlineLyricsIfNeeded(track);
        final String url = track.highResThumb();
        if (url != null && !url.isEmpty() && !url.equals(lastArtUrl)) {
            lastArtUrl = url;
            albumArtView.setTag(url);
            if (stageMiniThumb != null) stageMiniThumb.setTag(url);
            updateCardStackPeekThumbs();
            prefetchUpcomingArtwork();

            // 0ms Instant UI-Thread Paint: check cropped HD HERO_CACHE or instant preview in RAM first!
            final Bitmap instantHero = ImageLoader.getCachedHeroArt(url);
            if (instantHero != null) {
        albumArtView.setScaleType(ImageView.ScaleType.CENTER_CROP);
                albumArtView.setImageBitmap(instantHero);
                                    if (stageMiniThumb != null) {
        stageMiniThumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    stageMiniThumb.setImageBitmap(instantHero);
                    }
                lastLoadedArtBmp = instantHero;
                if (sleeveVinylView != null) sleeveVinylView.setArtBitmap(instantHero);
            } else {
                Bitmap previewBmp = ImageLoader.getCachedAnyThumb(url);
                if (previewBmp != null) {
        albumArtView.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    albumArtView.setImageBitmap(previewBmp);
                                    if (stageMiniThumb != null) {
        stageMiniThumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
                        stageMiniThumb.setImageBitmap(previewBmp);
                    }
                    lastLoadedArtBmp = previewBmp;
                    if (sleeveVinylView != null) sleeveVinylView.setArtBitmap(previewBmp);
                    }
                    }

            // Background: only download/crop if HERO_CACHE missed; always extract ambient colors off main thread
            IO.execute(new Runnable() {
        @Override
        public void run() {
                    final Bitmap bmp;
                    if (instantHero != null && !instantHero.isRecycled()) {
                        bmp = instantHero;
            } else {
                        Bitmap rawBmp = ImageLoader.loadBitmapSync(url);
                        bmp = PlaybackService.cropToSquareArt(rawBmp);
                                if (bmp != null && !bmp.isRecycled()) {
                            ImageLoader.putCachedHeroArt(url, bmp);
                    }
                    }
                    final int target = MusicColorExtractor.extractAmbientColor(bmp, 0xFF1F2430);
                    final int targetAccent = MusicColorExtractor.extractVibrantAccent(
                            bmp, ThemeManager.accent(MusicPlayerActivity.this), !isPlayerDarkCanvas());
            uiHandler.post(new Runnable() {
        @Override
        public void run() {
                            if (!isFinishing() && url.equals(lastArtUrl)) {
                                if (instantHero == null && bmp != null && !bmp.isRecycled()) {
        albumArtView.setScaleType(ImageView.ScaleType.CENTER_CROP);
                                    albumArtView.setImageBitmap(bmp);
                                    if (stageMiniThumb != null) {
        stageMiniThumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
                                        stageMiniThumb.setImageBitmap(bmp);
                    }
                                if (sleeveVinylView != null) sleeveVinylView.setArtBitmap(bmp);
                    }
                                lastLoadedArtBmp = bmp;
                                currentSongAccent = targetAccent;
                                updateBlurredBackdropBitmap();
                                if (getEffectivePlayerTheme() == MusicPlayerStylePrefs.THEME_GLASS) {
                                    applyWallpaperStyle();
                    }
                                animateAmbientBackdrop(target);
                                if (MusicPlayerStylePrefs.isDynamicSongAccentEnabled(MusicPlayerActivity.this)) {
        applyPlayerStylePrefs();
                    }
                                if (MusicPlayerStylePrefs.isAutoMoodThemeEnabled(MusicPlayerActivity.this)) {
                                    boolean hasLyr = (activeInlineLyrics != null && activeInlineLyrics.synced);
                                    int picked = SongMoodThemeMapper.pickTheme(track, target, hasLyr);
                                    if (picked != activeMoodThemeOverride) {
                                        activeMoodThemeOverride = picked;
                                        if (stageWrap != null) {
                                            stageWrap.animate().cancel();
                                            stageWrap.setAlpha(0.65f);
        applyPlayerStylePrefs();
                                            stageWrap.animate().alpha(1f).setDuration(300).start();
            } else {
        applyPlayerStylePrefs();
                    }
                    }
                                    // Stage 2: One-shot Live PCM Audio refinement 2.8s into real playback
                                    final String checkVid = track.videoId != null ? track.videoId : "";
                                    if (!checkVid.isEmpty() && !checkVid.equals(moodAudioRefinedVid)) {
                                uiHandler.postDelayed(new Runnable() {
        @Override
        public void run() {
                                                if (isFinishing() || currentTrack == null
                                                        || !checkVid.equals(currentTrack.videoId)
                                                        || !MusicPlayerStylePrefs.isAutoMoodThemeEnabled(MusicPlayerActivity.this)
                                                        || engine == null || !engine.isPlaying()
                                                        || !audioReactiveEngine.isLiveHardwareAudio()) {
            return;
                    }
                                                moodAudioRefinedVid = checkVid;
                                                boolean syncedNow = (activeInlineLyrics != null && activeInlineLyrics.synced);
                                                int refined = SongMoodThemeMapper.refineWithLiveAudio(
                                                        getEffectivePlayerTheme(),
                                                        audioReactiveEngine.getBassRatio(),
                                                        audioReactiveEngine.getVocalMidRatio(),
                                                        audioReactiveEngine.getSpectralBrightness(),
                                                        audioReactiveEngine.getBeatDensity(),
                                                        syncedNow);
                                                if (refined != activeMoodThemeOverride) {
                                                    activeMoodThemeOverride = refined;
                                        if (stageWrap != null) {
                                            stageWrap.animate().cancel();
                                            stageWrap.setAlpha(0.65f);
        applyPlayerStylePrefs();
                                            stageWrap.animate().alpha(1f).setDuration(300).start();
            } else {
        applyPlayerStylePrefs();
                    }
                    }
                    }
                                        }, 2800L);
                    }
                    }
                    }
                    }
            });
                    }
            });
                    }
                    }

    private void animateAmbientBackdrop(int targetColor) {
        final int start = currentAmbientColor;
        if (start == targetColor) return;
        ValueAnimator anim = ValueAnimator.ofObject(new ArgbEvaluator(), start, targetColor);
        anim.setDuration(420);
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
        @Override
            public void onAnimationUpdate(ValueAnimator a) {
                currentAmbientColor = (Integer) a.getAnimatedValue();
        applyAmbientGradient(currentAmbientColor);
                    }
            });
        anim.start();
                    }

    private void applyAmbientGradient(int topColor) {
        int bgMode = MusicPlayerStylePrefs.getBgMode(this);
        int appBg = ThemeManager.bgColor(this);
        int accent = playerAccent();
        // CRITICAL Z-ORDER: root stays TRANSPARENT so SpectrumWaveView, StudioLightingBackdropView & SheetBackdropView are NEVER covered!
        if (root != null) root.setBackgroundColor(Color.TRANSPARENT);
        if (playerBackdropFrame == null) return;

        if ((videoBgZoomActive && videoMode && !videoFullscreen)
                || (bgMode == MusicPlayerStylePrefs.BG_CUSTOM_WALLPAPER
                && MusicPlayerStylePrefs.hasCustomWallpaper(this))) {
            playerBackdropFrame.setBackgroundColor(appBg);
            return;
                    }
            int effTheme = getEffectivePlayerTheme();
        if (effTheme == MusicPlayerStylePrefs.THEME_RETRO) {
            playerBackdropFrame.setBackgroundColor(0xFF070511);
            return;
                    }
        if (effTheme == MusicPlayerStylePrefs.THEME_GLASS) {
            int topGlow = Color.argb(ThemeManager.isLight(this) ? 95 : 155,
                    Color.red(topColor), Color.green(topColor), Color.blue(topColor));
            int midGlow = Color.argb(ThemeManager.isLight(this) ? 55 : 95,
                    Color.red(accent), Color.green(accent), Color.blue(accent));
            playerBackdropFrame.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[]{topGlow, midGlow, appBg}));
            return;
                    }
        if (bgMode == MusicPlayerStylePrefs.BG_AMBIENT_GLOW) {
            int effTop = ThemeManager.isLight(this)
                    ? Color.argb(46, Color.red(topColor), Color.green(topColor), Color.blue(topColor))
                    : MusicColorExtractor.deepenColor(topColor, 0.72f);
            GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{effTop, appBg, appBg});
            playerBackdropFrame.setBackground(bg);
            return;
                    }
            playerBackdropFrame.setBackgroundColor(appBg);
                    }

    private void updateQuickDownloadBadge() {
        if (quickDownloadBtn == null || quickDlPctTv == null) return;
        int accent = playerAccent();
        boolean light = !isPlayerDarkCanvas();
        if (currentTrack == null || currentTrack.videoId == null || currentTrack.videoId.isEmpty()) {
            if (quickDlRingView != null) {
                quickDlRingView.setDownloadState(PlayerThemeViews.DownloadProgressRingView.STATE_IDLE, 0, accent, light);
                    }
            quickDownloadBtn.setImageResource(R.drawable.ic_download);
            quickDownloadBtn.setColorFilter(themeInkMuted(), PorterDuff.Mode.SRC_IN);
            quickDownloadBtn.setScaleX(1f);
            quickDownloadBtn.setScaleY(1f);
            quickDownloadBtn.setAlpha(1f);
        quickDlPctTv.setVisibility(View.GONE);
            return;
                    }
        MusicDownloadManager dlMgr = MusicDownloadManager.get(this);
                if (dlMgr.isDownloaded(currentTrack.videoId)) {
            int doneColor = MusicPlayerStylePrefs.isDynamicSongAccentEnabled(this) ? accent : 0xFF10B981;
            if (quickDlRingView != null) {
                quickDlRingView.setDownloadState(PlayerThemeViews.DownloadProgressRingView.STATE_DONE, 100, doneColor, light);
                    }
            quickDownloadBtn.setImageResource(R.drawable.ic_check);
            quickDownloadBtn.setColorFilter(MusicHubController.contrastInkFor(doneColor), PorterDuff.Mode.SRC_IN);
            quickDownloadBtn.setScaleX(0.62f);
            quickDownloadBtn.setScaleY(0.62f);
            quickDownloadBtn.setAlpha(1f);
        quickDlPctTv.setVisibility(View.GONE);
            } else {
            MusicDownloadManager.ActiveDownload active = dlMgr.getActiveDownload(currentTrack.videoId);
            if (active != null) {
            if (quickDlRingView != null) {
                    quickDlRingView.setDownloadState(PlayerThemeViews.DownloadProgressRingView.STATE_DOWNLOADING,
                            active.percent, accent, light);
                    }
                quickDownloadBtn.setAlpha(0f);
                quickDlPctTv.setText(active.percent + "%");
                quickDlPctTv.setTextColor(accent);
                quickDlPctTv.setBackground(null);
                quickDlPctTv.setVisibility(View.VISIBLE);
            } else {
            if (quickDlRingView != null) {
                quickDlRingView.setDownloadState(PlayerThemeViews.DownloadProgressRingView.STATE_IDLE, 0, accent, light);
                    }
            quickDownloadBtn.setImageResource(R.drawable.ic_download);
                quickDownloadBtn.setColorFilter(themeInkPrimary(), PorterDuff.Mode.SRC_IN);
            quickDownloadBtn.setScaleX(1f);
            quickDownloadBtn.setScaleY(1f);
            quickDownloadBtn.setAlpha(1f);
        quickDlPctTv.setVisibility(View.GONE);
                    }
                    }
                    }

    private void showArtistQuickSheet(final String artistName) {
        final String cleanArtist = artistName.replaceAll("(?i)\\s*-\\s*Topic$", "").trim();
        UiKit.showBottomSheet(this, cleanArtist, "Top songs by this artist",
                new UiKit.SheetContentBuilder() {
        @Override
                    public void build(final LinearLayout body, final Dialog dialog) {
                        final TextView status = UiKit.label(MusicPlayerActivity.this,
                                "Loading songs...", 13f,
                                ThemeManager.textMuted(MusicPlayerActivity.this),
                                UiKit.fontRegular(MusicPlayerActivity.this));
                        status.setPadding(UiKit.dp(MusicPlayerActivity.this, 8),
                                UiKit.dp(MusicPlayerActivity.this, 14),
                                UiKit.dp(MusicPlayerActivity.this, 8),
                                UiKit.dp(MusicPlayerActivity.this, 14));
                        body.addView(status);

            IO.execute(new Runnable() {
        @Override
        public void run() {
                try {
                                    final MusicModels.SearchResults res = MusicInnerTubeClient.get(MusicPlayerActivity.this)
                                            .search(cleanArtist, MusicInnerTubeClient.FILTER_SONG);
            uiHandler.post(new Runnable() {
        @Override
        public void run() {
            if (isFinishing()) return;
                                            body.removeAllViews();
                                            if (res == null || res.tracks.isEmpty()) {
                                                status.setText("No tracks found for " + cleanArtist);
                        body.addView(status);
            return;
                    }
                                            final List<MusicModels.Track> list = res.tracks;
                                            int cap = Math.min(15, list.size());
                                            for (int i = 0; i < cap; i++) {
                                                final MusicModels.Track t = list.get(i);
                                                body.addView(MusicUiBuilder.trackRow(MusicPlayerActivity.this, t, i + 1, true,
                                                         new MusicUiBuilder.OnTrackClick() {
        @Override
                                                            public void onClick(MusicModels.Track clicked) {
                                            dialog.dismiss();
                                                                MusicUiBuilder.playTrack(MusicPlayerActivity.this, clicked, list, Math.max(0, list.indexOf(clicked)));
                    }
                                                        }, null));
                    }
                    }
            });
                                } catch (Throwable ignored) {
            uiHandler.post(new Runnable() {
        @Override
        public void run() {
            if (isFinishing()) return;
                                            status.setText("Could not load artist songs");
                    }
            });
                    }
                    }
            });
                    }
            });
                    }

    private void updateLikeIcon(boolean liked, boolean animate) {
        likeBtn.setImageResource(liked ? R.drawable.ic_heart_filled : R.drawable.ic_heart);
        likeBtn.setColorFilter(liked ? playerAccent() : themeInkPrimary(), PorterDuff.Mode.SRC_IN);
        if (animate) {
            likeBtn.setScaleX(0.75f);
            likeBtn.setScaleY(0.75f);
            likeBtn.animate().scaleX(1f).scaleY(1f).setDuration(220).setInterpolator(ease).start();
                    }
                    }

    private void setLoading(boolean loading) {
        loadingSpinner.setVisibility(loading ? View.VISIBLE : View.GONE);
        playPauseIcon.setVisibility(loading ? View.GONE : View.VISIBLE);
                    }

    private void syncUiState() {
        boolean playing = engine.isPlaying();
        boolean buffering = engine.isBuffering();
        boolean waitingForStart = streamResolving || (buffering && !playing);

        if (waitingForStart) {
        setLoading(true);
            } else {
                setLoading(false);
            playPauseIcon.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
        if (fsPlayPauseBtn != null) {
            fsPlayPauseBtn.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
                    }
        updateVideoQualityBadge();
                    }

        // Breathing album art scale (1.0x playing or loading, 0.90x only when genuinely paused)
        boolean visualActive = playing || waitingForStart;
        if (visualActive != lastBreathingPlaying) {
            lastBreathingPlaying = visualActive;
            float s = visualActive ? 1.0f : 0.90f;
            artCardWrap.animate().scaleX(s).scaleY(s).setDuration(240).setInterpolator(ease).start();
                    }
        updateVinylSpinState(playing);

                    long dur = engine.getDurationMs();
                            long pos = engine.getPositionMs();
        if (!userSeeking && dur > 0) {
            int pct = (int) ((Math.min(pos, dur) * 1000L) / dur);
            String elStr = MusicModels.formatTimeCode(pos / 1000L);
            String durStr = MusicModels.formatTimeCode(dur / 1000L);
            seekBar.setProgress(pct);
            if (customSeekBar != null) {
                customSeekBar.setTotalDurationMs(dur);
                customSeekBar.setProgress(pct);
                customSeekBar.setPlaying(playing);
                    }
            if (arcDialSeekView != null && arcDialSeekView.getVisibility() == View.VISIBLE) {
                arcDialSeekView.setProgress(pct);
                    }
            if (spectrumWaveView != null && spectrumWaveView.getVisibility() == View.VISIBLE) {
                spectrumWaveView.setPlaying(playing);
                    }
            updateInlineLyricsLine(pos);
            elapsedTv.setText(elStr);
            durationTv.setText(durStr);
            if (fsSeekBar != null) fsSeekBar.setProgress(pct);
            if (fsElapsedTv != null) fsElapsedTv.setText(elStr);
            if (fsDurationTv != null) fsDurationTv.setText(durStr);
                    }
        if (videoFullscreen && currentTrack != null) {
            if (fsTitleTv != null) fsTitleTv.setText(currentTrack.title != null ? currentTrack.title : "");
            if (fsArtistTv != null) fsArtistTv.setText(currentTrack.artist != null ? currentTrack.artist : "");
                    }

                syncTransportBadges();
        updateQuickDownloadBadge();
                    }

    private void syncTransportBadges() {
        int accent = playerAccent();
        boolean shuf = engine.isMusicShuffleActive();
        shuffleBtn.setColorFilter(shuf ? accent : themeInkMuted(), PorterDuff.Mode.SRC_IN);
        shuffleDot.setBackground(UiKit.circle(accent));
        shuffleDot.setVisibility(shuf ? View.VISIBLE : View.INVISIBLE);

                int rm = engine.getMusicRepeatMode();
        repeatBtn.setColorFilter(rm != PlayerEngine.REPEAT_OFF ? accent : themeInkMuted(),
                PorterDuff.Mode.SRC_IN);
        repeatOneBadge.setTextColor(accent);
        repeatOneBadge.setVisibility(rm == PlayerEngine.REPEAT_ONE ? View.VISIBLE : View.GONE);
                    }

    // ==================== BOTTOM SHEETS: UP NEXT / LYRICS / RELATED / MENU ====================

    private void showUpNextSheet() {
        final List<KaiTubeModels.VideoItem> q = engine.getFullQueue();
        final int activeIdx = engine.getCurrentQueueIndex();
        String activeCat = engine.getActiveQueueCategory();
        String sheetTitle = (activeCat != null && !activeCat.isEmpty())
                ? ("Up Next • " + activeCat) : "Up Next";
        int upcomingCount = (activeIdx >= 0 && activeIdx < q.size()) ? (q.size() - 1 - activeIdx) : q.size();
        String sheetSub;
                        if (q.isEmpty()) {
            sheetSub = "Queue is empty";
        } else if (activeIdx >= 0 && activeIdx < q.size()) {
            sheetSub = "Track " + (activeIdx + 1) + " of " + q.size()
                    + " • " + upcomingCount + " up next"
                    + (activeCat != null && !activeCat.isEmpty() ? (" • " + activeCat) : "");
            } else {
            sheetSub = q.size() + " songs queued"
                    + (activeCat != null && !activeCat.isEmpty() ? (" • " + activeCat) : "");
                    }
        final int activeAccent = playerAccent();
        final int softHighlight = ThemeManager.withAlpha(activeAccent, 26);

        UiKit.showBottomSheet(this, sheetTitle, sheetSub,
                new UiKit.SheetContentBuilder() {
                    private View buildQueueRow(final int idx, final Dialog dialog) {
                        final MusicModels.Track t = MusicModels.Track.fromVideoItem(q.get(idx));
                        LinearLayout row = MusicUiBuilder.trackRow(MusicPlayerActivity.this, t, idx + 1, true,
                                                         new MusicUiBuilder.OnTrackClick() {
        @Override
                                                            public void onClick(MusicModels.Track clicked) {
                                            dialog.dismiss();
                                        engine.playFullQueueIndex(idx);
                    }
                                }, null);
                        if (activeIdx >= 0) {
                            if (idx < activeIdx) {
                                row.setAlpha(0.55f);
                            } else if (idx == activeIdx) {
                                // Clean, minimal highlight: soft borderless tint + accent title & track number
                                row.setBackground(UiKit.roundedRect(softHighlight,
                                        UiKit.dp(MusicPlayerActivity.this, 10), 0, 0));
                                if (row.getChildCount() >= 3) {
                                    if (row.getChildAt(0) instanceof TextView) {
                                        ((TextView) row.getChildAt(0)).setTextColor(activeAccent);
                    }
                                    if (row.getChildAt(2) instanceof LinearLayout) {
                                        LinearLayout tc = (LinearLayout) row.getChildAt(2);
                                        if (tc.getChildCount() > 0 && tc.getChildAt(0) instanceof TextView) {
                                            ((TextView) tc.getChildAt(0)).setTextColor(activeAccent);
                    }
                    }
                    }
                    }
                    }
                        return row;
                    }

        @Override
                    public void build(final LinearLayout body, final Dialog dialog) {
                        if (q.isEmpty()) {
                            TextView empty = UiKit.label(MusicPlayerActivity.this,
                                    "No tracks in queue yet. Related radio tracks load automatically.",
                                    13f, ThemeManager.textMuted(MusicPlayerActivity.this),
                                UiKit.fontRegular(MusicPlayerActivity.this));
                            empty.setPadding(UiKit.dp(MusicPlayerActivity.this, 16),
                            UiKit.dp(MusicPlayerActivity.this, 16),
                            UiKit.dp(MusicPlayerActivity.this, 16),
                                    UiKit.dp(MusicPlayerActivity.this, 16));
                            body.addView(empty);
            return;
                    }
                        final int total = Math.min(q.size(), 100);
                        final int firstBatch = Math.min(total, Math.max(12, Math.min(24, activeIdx + 8)));
                        final View[] activeRowHolder = {null};
                        for (int i = 0; i < firstBatch; i++) {
                            View row = buildQueueRow(i, dialog);
                            if (i == activeIdx) activeRowHolder[0] = row;
                            body.addView(row);
                    }
                        if (activeRowHolder[0] != null && activeIdx > 1 && body.getParent() instanceof ScrollView) {
                            final ScrollView sv = (ScrollView) body.getParent();
                            final View targetRow = activeRowHolder[0];
                            targetRow.post(new Runnable() {
        @Override
        public void run() {
                                    int y = Math.max(0, targetRow.getTop() - UiKit.dp(MusicPlayerActivity.this, 56));
                                    sv.scrollTo(0, y);
                    }
            });
                    }
                        if (total > firstBatch) {
                            final int[] nextIdx = {firstBatch};
                            final Runnable chunkAdder = new Runnable() {
        @Override
        public void run() {
                                        if (isFinishing() || !dialog.isShowing()) return;
                                    int end = Math.min(total, nextIdx[0] + 12);
                                    for (int i = nextIdx[0]; i < end; i++) {
                            View row = buildQueueRow(i, dialog);
                                        if (i == activeIdx && activeRowHolder[0] == null) {
                                            activeRowHolder[0] = row;
                                            if (body.getParent() instanceof ScrollView) {
                            final ScrollView sv = (ScrollView) body.getParent();
                                                final View targetRow = row;
                            targetRow.post(new Runnable() {
        @Override
        public void run() {
                                    int y = Math.max(0, targetRow.getTop() - UiKit.dp(MusicPlayerActivity.this, 56));
                                    sv.scrollTo(0, y);
                    }
            });
                    }
                    }
                            body.addView(row);
                    }
                                    nextIdx[0] = end;
                                    if (nextIdx[0] < total) {
                                        uiHandler.postDelayed(this, 16L);
                    }
                    }
    };
                            uiHandler.post(chunkAdder);
                    }
                    }
            });
                    }

    private void showLyricsSheet() {
                if (currentTrack == null) return;
        final MusicModels.Track track = currentTrack;
        final long durSec = engine.getDurationMs() > 0 ? (engine.getDurationMs() / 1000L) : track.durationSec;

        UiKit.showBottomSheet(this, "Lyrics", track.title + (track.artist.isEmpty() ? "" : " • " + track.artist),
                new UiKit.SheetContentBuilder() {
        @Override
                    public void build(final LinearLayout body, final Dialog dialog) {
                        final ScrollView lyricsScroll = new ScrollView(MusicPlayerActivity.this);
                        lyricsScroll.setVerticalScrollBarEnabled(false);
                        final LinearLayout linesBox = new LinearLayout(MusicPlayerActivity.this);
                        linesBox.setOrientation(LinearLayout.VERTICAL);
                        linesBox.setPadding(UiKit.dp(MusicPlayerActivity.this, 8),
                                UiKit.dp(MusicPlayerActivity.this, 10),
                                UiKit.dp(MusicPlayerActivity.this, 8),
                                UiKit.dp(MusicPlayerActivity.this, 24));
                        linesBox.addView(MusicUiBuilder.musicLoadingSkeleton(MusicPlayerActivity.this));
                        lyricsScroll.addView(linesBox);
                        body.addView(lyricsScroll, new LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT,
                                UiKit.dp(MusicPlayerActivity.this, 400)));

                        final Runnable[] syncTicker = new Runnable[1];
                        dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
        @Override
                            public void onDismiss(DialogInterface d) {
                                if (syncTicker[0] != null) uiHandler.removeCallbacks(syncTicker[0]);
                    }
            });

            IO.execute(new Runnable() {
        @Override
        public void run() {
                                final LyricsClient.LyricsResult res = LyricsClient.fetchLyrics(
                                        track.videoId, track.title, track.artist, durSec);
            uiHandler.post(new Runnable() {
        @Override
        public void run() {
                                        if (isFinishing() || !dialog.isShowing()) return;
                                        linesBox.removeAllViews();
                                        if (res == null || res.lines.isEmpty()) {
                                            TextView none = UiKit.label(MusicPlayerActivity.this,
                                                    "No lyrics found for this track on LRCLIB.",
                                                    14f, ThemeManager.textMuted(MusicPlayerActivity.this),
                                                    UiKit.fontMedium(MusicPlayerActivity.this));
                                            none.setGravity(Gravity.CENTER);
                                            none.setPadding(UiKit.dp(MusicPlayerActivity.this, 16),
                                                    UiKit.dp(MusicPlayerActivity.this, 48),
                            UiKit.dp(MusicPlayerActivity.this, 16),
                                UiKit.dp(MusicPlayerActivity.this, 24));
                                            linesBox.addView(none);
            return;
                    }

                                        final TextView[] lineViews = new TextView[res.lines.size()];
                                        final int lyrStyle = MusicPlayerStylePrefs.getLyricsStyle(MusicPlayerActivity.this);
                                        final boolean lyrBoldFlag = (lyrStyle == MusicPlayerStylePrefs.LYRICS_KARAOKE);

                                        LinearLayout hdrRow = new LinearLayout(MusicPlayerActivity.this);
                                        hdrRow.setOrientation(LinearLayout.HORIZONTAL);
                                        hdrRow.setGravity(Gravity.CENTER_VERTICAL);
                                        hdrRow.setPadding(UiKit.dp(MusicPlayerActivity.this, 6), 0,
                                                UiKit.dp(MusicPlayerActivity.this, 6), UiKit.dp(MusicPlayerActivity.this, 12));

                                        TextView badge = UiKit.label(MusicPlayerActivity.this,
                                                res.synced ? "SYNCED LYRICS" : "LYRICS",
                                                10f, playerAccent(),
                                                UiKit.fontBold(MusicPlayerActivity.this));
                                        badge.setLetterSpacing(0.08f);
                                        hdrRow.addView(badge, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

                                        final TextView fontChip = UiKit.label(MusicPlayerActivity.this,
                                                "Aa · " + MusicPlayerStylePrefs.getLyricsFontName(MusicPlayerActivity.this),
                                                11.5f, ThemeManager.textPrimary(MusicPlayerActivity.this),
                                                UiKit.fontSemiBold(MusicPlayerActivity.this));
                                        fontChip.setPadding(UiKit.dp(MusicPlayerActivity.this, 10), UiKit.dp(MusicPlayerActivity.this, 4),
                                                UiKit.dp(MusicPlayerActivity.this, 10), UiKit.dp(MusicPlayerActivity.this, 4));
                                        fontChip.setBackground(UiKit.roundedRect(
                                                ThemeManager.surfaceAltColor(MusicPlayerActivity.this),
                                                UiKit.dp(MusicPlayerActivity.this, 12), 1,
                                                ThemeManager.lineColor(MusicPlayerActivity.this)));
                                        fontChip.setOnClickListener(new View.OnClickListener() {
        @Override
            public void onClick(View v) {
                                                int next = (MusicPlayerStylePrefs.getLyricsFont(MusicPlayerActivity.this) + 1)
                                                        % MusicPlayerStylePrefs.LYRICS_FONT_NAMES.length;
                                                MusicPlayerStylePrefs.setLyricsFont(MusicPlayerActivity.this, next);
                                                fontChip.setText("Aa · " + MusicPlayerStylePrefs.LYRICS_FONT_NAMES[next]);
                                                android.graphics.Typeface tf = MusicPlayerStylePrefs.resolveLyricsTypeface(
                                                        MusicPlayerActivity.this, next, lyrBoldFlag);
                                                for (TextView tv : lineViews) {
                                                    if (tv != null) tv.setTypeface(tf);
                    }
                                                applyPlayerLayoutStyle();
                    }
            });
                                        hdrRow.addView(fontChip);
                                        linesBox.addView(hdrRow);

                                        final int normalColor = ThemeManager.isLight(MusicPlayerActivity.this)
                                                ? 0x78111318 : 0x70FFFFFF;
                                        final int activeColor = ThemeManager.textPrimary(MusicPlayerActivity.this);

                                        final float baseSp = lyrStyle == MusicPlayerStylePrefs.LYRICS_KARAOKE ? 20.5f
                                                : (lyrStyle == MusicPlayerStylePrefs.LYRICS_COMPACT ? 14.5f : 17.5f);
                                        final float activeSp = lyrStyle == MusicPlayerStylePrefs.LYRICS_KARAOKE ? 24.0f
                                                : (lyrStyle == MusicPlayerStylePrefs.LYRICS_COMPACT ? 16.0f : 19.5f);
                                        final int vPadDp = lyrStyle == MusicPlayerStylePrefs.LYRICS_KARAOKE ? 11
                                                : (lyrStyle == MusicPlayerStylePrefs.LYRICS_COMPACT ? 5 : 8);
                                        final android.graphics.Typeface activeLyrTf =
                                                MusicPlayerStylePrefs.getActiveLyricsTypeface(MusicPlayerActivity.this, lyrBoldFlag);

                                        for (int i = 0; i < res.lines.size(); i++) {
                                            final LyricsClient.Line line = res.lines.get(i);
                                            TextView ltv = UiKit.label(MusicPlayerActivity.this, line.text,
                                                    res.synced ? baseSp : Math.max(14f, baseSp - 1.5f),
                                                    res.synced ? normalColor : activeColor,
                                                    activeLyrTf);
                                            if (lyrStyle == MusicPlayerStylePrefs.LYRICS_KARAOKE) {
                                                ltv.setGravity(Gravity.CENTER_HORIZONTAL);
                    }
                                            ltv.setLineSpacing(0f, 1.25f);
                                            ltv.setPadding(UiKit.dp(MusicPlayerActivity.this, 6),
                                                    UiKit.dp(MusicPlayerActivity.this, vPadDp),
                                                    UiKit.dp(MusicPlayerActivity.this, 6),
                                                    UiKit.dp(MusicPlayerActivity.this, vPadDp));
                                            if (res.synced && line.timeMs >= 0) {
                                                ltv.setOnClickListener(new View.OnClickListener() {
        @Override
            public void onClick(View v) {
                                                        engine.seekTo(line.timeMs);
                    }
            });
                    }
                                            lineViews[i] = ltv;
                                            linesBox.addView(ltv);
                    }

                                        if (res.synced) {
                                            final int[] lastActive = {-1};
                                            syncTicker[0] = new Runnable() {
        @Override
        public void run() {
                                                    if (!dialog.isShowing() || isFinishing()) return;
                            long pos = engine.getPositionMs();
                                                    int active = -1;
                                        for (int i = 0; i < res.lines.size(); i++) {
                                                        if (res.lines.get(i).timeMs <= pos + 200L) {
                                                            active = i;
            } else {
                                                            break;
                    }
                    }
                                                    if (active != lastActive[0]) {
                                                        if (lastActive[0] >= 0 && lastActive[0] < lineViews.length) {
                                                            lineViews[lastActive[0]].setTextColor(normalColor);
                                                            lineViews[lastActive[0]].setTextSize(baseSp);
                    }
                                                        lastActive[0] = active;
                                                        if (active >= 0 && active < lineViews.length) {
                                                            TextView av = lineViews[active];
                                                            av.setTextColor(activeColor);
                                                            av.setTextSize(activeSp);
                                                            int targetY = Math.max(0, av.getTop() - UiKit.dp(MusicPlayerActivity.this, 130));
                                                            lyricsScroll.smoothScrollTo(0, targetY);
                    }
                    }
                                                    uiHandler.postDelayed(this, 250);
                    }
    };
                                            uiHandler.post(syncTicker[0]);
                    }
                    }
            });
                    }
            });
                    }
            });
                    }

    private void showRelatedSheet() {
        if (currentTrack == null || currentTrack.videoId.isEmpty()) return;
        final String vid = currentTrack.videoId;
        final String artist = currentTrack.artist != null ? currentTrack.artist : "";

        UiKit.showBottomSheet(this, "Related & Mixes",
                "Pick a category — Play All or set Up Next queue",
                new UiKit.SheetContentBuilder() {
        @Override
                    public void build(final LinearLayout body, final Dialog dialog) {
                        HorizontalScrollView chipScroll = new HorizontalScrollView(MusicPlayerActivity.this);
                        chipScroll.setHorizontalScrollBarEnabled(false);
                        final LinearLayout chipRow = new LinearLayout(MusicPlayerActivity.this);
                        chipRow.setOrientation(LinearLayout.HORIZONTAL);
                        chipRow.setPadding(UiKit.dp(MusicPlayerActivity.this, 4),
                                UiKit.dp(MusicPlayerActivity.this, 4),
                                UiKit.dp(MusicPlayerActivity.this, 4),
                                UiKit.dp(MusicPlayerActivity.this, 10));
                        chipScroll.addView(chipRow);
                        body.addView(chipScroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

                        final LinearLayout contentBox = new LinearLayout(MusicPlayerActivity.this);
                        contentBox.setOrientation(LinearLayout.VERTICAL);
                        body.addView(contentBox, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

                        final String[] activeCategoryTitle = {"Related"};
                        final int[] loadSeq = {0};
                        final List<ValueAnimator> chipSkeletonAnims = new ArrayList<>();

                        dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
        @Override
                            public void onDismiss(DialogInterface d) {
                                for (ValueAnimator va : chipSkeletonAnims) va.cancel();
                                chipSkeletonAnims.clear();
                    }
            });

                        final Runnable[] renderChipsRef = new Runnable[1];
                        final List<MusicInnerTubeClient.RadioChip> chipList = new ArrayList<>();
                        final MusicInnerTubeClient.RadioChip defaultChip =
                                new MusicInnerTubeClient.RadioChip("Related", "RDAMVM" + vid, "");
                        final java.util.concurrent.atomic.AtomicReference<MusicInnerTubeClient.RadioChip> selectedRef =
                                new java.util.concurrent.atomic.AtomicReference<>(defaultChip);

                        final Runnable renderCategoryResults = new Runnable() {
        @Override
        public void run() {
                                final MusicInnerTubeClient.RadioChip chip = selectedRef.get();
                                if (chip == null) return;
                                final String cacheKey = vid + "|" + chip.title.toLowerCase(java.util.Locale.US);
                                final List<MusicModels.Track> catTracks = RELATED_TRACKS_CACHE.get(cacheKey);
                                final boolean isDefaultRelated = "Related".equalsIgnoreCase(chip.title);
                                final MusicModels.HomeFeed relFeed = isDefaultRelated ? RELATED_FEED_CACHE.get(vid) : null;

                                contentBox.removeAllViews();
                                if (catTracks == null || catTracks.isEmpty()) {
                            TextView empty = UiKit.label(MusicPlayerActivity.this,
                                            "No songs found in " + chip.title + " right now.", 13f,
                                ThemeManager.textMuted(MusicPlayerActivity.this),
                                UiKit.fontRegular(MusicPlayerActivity.this));
                            empty.setPadding(UiKit.dp(MusicPlayerActivity.this, 16),
                                            UiKit.dp(MusicPlayerActivity.this, 24),
                            UiKit.dp(MusicPlayerActivity.this, 16),
                                UiKit.dp(MusicPlayerActivity.this, 24));
                                    contentBox.addView(empty);
            return;
                    }

                                LinearLayout bar = new LinearLayout(MusicPlayerActivity.this);
                                bar.setOrientation(LinearLayout.HORIZONTAL);
                                bar.setGravity(Gravity.CENTER_VERTICAL);
                                bar.setPadding(UiKit.dp(MusicPlayerActivity.this, 4),
                                        UiKit.dp(MusicPlayerActivity.this, 2),
                                UiKit.dp(MusicPlayerActivity.this, 4),
                                UiKit.dp(MusicPlayerActivity.this, 10));

                                TextView countTv = UiKit.label(MusicPlayerActivity.this,
                                        chip.title + " • " + catTracks.size(),
                                        13f, ThemeManager.textPrimary(MusicPlayerActivity.this),
                                                UiKit.fontBold(MusicPlayerActivity.this));
                                countTv.setSingleLine(true);
                                countTv.setEllipsize(TextUtils.TruncateAt.END);
                                bar.addView(countTv, new LinearLayout.LayoutParams(
                                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        int accent = playerAccent();
        int accentInk = MusicHubController.contrastInkFor(accent);

                                // Play All compact button
                                LinearLayout playAllBtn = new LinearLayout(MusicPlayerActivity.this);
                                playAllBtn.setOrientation(LinearLayout.HORIZONTAL);
                                playAllBtn.setGravity(Gravity.CENTER_VERTICAL);
                                playAllBtn.setPadding(UiKit.dp(MusicPlayerActivity.this, 10),
                                                    UiKit.dp(MusicPlayerActivity.this, 6),
                                UiKit.dp(MusicPlayerActivity.this, 10),
                                        UiKit.dp(MusicPlayerActivity.this, 6));
                                playAllBtn.setBackground(UiKit.roundedRect(accent, UiKit.dp(MusicPlayerActivity.this, 14), 0, 0));
                                ImageView paIc = UiKit.iconView(MusicPlayerActivity.this, R.drawable.ic_play, 13, accentInk);
                                LinearLayout.LayoutParams paIcLp = new LinearLayout.LayoutParams(
                                        UiKit.dp(MusicPlayerActivity.this, 13), UiKit.dp(MusicPlayerActivity.this, 13));
                                paIcLp.setMarginEnd(UiKit.dp(MusicPlayerActivity.this, 4));
                                playAllBtn.addView(paIc, paIcLp);
                                playAllBtn.addView(UiKit.label(MusicPlayerActivity.this, "Play All", 11.5f,
                                        accentInk, UiKit.fontBold(MusicPlayerActivity.this)));
                                playAllBtn.setOnClickListener(new View.OnClickListener() {
        @Override
            public void onClick(View v) {
                                            dialog.dismiss();
                                        engine.playCategoryQueue(catTracks.get(0), catTracks, 0,
                                                chip.title, chip.playlistId, chip.params, artist);
                        Toast.makeText(MusicPlayerActivity.this,
                                                "Playing " + chip.title + " (" + catTracks.size() + " songs)",
                        Toast.LENGTH_SHORT).show();
                    }
            });
                                AnimKit.applyPressScale(playAllBtn);
                                LinearLayout.LayoutParams paLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                                paLp.setMarginEnd(UiKit.dp(MusicPlayerActivity.this, 6));
                                bar.addView(playAllBtn, paLp);

                                // Compact "Up Next" icon button — replaces Up Next queue without stopping current song
                                LinearLayout upNextBtn = new LinearLayout(MusicPlayerActivity.this);
                                upNextBtn.setOrientation(LinearLayout.HORIZONTAL);
                                upNextBtn.setGravity(Gravity.CENTER_VERTICAL);
                                upNextBtn.setPadding(UiKit.dp(MusicPlayerActivity.this, 9),
                                                    UiKit.dp(MusicPlayerActivity.this, 6),
                                UiKit.dp(MusicPlayerActivity.this, 10),
                                        UiKit.dp(MusicPlayerActivity.this, 6));
                                upNextBtn.setBackground(UiKit.roundedRect(
                            ThemeManager.surface2Color(MusicPlayerActivity.this),
                                UiKit.dp(MusicPlayerActivity.this, 14),
                                        ThemeManager.lineColor(MusicPlayerActivity.this), 1));
                                ImageView unIc = UiKit.iconView(MusicPlayerActivity.this, R.drawable.ic_queue, 14,
                                        ThemeManager.textPrimary(MusicPlayerActivity.this));
                                LinearLayout.LayoutParams unIcLp = new LinearLayout.LayoutParams(
                                        UiKit.dp(MusicPlayerActivity.this, 14), UiKit.dp(MusicPlayerActivity.this, 14));
                                unIcLp.setMarginEnd(UiKit.dp(MusicPlayerActivity.this, 4));
                                upNextBtn.addView(unIc, unIcLp);
                                upNextBtn.addView(UiKit.label(MusicPlayerActivity.this, "Up Next", 11.5f,
                                        ThemeManager.textPrimary(MusicPlayerActivity.this),
                                        UiKit.fontSemiBold(MusicPlayerActivity.this)));
                                upNextBtn.setOnClickListener(new View.OnClickListener() {
        @Override
            public void onClick(View v) {
                                        engine.replaceUpNextWithCategory(catTracks, chip.title,
                                                chip.playlistId, chip.params, artist);
                        Toast.makeText(MusicPlayerActivity.this,
                                                "Up Next set to " + chip.title + " (" + catTracks.size() + " songs)",
                        Toast.LENGTH_SHORT).show();
                    }
            });
                                AnimKit.applyPressScale(upNextBtn);
                                LinearLayout.LayoutParams unLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                                unLp.setMarginEnd(UiKit.dp(MusicPlayerActivity.this, 6));
                                bar.addView(upNextBtn, unLp);

                                // Compact Shuffle icon button
                                ImageView shufIc = UiKit.iconButton(MusicPlayerActivity.this, R.drawable.ic_shuffle, 16, 30,
                                        ThemeManager.textPrimary(MusicPlayerActivity.this), new Runnable() {
        @Override
        public void run() {
                                            dialog.dismiss();
                                                List<MusicModels.Track> shuffled = new ArrayList<>(catTracks);
                                                Collections.shuffle(shuffled);
                                                engine.playCategoryQueue(shuffled.get(0), shuffled, 0,
                                                chip.title, chip.playlistId, chip.params, artist);
                        Toast.makeText(MusicPlayerActivity.this,
                                                        "Shuffling " + chip.title + " (" + shuffled.size() + " songs)",
                        Toast.LENGTH_SHORT).show();
                    }
            });
                                shufIc.setBackground(UiKit.roundedRect(
                            ThemeManager.surface2Color(MusicPlayerActivity.this),
                                        UiKit.dp(MusicPlayerActivity.this, 15),
                                        ThemeManager.lineColor(MusicPlayerActivity.this), 1));
                                bar.addView(shufIc);
                                contentBox.addView(bar);

                                final int totalRel = Math.min(catTracks.size(), 60);
                                final int firstRel = Math.min(totalRel, 12);
                                final int renderSnap = loadSeq[0];
                                final Runnable appendShelves = new Runnable() {
        @Override
        public void run() {
                                        if (isFinishing() || !dialog.isShowing() || renderSnap != loadSeq[0]) return;
                                if (isDefaultRelated && relFeed != null) {
                                    for (MusicModels.HomeShelf shelf : relFeed.shelves) {
                                        if (shelf.items.isEmpty()) continue;
                                        contentBox.addView(MusicUiBuilder.sectionHeader(
                                                MusicPlayerActivity.this, shelf.title, shelf.strapline));
                                        contentBox.addView(MusicUiBuilder.collectionCarousel(
                                                MusicPlayerActivity.this, shelf.items,
                                                new MusicUiBuilder.OnCollectionClick() {
        @Override
                                                    public void onClick(MusicModels.CollectionItem item) {
                                            dialog.dismiss();
                                                        MusicUiBuilder.openCollection(MusicPlayerActivity.this, item);
                    }
                                    }));
                    }
                    }
                    }
    };
                                for (int i = 0; i < firstRel; i++) {
                            final int idx = i;
                                    final MusicModels.Track t = catTracks.get(i);
                                    contentBox.addView(MusicUiBuilder.trackRow(MusicPlayerActivity.this, t, i + 1, true,
                                                         new MusicUiBuilder.OnTrackClick() {
        @Override
                                                            public void onClick(MusicModels.Track clicked) {
                                            dialog.dismiss();
                                                    engine.playCategoryQueue(clicked, catTracks, idx,
                                                chip.title, chip.playlistId, chip.params, artist);
                        Toast.makeText(MusicPlayerActivity.this,
                                                            "Up Next: " + chip.title + " (" + catTracks.size() + " songs)",
                        Toast.LENGTH_SHORT).show();
                    }
                                            },
                                                         new MusicUiBuilder.OnTrackClick() {
        @Override
                                                            public void onClick(MusicModels.Track clicked) {
                                                    MusicUiBuilder.showTrackMenu(MusicPlayerActivity.this, clicked, null);
                    }
                                    }));
                    }
                                if (totalRel > firstRel) {
                                    final int[] nextRelIdx = {firstRel};
                                    final Runnable relChunker = new Runnable() {
        @Override
        public void run() {
                                        if (isFinishing() || !dialog.isShowing() || renderSnap != loadSeq[0]) return;
                                            int end = Math.min(totalRel, nextRelIdx[0] + 12);
                                            for (int i = nextRelIdx[0]; i < end; i++) {
                            final int idx = i;
                                    final MusicModels.Track t = catTracks.get(i);
                                    contentBox.addView(MusicUiBuilder.trackRow(MusicPlayerActivity.this, t, i + 1, true,
                                                         new MusicUiBuilder.OnTrackClick() {
        @Override
                                                            public void onClick(MusicModels.Track clicked) {
                                            dialog.dismiss();
                                                    engine.playCategoryQueue(clicked, catTracks, idx,
                                                chip.title, chip.playlistId, chip.params, artist);
                        Toast.makeText(MusicPlayerActivity.this,
                                                            "Up Next: " + chip.title + " (" + catTracks.size() + " songs)",
                        Toast.LENGTH_SHORT).show();
                    }
                                            },
                                                         new MusicUiBuilder.OnTrackClick() {
        @Override
                                                            public void onClick(MusicModels.Track clicked) {
                                                    MusicUiBuilder.showTrackMenu(MusicPlayerActivity.this, clicked, null);
                    }
                                    }));
                    }
                                            nextRelIdx[0] = end;
                                            if (nextRelIdx[0] < totalRel) {
                                        uiHandler.postDelayed(this, 16L);
            } else {
                                                uiHandler.post(appendShelves);
                    }
                    }
    };
                                    uiHandler.post(relChunker);
            } else {
                                    appendShelves.run();
                    }
                    }
    };

                        final Runnable loadActiveCategory = new Runnable() {
        @Override
        public void run() {
                                final MusicInnerTubeClient.RadioChip chip = selectedRef.get();
                                if (chip == null) return;
                                activeCategoryTitle[0] = chip.title;
                                final String cacheKey = vid + "|" + chip.title.toLowerCase(java.util.Locale.US);

                                // 0ms instant render if already loaded for this song in this session!
                                if (RELATED_TRACKS_CACHE.containsKey(cacheKey)) {
                                    renderCategoryResults.run();
            return;
                    }

                                final int seq = ++loadSeq[0];
                                contentBox.removeAllViews();
                                contentBox.addView(MusicUiBuilder.musicLoadingSkeleton(MusicPlayerActivity.this));

            IO.execute(new Runnable() {
        @Override
        public void run() {
                try {
                                final boolean isDefaultRelated = "Related".equalsIgnoreCase(chip.title);
                                            final MusicModels.HomeFeed relFeed = isDefaultRelated
                                                    ? MusicInnerTubeClient.get(MusicPlayerActivity.this).fetchRelatedContent(vid)
                                                    : null;
                                            final List<MusicModels.Track> catTracks = isDefaultRelated
                                                    ? (relFeed != null && !relFeed.shelves.isEmpty() && !relFeed.shelves.get(0).tracks.isEmpty()
                                                        ? relFeed.shelves.get(0).tracks
                                                        : MusicInnerTubeClient.get(MusicPlayerActivity.this)
                                                            .fetchCategoryTracks(vid, artist, chip.title, chip.playlistId, chip.params, null, 55))
                                                        : MusicInnerTubeClient.get(MusicPlayerActivity.this)
                                                        .fetchCategoryTracks(vid, artist, chip.title, chip.playlistId, chip.params, null, 55);

            uiHandler.post(new Runnable() {
        @Override
        public void run() {
                                                    if (catTracks != null && !catTracks.isEmpty()) {
                                                        if (RELATED_TRACKS_CACHE.size() > 24) {
                                                            RELATED_TRACKS_CACHE.remove(RELATED_TRACKS_CACHE.keySet().iterator().next());
                    }
                                                        RELATED_TRACKS_CACHE.put(cacheKey, catTracks);
                    }
                                if (isDefaultRelated && relFeed != null) {
                                                        if (RELATED_FEED_CACHE.size() > 8) {
                                                            RELATED_FEED_CACHE.remove(RELATED_FEED_CACHE.keySet().iterator().next());
                    }
                                                        RELATED_FEED_CACHE.put(vid, relFeed);
                    }
                                                    if (isFinishing() || !dialog.isShowing() || seq != loadSeq[0]) return;
                                    renderCategoryResults.run();
                    }
            });
                } catch (Throwable ignored) {}
                    }
            });
                    }
    };

                        renderChipsRef[0] = new Runnable() {
        @Override
        public void run() {
                                for (ValueAnimator va : chipSkeletonAnims) va.cancel();
                                chipSkeletonAnims.clear();
                                chipRow.removeAllViews();
                                String cur = activeCategoryTitle[0];
        int accent = playerAccent();
                                int activeInk = MusicHubController.contrastInkFor(accent);
                                for (final MusicInnerTubeClient.RadioChip chip : chipList) {
                                    boolean sel = chip.title.equalsIgnoreCase(cur);
                                    TextView pill = UiKit.label(MusicPlayerActivity.this, chip.title, 12.5f,
                                            sel ? activeInk : ThemeManager.textPrimary(MusicPlayerActivity.this),
                                            sel ? UiKit.fontBold(MusicPlayerActivity.this) : UiKit.fontMedium(MusicPlayerActivity.this));
                                    pill.setPadding(UiKit.dp(MusicPlayerActivity.this, 14),
                                            UiKit.dp(MusicPlayerActivity.this, 7),
                                UiKit.dp(MusicPlayerActivity.this, 14),
                                            UiKit.dp(MusicPlayerActivity.this, 7));
                                    pill.setBackground(UiKit.roundedRect(
                                            sel ? accent : ThemeManager.surface2Color(MusicPlayerActivity.this),
                                            UiKit.dp(MusicPlayerActivity.this, 18),
                                            sel ? 0 : ThemeManager.lineColor(MusicPlayerActivity.this),
                                            sel ? 0 : 1));
                                    pill.setOnClickListener(new View.OnClickListener() {
        @Override
            public void onClick(View v) {
                                            if (chip.title.equalsIgnoreCase(activeCategoryTitle[0])) return;
                                            selectedRef.set(chip);
                                activeCategoryTitle[0] = chip.title;
                                            renderChipsRef[0].run();
                                            loadActiveCategory.run();
                    }
            });
                                    AnimKit.applyPressScale(pill);
                                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                                    lp.setMarginEnd(UiKit.dp(MusicPlayerActivity.this, 8));
                                    chipRow.addView(pill, lp);
                    }
                    }
    };

                        List<MusicInnerTubeClient.RadioChip> cachedChips = RELATED_CHIPS_CACHE.get(vid);
                        if (cachedChips != null && !cachedChips.isEmpty()) {
                            chipList.addAll(cachedChips);
                            selectedRef.set(chipList.get(0));
                            activeCategoryTitle[0] = chipList.get(0).title;
                                            renderChipsRef[0].run();
                                            loadActiveCategory.run();
            } else {
                            // Faded animated skeleton pills while category chips load (no hardcoded text)
                            int[] widths = {62, 80, 72, 86, 68};
                            for (int i = 0; i < widths.length; i++) {
                                final View skPill = new View(MusicPlayerActivity.this);
                                skPill.setBackground(UiKit.roundedRect(
                            ThemeManager.surface2Color(MusicPlayerActivity.this),
                                        UiKit.dp(MusicPlayerActivity.this, 18), 0, 0));
                                LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                                        UiKit.dp(MusicPlayerActivity.this, widths[i]),
                                        UiKit.dp(MusicPlayerActivity.this, 32));
                                slp.setMarginEnd(UiKit.dp(MusicPlayerActivity.this, 8));
                                chipRow.addView(skPill, slp);

                                ValueAnimator pulse = ValueAnimator.ofFloat(0.28f, 0.72f);
                                pulse.setDuration(750);
                                pulse.setStartDelay(i * 90L);
                                pulse.setRepeatCount(ValueAnimator.INFINITE);
                                pulse.setRepeatMode(ValueAnimator.REVERSE);
                                pulse.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
        @Override
            public void onAnimationUpdate(ValueAnimator a) {
                                        skPill.setAlpha((Float) a.getAnimatedValue());
                    }
            });
                                pulse.start();
                                chipSkeletonAnims.add(pulse);
                    }

                                            loadActiveCategory.run();

            IO.execute(new Runnable() {
        @Override
        public void run() {
                                    final List<MusicInnerTubeClient.RadioChip> liveChips =
                                            MusicInnerTubeClient.get(MusicPlayerActivity.this).fetchRelatedCategoryChips(vid);
            uiHandler.post(new Runnable() {
        @Override
        public void run() {
                                            List<MusicInnerTubeClient.RadioChip> resolved = new ArrayList<>();
                                            if (liveChips != null && !liveChips.isEmpty()) {
                                                resolved.addAll(liveChips);
            } else {
                                                resolved.add(defaultChip);
                                                resolved.add(new MusicInnerTubeClient.RadioChip("Familiar", "RDAMVM" + vid, ""));
                                                resolved.add(new MusicInnerTubeClient.RadioChip("Discover", "RDAMVM" + vid, ""));
                                                resolved.add(new MusicInnerTubeClient.RadioChip("Popular", "RDAMVM" + vid, ""));
                                                resolved.add(new MusicInnerTubeClient.RadioChip("Chill", "RDAMVM" + vid, ""));
                    }
                                            if (RELATED_CHIPS_CACHE.size() > 8) {
                                                RELATED_CHIPS_CACHE.remove(RELATED_CHIPS_CACHE.keySet().iterator().next());
                    }
                                            RELATED_CHIPS_CACHE.put(vid, resolved);
                                        if (isFinishing() || !dialog.isShowing()) return;
                                            chipList.clear();
                                            chipList.addAll(resolved);
                                            renderChipsRef[0].run();
                    }
            });
                    }
            });
                    }
                    }
            });
                    }

    private void showPlayerMenu() {
                if (currentTrack == null) return;
        UiKit.showBottomSheet(this, currentTrack.title, currentTrack.artist, new UiKit.SheetContentBuilder() {
        @Override
                    public void build(LinearLayout body, final Dialog dialog) {
                body.addView(UiKit.sheetRow(MusicPlayerActivity.this, R.drawable.ic_equalizer,
                        "Equalizer & Bass Boost",
                        MusicEqualizerManager.get(MusicPlayerActivity.this).isEnabled() ? "Active" : null,
                        null, false, new Runnable() {
        @Override
        public void run() {
                                            dialog.dismiss();
                                MusicEqualizerManager.showEqualizerSheet(
                                        MusicPlayerActivity.this, engine.getAudioSessionId());
                    }
                                    }));

                body.addView(UiKit.sheetRow(MusicPlayerActivity.this, R.drawable.ic_sun,
                        "Player Themes & Studio",
                        MusicPlayerStylePrefs.summary(MusicPlayerActivity.this),
                        null, false, new Runnable() {
        @Override
        public void run() {
                                            dialog.dismiss();
                                startActivity(new Intent(MusicPlayerActivity.this, PlayerThemeStudioActivity.class));
                                AnimKit.transitionPush(MusicPlayerActivity.this);
                    }
                                    }));

                body.addView(UiKit.sheetRow(MusicPlayerActivity.this, R.drawable.ic_timer,
                        "Sleep Timer", null, null, false, new Runnable() {
        @Override
        public void run() {
                                            dialog.dismiss();
                                showSleepTimerSheet();
                    }
                                    }));

                        if (videoMode) {
                    body.addView(UiKit.sheetRow(MusicPlayerActivity.this, R.drawable.ic_settings,
                            "Video quality",
                            null,
                            qualityBadgeTv != null ? qualityBadgeTv.getText().toString() : "HD", false, new Runnable() {
        @Override
        public void run() {
                                            dialog.dismiss();
                showVideoQualitySheet();
                    }
                                    }));
                    }

                final MusicDownloadManager dlMgr = MusicDownloadManager.get(MusicPlayerActivity.this);
                final boolean isOffline = dlMgr.isDownloaded(currentTrack.videoId);
                final MusicDownloadManager.ActiveDownload activeDl = dlMgr.getActiveDownload(currentTrack.videoId);
                String dlTitle = isOffline ? "Remove from Offline Music"
                        : (activeDl != null ? ("Downloading... " + activeDl.percent + "%") : "Download for Offline Music");
                String dlSub = activeDl != null ? activeDl.statusText : null;
                String dlBadge = isOffline ? "SAVED" : (activeDl != null ? (activeDl.percent + "%") : null);
                            body.addView(UiKit.sheetRow(MusicPlayerActivity.this,
                        isOffline ? R.drawable.ic_trash : (activeDl != null ? R.drawable.ic_close : R.drawable.ic_download),
                        dlTitle, dlSub, dlBadge, isOffline || activeDl != null, new Runnable() {
        @Override
        public void run() {
                                            dialog.dismiss();
                                if (isOffline) {
                                    dlMgr.deleteOfflineTrack(currentTrack.videoId);
                        Toast.makeText(MusicPlayerActivity.this,
                                            "Removed from Offline Music", Toast.LENGTH_SHORT).show();
                                } else if (activeDl != null) {
                    dlMgr.cancelDownload(currentTrack.videoId);
            } else {
                                    dlMgr.downloadTrack(MusicPlayerActivity.this, currentTrack, null);
                    }
                    }
                                    }));

                body.addView(UiKit.sheetRow(MusicPlayerActivity.this, R.drawable.ic_radio,
                        "Start Radio", null, null, false, new Runnable() {
        @Override
        public void run() {
                                            dialog.dismiss();
                                startRadioForTrack(currentTrack);
                    }
                                    }));

                body.addView(UiKit.sheetRow(MusicPlayerActivity.this, R.drawable.ic_plus,
                        "Add to Music Playlist", null, null, false, new Runnable() {
        @Override
        public void run() {
                                            dialog.dismiss();
                                MusicUiBuilder.showTrackMenu(MusicPlayerActivity.this, currentTrack, null);
                    }
                                    }));

                String cleanArtLabel = MusicModels.cleanArtistName(currentTrack.artist);
                if (!cleanArtLabel.isEmpty()) {
                    body.addView(UiKit.sheetRow(MusicPlayerActivity.this, R.drawable.ic_subs,
                            "Go to Artist", cleanArtLabel, null, false, new Runnable() {
        @Override
        public void run() {
                                            dialog.dismiss();
                openTrackArtistOrPicker(currentTrack);
                    }
                                    }));
                    }

                body.addView(UiKit.sheetRow(MusicPlayerActivity.this, R.drawable.ic_share,
                        "Share", null, null, false, new Runnable() {
        @Override
        public void run() {
                                            dialog.dismiss();
                                Intent send = new Intent(Intent.ACTION_SEND);
                                send.setType("text/plain");
                                send.putExtra(Intent.EXTRA_SUBJECT, currentTrack.title);
                                send.putExtra(Intent.EXTRA_TEXT, currentTrack.title + " - " + currentTrack.watchUrl());
                                startActivity(Intent.createChooser(send, "Share song"));
                    }
                                    }));
                    }
            });
                    }

    private void prefetchUpcomingArtwork() {
        if (engine == null) return;
        List<KaiTubeModels.VideoItem> q = engine.getQueue();
        if (q != null && !q.isEmpty()) {
            int limit = Math.min(3, q.size());
            for (int i = 0; i < limit; i++) {
                KaiTubeModels.VideoItem item = q.get(i);
                if (item != null && item.thumbnailUrl != null && !item.thumbnailUrl.isEmpty()) {
                    ImageLoader.prefetchHeroArt(item.thumbnailUrl);
                    }
                    }
                    }
        KaiTubeModels.VideoItem prev = engine.peekPreviousTrack();
        if (prev != null && prev.thumbnailUrl != null && !prev.thumbnailUrl.isEmpty()) {
            ImageLoader.prefetchHeroArt(prev.thumbnailUrl);
                    }
                    }

    private void startRadioForTrack(final MusicModels.Track seed) {
        if (seed == null || seed.videoId == null || seed.videoId.isEmpty() || engine == null) return;
        Toast.makeText(this, "Starting radio...", Toast.LENGTH_SHORT).show();
        final String vid = seed.videoId;
            IO.execute(new Runnable() {
        @Override
        public void run() {
                List<MusicModels.Track> radioTracks = new ArrayList<>();
                try {
                    java.util.Set<String> seen = new java.util.HashSet<>();
                    seen.add(vid);
                    List<MusicModels.Track> fetched = MusicInnerTubeClient.get(MusicPlayerActivity.this)
                            .fetchDeepRadioUpNext(vid, seen, 50);
                    if (fetched != null) radioTracks.addAll(fetched);
                                } catch (Throwable ignored) {
                    }
                if (radioTracks.isEmpty()) {
                try {
                        List<MusicModels.Track> fb = MusicBrainEngine.get(MusicPlayerActivity.this)
                                .buildPersonalizedQuickPicks(true);
                        if (fb != null) {
                            for (MusicModels.Track t : fb) {
                                if (t != null && t.videoId != null && !t.videoId.equals(vid)) {
                                    radioTracks.add(t);
                    }
                    }
                    }
                                } catch (Throwable ignored) {
                    }
                    }
                final List<KaiTubeModels.VideoItem> queueItems = new ArrayList<>();
                for (MusicModels.Track t : radioTracks) {
                    if (t == null || t.videoId == null || t.videoId.isEmpty() || vid.equals(t.videoId)) continue;
                    queueItems.add(t.toVideoItem());
                    }
            uiHandler.post(new Runnable() {
        @Override
        public void run() {
                        if (isFinishing() || engine == null) return;
                        if (queueItems.isEmpty()) {
                        Toast.makeText(MusicPlayerActivity.this,
                                    "Couldn't start radio right now", Toast.LENGTH_SHORT).show();
            return;
                    }
                        engine.replaceUpcomingRadioQueue(queueItems, vid);
            updateCardStackPeekThumbs();
            prefetchUpcomingArtwork();
                        Toast.makeText(MusicPlayerActivity.this,
                                "Radio started (" + queueItems.size() + " songs queued)", Toast.LENGTH_SHORT).show();
                    }
            });
                    }
            });
                    }

    private void showSleepTimerSheet() {
        final int[] mins = {15, 30, 45, 60, 0};
        final String[] labels = {"15 minutes", "30 minutes", "45 minutes", "60 minutes", "Turn off timer"};
        UiKit.showBottomSheet(this, "Sleep Timer", null, new UiKit.SheetContentBuilder() {
        @Override
                    public void build(LinearLayout body, final Dialog dialog) {
                for (int i = 0; i < mins.length; i++) {
                    final int m = mins[i];
                body.addView(UiKit.sheetRow(MusicPlayerActivity.this, R.drawable.ic_timer,
                            labels[i], null, null, false, new Runnable() {
        @Override
        public void run() {
                                            dialog.dismiss();
                                    engine.setSleepTimerMinutes(m);
                        Toast.makeText(MusicPlayerActivity.this,
                                            m > 0 ? ("Sleep timer set for " + m + " min") : "Sleep timer off",
                        Toast.LENGTH_SHORT).show();
                    }
                                    }));
                    }
                    }
            });
                    }

    // ==================== 10-THEME APP-ADAPTIVE PLAYER ENGINE (PHASE B) ====================

    private boolean isCustomWallpaperActive() {
        return MusicPlayerStylePrefs.getBgMode(this) == MusicPlayerStylePrefs.BG_CUSTOM_WALLPAPER
                && MusicPlayerStylePrefs.hasCustomWallpaper(this);
                    }

    private int getEffectivePlayerTheme() {
        if (MusicPlayerStylePrefs.isAutoMoodThemeEnabled(this) && activeMoodThemeOverride >= 0) {
            return activeMoodThemeOverride;
                    }
        return MusicPlayerStylePrefs.getTheme(this);
                    }

    private boolean isPlayerDarkCanvas() {
        if (videoBgZoomActive && videoMode && !videoFullscreen) return true;
        if (isCustomWallpaperActive()) return true;
        if (getEffectivePlayerTheme() == MusicPlayerStylePrefs.THEME_RETRO) return true;
        return !ThemeManager.isLight(this);
                    }

    private int playerAccent() {
        if (MusicPlayerStylePrefs.isDynamicSongAccentEnabled(this) && currentSongAccent != 0) {
            return currentSongAccent;
                    }
        return ThemeManager.accent(this);
                    }

    private int themeInkPrimary() {
        return isPlayerDarkCanvas() ? Color.WHITE : ThemeManager.textPrimary(this);
                    }

    private int themeInkMuted() {
        return isPlayerDarkCanvas() ? 0xB8FFFFFF : ThemeManager.textMuted(this);
                    }

    private int themeSurface() {
        return isPlayerDarkCanvas() ? 0x26FFFFFF : ThemeManager.surfaceColor(this);
                    }

    private int themeBorder() {
        return isPlayerDarkCanvas() ? 0x26FFFFFF : ThemeManager.lineColor(this);
                    }

    private void syncPlayerSystemBars() {
        if (videoFullscreen) return;
        ThemeManager.styleWindowWithStatusBar(this, !isPlayerDarkCanvas());
        getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
    }

    private GradientDrawable buildGlassPanel(int cornerDp, boolean strong) {
        boolean dark = isPlayerDarkCanvas();
        int topC = dark ? (strong ? 0x3DFFFFFF : 0x2CFFFFFF) : (strong ? 0xEEFFFFFF : 0xD6FFFFFF);
        int botC = dark ? (strong ? 0x1AFFFFFF : 0x12FFFFFF) : (strong ? 0xC8F6F7FB : 0xB0F2F4F9);
        int strokeC = dark ? (strong ? 0x6EFFFFFF : 0x52FFFFFF) : (strong ? 0x26000000 : 0x1C000000);
        GradientDrawable gd = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{topC, botC});
        gd.setCornerRadius(UiKit.dp(this, cornerDp));
        gd.setStroke(Math.max(1, UiKit.dp(this, 1)), strokeC);
        return gd;
                    }

    private void applyPlayerStylePrefs() {
        if (root == null || artCardWrap == null || seekBar == null || bottomTabs == null) return;
        int theme = getEffectivePlayerTheme();
        int accent = playerAccent();
        int accentInk = MusicHubController.contrastInkFor(accent);
        int inkPrimary = themeInkPrimary();
        int inkMuted = themeInkMuted();
        int surface = themeSurface();
        int border = themeBorder();

        // 1. Sync Top Bar, Titles, Icons & Play Button strictly to App Theme colors
        if (minBtn != null) minBtn.setColorFilter(inkPrimary, PorterDuff.Mode.SRC_IN);
        if (menuBtn != null) menuBtn.setColorFilter(inkPrimary, PorterDuff.Mode.SRC_IN);
        if (prevBtn != null) prevBtn.setColorFilter(inkPrimary, PorterDuff.Mode.SRC_IN);
        if (nextBtn != null) nextBtn.setColorFilter(inkPrimary, PorterDuff.Mode.SRC_IN);
        if (titleTv != null) titleTv.setTextColor(inkPrimary);
        if (artistTv != null) artistTv.setTextColor(inkMuted);
        if (elapsedTv != null) elapsedTv.setTextColor(inkMuted);
        if (durationTv != null) durationTv.setTextColor(inkMuted);
        if (svPill != null) {
            svPill.setBackground(UiKit.roundedRect(surface, UiKit.dp(this, 18), 1, border));
                    }
        if (songToggleBtn != null && videoToggleBtn != null) {
        songToggleBtn.setTextColor(!videoMode ? accentInk : inkMuted);
        videoToggleBtn.setTextColor(videoMode ? accentInk : inkMuted);
            songToggleBtn.setBackground(!videoMode ? UiKit.roundedRect(accent, UiKit.dp(this, 14), 0, 0) : null);
            videoToggleBtn.setBackground(videoMode ? UiKit.roundedRect(accent, UiKit.dp(this, 14), 0, 0) : null);
                    }

        // Play button: honors custom Play/Pause Button Style Studio or Theme Default
                if (playWrap != null) {
            int pbStyle = MusicPlayerStylePrefs.getPlayBtnStyle(this);
            boolean isLight = ThemeManager.isLight(this);
            int pW;
            int pH;
            if (pbStyle == MusicPlayerStylePrefs.PLAY_BTN_CAPSULE) {
                pW = UiKit.dp(this, 88);
                pH = UiKit.dp(this, 58);
            } else if (pbStyle == MusicPlayerStylePrefs.PLAY_BTN_HALO) {
                pW = UiKit.dp(this, 72);
                pH = UiKit.dp(this, 72);
            } else if (pbStyle == MusicPlayerStylePrefs.PLAY_BTN_SQUIRCLE
                    || pbStyle == MusicPlayerStylePrefs.PLAY_BTN_GLASS) {
                pW = UiKit.dp(this, 68);
                pH = UiKit.dp(this, 68);
            } else if (pbStyle == MusicPlayerStylePrefs.PLAY_BTN_CIRCLE) {
                pW = UiKit.dp(this, 66);
                pH = UiKit.dp(this, 66);
            } else {
                int defSz = UiKit.dp(this, theme == MusicPlayerStylePrefs.THEME_ARC ? 74
                        : (theme == MusicPlayerStylePrefs.THEME_CINE || theme == MusicPlayerStylePrefs.THEME_GLASS ? 72 : 66));
                pW = defSz;
                pH = defSz;
                    }
            LinearLayout.LayoutParams plp = (LinearLayout.LayoutParams) playWrap.getLayoutParams();
            if (plp != null) {
                plp.width = pW;
                plp.height = pH;
                playWrap.setLayoutParams(plp);
                    }

            if (pbStyle == MusicPlayerStylePrefs.PLAY_BTN_THEME_DEFAULT) {
                boolean squircle = (theme == MusicPlayerStylePrefs.THEME_CARDS || theme == MusicPlayerStylePrefs.THEME_BENTO);
                if (theme == MusicPlayerStylePrefs.THEME_RETRO) {
                    GradientDrawable retroPlay = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                            new int[]{0xFFFF007F, 0xFFA855F7, 0xFF00F0FF});
                    retroPlay.setShape(GradientDrawable.OVAL);
                    retroPlay.setStroke(UiKit.dp(this, 2), 0xCCFFFFFF);
                    playWrap.setBackground(retroPlay);
                    if (playPauseIcon != null) playPauseIcon.setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);
                    if (loadingSpinner != null) loadingSpinner.setIndeterminateTintList(ColorStateList.valueOf(Color.WHITE));
            } else {
                    playWrap.setBackground(squircle
                            ? UiKit.roundedRect(accent, UiKit.dp(this, 22), 0, 0)
                            : UiKit.circle(accent));
                    if (playPauseIcon != null) playPauseIcon.setColorFilter(accentInk, PorterDuff.Mode.SRC_IN);
                    if (loadingSpinner != null) loadingSpinner.setIndeterminateTintList(ColorStateList.valueOf(accentInk));
                    }
            } else {
                playWrap.setBackground(MusicPlayerStylePrefs.buildPlayButtonDrawable(this, pbStyle, accent, isLight));
                int icCol = MusicPlayerStylePrefs.resolvePlayButtonIconColor(pbStyle, accent, accentInk, isLight);
                if (playPauseIcon != null) playPauseIcon.setColorFilter(icCol, PorterDuff.Mode.SRC_IN);
                if (loadingSpinner != null) loadingSpinner.setIndeterminateTintList(ColorStateList.valueOf(icCol));
                    }
                    }

        // Reset optional theme layers before enabling the active theme's layers
        if (spectrumWaveView != null) spectrumWaveView.setVisibility(View.GONE);
        if (studioLightingView != null) studioLightingView.setVisibility(View.GONE);
        if (cineHeroFadeView != null) cineHeroFadeView.setVisibility(View.GONE);
        if (cineLyricsBox != null) cineLyricsBox.setVisibility(View.GONE);
        if (arcDialSeekView != null) arcDialSeekView.setVisibility(View.GONE);
        if (vinylSpindleView != null) vinylSpindleView.setVisibility(View.GONE);
        if (cardStackLeft != null) cardStackLeft.setVisibility(View.GONE);
        if (cardStackRight != null) cardStackRight.setVisibility(View.GONE);
        if (sleeveVinylView != null) sleeveVinylView.setVisibility(View.GONE);
        if (retroRgbFrameView != null) retroRgbFrameView.setVisibility(View.GONE);
        if (stageLyricsBox != null) stageLyricsBox.setVisibility(View.GONE);
        if (stageMiniThumb != null) stageMiniThumb.setVisibility(View.GONE);
        if (bentoNowPlayingBadge != null) bentoNowPlayingBadge.setVisibility(View.GONE);
        if (sheetBackdropView != null) sheetBackdropView.setVisibility(View.GONE);
        if (artCardWrap != null && !videoMode) artCardWrap.setVisibility(View.VISIBLE);
        if (infoRow != null) {
            infoRow.setBackground(null);
            infoRow.setPadding(0, 0, 0, 0);
                    }
        if (controls != null) {
            controls.setBackground(null);
            controls.setPadding(0, 0, 0, 0);
                    }
        if (titleTv != null) {
            titleTv.setTypeface(UiKit.fontBold(this));
                    }
        if (titleTv != null) {
            titleTv.setAllCaps(false);
            titleTv.setTextSize(20.5f);
            titleTv.setGravity(Gravity.START);
                    }
        if (artistTv != null) artistTv.setGravity(Gravity.START);
        if (quickDlWrap != null) quickDlWrap.setBackground(null);
        if (likeBtn != null) likeBtn.setBackground(null);

                                                applyPlayerLayoutStyle();
        applySeekBarStyle();
                                    applyWallpaperStyle();
        applyDockStyle();
        syncPlayerSystemBars();
                syncTransportBadges();
        updateQuickDownloadBadge();
        if (seekBar != null) {
            seekBar.setProgressTintList(ColorStateList.valueOf(accent));
            seekBar.setProgressBackgroundTintList(ColorStateList.valueOf(isPlayerDarkCanvas() ? 0x45FFFFFF : 0x26000000));
                    }
        if (currentTrack != null) {
            updateLikeIcon(KaiTubeDb.get(this).isMusicLiked(currentTrack.videoId), false);
                    }
                    }

    private void applyPlayerLayoutStyle() {
        int theme = getEffectivePlayerTheme();
        int accent = playerAccent();
        int surface = themeSurface();
        int border = themeBorder();
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int screenH = getResources().getDisplayMetrics().heightPixels;
        boolean wpActive = isCustomWallpaperActive();

        // Exact SC-4 balanced artwork size (~81% screen width, never too small or too huge)
        int idealArt = Math.max(UiKit.dp(this, 260),
                Math.min(screenW - UiKit.dp(this, 68), Math.round(screenH * 0.39f)));

        int dimW = idealArt;
        int dimH = idealArt;
        final int cornerRad;
        final boolean isOval;

        if (theme == MusicPlayerStylePrefs.THEME_CLASSIC) {
            // 0 · Classic Default (Original KaiTube Player UI)
            dimW = idealArt;
            dimH = idealArt;
            cornerRad = UiKit.dp(this, 18);
            isOval = false;
        } else if (theme == MusicPlayerStylePrefs.THEME_BLOB) {
            // 1 · Blob Neumorph: organic framed oval artwork + centered uppercase title
            dimW = Math.round(idealArt * 0.96f);
            dimH = Math.round(dimW * 0.96f);
            cornerRad = dimW / 2;
            isOval = true;
        if (titleTv != null) {
                titleTv.setAllCaps(true);
                titleTv.setTextSize(21f);
                titleTv.setGravity(Gravity.CENTER_HORIZONTAL);
                    }
            if (artistTv != null) artistTv.setGravity(Gravity.CENTER_HORIZONTAL);
        } else if (theme == MusicPlayerStylePrefs.THEME_CINE) {
            // 2 · Cinematic Wave: balanced wide hero artwork with bottom fade + live 2-line lyrics
            dimW = Math.min(screenW - UiKit.dp(this, 44), idealArt + UiKit.dp(this, 24));
            dimH = Math.round(idealArt * 0.92f);
            cornerRad = UiKit.dp(this, 24);
            isOval = false;
            if (cineHeroFadeView != null && !wpActive) {
                int bg = ThemeManager.bgColor(this);
                cineHeroFadeView.setBackground(new GradientDrawable(
                        GradientDrawable.Orientation.TOP_BOTTOM, new int[]{Color.TRANSPARENT, bg}));
                cineHeroFadeView.setVisibility(View.VISIBLE);
                    }
        if (titleTv != null) {
                titleTv.setTextSize(24f);
                titleTv.setGravity(Gravity.CENTER_HORIZONTAL);
                    }
            if (artistTv != null) artistTv.setGravity(Gravity.CENTER_HORIZONTAL);
            if (cineLyricsBox != null && !videoFullscreen) {
                cineLyricsBox.setVisibility(View.VISIBLE);
                if (cineLine1Tv != null) {
                    cineLine1Tv.setTextColor(themeInkPrimary());
                    cineLine1Tv.setTypeface(MusicPlayerStylePrefs.getActiveLyricsTypeface(this, true));
                    }
                if (cineLine2Tv != null) {
                    cineLine2Tv.setTextColor(themeInkMuted());
                    cineLine2Tv.setTypeface(MusicPlayerStylePrefs.getActiveLyricsTypeface(this, false));
                    }
                updateInlineLyricsLine(engine != null ? engine.getPositionMs() : 0L);
                    }
        } else if (theme == MusicPlayerStylePrefs.THEME_SPEC) {
            // 3 · Spectrum Bars: balanced rounded art + real audio-reactive bottom spectrum waves
            dimW = idealArt;
            dimH = idealArt;
            cornerRad = UiKit.dp(this, 28);
            isOval = false;
            if (spectrumWaveView != null && !videoFullscreen) {
                spectrumWaveView.setStudioColorMode(false);
                spectrumWaveView.setAccentColor(accent);
                spectrumWaveView.setPlaying(engine != null && engine.isPlaying());
                spectrumWaveView.setVisibility(View.VISIBLE);
                    }
        } else if (theme == MusicPlayerStylePrefs.THEME_GLASS) {
            // 4 · Gradient Glass: True multi-layer frosted glassmorphism with blurred refraction backdrop
            dimW = Math.round(idealArt * 0.94f);
            dimH = dimW;
            cornerRad = UiKit.dp(this, 28);
            isOval = false;
        if (svPill != null) {
                svPill.setBackground(buildGlassPanel(20, true));
                    }
        if (infoRow != null) {
                infoRow.setBackground(buildGlassPanel(22, false));
                infoRow.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 10), UiKit.dp(this, 10), UiKit.dp(this, 10));
                    }
        if (controls != null) {
                controls.setBackground(buildGlassPanel(28, false));
                controls.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 10), UiKit.dp(this, 10), UiKit.dp(this, 10));
                    }
            if (playWrap != null && MusicPlayerStylePrefs.getPlayBtnStyle(this) == MusicPlayerStylePrefs.PLAY_BTN_THEME_DEFAULT) {
                GradientDrawable gp = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                        new int[]{Color.argb(235, Color.red(accent), Color.green(accent), Color.blue(accent)),
                                Color.argb(170, Color.red(accent), Color.green(accent), Color.blue(accent))});
                gp.setShape(GradientDrawable.OVAL);
                gp.setStroke(UiKit.dp(this, 2), ThemeManager.isLight(this) ? 0x66000000 : 0x88FFFFFF);
                playWrap.setBackground(gp);
                    }
        } else if (theme == MusicPlayerStylePrefs.THEME_ARC) {
            // 5 · Arc Dial: circular art + semicircular interactive Arc Progress Dial
            dimW = Math.round(idealArt * 0.80f);
            dimH = dimW;
            cornerRad = dimW / 2;
            isOval = true;
        if (titleTv != null) {
                titleTv.setTextSize(22.5f);
                titleTv.setGravity(Gravity.CENTER_HORIZONTAL);
                    }
            if (artistTv != null) artistTv.setGravity(Gravity.CENTER_HORIZONTAL);
            // ArcDialSeekView visibility is strictly controlled in applySeekBarStyle() to prevent double seekbars
        } else if (theme == MusicPlayerStylePrefs.THEME_CARDS) {
            // 6 · Card Stack: balanced 3-card depth carousel + centered title + squircle play
            dimW = Math.round(idealArt * 0.92f);
            dimH = dimW;
            cornerRad = UiKit.dp(this, 26);
            isOval = false;
            if (!videoMode && !wpActive) {
                if (cardStackLeft != null) cardStackLeft.setVisibility(View.VISIBLE);
                if (cardStackRight != null) cardStackRight.setVisibility(View.VISIBLE);
            updateCardStackPeekThumbs();
                    }
        if (titleTv != null) {
                titleTv.setTextSize(22.5f);
                titleTv.setGravity(Gravity.CENTER_HORIZONTAL);
                    }
            if (artistTv != null) artistTv.setGravity(Gravity.CENTER_HORIZONTAL);
        } else if (theme == MusicPlayerStylePrefs.THEME_SHEET) {
            // 7 · Sheet + Wave: balanced floating artwork over curved bottom surface sheet
            dimW = Math.round(idealArt * 0.88f);
            dimH = dimW;
            cornerRad = UiKit.dp(this, 24);
            isOval = false;
            if (sheetBackdropView != null && !videoFullscreen && !wpActive) {
                GradientDrawable shBg = new GradientDrawable();
                shBg.setColor(isPlayerDarkCanvas() ? 0xE614161D : ThemeManager.surfaceColor(this));
                float r = UiKit.dp(this, 34);
                shBg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
                sheetBackdropView.setBackground(shBg);
                sheetBackdropView.setVisibility(View.VISIBLE);
                    }
        if (titleTv != null) {
                titleTv.setTextSize(22f);
                titleTv.setGravity(Gravity.CENTER_HORIZONTAL);
                    }
            if (artistTv != null) artistTv.setGravity(Gravity.CENTER_HORIZONTAL);
        } else if (theme == MusicPlayerStylePrefs.THEME_STAGE) {
            // 8 · Lyric Stage: Giant 3-line live synced lyrics center + mini thumb + frosted control capsule
            dimW = idealArt;
            dimH = idealArt;
            cornerRad = UiKit.dp(this, 18);
            isOval = false;
            if (!videoMode) {
            artCardWrap.setVisibility(View.GONE);
                if (stageLyricsBox != null) {
                    stageLyricsBox.setVisibility(View.VISIBLE);
                    android.graphics.Typeface lyrBold = MusicPlayerStylePrefs.getActiveLyricsTypeface(this, true);
                    android.graphics.Typeface lyrReg = MusicPlayerStylePrefs.getActiveLyricsTypeface(this, false);
                    if (stagePrevTv != null) {
                        stagePrevTv.setTextColor(themeInkMuted());
                        stagePrevTv.setTypeface(lyrReg);
                    }
                    if (stageCurrTv != null) {
                        stageCurrTv.setTextColor(accent);
                        stageCurrTv.setTypeface(lyrBold);
                    }
                    if (stageNextTv != null) {
                        stageNextTv.setTextColor(themeInkMuted());
                        stageNextTv.setTypeface(lyrReg);
                    }
                updateInlineLyricsLine(engine != null ? engine.getPositionMs() : 0L);
                    }
                if (stageMiniThumb != null && !wpActive) stageMiniThumb.setVisibility(View.VISIBLE);
                    }
        if (controls != null) {
                controls.setBackground(UiKit.roundedRect(surface, UiKit.dp(this, 28), 1, border));
                controls.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 10), UiKit.dp(this, 10), UiKit.dp(this, 10));
                    }
        } else if (theme == MusicPlayerStylePrefs.THEME_SLEEVE) {
            // 9 · Vinyl Disc: Centered spinning grooved vinyl record with circular album art INSIDE
            dimW = idealArt;
            dimH = idealArt;
            cornerRad = idealArt / 2;
            isOval = true;
            artCardWrap.setVisibility(View.GONE);
            if (!videoMode && !wpActive && sleeveVinylView != null) {
                FrameLayout.LayoutParams svLp = (FrameLayout.LayoutParams) sleeveVinylView.getLayoutParams();
                if (svLp != null && (svLp.width != idealArt || svLp.height != idealArt || svLp.leftMargin != 0)) {
                    svLp.width = idealArt;
                    svLp.height = idealArt;
                    svLp.leftMargin = 0;
        svLp.gravity = Gravity.CENTER;
                    sleeveVinylView.setLayoutParams(svLp);
                    }
                sleeveVinylView.setAccentColor(accent);
                if (lastLoadedArtBmp != null) sleeveVinylView.setArtBitmap(lastLoadedArtBmp);
                sleeveVinylView.setVisibility(View.VISIBLE);
                    }
        if (titleTv != null) {
                titleTv.setTypeface(android.graphics.Typeface.create(
                        android.graphics.Typeface.SERIF, android.graphics.Typeface.BOLD_ITALIC));
                titleTv.setTextSize(23.5f);
                    }
        } else if (theme == MusicPlayerStylePrefs.THEME_BENTO) {
            // 10 · Bento Grid: balanced modular rounded cards + "NOW PLAYING" badge + squircle play
            dimW = idealArt;
            dimH = Math.round(idealArt * 0.94f);
            cornerRad = UiKit.dp(this, 24);
            isOval = false;
            if (bentoNowPlayingBadge != null) {
        bentoNowPlayingBadge.setVisibility(View.GONE);
                    }
        if (infoRow != null) {
                infoRow.setBackground(UiKit.roundedRect(surface, UiKit.dp(this, 22), 1, border));
                infoRow.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 10), UiKit.dp(this, 10), UiKit.dp(this, 10));
                    }
        if (controls != null) {
                controls.setBackground(UiKit.roundedRect(surface, UiKit.dp(this, 22), 1, border));
                controls.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 10), UiKit.dp(this, 8), UiKit.dp(this, 10));
                    }
        } else if (theme == MusicPlayerStylePrefs.THEME_RETRO) {
            // 11 · Studio Lighting: Full-screen music-reactive studio spotlights + rainbow bottom spectrum + glowing ECG
            dimW = Math.round(idealArt * 0.94f);
            dimH = dimW;
            cornerRad = UiKit.dp(this, 22);
            isOval = false;
            if (studioLightingView != null && !videoFullscreen && !wpActive && !videoBgZoomActive) {
                studioLightingView.setVisibility(View.VISIBLE);
                    }
            if (spectrumWaveView != null && !videoFullscreen) {
                spectrumWaveView.setStudioColorMode(true);
                spectrumWaveView.setPlaying(engine != null && engine.isPlaying());
                spectrumWaveView.setVisibility(View.VISIBLE);
                    }
            if (!videoMode && !wpActive && retroRgbFrameView != null) {
                int pad = UiKit.dp(this, 16);
                FrameLayout.LayoutParams rlp = (FrameLayout.LayoutParams) retroRgbFrameView.getLayoutParams();
                if (rlp != null && (rlp.width != dimW + pad || rlp.height != dimH + pad)) {
                    rlp.width = dimW + pad;
                    rlp.height = dimH + pad;
                    retroRgbFrameView.setLayoutParams(rlp);
                    }
                retroRgbFrameView.setPlaying(engine != null && engine.isPlaying());
                retroRgbFrameView.setVisibility(View.VISIBLE);
                    }
        if (titleTv != null) {
                titleTv.setTextSize(22f);
                titleTv.setGravity(Gravity.CENTER_HORIZONTAL);
                    }
            if (artistTv != null) artistTv.setGravity(Gravity.CENTER_HORIZONTAL);
            } else {
            cornerRad = UiKit.dp(this, 18);
            isOval = false;
                    }

        // Smart Wallpaper: hide song thumbnail & artwork clutter when Custom Wallpaper is active
        if (wpActive && !videoMode) {
            artCardWrap.setVisibility(View.GONE);
        if (sleeveVinylView != null) sleeveVinylView.setVisibility(View.GONE);
        if (cardStackLeft != null) cardStackLeft.setVisibility(View.GONE);
        if (cardStackRight != null) cardStackRight.setVisibility(View.GONE);
        if (bentoNowPlayingBadge != null) bentoNowPlayingBadge.setVisibility(View.GONE);
        if (sheetBackdropView != null) sheetBackdropView.setVisibility(View.GONE);
        if (retroRgbFrameView != null) retroRgbFrameView.setVisibility(View.GONE);
                    }

        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) artCardWrap.getLayoutParams();
        if (lp != null) {
            if (lp.width != dimW || lp.height != dimH || lp.leftMargin != 0) {
                lp.width = dimW;
                lp.height = dimH;
                lp.leftMargin = 0;
                artCardWrap.setLayoutParams(lp);
                    }
                    }
        artCardWrap.setOutlineProvider(new ViewOutlineProvider() {
        @Override
            public void getOutline(View view, Outline outline) {
                if (isOval) {
                    outline.setOval(0, 0, view.getWidth(), view.getHeight());
            } else {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), cornerRad);
                    }
                    }
            });
        artCardWrap.invalidateOutline();

        if (theme == MusicPlayerStylePrefs.THEME_SLEEVE && !videoMode && !wpActive && sleeveVinylView != null) {
            if (vinylSpinAnim == null) {
                vinylSpinAnim = ObjectAnimator.ofFloat(sleeveVinylView, "rotation", 0f, 360f);
                vinylSpinAnim.setDuration(14000);
                vinylSpinAnim.setRepeatCount(ValueAnimator.INFINITE);
                vinylSpinAnim.setInterpolator(new LinearInterpolator());
                    }
            boolean playing = engine != null && engine.isPlaying();
            if (playing) {
                sleeveVinylView.animate().cancel();
                if (!vinylSpinAnim.isStarted()) {
                    float curRot = sleeveVinylView.getRotation() % 360f;
                    vinylSpinAnim.setFloatValues(curRot, curRot + 360f);
                    vinylSpinAnim.start();
                } else if (vinylSpinAnim.isPaused()) {
                    vinylSpinAnim.resume();
                    }
            } else {
                if (vinylSpinAnim.isRunning() && !vinylSpinAnim.isPaused()) {
                    vinylSpinAnim.pause();
                    sleeveVinylView.animate()
                            .rotationBy(18f)
                            .setDuration(450)
                            .setInterpolator(new DecelerateInterpolator())
                            .start();
                    }
                    }
        } else if (vinylSpinAnim != null) {
            if (vinylSpinAnim.isRunning()) vinylSpinAnim.pause();
            if (sleeveVinylView != null) sleeveVinylView.setRotation(0f);
                    }
                    }

    /** Starts, resumes or pauses the spinning vinyl disc to match playback. */
    private void updateVinylSpinState(boolean playing) {
        if (sleeveVinylView == null) return;
            if (vinylSpinAnim == null) {
                vinylSpinAnim = ObjectAnimator.ofFloat(sleeveVinylView, "rotation", 0f, 360f);
                vinylSpinAnim.setDuration(14000);
                vinylSpinAnim.setRepeatCount(ValueAnimator.INFINITE);
                vinylSpinAnim.setInterpolator(new LinearInterpolator());
                    }
            if (playing) {
            if (!vinylSpinAnim.isStarted()) vinylSpinAnim.start();
            else if (vinylSpinAnim.isPaused()) vinylSpinAnim.resume();
        } else if (vinylSpinAnim.isRunning()) {
                    vinylSpinAnim.pause();
                    }
                    }

    private void updateCardStackPeekThumbs() {
        if (cardStackLeft == null || cardStackRight == null) return;
        if (getEffectivePlayerTheme() != MusicPlayerStylePrefs.THEME_CARDS) return;
        int surface = themeSurface();
        cardStackLeft.setBackgroundColor(surface);
        cardStackRight.setBackgroundColor(surface);
        List<KaiTubeModels.VideoItem> q = engine != null ? engine.getQueue() : null;
        if (q != null && !q.isEmpty()) {
            String nextThumb = q.get(0).thumbnailUrl;
            if (nextThumb != null && !nextThumb.isEmpty()) ImageLoader.load(cardStackRight, nextThumb);
            if (q.size() > 1 && q.get(1).thumbnailUrl != null && !q.get(1).thumbnailUrl.isEmpty()) {
                ImageLoader.load(cardStackLeft, q.get(1).thumbnailUrl);
            } else if (currentTrack != null && currentTrack.highResThumb() != null) {
                ImageLoader.load(cardStackLeft, currentTrack.highResThumb());
                    }
            } else if (currentTrack != null && currentTrack.highResThumb() != null) {
                ImageLoader.load(cardStackLeft, currentTrack.highResThumb());
            ImageLoader.load(cardStackRight, currentTrack.highResThumb());
                    }
                    }

    private int resolveEffectiveSeekBarStyle() {
        int theme = getEffectivePlayerTheme();
        int st = MusicPlayerStylePrefs.getSeekBarStyle(this);
        if (st != MusicPlayerStylePrefs.SEEKBAR_THEME_DEFAULT) {
            return st;
                    }
        if (theme == MusicPlayerStylePrefs.THEME_CINE || theme == MusicPlayerStylePrefs.THEME_SHEET) {
            return MusicPlayerStylePrefs.SEEKBAR_GENTLE_WAVE;
        } else if (theme == MusicPlayerStylePrefs.THEME_GLASS) {
            return MusicPlayerStylePrefs.SEEKBAR_NEON_GLOW;
        } else if (theme == MusicPlayerStylePrefs.THEME_BENTO) {
            return MusicPlayerStylePrefs.SEEKBAR_CAPSULE_EQ;
        } else if (theme == MusicPlayerStylePrefs.THEME_RETRO) {
            return MusicPlayerStylePrefs.SEEKBAR_RETRO_RGB;
                    }
        // Spectrum Bars keeps its iconic EQ waves at phone bottom + clean minimal SeekBar
        return MusicPlayerStylePrefs.SEEKBAR_MINIMAL;
                    }

    private void applySeekBarStyle() {
            if (videoFullscreen) {
            seekBar.setVisibility(View.GONE);
            if (customSeekBar != null) customSeekBar.setVisibility(View.GONE);
        if (arcDialSeekView != null) arcDialSeekView.setVisibility(View.GONE);
            return;
                    }
        int theme = getEffectivePlayerTheme();
        int st = MusicPlayerStylePrefs.getSeekBarStyle(this);
        int accent = playerAccent();
        int trackBg = isPlayerDarkCanvas() ? 0x38FFFFFF : 0x26000000;

        // Strict mutual exclusivity: Arc Dial OR horizontal CustomPlayerSeekBar, NEVER both!
        if (theme == MusicPlayerStylePrefs.THEME_ARC && st == MusicPlayerStylePrefs.SEEKBAR_THEME_DEFAULT
                && arcDialSeekView != null) {
            seekBar.setVisibility(View.GONE);
            if (customSeekBar != null) customSeekBar.setVisibility(View.GONE);
            arcDialSeekView.setColors(accent, trackBg);
            arcDialSeekView.setVisibility(View.VISIBLE);
            return;
                    }
        if (arcDialSeekView != null) {
        arcDialSeekView.setVisibility(View.GONE);
                    }

        int effStyle = resolveEffectiveSeekBarStyle();
            seekBar.setVisibility(View.GONE);
            if (customSeekBar != null) {
            int targetH = UiKit.dp(this, CustomPlayerSeekBar.isTallStyle(effStyle) ? 54 : 34);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) customSeekBar.getLayoutParams();
            if (lp != null && lp.height != targetH) {
                lp.height = targetH;
                customSeekBar.setLayoutParams(lp);
                    }
            customSeekBar.setStyle(effStyle);
            customSeekBar.setColors(accent, trackBg);
            customSeekBar.setPlaying(engine != null && engine.isPlaying());
        customSeekBar.setVisibility(View.VISIBLE);
                    }
                    }

    private void setVideoBgZoomActive(boolean active) {
        if (active && (!videoMode || videoFullscreen)) return;
        if (this.videoBgZoomActive == active) return;
        this.videoBgZoomActive = active;

        if (active) {
            if (videoCardWrap != null) videoCardWrap.setVisibility(View.GONE);
            if (artCardWrap != null) artCardWrap.setVisibility(View.GONE);
        if (cardStackLeft != null) cardStackLeft.setVisibility(View.GONE);
        if (cardStackRight != null) cardStackRight.setVisibility(View.GONE);
        if (sleeveVinylView != null) sleeveVinylView.setVisibility(View.GONE);
        if (retroRgbFrameView != null) retroRgbFrameView.setVisibility(View.GONE);
        if (sheetBackdropView != null) sheetBackdropView.setVisibility(View.GONE);
            if (blurredBgView != null) blurredBgView.setVisibility(View.GONE);

            if (bgVideoSurface != null) {
                bgVideoSurface.setAlpha(0f);
                bgVideoSurface.setVisibility(View.VISIBLE);
                                layoutBgVideoSurface();
                engine.attachSurfaceView(bgVideoSurface);
                bgVideoSurface.animate().alpha(1f).setDuration(240).start();
                    }
            if (bgScrimView != null) {
                int dimPct = MusicPlayerStylePrefs.getVideoBgDim(this);
                int scrimAlpha = Math.round((dimPct / 100f) * 255f);
                bgScrimView.setBackgroundColor(Color.argb(scrimAlpha, 0, 0, 0));
                bgScrimView.setVisibility(View.VISIBLE);
                    }
            if (videoBgExitPill != null) {
                videoBgExitPill.animate().cancel();
        videoBgExitPill.setVisibility(View.GONE);
                    }
            maybeUpgradeVideoBgQuality();
        applyPlayerStylePrefs();
                                uiHandler.postDelayed(new Runnable() {
        @Override
        public void run() {
                    if (!isFinishing() && videoBgZoomActive) layoutBgVideoSurface();
                    }
            }, 350);
            } else {
            if (bgVideoSurface != null) {
                bgVideoSurface.animate().cancel();
        bgVideoSurface.setVisibility(View.GONE);
                    }
            if (videoBgExitPill != null) {
                videoBgExitPill.animate().cancel();
        videoBgExitPill.setVisibility(View.GONE);
                    }
            if (videoMode && videoSurfaceView != null) {
                                engine.attachSurfaceView(videoSurfaceView);
                    }
        applyPlayerStylePrefs();
            applySongVideoModeUi();
                    }
                    }

    private void layoutBgVideoSurface() {
        if (bgVideoSurface == null || playerBackdropFrame == null) return;
        int pw = playerBackdropFrame.getWidth();
        int ph = playerBackdropFrame.getHeight();
        if (pw <= 0 || ph <= 0) {
            pw = getResources().getDisplayMetrics().widthPixels;
            ph = getResources().getDisplayMetrics().heightPixels;
                    }
        if (pw <= 0 || ph <= 0) return;

        int vw = engine != null ? engine.getVideoWidth() : 0;
        int vh = engine != null ? engine.getVideoHeight() : 0;
        if (vw <= 0 || vh <= 0) {
            vw = 16;
            vh = 9;
                    }
        float videoAspect = (float) vw / (float) vh;
        float viewAspect = (float) pw / (float) ph;

        int targetW;
        int targetH;
        if (videoAspect > viewAspect) {
            targetH = ph;
            targetW = Math.round(ph * videoAspect);
            } else {
            targetW = pw;
            targetH = Math.round(pw / videoAspect);
                    }
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) bgVideoSurface.getLayoutParams();
        if (lp == null) {
            lp = new FrameLayout.LayoutParams(targetW, targetH);
        lp.gravity = Gravity.CENTER;
            } else {
            lp.width = targetW;
                lp.height = targetH;
        lp.gravity = Gravity.CENTER;
                    }
        bgVideoSurface.setLayoutParams(lp);
                    }

    private void maybeUpgradeVideoBgQuality() {
        if (!MusicPlayerStylePrefs.isVideoBgHqPreferred(this) || engine == null) return;
        KaiTubeModels.StreamFormat cur = engine.getCurrentFormat();
        if (cur != null && cur.height >= 720) return;
        KaiTubeModels.StreamDetails details = engine.getCurrentDetails();
        if (details == null || details.formats == null || details.formats.isEmpty()) return;

        KaiTubeModels.StreamFormat bestHq = null;
        for (KaiTubeModels.StreamFormat f : details.formats) {
            if (f == null || f.audioOnly || f.height < 720 || f.height > 1080) continue;
            if (bestHq == null || f.height > bestHq.height) {
                bestHq = f;
                    }
                    }
        if (bestHq != null && (cur == null || bestHq.height > cur.height)) {
                            long pos = engine.getPositionMs();
                            engine.setAudioOnlyMode(false);
            engine.playStream(details, bestHq, pos);
            if (videoBgZoomActive && bgVideoSurface != null) {
                engine.attachSurfaceView(bgVideoSurface);
                            } else if (videoSurfaceView != null) {
                                engine.attachSurfaceView(videoSurfaceView);
                    }
        updateVideoQualityBadge();
                    }
                    }

    private void updateBlurredBackdropBitmap() {
        if (blurredBgView == null) return;
        if (!MusicPlayerStylePrefs.hasCustomWallpaper(this)) {
            cachedCustomWpBmp = null;
            cachedCustomWpMtime = -1L;
            cachedCustomWpBlur = -1;
            blurredBgView.setImageDrawable(null);
            return;
                    }
        final File wpFile = MusicPlayerStylePrefs.getWallpaperFile(this);
        final long mtime = wpFile.lastModified();
        final int blurPct = MusicPlayerStylePrefs.getWallpaperBlur(this);

        if (cachedCustomWpBmp != null && !cachedCustomWpBmp.isRecycled()
                && cachedCustomWpMtime == mtime && cachedCustomWpBlur == blurPct) {
            blurredBgView.setImageBitmap(cachedCustomWpBmp);
                    applyCustomWallpaperMatrix();
            return;
                    }
        if (customWpLoading) return;
        customWpLoading = true;
            IO.execute(new Runnable() {
        @Override
        public void run() {
                Bitmap raw = MusicPlayerStylePrefs.loadCustomWallpaperBitmap(MusicPlayerActivity.this, 1920);
                final Bitmap processed = (raw != null && blurPct > 0)
                        ? MusicPlayerStylePrefs.buildBlurredBitmap(raw, blurPct)
                        : raw;
            uiHandler.post(new Runnable() {
        @Override
        public void run() {
                        customWpLoading = false;
                        if (isFinishing() || blurredBgView == null) return;
                        if (processed != null) {
                            cachedCustomWpBmp = processed;
                            cachedCustomWpMtime = mtime;
                            cachedCustomWpBlur = blurPct;
                            blurredBgView.setImageBitmap(processed);
                    applyCustomWallpaperMatrix();
                    }
                    }
            });
                    }
            });
                    }

    private void applyCustomWallpaperMatrix() {
        if (blurredBgView == null || cachedCustomWpBmp == null || cachedCustomWpBmp.isRecycled()) return;
        int vw = blurredBgView.getWidth();
        int vh = blurredBgView.getHeight();
        if (vw <= 0 || vh <= 0) {
            vw = getResources().getDisplayMetrics().widthPixels;
            vh = getResources().getDisplayMetrics().heightPixels;
                    }
        if (vw <= 0 || vh <= 0) return;

        float bw = cachedCustomWpBmp.getWidth();
        float bh = cachedCustomWpBmp.getHeight();
        if (bw <= 0f || bh <= 0f) return;

        float zoom = MusicPlayerStylePrefs.getWallpaperZoom(this);
        float panX = MusicPlayerStylePrefs.getWallpaperPanX(this);
        float panY = MusicPlayerStylePrefs.getWallpaperPanY(this);

        float baseScale = Math.max(vw / bw, vh / bh);
        float finalScale = baseScale * zoom;
        float scaledW = bw * finalScale;
        float scaledH = bh * finalScale;

        float centerDx = (vw - scaledW) * 0.5f;
        float centerDy = (vh - scaledH) * 0.5f;
        float maxDx = Math.max(0f, (scaledW - vw) * 0.5f);
        float maxDy = Math.max(0f, (scaledH - vh) * 0.5f);

        float dx = Math.max(centerDx - maxDx, Math.min(centerDx + maxDx, centerDx + panX * vw));
        float dy = Math.max(centerDy - maxDy, Math.min(centerDy + maxDy, centerDy + panY * vh));

        Matrix m = new Matrix();
        m.setScale(finalScale, finalScale);
        m.postTranslate(dx, dy);
        blurredBgView.setImageMatrix(m);
                    }

    private void applyWallpaperStyle() {
        if (videoBgZoomActive && videoMode && !videoFullscreen) {
            if (blurredBgView != null) blurredBgView.setVisibility(View.GONE);
            if (bgVideoSurface != null) {
                bgVideoSurface.setVisibility(View.VISIBLE);
                                layoutBgVideoSurface();
                    }
            if (bgScrimView != null) {
                int dimPct = MusicPlayerStylePrefs.getVideoBgDim(this);
                bgScrimView.setBackgroundColor(Color.argb(Math.round((dimPct / 100f) * 255f), 0, 0, 0));
                bgScrimView.setVisibility(View.VISIBLE);
                    }
        if (sheetBackdropView != null) sheetBackdropView.setVisibility(View.GONE);
        if (cardStackLeft != null) cardStackLeft.setVisibility(View.GONE);
        if (cardStackRight != null) cardStackRight.setVisibility(View.GONE);
        if (sleeveVinylView != null) sleeveVinylView.setVisibility(View.GONE);
            root.setBackgroundColor(Color.TRANSPARENT);
            return;
                    }

        int bgMode = MusicPlayerStylePrefs.getBgMode(this);
        if (bgMode == MusicPlayerStylePrefs.BG_CUSTOM_WALLPAPER
                && MusicPlayerStylePrefs.hasCustomWallpaper(this)) {
            if (bgVideoSurface != null) bgVideoSurface.setVisibility(View.GONE);
            if (blurredBgView != null) {
        blurredBgView.setScaleType(ImageView.ScaleType.MATRIX);
                blurredBgView.setVisibility(View.VISIBLE);
                                updateBlurredBackdropBitmap();
                    }
            if (bgScrimView != null) {
                int dimPct = MusicPlayerStylePrefs.getWallpaperDim(this);
                bgScrimView.setBackgroundColor(Color.argb(Math.round((dimPct / 100f) * 255f), 0, 0, 0));
                bgScrimView.setVisibility(View.VISIBLE);
                    }
            root.setBackgroundColor(Color.TRANSPARENT);
        } else if (getEffectivePlayerTheme() == MusicPlayerStylePrefs.THEME_GLASS && lastLoadedArtBmp != null) {
            if (bgVideoSurface != null) bgVideoSurface.setVisibility(View.GONE);
            if (blurredBgView != null) {
                if (cachedGlassBlurSrc != lastLoadedArtBmp || cachedGlassBlurBmp == null || cachedGlassBlurBmp.isRecycled()) {
                    cachedGlassBlurSrc = lastLoadedArtBmp;
                    cachedGlassBlurBmp = MusicPlayerStylePrefs.buildBlurredBitmap(lastLoadedArtBmp, 72);
                    }
                blurredBgView.setScaleType(ImageView.ScaleType.CENTER_CROP);
                blurredBgView.setImageBitmap(cachedGlassBlurBmp != null ? cachedGlassBlurBmp : lastLoadedArtBmp);
                blurredBgView.setVisibility(View.VISIBLE);
                    }
            if (bgScrimView != null) {
                bgScrimView.setBackgroundColor(ThemeManager.isLight(this) ? 0x66EEF2F8 : 0x7A090C14);
                bgScrimView.setVisibility(View.VISIBLE);
                    }
        applyAmbientGradient(currentAmbientColor);
            } else {
            if (blurredBgView != null) blurredBgView.setVisibility(View.GONE);
            if (bgVideoSurface != null) bgVideoSurface.setVisibility(View.GONE);
            if (bgScrimView != null) bgScrimView.setVisibility(View.GONE);
        applyAmbientGradient(currentAmbientColor);
                    }
                    }

    private void applyDockStyle() {
        int theme = getEffectivePlayerTheme();
        int surface = themeSurface();
        int border = themeBorder();
        int inkPrimary = themeInkPrimary();
        int accent = playerAccent();
        int tabColor = inkPrimary;

        if (theme == MusicPlayerStylePrefs.THEME_BLOB) {
            bottomTabs.setBackground(null);
            bottomTabs.setPadding(0, UiKit.dp(this, 4), 0, UiKit.dp(this, 4));
            for (int i = 0; i < bottomTabs.getChildCount(); i++) {
                View ch = bottomTabs.getChildAt(i);
                ch.setBackground(UiKit.roundedRect(surface, UiKit.dp(this, 18), 1, border));
                if (ch instanceof TextView) ((TextView) ch).setTextColor(tabColor);
                LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) ch.getLayoutParams();
        if (lp != null) {
                    lp.setMargins(UiKit.dp(this, 4), 0, UiKit.dp(this, 4), 0);
                    ch.setLayoutParams(lp);
                    }
                    }
        } else if (theme == MusicPlayerStylePrefs.THEME_CINE) {
            bottomTabs.setBackground(null);
            bottomTabs.setPadding(0, UiKit.dp(this, 2), 0, UiKit.dp(this, 2));
            for (int i = 0; i < bottomTabs.getChildCount(); i++) {
                View ch = bottomTabs.getChildAt(i);
                ch.setBackground(UiKit.roundedRect(surface, UiKit.dp(this, 18), 1, border));
                if (ch instanceof TextView) ((TextView) ch).setTextColor(tabColor);
                LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) ch.getLayoutParams();
        if (lp != null) {
                    lp.setMargins(UiKit.dp(this, 4), 0, UiKit.dp(this, 4), 0);
                    ch.setLayoutParams(lp);
                    }
                    }
        } else if (theme == MusicPlayerStylePrefs.THEME_CARDS) {
            bottomTabs.setBackground(UiKit.roundedRect(surface, UiKit.dp(this, 22), 1, border));
            bottomTabs.setPadding(UiKit.dp(this, 5), UiKit.dp(this, 5), UiKit.dp(this, 5), UiKit.dp(this, 5));
        int accentInk = MusicHubController.contrastInkFor(accent);
            for (int i = 0; i < bottomTabs.getChildCount(); i++) {
                View ch = bottomTabs.getChildAt(i);
                boolean mid = (i == 1);
                ch.setBackground(mid ? UiKit.roundedRect(accent, UiKit.dp(this, 18), 0, 0) : null);
                if (ch instanceof TextView) ((TextView) ch).setTextColor(mid ? accentInk : tabColor);
                LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) ch.getLayoutParams();
        if (lp != null) {
                    lp.setMargins(0, 0, 0, 0);
                    ch.setLayoutParams(lp);
                    }
                    }
        } else if (theme == MusicPlayerStylePrefs.THEME_BENTO) {
            bottomTabs.setBackground(null);
            bottomTabs.setPadding(0, UiKit.dp(this, 4), 0, UiKit.dp(this, 2));
            for (int i = 0; i < bottomTabs.getChildCount(); i++) {
                View ch = bottomTabs.getChildAt(i);
                ch.setBackground(UiKit.roundedRect(surface, UiKit.dp(this, 18), 1, border));
                if (ch instanceof TextView) ((TextView) ch).setTextColor(tabColor);
                LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) ch.getLayoutParams();
        if (lp != null) {
                    lp.setMargins(UiKit.dp(this, 4), 0, UiKit.dp(this, 4), 0);
                    ch.setLayoutParams(lp);
                    }
                    }
        } else if (theme == MusicPlayerStylePrefs.THEME_STAGE) {
            bottomTabs.setBackground(null);
            bottomTabs.setPadding(UiKit.dp(this, 4), UiKit.dp(this, 4), UiKit.dp(this, 4), UiKit.dp(this, 4));
            for (int i = 0; i < bottomTabs.getChildCount(); i++) {
                View ch = bottomTabs.getChildAt(i);
                ch.setBackground(null);
                if (ch instanceof TextView) ((TextView) ch).setTextColor(i == 1 ? accent : tabColor);
                LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) ch.getLayoutParams();
        if (lp != null) {
                    lp.setMargins(0, 0, 0, 0);
                    ch.setLayoutParams(lp);
                    }
                    }
        } else if (theme == MusicPlayerStylePrefs.THEME_RETRO) {
            bottomTabs.setBackground(UiKit.roundedRect(0x66120B24, UiKit.dp(this, 22), 1, 0x8800F0FF));
        bottomTabs.setPadding(UiKit.dp(this, 6), UiKit.dp(this, 6), UiKit.dp(this, 6), UiKit.dp(this, 6));
            for (int i = 0; i < bottomTabs.getChildCount(); i++) {
                View ch = bottomTabs.getChildAt(i);
                ch.setBackground(null);
                if (ch instanceof TextView) ((TextView) ch).setTextColor(i == 1 ? 0xFF00F0FF : Color.WHITE);
                LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) ch.getLayoutParams();
        if (lp != null) {
                    lp.setMargins(0, 0, 0, 0);
                    ch.setLayoutParams(lp);
                    }
                    }
        } else if (theme == MusicPlayerStylePrefs.THEME_CLASSIC
                || theme == MusicPlayerStylePrefs.THEME_SPEC || theme == MusicPlayerStylePrefs.THEME_ARC
                || theme == MusicPlayerStylePrefs.THEME_SHEET || theme == MusicPlayerStylePrefs.THEME_SLEEVE) {
            bottomTabs.setBackground(null);
            bottomTabs.setPadding(UiKit.dp(this, 4), UiKit.dp(this, 4), UiKit.dp(this, 4), UiKit.dp(this, 4));
            for (int i = 0; i < bottomTabs.getChildCount(); i++) {
                View ch = bottomTabs.getChildAt(i);
                ch.setBackground(null);
                if (ch instanceof TextView) ((TextView) ch).setTextColor(tabColor);
                LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) ch.getLayoutParams();
        if (lp != null) {
                    lp.setMargins(0, 0, 0, 0);
                    ch.setLayoutParams(lp);
                    }
                    }
            } else {
            // Gradient Glass uses real frosted glass panel; default uses crisp rounded dock
            bottomTabs.setBackground(theme == MusicPlayerStylePrefs.THEME_GLASS
                    ? buildGlassPanel(24, true)
                    : UiKit.roundedRect(surface, UiKit.dp(this, 22), 1, border));
        bottomTabs.setPadding(UiKit.dp(this, 6), UiKit.dp(this, 6), UiKit.dp(this, 6), UiKit.dp(this, 6));
            for (int i = 0; i < bottomTabs.getChildCount(); i++) {
                View ch = bottomTabs.getChildAt(i);
                ch.setBackground(null);
                if (ch instanceof TextView) ((TextView) ch).setTextColor(tabColor);
                LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) ch.getLayoutParams();
        if (lp != null) {
                    lp.setMargins(0, 0, 0, 0);
                    ch.setLayoutParams(lp);
                    }
                    }
                    }
                    }

    private void fetchInlineLyricsIfNeeded(final MusicModels.Track track) {
        if (track == null || track.videoId == null || track.videoId.isEmpty()) return;
        if (track.videoId.equals(inlineLyricsVid)) return;
        inlineLyricsVid = track.videoId;
        activeInlineLyrics = null;
        if (cineLine1Tv != null) cineLine1Tv.setText("");
        if (cineLine2Tv != null) cineLine2Tv.setText("");

        final String vid = track.videoId;
        final long durSec = track.durationSec > 0 ? track.durationSec
                : (engine != null && engine.getDurationMs() > 0 ? engine.getDurationMs() / 1000L : 0L);
            IO.execute(new Runnable() {
        @Override
        public void run() {
                                final LyricsClient.LyricsResult res = LyricsClient.fetchLyrics(
                        vid, track.title, track.artist, durSec);
            uiHandler.post(new Runnable() {
        @Override
        public void run() {
                        if (isFinishing() || !vid.equals(inlineLyricsVid)) return;
                        activeInlineLyrics = res;
                updateInlineLyricsLine(engine != null ? engine.getPositionMs() : 0L);
                    }
            });
                    }
            });
                    }

    private void updateInlineLyricsLine(long posMs) {
        boolean cineVis = cineLyricsBox != null && cineLyricsBox.getVisibility() == View.VISIBLE;
        boolean stageVis = stageLyricsBox != null && stageLyricsBox.getVisibility() == View.VISIBLE;
        if (!cineVis && !stageVis) return;

        if (activeInlineLyrics == null || activeInlineLyrics.lines.isEmpty()) {
            if (cineVis) {
                cineLine1Tv.setText("");
                cineLine2Tv.setText("");
                    }
            if (stageVis) {
                stagePrevTv.setText("");
                stageCurrTv.setText(currentTrack != null ? currentTrack.title : "");
                stageNextTv.setText(currentTrack != null && currentTrack.artist != null ? currentTrack.artist : "");
                    }
            return;
                    }
        int active = 0;
        if (activeInlineLyrics.synced) {
            for (int i = 0; i < activeInlineLyrics.lines.size(); i++) {
                if (activeInlineLyrics.lines.get(i).timeMs <= posMs + 200L) active = i;
                else break;
                    }
                    }
        String prevStr = active > 0 ? activeInlineLyrics.lines.get(active - 1).text : "";
        String currStr = activeInlineLyrics.lines.get(active).text;
        String nextStr = active + 1 < activeInlineLyrics.lines.size()
                ? activeInlineLyrics.lines.get(active + 1).text : "";

            if (cineVis) {
            cineLine1Tv.setText(currStr);
            cineLine2Tv.setText(nextStr);
                    }
            if (stageVis) {
            stagePrevTv.setText(prevStr);
            stageCurrTv.setText(currStr);
            stageNextTv.setText(nextStr);
                    }
                    }

/**
     * Pure-Canvas animated sinusoidal Wavy SeekBar (Flow / Material 3 Expressive inspired).
 */
                    }
