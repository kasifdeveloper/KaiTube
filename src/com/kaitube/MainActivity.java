package com.kaitube;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import java.io.File;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Outline;
import android.graphics.PorterDuff;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewConfiguration;
import android.view.animation.PathInterpolator;
import android.view.ViewOutlineProvider;
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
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
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * KaiTube v2.0 Main Hub - pixel-matched to KaiTube-UI-Design.html:
 *  - Infinite-scroll pagination on Home and Search (never stops loading on scroll)
 *  - Real non-Live VOD feed on All/Trending/Categories + explicit Live chip
 *  - Crisp 24x24 vector icons everywhere (zero emojis, zero system AlertDialogs)
 *  - Exact 54dp appbar, 62dp floating glass bottom nav, custom glass bottom sheets
 */
public class MainActivity extends Activity {

    public static final String EXTRA_SEARCH_QUERY = "search_query";

    private static boolean coldSplashDone = false;
    private static final int TAB_HOME = 0;
    private static final int TAB_SUBS = 1;
    private static final int TAB_DOWNLOADS = 2;
    private static final int TAB_LIBRARY = 3;

    private static final String[] HOME_CHIPS = {
            "All", "Trending", "Music", "Cricket", "Programming", "Cooking", "Science", "Travel", "Podcasts", "Live"
    };

    private static final int[] NAV_ICONS = {
            R.drawable.ic_home, R.drawable.ic_subs, R.drawable.ic_download, R.drawable.ic_library
    };
    private static final String[] NAV_LABELS = {"Home", "Subscriptions", "Downloads", "Library"};
    private static final int[] MUSIC_NAV_ICONS = {
            R.drawable.ic_music, R.drawable.ic_explore, R.drawable.ic_search, R.drawable.ic_library
    };
    private static final String[] MUSIC_NAV_LABELS = {"Home", "Explore", "Search", "Library"};
    private boolean musicMode = false;
    private int lastVideoTab = TAB_HOME;
    private int lastMusicTab = 0;
    private MusicHubController musicHub;
    private FrameLayout musicMiniBar;
    private ImageView musicMiniArt;
    private TextView musicMiniTitle;
    private TextView musicMiniArtist;
    private ImageView musicMiniPlayBtn;
    private View musicMiniProgFill;
    private String lastMusicMiniId = "";

    private FrameLayout root;
    private FrameLayout contentHost;
    private FrameLayout paneHost;
    private final List<AppPane> paneStack = new ArrayList<>();
    private LinearLayout bottomNav;
    private FrameLayout miniPlayerWrap;
    private TextureView miniTextureView;
    private ImageView miniThumb;
    private View miniProgFill;
    private ImageView miniPlayBtn;
    private int miniCurrentWidth = 0;
    private boolean miniDockTop = false;
    private boolean miniDockLeft = false;
    private boolean miniPositioned = false;
    private String lastMiniVideoId = "";
    private String visualSignature = "";
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private Runnable pendingSuggestRunnable;
    private final Runnable miniPlayerTicker = new Runnable() {
        @Override
        public void run() {
            boolean vidVis = miniPlayerWrap != null && miniPlayerWrap.getVisibility() == View.VISIBLE;
            boolean musVis = musicMiniBar != null && musicMiniBar.getVisibility() == View.VISIBLE;
            boolean hasActive = PlayerEngine.get(MainActivity.this).getCurrentVideo() != null;
            if (vidVis || musVis || hasActive) {
                refreshMiniPlayer();
            }
            if (activeTab == TAB_DOWNLOADS && !searchOverlayOpen && activeDownloadsListBox != null) {
                renderEmbeddedDownloads(activeDownloadsListBox);
            }
            mainHandler.postDelayed(this, 1000);
            }
    };

    private final ImageView[] navIcons = new ImageView[4];
    private final TextView[] navLabels = new TextView[4];
    private final View[] navDots = new View[4];

    private int activeTab = TAB_HOME;
    private boolean searchOverlayOpen = false;
    private LinearLayout activeDownloadsListBox;
    private String downloadsFilter = "All";
    private String selectedChip = "All";
    private int topInsetPx;
    private int bottomInsetPx;
    private View currentHeaderView;

    // Infinite scroll + session-stable Home feed cache (stays unchanged until manual Refresh or app restart)
    private KaiTubeModels.FeedPage homeFeedPage;
    private final Set<String> homeSeenIds = new HashSet<>();
    private boolean homeLoadingMore = false;
    private int homeGeneration = 0;
    private final Map<String, List<KaiTubeModels.VideoItem>> sessionHomeItems = new HashMap<>();
    private final Map<String, KaiTubeModels.FeedPage> sessionHomePages = new HashMap<>();
    private int savedHomeScrollY = 0;
    private LinearLayout activeHomeFeedContainer;
    private LinearLayout activeContinueRailWrap;
    private String lastContinueWatchingSig = "";
    private LinearLayout activeHomeLoadMoreFooter;
    private ScrollView activeHomeScrollView;

    private KaiTubeModels.FeedPage searchFeedPage;
    private final Set<String> searchSeenIds = new HashSet<>();
    private boolean searchLoadingMore = false;
    private int searchGeneration = 0;
    private String selectedSearchFilter = "All";
    private final List<KaiTubeModels.VideoItem> cachedSearchItems = new ArrayList<>();
    private final List<KaiTubeModels.ChannelData> cachedSearchChannels = new ArrayList<>();
    private final List<KaiTubeModels.RemotePlaylistItem> cachedSearchPlaylists = new ArrayList<>();
    private LinearLayout activeSearchResultsBox;
    private EditText activeSearchInput;
    private LinearLayout activeSearchPage;
    private LinearLayout activeSearchFooter;
    private Runnable pendingViewportPrefetch;

    private void scheduleViewportPrefetch(final ViewGroup container) {
        if (container == null) return;
        if (pendingViewportPrefetch != null) {
            mainHandler.removeCallbacks(pendingViewportPrefetch);
            }
        pendingViewportPrefetch = new Runnable() {
        @Override
        public void run() {
                if (isFinishing() || YouTubeRepository.isPrefetchPaused()) return;
                List<KaiTubeModels.VideoItem> visible = UiKit.collectVisibleVideos(container, 3);
                if (!visible.isEmpty()) {
                    YouTubeRepository.prefetchViewport(visible);
            }
            }
    };
        mainHandler.postDelayed(pendingViewportPrefetch, 200L);
            }

    private final VideoCardBuilder.VideoActions videoActions = new VideoCardBuilder.VideoActions() {
        @Override
        public void onPlay(KaiTubeModels.VideoItem item) {
            VideoCardBuilder.openPlayer(MainActivity.this, item);
            }

        @Override
        public void onMore(KaiTubeModels.VideoItem item) {
            showVideoMenu(item);
            }

        @Override
        public void onChannel(KaiTubeModels.VideoItem item) {
            VideoCardBuilder.openChannel(MainActivity.this, item.channelUrl, item.channelName);
            }
    };

        @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ThemeManager.styleWindow(this);
        if (!ThemeManager.isOnboardingDone(this)) {
            startActivity(new Intent(this, OnboardingActivity.class));
            finish();
            return;
            }
        topInsetPx = UiKit.statusBarHeight(this);
        ImageLoader.init(this);
        YouTubeRepository.runStartupWarmups();

        root = new FrameLayout(this);
        root.setBackgroundColor(ThemeManager.bgColor(this));

        contentHost = new FrameLayout(this);
        root.addView(contentHost, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        paneHost = new FrameLayout(this);
        paneHost.setElevation(UiKit.dp(this, 6));
        paneHost.setVisibility(View.GONE);
        root.addView(paneHost, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        buildMiniPlayerBar();
        buildMusicMiniBar();
        buildBottomNav();
        setupInsets();
        setContentView(root);
        if (Build.VERSION.SDK_INT >= 31 && !coldSplashDone) {
            coldSplashDone = true;
            final long splashReleaseAt = android.os.SystemClock.uptimeMillis() + 920L;
            final View contentView = findViewById(android.R.id.content);
            if (contentView != null) {
                contentView.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
        @Override
                    public boolean onPreDraw() {
                        if (android.os.SystemClock.uptimeMillis() >= splashReleaseAt) {
                            contentView.getViewTreeObserver().removeOnPreDrawListener(this);
                        return true;
            }
                return false;
            }
        });
            }
            }

        visualSignature = currentVisualSignature();
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1001);
            }
        musicHub = new MusicHubController(MainActivity.this, new MusicHubController.ModeSwitchHost() {
        @Override
            public void onSwitchToVideoMode() {
                setMusicMode(false);
            }
        @Override
            public int getTopInsetPx() {
                return topInsetPx;
            }
        @Override
            public void setCurrentHeaderView(View header) {
                currentHeaderView = header;
            }
        });
        android.content.SharedPreferences appPrefs = getSharedPreferences("kaitube_prefs", MODE_PRIVATE);
        boolean hasExplicitTab = getIntent() != null && getIntent().hasExtra("open_tab");
        if (hasExplicitTab) {
            int initTab = getIntent().getIntExtra("open_tab", TAB_HOME);
            selectTab(initTab >= 0 && initTab <= 3 ? initTab : TAB_HOME);
        } else {
            boolean savedMusicMode = appPrefs.getBoolean("last_app_mode_music", false);
            lastMusicTab = 0;
            lastVideoTab = TAB_HOME;
            this.musicMode = savedMusicMode;
            int[] initIcons = savedMusicMode ? MUSIC_NAV_ICONS : NAV_ICONS;
            String[] initLabels = savedMusicMode ? MUSIC_NAV_LABELS : NAV_LABELS;
            for (int i = 0; i < 4; i++) {
                navIcons[i].setImageResource(initIcons[i]);
                navLabels[i].setText(initLabels[i]);
            }
            selectTab(TAB_HOME);
            }
        String initSearch = getIntent() != null ? getIntent().getStringExtra(EXTRA_SEARCH_QUERY) : null;
        if (initSearch != null && !initSearch.trim().isEmpty()) {
            openSearchOverlayWithQuery(initSearch.trim());
        }
        final Intent startIntent = getIntent();
        if (startIntent != null && startIntent.hasExtra(KaiTubeWidgetHelper.EXTRA_WIDGET_TARGET)) {
            root.post(new Runnable() {
                @Override
                public void run() {
                    handleWidgetIntent(startIntent);
                }
            });
        }
        mainHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                AppUpdateManager.checkOnStartup(MainActivity.this);
            }
        }, 2500L);
            }

        @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null) {
            if (intent.hasExtra(KaiTubeWidgetHelper.EXTRA_WIDGET_TARGET)) {
                handleWidgetIntent(intent);
                return;
            }
            String searchQuery = intent.getStringExtra(EXTRA_SEARCH_QUERY);
            if (searchQuery != null && !searchQuery.trim().isEmpty()) {
                openSearchOverlayWithQuery(searchQuery.trim());
                return;
            }
            int openTab = intent.getIntExtra("open_tab", -1);
            if (openTab >= 0 && openTab <= 3) {
                searchOverlayOpen = false;
                selectTab(openTab);
            }
            }
            }

    private void handleWidgetIntent(Intent intent) {
        if (intent == null) return;
        String target = intent.getStringExtra(KaiTubeWidgetHelper.EXTRA_WIDGET_TARGET);
        intent.removeExtra(KaiTubeWidgetHelper.EXTRA_WIDGET_TARGET);
        if (target == null || target.isEmpty()) return;
        if (KaiTubeWidgetHelper.TARGET_SEARCH.equals(target)) {
            openSearchOverlay();
            return;
        }
        if (KaiTubeWidgetHelper.TARGET_MOOD_PLAY.equals(target)) {
            final String moodQ = intent.getStringExtra(KaiTubeWidgetHelper.EXTRA_MOOD_QUERY);
            intent.removeExtra(KaiTubeWidgetHelper.EXTRA_MOOD_QUERY);
            setMusicMode(true);
            if (moodQ != null && !moodQ.trim().isEmpty()) {
                android.widget.Toast.makeText(this, "Starting mix…", android.widget.Toast.LENGTH_SHORT).show();
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            final MusicModels.SearchResults res = MusicInnerTubeClient.get(MainActivity.this)
                                    .searchFast(moodQ.trim(), MusicInnerTubeClient.FILTER_SONG);
                            if (res != null && !res.tracks.isEmpty()) {
                                runOnUiThread(new Runnable() {
                                    @Override
                                    public void run() {
                                        if (!isFinishing()) {
                                            MusicUiBuilder.playTrack(MainActivity.this, res.tracks.get(0), res.tracks, 0);
                                        }
                                    }
                                });
                            }
                        } catch (Throwable ignored) {}
                    }
                }).start();
            }
            return;
        }
        if (KaiTubeWidgetHelper.TARGET_SHUFFLE_ALL.equals(target)) {
            setMusicMode(true);
            java.util.List<MusicModels.Track> pool = new java.util.ArrayList<>();
            try {
                java.util.List<MusicModels.Track> liked = KaiTubeDb.get(this).getLikedSongs();
                if (liked != null) pool.addAll(liked);
                if (pool.size() < 5) {
                    java.util.List<MusicModels.Track> hist = KaiTubeDb.get(this).getMusicHistory(40);
                    if (hist != null) pool.addAll(hist);
                }
            } catch (Throwable ignored) {}
            if (!pool.isEmpty()) {
                java.util.Collections.shuffle(pool);
                MusicUiBuilder.playTrack(this, pool.get(0), pool, 0);
            } else {
                openSearchOverlay();
            }
            return;
        }
        if (KaiTubeWidgetHelper.TARGET_LIKED.equals(target)
                || KaiTubeWidgetHelper.TARGET_OFFLINE.equals(target)
                || KaiTubeWidgetHelper.TARGET_HISTORY.equals(target)) {
            setMusicMode(true);
            Intent colIntent = new Intent(this, MusicCollectionActivity.class);
            colIntent.putExtra(MusicCollectionActivity.EXTRA_LOCAL_MODE, target);
            MainActivity.openMusicCollection(this, colIntent);
            return;
        }
        if (KaiTubeWidgetHelper.TARGET_PLAY_TRACK.equals(target)) {
            String playId = intent.getStringExtra(KaiTubeWidgetHelper.EXTRA_WIDGET_VIDEO_ID);
            intent.removeExtra(KaiTubeWidgetHelper.EXTRA_WIDGET_VIDEO_ID);
            if (playId != null && !playId.isEmpty()) {
                setMusicMode(true);
                java.util.List<MusicModels.Track> hist = KaiTubeDb.get(this).getMusicHistory(25);
                MusicModels.Track found = null;
                int idx = 0;
                for (int i = 0; i < hist.size(); i++) {
                    MusicModels.Track t = hist.get(i);
                    if (t != null && playId.equals(t.videoId)) {
                        found = t;
                        idx = i;
                        break;
                    }
                }
                if (found != null) {
                    MusicUiBuilder.playTrack(this, found, hist, idx);
                }
            }
            return;
        }
        if (KaiTubeWidgetHelper.TARGET_RESUME.equals(target)) {
            setMusicMode(true);
            WidgetStateStore.Snapshot snap = WidgetStateStore.load(this);
            java.util.List<MusicModels.Track> hist = KaiTubeDb.get(this).getMusicHistory(25);
            MusicModels.Track chosen = null;
            int idx = 0;
            if (snap != null && snap.videoId != null && !snap.videoId.isEmpty()) {
                for (int i = 0; i < hist.size(); i++) {
                    MusicModels.Track t = hist.get(i);
                    if (t != null && snap.videoId.equals(t.videoId)) {
                        chosen = t;
                        idx = i;
                        break;
                    }
                }
                if (chosen == null) {
                    chosen = new MusicModels.Track();
                    chosen.videoId = snap.videoId;
                    chosen.title = snap.title != null ? snap.title : "";
                    chosen.artist = snap.artist != null ? snap.artist : "";
                    chosen.thumb = snap.thumbUrl != null ? snap.thumbUrl : "";
                    java.util.List<MusicModels.Track> q = new java.util.ArrayList<>();
                    q.add(chosen);
                    q.addAll(hist);
                    hist = q;
                    idx = 0;
                }
            } else if (!hist.isEmpty()) {
                chosen = hist.get(0);
                idx = 0;
            }
            if (chosen != null) {
                MusicUiBuilder.playTrack(this, chosen, hist, idx);
            }
        }
    }

    private void setMusicMode(boolean enableMusic) {
        if (this.musicMode == enableMusic) return;
        if (enableMusic) {
            lastVideoTab = activeTab;
        } else {
            lastMusicTab = activeTab;
            }
        this.musicMode = enableMusic;
        getSharedPreferences("kaitube_prefs", MODE_PRIVATE).edit()
                .putBoolean("last_app_mode_music", enableMusic)
                .putInt("last_music_tab", lastMusicTab)
                .putInt("last_video_tab", lastVideoTab)
                .apply();
        int[] icons = enableMusic ? MUSIC_NAV_ICONS : NAV_ICONS;
        String[] labels = enableMusic ? MUSIC_NAV_LABELS : NAV_LABELS;
            for (int i = 0; i < 4; i++) {
            navIcons[i].setImageResource(icons[i]);
            navLabels[i].setText(labels[i]);
            }
        selectTab(enableMusic ? lastMusicTab : lastVideoTab);
            }

    // ==================== SINGLE-ACTIVITY PANE STACK HOST ====================

    public boolean hasOpenPane() {
        return !paneStack.isEmpty();
    }

    public int currentMiniBottomGapDp() {
        return paneStack.isEmpty() ? 84 : 14;
    }

    public void pushPane(final AppPane pane) {
        if (pane == null || isFinishing() || isDestroyed() || paneHost == null) return;
        if (!paneStack.isEmpty()) {
            paneStack.get(paneStack.size() - 1).onPause();
        }
        View view = pane.onCreateView();
        if (view == null) return;
        view.setClickable(true);
        view.setFocusable(true);
        if (view.getBackground() == null) {
            view.setBackgroundColor(ThemeManager.bgColor(this));
        }
        pane.attachRootView(view);
        paneStack.add(pane);
        paneHost.setVisibility(View.VISIBLE);
        paneHost.addView(view, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        syncChromeForPaneStack();

        float slideW = root != null && root.getWidth() > 0 ? root.getWidth() * 0.14f : UiKit.dp(this, 48);
        view.setTranslationX(slideW);
        view.setAlpha(0f);
        view.animate()
                .translationX(0f)
                .alpha(1f)
                .setDuration(200L)
                .setInterpolator(new PathInterpolator(0.22f, 1f, 0.36f, 1f))
                .start();
        pane.onResume();
        refreshMiniPlayer();
    }

    public void popTopPane() {
        if (paneStack.isEmpty()) return;
        popPane(paneStack.get(paneStack.size() - 1));
    }

    public void popPane(final AppPane target) {
        int idx = paneStack.indexOf(target);
        if (idx < 0) return;
        final boolean wasTop = (idx == paneStack.size() - 1);
        paneStack.remove(idx);
        target.onPause();
        target.onDestroy();
        final View v = target.getRootView();
        if (v != null && paneHost != null) {
            if (wasTop) {
                float slideW = root != null && root.getWidth() > 0 ? root.getWidth() * 0.12f : UiKit.dp(this, 42);
                v.animate().cancel();
                v.animate()
                        .translationX(slideW)
                        .alpha(0f)
                        .setDuration(170L)
                        .setInterpolator(new PathInterpolator(0.4f, 0f, 1f, 1f))
                        .withEndAction(new Runnable() {
                            @Override
                            public void run() {
                                if (paneHost != null) {
                                    paneHost.removeView(v);
                                    if (paneStack.isEmpty()) paneHost.setVisibility(View.GONE);
                                }
                            }
                        })
                        .start();
            } else {
                paneHost.removeView(v);
                if (paneStack.isEmpty()) paneHost.setVisibility(View.GONE);
            }
        }
        syncChromeForPaneStack();
        if (!paneStack.isEmpty() && wasTop) {
            paneStack.get(paneStack.size() - 1).onResume();
        } else if (paneStack.isEmpty()) {
            // Check if SettingsPane changed theme/font/accent or taste preferences
            String sig = currentVisualSignature();
            if (!visualSignature.isEmpty() && !visualSignature.equals(sig)) {
                visualSignature = sig;
                recreate();
                return;
            }
            if (!musicMode) {
                refreshContinueWatchingRail(false);
                if (activeTab == TAB_LIBRARY && !searchOverlayOpen) {
                    selectTab(TAB_LIBRARY);
                }
            } else if (musicHub != null) {
                musicHub.refreshIfTasteDirty();
                if (activeTab == 3) {
                    selectTab(3);
                }
            }
        }
        refreshMiniPlayer();
    }

    public static void openHistory(Context ctx) {
        if (ctx == null) return;
        if (ctx instanceof MainActivity && !((MainActivity) ctx).isFinishing()) {
            MainActivity ma = (MainActivity) ctx;
            ma.pushPane(new HistoryPane(ma, null));
            return;
        }
        ctx.startActivity(new Intent(ctx, HistoryActivity.class));
        if (ctx instanceof Activity) AnimKit.transitionPush((Activity) ctx);
    }

    public static void openDownloads(Context ctx) {
        if (ctx == null) return;
        if (ctx instanceof MainActivity && !((MainActivity) ctx).isFinishing()) {
            MainActivity ma = (MainActivity) ctx;
            ma.pushPane(new DownloadsPane(ma, null));
            return;
        }
        ctx.startActivity(new Intent(ctx, DownloadsActivity.class));
        if (ctx instanceof Activity) AnimKit.transitionPush((Activity) ctx);
    }

    public static void openChannel(Context ctx, Intent args) {
        if (ctx == null || args == null) return;
        if (ctx instanceof MainActivity && !((MainActivity) ctx).isFinishing()) {
            MainActivity ma = (MainActivity) ctx;
            ma.pushPane(new ChannelPane(ma, args));
            return;
        }
        ctx.startActivity(args);
        if (ctx instanceof Activity) AnimKit.transitionPush((Activity) ctx);
    }

    public static void openPlaylist(Context ctx, Intent args) {
        if (ctx == null || args == null) return;
        if (ctx instanceof MainActivity && !((MainActivity) ctx).isFinishing()) {
            MainActivity ma = (MainActivity) ctx;
            ma.pushPane(new PlaylistPane(ma, args));
            return;
        }
        ctx.startActivity(args);
        if (ctx instanceof Activity) AnimKit.transitionPush((Activity) ctx);
    }

    public static void openMusicCollection(Context ctx, Intent args) {
        if (ctx == null || args == null) return;
        if (ctx instanceof MainActivity && !((MainActivity) ctx).isFinishing()) {
            MainActivity ma = (MainActivity) ctx;
            ma.pushPane(new MusicCollectionPane(ma, args));
            return;
        }
        ctx.startActivity(args);
        if (ctx instanceof Activity) AnimKit.transitionPush((Activity) ctx);
    }

    public static void openSettings(Context ctx) {
        if (ctx == null) return;
        if (ctx instanceof MainActivity && !((MainActivity) ctx).isFinishing()) {
            MainActivity ma = (MainActivity) ctx;
            ma.pushPane(new SettingsPane(ma, null));
            return;
        }
        ctx.startActivity(new Intent(ctx, SettingsActivity.class));
        if (ctx instanceof Activity) AnimKit.transitionPush((Activity) ctx);
    }

    public static void openMusicSettings(Context ctx) {
        if (ctx == null) return;
        if (ctx instanceof MainActivity && !((MainActivity) ctx).isFinishing()) {
            MainActivity ma = (MainActivity) ctx;
            ma.pushPane(new MusicSettingsPane(ma, null));
            return;
        }
        ctx.startActivity(new Intent(ctx, MusicSettingsActivity.class));
        if (ctx instanceof Activity) AnimKit.transitionPush((Activity) ctx);
    }

    private void syncChromeForPaneStack() {
        boolean hasPane = !paneStack.isEmpty();
        if (bottomNav != null) {
            bottomNav.setVisibility(hasPane ? View.GONE : View.VISIBLE);
        }
        int bottomGapPx = UiKit.dp(this, currentMiniBottomGapDp()) + bottomInsetPx;
        if (musicMiniBar != null) {
            FrameLayout.LayoutParams mmLp = (FrameLayout.LayoutParams) musicMiniBar.getLayoutParams();
            if (mmLp.bottomMargin != bottomGapPx) {
                mmLp.bottomMargin = bottomGapPx;
                musicMiniBar.setLayoutParams(mmLp);
            }
        }
        if (miniPlayerWrap != null && miniPlayerWrap.getVisibility() == View.VISIBLE) {
            snapMiniPlayer(true);
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == 7711 && resultCode == RESULT_OK && data != null) {
            java.util.ArrayList<String> matches = data.getStringArrayListExtra(
                    android.speech.RecognizerIntent.EXTRA_RESULTS);
            if (matches != null && !matches.isEmpty() && matches.get(0) != null && !matches.get(0).trim().isEmpty()) {
                setMusicMode(true);
                openSearchOverlayWithQuery(matches.get(0).trim());
                return;
            }
        }
        if (!paneStack.isEmpty()) {
            AppPane top = paneStack.get(paneStack.size() - 1);
            if (top.onActivityResult(requestCode, resultCode, data)) return;
        }
        super.onActivityResult(requestCode, resultCode, data);
    }

    @Override
    protected void onDestroy() {
        for (int i = paneStack.size() - 1; i >= 0; i--) {
            try {
                paneStack.get(i).onPause();
                paneStack.get(i).onDestroy();
            } catch (Throwable ignored) {}
        }
        paneStack.clear();
        super.onDestroy();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (!paneStack.isEmpty()) {
            AppPane top = paneStack.get(paneStack.size() - 1);
            if (!top.onBackPressed()) {
                popTopPane();
            }
            return;
        }
        if (searchOverlayOpen) {
            searchOverlayOpen = false;
            selectTab(activeTab);
            return;
        }
        if (musicMode) {
            if (activeTab != 0) {
                selectTab(0);
            } else {
                setMusicMode(false);
            }
            return;
        }
        super.onBackPressed();
    }

    private String currentVisualSignature() {
        return ThemeManager.getThemeMode(this) + "|" + ThemeManager.getAccentIndex(this)
                + "|" + ThemeManager.cardCornerDp(this) + "|" + ThemeManager.getAppFont(this);
            }

        @Override
    protected void onResume() {
        super.onResume();
        String sig = currentVisualSignature();
        if (!visualSignature.isEmpty() && !visualSignature.equals(sig)) {
            visualSignature = sig;
            recreate();
            return;
            }
        ThemeManager.styleWindow(this);
        root.setBackgroundColor(ThemeManager.bgColor(this));
        PlayerActivity.dismissPipIfActive();
                refreshMiniPlayer();
        if (!musicMode) {
            refreshContinueWatchingRail(false);
            if (activeTab == TAB_LIBRARY && !searchOverlayOpen) {
                selectTab(TAB_LIBRARY);
            }
        } else if (musicHub != null) {
            musicHub.refreshIfTasteDirty();
            }
        miniDockLeft = MiniPlayerHost.sharedDockLeft;
        miniDockTop = MiniPlayerHost.sharedDockTop;
        if (MiniPlayerHost.sharedMiniWidth > 0) miniCurrentWidth = MiniPlayerHost.sharedMiniWidth;
        PlayerEngine.get(this).setTrackPreparingListener(mainTrackPreparingListener);
        if (!paneStack.isEmpty()) {
            paneStack.get(paneStack.size() - 1).onResume();
        }
        mainHandler.removeCallbacks(miniPlayerTicker);
        mainHandler.postDelayed(miniPlayerTicker, 600);
    }

    private final PlayerEngine.TrackPreparingListener mainTrackPreparingListener = new PlayerEngine.TrackPreparingListener() {
        @Override
        public void onTrackPreparing(final KaiTubeModels.VideoItem upcoming) {
            mainHandler.post(new Runnable() {
                @Override
                public void run() {
                    if (isFinishing()) return;
                    if (upcoming != null && musicMiniBar != null && PlayerEngine.get(MainActivity.this).isMusicSession()) {
                        musicMiniBar.setVisibility(View.VISIBLE);
                        musicMiniTitle.setText(upcoming.title != null ? upcoming.title : "");
                        musicMiniArtist.setText(upcoming.channelName != null ? upcoming.channelName : "YouTube Music");
                        if (upcoming.thumbnailUrl != null && !upcoming.thumbnailUrl.isEmpty()) {
                            lastMusicMiniId = upcoming.id;
                            ImageLoader.load(musicMiniArt, upcoming.thumbnailUrl);
                        }
                    }
                    refreshMiniPlayer();
                }
            });
        }
    };

    @Override
    protected void onStop() {
        super.onStop();
        if (!isChangingConfigurations() && ThemeManager.isLauncherIconOutOfSync(this)) {
            ThemeManager.syncLauncherIcon(getApplicationContext());
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (!paneStack.isEmpty()) {
            paneStack.get(paneStack.size() - 1).onPause();
        }
        mainHandler.removeCallbacks(miniPlayerTicker);
        PlayerEngine.get(this).clearTrackPreparingListener(mainTrackPreparingListener);
        if (miniTextureView != null) {
            PlayerEngine.get(this).detachSurface(miniTextureView);
        }
    }

    private void setupInsets() {
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
        @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                int newTop;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Insets bars = insets.getInsets(
                            WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                    newTop = Math.max(UiKit.statusBarHeight(MainActivity.this), bars.top);
                    bottomInsetPx = bars.bottom;
        } else {
    @SuppressWarnings("deprecation")
                    int t = insets.getSystemWindowInsetTop();
    @SuppressWarnings("deprecation")
                    int b = insets.getSystemWindowInsetBottom();
                    newTop = Math.max(UiKit.statusBarHeight(MainActivity.this), t);
                    bottomInsetPx = b;
            }
                topInsetPx = newTop;
                if (currentHeaderView != null) {
                    currentHeaderView.setPadding(
                            currentHeaderView.getPaddingLeft(),
                            topInsetPx + UiKit.dp(MainActivity.this, 8),
                            currentHeaderView.getPaddingRight(),
                            currentHeaderView.getPaddingBottom());
            }

                FrameLayout.LayoutParams navLp = (FrameLayout.LayoutParams) bottomNav.getLayoutParams();
                navLp.bottomMargin = UiKit.dp(MainActivity.this, 12) + bottomInsetPx;
                bottomNav.setLayoutParams(navLp);
                if (musicMiniBar != null) {
                    FrameLayout.LayoutParams mmLp = (FrameLayout.LayoutParams) musicMiniBar.getLayoutParams();
                    mmLp.bottomMargin = UiKit.dp(MainActivity.this, currentMiniBottomGapDp()) + bottomInsetPx;
                    musicMiniBar.setLayoutParams(mmLp);
            }

                if (miniPlayerWrap != null && miniPlayerWrap.getVisibility() == View.VISIBLE) {
                    snapMiniPlayer(false);
            }
                return insets;
            }
        });
        root.requestApplyInsets();
            }

    private void buildMiniPlayerBar() {
        miniPlayerWrap = new FrameLayout(this);
        miniPlayerWrap.setBackgroundColor(ThemeManager.miniPlayerBg(this));
        miniPlayerWrap.setElevation(UiKit.dp(this, 16));
        miniPlayerWrap.setClipToOutline(true);
        miniPlayerWrap.setOutlineProvider(new ViewOutlineProvider() {
        @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), UiKit.dp(MainActivity.this, 14));
            }
        });
        miniPlayerWrap.setVisibility(View.GONE);

        // Background thumbnail fallback (visible in audio-only or before first frame)
        miniThumb = new ImageView(this);
        miniThumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        miniPlayerWrap.addView(miniThumb, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // Live video TextureView
        miniTextureView = new TextureView(this);
        miniPlayerWrap.addView(miniTextureView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // Subtle glass border ring around floating player
        View borderOverlay = new View(this);
        borderOverlay.setBackground(UiKit.roundedRect(0x00000000, UiKit.dp(this, 14), UiKit.dp(this, 1), 0x33FFFFFF));
        miniPlayerWrap.addView(borderOverlay, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // Top-left translucent circular Play/Pause button
        miniPlayBtn = new ImageView(this);
        miniPlayBtn.setImageResource(R.drawable.ic_pause);
        miniPlayBtn.setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);
        miniPlayBtn.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        int btnPad = UiKit.dp(this, 7);
        miniPlayBtn.setPadding(btnPad, btnPad, btnPad, btnPad);
        miniPlayBtn.setBackground(UiKit.roundedRect(0x88000000, UiKit.dp(this, 17), 0, 0));
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(UiKit.dp(this, 34), UiKit.dp(this, 34));
        plp.gravity = Gravity.TOP | Gravity.START;
        plp.setMargins(UiKit.dp(this, 8), UiKit.dp(this, 8), 0, 0);
        miniPlayBtn.setOnClickListener(new View.OnClickListener() {
        @Override
            public void onClick(View v) {
                PlayerEngine.get(MainActivity.this).togglePlayPause();
                refreshMiniPlayer();
            }
        });
        AnimKit.applyPressScale(miniPlayBtn);
        miniPlayerWrap.addView(miniPlayBtn, plp);

        // Top-right translucent circular Close (X) button
        ImageView closeBtn = new ImageView(this);
        closeBtn.setImageResource(R.drawable.ic_close);
        closeBtn.setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);
        closeBtn.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        closeBtn.setPadding(btnPad, btnPad, btnPad, btnPad);
        closeBtn.setBackground(UiKit.roundedRect(0x88000000, UiKit.dp(this, 17), 0, 0));
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(UiKit.dp(this, 34), UiKit.dp(this, 34));
        clp.gravity = Gravity.TOP | Gravity.END;
        clp.setMargins(0, UiKit.dp(this, 8), UiKit.dp(this, 8), 0);
        closeBtn.setOnClickListener(new View.OnClickListener() {
        @Override
            public void onClick(View v) {
        if (miniTextureView != null) {
                    PlayerEngine.get(MainActivity.this).detachSurface(miniTextureView);
            }
                PlayerEngine.get(MainActivity.this).stopAndClear();
                miniPlayerWrap.animate()
                        .alpha(0f).scaleX(0.85f).scaleY(0.85f)
                        .setDuration(160)
                        .withEndAction(new Runnable() {
        @Override
        public void run() {
        miniPlayerWrap.setVisibility(View.GONE);
                                miniPlayerWrap.setAlpha(1f);
                                miniPlayerWrap.setScaleX(1f);
                                miniPlayerWrap.setScaleY(1f);
                                miniPositioned = false;
            }
                        }).start();
            }
        });
        AnimKit.applyPressScale(closeBtn);
        miniPlayerWrap.addView(closeBtn, clp);

        // Live 2.5dp red progress bar along bottom edge
        FrameLayout progTrack = new FrameLayout(this);
        progTrack.setBackgroundColor(0x33FFFFFF);
        FrameLayout.LayoutParams ptlp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, UiKit.dp(this, 2.5f));
        ptlp.gravity = Gravity.BOTTOM;
        miniProgFill = new View(this);
        miniProgFill.setBackgroundColor(ThemeManager.accent(this));
        progTrack.addView(miniProgFill, new FrameLayout.LayoutParams(0, FrameLayout.LayoutParams.MATCH_PARENT));
        miniPlayerWrap.addView(progTrack, ptlp);

        // 1-finger free drag (4-corner snap) + 2-finger pinch-to-maximize/minimize + single tap to open full player
        final int touchSlop = ViewConfiguration.get(this).getScaledTouchSlop();
        final boolean[] isPinching = {false};
        final float[] pinchAccum = {1f};
        final ScaleGestureDetector scaleDetector = new ScaleGestureDetector(this,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
        @Override
                    public boolean onScaleBegin(ScaleGestureDetector detector) {
                        isPinching[0] = true;
                        if (miniCurrentWidth <= 0) {
                            miniCurrentWidth = miniPlayerWrap.getWidth();
            }
                        return true;
            }

        @Override
                    public boolean onScale(ScaleGestureDetector detector) {
                        int parentW = root.getWidth() > 0 ? root.getWidth() : getResources().getDisplayMetrics().widthPixels;
                        int parentH = root.getHeight() > 0 ? root.getHeight() : getResources().getDisplayMetrics().heightPixels;
                        int marginX = UiKit.dp(MainActivity.this, 8);
                        int minW = (int) (parentW * 0.44f);
                        int maxW = Math.max(minW, parentW - marginX * 2);

                        int oldW = miniPlayerWrap.getLayoutParams().width;
                        int oldH = miniPlayerWrap.getLayoutParams().height;
                        int newW = Math.max(minW, Math.min(maxW, Math.round(oldW * detector.getScaleFactor())));
                        int newH = Math.round(newW * 9f / 16f);

                        if (newW != oldW) {
                            miniCurrentWidth = newW;
                            MiniPlayerHost.sharedMiniWidth = newW;
                            float cx = miniPlayerWrap.getTranslationX() + oldW * 0.5f;
                            float cy = miniPlayerWrap.getTranslationY() + oldH * 0.5f;

                            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) miniPlayerWrap.getLayoutParams();
                            lp.width = newW;
                            lp.height = newH;
                            miniPlayerWrap.setLayoutParams(lp);

                            float minX = marginX;
                            float maxX = Math.max(minX, parentW - newW - marginX);
                            float minY = topInsetPx + UiKit.dp(MainActivity.this, 8);
                            float maxY = Math.max(minY, parentH - newH - UiKit.dp(MainActivity.this, currentMiniBottomGapDp()) - bottomInsetPx);
                            float nx = Math.max(minX, Math.min(maxX, cx - newW * 0.5f));
                            float ny = Math.max(minY, Math.min(maxY, cy - newH * 0.5f));
                            miniPlayerWrap.setTranslationX(nx);
                            miniPlayerWrap.setTranslationY(ny);
            }
                        return true;
            }

        @Override
                    public void onScaleEnd(ScaleGestureDetector detector) {
                        int parentW = root.getWidth() > 0 ? root.getWidth() : getResources().getDisplayMetrics().widthPixels;
                        int parentH = root.getHeight() > 0 ? root.getHeight() : getResources().getDisplayMetrics().heightPixels;
                        float cx = miniPlayerWrap.getTranslationX() + miniPlayerWrap.getWidth() * 0.5f;
                        float cy = miniPlayerWrap.getTranslationY() + miniPlayerWrap.getHeight() * 0.5f;
                        miniDockLeft = cx < parentW * 0.5f;
                        miniDockTop = cy < parentH * 0.5f;
                        MiniPlayerHost.sharedDockLeft = miniDockLeft;
                        MiniPlayerHost.sharedDockTop = miniDockTop;
                        snapMiniPlayer(true);
            }
        });

        final float[] downRaw = {0f, 0f};
        final float[] startTrans = {0f, 0f};
        final boolean[] dragging = {false};

        miniPlayerWrap.setOnTouchListener(new View.OnTouchListener() {
        @Override
            public boolean onTouch(View v, MotionEvent event) {
                scaleDetector.onTouchEvent(event);
                int action = event.getActionMasked();
                if (event.getPointerCount() >= 2) {
                        isPinching[0] = true;
                    dragging[0] = false;
                        return true;
            }
                if (action == MotionEvent.ACTION_DOWN) {
                    isPinching[0] = false;
                    dragging[0] = false;
                    downRaw[0] = event.getRawX();
                    downRaw[1] = event.getRawY();
                    startTrans[0] = v.getTranslationX();
                    startTrans[1] = v.getTranslationY();
                        return true;
                } else if (action == MotionEvent.ACTION_MOVE) {
                    if (isPinching[0]) return true;
                    float dx = event.getRawX() - downRaw[0];
                    float dy = event.getRawY() - downRaw[1];
                    if (!dragging[0] && (Math.abs(dx) > touchSlop || Math.abs(dy) > touchSlop)) {
                        dragging[0] = true;
            }
                    if (dragging[0]) {
                        int parentW = root.getWidth() > 0 ? root.getWidth() : getResources().getDisplayMetrics().widthPixels;
                        int parentH = root.getHeight() > 0 ? root.getHeight() : getResources().getDisplayMetrics().heightPixels;
                        float minX = UiKit.dp(MainActivity.this, 8);
                        float maxX = Math.max(minX, parentW - v.getWidth() - UiKit.dp(MainActivity.this, 8));
                            float minY = topInsetPx + UiKit.dp(MainActivity.this, 8);
                        float maxY = Math.max(minY, parentH - v.getHeight() - UiKit.dp(MainActivity.this, currentMiniBottomGapDp()) - bottomInsetPx);
                        float nx = Math.max(minX, Math.min(maxX, startTrans[0] + dx));
                        float ny = Math.max(minY, Math.min(maxY, startTrans[1] + dy));
                        v.setTranslationX(nx);
                        v.setTranslationY(ny);
            }
                        return true;
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    if (dragging[0] && !isPinching[0]) {
                        int parentW = root.getWidth() > 0 ? root.getWidth() : getResources().getDisplayMetrics().widthPixels;
                        int parentH = root.getHeight() > 0 ? root.getHeight() : getResources().getDisplayMetrics().heightPixels;
                        float dyTotal = event.getRawY() - downRaw[1];
                        float botLimit = parentH - v.getHeight() - UiKit.dp(MainActivity.this, currentMiniBottomGapDp()) - bottomInsetPx;
                        if (dyTotal > UiKit.dp(MainActivity.this, 95) && v.getTranslationY() >= botLimit - UiKit.dp(MainActivity.this, 10)) {
        if (miniTextureView != null) {
                    PlayerEngine.get(MainActivity.this).detachSurface(miniTextureView);
            }
                PlayerEngine.get(MainActivity.this).stopAndClear();
                            v.animate().translationY(parentH + UiKit.dp(MainActivity.this, 40)).alpha(0f).setDuration(180)
                        .withEndAction(new Runnable() {
        @Override
        public void run() {
        miniPlayerWrap.setVisibility(View.GONE);
                                miniPlayerWrap.setAlpha(1f);
                                miniPositioned = false;
            }
                        }).start();
        } else {
                            float cx = v.getTranslationX() + v.getWidth() * 0.5f;
                            float cy = v.getTranslationY() + v.getHeight() * 0.5f;
                        miniDockLeft = cx < parentW * 0.5f;
                        miniDockTop = cy < parentH * 0.5f;
                        MiniPlayerHost.sharedDockLeft = miniDockLeft;
                        MiniPlayerHost.sharedDockTop = miniDockTop;
                        snapMiniPlayer(true);
            }
                    } else if (!isPinching[0] && action == MotionEvent.ACTION_UP) {
                        KaiTubeModels.VideoItem cur = PlayerEngine.get(MainActivity.this).getCurrentVideo();
                        if (cur != null) {
                            VideoCardBuilder.openPlayer(MainActivity.this, cur);
            }
            }
                    dragging[0] = false;
                    isPinching[0] = false;
                        return true;
            }
                        return true;
            }
        });

        int screenW = getResources().getDisplayMetrics().widthPixels;
        int initW = (int) (screenW * 0.48f);
        int initH = (int) (initW * 9f / 16f);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(initW, initH);
        lp.gravity = Gravity.TOP | Gravity.START;
        root.addView(miniPlayerWrap, lp);
            }

    private void snapMiniPlayer(boolean animate) {
        if (miniPlayerWrap == null) return;
                        int parentW = root.getWidth() > 0 ? root.getWidth() : getResources().getDisplayMetrics().widthPixels;
                        int parentH = root.getHeight() > 0 ? root.getHeight() : getResources().getDisplayMetrics().heightPixels;
                            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) miniPlayerWrap.getLayoutParams();
        int w = lp.width > 0 ? lp.width : miniPlayerWrap.getWidth();
        int h = lp.height > 0 ? lp.height : miniPlayerWrap.getHeight();
        int marginX = UiKit.dp(this, 8);
        float topY = topInsetPx + UiKit.dp(this, 10);
        float botY = Math.max(topY, parentH - h - UiKit.dp(this, currentMiniBottomGapDp()) - bottomInsetPx);
        boolean isNearFull = w >= (parentW - UiKit.dp(this, 32));
        float targetX = isNearFull ? marginX : (miniDockLeft ? marginX : Math.max(marginX, parentW - w - marginX));
        float targetY = miniDockTop ? topY : botY;
        if (animate) {
                miniPlayerWrap.animate()
                    .translationX(targetX)
                    .translationY(targetY)
                    .setDuration(240)
                    .setInterpolator(new PathInterpolator(0.22f, 1f, 0.36f, 1f))
                    .start();
        } else {
            miniPlayerWrap.setTranslationX(targetX);
            miniPlayerWrap.setTranslationY(targetY);
            }
            }

    private void buildMusicMiniBar() {
        final int radius = UiKit.dp(this, 14);
        musicMiniBar = new FrameLayout(this);
        musicMiniBar.setBackground(UiKit.roundedRect(
                ThemeManager.navBgColor(this), radius, 1, ThemeManager.lineColor(this)));
        musicMiniBar.setElevation(UiKit.dp(this, 14));
        musicMiniBar.setClipToOutline(true);
        musicMiniBar.setOutlineProvider(new ViewOutlineProvider() {
        @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
            }
        });
        musicMiniBar.setVisibility(View.GONE);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 6), UiKit.dp(this, 8), UiKit.dp(this, 8));

        final int artRad = UiKit.dp(this, 8);
        musicMiniArt = new ImageView(this);
        musicMiniArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
        musicMiniArt.setBackgroundColor(ThemeManager.surfaceColor(this));
        musicMiniArt.setClipToOutline(true);
        musicMiniArt.setOutlineProvider(new ViewOutlineProvider() {
        @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), artRad);
            }
        });
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(UiKit.dp(this, 42), UiKit.dp(this, 42));
        alp.setMarginEnd(UiKit.dp(this, 11));
        row.addView(musicMiniArt, alp);

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        musicMiniTitle = UiKit.label(this, "", 13.5f, ThemeManager.textPrimary(this), UiKit.fontSemiBold(this));
        musicMiniTitle.setSingleLine(true);
        musicMiniTitle.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(musicMiniTitle);

        musicMiniArtist = UiKit.label(this, "", 11.5f, ThemeManager.textMuted(this), UiKit.fontRegular(this));
        musicMiniArtist.setSingleLine(true);
        musicMiniArtist.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(musicMiniArtist);
        row.addView(info);

        ImageView prevBtn = UiKit.iconButton(this, R.drawable.ic_skip_prev, 19, 34,
                ThemeManager.textPrimary(this), new Runnable() {
        @Override
        public void run() {
                        PlayerEngine.get(MainActivity.this).playPrevious();
                refreshMiniPlayer();
            }
        });
        row.addView(prevBtn);

        musicMiniPlayBtn = UiKit.iconButton(this, R.drawable.ic_pause, 20, 36,
                ThemeManager.textPrimary(this), new Runnable() {
        @Override
        public void run() {
                PlayerEngine.get(MainActivity.this).togglePlayPause();
                refreshMiniPlayer();
            }
        });
        row.addView(musicMiniPlayBtn);

        ImageView nextBtn = UiKit.iconButton(this, R.drawable.ic_skip_next, 19, 34,
                ThemeManager.textPrimary(this), new Runnable() {
        @Override
        public void run() {
                        PlayerEngine.get(MainActivity.this).playNextInQueue();
                refreshMiniPlayer();
            }
        });
        row.addView(nextBtn);

        ImageView closeBtn = UiKit.iconButton(this, R.drawable.ic_close, 16, 32,
                ThemeManager.textMuted(this), new Runnable() {
        @Override
        public void run() {
                AnimKit.animateMiniBarDismiss(musicMiniBar, new Runnable() {
                    @Override
                    public void run() {
                        PlayerEngine.get(MainActivity.this).stopAndClear();
                    }
                });
            }
        });
        row.addView(closeBtn);

        musicMiniBar.addView(row, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // Thin 2dp bottom progress bar
        FrameLayout progBg = new FrameLayout(this);
        progBg.setBackgroundColor(ThemeManager.isLight(this) ? 0x1A000000 : 0x22FFFFFF);
        musicMiniProgFill = new View(this);
        musicMiniProgFill.setBackgroundColor(ThemeManager.accent(this));
        progBg.addView(musicMiniProgFill, new FrameLayout.LayoutParams(0, FrameLayout.LayoutParams.MATCH_PARENT));
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, UiKit.dp(this, 2));
        plp.gravity = Gravity.BOTTOM;
        musicMiniBar.addView(progBg, plp);

        // Flow-style elastic mini bar gestures: horizontal drag-to-skip, swipe-up to open, swipe-down to dismiss
        final float[] touchDownX = new float[1];
        final float[] touchDownY = new float[1];
        final boolean[] dragging = new boolean[1];
        final int[] dragAxis = new int[1]; // 0=none, 1=horiz, 2=vert
        final float touchSlop = UiKit.dp(MainActivity.this, 10);
        final float horizThresh = UiKit.dp(MainActivity.this, 54);
        final float vertDismissThresh = UiKit.dp(MainActivity.this, 42);
        final float vertExpandThresh = UiKit.dp(MainActivity.this, 38);
        musicMiniBar.setOnTouchListener(new View.OnTouchListener() {
        @Override
            public boolean onTouch(View v, MotionEvent ev) {
                int a = ev.getActionMasked();
                if (a == MotionEvent.ACTION_DOWN) {
                    touchDownX[0] = ev.getRawX();
                    touchDownY[0] = ev.getRawY();
                    dragging[0] = false;
                    dragAxis[0] = 0;
                    v.animate().cancel();
                } else if (a == MotionEvent.ACTION_MOVE) {
                    float dx = ev.getRawX() - touchDownX[0];
                    float dy = ev.getRawY() - touchDownY[0];
                    if (dragAxis[0] == 0 && (Math.abs(dx) > touchSlop || Math.abs(dy) > touchSlop)) {
                        dragAxis[0] = Math.abs(dx) >= Math.abs(dy) ? 1 : 2;
                        dragging[0] = true;
                    }
                    if (dragAxis[0] == 1) {
                        v.setTranslationX(dx * 0.45f);
                        return true;
                    } else if (dragAxis[0] == 2) {
                        if (dy > 0f) {
                            float barH = v.getHeight() > 0 ? v.getHeight() : UiKit.dp(MainActivity.this, 58);
                            v.setTranslationY(dy * 0.65f);
                            float frac = Math.min(1f, dy / (barH * 1.4f));
                            v.setAlpha(1f - frac * 0.6f);
                            v.setScaleX(1f - frac * 0.04f);
                            v.setScaleY(1f - frac * 0.04f);
                        } else {
                            v.setTranslationY(dy * 0.35f);
                        }
                        return true;
                    }
                } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                    float dx = ev.getRawX() - touchDownX[0];
                    float dy = ev.getRawY() - touchDownY[0];
                    if (dragging[0]) {
                        if (a == MotionEvent.ACTION_UP && dragAxis[0] == 1 && Math.abs(dx) > horizThresh) {
                            if (dx < 0) PlayerEngine.get(MainActivity.this).playNextInQueue();
                            else PlayerEngine.get(MainActivity.this).playPrevious();
                            refreshMiniPlayer();
                        } else if (a == MotionEvent.ACTION_UP && dragAxis[0] == 2 && dy > vertDismissThresh) {
                            AnimKit.animateMiniBarDismiss(v, new Runnable() {
                                @Override
                                public void run() {
                                    PlayerEngine.get(MainActivity.this).stopAndClear();
                                }
                            });
                            dragging[0] = false;
                            return true;
                        } else if (a == MotionEvent.ACTION_UP && dragAxis[0] == 2 && dy < -vertExpandThresh) {
                            v.animate().translationX(0f).translationY(0f).scaleX(1f).scaleY(1f).alpha(1f).setDuration(140L).start();
                            Intent i = new Intent(MainActivity.this, MusicPlayerActivity.class);
                            i.putExtra(MusicPlayerActivity.EXTRA_RESUME_CURRENT, true);
                            startActivity(i);
                            AnimKit.transitionMusicPlayerOpen(MainActivity.this);
                            dragging[0] = false;
                            return true;
                        }
                        v.animate()
                                .translationX(0f)
                                .translationY(0f)
                                .scaleX(1f)
                                .scaleY(1f)
                                .alpha(1f)
                                .setDuration(220L)
                                .setInterpolator(new PathInterpolator(0.34f, 1.40f, 0.64f, 1.0f))
                                .start();
                        dragging[0] = false;
                        return true;
                    }
                }
                return false;
            }
        });
        musicMiniBar.setOnClickListener(new View.OnClickListener() {
        @Override
            public void onClick(View v) {
                Intent i = new Intent(MainActivity.this, MusicPlayerActivity.class);
                i.putExtra(MusicPlayerActivity.EXTRA_RESUME_CURRENT, true);
                startActivity(i);
                AnimKit.transitionMusicPlayerOpen(MainActivity.this);
            }
        });

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, UiKit.dp(this, 58));
        lp.gravity = Gravity.BOTTOM;
        lp.setMargins(UiKit.dp(this, 14), 0, UiKit.dp(this, 14), UiKit.dp(this, 84));
        root.addView(musicMiniBar, lp);
            }

    private void refreshMiniPlayer() {
        PlayerEngine engine = PlayerEngine.get(this);
        KaiTubeModels.VideoItem cur = engine.getCurrentVideo();
        if (cur == null) {
        miniPlayerWrap.setVisibility(View.GONE);
            if (musicMiniBar != null) musicMiniBar.setVisibility(View.GONE);
                                miniPositioned = false;
            return;
            }
        if (engine.isMusicSession() && musicMiniBar != null) {
            if (miniTextureView != null) engine.detachSurface(miniTextureView);
        miniPlayerWrap.setVisibility(View.GONE);
            if (musicMiniBar.getVisibility() != View.VISIBLE) {
                AnimKit.animateMiniBarShow(musicMiniBar);
            }
            musicMiniTitle.setText(cur.title != null ? cur.title : "");
            musicMiniArtist.setText(cur.channelName != null ? cur.channelName : "YouTube Music");
            boolean isPlayingNow = engine.isPlaying();
            musicMiniPlayBtn.setImageResource(isPlayingNow ? R.drawable.ic_pause : R.drawable.ic_play);
            if (cur.thumbnailUrl != null && !cur.thumbnailUrl.isEmpty() && !cur.id.equals(lastMusicMiniId)) {
                lastMusicMiniId = cur.id;
                ImageLoader.load(musicMiniArt, cur.thumbnailUrl);
            }
            long dur = engine.getDurationMs();
            long pos = engine.getPositionMs();
            int w = musicMiniBar.getWidth();
            if (dur > 0 && w > 0) {
                int fillW = (int) ((w * Math.min(pos, dur)) / dur);
                musicMiniProgFill.setLayoutParams(new FrameLayout.LayoutParams(
                        fillW, FrameLayout.LayoutParams.MATCH_PARENT));
            }
            return;
            }
            if (musicMiniBar != null) musicMiniBar.setVisibility(View.GONE);
        boolean wasHidden = miniPlayerWrap.getVisibility() != View.VISIBLE;
        miniPlayerWrap.setVisibility(View.VISIBLE);
        if (miniTextureView != null && !engine.isAudioOnlyMode()) {
            engine.attachSurface(miniTextureView);
            }
        if (cur.thumbnailUrl != null && !cur.thumbnailUrl.isEmpty() && !cur.id.equals(lastMiniVideoId)) {
            lastMiniVideoId = cur.id;
            ImageLoader.load(miniThumb, cur.thumbnailUrl);
            }
        miniPlayBtn.setImageResource(engine.isPlaying() ? R.drawable.ic_pause : R.drawable.ic_play);
        if (wasHidden || !miniPositioned) {
            miniPositioned = true;
            miniPlayerWrap.post(new Runnable() {
        @Override
        public void run() {
                    snapMiniPlayer(false);
            }
        });
            miniPlayerWrap.setAlpha(0f);
            miniPlayerWrap.setScaleX(0.88f);
            miniPlayerWrap.setScaleY(0.88f);
                miniPlayerWrap.animate()
                    .alpha(1f).scaleX(1f).scaleY(1f)
                    .setDuration(220)
                    .setInterpolator(new PathInterpolator(0.22f, 1f, 0.36f, 1f))
                    .start();
            }
            long dur = engine.getDurationMs();
            long pos = engine.getPositionMs();
        int width = miniPlayerWrap.getWidth();
        if (dur > 0 && width > 0) {
            int w = (int) ((width * Math.min(pos, dur)) / dur);
            miniProgFill.setLayoutParams(new FrameLayout.LayoutParams(w, FrameLayout.LayoutParams.MATCH_PARENT));
            }
            }

    private void buildBottomNav() {
        bottomNav = new LinearLayout(this);
        bottomNav.setOrientation(LinearLayout.HORIZONTAL);
        bottomNav.setGravity(Gravity.CENTER_VERTICAL);
        bottomNav.setBackground(UiKit.roundedRect(
                ThemeManager.navBgColor(this), UiKit.dp(this, 22), 1, ThemeManager.lineColor(this)));
        bottomNav.setElevation(UiKit.dp(this, 12));
        bottomNav.setPadding(UiKit.dp(this, 6), 0, UiKit.dp(this, 6), 0);

            for (int i = 0; i < 4; i++) {
            final int idx = i;
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            item.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));

            ImageView iv = UiKit.iconView(this, NAV_ICONS[i], 21, ThemeManager.textMuted(this));
            TextView tv = UiKit.label(this, NAV_LABELS[i], 10f,
                    ThemeManager.textMuted(this), UiKit.fontMedium(this));
            tv.setSingleLine(true);
            tv.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            tlp.topMargin = UiKit.dp(this, 4);

            View dot = new View(this);
            dot.setBackground(UiKit.roundedRect(ThemeManager.accent(this), UiKit.dp(this, 2), 0, 0));
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(UiKit.dp(this, 14), UiKit.dp(this, 2.5f));
            dlp.topMargin = UiKit.dp(this, 3);
            dot.setVisibility(View.INVISIBLE);

            item.addView(iv);
            item.addView(tv, tlp);
            item.addView(dot, dlp);
            item.setOnClickListener(new View.OnClickListener() {
        @Override
            public void onClick(View v) {
                    selectTab(idx);
            }
        });

            navIcons[i] = iv;
            navLabels[i] = tv;
            navDots[i] = dot;
            bottomNav.addView(item);
            }

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, UiKit.dp(this, 64));
        lp.gravity = Gravity.BOTTOM;
        lp.setMargins(UiKit.dp(this, 14), 0, UiKit.dp(this, 14), UiKit.dp(this, 12));
        root.addView(bottomNav, lp);
            }

    private void selectTab(int tab) {
                searchOverlayOpen = false;
        activeTab = tab;
        if (musicMode) lastMusicTab = tab; else lastVideoTab = tab;
        getSharedPreferences("kaitube_prefs", MODE_PRIVATE).edit()
                .putBoolean("last_app_mode_music", musicMode)
                .putInt(musicMode ? "last_music_tab" : "last_video_tab", tab)
                .apply();
        int activeColor = ThemeManager.textPrimary(this);
        int mutedColor = ThemeManager.textMuted(this);
            for (int i = 0; i < 4; i++) {
            boolean on = (i == tab);
            navIcons[i].setColorFilter(on ? ThemeManager.accent(this) : mutedColor, PorterDuff.Mode.SRC_IN);
            navLabels[i].setTextColor(on ? activeColor : mutedColor);
            navLabels[i].setTypeface(on ? UiKit.fontSemiBold(this) : UiKit.fontMedium(this));
            navDots[i].setVisibility(on ? View.VISIBLE : View.INVISIBLE);
            }
        AnimKit.animateNavPop(navIcons[tab], navDots[tab]);
        contentHost.removeAllViews();
        View tabView;
        if (musicMode && musicHub != null) {
            if (tab == 0) {
                tabView = musicHub.buildHomeView();
            } else if (tab == 1) {
                tabView = musicHub.buildExploreView();
            } else if (tab == 2) {
                tabView = musicHub.buildSearchView();
        } else {
                tabView = musicHub.buildLibraryView();
            }
        } else if (tab == TAB_HOME) {
            tabView = buildHomeView();
        } else if (tab == TAB_SUBS) {
            tabView = buildSubsView();
        } else if (tab == TAB_DOWNLOADS) {
            tabView = buildDownloadsTabView();
        } else {
            tabView = buildLibraryView();
            }
        contentHost.addView(tabView);
        AnimKit.animateTabEnter(tabView);
            }

    // ==================== TAB 1: HOME (INFINITE SCROLL + NON-LIVE VOD FEED) ====================

    private View buildHomeView() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);

        // Exact 54dp KaiTube App Bar
        LinearLayout appBar = new LinearLayout(this);
        appBar.setOrientation(LinearLayout.HORIZONTAL);
        appBar.setGravity(Gravity.CENTER_VERTICAL);
        appBar.setPadding(UiKit.dp(this, 14), topInsetPx + UiKit.dp(this, 8),
                UiKit.dp(this, 8), UiKit.dp(this, 8));
        currentHeaderView = appBar;

        appBar.addView(UiKit.brandWordmark(this));

        if (ThemeManager.isIncognito(this)) {
            LinearLayout incogPill = UiKit.actionPill(this, R.drawable.ic_shield, "Incognito", false, null);
            incogPill.setBackground(UiKit.roundedRect(0x288B5CF6, UiKit.dp(this, 14), 1, 0x528B5CF6));
            LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, UiKit.dp(this, 26));
            ip.setMarginStart(UiKit.dp(this, 8));
            appBar.addView(incogPill, ip);
            }

        View spacer = new View(this);
        spacer.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
        appBar.addView(spacer);

        LinearLayout modePill = MusicHubController.buildModeSwitchPill(this, false, new Runnable() {
        @Override
        public void run() {
                setMusicMode(true);
            }
        });
        LinearLayout.LayoutParams mplp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        mplp.setMarginEnd(UiKit.dp(this, 4));
        appBar.addView(modePill, mplp);

        appBar.addView(UiKit.iconButton(this, R.drawable.ic_search, 20, 40,
                ThemeManager.textPrimary(this), new Runnable() {
        @Override
        public void run() {
                        openSearchOverlay();
            }
                }));

        appBar.addView(UiKit.iconButton(this, R.drawable.ic_settings, 20, 40,
                ThemeManager.textPrimary(this), new Runnable() {
        @Override
        public void run() {
                        openSettings(MainActivity.this);
            }
                }));

        page.addView(appBar);

        // Topic Chips Strip
        HorizontalScrollView chipsScroll = new HorizontalScrollView(this);
        chipsScroll.setHorizontalScrollBarEnabled(false);
        final LinearLayout chipsRow = new LinearLayout(this);
        chipsRow.setOrientation(LinearLayout.HORIZONTAL);
        chipsRow.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 2), UiKit.dp(this, 14), UiKit.dp(this, 12));
        chipsScroll.addView(chipsRow);
        page.addView(chipsScroll);

        // Scrollable Infinite Feed
        final PullToRefreshScrollView scroll = new PullToRefreshScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        final LinearLayout scrollInner = new LinearLayout(this);
        scrollInner.setOrientation(LinearLayout.VERTICAL);
        scrollInner.setPadding(0, 0, 0, UiKit.dp(this, 148));

        final LinearLayout ptrBar = buildPullRefreshHeader();
        scrollInner.addView(ptrBar);

        final LinearLayout continueRailWrap = new LinearLayout(this);
        continueRailWrap.setOrientation(LinearLayout.VERTICAL);
        scrollInner.addView(continueRailWrap);
        activeContinueRailWrap = continueRailWrap;
        refreshContinueWatchingRail(true);

        final LinearLayout feedContainer = new LinearLayout(this);
        feedContainer.setOrientation(LinearLayout.VERTICAL);
        scrollInner.addView(feedContainer);

        // Bottom pagination footer spinner
        final LinearLayout loadMoreFooter = buildLoadMoreFooter();
        loadMoreFooter.setVisibility(View.GONE);
        scrollInner.addView(loadMoreFooter);

        scroll.addView(scrollInner);
        scroll.bindPullToRefresh(ptrBar, mainHandler, new Runnable() {
        @Override
        public void run() {
                savedHomeScrollY = 0;
        refreshContinueWatchingRail(true);
                loadHomeFeed(feedContainer, loadMoreFooter, true);
            }
        });
        page.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        activeHomeFeedContainer = feedContainer;
        activeHomeLoadMoreFooter = loadMoreFooter;
        activeHomeScrollView = scroll;


        // Infinite scroll listener + save scroll position across tab switches
        scroll.setOnScrollChangeListener(new View.OnScrollChangeListener() {
        @Override
            public void onScrollChange(View v, int scrollX, int scrollY, int oldScrollX, int oldScrollY) {
                savedHomeScrollY = scrollY;
                scheduleViewportPrefetch(feedContainer);
                if (homeLoadingMore || homeFeedPage == null) return;
                int contentH = scrollInner.getHeight();
                int viewH = scroll.getHeight();
                if (contentH > 0 && (scrollY + viewH) >= (contentH - UiKit.dp(MainActivity.this, 600))) {
                    loadNextHomePage(feedContainer, loadMoreFooter);
            }
            }
        });

        rebuildChipsAndLoad(chipsRow, feedContainer, loadMoreFooter, scroll);
        return page;
            }

    private LinearLayout buildLoadMoreFooter() {
        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(0, UiKit.dp(this, 14), 0, UiKit.dp(this, 18));

        ProgressBar pb = new ProgressBar(this);
        pb.setLayoutParams(new LinearLayout.LayoutParams(UiKit.dp(this, 22), UiKit.dp(this, 22)));
        footer.addView(pb);

        TextView tv = UiKit.label(this, "Loading more videos...", 12.5f,
                    ThemeManager.textMuted(this), UiKit.fontMedium(this));
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        tlp.setMarginStart(UiKit.dp(this, 10));
        footer.addView(tv, tlp);
        return footer;
            }

    private List<String> buildActiveHomeChips() {
        List<String> chips = new ArrayList<>();
        Set<String> seenLow = new HashSet<>();
        chips.add("All");
        seenLow.add("all");
        for (String dyn : RecommendationEngine.getDynamicInterestChips(this)) {
            if (dyn != null && !dyn.trim().isEmpty() && seenLow.add(dyn.trim().toLowerCase(Locale.ENGLISH))) {
                chips.add(dyn.trim());
            }
        }
        for (String base : HOME_CHIPS) {
            if (seenLow.add(base.toLowerCase(Locale.ENGLISH))) {
                chips.add(base);
            }
        }
        return chips;
    }

    private void rebuildChipsAndLoad(final LinearLayout chipsRow, final LinearLayout feedContainer,
                                     final LinearLayout loadMoreFooter, final ScrollView scroll) {
        chipsRow.removeAllViews();
        List<String> activeChips = buildActiveHomeChips();
        if (!activeChips.contains(selectedChip)) {
            selectedChip = "All";
        }
        for (final String chip : activeChips) {
            chipsRow.addView(UiKit.chip(this, chip, chip.equals(selectedChip), new Runnable() {
                @Override
                public void run() {
                    boolean sameChip = chip.equals(selectedChip);
                    selectedChip = chip;
                    scroll.scrollTo(0, 0);
                    savedHomeScrollY = 0;
                    if (sameChip) {
                        loadHomeFeed(feedContainer, loadMoreFooter, true);
                    } else {
                        rebuildChipsAndLoad(chipsRow, feedContainer, loadMoreFooter, scroll);
                    }
                }
            }));
        }
        loadHomeFeed(feedContainer, loadMoreFooter, false);
    }

    private void loadHomeFeed(final LinearLayout feedContainer, final LinearLayout loadMoreFooter,
                              boolean forceRefresh) {
        if (!forceRefresh && sessionHomeItems.containsKey(selectedChip)) {
            List<KaiTubeModels.VideoItem> cached = sessionHomeItems.get(selectedChip);
            if (cached != null && !cached.isEmpty()) {
                homeFeedPage = sessionHomePages.get(selectedChip);
                homeSeenIds.clear();
                homeLoadingMore = false;
        loadMoreFooter.setVisibility(View.GONE);
                feedContainer.removeAllViews();
                for (KaiTubeModels.VideoItem item : cached) {
                    if (FeedBrainStore.isHidden(MainActivity.this, item)) continue;
                    homeSeenIds.add(item.id);
                    View card = VideoCardBuilder.feedCard(MainActivity.this, item, videoActions);
                    card.setTag(item);
                    feedContainer.addView(card);
                }
                if (activeHomeScrollView != null && savedHomeScrollY > 0) {
                    final int restoreY = savedHomeScrollY;
                    activeHomeScrollView.post(new Runnable() {
        @Override
        public void run() {
                            if (activeHomeScrollView != null) activeHomeScrollView.scrollTo(0, restoreY);
            }
        });
            }
            return;
            }
            }

        final int gen = ++homeGeneration;
        homeFeedPage = null;
                homeSeenIds.clear();
        homeLoadingMore = true;
        loadMoreFooter.setVisibility(View.GONE);
                feedContainer.removeAllViews();

        if (!isOnline()) {
                homeLoadingMore = false;
            feedContainer.addView(buildOfflineState());
            return;
            }

        // Phase 1: Instant 0ms disk-cached Home feed (exact KaiTube startup feel!)
        final boolean[] showedDiskCache = {false};
        if (!forceRefresh) {
            List<KaiTubeModels.VideoItem> diskCached = YouTubeRepository.loadHomeFeedCache(this, selectedChip);
            FeedBrainStore.filterExclusions(this, diskCached);
            if (!diskCached.isEmpty()) {
                showedDiskCache[0] = true;
                for (KaiTubeModels.VideoItem item : diskCached) {
                    if (item.id != null) homeSeenIds.add(item.id);
                    View card = VideoCardBuilder.feedCard(MainActivity.this, item, videoActions);
                    card.setTag(item);
                    feedContainer.addView(card);
                }
                YouTubeRepository.prefetchViewport(diskCached);
            }
        }
        if (!showedDiskCache[0]) {
            addVideoListSkeleton(feedContainer, 4);
        }

        final String chipForRequest = selectedChip;
        YouTubeRepository.fetchHomeFeed(this, chipForRequest, new YouTubeRepository.Callback<KaiTubeModels.FeedPage>() {
            @Override
            public void onSuccess(final KaiTubeModels.FeedPage page) {
                if (gen != homeGeneration) return;
                homeLoadingMore = false;
                homeFeedPage = page;

                final List<KaiTubeModels.VideoItem> savedList = new ArrayList<>();
                for (KaiTubeModels.VideoItem item : page.items) {
                    if (item != null && !FeedBrainStore.isHidden(MainActivity.this, item)) {
                        savedList.add(item);
                    }
                }
                if (savedList.isEmpty()) {
                    if (showedDiskCache[0]) return;
                    feedContainer.removeAllViews();
                    feedContainer.addView(buildEmptyState("No videos found",
                            "Try another topic chip or pull fresh results.", "Retry", new Runnable() {
                                @Override
                                public void run() {
                                    loadHomeFeed(feedContainer, loadMoreFooter, true);
                                }
                            }));
                    return;
                }

                sessionHomeItems.put(chipForRequest, savedList);
                sessionHomePages.put(chipForRequest, page);
                YouTubeRepository.saveHomeFeedCache(MainActivity.this, chipForRequest, savedList);

                // Flow HomeSnapshotStore non-jumping UX: if user already scrolled down the instant snapshot,
                // show a sleek "New videos available" pill at top instead of yanking their scroll position!
                if (showedDiskCache[0] && savedHomeScrollY >= UiKit.dp(MainActivity.this, 120)) {
                    LinearLayout bannerWrap = new LinearLayout(MainActivity.this);
                    bannerWrap.setGravity(Gravity.CENTER);
                    bannerWrap.setPadding(0, UiKit.dp(MainActivity.this, 6), 0, UiKit.dp(MainActivity.this, 10));
                    TextView pill = UiKit.label(MainActivity.this, "New videos available  ·  Tap to refresh", 12.5f,
                            ThemeManager.onAccentColor(MainActivity.this), UiKit.fontSemiBold(MainActivity.this));
                    pill.setBackground(UiKit.roundedRect(ThemeManager.accent(MainActivity.this), UiKit.dp(MainActivity.this, 18), 0, 0));
                    pill.setPadding(UiKit.dp(MainActivity.this, 14), UiKit.dp(MainActivity.this, 7),
                            UiKit.dp(MainActivity.this, 14), UiKit.dp(MainActivity.this, 7));
                    pill.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            renderFreshHomeList(feedContainer, savedList);
                            if (activeHomeScrollView != null) activeHomeScrollView.smoothScrollTo(0, 0);
                            savedHomeScrollY = 0;
                        }
                    });
                    AnimKit.applyPressScale(pill);
                    bannerWrap.addView(pill);
                    feedContainer.addView(bannerWrap, 0);
                    return;
                }

                renderFreshHomeList(feedContainer, savedList);
            }

        @Override
            public void onError(String message) {
                if (gen != homeGeneration) return;
                homeLoadingMore = false;
                if (showedDiskCache[0]) return;
                feedContainer.removeAllViews();
                feedContainer.addView(buildEmptyState("Could not load feed", message, "Retry", new Runnable() {
        @Override
        public void run() {
                loadHomeFeed(feedContainer, loadMoreFooter, true);
            }
                }));
            }
        });
            }

    private void renderFreshHomeList(LinearLayout feedContainer, List<KaiTubeModels.VideoItem> list) {
        feedContainer.removeAllViews();
        homeSeenIds.clear();
        int cardIdx = 0;
        for (KaiTubeModels.VideoItem item : list) {
            if (item == null || FeedBrainStore.isHidden(this, item)) continue;
            homeSeenIds.add(item.id);
            View card = VideoCardBuilder.feedCard(this, item, videoActions);
            card.setTag(item);
            feedContainer.addView(card);
            AnimKit.animateCardEntrance(card, cardIdx++);
        }
        FeedBrainStore.recordImpressions(this, list);
        YouTubeRepository.prefetchViewport(list);
    }

    private void loadNextHomePage(final LinearLayout feedContainer, final LinearLayout loadMoreFooter) {
                if (homeLoadingMore || homeFeedPage == null) return;
        final int gen = homeGeneration;
        homeLoadingMore = true;
        loadMoreFooter.setVisibility(View.VISIBLE);

        YouTubeRepository.fetchNextPage(homeFeedPage, homeSeenIds, new YouTubeRepository.Callback<KaiTubeModels.FeedPage>() {
        @Override
            public void onSuccess(KaiTubeModels.FeedPage next) {
                if (gen != homeGeneration) return;
                homeLoadingMore = false;
        loadMoreFooter.setVisibility(View.GONE);
                homeFeedPage = next;

                List<KaiTubeModels.VideoItem> savedList = sessionHomeItems.get(selectedChip);
                if (savedList == null) {
                    savedList = new ArrayList<>();
                sessionHomeItems.put(selectedChip, savedList);
            }
                List<KaiTubeModels.VideoItem> newlyShown = new ArrayList<>();
                for (KaiTubeModels.VideoItem item : next.items) {
                    if (FeedBrainStore.isHidden(MainActivity.this, item)) continue;
                    if (homeSeenIds.add(item.id)) {
                        savedList.add(item);
                        newlyShown.add(item);
                        View card = VideoCardBuilder.feedCard(MainActivity.this, item, videoActions);
                        card.setTag(item);
                        feedContainer.addView(card);
                    }
                }
                FeedBrainStore.recordImpressions(MainActivity.this, newlyShown);
                sessionHomePages.put(selectedChip, next);
            }

        @Override
            public void onError(String message) {
                if (gen != homeGeneration) return;
                homeLoadingMore = false;
        loadMoreFooter.setVisibility(View.GONE);
            }
        });
            }

    // ==================== TAB 2: SUBSCRIPTIONS ====================

    private String selectedSubUrl = ""; // empty = All subscriptions
    private String selectedSubFilter = "All"; // All, Today, Unwatched, Long videos
    private List<KaiTubeModels.VideoItem> cachedSubFeed = new java.util.ArrayList<>();

    private View buildSubsView() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);

        // Header: Subscriptions + "All" manage button on right (YouTube style)
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(UiKit.dp(this, 16), topInsetPx + UiKit.dp(this, 10),
                UiKit.dp(this, 14), UiKit.dp(this, 10));
                currentHeaderView = header;

        TextView title = UiKit.label(this, "Subscriptions", 20f,
                ThemeManager.textPrimary(this), UiKit.fontBold(this));
        title.setLetterSpacing(-0.03f);
        title.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        header.addView(title);

        final List<KaiTubeModels.ChannelData> subs = KaiTubeDb.get(this).getSubscriptions();
        if (!subs.isEmpty()) {
            TextView manageBtn = UiKit.label(this, "All (" + subs.size() + ")", 12.5f,
                    ThemeManager.accent(this), UiKit.fontSemiBold(this));
            manageBtn.setBackground(UiKit.roundedRect(ThemeManager.surface2Color(this), UiKit.dp(this, 16), 0, 0));
            manageBtn.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 6), UiKit.dp(this, 12), UiKit.dp(this, 6));
            manageBtn.setOnClickListener(new View.OnClickListener() {
        @Override
            public void onClick(View v) {
                    showManageSubsSheet(subs);
            }
        });
            header.addView(manageBtn);
            }
        page.addView(header);

        if (subs.isEmpty()) {
            page.addView(buildEmptyState("No subscriptions yet",
                    "Subscribe to channels locally without needing a Google account.",
                    "Browse Home", new Runnable() {
        @Override
        public void run() {
            selectTab(TAB_HOME);
            }
                }));
        return page;
            }

        // Perfectly circular channel avatar rail (no oval stretch, no fake "A" circle)
        HorizontalScrollView railScroll = new HorizontalScrollView(this);
        railScroll.setHorizontalScrollBarEnabled(false);
        final LinearLayout rail = new LinearLayout(this);
        rail.setOrientation(LinearLayout.HORIZONTAL);
        rail.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 2), UiKit.dp(this, 14), UiKit.dp(this, 10));
        railScroll.addView(rail);
        page.addView(railScroll);

        // YouTube-style Filter Chips row (All, Today, Unwatched, Long videos)
        HorizontalScrollView filterScroll = new HorizontalScrollView(this);
        filterScroll.setHorizontalScrollBarEnabled(false);
        final LinearLayout filterRow = new LinearLayout(this);
        filterRow.setOrientation(LinearLayout.HORIZONTAL);
        filterRow.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 2), UiKit.dp(this, 14), UiKit.dp(this, 10));
        filterScroll.addView(filterRow);
        page.addView(filterScroll);
        page.addView(UiKit.divider(this));

        final PullToRefreshScrollView sv = new PullToRefreshScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        final LinearLayout subInner = new LinearLayout(this);
        subInner.setOrientation(LinearLayout.VERTICAL);
        final LinearLayout subPtrBar = buildPullRefreshHeader();
        subInner.addView(subPtrBar);
        final LinearLayout subFeed = new LinearLayout(this);
        subFeed.setOrientation(LinearLayout.VERTICAL);
        subFeed.setPadding(0, UiKit.dp(this, 12), 0, UiKit.dp(this, 148));
        subInner.addView(subFeed);
        sv.addView(subInner);
        sv.bindPullToRefresh(subPtrBar, mainHandler, new Runnable() {
        @Override
        public void run() {
                YouTubeRepository.invalidateSubscriptionsCache();
                renderSubsRailAndFeed(rail, filterRow, subs, subFeed, sv);
            }
        });
        sv.setOnScrollChangeListener(new View.OnScrollChangeListener() {
        @Override
            public void onScrollChange(View v, int scrollX, int scrollY, int oldScrollX, int oldScrollY) {
                scheduleViewportPrefetch(subFeed);
            }
        });
        page.addView(sv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

                renderSubsRailAndFeed(rail, filterRow, subs, subFeed, sv);
        return page;
            }

    private void renderSubsRailAndFeed(final LinearLayout rail, final LinearLayout filterRow,
                                       final List<KaiTubeModels.ChannelData> subs,
                                       final LinearLayout subFeed, final ScrollView sv) {
        rail.removeAllViews();
        KaiTubeModels.ChannelData activeChannel = null;
        for (final KaiTubeModels.ChannelData ch : subs) {
            boolean on = ch.url.equals(selectedSubUrl);
            if (on) activeChannel = ch;
            rail.addView(subRailCell(ch.name, ch.avatarUrl, on, new Runnable() {
        @Override
        public void run() {
                    // Tap active channel again to return to All subscriptions
                    selectedSubUrl = ch.url.equals(selectedSubUrl) ? "" : ch.url;
                    sv.scrollTo(0, 0);
                renderSubsRailAndFeed(rail, filterRow, subs, subFeed, sv);
            }
                }));
            }

        rebuildSubFilterChips(filterRow, subFeed);

        subFeed.removeAllViews();
        addVideoListSkeleton(subFeed, 3);

        if (activeChannel == null) {
            YouTubeRepository.fetchSubscriptionsFeed(subs, new YouTubeRepository.Callback<List<KaiTubeModels.VideoItem>>() {
        @Override
                public void onSuccess(List<KaiTubeModels.VideoItem> items) {
                    cachedSubFeed.clear();
                    cachedSubFeed.addAll(items);
                    renderFilteredSubFeed(subFeed, null);
                    YouTubeRepository.prefetchViewport(cachedSubFeed);
            }

        @Override
            public void onError(String message) {
        subFeed.removeAllViews();
                    subFeed.addView(buildEmptyState("Could not refresh subscriptions", message, null, null));
            }
        });
        } else {
            final KaiTubeModels.ChannelData chTarget = activeChannel;
            YouTubeRepository.fetchChannel(chTarget.url, new YouTubeRepository.Callback<KaiTubeModels.ChannelData>() {
        @Override
                public void onSuccess(KaiTubeModels.ChannelData ch) {
                    cachedSubFeed.clear();
                    cachedSubFeed.addAll(ch.videos);
                    renderFilteredSubFeed(subFeed, ch);
                    YouTubeRepository.prefetchViewport(cachedSubFeed);
            }

        @Override
            public void onError(String message) {
        subFeed.removeAllViews();
                    subFeed.addView(buildEmptyState("Could not load channel", message, null, null));
            }
        });
            }
            }

    private void rebuildSubFilterChips(final LinearLayout filterRow, final LinearLayout subFeed) {
        filterRow.removeAllViews();
        String[] filters = {"All", "Today", "This week", "Unwatched", "10+ min"};
        for (final String f : filters) {
            filterRow.addView(UiKit.chip(this, f, f.equals(selectedSubFilter), new Runnable() {
        @Override
        public void run() {
                    selectedSubFilter = f;
        rebuildSubFilterChips(filterRow, subFeed);
                    renderFilteredSubFeed(subFeed, null);
                    YouTubeRepository.prefetchViewport(cachedSubFeed);
            }
                }));
            }
            }

    private void renderFilteredSubFeed(LinearLayout subFeed, final KaiTubeModels.ChannelData selectedChannel) {
        subFeed.removeAllViews();
        if (selectedChannel != null) {
            LinearLayout bar = new LinearLayout(this);
            bar.setOrientation(LinearLayout.HORIZONTAL);
            bar.setGravity(Gravity.CENTER_VERTICAL);
            bar.setPadding(UiKit.dp(this, 14), 0, UiKit.dp(this, 14), UiKit.dp(this, 12));
            TextView nameTv = UiKit.label(this, selectedChannel.name, 15f,
                ThemeManager.textPrimary(this), UiKit.fontBold(this));
            nameTv.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            bar.addView(nameTv);
            bar.addView(UiKit.actionPill(this, R.drawable.ic_chevron_right, "View channel", false, new Runnable() {
        @Override
        public void run() {
                    VideoCardBuilder.openChannel(MainActivity.this, selectedChannel.url, selectedChannel.name);
            }
                }));
            subFeed.addView(bar);
            }

        Set<String> watchedIds = new HashSet<>();
        if ("Unwatched".equals(selectedSubFilter)) {
            for (KaiTubeModels.VideoItem h : KaiTubeDb.get(this).getHistory(50)) {
                watchedIds.add(h.id);
            }
            }

        int shown = 0;
        for (KaiTubeModels.VideoItem item : cachedSubFeed) {
            if ("Today".equals(selectedSubFilter) && YouTubeRepository.estimateAgeMinutes(item.uploadDate) > 1440L) {
                continue;
            }
            if ("This week".equals(selectedSubFilter) && YouTubeRepository.estimateAgeMinutes(item.uploadDate) > 10080L) {
                continue;
            }
            if ("Unwatched".equals(selectedSubFilter) && watchedIds.contains(item.id)) {
                continue;
            }
            if ("10+ min".equals(selectedSubFilter) && item.durationSec < 600L) {
                continue;
            }
            subFeed.addView(VideoCardBuilder.feedCard(this, item, videoActions));
            shown++;
            }

        if (shown == 0) {
            subFeed.addView(buildEmptyState("No videos match \"" + selectedSubFilter + "\"",
                    "Try switching to All to see all recent uploads.", null, null));
            }
            }

    private void showManageSubsSheet(final List<KaiTubeModels.ChannelData> subs) {
        UiKit.showBottomSheet(this, "All subscriptions (" + subs.size() + ")",
                "Tap a channel to open it", new UiKit.SheetContentBuilder() {
        @Override
                    public void build(LinearLayout body, final Dialog dialog) {
        for (final KaiTubeModels.ChannelData ch : subs) {
                            LinearLayout row = new LinearLayout(MainActivity.this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
                            row.setPadding(UiKit.dp(MainActivity.this, 12), UiKit.dp(MainActivity.this, 10),
                                    UiKit.dp(MainActivity.this, 12), UiKit.dp(MainActivity.this, 10));
                            row.addView(UiKit.channelAvatarView(MainActivity.this, ch.name, ch.avatarUrl, 40));

                            TextView nm = UiKit.label(MainActivity.this, ch.name, 14f,
                                    ThemeManager.textPrimary(MainActivity.this), UiKit.fontSemiBold(MainActivity.this));
                            LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                            nlp.setMarginStart(UiKit.dp(MainActivity.this, 12));
                            row.addView(nm, nlp);

                            TextView unsub = UiKit.pillButton(MainActivity.this, "Unsubscribe", false);
                            unsub.setOnClickListener(new View.OnClickListener() {
        @Override
            public void onClick(View v) {
                                    KaiTubeDb.get(MainActivity.this).setSubscribed(ch.url, ch.name, ch.avatarUrl, false);
                                    dialog.dismiss();
                                    selectedSubUrl = "";
                                    selectTab(TAB_SUBS);
            }
        });
                            row.addView(unsub);

                            row.setOnClickListener(new View.OnClickListener() {
        @Override
            public void onClick(View v) {
                                    dialog.dismiss();
                                    VideoCardBuilder.openChannel(MainActivity.this, ch.url, ch.name);
            }
        });
                            body.addView(row);
            }
            }
        });
            }

    private LinearLayout subRailCell(String name, String avatarUrl, boolean selected, final Runnable onClick) {
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                UiKit.dp(this, 68), LinearLayout.LayoutParams.WRAP_CONTENT);
        clp.setMarginEnd(UiKit.dp(this, 10));
        cell.setLayoutParams(clp);

        // Exact square 56x56dp ring so circle NEVER stretches into an oval
        FrameLayout ring = new FrameLayout(this);
        int ringPx = UiKit.dp(this, 56);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ringPx, ringPx);
        rlp.gravity = Gravity.CENTER_HORIZONTAL;
        ring.setLayoutParams(rlp);
        int ringColor = selected ? ThemeManager.accent(this) : 0x00000000;
        ring.setBackground(UiKit.circle(0x00000000, UiKit.dp(this, selected ? 2.5f : 0f), ringColor));

        FrameLayout av = UiKit.channelAvatarView(this, name, avatarUrl, 48);
        FrameLayout.LayoutParams avLp = new FrameLayout.LayoutParams(UiKit.dp(this, 48), UiKit.dp(this, 48));
        avLp.gravity = Gravity.CENTER;
        ring.addView(av, avLp);
        cell.addView(ring);

        TextView lbl = UiKit.label(this, name, 11f,
                selected ? ThemeManager.textPrimary(this) : ThemeManager.textMuted(this),
                selected ? UiKit.fontSemiBold(this) : UiKit.fontMedium(this));
        lbl.setSingleLine(true);
        lbl.setEllipsize(TextUtils.TruncateAt.END);
        lbl.setGravity(Gravity.CENTER);
        lbl.setPadding(0, UiKit.dp(this, 5), 0, 0);
        cell.addView(lbl);

        cell.setOnClickListener(new View.OnClickListener() {
        @Override
            public void onClick(View v) {
                onClick.run();
            }
        });
        return cell;
            }

    // ==================== TAB 3: SEARCH (INFINITE SCROLL + EXACT .searchfield) ====================

    private void openSearchOverlay() {
        openSearchOverlayWithQuery(null);
            }

    private void openSearchOverlayWithQuery(String initialQuery) {
        searchOverlayOpen = true;
        contentHost.removeAllViews();
        View sv = buildSearchView(initialQuery);
        contentHost.addView(sv);
        AnimKit.animateTabEnter(sv);
            }

    private void addVideoListSkeleton(LinearLayout container, int count) {
        boolean isLight = ThemeManager.isLight(this);
        int baseCol = isLight ? 0xFFE6E6EC : 0xFF1A1A21;
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int thumbW = screenW - UiKit.dp(this, 24);
        int thumbH = (int) (thumbW * 9f / 16f);
        int rad = UiKit.dp(this, ThemeManager.cardCornerDp(this));

        for (int i = 0; i < count; i++) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 6), UiKit.dp(this, 12), UiKit.dp(this, 16));

            View thumbSk = new View(this);
            thumbSk.setBackground(new ShimmerDrawable(baseCol, rad, isLight));
            card.addView(thumbSk, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, thumbH));

            LinearLayout meta = new LinearLayout(this);
            meta.setOrientation(LinearLayout.HORIZONTAL);
            meta.setPadding(UiKit.dp(this, 2), UiKit.dp(this, 11), UiKit.dp(this, 2), 0);

            View av = new View(this);
            av.setBackground(new ShimmerDrawable(baseCol, UiKit.dp(this, 18), isLight));
            meta.addView(av, new LinearLayout.LayoutParams(UiKit.dp(this, 36), UiKit.dp(this, 36)));

            LinearLayout txtCol = new LinearLayout(this);
            txtCol.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            tlp.setMarginStart(UiKit.dp(this, 12));

            View l1 = new View(this);
            l1.setBackground(new ShimmerDrawable(baseCol, UiKit.dp(this, 5), isLight));
            txtCol.addView(l1, new LinearLayout.LayoutParams((int) (thumbW * 0.72f), UiKit.dp(this, 15)));

            View l2 = new View(this);
            l2.setBackground(new ShimmerDrawable(baseCol, UiKit.dp(this, 4), isLight));
            LinearLayout.LayoutParams l2lp = new LinearLayout.LayoutParams((int) (thumbW * 0.44f), UiKit.dp(this, 12));
            l2lp.topMargin = UiKit.dp(this, 7);
            txtCol.addView(l2, l2lp);

            meta.addView(txtCol, tlp);
            card.addView(meta);
            container.addView(card);
            }
            }

    private LinearLayout buildPullRefreshHeader() {
            LinearLayout bar = new LinearLayout(this);
            bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER);
        bar.setVisibility(View.GONE);
        bar.setPadding(0, UiKit.dp(this, 10), 0, UiKit.dp(this, 12));
        ProgressBar pb = new ProgressBar(this);
        pb.getIndeterminateDrawable().setColorFilter(ThemeManager.accent(this), PorterDuff.Mode.SRC_IN);
        LinearLayout.LayoutParams pblp = new LinearLayout.LayoutParams(UiKit.dp(this, 20), UiKit.dp(this, 20));
        pblp.setMarginEnd(UiKit.dp(this, 8));
        bar.addView(pb, pblp);
        TextView tv = UiKit.label(this, "Pull down to refresh", 12f,
                    ThemeManager.textMuted(this), UiKit.fontMedium(this));
        bar.addView(tv);
        return bar;
            }

/**
     * Native Pull-to-Refresh ScrollView that intercepts top overscroll in dispatchTouchEvent
     * so clickable video cards inside never swallow the pull-down gesture.
 */
    private static final class PullToRefreshScrollView extends ScrollView {
        private LinearLayout ptrBar;
        private Handler handler;
        private Runnable onRefresh;
        private float startX = -1f;
        private float startY = -1f;
        private boolean ready = false;
        private boolean pulling = false;
        private boolean hapticFired = false;
        private boolean lockedHorizontal = false;
        private boolean childDisallowed = false;

        PullToRefreshScrollView(Context ctx) {
            super(ctx);
            }

        void bindPullToRefresh(LinearLayout bar, Handler h, Runnable refreshAction) {
            this.ptrBar = bar;
            this.handler = h;
            this.onRefresh = refreshAction;
            }

        @Override
        public void requestDisallowInterceptTouchEvent(boolean disallowIntercept) {
            childDisallowed = disallowIntercept;
            if (disallowIntercept && !pulling) {
                lockedHorizontal = true;
            }
            super.requestDisallowInterceptTouchEvent(disallowIntercept);
            }

        private boolean isTouchInsideHorizontalScroll(View root, float rawX, float rawY) {
            if (root == null || root.getVisibility() != View.VISIBLE) return false;
            if (root instanceof HorizontalScrollView) {
                int[] loc = new int[2];
                root.getLocationOnScreen(loc);
                if (rawX >= loc[0] && rawX <= loc[0] + root.getWidth()
                        && rawY >= loc[1] && rawY <= loc[1] + root.getHeight()) {
                        return true;
            }
            }
            if (root instanceof ViewGroup) {
                ViewGroup vg = (ViewGroup) root;
                for (int i = 0; i < vg.getChildCount(); i++) {
                    if (isTouchInsideHorizontalScroll(vg.getChildAt(i), rawX, rawY)) {
                        return true;
            }
            }
            }
                return false;
            }

        @Override
        public boolean dispatchTouchEvent(MotionEvent ev) {
            if (ptrBar != null && onRefresh != null) {
                int act = ev.getActionMasked();
                int triggerPx = UiKit.dp(getContext(), 72);
                int slopPx = UiKit.dp(getContext(), 12);
                if (act == MotionEvent.ACTION_DOWN) {
                    boolean inHoriz = isTouchInsideHorizontalScroll(this, ev.getRawX(), ev.getRawY());
                    startX = ev.getRawX();
                    startY = (!inHoriz && getScrollY() <= 0) ? ev.getRawY() : -1f;
                    ready = false;
                    pulling = false;
                    hapticFired = false;
                    lockedHorizontal = inHoriz;
                    childDisallowed = false;
                } else if (act == MotionEvent.ACTION_MOVE) {
                    if (!lockedHorizontal && !childDisallowed && getScrollY() <= 0 && startY >= 0f) {
                        float dx = Math.abs(ev.getRawX() - startX);
                        float dy = ev.getRawY() - startY;
                        if (!pulling && dx > slopPx && dx >= Math.abs(dy) * 0.85f) {
                lockedHorizontal = true;
                        } else if (!lockedHorizontal && dy > UiKit.dp(getContext(), 28) && dy > dx * 1.6f) {
                            pulling = true;
                            if (ptrBar.getVisibility() != View.VISIBLE) {
                                ptrBar.setVisibility(View.VISIBLE);
            }
                            TextView tv = (TextView) ptrBar.getChildAt(1);
                            if (dy >= triggerPx) {
                                if (!ready) {
                                    ready = true;
                                    tv.setText("Release to refresh");
                                    tv.setTextColor(ThemeManager.accent(getContext()));
                                    if (!hapticFired) {
                                        hapticFired = true;
                                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            }
            }
                            } else if (ready) {
                    ready = false;
                                tv.setText("Pull down to refresh");
                                tv.setTextColor(ThemeManager.textMuted(getContext()));
            }
            }
            }
                } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                    if (ready && act == MotionEvent.ACTION_UP) {
                            TextView tv = (TextView) ptrBar.getChildAt(1);
                        tv.setText("Refreshing...");
                        tv.setTextColor(ThemeManager.textPrimary(getContext()));
                        onRefresh.run();
                        if (handler != null) {
                            handler.postDelayed(new Runnable() {
        @Override
        public void run() {
                                    ptrBar.setVisibility(View.GONE);
            }
                            }, 950);
            }
                    } else if (pulling) {
                                    ptrBar.setVisibility(View.GONE);
            }
                    startX = -1f;
                    startY = -1f;
                    ready = false;
                    pulling = false;
                    hapticFired = false;
                    lockedHorizontal = false;
                    childDisallowed = false;
            }
            }
            return super.dispatchTouchEvent(ev);
            }
            }

    // ==================== TAB 3: DOWNLOADS HUB (ALL DOWNLOADS + LIVE CONTROLS) ====================

    private View buildDownloadsTabView() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(UiKit.dp(this, 16), topInsetPx + UiKit.dp(this, 10),
                UiKit.dp(this, 10), UiKit.dp(this, 10));
                currentHeaderView = header;

        TextView title = UiKit.label(this, "Downloads", 20f,
                ThemeManager.textPrimary(this), UiKit.fontBold(this));
        title.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        header.addView(title);

        header.addView(UiKit.iconButton(this, R.drawable.ic_search, 20, 40,
                ThemeManager.textPrimary(this), new Runnable() {
        @Override
        public void run() {
                        openSearchOverlay();
            }
                }));
        header.addView(UiKit.iconButton(this, R.drawable.ic_settings, 20, 40,
                ThemeManager.textPrimary(this), new Runnable() {
        @Override
        public void run() {
                        openSettings(MainActivity.this);
            }
                }));
        page.addView(header);

        // Filter chips (All / Active / Completed)
        final LinearLayout filterRow = new LinearLayout(this);
        filterRow.setOrientation(LinearLayout.HORIZONTAL);
        filterRow.setPadding(UiKit.dp(this, 14), 0, UiKit.dp(this, 14), UiKit.dp(this, 10));
        page.addView(filterRow);

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        final LinearLayout listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        listBox.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 4), UiKit.dp(this, 14), UiKit.dp(this, 148));
        activeDownloadsListBox = listBox;
        sv.addView(listBox);
        page.addView(sv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        final Runnable[] rebuildFilters = new Runnable[1];
        rebuildFilters[0] = new Runnable() {
        @Override
        public void run() {
        filterRow.removeAllViews();
                String[] opts = {"All", "Active", "Completed"};
                for (final String opt : opts) {
                    filterRow.addView(UiKit.chip(MainActivity.this, opt, opt.equals(downloadsFilter), new Runnable() {
        @Override
        public void run() {
                            downloadsFilter = opt;
                            rebuildFilters[0].run();
                            renderEmbeddedDownloads(listBox);
            }
                }));
            }
            }
    };
                            rebuildFilters[0].run();
                            renderEmbeddedDownloads(listBox);
        return page;
            }

    private void renderEmbeddedDownloads(LinearLayout listBox) {
        if (listBox == null) return;
        listBox.removeAllViews();
        List<KaiTubeModels.DownloadItem> all = KaiTubeDb.get(this).getDownloads();
        List<KaiTubeModels.DownloadItem> items = new ArrayList<>();
        for (KaiTubeModels.DownloadItem d : all) {
            DownloadService.LiveProgress live = DownloadService.getLiveProgress(d.videoId);
            int st = live != null ? live.status : d.status;
            if ("Active".equals(downloadsFilter) && st == KaiTubeModels.DownloadItem.STATUS_COMPLETED) continue;
            if ("Completed".equals(downloadsFilter) && st != KaiTubeModels.DownloadItem.STATUS_COMPLETED) continue;
            items.add(d);
            }

        if (items.isEmpty()) {
            LinearLayout empty = new LinearLayout(this);
            empty.setOrientation(LinearLayout.VERTICAL);
            empty.setGravity(Gravity.CENTER_HORIZONTAL);
            empty.setPadding(UiKit.dp(this, 24), UiKit.dp(this, 60), UiKit.dp(this, 24), UiKit.dp(this, 24));
            ImageView ic = UiKit.iconView(this, R.drawable.ic_download, 40, ThemeManager.textMuted(this));
            empty.addView(ic);
            TextView t1 = UiKit.label(this, "No downloads yet", 16f,
                    ThemeManager.textPrimary(this), UiKit.fontSemiBold(this));
            t1.setPadding(0, UiKit.dp(this, 12), 0, UiKit.dp(this, 4));
            empty.addView(t1);
            TextView t2 = UiKit.label(this, "Videos and audio you save offline appear here with live progress and playback.", 12.5f,
                    ThemeManager.textMuted(this), UiKit.fontRegular(this));
            t2.setGravity(Gravity.CENTER);
            empty.addView(t2);
            listBox.addView(empty);
            return;
            }

        for (final KaiTubeModels.DownloadItem d : items) {
            DownloadService.LiveProgress live = DownloadService.getLiveProgress(d.videoId);
            long dlBytes = live != null ? live.downloadedBytes : d.downloadedBytes;
            long totBytes = live != null && live.totalBytes > 0 ? live.totalBytes : d.totalBytes;
            long speed = live != null ? live.speedBytesPerSec : 0;
            int status = live != null ? live.status : d.status;
            int pct = totBytes > 0 ? (int) Math.min(100, (dlBytes * 100L) / totBytes) : d.progressPercent();
            String stage = live != null ? live.stage : (status == KaiTubeModels.DownloadItem.STATUS_COMPLETED ? "Saved offline"
                    : status == KaiTubeModels.DownloadItem.STATUS_PAUSED ? "Paused"
                    : status == KaiTubeModels.DownloadItem.STATUS_FAILED ? "Failed" : "Downloading");

            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(UiKit.roundedRect(ThemeManager.surfaceColor(this),
                    UiKit.dp(this, ThemeManager.cardCornerDp(this)), 1, ThemeManager.lineColor(this)));
            card.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 12), UiKit.dp(this, 12), UiKit.dp(this, 12));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            clp.bottomMargin = UiKit.dp(this, 10);

            LinearLayout topRow = new LinearLayout(this);
            topRow.setOrientation(LinearLayout.HORIZONTAL);
            topRow.setGravity(Gravity.CENTER_VERTICAL);

            FrameLayout thWrap = new FrameLayout(this);
            thWrap.setBackgroundColor(ThemeManager.surface2Color(this));
            thWrap.setClipToOutline(true);
            thWrap.setOutlineProvider(new ViewOutlineProvider() {
        @Override
            public void getOutline(View view, Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), UiKit.dp(MainActivity.this, 8));
            }
        });
            LinearLayout.LayoutParams thlp = new LinearLayout.LayoutParams(UiKit.dp(this, 96), UiKit.dp(this, 56));
            thlp.setMarginEnd(UiKit.dp(this, 11));
            ImageView thumb = new ImageView(this);
            thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
            if (d.thumbnailUrl != null && !d.thumbnailUrl.isEmpty()) ImageLoader.load(thumb, d.thumbnailUrl);
            thWrap.addView(thumb, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            topRow.addView(thWrap, thlp);

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            TextView tvTitle = UiKit.label(this, d.title, 13.5f,
                    ThemeManager.textPrimary(this), UiKit.fontSemiBold(this));
            tvTitle.setMaxLines(2);
            tvTitle.setEllipsize(TextUtils.TruncateAt.END);
            info.addView(tvTitle);

            String sizeInfo = totBytes > 0
                    ? String.format("%.1f / %.1f MB", dlBytes / (1024.0 * 1024.0), totBytes / (1024.0 * 1024.0))
                    : (d.qualityLabel != null ? d.qualityLabel : "HD");
            String metaStr = stage + " \u00B7 " + sizeInfo
                    + (status == KaiTubeModels.DownloadItem.STATUS_DOWNLOADING && speed > 0
                    ? (" \u00B7 " + DownloadService.formatSpeed(speed)) : "");
            TextView tvMeta = UiKit.label(this, metaStr, 11.5f,
                    status == KaiTubeModels.DownloadItem.STATUS_DOWNLOADING
                            ? ThemeManager.accent(this) : ThemeManager.textMuted(this),
                    UiKit.fontMedium(this));
            tvMeta.setPadding(0, UiKit.dp(this, 4), 0, 0);
            info.addView(tvMeta);
            topRow.addView(info);
            card.addView(topRow);

            if (status != KaiTubeModels.DownloadItem.STATUS_COMPLETED) {
                FrameLayout pTrack = new FrameLayout(this);
                pTrack.setBackground(UiKit.roundedRect(ThemeManager.surface2Color(this), UiKit.dp(this, 3), 0, 0));
                LinearLayout.LayoutParams ptlp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, UiKit.dp(this, 5));
                ptlp.topMargin = UiKit.dp(this, 10);
                View pFill = new View(this);
                pFill.setBackground(UiKit.roundedRect(ThemeManager.accent(this), UiKit.dp(this, 3), 0, 0));
                int w = Math.max(UiKit.dp(this, 4), (int) ((getResources().getDisplayMetrics().widthPixels - UiKit.dp(this, 56)) * (pct / 100f)));
                pTrack.addView(pFill, new FrameLayout.LayoutParams(w, FrameLayout.LayoutParams.MATCH_PARENT));
                card.addView(pTrack, ptlp);
            }

            LinearLayout acts = new LinearLayout(this);
            acts.setOrientation(LinearLayout.HORIZONTAL);
            acts.setPadding(0, UiKit.dp(this, 10), 0, 0);

            if (status == KaiTubeModels.DownloadItem.STATUS_COMPLETED) {
                TextView play = UiKit.pillButton(this, "Play offline", true);
                play.setOnClickListener(new View.OnClickListener() {
        @Override
            public void onClick(View v) {
                        Intent i = new Intent(MainActivity.this, PlayerActivity.class);
                        i.putExtra(PlayerActivity.EXTRA_LOCAL_DOWNLOAD, d);
                startActivity(i);
                AnimKit.transitionPlayerOpen(MainActivity.this);
            }
        });
                acts.addView(play);
            } else if (status == KaiTubeModels.DownloadItem.STATUS_DOWNLOADING) {
                TextView pause = UiKit.pillButton(this, "Pause", false);
                pause.setOnClickListener(new View.OnClickListener() {
        @Override
            public void onClick(View v) {
                        Intent pi = new Intent(MainActivity.this, DownloadService.class)
                                .setAction(DownloadService.ACTION_PAUSE)
                                .putExtra(DownloadService.EXTRA_VIDEO_ID, d.videoId);
                        startService(pi);
                            renderEmbeddedDownloads(listBox);
            }
        });
                acts.addView(pause);
        } else {
                TextView resume = UiKit.pillButton(this, "Resume", true);
                resume.setOnClickListener(new View.OnClickListener() {
        @Override
            public void onClick(View v) {
                        DownloadService.enqueue(MainActivity.this, d);
                            renderEmbeddedDownloads(listBox);
            }
        });
                acts.addView(resume);
            }

            TextView del = UiKit.pillButton(this, "Delete", false);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            dlp.setMarginStart(UiKit.dp(this, 8));
            del.setOnClickListener(new View.OnClickListener() {
        @Override
            public void onClick(View v) {
                    DownloadService.deleteCompletely(MainActivity.this, d.videoId, d.localPath);
                            renderEmbeddedDownloads(listBox);
            }
        });
            acts.addView(del, dlp);
            card.addView(acts);
            listBox.addView(card, clp);
            }
            }

    private View buildSearchView() {
        return buildSearchView(null);
    }

    private View buildSearchView(final String initialQuery) {
        final LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setFocusable(true);
        page.setFocusableInTouchMode(true);
        activeSearchPage = page;

        LinearLayout searchWrap = new LinearLayout(this);
        searchWrap.setOrientation(LinearLayout.HORIZONTAL);
        searchWrap.setGravity(Gravity.CENTER_VERTICAL);
        searchWrap.setPadding(UiKit.dp(this, 8), topInsetPx + UiKit.dp(this, 10),
                UiKit.dp(this, 14), UiKit.dp(this, 10));
        currentHeaderView = searchWrap;

        searchWrap.addView(UiKit.iconButton(this, R.drawable.ic_back, 20, 40,
                ThemeManager.textPrimary(this), new Runnable() {
        @Override
        public void run() {
                searchOverlayOpen = false;
            selectTab(activeTab);
            }
                }));

        // Exact .searchfield: 44dp height, 12dp radius, #1C1C21, crisp ic_search + borderless input + ic_close
        LinearLayout field = new LinearLayout(this);
        field.setOrientation(LinearLayout.HORIZONTAL);
        field.setGravity(Gravity.CENTER_VERTICAL);
        field.setBackground(UiKit.roundedRect(ThemeManager.surfaceColor(this), UiKit.dp(this, 12),
                1, ThemeManager.lineColor(this)));
        field.setPadding(UiKit.dp(this, 12), 0, UiKit.dp(this, 6), 0);
        field.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, UiKit.dp(this, 44)));

        ImageView searchIc = UiKit.iconView(this, R.drawable.ic_search, 18, ThemeManager.textMuted(this));
        field.addView(searchIc);

        final EditText input = new EditText(this);
        input.setHint("Search KaiTube");
        input.setHintTextColor(ThemeManager.textMuted(this));
        input.setTextColor(ThemeManager.textPrimary(this));
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        input.setTypeface(UiKit.fontRegular(this));
        input.setSingleLine(true);
        input.setBackground(null);
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        input.setPadding(UiKit.dp(this, 10), 0, UiKit.dp(this, 6), 0);
        input.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));
        activeSearchInput = input;
        input.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                input.setCursorVisible(true);
                input.requestFocus();
                try {
                    android.view.inputmethod.InputMethodManager imm =
                            (android.view.inputmethod.InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                    if (imm != null) imm.showSoftInput(input, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
                } catch (Throwable ignored) {}
            }
        });
        input.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                input.setCursorVisible(hasFocus);
            }
        });
        field.addView(input);

        final ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        final LinearLayout scrollInner = new LinearLayout(this);
        scrollInner.setOrientation(LinearLayout.VERTICAL);
        scrollInner.setPadding(0, UiKit.dp(this, 4), 0, UiKit.dp(this, 148));

        final LinearLayout resultsBox = new LinearLayout(this);
        resultsBox.setOrientation(LinearLayout.VERTICAL);
        scrollInner.addView(resultsBox);

        final LinearLayout searchFooter = buildLoadMoreFooter();
        searchFooter.setVisibility(View.GONE);
        activeSearchFooter = searchFooter;
        scrollInner.addView(searchFooter);
        sv.addView(scrollInner);

        ImageView clearBtn = UiKit.iconButton(this, R.drawable.ic_close, 16, 34,
                ThemeManager.textMuted(this), new Runnable() {
        @Override
        public void run() {
                        input.setText("");
                        input.setCursorVisible(true);
                        input.requestFocus();
                        try {
                            android.view.inputmethod.InputMethodManager imm =
                                    (android.view.inputmethod.InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                            if (imm != null) imm.showSoftInput(input, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
                        } catch (Throwable ignored) {}
                        searchFeedPage = null;
                        cachedSearchItems.clear();
                        cachedSearchChannels.clear();
                        cachedSearchPlaylists.clear();
                        searchFooter.setVisibility(View.GONE);
                        showRecentSearches(resultsBox, input, searchFooter);
            }
        });
        field.addView(clearBtn);

        searchWrap.addView(field);
        page.addView(searchWrap);

        HorizontalScrollView sfScroll = new HorizontalScrollView(this);
        sfScroll.setHorizontalScrollBarEnabled(false);
        final LinearLayout sfRow = new LinearLayout(this);
        sfRow.setOrientation(LinearLayout.HORIZONTAL);
        sfRow.setPadding(UiKit.dp(this, 14), 0, UiKit.dp(this, 14), UiKit.dp(this, 10));
        sfScroll.addView(sfRow);
        page.addView(sfScroll);
        activeSearchResultsBox = resultsBox;
        rebuildSearchFilters(sfRow);

        page.addView(sv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        sv.setOnScrollChangeListener(new View.OnScrollChangeListener() {
        @Override
            public void onScrollChange(View v, int scrollX, int scrollY, int oldScrollX, int oldScrollY) {
                scheduleViewportPrefetch(resultsBox);
                if (searchLoadingMore || searchFeedPage == null) return;
                int contentH = scrollInner.getHeight();
                int viewH = sv.getHeight();
                if (contentH > 0 && (scrollY + viewH) >= (contentH - UiKit.dp(MainActivity.this, 600))) {
                    loadNextSearchPage(resultsBox, searchFooter);
            }
            }
        });

        input.addTextChangedListener(new TextWatcher() {
        @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

        @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (pendingSuggestRunnable != null) mainHandler.removeCallbacks(pendingSuggestRunnable);
                final String q = s != null ? s.toString().trim() : "";
                if (q.isEmpty()) {
                        showRecentSearches(resultsBox, input, searchFooter);
            return;
            }
                if (q.length() < 2) return;
                pendingSuggestRunnable = new Runnable() {
        @Override
        public void run() {
                        YouTubeRepository.fetchSearchSuggestions(q, new YouTubeRepository.Callback<List<String>>() {
        @Override
                            public void onSuccess(List<String> list) {
                                if (list.isEmpty()) return;
                                resultsBox.removeAllViews();
                                int lim = Math.min(8, list.size());
                                for (int i = 0; i < lim; i++) {
                                    final String sug = list.get(i);
                                    resultsBox.addView(UiKit.sheetRow(MainActivity.this, R.drawable.ic_search,
                                            sug, null, null, false, new Runnable() {
        @Override
        public void run() {
                                                    input.setText(sug);
                                                    input.setSelection(sug.length());
                                                    runSearch(sug, resultsBox, searchFooter);
            }
                }));
            }
            }

        @Override
            public void onError(String message) {
            }
        });
            }
    };
                mainHandler.postDelayed(pendingSuggestRunnable, 280);
            }

        @Override
            public void afterTextChanged(Editable s) {
            }
        });

        input.setOnEditorActionListener(new TextView.OnEditorActionListener() {
        @Override
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_SEARCH
                        || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                    String q = input.getText().toString().trim();
                    if (!q.isEmpty()) {
                        runSearch(q, resultsBox, searchFooter);
            }
                        return true;
            }
                return false;
            }
        });

        if (initialQuery != null && !initialQuery.trim().isEmpty()) {
            final String qInit = initialQuery.trim();
            input.setText(qInit);
            input.setSelection(qInit.length());
            if (pendingSuggestRunnable != null) mainHandler.removeCallbacks(pendingSuggestRunnable);
            runSearch(qInit, resultsBox, searchFooter);
        } else {
            showRecentSearches(resultsBox, input, searchFooter);
            input.setCursorVisible(true);
            input.postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (searchOverlayOpen && input.isAttachedToWindow()) {
                        input.requestFocus();
                        try {
                            android.view.inputmethod.InputMethodManager imm =
                                    (android.view.inputmethod.InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                            if (imm != null) imm.showSoftInput(input, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
                        } catch (Throwable ignored) {}
                    }
                }
            }, 120L);
        }
        return page;
            }

    private void showRecentSearches(final LinearLayout box, final EditText input,
                                    final LinearLayout searchFooter) {
        box.removeAllViews();
        List<String> recent = KaiTubeDb.get(this).getRecentSearches();
        if (!recent.isEmpty()) {
            box.addView(UiKit.sectionHeader(this, "Recent searches"));
            for (final String q : recent) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 10), UiKit.dp(this, 10), UiKit.dp(this, 10));

                ImageView ic = UiKit.iconView(this, R.drawable.ic_history, 18, ThemeManager.textMuted(this));
                LinearLayout.LayoutParams iclp = new LinearLayout.LayoutParams(
                        UiKit.dp(this, 18), UiKit.dp(this, 18));
                iclp.setMarginEnd(UiKit.dp(this, 14));
                row.addView(ic, iclp);

                TextView tv = UiKit.label(this, q, 14.5f, ThemeManager.textPrimary(this), UiKit.fontRegular(this));
                tv.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                row.addView(tv);

                ImageView del = UiKit.iconButton(this, R.drawable.ic_close, 15, 32,
                ThemeManager.textMuted(this), new Runnable() {
        @Override
        public void run() {
                                KaiTubeDb.get(MainActivity.this).deleteRecentSearch(q);
                                showRecentSearches(box, input, searchFooter);
            }
        });
                row.addView(del);

                            row.setOnClickListener(new View.OnClickListener() {
        @Override
            public void onClick(View v) {
                        input.setText(q);
                        input.setSelection(q.length());
                        runSearch(q, box, searchFooter);
            }
        });
                box.addView(row);
            }
            }

        box.addView(UiKit.sectionHeader(this, "Trending searches"));
        String[] suggestions = {
                "Android Java ExoPlayer", "Lo-fi study beats", "India travel 4K",
                "Space documentary", "Cricket highlights"
    };
        for (final String s : suggestions) {
            box.addView(UiKit.sheetRow(this, R.drawable.ic_search, s, null, null, false, new Runnable() {
        @Override
        public void run() {
                    input.setText(s);
                    runSearch(s, box, searchFooter);
            }
                }));
            }
            }

    private void runSearch(final String query, final LinearLayout box, final LinearLayout searchFooter) {
        if (pendingSuggestRunnable != null) {
            mainHandler.removeCallbacks(pendingSuggestRunnable);
            pendingSuggestRunnable = null;
            }
        try {
            if (activeSearchInput != null) {
                activeSearchInput.setCursorVisible(false);
                activeSearchInput.clearFocus();
            }
            if (activeSearchPage != null) {
                activeSearchPage.requestFocus();
            }
            android.view.inputmethod.InputMethodManager imm =
                    (android.view.inputmethod.InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            View cf = activeSearchInput != null ? activeSearchInput : getCurrentFocus();
            if (imm != null && cf != null) imm.hideSoftInputFromWindow(cf.getWindowToken(), 0);
        } catch (Throwable ignored) {}
        final int gen = ++searchGeneration;
                        searchFeedPage = null;
        searchSeenIds.clear();
                        cachedSearchItems.clear();
                        cachedSearchChannels.clear();
                        cachedSearchPlaylists.clear();
        searchLoadingMore = true;
        searchFooter.setVisibility(View.GONE);
        if (!ThemeManager.isIncognito(this)) {
            KaiTubeDb.get(this).addRecentSearch(query);
            RecommendationEngine.recordSearchSignal(this, query);
            }

        box.removeAllViews();
        LinearLayout loader = new LinearLayout(this);
        loader.setGravity(Gravity.CENTER);
        loader.setPadding(0, UiKit.dp(this, 60), 0, 0);
        ProgressBar pb = new ProgressBar(this);
        pb.setLayoutParams(new LinearLayout.LayoutParams(UiKit.dp(this, 30), UiKit.dp(this, 30)));
        loader.addView(pb);
        box.addView(loader);

        YouTubeRepository.searchPaged(query, new YouTubeRepository.Callback<KaiTubeModels.FeedPage>() {
        @Override
            public void onSuccess(KaiTubeModels.FeedPage page) {
                if (gen != searchGeneration) return;
                searchLoadingMore = false;
                searchFeedPage = page;
        box.removeAllViews();
                if (page.items.isEmpty() && page.channels.isEmpty() && page.playlists.isEmpty()) {
                    box.addView(buildEmptyState("No results for \"" + query + "\"",
                            "Try different keywords.", null, null));
            return;
            }
                        cachedSearchItems.clear();
                        cachedSearchChannels.clear();
                        cachedSearchPlaylists.clear();
                cachedSearchChannels.addAll(page.channels);
                cachedSearchPlaylists.addAll(page.playlists);
                for (KaiTubeModels.VideoItem item : page.items) {
                    if (searchSeenIds.add(item.id)) {
                        cachedSearchItems.add(item);
            }
            }
                renderFilteredSearchResults(box);
            }

        @Override
            public void onError(String message) {
                if (gen != searchGeneration) return;
                searchLoadingMore = false;
        box.removeAllViews();
                box.addView(buildEmptyState("Search failed", message, null, null));
            }
        });
            }

    private boolean hasMoreSearchPages(KaiTubeModels.FeedPage page) {
        if (page == null || page.exhausted) return false;
        return page.nextPage != null
                || (page.topicSuggestions != null && page.topicSuggestionIndex < page.topicSuggestions.size());
            }

    private void loadNextSearchPage(final LinearLayout box, final LinearLayout searchFooter) {
        if (searchLoadingMore || !hasMoreSearchPages(searchFeedPage)) return;
        final int gen = searchGeneration;
        searchLoadingMore = true;
        if (searchFooter != null) searchFooter.setVisibility(View.VISIBLE);

        YouTubeRepository.fetchNextPage(searchFeedPage, searchSeenIds, new YouTubeRepository.Callback<KaiTubeModels.FeedPage>() {
        @Override
            public void onSuccess(KaiTubeModels.FeedPage next) {
                if (gen != searchGeneration) return;
                searchLoadingMore = false;
                if (searchFooter != null) searchFooter.setVisibility(View.GONE);
                searchFeedPage = next;
                List<KaiTubeModels.VideoItem> newlyAdded = new ArrayList<>();
                for (KaiTubeModels.VideoItem item : next.items) {
                    if (searchSeenIds.add(item.id)) {
                        cachedSearchItems.add(item);
                        if (matchesSearchFilter(item)) {
                            newlyAdded.add(item);
            }
            }
            }
                if ("Most viewed".equals(selectedSearchFilter)) {
                renderFilteredSearchResults(box);
        } else {
                    for (KaiTubeModels.VideoItem v : newlyAdded) {
                        box.addView(VideoCardBuilder.feedCard(MainActivity.this, v, videoActions));
            }
            }
            }

        @Override
            public void onError(String message) {
                if (gen != searchGeneration) return;
                searchLoadingMore = false;
                if (searchFooter != null) searchFooter.setVisibility(View.GONE);
            }
        });
            }


    private void rebuildSearchFilters(final LinearLayout sfRow) {
        sfRow.removeAllViews();
        String[] filters = {
                "All", "Live", "Channels", "Playlists", "Recently uploaded",
                "Watched", "Unwatched", "10+ min", "Most viewed"
        };
        for (final String f : filters) {
            sfRow.addView(UiKit.chip(this, f, f.equals(selectedSearchFilter), new Runnable() {
        @Override
        public void run() {
                    selectedSearchFilter = f;
        rebuildSearchFilters(sfRow);
                    if (activeSearchResultsBox != null
                            && (!cachedSearchItems.isEmpty() || !cachedSearchChannels.isEmpty() || !cachedSearchPlaylists.isEmpty())) {
                        renderFilteredSearchResults(activeSearchResultsBox);
            }
            }
                }));
            }
            }

    private Set<String> loadWatchedVideoIds() {
        Set<String> set = new HashSet<>();
        for (KaiTubeModels.VideoItem h : KaiTubeDb.get(this).getHistory(500)) {
            if (h.id != null && !h.id.isEmpty()) set.add(h.id);
        }
        return set;
    }

    private boolean matchesSearchFilter(KaiTubeModels.VideoItem v) {
        return matchesSearchFilter(v, null);
    }

    private boolean matchesSearchFilter(KaiTubeModels.VideoItem v, Set<String> watchedIds) {
        if (v == null) return false;
        if ("Live".equals(selectedSearchFilter)) return v.isLive;
        if ("Channels".equals(selectedSearchFilter) || "Playlists".equals(selectedSearchFilter)) return false;
        if ("10+ min".equals(selectedSearchFilter) && v.durationSec < 600L) return false;
        if ("Watched".equals(selectedSearchFilter)) {
            Set<String> w = watchedIds != null ? watchedIds : loadWatchedVideoIds();
            return v.id != null && w.contains(v.id);
        }
        if ("Unwatched".equals(selectedSearchFilter)) {
            Set<String> w = watchedIds != null ? watchedIds : loadWatchedVideoIds();
            return v.id == null || !w.contains(v.id);
        }
        return true;
    }

    private void renderFilteredSearchResults(LinearLayout box) {
        box.removeAllViews();

        if ("Channels".equals(selectedSearchFilter)) {
            if (cachedSearchChannels.isEmpty()) {
                box.addView(buildEmptyState("No matching channels", "Try a channel name or switch to All.", null, null));
                return;
            }
            for (final KaiTubeModels.ChannelData ch : cachedSearchChannels) {
                box.addView(VideoCardBuilder.channelSearchCard(this, ch, new Runnable() {
                    @Override
                    public void run() {
                        VideoCardBuilder.openChannel(MainActivity.this, ch.url, ch.name);
                    }
                }));
            }
            return;
        }

        if ("Playlists".equals(selectedSearchFilter)) {
            if (cachedSearchPlaylists.isEmpty()) {
                box.addView(buildEmptyState("No matching playlists", "Try another keyword or switch to All.", null, null));
                return;
            }
            for (final KaiTubeModels.RemotePlaylistItem pl : cachedSearchPlaylists) {
                box.addView(VideoCardBuilder.playlistSearchCard(this, pl, new Runnable() {
                    @Override
                    public void run() {
                        VideoCardBuilder.openRemotePlaylist(MainActivity.this, pl.url, pl.name, pl.thumbnailUrl, pl.uploaderName, pl.uploaderAvatarUrl);
                    }
                }));
            }
            return;
        }

        Set<String> watchedIds = ("Watched".equals(selectedSearchFilter) || "Unwatched".equals(selectedSearchFilter))
                ? loadWatchedVideoIds() : null;
        List<KaiTubeModels.VideoItem> list = new ArrayList<>();
        for (KaiTubeModels.VideoItem v : cachedSearchItems) {
            if (matchesSearchFilter(v, watchedIds)) {
                list.add(v);
            }
        }
        if ("Most viewed".equals(selectedSearchFilter)) {
            Collections.sort(list, new Comparator<KaiTubeModels.VideoItem>() {
                @Override
                public int compare(KaiTubeModels.VideoItem a, KaiTubeModels.VideoItem b) {
                    return Long.compare(b.viewCount, a.viewCount);
                }
            });
        } else if ("Recently uploaded".equals(selectedSearchFilter)) {
            Collections.sort(list, new Comparator<KaiTubeModels.VideoItem>() {
                @Override
                public int compare(KaiTubeModels.VideoItem a, KaiTubeModels.VideoItem b) {
                    return Long.compare(
                            YouTubeRepository.estimateAgeMinutes(a.uploadDate),
                            YouTubeRepository.estimateAgeMinutes(b.uploadDate));
                }
            });
        }

        if ("All".equals(selectedSearchFilter)) {
            if (!cachedSearchPlaylists.isEmpty()) {
                final KaiTubeModels.RemotePlaylistItem topPl = cachedSearchPlaylists.get(0);
                box.addView(VideoCardBuilder.playlistSearchCard(this, topPl, new Runnable() {
                    @Override
                    public void run() {
                        VideoCardBuilder.openRemotePlaylist(MainActivity.this, topPl.url, topPl.name,
                                topPl.thumbnailUrl, topPl.uploaderName, topPl.uploaderAvatarUrl);
                    }
                }));
            }
            int chShown = 0;
            for (final KaiTubeModels.ChannelData ch : cachedSearchChannels) {
                if (chShown++ >= 1) break;
                box.addView(VideoCardBuilder.channelSearchCard(this, ch, new Runnable() {
                    @Override
                    public void run() {
                        VideoCardBuilder.openChannel(MainActivity.this, ch.url, ch.name);
                    }
                }));
            }
            if (cachedSearchPlaylists.size() > 1) {
                final KaiTubeModels.RemotePlaylistItem pl2 = cachedSearchPlaylists.get(1);
                box.addView(VideoCardBuilder.playlistSearchCard(this, pl2, new Runnable() {
                    @Override
                    public void run() {
                        VideoCardBuilder.openRemotePlaylist(MainActivity.this, pl2.url, pl2.name,
                                pl2.thumbnailUrl, pl2.uploaderName, pl2.uploaderAvatarUrl);
                    }
                }));
            }
        }

        if (list.isEmpty() && (!"All".equals(selectedSearchFilter)
                || (cachedSearchChannels.isEmpty() && cachedSearchPlaylists.isEmpty()))) {
            box.addView(buildEmptyState("No matching results", "Switch filter back to All.", null, null));
            return;
        }
        for (KaiTubeModels.VideoItem v : list) {
            box.addView(VideoCardBuilder.feedCard(this, v, videoActions));
            }
        YouTubeRepository.prefetchViewport(list);
        if (hasMoreSearchPages(searchFeedPage) && !searchLoadingMore) {
            box.post(new Runnable() {
        @Override
        public void run() {
                    View p1 = (View) box.getParent();
                    View p2 = p1 != null ? (View) p1.getParent() : null;
                    if (p1 != null && p2 != null && p2.getHeight() > 0 && p1.getHeight() <= p2.getHeight()) {
                        loadNextSearchPage(box, activeSearchFooter);
            }
            }
        });
            }
            }

    // ==================== TAB 4: LIBRARY ====================

    private View buildLibraryView() {
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, 0, 0, UiKit.dp(this, 148));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(UiKit.dp(this, 16), topInsetPx + UiKit.dp(this, 10),
                UiKit.dp(this, 10), UiKit.dp(this, 14));
                currentHeaderView = header;

        TextView title = UiKit.label(this, "Library", 20f,
                ThemeManager.textPrimary(this), UiKit.fontBold(this));
        title.setLetterSpacing(-0.03f);
        title.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        header.addView(title);

        header.addView(UiKit.iconButton(this, R.drawable.ic_settings, 20, 40,
                ThemeManager.textPrimary(this), new Runnable() {
        @Override
        public void run() {
                        openSettings(MainActivity.this);
            }
                }));
        body.addView(header);

        KaiTubeDb db = KaiTubeDb.get(this);

        // Quick Library Cards (History, Downloads, Watch Later) with crisp vector icons
        List<KaiTubeModels.VideoItem> hist = db.getHistory(50);
        List<KaiTubeModels.DownloadItem> dls = db.getDownloads();
        List<KaiTubeModels.PlaylistData> pls = db.getPlaylists();

        body.addView(libraryNavRow(R.drawable.ic_history, "Watch history",
                hist.size() + " videos", new Runnable() {
        @Override
        public void run() {
                        openHistory(MainActivity.this);
            }
                }));
        body.addView(libraryNavRow(R.drawable.ic_download, "Downloads",
                dls.size() + " saved offline", new Runnable() {
        @Override
        public void run() {
                        openDownloads(MainActivity.this);
            }
                }));

        // Playlists section header + New playlist pill
        LinearLayout plHead = new LinearLayout(this);
        plHead.setOrientation(LinearLayout.HORIZONTAL);
        plHead.setGravity(Gravity.CENTER_VERTICAL);
        plHead.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 20), UiKit.dp(this, 16), UiKit.dp(this, 10));

        TextView plLabel = UiKit.label(this, "PLAYLISTS", 11.5f,
                ThemeManager.textMuted(this), UiKit.fontBold(this));
        plLabel.setLetterSpacing(0.06f);
        plLabel.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        plHead.addView(plLabel);

        plHead.addView(UiKit.actionPill(this, R.drawable.ic_plus, "New", false, new Runnable() {
        @Override
        public void run() {
                showCreatePlaylistSheet();
            }
                }));
        body.addView(plHead);

        for (final KaiTubeModels.PlaylistData pl : pls) {
            body.addView(libraryPlaylistCard(pl));
        }

        sv.addView(body);
        return sv;
            }

    private LinearLayout libraryNavRow(int iconRes, String title, String subtitle, final Runnable onClick) {
            LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(UiKit.roundedRect(ThemeManager.surfaceColor(this), UiKit.dp(this, 14),
                1, ThemeManager.lineColor(this)));
        card.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 13), UiKit.dp(this, 12), UiKit.dp(this, 13));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        clp.setMargins(UiKit.dp(this, 14), 0, UiKit.dp(this, 14), UiKit.dp(this, 8));
        card.setLayoutParams(clp);

        FrameLayout icWrap = new FrameLayout(this);
        icWrap.setBackground(UiKit.roundedRect(ThemeManager.surface2Color(this), UiKit.dp(this, 10), 0, 0));
        icWrap.setLayoutParams(new LinearLayout.LayoutParams(UiKit.dp(this, 38), UiKit.dp(this, 38)));
        ImageView iv = UiKit.iconView(this, iconRes, 19, ThemeManager.textPrimary(this));
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(UiKit.dp(this, 19), UiKit.dp(this, 19));
        ilp.gravity = Gravity.CENTER;
        icWrap.addView(iv, ilp);
        card.addView(icWrap);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tlp.setMarginStart(UiKit.dp(this, 13));
        col.setLayoutParams(tlp);
        col.addView(UiKit.label(this, title, 14.5f, ThemeManager.textPrimary(this), UiKit.fontSemiBold(this)));
        TextView sub = UiKit.label(this, subtitle, 12f, ThemeManager.textMuted(this), UiKit.fontRegular(this));
        sub.setPadding(0, UiKit.dp(this, 2), 0, 0);
        col.addView(sub);
        card.addView(col);

        card.addView(UiKit.iconView(this, R.drawable.ic_chevron_right, 18, ThemeManager.textMuted(this)));
        card.setOnClickListener(new View.OnClickListener() {
        @Override
            public void onClick(View v) {
                onClick.run();
            }
        });
        return card;
            }

    private LinearLayout libraryPlaylistCard(final KaiTubeModels.PlaylistData pl) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(UiKit.roundedRect(ThemeManager.surfaceColor(this), UiKit.dp(this, 14),
                1, ThemeManager.lineColor(this)));
        card.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 10), UiKit.dp(this, 6), UiKit.dp(this, 10));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        clp.setMargins(UiKit.dp(this, 14), 0, UiKit.dp(this, 14), UiKit.dp(this, 9));
        card.setLayoutParams(clp);

        // Small 16:9 rounded thumbnail card (96dp x 56dp) with video count badge
        final int thumbW = UiKit.dp(this, 96);
        final int thumbH = UiKit.dp(this, 56);
        final int thumbRad = UiKit.dp(this, 9);
        FrameLayout thumbWrap = new FrameLayout(this);
        thumbWrap.setBackgroundColor(ThemeManager.surface2Color(this));
        thumbWrap.setClipToOutline(true);
        thumbWrap.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), thumbRad);
            }
        });
        thumbWrap.setLayoutParams(new LinearLayout.LayoutParams(thumbW, thumbH));

        if (pl.coverUrl != null && !pl.coverUrl.isEmpty()) {
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            thumbWrap.addView(iv, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            ImageLoader.load(iv, pl.coverUrl);
        } else {
            ImageView ph = UiKit.iconView(this, R.drawable.ic_bookmark_filled, 22, ThemeManager.textMuted(this));
            FrameLayout.LayoutParams phLp = new FrameLayout.LayoutParams(UiKit.dp(this, 22), UiKit.dp(this, 22));
            phLp.gravity = Gravity.CENTER;
            thumbWrap.addView(ph, phLp);
        }

        LinearLayout countPill = new LinearLayout(this);
        countPill.setOrientation(LinearLayout.HORIZONTAL);
        countPill.setGravity(Gravity.CENTER_VERTICAL);
        countPill.setBackground(UiKit.roundedRect(0xCC0A0A0E, UiKit.dp(this, 5), 0, 0));
        countPill.setPadding(UiKit.dp(this, 5), UiKit.dp(this, 2), UiKit.dp(this, 5), UiKit.dp(this, 2));
        ImageView qIc = UiKit.iconView(this, R.drawable.ic_queue, 10, 0xFFFFFFFF);
        LinearLayout.LayoutParams qLp = new LinearLayout.LayoutParams(UiKit.dp(this, 10), UiKit.dp(this, 10));
        qLp.setMarginEnd(UiKit.dp(this, 3));
        countPill.addView(qIc, qLp);
        countPill.addView(UiKit.label(this, String.valueOf(pl.videoCount), 9.5f, 0xFFFFFFFF, UiKit.fontSemiBold(this)));
        FrameLayout.LayoutParams cpLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        cpLp.gravity = Gravity.BOTTOM | Gravity.END;
        cpLp.setMargins(0, 0, UiKit.dp(this, 4), UiKit.dp(this, 4));
        thumbWrap.addView(countPill, cpLp);
        card.addView(thumbWrap);

        // Title + subtitle
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tlp.setMarginStart(UiKit.dp(this, 12));
        tlp.setMarginEnd(UiKit.dp(this, 4));
        col.setLayoutParams(tlp);

        TextView titleTv = UiKit.label(this, pl.name, 14f,
                ThemeManager.textPrimary(this), UiKit.fontSemiBold(this));
        titleTv.setMaxLines(2);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(titleTv);

        String subTxt = pl.videoCount + (pl.videoCount == 1 ? " video" : " videos");
        TextView subTv = UiKit.label(this, subTxt, 12f,
                ThemeManager.textMuted(this), UiKit.fontRegular(this));
        subTv.setPadding(0, UiKit.dp(this, 3), 0, 0);
        col.addView(subTv);
        card.addView(col);

        // 3-dot options button (Open / Remove playlist)
        ImageView moreBtn = UiKit.iconButton(this, R.drawable.ic_more, 17, 36,
                ThemeManager.textMuted(this), new Runnable() {
                    @Override
                    public void run() {
                        showLibraryPlaylistMenu(pl);
                    }
                });
        card.addView(moreBtn);

        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(MainActivity.this, PlaylistActivity.class);
                i.putExtra(PlaylistActivity.EXTRA_PLAYLIST_ID, pl.id);
                i.putExtra(PlaylistActivity.EXTRA_PLAYLIST_NAME, pl.name);
                if (pl.coverUrl != null && !pl.coverUrl.isEmpty()) {
                    i.putExtra(PlaylistActivity.EXTRA_THUMB, pl.coverUrl);
                }
                openPlaylist(MainActivity.this, i);
            }
        });
        AnimKit.applyPressScale(card);
        return card;
    }

    private void showLibraryPlaylistMenu(final KaiTubeModels.PlaylistData pl) {
        String subTxt = pl.videoCount + (pl.videoCount == 1 ? " video" : " videos");
        UiKit.showBottomSheet(this, pl.name, subTxt, new UiKit.SheetContentBuilder() {
            @Override
            public void build(LinearLayout content, final Dialog dialog) {
                content.addView(UiKit.sheetRow(MainActivity.this, R.drawable.ic_play, "Open playlist", null, null, false, new Runnable() {
                    @Override
                    public void run() {
                        dialog.dismiss();
                        Intent i = new Intent(MainActivity.this, PlaylistActivity.class);
                        i.putExtra(PlaylistActivity.EXTRA_PLAYLIST_ID, pl.id);
                        i.putExtra(PlaylistActivity.EXTRA_PLAYLIST_NAME, pl.name);
                        if (pl.coverUrl != null && !pl.coverUrl.isEmpty()) {
                            i.putExtra(PlaylistActivity.EXTRA_THUMB, pl.coverUrl);
                        }
                        openPlaylist(MainActivity.this, i);
                    }
                }));
                content.addView(UiKit.sheetRow(MainActivity.this, R.drawable.ic_trash, "Remove playlist", null, null, true, new Runnable() {
                    @Override
                    public void run() {
                        dialog.dismiss();
                        KaiTubeDb.get(MainActivity.this).deletePlaylist(pl.id);
                        Toast.makeText(MainActivity.this, "Removed \"" + pl.name + "\"", Toast.LENGTH_SHORT).show();
                        selectTab(TAB_LIBRARY);
                    }
                }));
            }
        });
    }

    // ==================== CUSTOM KAITUBE GLASS BOTTOM SHEETS (ZERO AlertDialog!) ====================

    private void showVideoMenu(final KaiTubeModels.VideoItem item) {
        DownloadPickerHelper.showVideoActionMenu(this, item, new Runnable() {
            @Override
            public void run() {
                pruneExcludedFromHomeUi();
            }
        });
    }

    private void pruneExcludedFromHomeUi() {
        List<KaiTubeModels.VideoItem> curList = sessionHomeItems.get(selectedChip);
        if (curList != null) {
            FeedBrainStore.filterExclusions(this, curList);
            YouTubeRepository.saveHomeFeedCache(this, selectedChip, curList);
        }
        if (activeHomeFeedContainer == null) return;
        for (int i = activeHomeFeedContainer.getChildCount() - 1; i >= 0; i--) {
            final View child = activeHomeFeedContainer.getChildAt(i);
            Object tag = child.getTag();
            if (tag instanceof KaiTubeModels.VideoItem
                    && FeedBrainStore.isHidden(this, (KaiTubeModels.VideoItem) tag)) {
                child.animate().alpha(0f).scaleY(0.88f).setDuration(180L).withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        if (activeHomeFeedContainer != null && child.getParent() == activeHomeFeedContainer) {
                            activeHomeFeedContainer.removeView(child);
                        }
                    }
                }).start();
            }
        }
    }

    private void refreshContinueWatchingRail(boolean forceRebuild) {
        if (activeContinueRailWrap == null) return;

        List<KaiTubeModels.VideoItem> history = KaiTubeDb.get(this).getHistory(40);
        List<KaiTubeModels.VideoItem> unfinished = new ArrayList<>();
        StringBuilder sigSb = new StringBuilder();
        for (KaiTubeModels.VideoItem v : history) {
            if (v == null || v.isLive || v.durationSec < 30L) continue;
            if (v.resumePosMs < 15000L) continue;
            float frac = (float) v.resumePosMs / (float) (v.durationSec * 1000L);
            if (frac >= 0.92f) continue;
            unfinished.add(v);
            sigSb.append(v.id).append(':').append(v.resumePosMs / 1000L).append('|');
            if (unfinished.size() >= 12) break;
            }
        String newSig = sigSb.toString();
        if (!forceRebuild && newSig.equals(lastContinueWatchingSig) && activeContinueRailWrap.getChildCount() > 0) {
            return;
            }
        lastContinueWatchingSig = newSig;
        activeContinueRailWrap.removeAllViews();

        if (unfinished.isEmpty()) {
            activeContinueRailWrap.setVisibility(View.GONE);
            return;
            }
        activeContinueRailWrap.setVisibility(View.VISIBLE);

        // Section Header: Continue watching + See all
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 4), UiKit.dp(this, 14), UiKit.dp(this, 8));

        TextView title = UiKit.label(this, "Continue watching", 15f,
                ThemeManager.textPrimary(this), UiKit.fontBold(this));
        header.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView seeAll = UiKit.label(this, "History", 12.5f,
                    ThemeManager.accent(this), UiKit.fontSemiBold(this));
        seeAll.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 4), UiKit.dp(this, 2), UiKit.dp(this, 4));
        seeAll.setOnClickListener(new View.OnClickListener() {
        @Override
            public void onClick(View v) {
                        openHistory(MainActivity.this);
            }
        });
        header.addView(seeAll);
        activeContinueRailWrap.addView(header);

        HorizontalScrollView hsv = new HorizontalScrollView(this) {
            private float downX, downY;
        @Override
            public boolean onInterceptTouchEvent(MotionEvent ev) {
                int a = ev.getActionMasked();
                if (a == MotionEvent.ACTION_DOWN) {
                    downX = ev.getRawX();
                    downY = ev.getRawY();
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                } else if (a == MotionEvent.ACTION_MOVE) {
                    float dx = Math.abs(ev.getRawX() - downX);
                    float dy = Math.abs(ev.getRawY() - downY);
                    if (dy > dx * 1.4f && dy > UiKit.dp(getContext(), 14)) {
                        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                    } else if (dx > UiKit.dp(getContext(), 6)) {
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            }
                } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
            }
                return super.onInterceptTouchEvent(ev);
            }
    };
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(UiKit.dp(this, 14), 0, UiKit.dp(this, 14), UiKit.dp(this, 14));

        for (final KaiTubeModels.VideoItem item : unfinished) {
            row.addView(VideoCardBuilder.continueWatchingCard(this, item,
                    new Runnable() {
        @Override
        public void run() {
            VideoCardBuilder.openPlayer(MainActivity.this, item);
            }
                    },
                    new Runnable() {
        @Override
        public void run() {
                            UiKit.showBottomSheet(MainActivity.this, item.title, "Continue watching",
                                    new UiKit.SheetContentBuilder() {
        @Override
                                        public void build(LinearLayout b, final Dialog d) {
                                            b.addView(UiKit.sheetRow(MainActivity.this, R.drawable.ic_download,
                                                    "Download", "Choose video quality or audio", null, false, new Runnable() {
        @Override
        public void run() {
                                                            d.dismiss();
                                                            DownloadPickerHelper.showQuickDownloadSheet(MainActivity.this, item);
            }
                }));
                                            b.addView(UiKit.sheetRow(MainActivity.this, R.drawable.ic_trash,
                                                    "Remove from Continue watching", "Clears this video from history", null, false, new Runnable() {
        @Override
        public void run() {
                                                            KaiTubeDb.get(MainActivity.this).deleteHistoryItem(item.id);
                                                            d.dismiss();
        refreshContinueWatchingRail(true);
            }
                }));
            }
        });
            }
                }));
            }
        hsv.addView(row);
        activeContinueRailWrap.addView(hsv);
        activeContinueRailWrap.addView(UiKit.divider(this));
            }

    private void showCreatePlaylistSheet() {
        UiKit.showInputSheet(this, "New playlist", "Enter playlist name", "Create", new UiKit.OnTextSubmit() {
        @Override
            public void onSubmit(String text) {
                KaiTubeDb.get(MainActivity.this).createPlaylist(text);
                selectTab(TAB_LIBRARY);
            }
        });
            }

    // ==================== EMPTY & OFFLINE STATES ====================

    private LinearLayout buildOfflineState() {
        return buildEmptyState("You are offline",
                "Check your internet connection or watch your saved offline videos.",
                "Open Downloads", new Runnable() {
        @Override
        public void run() {
                        openDownloads(MainActivity.this);
            }
        });
            }

    private LinearLayout buildEmptyState(String title, String subtitle, String btnText, final Runnable action) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(UiKit.dp(this, 32), UiKit.dp(this, 68), UiKit.dp(this, 32), UiKit.dp(this, 32));

        TextView t = UiKit.label(this, title, 16.5f, ThemeManager.textPrimary(this), UiKit.fontBold(this));
        t.setGravity(Gravity.CENTER);
        box.addView(t);

        if (subtitle != null && !subtitle.isEmpty()) {
            TextView s = UiKit.label(this, subtitle, 13f, ThemeManager.textMuted(this), UiKit.fontRegular(this));
            s.setGravity(Gravity.CENTER);
            s.setPadding(0, UiKit.dp(this, 8), 0, UiKit.dp(this, 20));
            box.addView(s);
            }

        if (btnText != null && action != null) {
            TextView btn = UiKit.label(this, btnText, 13.5f, ThemeManager.onAccentColor(this), UiKit.fontBold(this));
            btn.setGravity(Gravity.CENTER);
            btn.setBackground(UiKit.roundedRect(ThemeManager.accent(this), UiKit.dp(this, 12), 0, 0));
            btn.setPadding(UiKit.dp(this, 24), UiKit.dp(this, 12), UiKit.dp(this, 24), UiKit.dp(this, 12));
            btn.setOnClickListener(new View.OnClickListener() {
        @Override
            public void onClick(View v) {
                    action.run();
            }
        });
            box.addView(btn);
            }
        return box;
            }

    private boolean isOnline() {
        ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) return true;
        Network net = cm.getActiveNetwork();
        if (net == null) return false;
        NetworkCapabilities caps = cm.getNetworkCapabilities(net);
        return caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
            }
            }
