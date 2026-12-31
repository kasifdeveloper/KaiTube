package com.kaitube;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Pure-Java LRCLIB Synced Lyrics Client ported from Flow's LrcLibLyricsProvider.
 * Supports exact track/artist/duration lookup, search fallback, and line-level LRC parsing.
 */
public final class LyricsClient {

    public static final class Line {
        public final long timeMs;
        public final String text;

        public Line(long timeMs, String text) {
            this.timeMs = timeMs;
            this.text = text;
        }
        }

    public static final class LyricsResult {
        public final boolean synced;
        public final List<Line> lines;
        public final String source;

        public LyricsResult(boolean synced, List<Line> lines, String source) {
            this.synced = synced;
            this.lines = lines;
            this.source = source;
        }
        }

    private static final String API_BASE = "https://lrclib.net/api/";
    private static final String USER_AGENT = "KaiTube/8.11 (https://github.com/kasifdeveloper/KaiTube)";
    private static final Pattern LRC_TIME = Pattern.compile("\\[(\\d{1,3}):(\\d{2})(?:\\.(\\d{1,3}))?\\]");

    private static final OkHttpClient HTTP = new OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(7, TimeUnit.SECONDS)
            .callTimeout(10, TimeUnit.SECONDS)
            .build();

    private static final Map<String, LyricsResult> CACHE = new HashMap<>();

    private LyricsClient() {}

    public static LyricsResult fetchLyrics(String videoId, String rawTitle, String rawArtist, long durationSec) {
        if (videoId != null && !videoId.isEmpty()) {
            synchronized (CACHE) {
                LyricsResult cached = CACHE.get(videoId);
                if (cached != null) return cached;
        }
        }

        String title = cleanTitle(rawTitle);
        String artist = cleanArtist(rawArtist);
        if (title.isEmpty()) return null;

        LyricsResult res = tryExactGet(artist, title, durationSec);
        if (res == null) {
            res = trySearch(artist, title, durationSec);
        }
        if (res != null && videoId != null && !videoId.isEmpty()) {
            synchronized (CACHE) {
                if (CACHE.size() > 60) CACHE.clear();
                CACHE.put(videoId, res);
        }
        }
        return res;
        }

    private static LyricsResult tryExactGet(String artist, String title, long durationSec) {
        if (artist.isEmpty()) return null;
        try {
            String url = API_BASE + "get?artist_name=" + enc(artist) + "&track_name=" + enc(title);
            if (durationSec > 0) url += "&duration=" + durationSec;
            String body = httpGet(url);
            if (body == null) return null;
            return parseLrcObject(new JSONObject(body));
        } catch (Throwable ignored) {
            return null;
        }
        }

    private static LyricsResult trySearch(String artist, String title, long durationSec) {
        try {
            String q = artist.isEmpty() ? title : (title + " " + artist);
            String body = httpGet(API_BASE + "search?q=" + enc(q));
            if (body == null) return null;
            JSONArray arr = new JSONArray(body);
            if (arr.length() == 0) return null;

            // Pick best candidate: prefer syncedLyrics + closest duration
            JSONObject bestSynced = null;
            double bestSyncedDiff = Double.MAX_VALUE;
            JSONObject bestPlain = null;
            double bestPlainDiff = Double.MAX_VALUE;

            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.optJSONObject(i);
                if (obj == null) continue;
                double dur = obj.optDouble("duration", -1);
                double diff = (durationSec > 0 && dur > 0) ? Math.abs(dur - durationSec) : 0;
                if (durationSec > 0 && dur > 0 && diff > 25) continue;

                String synced = obj.optString("syncedLyrics", "");
                String plain = obj.optString("plainLyrics", "");
                if (!synced.isEmpty() && !"null".equals(synced) && diff < bestSyncedDiff) {
                    bestSynced = obj;
                    bestSyncedDiff = diff;
                } else if (!plain.isEmpty() && !"null".equals(plain) && diff < bestPlainDiff) {
                    bestPlain = obj;
                    bestPlainDiff = diff;
        }
        }
            if (bestSynced != null) return parseLrcObject(bestSynced);
            if (bestPlain != null) return parseLrcObject(bestPlain);
            return parseLrcObject(arr.optJSONObject(0));
        } catch (Throwable ignored) {
            return null;
        }
        }

    private static LyricsResult parseLrcObject(JSONObject obj) {
        if (obj == null) return null;
                String synced = obj.optString("syncedLyrics", "");
        if (!synced.isEmpty() && !"null".equals(synced)) {
            List<Line> parsed = parseLrcText(synced);
            if (!parsed.isEmpty()) {
                return new LyricsResult(true, parsed, "LRCLIB");
        }
        }
                String plain = obj.optString("plainLyrics", "");
        if (!plain.isEmpty() && !"null".equals(plain)) {
            List<Line> lines = new ArrayList<>();
            for (String l : plain.split("\\r?\\n")) {
                lines.add(new Line(-1L, l.trim()));
        }
            if (!lines.isEmpty()) {
                return new LyricsResult(false, lines, "LRCLIB");
        }
        }
            return null;
        }

    public static List<Line> parseLrcText(String lrc) {
        List<Line> out = new ArrayList<>();
        if (lrc == null || lrc.isEmpty()) return out;

        for (String rawLine : lrc.split("\\r?\\n")) {
            Matcher m = LRC_TIME.matcher(rawLine);
            List<Long> times = new ArrayList<>();
            int lastEnd = 0;
            while (m.find()) {
                long min = Long.parseLong(m.group(1));
                long sec = Long.parseLong(m.group(2));
                String frac = m.group(3);
                long ms = 0;
                if (frac != null) {
                    if (frac.length() == 1) ms = Long.parseLong(frac) * 100L;
                    else if (frac.length() == 2) ms = Long.parseLong(frac) * 10L;
                    else ms = Long.parseLong(frac);
        }
                times.add(min * 60_000L + sec * 1000L + ms);
                lastEnd = m.end();
        }
            if (!times.isEmpty()) {
                String text = rawLine.substring(lastEnd).trim();
                if (text.isEmpty()) text = "♪";
                for (long t : times) {
                    out.add(new Line(t, text));
        }
        }
        }

        Collections.sort(out, new Comparator<Line>() {
            @Override
            public int compare(Line a, Line b) {
                return Long.compare(a.timeMs, b.timeMs);
        }
        });
        return out;
        }

    private static String httpGet(String url) throws IOException {
        Request req = new Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
            .build();
        try (Response resp = HTTP.newCall(req).execute()) {
            ResponseBody rb = resp.body();
            if (!resp.isSuccessful() || rb == null) return null;
            return rb.string();
        }
        }

    private static String enc(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8");
        } catch (Throwable ignored) {
            return s;
        }
        }

    private static String cleanTitle(String raw) {
        if (raw == null) return "";
        String t = raw.replaceAll("(?i)\\s*[\\(\\[](official|lyrics?|audio|music\\s+video|hd|4k|full\\s+song|video\\s+song|visualizer)[^\\)\\]]*[\\)\\]]", "");
        t = t.replaceAll("(?i)\\s*\\|.*$", "");
        return t.trim();
        }

    private static String cleanArtist(String raw) {
        if (raw == null) return "";
        String a = raw.replaceAll("(?i)\\s*-\\s*Topic$", "");
        a = a.replaceAll("(?i)\\s*(VEVO|Official)$", "");
        int comma = a.indexOf(',');
        if (comma > 0) a = a.substring(0, comma);
        return a.trim();
        }
        }
