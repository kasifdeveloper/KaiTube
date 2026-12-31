package com.kaitube;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

/**
 * Shared 3-dot video menu and instant Direct Download bottom sheet for KaiTube.
 * Allows downloading Video (360p-4K) or Audio directly from Home, Search, Channel, or Playlist lists
 * without opening the video player.
 */
public final class DownloadPickerHelper {

    private DownloadPickerHelper() {
    }

    public static void showVideoActionMenu(final Activity act, final KaiTubeModels.VideoItem item) {
        showVideoActionMenu(act, item, null);
    }

    public static void showVideoActionMenu(final Activity act, final KaiTubeModels.VideoItem item,
                                           final Runnable onExcluded) {
        if (act == null || item == null) return;
        String dlSub = "Choose video quality or audio";
        DownloadService.LiveProgress live = DownloadService.getLiveProgress(item.id);
        if (live != null && live.active()) {
            dlSub = live.percent() > 0 ? ("Downloading " + live.percent() + "%...") : "Downloading...";
        } else if (isAlreadyDownloaded(act, item.id)) {
            dlSub = "Downloaded";
    }
        final String finalDlSub = dlSub;

        UiKit.showBottomSheet(act, item.title, item.channelName, new UiKit.SheetContentBuilder() {
            @Override
            public void build(LinearLayout body, final Dialog dialog) {
                if (!item.isLive) {
                    body.addView(UiKit.sheetRow(act, R.drawable.ic_download,
                            "Download", finalDlSub, null, false, new Runnable() {
            @Override
                                public void run() {
                                    dialog.dismiss();
                                    showQuickDownloadSheet(act, item);
    }
                            }));
    }
                body.addView(UiKit.sheetRow(act, R.drawable.ic_queue,
                        "Play next in queue", null, null, false, new Runnable() {
            @Override
                                public void run() {
                                PlayerEngine.get(act).enqueue(item);
                                Toast.makeText(act, "Added to Up Next", Toast.LENGTH_SHORT).show();
                                    dialog.dismiss();
    }
                            }));
                body.addView(UiKit.sheetRow(act, R.drawable.ic_bookmark,
                        "Save to Watch Later", null, null, false, new Runnable() {
            @Override
                                public void run() {
                                KaiTubeDb db = KaiTubeDb.get(act);
                                List<KaiTubeModels.PlaylistData> pls = db.getPlaylists();
                                if (!pls.isEmpty()) {
                                    db.addToPlaylist(pls.get(0).id, item);
                                    Toast.makeText(act, "Saved to " + pls.get(0).name, Toast.LENGTH_SHORT).show();
    }
                                    dialog.dismiss();
    }
                            }));
                if (item.channelUrl != null && !item.channelUrl.isEmpty()) {
                    body.addView(UiKit.sheetRow(act, R.drawable.ic_subs,
                            "Go to channel", item.channelName, null, false, new Runnable() {
            @Override
                                public void run() {
                                    dialog.dismiss();
                                    VideoCardBuilder.openChannel(act, item.channelUrl, item.channelName);
    }
                            }));
    }
                body.addView(UiKit.sheetRow(act, R.drawable.ic_share,
                        "Share video link", null, null, false, new Runnable() {
            @Override
                                public void run() {
                                Intent send = new Intent(Intent.ACTION_SEND);
                                send.setType("text/plain");
                                send.putExtra(Intent.EXTRA_SUBJECT, item.title);
                                send.putExtra(Intent.EXTRA_TEXT, item.url);
                                act.startActivity(Intent.createChooser(send, "Share video"));
                                    dialog.dismiss();
    }
                            }));
                body.addView(UiKit.sheetRow(act, R.drawable.ic_close,
                        "Not interested", "Show fewer videos like this", null, false, new Runnable() {
                            @Override
                            public void run() {
                                RecommendationEngine.recordNotInterested(act, item);
                                dialog.dismiss();
                                Toast.makeText(act, "Video hidden from recommendations", Toast.LENGTH_SHORT).show();
                                if (onExcluded != null) onExcluded.run();
                            }
                        }));
                if (item.channelName != null && !item.channelName.trim().isEmpty()) {
                    body.addView(UiKit.sheetRow(act, R.drawable.ic_trash,
                            "Don't recommend channel", item.channelName, null, true, new Runnable() {
                                @Override
                                public void run() {
                                    RecommendationEngine.recordDontRecommendChannel(act, item);
                                    dialog.dismiss();
                                    Toast.makeText(act, "Won't recommend " + item.channelName, Toast.LENGTH_SHORT).show();
                                    if (onExcluded != null) onExcluded.run();
                                }
                            }));
                }
    }
        });
    }

    private static boolean isAlreadyDownloaded(Activity act, String videoId) {
        if (videoId == null || videoId.isEmpty()) return false;
        if (DownloadService.isRecentlyCompleted(videoId)) return true;
        try {
            List<KaiTubeModels.DownloadItem> list = KaiTubeDb.get(act).getDownloads();
            for (KaiTubeModels.DownloadItem d : list) {
                if (d != null && videoId.equals(d.videoId) && d.status == KaiTubeModels.DownloadItem.STATUS_COMPLETED) {
                    return true;
    }
    }
        } catch (Throwable ignored) {
    }
        return false;
    }

    public static void showQuickDownloadSheet(final Activity act, final KaiTubeModels.VideoItem item) {
        if (act == null || item == null || item.url == null || item.url.isEmpty()) return;

        UiKit.showBottomSheet(act, "Download", item.title, new UiKit.SheetContentBuilder() {
            @Override
            public void build(final LinearLayout body, final Dialog dialog) {
                KaiTubeModels.StreamDetails cached = YouTubeRepository.getCachedStreamDetails(item.url);
                if (cached != null && (!cached.formats.isEmpty() || !cached.audioFormats.isEmpty())) {
                    renderDownloadPicker(act, body, dialog, cached);
                    return;
    }

                // Loading state while fetching available formats in background
                LinearLayout loadBox = new LinearLayout(act);
                loadBox.setOrientation(LinearLayout.VERTICAL);
                loadBox.setGravity(Gravity.CENTER);
                loadBox.setPadding(UiKit.dp(act, 20), UiKit.dp(act, 26), UiKit.dp(act, 20), UiKit.dp(act, 26));

                ProgressBar pb = new ProgressBar(act);
                LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                        UiKit.dp(act, 30), UiKit.dp(act, 30));
                plp.bottomMargin = UiKit.dp(act, 10);
                loadBox.addView(pb, plp);

                loadBox.addView(UiKit.label(act, "Fetching available qualities...", 13f,
                        ThemeManager.textMuted(act), UiKit.fontMedium(act)));
                body.addView(loadBox);

                YouTubeRepository.fetchVideoDetails(item.url, new YouTubeRepository.Callback<KaiTubeModels.StreamDetails>() {
            @Override
                    public void onSuccess(KaiTubeModels.StreamDetails details) {
                        if (act.isFinishing() || !dialog.isShowing()) return;
                        body.removeAllViews();
                        if (details == null || (details.formats.isEmpty() && details.audioFormats.isEmpty()
                                && (details.bestAudioUrl == null || details.bestAudioUrl.isEmpty()))) {
                            showErrorRow(act, body, "No downloadable streams found for this video.");
                    return;
    }
                        renderDownloadPicker(act, body, dialog, details);
    }

            @Override
                    public void onError(String message) {
                        if (act.isFinishing() || !dialog.isShowing()) return;
                        body.removeAllViews();
                        showErrorRow(act, body, message != null && !message.isEmpty()
                                ? message : "Could not load video streams. Check your connection.");
    }
        });
    }
        });
    }

    private static void showErrorRow(Activity act, LinearLayout body, String msg) {
        TextView tv = UiKit.label(act, msg, 13f, ThemeManager.textMuted(act), UiKit.fontMedium(act));
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(UiKit.dp(act, 18), UiKit.dp(act, 22), UiKit.dp(act, 18), UiKit.dp(act, 22));
        body.addView(tv);
    }

    private static void renderDownloadPicker(final Activity act, LinearLayout body,
                                             final Dialog dialog, final KaiTubeModels.StreamDetails details) {
        final boolean[] isAudioTab = {false};
        final boolean[] saveToPhone = {false};

        final LinearLayout tabBar = new LinearLayout(act);
        tabBar.setOrientation(LinearLayout.HORIZONTAL);
        tabBar.setBackground(UiKit.roundedRect(ThemeManager.surface2Color(act), UiKit.dp(act, 12), 0, 0));
        tabBar.setPadding(UiKit.dp(act, 4), UiKit.dp(act, 4), UiKit.dp(act, 4), UiKit.dp(act, 4));
        LinearLayout.LayoutParams tblp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        tblp.setMargins(UiKit.dp(act, 10), UiKit.dp(act, 4), UiKit.dp(act, 10), UiKit.dp(act, 10));
        body.addView(tabBar, tblp);

        final LinearLayout destWrap = new LinearLayout(act);
        destWrap.setOrientation(LinearLayout.VERTICAL);
        destWrap.setPadding(UiKit.dp(act, 10), 0, UiKit.dp(act, 10), UiKit.dp(act, 10));
        body.addView(destWrap);

        final LinearLayout listWrap = new LinearLayout(act);
        listWrap.setOrientation(LinearLayout.VERTICAL);
        body.addView(listWrap);

        final Runnable[] renderSheet = new Runnable[1];
        renderSheet[0] = new Runnable() {
            @Override
                                public void run() {
                tabBar.removeAllViews();
                String[] tabs = {"Video", "Audio"};
                for (int i = 0; i < 2; i++) {
                    final boolean audioMode = (i == 1);
                    boolean active = (isAudioTab[0] == audioMode);
                    TextView t = UiKit.label(act, tabs[i], 13f,
                            active ? ThemeManager.onAccentColor(act) : ThemeManager.textMuted(act),
                            active ? UiKit.fontBold(act) : UiKit.fontMedium(act));
                    t.setGravity(Gravity.CENTER);
                    t.setPadding(0, UiKit.dp(act, 8), 0, UiKit.dp(act, 8));
                    if (active) {
                        t.setBackground(UiKit.roundedRect(ThemeManager.accent(act), UiKit.dp(act, 9), 0, 0));
    }
                    t.setOnClickListener(new View.OnClickListener() {
            @Override
                        public void onClick(View v) {
                            isAudioTab[0] = audioMode;
                            renderSheet[0].run();
    }
        });
                    tabBar.addView(t, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
    }

                destWrap.removeAllViews();
                if (isAudioTab[0]) {
                    TextView note = UiKit.label(act,
                            "Audio saves directly to Phone Storage (Music/KaiTube)", 12f,
                            ThemeManager.textMuted(act), UiKit.fontMedium(act));
                    note.setBackground(UiKit.roundedRect(ThemeManager.surface2Color(act),
                            UiKit.dp(act, 10), 1, ThemeManager.lineColor(act)));
                    note.setPadding(UiKit.dp(act, 12), UiKit.dp(act, 9),
                            UiKit.dp(act, 12), UiKit.dp(act, 9));
                    destWrap.addView(note);
                } else {
                    LinearLayout seg = new LinearLayout(act);
                    seg.setOrientation(LinearLayout.HORIZONTAL);
                    seg.setBackground(UiKit.roundedRect(ThemeManager.surface2Color(act),
                            UiKit.dp(act, 10), 1, ThemeManager.lineColor(act)));
                    seg.setPadding(UiKit.dp(act, 3), UiKit.dp(act, 3), UiKit.dp(act, 3), UiKit.dp(act, 3));
                    String[] dLabels = {"Save In-App", "Phone Storage"};
                for (int i = 0; i < 2; i++) {
                        final boolean toPhone = (i == 1);
                        boolean active = (saveToPhone[0] == toPhone);
                        TextView opt = UiKit.label(act, dLabels[i], 12f,
                                active ? ThemeManager.textPrimary(act) : ThemeManager.textMuted(act),
                                active ? UiKit.fontSemiBold(act) : UiKit.fontMedium(act));
                        opt.setGravity(Gravity.CENTER);
                        opt.setPadding(0, UiKit.dp(act, 7), 0, UiKit.dp(act, 7));
                    if (active) {
                            opt.setBackground(UiKit.roundedRect(ThemeManager.surfaceColor(act),
                                    UiKit.dp(act, 8), 1, ThemeManager.accent(act)));
    }
                        opt.setOnClickListener(new View.OnClickListener() {
            @Override
                        public void onClick(View v) {
                                saveToPhone[0] = toPhone;
                            renderSheet[0].run();
    }
        });
                        seg.addView(opt, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
    }
                    destWrap.addView(seg);
    }

                listWrap.removeAllViews();
                if (isAudioTab[0]) {
                    boolean addedAny = false;
                    if (!details.audioFormats.isEmpty()) {
                        for (final KaiTubeModels.StreamFormat af : details.audioFormats) {
                            if (af.url == null || af.url.isEmpty()) continue;
                            addedAny = true;
                            listWrap.addView(UiKit.sheetRow(act, R.drawable.ic_audio,
                                    af.label, "Phone Storage (Music/KaiTube)", null, false, new Runnable() {
            @Override
                                public void run() {
                                            enqueueTask(act, details, af.label, af.url, "", true, true);
                                            Toast.makeText(act, "Downloading " + af.label + " to Phone Storage...",
                                                    Toast.LENGTH_SHORT).show();
                                    dialog.dismiss();
    }
                            }));
    }
    }
                    if (!addedAny && details.bestAudioUrl != null && !details.bestAudioUrl.isEmpty()) {
                            listWrap.addView(UiKit.sheetRow(act, R.drawable.ic_audio,
                                "Best Audio (M4A)", "Phone Storage (Music/KaiTube)", null, false, new Runnable() {
            @Override
                                public void run() {
                                        enqueueTask(act, details, "Audio M4A", details.bestAudioUrl, "", true, true);
                                        Toast.makeText(act, "Downloading audio to Phone Storage...",
                                                    Toast.LENGTH_SHORT).show();
                                    dialog.dismiss();
    }
                            }));
    }
                } else {
                    for (final KaiTubeModels.StreamFormat f : details.formats) {
                        if (f.audioOnly) continue;
                        String sub = saveToPhone[0]
                                ? "Phone Storage (Movies/KaiTube)"
                                : "In-App Offline (KaiTube Downloads)";
                        listWrap.addView(UiKit.sheetRow(act, R.drawable.ic_download,
                                f.label, sub, null, false, new Runnable() {
            @Override
                                public void run() {
                                        enqueueTask(act, details, f.label, f.url, f.audioUrl, false, saveToPhone[0]);
                                        Toast.makeText(act,
                                                "Downloading " + f.label + (saveToPhone[0] ? " to Phone Storage..." : " in KaiTube..."),
                                                    Toast.LENGTH_SHORT).show();
                                    dialog.dismiss();
    }
                            }));
    }
    }
    }
        };
                            renderSheet[0].run();
    }

    private static void enqueueTask(Activity act, KaiTubeModels.StreamDetails details,
                                    String label, String videoUrl, String audioUrl,
                                    boolean audioOnly, boolean saveToPhone) {
        KaiTubeModels.DownloadItem task = new KaiTubeModels.DownloadItem();
        task.videoId = details.video.id;
        task.videoUrl = details.video.url;
        task.title = details.video.title;
        task.channelName = details.video.channelName;
        task.thumbnailUrl = details.video.thumbnailUrl;
        task.qualityLabel = label;
        task.videoStreamUrl = videoUrl;
        task.audioStreamUrl = audioUrl != null ? audioUrl : "";
        task.audioOnly = audioOnly;
        task.saveToPhoneStorage = saveToPhone;
        task.durationSec = details.video.durationSec;
        DownloadService.enqueue(act, task);
    }
    }
