package com.kaitube;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Screens 02 & 03: Welcome + Pick Interests (on-device feed setup, no login).
 */
public class OnboardingActivity extends Activity {

    private static final String[] TOPICS = {
            "Programming", "Music", "Cricket", "Cooking", "Travel",
            "Finance", "Science", "News", "Gaming", "Podcasts",
            "Fitness", "Films", "Art", "Language", "Tech"
    };

    private final Set<String> selected = new HashSet<>();
    private LinearLayout root;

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

        showWelcome();
    }

    // Screen 02: Welcome
    private void showWelcome() {
        root.removeAllViews();
        int pad = UiKit.dp(this, 24);
        ScrollView sv = new ScrollView(this);
        sv.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(pad, UiKit.dp(this, 72), pad, pad);

        TextView eyebrow = UiKit.label(this, getString(R.string.welcome_eyebrow),
                11f, 0xFFFF8A93, UiKit.fontSemiBold(this));
        eyebrow.setLetterSpacing(0.08f);
        body.addView(eyebrow);

        TextView h1 = UiKit.label(this, getString(R.string.welcome_title),
                32f, ThemeManager.textPrimary(this), UiKit.fontSemiBold(this));
        h1.setPadding(0, UiKit.dp(this, 12), 0, 0);
        h1.setLineSpacing(0f, 1.05f);
        body.addView(h1);

        TextView lede = UiKit.label(this, getString(R.string.welcome_lede),
                13.5f, ThemeManager.textMuted(this), UiKit.fontRegular(this));
        lede.setPadding(0, UiKit.dp(this, 14), 0, UiKit.dp(this, 24));
        lede.setLineSpacing(0f, 1.5f);
        body.addView(lede);

        addFeatureRow(body, "No ads, no trackers", "Nothing follows you out of the app.");
        addFeatureRow(body, "No account", "Open it and watch. That's the whole sign-up.");
        addFeatureRow(body, "No Shorts feed", "Long videos, playlists, channels. Only what you asked for.");
        addFeatureRow(body, "Native player & downloads", "Media3 ExoPlayer with offline MP4/M4A saves.");

        sv.addView(body);
        root.addView(sv);

        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.VERTICAL);
        footer.setPadding(pad, UiKit.dp(this, 12), pad, UiKit.dp(this, 32));

        TextView btn = UiKit.primaryButton(this, getString(R.string.get_started));
        btn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showPickInterests();
            }
        });
        footer.addView(btn);

        TextView note = UiKit.label(this, "Your watch history stays on this phone. Always.",
                11f, ThemeManager.textMuted(this), UiKit.fontRegular(this));
        note.setGravity(Gravity.CENTER);
        note.setPadding(0, UiKit.dp(this, 12), 0, 0);
        footer.addView(note);
        root.addView(footer);
    }

    private void addFeatureRow(LinearLayout parent, String title, String desc) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(UiKit.roundedRect(
                ThemeManager.surfaceColor(this), UiKit.dp(this, 14), 1, ThemeManager.lineColor(this)));
        card.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 13), UiKit.dp(this, 16), UiKit.dp(this, 13));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = UiKit.dp(this, 10);
        card.setLayoutParams(lp);

        card.addView(UiKit.label(this, title, 14f, ThemeManager.textPrimary(this), UiKit.fontSemiBold(this)));
        TextView d = UiKit.label(this, desc, 12f, ThemeManager.textMuted(this), UiKit.fontRegular(this));
        d.setPadding(0, UiKit.dp(this, 3), 0, 0);
        card.addView(d);
        parent.addView(card);
    }

    // Screen 03: Pick Interests
    private void showPickInterests() {
        root.removeAllViews();
        int pad = UiKit.dp(this, 20);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(pad, UiKit.statusBarHeight(this) + UiKit.dp(this, 10), pad, UiKit.dp(this, 10));

        TextView step = UiKit.label(this, "Step 1 of 1", 11.5f,
                ThemeManager.textMuted(this), UiKit.fontSemiBold(this));
        step.setBackground(UiKit.roundedRect(ThemeManager.surfaceColor(this), UiKit.dp(this, 16), 0, 0));
        step.setPadding(UiKit.dp(this, 11), UiKit.dp(this, 5), UiKit.dp(this, 11), UiKit.dp(this, 5));
        top.addView(step);

        View sp = new View(this);
        sp.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
        top.addView(sp);

        TextView skip = UiKit.label(this, "Skip", 13.5f, ThemeManager.textMuted(this), UiKit.fontSemiBold(this));
        skip.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 8), UiKit.dp(this, 4), UiKit.dp(this, 8));
        skip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finishOnboarding();
            }
        });
        top.addView(skip);
        root.addView(top);

        ScrollView sv = new ScrollView(this);
        sv.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(pad, UiKit.dp(this, 6), pad, pad);

        body.addView(UiKit.label(this, getString(R.string.interests_title),
                26f, ThemeManager.textPrimary(this), UiKit.fontSemiBold(this)));
        TextView lede = UiKit.label(this, getString(R.string.interests_lede),
                12.5f, ThemeManager.textMuted(this), UiKit.fontRegular(this));
        lede.setPadding(0, UiKit.dp(this, 8), 0, UiKit.dp(this, 18));
        body.addView(lede);

        final TextView countLabel = UiKit.label(this, "", 11.5f,
                ThemeManager.textMuted(this), UiKit.fontRegular(this));
        countLabel.setGravity(Gravity.CENTER);

        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(2);
        int gap = UiKit.dp(this, 9);
        for (final String topic : TOPICS) {
            final TextView tile = UiKit.label(this, topic, 13.5f,
                    ThemeManager.textPrimary(this), UiKit.fontSemiBold(this));
            tile.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 14), UiKit.dp(this, 14), UiKit.dp(this, 14));
            GridLayout.LayoutParams glp = new GridLayout.LayoutParams();
            glp.width = 0;
            glp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
            glp.setMargins(gap / 2, gap / 2, gap / 2, gap / 2);
            tile.setLayoutParams(glp);
            styleTopicTile(tile, selected.contains(topic));
            tile.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (selected.contains(topic)) {
                        selected.remove(topic);
                    } else {
                        selected.add(topic);
                    }
                    styleTopicTile(tile, selected.contains(topic));
                    countLabel.setText(selected.size() + " selected · you can change this later");
                }
            });
            grid.addView(tile);
        }
        body.addView(grid);
        sv.addView(body);
        root.addView(sv);

        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.VERTICAL);
        footer.setPadding(pad, UiKit.dp(this, 12), pad, UiKit.dp(this, 30));
        countLabel.setText(selected.size() + " selected · you can change this later");
        countLabel.setPadding(0, 0, 0, UiKit.dp(this, 10));
        footer.addView(countLabel);

        TextView cont = UiKit.primaryButton(this, "Continue");
        cont.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finishOnboarding();
            }
        });
        footer.addView(cont);
        root.addView(footer);
    }

    private void styleTopicTile(TextView tile, boolean on) {
        int accent = ThemeManager.accent(this);
        if (on) {
            tile.setBackground(UiKit.roundedRect(
                    ThemeManager.withAlpha(accent, 34), UiKit.dp(this, 12),
                    2, ThemeManager.withAlpha(accent, 140)));
            tile.setTextColor(ThemeManager.textPrimary(this));
        } else {
            tile.setBackground(UiKit.roundedRect(
                    ThemeManager.surfaceColor(this), UiKit.dp(this, 12),
                    1, ThemeManager.lineColor(this)));
            tile.setTextColor(ThemeManager.textMuted(this));
        }
    }

    private void finishOnboarding() {
        List<String> list = new ArrayList<>(selected);
        KaiTubeDb.get(this).saveInterests(list);
        ThemeManager.prefs(this).edit().putBoolean(ThemeManager.KEY_ONBOARDED, true).apply();
        startActivity(new Intent(this, MainActivity.class));
        finish();
    }
}
