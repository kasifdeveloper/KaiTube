package com.kaitube;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import java.io.File;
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
import java.util.Set;

/**
 * KaiTube v2.0 Main Hub - pixel-matched to KaiTube-UI-Design.html:
 *  - Infinite-scroll pagination on Home and Search (never stops loading on scroll)
 *  - Real non-Live VOD feed on All/Trending/Categories + explicit Live chip
 *  - Crisp 24x24 vector icons everywhere (zero emojis, zero system AlertDialogs)
 *  - Exact 54dp appbar, 62dp floating glass bottom nav, custom glass bottom sheets
 */
public class MainActivity extends Activity {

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

    private FrameLayout root;
    private FrameLayout contentHost;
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
            if (miniPlayerWrap != null && miniPlayerWrap.getVisibility() == View.VISIBLE) {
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
    private LinearLayout activeHomeLoadMoreFooter;
    private ScrollView activeHomeScrollView;

    private KaiTubeModels.FeedPage searchFeedPage;
    private final Set<String> searchSeenIds = new HashSet<>();
    private boolean searchLoadingMore = false;
    private int searchGeneration = 0;
    private String selectedSearchFilter = "All";
    private final List<KaiTubeModels.VideoItem> cachedSearchItems = new ArrayList<>();
    private final List<KaiTubeModels.ChannelData> cachedSearchChannels = new ArrayList<>();
    private LinearLayout activeSearchResultsBox;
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

        buildMiniPlayerBar();
        buildBottomNav();
        setupInsets();
        setContentView(root);

        visualSignature = currentVisualSignature();
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1001);
        }
        int initTab = getIntent() != null ? getIntent().getIntExtra("open_tab", TAB_HOME) : TAB_HOME;
        selectTab(initTab >= 0 && initTab <= 3 ? initTab : TAB_HOME);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null) {
            int openTab = intent.getIntExtra("open_tab", -1);
            if (openTab >= 0 && openTab <= 3) {
                searchOverlayOpen = false;
                selectTab(openTab);
            }
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (searchOverlayOpen) {
            searchOverlayOpen = false;
            selectTab(activeTab);
            return;
        }
        super.onBackPressed();
    }

    private String currentVisualSignature() {
        return ThemeManager.getThemeMode(this) + "|" + ThemeManager.getAccentIndex(this)
                + "|" + ThemeManager.cardCornerDp(this);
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
        refreshMiniPlayer();
        mainHandler.removeCallbacks(miniPlayerTicker);
        mainHandler.postDelayed(miniPlayerTicker, 1000);
    }

    @Override
    protected void onPause() {
        super.onPause();
        mainHandler.removeCallbacks(miniPlayerTicker);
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
        miniPlayerWrap.setBackgroundColor(0xFF0B0B0F);
        miniPlayerWrap.setElevation(UiKit.dp(this, 14));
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
        miniPlayBtn.setColorFilter(0xFFFFFFFF, PorterDuff.Mode.SRC_IN);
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
        closeBtn.setColorFilter(0xFFFFFFFF, PorterDuff.Mode.SRC_IN);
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
                            float cx = miniPlayerWrap.getTranslationX() + oldW * 0.5f;
                            float cy = miniPlayerWrap.getTranslationY() + oldH * 0.5f;

                            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) miniPlayerWrap.getLayoutParams();
                            lp.width = newW;
                            lp.height = newH;
                            miniPlayerWrap.setLayoutParams(lp);

                            float minX = marginX;
                            float maxX = Math.max(minX, parentW - newW - marginX);
                            float minY = topInsetPx + UiKit.dp(MainActivity.this, 8);
                            float maxY = Math.max(minY, parentH - newH - UiKit.dp(MainActivity.this, 84) - bottomInsetPx);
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
                        float maxY = Math.max(minY, parentH - v.getHeight() - UiKit.dp(MainActivity.this, 84) - bottomInsetPx);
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
                        float botLimit = parentH - v.getHeight() - UiKit.dp(MainActivity.this, 84) - bottomInsetPx;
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
        float botY = Math.max(topY, parentH - h - UiKit.dp(this, 84) - bottomInsetPx);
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

    private void refreshMiniPlayer() {
        PlayerEngine engine = PlayerEngine.get(this);
        KaiTubeModels.VideoItem cur = engine.getCurrentVideo();
        if (cur == null) {
            miniPlayerWrap.setVisibility(View.GONE);
            miniPositioned = false;
            return;
        }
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
        if (tab == TAB_HOME) {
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
                        startActivity(new Intent(MainActivity.this, SettingsActivity.class));
                        AnimKit.transitionPush(MainActivity.this);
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
                loadHomeFeed(feedContainer, loadMoreFooter, true);
            }
        });
        page.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        activeHomeFeedContainer = feedContainer;
        activeHomeLoadMoreFooter = loadMoreFooter;
        activeHomeScrollView = scroll;
        final float[] pullStartY = {-1f};
        scroll.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent ev) {
                int act = ev.getActionMasked();
                if (act == MotionEvent.ACTION_DOWN && scroll.getScrollY() == 0) {
                    pullStartY[0] = ev.getRawY();
                } else if (act == MotionEvent.ACTION_UP && pullStartY[0] > 0) {
                    float dy = ev.getRawY() - pullStartY[0];
                    pullStartY[0] = -1f;
                    if (scroll.getScrollY() == 0 && dy > UiKit.dp(MainActivity.this, 95) && !homeLoadingMore) {
                        Toast.makeText(MainActivity.this, "Refreshing feed...", Toast.LENGTH_SHORT).show();
                        savedHomeScrollY = 0;
                        loadHomeFeed(feedContainer, loadMoreFooter, true);
                    }
                } else if (act == MotionEvent.ACTION_CANCEL) {
                    pullStartY[0] = -1f;
                }
                return false;
            }
        });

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

    private void rebuildChipsAndLoad(final LinearLayout chipsRow, final LinearLayout feedContainer,
                                     final LinearLayout loadMoreFooter, final ScrollView scroll) {
        chipsRow.removeAllViews();
        for (final String chip : HOME_CHIPS) {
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
                    homeSeenIds.add(item.id);
                    feedContainer.addView(VideoCardBuilder.feedCard(MainActivity.this, item, videoActions));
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
            if (!diskCached.isEmpty()) {
                showedDiskCache[0] = true;
                for (KaiTubeModels.VideoItem item : diskCached) {
                    feedContainer.addView(VideoCardBuilder.feedCard(MainActivity.this, item, videoActions));
                }
                YouTubeRepository.prefetchViewport(diskCached);
            }
        }
        if (!showedDiskCache[0]) {
            addVideoListSkeleton(feedContainer, 4);
        }

        YouTubeRepository.fetchHomeFeed(this, selectedChip, new YouTubeRepository.Callback<KaiTubeModels.FeedPage>() {
            @Override
            public void onSuccess(KaiTubeModels.FeedPage page) {
                if (gen != homeGeneration) return;
                homeLoadingMore = false;
                homeFeedPage = page;
                feedContainer.removeAllViews();

                if (page.items.isEmpty()) {
                    feedContainer.addView(buildEmptyState("No videos found",
                            "Try another topic chip or pull fresh results.", "Retry", new Runnable() {
                                @Override
                                public void run() {
                                    loadHomeFeed(feedContainer, loadMoreFooter, true);
                                }
                            }));
                    return;
                }

                List<KaiTubeModels.VideoItem> savedList = new ArrayList<>();
                int cardIdx = 0;
                for (KaiTubeModels.VideoItem item : page.items) {
                    homeSeenIds.add(item.id);
                    savedList.add(item);
                    View card = VideoCardBuilder.feedCard(MainActivity.this, item, videoActions);
                    feedContainer.addView(card);
                    AnimKit.animateCardEntrance(card, cardIdx++);
                }
                sessionHomeItems.put(selectedChip, savedList);
                sessionHomePages.put(selectedChip, page);
                YouTubeRepository.saveHomeFeedCache(MainActivity.this, selectedChip, savedList);
                YouTubeRepository.prefetchViewport(savedList);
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
                for (KaiTubeModels.VideoItem item : next.items) {
                    if (homeSeenIds.add(item.id)) {
                        savedList.add(item);
                        feedContainer.addView(VideoCardBuilder.feedCard(MainActivity.this, item, videoActions));
                    }
                }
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
        searchOverlayOpen = true;
        contentHost.removeAllViews();
        View sv = buildSearchView();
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
        private float startY = -1f;
        private boolean ready = false;
        private boolean pulling = false;
        private boolean hapticFired = false;

        PullToRefreshScrollView(Context ctx) {
            super(ctx);
        }

        void bindPullToRefresh(LinearLayout bar, Handler h, Runnable refreshAction) {
            this.ptrBar = bar;
            this.handler = h;
            this.onRefresh = refreshAction;
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent ev) {
            if (ptrBar != null && onRefresh != null) {
                int act = ev.getActionMasked();
                int triggerPx = UiKit.dp(getContext(), 64);
                if (act == MotionEvent.ACTION_DOWN) {
                    startY = (getScrollY() <= 0) ? ev.getRawY() : -1f;
                    ready = false;
                    pulling = false;
                    hapticFired = false;
                } else if (act == MotionEvent.ACTION_MOVE) {
                    if (getScrollY() <= 0 && startY < 0f) {
                        startY = ev.getRawY();
                    }
                    if (getScrollY() <= 0 && startY >= 0f) {
                        float dy = ev.getRawY() - startY;
                        if (dy > UiKit.dp(getContext(), 18)) {
                            pulling = true;
                            ptrBar.setVisibility(View.VISIBLE);
                            TextView tv = (TextView) ptrBar.getChildAt(1);
                            if (dy >= triggerPx) {
                                ready = true;
                                tv.setText("Release to refresh");
                                tv.setTextColor(ThemeManager.accent(getContext()));
                                if (!hapticFired) {
                                    hapticFired = true;
                                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                                }
                            } else {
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
                    startY = -1f;
                    ready = false;
                    pulling = false;
                    hapticFired = false;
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
                        startActivity(new Intent(MainActivity.this, SettingsActivity.class));
                        AnimKit.transitionPush(MainActivity.this);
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
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);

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
                        searchFeedPage = null;
                        cachedSearchItems.clear();
                        cachedSearchChannels.clear();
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

        showRecentSearches(resultsBox, input, searchFooter);
        return page;
    }

    private void showRecentSearches(final LinearLayout box, final EditText input,
                                    final LinearLayout searchFooter) {
        box.removeAllViews();
        List<String> recent = KaiTubeDb.get(this).getRecentSearches();
        if (!recent.isEmpty()) {
            box.addView(UiKit.sectionHeader(this, "Recent searches"));
            for (final String q : recent) {
                box.addView(UiKit.sheetRow(this, R.drawable.ic_history, q, null, null, false, new Runnable() {
                    @Override
                    public void run() {
                        input.setText(q);
                        runSearch(q, box, searchFooter);
                    }
                }));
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
            android.view.inputmethod.InputMethodManager imm =
                    (android.view.inputmethod.InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            View cf = getCurrentFocus();
            if (imm != null && cf != null) imm.hideSoftInputFromWindow(cf.getWindowToken(), 0);
        } catch (Throwable ignored) {}
        final int gen = ++searchGeneration;
        searchFeedPage = null;
        searchSeenIds.clear();
        cachedSearchItems.clear();
        cachedSearchChannels.clear();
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
                if (page.items.isEmpty() && page.channels.isEmpty()) {
                    box.addView(buildEmptyState("No results for \"" + query + "\"",
                            "Try different keywords.", null, null));
                    return;
                }
                cachedSearchItems.clear();
                cachedSearchChannels.clear();
                cachedSearchChannels.addAll(page.channels);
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
        String[] filters = {"All", "Today", "This week", "10+ min", "Most viewed"};
        for (final String f : filters) {
            sfRow.addView(UiKit.chip(this, f, f.equals(selectedSearchFilter), new Runnable() {
                @Override
                public void run() {
                    selectedSearchFilter = f;
                    rebuildSearchFilters(sfRow);
                    if (activeSearchResultsBox != null && !cachedSearchItems.isEmpty()) {
                        renderFilteredSearchResults(activeSearchResultsBox);
                    }
                }
            }));
        }
    }

    private boolean matchesSearchFilter(KaiTubeModels.VideoItem v) {
        if (v == null) return false;
        if ("Today".equals(selectedSearchFilter) && YouTubeRepository.estimateAgeMinutes(v.uploadDate) > 1440L) return false;
        if ("This week".equals(selectedSearchFilter) && YouTubeRepository.estimateAgeMinutes(v.uploadDate) > 10080L) return false;
        if ("10+ min".equals(selectedSearchFilter) && v.durationSec < 600L) return false;
        return true;
    }

    private void renderFilteredSearchResults(LinearLayout box) {
        box.removeAllViews();
        List<KaiTubeModels.VideoItem> list = new ArrayList<>();
        for (KaiTubeModels.VideoItem v : cachedSearchItems) {
            if (matchesSearchFilter(v)) {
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
        }
        if ("All".equals(selectedSearchFilter) && !cachedSearchChannels.isEmpty()) {
            for (final KaiTubeModels.ChannelData ch : cachedSearchChannels) {
                box.addView(VideoCardBuilder.channelSearchCard(this, ch, new Runnable() {
                    @Override
                    public void run() {
                        VideoCardBuilder.openChannel(MainActivity.this, ch.url, ch.name);
                    }
                }));
            }
        }
        if (list.isEmpty() && (!"All".equals(selectedSearchFilter) || cachedSearchChannels.isEmpty())) {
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
                        startActivity(new Intent(MainActivity.this, SettingsActivity.class));
                        AnimKit.transitionPush(MainActivity.this);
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
                        startActivity(new Intent(MainActivity.this, HistoryActivity.class));
                        AnimKit.transitionPush(MainActivity.this);
                    }
                }));
        body.addView(libraryNavRow(R.drawable.ic_download, "Downloads",
                dls.size() + " saved offline", new Runnable() {
                    @Override
                    public void run() {
                        startActivity(new Intent(MainActivity.this, DownloadsActivity.class));
                        AnimKit.transitionPush(MainActivity.this);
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
            body.addView(libraryNavRow(R.drawable.ic_bookmark, pl.name,
                    pl.videoCount + " videos", new Runnable() {
                        @Override
                        public void run() {
                            Intent i = new Intent(MainActivity.this, PlaylistActivity.class);
                            i.putExtra(PlaylistActivity.EXTRA_PLAYLIST_ID, pl.id);
                            i.putExtra(PlaylistActivity.EXTRA_PLAYLIST_NAME, pl.name);
                            startActivity(i);
                            AnimKit.transitionPush(MainActivity.this);
                        }
                    }));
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

    // ==================== CUSTOM KAITUBE GLASS BOTTOM SHEETS (ZERO AlertDialog!) ====================

    private void showVideoMenu(final KaiTubeModels.VideoItem item) {
        UiKit.showBottomSheet(this, item.title, item.channelName, new UiKit.SheetContentBuilder() {
            @Override
            public void build(LinearLayout body, final Dialog dialog) {
                body.addView(UiKit.sheetRow(MainActivity.this, R.drawable.ic_queue,
                        "Play next in queue", null, null, false, new Runnable() {
                            @Override
                            public void run() {
                                PlayerEngine.get(MainActivity.this).enqueue(item);
                                Toast.makeText(MainActivity.this, "Added to Up Next", Toast.LENGTH_SHORT).show();
                                dialog.dismiss();
                            }
                        }));
                body.addView(UiKit.sheetRow(MainActivity.this, R.drawable.ic_bookmark,
                        "Save to Watch Later", null, null, false, new Runnable() {
                            @Override
                            public void run() {
                                KaiTubeDb db = KaiTubeDb.get(MainActivity.this);
                                List<KaiTubeModels.PlaylistData> pls = db.getPlaylists();
                                long wlId = pls.isEmpty() ? db.createPlaylist("Watch Later") : pls.get(0).id;
                                db.addToPlaylist(wlId, item);
                                Toast.makeText(MainActivity.this, "Saved to Watch Later", Toast.LENGTH_SHORT).show();
                                dialog.dismiss();
                            }
                        }));
                body.addView(UiKit.sheetRow(MainActivity.this, R.drawable.ic_subs,
                        "Go to channel", item.channelName, null, false, new Runnable() {
                            @Override
                            public void run() {
                                dialog.dismiss();
                                VideoCardBuilder.openChannel(MainActivity.this, item.channelUrl, item.channelName);
                            }
                        }));
                body.addView(UiKit.sheetRow(MainActivity.this, R.drawable.ic_share,
                        "Share video link", null, null, false, new Runnable() {
                            @Override
                            public void run() {
                                dialog.dismiss();
                                Intent share = new Intent(Intent.ACTION_SEND);
                                share.setType("text/plain");
                                share.putExtra(Intent.EXTRA_TEXT, item.title + "\n" + item.url);
                                startActivity(Intent.createChooser(share, "Share video"));
                            }
                        }));
            }
        });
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
                        startActivity(new Intent(MainActivity.this, DownloadsActivity.class));
                        AnimKit.transitionPush(MainActivity.this);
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
            TextView btn = UiKit.label(this, btnText, 13.5f, 0xFFFFFFFF, UiKit.fontBold(this));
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
