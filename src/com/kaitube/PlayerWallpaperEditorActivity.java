package com.kaitube;

import android.app.Activity;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.PorterDuff;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Full-Screen Interactive High-Quality Custom Player Wallpaper Editor:
 *  - Pick any photo from phone gallery and save at crisp high resolution (up to 2160px)
 *  - Pinch-to-zoom, drag-to-pan, plus precision Zoom In/Out, Blur, and Dim sliders
 *  - Live mock player controls overlay using active App Theme accent so readability is crystal clear
 */
public class PlayerWallpaperEditorActivity extends Activity {

    private static final int REQ_PICK_IMAGE = 9412;
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private final Handler uiHandler = new Handler(Looper.getMainLooper());

    private ImageView previewImg;
    private View scrimOverlay;
    private TextView emptyHintTv;
    private SeekBar zoomSlider;
    private SeekBar blurSlider;
    private SeekBar dimSlider;
    private TextView zoomValTv;
    private TextView blurValTv;
    private TextView dimValTv;

    private Bitmap originalBmp;
    private Bitmap displayedBmp;
    private float zoom = 1.0f;
    private float panX = 0f;
    private float panY = 0f;
    private int blurPct = 18;
    private int dimPct = 45;

    private ScaleGestureDetector scaleDetector;
    private float lastTouchX;
    private float lastTouchY;
    private boolean dragging = false;
    private Runnable pendingBlurJob;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ThemeManager.stylePlayerWindow(this);

        zoom = MusicPlayerStylePrefs.getWallpaperZoom(this);
        panX = MusicPlayerStylePrefs.getWallpaperPanX(this);
        panY = MusicPlayerStylePrefs.getWallpaperPanY(this);
        blurPct = MusicPlayerStylePrefs.getWallpaperBlur(this);
        dimPct = MusicPlayerStylePrefs.getWallpaperDim(this);

        buildUi();

        if (MusicPlayerStylePrefs.hasCustomWallpaper(this)) {
            loadSavedWallpaperAsync();
        } else {
            launchGalleryPicker();
        }
        }

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(ThemeManager.bgColor(this));

        // 1. Live Wallpaper Preview Canvas (Matrix scaleType for exact Zoom + Pan)
        previewImg = new ImageView(this);
        previewImg.setScaleType(ImageView.ScaleType.MATRIX);
        root.addView(previewImg, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // 2. Dim / Readability Scrim
        scrimOverlay = new View(this);
        updateScrimAlpha();
        root.addView(scrimOverlay, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // Pinch-to-Zoom + Drag-to-Pan Gesture layer
        scaleDetector = new ScaleGestureDetector(this, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
    @Override
            public boolean onScale(ScaleGestureDetector detector) {
                zoom = Math.max(1.0f, Math.min(3.0f, zoom * detector.getScaleFactor()));
                syncZoomSlider();
                applyMatrixTransform();
                return true;
        }
        });

        View touchCanvas = new View(this);
        touchCanvas.setOnTouchListener(new View.OnTouchListener() {
    @Override
            public boolean onTouch(View v, MotionEvent ev) {
                scaleDetector.onTouchEvent(ev);
                int a = ev.getActionMasked();
                if (a == MotionEvent.ACTION_DOWN) {
                    lastTouchX = ev.getX();
                    lastTouchY = ev.getY();
                    dragging = true;
                } else if (a == MotionEvent.ACTION_MOVE && dragging && !scaleDetector.isInProgress()) {
                    float dx = ev.getX() - lastTouchX;
                    float dy = ev.getY() - lastTouchY;
                    lastTouchX = ev.getX();
                    lastTouchY = ev.getY();
                    int vw = Math.max(1, previewImg.getWidth());
                    int vh = Math.max(1, previewImg.getHeight());
                    panX = Math.max(-0.5f, Math.min(0.5f, panX + dx / vw));
                    panY = Math.max(-0.5f, Math.min(0.5f, panY + dy / vh));
                applyMatrixTransform();
                } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                    dragging = false;
        }
                return true;
        }
        });
        root.addView(touchCanvas, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // 3. Top Header Bar (Back | Title | Pick Photo)
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(UiKit.dp(this, 12), UiKit.statusBarHeight(this) + UiKit.dp(this, 8),
                UiKit.dp(this, 14), UiKit.dp(this, 10));

        ImageView backBtn = UiKit.iconButton(this, R.drawable.ic_back, 22, 42, Color.WHITE, new Runnable() {
    @Override
            public void run() {
                finish();
                AnimKit.transitionPop(PlayerWallpaperEditorActivity.this);
        }
        });
        backBtn.setBackground(UiKit.circle(0x66000000));
        topBar.addView(backBtn);

        TextView titleTv = UiKit.label(this, "Wallpaper Studio", 17f, Color.WHITE, UiKit.fontBold(this));
        titleTv.setPadding(UiKit.dp(this, 12), 0, UiKit.dp(this, 8), 0);
        topBar.addView(titleTv, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView pickBtn = UiKit.label(this, "Pick Photo", 12.5f, Color.WHITE, UiKit.fontSemiBold(this));
        pickBtn.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 8), UiKit.dp(this, 14), UiKit.dp(this, 8));
        pickBtn.setBackground(UiKit.roundedRect(0x77000000, UiKit.dp(this, 18), 1, 0x44FFFFFF));
        pickBtn.setOnClickListener(new View.OnClickListener() {
    @Override
            public void onClick(View v) {
            launchGalleryPicker();
        }
        });
        AnimKit.applyPressScale(pickBtn);
        topBar.addView(pickBtn);

        FrameLayout.LayoutParams topLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        topLp.gravity = Gravity.TOP;
        root.addView(topBar, topLp);

        // 4. Subtle Center Preview Overlay (shows how song title + App Theme accent SeekBar look)
        LinearLayout mockPlayer = new LinearLayout(this);
        mockPlayer.setOrientation(LinearLayout.VERTICAL);
        mockPlayer.setGravity(Gravity.CENTER_HORIZONTAL);
        mockPlayer.setPadding(UiKit.dp(this, 28), 0, UiKit.dp(this, 28), 0);

        emptyHintTv = UiKit.label(this, "Pinch to zoom • Drag to reposition", 12f,
                0xCCFFFFFF, UiKit.fontMedium(this));
        emptyHintTv.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 5), UiKit.dp(this, 12), UiKit.dp(this, 5));
        emptyHintTv.setBackground(UiKit.roundedRect(0x55000000, UiKit.dp(this, 14), 0, 0));
        mockPlayer.addView(emptyHintTv);

        TextView sampleTitle = UiKit.label(this, "Now Playing Preview", 20f, Color.WHITE, UiKit.fontBold(this));
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        stLp.topMargin = UiKit.dp(this, 14);
        mockPlayer.addView(sampleTitle, stLp);

        TextView sampleSub = UiKit.label(this, "KaiTube Music • App Theme Accent", 13f,
                0xBBFFFFFF, UiKit.fontRegular(this));
        mockPlayer.addView(sampleSub);

        // Mini accent seekbar preview
        FrameLayout barPreview = new FrameLayout(this);
        barPreview.setBackground(UiKit.roundedRect(0x44FFFFFF, UiKit.dp(this, 3), 0, 0));
        View barFill = new View(this);
        barFill.setBackground(UiKit.roundedRect(ThemeManager.accent(this), UiKit.dp(this, 3), 0, 0));
        barPreview.addView(barFill, new FrameLayout.LayoutParams(UiKit.dp(this, 110), FrameLayout.LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams bpLp = new LinearLayout.LayoutParams(UiKit.dp(this, 240), UiKit.dp(this, 5));
        bpLp.topMargin = UiKit.dp(this, 14);
        mockPlayer.addView(barPreview, bpLp);

        FrameLayout.LayoutParams mpLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        mpLp.gravity = Gravity.CENTER;
        mpLp.bottomMargin = UiKit.dp(this, 90);
        root.addView(mockPlayer, mpLp);

        // 5. Bottom Frosted Controls Sheet (Zoom, Blur, Dim + Reset / Remove / Save & Apply)
        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackground(UiKit.roundedRect(0xE812141B, UiKit.dp(this, 24), 1, 0x2AFFFFFF));
        sheet.setPadding(UiKit.dp(this, 18), UiKit.dp(this, 16), UiKit.dp(this, 18), UiKit.dp(this, 20));

        int accent = ThemeManager.accent(this);

        zoomValTv = UiKit.label(this, String.format(java.util.Locale.US, "%.2fx", zoom), 12f,
                accent, UiKit.fontBold(this));
        zoomSlider = addSliderRow(sheet, "Zoom In / Out", zoomValTv, 200, Math.round((zoom - 1.0f) * 100f), accent,
                new SeekBar.OnSeekBarChangeListener() {
    @Override
                    public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                        if (!fromUser) return;
                        zoom = 1.0f + (p / 100f);
                        zoomValTv.setText(String.format(java.util.Locale.US, "%.2fx", zoom));
                applyMatrixTransform();
        }
                    @Override public void onStartTrackingTouch(SeekBar sb) {}
                    @Override public void onStopTrackingTouch(SeekBar sb) {}
        });

        blurValTv = UiKit.label(this, blurPct + "%", 12f, accent, UiKit.fontBold(this));
        blurSlider = addSliderRow(sheet, "Blur Strength", blurValTv, 100, blurPct, accent,
                new SeekBar.OnSeekBarChangeListener() {
    @Override
                    public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                        if (!fromUser) return;
                        blurPct = p;
                        blurValTv.setText(blurPct + "%");
                        scheduleBlurUpdate();
        }
                    @Override public void onStartTrackingTouch(SeekBar sb) {}
                    @Override public void onStopTrackingTouch(SeekBar sb) {}
        });

        dimValTv = UiKit.label(this, dimPct + "%", 12f, accent, UiKit.fontBold(this));
        dimSlider = addSliderRow(sheet, "Background Dim", dimValTv, 85, dimPct, accent,
                new SeekBar.OnSeekBarChangeListener() {
    @Override
                    public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                        if (!fromUser) return;
                        dimPct = p;
                        dimValTv.setText(dimPct + "%");
        updateScrimAlpha();
        }
                    @Override public void onStartTrackingTouch(SeekBar sb) {}
                    @Override public void onStopTrackingTouch(SeekBar sb) {}
        });

        // Action Buttons Row
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams actLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        actLp.topMargin = UiKit.dp(this, 12);

        TextView resetBtn = UiKit.label(this, "Reset", 13f, Color.WHITE, UiKit.fontSemiBold(this));
        resetBtn.setGravity(Gravity.CENTER);
        resetBtn.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 11), UiKit.dp(this, 14), UiKit.dp(this, 11));
        resetBtn.setBackground(UiKit.roundedRect(0x28FFFFFF, UiKit.dp(this, 14), 0, 0));
        resetBtn.setOnClickListener(new View.OnClickListener() {
    @Override
            public void onClick(View v) {
                zoom = 1.0f;
                panX = 0f;
                panY = 0f;
                blurPct = 18;
                dimPct = 45;
                syncZoomSlider();
                blurSlider.setProgress(blurPct);
                        blurValTv.setText(blurPct + "%");
                dimSlider.setProgress(dimPct);
                        dimValTv.setText(dimPct + "%");
        updateScrimAlpha();
                        scheduleBlurUpdate();
                applyMatrixTransform();
        }
        });
        AnimKit.applyPressScale(resetBtn);
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rLp.setMarginEnd(UiKit.dp(this, 8));
        actions.addView(resetBtn, rLp);

        TextView removeBtn = UiKit.label(this, "Remove", 13f, 0xFFFF6B81, UiKit.fontSemiBold(this));
        removeBtn.setGravity(Gravity.CENTER);
        removeBtn.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 11), UiKit.dp(this, 14), UiKit.dp(this, 11));
        removeBtn.setBackground(UiKit.roundedRect(0x24FF4D6D, UiKit.dp(this, 14), 0, 0));
        removeBtn.setOnClickListener(new View.OnClickListener() {
    @Override
            public void onClick(View v) {
                MusicPlayerStylePrefs.clearCustomWallpaper(PlayerWallpaperEditorActivity.this);
                Toast.makeText(PlayerWallpaperEditorActivity.this, "Custom wallpaper removed", Toast.LENGTH_SHORT).show();
                finish();
                AnimKit.transitionPop(PlayerWallpaperEditorActivity.this);
        }
        });
        AnimKit.applyPressScale(removeBtn);
        LinearLayout.LayoutParams rmLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rmLp.setMarginEnd(UiKit.dp(this, 8));
        actions.addView(removeBtn, rmLp);

        int ink = MusicHubController.contrastInkFor(accent);
        TextView saveBtn = UiKit.label(this, "Save & Apply", 13.5f, ink, UiKit.fontBold(this));
        saveBtn.setGravity(Gravity.CENTER);
        saveBtn.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 11), UiKit.dp(this, 16), UiKit.dp(this, 11));
        saveBtn.setBackground(UiKit.roundedRect(accent, UiKit.dp(this, 14), 0, 0));
        saveBtn.setOnClickListener(new View.OnClickListener() {
    @Override
            public void onClick(View v) {
                if (!MusicPlayerStylePrefs.hasCustomWallpaper(PlayerWallpaperEditorActivity.this)) {
                    Toast.makeText(PlayerWallpaperEditorActivity.this, "Pick a photo from gallery first", Toast.LENGTH_SHORT).show();
            launchGalleryPicker();
                    return;
        }
                MusicPlayerStylePrefs.saveWallpaperEdits(
                        PlayerWallpaperEditorActivity.this, zoom, panX, panY, blurPct, dimPct);
                Toast.makeText(PlayerWallpaperEditorActivity.this, "HD Wallpaper applied!", Toast.LENGTH_SHORT).show();
                setResult(RESULT_OK);
                finish();
                AnimKit.transitionPop(PlayerWallpaperEditorActivity.this);
        }
        });
        AnimKit.applyPressScale(saveBtn);
        actions.addView(saveBtn, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        sheet.addView(actions, actLp);

        FrameLayout.LayoutParams shLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        shLp.gravity = Gravity.BOTTOM;
        shLp.setMargins(UiKit.dp(this, 12), 0, UiKit.dp(this, 12), UiKit.dp(this, 16));
        root.addView(sheet, shLp);

        setContentView(root);
        previewImg.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
    @Override
            public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int orr, int ob) {
                if (displayedBmp != null) applyMatrixTransform();
        }
        });
        }

    private SeekBar addSliderRow(LinearLayout parent, String label, TextView valTv, int max, int initVal,
                                 int accent, SeekBar.OnSeekBarChangeListener listener) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView lbl = UiKit.label(this, label, 12.5f, 0xE6FFFFFF, UiKit.fontSemiBold(this));
        row.addView(lbl, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(valTv);
        parent.addView(row);

        SeekBar sb = new SeekBar(this);
        sb.setMax(max);
        sb.setProgress(initVal);
        sb.setProgressTintList(ColorStateList.valueOf(accent));
        sb.setThumbTintList(ColorStateList.valueOf(accent));
        sb.setProgressBackgroundTintList(ColorStateList.valueOf(0x38FFFFFF));
        sb.setOnSeekBarChangeListener(listener);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = UiKit.dp(this, 6);
        parent.addView(sb, lp);
        return sb;
        }

    private void syncZoomSlider() {
        if (zoomSlider != null) zoomSlider.setProgress(Math.round((zoom - 1.0f) * 100f));
        if (zoomValTv != null) zoomValTv.setText(String.format(java.util.Locale.US, "%.2fx", zoom));
        }

    private void updateScrimAlpha() {
        int a = Math.round((dimPct / 100f) * 255f);
        scrimOverlay.setBackgroundColor(Color.argb(a, 6, 7, 11));
        }

    private void launchGalleryPicker() {
        try {
            Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            pick.addCategory(Intent.CATEGORY_OPENABLE);
            pick.setType("image/*");
            startActivityForResult(pick, REQ_PICK_IMAGE);
        } catch (Throwable e) {
            Intent fallback = new Intent(Intent.ACTION_GET_CONTENT);
            fallback.setType("image/*");
            startActivityForResult(fallback, REQ_PICK_IMAGE);
        }
        }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_IMAGE && resultCode == RESULT_OK && data != null && data.getData() != null) {
            final Uri uri = data.getData();
            emptyHintTv.setText("Saving full HD wallpaper...");
            IO.execute(new Runnable() {
    @Override
            public void run() {
                    final Bitmap saved = importHighQualityImage(uri);
                    uiHandler.post(new Runnable() {
    @Override
            public void run() {
                            if (isFinishing()) return;
                            if (saved == null) {
                                Toast.makeText(PlayerWallpaperEditorActivity.this,
                                        "Could not load image", Toast.LENGTH_SHORT).show();
                    return;
        }
                            originalBmp = saved;
                zoom = 1.0f;
                panX = 0f;
                panY = 0f;
                syncZoomSlider();
                            emptyHintTv.setText("Pinch to zoom • Drag to reposition");
                        scheduleBlurUpdate();
        }
        });
        }
        });
        } else if (requestCode == REQ_PICK_IMAGE && originalBmp == null
                && !MusicPlayerStylePrefs.hasCustomWallpaper(this)) {
                finish();
        }
        }

    private Bitmap importHighQualityImage(Uri uri) {
        try {
            // 1. Measure dimensions
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            InputStream is1 = getContentResolver().openInputStream(uri);
            if (is1 == null) return null;
            BitmapFactory.decodeStream(is1, null, bounds);
            is1.close();

            int maxEdge = 2160; // Crisp 2K/4K ceiling without OOM
            int sample = 1;
            int largest = Math.max(bounds.outWidth, bounds.outHeight);
            while (largest / sample > maxEdge * 2) sample *= 2;

            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
            InputStream is2 = getContentResolver().openInputStream(uri);
            if (is2 == null) return null;
            Bitmap bmp = BitmapFactory.decodeStream(is2, null, opts);
            is2.close();
            if (bmp == null) return null;

            // Clamp final edge to 2160px if still larger
            int bw = bmp.getWidth();
            int bh = bmp.getHeight();
            if (Math.max(bw, bh) > maxEdge) {
                float ratio = (float) maxEdge / Math.max(bw, bh);
                Bitmap resized = Bitmap.createScaledBitmap(bmp, Math.round(bw * ratio), Math.round(bh * ratio), true);
                if (resized != bmp) bmp.recycle();
                bmp = resized;
        }

            File outFile = MusicPlayerStylePrefs.getWallpaperFile(this);
            FileOutputStream fos = new FileOutputStream(outFile);
            bmp.compress(Bitmap.CompressFormat.JPEG, 95, fos);
            fos.flush();
            fos.close();
            return bmp;
        } catch (Throwable t) {
            return null;
        }
        }

    private void loadSavedWallpaperAsync() {
            IO.execute(new Runnable() {
    @Override
            public void run() {
                final Bitmap bmp = MusicPlayerStylePrefs.loadCustomWallpaperBitmap(
                        PlayerWallpaperEditorActivity.this, 1600);
                    uiHandler.post(new Runnable() {
    @Override
            public void run() {
                        if (isFinishing() || bmp == null) return;
                        originalBmp = bmp;
                        scheduleBlurUpdate();
        }
        });
        }
        });
        }

    private void scheduleBlurUpdate() {
        if (originalBmp == null) return;
        if (pendingBlurJob != null) uiHandler.removeCallbacks(pendingBlurJob);
        final int targetBlur = blurPct;
        pendingBlurJob = new Runnable() {
    @Override
            public void run() {
                final Bitmap src = originalBmp;
                if (src == null) return;
            IO.execute(new Runnable() {
    @Override
            public void run() {
                        final Bitmap blurred = MusicPlayerStylePrefs.buildBlurredBitmap(src, targetBlur);
                    uiHandler.post(new Runnable() {
    @Override
            public void run() {
                                if (isFinishing() || blurred == null) return;
                                displayedBmp = blurred;
                                previewImg.setImageBitmap(blurred);
                applyMatrixTransform();
        }
        });
        }
        });
        }
        };
        uiHandler.postDelayed(pendingBlurJob, 40);
        }

    private void applyMatrixTransform() {
        if (displayedBmp == null || previewImg == null) return;
        int vw = previewImg.getWidth();
        int vh = previewImg.getHeight();
        if (vw <= 0 || vh <= 0) return;

        float bw = displayedBmp.getWidth();
        float bh = displayedBmp.getHeight();
        float baseScale = Math.max(vw / bw, vh / bh);
        float finalScale = baseScale * zoom;

        float scaledW = bw * finalScale;
        float scaledH = bh * finalScale;
        float dx = (vw - scaledW) * 0.5f + panX * vw;
        float dy = (vh - scaledH) * 0.5f + panY * vh;

        // Keep edges covered so no black gaps appear
        float maxDx = Math.max(0f, (scaledW - vw) * 0.5f);
        float maxDy = Math.max(0f, (scaledH - vh) * 0.5f);
        float centerDx = (vw - scaledW) * 0.5f;
        float centerDy = (vh - scaledH) * 0.5f;
        dx = Math.max(centerDx - maxDx, Math.min(centerDx + maxDx, dx));
        dy = Math.max(centerDy - maxDy, Math.min(centerDy + maxDy, dy));

        Matrix m = new Matrix();
        m.setScale(finalScale, finalScale);
        m.postTranslate(dx, dy);
        previewImg.setImageMatrix(m);
        }
        }
