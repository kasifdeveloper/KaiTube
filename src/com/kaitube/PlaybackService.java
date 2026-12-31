package com.kaitube;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;

import androidx.media3.common.Player;

import java.util.List;

/**
 * Foreground mediaPlayback service with full real-time bidirectional sync between
 * ExoPlayer / PlayerActivity / MusicPlayerActivity and Android MediaSession
 * (Lock Screen, Quick Settings, Bluetooth AVRCP).
 *
 * Upgraded Lock-Screen Media Card:
 * - Edge-to-edge 1:1 square center-cropped HD artwork (trims letterbox bars & sidebars)
 * - Clean artist metadata (strips "- Topic")
 * - Custom lock-screen actions: Heart (Like/Unlike) & Repeat (Off/All/One) — no ±10s clutter
 * - Live synced lyrics line in subtitle (toggleable in Music Settings)
 * - KaiTube signature monochrome icon & smart Music/Video tap target
 */
public class PlaybackService extends Service {

    private static final String CHANNEL_ID = "kaitube_playback";
    private static final int NOTIF_ID = 5001;

    public static final String ACTION_TOGGLE = "com.kaitube.ACTION_TOGGLE_PLAY";
    public static final String ACTION_NEXT = "com.kaitube.ACTION_NEXT_VIDEO";
    public static final String ACTION_PREV = "com.kaitube.ACTION_PREV_VIDEO";
    public static final String ACTION_STOP = "com.kaitube.ACTION_STOP_PLAY";
    public static final String ACTION_LIKE = "com.kaitube.ACTION_LIKE_TRACK";
    public static final String ACTION_REPEAT = "com.kaitube.ACTION_CYCLE_REPEAT";
    public static final String ACTION_REFRESH = "com.kaitube.ACTION_REFRESH_CARD";

    private static final String CUSTOM_ACTION_LIKE = "com.kaitube.CUSTOM_LIKE";
    private static final String CUSTOM_ACTION_REPEAT = "com.kaitube.CUSTOM_REPEAT";

    private MediaSession mediaSession;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private String lastArtUrl = "";
    private String lastMetaKey = "";
    private Bitmap cachedArt;
    private boolean isForegroundStarted = false;
    private volatile boolean destroyed = false;

    // Cached Like state for current track
    private String cachedLikeKey = "";
    private boolean cachedIsLiked = false;

    // Live Synced Lyrics subtitle state
    private String lyricsTrackId = "";
    private List<LyricsClient.Line> activeSyncedLines = null;
    private String activeLyricLine = "";
    private boolean lyricsTickerActive = false;
    private boolean widgetSeekTickerActive = false;

    private final Runnable widgetSeekTickRunnable = new Runnable() {
        @Override
        public void run() {
            widgetSeekTickerActive = false;
            if (destroyed) return;
            PlayerEngine engine = PlayerEngine.get(PlaybackService.this);
            KaiTubeModels.VideoItem cur = engine.getCurrentVideo();
            if (cur == null || !engine.isPlaying()) return;
            if (KaiTubeWidgetHelper.hasActiveWidgets(PlaybackService.this)) {
                try {
                    KaiTubeWidgetHelper.pushUpdate(PlaybackService.this);
                } catch (Throwable ignored) {}
                widgetSeekTickerActive = true;
                mainHandler.postDelayed(this, 2000L);
            }
        }
    };

    private void syncWidgetSeekTicker(boolean playing) {
        if (destroyed || !playing || !KaiTubeWidgetHelper.hasActiveWidgets(this)) {
            if (widgetSeekTickerActive) {
                mainHandler.removeCallbacks(widgetSeekTickRunnable);
                widgetSeekTickerActive = false;
            }
            return;
        }
        if (!widgetSeekTickerActive) {
            widgetSeekTickerActive = true;
            mainHandler.postDelayed(widgetSeekTickRunnable, 2000L);
        }
    }

    private final Runnable lyricsTickRunnable = new Runnable() {
        @Override
        public void run() {
            lyricsTickerActive = false;
            if (destroyed) return;
            PlayerEngine engine = PlayerEngine.get(PlaybackService.this);
            KaiTubeModels.VideoItem cur = engine.getCurrentVideo();
            if (cur == null || !engine.isPlaying() || !engine.isMusicSession()
                    || !MusicPlayerStylePrefs.isLockScreenLyricsEnabled(PlaybackService.this)
                    || activeSyncedLines == null || activeSyncedLines.isEmpty()) {
                if (!activeLyricLine.isEmpty()) {
                    activeLyricLine = "";
                    updateLyricSubtitleOnly();
                }
                return;
                }

            long posMs = engine.getPositionMs() + 200L;
            int idx = findActiveLyricIndex(activeSyncedLines, posMs);
            String nextText = "";
            if (idx >= 0 && idx < activeSyncedLines.size()) {
                String t = activeSyncedLines.get(idx).text;
                if (t != null) {
                    t = t.trim();
                    if (!t.isEmpty() && !"♪".equals(t) && !"♫".equals(t)) {
                        nextText = t;
                }
                }
                }

            if (!nextText.equals(activeLyricLine)) {
                activeLyricLine = nextText;
                    updateLyricSubtitleOnly();
                }

            // Smart scheduling: wake up right around the next lyric timestamp (250ms..1200ms)
            long delayMs = 900L;
            int nextIdx = idx + 1;
            if (nextIdx >= 0 && nextIdx < activeSyncedLines.size()) {
                long delta = activeSyncedLines.get(nextIdx).timeMs - posMs;
                if (delta < 250L) delayMs = 250L;
                else if (delta > 1200L) delayMs = 1200L;
                else delayMs = delta;
                }
            lyricsTickerActive = true;
            mainHandler.postDelayed(this, delayMs);
                }
    };

    private final PlayerEngine.StateListener syncListener = new PlayerEngine.StateListener() {
        @Override
        public void onPlaybackChanged() {
            if (destroyed) return;
            mainHandler.post(new Runnable() {
        @Override
        public void run() {
            if (destroyed) return;
                    updateSessionAndNotification(false);
                }
            });
                }
    };

        @Override
    public void onCreate() {
        super.onCreate();
        destroyed = false;
        ImageLoader.init(this);
        ensureNotificationChannel();

        mediaSession = new MediaSession(this, "KaiTubeSession");
        mediaSession.setCallback(new MediaSession.Callback() {
        @Override
            public void onPlay() {
            if (destroyed) return;
                PlayerEngine.get(PlaybackService.this).play();
                    updateSessionAndNotification(false);
                }

        @Override
            public void onPause() {
            if (destroyed) return;
                PlayerEngine.get(PlaybackService.this).pause();
                    updateSessionAndNotification(false);
                }

        @Override
            public void onSkipToNext() {
            if (destroyed) return;
                PlayerEngine.get(PlaybackService.this).playNextInQueue();
                    updateSessionAndNotification(false);
                }

        @Override
            public void onSkipToPrevious() {
            if (destroyed) return;
                PlayerEngine.get(PlaybackService.this).playPrevious();
                    updateSessionAndNotification(false);
                }

        @Override
            public void onSeekTo(long pos) {
            if (destroyed) return;
                PlayerEngine.get(PlaybackService.this).seekTo(pos);
                    updateSessionAndNotification(false);
                }

        @Override
            public void onCustomAction(String action, Bundle extras) {
            if (destroyed) return;
                if (CUSTOM_ACTION_LIKE.equals(action)) {
                    toggleCurrentLike();
                } else if (CUSTOM_ACTION_REPEAT.equals(action)) {
                    cycleCurrentRepeat();
                }
                }

        @Override
            public void onStop() {
                shutdownServiceCleanly();
                PlayerEngine.get(PlaybackService.this).stopAndClear();
                stopSelf();
                }
            });
        mediaSession.setActive(true);
        PlayerEngine.get(this).setServiceSyncListener(syncListener);
                }

        @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null) {
            String act = intent.getAction();
            if (ACTION_STOP.equals(act)) {
                shutdownServiceCleanly();
                stopSelf();
                return START_NOT_STICKY;
            } else if (ACTION_TOGGLE.equals(act)) {
                PlayerEngine.get(this).togglePlayPause();
            } else if (ACTION_NEXT.equals(act)) {
                PlayerEngine.get(this).playNextInQueue();
            } else if (ACTION_PREV.equals(act)) {
                PlayerEngine.get(this).playPrevious();
            } else if (ACTION_LIKE.equals(act)) {
                    toggleCurrentLike();
                return START_NOT_STICKY;
            } else if (ACTION_REPEAT.equals(act)) {
                    cycleCurrentRepeat();
                return START_NOT_STICKY;
            } else if (ACTION_REFRESH.equals(act)) {
                lastMetaKey = "";
                cachedLikeKey = "";
                if (!MusicPlayerStylePrefs.isLockScreenLyricsEnabled(this)) {
                    activeLyricLine = "";
                    stopLyricsTicker();
        syncWidgetSeekTicker(false);
                }
                    updateSessionAndNotification(false);
                return START_NOT_STICKY;
                }
                }
        if (PlayerEngine.get(this).getCurrentVideo() == null) {
                shutdownServiceCleanly();
                stopSelf();
                return START_NOT_STICKY;
                }
        updateSessionAndNotification(true);
                return START_NOT_STICKY;
                }

        @Override
    public void onTaskRemoved(Intent rootIntent) {
        PlayerEngine engine = PlayerEngine.get(this);
        // Remove background media card immediately if user swiped app away while not actively playing
        if (engine.getCurrentVideo() == null || (!engine.isPlaying() && !engine.isBuffering())) {
                shutdownServiceCleanly();
            engine.stopAndClear();
                stopSelf();
                }
        super.onTaskRemoved(rootIntent);
                }

    private void toggleCurrentLike() {
        PlayerEngine engine = PlayerEngine.get(this);
            KaiTubeModels.VideoItem cur = engine.getCurrentVideo();
        if (cur == null || cur.id == null || cur.id.isEmpty()) return;
        boolean musicMode = engine.isMusicSession();
        try {
            KaiTubeDb db = KaiTubeDb.get(this);
            if (musicMode) {
                cachedIsLiked = db.toggleMusicLike(MusicModels.Track.fromVideoItem(cur));
            } else {
                cachedIsLiked = db.toggleLikeVideo(cur);
                }
            cachedLikeKey = (musicMode ? "M:" : "V:") + cur.id;
        } catch (Throwable ignored) {}
                    updateSessionAndNotification(false);
                }

    private void cycleCurrentRepeat() {
        PlayerEngine engine = PlayerEngine.get(this);
        if (engine.isMusicSession()) {
            engine.cycleMusicRepeatMode();
            } else {
            engine.setLoopVideo(!engine.isLoopVideo());
                }
                    updateSessionAndNotification(false);
                }

    private boolean resolveCurrentLiked(PlayerEngine engine, KaiTubeModels.VideoItem cur) {
        if (cur == null || cur.id == null || cur.id.isEmpty()) return false;
        boolean musicMode = engine.isMusicSession();
        String key = (musicMode ? "M:" : "V:") + cur.id;
        if (!key.equals(cachedLikeKey)) {
            cachedLikeKey = key;
        try {
            KaiTubeDb db = KaiTubeDb.get(this);
                cachedIsLiked = musicMode ? db.isMusicLiked(cur.id) : db.isVideoLiked(cur.id);
            } catch (Throwable ignored) {
                cachedIsLiked = false;
                }
                }
        return cachedIsLiked;
                }

    private void ensureNotificationChannel() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID, "KaiTube Playback", NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            ch.setSound(null, null);
            ch.enableVibration(false);
            nm.createNotificationChannel(ch);
                }
                }

    private void stopLyricsTicker() {
            lyricsTickerActive = false;
        mainHandler.removeCallbacks(lyricsTickRunnable);
                }

    private void scheduleLyricsFetchIfNeeded(final KaiTubeModels.VideoItem cur,
                                             final boolean musicMode,
                                             final boolean playing,
                                             final long durationMs) {
        final boolean lyricsEnabled = musicMode && MusicPlayerStylePrefs.isLockScreenLyricsEnabled(this);
        if (!lyricsEnabled || cur == null || cur.id == null || cur.id.isEmpty()) {
                    stopLyricsTicker();
                    activeLyricLine = "";
                return;
                }

        final String trackId = cur.id;
        if (!trackId.equals(lyricsTrackId)) {
            lyricsTrackId = trackId;
            activeSyncedLines = null;
                    activeLyricLine = "";
                    stopLyricsTicker();

            final String rawTitle = cur.title != null ? cur.title : "";
            final String rawArtist = cur.channelName != null ? cur.channelName : "";
            final long durSec = cur.durationSec > 0 ? cur.durationSec : (durationMs > 0 ? durationMs / 1000L : 0L);

            new Thread(new Runnable() {
        @Override
        public void run() {
            if (destroyed) return;
                    final LyricsClient.LyricsResult res = LyricsClient.fetchLyrics(trackId, rawTitle, rawArtist, durSec);
            if (destroyed) return;
            mainHandler.post(new Runnable() {
        @Override
        public void run() {
                            if (destroyed || !trackId.equals(lyricsTrackId)) return;
                            if (res != null && res.synced && res.lines != null && !res.lines.isEmpty()) {
                                activeSyncedLines = res.lines;
                                if (PlayerEngine.get(PlaybackService.this).isPlaying()
                                        && MusicPlayerStylePrefs.isLockScreenLyricsEnabled(PlaybackService.this)) {
                    stopLyricsTicker();
            lyricsTickerActive = true;
                                    mainHandler.post(lyricsTickRunnable);
                }
                }
                }
            });
                }
            }, "KT-LockLyrics").start();
            } else {
            if (playing && activeSyncedLines != null && !activeSyncedLines.isEmpty()) {
                if (!lyricsTickerActive) {
            lyricsTickerActive = true;
                                    mainHandler.post(lyricsTickRunnable);
                }
            } else {
                    stopLyricsTicker();
                if (!playing && !activeLyricLine.isEmpty()) {
                    activeLyricLine = "";
                }
                }
                }
                }

/**
     * Lightweight lock-screen lyric line update: updates ONLY MediaSession metadata on Android 13+
     * without re-posting NotificationManager.notify() or PlaybackState, so the Song Title never
     * flickers or restarts its animation when each lyric line changes.
 */
    private void updateLyricSubtitleOnly() {
            if (destroyed) return;
        // Android 13/14/15 SystemUI MediaDataManager requires NotificationManager.notify()
        // alongside MediaSession.setMetadata() to refresh the lock-screen subtitle line.
                    updateSessionAndNotification(false);
                }

    private void updateSessionAndNotification(boolean forceStartForeground) {
            if (destroyed) return;
        PlayerEngine engine = PlayerEngine.get(this);
            KaiTubeModels.VideoItem cur = engine.getCurrentVideo();
        if (cur == null) {
                shutdownServiceCleanly();
                stopSelf();
                return;
                }

        boolean musicMode = engine.isMusicSession();
        String title = (cur.title != null && !cur.title.isEmpty()) ? cur.title : "KaiTube";
        String cleanArtist = cleanDisplayArtist(cur.channelName, musicMode);
        final String thumbUrl = cur.thumbnailUrl != null ? cur.thumbnailUrl : "";
        boolean playing = engine.isPlaying();
        boolean buffering = engine.isBuffering();
        int exoState = engine.getPlaybackState();
        long durationMs = engine.getDurationMs();
        long positionMs = engine.getPositionMs();
        float speed = playing ? engine.getSpeed() : 0f;

        // Fetch/update synced lyrics subtitle if enabled in Music mode
        scheduleLyricsFetchIfNeeded(cur, musicMode, playing, durationMs);
        boolean showLiveLyric = musicMode
                && playing
                && MusicPlayerStylePrefs.isLockScreenLyricsEnabled(this)
                && !activeLyricLine.isEmpty();
        String subtitle = showLiveLyric ? activeLyricLine : cleanArtist;

        // Resolve Like & Repeat states for lock-screen custom buttons
        boolean liked = resolveCurrentLiked(engine, cur);
        int repeatIcon;
        String repeatLabel;
            if (musicMode) {
            int rm = engine.getMusicRepeatMode();
            if (rm == PlayerEngine.REPEAT_ONE) {
                repeatIcon = R.drawable.ic_repeat_one;
                repeatLabel = "Repeat One";
            } else if (rm == PlayerEngine.REPEAT_ALL) {
                repeatIcon = R.drawable.ic_repeat;
                repeatLabel = "Repeat All";
            } else {
                repeatIcon = R.drawable.ic_repeat_off;
                repeatLabel = "Repeat Off";
                }
            } else {
            if (engine.isLoopVideo()) {
                repeatIcon = R.drawable.ic_repeat_one;
                repeatLabel = "Loop On";
            } else {
                repeatIcon = R.drawable.ic_repeat_off;
                repeatLabel = "Loop Off";
                }
                }

        // Load & smart-crop artwork to crisp 1:1 square (removes 16:9 sidebars & letterbox bars)
        if (!thumbUrl.isEmpty() && !thumbUrl.equals(lastArtUrl)) {
            lastArtUrl = thumbUrl;
            cachedArt = null;
            new Thread(new Runnable() {
        @Override
        public void run() {
            if (destroyed) return;
                    final Bitmap raw = ImageLoader.loadBitmapSync(thumbUrl);
                    final Bitmap square = cropToSquareArt(raw);
                    if (square != null && !destroyed) {
            mainHandler.post(new Runnable() {
        @Override
        public void run() {
                                if (!destroyed && thumbUrl.equals(lastArtUrl)) {
                                    cachedArt = square;
                lastMetaKey = "";
                    updateSessionAndNotification(false);
                }
                }
            });
                }
                }
            }, "KT-LockArt").start();
                }

        if (mediaSession != null) {
            String metaKey = title + "|" + subtitle + "|" + durationMs + "|" + (cachedArt != null);
            if (!metaKey.equals(lastMetaKey)) {
                lastMetaKey = metaKey;
                MediaMetadata.Builder mb = new MediaMetadata.Builder()
                        .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                        .putString(MediaMetadata.METADATA_KEY_ARTIST, subtitle)
                        .putString(MediaMetadata.METADATA_KEY_ALBUM, cleanArtist)
                        .putLong(MediaMetadata.METADATA_KEY_DURATION, durationMs);
        if (cachedArt != null && !cachedArt.isRecycled()) {
                    mb.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, cachedArt);
                    mb.putBitmap(MediaMetadata.METADATA_KEY_ART, cachedArt);
                }
                mediaSession.setMetadata(mb.build());
                }

            // Clean actions: Play/Pause, Prev, Next, Seek, Stop — intentionally NO ±10s FF/RW
            long actions = PlaybackState.ACTION_PLAY
                    | PlaybackState.ACTION_PAUSE
                    | PlaybackState.ACTION_PLAY_PAUSE
                    | PlaybackState.ACTION_SKIP_TO_NEXT
                    | PlaybackState.ACTION_SKIP_TO_PREVIOUS
                    | PlaybackState.ACTION_SEEK_TO
                    | PlaybackState.ACTION_STOP;

            int pbState;
            if (exoState == Player.STATE_IDLE) {
                pbState = PlaybackState.STATE_STOPPED;
            } else if (buffering) {
                pbState = PlaybackState.STATE_BUFFERING;
            } else if (playing) {
                pbState = PlaybackState.STATE_PLAYING;
            } else {
                pbState = PlaybackState.STATE_PAUSED;
                }

            PlaybackState.Builder psb = new PlaybackState.Builder()
                    .setActions(actions)
                    .setBufferedPosition(engine.getBufferedMs())
                    .setState(pbState, positionMs, speed, SystemClock.elapsedRealtime())
                    .addCustomAction(new PlaybackState.CustomAction.Builder(
                            CUSTOM_ACTION_LIKE,
                            liked ? "Unlike" : "Like",
                            liked ? R.drawable.ic_heart_filled : R.drawable.ic_heart).build())
                    .addCustomAction(new PlaybackState.CustomAction.Builder(
                            CUSTOM_ACTION_REPEAT,
                            repeatLabel,
                            repeatIcon).build());

            mediaSession.setPlaybackState(psb.build());
                }

        int piFlags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        Intent openIntent = new Intent(this, musicMode ? MusicPlayerActivity.class : PlayerActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openPi = PendingIntent.getActivity(this, musicMode ? 19 : 10, openIntent, piFlags);
        PendingIntent likePi = PendingIntent.getService(this, 15,
                new Intent(this, PlaybackService.class).setAction(ACTION_LIKE), piFlags);
        PendingIntent prevPi = PendingIntent.getService(this, 14,
                new Intent(this, PlaybackService.class).setAction(ACTION_PREV), piFlags);
        PendingIntent togglePi = PendingIntent.getService(this, 11,
                new Intent(this, PlaybackService.class).setAction(ACTION_TOGGLE), piFlags);
        PendingIntent nextPi = PendingIntent.getService(this, 12,
                new Intent(this, PlaybackService.class).setAction(ACTION_NEXT), piFlags);
        PendingIntent repeatPi = PendingIntent.getService(this, 16,
                new Intent(this, PlaybackService.class).setAction(ACTION_REPEAT), piFlags);

        Notification.MediaStyle style = new Notification.MediaStyle()
                .setShowActionsInCompactView(1, 2, 3);
        if (mediaSession != null) {
            style.setMediaSession(mediaSession.getSessionToken());
                }

        Notification.Builder nb = new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(subtitle)
                .setContentIntent(openPi)
                .setOngoing(playing || buffering)
                .setOnlyAlertOnce(true)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setStyle(style)
                .addAction(new Notification.Action.Builder(
                        liked ? R.drawable.ic_heart_filled : R.drawable.ic_heart,
                        liked ? "Unlike" : "Like", likePi).build())
                .addAction(new Notification.Action.Builder(
                        R.drawable.ic_skip_prev, "Previous", prevPi).build())
                .addAction(new Notification.Action.Builder(
                        playing ? R.drawable.ic_pause : R.drawable.ic_play,
                        playing ? "Pause" : "Play", togglePi).build())
                .addAction(new Notification.Action.Builder(
                        R.drawable.ic_skip_next, "Next", nextPi).build())
                .addAction(new Notification.Action.Builder(
                        repeatIcon, repeatLabel, repeatPi).build());
        if (cachedArt != null && !cachedArt.isRecycled()) {
            nb.setLargeIcon(cachedArt);
                }

        Notification notif = nb.build();
        if (forceStartForeground || !isForegroundStarted) {
            isForegroundStarted = true;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            } else {
                startForeground(NOTIF_ID, notif);
                }
            } else {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                nm.notify(NOTIF_ID, notif);
                }
                }
        try {
            KaiTubeWidgetHelper.pushUpdate(this);
            syncWidgetSeekTicker(playing);
        } catch (Throwable ignored) {}
                }

/**
     * Strips auto-generated YouTube Music suffixes like "- Topic" for clean lock-screen display.
 */
    private static String cleanDisplayArtist(String raw, boolean musicMode) {
        if (raw == null || raw.trim().isEmpty()) {
            return musicMode ? "KaiTube Music" : "Playing in background";
                }
        String a = raw.trim();
        a = a.replaceAll("(?i)\\s*[-–—]\\s*Topic$", "").trim();
        if (a.isEmpty()) {
            return musicMode ? "KaiTube Music" : "Playing in background";
                }
        return a;
                }

/**
     * Trims top/bottom black letterbox bars (e.g. hqdefault.jpg) and center-crops to a crisp
     * 1:1 square (capped at 720px) so Android 13+ lock-screen media cards fill edge-to-edge
     * without blue/black sidebars and extract rich ambient colors.
 */
/**
     * Trims top/bottom black letterbox bars AND symmetric uniform solid-color left/right sidebars
     * (common on YouTube "- Topic" Art Tracks / hqdefault.jpg), then center-crops cleanly to 1:1.
 */
    public static Bitmap cropToSquareArt(Bitmap src) {
        if (src == null || src.isRecycled()) return null;
        try {
            int w = src.getWidth();
            int h = src.getHeight();
            if (w <= 8 || h <= 8) return src;

            int top = 0;
            int bottom = h - 1;
            int maxTrimY = Math.min((int) (h * 0.28f), h / 3);
            while (top < maxTrimY && isUniformDarkRow(src, top, w)) top++;
            while (bottom > h - 1 - maxTrimY && bottom > top + 8 && isUniformDarkRow(src, bottom, w)) bottom--;

            int trimH = bottom - top + 1;
            if (trimH < h / 3) {
                top = 0;
                bottom = h - 1;
                trimH = h;
                }

            // Detect uniform solid-color left/right pillarbox sidebars (e.g. grey/maroon Topic art bars)
            int left = 0;
            int right = w - 1;
            int maxTrimX = Math.min((int) (w * 0.30f), w / 3);
            if (w > trimH + 6) {
                int leftEdgeCol = sampleColumnColor(src, 2, top, bottom);
                int rightEdgeCol = sampleColumnColor(src, w - 3, top, bottom);
                int lScan = 0;
                while (lScan < maxTrimX && isUniformColumn(src, lScan, top, bottom, leftEdgeCol)) lScan++;
                int rScan = 0;
                while (rScan < maxTrimX && isUniformColumn(src, w - 1 - rScan, top, bottom, rightEdgeCol)) rScan++;

                boolean symmetricPillars = lScan >= 8 && rScan >= 8
                        && Math.abs(lScan - rScan) <= Math.max(16, w / 10);
                if (symmetricPillars) {
                    left = lScan;
                    right = w - 1 - rScan;
                }
                }

            // Tiny 2px safety inset if any bars were trimmed so no 1px seam border remains
            if (top > 4 && bottom < h - 5 && (bottom - top) > 32) {
                top += 2;
                bottom -= 2;
                }
            if (left > 4 && right < w - 5 && (right - left) > 32) {
                left += 2;
                right -= 2;
                }

            int contentW = Math.max(1, right - left + 1);
            int contentH = Math.max(1, bottom - top + 1);
            int side = Math.min(contentW, contentH);
            int x = left + Math.max(0, (contentW - side) / 2);
            int y = top + Math.max(0, (contentH - side) / 2);
            if (x + side > w) side = w - x;
            if (y + side > h) side = h - y;
            if (side <= 8) return src;

            Bitmap square = (x == 0 && y == 0 && side == w && side == h)
                    ? src
                    : Bitmap.createBitmap(src, x, y, side, side);

            if (square.getWidth() > 1080) {
                Bitmap scaled = Bitmap.createScaledBitmap(square, 1080, 1080, true);
                if (square != src && square != scaled) {
                    square.recycle();
                }
                return scaled;
                }
            return square;
            } catch (Throwable ignored) {
            return src;
                }
                }

    private static boolean isUniformDarkRow(Bitmap bmp, int y, int w) {
        int step = Math.max(1, w / 8);
        for (int x = step; x < w - step; x += step) {
            int p = bmp.getPixel(x, y);
            int r = (p >> 16) & 0xFF;
            int g = (p >> 8) & 0xFF;
            int b = p & 0xFF;
            if (r > 22 || g > 22 || b > 22) return false;
                }
        return true;
                }

    private static int sampleColumnColor(Bitmap bmp, int x, int top, int bottom) {
        int midY = (top + bottom) / 2;
        return bmp.getPixel(Math.max(0, Math.min(bmp.getWidth() - 1, x)),
                Math.max(0, Math.min(bmp.getHeight() - 1, midY)));
                }

    private static boolean isUniformColumn(Bitmap bmp, int x, int top, int bottom, int refColor) {
        int h = bottom - top + 1;
        if (h <= 8) return false;
        int rr = (refColor >> 16) & 0xFF;
        int rg = (refColor >> 8) & 0xFF;
        int rb = refColor & 0xFF;
        int margin = Math.max(2, h / 10);
        int step = Math.max(1, (h - margin * 2) / 8);
        for (int y = top + margin; y <= bottom - margin; y += step) {
            int p = bmp.getPixel(x, y);
            int r = (p >> 16) & 0xFF;
            int g = (p >> 8) & 0xFF;
            int b = p & 0xFF;
            if (Math.abs(r - rr) > 22 || Math.abs(g - rg) > 22 || Math.abs(b - rb) > 22) {
                return false;
                }
                }
        return true;
                }

    private static int findActiveLyricIndex(List<LyricsClient.Line> lines, long posMs) {
        if (lines == null || lines.isEmpty()) return -1;
        int lo = 0;
        int hi = lines.size() - 1;
        int ans = -1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            if (lines.get(mid).timeMs <= posMs) {
                ans = mid;
                lo = mid + 1;
            } else {
                hi = mid - 1;
                }
                }
        return ans;
                }

    private void shutdownServiceCleanly() {
        destroyed = true;
                    stopLyricsTicker();
        PlayerEngine.get(this).setServiceSyncListener(null);
        mainHandler.removeCallbacksAndMessages(null);
            activeSyncedLines = null;
                    activeLyricLine = "";
        lyricsTrackId = "";
        if (mediaSession != null) {
        try {
                PlaybackState none = new PlaybackState.Builder()
                        .setActions(0L)
                        .setState(PlaybackState.STATE_NONE, 0L, 0f, SystemClock.elapsedRealtime())
                        .build();
                mediaSession.setPlaybackState(none);
                mediaSession.setMetadata(null);
                mediaSession.setActive(false);
                mediaSession.release();
            } catch (Throwable ignored) {
                }
            mediaSession = null;
                }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE);
            } else {
                @SuppressWarnings("deprecation")
                boolean remove = true;
                stopForeground(remove);
                }
            } catch (Throwable ignored) {
                }
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
            nm.cancel(NOTIF_ID);
                }
        isForegroundStarted = false;
        try {
            KaiTubeWidgetHelper.pushUpdate(this);
        } catch (Throwable ignored) {}
                }

        @Override
    public void onDestroy() {
                shutdownServiceCleanly();
        super.onDestroy();
                }

        @Override
    public IBinder onBind(Intent intent) {
        return null;
                }
                }
