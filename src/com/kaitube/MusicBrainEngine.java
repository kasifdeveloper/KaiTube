package com.kaitube;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * On-device Spotify / Flow-grade Music Recommendation Brain V2.
 *
 * Multi-vector local taste graph:
 *  - Artist affinity + play counts + subscribed boost
 *  - Mood / Vibe affinity (explicit onboarding + mood chip taps + automatic song metadata inference)
 *  - Language affinity (explicit onboarding + automatic listening reinforcement)
 *  - Time-of-Day artist & vibe affinity (Morning / Afternoon / Evening / Late Night)
 *  - Replay obsession boost + full-listen weighting + early-skip penalty + gentle daily recency decay
 *  - Anti-repetition cooldown across Quick Picks, Daily Mixes, Albums, Videos, New Releases & Explore
 *
 * Zero account or cloud tracking — 100% local, fast, and parallelized.
 */
public final class MusicBrainEngine {

    public static final class ArtistStat {
        public final String key;
        public final String displayName;
        public final float score;
        public final int plays;
        public ArtistStat(String key, String displayName, float score, int plays) {
            this.key = key;
            this.displayName = displayName;
            this.score = score;
            this.plays = plays;
        }
        }

    public static final class BrainSnapshot {
        public long totalListenSec;
        public int totalSongsPlayed;
        public int[] timeBuckets = new int[4]; // 0=Morning, 1=Afternoon, 2=Evening, 3=Night
        public final List<ArtistStat> topArtists = new ArrayList<>();
        public boolean learningEnabled = true;
        }

    private static final String PREFS = "kaitube_music_brain_v1";
    private static final String KEY_STATE_JSON = "brain_state_json";
    private static final String KEY_LEARNING = "brain_learning_enabled";
    private static final String KEY_ONBOARDING_DONE = "music_taste_onboarding_done";

    private static final ExecutorService LANE_POOL = Executors.newFixedThreadPool(3);
    private static volatile MusicBrainEngine instance;

    private final Context appCtx;
    private final SharedPreferences prefs;
    private final Random rng = new Random();

    // Core taste vectors
    private final Map<String, Float> artistAffinity = new HashMap<>();
    private final Map<String, Integer> artistPlays = new HashMap<>();
    private final Map<String, String> artistNames = new HashMap<>();
    private final Map<String, Float> moodAffinity = new HashMap<>();
    private final Map<String, Float> languageAffinity = new HashMap<>();
    @SuppressWarnings("unchecked")
    private final Map<String, Float>[] timeArtistAffinity = new Map[] {
            new HashMap<String, Float>(),
            new HashMap<String, Float>(),
            new HashMap<String, Float>(),
            new HashMap<String, Float>()
    };
    private final Map<String, Integer> sessionTrackReplays = new HashMap<>();

    // Session cooldown & caches
    private final LinkedHashSet<String> recentShownIds = new LinkedHashSet<>();
    private final LinkedHashSet<String> preferredArtists = new LinkedHashSet<>();
    private final LinkedHashSet<String> preferredMoods = new LinkedHashSet<>();
    private final LinkedHashSet<String> preferredLanguages = new LinkedHashSet<>();
    private final Map<String, MusicModels.Track> onboardingSeedCache = new HashMap<>();
    private final Map<String, List<MusicModels.Track>> subscribedMoodMixCache = new HashMap<>();

    private long totalListenSec = 0L;
    private int totalSongsPlayed = 0;
    private long lastDecayDay = 0L;
    private final int[] timeBuckets = new int[4];
    private boolean learningEnabled = true;
    private boolean loaded = false;

    public static MusicBrainEngine get(Context ctx) {
        if (instance == null) {
            synchronized (MusicBrainEngine.class) {
        if (instance == null) {
                    instance = new MusicBrainEngine(ctx.getApplicationContext());
        }
        }
        }
        return instance;
        }

    private MusicBrainEngine(Context ctx) {
        this.appCtx = ctx;
        this.prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        ensureLoaded();
        }

    private synchronized void ensureLoaded() {
        if (loaded) return;
        loaded = true;
        learningEnabled = prefs.getBoolean(KEY_LEARNING, true);
        String raw = prefs.getString(KEY_STATE_JSON, "");
        if (raw == null || raw.isEmpty()) return;
        try {
            importJsonInternal(new JSONObject(raw));
            applyGentleDecayIfNeeded();
        } catch (Throwable ignored) {}
        }

/**
     * Applies a gentle 4% daily decay to old affinity scores so taste evolves naturally
     * with what the user is obsessed with right now, without erasing core favorites.
 */
    private synchronized void applyGentleDecayIfNeeded() {
        long today = System.currentTimeMillis() / 86_400_000L;
        if (lastDecayDay <= 0L) {
            lastDecayDay = today;
            return;
        }
        long days = today - lastDecayDay;
        if (days <= 0L) return;
        float factor = (float) Math.pow(0.96, Math.min(days, 30L));
        decayMap(artistAffinity, factor);
        decayMap(moodAffinity, factor);
        decayMap(languageAffinity, factor);
        for (int b = 0; b < 4; b++) {
            decayMap(timeArtistAffinity[b], factor);
        }
            lastDecayDay = today;
        persistAsync();
        }

    private static void decayMap(Map<String, Float> map, float factor) {
        for (Map.Entry<String, Float> e : map.entrySet()) {
            e.setValue(e.getValue() * factor);
        }
        }

    private synchronized void persistAsync() {
        final String json = exportJson();
        final boolean learn = learningEnabled;
        prefs.edit().putString(KEY_STATE_JSON, json).putBoolean(KEY_LEARNING, learn).apply();
        }

    public synchronized boolean isLearningEnabled() {
        return learningEnabled;
        }

    public synchronized void setLearningEnabled(boolean enabled) {
        this.learningEnabled = enabled;
        prefs.edit().putBoolean(KEY_LEARNING, enabled).apply();
        }

    public synchronized void resetBrain() {
        artistAffinity.clear();
        artistPlays.clear();
        artistNames.clear();
        moodAffinity.clear();
        languageAffinity.clear();
        for (int b = 0; b < 4; b++) timeArtistAffinity[b].clear();
        sessionTrackReplays.clear();
        recentShownIds.clear();
        preferredArtists.clear();
        preferredMoods.clear();
        preferredLanguages.clear();
        onboardingSeedCache.clear();
        subscribedMoodMixCache.clear();
        totalListenSec = 0L;
        totalSongsPlayed = 0;
        lastDecayDay = System.currentTimeMillis() / 86_400_000L;
        for (int i = 0; i < 4; i++) timeBuckets[i] = 0;
        prefs.edit().remove(KEY_STATE_JSON).apply();
        }

    public boolean isOnboardingDone() {
        return prefs.getBoolean(KEY_ONBOARDING_DONE, false);
        }

    public void markOnboardingDone(boolean done) {
        prefs.edit().putBoolean(KEY_ONBOARDING_DONE, done).apply();
        }

    public synchronized List<String> getPreferredArtists() {
        return new ArrayList<>(preferredArtists);
        }

    public synchronized List<String> getPreferredMoods() {
        return new ArrayList<>(preferredMoods);
        }

    public synchronized List<String> getPreferredLanguages() {
        return new ArrayList<>(preferredLanguages);
        }

    public synchronized void savePreferredLanguages(List<String> languages) {
        preferredLanguages.clear();
        onboardingSeedCache.clear();
        if (languages != null) {
            for (String l : languages) {
                if (l != null && !l.trim().isEmpty()) {
                    String clean = l.trim();
                    preferredLanguages.add(clean);
                    bumpMap(languageAffinity, clean.toLowerCase(Locale.US), 8.0f, 120f);
        }
        }
        }
        MusicFeedSnapshotStore.markTasteChanged(appCtx);
        persistAsync();
        }

    public synchronized void saveOnboardingTaste(List<String> artists, List<String> moods) {
        saveOnboardingTaste(artists, moods, getPreferredLanguages());
        }

    public synchronized void saveOnboardingTaste(List<String> artists, List<String> moods, List<String> languages) {
        preferredArtists.clear();
        preferredMoods.clear();
        onboardingSeedCache.clear();
        if (artists != null) {
            for (String a : artists) {
                if (a == null || a.trim().isEmpty()) continue;
                String clean = a.trim();
                preferredArtists.add(clean);
                String key = primaryArtistKey(clean);
                if (!key.isEmpty()) {
                    artistNames.put(key, clean);
                    float cur = artistAffinity.containsKey(key) ? artistAffinity.get(key) : 0f;
                    artistAffinity.put(key, Math.max(cur, 8.0f));
        }
        }
        }
        if (moods != null) {
            for (String m : moods) {
                if (m != null && !m.trim().isEmpty()) {
                    String clean = m.trim();
                    preferredMoods.add(clean);
                    bumpMap(moodAffinity, clean.toLowerCase(Locale.US), 6.0f, 120f);
        }
        }
        }
        MusicFeedSnapshotStore.markTasteChanged(appCtx);
        preferredLanguages.clear();
        if (languages != null) {
            for (String l : languages) {
                if (l != null && !l.trim().isEmpty()) {
                    String clean = l.trim();
                    preferredLanguages.add(clean);
                    bumpMap(languageAffinity, clean.toLowerCase(Locale.US), 8.0f, 120f);
        }
        }
        }
        prefs.edit().putBoolean(KEY_ONBOARDING_DONE, true).apply();
        persistAsync();
        }

    // ==================== REAL-TIME TASTE LEARNING SIGNALS ====================

    public synchronized void recordListenOutcome(String artist, long listenedMs, long totalDurationMs) {
        recordListenOutcome(artist, "", "", listenedMs, totalDurationMs);
        }

    public synchronized void recordListenOutcome(String artist, String trackTitle,
                                                 long listenedMs, long totalDurationMs) {
        recordListenOutcome(artist, trackTitle, "", listenedMs, totalDurationMs);
        }

    public synchronized void recordListenOutcome(String artist, String trackTitle, String trackId,
                                                 long listenedMs, long totalDurationMs) {
        if (!learningEnabled || ThemeManager.isIncognito(appCtx)) return;
            applyGentleDecayIfNeeded();

        String key = primaryArtistKey(artist);
        long sec = Math.max(0L, listenedMs / 1000L);
        if (sec < 3) return;

        // Always accumulate real wall-clock listen seconds (>=5s)
        if (sec >= 5) {
            totalListenSec += sec;
        }

        // Rich completion tiers: Completed (>=80% or >=90s), Deep (>=45s or >=50%), Counted (>=15s), Early Skip (<15s)
        boolean isCompleted = sec >= 90 || (totalDurationMs > 25_000L && listenedMs >= (totalDurationMs * 80L) / 100L);
        boolean isFullOrDeep = isCompleted || sec >= 45
                || (totalDurationMs > 20_000L && listenedMs >= (totalDurationMs * 50L) / 100L);
        boolean isCountedPlay = isFullOrDeep || sec >= 15;
        boolean isEarlySkip = !isCountedPlay && sec >= 3 && sec < 15 && totalDurationMs > 45_000L;

        int bucket = currentTimeBucket();
        if (isCountedPlay) {
            totalSongsPlayed++;
            timeBuckets[bucket]++;
        }

        // Track replay obsession bonus inside session
        float replayBonus = 0f;
        if (isCountedPlay && trackId != null && !trackId.isEmpty()) {
            int reps = sessionTrackReplays.containsKey(trackId) ? sessionTrackReplays.get(trackId) : 0;
            reps++;
            sessionTrackReplays.put(trackId, reps);
            if (reps >= 2) {
                replayBonus = 2.5f;
        }
        }

        // Infer mood & language cues from track title + artist metadata
        float moodDelta = isCompleted ? 2.2f : (isFullOrDeep ? 1.5f : (isCountedPlay ? 0.9f : (isEarlySkip ? -0.8f : 0f)));
        float langDelta = isCompleted ? 1.8f : (isFullOrDeep ? 1.2f : (isCountedPlay ? 0.7f : 0f));
        if (moodDelta != 0f || langDelta != 0f) {
            learnMoodAndLangFromMetadata(trackTitle, artist, moodDelta, langDelta);
        }

        if (key.isEmpty()) {
        persistAsync();
            return;
        }
        artistNames.put(key, cleanDisplayArtist(artist));
                    float cur = artistAffinity.containsKey(key) ? artistAffinity.get(key) : 0f;
        int plays = artistPlays.containsKey(key) ? artistPlays.get(key) : 0;

        if (isCompleted) {
            cur += 4.0f + replayBonus;
            plays += 1;
            bumpMap(timeArtistAffinity[bucket], key, 2.2f + (replayBonus * 0.5f), 80f);
        } else if (isFullOrDeep) {
            cur += 3.0f + replayBonus;
            plays += 1;
            bumpMap(timeArtistAffinity[bucket], key, 1.5f, 80f);
        } else if (isCountedPlay) {
            cur += 1.6f + replayBonus;
            plays += 1;
            bumpMap(timeArtistAffinity[bucket], key, 0.8f, 80f);
        } else if (isEarlySkip) {
            cur -= 2.2f;
            bumpMap(timeArtistAffinity[bucket], key, -0.8f, 80f);
        }
        artistAffinity.put(key, Math.max(-10f, Math.min(200f, cur)));
        artistPlays.put(key, plays);
        persistAsync();
        }

    public synchronized void recordMoodClick(String moodTitle) {
        if (!learningEnabled || ThemeManager.isIncognito(appCtx)) return;
        if (moodTitle == null || moodTitle.trim().isEmpty()) return;
        String clean = moodTitle.trim().toLowerCase(Locale.US);
        if (clean.equals("all") || clean.equals("fresh mix")) return;
        bumpMap(moodAffinity, clean, 2.5f, 120f);
        persistAsync();
        }

    public synchronized void recordLikeSignal(String artist, boolean liked) {
        if (!learningEnabled || ThemeManager.isIncognito(appCtx)) return;
        String key = primaryArtistKey(artist);
        if (key.isEmpty()) return;
        artistNames.put(key, cleanDisplayArtist(artist));
                    float cur = artistAffinity.containsKey(key) ? artistAffinity.get(key) : 0f;
        cur += liked ? 5.5f : -2.2f;
        artistAffinity.put(key, Math.max(-10f, Math.min(200f, cur)));
        if (liked) {
            bumpMap(timeArtistAffinity[currentTimeBucket()], key, 2.5f, 80f);
        }
        persistAsync();
        }

    public synchronized void recordSubscribeSignal(String artist, boolean subscribed) {
        subscribedMoodMixCache.clear();
        onboardingSeedCache.clear();
        String key = primaryArtistKey(artist);
        if (key.isEmpty()) return;
        artistNames.put(key, cleanDisplayArtist(artist));
                    float cur = artistAffinity.containsKey(key) ? artistAffinity.get(key) : 0f;
        if (subscribed) {
            cur = Math.max(cur + 12.0f, 14.0f);
        } else {
            cur = Math.max(-4.0f, cur - 6.0f);
        }
        artistAffinity.put(key, Math.max(-10f, Math.min(200f, cur)));
        persistAsync();
        }

    public synchronized void clearSubscribedMixCache() {
        subscribedMoodMixCache.clear();
        }

    private void learnMoodAndLangFromMetadata(String title, String artist, float moodDelta, float langDelta) {
        String meta = ((title != null ? title : "") + " " + (artist != null ? artist : "")).toLowerCase(Locale.US);
        if (meta.trim().isEmpty()) return;

        // Mood keyword cues
        if (containsAny(meta, "lofi", "lo-fi", "slowed", "reverb")) bumpMap(moodAffinity, "lo-fi", moodDelta, 120f);
        if (containsAny(meta, "ishq", "pyaar", "pyar", "love", "dil ", "romantic", "mohabbat", "jaan", "sanam", "tera", "tum ")) {
            bumpMap(moodAffinity, "romantic", moodDelta, 120f);
        }
        if (containsAny(meta, "sad", "bewafa", "dard", "toota", "heartbreak", "tanha", "judai", "alvida", "broken")) {
            bumpMap(moodAffinity, "sad", moodDelta, 120f);
        }
        if (containsAny(meta, "party", "dj ", "club", "dance", "remix", "bhangra", "nach", "bass")) {
            bumpMap(moodAffinity, "party", moodDelta, 120f);
        }
        if (containsAny(meta, "chill", "unplugged", "acoustic", "mashup", "vibe")) {
            bumpMap(moodAffinity, "chill", moodDelta, 120f);
        }
        if (containsAny(meta, "rap", "hip hop", "hip-hop", "freestyle", "drill", "cypher")) {
            bumpMap(moodAffinity, "hip-hop", moodDelta, 120f);
        }
        if (containsAny(meta, "sufi", "qawwali", "maula", "khwaja", "nusrat", "rahat")) {
            bumpMap(moodAffinity, "sufi", moodDelta, 120f);
        }
        if (containsAny(meta, "bhajan", "aarti", "chalisa", "mantra", "shiv", "mahadev", "krishna", "ram ", "hanuman", "devotional")) {
            bumpMap(moodAffinity, "devotional", moodDelta, 120f);
        }
        if (containsAny(meta, "90s", "retro", "classic", "evergreen", "kumar sanu", "udit narayan", "alka yagnik", "kishore")) {
            bumpMap(moodAffinity, "90s classics", moodDelta, 120f);
        }
        if (containsAny(meta, "workout", "gym", "phonk", "motivation", "beast")) {
            bumpMap(moodAffinity, "workout", moodDelta, 120f);
        }

        // Language cues
        if (langDelta > 0f) {
            if (containsAny(meta, "bhojpuri", "pawan singh", "khesari", "nirahua", "shilpi raj", "neelkamal", "ritesh pandey")) {
                bumpMap(languageAffinity, "bhojpuri", langDelta, 120f);
        }
            if (containsAny(meta, "punjabi", "sidhu moose", "karan aujla", "diljit", "ap dhillon", "shubh", "guru randhawa", "b praak")) {
                bumpMap(languageAffinity, "punjabi", langDelta, 120f);
        }
            if (containsAny(meta, "haryanvi", "sapna choudhary", "masoom sharma", "renuka panwar", "khasa aala")) {
                bumpMap(languageAffinity, "haryanvi", langDelta, 120f);
        }
            if (containsAny(meta, "hindi", "bollywood", "arijit", "shreya ghoshal", "jubin", "atif aslam", "pritam", "vishal mishra", "yasser desai")) {
                bumpMap(languageAffinity, "hindi", langDelta, 120f);
        }
            if (containsAny(meta, "tamil", "anirudh", "ar rahman", "sid sriram", "yuvan")) {
                bumpMap(languageAffinity, "tamil", langDelta, 120f);
        }
            if (containsAny(meta, "telugu", "thaman", "devi sri prasad", "spb")) {
                bumpMap(languageAffinity, "telugu", langDelta, 120f);
        }
            if (containsAny(meta, "urdu", "pakistani", "coke studio", "kaifi khalil", "ali zafar", "asim azhar")) {
                bumpMap(languageAffinity, "urdu", langDelta, 120f);
        }
            if (containsAny(meta, "bengali", "bangla", "anupam roy")) {
                bumpMap(languageAffinity, "bengali", langDelta, 120f);
        }
            if (containsAny(meta, "marathi", "ajay atul", "ajay-atul")) {
                bumpMap(languageAffinity, "marathi", langDelta, 120f);
        }
            if (containsAny(meta, "k-pop", "bts", "blackpink", "jungkook", "stray kids", "newjeans")) {
                bumpMap(languageAffinity, "k-pop", langDelta, 120f);
        }
        }
        }

    private static boolean containsAny(String haystack, String... needles) {
        for (String n : needles) {
            if (haystack.contains(n)) return true;
        }
            return false;
        }

    private static void bumpMap(Map<String, Float> map, String key, float delta, float maxCap) {
        if (key == null || key.isEmpty()) return;
        float cur = map.containsKey(key) ? map.get(key) : 0f;
        map.put(key, Math.max(-6f, Math.min(maxCap, cur + delta)));
        }

    // ==================== TASTE RANKING HELPERS ====================

/**
     * Returns user's top languages ordered by combined explicit onboarding + learned languageAffinity.
 */
    public synchronized List<String> getRankedLanguages(int limit) {
        Map<String, Float> combined = new HashMap<>();
        for (String l : preferredLanguages) {
            combined.put(l, 12.0f + getMapScore(languageAffinity, l.toLowerCase(Locale.US)));
        }
        for (Map.Entry<String, Float> e : languageAffinity.entrySet()) {
            if (e.getValue() <= 0.5f) continue;
            String display = capitalizeLabel(e.getKey());
            if (!containsIgnoreCase(combined.keySet(), display)) {
                combined.put(display, e.getValue());
        }
        }
        List<Map.Entry<String, Float>> sorted = new ArrayList<>(combined.entrySet());
        Collections.sort(sorted, new Comparator<Map.Entry<String, Float>>() {
                @Override
            public int compare(Map.Entry<String, Float> a, Map.Entry<String, Float> b) {
                return Float.compare(b.getValue(), a.getValue());
        }
            });
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, Float> e : sorted) {
            out.add(e.getKey());
            if (out.size() >= limit) break;
        }
        if (out.isEmpty()) out.add("Hindi");
        return out;
        }

/**
     * Returns user's top moods ordered by combined explicit onboarding + learned moodAffinity + time-of-day bias.
 */
    public synchronized List<String> getRankedMoods(int limit) {
        Map<String, Float> combined = new HashMap<>();
        int b = currentTimeBucket();
        String[] timeBias = getTimeBucketMoodHints(b);

        for (String m : preferredMoods) {
            combined.put(m, 10.0f + getMapScore(moodAffinity, m.toLowerCase(Locale.US)));
        }
        for (Map.Entry<String, Float> e : moodAffinity.entrySet()) {
            if (e.getValue() <= 0.5f) continue;
            String display = capitalizeLabel(e.getKey());
            if (!containsIgnoreCase(combined.keySet(), display)) {
                combined.put(display, e.getValue());
        }
        }
        // Gentle time-of-day vibe lift
        for (String hint : timeBias) {
            for (String k : new ArrayList<>(combined.keySet())) {
                if (k.toLowerCase(Locale.US).contains(hint)) {
                    combined.put(k, combined.get(k) + 2.5f);
        }
        }
        }
        List<Map.Entry<String, Float>> sorted = new ArrayList<>(combined.entrySet());
        Collections.sort(sorted, new Comparator<Map.Entry<String, Float>>() {
                @Override
            public int compare(Map.Entry<String, Float> a, Map.Entry<String, Float> b) {
                return Float.compare(b.getValue(), a.getValue());
        }
            });
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, Float> e : sorted) {
            out.add(e.getKey());
            if (out.size() >= limit) break;
        }
        if (out.isEmpty()) {
            if (b == 0) out.add("Feel Good");
            else if (b == 1) out.add("Chill");
            else if (b == 2) out.add("Romantic");
            else out.add("Lo-Fi");
        }
        return out;
        }

    private static String[] getTimeBucketMoodHints(int bucket) {
        if (bucket == 0) return new String[] {"devotional", "workout", "energize", "feel good", "pop", "chill"};
        if (bucket == 1) return new String[] {"pop", "chill", "focus", "party", "indie", "drive"};
        if (bucket == 2) return new String[] {"romantic", "chill", "drive", "sufi", "party", "commute"};
        return new String[] {"lo-fi", "sad", "romantic", "chill", "sleep", "sufi", "focus"};
        }

    private synchronized List<String> getTopBrainArtistNames(int limit) {
        int bucket = currentTimeBucket();
        Map<String, Float> scoreMap = new HashMap<>();
        Map<String, String> nameMap = new HashMap<>();

            for (Map.Entry<String, Float> e : artistAffinity.entrySet()) {
            if (e.getValue() <= 0f) continue;
                String k = e.getKey();
            float timeBoost = getMapScore(timeArtistAffinity[bucket], k) * 1.4f;
            scoreMap.put(k, e.getValue() + timeBoost);
            nameMap.put(k, artistNames.containsKey(k) ? artistNames.get(k) : capitalizeLabel(k));
        }
        for (String pa : preferredArtists) {
            String k = primaryArtistKey(pa);
            if (!k.isEmpty() && !scoreMap.containsKey(k)) {
                scoreMap.put(k, 8.0f);
                nameMap.put(k, pa);
        }
        }
        List<Map.Entry<String, Float>> sorted = new ArrayList<>(scoreMap.entrySet());
        Collections.sort(sorted, new Comparator<Map.Entry<String, Float>>() {
                @Override
            public int compare(Map.Entry<String, Float> a, Map.Entry<String, Float> b) {
                return Float.compare(b.getValue(), a.getValue());
        }
            });
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, Float> e : sorted) {
            String n = nameMap.get(e.getKey());
            if (n != null && !n.isEmpty()) out.add(n);
            if (out.size() >= limit) break;
        }
        return out;
        }

    // ==================== FLOW MULTI-LANE QUICK PICKS ====================

/**
     * Builds a fresh, diverse 24-track Quick Picks shelf using multi-lane round-robin
     * interleaving across distinct-artist seeds biased toward current time-of-day & vibe.
 */
    public List<MusicModels.Track> buildPersonalizedQuickPicks(boolean forceFresh) {
        List<MusicModels.Track> seeds = selectDiverseSeeds(2, forceFresh);
        if (seeds.isEmpty()) return Collections.emptyList();

        final Set<String> cooldown;
        synchronized (this) {
            if (forceFresh && recentShownIds.size() > 60) {
                Iterator<String> it = recentShownIds.iterator();
                while (recentShownIds.size() > 30 && it.hasNext()) {
                    it.next();
                    it.remove();
        }
        }
            cooldown = new HashSet<>(recentShownIds);
        }

        List<Future<List<MusicModels.Track>>> futures = new ArrayList<>();
        for (final MusicModels.Track seed : seeds) {
            futures.add(LANE_POOL.submit(new Callable<List<MusicModels.Track>>() {
                @Override
                public List<MusicModels.Track> call() {
        try {
                        List<MusicModels.Track> lane = MusicInnerTubeClient.get(appCtx)
                                .fetchDeepRadioUpNext(seed.videoId, cooldown, 18);
                        Collections.shuffle(lane, rng);
                        return lane;
                    } catch (Throwable ignored) {
                        return Collections.emptyList();
        }
        }
            }));
        }

        List<List<MusicModels.Track>> lanes = new ArrayList<>();
        for (Future<List<MusicModels.Track>> f : futures) {
        try {
                List<MusicModels.Track> lane = f.get();
                if (lane != null && !lane.isEmpty()) lanes.add(lane);
        } catch (Throwable ignored) {}
        }

        // Round-robin interleave across lanes with max 2 tracks per artist + skip negative-affinity artists
        List<MusicModels.Track> result = new ArrayList<>();
        Set<String> pickedIds = new HashSet<>();
        Map<String, Integer> artistCount = new HashMap<>();
        int[] cursors = new int[lanes.size()];
        int target = 24;

        boolean progressed = true;
        while (result.size() < target && progressed) {
            progressed = false;
            for (int l = 0; l < lanes.size() && result.size() < target; l++) {
                List<MusicModels.Track> lane = lanes.get(l);
                while (cursors[l] < lane.size()) {
                    MusicModels.Track cand = lane.get(cursors[l]++);
                    if (cand == null || cand.videoId.isEmpty() || pickedIds.contains(cand.videoId)) continue;
                    String aKey = primaryArtistKey(cand.artist);
                    if (!aKey.isEmpty() && getAffinity(aKey) <= -4.0f) continue;
                    int ac = aKey.isEmpty() ? 0 : (artistCount.containsKey(aKey) ? artistCount.get(aKey) : 0);
                    if (!aKey.isEmpty() && ac >= 2) continue;

                    pickedIds.add(cand.videoId);
                    if (!aKey.isEmpty()) artistCount.put(aKey, ac + 1);
                    result.add(cand);
                    progressed = true;
                    break;
        }
        }
        }

        recordShownIds(result);
        return result;
        }

/**
     * Builds up to 4 personalized "Daily Mix" cards anchored to time-of-day vibe,
     * top mood, top artist, and top language.
 */
    public List<MusicModels.CollectionItem> buildDailyMixCards() {
        List<MusicModels.Track> seeds = selectDiverseSeeds(4, false);
        List<MusicModels.CollectionItem> mixes = new ArrayList<>();
        String vibe = currentVibeLabel();
        List<String> topMoods = getRankedMoods(2);
        List<String> topLangs = getRankedLanguages(2);

        for (int i = 0; i < seeds.size(); i++) {
            MusicModels.Track s = seeds.get(i);
            MusicModels.CollectionItem ci = new MusicModels.CollectionItem();
            ci.id = s.videoId;
            if (i == 0) {
                ci.title = vibe + " Mix";
            } else if (i == 1 && !topMoods.isEmpty()) {
                ci.title = topMoods.get(0) + " Mix";
            } else if (i == 2 && !topLangs.isEmpty()) {
                ci.title = topLangs.get(0) + " Mix";
        } else {
                ci.title = "Daily Mix " + (i + 1);
        }
            ci.subtitle = (s.artist != null && !s.artist.isEmpty()) ? (s.artist + " & similar") : s.title;
            ci.thumb = s.highResThumb();
            ci.type = MusicModels.TYPE_SONG;
            ci.asTrack = s;
            mixes.add(ci);
        }
        return mixes;
        }

    // ==================== SMART PERSONALIZED HOME & EXPLORE SHELVES ====================

/**
     * Builds a personalized "Albums for you" shelf driven by user's top artists,
     * preferred/learned languages, and active mood vibe.
 */
    public MusicModels.HomeShelf buildPersonalizedAlbumsShelf(boolean forceFresh) {
        List<String> langs = getRankedLanguages(2);
        List<String> moods = getRankedMoods(2);
        List<String> artists = getTopBrainArtistNames(3);

        final List<String> queries = new ArrayList<>();
        if (!artists.isEmpty()) queries.add(artists.get(0) + " album");
        queries.add(langs.get(0) + " " + moods.get(0) + " album");
        if (queries.size() < 2) {
            queries.add((langs.size() > 1 ? langs.get(1) : langs.get(0)) + " hit albums");
        }

        final Random r = new Random(System.currentTimeMillis() + (forceFresh ? 4099L : 17L));
        List<Future<List<MusicModels.CollectionItem>>> futures = new ArrayList<>();
        for (final String q : queries) {
            futures.add(LANE_POOL.submit(new Callable<List<MusicModels.CollectionItem>>() {
                @Override
                public List<MusicModels.CollectionItem> call() {
                    List<MusicModels.CollectionItem> out = new ArrayList<>();
        try {
            MusicModels.SearchResults res = MusicInnerTubeClient.get(appCtx)
                                .searchFast(q, MusicInnerTubeClient.FILTER_ALBUM);
                        if (res != null) {
                            if (res.topResult != null && res.topResult.type == MusicModels.TYPE_ALBUM
                                    && res.topResult.thumb != null && !res.topResult.thumb.isEmpty()) {
                                out.add(res.topResult);
        }
                            for (MusicModels.CollectionItem ci : res.collections) {
                                if (ci != null && ci.title != null && !ci.title.isEmpty()
                                        && ci.thumb != null && !ci.thumb.isEmpty()) {
                                    ci.type = MusicModels.TYPE_ALBUM;
                                    out.add(ci);
                                    if (out.size() >= 8) break;
        }
        }
        }
        } catch (Throwable ignored) {}
        return out;
        }
            }));
        }

        List<MusicModels.CollectionItem> pool = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Future<List<MusicModels.CollectionItem>> f : futures) {
        try {
                List<MusicModels.CollectionItem> list = f.get();
                if (list == null) continue;
                for (MusicModels.CollectionItem ci : list) {
                    String key = (ci.id != null && !ci.id.isEmpty())
                            ? ci.id : ci.title.toLowerCase(Locale.US);
                    if (seen.add(key)) {
                        String aKey = primaryArtistKey(ci.subtitle);
                    if (!aKey.isEmpty() && getAffinity(aKey) <= -4.0f) continue;
                        pool.add(ci);
        }
        }
        } catch (Throwable ignored) {}
        }

        if (pool.isEmpty()) return null;

        scoreAndSortCollections(pool, langs, moods, artists, r);

        MusicModels.HomeShelf shelf = new MusicModels.HomeShelf();
        shelf.title = "Albums for you";
        shelf.strapline = "BASED ON YOUR VIBE";
        int cap = Math.min(12, pool.size());
        for (int i = 0; i < cap; i++) shelf.items.add(pool.get(i));
        return shelf;
        }

/**
     * Builds a personalized "Music videos for you" shelf for Home, powered by the full
     * Language + Mood + Artist + Time-of-day brain graph.
 */
    public MusicModels.HomeShelf buildPersonalizedVideosShelf(boolean forceFresh) {
        List<MusicModels.Track> vids = buildBrainVideoCharts(forceFresh);
        if (vids == null || vids.isEmpty()) return null;

        MusicModels.HomeShelf shelf = new MusicModels.HomeShelf();
        shelf.title = "Music videos for you";
        shelf.strapline = "MATCHED TO YOUR TASTE";
        int cap = Math.min(12, vids.size());
        for (int i = 0; i < cap; i++) {
            MusicModels.Track t = vids.get(i);
            MusicModels.CollectionItem ci = new MusicModels.CollectionItem();
            ci.id = t.videoId;
            ci.title = t.title;
            ci.subtitle = t.artist;
            ci.thumb = t.highResThumb();
            ci.type = MusicModels.TYPE_VIDEO;
            ci.asTrack = t;
            shelf.items.add(ci);
        }
        return shelf;
        }

/**
     * Builds a personalized "New releases for you" shelf for Explore tuned to user's
     * languages, favorite artists, and active mood.
 */
    public MusicModels.HomeShelf buildPersonalizedNewReleasesShelf(boolean forceFresh) {
        List<String> langs = getRankedLanguages(2);
        List<String> moods = getRankedMoods(2);
        List<String> artists = getTopBrainArtistNames(2);

        final List<String> queries = new ArrayList<>();
        queries.add(langs.get(0) + " new songs 2026");
        if (!artists.isEmpty()) queries.add(artists.get(0) + " latest song");
        else if (langs.size() > 1) queries.add(langs.get(1) + " new songs 2026");
        else queries.add(langs.get(0) + " " + moods.get(0) + " new release");

        final Random r = new Random(System.currentTimeMillis() + (forceFresh ? 6133L : 43L));
        List<Future<List<MusicModels.CollectionItem>>> futures = new ArrayList<>();
        for (final String q : queries) {
            futures.add(LANE_POOL.submit(new Callable<List<MusicModels.CollectionItem>>() {
                @Override
                public List<MusicModels.CollectionItem> call() {
                    List<MusicModels.CollectionItem> out = new ArrayList<>();
        try {
            MusicModels.SearchResults res = MusicInnerTubeClient.get(appCtx)
                                .searchFast(q, MusicInnerTubeClient.FILTER_ALBUM);
                        if (res != null) {
                            for (MusicModels.CollectionItem ci : res.collections) {
                                if (ci != null && ci.title != null && !ci.title.isEmpty()
                                        && ci.thumb != null && !ci.thumb.isEmpty()) {
                                    ci.type = MusicModels.TYPE_ALBUM;
                                    out.add(ci);
                                    if (out.size() >= 6) break;
        }
        }
        }
        } catch (Throwable ignored) {}
        return out;
        }
            }));
        }

        List<MusicModels.CollectionItem> pool = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Future<List<MusicModels.CollectionItem>> f : futures) {
        try {
                List<MusicModels.CollectionItem> list = f.get();
                if (list == null) continue;
                for (MusicModels.CollectionItem ci : list) {
                    String key = (ci.id != null && !ci.id.isEmpty())
                            ? ci.id : ci.title.toLowerCase(Locale.US);
                    if (seen.add(key)) pool.add(ci);
        }
        } catch (Throwable ignored) {}
        }
        if (pool.isEmpty()) return null;

        scoreAndSortCollections(pool, langs, moods, artists, r);

        MusicModels.HomeShelf shelf = new MusicModels.HomeShelf();
        shelf.title = "New releases for you";
        shelf.strapline = langs.get(0).toUpperCase(Locale.US) + " & MORE";
        int cap = Math.min(12, pool.size());
        for (int i = 0; i < cap; i++) shelf.items.add(pool.get(i));
        return shelf;
        }

/**
     * Distinct Explore Vibe Discovery tracks (never duplicates Home Quick Picks!):
     * driven by user's top Mood + Language + Time-of-Day vibe + anti-repetition cooldown.
 */
    public List<MusicModels.Track> buildVibeDiscoveryTracks(boolean forceFresh) {
        List<String> langs = getRankedLanguages(2);
        List<String> moods = getRankedMoods(3);
        List<String> artists = getTopBrainArtistNames(3);
        String timeVibe = currentVibeLabel();

        final Set<String> cooldown;
        synchronized (this) {
            cooldown = new HashSet<>(recentShownIds);
        }

        final Random r = new Random(System.currentTimeMillis() + (forceFresh ? 9973L : 101L));
            List<String> queries = new ArrayList<>();
        String m0 = moods.get(0);
        String m1 = moods.size() > 1 ? moods.get(1) : m0;
        queries.add(langs.get(0) + " " + m0 + " songs");
        if (!artists.isEmpty()) {
            String pickArtist = artists.get(r.nextInt(artists.size()));
            queries.add(pickArtist + " " + m0 + " songs");
        } else if (langs.size() > 1) {
            queries.add(langs.get(1) + " " + m1 + " songs");
        } else {
            queries.add(langs.get(0) + " " + timeVibe + " songs");
        }

        List<Future<List<MusicModels.Track>>> futures = new ArrayList<>();
        for (final String q : queries) {
            futures.add(LANE_POOL.submit(new Callable<List<MusicModels.Track>>() {
                @Override
                public List<MusicModels.Track> call() {
                    List<MusicModels.Track> out = new ArrayList<>();
        try {
            MusicModels.SearchResults res = MusicInnerTubeClient.get(appCtx)
                                .searchFast(q, MusicInnerTubeClient.FILTER_SONG);
                if (res != null && res.tracks != null) {
                    for (MusicModels.Track t : res.tracks) {
                                if (t != null && t.videoId != null && !t.videoId.isEmpty()) {
                            t.isVideo = false;
                                    out.add(t);
                                    if (out.size() >= 10) break;
        }
        }
        }
        } catch (Throwable ignored) {}
                    Collections.shuffle(out, r);
        return out;
        }
            }));
        }

        List<List<MusicModels.Track>> lanes = new ArrayList<>();
        for (Future<List<MusicModels.Track>> f : futures) {
        try {
                List<MusicModels.Track> lane = f.get();
                if (lane != null && !lane.isEmpty()) lanes.add(lane);
        } catch (Throwable ignored) {}
        }

        List<MusicModels.Track> result = new ArrayList<>();
        Set<String> pickedIds = new HashSet<>();
        Map<String, Integer> artistCount = new HashMap<>();
        int[] cursors = new int[lanes.size()];
        int target = 16;

        // First pass: prefer tracks NOT in recentShownIds for maximum freshness
        boolean progressed = true;
        while (result.size() < target && progressed) {
            progressed = false;
            for (int l = 0; l < lanes.size() && result.size() < target; l++) {
                List<MusicModels.Track> lane = lanes.get(l);
                while (cursors[l] < lane.size()) {
                    MusicModels.Track cand = lane.get(cursors[l]++);
                    if (cand == null || cand.videoId.isEmpty() || pickedIds.contains(cand.videoId)) continue;
                    if (cooldown.contains(cand.videoId) && lane.size() > 5) continue;
                    String aKey = primaryArtistKey(cand.artist);
                    if (!aKey.isEmpty() && getAffinity(aKey) <= -4.0f) continue;
                    int ac = aKey.isEmpty() ? 0 : (artistCount.containsKey(aKey) ? artistCount.get(aKey) : 0);
                    if (!aKey.isEmpty() && ac >= 2) continue;

                    pickedIds.add(cand.videoId);
                    if (!aKey.isEmpty()) artistCount.put(aKey, ac + 1);
                    result.add(cand);
                    progressed = true;
                    break;
        }
        }
        }
        recordShownIds(result);
        return result;
        }

/**
     * Re-ranks raw YTM Home/Explore shelves so shelves aligned with the user's languages,
     * moods, and artists float to the top, and off-taste clutter is demoted.
 */
    public void personalizeFeedShelves(MusicModels.HomeFeed feed, boolean isHome) {
        if (feed == null || feed.shelves.size() <= 1) return;
        final List<String> langs = getRankedLanguages(4);
        final List<String> moods = getRankedMoods(4);
        final List<String> artists = getTopBrainArtistNames(6);

        final List<String> lLow = toLowerList(langs);
        final List<String> mLow = toLowerList(moods);
        final List<String> aLow = toLowerList(artists);

        // On Explore: drop raw anonymous YTM generic "New albums & singles", "Trending", "Charts", "Top music videos"
        // because our language + mood + Music Brain shelves replace them cleanly with zero random-language bleed!
        if (!isHome) {
            Iterator<MusicModels.HomeShelf> it = feed.shelves.iterator();
            while (it.hasNext()) {
                MusicModels.HomeShelf sh = it.next();
                String tLow = (sh.title != null ? sh.title : "").toLowerCase(Locale.US).trim();
                if ("new releases for you".equals(tLow) || "albums for you".equals(tLow)) continue;
                if (tLow.contains("new album") || tLow.contains("new single") || tLow.contains("new release")
                        || tLow.contains("trending") || tLow.contains("chart")
                        || tLow.contains("top music video") || tLow.contains("podcast") || tLow.contains("episode")) {
                    it.remove();
        }
        }
        }

        final Map<MusicModels.HomeShelf, Float> shelfScores = new HashMap<>();
        for (int i = 0; i < feed.shelves.size(); i++) {
            MusicModels.HomeShelf sh = feed.shelves.get(i);
            float sc = 5.0f - (i * 0.25f);
            String titleLow = (sh.title != null ? sh.title : "").toLowerCase(Locale.US).trim();
            String strapLow = (sh.strapline != null ? sh.strapline : "").toLowerCase(Locale.US);
            String head = titleLow + " " + strapLow;

            if (isHome && !sh.tracks.isEmpty()) {
                // On Home: ALL 4-row song-grid shelves always float ABOVE carousels/albums/videos!
                sc = 120.0f - i;
            } else if ("albums for you".equals(titleLow) || "new releases for you".equals(titleLow)) {
                sc = 100.0f - i;
            } else if ("music videos for you".equals(titleLow)) {
                sc = 95.0f - i;
        } else {
                for (String l : lLow) if (head.contains(l)) sc += 4.5f;
                for (String m : mLow) if (head.contains(m)) sc += 3.5f;
                for (String a : aLow) if (head.contains(a)) sc += 5.0f;

                int matches = 0;
                for (MusicModels.CollectionItem ci : sh.items) {
                    String meta = ((ci.title != null ? ci.title : "") + " " + (ci.subtitle != null ? ci.subtitle : "")).toLowerCase(Locale.US);
                    String ak = primaryArtistKey(ci.subtitle);
                    if (!ak.isEmpty() && getAffinity(ak) > 2f) matches += 2;
                    for (String l : lLow) if (meta.contains(l)) { matches++; break; }
                    for (String m : mLow) if (meta.contains(m)) { matches++; break; }
        }
                for (MusicModels.Track t : sh.tracks) {
                    String ak = primaryArtistKey(t.artist);
                    if (!ak.isEmpty() && getAffinity(ak) > 2f) matches += 2;
        }
                sc += Math.min(8.0f, matches * 0.8f);
                if (isHome && (titleLow.contains("podcast") || titleLow.contains("episode"))) {
                    sc -= 6.0f;
        }
        }
            shelfScores.put(sh, sc);
        }

        Collections.sort(feed.shelves, new Comparator<MusicModels.HomeShelf>() {
                @Override
            public int compare(MusicModels.HomeShelf a, MusicModels.HomeShelf b) {
                float sa = shelfScores.containsKey(a) ? shelfScores.get(a) : 0f;
                float sb = shelfScores.containsKey(b) ? shelfScores.get(b) : 0f;
                    return Float.compare(sb, sa);
        }
            });
        }

/**
     * Reorders Home Mood Chips so the user's preferred/learned moods and current time-of-day
     * vibe appear right up front next to "All" and "Fresh Mix".
 */
    public void personalizeHomeChips(List<MusicModels.HomeChip> chips) {
        if (chips == null || chips.size() <= 1) return;
        final List<String> moods = toLowerList(getRankedMoods(6));
        final String[] timeHints = getTimeBucketMoodHints(currentTimeBucket());

        final Map<MusicModels.HomeChip, Float> scores = new HashMap<>();
        for (int i = 0; i < chips.size(); i++) {
            MusicModels.HomeChip c = chips.get(i);
            String t = (c.title != null ? c.title : "").toLowerCase(Locale.US);
            float sc = 2.0f - (i * 0.08f);
            sc += getMapScore(moodAffinity, t) * 0.8f;
            for (int m = 0; m < moods.size(); m++) {
                if (t.contains(moods.get(m)) || moods.get(m).contains(t)) {
                    sc += (8.0f - m);
                    break;
        }
        }
            for (String h : timeHints) {
                if (t.contains(h)) {
                    sc += 2.5f;
                    break;
        }
        }
            scores.put(c, sc);
        }
        Collections.sort(chips, new Comparator<MusicModels.HomeChip>() {
                @Override
            public int compare(MusicModels.HomeChip a, MusicModels.HomeChip b) {
                float sa = scores.containsKey(a) ? scores.get(a) : 0f;
                float sb = scores.containsKey(b) ? scores.get(b) : 0f;
                    return Float.compare(sb, sa);
        }
            });
        }

/**
     * Auto-reorders Explore "Moods & Genres" tiles so the user's favorite moods, languages,
     * and time-of-day vibes rise to the top of each section.
 */
    public void personalizeMoodSections(List<MusicModels.MoodSection> sections) {
        if (sections == null || sections.isEmpty()) return;
        final List<String> langs = toLowerList(getRankedLanguages(5));
        final List<String> moods = toLowerList(getRankedMoods(6));
        final String[] timeHints = getTimeBucketMoodHints(currentTimeBucket());

        for (MusicModels.MoodSection sec : sections) {
            if (sec == null || sec.items.size() <= 1) continue;
            final Map<MusicModels.MoodGenre, Float> scores = new HashMap<>();
            for (int i = 0; i < sec.items.size(); i++) {
                MusicModels.MoodGenre mg = sec.items.get(i);
                String t = (mg.title != null ? mg.title : "").toLowerCase(Locale.US);
                float sc = 2.0f - (i * 0.05f);
                sc += getMapScore(moodAffinity, t) * 0.9f;
                sc += getMapScore(languageAffinity, t) * 0.9f;

                for (int l = 0; l < langs.size(); l++) {
                    if (t.contains(langs.get(l))) {
                        sc += (10.0f - l * 1.2f);
                    break;
        }
        }
            for (int m = 0; m < moods.size(); m++) {
                if (t.contains(moods.get(m)) || moods.get(m).contains(t)) {
                        sc += (9.0f - m * 1.0f);
                    break;
        }
        }
            for (String h : timeHints) {
                if (t.contains(h)) {
                        sc += 2.2f;
                    break;
        }
        }
                scores.put(mg, sc);
        }
            Collections.sort(sec.items, new Comparator<MusicModels.MoodGenre>() {
                @Override
                public int compare(MusicModels.MoodGenre a, MusicModels.MoodGenre b) {
                float sa = scores.containsKey(a) ? scores.get(a) : 0f;
                float sb = scores.containsKey(b) ? scores.get(b) : 0f;
                    return Float.compare(sb, sa);
        }
            });
        }
        }

    private void scoreAndSortCollections(List<MusicModels.CollectionItem> pool,
                                         List<String> langs, List<String> moods,
                                         List<String> artists, Random r) {
        final List<String> lLow = toLowerList(langs);
        final List<String> mLow = toLowerList(moods);
        final List<String> aLow = toLowerList(artists);
        final Map<MusicModels.CollectionItem, Float> scores = new HashMap<>();

        for (int i = 0; i < pool.size(); i++) {
            MusicModels.CollectionItem ci = pool.get(i);
                    String meta = ((ci.title != null ? ci.title : "") + " " + (ci.subtitle != null ? ci.subtitle : "")).toLowerCase(Locale.US);
            float sc = 6.0f - (i * 0.12f);
            for (String l : lLow) if (meta.contains(l)) sc += 3.0f;
            for (String m : mLow) if (meta.contains(m)) sc += 2.5f;
            for (String a : aLow) if (meta.contains(a)) sc += 4.0f;
                    String ak = primaryArtistKey(ci.subtitle);
            float aff = getAffinity(ak);
            if (aff > 0f) sc += Math.min(5.0f, aff * 0.35f);
            sc += r.nextFloat() * 0.9f;
            scores.put(ci, sc);
        }
        Collections.sort(pool, new Comparator<MusicModels.CollectionItem>() {
                @Override
            public int compare(MusicModels.CollectionItem a, MusicModels.CollectionItem b) {
                float sa = scores.containsKey(a) ? scores.get(a) : 0f;
                float sb = scores.containsKey(b) ? scores.get(b) : 0f;
                    return Float.compare(sb, sa);
        }
            });
        }

    private synchronized void recordShownIds(List<MusicModels.Track> tracks) {
        if (tracks == null) return;
        for (MusicModels.Track t : tracks) {
                                if (t != null && t.videoId != null && !t.videoId.isEmpty()) {
                recentShownIds.add(t.videoId);
        }
        }
        while (recentShownIds.size() > 110) {
                Iterator<String> it = recentShownIds.iterator();
                if (it.hasNext()) {
                    it.next();
                    it.remove();
                } else break;
        }
        }

    private List<MusicModels.Track> selectDiverseSeeds(int limit, boolean shuffleBias) {
        KaiTubeDb db = KaiTubeDb.get(appCtx);
        List<MusicModels.Track> pool = new ArrayList<>();
        KaiTubeModels.VideoItem playing = PlayerEngine.get(appCtx).getCurrentVideo();
        if (playing != null && PlayerEngine.get(appCtx).isMusicSession()) {
            pool.add(MusicModels.Track.fromVideoItem(playing));
        }
        pool.addAll(db.getLikedSongs());
        pool.addAll(db.getMusicHistory(28));

        final Set<String> subscribedKeys = new HashSet<>();
        final List<MusicModels.SubscribedArtist> subArtists = db.getSubscribedArtists();
        for (MusicModels.SubscribedArtist sa : subArtists) {
            String k = primaryArtistKey(sa.name);
            if (!k.isEmpty()) subscribedKeys.add(k);
        }

        final int bucket = currentTimeBucket();
        if (!pool.isEmpty()) {
            Collections.sort(pool, new Comparator<MusicModels.Track>() {
                @Override
                public int compare(MusicModels.Track a, MusicModels.Track b) {
                    String ka = primaryArtistKey(a.artist);
                    String kb = primaryArtistKey(b.artist);
                    float sa = getAffinity(ka)
                            + getTimeAffinity(bucket, ka) * 1.6f
                            + (subscribedKeys.contains(ka) ? 10f : 0f)
                            + (shuffleBias ? rng.nextFloat() * 6.5f : rng.nextFloat() * 1.5f);
                    float sb = getAffinity(kb)
                            + getTimeAffinity(bucket, kb) * 1.6f
                            + (subscribedKeys.contains(kb) ? 10f : 0f)
                            + (shuffleBias ? rng.nextFloat() * 6.5f : rng.nextFloat() * 1.5f);
                    return Float.compare(sb, sa);
        }
            });
        }

        List<MusicModels.Track> seeds = new ArrayList<>();
        Set<String> usedArtists = new HashSet<>();
        Set<String> usedIds = new HashSet<>();
        for (MusicModels.Track t : pool) {
            if (seeds.size() >= limit) break;
            if (t == null || t.videoId == null || t.videoId.isEmpty() || !usedIds.add(t.videoId)) continue;
            String aKey = primaryArtistKey(t.artist);
            if (!aKey.isEmpty() && getAffinity(aKey) <= -3.0f) continue;
            if (aKey.isEmpty() || usedArtists.add(aKey)) {
                seeds.add(t);
        }
        }

        // Fill remaining seed slots from Subscribed Artists + onboarded Favorite Artists, Moods & Languages
        if (seeds.size() < limit) {
            List<String> queries = new ArrayList<>();
        for (MusicModels.SubscribedArtist sa : subArtists) {
                if (sa.name != null && !sa.name.trim().isEmpty()) {
                    queries.add(sa.name.trim());
        }
        }
            List<String> rankedLangs = getRankedLanguages(3);
            List<String> rankedMoods = getRankedMoods(3);
            String leadLang = rankedLangs.isEmpty() ? "" : (rankedLangs.get(0) + " ");
        synchronized (this) {
                queries.addAll(preferredArtists);
        }
            for (String m : rankedMoods) queries.add(leadLang + m + " songs");
            for (String l : rankedLangs) queries.add(l + " hit songs");
            // Ensure at least 6 diverse seed queries even on fresh first-time install
            queries.add(leadLang + "romantic songs");
            queries.add(leadLang + "chill lofi songs");
            queries.add(leadLang + "trending hits");
            queries.add("Bollywood top songs");
            queries.add("Punjabi hit songs");

            if (!queries.isEmpty()) {
                Collections.shuffle(queries, rng);
                for (String q : queries) {
            if (seeds.size() >= limit) break;
                    MusicModels.Track seed = resolveOnboardingSeed(q, shuffleBias);
                    if (seed != null && seed.videoId != null && !seed.videoId.isEmpty()
                            && usedIds.add(seed.videoId)) {
                        String aKey = primaryArtistKey(seed.artist);
            if (aKey.isEmpty() || usedArtists.add(aKey)) {
                            seeds.add(seed);
        }
        }
        }
        }
        }
        return seeds;
        }

    private MusicModels.Track resolveOnboardingSeed(String query, boolean pickRandom) {
        if (query == null || query.trim().isEmpty()) return null;
        String key = query.trim().toLowerCase(Locale.US);
        if (!pickRandom) {
        synchronized (this) {
                MusicModels.Track cached = onboardingSeedCache.get(key);
                if (cached != null) return cached;
        }
        }
        try {
            MusicModels.SearchResults res = MusicInnerTubeClient.get(appCtx)
                    .searchFast(query, MusicInnerTubeClient.FILTER_SONG);
            if (res != null && !res.tracks.isEmpty()) {
                int idx = pickRandom ? rng.nextInt(Math.min(5, res.tracks.size())) : 0;
                MusicModels.Track picked = res.tracks.get(idx);
        synchronized (this) {
                    onboardingSeedCache.put(key, picked);
        }
                return picked;
        }
        } catch (Throwable ignored) {}
        return null;
        }

/**
     * Builds a fresh mixed song list across all subscribed artists for the chosen mood category.
     * Shuffles artist order and track picks on every cold launch and pull-down refresh.
 */
    public List<MusicModels.Track> buildSubscribedArtistsMoodMix(String mood, boolean forceFresh) {
        final String cleanMood = (mood == null || mood.trim().isEmpty()) ? "All" : mood.trim();
        final String cacheKey = cleanMood.toLowerCase(Locale.US);
        if (!forceFresh) {
        synchronized (this) {
                List<MusicModels.Track> cached = subscribedMoodMixCache.get(cacheKey);
                if (cached != null && !cached.isEmpty()) {
                    return new ArrayList<>(cached);
        }
        }
        }

        List<MusicModels.SubscribedArtist> subs = KaiTubeDb.get(appCtx).getSubscribedArtists();
        if (subs.isEmpty()) return Collections.emptyList();

        final Random mixRng = new Random(System.nanoTime() ^ rng.nextLong());
        List<MusicModels.SubscribedArtist> picked = new ArrayList<>(subs);
        Collections.shuffle(picked, mixRng);
        int maxArtists = Math.min(2, picked.size());
        final boolean isAll = "All".equalsIgnoreCase(cleanMood);

        List<Future<List<MusicModels.Track>>> futures = new ArrayList<>();
        for (int i = 0; i < maxArtists; i++) {
            final MusicModels.SubscribedArtist artist = picked.get(i);
            futures.add(LANE_POOL.submit(new Callable<List<MusicModels.Track>>() {
                @Override
                public List<MusicModels.Track> call() {
                    try {
                        MusicInnerTubeClient client = MusicInnerTubeClient.get(appCtx);
                        String q = isAll
                                ? (artist.name + " songs")
                                : (artist.name + " " + cleanMood.toLowerCase(Locale.US) + " songs");
                        MusicModels.SearchResults res = client.searchFast(q, MusicInnerTubeClient.FILTER_SONG);
                        List<MusicModels.Track> lane = new ArrayList<>();
                        if (res != null && !res.tracks.isEmpty()) {
                            lane.addAll(res.tracks);
                        }
                        if (!isAll && lane.isEmpty()) {
                            MusicModels.SearchResults fb = client.searchFast(
                                    artist.name + " songs", MusicInnerTubeClient.FILTER_SONG);
                            if (fb != null && !fb.tracks.isEmpty()) {
                                lane.addAll(fb.tracks);
                            }
                        }
                        Collections.shuffle(lane, mixRng);
                        return lane;
                    } catch (Throwable ignored) {
                        return Collections.emptyList();
                    }
                }
            }));
        }

        List<List<MusicModels.Track>> lanes = new ArrayList<>();
        for (Future<List<MusicModels.Track>> f : futures) {
            try {
                List<MusicModels.Track> lane = f.get();
                if (lane != null && !lane.isEmpty()) lanes.add(lane);
            } catch (Throwable ignored) {}
        }
        if (lanes.isEmpty()) {
            synchronized (this) {
                List<MusicModels.Track> stale = subscribedMoodMixCache.get(cacheKey);
                if (stale != null && !stale.isEmpty()) {
                    return new ArrayList<>(stale);
                }
            }
            return Collections.emptyList();
        }

        List<MusicModels.Track> mixed = new ArrayList<>();
        Set<String> seenIds = new HashSet<>();
        int[] cursors = new int[lanes.size()];
        int target = 24;
        boolean progressed = true;
        while (mixed.size() < target && progressed) {
            progressed = false;
            for (int l = 0; l < lanes.size() && mixed.size() < target; l++) {
                List<MusicModels.Track> lane = lanes.get(l);
                while (cursors[l] < lane.size()) {
                    MusicModels.Track t = lane.get(cursors[l]++);
                    if (t == null || t.videoId == null || t.videoId.isEmpty()) continue;
                    if (!seenIds.add(t.videoId)) continue;
                    mixed.add(t);
                    progressed = true;
                    break;
        }
        }
        }
        Collections.shuffle(mixed, mixRng);

        synchronized (this) {
            subscribedMoodMixCache.put(cacheKey, new ArrayList<>(mixed));
        }
        return mixed;
        }

    // ==================== STATS & BACKUP/RESTORE ====================

    public synchronized BrainSnapshot getSnapshot() {
        BrainSnapshot s = new BrainSnapshot();
        s.totalListenSec = totalListenSec;
        s.totalSongsPlayed = totalSongsPlayed;
        System.arraycopy(timeBuckets, 0, s.timeBuckets, 0, 4);
        s.learningEnabled = learningEnabled;

        List<ArtistStat> playedList = new ArrayList<>();
        List<ArtistStat> seedList = new ArrayList<>();
        Set<String> allKeys = new HashSet<>(artistAffinity.keySet());
        allKeys.addAll(artistPlays.keySet());
        for (String k : allKeys) {
            float sc = artistAffinity.containsKey(k) ? artistAffinity.get(k) : 0f;
            int plays = artistPlays.containsKey(k) ? artistPlays.get(k) : 0;
            String disp = artistNames.containsKey(k) ? artistNames.get(k) : k;
            if (plays > 0) {
                playedList.add(new ArtistStat(k, disp, sc, plays));
            } else if (sc > 0f) {
                seedList.add(new ArtistStat(k, disp, sc, 0));
        }
        }
        List<ArtistStat> list = !playedList.isEmpty() ? playedList : seedList;
        Collections.sort(list, new Comparator<ArtistStat>() {
                @Override
            public int compare(ArtistStat a, ArtistStat b) {
                if (b.plays != a.plays) return Integer.compare(b.plays, a.plays);
                return Float.compare(b.score, a.score);
        }
            });
        for (int i = 0; i < Math.min(8, list.size()); i++) {
            s.topArtists.add(list.get(i));
        }
        return s;
        }

    public synchronized String exportJson() {
        try {
            JSONObject root = new JSONObject();
            root.put("totalListenSec", totalListenSec);
            root.put("totalSongsPlayed", totalSongsPlayed);
            root.put("lastDecayDay", lastDecayDay);
            JSONArray tb = new JSONArray();
            for (int v : timeBuckets) tb.put(v);
            root.put("timeBuckets", tb);

            JSONArray artists = new JSONArray();
            for (Map.Entry<String, Float> e : artistAffinity.entrySet()) {
                JSONObject o = new JSONObject();
                String k = e.getKey();
                o.put("k", k);
                o.put("n", artistNames.containsKey(k) ? artistNames.get(k) : k);
                o.put("s", e.getValue());
                o.put("p", artistPlays.containsKey(k) ? artistPlays.get(k) : 0);
                artists.put(o);
        }
            root.put("artists", artists);

            JSONObject ma = new JSONObject();
            for (Map.Entry<String, Float> e : moodAffinity.entrySet()) ma.put(e.getKey(), e.getValue());
            root.put("moodAffinity", ma);

            JSONObject la = new JSONObject();
            for (Map.Entry<String, Float> e : languageAffinity.entrySet()) la.put(e.getKey(), e.getValue());
            root.put("languageAffinity", la);

            JSONArray taArr = new JSONArray();
        for (int b = 0; b < 4; b++) {
                JSONObject bo = new JSONObject();
                for (Map.Entry<String, Float> e : timeArtistAffinity[b].entrySet()) {
                    bo.put(e.getKey(), e.getValue());
        }
                taArr.put(bo);
        }
            root.put("timeArtistAffinity", taArr);

            JSONArray pa = new JSONArray();
            for (String a : preferredArtists) pa.put(a);
            root.put("preferredArtists", pa);
            JSONArray pm = new JSONArray();
            for (String m : preferredMoods) pm.put(m);
            root.put("preferredMoods", pm);
            JSONArray pl = new JSONArray();
            for (String l : preferredLanguages) pl.put(l);
            root.put("preferredLanguages", pl);
            return root.toString();
                    } catch (Throwable ignored) {
            return "{}";
        }
        }

    public synchronized boolean importJson(String raw) {
        try {
            importJsonInternal(new JSONObject(raw));
        persistAsync();
            return true;
                    } catch (Throwable ignored) {
            return false;
        }
        }

    private void importJsonInternal(JSONObject root) {
        totalListenSec = root.optLong("totalListenSec", 0L);
        totalSongsPlayed = root.optInt("totalSongsPlayed", 0);
        lastDecayDay = root.optLong("lastDecayDay", System.currentTimeMillis() / 86_400_000L);
        JSONArray tb = root.optJSONArray("timeBuckets");
        if (tb != null && tb.length() == 4) {
            for (int i = 0; i < 4; i++) timeBuckets[i] = tb.optInt(i, 0);
        }
        artistAffinity.clear();
        artistPlays.clear();
        artistNames.clear();
        JSONArray artists = root.optJSONArray("artists");
        if (artists != null) {
            for (int i = 0; i < artists.length(); i++) {
                JSONObject o = artists.optJSONObject(i);
                if (o == null) continue;
                String k = o.optString("k", "");
                if (k.isEmpty()) continue;
                artistAffinity.put(k, (float) o.optDouble("s", 0.0));
                artistPlays.put(k, o.optInt("p", 0));
                artistNames.put(k, o.optString("n", k));
        }
        }
        moodAffinity.clear();
        JSONObject ma = root.optJSONObject("moodAffinity");
        if (ma != null) {
            Iterator<String> it = ma.keys();
            while (it.hasNext()) {
                String k = it.next();
                moodAffinity.put(k, (float) ma.optDouble(k, 0.0));
        }
        }
        languageAffinity.clear();
        JSONObject la = root.optJSONObject("languageAffinity");
        if (la != null) {
            Iterator<String> it = la.keys();
            while (it.hasNext()) {
                String k = it.next();
                languageAffinity.put(k, (float) la.optDouble(k, 0.0));
        }
        }
        for (int b = 0; b < 4; b++) timeArtistAffinity[b].clear();
        JSONArray taArr = root.optJSONArray("timeArtistAffinity");
        if (taArr != null && taArr.length() == 4) {
        for (int b = 0; b < 4; b++) {
                JSONObject bo = taArr.optJSONObject(b);
                if (bo == null) continue;
                Iterator<String> it = bo.keys();
            while (it.hasNext()) {
                String k = it.next();
                    timeArtistAffinity[b].put(k, (float) bo.optDouble(k, 0.0));
        }
        }
        }
        preferredArtists.clear();
        JSONArray pa = root.optJSONArray("preferredArtists");
        if (pa != null) {
            for (int i = 0; i < pa.length(); i++) {
                String a = pa.optString(i, "").trim();
                if (!a.isEmpty()) preferredArtists.add(a);
        }
        }
        preferredMoods.clear();
        JSONArray pm = root.optJSONArray("preferredMoods");
        if (pm != null) {
            for (int i = 0; i < pm.length(); i++) {
                String m = pm.optString(i, "").trim();
                if (!m.isEmpty()) preferredMoods.add(m);
        }
        }
        preferredLanguages.clear();
        JSONArray pl = root.optJSONArray("preferredLanguages");
        if (pl != null) {
            for (int i = 0; i < pl.length(); i++) {
                String l = pl.optString(i, "").trim();
                if (!l.isEmpty()) preferredLanguages.add(l);
        }
        }
        }

    public static String currentVibeLabel() {
        int b = currentTimeBucket();
        if (b == 0) return "Morning Boost";
        if (b == 1) return "Afternoon Flow";
        if (b == 2) return "Evening Chill";
        return "Late Night";
        }

    public static int currentTimeBucket() {
        int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        if (h >= 5 && h < 12) return 0;
        if (h >= 12 && h < 17) return 1;
        if (h >= 17 && h < 22) return 2;
        return 3;
        }

    // ==================== EXPLORE: SMART LANGUAGE + MOOD + VIBE TRENDING SONGS ====================

/**
     * Trending Songs driven by user's ranked Languages + ranked Moods + learned taste
     * with anti-repetition and negative-affinity filtering.
 */
    public List<MusicModels.Track> buildMoodLangTrendingSongs(boolean forceRefresh) {
        List<String> langs = getRankedLanguages(3);
        List<String> moods = getRankedMoods(3);

        Random r = new Random(System.currentTimeMillis() + (forceRefresh ? 7919L : 0L));
        List<String> langCopy = new ArrayList<>(langs);
        List<String> moodCopy = new ArrayList<>(moods);
        if (langCopy.size() > 1) Collections.shuffle(langCopy, r);
        if (moodCopy.size() > 1) Collections.shuffle(moodCopy, r);

            List<String> queries = new ArrayList<>();
        int maxQ = Math.min(2, Math.max(1, langCopy.size() * moodCopy.size()));
        for (int i = 0; i < maxQ; i++) {
            String lang = langCopy.get(i % langCopy.size());
            String mood = moodCopy.get(i % moodCopy.size());
            String q = ("Trending".equalsIgnoreCase(mood) || "All".equalsIgnoreCase(mood))
                    ? (lang + " trending songs top hits")
                    : (lang + " " + mood + " trending songs");
            if (!queries.contains(q)) queries.add(q);
        }

        List<Future<List<MusicModels.Track>>> futures = new ArrayList<>();
        for (final String q : queries) {
            futures.add(LANE_POOL.submit(new Callable<List<MusicModels.Track>>() {
                @Override
                public List<MusicModels.Track> call() {
                    List<MusicModels.Track> out = new ArrayList<>();
        try {
            MusicModels.SearchResults res = MusicInnerTubeClient.get(appCtx)
                                .searchFast(q, MusicInnerTubeClient.FILTER_SONG);
                if (res != null && res.tracks != null) {
                    for (MusicModels.Track t : res.tracks) {
                                if (t != null && t.videoId != null && !t.videoId.isEmpty()) {
                            t.isVideo = false;
                                    out.add(t);
                                    if (out.size() >= 6) break;
        }
        }
        }
        } catch (Throwable ignored) {}
        return out;
        }
            }));
        }

        List<MusicModels.Track> pool = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Future<List<MusicModels.Track>> f : futures) {
        try {
                List<MusicModels.Track> list = f.get();
                if (list == null) continue;
                for (MusicModels.Track t : list) {
                    if (seen.add(t.videoId)) {
                    String ak = primaryArtistKey(t.artist);
                        if (!ak.isEmpty() && getAffinity(ak) <= -4.0f) continue;
                            pool.add(t);
        }
        }
        } catch (Throwable ignored) {}
        }

        final List<String> lLow = toLowerList(langs);
        final List<String> mLow = toLowerList(moods);
        final Map<String, Float> scores = new HashMap<>();
        for (int i = 0; i < pool.size(); i++) {
            MusicModels.Track t = pool.get(i);
            String meta = ((t.title != null ? t.title : "") + " " + (t.artist != null ? t.artist : "")).toLowerCase(Locale.US);
            float sc = 10.0f - (i * 0.15f);
            for (String l : lLow) if (meta.contains(l)) sc += 2.5f;
            for (String m : mLow) if (meta.contains(m)) sc += 2.0f;
            float aff = getAffinity(primaryArtistKey(t.artist));
            if (aff > 0f) sc += Math.min(3.5f, aff * 0.25f);
            if (meta.contains("trending") || meta.contains("hit") || meta.contains("official")) sc += 0.8f;
            sc += r.nextFloat() * 0.6f;
            scores.put(t.videoId, sc);
        }
            Collections.sort(pool, new Comparator<MusicModels.Track>() {
                @Override
                public int compare(MusicModels.Track a, MusicModels.Track b) {
                float sa = scores.containsKey(a.videoId) ? scores.get(a.videoId) : 0f;
                float sb = scores.containsKey(b.videoId) ? scores.get(b.videoId) : 0f;
                    return Float.compare(sb, sa);
        }
            });
        return pool.size() > 16 ? new ArrayList<>(pool.subList(0, 16)) : pool;
        }

    // ==================== EXPLORE & HOME: SMART VIDEO CHARTS ====================

/**
     * Music Videos powered by the fusion of Ranked Language + Ranked Mood + Top Brain Artists
     * + Time-of-Day vibe, fetched in parallel.
 */
    public List<MusicModels.Track> buildBrainVideoCharts(boolean forceRefresh) {
        List<String> langs = getRankedLanguages(3);
        List<String> moods = getRankedMoods(3);
        List<String> brainArtists = getTopBrainArtistNames(4);

        Random r = new Random(System.currentTimeMillis() + (forceRefresh ? 13337L : 31L));
        String primaryLang = langs.get(r.nextInt(langs.size()));
        String primaryMood = moods.get(r.nextInt(moods.size()));

            List<String> queries = new ArrayList<>();
        queries.add(primaryLang + " " + primaryMood + " official music video");
        if (!brainArtists.isEmpty()) {
            queries.add(brainArtists.get(0) + " official music video");
        } else {
            String secondLang = langs.size() > 1 ? langs.get((langs.indexOf(primaryLang) + 1) % langs.size()) : primaryLang;
            queries.add(secondLang + " top music videos");
        }

        List<Future<List<MusicModels.Track>>> futures = new ArrayList<>();
        for (final String q : queries) {
            futures.add(LANE_POOL.submit(new Callable<List<MusicModels.Track>>() {
                @Override
                public List<MusicModels.Track> call() {
                    List<MusicModels.Track> out = new ArrayList<>();
        try {
            MusicModels.SearchResults res = MusicInnerTubeClient.get(appCtx)
                                .searchFast(q, MusicInnerTubeClient.FILTER_VIDEO);
                if (res != null && res.tracks != null) {
                    for (MusicModels.Track t : res.tracks) {
                                if (t != null && t.videoId != null && !t.videoId.isEmpty()
                                        && !isLongJukeboxOrCompilationVideo(t)) {
                            t.isVideo = true;
                                    out.add(t);
                                    if (out.size() >= 6) break;
        }
        }
        }
        } catch (Throwable ignored) {}
        return out;
        }
            }));
        }

        List<MusicModels.Track> pool = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Future<List<MusicModels.Track>> f : futures) {
        try {
                List<MusicModels.Track> list = f.get();
                if (list == null) continue;
                for (MusicModels.Track t : list) {
                    if (seen.add(t.videoId)) {
                    String ak = primaryArtistKey(t.artist);
                        if (!ak.isEmpty() && getAffinity(ak) <= -4.0f) continue;
                            pool.add(t);
        }
        }
        } catch (Throwable ignored) {}
        }

        final List<String> lLow = toLowerList(langs);
        final List<String> mLow = toLowerList(moods);
        final int bucket = currentTimeBucket();
        final Map<String, Float> scores = new HashMap<>();

        for (int i = 0; i < pool.size(); i++) {
            MusicModels.Track t = pool.get(i);
            String meta = ((t.title != null ? t.title : "") + " " + (t.artist != null ? t.artist : "")).toLowerCase(Locale.US);
            float sc = 8.0f - (i * 0.12f);
            for (String l : lLow) if (meta.contains(l)) sc += 3.0f;
            for (String m : mLow) if (meta.contains(m)) sc += 2.5f;
            String aKey = primaryArtistKey(t.artist);
            float aff = getAffinity(aKey) + getTimeAffinity(bucket, aKey);
            if (aff > 0f) sc += Math.min(5.5f, aff * 0.45f);
            for (String ba : brainArtists) {
                if (meta.contains(ba.toLowerCase(Locale.US))) {
                    sc += 3.5f;
                    break;
        }
        }
            if (meta.contains("official video") || meta.contains("music video")) sc += 1.2f;
            sc += r.nextFloat() * 0.5f;
            scores.put(t.videoId, sc);
        }
            Collections.sort(pool, new Comparator<MusicModels.Track>() {
                @Override
                public int compare(MusicModels.Track a, MusicModels.Track b) {
                float sa = scores.containsKey(a.videoId) ? scores.get(a.videoId) : 0f;
                float sb = scores.containsKey(b.videoId) ? scores.get(b.videoId) : 0f;
                    return Float.compare(sb, sa);
        }
            });
        return pool.size() > 16 ? new ArrayList<>(pool.subList(0, 16)) : pool;
        }

    private static boolean isLongJukeboxOrCompilationVideo(MusicModels.Track t) {
        if (t == null) return true;
        if (t.durationSec > 600L) return true;
        String dur = t.durationText != null ? t.durationText.trim() : "";
        if (dur.split(":").length >= 3) return true;
        if (dur.contains(":")) {
        try {
                int mins = Integer.parseInt(dur.substring(0, dur.indexOf(':')).trim());
                if (mins >= 10) return true;
        } catch (Throwable ignored) {}
        }
        String titleLow = t.title != null ? t.title.toLowerCase(Locale.US) : "";
        return titleLow.contains("jukebox") || titleLow.contains("nonstop")
                || titleLow.contains("playlist") || titleLow.contains("full album")
                || titleLow.contains("1 hour") || titleLow.contains("audio mix")
                || titleLow.contains("mix |") || titleLow.contains("mashup");
        }

    private synchronized float getAffinity(String artistKey) {
        if (artistKey == null || artistKey.isEmpty()) return 0f;
        Float v = artistAffinity.get(artistKey);
        return v == null ? 0f : v;
        }

    private synchronized float getTimeAffinity(int bucket, String artistKey) {
        if (bucket < 0 || bucket > 3 || artistKey == null || artistKey.isEmpty()) return 0f;
        Float v = timeArtistAffinity[bucket].get(artistKey);
        return v == null ? 0f : v;
        }

    private static float getMapScore(Map<String, Float> map, String key) {
        if (map == null || key == null || key.isEmpty()) return 0f;
        Float v = map.get(key);
        return v == null ? 0f : v;
        }

    private static List<String> toLowerList(List<String> in) {
        List<String> out = new ArrayList<>();
        if (in != null) {
            for (String s : in) {
                if (s != null && !s.trim().isEmpty()) out.add(s.trim().toLowerCase(Locale.US));
        }
        }
        return out;
        }

    private static boolean containsIgnoreCase(Set<String> set, String target) {
        for (String s : set) {
            if (s.equalsIgnoreCase(target)) return true;
        }
            return false;
        }

    private static String capitalizeLabel(String raw) {
        if (raw == null || raw.trim().isEmpty()) return "";
        String[] parts = raw.trim().split("\\s+");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) sb.append(' ');
            String p = parts[i];
            if (!p.isEmpty()) {
                sb.append(Character.toUpperCase(p.charAt(0)));
                if (p.length() > 1) sb.append(p.substring(1));
        }
        }
        return sb.toString();
        }

    public static String primaryArtistKey(String artist) {
        if (artist == null || artist.trim().isEmpty()) return "";
        String a = cleanDisplayArtist(artist).toLowerCase(Locale.US);
        int sep = a.indexOf(',');
        if (sep > 0) a = a.substring(0, sep);
        sep = a.indexOf('&');
        if (sep > 0) a = a.substring(0, sep);
        return a.trim();
        }

    private static String cleanDisplayArtist(String artist) {
        if (artist == null) return "";
        String a = artist.replaceAll("(?i)\\s*-\\s*Topic$", "").trim();
        int sep = a.indexOf(',');
        if (sep > 0) a = a.substring(0, sep).trim();
        return a;
        }
        }
