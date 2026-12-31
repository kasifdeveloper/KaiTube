package com.kaitube;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.PorterDuff;
import android.net.Uri;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;

/**
 * In-window Single-Activity Pane for Video & Global Settings.
 */
public class SettingsPane extends AppPane {

    private static final int REQ_EXPORT_BACKUP = 701;
    private static final int REQ_IMPORT_BACKUP = 702;
    private LinearLayout root;
    private LinearLayout body;

    public SettingsPane(MainActivity act, Intent args) {
        super(act, args);
    }

    @Override
    public View onCreateView() {
        root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setClickable(true);
        root.setFocusable(true);

        ScrollView sv = new ScrollView(act);
        sv.setVerticalScrollBarEnabled(false);
        body = new LinearLayout(act);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(UiKit.dp(act, 14), UiKit.dp(act, 4), UiKit.dp(act, 14), UiKit.dp(act, 96));
        sv.addView(body);

        renderAllSettings(sv);
        return root;
    }

    private void renderAllSettings(final ScrollView sv) {
        ThemeManager.styleWindow(act);
        root.setBackgroundColor(ThemeManager.bgColor(act));
        root.removeAllViews();
        root.addView(UiKit.subScreenHeader(act, "Settings", null));
        root.addView(sv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        body.removeAllViews();

        // 1. LOCAL DEVICE PROFILE CARD
        LinearLayout profCard = groupCard();
        LinearLayout profRow = new LinearLayout(act);
        profRow.setOrientation(LinearLayout.HORIZONTAL);
        profRow.setGravity(Gravity.CENTER_VERTICAL);
        profRow.setPadding(UiKit.dp(act, 14), UiKit.dp(act, 14), UiKit.dp(act, 14), UiKit.dp(act, 14));
        profRow.addView(UiKit.avatarBadge(act, "You", 44));

        LinearLayout pCol = new LinearLayout(act);
        pCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        plp.setMarginStart(UiKit.dp(act, 12));
        pCol.setLayoutParams(plp);
        pCol.addView(UiKit.label(act, "This device", 15f,
                ThemeManager.textPrimary(act), UiKit.fontBold(act)));
        TextView pSub = UiKit.label(act, "No account \u00B7 All data stored locally", 12f,
                ThemeManager.textMuted(act), UiKit.fontRegular(act));
        pSub.setPadding(0, UiKit.dp(act, 2), 0, 0);
        pCol.addView(pSub);
        profRow.addView(pCol);

        TextView backupBtn = UiKit.pillButton(act, "Backup", false);
        backupBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("application/json");
                i.putExtra(Intent.EXTRA_TITLE, "kaitube-backup.json");
                act.startActivityForResult(i, REQ_EXPORT_BACKUP);
            }
        });
        profRow.addView(backupBtn);

        TextView restoreBtn = UiKit.pillButton(act, "Restore", false);
        LinearLayout.LayoutParams rblp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rblp.setMarginStart(UiKit.dp(act, 6));
        restoreBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");
                act.startActivityForResult(i, REQ_IMPORT_BACKUP);
            }
        });
        profRow.addView(restoreBtn, rblp);
        profCard.addView(profRow);
        body.addView(profCard);

        // 2. APPEARANCE CARD
        body.addView(sectionTitle("APPEARANCE"));
        LinearLayout appCard = groupCard();

        LinearLayout themeWrap = new LinearLayout(act);
        themeWrap.setOrientation(LinearLayout.VERTICAL);
        themeWrap.setPadding(UiKit.dp(act, 14), UiKit.dp(act, 14), UiKit.dp(act, 14), UiKit.dp(act, 14));
        themeWrap.addView(UiKit.label(act, "Theme", 13f, ThemeManager.textMuted(act), UiKit.fontSemiBold(act)));

        HorizontalScrollView themeHsv = new HorizontalScrollView(act);
        themeHsv.setHorizontalScrollBarEnabled(false);
        LinearLayout themeSeg = new LinearLayout(act);
        themeSeg.setOrientation(LinearLayout.HORIZONTAL);
        themeSeg.setPadding(0, UiKit.dp(act, 2), 0, UiKit.dp(act, 2));
        LinearLayout.LayoutParams tslp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        tslp.topMargin = UiKit.dp(act, 8);
        int curTheme = ThemeManager.getThemeMode(act);
        for (int i = 0; i < ThemeManager.THEME_NAMES.length; i++) {
            final int mode = i;
            boolean on = (i == curTheme);
            TextView seg = UiKit.label(act, ThemeManager.THEME_NAMES[i], 12.5f,
                    on ? ThemeManager.onAccentColor(act) : ThemeManager.textPrimary(act),
                    on ? UiKit.fontBold(act) : UiKit.fontMedium(act));
            seg.setGravity(Gravity.CENTER);
            seg.setBackground(UiKit.roundedRect(
                    on ? ThemeManager.accent(act) : ThemeManager.bgColor(act),
                    UiKit.dp(act, 10), UiKit.dp(act, 1),
                    on ? ThemeManager.accent(act) : ThemeManager.lineColor(act)));
            seg.setPadding(UiKit.dp(act, 13), UiKit.dp(act, 8), UiKit.dp(act, 13), UiKit.dp(act, 8));
            seg.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    ThemeManager.prefs(act).edit().putInt(ThemeManager.KEY_THEME, mode).apply();
                    ThemeManager.syncLauncherIcon(act);
                    renderAllSettings(sv);
                }
            });
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            slp.setMarginEnd(UiKit.dp(act, 7));
            themeSeg.addView(seg, slp);
        }
        themeHsv.addView(themeSeg);
        themeWrap.addView(themeHsv, tslp);
        appCard.addView(themeWrap);
        appCard.addView(UiKit.divider(act));

        LinearLayout accWrap = new LinearLayout(act);
        accWrap.setOrientation(LinearLayout.VERTICAL);
        accWrap.setPadding(UiKit.dp(act, 14), UiKit.dp(act, 14), UiKit.dp(act, 14), UiKit.dp(act, 8));
        accWrap.addView(UiKit.label(act,
                ThemeManager.isAdaptive(act) ? "Accent color (Auto from Wallpaper in Adaptive mode)" : "Accent color",
                13f, ThemeManager.textMuted(act), UiKit.fontSemiBold(act)));

        GridLayout swGrid = new GridLayout(act);
        swGrid.setColumnCount(4);
        LinearLayout.LayoutParams sglp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        sglp.topMargin = UiKit.dp(act, 10);
        int curAcc = ThemeManager.getAccentIndex(act);
        int dotPx = UiKit.dp(act, 36);
        for (int i = 0; i < ThemeManager.ACCENT_COLORS.length; i++) {
            final int idx = i;
            LinearLayout cell = new LinearLayout(act);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            GridLayout.LayoutParams glp = new GridLayout.LayoutParams();
            glp.width = 0;
            glp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
            glp.bottomMargin = UiKit.dp(act, 12);
            cell.setLayoutParams(glp);

            FrameLayout dot = new FrameLayout(act);
            dot.setBackground(UiKit.circle(ThemeManager.ACCENT_COLORS[i],
                    idx == curAcc ? UiKit.dp(act, 2) : 0, ThemeManager.selectionBorderColor(act)));
            dot.setLayoutParams(new LinearLayout.LayoutParams(dotPx, dotPx));
            if (idx == curAcc) {
                ImageView chk = UiKit.iconView(act, R.drawable.ic_check, 17, 0xFFFFFFFF);
                FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(UiKit.dp(act, 17), UiKit.dp(act, 17));
                clp.gravity = Gravity.CENTER;
                dot.addView(chk, clp);
            }
            cell.addView(dot);

            cell.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    ThemeManager.prefs(act).edit().putInt(ThemeManager.KEY_ACCENT, idx).apply();
                    ThemeManager.syncLauncherIcon(act);
                    renderAllSettings(sv);
                }
            });
            swGrid.addView(cell);
        }
        accWrap.addView(swGrid, sglp);
        appCard.addView(accWrap);
        appCard.addView(UiKit.divider(act));

        LinearLayout fontWrap = new LinearLayout(act);
        fontWrap.setOrientation(LinearLayout.VERTICAL);
        fontWrap.setPadding(UiKit.dp(act, 14), UiKit.dp(act, 12), UiKit.dp(act, 14), UiKit.dp(act, 12));
        fontWrap.addView(UiKit.label(act, "App System Font", 13f, ThemeManager.textMuted(act), UiKit.fontSemiBold(act)));

        HorizontalScrollView fontHsv = new HorizontalScrollView(act);
        fontHsv.setHorizontalScrollBarEnabled(false);
        LinearLayout fontRow = new LinearLayout(act);
        fontRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams frlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        frlp.topMargin = UiKit.dp(act, 10);
        int curFont = ThemeManager.getAppFont(act);
        for (int i = 0; i < ThemeManager.APP_FONT_NAMES.length; i++) {
            final int fIdx = i;
            boolean sel = (fIdx == curFont);
            TextView chip = UiKit.label(act, ThemeManager.APP_FONT_NAMES[i], 12.5f,
                    sel ? ThemeManager.onAccentColor(act) : ThemeManager.textPrimary(act),
                    UiKit.resolveFontForId(act, fIdx, sel ? 3 : 1));
            chip.setPadding(UiKit.dp(act, 14), UiKit.dp(act, 8), UiKit.dp(act, 14), UiKit.dp(act, 8));
            chip.setBackground(UiKit.roundedRect(
                    sel ? ThemeManager.accent(act) : ThemeManager.surfaceAltColor(act),
                    UiKit.dp(act, 18), sel ? 0 : 1, ThemeManager.lineColor(act)));
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    ThemeManager.setAppFont(act, fIdx);
                    renderAllSettings(sv);
                }
            });
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            clp.setMarginEnd(UiKit.dp(act, 8));
            fontRow.addView(chip, clp);
        }
        fontHsv.addView(fontRow);
        fontWrap.addView(fontHsv, frlp);
        appCard.addView(fontWrap);
        appCard.addView(UiKit.divider(act));

        LinearLayout radWrap = new LinearLayout(act);
        radWrap.setOrientation(LinearLayout.VERTICAL);
        radWrap.setPadding(UiKit.dp(act, 14), UiKit.dp(act, 12), UiKit.dp(act, 14), UiKit.dp(act, 12));

        LinearLayout radHead = new LinearLayout(act);
        radHead.setOrientation(LinearLayout.HORIZONTAL);
        radHead.setGravity(Gravity.CENTER_VERTICAL);
        TextView radTitle = UiKit.label(act, "Card corner radius", 14f,
                ThemeManager.textPrimary(act), UiKit.fontMedium(act));
        radTitle.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        radHead.addView(radTitle);
        final TextView radVal = UiKit.label(act, ThemeManager.cardCornerDp(act) + " dp", 12f,
                ThemeManager.accent(act), UiKit.fontBold(act));
        radHead.addView(radVal);
        radWrap.addView(radHead);

        SeekBar cornerBar = new SeekBar(act);
        cornerBar.setMax(20);
        cornerBar.setProgress(ThemeManager.cardCornerDp(act));
        cornerBar.getProgressDrawable().setColorFilter(ThemeManager.accent(act), PorterDuff.Mode.SRC_IN);
        cornerBar.getThumb().setColorFilter(ThemeManager.accent(act), PorterDuff.Mode.SRC_IN);
        cornerBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int r = Math.max(4, progress);
                radVal.setText(r + " dp");
                ThemeManager.prefs(act).edit().putInt(ThemeManager.KEY_CORNER_DP, r).apply();
            }

            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        LinearLayout.LayoutParams cblp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        cblp.topMargin = UiKit.dp(act, 6);
        radWrap.addView(cornerBar, cblp);
        appCard.addView(radWrap);
        appCard.addView(UiKit.divider(act));
        appCard.addView(UiKit.settingToggleRow(act, "Match app icon to theme",
                "Updates launcher icon color with theme & wallpaper",
                ThemeManager.isDynamicLauncherIconEnabled(act), new UiKit.ToggleCallback() {
                    @Override
                    public void onChanged(boolean value) {
                        ThemeManager.setDynamicLauncherIconEnabled(act, value);
                        Toast.makeText(act,
                                value ? "Launcher icon will match active theme" : "Restored classic red launcher icon",
                                Toast.LENGTH_SHORT).show();
                    }
                }));

        body.addView(appCard);

        // 3. PLAYBACK & DECODER CARD
        body.addView(sectionTitle("PLAYBACK & DECODER"));
        LinearLayout pbCard = groupCard();

        LinearLayout decWrap = new LinearLayout(act);
        decWrap.setOrientation(LinearLayout.VERTICAL);
        decWrap.setPadding(UiKit.dp(act, 14), UiKit.dp(act, 14), UiKit.dp(act, 14), UiKit.dp(act, 14));
        decWrap.addView(UiKit.label(act, "Video decoder engine", 13f,
                ThemeManager.textMuted(act), UiKit.fontSemiBold(act)));

        LinearLayout decSeg = new LinearLayout(act);
        decSeg.setOrientation(LinearLayout.HORIZONTAL);
        decSeg.setBackground(UiKit.roundedRect(ThemeManager.bgColor(act), UiKit.dp(act, 12), 1, ThemeManager.lineColor(act)));
        decSeg.setPadding(UiKit.dp(act, 4), UiKit.dp(act, 4), UiKit.dp(act, 4), UiKit.dp(act, 4));
        LinearLayout.LayoutParams dslp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        dslp.topMargin = UiKit.dp(act, 8);
        int curDec = ThemeManager.getDecoderMode(act);
        String[] shortDec = {"HW+", "HW", "SW"};
        for (int i = 0; i < shortDec.length; i++) {
            final int mode = i;
            boolean on = (i == curDec);
            TextView seg = UiKit.label(act, shortDec[i], 12.5f,
                    on ? ThemeManager.onAccentColor(act) : ThemeManager.textMuted(act),
                    on ? UiKit.fontBold(act) : UiKit.fontMedium(act));
            seg.setGravity(Gravity.CENTER);
            if (on) seg.setBackground(UiKit.roundedRect(ThemeManager.accent(act), UiKit.dp(act, 9), 0, 0));
            seg.setPadding(0, UiKit.dp(act, 8), 0, UiKit.dp(act, 8));
            seg.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    ThemeManager.setDecoderMode(act, mode);
                    PlayerEngine.get(act).applyDecoderSettingIfChanged();
                    renderAllSettings(sv);
                }
            });
            decSeg.addView(seg, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        }
        decWrap.addView(decSeg, dslp);

        pbCard.addView(decWrap);
        pbCard.addView(UiKit.divider(act));

        LinearLayout qWrap = new LinearLayout(act);
        qWrap.setOrientation(LinearLayout.VERTICAL);
        qWrap.setPadding(UiKit.dp(act, 14), UiKit.dp(act, 12), UiKit.dp(act, 14), UiKit.dp(act, 14));
        qWrap.addView(UiKit.label(act, "Always play video in", 13f,
                ThemeManager.textMuted(act), UiKit.fontSemiBold(act)));

        LinearLayout qRow = new LinearLayout(act);
        qRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams qrlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        qrlp.topMargin = UiKit.dp(act, 8);
        final int[] qHeights = {360, 480, 720, 1080, 2160};
        final String[] qLabels = {"360p", "480p", "720p", "1080p", "4K"};
        int curQ = ThemeManager.defaultQuality(act);
        for (int i = 0; i < qHeights.length; i++) {
            final int h = qHeights[i];
            boolean on = (curQ == h);
            TextView pill = UiKit.label(act, qLabels[i], 12f,
                    on ? ThemeManager.onAccentColor(act) : ThemeManager.textMuted(act),
                    on ? UiKit.fontBold(act) : UiKit.fontMedium(act));
            pill.setGravity(Gravity.CENTER);
            pill.setBackground(UiKit.roundedRect(
                    on ? ThemeManager.accent(act) : ThemeManager.surface2Color(act),
                    UiKit.dp(act, 10), 0, 0));
            pill.setPadding(0, UiKit.dp(act, 8), 0, UiKit.dp(act, 8));
            LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) qlp.setMarginStart(UiKit.dp(act, 6));
            pill.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    ThemeManager.prefs(act).edit().putInt(ThemeManager.KEY_DEFAULT_QUALITY, h).apply();
                    renderAllSettings(sv);
                }
            });
            qRow.addView(pill, qlp);
        }
        qWrap.addView(qRow, qrlp);
        pbCard.addView(qWrap);
        pbCard.addView(UiKit.divider(act));

        pbCard.addView(UiKit.settingToggleRow(act, "Background play",
                null,
                ThemeManager.isBgPlay(act), new UiKit.ToggleCallback() {
                    @Override
                    public void onChanged(boolean value) {
                        ThemeManager.prefs(act).edit().putBoolean(ThemeManager.KEY_BG_PLAY, value).apply();
                    }
                }));
        pbCard.addView(UiKit.divider(act));
        pbCard.addView(UiKit.settingToggleRow(act, "Picture-in-picture",
                null,
                ThemeManager.isPipEnabled(act), new UiKit.ToggleCallback() {
                    @Override
                    public void onChanged(boolean value) {
                        ThemeManager.prefs(act).edit().putBoolean(ThemeManager.KEY_PIP, value).apply();
                    }
                }));
        pbCard.addView(UiKit.divider(act));

        LinearLayout subWrap = new LinearLayout(act);
        subWrap.setOrientation(LinearLayout.VERTICAL);
        subWrap.setPadding(UiKit.dp(act, 14), UiKit.dp(act, 10), UiKit.dp(act, 14), UiKit.dp(act, 12));
        int curSubSp = Math.round(ThemeManager.prefs(act).getFloat(ThemeManager.KEY_SUB_SIZE, 14f));
        final TextView subSizeLbl = UiKit.label(act, "Subtitle size: " + curSubSp + " sp", 12.5f,
                ThemeManager.textMuted(act), UiKit.fontMedium(act));
        subWrap.addView(subSizeLbl);
        SeekBar subSizeBar = new SeekBar(act);
        subSizeBar.setMax(12);
        subSizeBar.setProgress(Math.max(0, curSubSp - 10));
        subSizeBar.getProgressDrawable().setColorFilter(ThemeManager.accent(act), PorterDuff.Mode.SRC_IN);
        subSizeBar.getThumb().setColorFilter(ThemeManager.accent(act), PorterDuff.Mode.SRC_IN);
        subSizeBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int p, boolean u) {
                int sp = 10 + p;
                subSizeLbl.setText("Subtitle size: " + sp + " sp");
                ThemeManager.prefs(act).edit().putFloat(ThemeManager.KEY_SUB_SIZE, sp).apply();
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        subWrap.addView(subSizeBar);

        int curSubOp = ThemeManager.prefs(act).getInt(ThemeManager.KEY_SUB_OPACITY, 75);
        final TextView subOpLbl = UiKit.label(act, "Subtitle background opacity: " + curSubOp + "%", 12.5f,
                ThemeManager.textMuted(act), UiKit.fontMedium(act));
        subOpLbl.setPadding(0, UiKit.dp(act, 8), 0, 0);
        subWrap.addView(subOpLbl);
        SeekBar subOpBar = new SeekBar(act);
        subOpBar.setMax(100);
        subOpBar.setProgress(curSubOp);
        subOpBar.getProgressDrawable().setColorFilter(ThemeManager.accent(act), PorterDuff.Mode.SRC_IN);
        subOpBar.getThumb().setColorFilter(ThemeManager.accent(act), PorterDuff.Mode.SRC_IN);
        subOpBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int p, boolean u) {
                subOpLbl.setText("Subtitle background opacity: " + p + "%");
                ThemeManager.prefs(act).edit().putInt(ThemeManager.KEY_SUB_OPACITY, p).apply();
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        subWrap.addView(subOpBar);
        pbCard.addView(subWrap);
        pbCard.addView(UiKit.divider(act));
        pbCard.addView(UiKit.settingToggleRow(act, "Autoplay next",
                null,
                ThemeManager.isAutoplay(act), new UiKit.ToggleCallback() {
                    @Override
                    public void onChanged(boolean value) {
                        ThemeManager.prefs(act).edit().putBoolean(ThemeManager.KEY_AUTOPLAY, value).apply();
                    }
                }));
        body.addView(pbCard);

        // 4. PLAYER GESTURES CARD
        body.addView(sectionTitle("PLAYER GESTURES"));
        LinearLayout gestCard = groupCard();
        gestCard.addView(UiKit.settingToggleRow(act, "Double-tap to seek",
                null,
                ThemeManager.prefs(act).getBoolean(ThemeManager.KEY_GESTURE_SEEK, true),
                new UiKit.ToggleCallback() {
                    @Override
                    public void onChanged(boolean value) {
                        ThemeManager.prefs(act).edit().putBoolean(ThemeManager.KEY_GESTURE_SEEK, value).apply();
                    }
                }));
        gestCard.addView(UiKit.divider(act));
        gestCard.addView(UiKit.settingToggleRow(act, "Swipe for volume",
                null,
                ThemeManager.prefs(act).getBoolean(ThemeManager.KEY_GESTURE_VOL, true),
                new UiKit.ToggleCallback() {
                    @Override
                    public void onChanged(boolean value) {
                        ThemeManager.prefs(act).edit().putBoolean(ThemeManager.KEY_GESTURE_VOL, value).apply();
                    }
                }));
        gestCard.addView(UiKit.divider(act));
        gestCard.addView(UiKit.settingToggleRow(act, "Swipe for brightness",
                null,
                ThemeManager.prefs(act).getBoolean(ThemeManager.KEY_GESTURE_BRIGHT, true),
                new UiKit.ToggleCallback() {
                    @Override
                    public void onChanged(boolean value) {
                        ThemeManager.prefs(act).edit().putBoolean(ThemeManager.KEY_GESTURE_BRIGHT, value).apply();
                    }
                }));
        body.addView(gestCard);

        // 5. DOWNLOADS & PRIVACY CARD
        body.addView(sectionTitle("DOWNLOADS & PRIVACY"));
        LinearLayout privCard = groupCard();
        privCard.addView(UiKit.settingToggleRow(act, "Wi-Fi only downloads",
                null,
                ThemeManager.isWifiOnlyDownloads(act), new UiKit.ToggleCallback() {
                    @Override
                    public void onChanged(boolean value) {
                        ThemeManager.prefs(act).edit().putBoolean(ThemeManager.KEY_WIFI_ONLY_DL, value).apply();
                    }
                }));
        privCard.addView(UiKit.divider(act));
        privCard.addView(UiKit.settingToggleRow(act, "Pause recommendation learning",
                null,
                RecommendationEngine.isLearningPaused(act), new UiKit.ToggleCallback() {
                    @Override
                    public void onChanged(boolean value) {
                        RecommendationEngine.setLearningPaused(act, value);
                    }
                }));
        privCard.addView(UiKit.divider(act));
        privCard.addView(UiKit.sheetRow(act, R.drawable.ic_trash,
                "Clear learned recommendations", null, null, false, new Runnable() {
                    @Override
                    public void run() {
                        RecommendationEngine.clearLearnedData(act);
                        Toast.makeText(act, "Recommendation profile reset", Toast.LENGTH_SHORT).show();
                    }
                }));
        privCard.addView(UiKit.divider(act));
        privCard.addView(UiKit.settingToggleRow(act, "Incognito mode",
                null,
                ThemeManager.isIncognito(act), new UiKit.ToggleCallback() {
                    @Override
                    public void onChanged(boolean value) {
                        ThemeManager.prefs(act).edit().putBoolean(ThemeManager.KEY_INCOGNITO, value).apply();
                        ThemeManager.syncLauncherIcon(act);
                        renderAllSettings(sv);
                    }
                }));
        privCard.addView(UiKit.divider(act));
        privCard.addView(UiKit.sheetRow(act, R.drawable.ic_trash,
                "Clear watch history", null, null, false, new Runnable() {
                    @Override
                    public void run() {
                        KaiTubeDb.get(act).clearHistory();
                        Toast.makeText(act, "Watch history cleared", Toast.LENGTH_SHORT).show();
                    }
                }));
        privCard.addView(UiKit.divider(act));
        privCard.addView(UiKit.sheetRow(act, R.drawable.ic_trash,
                "Clear search history", null, null, false, new Runnable() {
                    @Override
                    public void run() {
                        KaiTubeDb.get(act).clearRecentSearches();
                        Toast.makeText(act, "Search history cleared", Toast.LENGTH_SHORT).show();
                    }
                }));
        body.addView(privCard);

        // HOME SCREEN WIDGETS
        body.addView(sectionTitle("HOME SCREEN WIDGETS"));
        LinearLayout widgetCard = groupCard();
        widgetCard.addView(UiKit.sheetRow(act, R.drawable.ic_sun,
                "Widget Style",
                WidgetStateStore.getStyleSummary(act),
                null, false, new Runnable() {
                    @Override
                    public void run() {
                        KaiTubeWidgetHelper.showWidgetStudioSheet(act, new Runnable() {
                            @Override
                            public void run() {
                                renderAllSettings(sv);
                            }
                        });
                    }
                }));
        widgetCard.addView(UiKit.divider(act));
        widgetCard.addView(UiKit.sheetRow(act, R.drawable.ic_pin,
                "Add KaiTube Music Widget",
                null,
                null, false, new Runnable() {
                    @Override
                    public void run() {
                        KaiTubeWidgetHelper.requestPinWidget(act);
                    }
                }));
        body.addView(widgetCard);

        // UPDATES
        final String curVer = AppUpdateManager.getInstalledVersionName(act);
        body.addView(sectionTitle("UPDATES"));
        LinearLayout updCard = groupCard();
        updCard.addView(UiKit.sheetRow(act, R.drawable.ic_download,
                "Check for updates",
                "Current: v" + curVer + " \u00B7 GitHub Releases",
                null, false, new Runnable() {
                    @Override
                    public void run() {
                        AppUpdateManager.checkManually(act);
                    }
                }));
        updCard.addView(UiKit.divider(act));
        updCard.addView(UiKit.settingToggleRow(act,
                "Auto-check updates",
                "Check GitHub Releases once a day",
                AppUpdateManager.isAutoCheckEnabled(act),
                new UiKit.OnToggleListener() {
                    @Override
                    public void onToggle(boolean checked) {
                        AppUpdateManager.setAutoCheckEnabled(act, checked);
                    }
                }));
        updCard.addView(UiKit.divider(act));
        updCard.addView(UiKit.settingToggleRow(act,
                "Include pre-releases",
                "Receive beta and test builds",
                AppUpdateManager.isIncludePrereleases(act),
                new UiKit.OnToggleListener() {
                    @Override
                    public void onToggle(boolean checked) {
                        AppUpdateManager.setIncludePrereleases(act, checked);
                    }
                }));
        body.addView(updCard);

        // ABOUT KAITUBE
        body.addView(sectionTitle("ABOUT KAITUBE"));
        LinearLayout aboutCard = groupCard();
        aboutCard.addView(UiKit.sheetRow(act, R.drawable.ic_subs,
                "Developer", "Kasif Reza \u00B7 kasifdeveloper@gmail.com", null, false, new Runnable() {
                    @Override
                    public void run() {
                        sendAlphaFeedbackEmail("KaiTube v" + curVer, "");
                    }
                }));
        aboutCard.addView(UiKit.divider(act));
        aboutCard.addView(UiKit.sheetRow(act, R.drawable.ic_explore,
                "GitHub Repository", "github.com/kasifdeveloper/KaiTube", null, false, new Runnable() {
                    @Override
                    public void run() {
                        AppUpdateManager.openUrl(act, AppUpdateManager.REPO_WEB_URL);
                    }
                }));
        aboutCard.addView(UiKit.divider(act));
        aboutCard.addView(UiKit.sheetRow(act, R.drawable.ic_comment,
                "Report a bug or feedback", null, null, false, new Runnable() {
                    @Override
                    public void run() {
                        showAlphaBugReportSheet();
                    }
                }));
        aboutCard.addView(UiKit.divider(act));
        aboutCard.addView(UiKit.sheetRow(act, R.drawable.ic_shield,
                "KaiTube v" + curVer, "Open-Source Edition \u00B7 Pure Java + Media3", null, false, null));
        body.addView(aboutCard);

        TextView foot = UiKit.label(act, "KaiTube v" + curVer + " \u00B7 Developed by Kasif Reza \u00B7 Pure Java + Media3", 11.5f,
                ThemeManager.textMuted(act), UiKit.fontMedium(act));
        foot.setGravity(Gravity.CENTER);
        foot.setPadding(0, UiKit.dp(act, 22), 0, UiKit.dp(act, 8));
        body.addView(foot);
    }

    private void showAlphaBugReportSheet() {
        final String[] categories = {"Playback", "Downloads", "Home Feed", "Light Mode / UI", "Other"};
        final String[] selectedCat = {categories[0]};
        final String curVer = AppUpdateManager.getInstalledVersionName(act);
        final String deviceInfo = "App: KaiTube v" + curVer + " (Build " + AppUpdateManager.getInstalledVersionCode(act) + ")\n"
                + "Android: " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")\n"
                + "Device: " + Build.MANUFACTURER + " " + Build.MODEL;

        UiKit.showBottomSheet(act, "Report a Bug / Feedback",
                "Formatted report will be sent to kasifdeveloper@gmail.com",
                new UiKit.SheetContentBuilder() {
                    @Override
                    public void build(LinearLayout sheetBody, final Dialog dialog) {
                        final LinearLayout chipRow = new LinearLayout(act);
                        chipRow.setOrientation(LinearLayout.HORIZONTAL);
                        chipRow.setPadding(UiKit.dp(act, 6), UiKit.dp(act, 2),
                                UiKit.dp(act, 6), UiKit.dp(act, 10));

                        HorizontalScrollView hsv = new HorizontalScrollView(act);
                        hsv.setHorizontalScrollBarEnabled(false);
                        hsv.addView(chipRow);
                        sheetBody.addView(hsv);

                        final Runnable[] rebuild = new Runnable[1];
                        rebuild[0] = new Runnable() {
                            @Override
                            public void run() {
                                chipRow.removeAllViews();
                                for (final String cat : categories) {
                                    chipRow.addView(UiKit.chip(act, cat, cat.equals(selectedCat[0]), new Runnable() {
                                        @Override
                                        public void run() {
                                            selectedCat[0] = cat;
                                            rebuild[0].run();
                                        }
                                    }));
                                }
                            }
                        };
                        rebuild[0].run();

                        final EditText bugInput = new EditText(act);
                        bugInput.setHint("Describe the issue or feedback...");
                        bugInput.setHintTextColor(ThemeManager.textMuted(act));
                        bugInput.setTextColor(ThemeManager.textPrimary(act));
                        bugInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
                        bugInput.setTypeface(UiKit.fontRegular(act));
                        bugInput.setMinLines(4);
                        bugInput.setMaxLines(7);
                        bugInput.setGravity(Gravity.TOP | Gravity.START);
                        bugInput.setBackground(UiKit.roundedRect(ThemeManager.surface2Color(act),
                                UiKit.dp(act, 12), UiKit.dp(act, 1),
                                ThemeManager.lineColor(act)));
                        bugInput.setPadding(UiKit.dp(act, 14), UiKit.dp(act, 12),
                                UiKit.dp(act, 14), UiKit.dp(act, 12));
                        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                        ilp.setMargins(UiKit.dp(act, 8), 0, UiKit.dp(act, 8), UiKit.dp(act, 10));
                        sheetBody.addView(bugInput, ilp);

                        TextView diagTv = UiKit.label(act,
                                "Auto-attached diagnostics:\n" + deviceInfo, 11.5f,
                                ThemeManager.textMuted(act), UiKit.fontRegular(act));
                        diagTv.setBackground(UiKit.roundedRect(ThemeManager.surface2Color(act),
                                UiKit.dp(act, 10), 0, 0));
                        diagTv.setPadding(UiKit.dp(act, 12), UiKit.dp(act, 8),
                                UiKit.dp(act, 12), UiKit.dp(act, 8));
                        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                        dlp.setMargins(UiKit.dp(act, 8), 0, UiKit.dp(act, 8), UiKit.dp(act, 12));
                        sheetBody.addView(diagTv, dlp);

                        TextView sendBtn = UiKit.primaryButton(act, "Send Report", new Runnable() {
                            @Override
                            public void run() {
                                String desc = bugInput.getText().toString().trim();
                                if (desc.isEmpty()) {
                                    Toast.makeText(act, "Please describe the issue first", Toast.LENGTH_SHORT).show();
                                    return;
                                }
                                String subject = "[KaiTube v" + curVer + "] " + selectedCat[0];
                                String mailBody = "Category: " + selectedCat[0] + "\n\n"
                                        + "Details:\n" + desc + "\n\n"
                                        + "--- Device Info ---\n" + deviceInfo;
                                sendAlphaFeedbackEmail(subject, mailBody);
                                dialog.dismiss();
                            }
                        });
                        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT, UiKit.dp(act, 48));
                        slp.setMargins(UiKit.dp(act, 8), 0, UiKit.dp(act, 8), UiKit.dp(act, 4));
                        sheetBody.addView(sendBtn, slp);
                    }
                });
    }

    private void sendAlphaFeedbackEmail(String subject, String mailBody) {
        String mailtoUri = "mailto:kasifdeveloper@gmail.com"
                + "?subject=" + Uri.encode(subject)
                + "&body=" + Uri.encode(mailBody);
        try {
            Intent gmail = new Intent(Intent.ACTION_SENDTO, Uri.parse(mailtoUri));
            gmail.setPackage("com.google.android.gm");
            act.startActivity(gmail);
        } catch (Throwable t) {
            try {
                Intent fallback = new Intent(Intent.ACTION_SENDTO, Uri.parse(mailtoUri));
                act.startActivity(Intent.createChooser(fallback, "Send via email"));
            } catch (Throwable t2) {
                Toast.makeText(act, "Email: kasifdeveloper@gmail.com", Toast.LENGTH_LONG).show();
            }
        }
    }

    private LinearLayout groupCard() {
        LinearLayout card = new LinearLayout(act);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(UiKit.roundedRect(
                ThemeManager.surfaceColor(act), UiKit.dp(act, 16), 1, ThemeManager.lineColor(act)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = UiKit.dp(act, 6);
        card.setLayoutParams(lp);
        return card;
    }

    private TextView sectionTitle(String text) {
        TextView tv = UiKit.label(act, text, 11.5f, ThemeManager.accent(act), UiKit.fontBold(act));
        tv.setLetterSpacing(0.07f);
        tv.setPadding(UiKit.dp(act, 6), UiKit.dp(act, 18), UiKit.dp(act, 6), UiKit.dp(act, 8));
        return tv;
    }

    @Override
    public boolean onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode != REQ_EXPORT_BACKUP && requestCode != REQ_IMPORT_BACKUP) return false;
        if (resultCode != Activity.RESULT_OK || data == null || data.getData() == null) return true;
        Uri uri = data.getData();
        if (requestCode == REQ_EXPORT_BACKUP) {
            try {
                String json = KaiTubeDb.get(act).exportBackupJson();
                OutputStream os = act.getContentResolver().openOutputStream(uri);
                if (os != null) {
                    os.write(json.getBytes("UTF-8"));
                    os.close();
                    Toast.makeText(act, "Backup saved successfully", Toast.LENGTH_SHORT).show();
                }
            } catch (Throwable t) {
                Toast.makeText(act, "Backup save failed", Toast.LENGTH_SHORT).show();
            }
        } else if (requestCode == REQ_IMPORT_BACKUP) {
            try {
                InputStream is = act.getContentResolver().openInputStream(uri);
                if (is != null) {
                    BufferedReader br = new BufferedReader(new InputStreamReader(is, "UTF-8"));
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = br.readLine()) != null) sb.append(line);
                    br.close();
                    int n = KaiTubeDb.get(act).importBackupJson(sb.toString());
                    Toast.makeText(act,
                            n > 0 ? ("Restored " + n + " items") : "Invalid backup file",
                            Toast.LENGTH_SHORT).show();
                }
            } catch (Throwable t) {
                Toast.makeText(act, "Restore failed", Toast.LENGTH_SHORT).show();
            }
        }
        return true;
    }
}
