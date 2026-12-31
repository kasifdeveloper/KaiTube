package com.kaitube;

import android.app.Activity;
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
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Self-contained controller for KaiTube Music Mode's 4 flagship tabs:
 *  0 = Music Home (Mood chips, 4-row Quick Picks, Carousels, Circular Artists)
 *  1 = Explore (Moods & Genres striped grid + Charts & New Releases)
 *  2 = Music Search (All / Songs / Videos / Albums / Artists / Playlists + Top Result)
 *  3 = Music Library (Liked Songs, Recently Played, Local Music Playlists, Offline Audio)
 */
public final class MusicHubController {

    public interface ModeSwitchHost {
        void onSwitchToVideoMode();
        int getTopInsetPx();
        void setCurrentHeaderView(View header);
    }

    private static final ExecutorService IO = Executors.newFixedThreadPool(6);
    private static final ExecutorService ARTIST_MIX_IO = Executors.newSingleThreadExecutor();
    private final Activity act;
    private final ModeSwitchHost host;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private String selectedChipTitle = "All";
    private String selectedChipBrowseId = "FEmusic_home";
    private String selectedChipParams = "";
    private final List<MusicModels.HomeChip> cachedHomeChips = new ArrayList<>();
    private int homeFeedReqSeq = 0;
    private int exploreFeedReqSeq = 0;

    private String lastSearchQuery = "";
    private Runnable pendingSuggestRunnable;
    private int suggestSeq = 0;
    private View cachedHomeView;
    private LinearLayout cachedHomeChipRow;
    private LinearLayout cachedHomeFeedBody;
    private View cachedExploreView;
    private LinearLayout cachedExploreBody;
    private static volatile boolean tasteDirtyFromSettings = false;
    private static volatile boolean exploreDirty = false;
    private String selectedArtistMood = "All";
    private int artistMoodReqSeq = 0;
    private static final String[] ARTIST_MIX_MOODS = {
            "All", "Romantic", "Chill", "Energetic", "Sad", "Party", "Workout"
    };

    public static void markTasteDirty() {
        tasteDirtyFromSettings = true;
    }

    public static void markExploreDirty() {
        exploreDirty = true;
    }

    public void refreshIfTasteDirty() {
        if (tasteDirtyFromSettings) {
            tasteDirtyFromSettings = false;
            exploreDirty = false;
            forceRefreshHomeAndExplore();
        } else if (exploreDirty && cachedExploreBody != null) {
            exploreDirty = false;
            loadExploreFeed(cachedExploreBody, true);
    }
    }
    private int selectedSearchFilterIdx = 0;
    private static final String[] SEARCH_FILTER_LABELS = {
            "All", "Songs", "Videos", "Albums", "Artists", "Playlists"
    };
    private static final String[] SEARCH_FILTER_PARAMS = {
            MusicInnerTubeClient.FILTER_ALL,
            MusicInnerTubeClient.FILTER_SONG,
            MusicInnerTubeClient.FILTER_VIDEO,
            MusicInnerTubeClient.FILTER_ALBUM,
            MusicInnerTubeClient.FILTER_ARTIST,
            MusicInnerTubeClient.FILTER_PLAYLIST
    };

    public MusicHubController(Activity act, ModeSwitchHost host) {
        this.act = act;
        this.host = host;
    }

    // ==================== SHARED TOP MODE PILL (Video | Music) ====================

    public static int contrastInkFor(int bgColor) {
        int r = Color.red(bgColor);
        int g = Color.green(bgColor);
        int b = Color.blue(bgColor);
        double lum = 0.299 * r + 0.587 * g + 0.114 * b;
        return lum > 152.0 ? 0xFF0E1015 : Color.WHITE;
    }

    public static LinearLayout buildModeSwitchPill(final Activity act, final boolean isMusicActive,
                                                   final Runnable onSwitch) {
        int accent = ThemeManager.accent(act);
        int border = Color.argb(72, Color.red(accent), Color.green(accent), Color.blue(accent));
        LinearLayout pill = new LinearLayout(act);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setBackground(UiKit.roundedRect(
                ThemeManager.surfaceColor(act), UiKit.dp(act, 20), 1, border));
        int p = UiKit.dp(act, 3);
        pill.setPadding(p, p, p, p);

        TextView vidTab = modeSegment(act, "Video", !isMusicActive);
        TextView musTab = modeSegment(act, "Music", isMusicActive);

        vidTab.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (isMusicActive && onSwitch != null) onSwitch.run();
    }
        });
        musTab.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!isMusicActive && onSwitch != null) onSwitch.run();
    }
        });

        pill.addView(vidTab);
        pill.addView(musTab);
        return pill;
    }

    private static TextView modeSegment(Activity act, String text, boolean active) {
        int accent = ThemeManager.accent(act);
        int activeInk = contrastInkFor(accent);
        TextView tv = UiKit.label(act, text, 11.5f,
                active ? activeInk : ThemeManager.textMuted(act),
                active ? UiKit.fontBold(act) : UiKit.fontMedium(act));
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(UiKit.dp(act, 12), UiKit.dp(act, 5), UiKit.dp(act, 12), UiKit.dp(act, 5));
        if (active) {
            tv.setBackground(UiKit.roundedRect(accent, UiKit.dp(act, 15), 0, 0));
    }
        return tv;
    }

    private LinearLayout buildMusicAppBar(String customTitle) {
        LinearLayout appBar = new LinearLayout(act);
        appBar.setOrientation(LinearLayout.HORIZONTAL);
        appBar.setGravity(Gravity.CENTER_VERTICAL);
        appBar.setPadding(UiKit.dp(act, 14), host.getTopInsetPx() + UiKit.dp(act, 8),
                UiKit.dp(act, 10), UiKit.dp(act, 8));
        host.setCurrentHeaderView(appBar);

        if (customTitle == null) {
            appBar.addView(UiKit.brandWordmark(act, "Music"));
        } else {
            TextView tv = UiKit.label(act, customTitle, 20f,
                    ThemeManager.textPrimary(act), UiKit.fontBold(act));
            appBar.addView(tv);
    }

        View spacer = new View(act);
        spacer.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
        appBar.addView(spacer);

        LinearLayout switcher = buildModeSwitchPill(act, true, new Runnable() {
            @Override
            public void run() {
                host.onSwitchToVideoMode();
    }
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        slp.setMarginEnd(UiKit.dp(act, 4));
        appBar.addView(switcher, slp);

        appBar.addView(UiKit.iconButton(act, R.drawable.ic_settings, 20, 38,
                ThemeManager.textPrimary(act), new Runnable() {
            @Override
            public void run() {
                        MainActivity.openMusicSettings(act);
    }
                }));

        return appBar;
    }

    // ==================== TAB 0: MUSIC HOME ====================

    public View buildHomeView() {
        if (cachedHomeView != null) {
            if (cachedHomeView.getParent() instanceof ViewGroup) {
                ((ViewGroup) cachedHomeView.getParent()).removeView(cachedHomeView);
    }
        if (tasteDirtyFromSettings) {
            tasteDirtyFromSettings = false;
            forceRefreshHomeAndExplore();
    }
            return cachedHomeView;
    }
        LinearLayout page = new LinearLayout(act);
        page.setOrientation(LinearLayout.VERTICAL);
        page.addView(buildMusicAppBar(null));

        final LinearLayout chipRow = new LinearLayout(act);
        chipRow.setOrientation(LinearLayout.HORIZONTAL);
        chipRow.setPadding(UiKit.dp(act, 14), UiKit.dp(act, 2), UiKit.dp(act, 14), UiKit.dp(act, 8));
        HorizontalScrollView chipScroll = new HorizontalScrollView(act);
        chipScroll.setHorizontalScrollBarEnabled(false);
        chipScroll.addView(chipRow);
        page.addView(chipScroll);

        final MusicRefreshView pullBanner = buildPullBanner();
        page.addView(pullBanner);

        ScrollView scroll = new ScrollView(act);
        scroll.setVerticalScrollBarEnabled(false);
        final LinearLayout feedBody = new LinearLayout(act);
        feedBody.setOrientation(LinearLayout.VERTICAL);
        feedBody.setPadding(0, 0, 0, UiKit.dp(act, 110));
        scroll.addView(feedBody);

        attachPullToRefresh(scroll, pullBanner, new Runnable() {
            @Override
            public void run() {
                MusicInnerTubeClient.get(act).resetRateLimitForManualRefresh();
                MusicInnerTubeClient.get(act).clearFeedCachesOnly();
                loadHomeFeed(chipRow, feedBody, true);
    }
        });

        page.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        cachedHomeView = page;
        cachedHomeChipRow = chipRow;
        cachedHomeFeedBody = feedBody;
            tasteDirtyFromSettings = false;
        loadHomeFeed(chipRow, feedBody, false);
        mainHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                MusicTasteOnboarding.maybeShowFirstTime(act, new Runnable() {
            @Override
            public void run() {
            forceRefreshHomeAndExplore();
    }
        });
    }
        }, 450);
        return page;
    }

    public void forceRefreshHomeAndExplore() {
                MusicInnerTubeClient.get(act).clearCache();
        if (cachedHomeView != null && cachedHomeView.isAttachedToWindow()
                && cachedHomeChipRow != null && cachedHomeFeedBody != null) {
            loadHomeFeed(cachedHomeChipRow, cachedHomeFeedBody, true);
        exploreDirty = true;
        } else if (cachedExploreView != null && cachedExploreView.isAttachedToWindow()
                && cachedExploreBody != null) {
            loadExploreFeed(cachedExploreBody, true);
        tasteDirtyFromSettings = true;
        } else {
        tasteDirtyFromSettings = true;
        exploreDirty = true;
    }
    }

/**
     * Sleek music-equalizer pull-to-refresh indicator: 5 smooth rounded bars in theme accent
     * color inside a subtle pill. No text, no generic spinner circle — expands proportionally
     * while pulling and dances smoothly at 60fps while refreshing.
 */
    private static final class MusicRefreshView extends View {
        private final android.graphics.Paint barPaint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint pillPaint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.RectF rect = new android.graphics.RectF();
        private float pullProgress = 0f; // 0..1
        private boolean refreshing = false;
        private float wavePhase = 0f;
        private android.animation.ValueAnimator waveAnim;

        MusicRefreshView(Activity act) {
            super(act);
        int accent = ThemeManager.accent(act);
            barPaint.setColor(accent);
            barPaint.setStyle(android.graphics.Paint.Style.FILL);
            pillPaint.setColor(ThemeManager.withAlpha(accent, 28));
            pillPaint.setStyle(android.graphics.Paint.Style.FILL);
            setVisibility(View.GONE);
    }

        void setPullProgress(float p) {
            pullProgress = Math.max(0f, Math.min(1f, p));
            if (getVisibility() != View.VISIBLE && pullProgress > 0.05f) {
                setVisibility(View.VISIBLE);
    }
            int targetH = (int) (UiKit.dp(getContext(), 44) * Math.max(0.35f, pullProgress));
            ViewGroup.LayoutParams lp = getLayoutParams();
            if (lp != null && lp.height != targetH) {
                lp.height = targetH;
                setLayoutParams(lp);
    }
            setAlpha(Math.min(1f, pullProgress * 1.25f));
            invalidate();
    }

        void startRefreshing() {
            refreshing = true;
            pullProgress = 1f;
            setVisibility(View.VISIBLE);
            setAlpha(1f);
            ViewGroup.LayoutParams lp = getLayoutParams();
            int fullH = UiKit.dp(getContext(), 46);
            if (lp != null && lp.height != fullH) {
                lp.height = fullH;
                setLayoutParams(lp);
    }
            if (waveAnim != null) waveAnim.cancel();
            waveAnim = android.animation.ValueAnimator.ofFloat(0f, (float) (Math.PI * 2.0));
            waveAnim.setDuration(720L);
            waveAnim.setRepeatCount(android.animation.ValueAnimator.INFINITE);
            waveAnim.setInterpolator(new android.view.animation.LinearInterpolator());
            waveAnim.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
            @Override
                public void onAnimationUpdate(android.animation.ValueAnimator a) {
                    wavePhase = (Float) a.getAnimatedValue();
                    invalidate();
    }
        });
            waveAnim.start();
    }

        void stopAndHide() {
            refreshing = false;
            if (waveAnim != null) {
                waveAnim.cancel();
                waveAnim = null;
    }
            animate().alpha(0f).setDuration(180L).withEndAction(new Runnable() {
            @Override
            public void run() {
                    setVisibility(View.GONE);
                    setAlpha(1f);
                    pullProgress = 0f;
    }
            }).start();
    }

            @Override
        protected void onDraw(android.graphics.Canvas canvas) {
            super.onDraw(canvas);
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            float cx = w * 0.5f;
            float cy = h * 0.5f;
            float pillW = UiKit.dp(getContext(), 54) * (0.75f + 0.25f * pullProgress);
            float pillH = UiKit.dp(getContext(), 28) * (0.75f + 0.25f * pullProgress);
            rect.set(cx - pillW * 0.5f, cy - pillH * 0.5f, cx + pillW * 0.5f, cy + pillH * 0.5f);
            canvas.drawRoundRect(rect, pillH * 0.5f, pillH * 0.5f, pillPaint);

            int bars = 5;
            float barW = UiKit.dp(getContext(), 3);
            float gap = UiKit.dp(getContext(), 4);
            float totalW = bars * barW + (bars - 1) * gap;
            float startX = cx - totalW * 0.5f;
            float maxBarH = UiKit.dp(getContext(), 16);
            float minBarH = UiKit.dp(getContext(), 4);
            float[] baseProfile = {0.48f, 0.85f, 1.0f, 0.72f, 0.45f};

            for (int i = 0; i < bars; i++) {
                float frac;
                if (refreshing) {
                    float wave = (float) (0.5 + 0.5 * Math.sin(wavePhase + i * 1.15f));
                    frac = 0.28f + 0.72f * wave;
        } else {
                    frac = baseProfile[i] * pullProgress;
    }
                float bh = Math.max(minBarH, maxBarH * frac);
                float left = startX + i * (barW + gap);
                rect.set(left, cy - bh * 0.5f, left + barW, cy + bh * 0.5f);
                canvas.drawRoundRect(rect, barW * 0.5f, barW * 0.5f, barPaint);
    }
    }
    }

    private MusicRefreshView buildPullBanner() {
        MusicRefreshView v = new MusicRefreshView(act);
        v.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, UiKit.dp(act, 44)));
        return v;
    }

    private void attachPullToRefresh(final ScrollView scroll, final MusicRefreshView banner, final Runnable onRefresh) {
        final float thresholdPx = UiKit.dp(act, 72);
        final float[] startY = {-1f};
        final boolean[] armed = {false};
        scroll.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent ev) {
                int action = ev.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    startY[0] = scroll.getScrollY() == 0 ? ev.getRawY() : -1f;
                    armed[0] = false;
                } else if (action == MotionEvent.ACTION_MOVE) {
                    if (scroll.getScrollY() == 0) {
                        if (startY[0] < 0f) startY[0] = ev.getRawY();
                        float dy = ev.getRawY() - startY[0];
                        if (dy > UiKit.dp(act, 14)) {
                            float prog = Math.min(1f, (dy - UiKit.dp(act, 14)) / (thresholdPx - UiKit.dp(act, 14)));
                            banner.setPullProgress(prog);
                            armed[0] = dy >= thresholdPx;
    }
        } else {
                        startY[0] = -1f;
                    armed[0] = false;
                        if (banner.getVisibility() == View.VISIBLE) banner.stopAndHide();
    }
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    if (armed[0]) {
                        banner.startRefreshing();
        mainHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                                banner.stopAndHide();
    }
                        }, 1300);
                        if (onRefresh != null) onRefresh.run();
                    } else if (banner.getVisibility() == View.VISIBLE) {
                        banner.stopAndHide();
    }
                        startY[0] = -1f;
                    armed[0] = false;
    }
                return false;
    }
        });
    }

    private LinearLayout makeProgressiveSlot(LinearLayout parent) {
        LinearLayout slot = new LinearLayout(act);
        slot.setOrientation(LinearLayout.VERTICAL);
        parent.addView(slot, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return slot;
    }

    private void revealSlot(View slot) {
        if (slot == null) return;
        slot.setAlpha(0f);
        slot.animate().alpha(1f).setDuration(140).start();
    }

    private void loadHomeFeed(final LinearLayout chipRow, final LinearLayout feedBody,
                              final boolean forceRefresh) {
        final int reqSeq = ++homeFeedReqSeq;
        final String reqChip = selectedChipTitle;
        final String reqBrowseId = selectedChipBrowseId;
        final String reqParams = selectedChipParams;
        final boolean isFreshMix = "Fresh Mix".equals(reqChip);
        final boolean effForce = forceRefresh || isFreshMix;
        final boolean showBrain = "All".equals(reqChip) || isFreshMix;

        feedBody.removeAllViews();

        // Fast path check on IO: restore 0ms disk snapshot if no song played since last refresh
        if (!effForce && "All".equals(reqChip) && !MusicFeedSnapshotStore.shouldRefreshHome(act)) {
            feedBody.addView(MusicUiBuilder.musicLoadingSkeleton(act));
            IO.execute(new Runnable() {
            @Override
            public void run() {
                    final MusicFeedSnapshotStore.HomeSnapshot snap = MusicFeedSnapshotStore.loadHomeSnapshot(act);
                    if (snap != null) {
                        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                                if (act.isFinishing() || reqSeq != homeFeedReqSeq) return;
                                if (!snap.feed.chips.isEmpty()) {
                                    cachedHomeChips.clear();
                                    cachedHomeChips.addAll(snap.feed.chips);
                                    MusicBrainEngine.get(act).personalizeHomeChips(cachedHomeChips);
    }
                                renderHomeChips(chipRow, feedBody, cachedHomeChips);
                                renderHomeShelves(feedBody, snap.feed, snap.smartPicks, snap.dailyMixes);
    }
        });
                        return;
    }
                        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                                if (act.isFinishing() || reqSeq != homeFeedReqSeq) return;
                            loadHomeFeedProgressive(chipRow, feedBody, reqSeq, reqChip, reqBrowseId, reqParams, true, showBrain);
    }
        });
    }
        });
                        return;
    }

        final boolean doNetRefresh = effForce || MusicFeedSnapshotStore.shouldRefreshHome(act);
        loadHomeFeedProgressive(chipRow, feedBody, reqSeq, reqChip, reqBrowseId, reqParams, doNetRefresh, showBrain);
    }

    private void loadHomeFeedProgressive(final LinearLayout chipRow, final LinearLayout feedBody,
                                         final int reqSeq, final String reqChip,
                                         final String reqBrowseId, final String reqParams,
                                         final boolean doNetRefresh, final boolean showBrain) {
        feedBody.removeAllViews();

        // Ordered progressive slots — ALL song grids up top, Made for you / Albums / Videos below!
        final LinearLayout listenSlot = makeProgressiveSlot(feedBody);
        final LinearLayout picksSlot = makeProgressiveSlot(feedBody);
        final LinearLayout songShelvesSlot = makeProgressiveSlot(feedBody);
        final LinearLayout mixesSlot = makeProgressiveSlot(feedBody);
        final LinearLayout shelvesSlot = makeProgressiveSlot(feedBody);
        final LinearLayout loaderSlot = makeProgressiveSlot(feedBody);
        loaderSlot.addView(MusicUiBuilder.musicLoadingSkeleton(act));

        final boolean[] laneDone = new boolean[]{!showBrain, !showBrain, false}; // 0=Picks, 1=Mixes, 2=Shelves
        final int[] nextToFlush = new int[]{0};
        final boolean[] loaderHidden = new boolean[]{false};
        final MusicModels.HomeFeed[] feedHolder = new MusicModels.HomeFeed[1];
        final List<MusicModels.Track>[] picksHolder = new List[]{java.util.Collections.<MusicModels.Track>emptyList()};
        final List<MusicModels.CollectionItem>[] mixesHolder = new List[]{java.util.Collections.<MusicModels.CollectionItem>emptyList()};
        final String[] lastErr = new String[1];

        final Runnable flushOrdered = new Runnable() {
            @Override
            public void run() {
                                if (act.isFinishing() || reqSeq != homeFeedReqSeq) return;
                while (nextToFlush[0] < 3 && laneDone[nextToFlush[0]]) {
                    int idx = nextToFlush[0]++;
                    if (idx == 0 && showBrain && !picksHolder[0].isEmpty()) {
                        if (!loaderHidden[0]) { loaderHidden[0] = true; loaderSlot.removeAllViews(); loaderSlot.setVisibility(View.GONE); }
                        picksSlot.removeAllViews();
                        picksSlot.addView(MusicUiBuilder.sectionHeader(act, "Picked for you", "FOR YOU"));
                        picksSlot.addView(MusicUiBuilder.quickPicksGrid(act, picksHolder[0],
                                new MusicUiBuilder.OnTrackClick() {
            @Override
                                    public void onClick(MusicModels.Track track) {
                                        MusicUiBuilder.showTrackMenu(act, track, null);
    }
                }));
                        revealSlot(picksSlot);
                    } else if (idx == 1 && showBrain && !mixesHolder[0].isEmpty()) {
                        if (!loaderHidden[0]) { loaderHidden[0] = true; loaderSlot.removeAllViews(); loaderSlot.setVisibility(View.GONE); }
                        mixesSlot.removeAllViews();
                        mixesSlot.addView(MusicUiBuilder.sectionHeader(act, "Made for you", "DAILY MIXES"));
                        mixesSlot.addView(MusicUiBuilder.collectionCarousel(act, mixesHolder[0],
                                new MusicUiBuilder.OnCollectionClick() {
            @Override
                                    public void onClick(MusicModels.CollectionItem item) {
                                        MusicUiBuilder.openCollection(act, item);
    }
                }));
                        revealSlot(mixesSlot);
                    } else if (idx == 2) {
                        if (!loaderHidden[0]) { loaderHidden[0] = true; loaderSlot.removeAllViews(); loaderSlot.setVisibility(View.GONE); }
                        if (feedHolder[0] != null && !feedHolder[0].shelves.isEmpty()) {
                            List<MusicModels.HomeShelf> songGridShelves = new ArrayList<>();
                            List<MusicModels.HomeShelf> cardShelves = new ArrayList<>();
                            for (MusicModels.HomeShelf sh : feedHolder[0].shelves) {
                                if (!sh.tracks.isEmpty()) songGridShelves.add(sh);
                                else cardShelves.add(sh);
    }
                            if (!songGridShelves.isEmpty()) {
                                appendShelvesIncrementally(songShelvesSlot, songGridShelves, 0, reqSeq, true);
    }
                            if (!cardShelves.isEmpty()) {
                                appendShelvesIncrementally(shelvesSlot, cardShelves, 0, reqSeq, true);
    }
    }
                        if ("All".equals(reqChip) && feedHolder[0] != null && !feedHolder[0].shelves.isEmpty()) {
                            final MusicModels.HomeFeed snapFeed = feedHolder[0];
                            final List<MusicModels.Track> snapPicks = picksHolder[0];
                            final List<MusicModels.CollectionItem> snapMixes = mixesHolder[0];
            IO.execute(new Runnable() {
            @Override
            public void run() {
                                    MusicFeedSnapshotStore.saveHomeSnapshot(act, snapFeed, snapPicks, snapMixes);
    }
        });
    }
                        if ("All".equals(reqChip)
                                && (feedHolder[0] == null || feedHolder[0].shelves.isEmpty())
                                && (shelvesSlot.getChildCount() == 0 && songShelvesSlot.getChildCount() == 0)) {
                            final boolean allEmpty = (picksSlot.getChildCount() == 0
                                    && mixesSlot.getChildCount() == 0 && listenSlot.getChildCount() == 0);
                            if (!allEmpty) {
                                IO.execute(new Runnable() {
                                    @Override
                                    public void run() {
                                        final MusicFeedSnapshotStore.HomeSnapshot snap = MusicFeedSnapshotStore.loadHomeSnapshot(act);
                                        if (snap != null && !snap.feed.shelves.isEmpty()) {
                                            mainHandler.post(new Runnable() {
                                                @Override
                                                public void run() {
                                                    if (act.isFinishing() || reqSeq != homeFeedReqSeq) return;
                                                    List<MusicModels.HomeShelf> sg = new ArrayList<>();
                                                    List<MusicModels.HomeShelf> cs = new ArrayList<>();
                                                    for (MusicModels.HomeShelf sh : snap.feed.shelves) {
                                                        if (!sh.tracks.isEmpty()) sg.add(sh);
                                                        else cs.add(sh);
                                                    }
                                                    if (!sg.isEmpty()) appendShelvesIncrementally(songShelvesSlot, sg, 0, reqSeq, true);
                                                    if (!cs.isEmpty()) appendShelvesIncrementally(shelvesSlot, cs, 0, reqSeq, true);
                                                }
                                            });
                                        }
                                    }
                                });
                            }
                        }
                        if (shelvesSlot.getChildCount() == 0 && picksSlot.getChildCount() == 0
                                && mixesSlot.getChildCount() == 0 && listenSlot.getChildCount() == 0
                                && (feedHolder[0] == null || feedHolder[0].shelves.isEmpty())) {
                            final boolean rateLimited = MusicInnerTubeClient.get(act).isRateLimited();
                            IO.execute(new Runnable() {
                                @Override
                                public void run() {
                                    final MusicFeedSnapshotStore.HomeSnapshot fallbackSnap =
                                            MusicFeedSnapshotStore.loadHomeSnapshot(act);
                                    mainHandler.post(new Runnable() {
                                        @Override
                                        public void run() {
                                            if (act.isFinishing() || reqSeq != homeFeedReqSeq) return;
                                            if (fallbackSnap != null) {
                                                renderHomeShelves(feedBody, fallbackSnap.feed,
                                                        fallbackSnap.smartPicks, fallbackSnap.dailyMixes);
                                                Toast.makeText(act,
                                                        rateLimited
                                                                ? "YouTube Music is busy — showing saved mix. Try again in a minute."
                                                                : "Offline — showing saved Music Home",
                                                        Toast.LENGTH_SHORT).show();
                                                return;
                                            }
                                            feedBody.removeAllViews();
                                            feedBody.addView(buildRetryCard(
                                                    rateLimited ? "YouTube Music is busy" : "Couldn't load Music Home",
                                                    rateLimited
                                                            ? "Too many refreshes — please wait a minute and tap retry"
                                                            : (lastErr[0] != null ? lastErr[0] : "Check your connection and try again"),
                                                    new Runnable() {
                                                        @Override
                                                        public void run() {
                                                            loadHomeFeed(chipRow, feedBody, true);
                                                        }
                                                    }));
                                        }
                                    });
                                }
                            });
                        }
    }
    }
    }
    };

        // 0. Instant local "Listen Again" strip (always anchored at top)
        if ("All".equals(reqChip)) {
            IO.execute(new Runnable() {
            @Override
            public void run() {
                    final List<MusicModels.Track> recent = KaiTubeDb.get(act).getMusicHistory(8);
                    if (recent.isEmpty()) return;
                        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                                if (act.isFinishing() || reqSeq != homeFeedReqSeq) return;
                            listenSlot.removeAllViews();
                            listenSlot.addView(MusicUiBuilder.sectionHeader(act, "Listen again", "RECENTLY PLAYED"));
                            List<MusicModels.CollectionItem> recentCards = new ArrayList<>();
                            for (MusicModels.Track t : recent) {
                                MusicModels.CollectionItem ci = new MusicModels.CollectionItem();
                                ci.id = t.videoId;
                                ci.title = t.title;
                                ci.subtitle = t.artist;
                                ci.thumb = t.thumb;
                                ci.type = MusicModels.TYPE_SONG;
                                ci.asTrack = t;
                                recentCards.add(ci);
    }
                            listenSlot.addView(MusicUiBuilder.collectionCarousel(act, recentCards,
                                new MusicUiBuilder.OnCollectionClick() {
            @Override
                                    public void onClick(MusicModels.CollectionItem item) {
                                        MusicUiBuilder.openCollection(act, item);
    }
                }));
                            revealSlot(listenSlot);
    }
        });
    }
        });
    }

        // Lane 2 (Parallel): Main YTM Home Shelves + Chips
            IO.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final MusicModels.HomeFeed feed = MusicInnerTubeClient.get(act)
                            .fetchHome(reqBrowseId, reqParams, doNetRefresh);
                    if (feed != null && showBrain) {
                        MusicBrainEngine brain = MusicBrainEngine.get(act);
                        MusicModels.HomeShelf albumsShelf = brain.buildPersonalizedAlbumsShelf(doNetRefresh);
                        MusicModels.HomeShelf videosShelf = brain.buildPersonalizedVideosShelf(doNetRefresh);
                        if (videosShelf != null && !videosShelf.items.isEmpty()) {
                            feed.shelves.add(0, videosShelf);
    }
                        if (albumsShelf != null && !albumsShelf.items.isEmpty()) {
                            feed.shelves.add(0, albumsShelf);
    }
                        brain.personalizeFeedShelves(feed, true);
    }
                    feedHolder[0] = feed;
                    if (feed != null && !feed.chips.isEmpty()) {
                        MusicBrainEngine.get(act).personalizeHomeChips(feed.chips);
                        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                                if (act.isFinishing() || reqSeq != homeFeedReqSeq) return;
                                    cachedHomeChips.clear();
                                cachedHomeChips.addAll(feed.chips);
                                renderHomeChips(chipRow, feedBody, cachedHomeChips);
    }
        });
    }
                } catch (Throwable t) {
                    lastErr[0] = t.getMessage();
                } finally {
                        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                            laneDone[2] = true;
                            flushOrdered.run();
    }
        });
    }
    }
        });

        if (showBrain) {
            // Lane 0 (Parallel): Personalized Quick Picks
            IO.execute(new Runnable() {
            @Override
            public void run() {
                try {
                        final List<MusicModels.Track> smartPicks = MusicBrainEngine.get(act)
                                .buildPersonalizedQuickPicks(doNetRefresh);
                        picksHolder[0] = smartPicks != null ? smartPicks : java.util.Collections.<MusicModels.Track>emptyList();
                    } catch (Throwable ignored) {
                } finally {
                        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                                laneDone[0] = true;
                            flushOrdered.run();
    }
        });
    }
    }
        });

            // Lane 1 (Parallel): Daily Mixes
            IO.execute(new Runnable() {
            @Override
            public void run() {
                try {
                        final List<MusicModels.CollectionItem> dailyMixes = MusicBrainEngine.get(act).buildDailyMixCards();
                        mixesHolder[0] = dailyMixes != null ? dailyMixes : java.util.Collections.<MusicModels.CollectionItem>emptyList();
                    } catch (Throwable ignored) {
                } finally {
                        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                                laneDone[1] = true;
                            flushOrdered.run();
    }
        });
    }
    }
        });
    }
    }

/**
     * Renders shelves 2 at a time across consecutive frames so the UI thread stays locked at 60/120fps.
 */
    private void appendShelvesIncrementally(final LinearLayout target, final List<MusicModels.HomeShelf> shelves,
                                            final int startIdx, final int reqSeq, final boolean isHome) {
        if (act.isFinishing() || target == null || shelves == null || startIdx >= shelves.size()) return;
        if (isHome && reqSeq != homeFeedReqSeq) return;
        if (!isHome && reqSeq != exploreFeedReqSeq) return;

        int end = Math.min(shelves.size(), startIdx + 2);
        for (int i = startIdx; i < end; i++) {
            final MusicModels.HomeShelf shelf = shelves.get(i);
            if (shelf.tracks.isEmpty() && shelf.items.isEmpty()) continue;
            if (!isHome) {
                String low = shelf.title != null ? shelf.title.toLowerCase(java.util.Locale.US) : "";
                if (low.contains("trending") || low.contains("chart")) continue;
    }
            target.addView(MusicUiBuilder.sectionHeader(act, shelf.title, shelf.strapline));
            if (!shelf.tracks.isEmpty()) {
                target.addView(MusicUiBuilder.quickPicksGrid(act, shelf.tracks,
                                new MusicUiBuilder.OnTrackClick() {
            @Override
                                    public void onClick(MusicModels.Track track) {
                                        MusicUiBuilder.showTrackMenu(act, track, null);
    }
                }));
    }
            if (!shelf.items.isEmpty()) {
                target.addView(MusicUiBuilder.collectionCarousel(act, shelf.items,
                                new MusicUiBuilder.OnCollectionClick() {
            @Override
                                    public void onClick(MusicModels.CollectionItem item) {
                                        MusicUiBuilder.openCollection(act, item);
    }
                }));
    }
    }
        if (end < shelves.size()) {
                        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                    appendShelvesIncrementally(target, shelves, end, reqSeq, isHome);
    }
        });
    }
    }

    private void renderHomeChips(final LinearLayout chipRow, final LinearLayout feedBody,
                                 final List<MusicModels.HomeChip> chips) {
        chipRow.removeAllViews();
        TextView allChip = UiKit.chip(act, "All", "All".equals(selectedChipTitle), new Runnable() {
            @Override
            public void run() {
                selectedChipTitle = "All";
                selectedChipBrowseId = "FEmusic_home";
                selectedChipParams = "";
                renderHomeChips(chipRow, feedBody, chips);
        loadHomeFeed(chipRow, feedBody, false);
    }
        });
        LinearLayout.LayoutParams lp0 = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp0.setMarginEnd(UiKit.dp(act, 8));
        chipRow.addView(allChip, lp0);

        TextView freshChip = UiKit.chip(act, "Fresh Mix", "Fresh Mix".equals(selectedChipTitle), new Runnable() {
            @Override
            public void run() {
                selectedChipTitle = "Fresh Mix";
                selectedChipBrowseId = "FEmusic_home";
                selectedChipParams = "";
                renderHomeChips(chipRow, feedBody, chips);
                loadHomeFeed(chipRow, feedBody, true);
    }
        });
        LinearLayout.LayoutParams lpFresh = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpFresh.setMarginEnd(UiKit.dp(act, 8));
        chipRow.addView(freshChip, lpFresh);

        for (final MusicModels.HomeChip c : chips) {
            boolean active = c.title.equalsIgnoreCase(selectedChipTitle);
            TextView tv = UiKit.chip(act, c.title, active, new Runnable() {
            @Override
            public void run() {
                    if (c.title.equalsIgnoreCase(selectedChipTitle)) {
                selectedChipTitle = "All";
                selectedChipBrowseId = "FEmusic_home";
                selectedChipParams = "";
        } else {
                        selectedChipTitle = c.title;
                        selectedChipBrowseId = c.browseId;
                        selectedChipParams = c.params;
                        MusicBrainEngine.get(act).recordMoodClick(c.title);
    }
                renderHomeChips(chipRow, feedBody, chips);
        loadHomeFeed(chipRow, feedBody, false);
    }
        });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(UiKit.dp(act, 8));
            chipRow.addView(tv, lp);
    }
    }

    private void renderHomeShelves(LinearLayout feedBody, MusicModels.HomeFeed feed,
                                   List<MusicModels.Track> smartPicks,
                                   List<MusicModels.CollectionItem> dailyMixes) {
        feedBody.removeAllViews();

        // Local "Listen Again" strip if user has played music before
        if ("All".equals(selectedChipTitle)) {
            List<MusicModels.Track> recent = KaiTubeDb.get(act).getMusicHistory(8);
            if (!recent.isEmpty()) {
                feedBody.addView(MusicUiBuilder.sectionHeader(act, "Listen again", "RECENTLY PLAYED"));
                            List<MusicModels.CollectionItem> recentCards = new ArrayList<>();
                            for (MusicModels.Track t : recent) {
                                MusicModels.CollectionItem ci = new MusicModels.CollectionItem();
                                ci.id = t.videoId;
                                ci.title = t.title;
                                ci.subtitle = t.artist;
                                ci.thumb = t.thumb;
                                ci.type = MusicModels.TYPE_SONG;
                                ci.asTrack = t;
                                recentCards.add(ci);
    }
                feedBody.addView(MusicUiBuilder.collectionCarousel(act, recentCards,
                                new MusicUiBuilder.OnCollectionClick() {
            @Override
                                    public void onClick(MusicModels.CollectionItem item) {
                                        MusicUiBuilder.openCollection(act, item);
    }
                }));
    }
    }

        // Personalized Multi-Lane Quick Picks (Flow MusicBrainEngine)
        if (smartPicks != null && !smartPicks.isEmpty()) {
            feedBody.addView(MusicUiBuilder.sectionHeader(act,
                    "Picked for you", "FOR YOU"));
            feedBody.addView(MusicUiBuilder.quickPicksGrid(act, smartPicks,
                                new MusicUiBuilder.OnTrackClick() {
            @Override
                                    public void onClick(MusicModels.Track track) {
                                        MusicUiBuilder.showTrackMenu(act, track, null);
    }
                }));
    }

        List<MusicModels.HomeShelf> songGridShelves = new ArrayList<>();
        List<MusicModels.HomeShelf> cardShelves = new ArrayList<>();
        if (feed != null) {
            for (MusicModels.HomeShelf sh : feed.shelves) {
                if (!sh.tracks.isEmpty()) songGridShelves.add(sh);
                else cardShelves.add(sh);
    }
    }

        // All 4-row song-grid shelves directly under Picked for you
        for (final MusicModels.HomeShelf shelf : songGridShelves) {
            feedBody.addView(MusicUiBuilder.sectionHeader(act, shelf.title, shelf.strapline));
                feedBody.addView(MusicUiBuilder.quickPicksGrid(act, shelf.tracks,
                                new MusicUiBuilder.OnTrackClick() {
            @Override
                                    public void onClick(MusicModels.Track track) {
                                        MusicUiBuilder.showTrackMenu(act, track, null);
    }
                }));
    }

        // Auto-Generated Daily Mixes (below song grids)
        if (dailyMixes != null && !dailyMixes.isEmpty()) {
            feedBody.addView(MusicUiBuilder.sectionHeader(act, "Made for you", "DAILY MIXES"));
            feedBody.addView(MusicUiBuilder.collectionCarousel(act, dailyMixes,
                                new MusicUiBuilder.OnCollectionClick() {
            @Override
                                    public void onClick(MusicModels.CollectionItem item) {
                                        MusicUiBuilder.openCollection(act, item);
    }
                }));
    }

        if (songGridShelves.isEmpty() && cardShelves.isEmpty()) {
            feedBody.addView(buildRetryCard("No music shelves returned",
                    "Check your connection and try again", null));
                        return;
    }

        // Albums, Music Videos & Playlist Carousels cleanly below
        for (final MusicModels.HomeShelf shelf : cardShelves) {
            feedBody.addView(MusicUiBuilder.sectionHeader(act, shelf.title, shelf.strapline));
            if (!shelf.items.isEmpty()) {
                feedBody.addView(MusicUiBuilder.collectionCarousel(act, shelf.items,
                                new MusicUiBuilder.OnCollectionClick() {
            @Override
                                    public void onClick(MusicModels.CollectionItem item) {
                                        MusicUiBuilder.openCollection(act, item);
    }
                }));
    }
    }
    }

    // ==================== TAB 1: EXPLORE (MOODS & GENRES + CHARTS) ====================

    public View buildExploreView() {
        if (cachedExploreView != null) {
            if (cachedExploreView.getParent() instanceof ViewGroup) {
                ((ViewGroup) cachedExploreView.getParent()).removeView(cachedExploreView);
    }
            if (exploreDirty && cachedExploreBody != null) {
            exploreDirty = false;
            loadExploreFeed(cachedExploreBody, true);
    }
            return cachedExploreView;
    }
        LinearLayout page = new LinearLayout(act);
        page.setOrientation(LinearLayout.VERTICAL);
        page.addView(buildMusicAppBar("Explore"));

        final MusicRefreshView pullBanner = buildPullBanner();
        page.addView(pullBanner);

        ScrollView scroll = new ScrollView(act);
        scroll.setVerticalScrollBarEnabled(false);
        final LinearLayout body = new LinearLayout(act);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, 0, 0, UiKit.dp(act, 110));
        scroll.addView(body);

        attachPullToRefresh(scroll, pullBanner, new Runnable() {
            @Override
            public void run() {
                MusicInnerTubeClient.get(act).resetRateLimitForManualRefresh();
                MusicInnerTubeClient.get(act).clearFeedCachesOnly();
                loadExploreFeed(body, true);
    }
        });

        page.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        cachedExploreView = page;
        cachedExploreBody = body;
        loadExploreFeed(body, false);
        return page;
    }

    private void loadExploreFeed(final LinearLayout body, final boolean forceRefresh) {
        final int reqSeq = ++exploreFeedReqSeq;
        body.removeAllViews();

        // Fast path: 0ms disk snapshot restore if no song played since last refresh
        if (!forceRefresh && !MusicFeedSnapshotStore.shouldRefreshExplore(act)) {
            body.addView(MusicUiBuilder.musicLoadingSkeleton(act));
            IO.execute(new Runnable() {
            @Override
            public void run() {
                    final MusicFeedSnapshotStore.ExploreSnapshot snap = MusicFeedSnapshotStore.loadExploreSnapshot(act);
                    if (snap != null) {
                        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                                if (act.isFinishing() || reqSeq != exploreFeedReqSeq) return;
                                renderExploreContent(body, snap.trendingSongs, snap.videoCharts,
                                        snap.vibeDiscovery, snap.explore, snap.moods, false);
    }
        });
                        return;
    }
                        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                                if (act.isFinishing() || reqSeq != exploreFeedReqSeq) return;
                            loadExploreFeedProgressive(body, reqSeq, true);
    }
        });
    }
        });
                        return;
    }

        final boolean doNetRefresh = forceRefresh || MusicFeedSnapshotStore.shouldRefreshExplore(act);
        loadExploreFeedProgressive(body, reqSeq, doNetRefresh);
    }

    private void loadExploreFeedProgressive(final LinearLayout body, final int reqSeq, final boolean doNetRefresh) {
        body.removeAllViews();

        // 6 ordered progressive slots — fetched in parallel, flushed STRICTLY top-to-bottom (zero upward push!)
        final LinearLayout artistsSlot = makeProgressiveSlot(body);
        final LinearLayout trendingSlot = makeProgressiveSlot(body);
        final LinearLayout chartsSlot = makeProgressiveSlot(body);
        final LinearLayout vibeSlot = makeProgressiveSlot(body);
        final LinearLayout shelvesSlot = makeProgressiveSlot(body);
        final LinearLayout moodsSlot = makeProgressiveSlot(body);
        final LinearLayout loaderSlot = makeProgressiveSlot(body);
        loaderSlot.addView(MusicUiBuilder.musicLoadingSkeleton(act));

        final boolean[] laneDone = new boolean[5]; // 0=Trending, 1=Charts, 2=Vibe, 3=ExploreShelves, 4=Moods
        final int[] nextToFlush = new int[]{0};
        final boolean[] loaderHidden = new boolean[]{false};
        final List<MusicModels.Track>[] trendingHolder = new List[]{java.util.Collections.<MusicModels.Track>emptyList()};
        final List<MusicModels.Track>[] chartsHolder = new List[]{java.util.Collections.<MusicModels.Track>emptyList()};
        final List<MusicModels.Track>[] vibeHolder = new List[]{java.util.Collections.<MusicModels.Track>emptyList()};
        final MusicModels.HomeFeed[] exploreHolder = new MusicModels.HomeFeed[1];
        final List<MusicModels.MoodSection>[] moodsHolder = new List[]{java.util.Collections.<MusicModels.MoodSection>emptyList()};
        final String[] lastErr = new String[1];

        final Runnable flushOrdered = new Runnable() {
            @Override
            public void run() {
                                if (act.isFinishing() || reqSeq != exploreFeedReqSeq) return;
                while (nextToFlush[0] < 5 && laneDone[nextToFlush[0]]) {
                    int idx = nextToFlush[0]++;
                    if (idx == 0 && !trendingHolder[0].isEmpty()) {
                        if (!loaderHidden[0]) { loaderHidden[0] = true; loaderSlot.removeAllViews(); loaderSlot.setVisibility(View.GONE); }
                        trendingSlot.removeAllViews();
                        trendingSlot.addView(MusicUiBuilder.sectionHeader(act, "Trending Songs", null));
                        trendingSlot.addView(MusicUiBuilder.quickPicksGrid(act, trendingHolder[0],
                                new MusicUiBuilder.OnTrackClick() {
            @Override
                                    public void onClick(MusicModels.Track track) {
                                        MusicUiBuilder.showTrackMenu(act, track, null);
    }
                }));
                        revealSlot(trendingSlot);
                    } else if (idx == 1 && !chartsHolder[0].isEmpty()) {
                        if (!loaderHidden[0]) { loaderHidden[0] = true; loaderSlot.removeAllViews(); loaderSlot.setVisibility(View.GONE); }
                        chartsSlot.removeAllViews();
                        chartsSlot.addView(MusicUiBuilder.sectionHeader(act, "Video Charts", null));
                        chartsSlot.addView(MusicUiBuilder.quickPicksGrid(act, chartsHolder[0],
                                new MusicUiBuilder.OnTrackClick() {
            @Override
                                    public void onClick(MusicModels.Track track) {
                                        MusicUiBuilder.showTrackMenu(act, track, null);
    }
                }));
                        revealSlot(chartsSlot);
                    } else if (idx == 2 && !vibeHolder[0].isEmpty()) {
                        if (!loaderHidden[0]) { loaderHidden[0] = true; loaderSlot.removeAllViews(); loaderSlot.setVisibility(View.GONE); }
                        vibeSlot.removeAllViews();
                        vibeSlot.addView(MusicUiBuilder.sectionHeader(act,
                                MusicBrainEngine.currentVibeLabel() + " Discovery", null));
                        vibeSlot.addView(MusicUiBuilder.quickPicksGrid(act, vibeHolder[0],
                                new MusicUiBuilder.OnTrackClick() {
            @Override
                                    public void onClick(MusicModels.Track track) {
                                        MusicUiBuilder.showTrackMenu(act, track, null);
    }
                }));
                        revealSlot(vibeSlot);
                    } else if (idx == 3 && exploreHolder[0] != null && !exploreHolder[0].shelves.isEmpty()) {
                        if (!loaderHidden[0]) { loaderHidden[0] = true; loaderSlot.removeAllViews(); loaderSlot.setVisibility(View.GONE); }
                        appendShelvesIncrementally(shelvesSlot, exploreHolder[0].shelves, 0, reqSeq, false);
                    } else if (idx == 4) {
                        if (!loaderHidden[0]) { loaderHidden[0] = true; loaderSlot.removeAllViews(); loaderSlot.setVisibility(View.GONE); }
                        if (!moodsHolder[0].isEmpty()) {
                            moodsSlot.removeAllViews();
                            for (MusicModels.MoodSection sec : moodsHolder[0]) {
                                moodsSlot.addView(MusicUiBuilder.sectionHeader(act, sec.title, null));
                                moodsSlot.addView(MusicUiBuilder.moodGrid(act, sec.items,
                                        new MusicUiBuilder.OnMoodClick() {
            @Override
                                            public void onClick(MusicModels.MoodGenre mood) {
                                                MusicBrainEngine.get(act).recordMoodClick(mood.title);
                                                Intent intent = new Intent(act, MusicCollectionActivity.class);
                                                intent.putExtra(MusicCollectionActivity.EXTRA_BROWSE_ID, mood.browseId);
                                                intent.putExtra(MusicCollectionActivity.EXTRA_PARAMS, mood.params);
                                                intent.putExtra(MusicCollectionActivity.EXTRA_TITLE, mood.title);
                                                intent.putExtra(MusicCollectionActivity.EXTRA_ACCENT_COLOR, mood.stripeColor);
                                                MainActivity.openMusicCollection(act, intent);
    }
                }));
    }
                            revealSlot(moodsSlot);
    }
                        // Persist snapshot ONLY when we actually received fresh Explore data
                        final List<MusicModels.Track> sTr = trendingHolder[0];
                        final List<MusicModels.Track> sCh = chartsHolder[0];
                        final List<MusicModels.Track> sVb = vibeHolder[0];
                        final MusicModels.HomeFeed sEx = exploreHolder[0];
                        final List<MusicModels.MoodSection> sMd = moodsHolder[0];
                        if (!sTr.isEmpty() || !sCh.isEmpty() || (sEx != null && !sEx.shelves.isEmpty())) {
                            IO.execute(new Runnable() {
                                @Override
                                public void run() {
                                    MusicFeedSnapshotStore.saveExploreSnapshot(act, sTr, sCh, sVb, sEx, sMd);
                                }
                            });
                        }
                        if (trendingSlot.getChildCount() == 0 && chartsSlot.getChildCount() == 0
                                && vibeSlot.getChildCount() == 0 && shelvesSlot.getChildCount() == 0
                                && moodsSlot.getChildCount() == 0
                                && (exploreHolder[0] == null || exploreHolder[0].shelves.isEmpty())) {
                            final boolean rateLimited = MusicInnerTubeClient.get(act).isRateLimited();
                            IO.execute(new Runnable() {
                                @Override
                                public void run() {
                                    final MusicFeedSnapshotStore.ExploreSnapshot fallbackSnap =
                                            MusicFeedSnapshotStore.loadExploreSnapshot(act);
                                    mainHandler.post(new Runnable() {
                                        @Override
                                        public void run() {
                                            if (act.isFinishing() || reqSeq != exploreFeedReqSeq) return;
                                            if (fallbackSnap != null) {
                                                renderExploreContent(body, fallbackSnap.trendingSongs,
                                                        fallbackSnap.videoCharts, fallbackSnap.vibeDiscovery,
                                                        fallbackSnap.explore, fallbackSnap.moods, false);
                                                Toast.makeText(act,
                                                        rateLimited
                                                                ? "YouTube Music is busy — showing saved Explore. Try again in a minute."
                                                                : "Offline — showing saved Explore",
                                                        Toast.LENGTH_SHORT).show();
                                                return;
                                            }
                                            body.removeAllViews();
                                            body.addView(buildRetryCard(
                                                    rateLimited ? "YouTube Music is busy" : "Couldn't load Explore",
                                                    rateLimited
                                                            ? "Too many refreshes — please wait a minute and tap retry"
                                                            : (lastErr[0] != null ? lastErr[0] : "Check your connection and try again"),
                                                    new Runnable() {
                                                        @Override
                                                        public void run() {
                                                            loadExploreFeed(body, true);
                                                        }
                                                    }));
                                        }
                                    });
                                }
                            });
                        }
    }
    }
    }
    };

        // 0. Instant local "Your Artists" section (always anchored at top)
            IO.execute(new Runnable() {
            @Override
            public void run() {
                final List<MusicModels.SubscribedArtist> subArtists = KaiTubeDb.get(act).getSubscribedArtists();
                if (subArtists.isEmpty()) return;
                        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                                if (act.isFinishing() || reqSeq != exploreFeedReqSeq) return;
                        artistsSlot.removeAllViews();
                        artistsSlot.addView(buildYourArtistsExploreSection(subArtists, doNetRefresh));
                        revealSlot(artistsSlot);
    }
        });
    }
        });

        final MusicBrainEngine brain = MusicBrainEngine.get(act);

        // Lane 0 (Parallel): Trending Songs (Strictly Selected Mood + Selected Language Only)
            IO.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final List<MusicModels.Track> trending = brain.buildMoodLangTrendingSongs(doNetRefresh);
                    trendingHolder[0] = trending != null ? trending : java.util.Collections.<MusicModels.Track>emptyList();
                } catch (Throwable t) {
                    lastErr[0] = t.getMessage();
                } finally {
                        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                                laneDone[0] = true;
                            flushOrdered.run();
    }
        });
    }
    }
        });

        // Lane 1 (Parallel): Video Charts (Mood + Selected Language + Music Brain)
            IO.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final List<MusicModels.Track> charts = brain.buildBrainVideoCharts(doNetRefresh);
                    chartsHolder[0] = charts != null ? charts : java.util.Collections.<MusicModels.Track>emptyList();
                } catch (Throwable t) {
                    lastErr[0] = t.getMessage();
                } finally {
                        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                                laneDone[1] = true;
                            flushOrdered.run();
    }
        });
    }
    }
        });

        // Lane 2 (Parallel): Distinct Vibe Discovery (never duplicates Home Quick Picks)
            IO.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final List<MusicModels.Track> vibe = brain.buildVibeDiscoveryTracks(doNetRefresh);
                    vibeHolder[0] = vibe != null ? vibe : java.util.Collections.<MusicModels.Track>emptyList();
                    } catch (Throwable ignored) {
                } finally {
                        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                            laneDone[2] = true;
                            flushOrdered.run();
    }
        });
    }
    }
        });

        // Lane 3 (Parallel): Personalized Explore Shelves (New Releases + Albums + Taste-Ranked)
            IO.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    MusicModels.HomeFeed exp = MusicInnerTubeClient.get(act).fetchExplore(doNetRefresh);
                    if (exp == null) exp = new MusicModels.HomeFeed();
                    MusicModels.HomeShelf newRel = brain.buildPersonalizedNewReleasesShelf(doNetRefresh);
                    MusicModels.HomeShelf albShelf = brain.buildPersonalizedAlbumsShelf(doNetRefresh);
                    if (albShelf != null && !albShelf.items.isEmpty()) {
                        exp.shelves.add(0, albShelf);
    }
                    if (newRel != null && !newRel.items.isEmpty()) {
                        exp.shelves.add(0, newRel);
    }
                    brain.personalizeFeedShelves(exp, false);
                    exploreHolder[0] = exp;
                } catch (Throwable t) {
                    lastErr[0] = t.getMessage();
                } finally {
                        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                            laneDone[3] = true;
                            flushOrdered.run();
    }
        });
    }
    }
        });

        // Lane 4 (Parallel): Moods & Genres Grid
            IO.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final List<MusicModels.MoodSection> moods = MusicInnerTubeClient.get(act).fetchMoodsAndGenres(doNetRefresh);
                    if (moods != null) brain.personalizeMoodSections(moods);
                    moodsHolder[0] = moods != null ? moods : java.util.Collections.<MusicModels.MoodSection>emptyList();
                    } catch (Throwable ignored) {
                } finally {
                        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                            laneDone[4] = true;
                            flushOrdered.run();
    }
        });
    }
    }
        });
    }

    private void renderExploreContent(LinearLayout body,
                                      List<MusicModels.Track> trendingSongs,
                                      List<MusicModels.Track> videoCharts,
                                      List<MusicModels.Track> vibeDiscovery,
                                      MusicModels.HomeFeed explore,
                                      List<MusicModels.MoodSection> moods,
                                      boolean forceRefresh) {
        body.removeAllViews();

        // 1. Your Artists: horizontally swipeable subscribed artists + mood category mixes
        List<MusicModels.SubscribedArtist> subArtists = KaiTubeDb.get(act).getSubscribedArtists();
        if (!subArtists.isEmpty()) {
            body.addView(buildYourArtistsExploreSection(subArtists, forceRefresh));
    }

        // 2. Trending Songs (Strictly Selected Mood + Selected Language Only)
        if (trendingSongs != null && !trendingSongs.isEmpty()) {
            body.addView(MusicUiBuilder.sectionHeader(act, "Trending Songs", null));
            body.addView(MusicUiBuilder.quickPicksGrid(act, trendingSongs,
                                new MusicUiBuilder.OnTrackClick() {
            @Override
                                    public void onClick(MusicModels.Track track) {
                                        MusicUiBuilder.showTrackMenu(act, track, null);
    }
                }));
    }

        // 3. Video Charts (Mood + Selected Language + Music Brain)
        if (videoCharts != null && !videoCharts.isEmpty()) {
            body.addView(MusicUiBuilder.sectionHeader(act, "Video Charts", null));
            body.addView(MusicUiBuilder.quickPicksGrid(act, videoCharts,
                                new MusicUiBuilder.OnTrackClick() {
            @Override
                                    public void onClick(MusicModels.Track track) {
                                        MusicUiBuilder.showTrackMenu(act, track, null);
    }
                }));
    }

        // 4. Vibe Discovery
        if (vibeDiscovery != null && !vibeDiscovery.isEmpty()) {
            body.addView(MusicUiBuilder.sectionHeader(act,
                                MusicBrainEngine.currentVibeLabel() + " Discovery", null));
            body.addView(MusicUiBuilder.quickPicksGrid(act, vibeDiscovery,
                                new MusicUiBuilder.OnTrackClick() {
            @Override
                                    public void onClick(MusicModels.Track track) {
                                        MusicUiBuilder.showTrackMenu(act, track, null);
    }
                }));
    }

        // 5. Explore Shelves (skip generic global Trending/Charts shelves so custom sections stay pure)
        if (explore != null) {
            for (MusicModels.HomeShelf shelf : explore.shelves) {
            if (shelf.tracks.isEmpty() && shelf.items.isEmpty()) continue;
                String low = shelf.title != null ? shelf.title.toLowerCase(java.util.Locale.US) : "";
                if (low.contains("trending") || low.contains("chart")) continue;
                body.addView(MusicUiBuilder.sectionHeader(act, shelf.title, shelf.strapline));
            if (!shelf.tracks.isEmpty()) {
                    body.addView(MusicUiBuilder.quickPicksGrid(act, shelf.tracks,
                                new MusicUiBuilder.OnTrackClick() {
            @Override
                                    public void onClick(MusicModels.Track track) {
                                        MusicUiBuilder.showTrackMenu(act, track, null);
    }
                }));
    }
            if (!shelf.items.isEmpty()) {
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

        // 6. Moods & Genres Grid
        if (moods != null) {
            for (MusicModels.MoodSection sec : moods) {
                body.addView(MusicUiBuilder.sectionHeader(act, sec.title, null));
                body.addView(MusicUiBuilder.moodGrid(act, sec.items,
                                        new MusicUiBuilder.OnMoodClick() {
            @Override
                                            public void onClick(MusicModels.MoodGenre mood) {
                                                MusicBrainEngine.get(act).recordMoodClick(mood.title);
                                                Intent intent = new Intent(act, MusicCollectionActivity.class);
                                                intent.putExtra(MusicCollectionActivity.EXTRA_BROWSE_ID, mood.browseId);
                                                intent.putExtra(MusicCollectionActivity.EXTRA_PARAMS, mood.params);
                                                intent.putExtra(MusicCollectionActivity.EXTRA_TITLE, mood.title);
                                                intent.putExtra(MusicCollectionActivity.EXTRA_ACCENT_COLOR, mood.stripeColor);
                                                MainActivity.openMusicCollection(act, intent);
    }
                }));
    }
    }
    }

    private LinearLayout buildYourArtistsExploreSection(final List<MusicModels.SubscribedArtist> artists,
                              final boolean forceRefresh) {
        LinearLayout sec = new LinearLayout(act);
        sec.setOrientation(LinearLayout.VERTICAL);

        sec.addView(MusicUiBuilder.sectionHeader(act, "Your Artists", "SUBSCRIBED"));

        // Horizontally swipeable circular strip of subscribed artists
        HorizontalScrollView hsv = new HorizontalScrollView(act);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout strip = new LinearLayout(act);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setPadding(UiKit.dp(act, 14), UiKit.dp(act, 4), UiKit.dp(act, 14), UiKit.dp(act, 10));

        final int avatarSz = UiKit.dp(act, 68);
        for (final MusicModels.SubscribedArtist a : artists) {
            LinearLayout item = new LinearLayout(act);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER_HORIZONTAL);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                    UiKit.dp(act, 82), LinearLayout.LayoutParams.WRAP_CONTENT);
            ilp.setMarginEnd(UiKit.dp(act, 10));

            FrameLayout ring = new FrameLayout(act);
            ring.setBackground(UiKit.circle(ThemeManager.surfaceColor(act), 1, ThemeManager.lineColor(act)));
            ImageView iv = new ImageView(act);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setClipToOutline(true);
            iv.setOutlineProvider(new ViewOutlineProvider() {
            @Override
                public void getOutline(View view, Outline outline) {
                    outline.setOval(0, 0, view.getWidth(), view.getHeight());
    }
        });
            String thumbUrl = a.highResThumb();
            if (thumbUrl != null && !thumbUrl.isEmpty()) {
                ImageLoader.load(iv, thumbUrl);
        } else {
                iv.setImageResource(R.drawable.ic_subs);
                iv.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
                iv.setColorFilter(ThemeManager.textMuted(act), PorterDuff.Mode.SRC_IN);
                int pad = UiKit.dp(act, 18);
                iv.setPadding(pad, pad, pad, pad);
    }
            ring.addView(iv, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            item.addView(ring, new LinearLayout.LayoutParams(avatarSz, avatarSz));

            TextView nameTv = UiKit.label(act, a.name, 12f,
                    ThemeManager.textPrimary(act), UiKit.fontMedium(act));
            nameTv.setGravity(Gravity.CENTER_HORIZONTAL);
            nameTv.setMaxLines(1);
            nameTv.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            nlp.topMargin = UiKit.dp(act, 6);
            item.addView(nameTv, nlp);

            item.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                    MusicUiBuilder.openCollection(act, a.toCollectionItem());
    }
        });
            AnimKit.applyPressScale(item);
            strip.addView(item, ilp);
    }
        hsv.addView(strip);
        sec.addView(hsv);

        // Mood Category Chips right below the subscribed artists strip
        HorizontalScrollView moodScroll = new HorizontalScrollView(act);
        moodScroll.setHorizontalScrollBarEnabled(false);
        final LinearLayout moodChipRow = new LinearLayout(act);
        moodChipRow.setOrientation(LinearLayout.HORIZONTAL);
        moodChipRow.setPadding(UiKit.dp(act, 14), UiKit.dp(act, 2), UiKit.dp(act, 14), UiKit.dp(act, 8));
        moodScroll.addView(moodChipRow);
        sec.addView(moodScroll);

        // Container for the mixed song list of subscribed artists for the active mood
        final LinearLayout mixContainer = new LinearLayout(act);
        mixContainer.setOrientation(LinearLayout.VERTICAL);
        sec.addView(mixContainer);

        renderArtistMoodChips(moodChipRow, mixContainer);
        loadArtistMoodMix(selectedArtistMood, mixContainer, forceRefresh);
        return sec;
    }

    private void renderArtistMoodChips(final LinearLayout moodChipRow, final LinearLayout mixContainer) {
        moodChipRow.removeAllViews();
        int accent = ThemeManager.accent(act);
        int activeInk = contrastInkFor(accent);
        for (final String mood : ARTIST_MIX_MOODS) {
            boolean active = mood.equalsIgnoreCase(selectedArtistMood);
            TextView chip = UiKit.label(act, mood, 12.5f,
                    active ? activeInk : ThemeManager.textPrimary(act),
                    active ? UiKit.fontSemiBold(act) : UiKit.fontMedium(act));
            chip.setPadding(UiKit.dp(act, 14), UiKit.dp(act, 7), UiKit.dp(act, 14), UiKit.dp(act, 7));
            chip.setBackground(active
                    ? UiKit.roundedRect(accent, UiKit.dp(act, 18), 0, 0)
                    : UiKit.roundedRect(ThemeManager.surfaceColor(act), UiKit.dp(act, 18),
                    1, ThemeManager.lineColor(act)));
            chip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                    if (mood.equalsIgnoreCase(selectedArtistMood)) return;
                    selectedArtistMood = mood;
        renderArtistMoodChips(moodChipRow, mixContainer);
                    loadArtistMoodMix(mood, mixContainer, false);
    }
        });
            AnimKit.applyPressScale(chip);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(UiKit.dp(act, 8));
            moodChipRow.addView(chip, lp);
    }
    }

    private void loadArtistMoodMix(final String mood, final LinearLayout mixContainer, final boolean forceFresh) {
        final int seq = ++artistMoodReqSeq;
        mixContainer.removeAllViews();

        // Rich YouTube-Music-style shimmer song-row skeleton while subscribed artists mix loads
        LinearLayout skel = new LinearLayout(act);
        skel.setOrientation(LinearLayout.VERTICAL);
        skel.setPadding(UiKit.dp(act, 16), UiKit.dp(act, 6), UiKit.dp(act, 16), UiKit.dp(act, 8));
        int skelBg = ThemeManager.surfaceColor(act);
        int skelBg2 = ThemeManager.surface2Color(act);
        for (int i = 0; i < 4; i++) {
            LinearLayout row = new LinearLayout(act);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = UiKit.dp(act, 12);

            View thumb = new View(act);
            thumb.setBackground(UiKit.roundedRect(skelBg2, UiKit.dp(act, 10), 0, 0));
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(UiKit.dp(act, 48), UiKit.dp(act, 48));
            tlp.setMarginEnd(UiKit.dp(act, 12));
            row.addView(thumb, tlp);

            LinearLayout lines = new LinearLayout(act);
            lines.setOrientation(LinearLayout.VERTICAL);
            View titleBar = new View(act);
            titleBar.setBackground(UiKit.roundedRect(skelBg2, UiKit.dp(act, 6), 0, 0));
            int tw = UiKit.dp(act, i % 2 == 0 ? 170 : 145);
            LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(tw, UiKit.dp(act, 13));
            titleLp.bottomMargin = UiKit.dp(act, 8);
            lines.addView(titleBar, titleLp);

            View subBar = new View(act);
            subBar.setBackground(UiKit.roundedRect(skelBg, UiKit.dp(act, 5), 0, 0));
            int sw = UiKit.dp(act, i % 2 == 0 ? 105 : 120);
            lines.addView(subBar, new LinearLayout.LayoutParams(sw, UiKit.dp(act, 10)));

            row.addView(lines, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            View dot = new View(act);
            dot.setBackground(UiKit.circle(skelBg));
            row.addView(dot, new LinearLayout.LayoutParams(UiKit.dp(act, 18), UiKit.dp(act, 18)));

            android.animation.ObjectAnimator pulse = android.animation.ObjectAnimator.ofFloat(row, "alpha", 0.35f, 0.90f);
            pulse.setDuration(760);
            pulse.setStartDelay(i * 110L);
            pulse.setRepeatCount(android.animation.ValueAnimator.INFINITE);
            pulse.setRepeatMode(android.animation.ValueAnimator.REVERSE);
            pulse.start();

            skel.addView(row, rlp);
    }
        mixContainer.addView(skel);

        ARTIST_MIX_IO.execute(new Runnable() {
            @Override
            public void run() {
                final List<MusicModels.Track> tracks = MusicBrainEngine.get(act)
                        .buildSubscribedArtistsMoodMix(mood, forceFresh);
                        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                        if (act.isFinishing() || seq != artistMoodReqSeq) return;
        mixContainer.removeAllViews();
                        if (tracks == null || tracks.isEmpty()) {
                            TextView empty = UiKit.label(act,
                                    "No " + mood.toLowerCase(java.util.Locale.US) + " mix found right now. Pull down to refresh.",
                                    12.5f, ThemeManager.textMuted(act), UiKit.fontRegular(act));
                            empty.setPadding(UiKit.dp(act, 16), UiKit.dp(act, 6), UiKit.dp(act, 16), UiKit.dp(act, 10));
                            mixContainer.addView(empty);
                        return;
    }
                        mixContainer.addView(MusicUiBuilder.quickPicksGrid(act, tracks,
                                new MusicUiBuilder.OnTrackClick() {
            @Override
                                    public void onClick(MusicModels.Track track) {
                                        MusicUiBuilder.showTrackMenu(act, track, null);
    }
                }));
    }
        });
    }
        });
    }

    // ==================== TAB 2: MUSIC SEARCH ====================

    public View buildSearchView() {
        LinearLayout page = new LinearLayout(act);
        page.setOrientation(LinearLayout.VERTICAL);
        page.addView(buildMusicAppBar("Search Music"));

        // Rounded Search Input Bar
        LinearLayout searchWrap = new LinearLayout(act);
        searchWrap.setOrientation(LinearLayout.HORIZONTAL);
        searchWrap.setGravity(Gravity.CENTER_VERTICAL);
        searchWrap.setBackground(UiKit.roundedRect(
                ThemeManager.surfaceColor(act), UiKit.dp(act, 24), 1, ThemeManager.lineColor(act)));
        searchWrap.setPadding(UiKit.dp(act, 14), 0, UiKit.dp(act, 8), 0);
        LinearLayout.LayoutParams swp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, UiKit.dp(act, 46));
        swp.setMargins(UiKit.dp(act, 14), UiKit.dp(act, 2), UiKit.dp(act, 14), UiKit.dp(act, 10));

        ImageView searchIc = UiKit.iconView(act, R.drawable.ic_search, 18, ThemeManager.textMuted(act));
        searchWrap.addView(searchIc);

        final EditText input = new EditText(act);
        input.setHint("Songs, artists, albums, playlists...");
        input.setHintTextColor(ThemeManager.textMuted(act));
        input.setTextColor(ThemeManager.textPrimary(act));
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        input.setTypeface(UiKit.fontRegular(act));
        input.setBackground(null);
        input.setSingleLine(true);
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        if (!lastSearchQuery.isEmpty()) input.setText(lastSearchQuery);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        ilp.setMarginStart(UiKit.dp(act, 10));
        searchWrap.addView(input, ilp);

        final LinearLayout filterRow = new LinearLayout(act);
        filterRow.setOrientation(LinearLayout.HORIZONTAL);
        filterRow.setPadding(UiKit.dp(act, 14), 0, UiKit.dp(act, 14), UiKit.dp(act, 8));

        ScrollView scroll = new ScrollView(act);
        scroll.setVerticalScrollBarEnabled(false);
        final LinearLayout resultsBody = new LinearLayout(act);
        resultsBody.setOrientation(LinearLayout.VERTICAL);
        resultsBody.setPadding(0, 0, 0, UiKit.dp(act, 110));
        scroll.addView(resultsBody);

        ImageView clearBtn = UiKit.iconButton(act, R.drawable.ic_close, 16, 34,
                ThemeManager.textMuted(act), new Runnable() {
            @Override
            public void run() {
                        input.setText("");
                        lastSearchQuery = "";
                        renderRecentSearches(input, filterRow, resultsBody);
    }
        });
        searchWrap.addView(clearBtn);
        page.addView(searchWrap, swp);

        HorizontalScrollView filterScroll = new HorizontalScrollView(act);
        filterScroll.setHorizontalScrollBarEnabled(false);
        filterScroll.addView(filterRow);
        page.addView(filterScroll);

        page.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        renderSearchFilters(input, filterRow, resultsBody);

        input.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_SEARCH
                        || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                    if (pendingSuggestRunnable != null) mainHandler.removeCallbacks(pendingSuggestRunnable);
                    suggestSeq++;
                    String q = input.getText().toString().trim();
                    if (!q.isEmpty()) {
                        lastSearchQuery = q;
                        runMusicSearch(q, resultsBody);
    }
                    return true;
    }
                return false;
    }
        });

        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override
            public void afterTextChanged(Editable s) {
                    if (pendingSuggestRunnable != null) mainHandler.removeCallbacks(pendingSuggestRunnable);
                final String q = s == null ? "" : s.toString().trim();
                if (q.isEmpty()) {
                    suggestSeq++;
                        renderRecentSearches(input, filterRow, resultsBody);
                        return;
    }
                if (q.equals(lastSearchQuery)) return;
                final int mySeq = ++suggestSeq;
                pendingSuggestRunnable = new Runnable() {
            @Override
            public void run() {
                        fetchAndRenderSuggestions(q, mySeq, input, resultsBody);
    }
    };
                mainHandler.postDelayed(pendingSuggestRunnable, 280);
    }
        });

                        lastSearchQuery = "";
                        input.setText("");
                        renderRecentSearches(input, filterRow, resultsBody);

        return page;
    }

    private void renderSearchFilters(final EditText input, final LinearLayout filterRow,
                                     final LinearLayout resultsBody) {
        filterRow.removeAllViews();
        for (int i = 0; i < SEARCH_FILTER_LABELS.length; i++) {
            final int idx = i;
            TextView chip = UiKit.chip(act, SEARCH_FILTER_LABELS[i], idx == selectedSearchFilterIdx,
                                    new Runnable() {
            @Override
            public void run() {
                            selectedSearchFilterIdx = idx;
        renderSearchFilters(input, filterRow, resultsBody);
                    String q = input.getText().toString().trim();
                    if (!q.isEmpty()) {
                        lastSearchQuery = q;
                        runMusicSearch(q, resultsBody);
    }
    }
        });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(UiKit.dp(act, 8));
            filterRow.addView(chip, lp);
    }
    }

    private void renderRecentSearches(final EditText input, final LinearLayout filterRow,
                                     final LinearLayout resultsBody) {
        resultsBody.removeAllViews();
        List<String> recents = KaiTubeDb.get(act).getMusicRecentSearches(12);
        if (recents.isEmpty()) {
            TextView hint = UiKit.label(act,
                    "Search songs, artists, albums, or playlists",
                    13.5f, ThemeManager.textMuted(act), UiKit.fontRegular(act));
            hint.setGravity(Gravity.CENTER);
            hint.setPadding(UiKit.dp(act, 28), UiKit.dp(act, 48), UiKit.dp(act, 28), UiKit.dp(act, 24));
            resultsBody.addView(hint);
                        return;
    }

        resultsBody.addView(MusicUiBuilder.sectionHeader(act, "Recent searches", null));
        for (final String q : recents) {
            LinearLayout row = new LinearLayout(act);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(UiKit.dp(act, 16), UiKit.dp(act, 10), UiKit.dp(act, 10), UiKit.dp(act, 10));

            ImageView ic = UiKit.iconView(act, R.drawable.ic_history, 18, ThemeManager.textMuted(act));
            LinearLayout.LayoutParams iclp = new LinearLayout.LayoutParams(
                    UiKit.dp(act, 18), UiKit.dp(act, 18));
            iclp.setMarginEnd(UiKit.dp(act, 14));
            row.addView(ic, iclp);

            TextView tv = UiKit.label(act, q, 14.5f, ThemeManager.textPrimary(act), UiKit.fontRegular(act));
            tv.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            row.addView(tv);

            ImageView del = UiKit.iconButton(act, R.drawable.ic_close, 15, 32,
                ThemeManager.textMuted(act), new Runnable() {
            @Override
            public void run() {
                            KaiTubeDb.get(act).deleteMusicSearch(q);
                        renderRecentSearches(input, filterRow, resultsBody);
    }
        });
            row.addView(del);

            row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                    input.setText(q);
                    input.setSelection(q.length());
                        lastSearchQuery = q;
                        runMusicSearch(q, resultsBody);
    }
        });
            resultsBody.addView(row);
    }
    }

    private void fetchAndRenderSuggestions(final String query, final int seq,
                                           final EditText input, final LinearLayout resultsBody) {
            IO.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final MusicInnerTubeClient.SearchSuggestionResult res =
                            MusicInnerTubeClient.get(act).fetchSearchSuggestions(query);
                        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                            if (act.isFinishing() || seq != suggestSeq) return;
                            if (res.queries.isEmpty() && res.items.isEmpty()) return;
        resultsBody.removeAllViews();

                            for (final String sq : res.queries) {
            LinearLayout row = new LinearLayout(act);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
                                row.setPadding(UiKit.dp(act, 16), UiKit.dp(act, 11),
                                        UiKit.dp(act, 12), UiKit.dp(act, 11));

                                ImageView ic = UiKit.iconView(act, R.drawable.ic_search, 17, ThemeManager.textMuted(act));
            LinearLayout.LayoutParams iclp = new LinearLayout.LayoutParams(
                                        UiKit.dp(act, 17), UiKit.dp(act, 17));
            iclp.setMarginEnd(UiKit.dp(act, 14));
            row.addView(ic, iclp);

                                TextView tv = UiKit.label(act, sq, 14.5f,
                                        ThemeManager.textPrimary(act), UiKit.fontRegular(act));
                                tv.setSingleLine(true);
                                tv.setEllipsize(TextUtils.TruncateAt.END);
                                tv.setLayoutParams(new LinearLayout.LayoutParams(
                                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            row.addView(tv);

            row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                    suggestSeq++;
                                        lastSearchQuery = sq;
                                        input.setText(sq);
                                        input.setSelection(sq.length());
                                        runMusicSearch(sq, resultsBody);
    }
        });
            resultsBody.addView(row);
    }

                            if (!res.items.isEmpty()) {
                                resultsBody.addView(MusicUiBuilder.sectionHeader(act, "Instant matches", null));
                                for (final MusicModels.CollectionItem ci : res.items) {
                                    if ((ci.type == MusicModels.TYPE_SONG || ci.type == MusicModels.TYPE_VIDEO)
                                            && ci.asTrack != null) {
                                        final List<MusicModels.Track> one = new ArrayList<>();
                                        one.add(ci.asTrack);
                                        resultsBody.addView(MusicUiBuilder.trackRow(act, ci.asTrack, 0, false,
                                new MusicUiBuilder.OnTrackClick() {
            @Override
                                                    public void onClick(MusicModels.Track clicked) {
                                                        MusicUiBuilder.playTrack(act, clicked, one, 0);
    }
                                                },
                                new MusicUiBuilder.OnTrackClick() {
            @Override
                                                    public void onClick(MusicModels.Track clicked) {
                                                        MusicUiBuilder.showTrackMenu(act, clicked, null);
    }
                }));
        } else {
                                        resultsBody.addView(buildCollectionSearchRow(ci));
    }
    }
    }
    }
        });
                } catch (Throwable ignored) {}
    }
        });
    }

    private void runMusicSearch(final String query, final LinearLayout resultsBody) {
        if (!ThemeManager.isIncognito(act)) {
            KaiTubeDb.get(act).saveMusicSearch(query);
    }
        resultsBody.removeAllViews();
        resultsBody.addView(MusicUiBuilder.musicLoadingSkeleton(act));

        final String filterParam = SEARCH_FILTER_PARAMS[selectedSearchFilterIdx];
            IO.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final MusicModels.SearchResults res = MusicInnerTubeClient.get(act)
                            .search(query, filterParam);
                        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                            if (act.isFinishing()) return;
                            renderSearchResults(resultsBody, res);
    }
        });
                } catch (final Exception e) {
                        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                            if (act.isFinishing()) return;
        resultsBody.removeAllViews();
                            resultsBody.addView(buildRetryCard("Search failed", e.getMessage(), new Runnable() {
            @Override
            public void run() {
                                    runMusicSearch(query, resultsBody);
    }
                }));
    }
        });
    }
    }
        });
    }

    private void renderSearchResults(LinearLayout body, final MusicModels.SearchResults res) {
        body.removeAllViews();

        if (res.topResult != null) {
            LinearLayout topCard = MusicUiBuilder.topResultCard(act, res.topResult,
                                new MusicUiBuilder.OnCollectionClick() {
            @Override
                                    public void onClick(MusicModels.CollectionItem item) {
                                        MusicUiBuilder.openCollection(act, item);
    }
        });
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            tlp.setMargins(UiKit.dp(act, 14), UiKit.dp(act, 4), UiKit.dp(act, 14), UiKit.dp(act, 10));
            body.addView(topCard, tlp);
    }

        if (!res.tracks.isEmpty()) {
            if (!res.collections.isEmpty()) {
                body.addView(MusicUiBuilder.sectionHeader(act, "Songs & Videos", null));
    }
            for (int i = 0; i < res.tracks.size(); i++) {
            final int idx = i;
                final MusicModels.Track t = res.tracks.get(i);
                body.addView(MusicUiBuilder.trackRow(act, t, 0, false,
                                new MusicUiBuilder.OnTrackClick() {
            @Override
                                                    public void onClick(MusicModels.Track clicked) {
                                MusicUiBuilder.playTrack(act, clicked, res.tracks, idx);
    }
                                                },
                                new MusicUiBuilder.OnTrackClick() {
            @Override
                                                    public void onClick(MusicModels.Track clicked) {
                                                        MusicUiBuilder.showTrackMenu(act, clicked, null);
    }
                }));
    }
    }

            if (!res.collections.isEmpty()) {
            body.addView(MusicUiBuilder.sectionHeader(act, "Artists, Albums & Playlists", null));
            for (final MusicModels.CollectionItem ci : res.collections) {
                body.addView(buildCollectionSearchRow(ci));
    }
    }

        if (res.topResult == null && res.tracks.isEmpty() && res.collections.isEmpty()) {
            TextView empty = UiKit.label(act, "No music results found for \"" + lastSearchQuery + "\"",
                    13.5f, ThemeManager.textMuted(act), UiKit.fontRegular(act));
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(UiKit.dp(act, 24), UiKit.dp(act, 40), UiKit.dp(act, 24), UiKit.dp(act, 24));
            body.addView(empty);
    }
    }

    private LinearLayout buildCollectionSearchRow(final MusicModels.CollectionItem ci) {
            LinearLayout row = new LinearLayout(act);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(UiKit.dp(act, 16), UiKit.dp(act, 8), UiKit.dp(act, 16), UiKit.dp(act, 8));

        final boolean isArtist = ci.type == MusicModels.TYPE_ARTIST;
        int sz = UiKit.dp(act, 52);
        final int r = isArtist ? sz / 2 : UiKit.dp(act, 10);

        ImageView img = new ImageView(act);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        img.setBackgroundColor(ThemeManager.surfaceColor(act));
        img.setClipToOutline(true);
        img.setOutlineProvider(new ViewOutlineProvider() {
            @Override
                public void getOutline(View view, Outline outline) {
                if (isArtist) outline.setOval(0, 0, view.getWidth(), view.getHeight());
                else outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), r);
    }
        });
        ImageLoader.load(img, ci.highResThumb());
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(sz, sz);
        ilp.setMarginEnd(UiKit.dp(act, 12));
        row.addView(img, ilp);

        LinearLayout info = new LinearLayout(act);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView title = UiKit.label(act, ci.title, 14.5f,
                ThemeManager.textPrimary(act), UiKit.fontSemiBold(act));
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(title);

        if (ci.subtitle != null && !ci.subtitle.isEmpty()) {
            TextView sub = UiKit.label(act, ci.subtitle, 12.2f,
                    ThemeManager.textMuted(act), UiKit.fontRegular(act));
            sub.setSingleLine(true);
            sub.setEllipsize(TextUtils.TruncateAt.END);
            info.addView(sub);
    }
        row.addView(info);

        if (ci.id != null && !ci.id.isEmpty()) {
            if (isArtist) {
                final TextView subBtn = UiKit.label(act, "", 11.5f, Color.WHITE, UiKit.fontSemiBold(act));
                subBtn.setPadding(UiKit.dp(act, 11), UiKit.dp(act, 5), UiKit.dp(act, 11), UiKit.dp(act, 5));
                final Runnable syncSubUi = new Runnable() {
            @Override
            public void run() {
                        boolean subbed = KaiTubeDb.get(act).isArtistSubscribed(ci.id);
        int accent = ThemeManager.accent(act);
                        subBtn.setText(subbed ? "Subscribed" : "Subscribe");
                        subBtn.setTextColor(subbed ? ThemeManager.textPrimary(act) : contrastInkFor(accent));
                        subBtn.setBackground(subbed
                                ? UiKit.roundedRect(ThemeManager.surfaceColor(act), UiKit.dp(act, 14), 1, accent)
                                : UiKit.roundedRect(accent, UiKit.dp(act, 14), 0, 0));
    }
    };
                syncSubUi.run();
                subBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                        boolean nowSub = KaiTubeDb.get(act).toggleSubscribeArtist(
                                ci.id, ci.title, ci.thumb, ci.subtitle);
                syncSubUi.run();
                        markExploreDirty();
                        Toast.makeText(act,
                                nowSub ? ("Subscribed to " + ci.title) : ("Unsubscribed from " + ci.title),
                                Toast.LENGTH_SHORT).show();
    }
        });
                AnimKit.applyPressScale(subBtn);
                LinearLayout.LayoutParams sblp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                sblp.setMarginStart(UiKit.dp(act, 8));
                row.addView(subBtn, sblp);
            } else if (ci.type == MusicModels.TYPE_PLAYLIST || ci.type == MusicModels.TYPE_ALBUM) {
                final ImageView saveBtn = new ImageView(act);
                saveBtn.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
                int pad = UiKit.dp(act, 8);
                saveBtn.setPadding(pad, pad, pad, pad);
                final Runnable syncSaveUi = new Runnable() {
            @Override
            public void run() {
                        boolean saved = KaiTubeDb.get(act).isPlaylistSaved(ci.id);
                        saveBtn.setImageResource(saved ? R.drawable.ic_check : R.drawable.ic_bookmark);
                        saveBtn.setColorFilter(saved ? ThemeManager.accent(act) : ThemeManager.textMuted(act),
                                PorterDuff.Mode.SRC_IN);
    }
    };
                syncSaveUi.run();
                saveBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                        boolean nowSaved = KaiTubeDb.get(act).toggleSavePlaylist(
                                ci.id, ci.title, ci.subtitle, ci.thumb, ci.type);
                syncSaveUi.run();
                        Toast.makeText(act,
                                nowSaved ? "Saved to Music Library" : "Removed from Music Library",
                                Toast.LENGTH_SHORT).show();
    }
        });
                AnimKit.applyPressScale(saveBtn);
                LinearLayout.LayoutParams bmlp = new LinearLayout.LayoutParams(
                        UiKit.dp(act, 36), UiKit.dp(act, 36));
                bmlp.setMarginStart(UiKit.dp(act, 4));
                row.addView(saveBtn, bmlp);
        } else {
                ImageView chev = UiKit.iconView(act, R.drawable.ic_chevron_right, 18, ThemeManager.textMuted(act));
                row.addView(chev);
    }
        } else {
                ImageView chev = UiKit.iconView(act, R.drawable.ic_chevron_right, 18, ThemeManager.textMuted(act));
                row.addView(chev);
    }

            row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                MusicUiBuilder.openCollection(act, ci);
    }
        });
        AnimKit.applyPressScale(row);
        return row;
    }

    // ==================== TAB 3: MUSIC LIBRARY ====================

    public View buildLibraryView() {
        LinearLayout page = new LinearLayout(act);
        page.setOrientation(LinearLayout.VERTICAL);
        page.addView(buildMusicAppBar("Music Library"));

        ScrollView scroll = new ScrollView(act);
        scroll.setVerticalScrollBarEnabled(false);
        final LinearLayout body = new LinearLayout(act);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, 0, 0, UiKit.dp(act, 110));
        scroll.addView(body);
        page.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        populateLibraryBody(body);
        return page;
    }

    private void populateLibraryBody(final LinearLayout body) {
        body.removeAllViews();
        final KaiTubeDb db = KaiTubeDb.get(act);
        List<MusicModels.Track> liked = db.getLikedSongs();
        int historyCount = db.getMusicHistoryCount();
        List<MusicModels.MusicPlaylist> playlists = db.getMusicPlaylists();

        // 1. Flagship Liked Songs card
        body.addView(libraryShortcutCard(
                R.drawable.ic_heart_filled, ThemeManager.accent(act),
                "Liked Songs",
                liked.size() + (liked.size() == 1 ? " song" : " songs"),
                                    new Runnable() {
            @Override
            public void run() {
                                                Intent intent = new Intent(act, MusicCollectionActivity.class);
                        intent.putExtra(MusicCollectionActivity.EXTRA_LOCAL_MODE, "liked");
                                                MainActivity.openMusicCollection(act, intent);
    }
                }));

        // 2. Dedicated Offline Music Library (isolated from Video Downloads)
        MusicDownloadManager dlMgr = MusicDownloadManager.get(act);
        List<MusicModels.Track> offlineTracks = dlMgr.getOfflineTracks();
        long offlineBytes = dlMgr.getTotalOfflineBytes();
        String offSub = offlineTracks.isEmpty()
                ? "Download songs to listen offline here"
                : offlineTracks.size() + (offlineTracks.size() == 1 ? " song" : " songs")
                  + " • " + UiKit.formatBytes(offlineBytes) + " • Offline Ready";
        body.addView(libraryShortcutCard(
                R.drawable.ic_download, 0xFF10B981,
                "Offline Music",
                offSub,
                                    new Runnable() {
            @Override
            public void run() {
                                                Intent intent = new Intent(act, MusicCollectionActivity.class);
                        intent.putExtra(MusicCollectionActivity.EXTRA_LOCAL_MODE, "offline");
                                                MainActivity.openMusicCollection(act, intent);
    }
                }));

        // 2b. Subscribed Artists card (Music Library)
        final List<MusicModels.SubscribedArtist> subArtists = db.getSubscribedArtists();
        String artistsSub = subArtists.isEmpty()
                ? "Subscribe to artists to see them here"
                : subArtists.size() + (subArtists.size() == 1 ? " subscribed artist" : " subscribed artists");
        body.addView(libraryShortcutCard(
                R.drawable.ic_subs, 0xFFEC4899,
                "Artists",
                artistsSub,
                                    new Runnable() {
            @Override
            public void run() {
                        showSubscribedArtistsSheet(body);
    }
                }));

        // 2c. Full Music History tab (replaces inline Recently Played; capped at Top 200)
        String historySub = historyCount == 0
                ? "Songs you play appear here (up to 200)"
                : historyCount + (historyCount == 1 ? " song" : " songs") + " • Top 200 history";
        body.addView(libraryShortcutCard(
                R.drawable.ic_history, 0xFF38BDF8,
                "History",
                historySub,
                new Runnable() {
                    @Override
                    public void run() {
                        Intent intent = new Intent(act, MusicCollectionActivity.class);
                        intent.putExtra(MusicCollectionActivity.EXTRA_LOCAL_MODE, "history");
                        MainActivity.openMusicCollection(act, intent);
                    }
                }));

        // 3. Music Playlists header + Create button
        LinearLayout plHeader = new LinearLayout(act);
        plHeader.setOrientation(LinearLayout.HORIZONTAL);
        plHeader.setGravity(Gravity.CENTER_VERTICAL);
        plHeader.setPadding(UiKit.dp(act, 16), UiKit.dp(act, 18), UiKit.dp(act, 16), UiKit.dp(act, 10));

        TextView plTitle = UiKit.label(act, "Music Playlists", 18.5f,
                    ThemeManager.textPrimary(act), UiKit.fontBold(act));
        plTitle.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        plHeader.addView(plTitle);

        LinearLayout newPlBtn = UiKit.actionPill(act, R.drawable.ic_plus, "New", false, new Runnable() {
            @Override
            public void run() {
                UiKit.showInputSheet(act, "New Music Playlist", "Playlist name", "Create",
                        new UiKit.OnTextSubmit() {
            @Override
                            public void onSubmit(String text) {
                                if (db.createMusicPlaylist(text) > 0) {
                                    Toast.makeText(act, "Created " + text, Toast.LENGTH_SHORT).show();
        populateLibraryBody(body);
    }
    }
        });
    }
        });
        plHeader.addView(newPlBtn);
        body.addView(plHeader);

        if (playlists.isEmpty()) {
            TextView emptyPl = UiKit.label(act, "Tap + New to create your first local music playlist",
                    13f, ThemeManager.textMuted(act), UiKit.fontRegular(act));
            emptyPl.setPadding(UiKit.dp(act, 16), UiKit.dp(act, 4), UiKit.dp(act, 16), UiKit.dp(act, 10));
            body.addView(emptyPl);
        } else {
            for (final MusicModels.MusicPlaylist pl : playlists) {
                LinearLayout plCard = libraryShortcutCard(
                        R.drawable.ic_music, 0xFF6366F1,
                        pl.name,
                        pl.trackCount + (pl.trackCount == 1 ? " song" : " songs") + " • Long-press to delete",
                                    new Runnable() {
            @Override
            public void run() {
                                                Intent intent = new Intent(act, MusicCollectionActivity.class);
                                intent.putExtra(MusicCollectionActivity.EXTRA_LOCAL_MODE, "playlist");
                                intent.putExtra(MusicCollectionActivity.EXTRA_LOCAL_PLAYLIST_ID, pl.id);
                                intent.putExtra(MusicCollectionActivity.EXTRA_TITLE, pl.name);
                                                MainActivity.openMusicCollection(act, intent);
    }
        });
                plCard.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
                    public boolean onLongClick(View v) {
                        UiKit.showBottomSheet(act, pl.name, "Manage local playlist", new UiKit.SheetContentBuilder() {
            @Override
                            public void build(LinearLayout sheetBody, final android.app.Dialog d) {
                                sheetBody.addView(UiKit.sheetRow(act, R.drawable.ic_trash,
                                        "Delete Playlist", "Removes this local playlist", null, false, new Runnable() {
            @Override
            public void run() {
                                                d.dismiss();
                                                db.deleteMusicPlaylist(pl.id);
                                                Toast.makeText(act, "Deleted " + pl.name, Toast.LENGTH_SHORT).show();
        populateLibraryBody(body);
    }
                }));
    }
        });
                    return true;
    }
        });
                body.addView(plCard);
    }
    }

        // 3b. Saved Online Playlists & Albums
        final List<MusicModels.SavedPlaylist> savedPlaylists = db.getSavedPlaylists();
        if (!savedPlaylists.isEmpty()) {
            body.addView(MusicUiBuilder.sectionHeader(act, "Saved Playlists & Albums", null));
            for (final MusicModels.SavedPlaylist sp : savedPlaylists) {
                LinearLayout row = buildSavedPlaylistCard(sp, body);
                body.addView(row);
    }
    }

        // Inline Recently Played replaced by dedicated History tab above (Top 200)
    }

    private void showSubscribedArtistsSheet(final LinearLayout libraryBody) {
        final KaiTubeDb db = KaiTubeDb.get(act);
        final List<MusicModels.SubscribedArtist> artists = db.getSubscribedArtists();
        UiKit.showBottomSheet(act, "Subscribed Artists",
                artists.isEmpty() ? "No subscribed artists yet"
                        : (artists.size() + (artists.size() == 1 ? " artist" : " artists") + " • Tap to open"),
                new UiKit.SheetContentBuilder() {
            @Override
                            public void build(LinearLayout sheetBody, final android.app.Dialog d) {
                        if (artists.isEmpty()) {
                            TextView empty = UiKit.label(act,
                                    "Search for any artist and tap Subscribe to follow them and unlock custom mood mixes in Explore.",
                    13f, ThemeManager.textMuted(act), UiKit.fontRegular(act));
                            empty.setPadding(UiKit.dp(act, 6), UiKit.dp(act, 10), UiKit.dp(act, 6), UiKit.dp(act, 14));
                            sheetBody.addView(empty);
                        return;
    }
                        int sz = UiKit.dp(act, 48);
        for (final MusicModels.SubscribedArtist a : artists) {
            LinearLayout row = new LinearLayout(act);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
                            row.setPadding(UiKit.dp(act, 4), UiKit.dp(act, 8), UiKit.dp(act, 4), UiKit.dp(act, 8));

            ImageView iv = new ImageView(act);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                            iv.setBackgroundColor(ThemeManager.surfaceColor(act));
            iv.setClipToOutline(true);
            iv.setOutlineProvider(new ViewOutlineProvider() {
            @Override
                public void getOutline(View view, Outline outline) {
                    outline.setOval(0, 0, view.getWidth(), view.getHeight());
    }
        });
            String thumbUrl = a.highResThumb();
            if (thumbUrl != null && !thumbUrl.isEmpty()) {
                ImageLoader.load(iv, thumbUrl);
        } else {
                iv.setImageResource(R.drawable.ic_subs);
                iv.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
                iv.setColorFilter(ThemeManager.textMuted(act), PorterDuff.Mode.SRC_IN);
                                int p = UiKit.dp(act, 12);
                                iv.setPadding(p, p, p, p);
    }
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(sz, sz);
        ilp.setMarginEnd(UiKit.dp(act, 12));
                            row.addView(iv, ilp);

        LinearLayout info = new LinearLayout(act);
        info.setOrientation(LinearLayout.VERTICAL);
                            info.setLayoutParams(new LinearLayout.LayoutParams(
                                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                            TextView nameTv = UiKit.label(act, a.name, 14.5f,
                ThemeManager.textPrimary(act), UiKit.fontSemiBold(act));
                            nameTv.setSingleLine(true);
            nameTv.setEllipsize(TextUtils.TruncateAt.END);
                            info.addView(nameTv);
                            if (a.subtitle != null && !a.subtitle.isEmpty()) {
                                TextView subTv = UiKit.label(act, a.subtitle, 12f,
                    ThemeManager.textMuted(act), UiKit.fontRegular(act));
                                subTv.setSingleLine(true);
                                subTv.setEllipsize(TextUtils.TruncateAt.END);
                                info.addView(subTv);
    }
        row.addView(info);

                            TextView unsub = UiKit.label(act, "Unsubscribe", 11.5f,
                                    ThemeManager.textMuted(act), UiKit.fontSemiBold(act));
                            unsub.setPadding(UiKit.dp(act, 10), UiKit.dp(act, 5), UiKit.dp(act, 10), UiKit.dp(act, 5));
                            unsub.setBackground(UiKit.roundedRect(ThemeManager.surfaceColor(act),
                                    UiKit.dp(act, 14), 1, ThemeManager.lineColor(act)));
                            unsub.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                                    db.toggleSubscribeArtist(a.artistId, a.name, a.thumb, a.subtitle);
                        markExploreDirty();
                                                d.dismiss();
                                    populateLibraryBody(libraryBody);
                                    Toast.makeText(act, "Unsubscribed from " + a.name, Toast.LENGTH_SHORT).show();
    }
        });
                            row.addView(unsub);

            row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                                                d.dismiss();
                    MusicUiBuilder.openCollection(act, a.toCollectionItem());
    }
        });
        AnimKit.applyPressScale(row);
                            sheetBody.addView(row);
    }
    }
        });
    }

    private LinearLayout buildSavedPlaylistCard(final MusicModels.SavedPlaylist sp,
                                                final LinearLayout libraryBody) {
        LinearLayout card = new LinearLayout(act);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(UiKit.roundedRect(
                ThemeManager.surfaceColor(act), UiKit.dp(act, 14), 1, ThemeManager.lineColor(act)));
        card.setPadding(UiKit.dp(act, 12), UiKit.dp(act, 10), UiKit.dp(act, 12), UiKit.dp(act, 10));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        clp.setMargins(UiKit.dp(act, 14), UiKit.dp(act, 5), UiKit.dp(act, 14), UiKit.dp(act, 5));
        card.setLayoutParams(clp);

                        int sz = UiKit.dp(act, 48);
        final int r = UiKit.dp(act, 10);
        ImageView art = new ImageView(act);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.setBackgroundColor(ThemeManager.surface2Color(act));
        art.setClipToOutline(true);
        art.setOutlineProvider(new ViewOutlineProvider() {
            @Override
                public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), r);
    }
        });
        String thumbUrl = sp.highResThumb();
            if (thumbUrl != null && !thumbUrl.isEmpty()) {
            ImageLoader.load(art, thumbUrl);
        } else {
            art.setImageResource(sp.itemType == MusicModels.TYPE_ALBUM ? R.drawable.ic_album : R.drawable.ic_music);
            art.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            art.setColorFilter(ThemeManager.textMuted(act), PorterDuff.Mode.SRC_IN);
                                int p = UiKit.dp(act, 12);
            art.setPadding(p, p, p, p);
    }
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(sz, sz);
        alp.setMarginEnd(UiKit.dp(act, 12));
        card.addView(art, alp);

        LinearLayout info = new LinearLayout(act);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView t = UiKit.label(act, sp.title, 14.5f, ThemeManager.textPrimary(act), UiKit.fontSemiBold(act));
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(t);

        String sub = (sp.subtitle != null && !sp.subtitle.isEmpty())
                ? sp.subtitle
                : (sp.itemType == MusicModels.TYPE_ALBUM ? "Saved Album" : "Saved Playlist");
        TextView s = UiKit.label(act, sub + " • Long-press to remove", 12f,
                    ThemeManager.textMuted(act), UiKit.fontRegular(act));
        s.setSingleLine(true);
        s.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(s);
        card.addView(info);

        card.addView(UiKit.iconView(act, R.drawable.ic_chevron_right, 18, ThemeManager.textMuted(act)));

        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                MusicUiBuilder.openCollection(act, sp.toCollectionItem());
    }
        });
        card.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
                    public boolean onLongClick(View v) {
                UiKit.showBottomSheet(act, sp.title, "Manage saved item", new UiKit.SheetContentBuilder() {
            @Override
                            public void build(LinearLayout sheetBody, final android.app.Dialog d) {
                                sheetBody.addView(UiKit.sheetRow(act, R.drawable.ic_trash,
                                "Remove from Library", "Removes this saved playlist/album", null, false, new Runnable() {
            @Override
            public void run() {
                                                d.dismiss();
                                        KaiTubeDb.get(act).toggleSavePlaylist(
                                                sp.browseId, sp.title, sp.subtitle, sp.thumb, sp.itemType);
                                        Toast.makeText(act, "Removed from Library", Toast.LENGTH_SHORT).show();
                                    populateLibraryBody(libraryBody);
    }
                }));
    }
        });
                    return true;
    }
        });
        AnimKit.applyPressScale(card);
        return card;
    }

    private LinearLayout libraryShortcutCard(int iconRes, int badgeBg, String title,
                                             String subtitle, final Runnable onClick) {
        LinearLayout card = new LinearLayout(act);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(UiKit.roundedRect(
                ThemeManager.surfaceColor(act), UiKit.dp(act, 14), 1, ThemeManager.lineColor(act)));
        card.setPadding(UiKit.dp(act, 14), UiKit.dp(act, 12), UiKit.dp(act, 14), UiKit.dp(act, 12));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        clp.setMargins(UiKit.dp(act, 14), UiKit.dp(act, 5), UiKit.dp(act, 14), UiKit.dp(act, 5));
        card.setLayoutParams(clp);

        FrameLayout badge = new FrameLayout(act);
        badge.setBackground(UiKit.roundedRect(badgeBg, UiKit.dp(act, 12), 0, 0));
        ImageView iv = UiKit.iconView(act, iconRes, 22, Color.WHITE);
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(
                UiKit.dp(act, 22), UiKit.dp(act, 22));
        ilp.gravity = Gravity.CENTER;
        badge.addView(iv, ilp);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                UiKit.dp(act, 46), UiKit.dp(act, 46));
        blp.setMarginEnd(UiKit.dp(act, 14));
        card.addView(badge, blp);

        LinearLayout info = new LinearLayout(act);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView t = UiKit.label(act, title, 15f, ThemeManager.textPrimary(act), UiKit.fontSemiBold(act));
        info.addView(t);
        TextView s = UiKit.label(act, subtitle, 12.2f, ThemeManager.textMuted(act), UiKit.fontRegular(act));
        info.addView(s);
        card.addView(info);

        card.addView(UiKit.iconView(act, R.drawable.ic_chevron_right, 18, ThemeManager.textMuted(act)));

        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (onClick != null) onClick.run();
    }
        });
        AnimKit.applyPressScale(card);
        return card;
    }

    private LinearLayout buildRetryCard(String title, String detail, final Runnable onRetry) {
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(UiKit.dp(act, 24), UiKit.dp(act, 40), UiKit.dp(act, 24), UiKit.dp(act, 24));

        TextView t = UiKit.label(act, title, 15.5f, ThemeManager.textPrimary(act), UiKit.fontSemiBold(act));
        t.setGravity(Gravity.CENTER);
        box.addView(t);

        if (detail != null && !detail.isEmpty()) {
            TextView d = UiKit.label(act, detail, 12.5f, ThemeManager.textMuted(act), UiKit.fontRegular(act));
            d.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            dlp.topMargin = UiKit.dp(act, 6);
            box.addView(d, dlp);
    }

        if (onRetry != null) {
            TextView btn = UiKit.primaryButton(act, "Retry", onRetry);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            blp.topMargin = UiKit.dp(act, 14);
            box.addView(btn, blp);
    }
        return box;
    }
    }
