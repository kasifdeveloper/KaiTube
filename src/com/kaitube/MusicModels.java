package com.kaitube;

import java.util.ArrayList;
import java.util.List;

/**
 * Data models for KaiTube Music Mode (powered by YouTube Music WEB_REMIX InnerTube).
 * Kept completely separate from Video models so video feed, history, and music library never collide.
 */
public final class MusicModels {

    private MusicModels() {}

    public static final int TYPE_SONG = 0;
    public static final int TYPE_VIDEO = 1;
    public static final int TYPE_ALBUM = 2;
    public static final int TYPE_PLAYLIST = 3;
    public static final int TYPE_ARTIST = 4;

    public static final class Track {
        public String videoId = "";
        public String title = "";
        public String artist = "";
        public String artistId = "";
        public final List<String> artistNames = new ArrayList<>();
        public final List<String> artistIds = new ArrayList<>();
        public String album = "";
        public String albumId = "";
        public String thumb = "";
        public long durationSec = 0;
        public String durationText = "";
        public boolean isVideo = false;
        public long playedAt = 0;

        public String watchUrl() {
            return "https://www.youtube.com/watch?v=" + videoId;
        }

        public String highResThumb() {
            if (thumb == null || thumb.isEmpty()) {
                return videoId.isEmpty() ? "" : "https://i.ytimg.com/vi/" + videoId + "/maxresdefault.jpg";
        }
            return ImageLoader.upgradeUrl(thumb, true);
        }

        public KaiTubeModels.VideoItem toVideoItem() {
            KaiTubeModels.VideoItem v = new KaiTubeModels.VideoItem();
            v.id = videoId;
            v.url = watchUrl();
            v.title = title;
            v.channelName = cleanArtistName(artist);
            v.channelUrl = artistId != null && !artistId.isEmpty()
                    ? "https://www.youtube.com/channel/" + artistId : "";
            if (!artistNames.isEmpty()) {
                v.artistNames.addAll(artistNames);
        }
            if (!artistIds.isEmpty()) {
                v.artistIds.addAll(artistIds);
        }
            v.thumbnailUrl = highResThumb();
            v.durationSec = durationSec;
            return v;
        }

        public static Track fromVideoItem(KaiTubeModels.VideoItem v) {
            Track t = new Track();
            if (v == null) return t;
            t.videoId = v.id != null ? v.id : "";
            t.title = v.title != null ? v.title : "";
            t.artist = cleanArtistName(v.channelName != null ? v.channelName : "");
            if (v.channelUrl != null && v.channelUrl.contains("/channel/")) {
                t.artistId = v.channelUrl.substring(v.channelUrl.indexOf("/channel/") + 9);
        }
            if (v.artistNames != null && !v.artistNames.isEmpty()) {
                for (String an : v.artistNames) {
                    String c = cleanArtistName(an);
                    if (!c.isEmpty()) t.artistNames.add(c);
        }
        }
            if (v.artistIds != null && !v.artistIds.isEmpty()) {
                t.artistIds.addAll(v.artistIds);
        }
            if (t.artistNames.isEmpty() && !t.artist.isEmpty()) {
                t.artistNames.add(t.artist);
                t.artistIds.add(t.artistId != null ? t.artistId : "");
        }
            t.thumb = v.thumbnailUrl != null ? v.thumbnailUrl : "";
            t.durationSec = v.durationSec;
            t.durationText = formatDuration(v.durationSec);
            return t;
        }
        }

    public static final class CollectionItem {
        public String id = "";          // videoId for song/video, browseId for album/artist/playlist
        public String playlistId = "";  // optional direct playlistId
        public String title = "";
        public String subtitle = "";
        public String thumb = "";
        public int type = TYPE_PLAYLIST;
        public Track asTrack;           // non-null when type == TYPE_SONG or TYPE_VIDEO

        public String highResThumb() {
            if (thumb == null || thumb.isEmpty()) return "";
            return ImageLoader.upgradeUrl(thumb, false);
        }
        }

    public static final class HomeChip {
        public String title = "";
        public String browseId = "";
        public String params = "";
        public String deselectBrowseId = "";
        public String deselectParams = "";
        }

    public static final class HomeShelf {
        public String title = "";
        public String strapline = "";
        public String moreBrowseId = "";
        public String moreParams = "";
        public boolean isQuickPicks = false;
        public final List<Track> tracks = new ArrayList<>();
        public final List<CollectionItem> items = new ArrayList<>();
        }

    public static final class HomeFeed {
        public final List<HomeChip> chips = new ArrayList<>();
        public final List<HomeShelf> shelves = new ArrayList<>();
        public String continuation = "";
        }

    public static final class MoodGenre {
        public String title = "";
        public int stripeColor = 0xFFFF3D57;
        public String browseId = "";
        public String params = "";
        }

    public static final class MoodSection {
        public String title = "";
        public final List<MoodGenre> items = new ArrayList<>();
        }

    public static final class SearchResults {
        public CollectionItem topResult;
        public final List<Track> tracks = new ArrayList<>();
        public final List<CollectionItem> collections = new ArrayList<>();
        }

    public static final class CollectionDetails {
        public String id = "";
        public String title = "";
        public String subtitle = "";
        public String description = "";
        public String thumb = "";
        public int type = TYPE_PLAYLIST;
        public final List<Track> tracks = new ArrayList<>();
        public final List<HomeShelf> shelves = new ArrayList<>();
        }

    public static final class MusicPlaylist {
        public long id;
        public String name = "";
        public int trackCount = 0;
        public String coverThumb = "";
        public long createdAt = 0;
        }

    public static final class SubscribedArtist {
        public String artistId = "";
        public String name = "";
        public String thumb = "";
        public String subtitle = "";
        public long subscribedAt = 0;

        public String highResThumb() {
            if (thumb == null || thumb.isEmpty()) return "";
            return ImageLoader.upgradeUrl(thumb, false);
        }

        public CollectionItem toCollectionItem() {
            CollectionItem ci = new CollectionItem();
            ci.id = artistId;
            ci.title = name;
            ci.subtitle = (subtitle != null && !subtitle.isEmpty()) ? subtitle : "Artist";
            ci.thumb = thumb;
            ci.type = TYPE_ARTIST;
            return ci;
        }
        }

    public static final class SavedPlaylist {
        public String browseId = "";
        public String title = "";
        public String subtitle = "";
        public String thumb = "";
        public int itemType = TYPE_PLAYLIST;
        public long savedAt = 0;

        public String highResThumb() {
            if (thumb == null || thumb.isEmpty()) return "";
            return ImageLoader.upgradeUrl(thumb, false);
        }

        public CollectionItem toCollectionItem() {
            CollectionItem ci = new CollectionItem();
            ci.id = browseId;
            ci.title = title;
            ci.subtitle = subtitle;
            ci.thumb = thumb;
            ci.type = itemType;
            return ci;
        }
        }

    public static String formatTimeCode(long sec) {
        if (sec <= 0) return "0:00";
        return formatDuration(sec);
        }

    public static String cleanArtistName(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        if (s.isEmpty()) return "";
        s = s.replaceAll("(?i)\\s*[-–—]\\s*Topic\\b", "").trim();
        if (s.endsWith(",")) s = s.substring(0, s.length() - 1).trim();
        return s;
        }

    public static String formatDuration(long sec) {
        if (sec <= 0) return "";
        long m = sec / 60;
        long s = sec % 60;
        if (m >= 60) {
            long h = m / 60;
            m = m % 60;
            return String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, s);
        }
        return String.format(java.util.Locale.US, "%d:%02d", m, s);
        }

    public static long parseDurationToSec(String text) {
        if (text == null || text.isEmpty()) return 0;
        String clean = text.trim();
        String[] parts = clean.split(":");
        if (parts.length < 2 || parts.length > 3) return 0;
        try {
            long total = 0;
            for (String p : parts) {
                total = total * 60 + Long.parseLong(p.trim());
        }
            return total;
        } catch (NumberFormatException e) {
            return 0;
        }
        }
        }
