package com.kaitube;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Flow-inspired Dedicated Offline Music Download Manager (100% isolated from Video Downloads):
 *  - Chunked Range Downloader (512 KB chunks, Accept-Encoding: identity, automatic retries)
 *    for fast, throttle-free googlevideo.com audio downloads.
 *  - Real-time Android Progress Notifications (per-track progress bar, % & MB, completion alert).
 *  - Live Progress Listener so Offline Music Library & track menus update in real time.
 *  - Isolated storage in files/music_offline/ (visible ONLY in Music Mode -> Offline Music).
 */
public final class MusicDownloadManager {

    public static final class ActiveDownload {
        public final String videoId;
        public final String title;
        public final String artist;
        public volatile long downloadedBytes;
        public volatile long totalBytes;
        public volatile int percent;
        public volatile String statusText = "Preparing...";
        public final AtomicBoolean cancelled = new AtomicBoolean(false);

        ActiveDownload(String videoId, String title, String artist) {
            this.videoId = videoId;
            this.title = title != null ? title : "Track";
            this.artist = artist != null ? artist : "";
        }
        }

    public interface ProgressListener {
        void onMusicDownloadsChanged();
        }

    private static final String PREFS = "kaitube_music_offline_v1";
    private static final String KEY_INDEX = "offline_tracks_json";
    private static final String KEY_DL_QUALITY = "music_dl_quality"; // 0=High, 1=Standard, 2=Data Saver
    private static final String KEY_WIFI_ONLY = "music_dl_wifi_only";
    private static final String NOTIF_CHANNEL_ID = "kaitube_music_offline_dl";
    private static final long RANGE_CHUNK_BYTES = 512L * 1024L; // 512 KB chunks (Flow/SABR friendly)
    private static final String UA = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36";

    public static final String[] QUALITY_LABELS = {"High (Best Audio)", "Standard (128 kbps)", "Data Saver (Low)"};

    private static final ExecutorService DL_POOL = Executors.newFixedThreadPool(2);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final OkHttpClient HTTP = new OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build();

    private static volatile MusicDownloadManager instance;
    private final Context appCtx;
    private final SharedPreferences prefs;
    private final File offlineDir;
    private final Map<String, ActiveDownload> activeMap = new HashMap<>();
    private final CopyOnWriteArrayList<ProgressListener> listeners = new CopyOnWriteArrayList<>();

    public static MusicDownloadManager get(Context ctx) {
        if (instance == null) {
            synchronized (MusicDownloadManager.class) {
        if (instance == null) {
                    instance = new MusicDownloadManager(ctx.getApplicationContext());
        }
        }
        }
        return instance;
        }

    private MusicDownloadManager(Context ctx) {
        this.appCtx = ctx;
        this.prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        this.offlineDir = new File(ctx.getFilesDir(), "music_offline");
        if (!offlineDir.exists()) offlineDir.mkdirs();
        ensureNotificationChannel();
        }

    /** Alias used by the player screens. */
    public void addProgressListener(ProgressListener l) {
        addListener(l);
        }

    /** Alias used by the player screens. */
    public void removeProgressListener(ProgressListener l) {
        removeListener(l);
        }

    public void addListener(ProgressListener l) {
        if (l != null && !listeners.contains(l)) listeners.add(l);
        }

    public void removeListener(ProgressListener l) {
        if (l != null) listeners.remove(l);
        }

    private void notifyListeners() {
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                for (ProgressListener l : listeners) {
                    try { l.onMusicDownloadsChanged(); } catch (Throwable ignored) {}
        }
        }
        });
        }

    public int getDownloadQuality() {
        return prefs.getInt(KEY_DL_QUALITY, 0);
        }

    public void setDownloadQuality(int q) {
        prefs.edit().putInt(KEY_DL_QUALITY, Math.max(0, Math.min(2, q))).apply();
        }

    public boolean isWifiOnly() {
        return prefs.getBoolean(KEY_WIFI_ONLY, false);
        }

    public void setWifiOnly(boolean wifiOnly) {
        prefs.edit().putBoolean(KEY_WIFI_ONLY, wifiOnly).apply();
        }

    public boolean isDownloading(String videoId) {
        if (videoId == null) return false;
        synchronized (activeMap) {
            return activeMap.containsKey(videoId);
        }
        }

    public ActiveDownload getActiveDownload(String videoId) {
        if (videoId == null) return null;
        synchronized (activeMap) {
            return activeMap.get(videoId);
        }
        }

    public List<ActiveDownload> getActiveDownloads() {
        synchronized (activeMap) {
            return new ArrayList<>(activeMap.values());
        }
        }

    public void cancelDownload(String videoId) {
        if (videoId == null) return;
        ActiveDownload ad;
        synchronized (activeMap) {
            ad = activeMap.remove(videoId);
        }
        if (ad != null) {
            ad.cancelled.set(true);
            cancelNotification(videoId);
            toast("Download cancelled: " + ad.title);
            notifyListeners();
        }
        }

    public boolean isDownloaded(String videoId) {
        return getLocalFile(videoId) != null;
        }

    public File getLocalFile(String videoId) {
        if (videoId == null || videoId.isEmpty()) return null;
        for (String ext : new String[]{".m4a", ".webm", ".opus", ".mp3"}) {
            File f = new File(offlineDir, videoId + ext);
            if (f.exists() && f.length() > 4096) return f;
        }
        return null;
        }

    public KaiTubeModels.DownloadItem toLocalDownloadItem(MusicModels.Track track) {
        if (track == null) return null;
        File f = getLocalFile(track.videoId);
        if (f == null) return null;
        KaiTubeModels.DownloadItem dl = new KaiTubeModels.DownloadItem();
        dl.videoId = track.videoId;
        dl.videoUrl = track.watchUrl();
        dl.title = track.title;
        dl.channelName = track.artist;
        dl.thumbnailUrl = track.highResThumb();
        dl.audioOnly = true;
        dl.localPath = f.getAbsolutePath();
        dl.totalBytes = f.length();
        dl.downloadedBytes = f.length();
        dl.status = KaiTubeModels.DownloadItem.STATUS_COMPLETED;
        dl.durationSec = track.durationSec;
        return dl;
        }

    public synchronized List<MusicModels.Track> getOfflineTracks() {
        List<MusicModels.Track> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(prefs.getString(KEY_INDEX, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String id = o.optString("id", "");
                if (!isDownloaded(id)) continue;
                MusicModels.Track t = new MusicModels.Track();
                t.videoId = id;
                t.title = o.optString("title", "Offline Track");
                t.artist = o.optString("artist", "");
                t.artistId = o.optString("artistId", "");
                t.thumb = o.optString("thumb", "");
                t.durationSec = o.optLong("dur", 0L);
                out.add(t);
        }
        } catch (Throwable ignored) {}
        return out;
        }

    public long getTotalOfflineBytes() {
        long total = 0L;
        File[] files = offlineDir.listFiles();
        if (files != null) {
            for (File f : files) {
                if (f.isFile() && !f.getName().endsWith(".part")) total += f.length();
        }
        }
        return total;
        }

    public synchronized void deleteOfflineTrack(String videoId) {
        if (videoId == null || videoId.isEmpty()) return;
        for (String ext : new String[]{".m4a", ".webm", ".opus", ".mp3", ".m4a.part", ".webm.part"}) {
            File f = new File(offlineDir, videoId + ext);
            if (f.exists()) f.delete();
        }
        try {
            JSONArray arr = new JSONArray(prefs.getString(KEY_INDEX, "[]"));
            JSONArray kept = new JSONArray();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null && !videoId.equals(o.optString("id", ""))) {
                    kept.put(o);
        }
        }
            prefs.edit().putString(KEY_INDEX, kept.toString()).apply();
        } catch (Throwable ignored) {}
            notifyListeners();
        }

    public synchronized void clearAllOfflineMusic() {
        File[] files = offlineDir.listFiles();
        if (files != null) {
            for (File f : files) f.delete();
        }
        prefs.edit().putString(KEY_INDEX, "[]").apply();
            notifyListeners();
        }

    // ==================== 1-TAP FLOW-STYLE CHUNKED DOWNLOAD ====================

    public void downloadTrack(final Activity act, final MusicModels.Track track, final Runnable onDone) {
        if (track == null || track.videoId == null || track.videoId.isEmpty()) return;
        if (isDownloaded(track.videoId)) {
            toast("Already saved in Offline Music");
            return;
        }
        if (isWifiOnly() && !isOnWifi()) {
            toast("Wi-Fi only Music Downloads enabled in Music Settings");
            return;
        }
        final ActiveDownload ad = new ActiveDownload(track.videoId, track.title, track.artist);
        synchronized (activeMap) {
            if (activeMap.containsKey(track.videoId)) {
                toast("Already downloading: " + track.title);
            return;
        }
            activeMap.put(track.videoId, ad);
        }

        toast("Downloading offline: " + track.title);
        postProgressNotification(ad, true);
            notifyListeners();

        YouTubeRepository.fetchVideoDetails(track.watchUrl(), new YouTubeRepository.Callback<KaiTubeModels.StreamDetails>() {
            @Override
            public void onSuccess(final KaiTubeModels.StreamDetails details) {
                DL_POOL.execute(new Runnable() {
            @Override
            public void run() {
                        if (ad.cancelled.get()) return;
                        String audioUrl = pickAudioUrl(details, getDownloadQuality());
                        if (audioUrl == null || audioUrl.isEmpty()) {
                            finishFail(ad, "No audio stream available");
            return;
        }
                        String ext = (audioUrl.contains("mime=audio%2Fwebm") || audioUrl.contains("mime=audio/webm"))
                                ? ".webm" : ".m4a";
                        File tmp = new File(offlineDir, track.videoId + ext + ".part");
                        File dest = new File(offlineDir, track.videoId + ext);
                        if (tmp.exists()) tmp.delete();

        try {
                            ad.statusText = "Connecting...";
        postProgressNotification(ad, true);
            notifyListeners();

                            long contentLen = probeContentLength(audioUrl);
                            ad.totalBytes = contentLen;

                            if (contentLen > 0) {
                                downloadRangeChunked(audioUrl, tmp, contentLen, ad);
                            } else {
                                downloadDirectStream(audioUrl, tmp, ad);
        }

                            if (ad.cancelled.get()) {
                        if (tmp.exists()) tmp.delete();
            return;
        }
                            if (!tmp.exists() || tmp.length() < 4096) {
                                throw new Exception("Empty audio file received");
        }
                            if (dest.exists()) dest.delete();
                            if (!tmp.renameTo(dest)) {
                                throw new Exception("Could not save audio file");
        }

                            saveTrackIndex(track);
        synchronized (activeMap) {
                                activeMap.remove(track.videoId);
        }
                            postCompleteNotification(track, dest.length());
                            toast("Saved offline: " + track.title);
            notifyListeners();
                            if (onDone != null) MAIN.post(onDone);
                        } catch (Throwable e) {
                        if (tmp.exists()) tmp.delete();
                            if (!ad.cancelled.get()) {
                                finishFail(ad, "Download failed: " + (e.getMessage() != null ? e.getMessage() : "network error"));
        }
        }
        }
        });
        }

            @Override
            public void onError(String message) {
                finishFail(ad, "Could not resolve audio: " + message);
        }
        });
        }

    private long probeContentLength(String url) {
        // 1. Check clen= parameter in googlevideo URL first (instant, 0ms!)
        try {
            int idx = url.indexOf("clen=");
            if (idx >= 0) {
                int end = url.indexOf('&', idx);
                String val = end > idx ? url.substring(idx + 5, end) : url.substring(idx + 5);
                long parsed = Long.parseLong(val);
                if (parsed > 4096) return parsed;
        }
        } catch (Throwable ignored) {}

        // 2. Probe via Range bytes=0-0 (Flow / KaiTube DownloadService style)
        try {
            Request req = new Request.Builder()
                    .url(url)
                    .header("User-Agent", UA)
                    .header("Accept-Encoding", "identity")
                    .header("Range", "bytes=0-0")
            .build();
            try (Response resp = HTTP.newCall(req).execute()) {
                String cr = resp.header("Content-Range");
                if (cr != null && cr.contains("/")) {
                    long parsed = Long.parseLong(cr.substring(cr.indexOf('/') + 1).trim());
                if (parsed > 4096) return parsed;
        }
                String cl = resp.header("Content-Length");
                if (cl != null && resp.code() == 200) {
                    long parsed = Long.parseLong(cl.trim());
                if (parsed > 4096) return parsed;
        }
        }
        } catch (Throwable ignored) {}
        return -1L;
        }

    private void downloadRangeChunked(String url, File tmp, long totalBytes, ActiveDownload ad) throws Exception {
        long written = 0L;
        long lastUiMs = 0L;
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            while (written < totalBytes) {
                        if (ad.cancelled.get()) return;
                long end = Math.min(totalBytes - 1L, written + RANGE_CHUNK_BYTES - 1L);
                boolean chunkOk = false;
                Throwable lastErr = null;

                for (int attempt = 0; attempt < 3 && !chunkOk; attempt++) {
                        if (ad.cancelled.get()) return;
        try {
            Request req = new Request.Builder()
                    .url(url)
                    .header("User-Agent", UA)
                    .header("Accept-Encoding", "identity")
                                .header("Range", "bytes=" + written + "-" + end)
            .build();
            try (Response resp = HTTP.newCall(req).execute()) {
                            ResponseBody rb = resp.body();
                            if (!resp.isSuccessful() || rb == null) {
                                throw new Exception("HTTP " + resp.code());
        }
                            try (InputStream in = rb.byteStream()) {
                                byte[] buf = new byte[16384];
                                int n;
                                while ((n = in.read(buf)) != -1) {
                        if (ad.cancelled.get()) return;
                                    out.write(buf, 0, n);
                                    written += n;
                                    ad.downloadedBytes = written;
                                    ad.percent = (int) Math.min(100, (written * 100L) / totalBytes);
                                    ad.statusText = ad.percent + "% • " + UiKit.formatBytes(written)
                                            + " / " + UiKit.formatBytes(totalBytes);
                                    long now = System.currentTimeMillis();
                                    if (now - lastUiMs >= 350L) {
                                        lastUiMs = now;
                                        postProgressNotification(ad, false);
            notifyListeners();
        }
        }
        }
                            chunkOk = true;
        }
                    } catch (Throwable t) {
                        lastErr = t;
                        try { Thread.sleep(400L * (attempt + 1)); } catch (InterruptedException ignored) {}
        }
        }
                if (!chunkOk) {
                    throw new Exception(lastErr != null ? lastErr.getMessage() : "Chunk transfer failed");
        }
        }
            out.flush();
        }
        }

    private void downloadDirectStream(String url, File tmp, ActiveDownload ad) throws Exception {
        long lastUiMs = 0L;
            Request req = new Request.Builder()
                    .url(url)
                    .header("User-Agent", UA)
                    .header("Accept-Encoding", "identity")
            .build();
            try (Response resp = HTTP.newCall(req).execute()) {
                            ResponseBody rb = resp.body();
                            if (!resp.isSuccessful() || rb == null) {
                                throw new Exception("HTTP " + resp.code());
        }
            long total = rb.contentLength();
            ad.totalBytes = total;
        long written = 0L;
            try (InputStream in = rb.byteStream();
                 FileOutputStream out = new FileOutputStream(tmp)) {
                                byte[] buf = new byte[16384];
                                int n;
                                while ((n = in.read(buf)) != -1) {
                        if (ad.cancelled.get()) return;
                                    out.write(buf, 0, n);
                                    written += n;
                                    ad.downloadedBytes = written;
                    if (total > 0) {
                        ad.percent = (int) Math.min(100, (written * 100L) / total);
                                    ad.statusText = ad.percent + "% • " + UiKit.formatBytes(written)
                                + " / " + UiKit.formatBytes(total);
                            } else {
                        ad.statusText = UiKit.formatBytes(written) + " downloaded";
        }
                                    long now = System.currentTimeMillis();
                                    if (now - lastUiMs >= 350L) {
                                        lastUiMs = now;
                        postProgressNotification(ad, total <= 0);
            notifyListeners();
        }
        }
            out.flush();
        }
        }
        }

    private void finishFail(ActiveDownload ad, String msg) {
        synchronized (activeMap) {
            activeMap.remove(ad.videoId);
        }
        postErrorNotification(ad, msg);
        toast(msg);
            notifyListeners();
        }

    // ==================== ANDROID PROGRESS NOTIFICATIONS (FLOW STYLE) ====================

    private void ensureNotificationChannel() {
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                NotificationManager nm = (NotificationManager) appCtx.getSystemService(Context.NOTIFICATION_SERVICE);
                if (nm != null && nm.getNotificationChannel(NOTIF_CHANNEL_ID) == null) {
                    NotificationChannel ch = new NotificationChannel(
                            NOTIF_CHANNEL_ID, "Offline Music Downloads", NotificationManager.IMPORTANCE_LOW);
                    ch.setDescription("Progress notifications for KaiTube Offline Music downloads");
                    ch.setShowBadge(false);
                    nm.createNotificationChannel(ch);
        }
        }
        } catch (Throwable ignored) {}
        }

    private int notifIdFor(String videoId) {
        return 82000 + Math.abs(videoId.hashCode() % 9000);
        }

    private PendingIntent openOfflineLibraryIntent() {
        Intent i = new Intent(appCtx, MusicCollectionActivity.class);
        i.putExtra(MusicCollectionActivity.EXTRA_LOCAL_MODE, "offline");
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getActivity(appCtx, 8201, i, flags);
        }

    private void postProgressNotification(ActiveDownload ad, boolean indeterminate) {
        try {
                NotificationManager nm = (NotificationManager) appCtx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            Notification.Builder nb = Build.VERSION.SDK_INT >= 26
                    ? new Notification.Builder(appCtx, NOTIF_CHANNEL_ID)
                    : new Notification.Builder(appCtx);
            nb.setSmallIcon(R.drawable.ic_download)
                    .setContentTitle(ad.title)
                    .setContentText(ad.statusText)
                    .setOngoing(true)
                    .setOnlyAlertOnce(true)
                    .setContentIntent(openOfflineLibraryIntent())
                    .setProgress(100, ad.percent, indeterminate);
            nm.notify(notifIdFor(ad.videoId), nb.build());
        } catch (Throwable ignored) {}
        }

    private void postCompleteNotification(MusicModels.Track track, long bytes) {
        try {
                NotificationManager nm = (NotificationManager) appCtx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            Notification.Builder nb = Build.VERSION.SDK_INT >= 26
                    ? new Notification.Builder(appCtx, NOTIF_CHANNEL_ID)
                    : new Notification.Builder(appCtx);
            nb.setSmallIcon(R.drawable.ic_music)
                    .setContentTitle("Saved to Offline Music")
                    .setContentText(track.title + " • " + UiKit.formatBytes(bytes))
                    .setAutoCancel(true)
                    .setOngoing(false)
                    .setContentIntent(openOfflineLibraryIntent());
            nm.notify(notifIdFor(track.videoId), nb.build());
        } catch (Throwable ignored) {}
        }

    private void postErrorNotification(ActiveDownload ad, String err) {
        try {
                NotificationManager nm = (NotificationManager) appCtx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            Notification.Builder nb = Build.VERSION.SDK_INT >= 26
                    ? new Notification.Builder(appCtx, NOTIF_CHANNEL_ID)
                    : new Notification.Builder(appCtx);
            nb.setSmallIcon(R.drawable.ic_download)
                    .setContentTitle("Music download failed: " + ad.title)
                    .setContentText(err)
                    .setAutoCancel(true)
                    .setOngoing(false);
            nm.notify(notifIdFor(ad.videoId), nb.build());
        } catch (Throwable ignored) {}
        }

    private void cancelNotification(String videoId) {
        try {
                NotificationManager nm = (NotificationManager) appCtx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(notifIdFor(videoId));
        } catch (Throwable ignored) {}
        }

    // ==================== STREAM PICKER & INDEX ====================

    private String pickAudioUrl(KaiTubeModels.StreamDetails details, int qualityPref) {
        if (details == null) return "";
        List<KaiTubeModels.StreamFormat> audioList = details.audioFormats;
        if (audioList != null && !audioList.isEmpty()) {
            int idx;
            if (qualityPref == 0) idx = 0;
            else if (qualityPref == 2) idx = audioList.size() - 1;
            else idx = Math.min(audioList.size() - 1, audioList.size() / 2);
            KaiTubeModels.StreamFormat pick = audioList.get(idx);
            if (pick != null && pick.url != null && !pick.url.isEmpty()) return pick.url;
        }
        if (details.bestAudioUrl != null && !details.bestAudioUrl.isEmpty()) {
            return details.bestAudioUrl;
        }
        if (details.formats != null) {
            for (KaiTubeModels.StreamFormat f : details.formats) {
                if (f != null && f.audioUrl != null && !f.audioUrl.isEmpty()) return f.audioUrl;
        }
        }
        return "";
        }

    private synchronized void saveTrackIndex(MusicModels.Track track) {
        try {
            JSONArray oldArr = new JSONArray(prefs.getString(KEY_INDEX, "[]"));
            JSONArray newArr = new JSONArray();
            JSONObject obj = new JSONObject();
            obj.put("id", track.videoId);
            obj.put("title", track.title == null ? "" : track.title);
            obj.put("artist", track.artist == null ? "" : track.artist);
            obj.put("artistId", track.artistId == null ? "" : track.artistId);
            obj.put("thumb", track.highResThumb());
            obj.put("dur", track.durationSec);
            newArr.put(obj);

            for (int i = 0; i < oldArr.length(); i++) {
                JSONObject o = oldArr.optJSONObject(i);
                if (o != null && !track.videoId.equals(o.optString("id", ""))) {
                    newArr.put(o);
        }
        }
            prefs.edit().putString(KEY_INDEX, newArr.toString()).apply();
        } catch (Throwable ignored) {}
        }

    private boolean isOnWifi() {
        try {
            ConnectivityManager cm = (ConnectivityManager) appCtx.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return true;
            Network net = cm.getActiveNetwork();
            if (net == null) return false;
            NetworkCapabilities caps = cm.getNetworkCapabilities(net);
            return caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
        } catch (Throwable ignored) {
            return true;
        }
        }

    private void toast(final String msg) {
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                Toast.makeText(appCtx, msg, Toast.LENGTH_SHORT).show();
        }
        });
        }
        }
