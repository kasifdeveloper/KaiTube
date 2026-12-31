package com.kaitube;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Premium 3-step Editorial Matte Onboarding for KaiTube:
 *   Step 1: Custom SVG 4K Cinema Hero & Core Capabilities
 *   Step 2: Custom SVG Theme Studio (Dark / OLED / Adaptive Wallpaper / Light (Beta) / System) & Default Quality
 *   Step 3: Custom SVG On-Device Neuro Feed Interest Picker
 */
public class OnboardingActivity extends Activity {

    private static final String[] TOPICS = {
            "Programming", "Music", "Cricket", "Tech",
            "Science", "Gaming", "Films", "Travel",
            "Podcasts", "Finance", "Cooking", "News",
            "Fitness", "History", "Design", "Documentaries"
    };

    private static final int[] THEME_ORDER = {
            ThemeManager.THEME_DARK,
            ThemeManager.THEME_OLED,
            ThemeManager.THEME_ADAPTIVE,
            ThemeManager.THEME_LIGHT,
            ThemeManager.THEME_SYSTEM
    };
    private static final String[] THEME_SUBS = {
            "Signature matte charcoal",
            "True pitch-black AMOLED",
            "Dynamic wallpaper colors",
            "Clean daytime theme (Beta)",
            "Follow Android system mode"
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

        renderStep();
    }

    private void renderStep() {
        ThemeManager.styleWindow(this);
        root.setBackgroundColor(ThemeManager.bgColor(this));
        root.removeAllViews();

        int bg = ThemeManager.bgColor(this);
        int surface = ThemeManager.surfaceColor(this);
        int line = ThemeManager.lineColor(this);
        int txtPri = ThemeManager.textPrimary(this);
        int txtMut = ThemeManager.textMuted(this);
        int accent = ThemeManager.accent(this);
        int onAccent = ThemeManager.onAccentColor(this);

        // Top bar: step indicator pills + Skip button
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(UiKit.dp(this, 20), UiKit.statusBarHeight(this) + UiKit.dp(this, 14),
                UiKit.dp(this, 20), UiKit.dp(this, 10));

        LinearLayout dots = new LinearLayout(this);
        dots.setOrientation(LinearLayout.HORIZONTAL);
        dots.setGravity(Gravity.CENTER_VERTICAL);
        for (int i = 0; i < 3; i++) {
            View bar = new View(this);
            boolean active = (i == currentStep);
            bar.setBackground(UiKit.roundedRect(
                    active ? accent : ThemeManager.surface2Color(this),
                    UiKit.dp(this, 3), 0, 0));
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                    UiKit.dp(this, active ? 28 : 10), UiKit.dp(this, 5));
            blp.setMarginEnd(UiKit.dp(this, 6));
            dots.addView(bar, blp);
    }
        topBar.addView(dots, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        if (currentStep < 2) {
            TextView skip = UiKit.label(this, "Skip", 13.5f, txtMut, UiKit.fontSemiBold(this));
            skip.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 6), UiKit.dp(this, 4), UiKit.dp(this, 6));
            skip.setOnClickListener(new View.OnClickListener() {
    @Override
                public void onClick(View v) {
                    finishOnboarding();
    }
            });
            topBar.addView(skip);
    }
        root.addView(topBar);

        // Scrollable Step Content
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.setVerticalScrollBarEnabled(false);

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(UiKit.dp(this, 20), UiKit.dp(this, 6), UiKit.dp(this, 20), UiKit.dp(this, 20));

        if (currentStep == 0) {
            buildStepHero(body, surface, line, txtPri, txtMut, accent);
        } else if (currentStep == 1) {
            buildStepThemeAndQuality(body, surface, line, txtPri, txtMut, accent, onAccent);
        } else {
            buildStepInterests(body, surface, line, txtPri, txtMut, accent, onAccent);
    }

        sv.addView(body);
        root.addView(sv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        // Bottom CTA Bar
        LinearLayout bottomBar = new LinearLayout(this);
        bottomBar.setOrientation(LinearLayout.HORIZONTAL);
        bottomBar.setGravity(Gravity.CENTER_VERTICAL);
        bottomBar.setBackgroundColor(bg);
        bottomBar.setPadding(UiKit.dp(this, 20), UiKit.dp(this, 10),
                UiKit.dp(this, 20), UiKit.dp(this, 22));

        if (currentStep > 0) {
            TextView backBtn = UiKit.label(this, "Back", 14f, txtPri, UiKit.fontSemiBold(this));
            backBtn.setGravity(Gravity.CENTER);
            backBtn.setBackground(UiKit.roundedRect(surface, UiKit.dp(this, 14), UiKit.dp(this, 1), line));
            backBtn.setOnClickListener(new View.OnClickListener() {
    @Override
                public void onClick(View v) {
                    currentStep--;
        renderStep();
    }
            });
            LinearLayout.LayoutParams bklp = new LinearLayout.LayoutParams(
                    UiKit.dp(this, 90), UiKit.dp(this, 50));
            bklp.setMarginEnd(UiKit.dp(this, 10));
            bottomBar.addView(backBtn, bklp);
    }

        String ctaText = (currentStep == 0) ? "Get started"
                : (currentStep == 1 ? "Continue" : "Start watching");
        TextView nextBtn = UiKit.primaryButton(this, ctaText, new Runnable() {
    @Override
            public void run() {
        if (currentStep < 2) {
                    currentStep++;
        renderStep();
        } else {
                    finishOnboarding();
    }
    }
            });
        bottomBar.addView(nextBtn, new LinearLayout.LayoutParams(0, UiKit.dp(this, 50), 1f));
        root.addView(bottomBar);

        body.setAlpha(0f);
        body.setTranslationY(UiKit.dp(this, 12));
        body.animate().alpha(1f).translationY(0f)
                .setDuration(220)
                .setInterpolator(new DecelerateInterpolator(1.5f))
                .start();
    }

    private View illustrationStage(int drawableRes, int surface, int line) {
        FrameLayout stage = new FrameLayout(this);
        stage.setBackground(UiKit.roundedRect(surface, UiKit.dp(this, 20), UiKit.dp(this, 1), line));
        stage.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 16), UiKit.dp(this, 16), UiKit.dp(this, 16));
        ImageView iv = new ImageView(this);
        iv.setImageResource(drawableRes);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, UiKit.dp(this, 148));
        stage.addView(iv, ilp);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        slp.bottomMargin = UiKit.dp(this, 18);
        stage.setLayoutParams(slp);
        return stage;
    }

    private void buildStepHero(LinearLayout body, int surface, int line,
                               int txtPri, int txtMut, int accent) {
        body.addView(illustrationStage(R.drawable.ill_onboard_hero, surface, line));

        LinearLayout eyebrowRow = new LinearLayout(this);
        eyebrowRow.setOrientation(LinearLayout.HORIZONTAL);
        eyebrowRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView alphaTag = UiKit.label(this, "KAITUBE", 11f, accent, UiKit.fontBold(this));
        alphaTag.setLetterSpacing(0.08f);
        alphaTag.setBackground(UiKit.roundedRect(
                ThemeManager.withAlpha(accent, 28), UiKit.dp(this, 8),
                UiKit.dp(this, 1), ThemeManager.withAlpha(accent, 90)));
        alphaTag.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 4), UiKit.dp(this, 10), UiKit.dp(this, 4));
        eyebrowRow.addView(alphaTag);
        body.addView(eyebrowRow);

        TextView h1 = UiKit.label(this, "Watch everything.\nCarry nothing.", 27f, txtPri, UiKit.fontBold(this));
        h1.setLetterSpacing(-0.03f);
        h1.setLineSpacing(0f, 1.08f);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = UiKit.dp(this, 12);
        body.addView(h1, hlp);

        TextView sub = UiKit.label(this,
                "A fast, ad-free 4K player with background audio, instant 3-dot downloads, and a local feed built on your device.",
                14f, txtMut, UiKit.fontRegular(this));
        sub.setLineSpacing(0f, 1.35f);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        slp.topMargin = UiKit.dp(this, 8);
        slp.bottomMargin = UiKit.dp(this, 18);
        body.addView(sub, slp);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(UiKit.roundedRect(surface, UiKit.dp(this, 16), UiKit.dp(this, 1), line));
        card.addView(featureRow(R.drawable.ic_play, "4K & 2K 60fps Engine",
                "Hardware-accelerated Media3 player with PiP & background audio", txtPri, txtMut, accent));
        card.addView(UiKit.divider(this));
        card.addView(featureRow(R.drawable.ic_download, "1-Tap Offline Downloads",
                "Download videos or MP3 audio directly from any list or player", txtPri, txtMut, accent));
        card.addView(UiKit.divider(this));
        card.addView(featureRow(R.drawable.ic_shield, "100% On-Device Library",
                "Subscriptions, resume timestamps, and playlists stay local", txtPri, txtMut, accent));
        body.addView(card);
    }

    private View featureRow(int iconRes, String title, String sub, int txtPri, int txtMut, int accent) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 13), UiKit.dp(this, 14), UiKit.dp(this, 13));

        FrameLayout icoBox = new FrameLayout(this);
        icoBox.setBackground(UiKit.roundedRect(ThemeManager.withAlpha(accent, 26), UiKit.dp(this, 10), 0, 0));
        ImageView iv = UiKit.iconView(this, iconRes, 18, accent);
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(
                UiKit.dp(this, 18), UiKit.dp(this, 18), Gravity.CENTER);
        icoBox.addView(iv, ilp);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(UiKit.dp(this, 36), UiKit.dp(this, 36));
        blp.setMarginEnd(UiKit.dp(this, 12));
        row.addView(icoBox, blp);

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.addView(UiKit.label(this, title, 14f, txtPri, UiKit.fontSemiBold(this)));
        textCol.addView(UiKit.label(this, sub, 12f, txtMut, UiKit.fontRegular(this)));
        row.addView(textCol, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        return row;
    }

    private void buildStepThemeAndQuality(LinearLayout body, int surface, int line,
                                          int txtPri, int txtMut, int accent, int onAccent) {
        body.addView(illustrationStage(R.drawable.ill_onboard_theme, surface, line));

        TextView h1 = UiKit.label(this, "Make it yours", 24f, txtPri, UiKit.fontBold(this));
        h1.setLetterSpacing(-0.025f);
        body.addView(h1);

        TextView sub = UiKit.label(this,
                "Pick your look (including live Adaptive Wallpaper colors) and default playback quality.",
                13.5f, txtMut, UiKit.fontRegular(this));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        slp.topMargin = UiKit.dp(this, 6);
        slp.bottomMargin = UiKit.dp(this, 16);
        body.addView(sub, slp);

        // Theme list card
        TextView tLbl = UiKit.label(this, "THEME & PALETTE", 11f, accent, UiKit.fontBold(this));
        tLbl.setLetterSpacing(0.08f);
        tLbl.setPadding(UiKit.dp(this, 4), 0, 0, UiKit.dp(this, 8));
        body.addView(tLbl);

        int curTheme = ThemeManager.getThemeMode(this);
        LinearLayout themeCard = new LinearLayout(this);
        themeCard.setOrientation(LinearLayout.VERTICAL);
        themeCard.setBackground(UiKit.roundedRect(surface, UiKit.dp(this, 16), UiKit.dp(this, 1), line));

        for (int i = 0; i < THEME_ORDER.length; i++) {
            final int mode = THEME_ORDER[i];
            boolean on = (mode == curTheme);
            if (i > 0) themeCard.addView(UiKit.divider(this));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 12), UiKit.dp(this, 14), UiKit.dp(this, 12));

            // Swatch preview dot
            View swatch = new View(this);
            int swColor;
            if (mode == ThemeManager.THEME_OLED) swColor = 0xFF000000;
            else if (mode == ThemeManager.THEME_LIGHT) swColor = 0xFFF4F4F8;
            else if (mode == ThemeManager.THEME_ADAPTIVE) swColor = ThemeManager.adaptiveWallpaperAccent(this);
            else if (mode == ThemeManager.THEME_SYSTEM) swColor = 0xFF5A6072;
            else swColor = 0xFF1A1A22;
            swatch.setBackground(UiKit.circle(swColor, UiKit.dp(this, 1), line));
            LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(UiKit.dp(this, 24), UiKit.dp(this, 24));
            wlp.setMarginEnd(UiKit.dp(this, 12));
            row.addView(swatch, wlp);

            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.addView(UiKit.label(this, ThemeManager.THEME_NAMES[mode], 14f, txtPri,
                    on ? UiKit.fontBold(this) : UiKit.fontSemiBold(this)));
            col.addView(UiKit.label(this, THEME_SUBS[i], 11.5f, txtMut, UiKit.fontRegular(this)));
            row.addView(col, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            if (on) {
                FrameLayout chkWrap = new FrameLayout(this);
                chkWrap.setBackground(UiKit.circle(accent, 0, 0));
                ImageView chk = UiKit.iconView(this, R.drawable.ic_check, 14, onAccent);
                chkWrap.addView(chk, new FrameLayout.LayoutParams(
                        UiKit.dp(this, 14), UiKit.dp(this, 14), Gravity.CENTER));
                row.addView(chkWrap, new LinearLayout.LayoutParams(UiKit.dp(this, 24), UiKit.dp(this, 24)));
    }

            row.setOnClickListener(new View.OnClickListener() {
    @Override
                public void onClick(View v) {
                    ThemeManager.prefs(OnboardingActivity.this).edit()
                            .putInt(ThemeManager.KEY_THEME, mode).apply();
        renderStep();
    }
            });
            themeCard.addView(row);
    }
        body.addView(themeCard);

        // Default Quality Grid
        TextView qLbl = UiKit.label(this, "DEFAULT PLAYBACK QUALITY", 11f, accent, UiKit.fontBold(this));
        qLbl.setLetterSpacing(0.08f);
        qLbl.setPadding(UiKit.dp(this, 4), UiKit.dp(this, 18), 0, UiKit.dp(this, 8));
        body.addView(qLbl);

        int curQ = ThemeManager.defaultQuality(this);
        GridLayout qGrid = new GridLayout(this);
        qGrid.setColumnCount(2);
        for (int i = 0; i < QUALITY_VALUES.length; i++) {
            final int qVal = QUALITY_VALUES[i];
            boolean on = (curQ == qVal);
            LinearLayout qCard = new LinearLayout(this);
            qCard.setOrientation(LinearLayout.VERTICAL);
            qCard.setPadding(UiKit.dp(this, 13), UiKit.dp(this, 11), UiKit.dp(this, 13), UiKit.dp(this, 11));
            qCard.setBackground(UiKit.roundedRect(
                    on ? ThemeManager.withAlpha(accent, 24) : surface,
                    UiKit.dp(this, 14),
                    UiKit.dp(this, on ? 2 : 1),
                    on ? accent : line));
            qCard.addView(UiKit.label(this, QUALITY_TITLES[i], 13.5f,
                    on ? accent : txtPri, UiKit.fontBold(this)));
            qCard.addView(UiKit.label(this, QUALITY_SUBS[i], 11.5f, txtMut, UiKit.fontRegular(this)));
            qCard.setOnClickListener(new View.OnClickListener() {
    @Override
                public void onClick(View v) {
                    ThemeManager.prefs(OnboardingActivity.this).edit()
                            .putInt(ThemeManager.KEY_DEFAULT_QUALITY, qVal).apply();
        renderStep();
    }
            });

            GridLayout.LayoutParams glp = new GridLayout.LayoutParams();
            glp.width = 0;
            glp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
            glp.setMargins(i % 2 == 0 ? 0 : UiKit.dp(this, 5), 0,
                    i % 2 == 0 ? UiKit.dp(this, 5) : 0, UiKit.dp(this, 10));
            qGrid.addView(qCard, glp);
    }
        body.addView(qGrid);
    }

    private void buildStepInterests(LinearLayout body, int surface, int line,
                                          int txtPri, int txtMut, int accent, int onAccent) {
        body.addView(illustrationStage(R.drawable.ill_onboard_feed, surface, line));

        TextView h1 = UiKit.label(this, "What do you watch?", 24f, txtPri, UiKit.fontBold(this));
        h1.setLetterSpacing(-0.025f);
        body.addView(h1);

        TextView sub = UiKit.label(this,
                "Pick a few topics to seed your on-device Neuro Feed — no account or cloud tracking.",
                13.5f, txtMut, UiKit.fontRegular(this));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        slp.topMargin = UiKit.dp(this, 6);
        slp.bottomMargin = UiKit.dp(this, 16);
        body.addView(sub, slp);

        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(2);
        for (int i = 0; i < TOPICS.length; i++) {
            final String topic = TOPICS[i];
            boolean on = selected.contains(topic);

            TextView chip = UiKit.label(this, topic, 13.5f,
                    on ? onAccent : txtPri,
                    on ? UiKit.fontBold(this) : UiKit.fontMedium(this));
            chip.setGravity(Gravity.CENTER);
            chip.setBackground(UiKit.roundedRect(
                    on ? accent : surface,
                    UiKit.dp(this, 12),
                    UiKit.dp(this, 1),
                    on ? accent : line));
            chip.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 12), UiKit.dp(this, 10), UiKit.dp(this, 12));
            chip.setOnClickListener(new View.OnClickListener() {
    @Override
                public void onClick(View v) {
                    if (selected.contains(topic)) {
                        if (selected.size() > 1) selected.remove(topic);
        } else {
                        selected.add(topic);
    }
        renderStep();
    }
            });

            GridLayout.LayoutParams glp = new GridLayout.LayoutParams();
            glp.width = 0;
            glp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
            glp.setMargins(i % 2 == 0 ? 0 : UiKit.dp(this, 5), 0,
                    i % 2 == 0 ? UiKit.dp(this, 5) : 0, UiKit.dp(this, 10));
            grid.addView(chip, glp);
    }
        body.addView(grid);
    }

    private void finishOnboarding() {
        List<String> list = new ArrayList<>(selected);
        if (list.isEmpty()) list.add("Tech");
        KaiTubeDb.get(this).saveInterests(list);
        StringBuilder joined = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) joined.append(",");
            joined.append(list.get(i));
    }
        ThemeManager.prefs(this).edit()
                .putString("interests", joined.toString())
                .putBoolean(ThemeManager.KEY_ONBOARDED, true)
                .apply();
        startActivity(new Intent(this, MainActivity.class));
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        finish();
    }
    }
