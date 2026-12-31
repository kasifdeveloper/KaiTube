package com.kaitube;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * Pure Java data models for KaiTube across browse, infinite-scroll pagination,
 * audio tracks (Original/Dubbed), channels, remote & local playlists, comments, and downloads.
 */
public final class KaiTubeModels {

    private KaiTubeModels() {
    }

    public static final class FeedPage {
        public final List<VideoItem> items = new ArrayList<>();
        public final List<ChannelData> channels = new ArrayList<>();
        public final List<RemotePlaylistItem> playlists = new ArrayList<>();
        public Object nextPage;
        public Object tabHandler;
        public String query = "";
        public String originalQuery = "";
        public String chip = "All";
        public boolean allowLive;
        public int fallbackStep;
        public final List<String> topicSuggestions = new ArrayList<>();
        public int topicSuggestionIndex;
        public boolean exhausted;
    }

    public static final class CommentPage {
        public final List<CommentItem> items = new ArrayList<>();
        public Object nextPage;
        public String videoUrl = "";
        public int totalLoaded;
    }

    public static final class VideoItem implements Serializable {
        public String id = "";
        public String url = "";
        public String title = "";
        public String channelName = "";
        public String channelUrl = "";
        public ArrayList<String> artistNames = new ArrayList<>();
        public ArrayList<String> artistIds = new ArrayList<>();
        public String channelAvatarUrl = "";
        public String thumbnailUrl = "";
        public long durationSec;
        public long viewCount;
        public String uploadDate = "";
        public boolean isLive;
        public long resumePosMs;
        public long watchedAt;

        public String metaLine() {
            StringBuilder sb = new StringBuilder();
            if (channelName != null && !channelName.isEmpty()) {
                sb.append(channelName);
    }
            if (isLive) {
                if (sb.length() > 0) sb.append(" \u00B7 ");
                sb.append("LIVE");
            } else if (viewCount > 0) {
                if (sb.length() > 0) sb.append(" \u00B7 ");
                sb.append(UiKit.formatViews(viewCount));
    }
            if (uploadDate != null && !uploadDate.isEmpty()) {
                if (sb.length() > 0) sb.append(" \u00B7 ");
                sb.append(uploadDate);
    }
            return sb.toString();
    }
    }

    public static final class DashMeta implements Serializable {
        public int itag;
        public boolean isAudio;
        public String containerMimeType = "";
        public String codec = "";
        public int bitrate;
        public int width;
        public int height;
        public int fps;
        public int audioChannels;
        public int initStart = -1;
        public int initEnd = -1;
        public int indexStart = -1;
        public int indexEnd = -1;
        public long approxDurationMs = -1L;
    }

    public static final class AudioTrackInfo implements Serializable {
        public String label = "Original";
        public String language = "";
        public String url = "";
        public int bitrate;
        public boolean isOriginal;
        public DashMeta dashMeta;
    }

    public static final class StreamFormat implements Serializable {
        public String label = "";
        public String url = "";
        public String audioUrl = "";
        public int height;
        public boolean audioOnly;
        public boolean saveToPhoneStorage;
        public String ext = "mp4";
        public long approxBytes;
        public DashMeta videoDashMeta;
        public DashMeta audioDashMeta;
    }

    public static final class SubtitleTrack implements Serializable {
        public String language = "";
        public String url = "";
    }

    public static final class ChapterItem implements Serializable {
        public String title = "";
        public long startSec;
    }

    public static final class StreamDetails implements Serializable {
        public VideoItem video = new VideoItem();
        public String description = "";
        public String uploadDateExact = "";
        public long likeCount;
        public long subscriberCount;
        public String hlsUrl = "";
        public String dashUrl = "";
        public String bestAudioUrl = "";
        public DashMeta bestAudioDashMeta;
        public String selectedAudioLabel = "Original";
        public final List<AudioTrackInfo> audioTracks = new ArrayList<>();
        public final List<StreamFormat> audioFormats = new ArrayList<>();
        public final List<StreamFormat> formats = new ArrayList<>();
        public final List<SubtitleTrack> subtitles = new ArrayList<>();
        public final List<ChapterItem> chapters = new ArrayList<>();
        public final List<VideoItem> related = new ArrayList<>();
        public transient FeedPage relatedPage;
    }

    public static final class CommentItem implements Serializable {
        public String author = "";
        public String avatarUrl = "";
        public String authorUrl = "";
        public String text = "";
        public String published = "";
        public String textualLikeCount = "";
        public int likeCount;
        public int replyCount;
        public boolean isCreator;
        public boolean isPinned;
        public boolean isHearted;
        public boolean isVerified;
        public transient Object repliesPage;
    }

    public static final class RemotePlaylistItem implements Serializable {
        public String name = "";
        public String url = "";
        public String thumbnailUrl = "";
        public String uploaderName = "";
        public String uploaderUrl = "";
        public String uploaderAvatarUrl = "";
        public long streamCount;
    }

    public static final class ChannelData implements Serializable {
        public String name = "";
        public String url = "";
        public String handle = "";
        public String description = "";
        public String avatarUrl = "";
        public String bannerUrl = "";
        public long subscriberCount;
        public boolean verified;
        public final List<VideoItem> videos = new ArrayList<>();
        public final List<RemotePlaylistItem> playlists = new ArrayList<>();
        public transient FeedPage videosPage;
        public transient Object playlistsTabHandler;
    }

    public static final class PlaylistData implements Serializable {
        public long id;
        public String name = "";
        public String coverUrl = "";
        public int videoCount;
        public final List<VideoItem> items = new ArrayList<>();
    }

    public static final class DownloadItem implements Serializable {
        public static final int STATUS_QUEUED = 0;
        public static final int STATUS_DOWNLOADING = 1;
        public static final int STATUS_PAUSED = 2;
        public static final int STATUS_COMPLETED = 3;
        public static final int STATUS_FAILED = 4;

        public String videoId = "";
        public String videoUrl = "";
        public String title = "";
        public String channelName = "";
        public String thumbnailUrl = "";
        public String qualityLabel = "720p";
        public String videoStreamUrl = "";
        public String audioStreamUrl = "";
        public String subtitleUrl = "";
        public boolean audioOnly;
        public boolean saveToPhoneStorage;
        public String localPath = "";
        public String localSubPath = "";
        public long totalBytes;
        public long downloadedBytes;
        public long speedBytesPerSec;
        public int status;
        public long durationSec;

        /** Completed percentage of this download, clamped to 0-100. */
        public int progressPercent() {
            if (totalBytes <= 0) {
                return 0;
    }
            long pct = (downloadedBytes * 100L) / totalBytes;
            if (pct < 0) {
                return 0;
    }
            return (int) Math.min(100L, pct);
    }
    }
    }
