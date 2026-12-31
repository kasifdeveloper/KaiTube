package com.kaitube;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import okhttp3.ConnectionPool;
import okhttp3.Dns;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Pure-Java YouTube Music InnerTube (WEB_REMIX) client inspired by Flow's InnertubeMusicService.
 * Fetches Music Home (Quick Picks, Mood chips, Carousels), Explore, Moods & Genres,
 * Filtered Music Search (Songs / Videos / Albums / Artists / Playlists),
 * Album / Artist / Playlist detail pages, and Infinite Radio Up-Next queues.
 */
public final class MusicInnerTubeClient {

    private static final String API_BASE = "https://music.youtube.com/youtubei/v1/";
    private static final String CLIENT_NAME = "WEB_REMIX";
    private static final String CLIENT_VERSION = "1.20261122.17.00";
    private static final String USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0";
    private static final MediaType JSON_MEDIA = MediaType.parse("application/json; charset=utf-8");

    // Exact Flow / YouTube Music search filter params
    public static final String FILTER_ALL = "";
    public static final String FILTER_SONG = "EgWKAQIIAWoKEAkQBRAKEAMQBA%3D%3D";
    public static final String FILTER_VIDEO = "EgWKAQIQAWoKEAkQChAFEAMQBA%3D%3D";
    public static final String FILTER_ALBUM = "EgWKAQIYAWoKEAkQChAFEAMQBA%3D%3D";
    public static final String FILTER_ARTIST = "EgWKAQIgAWoKEAkQChAFEAMQBA%3D%3D";
    public static final String FILTER_PLAYLIST = "EgeKAQQoAEABagoQAxAEEAoQCRAF";

    private static volatile MusicInnerTubeClient instance;

    private final OkHttpClient http;
    private final Map<String, CacheEntry<MusicModels.HomeFeed>> homeCache = new HashMap<>();
    private CacheEntry<List<MusicModels.MoodSection>> moodsCache;
    private CacheEntry<MusicModels.HomeFeed> exploreCache;
    private final long sessionSalt = System.currentTimeMillis() ^ System.nanoTime();
    private int refreshCounter = 0;

    public static final class SearchSuggestionResult {
        public final List<String> queries = new ArrayList<>();
        public final List<MusicModels.CollectionItem> items = new ArrayList<>();
    }
    private CacheEntry<MusicModels.HomeFeed> chartsCache;
    private final Map<String, CacheEntry<MusicModels.SearchResults>> searchCache = new HashMap<>();
    private static final long HOME_TTL_MS = 15 * 60 * 1000L;
    private static final long MOODS_TTL_MS = 6 * 60 * 60 * 1000L;
    private static final long SEARCH_TTL_MS = 10 * 60 * 1000L;
    private static final long RATE_LIMIT_COOLDOWN_MS = 20 * 1000L;
    private static final long VISITOR_TTL_MS = 6L * 60L * 60L * 1000L;
    private static final String PREF_INNERTUBE = "kaitube_music_innertube_v1";
    private static final String KEY_VISITOR_DATA = "visitor_data";
    private static final String KEY_VISITOR_TS = "visitor_data_ts";

    private static final Pattern PAT_VISITOR_VALID = Pattern.compile("^Cg[ts]");
    private static final Pattern PAT_SW_VISITOR = Pattern.compile("\"(Cg[ts][A-Za-z0-9_%-]{10,})\"");
    private static final Pattern PAT_SW_CLIENT_NAME = Pattern.compile("INNERTUBE_CLIENT_NAME\":\"([A-Z_]+)\"");
    private static final Pattern PAT_SW_VERSION_1 = Pattern.compile("INNERTUBE_CONTEXT_CLIENT_VERSION\":\"([0-9.]+?)\"");
    private static final Pattern PAT_SW_VERSION_2 = Pattern.compile("innertube_context_client_version\":\"([0-9.]+?)\"");
    private static final Pattern PAT_SW_VERSION_3 = Pattern.compile("client\\.version=([0-9.]+)");

    // Flow-grade anti-429 session, live clientVersion & pacing controls
    private final Semaphore apiGate = new Semaphore(3, true);
    private final Object paceLock = new Object();
    private final Object sessionInitLock = new Object();
    private long lastDispatchMs = 0L;
    private volatile String visitorData = "";
    private volatile String liveClientVersion = CLIENT_VERSION;
    private volatile boolean swVersionAttempted = false;
    private volatile long rateLimitedUntilMs = 0L;
    private volatile long lastRerollMs = 0L;

    private static final class CacheEntry<T> {
        final T data;
        final long fetchedAt;
        CacheEntry(T data) {
            this.data = data;
            this.fetchedAt = System.currentTimeMillis();
    }
    }

    /** Application context kept for DB access (history/radio seeding). */
    private static Context appCtx;

    public static MusicInnerTubeClient get(Context ctx) {
        if (ctx != null) {
            appCtx = ctx.getApplicationContext() != null ? ctx.getApplicationContext() : ctx;
    }
        if (instance == null) {
            synchronized (MusicInnerTubeClient.class) {
        if (instance == null) {
                    instance = new MusicInnerTubeClient();
    }
    }
    }
        return instance;
    }

    private MusicInnerTubeClient() {
        this.http = new OkHttpClient.Builder()
                .connectionPool(new ConnectionPool(12, 5, TimeUnit.MINUTES))
                .dns(Dns.SYSTEM)
                .connectTimeout(12, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .writeTimeout(12, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .build();
    }

    public boolean isRateLimited() {
        return System.currentTimeMillis() < rateLimitedUntilMs;
    }

    public void resetRateLimitForManualRefresh() {
        rateLimitedUntilMs = 0L;
    }

    public void clearFeedCachesOnly() {
        synchronized (homeCache) {
            homeCache.clear();
        }
        exploreCache = null;
        chartsCache = null;
        synchronized (categoryTrackCache) { categoryTrackCache.clear(); }
    }

    public void clearCache() {
        synchronized (homeCache) {
            homeCache.clear();
    }
        moodsCache = null;
        exploreCache = null;
        chartsCache = null;
        synchronized (categoryTrackCache) { categoryTrackCache.clear(); }
        synchronized (searchCache) { searchCache.clear(); }
    }

    // ==================== LOW-LEVEL INNERTUBE POST ====================

    private void loadPersistedVisitorData() {
        if (visitorData != null && !visitorData.isEmpty()) return;
        if (appCtx == null) return;
        try {
            android.content.SharedPreferences sp = appCtx.getSharedPreferences(PREF_INNERTUBE, Context.MODE_PRIVATE);
            String saved = sp.getString(KEY_VISITOR_DATA, "");
            long savedTs = sp.getLong(KEY_VISITOR_TS, 0L);
            boolean fresh = (savedTs == 0L) || (System.currentTimeMillis() - savedTs < VISITOR_TTL_MS);
            if (fresh && saved != null && PAT_VISITOR_VALID.matcher(saved).find()) {
                visitorData = saved;
            }
        } catch (Throwable ignored) {}
    }

    private void saveVisitorData(String vd) {
        if (vd == null || !PAT_VISITOR_VALID.matcher(vd).find()) return;
        visitorData = vd;
        if (appCtx == null) return;
        try {
            appCtx.getSharedPreferences(PREF_INNERTUBE, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_VISITOR_DATA, vd)
                    .putLong(KEY_VISITOR_TS, System.currentTimeMillis())
                    .apply();
        } catch (Throwable ignored) {}
    }

    private boolean rerollVisitorIdentity() {
        synchronized (sessionInitLock) {
            long now = System.currentTimeMillis();
            if (now - lastRerollMs < 15_000L) {
                return false;
            }
            lastRerollMs = now;
            visitorData = "";
            String minted = mintVisitorId();
            if (minted == null || minted.isEmpty()) {
                minted = mintVisitorFromSwJsData();
            }
            if (minted != null && !minted.isEmpty()) {
                saveVisitorData(minted);
                return true;
            }
            return false;
        }
    }

    /**
     * Ensures a genuine visitorData (minted via visitor_id -> sw.js_data fallback)
     * and live WEB_REMIX clientVersion (from music.youtube.com/sw.js) are ready before
     * sending search/browse requests, preventing empty responses and bot-throttling.
     */
    private void ensureSessionReady() {
        loadPersistedVisitorData();
        boolean needVisitor = (visitorData == null || visitorData.isEmpty());
        boolean needSwVer = !swVersionAttempted;
        if (!needVisitor && !needSwVer) return;

        synchronized (sessionInitLock) {
            loadPersistedVisitorData();
            if (!swVersionAttempted) {
                swVersionAttempted = true;
                try {
                    Request swReq = new Request.Builder()
                            .url("https://music.youtube.com/sw.js")
                            .get()
                            .header("User-Agent", USER_AGENT)
                            .header("Origin", "https://music.youtube.com")
                            .header("Referer", "https://music.youtube.com/")
                            .build();
                    try (Response swResp = http.newCall(swReq).execute()) {
                        if (swResp.isSuccessful() && swResp.body() != null) {
                            String body = swResp.body().string();
                            Matcher cm = PAT_SW_CLIENT_NAME.matcher(body);
                            String servedName = cm.find() ? cm.group(1) : null;
                            if (servedName == null || CLIENT_NAME.equals(servedName)) {
                                String found = null;
                                Matcher m1 = PAT_SW_VERSION_1.matcher(body);
                                if (m1.find()) found = m1.group(1);
                                if (found == null) {
                                    Matcher m2 = PAT_SW_VERSION_2.matcher(body);
                                    if (m2.find()) found = m2.group(1);
                                }
                                if (found == null) {
                                    Matcher m3 = PAT_SW_VERSION_3.matcher(body);
                                    if (m3.find()) found = m3.group(1);
                                }
                                if (found != null && !found.isEmpty()) {
                                    liveClientVersion = found;
                                }
                            }
                        }
                    }
                } catch (Throwable ignored) {}
            }

            if (visitorData == null || visitorData.isEmpty()) {
                // Step 1: Official visitor_id endpoint (<1 KB response)
                String minted = mintVisitorId();
                // Step 2: Fallback to music.youtube.com/sw.js_data
                if (minted == null || minted.isEmpty()) {
                    minted = mintVisitorFromSwJsData();
                }
                if (minted != null && !minted.isEmpty()) {
                    saveVisitorData(minted);
                }
            }
        }
    }

    private String mintVisitorId() {
        try {
            String gl = Locale.getDefault().getCountry();
            if (gl == null || gl.length() != 2) gl = "IN";
            String hl = Locale.getDefault().getLanguage();
            if (hl == null || hl.length() != 2) hl = "en";
            JSONObject clientObj = new JSONObject();
            clientObj.put("clientName", CLIENT_NAME);
            clientObj.put("clientVersion", liveClientVersion);
            clientObj.put("gl", gl.toUpperCase(Locale.US));
            clientObj.put("hl", hl.toLowerCase(Locale.US));
            JSONObject ctx = new JSONObject();
            ctx.put("client", clientObj);
            JSONObject payload = new JSONObject();
            payload.put("context", ctx);

            @SuppressWarnings("deprecation")
            RequestBody rb = RequestBody.create(JSON_MEDIA, payload.toString());
            Request req = new Request.Builder()
                    .url("https://www.youtube.com/youtubei/v1/visitor_id?prettyPrint=false")
                    .post(rb)
                    .header("User-Agent", USER_AGENT)
                    .header("X-Goog-Api-Format-Version", "1")
                    .header("X-Origin", "https://music.youtube.com")
                    .header("Origin", "https://music.youtube.com")
                    .header("Referer", "https://music.youtube.com/")
                    .header("X-YouTube-Client-Name", "67")
                    .header("X-YouTube-Client-Version", liveClientVersion)
                    .build();
            try (Response resp = http.newCall(req).execute()) {
                if (resp.isSuccessful() && resp.body() != null) {
                    JSONObject json = new JSONObject(resp.body().string());
                    JSONObject rc = json.optJSONObject("responseContext");
                    if (rc != null) {
                        String vd = rc.optString("visitorData", "");
                        if (PAT_VISITOR_VALID.matcher(vd).find()) return vd;
                    }
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private String mintVisitorFromSwJsData() {
        try {
            Request req = new Request.Builder()
                    .url("https://music.youtube.com/sw.js_data")
                    .get()
                    .header("User-Agent", USER_AGENT)
                    .header("Origin", "https://music.youtube.com")
                    .header("Referer", "https://music.youtube.com/")
                    .build();
            try (Response resp = http.newCall(req).execute()) {
                if (resp.isSuccessful() && resp.body() != null) {
                    String raw = resp.body().string();
                    Matcher m = PAT_SW_VISITOR.matcher(raw);
                    if (m.find()) return m.group(1);
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private JSONObject post(String endpoint, JSONObject body) throws IOException {
        return postInternal(endpoint, body, true);
    }

    private JSONObject postInternal(String endpoint, JSONObject body, boolean allowRerollRetry) throws IOException {
        long now = System.currentTimeMillis();
        if (now < rateLimitedUntilMs) {
            throw new IOException("YouTube Music rate limit active (cooling down)");
        }
        boolean acquired = false;
        try {
            apiGate.acquire();
            acquired = true;

            // Gentle 85ms pacing between dispatches to avoid WAF burst-rate 429s
            synchronized (paceLock) {
                long t = System.currentTimeMillis();
                if (t < rateLimitedUntilMs) {
                    throw new IOException("YouTube Music rate limit active (cooling down)");
                }
                long waitMs = (lastDispatchMs + 85L) - t;
                if (waitMs > 0L) {
                    try { Thread.sleep(Math.min(waitMs, 150L)); } catch (InterruptedException ignored) {}
                }
                lastDispatchMs = System.currentTimeMillis();
            }

            String gl = Locale.getDefault().getCountry();
            if (gl == null || gl.length() != 2) gl = "IN";
            String hl = Locale.getDefault().getLanguage();
            if (hl == null || hl.length() != 2) hl = "en";

            ensureSessionReady();
            String vd = visitorData;
            String ver = liveClientVersion;
            JSONObject clientObj = new JSONObject();
            clientObj.put("clientName", CLIENT_NAME);
            clientObj.put("clientVersion", ver);
            clientObj.put("gl", gl.toUpperCase(Locale.US));
            clientObj.put("hl", hl.toLowerCase(Locale.US));
            if (vd != null && !vd.isEmpty()) {
                clientObj.put("visitorData", vd);
            }

            JSONObject contextObj = new JSONObject();
            contextObj.put("client", clientObj);
            body.put("context", contextObj);

            @SuppressWarnings("deprecation")
            RequestBody reqBody = RequestBody.create(JSON_MEDIA, body.toString());
            Request.Builder rbBuilder = new Request.Builder()
                    .url(API_BASE + endpoint + "?prettyPrint=false")
                    .post(reqBody)
                    .header("User-Agent", USER_AGENT)
                    .header("X-Goog-Api-Format-Version", "1")
                    .header("X-Origin", "https://music.youtube.com")
                    .header("Origin", "https://music.youtube.com")
                    .header("Referer", "https://music.youtube.com/")
                    .header("X-YouTube-Client-Name", "67")
                    .header("X-YouTube-Client-Version", ver)
                    .header("Accept-Language", hl + "-" + gl + "," + hl + ";q=0.9,en;q=0.8");
            if (vd != null && !vd.isEmpty()) {
                rbBuilder.header("X-Goog-Visitor-Id", vd);
            }
            Request req = rbBuilder.build();

            try (Response resp = http.newCall(req).execute()) {
                ResponseBody rb = resp.body();
                int code = resp.code();
                if (code == 429 || code == 403) {
                    if (allowRerollRetry) {
                        if (acquired) {
                            apiGate.release();
                            acquired = false;
                        }
                        rerollVisitorIdentity();
                        try { Thread.sleep(450L); } catch (InterruptedException ignored) {}
                        return postInternal(endpoint, new JSONObject(body.toString()), false);
                    }
                    if (code == 429) {
                        rateLimitedUntilMs = System.currentTimeMillis() + RATE_LIMIT_COOLDOWN_MS;
                    }
                    throw new IOException("InnerTube " + endpoint + " HTTP " + code + " (rate limited)");
                }
                if (!resp.isSuccessful() || rb == null) {
                    throw new IOException("InnerTube " + endpoint + " HTTP " + code);
                }
                JSONObject json = new JSONObject(rb.string());
                JSONObject rc = json.optJSONObject("responseContext");
                if (rc != null) {
                    String newVd = rc.optString("visitorData", "");
                    if (newVd != null && !newVd.isEmpty() && !newVd.equals(visitorData)) {
                        saveVisitorData(newVd);
                    }
                }
                return json;
            }
        } catch (IOException ioe) {
            throw ioe;
        } catch (Exception e) {
            throw new IOException("InnerTube parse error: " + e.getMessage(), e);
        } finally {
            if (acquired) apiGate.release();
        }
    }

    // ==================== MUSIC HOME ====================

    public MusicModels.HomeFeed fetchHome(String browseId, String params, boolean forceRefresh) throws IOException {
        String bid = (browseId == null || browseId.isEmpty()) ? "FEmusic_home" : browseId;
        String key = bid + "|" + (params == null ? "" : params);
        if (!forceRefresh) {
        synchronized (homeCache) {
                CacheEntry<MusicModels.HomeFeed> c = homeCache.get(key);
                if (c != null && (System.currentTimeMillis() - c.fetchedAt) < HOME_TTL_MS
                        && !c.data.shelves.isEmpty()) {
                    return c.data;
    }
    }
    }

        JSONObject body = new JSONObject();
        try {
            body.put("browseId", bid);
            if (params != null && !params.isEmpty()) {
                body.put("params", params);
    }
        } catch (Exception ignored) {}

        JSONObject root = post("browse", body);
        MusicModels.HomeFeed feed = parseBrowseToHomeFeed(root);
        if (forceRefresh) refreshCounter++;
        applySessionRotation(feed, true);
        if (!feed.shelves.isEmpty()) {
        synchronized (homeCache) {
                homeCache.put(key, new CacheEntry<>(feed));
    }
    }
        return feed;
    }

    // ==================== EXPLORE ====================

    public MusicModels.HomeFeed fetchExplore(boolean forceRefresh) throws IOException {
        if (!forceRefresh && exploreCache != null
                && (System.currentTimeMillis() - exploreCache.fetchedAt) < HOME_TTL_MS
                && !exploreCache.data.shelves.isEmpty()) {
            return exploreCache.data;
    }
        JSONObject body = new JSONObject();
        try {
            body.put("browseId", "FEmusic_explore");
        } catch (Exception ignored) {}
        JSONObject root = post("browse", body);
        MusicModels.HomeFeed feed = parseBrowseToHomeFeed(root);
        if (forceRefresh) refreshCounter++;
        applySessionRotation(feed, true);
        if (!feed.shelves.isEmpty()) {
            exploreCache = new CacheEntry<>(feed);
    }
        return feed;
    }

    // ==================== REAL YOUTUBE MUSIC CHARTS (TRENDING / TOP SONGS) ====================

    public MusicModels.HomeFeed fetchCharts(boolean forceRefresh) throws IOException {
        if (!forceRefresh && chartsCache != null
                && (System.currentTimeMillis() - chartsCache.fetchedAt) < HOME_TTL_MS
                && !chartsCache.data.shelves.isEmpty()) {
            return chartsCache.data;
    }
        JSONObject body = new JSONObject();
        try {
            body.put("browseId", "FEmusic_charts");
        } catch (Exception ignored) {}
        JSONObject root = post("browse", body);
        MusicModels.HomeFeed feed = parseBrowseToHomeFeed(root);
        if (forceRefresh) refreshCounter++;
        applySessionRotation(feed, false);
        if (!feed.shelves.isEmpty()) {
            chartsCache = new CacheEntry<>(feed);
    }
        return feed;
    }

    private void applySessionRotation(MusicModels.HomeFeed feed, boolean shuffleShelves) {
        if (feed == null || feed.shelves.isEmpty()) return;
        Random rng = new Random(sessionSalt + (refreshCounter * 7919L));
        for (MusicModels.HomeShelf sh : feed.shelves) {
            if (sh.tracks.size() > 3) Collections.shuffle(sh.tracks, rng);
            if (sh.items.size() > 3) Collections.shuffle(sh.items, rng);
    }
        if (shuffleShelves && feed.shelves.size() > 2) {
            List<MusicModels.HomeShelf> tail = new ArrayList<>(feed.shelves.subList(1, feed.shelves.size()));
            Collections.shuffle(tail, rng);
            for (int i = 0; i < tail.size(); i++) {
                feed.shelves.set(i + 1, tail.get(i));
    }
    }
    }

    // ==================== MOODS & GENRES ====================

    public List<MusicModels.MoodSection> fetchMoodsAndGenres(boolean forceRefresh) throws IOException {
        if (!forceRefresh && moodsCache != null
                && (System.currentTimeMillis() - moodsCache.fetchedAt) < MOODS_TTL_MS
                && !moodsCache.data.isEmpty()) {
            return moodsCache.data;
    }
        JSONObject body = new JSONObject();
        try {
            body.put("browseId", "FEmusic_moods_and_genres");
        } catch (Exception ignored) {}
        JSONObject root = post("browse", body);
        List<MusicModels.MoodSection> sections = new ArrayList<>();

        JSONObject slr = findSectionListRenderer(root);
        if (slr != null) {
            JSONArray contents = slr.optJSONArray("contents");
            if (contents != null) {
                for (int i = 0; i < contents.length(); i++) {
                    JSONObject item = contents.optJSONObject(i);
                    if (item == null) continue;
                    JSONObject grid = item.optJSONObject("gridRenderer");
                    if (grid == null) continue;
                    MusicModels.MoodSection sec = new MusicModels.MoodSection();
                    sec.title = extractText(optObj(optObj(grid, "header"), "gridHeaderRenderer", "title"));
                    if (sec.title.isEmpty()) sec.title = "Moods & Genres";
                    JSONArray gItems = grid.optJSONArray("items");
                    if (gItems != null) {
                        for (int j = 0; j < gItems.length(); j++) {
                            JSONObject btn = optObj(gItems.optJSONObject(j), "musicNavigationButtonRenderer");
                            if (btn == null) continue;
                            String title = extractText(btn.optJSONObject("buttonText"));
                            JSONObject ep = optObj(btn, "clickCommand", "browseEndpoint");
                            if (title.isEmpty() || ep == null) continue;
                            MusicModels.MoodGenre mg = new MusicModels.MoodGenre();
                            mg.title = title;
                            mg.browseId = ep.optString("browseId", "");
                            mg.params = ep.optString("params", "");
                            long rawColor = optObj(btn, "solid") != null
                                    ? optObj(btn, "solid").optLong("leftStripeColor", 0xFFFF3D57L)
                                    : 0xFFFF3D57L;
                            mg.stripeColor = (int) (rawColor | 0xFF000000L);
                            sec.items.add(mg);
    }
    }
                    if (!sec.items.isEmpty()) {
                        sections.add(sec);
    }
    }
    }
    }
        if (!sections.isEmpty()) {
            moodsCache = new CacheEntry<>(sections);
    }
        return sections;
    }

    // ==================== LIVE SEARCH SUGGESTIONS (FLOW PARITY) ====================

    public SearchSuggestionResult fetchSearchSuggestions(String query) throws IOException {
        SearchSuggestionResult out = new SearchSuggestionResult();
        if (query == null || query.trim().isEmpty()) return out;
        JSONObject body = new JSONObject();
        try {
            body.put("input", query.trim());
        } catch (Exception ignored) {}

        JSONObject root = post("music/get_search_suggestions", body);
        JSONArray contents = root.optJSONArray("contents");
        if (contents == null) return out;
        Set<String> seenQ = new HashSet<>();
                for (int i = 0; i < contents.length(); i++) {
            JSONObject sec = optObj(contents.optJSONObject(i), "searchSuggestionsSectionRenderer");
            if (sec == null) continue;
            JSONArray items = sec.optJSONArray("contents");
            if (items == null) continue;
            for (int j = 0; j < items.length(); j++) {
                JSONObject it = items.optJSONObject(j);
                if (it == null) continue;
                JSONObject ssr = it.optJSONObject("searchSuggestionRenderer");
                if (ssr != null) {
                    String qText = extractText(ssr.optJSONObject("suggestion"));
                    if (!qText.isEmpty() && seenQ.add(qText.toLowerCase(Locale.US))) {
                        out.queries.add(qText);
    }
                    continue;
    }
                JSONObject rli = it.optJSONObject("musicResponsiveListItemRenderer");
                if (rli != null) {
                    MusicModels.CollectionItem ci = parseResponsiveListItem(rli);
                    if (ci != null) out.items.add(ci);
    }
    }
    }
        return out;
    }

    // ==================== MUSIC SEARCH ====================

    public MusicModels.SearchResults search(String query, String filterParam) throws IOException {
        return search(query, filterParam, true);
    }

    public MusicModels.SearchResults searchFast(String query, String filterParam) throws IOException {
        return search(query, filterParam, false);
    }

    public MusicModels.SearchResults search(String query, String filterParam, boolean fetchContinuation) throws IOException {
        final String sKey = (query == null ? "" : query.trim().toLowerCase(Locale.US))
                + "|" + (filterParam == null ? "" : filterParam) + "|" + (fetchContinuation ? "2" : "1");
        synchronized (searchCache) {
            CacheEntry<MusicModels.SearchResults> c = searchCache.get(sKey);
            if (c != null && (System.currentTimeMillis() - c.fetchedAt) < SEARCH_TTL_MS) {
                return c.data;
            }
        }
        JSONObject body = new JSONObject();
        try {
            body.put("query", query);
            if (filterParam != null && !filterParam.isEmpty()) {
                body.put("params", filterParam);
    }
        } catch (Exception ignored) {}

        JSONObject root = post("search", body);
        MusicModels.SearchResults out = new MusicModels.SearchResults();

        JSONObject slr = findSearchSectionList(root);
        if (slr == null) return out;

            JSONArray contents = slr.optJSONArray("contents");
        if (contents == null) return out;

                for (int i = 0; i < contents.length(); i++) {
            JSONObject c = contents.optJSONObject(i);
            if (c == null) continue;

            // Top Result card
            JSONObject cardShelf = c.optJSONObject("musicCardShelfRenderer");
            if (cardShelf != null && out.topResult == null) {
                MusicModels.CollectionItem top = parseTopResultCard(cardShelf);
                if (top != null) out.topResult = top;
                // Some top result cards also include sub-contents (related songs)
                JSONArray subContents = cardShelf.optJSONArray("contents");
                if (subContents != null) {
                    for (int k = 0; k < subContents.length(); k++) {
                        JSONObject rli = optObj(subContents.optJSONObject(k), "musicResponsiveListItemRenderer");
                if (rli != null) {
                    MusicModels.CollectionItem ci = parseResponsiveListItem(rli);
                            addSearchItem(out, ci);
    }
    }
    }
    }

            // Standard Music Shelf (+ continuation token for deep results)
            JSONObject shelf = c.optJSONObject("musicShelfRenderer");
            if (shelf != null) {
                JSONArray items = shelf.optJSONArray("contents");
                if (items != null) {
            for (int j = 0; j < items.length(); j++) {
                        JSONObject rli = optObj(items.optJSONObject(j), "musicResponsiveListItemRenderer");
                if (rli != null) {
                    MusicModels.CollectionItem ci = parseResponsiveListItem(rli);
                            addSearchItem(out, ci);
    }
    }
    }
                String cont = fetchContinuation ? extractContinuationToken(shelf.optJSONArray("continuations")) : null;
                if (fetchContinuation && cont != null && !cont.isEmpty() && filterParam != null && !filterParam.isEmpty()) {
        try {
                        JSONObject cBody = new JSONObject();
                        cBody.put("continuation", cont);
                        JSONObject cRoot = post("search", cBody);
                        JSONObject cShelf = optObj(cRoot, "continuationContents", "musicShelfContinuation");
                        if (cShelf != null) {
                            JSONArray cItems = cShelf.optJSONArray("contents");
                            if (cItems != null) {
                                for (int j = 0; j < cItems.length(); j++) {
                                    JSONObject rli = optObj(cItems.optJSONObject(j), "musicResponsiveListItemRenderer");
                if (rli != null) {
                                        addSearchItem(out, parseResponsiveListItem(rli));
    }
    }
    }
    }
                    } catch (Throwable ignored) {}
    }
    }
    }
        if (out != null && (!out.tracks.isEmpty() || !out.collections.isEmpty() || out.topResult != null)) {
            synchronized (searchCache) {
                if (searchCache.size() > 64) searchCache.clear();
                searchCache.put(sKey, new CacheEntry<>(out));
            }
        }
        return out;
    }

    private void addSearchItem(MusicModels.SearchResults out, MusicModels.CollectionItem ci) {
        if (ci == null) return;
        if ((ci.type == MusicModels.TYPE_SONG || ci.type == MusicModels.TYPE_VIDEO) && ci.asTrack != null) {
            out.tracks.add(ci.asTrack);
        } else {
            out.collections.add(ci);
    }
    }

    // ==================== ALBUM / ARTIST / PLAYLIST DETAILS ====================

    public MusicModels.CollectionDetails fetchCollectionDetails(String rawBrowseId, int hintType) throws IOException {
        return fetchCollectionDetails(rawBrowseId, null, hintType);
    }

    public MusicModels.CollectionDetails fetchCollectionDetails(String rawBrowseId, String params, int hintType) throws IOException {
        String bid = rawBrowseId == null ? "" : rawBrowseId.trim();

        // Daily Mix / Radio Mix (RDAMVM<videoId>) -> fetch 48 real songs via /next deep radio!
        if (bid.startsWith("RDAMVM") && bid.length() > 6) {
            String seedVid = bid.substring(6);
            MusicModels.CollectionDetails mix = new MusicModels.CollectionDetails();
            mix.id = bid;
            mix.type = MusicModels.TYPE_PLAYLIST;
            mix.title = "Daily Mix";
            List<MusicModels.Track> radioTracks = fetchDeepRadioUpNext(seedVid, null, 48);
            mix.tracks.addAll(radioTracks);
            mix.subtitle = mix.tracks.size() + " songs • Personalized Mix";
            if (!mix.tracks.isEmpty()) {
                mix.thumb = mix.tracks.get(0).highResThumb();
    }
            return mix;
    }

        if (bid.startsWith("PL") || bid.startsWith("RDCLAK") || bid.startsWith("OLAK")) {
            bid = "VL" + bid;
    }
        JSONObject body = new JSONObject();
        try {
            body.put("browseId", bid);
            if (params != null && !params.isEmpty()) {
                body.put("params", params);
    }
        } catch (Exception ignored) {}

        JSONObject root = post("browse", body);
        MusicModels.CollectionDetails details = new MusicModels.CollectionDetails();
        details.id = bid;
        details.type = hintType;

        // Parse header (Artist / Album / Playlist responsive header)
        JSONObject header = root.optJSONObject("header");
        if (header != null) {
            JSONObject h = header.optJSONObject("musicImmersiveHeaderRenderer");
            if (h == null) h = header.optJSONObject("musicDetailHeaderRenderer");
            if (h == null) h = header.optJSONObject("musicVisualHeaderRenderer");
            if (h != null) {
                details.title = extractText(h.optJSONObject("title"));
                details.subtitle = extractText(h.optJSONObject("subtitle"));
                details.description = extractText(h.optJSONObject("description"));
                details.thumb = extractBestThumb(optObj(h, "thumbnail", "musicThumbnailRenderer", "thumbnail"));
                if (details.thumb.isEmpty()) {
                    details.thumb = extractBestThumb(optObj(h, "foregroundThumbnail", "musicThumbnailRenderer", "thumbnail"));
    }
    }
    }

        // Two-column browse (newer YTM Album/Playlist layout)
        JSONObject twoCol = optObj(root, "contents", "twoColumnBrowseResultsRenderer");
        if (twoCol != null) {
            JSONArray tabs = twoCol.optJSONArray("tabs");
            if (tabs != null && tabs.length() > 0) {
                JSONObject tabSlr = optObj(tabs.optJSONObject(0), "tabRenderer", "content", "sectionListRenderer");
                if (tabSlr != null) {
                    JSONArray tc = tabSlr.optJSONArray("contents");
                    if (tc != null && tc.length() > 0) {
                        JSONObject rh = optObj(tc.optJSONObject(0), "musicResponsiveHeaderRenderer");
                        if (rh != null) {
                            if (details.title.isEmpty()) details.title = extractText(rh.optJSONObject("title"));
                            String sub = extractText(rh.optJSONObject("subtitle"));
                            String strap = extractText(rh.optJSONObject("straplineTextOne"));
                            if (details.subtitle.isEmpty()) {
                                details.subtitle = !strap.isEmpty() && !sub.isEmpty() ? (strap + " • " + sub)
                                        : (!strap.isEmpty() ? strap : sub);
    }
                if (details.thumb.isEmpty()) {
                                details.thumb = extractBestThumb(optObj(rh, "thumbnail", "musicThumbnailRenderer", "thumbnail"));
    }
    }
    }
    }
    }
            JSONObject secSlr = optObj(twoCol, "secondaryContents", "sectionListRenderer");
            if (secSlr != null) {
                parseDetailSectionList(secSlr, details);
    }
    }

        // Single-column browse (Artist page & classic Playlist/Album layout)
        JSONObject slr = findSectionListRenderer(root);
        if (slr != null) {
            parseDetailSectionList(slr, details);
    }

        // Fallback: if a playlist/radio browse returned 0 tracks, fetch via /next playlistId directly
        if (details.tracks.isEmpty() && rawBrowseId != null && !rawBrowseId.isEmpty()) {
            String plId = rawBrowseId.startsWith("VL") ? rawBrowseId.substring(2) : rawBrowseId;
            if (plId.startsWith("PL") || plId.startsWith("RD") || plId.startsWith("OLAK")) {
        try {
                    Set<String> seen = new HashSet<>();
                    Map<String, Integer> ac = new HashMap<>();
                    String cont = fetchRadioPage("", plId, null, seen, ac, details.tracks, 80);
                    int pCount = 0;
                    while (cont != null && !cont.isEmpty() && details.tracks.size() < 80 && pCount < 2) {
                        cont = fetchRadioPage("", plId, cont, seen, ac, details.tracks, 80);
                        pCount++;
    }
                    } catch (Throwable ignored) {}
    }
    }

        // For Artist pages: clean unrelated clutter shelves & order authentic discography cleanly
        if (details.type == MusicModels.TYPE_ARTIST || hintType == MusicModels.TYPE_ARTIST) {
            curateArtistShelves(details);
    }

        // Fill album cover fallback on tracks if album page omits per-row thumbnails
        if (!details.thumb.isEmpty()) {
            for (MusicModels.Track t : details.tracks) {
                if (t.thumb == null || t.thumb.isEmpty()) {
                    t.thumb = details.thumb;
    }
                if ((t.artist == null || t.artist.isEmpty()) && hintType == MusicModels.TYPE_ARTIST) {
                    t.artist = details.title;
    }
    }
    }
        return details;
    }

    private void parseDetailSectionList(JSONObject slr, MusicModels.CollectionDetails details) {
            JSONArray contents = slr.optJSONArray("contents");
        if (contents == null) return;
                for (int i = 0; i < contents.length(); i++) {
            JSONObject c = contents.optJSONObject(i);
            if (c == null) continue;

            // Tracks shelf (Album / Playlist / Artist Top Songs)
            JSONObject ms = c.optJSONObject("musicShelfRenderer");
            if (ms == null) ms = c.optJSONObject("musicPlaylistShelfRenderer");
            if (ms != null) {
                JSONArray items = ms.optJSONArray("contents");
                if (items != null) {
            for (int j = 0; j < items.length(); j++) {
                        JSONObject rli = optObj(items.optJSONObject(j), "musicResponsiveListItemRenderer");
                if (rli != null) {
                    MusicModels.CollectionItem ci = parseResponsiveListItem(rli);
                            if (ci != null && ci.asTrack != null && !ci.asTrack.videoId.isEmpty()) {
                                details.tracks.add(ci.asTrack);
    }
    }
    }
    }
                // Follow up to 3 continuation pages so full playlists (100+ songs) load completely
                String cont = extractContinuationToken(ms.optJSONArray("continuations"));
                int pages = 0;
                while (cont != null && !cont.isEmpty() && details.tracks.size() < 150 && pages < 3) {
                    pages++;
        try {
                        JSONObject cBody = new JSONObject();
                        cBody.put("continuation", cont);
                        JSONObject cRoot = post("browse", cBody);
                        JSONObject cCont = optObj(cRoot, "continuationContents", "musicPlaylistShelfContinuation");
                        if (cCont == null) cCont = optObj(cRoot, "continuationContents", "musicShelfContinuation");
                        if (cCont == null) break;
                        JSONArray cItems = cCont.optJSONArray("contents");
                            if (cItems != null) {
                                for (int j = 0; j < cItems.length(); j++) {
                                    JSONObject rli = optObj(cItems.optJSONObject(j), "musicResponsiveListItemRenderer");
                if (rli != null) {
                    MusicModels.CollectionItem ci = parseResponsiveListItem(rli);
                            if (ci != null && ci.asTrack != null && !ci.asTrack.videoId.isEmpty()) {
                                details.tracks.add(ci.asTrack);
    }
    }
    }
    }
                        cont = extractContinuationToken(cCont.optJSONArray("continuations"));
                    } catch (Throwable ignored) {
                        break;
    }
    }

                // Artist Top Songs "See all" bottomEndpoint -> auto-fetch full 50-100 top songs!
                if (details.type == MusicModels.TYPE_ARTIST && details.tracks.size() <= 10) {
                    JSONObject bep = optObj(ms, "bottomEndpoint", "browseEndpoint");
                    if (bep != null) {
                        String moreBid = bep.optString("browseId", "");
                        String morePar = bep.optString("params", "");
                        if (!moreBid.isEmpty()) {
                            fetchMoreArtistTracks(moreBid, morePar, details);
    }
    }
    }
    }

            // Related Carousels (Artist Albums / Singles / Related Artists)
            JSONObject carousel = c.optJSONObject("musicCarouselShelfRenderer");
            if (carousel != null) {
                MusicModels.HomeShelf shelf = parseCarouselShelf(carousel);
                if (shelf != null && (!shelf.items.isEmpty() || !shelf.tracks.isEmpty())) {
                    details.shelves.add(shelf);
    }
    }

            // Full Discography Grid (returned by Artist Albums / Singles "See all" MPAD... endpoints)
            JSONObject grid = c.optJSONObject("gridRenderer");
            if (grid != null) {
                MusicModels.HomeShelf gShelf = parseGridShelf(grid);
                if (gShelf != null && (!gShelf.items.isEmpty() || !gShelf.tracks.isEmpty())) {
                    details.shelves.add(gShelf);
    }
    }
    }
    }

    private void fetchMoreArtistTracks(String browseId, String params, MusicModels.CollectionDetails details) {
        try {
        JSONObject body = new JSONObject();
            body.put("browseId", browseId);
            if (params != null && !params.isEmpty()) {
                body.put("params", params);
    }
        JSONObject root = post("browse", body);
                    Set<String> seen = new HashSet<>();
            for (MusicModels.Track t : details.tracks) {
                if (t != null && t.videoId != null) seen.add(t.videoId);
    }
        JSONObject slr = findSectionListRenderer(root);
            if (slr == null) {
                slr = optObj(root, "contents", "twoColumnBrowseResultsRenderer", "secondaryContents", "sectionListRenderer");
    }
            if (slr == null) return;
            JSONArray contents = slr.optJSONArray("contents");
        if (contents == null) return;
                for (int i = 0; i < contents.length(); i++) {
            JSONObject c = contents.optJSONObject(i);
            if (c == null) continue;
                JSONObject ms = c.optJSONObject("musicPlaylistShelfRenderer");
                if (ms == null) ms = c.optJSONObject("musicShelfRenderer");
                if (ms == null) continue;
                JSONArray items = ms.optJSONArray("contents");
                if (items != null) {
                    for (int j = 0; j < items.length() && details.tracks.size() < 200; j++) {
                        JSONObject rli = optObj(items.optJSONObject(j), "musicResponsiveListItemRenderer");
                if (rli != null) {
                    MusicModels.CollectionItem ci = parseResponsiveListItem(rli);
                            if (ci != null && ci.asTrack != null && !ci.asTrack.videoId.isEmpty()
                                    && seen.add(ci.asTrack.videoId)) {
                                details.tracks.add(ci.asTrack);
    }
    }
    }
    }
                String cont = extractContinuationToken(ms.optJSONArray("continuations"));
                int pages = 0;
                while (cont != null && !cont.isEmpty() && details.tracks.size() < 200 && pages < 5) {
                    pages++;
        try {
                        JSONObject cBody = new JSONObject();
                        cBody.put("continuation", cont);
                        JSONObject cRoot = post("browse", cBody);
                        JSONObject cCont = optObj(cRoot, "continuationContents", "musicPlaylistShelfContinuation");
                        if (cCont == null) cCont = optObj(cRoot, "continuationContents", "musicShelfContinuation");
                        if (cCont == null) break;
                        JSONArray cItems = cCont.optJSONArray("contents");
                            if (cItems != null) {
                            for (int j = 0; j < cItems.length() && details.tracks.size() < 200; j++) {
                                    JSONObject rli = optObj(cItems.optJSONObject(j), "musicResponsiveListItemRenderer");
                if (rli != null) {
                    MusicModels.CollectionItem ci = parseResponsiveListItem(rli);
                            if (ci != null && ci.asTrack != null && !ci.asTrack.videoId.isEmpty()
                                    && seen.add(ci.asTrack.videoId)) {
                                details.tracks.add(ci.asTrack);
    }
    }
    }
    }
                        cont = extractContinuationToken(cCont.optJSONArray("continuations"));
                    } catch (Throwable ignored) {
                        break;
    }
    }
    }
                    } catch (Throwable ignored) {
    }
    }

    private MusicModels.HomeShelf parseGridShelf(JSONObject grid) {
                    MusicModels.HomeShelf shelf = new MusicModels.HomeShelf();
        shelf.title = extractText(optObj(grid, "header", "gridHeaderRenderer", "title"));
                    JSONArray gItems = grid.optJSONArray("items");
        if (gItems == null) return null;
        for (int i = 0; i < gItems.length(); i++) {
            JSONObject obj = gItems.optJSONObject(i);
            if (obj == null) continue;
            JSONObject twoRow = obj.optJSONObject("musicTwoRowItemRenderer");
            if (twoRow != null) {
                MusicModels.CollectionItem ci = parseTwoRowItem(twoRow);
                if (ci != null) shelf.items.add(ci);
                    continue;
    }
            JSONObject rli = obj.optJSONObject("musicResponsiveListItemRenderer");
                if (rli != null) {
                    MusicModels.CollectionItem ci = parseResponsiveListItem(rli);
                                if (ci != null && ci.asTrack != null) shelf.tracks.add(ci.asTrack);
    }
    }
        return shelf;
    }

    private void curateArtistShelves(MusicModels.CollectionDetails details) {
        if (details == null) return;
        String artistName = details.title != null ? details.title.trim() : "";
        String artistLow = artistName.toLowerCase(Locale.US);

        List<MusicModels.HomeShelf> filtered = new ArrayList<>();
        MusicModels.HomeShelf videosShelf = null;

        for (MusicModels.HomeShelf s : details.shelves) {
            if (s == null) continue;
            String low = s.title == null ? "" : s.title.toLowerCase(Locale.US).trim();
            // Remove unrelated "Featured on" playlists, random mashup "Live performances", podcasts/episodes
            if (low.contains("featured on") || low.contains("live performance")
                    || low.contains("podcast") || low.contains("episode")) {
                    continue;
    }
            // Strict artist-only filter for Albums, Singles & EPs, and Playlists:
            // Remove generic multi-artist compilation spam completely; hide the whole shelf if nothing genuine remains!
            if (low.contains("album") || low.contains("single") || low.contains("ep") || low.contains("playlist")) {
                List<MusicModels.CollectionItem> authentic = new ArrayList<>();
                for (MusicModels.CollectionItem ci : s.items) {
                    if (ci == null || ci.title == null || ci.title.isEmpty()) continue;
                    if (isGenericCompilationAlbum(ci.title, ci.subtitle)) continue;
                        authentic.add(ci);
    }
                    s.items.clear();
                    s.items.addAll(authentic);
                if (s.items.isEmpty() && s.tracks.isEmpty()) {
                    continue; // Hide section completely if this artist has no genuine items here
    }
    }
            if (low.contains("video")) {
                videosShelf = s;
    }
            filtered.add(s);
    }

        // Enrich Artist Videos shelf if it has fewer than 12 videos so full artist music videos appear
        if (!artistName.isEmpty() && (videosShelf == null || videosShelf.items.size() < 12)) {
        try {
                MusicModels.SearchResults vRes = search(artistName + " official music video", FILTER_VIDEO);
                if (vRes != null && vRes.tracks != null && !vRes.tracks.isEmpty()) {
                    Set<String> seenVids = new HashSet<>();
                    if (videosShelf != null) {
                        for (MusicModels.CollectionItem ci : videosShelf.items) {
                            if (ci != null && ci.id != null && !ci.id.isEmpty()) seenVids.add(ci.id);
    }
    }
                    List<MusicModels.CollectionItem> extraVids = new ArrayList<>();
                    for (MusicModels.Track t : vRes.tracks) {
                        if (t == null || t.videoId == null || t.videoId.isEmpty() || !seenVids.add(t.videoId)) continue;
                        String meta = ((t.artist != null ? t.artist : "") + " " + (t.title != null ? t.title : "")).toLowerCase(Locale.US);
                        if (!artistLow.isEmpty() && !meta.contains(artistLow)) continue;
                            t.isVideo = true;
        MusicModels.CollectionItem ci = new MusicModels.CollectionItem();
                        ci.id = t.videoId;
                        ci.title = t.title;
                        ci.subtitle = (t.durationText != null && !t.durationText.isEmpty())
                                ? (t.durationText + " • " + t.artist) : t.artist;
                        ci.thumb = t.highResThumb();
                        ci.type = MusicModels.TYPE_VIDEO;
                ci.asTrack = t;
                        extraVids.add(ci);
                        if ((videosShelf != null ? videosShelf.items.size() : 0) + extraVids.size() >= 16) break;
    }
                    if (!extraVids.isEmpty()) {
                        if (videosShelf == null) {
                            videosShelf = new MusicModels.HomeShelf();
                            videosShelf.title = "Videos";
                            filtered.add(videosShelf);
    }
                        videosShelf.items.addAll(extraVids);
    }
    }
                    } catch (Throwable ignored) {}
    }

        java.util.Collections.sort(filtered, new java.util.Comparator<MusicModels.HomeShelf>() {
            private int rank(MusicModels.HomeShelf s) {
                String low = s.title == null ? "" : s.title.toLowerCase(Locale.US);
                if (low.contains("album")) return 1;
                if (low.contains("single") || low.contains("ep")) return 2;
                if (low.contains("playlist")) return 3;
                if (low.contains("video")) return 4;
                if (low.contains("fans") || low.contains("similar")) return 5;
                return 6;
    }
                    @Override
            public int compare(MusicModels.HomeShelf a, MusicModels.HomeShelf b) {
                return Integer.compare(rank(a), rank(b));
    }
        });
        details.shelves.clear();
        details.shelves.addAll(filtered);
    }

    public static boolean isGenericCompilationAlbum(String title, String subtitle) {
        String low = (title == null ? "" : title.toLowerCase(Locale.US)) + " "
                + (subtitle == null ? "" : subtitle.toLowerCase(Locale.US));
        return low.contains("winter vibes") || low.contains("endless love")
                || low.contains("wedding trending") || low.contains("nonstop")
                || low.contains("jukebox") || low.contains("hit songs 202")
                || low.contains("best of 202") || low.contains("bollywood hits")
                || low.contains("aaram se bollywood") || low.contains("pyaar ka jaadu")
                || low.contains("sukoon &") || low.contains("ishq ke baad ka mausam")
                || low.contains("love tracks") || low.contains("romantic hits")
                || low.contains("party mix") || low.contains("sad songs 202")
                || low.contains("love songs 202") || low.contains("trending hits")
                || low.contains("valentine") || low.contains("monsoon hits")
                || low.contains("various artists") || low.contains("chill vibes")
                || low.contains("heartbreak hits") || low.contains("top 20")
                || low.contains("top 50") || low.contains("lofi flip")
                || low.contains("mashup") || low.contains("rainy day");
    }

    // ==================== INFINITE RADIO UP-NEXT (60-80+ DEEP POOL) ====================

    public List<MusicModels.Track> fetchRadioUpNext(String videoId) throws IOException {
        return fetchDeepRadioUpNext(videoId, null, 45);
    }

/**
     * Fetches a deep, artist-diverse radio pool (up to targetCount tracks, e.g. 60-80)
     * by following YouTube Music continuation tokens and seeding a secondary diverse-artist
     * radio pass if the first continuation ends early. Enforces Flow's max-2-per-artist cap.
 */
    public List<MusicModels.Track> fetchDeepRadioUpNext(String seedVideoId,
                                                        Set<String> excludeIds,
                                                        int targetCount) throws IOException {
        List<MusicModels.Track> out = new ArrayList<>();
        if (seedVideoId == null || seedVideoId.isEmpty()) return out;

                    Set<String> seen = new HashSet<>();
        if (excludeIds != null) seen.addAll(excludeIds);
        seen.add(seedVideoId);
        Map<String, Integer> artistCounts = new HashMap<>();

        String continuation = fetchRadioPage(seedVideoId, "RDAMVM" + seedVideoId, null, seen, artistCounts, out, targetCount);

        // Follow up to 3 continuation pages to reach 60-80 tracks
                int pages = 0;
        while (continuation != null && !continuation.isEmpty() && out.size() < targetCount && pages < 3) {
            continuation = fetchRadioPage(seedVideoId, "RDAMVM" + seedVideoId, continuation, seen, artistCounts, out, targetCount);
                    pages++;
    }

        // If YTM ended early (< targetCount), expand via a secondary diverse-artist track seed
        if (out.size() < targetCount && !out.isEmpty()) {
            int secondarySeeds = 0;
            for (int i = out.size() - 1; i >= 0 && out.size() < targetCount && secondarySeeds < 2; i -= Math.max(1, out.size() / 3)) {
                String altSeed = out.get(i).videoId;
                if (altSeed != null && !altSeed.isEmpty()) {
        try {
                        fetchRadioPage(altSeed, "RDAMVM" + altSeed, null, seen, artistCounts, out, targetCount);
                    } catch (Throwable ignored) {}
                    secondarySeeds++;
    }
    }
    }
        return out;
    }


    /** Reads the next radio/queue continuation token out of a continuations array. */
    private String extractRadioContinuation(JSONArray conts) {
        if (conts == null || conts.length() == 0) return "";
        JSONObject c0 = conts.optJSONObject(0);
        if (c0 == null) return "";
        String tok = optStr(c0, "nextRadioContinuationData", "continuation");
        if (tok.isEmpty()) tok = optStr(c0, "nextContinuationData", "continuation");
        return tok == null ? "" : tok;
    }

    private String fetchRadioPage(String videoId, String playlistId, String continuation,
                                  Set<String> seen, Map<String, Integer> artistCounts,
                                  List<MusicModels.Track> out, int targetCount) throws IOException {
        JSONObject body = new JSONObject();
        try {
            if (continuation != null && !continuation.isEmpty()) {
                body.put("continuation", continuation);
        } else {
                body.put("videoId", videoId);
                body.put("playlistId", playlistId);
                body.put("isAudioOnly", true);
    }
        } catch (Exception ignored) {}

        JSONObject root = post("next", body);
        JSONObject panel = null;

        // Continuation response format
        JSONObject contPanel = optObj(root, "continuationContents", "playlistPanelContinuation");
        if (contPanel != null) {
            panel = contPanel;
        } else {
            JSONArray tabs = optArr(root, "contents", "singleColumnMusicWatchNextResultsRenderer",
                    "tabbedRenderer", "watchNextTabbedResultsRenderer", "tabs");
            if (tabs != null && tabs.length() > 0) {
                panel = optObj(tabs.optJSONObject(0), "tabRenderer", "content",
                        "musicQueueRenderer", "content", "playlistPanelRenderer");
    }
    }
        if (panel == null) return null;

        JSONArray contents = panel.optJSONArray("contents");
            if (contents != null) {
            for (int i = 0; i < contents.length() && out.size() < targetCount; i++) {
                JSONObject pvr = optObj(contents.optJSONObject(i), "playlistPanelVideoRenderer");
                if (pvr == null) continue;
                String vid = pvr.optString("videoId", "");
                if (vid.isEmpty() || seen.contains(vid)) continue;

                MusicModels.Track t = new MusicModels.Track();
                t.videoId = vid;
                t.title = extractText(pvr.optJSONObject("title"));
                populateArtistsFromByline(pvr.optJSONObject("longBylineText"), pvr.optJSONObject("shortBylineText"), t);
                t.durationText = extractText(pvr.optJSONObject("lengthText"));
                t.durationSec = MusicModels.parseDurationToSec(t.durationText);
                t.thumb = extractBestThumb(pvr.optJSONObject("thumbnail"));
                if (t.title.isEmpty()) continue;

                // Flow's MusicRadioPlanner artist diversity cap (max 2 songs per artist in radio pool)
                String aKey = t.artist == null ? "" : t.artist.toLowerCase(Locale.US).trim();
                int count = aKey.isEmpty() ? 0 : (artistCounts.containsKey(aKey) ? artistCounts.get(aKey) : 0);
                if (!aKey.isEmpty() && count >= 2) continue;

                seen.add(vid);
                if (!aKey.isEmpty()) artistCounts.put(aKey, count + 1);
                out.add(t);
    }
    }

        // Extract next continuation token
        JSONArray conts = panel.optJSONArray("continuations");
        if (conts != null && conts.length() > 0) {
        JSONObject c0 = conts.optJSONObject(0);
        String tok = optStr(c0, "nextRadioContinuationData", "continuation");
        if (tok.isEmpty()) tok = optStr(c0, "nextContinuationData", "continuation");
            if (!tok.isEmpty()) return tok;
    }
        return null;
    }

/**
     * Fetches YouTube Music's rich Related tab (Related Songs + Related Albums/Playlists/Artists)
     * with automatic deep radio fallback so Related never feels empty.
 */
    public MusicModels.HomeFeed fetchRelatedContent(String videoId) throws IOException {
        MusicModels.HomeFeed feed = new MusicModels.HomeFeed();
        if (videoId == null || videoId.isEmpty()) return feed;

        JSONObject body = new JSONObject();
        try {
                body.put("videoId", videoId);
            body.put("playlistId", "RDAMVM" + videoId);
                body.put("isAudioOnly", true);
        } catch (Exception ignored) {}

        JSONObject root = post("next", body);
        String relatedBrowseId = "";
            JSONArray tabs = optArr(root, "contents", "singleColumnMusicWatchNextResultsRenderer",
                    "tabbedRenderer", "watchNextTabbedResultsRenderer", "tabs");
        if (tabs != null) {
            for (int i = 0; i < tabs.length(); i++) {
                JSONObject tr = optObj(tabs.optJSONObject(i), "tabRenderer");
                if (tr == null) continue;
                String bid = optStr(tr, "endpoint", "browseEndpoint", "browseId");
                if (bid.startsWith("MPTRt_") || "Related".equalsIgnoreCase(tr.optString("title", ""))) {
                    relatedBrowseId = bid;
                        break;
    }
    }
    }

        if (!relatedBrowseId.isEmpty()) {
        try {
                JSONObject bBody = new JSONObject();
                bBody.put("browseId", relatedBrowseId);
                JSONObject bRoot = post("browse", bBody);
                feed = parseBrowseToHomeFeed(bRoot);
                    } catch (Throwable ignored) {}
    }

        // Always ensure a rich deep radio song shelf is present
        List<MusicModels.Track> deep = fetchDeepRadioUpNext(videoId, null, 55);
        if (!deep.isEmpty()) {
            MusicModels.HomeShelf songShelf = new MusicModels.HomeShelf();
            songShelf.title = "Similar Songs";
            songShelf.tracks.addAll(deep);
            feed.shelves.add(0, songShelf);
    }
        return feed;
    }

    // ==================== RELATED RADIO CATEGORIES (RELATED / FAMILIAR / DISCOVER / ETC.) ====================

    public static final class RadioChip {
        public final String title;
        public final String playlistId;
        public final String params;
        public RadioChip(String title, String playlistId, String params) {
            this.title = title;
            this.playlistId = playlistId != null ? playlistId : "";
            this.params = params != null ? params : "";
    }
    }

    private final Map<String, List<MusicModels.Track>> categoryTrackCache = new HashMap<>();

/**
     * Returns dynamic YouTube Music radio chips (Familiar, Discover, Popular, Deep cuts, etc.)
     * merged with guaranteed curated categories so Related always has rich working categories.
 */
    public List<RadioChip> fetchRelatedCategoryChips(String videoId) {
        List<RadioChip> chips = new ArrayList<>();
        Set<String> seenNames = new HashSet<>();
        chips.add(new RadioChip("Related", "RDAMVM" + videoId, ""));
        seenNames.add("related");
        seenNames.add("all");

        // Try extracting YouTube Music's live queue filter chips from /next
        if (videoId != null && !videoId.isEmpty()) {
        try {
        JSONObject body = new JSONObject();
                body.put("videoId", videoId);
            body.put("playlistId", "RDAMVM" + videoId);
                body.put("isAudioOnly", true);
        JSONObject root = post("next", body);
            JSONArray tabs = optArr(root, "contents", "singleColumnMusicWatchNextResultsRenderer",
                    "tabbedRenderer", "watchNextTabbedResultsRenderer", "tabs");
            if (tabs != null && tabs.length() > 0) {
                    JSONArray subChips = optArr(tabs.optJSONObject(0), "tabRenderer", "content",
                            "musicQueueRenderer", "subHeaderChipCloud", "chipCloudRenderer", "chips");
                    if (subChips != null) {
                        for (int i = 0; i < subChips.length(); i++) {
                            JSONObject cr = optObj(subChips.optJSONObject(i), "chipCloudChipRenderer");
                            if (cr == null) continue;
                            String label = extractText(cr.optJSONObject("text")).trim();
                            if (label.isEmpty() || seenNames.contains(label.toLowerCase(Locale.US))) continue;
                            JSONObject qe = optObj(cr, "navigationEndpoint", "queueUpdateCommand", "fetchContentsCommand", "watchEndpoint");
                            if (qe == null) qe = optObj(cr, "navigationEndpoint", "watchEndpoint");
                            String pid = qe != null ? qe.optString("playlistId", "RDAMVM" + videoId) : ("RDAMVM" + videoId);
                            String prm = qe != null ? qe.optString("params", "") : "";
                            chips.add(new RadioChip(label, pid, prm));
                            seenNames.add(label.toLowerCase(Locale.US));
    }
    }
    }
                    } catch (Throwable ignored) {}
    }

        // Guarantee all core flagship categories are always available
        String[] defaults = {"Familiar", "Discover", "Popular", "Deep Cuts", "Chill", "Energize"};
        for (String name : defaults) {
            if (!seenNames.contains(name.toLowerCase(Locale.US))) {
                chips.add(new RadioChip(name, "RDAMVM" + videoId, ""));
                seenNames.add(name.toLowerCase(Locale.US));
    }
    }
        return chips;
    }

/**
     * Fetches 45-60+ songs tailored to a specific Related category (Related, Familiar, Discover,
     * Popular, Deep Cuts, Chill, Energize, or dynamic YTM chip) with RAM caching.
 */
    public List<MusicModels.Track> fetchCategoryTracks(String videoId, String artist,
                                                       String categoryTitle, String chipPlaylistId,
                                                       String chipParams, Set<String> excludeIds,
                                                        int targetCount) throws IOException {
        String catKey = (categoryTitle == null ? "related" : categoryTitle.trim().toLowerCase(Locale.US));
        String cacheKey = videoId + "|" + catKey;
        if (excludeIds == null || excludeIds.isEmpty()) {
            synchronized (categoryTrackCache) {
                List<MusicModels.Track> cached = categoryTrackCache.get(cacheKey);
                if (cached != null && cached.size() >= 25) {
                    return new ArrayList<>(cached);
    }
    }
    }

        List<MusicModels.Track> out = new ArrayList<>();
                    Set<String> seen = new HashSet<>();
        if (excludeIds != null) seen.addAll(excludeIds);
        if (videoId != null && !videoId.isEmpty()) seen.add(videoId);
        Map<String, Integer> artistCounts = new HashMap<>();

        String cleanArtist = artist == null ? "" : artist.replaceAll("(?i)\\s*-\\s*Topic$", "").trim();
        if (cleanArtist.contains(",")) cleanArtist = cleanArtist.substring(0, cleanArtist.indexOf(',')).trim();

        // 1. If YTM provided real queue chip params, fetch that native radio first
        if (chipParams != null && !chipParams.isEmpty()) {
            String pid = (chipPlaylistId != null && !chipPlaylistId.isEmpty()) ? chipPlaylistId : ("RDAMVM" + videoId);
            String cont = fetchRadioPageWithParams(videoId, pid, chipParams, null, seen, artistCounts, out, targetCount);
                int pages = 0;
            while (cont != null && !cont.isEmpty() && out.size() < targetCount && pages < 3) {
                cont = fetchRadioPageWithParams(videoId, pid, null, cont, seen, artistCounts, out, targetCount);
                    pages++;
    }
    }

        // 2. Category-specific intelligent enrichment to guarantee 45-60+ distinct, vibe-accurate tracks
        if ("familiar".equals(catKey)) {
            // Pull user's liked songs & history first for genuine familiarity, then seed radio from top favorite artists
            KaiTubeDb db = KaiTubeDb.get(appCtx);
            List<MusicModels.Track> personal = new ArrayList<>();
            personal.addAll(db.getLikedSongs());
            personal.addAll(db.getMusicHistory(35));
            Collections.shuffle(personal);
            for (MusicModels.Track t : personal) {
                if (t == null || t.videoId == null || seen.contains(t.videoId)) continue;
                seen.add(t.videoId);
                out.add(t);
                if (out.size() >= Math.min(20, targetCount / 2)) break;
    }
            // Top up with familiar radio from current track + a liked/history seed
            List<MusicModels.Track> rad = fetchDeepRadioUpNext(videoId, seen, targetCount - out.size());
            for (MusicModels.Track t : rad) {
                if (t != null && t.videoId != null && !seen.contains(t.videoId)) {
                seen.add(t.videoId);
                out.add(t);
    }
    }
            if (out.size() < targetCount && !personal.isEmpty()) {
                List<MusicModels.Track> extra = fetchDeepRadioUpNext(personal.get(0).videoId, seen, targetCount - out.size());
                for (MusicModels.Track t : extra) {
                if (t != null && t.videoId != null && !seen.contains(t.videoId)) {
                seen.add(t.videoId);
                out.add(t);
    }
    }
    }
        } else if ("discover".equals(catKey)) {
            // Exclude recently played tracks so Discover is genuinely fresh
            for (MusicModels.Track h : KaiTubeDb.get(appCtx).getMusicHistory(60)) {
                if (h != null && h.videoId != null) seen.add(h.videoId);
    }
            List<MusicModels.Track> rad = fetchDeepRadioUpNext(videoId, seen, targetCount);
            Collections.shuffle(rad);
            out.addAll(rad);
            if (out.size() < targetCount && !cleanArtist.isEmpty()) {
        try {
                    MusicModels.SearchResults sr = search("new indie songs similar to " + cleanArtist, FILTER_SONG);
                    for (MusicModels.Track t : sr.tracks) {
                if (t != null && t.videoId != null && !seen.contains(t.videoId)) {
                seen.add(t.videoId);
                out.add(t);
                            if (out.size() >= targetCount) break;
    }
    }
                    } catch (Throwable ignored) {}
    }
        } else if ("popular".equals(catKey) || "deep cuts".equals(catKey)
                || "chill".equals(catKey) || "energize".equals(catKey)) {
            String suffix = "popular".equals(catKey) ? " top hits popular songs"
                    : ("deep cuts".equals(catKey) ? " unplugged acoustic live hidden gems"
                    : ("chill".equals(catKey) ? " chill lofi relaxing songs"
                    : " party upbeat workout energetic songs"));
            String query = (cleanArtist.isEmpty() ? "trending" : cleanArtist) + suffix;
        try {
                MusicModels.SearchResults sr = search(query, FILTER_SONG);
                    for (MusicModels.Track t : sr.tracks) {
                if (t != null && t.videoId != null && !seen.contains(t.videoId)) {
                seen.add(t.videoId);
                out.add(t);
                            if (out.size() >= targetCount) break;
    }
    }
                    } catch (Throwable ignored) {}
            // Deepen to 50+ via radio seeded from the top category match (not just original track)
            String radioSeed = !out.isEmpty() ? out.get(0).videoId : videoId;
            if (out.size() < targetCount) {
                List<MusicModels.Track> more = fetchDeepRadioUpNext(radioSeed, seen, targetCount - out.size());
                for (MusicModels.Track t : more) {
                if (t != null && t.videoId != null && !seen.contains(t.videoId)) {
                seen.add(t.videoId);
                out.add(t);
    }
    }
    }
        } else {
            // "Related" or any dynamic YTM chip that needs topping up to 50+
            if (out.size() < targetCount) {
                List<MusicModels.Track> more = fetchDeepRadioUpNext(videoId, seen, targetCount - out.size());
                for (MusicModels.Track t : more) {
                if (t != null && t.videoId != null && !seen.contains(t.videoId)) {
                seen.add(t.videoId);
                out.add(t);
    }
    }
    }
    }

        if ((excludeIds == null || excludeIds.isEmpty()) && !out.isEmpty()) {
            synchronized (categoryTrackCache) {
                if (categoryTrackCache.size() > 40) categoryTrackCache.clear();
                categoryTrackCache.put(cacheKey, new ArrayList<>(out));
    }
    }
        return out;
    }

    private String fetchRadioPageWithParams(String videoId, String playlistId, String params, String continuation,
                                  Set<String> seen, Map<String, Integer> artistCounts,
                                  List<MusicModels.Track> out, int targetCount) throws IOException {
        JSONObject body = new JSONObject();
        try {
            if (continuation != null && !continuation.isEmpty()) {
                body.put("continuation", continuation);
        } else {
                body.put("videoId", videoId);
                body.put("playlistId", playlistId);
                if (params != null && !params.isEmpty()) body.put("params", params);
                body.put("isAudioOnly", true);
    }
        } catch (Exception ignored) {}

        JSONObject root = post("next", body);
        JSONArray contents = null;
        String nextCont = "";

            if (continuation != null && !continuation.isEmpty()) {
            JSONObject ppc = optObj(root, "continuationContents", "playlistPanelContinuation");
            if (ppc != null) {
                contents = ppc.optJSONArray("contents");
                nextCont = extractRadioContinuation(ppc.optJSONArray("continuations"));
    }
        } else {
            JSONArray tabs = optArr(root, "contents", "singleColumnMusicWatchNextResultsRenderer",
                    "tabbedRenderer", "watchNextTabbedResultsRenderer", "tabs");
            if (tabs != null && tabs.length() > 0) {
                JSONObject ppr = optObj(tabs.optJSONObject(0), "tabRenderer", "content",
                        "musicQueueRenderer", "content", "playlistPanelRenderer");
                if (ppr != null) {
                    contents = ppr.optJSONArray("contents");
                    nextCont = extractRadioContinuation(ppr.optJSONArray("continuations"));
    }
    }
    }

            if (contents != null) {
                for (int i = 0; i < contents.length(); i++) {
                JSONObject pvr = optObj(contents.optJSONObject(i), "playlistPanelVideoRenderer");
                if (pvr == null) continue;
                String vid = pvr.optString("videoId", "");
                if (vid.isEmpty() || seen.contains(vid)) continue;
                MusicModels.Track t = new MusicModels.Track();
                t.videoId = vid;
                t.title = extractText(pvr.optJSONObject("title"));
                populateArtistsFromByline(pvr.optJSONObject("longBylineText"), pvr.optJSONObject("shortBylineText"), t);
                t.durationText = extractText(pvr.optJSONObject("lengthText"));
                t.durationSec = MusicModels.parseDurationToSec(t.durationText);
                t.thumb = extractBestThumb(pvr.optJSONObject("thumbnail"));
                if (t.title.isEmpty()) continue;

                String aKey = t.artist.toLowerCase(Locale.US).trim();
                int cnt = artistCounts.containsKey(aKey) ? artistCounts.get(aKey) : 0;
                if (!aKey.isEmpty() && cnt >= 2 && out.size() > 8) continue;

                seen.add(vid);
                if (!aKey.isEmpty()) artistCounts.put(aKey, cnt + 1);
                out.add(t);
                            if (out.size() >= targetCount) break;
    }
    }
        return nextCont;
    }

    private List<MusicModels.Track> _legacyFetchRadioUpNextUnused(String videoId) throws IOException {
        JSONObject body = new JSONObject();
        try {
                body.put("videoId", videoId);
            body.put("playlistId", "RDAMVM" + videoId);
                body.put("isAudioOnly", true);
        } catch (Exception ignored) {}

        JSONObject root = post("next", body);
        List<MusicModels.Track> out = new ArrayList<>();
                    Set<String> seen = new HashSet<>();
        seen.add(videoId);

            JSONArray tabs = optArr(root, "contents", "singleColumnMusicWatchNextResultsRenderer",
                    "tabbedRenderer", "watchNextTabbedResultsRenderer", "tabs");
            if (tabs != null && tabs.length() > 0) {
            JSONArray contents = optArr(tabs.optJSONObject(0), "tabRenderer", "content",
                    "musicQueueRenderer", "content", "playlistPanelRenderer", "contents");
            if (contents != null) {
                for (int i = 0; i < contents.length(); i++) {
                JSONObject pvr = optObj(contents.optJSONObject(i), "playlistPanelVideoRenderer");
                if (pvr == null) continue;
                String vid = pvr.optString("videoId", "");
                if (vid.isEmpty() || seen.contains(vid)) continue;
                seen.add(vid);
                MusicModels.Track t = new MusicModels.Track();
                t.videoId = vid;
                t.title = extractText(pvr.optJSONObject("title"));
                populateArtistsFromByline(pvr.optJSONObject("longBylineText"), pvr.optJSONObject("shortBylineText"), t);
                t.durationText = extractText(pvr.optJSONObject("lengthText"));
                t.durationSec = MusicModels.parseDurationToSec(t.durationText);
                t.thumb = extractBestThumb(pvr.optJSONObject("thumbnail"));
                    if (!t.title.isEmpty()) out.add(t);
    }
    }
    }
        return out;
    }

    // ==================== PARSERS ====================

    private MusicModels.HomeFeed parseBrowseToHomeFeed(JSONObject root) {
        MusicModels.HomeFeed feed = new MusicModels.HomeFeed();
        JSONObject slr = findSectionListRenderer(root);
        if (slr == null) return feed;

        // Parse mood chips from header
        JSONArray chips = optArr(slr, "header", "chipCloudRenderer", "chips");
        if (chips != null) {
            for (int i = 0; i < chips.length(); i++) {
                JSONObject cc = optObj(chips.optJSONObject(i), "chipCloudChipRenderer");
                if (cc == null) continue;
                String title = extractText(cc.optJSONObject("text"));
                JSONObject ep = optObj(cc, "navigationEndpoint", "browseEndpoint");
                            if (title.isEmpty() || ep == null) continue;
                MusicModels.HomeChip chip = new MusicModels.HomeChip();
                chip.title = title;
                chip.browseId = ep.optString("browseId", "FEmusic_home");
                chip.params = ep.optString("params", "");
                JSONObject desel = optObj(cc, "onDeselectedCommand", "browseEndpoint");
                if (desel != null) {
                    chip.deselectBrowseId = desel.optString("browseId", "FEmusic_home");
                    chip.deselectParams = desel.optString("params", "");
    }
                feed.chips.add(chip);
    }
    }

        // Parse shelves
            JSONArray contents = slr.optJSONArray("contents");
            if (contents != null) {
                for (int i = 0; i < contents.length(); i++) {
            JSONObject c = contents.optJSONObject(i);
            if (c == null) continue;

            JSONObject carousel = c.optJSONObject("musicCarouselShelfRenderer");
            if (carousel != null) {
                MusicModels.HomeShelf shelf = parseCarouselShelf(carousel);
                    if (shelf != null && (!shelf.tracks.isEmpty() || !shelf.items.isEmpty())) {
                        feed.shelves.add(shelf);
    }
                    continue;
    }

            JSONObject ms = c.optJSONObject("musicShelfRenderer");
            if (ms != null) {
                    MusicModels.HomeShelf shelf = new MusicModels.HomeShelf();
                    shelf.title = extractText(ms.optJSONObject("title"));
                    if (shelf.title.isEmpty()) shelf.title = "Songs";
                    shelf.isQuickPicks = true;
                JSONArray items = ms.optJSONArray("contents");
                if (items != null) {
            for (int j = 0; j < items.length(); j++) {
                        JSONObject rli = optObj(items.optJSONObject(j), "musicResponsiveListItemRenderer");
                if (rli != null) {
                    MusicModels.CollectionItem ci = parseResponsiveListItem(rli);
                                if (ci != null && ci.asTrack != null) shelf.tracks.add(ci.asTrack);
    }
    }
    }
                    if (!shelf.tracks.isEmpty()) feed.shelves.add(shelf);
                    continue;
    }

            JSONObject grid = c.optJSONObject("gridRenderer");
            if (grid != null) {
                MusicModels.HomeShelf gShelf = parseGridShelf(grid);
                if (gShelf != null && (!gShelf.items.isEmpty() || !gShelf.tracks.isEmpty())) {
                        feed.shelves.add(gShelf);
    }
    }
    }
    }
        return feed;
    }

    private MusicModels.HomeShelf parseCarouselShelf(JSONObject carousel) {
                    MusicModels.HomeShelf shelf = new MusicModels.HomeShelf();
        JSONObject hdr = optObj(carousel, "header", "musicCarouselShelfBasicHeaderRenderer");
        if (hdr != null) {
            shelf.title = extractText(hdr.optJSONObject("title"));
            shelf.strapline = extractText(hdr.optJSONObject("strapline"));
            JSONObject moreBe = optObj(hdr, "moreContentButton", "buttonRenderer", "navigationEndpoint", "browseEndpoint");
            if (moreBe == null) {
                JSONArray tRuns = optObj(hdr, "title") != null ? hdr.optJSONObject("title").optJSONArray("runs") : null;
                if (tRuns != null && tRuns.length() > 0) {
                    moreBe = optObj(tRuns.optJSONObject(0), "navigationEndpoint", "browseEndpoint");
    }
    }
            if (moreBe != null) {
                shelf.moreBrowseId = moreBe.optString("browseId", "");
                shelf.moreParams = moreBe.optString("params", "");
    }
    }
        if (shelf.title.isEmpty()) shelf.title = "Recommended";

        JSONArray contents = carousel.optJSONArray("contents");
        if (contents == null) return null;

        int trackCount = 0;
                for (int i = 0; i < contents.length(); i++) {
            JSONObject c = contents.optJSONObject(i);
            if (c == null) continue;

            // Quick Picks / Songs rows use musicResponsiveListItemRenderer
            JSONObject rli = c.optJSONObject("musicResponsiveListItemRenderer");
                if (rli != null) {
                    MusicModels.CollectionItem ci = parseResponsiveListItem(rli);
                if (ci != null && ci.asTrack != null) {
                    shelf.tracks.add(ci.asTrack);
                    trackCount++;
    }
                    continue;
    }

            // Albums / Playlists / Artists / Two-row cards
            JSONObject twoRow = c.optJSONObject("musicTwoRowItemRenderer");
            if (twoRow != null) {
                MusicModels.CollectionItem ci = parseTwoRowItem(twoRow);
                if (ci != null) {
                    shelf.items.add(ci);
    }
    }
    }
        if (trackCount >= 2 && shelf.items.isEmpty()) {
                    shelf.isQuickPicks = true;
    }
        return shelf;
    }

    private MusicModels.CollectionItem parseTwoRowItem(JSONObject r) {
        String title = extractText(r.optJSONObject("title"));
        if (title.isEmpty()) return null;

        MusicModels.CollectionItem ci = new MusicModels.CollectionItem();
        ci.title = title;
        ci.subtitle = extractText(r.optJSONObject("subtitle"));
        ci.thumb = extractBestThumb(optObj(r, "thumbnailRenderer", "musicThumbnailRenderer", "thumbnail"));

        JSONObject nav = r.optJSONObject("navigationEndpoint");
        if (nav != null) {
            JSONObject watch = nav.optJSONObject("watchEndpoint");
            if (watch != null && !watch.optString("videoId", "").isEmpty()) {
                ci.type = MusicModels.TYPE_SONG;
                ci.id = watch.optString("videoId", "");
                MusicModels.Track t = new MusicModels.Track();
                t.videoId = ci.id;
                t.title = ci.title;
                t.artist = cleanArtistFromSubtitle(ci.subtitle);
                t.thumb = ci.thumb;
                ci.asTrack = t;
                return ci;
    }
            JSONObject browse = nav.optJSONObject("browseEndpoint");
            if (browse != null) {
                ci.id = browse.optString("browseId", "");
                String pageType = optStr(browse, "browseEndpointContextSupportedConfigs",
                        "browseEndpointContextMusicConfig", "pageType");
                if ("MUSIC_PAGE_TYPE_ARTIST".equals(pageType) || ci.id.startsWith("UC")) {
                    ci.type = MusicModels.TYPE_ARTIST;
                } else if ("MUSIC_PAGE_TYPE_ALBUM".equals(pageType) || ci.id.startsWith("MPREb")) {
                    ci.type = MusicModels.TYPE_ALBUM;
        } else {
                    ci.type = MusicModels.TYPE_PLAYLIST;
    }
                return ci.id.isEmpty() ? null : ci;
    }
    }
        return null;
    }

    private MusicModels.CollectionItem parseResponsiveListItem(JSONObject r) {
        JSONArray flexCols = r.optJSONArray("flexColumns");
        if (flexCols == null || flexCols.length() == 0) return null;

        JSONObject col0Text = optObj(flexCols.optJSONObject(0), "musicResponsiveListItemFlexColumnRenderer", "text");
        String title = extractText(col0Text);
        if (title.isEmpty()) return null;

        JSONObject col1Text = flexCols.length() > 1
                ? optObj(flexCols.optJSONObject(1), "musicResponsiveListItemFlexColumnRenderer", "text")
                : null;
        String subtitle = extractText(col1Text);
        String thumb = extractBestThumb(optObj(r, "thumbnail", "musicThumbnailRenderer", "thumbnail"));

        // Try extracting videoId (Song or Video)
        String videoId = optStr(r, "playlistItemData", "videoId");
        if (videoId.isEmpty()) {
            videoId = optStr(r, "overlay", "musicItemThumbnailOverlayRenderer",
                    "content", "musicPlayButtonRenderer", "playNavigationEndpoint", "watchEndpoint", "videoId");
    }
        if (videoId.isEmpty() && col0Text != null) {
            JSONArray runs = col0Text.optJSONArray("runs");
            if (runs != null && runs.length() > 0) {
                videoId = optStr(runs.optJSONObject(0), "navigationEndpoint", "watchEndpoint", "videoId");
    }
    }

        if (!videoId.isEmpty()) {
                MusicModels.Track t = new MusicModels.Track();
            t.videoId = videoId;
            t.title = title;
            t.thumb = thumb;

            // Parse artist, artistId, album, duration from col1 runs
            if (col1Text != null) {
                JSONArray runs = col1Text.optJSONArray("runs");
                if (runs != null) {
                    StringBuilder artistBuf = new StringBuilder();
                    String fallbackPlainArtist = "";
                    // Pass 1: Collect ONLY verified artist runs (MUSIC_PAGE_TYPE_ARTIST / UC...) + metadata
                    for (int i = 0; i < runs.length(); i++) {
                        JSONObject run = runs.optJSONObject(i);
                        if (run == null) continue;
                        String rawT = run.optString("text", "");
                        String txt = rawT.trim();
                        if (txt.isEmpty() || "•".equals(txt) || "&".equals(txt) || ",".equals(txt) || "and".equalsIgnoreCase(txt)) {
                    continue;
    }
                        if ("Video".equalsIgnoreCase(txt)) {
                            t.isVideo = true;
                    continue;
    }
                        if (txt.matches("\\d{1,2}:\\d{2}(:\\d{2})?")) {
                            t.durationText = txt;
                            t.durationSec = MusicModels.parseDurationToSec(txt);
                    continue;
    }
                        String bId = optStr(run, "navigationEndpoint", "browseEndpoint", "browseId");
                        String pageType = optStr(run, "navigationEndpoint", "browseEndpoint",
                                "browseEndpointContextSupportedConfigs", "browseEndpointContextMusicConfig", "pageType");
                        if ("MUSIC_PAGE_TYPE_ALBUM".equals(pageType) || bId.startsWith("MPREb")) {
                            t.album = txt;
                            t.albumId = bId;
                    continue;
    }
                        if (isNonArtistMetaRun(txt)) continue;
                        if ("MUSIC_PAGE_TYPE_ARTIST".equals(pageType) || bId.startsWith("UC")) {
                            String cleanA = MusicModels.cleanArtistName(txt);
                            if (!cleanA.isEmpty() && !t.artistNames.contains(cleanA)) {
                            if (artistBuf.length() > 0) artistBuf.append(", ");
                                artistBuf.append(cleanA);
                                t.artistNames.add(cleanA);
                                t.artistIds.add(bId != null ? bId : "");
                                if (t.artistId.isEmpty() && bId != null && !bId.isEmpty()) t.artistId = bId;
    }
                        } else if (fallbackPlainArtist.isEmpty() && bId.isEmpty()) {
                            String cleanA = MusicModels.cleanArtistName(txt);
                            if (!cleanA.isEmpty() && !isNonArtistMetaRun(cleanA)) {
                                fallbackPlainArtist = cleanA;
    }
    }
    }
                    // Pass 2: Use plain-text fallback ONLY when zero verified artist runs existed
                    if (artistBuf.length() == 0 && !fallbackPlainArtist.isEmpty()) {
                        artistBuf.append(fallbackPlainArtist);
                        t.artistNames.add(fallbackPlainArtist);
                                t.artistIds.add("");
    }
                    t.artist = MusicModels.cleanArtistName(artistBuf.toString());
    }
    }
            if (t.artist.isEmpty()) t.artist = cleanArtistFromSubtitle(subtitle);

            // Fixed column duration fallback (Album/Playlist tracks often put duration in fixedColumns)
            if (t.durationSec == 0) {
                JSONArray fixed = r.optJSONArray("fixedColumns");
                if (fixed != null && fixed.length() > 0) {
                    String dur = extractText(optObj(fixed.optJSONObject(0),
                            "musicResponsiveListItemFixedColumnRenderer", "text"));
                    if (dur.matches("\\d{1,2}:\\d{2}(:\\d{2})?")) {
                        t.durationText = dur;
                        t.durationSec = MusicModels.parseDurationToSec(dur);
    }
    }
    }

        MusicModels.CollectionItem ci = new MusicModels.CollectionItem();
            ci.id = videoId;
        ci.title = title;
            ci.subtitle = t.artist;
            ci.thumb = thumb;
            ci.type = t.isVideo ? MusicModels.TYPE_VIDEO : MusicModels.TYPE_SONG;
                ci.asTrack = t;
                return ci;
    }

        // Otherwise it's a browseable collection (Album / Artist / Playlist)
        JSONObject browse = optObj(r, "navigationEndpoint", "browseEndpoint");
            if (browse != null) {
            String bid = browse.optString("browseId", "");
            if (bid.isEmpty()) return null;
        MusicModels.CollectionItem ci = new MusicModels.CollectionItem();
            ci.id = bid;
        ci.title = title;
            ci.subtitle = subtitle;
            ci.thumb = thumb;
                String pageType = optStr(browse, "browseEndpointContextSupportedConfigs",
                        "browseEndpointContextMusicConfig", "pageType");
            if ("MUSIC_PAGE_TYPE_ARTIST".equals(pageType) || bid.startsWith("UC")) {
                    ci.type = MusicModels.TYPE_ARTIST;
            } else if ("MUSIC_PAGE_TYPE_ALBUM".equals(pageType) || bid.startsWith("MPREb")) {
                    ci.type = MusicModels.TYPE_ALBUM;
        } else {
                    ci.type = MusicModels.TYPE_PLAYLIST;
    }
                return ci;
    }
        return null;
    }

    private MusicModels.CollectionItem parseTopResultCard(JSONObject card) {
        String title = extractText(card.optJSONObject("title"));
        if (title.isEmpty()) return null;
        String subtitle = extractText(card.optJSONObject("subtitle"));
        String thumb = extractBestThumb(optObj(card, "thumbnail", "musicThumbnailRenderer", "thumbnail"));

        JSONObject onTap = card.optJSONObject("onTap");
        if (onTap == null) onTap = optObj(card, "title", "runs", "0", "navigationEndpoint");

        String videoId = optStr(onTap, "watchEndpoint", "videoId");
        if (!videoId.isEmpty()) {
                MusicModels.Track t = new MusicModels.Track();
            t.videoId = videoId;
            t.title = title;
            t.artist = cleanArtistFromSubtitle(subtitle);
            t.thumb = thumb;

        MusicModels.CollectionItem ci = new MusicModels.CollectionItem();
            ci.id = videoId;
        ci.title = title;
            ci.subtitle = subtitle;
            ci.thumb = thumb;
                ci.type = MusicModels.TYPE_SONG;
                ci.asTrack = t;
                return ci;
    }

        JSONObject browse = optObj(onTap, "browseEndpoint");
        if (browse != null && !browse.optString("browseId", "").isEmpty()) {
        MusicModels.CollectionItem ci = new MusicModels.CollectionItem();
                ci.id = browse.optString("browseId", "");
        ci.title = title;
            ci.subtitle = subtitle;
            ci.thumb = thumb;
                String pageType = optStr(browse, "browseEndpointContextSupportedConfigs",
                        "browseEndpointContextMusicConfig", "pageType");
                if ("MUSIC_PAGE_TYPE_ARTIST".equals(pageType) || ci.id.startsWith("UC")) {
                    ci.type = MusicModels.TYPE_ARTIST;
                } else if ("MUSIC_PAGE_TYPE_ALBUM".equals(pageType) || ci.id.startsWith("MPREb")) {
                    ci.type = MusicModels.TYPE_ALBUM;
        } else {
                    ci.type = MusicModels.TYPE_PLAYLIST;
    }
                return ci;
    }
        return null;
    }

    // ==================== JSON TRAVERSAL HELPERS ====================

    private String extractContinuationToken(JSONArray continuations) {
        if (continuations == null) return null;
        for (int i = 0; i < continuations.length(); i++) {
            JSONObject c = continuations.optJSONObject(i);
            if (c == null) continue;
            JSONObject ncd = c.optJSONObject("nextContinuationData");
            if (ncd != null) {
                String tok = ncd.optString("continuation", "");
            if (!tok.isEmpty()) return tok;
    }
    }
        return null;
    }

    private JSONObject findSectionListRenderer(JSONObject root) {
        JSONArray tabs = optArr(root, "contents", "singleColumnBrowseResultsRenderer", "tabs");
            if (tabs != null && tabs.length() > 0) {
            return optObj(tabs.optJSONObject(0), "tabRenderer", "content", "sectionListRenderer");
    }
        return null;
    }

    private JSONObject findSearchSectionList(JSONObject root) {
        JSONArray tabs = optArr(root, "contents", "tabbedSearchResultsRenderer", "tabs");
        if (tabs != null) {
            for (int i = 0; i < tabs.length(); i++) {
                JSONObject tr = optObj(tabs.optJSONObject(i), "tabRenderer");
                if (tr != null && tr.optBoolean("selected", i == 0)) {
                    JSONObject slr = optObj(tr, "content", "sectionListRenderer");
                    if (slr != null) return slr;
    }
    }
    }
        return null;
    }

    private static JSONObject optObj(JSONObject cur, String... keys) {
        JSONObject o = cur;
        for (String k : keys) {
            if (o == null) return null;
            if ("0".equals(k)) return null;
            o = o.optJSONObject(k);
    }
        return o;
    }

    private static JSONArray optArr(JSONObject cur, String... keys) {
        if (cur == null || keys.length == 0) return null;
        JSONObject o = cur;
        for (int i = 0; i < keys.length - 1; i++) {
            if (o == null) return null;
            o = o.optJSONObject(keys[i]);
    }
        return o == null ? null : o.optJSONArray(keys[keys.length - 1]);
    }

    private static String optStr(JSONObject cur, String... keys) {
        if (cur == null || keys.length == 0) return "";
        JSONObject o = cur;
        for (int i = 0; i < keys.length - 1; i++) {
            if (o == null) return "";
            o = o.optJSONObject(keys[i]);
    }
        return o == null ? "" : o.optString(keys[keys.length - 1], "");
    }

    private static String extractText(JSONObject obj) {
        if (obj == null) return "";
        String simple = obj.optString("simpleText", "");
        if (!simple.isEmpty()) return simple;
        JSONArray runs = obj.optJSONArray("runs");
        if (runs == null) return "";
        StringBuilder sb = new StringBuilder();
                    for (int i = 0; i < runs.length(); i++) {
            JSONObject r = runs.optJSONObject(i);
            if (r != null) sb.append(r.optString("text", ""));
    }
        return sb.toString().trim();
    }

    private static boolean isNonArtistMetaRun(String txt) {
        if (txt == null) return true;
        String s = txt.trim();
        if (s.isEmpty()) return true;
        String low = s.toLowerCase(Locale.US);
        if ("song".equals(low) || "video".equals(low) || "album".equals(low)
                || "single".equals(low) || "ep".equals(low) || "playlist".equals(low)
                || "podcast".equals(low) || "episode".equals(low) || "live".equals(low)
                || "mix".equals(low) || "radio".equals(low) || "artist".equals(low)
                || "profile".equals(low) || "channel".equals(low)) {
            return true;
    }
        if (low.contains("views") || low.contains("plays") || low.contains("subscribers")
                || low.contains("listeners") || low.endsWith(" songs") || low.endsWith(" tracks")) {
            return true;
    }
        if (s.matches("^\\d{4}$") || s.matches("^\\d{1,2}:\\d{2}(:\\d{2})?$")) {
            return true;
    }
        return false;
    }

    private static void populateArtistsFromByline(JSONObject longByline, JSONObject shortByline, MusicModels.Track t) {
        if (t == null) return;
        JSONObject src = longByline != null ? longByline : shortByline;
        StringBuilder buf = new StringBuilder();
        String fallbackPlain = "";
        if (src != null) {
            JSONArray runs = src.optJSONArray("runs");
                if (runs != null) {
                // Pass 1: Collect ONLY verified artist runs (MUSIC_PAGE_TYPE_ARTIST / UC...)
                    for (int i = 0; i < runs.length(); i++) {
                        JSONObject run = runs.optJSONObject(i);
                        if (run == null) continue;
                    String rawTxt = run.optString("text", "");
                    String txt = rawTxt.trim();
                    if (txt.isEmpty() || "•".equals(txt) || ",".equals(txt) || "&".equals(txt) || "and".equalsIgnoreCase(txt)) {
                    continue;
    }
                    if (rawTxt.contains("•")) {
                        if (buf.length() > 0) break;
                    continue;
    }
                        String bId = optStr(run, "navigationEndpoint", "browseEndpoint", "browseId");
                        String pageType = optStr(run, "navigationEndpoint", "browseEndpoint",
                                "browseEndpointContextSupportedConfigs", "browseEndpointContextMusicConfig", "pageType");
                        if ("MUSIC_PAGE_TYPE_ALBUM".equals(pageType) || bId.startsWith("MPREb")) {
                        if (t.album.isEmpty()) {
                            t.album = txt;
                            t.albumId = bId;
    }
                    continue;
    }
                        if (isNonArtistMetaRun(txt)) continue;
                    boolean isArtistRun = "MUSIC_PAGE_TYPE_ARTIST".equals(pageType) || bId.startsWith("UC");
                    if (isArtistRun) {
                        String clean = MusicModels.cleanArtistName(txt);
                        if (!clean.isEmpty() && !t.artistNames.contains(clean)) {
                            if (buf.length() > 0) buf.append(", ");
                            buf.append(clean);
                            t.artistNames.add(clean);
                                t.artistIds.add(bId != null ? bId : "");
                                if (t.artistId.isEmpty() && bId != null && !bId.isEmpty()) t.artistId = bId;
    }
                    } else if (fallbackPlain.isEmpty() && bId.isEmpty()) {
                        String clean = MusicModels.cleanArtistName(txt);
                        if (!clean.isEmpty() && !isNonArtistMetaRun(clean)) {
                            fallbackPlain = clean;
    }
    }
    }
    }
    }
        // Pass 2: Plain-text fallback ONLY if zero verified artists were found
        if (buf.length() == 0 && !fallbackPlain.isEmpty()) {
            buf.append(fallbackPlain);
            t.artistNames.add(fallbackPlain);
                                t.artistIds.add("");
    }
        if (buf.length() == 0 && shortByline != null) {
            String fallback = MusicModels.cleanArtistName(extractText(shortByline));
            if (!fallback.isEmpty() && !isNonArtistMetaRun(fallback)) {
                buf.append(fallback);
                t.artistNames.add(fallback);
                                t.artistIds.add("");
    }
    }
        t.artist = MusicModels.cleanArtistName(buf.toString());
    }

    private static String extractFirstRunText(JSONObject obj) {
        if (obj == null) return "";
        JSONArray runs = obj.optJSONArray("runs");
            if (runs != null && runs.length() > 0) {
            JSONObject r = runs.optJSONObject(0);
            if (r != null) return r.optString("text", "").trim();
    }
        return extractText(obj);
    }

    private static String extractBestThumb(JSONObject thumbObj) {
        if (thumbObj == null) return "";
        JSONArray arr = thumbObj.optJSONArray("thumbnails");
        if (arr == null || arr.length() == 0) return "";
        JSONObject best = arr.optJSONObject(arr.length() - 1);
        return best == null ? "" : best.optString("url", "");
    }

    private static String cleanArtistFromSubtitle(String sub) {
        if (sub == null || sub.isEmpty()) return "";
        String[] parts = sub.split("•");
        for (String p : parts) {
            String t = p.trim();
            if (t.isEmpty()) continue;
            if ("Song".equalsIgnoreCase(t) || "Video".equalsIgnoreCase(t)
                    || "Single".equalsIgnoreCase(t) || "Album".equalsIgnoreCase(t)
                    || "EP".equalsIgnoreCase(t)) {
                    continue;
    }
            if (t.matches("\\d{1,2}:\\d{2}(:\\d{2})?") || t.matches("\\d{4}")) continue;
            return t;
    }
        return sub;
    }
    }
