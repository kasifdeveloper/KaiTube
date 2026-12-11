package com.kaitube;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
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
 * KaiTube Neuro Vector-Graph Hybrid Recommendation Engine (Pure Java 8):
 *  - NeuroTopicCatalog: 7 hierarchical content domains + adjacent-topic discovery graph
 *  - NeuroTokenizer: unigram TF vectors, catalog domain mapping (1.5f), bigram topic phrases (1.2f)
 *  - NeuroVectorMath: Cosine similarity (A . B) / (||A|| * ||B||) & centroid EMA updates
 *  - NeuroScoring: (CosineSimilarity * AffinityWeight) + (Freshness * 0.3) - FatiguePenalty
 *                  with Time-of-Day/Weekend contextual weighting, 7-day half-life decay & log channel fatigue
 *  - NeuroDiscovery: 20% epsilon-greedy serendipity exploration + 1.15x discovery boost
 *  - Multi-Seed Candidate Blending + 30/60 Tiered Smart Shuffle
 */
public final class RecommendationEngine {

    private static final String PREFS_REC = "kaitube_neuro_rec_v2";
    private static final String KEY_INTEREST_VECTOR = "interest_vector_json";
    private static final String KEY_RELATED_POOL = "related_pool_json";
    private static final float EPSILON = 0.20f;

    // ==================== 1. NEURO TOPIC CATALOG ====================
    private static final class TopicNode {
        final String name;
        final List<String> keywords;
        TopicNode(String name, String... keywords) {
            this.name = name;
            this.keywords = Arrays.asList(keywords);
        }
    }

    private static final List<TopicNode> TOPICS = Arrays.asList(
            new TopicNode("Technology", "tech", "gadgets", "review", "programming", "coding", "software",
                    "hardware", "ai", "robotics", "android", "ios", "computer", "python", "developer"),
            new TopicNode("Gaming", "gameplay", "walkthrough", "nintendo", "playstation", "xbox",
                    "pc gaming", "esports", "streamer", "minecraft", "fortnite", "gaming", "mod", "speedrun"),
            new TopicNode("Science", "space", "physics", "biology", "chemistry", "nature",
                    "documentary", "astronomy", "evolution", "quantum", "science", "universe"),
            new TopicNode("Music", "song", "mv", "concert", "lyrics", "cover", "instrumental",
                    "pop", "rock", "jazz", "hip hop", "music", "audio", "album", "remix"),
            new TopicNode("Education", "tutorial", "lecture", "course", "learn", "explanation",
                    "history", "math", "language", "guide", "how to"),
            new TopicNode("News", "politics", "world", "economy", "current events", "journalism",
                    "report", "breaking", "news"),
            new TopicNode("Entertainment", "movie", "trailer", "vlog", "comedy", "funny",
                    "celebrity", "show", "animation", "anime", "podcast")
    );

    private static final String[] COLD_START_TOPICS = {
            "Gaming", "Music", "Science", "Technology", "News", "Entertainment", "Education"
    };

    // ==================== 2. NEURO TOKENIZER ====================
    private static final Set<String> ALLOWED_2CHAR_TOKENS = new HashSet<>(Arrays.asList(
            "ai", "vr", "ar", "ui", "ux", "pc", "os", "3d", "4k", "8k",
            "f1", "go", "js", "ts", "ml", "dl", "ev", "tv"
    ));

    private static final Set<String> STOP_WORDS = new HashSet<>(Arrays.asList(
            "the", "a", "an", "and", "or", "but", "in", "on", "at", "to", "for", "with", "is", "are", "was", "were", "of",
            "how", "what", "why", "when", "where", "who", "which", "this", "that", "these", "those", "from", "into", "onto",
            "their", "they", "them", "then", "there", "than", "will", "would", "shall", "should", "could", "must", "might",
            "video", "youtube", "play", "tube", "official", "today", "yesterday", "tomorrow", "very", "really", "just", "only",
            "about", "above", "after", "again", "against", "full", "hd", "episode", "part", "season", "new", "latest",
            "best", "top", "viral", "mv", "music", "lyrics", "audio", "1080p", "720p", "high", "quality", "standard",
            "watch", "first", "make", "get", "check", "take", "look", "know", "vlog", "live", "clip", "stream", "show",
            "channel", "trailer", "guy", "guys", "view", "views", "like", "subscribe", "comment", "share", "ep", "vs"
    ));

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

    private static boolean isValidToken(String token) {
        if (token == null || token.isEmpty()) return false;
        return (token.length() > 2 || ALLOWED_2CHAR_TOKENS.contains(token)) && !STOP_WORDS.contains(token);
    }

    private static String findPrimaryTopic(Set<String> tokens) {
        String bestName = null;
        int bestHits = 0;
        for (TopicNode topic : TOPICS) {
            int hits = 0;
            for (String kw : topic.keywords) {
                String kwLow = kw.toLowerCase(Locale.ENGLISH);
                for (String token : tokens) {
                    if (token.equalsIgnoreCase(kwLow) || token.contains(kwLow)) {
                        hits++;
                        break;
                    }
                }
            }
            if (hits > bestHits) {
                bestHits = hits;
                bestName = topic.name;
            }
        }
        return bestHits > 0 ? bestName : null;
    }

    private static List<String> getAdjacentTopics(String topicName) {
        if ("Technology".equals(topicName)) return Arrays.asList("Science", "Gaming", "Education");
        if ("Gaming".equals(topicName)) return Arrays.asList("Technology", "Entertainment");
        if ("Science".equals(topicName)) return Arrays.asList("Technology", "Education");
        if ("Music".equals(topicName)) return Arrays.asList("Entertainment", "Education");
        if ("Education".equals(topicName)) return Arrays.asList("Science", "Technology", "News");
        if ("News".equals(topicName)) return Arrays.asList("Politics", "Economy", "Technology");
        if ("Entertainment".equals(topicName)) return Arrays.asList("Music", "Gaming", "Vlog");
        List<String> fallback = new ArrayList<>();
        for (TopicNode t : TOPICS) fallback.add(t.name);
        Collections.shuffle(fallback, new Random(System.nanoTime()));
        return fallback.subList(0, Math.min(2, fallback.size()));
    }

    private static Map<String, Float> tokenize(String text) {
        Map<String, Float> out = new HashMap<>();
        if (text == null || text.isEmpty()) return out;
        String[] parts = text.toLowerCase(Locale.ENGLISH).split("[^a-zA-Z0-9]+");
        Map<String, Integer> counts = new HashMap<>();
        int maxCount = 0;
        for (String p : parts) {
            if (!isValidToken(p)) continue;
            int c = (counts.containsKey(p) ? counts.get(p) : 0) + 1;
            counts.put(p, c);
            if (c > maxCount) maxCount = c;
        }
        if (maxCount <= 0) return out;
        for (Map.Entry<String, Integer> e : counts.entrySet()) {
            out.put(e.getKey(), e.getValue() / (float) maxCount);
        }
        return out;
    }

    private static Map<String, Float> tokenizeTopics(String text) {
        Map<String, Float> topicMap = new HashMap<>();
        if (text == null || text.isEmpty()) return topicMap;
        String[] rawSplit = text.split("[^a-zA-Z0-9]+");
        List<String> rawTokens = new ArrayList<>();
        Set<String> validSet = new HashSet<>();
        List<String> validList = new ArrayList<>();
        for (String r : rawSplit) {
            if (r == null || r.trim().isEmpty()) continue;
            rawTokens.add(r);
            String low = r.toLowerCase(Locale.ENGLISH);
            if (isValidToken(low)) {
                validSet.add(low);
                validList.add(low);
            }
        }
        if (validList.isEmpty()) return topicMap;

        // 1. Catalog Category Domain Mapping (1.5f)
        String primaryCategory = findPrimaryTopic(validSet);
        if (primaryCategory != null) {
            topicMap.put(primaryCategory, 1.5f);
        }

        // 2. Multi-word Phrases (Bigrams, 1.2f)
        for (int i = 0; i < rawTokens.size() - 1; i++) {
            String t1 = rawTokens.get(i).toLowerCase(Locale.ENGLISH);
            String t2 = rawTokens.get(i + 1).toLowerCase(Locale.ENGLISH);
            if (isValidToken(t1) && isValidToken(t2)) {
                String phrase = capFirst(rawTokens.get(i)) + " " + capFirst(rawTokens.get(i + 1));
                topicMap.put(phrase, 1.2f);
            }
        }

        // 3. Fallback to clean single keywords (1.0f)
        if (topicMap.size() <= 1) {
            for (String token : validList) {
                String cap = capFirst(token);
                if (!topicMap.containsKey(cap)) {
                    topicMap.put(cap, 1.0f);
                }
            }
        }
        return topicMap;
    }

    private static String capFirst(String s) {
        if (s == null || s.isEmpty()) return "";
        if (s.length() == 1) return s.toUpperCase(Locale.ROOT);
        return Character.toUpperCase(s.charAt(0)) + s.substring(1).toLowerCase(Locale.ROOT);
    }

    // ==================== 3. NEURO VECTOR MATH & SCORING ====================
    private static float cosineSimilarity(Map<String, Float> vecA, Map<String, Float> vecB) {
        if (vecA.isEmpty() || vecB.isEmpty()) return 0f;
        float dot = 0f;
        float normA = 0f;
        float normB = 0f;

        // Build lowercase lookup of userProfile for case-insensitive matching
        Map<String, Float> normVecB = new HashMap<>();
        for (Map.Entry<String, Float> e : vecB.entrySet()) {
            String k = e.getKey().toLowerCase(Locale.ENGLISH);
            normVecB.put(k, (normVecB.containsKey(k) ? normVecB.get(k) : 0f) + e.getValue());
        }

        Set<String> allKeys = new HashSet<>(vecA.keySet());
        allKeys.addAll(normVecB.keySet());
        for (String key : allKeys) {
            float a = vecA.containsKey(key) ? vecA.get(key) : 0f;
            float b = normVecB.containsKey(key) ? normVecB.get(key) : 0f;
            dot += a * b;
            normA += a * a;
            normB += b * b;
        }
        double denom = Math.sqrt(normA) * Math.sqrt(normB);
        return denom == 0.0 ? 0f : (float) (dot / denom);
    }

    private static float calculateLearningRate(float watchRatio) {
        if (watchRatio < 0.1f) return 0.98f; // Very slow learning for skips
        if (watchRatio > 0.8f) return 0.80f; // Faster learning for complete watches
        return 0.85f;                        // Default base alpha
    }

    private static float calculateScore(Map<String, Float> candidateVector,
                                        Map<String, Float> userProfile,
                                        long uploadTimestamp,
                                        String channelKey,
                                        Map<String, Integer> recentChannelCounts,
                                        boolean isSubscription,
                                        int hourOfDay,
                                        boolean isWeekend) {
        // 1. Vector Affinity
        float affinity = cosineSimilarity(candidateVector, userProfile);
        float affinityWeight = isSubscription ? 1.2f : 1.0f;

        // Time-of-Day Contextual Weighting
        if (hourOfDay != -1) {
            boolean isMorning = (hourOfDay >= 6 && hourOfDay <= 11);
            boolean isNight = (hourOfDay >= 22 || hourOfDay <= 4);
            if (isNight && candidateVector.containsKey("relax")) affinityWeight += 0.2f;
            if (isMorning && candidateVector.containsKey("music")) affinityWeight += 0.15f;
            if (isWeekend) affinityWeight += 0.1f;
        }

        // 2. Freshness Score (Exponential Decay: half-life = 7 days)
        float ageDays = Math.max(0f, (System.currentTimeMillis() - uploadTimestamp) / (float) (1000L * 60 * 60 * 24));
        float freshness = (float) Math.pow(0.5, ageDays / 7.0);
        if (freshness < 0.1f) freshness = 0.1f;
        if (freshness > 1.0f) freshness = 1.0f;
        float timeWeight = 0.3f;

        // 3. Fatigue Penalty (Logarithmic decay for channel saturation)
        int occurrences = (channelKey != null && recentChannelCounts.containsKey(channelKey))
                ? recentChannelCounts.get(channelKey) : 0;
        float fatiguePenalty = occurrences > 0 ? (float) (0.1 * Math.log(occurrences + 1.0)) : 0f;

        return (affinity * affinityWeight) + (freshness * timeWeight) - fatiguePenalty;
    }

    // ==================== 4. NEURO DISCOVERY (EPSILON-GREEDY) ====================
    private static boolean shouldExplore(Random rng) {
        return rng.nextFloat() < EPSILON;
    }

    private static List<String> getDiscoverySeeds(List<String> topTopics, Random rng) {
        if (topTopics == null || topTopics.isEmpty()) {
            List<String> all = new ArrayList<>();
            for (TopicNode t : TOPICS) all.add(t.name);
            Collections.shuffle(all, rng);
            return all.subList(0, Math.min(3, all.size()));
        }
        Set<String> set = new HashSet<>();
        for (String topic : topTopics) {
            set.addAll(getAdjacentTopics(topic));
        }
        List<String> list = new ArrayList<>(set);
        Collections.shuffle(list, rng);
        return list.subList(0, Math.min(3, list.size()));
    }

    // ==================== 5. PUBLIC API (SIGNAL RECORDING + FEED PIPELINE) ====================
    public static void harvestRelatedPool(Context ctx, List<KaiTubeModels.VideoItem> related) {
        if (ctx == null || related == null || related.isEmpty()
                || ThemeManager.isIncognito(ctx) || isLearningPaused(ctx)) {
            return;
        }
        long now = System.currentTimeMillis();
        List<PoolEntry> pool = loadRelatedPoolEntries(ctx);
        Set<String> seen = new HashSet<>();
        List<PoolEntry> merged = new ArrayList<>();

        int take = Math.min(20, related.size());
        for (int i = 0; i < take; i++) {
            KaiTubeModels.VideoItem v = related.get(i);
            if (v != null && v.id != null && !v.id.isEmpty() && !v.isLive && seen.add(v.id)) {
                merged.add(new PoolEntry(v, now));
            }
        }
        for (PoolEntry old : pool) {
            if (merged.size() >= 80) break;
            if (old != null && old.item != null && old.item.id != null && seen.add(old.item.id)) {
                merged.add(old);
            }
        }
        saveRelatedPoolEntries(ctx, merged);
    }

    public static void recordWatchSignal(Context ctx, KaiTubeModels.VideoItem item, float completionRatio) {
        if (ctx == null || item == null || ThemeManager.isIncognito(ctx) || isLearningPaused(ctx)) {
            return;
        }
        // Title weight = 1.0f, Uploader weight = 2.0f (exact UpdateUserInterestsUseCase weights)
        if (item.title != null && !item.title.trim().isEmpty()) {
            updateUserInterests(ctx, item.title, 1.0f, completionRatio);
        }
        if (item.channelName != null && !item.channelName.trim().isEmpty()) {
            updateUserInterests(ctx, item.channelName, 2.0f, completionRatio);
        }
    }

    public static void recordSearchSignal(Context ctx, String query) {
        if (ctx == null || query == null || query.trim().isEmpty()
                || ThemeManager.isIncognito(ctx) || isLearningPaused(ctx)) {
            return;
        }
        updateUserInterests(ctx, query, 1.5f, 0.7f);
    }

    private static void updateUserInterests(Context ctx, String text, float baseWeight, float watchRatio) {
        float alpha = calculateLearningRate(watchRatio);
        float learningRate = 1f - alpha;
        float finalWeight = baseWeight * learningRate;

        Map<String, Float> profile = loadInterestVector(ctx);
        Map<String, Float> keywordVectors = tokenizeTopics(text);
        for (Map.Entry<String, Float> e : keywordVectors.entrySet()) {
            String kw = e.getKey();
            float cur = profile.containsKey(kw) ? profile.get(kw) : 0f;
            profile.put(kw, cur + (finalWeight * e.getValue()));
        }

        // Periodic predictable interest decay (0.95f)
        if (System.currentTimeMillis() % 50L == 0L) {
            Map<String, Float> decayed = new HashMap<>();
            for (Map.Entry<String, Float> e : profile.entrySet()) {
                float v = e.getValue() * 0.95f;
                if (v > 0.01f) decayed.put(e.getKey(), v);
            }
            profile = decayed;
        }
        saveInterestVector(ctx, profile, 80);
    }

    /**
     * Multi-Seed Strategy (exact GetRecommendationsUseCase logic):
     * Top 5 interest keywords + 2 sampled subscriptions + 20% epsilon-greedy adjacent discovery seeds,
     * with cold-start fallback to shuffled major categories.
     */
    public static List<String> buildPersonalizedSeeds(Context ctx) {
        Random rng = new Random(System.nanoTime());
        List<String> seedKeywords = new ArrayList<>();
        List<String> subTopicSeeds = new ArrayList<>();

        if (ctx != null && !isLearningPaused(ctx)) {
            Map<String, Float> profile = loadInterestVector(ctx);
            for (Map.Entry<String, Float> e : topEntries(profile, 5)) {
                seedKeywords.add(e.getKey());
            }
            // Merge onboarding interests if profile is still young
            if (seedKeywords.size() < 3) {
                for (String intr : KaiTubeDb.get(ctx).getInterests()) {
                    if (seedKeywords.size() >= 5) break;
                    if (!seedKeywords.contains(intr)) seedKeywords.add(intr);
                }
                String savedIntr = ThemeManager.getInterests(ctx);
                if (savedIntr != null && !savedIntr.isEmpty()) {
                    for (String raw : savedIntr.split(",")) {
                        String intr = raw.trim();
                        if (!intr.isEmpty() && !seedKeywords.contains(intr) && seedKeywords.size() < 5) {
                            seedKeywords.add(intr);
                        }
                    }
                }
            }
            List<KaiTubeModels.ChannelData> subs = KaiTubeDb.get(ctx).getSubscriptions();
            if (!subs.isEmpty()) {
                List<KaiTubeModels.ChannelData> copy = new ArrayList<>(subs);
                Collections.shuffle(copy, rng);
                for (int i = 0; i < Math.min(2, copy.size()); i++) {
                    if (copy.get(i).name != null && !copy.get(i).name.isEmpty()) {
                        subTopicSeeds.add(copy.get(i).name);
                    }
                }
            }
        }

        List<String> baseTopics = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String s : seedKeywords) if (seen.add(s.toLowerCase(Locale.ENGLISH))) baseTopics.add(s);
        for (String s : subTopicSeeds) if (seen.add(s.toLowerCase(Locale.ENGLISH))) baseTopics.add(s);
        if (baseTopics.size() > 6) baseTopics = new ArrayList<>(baseTopics.subList(0, 6));

        boolean discoveryMode = shouldExplore(rng);
        List<String> searchTopics = new ArrayList<>();
        if (discoveryMode) {
            searchTopics.addAll(baseTopics);
            for (String d : getDiscoverySeeds(seedKeywords, rng)) {
                if (seen.add(d.toLowerCase(Locale.ENGLISH))) searchTopics.add(d);
            }
            if (searchTopics.size() > 8) searchTopics = new ArrayList<>(searchTopics.subList(0, 8));
        } else if (baseTopics.isEmpty()) {
            List<String> cold = new ArrayList<>(Arrays.asList("Gaming", "Music", "Science", "Technology", "News"));
            Collections.shuffle(cold, rng);
            searchTopics.addAll(cold.subList(0, 3));
        } else {
            searchTopics.addAll(baseTopics);
        }
        return searchTopics;
    }

    /**
     * NeuroEngine Candidate Blending, Cosine-Similarity Composite Ranking & Tiered Smart Shuffle:
     * Combines fresh multi-seed search results + harvested Related-Graph candidates,
     * filters watched videos, scores with NeuroScoring + 20% Serendipity Boost,
     * and applies 30-high / 30-medium tiered shuffle (exact GetRecommendationsUseCase pipeline).
     */
    public static void rankForUser(Context ctx, List<KaiTubeModels.VideoItem> freshSearchItems) {
        if (ctx == null || freshSearchItems == null) return;
        KaiTubeDb db = KaiTubeDb.get(ctx);
        Random rng = new Random(System.nanoTime());

        List<KaiTubeModels.VideoItem> watchHistory = db.getHistory(100);
        Set<String> watchedIds = new HashSet<>();
        Map<String, Integer> recentChannelCounts = new HashMap<>();
        for (KaiTubeModels.VideoItem h : watchHistory) {
            if (h.id != null) watchedIds.add(h.id);
            if (h.channelName != null && !h.channelName.isEmpty()) {
                recentChannelCounts.put(h.channelName,
                        (recentChannelCounts.containsKey(h.channelName) ? recentChannelCounts.get(h.channelName) : 0) + 1);
            }
        }

        // Gather candidates (fresh multi-seed search + harvested related-graph videos)
        List<KaiTubeModels.VideoItem> candidates = new ArrayList<>();
        Set<String> seenIds = new HashSet<>();

        for (KaiTubeModels.VideoItem v : freshSearchItems) {
            if (v != null && v.id != null && !v.id.isEmpty() && !watchedIds.contains(v.id) && seenIds.add(v.id)) {
                candidates.add(v);
            }
        }
        if (!isLearningPaused(ctx)) {
            List<KaiTubeModels.VideoItem> relPool = loadRelatedPool(ctx);
            for (KaiTubeModels.VideoItem v : relPool) {
                if (v != null && v.id != null && !v.id.isEmpty() && !watchedIds.contains(v.id) && seenIds.add(v.id)) {
                    candidates.add(v);
                }
            }
        }
        // If everything was watched, keep freshSearchItems so feed is never empty
        if (candidates.isEmpty()) {
            candidates.addAll(freshSearchItems);
        }

        // Build user profile & context
        Map<String, Float> userProfile = isLearningPaused(ctx)
                ? new HashMap<String, Float>() : loadInterestVector(ctx);
        List<String> topKeywords = new ArrayList<>();
        for (Map.Entry<String, Float> e : topEntries(userProfile, 5)) {
            topKeywords.add(e.getKey());
        }

        Set<String> subUrls = new HashSet<>();
        Set<String> subNames = new HashSet<>();
        for (KaiTubeModels.ChannelData ch : db.getSubscriptions()) {
            if (ch.url != null) subUrls.add(ch.url);
            if (ch.name != null) subNames.add(ch.name);
        }

        Calendar cal = Calendar.getInstance();
        int hourOfDay = cal.get(Calendar.HOUR_OF_DAY);
        int dow = cal.get(Calendar.DAY_OF_WEEK);
        boolean isWeekend = (dow == Calendar.SATURDAY || dow == Calendar.SUNDAY);
        boolean discoveryMode = shouldExplore(rng);
        List<String> discoverySeeds = discoveryMode ? getDiscoverySeeds(topKeywords, rng) : Collections.<String>emptyList();

        // Score every candidate using NeuroScoring
        final Map<String, Float> scoreMap = new HashMap<>();
        for (KaiTubeModels.VideoItem video : candidates) {
            String metaText = (video.title != null ? video.title : "") + " " + (video.channelName != null ? video.channelName : "");
            Map<String, Float> candidateVec = tokenize(metaText);
            long uploadTs = parseUploadDate(video.uploadDate);
            boolean isSub = (video.channelUrl != null && subUrls.contains(video.channelUrl))
                    || (video.channelName != null && subNames.contains(video.channelName));

            float score = calculateScore(
                    candidateVec,
                    userProfile,
                    uploadTs,
                    video.channelName,
                    recentChannelCounts,
                    isSub,
                    hourOfDay,
                    isWeekend
            );
            if (discoveryMode && video.title != null) {
                String lowTitle = video.title.toLowerCase(Locale.ENGLISH);
                boolean isDiscovery = false;
                for (String ds : discoverySeeds) {
                    if (lowTitle.contains(ds.toLowerCase(Locale.ENGLISH))) {
                        isDiscovery = true;
                        break;
                    }
                }
                if (isDiscovery) score *= 1.15f;
            }
            scoreMap.put(video.id, score);
        }

        Collections.sort(candidates, new Comparator<KaiTubeModels.VideoItem>() {
            @Override
            public int compare(KaiTubeModels.VideoItem a, KaiTubeModels.VideoItem b) {
                float sa = scoreMap.containsKey(a.id) ? scoreMap.get(a.id) : 0f;
                float sb = scoreMap.containsKey(b.id) ? scoreMap.get(b.id) : 0f;
                return Float.compare(sb, sa);
            }
        });

        // Diversification & Smart Shuffle (exact GetRecommendationsUseCase tiering: 30 high + 30 medium)
        List<KaiTubeModels.VideoItem> topPool = candidates.size() > 120
                ? new ArrayList<>(candidates.subList(0, 120)) : new ArrayList<>(candidates);

        List<KaiTubeModels.VideoItem> finalRecs = new ArrayList<>();
        if (topPool.size() >= 40) {
            List<KaiTubeModels.VideoItem> highPriority = new ArrayList<>(topPool.subList(0, 30));
            List<KaiTubeModels.VideoItem> mediumPriority = new ArrayList<>(topPool.subList(30, topPool.size()));
            Collections.shuffle(highPriority, rng);
            Collections.shuffle(mediumPriority, rng);
            finalRecs.addAll(highPriority);
            finalRecs.addAll(mediumPriority);
        } else {
            Collections.shuffle(topPool, rng);
            finalRecs.addAll(topPool);
        }
        if (finalRecs.size() > 60) {
            finalRecs = new ArrayList<>(finalRecs.subList(0, 60));
        }

        freshSearchItems.clear();
        freshSearchItems.addAll(finalRecs);
    }

    public static String pickFreshDiscoveryTopic(int step) {
        return COLD_START_TOPICS[Math.abs(step) % COLD_START_TOPICS.length];
    }

    private static long parseUploadDate(String dateStr) {
        long now = System.currentTimeMillis();
        if (dateStr == null || dateStr.isEmpty()) return now;
        long dayMs = 24L * 60L * 60L * 1000L;
        String low = dateStr.toLowerCase(Locale.ENGLISH);
        try {
            String digits = low.replaceAll("[^0-9]", "");
            int n = digits.isEmpty() ? 1 : Math.max(1, Integer.parseInt(digits));
            if (low.contains("hour") || low.contains("hr")) return now - (dayMs / 24L) * n;
            if (low.contains("day")) return now - (dayMs * n);
            if (low.contains("week") || low.contains("wk")) return now - (dayMs * 7L * n);
            if (low.contains("month") || low.contains("mo")) return now - (dayMs * 30L * n);
            if (low.contains("year") || low.contains("yr")) return now - (dayMs * 365L * n);
        } catch (Throwable ignored) {
        }
        return now;
    }

    // ==================== 6. LOCAL PERSISTENCE ====================
    private static Map<String, Float> loadInterestVector(Context ctx) {
        Map<String, Float> map = new HashMap<>();
        String raw = recPrefs(ctx).getString(KEY_INTEREST_VECTOR, "{}");
        try {
            JSONObject obj = new JSONObject(raw);
            Iterator<String> keys = obj.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                map.put(k, (float) obj.optDouble(k, 0.0));
            }
        } catch (Throwable ignored) {
        }
        return map;
    }

    private static void saveInterestVector(Context ctx, Map<String, Float> map, int limit) {
        List<Map.Entry<String, Float>> sorted = topEntries(map, limit);
        JSONObject obj = new JSONObject();
        try {
            for (Map.Entry<String, Float> e : sorted) {
                if (e.getValue() > 0.01f) {
                    obj.put(e.getKey(), e.getValue());
                }
            }
        } catch (Throwable ignored) {
        }
        recPrefs(ctx).edit().putString(KEY_INTEREST_VECTOR, obj.toString()).apply();
    }

    private static List<Map.Entry<String, Float>> topEntries(Map<String, Float> map, int limit) {
        List<Map.Entry<String, Float>> list = new ArrayList<>(map.entrySet());
        Collections.sort(list, new Comparator<Map.Entry<String, Float>>() {
            @Override
            public int compare(Map.Entry<String, Float> a, Map.Entry<String, Float> b) {
                return Float.compare(b.getValue(), a.getValue());
            }
        });
        return list.size() > limit ? list.subList(0, limit) : list;
    }

    private static final long RELATED_POOL_TTL_MS = 90L * 60L * 1000L; // 90 min max so views & upload times never go stale

    private static final class PoolEntry {
        final KaiTubeModels.VideoItem item;
        final long ts;

        PoolEntry(KaiTubeModels.VideoItem item, long ts) {
            this.item = item;
            this.ts = ts;
        }
    }

    private static List<KaiTubeModels.VideoItem> loadRelatedPool(Context ctx) {
        List<PoolEntry> entries = loadRelatedPoolEntries(ctx);
        List<KaiTubeModels.VideoItem> out = new ArrayList<>(entries.size());
        for (PoolEntry e : entries) {
            out.add(e.item);
        }
        return out;
    }

    private static List<PoolEntry> loadRelatedPoolEntries(Context ctx) {
        List<PoolEntry> out = new ArrayList<>();
        String raw = recPrefs(ctx).getString(KEY_RELATED_POOL, "[]");
        long now = System.currentTimeMillis();
        boolean pruned = false;
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                long ts = o.optLong("ts", 0L);
                if (ts <= 0L || (now - ts) > RELATED_POOL_TTL_MS) {
                    pruned = true;
                    continue;
                }
                KaiTubeModels.VideoItem v = new KaiTubeModels.VideoItem();
                v.id = o.optString("id");
                v.url = o.optString("url");
                v.title = o.optString("title");
                v.channelName = o.optString("ch");
                v.channelUrl = o.optString("chUrl");
                v.channelAvatarUrl = o.optString("chAv");
                v.thumbnailUrl = o.optString("thumb");
                v.durationSec = o.optLong("dur");
                v.viewCount = o.optLong("views");
                v.uploadDate = o.optString("date");
                if (v.id != null && !v.id.isEmpty()) out.add(new PoolEntry(v, ts));
            }
        } catch (Throwable ignored) {
        }
        if (pruned) {
            saveRelatedPoolEntries(ctx, out);
        }
        return out;
    }

    private static void saveRelatedPoolEntries(Context ctx, List<PoolEntry> pool) {
        JSONArray arr = new JSONArray();
        try {
            for (PoolEntry e : pool) {
                if (e == null || e.item == null) continue;
                KaiTubeModels.VideoItem v = e.item;
                JSONObject o = new JSONObject();
                o.put("id", v.id != null ? v.id : "");
                o.put("url", v.url != null ? v.url : "");
                o.put("title", v.title != null ? v.title : "");
                o.put("ch", v.channelName != null ? v.channelName : "");
                o.put("chUrl", v.channelUrl != null ? v.channelUrl : "");
                o.put("chAv", v.channelAvatarUrl != null ? v.channelAvatarUrl : "");
                o.put("thumb", v.thumbnailUrl != null ? v.thumbnailUrl : "");
                o.put("dur", v.durationSec);
                o.put("views", v.viewCount);
                o.put("date", v.uploadDate != null ? v.uploadDate : "");
                o.put("ts", e.ts);
                arr.put(o);
            }
        } catch (Throwable ignored) {
        }
        recPrefs(ctx).edit().putString(KEY_RELATED_POOL, arr.toString()).apply();
    }
}
