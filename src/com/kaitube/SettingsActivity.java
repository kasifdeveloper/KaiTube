package com.kaitube;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.util.TypedValue;
import android.widget.EditText;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import android.graphics.PorterDuff;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Premium Grouped-Card Settings Screen matching KaiTube-UI-Design.html:
 *  - Profile / Local-Only Backup card
 *  - Appearance card (Theme segmented control, crisp 36dp circular accent swatches with ic_check, corner radius)
 *  - Playback & Decoder card (HW+/HW/SW real selector, Default Quality 480p-4K, Background play, PiP, Autoplay)
 *  - Player Gestures card
 *  - Downloads & Privacy card (Wi-Fi only, Incognito, Clear watch/search history)
 */
public class SettingsActivity extends Activity {

    private static final int REQ_EXPORT_BACKUP = 701;
    private static final int REQ_IMPORT_BACKUP = 702;
    private static final String APP_VERSION = "8.3.1";
    private static final String DEV_NAME = "Kasif Reza";
    private static final String DEV_EMAIL = "kasifdeveloper@gmail.com";
    private static final String GITHUB_REPO_URL = "https://github.com/kasifdeveloper/KaiTube";
    private static final String GITHUB_RELEASES_API = "https://api.github.com/repos/kasifdeveloper/KaiTube/releases/latest";
    private LinearLayout root;
    private LinearLayout body;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ThemeManager.styleWindow(this);

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 4), UiKit.dp(this, 14), UiKit.dp(this, 44));
        sv.addView(body);

        renderAllSettings(sv);
        setContentView(root);
    }

    private void renderAllSettings(final ScrollView sv) {
        ThemeManager.styleWindow(this);
        root.setBackgroundColor(ThemeManager.bgColor(this));
        root.removeAllViews();
        root.addView(UiKit.subScreenHeader(this, "Settings", null));
        root.addView(sv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        body.removeAllViews();

        // ==================== 1. LOCAL DEVICE PROFILE CARD ====================
        LinearLayout profCard = groupCard();
        LinearLayout profRow = new LinearLayout(this);
        profRow.setOrientation(LinearLayout.HORIZONTAL);
        profRow.setGravity(Gravity.CENTER_VERTICAL);
        profRow.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 14), UiKit.dp(this, 14), UiKit.dp(this, 14));
        profRow.addView(UiKit.avatarBadge(this, "You", 44));

        LinearLayout pCol = new LinearLayout(this);
        pCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        plp.setMarginStart(UiKit.dp(this, 12));
        pCol.setLayoutParams(plp);
        pCol.addView(UiKit.label(this, "This device", 15f,
                ThemeManager.textPrimary(this), UiKit.fontBold(this)));
        TextView pSub = UiKit.label(this, "No account \u00B7 All data stored locally", 12f,
                ThemeManager.textMuted(this), UiKit.fontRegular(this));
        pSub.setPadding(0, UiKit.dp(this, 2), 0, 0);
        pCol.addView(pSub);
        profRow.addView(pCol);

        TextView backupBtn = UiKit.pillButton(this, "Backup", false);
        backupBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("application/json");
                i.putExtra(Intent.EXTRA_TITLE, "kaitube-backup.json");
                startActivityForResult(i, REQ_EXPORT_BACKUP);
            }
        });
        profRow.addView(backupBtn);

        TextView restoreBtn = UiKit.pillButton(this, "Restore", false);
        LinearLayout.LayoutParams rblp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rblp.setMarginStart(UiKit.dp(this, 6));
        restoreBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");
                startActivityForResult(i, REQ_IMPORT_BACKUP);
            }
        });
        profRow.addView(restoreBtn, rblp);
        profCard.addView(profRow);
        body.addView(profCard);

        // ==================== 2. APPEARANCE CARD ====================
        body.addView(sectionTitle("APPEARANCE"));
        LinearLayout appCard = groupCard();

        // Theme segmented bar
        LinearLayout themeWrap = new LinearLayout(this);
        themeWrap.setOrientation(LinearLayout.VERTICAL);
        themeWrap.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 14), UiKit.dp(this, 14), UiKit.dp(this, 14));
        themeWrap.addView(UiKit.label(this, "Theme", 13f, ThemeManager.textMuted(this), UiKit.fontSemiBold(this)));

        LinearLayout themeSeg = new LinearLayout(this);
        themeSeg.setOrientation(LinearLayout.HORIZONTAL);
        themeSeg.setBackground(UiKit.roundedRect(ThemeManager.bgColor(this), UiKit.dp(this, 12), 1, ThemeManager.lineColor(this)));
        themeSeg.setPadding(UiKit.dp(this, 4), UiKit.dp(this, 4), UiKit.dp(this, 4), UiKit.dp(this, 4));
        LinearLayout.LayoutParams tslp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        tslp.topMargin = UiKit.dp(this, 8);
        int curTheme = ThemeManager.getThemeMode(this);
        for (int i = 0; i < ThemeManager.THEME_NAMES.length; i++) {
            final int mode = i;
            boolean on = (i == curTheme);
            TextView seg = UiKit.label(this, ThemeManager.THEME_NAMES[i], 12f,
                    on ? 0xFFFFFFFF : ThemeManager.textMuted(this),
                    on ? UiKit.fontBold(this) : UiKit.fontMedium(this));
            seg.setGravity(Gravity.CENTER);
            if (on) {
                seg.setBackground(UiKit.roundedRect(ThemeManager.accent(this), UiKit.dp(this, 9), 0, 0));
            }
            seg.setPadding(0, UiKit.dp(this, 8), 0, UiKit.dp(this, 8));
            seg.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    ThemeManager.prefs(SettingsActivity.this).edit().putInt(ThemeManager.KEY_THEME, mode).apply();
                    renderAllSettings(sv);
                }
            });
            themeSeg.addView(seg, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        }
        themeWrap.addView(themeSeg, tslp);
        appCard.addView(themeWrap);
        appCard.addView(UiKit.divider(this));

        // Accent color swatches (4x2 crisp 36dp circles with vector ic_check)
        LinearLayout accWrap = new LinearLayout(this);
        accWrap.setOrientation(LinearLayout.VERTICAL);
        accWrap.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 14), UiKit.dp(this, 14), UiKit.dp(this, 8));
        accWrap.addView(UiKit.label(this, "Accent color", 13f, ThemeManager.textMuted(this), UiKit.fontSemiBold(this)));

        GridLayout swGrid = new GridLayout(this);
        swGrid.setColumnCount(4);
        LinearLayout.LayoutParams sglp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        sglp.topMargin = UiKit.dp(this, 10);
        int curAcc = ThemeManager.getAccentIndex(this);
        int dotPx = UiKit.dp(this, 36);
        for (int i = 0; i < ThemeManager.ACCENT_COLORS.length; i++) {
            final int idx = i;
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            GridLayout.LayoutParams glp = new GridLayout.LayoutParams();
            glp.width = 0;
            glp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
            glp.bottomMargin = UiKit.dp(this, 12);
            cell.setLayoutParams(glp);

            FrameLayout dot = new FrameLayout(this);
            dot.setBackground(UiKit.circle(ThemeManager.ACCENT_COLORS[i],
                    idx == curAcc ? UiKit.dp(this, 2) : 0, 0xFFFFFFFF));
            dot.setLayoutParams(new LinearLayout.LayoutParams(dotPx, dotPx));
            if (idx == curAcc) {
                ImageView chk = UiKit.iconView(this, R.drawable.ic_check, 17, 0xFFFFFFFF);
                FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(UiKit.dp(this, 17), UiKit.dp(this, 17));
                clp.gravity = Gravity.CENTER;
                dot.addView(chk, clp);
            }
            cell.addView(dot);



            cell.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    ThemeManager.prefs(SettingsActivity.this).edit().putInt(ThemeManager.KEY_ACCENT, idx).apply();
                    renderAllSettings(sv);
                }
            });
            swGrid.addView(cell);
        }
        accWrap.addView(swGrid, sglp);
        appCard.addView(accWrap);
        appCard.addView(UiKit.divider(this));

        // Card corner radius slider
        LinearLayout radWrap = new LinearLayout(this);
        radWrap.setOrientation(LinearLayout.VERTICAL);
        radWrap.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 12), UiKit.dp(this, 14), UiKit.dp(this, 12));

        LinearLayout radHead = new LinearLayout(this);
        radHead.setOrientation(LinearLayout.HORIZONTAL);
        radHead.setGravity(Gravity.CENTER_VERTICAL);
        TextView radTitle = UiKit.label(this, "Card corner radius", 14f,
                ThemeManager.textPrimary(this), UiKit.fontMedium(this));
        radTitle.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        radHead.addView(radTitle);
        final TextView radVal = UiKit.label(this, ThemeManager.cardCornerDp(this) + " dp", 12f,
                ThemeManager.accent(this), UiKit.fontBold(this));
        radHead.addView(radVal);
        radWrap.addView(radHead);

        SeekBar cornerBar = new SeekBar(this);
        cornerBar.setMax(20);
        cornerBar.setProgress(ThemeManager.cardCornerDp(this));
        cornerBar.getProgressDrawable().setColorFilter(ThemeManager.accent(this), PorterDuff.Mode.SRC_IN);
        cornerBar.getThumb().setColorFilter(ThemeManager.accent(this), PorterDuff.Mode.SRC_IN);
        cornerBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int r = Math.max(4, progress);
                radVal.setText(r + " dp");
                ThemeManager.prefs(SettingsActivity.this).edit().putInt(ThemeManager.KEY_CORNER_DP, r).apply();
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });
        LinearLayout.LayoutParams cblp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        cblp.topMargin = UiKit.dp(this, 6);
        radWrap.addView(cornerBar, cblp);
        appCard.addView(radWrap);
        body.addView(appCard);

        // ==================== 3. PLAYBACK & DECODER CARD ====================
        body.addView(sectionTitle("PLAYBACK & DECODER"));
        LinearLayout pbCard = groupCard();

        // Decoder Mode (HW+ / HW / SW)
        LinearLayout decWrap = new LinearLayout(this);
        decWrap.setOrientation(LinearLayout.VERTICAL);
        decWrap.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 14), UiKit.dp(this, 14), UiKit.dp(this, 14));
        decWrap.addView(UiKit.label(this, "Video decoder engine", 13f,
                ThemeManager.textMuted(this), UiKit.fontSemiBold(this)));

        LinearLayout decSeg = new LinearLayout(this);
        decSeg.setOrientation(LinearLayout.HORIZONTAL);
        decSeg.setBackground(UiKit.roundedRect(ThemeManager.bgColor(this), UiKit.dp(this, 12), 1, ThemeManager.lineColor(this)));
        decSeg.setPadding(UiKit.dp(this, 4), UiKit.dp(this, 4), UiKit.dp(this, 4), UiKit.dp(this, 4));
        LinearLayout.LayoutParams dslp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        dslp.topMargin = UiKit.dp(this, 8);
        int curDec = ThemeManager.getDecoderMode(this);
        String[] shortDec = {"HW+", "HW", "SW"};
        for (int i = 0; i < shortDec.length; i++) {
            final int mode = i;
            boolean on = (i == curDec);
            TextView seg = UiKit.label(this, shortDec[i], 12.5f,
                    on ? 0xFFFFFFFF : ThemeManager.textMuted(this),
                    on ? UiKit.fontBold(this) : UiKit.fontMedium(this));
            seg.setGravity(Gravity.CENTER);
            if (on) seg.setBackground(UiKit.roundedRect(ThemeManager.accent(this), UiKit.dp(this, 9), 0, 0));
            seg.setPadding(0, UiKit.dp(this, 8), 0, UiKit.dp(this, 8));
            seg.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    ThemeManager.setDecoderMode(SettingsActivity.this, mode);
                    PlayerEngine.get(SettingsActivity.this).applyDecoderSettingIfChanged();
                    renderAllSettings(sv);
                }
            });
            decSeg.addView(seg, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        }
        decWrap.addView(decSeg, dslp);

        String[] decHints = {
                "HW+ uses hardware acceleration with automatic software fallback (recommended).",
                "HW forces strict hardware decoding for lowest battery usage.",
                "SW uses software decoding for maximum compatibility."
        };
        TextView decHint = UiKit.label(this, decHints[curDec], 11.5f,
                ThemeManager.textMuted(this), UiKit.fontRegular(this));
        decHint.setPadding(0, UiKit.dp(this, 8), 0, 0);
        decWrap.addView(decHint);
        pbCard.addView(decWrap);
        pbCard.addView(UiKit.divider(this));

        // Default Video Quality selector
        LinearLayout qWrap = new LinearLayout(this);
        qWrap.setOrientation(LinearLayout.VERTICAL);
        qWrap.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 12), UiKit.dp(this, 14), UiKit.dp(this, 14));
        qWrap.addView(UiKit.label(this, "Always play video in", 13f,
                ThemeManager.textMuted(this), UiKit.fontSemiBold(this)));

        LinearLayout qRow = new LinearLayout(this);
        qRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams qrlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        qrlp.topMargin = UiKit.dp(this, 8);
        final int[] qHeights = {360, 480, 720, 1080, 2160};
        final String[] qLabels = {"360p", "480p", "720p", "1080p", "4K"};
        int curQ = ThemeManager.defaultQuality(this);
        for (int i = 0; i < qHeights.length; i++) {
            final int h = qHeights[i];
            boolean on = (curQ == h);
            TextView pill = UiKit.label(this, qLabels[i], 12f,
                    on ? 0xFFFFFFFF : ThemeManager.textMuted(this),
                    on ? UiKit.fontBold(this) : UiKit.fontMedium(this));
            pill.setGravity(Gravity.CENTER);
            pill.setBackground(UiKit.roundedRect(
                    on ? ThemeManager.accent(this) : ThemeManager.surface2Color(this),
                    UiKit.dp(this, 10), 0, 0));
            pill.setPadding(0, UiKit.dp(this, 8), 0, UiKit.dp(this, 8));
            LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) qlp.setMarginStart(UiKit.dp(this, 6));
            pill.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    ThemeManager.prefs(SettingsActivity.this).edit()
                            .putInt(ThemeManager.KEY_DEFAULT_QUALITY, h).apply();
                    renderAllSettings(sv);
                }
            });
            qRow.addView(pill, qlp);
        }
        qWrap.addView(qRow, qrlp);
        pbCard.addView(qWrap);
        pbCard.addView(UiKit.divider(this));

        pbCard.addView(UiKit.settingToggleRow(this, "Background play",
                "Keep audio playing when the screen locks",
                ThemeManager.isBgPlay(this), new UiKit.ToggleCallback() {
                    @Override
                    public void onChanged(boolean value) {
                        ThemeManager.prefs(SettingsActivity.this).edit().putBoolean(ThemeManager.KEY_BG_PLAY, value).apply();
                    }
                }));
        pbCard.addView(UiKit.divider(this));
        pbCard.addView(UiKit.settingToggleRow(this, "Picture-in-picture",
                "Float the video over other apps",
                ThemeManager.isPipEnabled(this), new UiKit.ToggleCallback() {
                    @Override
                    public void onChanged(boolean value) {
                        ThemeManager.prefs(SettingsActivity.this).edit().putBoolean(ThemeManager.KEY_PIP, value).apply();
                    }
                }));
        pbCard.addView(UiKit.divider(this));
        // Subtitle size & background opacity sliders
        LinearLayout subWrap = new LinearLayout(this);
        subWrap.setOrientation(LinearLayout.VERTICAL);
        subWrap.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 10), UiKit.dp(this, 14), UiKit.dp(this, 12));
        int curSubSp = Math.round(ThemeManager.prefs(this).getFloat(ThemeManager.KEY_SUB_SIZE, 14f));
        final TextView subSizeLbl = UiKit.label(this, "Subtitle size: " + curSubSp + " sp", 12.5f,
                ThemeManager.textMuted(this), UiKit.fontMedium(this));
        subWrap.addView(subSizeLbl);
        SeekBar subSizeBar = new SeekBar(this);
        subSizeBar.setMax(12); // 10..22 sp
        subSizeBar.setProgress(Math.max(0, curSubSp - 10));
        subSizeBar.getProgressDrawable().setColorFilter(ThemeManager.accent(this), PorterDuff.Mode.SRC_IN);
        subSizeBar.getThumb().setColorFilter(ThemeManager.accent(this), PorterDuff.Mode.SRC_IN);
        subSizeBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int p, boolean u) {
                int sp = 10 + p;
                subSizeLbl.setText("Subtitle size: " + sp + " sp");
                ThemeManager.prefs(SettingsActivity.this).edit().putFloat(ThemeManager.KEY_SUB_SIZE, sp).apply();
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        subWrap.addView(subSizeBar);

        int curSubOp = ThemeManager.prefs(this).getInt(ThemeManager.KEY_SUB_OPACITY, 75);
        final TextView subOpLbl = UiKit.label(this, "Subtitle background opacity: " + curSubOp + "%", 12.5f,
                ThemeManager.textMuted(this), UiKit.fontMedium(this));
        subOpLbl.setPadding(0, UiKit.dp(this, 8), 0, 0);
        subWrap.addView(subOpLbl);
        SeekBar subOpBar = new SeekBar(this);
        subOpBar.setMax(100);
        subOpBar.setProgress(curSubOp);
        subOpBar.getProgressDrawable().setColorFilter(ThemeManager.accent(this), PorterDuff.Mode.SRC_IN);
        subOpBar.getThumb().setColorFilter(ThemeManager.accent(this), PorterDuff.Mode.SRC_IN);
        subOpBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int p, boolean u) {
                subOpLbl.setText("Subtitle background opacity: " + p + "%");
                ThemeManager.prefs(SettingsActivity.this).edit().putInt(ThemeManager.KEY_SUB_OPACITY, p).apply();
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        subWrap.addView(subOpBar);
        pbCard.addView(subWrap);
        pbCard.addView(UiKit.divider(this));
        pbCard.addView(UiKit.settingToggleRow(this, "Autoplay next",
                "Automatically play next video in queue",
                ThemeManager.isAutoplay(this), new UiKit.ToggleCallback() {
                    @Override
                    public void onChanged(boolean value) {
                        ThemeManager.prefs(SettingsActivity.this).edit().putBoolean(ThemeManager.KEY_AUTOPLAY, value).apply();
                    }
                }));
        body.addView(pbCard);

        // ==================== 4. PLAYER GESTURES CARD ====================
        body.addView(sectionTitle("PLAYER GESTURES"));
        LinearLayout gestCard = groupCard();
        gestCard.addView(UiKit.settingToggleRow(this, "Double-tap to seek",
                "Skip 10 seconds left or right",
                ThemeManager.prefs(this).getBoolean(ThemeManager.KEY_GESTURE_SEEK, true),
                new UiKit.ToggleCallback() {
                    @Override
                    public void onChanged(boolean value) {
                        ThemeManager.prefs(SettingsActivity.this).edit().putBoolean(ThemeManager.KEY_GESTURE_SEEK, value).apply();
                    }
                }));
        gestCard.addView(UiKit.divider(this));
        gestCard.addView(UiKit.settingToggleRow(this, "Swipe for volume",
                "Vertical swipe on right half of video",
                ThemeManager.prefs(this).getBoolean(ThemeManager.KEY_GESTURE_VOL, true),
                new UiKit.ToggleCallback() {
                    @Override
                    public void onChanged(boolean value) {
                        ThemeManager.prefs(SettingsActivity.this).edit().putBoolean(ThemeManager.KEY_GESTURE_VOL, value).apply();
                    }
                }));
        gestCard.addView(UiKit.divider(this));
        gestCard.addView(UiKit.settingToggleRow(this, "Swipe for brightness",
                "Vertical swipe on left half of video",
                ThemeManager.prefs(this).getBoolean(ThemeManager.KEY_GESTURE_BRIGHT, true),
                new UiKit.ToggleCallback() {
                    @Override
                    public void onChanged(boolean value) {
                        ThemeManager.prefs(SettingsActivity.this).edit().putBoolean(ThemeManager.KEY_GESTURE_BRIGHT, value).apply();
                    }
                }));
        body.addView(gestCard);

        // ==================== 5. DOWNLOADS & PRIVACY CARD ====================
        body.addView(sectionTitle("DOWNLOADS & PRIVACY"));
        LinearLayout privCard = groupCard();
        privCard.addView(UiKit.settingToggleRow(this, "Wi-Fi only downloads",
                "Pause offline downloads on mobile data",
                ThemeManager.isWifiOnlyDownloads(this), new UiKit.ToggleCallback() {
                    @Override
                    public void onChanged(boolean value) {
                        ThemeManager.prefs(SettingsActivity.this).edit().putBoolean(ThemeManager.KEY_WIFI_ONLY_DL, value).apply();
                    }
                }));
        privCard.addView(UiKit.divider(this));
        privCard.addView(UiKit.settingToggleRow(this, "Pause recommendation learning",
                "Stop updating your local Home feed profile",
                RecommendationEngine.isLearningPaused(this), new UiKit.ToggleCallback() {
                    @Override
                    public void onChanged(boolean value) {
                        RecommendationEngine.setLearningPaused(SettingsActivity.this, value);
                    }
                }));
        privCard.addView(UiKit.divider(this));
        privCard.addView(UiKit.sheetRow(this, R.drawable.ic_trash,
                "Clear learned recommendations", "Reset personalized Home feed profile", null, false, new Runnable() {
                    @Override
                    public void run() {
                        RecommendationEngine.clearLearnedData(SettingsActivity.this);
                        Toast.makeText(SettingsActivity.this, "Recommendation profile reset", Toast.LENGTH_SHORT).show();
                    }
                }));
        privCard.addView(UiKit.divider(this));
        privCard.addView(UiKit.settingToggleRow(this, "Incognito mode",
                "Pause local watch & search history",
                ThemeManager.isIncognito(this), new UiKit.ToggleCallback() {
                    @Override
                    public void onChanged(boolean value) {
                        ThemeManager.prefs(SettingsActivity.this).edit().putBoolean(ThemeManager.KEY_INCOGNITO, value).apply();
                        renderAllSettings(sv);
                    }
                }));
        privCard.addView(UiKit.divider(this));
        privCard.addView(UiKit.sheetRow(this, R.drawable.ic_trash,
                "Clear watch history", "Remove all locally watched videos", null, false, new Runnable() {
                    @Override
                    public void run() {
                        KaiTubeDb.get(SettingsActivity.this).clearHistory();
                        Toast.makeText(SettingsActivity.this, "Watch history cleared", Toast.LENGTH_SHORT).show();
                    }
                }));
        privCard.addView(UiKit.divider(this));
        privCard.addView(UiKit.sheetRow(this, R.drawable.ic_trash,
                "Clear search history", "Remove all saved recent searches", null, false, new Runnable() {
                    @Override
                    public void run() {
                        KaiTubeDb.get(SettingsActivity.this).clearRecentSearches();
                        Toast.makeText(SettingsActivity.this, "Search history cleared", Toast.LENGTH_SHORT).show();
                    }
                }));
        body.addView(privCard);

        // ==================== 6. ABOUT & OPEN SOURCE CARD ====================
        body.addView(sectionTitle("ABOUT & OPEN SOURCE"));
        LinearLayout aboutCard = groupCard();

        // Developer & App Identity Header
        LinearLayout devHeader = new LinearLayout(this);
        devHeader.setOrientation(LinearLayout.HORIZONTAL);
        devHeader.setGravity(Gravity.CENTER_VERTICAL);
        devHeader.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 16), UiKit.dp(this, 16), UiKit.dp(this, 14));

        FrameLayout brandBadge = new FrameLayout(this);
        brandBadge.setBackground(UiKit.roundedRect(ThemeManager.accent(this), UiKit.dp(this, 12), 0, 0));
        ImageView brandIv = UiKit.iconView(this, R.drawable.ic_kaitube_mark, 20, 0xFFFFFFFF);
        FrameLayout.LayoutParams bilp = new FrameLayout.LayoutParams(UiKit.dp(this, 20), UiKit.dp(this, 20));
        bilp.gravity = Gravity.CENTER;
        brandBadge.addView(brandIv, bilp);
        LinearLayout.LayoutParams bblp = new LinearLayout.LayoutParams(UiKit.dp(this, 44), UiKit.dp(this, 44));
        bblp.setMarginEnd(UiKit.dp(this, 14));
        devHeader.addView(brandBadge, bblp);

        LinearLayout devCol = new LinearLayout(this);
        devCol.setOrientation(LinearLayout.VERTICAL);
        devCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        devCol.addView(UiKit.label(this, "KaiTube v" + APP_VERSION, 16f,
                ThemeManager.textPrimary(this), UiKit.fontExtraBold(this)));
        TextView devSub = UiKit.label(this, "Developed by " + DEV_NAME + " \u00B7 Open Source", 12f,
                ThemeManager.textMuted(this), UiKit.fontMedium(this));
        devSub.setPadding(0, UiKit.dp(this, 2), 0, 0);
        devCol.addView(devSub);
        devHeader.addView(devCol);

        TextView gplPill = UiKit.label(this, "GPL-3.0", 10.5f, ThemeManager.accent(this), UiKit.fontBold(this));
        gplPill.setBackground(UiKit.roundedRect(ThemeManager.withAlpha(ThemeManager.accent(this), 28), UiKit.dp(this, 8), 0, 0));
        gplPill.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 4), UiKit.dp(this, 8), UiKit.dp(this, 4));
        devHeader.addView(gplPill);
        aboutCard.addView(devHeader);

        aboutCard.addView(UiKit.divider(this));
        aboutCard.addView(UiKit.sheetRow(this, R.drawable.ic_shield,
                "Developer", DEV_NAME + " \u00B7 " + DEV_EMAIL, null, false, new Runnable() {
                    @Override
                    public void run() {
                        openExternalUrl("mailto:" + DEV_EMAIL);
                    }
                }));
        aboutCard.addView(UiKit.divider(this));
        aboutCard.addView(UiKit.sheetRow(this, R.drawable.ic_share,
                "Source code on GitHub", "github.com/kasifdeveloper/KaiTube", null, false, new Runnable() {
                    @Override
                    public void run() {
                        openExternalUrl(GITHUB_REPO_URL);
                    }
                }));
        aboutCard.addView(UiKit.divider(this));
        aboutCard.addView(UiKit.sheetRow(this, R.drawable.ic_download,
                "Check for updates", "Current version: v" + APP_VERSION, null, false, new Runnable() {
                    @Override
                    public void run() {
                        checkForUpdates();
                    }
                }));
        aboutCard.addView(UiKit.divider(this));
        aboutCard.addView(UiKit.sheetRow(this, R.drawable.ic_comment,
                "Report & Bugs", "Send issue report to " + DEV_EMAIL, null, false, new Runnable() {
                    @Override
                    public void run() {
                        showBugReportSheet();
                    }
                }));
        aboutCard.addView(UiKit.divider(this));
        aboutCard.addView(UiKit.sheetRow(this, R.drawable.ic_library,
                "Open-source license & credits", "GPL-3.0 \u00B7 NewPipeExtractor, Media3, OkHttp", null, false, new Runnable() {
                    @Override
                    public void run() {
                        showOpenSourceCreditsSheet();
                    }
                }));
        body.addView(aboutCard);

        // Footer
        TextView foot = UiKit.label(this, "KaiTube v" + APP_VERSION + " \u00B7 Developed by " + DEV_NAME + " \u00B7 Pure Java + Media3", 11.5f,
                ThemeManager.textMuted(this), UiKit.fontMedium(this));
        foot.setGravity(Gravity.CENTER);
        foot.setPadding(0, UiKit.dp(this, 22), 0, UiKit.dp(this, 8));
        body.addView(foot);
    }

    private void openExternalUrl(String url) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            startActivity(i);
        } catch (Throwable t) {
            Toast.makeText(this, "Could not open link", Toast.LENGTH_SHORT).show();
        }
    }

    private void showBugReportSheet() {
        final String[] categories = {"Playback", "Downloads", "Search", "UI / Crash", "Other"};
        final String[] selectedCat = {categories[0]};
        final String deviceInfo = "App: KaiTube v" + APP_VERSION + " (Open Source)\n"
                + "Android: " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")\n"
                + "Device: " + Build.MANUFACTURER + " " + Build.MODEL;

        UiKit.showBottomSheet(this, "Report & Bugs", "Report will be formatted and sent to " + DEV_EMAIL, new UiKit.SheetContentBuilder() {
            @Override
            public void build(LinearLayout sheetBody, final Dialog dialog) {
                final LinearLayout chipRow = new LinearLayout(SettingsActivity.this);
                chipRow.setOrientation(LinearLayout.HORIZONTAL);
                chipRow.setPadding(UiKit.dp(SettingsActivity.this, 6), UiKit.dp(SettingsActivity.this, 2),
                        UiKit.dp(SettingsActivity.this, 6), UiKit.dp(SettingsActivity.this, 10));

                android.widget.HorizontalScrollView hsv = new android.widget.HorizontalScrollView(SettingsActivity.this);
                hsv.setHorizontalScrollBarEnabled(false);
                hsv.addView(chipRow);
                sheetBody.addView(hsv);

                final Runnable[] rebuildChips = new Runnable[1];
                rebuildChips[0] = new Runnable() {
                    @Override
                    public void run() {
                        chipRow.removeAllViews();
                        for (final String cat : categories) {
                            chipRow.addView(UiKit.chip(SettingsActivity.this, cat, cat.equals(selectedCat[0]), new Runnable() {
                                @Override
                                public void run() {
                                    selectedCat[0] = cat;
                                    rebuildChips[0].run();
                                }
                            }));
                        }
                    }
                };
                rebuildChips[0].run();

                final EditText bugInput = new EditText(SettingsActivity.this);
                bugInput.setHint("Describe the bug, steps to reproduce, or feature request...");
                bugInput.setHintTextColor(ThemeManager.textMuted(SettingsActivity.this));
                bugInput.setTextColor(ThemeManager.textPrimary(SettingsActivity.this));
                bugInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
                bugInput.setTypeface(UiKit.fontRegular(SettingsActivity.this));
                bugInput.setMinLines(4);
                bugInput.setMaxLines(7);
                bugInput.setGravity(Gravity.TOP | Gravity.START);
                bugInput.setBackground(UiKit.roundedRect(ThemeManager.surface2Color(SettingsActivity.this),
                        UiKit.dp(SettingsActivity.this, 12), UiKit.dp(SettingsActivity.this, 1),
                        ThemeManager.lineColor(SettingsActivity.this)));
                bugInput.setPadding(UiKit.dp(SettingsActivity.this, 14), UiKit.dp(SettingsActivity.this, 12),
                        UiKit.dp(SettingsActivity.this, 14), UiKit.dp(SettingsActivity.this, 12));
                LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                ilp.setMargins(UiKit.dp(SettingsActivity.this, 8), 0, UiKit.dp(SettingsActivity.this, 8), UiKit.dp(SettingsActivity.this, 10));
                sheetBody.addView(bugInput, ilp);

                TextView diagTv = UiKit.label(SettingsActivity.this,
                        "Auto-attached diagnostics:\n" + deviceInfo, 11.5f,
                        ThemeManager.textMuted(SettingsActivity.this), UiKit.fontRegular(SettingsActivity.this));
                diagTv.setBackground(UiKit.roundedRect(ThemeManager.surface2Color(SettingsActivity.this),
                        UiKit.dp(SettingsActivity.this, 10), 0, 0));
                diagTv.setPadding(UiKit.dp(SettingsActivity.this, 12), UiKit.dp(SettingsActivity.this, 8),
                        UiKit.dp(SettingsActivity.this, 12), UiKit.dp(SettingsActivity.this, 8));
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                dlp.setMargins(UiKit.dp(SettingsActivity.this, 8), 0, UiKit.dp(SettingsActivity.this, 8), UiKit.dp(SettingsActivity.this, 12));
                sheetBody.addView(diagTv, dlp);

                TextView sendBtn = UiKit.primaryButton(SettingsActivity.this, "Send Bug Report", new Runnable() {
                    @Override
                    public void run() {
                        String desc = bugInput.getText().toString().trim();
                        if (desc.isEmpty()) {
                            Toast.makeText(SettingsActivity.this, "Please describe the bug first", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        String subject = "[KaiTube v" + APP_VERSION + " Bug] " + selectedCat[0];
                        String mailBody = "Category: " + selectedCat[0] + "\n\n"
                                + "Bug Description:\n" + desc + "\n\n"
                                + "--- Device Info ---\n" + deviceInfo;
                        sendBugEmail(subject, mailBody);
                        dialog.dismiss();
                    }
                });
                LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, UiKit.dp(SettingsActivity.this, 48));
                slp.setMargins(UiKit.dp(SettingsActivity.this, 8), 0, UiKit.dp(SettingsActivity.this, 8), UiKit.dp(SettingsActivity.this, 4));
                sheetBody.addView(sendBtn, slp);
            }
        });
    }

    private void sendBugEmail(String subject, String mailBody) {
        String mailtoUri = "mailto:" + Uri.encode(DEV_EMAIL)
                + "?subject=" + Uri.encode(subject)
                + "&body=" + Uri.encode(mailBody);
        try {
            // Prefer Gmail directly if installed
            Intent gmail = new Intent(Intent.ACTION_SENDTO, Uri.parse(mailtoUri));
            gmail.setPackage("com.google.android.gm");
            startActivity(gmail);
        } catch (Throwable t) {
            try {
                Intent fallback = new Intent(Intent.ACTION_SENDTO, Uri.parse(mailtoUri));
                startActivity(Intent.createChooser(fallback, "Send bug report via email"));
            } catch (Throwable t2) {
                Toast.makeText(this, "No email app found. Email: " + DEV_EMAIL, Toast.LENGTH_LONG).show();
            }
        }
    }

    private void showOpenSourceCreditsSheet() {
        UiKit.showBottomSheet(this, "Open-Source License & Credits",
                "KaiTube is free, ad-free, privacy-first software under GNU GPL-3.0-or-later.",
                new UiKit.SheetContentBuilder() {
                    @Override
                    public void build(LinearLayout sheetBody, final Dialog dialog) {
                        sheetBody.addView(UiKit.sheetRow(SettingsActivity.this, R.drawable.ic_shield,
                                "GNU GPL-3.0-or-later", "Zero ads, zero tracking, 100% local storage", null, false, null));
                        sheetBody.addView(UiKit.divider(SettingsActivity.this));
                        sheetBody.addView(UiKit.sheetRow(SettingsActivity.this, R.drawable.ic_library,
                                "NewPipeExtractor", "YouTube stream & metadata extraction (GPL-3.0)", null, false, null));
                        sheetBody.addView(UiKit.divider(SettingsActivity.this));
                        sheetBody.addView(UiKit.sheetRow(SettingsActivity.this, R.drawable.ic_play,
                                "AndroidX Media3 (ExoPlayer)", "Hardware-accelerated media playback (Apache-2.0)", null, false, null));
                        sheetBody.addView(UiKit.divider(SettingsActivity.this));
                        sheetBody.addView(UiKit.sheetRow(SettingsActivity.this, R.drawable.ic_search,
                                "OkHttp", "HTTP/2 networking & connection pooling (Apache-2.0)", null, false, null));
                    }
                });
    }

    private void checkForUpdates() {
        Toast.makeText(this, "Checking GitHub for updates...", Toast.LENGTH_SHORT).show();
        new Thread(new Runnable() {
            @Override
            public void run() {
                okhttp3.Response resp = null;
                try {
                    YouTubeRepository.init();
                    okhttp3.OkHttpClient client = YouTubeRepository.getDownloader().getClient();
                    okhttp3.Request req = new okhttp3.Request.Builder()
                            .url(GITHUB_RELEASES_API)
                            .header("Accept", "application/vnd.github+json")
                            .header("User-Agent", "KaiTube/" + APP_VERSION)
                            .build();
                    resp = client.newCall(req).execute();
                    final int code = resp.code();
                    final String bodyStr = resp.body() != null ? resp.body().string() : "";
                    resp.close();
                    resp = null;

                    if (code == 404) {
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                if (!isFinishing()) {
                                    Toast.makeText(SettingsActivity.this,
                                            "You're on the latest version (v" + APP_VERSION + ")",
                                            Toast.LENGTH_SHORT).show();
                                }
                            }
                        });
                        return;
                    }
                    if (code != 200 || bodyStr.isEmpty()) {
                        throw new Exception("HTTP " + code);
                    }
                    JSONObject obj = new JSONObject(bodyStr);
                    final String tag = obj.optString("tag_name", "").trim();
                    final String latestVer = tag.startsWith("v") || tag.startsWith("V") ? tag.substring(1) : tag;
                    final String releaseNotes = obj.optString("body", "Bug fixes and performance improvements.").trim();
                    final String htmlUrl = obj.optString("html_url", GITHUB_REPO_URL + "/releases");
                    String apkUrl = htmlUrl;
                    JSONArray assets = obj.optJSONArray("assets");
                    if (assets != null) {
                        for (int i = 0; i < assets.length(); i++) {
                            JSONObject a = assets.optJSONObject(i);
                            if (a != null && a.optString("name", "").toLowerCase().endsWith(".apk")) {
                                String dl = a.optString("browser_download_url", "");
                                if (!dl.isEmpty()) {
                                    apkUrl = dl;
                                    break;
                                }
                            }
                        }
                    }
                    final String finalDownloadUrl = apkUrl;
                    final boolean hasNewer = !latestVer.isEmpty() && compareVersions(latestVer, APP_VERSION) > 0;

                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (isFinishing()) return;
                            if (!hasNewer) {
                                Toast.makeText(SettingsActivity.this,
                                        "You're on the latest version (v" + APP_VERSION + ")",
                                        Toast.LENGTH_SHORT).show();
                            } else {
                                showUpdateAvailableSheet(latestVer, releaseNotes, finalDownloadUrl, htmlUrl);
                            }
                        }
                    });
                } catch (final Throwable t) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (!isFinishing()) {
                                Toast.makeText(SettingsActivity.this,
                                        "Could not check updates. Check your internet connection.",
                                        Toast.LENGTH_SHORT).show();
                            }
                        }
                    });
                } finally {
                    if (resp != null) {
                        try { resp.close(); } catch (Throwable ignored) {}
                    }
                }
            }
        }).start();
    }

    private void showUpdateAvailableSheet(String latestVer, String notes, final String downloadUrl, final String releasePageUrl) {
        UiKit.showBottomSheet(this, "Update Available: v" + latestVer,
                "Installed: v" + APP_VERSION + " \u2192 Latest: v" + latestVer,
                new UiKit.SheetContentBuilder() {
                    @Override
                    public void build(LinearLayout sheetBody, final Dialog dialog) {
                        TextView notesTv = UiKit.label(SettingsActivity.this,
                                notes.isEmpty() ? "New improvements and bug fixes available." : notes,
                                13f, ThemeManager.textPrimary(SettingsActivity.this), UiKit.fontRegular(SettingsActivity.this));
                        notesTv.setPadding(UiKit.dp(SettingsActivity.this, 12), UiKit.dp(SettingsActivity.this, 6),
                                UiKit.dp(SettingsActivity.this, 12), UiKit.dp(SettingsActivity.this, 16));
                        sheetBody.addView(notesTv);

                        TextView dlBtn = UiKit.primaryButton(SettingsActivity.this, "Download Update", new Runnable() {
                            @Override
                            public void run() {
                                dialog.dismiss();
                                openExternalUrl(downloadUrl);
                            }
                        });
                        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT, UiKit.dp(SettingsActivity.this, 48));
                        dlp.setMargins(UiKit.dp(SettingsActivity.this, 8), 0, UiKit.dp(SettingsActivity.this, 8), UiKit.dp(SettingsActivity.this, 8));
                        sheetBody.addView(dlBtn, dlp);

                        sheetBody.addView(UiKit.sheetRow(SettingsActivity.this, R.drawable.ic_share,
                                "View release on GitHub", "github.com/kasifdeveloper/KaiTube", null, false, new Runnable() {
                                    @Override
                                    public void run() {
                                        dialog.dismiss();
                                        openExternalUrl(releasePageUrl);
                                    }
                                }));
                    }
                });
    }

    private static int compareVersions(String a, String b) {
        String[] pa = a.split("[^0-9]+");
        String[] pb = b.split("[^0-9]+");
        int max = Math.max(pa.length, pb.length);
        for (int i = 0; i < max; i++) {
            int na = (i < pa.length && !pa[i].isEmpty()) ? Integer.parseInt(pa[i]) : 0;
            int nb = (i < pb.length && !pb[i].isEmpty()) ? Integer.parseInt(pb[i]) : 0;
            if (na != nb) return Integer.compare(na, nb);
        }
        return 0;
    }

    private LinearLayout groupCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(UiKit.roundedRect(
                ThemeManager.surfaceColor(this), UiKit.dp(this, 16), 1, ThemeManager.lineColor(this)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = UiKit.dp(this, 6);
        card.setLayoutParams(lp);
        return card;
    }

    private TextView sectionTitle(String text) {
        TextView tv = UiKit.label(this, text, 11.5f, ThemeManager.accent(this), UiKit.fontBold(this));
        tv.setLetterSpacing(0.07f);
        tv.setPadding(UiKit.dp(this, 6), UiKit.dp(this, 18), UiKit.dp(this, 6), UiKit.dp(this, 8));
        return tv;
    }

    @Override
    public void finish() {
        super.finish();
        AnimKit.transitionPop(this);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (requestCode == REQ_EXPORT_BACKUP) {
            try {
                String json = KaiTubeDb.get(this).exportBackupJson();
                OutputStream os = getContentResolver().openOutputStream(uri);
                if (os != null) {
                    os.write(json.getBytes("UTF-8"));
                    os.close();
                    Toast.makeText(this, "Backup saved successfully", Toast.LENGTH_SHORT).show();
                }
            } catch (Throwable t) {
                Toast.makeText(this, "Backup save failed", Toast.LENGTH_SHORT).show();
            }
        } else if (requestCode == REQ_IMPORT_BACKUP) {
            try {
                InputStream is = getContentResolver().openInputStream(uri);
                if (is != null) {
                    BufferedReader br = new BufferedReader(new InputStreamReader(is, "UTF-8"));
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = br.readLine()) != null) sb.append(line);
                    br.close();
                    int n = KaiTubeDb.get(this).importBackupJson(sb.toString());
                    Toast.makeText(this,
                            n > 0 ? ("Restored " + n + " items") : "Invalid backup file",
                            Toast.LENGTH_SHORT).show();
                }
            } catch (Throwable t) {
                Toast.makeText(this, "Restore failed", Toast.LENGTH_SHORT).show();
            }
        }
    }
}
