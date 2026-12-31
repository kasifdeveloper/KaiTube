package com.kaitube;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * External Music Data Importer for KaiTube:
 *  - YouTube / YouTube Music public or unlisted Playlist URLs (list=PL... / OLAK... / RDCLAK...)
 *  - Google Takeout YouTube Music CSV exports (Liked Songs & Playlists with Video IDs)
 *  - Spotify / Apple Music / JioSaavn / Exportify / TuneMyMusic CSV playlists
 *  - OuterTune / InnerTune / RiMusic / Local Player M3U & M3U8 playlists
 */
public final class MusicDataImporter {

    private static final int MAX_OEMBED_LOOKUPS = 150;
    private static final int MAX_SEARCH_LOOKUPS = 80;

    private static final Pattern YT_VIDEO_ID_PATTERN = Pattern.compile(
            "(?:[?&]v=|youtu\\.be/|/shorts/|/embed/)([A-Za-z0-9_-]{11})");
    private static final Pattern YT_LIST_ID_PATTERN = Pattern.compile(
            "[?&]list=([A-Za-z0-9_-]{10,})");
    private static final Pattern BARE_VIDEO_ID_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{11}$");

    public static final class ImportResult {
        public final String playlistName;
        public final int importedCount;
        public final int skippedCount;
        public final boolean savedToLiked;
        public final String error;

        public ImportResult(String playlistName, int importedCount, int skippedCount,
                            boolean savedToLiked, String error) {
            this.playlistName = playlistName != null ? playlistName : "";
            this.importedCount = importedCount;
            this.skippedCount = skippedCount;
            this.savedToLiked = savedToLiked;
            this.error = error;
        }
        }

    private MusicDataImporter() {
        }

/**
     * Imports a public or unlisted YouTube / YouTube Music playlist URL (or raw playlist ID)
     * directly into a new local KaiTube Music Playlist or into Liked Songs.
 */
    public static ImportResult importFromPlaylistUrl(Context ctx, String rawInput,
                                                     String customName, boolean saveToLiked) {
        if (rawInput == null || rawInput.trim().isEmpty()) {
            return new ImportResult("", 0, 0, saveToLiked, "Please paste a valid YouTube Music playlist URL");
        }
        String listId = extractPlaylistId(rawInput.trim());
        if (listId.isEmpty()) {
            return new ImportResult("", 0, 0, saveToLiked, "Could not find a playlist ID (list=...) in that link");
        }

        String browseId = listId.startsWith("VL") ? listId : ("VL" + listId);
        try {
            MusicModels.CollectionDetails details = MusicInnerTubeClient.get(ctx)
                    .fetchCollectionDetails(browseId, MusicModels.TYPE_PLAYLIST);
            if (details == null || details.tracks == null || details.tracks.isEmpty()) {
                return new ImportResult("", 0, 0, saveToLiked,
                        "No songs found. Make sure the playlist is Public or Unlisted.");
        }
            String finalName = (customName != null && !customName.trim().isEmpty())
                    ? customName.trim()
                    : ((details.title != null && !details.title.trim().isEmpty())
                    ? details.title.trim() : "YouTube Music Import");
            return persistTracks(ctx, details.tracks, finalName, saveToLiked);
        } catch (Throwable t) {
                return new ImportResult("", 0, 0, saveToLiked,
                    "Import failed: " + (t.getMessage() != null ? t.getMessage() : "network error"));
        }
        }

/**
     * Auto-detects and imports Google Takeout CSV, Spotify/Exportify/TuneMyMusic CSV,
     * or M3U/M3U8 playlist files chosen via Android Storage Access Framework.
 */
    public static ImportResult importFromFileUri(Context ctx, Uri uri) {
        if (uri == null) {
            return new ImportResult("", 0, 0, false, "No file selected");
        }
        String displayName = resolveDisplayName(ctx, uri);
        String lowerName = displayName.toLowerCase(Locale.US);
        String cleanPlaylistName = stripExtension(displayName);
        if (cleanPlaylistName.isEmpty()) cleanPlaylistName = "Imported Playlist";
        boolean likelyLiked = lowerName.contains("liked") || lowerName.contains("favorites")
                || lowerName.contains("favourites");

        List<String> lines = new ArrayList<>();
        try {
            InputStream is = ctx.getContentResolver().openInputStream(uri);
            if (is == null) {
                return new ImportResult("", 0, 0, false, "Could not open selected file");
        }
            BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
            String line;
            while ((line = br.readLine()) != null) {
                lines.add(line);
                if (lines.size() > 2500) break;
        }
            br.close();
        } catch (Throwable t) {
            return new ImportResult("", 0, 0, false, "Could not read file: " + t.getMessage());
        }

        if (lines.isEmpty()) {
            return new ImportResult("", 0, 0, false, "Selected file is empty");
        }

        // Strip UTF-8 BOM from first line if present
        String first = lines.get(0);
        if (first.startsWith("\uFEFF")) {
            lines.set(0, first.substring(1));
        }

        boolean isM3u = lowerName.endsWith(".m3u") || lowerName.endsWith(".m3u8")
                || lines.get(0).trim().startsWith("#EXTM3U");

        List<MusicModels.Track> parsed = isM3u
                ? parseM3uLines(ctx, lines)
                : parseCsvLines(ctx, lines);

        if (parsed.isEmpty()) {
            return new ImportResult(cleanPlaylistName, 0, 0, likelyLiked,
                    "No valid songs found in this file. Supported: Google Takeout CSV, Spotify/Exportify CSV, M3U/M3U8.");
        }

        return persistTracks(ctx, parsed, cleanPlaylistName, likelyLiked);
        }

    private static ImportResult persistTracks(Context ctx, List<MusicModels.Track> tracks,
                                              String playlistName, boolean saveToLiked) {
        KaiTubeDb db = KaiTubeDb.get(ctx);
        int imported = 0;
        int skipped = 0;

        if (saveToLiked) {
            for (MusicModels.Track t : tracks) {
                if (t == null || t.videoId == null || t.videoId.isEmpty()) {
                    skipped++;
                    continue;
        }
                if (!db.isMusicLiked(t.videoId)) {
                    db.toggleMusicLike(t);
                    imported++;
                } else {
                    skipped++;
        }
        }
            return new ImportResult("Liked Songs", imported, skipped, true, null);
        }

        long plId = db.createMusicPlaylist(playlistName);
        if (plId <= 0) {
            return new ImportResult(playlistName, 0, tracks.size(), false, "Could not create playlist");
        }
        Set<String> seen = new HashSet<>();
            for (MusicModels.Track t : tracks) {
            if (t == null || t.videoId == null || t.videoId.isEmpty() || !seen.add(t.videoId)) {
                    skipped++;
                    continue;
        }
            db.addTrackToMusicPlaylist(plId, t);
                    imported++;
        }
        return new ImportResult(playlistName, imported, skipped, false, null);
        }

    private static List<MusicModels.Track> parseCsvLines(Context ctx, List<String> lines) {
        List<MusicModels.Track> out = new ArrayList<>();
        List<String> header = null;
        int headerLineIdx = -1;

        for (int i = 0; i < Math.min(lines.size(), 10); i++) {
            String raw = lines.get(i).trim();
            if (raw.isEmpty()) continue;
            List<String> cols = splitCsvRow(raw);
            if (cols.size() >= 1) {
                header = cols;
                headerLineIdx = i;
                break;
        }
        }
        if (header == null) return out;

        int colVideoId = -1;
        int colUrl = -1;
        int colTitle = -1;
        int colArtist = -1;

        for (int c = 0; c < header.size(); c++) {
            String h = header.get(c).trim().toLowerCase(Locale.US);
            if (colVideoId < 0 && (h.equals("video id") || h.equals("videoid") || h.equals("video_id")
                    || h.equals("youtube id") || h.equals("yt_id") || h.equals("id"))) {
                colVideoId = c;
            } else if (colUrl < 0 && (h.contains("url") || h.contains("link"))) {
                colUrl = c;
            } else if (colTitle < 0 && (h.equals("title") || h.equals("track name") || h.equals("song")
                    || h.equals("song name") || h.equals("track") || h.equals("name"))) {
                colTitle = c;
            } else if (colArtist < 0 && (h.equals("artist") || h.equals("artist name")
                    || h.equals("artist name(s)") || h.equals("artists") || h.equals("channel")
                    || h.equals("author"))) {
                colArtist = c;
        }
        }

        // If the first row itself looks like a raw 11-char video ID or URL (headerless file)
        boolean headerless = (colVideoId < 0 && colUrl < 0 && colTitle < 0);
        int startIdx = headerless ? headerLineIdx : (headerLineIdx + 1);

        int oembedCount = 0;
        int searchCount = 0;
        Set<String> seenIds = new HashSet<>();

        for (int i = startIdx; i < lines.size(); i++) {
            String raw = lines.get(i).trim();
            if (raw.isEmpty()) continue;
            List<String> cols = splitCsvRow(raw);
            if (cols.isEmpty()) continue;

            String vid = "";
            if (colVideoId >= 0 && colVideoId < cols.size()) {
                String candidate = cols.get(colVideoId).trim();
                if (BARE_VIDEO_ID_PATTERN.matcher(candidate).matches()) {
                    vid = candidate;
                } else {
                    vid = extractVideoId(candidate);
        }
        }
            if (vid.isEmpty() && colUrl >= 0 && colUrl < cols.size()) {
                vid = extractVideoId(cols.get(colUrl).trim());
        }
            if (vid.isEmpty() && headerless) {
                String c0 = cols.get(0).trim();
                if (BARE_VIDEO_ID_PATTERN.matcher(c0).matches()) vid = c0;
                else vid = extractVideoId(c0);
        }

            String title = (colTitle >= 0 && colTitle < cols.size()) ? cols.get(colTitle).trim() : "";
            String artist = (colArtist >= 0 && colArtist < cols.size()) ? cols.get(colArtist).trim() : "";

            if (!vid.isEmpty()) {
                if (!seenIds.add(vid)) continue;
                MusicModels.Track t = new MusicModels.Track();
                t.videoId = vid;
                t.thumb = "https://i.ytimg.com/vi/" + vid + "/maxresdefault.jpg";
                if (!title.isEmpty()) {
                    t.title = title;
                    t.artist = !artist.isEmpty() ? MusicModels.cleanArtistName(artist) : "YouTube Music";
                } else if (oembedCount < MAX_OEMBED_LOOKUPS) {
                    oembedCount++;
                    enrichViaOembed(t);
                } else {
                    t.title = "YouTube Track (" + vid + ")";
                    t.artist = "YouTube Music";
        }
                out.add(t);
            } else if (!title.isEmpty() && searchCount < MAX_SEARCH_LOOKUPS) {
                searchCount++;
                String q = artist.isEmpty() ? title : (title + " " + artist);
                MusicModels.Track matched = resolveBySearch(ctx, q);
                if (matched != null && matched.videoId != null && !matched.videoId.isEmpty()
                        && seenIds.add(matched.videoId)) {
                    out.add(matched);
        }
        }
        }
        return out;
        }

    private static List<MusicModels.Track> parseM3uLines(Context ctx, List<String> lines) {
        List<MusicModels.Track> out = new ArrayList<>();
        Set<String> seenIds = new HashSet<>();
        String pendingTitle = "";
        String pendingArtist = "";
        int pendingDur = 0;
        int oembedCount = 0;
        int searchCount = 0;

        for (int i = 0; i < lines.size(); i++) {
            String raw = lines.get(i).trim();
            if (raw.isEmpty()) continue;

            if (raw.startsWith("#EXTINF:")) {
                pendingTitle = "";
                pendingArtist = "";
                pendingDur = 0;
                int comma = raw.indexOf(',');
                if (comma > 8) {
        try {
                        String dStr = raw.substring(8, comma).trim().split("\\s+")[0];
                        int d = Integer.parseInt(dStr);
                        if (d > 0) pendingDur = d;
                    } catch (Throwable ignored) {
        }
        }
                if (comma >= 0 && comma + 1 < raw.length()) {
                    String meta = raw.substring(comma + 1).trim();
                    int dash = meta.indexOf(" - ");
                    if (dash > 0) {
                        pendingArtist = meta.substring(0, dash).trim();
                        pendingTitle = meta.substring(dash + 3).trim();
                } else {
                        pendingTitle = meta;
        }
        }
                    continue;
        }
            if (raw.startsWith("#")) continue;

            String vid = extractVideoId(raw);
            if (!vid.isEmpty()) {
                if (seenIds.add(vid)) {
                MusicModels.Track t = new MusicModels.Track();
                t.videoId = vid;
                    t.durationSec = pendingDur;
                t.thumb = "https://i.ytimg.com/vi/" + vid + "/maxresdefault.jpg";
                    if (!pendingTitle.isEmpty()) {
                        t.title = pendingTitle;
                        t.artist = !pendingArtist.isEmpty()
                                ? MusicModels.cleanArtistName(pendingArtist) : "YouTube Music";
                } else if (oembedCount < MAX_OEMBED_LOOKUPS) {
                    oembedCount++;
                    enrichViaOembed(t);
                } else {
                    t.title = "YouTube Track (" + vid + ")";
                    t.artist = "YouTube Music";
        }
                out.add(t);
        }
            } else if (!pendingTitle.isEmpty() && searchCount < MAX_SEARCH_LOOKUPS) {
                searchCount++;
                String q = pendingArtist.isEmpty() ? pendingTitle : (pendingTitle + " " + pendingArtist);
                MusicModels.Track matched = resolveBySearch(ctx, q);
                if (matched != null && matched.videoId != null && !matched.videoId.isEmpty()
                        && seenIds.add(matched.videoId)) {
                    out.add(matched);
        }
        }
                pendingTitle = "";
                pendingArtist = "";
                pendingDur = 0;
        }
        return out;
        }

    private static void enrichViaOembed(MusicModels.Track t) {
        okhttp3.Response resp = null;
        try {
            String url = "https://www.youtube.com/oembed?url=https://www.youtube.com/watch?v="
                    + t.videoId + "&format=json";
            okhttp3.Request req = new okhttp3.Request.Builder()
                    .url(url)
                    .header("User-Agent", OkHttpDownloader.MOBILE_USER_AGENT)
                    .build();
            resp = YouTubeRepository.getDownloader().getClient().newCall(req).execute();
            if (resp.isSuccessful() && resp.body() != null) {
                JSONObject obj = new JSONObject(resp.body().string());
                String title = obj.optString("title", "").trim();
                String author = MusicModels.cleanArtistName(obj.optString("author_name", "").trim());
                String thumb = obj.optString("thumbnail_url", "").trim();
                t.title = !title.isEmpty() ? title : ("YouTube Track (" + t.videoId + ")");
                t.artist = !author.isEmpty() ? author : "YouTube Music";
                if (!thumb.isEmpty()) {
                    t.thumb = ImageLoader.upgradeUrl(thumb, true);
        }
                return;
        }
                    } catch (Throwable ignored) {
        } finally {
            if (resp != null) {
                try { resp.close(); } catch (Throwable ignored) {}
        }
        }
        t.title = "YouTube Track (" + t.videoId + ")";
                    t.artist = "YouTube Music";
        }

    private static MusicModels.Track resolveBySearch(Context ctx, String query) {
        try {
            MusicModels.SearchResults res = MusicInnerTubeClient.get(ctx)
                    .search(query, MusicInnerTubeClient.FILTER_SONG);
            if (res != null && res.tracks != null && !res.tracks.isEmpty()) {
                return res.tracks.get(0);
        }
            MusicModels.SearchResults fallback = MusicInnerTubeClient.get(ctx)
                    .search(query, MusicInnerTubeClient.FILTER_ALL);
            if (fallback != null && fallback.tracks != null && !fallback.tracks.isEmpty()) {
                return fallback.tracks.get(0);
        }
                    } catch (Throwable ignored) {
        }
        return null;
        }

    private static String extractPlaylistId(String input) {
        Matcher m = YT_LIST_ID_PATTERN.matcher(input);
        if (m.find()) {
            return m.group(1);
        }
        if (input.matches("^(VL)?(PL|OLAK5uy_|RDCLAK5uy_|UU|LL|FL)[A-Za-z0-9_-]{8,}$")) {
            return input;
        }
        return "";
        }

    private static String extractVideoId(String input) {
        if (input == null || input.isEmpty()) return "";
        Matcher m = YT_VIDEO_ID_PATTERN.matcher(input);
        if (m.find()) {
            return m.group(1);
        }
        return "";
        }

    private static List<String> splitCsvRow(String row) {
        List<String> cols = new ArrayList<>();
        StringBuilder sb = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < row.length(); i++) {
            char c = row.charAt(i);
            if (c == '"') {
                if (inQuotes && i + 1 < row.length() && row.charAt(i + 1) == '"') {
                    sb.append('"');
                    i++;
                } else {
                    inQuotes = !inQuotes;
        }
            } else if (c == ',' && !inQuotes) {
                cols.add(sb.toString());
                sb.setLength(0);
                } else {
                sb.append(c);
        }
        }
                cols.add(sb.toString());
        return cols;
        }

    private static String resolveDisplayName(Context ctx, Uri uri) {
        Cursor c = null;
        try {
            c = ctx.getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null);
            if (c != null && c.moveToFirst()) {
                String n = c.getString(0);
                if (n != null && !n.trim().isEmpty()) return n.trim();
        }
                    } catch (Throwable ignored) {
        } finally {
            if (c != null) {
                try { c.close(); } catch (Throwable ignored) {}
        }
        }
        String last = uri.getLastPathSegment();
        return last != null ? last : "Imported Playlist";
        }

    private static String stripExtension(String name) {
        if (name == null) return "";
        int slash = name.lastIndexOf('/');
        String base = slash >= 0 ? name.substring(slash + 1) : name;
        int dot = base.lastIndexOf('.');
        String out = (dot > 0 ? base.substring(0, dot) : base).replace('_', ' ').trim();
        return out;
        }
        }
