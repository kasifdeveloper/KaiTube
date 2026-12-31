package com.kaitube;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.PorterDuff;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Flagship Hybrid Music UI builders:
 * Flow's proven music layout grammar (4-row Quick Picks, square albums vs circular artists,
 * left-striped mood tiles, Top Result hero card) styled with KaiTube's visual DNA
 * (deep obsidian / Adaptive Material You tinting, crisp Inter typography, rounded cards).
 */
public final class MusicUiBuilder {

    private static final ExecutorService RADIO_POOL = Executors.newSingleThreadExecutor();
    private static volatile int radioFetchSeq = 0;

    public interface OnTrackClick {
        void onClick(MusicModels.Track track);
    }

    public interface OnCollectionClick {
        void onClick(MusicModels.CollectionItem item);
    }

    public interface OnMoodClick {
        void onClick(MusicModels.MoodGenre mood);
    }

    private MusicUiBuilder() {}

    // ==================== CENTRAL PLAYBACK LAUNCHER ====================

    public static void playTrack(final Activity act, final MusicModels.Track track,
                                 final List<MusicModels.Track> contextQueue, final int startIndex) {
        if (act == null || track == null || track.videoId == null || track.videoId.isEmpty()) return;

        // 1. Record in isolated music history (never pollutes video history)
        if (!ThemeManager.isIncognito(act)) {
            KaiTubeDb.get(act).recordMusicPlay(track);
    }

        // 2. Prepare PlayerEngine in Audio-Only mode with music queue
        final PlayerEngine engine = PlayerEngine.get(act);
        KaiTubeModels.VideoItem curPlaying = engine.getCurrentVideo();
        boolean sameAlreadyActive = curPlaying != null && curPlaying.id != null
                && curPlaying.id.equals(track.videoId)
                && (engine.isPlaying() || engine.isBuffering() || engine.getCurrentDetails() != null);

        engine.setMusicSession(true);
        engine.setAudioOnlyFlagOnly(!track.isVideo);
        engine.setActiveQueueCategory("", "", "", "");

        final KaiTubeModels.VideoItem targetItem = track.toVideoItem();
        if (!sameAlreadyActive) {
            // Immediately cut outgoing audio so random song taps never play 1-3s of the old song
            engine.prepareForIncomingTrack(targetItem);
    }

        List<KaiTubeModels.VideoItem> unified = new ArrayList<>();
        int activeIdx = 0;
        if (contextQueue != null && contextQueue.size() > 1) {
            java.util.HashSet<String> seenIds = new java.util.HashSet<>();
            for (int i = 0; i < contextQueue.size(); i++) {
                MusicModels.Track ct = contextQueue.get(i);
                if (ct == null || ct.videoId == null || ct.videoId.isEmpty()) continue;
                if (!seenIds.add(ct.videoId)) continue;
                if (ct.videoId.equals(track.videoId)) activeIdx = unified.size();
                unified.add(ct.toVideoItem());
    }
            if (!seenIds.contains(track.videoId)) {
                unified.add(0, targetItem);
                activeIdx = 0;
    }
                    } else {
            unified.add(targetItem);
                activeIdx = 0;
    }
        engine.setQueueWithCurrent(unified, activeIdx);
        // Defer background radio & next-track pre-resolve slightly so the clicked song gets 100% network priority
        final int myRadioSeq = ++radioFetchSeq;
            final String seedId = track.videoId;
        final boolean needRadioTopUp = engine.getQueue().size() < 25;
            RADIO_POOL.execute(new Runnable() {
            @Override
            public void run() {
                    try {
                    Thread.sleep(1200L);
                    if (myRadioSeq != radioFetchSeq) return;
                    if (needRadioTopUp) {
                        List<MusicModels.Track> radio = MusicInnerTubeClient.get(act)
                                .fetchDeepRadioUpNext(seedId, null, 65);
                    if (myRadioSeq != radioFetchSeq) return;
                        for (MusicModels.Track r : radio) {
                            engine.enqueue(r.toVideoItem());
    }
    }
                    if (myRadioSeq == radioFetchSeq) {
                        engine.preResolveUpcomingQueue();
    }
                    } catch (Throwable ignored) {}
    }
        });

        // 3. Launch dedicated Flagship MusicPlayerActivity
        Intent intent = new Intent(act, MusicPlayerActivity.class);
        intent.putExtra(MusicPlayerActivity.EXTRA_VIDEO, targetItem);
        if (!sameAlreadyActive) {
            intent.putExtra(MusicPlayerActivity.EXTRA_FORCE_LOAD, true);
    }
        act.startActivity(intent);
        AnimKit.transitionPlayerOpen(act);
    }

    public static void openCollection(Activity act, MusicModels.CollectionItem item) {
        if (act == null || item == null) return;
        if ((item.type == MusicModels.TYPE_SONG || item.type == MusicModels.TYPE_VIDEO) && item.asTrack != null) {
            playTrack(act, item.asTrack, null, 0);
            return;
    }
        Intent intent = new Intent(act, MusicCollectionActivity.class);
        intent.putExtra(MusicCollectionActivity.EXTRA_BROWSE_ID, item.id);
        intent.putExtra(MusicCollectionActivity.EXTRA_TITLE, item.title);
        intent.putExtra(MusicCollectionActivity.EXTRA_SUBTITLE, item.subtitle);
        intent.putExtra(MusicCollectionActivity.EXTRA_THUMB, item.highResThumb());
        intent.putExtra(MusicCollectionActivity.EXTRA_TYPE, item.type);
        MainActivity.openMusicCollection(act, intent);
    }

    public static void openArtist(Activity act, String artistId, String artistName) {
        if (act == null || artistId == null || artistId.isEmpty()) return;
        Intent intent = new Intent(act, MusicCollectionActivity.class);
        intent.putExtra(MusicCollectionActivity.EXTRA_BROWSE_ID, artistId);
        intent.putExtra(MusicCollectionActivity.EXTRA_TITLE, artistName == null ? "Artist" : artistName);
        intent.putExtra(MusicCollectionActivity.EXTRA_TYPE, MusicModels.TYPE_ARTIST);
        MainActivity.openMusicCollection(act, intent);
    }

    // ==================== SECTION HEADER ====================

    public static LinearLayout sectionHeader(Context ctx, String title, String strapline) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(UiKit.dp(ctx, 16), UiKit.dp(ctx, 18), UiKit.dp(ctx, 16), UiKit.dp(ctx, 10));

        if (strapline != null && !strapline.isEmpty()) {
            TextView st = UiKit.label(ctx, strapline.toUpperCase(java.util.Locale.US), 10.5f,
                    ThemeManager.textMuted(ctx), UiKit.fontSemiBold(ctx));
            st.setLetterSpacing(0.08f);
            st.setSingleLine(true);
            box.addView(st);
    }

        TextView tv = UiKit.label(ctx, title, 18.5f,
                ThemeManager.textPrimary(ctx), UiKit.fontBold(ctx));
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        box.addView(tv);
        return box;
    }

    // ==================== QUICK PICKS 4-ROW HORIZONTAL GRID ====================

    public static HorizontalScrollView quickPicksGrid(final Activity act,
                                                      final List<MusicModels.Track> tracks,
                                                      final OnTrackClick onMore) {
        HorizontalScrollView hsv = new HorizontalScrollView(act);
        hsv.setHorizontalScrollBarEnabled(false);
        hsv.setClipToPadding(false);
        hsv.setPadding(UiKit.dp(act, 12), 0, UiKit.dp(act, 16), UiKit.dp(act, 4));

        LinearLayout rowContainer = new LinearLayout(act);
        rowContainer.setOrientation(LinearLayout.HORIZONTAL);

        int colWidth = Math.min(UiKit.dp(act, 312),
                (int) (act.getResources().getDisplayMetrics().widthPixels * 0.84f));
        int rowsPerCol = 4;
        int total = Math.min(tracks.size(), 20);
        if (total >= rowsPerCol) {
            total = total - (total % rowsPerCol);
    }

        for (int start = 0; start < total; start += rowsPerCol) {
            LinearLayout col = new LinearLayout(act);
            col.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    colWidth, LinearLayout.LayoutParams.WRAP_CONTENT);
            clp.setMarginEnd(UiKit.dp(act, 10));

            for (int r = start; r < Math.min(start + rowsPerCol, total); r++) {
                final int idx = r;
                final MusicModels.Track t = tracks.get(r);
                col.addView(trackRow(act, t, 0, true, new OnTrackClick() {
            @Override
                    public void onClick(MusicModels.Track clicked) {
                        playTrack(act, clicked, tracks, idx);
    }
                }, onMore));
    }
            rowContainer.addView(col, clp);
    }

        hsv.addView(rowContainer);
        return hsv;
    }

    // ==================== TRACK ROW (COMPACT & FULL) ====================

    public static LinearLayout trackRow(final Context ctx, final MusicModels.Track track,
                                        int indexNumber, boolean compact,
                                        final OnTrackClick onPlay, final OnTrackClick onMore) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int hPad = compact ? UiKit.dp(ctx, 6) : UiKit.dp(ctx, 16);
        int vPad = compact ? UiKit.dp(ctx, 6) : UiKit.dp(ctx, 8);
        row.setPadding(hPad, vPad, compact ? UiKit.dp(ctx, 2) : UiKit.dp(ctx, 8), vPad);

        if (indexNumber > 0) {
            TextView num = UiKit.label(ctx, String.valueOf(indexNumber), 13f,
                    ThemeManager.textMuted(ctx), UiKit.fontSemiBold(ctx));
            num.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                    UiKit.dp(ctx, 26), LinearLayout.LayoutParams.WRAP_CONTENT);
            nlp.setMarginEnd(UiKit.dp(ctx, 8));
            row.addView(num, nlp);
    }

        // Rounded-square 52dp album art
        int artSize = UiKit.dp(ctx, compact ? 50 : 52);
        final int artRadius = UiKit.dp(ctx, 9);
        ImageView art = new ImageView(ctx);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.setBackgroundColor(ThemeManager.surfaceColor(ctx));
        art.setClipToOutline(true);
        art.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), artRadius);
    }
        });
        String fbThumb = (track.videoId != null && !track.videoId.isEmpty())
                ? ("https://i.ytimg.com/vi/" + track.videoId + "/hqdefault.jpg") : track.highResThumb();
        ImageLoader.loadThumb(art, (track.thumb != null && !track.thumb.isEmpty()) ? track.thumb : track.highResThumb(), fbThumb);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(artSize, artSize);
        alp.setMarginEnd(UiKit.dp(ctx, 12));
        row.addView(art, alp);

        // Title + Artist/Duration metadata
        LinearLayout textCol = new LinearLayout(ctx);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView titleTv = UiKit.label(ctx, track.title, 14.5f,
                ThemeManager.textPrimary(ctx), UiKit.fontSemiBold(ctx));
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        textCol.addView(titleTv);

        String meta = track.artist == null ? "" : track.artist;
        String dur = (track.durationText != null && !track.durationText.isEmpty())
                ? track.durationText : MusicModels.formatDuration(track.durationSec);
        if (!dur.isEmpty()) {
            meta = meta.isEmpty() ? dur : (meta + " • " + dur);
    }
        if (meta.isEmpty()) meta = "YouTube Music";
        TextView metaTv = UiKit.label(ctx, meta, 12.2f,
                ThemeManager.textMuted(ctx), UiKit.fontRegular(ctx));
        metaTv.setSingleLine(true);
        metaTv.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        mlp.topMargin = UiKit.dp(ctx, 2);
        textCol.addView(metaTv, mlp);

        row.addView(textCol);

        // 3-dot quick menu
        if (onMore != null) {
            ImageView more = UiKit.iconButton(ctx, R.drawable.ic_more, 18, 36,
                    ThemeManager.textMuted(ctx), new Runnable() {
            @Override
            public void run() {
                            onMore.onClick(track);
    }
        });
            row.addView(more);
    }

        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (onPlay != null) onPlay.onClick(track);
    }
        });
        AnimKit.applyPressScale(row);
        return row;
    }

    // ==================== HORIZONTAL ALBUM / PLAYLIST / ARTIST CAROUSEL ====================

    public static HorizontalScrollView collectionCarousel(final Context ctx,
                                                          final List<MusicModels.CollectionItem> items,
                                                          final OnCollectionClick onClick) {
        HorizontalScrollView hsv = new HorizontalScrollView(ctx);
        hsv.setHorizontalScrollBarEnabled(false);
        hsv.setClipToPadding(false);
        hsv.setPadding(UiKit.dp(ctx, 16), 0, UiKit.dp(ctx, 16), UiKit.dp(ctx, 4));

        LinearLayout strip = new LinearLayout(ctx);
        strip.setOrientation(LinearLayout.HORIZONTAL);

        for (final MusicModels.CollectionItem item : items) {
            boolean isArtist = item.type == MusicModels.TYPE_ARTIST;
            int cardW = UiKit.dp(ctx, isArtist ? 124 : 144);
            int artSize = cardW;
            final int radius = isArtist ? (artSize / 2) : UiKit.dp(ctx, 14);

            LinearLayout card = new LinearLayout(ctx);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setGravity(isArtist ? Gravity.CENTER_HORIZONTAL : Gravity.START);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    cardW, LinearLayout.LayoutParams.WRAP_CONTENT);
            clp.setMarginEnd(UiKit.dp(ctx, 12));

            FrameLayout artWrap = new FrameLayout(ctx);
            artWrap.setBackground(UiKit.roundedRect(
                    ThemeManager.surfaceColor(ctx), radius, 1, ThemeManager.lineColor(ctx)));
            artWrap.setClipToOutline(true);
            artWrap.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                    if (isArtist) {
                        outline.setOval(0, 0, view.getWidth(), view.getHeight());
                    } else {
                        outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
    }
    }
        });

            ImageView img = new ImageView(ctx);
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            ImageLoader.load(img, item.highResThumb());
            artWrap.addView(img, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

            card.addView(artWrap, new LinearLayout.LayoutParams(artSize, artSize));

            TextView titleTv = UiKit.label(ctx, item.title, 13.5f,
                ThemeManager.textPrimary(ctx), UiKit.fontSemiBold(ctx));
            titleTv.setMaxLines(2);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
            if (isArtist) titleTv.setGravity(Gravity.CENTER_HORIZONTAL);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            tlp.topMargin = UiKit.dp(ctx, 8);
            card.addView(titleTv, tlp);

            if (item.subtitle != null && !item.subtitle.isEmpty()) {
                TextView subTv = UiKit.label(ctx, item.subtitle, 11.5f,
                ThemeManager.textMuted(ctx), UiKit.fontRegular(ctx));
                subTv.setSingleLine(true);
                subTv.setEllipsize(TextUtils.TruncateAt.END);
                if (isArtist) subTv.setGravity(Gravity.CENTER_HORIZONTAL);
                LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                slp.topMargin = UiKit.dp(ctx, 2);
                card.addView(subTv, slp);
    }

            card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                    if (onClick != null) onClick.onClick(item);
    }
        });
            AnimKit.applyPressScale(card);
            strip.addView(card, clp);
    }

        hsv.addView(strip);
        return hsv;
    }

    // ==================== SEARCH TOP RESULT HERO CARD ====================

    public static LinearLayout topResultCard(final Context ctx, final MusicModels.CollectionItem item,
                                                          final OnCollectionClick onClick) {
            LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(UiKit.roundedRect(
                ThemeManager.surfaceColor(ctx), UiKit.dp(ctx, 16), 1, ThemeManager.lineColor(ctx)));
        card.setPadding(UiKit.dp(ctx, 14), UiKit.dp(ctx, 14), UiKit.dp(ctx, 14), UiKit.dp(ctx, 14));

        final boolean isArtist = item.type == MusicModels.TYPE_ARTIST;
        int artSize = UiKit.dp(ctx, 64);
        final int r = isArtist ? artSize / 2 : UiKit.dp(ctx, 12);

            ImageView img = new ImageView(ctx);
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        img.setBackgroundColor(ThemeManager.bgColor(ctx));
        img.setClipToOutline(true);
        img.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                if (isArtist) outline.setOval(0, 0, view.getWidth(), view.getHeight());
                else outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), r);
    }
        });
            ImageLoader.load(img, item.highResThumb());
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(artSize, artSize);
        ilp.setMarginEnd(UiKit.dp(ctx, 14));
        card.addView(img, ilp);

        LinearLayout info = new LinearLayout(ctx);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        String badgeText = item.type == MusicModels.TYPE_ARTIST ? "ARTIST"
                : item.type == MusicModels.TYPE_ALBUM ? "ALBUM"
                : item.type == MusicModels.TYPE_PLAYLIST ? "PLAYLIST" : "TOP RESULT";
        TextView badge = UiKit.label(ctx, badgeText, 10f,
                ThemeManager.accent(ctx), UiKit.fontBold(ctx));
        badge.setLetterSpacing(0.08f);
        info.addView(badge);

        TextView titleTv = UiKit.label(ctx, item.title, 16.5f,
                ThemeManager.textPrimary(ctx), UiKit.fontBold(ctx));
            titleTv.setMaxLines(2);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = UiKit.dp(ctx, 2);
        info.addView(titleTv, tlp);

            if (item.subtitle != null && !item.subtitle.isEmpty()) {
            TextView subTv = UiKit.label(ctx, item.subtitle, 12.5f,
                ThemeManager.textMuted(ctx), UiKit.fontRegular(ctx));
                subTv.setSingleLine(true);
                subTv.setEllipsize(TextUtils.TruncateAt.END);
                LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                slp.topMargin = UiKit.dp(ctx, 2);
            info.addView(subTv, slp);
    }

        card.addView(info);

        ImageView playIcon = new ImageView(ctx);
        playIcon.setImageResource(item.asTrack != null ? R.drawable.ic_play : R.drawable.ic_chevron_right);
        playIcon.setColorFilter(item.asTrack != null ? ThemeManager.onAccentColor(ctx) : ThemeManager.textMuted(ctx),
                PorterDuff.Mode.SRC_IN);
        playIcon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        int pad = UiKit.dp(ctx, 10);
        playIcon.setPadding(pad, pad, pad, pad);
        if (item.asTrack != null) {
            playIcon.setBackground(UiKit.roundedRect(ThemeManager.accent(ctx), UiKit.dp(ctx, 20), 0, 0));
    }
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(UiKit.dp(ctx, 40), UiKit.dp(ctx, 40));
        plp.setMarginStart(UiKit.dp(ctx, 8));
        card.addView(playIcon, plp);

            card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                    if (onClick != null) onClick.onClick(item);
    }
        });
            AnimKit.applyPressScale(card);
        return card;
    }

    // ==================== MOODS & GENRES 2-COLUMN STRIPED GRID ====================

    public static LinearLayout moodGrid(final Context ctx, final List<MusicModels.MoodGenre> moods,
                                        final OnMoodClick onClick) {
        LinearLayout grid = new LinearLayout(ctx);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setPadding(UiKit.dp(ctx, 16), 0, UiKit.dp(ctx, 16), UiKit.dp(ctx, 8));

        for (int i = 0; i < moods.size(); i += 2) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = UiKit.dp(ctx, 10);

            row.addView(moodTile(ctx, moods.get(i), onClick),
                    new LinearLayout.LayoutParams(0, UiKit.dp(ctx, 50), 1f));

            View gap = new View(ctx);
            row.addView(gap, new LinearLayout.LayoutParams(UiKit.dp(ctx, 10), 1));

            if (i + 1 < moods.size()) {
                row.addView(moodTile(ctx, moods.get(i + 1), onClick),
                    new LinearLayout.LayoutParams(0, UiKit.dp(ctx, 50), 1f));
                    } else {
                View empty = new View(ctx);
                row.addView(empty, new LinearLayout.LayoutParams(0, UiKit.dp(ctx, 50), 1f));
    }
            grid.addView(row, rlp);
    }
        return grid;
    }

    private static FrameLayout moodTile(Context ctx, final MusicModels.MoodGenre mood,
                                        final OnMoodClick onClick) {
        final int r = UiKit.dp(ctx, 12);
        FrameLayout tile = new FrameLayout(ctx);
        tile.setBackground(UiKit.roundedRect(
                ThemeManager.surfaceColor(ctx), r, 1, ThemeManager.lineColor(ctx)));
        tile.setClipToOutline(true);
        tile.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), r);
    }
        });

        // Iconic vibrant left color stripe (Flow / YouTube Music signature)
        View stripe = new View(ctx);
        stripe.setBackgroundColor(mood.stripeColor);
        tile.addView(stripe, new FrameLayout.LayoutParams(
                UiKit.dp(ctx, 5), FrameLayout.LayoutParams.MATCH_PARENT));

        TextView label = UiKit.label(ctx, mood.title, 13.5f,
                ThemeManager.textPrimary(ctx), UiKit.fontSemiBold(ctx));
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        FrameLayout.LayoutParams llp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        llp.gravity = Gravity.CENTER_VERTICAL;
        llp.setMarginStart(UiKit.dp(ctx, 14));
        llp.setMarginEnd(UiKit.dp(ctx, 10));
        tile.addView(label, llp);

        tile.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (onClick != null) onClick.onClick(mood);
    }
        });
        AnimKit.applyPressScale(tile);
        return tile;
    }

    // ==================== TRACK 3-DOT ACTION SHEET ====================

    public static void showTrackMenu(final Activity act, final MusicModels.Track track,
                                     final Runnable onLibraryChanged) {
        if (act == null || track == null) return;
        final KaiTubeDb db = KaiTubeDb.get(act);
        final boolean liked = db.isMusicLiked(track.videoId);

        UiKit.showBottomSheet(act, track.title, track.artist, new UiKit.SheetContentBuilder() {
            @Override
            public void build(LinearLayout body, final Dialog dialog) {
                // 1. Like / Unlike
                body.addView(UiKit.sheetRow(act, liked ? R.drawable.ic_heart_filled : R.drawable.ic_heart, liked ? "Remove from Liked Songs" : "Add to Liked Songs", null, null, false, new Runnable() {
            @Override
            public void run() {
                                dialog.dismiss();
                                boolean nowLiked = db.toggleMusicLike(track);
                                Toast.makeText(act,
                                        nowLiked ? "Added to Liked Songs" : "Removed from Liked Songs",
                                        Toast.LENGTH_SHORT).show();
                                if (onLibraryChanged != null) onLibraryChanged.run();
    }
                        }));

                // 2. Add to Queue
                body.addView(UiKit.sheetRow(act, R.drawable.ic_queue, "Play Next / Add to Queue", null, null, false, new Runnable() {
            @Override
            public void run() {
                                dialog.dismiss();
                                PlayerEngine.get(act).enqueue(track.toVideoItem());
                                Toast.makeText(act, "Added to Up Next", Toast.LENGTH_SHORT).show();
    }
                        }));

                // 3. Add to Music Playlist
                body.addView(UiKit.sheetRow(act, R.drawable.ic_plus, "Add to Music Playlist", null, null, false, new Runnable() {
            @Override
            public void run() {
                                dialog.dismiss();
                                showPlaylistPicker(act, track, onLibraryChanged);
    }
                        }));

                // 4. Dedicated 1-Tap Offline Music Download (live progress + cancel + isolated storage)
                final MusicDownloadManager dlMgr = MusicDownloadManager.get(act);
                final boolean isOffline = dlMgr.isDownloaded(track.videoId);
                final MusicDownloadManager.ActiveDownload activeDl = dlMgr.getActiveDownload(track.videoId);
                String dlTitle = isOffline ? "Remove from Offline Music"
                        : (activeDl != null ? ("Downloading... " + activeDl.percent + "%") : "Download for Offline Music");
                String dlSub = activeDl != null ? activeDl.statusText : null;
                String dlBadge = isOffline ? "SAVED" : (activeDl != null ? (activeDl.percent + "%") : null);
                body.addView(UiKit.sheetRow(act,
                        isOffline ? R.drawable.ic_trash : (activeDl != null ? R.drawable.ic_close : R.drawable.ic_download),
                        dlTitle, dlSub, dlBadge, isOffline || activeDl != null, new Runnable() {
            @Override
            public void run() {
                                dialog.dismiss();
                                if (isOffline) {
                                    dlMgr.deleteOfflineTrack(track.videoId);
                                    Toast.makeText(act, "Removed from Offline Music", Toast.LENGTH_SHORT).show();
                                if (onLibraryChanged != null) onLibraryChanged.run();
                                } else if (activeDl != null) {
                                    dlMgr.cancelDownload(track.videoId);
                                if (onLibraryChanged != null) onLibraryChanged.run();
                    } else {
                                    dlMgr.downloadTrack(act, track, onLibraryChanged);
    }
    }
                        }));

                // 5. Open Artist (when artistId available)
                if (track.artistId != null && !track.artistId.isEmpty()) {
                    body.addView(UiKit.sheetRow(act, R.drawable.ic_subs, "Go to Artist", track.artist, null, false, new Runnable() {
            @Override
            public void run() {
                                dialog.dismiss();
                                    openArtist(act, track.artistId, track.artist);
    }
                        }));
    }

                // 6. Share
                body.addView(UiKit.sheetRow(act, R.drawable.ic_share, "Share", null, null, false, new Runnable() {
            @Override
            public void run() {
                                dialog.dismiss();
                                Intent send = new Intent(Intent.ACTION_SEND);
                                send.setType("text/plain");
                                send.putExtra(Intent.EXTRA_SUBJECT, track.title);
                                send.putExtra(Intent.EXTRA_TEXT, track.title + " - " + track.watchUrl());
                                act.startActivity(Intent.createChooser(send, "Share song"));
    }
                        }));
    }
        });
    }

    private static void showPlaylistPicker(final Activity act, final MusicModels.Track track,
                                     final Runnable onLibraryChanged) {
        final KaiTubeDb db = KaiTubeDb.get(act);
        final List<MusicModels.MusicPlaylist> playlists = db.getMusicPlaylists();

        UiKit.showBottomSheet(act, "Add to Music Playlist", track.title, new UiKit.SheetContentBuilder() {
            @Override
            public void build(LinearLayout body, final Dialog dialog) {
                body.addView(UiKit.sheetRow(act, R.drawable.ic_plus, "New Music Playlist", null, null, false, new Runnable() {
            @Override
            public void run() {
                                dialog.dismiss();
                                UiKit.showInputSheet(act, "New Music Playlist",
                                        "Playlist name", "Create", new UiKit.OnTextSubmit() {
            @Override
                                            public void onSubmit(String text) {
                                                long id = db.createMusicPlaylist(text);
                                                if (id > 0) {
                                                    db.addTrackToMusicPlaylist(id, track);
                                                    Toast.makeText(act, "Added to " + text, Toast.LENGTH_SHORT).show();
                                if (onLibraryChanged != null) onLibraryChanged.run();
    }
    }
        });
    }
                        }));

                for (final MusicModels.MusicPlaylist pl : playlists) {
                    body.addView(UiKit.sheetRow(act, R.drawable.ic_music, pl.name, pl.trackCount + (pl.trackCount == 1 ? " song" : " songs"), null, false, new Runnable() {
            @Override
            public void run() {
                                dialog.dismiss();
                                    db.addTrackToMusicPlaylist(pl.id, track);
                                    Toast.makeText(act, "Added to " + pl.name, Toast.LENGTH_SHORT).show();
                                if (onLibraryChanged != null) onLibraryChanged.run();
    }
                        }));
    }
    }
        });
    }

    // ==================== SHIMMER SKELETON FOR MUSIC LOADING ====================

    public static LinearLayout musicLoadingSkeleton(Context ctx) {
        LinearLayout wrap = new LinearLayout(ctx);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(UiKit.dp(ctx, 16), UiKit.dp(ctx, 12), UiKit.dp(ctx, 16), UiKit.dp(ctx, 16));

        for (int i = 0; i < 4; i++) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = UiKit.dp(ctx, 12);

            View art = new View(ctx);
            art.setBackground(new ShimmerDrawable(ThemeManager.surfaceColor(ctx), UiKit.dp(ctx, 10), ThemeManager.isLight(ctx)));
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                    UiKit.dp(ctx, 50), UiKit.dp(ctx, 50));
        alp.setMarginEnd(UiKit.dp(ctx, 12));
        row.addView(art, alp);

            LinearLayout lines = new LinearLayout(ctx);
            lines.setOrientation(LinearLayout.VERTICAL);
            lines.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            View l1 = new View(ctx);
            l1.setBackground(new ShimmerDrawable(ThemeManager.surfaceColor(ctx), UiKit.dp(ctx, 6), ThemeManager.isLight(ctx)));
            lines.addView(l1, new LinearLayout.LayoutParams(UiKit.dp(ctx, 190), UiKit.dp(ctx, 14)));

            View l2 = new View(ctx);
            l2.setBackground(new ShimmerDrawable(ThemeManager.surfaceColor(ctx), UiKit.dp(ctx, 6), ThemeManager.isLight(ctx)));
            LinearLayout.LayoutParams l2p = new LinearLayout.LayoutParams(UiKit.dp(ctx, 120), UiKit.dp(ctx, 11));
            l2p.topMargin = UiKit.dp(ctx, 7);
            lines.addView(l2, l2p);

            row.addView(lines);
            wrap.addView(row, rlp);
    }
        return wrap;
    }

    public static GradientDrawable heroBackdrop(int topTintColor, int baseBgColor) {
        int r = Color.red(topTintColor);
        int g = Color.green(topTintColor);
        int b = Color.blue(topTintColor);
        int top = Color.argb(115, r, g, b);
        int mid = Color.argb(42, r, g, b);
        return new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{top, mid, baseBgColor});
    }
    }
