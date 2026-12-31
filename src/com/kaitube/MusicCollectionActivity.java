package com.kaitube;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.PorterDuff;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.widget.EditText;
import java.util.Locale;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Flagship Hero Detail Screen for Albums, Artists, Playlists, Mood Categories,
 * Liked Songs, and Local Music Playlists.
 */
public class MusicCollectionActivity extends Activity {

    public static final String EXTRA_BROWSE_ID = "browse_id";
    public static final String EXTRA_PARAMS = "params";
    public static final String EXTRA_TITLE = "title";
    public static final String EXTRA_SUBTITLE = "subtitle";
    public static final String EXTRA_THUMB = "thumb";
    public static final String EXTRA_TYPE = "type";
    public static final String EXTRA_LOCAL_MODE = "local_mode"; // "liked" or "playlist"
    public static final String EXTRA_LOCAL_PLAYLIST_ID = "local_playlist_id";
    public static final String EXTRA_ACCENT_COLOR = "accent_color";
    public static final String EXTRA_IS_SEE_ALL = "is_see_all";
    public static final String EXTRA_ARTIST_NAME = "artist_name";
    public static final String EXTRA_SECTION_KIND = "section_kind";

    private static volatile List<MusicModels.Track> pendingSeeAllTracks = null;
    private static final ExecutorService IO = Executors.newCachedThreadPool();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private LinearLayout root;
    private LinearLayout body;
    private MiniPlayerHost miniPlayerHost;
    private String historySearchQuery = "";
    private String browseId;
    private String params;
    private String initialTitle;
    private String initialSubtitle;
    private String initialThumb;
    private int itemType;
    private String localMode;
    private long localPlaylistId;
    private int heroTintColor;
    private boolean isSeeAll;
    private String artistNameExtra;
    private String sectionKindExtra;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ThemeManager.styleWindow(this);

        browseId = getIntent().getStringExtra(EXTRA_BROWSE_ID);
        params = getIntent().getStringExtra(EXTRA_PARAMS);
        initialTitle = getIntent().getStringExtra(EXTRA_TITLE);
        initialSubtitle = getIntent().getStringExtra(EXTRA_SUBTITLE);
        initialThumb = getIntent().getStringExtra(EXTRA_THUMB);
        itemType = getIntent().getIntExtra(EXTRA_TYPE, MusicModels.TYPE_PLAYLIST);
        localMode = getIntent().getStringExtra(EXTRA_LOCAL_MODE);
        localPlaylistId = getIntent().getLongExtra(EXTRA_LOCAL_PLAYLIST_ID, -1);
        heroTintColor = getIntent().getIntExtra(EXTRA_ACCENT_COLOR, ThemeManager.accent(this));
        isSeeAll = getIntent().getBooleanExtra(EXTRA_IS_SEE_ALL, false);
        artistNameExtra = getIntent().getStringExtra(EXTRA_ARTIST_NAME);
        sectionKindExtra = getIntent().getStringExtra(EXTRA_SECTION_KIND);

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(ThemeManager.bgColor(this));

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(true);

        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, 0, 0, UiKit.dp(this, 96));
        scroll.addView(body);

        FrameLayout screenWrap = new FrameLayout(this);
        screenWrap.setBackgroundColor(ThemeManager.bgColor(this));
        screenWrap.addView(scroll, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        View statusScrim = new View(this);
        int bgCol = ThemeManager.bgColor(this);
        android.graphics.drawable.GradientDrawable scrimBg = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{ThemeManager.withAlpha(bgCol, 225), ThemeManager.withAlpha(bgCol, 130), 0x00000000});
        statusScrim.setBackground(scrimBg);
        screenWrap.addView(statusScrim, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, UiKit.statusBarHeight(this) + UiKit.dp(this, 10)));

        root.addView(screenWrap, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT));
        setContentView(root);
        miniPlayerHost = MiniPlayerHost.attach(this);

        loadContent();
    }

    private final MusicDownloadManager.ProgressListener offlineDlListener = new MusicDownloadManager.ProgressListener() {
    @Override
        public void onMusicDownloadsChanged() {
            if ("offline".equals(localMode) && !isFinishing()) {
        loadContent();
    }
    }
    };

    @Override
    protected void onResume() {
        super.onResume();
        if ("offline".equals(localMode)) {
            MusicDownloadManager.get(this).addListener(offlineDlListener);
        }
        if (localMode != null && !localMode.isEmpty()) {
            loadContent();
        }
        if (miniPlayerHost != null) miniPlayerHost.onResume();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (miniPlayerHost != null) miniPlayerHost.onPause();
        if ("offline".equals(localMode)) {
            MusicDownloadManager.get(this).removeListener(offlineDlListener);
        }
    }

    @Override
    protected void onDestroy() {
        if (miniPlayerHost != null) miniPlayerHost.onDestroy();
        super.onDestroy();
    }

    private void loadContent() {
        body.removeAllViews();

        if ("liked".equals(localMode)) {
            List<MusicModels.Track> liked = KaiTubeDb.get(this).getLikedSongs();
            MusicModels.CollectionDetails d = new MusicModels.CollectionDetails();
            d.title = "Liked Songs";
            d.subtitle = liked.size() + (liked.size() == 1 ? " song" : " songs") + " • Local Library";
            d.type = MusicModels.TYPE_PLAYLIST;
            d.tracks.addAll(liked);
            renderDetails(d, true);
            return;
    }

        if ("offline".equals(localMode)) {
            final MusicDownloadManager dlMgr = MusicDownloadManager.get(this);
            List<MusicModels.Track> offline = dlMgr.getOfflineTracks();
            List<MusicDownloadManager.ActiveDownload> activeDls = dlMgr.getActiveDownloads();
            long bytes = dlMgr.getTotalOfflineBytes();
            MusicModels.CollectionDetails d = new MusicModels.CollectionDetails();
            d.title = "Offline Music";
            d.subtitle = offline.size() + (offline.size() == 1 ? " song" : " songs")
                    + (bytes > 0 ? " • " + UiKit.formatBytes(bytes) : "")
                    + (!activeDls.isEmpty() ? (" • " + activeDls.size() + " downloading") : " • Plays without internet");
            d.thumb = offline.isEmpty() ? "" : offline.get(0).highResThumb();
            d.type = MusicModels.TYPE_PLAYLIST;
            d.tracks.addAll(offline);
            heroTintColor = 0xFF10B981;
            renderDetails(d, false);

            // Show live "Downloading Now" cards right below the hero header
            if (!activeDls.isEmpty()) {
                LinearLayout dlSection = new LinearLayout(this);
                dlSection.setOrientation(LinearLayout.VERTICAL);
                dlSection.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 8), UiKit.dp(this, 16), UiKit.dp(this, 6));
                TextView hdr = UiKit.label(this, "DOWNLOADING NOW", 11.5f,
                        0xFF10B981, UiKit.fontBold(this));
                hdr.setLetterSpacing(0.08f);
                hdr.setPadding(0, 0, 0, UiKit.dp(this, 6));
                dlSection.addView(hdr);

                for (final MusicDownloadManager.ActiveDownload ad : activeDls) {
                    LinearLayout card = new LinearLayout(this);
                    card.setOrientation(LinearLayout.VERTICAL);
                    card.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 10), UiKit.dp(this, 12), UiKit.dp(this, 10));
                    card.setBackground(UiKit.roundedRect(ThemeManager.surfaceColor(this),
                            UiKit.dp(this, 14), ThemeManager.lineColor(this), 1));
                    LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                    clp.bottomMargin = UiKit.dp(this, 8);

                    LinearLayout row = new LinearLayout(this);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);

                    LinearLayout tcol = new LinearLayout(this);
                    tcol.setOrientation(LinearLayout.VERTICAL);
                    TextView tvT = UiKit.label(this, ad.title, 13.5f,
                            ThemeManager.textPrimary(this), UiKit.fontSemiBold(this));
                    tvT.setSingleLine(true);
                    TextView tvS = UiKit.label(this, ad.statusText, 11.5f,
                            ThemeManager.textMuted(this), UiKit.fontRegular(this));
                    tcol.addView(tvT);
                    tcol.addView(tvS);
                    row.addView(tcol, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

                    ImageView cancelBtn = UiKit.iconButton(this, R.drawable.ic_close, 18, 34,
                            ThemeManager.textMuted(this), new Runnable() {
    @Override
                                public void run() {
                                    dlMgr.cancelDownload(ad.videoId);
    }
                            });
                    row.addView(cancelBtn);
                    card.addView(row);

                    ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
                    pb.setMax(100);
                    pb.setIndeterminate(ad.totalBytes <= 0);
                    pb.setProgress(ad.percent);
                    LinearLayout.LayoutParams pblp = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, UiKit.dp(this, 6));
                    pblp.topMargin = UiKit.dp(this, 8);
                    card.addView(pb, pblp);

                    dlSection.addView(card, clp);
    }
                int insertAt = Math.min(1, body.getChildCount());
                body.addView(dlSection, insertAt);
    }
            return;
    }

        if ("history".equals(localMode)) {
            renderMusicHistoryMode();
            return;
        }

        if ("playlist".equals(localMode) && localPlaylistId > 0) {
            List<MusicModels.Track> tracks = KaiTubeDb.get(this).getMusicPlaylistTracks(localPlaylistId);
            MusicModels.CollectionDetails d = new MusicModels.CollectionDetails();
            d.title = initialTitle != null ? initialTitle : "Playlist";
            d.subtitle = tracks.size() + (tracks.size() == 1 ? " song" : " songs") + " • Local Playlist";
            d.thumb = tracks.isEmpty() ? "" : tracks.get(0).highResThumb();
            d.type = MusicModels.TYPE_PLAYLIST;
            d.tracks.addAll(tracks);
            renderDetails(d, false);
            return;
    }

        // Show hero skeleton immediately while loading remote YouTube Music details
        renderHeroHeader(initialTitle != null ? initialTitle : "Loading...",
                initialSubtitle != null ? initialSubtitle : "",
                initialThumb, itemType, null, false);
        body.addView(MusicUiBuilder.musicLoadingSkeleton(this));

        if (isSeeAll && "songs".equals(sectionKindExtra) && pendingSeeAllTracks != null && !pendingSeeAllTracks.isEmpty()) {
            List<MusicModels.Track> fullTracks = new ArrayList<>(pendingSeeAllTracks);
            pendingSeeAllTracks = null;
            MusicModels.CollectionDetails d = new MusicModels.CollectionDetails();
            d.title = initialTitle != null ? initialTitle : "Top Songs";
            d.subtitle = fullTracks.size() + " songs";
            d.thumb = initialThumb != null ? initialThumb : (fullTracks.isEmpty() ? "" : fullTracks.get(0).highResThumb());
            d.type = MusicModels.TYPE_PLAYLIST;
            d.tracks.addAll(fullTracks);
            renderDetails(d, false);
            return;
    }

        IO.execute(new Runnable() {
    @Override
                                public void run() {
                try {
                    if (!isSeeAll && params != null && !params.isEmpty()) {
                        // Mood / Genre category browse
                        final MusicModels.HomeFeed feed = MusicInnerTubeClient.get(MusicCollectionActivity.this)
                                .fetchHome(browseId, params, false);
                        mainHandler.post(new Runnable() {
    @Override
                                public void run() {
                                if (isFinishing()) return;
                                renderMoodFeed(feed);
    }
                            });
                    } else {
                        MusicInnerTubeClient client = MusicInnerTubeClient.get(MusicCollectionActivity.this);
                        MusicModels.CollectionDetails details = (browseId != null && !browseId.isEmpty())
                                ? client.fetchCollectionDetails(browseId, params, itemType)
                                : new MusicModels.CollectionDetails();

                        // Guaranteed non-empty fallback for Artist "See all" (Videos / Albums / Singles / Songs)
                        if (isSeeAll && details.tracks.isEmpty() && details.shelves.isEmpty()
                                && artistNameExtra != null && !artistNameExtra.trim().isEmpty()) {
                            String aLow = artistNameExtra.trim().toLowerCase(java.util.Locale.US);
                            if ("videos".equals(sectionKindExtra)) {
                                MusicModels.SearchResults vr = client.search(
                                        artistNameExtra + " official music video", MusicInnerTubeClient.FILTER_VIDEO);
                                if (vr != null && vr.tracks != null) {
                                    for (MusicModels.Track t : vr.tracks) {
                                        if (t == null || t.videoId == null || t.videoId.isEmpty()) continue;
                                        String meta = ((t.artist != null ? t.artist : "") + " " + (t.title != null ? t.title : "")).toLowerCase(java.util.Locale.US);
                                        if (!meta.contains(aLow)) continue;
                                        t.isVideo = true;
                                        details.tracks.add(t);
    }
    }
                            } else if ("albums".equals(sectionKindExtra) || "singles".equals(sectionKindExtra)) {
                                MusicModels.SearchResults ar = client.search(
                                        artistNameExtra + " album", MusicInnerTubeClient.FILTER_ALBUM);
                                if (ar != null && !ar.collections.isEmpty()) {
                                    MusicModels.HomeShelf sh = new MusicModels.HomeShelf();
                                    sh.title = "albums".equals(sectionKindExtra) ? "Albums" : "Singles & EPs";
                                    for (MusicModels.CollectionItem ci : ar.collections) {
                                        if (ci == null || MusicInnerTubeClient.isGenericCompilationAlbum(ci.title, ci.subtitle)) continue;
                                        sh.items.add(ci);
    }
                                    if (!sh.items.isEmpty()) details.shelves.add(sh);
    }
                    } else {
                                MusicModels.SearchResults sr = client.search(
                                        artistNameExtra + " songs", MusicInnerTubeClient.FILTER_SONG);
                                if (sr != null && sr.tracks != null) {
                                    details.tracks.addAll(sr.tracks);
    }
    }
    }

                        // Filter out generic compilation spam on "See all" Albums/Singles pages too
                        if (isSeeAll && ("albums".equals(sectionKindExtra) || "singles".equals(sectionKindExtra))) {
                            for (MusicModels.HomeShelf sh : details.shelves) {
                                List<MusicModels.CollectionItem> clean = new ArrayList<>();
                                for (MusicModels.CollectionItem ci : sh.items) {
                                    if (ci != null && !MusicInnerTubeClient.isGenericCompilationAlbum(ci.title, ci.subtitle)) {
                                        clean.add(ci);
    }
    }
                                sh.items.clear();
                                sh.items.addAll(clean);
    }
    }

                        final MusicModels.CollectionDetails finalDetails = details;
                        mainHandler.post(new Runnable() {
    @Override
                                public void run() {
                                if (isFinishing()) return;
                                if (finalDetails.title.isEmpty() && initialTitle != null) finalDetails.title = initialTitle;
                                if (finalDetails.subtitle.isEmpty() && initialSubtitle != null) finalDetails.subtitle = initialSubtitle;
                                if (finalDetails.thumb.isEmpty() && initialThumb != null) finalDetails.thumb = initialThumb;
                                if (finalDetails.thumb.isEmpty() && !finalDetails.tracks.isEmpty()) {
                                    finalDetails.thumb = finalDetails.tracks.get(0).highResThumb();
    }
                                renderDetails(finalDetails, false);
    }
                            });
    }
                } catch (final Exception e) {
                        mainHandler.post(new Runnable() {
    @Override
                                public void run() {
                                if (isFinishing()) return;
        body.removeAllViews();
                            renderHeroHeader(initialTitle != null ? initialTitle : "Music",
                                    "Could not load details", initialThumb, itemType, null, false);
                            TextView err = UiKit.label(MusicCollectionActivity.this,
                                    "Tap to retry (" + e.getMessage() + ")", 13f,
                                    ThemeManager.textMuted(MusicCollectionActivity.this),
                                    UiKit.fontMedium(MusicCollectionActivity.this));
                            err.setGravity(Gravity.CENTER);
                            err.setPadding(UiKit.dp(MusicCollectionActivity.this, 24),
                                    UiKit.dp(MusicCollectionActivity.this, 24),
                                    UiKit.dp(MusicCollectionActivity.this, 24),
                                    UiKit.dp(MusicCollectionActivity.this, 24));
                            err.setOnClickListener(new View.OnClickListener() {
    @Override
                                public void onClick(View v) {
        loadContent();
    }
                            });
                            body.addView(err);
    }
                            });
    }
    }
                            });
    }

    private void renderHeroHeader(String title, String subtitle, String thumb, int type,
                                  final List<MusicModels.Track> tracks, boolean isLikedSpecial) {
        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setGravity(Gravity.CENTER_HORIZONTAL);
        hero.setBackground(MusicUiBuilder.heroBackdrop(heroTintColor, ThemeManager.bgColor(this)));
        hero.setPadding(UiKit.dp(this, 16), UiKit.statusBarHeight(this) + UiKit.dp(this, 10),
                UiKit.dp(this, 16), UiKit.dp(this, 18));

        // Top back row
        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        ImageView backBtn = UiKit.iconButton(this, R.drawable.ic_back, 21, 40,
                ThemeManager.textPrimary(this), new Runnable() {
    @Override
                                public void run() {
                        finish();
                        AnimKit.transitionPop(MusicCollectionActivity.this);
    }
                            });
        topRow.addView(backBtn);
        hero.addView(topRow, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        // Cover art / Artist portrait / Liked Songs heart badge
        final boolean isArtist = (type == MusicModels.TYPE_ARTIST);
        int artSize = UiKit.dp(this, isArtist ? 156 : 184);
        final int radius = isArtist ? artSize / 2 : UiKit.dp(this, 18);

        FrameLayout artWrap = new FrameLayout(this);
        artWrap.setElevation(UiKit.dp(this, 14));
        artWrap.setClipToOutline(true);
        artWrap.setOutlineProvider(new ViewOutlineProvider() {
    @Override
            public void getOutline(View view, Outline outline) {
                if (isArtist) outline.setOval(0, 0, view.getWidth(), view.getHeight());
                else outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
    }
                            });

        if (isLikedSpecial) {
            artWrap.setBackground(UiKit.roundedRect(ThemeManager.accent(this), radius, 0, 0));
            ImageView heart = UiKit.iconView(this, R.drawable.ic_heart_filled, 64, Color.WHITE);
            FrameLayout.LayoutParams hlp = new FrameLayout.LayoutParams(
                    UiKit.dp(this, 64), UiKit.dp(this, 64));
            hlp.gravity = Gravity.CENTER;
            artWrap.addView(heart, hlp);
                    } else {
            artWrap.setBackgroundColor(ThemeManager.surfaceColor(this));
            ImageView img = new ImageView(this);
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            if (thumb != null && !thumb.isEmpty()) {
                ImageLoader.load(img, thumb);
                    } else {
                img.setImageResource(R.drawable.ic_music);
                img.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
                img.setColorFilter(ThemeManager.textMuted(this), PorterDuff.Mode.SRC_IN);
                int pad = UiKit.dp(this, 48);
                img.setPadding(pad, pad, pad, pad);
    }
            artWrap.addView(img, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
    }

        LinearLayout.LayoutParams awp = new LinearLayout.LayoutParams(artSize, artSize);
        awp.topMargin = UiKit.dp(this, 8);
        hero.addView(artWrap, awp);

        // Title
        TextView titleTv = UiKit.label(this, title == null ? "" : title, 22f,
                ThemeManager.textPrimary(this), UiKit.fontBold(this));
        titleTv.setGravity(Gravity.CENTER_HORIZONTAL);
        titleTv.setMaxLines(2);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = UiKit.dp(this, 16);
        hero.addView(titleTv, tlp);

        // Subtitle
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView subTv = UiKit.label(this, subtitle, 13f,
                            ThemeManager.textMuted(this), UiKit.fontRegular(this));
            subTv.setGravity(Gravity.CENTER_HORIZONTAL);
            subTv.setMaxLines(2);
            subTv.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            slp.topMargin = UiKit.dp(this, 4);
            hero.addView(subTv, slp);
    }

        // Subscribe button (Artists) or Save to Library button (Online Playlists & Albums)
        final boolean isRemote = (localMode == null || localMode.isEmpty())
                && browseId != null && !browseId.isEmpty()
                && (params == null || params.isEmpty());
        if (isRemote && isArtist) {
            final String artistName = (title != null && !title.isEmpty()) ? title
                    : (initialTitle != null ? initialTitle : "Artist");
            final String artistThumb = (thumb != null && !thumb.isEmpty()) ? thumb
                    : (initialThumb != null ? initialThumb : "");
            final String artistSub = (subtitle != null && !subtitle.isEmpty()) ? subtitle
                    : (initialSubtitle != null ? initialSubtitle : "Artist");
            final LinearLayout subPill = buildTogglePill(
                    KaiTubeDb.get(this).isArtistSubscribed(browseId),
                    R.drawable.ic_check, "Subscribed",
                    R.drawable.ic_bell, "Subscribe");
            subPill.setOnClickListener(new View.OnClickListener() {
    @Override
                                public void onClick(View v) {
                    boolean nowSub = KaiTubeDb.get(MusicCollectionActivity.this)
                            .toggleSubscribeArtist(browseId, artistName, artistThumb, artistSub);
                    updateTogglePill(subPill, nowSub,
                    R.drawable.ic_check, "Subscribed",
                    R.drawable.ic_bell, "Subscribe");
                    MusicHubController.markExploreDirty();
                    Toast.makeText(MusicCollectionActivity.this,
                            nowSub ? ("Subscribed to " + artistName) : ("Unsubscribed from " + artistName),
                            Toast.LENGTH_SHORT).show();
    }
                            });
            LinearLayout.LayoutParams splp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, UiKit.dp(this, 38));
            splp.topMargin = UiKit.dp(this, 12);
            hero.addView(subPill, splp);
        } else if (isRemote && (type == MusicModels.TYPE_PLAYLIST || type == MusicModels.TYPE_ALBUM)) {
            final String colTitle = (title != null && !title.isEmpty()) ? title
                    : (initialTitle != null ? initialTitle : "Playlist");
            final String colThumb = (thumb != null && !thumb.isEmpty()) ? thumb
                    : (initialThumb != null ? initialThumb : "");
            final String colSub = (subtitle != null && !subtitle.isEmpty()) ? subtitle
                    : (initialSubtitle != null ? initialSubtitle : (type == MusicModels.TYPE_ALBUM ? "Album" : "Playlist"));
            final int colType = type;
            final LinearLayout savePill = buildTogglePill(
                    KaiTubeDb.get(this).isPlaylistSaved(browseId),
                    R.drawable.ic_check, "Saved in Library",
                    R.drawable.ic_bookmark, "Save to Library");
            savePill.setOnClickListener(new View.OnClickListener() {
    @Override
                                public void onClick(View v) {
                    boolean nowSaved = KaiTubeDb.get(MusicCollectionActivity.this)
                            .toggleSavePlaylist(browseId, colTitle, colSub, colThumb, colType);
                    updateTogglePill(savePill, nowSaved,
                    R.drawable.ic_check, "Saved in Library",
                    R.drawable.ic_bookmark, "Save to Library");
                    Toast.makeText(MusicCollectionActivity.this,
                            nowSaved ? "Saved to Music Library" : "Removed from Music Library",
                            Toast.LENGTH_SHORT).show();
    }
                            });
            LinearLayout.LayoutParams splp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, UiKit.dp(this, 38));
            splp.topMargin = UiKit.dp(this, 12);
            hero.addView(savePill, splp);
    }

        // Play All + Shuffle action pills
        if (tracks != null && !tracks.isEmpty()) {
            LinearLayout actions = new LinearLayout(this);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            actions.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            alp.topMargin = UiKit.dp(this, 18);

            LinearLayout playBtn = heroActionButton(R.drawable.ic_play, "Play all", true, new Runnable() {
    @Override
                                public void run() {
                    MusicUiBuilder.playTrack(MusicCollectionActivity.this, tracks.get(0), tracks, 0);
    }
                            });
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(0, UiKit.dp(this, 44), 1f);
            plp.setMarginEnd(UiKit.dp(this, 10));
            actions.addView(playBtn, plp);

            LinearLayout shuffleBtn = heroActionButton(R.drawable.ic_shuffle, "Shuffle", false, new Runnable() {
    @Override
                                public void run() {
                    List<MusicModels.Track> shuffled = new ArrayList<>(tracks);
                    Collections.shuffle(shuffled);
                    MusicUiBuilder.playTrack(MusicCollectionActivity.this, shuffled.get(0), shuffled, 0);
    }
                            });
            actions.addView(shuffleBtn, new LinearLayout.LayoutParams(0, UiKit.dp(this, 44), 1f));

            hero.addView(actions, alp);
    }

        body.addView(hero);
    }

    private LinearLayout buildTogglePill(boolean active, int activeIcon, String activeText,
                                         int inactiveIcon, String inactiveText) {
        LinearLayout pill = new LinearLayout(this);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER);
        pill.setPadding(UiKit.dp(this, 18), 0, UiKit.dp(this, 18), 0);
        ImageView iv = new ImageView(this);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(UiKit.dp(this, 16), UiKit.dp(this, 16));
        ilp.setMarginEnd(UiKit.dp(this, 7));
        pill.addView(iv, ilp);
        TextView tv = UiKit.label(this, "", 13.5f, ThemeManager.textPrimary(this), UiKit.fontSemiBold(this));
        pill.addView(tv);
        updateTogglePill(pill, active, activeIcon, activeText, inactiveIcon, inactiveText);
        AnimKit.applyPressScale(pill);
        return pill;
    }

    private void updateTogglePill(LinearLayout pill, boolean active, int activeIcon, String activeText,
                                         int inactiveIcon, String inactiveText) {
        int accent = ThemeManager.accent(this);
        int bg = active ? ThemeManager.surfaceColor(this) : accent;
        int border = active ? accent : 0;
        int fg = active ? ThemeManager.textPrimary(this) : MusicHubController.contrastInkFor(accent);
        pill.setBackground(UiKit.roundedRect(bg, UiKit.dp(this, 19), active ? 1 : 0, border));
        ImageView iv = (ImageView) pill.getChildAt(0);
        TextView tv = (TextView) pill.getChildAt(1);
        iv.setImageResource(active ? activeIcon : inactiveIcon);
        iv.setColorFilter(active ? accent : fg, PorterDuff.Mode.SRC_IN);
        tv.setText(active ? activeText : inactiveText);
        tv.setTextColor(fg);
    }

    private LinearLayout heroActionButton(int iconRes, String label, boolean primary, final Runnable onClick) {
        LinearLayout btn = new LinearLayout(this);
        btn.setOrientation(LinearLayout.HORIZONTAL);
        btn.setGravity(Gravity.CENTER);
        btn.setBackground(primary
                ? UiKit.roundedRect(ThemeManager.accent(this), UiKit.dp(this, 22), 0, 0)
                : UiKit.roundedRect(ThemeManager.surfaceColor(this), UiKit.dp(this, 22),
                1, ThemeManager.lineColor(this)));

        int fg = primary ? MusicHubController.contrastInkFor(ThemeManager.accent(this)) : ThemeManager.textPrimary(this);
        ImageView iv = UiKit.iconView(this, iconRes, 18, fg);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                UiKit.dp(this, 18), UiKit.dp(this, 18));
        ilp.setMarginEnd(UiKit.dp(this, 8));
        btn.addView(iv, ilp);

        TextView tv = UiKit.label(this, label, 14f, fg, UiKit.fontSemiBold(this));
        btn.addView(tv);

        btn.setOnClickListener(new View.OnClickListener() {
    @Override
                                public void onClick(View v) {
                if (onClick != null) onClick.run();
    }
                            });
        AnimKit.applyPressScale(btn);
        return btn;
    }

    private void renderMusicHistoryMode() {
        body.removeAllViews();
        final List<MusicModels.Track> history = KaiTubeDb.get(this).getMusicHistory(KaiTubeDb.MAX_MUSIC_HISTORY);
        heroTintColor = 0xFF38BDF8;

        String thumb = history.isEmpty() ? "" : history.get(0).highResThumb();
        String sub = history.isEmpty()
                ? "Songs you listen to appear here"
                : history.size() + (history.size() == 1 ? " song" : " songs") + " • Top 200 recent";
        renderHeroHeader("History", sub, thumb, MusicModels.TYPE_PLAYLIST, history, false);

        // Search bar + Clear all action row
        LinearLayout toolsRow = new LinearLayout(this);
        toolsRow.setOrientation(LinearLayout.HORIZONTAL);
        toolsRow.setGravity(Gravity.CENTER_VERTICAL);
        toolsRow.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 8), UiKit.dp(this, 16), UiKit.dp(this, 10));

        LinearLayout searchField = new LinearLayout(this);
        searchField.setOrientation(LinearLayout.HORIZONTAL);
        searchField.setGravity(Gravity.CENTER_VERTICAL);
        searchField.setBackground(UiKit.roundedRect(ThemeManager.surfaceColor(this), UiKit.dp(this, 12),
                1, ThemeManager.lineColor(this)));
        searchField.setPadding(UiKit.dp(this, 12), 0, UiKit.dp(this, 8), 0);
        LinearLayout.LayoutParams sflp = new LinearLayout.LayoutParams(0, UiKit.dp(this, 40), 1f);
        sflp.setMarginEnd(UiKit.dp(this, 8));
        searchField.addView(UiKit.iconView(this, R.drawable.ic_search, 16, ThemeManager.textMuted(this)));

        final EditText input = new EditText(this);
        input.setHint("Search history");
        input.setText(historySearchQuery);
        input.setSelection(historySearchQuery.length());
        input.setHintTextColor(ThemeManager.textMuted(this));
        input.setTextColor(ThemeManager.textPrimary(this));
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        input.setTypeface(UiKit.fontRegular(this));
        input.setSingleLine(true);
        input.setBackground(null);
        input.setPadding(UiKit.dp(this, 8), 0, UiKit.dp(this, 4), 0);
        input.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));
        searchField.addView(input);
        toolsRow.addView(searchField, sflp);

        TextView clearBtn = UiKit.pillButton(this, "Clear", false);
        clearBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (history.isEmpty()) return;
                UiKit.showBottomSheet(MusicCollectionActivity.this, "Clear Music History?",
                        "This removes all " + history.size() + " songs from your Music History.",
                        new UiKit.SheetContentBuilder() {
                            @Override
                            public void build(LinearLayout sheetBody, final android.app.Dialog d) {
                                sheetBody.addView(UiKit.sheetRow(MusicCollectionActivity.this, R.drawable.ic_trash,
                                        "Clear all history", "Cannot be undone", null, false, new Runnable() {
                                            @Override
                                            public void run() {
                                                d.dismiss();
                                                KaiTubeDb.get(MusicCollectionActivity.this).clearMusicHistory();
                                                historySearchQuery = "";
                                                Toast.makeText(MusicCollectionActivity.this, "Music history cleared", Toast.LENGTH_SHORT).show();
                                                renderMusicHistoryMode();
                                            }
                                        }));
                            }
                        });
            }
        });
        toolsRow.addView(clearBtn);
        body.addView(toolsRow);

        final LinearLayout listContainer = new LinearLayout(this);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        body.addView(listContainer);

        final Runnable populateList = new Runnable() {
            @Override
            public void run() {
                listContainer.removeAllViews();
                String q = historySearchQuery != null ? historySearchQuery.trim().toLowerCase(Locale.ENGLISH) : "";
                int shown = 0;
                for (int i = 0; i < history.size(); i++) {
                    final int idx = i;
                    final MusicModels.Track t = history.get(i);
                    if (!q.isEmpty()) {
                        String hay = ((t.title != null ? t.title : "") + " "
                                + (t.artist != null ? t.artist : "")).toLowerCase(Locale.ENGLISH);
                        if (!hay.contains(q)) continue;
                    }
                    LinearLayout rowWrap = new LinearLayout(MusicCollectionActivity.this);
                    rowWrap.setOrientation(LinearLayout.HORIZONTAL);
                    rowWrap.setGravity(Gravity.CENTER_VERTICAL);

                    LinearLayout row = MusicUiBuilder.trackRow(MusicCollectionActivity.this, t, i + 1, false,
                            new MusicUiBuilder.OnTrackClick() {
                                @Override
                                public void onClick(MusicModels.Track clicked) {
                                    MusicUiBuilder.playTrack(MusicCollectionActivity.this, clicked, history, idx);
                                    if (miniPlayerHost != null) miniPlayerHost.refresh();
                                }
                            },
                            new MusicUiBuilder.OnTrackClick() {
                                @Override
                                public void onClick(MusicModels.Track clicked) {
                                    MusicUiBuilder.showTrackMenu(MusicCollectionActivity.this, clicked, new Runnable() {
                                        @Override
                                        public void run() {
                                            renderMusicHistoryMode();
                                        }
                                    });
                                }
                            });
                    row.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                    rowWrap.addView(row);

                    ImageView delBtn = UiKit.iconButton(MusicCollectionActivity.this, R.drawable.ic_close, 15, 34,
                            ThemeManager.textMuted(MusicCollectionActivity.this), new Runnable() {
                                @Override
                                public void run() {
                                    KaiTubeDb.get(MusicCollectionActivity.this).deleteMusicHistoryItem(t.videoId);
                                    renderMusicHistoryMode();
                                }
                            });
                    LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                            UiKit.dp(MusicCollectionActivity.this, 34), UiKit.dp(MusicCollectionActivity.this, 34));
                    dlp.setMarginEnd(UiKit.dp(MusicCollectionActivity.this, 6));
                    rowWrap.addView(delBtn, dlp);

                    listContainer.addView(rowWrap);
                    shown++;
                }

                if (shown == 0) {
                    TextView empty = UiKit.label(MusicCollectionActivity.this,
                            q.isEmpty() ? "No listening history yet." : "No matching songs in history.",
                            13.5f, ThemeManager.textMuted(MusicCollectionActivity.this), UiKit.fontRegular(MusicCollectionActivity.this));
                    empty.setGravity(Gravity.CENTER);
                    empty.setPadding(UiKit.dp(MusicCollectionActivity.this, 24), UiKit.dp(MusicCollectionActivity.this, 48),
                            UiKit.dp(MusicCollectionActivity.this, 24), UiKit.dp(MusicCollectionActivity.this, 24));
                    listContainer.addView(empty);
                }
            }
        };

        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                historySearchQuery = s != null ? s.toString() : "";
                populateList.run();
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        populateList.run();
    }

    private void renderDetails(final MusicModels.CollectionDetails details, boolean isLikedSpecial) {
        body.removeAllViews();
        renderHeroHeader(details.title, details.subtitle, details.thumb,
                details.type, details.tracks, isLikedSpecial);

        if (!details.tracks.isEmpty()) {
            final boolean isArtistPage = (details.type == MusicModels.TYPE_ARTIST);
            if (isArtistPage) {
                // Artist Top Songs: Explore-style swipeable 4-row grid + "See all" for full vertical catalog!
                LinearLayout hdrRow = new LinearLayout(this);
                hdrRow.setOrientation(LinearLayout.HORIZONTAL);
                hdrRow.setGravity(Gravity.CENTER_VERTICAL);
                hdrRow.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 16), UiKit.dp(this, 16), UiKit.dp(this, 8));

                LinearLayout titleCol = new LinearLayout(this);
                titleCol.setOrientation(LinearLayout.VERTICAL);
                TextView subCnt = UiKit.label(this, details.tracks.size() + " SONGS", 10.5f,
                        ThemeManager.textMuted(this), UiKit.fontBold(this));
                subCnt.setLetterSpacing(0.08f);
                titleCol.addView(subCnt);
                TextView topTitle = UiKit.label(this, "Top Songs", 19.5f,
                ThemeManager.textPrimary(this), UiKit.fontBold(this));
                topTitle.setLetterSpacing(-0.02f);
                titleCol.addView(topTitle);
                hdrRow.addView(titleCol, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

                if (details.tracks.size() > 8) {
                    TextView seeAllSongs = UiKit.label(this, "See all", 12.5f,
                        ThemeManager.accent(this), UiKit.fontSemiBold(this));
                    seeAllSongs.setBackground(UiKit.roundedRect(ThemeManager.surfaceColor(this),
                UiKit.dp(this, 14), UiKit.dp(this, 1), ThemeManager.lineColor(this)));
                    seeAllSongs.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 5), UiKit.dp(this, 12), UiKit.dp(this, 5));
                    seeAllSongs.setOnClickListener(new View.OnClickListener() {
    @Override
                                public void onClick(View v) {
                            pendingSeeAllTracks = new ArrayList<>(details.tracks);
                            android.content.Intent i = new android.content.Intent(MusicCollectionActivity.this, MusicCollectionActivity.class);
                            i.putExtra(EXTRA_IS_SEE_ALL, true);
                            i.putExtra(EXTRA_SECTION_KIND, "songs");
                            i.putExtra(EXTRA_ARTIST_NAME, details.title);
                            i.putExtra(EXTRA_TITLE, details.title + " • Top Songs");
                            i.putExtra(EXTRA_SUBTITLE, details.tracks.size() + " songs");
                            i.putExtra(EXTRA_THUMB, details.thumb);
                i.putExtra(EXTRA_TYPE, MusicModels.TYPE_PLAYLIST);
                startActivity(i);
                AnimKit.transitionPush(MusicCollectionActivity.this);
    }
                            });
                    AnimKit.applyPressScale(seeAllSongs);
                    hdrRow.addView(seeAllSongs);
    }
                body.addView(hdrRow);

                List<MusicModels.Track> gridTracks = details.tracks.size() > 24
                        ? new ArrayList<>(details.tracks.subList(0, 24)) : details.tracks;
                body.addView(MusicUiBuilder.quickPicksGrid(this, gridTracks,
                        new MusicUiBuilder.OnTrackClick() {
    @Override
                    public void onClick(MusicModels.Track track) {
                        MusicUiBuilder.showTrackMenu(MusicCollectionActivity.this, track, null);
    }
                        }));
                    } else {
            final boolean showNumbers = (details.type == MusicModels.TYPE_ALBUM);
            final LinearLayout tracksWrap = new LinearLayout(this);
            tracksWrap.setOrientation(LinearLayout.VERTICAL);
            body.addView(tracksWrap, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
                for (int i = 0; i < details.tracks.size(); i++) {
                    tracksWrap.addView(buildCollectionTrackRow(details.tracks, details.tracks.get(i), i, showNumbers));
    }
    }
        } else if (details.shelves.isEmpty()) {
            TextView empty = UiKit.label(this,
                    isLikedSpecial ? "No liked songs yet. Tap the 3-dot menu on any song to like it."
                            : ("offline".equals(localMode)
                                ? "No offline songs yet. Tap the 3-dot menu on any song and choose Download for Offline Music."
                                : "No songs found in this collection."),
                    13.5f, ThemeManager.textMuted(this), UiKit.fontRegular(this));
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(UiKit.dp(this, 24), UiKit.dp(this, 32), UiKit.dp(this, 24), UiKit.dp(this, 32));
            body.addView(empty);
    }

        // Artist Albums / Singles / Videos / Related shelves (with "See all ->" full discography button)
        boolean singleFullGrid = details.tracks.isEmpty() && details.shelves.size() == 1
                && details.shelves.get(0).items.size() > 4;
        for (final MusicModels.HomeShelf shelf : details.shelves) {
            body.addView(buildShelfHeaderWithSeeAll(details.title, details.thumb, shelf));
            if (!shelf.items.isEmpty()) {
                if (singleFullGrid) {
                    body.addView(buildDiscographyGrid(shelf.items));
                    } else {
                body.addView(MusicUiBuilder.collectionCarousel(this, shelf.items,
                        new MusicUiBuilder.OnCollectionClick() {
    @Override
                            public void onClick(MusicModels.CollectionItem item) {
                                MusicUiBuilder.openCollection(MusicCollectionActivity.this, item);
    }
                        }));
    }
    }
    }
    }

    private void renderMoodFeed(MusicModels.HomeFeed feed) {
        body.removeAllViews();
        renderHeroHeader(initialTitle != null ? initialTitle : "Mood & Genre",
                "Curated playlists & tracks", null, MusicModels.TYPE_PLAYLIST, null, false);

        boolean singleGrid = feed.shelves.size() == 1 && feed.shelves.get(0).tracks.isEmpty()
                && feed.shelves.get(0).items.size() > 4;
        for (final MusicModels.HomeShelf shelf : feed.shelves) {
            if (shelf.title != null && !shelf.title.isEmpty()) {
            body.addView(MusicUiBuilder.sectionHeader(this, shelf.title, shelf.strapline));
    }
            if (!shelf.tracks.isEmpty()) {
                body.addView(MusicUiBuilder.quickPicksGrid(this, shelf.tracks, new MusicUiBuilder.OnTrackClick() {
    @Override
                    public void onClick(MusicModels.Track track) {
                        MusicUiBuilder.showTrackMenu(MusicCollectionActivity.this, track, null);
    }
                        }));
    }
            if (!shelf.items.isEmpty()) {
                if (singleGrid) {
                    body.addView(buildDiscographyGrid(shelf.items));
                    } else {
                body.addView(MusicUiBuilder.collectionCarousel(this, shelf.items,
                        new MusicUiBuilder.OnCollectionClick() {
    @Override
                            public void onClick(MusicModels.CollectionItem item) {
                                MusicUiBuilder.openCollection(MusicCollectionActivity.this, item);
    }
                        }));
    }
    }
    }
    }

    private View buildCollectionTrackRow(final List<MusicModels.Track> allTracks,
                                         final MusicModels.Track track,
                                         final int idx, boolean showNumbers) {
        return MusicUiBuilder.trackRow(this, track,
                showNumbers ? (idx + 1) : 0, false,
                        new MusicUiBuilder.OnTrackClick() {
    @Override
                            public void onClick(MusicModels.Track clicked) {
                                MusicUiBuilder.playTrack(MusicCollectionActivity.this,
                                clicked, allTracks, idx);
    }
                        },
                        new MusicUiBuilder.OnTrackClick() {
    @Override
                            public void onClick(MusicModels.Track clicked) {
                                MusicUiBuilder.showTrackMenu(MusicCollectionActivity.this, clicked, new Runnable() {
    @Override
                                public void run() {
                                        if (localMode != null) loadContent();
    }
                            });
    }
                            });
    }

    private View buildShelfHeaderWithSeeAll(final String artistOrColTitle, final String artistThumb, final MusicModels.HomeShelf shelf) {
        String lowTitle = shelf.title == null ? "" : shelf.title.toLowerCase(java.util.Locale.US);
        final String secKind = lowTitle.contains("video") ? "videos"
                : (lowTitle.contains("album") ? "albums"
                : (lowTitle.contains("single") || lowTitle.contains("ep") ? "singles"
                : (lowTitle.contains("playlist") ? "playlists" : "")));
        boolean canSeeAll = (shelf.moreBrowseId != null && !shelf.moreBrowseId.isEmpty())
                || ("videos".equals(secKind) && artistOrColTitle != null && !artistOrColTitle.isEmpty());
        if (!canSeeAll) {
            return MusicUiBuilder.sectionHeader(this, shelf.title, shelf.strapline);
    }
                    LinearLayout row = new LinearLayout(this);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 20), UiKit.dp(this, 16), UiKit.dp(this, 10));

        TextView titleTv = UiKit.label(this, shelf.title, 19.5f,
                ThemeManager.textPrimary(this), UiKit.fontBold(this));
        titleTv.setLetterSpacing(-0.02f);
        row.addView(titleTv, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView seeAll = UiKit.label(this, "See all", 12.5f,
                        ThemeManager.accent(this), UiKit.fontSemiBold(this));
        seeAll.setBackground(UiKit.roundedRect(ThemeManager.surfaceColor(this),
                UiKit.dp(this, 14), UiKit.dp(this, 1), ThemeManager.lineColor(this)));
        seeAll.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 5), UiKit.dp(this, 12), UiKit.dp(this, 5));
        seeAll.setOnClickListener(new View.OnClickListener() {
    @Override
                                public void onClick(View v) {
                            android.content.Intent i = new android.content.Intent(MusicCollectionActivity.this, MusicCollectionActivity.class);
                            i.putExtra(EXTRA_IS_SEE_ALL, true);
                i.putExtra(EXTRA_ARTIST_NAME, artistOrColTitle);
                i.putExtra(EXTRA_SECTION_KIND, secKind);
                if (shelf.moreBrowseId != null && !shelf.moreBrowseId.isEmpty()) {
                i.putExtra(EXTRA_BROWSE_ID, shelf.moreBrowseId);
    }
                if (shelf.moreParams != null && !shelf.moreParams.isEmpty()) {
                    i.putExtra(EXTRA_PARAMS, shelf.moreParams);
    }
                String fullTitle = (artistOrColTitle != null && !artistOrColTitle.isEmpty())
                        ? (artistOrColTitle + " • " + shelf.title) : shelf.title;
                i.putExtra(EXTRA_TITLE, fullTitle);
                i.putExtra(EXTRA_SUBTITLE, "videos".equals(secKind) ? "Music videos" : "Full discography");
                if (artistThumb != null && !artistThumb.isEmpty()) {
                    i.putExtra(EXTRA_THUMB, artistThumb);
    }
                i.putExtra(EXTRA_TYPE, MusicModels.TYPE_PLAYLIST);
                startActivity(i);
                AnimKit.transitionPush(MusicCollectionActivity.this);
    }
                            });
        AnimKit.applyPressScale(seeAll);
        row.addView(seeAll);
        return row;
    }

    private View buildDiscographyGrid(List<MusicModels.CollectionItem> items) {
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 4), UiKit.dp(this, 12), UiKit.dp(this, 12));
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int cardW = Math.max(UiKit.dp(this, 140), (screenW - UiKit.dp(this, 36)) / 2);

        LinearLayout row = null;
        for (int i = 0; i < items.size(); i++) {
            if (i % 2 == 0) {
                row = new LinearLayout(this);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                rlp.bottomMargin = UiKit.dp(this, 14);
                grid.addView(row, rlp);
    }
            final MusicModels.CollectionItem item = items.get(i);
                    LinearLayout card = new LinearLayout(this);
                    card.setOrientation(LinearLayout.VERTICAL);
            final int rad = UiKit.dp(this, 12);

        ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setBackgroundColor(ThemeManager.surfaceColor(this));
            iv.setClipToOutline(true);
            iv.setOutlineProvider(new ViewOutlineProvider() {
    @Override
            public void getOutline(View view, Outline outline) {
                    if (item.type == MusicModels.TYPE_ARTIST) {
                        outline.setOval(0, 0, view.getWidth(), view.getHeight());
                    } else {
                        outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), rad);
    }
    }
                            });
            if (item.thumb != null && !item.thumb.isEmpty()) {
                ImageLoader.load(iv, item.thumb);
    }
            card.addView(iv, new LinearLayout.LayoutParams(cardW, cardW));

            TextView tTv = UiKit.label(this, item.title, 13.5f,
                            ThemeManager.textPrimary(this), UiKit.fontSemiBold(this));
            tTv.setMaxLines(2);
            tTv.setEllipsize(android.text.TextUtils.TruncateAt.END);
            tTv.setPadding(UiKit.dp(this, 2), UiKit.dp(this, 7), UiKit.dp(this, 2), 0);
            card.addView(tTv);

            if (item.subtitle != null && !item.subtitle.isEmpty()) {
                TextView sTv = UiKit.label(this, item.subtitle, 12f,
                            ThemeManager.textMuted(this), UiKit.fontRegular(this));
                sTv.setSingleLine(true);
                sTv.setEllipsize(android.text.TextUtils.TruncateAt.END);
                sTv.setPadding(UiKit.dp(this, 2), UiKit.dp(this, 2), UiKit.dp(this, 2), 0);
                card.addView(sTv);
    }

            card.setOnClickListener(new View.OnClickListener() {
    @Override
                                public void onClick(View v) {
                                MusicUiBuilder.openCollection(MusicCollectionActivity.this, item);
    }
                            });
            AnimKit.applyPressScale(card);

            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            clp.setMarginStart(UiKit.dp(this, 4));
            clp.setMarginEnd(UiKit.dp(this, 4));
            row.addView(card, clp);
    }
        if (items.size() % 2 == 1 && row != null) {
            row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
    }
        return grid;
    }
    }
