package com.kaitube;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.File;
import java.io.FileOutputStream;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Comparator;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * High-speed Memory + Disk cached async image loader:
 *  - LIFO 12-thread pool so the current visible screen (Search / Feed / Related) loads first.
 *  - Smart sizing: loadAvatar() fetches crisp 176-240px DPs (never 1200px), load() uses
 *    YouTube's edge-cached CDN URLs directly with a single hqdefault fallback (zero 4-hop 404 waterfall),
 *    and loadHero()/loadBitmapSync() preserves full 1280px HD for player & banner art.
 *  - Per-URL in-flight coalescing + bounded 60MB/450-file disk cache.
 */
public final class ImageLoader {

    private static final class LifoDeque<T> extends LinkedBlockingDeque<T> {
        @Override
        public boolean offer(T e) {
            return super.offerFirst(e);
        }
    }

    private static final ExecutorService POOL = new ThreadPoolExecutor(
            12, 12, 30L, TimeUnit.SECONDS, new LifoDeque<Runnable>());
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final LruCache<String, Bitmap> CACHE;
    private static final LruCache<String, Bitmap> HERO_CACHE;
    private static final java.util.Set<String> PREFETCH_IN_FLIGHT =
            java.util.Collections.synchronizedSet(new java.util.HashSet<String>());
    private static final ConcurrentHashMap<String, Object> IN_FLIGHT_LOCKS =
            new ConcurrentHashMap<String, Object>();

    private static final int MAX_DIM_PX = 1280;
    private static final int THUMB_DIM_PX = 1080;
    private static final int AVATAR_DEFAULT_PX = 192;
    private static final int MAX_DISK_FILES = 450;
    private static final long MAX_DISK_BYTES = 60L * 1024L * 1024L;

    private static volatile File diskCacheDir;
    private static volatile boolean diskTrimScheduled = false;
    private static volatile okhttp3.OkHttpClient fastImageClient;

    static {
        ((ThreadPoolExecutor) POOL).allowCoreThreadTimeOut(true);
        int maxKb = (int) (Runtime.getRuntime().maxMemory() / 1024L);
        CACHE = new LruCache<String, Bitmap>(Math.max(16384, maxKb / 4)) {
            @Override
            protected int sizeOf(String key, Bitmap value) {
                return value.getByteCount() / 1024;
            }
        };
        HERO_CACHE = new LruCache<String, Bitmap>(Math.max(10240, maxKb / 8)) {
            @Override
            protected int sizeOf(String key, Bitmap value) {
                return value.getByteCount() / 1024;
            }
        };
    }

    private ImageLoader() {
    }

    public static void init(Context ctx) {
        if (ctx != null && diskCacheDir == null) {
            File dir = new File(ctx.getApplicationContext().getCacheDir(), "thumbs");
            if (!dir.exists()) dir.mkdirs();
            diskCacheDir = dir;
            scheduleDiskTrim(dir);
        }
    }

    private static void scheduleDiskTrim(final File dir) {
        if (diskTrimScheduled || dir == null) return;
        diskTrimScheduled = true;
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    File[] files = dir.listFiles();
                    if (files == null || files.length <= MAX_DISK_FILES) return;
                    long totalBytes = 0L;
                    for (File f : files) totalBytes += f.length();
                    if (files.length <= MAX_DISK_FILES && totalBytes <= MAX_DISK_BYTES) return;
                    Arrays.sort(files, new Comparator<File>() {
                        @Override
                        public int compare(File a, File b) {
                            return Long.compare(a.lastModified(), b.lastModified());
                        }
                    });
                    int remaining = files.length;
                    for (File f : files) {
                        if (remaining <= 300 && totalBytes <= (MAX_DISK_BYTES * 3L) / 4L) break;
                        long len = f.length();
                        if (f.delete()) {
                            remaining--;
                            totalBytes -= len;
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
        }, "kaitube-thumb-trim");
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    private static okhttp3.OkHttpClient getImageClient() {
        okhttp3.OkHttpClient c = fastImageClient;
        if (c == null) {
            synchronized (ImageLoader.class) {
                c = fastImageClient;
                if (c == null) {
                    okhttp3.Dispatcher imgDispatcher = new okhttp3.Dispatcher();
                    imgDispatcher.setMaxRequests(96);
                    imgDispatcher.setMaxRequestsPerHost(32);
                    c = new okhttp3.OkHttpClient.Builder()
                            .dispatcher(imgDispatcher)
                            .connectionPool(new okhttp3.ConnectionPool(20, 5, TimeUnit.MINUTES))
                            .dns(okhttp3.Dns.SYSTEM)
                            .connectTimeout(8, TimeUnit.SECONDS)
                            .readTimeout(10, TimeUnit.SECONDS)
                            .writeTimeout(8, TimeUnit.SECONDS)
                            .followRedirects(true)
                            .retryOnConnectionFailure(true)
                            .build();
                    fastImageClient = c;
                }
            }
        }
        return c;
    }

    private static void stopShimmer(ImageView view) {
        if (view != null && view.getBackground() instanceof ShimmerDrawable) {
            ((ShimmerDrawable) view.getBackground()).stop();
            view.setBackground(null);
        }
    }

    private static String extractYoutubeVideoId(String u) {
        int viIdx = u.indexOf("/vi_webp/");
        int idStart = (viIdx >= 0) ? (viIdx + 9) : -1;
        if (idStart < 0) {
            int vIdx = u.indexOf("/vi/");
            if (vIdx >= 0) idStart = vIdx + 4;
        }
        if (idStart > 0 && idStart < u.length()) {
            int slash = u.indexOf('/', idStart);
            String vid = (slash > idStart) ? u.substring(idStart, slash) : "";
            if (vid.length() >= 8 && vid.length() <= 16) return vid;
        }
        return "";
    }

    /**
     * Resolves YouTube / Google CDN URLs with smart sizing:
     *  - large=true (Player hero / banner): upgrades to maxresdefault.jpg or =w1200/=s1200.
     *  - large=false (Feed / Search / Related cards): preserves YouTube's edge-cached ?sqp=
     *    thumbnail URLs for instant 200 OK hits, upgrading only tiny default/mqdefault to hqdefault.
     */
    public static String upgradeUrl(String url, boolean large) {
        if (url == null || url.isEmpty()) return "";
        String u = url.trim();
        if (u.startsWith("//")) u = "https:" + u;

        if (u.contains("lh3.googleusercontent.com")
                || u.contains("yt3.ggpht.com")
                || u.contains("yt3.googleusercontent.com")) {
            String targetWh = large ? "=w1200-h1200-l95-rj" : "=w544-h544-l90-rj";
            String targetS = large ? "=s1200-c-k-c0x00ffffff-no-rj" : "=s400-c-k-c0x00ffffff-no-rj";
            if (u.matches(".*=w\\d+-h\\d+.*")) {
                return u.replaceAll("=w\\d+-h\\d+[^&\\s]*", targetWh);
            }
            if (u.matches(".*=s\\d+.*")) {
                return u.replaceAll("=s\\d+[^&\\s]*", targetS);
            }
            return u;
        }

        if (u.contains("ytimg.com/vi/") || u.contains("ytimg.com/vi_webp/") || u.contains("img.youtube.com/vi/")) {
            String vid = extractYoutubeVideoId(u);
            if (large) {
                if (!vid.isEmpty()) {
                    return "https://i.ytimg.com/vi/" + vid + "/maxresdefault.jpg";
                }
                int q = u.indexOf('?');
                String clean = q > 0 ? u.substring(0, q) : u;
                return clean.replace("/hqdefault.jpg", "/maxresdefault.jpg")
                        .replace("/sddefault.jpg", "/maxresdefault.jpg")
                        .replace("/mqdefault.jpg", "/maxresdefault.jpg")
                        .replace("/default.jpg", "/maxresdefault.jpg");
            }
            // Card mode: keep YouTube's warm edge-cached URL (hq720/hqdefault/vi_webp with ?sqp=)
            // unless it is tiny default.jpg / mqdefault.jpg.
            if (u.contains("/default.jpg") || u.contains("/mqdefault.jpg")
                    || u.contains("/default.webp") || u.contains("/mqdefault.webp")) {
                if (!vid.isEmpty()) {
                    return "https://i.ytimg.com/vi/" + vid + "/hqdefault.jpg";
                }
            }
            return u;
        }
        return u;
    }

    private static String resolveAvatarUrl(String rawUrl, int targetPx) {
        if (rawUrl == null || rawUrl.isEmpty()) return "";
        String u = rawUrl.trim();
        if (u.startsWith("//")) u = "https:" + u;
        int s = Math.max(176, Math.min(320, targetPx));
        if (u.contains("lh3.googleusercontent.com")
                || u.contains("yt3.ggpht.com")
                || u.contains("yt3.googleusercontent.com")) {
            if (u.matches(".*=w\\d+-h\\d+.*")) {
                return u.replaceAll("=w\\d+-h\\d+[^&\\s]*", "=w" + s + "-h" + s + "-l90-rj");
            }
            if (u.matches(".*=s\\d+.*")) {
                return u.replaceAll("=s\\d+[^&\\s]*", "=s" + s + "-c-k-c0x00ffffff-no-rj");
            }
        }
        return u;
    }

    /** Fast card/list image loader (edge-cached CDN URL, 540px decode, instant LIFO priority). */
    public static void load(final ImageView view, final String rawUrl) {
        if (view == null || rawUrl == null || rawUrl.isEmpty()) return;
        loadInternal(view, upgradeUrl(rawUrl, false), THUMB_DIM_PX, false);
    }

    /** Full-HD hero/banner image loader (1280px maxresdefault / w1200). */
    public static void loadHero(final ImageView view, final String rawUrl) {
        if (view == null || rawUrl == null || rawUrl.isEmpty()) return;
        loadInternal(view, upgradeUrl(rawUrl, true), MAX_DIM_PX, true);
    }

    /** Fast 256px list-row thumbnail loader with automatic fallback URL (18x less RAM, zero blank rows). */
    public static void loadThumb(final ImageView view, final String primaryUrl, final String fallbackUrl) {
        if (view == null) return;
        final String p = (primaryUrl != null && !primaryUrl.trim().isEmpty()) ? upgradeUrl(primaryUrl, false) : "";
        final String fb = (fallbackUrl != null && !fallbackUrl.trim().isEmpty()) ? upgradeUrl(fallbackUrl, false) : "";
        final String first = !p.isEmpty() ? p : fb;
        if (first.isEmpty()) return;
        final String second = (!p.isEmpty() && !fb.isEmpty() && !fb.equals(p)) ? fb : "";
        final int decodeMaxPx = 256;
        if (diskCacheDir == null && view.getContext() != null) {
            init(view.getContext());
        }
        final String cacheKey = first + "@" + decodeMaxPx;
        view.setTag(first);
        Bitmap cached = CACHE.get(cacheKey);
        if (cached == null) cached = CACHE.get(first);
        if (cached == null && !second.isEmpty()) {
            cached = CACHE.get(second + "@" + decodeMaxPx);
            if (cached == null) cached = CACHE.get(second);
        }
        if (cached != null && !cached.isRecycled()) {
            stopShimmer(view);
            view.setBackground(null);
            view.setAlpha(1f);
            view.setImageBitmap(cached);
            return;
        }
        stopShimmer(view);
        view.setImageBitmap(null);
        boolean isLight = view.getContext() != null && ThemeManager.isLight(view.getContext());
        view.setBackgroundColor(isLight ? 0xFFE8E8EE : 0xFF1A1A22);

        POOL.execute(new Runnable() {
            @Override
            public void run() {
                if (!first.equals(view.getTag())) return;
                Bitmap ready = loadBitmapSyncInternal(first, decodeMaxPx, cacheKey, false);
                if (ready == null && !second.isEmpty()) {
                    ready = loadBitmapSyncInternal(second, decodeMaxPx, second + "@" + decodeMaxPx, false);
                }
                if (ready != null) {
                    final Bitmap finalBmp = ready;
                    MAIN.post(new Runnable() {
                        @Override
                        public void run() {
                            if (first.equals(view.getTag())) {
                                view.setBackground(null);
                                view.setImageBitmap(finalBmp);
                                view.setAlpha(0f);
                                view.animate().alpha(1f).setDuration(95).start();
                            }
                        }
                    });
                }
            }
        });
    }

    /** Dedicated fast circular channel avatar loader (176-240px, never upscaled to 1200px). */
    public static void loadAvatar(final ImageView view, final String rawUrl, int sizeDp) {
        if (view == null || rawUrl == null || rawUrl.isEmpty()) return;
        int targetPx = (sizeDp >= 56) ? 240 : 176;
        loadInternal(view, resolveAvatarUrl(rawUrl, targetPx), targetPx, false);
    }

    private static void loadInternal(final ImageView view, final String url,
                                     final int decodeMaxPx, final boolean heroFallbackChain) {
        if (view == null || url == null || url.isEmpty()) return;
        if (diskCacheDir == null && view.getContext() != null) {
            init(view.getContext());
        }
        final String cacheKey = (decodeMaxPx >= MAX_DIM_PX)
                ? url
                : (url + "@" + decodeMaxPx);

        view.setTag(url);
        Bitmap cached = CACHE.get(cacheKey);
        if (cached == null && decodeMaxPx < MAX_DIM_PX) {
            cached = CACHE.get(url);
        }
        if (cached != null && !cached.isRecycled()) {
            stopShimmer(view);
            view.setBackground(null);
            view.setAlpha(1f);
            view.setImageBitmap(cached);
            return;
        }

        // Ultra-lightweight static placeholder (zero per-card 60fps animator overhead)
        stopShimmer(view);
        view.setImageBitmap(null);
        boolean isLight = view.getContext() != null && ThemeManager.isLight(view.getContext());
        view.setBackgroundColor(isLight ? 0xFFE8E8EE : 0xFF1A1A22);

        POOL.execute(new Runnable() {
            @Override
            public void run() {
                if (!url.equals(view.getTag())) return;
                final Bitmap ready = loadBitmapSyncInternal(url, decodeMaxPx, cacheKey, heroFallbackChain);
                if (ready != null) {
                    MAIN.post(new Runnable() {
                        @Override
                        public void run() {
                            if (url.equals(view.getTag())) {
                                view.setBackground(null);
                                view.setImageBitmap(ready);
                                view.setAlpha(0f);
                                view.animate().alpha(1f).setDuration(95).start();
                            }
                        }
                    });
                }
            }
        });
    }

    /**
     * Loads a crisp HD bitmap synchronously (for MediaSession lock-screen / Bluetooth art / Player Hero).
     */
    public static Bitmap loadBitmapSync(String url) {
        String resolved = upgradeUrl(url, true);
        return loadBitmapSyncInternal(resolved, MAX_DIM_PX, resolved, true);
    }

    /** 0ms synchronous RAM lookup for already square-cropped HD player artwork. */
    public static Bitmap getCachedHeroArt(String rawUrl) {
        String resolved = upgradeUrl(rawUrl, true);
        if (resolved.isEmpty()) return null;
        Bitmap b = HERO_CACHE.get(resolved);
        return (b != null && !b.isRecycled()) ? b : null;
    }

    /** Stores square-cropped HD player artwork in RAM for 0ms Next/Prev switches. */
    public static void putCachedHeroArt(String rawUrl, Bitmap bmp) {
        if (bmp == null || bmp.isRecycled()) return;
        String resolved = upgradeUrl(rawUrl, true);
        if (!resolved.isEmpty()) {
            HERO_CACHE.put(resolved, bmp);
        }
    }

    /** 0ms synchronous RAM lookup for any cached version (cropped hero, full HD, or card thumb preview). */
    public static Bitmap getCachedAnyThumb(String rawUrl) {
        if (rawUrl == null || rawUrl.isEmpty()) return null;
        String large = upgradeUrl(rawUrl, true);
        Bitmap b = HERO_CACHE.get(large);
        if (b != null && !b.isRecycled()) return b;
        b = CACHE.get(large);
        if (b != null && !b.isRecycled()) return b;
        String small = upgradeUrl(rawUrl, false);
        b = CACHE.get(small + "@" + THUMB_DIM_PX);
        if (b != null && !b.isRecycled()) return b;
        b = CACHE.get(small);
        if (b != null && !b.isRecycled()) return b;
        b = CACHE.get(large + "@" + THUMB_DIM_PX);
        return (b != null && !b.isRecycled()) ? b : null;
    }

    /** Background pre-download + square-crop of upcoming track artwork into HERO_CACHE. */
    public static void prefetchHeroArt(final String rawUrl) {
        final String resolved = upgradeUrl(rawUrl, true);
        if (resolved.isEmpty()) return;
        Bitmap existing = HERO_CACHE.get(resolved);
        if (existing != null && !existing.isRecycled()) return;
        if (!PREFETCH_IN_FLIGHT.add(resolved)) return;
        POOL.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    Bitmap raw = loadBitmapSyncInternal(resolved, MAX_DIM_PX, resolved, true);
                    if (raw != null && !raw.isRecycled()) {
                        Bitmap cropped = PlaybackService.cropToSquareArt(raw);
                        if (cropped != null && !cropped.isRecycled()) {
                            HERO_CACHE.put(resolved, cropped);
                        }
                    }
                } catch (Throwable ignored) {
                } finally {
                    PREFETCH_IN_FLIGHT.remove(resolved);
                }
            }
        });
    }

    private static Bitmap loadBitmapSyncInternal(String url, int maxDimPx, String cacheKey,
                                                 boolean heroFallbackChain) {
        if (url == null || url.isEmpty()) return null;
        Bitmap cached = CACHE.get(cacheKey);
        if (cached != null && !cached.isRecycled()) return cached;

        Object lock = new Object();
        Object existingLock = IN_FLIGHT_LOCKS.putIfAbsent(url, lock);
        if (existingLock != null) lock = existingLock;

        synchronized (lock) {
            try {
                cached = CACHE.get(cacheKey);
                if (cached != null && !cached.isRecycled()) return cached;

                Bitmap bmp = readFromDisk(url, maxDimPx);
                if (bmp == null) {
                    byte[] raw = fetchBytes(url);
                    if (raw != null && raw.length < 2500 && url.contains("maxresdefault")) {
                        raw = null;
                    }
                    if (raw == null) {
                        String vid = extractYoutubeVideoId(url);
                        if (heroFallbackChain && url.contains("maxresdefault")) {
                            String hq720 = !vid.isEmpty()
                                    ? ("https://i.ytimg.com/vi/" + vid + "/hq720.jpg")
                                    : url.replace("maxresdefault", "hq720");
                            raw = fetchBytes(hq720);
                            if (raw != null && raw.length < 2500) raw = null;
                        }
                        if (raw == null && !vid.isEmpty() && !url.endsWith("/hqdefault.jpg")) {
                            raw = fetchBytes("https://i.ytimg.com/vi/" + vid + "/hqdefault.jpg");
                        }
                    }
                    if (raw != null && raw.length > 0) {
                        bmp = decodeCrisp(raw, maxDimPx);
                        if (bmp != null) {
                            writeToDisk(url, raw);
                        }
                    }
                }
                if (bmp != null) {
                    CACHE.put(cacheKey, bmp);
                }
                return bmp;
            } finally {
                IN_FLIGHT_LOCKS.remove(url, lock);
            }
        }
    }

    private static Bitmap readFromDisk(String url, int maxDimPx) {
        try {
            File f = cacheFileFor(url);
            if (f == null || !f.exists() || f.length() == 0) return null;
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getAbsolutePath(), bounds);
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = calcSample(bounds.outWidth, bounds.outHeight, maxDimPx);
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
            return BitmapFactory.decodeFile(f.getAbsolutePath(), opts);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void writeToDisk(String url, byte[] data) {
        try {
            File f = cacheFileFor(url);
            if (f == null) return;
            FileOutputStream fos = new FileOutputStream(f);
            fos.write(data);
            fos.close();
        } catch (Throwable ignored) {
        }
    }

    private static File cacheFileFor(String url) {
        if (diskCacheDir == null) return null;
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] d = md.digest(url.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b & 0xff));
            return new File(diskCacheDir, sb.toString() + ".img");
        } catch (Throwable ignored) {
            return new File(diskCacheDir, Math.abs(url.hashCode()) + ".img");
        }
    }

    private static byte[] fetchBytes(String url) {
        okhttp3.Response resp = null;
        try {
            okhttp3.Request req = new okhttp3.Request.Builder()
                    .url(url)
                    .header("User-Agent", OkHttpDownloader.MOBILE_USER_AGENT)
                    .build();
            resp = getImageClient().newCall(req).execute();
            if (!resp.isSuccessful() || resp.body() == null) return null;
            return resp.body().bytes();
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (resp != null) {
                try { resp.close(); } catch (Throwable ignored) {}
            }
        }
    }

    private static Bitmap decodeCrisp(byte[] data, int maxDimPx) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, bounds);
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = calcSample(bounds.outWidth, bounds.outHeight, maxDimPx);
        opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
        return BitmapFactory.decodeByteArray(data, 0, data.length, opts);
    }

    private static int calcSample(int w, int h, int maxDimPx) {
        int sample = 1;
        while (w / sample > maxDimPx || h / sample > maxDimPx) {
            sample *= 2;
        }
        return sample;
    }
}
