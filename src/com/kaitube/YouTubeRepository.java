package com.kaitube;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

import org.schabi.newpipe.extractor.Image;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.ListExtractor;
import org.schabi.newpipe.extractor.NewPipe;
import org.schabi.newpipe.extractor.Page;
import org.schabi.newpipe.extractor.ServiceList;
import org.schabi.newpipe.extractor.channel.ChannelInfo;
import org.schabi.newpipe.extractor.channel.ChannelInfoItem;
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo;
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabs;
import org.schabi.newpipe.extractor.comments.CommentsInfo;
import org.schabi.newpipe.extractor.comments.CommentsInfoItem;
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandler;
import org.schabi.newpipe.extractor.linkhandler.SearchQueryHandler;
import org.schabi.newpipe.extractor.localization.ContentCountry;
import org.schabi.newpipe.extractor.localization.Localization;
import org.schabi.newpipe.extractor.playlist.PlaylistInfo;
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem;
import org.schabi.newpipe.extractor.search.SearchExtractor;
import org.schabi.newpipe.extractor.search.SearchInfo;
import org.schabi.newpipe.extractor.stream.AudioStream;
import org.schabi.newpipe.extractor.stream.AudioTrackType;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.extractor.stream.StreamSegment;
import org.schabi.newpipe.extractor.stream.StreamType;
import org.schabi.newpipe.extractor.stream.SubtitlesStream;
import org.schabi.newpipe.extractor.services.youtube.PoTokenProvider;
import org.schabi.newpipe.extractor.services.youtube.PoTokenResult;
import org.schabi.newpipe.extractor.services.youtube.extractors.YoutubeStreamExtractor;
import org.schabi.newpipe.extractor.stream.VideoStream;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Pure Java asynchronous YouTube repository backed by NewPipeExtractor v0.26.4:
 *  - Personalized Home feed powered by RecommendationEngine
 *  - 4K (2160p) & 2K (1440p) WebM/VP9/AV1 + MP4 stream extraction
 *  - Real channel logos (uploaderAvatars) + in-memory speed cache
 *  - Channel Videos + Playlists tabs + Remote Playlist loader
 *  - Paginated Comments (Load more) + Endless Related pagination
 */
public final class YouTubeRepository {

    public interface Callback<T> {
        void onSuccess(T result);

        void onError(String message);
    }

    private static final ExecutorService POOL = Executors.newFixedThreadPool(6);
    private static final ExecutorService PREFETCH_POOL = Executors.newFixedThreadPool(2);
    private static final ExecutorService EXEC = POOL;
    private static volatile long prefetchPausedUntilMs = 0L;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile boolean initialized = false;
    private static OkHttpDownloader downloader;

    // Aggressive in-memory caches to minimize YouTube requests & prevent IP rate-limits
    private static final long STREAM_CACHE_TTL_MS = 20 * 60 * 1000L;
    private static final long CHANNEL_CACHE_TTL_MS = 30 * 60 * 1000L;
    private static final Map<String, CacheEntry<KaiTubeModels.StreamDetails>> STREAM_CACHE = new ConcurrentHashMap<>();
    private static final Map<String, CacheEntry<KaiTubeModels.ChannelData>> CHANNEL_CACHE = new ConcurrentHashMap<>();
    private static final Map<String, CacheEntry<List<KaiTubeModels.VideoItem>>> SUBS_FEED_CACHE = new ConcurrentHashMap<>();
    private static final Map<String, String> AVATAR_CACHE = new ConcurrentHashMap<>();
    private static final Map<String, List<Callback<KaiTubeModels.StreamDetails>>> IN_FLIGHT_STREAMS = new HashMap<>();

    private static final class CacheEntry<T> {
        final T data;
        final long ttlMs;
        final long timeMs = System.currentTimeMillis();

        CacheEntry(T d, long ttlMs) {
            this.data = d;
            this.ttlMs = ttlMs;
    }

        boolean valid() {
            return System.currentTimeMillis() - timeMs < ttlMs;
    }
    }

    private static final String[] DIVERSE_ALL_TOPICS = {
            "trending india entertainment music 2026",
            "science space documentary hindi english",
            "cricket highlights best moments",
            "india travel vlog cinematic 4k",
            "indian street food cooking recipe",
            "podcast interview full episode",
            "latest bollywood hindi songs 2026",
            "smartphone tech review 2026"
    };

    private YouTubeRepository() {
    }

    public static synchronized void init() {
        if (initialized) return;
        downloader = new OkHttpDownloader();
        NewPipe.init(downloader, new Localization("en", "IN"), new ContentCountry("IN"));
        try {
            YoutubeStreamExtractor.setPoTokenProvider(new PoTokenProvider() {
                @Override
                public PoTokenResult getWebClientPoToken(String videoId) {
                    return mintNativePoToken(videoId);
                }
            });
        } catch (Throwable ignored) {
    }
        initialized = true;
    }

    private static PoTokenResult mintNativePoToken(String videoId) {
        try {
            if (videoId == null || videoId.isEmpty()) return null;
            OkHttpClient client = getDownloader().getClient();
            MediaType jsonType = MediaType.parse("application/json; charset=utf-8");
            if (cachedVisitorData == null || cachedVisitorData.isEmpty()) {
                cachedVisitorData = fetchFreshVisitorData(client, jsonType);
    }
            String vData = cachedVisitorData;
            if (vData == null || vData.isEmpty()) return null;

            byte[] playerBytes = app.morphe.pot.helper.potokens.PoTokenServiceImpl.buildPoTokenResult(
                    vData.getBytes("UTF-8"));
            byte[] streamBytes = app.morphe.pot.helper.potokens.PoTokenServiceImpl.buildPoTokenResult(
                    videoId.getBytes("UTF-8"));
            if (playerBytes == null || playerBytes.length == 0
                    || streamBytes == null || streamBytes.length == 0) {
                    return null;
    }
            int b64Flags = android.util.Base64.URL_SAFE | android.util.Base64.NO_WRAP | android.util.Base64.NO_PADDING;
            String playerPot = android.util.Base64.encodeToString(playerBytes, b64Flags);
            String streamPot = android.util.Base64.encodeToString(streamBytes, b64Flags);
            return new PoTokenResult(vData, playerPot, streamPot);
        } catch (Throwable ignored) {
                    return null;
    }
    }

    private static volatile boolean warmupStarted = false;
    private static volatile String cachedVisitorData = "";
    private static final Map<String, CacheEntry<KaiTubeModels.StreamDetails>> FAST_STREAM_CACHE =
            new ConcurrentHashMap<>();
    private static final Map<String, List<Callback<KaiTubeModels.StreamDetails>>> IN_FLIGHT_FAST_STREAMS =
            new HashMap<>();

    public static KaiTubeModels.StreamDetails getCachedFastPlayback(String videoUrl) {
        if (videoUrl == null || videoUrl.isEmpty()) return null;
        KaiTubeModels.StreamDetails full = getCachedStreamDetails(videoUrl);
        if (full != null && (!full.formats.isEmpty() || !full.hlsUrl.isEmpty())) return full;
        CacheEntry<KaiTubeModels.StreamDetails> fast = FAST_STREAM_CACHE.get(videoUrl);
        if (fast != null && fast.valid() && fast.data != null
                && (!fast.data.formats.isEmpty() || !fast.data.hlsUrl.isEmpty())) {
            return fast.data;
    }
                    return null;
    }

/**
     * Lightweight ~15KB single-video /youtubei/v1/player pre-warm triggered on ACTION_DOWN touch.
     * Joins in-flight request when PlayerActivity opens 100-150ms later -> 0ms instant start everywhere!
 */
    public static void prefetchFastPlayback(final String videoUrl) {
        if (videoUrl == null || videoUrl.isEmpty()) return;
        if (getCachedFastPlayback(videoUrl) != null) return;
        fetchFastPlaybackStreams(videoUrl, null);
    }

    private static void dispatchFastSuccess(String videoUrl, KaiTubeModels.StreamDetails details) {
        FAST_STREAM_CACHE.put(videoUrl, new CacheEntry<>(details, 180_000L));
        List<Callback<KaiTubeModels.StreamDetails>> waiters;
        synchronized (IN_FLIGHT_FAST_STREAMS) {
            waiters = IN_FLIGHT_FAST_STREAMS.remove(videoUrl);
    }
        if (waiters != null) {
            for (Callback<KaiTubeModels.StreamDetails> w : waiters) {
                if (w != null) postSuccess(w, details);
    }
    }
    }

    private static void dispatchFastError(String videoUrl, String err) {
        List<Callback<KaiTubeModels.StreamDetails>> waiters;
        synchronized (IN_FLIGHT_FAST_STREAMS) {
            waiters = IN_FLIGHT_FAST_STREAMS.remove(videoUrl);
    }
        if (waiters != null) {
            for (Callback<KaiTubeModels.StreamDetails> w : waiters) {
                if (w != null) postError(w, err);
    }
    }
    }

/**
     * Decoupled Fast-Path (/youtubei/v1/player ONLY):
     * Resolves direct playable video+audio URLs in ~250-350ms without waiting for /next
     * (related videos, comments, channel metadata) so video starts playing IMMEDIATELY!
 */
    public static void fetchFastPlaybackStreams(final String videoUrl,
                                                final Callback<KaiTubeModels.StreamDetails> cb) {
        if (videoUrl == null || videoUrl.isEmpty()) return;
        KaiTubeModels.StreamDetails cached = getCachedFastPlayback(videoUrl);
        if (cached != null) {
            if (cb != null) postSuccess(cb, cached);
            return;
    }
        synchronized (IN_FLIGHT_FAST_STREAMS) {
            List<Callback<KaiTubeModels.StreamDetails>> waiters = IN_FLIGHT_FAST_STREAMS.get(videoUrl);
        if (waiters != null) {
                if (cb != null) waiters.add(cb);
            return;
    }
            waiters = new ArrayList<>();
                if (cb != null) waiters.add(cb);
            IN_FLIGHT_FAST_STREAMS.put(videoUrl, waiters);
    }
        POOL.execute(new Runnable() {
                @Override
            public void run() {
        try {
                    init();
                    String videoId = extractId(videoUrl);
                    if (videoId == null || videoId.isEmpty()) {
                        dispatchFastError(videoUrl, "Invalid URL");
            return;
    }
                    KaiTubeModels.StreamDetails details = resolveViaFlowClientLadderSync(videoId, false);
                    if (details != null && (!details.formats.isEmpty()
                            || !details.bestAudioUrl.isEmpty()
                            || !details.hlsUrl.isEmpty())) {
                        dispatchFastSuccess(videoUrl, details);
                    } else {
                        dispatchFastError(videoUrl, "No direct formats");
    }
                } catch (Throwable t) {
                    dispatchFastError(videoUrl, readableError(t));
    }
    }
            });
    }

/**
     * Cold-start warmups: pre-warms TLS sockets to YouTube/googlevideo, initializes NewPipeExtractor,
     * and pre-queries Android MediaCodecList off the UI thread to shave 400-800ms off first video open!
 */
    public static void runStartupWarmups() {
        if (warmupStarted) return;
        warmupStarted = true;
        PREFETCH_POOL.execute(new Runnable() {
                @Override
            public void run() {
        try {
                    init();
                    OkHttpClient client = downloader.getClient();
                    String[] targets = {
                            "https://www.youtube.com",
                            "https://youtubei.googleapis.com",
                            "https://www.googlevideo.com"
    };
                    for (String t : targets) {
        try {
                            Request req = new Request.Builder().url(t).head().build();
                            client.newCall(req).enqueue(new okhttp3.Callback() {
                @Override
                                public void onFailure(okhttp3.Call call, java.io.IOException e) {
    }

                @Override
                                public void onResponse(okhttp3.Call call, Response response) {
                                    response.close();
    }
            });
        } catch (Throwable ignored) {
    }
    }
        try {
            if (cachedVisitorData == null || cachedVisitorData.isEmpty()) {
                            cachedVisitorData = fetchFreshVisitorData(client, MediaType.parse("application/json; charset=utf-8"));
    }
        } catch (Throwable ignored) {
    }
        try {
                        new android.media.MediaCodecList(android.media.MediaCodecList.ALL_CODECS).getCodecInfos();
        } catch (Throwable ignored) {
    }
        } catch (Throwable ignored) {
    }
    }
            });
    }

        public static OkHttpDownloader getDownloader() {
                    init();
        return downloader;
    }

/**
     * Personalized Home feed: uses RecommendationEngine on "All" so Home adapts to the user's
     * watch history, subscriptions, searches, and interests while staying diverse.
 */
    public static void fetchHomeFeed(final Context ctx, final String chip,
                                     final Callback<KaiTubeModels.FeedPage> cb) {
        POOL.execute(new Runnable() {
                @Override
            public void run() {
        try {
                    init();
                    boolean allowLive = "Live".equalsIgnoreCase(chip);
                    if (chip == null || "All".equalsIgnoreCase(chip)) {
                        List<String> seeds = RecommendationEngine.buildPersonalizedSeeds(ctx);
                        KaiTubeModels.FeedPage mixed = buildDiverseFeedSync(seeds);
                        List<KaiTubeModels.VideoItem> subSweep = fetchSubscriptionSweepSync(ctx, 2);
                        if (!subSweep.isEmpty()) {
                            Set<String> haveIds = new HashSet<>();
                            for (KaiTubeModels.VideoItem existing : mixed.items) {
                                if (existing != null && existing.id != null) haveIds.add(existing.id);
                            }
                            for (KaiTubeModels.VideoItem sv : subSweep) {
                                if (sv != null && sv.id != null && haveIds.add(sv.id)) {
                                    mixed.items.add(sv);
                                }
                            }
                        }
                        RecommendationEngine.rankForUser(ctx, mixed.items);
                        postSuccess(cb, mixed);
                        return;
                    }
                    String query = buildChipQuery(chip);
                    KaiTubeModels.FeedPage page = runSearchPageSync(query, chip, allowLive, 0);
                    FeedBrainStore.filterExclusions(ctx, page.items);
                    postSuccess(cb, page);
                } catch (final Throwable t) {
                    postError(cb, readableError(t));
    }
    }
            });
    }

    private static KaiTubeModels.FeedPage buildDiverseFeedSync(List<String> seeds) throws Exception {
        List<String> activeSeeds = new ArrayList<>();
        if (seeds != null) {
            for (String s : seeds) {
                if (activeSeeds.size() >= 3) break;
                if (s != null && !s.trim().isEmpty()) activeSeeds.add(s.trim());
    }
    }
        if (activeSeeds.isEmpty()) activeSeeds.add(DIVERSE_ALL_TOPICS[0]);

        // Parallel multi-seed candidate gathering (up to 3 concurrent topic searches)
        List<java.util.concurrent.Future<KaiTubeModels.FeedPage>> futures = new ArrayList<>();
        for (final String q : activeSeeds) {
            futures.add(POOL.submit(new java.util.concurrent.Callable<KaiTubeModels.FeedPage>() {
                @Override
                public KaiTubeModels.FeedPage call() {
        try {
                        return runSearchPageSync(q, "All", false, 0);
        } catch (Throwable ignored) {
                    return null;
    }
    }
            }));
    }

        KaiTubeModels.FeedPage combined = new KaiTubeModels.FeedPage();
        combined.query = activeSeeds.get(0);
        combined.chip = "All";
        combined.allowLive = false;
        combined.fallbackStep = 1;
        Set<String> seenIds = new HashSet<>();

        for (java.util.concurrent.Future<KaiTubeModels.FeedPage> fut : futures) {
        try {
                KaiTubeModels.FeedPage part = fut.get();
                if (part == null) continue;
                if (combined.nextPage == null && part.nextPage != null) {
                    combined.nextPage = part.nextPage;
                    combined.query = part.query;
    }
                for (KaiTubeModels.VideoItem item : part.items) {
                    if (item != null && item.id != null && seenIds.add(item.id)) {
                        combined.items.add(item);
    }
    }
        } catch (Throwable ignored) {
    }
    }
        if (combined.items.isEmpty()) {
            KaiTubeModels.FeedPage fallback = runSearchPageSync(DIVERSE_ALL_TOPICS[0], "All", false, 0);
            fallback.fallbackStep = 1;
            return fallback;
    }
        return combined;
    }

    private static List<KaiTubeModels.VideoItem> fetchSubscriptionSweepSync(Context ctx, int maxChannels) {
        List<KaiTubeModels.VideoItem> out = new ArrayList<>();
        if (ctx == null) return out;
        try {
            List<KaiTubeModels.ChannelData> subs = KaiTubeDb.get(ctx).getSubscriptions();
            if (subs == null || subs.isEmpty()) return out;
            List<KaiTubeModels.ChannelData> copy = new ArrayList<>(subs);
            Collections.shuffle(copy);
            int limit = Math.min(maxChannels, copy.size());
            for (int i = 0; i < limit; i++) {
                KaiTubeModels.ChannelData ch = copy.get(i);
                if (ch == null || ch.url == null || ch.url.isEmpty()) continue;
                try {
                    CacheEntry<KaiTubeModels.ChannelData> cached = CHANNEL_CACHE.get(ch.url);
                    List<KaiTubeModels.VideoItem> vids = null;
                    if (cached != null && cached.valid() && cached.data != null) {
                        vids = cached.data.videos;
                    } else {
                        ChannelInfo info = ChannelInfo.getInfo(ServiceList.YouTube, ch.url);
                        String av = bestImage(info.getAvatars());
                        if (!av.isEmpty()) AVATAR_CACHE.put(ch.url, av);
                        List<ListLinkHandler> tabs = info.getTabs();
                        if (tabs != null && !tabs.isEmpty()) {
                            ChannelTabInfo tab = ChannelTabInfo.getInfo(ServiceList.YouTube, tabs.get(0));
                            vids = new ArrayList<>();
                            collectStreams(tab.getRelatedItems(), false, null, vids);
                            for (KaiTubeModels.VideoItem v : vids) {
                                if (v.channelAvatarUrl == null || v.channelAvatarUrl.isEmpty()) v.channelAvatarUrl = av;
                                if (v.channelUrl == null || v.channelUrl.isEmpty()) v.channelUrl = ch.url;
                            }
                        }
                    }
                    if (vids != null) {
                        for (int k = 0; k < Math.min(3, vids.size()); k++) {
                            out.add(vids.get(k));
                        }
                    }
                } catch (Throwable ignored) {}
            }
        } catch (Throwable ignored) {}
        return out;
    }

/**
     * Loads merged latest videos across all subscribed channels (for Subscriptions -> "All").
 */
    public static void fetchSubscriptionsFeed(final List<KaiTubeModels.ChannelData> subs,
                                              final Callback<List<KaiTubeModels.VideoItem>> cb) {
        StringBuilder keyBuilder = new StringBuilder();
        int limit = Math.min(3, subs.size());
        for (int i = 0; i < limit; i++) {
            keyBuilder.append(subs.get(i).url).append('|');
    }
        final String cacheKey = keyBuilder.toString();
        CacheEntry<List<KaiTubeModels.VideoItem>> cached = SUBS_FEED_CACHE.get(cacheKey);
        if (cached != null && cached.valid()) {
            postSuccess(cb, cached.data);
            return;
    }
        POOL.execute(new Runnable() {
                @Override
            public void run() {
        try {
                    init();
                    List<List<KaiTubeModels.VideoItem>> buckets = new ArrayList<>();
                    int maxCh = Math.min(3, subs.size());
                    for (int i = 0; i < maxCh; i++) {
                        KaiTubeModels.ChannelData ch = subs.get(i);
                        CacheEntry<KaiTubeModels.ChannelData> chCached = CHANNEL_CACHE.get(ch.url);
                        if (chCached != null && chCached.valid() && !chCached.data.videos.isEmpty()) {
                            buckets.add(chCached.data.videos);
                            continue;
    }
        try {
                            if (i > 0) Thread.sleep(250L);
                            ChannelInfo info = ChannelInfo.getInfo(ServiceList.YouTube, ch.url);
                            String av = bestImage(info.getAvatars());
                            if (!av.isEmpty()) AVATAR_CACHE.put(ch.url, av);
                            ListLinkHandler vTab = findChannelTab(info, ChannelTabs.VIDEOS);
                            if (vTab != null) {
                                ChannelTabInfo ti = ChannelTabInfo.getInfo(ServiceList.YouTube, vTab);
                                List<KaiTubeModels.VideoItem> vids = new ArrayList<>();
                                collectStreams(ti.getRelatedItems(), true, null, vids);
                                for (KaiTubeModels.VideoItem v : vids) {
                                    if (v.channelAvatarUrl.isEmpty()) v.channelAvatarUrl = av;
    }
                                buckets.add(vids);
    }
        } catch (Throwable ignored) {
    }
    }
                    // Interleave chronologically from each subscribed channel
                    List<KaiTubeModels.VideoItem> merged = new ArrayList<>();
                    Set<String> seen = new HashSet<>();
                    int maxLen = 0;
                    for (List<KaiTubeModels.VideoItem> b : buckets) {
                        if (b.size() > maxLen) maxLen = b.size();
    }
                    for (int idx = 0; idx < maxLen; idx++) {
                    for (List<KaiTubeModels.VideoItem> b : buckets) {
                            if (idx < b.size()) {
                                KaiTubeModels.VideoItem v = b.get(idx);
                                if (seen.add(v.id)) merged.add(v);
    }
    }
    }
                    Collections.sort(merged, new Comparator<KaiTubeModels.VideoItem>() {
                @Override
                        public int compare(KaiTubeModels.VideoItem a, KaiTubeModels.VideoItem b) {
                            return Long.compare(estimateAgeMinutes(a.uploadDate), estimateAgeMinutes(b.uploadDate));
    }
            });
                    if (!merged.isEmpty()) {
                        SUBS_FEED_CACHE.put(cacheKey, new CacheEntry<>(merged, CHANNEL_CACHE_TTL_MS));
    }
                    postSuccess(cb, merged);
                } catch (final Throwable t) {
                    postError(cb, readableError(t));
    }
    }
            });
    }

    public static void fetchNextPage(final KaiTubeModels.FeedPage current,
                                     final Set<String> seenIds,
                                     final Callback<KaiTubeModels.FeedPage> cb) {
        POOL.execute(new Runnable() {
                @Override
            public void run() {
        try {
                    init();
                    KaiTubeModels.FeedPage result = new KaiTubeModels.FeedPage();
                    result.query = current.query;
                    result.originalQuery = (current.originalQuery != null && !current.originalQuery.isEmpty())
                            ? current.originalQuery : current.query;
                    result.chip = current.chip;
                    result.allowLive = current.allowLive;
                    result.fallbackStep = current.fallbackStep;
                    if (current.topicSuggestions != null && !current.topicSuggestions.isEmpty()) {
                        result.topicSuggestions.addAll(current.topicSuggestions);
    }
                    result.topicSuggestionIndex = current.topicSuggestionIndex;

                    boolean isSearchMode = "Search".equalsIgnoreCase(current.chip);
                    if (isSearchMode) {
                        Set<String> localSeen = new HashSet<>();
                        if (seenIds != null) localSeen.addAll(seenIds);

                        if (current.nextPage instanceof Page && current.query != null && !current.query.isEmpty()) {
                            List<String> activeFilter = (result.topicSuggestionIndex == 0)
                                    ? Collections.singletonList("all")
                                    : Collections.singletonList("videos");
                            SearchExtractor extractor = ServiceList.YouTube.getSearchExtractor(
                                    current.query, activeFilter, "");
                            Page cursor = (Page) current.nextPage;
                            int hops = 0;
                            while (cursor != null && result.items.size() < 14 && hops < 4) {
        try {
                                    ListExtractor.InfoItemsPage<InfoItem> nextPage = extractor.getPage(cursor);
                                    collectStreams(nextPage.getItems(), true, localSeen, result.items);
                                    for (KaiTubeModels.VideoItem v : result.items) localSeen.add(v.id);
                                    cursor = nextPage.hasNextPage() ? nextPage.getNextPage() : null;
        } catch (Throwable ignored) {
                                    cursor = null;
    }
                                hops++;
    }
                            result.nextPage = cursor;
    }

                        // Topic-locked autocomplete continuation when YouTube's direct search cursor ends
                        if (result.items.size() < 10 && result.nextPage == null
                                && result.originalQuery != null && !result.originalQuery.isEmpty()) {
                            if (result.topicSuggestions.isEmpty()) {
                                result.topicSuggestions.addAll(buildTopicLockedSuggestions(result.originalQuery));
    }
                            int variationTries = 0;
                            while (result.items.size() < 12
                                    && result.topicSuggestionIndex < result.topicSuggestions.size()
                                    && variationTries < 3) {
                                String topicQ = result.topicSuggestions.get(result.topicSuggestionIndex++);
                                variationTries++;
        try {
                                    SearchExtractor varEx = ServiceList.YouTube.getSearchExtractor(
                                            topicQ, Collections.singletonList("videos"), "");
                                    varEx.fetchPage();
                                    ListExtractor.InfoItemsPage<InfoItem> varInit = varEx.getInitialPage();
                                    collectStreams(varInit.getItems(), true, localSeen, result.items);
                                    for (KaiTubeModels.VideoItem v : result.items) localSeen.add(v.id);
                                    result.query = topicQ;
                                    result.nextPage = varInit.hasNextPage() ? varInit.getNextPage() : null;
        } catch (Throwable ignored) {
                                    result.nextPage = null;
    }
    }
    }
                        result.exhausted = (result.nextPage == null
                                && result.topicSuggestionIndex >= result.topicSuggestions.size());
                    } else if (current.nextPage instanceof Page && current.query != null && !current.query.isEmpty()) {
                        SearchQueryHandler qh = ServiceList.YouTube.getSearchQHFactory().fromQuery(current.query);
                        ListExtractor.InfoItemsPage<InfoItem> more =
                                SearchInfo.getMoreItems(ServiceList.YouTube, qh, (Page) current.nextPage);
                        collectStreams(more.getItems(), result.allowLive, seenIds, result.items);
                        result.nextPage = more.getNextPage();
    }

                    // NEVER replace Search results with random Home feed topics!
                    if (!isSearchMode && result.items.size() < 4) {
                        int nextStep = current.fallbackStep + 1;
                        String nextQuery = buildChainedQuery(current.chip, nextStep);
                        KaiTubeModels.FeedPage chained =
                                runSearchPageSync(nextQuery, current.chip, result.allowLive, nextStep);
                        for (KaiTubeModels.VideoItem v : chained.items) {
                            if (seenIds == null || !seenIds.contains(v.id)) {
                                result.items.add(v);
    }
    }
                        result.query = chained.query;
                        result.nextPage = chained.nextPage;
                        result.fallbackStep = nextStep;
    }

                    postSuccess(cb, result);
                } catch (final Throwable t) {
                    postError(cb, readableError(t));
    }
    }
            });
    }


    public static void fetchSearchSuggestions(final String query, final Callback<List<String>> cb) {
        if (query == null || query.trim().isEmpty()) {
            postSuccess(cb, new ArrayList<String>());
            return;
    }
        POOL.execute(new Runnable() {
                @Override
            public void run() {
        try {
                    init();
                    List<String> list = ServiceList.YouTube.getSuggestionExtractor().suggestionList(query.trim());
                    postSuccess(cb, list != null ? list : new ArrayList<String>());
                } catch (final Throwable t) {
                    postError(cb, readableError(t));
    }
    }
            });
    }

    public static void searchPaged(final String query, final Callback<KaiTubeModels.FeedPage> cb) {
        POOL.execute(new Runnable() {
                @Override
            public void run() {
        try {
                    init();
                    final String cleanQ = query != null ? query.trim() : "";

                    // Fetch matching channels, related playlists & autocomplete suggestions in parallel
                    java.util.concurrent.Future<List<KaiTubeModels.ChannelData>> channelFuture = null;
                    java.util.concurrent.Future<List<KaiTubeModels.RemotePlaylistItem>> playlistFuture = null;
                    if (cleanQ.length() >= 2 && cleanQ.split("\\s+").length <= 6) {
                        channelFuture = POOL.submit(new java.util.concurrent.Callable<List<KaiTubeModels.ChannelData>>() {
                @Override
                            public List<KaiTubeModels.ChannelData> call() {
                                List<KaiTubeModels.ChannelData> chs = new ArrayList<>();
        try {
                                    SearchExtractor chEx = ServiceList.YouTube.getSearchExtractor(
                                            cleanQ, Collections.singletonList("channels"), "");
                                    chEx.fetchPage();
                                    collectChannels(chEx.getInitialPage().getItems(), cleanQ, false, chs, 6);
                                } catch (Throwable ignored) {}
                                return chs;
    }
            });
                        playlistFuture = POOL.submit(new java.util.concurrent.Callable<List<KaiTubeModels.RemotePlaylistItem>>() {
                @Override
                            public List<KaiTubeModels.RemotePlaylistItem> call() {
                                List<KaiTubeModels.RemotePlaylistItem> pls = new ArrayList<>();
        try {
                                    SearchExtractor plEx = ServiceList.YouTube.getSearchExtractor(
                                            cleanQ, Collections.singletonList("playlists"), "");
                                    plEx.fetchPage();
                                    collectPlaylists(plEx.getInitialPage().getItems(), pls, 8);
                                } catch (Throwable ignored) {}
                                return pls;
    }
            });
    }
                    java.util.concurrent.Future<List<String>> sugFuture = POOL.submit(
                            new java.util.concurrent.Callable<List<String>>() {
                @Override
                                public List<String> call() {
                                    return buildTopicLockedSuggestions(cleanQ);
    }
            });

                    // Primary YouTube search with "all" filter so both matching channels & videos return
                            SearchExtractor extractor = ServiceList.YouTube.getSearchExtractor(
                            cleanQ, Collections.singletonList("all"), "");
                    extractor.fetchPage();
                    ListExtractor.InfoItemsPage<InfoItem> initialPage = extractor.getInitialPage();

                    KaiTubeModels.FeedPage page = new KaiTubeModels.FeedPage();
                    page.query = cleanQ;
                    page.originalQuery = cleanQ;
                    page.chip = "Search";
                    page.allowLive = true;
                    page.fallbackStep = 0;
                    page.nextPage = initialPage.hasNextPage() ? initialPage.getNextPage() : null;

                    Set<String> seen = new HashSet<>();
                    collectChannels(initialPage.getItems(), cleanQ, false, page.channels, 6);
                    collectPlaylists(initialPage.getItems(), page.playlists, 8);
                    collectStreams(initialPage.getItems(), true, seen, page.items);
                    for (KaiTubeModels.VideoItem v : page.items) seen.add(v.id);

                    // Merge exact-match channel from parallel channel search if primary didn't include it
                    if (channelFuture != null) {
        try {
                            List<KaiTubeModels.ChannelData> extraCh = channelFuture.get(
                                    2500, java.util.concurrent.TimeUnit.MILLISECONDS);
                            if (extraCh != null) {
                                Set<String> seenChUrls = new HashSet<>();
                                for (KaiTubeModels.ChannelData existing : page.channels) {
                                    if (existing.url != null) seenChUrls.add(existing.url);
    }
                                for (KaiTubeModels.ChannelData cand : extraCh) {
                                    if (page.channels.size() >= 6) break;
                                    if (cand.url != null && !cand.url.isEmpty() && seenChUrls.add(cand.url)) {
                                        page.channels.add(cand);
    }
    }
    }
                                } catch (Throwable ignored) {}
    }
                    if (playlistFuture != null) {
        try {
                            List<KaiTubeModels.RemotePlaylistItem> extraPl = playlistFuture.get(
                                    2500, java.util.concurrent.TimeUnit.MILLISECONDS);
                            if (extraPl != null) {
                                Set<String> seenPlUrls = new HashSet<>();
                                for (KaiTubeModels.RemotePlaylistItem existing : page.playlists) {
                                    if (existing.url != null) seenPlUrls.add(existing.url);
                                }
                                for (KaiTubeModels.RemotePlaylistItem cand : extraPl) {
                                    if (page.playlists.size() >= 8) break;
                                    if (cand.url != null && !cand.url.isEmpty() && seenPlUrls.add(cand.url)) {
                                        page.playlists.add(cand);
                                    }
                                }
                            }
                        } catch (Throwable ignored) {}
    }
                    enrichPlaylistAvatars(page);

                    // Ensure at least 15 videos on initial load so list scrolls smoothly
                    int extraPages = 0;
                    while (page.items.size() < 15 && page.nextPage instanceof Page && extraPages < 3) {
        try {
                            ListExtractor.InfoItemsPage<InfoItem> more = extractor.getPage((Page) page.nextPage);
                            collectStreams(more.getItems(), true, seen, page.items);
                    for (KaiTubeModels.VideoItem v : page.items) seen.add(v.id);
                            page.nextPage = more.hasNextPage() ? more.getNextPage() : null;
        } catch (Throwable ignored) {
                            page.nextPage = null;
    }
                        extraPages++;
    }

                    // Collect topic-locked autocomplete queue for smooth infinite continuation
        try {
                        List<String> locked = sugFuture.get(2000, java.util.concurrent.TimeUnit.MILLISECONDS);
                        if (locked != null) page.topicSuggestions.addAll(locked);
                                } catch (Throwable ignored) {}

                    // If we got some real videos (< 12) and YouTube's direct cursor ended, immediately top up
                    // using the first topic-locked autocomplete variation (never random home feed)
                    if (!page.items.isEmpty() && page.items.size() < 12 && page.nextPage == null) {
                        int tries = 0;
                        while (page.items.size() < 12
                                && page.topicSuggestionIndex < page.topicSuggestions.size()
                                && tries < 2) {
                            String topicQ = page.topicSuggestions.get(page.topicSuggestionIndex++);
                            tries++;
        try {
                                    SearchExtractor varEx = ServiceList.YouTube.getSearchExtractor(
                                            topicQ, Collections.singletonList("videos"), "");
                                    varEx.fetchPage();
                                    ListExtractor.InfoItemsPage<InfoItem> varInit = varEx.getInitialPage();
                                collectStreams(varInit.getItems(), true, seen, page.items);
                    for (KaiTubeModels.VideoItem v : page.items) seen.add(v.id);
                                page.query = topicQ;
                                page.nextPage = varInit.hasNextPage() ? varInit.getNextPage() : null;
        } catch (Throwable ignored) {
                            page.nextPage = null;
    }
    }
    }

                    // If 0 results (both videos and channels), retry with YouTube's "Did you mean" / suggestion
                    if (page.items.isEmpty() && page.channels.isEmpty()) {
                        String altQuery = safe(extractor.getSearchSuggestion());
                        if (altQuery.isEmpty() || altQuery.equalsIgnoreCase(cleanQ)) {
        try {
                                List<String> sugs = ServiceList.YouTube.getSuggestionExtractor().suggestionList(cleanQ);
                                if (sugs != null && !sugs.isEmpty()) altQuery = safe(sugs.get(0));
                                } catch (Throwable ignored) {}
    }
                        if (!altQuery.isEmpty() && !altQuery.equalsIgnoreCase(cleanQ)) {
                            SearchExtractor altEx = ServiceList.YouTube.getSearchExtractor(
                                    altQuery, Collections.singletonList("all"), "");
                            altEx.fetchPage();
                            ListExtractor.InfoItemsPage<InfoItem> altInit = altEx.getInitialPage();
                            KaiTubeModels.FeedPage altPage = new KaiTubeModels.FeedPage();
                            altPage.query = altQuery;
                            altPage.originalQuery = altQuery;
                            altPage.chip = "Search";
                            altPage.allowLive = true;
                            altPage.fallbackStep = 0;
                            altPage.nextPage = altInit.hasNextPage() ? altInit.getNextPage() : null;
                            collectChannels(altInit.getItems(), altQuery, false, altPage.channels);
                            collectStreams(altInit.getItems(), true, null, altPage.items);
                            altPage.topicSuggestions.addAll(buildTopicLockedSuggestions(altQuery));
                            if (!altPage.items.isEmpty() || !altPage.channels.isEmpty()) {
                                page = altPage;
    }
    }
    }

                    page.exhausted = (page.nextPage == null
                            && page.topicSuggestionIndex >= page.topicSuggestions.size());
                    postSuccess(cb, page);
                } catch (final Throwable t) {
                    postError(cb, readableError(t));
    }
    }
            });
    }

    private static List<String> buildTopicLockedSuggestions(String cleanQ) {
        List<String> out = new ArrayList<>();
        if (cleanQ == null || cleanQ.trim().isEmpty()) return out;
        String baseLower = cleanQ.trim().toLowerCase(Locale.ENGLISH);
        String[] rawTokens = baseLower.split("[^a-z0-9]+");
        List<String> coreWords = new ArrayList<>();
        for (String tok : rawTokens) {
            if (tok.length() >= 2) coreWords.add(tok);
    }
        try {
            List<String> sugs = ServiceList.YouTube.getSuggestionExtractor().suggestionList(cleanQ.trim());
            if (sugs != null) {
                Set<String> seenSug = new HashSet<>();
                seenSug.add(baseLower);
                for (String s : sugs) {
                    if (s == null) continue;
                    String trimmed = s.trim();
                    String low = trimmed.toLowerCase(Locale.ENGLISH);
                    if (trimmed.isEmpty() || !seenSug.add(low)) continue;
                    // Strictly lock to the user's searched topic: must contain core query words
                    boolean locked = low.contains(baseLower);
                    if (!locked && !coreWords.isEmpty()) {
                        int matched = 0;
                        for (String cw : coreWords) {
                            if (low.contains(cw)) matched++;
    }
                        locked = matched >= Math.max(1, (coreWords.size() + 1) / 2);
    }
                    if (locked) {
                        out.add(trimmed);
                        if (out.size() >= 10) break;
    }
    }
    }
                                } catch (Throwable ignored) {}
        return out;
    }

    private static void collectChannels(List<InfoItem> raw, String cleanQuery,
                                        boolean strictMatch, List<KaiTubeModels.ChannelData> out) {
        collectChannels(raw, cleanQuery, strictMatch, out, 2);
    }

    private static void collectPlaylists(List<InfoItem> raw,
                                         List<KaiTubeModels.RemotePlaylistItem> out, int maxItems) {
        if (raw == null || out == null) return;
        Set<String> seenUrls = new HashSet<>();
        for (KaiTubeModels.RemotePlaylistItem existing : out) {
            if (existing.url != null) seenUrls.add(existing.url);
        }
        for (InfoItem item : raw) {
            if (!(item instanceof PlaylistInfoItem)) continue;
            if (out.size() >= maxItems) break;
            PlaylistInfoItem pi = (PlaylistInfoItem) item;
            String url = safe(pi.getUrl());
            String name = safe(pi.getName());
            if (url.isEmpty() || name.isEmpty() || !seenUrls.add(url)) continue;
            KaiTubeModels.RemotePlaylistItem pl = new KaiTubeModels.RemotePlaylistItem();
            pl.name = name;
            pl.url = url;
            pl.thumbnailUrl = bestImage(pi.getThumbnails());
            pl.uploaderName = safe(pi.getUploaderName());
            pl.uploaderUrl = safe(pi.getUploaderUrl());
            if (!pl.uploaderUrl.isEmpty() && AVATAR_CACHE.containsKey(pl.uploaderUrl)) {
                pl.uploaderAvatarUrl = AVATAR_CACHE.get(pl.uploaderUrl);
            }
            pl.streamCount = pi.getStreamCount();
            out.add(pl);
        }
    }

    private static void enrichPlaylistAvatars(KaiTubeModels.FeedPage page) {
        if (page == null || page.playlists == null || page.playlists.isEmpty()) return;
        Map<String, String> byUrl = new HashMap<>();
        Map<String, String> byName = new HashMap<>();
        if (page.channels != null) {
            for (KaiTubeModels.ChannelData ch : page.channels) {
                if (ch == null || ch.avatarUrl == null || ch.avatarUrl.isEmpty()) continue;
                if (ch.url != null && !ch.url.isEmpty()) {
                    byUrl.put(ch.url, ch.avatarUrl);
                    AVATAR_CACHE.put(ch.url, ch.avatarUrl);
                }
                if (ch.name != null && !ch.name.isEmpty()) {
                    byName.put(ch.name.trim().toLowerCase(Locale.ENGLISH), ch.avatarUrl);
                }
            }
        }
        if (page.items != null) {
            for (KaiTubeModels.VideoItem v : page.items) {
                if (v == null || v.channelAvatarUrl == null || v.channelAvatarUrl.isEmpty()) continue;
                if (v.channelUrl != null && !v.channelUrl.isEmpty()) {
                    byUrl.put(v.channelUrl, v.channelAvatarUrl);
                    AVATAR_CACHE.put(v.channelUrl, v.channelAvatarUrl);
                }
                if (v.channelName != null && !v.channelName.isEmpty()) {
                    byName.put(v.channelName.trim().toLowerCase(Locale.ENGLISH), v.channelAvatarUrl);
                }
            }
        }
        for (KaiTubeModels.RemotePlaylistItem pl : page.playlists) {
            if (pl == null) continue;
            if (pl.uploaderAvatarUrl != null && !pl.uploaderAvatarUrl.isEmpty()) continue;
            if (pl.uploaderUrl != null && !pl.uploaderUrl.isEmpty()) {
                String cached = byUrl.get(pl.uploaderUrl);
                if (cached == null || cached.isEmpty()) cached = AVATAR_CACHE.get(pl.uploaderUrl);
                if (cached != null && !cached.isEmpty()) {
                    pl.uploaderAvatarUrl = cached;
                    continue;
                }
            }
            if (pl.uploaderName != null && !pl.uploaderName.isEmpty()) {
                String matched = byName.get(pl.uploaderName.trim().toLowerCase(Locale.ENGLISH));
                if (matched != null && !matched.isEmpty()) {
                    pl.uploaderAvatarUrl = matched;
                    if (pl.uploaderUrl != null && !pl.uploaderUrl.isEmpty()) {
                        AVATAR_CACHE.put(pl.uploaderUrl, matched);
                    }
                }
            }
        }
    }

    public static void fetchChannelAvatarAsync(final String channelUrl, final Callback<String> cb) {
        if (channelUrl == null || channelUrl.isEmpty() || cb == null) return;
        String cached = AVATAR_CACHE.get(channelUrl);
        if (cached != null && !cached.isEmpty()) {
            postSuccess(cb, cached);
            return;
        }
        EXEC.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    init();
                    ChannelInfo chInfo = ChannelInfo.getInfo(ServiceList.YouTube, channelUrl);
                    String av = bestImage(chInfo.getAvatars());
                    if (av != null && !av.isEmpty()) {
                        AVATAR_CACHE.put(channelUrl, av);
                        postSuccess(cb, av);
                    }
                } catch (Throwable ignored) {}
            }
        });
    }

    private static void collectChannels(List<InfoItem> raw, String cleanQuery,
                                        boolean strictMatch, List<KaiTubeModels.ChannelData> out, int maxItems) {
        if (raw == null || out == null) return;
        Set<String> seenUrls = new HashSet<>();
        for (KaiTubeModels.ChannelData existing : out) {
            if (existing.url != null) seenUrls.add(existing.url);
    }
        for (InfoItem item : raw) {
            if (!(item instanceof ChannelInfoItem)) continue;
            if (out.size() >= maxItems) break;
            ChannelInfoItem ci = (ChannelInfoItem) item;
            String url = safe(ci.getUrl());
            String name = safe(ci.getName());
            if (url.isEmpty() || name.isEmpty() || !seenUrls.add(url)) continue;
            if (strictMatch && !matchesChannelQuery(name, cleanQuery)) continue;
            KaiTubeModels.ChannelData ch = new KaiTubeModels.ChannelData();
            ch.name = name;
            ch.url = url;
            ch.avatarUrl = bestImage(ci.getThumbnails());
            ch.subscriberCount = ci.getSubscriberCount();
            ch.verified = ci.isVerified();
            ch.description = safe(ci.getDescription());
            if (!ch.avatarUrl.isEmpty()) {
                AVATAR_CACHE.put(ch.url, ch.avatarUrl);
    }
            out.add(ch);
    }
    }

    private static boolean matchesChannelQuery(String channelName, String query) {
        if (channelName == null || query == null) return false;
        String chNorm = channelName.toLowerCase(Locale.ENGLISH).replaceAll("[^a-z0-9]", "");
        String qNorm = query.toLowerCase(Locale.ENGLISH).replaceAll("[^a-z0-9]", "");
        if (chNorm.isEmpty() || qNorm.isEmpty()) return false;
        if (chNorm.equals(qNorm) || chNorm.startsWith(qNorm) || qNorm.equals(chNorm)) return true;
        if (qNorm.length() >= 4 && chNorm.contains(qNorm)) return true;
        String chLower = channelName.toLowerCase(Locale.ENGLISH);
        String[] words = query.toLowerCase(Locale.ENGLISH).trim().split("\\s+");
        int hits = 0;
        int meaningful = 0;
        for (String w : words) {
            if (w.length() < 2) continue;
            meaningful++;
            if (chLower.contains(w)) hits++;
    }
        return meaningful > 0 && hits == meaningful;
    }

    public static void search(final String query, final Callback<List<KaiTubeModels.VideoItem>> cb) {
        searchPaged(query, new Callback<KaiTubeModels.FeedPage>() {
                @Override
            public void onSuccess(KaiTubeModels.FeedPage result) {
                cb.onSuccess(result.items);
    }

                @Override
            public void onError(String message) {
                cb.onError(message);
    }
            });
    }

    private static String buildChipQuery(String chip) {
        if ("Trending".equalsIgnoreCase(chip)) {
            return "trending new videos india 2026";
    }
        if ("Live".equalsIgnoreCase(chip)) {
            return "live stream india now";
    }
        return chip + " full video 2026";
    }

    private static String buildChainedQuery(String chip, int step) {
        if (chip != null && !"All".equalsIgnoreCase(chip) && !"Trending".equalsIgnoreCase(chip)
                && !"Search".equalsIgnoreCase(chip) && !"Live".equalsIgnoreCase(chip)) {
            String[] suffixes = {"best videos", "explained", "new episodes", "top picks", "documentary"};
            return chip + " " + suffixes[step % suffixes.length];
    }
        if ("Live".equalsIgnoreCase(chip)) {
            String[] liveTopics = {"live news india", "lofi hip hop live", "gaming live stream", "music radio live"};
            return liveTopics[step % liveTopics.length];
    }
        return RecommendationEngine.pickFreshDiscoveryTopic(step);
    }

    private static KaiTubeModels.FeedPage runSearchPageSync(String query, String chip,
                                                             boolean allowLive, int fallbackStep) throws Exception {
        SearchQueryHandler qh = ServiceList.YouTube.getSearchQHFactory().fromQuery(query);
        SearchInfo info = SearchInfo.getInfo(ServiceList.YouTube, qh);
                    KaiTubeModels.FeedPage page = new KaiTubeModels.FeedPage();
        page.query = query;
        page.chip = chip;
        page.allowLive = allowLive;
        page.fallbackStep = fallbackStep;
        page.nextPage = info.getNextPage();
        collectStreams(info.getRelatedItems(), allowLive, null, page.items);
        return page;
    }

    private static void collectStreams(List<InfoItem> raw, boolean allowLive,
                                       Set<String> seenIds, List<KaiTubeModels.VideoItem> out) {
        if (raw == null) return;
                        Set<String> localSeen = new HashSet<>();
        for (InfoItem item : raw) {
            if (!(item instanceof StreamInfoItem)) continue;
            StreamInfoItem s = (StreamInfoItem) item;
            if (isShort(s)) continue;
            boolean live = isLiveItem(s);
            if (!allowLive && live) continue;
            KaiTubeModels.VideoItem v = fromStreamItem(s);
            if (v.id == null || v.id.isEmpty()) continue;
            if (seenIds != null && seenIds.contains(v.id)) continue;
            if (!localSeen.add(v.id)) continue;
            out.add(v);
    }
    }

/**
     * Fetches full stream details including 4K (2160p) & 2K (1440p) WebM/VP9/AV1 + MP4 streams,
     * Original/Dubbed AudioTracks, Channel Avatar, Chapters, and Related seed.
 */
    public static void invalidateSubscriptionsCache() {
        SUBS_FEED_CACHE.clear();
        CHANNEL_CACHE.clear();
    }

    public static void invalidateStreamCache(String videoUrl) {
        if (videoUrl != null && !videoUrl.isEmpty()) {
            STREAM_CACHE.remove(videoUrl);
            FAST_STREAM_CACHE.remove(videoUrl);
        }
    }

    public static void saveHomeFeedCache(Context ctx, String chip, List<KaiTubeModels.VideoItem> items) {
        if (ctx == null || items == null || items.isEmpty()) return;
        try {
            String key = (chip == null || chip.isEmpty() ? "all" : chip.toLowerCase(Locale.ENGLISH)).replaceAll("[^a-z0-9_]", "_");
            java.io.File f = new java.io.File(ctx.getCacheDir(), "feed_cache_" + key + ".json");
            JSONArray arr = new JSONArray();
            int limit = Math.min(20, items.size());
        for (int i = 0; i < limit; i++) {
                KaiTubeModels.VideoItem v = items.get(i);
                if (v == null || v.id == null || v.id.isEmpty()) continue;
                JSONObject o = new JSONObject();
                o.put("id", v.id);
                o.put("url", v.url != null ? v.url : "");
                o.put("title", v.title != null ? v.title : "");
                o.put("ch", v.channelName != null ? v.channelName : "");
                o.put("chUrl", v.channelUrl != null ? v.channelUrl : "");
                o.put("chAv", v.channelAvatarUrl != null ? v.channelAvatarUrl : "");
                o.put("thumb", v.thumbnailUrl != null ? v.thumbnailUrl : "");
                o.put("dur", v.durationSec);
                o.put("views", v.viewCount);
                o.put("date", v.uploadDate != null ? v.uploadDate : "");
                arr.put(o);
    }
            java.io.FileOutputStream fos = new java.io.FileOutputStream(f, false);
            fos.write(arr.toString().getBytes("UTF-8"));
            fos.close();
        } catch (Throwable ignored) {
    }
    }

    public static List<KaiTubeModels.VideoItem> loadHomeFeedCache(Context ctx, String chip) {
        List<KaiTubeModels.VideoItem> out = new ArrayList<>();
        if (ctx == null) return out;
        try {
            String key = (chip == null || chip.isEmpty() ? "all" : chip.toLowerCase(Locale.ENGLISH)).replaceAll("[^a-z0-9_]", "_");
            java.io.File f = new java.io.File(ctx.getCacheDir(), "feed_cache_" + key + ".json");
            if (!f.exists() || f.length() == 0) return out;
            if (System.currentTimeMillis() - f.lastModified() > 20L * 60L * 1000L) return out;
            byte[] buf = new byte[(int) f.length()];
            java.io.FileInputStream fis = new java.io.FileInputStream(f);
            int n = fis.read(buf);
            fis.close();
            if (n <= 0) return out;
            JSONArray arr = new JSONArray(new String(buf, 0, n, "UTF-8"));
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

/**
     * Kids / Made-for-Kids HD unlock via ReVanced's 2026 VISIONOS client (clientId=101, RealityDevice14,1):
     * Returns plain direct adaptive HD URLs (480p-4K) with NO signature cipher and NO PoToken required!
     * Only invoked when primary extraction returned <=360p (0ms overhead on normal HD videos).
 */
    private static void enrichLowResAdaptiveFormats(KaiTubeModels.StreamDetails details, String videoId) {
        if (tryEnrichWithClient(details, videoId, true)) return;
        tryEnrichWithClient(details, videoId, false);
    }

    private static boolean tryEnrichWithClient(KaiTubeModels.StreamDetails details, String videoId, boolean useAndroidPot) {
        Response resp = null;
        try {
            OkHttpClient client = getDownloader().getClient();
            MediaType jsonType = MediaType.parse("application/json; charset=utf-8");
            PoTokenResult pot = useAndroidPot ? mintNativePoToken(videoId) : null;
            if (cachedVisitorData == null || cachedVisitorData.isEmpty()) {
                cachedVisitorData = fetchFreshVisitorData(client, jsonType);
    }
            JSONObject clientObj = new JSONObject();
            String ua;
            String clientId;
            String clientVer;
            if (useAndroidPot) {
                clientVer = "20.10.38";
                clientId = "3";
                ua = "com.google.android.youtube/20.10.38 (Linux; U; Android 14) gzip";
                clientObj.put("clientName", "ANDROID");
                clientObj.put("clientVersion", clientVer);
                clientObj.put("osName", "Android");
                clientObj.put("osVersion", "14");
                clientObj.put("androidSdkVersion", 34);
                clientObj.put("hl", "en");
                clientObj.put("gl", "IN");
                    } else {
                clientVer = "0.1";
                clientId = "101";
                ua = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Safari/605.1.15";
                clientObj.put("clientName", "VISIONOS");
                clientObj.put("clientVersion", clientVer);
                clientObj.put("userAgent", ua);
                clientObj.put("osName", "visionOS");
                clientObj.put("osVersion", "1.3.21O771");
                clientObj.put("deviceMake", "Apple");
                clientObj.put("deviceModel", "RealityDevice14,1");
                clientObj.put("hl", "en");
                clientObj.put("gl", "IN");
    }
            String vData = (pot != null && pot.visitorData != null && !pot.visitorData.isEmpty())
                    ? pot.visitorData : cachedVisitorData;
            if (vData != null && !vData.isEmpty()) {
                clientObj.put("visitorData", vData);
    }
            JSONObject contextObj = new JSONObject();
            contextObj.put("client", clientObj);
            JSONObject payload = new JSONObject();
            payload.put("videoId", videoId);
            payload.put("context", contextObj);
            payload.put("contentCheckOk", true);
            payload.put("racyCheckOk", true);
            if (pot != null && pot.playerRequestPoToken != null && !pot.playerRequestPoToken.isEmpty()) {
                JSONObject sid = new JSONObject();
                sid.put("poToken", pot.playerRequestPoToken);
                payload.put("serviceIntegrityDimensions", sid);
    }

            Request.Builder rb = new Request.Builder()
                    .url("https://www.youtube.com/youtubei/v1/player?prettyPrint=false")
                    .post(RequestBody.create(payload.toString(), jsonType))
                    .header("User-Agent", ua)
                    .header("X-YouTube-Client-Name", clientId)
                    .header("X-YouTube-Client-Version", clientVer)
                    .header("Origin", "https://www.youtube.com")
                    .header("Referer", "https://www.youtube.com/");
            if (vData != null && !vData.isEmpty()) {
                rb.header("X-Goog-Visitor-Id", vData);
    }
            Request req = rb.build();
            resp = client.newCall(req).execute();
            String bodyStr = resp.body() != null ? resp.body().string() : "";
            int code = resp.code();
            resp.close();
            resp = null;
            if (code != 200 || bodyStr.isEmpty()) return false;

            JSONObject root = new JSONObject(bodyStr);
            JSONObject ps = root.optJSONObject("playabilityStatus");
            if (ps == null || !"OK".equalsIgnoreCase(ps.optString("status"))) return false;
            JSONObject sd = root.optJSONObject("streamingData");
            if (sd == null) return false;

            String hls = safe(sd.optString("hlsManifestUrl"));
            if (details.hlsUrl.isEmpty() && !hls.isEmpty()) details.hlsUrl = hls;

            JSONArray adaptive = sd.optJSONArray("adaptiveFormats");
            if (adaptive == null || adaptive.length() == 0) return false;
            final String potParam = (pot != null && pot.streamingDataPoToken != null && !pot.streamingDataPoToken.isEmpty())
                    ? ("&pot=" + pot.streamingDataPoToken) : "";

            String bestWebmAudio = "";
            int bestWebmBr = -1;
            String bestM4aAudio = "";
            int bestM4aBr = -1;
            for (int i = 0; i < adaptive.length(); i++) {
                JSONObject f = adaptive.optJSONObject(i);
                if (f == null) continue;
                String u = f.optString("url");
                String mime = f.optString("mimeType").toLowerCase(Locale.ENGLISH);
                if (u.isEmpty() || !mime.startsWith("audio/") || u.contains("source=yt_otf")) continue;
                int br = f.optInt("bitrate", 0);
                if (mime.contains("webm") || mime.contains("opus")) {
                    if (br > bestWebmBr) {
                        bestWebmBr = br;
                        bestWebmAudio = u;
    }
                    } else {
                    if (br > bestM4aBr) {
                        bestM4aBr = br;
                        bestM4aAudio = u;
    }
    }
    }
            String fallbackAudio = !bestWebmAudio.isEmpty() ? bestWebmAudio
                    : (!bestM4aAudio.isEmpty() ? bestM4aAudio : details.bestAudioUrl);
            if (fallbackAudio == null || fallbackAudio.isEmpty()) return false;
            if (!potParam.isEmpty() && !fallbackAudio.contains("&pot=")) fallbackAudio = fallbackAudio + potParam;
            if (!potParam.isEmpty() && !bestWebmAudio.isEmpty() && !bestWebmAudio.contains("&pot=")) bestWebmAudio = bestWebmAudio + potParam;
            if (!potParam.isEmpty() && !bestM4aAudio.isEmpty() && !bestM4aAudio.contains("&pot=")) bestM4aAudio = bestM4aAudio + potParam;
            if (details.bestAudioUrl == null || details.bestAudioUrl.isEmpty()) {
                details.bestAudioUrl = fallbackAudio;
    }

            Map<Integer, KaiTubeModels.StreamFormat> hdByH = new HashMap<>();
            Map<Integer, Long> scoreByH = new HashMap<>();
            for (int i = 0; i < adaptive.length(); i++) {
                JSONObject f = adaptive.optJSONObject(i);
                if (f == null) continue;
                String u = f.optString("url");
                String mime = f.optString("mimeType").toLowerCase(Locale.ENGLISH);
                if (u.isEmpty() || !mime.startsWith("video/")) continue;
                int h = f.optInt("height", 0);
                if (h <= 360 || h > 4320) continue;
                boolean isOtf = u.contains("source=yt_otf");
                int codecRank;
                if (mime.contains("vp9") || mime.contains("vp09") || mime.contains("webm")) {
                    codecRank = 3;
                } else if (mime.contains("avc1") || (mime.contains("mp4") && !mime.contains("av01"))) {
                    codecRank = 2;
                    } else {
                    codecRank = 1;
    }
                long rank = (isOtf ? 0L : 10_000_000_000L)
                        + (codecRank * 1_000_000_000L)
                        + Math.max(0L, f.optLong("bitrate", 0L));
                Long prev = scoreByH.get(h);
                if (prev != null && prev >= rank) continue;

                boolean isWebm = (codecRank == 3);
                KaiTubeModels.StreamFormat sf = new KaiTubeModels.StreamFormat();
                sf.height = h;
                sf.label = formatQualityLabel(h, f.optString("qualityLabel"));
                sf.url = (!potParam.isEmpty() && !u.contains("&pot=")) ? (u + potParam) : u;
                sf.audioUrl = (isWebm && !bestWebmAudio.isEmpty())
                        ? bestWebmAudio
                        : (!bestM4aAudio.isEmpty() ? bestM4aAudio : fallbackAudio);
                sf.ext = isWebm ? "webm" : "mp4";
                hdByH.put(h, sf);
                scoreByH.put(h, rank);
    }
            if (hdByH.isEmpty()) return false;
            for (KaiTubeModels.StreamFormat sf : hdByH.values()) {
                if (!hasHeight(details.formats, sf.height)) {
                    details.formats.add(sf);
    }
    }
            return true;
        } catch (Throwable ignored) {
            return false;
        } finally {
            if (resp != null) {
                try { resp.close(); } catch (Throwable ignored) {}
    }
    }
    }

    private static String extractM3uAttr(String line, String attr) {
        Matcher m = Pattern.compile(attr + "=\"([^\"]+)\"").matcher(line);
        return m.find() ? m.group(1) : null;
    }

    public static KaiTubeModels.StreamDetails getCachedStreamDetails(String videoUrl) {
        if (videoUrl == null || videoUrl.isEmpty()) return null;
        CacheEntry<KaiTubeModels.StreamDetails> cached = STREAM_CACHE.get(videoUrl);
        return (cached != null && cached.valid()) ? cached.data : null;
    }

/**
     * Temporarily pauses background viewport prefetch while an active video is loading/buffering
     * so 100% of mobile bandwidth goes to the tapped video. Auto-resumes after maxMs as a safety net.
 */
    public static void pausePrefetchForActiveLoad(long maxMs) {
        long until = System.currentTimeMillis() + Math.max(1000L, maxMs);
        if (until > prefetchPausedUntilMs) {
            prefetchPausedUntilMs = until;
    }
    }

    public static void resumePrefetchAfterActiveLoad() {
        prefetchPausedUntilMs = 0L;
    }

    public static boolean isPrefetchPaused() {
        return System.currentTimeMillis() < prefetchPausedUntilMs;
    }

    public static void prefetchViewport(final List<KaiTubeModels.VideoItem> items) {
        if (items == null || items.isEmpty() || isPrefetchPaused()) return;
        final List<String> urls = new ArrayList<>();
        for (KaiTubeModels.VideoItem v : items) {
            if (urls.size() >= 3) break;
            if (v == null || v.url == null || v.url.isEmpty() || v.isLive) continue;
            if (getCachedStreamDetails(v.url) != null) continue;
            synchronized (IN_FLIGHT_STREAMS) {
                if (IN_FLIGHT_STREAMS.containsKey(v.url)) continue;
    }
            urls.add(v.url);
    }
        for (final String u : urls) {
        PREFETCH_POOL.execute(new Runnable() {
                @Override
            public void run() {
                    if (isPrefetchPaused()) return;
                    prefetchVideoDetails(u);
    }
            });
    }
    }

    public static void prefetchVideoDetails(final String videoUrl) {
        if (videoUrl == null || videoUrl.isEmpty()) return;
        CacheEntry<KaiTubeModels.StreamDetails> cached = STREAM_CACHE.get(videoUrl);
        if (cached != null && cached.valid()) return;
        fetchVideoDetails(videoUrl, null);
    }

    private static void dispatchStreamSuccess(String videoUrl, KaiTubeModels.StreamDetails details) {
        List<Callback<KaiTubeModels.StreamDetails>> waiters;
            synchronized (IN_FLIGHT_STREAMS) {
            waiters = IN_FLIGHT_STREAMS.remove(videoUrl);
    }
        if (waiters != null) {
            for (Callback<KaiTubeModels.StreamDetails> w : waiters) {
                if (w != null) postSuccess(w, details);
    }
    }
    }

    private static void dispatchStreamError(String videoUrl, String err) {
        List<Callback<KaiTubeModels.StreamDetails>> waiters;
            synchronized (IN_FLIGHT_STREAMS) {
            waiters = IN_FLIGHT_STREAMS.remove(videoUrl);
    }
        if (waiters != null) {
            for (Callback<KaiTubeModels.StreamDetails> w : waiters) {
                if (w != null) postError(w, err);
    }
    }
    }

    public static void fetchVideoDetails(final String videoUrl,
                                                final Callback<KaiTubeModels.StreamDetails> cb) {
        CacheEntry<KaiTubeModels.StreamDetails> cached = STREAM_CACHE.get(videoUrl);
        if (cached != null && cached.valid()) {
            if (cb != null) postSuccess(cb, cached.data);
            return;
    }
            synchronized (IN_FLIGHT_STREAMS) {
            List<Callback<KaiTubeModels.StreamDetails>> existing = IN_FLIGHT_STREAMS.get(videoUrl);
            if (existing != null) {
                if (cb != null) existing.add(cb);
            return;
    }
            List<Callback<KaiTubeModels.StreamDetails>> list = new ArrayList<>();
            if (cb != null) list.add(cb);
            IN_FLIGHT_STREAMS.put(videoUrl, list);
    }
        POOL.execute(new Runnable() {
                @Override
            public void run() {
        try {
                    init();
                    StreamInfo info = StreamInfo.getInfo(ServiceList.YouTube, videoUrl);
                    KaiTubeModels.StreamDetails details = new KaiTubeModels.StreamDetails();
                    details.video.id = info.getId() != null ? info.getId() : videoUrl;
                    details.video.url = info.getUrl();
                    details.video.title = safe(info.getName());
                    details.video.channelName = safe(info.getUploaderName());
                    details.video.channelUrl = safe(info.getUploaderUrl());
                    details.video.channelAvatarUrl = bestImage(info.getUploaderAvatars());
                    if (!details.video.channelUrl.isEmpty() && !details.video.channelAvatarUrl.isEmpty()) {
                        AVATAR_CACHE.put(details.video.channelUrl, details.video.channelAvatarUrl);
    }
                    details.video.thumbnailUrl = bestImage(info.getThumbnails());
                    details.video.durationSec = info.getDuration();
                    details.video.viewCount = info.getViewCount();
                    details.video.uploadDate = safe(info.getTextualUploadDate());
        try {
                        if (info.getUploadDate() != null && info.getUploadDate().offsetDateTime() != null) {
                            java.time.OffsetDateTime odt = info.getUploadDate().offsetDateTime();
                            java.time.ZonedDateTime localZdt = odt.atZoneSameInstant(java.time.ZoneId.systemDefault());
                            java.time.format.DateTimeFormatter dtf = java.time.format.DateTimeFormatter.ofPattern(
                                    "MMM d, yyyy 'at' h:mm a", Locale.ENGLISH);
                            details.uploadDateExact = localZdt.format(dtf);
                            if (details.video.uploadDate.isEmpty() || details.video.uploadDate.matches("\\d{4}-\\d{2}-\\d{2}.*")) {
                                long days = Math.max(0L, java.time.Duration.between(odt, java.time.OffsetDateTime.now()).toDays());
                                if (days == 0L) details.video.uploadDate = "Today";
                                else if (days == 1L) details.video.uploadDate = "1 day ago";
                                else if (days < 7L) details.video.uploadDate = days + " days ago";
                                else if (days < 30L) details.video.uploadDate = (days / 7L) + (days / 7L == 1L ? " week ago" : " weeks ago");
                                else if (days < 365L) details.video.uploadDate = (days / 30L) + (days / 30L == 1L ? " month ago" : " months ago");
                                else details.video.uploadDate = (days / 365L) + (days / 365L == 1L ? " year ago" : " years ago");
    }
    }
        } catch (Throwable ignored) {
    }
                    details.video.isLive = info.getStreamType() == StreamType.LIVE_STREAM
                            || info.getStreamType() == StreamType.AUDIO_LIVE_STREAM;
                    details.description = info.getDescription() != null
                            ? safe(info.getDescription().content()) : "";
                    details.likeCount = info.getLikeCount();
                    details.subscriberCount = info.getUploaderSubscriberCount();
                    details.hlsUrl = safe(info.getHlsUrl());
                    details.dashUrl = safe(info.getDashMpdUrl());

                    Map<String, KaiTubeModels.AudioTrackInfo> trackMap = new HashMap<>();
                    KaiTubeModels.AudioTrackInfo defaultOriginal = null;
                    String bestWebmAudioUrl = "";
            int bestWebmBr = -1;
                    String bestM4aAudioUrl = "";
            int bestM4aBr = -1;
                    Map<String, KaiTubeModels.StreamFormat> audioQualMap = new HashMap<>();

                    for (AudioStream a : info.getAudioStreams()) {
                        if (a.getContent() == null || a.getContent().isEmpty()) continue;
                        boolean isOrig = (a.getAudioTrackType() == null
                                || a.getAudioTrackType() == AudioTrackType.ORIGINAL);
                        String lang = a.getAudioLocale() != null
                                ? a.getAudioLocale().getDisplayLanguage(Locale.ENGLISH) : "";
                        String trackName = safe(a.getAudioTrackName());
                        String label;
                        if (isOrig) {
                            label = lang.isEmpty() ? "Original" : ("Original (" + lang + ")");
                        } else if (!trackName.isEmpty()) {
                            label = trackName;
                        } else if (!lang.isEmpty()) {
                            label = lang;
                    } else {
                            label = "Dubbed";
    }

                        int br = Math.max(0, a.getAverageBitrate());
                        String suf = a.getFormat() != null ? a.getFormat().getSuffix().toLowerCase(Locale.ENGLISH) : "m4a";
                        boolean isM4a = "m4a".equals(suf) || "mp4".equals(suf);
                        boolean isWebmAudio = "webm".equals(suf) || "opus".equals(suf);
                        int score = br + (isM4a ? 1000 : 0);

                        if (isOrig) {
                            if (isWebmAudio && br > bestWebmBr) {
                        bestWebmBr = br;
                                bestWebmAudioUrl = a.getContent();
    }
                            if (isM4a && br > bestM4aBr) {
                        bestM4aBr = br;
                                bestM4aAudioUrl = a.getContent();
    }
                            int displayKbps = br > 0 ? br : (isM4a ? 128 : 160);
                            String fmtName = isM4a ? "M4A" : "WebM Opus";
                            String qKey = displayKbps + "_" + fmtName;
                            if (!audioQualMap.containsKey(qKey)) {
                                KaiTubeModels.StreamFormat afmt = new KaiTubeModels.StreamFormat();
                                afmt.height = displayKbps;
                                afmt.label = displayKbps + " kbps (" + fmtName + ")";
                                afmt.url = a.getContent();
                                afmt.ext = isM4a ? "m4a" : "webm";
                                afmt.audioOnly = true;
                                audioQualMap.put(qKey, afmt);
    }
    }

                        KaiTubeModels.AudioTrackInfo existing = trackMap.get(label);
                        if (existing == null || score > existing.bitrate) {
                            KaiTubeModels.AudioTrackInfo ati = new KaiTubeModels.AudioTrackInfo();
                            ati.label = label;
                            ati.language = lang;
                            ati.url = a.getContent();
                            ati.bitrate = score;
                            ati.isOriginal = isOrig;
                            trackMap.put(label, ati);
                            if (isOrig && (defaultOriginal == null || score > defaultOriginal.bitrate)) {
                                defaultOriginal = ati;
    }
    }
    }

                    details.audioFormats.addAll(audioQualMap.values());
                    Collections.sort(details.audioFormats, new Comparator<KaiTubeModels.StreamFormat>() {
                @Override
                        public int compare(KaiTubeModels.StreamFormat a, KaiTubeModels.StreamFormat b) {
                            return Integer.compare(b.height, a.height);
    }
            });

                    details.audioTracks.addAll(trackMap.values());
                    Collections.sort(details.audioTracks, new Comparator<KaiTubeModels.AudioTrackInfo>() {
                @Override
                        public int compare(KaiTubeModels.AudioTrackInfo a, KaiTubeModels.AudioTrackInfo b) {
                            if (a.isOriginal != b.isOriginal) return a.isOriginal ? -1 : 1;
                            return a.label.compareToIgnoreCase(b.label);
    }
            });

                    if (defaultOriginal != null) {
                        details.bestAudioUrl = defaultOriginal.url;
                        details.selectedAudioLabel = defaultOriginal.label;
                    } else if (!details.audioTracks.isEmpty()) {
                        details.bestAudioUrl = details.audioTracks.get(0).url;
                        details.selectedAudioLabel = details.audioTracks.get(0).label;
    }

                    Map<Integer, KaiTubeModels.StreamFormat> byHeight = new HashMap<>();
                    Map<Integer, Long> scoreByHeight = new HashMap<>();

                    // 1. Progressive muxed streams as initial fallback
                    for (VideoStream v : info.getVideoStreams()) {
                        String u = v.getContent();
                        if (u == null || u.isEmpty() || u.contains("source=yt_otf")) continue;
                        int h = parseHeight(v.getResolution());
                        KaiTubeModels.StreamFormat f = new KaiTubeModels.StreamFormat();
                        f.height = h;
                        f.label = formatQualityLabel(h, v.getResolution());
                        f.url = u;
                        f.audioUrl = "";
                        f.ext = v.getFormat() != null ? v.getFormat().getSuffix() : "mp4";
                        byHeight.put(h, f);
                        scoreByHeight.put(h, 0L);
    }

                    // 2. Adaptive video-only streams override progressive across all resolutions.
                    // Prefer WebM (VP9) first: MatroskaExtractor starts immediately on chunked SABR streams
                    // with C.LENGTH_UNSET without MP4 moov-atom seeks; avoid source=yt_otf streams!
                    if (!details.bestAudioUrl.isEmpty()) {
                        for (VideoStream v : info.getVideoOnlyStreams()) {
                        String u = v.getContent();
                            if (u == null || u.isEmpty()) continue;
                        int h = parseHeight(v.getResolution());
                            if (h < 240 || h > 4320) continue;
                            String suffix = v.getFormat() != null ? v.getFormat().getSuffix().toLowerCase(Locale.ENGLISH) : "mp4";
                            String codec = v.getCodec() != null ? v.getCodec().toLowerCase(Locale.ENGLISH) : "";
                            boolean isMp4 = "mp4".equals(suffix);
                            boolean isWebm = "webm".equals(suffix);
                            if (!isMp4 && !isWebm) continue;

                boolean isOtf = u.contains("source=yt_otf");
                int codecRank;
                            if (codec.startsWith("vp9") || codec.startsWith("vp09") || isWebm) {
                    codecRank = 3;
                            } else if (codec.startsWith("avc1") || (isMp4 && !codec.startsWith("av01"))) {
                    codecRank = 2;
                    } else {
                    codecRank = 1;
    }
                long rank = (isOtf ? 0L : 10_000_000_000L)
                        + (codecRank * 1_000_000_000L)
                                    + Math.max(0L, (long) v.getBitrate());
                            Long prev = scoreByHeight.get(h);
                if (prev != null && prev >= rank) continue;

                            String rawRes = safe(v.getResolution());
                        KaiTubeModels.StreamFormat f = new KaiTubeModels.StreamFormat();
                        f.height = h;
                            f.label = formatQualityLabel(h, rawRes);
                        f.url = u;
                            if (isWebm && !bestWebmAudioUrl.isEmpty()) {
                                f.audioUrl = bestWebmAudioUrl;
                            } else if (isMp4 && !bestM4aAudioUrl.isEmpty()) {
                                f.audioUrl = bestM4aAudioUrl;
                    } else {
                                f.audioUrl = details.bestAudioUrl;
    }
                            f.ext = suffix;
                        byHeight.put(h, f);
                            scoreByHeight.put(h, rank);
    }
    }
                    details.formats.addAll(byHeight.values());

                    // Kids / Cartoon HD unlock: if primary extraction only returned <=360p (e.g. Made-for-Kids restriction),
                    // fetch adaptive HD streams (480p-4K) via IOS / ANDROID_VR InnerTube client. Normal HD videos skip this in 0ms!
                    int maxExtractedH = 0;
                    for (KaiTubeModels.StreamFormat sf : details.formats) {
                        if (!sf.audioOnly && sf.height > maxExtractedH) maxExtractedH = sf.height;
    }
                    if (!details.video.isLive && maxExtractedH <= 360 && details.video.id != null && !details.video.id.isEmpty()) {
                        enrichLowResAdaptiveFormats(details, details.video.id);
    }

                    Collections.sort(details.formats, new Comparator<KaiTubeModels.StreamFormat>() {
                @Override
                        public int compare(KaiTubeModels.StreamFormat a, KaiTubeModels.StreamFormat b) {
                            return Integer.compare(b.height, a.height);
    }
            });

                    if (!details.bestAudioUrl.isEmpty()) {
                        KaiTubeModels.StreamFormat af = new KaiTubeModels.StreamFormat();
                        af.label = "Audio only";
                        af.url = details.bestAudioUrl;
                        af.audioOnly = true;
                        af.ext = "m4a";
                        details.formats.add(af);
    }

                    for (SubtitlesStream sub : info.getSubtitles()) {
                        if (sub.getContent() == null || sub.getContent().isEmpty()) continue;
                        KaiTubeModels.SubtitleTrack st = new KaiTubeModels.SubtitleTrack();
                        st.language = safe(sub.getDisplayLanguageName());
                        st.url = sub.getContent();
                        details.subtitles.add(st);
    }

                    for (StreamSegment seg : info.getStreamSegments()) {
                        KaiTubeModels.ChapterItem ch = new KaiTubeModels.ChapterItem();
                        ch.title = safe(seg.getTitle());
                        ch.startSec = seg.getStartTimeSeconds();
                        details.chapters.add(ch);
    }

                    for (InfoItem rel : info.getRelatedItems()) {
                        if (rel instanceof StreamInfoItem) {
                            StreamInfoItem s = (StreamInfoItem) rel;
                            if (!isShort(s) && !isLiveItem(s)) {
                                details.related.add(fromStreamItem(s));
    }
    }
    }

                    KaiTubeModels.FeedPage relPage = new KaiTubeModels.FeedPage();
                    relPage.query = details.video.title;
                    relPage.chip = "Related";
                    relPage.allowLive = false;
                    relPage.fallbackStep = 0;
                    details.relatedPage = relPage;

                    STREAM_CACHE.put(videoUrl, new CacheEntry<>(details, STREAM_CACHE_TTL_MS));
                    dispatchStreamSuccess(videoUrl, details);
                } catch (final Throwable t) {
                    // Layer 2: Fresh visitorData + ANDROID_VR / TV_EMBEDDED / IOS InnerTube
        try {
                        KaiTubeModels.StreamDetails fallback = fetchViaInnerTubeFallbackSync(videoUrl);
                        if (fallback != null && (!fallback.formats.isEmpty() || !fallback.hlsUrl.isEmpty())) {
                            STREAM_CACHE.put(videoUrl, new CacheEntry<>(fallback, STREAM_CACHE_TTL_MS));
                            dispatchStreamSuccess(videoUrl, fallback);
            return;
    }
        } catch (Throwable ignored) {
    }
                    // Layer 3: Different-IP rescue via public Invidious / Piped APIs when mobile IP is temporarily blocked
        try {
                        KaiTubeModels.StreamDetails rescue = fetchViaPublicApiRescueSync(videoUrl);
                        if (rescue != null && (!rescue.formats.isEmpty() || !rescue.hlsUrl.isEmpty())) {
                            STREAM_CACHE.put(videoUrl, new CacheEntry<>(rescue, STREAM_CACHE_TTL_MS));
                            dispatchStreamSuccess(videoUrl, rescue);
            return;
    }
        } catch (Throwable ignored) {
    }
                    dispatchStreamError(videoUrl, readableError(t));
    }
    }
            });
    }

/**
     * Direct InnerTube player fallback using ANDROID_VR and TVHTML5_SIMPLY_EMBEDDED_PLAYER clients,
     * which bypass YouTube's anonymous web watch / bot-check block on carrier mobile IPs.
 */
    private static KaiTubeModels.StreamDetails fetchViaInnerTubeFallbackSync(String videoUrl) throws Exception {
                    String videoId = extractId(videoUrl);
            if (videoId == null || videoId.isEmpty()) return null;
        return resolveViaFlowClientLadderSync(videoId, true);
    }

/**
     * Flow-grade Multi-Client Direct Stream Ladder + Auto visitorData Re-Roll (PlayerWallReroll):
     * 1. VISIONOS 1.02 (Flow's #1 token-free, n-cipher-free direct adaptive client)
     * 2. VISIONOS 1.06 (Flow's newer visionOS backup)
     * 3. ANDROID_VR 1.65.10 / 1.61.48 / 1.43.32 (Flow's multi-build VR ladder)
     * 4. TVHTML5_SIMPLY 1.1 (PS4 LeanbackShell) & TVHTML5_SIMPLY_EMBEDDED_PLAYER 2.0
     * 5. IOS 20.10.4
     * On any BOT_WALL / LOGIN_REQUIRED response, automatically clears cachedVisitorData,
     * mints a fresh visitorData via visitor_id / sw.js_data, and re-rolls once cleanly.
 */
    private static KaiTubeModels.StreamDetails resolveViaFlowClientLadderSync(String videoId, boolean forceFreshVisitor) {
            if (videoId == null || videoId.isEmpty()) return null;
            OkHttpClient client = getDownloader().getClient();
            MediaType jsonType = MediaType.parse("application/json; charset=utf-8");

        String visitorData = forceFreshVisitor ? "" : cachedVisitorData;
        if (visitorData == null || visitorData.isEmpty()) {
            visitorData = fetchFreshVisitorData(client, jsonType);
            if (!visitorData.isEmpty()) cachedVisitorData = visitorData;
    }

        // Exact Flow client ladder: {clientName, clientVersion, userAgent, clientId, osName, osVersion, deviceMake, deviceModel, sdkOrPlatform}
        final String[][] ladder = {
                {"VISIONOS", "1.02",
                        "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15",
                        "101", "visionOS", "26.5.23O471", "Apple", "RealityDevice17,1", ""},
                {"VISIONOS", "1.06",
                        "com.google.visionosyoutube/1.06 (RealityDevice14,1; U; CPU visionOS 27_2 like Mac OS X; en_US) gzip",
                        "101", "visionOS", "27.2", "Apple", "RealityDevice14,1", ""},
                {"ANDROID_VR", "1.65.10",
                        "com.google.android.apps.youtube.vr.oculus/1.65.10 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
                        "28", "Android", "12L", "Oculus", "Quest 3", "32"},
                {"ANDROID_VR", "1.61.48",
                        "com.google.android.apps.youtube.vr.oculus/1.61.48 (Linux; U; Android 12; en_US; Quest 3; Build/SQ3A.220605.009.A1; Cronet/132.0.6808.3)",
                        "28", "Android", "12", "Oculus", "Quest 3", "32"},
                {"ANDROID_VR", "1.43.32",
                        "com.google.android.apps.youtube.vr.oculus/1.43.32 (Linux; U; Android 12; en_US; Quest 3; Build/SQ3A.220605.009.A1; Cronet/107.0.5284.2)",
                        "28", "Android", "12", "Oculus", "Quest 3", "32"},
                {"TVHTML5_SIMPLY", "1.1",
                        "Mozilla/5.0 (PS4; Leanback Shell) Gecko/20100101 Firefox/65.0 LeanbackShell/01.00.01.75 Sony PS4/ (PS4, , no, CH)",
                        "75", "PlayStation 4", "", "Sony", "PS4", "GAME_CONSOLE"},
                {"TVHTML5_SIMPLY_EMBEDDED_PLAYER", "2.0",
                        "Mozilla/5.0 (ChromiumStylePlatform) Cobalt/Version",
                        "85", "", "", "", "", "EMBED"},
                {"IOS", "20.10.4",
                        "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)",
                        "5", "iOS", "18.3.2", "Apple", "iPhone16,2", ""}
    };

        boolean rerolledVisitor = forceFreshVisitor;
        boolean sawBotWall = false;

        for (int pass = 0; pass < 2; pass++) {
            int maxClients = (pass == 0) ? ladder.length : 3; // Pass 1 re-rolls top 3 fast clients with fresh visitorData
            for (int cIdx = 0; cIdx < maxClients; cIdx++) {
                String[] cfg = ladder[cIdx];
        Response resp = null;
        try {
            JSONObject clientObj = new JSONObject();
                    clientObj.put("clientName", cfg[0]);
                    clientObj.put("clientVersion", cfg[1]);
                clientObj.put("hl", "en");
                clientObj.put("gl", "IN");
                    if (!cfg[4].isEmpty()) clientObj.put("osName", cfg[4]);
                    if (!cfg[5].isEmpty()) clientObj.put("osVersion", cfg[5]);
                    if (!cfg[6].isEmpty()) clientObj.put("deviceMake", cfg[6]);
                    if (!cfg[7].isEmpty()) clientObj.put("deviceModel", cfg[7]);
                    if ("32".equals(cfg[8])) {
                        clientObj.put("androidSdkVersion", 32);
                    } else if ("GAME_CONSOLE".equals(cfg[8])) {
                        clientObj.put("platform", "GAME_CONSOLE");
    }
                    if (visitorData != null && !visitorData.isEmpty()) {
                        clientObj.put("visitorData", visitorData);
    }

            JSONObject contextObj = new JSONObject();
            contextObj.put("client", clientObj);
                    if ("EMBED".equals(cfg[8])) {
                        JSONObject tp = new JSONObject();
                        tp.put("embedUrl", "https://www.youtube.com/");
                        contextObj.put("thirdParty", tp);
    }

            JSONObject payload = new JSONObject();
            payload.put("videoId", videoId);
            payload.put("context", contextObj);
            payload.put("contentCheckOk", true);
            payload.put("racyCheckOk", true);

            Request.Builder rb = new Request.Builder()
                    .url("https://www.youtube.com/youtubei/v1/player?prettyPrint=false")
                    .post(RequestBody.create(payload.toString(), jsonType))
                            .header("User-Agent", cfg[2])
                            .header("Content-Type", "application/json")
                            .header("X-YouTube-Client-Name", cfg[3])
                            .header("X-YouTube-Client-Version", cfg[1])
                            .header("Origin", "https://www.youtube.com");
                    if (visitorData != null && !visitorData.isEmpty()) {
                        rb.header("X-Goog-Visitor-Id", visitorData);
    }

                    resp = client.newCall(rb.build()).execute();
                    if (!resp.isSuccessful() || resp.body() == null) {
            resp.close();
            resp = null;
                            continue;
    }
                    String body = resp.body().string();
            resp.close();
            resp = null;

                    JSONObject rootJson = new JSONObject(body);
                    JSONObject playability = rootJson.optJSONObject("playabilityStatus");
                    String status = playability != null ? playability.optString("status", "") : "";
                    if (!"OK".equalsIgnoreCase(status)) {
                        String reason = playability != null ? playability.optString("reason", "") : "";
                        String low = reason.toLowerCase(Locale.ENGLISH);
                        if ("LOGIN_REQUIRED".equalsIgnoreCase(status)
                                || low.contains("not a bot")
                                || low.contains("confirm you")
                                || low.contains("try again later")) {
                            sawBotWall = true;
    }
                            continue;
    }

                    KaiTubeModels.StreamDetails details = parseInnerTubePlayerResponse(rootJson, videoId);
                    if (details != null && (!details.formats.isEmpty()
                            || !details.bestAudioUrl.isEmpty()
                            || !details.hlsUrl.isEmpty())) {
                        return details;
    }
        } catch (Throwable ignored) {
            if (resp != null) {
                        try { resp.close(); } catch (Throwable ignored2) {}
    }
    }
    }

            // Flow PlayerWallReroll: if a bot wall was seen and we haven't re-rolled visitorData yet, mint fresh identity & retry
            if (sawBotWall && !rerolledVisitor) {
                rerolledVisitor = true;
                cachedVisitorData = "";
                String fresh = fetchFreshVisitorData(client, jsonType);
                if (fresh != null && !fresh.isEmpty() && !fresh.equals(visitorData)) {
                    visitorData = fresh;
                    cachedVisitorData = fresh;
                            continue;
    }
    }
            break;
    }
                    return null;
    }

    private static KaiTubeModels.StreamDetails parseInnerTubePlayerResponse(JSONObject rootJson, String videoId) {
        if (rootJson == null) return null;
        JSONObject streaming = rootJson.optJSONObject("streamingData");
        if (streaming == null) return null;

                    KaiTubeModels.StreamDetails details = new KaiTubeModels.StreamDetails();
        JSONObject vd = rootJson.optJSONObject("videoDetails");
        details.video.id = videoId;
        details.video.url = "https://www.youtube.com/watch?v=" + videoId;
        if (vd != null) {
            details.video.title = safe(vd.optString("title", ""));
            details.video.channelName = safe(vd.optString("author", ""));
            String chId = vd.optString("channelId", "");
            if (!chId.isEmpty()) details.video.channelUrl = "https://www.youtube.com/channel/" + chId;
            details.video.durationSec = vd.optLong("lengthSeconds", 0L);
            details.video.viewCount = vd.optLong("viewCount", 0L);
            details.video.isLive = vd.optBoolean("isLiveContent", false) && details.video.durationSec <= 0L;
            details.description = safe(vd.optString("shortDescription", ""));
            details.video.thumbnailUrl = "https://i.ytimg.com/vi/" + videoId + "/hqdefault.jpg";
    }
        details.hlsUrl = safe(streaming.optString("hlsManifestUrl", ""));

            String bestWebmAudio = "";
            int bestWebmBr = -1;
            String bestM4aAudio = "";
            int bestM4aBr = -1;

        JSONArray adaptive = streaming.optJSONArray("adaptiveFormats");
        if (adaptive != null) {
            for (int i = 0; i < adaptive.length(); i++) {
                JSONObject f = adaptive.optJSONObject(i);
                if (f == null) continue;
                String u = f.optString("url", "");
                String mime = f.optString("mimeType", "").toLowerCase(Locale.ENGLISH);
                if (u.isEmpty() || !mime.startsWith("audio/") || u.contains("source=yt_otf")) continue;
                int br = f.optInt("bitrate", 0);
                JSONObject at = f.optJSONObject("audioTrack");
                boolean isOriginal = (at == null) || at.optBoolean("audioIsDefault", false);
                int effectiveBr = br + (isOriginal ? 1000000 : 0);
                if (mime.contains("webm") || mime.contains("opus")) {
                    if (effectiveBr > bestWebmBr) {
                        bestWebmBr = effectiveBr;
                        bestWebmAudio = u;
    }
                    } else {
                    if (effectiveBr > bestM4aBr) {
                        bestM4aBr = effectiveBr;
                        bestM4aAudio = u;
    }
    }
    }
    }
        String bestAudio = !bestWebmAudio.isEmpty() ? bestWebmAudio : bestM4aAudio;
        details.bestAudioUrl = bestAudio;

        Map<Integer, KaiTubeModels.StreamFormat> byH = new HashMap<>();
            Map<Integer, Long> scoreByH = new HashMap<>();
        JSONArray prog = streaming.optJSONArray("formats");
        if (prog != null) {
            for (int i = 0; i < prog.length(); i++) {
                JSONObject f = prog.optJSONObject(i);
                if (f == null) continue;
                String u = f.optString("url", "");
                if (u.isEmpty() || u.contains("source=yt_otf")) continue;
                int h = f.optInt("height", 360);
                KaiTubeModels.StreamFormat sf = new KaiTubeModels.StreamFormat();
                sf.height = h;
                sf.label = formatQualityLabel(h, f.optString("qualityLabel", ""));
                sf.url = u;
                sf.audioUrl = "";
                sf.ext = "mp4";
                byH.put(h, sf);
                scoreByH.put(h, 0L);
    }
    }
        if (adaptive != null && !bestAudio.isEmpty()) {
            for (int i = 0; i < adaptive.length(); i++) {
                JSONObject f = adaptive.optJSONObject(i);
                if (f == null) continue;
                String u = f.optString("url", "");
                String mime = f.optString("mimeType", "").toLowerCase(Locale.ENGLISH);
                if (u.isEmpty() || !mime.startsWith("video/")) continue;
                int h = f.optInt("height", 0);
                            if (h < 240 || h > 4320) continue;
                boolean isOtf = u.contains("source=yt_otf");
                int codecRank;
                if (mime.contains("vp9") || mime.contains("vp09") || mime.contains("webm")) {
                    codecRank = 3;
                } else if (mime.contains("avc1") || (mime.contains("mp4") && !mime.contains("av01"))) {
                    codecRank = 2;
                    } else {
                    codecRank = 1;
    }
                long rank = (isOtf ? 0L : 10_000_000_000L)
                        + (codecRank * 1_000_000_000L)
                        + Math.max(0L, f.optLong("bitrate", 0L));
                Long prev = scoreByH.get(h);
                if (prev != null && prev >= rank) continue;
                boolean isWebm = (codecRank == 3);
                KaiTubeModels.StreamFormat sf = new KaiTubeModels.StreamFormat();
                sf.height = h;
                sf.label = formatQualityLabel(h, f.optString("qualityLabel", ""));
                sf.url = u;
                sf.audioUrl = (isWebm && !bestWebmAudio.isEmpty())
                        ? bestWebmAudio
                        : (!bestM4aAudio.isEmpty() ? bestM4aAudio : bestAudio);
                sf.ext = isWebm ? "webm" : "mp4";
                byH.put(h, sf);
                scoreByH.put(h, rank);
    }
    }
        details.formats.addAll(byH.values());
                    Collections.sort(details.formats, new Comparator<KaiTubeModels.StreamFormat>() {
                @Override
                        public int compare(KaiTubeModels.StreamFormat a, KaiTubeModels.StreamFormat b) {
                            return Integer.compare(b.height, a.height);
    }
            });
                        return details;
    }

/**
     * Flow's exact VisitorDataMint:
     * 1. POST /youtubei/v1/visitor_id (context-only, no visitorData sent, VISIONOS context)
     * 2. Fallback: GET https://music.youtube.com/sw.js_data and extract Cg[ts]... visitorData
 */
    private static String fetchFreshVisitorData(OkHttpClient client, MediaType jsonType) {
        // Attempt 1: /youtubei/v1/visitor_id
        try {
            JSONObject c = new JSONObject();
            c.put("clientName", "VISIONOS");
            c.put("clientVersion", "1.02");
            c.put("hl", "en");
            c.put("gl", "IN");
            c.put("osName", "visionOS");
            c.put("osVersion", "26.5.23O471");
            c.put("deviceMake", "Apple");
            c.put("deviceModel", "RealityDevice17,1");
            JSONObject ctx = new JSONObject();
            ctx.put("client", c);
            JSONObject body = new JSONObject();
            body.put("context", ctx);
            Request req = new Request.Builder()
                    .url("https://www.youtube.com/youtubei/v1/visitor_id?prettyPrint=false")
                    .post(RequestBody.create(body.toString(), jsonType))
                    .header("User-Agent", "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15")
                    .header("X-YouTube-Client-Name", "101")
                    .header("X-YouTube-Client-Version", "1.02")
                    .header("Origin", "https://www.youtube.com")
                    .build();
            Response resp = client.newCall(req).execute();
        try {
                if (resp.isSuccessful() && resp.body() != null) {
                    JSONObject j = new JSONObject(resp.body().string());
                    JSONObject rc = j.optJSONObject("responseContext");
                    if (rc != null) {
                        String vd = rc.optString("visitorData", "");
                        if (vd.startsWith("Cgt") || vd.startsWith("Cgs")) return vd;
    }
    }
        } finally {
            resp.close();
    }
        } catch (Throwable ignored) {
    }

        // Attempt 2 (Flow sw.js_data fallback): GET https://music.youtube.com/sw.js_data
        try {
            Request swReq = new Request.Builder()
                    .url("https://music.youtube.com/sw.js_data")
                    .header("User-Agent", "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15")
                    .build();
            Response swResp = client.newCall(swReq).execute();
        try {
                if (swResp.isSuccessful() && swResp.body() != null) {
                    String raw = swResp.body().string();
                    java.util.regex.Matcher m = java.util.regex.Pattern.compile("(Cg[ts][A-Za-z0-9_%=-]{8,})").matcher(raw);
                    if (m.find()) {
                        return m.group(1);
    }
    }
        } finally {
                swResp.close();
    }
        } catch (Throwable ignored) {
    }
        return "";
    }

/**
     * Layer 3 Different-IP Rescue: queries public Invidious / Piped API mirrors so playback
     * keeps working even if the user's mobile carrier IP is temporarily rate-limited by YouTube.
 */
    private static KaiTubeModels.StreamDetails fetchViaPublicApiRescueSync(String videoUrl) {
                    String videoId = extractId(videoUrl);
            if (videoId == null || videoId.isEmpty()) return null;
            OkHttpClient client = getDownloader().getClient();

        // Try Invidious API mirrors first
        String[] invidiousHosts = {
                "https://inv.nadeko.net",
                "https://invidious.nerdvpn.de",
                "https://yewtu.be"
    };
        for (String host : invidiousHosts) {
        Response resp = null;
        try {
            Request req = new Request.Builder()
                        .url(host + "/api/v1/videos/" + videoId)
                        .header("Accept", "application/json")
                    .build();
            resp = client.newCall(req).execute();
                if (!resp.isSuccessful() || resp.body() == null) continue;
                    JSONObject j = new JSONObject(resp.body().string());
                    KaiTubeModels.StreamDetails details = new KaiTubeModels.StreamDetails();
        details.video.id = videoId;
        details.video.url = "https://www.youtube.com/watch?v=" + videoId;
                details.video.title = j.optString("title", "");
                details.video.channelName = j.optString("author", "");
                String chId = j.optString("authorId", "");
            if (!chId.isEmpty()) details.video.channelUrl = "https://www.youtube.com/channel/" + chId;
                details.video.durationSec = j.optLong("lengthSeconds", 0L);
                details.video.viewCount = j.optLong("viewCount", 0L);
            details.video.thumbnailUrl = "https://i.ytimg.com/vi/" + videoId + "/hqdefault.jpg";
                details.description = j.optString("description", "");
                details.likeCount = j.optLong("likeCount", 0L);
                details.hlsUrl = j.optString("hlsUrl", "");

                JSONArray adaptive = j.optJSONArray("adaptiveFormats");
        if (adaptive != null) {
                    int bestBr = -1;
            for (int i = 0; i < adaptive.length(); i++) {
                JSONObject f = adaptive.optJSONObject(i);
                if (f == null) continue;
                        String type = f.optString("type", "");
                String u = f.optString("url", "");
                        if (u.isEmpty() || !type.startsWith("audio/")) continue;
                int br = f.optInt("bitrate", 0);
                        if (br > bestBr) {
                            bestBr = br;
                            details.bestAudioUrl = u;
    }
    }
                    if (!details.bestAudioUrl.isEmpty()) {
                            KaiTubeModels.AudioTrackInfo ati = new KaiTubeModels.AudioTrackInfo();
                        ati.label = "Original";
                        ati.url = details.bestAudioUrl;
                        ati.isOriginal = true;
                        details.audioTracks.add(ati);
                        details.selectedAudioLabel = "Original";
    }
        Map<Integer, KaiTubeModels.StreamFormat> byH = new HashMap<>();
            for (int i = 0; i < adaptive.length(); i++) {
                JSONObject f = adaptive.optJSONObject(i);
                if (f == null) continue;
                        String type = f.optString("type", "");
                String u = f.optString("url", "");
                        if (u.isEmpty() || !type.startsWith("video/") || details.bestAudioUrl.isEmpty()) continue;
                        String qLbl = f.optString("qualityLabel", "");
                        int h = parseHeight(qLbl);
                            if (h < 240 || h > 4320) continue;
                        if (!byH.containsKey(h)) {
                KaiTubeModels.StreamFormat sf = new KaiTubeModels.StreamFormat();
                sf.height = h;
                            sf.label = formatQualityLabel(h, qLbl);
                sf.url = u;
                            sf.audioUrl = details.bestAudioUrl;
                            sf.ext = type.contains("webm") ? "webm" : "mp4";
                byH.put(h, sf);
    }
    }
        details.formats.addAll(byH.values());
    }

                JSONArray fmtStreams = j.optJSONArray("formatStreams");
                if (fmtStreams != null) {
                    for (int i = 0; i < fmtStreams.length(); i++) {
                        JSONObject f = fmtStreams.optJSONObject(i);
                if (f == null) continue;
                String u = f.optString("url", "");
                        if (u.isEmpty()) continue;
                        String qLbl = f.optString("qualityLabel", "360p");
                        int h = parseHeight(qLbl);
                        if (!hasHeight(details.formats, h)) {
                KaiTubeModels.StreamFormat sf = new KaiTubeModels.StreamFormat();
                sf.height = h;
                            sf.label = formatQualityLabel(h, qLbl);
                sf.url = u;
                sf.audioUrl = "";
                sf.ext = "mp4";
                    details.formats.add(sf);
    }
    }
    }

                    Collections.sort(details.formats, new Comparator<KaiTubeModels.StreamFormat>() {
                @Override
                        public int compare(KaiTubeModels.StreamFormat a, KaiTubeModels.StreamFormat b) {
                            return Integer.compare(b.height, a.height);
    }
            });
                    if (!details.bestAudioUrl.isEmpty()) {
                        KaiTubeModels.StreamFormat af = new KaiTubeModels.StreamFormat();
                        af.label = "Audio only";
                        af.url = details.bestAudioUrl;
                        af.audioOnly = true;
                        af.ext = "m4a";
                        details.formats.add(af);
    }

                    KaiTubeModels.FeedPage relPage = new KaiTubeModels.FeedPage();
                    relPage.query = details.video.title;
                    relPage.chip = "Related";
                    relPage.allowLive = false;
                    details.relatedPage = relPage;

                if (!details.formats.isEmpty() || !details.hlsUrl.isEmpty()) {
                        return details;
    }
        } catch (Throwable ignored) {
        } finally {
                if (resp != null) resp.close();
    }
    }

        // Try Piped API mirrors as secondary different-IP rescue
        String[] pipedHosts = {
                "https://pipedapi.kavin.rocks",
                "https://pipedapi.adminforge.de"
    };
        for (String host : pipedHosts) {
        Response resp = null;
        try {
            Request req = new Request.Builder()
                        .url(host + "/streams/" + videoId)
                        .header("Accept", "application/json")
                    .build();
            resp = client.newCall(req).execute();
                if (!resp.isSuccessful() || resp.body() == null) continue;
                    JSONObject j = new JSONObject(resp.body().string());
                    KaiTubeModels.StreamDetails details = new KaiTubeModels.StreamDetails();
        details.video.id = videoId;
        details.video.url = "https://www.youtube.com/watch?v=" + videoId;
                details.video.title = j.optString("title", "");
                details.video.channelName = j.optString("uploader", "");
                details.video.channelUrl = "https://www.youtube.com" + j.optString("uploaderUrl", "");
                details.video.channelAvatarUrl = j.optString("uploaderAvatar", "");
                details.video.durationSec = j.optLong("duration", 0L);
                details.video.viewCount = j.optLong("views", 0L);
                details.video.thumbnailUrl = j.optString("thumbnailUrl",
                        "https://i.ytimg.com/vi/" + videoId + "/hqdefault.jpg");
                details.description = j.optString("description", "");
                details.likeCount = j.optLong("likes", 0L);
                details.hlsUrl = j.optString("hls", "");

                JSONArray audios = j.optJSONArray("audioStreams");
                if (audios != null && audios.length() > 0) {
                    int bestBr = -1;
                    for (int i = 0; i < audios.length(); i++) {
                        JSONObject a = audios.optJSONObject(i);
                        if (a == null) continue;
                        String u = a.optString("url", "");
                        int br = a.optInt("bitrate", 0);
                        if (!u.isEmpty() && br > bestBr) {
                            bestBr = br;
                            details.bestAudioUrl = u;
    }
    }
    }
                JSONArray videos = j.optJSONArray("videoStreams");
                if (videos != null) {
        Map<Integer, KaiTubeModels.StreamFormat> byH = new HashMap<>();
                    for (int i = 0; i < videos.length(); i++) {
                        JSONObject v = videos.optJSONObject(i);
                        if (v == null) continue;
                        String u = v.optString("url", "");
                        if (u.isEmpty()) continue;
                        String q = v.optString("quality", "");
                        int h = parseHeight(q);
                            if (h < 240 || h > 4320) continue;
                        boolean vo = v.optBoolean("videoOnly", true);
                        if (vo && details.bestAudioUrl.isEmpty()) continue;
                        if (!byH.containsKey(h)) {
                KaiTubeModels.StreamFormat sf = new KaiTubeModels.StreamFormat();
                sf.height = h;
                            sf.label = formatQualityLabel(h, q);
                sf.url = u;
                            sf.audioUrl = vo ? details.bestAudioUrl : "";
                            sf.ext = v.optString("format", "mp4").toLowerCase(Locale.ENGLISH);
                byH.put(h, sf);
    }
    }
        details.formats.addAll(byH.values());
    }
                    Collections.sort(details.formats, new Comparator<KaiTubeModels.StreamFormat>() {
                @Override
                        public int compare(KaiTubeModels.StreamFormat a, KaiTubeModels.StreamFormat b) {
                            return Integer.compare(b.height, a.height);
    }
            });
                    if (!details.bestAudioUrl.isEmpty()) {
                        KaiTubeModels.StreamFormat af = new KaiTubeModels.StreamFormat();
                        af.label = "Audio only";
                        af.url = details.bestAudioUrl;
                        af.audioOnly = true;
                        af.ext = "m4a";
                        details.formats.add(af);
    }
                    KaiTubeModels.FeedPage relPage = new KaiTubeModels.FeedPage();
                    relPage.query = details.video.title;
                    relPage.chip = "Related";
                    relPage.allowLive = false;
                    details.relatedPage = relPage;

                if (!details.formats.isEmpty() || !details.hlsUrl.isEmpty()) {
                        return details;
    }
        } catch (Throwable ignored) {
        } finally {
                if (resp != null) resp.close();
    }
    }
                    return null;
    }

    private static String formatQualityLabel(int h, String rawRes) {
        boolean is60 = rawRes != null && rawRes.toLowerCase(Locale.ENGLISH).contains("p60");
        String fps = is60 ? "60" : "";
        if (h >= 2160) return h + "p" + fps + " (4K)";
        if (h >= 1440) return h + "p" + fps + " (2K)";
        if (h > 0) return h + "p" + fps;
        return safe(rawRes);
    }

    public static void fetchMoreRelated(final KaiTubeModels.FeedPage current,
                                        final String channelName,
                                     final Set<String> seenIds,
                                     final Callback<KaiTubeModels.FeedPage> cb) {
        POOL.execute(new Runnable() {
                @Override
            public void run() {
        try {
                    init();
                    KaiTubeModels.FeedPage out = new KaiTubeModels.FeedPage();
                    out.query = current.query;
                    out.chip = "Related";
                    out.allowLive = false;
                    out.fallbackStep = current.fallbackStep;

                        if (current.nextPage instanceof Page && current.query != null && !current.query.isEmpty()) {
                        SearchQueryHandler qh = ServiceList.YouTube.getSearchQHFactory().fromQuery(current.query);
                        ListExtractor.InfoItemsPage<InfoItem> more =
                                SearchInfo.getMoreItems(ServiceList.YouTube, qh, (Page) current.nextPage);
                        collectStreams(more.getItems(), false, seenIds, out.items);
                        out.nextPage = more.getNextPage();
    }

                    if (out.items.size() < 4) {
                        String q = (current.fallbackStep == 0 && current.query != null && !current.query.isEmpty())
                                ? current.query
                                : (channelName != null && !channelName.isEmpty() && current.fallbackStep == 1
                                        ? channelName + " videos"
                                        : DIVERSE_ALL_TOPICS[current.fallbackStep % DIVERSE_ALL_TOPICS.length]);
                        KaiTubeModels.FeedPage next = runSearchPageSync(q, "Related", false, current.fallbackStep + 1);
                        for (KaiTubeModels.VideoItem v : next.items) {
                            if (seenIds == null || !seenIds.contains(v.id)) {
                                out.items.add(v);
    }
    }
                        out.query = next.query;
                        out.nextPage = next.nextPage;
                        out.fallbackStep = current.fallbackStep + 1;
    }
                    postSuccess(cb, out);
                } catch (final Throwable t) {
                    postError(cb, readableError(t));
    }
    }
            });
    }

/**
     * Paginated comments loader (full comment pages with Load More).
 */
    public static void fetchCommentsPaged(final String videoUrl,
                                          final Callback<KaiTubeModels.CommentPage> cb) {
        POOL.execute(new Runnable() {
                @Override
            public void run() {
        try {
                    init();
                    CommentsInfo info = CommentsInfo.getInfo(ServiceList.YouTube, videoUrl);
                    KaiTubeModels.CommentPage page = new KaiTubeModels.CommentPage();
                    page.videoUrl = videoUrl;
        page.nextPage = info.getNextPage();
                    for (CommentsInfoItem c : info.getRelatedItems()) {
                        page.items.add(fromCommentItem(c));
    }
                    page.totalLoaded = page.items.size();
                    postSuccess(cb, page);
                } catch (final Throwable t) {
                    postError(cb, readableError(t));
    }
    }
            });
    }

    public static void fetchMoreComments(final KaiTubeModels.CommentPage current,
                                          final Callback<KaiTubeModels.CommentPage> cb) {
        POOL.execute(new Runnable() {
                @Override
            public void run() {
        try {
                    init();
                    KaiTubeModels.CommentPage out = new KaiTubeModels.CommentPage();
                    out.videoUrl = current.videoUrl;
                    if (current.nextPage instanceof Page) {
                        ListExtractor.InfoItemsPage<CommentsInfoItem> more =
                                CommentsInfo.getMoreItems(ServiceList.YouTube, current.videoUrl, (Page) current.nextPage);
                        for (CommentsInfoItem c : more.getItems()) {
                            out.items.add(fromCommentItem(c));
    }
                        out.nextPage = more.getNextPage();
    }
                    postSuccess(cb, out);
                } catch (final Throwable t) {
                    postError(cb, readableError(t));
    }
    }
            });
    }


    public static void fetchCommentReplies(final String videoUrl, final Object repliesPage,
                                           final Callback<List<KaiTubeModels.CommentItem>> cb) {
        POOL.execute(new Runnable() {
                @Override
            public void run() {
        try {
                    init();
                    List<KaiTubeModels.CommentItem> out = new ArrayList<>();
                    if (repliesPage instanceof Page) {
                        ListExtractor.InfoItemsPage<CommentsInfoItem> more =
                                CommentsInfo.getMoreItems(ServiceList.YouTube, videoUrl, (Page) repliesPage);
                        for (CommentsInfoItem c : more.getItems()) {
                            out.add(fromCommentItem(c));
    }
    }
                    postSuccess(cb, out);
                } catch (final Throwable t) {
                    postError(cb, readableError(t));
    }
    }
            });
    }

    private static KaiTubeModels.CommentItem fromCommentItem(CommentsInfoItem c) {
        KaiTubeModels.CommentItem item = new KaiTubeModels.CommentItem();
        item.author = safe(c.getUploaderName());
        item.avatarUrl = bestImage(c.getUploaderAvatars());
        item.authorUrl = safe(c.getUploaderUrl());
        item.text = c.getCommentText() != null ? safe(c.getCommentText().content()) : "";
        item.published = safe(c.getTextualUploadDate());
        item.textualLikeCount = safe(c.getTextualLikeCount());
        item.likeCount = c.getLikeCount();
        item.replyCount = c.getReplyCount();
        item.isPinned = c.isPinned();
        item.isHearted = c.isHeartedByUploader();
        item.isVerified = c.isUploaderVerified();
        item.isCreator = item.isHearted || item.isPinned;
        item.repliesPage = c.getReplies();
        return item;
    }

/**
     * Fetches ChannelInfo + Videos tab + Playlists tab.
 */
    public static void fetchChannel(final String channelUrl,
                                    final Callback<KaiTubeModels.ChannelData> cb) {
        CacheEntry<KaiTubeModels.ChannelData> cached = CHANNEL_CACHE.get(channelUrl);
        if (cached != null && cached.valid()) {
            postSuccess(cb, cached.data);
            return;
    }
        POOL.execute(new Runnable() {
                @Override
            public void run() {
        try {
                    init();
                    ChannelInfo info = ChannelInfo.getInfo(ServiceList.YouTube, channelUrl);
            KaiTubeModels.ChannelData ch = new KaiTubeModels.ChannelData();
                    ch.name = safe(info.getName());
                    ch.url = safe(info.getUrl());
                    ch.description = safe(info.getDescription());
                    ch.avatarUrl = bestImage(info.getAvatars());
                    ch.bannerUrl = bestImage(info.getBanners());
                    ch.subscriberCount = info.getSubscriberCount();
                    ch.verified = info.isVerified();
                    if (!ch.url.isEmpty() && !ch.avatarUrl.isEmpty()) {
                AVATAR_CACHE.put(ch.url, ch.avatarUrl);
    }

                    ListLinkHandler videosTab = findChannelTab(info, ChannelTabs.VIDEOS);
                    if (videosTab == null && !info.getTabs().isEmpty()) {
                        videosTab = info.getTabs().get(0);
    }
                    if (videosTab != null) {
                        ChannelTabInfo tabInfo = ChannelTabInfo.getInfo(ServiceList.YouTube, videosTab);
                    KaiTubeModels.FeedPage page = new KaiTubeModels.FeedPage();
                        page.tabHandler = videosTab;
                        page.nextPage = tabInfo.getNextPage();
                        collectStreams(tabInfo.getRelatedItems(), true, null, page.items);
                        for (KaiTubeModels.VideoItem v : page.items) {
                            if (v.channelAvatarUrl.isEmpty()) v.channelAvatarUrl = ch.avatarUrl;
    }
                        ch.videos.addAll(page.items);
                        ch.videosPage = page;
    }

                    ListLinkHandler playlistsTab = findChannelTab(info, ChannelTabs.PLAYLISTS);
                    ch.playlistsTabHandler = playlistsTab;
                    if (playlistsTab != null) {
        try {
                            ChannelTabInfo plTab = ChannelTabInfo.getInfo(ServiceList.YouTube, playlistsTab);
                            for (InfoItem it : plTab.getRelatedItems()) {
                                if (it instanceof PlaylistInfoItem) {
                                    PlaylistInfoItem p = (PlaylistInfoItem) it;
                                    KaiTubeModels.RemotePlaylistItem rpi = new KaiTubeModels.RemotePlaylistItem();
                                    rpi.name = safe(p.getName());
                                    rpi.url = safe(p.getUrl());
                                    rpi.thumbnailUrl = bestImage(p.getThumbnails());
                                    rpi.uploaderName = safe(p.getUploaderName());
                                    rpi.streamCount = p.getStreamCount();
                                    ch.playlists.add(rpi);
    }
    }
        } catch (Throwable ignored) {
    }
    }

                    CHANNEL_CACHE.put(channelUrl, new CacheEntry<>(ch, CHANNEL_CACHE_TTL_MS));
                    postSuccess(cb, ch);
                } catch (final Throwable t) {
                    postError(cb, readableError(t));
    }
    }
            });
    }

    public static void fetchRemotePlaylist(final String playlistUrl,
                                              final Callback<List<KaiTubeModels.VideoItem>> cb) {
        POOL.execute(new Runnable() {
                @Override
            public void run() {
        try {
                    init();
                    PlaylistInfo info = PlaylistInfo.getInfo(ServiceList.YouTube, playlistUrl);
        List<KaiTubeModels.VideoItem> out = new ArrayList<>();
                    for (StreamInfoItem s : info.getRelatedItems()) {
                        out.add(fromStreamItem(s));
    }
                    postSuccess(cb, out);
                } catch (final Throwable t) {
                    postError(cb, readableError(t));
    }
    }
            });
    }

    public static void fetchMoreChannelVideos(final KaiTubeModels.FeedPage current,
                                     final Set<String> seenIds,
                                     final Callback<KaiTubeModels.FeedPage> cb) {
        POOL.execute(new Runnable() {
                @Override
            public void run() {
        try {
                    init();
                    KaiTubeModels.FeedPage out = new KaiTubeModels.FeedPage();
                    out.tabHandler = current.tabHandler;
                    if (current.tabHandler instanceof ListLinkHandler && current.nextPage instanceof Page) {
                        ListExtractor.InfoItemsPage<InfoItem> more = ChannelTabInfo.getMoreItems(
                                ServiceList.YouTube,
                                (ListLinkHandler) current.tabHandler,
                                (Page) current.nextPage);
                        collectStreams(more.getItems(), true, seenIds, out.items);
                        out.nextPage = more.getNextPage();
    }
                    postSuccess(cb, out);
                } catch (final Throwable t) {
                    postError(cb, readableError(t));
    }
    }
            });
    }

    private static ListLinkHandler findChannelTab(ChannelInfo info, String tabType) {
        for (ListLinkHandler tab : info.getTabs()) {
            if (tab.getContentFilters() != null && tab.getContentFilters().contains(tabType)) {
                return tab;
    }
    }
                    return null;
    }

    private static boolean isShort(StreamInfoItem item) {
        if (item.isShortFormContent()) return true;
        return item.getUrl() != null && item.getUrl().contains("/shorts/");
    }

    private static boolean isLiveItem(StreamInfoItem item) {
        StreamType st = item.getStreamType();
        if (st == StreamType.LIVE_STREAM || st == StreamType.AUDIO_LIVE_STREAM) return true;
        return item.getDuration() <= 0;
    }

    private static KaiTubeModels.VideoItem fromStreamItem(StreamInfoItem s) {
                KaiTubeModels.VideoItem v = new KaiTubeModels.VideoItem();
        v.url = safe(s.getUrl());
        v.id = extractId(v.url);
        v.title = safe(s.getName());
        v.channelName = safe(s.getUploaderName());
        v.channelUrl = safe(s.getUploaderUrl());
        v.channelAvatarUrl = bestImage(s.getUploaderAvatars());
        if (v.channelAvatarUrl.isEmpty() && !v.channelUrl.isEmpty() && AVATAR_CACHE.containsKey(v.channelUrl)) {
            v.channelAvatarUrl = AVATAR_CACHE.get(v.channelUrl);
        } else if (!v.channelAvatarUrl.isEmpty() && !v.channelUrl.isEmpty()) {
            AVATAR_CACHE.put(v.channelUrl, v.channelAvatarUrl);
    }
        String nativeThumb = bestImage(s.getThumbnails());
        v.thumbnailUrl = !nativeThumb.isEmpty()
                ? nativeThumb
                : ((v.id != null && v.id.length() == 11)
                        ? ("https://i.ytimg.com/vi/" + v.id + "/hqdefault.jpg")
                        : "");
        v.durationSec = Math.max(0, s.getDuration());
        v.viewCount = s.getViewCount();
        v.uploadDate = safe(s.getTextualUploadDate());
        v.isLive = s.getStreamType() == StreamType.LIVE_STREAM
                || s.getStreamType() == StreamType.AUDIO_LIVE_STREAM;
        return v;
    }

    private static String bestImage(List<Image> list) {
        if (list == null || list.isEmpty()) return "";
        Image best = list.get(0);
        for (Image img : list) {
            if (img == null || img.getUrl() == null || img.getUrl().isEmpty()) continue;
            if (img.getWidth() > best.getWidth()) {
                best = img;
    }
    }
        return safe(best.getUrl());
    }

    private static boolean hasHeight(List<KaiTubeModels.StreamFormat> list, int h) {
        for (KaiTubeModels.StreamFormat f : list) {
            if (f.height == h) return true;
    }
            return false;
    }

    private static int parseHeight(String res) {
        if (res == null || res.isEmpty()) return 0;
        String lower = res.toLowerCase(Locale.ENGLISH);
        int pIdx = lower.indexOf('p');
        String head = pIdx > 0 ? lower.substring(0, pIdx) : lower;
        String digits = head.replaceAll("[^0-9]", "");
        if (digits.isEmpty()) return 0;
        try {
            return Integer.parseInt(digits);
        } catch (NumberFormatException e) {
            return 0;
    }
    }

    public static String extractId(String url) {
        if (url == null) return "";
        int vIdx = url.indexOf("v=");
        if (vIdx >= 0) {
            String sub = url.substring(vIdx + 2);
            int amp = sub.indexOf('&');
            return amp >= 0 ? sub.substring(0, amp) : sub;
    }
        int slash = url.lastIndexOf('/');
        return slash >= 0 ? url.substring(slash + 1) : url;
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }

    private static String readableError(Throwable t) {
        String msg = t.getMessage();
        return (msg == null || msg.trim().isEmpty()) ? t.getClass().getSimpleName() : msg;
    }

    private static <T> void postSuccess(final Callback<T> cb, final T data) {
        if (cb == null) return;
        MAIN.post(new Runnable() {
                @Override
            public void run() {
                cb.onSuccess(data);
    }
            });
    }

    private static <T> void postError(final Callback<T> cb, final String msg) {
        if (cb == null) return;
        MAIN.post(new Runnable() {
                @Override
            public void run() {
                cb.onError(msg);
    }
            });
    }

    public static long estimateAgeMinutes(String textual) {
        if (textual == null || textual.trim().isEmpty()) return 9999999L;
        String s = textual.toLowerCase(Locale.ENGLISH);
        String digits = s.replaceAll("[^0-9]", "");
        long n = 1L;
        if (!digits.isEmpty()) {
        try {
                n = Long.parseLong(digits);
            } catch (NumberFormatException ignored) {
    }
    }
        if (s.contains("second")) return 1L;
        if (s.contains("minute")) return n;
        if (s.contains("hour")) return n * 60L;
        if (s.contains("day")) return n * 1440L;
        if (s.contains("week")) return n * 10080L;
        if (s.contains("month")) return n * 43200L;
        if (s.contains("year")) return n * 525600L;
        return 9999999L;
    }
    }
