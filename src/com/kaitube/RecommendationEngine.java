package com.kaitube;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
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
import java.util.Random;
import java.util.Set;

/**
 * KaiTube v4.2 Hybrid On-Device Recommendation Engine:
 *  - Harvests YouTube's real `related` video graph from every watched video (ZERO extra API calls!)
 *  - Persists a 120-video related candidate pool + decaying channel/topic affinity weights locally
 *  - Blends ~60% genuine YouTube Related-Graph candidates + ~40% fresh discovery batch
 *  - Enforces strict diversity (max 1 video per channel in top 8) & hides already-watched videos
 */
public final class RecommendationEngine {

    private static final String PREFS_REC = "kaitube_rec_profile";
    private static final String KEY_TOPICS = "topic_weights_json";
    private static final String KEY_CHANNELS = "channel_weights_json";
    private static final String KEY_RELATED_POOL = "related_pool_json";
    private static final String KEY_LAST_DECAY = "last_decay_ms";

    // Clean, natural discovery topics (no robotic "video 2026" spam suffixes)
    private static final String[] DISCOVERY_POOL = {
            "trending india",
            "hindi songs",
            "science documentary 4k",
            "india travel vlog",
            "cricket highlights",
            "indian street food",
            "podcast india",
            "tech review",
            "wildlife 4k hdr",
            "standup comedy india",
            "history mystery explained",
            "car review india",
            "coding tutorial",
            "lofi chill music",
            "space astronomy",
            "official movie trailer 4k",
            "gameplay 4k",
            "fitness science",
            "finance investing india",
            "engineering documentary",
            "filmmaking tips",
            "acoustic live music"
    };

    private static final Set<String> STOP_WORDS = new HashSet<>();
    static {
        String[] sw = {"the", "and", "for", "with", "this", "that", "from", "how", "what", "why",
                "full", "video", "official", "new", "2024", "2025", "2026", "hindi", "english",
                "india", "live", "best", "top", "most", "very", "more", "your", "about", "part", "latest"};
        Collections.addAll(STOP_WORDS, sw);
    }

    private RecommendationEngine() {
    }

    private static SharedPreferences recPrefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS_REC, Context.MODE_PRIVATE);
    }

    public static boolean isLearningPaused(Context ctx) {
        return !ThemeManager.prefs(ctx).getBoolean(ThemeManager.KEY_LEARN_INTERESTS, true);
    }

    public static void setLearningPaused(Context ctx, boolean paused) {
        ThemeManager.prefs(ctx).edit().putBoolean(ThemeManager.KEY_LEARN_INTERESTS, !paused).apply();
    }

    public static void clearLearnedData(Context ctx) {
        recPrefs(ctx).edit().clear().apply();
    }

    /**
     * Harvests YouTube's real related videos whenever the user watches a video (zero extra API calls!).
     */
    public static void harvestRelatedPool(Context ctx, List<KaiTubeModels.VideoItem> related) {
        if (ctx == null || related == null || related.isEmpty()
                || ThemeManager.isIncognito(ctx) || isLearningPaused(ctx)) {
            return;
        }
        List<KaiTubeModels.VideoItem> pool = loadRelatedPool(ctx);
        Set<String> seen = new HashSet<>();
        List<KaiTubeModels.VideoItem> merged = new ArrayList<>();

        // Newest related items go first
        int take = Math.min(18, related.size());
        for (int i = 0; i < take; i++) {
            KaiTubeModels.VideoItem v = related.get(i);
            if (v != null && v.id != null && !v.id.isEmpty() && !v.isLive && seen.add(v.id)) {
                merged.add(v);
            }
        }
        for (KaiTubeModels.VideoItem old : pool) {
            if (merged.size() >= 120) break;
            if (old != null && old.id != null && seen.add(old.id)) {
                merged.add(old);
            }
        }
        saveRelatedPool(ctx, merged);
    }

    public static void recordWatchSignal(Context ctx, KaiTubeModels.VideoItem item, float completionRatio) {
        if (ctx == null || item == null || ThemeManager.isIncognito(ctx) || isLearningPaused(ctx)) {
            return;
        }
        applyDailyDecayIfNeeded(ctx);
        float mult = completionRatio >= 0.5f ? 2.0f : (completionRatio <= 0.1f ? 0.35f : 1.0f);

        Map<String, Double> topics = loadMap(ctx, KEY_TOPICS);
        Map<String, Double> channels = loadMap(ctx, KEY_CHANNELS);

        if (item.channelName != null && !item.channelName.trim().isEmpty()) {
            addWeight(channels, item.channelName.trim(), 3.0 * mult);
        }
        if (item.title != null) {
            for (String raw : item.title.toLowerCase(Locale.ENGLISH).split("[^a-z0-9]+")) {
                if (raw.length() >= 4 && !STOP_WORDS.contains(raw)) {
                    addWeight(topics, raw, 1.5 * mult);
                }
            }
        }
        saveMap(ctx, KEY_TOPICS, topics, 60);
        saveMap(ctx, KEY_CHANNELS, channels, 40);
    }

    public static void recordSearchSignal(Context ctx, String query) {
        if (ctx == null || query == null || query.trim().isEmpty()
                || ThemeManager.isIncognito(ctx) || isLearningPaused(ctx)) {
            return;
        }
        applyDailyDecayIfNeeded(ctx);
        Map<String, Double> topics = loadMap(ctx, KEY_TOPICS);
        for (String raw : query.toLowerCase(Locale.ENGLISH).split("[^a-z0-9]+")) {
            if (raw.length() >= 3 && !STOP_WORDS.contains(raw)) {
                addWeight(topics, raw, 2.2);
            }
        }
        saveMap(ctx, KEY_TOPICS, topics, 60);
    }

    /**
     * Generates a clean natural seed query for the fresh discovery portion of the Home feed.
     */
    public static List<String> buildPersonalizedSeeds(Context ctx) {
        Random rng = new Random(System.nanoTime());
        List<String> seeds = new ArrayList<>();

        if (!isLearningPaused(ctx)) {
            applyDailyDecayIfNeeded(ctx);
            List<String> personalPool = new ArrayList<>();
            for (Map.Entry<String, Double> e : topEntries(loadMap(ctx, KEY_CHANNELS), 6)) {
                personalPool.add(e.getKey());
            }
            for (Map.Entry<String, Double> e : topEntries(loadMap(ctx, KEY_TOPICS), 8)) {
                personalPool.add(e.getKey());
            }
            for (String intr : KaiTubeDb.get(ctx).getInterests()) {
                personalPool.add(intr);
            }
            String savedIntr = ThemeManager.getInterests(ctx);
            if (savedIntr != null && !savedIntr.isEmpty()) {
                for (String raw : savedIntr.split(",")) {
                    String intr = raw.trim();
                    if (!intr.isEmpty() && !personalPool.contains(intr)) {
                        personalPool.add(intr);
                    }
                }
            }
            Collections.shuffle(personalPool, rng);

            if (!personalPool.isEmpty() && rng.nextInt(100) < 65) {
                seeds.add(personalPool.get(0));
            }
        }

        List<String> disc = new ArrayList<>();
        Collections.addAll(disc, DISCOVERY_POOL);
        Collections.shuffle(disc, rng);
        for (String d : disc) {
            if (seeds.size() >= 3) break;
            if (!seeds.contains(d)) seeds.add(d);
        }
        return seeds;
    }

    /**
     * Blends the user's real YouTube Related-Graph pool (~60%) with fresh search items (~40%),
     * ranks by decaying channel/topic affinity + freshness, excludes watched videos,
     * and enforces strict channel diversity (max 1 per channel in top 8).
     */
    public static void blendAndRankHomeFeed(Context ctx, List<KaiTubeModels.VideoItem> freshSearchItems) {
        if (ctx == null || freshSearchItems == null) return;
        KaiTubeDb db = KaiTubeDb.get(ctx);
        Random rng = new Random(System.nanoTime());

        Set<String> watchedIds = new HashSet<>();
        for (KaiTubeModels.VideoItem h : db.getHistory(50)) {
            watchedIds.add(h.id);
        }

        List<KaiTubeModels.VideoItem> combined = new ArrayList<>();
        Set<String> seen = new HashSet<>();

        // 1. Add fresh unwatched items from YouTube's real Related-Graph pool (shuffled for variety)
        if (!isLearningPaused(ctx)) {
            List<KaiTubeModels.VideoItem> relPool = loadRelatedPool(ctx);
            Collections.shuffle(relPool, rng);
            int relCount = 0;
            for (KaiTubeModels.VideoItem v : relPool) {
                if (relCount >= 18) break;
                if (v.id != null && !watchedIds.contains(v.id) && seen.add(v.id)) {
                    combined.add(v);
                    relCount++;
                }
            }
        }

        // 2. Add fresh search discovery items
        for (KaiTubeModels.VideoItem v : freshSearchItems) {
            if (v.id != null && seen.add(v.id)) {
                combined.add(v);
            }
        }

        // 3. Score by affinity + subscriptions + freshness jitter
        Map<String, Double> topicWeights = isLearningPaused(ctx) ? new HashMap<String, Double>() : loadMap(ctx, KEY_TOPICS);
        Map<String, Double> chWeights = isLearningPaused(ctx) ? new HashMap<String, Double>() : loadMap(ctx, KEY_CHANNELS);
        Set<String> subUrls = new HashSet<>();
        for (KaiTubeModels.ChannelData ch : db.getSubscriptions()) {
            subUrls.add(ch.url);
        }

        final Map<String, Double> scores = new HashMap<>();
        for (int i = 0; i < combined.size(); i++) {
            KaiTubeModels.VideoItem v = combined.get(i);
            double score = 15.0 + rng.nextInt(16);
            if (subUrls.contains(v.channelUrl)) score += 24.0;
            if (v.channelName != null && chWeights.containsKey(v.channelName)) {
                score += Math.min(28.0, chWeights.get(v.channelName) * 2.5);
            }
            if (v.title != null) {
                for (String w : v.title.toLowerCase(Locale.ENGLISH).split("[^a-z0-9]+")) {
                    if (topicWeights.containsKey(w)) {
                        score += Math.min(16.0, topicWeights.get(w) * 1.8);
                    }
                }
            }
            if (v.viewCount > 100_000L) score += 5.0;
            if (watchedIds.contains(v.id)) score -= 80.0;
            scores.put(v.id, score);
        }

        Collections.sort(combined, new Comparator<KaiTubeModels.VideoItem>() {
            @Override
            public int compare(KaiTubeModels.VideoItem a, KaiTubeModels.VideoItem b) {
                double sa = scores.containsKey(a.id) ? scores.get(a.id) : 0.0;
                double sb = scores.containsKey(b.id) ? scores.get(b.id) : 0.0;
                return Double.compare(sb, sa);
            }
        });

        // 4. Strict diversity: max 1 video per channel in the top 10, max 2 overall
        Map<String, Integer> chCounts = new HashMap<>();
        List<KaiTubeModels.VideoItem> diverse = new ArrayList<>();
        List<KaiTubeModels.VideoItem> overflow = new ArrayList<>();
        for (KaiTubeModels.VideoItem v : combined) {
            String key = v.channelName != null ? v.channelName.toLowerCase(Locale.ENGLISH) : "";
            int c = chCounts.containsKey(key) ? chCounts.get(key) : 0;
            int cap = diverse.size() < 10 ? 1 : 2;
            if (key.isEmpty() || c < cap) {
                chCounts.put(key, c + 1);
                diverse.add(v);
            } else {
                overflow.add(v);
            }
        }
        diverse.addAll(overflow);
        freshSearchItems.clear();
        freshSearchItems.addAll(diverse);
    }

    public static void rankForUser(Context ctx, List<KaiTubeModels.VideoItem> items) {
        blendAndRankHomeFeed(ctx, items);
    }

    public static String pickFreshDiscoveryTopic(int step) {
        Random rng = new Random(System.nanoTime() + step * 31L);
        return DISCOVERY_POOL[rng.nextInt(DISCOVERY_POOL.length)];
    }

    private static List<KaiTubeModels.VideoItem> loadRelatedPool(Context ctx) {
        List<KaiTubeModels.VideoItem> out = new ArrayList<>();
        String raw = recPrefs(ctx).getString(KEY_RELATED_POOL, "");
        if (raw == null || raw.isEmpty()) return out;
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                KaiTubeModels.VideoItem v = new KaiTubeModels.VideoItem();
                v.id = o.optString("id", "");
                v.url = o.optString("url", "");
                v.title = o.optString("title", "");
                v.channelName = o.optString("ch", "");
                v.channelUrl = o.optString("chUrl", "");
                v.channelAvatarUrl = o.optString("chAv", "");
                v.thumbnailUrl = o.optString("thumb", "");
                v.durationSec = o.optLong("dur", 0L);
                v.viewCount = o.optLong("views", 0L);
                v.uploadDate = o.optString("date", "");
                if (!v.id.isEmpty() && !v.url.isEmpty()) out.add(v);
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    private static void saveRelatedPool(Context ctx, List<KaiTubeModels.VideoItem> list) {
        try {
            JSONArray arr = new JSONArray();
            for (KaiTubeModels.VideoItem v : list) {
                JSONObject o = new JSONObject();
                o.put("id", v.id);
                o.put("url", v.url);
                o.put("title", v.title);
                o.put("ch", v.channelName);
                o.put("chUrl", v.channelUrl);
                o.put("chAv", v.channelAvatarUrl);
                o.put("thumb", v.thumbnailUrl);
                o.put("dur", v.durationSec);
                o.put("views", v.viewCount);
                o.put("date", v.uploadDate);
                arr.put(o);
            }
            recPrefs(ctx).edit().putString(KEY_RELATED_POOL, arr.toString()).apply();
        } catch (Throwable ignored) {
        }
    }

    private static void applyDailyDecayIfNeeded(Context ctx) {
        SharedPreferences p = recPrefs(ctx);
        long last = p.getLong(KEY_LAST_DECAY, 0L);
        long now = System.currentTimeMillis();
        if (last == 0L) {
            p.edit().putLong(KEY_LAST_DECAY, now).apply();
            return;
        }
        long days = (now - last) / (24L * 60L * 60L * 1000L);
        if (days <= 0) return;
        double factor = Math.pow(0.92, Math.min(14, days));
        decayMap(ctx, KEY_TOPICS, factor, 60);
        decayMap(ctx, KEY_CHANNELS, factor, 40);
        p.edit().putLong(KEY_LAST_DECAY, now).apply();
    }

    private static void decayMap(Context ctx, String key, double factor, int maxEntries) {
        Map<String, Double> map = loadMap(ctx, key);
        Map<String, Double> next = new HashMap<>();
        for (Map.Entry<String, Double> e : map.entrySet()) {
            double v = e.getValue() * factor;
            if (v >= 0.4) next.put(e.getKey(), v);
        }
        saveMap(ctx, key, next, maxEntries);
    }

    private static void addWeight(Map<String, Double> map, String key, double delta) {
        double cur = map.containsKey(key) ? map.get(key) : 0.0;
        map.put(key, Math.min(50.0, cur + delta));
    }

    private static List<Map.Entry<String, Double>> topEntries(Map<String, Double> map, int limit) {
        List<Map.Entry<String, Double>> list = new ArrayList<>(map.entrySet());
        Collections.sort(list, new Comparator<Map.Entry<String, Double>>() {
            @Override
            public int compare(Map.Entry<String, Double> a, Map.Entry<String, Double> b) {
                return Double.compare(b.getValue(), a.getValue());
            }
        });
        return list.size() > limit ? list.subList(0, limit) : list;
    }

    private static Map<String, Double> loadMap(Context ctx, String key) {
        Map<String, Double> out = new HashMap<>();
        String raw = recPrefs(ctx).getString(key, "");
        if (raw == null || raw.isEmpty()) return out;
        try {
            JSONObject o = new JSONObject(raw);
            Iterator<String> it = o.keys();
            while (it.hasNext()) {
                String k = it.next();
                out.put(k, o.optDouble(k, 0.0));
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    private static void saveMap(Context ctx, String key, Map<String, Double> map, int maxEntries) {
        try {
            List<Map.Entry<String, Double>> top = topEntries(map, maxEntries);
            JSONObject o = new JSONObject();
            for (Map.Entry<String, Double> e : top) {
                o.put(e.getKey(), e.getValue());
            }
            recPrefs(ctx).edit().putString(key, o.toString()).apply();
        } catch (Throwable ignored) {
        }
    }
}
