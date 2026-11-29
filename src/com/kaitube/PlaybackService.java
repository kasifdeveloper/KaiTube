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
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;

import androidx.media3.common.Player;

/**
 * Foreground mediaPlayback service with full real-time bidirectional sync between
 * ExoPlayer / PlayerActivity and Android MediaSession (Bluetooth AVRCP, Lock Screen, Quick Settings).
 * Cleanly removes notification & MediaSession on stop, mini-player close, or task swipe.
 */
public class PlaybackService extends Service {

    private static final String CHANNEL_ID = "kaitube_playback";
    private static final int NOTIF_ID = 5001;
    public static final String ACTION_TOGGLE = "com.kaitube.ACTION_TOGGLE_PLAY";
    public static final String ACTION_NEXT = "com.kaitube.ACTION_NEXT_VIDEO";
    public static final String ACTION_PREV = "com.kaitube.ACTION_PREV_VIDEO";
    public static final String ACTION_STOP = "com.kaitube.ACTION_STOP_PLAY";

    private MediaSession mediaSession;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private String lastArtUrl = "";
    private String lastMetaKey = "";
    private Bitmap cachedArt;
    private boolean isForegroundStarted = false;
    private volatile boolean destroyed = false;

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
            public void onFastForward() {
                if (destroyed) return;
                PlayerEngine.get(PlaybackService.this).seekBy(10_000L);
                updateSessionAndNotification(false);
            }

            @Override
            public void onRewind() {
                if (destroyed) return;
                PlayerEngine.get(PlaybackService.this).seekBy(-10_000L);
                updateSessionAndNotification(false);
            }

            @Override
            public void onSeekTo(long pos) {
                if (destroyed) return;
                PlayerEngine.get(PlaybackService.this).seekTo(pos);
                updateSessionAndNotification(false);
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

    private void updateSessionAndNotification(boolean forceStartForeground) {
        if (destroyed) return;
        PlayerEngine engine = PlayerEngine.get(this);
        KaiTubeModels.VideoItem cur = engine.getCurrentVideo();
        if (cur == null) {
            shutdownServiceCleanly();
            stopSelf();
            return;
        }

        String title = (cur.title != null && !cur.title.isEmpty()) ? cur.title : "KaiTube";
        String channel = (cur.channelName != null && !cur.channelName.isEmpty())
                ? cur.channelName : "Playing in background";
        final String thumbUrl = cur.thumbnailUrl != null ? cur.thumbnailUrl : "";
        boolean playing = engine.isPlaying();
        boolean buffering = engine.isBuffering();
        int exoState = engine.getPlaybackState();
        long durationMs = engine.getDurationMs();
        long positionMs = engine.getPositionMs();
        float speed = playing ? engine.getSpeed() : 0f;

        if (!thumbUrl.isEmpty() && !thumbUrl.equals(lastArtUrl)) {
            lastArtUrl = thumbUrl;
            cachedArt = null;
            new Thread(new Runnable() {
                @Override
                public void run() {
                    if (destroyed) return;
                    final Bitmap bmp = ImageLoader.loadBitmapSync(thumbUrl);
                    if (bmp != null && !destroyed) {
                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                if (!destroyed && thumbUrl.equals(lastArtUrl)) {
                                    cachedArt = bmp;
                                    lastMetaKey = "";
                                    updateSessionAndNotification(false);
                                }
                            }
                        });
                    }
                }
            }).start();
        }

        if (mediaSession != null) {
            String metaKey = title + "|" + channel + "|" + durationMs + "|" + (cachedArt != null);
            if (!metaKey.equals(lastMetaKey)) {
                lastMetaKey = metaKey;
                MediaMetadata.Builder mb = new MediaMetadata.Builder()
                        .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                        .putString(MediaMetadata.METADATA_KEY_ARTIST, channel)
                        .putLong(MediaMetadata.METADATA_KEY_DURATION, durationMs);
                if (cachedArt != null && !cachedArt.isRecycled()) {
                    mb.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, cachedArt);
                    mb.putBitmap(MediaMetadata.METADATA_KEY_ART, cachedArt);
                }
                mediaSession.setMetadata(mb.build());
            }

            long actions = PlaybackState.ACTION_PLAY
                    | PlaybackState.ACTION_PAUSE
                    | PlaybackState.ACTION_PLAY_PAUSE
                    | PlaybackState.ACTION_SKIP_TO_NEXT
                    | PlaybackState.ACTION_SKIP_TO_PREVIOUS
                    | PlaybackState.ACTION_FAST_FORWARD
                    | PlaybackState.ACTION_REWIND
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

            PlaybackState state = new PlaybackState.Builder()
                    .setActions(actions)
                    .setBufferedPosition(engine.getBufferedMs())
                    .setState(pbState, positionMs, speed, SystemClock.elapsedRealtime())
                    .build();
            mediaSession.setPlaybackState(state);
        }

        int piFlags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        PendingIntent openPi = PendingIntent.getActivity(this, 10,
                new Intent(this, PlayerActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), piFlags);
        PendingIntent prevPi = PendingIntent.getService(this, 14,
                new Intent(this, PlaybackService.class).setAction(ACTION_PREV), piFlags);
        PendingIntent togglePi = PendingIntent.getService(this, 11,
                new Intent(this, PlaybackService.class).setAction(ACTION_TOGGLE), piFlags);
        PendingIntent nextPi = PendingIntent.getService(this, 12,
                new Intent(this, PlaybackService.class).setAction(ACTION_NEXT), piFlags);
        PendingIntent stopPi = PendingIntent.getService(this, 13,
                new Intent(this, PlaybackService.class).setAction(ACTION_STOP), piFlags);

        Notification.MediaStyle style = new Notification.MediaStyle()
                .setShowActionsInCompactView(0, 1, 2);
        if (mediaSession != null) {
            style.setMediaSession(mediaSession.getSessionToken());
        }

        Notification.Builder nb = new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(channel)
                .setContentIntent(openPi)
                .setOngoing(playing || buffering)
                .setOnlyAlertOnce(true)
                .setStyle(style)
                .addAction(new Notification.Action.Builder(
                        R.drawable.ic_rewind, "Previous", prevPi).build())
                .addAction(new Notification.Action.Builder(
                        playing ? R.drawable.ic_pause : R.drawable.ic_play,
                        playing ? "Pause" : "Play", togglePi).build())
                .addAction(new Notification.Action.Builder(
                        R.drawable.ic_forward, "Next", nextPi).build())
                .addAction(new Notification.Action.Builder(
                        R.drawable.ic_close, "Stop", stopPi).build());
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
    }

    private void shutdownServiceCleanly() {
        destroyed = true;
        PlayerEngine.get(this).setServiceSyncListener(null);
        mainHandler.removeCallbacksAndMessages(null);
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
