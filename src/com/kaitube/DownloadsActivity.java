package com.kaitube;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Outline;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.List;

/**
 * Screen 20: Live Offline Downloads Manager with real-time progress bar,
 * download speed (KB/s / MB/s), downloaded/total MB, Pause/Resume/Play/Delete controls.
 */
public class DownloadsActivity extends Activity {

    private LinearLayout listBox;
    private MiniPlayerHost miniPlayerHost;
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private boolean tickerActive = false;

    private final Runnable liveTicker = new Runnable() {
        @Override
        public void run() {
            if (!tickerActive) return;
            renderDownloads();
            uiHandler.postDelayed(this, 600);
        }
    };

        @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ThemeManager.styleWindow(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(ThemeManager.bgColor(this));
        root.addView(UiKit.subScreenHeader(this, "Downloads", null));

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        listBox.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 4), UiKit.dp(this, 14), UiKit.dp(this, 96));
        sv.addView(listBox);
        root.addView(sv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        miniPlayerHost = MiniPlayerHost.attach(this);
        }

        @Override
    protected void onResume() {
        super.onResume();
        tickerActive = true;
        uiHandler.post(liveTicker);
        if (miniPlayerHost != null) miniPlayerHost.onResume();
        }

        @Override
    protected void onPause() {
        super.onPause();
        tickerActive = false;
        uiHandler.removeCallbacks(liveTicker);
        if (miniPlayerHost != null) miniPlayerHost.onPause();
        }

        @Override
    protected void onDestroy() {
        if (miniPlayerHost != null) miniPlayerHost.onDestroy();
        super.onDestroy();
        }

    private void renderDownloads() {
        listBox.removeAllViews();
        List<KaiTubeModels.DownloadItem> items = KaiTubeDb.get(this).getDownloads();
        if (items.isEmpty()) {
            TextView empty = UiKit.label(this, "No downloads yet.\nOpen any video and tap Download to watch offline.",
                    13.5f, ThemeManager.textMuted(this), UiKit.fontRegular(this));
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(UiKit.dp(this, 24), UiKit.dp(this, 60), UiKit.dp(this, 24), 0);
            listBox.addView(empty);
            return;
        }

        long totalUsedBytes = 0L;
        for (final KaiTubeModels.DownloadItem d : items) {
            if (d.localPath != null && !d.localPath.isEmpty()) {
                File f = new File(d.localPath);
                if (f.exists()) totalUsedBytes += f.length();
        }

            DownloadService.LiveProgress live = DownloadService.getLiveProgress(d.videoId);
            long doneB = live != null ? live.downloadedBytes : d.downloadedBytes;
            long totB = live != null && live.totalBytes > 0 ? live.totalBytes : d.totalBytes;
            long speedB = live != null ? live.speedBytesPerSec : d.speedBytesPerSec;
            int status = live != null ? live.status : d.status;
            int pct = totB > 0 ? (int) Math.min(100L, (doneB * 100L) / totB) : 0;

            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setBackground(UiKit.roundedRect(
                    ThemeManager.surfaceColor(this), UiKit.dp(this, 14), 1, ThemeManager.lineColor(this)));
            card.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 12), UiKit.dp(this, 12), UiKit.dp(this, 12));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            clp.bottomMargin = UiKit.dp(this, 10);
            card.setLayoutParams(clp);

            // 116dp 16:9 thumbnail matching .dl-th
            final float rad = UiKit.dp(this, 9);
            FrameLayout thumb = new FrameLayout(this);
            thumb.setBackgroundColor(ThemeManager.surface2Color(this));
            thumb.setClipToOutline(true);
            thumb.setOutlineProvider(new ViewOutlineProvider() {
        @Override
                public void getOutline(View view, Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), rad);
        }
            });
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(UiKit.dp(this, 116), UiKit.dp(this, 66));
            tlp.setMarginEnd(UiKit.dp(this, 12));
            thumb.setLayoutParams(tlp);

            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            thumb.addView(iv, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            ImageLoader.load(iv, d.thumbnailUrl);
            card.addView(thumb);

            // Right body
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            TextView titleTv = UiKit.label(this, d.title, 13.5f,
                    ThemeManager.textPrimary(this), UiKit.fontSemiBold(this));
            titleTv.setMaxLines(2);
            titleTv.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(titleTv);

            String statusStr;
            int statusColor = ThemeManager.textMuted(this);
            if (status == KaiTubeModels.DownloadItem.STATUS_COMPLETED) {
                statusStr = d.qualityLabel + " \u00B7 Saved offline";
                statusColor = 0xFF3ED598;
            } else if (status == KaiTubeModels.DownloadItem.STATUS_DOWNLOADING) {
                String stage = live != null ? live.stage : "Downloading";
                String mbInfo = totB > 0 ? (UiKit.formatBytes(doneB) + " / " + UiKit.formatBytes(totB)) : "";
                statusStr = stage + " " + pct + "% \u00B7 " + DownloadService.formatSpeed(speedB)
                        + (mbInfo.isEmpty() ? "" : (" \u00B7 " + mbInfo));
                statusColor = ThemeManager.accent(this);
            } else if (status == KaiTubeModels.DownloadItem.STATUS_PAUSED) {
                statusStr = d.qualityLabel + " \u00B7 Paused";
            } else {
                statusStr = d.qualityLabel + " \u00B7 Failed";
        }

            TextView sub = UiKit.label(this, statusStr, 11.5f, statusColor, UiKit.fontMedium(this));
            sub.setPadding(0, UiKit.dp(this, 4), 0, UiKit.dp(this, 6));
            col.addView(sub);

            // Live red progress bar (.dl-bar)
            if (status == KaiTubeModels.DownloadItem.STATUS_DOWNLOADING
                    || status == KaiTubeModels.DownloadItem.STATUS_PAUSED) {
                FrameLayout track = new FrameLayout(this);
                track.setBackground(UiKit.roundedRect(0x26FFFFFF, UiKit.dp(this, 2), 0, 0));
                LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, UiKit.dp(this, 4));
                trLp.bottomMargin = UiKit.dp(this, 8);
                track.setLayoutParams(trLp);

                LinearLayout fillRow = new LinearLayout(this);
                fillRow.setOrientation(LinearLayout.HORIZONTAL);
                View fill = new View(this);
                fill.setBackground(UiKit.roundedRect(ThemeManager.accent(this), UiKit.dp(this, 2), 0, 0));
                fillRow.addView(fill, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, pct)));
                View rem = new View(this);
                fillRow.addView(rem, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, Math.max(0, 100 - pct)));
                track.addView(fillRow, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
                col.addView(track);
        }

            // Action pills
            LinearLayout acts = new LinearLayout(this);
            acts.setOrientation(LinearLayout.HORIZONTAL);
            if (status == KaiTubeModels.DownloadItem.STATUS_COMPLETED) {
                TextView play = UiKit.pillButton(this, "Play", true);
                play.setOnClickListener(new View.OnClickListener() {
        @Override
                    public void onClick(View v) {
                        Intent i = new Intent(DownloadsActivity.this, PlayerActivity.class);
                        i.putExtra(PlayerActivity.EXTRA_LOCAL_DOWNLOAD, d);
                        startActivity(i);
        }
            });
                acts.addView(play);
            } else if (status == KaiTubeModels.DownloadItem.STATUS_DOWNLOADING) {
                TextView pause = UiKit.pillButton(this, "Pause", false);
                pause.setOnClickListener(new View.OnClickListener() {
        @Override
                    public void onClick(View v) {
                        DownloadService.cancel(DownloadsActivity.this, d.videoId);
            renderDownloads();
        }
            });
                acts.addView(pause);
            } else {
                TextView retry = UiKit.pillButton(this, "Resume", true);
                retry.setOnClickListener(new View.OnClickListener() {
        @Override
                    public void onClick(View v) {
                        DownloadService.enqueue(DownloadsActivity.this, d);
            renderDownloads();
        }
            });
                acts.addView(retry);
        }

            TextView del = UiKit.pillButton(this, "Delete", false);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            dlp.setMarginStart(UiKit.dp(this, 8));
            del.setOnClickListener(new View.OnClickListener() {
        @Override
                    public void onClick(View v) {
                    DownloadService.deleteCompletely(DownloadsActivity.this, d.videoId, d.localPath);
                    Toast.makeText(DownloadsActivity.this, "Deleted", Toast.LENGTH_SHORT).show();
            renderDownloads();
        }
            });
            acts.addView(del, dlp);
            col.addView(acts);

            card.addView(col);
            listBox.addView(card);
        }

        String usedMb = String.format("%.1f MB used on device", totalUsedBytes / (1024.0 * 1024.0));
        TextView foot = UiKit.label(this, usedMb, 11.5f, ThemeManager.textMuted(this), UiKit.fontRegular(this));
        foot.setPadding(UiKit.dp(this, 4), UiKit.dp(this, 10), 0, 0);
        listBox.addView(foot);
        }

        @Override
    public void finish() {
        super.finish();
        AnimKit.transitionPop(this);
        }
        }
