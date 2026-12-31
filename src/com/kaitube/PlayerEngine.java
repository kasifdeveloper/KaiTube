package com.kaitube;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import android.os.Handler;
import android.os.Looper;
import android.view.SurfaceView;
import android.view.TextureView;

import androidx.media3.common.AudioAttributes;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.exoplayer.audio.AudioSink;
import androidx.media3.exoplayer.audio.DefaultAudioSink;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.common.Player;
import androidx.media3.common.VideoSize;
import androidx.media3.common.text.Cue;
import androidx.media3.common.text.CueGroup;
import androidx.media3.database.StandaloneDatabaseProvider;
import androidx.media3.datasource.BaseDataSource;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.HttpDataSource;
import androidx.media3.datasource.TransferListener;
import androidx.media3.datasource.cache.CacheDataSource;
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor;
import androidx.media3.datasource.cache.SimpleCache;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.SeekParameters;
import androidx.media3.exoplayer.hls.HlsMediaSource;
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo;
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector;
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.source.MergingMediaSource;
import androidx.media3.exoplayer.source.ProgressiveMediaSource;
import androidx.media3.exoplayer.upstream.BandwidthMeter;
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * KaiTube v4.6 Flagship Media3 ExoPlayer Controller:
 *  - KaiTube-proven 3-layer DataSource pipeline:
 *      SimpleCache (150MB LRU) -> SabrChunkDataSource (2MB bounded chunks + retry + 416 EOF)
 *      -> YouTubeHttpDataSource (BaseDataSource + HTTP Range header + &rn=N + BandwidthMeter telemetry)
 *  - MergingMediaSource(true, true, video, audio) for zero PTS-offset startup/seek stalls
 *  - Zero-latency DefaultLoadControl (600ms start, 1500ms rebuffer, 120s back-buffer)
 *  - Hardware async MediaCodec queueing + AudioFocus + BecomingNoisy + WAKE_MODE_NETWORK
 *  - Real-time bidirectional sync with PlaybackService (Bluetooth / Lock-Screen MediaSession)
 */
public final class PlayerEngine {

    public interface StateListener {
        void onPlaybackChanged();
    }

    public interface TrackChangeListener {
        void onTrackChanged(KaiTubeModels.StreamDetails details);
    }

    public interface TrackPreparingListener {
        void onTrackPreparing(KaiTubeModels.VideoItem upcoming);
    }

    public interface SubtitleListener {
        void onSubtitleText(String text);
    }

    private static volatile PlayerEngine instance;
    private static SimpleCache videoCache;

    private final Context appCtx;
    private final BandwidthMeter bandwidthMeter;
    private OkHttpClient streamClient;

    private synchronized OkHttpClient getStreamClient() {
        if (streamClient == null) {
            okhttp3.Dispatcher d = new okhttp3.Dispatcher();
            d.setMaxRequests(128);
            d.setMaxRequestsPerHost(40);
            streamClient = YouTubeRepository.getDownloader().getClient().newBuilder()
                    .dispatcher(d)
                    .connectionPool(new okhttp3.ConnectionPool(30, 5, java.util.concurrent.TimeUnit.MINUTES))
                    .connectTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
                    .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
                    .retryOnConnectionFailure(true)
                    .build();
    }
        return streamClient;
    }
    private ExoPlayer exoPlayer;
    private int activeDecoderMode;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final List<KaiTubeModels.VideoItem> queue = new ArrayList<>();
    private int currentQueueIndex = -1;
    private final List<KaiTubeModels.VideoItem> playHistoryStack = new ArrayList<>();

    private KaiTubeModels.VideoItem currentVideo;
    private KaiTubeModels.StreamDetails currentDetails;
    private KaiTubeModels.StreamFormat currentFormat;
    private boolean audioOnlyMode = false;
    private boolean loopVideo = false;
    private float playbackSpeed = 1.0f;
    private int videoWidth = 16;
    private int videoHeight = 9;
    private SurfaceView boundSurfaceView;
    private TextureView boundTextureView;
    private StateListener listener;
    private TrackChangeListener trackChangeListener;
    private StateListener serviceSyncListener;
    private SubtitleListener subtitleListener;
    private KaiTubeModels.SubtitleTrack activeSubtitle;
    private static final int MAX_AUTO_RECOVERY_ATTEMPTS = 3;
    private static final long BUFFER_STALL_WATCHDOG_MS = 10_000L;
    private int recoveryAttemptsForCurrent = 0;
    private volatile boolean recoveryInFlight = false;
    private volatile boolean trackResolveInFlight = false;
    private long lastKnownGoodPosMs = 0L;
    private long bufferingStartedAtMs = 0L;
    private boolean recoveryAttemptedForCurrent = false;
    private long bufferingStartedPosMs = 0L;
    private Runnable pendingRecoveryRetry = null;

    private final Runnable bufferingWatchdogRunnable = new Runnable() {
        @Override
        public void run() {
            if (exoPlayer == null || currentVideo == null) return;
            if (exoPlayer.getPlaybackState() == Player.STATE_BUFFERING && exoPlayer.getPlayWhenReady()) {
                long curPos = getPositionMs();
                if (Math.abs(curPos - bufferingStartedPosMs) < 500L) {
                    long resumePos = Math.max(curPos, lastKnownGoodPosMs);
                    recoverCurrentPlayback(resumePos, false);
        } else {
                    // Made progress; re-arm watchdog from new position
                    bufferingStartedAtMs = SystemClock.elapsedRealtime();
                    bufferingStartedPosMs = curPos;
                    lastKnownGoodPosMs = Math.max(lastKnownGoodPosMs, curPos);
                    mainHandler.postDelayed(this, BUFFER_STALL_WATCHDOG_MS);
    }
    }
    }
    };
    // Accurate wall-clock music listen tracker (seek-proof, duplicate-proof)
    private long activePlaySegmentStartMs = 0L;
    private long activeListenedAccumMs = 0L;
    private String activeListenTrackId = null;
    private String activeListenArtist = null;
    private String activeListenTitle = null;
    private long activeListenDurationMs = 0L;

    private final Runnable sleepStopRunnable = new Runnable() {
        @Override
        public void run() {
            pause();
            notifyAllListeners();
    }
    };

    public static PlayerEngine get(Context ctx) {
        if (instance == null) {
            synchronized (PlayerEngine.class) {
        if (instance == null) {
                    instance = new PlayerEngine(ctx.getApplicationContext());
    }
    }
    }
        return instance;
    }

    private static synchronized SimpleCache getVideoCache(Context ctx) {
        if (videoCache == null) {
            try {
                File cacheDir = new File(ctx.getCacheDir(), "video_cache");
                LeastRecentlyUsedCacheEvictor evictor = new LeastRecentlyUsedCacheEvictor(200L * 1024L * 1024L);
                StandaloneDatabaseProvider dbProvider = new StandaloneDatabaseProvider(ctx);
                videoCache = new SimpleCache(cacheDir, evictor, dbProvider);
            } catch (Throwable ignored) {
                videoCache = null;
    }
    }
        return videoCache;
    }

    private PlayerEngine(Context ctx) {
        this.appCtx = ctx;
        this.bandwidthMeter = DefaultBandwidthMeter.getSingletonInstance(ctx);
        this.playbackSpeed = ThemeManager.defaultSpeed(ctx);
        this.activeDecoderMode = ThemeManager.getDecoderMode(ctx);
        this.exoPlayer = buildExoPlayer(ctx, this.activeDecoderMode);
    }

    private ExoPlayer buildExoPlayer(Context ctx, final int decoderMode) {
        DefaultRenderersFactory rf = new DefaultRenderersFactory(ctx) {
        @Override
            protected AudioSink buildAudioSink(Context context, boolean enableFloatOutput,
                                               boolean enableAudioTrackPlaybackParams) {
                return new DefaultAudioSink.Builder(context)
                        .setEnableFloatOutput(enableFloatOutput)
                        .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                        .setAudioProcessors(new AudioProcessor[]{ LivePcmAudioProcessor.get() })
                    .build();
    }
    }
                .setEnableDecoderFallback(decoderMode != ThemeManager.DECODER_HW)
                .setExtensionRendererMode(decoderMode == ThemeManager.DECODER_SW
                        ? DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER
                        : DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
                .forceEnableMediaCodecAsynchronousQueueing();

        rf.setMediaCodecSelector(new MediaCodecSelector() {
        @Override
            public List<MediaCodecInfo> getDecoderInfos(String mimeType, boolean requiresSecureDecoder,
                                                        boolean requiresTunnelingDecoder)
                    throws MediaCodecUtil.DecoderQueryException {
                List<MediaCodecInfo> all = MediaCodecSelector.DEFAULT.getDecoderInfos(
                        mimeType, requiresSecureDecoder, requiresTunnelingDecoder);
                if (decoderMode == ThemeManager.DECODER_HW) {
                    List<MediaCodecInfo> hw = new ArrayList<>();
                    for (MediaCodecInfo info : all) {
                        if (info.hardwareAccelerated || !info.softwareOnly) hw.add(info);
    }
                    return hw.isEmpty() ? all : hw;
                } else if (decoderMode == ThemeManager.DECODER_SW) {
                    List<MediaCodecInfo> sw = new ArrayList<>();
                    for (MediaCodecInfo info : all) {
                        if (info.softwareOnly || info.name.startsWith("OMX.google.")
                                || info.name.startsWith("c2.android.")) sw.add(info);
    }
                    return sw.isEmpty() ? all : sw;
    }
                List<MediaCodecInfo> ordered = new ArrayList<>();
                List<MediaCodecInfo> swList = new ArrayList<>();
                    for (MediaCodecInfo info : all) {
                    if (info.softwareOnly) swList.add(info);
                    else ordered.add(info);
    }
                ordered.addAll(swList);
                return ordered;
    }
        });

        DefaultLoadControl loadControl = new DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                        20000, // minBufferMs (20s steady cushion for 4K / 2K 60fps)
                        60000, // maxBufferMs (60s deep buffer bar)
                        1200,  // bufferForPlaybackMs (mobile-jitter-safe start, prevents 3-4s rebuffer)
                        2500   // bufferForPlaybackAfterRebufferMs (prevents buffer-play-buffer loop)
                )
                .setTargetBufferBytes(64 * 1024 * 1024) // 64 MB ceiling so 4K/2K60 isn't capped at ~13 MB
                .setBackBuffer(120000, true) // 120s back-buffer for instant backward seek
                .setPrioritizeTimeOverSizeThresholds(true)
                    .build();

        AudioAttributes audioAttributes = new AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build();

        ExoPlayer player = new ExoPlayer.Builder(ctx, rf)
                .setLoadControl(loadControl)
                .setBandwidthMeter(bandwidthMeter)
                .setAudioAttributes(audioAttributes, true)
                .setHandleAudioBecomingNoisy(true)
                .setWakeMode(C.WAKE_MODE_NETWORK)
                .setMediaSourceFactory(new DefaultMediaSourceFactory(getSingletonStreamFactory()))
                    .build();
        player.setSeekParameters(SeekParameters.CLOSEST_SYNC);
        player.setPlaybackParameters(new PlaybackParameters(playbackSpeed));
        player.addListener(new Player.Listener() {
        @Override
            public void onIsPlayingChanged(boolean isPlaying) {
                onPlaybackActiveChanged(isPlaying);
                if (!isPlaying) saveProgress();
            notifyAllListeners();
    }

        @Override
            public void onVideoSizeChanged(VideoSize size) {
                if (size.width > 0 && size.height > 0) {
                    videoWidth = size.width;
                    videoHeight = size.height;
            notifyAllListeners();
    }
    }

        @Override
            public void onCues(CueGroup cueGroup) {
                if (subtitleListener == null) return;
                StringBuilder sb = new StringBuilder();
                for (Cue cue : cueGroup.cues) {
                    if (cue.text != null && cue.text.length() > 0) {
                        if (sb.length() > 0) sb.append('\n');
                        sb.append(cue.text);
    }
    }
                subtitleListener.onSubtitleText(sb.toString());
    }

        @Override
            public void onPlaybackStateChanged(int playbackState) {
                if (playbackState == Player.STATE_READY) {
                    cancelRecoveryTimers();
                    recoveryAttemptsForCurrent = 0;
        recoveryInFlight = false;
        trackResolveInFlight = false;
                    bufferingStartedAtMs = 0L;
                long curPos = getPositionMs();
                    if (curPos > 0L) lastKnownGoodPosMs = curPos;
                } else if (playbackState == Player.STATE_BUFFERING) {
                long curPos = getPositionMs();
                    if (curPos > 0L) lastKnownGoodPosMs = curPos;
                    if (exoPlayer != null && exoPlayer.getPlayWhenReady()) {
                        armBufferingWatchdog(curPos);
    }
        } else {
                    mainHandler.removeCallbacks(bufferingWatchdogRunnable);
                    bufferingStartedAtMs = 0L;
    }
                if (playbackState == Player.STATE_ENDED) {
                    if (musicSession) {
                        flushActiveListenStats();
                        if (musicRepeatMode != REPEAT_ONE) {
                            playNextInQueue();
    }
                    } else if (ThemeManager.isAutoplay(appCtx) && !loopVideo) {
                            playNextInQueue();
    }
    }
            notifyAllListeners();
    }

        @Override
            public void onPlayWhenReadyChanged(boolean playWhenReady, int reason) {
                if (!playWhenReady) {
                    cancelRecoveryTimers();
                    bufferingStartedAtMs = 0L;
                } else if (exoPlayer != null && exoPlayer.getPlaybackState() == Player.STATE_BUFFERING) {
                    armBufferingWatchdog(getPositionMs());
    }
            notifyAllListeners();
    }

        @Override
            public void onPositionDiscontinuity(Player.PositionInfo oldPosition,
                                                Player.PositionInfo newPosition, int reason) {
                notifyServiceSync();
    }

        @Override
            public void onPlaybackParametersChanged(PlaybackParameters playbackParameters) {
                notifyServiceSync();
    }

        @Override
            public void onPlayerError(PlaybackException error) {
                    mainHandler.removeCallbacks(bufferingWatchdogRunnable);
                    bufferingStartedAtMs = 0L;
                long curPos = getPositionMs();
                    if (curPos > 0L) lastKnownGoodPosMs = curPos;
                if (currentVideo != null && isRecoverableNetworkError(error)) {
                    recoverCurrentPlayback(Math.max(curPos, lastKnownGoodPosMs), false);
                    return;
    }
            notifyAllListeners();
    }
        });
        return player;
    }

    private void armBufferingWatchdog(long currentPos) {
                    mainHandler.removeCallbacks(bufferingWatchdogRunnable);
                    bufferingStartedAtMs = SystemClock.elapsedRealtime();
        bufferingStartedPosMs = currentPos;
        mainHandler.postDelayed(bufferingWatchdogRunnable, BUFFER_STALL_WATCHDOG_MS);
    }

    private void cancelRecoveryTimers() {
                    mainHandler.removeCallbacks(bufferingWatchdogRunnable);
        if (pendingRecoveryRetry != null) {
            mainHandler.removeCallbacks(pendingRecoveryRetry);
            pendingRecoveryRetry = null;
    }
    }

    private String resolveCurrentVideoUrl() {
        if (currentVideo == null) return "";
        if (currentVideo.url != null && !currentVideo.url.isEmpty()) return currentVideo.url;
        if (currentVideo.id != null && !currentVideo.id.isEmpty()) {
            return "https://www.youtube.com/watch?v=" + currentVideo.id;
    }
        return "";
    }

    private void recoverCurrentPlayback(final long resumePosMs, final boolean manualTrigger) {
        if (currentVideo == null) return;
        final String videoId = currentVideo.id != null ? currentVideo.id : "";
        final String videoUrl = resolveCurrentVideoUrl();
        if (videoUrl.isEmpty()) return;

        if (manualTrigger) {
                    cancelRecoveryTimers();
                    recoveryAttemptsForCurrent = 0;
                    recoveryInFlight = false;
        } else {
            if (recoveryInFlight || recoveryAttemptsForCurrent >= MAX_AUTO_RECOVERY_ATTEMPTS) {
            notifyAllListeners();
                    return;
    }
    }

        recoveryAttemptsForCurrent++;
        recoveryInFlight = true;
        final int reqSeqSnapshot = playRequestSeq;
        final KaiTubeModels.VideoItem preservedVideo = currentVideo;
        final long safeResumePos = Math.max(0L, resumePosMs);

        if (!videoId.isEmpty()) {
            synchronized (preResolvedCache) {
                preResolvedCache.remove(videoId);
            }
        }
        notifyAllListeners();
        YouTubeRepository.invalidateStreamCache(videoUrl);
                    YouTubeRepository.fetchVideoDetails(videoUrl, new YouTubeRepository.Callback<KaiTubeModels.StreamDetails>() {
        @Override
            public void onSuccess(final KaiTubeModels.StreamDetails result) {
                    mainHandler.post(new Runnable() {
        @Override
        public void run() {
                    recoveryInFlight = false;
                        if (reqSeqSnapshot != playRequestSeq || currentVideo == null) return;
                        boolean sameTrack = (!videoId.isEmpty() && videoId.equals(currentVideo.id))
                                || videoUrl.equals(resolveCurrentVideoUrl());
                        if (!sameTrack) return;
                        // Preserve richer merged YTM multi-artist & square artwork metadata
                        if (result.video != null && preservedVideo != null) {
                            if (preservedVideo.artistNames != null && !preservedVideo.artistNames.isEmpty()) {
                                result.video.artistNames = preservedVideo.artistNames;
                                result.video.artistIds = preservedVideo.artistIds;
                                if (preservedVideo.channelName != null && !preservedVideo.channelName.isEmpty()) {
                                    result.video.channelName = preservedVideo.channelName;
    }
    }
                            if (preservedVideo.thumbnailUrl != null && preservedVideo.thumbnailUrl.contains("lh3.googleusercontent.com")) {
                                result.video.thumbnailUrl = preservedVideo.thumbnailUrl;
    }
    }
                                int prefH = currentFormat != null && currentFormat.height > 0
                                        ? currentFormat.height : ThemeManager.defaultQuality(appCtx);
                                KaiTubeModels.StreamFormat fmt = pickBestFormat(result, prefH);
                        playStream(result, fmt, safeResumePos);
    }
        });
    }

        @Override
                        public void onError(String message) {
                    mainHandler.post(new Runnable() {
        @Override
        public void run() {
                    recoveryInFlight = false;
                        if (reqSeqSnapshot != playRequestSeq || currentVideo == null) return;
                        if (!manualTrigger && recoveryAttemptsForCurrent < MAX_AUTO_RECOVERY_ATTEMPTS) {
                            long backoffMs = (recoveryAttemptsForCurrent == 1) ? 2000L : 4500L;
                            pendingRecoveryRetry = new Runnable() {
        @Override
        public void run() {
            pendingRecoveryRetry = null;
                                    if (reqSeqSnapshot == playRequestSeq && currentVideo != null) {
                                        recoverCurrentPlayback(safeResumePos, false);
    }
    }
    };
                            mainHandler.postDelayed(pendingRecoveryRetry, backoffMs);
    }
            notifyAllListeners();
    }
        });
    }
        });
    }

    private static boolean isRecoverableNetworkError(PlaybackException error) {
        if (error == null) return false;
        int code = error.errorCode;
        return code == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
                || code == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED
                || code == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
                || code == PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE
                || code == PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE
                || code == PlaybackException.ERROR_CODE_IO_UNSPECIFIED
                || code == PlaybackException.ERROR_CODE_TIMEOUT
                || code == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW
                || code == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED
                || code == PlaybackException.ERROR_CODE_UNSPECIFIED;
    }

    private void notifyAllListeners() {
        if (listener != null) listener.onPlaybackChanged();
        if (serviceSyncListener != null) serviceSyncListener.onPlaybackChanged();
    }

    private void notifyServiceSync() {
        if (serviceSyncListener != null) serviceSyncListener.onPlaybackChanged();
    }

    public void applyDecoderSettingIfChanged() {
        int desired = ThemeManager.getDecoderMode(appCtx);
        if (desired == activeDecoderMode) return;
        long pos = getPositionMs();
        boolean wasPlaying = isPlaying();
        exoPlayer.release();
        activeDecoderMode = desired;
        exoPlayer = buildExoPlayer(appCtx, desired);
        if (boundSurfaceView != null) {
            exoPlayer.setVideoSurfaceView(boundSurfaceView);
        } else if (boundTextureView != null) {
            exoPlayer.setVideoTextureView(boundTextureView);
    }
        if (currentDetails != null && currentFormat != null) {
            playStream(currentDetails, currentFormat, pos);
            if (!wasPlaying) exoPlayer.pause();
    }
    }

    public void setListener(StateListener l) {
        this.listener = l;
    }

    public void setTrackChangeListener(TrackChangeListener l) {
        this.trackChangeListener = l;
    }

    public void setServiceSyncListener(StateListener l) {
        this.serviceSyncListener = l;
    }

    public void setSubtitleListener(SubtitleListener l) {
        this.subtitleListener = l;
    }

    public KaiTubeModels.SubtitleTrack getActiveSubtitle() {
        return activeSubtitle;
    }

    public void setActiveSubtitle(KaiTubeModels.SubtitleTrack track) {
        this.activeSubtitle = track;
        if (track == null && subtitleListener != null) {
            subtitleListener.onSubtitleText("");
    }
    }

    public ExoPlayer getExoPlayer() {
        return exoPlayer;
    }

    public int getVideoWidth() {
        return videoWidth;
    }

    public int getVideoHeight() {
        return videoHeight;
    }

    public void attachSurfaceView(SurfaceView view) {
        this.boundSurfaceView = view;
        this.boundTextureView = null;
        if (view != null) {
            exoPlayer.setVideoSurfaceView(view);
    }
    }

    public void attachSurface(TextureView view) {
        this.boundTextureView = view;
        this.boundSurfaceView = null;
        if (view != null) {
            exoPlayer.setVideoTextureView(view);
    }
    }

    public void detachSurface(TextureView view) {
        if (this.boundTextureView == view) this.boundTextureView = null;
        if (view != null) exoPlayer.clearVideoTextureView(view);
    }

    public void playLocalFile(KaiTubeModels.DownloadItem dl) {
        playLocalFile(dl, 0L);
    }

    public void playLocalFile(KaiTubeModels.DownloadItem dl, long startPosMs) {
        applyDecoderSettingIfChanged();
                    recoveryAttemptedForCurrent = false;
        trackResolveInFlight = false;
        recoveryInFlight = false;
        KaiTubeModels.VideoItem v = new KaiTubeModels.VideoItem();
        v.id = dl.videoId;
        v.url = dl.videoUrl;
        v.title = dl.title;
        v.channelName = dl.channelName;
        v.thumbnailUrl = dl.thumbnailUrl;
        v.durationSec = dl.durationSec;
        this.currentVideo = v;
        this.currentDetails = null;
        this.videoWidth = 16;
        this.videoHeight = 9;

        DefaultDataSource.Factory dsf = new DefaultDataSource.Factory(appCtx);
        MediaSource src;
        if (dl.localPath != null && dl.localPath.contains("|")) {
            String[] parts = dl.localPath.split("\\|", 2);
            Uri vUri = parts[0].startsWith("content://") ? Uri.parse(parts[0]) : Uri.fromFile(new File(parts[0]));
            Uri aUri = parts[1].startsWith("content://") ? Uri.parse(parts[1]) : Uri.fromFile(new File(parts[1]));
            MediaSource vSrc = new ProgressiveMediaSource.Factory(dsf).createMediaSource(MediaItem.fromUri(vUri));
            MediaSource aSrc = new ProgressiveMediaSource.Factory(dsf).createMediaSource(MediaItem.fromUri(aUri));
            src = new MergingMediaSource(true, true, vSrc, aSrc);
        } else {
            Uri uri = (dl.localPath != null && dl.localPath.startsWith("content://"))
                    ? Uri.parse(dl.localPath) : Uri.fromFile(new File(dl.localPath));
            src = new ProgressiveMediaSource.Factory(dsf).createMediaSource(MediaItem.fromUri(uri));
    }
        exoPlayer.setMediaSource(src);
        exoPlayer.prepare();
        if (startPosMs > 0L) {
            exoPlayer.seekTo(startPosMs);
    }
        exoPlayer.setPlaybackParameters(new PlaybackParameters(musicSession ? 1.0f : playbackSpeed));
        exoPlayer.setRepeatMode((musicSession ? (musicRepeatMode == REPEAT_ONE) : loopVideo)
                ? Player.REPEAT_MODE_ONE : Player.REPEAT_MODE_OFF);
        exoPlayer.play();
        startBgServiceIfAllowed();
            notifyAllListeners();
    }

    private final java.util.concurrent.ExecutorService prewarmPool =
            java.util.concurrent.Executors.newFixedThreadPool(2);
    private volatile String lastPrewarmedVideoId = "";

/**
     * Touch-down fast pre-warm: warms googlevideo.com TLS connection and caches the first 256KB
     * of video + 64KB of audio directly into SimpleCache ONLY for the exact video the user touched.
 */
    public void prewarmCachedStream(final KaiTubeModels.StreamDetails details) {
        if (details == null || details.video == null || details.video.isLive) return;
        String vid = details.video.id != null ? details.video.id : "";
        if (vid.isEmpty() || vid.equals(lastPrewarmedVideoId)) return;
        final KaiTubeModels.StreamFormat fmt = pickBestFormat(details, ThemeManager.defaultQualityHeight(appCtx));
        if (fmt == null || fmt.url == null || fmt.url.isEmpty() || "m3u8".equalsIgnoreCase(fmt.ext)) return;
        lastPrewarmedVideoId = vid;
        final String vUrl = fmt.url;
        final String aUrl = (details.bestAudioUrl != null && !details.bestAudioUrl.isEmpty())
                ? details.bestAudioUrl : fmt.audioUrl;
        if (musicSession && audioOnlyMode) {
            final String audioTarget = (aUrl != null && !aUrl.isEmpty()) ? aUrl : vUrl;
            if (audioTarget != null && !audioTarget.isEmpty()) {
                prewarmPool.execute(new Runnable() {
                    @Override
                    public void run() {
                        // 512 KB audio prewarm (~25-32s cushion) eliminates 3-4s next-song stall
                        prewarmRange(audioTarget, 512L * 1024L);
                    }
                });
            }
            return;
        }
        prewarmPool.execute(new Runnable() {
            @Override
            public void run() {
                prewarmRange(vUrl, 256L * 1024L);
            }
        });
        if (aUrl != null && !aUrl.isEmpty() && !aUrl.equals(vUrl)) {
            prewarmPool.execute(new Runnable() {
                @Override
                public void run() {
                    prewarmRange(aUrl, 128L * 1024L);
                }
            });
        }
    }

    private void prewarmRange(String url, long bytes) {
        DataSource ds = null;
            try {
            ds = getSingletonStreamFactory().createDataSource();
            DataSpec spec = new DataSpec.Builder()
                    .setUri(Uri.parse(url))
                    .setPosition(0L)
                    .setLength(bytes)
                    .build();
            ds.open(spec);
            byte[] buf = new byte[16384];
            long total = 0L;
            while (total < bytes) {
                int r = ds.read(buf, 0, (int) Math.min(buf.length, bytes - total));
                if (r == C.RESULT_END_OF_INPUT || r <= 0) break;
                total += r;
    }
            } catch (Throwable ignored) {
        } finally {
            if (ds != null) {
            try {
                    ds.close();
            } catch (Throwable ignored) {
    }
    }
    }
    }

    private DataSource.Factory singletonStreamFactory;

    private synchronized DataSource.Factory getSingletonStreamFactory() {
        if (singletonStreamFactory == null) {
            singletonStreamFactory = createStreamingDataSourceFactory(false);
    }
        return singletonStreamFactory;
    }

    private DataSource.Factory createStreamingDataSourceFactory(boolean isManifest) {
        final OkHttpClient client = getStreamClient();
        DataSource.Factory httpFactory = new DataSource.Factory() {
        @Override
            public DataSource createDataSource() {
                return new YouTubeHttpDataSource(client);
    }
    };
        DefaultDataSource.Factory defaultFactory = new DefaultDataSource.Factory(appCtx, httpFactory);
        if (isManifest) {
            return defaultFactory;
    }
        DataSource.Factory sabrFactory = new DataSource.Factory() {
        @Override
            public DataSource createDataSource() {
                return new SabrChunkDataSource(defaultFactory.createDataSource());
    }
    };
        SimpleCache cache = getVideoCache(appCtx);
        if (cache != null) {
            return new CacheDataSource.Factory()
                    .setCache(cache)
                    .setUpstreamDataSourceFactory(sabrFactory)
                    .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR);
    }
        return sabrFactory;
    }

    public void playStream(KaiTubeModels.StreamDetails details, KaiTubeModels.StreamFormat format, long startPosMs) {
        trackResolveInFlight = false;
        recoveryInFlight = false;
        applyDecoderSettingIfChanged();
        if (this.currentVideo != null && details.video != null
                && this.currentVideo.id != null && !this.currentVideo.id.equals(details.video.id)) {
            playHistoryStack.add(this.currentVideo);
            if (playHistoryStack.size() > 30) playHistoryStack.remove(0);
    }
        this.currentDetails = details;
        this.currentVideo = details.video;
        this.currentFormat = format;

        boolean isLiveHls = details.video.isLive && details.hlsUrl != null && !details.hlsUrl.isEmpty();
        boolean isVodHls = format != null && "m3u8".equalsIgnoreCase(format.ext)
                && format.url != null && !format.url.isEmpty();
        DataSource.Factory streamFactory = (isLiveHls || isVodHls)
                ? createStreamingDataSourceFactory(true) : getSingletonStreamFactory();

        DefaultMediaSourceFactory msFactory = new DefaultMediaSourceFactory(streamFactory);
        MediaSource source;
        if (audioOnlyMode && details.bestAudioUrl != null && !details.bestAudioUrl.isEmpty()) {
            source = msFactory.createMediaSource(MediaItem.fromUri(Uri.parse(details.bestAudioUrl)));
        } else if (isLiveHls) {
            source = new HlsMediaSource.Factory(streamFactory)
                    .createMediaSource(MediaItem.fromUri(Uri.parse(details.hlsUrl)));
        } else if (isVodHls) {
            HlsMediaSource.Factory hlsFactory = new HlsMediaSource.Factory(streamFactory);
            MediaSource videoHls = hlsFactory.createMediaSource(MediaItem.fromUri(Uri.parse(format.url)));
            if (format.audioUrl != null && !format.audioUrl.isEmpty()) {
                MediaSource audioHls = hlsFactory.createMediaSource(MediaItem.fromUri(Uri.parse(format.audioUrl)));
                source = new MergingMediaSource(true, true, videoHls, audioHls);
        } else {
                source = videoHls;
    }
        } else if (format != null && !format.audioOnly && format.audioUrl != null && !format.audioUrl.isEmpty()) {
            MediaSource videoSrc = msFactory.createMediaSource(MediaItem.fromUri(Uri.parse(format.url)));
            MediaSource audioSrc = msFactory.createMediaSource(MediaItem.fromUri(Uri.parse(format.audioUrl)));
            source = new MergingMediaSource(true, true, videoSrc, audioSrc);
        } else if (format != null && format.url != null && !format.url.isEmpty()) {
            source = msFactory.createMediaSource(MediaItem.fromUri(Uri.parse(format.url)));
        } else if (details.hlsUrl != null && !details.hlsUrl.isEmpty()) {
            DataSource.Factory hlsFactory = createStreamingDataSourceFactory(true);
            source = new HlsMediaSource.Factory(hlsFactory)
                    .createMediaSource(MediaItem.fromUri(Uri.parse(details.hlsUrl)));
        } else {
                    return;
    }

        exoPlayer.setPlaybackParameters(new PlaybackParameters(musicSession ? 1.0f : playbackSpeed));
        exoPlayer.setRepeatMode((musicSession ? (musicRepeatMode == REPEAT_ONE) : loopVideo)
                ? Player.REPEAT_MODE_ONE : Player.REPEAT_MODE_OFF);
        exoPlayer.setMediaSource(source, startPosMs > 0 ? startPosMs : 0L);
        exoPlayer.setPlayWhenReady(true);
        exoPlayer.prepare();

        if (!ThemeManager.isIncognito(appCtx)) {
                    if (musicSession) {
                KaiTubeDb.get(appCtx).recordMusicPlay(MusicModels.Track.fromVideoItem(details.video));
        } else {
                KaiTubeDb.get(appCtx).recordHistory(details.video, startPosMs);
    }
    }
        startBgServiceIfAllowed();
            notifyAllListeners();
    }

    public void switchAudioTrack(KaiTubeModels.AudioTrackInfo track) {
        if (currentDetails == null || track == null || track.url == null || track.url.isEmpty()) return;
        long pos = getPositionMs();
        currentDetails.bestAudioUrl = track.url;
        currentDetails.selectedAudioLabel = track.label;
        for (KaiTubeModels.StreamFormat f : currentDetails.formats) {
            if (f.audioOnly) f.url = track.url;
            else if (!f.audioUrl.isEmpty()) f.audioUrl = track.url;
    }
        if (currentFormat != null && !currentFormat.audioOnly && currentFormat.audioUrl.isEmpty()) {
        for (KaiTubeModels.StreamFormat f : currentDetails.formats) {
                if (!f.audioOnly && !f.audioUrl.isEmpty()) {
                    currentFormat = f;
                    break;
    }
    }
    }
            playStream(currentDetails, currentFormat, pos);
    }

    public KaiTubeModels.StreamFormat pickBestFormat(KaiTubeModels.StreamDetails details, int preferredHeight) {
        if (details == null || details.formats.isEmpty()) return null;
        KaiTubeModels.StreamFormat best = null;
        for (KaiTubeModels.StreamFormat f : details.formats) {
            if (f.audioOnly) continue;
            if (f.height <= preferredHeight) {
                best = f;
                    break;
    }
    }
        if (best == null) {
        for (KaiTubeModels.StreamFormat f : details.formats) {
                if (!f.audioOnly) best = f;
    }
    }
        return best != null ? best : details.formats.get(0);
    }

    public void togglePlayPause() {
        if (exoPlayer.isPlaying() || recoveryInFlight || trackResolveInFlight) {
            pause();
            return;
        }
        int state = exoPlayer.getPlaybackState();
        if (state == Player.STATE_BUFFERING && exoPlayer.getPlayWhenReady()) {
            long stuckMs = bufferingStartedAtMs > 0L ? (SystemClock.elapsedRealtime() - bufferingStartedAtMs) : 0L;
            if (stuckMs >= 3500L) {
                recoverCurrentPlayback(Math.max(getPositionMs(), lastKnownGoodPosMs), true);
        } else {
            pause();
    }
                    return;
    }
        play();
    }

    public void pause() {
        boolean wasInFlight = recoveryInFlight || trackResolveInFlight;
        cancelRecoveryTimers();
        recoveryInFlight = false;
        trackResolveInFlight = false;
        if (wasInFlight) ++playRequestSeq;
        bufferingStartedAtMs = 0L;
        exoPlayer.pause();
        if (wasInFlight) notifyAllListeners();
    }

    public void play() {
                    cancelRecoveryTimers();
        int state = exoPlayer.getPlaybackState();
        if (state == Player.STATE_IDLE || exoPlayer.getPlayerError() != null) {
            if (currentVideo != null) {
                recoverCurrentPlayback(Math.max(getPositionMs(), lastKnownGoodPosMs), true);
                    return;
    }
    }
        if (state == Player.STATE_ENDED) {
            exoPlayer.seekTo(0L);
    }
        exoPlayer.play();
        if (exoPlayer.getPlaybackState() == Player.STATE_BUFFERING) {
                    armBufferingWatchdog(getPositionMs());
    }
    }

    public boolean isPlaying() {
        return exoPlayer.isPlaying();
    }

    public boolean isBuffering() {
        return exoPlayer.getPlaybackState() == Player.STATE_BUFFERING
                || recoveryInFlight
                || trackResolveInFlight;
    }

    public int getPlaybackState() {
        return exoPlayer.getPlaybackState();
    }

    public void seekBy(long deltaMs) {
        long dur = getDurationMs();
        long target = getPositionMs() + deltaMs;
        if (dur > 0) target = Math.min(dur, target);
        exoPlayer.seekTo(Math.max(0L, target));
                notifyServiceSync();
    }

    public void seekTo(long posMs) {
        exoPlayer.seekTo(Math.max(0L, posMs));
                notifyServiceSync();
    }

    public long getPositionMs() {
        return Math.max(0L, exoPlayer.getCurrentPosition());
    }

    public long getDurationMs() {
        long d = exoPlayer.getDuration();
        return d > 0 ? d : (currentVideo != null ? currentVideo.durationSec * 1000L : 0L);
    }

    public long getBufferedMs() {
        return Math.max(0L, exoPlayer.getBufferedPosition());
    }

    public void setSpeed(float speed) {
        this.playbackSpeed = speed;
        exoPlayer.setPlaybackParameters(new PlaybackParameters(speed));
            notifyAllListeners();
    }

    public float getSpeed() {
        return playbackSpeed;
    }

    public void setLoopVideo(boolean loop) {
        this.loopVideo = loop;
        exoPlayer.setRepeatMode(loop ? Player.REPEAT_MODE_ONE : Player.REPEAT_MODE_OFF);
    }

    public boolean isLoopVideo() {
        return loopVideo;
    }

    public static final int REPEAT_OFF = 0;
    public static final int REPEAT_ALL = 1;
    public static final int REPEAT_ONE = 2;

    private boolean musicSession = false;
    private int musicRepeatMode = REPEAT_OFF;
    private boolean musicShuffleActive = false;
    private TrackPreparingListener trackPreparingListener;
    private static final long PRE_RESOLVE_TTL_MS = 6 * 60 * 1000L;
    private final Map<String, CachedStream> preResolvedCache = new HashMap<>();
    private final Set<String> preResolvingIds = new HashSet<>();
    private volatile int playRequestSeq = 0;
    private volatile boolean radioTopUpInFlight = false;
    private String activeQueueCategory = "";
    private String activeQueueCategoryPlaylistId = "";
    private String activeQueueCategoryParams = "";
    private String activeQueueSeedArtist = "";

    public void setActiveQueueCategory(String category, String playlistId, String params, String seedArtist) {
        this.activeQueueCategory = category != null ? category : "";
        this.activeQueueCategoryPlaylistId = playlistId != null ? playlistId : "";
        this.activeQueueCategoryParams = params != null ? params : "";
        this.activeQueueSeedArtist = seedArtist != null ? seedArtist : "";
    }

    public String getActiveQueueCategory() {
        return activeQueueCategory;
    }

/**
     * Plays a song from a Related category and replaces the Up Next queue with that
     * exact category's full list (wrapping earlier tracks after the end so all 50+ stay queued).
 */
    public void playCategoryQueue(MusicModels.Track clicked, List<MusicModels.Track> categoryTracks,
                                  int clickedIndex, String categoryTitle,
                                  String chipPlaylistId, String chipParams, String seedArtist) {
        if (clicked == null || clicked.videoId == null || clicked.videoId.isEmpty()) return;
        setMusicSession(true);
        setActiveQueueCategory(categoryTitle, chipPlaylistId, chipParams, seedArtist);
        List<KaiTubeModels.VideoItem> full = new ArrayList<>();
        int activeIdx = 0;
        if (categoryTracks != null && !categoryTracks.isEmpty()) {
            Set<String> seenIds = new HashSet<>();
            for (int i = 0; i < categoryTracks.size(); i++) {
                MusicModels.Track t = categoryTracks.get(i);
            if (t == null || t.videoId == null || t.videoId.isEmpty()) continue;
                if (!seenIds.add(t.videoId)) continue;
                if (t.videoId.equals(clicked.videoId)) activeIdx = full.size();
                full.add(t.toVideoItem());
    }
            if (!seenIds.contains(clicked.videoId)) {
                full.add(0, clicked.toVideoItem());
                activeIdx = 0;
    }
        } else {
            full.add(clicked.toVideoItem());
                activeIdx = 0;
    }
        setQueueWithCurrent(full, activeIdx);
        if (!ThemeManager.isIncognito(appCtx)) {
            KaiTubeDb.get(appCtx).recordMusicPlay(clicked);
    }
        transitionToTrackInstant(clicked.toVideoItem(), false);
    }

/**
     * Replaces the Up Next queue with a Related category's track list WITHOUT
     * interrupting the currently playing song. Once the current song ends,
     * playback continues seamlessly into the new category list.
 */
    public void replaceUpNextWithCategory(List<MusicModels.Track> categoryTracks,
                                          String categoryTitle, String chipPlaylistId,
                                          String chipParams, String seedArtist) {
        if (categoryTracks == null || categoryTracks.isEmpty()) return;
        setActiveQueueCategory(categoryTitle, chipPlaylistId, chipParams, seedArtist);
        ensureCurrentInQueue();
        trimUpcomingAfterCurrent();
        String playingId = (currentVideo != null && currentVideo.id != null) ? currentVideo.id : "";
        for (MusicModels.Track t : categoryTracks) {
            if (t == null || t.videoId == null || t.videoId.isEmpty()) continue;
            if (!playingId.isEmpty() && playingId.equals(t.videoId)) continue;
                    enqueue(t.toVideoItem());
    }
        preResolveUpcomingQueue();
            notifyAllListeners();
    }

    private static final class CachedStream {
        final KaiTubeModels.StreamDetails details;
        final long cachedAt;
        CachedStream(KaiTubeModels.StreamDetails d) {
            this.details = d;
            this.cachedAt = System.currentTimeMillis();
    }
    }

    public void setTrackPreparingListener(TrackPreparingListener l) {
        this.trackPreparingListener = l;
    }

    public void clearTrackPreparingListener(TrackPreparingListener l) {
        if (this.trackPreparingListener == l) {
            this.trackPreparingListener = null;
        }
    }

    public void preResolveUpcomingQueue() {
        if (musicSession && !MusicSettingsActivity.prefs(appCtx).getBoolean(MusicSettingsActivity.KEY_PRECACHE_NEXT, true)) return;
        List<KaiTubeModels.VideoItem> upcoming = getQueue();
        if (upcoming.isEmpty()) return;
        // Anti-bot-wall guard: pre-cache only the immediate next track (1 request instead of 3 simultaneous bursts)
        int limit = Math.min(1, upcoming.size());
        long now = System.currentTimeMillis();
        for (int i = 0; i < limit; i++) {
            final KaiTubeModels.VideoItem item = upcoming.get(i);
            if (item == null || item.id == null || item.id.isEmpty() || item.url == null || item.url.isEmpty()) {
                continue;
    }
            final boolean warmMedia = (i == 0);
            synchronized (preResolvedCache) {
                CachedStream existing = preResolvedCache.get(item.id);
                if (existing != null && (now - existing.cachedAt) < PRE_RESOLVE_TTL_MS) {
                continue;
    }
                if (preResolvingIds.contains(item.id)) continue;
                preResolvingIds.add(item.id);
    }
            YouTubeRepository.Callback<KaiTubeModels.StreamDetails> preCb = new YouTubeRepository.Callback<KaiTubeModels.StreamDetails>() {
        @Override
                        public void onSuccess(KaiTubeModels.StreamDetails result) {
            synchronized (preResolvedCache) {
                        preResolvingIds.remove(item.id);
                        if (preResolvedCache.size() > 12) preResolvedCache.clear();
                        preResolvedCache.put(item.id, new CachedStream(result));
    }
                    if (warmMedia) {
                        prewarmCachedStream(result);
    }
    }
        @Override
                        public void onError(String message) {
            synchronized (preResolvedCache) {
                        preResolvingIds.remove(item.id);
    }
    }
    };
                    if (musicSession) {
                YouTubeRepository.fetchFastPlaybackStreams(item.url, preCb);
        } else {
                YouTubeRepository.fetchVideoDetails(item.url, preCb);
    }
    }
    }

    /** Immediately cuts outgoing audio and updates currentVideo before opening MusicPlayerActivity
     *  so random song taps never play 1-3s of the old track or flash a false paused state. */
    public void prepareForIncomingTrack(KaiTubeModels.VideoItem target) {
        if (target == null || target.id == null || target.id.isEmpty()) return;
        ++playRequestSeq;
                    cancelRecoveryTimers();
                    recoveryAttemptsForCurrent = 0;
                    recoveryInFlight = false;
        lastKnownGoodPosMs = 0L;
                    bufferingStartedAtMs = 0L;
                    if (musicSession) {
                        flushActiveListenStats();
    }
        if (this.currentVideo != null && this.currentVideo.id != null
                && !this.currentVideo.id.equals(target.id)) {
            playHistoryStack.add(this.currentVideo);
            if (playHistoryStack.size() > 40) playHistoryStack.remove(0);
    }
            try {
            exoPlayer.setPlayWhenReady(false);
            exoPlayer.stop();
        } catch (Throwable ignored) {}
        this.currentVideo = target;
        this.currentDetails = null;
        this.currentFormat = null;
            notifyAllListeners();
    }

    public KaiTubeModels.StreamDetails consumePreResolved(String videoId) {
        if (videoId == null || videoId.isEmpty()) return null;
            synchronized (preResolvedCache) {
            CachedStream c = preResolvedCache.get(videoId);
            if (c != null && (System.currentTimeMillis() - c.cachedAt) < PRE_RESOLVE_TTL_MS) {
                return c.details;
    }
            if (c != null) preResolvedCache.remove(videoId);
    }
        return null;
    }

    private void maybeAutoTopUpMusicRadio() {
        if (!MusicSettingsActivity.prefs(appCtx).getBoolean(MusicSettingsActivity.KEY_INFINITE_RADIO, true)) return;
        int remainingUpcoming = (currentQueueIndex >= 0 && currentQueueIndex < queue.size())
                ? (queue.size() - 1 - currentQueueIndex) : queue.size();
        if (!musicSession || radioTopUpInFlight || remainingUpcoming >= 15) return;
        final String seedId = !queue.isEmpty()
                ? queue.get(queue.size() - 1).id
                : (currentVideo != null ? currentVideo.id : "");
        if (seedId == null || seedId.isEmpty()) return;
        radioTopUpInFlight = true;
        final Set<String> exclude = new HashSet<>();
        if (currentVideo != null && currentVideo.id != null) exclude.add(currentVideo.id);
        for (KaiTubeModels.VideoItem q : queue) {
            if (q != null && q.id != null) exclude.add(q.id);
    }
        for (KaiTubeModels.VideoItem h : playHistoryStack) {
            if (h != null && h.id != null) exclude.add(h.id);
    }
        new Thread(new Runnable() {
        @Override
        public void run() {
            try {
                    final List<MusicModels.Track> more = (activeQueueCategory != null && !activeQueueCategory.isEmpty())
                            ? MusicInnerTubeClient.get(appCtx).fetchCategoryTracks(
                                    seedId, activeQueueSeedArtist, activeQueueCategory,
                                    activeQueueCategoryPlaylistId, activeQueueCategoryParams, exclude, 40)
                            : MusicInnerTubeClient.get(appCtx).fetchDeepRadioUpNext(seedId, exclude, 40);
                    mainHandler.post(new Runnable() {
        @Override
        public void run() {
                            radioTopUpInFlight = false;
                            for (MusicModels.Track t : more) {
                    enqueue(t.toVideoItem());
    }
        preResolveUpcomingQueue();
    }
        });
            } catch (Throwable ignored) {
                            radioTopUpInFlight = false;
    }
    }
        }).start();
    }

    private void transitionToTrackInstant(final KaiTubeModels.VideoItem target) {
        transitionToTrackInstant(target, true);
    }

    /** Instant cutover: stops outgoing track immediately, updates UI in 0ms, plays from RAM cache if ready. */
    private void transitionToTrackInstant(final KaiTubeModels.VideoItem target, boolean recordInFallbackHistory) {
        if (target == null || target.url == null || target.url.isEmpty()) return;
        final int reqSeq = ++playRequestSeq;

        // 0. Flush real wall-clock active listen time into MusicBrainEngine (seek-proof)
                    if (musicSession) {
                        flushActiveListenStats();
    }
        // 1. Only push to fallback stack when outside unified queue (prevents Prev/Next ping-pong!)
        if (recordInFallbackHistory && this.currentVideo != null && this.currentVideo.id != null
                && !this.currentVideo.id.equals(target.id)) {
            playHistoryStack.add(this.currentVideo);
            if (playHistoryStack.size() > 40) playHistoryStack.remove(0);
    }
        try { exoPlayer.pause(); } catch (Throwable ignored) {}
        this.currentVideo = target;
        if (trackPreparingListener != null) {
            trackPreparingListener.onTrackPreparing(target);
    }
            notifyAllListeners();

        // 1.5. Check dedicated Offline Music storage first -> 0ms offline playback!
        if (musicSession && audioOnlyMode && target.id != null) {
            KaiTubeModels.DownloadItem localDl = MusicDownloadManager.get(appCtx)
                    .toLocalDownloadItem(MusicModels.Track.fromVideoItem(target));
            if (localDl != null) {
                playLocalFile(localDl, 0L);
                KaiTubeModels.StreamDetails synth = new KaiTubeModels.StreamDetails();
                synth.video = target;
                if (trackChangeListener != null) trackChangeListener.onTrackChanged(synth);
        preResolveUpcomingQueue();
                maybeAutoTopUpMusicRadio();
                    return;
    }
    }

        // 2. Check pre-resolved RAM cache -> < 200ms instant switch!
        KaiTubeModels.StreamDetails cached = consumePreResolved(target.id);
        if (cached != null) {
            KaiTubeModels.StreamFormat fmt = pickBestFormat(cached, ThemeManager.defaultQuality(appCtx));
            playStream(cached, fmt, 0L);
            if (trackChangeListener != null) trackChangeListener.onTrackChanged(cached);
        preResolveUpcomingQueue();
                maybeAutoTopUpMusicRadio();
                    return;
    }

        // 3. Fallback fast network resolve (cancels if user skips again; keeps buffering UI active)
        trackResolveInFlight = true;
        notifyAllListeners();
        YouTubeRepository.fetchVideoDetails(target.url, new YouTubeRepository.Callback<KaiTubeModels.StreamDetails>() {
            @Override
            public void onSuccess(KaiTubeModels.StreamDetails result) {
                if (reqSeq != playRequestSeq) return;
                trackResolveInFlight = false;
                KaiTubeModels.StreamFormat fmt = pickBestFormat(result, ThemeManager.defaultQuality(appCtx));
                playStream(result, fmt, 0L);
                if (trackChangeListener != null) trackChangeListener.onTrackChanged(result);
                preResolveUpcomingQueue();
                maybeAutoTopUpMusicRadio();
            }
            @Override
            public void onError(String message) {
                if (reqSeq != playRequestSeq) return;
                trackResolveInFlight = false;
                notifyAllListeners();
            }
        });
    }

    public void setMusicSession(boolean music) {
        boolean changed = (this.musicSession != music);
        this.musicSession = music;
        if (changed) {
            queue.clear();
            currentQueueIndex = -1;
            playHistoryStack.clear();
            if (!music) {
                audioOnlyMode = false;
                MusicEqualizerManager.get(appCtx).release();
                if (exoPlayer != null) {
                    exoPlayer.setPlaybackParameters(new PlaybackParameters(playbackSpeed));
                    exoPlayer.setRepeatMode(loopVideo ? Player.REPEAT_MODE_ONE : Player.REPEAT_MODE_OFF);
    }
            } else if (exoPlayer != null) {
                exoPlayer.setPlaybackParameters(new PlaybackParameters(1.0f));
                exoPlayer.setRepeatMode(musicRepeatMode == REPEAT_ONE
                ? Player.REPEAT_MODE_ONE : Player.REPEAT_MODE_OFF);
    }
    }
    }

    public boolean isMusicSession() {
        return musicSession;
    }

    public int getMusicRepeatMode() {
        return musicRepeatMode;
    }

    public void cycleMusicRepeatMode() {
        musicRepeatMode = (musicRepeatMode + 1) % 3;
        if (exoPlayer != null && musicSession) {
                exoPlayer.setRepeatMode(musicRepeatMode == REPEAT_ONE
                ? Player.REPEAT_MODE_ONE : Player.REPEAT_MODE_OFF);
    }
            notifyAllListeners();
    }

    public boolean isMusicShuffleActive() {
        return musicShuffleActive;
    }

    public void toggleMusicShuffle() {
        musicShuffleActive = !musicShuffleActive;
        if (musicShuffleActive) {
            shuffleQueue();
    }
            notifyAllListeners();
    }

    public int getAudioSessionId() {
            try {
            return exoPlayer != null ? exoPlayer.getAudioSessionId() : 0;
            } catch (Throwable ignored) {
            return 0;
    }
    }

    /** Plays any track in the full unified queue (past, current, or upcoming) without deleting history. */
    public boolean playFullQueueIndex(int index) {
        if (index < 0 || index >= queue.size()) return false;
        if (index == currentQueueIndex) {
            seekTo(0L);
        return true;
    }
        final KaiTubeModels.VideoItem target = queue.get(index);
        if (target == null || target.url == null || target.url.isEmpty()) return false;
        currentQueueIndex = index;
        transitionToTrackInstant(target, false);
        return true;
    }

    /** Backward-compatible index into upcoming getQueue() slice. */
    public boolean playQueueIndex(int upcomingIndex) {
        int fullIdx = (currentQueueIndex >= 0 ? (currentQueueIndex + 1) : 0) + upcomingIndex;
        return playFullQueueIndex(fullIdx);
    }

    /** Updates audioOnly flag without re-preparing the outgoing stream (prevents 1s pause stutter). */
    public void setAudioOnlyFlagOnly(boolean audioOnly) {
        this.audioOnlyMode = audioOnly;
    }

    public void setAudioOnlyMode(boolean audioOnly) {
        if (this.audioOnlyMode == audioOnly) return;
        this.audioOnlyMode = audioOnly;
        if (currentDetails != null && currentFormat != null) {
            playStream(currentDetails, currentFormat, getPositionMs());
    }
    }

    public boolean isAudioOnlyMode() {
        return audioOnlyMode;
    }

    public void setSleepTimerMinutes(int minutes) {
        mainHandler.removeCallbacks(sleepStopRunnable);
        if (minutes > 0) {
            mainHandler.postDelayed(sleepStopRunnable, minutes * 60_000L);
    }
    }

    public KaiTubeModels.VideoItem getCurrentVideo() {
        return currentVideo;
    }

    /** Syncs richer merged YTM multi-artist & square artwork metadata into PlayerEngine & PlaybackService. */
    public void updateCurrentVideoMetadata(KaiTubeModels.VideoItem merged) {
        if (merged == null || merged.id == null || merged.id.isEmpty()) return;
        if (this.currentVideo != null && merged.id.equals(this.currentVideo.id)) {
            this.currentVideo = merged;
            if (currentQueueIndex >= 0 && currentQueueIndex < queue.size()) {
                KaiTubeModels.VideoItem at = queue.get(currentQueueIndex);
                if (at != null && merged.id.equals(at.id)) {
                    queue.set(currentQueueIndex, merged);
    }
    }
                notifyServiceSync();
    }
    }

    public KaiTubeModels.StreamDetails getCurrentDetails() {
        return currentDetails;
    }

    public KaiTubeModels.StreamFormat getCurrentFormat() {
        return currentFormat;
    }

    /** Initializes the unified queue with all context tracks and sets the active playing index. */
    public void setQueueWithCurrent(List<KaiTubeModels.VideoItem> items, int activeIndex) {
            queue.clear();
        if (items != null) {
            Set<String> seen = new HashSet<>();
            for (int i = 0; i < items.size(); i++) {
                KaiTubeModels.VideoItem it = items.get(i);
                if (it == null || it.id == null || it.id.isEmpty()) continue;
                if (!seen.add(it.id)) continue;
                queue.add(it);
    }
    }
        if (queue.isEmpty()) {
            currentQueueIndex = -1;
        } else {
            currentQueueIndex = Math.max(0, Math.min(activeIndex, queue.size() - 1));
    }
    }

    private void ensureCurrentInQueue() {
        if (currentVideo == null || currentVideo.id == null || currentVideo.id.isEmpty()) return;
            if (currentQueueIndex >= 0 && currentQueueIndex < queue.size()) {
                KaiTubeModels.VideoItem at = queue.get(currentQueueIndex);
            if (at != null && currentVideo.id.equals(at.id)) return;
    }
        for (int i = 0; i < queue.size(); i++) {
            if (queue.get(i) != null && currentVideo.id.equals(queue.get(i).id)) {
                currentQueueIndex = i;
                    return;
    }
    }
        queue.add(currentVideo);
        currentQueueIndex = queue.size() - 1;
    }

    private void trimUpcomingAfterCurrent() {
        if (currentQueueIndex < 0) {
            queue.clear();
                    return;
    }
        while (queue.size() > currentQueueIndex + 1) {
            queue.remove(queue.size() - 1);
    }
    }

    public void enqueue(KaiTubeModels.VideoItem item) {
        if (item == null || item.id == null || item.id.isEmpty()) return;
        for (KaiTubeModels.VideoItem q : queue) {
            if (q != null && item.id.equals(q.id)) return;
    }
        queue.add(item);
    }

    /** Replaces ONLY upcoming tracks after currentQueueIndex, preserving all played history + current song. */
    public void replaceUpcomingRadioQueue(List<KaiTubeModels.VideoItem> items, String seedVideoId) {
        ensureCurrentInQueue();
        trimUpcomingAfterCurrent();
        if (items != null) {
            for (KaiTubeModels.VideoItem it : items) {
                if (it == null || it.id == null || it.id.isEmpty()) continue;
                if (seedVideoId != null && seedVideoId.equals(it.id)) continue;
                enqueue(it);
    }
    }
        preResolveUpcomingQueue();
            notifyAllListeners();
    }

    /** Returns the immediately previous track (for 0ms Prev artwork prefetch). */
    public KaiTubeModels.VideoItem peekPreviousTrack() {
        if (currentQueueIndex > 0 && currentQueueIndex - 1 < queue.size()) {
            return queue.get(currentQueueIndex - 1);
    }
        if (playHistoryStack.isEmpty()) return null;
        return playHistoryStack.get(playHistoryStack.size() - 1);
    }

    /** Full unified queue (played history + currently playing + upcoming). */
    public List<KaiTubeModels.VideoItem> getFullQueue() {
        return new ArrayList<>(queue);
    }

    public int getCurrentQueueIndex() {
        return currentQueueIndex;
    }

    /** Upcoming tracks slice after currentQueueIndex (keeps prefetch, card-stack peek, and radio top-up aligned). */
    public List<KaiTubeModels.VideoItem> getQueue() {
            if (currentQueueIndex >= 0 && currentQueueIndex < queue.size()) {
            if (currentQueueIndex + 1 >= queue.size()) {
                return new ArrayList<>();
    }
            return new ArrayList<>(queue.subList(currentQueueIndex + 1, queue.size()));
    }
        return new ArrayList<>(queue);
    }

    /** Shuffles ONLY upcoming tracks so played history & currently playing song never shift. */
    public void shuffleQueue() {
        int start = (currentQueueIndex >= 0) ? (currentQueueIndex + 1) : 0;
        if (start < queue.size() - 1) {
            Collections.shuffle(queue.subList(start, queue.size()));
    }
    }

    public void clearQueue() {
            queue.clear();
            currentQueueIndex = -1;
    }

    public boolean playPrevious() {
        if (getPositionMs() > 3500L) {
            seekTo(0L);
        return true;
    }
        if (currentQueueIndex > 0 && currentQueueIndex - 1 < queue.size()) {
            currentQueueIndex--;
            final KaiTubeModels.VideoItem prev = queue.get(currentQueueIndex);
            transitionToTrackInstant(prev, false);
        return true;
    }
        if (!playHistoryStack.isEmpty()) {
        final KaiTubeModels.VideoItem prev = playHistoryStack.remove(playHistoryStack.size() - 1);
            transitionToTrackInstant(prev, false);
        return true;
    }
            seekTo(0L);
        return true;
    }

    public boolean playNextInQueue() {
        // 1. Unified indexed queue advance (never deletes played songs!)
        if (currentQueueIndex >= 0 && currentQueueIndex + 1 < queue.size()) {
            currentQueueIndex++;
            KaiTubeModels.VideoItem candidate = queue.get(currentQueueIndex);
            transitionToTrackInstant(candidate, false);
        return true;
    }
        // 2. Legacy enqueue-only queue (e.g. Video mode where currentQueueIndex was -1)
        if (currentQueueIndex < 0 && !queue.isEmpty()) {
            if (currentVideo != null && currentVideo.id != null && !currentVideo.id.isEmpty()) {
                boolean alreadyAt0 = queue.get(0) != null && currentVideo.id.equals(queue.get(0).id);
                if (!alreadyAt0) {
                    queue.add(0, currentVideo);
    }
                currentQueueIndex = 0;
                if (currentQueueIndex + 1 < queue.size()) {
                    currentQueueIndex = 1;
                    transitionToTrackInstant(queue.get(currentQueueIndex), false);
        return true;
    }
        } else {
                currentQueueIndex = 0;
                transitionToTrackInstant(queue.get(0), false);
        return true;
    }
    }
        // 3. Repeat All wrap-around in Music session
        if (musicSession && musicRepeatMode == REPEAT_ALL && !queue.isEmpty()) {
                currentQueueIndex = 0;
                transitionToTrackInstant(queue.get(0), false);
        return true;
    }
        // 4. Fallback to Video related stream
        KaiTubeModels.VideoItem candidate = null;
        if (currentDetails != null && currentDetails.related != null && !currentDetails.related.isEmpty()) {
            for (KaiTubeModels.VideoItem rel : currentDetails.related) {
                if (rel == null || rel.url == null || rel.url.isEmpty()) continue;
                if (currentVideo != null && rel.id.equals(currentVideo.id)) continue;
                boolean alreadyPlayed = false;
                for (KaiTubeModels.VideoItem h : queue) {
                    if (h != null && rel.id.equals(h.id)) {
                        alreadyPlayed = true;
                    break;
    }
    }
                if (!alreadyPlayed) {
        for (KaiTubeModels.VideoItem h : playHistoryStack) {
                    if (h != null && rel.id.equals(h.id)) {
                        alreadyPlayed = true;
                    break;
    }
    }
    }
                if (!alreadyPlayed) {
                    candidate = rel;
                    break;
    }
    }
            if (candidate == null) {
            for (KaiTubeModels.VideoItem rel : currentDetails.related) {
                    if (rel != null && rel.url != null && !rel.url.isEmpty()
                            && (currentVideo == null || !rel.id.equals(currentVideo.id))) {
                    candidate = rel;
                    break;
    }
    }
    }
    }
        if (candidate == null) return false;
        ensureCurrentInQueue();
        queue.add(candidate);
        currentQueueIndex = queue.size() - 1;
            transitionToTrackInstant(candidate, false);
        return true;
    }

    public void saveProgress() {
        if (currentVideo != null && !ThemeManager.isIncognito(appCtx)) {
                    if (musicSession) {
                KaiTubeDb.get(appCtx).recordMusicPlay(MusicModels.Track.fromVideoItem(currentVideo));
        } else {
                KaiTubeDb.get(appCtx).recordHistory(currentVideo, getPositionMs());
    }
    }
    }

    private void onPlaybackActiveChanged(boolean isPlaying) {
        long now = android.os.SystemClock.elapsedRealtime();
        if (isPlaying && musicSession && currentVideo != null && currentVideo.id != null) {
            if (activeListenTrackId != null && !activeListenTrackId.equals(currentVideo.id)) {
                        flushActiveListenStats();
    }
            if (activeListenTrackId == null) {
                activeListenTrackId = currentVideo.id;
                activeListenArtist = currentVideo.channelName;
                activeListenTitle = currentVideo.title;
                activeListenDurationMs = getDurationMs();
                activeListenedAccumMs = 0L;
            } else if (activeListenDurationMs <= 0L) {
                activeListenDurationMs = getDurationMs();
    }
            if (activePlaySegmentStartMs == 0L) {
                activePlaySegmentStartMs = now;
    }
        } else if (!isPlaying && activePlaySegmentStartMs > 0L) {
            long delta = now - activePlaySegmentStartMs;
            if (delta > 0L && delta < 3_600_000L) {
                activeListenedAccumMs += delta;
    }
            activePlaySegmentStartMs = 0L;
    }
    }

    private void flushActiveListenStats() {
        long now = android.os.SystemClock.elapsedRealtime();
        if (activePlaySegmentStartMs > 0L) {
            long delta = now - activePlaySegmentStartMs;
            if (delta > 0L && delta < 3_600_000L) {
                activeListenedAccumMs += delta;
    }
            activePlaySegmentStartMs = 0L;
    }
        if (activeListenTrackId != null && activeListenedAccumMs >= 3000L) {
            long dur = activeListenDurationMs > 0L ? activeListenDurationMs : getDurationMs();
            MusicBrainEngine.get(appCtx).recordListenOutcome(activeListenArtist, activeListenTitle, activeListenTrackId, activeListenedAccumMs, dur);
    }
                activeListenedAccumMs = 0L;
        activeListenTrackId = null;
        activeListenArtist = null;
        activeListenTitle = null;
        activeListenDurationMs = 0L;
    }

    public void stopAndClear() {
                    if (musicSession) {
                        flushActiveListenStats();
    }
        saveProgress();
        serviceSyncListener = null;
        musicSession = false;
        audioOnlyMode = false;
                MusicEqualizerManager.get(appCtx).release();
        currentVideo = null;
        currentDetails = null;
        currentFormat = null;
            exoPlayer.stop();
        exoPlayer.clearMediaItems();
        appCtx.stopService(new Intent(appCtx, PlaybackService.class));
        if (listener != null) listener.onPlaybackChanged();
    }

    private void startBgServiceIfAllowed() {
        if (!ThemeManager.isBgPlay(appCtx)) return;
        Intent i = new Intent(appCtx, PlaybackService.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            appCtx.startForegroundService(i);
        } else {
            appCtx.startService(i);
    }
    }

/**
     * Port of KaiTube's YouTubeHttpDataSource:
     * Extends BaseDataSource so ExoPlayer's BandwidthMeter & LoadControl receive accurate byte telemetry.
     * Uses standard HTTP Range header + &rn=N request sequence counter (never conflicting &range=/Origin headers).
 */
    private static final class YouTubeHttpDataSource extends BaseDataSource {
        private static final String USER_AGENT = OkHttpDownloader.MOBILE_USER_AGENT;
        private static final String VISIONOS_USER_AGENT =
                "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Safari/605.1.15";
        private static final String IOS_USER_AGENT =
                "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)";
        private static final String ANDROID_VR_USER_AGENT =
                "com.google.android.apps.youtube.vr.oculus/1.65.10 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip";
        private static final AtomicInteger RN_COUNTER = new AtomicInteger(1);

        private final OkHttpClient client;
        private DataSpec dataSpec;
        private Response response;
        private InputStream inputStream;
        private boolean opened = false;
        private long bytesRemaining = 0L;

        YouTubeHttpDataSource(OkHttpClient client) {
            super(true);
            this.client = client;
    }

        @Override
        public long open(DataSpec dataSpec) throws IOException {
            this.dataSpec = dataSpec;
            transferInitializing(dataSpec);

            String targetUrl = dataSpec.uri.toString();
            if (targetUrl.contains("googlevideo.com") && !targetUrl.contains("&rn=") && !targetUrl.contains("?rn=")) {
                int count = RN_COUNTER.getAndIncrement();
                targetUrl = targetUrl.contains("?") ? (targetUrl + "&rn=" + count) : (targetUrl + "?rn=" + count);
    }

            boolean isVisionOsUrl = targetUrl.contains("c=VISIONOS");
            boolean isIosUrl = !isVisionOsUrl && (targetUrl.contains("c=IOS") || targetUrl.contains("manifest.googlevideo.com"));
            boolean isVrUrl = !isVisionOsUrl && targetUrl.contains("c=ANDROID_VR");
            String effectiveUa = isVisionOsUrl ? VISIONOS_USER_AGENT
                    : (isIosUrl ? IOS_USER_AGENT : (isVrUrl ? ANDROID_VR_USER_AGENT : USER_AGENT));
            Request.Builder rb = new Request.Builder()
                    .url(targetUrl)
                    .header("User-Agent", effectiveUa)
                    .header("Accept-Language", "en-US,en;q=0.9");
            if (isVisionOsUrl) {
                rb.header("Origin", "https://www.youtube.com");
                rb.header("Referer", "https://www.youtube.com/");
            } else if (!isIosUrl && !isVrUrl && (targetUrl.contains("youtube.com") || targetUrl.contains("googlevideo.com"))) {
                rb.header("Cookie", OkHttpDownloader.CONSENT_COOKIE);
    }

            String rangeHeader = buildRangeHeader(dataSpec.position, dataSpec.length);
            if (rangeHeader != null) {
                rb.header("Range", rangeHeader);
    }

            try {
                Response callResp = client.newCall(rb.build()).execute();
                this.response = callResp;

                if (!callResp.isSuccessful() || callResp.body() == null) {
                    int code = callResp.code();
                    String msg = callResp.message();
                    Map<String, List<String>> respHeaders = callResp.headers().toMultimap();
                    byte[] errBody = new byte[0];
            try {
                        if (callResp.body() != null) errBody = callResp.body().bytes();
            } catch (Throwable ignored) {
    }
                    closeQuietly();
                    throw new HttpDataSource.InvalidResponseCodeException(
                            code, msg, null, respHeaders, dataSpec, errBody);
    }

                ResponseBody body = callResp.body();
                this.inputStream = body.byteStream();
                long contentLength = body.contentLength();

                if (callResp.code() == 206 && dataSpec.length != C.LENGTH_UNSET) {
                    bytesRemaining = (contentLength != -1L) ? Math.min(contentLength, dataSpec.length) : dataSpec.length;
                } else if (contentLength != -1L) {
                    bytesRemaining = contentLength;
        } else {
                    bytesRemaining = C.LENGTH_UNSET;
    }

                opened = true;
                transferStarted(dataSpec);
                return bytesRemaining;
            } catch (HttpDataSource.HttpDataSourceException e) {
                throw e;
            } catch (IOException e) {
                throw new HttpDataSource.HttpDataSourceException(
                        e, dataSpec, PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
                        HttpDataSource.HttpDataSourceException.TYPE_OPEN);
    }
    }

        private static String buildRangeHeader(long position, long length) {
            if (position == 0L && length == C.LENGTH_UNSET) return null;
            if (length != C.LENGTH_UNSET) {
                return "bytes=" + position + "-" + (position + length - 1L);
    }
            return "bytes=" + position + "-";
    }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            if (length == 0) return 0;
            if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT;

            int bytesToRead = (bytesRemaining == C.LENGTH_UNSET)
                    ? length : (int) Math.min(length, bytesRemaining);

            try {
                int read = inputStream != null ? inputStream.read(buffer, offset, bytesToRead) : -1;
                if (read == -1) {
                    if (bytesRemaining != C.LENGTH_UNSET && bytesRemaining != 0L) {
                        throw new IOException("Unexpected end of stream");
    }
                    return C.RESULT_END_OF_INPUT;
    }
                if (bytesRemaining != C.LENGTH_UNSET) {
                    bytesRemaining -= read;
    }
                bytesTransferred(read);
                return read;
            } catch (IOException e) {
                throw new HttpDataSource.HttpDataSourceException(
                        e, dataSpec, PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
                        HttpDataSource.HttpDataSourceException.TYPE_READ);
    }
    }

        @Override
        public Uri getUri() {
            return dataSpec != null ? dataSpec.uri : null;
    }

        @Override
        public Map<String, List<String>> getResponseHeaders() {
            return response != null ? response.headers().toMultimap() : Collections.<String, List<String>>emptyMap();
    }

        @Override
        public void close() {
                    closeQuietly();
            if (opened) {
                opened = false;
                transferEnded();
    }
    }

        private void closeQuietly() {
            try {
                if (inputStream != null) inputStream.close();
            } catch (Throwable ignored) {
    }
            try {
                if (response != null) response.close();
            } catch (Throwable ignored) {
    }
            inputStream = null;
            response = null;
    }
    }

/**
     * Port of KaiTube's SABRDataSource:
     * Splits open-ended or large googlevideo.com requests into 2MB bounded byte-range chunks
     * with automatic retry and HTTP 416 EOF handling — completely eliminates 2-3s CDN throttle stalls!
 */
    private static final class SabrChunkDataSource implements DataSource {
        private static final long INITIAL_CHUNK_SIZE = 1L * 1024L * 1024L;   // 1 MB first chunk for instant TTFB + ~60s audio
        private static final long SUSTAINED_CHUNK_SIZE = 4L * 1024L * 1024L; // 4 MB sustained chunks (zero 8MB CDN drops, fast 4K)
        private static final int MAX_RETRIES = 2;

        private final DataSource upstream;
        private DataSpec originalDataSpec;
        private boolean isChunked = false;
        private int chunkIndex = 0;
        private long currentPosition = 0L;
        private long bytesRemainingInOriginal = C.LENGTH_UNSET;
        private long currentChunkRemaining = 0L;
        private boolean reachedEof = false;
        private boolean opened = false;

        SabrChunkDataSource(DataSource upstream) {
            this.upstream = upstream;
    }

        @Override
        public void addTransferListener(TransferListener transferListener) {
            upstream.addTransferListener(transferListener);
    }

        @Override
        public long open(DataSpec dataSpec) throws IOException {
            originalDataSpec = dataSpec;
            currentPosition = dataSpec.position;
            bytesRemainingInOriginal = dataSpec.length;
            reachedEof = false;

            String scheme = dataSpec.uri != null ? dataSpec.uri.getScheme() : "";
            String host = dataSpec.uri != null ? dataSpec.uri.getHost() : "";
            boolean isNetworkStream = ("http".equals(scheme) || "https".equals(scheme))
                    && host != null && host.contains("googlevideo.com");

            chunkIndex = 0;
            isChunked = isNetworkStream
                    && (dataSpec.length == C.LENGTH_UNSET || dataSpec.length > INITIAL_CHUNK_SIZE);
                opened = true;

            if (isChunked) {
                openNextChunkWithRetry();
                return dataSpec.length != C.LENGTH_UNSET ? dataSpec.length : C.LENGTH_UNSET;
    }
            return upstream.open(dataSpec);
    }

        private void openNextChunkWithRetry() throws IOException {
            if (originalDataSpec == null) return;
            int attempts = 0;
            IOException lastException = null;

            long activeChunkSize = (chunkIndex == 0) ? INITIAL_CHUNK_SIZE : SUSTAINED_CHUNK_SIZE;
            long requestLength = (bytesRemainingInOriginal != C.LENGTH_UNSET)
                    ? Math.min(activeChunkSize, bytesRemainingInOriginal) : activeChunkSize;

            DataSpec chunkSpec = originalDataSpec.buildUpon()
                    .setPosition(currentPosition)
                    .setLength(requestLength)
                    .build();

            while (attempts <= MAX_RETRIES) {
            try {
                    long chunkBytes = upstream.open(chunkSpec);
                    currentChunkRemaining = (chunkBytes != C.LENGTH_UNSET) ? chunkBytes : requestLength;
                    if (chunkBytes != C.LENGTH_UNSET && chunkBytes < requestLength) {
                        reachedEof = true;
    }
                    chunkIndex++;
                    return;
            } catch (IOException e) {
                    HttpDataSource.InvalidResponseCodeException invalidResp = null;
                    if (e instanceof HttpDataSource.InvalidResponseCodeException) {
                        invalidResp = (HttpDataSource.InvalidResponseCodeException) e;
                    } else if (e.getCause() instanceof HttpDataSource.InvalidResponseCodeException) {
                        invalidResp = (HttpDataSource.InvalidResponseCodeException) e.getCause();
    }
                    if (invalidResp != null && invalidResp.responseCode == 416) {
                        reachedEof = true;
                        currentChunkRemaining = 0L;
                        return;
                    }
                    if (invalidResp != null && (invalidResp.responseCode == 403
                            || invalidResp.responseCode == 404
                            || invalidResp.responseCode == 410)) {
                        // Fail fast on expired/blocked URL so PlayerEngine immediately fetches a fresh URL
                        throw e;
                    }
                    lastException = e;
                    attempts++;
                    if (attempts <= MAX_RETRIES) {
                        try {
                            upstream.close();
                        } catch (Throwable ignored) {}
                        try {
                            Thread.sleep(250L * attempts);
                        } catch (InterruptedException ie) {
                            Thread.currentThread().interrupt();
                            throw e;
                        }
                    }
    }
    }
            throw lastException != null ? lastException : new IOException("Failed to open chunk at " + currentPosition);
    }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            if (!opened) return C.RESULT_END_OF_INPUT;
            if (length == 0) return 0;
            if (!isChunked) {
                return upstream.read(buffer, offset, length);
    }
            if (bytesRemainingInOriginal == 0L || (reachedEof && currentChunkRemaining == 0L)) {
                    return C.RESULT_END_OF_INPUT;
    }

            int readLength = (currentChunkRemaining > 0L)
                    ? (int) Math.min(length, currentChunkRemaining) : length;
            int bytesRead = upstream.read(buffer, offset, readLength);

            if (bytesRead == C.RESULT_END_OF_INPUT || bytesRead == 0) {
                if (reachedEof) return C.RESULT_END_OF_INPUT;
                if (bytesRemainingInOriginal == C.LENGTH_UNSET || bytesRemainingInOriginal > 0L) {
            try {
                            upstream.close();
            } catch (Throwable ignored) {
    }
                openNextChunkWithRetry();
                    if (reachedEof && currentChunkRemaining == 0L) {
                    return C.RESULT_END_OF_INPUT;
    }
                    int nextReadLen = (currentChunkRemaining > 0L)
                    ? (int) Math.min(length, currentChunkRemaining) : length;
                    bytesRead = upstream.read(buffer, offset, nextReadLen);
        } else {
                    return C.RESULT_END_OF_INPUT;
    }
    }

            if (bytesRead > 0) {
                currentPosition += bytesRead;
                if (currentChunkRemaining != C.LENGTH_UNSET && currentChunkRemaining > 0L) {
                    currentChunkRemaining -= bytesRead;
    }
                if (bytesRemainingInOriginal != C.LENGTH_UNSET) {
                    bytesRemainingInOriginal = Math.max(0L, bytesRemainingInOriginal - bytesRead);
    }
    }
            return bytesRead;
    }

        @Override
        public Uri getUri() {
            Uri u = upstream.getUri();
            return u != null ? u : (originalDataSpec != null ? originalDataSpec.uri : null);
    }

        @Override
        public Map<String, List<String>> getResponseHeaders() {
            return upstream.getResponseHeaders();
    }

        @Override
        public void close() throws IOException {
            if (opened) {
                opened = false;
                            upstream.close();
    }
    }
    }
    }
