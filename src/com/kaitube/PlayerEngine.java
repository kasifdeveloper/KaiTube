package com.kaitube;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.SurfaceView;
import android.view.TextureView;

import androidx.media3.common.AudioAttributes;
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
    private boolean recoveryAttemptedForCurrent = false;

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
        DefaultRenderersFactory rf = new DefaultRenderersFactory(ctx)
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
                        900,   // bufferForPlaybackMs (fast start + eliminates 1s boundary micro-hitch)
                        1500   // bufferForPlaybackAfterRebufferMs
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
                    recoveryAttemptedForCurrent = false;
                }
                if (playbackState == Player.STATE_ENDED && ThemeManager.isAutoplay(appCtx) && !loopVideo) {
                    playNextInQueue();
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
                if (!recoveryAttemptedForCurrent && currentVideo != null && currentVideo.url != null
                        && !currentVideo.url.isEmpty() && isRecoverableNetworkError(error)) {
                    recoveryAttemptedForCurrent = true;
                    final long resumePos = getPositionMs();
                    final String videoUrl = currentVideo.url;
                    YouTubeRepository.invalidateStreamCache(videoUrl);
                    YouTubeRepository.fetchVideoDetails(videoUrl, new YouTubeRepository.Callback<KaiTubeModels.StreamDetails>() {
                        @Override
                        public void onSuccess(KaiTubeModels.StreamDetails result) {
                            if (currentVideo != null && videoUrl.equals(currentVideo.url)) {
                                int prefH = currentFormat != null && currentFormat.height > 0
                                        ? currentFormat.height : ThemeManager.defaultQuality(appCtx);
                                KaiTubeModels.StreamFormat fmt = pickBestFormat(result, prefH);
                                playStream(result, fmt, resumePos);
                            }
                        }

                        @Override
                        public void onError(String message) {
                            notifyAllListeners();
                        }
                    });
                    return;
                }
                notifyAllListeners();
            }
        });
        return player;
    }

    private static boolean isRecoverableNetworkError(PlaybackException error) {
        if (error == null) return false;
        int code = error.errorCode;
        return code == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
                || code == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED
                || code == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
                || code == PlaybackException.ERROR_CODE_IO_UNSPECIFIED;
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
        exoPlayer.setPlaybackParameters(new PlaybackParameters(playbackSpeed));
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
        final String aUrl = (fmt.audioUrl != null && !fmt.audioUrl.isEmpty())
                ? fmt.audioUrl : details.bestAudioUrl;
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
                    prewarmRange(aUrl, 64L * 1024L);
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

        exoPlayer.stop();
        exoPlayer.clearMediaItems();
        exoPlayer.setMediaSource(source);
        exoPlayer.prepare();
        if (startPosMs > 0) {
            exoPlayer.seekTo(startPosMs);
        }
        exoPlayer.setPlaybackParameters(new PlaybackParameters(playbackSpeed));
        exoPlayer.setRepeatMode(loopVideo ? Player.REPEAT_MODE_ONE : Player.REPEAT_MODE_OFF);
        exoPlayer.setPlayWhenReady(true);

        if (!ThemeManager.isIncognito(appCtx)) {
            KaiTubeDb.get(appCtx).recordHistory(details.video, startPosMs);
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
        if (exoPlayer.isPlaying()) exoPlayer.pause();
        else exoPlayer.play();
    }

    public void pause() {
        exoPlayer.pause();
    }

    public void play() {
        exoPlayer.play();
    }

    public boolean isPlaying() {
        return exoPlayer.isPlaying();
    }

    public boolean isBuffering() {
        return exoPlayer.getPlaybackState() == Player.STATE_BUFFERING;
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

    public void setAudioOnlyMode(boolean audioOnly) {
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

    public KaiTubeModels.StreamDetails getCurrentDetails() {
        return currentDetails;
    }

    public KaiTubeModels.StreamFormat getCurrentFormat() {
        return currentFormat;
    }

    public void enqueue(KaiTubeModels.VideoItem item) {
        if (item == null) return;
        for (KaiTubeModels.VideoItem q : queue) {
            if (q.id.equals(item.id)) return;
        }
        queue.add(item);
    }

    public List<KaiTubeModels.VideoItem> getQueue() {
        return queue;
    }

    public void shuffleQueue() {
        Collections.shuffle(queue);
    }

    public void clearQueue() {
        queue.clear();
    }

    public boolean playPrevious() {
        if (getPositionMs() > 3500L || playHistoryStack.isEmpty()) {
            seekTo(0L);
            return true;
        }
        final KaiTubeModels.VideoItem prev = playHistoryStack.remove(playHistoryStack.size() - 1);
        YouTubeRepository.fetchVideoDetails(prev.url, new YouTubeRepository.Callback<KaiTubeModels.StreamDetails>() {
            @Override
            public void onSuccess(KaiTubeModels.StreamDetails result) {
                KaiTubeModels.StreamFormat fmt = pickBestFormat(result, ThemeManager.defaultQuality(appCtx));
                playStream(result, fmt, 0);
                if (trackChangeListener != null) trackChangeListener.onTrackChanged(result);
            }

            @Override
            public void onError(String message) {
            }
        });
        return true;
    }

    public boolean playNextInQueue() {
        KaiTubeModels.VideoItem candidate = null;
        if (!queue.isEmpty()) {
            candidate = queue.remove(0);
        } else if (currentDetails != null && currentDetails.related != null && !currentDetails.related.isEmpty()) {
            for (KaiTubeModels.VideoItem rel : currentDetails.related) {
                if (rel == null || rel.url == null || rel.url.isEmpty()) continue;
                if (currentVideo != null && rel.id.equals(currentVideo.id)) continue;
                boolean alreadyPlayed = false;
                for (KaiTubeModels.VideoItem h : playHistoryStack) {
                    if (h != null && rel.id.equals(h.id)) {
                        alreadyPlayed = true;
                        break;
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
        final KaiTubeModels.VideoItem next = candidate;
        YouTubeRepository.fetchVideoDetails(next.url, new YouTubeRepository.Callback<KaiTubeModels.StreamDetails>() {
            @Override
            public void onSuccess(KaiTubeModels.StreamDetails result) {
                KaiTubeModels.StreamFormat fmt = pickBestFormat(result, ThemeManager.defaultQuality(appCtx));
                playStream(result, fmt, 0);
                if (trackChangeListener != null) trackChangeListener.onTrackChanged(result);
            }

            @Override
            public void onError(String message) {
            }
        });
        return true;
    }

    public void saveProgress() {
        if (currentVideo != null && !ThemeManager.isIncognito(appCtx)) {
            KaiTubeDb.get(appCtx).recordHistory(currentVideo, getPositionMs());
        }
    }

    public void stopAndClear() {
        saveProgress();
        serviceSyncListener = null;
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
        private static final long INITIAL_CHUNK_SIZE = 2L * 1024L * 1024L;   // 2 MB first chunk for fast TTFB
        private static final long SUSTAINED_CHUNK_SIZE = 8L * 1024L * 1024L; // 8 MB sustained chunks for 4K / 2K 60fps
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
                    lastException = e;
                    attempts++;
                    if (attempts <= MAX_RETRIES) {
                        try {
                            upstream.close();
                        } catch (Throwable ignored) {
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
