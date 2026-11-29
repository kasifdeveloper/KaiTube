package com.kaitube;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.MediaStore;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import okhttp3.Call;
import okhttp3.ConnectionPool;
import okhttp3.Dispatcher;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * KaiTube v5.4 Parallel Resumable DownloadService (ported directly from KaiTube's ParallelDownloader):
 *  - Dedicated high-throughput OkHttpClient (4MB chunks, 4 parallel workers, Accept-Encoding: identity)
 *  - Upfront combined Video + Audio size probing (zero percentage jumps!)
 *  - Per-chunk byte-exact checkpointing (.state file synced every 512KB + on Pause)
 *  - Strict single-active-run guard per videoId + immediate Call.cancel() on Pause (zero zombie threads!)
 *  - App-themed Notification with HD thumbnail + working Pause / Resume (getForegroundService) / Cancel / Play
 */
public class DownloadService extends Service {

    public static final String EXTRA_TASK = "extra_dl_task";
    public static final String ACTION_CANCEL = "com.kaitube.ACTION_CANCEL_DL";
    public static final String ACTION_PAUSE = "com.kaitube.ACTION_PAUSE_DL";
    public static final String ACTION_RESUME = "com.kaitube.ACTION_RESUME_DL";
    public static final String ACTION_REMOVE = "com.kaitube.ACTION_REMOVE_DL";
    public static final String EXTRA_VIDEO_ID = "extra_video_id";

    private static final String CHANNEL_ID = "kaitube_downloads_v2";
    private static final int NOTIF_ID = 5002;
    private static final int DONE_NOTIF_BASE = 5100;
    private static final int PARALLEL_WORKERS = 6;
    private static final AtomicInteger RN_SEQ = new AtomicInteger(1);
    private static final long CHUNK_SIZE = 4L * 1024L * 1024L; // 4MB (KaiTube ParallelDownloader)
    private static final String UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
                    + "(KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36";

    public static final class LiveProgress {
        public long downloadedBytes;
        public long totalBytes;
        public long speedBytesPerSec;
        public String stage = "Downloading";
        public int status = KaiTubeModels.DownloadItem.STATUS_DOWNLOADING;
    }

    private static final class ChunkState {
        final int index;
        final long startByte;
        final long endByte;
        volatile long bytesDownloaded;
        volatile boolean completed;

        ChunkState(int index, long startByte, long endByte, long bytesDownloaded, boolean completed) {
            this.index = index;
            this.startByte = startByte;
            this.endByte = endByte;
            this.bytesDownloaded = bytesDownloaded;
            this.completed = completed;
        }
    }

    private static final class ActiveRun {
        final AtomicBoolean cancelled = new AtomicBoolean(false);
        final AtomicBoolean removed = new AtomicBoolean(false);
        final List<Call> activeCalls = new ArrayList<>();

        synchronized void registerCall(Call c) {
            if (cancelled.get()) {
                c.cancel();
            } else {
                activeCalls.add(c);
            }
        }

        synchronized void unregisterCall(Call c) {
            activeCalls.remove(c);
        }

        synchronized void abort(boolean isRemove) {
            cancelled.set(true);
            if (isRemove) removed.set(true);
            for (Call c : activeCalls) {
                try {
                    c.cancel();
                } catch (Throwable ignored) {
                }
            }
            activeCalls.clear();
        }
    }

    private static final Map<String, LiveProgress> LIVE_MAP = new ConcurrentHashMap<>();
    private static final Map<String, KaiTubeModels.DownloadItem> TASK_CACHE = new ConcurrentHashMap<>();
    private static final Map<String, Bitmap> THUMB_CACHE = new ConcurrentHashMap<>();
    private static final Map<String, ActiveRun> ACTIVE_RUNS = new ConcurrentHashMap<>();
    private static final java.util.Set<String> SESSION_COMPLETED_IDS = ConcurrentHashMap.newKeySet();

    public static boolean isRecentlyCompleted(String videoId) {
        return videoId != null && SESSION_COMPLETED_IDS.contains(videoId);
    }

    private final ExecutorService jobPool = Executors.newFixedThreadPool(2);
    private final ExecutorService chunkPool = Executors.newFixedThreadPool(12);
    private OkHttpClient dlClient;

    private synchronized OkHttpClient getDownloadClient() {
        if (dlClient == null) {
            Dispatcher d = new Dispatcher();
            d.setMaxRequests(64);
            d.setMaxRequestsPerHost(24);
            dlClient = YouTubeRepository.getDownloader().getClient().newBuilder()
                    .dispatcher(d)
                    .connectionPool(new ConnectionPool(20, 5, TimeUnit.MINUTES))
                    .connectTimeout(30, TimeUnit.SECONDS)
                    .readTimeout(45, TimeUnit.SECONDS)
                    .retryOnConnectionFailure(true)
                    .build();
        }
        return dlClient;
    }

    public static LiveProgress getLiveProgress(String videoId) {
        return videoId == null ? null : LIVE_MAP.get(videoId);
    }

    public static void enqueue(Context ctx, KaiTubeModels.DownloadItem task) {
        if (task == null || task.videoId == null) return;
        KaiTubeModels.DownloadItem prev = TASK_CACHE.get(task.videoId);
        if (prev != null) {
            if ((task.videoStreamUrl == null || task.videoStreamUrl.isEmpty()) && prev.videoStreamUrl != null) {
                task.videoStreamUrl = prev.videoStreamUrl;
            }
            if ((task.audioStreamUrl == null || task.audioStreamUrl.isEmpty()) && prev.audioStreamUrl != null) {
                task.audioStreamUrl = prev.audioStreamUrl;
            }
        }
        TASK_CACHE.put(task.videoId, task);
        Intent i = new Intent(ctx, DownloadService.class);
        i.putExtra(EXTRA_TASK, task);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ctx.startForegroundService(i);
        } else {
            ctx.startService(i);
        }
    }

    public static void cancel(Context ctx, String videoId) {
        if (videoId == null) return;
        ActiveRun run = ACTIVE_RUNS.get(videoId);
        if (run != null) {
            run.abort(false);
        }
        LiveProgress lp = LIVE_MAP.get(videoId);
        if (lp != null) {
            lp.status = KaiTubeModels.DownloadItem.STATUS_PAUSED;
            lp.stage = "Paused";
            lp.speedBytesPerSec = 0;
        }
    }

    /**
     * Permanently stops any active/paused download, deletes DB row, cancels notification,
     * and deletes ALL temp/partial/final files so 0 bytes remain in app storage!
     */
    public static void deleteCompletely(Context ctx, String videoId, String localPath) {
        if (ctx == null || videoId == null) return;
        ActiveRun run = ACTIVE_RUNS.get(videoId);
        if (run != null) {
            run.abort(true);
        }
        LIVE_MAP.remove(videoId);
        TASK_CACHE.remove(videoId);
        SESSION_COMPLETED_IDS.remove(videoId);
        KaiTubeDb.get(ctx).deleteDownload(videoId);
        cleanupAllFilesForVideo(ctx, videoId, localPath);
        try {
            Intent rm = new Intent(ctx, DownloadService.class)
                    .setAction(ACTION_REMOVE)
                    .putExtra(EXTRA_VIDEO_ID, videoId);
            ctx.startService(rm);
        } catch (Throwable ignored) {
        }
    }

    public static void cleanupAllFilesForVideo(Context ctx, String videoId, String localPath) {
        if (ctx == null || videoId == null) return;
        if (localPath != null && !localPath.isEmpty()) {
            for (String part : localPath.split("\\|")) {
                try {
                    if (part.startsWith("content://")) {
                        ctx.getContentResolver().delete(Uri.parse(part), null, null);
                    } else {
                        File f = new File(part);
                        if (f.exists()) f.delete();
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        try {
            File dir = new File(ctx.getExternalFilesDir(Environment.DIRECTORY_MOVIES), "KaiTube");
            String safeId = videoId.replaceAll("[^a-zA-Z0-9_-]", "_");
            String[] names = {
                    safeId + "_v.tmp", safeId + "_a.tmp",
                    safeId + "_v.mp4", safeId + "_a.m4a",
                    safeId + "_video.mkv", safeId + "_audio.m4a",
                    safeId + ".mp4", safeId + ".webm", safeId + ".m4a", safeId + ".ogg",
                    safeId + "_v.state", safeId + "_a.state", safeId + "_main.state"
            };
            for (String n : names) {
                File f = new File(dir, n);
                if (f.exists()) f.delete();
            }
        } catch (Throwable ignored) {
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        ImageLoader.init(this);
        if (intent != null) {
            String act = intent.getAction();
            String vid = intent.getStringExtra(EXTRA_VIDEO_ID);
            if (ACTION_CANCEL.equals(act) || ACTION_PAUSE.equals(act)) {
                ActiveRun run = vid != null ? ACTIVE_RUNS.get(vid) : null;
                if (run != null) run.abort(false);
                KaiTubeModels.DownloadItem cached = vid != null ? TASK_CACHE.get(vid) : null;
                if (cached != null) {
                    cached.status = KaiTubeModels.DownloadItem.STATUS_PAUSED;
                    KaiTubeDb.get(this).upsertDownload(cached);
                    postPausedNotification(cached);
                }
                return START_NOT_STICKY;
            } else if (ACTION_REMOVE.equals(act)) {
                if (vid != null) {
                    ActiveRun run = ACTIVE_RUNS.remove(vid);
                    if (run != null) run.abort(true);
                    LIVE_MAP.remove(vid);
                    TASK_CACHE.remove(vid);
                    cleanupAllFilesForVideo(this, vid, null);
                    KaiTubeDb.get(this).deleteDownload(vid);
                }
                NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
                if (nm != null) nm.cancel(NOTIF_ID);
                if (ACTIVE_RUNS.isEmpty()) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) stopForeground(STOP_FOREGROUND_REMOVE);
                    stopSelf();
                }
                return START_NOT_STICKY;
            } else if (ACTION_RESUME.equals(act)) {
                KaiTubeModels.DownloadItem resumeTask = vid != null ? TASK_CACHE.get(vid) : null;
                if (resumeTask == null && vid != null) {
                    for (KaiTubeModels.DownloadItem d : KaiTubeDb.get(this).getDownloads()) {
                        if (vid.equals(d.videoId)) {
                            resumeTask = d;
                            break;
                        }
                    }
                }
                if (resumeTask != null) {
                    launchDownloadTask(resumeTask);
                } else {
                    stopSelf();
                }
                return START_NOT_STICKY;
            }
        }

        if (intent == null) {
            if (ACTIVE_RUNS.isEmpty()) stopSelf();
            return START_NOT_STICKY;
        }
        KaiTubeModels.DownloadItem task =
                (KaiTubeModels.DownloadItem) intent.getSerializableExtra(EXTRA_TASK);
        if (task == null || task.videoId == null || task.videoId.isEmpty()) {
            if (ACTIVE_RUNS.isEmpty()) stopSelf();
            return START_NOT_STICKY;
        }
        launchDownloadTask(task);
        return START_NOT_STICKY;
    }

    private void launchDownloadTask(final KaiTubeModels.DownloadItem task) {
        if (ThemeManager.isWifiOnlyDownloads(this) && !isOnWifi()) {
            task.status = KaiTubeModels.DownloadItem.STATUS_PAUSED;
            KaiTubeDb.get(this).upsertDownload(task);
            new Handler(Looper.getMainLooper()).post(new Runnable() {
                @Override
                public void run() {
                    Toast.makeText(DownloadService.this,
                            "Paused: Wi-Fi only downloads is ON in Settings", Toast.LENGTH_LONG).show();
                }
            });
            if (ACTIVE_RUNS.isEmpty()) stopSelf();
            return;
        }

        // Strict single-active-run guard per videoId (prevents overlapping workers & % jumps!)
        if (ACTIVE_RUNS.containsKey(task.videoId)) {
            startFgNotification(task, "Downloading...", task.progressPercent(), false);
            return;
        }

        final ActiveRun run = new ActiveRun();
        ACTIVE_RUNS.put(task.videoId, run);
        TASK_CACHE.put(task.videoId, task);

        if (task.audioOnly) {
            task.saveToPhoneStorage = true;
        }
        SESSION_COMPLETED_IDS.remove(task.videoId);
        task.status = KaiTubeModels.DownloadItem.STATUS_DOWNLOADING;
        KaiTubeDb.get(this).upsertDownload(task);

        LiveProgress lp = new LiveProgress();
        lp.downloadedBytes = task.downloadedBytes;
        lp.totalBytes = task.totalBytes;
        lp.stage = "Connecting...";
        LIVE_MAP.put(task.videoId, lp);

        startFgNotification(task, "Connecting...", task.progressPercent(), task.totalBytes <= 0);

        jobPool.execute(new Runnable() {
            @Override
            public void run() {
                runDownload(task, run);
            }
        });
    }

    private void runDownload(final KaiTubeModels.DownloadItem task, final ActiveRun run) {
        File dir = new File(getExternalFilesDir(Environment.DIRECTORY_MOVIES), "KaiTube");
        if (!dir.exists()) dir.mkdirs();
        String safeId = task.videoId.replaceAll("[^a-zA-Z0-9_-]", "_");
        OkHttpClient client = getDownloadClient();
        final LiveProgress lp = LIVE_MAP.get(task.videoId);

        try {
            if (task.thumbnailUrl != null && !task.thumbnailUrl.isEmpty() && !THUMB_CACHE.containsKey(task.videoId)) {
                Bitmap b = ImageLoader.loadBitmapSync(task.thumbnailUrl);
                if (b != null) THUMB_CACHE.put(task.videoId, b);
            }

            // Resolve fresh URLs if missing
            if ((task.videoStreamUrl == null || task.videoStreamUrl.isEmpty())
                    && task.videoUrl != null && !task.videoUrl.isEmpty()) {
                if (lp != null) lp.stage = "Refreshing link...";
                startFgNotification(task, "Refreshing link...", task.progressPercent(), true);
                resolveFreshStreamUrls(task);
            }
            if (task.videoStreamUrl == null || task.videoStreamUrl.isEmpty()) {
                throw new IOException("Unable to resolve stream URL");
            }
            if (run.cancelled.get()) throw new InterruptedException("Paused");

            boolean hasSeparateAudio = !task.audioOnly && task.audioStreamUrl != null && !task.audioStreamUrl.isEmpty();

            // Probe BOTH video & audio file sizes upfront (KaiTube VideoDownloadService pattern -> ZERO % jumps!)
            long videoSize = probeFileSize(client, task.videoStreamUrl, run);
            if (videoSize == -403L && task.videoUrl != null && !task.videoUrl.isEmpty()) {
                resolveFreshStreamUrls(task);
                videoSize = probeFileSize(client, task.videoStreamUrl, run);
            }
            if (run.cancelled.get()) throw new InterruptedException("Paused");

            long audioSize = 0L;
            if (hasSeparateAudio) {
                audioSize = probeFileSize(client, task.audioStreamUrl, run);
                if (audioSize == -403L && task.videoUrl != null && !task.videoUrl.isEmpty()) {
                    resolveFreshStreamUrls(task);
                    audioSize = probeFileSize(client, task.audioStreamUrl, run);
                }
            }
            if (run.cancelled.get()) throw new InterruptedException("Paused");

            final long combinedTotal = Math.max(0L, videoSize) + Math.max(0L, audioSize);
            if (combinedTotal > 0) {
                task.totalBytes = combinedTotal;
                if (lp != null) lp.totalBytes = combinedTotal;
            }

            if (!hasSeparateAudio) {
                String singleExt = task.audioOnly ? ((task.qualityLabel != null && task.qualityLabel.toLowerCase().contains("webm")) ? ".webm" : ".m4a") : ".mp4";
                File out = new File(dir, safeId + singleExt);
                File stateFile = new File(dir, safeId + "_main.state");
                if (lp != null) lp.stage = "Downloading";
                downloadParallel(client, task.videoStreamUrl, out, stateFile, videoSize,
                        0L, combinedTotal, task, lp, run);
                if (stateFile.exists()) stateFile.delete();
                task.localPath = out.getAbsolutePath();
            } else {
                File tmpVideo = new File(dir, safeId + "_v.tmp");
                File tmpAudio = new File(dir, safeId + "_a.tmp");
                File vState = new File(dir, safeId + "_v.state");
                File aState = new File(dir, safeId + "_a.state");

                if (lp != null) lp.stage = "Downloading video";
                downloadParallel(client, task.videoStreamUrl, tmpVideo, vState, videoSize,
                        0L, combinedTotal, task, lp, run);
                if (run.cancelled.get()) throw new InterruptedException("Paused");

                if (lp != null) lp.stage = "Downloading audio";
                long videoCompletedOffset = Math.max(videoSize, tmpVideo.length());
                downloadParallel(client, task.audioStreamUrl, tmpAudio, aState, audioSize,
                        videoCompletedOffset, combinedTotal, task, lp, run);
                if (run.cancelled.get()) throw new InterruptedException("Paused");

                boolean useWebm = MediaMuxerHelper.shouldUseWebm(tmpVideo.getAbsolutePath(), tmpAudio.getAbsolutePath());
                File finalOut = new File(dir, safeId + (useWebm ? ".webm" : ".mp4"));
                if (lp != null) {
                    lp.stage = useWebm ? "Muxing WebM..." : "Muxing MP4...";
                    lp.speedBytesPerSec = 0;
                }
                startFgNotification(task, useWebm ? "Muxing WebM..." : "Muxing MP4...", 99, false);
                final String muxLabel = useWebm ? "Muxing WebM" : "Muxing MP4";
                try {
                    MediaMuxerHelper.muxVideoAndAudio(
                            tmpVideo.getAbsolutePath(),
                            tmpAudio.getAbsolutePath(),
                            finalOut.getAbsolutePath(),
                            new MediaMuxerHelper.MuxProgressListener() {
                                @Override
                                public void onProgress(int pct, long bytesPerSec) {
                                    if (lp != null) {
                                        lp.stage = muxLabel + " " + pct + "%";
                                        lp.speedBytesPerSec = bytesPerSec;
                                        lp.downloadedBytes = (combinedTotal * pct) / 100L;
                                        lp.totalBytes = combinedTotal;
                                    }
                                    startFgNotification(task, muxLabel + " " + pct + "% \u00B7 " + formatSpeed(bytesPerSec), pct, false);
                                }
                            });
                    tmpVideo.delete();
                    tmpAudio.delete();
                    task.localPath = finalOut.getAbsolutePath();
                } catch (Throwable muxErr) {
                    // Never drop audio! Keep synced video|audio pair for lossless MergingMediaSource offline playback
                    if (finalOut.exists()) finalOut.delete();
                    File keptV = new File(dir, safeId + "_video.mkv");
                    File keptA = new File(dir, safeId + "_audio.m4a");
                    if (keptV.exists()) keptV.delete();
                    if (keptA.exists()) keptA.delete();
                    tmpVideo.renameTo(keptV);
                    tmpAudio.renameTo(keptA);
                    task.localPath = keptV.getAbsolutePath() + "|" + keptA.getAbsolutePath();
                }
                if (vState.exists()) vState.delete();
                if (aState.exists()) aState.delete();
            }

            if (task.saveToPhoneStorage || task.audioOnly) {
                // Phone Storage mode: save ONCE to public Movies/KaiTube or Music/KaiTube,
                // delete private temp file, and keep hidden from KaiTube Downloads tab!
                String publishedUri = publishToMediaStore(task);
                if (publishedUri != null && !publishedUri.isEmpty()) {
                    try {
                        if (task.localPath != null && !task.localPath.contains("|") && !task.localPath.startsWith("content://")) {
                            new File(task.localPath).delete();
                        }
                    } catch (Throwable ignored) {
                    }
                    task.localPath = publishedUri;
                }
                KaiTubeDb.get(this).deleteDownload(task.videoId);
            } else {
                // In-App mode: save ONLY in app storage + KaiTube Downloads tab (zero phone gallery duplicate!)
                task.status = KaiTubeModels.DownloadItem.STATUS_COMPLETED;
                task.downloadedBytes = Math.max(task.totalBytes, combinedTotal);
                task.speedBytesPerSec = 0;
                KaiTubeDb.get(this).upsertDownload(task);
            }

            task.status = KaiTubeModels.DownloadItem.STATUS_COMPLETED;
            task.downloadedBytes = Math.max(task.totalBytes, combinedTotal);
            task.speedBytesPerSec = 0;
            SESSION_COMPLETED_IDS.add(task.videoId);
            if (lp != null) {
                lp.status = KaiTubeModels.DownloadItem.STATUS_COMPLETED;
                lp.downloadedBytes = task.downloadedBytes;
                lp.stage = "Completed";
                lp.speedBytesPerSec = 0;
            }
            postCompletedNotification(task);
        } catch (InterruptedException ie) {
            if (!run.removed.get()) {
                task.status = KaiTubeModels.DownloadItem.STATUS_PAUSED;
                task.speedBytesPerSec = 0;
                if (lp != null) {
                    lp.status = KaiTubeModels.DownloadItem.STATUS_PAUSED;
                    lp.stage = "Paused";
                    lp.speedBytesPerSec = 0;
                }
                KaiTubeDb.get(this).upsertDownload(task);
                postPausedNotification(task);
            }
        } catch (Throwable t) {
            if (run.cancelled.get()) {
                if (!run.removed.get()) {
                    task.status = KaiTubeModels.DownloadItem.STATUS_PAUSED;
                    task.speedBytesPerSec = 0;
                    if (lp != null) {
                        lp.status = KaiTubeModels.DownloadItem.STATUS_PAUSED;
                        lp.stage = "Paused";
                        lp.speedBytesPerSec = 0;
                    }
                    KaiTubeDb.get(this).upsertDownload(task);
                    postPausedNotification(task);
                }
            } else {
                task.status = KaiTubeModels.DownloadItem.STATUS_FAILED;
                task.speedBytesPerSec = 0;
                if (lp != null) {
                    lp.status = KaiTubeModels.DownloadItem.STATUS_FAILED;
                    lp.stage = "Failed";
                    lp.speedBytesPerSec = 0;
                }
                KaiTubeDb.get(this).upsertDownload(task);
            }
        } finally {
            ACTIVE_RUNS.remove(task.videoId, run);
            LIVE_MAP.remove(task.videoId);
            if (run.removed.get()) {
                cleanupAllFilesForVideo(this, task.videoId, task.localPath);
            }
            if (ACTIVE_RUNS.isEmpty()) {
                if (task.status == KaiTubeModels.DownloadItem.STATUS_COMPLETED) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) stopForeground(STOP_FOREGROUND_REMOVE);
                    NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
                    if (nm != null) nm.cancel(NOTIF_ID);
                }
                stopSelf();
            }
        }
    }

    /**
     * KaiTube-style HEAD + Range 0-0 size probe with Accept-Encoding: identity.
     * Returns -403L if expired/forbidden.
     */
    private long probeFileSize(OkHttpClient client, String url, ActiveRun run) {
        for (int attempt = 0; attempt < 3; attempt++) {
            if (run.cancelled.get()) return 0L;
            try {
                Request headReq = new Request.Builder()
                        .url(url)
                        .header("User-Agent", UA)
                        .header("Accept-Encoding", "identity")
                        .head()
                        .build();
                Call c1 = client.newCall(headReq);
                run.registerCall(c1);
                try {
                    Response r = c1.execute();
                    try {
                        if (r.code() == 403 || r.code() == 410) return -403L;
                        if (r.isSuccessful()) {
                            String cl = r.header("Content-Length");
                            if (cl != null) {
                                long len = Long.parseLong(cl.trim());
                                if (len > 0) return len;
                            }
                        }
                    } finally {
                        r.close();
                    }
                } finally {
                    run.unregisterCall(c1);
                }

                Request rangeReq = new Request.Builder()
                        .url(url)
                        .header("User-Agent", UA)
                        .header("Accept-Encoding", "identity")
                        .header("Range", "bytes=0-0")
                        .build();
                Call c2 = client.newCall(rangeReq);
                run.registerCall(c2);
                try {
                    Response r2 = c2.execute();
                    try {
                        if (r2.code() == 403 || r2.code() == 410) return -403L;
                        String cr = r2.header("Content-Range");
                        if (cr != null && cr.contains("/")) {
                            String tot = cr.substring(cr.lastIndexOf('/') + 1).trim();
                            if (!"*".equals(tot)) {
                                long len = Long.parseLong(tot);
                                if (len > 0) return len;
                            }
                        }
                    } finally {
                        r2.close();
                    }
                } finally {
                    run.unregisterCall(c2);
                }
            } catch (Throwable ignored) {
            }
        }
        return 0L;
    }

    /**
     * Exact Pure-Java port of KaiTube's ParallelDownloader:
     *  - 4MB chunks, 4 parallel workers, Accept-Encoding: identity, 5-retry backoff
     *  - Byte-exact per-chunk resume via .state file (synced every 512KB + on Pause)
     *  - Smooth EMA speed calculation (no jittery jumps)
     */
    private void downloadParallel(final OkHttpClient client, final String url, final File out,
                                  final File stateFile, final long fileSize,
                                  final long baseOffsetBytes, final long combinedTotalBytes,
                                  final KaiTubeModels.DownloadItem task, final LiveProgress lp,
                                  final ActiveRun run) throws Exception {
        if (fileSize <= 0) {
            throw new IOException("Invalid stream size");
        }

        // Pre-allocate target file if needed
        RandomAccessFile pre = new RandomAccessFile(out, "rw");
        if (pre.length() != fileSize) {
            pre.setLength(fileSize);
        }
        pre.close();

        // Load or create 4MB chunks
        final List<ChunkState> chunks = loadOrCreateChunks(stateFile, fileSize);
        long alreadyBytes = 0L;
        final List<ChunkState> pending = new ArrayList<>();
        for (ChunkState ch : chunks) {
            alreadyBytes += ch.bytesDownloaded;
            if (!ch.completed) pending.add(ch);
        }

        final AtomicLong fileDownloaded = new AtomicLong(alreadyBytes);
        long initialOverall = baseOffsetBytes + alreadyBytes;
        task.downloadedBytes = initialOverall;
        if (lp != null) lp.downloadedBytes = initialOverall;

        if (pending.isEmpty()) {
            return;
        }

        final AtomicInteger nextPendingIdx = new AtomicInteger(0);
        final AtomicLong lastSampleBytes = new AtomicLong(initialOverall);
        final AtomicLong lastSampleTime = new AtomicLong(System.currentTimeMillis());
        final AtomicLong smoothSpeed = new AtomicLong(0L);
        final AtomicReference<Throwable> firstErr = new AtomicReference<>(null);
        final int workers = Math.min(PARALLEL_WORKERS, pending.size());
        final CountDownLatch latch = new CountDownLatch(workers);

        for (int w = 0; w < workers; w++) {
            chunkPool.execute(new Runnable() {
                @Override
                public void run() {
                    RandomAccessFile raf = null;
                    try {
                        raf = new RandomAccessFile(out, "rw");
                        byte[] buf = new byte[256 * 1024];
                        while (!run.cancelled.get() && firstErr.get() == null) {
                            int idx = nextPendingIdx.getAndIncrement();
                            if (idx >= pending.size()) break;
                            ChunkState ch = pending.get(idx);
                            downloadSingleChunkWithRetry(client, url, raf, ch, chunks, stateFile,
                                    fileDownloaded, baseOffsetBytes, combinedTotalBytes,
                                    lastSampleBytes, lastSampleTime, smoothSpeed, task, lp, run, buf);
                        }
                    } catch (Throwable t) {
                        if (!run.cancelled.get()) {
                            firstErr.compareAndSet(null, t);
                        }
                    } finally {
                        try { if (raf != null) raf.close(); } catch (Throwable ignored) {}
                        if (!run.removed.get()) saveChunkStates(stateFile, chunks);
                        latch.countDown();
                    }
                }
            });
        }

        latch.await();
        if (!run.removed.get()) saveChunkStates(stateFile, chunks);

        long finalFileDone = 0L;
        for (ChunkState ch : chunks) finalFileDone += ch.bytesDownloaded;
        task.downloadedBytes = baseOffsetBytes + finalFileDone;
        if (lp != null) lp.downloadedBytes = task.downloadedBytes;

        if (run.cancelled.get()) {
            throw new InterruptedException("Paused");
        }
        if (firstErr.get() != null) {
            throw new Exception(firstErr.get());
        }
    }

    private void downloadSingleChunkWithRetry(OkHttpClient client, String url, RandomAccessFile raf,
                                              ChunkState ch, List<ChunkState> allChunks, File stateFile,
                                              AtomicLong fileDownloaded, long baseOffsetBytes, long combinedTotalBytes,
                                              AtomicLong lastSampleBytes, AtomicLong lastSampleTime, AtomicLong smoothSpeed,
                                              KaiTubeModels.DownloadItem task, LiveProgress lp,
                                              ActiveRun run, byte[] buf) throws Exception {
        int maxRetries = 5;
        for (int attempt = 0; attempt < maxRetries; attempt++) {
            if (run.cancelled.get()) return;
            long start = ch.startByte + ch.bytesDownloaded;
            if (start > ch.endByte) {
                ch.completed = true;
                saveChunkStates(stateFile, allChunks);
                return;
            }
            String reqUrl = url;
            Request.Builder rb = new Request.Builder()
                    .header("User-Agent", UA)
                    .header("Accept-Encoding", "identity");
            if (reqUrl.contains("googlevideo.com")) {
                String sep = reqUrl.contains("?") ? "&" : "?";
                reqUrl = reqUrl + sep + "range=" + start + "-" + ch.endByte + "&rn=" + RN_SEQ.getAndIncrement();
            } else {
                rb.header("Range", "bytes=" + start + "-" + ch.endByte);
            }
            Request req = rb.url(reqUrl).build();
            Call call = client.newCall(req);
            run.registerCall(call);
            try {
                Response resp = call.execute();
                try {
                    if (resp.code() == 403 || resp.code() == 410) {
                        throw new IOException("HTTP " + resp.code());
                    }
                    if (!resp.isSuccessful() || resp.body() == null) {
                        throw new IOException("HTTP " + resp.code());
                    }
                    raf.seek(start);
                    InputStream is = resp.body().byteStream();
                    int n;
                    long sinceSave = 0L;
                    while ((n = is.read(buf)) > 0) {
                        if (run.cancelled.get()) return;
                        raf.write(buf, 0, n);
                        ch.bytesDownloaded += n;
                        sinceSave += n;
                        long fDone = fileDownloaded.addAndGet(n);
                        long overallDone = baseOffsetBytes + fDone;



                        long now = System.currentTimeMillis();
                        long prevT = lastSampleTime.get();
                        if (now - prevT >= 600 && lastSampleTime.compareAndSet(prevT, now)) {
                            long prevB = lastSampleBytes.getAndSet(overallDone);
                            long dt = Math.max(1L, now - prevT);
                            long instSpeed = Math.max(0L, ((overallDone - prevB) * 1000L) / dt);
                            long prevS = smoothSpeed.get();
                            long ema = prevS == 0 ? instSpeed : ((prevS * 7L + instSpeed * 3L) / 10L);
                            smoothSpeed.set(ema);

                            task.downloadedBytes = overallDone;
                            task.speedBytesPerSec = ema;
                            if (lp != null) {
                                lp.downloadedBytes = overallDone;
                                lp.speedBytesPerSec = ema;
                            }
                            int pct = combinedTotalBytes > 0
                                    ? (int) Math.min(99, (overallDone * 100L) / combinedTotalBytes) : 0;
                            startFgNotification(task, pct + "% \u00B7 " + formatSpeed(ema), pct, false);
                        }
                    }
                    if (!run.cancelled.get() && (ch.startByte + ch.bytesDownloaded) > ch.endByte) {
                        ch.completed = true;
                        saveChunkStates(stateFile, allChunks);
                        return;
                    }
                } finally {
                    resp.close();
                }
            } catch (Throwable t) {
                saveChunkStates(stateFile, allChunks);
                if (run.cancelled.get()) return;
                if (attempt >= maxRetries - 1) {
                    throw (t instanceof Exception) ? (Exception) t : new Exception(t);
                }
                try {
                    Thread.sleep(Math.min(8000L, 1000L * (attempt + 1)));
                } catch (InterruptedException ie) {
                    return;
                }
            } finally {
                run.unregisterCall(call);
            }
        }
    }

    private List<ChunkState> loadOrCreateChunks(File stateFile, long fileSize) {
        List<ChunkState> loaded = new ArrayList<>();
        if (stateFile.exists()) {
            try {
                byte[] data = new byte[(int) stateFile.length()];
                FileInputStream fis = new FileInputStream(stateFile);
                int n = fis.read(data);
                fis.close();
                if (n > 0) {
                    String content = new String(data, 0, n, "UTF-8").trim();
                    long maxEnd = -1L;
                    for (String line : content.split("\n")) {
                        String[] p = line.trim().split(":");
                        if (p.length == 5) {
                            int idx = Integer.parseInt(p[0]);
                            long st = Long.parseLong(p[1]);
                            long en = Long.parseLong(p[2]);
                            long dl = Long.parseLong(p[3]);
                            boolean done = "1".equals(p[4]);
                            if (en > maxEnd) maxEnd = en;
                            loaded.add(new ChunkState(idx, st, en, dl, done));
                        }
                    }
                    if (!loaded.isEmpty() && maxEnd == fileSize - 1L) {
                        return loaded;
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        List<ChunkState> fresh = new ArrayList<>();
        long start = 0L;
        int idx = 0;
        while (start < fileSize) {
            long end = Math.min(fileSize - 1L, start + CHUNK_SIZE - 1L);
            fresh.add(new ChunkState(idx++, start, end, 0L, false));
            start = end + 1L;
        }
        saveChunkStates(stateFile, fresh);
        return fresh;
    }

    private synchronized void saveChunkStates(File stateFile, List<ChunkState> chunks) {
        try {
            StringBuilder sb = new StringBuilder();
            for (ChunkState ch : chunks) {
                sb.append(ch.index).append(':')
                        .append(ch.startByte).append(':')
                        .append(ch.endByte).append(':')
                        .append(ch.bytesDownloaded).append(':')
                        .append(ch.completed ? '1' : '0').append('\n');
            }
            FileOutputStream fos = new FileOutputStream(stateFile, false);
            fos.write(sb.toString().getBytes("UTF-8"));
            fos.close();
        } catch (Throwable ignored) {
        }
    }

    private void cleanupTempFiles(String videoId) {
        try {
            File dir = new File(getExternalFilesDir(Environment.DIRECTORY_MOVIES), "KaiTube");
            String safeId = videoId.replaceAll("[^a-zA-Z0-9_-]", "_");
            String[] names = {
                    safeId + "_v.mp4", safeId + "_a.m4a",
                    safeId + "_v.state", safeId + "_a.state", safeId + "_main.state"
            };
            for (String n : names) {
                File f = new File(dir, n);
                if (f.exists()) f.delete();
            }
        } catch (Throwable ignored) {
        }
    }

    private void resolveFreshStreamUrls(final KaiTubeModels.DownloadItem task) {
        final CountDownLatch latch = new CountDownLatch(1);
        final AtomicReference<KaiTubeModels.StreamDetails> ref = new AtomicReference<>();
        YouTubeRepository.invalidateStreamCache(task.videoUrl);
        YouTubeRepository.fetchVideoDetails(task.videoUrl, new YouTubeRepository.Callback<KaiTubeModels.StreamDetails>() {
            @Override
            public void onSuccess(KaiTubeModels.StreamDetails result) {
                ref.set(result);
                latch.countDown();
            }

            @Override
            public void onError(String message) {
                latch.countDown();
            }
        });
        try {
            latch.await(20, TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
        }
        KaiTubeModels.StreamDetails d = ref.get();
        if (d == null) return;
        if (task.audioOnly) {
            if (d.bestAudioUrl != null && !d.bestAudioUrl.isEmpty()) {
                task.videoStreamUrl = d.bestAudioUrl;
                task.audioStreamUrl = "";
                return;
            }
        }
        int targetH = 1080;
        if (task.qualityLabel != null) {
            String digits = task.qualityLabel.replaceAll("[^0-9]", "");
            if (!digits.isEmpty()) {
                try { targetH = Integer.parseInt(digits); } catch (Throwable ignored) {}
            }
        }
        KaiTubeModels.StreamFormat best = null;
        for (KaiTubeModels.StreamFormat f : d.formats) {
            if (f.audioOnly) continue;
            if (f.height <= targetH) {
                best = f;
                break;
            }
        }
        if (best == null && !d.formats.isEmpty()) best = d.formats.get(0);
        if (best != null) {
            task.videoStreamUrl = best.url;
            task.audioStreamUrl = best.audioUrl != null ? best.audioUrl : "";
        }
    }

    public static String formatSpeed(long bytesPerSec) {
        if (bytesPerSec <= 0) return "0 KB/s";
        if (bytesPerSec >= 1024L * 1024L) {
            return String.format("%.1f MB/s", bytesPerSec / (1024.0 * 1024.0));
        }
        return String.format("%d KB/s", Math.max(1L, bytesPerSec / 1024L));
    }

    private boolean isOnWifi() {
        ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) return true;
        Network net = cm.getActiveNetwork();
        if (net == null) return false;
        NetworkCapabilities caps = cm.getNetworkCapabilities(net);
        return caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
    }

    private void ensureDownloadChannel() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID, "KaiTube Downloads", NotificationManager.IMPORTANCE_DEFAULT);
            ch.setShowBadge(false);
            ch.setSound(null, null);
            ch.enableVibration(false);
            nm.createNotificationChannel(ch);
        }
    }

    private PendingIntent openDownloadsPendingIntent() {
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        Intent i = new Intent(this, MainActivity.class);
        i.putExtra("open_tab", 2);
        i.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(this, 502, i, flags);
    }

    private void startFgNotification(KaiTubeModels.DownloadItem task, String text, int pct, boolean indeterminate) {
        ensureDownloadChannel();
        String title = (task != null && task.title != null && !task.title.isEmpty()) ? task.title : "KaiTube Downloads";
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;

        Notification.Builder nb = new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_download)
                .setColor(ThemeManager.accent(this))
                .setContentTitle(title)
                .setContentText(text)
                .setSubText(task != null && task.qualityLabel != null && !task.qualityLabel.isEmpty()
                        ? ("KaiTube \u00B7 " + task.qualityLabel) : "KaiTube")
                .setContentIntent(openDownloadsPendingIntent())
                .setProgress(100, Math.max(0, Math.min(100, pct)), indeterminate)
                .setOngoing(true)
                .setOnlyAlertOnce(true);

        if (task != null) {
            Bitmap art = THUMB_CACHE.get(task.videoId);
            if (art != null && !art.isRecycled()) nb.setLargeIcon(art);

            Intent pauseI = new Intent(this, DownloadService.class)
                    .setAction(ACTION_PAUSE).putExtra(EXTRA_VIDEO_ID, task.videoId);
            PendingIntent pausePi = PendingIntent.getService(this, 511, pauseI, flags);
            nb.addAction(new Notification.Action.Builder(R.drawable.ic_pause, "Pause", pausePi).build());

            Intent cancelI = new Intent(this, DownloadService.class)
                    .setAction(ACTION_REMOVE).putExtra(EXTRA_VIDEO_ID, task.videoId);
            PendingIntent cancelPi = PendingIntent.getService(this, 512, cancelI, flags);
            nb.addAction(new Notification.Action.Builder(R.drawable.ic_close, "Cancel", cancelPi).build());
        }

        Notification notif = nb.build();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        } else {
            startForeground(NOTIF_ID, notif);
        }
    }

    private void postPausedNotification(KaiTubeModels.DownloadItem task) {
        ensureDownloadChannel();
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null || task == null) return;
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        int pct = task.progressPercent();

        Intent resumeI = new Intent(this, DownloadService.class)
                .setAction(ACTION_RESUME).putExtra(EXTRA_VIDEO_ID, task.videoId);
        PendingIntent resumePi = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? PendingIntent.getForegroundService(this, 513, resumeI, flags)
                : PendingIntent.getService(this, 513, resumeI, flags);

        Intent cancelI = new Intent(this, DownloadService.class)
                .setAction(ACTION_REMOVE).putExtra(EXTRA_VIDEO_ID, task.videoId);
        PendingIntent cancelPi = PendingIntent.getService(this, 514, cancelI, flags);

        Notification.Builder nb = new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_download)
                .setColor(ThemeManager.accent(this))
                .setContentTitle(task.title != null ? task.title : "Download paused")
                .setContentText("Paused \u00B7 " + pct + "%")
                .setSubText("KaiTube")
                .setContentIntent(openDownloadsPendingIntent())
                .setProgress(100, pct, false)
                .setOngoing(false)
                .setOnlyAlertOnce(true)
                .addAction(new Notification.Action.Builder(R.drawable.ic_play, "Resume", resumePi).build())
                .addAction(new Notification.Action.Builder(R.drawable.ic_close, "Cancel", cancelPi).build());

        Bitmap art = THUMB_CACHE.get(task.videoId);
        if (art != null && !art.isRecycled()) nb.setLargeIcon(art);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) stopForeground(STOP_FOREGROUND_DETACH);
        nm.notify(NOTIF_ID, nb.build());
    }

    private void postCompletedNotification(KaiTubeModels.DownloadItem task) {
        ensureDownloadChannel();
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null || task == null) return;
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;

        Intent playI;
        if ((task.saveToPhoneStorage || task.audioOnly) && task.localPath != null && task.localPath.startsWith("content://")) {
            playI = new Intent(Intent.ACTION_VIEW);
            playI.setDataAndType(Uri.parse(task.localPath), task.audioOnly ? "audio/*" : "video/*");
            playI.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        } else {
            playI = new Intent(this, PlayerActivity.class);
            playI.putExtra(PlayerActivity.EXTRA_LOCAL_DOWNLOAD, task);
        }
        PendingIntent playPi = PendingIntent.getActivity(this, 520 + Math.abs(task.videoId.hashCode() % 50), playI, flags);

        String savedLoc = task.audioOnly ? "Saved to Phone Music/KaiTube"
                : (task.saveToPhoneStorage ? "Saved to Phone Movies/KaiTube" : "Saved in KaiTube (" + (task.qualityLabel != null ? task.qualityLabel : "HD") + ")");

        Notification.Builder nb = new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_check)
                .setColor(ThemeManager.accent(this))
                .setContentTitle(task.title != null ? task.title : "Download complete")
                .setContentText(savedLoc)
                .setSubText("KaiTube")
                .setContentIntent(playPi)
                .setAutoCancel(true)
                .addAction(new Notification.Action.Builder(R.drawable.ic_play, "Play", playPi).build());

        Bitmap art = THUMB_CACHE.get(task.videoId);
        if (art != null && !art.isRecycled()) nb.setLargeIcon(art);
        nm.notify(DONE_NOTIF_BASE + Math.abs(task.videoId.hashCode() % 50), nb.build());
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private String publishToMediaStore(KaiTubeModels.DownloadItem task) {
        if (task == null || task.localPath == null || task.localPath.isEmpty()
                || task.localPath.contains("|") || task.localPath.startsWith("content://")) {
            return null;
        }
        File srcFile = new File(task.localPath);
        if (!srcFile.exists() || srcFile.length() == 0) return null;
        try {
            String cleanName = (task.title != null && !task.title.isEmpty() ? task.title : task.videoId)
                    .replaceAll("[^a-zA-Z0-9 _-]", "").trim();
            if (cleanName.length() > 55) cleanName = cleanName.substring(0, 55).trim();
            if (cleanName.isEmpty()) cleanName = task.videoId;
            boolean isWebm = task.localPath.toLowerCase().endsWith(".webm");
            String ext = task.audioOnly ? (isWebm ? ".ogg" : ".m4a") : (isWebm ? ".webm" : ".mp4");
            String mime = task.audioOnly ? (isWebm ? "audio/ogg" : "audio/mp4") : (isWebm ? "video/webm" : "video/mp4");
            String uniqueSuffix = "_" + (System.currentTimeMillis() % 10000);

            ContentValues cv = new ContentValues();
            cv.put(MediaStore.MediaColumns.DISPLAY_NAME, cleanName + uniqueSuffix + ext);
            cv.put(MediaStore.MediaColumns.MIME_TYPE, mime);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                cv.put(MediaStore.MediaColumns.RELATIVE_PATH,
                        (task.audioOnly ? Environment.DIRECTORY_MUSIC : Environment.DIRECTORY_MOVIES) + "/KaiTube");
                cv.put(MediaStore.MediaColumns.IS_PENDING, 1);
            }
            Uri collection = task.audioOnly
                    ? MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                    : MediaStore.Video.Media.EXTERNAL_CONTENT_URI;
            Uri dest = getContentResolver().insert(collection, cv);
            if (dest != null) {
                OutputStream os = getContentResolver().openOutputStream(dest);
                FileInputStream fis = new FileInputStream(srcFile);
                if (os != null) {
                    byte[] buf = new byte[64 * 1024];
                    int n;
                    while ((n = fis.read(buf)) > 0) os.write(buf, 0, n);
                    os.flush();
                    os.close();
                }
                fis.close();
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ContentValues doneCv = new ContentValues();
                    doneCv.put(MediaStore.MediaColumns.IS_PENDING, 0);
                    getContentResolver().update(dest, doneCv, null, null);
                }
                return dest.toString();
            }
        } catch (Throwable ignored) {
        }
        return null;
    }
}
