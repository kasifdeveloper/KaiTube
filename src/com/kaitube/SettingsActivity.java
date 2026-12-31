package com.kaitube;

import android.app.Activity;
import android.app.Dialog;
import android.os.Build;
import android.util.TypedValue;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.content.Intent;
import android.net.Uri;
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
    private MiniPlayerHost miniPlayerHost;

    private static final int REQ_EXPORT_BACKUP = 701;
    private static final int REQ_IMPORT_BACKUP = 702;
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
        body.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 4), UiKit.dp(this, 14), UiKit.dp(this, 96));
        sv.addView(body);

        renderAllSettings(sv);
        setContentView(root);
        miniPlayerHost = MiniPlayerHost.attach(this);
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

        HorizontalScrollView themeHsv = new HorizontalScrollView(this);
        themeHsv.setHorizontalScrollBarEnabled(false);
        LinearLayout themeSeg = new LinearLayout(this);
        themeSeg.setOrientation(LinearLayout.HORIZONTAL);
        themeSeg.setPadding(0, UiKit.dp(this, 2), 0, UiKit.dp(this, 2));
        LinearLayout.LayoutParams tslp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        tslp.topMargin = UiKit.dp(this, 8);
        int curTheme = ThemeManager.getThemeMode(this);
        for (int i = 0; i < ThemeManager.THEME_NAMES.length; i++) {
            final int mode = i;
            boolean on = (i == curTheme);
            TextView seg = UiKit.label(this, ThemeManager.THEME_NAMES[i], 12.5f,
                    on ? ThemeManager.onAccentColor(this) : ThemeManager.textPrimary(this),
                    on ? UiKit.fontBold(this) : UiKit.fontMedium(this));
            seg.setGravity(Gravity.CENTER);
            seg.setBackground(UiKit.roundedRect(
                    on ? ThemeManager.accent(this) : ThemeManager.bgColor(this),
                    UiKit.dp(this, 10), UiKit.dp(this, 1),
                    on ? ThemeManager.accent(this) : ThemeManager.lineColor(this)));
            seg.setPadding(UiKit.dp(this, 13), UiKit.dp(this, 8), UiKit.dp(this, 13), UiKit.dp(this, 8));
            seg.setOnClickListener(new View.OnClickListener() {
    @Override
            public void onClick(View v) {
                    ThemeManager.prefs(SettingsActivity.this).edit().putInt(ThemeManager.KEY_THEME, mode).apply();
                            ThemeManager.syncLauncherIcon(SettingsActivity.this);
        renderAllSettings(sv);
    }
        });
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            slp.setMarginEnd(UiKit.dp(this, 7));
            themeSeg.addView(seg, slp);
    }
        themeHsv.addView(themeSeg);
        themeWrap.addView(themeHsv, tslp);
        appCard.addView(themeWrap);
        appCard.addView(UiKit.divider(this));

        // Accent color swatches (4x2 crisp 36dp circles with vector ic_check)
        LinearLayout accWrap = new LinearLayout(this);
        accWrap.setOrientation(LinearLayout.VERTICAL);
        accWrap.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 14), UiKit.dp(this, 14), UiKit.dp(this, 8));
        accWrap.addView(UiKit.label(this, ThemeManager.isAdaptive(this) ? "Accent color (Auto from Wallpaper in Adaptive mode)" : "Accent color", 13f, ThemeManager.textMuted(this), UiKit.fontSemiBold(this)));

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
                    idx == curAcc ? UiKit.dp(this, 2) : 0, ThemeManager.selectionBorderColor(this)));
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
                            ThemeManager.syncLauncherIcon(SettingsActivity.this);
        renderAllSettings(sv);
    }
        });
            swGrid.addView(cell);
    }
        accWrap.addView(swGrid, sglp);
        appCard.addView(accWrap);
        appCard.addView(UiKit.divider(this));

        // Global App System Font (applies to both Video & Music tabs)
        LinearLayout fontWrap = new LinearLayout(this);
        fontWrap.setOrientation(LinearLayout.VERTICAL);
        fontWrap.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 12), UiKit.dp(this, 14), UiKit.dp(this, 12));
        fontWrap.addView(UiKit.label(this, "App System Font", 13f, ThemeManager.textMuted(this), UiKit.fontSemiBold(this)));

        HorizontalScrollView fontHsv = new HorizontalScrollView(this);
        fontHsv.setHorizontalScrollBarEnabled(false);
        LinearLayout fontRow = new LinearLayout(this);
        fontRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams frlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        frlp.topMargin = UiKit.dp(this, 10);
        int curFont = ThemeManager.getAppFont(this);
        for (int i = 0; i < ThemeManager.APP_FONT_NAMES.length; i++) {
            final int fIdx = i;
            boolean sel = (fIdx == curFont);
            TextView chip = UiKit.label(this, ThemeManager.APP_FONT_NAMES[i], 12.5f,
                    sel ? ThemeManager.onAccentColor(this) : ThemeManager.textPrimary(this),
                    UiKit.resolveFontForId(this, fIdx, sel ? 3 : 1));
            chip.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 8), UiKit.dp(this, 14), UiKit.dp(this, 8));
            chip.setBackground(UiKit.roundedRect(
                    sel ? ThemeManager.accent(this) : ThemeManager.surfaceAltColor(this),
                    UiKit.dp(this, 18), sel ? 0 : 1, ThemeManager.lineColor(this)));
            chip.setOnClickListener(new View.OnClickListener() {
    @Override
            public void onClick(View v) {
                    ThemeManager.setAppFont(SettingsActivity.this, fIdx);
        renderAllSettings(sv);
    }
        });
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            clp.setMarginEnd(UiKit.dp(this, 8));
            fontRow.addView(chip, clp);
    }
        fontHsv.addView(fontRow);
        fontWrap.addView(fontHsv, frlp);
        appCard.addView(fontWrap);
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
        appCard.addView(UiKit.divider(this));
        appCard.addView(UiKit.settingToggleRow(this, "Match app icon to theme",
                "Updates launcher icon color with theme & wallpaper",
                ThemeManager.isDynamicLauncherIconEnabled(this), new UiKit.ToggleCallback() {
    @Override
                    public void onChanged(boolean value) {
                        ThemeManager.setDynamicLauncherIconEnabled(SettingsActivity.this, value);
                        Toast.makeText(SettingsActivity.this,
                                value ? "Launcher icon will match active theme" : "Restored classic red launcher icon",
                            Toast.LENGTH_SHORT).show();
    }
                }));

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
                    on ? ThemeManager.onAccentColor(this) : ThemeManager.textMuted(this),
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

        // Minimalist decoder bar without extra hint prose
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
                    on ? ThemeManager.onAccentColor(this) : ThemeManager.textMuted(this),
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
                null,
                ThemeManager.isBgPlay(this), new UiKit.ToggleCallback() {
    @Override
                    public void onChanged(boolean value) {
                        ThemeManager.prefs(SettingsActivity.this).edit().putBoolean(ThemeManager.KEY_BG_PLAY, value).apply();
    }
                }));
        pbCard.addView(UiKit.divider(this));
        pbCard.addView(UiKit.settingToggleRow(this, "Picture-in-picture",
                null,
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
                null,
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
                null,
                ThemeManager.prefs(this).getBoolean(ThemeManager.KEY_GESTURE_SEEK, true),
                new UiKit.ToggleCallback() {
    @Override
                    public void onChanged(boolean value) {
                        ThemeManager.prefs(SettingsActivity.this).edit().putBoolean(ThemeManager.KEY_GESTURE_SEEK, value).apply();
    }
                }));
        gestCard.addView(UiKit.divider(this));
        gestCard.addView(UiKit.settingToggleRow(this, "Swipe for volume",
                null,
                ThemeManager.prefs(this).getBoolean(ThemeManager.KEY_GESTURE_VOL, true),
                new UiKit.ToggleCallback() {
    @Override
                    public void onChanged(boolean value) {
                        ThemeManager.prefs(SettingsActivity.this).edit().putBoolean(ThemeManager.KEY_GESTURE_VOL, value).apply();
    }
                }));
        gestCard.addView(UiKit.divider(this));
        gestCard.addView(UiKit.settingToggleRow(this, "Swipe for brightness",
                null,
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
                null,
                ThemeManager.isWifiOnlyDownloads(this), new UiKit.ToggleCallback() {
    @Override
                    public void onChanged(boolean value) {
                        ThemeManager.prefs(SettingsActivity.this).edit().putBoolean(ThemeManager.KEY_WIFI_ONLY_DL, value).apply();
    }
                }));
        privCard.addView(UiKit.divider(this));
        privCard.addView(UiKit.settingToggleRow(this, "Pause recommendation learning",
                null,
                RecommendationEngine.isLearningPaused(this), new UiKit.ToggleCallback() {
    @Override
                    public void onChanged(boolean value) {
                        RecommendationEngine.setLearningPaused(SettingsActivity.this, value);
    }
                }));
        privCard.addView(UiKit.divider(this));
        privCard.addView(UiKit.sheetRow(this, R.drawable.ic_trash,
                "Clear learned recommendations", null, null, false, new Runnable() {
    @Override
                    public void run() {
                        RecommendationEngine.clearLearnedData(SettingsActivity.this);
                        Toast.makeText(SettingsActivity.this, "Recommendation profile reset", Toast.LENGTH_SHORT).show();
    }
                }));
        privCard.addView(UiKit.divider(this));
        privCard.addView(UiKit.settingToggleRow(this, "Incognito mode",
                null,
                ThemeManager.isIncognito(this), new UiKit.ToggleCallback() {
    @Override
                    public void onChanged(boolean value) {
                        ThemeManager.prefs(SettingsActivity.this).edit().putBoolean(ThemeManager.KEY_INCOGNITO, value).apply();
                            ThemeManager.syncLauncherIcon(SettingsActivity.this);
        renderAllSettings(sv);
    }
                }));
        privCard.addView(UiKit.divider(this));
        privCard.addView(UiKit.sheetRow(this, R.drawable.ic_trash,
                "Clear watch history", null, null, false, new Runnable() {
    @Override
                    public void run() {
                        KaiTubeDb.get(SettingsActivity.this).clearHistory();
                        Toast.makeText(SettingsActivity.this, "Watch history cleared", Toast.LENGTH_SHORT).show();
    }
                }));
        privCard.addView(UiKit.divider(this));
        privCard.addView(UiKit.sheetRow(this, R.drawable.ic_trash,
                "Clear search history", null, null, false, new Runnable() {
    @Override
                    public void run() {
                        KaiTubeDb.get(SettingsActivity.this).clearRecentSearches();
                        Toast.makeText(SettingsActivity.this, "Search history cleared", Toast.LENGTH_SHORT).show();
    }
                }));
        body.addView(privCard);

        // ==================== HOME SCREEN WIDGETS ====================
        body.addView(sectionTitle("HOME SCREEN WIDGETS"));
        LinearLayout widgetCard = groupCard();
        widgetCard.addView(UiKit.sheetRow(this, R.drawable.ic_sun,
                "Widget Style",
                WidgetStateStore.getStyleSummary(this),
                null, false, new Runnable() {
                    @Override
                    public void run() {
                        KaiTubeWidgetHelper.showWidgetStudioSheet(SettingsActivity.this, new Runnable() {
                            @Override
                            public void run() {
                                renderAllSettings(sv);
                            }
                        });
                    }
                }));
        widgetCard.addView(UiKit.divider(this));
        widgetCard.addView(UiKit.sheetRow(this, R.drawable.ic_pin,
                "Add KaiTube Music Widget",
                null,
                null, false, new Runnable() {
                    @Override
                    public void run() {
                        KaiTubeWidgetHelper.requestPinWidget(SettingsActivity.this);
                    }
                }));
        body.addView(widgetCard);

        // ==================== UPDATES ====================
        final String curVer = AppUpdateManager.getInstalledVersionName(this);
        body.addView(sectionTitle("UPDATES"));
        LinearLayout updCard = groupCard();
        updCard.addView(UiKit.sheetRow(this, R.drawable.ic_download,
                "Check for updates",
                "Current: v" + curVer + " · GitHub Releases",
                null, false, new Runnable() {
                    @Override
                    public void run() {
                        AppUpdateManager.checkManually(SettingsActivity.this);
                    }
                }));
        updCard.addView(UiKit.divider(this));
        updCard.addView(UiKit.settingToggleRow(this,
                "Auto-check updates",
                "Check GitHub Releases once a day",
                AppUpdateManager.isAutoCheckEnabled(this),
                new UiKit.OnToggleListener() {
                    @Override
                    public void onToggle(boolean checked) {
                        AppUpdateManager.setAutoCheckEnabled(SettingsActivity.this, checked);
                    }
                }));
        updCard.addView(UiKit.divider(this));
        updCard.addView(UiKit.settingToggleRow(this,
                "Include pre-releases",
                "Receive beta and test builds",
                AppUpdateManager.isIncludePrereleases(this),
                new UiKit.OnToggleListener() {
                    @Override
                    public void onToggle(boolean checked) {
                        AppUpdateManager.setIncludePrereleases(SettingsActivity.this, checked);
                    }
                }));
        body.addView(updCard);

        // ==================== ABOUT KAITUBE ====================
        body.addView(sectionTitle("ABOUT KAITUBE"));
        LinearLayout aboutCard = groupCard();
        aboutCard.addView(UiKit.sheetRow(this, R.drawable.ic_subs,
                "Developer", "Kasif Reza · kasifdeveloper@gmail.com", null, false, new Runnable() {
    @Override
                    public void run() {
                        sendAlphaFeedbackEmail("KaiTube v" + curVer, "");
    }
                }));
        aboutCard.addView(UiKit.divider(this));
        aboutCard.addView(UiKit.sheetRow(this, R.drawable.ic_explore,
                "GitHub Repository", "github.com/kasifdeveloper/KaiTube", null, false, new Runnable() {
                    @Override
                    public void run() {
                        AppUpdateManager.openUrl(SettingsActivity.this, AppUpdateManager.REPO_WEB_URL);
                    }
                }));
        aboutCard.addView(UiKit.divider(this));
        aboutCard.addView(UiKit.sheetRow(this, R.drawable.ic_comment,
                "Report a bug or feedback", null, null, false, new Runnable() {
    @Override
                    public void run() {
                        showAlphaBugReportSheet();
    }
                }));
        aboutCard.addView(UiKit.divider(this));
        aboutCard.addView(UiKit.sheetRow(this, R.drawable.ic_shield,
                "KaiTube v" + curVer, "Open-Source Edition · Pure Java + Media3", null, false, null));
        body.addView(aboutCard);

        // Footer
        TextView foot = UiKit.label(this, "KaiTube v" + curVer + " · Developed by Kasif Reza · Pure Java + Media3", 11.5f,
                ThemeManager.textMuted(this), UiKit.fontMedium(this));
        foot.setGravity(Gravity.CENTER);
        foot.setPadding(0, UiKit.dp(this, 22), 0, UiKit.dp(this, 8));
        body.addView(foot);
    }

    private void showAlphaBugReportSheet() {
        final String[] categories = {"Playback", "Downloads", "Home Feed", "Light Mode / UI", "Other"};
        final String[] selectedCat = {categories[0]};
        final String curVer = AppUpdateManager.getInstalledVersionName(this);
        final String deviceInfo = "App: KaiTube v" + curVer + " (Build " + AppUpdateManager.getInstalledVersionCode(this) + ")\n"
                + "Android: " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")\n"
                + "Device: " + Build.MANUFACTURER + " " + Build.MODEL;

        UiKit.showBottomSheet(this, "Report a Bug / Feedback",
                "Formatted report will be sent to kasifdeveloper@gmail.com",
                new UiKit.SheetContentBuilder() {
    @Override
                    public void build(LinearLayout sheetBody, final Dialog dialog) {
                        final LinearLayout chipRow = new LinearLayout(SettingsActivity.this);
                        chipRow.setOrientation(LinearLayout.HORIZONTAL);
                        chipRow.setPadding(UiKit.dp(SettingsActivity.this, 6), UiKit.dp(SettingsActivity.this, 2),
                                UiKit.dp(SettingsActivity.this, 6), UiKit.dp(SettingsActivity.this, 10));

                        HorizontalScrollView hsv = new HorizontalScrollView(SettingsActivity.this);
                        hsv.setHorizontalScrollBarEnabled(false);
                        hsv.addView(chipRow);
                        sheetBody.addView(hsv);

                        final Runnable[] rebuild = new Runnable[1];
                        rebuild[0] = new Runnable() {
    @Override
                    public void run() {
                                chipRow.removeAllViews();
                                for (final String cat : categories) {
                                    chipRow.addView(UiKit.chip(SettingsActivity.this, cat, cat.equals(selectedCat[0]), new Runnable() {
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

                        final EditText bugInput = new EditText(SettingsActivity.this);
                        bugInput.setHint("Describe the issue or feedback...");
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

                        TextView sendBtn = UiKit.primaryButton(SettingsActivity.this, "Send Report", new Runnable() {
    @Override
                    public void run() {
                                String desc = bugInput.getText().toString().trim();
                                if (desc.isEmpty()) {
                                    Toast.makeText(SettingsActivity.this, "Please describe the issue first", Toast.LENGTH_SHORT).show();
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
                                LinearLayout.LayoutParams.MATCH_PARENT, UiKit.dp(SettingsActivity.this, 48));
                        slp.setMargins(UiKit.dp(SettingsActivity.this, 8), 0, UiKit.dp(SettingsActivity.this, 8), UiKit.dp(SettingsActivity.this, 4));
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
            startActivity(gmail);
        } catch (Throwable t) {
        try {
                Intent fallback = new Intent(Intent.ACTION_SENDTO, Uri.parse(mailtoUri));
                startActivity(Intent.createChooser(fallback, "Send via email"));
            } catch (Throwable t2) {
                Toast.makeText(this, "Email: kasifdeveloper@gmail.com", Toast.LENGTH_LONG).show();
    }
    }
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
