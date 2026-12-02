package com.kaitube;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Premium 3-step Editorial Matte Onboarding for KaiTube (Open-Source):
 *   Step 1: Brand Hero & Core Capabilities
 *   Step 2: Live Appearance (Dark / OLED / Light) & Default Playback Quality
 *   Step 3: On-Device Interest Picker (Neuro Feed Seed)
 * Strictly solid matte surfaces, 1dp hairline borders, zero glows, zero gradients.
 */
public class OnboardingActivity extends Activity {

    private static final String[] TOPICS = {
            "Programming", "Music", "Cricket", "Tech",
            "Science", "Gaming", "Films", "Travel",
            "Podcasts", "Finance", "Cooking", "News",
            "Fitness", "History", "Design", "Documentaries"
    };

    private static final int[] QUALITY_VALUES = {720, 1080, 1440, 2160};
    private static final String[] QUALITY_TITLES = {"720p HD", "1080p Full HD", "1440p 2K", "2160p 4K"};
    private static final String[] QUALITY_SUBS = {
            "Data saver", "Balanced & crisp", "Sharp detail", "Ultra HD 60fps"
    };

    private final Set<String> selected = new HashSet<>();
    private LinearLayout root;
    private int currentStep = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ThemeManager.styleWindow(this);

        selected.add("Programming");
        selected.add("Music");
        selected.add("Tech");

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(ThemeManager.bgColor(this));
        setContentView(root);

        showStep(0);
    }

    @Override
    public void onBackPressed() {
        if (currentStep > 0) {
            showStep(currentStep - 1);
        } else {
            super.onBackPressed();
        }
    }

    private void showStep(int step) {
        currentStep = step;
        root.setBackgroundColor(ThemeManager.bgColor(this));
        if (step == 0) {
            showWelcomeStep();
        } else if (step == 1) {
            showPersonalizeStep();
        } else {
            showInterestsStep();
        }
    }

    // ==================== SHARED TOP BAR & PROGRESS PILLS ====================

    private LinearLayout buildTopBar(int stepIndex, boolean showBack) {
        int padX = UiKit.dp(this, 20);
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(padX, UiKit.statusBarHeight(this) + UiKit.dp(this, 12), padX, UiKit.dp(this, 8));

        if (showBack) {
            ImageView back = UiKit.iconButton(this, R.drawable.ic_back, 19, 36,
                    ThemeManager.textPrimary(this), new Runnable() {
                        @Override
                        public void run() {
                            showStep(currentStep - 1);
                        }
                    });
            back.setBackground(UiKit.roundedRect(
                    ThemeManager.surfaceColor(this), UiKit.dp(this, 10), 1, ThemeManager.lineColor(this)));
            top.addView(back);
        } else {
            TextView stepTag = UiKit.label(this, "OPEN SOURCE", 10.5f,
                    ThemeManager.textMuted(this), UiKit.fontBold(this));
            stepTag.setLetterSpacing(0.10f);
            stepTag.setBackground(UiKit.roundedRect(
                    ThemeManager.surfaceColor(this), UiKit.dp(this, 8), 1, ThemeManager.lineColor(this)));
            stepTag.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 5), UiKit.dp(this, 10), UiKit.dp(this, 5));
            top.addView(stepTag);
        }

        // Centered 3-pill step indicator
        LinearLayout dots = new LinearLayout(this);
        dots.setOrientation(LinearLayout.HORIZONTAL);
        dots.setGravity(Gravity.CENTER);
        dots.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        for (int i = 0; i < 3; i++) {
            View dot = new View(this);
            boolean active = (i == stepIndex);
            int w = UiKit.dp(this, active ? 24 : 7);
            int h = UiKit.dp(this, 6);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(w, h);
            dlp.setMargins(UiKit.dp(this, 3), 0, UiKit.dp(this, 3), 0);
            dot.setLayoutParams(dlp);
            dot.setBackground(UiKit.roundedRect(
                    active ? ThemeManager.textPrimary(this) : ThemeManager.lineColor(this),
                    UiKit.dp(this, 3), 0, 0));
            dots.addView(dot);
        }
        top.addView(dots);

        TextView skip = UiKit.label(this, "Skip", 13f, ThemeManager.textMuted(this), UiKit.fontSemiBold(this));
        skip.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 8), UiKit.dp(this, 2), UiKit.dp(this, 8));
        skip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finishOnboarding();
            }
        });
        top.addView(skip);
        return top;
    }

    private LinearLayout buildBottomDock(String ctaText, String footnote, final Runnable onAction) {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setBackgroundColor(ThemeManager.bgColor(this));
        wrap.addView(UiKit.divider(this));

        LinearLayout inner = new LinearLayout(this);
        inner.setOrientation(LinearLayout.VERTICAL);
        int padX = UiKit.dp(this, 22);
        inner.setPadding(padX, UiKit.dp(this, 14), padX, UiKit.dp(this, 26));

        TextView btn = UiKit.primaryButton(this, ctaText, onAction);
        inner.addView(btn);

        if (footnote != null && !footnote.isEmpty()) {
            TextView note = UiKit.label(this, footnote, 11.5f,
                    ThemeManager.textMuted(this), UiKit.fontRegular(this));
            note.setGravity(Gravity.CENTER);
            note.setPadding(0, UiKit.dp(this, 10), 0, 0);
            inner.addView(note);
        }
        wrap.addView(inner);
        return wrap;
    }

    private void animateStagger(List<View> views) {
        DecelerateInterpolator interp = new DecelerateInterpolator(1.6f);
        int dy = UiKit.dp(this, 14);
        for (int i = 0; i < views.size(); i++) {
            View v = views.get(i);
            v.setAlpha(0f);
            v.setTranslationY(dy);
            v.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(260)
                    .setStartDelay(i * 42L)
                    .setInterpolator(interp)
                    .start();
        }
    }

    // ==================== STEP 1: EDITORIAL BRAND HERO ====================

    private void showWelcomeStep() {
        root.removeAllViews();
        root.addView(buildTopBar(0, false));

        int padX = UiKit.dp(this, 22);
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(padX, UiKit.dp(this, 18), padX, UiKit.dp(this, 20));

        List<View> animList = new ArrayList<>();

        // Brand emblem row (solid matte surface + hairline border, zero glow)
        LinearLayout brandRow = new LinearLayout(this);
        brandRow.setOrientation(LinearLayout.HORIZONTAL);
        brandRow.setGravity(Gravity.CENTER_VERTICAL);

        FrameLayout emblemBox = new FrameLayout(this);
        int boxSz = UiKit.dp(this, 52);
        emblemBox.setLayoutParams(new LinearLayout.LayoutParams(boxSz, boxSz));
        emblemBox.setBackground(UiKit.roundedRect(
                ThemeManager.surfaceColor(this), UiKit.dp(this, 14), 1, ThemeManager.lineColor(this)));
        ImageView mark = new ImageView(this);
        mark.setImageResource(R.drawable.ic_kaitube_mark);
        int markSz = UiKit.dp(this, 30);
        FrameLayout.LayoutParams mlp = new FrameLayout.LayoutParams(markSz, markSz);
        mlp.gravity = Gravity.CENTER;
        emblemBox.addView(mark, mlp);
        brandRow.addView(emblemBox);

        LinearLayout brandMeta = new LinearLayout(this);
        brandMeta.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams bmlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        bmlp.setMarginStart(UiKit.dp(this, 14));
        brandMeta.setLayoutParams(bmlp);

        TextView appName = UiKit.label(this, getString(R.string.app_name), 18f,
                ThemeManager.textPrimary(this), UiKit.fontBold(this));
        appName.setLetterSpacing(-0.02f);
        brandMeta.addView(appName);

        TextView appSub = UiKit.label(this, "GPL-3.0 · Pure Java Native Client", 12f,
                ThemeManager.textMuted(this), UiKit.fontRegular(this));
        appSub.setPadding(0, UiKit.dp(this, 2), 0, 0);
        brandMeta.addView(appSub);
        brandRow.addView(brandMeta);

        body.addView(brandRow);
        animList.add(brandRow);

        // Editorial Display Headline
        TextView headline = UiKit.label(this, "YouTube, without\nthe noise.", 31f,
                ThemeManager.textPrimary(this), UiKit.fontBold(this));
        headline.setLetterSpacing(-0.03f);
        headline.setLineSpacing(0f, 1.06f);
        headline.setPadding(0, UiKit.dp(this, 24), 0, 0);
        body.addView(headline);
        animList.add(headline);

        TextView lede = UiKit.label(this,
                "Fast native playback, private on-device feeds, and offline saves — built for focus with zero clutter.",
                13.5f, ThemeManager.textMuted(this), UiKit.fontRegular(this));
        lede.setLineSpacing(0f, 1.45f);
        lede.setPadding(0, UiKit.dp(this, 10), 0, UiKit.dp(this, 22));
        body.addView(lede);
        animList.add(lede);

        // 4 Clean Solid Capability Cards
        View c1 = buildFeatureCard(R.drawable.ic_shield, "Zero ads, zero trackers",
                "No telemetry, no account required. Your history stays on this phone.");
        View c2 = buildFeatureCard(R.drawable.ic_play, "4K 60fps & background play",
                "Smooth Media3 ExoPlayer with adaptive buffering and PiP support.");
        View c3 = buildFeatureCard(R.drawable.ic_download, "Offline downloads & audio",
                "Save videos or M4A audio locally and listen with your screen off.");
        View c4 = buildFeatureCard(R.drawable.ic_home, "No Shorts, pure focus",
                "Long-form videos, subscriptions, and a smart on-device feed.");

        body.addView(c1);
        body.addView(c2);
        body.addView(c3);
        body.addView(c4);
        animList.add(c1);
        animList.add(c2);
        animList.add(c3);
        animList.add(c4);

        sv.addView(body);
        root.addView(sv);

        root.addView(buildBottomDock(
                "Get Started",
                "Everything stays strictly on your device. Always.",
                new Runnable() {
                    @Override
                    public void run() {
                        showStep(1);
                    }
                }));

        animateStagger(animList);
    }

    private LinearLayout buildFeatureCard(int iconRes, String title, String desc) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(UiKit.roundedRect(
                ThemeManager.surfaceColor(this), UiKit.dp(this, 14), 1, ThemeManager.lineColor(this)));
        card.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 14), UiKit.dp(this, 14), UiKit.dp(this, 14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = UiKit.dp(this, 10);
        card.setLayoutParams(lp);

        FrameLayout iconBox = new FrameLayout(this);
        int sz = UiKit.dp(this, 40);
        iconBox.setLayoutParams(new LinearLayout.LayoutParams(sz, sz));
        iconBox.setBackground(UiKit.roundedRect(
                ThemeManager.surface2Color(this), UiKit.dp(this, 11), 1, ThemeManager.lineColor(this)));
        ImageView iv = UiKit.iconView(this, iconRes, 18, ThemeManager.textPrimary(this));
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(UiKit.dp(this, 18), UiKit.dp(this, 18));
        ilp.gravity = Gravity.CENTER;
        iconBox.addView(iv, ilp);
        card.addView(iconBox);

        LinearLayout txt = new LinearLayout(this);
        txt.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tlp.setMarginStart(UiKit.dp(this, 13));
        txt.setLayoutParams(tlp);

        TextView t = UiKit.label(this, title, 14f, ThemeManager.textPrimary(this), UiKit.fontSemiBold(this));
        txt.addView(t);

        TextView d = UiKit.label(this, desc, 12f, ThemeManager.textMuted(this), UiKit.fontRegular(this));
        d.setLineSpacing(0f, 1.3f);
        d.setPadding(0, UiKit.dp(this, 3), 0, 0);
        txt.addView(d);

        card.addView(txt);
        return card;
    }

    // ==================== STEP 2: LIVE APPEARANCE & QUALITY ====================

    private void showPersonalizeStep() {
        root.removeAllViews();
        root.addView(buildTopBar(1, true));

        int padX = UiKit.dp(this, 22);
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(padX, UiKit.dp(this, 14), padX, UiKit.dp(this, 20));

        List<View> animList = new ArrayList<>();

        TextView h1 = UiKit.label(this, "Make it yours", 27f,
                ThemeManager.textPrimary(this), UiKit.fontBold(this));
        h1.setLetterSpacing(-0.03f);
        body.addView(h1);
        animList.add(h1);

        TextView lede = UiKit.label(this,
                "Pick your visual surface and default playback quality. Both can be changed anytime in Settings.",
                13f, ThemeManager.textMuted(this), UiKit.fontRegular(this));
        lede.setLineSpacing(0f, 1.45f);
        lede.setPadding(0, UiKit.dp(this, 8), 0, UiKit.dp(this, 24));
        body.addView(lede);
        animList.add(lede);

        // Section: Appearance
        TextView themeLabel = sectionMicroLabel("APPEARANCE");
        body.addView(themeLabel);
        animList.add(themeLabel);

        LinearLayout themeRow = new LinearLayout(this);
        themeRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams trlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        trlp.bottomMargin = UiKit.dp(this, 26);
        themeRow.setLayoutParams(trlp);

        int activeTheme = ThemeManager.getThemeMode(this);
        themeRow.addView(buildThemePreviewCard("Dark", ThemeManager.THEME_DARK,
                0xFF0E0E11, 0xFF1A1A20, 0xFF2D2D36, activeTheme == ThemeManager.THEME_DARK, 0));
        themeRow.addView(buildThemePreviewCard("AMOLED", ThemeManager.THEME_OLED,
                0xFF000000, 0xFF121216, 0xFF26262E, activeTheme == ThemeManager.THEME_OLED, 1));
        themeRow.addView(buildThemePreviewCard("Light", ThemeManager.THEME_LIGHT,
                0xFFF6F6F8, 0xFFFFFFFF, 0xFFE2E2E8, activeTheme == ThemeManager.THEME_LIGHT, 2));
        body.addView(themeRow);
        animList.add(themeRow);

        // Section: Default Quality
        TextView qualLabel = sectionMicroLabel("DEFAULT PLAYBACK QUALITY");
        body.addView(qualLabel);
        animList.add(qualLabel);

        final int[] activeQuality = {ThemeManager.defaultQuality(this)};
        final GridLayout qGrid = new GridLayout(this);
        qGrid.setColumnCount(2);
        final List<LinearLayout> qCards = new ArrayList<>();
        int gap = UiKit.dp(this, 10);

        for (int i = 0; i < QUALITY_VALUES.length; i++) {
            final int qVal = QUALITY_VALUES[i];
            final LinearLayout qCard = new LinearLayout(this);
            qCard.setOrientation(LinearLayout.VERTICAL);
            qCard.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 14), UiKit.dp(this, 14), UiKit.dp(this, 14));
            GridLayout.LayoutParams glp = new GridLayout.LayoutParams();
            glp.width = 0;
            glp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
            glp.setMargins(i % 2 == 0 ? 0 : gap / 2, gap / 2, i % 2 == 0 ? gap / 2 : 0, gap / 2);
            qCard.setLayoutParams(glp);

            LinearLayout topRow = new LinearLayout(this);
            topRow.setOrientation(LinearLayout.HORIZONTAL);
            topRow.setGravity(Gravity.CENTER_VERTICAL);

            TextView titleTv = UiKit.label(this, QUALITY_TITLES[i], 14f,
                    ThemeManager.textPrimary(this), UiKit.fontSemiBold(this));
            titleTv.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            topRow.addView(titleTv);

            ImageView chk = UiKit.iconView(this, R.drawable.ic_check, 14, ThemeManager.accent(this));
            chk.setTag("chk");
            topRow.addView(chk);
            qCard.addView(topRow);

            TextView subTv = UiKit.label(this, QUALITY_SUBS[i], 11.5f,
                    ThemeManager.textMuted(this), UiKit.fontRegular(this));
            subTv.setPadding(0, UiKit.dp(this, 4), 0, 0);
            qCard.addView(subTv);

            qCard.setTag(qVal);
            styleQualityCard(qCard, activeQuality[0] == qVal);
            qCard.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    activeQuality[0] = qVal;
                    ThemeManager.prefs(OnboardingActivity.this).edit()
                            .putInt(ThemeManager.KEY_DEFAULT_QUALITY, qVal)
                            .apply();
                    for (LinearLayout other : qCards) {
                        int ov = (Integer) other.getTag();
                        styleQualityCard(other, ov == qVal);
                    }
                    tapBounce(v);
                }
            });
            qCards.add(qCard);
            qGrid.addView(qCard);
        }
        body.addView(qGrid);
        animList.add(qGrid);

        sv.addView(body);
        root.addView(sv);

        root.addView(buildBottomDock(
                "Continue",
                "Step 2 of 3 · Preferences are saved instantly",
                new Runnable() {
                    @Override
                    public void run() {
                        showStep(2);
                    }
                }));

        animateStagger(animList);
    }

    private LinearLayout buildThemePreviewCard(String name, final int themeMode,
                                               int previewBg, int previewCard, int previewLine,
                                               boolean active, int colIndex) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 10), UiKit.dp(this, 10), UiKit.dp(this, 12));
        card.setBackground(UiKit.roundedRect(
                ThemeManager.surfaceColor(this),
                UiKit.dp(this, 14),
                active ? UiKit.dp(this, 2) : 1,
                active ? ThemeManager.accent(this) : ThemeManager.lineColor(this)));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(colIndex == 0 ? 0 : UiKit.dp(this, 5), 0, colIndex == 2 ? 0 : UiKit.dp(this, 5), 0);
        card.setLayoutParams(lp);

        // Miniature solid UI preview box (zero gradients)
        LinearLayout mock = new LinearLayout(this);
        mock.setOrientation(LinearLayout.VERTICAL);
        mock.setPadding(UiKit.dp(this, 7), UiKit.dp(this, 7), UiKit.dp(this, 7), UiKit.dp(this, 7));
        mock.setBackground(UiKit.roundedRect(previewBg, UiKit.dp(this, 9), 1, previewLine));
        mock.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, UiKit.dp(this, 68)));

        View thumb = new View(this);
        thumb.setBackground(UiKit.roundedRect(previewCard, UiKit.dp(this, 5), 0, 0));
        thumb.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, UiKit.dp(this, 32)));
        mock.addView(thumb);

        View bar1 = new View(this);
        bar1.setBackground(UiKit.roundedRect(previewLine, UiKit.dp(this, 2), 0, 0));
        LinearLayout.LayoutParams b1lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, UiKit.dp(this, 5));
        b1lp.topMargin = UiKit.dp(this, 7);
        bar1.setLayoutParams(b1lp);
        mock.addView(bar1);

        View bar2 = new View(this);
        bar2.setBackground(UiKit.roundedRect(previewCard, UiKit.dp(this, 2), 0, 0));
        LinearLayout.LayoutParams b2lp = new LinearLayout.LayoutParams(
                UiKit.dp(this, 42), UiKit.dp(this, 4));
        b2lp.topMargin = UiKit.dp(this, 4);
        bar2.setLayoutParams(b2lp);
        mock.addView(bar2);

        card.addView(mock);

        TextView lbl = UiKit.label(this, name, 12.5f,
                active ? ThemeManager.textPrimary(this) : ThemeManager.textMuted(this),
                active ? UiKit.fontBold(this) : UiKit.fontSemiBold(this));
        lbl.setPadding(0, UiKit.dp(this, 9), 0, 0);
        card.addView(lbl);

        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                ThemeManager.prefs(OnboardingActivity.this).edit()
                        .putInt(ThemeManager.KEY_THEME, themeMode)
                        .apply();
                ThemeManager.styleWindow(OnboardingActivity.this);
                showStep(1);
            }
        });
        return card;
    }

    private void styleQualityCard(LinearLayout card, boolean active) {
        card.setBackground(UiKit.roundedRect(
                active ? ThemeManager.surface2Color(this) : ThemeManager.surfaceColor(this),
                UiKit.dp(this, 13),
                active ? UiKit.dp(this, 2) : 1,
                active ? ThemeManager.accent(this) : ThemeManager.lineColor(this)));
        View chk = card.findViewWithTag("chk");
        if (chk != null) {
            chk.setVisibility(active ? View.VISIBLE : View.INVISIBLE);
        }
    }

    private TextView sectionMicroLabel(String text) {
        TextView tv = UiKit.label(this, text, 11f, ThemeManager.textMuted(this), UiKit.fontBold(this));
        tv.setLetterSpacing(0.09f);
        tv.setPadding(0, 0, 0, UiKit.dp(this, 10));
        return tv;
    }

    // ==================== STEP 3: TAILOR YOUR FEED (INTERESTS) ====================

    private void showInterestsStep() {
        root.removeAllViews();
        root.addView(buildTopBar(2, true));

        int padX = UiKit.dp(this, 22);
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(padX, UiKit.dp(this, 14), padX, UiKit.dp(this, 20));

        List<View> animList = new ArrayList<>();

        TextView h1 = UiKit.label(this, "Tailor your feed", 27f,
                ThemeManager.textPrimary(this), UiKit.fontBold(this));
        h1.setLetterSpacing(-0.03f);
        body.addView(h1);
        animList.add(h1);

        TextView lede = UiKit.label(this,
                "Pick topics you enjoy to seed your on-device recommendation engine — no Google login needed.",
                13f, ThemeManager.textMuted(this), UiKit.fontRegular(this));
        lede.setLineSpacing(0f, 1.45f);
        lede.setPadding(0, UiKit.dp(this, 8), 0, UiKit.dp(this, 20));
        body.addView(lede);
        animList.add(lede);

        final TextView countLabel = UiKit.label(this, "", 11.5f,
                ThemeManager.textMuted(this), UiKit.fontRegular(this));
        countLabel.setGravity(Gravity.CENTER);

        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(2);
        int gap = UiKit.dp(this, 9);

        for (int i = 0; i < TOPICS.length; i++) {
            final String topic = TOPICS[i];
            final LinearLayout tile = new LinearLayout(this);
            tile.setOrientation(LinearLayout.HORIZONTAL);
            tile.setGravity(Gravity.CENTER_VERTICAL);
            tile.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 14), UiKit.dp(this, 12), UiKit.dp(this, 14));

            GridLayout.LayoutParams glp = new GridLayout.LayoutParams();
            glp.width = 0;
            glp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
            glp.setMargins(i % 2 == 0 ? 0 : gap / 2, gap / 2, i % 2 == 0 ? gap / 2 : 0, gap / 2);
            tile.setLayoutParams(glp);

            final TextView lbl = UiKit.label(this, topic, 13.5f,
                    ThemeManager.textPrimary(this), UiKit.fontSemiBold(this));
            lbl.setSingleLine(true);
            lbl.setEllipsize(TextUtils.TruncateAt.END);
            lbl.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            tile.addView(lbl);

            final FrameLayout checkBadge = new FrameLayout(this);
            int cbSz = UiKit.dp(this, 20);
            checkBadge.setLayoutParams(new LinearLayout.LayoutParams(cbSz, cbSz));
            ImageView chkIc = UiKit.iconView(this, R.drawable.ic_check, 12, 0xFFFFFFFF);
            FrameLayout.LayoutParams cilp = new FrameLayout.LayoutParams(UiKit.dp(this, 12), UiKit.dp(this, 12));
            cilp.gravity = Gravity.CENTER;
            checkBadge.addView(chkIc, cilp);
            tile.addView(checkBadge);

            styleTopicTile(tile, lbl, checkBadge, selected.contains(topic));
            tile.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (selected.contains(topic)) {
                        selected.remove(topic);
                    } else {
                        selected.add(topic);
                    }
                    styleTopicTile(tile, lbl, checkBadge, selected.contains(topic));
                    tapBounce(tile);
                    countLabel.setText(selected.size() + " topics selected \u00B7 editable anytime");
                }
            });
            grid.addView(tile);
        }
        body.addView(grid);
        animList.add(grid);

        sv.addView(body);
        root.addView(sv);

        // Custom bottom dock with live selection counter
        LinearLayout dockWrap = new LinearLayout(this);
        dockWrap.setOrientation(LinearLayout.VERTICAL);
        dockWrap.setBackgroundColor(ThemeManager.bgColor(this));
        dockWrap.addView(UiKit.divider(this));

        LinearLayout dockInner = new LinearLayout(this);
        dockInner.setOrientation(LinearLayout.VERTICAL);
        dockInner.setPadding(padX, UiKit.dp(this, 12), padX, UiKit.dp(this, 26));

        countLabel.setText(selected.size() + " topics selected \u00B7 editable anytime");
        countLabel.setPadding(0, 0, 0, UiKit.dp(this, 10));
        dockInner.addView(countLabel);

        dockInner.addView(UiKit.primaryButton(this, "Start Watching", new Runnable() {
            @Override
            public void run() {
                finishOnboarding();
            }
        }));
        dockWrap.addView(dockInner);
        root.addView(dockWrap);

        animateStagger(animList);
    }

    private void styleTopicTile(LinearLayout tile, TextView lbl, FrameLayout checkBadge, boolean on) {
        if (on) {
            tile.setBackground(UiKit.roundedRect(
                    ThemeManager.surface2Color(this), UiKit.dp(this, 13),
                    UiKit.dp(this, 2), ThemeManager.accent(this)));
            lbl.setTextColor(ThemeManager.textPrimary(this));
            checkBadge.setBackground(UiKit.circle(ThemeManager.accent(this)));
            checkBadge.setVisibility(View.VISIBLE);
        } else {
            tile.setBackground(UiKit.roundedRect(
                    ThemeManager.surfaceColor(this), UiKit.dp(this, 13),
                    1, ThemeManager.lineColor(this)));
            lbl.setTextColor(ThemeManager.textMuted(this));
            checkBadge.setVisibility(View.INVISIBLE);
        }
    }

    private void tapBounce(final View v) {
        v.animate().scaleX(0.96f).scaleY(0.96f).setDuration(65).withEndAction(new Runnable() {
            @Override
            public void run() {
                v.animate().scaleX(1f).scaleY(1f).setDuration(120).start();
            }
        }).start();
    }

    private void finishOnboarding() {
        List<String> list = new ArrayList<>(selected);
        KaiTubeDb.get(this).saveInterests(list);
        ThemeManager.prefs(this).edit().putBoolean(ThemeManager.KEY_ONBOARDED, true).apply();
        startActivity(new Intent(this, MainActivity.class));
        finish();
    }
}
