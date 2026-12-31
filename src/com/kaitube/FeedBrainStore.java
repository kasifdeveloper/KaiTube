package com.kaitube;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Pure Java 8 port of Flow's Home Feed Brain persistence stores:
 *  - FeedImpressionLedger (30-min recount window, tiered anti-repetition decay, drop at 5+ sightings)
 *  - ChannelMemory completion EMA (alpha = 0.05, neutral = 0.50, dislike/not-interested penalty)
 *  - FeedExclusions (Not interested suppressed videos + Don't recommend blocked channels)
 */
public final class FeedBrainStore {

    private static final String PREFS_NAME = "kaitube_flow_brain_v1";
    private static final String KEY_IMPRESSIONS = "impressions_json";
    private static final String KEY_CHANNEL_EMA = "channel_ema_json";
    private static final String KEY_SUPPRESSED_VIDEOS = "suppressed_videos_json";
    private static final String KEY_BLOCKED_CHANNELS = "blocked_channels_json";
    private static final String KEY_COWATCH_EDGES = "cowatch_edges_json";

    public static final float AFFINITY_INCREMENT = 0.03f;
    public static final float AFFINITY_MAX = 1.0f;
    public static final float AFFINITY_MAX_BOOST = 0.15f;
    public static final float AFFINITY_BOOST_PER_PAIR = 0.05f;
    public static final int AFFINITY_MAX_ENTRIES = 400;
    public static final long SESSION_RESET_IDLE_MS = 120L * 60L * 1000L;

    // Flow FeedImpressionLedger & NeuroScoring constants
    public static final long RECOUNT_WINDOW_MS = 30L * 60L * 1000L;
    public static final int IMPRESSION_CACHE_MAX = 500;
    public static final int IMPRESSION_THRESHOLD_DROP = 5;
    public static final int IMPRESSION_THRESHOLD_HEAVY = 3;
    public static final int IMPRESSION_THRESHOLD_LIGHT = 1;
    public static final float IMPRESSION_PENALTY_HEAVY = 0.30f;
    public static final float IMPRESSION_PENALTY_LIGHT = 0.85f;

    public static final float CHANNEL_EMA_ALPHA = 0.05f;
    public static final float CHANNEL_EMA_NEUTRAL = 0.50f;
    public static final float NOT_INTERESTED_CHANNEL_FLOOR = 0.20f;
    public static final int MAX_CHANNEL_SCORES = 400;

    public static final int MAX_SUPPRESSED_VIDEOS = 400;
    public static final int MAX_BLOCKED_CHANNELS = 200;

    private static final class ImpressionEntry {
        int count;
        long lastShown;

        ImpressionEntry(int count, long lastShown) {
            this.count = count;
            this.lastShown = lastShown;
        }
    }

    // In-memory hot caches (synchronized) for <0.1ms lookups during feed rendering/ranking
    private static final Object LOCK = new Object();
    private static boolean loaded = false;
    private static final Map<String, ImpressionEntry> impressionsCache = new HashMap<>();
    private static final Map<String, Float> channelEmaCache = new HashMap<>();
    private static final Map<String, Long> suppressedVideosCache = new HashMap<>();
    private static final Set<String> blockedChannelsCache = new HashSet<>();
    private static final Map<String, Float> coWatchEdgesCache = new HashMap<>();
    private static final List<String> lastSessionKeys = new ArrayList<>();
    private static long lastSessionTs = 0L;

    private FeedBrainStore() {}

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    private static void ensureLoaded(Context ctx) {
        if (loaded || ctx == null) return;
        SharedPreferences sp = prefs(ctx);

        impressionsCache.clear();
        try {
            JSONObject obj = new JSONObject(sp.getString(KEY_IMPRESSIONS, "{}"));
            Iterator<String> it = obj.keys();
            while (it.hasNext()) {
                String k = it.next();
                JSONObject e = obj.optJSONObject(k);
                if (e != null) {
                    impressionsCache.put(k, new ImpressionEntry(e.optInt("c", 1), e.optLong("t", 0L)));
                }
            }
        } catch (Throwable ignored) {}

        channelEmaCache.clear();
        try {
            JSONObject obj = new JSONObject(sp.getString(KEY_CHANNEL_EMA, "{}"));
            Iterator<String> it = obj.keys();
            while (it.hasNext()) {
                String k = it.next();
                channelEmaCache.put(k, (float) obj.optDouble(k, CHANNEL_EMA_NEUTRAL));
            }
        } catch (Throwable ignored) {}

        suppressedVideosCache.clear();
        try {
            JSONObject obj = new JSONObject(sp.getString(KEY_SUPPRESSED_VIDEOS, "{}"));
            Iterator<String> it = obj.keys();
            while (it.hasNext()) {
                String k = it.next();
                suppressedVideosCache.put(k, obj.optLong(k, 0L));
            }
        } catch (Throwable ignored) {}

        blockedChannelsCache.clear();
        try {
            JSONObject obj = new JSONObject(sp.getString(KEY_BLOCKED_CHANNELS, "{}"));
            Iterator<String> it = obj.keys();
            while (it.hasNext()) {
                String k = it.next();
                if (k != null && !k.isEmpty()) blockedChannelsCache.add(k);
            }
        } catch (Throwable ignored) {}

        coWatchEdgesCache.clear();
        try {
            JSONObject obj = new JSONObject(sp.getString(KEY_COWATCH_EDGES, "{}"));
            Iterator<String> it = obj.keys();
            while (it.hasNext()) {
                String k = it.next();
                float val = (float) obj.optDouble(k, 0.0);
                if (val > 0.01f) coWatchEdgesCache.put(k, val);
            }
        } catch (Throwable ignored) {}

        loaded = true;
    }

    public static String normalizeChannelKey(String channelUrl, String channelName) {
        if (channelUrl != null && !channelUrl.trim().isEmpty()) {
            String u = channelUrl.trim().toLowerCase(Locale.ENGLISH);
            if (u.endsWith("/")) u = u.substring(0, u.length() - 1);
            return "u:" + u;
        }
        if (channelName != null && !channelName.trim().isEmpty()) {
            return "n:" + channelName.trim().toLowerCase(Locale.ENGLISH);
        }
        return "";
    }

    // ==================== 1. FEED IMPRESSION LEDGER ====================

    public static void recordImpressions(Context ctx, List<KaiTubeModels.VideoItem> items) {
        if (ctx == null || items == null || items.isEmpty() || ThemeManager.isIncognito(ctx)) return;
        long now = System.currentTimeMillis();
        synchronized (LOCK) {
            ensureLoaded(ctx);
            boolean dirty = false;
            Set<String> batchSeen = new HashSet<>();
            for (KaiTubeModels.VideoItem item : items) {
                if (item == null || item.id == null || item.id.isEmpty()) continue;
                if (!batchSeen.add(item.id)) continue;
                ImpressionEntry existing = impressionsCache.get(item.id);
                if (existing == null) {
                    impressionsCache.put(item.id, new ImpressionEntry(1, now));
                    dirty = true;
                } else if (now - existing.lastShown >= RECOUNT_WINDOW_MS) {
                    existing.count = Math.min(20, existing.count + 1);
                    existing.lastShown = now;
                    dirty = true;
                }
            }
            if (!dirty) return;
            if (impressionsCache.size() > IMPRESSION_CACHE_MAX) {
                List<Map.Entry<String, ImpressionEntry>> list = new ArrayList<>(impressionsCache.entrySet());
                Collections.sort(list, new Comparator<Map.Entry<String, ImpressionEntry>>() {
                    @Override
                    public int compare(Map.Entry<String, ImpressionEntry> a, Map.Entry<String, ImpressionEntry> b) {
                        return Long.compare(b.getValue().lastShown, a.getValue().lastShown);
                    }
                });
                impressionsCache.clear();
                for (int i = 0; i < Math.min(IMPRESSION_CACHE_MAX, list.size()); i++) {
                    impressionsCache.put(list.get(i).getKey(), list.get(i).getValue());
                }
            }
            saveImpressionsLocked(ctx);
        }
    }

    public static boolean shouldDropByImpressions(Context ctx, String videoId) {
        if (ctx == null || videoId == null || videoId.isEmpty()) return false;
        synchronized (LOCK) {
            ensureLoaded(ctx);
            ImpressionEntry e = impressionsCache.get(videoId);
            return e != null && e.count >= IMPRESSION_THRESHOLD_DROP;
        }
    }

    public static float getImpressionMultiplier(Context ctx, String videoId) {
        if (ctx == null || videoId == null || videoId.isEmpty()) return 1.0f;
        synchronized (LOCK) {
            ensureLoaded(ctx);
            ImpressionEntry e = impressionsCache.get(videoId);
            if (e == null || e.count <= 0) return 1.0f;
            if (e.count >= IMPRESSION_THRESHOLD_DROP) return 0.05f;
            if (e.count >= IMPRESSION_THRESHOLD_HEAVY) return IMPRESSION_PENALTY_HEAVY;
            if (e.count >= IMPRESSION_THRESHOLD_LIGHT) return IMPRESSION_PENALTY_LIGHT;
            return 1.0f;
        }
    }

    private static void saveImpressionsLocked(Context ctx) {
        JSONObject obj = new JSONObject();
        try {
            for (Map.Entry<String, ImpressionEntry> e : impressionsCache.entrySet()) {
                JSONObject o = new JSONObject();
                o.put("c", e.getValue().count);
                o.put("t", e.getValue().lastShown);
                obj.put(e.getKey(), o);
            }
        } catch (Throwable ignored) {}
        prefs(ctx).edit().putString(KEY_IMPRESSIONS, obj.toString()).apply();
    }

    // ==================== 2. CHANNEL COMPLETION EMA ====================

    public static void recordChannelCompletion(Context ctx, String channelUrl, String channelName, float completionRatio) {
        if (ctx == null || ThemeManager.isIncognito(ctx)) return;
        String key = normalizeChannelKey(channelUrl, channelName);
        if (key.isEmpty()) return;
        float clamped = Math.max(0.0f, Math.min(1.0f, completionRatio));
        synchronized (LOCK) {
            ensureLoaded(ctx);
            float prev = channelEmaCache.containsKey(key) ? channelEmaCache.get(key) : CHANNEL_EMA_NEUTRAL;
            float next = prev * (1.0f - CHANNEL_EMA_ALPHA) + clamped * CHANNEL_EMA_ALPHA;
            channelEmaCache.put(key, Math.max(0.05f, Math.min(1.0f, next)));
            if (channelEmaCache.size() > MAX_CHANNEL_SCORES) {
                Iterator<String> it = channelEmaCache.keySet().iterator();
                int removeCount = channelEmaCache.size() - MAX_CHANNEL_SCORES;
                while (it.hasNext() && removeCount-- > 0) {
                    it.next();
                    it.remove();
                }
            }
            saveChannelEmaLocked(ctx);
        }
    }

    public static void penalizeChannel(Context ctx, String channelUrl, String channelName, float factor) {
        if (ctx == null) return;
        String key = normalizeChannelKey(channelUrl, channelName);
        if (key.isEmpty()) return;
        synchronized (LOCK) {
            ensureLoaded(ctx);
            float prev = channelEmaCache.containsKey(key) ? channelEmaCache.get(key) : CHANNEL_EMA_NEUTRAL;
            float next = Math.max(NOT_INTERESTED_CHANNEL_FLOOR, prev * factor);
            channelEmaCache.put(key, next);
            saveChannelEmaLocked(ctx);
        }
    }

    public static float getChannelMultiplier(Context ctx, String channelUrl, String channelName) {
        if (ctx == null) return 1.0f;
        String key = normalizeChannelKey(channelUrl, channelName);
        if (key.isEmpty()) return 1.0f;
        synchronized (LOCK) {
            ensureLoaded(ctx);
            float ema = channelEmaCache.containsKey(key) ? channelEmaCache.get(key) : CHANNEL_EMA_NEUTRAL;
            // Neutral 0.50 -> 1.00x; high completion 0.90 -> 1.36x; poor completion 0.15 -> 0.685x
            return 0.55f + (0.90f * ema);
        }
    }

    private static void saveChannelEmaLocked(Context ctx) {
        JSONObject obj = new JSONObject();
        try {
            for (Map.Entry<String, Float> e : channelEmaCache.entrySet()) {
                obj.put(e.getKey(), e.getValue());
            }
        } catch (Throwable ignored) {}
        prefs(ctx).edit().putString(KEY_CHANNEL_EMA, obj.toString()).apply();
    }

    // ==================== 3. FEED EXCLUSIONS (NOT INTERESTED / BLOCK CHANNEL) ====================

    public static void suppressVideo(Context ctx, String videoId) {
        if (ctx == null || videoId == null || videoId.isEmpty()) return;
        long now = System.currentTimeMillis();
        synchronized (LOCK) {
            ensureLoaded(ctx);
            suppressedVideosCache.put(videoId, now);
            if (suppressedVideosCache.size() > MAX_SUPPRESSED_VIDEOS) {
                List<Map.Entry<String, Long>> list = new ArrayList<>(suppressedVideosCache.entrySet());
                Collections.sort(list, new Comparator<Map.Entry<String, Long>>() {
                    @Override
                    public int compare(Map.Entry<String, Long> a, Map.Entry<String, Long> b) {
                        return Long.compare(b.getValue(), a.getValue());
                    }
                });
                suppressedVideosCache.clear();
                for (int i = 0; i < Math.min(MAX_SUPPRESSED_VIDEOS, list.size()); i++) {
                    suppressedVideosCache.put(list.get(i).getKey(), list.get(i).getValue());
                }
            }
            saveSuppressedVideosLocked(ctx);
        }
    }

    public static void blockChannel(Context ctx, String channelUrl, String channelName) {
        if (ctx == null) return;
        synchronized (LOCK) {
            ensureLoaded(ctx);
            if (channelUrl != null && !channelUrl.trim().isEmpty()) {
                blockedChannelsCache.add(normalizeChannelKey(channelUrl, null));
            }
            if (channelName != null && !channelName.trim().isEmpty()) {
                blockedChannelsCache.add(normalizeChannelKey(null, channelName));
            }
            while (blockedChannelsCache.size() > MAX_BLOCKED_CHANNELS) {
                Iterator<String> it = blockedChannelsCache.iterator();
                if (it.hasNext()) {
                    it.next();
                    it.remove();
                } else {
                    break;
                }
            }
            saveBlockedChannelsLocked(ctx);
        }
    }

    public static boolean isHidden(Context ctx, KaiTubeModels.VideoItem item) {
        if (ctx == null || item == null) return false;
        synchronized (LOCK) {
            ensureLoaded(ctx);
            if (item.id != null && !item.id.isEmpty() && suppressedVideosCache.containsKey(item.id)) {
                return true;
            }
            if (item.channelUrl != null && !item.channelUrl.trim().isEmpty()) {
                if (blockedChannelsCache.contains(normalizeChannelKey(item.channelUrl, null))) {
                    return true;
                }
            }
            if (item.channelName != null && !item.channelName.trim().isEmpty()) {
                if (blockedChannelsCache.contains(normalizeChannelKey(null, item.channelName))) {
                    return true;
                }
            }
            return false;
        }
    }

    public static void filterExclusions(Context ctx, List<KaiTubeModels.VideoItem> items) {
        if (ctx == null || items == null || items.isEmpty()) return;
        Iterator<KaiTubeModels.VideoItem> it = items.iterator();
        while (it.hasNext()) {
            if (isHidden(ctx, it.next())) {
                it.remove();
            }
        }
    }

    private static void saveSuppressedVideosLocked(Context ctx) {
        JSONObject obj = new JSONObject();
        try {
            for (Map.Entry<String, Long> e : suppressedVideosCache.entrySet()) {
                obj.put(e.getKey(), e.getValue());
            }
        } catch (Throwable ignored) {}
        prefs(ctx).edit().putString(KEY_SUPPRESSED_VIDEOS, obj.toString()).apply();
    }

    private static void saveBlockedChannelsLocked(Context ctx) {
        JSONObject obj = new JSONObject();
        try {
            for (String k : blockedChannelsCache) {
                obj.put(k, 1);
            }
        } catch (Throwable ignored) {}
        prefs(ctx).edit().putString(KEY_BLOCKED_CHANNELS, obj.toString()).apply();
    }

    // ==================== 4. CO-WATCH SESSION AFFINITY GRAPH ====================

    private static String edgeKey(String a, String b) {
        return a.compareTo(b) <= 0 ? (a + "|" + b) : (b + "|" + a);
    }

    public static void recordCoWatchSession(Context ctx, List<String> currentKeys) {
        if (ctx == null || currentKeys == null || currentKeys.isEmpty() || ThemeManager.isIncognito(ctx)) return;
        long now = System.currentTimeMillis();
        synchronized (LOCK) {
            ensureLoaded(ctx);
            if (lastSessionTs > 0L && (now - lastSessionTs) > SESSION_RESET_IDLE_MS) {
                lastSessionKeys.clear();
            }
            boolean dirty = false;
            if (!lastSessionKeys.isEmpty()) {
                for (String prev : lastSessionKeys) {
                    for (String cur : currentKeys) {
                        if (prev.equals(cur)) continue;
                        String ek = edgeKey(prev, cur);
                        float prevW = coWatchEdgesCache.containsKey(ek) ? coWatchEdgesCache.get(ek) : 0f;
                        coWatchEdgesCache.put(ek, Math.min(AFFINITY_MAX, prevW + AFFINITY_INCREMENT));
                        dirty = true;
                    }
                }
            }
            lastSessionKeys.clear();
            for (int i = 0; i < Math.min(4, currentKeys.size()); i++) {
                lastSessionKeys.add(currentKeys.get(i));
            }
            lastSessionTs = now;
            if (!dirty) return;
            if (coWatchEdgesCache.size() > AFFINITY_MAX_ENTRIES) {
                List<Map.Entry<String, Float>> list = new ArrayList<>(coWatchEdgesCache.entrySet());
                Collections.sort(list, new Comparator<Map.Entry<String, Float>>() {
                    @Override
                    public int compare(Map.Entry<String, Float> a, Map.Entry<String, Float> b) {
                        return Float.compare(b.getValue(), a.getValue());
                    }
                });
                coWatchEdgesCache.clear();
                for (int i = 0; i < Math.min(300, list.size()); i++) {
                    coWatchEdgesCache.put(list.get(i).getKey(), list.get(i).getValue());
                }
            }
            saveCoWatchEdgesLocked(ctx);
        }
    }

    public static float getCoWatchBoost(Context ctx, List<String> candidateKeys) {
        if (ctx == null || candidateKeys == null || candidateKeys.isEmpty()) return 0f;
        long now = System.currentTimeMillis();
        synchronized (LOCK) {
            ensureLoaded(ctx);
            if (lastSessionKeys.isEmpty() || (now - lastSessionTs) > SESSION_RESET_IDLE_MS) return 0f;
            float boost = 0f;
            for (String s : lastSessionKeys) {
                for (String c : candidateKeys) {
                    if (s.equals(c)) continue;
                    Float w = coWatchEdgesCache.get(edgeKey(s, c));
                    if (w != null && w >= 0.02f) {
                        boost += Math.min(AFFINITY_BOOST_PER_PAIR, w * 0.25f);
                        if (boost >= AFFINITY_MAX_BOOST) return AFFINITY_MAX_BOOST;
                    }
                }
            }
            return Math.min(AFFINITY_MAX_BOOST, boost);
        }
    }

    private static void saveCoWatchEdgesLocked(Context ctx) {
        JSONObject obj = new JSONObject();
        try {
            for (Map.Entry<String, Float> e : coWatchEdgesCache.entrySet()) {
                if (e.getValue() >= 0.02f) obj.put(e.getKey(), e.getValue());
            }
        } catch (Throwable ignored) {}
        prefs(ctx).edit().putString(KEY_COWATCH_EDGES, obj.toString()).apply();
    }
}
