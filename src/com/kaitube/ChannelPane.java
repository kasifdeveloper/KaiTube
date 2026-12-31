package com.kaitube;

import android.app.Dialog;
import android.content.Intent;
import android.graphics.Outline;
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
 * In-window Single-Activity Pane for Channel Page (Videos | Playlists | About).
 */
public class ChannelPane extends AppPane {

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
    private int activeSubTab = 0;
    private int activeSort = SORT_LATEST;

    public ChannelPane(MainActivity act, Intent args) {
        super(act, args);
    }

    @Override
    public View onCreateView() {
        channelUrl = args.getStringExtra(ChannelActivity.EXTRA_URL);
        channelName = args.getStringExtra(ChannelActivity.EXTRA_NAME);
        if (channelName == null) channelName = "Channel";

        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(ThemeManager.bgColor(act));
        root.setClickable(true);
        root.setFocusable(true);
        root.addView(UiKit.subScreenHeader(act, channelName, null));

        final ScrollView sv = new ScrollView(act);
        sv.setVerticalScrollBarEnabled(false);
        final LinearLayout body = new LinearLayout(act);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, 0, 0, UiKit.dp(act, 96));

        final ImageView banner = new ImageView(act);
        banner.setScaleType(ImageView.ScaleType.CENTER_CROP);
        banner.setBackgroundColor(ThemeManager.surfaceColor(act));
        banner.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, UiKit.dp(act, 108)));
        body.addView(banner);

        LinearLayout head = new LinearLayout(act);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(UiKit.dp(act, 16), UiKit.dp(act, 14), UiKit.dp(act, 16), UiKit.dp(act, 10));

        final FrameLayout avatarWrap = new FrameLayout(act);
        final int avSize = UiKit.dp(act, 60);
        avatarWrap.setLayoutParams(new LinearLayout.LayoutParams(avSize, avSize));
        avatarWrap.setClipToOutline(true);
        avatarWrap.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setOval(0, 0, view.getWidth(), view.getHeight());
            }
        });
        avatarWrap.addView(UiKit.avatarBadge(act, channelName, 60));
        final ImageView avatarImg = new ImageView(act);
        avatarImg.setScaleType(ImageView.ScaleType.CENTER_CROP);
        avatarWrap.addView(avatarImg, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        head.addView(avatarWrap);

        LinearLayout titleCol = new LinearLayout(act);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tlp.setMarginStart(UiKit.dp(act, 14));
        titleCol.setLayoutParams(tlp);

        final TextView titleTv = UiKit.label(act, channelName, 19.5f,
                ThemeManager.textPrimary(act), UiKit.fontBold(act));
        titleTv.setLetterSpacing(-0.025f);
        titleCol.addView(titleTv);

        final TextView statsTv = UiKit.label(act, "Loading channel...", 12f,
                ThemeManager.textMuted(act), UiKit.fontRegular(act));
        statsTv.setPadding(0, UiKit.dp(act, 3), 0, 0);
        titleCol.addView(statsTv);
        head.addView(titleCol);
        body.addView(head);

        final TextView bioTv = UiKit.label(act, "", 12.5f,
                ThemeManager.textMuted(act), UiKit.fontRegular(act));
        bioTv.setMaxLines(2);
        bioTv.setEllipsize(TextUtils.TruncateAt.END);
        bioTv.setPadding(UiKit.dp(act, 16), 0, UiKit.dp(act, 16), UiKit.dp(act, 12));
        bioTv.setVisibility(View.GONE);
        bioTv.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (channelData != null) showAboutSheet(channelData);
            }
        });
        body.addView(bioTv);

        final boolean[] isSub = {KaiTubeDb.get(act).isSubscribed(channelUrl)};
        final TextView subBtn = UiKit.label(act, isSub[0] ? "Subscribed" : "Subscribe", 13.5f,
                isSub[0] ? ThemeManager.textPrimary(act) : ThemeManager.onAccentColor(act), UiKit.fontBold(act));
        subBtn.setGravity(Gravity.CENTER);
        subBtn.setBackground(UiKit.roundedRect(
                isSub[0] ? ThemeManager.surface2Color(act) : ThemeManager.accent(act),
                UiKit.dp(act, 20), 0, 0));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, UiKit.dp(act, 40));
        slp.setMargins(UiKit.dp(act, 16), 0, UiKit.dp(act, 16), UiKit.dp(act, 12));
        subBtn.setLayoutParams(slp);
        subBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                isSub[0] = !isSub[0];
                String av = channelData != null ? channelData.avatarUrl : "";
                KaiTubeDb.get(act).setSubscribed(channelUrl, channelName, av, isSub[0]);
                subBtn.setText(isSub[0] ? "Subscribed" : "Subscribe");
                subBtn.setTextColor(isSub[0] ? ThemeManager.textPrimary(act) : ThemeManager.onAccentColor(act));
                subBtn.setBackground(UiKit.roundedRect(
                        isSub[0] ? ThemeManager.surface2Color(act) : ThemeManager.accent(act),
                        UiKit.dp(act, 20), 0, 0));
                Toast.makeText(act, isSub[0] ? "Subscribed locally" : "Unsubscribed", Toast.LENGTH_SHORT).show();
            }
        });
        body.addView(subBtn);

        LinearLayout tabRow = new LinearLayout(act);
        tabRow.setOrientation(LinearLayout.HORIZONTAL);
        tabRow.setPadding(UiKit.dp(act, 16), 0, UiKit.dp(act, 16), 0);

        final TextView tabVideos = UiKit.label(act, "Videos", 13.5f,
                ThemeManager.textPrimary(act), UiKit.fontSemiBold(act));
        tabVideos.setPadding(0, UiKit.dp(act, 10), UiKit.dp(act, 22), UiKit.dp(act, 10));

        final TextView tabPlaylists = UiKit.label(act, "Playlists", 13.5f,
                ThemeManager.textMuted(act), UiKit.fontSemiBold(act));
        tabPlaylists.setPadding(0, UiKit.dp(act, 10), UiKit.dp(act, 22), UiKit.dp(act, 10));

        final TextView tabAbout = UiKit.label(act, "About", 13.5f,
                ThemeManager.textMuted(act), UiKit.fontSemiBold(act));
        tabAbout.setPadding(0, UiKit.dp(act, 10), UiKit.dp(act, 22), UiKit.dp(act, 10));

        tabRow.addView(tabVideos);
        tabRow.addView(tabPlaylists);
        tabRow.addView(tabAbout);
        body.addView(tabRow);
        body.addView(UiKit.divider(act));

        final LinearLayout videosSection = new LinearLayout(act);
        videosSection.setOrientation(LinearLayout.VERTICAL);

        final LinearLayout sortRow = new LinearLayout(act);
        sortRow.setOrientation(LinearLayout.HORIZONTAL);
        sortRow.setPadding(UiKit.dp(act, 14), UiKit.dp(act, 12), UiKit.dp(act, 14), UiKit.dp(act, 10));
        videosSection.addView(sortRow);

        final LinearLayout videosList = new LinearLayout(act);
        videosList.setOrientation(LinearLayout.VERTICAL);
        videosSection.addView(videosList);

        final ProgressBar loader = new ProgressBar(act);
        LinearLayout.LayoutParams lplp = new LinearLayout.LayoutParams(UiKit.dp(act, 28), UiKit.dp(act, 28));
        lplp.gravity = Gravity.CENTER_HORIZONTAL;
        lplp.topMargin = UiKit.dp(act, 24);
        videosList.addView(loader, lplp);

        final LinearLayout playlistsSection = new LinearLayout(act);
        playlistsSection.setOrientation(LinearLayout.VERTICAL);
        playlistsSection.setPadding(0, UiKit.dp(act, 12), 0, 0);
        playlistsSection.setVisibility(View.GONE);

        final LinearLayout aboutSection = new LinearLayout(act);
        aboutSection.setOrientation(LinearLayout.VERTICAL);
        aboutSection.setPadding(UiKit.dp(act, 16), UiKit.dp(act, 14), UiKit.dp(act, 16), UiKit.dp(act, 14));
        aboutSection.setVisibility(View.GONE);

        body.addView(videosSection);
        body.addView(playlistsSection);
        body.addView(aboutSection);

        final ProgressBar moreSpinner = new ProgressBar(act);
        moreSpinner.setVisibility(View.GONE);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(UiKit.dp(act, 24), UiKit.dp(act, 24));
        mlp.gravity = Gravity.CENTER_HORIZONTAL;
        mlp.topMargin = UiKit.dp(act, 12);
        body.addView(moreSpinner, mlp);

        final Runnable refreshTabs = new Runnable() {
            @Override
            public void run() {
                tabVideos.setTextColor(activeSubTab == 0 ? ThemeManager.textPrimary(act) : ThemeManager.textMuted(act));
                tabPlaylists.setTextColor(activeSubTab == 1 ? ThemeManager.textPrimary(act) : ThemeManager.textMuted(act));
                tabAbout.setTextColor(activeSubTab == 2 ? ThemeManager.textPrimary(act) : ThemeManager.textMuted(act));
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

        sv.addView(body);
        root.addView(sv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        sv.setOnScrollChangeListener(new View.OnScrollChangeListener() {
            @Override
            public void onScrollChange(View v, int scrollX, int scrollY, int oldScrollX, int oldScrollY) {
                if (isPaneDead() || activeSubTab != 0 || loadingMore || videosPage == null || videosPage.nextPage == null) return;
                int contentH = body.getHeight();
                int viewH = sv.getHeight();
                if (contentH > 0 && (scrollY + viewH) >= (contentH - UiKit.dp(act, 500))) {
                    loadMoreVideos(videosList, moreSpinner);
                }
            }
        });

        rebuildSortRow(sortRow, videosList);

        YouTubeRepository.fetchChannel(channelUrl, new YouTubeRepository.Callback<KaiTubeModels.ChannelData>() {
            @Override
            public void onSuccess(KaiTubeModels.ChannelData ch) {
                if (isPaneDead()) return;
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
                    TextView aboutTv = UiKit.label(act, "", 13.5f,
                            ThemeManager.textPrimary(act), UiKit.fontRegular(act));
                    aboutTv.setLineSpacing(UiKit.dp(act, 2), 1.0f);
                    RichLinkHelper.apply(act, aboutTv, ch.description, null, null);
                    aboutSection.addView(aboutTv);
                } else {
                    aboutSection.addView(UiKit.label(act, "No description provided.", 13.5f,
                            ThemeManager.textMuted(act), UiKit.fontRegular(act)));
                }

                allChannelVideos.clear();
                seenIds.clear();
                videosPage = ch.videosPage;
                for (KaiTubeModels.VideoItem v : ch.videos) {
                    if (seenIds.add(v.id)) allChannelVideos.add(v);
                }
                renderSortedVideos(videosList);

                playlistsSection.removeAllViews();
                if (ch.playlists.isEmpty()) {
                    playlistsSection.addView(UiKit.label(act,
                            "No public playlists on this channel.", 13.5f,
                            ThemeManager.textMuted(act), UiKit.fontRegular(act)));
                } else {
                    for (KaiTubeModels.RemotePlaylistItem pl : ch.playlists) {
                        playlistsSection.addView(playlistRow(pl));
                    }
                }
            }

            @Override
            public void onError(String message) {
                if (isPaneDead()) return;
                videosList.removeAllViews();
                statsTv.setText("Could not load channel");
                videosList.addView(UiKit.label(act, message, 13f,
                        ThemeManager.textMuted(act), UiKit.fontRegular(act)));
            }
        });

        return root;
    }

    private void rebuildSortRow(final LinearLayout sortRow, final LinearLayout videosList) {
        sortRow.removeAllViews();
        String[] labels = {"Latest", "Popular", "Oldest"};
        for (int i = 0; i < labels.length; i++) {
            final int mode = i;
            sortRow.addView(UiKit.chip(act, labels[i], activeSort == i, new Runnable() {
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
        if (isPaneDead()) return;
        videosList.removeAllViews();
        if (allChannelVideos.isEmpty()) {
            videosList.addView(UiKit.label(act, "No videos found on this channel.", 13.5f,
                    ThemeManager.textMuted(act), UiKit.fontRegular(act)));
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
                VideoCardBuilder.openPlayer(act, item);
            }

            @Override
            public void onMore(KaiTubeModels.VideoItem item) {
                DownloadPickerHelper.showVideoActionMenu(act, item);
            }

            @Override
            public void onChannel(KaiTubeModels.VideoItem item) {
            }
        };
        for (KaiTubeModels.VideoItem v : display) {
            videosList.addView(VideoCardBuilder.feedCard(act, v, actions));
        }
    }

    private LinearLayout playlistRow(final KaiTubeModels.RemotePlaylistItem pl) {
        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(UiKit.dp(act, 14), UiKit.dp(act, 8), UiKit.dp(act, 14), UiKit.dp(act, 8));

        final float rad = UiKit.dp(act, 10);
        FrameLayout thumb = new FrameLayout(act);
        thumb.setBackgroundColor(ThemeManager.surfaceColor(act));
        thumb.setClipToOutline(true);
        thumb.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), rad);
            }
        });
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(UiKit.dp(act, 142), UiKit.dp(act, 80));
        tlp.setMarginEnd(UiKit.dp(act, 12));
        thumb.setLayoutParams(tlp);

        ImageView iv = new ImageView(act);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        thumb.addView(iv, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        ImageLoader.load(iv, pl.thumbnailUrl);

        if (pl.streamCount > 0) {
            TextView cnt = UiKit.label(act, pl.streamCount + " videos", 10f, 0xFFFFFFFF, UiKit.fontSemiBold(act));
            cnt.setBackground(UiKit.roundedRect(0xD6000000, UiKit.dp(act, 4), 0, 0));
            cnt.setPadding(UiKit.dp(act, 5), UiKit.dp(act, 2), UiKit.dp(act, 5), UiKit.dp(act, 2));
            FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
            clp.gravity = Gravity.BOTTOM | Gravity.END;
            clp.setMargins(0, 0, UiKit.dp(act, 5), UiKit.dp(act, 5));
            thumb.addView(cnt, clp);
        }
        row.addView(thumb);

        LinearLayout col = new LinearLayout(act);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView title = UiKit.label(act, pl.name, 14f, ThemeManager.textPrimary(act), UiKit.fontSemiBold(act));
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(title);
        TextView sub = UiKit.label(act, pl.streamCount > 0 ? (pl.streamCount + " videos") : "Playlist",
                12f, ThemeManager.textMuted(act), UiKit.fontRegular(act));
        sub.setPadding(0, UiKit.dp(act, 4), 0, 0);
        col.addView(sub);
        row.addView(col);

        row.addView(UiKit.iconView(act, R.drawable.ic_chevron_right, 18, ThemeManager.textMuted(act)));
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(act, PlaylistActivity.class);
                i.putExtra(PlaylistActivity.EXTRA_REMOTE_URL, pl.url);
                i.putExtra(PlaylistActivity.EXTRA_NAME, pl.name);
                MainActivity.openPlaylist(act, i);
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
                        if (isPaneDead()) return;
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
                        if (isPaneDead()) return;
                        loadingMore = false;
                        spinner.setVisibility(View.GONE);
                    }
                });
    }

    private void showAboutSheet(final KaiTubeModels.ChannelData ch) {
        UiKit.showBottomSheet(act, ch.name, "About channel", new UiKit.SheetContentBuilder() {
            @Override
            public void build(LinearLayout body, final Dialog dialog) {
                TextView tv = UiKit.label(act, "", 13.5f,
                        ThemeManager.textPrimary(act), UiKit.fontRegular(act));
                tv.setLineSpacing(UiKit.dp(act, 2), 1.0f);
                tv.setPadding(UiKit.dp(act, 10), UiKit.dp(act, 4),
                        UiKit.dp(act, 10), UiKit.dp(act, 10));
                RichLinkHelper.apply(act, tv, ch.description, null, new Runnable() {
                    @Override
                    public void run() {
                        dialog.dismiss();
                    }
                });
                body.addView(tv);
            }
        });
    }
}
