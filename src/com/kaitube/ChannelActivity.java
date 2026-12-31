package com.kaitube;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Outline;
import android.os.Bundle;
import android.text.TextUtils;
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
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Screen 10: Full YouTube-organized Channel Page:
 *  - Banner + Real circular channel avatar + Subscriber count + Subscribe pill
 *  - Organized Tabs: Videos | Playlists | About
 *  - Working Videos Sort Switches: Latest | Popular | Oldest
 *  - Playlists Tab: loads channel playlists and opens them in PlaylistActivity
 */
public class ChannelActivity extends Activity {
    private MiniPlayerHost miniPlayerHost;

    public static final String EXTRA_URL = "channel_url";
    public static final String EXTRA_NAME = "channel_name";

    private static final int SORT_LATEST = 0;
    private static final int SORT_POPULAR = 1;
    private static final int SORT_OLDEST = 2;

    private String channelUrl;
    private String channelName;
    private KaiTubeModels.ChannelData channelData;
    private KaiTubeModels.FeedPage videosPage;
    private final List<KaiTubeModels.VideoItem> allChannelVideos = new ArrayList<>();
    private final Set<String> seenIds = new HashSet<>();
    private boolean loadingMore = false;
    private int activeSubTab = 0; // 0 = Videos, 1 = Playlists, 2 = About
    private int activeSort = SORT_LATEST;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ThemeManager.styleWindow(this);

        channelUrl = getIntent().getStringExtra(EXTRA_URL);
        channelName = getIntent().getStringExtra(EXTRA_NAME);
        if (channelName == null) channelName = "Channel";

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(ThemeManager.bgColor(this));
        root.addView(UiKit.subScreenHeader(this, channelName, null));

        final ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        final LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, 0, 0, UiKit.dp(this, 36));

        final ImageView banner = new ImageView(this);
        banner.setScaleType(ImageView.ScaleType.CENTER_CROP);
        banner.setBackgroundColor(ThemeManager.surfaceColor(this));
        banner.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, UiKit.dp(this, 108)));
        body.addView(banner);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 14), UiKit.dp(this, 16), UiKit.dp(this, 10));

        final FrameLayout avatarWrap = new FrameLayout(this);
        final int avSize = UiKit.dp(this, 60);
        avatarWrap.setLayoutParams(new LinearLayout.LayoutParams(avSize, avSize));
        avatarWrap.setClipToOutline(true);
        avatarWrap.setOutlineProvider(new ViewOutlineProvider() {
    @Override
            public void getOutline(View view, Outline outline) {
                outline.setOval(0, 0, view.getWidth(), view.getHeight());
            }
        });
        avatarWrap.addView(UiKit.avatarBadge(this, channelName, 60));
        final ImageView avatarImg = new ImageView(this);
        avatarImg.setScaleType(ImageView.ScaleType.CENTER_CROP);
        avatarWrap.addView(avatarImg, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        head.addView(avatarWrap);

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tlp.setMarginStart(UiKit.dp(this, 14));
        titleCol.setLayoutParams(tlp);

        final TextView titleTv = UiKit.label(this, channelName, 19.5f,
                ThemeManager.textPrimary(this), UiKit.fontBold(this));
        titleTv.setLetterSpacing(-0.025f);
        titleCol.addView(titleTv);

        final TextView statsTv = UiKit.label(this, "Loading channel...", 12f,
                ThemeManager.textMuted(this), UiKit.fontRegular(this));
        statsTv.setPadding(0, UiKit.dp(this, 3), 0, 0);
        titleCol.addView(statsTv);
        head.addView(titleCol);
        body.addView(head);

        final TextView bioTv = UiKit.label(this, "", 12.5f,
                ThemeManager.textMuted(this), UiKit.fontRegular(this));
        bioTv.setMaxLines(2);
        bioTv.setEllipsize(TextUtils.TruncateAt.END);
        bioTv.setPadding(UiKit.dp(this, 16), 0, UiKit.dp(this, 16), UiKit.dp(this, 12));
        bioTv.setVisibility(View.GONE);
        bioTv.setOnClickListener(new View.OnClickListener() {
    @Override
            public void onClick(View v) {
                if (channelData != null) showAboutSheet(channelData);
            }
        });
        body.addView(bioTv);

        final boolean[] isSub = {KaiTubeDb.get(this).isSubscribed(channelUrl)};
        final TextView subBtn = UiKit.label(this, isSub[0] ? "Subscribed" : "Subscribe", 13.5f,
                isSub[0] ? ThemeManager.textPrimary(this) : ThemeManager.onAccentColor(this), UiKit.fontBold(this));
        subBtn.setGravity(Gravity.CENTER);
        subBtn.setBackground(UiKit.roundedRect(
                isSub[0] ? ThemeManager.surface2Color(this) : ThemeManager.accent(this),
                UiKit.dp(this, 20), 0, 0));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, UiKit.dp(this, 40));
        slp.setMargins(UiKit.dp(this, 16), 0, UiKit.dp(this, 16), UiKit.dp(this, 12));
        subBtn.setLayoutParams(slp);
        subBtn.setOnClickListener(new View.OnClickListener() {
    @Override
            public void onClick(View v) {
                isSub[0] = !isSub[0];
                String av = channelData != null ? channelData.avatarUrl : "";
                KaiTubeDb.get(ChannelActivity.this).setSubscribed(channelUrl, channelName, av, isSub[0]);
                subBtn.setText(isSub[0] ? "Subscribed" : "Subscribe");
                subBtn.setTextColor(isSub[0] ? ThemeManager.textPrimary(ChannelActivity.this) : ThemeManager.onAccentColor(ChannelActivity.this));
        subBtn.setBackground(UiKit.roundedRect(
                        isSub[0] ? ThemeManager.surface2Color(ChannelActivity.this)
                                : ThemeManager.accent(ChannelActivity.this),
                        UiKit.dp(ChannelActivity.this, 20), 0, 0));
                Toast.makeText(ChannelActivity.this,
                        isSub[0] ? "Subscribed locally" : "Unsubscribed", Toast.LENGTH_SHORT).show();
            }
        });
        body.addView(subBtn);

        // Organized Tabs: Videos | Playlists | About
        LinearLayout tabRow = new LinearLayout(this);
        tabRow.setOrientation(LinearLayout.HORIZONTAL);
        tabRow.setPadding(UiKit.dp(this, 16), 0, UiKit.dp(this, 16), 0);

        final TextView tabVideos = UiKit.label(this, "Videos", 13.5f,
                ThemeManager.textPrimary(this), UiKit.fontSemiBold(this));
        tabVideos.setPadding(0, UiKit.dp(this, 10), UiKit.dp(this, 22), UiKit.dp(this, 10));

        final TextView tabPlaylists = UiKit.label(this, "Playlists", 13.5f,
                ThemeManager.textMuted(this), UiKit.fontSemiBold(this));
        tabPlaylists.setPadding(0, UiKit.dp(this, 10), UiKit.dp(this, 22), UiKit.dp(this, 10));

        final TextView tabAbout = UiKit.label(this, "About", 13.5f,
                ThemeManager.textMuted(this), UiKit.fontSemiBold(this));
        tabAbout.setPadding(0, UiKit.dp(this, 10), UiKit.dp(this, 22), UiKit.dp(this, 10));

        tabRow.addView(tabVideos);
        tabRow.addView(tabPlaylists);
        tabRow.addView(tabAbout);
        body.addView(tabRow);
        body.addView(UiKit.divider(this));

        // Videos Tab Container (Sort chips: Latest | Popular | Oldest + Video list)
        final LinearLayout videosSection = new LinearLayout(this);
        videosSection.setOrientation(LinearLayout.VERTICAL);

        final LinearLayout sortRow = new LinearLayout(this);
        sortRow.setOrientation(LinearLayout.HORIZONTAL);
        sortRow.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 12), UiKit.dp(this, 14), UiKit.dp(this, 10));
        videosSection.addView(sortRow);

        final LinearLayout videosList = new LinearLayout(this);
        videosList.setOrientation(LinearLayout.VERTICAL);
        videosSection.addView(videosList);

        final ProgressBar loader = new ProgressBar(this);
        LinearLayout.LayoutParams lplp = new LinearLayout.LayoutParams(UiKit.dp(this, 28), UiKit.dp(this, 28));
        lplp.gravity = Gravity.CENTER_HORIZONTAL;
        lplp.topMargin = UiKit.dp(this, 24);
        videosList.addView(loader, lplp);

        final LinearLayout playlistsSection = new LinearLayout(this);
        playlistsSection.setOrientation(LinearLayout.VERTICAL);
        playlistsSection.setPadding(0, UiKit.dp(this, 12), 0, 0);
        playlistsSection.setVisibility(View.GONE);

        final LinearLayout aboutSection = new LinearLayout(this);
        aboutSection.setOrientation(LinearLayout.VERTICAL);
        aboutSection.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 14), UiKit.dp(this, 16), UiKit.dp(this, 14));
        aboutSection.setVisibility(View.GONE);

        body.addView(videosSection);
        body.addView(playlistsSection);
        body.addView(aboutSection);

        final ProgressBar moreSpinner = new ProgressBar(this);
        moreSpinner.setVisibility(View.GONE);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(UiKit.dp(this, 24), UiKit.dp(this, 24));
        mlp.gravity = Gravity.CENTER_HORIZONTAL;
        mlp.topMargin = UiKit.dp(this, 12);
        body.addView(moreSpinner, mlp);

        Runnable refreshTabs = new Runnable() {
    @Override
            public void run() {
                tabVideos.setTextColor(activeSubTab == 0 ? ThemeManager.textPrimary(ChannelActivity.this) : ThemeManager.textMuted(ChannelActivity.this));
                tabPlaylists.setTextColor(activeSubTab == 1 ? ThemeManager.textPrimary(ChannelActivity.this) : ThemeManager.textMuted(ChannelActivity.this));
                tabAbout.setTextColor(activeSubTab == 2 ? ThemeManager.textPrimary(ChannelActivity.this) : ThemeManager.textMuted(ChannelActivity.this));
                videosSection.setVisibility(activeSubTab == 0 ? View.VISIBLE : View.GONE);
                playlistsSection.setVisibility(activeSubTab == 1 ? View.VISIBLE : View.GONE);
                aboutSection.setVisibility(activeSubTab == 2 ? View.VISIBLE : View.GONE);
            }
        };
        tabVideos.setOnClickListener(new View.OnClickListener() {
    @Override
            public void onClick(View v) {
                activeSubTab = 0;
                refreshTabs.run();
            }
        });
        tabPlaylists.setOnClickListener(new View.OnClickListener() {
    @Override
            public void onClick(View v) {
                activeSubTab = 1;
                refreshTabs.run();
            }
        });
        tabAbout.setOnClickListener(new View.OnClickListener() {
    @Override
            public void onClick(View v) {
                activeSubTab = 2;
                refreshTabs.run();
            }
        });

        body.setPadding(body.getPaddingLeft(), body.getPaddingTop(), body.getPaddingRight(), UiKit.dp(this, 96));
        sv.addView(body);
        root.addView(sv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        miniPlayerHost = MiniPlayerHost.attach(this);

        sv.setOnScrollChangeListener(new View.OnScrollChangeListener() {
    @Override
            public void onScrollChange(View v, int scrollX, int scrollY, int oldScrollX, int oldScrollY) {
                if (activeSubTab != 0 || loadingMore || videosPage == null || videosPage.nextPage == null) return;
                int contentH = body.getHeight();
                int viewH = sv.getHeight();
                if (contentH > 0 && (scrollY + viewH) >= (contentH - UiKit.dp(ChannelActivity.this, 500))) {
                    loadMoreVideos(videosList, moreSpinner);
            }
            }
        });

        rebuildSortRow(sortRow, videosList);

        YouTubeRepository.fetchChannel(channelUrl, new YouTubeRepository.Callback<KaiTubeModels.ChannelData>() {
    @Override
            public void onSuccess(KaiTubeModels.ChannelData ch) {
                channelData = ch;
                if (!ch.name.isEmpty()) {
                    channelName = ch.name;
                    titleTv.setText(ch.name);
            }
                if (!ch.bannerUrl.isEmpty()) ImageLoader.loadHero(banner, ch.bannerUrl);
                if (!ch.avatarUrl.isEmpty()) ImageLoader.loadAvatar(avatarImg, ch.avatarUrl, 72);

                String subTxt = ch.subscriberCount > 0
                        ? UiKit.formatViews(ch.subscriberCount).replace("views", "subscribers")
                        : "YouTube Channel";
                if (ch.verified) subTxt += "  \u00B7  Verified";
                statsTv.setText(subTxt);

                if (!ch.description.isEmpty()) {
                    bioTv.setText(ch.description.replace('\n', ' ').trim());
                    bioTv.setVisibility(View.VISIBLE);
                    TextView aboutTv = UiKit.label(ChannelActivity.this, "", 13.5f,
                            ThemeManager.textPrimary(ChannelActivity.this), UiKit.fontRegular(ChannelActivity.this));
                    aboutTv.setLineSpacing(UiKit.dp(ChannelActivity.this, 2), 1.0f);
                    RichLinkHelper.apply(ChannelActivity.this, aboutTv, ch.description, null, null);
                    aboutSection.addView(aboutTv);
                } else {
                    aboutSection.addView(UiKit.label(ChannelActivity.this, "No description provided.", 13.5f,
                            ThemeManager.textMuted(ChannelActivity.this), UiKit.fontRegular(ChannelActivity.this)));
            }

                // Populate Videos
                allChannelVideos.clear();
                seenIds.clear();
                videosPage = ch.videosPage;
                for (KaiTubeModels.VideoItem v : ch.videos) {
                    if (seenIds.add(v.id)) allChannelVideos.add(v);
            }
                renderSortedVideos(videosList);

                // Populate Playlists
                playlistsSection.removeAllViews();
                if (ch.playlists.isEmpty()) {
                    playlistsSection.addView(UiKit.label(ChannelActivity.this,
                            "No public playlists on this channel.", 13.5f,
                            ThemeManager.textMuted(ChannelActivity.this), UiKit.fontRegular(ChannelActivity.this)));
                } else {
                    for (KaiTubeModels.RemotePlaylistItem pl : ch.playlists) {
                        playlistsSection.addView(playlistRow(pl));
            }
            }
            }

    @Override
            public void onError(String message) {
                videosList.removeAllViews();
                statsTv.setText("Could not load channel");
                videosList.addView(UiKit.label(ChannelActivity.this, message, 13f,
                            ThemeManager.textMuted(ChannelActivity.this), UiKit.fontRegular(ChannelActivity.this)));
            }
        });
            }

    private void rebuildSortRow(final LinearLayout sortRow, final LinearLayout videosList) {
        sortRow.removeAllViews();
        String[] labels = {"Latest", "Popular", "Oldest"};
        for (int i = 0; i < labels.length; i++) {
            final int mode = i;
            sortRow.addView(UiKit.chip(this, labels[i], activeSort == i, new Runnable() {
    @Override
            public void run() {
                    activeSort = mode;
        rebuildSortRow(sortRow, videosList);
                renderSortedVideos(videosList);
            }
            }));
            }
            }

    private void renderSortedVideos(LinearLayout videosList) {
                videosList.removeAllViews();
        if (allChannelVideos.isEmpty()) {
            videosList.addView(UiKit.label(this, "No videos found on this channel.", 13.5f,
                    ThemeManager.textMuted(this), UiKit.fontRegular(this)));
            return;
            }
        List<KaiTubeModels.VideoItem> display = new ArrayList<>(allChannelVideos);
        if (activeSort == SORT_POPULAR) {
            Collections.sort(display, new Comparator<KaiTubeModels.VideoItem>() {
    @Override
                public int compare(KaiTubeModels.VideoItem a, KaiTubeModels.VideoItem b) {
                    return Long.compare(b.viewCount, a.viewCount);
            }
        });
        } else if (activeSort == SORT_OLDEST) {
            Collections.reverse(display);
            }

        VideoCardBuilder.VideoActions actions = new VideoCardBuilder.VideoActions() {
    @Override
            public void onPlay(KaiTubeModels.VideoItem item) {
                VideoCardBuilder.openPlayer(ChannelActivity.this, item);
            }

    @Override
            public void onMore(KaiTubeModels.VideoItem item) {
                DownloadPickerHelper.showVideoActionMenu(ChannelActivity.this, item);
            }

    @Override
            public void onChannel(KaiTubeModels.VideoItem item) {
            }
        };
        for (KaiTubeModels.VideoItem v : display) {
            videosList.addView(VideoCardBuilder.feedCard(this, v, actions));
            }
            }

    private LinearLayout playlistRow(final KaiTubeModels.RemotePlaylistItem pl) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 8), UiKit.dp(this, 14), UiKit.dp(this, 8));

        final float rad = UiKit.dp(this, 10);
        FrameLayout thumb = new FrameLayout(this);
        thumb.setBackgroundColor(ThemeManager.surfaceColor(this));
        thumb.setClipToOutline(true);
        thumb.setOutlineProvider(new ViewOutlineProvider() {
    @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), rad);
            }
        });
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(UiKit.dp(this, 142), UiKit.dp(this, 80));
        tlp.setMarginEnd(UiKit.dp(this, 12));
        thumb.setLayoutParams(tlp);

        ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        thumb.addView(iv, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        ImageLoader.load(iv, pl.thumbnailUrl);

        if (pl.streamCount > 0) {
            TextView cnt = UiKit.label(this, pl.streamCount + " videos", 10f, 0xFFFFFFFF, UiKit.fontSemiBold(this));
            cnt.setBackground(UiKit.roundedRect(0xD6000000, UiKit.dp(this, 4), 0, 0));
            cnt.setPadding(UiKit.dp(this, 5), UiKit.dp(this, 2), UiKit.dp(this, 5), UiKit.dp(this, 2));
            FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
            clp.gravity = Gravity.BOTTOM | Gravity.END;
            clp.setMargins(0, 0, UiKit.dp(this, 5), UiKit.dp(this, 5));
            thumb.addView(cnt, clp);
            }
        row.addView(thumb);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView title = UiKit.label(this, pl.name, 14f, ThemeManager.textPrimary(this), UiKit.fontSemiBold(this));
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(title);
        TextView sub = UiKit.label(this, pl.streamCount > 0 ? (pl.streamCount + " videos") : "Playlist",
                12f, ThemeManager.textMuted(this), UiKit.fontRegular(this));
        sub.setPadding(0, UiKit.dp(this, 4), 0, 0);
        col.addView(sub);
        row.addView(col);

        row.addView(UiKit.iconView(this, R.drawable.ic_chevron_right, 18, ThemeManager.textMuted(this)));
        row.setOnClickListener(new View.OnClickListener() {
    @Override
            public void onClick(View v) {
                Intent i = new Intent(ChannelActivity.this, PlaylistActivity.class);
                i.putExtra(PlaylistActivity.EXTRA_REMOTE_URL, pl.url);
                i.putExtra(PlaylistActivity.EXTRA_NAME, pl.name);
                startActivity(i);
            }
        });
        return row;
            }

    private void loadMoreVideos(final LinearLayout videosList, final ProgressBar spinner) {
        if (loadingMore || videosPage == null || videosPage.nextPage == null) return;
        loadingMore = true;
        spinner.setVisibility(View.VISIBLE);

        YouTubeRepository.fetchMoreChannelVideos(videosPage, seenIds,
                new YouTubeRepository.Callback<KaiTubeModels.FeedPage>() {
    @Override
                    public void onSuccess(KaiTubeModels.FeedPage next) {
                        loadingMore = false;
                        spinner.setVisibility(View.GONE);
                        videosPage = next;
                        for (KaiTubeModels.VideoItem v : next.items) {
                            if (seenIds.add(v.id)) {
                                allChannelVideos.add(v);
            }
            }
                renderSortedVideos(videosList);
            }

    @Override
            public void onError(String message) {
                        loadingMore = false;
                        spinner.setVisibility(View.GONE);
            }
        });
            }

    private void showAboutSheet(final KaiTubeModels.ChannelData ch) {
        UiKit.showBottomSheet(this, ch.name, "About channel", new UiKit.SheetContentBuilder() {
    @Override
            public void build(LinearLayout body, final Dialog dialog) {
                TextView tv = UiKit.label(ChannelActivity.this, "", 13.5f,
                        ThemeManager.textPrimary(ChannelActivity.this), UiKit.fontRegular(ChannelActivity.this));
                tv.setLineSpacing(UiKit.dp(ChannelActivity.this, 2), 1.0f);
                tv.setPadding(UiKit.dp(ChannelActivity.this, 10), UiKit.dp(ChannelActivity.this, 4),
                        UiKit.dp(ChannelActivity.this, 10), UiKit.dp(ChannelActivity.this, 10));
                RichLinkHelper.apply(ChannelActivity.this, tv, ch.description, null, new Runnable() {
                    @Override
                    public void run() {
                        dialog.dismiss();
                    }
                });
                body.addView(tv);
            }
        });
            }

    @Override
    public void finish() {
        super.finish();
        AnimKit.transitionPop(this);
            }
            
    @Override
    protected void onResume() {
        super.onResume();
        if (miniPlayerHost != null) miniPlayerHost.onResume();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (miniPlayerHost != null) miniPlayerHost.onPause();
    }

    @Override
    protected void onDestroy() {
        if (miniPlayerHost != null) miniPlayerHost.onDestroy();
        super.onDestroy();
    }
}
