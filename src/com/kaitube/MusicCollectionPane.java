package com.kaitube;

import android.content.Intent;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.PorterDuff;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.EditText;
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
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * In-window Single-Activity Pane for Music Collections:
 * Albums, Artists, Playlists, Mood Categories, Liked Songs, Offline Music,
 * Top-200 Music History, and Local Music Playlists.
 */
public class MusicCollectionPane extends AppPane {

    static volatile List<MusicModels.Track> pendingSeeAllTracks = null;
    private static final ExecutorService IO = Executors.newCachedThreadPool();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private LinearLayout root;
    private LinearLayout body;
    private static final int HISTORY_PAGE_SIZE = 25;
    private String historySearchQuery = "";
    private int historyVisibleLimit = HISTORY_PAGE_SIZE;
    private boolean skipFirstResume = true;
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

    public MusicCollectionPane(MainActivity act, Intent args) {
        super(act, args);
    }

    @Override
    public View onCreateView() {
        browseId = args.getStringExtra(MusicCollectionActivity.EXTRA_BROWSE_ID);
        params = args.getStringExtra(MusicCollectionActivity.EXTRA_PARAMS);
        initialTitle = args.getStringExtra(MusicCollectionActivity.EXTRA_TITLE);
        initialSubtitle = args.getStringExtra(MusicCollectionActivity.EXTRA_SUBTITLE);
        initialThumb = args.getStringExtra(MusicCollectionActivity.EXTRA_THUMB);
        itemType = args.getIntExtra(MusicCollectionActivity.EXTRA_TYPE, MusicModels.TYPE_PLAYLIST);
        localMode = args.getStringExtra(MusicCollectionActivity.EXTRA_LOCAL_MODE);
        localPlaylistId = args.getLongExtra(MusicCollectionActivity.EXTRA_LOCAL_PLAYLIST_ID, -1);
        heroTintColor = args.getIntExtra(MusicCollectionActivity.EXTRA_ACCENT_COLOR, ThemeManager.accent(act));
        isSeeAll = args.getBooleanExtra(MusicCollectionActivity.EXTRA_IS_SEE_ALL, false);
        artistNameExtra = args.getStringExtra(MusicCollectionActivity.EXTRA_ARTIST_NAME);
        sectionKindExtra = args.getStringExtra(MusicCollectionActivity.EXTRA_SECTION_KIND);

        root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(ThemeManager.bgColor(act));
        root.setClickable(true);
        root.setFocusable(true);

        ScrollView scroll = new ScrollView(act);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(true);

        body = new LinearLayout(act);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, 0, 0, UiKit.dp(act, 96));
        scroll.addView(body);

        FrameLayout screenWrap = new FrameLayout(act);
        screenWrap.setBackgroundColor(ThemeManager.bgColor(act));
        screenWrap.addView(scroll, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        View statusScrim = new View(act);
        int bgCol = ThemeManager.bgColor(act);
        android.graphics.drawable.GradientDrawable scrimBg = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{ThemeManager.withAlpha(bgCol, 225), ThemeManager.withAlpha(bgCol, 130), 0x00000000});
        statusScrim.setBackground(scrimBg);
        screenWrap.addView(statusScrim, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, UiKit.statusBarHeight(act) + UiKit.dp(act, 10)));

        root.addView(screenWrap, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT));

        loadContent();
        return root;
    }

    private final MusicDownloadManager.ProgressListener offlineDlListener = new MusicDownloadManager.ProgressListener() {
        @Override
        public void onMusicDownloadsChanged() {
            if ("offline".equals(localMode) && !isPaneDead()) {
                loadContent();
            }
        }
    };

    @Override
    public void onResume() {
        if ("offline".equals(localMode)) {
            MusicDownloadManager.get(act).addListener(offlineDlListener);
        }
        if (skipFirstResume) {
            skipFirstResume = false;
            return;
        }
        if (localMode != null && !localMode.isEmpty()) {
            loadContent();
        }
    }

    @Override
    public void onPause() {
        if ("offline".equals(localMode)) {
            MusicDownloadManager.get(act).removeListener(offlineDlListener);
        }
    }

    @Override
    public void onDestroy() {
        if ("offline".equals(localMode)) {
            MusicDownloadManager.get(act).removeListener(offlineDlListener);
        }
        mainHandler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private void loadContent() {
        if (isPaneDead() || body == null) return;
        body.removeAllViews();

        if ("liked".equals(localMode)) {
            List<MusicModels.Track> liked = KaiTubeDb.get(act).getLikedSongs();
            MusicModels.CollectionDetails d = new MusicModels.CollectionDetails();
            d.title = "Liked Songs";
            d.subtitle = liked.size() + (liked.size() == 1 ? " song" : " songs") + " \u2022 Local Library";
            d.type = MusicModels.TYPE_PLAYLIST;
            d.tracks.addAll(liked);
            renderDetails(d, true);
            return;
        }

        if ("offline".equals(localMode)) {
            final MusicDownloadManager dlMgr = MusicDownloadManager.get(act);
            List<MusicModels.Track> offline = dlMgr.getOfflineTracks();
            List<MusicDownloadManager.ActiveDownload> activeDls = dlMgr.getActiveDownloads();
            long bytes = dlMgr.getTotalOfflineBytes();
            MusicModels.CollectionDetails d = new MusicModels.CollectionDetails();
            d.title = "Offline Music";
            d.subtitle = offline.size() + (offline.size() == 1 ? " song" : " songs")
                    + (bytes > 0 ? " \u2022 " + UiKit.formatBytes(bytes) : "")
                    + (!activeDls.isEmpty() ? (" \u2022 " + activeDls.size() + " downloading") : " \u2022 Plays without internet");
            d.thumb = offline.isEmpty() ? "" : offline.get(0).highResThumb();
            d.type = MusicModels.TYPE_PLAYLIST;
            d.tracks.addAll(offline);
            heroTintColor = 0xFF10B981;
            renderDetails(d, false);

            if (!activeDls.isEmpty()) {
                LinearLayout dlSection = new LinearLayout(act);
                dlSection.setOrientation(LinearLayout.VERTICAL);
                dlSection.setPadding(UiKit.dp(act, 16), UiKit.dp(act, 8), UiKit.dp(act, 16), UiKit.dp(act, 6));
                TextView hdr = UiKit.label(act, "DOWNLOADING NOW", 11.5f,
                        0xFF10B981, UiKit.fontBold(act));
                hdr.setLetterSpacing(0.08f);
                hdr.setPadding(0, 0, 0, UiKit.dp(act, 6));
                dlSection.addView(hdr);

                for (final MusicDownloadManager.ActiveDownload ad : activeDls) {
                    LinearLayout card = new LinearLayout(act);
                    card.setOrientation(LinearLayout.VERTICAL);
                    card.setPadding(UiKit.dp(act, 12), UiKit.dp(act, 10), UiKit.dp(act, 12), UiKit.dp(act, 10));
                    card.setBackground(UiKit.roundedRect(ThemeManager.surfaceColor(act),
                            UiKit.dp(act, 14), ThemeManager.lineColor(act), 1));
                    LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                    clp.bottomMargin = UiKit.dp(act, 8);

                    LinearLayout row = new LinearLayout(act);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);

                    LinearLayout tcol = new LinearLayout(act);
                    tcol.setOrientation(LinearLayout.VERTICAL);
                    TextView tvT = UiKit.label(act, ad.title, 13.5f,
                            ThemeManager.textPrimary(act), UiKit.fontSemiBold(act));
                    tvT.setSingleLine(true);
                    TextView tvS = UiKit.label(act, ad.statusText, 11.5f,
                            ThemeManager.textMuted(act), UiKit.fontRegular(act));
                    tcol.addView(tvT);
                    tcol.addView(tvS);
                    row.addView(tcol, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

                    ImageView cancelBtn = UiKit.iconButton(act, R.drawable.ic_close, 18, 34,
                            ThemeManager.textMuted(act), new Runnable() {
                                @Override
                                public void run() {
                                    dlMgr.cancelDownload(ad.videoId);
                                }
                            });
                    row.addView(cancelBtn);
                    card.addView(row);

                    ProgressBar pb = new ProgressBar(act, null, android.R.attr.progressBarStyleHorizontal);
                    pb.setMax(100);
                    pb.setIndeterminate(ad.totalBytes <= 0);
                    pb.setProgress(ad.percent);
                    LinearLayout.LayoutParams pblp = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, UiKit.dp(act, 6));
                    pblp.topMargin = UiKit.dp(act, 8);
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
            List<MusicModels.Track> tracks = KaiTubeDb.get(act).getMusicPlaylistTracks(localPlaylistId);
            MusicModels.CollectionDetails d = new MusicModels.CollectionDetails();
            d.title = initialTitle != null ? initialTitle : "Playlist";
            d.subtitle = tracks.size() + (tracks.size() == 1 ? " song" : " songs") + " \u2022 Local Playlist";
            d.thumb = tracks.isEmpty() ? "" : tracks.get(0).highResThumb();
            d.type = MusicModels.TYPE_PLAYLIST;
            d.tracks.addAll(tracks);
            renderDetails(d, false);
            return;
        }

        renderHeroHeader(initialTitle != null ? initialTitle : "Loading...",
                initialSubtitle != null ? initialSubtitle : "",
                initialThumb, itemType, null, false);
        body.addView(MusicUiBuilder.musicLoadingSkeleton(act));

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
                        final MusicModels.HomeFeed feed = MusicInnerTubeClient.get(act)
                                .fetchHome(browseId, params, false);
                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                if (isPaneDead()) return;
                                renderMoodFeed(feed);
                            }
                        });
                    } else {
                        MusicInnerTubeClient client = MusicInnerTubeClient.get(act);
                        MusicModels.CollectionDetails details = (browseId != null && !browseId.isEmpty())
                                ? client.fetchCollectionDetails(browseId, params, itemType)
                                : new MusicModels.CollectionDetails();

                        if (isSeeAll && details.tracks.isEmpty() && details.shelves.isEmpty()
                                && artistNameExtra != null && !artistNameExtra.trim().isEmpty()) {
                            String aLow = artistNameExtra.trim().toLowerCase(Locale.US);
                            if ("videos".equals(sectionKindExtra)) {
                                MusicModels.SearchResults vr = client.search(
                                        artistNameExtra + " official music video", MusicInnerTubeClient.FILTER_VIDEO);
                                if (vr != null && vr.tracks != null) {
                                    for (MusicModels.Track t : vr.tracks) {
                                        if (t == null || t.videoId == null || t.videoId.isEmpty()) continue;
                                        String meta = ((t.artist != null ? t.artist : "") + " " + (t.title != null ? t.title : "")).toLowerCase(Locale.US);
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
                                if (isPaneDead()) return;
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
                            if (isPaneDead()) return;
                            body.removeAllViews();
                            renderHeroHeader(initialTitle != null ? initialTitle : "Music",
                                    "Could not load details", initialThumb, itemType, null, false);
                            TextView err = UiKit.label(act,
                                    "Tap to retry (" + e.getMessage() + ")", 13f,
                                    ThemeManager.textMuted(act),
                                    UiKit.fontMedium(act));
                            err.setGravity(Gravity.CENTER);
                            err.setPadding(UiKit.dp(act, 24), UiKit.dp(act, 24),
                                    UiKit.dp(act, 24), UiKit.dp(act, 24));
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
        LinearLayout hero = new LinearLayout(act);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setGravity(Gravity.CENTER_HORIZONTAL);
        hero.setBackground(MusicUiBuilder.heroBackdrop(heroTintColor, ThemeManager.bgColor(act)));
        hero.setPadding(UiKit.dp(act, 16), UiKit.statusBarHeight(act) + UiKit.dp(act, 10),
                UiKit.dp(act, 16), UiKit.dp(act, 18));

        LinearLayout topRow = new LinearLayout(act);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        ImageView backBtn = UiKit.iconButton(act, R.drawable.ic_back, 21, 40,
                ThemeManager.textPrimary(act), new Runnable() {
                    @Override
                    public void run() {
                        closeSelf();
                    }
                });
        topRow.addView(backBtn);
        hero.addView(topRow, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        final boolean isArtist = (type == MusicModels.TYPE_ARTIST);
        int artSize = UiKit.dp(act, isArtist ? 156 : 184);
        final int radius = isArtist ? artSize / 2 : UiKit.dp(act, 18);

        FrameLayout artWrap = new FrameLayout(act);
        artWrap.setElevation(UiKit.dp(act, 14));
        artWrap.setClipToOutline(true);
        artWrap.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                if (isArtist) outline.setOval(0, 0, view.getWidth(), view.getHeight());
                else outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
            }
        });

        if (isLikedSpecial) {
            artWrap.setBackground(UiKit.roundedRect(ThemeManager.accent(act), radius, 0, 0));
            ImageView heart = UiKit.iconView(act, R.drawable.ic_heart_filled, 64, Color.WHITE);
            FrameLayout.LayoutParams hlp = new FrameLayout.LayoutParams(
                    UiKit.dp(act, 64), UiKit.dp(act, 64));
            hlp.gravity = Gravity.CENTER;
            artWrap.addView(heart, hlp);
        } else {
            artWrap.setBackgroundColor(ThemeManager.surfaceColor(act));
            ImageView img = new ImageView(act);
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            if (thumb != null && !thumb.isEmpty()) {
                ImageLoader.load(img, thumb);
            } else {
                img.setImageResource(R.drawable.ic_music);
                img.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
                img.setColorFilter(ThemeManager.textMuted(act), PorterDuff.Mode.SRC_IN);
                int pad = UiKit.dp(act, 48);
                img.setPadding(pad, pad, pad, pad);
            }
            artWrap.addView(img, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        }

        LinearLayout.LayoutParams awp = new LinearLayout.LayoutParams(artSize, artSize);
        awp.topMargin = UiKit.dp(act, 8);
        hero.addView(artWrap, awp);

        TextView titleTv = UiKit.label(act, title == null ? "" : title, 22f,
                ThemeManager.textPrimary(act), UiKit.fontBold(act));
        titleTv.setGravity(Gravity.CENTER_HORIZONTAL);
        titleTv.setMaxLines(2);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = UiKit.dp(act, 16);
        hero.addView(titleTv, tlp);

        if (subtitle != null && !subtitle.isEmpty()) {
            TextView subTv = UiKit.label(act, subtitle, 13f,
                    ThemeManager.textMuted(act), UiKit.fontRegular(act));
            subTv.setGravity(Gravity.CENTER_HORIZONTAL);
            subTv.setMaxLines(2);
            subTv.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            slp.topMargin = UiKit.dp(act, 4);
            hero.addView(subTv, slp);
        }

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
                    KaiTubeDb.get(act).isArtistSubscribed(browseId),
                    R.drawable.ic_check, "Subscribed",
                    R.drawable.ic_bell, "Subscribe");
            subPill.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    boolean nowSub = KaiTubeDb.get(act)
                            .toggleSubscribeArtist(browseId, artistName, artistThumb, artistSub);
                    updateTogglePill(subPill, nowSub,
                            R.drawable.ic_check, "Subscribed",
                            R.drawable.ic_bell, "Subscribe");
                    MusicHubController.markExploreDirty();
                    Toast.makeText(act,
                            nowSub ? ("Subscribed to " + artistName) : ("Unsubscribed from " + artistName),
                            Toast.LENGTH_SHORT).show();
                }
            });
            LinearLayout.LayoutParams splp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, UiKit.dp(act, 38));
            splp.topMargin = UiKit.dp(act, 12);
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
                    KaiTubeDb.get(act).isPlaylistSaved(browseId),
                    R.drawable.ic_check, "Saved in Library",
                    R.drawable.ic_bookmark, "Save to Library");
            savePill.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    boolean nowSaved = KaiTubeDb.get(act)
                            .toggleSavePlaylist(browseId, colTitle, colSub, colThumb, colType);
                    updateTogglePill(savePill, nowSaved,
                            R.drawable.ic_check, "Saved in Library",
                            R.drawable.ic_bookmark, "Save to Library");
                    Toast.makeText(act,
                            nowSaved ? "Saved to Music Library" : "Removed from Music Library",
                            Toast.LENGTH_SHORT).show();
                }
            });
            LinearLayout.LayoutParams splp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, UiKit.dp(act, 38));
            splp.topMargin = UiKit.dp(act, 12);
            hero.addView(savePill, splp);
        }

        if (tracks != null && !tracks.isEmpty()) {
            LinearLayout actions = new LinearLayout(act);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            actions.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            alp.topMargin = UiKit.dp(act, 18);

            LinearLayout playBtn = heroActionButton(R.drawable.ic_play, "Play all", true, new Runnable() {
                @Override
                public void run() {
                    MusicUiBuilder.playTrack(act, tracks.get(0), tracks, 0);
                }
            });
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(0, UiKit.dp(act, 44), 1f);
            plp.setMarginEnd(UiKit.dp(act, 10));
            actions.addView(playBtn, plp);

            LinearLayout shuffleBtn = heroActionButton(R.drawable.ic_shuffle, "Shuffle", false, new Runnable() {
                @Override
                public void run() {
                    List<MusicModels.Track> shuffled = new ArrayList<>(tracks);
                    Collections.shuffle(shuffled);
                    MusicUiBuilder.playTrack(act, shuffled.get(0), shuffled, 0);
                }
            });
            actions.addView(shuffleBtn, new LinearLayout.LayoutParams(0, UiKit.dp(act, 44), 1f));

            hero.addView(actions, alp);
        }

        body.addView(hero);
    }

    private LinearLayout buildTogglePill(boolean active, int activeIcon, String activeText,
                                         int inactiveIcon, String inactiveText) {
        LinearLayout pill = new LinearLayout(act);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER);
        pill.setPadding(UiKit.dp(act, 18), 0, UiKit.dp(act, 18), 0);
        ImageView iv = new ImageView(act);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(UiKit.dp(act, 16), UiKit.dp(act, 16));
        ilp.setMarginEnd(UiKit.dp(act, 7));
        pill.addView(iv, ilp);
        TextView tv = UiKit.label(act, "", 13.5f, ThemeManager.textPrimary(act), UiKit.fontSemiBold(act));
        pill.addView(tv);
        updateTogglePill(pill, active, activeIcon, activeText, inactiveIcon, inactiveText);
        AnimKit.applyPressScale(pill);
        return pill;
    }

    private void updateTogglePill(LinearLayout pill, boolean active, int activeIcon, String activeText,
                                  int inactiveIcon, String inactiveText) {
        int accent = ThemeManager.accent(act);
        int bg = active ? ThemeManager.surfaceColor(act) : accent;
        int border = active ? accent : 0;
        int fg = active ? ThemeManager.textPrimary(act) : MusicHubController.contrastInkFor(accent);
        pill.setBackground(UiKit.roundedRect(bg, UiKit.dp(act, 19), active ? 1 : 0, border));
        ImageView iv = (ImageView) pill.getChildAt(0);
        TextView tv = (TextView) pill.getChildAt(1);
        iv.setImageResource(active ? activeIcon : inactiveIcon);
        iv.setColorFilter(active ? accent : fg, PorterDuff.Mode.SRC_IN);
        tv.setText(active ? activeText : inactiveText);
        tv.setTextColor(fg);
    }

    private LinearLayout heroActionButton(int iconRes, String label, boolean primary, final Runnable onClick) {
        LinearLayout btn = new LinearLayout(act);
        btn.setOrientation(LinearLayout.HORIZONTAL);
        btn.setGravity(Gravity.CENTER);
        btn.setBackground(primary
                ? UiKit.roundedRect(ThemeManager.accent(act), UiKit.dp(act, 22), 0, 0)
                : UiKit.roundedRect(ThemeManager.surfaceColor(act), UiKit.dp(act, 22),
                1, ThemeManager.lineColor(act)));

        int fg = primary ? MusicHubController.contrastInkFor(ThemeManager.accent(act)) : ThemeManager.textPrimary(act);
        ImageView iv = UiKit.iconView(act, iconRes, 18, fg);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                UiKit.dp(act, 18), UiKit.dp(act, 18));
        ilp.setMarginEnd(UiKit.dp(act, 8));
        btn.addView(iv, ilp);

        TextView tv = UiKit.label(act, label, 14f, fg, UiKit.fontSemiBold(act));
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
        if (isPaneDead() || body == null) return;
        body.removeAllViews();
        final List<MusicModels.Track> history = KaiTubeDb.get(act).getMusicHistory(KaiTubeDb.MAX_MUSIC_HISTORY);
        heroTintColor = 0xFF38BDF8;

        String thumb = history.isEmpty() ? "" : history.get(0).highResThumb();
        String sub = history.isEmpty()
                ? "Songs you listen to appear here"
                : history.size() + (history.size() == 1 ? " song" : " songs") + " \u2022 Top 200 recent";
        renderHeroHeader("History", sub, thumb, MusicModels.TYPE_PLAYLIST, history, false);

        LinearLayout toolsRow = new LinearLayout(act);
        toolsRow.setOrientation(LinearLayout.HORIZONTAL);
        toolsRow.setGravity(Gravity.CENTER_VERTICAL);
        toolsRow.setPadding(UiKit.dp(act, 16), UiKit.dp(act, 8), UiKit.dp(act, 16), UiKit.dp(act, 10));

        LinearLayout searchField = new LinearLayout(act);
        searchField.setOrientation(LinearLayout.HORIZONTAL);
        searchField.setGravity(Gravity.CENTER_VERTICAL);
        searchField.setBackground(UiKit.roundedRect(ThemeManager.surfaceColor(act), UiKit.dp(act, 12),
                1, ThemeManager.lineColor(act)));
        searchField.setPadding(UiKit.dp(act, 12), 0, UiKit.dp(act, 8), 0);
        LinearLayout.LayoutParams sflp = new LinearLayout.LayoutParams(0, UiKit.dp(act, 40), 1f);
        sflp.setMarginEnd(UiKit.dp(act, 8));
        searchField.addView(UiKit.iconView(act, R.drawable.ic_search, 16, ThemeManager.textMuted(act)));

        final EditText input = new EditText(act);
        input.setHint("Search history");
        input.setText(historySearchQuery);
        input.setSelection(historySearchQuery.length());
        input.setHintTextColor(ThemeManager.textMuted(act));
        input.setTextColor(ThemeManager.textPrimary(act));
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        input.setTypeface(UiKit.fontRegular(act));
        input.setSingleLine(true);
        input.setBackground(null);
        input.setPadding(UiKit.dp(act, 8), 0, UiKit.dp(act, 4), 0);
        input.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));
        searchField.addView(input);
        toolsRow.addView(searchField, sflp);

        TextView clearBtn = UiKit.pillButton(act, "Clear", false);
        clearBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (history.isEmpty()) return;
                UiKit.showBottomSheet(act, "Clear Music History?",
                        "This removes all " + history.size() + " songs from your Music History.",
                        new UiKit.SheetContentBuilder() {
                            @Override
                            public void build(LinearLayout sheetBody, final android.app.Dialog d) {
                                sheetBody.addView(UiKit.sheetRow(act, R.drawable.ic_trash,
                                        "Clear all history", "Cannot be undone", null, false, new Runnable() {
                                            @Override
                                            public void run() {
                                                d.dismiss();
                                                KaiTubeDb.get(act).clearMusicHistory();
                                                historySearchQuery = "";
                                                Toast.makeText(act, "Music history cleared", Toast.LENGTH_SHORT).show();
                                                renderMusicHistoryMode();
                                            }
                                        }));
                            }
                        });
            }
        });
        toolsRow.addView(clearBtn);
        body.addView(toolsRow);

        final LinearLayout listContainer = new LinearLayout(act);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        body.addView(listContainer);

        final LinearLayout footerWrap = new LinearLayout(act);
        footerWrap.setOrientation(LinearLayout.VERTICAL);
        footerWrap.setGravity(Gravity.CENTER_HORIZONTAL);
        footerWrap.setPadding(UiKit.dp(act, 16), UiKit.dp(act, 10), UiKit.dp(act, 16), UiKit.dp(act, 8));
        body.addView(footerWrap);

        final List<Integer> matchedIndices = new ArrayList<>();
        final int[] renderedCount = {0};

        final Runnable[] renderNextBatch = new Runnable[1];
        renderNextBatch[0] = new Runnable() {
            @Override
            public void run() {
                if (isPaneDead()) return;
                footerWrap.removeAllViews();
                int target = Math.min(matchedIndices.size(), historyVisibleLimit);
                for (int m = renderedCount[0]; m < target; m++) {
                    final int idx = matchedIndices.get(m);
                    final MusicModels.Track t = history.get(idx);
                    LinearLayout rowWrap = new LinearLayout(act);
                    rowWrap.setOrientation(LinearLayout.HORIZONTAL);
                    rowWrap.setGravity(Gravity.CENTER_VERTICAL);

                    LinearLayout row = MusicUiBuilder.trackRow(act, t, idx + 1, false,
                            new MusicUiBuilder.OnTrackClick() {
                                @Override
                                public void onClick(MusicModels.Track clicked) {
                                    MusicUiBuilder.playTrack(act, clicked, history, idx);
                                }
                            },
                            new MusicUiBuilder.OnTrackClick() {
                                @Override
                                public void onClick(MusicModels.Track clicked) {
                                    MusicUiBuilder.showTrackMenu(act, clicked, new Runnable() {
                                        @Override
                                        public void run() {
                                            renderMusicHistoryMode();
                                        }
                                    });
                                }
                            });
                    row.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                    rowWrap.addView(row);

                    ImageView delBtn = UiKit.iconButton(act, R.drawable.ic_close, 15, 34,
                            ThemeManager.textMuted(act), new Runnable() {
                                @Override
                                public void run() {
                                    KaiTubeDb.get(act).deleteMusicHistoryItem(t.videoId);
                                    renderMusicHistoryMode();
                                }
                            });
                    LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                            UiKit.dp(act, 34), UiKit.dp(act, 34));
                    dlp.setMarginEnd(UiKit.dp(act, 6));
                    rowWrap.addView(delBtn, dlp);

                    listContainer.addView(rowWrap);
                }
                renderedCount[0] = target;

                int remaining = matchedIndices.size() - renderedCount[0];
                if (remaining > 0) {
                    int nextChunk = Math.min(HISTORY_PAGE_SIZE, remaining);
                    LinearLayout loadMoreBtn = UiKit.actionPill(act, R.drawable.ic_plus,
                            "Load " + nextChunk + " more (" + remaining + " left)", false, new Runnable() {
                                @Override
                                public void run() {
                                    historyVisibleLimit += HISTORY_PAGE_SIZE;
                                    renderNextBatch[0].run();
                                }
                            });
                    footerWrap.addView(loadMoreBtn);
                } else if (matchedIndices.size() > HISTORY_PAGE_SIZE) {
                    TextView endLbl = UiKit.label(act,
                            "Showing all " + matchedIndices.size() + " songs",
                            12f, ThemeManager.textMuted(act), UiKit.fontRegular(act));
                    endLbl.setPadding(0, UiKit.dp(act, 6), 0, UiKit.dp(act, 6));
                    footerWrap.addView(endLbl);
                }
            }
        };

        final Runnable rebuildList = new Runnable() {
            @Override
            public void run() {
                if (isPaneDead()) return;
                listContainer.removeAllViews();
                footerWrap.removeAllViews();
                matchedIndices.clear();
                renderedCount[0] = 0;

                String q = historySearchQuery != null ? historySearchQuery.trim().toLowerCase(Locale.ENGLISH) : "";
                for (int i = 0; i < history.size(); i++) {
                    MusicModels.Track t = history.get(i);
                    if (!q.isEmpty()) {
                        String hay = ((t.title != null ? t.title : "") + " "
                                + (t.artist != null ? t.artist : "")).toLowerCase(Locale.ENGLISH);
                        if (!hay.contains(q)) continue;
                    }
                    matchedIndices.add(i);
                }

                if (matchedIndices.isEmpty()) {
                    TextView empty = UiKit.label(act,
                            q.isEmpty() ? "No listening history yet." : "No matching songs in history.",
                            13.5f, ThemeManager.textMuted(act), UiKit.fontRegular(act));
                    empty.setGravity(Gravity.CENTER);
                    empty.setPadding(UiKit.dp(act, 24), UiKit.dp(act, 48),
                            UiKit.dp(act, 24), UiKit.dp(act, 24));
                    listContainer.addView(empty);
                    return;
                }
                renderNextBatch[0].run();
            }
        };

        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                historySearchQuery = s != null ? s.toString() : "";
                historyVisibleLimit = HISTORY_PAGE_SIZE;
                rebuildList.run();
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        rebuildList.run();
    }

    private void renderDetails(final MusicModels.CollectionDetails details, boolean isLikedSpecial) {
        if (isPaneDead() || body == null) return;
        body.removeAllViews();
        renderHeroHeader(details.title, details.subtitle, details.thumb,
                details.type, details.tracks, isLikedSpecial);

        if (!details.tracks.isEmpty()) {
            final boolean isArtistPage = (details.type == MusicModels.TYPE_ARTIST);
            if (isArtistPage) {
                LinearLayout hdrRow = new LinearLayout(act);
                hdrRow.setOrientation(LinearLayout.HORIZONTAL);
                hdrRow.setGravity(Gravity.CENTER_VERTICAL);
                hdrRow.setPadding(UiKit.dp(act, 16), UiKit.dp(act, 16), UiKit.dp(act, 16), UiKit.dp(act, 8));

                LinearLayout titleCol = new LinearLayout(act);
                titleCol.setOrientation(LinearLayout.VERTICAL);
                TextView subCnt = UiKit.label(act, details.tracks.size() + " SONGS", 10.5f,
                        ThemeManager.textMuted(act), UiKit.fontBold(act));
                subCnt.setLetterSpacing(0.08f);
                titleCol.addView(subCnt);
                TextView topTitle = UiKit.label(act, "Top Songs", 19.5f,
                        ThemeManager.textPrimary(act), UiKit.fontBold(act));
                topTitle.setLetterSpacing(-0.02f);
                titleCol.addView(topTitle);
                hdrRow.addView(titleCol, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

                if (details.tracks.size() > 8) {
                    TextView seeAllSongs = UiKit.label(act, "See all", 12.5f,
                            ThemeManager.accent(act), UiKit.fontSemiBold(act));
                    seeAllSongs.setBackground(UiKit.roundedRect(ThemeManager.surfaceColor(act),
                            UiKit.dp(act, 14), UiKit.dp(act, 1), ThemeManager.lineColor(act)));
                    seeAllSongs.setPadding(UiKit.dp(act, 12), UiKit.dp(act, 5), UiKit.dp(act, 12), UiKit.dp(act, 5));
                    seeAllSongs.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            pendingSeeAllTracks = new ArrayList<>(details.tracks);
                            Intent i = new Intent(act, MusicCollectionActivity.class);
                            i.putExtra(MusicCollectionActivity.EXTRA_IS_SEE_ALL, true);
                            i.putExtra(MusicCollectionActivity.EXTRA_SECTION_KIND, "songs");
                            i.putExtra(MusicCollectionActivity.EXTRA_ARTIST_NAME, details.title);
                            i.putExtra(MusicCollectionActivity.EXTRA_TITLE, details.title + " \u2022 Top Songs");
                            i.putExtra(MusicCollectionActivity.EXTRA_SUBTITLE, details.tracks.size() + " songs");
                            i.putExtra(MusicCollectionActivity.EXTRA_THUMB, details.thumb);
                            i.putExtra(MusicCollectionActivity.EXTRA_TYPE, MusicModels.TYPE_PLAYLIST);
                            MainActivity.openMusicCollection(act, i);
                        }
                    });
                    AnimKit.applyPressScale(seeAllSongs);
                    hdrRow.addView(seeAllSongs);
                }
                body.addView(hdrRow);

                List<MusicModels.Track> gridTracks = details.tracks.size() > 24
                        ? new ArrayList<>(details.tracks.subList(0, 24)) : details.tracks;
                body.addView(MusicUiBuilder.quickPicksGrid(act, gridTracks,
                        new MusicUiBuilder.OnTrackClick() {
                            @Override
                            public void onClick(MusicModels.Track track) {
                                MusicUiBuilder.showTrackMenu(act, track, null);
                            }
                        }));
            } else {
                final boolean showNumbers = (details.type == MusicModels.TYPE_ALBUM);
                final LinearLayout tracksWrap = new LinearLayout(act);
                tracksWrap.setOrientation(LinearLayout.VERTICAL);
                body.addView(tracksWrap, new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
                for (int i = 0; i < details.tracks.size(); i++) {
                    tracksWrap.addView(buildCollectionTrackRow(details.tracks, details.tracks.get(i), i, showNumbers));
                }
            }
        } else if (details.shelves.isEmpty()) {
            TextView empty = UiKit.label(act,
                    isLikedSpecial ? "No liked songs yet. Tap the 3-dot menu on any song to like it."
                            : ("offline".equals(localMode)
                            ? "No offline songs yet. Tap the 3-dot menu on any song and choose Download for Offline Music."
                            : "No songs found in this collection."),
                    13.5f, ThemeManager.textMuted(act), UiKit.fontRegular(act));
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(UiKit.dp(act, 24), UiKit.dp(act, 32), UiKit.dp(act, 24), UiKit.dp(act, 32));
            body.addView(empty);
        }

        boolean singleFullGrid = details.tracks.isEmpty() && details.shelves.size() == 1
                && details.shelves.get(0).items.size() > 4;
        for (final MusicModels.HomeShelf shelf : details.shelves) {
            body.addView(buildShelfHeaderWithSeeAll(details.title, details.thumb, shelf));
            if (!shelf.items.isEmpty()) {
                if (singleFullGrid) {
                    body.addView(buildDiscographyGrid(shelf.items));
                } else {
                    body.addView(MusicUiBuilder.collectionCarousel(act, shelf.items,
                            new MusicUiBuilder.OnCollectionClick() {
                                @Override
                                public void onClick(MusicModels.CollectionItem item) {
                                    MusicUiBuilder.openCollection(act, item);
                                }
                            }));
                }
            }
        }
    }

    private void renderMoodFeed(MusicModels.HomeFeed feed) {
        if (isPaneDead() || body == null) return;
        body.removeAllViews();
        renderHeroHeader(initialTitle != null ? initialTitle : "Mood & Genre",
                "Curated playlists & tracks", null, MusicModels.TYPE_PLAYLIST, null, false);

        boolean singleGrid = feed.shelves.size() == 1 && feed.shelves.get(0).tracks.isEmpty()
                && feed.shelves.get(0).items.size() > 4;
        for (final MusicModels.HomeShelf shelf : feed.shelves) {
            if (shelf.title != null && !shelf.title.isEmpty()) {
                body.addView(MusicUiBuilder.sectionHeader(act, shelf.title, shelf.strapline));
            }
            if (!shelf.tracks.isEmpty()) {
                body.addView(MusicUiBuilder.quickPicksGrid(act, shelf.tracks, new MusicUiBuilder.OnTrackClick() {
                    @Override
                    public void onClick(MusicModels.Track track) {
                        MusicUiBuilder.showTrackMenu(act, track, null);
                    }
                }));
            }
            if (!shelf.items.isEmpty()) {
                if (singleGrid) {
                    body.addView(buildDiscographyGrid(shelf.items));
                } else {
                    body.addView(MusicUiBuilder.collectionCarousel(act, shelf.items,
                            new MusicUiBuilder.OnCollectionClick() {
                                @Override
                                public void onClick(MusicModels.CollectionItem item) {
                                    MusicUiBuilder.openCollection(act, item);
                                }
                            }));
                }
            }
        }
    }

    private View buildCollectionTrackRow(final List<MusicModels.Track> allTracks,
                                         final MusicModels.Track track,
                                         final int idx, boolean showNumbers) {
        return MusicUiBuilder.trackRow(act, track,
                showNumbers ? (idx + 1) : 0, false,
                new MusicUiBuilder.OnTrackClick() {
                    @Override
                    public void onClick(MusicModels.Track clicked) {
                        MusicUiBuilder.playTrack(act, clicked, allTracks, idx);
                    }
                },
                new MusicUiBuilder.OnTrackClick() {
                    @Override
                    public void onClick(MusicModels.Track clicked) {
                        MusicUiBuilder.showTrackMenu(act, clicked, new Runnable() {
                            @Override
                            public void run() {
                                if (localMode != null) loadContent();
                            }
                        });
                    }
                });
    }

    private View buildShelfHeaderWithSeeAll(final String artistOrColTitle, final String artistThumb, final MusicModels.HomeShelf shelf) {
        String lowTitle = shelf.title == null ? "" : shelf.title.toLowerCase(Locale.US);
        final String secKind = lowTitle.contains("video") ? "videos"
                : (lowTitle.contains("album") ? "albums"
                : (lowTitle.contains("single") || lowTitle.contains("ep") ? "singles"
                : (lowTitle.contains("playlist") ? "playlists" : "")));
        boolean canSeeAll = (shelf.moreBrowseId != null && !shelf.moreBrowseId.isEmpty())
                || ("videos".equals(secKind) && artistOrColTitle != null && !artistOrColTitle.isEmpty());
        if (!canSeeAll) {
            return MusicUiBuilder.sectionHeader(act, shelf.title, shelf.strapline);
        }
        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(UiKit.dp(act, 16), UiKit.dp(act, 20), UiKit.dp(act, 16), UiKit.dp(act, 10));

        TextView titleTv = UiKit.label(act, shelf.title, 19.5f,
                ThemeManager.textPrimary(act), UiKit.fontBold(act));
        titleTv.setLetterSpacing(-0.02f);
        row.addView(titleTv, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView seeAll = UiKit.label(act, "See all", 12.5f,
                ThemeManager.accent(act), UiKit.fontSemiBold(act));
        seeAll.setBackground(UiKit.roundedRect(ThemeManager.surfaceColor(act),
                UiKit.dp(act, 14), UiKit.dp(act, 1), ThemeManager.lineColor(act)));
        seeAll.setPadding(UiKit.dp(act, 12), UiKit.dp(act, 5), UiKit.dp(act, 12), UiKit.dp(act, 5));
        seeAll.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(act, MusicCollectionActivity.class);
                i.putExtra(MusicCollectionActivity.EXTRA_IS_SEE_ALL, true);
                i.putExtra(MusicCollectionActivity.EXTRA_ARTIST_NAME, artistOrColTitle);
                i.putExtra(MusicCollectionActivity.EXTRA_SECTION_KIND, secKind);
                if (shelf.moreBrowseId != null && !shelf.moreBrowseId.isEmpty()) {
                    i.putExtra(MusicCollectionActivity.EXTRA_BROWSE_ID, shelf.moreBrowseId);
                }
                if (shelf.moreParams != null && !shelf.moreParams.isEmpty()) {
                    i.putExtra(MusicCollectionActivity.EXTRA_PARAMS, shelf.moreParams);
                }
                String fullTitle = (artistOrColTitle != null && !artistOrColTitle.isEmpty())
                        ? (artistOrColTitle + " \u2022 " + shelf.title) : shelf.title;
                i.putExtra(MusicCollectionActivity.EXTRA_TITLE, fullTitle);
                i.putExtra(MusicCollectionActivity.EXTRA_SUBTITLE, "videos".equals(secKind) ? "Music videos" : "Full discography");
                if (artistThumb != null && !artistThumb.isEmpty()) {
                    i.putExtra(MusicCollectionActivity.EXTRA_THUMB, artistThumb);
                }
                i.putExtra(MusicCollectionActivity.EXTRA_TYPE, MusicModels.TYPE_PLAYLIST);
                MainActivity.openMusicCollection(act, i);
            }
        });
        AnimKit.applyPressScale(seeAll);
        row.addView(seeAll);
        return row;
    }

    private View buildDiscographyGrid(List<MusicModels.CollectionItem> items) {
        LinearLayout grid = new LinearLayout(act);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setPadding(UiKit.dp(act, 12), UiKit.dp(act, 4), UiKit.dp(act, 12), UiKit.dp(act, 12));
        int screenW = act.getResources().getDisplayMetrics().widthPixels;
        int cardW = Math.max(UiKit.dp(act, 140), (screenW - UiKit.dp(act, 36)) / 2);

        LinearLayout row = null;
        for (int i = 0; i < items.size(); i++) {
            if (i % 2 == 0) {
                row = new LinearLayout(act);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                rlp.bottomMargin = UiKit.dp(act, 14);
                grid.addView(row, rlp);
            }
            final MusicModels.CollectionItem item = items.get(i);
            LinearLayout card = new LinearLayout(act);
            card.setOrientation(LinearLayout.VERTICAL);
            final int rad = UiKit.dp(act, 12);

            ImageView iv = new ImageView(act);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setBackgroundColor(ThemeManager.surfaceColor(act));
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

            TextView tTv = UiKit.label(act, item.title, 13.5f,
                    ThemeManager.textPrimary(act), UiKit.fontSemiBold(act));
            tTv.setMaxLines(2);
            tTv.setEllipsize(TextUtils.TruncateAt.END);
            tTv.setPadding(UiKit.dp(act, 2), UiKit.dp(act, 7), UiKit.dp(act, 2), 0);
            card.addView(tTv);

            if (item.subtitle != null && !item.subtitle.isEmpty()) {
                TextView sTv = UiKit.label(act, item.subtitle, 12f,
                        ThemeManager.textMuted(act), UiKit.fontRegular(act));
                sTv.setSingleLine(true);
                sTv.setEllipsize(TextUtils.TruncateAt.END);
                sTv.setPadding(UiKit.dp(act, 2), UiKit.dp(act, 2), UiKit.dp(act, 2), 0);
                card.addView(sTv);
            }

            card.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    MusicUiBuilder.openCollection(act, item);
                }
            });
            AnimKit.applyPressScale(card);

            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            clp.setMarginStart(UiKit.dp(act, 4));
            clp.setMarginEnd(UiKit.dp(act, 4));
            row.addView(card, clp);
        }
        if (items.size() % 2 == 1 && row != null) {
            row.addView(new View(act), new LinearLayout.LayoutParams(0, 1, 1f));
        }
        return grid;
    }
}
