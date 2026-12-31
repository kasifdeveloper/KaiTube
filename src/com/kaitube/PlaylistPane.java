package com.kaitube;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.PorterDuff;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * In-window Single-Activity Pane for Modern Playlist View (local & remote playlists).
 */
public class PlaylistPane extends AppPane {

    private final List<KaiTubeModels.VideoItem> items = new ArrayList<>();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private String selectedFilter = "All";
    private String searchQuery = "";
    private LinearLayout headerWrap;
    private ImageView heroThumbView;
    private FrameLayout creatorAvatarWrap;
    private String currentCreatorAvatar = "";
    private TextView creatorTv;
    private TextView metaTv;
    private TextView progressLabelTv;
    private View progressFillView;
    private FrameLayout progressTrackWrap;
    private LinearLayout chipRow;
    private LinearLayout listWrap;
    private boolean ambientApplied = false;

    public PlaylistPane(MainActivity act, Intent args) {
        super(act, args);
    }

    @Override
    public View onCreateView() {
        long id = args.getLongExtra(PlaylistActivity.EXTRA_ID, 1L);
        String rawName = args.getStringExtra(PlaylistActivity.EXTRA_NAME);
        final String playlistName = (rawName != null && !rawName.trim().isEmpty()) ? rawName.trim() : "Playlist";
        final String remoteUrl = args.getStringExtra(PlaylistActivity.EXTRA_REMOTE_URL);
        final String initThumb = args.getStringExtra(PlaylistActivity.EXTRA_THUMB);
        final String initCreator = args.getStringExtra(PlaylistActivity.EXTRA_CREATOR);
        final String initCreatorAvatar = args.getStringExtra(PlaylistActivity.EXTRA_CREATOR_AVATAR);
        if (initCreatorAvatar != null) currentCreatorAvatar = initCreatorAvatar;

        final int bgCol = ThemeManager.bgColor(act);
        final boolean isLight = ThemeManager.isLight(act);

        ScrollView mainScroll = new ScrollView(act);
        mainScroll.setBackgroundColor(bgCol);
        mainScroll.setVerticalScrollBarEnabled(false);
        mainScroll.setClickable(true);
        mainScroll.setFocusable(true);

        LinearLayout page = new LinearLayout(act);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setFocusable(true);
        page.setFocusableInTouchMode(true);
        page.setPadding(0, 0, 0, UiKit.statusBarHeight(act) + UiKit.dp(act, 24));
        mainScroll.addView(page);

        headerWrap = new LinearLayout(act);
        headerWrap.setOrientation(LinearLayout.VERTICAL);
        headerWrap.setPadding(0, UiKit.statusBarHeight(act) + UiKit.dp(act, 6), 0, UiKit.dp(act, 16));
        applyHeaderGradient(isLight ? 0xFFDDE7EE : 0xFF143844);

        LinearLayout topBar = new LinearLayout(act);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(UiKit.dp(act, 8), UiKit.dp(act, 4), UiKit.dp(act, 10), UiKit.dp(act, 8));

        ImageView backBtn = UiKit.iconButton(act, R.drawable.ic_back, 21, 40,
                ThemeManager.textPrimary(act), new Runnable() {
                    @Override
                    public void run() {
                        closeSelf();
                    }
                });
        topBar.addView(backBtn);

        View topSpacer = new View(act);
        topBar.addView(topSpacer, new LinearLayout.LayoutParams(0, 1, 1f));

        final LinearLayout inlineSearchBar = new LinearLayout(act);
        inlineSearchBar.setOrientation(LinearLayout.HORIZONTAL);
        inlineSearchBar.setGravity(Gravity.CENTER_VERTICAL);
        inlineSearchBar.setVisibility(View.GONE);
        inlineSearchBar.setBackground(UiKit.roundedRect(
                isLight ? 0xE6FFFFFF : 0x55000000, UiKit.dp(act, 12), 1,
                isLight ? 0x22000000 : 0x28FFFFFF));
        inlineSearchBar.setPadding(UiKit.dp(act, 12), 0, UiKit.dp(act, 6), 0);
        LinearLayout.LayoutParams isbLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, UiKit.dp(act, 40));
        isbLp.setMargins(UiKit.dp(act, 14), 0, UiKit.dp(act, 14), UiKit.dp(act, 12));
        inlineSearchBar.setLayoutParams(isbLp);

        final EditText searchInput = new EditText(act);
        searchInput.setHint("Filter videos in playlist...");
        searchInput.setHintTextColor(ThemeManager.textMuted(act));
        searchInput.setTextColor(ThemeManager.textPrimary(act));
        searchInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        searchInput.setTypeface(UiKit.fontRegular(act));
        searchInput.setSingleLine(true);
        searchInput.setBackground(null);
        searchInput.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));
        searchInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                searchQuery = s != null ? s.toString().trim().toLowerCase() : "";
                renderItems();
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });
        inlineSearchBar.addView(searchInput);

        ImageView clearSearchBtn = UiKit.iconButton(act, R.drawable.ic_close, 16, 34,
                ThemeManager.textMuted(act), new Runnable() {
                    @Override
                    public void run() {
                        searchInput.setText("");
                        searchQuery = "";
                        inlineSearchBar.setVisibility(View.GONE);
                        hideKeyboard(searchInput);
                        renderItems();
                    }
                });
        inlineSearchBar.addView(clearSearchBtn);

        ImageView searchToggleBtn = UiKit.iconButton(act, R.drawable.ic_search, 20, 40,
                ThemeManager.textPrimary(act), new Runnable() {
                    @Override
                    public void run() {
                        if (inlineSearchBar.getVisibility() == View.VISIBLE) {
                            searchInput.setText("");
                            searchQuery = "";
                            inlineSearchBar.setVisibility(View.GONE);
                            hideKeyboard(searchInput);
                            renderItems();
                        } else {
                            inlineSearchBar.setVisibility(View.VISIBLE);
                            searchInput.requestFocus();
                            showKeyboard(searchInput);
                        }
                    }
                });
        topBar.addView(searchToggleBtn);

        ImageView topShareBtn = UiKit.iconButton(act, R.drawable.ic_share, 19, 40,
                ThemeManager.textPrimary(act), new Runnable() {
                    @Override
                    public void run() {
                        sharePlaylist(playlistName, remoteUrl);
                    }
                });
        topBar.addView(topShareBtn);
        headerWrap.addView(topBar);
        headerWrap.addView(inlineSearchBar);

        int screenW = act.getResources().getDisplayMetrics().widthPixels;
        int coverW = screenW - UiKit.dp(act, 28);
        int coverH = (int) (coverW * 9f / 16f);
        final int coverRad = UiKit.dp(act, 14);

        FrameLayout coverWrap = new FrameLayout(act);
        coverWrap.setBackgroundColor(ThemeManager.surface2Color(act));
        coverWrap.setClipToOutline(true);
        coverWrap.setElevation(UiKit.dp(act, 6));
        coverWrap.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), coverRad);
            }
        });
        LinearLayout.LayoutParams cvLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, coverH);
        cvLp.setMargins(UiKit.dp(act, 14), UiKit.dp(act, 2), UiKit.dp(act, 14), UiKit.dp(act, 14));
        coverWrap.setLayoutParams(cvLp);

        heroThumbView = new ImageView(act);
        heroThumbView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        heroThumbView.setLayoutParams(new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        coverWrap.addView(heroThumbView);
        headerWrap.addView(coverWrap);

        if (initThumb != null && !initThumb.isEmpty()) {
            ImageLoader.loadHero(heroThumbView, initThumb);
            extractAmbientColorAsync(initThumb);
        }

        TextView titleTv = UiKit.label(act, playlistName, 21f,
                ThemeManager.textPrimary(act), UiKit.fontBold(act));
        titleTv.setMaxLines(2);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        titleTv.setLineSpacing(UiKit.dp(act, 2), 1.0f);
        titleTv.setPadding(UiKit.dp(act, 14), 0, UiKit.dp(act, 14), UiKit.dp(act, 6));
        headerWrap.addView(titleTv);

        String initCreatorLabel = (initCreator != null && !initCreator.trim().isEmpty())
                ? initCreator.trim()
                : (remoteUrl != null ? "YouTube" : playlistName);
        String initCreatorText = (initCreator != null && !initCreator.trim().isEmpty())
                ? ("by " + initCreator.trim())
                : (remoteUrl != null ? "YouTube Playlist" : "Saved Playlist");
        LinearLayout creatorRow = new LinearLayout(act);
        creatorRow.setOrientation(LinearLayout.HORIZONTAL);
        creatorRow.setGravity(Gravity.CENTER_VERTICAL);
        creatorRow.setPadding(UiKit.dp(act, 14), UiKit.dp(act, 2), UiKit.dp(act, 14), UiKit.dp(act, 6));

        creatorAvatarWrap = UiKit.channelAvatarView(act, initCreatorLabel, currentCreatorAvatar, 24);
        LinearLayout.LayoutParams cavLp = new LinearLayout.LayoutParams(UiKit.dp(act, 24), UiKit.dp(act, 24));
        cavLp.setMarginEnd(UiKit.dp(act, 8));
        creatorRow.addView(creatorAvatarWrap, cavLp);

        creatorTv = UiKit.label(act, initCreatorText, 13.5f,
                ThemeManager.textPrimary(act), UiKit.fontMedium(act));
        creatorTv.setSingleLine(true);
        creatorTv.setEllipsize(TextUtils.TruncateAt.END);
        creatorRow.addView(creatorTv);
        headerWrap.addView(creatorRow);

        metaTv = UiKit.label(act, "Loading playlist...", 12.5f,
                ThemeManager.textMuted(act), UiKit.fontRegular(act));
        metaTv.setPadding(UiKit.dp(act, 14), 0, UiKit.dp(act, 14), UiKit.dp(act, 10));
        headerWrap.addView(metaTv);

        progressLabelTv = UiKit.label(act, "", 12f,
                ThemeManager.textPrimary(act), UiKit.fontRegular(act));
        progressLabelTv.setPadding(UiKit.dp(act, 14), 0, UiKit.dp(act, 14), UiKit.dp(act, 6));
        progressLabelTv.setVisibility(View.GONE);
        headerWrap.addView(progressLabelTv);

        progressTrackWrap = new FrameLayout(act);
        progressTrackWrap.setBackground(UiKit.roundedRect(
                isLight ? 0x22000000 : 0x2EFFFFFF, UiKit.dp(act, 3), 0, 0));
        LinearLayout.LayoutParams ptLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, UiKit.dp(act, 4));
        ptLp.setMargins(UiKit.dp(act, 14), 0, UiKit.dp(act, 14), UiKit.dp(act, 14));
        progressTrackWrap.setLayoutParams(ptLp);
        progressTrackWrap.setVisibility(View.GONE);

        progressFillView = new View(act);
        progressFillView.setBackground(UiKit.roundedRect(ThemeManager.accent(act), UiKit.dp(act, 3), 0, 0));
        progressTrackWrap.addView(progressFillView, new FrameLayout.LayoutParams(0, FrameLayout.LayoutParams.MATCH_PARENT));
        headerWrap.addView(progressTrackWrap);

        LinearLayout actionRow = new LinearLayout(act);
        actionRow.setOrientation(LinearLayout.HORIZONTAL);
        actionRow.setGravity(Gravity.CENTER_VERTICAL);
        actionRow.setPadding(UiKit.dp(act, 14), UiKit.dp(act, 2), UiKit.dp(act, 14), UiKit.dp(act, 4));

        LinearLayout playPill = new LinearLayout(act);
        playPill.setOrientation(LinearLayout.HORIZONTAL);
        playPill.setGravity(Gravity.CENTER);
        int playBg = isLight ? ThemeManager.accent(act) : 0xFFFFFFFF;
        int playFg = isLight ? ThemeManager.onAccentColor(act) : 0xFF0E0E12;
        playPill.setBackground(UiKit.roundedRect(playBg, UiKit.dp(act, 22), 0, 0));
        LinearLayout.LayoutParams ppLp = new LinearLayout.LayoutParams(0, UiKit.dp(act, 44), 1f);
        playPill.setLayoutParams(ppLp);

        ImageView playIc = UiKit.iconView(act, R.drawable.ic_play, 18, playFg);
        LinearLayout.LayoutParams piLp = new LinearLayout.LayoutParams(UiKit.dp(act, 18), UiKit.dp(act, 18));
        piLp.setMarginEnd(UiKit.dp(act, 8));
        playPill.addView(playIc, piLp);
        playPill.addView(UiKit.label(act, "Play all", 14.5f, playFg, UiKit.fontSemiBold(act)));
        playPill.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                playFromList(false);
            }
        });
        AnimKit.applyPressScale(playPill);
        actionRow.addView(playPill);

        actionRow.addView(buildCircleActionBtn(R.drawable.ic_shuffle, new Runnable() {
            @Override
            public void run() {
                playFromList(true);
            }
        }));

        if (remoteUrl != null && !remoteUrl.isEmpty()) {
            long existingPlId = -1L;
            for (KaiTubeModels.PlaylistData existing : KaiTubeDb.get(act).getPlaylists()) {
                if (existing.name != null && existing.name.equalsIgnoreCase(playlistName)) {
                    existingPlId = existing.id;
                    break;
                }
            }
            final long[] savedPlaylistId = {existingPlId};
            final FrameLayout saveCircle = new FrameLayout(act);
            int circleBg = isLight ? 0x1A000000 : 0x26FFFFFF;
            saveCircle.setBackground(UiKit.roundedRect(circleBg, UiKit.dp(act, 22), 0, 0));
            LinearLayout.LayoutParams scLp = new LinearLayout.LayoutParams(UiKit.dp(act, 44), UiKit.dp(act, 44));
            scLp.setMarginStart(UiKit.dp(act, 10));
            saveCircle.setLayoutParams(scLp);

            final ImageView saveIc = UiKit.iconView(act,
                    savedPlaylistId[0] > 0 ? R.drawable.ic_bookmark_filled : R.drawable.ic_bookmark,
                    20, savedPlaylistId[0] > 0 ? ThemeManager.accent(act) : ThemeManager.textPrimary(act));
            FrameLayout.LayoutParams sicLp = new FrameLayout.LayoutParams(UiKit.dp(act, 20), UiKit.dp(act, 20));
            sicLp.gravity = Gravity.CENTER;
            saveCircle.addView(saveIc, sicLp);
            saveCircle.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (savedPlaylistId[0] > 0) {
                        KaiTubeDb.get(act).deletePlaylist(savedPlaylistId[0]);
                        savedPlaylistId[0] = -1L;
                        saveIc.setImageResource(R.drawable.ic_bookmark);
                        saveIc.setColorFilter(ThemeManager.textPrimary(act), PorterDuff.Mode.SRC_IN);
                        Toast.makeText(act, "Removed from Library", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (items.isEmpty()) {
                        Toast.makeText(act, "Wait for playlist to load...", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    long plId = KaiTubeDb.get(act).createPlaylist(playlistName);
                    if (plId > 0) {
                        for (int i = 0; i < items.size(); i++) {
                            KaiTubeDb.get(act).addToPlaylist(plId, items.get(i));
                        }
                        savedPlaylistId[0] = plId;
                        saveIc.setImageResource(R.drawable.ic_bookmark_filled);
                        saveIc.setColorFilter(ThemeManager.accent(act), PorterDuff.Mode.SRC_IN);
                        Toast.makeText(act, "Saved " + items.size() + " videos to Library", Toast.LENGTH_SHORT).show();
                    }
                }
            });
            AnimKit.applyPressScale(saveCircle);
            actionRow.addView(saveCircle);
        }

        actionRow.addView(buildCircleActionBtn(R.drawable.ic_share, new Runnable() {
            @Override
            public void run() {
                sharePlaylist(playlistName, remoteUrl);
            }
        }));

        headerWrap.addView(actionRow);
        page.addView(headerWrap);

        HorizontalScrollView chipScroll = new HorizontalScrollView(act);
        chipScroll.setHorizontalScrollBarEnabled(false);
        chipRow = new LinearLayout(act);
        chipRow.setOrientation(LinearLayout.HORIZONTAL);
        chipRow.setPadding(UiKit.dp(act, 14), UiKit.dp(act, 4), UiKit.dp(act, 14), UiKit.dp(act, 10));
        chipScroll.addView(chipRow);
        page.addView(chipScroll);
        rebuildFilterChips();

        listWrap = new LinearLayout(act);
        listWrap.setOrientation(LinearLayout.VERTICAL);
        listWrap.setPadding(0, 0, 0, UiKit.dp(act, 96));
        page.addView(listWrap);

        if (remoteUrl != null && !remoteUrl.isEmpty()) {
            ProgressBar pb = new ProgressBar(act);
            pb.getIndeterminateDrawable().setColorFilter(ThemeManager.accent(act), PorterDuff.Mode.SRC_IN);
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(UiKit.dp(act, 28), UiKit.dp(act, 28));
            plp.gravity = Gravity.CENTER_HORIZONTAL;
            plp.topMargin = UiKit.dp(act, 36);
            listWrap.addView(pb, plp);

            YouTubeRepository.fetchRemotePlaylist(remoteUrl, new YouTubeRepository.Callback<List<KaiTubeModels.VideoItem>>() {
                @Override
                public void onSuccess(List<KaiTubeModels.VideoItem> result) {
                    if (isPaneDead()) return;
                    items.clear();
                    items.addAll(result);
                    updateHeaderMetadata();
                    renderItems();
                }

                @Override
                public void onError(String message) {
                    if (isPaneDead()) return;
                    metaTv.setText("Could not load playlist");
                    listWrap.removeAllViews();
                    TextView err = UiKit.label(act, message, 13.5f,
                            ThemeManager.textMuted(act), UiKit.fontRegular(act));
                    err.setPadding(UiKit.dp(act, 16), UiKit.dp(act, 24),
                            UiKit.dp(act, 16), 0);
                    listWrap.addView(err);
                }
            });
        } else {
            items.addAll(KaiTubeDb.get(act).getPlaylistItems(id));
            updateHeaderMetadata();
            renderItems();
        }

        return mainScroll;
    }

    private FrameLayout buildCircleActionBtn(int iconRes, final Runnable onClick) {
        boolean isLight = ThemeManager.isLight(act);
        FrameLayout circle = new FrameLayout(act);
        circle.setBackground(UiKit.roundedRect(isLight ? 0x1A000000 : 0x26FFFFFF, UiKit.dp(act, 22), 0, 0));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(UiKit.dp(act, 44), UiKit.dp(act, 44));
        lp.setMarginStart(UiKit.dp(act, 10));
        circle.setLayoutParams(lp);

        ImageView ic = UiKit.iconView(act, iconRes, 20, ThemeManager.textPrimary(act));
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(UiKit.dp(act, 20), UiKit.dp(act, 20));
        ilp.gravity = Gravity.CENTER;
        circle.addView(ic, ilp);
        circle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (onClick != null) onClick.run();
            }
        });
        AnimKit.applyPressScale(circle);
        return circle;
    }

    private void applyHeaderGradient(int topColor) {
        int bgCol = ThemeManager.bgColor(act);
        int midColor = blendColor(topColor, bgCol, 0.55f);
        GradientDrawable gd = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{topColor, midColor, bgCol});
        headerWrap.setBackground(gd);
    }

    private static int blendColor(int c1, int c2, float ratio) {
        float inv = 1f - ratio;
        int r = (int) (Color.red(c1) * inv + Color.red(c2) * ratio);
        int g = (int) (Color.green(c1) * inv + Color.green(c2) * ratio);
        int b = (int) (Color.blue(c1) * inv + Color.blue(c2) * ratio);
        return Color.rgb(r, g, b);
    }

    private void extractAmbientColorAsync(final String url) {
        if (ambientApplied || url == null || url.isEmpty()) return;
        ambientApplied = true;
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    Bitmap bmp = ImageLoader.loadBitmapSync(url);
                    if (bmp == null) return;
                    int w = bmp.getWidth();
                    int h = bmp.getHeight();
                    if (w <= 0 || h <= 0) return;
                    long rSum = 0, gSum = 0, bSum = 0, cnt = 0;
                    int stepX = Math.max(1, w / 16);
                    int stepY = Math.max(1, h / 12);
                    for (int y = 0; y < h; y += stepY) {
                        for (int x = 0; x < w; x += stepX) {
                            int px = bmp.getPixel(x, y);
                            rSum += Color.red(px);
                            gSum += Color.green(px);
                            bSum += Color.blue(px);
                            cnt++;
                        }
                    }
                    if (cnt == 0) return;
                    float[] hsv = new float[3];
                    Color.RGBToHSV((int) (rSum / cnt), (int) (gSum / cnt), (int) (bSum / cnt), hsv);
                    boolean isLight = ThemeManager.isLight(act);
                    hsv[1] = Math.min(0.55f, Math.max(0.22f, hsv[1]));
                    hsv[2] = isLight ? 0.90f : 0.34f;
                    final int tinted = Color.HSVToColor(hsv);
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (!isPaneDead()) applyHeaderGradient(tinted);
                        }
                    });
                } catch (Throwable ignored) {
                }
            }
        }).start();
    }

    private void updateHeaderMetadata() {
        if (isPaneDead()) return;
        if (items.isEmpty()) {
            metaTv.setText("0 videos");
            progressLabelTv.setVisibility(View.GONE);
            progressTrackWrap.setVisibility(View.GONE);
            return;
        }
        KaiTubeModels.VideoItem first = items.get(0);
        if (first.thumbnailUrl != null && !first.thumbnailUrl.isEmpty()) {
            ImageLoader.loadHero(heroThumbView, first.thumbnailUrl);
            extractAmbientColorAsync(first.thumbnailUrl);
        }
        if (first.channelName != null && !first.channelName.isEmpty()) {
            creatorTv.setText("by " + first.channelName);
        }
        if ((currentCreatorAvatar == null || currentCreatorAvatar.isEmpty()) && creatorAvatarWrap != null) {
            if (first.channelAvatarUrl != null && !first.channelAvatarUrl.isEmpty()) {
                applyCreatorAvatar(first.channelAvatarUrl);
            } else if (first.channelUrl != null && !first.channelUrl.isEmpty()) {
                YouTubeRepository.fetchChannelAvatarAsync(first.channelUrl, new YouTubeRepository.Callback<String>() {
                    @Override
                    public void onSuccess(String avatarUrl) {
                        if (!isPaneDead()) applyCreatorAvatar(avatarUrl);
                    }

                    @Override
                    public void onError(String message) {}
                });
            }
        }

        long totalSec = 0L;
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).durationSec > 0) totalSec += items.get(i).durationSec;
        }
        String durLabel = formatTotalDuration(totalSec);
        String meta = "Playlist  ·  " + items.size() + (items.size() == 1 ? " video" : " videos");
        if (!durLabel.isEmpty()) meta += "  ·  " + durLabel;
        metaTv.setText(meta);

        Set<String> watched = loadWatchedIds();
        int watchedCount = 0;
        for (int i = 0; i < items.size(); i++) {
            String vid = items.get(i).id;
            if (vid != null && watched.contains(vid)) watchedCount++;
        }
        final int totalCount = items.size();
        final int finalWatched = watchedCount;
        progressLabelTv.setText(finalWatched + " of " + totalCount + " videos watched");
        progressLabelTv.setVisibility(View.VISIBLE);
        progressTrackWrap.setVisibility(View.VISIBLE);
        progressTrackWrap.post(new Runnable() {
            @Override
            public void run() {
                if (isPaneDead()) return;
                int w = progressTrackWrap.getWidth();
                if (w > 0 && totalCount > 0) {
                    int fillW = (finalWatched == 0) ? 0 : Math.max(UiKit.dp(act, 8),
                            (int) ((float) w * ((float) finalWatched / (float) totalCount)));
                    progressFillView.setLayoutParams(new FrameLayout.LayoutParams(
                            fillW, FrameLayout.LayoutParams.MATCH_PARENT));
                }
            }
        });
    }

    private void applyCreatorAvatar(String avatarUrl) {
        if (isPaneDead() || avatarUrl == null || avatarUrl.isEmpty() || creatorAvatarWrap == null) return;
        currentCreatorAvatar = avatarUrl;
        ImageView iv = new ImageView(act);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        creatorAvatarWrap.addView(iv, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        ImageLoader.loadAvatar(iv, avatarUrl, 24);
    }

    private static String formatTotalDuration(long totalSec) {
        if (totalSec <= 0L) return "";
        long hrs = totalSec / 3600L;
        long mins = (totalSec % 3600L) / 60L;
        if (hrs > 0) {
            return mins > 0 ? (hrs + "h " + mins + "m") : (hrs + " hours");
        }
        return Math.max(1L, mins) + " min";
    }

    private Set<String> loadWatchedIds() {
        Set<String> set = new HashSet<>();
        for (KaiTubeModels.VideoItem h : KaiTubeDb.get(act).getHistory(500)) {
            if (h.id != null && !h.id.isEmpty()) set.add(h.id);
        }
        return set;
    }

    private void rebuildFilterChips() {
        chipRow.removeAllViews();
        String[] filters = {"All", "Videos", "Unwatched", "Watched"};
        for (final String f : filters) {
            chipRow.addView(UiKit.chip(act, f, f.equals(selectedFilter), new Runnable() {
                @Override
                public void run() {
                    selectedFilter = f;
                    rebuildFilterChips();
                    renderItems();
                }
            }));
        }
    }

    private void playFromList(boolean shuffle) {
        if (items.isEmpty()) {
            Toast.makeText(act, "Playlist is empty", Toast.LENGTH_SHORT).show();
            return;
        }
        List<KaiTubeModels.VideoItem> playList = new ArrayList<>(items);
        if (shuffle) Collections.shuffle(playList);
        PlayerEngine engine = PlayerEngine.get(act);
        engine.clearQueue();
        for (int i = 1; i < playList.size(); i++) {
            engine.enqueue(playList.get(i));
        }
        VideoCardBuilder.openPlayer(act, playList.get(0));
    }

    private void sharePlaylist(String playlistName, String remoteUrl) {
        String shareBody;
        if (remoteUrl != null && !remoteUrl.isEmpty()) {
            shareBody = playlistName + "\n" + remoteUrl;
        } else if (!items.isEmpty() && items.get(0).url != null && !items.get(0).url.isEmpty()) {
            shareBody = playlistName + " (" + items.size() + " videos)\n" + items.get(0).url;
        } else {
            shareBody = playlistName;
        }
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_SUBJECT, playlistName);
        send.putExtra(Intent.EXTRA_TEXT, shareBody);
        act.startActivity(Intent.createChooser(send, "Share playlist"));
    }

    private void renderItems() {
        if (isPaneDead() || listWrap == null) return;
        listWrap.removeAllViews();
        if (items.isEmpty()) {
            TextView empty = UiKit.label(act, "No videos saved in this playlist yet.",
                    13.5f, ThemeManager.textMuted(act), UiKit.fontRegular(act));
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(UiKit.dp(act, 24), UiKit.dp(act, 48), UiKit.dp(act, 24), 0);
            listWrap.addView(empty);
            return;
        }

        Set<String> watchedIds = ("Unwatched".equals(selectedFilter) || "Watched".equals(selectedFilter))
                ? loadWatchedIds() : null;
        List<KaiTubeModels.VideoItem> filtered = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            KaiTubeModels.VideoItem v = items.get(i);
            if (!searchQuery.isEmpty()) {
                String t = v.title != null ? v.title.toLowerCase() : "";
                String ch = v.channelName != null ? v.channelName.toLowerCase() : "";
                if (!t.contains(searchQuery) && !ch.contains(searchQuery)) continue;
            }
            if ("Videos".equals(selectedFilter) && v.durationSec > 0 && v.durationSec <= 60) continue;
            if ("Unwatched".equals(selectedFilter) && v.id != null && watchedIds.contains(v.id)) continue;
            if ("Watched".equals(selectedFilter) && (v.id == null || !watchedIds.contains(v.id))) continue;
            filtered.add(v);
        }

        if (filtered.isEmpty()) {
            TextView empty = UiKit.label(act, "No matching videos for this filter.",
                    13.5f, ThemeManager.textMuted(act), UiKit.fontRegular(act));
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(UiKit.dp(act, 24), UiKit.dp(act, 36), UiKit.dp(act, 24), 0);
            listWrap.addView(empty);
            return;
        }

        VideoCardBuilder.VideoActions actions = new VideoCardBuilder.VideoActions() {
            @Override
            public void onPlay(KaiTubeModels.VideoItem v) {
                VideoCardBuilder.openPlayer(act, v);
            }

            @Override
            public void onMore(KaiTubeModels.VideoItem v) {
                DownloadPickerHelper.showVideoActionMenu(act, v);
            }

            @Override
            public void onChannel(KaiTubeModels.VideoItem v) {
                VideoCardBuilder.openChannel(act, v.channelUrl, v.channelName);
            }
        };
        for (int i = 0; i < filtered.size(); i++) {
            listWrap.addView(VideoCardBuilder.compactRow(act, filtered.get(i), 0, actions));
        }
    }

    private void showKeyboard(final View v) {
        v.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (isPaneDead()) return;
                try {
                    InputMethodManager imm = (InputMethodManager) act.getSystemService(Context.INPUT_METHOD_SERVICE);
                    if (imm != null) imm.showSoftInput(v, InputMethodManager.SHOW_IMPLICIT);
                } catch (Throwable ignored) {}
            }
        }, 80L);
    }

    private void hideKeyboard(View v) {
        try {
            InputMethodManager imm = (InputMethodManager) act.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null && v != null) imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
        } catch (Throwable ignored) {}
    }

    @Override
    public void onDestroy() {
        mainHandler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
