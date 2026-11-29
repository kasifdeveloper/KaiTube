package com.kaitube;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.view.animation.AlphaAnimation;
import android.view.animation.Animation;
import android.widget.ImageView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Crisp HD Memory + Disk cached async thumbnail loader (ARGB_8888, up to 1280px,
 * automatic hq720 -> hqdefault fallback, plus synchronous fetchBitmap for MediaSession art).
 */
public final class ImageLoader {

    private static final ExecutorService POOL = Executors.newFixedThreadPool(12);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final LruCache<String, Bitmap> CACHE;
    private static final int MAX_DIM_PX = 1280;
    private static volatile File diskCacheDir;

    static {
        int maxKb = (int) (Runtime.getRuntime().maxMemory() / 1024L);
        CACHE = new LruCache<String, Bitmap>(Math.max(12288, maxKb / 5)) {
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
        }
    }

    private static void stopShimmer(ImageView view) {
        if (view != null && view.getBackground() instanceof ShimmerDrawable) {
            ((ShimmerDrawable) view.getBackground()).stop();
            view.setBackground(null);
        }
    }

    public static void load(final ImageView view, final String url) {
        if (view == null || url == null || url.isEmpty()) return;
        if (diskCacheDir == null && view.getContext() != null) {
            init(view.getContext());
        }
        view.setTag(url);
        Bitmap cached = CACHE.get(url);
        if (cached != null && !cached.isRecycled()) {
            stopShimmer(view);
            view.setAlpha(1f);
            view.setImageBitmap(cached);
            return;
        }
        // Diagonal sweeping LinearGradient skeleton shimmer while loading
        stopShimmer(view);
        view.setImageBitmap(null);
        boolean isLight = view.getContext() != null && ThemeManager.isLight(view.getContext());
        int baseCol = isLight ? 0xFFE6E6EC : 0xFF1A1A21;
        ShimmerDrawable shimmer = new ShimmerDrawable(baseCol, 0f, isLight);
        view.setBackground(shimmer);

        POOL.execute(new Runnable() {
            @Override
            public void run() {
                final Bitmap ready = loadBitmapSync(url);
                if (ready != null) {
                    MAIN.post(new Runnable() {
                        @Override
                        public void run() {
                            if (url.equals(view.getTag())) {
                                stopShimmer(view);
                                view.setImageBitmap(ready);
                                view.setAlpha(0f);
                                view.animate().alpha(1f).setDuration(180).start();
                            }
                        }
                    });
                }
            }
        });
    }

    /**
     * Loads a crisp HD bitmap synchronously (for MediaSession lock-screen / Bluetooth art).
     */
    public static Bitmap loadBitmapSync(String url) {
        if (url == null || url.isEmpty()) return null;
        Bitmap cached = CACHE.get(url);
        if (cached != null && !cached.isRecycled()) return cached;

        Bitmap bmp = readFromDisk(url);
        if (bmp == null) {
            byte[] raw = fetchBytes(url);
            if (raw == null && url.contains("maxresdefault")) {
                raw = fetchBytes(url.replace("maxresdefault", "hq720"));
            }
            if (raw == null && (url.contains("hq720") || url.contains("maxresdefault"))) {
                raw = fetchBytes(url.replace("maxresdefault", "hqdefault").replace("hq720", "hqdefault"));
            }
            if (raw != null && raw.length > 0) {
                bmp = decodeCrisp(raw);
                if (bmp != null) {
                    writeToDisk(url, raw);
                }
            }
        }
        if (bmp != null) {
            CACHE.put(url, bmp);
        }
        return bmp;
    }

    private static Bitmap readFromDisk(String url) {
        try {
            File f = cacheFileFor(url);
            if (f == null || !f.exists() || f.length() == 0) return null;
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getAbsolutePath(), bounds);
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = calcSample(bounds.outWidth, bounds.outHeight);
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
            okhttp3.OkHttpClient client = YouTubeRepository.getDownloader().getClient();
            okhttp3.Request req = new okhttp3.Request.Builder()
                    .url(url)
                    .header("User-Agent", OkHttpDownloader.MOBILE_USER_AGENT)
                    .build();
            resp = client.newCall(req).execute();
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

    private static Bitmap decodeCrisp(byte[] data) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, bounds);
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = calcSample(bounds.outWidth, bounds.outHeight);
        opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
        return BitmapFactory.decodeByteArray(data, 0, data.length, opts);
    }

    private static int calcSample(int w, int h) {
        int sample = 1;
        while (w / sample > MAX_DIM_PX || h / sample > MAX_DIM_PX) {
            sample *= 2;
        }
        return sample;
    }
}
