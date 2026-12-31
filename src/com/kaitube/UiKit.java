package com.kaitube;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * KaiTube v2.0 Design System matching KaiTube-UI-Design.html:
 *  - Custom dark/light glass BottomSheet modals (zero system AlertDialogs)
 *  - Custom 40x24dp pill toggle switch (zero system Switches)
 *  - Crisp 24x24 vector icon helpers with exact vertical alignment (zero emojis)
 *  - Exact typography (Inter), spacing, radii, and status bar inset helpers
 */
public final class UiKit {

    private static int cachedAppFontId = -1;
    private static Typeface interReg;
    private static Typeface interMed;
    private static Typeface interSemi;
    private static Typeface interBold;
    private static Typeface interExtra;

    public static void invalidateFontCache() {
        cachedAppFontId = -1;
        interReg = null;
        interMed = null;
        interSemi = null;
        interBold = null;
        interExtra = null;
    }

    private static void syncFontCache(Context ctx) {
        int cur = ThemeManager.getAppFont(ctx);
        if (cur != cachedAppFontId) {
            cachedAppFontId = cur;
        interReg = null;
        interMed = null;
        interSemi = null;
        interBold = null;
        interExtra = null;
    }
    }

    public static Typeface resolveFontForId(Context ctx, int fontId, int weight) {
        // weight: 0=regular, 1=medium, 2=semibold, 3=bold, 4=extrabold
        switch (fontId) {
            case ThemeManager.FONT_SYSTEM:
                return weight >= 2 ? Typeface.create("sans-serif-medium", weight >= 3 ? Typeface.BOLD : Typeface.NORMAL)
                        : Typeface.SANS_SERIF;
            case ThemeManager.FONT_CLASSIC_SERIF:
                return Typeface.create(Typeface.SERIF, weight >= 2 ? Typeface.BOLD : Typeface.NORMAL);
            case ThemeManager.FONT_TECH_MONO:
                return Typeface.create(Typeface.MONOSPACE, weight >= 2 ? Typeface.BOLD : Typeface.NORMAL);
            case ThemeManager.FONT_CLEAN_LIGHT:
                return Typeface.create(weight >= 3 ? "sans-serif-medium" : "sans-serif-light",
                        weight >= 3 ? Typeface.BOLD : Typeface.NORMAL);
            case ThemeManager.FONT_CONDENSED:
                return Typeface.create("sans-serif-condensed", weight >= 2 ? Typeface.BOLD : Typeface.NORMAL);
            case ThemeManager.FONT_INTER:
            default:
                if (weight == 0) return loadFont(ctx, R.font.inter_regular, Typeface.DEFAULT);
                if (weight == 1) return loadFont(ctx, R.font.inter_medium, Typeface.DEFAULT);
                if (weight == 2) return loadFont(ctx, R.font.inter_semibold, Typeface.DEFAULT_BOLD);
                if (weight == 3) return Typeface.create(loadFont(ctx, R.font.inter_semibold, Typeface.DEFAULT_BOLD), Typeface.BOLD);
                return Typeface.create(loadFont(ctx, R.font.inter_semibold, Typeface.DEFAULT_BOLD), Typeface.BOLD);
    }
    }

    public interface OnToggleListener {
        void onToggle(boolean checked);
    }

    public interface ToggleCallback {
        void onChanged(boolean value);
    }

    public interface OnTextSubmit {
        void onSubmit(String text);
    }

    public interface SheetContentBuilder {
        void build(LinearLayout body, Dialog dialog);
    }

    private UiKit() {
    }

    public static int dp(Context ctx, float dp) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, dp, ctx.getResources().getDisplayMetrics()));
    }

    public static int statusBarHeight(Context ctx) {
        int resId = ctx.getResources().getIdentifier("status_bar_height", "dimen", "android");
        if (resId > 0) {
            int h = ctx.getResources().getDimensionPixelSize(resId);
            if (h > 0) return h;
    }
        return dp(ctx, 28);
    }

    public static Typeface fontRegular(Context ctx) {
        syncFontCache(ctx);
        if (interReg == null) interReg = resolveFontForId(ctx, cachedAppFontId, 0);
        return interReg;
    }

    public static Typeface fontMedium(Context ctx) {
        syncFontCache(ctx);
        if (interMed == null) interMed = resolveFontForId(ctx, cachedAppFontId, 1);
        return interMed;
    }

    public static Typeface fontSemiBold(Context ctx) {
        syncFontCache(ctx);
        if (interSemi == null) interSemi = resolveFontForId(ctx, cachedAppFontId, 2);
        return interSemi;
    }

    public static Typeface fontBold(Context ctx) {
        syncFontCache(ctx);
        if (interBold == null) interBold = resolveFontForId(ctx, cachedAppFontId, 3);
        return interBold;
    }

    public static Typeface fontExtraBold(Context ctx) {
        syncFontCache(ctx);
        if (interExtra == null) interExtra = resolveFontForId(ctx, cachedAppFontId, 4);
        return interExtra;
    }

    private static Typeface loadFont(Context ctx, int resId, Typeface fallback) {
        try {
            return ctx.getResources().getFont(resId);
        } catch (Throwable ignored) {
            return fallback;
    }
    }

    public static GradientDrawable roundedRect(int fillColor, float radiusPx) {
        return roundedRect(fillColor, radiusPx, 0, 0);
    }

    public static GradientDrawable roundedRect(int fillColor, float radiusPx, int strokeWidthPx, int strokeColor) {
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.RECTANGLE);
        gd.setColor(fillColor);
        gd.setCornerRadius(radiusPx);
        if (strokeWidthPx > 0) {
            gd.setStroke(strokeWidthPx, strokeColor);
    }
        return gd;
    }

    public static GradientDrawable topRoundedRect(int fillColor, float topRadiusPx, int strokeWidthPx, int strokeColor) {
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.RECTANGLE);
        gd.setColor(fillColor);
        gd.setCornerRadii(new float[]{
                topRadiusPx, topRadiusPx,
                topRadiusPx, topRadiusPx,
                0f, 0f, 0f, 0f
        });
        if (strokeWidthPx > 0) {
            gd.setStroke(strokeWidthPx, strokeColor);
    }
        return gd;
    }

    public static GradientDrawable circle(int fillColor) {
        return circle(fillColor, 0, 0);
    }

    public static GradientDrawable circle(int fillColor, int strokeWidthPx, int strokeColor) {
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.OVAL);
        gd.setColor(fillColor);
        if (strokeWidthPx > 0) {
            gd.setStroke(strokeWidthPx, strokeColor);
    }
        return gd;
    }

    public static TextView label(Context ctx, String text, float sp, int color, Typeface tf) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        tv.setTextColor(color);
        tv.setTypeface(tf);
        tv.setIncludeFontPadding(false);
        return tv;
    }

    public static ImageView iconView(Context ctx, int drawableRes, int sizeDp, int tintColor) {
        ImageView iv = new ImageView(ctx);
        iv.setImageResource(drawableRes);
        iv.setColorFilter(tintColor, PorterDuff.Mode.SRC_IN);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int px = dp(ctx, sizeDp);
        iv.setLayoutParams(new LinearLayout.LayoutParams(px, px));
        return iv;
    }

    public static ImageView iconButton(Context ctx, int drawableRes, int iconDp, int boxDp, int tintColor) {
        ImageView iv = new ImageView(ctx);
        iv.setImageResource(drawableRes);
        iv.setColorFilter(tintColor, PorterDuff.Mode.SRC_IN);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int pad = dp(ctx, Math.max(0, (boxDp - iconDp) / 2f));
        iv.setPadding(pad, pad, pad, pad);
        int boxPx = dp(ctx, boxDp);
        iv.setLayoutParams(new LinearLayout.LayoutParams(boxPx, boxPx));
        return iv;
    }

    public static ImageView iconButton(Context ctx, int drawableRes, int iconDp, int boxDp,
                                       int tintColor, final Runnable onClick) {
        ImageView iv = iconButton(ctx, drawableRes, iconDp, boxDp, tintColor);
        if (onClick != null) {
            iv.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    onClick.run();
    }
        });
    }
        return iv;
    }

/**
     * Exact KaiTube brand mark from KaiTube-UI-Design.html:
     * 30x21dp rounded accent badge with crisp white play icon + 7dp gap + 19sp Bold wordmark.
 */
    public static LinearLayout brandWordmark(Context ctx) {
        return brandWordmark(ctx, null);
    }

    public static LinearLayout brandWordmark(Context ctx, String badgeText) {
        LinearLayout brand = new LinearLayout(ctx);
        brand.setOrientation(LinearLayout.HORIZONTAL);
        brand.setGravity(Gravity.CENTER_VERTICAL);

        FrameLayout logoBadge = new FrameLayout(ctx);
        logoBadge.setBackground(roundedRect(0xFF0E0E11, dp(ctx, 7.5f), dp(ctx, 1), 0x22FFFFFF));
        logoBadge.setLayoutParams(new LinearLayout.LayoutParams(dp(ctx, 28), dp(ctx, 28)));
        ImageView logoAccent = new ImageView(ctx);
        logoAccent.setImageResource(R.drawable.ic_kaitube_logo_accent);
        logoAccent.setColorFilter(ThemeManager.accent(ctx), PorterDuff.Mode.SRC_IN);
        logoAccent.setScaleType(ImageView.ScaleType.FIT_CENTER);
        logoBadge.addView(logoAccent, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        ImageView logoFront = new ImageView(ctx);
        logoFront.setImageResource(R.drawable.ic_kaitube_logo_front);
        logoFront.setScaleType(ImageView.ScaleType.FIT_CENTER);
        logoBadge.addView(logoFront, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        brand.addView(logoBadge);

        TextView name = label(ctx, "KaiTube", 18.5f, ThemeManager.textPrimary(ctx), fontBold(ctx));
        name.setLetterSpacing(-0.035f);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        nlp.setMarginStart(dp(ctx, 8));
        brand.addView(name, nlp);

        if (badgeText != null && !badgeText.trim().isEmpty()) {
            TextView badgeLbl = label(ctx, badgeText, 18.5f, ThemeManager.accent(ctx), fontBold(ctx));
            badgeLbl.setLetterSpacing(-0.03f);
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            alp.setMarginStart(dp(ctx, 5));
            brand.addView(badgeLbl, alp);
        }
        return brand;
    }

/**
     * Exact 54dp sub-screen appbar with dynamic status bar padding and crisp vector back button.
 */
    public static LinearLayout subScreenHeader(final Activity act, String title, View rightView) {
        LinearLayout bar = new LinearLayout(act);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(act, 8), statusBarHeight(act) + dp(act, 6), dp(act, 14), dp(act, 10));

        ImageView back = iconButton(act, R.drawable.ic_back, 21, 40, ThemeManager.textPrimary(act), new Runnable() {
            @Override
            public void run() {
                if (act instanceof MainActivity && ((MainActivity) act).hasOpenPane()) {
                    ((MainActivity) act).popTopPane();
                } else {
                    act.finish();
                }
            }
        });
        bar.addView(back);

        TextView titleView = label(act, title, 18.5f, ThemeManager.textPrimary(act), fontBold(act));
        titleView.setLetterSpacing(-0.025f);
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tlp.setMarginStart(dp(act, 6));
        bar.addView(titleView, tlp);

        if (rightView != null) {
            bar.addView(rightView);
    }
        return bar;
    }

/**
     * Exact .apill action button from KaiTube-UI-Design.html:
     * height 36dp, pill radius 100dp, 16dp vector icon + 7dp gap + 12.5sp SemiBold text.
 */
    public static LinearLayout actionPill(Context ctx, int iconRes, String text,
                                          boolean active, final Runnable onClick) {
        LinearLayout pill = new LinearLayout(ctx);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        int bg = active ? ThemeManager.accent(ctx) : ThemeManager.surface2Color(ctx);
        int fg = active ? ThemeManager.onAccentColor(ctx) : ThemeManager.textPrimary(ctx);
        pill.setBackground(roundedRect(bg, dp(ctx, 18), 0, 0));
        pill.setPadding(dp(ctx, 13), 0, dp(ctx, 14), 0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(ctx, 36));
        lp.setMarginEnd(dp(ctx, 8));
        pill.setLayoutParams(lp);

        if (iconRes != 0) {
            ImageView iv = iconView(ctx, iconRes, 16, fg);
            pill.addView(iv);
    }
        if (text != null && !text.isEmpty()) {
            TextView tv = label(ctx, text, 12.5f, fg, fontSemiBold(ctx));
        if (iconRes != 0) {
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                tlp.setMarginStart(dp(ctx, 7));
                pill.addView(tv, tlp);
            } else {
                pill.addView(tv);
    }
    }
        if (onClick != null) {
            pill.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    onClick.run();
    }
        });
    }
        AnimKit.applyPressScale(pill);
        return pill;
    }

/**
     * Exact .chip from KaiTube-UI-Design.html: 13sp Medium/SemiBold, 10dp radius.
 */
    public static TextView chip(Context ctx, String text, boolean selected, final Runnable onClick) {
        TextView tv = label(ctx, text, 13f,
                selected ? ThemeManager.chipActiveText(ctx) : ThemeManager.textPrimary(ctx),
                selected ? fontSemiBold(ctx) : fontMedium(ctx));
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(roundedRect(
                selected ? ThemeManager.chipActiveBg(ctx) : ThemeManager.surface2Color(ctx),
                dp(ctx, 10), 0, 0));
        tv.setPadding(dp(ctx, 13), dp(ctx, 8), dp(ctx, 13), dp(ctx, 8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(dp(ctx, 8));
        tv.setLayoutParams(lp);
        if (onClick != null) {
            tv.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    onClick.run();
    }
        });
    }
        AnimKit.applyPressScale(tv);
        return tv;
    }

/**
     * Exact .btn-primary from KaiTube-UI-Design.html: height 50dp, 14dp radius, accent red fill.
 */
    public static TextView primaryButton(Context ctx, String text) {
        return primaryButton(ctx, text, null);
    }

    public static TextView primaryButton(Context ctx, String text, final Runnable onClick) {
        TextView tv = label(ctx, text, 14.5f, ThemeManager.onAccentColor(ctx), fontBold(ctx));
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(ctx, 18), dp(ctx, 13), dp(ctx, 18), dp(ctx, 13));
        tv.setMinHeight(dp(ctx, 48));
        tv.setBackground(roundedRect(ThemeManager.accent(ctx), dp(ctx, 14), 0, 0));
        tv.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(ctx, 50)));
        if (onClick != null) {
            tv.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    onClick.run();
    }
        });
    }
        return tv;
    }

/**
     * Exact .toggle from KaiTube-UI-Design.html (zero Android system Switch!):
     * 40x24dp pill track, 18x18dp crisp white thumb with smooth translation.
 */
    public static FrameLayout toggleSwitch(final Context ctx, boolean initial,
                                           final OnToggleListener listener) {
        final boolean[] state = {initial};
        final FrameLayout track = new FrameLayout(ctx);
        int w = dp(ctx, 48);
        int h = dp(ctx, 28);
        track.setLayoutParams(new LinearLayout.LayoutParams(w, h));

        final View thumb = new View(ctx);
        int thumbSize = dp(ctx, 22);
        FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(thumbSize, thumbSize);
        tlp.gravity = Gravity.CENTER_VERTICAL | Gravity.START;
        tlp.leftMargin = dp(ctx, 3);
        thumb.setBackground(circle(0xFFFFFFFF, 0, 0));
        thumb.setElevation(dp(ctx, 2));
        track.addView(thumb, tlp);

        final int offBg = ThemeManager.isLight(ctx) ? 0x24000000 : 0x26FFFFFF;
        final int offStroke = ThemeManager.isLight(ctx) ? 0x22000000 : 0x38FFFFFF;
        final float onTx = dp(ctx, 20);
        final int rad = dp(ctx, 14);

        track.setBackground(roundedRect(
                state[0] ? ThemeManager.accent(ctx) : offBg, rad,
                state[0] ? 0 : 1, state[0] ? 0 : offStroke));
        thumb.setTranslationX(state[0] ? onTx : 0f);

        track.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                state[0] = !state[0];
        track.setBackground(roundedRect(
                state[0] ? ThemeManager.accent(ctx) : offBg, rad,
                state[0] ? 0 : 1, state[0] ? 0 : offStroke));
                thumb.animate()
                        .translationX(state[0] ? onTx : 0f)
                        .setDuration(165)
                        .setInterpolator(new android.view.animation.DecelerateInterpolator())
                        .start();
                if (listener != null) {
                    listener.onToggle(state[0]);
    }
    }
        });
        return track;
    }

/**
     * Custom KaiTube dark/light glass BottomSheet modal (replaces all system AlertDialogs!).
     * Matches .sheet in KaiTube-UI-Design.html: #17171C, 26dp top radius, 38x4dp drag handle.
 */
    /** Builds the bottom sheet without showing it, so the caller can show it later. */
    public static Dialog createBottomSheet(Activity act, String title, SheetContentBuilder builder) {
        return createBottomSheet(act, title, null, builder);
    }

    /** Builds the bottom sheet without showing it, so the caller can show it later. */
    public static Dialog createBottomSheet(Activity act, String title, String subtitle, SheetContentBuilder builder) {
        Dialog dialog = showBottomSheet(act, title, subtitle, builder);
        if (dialog != null) {
            dialog.hide();
    }
        return dialog;
    }

    /** Shows a bottom sheet (alias used by the widget settings dialogs). */
    public static Dialog showSheet(Activity act, String title, SheetContentBuilder builder) {
        return showBottomSheet(act, title, null, builder);
    }

    public static Dialog showBottomSheet(Activity act, String title, String subtitle,
                                         SheetContentBuilder builder) {
        final Dialog dialog = new Dialog(act);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        final boolean isLand = act.getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        final FrameLayout backdrop = new FrameLayout(act);
        backdrop.setBackgroundColor(isLand ? 0x99000000 : 0xA8000000);

        final LinearLayout sheet = new LinearLayout(act);
        final Runnable dismissSheet = new Runnable() {
                @Override
            public void run() {
                AnimKit.animateSheetClose(backdrop, sheet, new Runnable() {
                @Override
            public void run() {
                        if (dialog.isShowing()) dialog.dismiss();
    }
        });
    }
        };
        backdrop.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                dismissSheet.run();
    }
        });
        sheet.setOrientation(LinearLayout.VERTICAL);
        int sheetBg = ThemeManager.isLight(act) ? 0xFFFFFFFF : 0xFF17171C;
        sheet.setBackground(isLand
                ? roundedRect(sheetBg, dp(act, 22), dp(act, 1), ThemeManager.lineColor(act))
                : topRoundedRect(sheetBg, dp(act, 26), dp(act, 1), ThemeManager.lineColor(act)));
        sheet.setPadding(dp(act, 10), dp(act, 8), dp(act, 10), dp(act, isLand ? 14 : 24));
        sheet.setClickable(true);

        // Drag-to-dismiss header zone (handle pill + title + subtitle): swipe down anywhere here to collapse!
        LinearLayout dragHeader = new LinearLayout(act);
        dragHeader.setOrientation(LinearLayout.VERTICAL);

        View handle = new View(act);
        handle.setBackground(roundedRect(ThemeManager.isLight(act) ? 0x33000000 : 0x44FFFFFF, dp(act, 2.5f), 0, 0));
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(dp(act, 42), dp(act, 4.5f));
        hlp.gravity = Gravity.CENTER_HORIZONTAL;
        hlp.topMargin = dp(act, 2);
        hlp.bottomMargin = dp(act, 10);
        dragHeader.addView(handle, hlp);

        if (title != null && !title.isEmpty()) {
            TextView tvTitle = label(act, title, isLand ? 15.5f : 17.5f, ThemeManager.textPrimary(act), fontExtraBold(act));
            tvTitle.setLetterSpacing(-0.025f);
            tvTitle.setPadding(dp(act, 12), 0, dp(act, 12), dp(act, subtitle != null && !subtitle.isEmpty() ? 2 : 8));
            dragHeader.addView(tvTitle);
    }
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView tvSub = label(act, subtitle, 11.5f, ThemeManager.textMuted(act), fontRegular(act));
            tvSub.setPadding(dp(act, 12), 0, dp(act, 12), dp(act, 8));
            tvSub.setMaxLines(2);
            tvSub.setEllipsize(TextUtils.TruncateAt.END);
            dragHeader.addView(tvSub);
    }
        sheet.addView(dragHeader);

        final int screenW = act.getResources().getDisplayMetrics().widthPixels;
        final int screenH = act.getResources().getDisplayMetrics().heightPixels;
        final int maxH = (int) (screenH * (isLand ? 0.62f : 0.68f));
        final ScrollView scroll = new ScrollView(act) {
                @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                int capped = View.MeasureSpec.makeMeasureSpec(maxH, View.MeasureSpec.AT_MOST);
                super.onMeasure(widthMeasureSpec, capped);
    }
        };
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout body = new LinearLayout(act);
        body.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(body);

        final float[] dragStartY = {0f};
        final boolean[] dragArmed = {false};
        final boolean[] isDraggingDown = {false};
        final int dismissThreshPx = dp(act, 56);
        dragHeader.setOnTouchListener(new View.OnTouchListener() {
                @Override
            public boolean onTouch(View v, MotionEvent ev) {
                int action = ev.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    dragStartY[0] = ev.getRawY();
                    dragArmed[0] = true;
                    isDraggingDown[0] = false;
                    return true;
                } else if (action == MotionEvent.ACTION_MOVE && dragArmed[0]) {
                    float dy = ev.getRawY() - dragStartY[0];
                    if (dy > dp(act, 8)) {
                        isDraggingDown[0] = true;
                        sheet.setTranslationY(dy);
                        float frac = Math.max(0.25f, 1f - (dy / Math.max(1f, dp(act, 220))));
                        backdrop.setAlpha(frac);
                    return true;
    }
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    dragArmed[0] = false;
                    if (isDraggingDown[0]) {
                        float dy = sheet.getTranslationY();
                    isDraggingDown[0] = false;
                        if (dy >= dismissThreshPx) {
                dismissSheet.run();
            } else {
                            sheet.animate().translationY(0f).setDuration(180).start();
                            backdrop.animate().alpha(1f).setDuration(180).start();
    }
                    return true;
    }
    }
                return false;
    }
        });


        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        sheet.addView(scroll, slp);

        if (builder != null) {
            builder.build(body, dialog);
    }

        int sheetW = isLand
                ? Math.min(dp(act, 420), screenW - dp(act, 48))
                : FrameLayout.LayoutParams.MATCH_PARENT;
        FrameLayout.LayoutParams sheetLp = new FrameLayout.LayoutParams(
                sheetW, FrameLayout.LayoutParams.WRAP_CONTENT);
        sheetLp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        if (isLand) {
            sheetLp.bottomMargin = dp(act, 10);
    }
        backdrop.addView(sheet, sheetLp);

        dialog.setContentView(backdrop, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    }
        dialog.show();
        AnimKit.animateSheetOpen(backdrop, sheet);

        return dialog;
    }

/**
     * Exact .srow from KaiTube-UI-Design.html: crisp 20dp icon, 14sp title, optional subtitle,
     * optional right badge or checkmark, 13dp rounded highlight when selected.
 */
    public static LinearLayout sheetRow(Context ctx, int iconRes, String title, String subtitle,
                                        String rightBadge, boolean selected, final Runnable onClick) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(ctx, 14), dp(ctx, 12), dp(ctx, 14), dp(ctx, 12));
        if (selected) {
            row.setBackground(roundedRect(ThemeManager.surface2Color(ctx), dp(ctx, 13), 0, 0));
    }

        if (iconRes != 0) {
            int icTint = selected ? ThemeManager.accent(ctx) : ThemeManager.textMuted(ctx);
            ImageView iv = iconView(ctx, iconRes, 20, icTint);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(ctx, 20), dp(ctx, 20));
            ilp.setMarginEnd(dp(ctx, 13));
            row.addView(iv, ilp);
    }

        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvTitle = label(ctx, title, 14f,
                selected ? ThemeManager.textPrimary(ctx) : ThemeManager.textPrimary(ctx),
                selected ? fontSemiBold(ctx) : fontMedium(ctx));
        col.addView(tvTitle);

        if (subtitle != null && !subtitle.isEmpty()) {
            TextView tvSub = label(ctx, subtitle, 11.5f, ThemeManager.textMuted(ctx), fontRegular(ctx));
            tvSub.setPadding(0, dp(ctx, 2), 0, 0);
            col.addView(tvSub);
    }
        row.addView(col);

        if (rightBadge != null && !rightBadge.isEmpty()) {
            TextView badge = label(ctx, rightBadge, 11.5f, ThemeManager.textMuted(ctx), fontSemiBold(ctx));
            badge.setPadding(dp(ctx, 8), dp(ctx, 3), dp(ctx, 8), dp(ctx, 3));
            badge.setBackground(roundedRect(ThemeManager.surface2Color(ctx), dp(ctx, 8), 0, 0));
            row.addView(badge);
        } else if (selected) {
            ImageView chk = iconView(ctx, R.drawable.ic_check, 18, ThemeManager.accent(ctx));
            row.addView(chk);
    }

        if (onClick != null) {
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    onClick.run();
    }
        });
    }
        return row;
    }

/**
     * KaiTube custom dark input bottom sheet (e.g. Create Playlist) - zero system AlertDialog!
 */
    public static void showInputSheet(final Activity act, String title, String hint,
                                      String buttonText, final OnTextSubmit onSubmit) {
        showBottomSheet(act, title, null, new SheetContentBuilder() {
                @Override
            public void build(LinearLayout body, final Dialog dialog) {
                final EditText input = new EditText(act);
                input.setHint(hint);
                input.setHintTextColor(ThemeManager.textMuted(act));
                input.setTextColor(ThemeManager.textPrimary(act));
                input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
                input.setTypeface(fontRegular(act));
                input.setSingleLine(true);
                input.setBackground(roundedRect(ThemeManager.surface2Color(act), dp(act, 12),
                        dp(act, 1), ThemeManager.lineColor(act)));
                input.setPadding(dp(act, 14), dp(act, 12), dp(act, 14), dp(act, 12));
                LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, dp(act, 48));
                ilp.setMargins(dp(act, 8), dp(act, 4), dp(act, 8), dp(act, 14));
                body.addView(input, ilp);

                TextView btn = primaryButton(act, buttonText, new Runnable() {
                @Override
            public void run() {
                        String val = input.getText().toString().trim();
                        if (!val.isEmpty() && onSubmit != null) {
                            onSubmit.onSubmit(val);
    }
                        dialog.dismiss();
    }
        });
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, dp(act, 48));
                blp.setMargins(dp(act, 8), 0, dp(act, 8), dp(act, 4));
                body.addView(btn, blp);
    }
        });
    }

    public static TextView pillButton(Context ctx, String text, boolean primary) {
        TextView tv = label(ctx, text, 12.5f,
                primary ? ThemeManager.onAccentColor(ctx) : ThemeManager.textPrimary(ctx), fontBold(ctx));
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(roundedRect(
                primary ? ThemeManager.accent(ctx) : ThemeManager.surface2Color(ctx),
                dp(ctx, 18), 0, 0));
        tv.setPadding(dp(ctx, 16), dp(ctx, 9), dp(ctx, 16), dp(ctx, 9));
        return tv;
    }

    public static LinearLayout settingToggleRow(Context ctx, String title, String subtitle,
                                                boolean initial, final ToggleCallback cb) {
        return settingToggleRow(ctx, title, subtitle, initial, new OnToggleListener() {
                @Override
            public void onToggle(boolean checked) {
                if (cb != null) cb.onChanged(checked);
    }
        });
    }

    public static LinearLayout settingToggleRow(Context ctx, String title, String subtitle,
                                                boolean initial, OnToggleListener listener) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(ctx, 16), dp(ctx, 13), dp(ctx, 16), dp(ctx, 13));

        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        col.addView(label(ctx, title, 14.5f, ThemeManager.textPrimary(ctx), fontMedium(ctx)));
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView sub = label(ctx, subtitle, 12f, ThemeManager.textMuted(ctx), fontRegular(ctx));
            sub.setPadding(0, dp(ctx, 3), 0, 0);
            col.addView(sub);
    }
        row.addView(col);

        final FrameLayout sw = toggleSwitch(ctx, initial, listener);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(dp(ctx, 48), dp(ctx, 28));
        slp.setMarginStart(dp(ctx, 12));
        row.addView(sw, slp);
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                sw.performClick();
    }
        });
        return row;
    }

    public static TextView sectionHeader(Context ctx, String text) {
        TextView tv = label(ctx, text.toUpperCase(), 11.5f, ThemeManager.textMuted(ctx), fontBold(ctx));
        tv.setLetterSpacing(0.06f);
        tv.setPadding(dp(ctx, 16), dp(ctx, 18), dp(ctx, 16), dp(ctx, 8));
        return tv;
    }

    public static View divider(Context ctx) {
        View v = new View(ctx);
        v.setBackgroundColor(ThemeManager.lineColor(ctx));
        v.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1));
        return v;
    }

    public static TextView avatarBadge(Context ctx, String name, int sizeDp) {
        String letter = (name != null && !name.trim().isEmpty())
                ? name.trim().substring(0, 1).toUpperCase() : "P";
        int hash = Math.abs(name != null ? name.hashCode() : 1);
        int[] palette = {0xFFE53935, 0xFF1E88E5, 0xFF00897B, 0xFF8E24AA, 0xFFF4511E, 0xFF3949AB};
        int bg = palette[hash % palette.length];
        TextView tv = label(ctx, letter, sizeDp * 0.42f, 0xFFFFFFFF, fontBold(ctx));
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(circle(bg, 0, 0));
        int px = dp(ctx, sizeDp);
        tv.setLayoutParams(new LinearLayout.LayoutParams(px, px));
        return tv;
    }

    public static String formatDuration(long sec) {
        if (sec <= 0) return "0:00";
        long h = sec / 3600;
        long m = (sec % 3600) / 60;
        long s = sec % 60;
        if (h > 0) {
            return String.format("%d:%02d:%02d", h, m, s);
    }
        return String.format("%d:%02d", m, s);
    }

    public static String formatViews(long views) {
        if (views < 0) return "";
        if (views >= 1_000_000_000L) return String.format("%.1fB views", views / 1_000_000_000.0);
        if (views >= 1_000_000L) return String.format("%.1fM views", views / 1_000_000.0);
        if (views >= 1_000L) return String.format("%.1fK views", views / 1_000.0);
        return views + " views";
    }

    public static String formatBytes(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format("%.1f KB", bytes / 1024.0);
        if (bytes < 1024L * 1024L * 1024L) return String.format("%.1f MB", bytes / (1024.0 * 1024.0));
        return String.format("%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0));
    }

/**
     * Circular channel avatar with real channel logo image + letter badge fallback.
 */
/**
     * Returns up to maxCount VideoItem objects whose card views inside listContainer
     * are currently visible on screen (used for 350ms scroll-stop prefetch).
 */
    public static java.util.List<KaiTubeModels.VideoItem> collectVisibleVideos(
            ViewGroup listContainer, int maxCount) {
        java.util.List<KaiTubeModels.VideoItem> out = new java.util.ArrayList<>();
        if (listContainer == null || maxCount <= 0) return out;
        android.graphics.Rect visibleRect = new android.graphics.Rect();
        int count = listContainer.getChildCount();
        for (int i = 0; i < count; i++) {
            View child = listContainer.getChildAt(i);
            if (child == null || child.getVisibility() != View.VISIBLE) continue;
            Object tag = child.getTag();
            if (!(tag instanceof KaiTubeModels.VideoItem)) continue;
            if (child.getLocalVisibleRect(visibleRect) && visibleRect.height() > 0) {
                out.add((KaiTubeModels.VideoItem) tag);
                if (out.size() >= maxCount) break;
    }
    }
        return out;
    }

    public static FrameLayout channelAvatarView(Context ctx, String name, String avatarUrl, int sizeDp) {
        final int px = dp(ctx, sizeDp);
        FrameLayout wrap = new FrameLayout(ctx);
        wrap.setLayoutParams(new LinearLayout.LayoutParams(px, px));
        wrap.setClipToOutline(true);
        wrap.setOutlineProvider(new ViewOutlineProvider() {
                @Override
            public void getOutline(View view, Outline outline) {
                outline.setOval(0, 0, view.getWidth(), view.getHeight());
    }
        });
        wrap.addView(avatarBadge(ctx, name, sizeDp));
        if (avatarUrl != null && !avatarUrl.isEmpty()) {
        ImageView iv = new ImageView(ctx);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            wrap.addView(iv, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            ImageLoader.loadAvatar(iv, avatarUrl, sizeDp);
    }
        return wrap;
    }
    }
