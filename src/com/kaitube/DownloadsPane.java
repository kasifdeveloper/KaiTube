package com.kaitube;

import android.content.Intent;
import android.graphics.Outline;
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
 * In-window Single-Activity Pane for Offline Downloads Manager with real-time progress bar,
 * download speed (KB/s / MB/s), downloaded/total MB, and Pause/Resume/Play/Delete controls.
 */
public class DownloadsPane extends AppPane {

    private LinearLayout listBox;
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private boolean tickerActive = false;

    private final Runnable liveTicker = new Runnable() {
        @Override
        public void run() {
            if (!tickerActive || isPaneDead()) return;
            renderDownloads();
            uiHandler.postDelayed(this, 600);
        }
    };

    public DownloadsPane(MainActivity act, Intent args) {
        super(act, args);
    }

    @Override
    public View onCreateView() {
        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(ThemeManager.bgColor(act));
        root.setClickable(true);
        root.setFocusable(true);
        root.addView(UiKit.subScreenHeader(act, "Downloads", null));

        ScrollView sv = new ScrollView(act);
        sv.setVerticalScrollBarEnabled(false);
        listBox = new LinearLayout(act);
        listBox.setOrientation(LinearLayout.VERTICAL);
        listBox.setPadding(UiKit.dp(act, 14), UiKit.dp(act, 4), UiKit.dp(act, 14), UiKit.dp(act, 96));
        sv.addView(listBox);
        root.addView(sv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        return root;
    }

    @Override
    public void onResume() {
        tickerActive = true;
        uiHandler.removeCallbacks(liveTicker);
        uiHandler.post(liveTicker);
    }

    @Override
    public void onPause() {
        tickerActive = false;
        uiHandler.removeCallbacks(liveTicker);
    }

    @Override
    public void onDestroy() {
        tickerActive = false;
        uiHandler.removeCallbacks(liveTicker);
        super.onDestroy();
    }

    private void renderDownloads() {
        if (isPaneDead() || listBox == null) return;
        listBox.removeAllViews();
        List<KaiTubeModels.DownloadItem> items = KaiTubeDb.get(act).getDownloads();
        if (items.isEmpty()) {
            TextView empty = UiKit.label(act, "No downloads yet.\nOpen any video and tap Download to watch offline.",
                    13.5f, ThemeManager.textMuted(act), UiKit.fontRegular(act));
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(UiKit.dp(act, 24), UiKit.dp(act, 60), UiKit.dp(act, 24), 0);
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

            LinearLayout card = new LinearLayout(act);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setBackground(UiKit.roundedRect(
                    ThemeManager.surfaceColor(act), UiKit.dp(act, 14), 1, ThemeManager.lineColor(act)));
            card.setPadding(UiKit.dp(act, 12), UiKit.dp(act, 12), UiKit.dp(act, 12), UiKit.dp(act, 12));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            clp.bottomMargin = UiKit.dp(act, 10);
            card.setLayoutParams(clp);

            final float rad = UiKit.dp(act, 9);
            FrameLayout thumb = new FrameLayout(act);
            thumb.setBackgroundColor(ThemeManager.surface2Color(act));
            thumb.setClipToOutline(true);
            thumb.setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), rad);
                }
            });
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(UiKit.dp(act, 116), UiKit.dp(act, 66));
            tlp.setMarginEnd(UiKit.dp(act, 12));
            thumb.setLayoutParams(tlp);

            ImageView iv = new ImageView(act);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            thumb.addView(iv, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            ImageLoader.load(iv, d.thumbnailUrl);
            card.addView(thumb);

            LinearLayout col = new LinearLayout(act);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            TextView titleTv = UiKit.label(act, d.title, 13.5f,
                    ThemeManager.textPrimary(act), UiKit.fontSemiBold(act));
            titleTv.setMaxLines(2);
            titleTv.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(titleTv);

            String statusStr;
            int statusColor = ThemeManager.textMuted(act);
            if (status == KaiTubeModels.DownloadItem.STATUS_COMPLETED) {
                statusStr = d.qualityLabel + " \u00B7 Saved offline";
                statusColor = 0xFF3ED598;
            } else if (status == KaiTubeModels.DownloadItem.STATUS_DOWNLOADING) {
                String stage = live != null ? live.stage : "Downloading";
                String mbInfo = totB > 0 ? (UiKit.formatBytes(doneB) + " / " + UiKit.formatBytes(totB)) : "";
                statusStr = stage + " " + pct + "% \u00B7 " + DownloadService.formatSpeed(speedB)
                        + (mbInfo.isEmpty() ? "" : (" \u00B7 " + mbInfo));
                statusColor = ThemeManager.accent(act);
            } else if (status == KaiTubeModels.DownloadItem.STATUS_PAUSED) {
                statusStr = d.qualityLabel + " \u00B7 Paused";
            } else {
                statusStr = d.qualityLabel + " \u00B7 Failed";
            }

            TextView sub = UiKit.label(act, statusStr, 11.5f, statusColor, UiKit.fontMedium(act));
            sub.setPadding(0, UiKit.dp(act, 4), 0, UiKit.dp(act, 6));
            col.addView(sub);

            if (status == KaiTubeModels.DownloadItem.STATUS_DOWNLOADING
                    || status == KaiTubeModels.DownloadItem.STATUS_PAUSED) {
                FrameLayout track = new FrameLayout(act);
                track.setBackground(UiKit.roundedRect(0x26FFFFFF, UiKit.dp(act, 2), 0, 0));
                LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, UiKit.dp(act, 4));
                trLp.bottomMargin = UiKit.dp(act, 8);
                track.setLayoutParams(trLp);

                LinearLayout fillRow = new LinearLayout(act);
                fillRow.setOrientation(LinearLayout.HORIZONTAL);
                View fill = new View(act);
                fill.setBackground(UiKit.roundedRect(ThemeManager.accent(act), UiKit.dp(act, 2), 0, 0));
                fillRow.addView(fill, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, pct)));
                View rem = new View(act);
                fillRow.addView(rem, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, Math.max(0, 100 - pct)));
                track.addView(fillRow, new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
                col.addView(track);
            }

            LinearLayout acts = new LinearLayout(act);
            acts.setOrientation(LinearLayout.HORIZONTAL);
            if (status == KaiTubeModels.DownloadItem.STATUS_COMPLETED) {
                TextView play = UiKit.pillButton(act, "Play", true);
                play.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        Intent i = new Intent(act, PlayerActivity.class);
                        i.putExtra(PlayerActivity.EXTRA_LOCAL_DOWNLOAD, d);
                        act.startActivity(i);
                    }
                });
                acts.addView(play);
            } else if (status == KaiTubeModels.DownloadItem.STATUS_DOWNLOADING) {
                TextView pause = UiKit.pillButton(act, "Pause", false);
                pause.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        DownloadService.cancel(act, d.videoId);
                        renderDownloads();
                    }
                });
                acts.addView(pause);
            } else {
                TextView retry = UiKit.pillButton(act, "Resume", true);
                retry.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        DownloadService.enqueue(act, d);
                        renderDownloads();
                    }
                });
                acts.addView(retry);
            }

            TextView del = UiKit.pillButton(act, "Delete", false);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            dlp.setMarginStart(UiKit.dp(act, 8));
            del.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    DownloadService.deleteCompletely(act, d.videoId, d.localPath);
                    Toast.makeText(act, "Deleted", Toast.LENGTH_SHORT).show();
                    renderDownloads();
                }
            });
            acts.addView(del, dlp);
            col.addView(acts);

            card.addView(col);
            listBox.addView(card);
        }

        String usedMb = String.format("%.1f MB used on device", totalUsedBytes / (1024.0 * 1024.0));
        TextView foot = UiKit.label(act, usedMb, 11.5f, ThemeManager.textMuted(act), UiKit.fontRegular(act));
        foot.setPadding(UiKit.dp(act, 4), UiKit.dp(act, 10), 0, 0);
        listBox.addView(foot);
    }
}
