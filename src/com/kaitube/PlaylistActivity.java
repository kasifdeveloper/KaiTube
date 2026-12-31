package com.kaitube;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.PorterDuff;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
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
 * Screen 21: Modern Playlist View (Ambient gradient hero, 16:9 cover, watched progress bar,
 * primary Play all pill + circular Shuffle/Save/Share actions, inline search, and filter chips).
 */
public class PlaylistActivity extends Activity {
    private MiniPlayerHost miniPlayerHost;

    public static final String EXTRA_ID = "pl_id";
    public static final String EXTRA_PLAYLIST_ID = "pl_id";
    public static final String EXTRA_NAME = "pl_name";
    public static final String EXTRA_PLAYLIST_NAME = "pl_name";
    public static final String EXTRA_REMOTE_URL = "pl_remote_url";
    public static final String EXTRA_THUMB = "pl_thumb";
    public static final String EXTRA_CREATOR = "pl_creator";
    public static final String EXTRA_CREATOR_AVATAR = "pl_creator_avatar";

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

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ThemeManager.styleWindow(this);

        long id = getIntent().getLongExtra(EXTRA_ID, 1L);
        String rawName = getIntent().getStringExtra(EXTRA_NAME);
        final String playlistName = (rawName != null && !rawName.trim().isEmpty()) ? rawName.trim() : "Playlist";
        final String remoteUrl = getIntent().getStringExtra(EXTRA_REMOTE_URL);
        final String initThumb = getIntent().getStringExtra(EXTRA_THUMB);
        final String initCreator = getIntent().getStringExtra(EXTRA_CREATOR);
        final String initCreatorAvatar = getIntent().getStringExtra(EXTRA_CREATOR_AVATAR);
        if (initCreatorAvatar != null) currentCreatorAvatar = initCreatorAvatar;

        final int bgCol = ThemeManager.bgColor(this);
        final boolean isLight = ThemeManager.isLight(this);

        ScrollView mainScroll = new ScrollView(this);
        mainScroll.setBackgroundColor(bgCol);
        mainScroll.setVerticalScrollBarEnabled(false);

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setFocusable(true);
        page.setFocusableInTouchMode(true);
        page.setPadding(0, 0, 0, UiKit.statusBarHeight(this) + UiKit.dp(this, 24));
        mainScroll.addView(page);

        // ==================== AMBIENT GRADIENT HERO HEADER ====================
        headerWrap = new LinearLayout(this);
        headerWrap.setOrientation(LinearLayout.VERTICAL);
        headerWrap.setPadding(0, UiKit.statusBarHeight(this) + UiKit.dp(this, 6), 0, UiKit.dp(this, 16));
        applyHeaderGradient(isLight ? 0xFFDDE7EE : 0xFF143844);

        // Top action bar: Back | Spacer | In-playlist Search | Share
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 4), UiKit.dp(this, 10), UiKit.dp(this, 8));

        ImageView backBtn = UiKit.iconButton(this, R.drawable.ic_back, 21, 40,
                ThemeManager.textPrimary(this), new Runnable() {
                    @Override
                    public void run() {
                        finish();
                    }
                });
        topBar.addView(backBtn);

        View topSpacer = new View(this);
        topBar.addView(topSpacer, new LinearLayout.LayoutParams(0, 1, 1f));

        // Inline search bar (hidden until search icon tapped)
        final LinearLayout inlineSearchBar = new LinearLayout(this);
        inlineSearchBar.setOrientation(LinearLayout.HORIZONTAL);
        inlineSearchBar.setGravity(Gravity.CENTER_VERTICAL);
        inlineSearchBar.setVisibility(View.GONE);
        inlineSearchBar.setBackground(UiKit.roundedRect(
                isLight ? 0xE6FFFFFF : 0x55000000, UiKit.dp(this, 12), 1,
                isLight ? 0x22000000 : 0x28FFFFFF));
        inlineSearchBar.setPadding(UiKit.dp(this, 12), 0, UiKit.dp(this, 6), 0);
        LinearLayout.LayoutParams isbLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, UiKit.dp(this, 40));
        isbLp.setMargins(UiKit.dp(this, 14), 0, UiKit.dp(this, 14), UiKit.dp(this, 12));
        inlineSearchBar.setLayoutParams(isbLp);

        final EditText searchInput = new EditText(this);
        searchInput.setHint("Filter videos in playlist...");
        searchInput.setHintTextColor(ThemeManager.textMuted(this));
        searchInput.setTextColor(ThemeManager.textPrimary(this));
        searchInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        searchInput.setTypeface(UiKit.fontRegular(this));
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

        ImageView clearSearchBtn = UiKit.iconButton(this, R.drawable.ic_close, 16, 34,
                ThemeManager.textMuted(this), new Runnable() {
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

        ImageView searchToggleBtn = UiKit.iconButton(this, R.drawable.ic_search, 20, 40,
                ThemeManager.textPrimary(this), new Runnable() {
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

        ImageView topShareBtn = UiKit.iconButton(this, R.drawable.ic_share, 19, 40,
                ThemeManager.textPrimary(this), new Runnable() {
                    @Override
                    public void run() {
                        sharePlaylist(playlistName, remoteUrl);
                    }
                });
        topBar.addView(topShareBtn);
        headerWrap.addView(topBar);
        headerWrap.addView(inlineSearchBar);

        // 16:9 Rounded Hero Cover Thumbnail
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int coverW = screenW - UiKit.dp(this, 28);
        int coverH = (int) (coverW * 9f / 16f);
        final int coverRad = UiKit.dp(this, 14);

        FrameLayout coverWrap = new FrameLayout(this);
        coverWrap.setBackgroundColor(ThemeManager.surface2Color(this));
        coverWrap.setClipToOutline(true);
        coverWrap.setElevation(UiKit.dp(this, 6));
        coverWrap.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), coverRad);
            }
        });
        LinearLayout.LayoutParams cvLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, coverH);
        cvLp.setMargins(UiKit.dp(this, 14), UiKit.dp(this, 2), UiKit.dp(this, 14), UiKit.dp(this, 14));
        coverWrap.setLayoutParams(cvLp);

        heroThumbView = new ImageView(this);
        heroThumbView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        heroThumbView.setLayoutParams(new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        coverWrap.addView(heroThumbView);
        headerWrap.addView(coverWrap);

        if (initThumb != null && !initThumb.isEmpty()) {
            ImageLoader.loadHero(heroThumbView, initThumb);
            extractAmbientColorAsync(initThumb);
        }

        // Bold Title
        TextView titleTv = UiKit.label(this, playlistName, 21f,
                ThemeManager.textPrimary(this), UiKit.fontBold(this));
        titleTv.setMaxLines(2);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        titleTv.setLineSpacing(UiKit.dp(this, 2), 1.0f);
        titleTv.setPadding(UiKit.dp(this, 14), 0, UiKit.dp(this, 14), UiKit.dp(this, 6));
        headerWrap.addView(titleTv);

        // Creator row (Circular DP + "by Channel")
        String initCreatorLabel = (initCreator != null && !initCreator.trim().isEmpty())
                ? initCreator.trim()
                : (remoteUrl != null ? "YouTube" : playlistName);
        String initCreatorText = (initCreator != null && !initCreator.trim().isEmpty())
                ? ("by " + initCreator.trim())
                : (remoteUrl != null ? "YouTube Playlist" : "Saved Playlist");
        LinearLayout creatorRow = new LinearLayout(this);
        creatorRow.setOrientation(LinearLayout.HORIZONTAL);
        creatorRow.setGravity(Gravity.CENTER_VERTICAL);
        creatorRow.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 2), UiKit.dp(this, 14), UiKit.dp(this, 6));

        creatorAvatarWrap = UiKit.channelAvatarView(this, initCreatorLabel, currentCreatorAvatar, 24);
        LinearLayout.LayoutParams cavLp = new LinearLayout.LayoutParams(UiKit.dp(this, 24), UiKit.dp(this, 24));
        cavLp.setMarginEnd(UiKit.dp(this, 8));
        creatorRow.addView(creatorAvatarWrap, cavLp);

        creatorTv = UiKit.label(this, initCreatorText, 13.5f,
                ThemeManager.textPrimary(this), UiKit.fontMedium(this));
        creatorTv.setSingleLine(true);
        creatorTv.setEllipsize(TextUtils.TruncateAt.END);
        creatorRow.addView(creatorTv);
        headerWrap.addView(creatorRow);

        // Meta line (count + total duration)
        metaTv = UiKit.label(this, "Loading playlist...", 12.5f,
                ThemeManager.textMuted(this), UiKit.fontRegular(this));
        metaTv.setPadding(UiKit.dp(this, 14), 0, UiKit.dp(this, 14), UiKit.dp(this, 10));
        headerWrap.addView(metaTv);

        // Watched progress indicator (Screenshot 4 style)
        progressLabelTv = UiKit.label(this, "", 12f,
                ThemeManager.textPrimary(this), UiKit.fontRegular(this));
        progressLabelTv.setPadding(UiKit.dp(this, 14), 0, UiKit.dp(this, 14), UiKit.dp(this, 6));
        progressLabelTv.setVisibility(View.GONE);
        headerWrap.addView(progressLabelTv);

        progressTrackWrap = new FrameLayout(this);
        progressTrackWrap.setBackground(UiKit.roundedRect(
                isLight ? 0x22000000 : 0x2EFFFFFF, UiKit.dp(this, 3), 0, 0));
        LinearLayout.LayoutParams ptLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, UiKit.dp(this, 4));
        ptLp.setMargins(UiKit.dp(this, 14), 0, UiKit.dp(this, 14), UiKit.dp(this, 14));
        progressTrackWrap.setLayoutParams(ptLp);
        progressTrackWrap.setVisibility(View.GONE);

        progressFillView = new View(this);
        progressFillView.setBackground(UiKit.roundedRect(ThemeManager.accent(this), UiKit.dp(this, 3), 0, 0));
        progressTrackWrap.addView(progressFillView, new FrameLayout.LayoutParams(0, FrameLayout.LayoutParams.MATCH_PARENT));
        headerWrap.addView(progressTrackWrap);

        // Primary Action Row: Big Play Pill + Circular Icon Buttons (Shuffle, Save, Share)
        LinearLayout actionRow = new LinearLayout(this);
        actionRow.setOrientation(LinearLayout.HORIZONTAL);
        actionRow.setGravity(Gravity.CENTER_VERTICAL);
        actionRow.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 2), UiKit.dp(this, 14), UiKit.dp(this, 4));

        // Big Play pill button (white in dark theme, accent in light theme)
        LinearLayout playPill = new LinearLayout(this);
        playPill.setOrientation(LinearLayout.HORIZONTAL);
        playPill.setGravity(Gravity.CENTER);
        int playBg = isLight ? ThemeManager.accent(this) : 0xFFFFFFFF;
        int playFg = isLight ? ThemeManager.onAccentColor(this) : 0xFF0E0E12;
        playPill.setBackground(UiKit.roundedRect(playBg, UiKit.dp(this, 22), 0, 0));
        LinearLayout.LayoutParams ppLp = new LinearLayout.LayoutParams(0, UiKit.dp(this, 44), 1f);
        playPill.setLayoutParams(ppLp);

        ImageView playIc = UiKit.iconView(this, R.drawable.ic_play, 18, playFg);
        LinearLayout.LayoutParams piLp = new LinearLayout.LayoutParams(UiKit.dp(this, 18), UiKit.dp(this, 18));
        piLp.setMarginEnd(UiKit.dp(this, 8));
        playPill.addView(playIc, piLp);
        playPill.addView(UiKit.label(this, "Play all", 14.5f, playFg, UiKit.fontSemiBold(this)));
        playPill.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                playFromList(false);
            }
        });
        AnimKit.applyPressScale(playPill);
        actionRow.addView(playPill);

        // Circular Shuffle button
        actionRow.addView(buildCircleActionBtn(R.drawable.ic_shuffle, new Runnable() {
            @Override
            public void run() {
                playFromList(true);
            }
        }));

        // Circular Save / Remove Toggle button (for remote playlists)
        if (remoteUrl != null && !remoteUrl.isEmpty()) {
            long existingPlId = -1L;
            for (KaiTubeModels.PlaylistData existing : KaiTubeDb.get(this).getPlaylists()) {
                if (existing.name != null && existing.name.equalsIgnoreCase(playlistName)) {
                    existingPlId = existing.id;
                    break;
                }
            }
            final long[] savedPlaylistId = {existingPlId};
            final FrameLayout saveCircle = new FrameLayout(this);
            int circleBg = isLight ? 0x1A000000 : 0x26FFFFFF;
            saveCircle.setBackground(UiKit.roundedRect(circleBg, UiKit.dp(this, 22), 0, 0));
            LinearLayout.LayoutParams scLp = new LinearLayout.LayoutParams(UiKit.dp(this, 44), UiKit.dp(this, 44));
            scLp.setMarginStart(UiKit.dp(this, 10));
            saveCircle.setLayoutParams(scLp);

            final ImageView saveIc = UiKit.iconView(this,
                    savedPlaylistId[0] > 0 ? R.drawable.ic_bookmark_filled : R.drawable.ic_bookmark,
                    20, savedPlaylistId[0] > 0 ? ThemeManager.accent(this) : ThemeManager.textPrimary(this));
            FrameLayout.LayoutParams sicLp = new FrameLayout.LayoutParams(UiKit.dp(this, 20), UiKit.dp(this, 20));
            sicLp.gravity = Gravity.CENTER;
            saveCircle.addView(saveIc, sicLp);
            saveCircle.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (savedPlaylistId[0] > 0) {
                        KaiTubeDb.get(PlaylistActivity.this).deletePlaylist(savedPlaylistId[0]);
                        savedPlaylistId[0] = -1L;
                        saveIc.setImageResource(R.drawable.ic_bookmark);
                        saveIc.setColorFilter(ThemeManager.textPrimary(PlaylistActivity.this), PorterDuff.Mode.SRC_IN);
                        Toast.makeText(PlaylistActivity.this, "Removed from Library", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (items.isEmpty()) {
                        Toast.makeText(PlaylistActivity.this, "Wait for playlist to load...", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    long plId = KaiTubeDb.get(PlaylistActivity.this).createPlaylist(playlistName);
                    if (plId > 0) {
                        for (int i = 0; i < items.size(); i++) {
                            KaiTubeDb.get(PlaylistActivity.this).addToPlaylist(plId, items.get(i));
                        }
                        savedPlaylistId[0] = plId;
                        saveIc.setImageResource(R.drawable.ic_bookmark_filled);
                        saveIc.setColorFilter(ThemeManager.accent(PlaylistActivity.this), PorterDuff.Mode.SRC_IN);
                        Toast.makeText(PlaylistActivity.this,
                                "Saved " + items.size() + " videos to Library", Toast.LENGTH_SHORT).show();
                    }
                }
            });
            AnimKit.applyPressScale(saveCircle);
            actionRow.addView(saveCircle);
        }

        // Circular Share button
        actionRow.addView(buildCircleActionBtn(R.drawable.ic_share, new Runnable() {
            @Override
            public void run() {
                sharePlaylist(playlistName, remoteUrl);
            }
        }));

        headerWrap.addView(actionRow);
        page.addView(headerWrap);

        // ==================== FILTER CHIPS ROW (All | Videos | Unwatched) ====================
        HorizontalScrollView chipScroll = new HorizontalScrollView(this);
        chipScroll.setHorizontalScrollBarEnabled(false);
        chipRow = new LinearLayout(this);
        chipRow.setOrientation(LinearLayout.HORIZONTAL);
        chipRow.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 4), UiKit.dp(this, 14), UiKit.dp(this, 10));
        chipScroll.addView(chipRow);
        page.addView(chipScroll);
        rebuildFilterChips();

        // ==================== VIDEO LIST ====================
        listWrap = new LinearLayout(this);
        listWrap.setOrientation(LinearLayout.VERTICAL);
        listWrap.setPadding(0, 0, 0, UiKit.dp(this, 96));
        page.addView(listWrap);

        setContentView(mainScroll);
        miniPlayerHost = MiniPlayerHost.attach(this);

        if (remoteUrl != null && !remoteUrl.isEmpty()) {
            ProgressBar pb = new ProgressBar(this);
            pb.getIndeterminateDrawable().setColorFilter(ThemeManager.accent(this), PorterDuff.Mode.SRC_IN);
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(UiKit.dp(this, 28), UiKit.dp(this, 28));
            plp.gravity = Gravity.CENTER_HORIZONTAL;
            plp.topMargin = UiKit.dp(this, 36);
            listWrap.addView(pb, plp);

            YouTubeRepository.fetchRemotePlaylist(remoteUrl, new YouTubeRepository.Callback<List<KaiTubeModels.VideoItem>>() {
                @Override
                public void onSuccess(List<KaiTubeModels.VideoItem> result) {
                    items.clear();
                    items.addAll(result);
                    updateHeaderMetadata();
                    renderItems();
                }

                @Override
                public void onError(String message) {
                    metaTv.setText("Could not load playlist");
                    listWrap.removeAllViews();
                    TextView err = UiKit.label(PlaylistActivity.this, message, 13.5f,
                            ThemeManager.textMuted(PlaylistActivity.this), UiKit.fontRegular(PlaylistActivity.this));
                    err.setPadding(UiKit.dp(PlaylistActivity.this, 16), UiKit.dp(PlaylistActivity.this, 24),
                            UiKit.dp(PlaylistActivity.this, 16), 0);
                    listWrap.addView(err);
                }
            });
        } else {
            items.addAll(KaiTubeDb.get(this).getPlaylistItems(id));
            updateHeaderMetadata();
            renderItems();
        }
    }

    private FrameLayout buildCircleActionBtn(int iconRes, final Runnable onClick) {
        boolean isLight = ThemeManager.isLight(this);
        FrameLayout circle = new FrameLayout(this);
        circle.setBackground(UiKit.roundedRect(isLight ? 0x1A000000 : 0x26FFFFFF, UiKit.dp(this, 22), 0, 0));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(UiKit.dp(this, 44), UiKit.dp(this, 44));
        lp.setMarginStart(UiKit.dp(this, 10));
        circle.setLayoutParams(lp);

        ImageView ic = UiKit.iconView(this, iconRes, 20, ThemeManager.textPrimary(this));
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(UiKit.dp(this, 20), UiKit.dp(this, 20));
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
        int bgCol = ThemeManager.bgColor(this);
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
                    boolean isLight = ThemeManager.isLight(PlaylistActivity.this);
                    hsv[1] = Math.min(0.55f, Math.max(0.22f, hsv[1]));
                    hsv[2] = isLight ? 0.90f : 0.34f;
                    final int tinted = Color.HSVToColor(hsv);
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (!isFinishing()) applyHeaderGradient(tinted);
                        }
                    });
                } catch (Throwable ignored) {
                }
            }
        }).start();
    }

    private void updateHeaderMetadata() {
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
                        if (!isFinishing()) applyCreatorAvatar(avatarUrl);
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

        // Compute watched progress against local watch history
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
                int w = progressTrackWrap.getWidth();
                if (w > 0 && totalCount > 0) {
                    int fillW = (finalWatched == 0) ? 0 : Math.max(UiKit.dp(PlaylistActivity.this, 8),
                            (int) ((float) w * ((float) finalWatched / (float) totalCount)));
                    progressFillView.setLayoutParams(new FrameLayout.LayoutParams(
                            fillW, FrameLayout.LayoutParams.MATCH_PARENT));
                }
            }
        });
    }

    private void applyCreatorAvatar(String avatarUrl) {
        if (avatarUrl == null || avatarUrl.isEmpty() || creatorAvatarWrap == null) return;
        currentCreatorAvatar = avatarUrl;
        ImageView iv = new ImageView(this);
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
        for (KaiTubeModels.VideoItem h : KaiTubeDb.get(this).getHistory(500)) {
            if (h.id != null && !h.id.isEmpty()) set.add(h.id);
        }
        return set;
    }

    private void rebuildFilterChips() {
        chipRow.removeAllViews();
        String[] filters = {"All", "Videos", "Unwatched", "Watched"};
        for (final String f : filters) {
            chipRow.addView(UiKit.chip(this, f, f.equals(selectedFilter), new Runnable() {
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
            Toast.makeText(this, "Playlist is empty", Toast.LENGTH_SHORT).show();
            return;
        }
        List<KaiTubeModels.VideoItem> playList = new ArrayList<>(items);
        if (shuffle) Collections.shuffle(playList);
        PlayerEngine engine = PlayerEngine.get(this);
        engine.clearQueue();
        for (int i = 1; i < playList.size(); i++) {
            engine.enqueue(playList.get(i));
        }
        VideoCardBuilder.openPlayer(this, playList.get(0));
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
        startActivity(Intent.createChooser(send, "Share playlist"));
    }

    private void renderItems() {
        listWrap.removeAllViews();
        if (items.isEmpty()) {
            TextView empty = UiKit.label(this, "No videos saved in this playlist yet.",
                    13.5f, ThemeManager.textMuted(this), UiKit.fontRegular(this));
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(UiKit.dp(this, 24), UiKit.dp(this, 48), UiKit.dp(this, 24), 0);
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
            TextView empty = UiKit.label(this, "No matching videos for this filter.",
                    13.5f, ThemeManager.textMuted(this), UiKit.fontRegular(this));
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(UiKit.dp(this, 24), UiKit.dp(this, 36), UiKit.dp(this, 24), 0);
            listWrap.addView(empty);
            return;
        }

        VideoCardBuilder.VideoActions actions = new VideoCardBuilder.VideoActions() {
            @Override
            public void onPlay(KaiTubeModels.VideoItem v) {
                VideoCardBuilder.openPlayer(PlaylistActivity.this, v);
            }

            @Override
            public void onMore(KaiTubeModels.VideoItem v) {
                DownloadPickerHelper.showVideoActionMenu(PlaylistActivity.this, v);
            }

            @Override
            public void onChannel(KaiTubeModels.VideoItem v) {
                VideoCardBuilder.openChannel(PlaylistActivity.this, v.channelUrl, v.channelName);
            }
        };
        for (int i = 0; i < filtered.size(); i++) {
            listWrap.addView(VideoCardBuilder.compactRow(this, filtered.get(i), 0, actions));
        }
    }

    private void showKeyboard(final View v) {
        v.postDelayed(new Runnable() {
            @Override
            public void run() {
                try {
                    InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                    if (imm != null) imm.showSoftInput(v, InputMethodManager.SHOW_IMPLICIT);
                } catch (Throwable ignored) {}
            }
        }, 80L);
    }

    private void hideKeyboard(View v) {
        try {
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null && v != null) imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
        } catch (Throwable ignored) {}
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
