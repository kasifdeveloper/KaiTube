package com.kaitube;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Outline;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Exact .vcard and compact video row matching KaiTube-UI-Design.html:
 * 16:9 rounded thumbnail (14dp), duration/LIVE badge, red resume bar,
 * 36dp channel avatar, 14.5sp SemiBold 2-line title, 12.5sp muted meta, crisp vector ic_more.
 */
public final class VideoCardBuilder {

    public interface VideoActions {
        void onPlay(KaiTubeModels.VideoItem item);

        void onMore(KaiTubeModels.VideoItem item);

        void onChannel(KaiTubeModels.VideoItem item);
    }

    private VideoCardBuilder() {
    }

    public static LinearLayout feedCard(final Context ctx, final KaiTubeModels.VideoItem item,
                                        final VideoActions actions) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(0, 0, 0, UiKit.dp(ctx, 18));
        card.setTag(item);

        int padX = UiKit.dp(ctx, 12);
        final float radius = UiKit.dp(ctx, ThemeManager.cardCornerDp(ctx));

        int screenW = ctx.getResources().getDisplayMetrics().widthPixels;
        int thumbW = Math.max(UiKit.dp(ctx, 200), screenW - padX * 2);
        int thumbH = (thumbW * 9) / 16;

        FrameLayout thumbWrap = new FrameLayout(ctx);
        thumbWrap.setBackgroundColor(ThemeManager.surfaceColor(ctx));
        thumbWrap.setClipToOutline(true);
        thumbWrap.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
    }
        });
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, thumbH);
        tlp.setMargins(padX, 0, padX, 0);
        thumbWrap.setLayoutParams(tlp);

        ImageView img = new ImageView(ctx);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        img.setLayoutParams(new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        ImageLoader.load(img, item.thumbnailUrl);
        thumbWrap.addView(img);

        // Duration or LIVE badge
        if (item.isLive || item.durationSec > 0) {
            String badgeTxt = item.isLive ? "LIVE" : UiKit.formatDuration(item.durationSec);
            TextView badge = UiKit.label(ctx, badgeTxt, 11f, 0xFFFFFFFF, UiKit.fontSemiBold(ctx));
            badge.setBackground(UiKit.roundedRect(
                    item.isLive ? ThemeManager.accent(ctx) : 0xD6000000, UiKit.dp(ctx, 5), 0, 0));
            badge.setPadding(UiKit.dp(ctx, 6), UiKit.dp(ctx, 2.5f), UiKit.dp(ctx, 6), UiKit.dp(ctx, 2.5f));
            FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
            blp.gravity = Gravity.BOTTOM | Gravity.END;
            blp.setMargins(0, 0, UiKit.dp(ctx, 8), UiKit.dp(ctx, 8));
            thumbWrap.addView(badge, blp);
    }

        // Red resume bar if partially watched
        if (item.resumePosMs > 0 && item.durationSec > 0) {
            float pct = Math.min(1f, item.resumePosMs / (float) (item.durationSec * 1000L));
            FrameLayout barTrack = new FrameLayout(ctx);
            barTrack.setBackgroundColor(0x47FFFFFF);
            FrameLayout.LayoutParams barLp = new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, UiKit.dp(ctx, 3));
            barLp.gravity = Gravity.BOTTOM;
            View fill = new View(ctx);
            fill.setBackgroundColor(ThemeManager.accent(ctx));
            barTrack.addView(fill, new FrameLayout.LayoutParams((int) (thumbW * pct),
                    FrameLayout.LayoutParams.MATCH_PARENT));
            thumbWrap.addView(barTrack, barLp);
    }

        card.addView(thumbWrap);

        // Meta row: 36dp avatar + 11dp gap + title/sub + crisp vector ic_more
        LinearLayout meta = new LinearLayout(ctx);
        meta.setOrientation(LinearLayout.HORIZONTAL);
        meta.setGravity(Gravity.TOP);
        meta.setPadding(padX, UiKit.dp(ctx, 10), UiKit.dp(ctx, 6), 0);

        FrameLayout av = UiKit.channelAvatarView(ctx, item.channelName, item.channelAvatarUrl, 36);
        av.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (actions != null) actions.onChannel(item);
    }
        });
        meta.addView(av);

        LinearLayout txtCol = new LinearLayout(ctx);
        txtCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams txtLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        txtLp.setMarginStart(UiKit.dp(ctx, 11));
        txtCol.setLayoutParams(txtLp);

        TextView title = UiKit.label(ctx, item.title, ThemeManager.titleTextSp(ctx),
                ThemeManager.textPrimary(ctx), UiKit.fontSemiBold(ctx));
        title.setMaxLines(2);
        title.setLineSpacing(UiKit.dp(ctx, 2), 1.0f);
        title.setEllipsize(TextUtils.TruncateAt.END);
        txtCol.addView(title);

        TextView sub = UiKit.label(ctx, item.metaLine(), 12.5f,
                ThemeManager.textMuted(ctx), UiKit.fontRegular(ctx));
        sub.setSingleLine(true);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        sub.setPadding(0, UiKit.dp(ctx, 4), 0, 0);
        txtCol.addView(sub);
        meta.addView(txtCol);

        ImageView more = UiKit.iconButton(ctx, R.drawable.ic_more, 18, 34, ThemeManager.textMuted(ctx), new Runnable() {
            @Override
            public void run() {
                if (actions != null) actions.onMore(item);
    }
        });
        meta.addView(more);
        card.addView(meta);

        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (actions != null) actions.onPlay(item);
    }
        });
        card.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                if (actions != null) actions.onMore(item);
                return true;
    }
        });
        card.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                int a = event.getActionMasked();
                if (a == MotionEvent.ACTION_DOWN) {
                    if (item != null && item.url != null && !item.url.isEmpty()) {
                        YouTubeRepository.pausePrefetchForActiveLoad(3500L);
                        KaiTubeModels.StreamDetails hit = YouTubeRepository.getCachedStreamDetails(item.url);
                        if (hit != null) {
                            PlayerEngine.get(ctx).prewarmCachedStream(hit);
                        } else {
                            YouTubeRepository.prefetchVideoDetails(item.url);
    }
    }
                    v.animate().scaleX(0.97f).scaleY(0.97f).setDuration(70).start();
                } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                    v.animate().scaleX(1f).scaleY(1f).setDuration(150).start();
    }
                return false;
    }
        });
        return card;
    }

    public static LinearLayout compactRow(final Context ctx, final KaiTubeModels.VideoItem item,
                                        final VideoActions actions) {
        return compactRow(ctx, item, 0, actions);
    }

    public static LinearLayout compactRow(final Context ctx, final KaiTubeModels.VideoItem item,
                                          int rankNumber, final VideoActions actions) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(UiKit.dp(ctx, 14), UiKit.dp(ctx, 8), UiKit.dp(ctx, 8), UiKit.dp(ctx, 8));
        row.setTag(item);

        if (rankNumber > 0) {
            TextView rank = UiKit.label(ctx, String.valueOf(rankNumber), 14f,
                    ThemeManager.textMuted(ctx), UiKit.fontBold(ctx));
            rank.setGravity(Gravity.CENTER);
            rank.setLayoutParams(new LinearLayout.LayoutParams(UiKit.dp(ctx, 24),
                    LinearLayout.LayoutParams.WRAP_CONTENT));
            row.addView(rank);
    }

        final float rad = UiKit.dp(ctx, 10);
        FrameLayout thumb = new FrameLayout(ctx);
        thumb.setBackgroundColor(ThemeManager.surfaceColor(ctx));
        thumb.setClipToOutline(true);
        thumb.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), rad);
    }
        });
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(UiKit.dp(ctx, 142), UiKit.dp(ctx, 80));
        tlp.setMarginEnd(UiKit.dp(ctx, 12));
        thumb.setLayoutParams(tlp);

        ImageView img = new ImageView(ctx);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        img.setLayoutParams(new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        ImageLoader.load(img, item.thumbnailUrl);
        thumb.addView(img);

        if (item.isLive || item.durationSec > 0) {
            String badgeTxt = item.isLive ? "LIVE" : UiKit.formatDuration(item.durationSec);
            TextView dur = UiKit.label(ctx, badgeTxt, 10f, 0xFFFFFFFF, UiKit.fontSemiBold(ctx));
            dur.setBackground(UiKit.roundedRect(
                    item.isLive ? ThemeManager.accent(ctx) : 0xD6000000, UiKit.dp(ctx, 4), 0, 0));
            dur.setPadding(UiKit.dp(ctx, 5), UiKit.dp(ctx, 2), UiKit.dp(ctx, 5), UiKit.dp(ctx, 2));
            FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
            blp.gravity = Gravity.BOTTOM | Gravity.END;
            blp.setMargins(0, 0, UiKit.dp(ctx, 5), UiKit.dp(ctx, item.resumePosMs > 3000L ? 8 : 5));
            thumb.addView(dur, blp);
    }
        if (!item.isLive && item.durationSec > 0 && item.resumePosMs > 3000L) {
            float frac = Math.max(0.03f, Math.min(1f,
                    (float) item.resumePosMs / (float) (item.durationSec * 1000L)));
            int barH = UiKit.dp(ctx, 3);
            View track = new View(ctx);
            track.setBackgroundColor(0x66FFFFFF);
            FrameLayout.LayoutParams trLp = new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, barH);
            trLp.gravity = Gravity.BOTTOM;
            thumb.addView(track, trLp);

            View fill = new View(ctx);
            fill.setBackgroundColor(ThemeManager.accent(ctx));
            int fillW = Math.max(UiKit.dp(ctx, 6), (int) (UiKit.dp(ctx, 142) * frac));
            FrameLayout.LayoutParams flLp = new FrameLayout.LayoutParams(fillW, barH);
            flLp.gravity = Gravity.BOTTOM | Gravity.START;
            thumb.addView(fill, flLp);
    }
        row.addView(thumb);

        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView title = UiKit.label(ctx, item.title, 13.5f,
                ThemeManager.textPrimary(ctx), UiKit.fontSemiBold(ctx));
        title.setMaxLines(2);
        title.setLineSpacing(UiKit.dp(ctx, 1.5f), 1.0f);
        title.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(title);

        TextView meta = UiKit.label(ctx, item.metaLine(), 11.5f,
                ThemeManager.textMuted(ctx), UiKit.fontRegular(ctx));
        meta.setSingleLine(true);
        meta.setEllipsize(TextUtils.TruncateAt.END);
        meta.setPadding(0, UiKit.dp(ctx, 4), 0, 0);
        col.addView(meta);
        row.addView(col);

        if (actions != null) {
            ImageView more = UiKit.iconButton(ctx, R.drawable.ic_more, 16, 32, ThemeManager.textMuted(ctx), new Runnable() {
            @Override
            public void run() {
                    actions.onMore(item);
    }
        });
            row.addView(more);
    }

        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (actions != null) actions.onPlay(item);
    }
        });
        row.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                int a = event.getActionMasked();
                if (a == MotionEvent.ACTION_DOWN) {
                    if (item != null && item.url != null && !item.url.isEmpty()) {
                        YouTubeRepository.pausePrefetchForActiveLoad(3500L);
                        KaiTubeModels.StreamDetails hit = YouTubeRepository.getCachedStreamDetails(item.url);
                        if (hit != null) {
                            PlayerEngine.get(ctx).prewarmCachedStream(hit);
                        } else {
                            YouTubeRepository.prefetchVideoDetails(item.url);
    }
    }
                    v.animate().scaleX(0.975f).scaleY(0.975f).setDuration(70).start();
                } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                    v.animate().scaleX(1f).scaleY(1f).setDuration(150).start();
    }
                return false;
    }
        });
        return row;
    }

    public static LinearLayout channelSearchCard(final Context ctx, final KaiTubeModels.ChannelData ch,
                                                 final Runnable onOpenChannel) {
        boolean isLight = ThemeManager.isLight(ctx);
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        int bgTint = isLight ? 0xFFF0F4F7 : 0xFF0E1D21;
        int strokeCol = isLight ? 0x1A000000 : 0x22FFFFFF;
        card.setBackground(UiKit.roundedRect(bgTint, UiKit.dp(ctx, 16), 1, strokeCol));
        card.setPadding(UiKit.dp(ctx, 16), UiKit.dp(ctx, 16), UiKit.dp(ctx, 16), UiKit.dp(ctx, 16));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        clp.setMargins(UiKit.dp(ctx, 12), UiKit.dp(ctx, 2), UiKit.dp(ctx, 12), UiKit.dp(ctx, 16));
        card.setLayoutParams(clp);

        // Top row: Big 64dp circular avatar + Name, @handle, subscribers
        LinearLayout topRow = new LinearLayout(ctx);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        FrameLayout av = UiKit.channelAvatarView(ctx, ch.name, ch.avatarUrl, 64);
        topRow.addView(av);

        LinearLayout info = new LinearLayout(ctx);
        info.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        ilp.setMarginStart(UiKit.dp(ctx, 14));
        info.setLayoutParams(ilp);

        String displayName = ch.verified ? (ch.name + "  ✓") : ch.name;
        TextView nameTv = UiKit.label(ctx, displayName, 17.5f,
                ThemeManager.textPrimary(ctx), UiKit.fontBold(ctx));
        nameTv.setSingleLine(true);
        nameTv.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(nameTv);

        // Extract @handle from URL if available
        String handle = "";
        if (ch.url != null) {
            int atIdx = ch.url.indexOf("/@");
            if (atIdx >= 0) {
                String tail = ch.url.substring(atIdx + 1);
                int slash = tail.indexOf('/');
                handle = slash > 0 ? tail.substring(0, slash) : tail;
            }
        }
        if (!handle.isEmpty()) {
            TextView hTv = UiKit.label(ctx, handle, 12.5f,
                    ThemeManager.textMuted(ctx), UiKit.fontRegular(ctx));
            hTv.setSingleLine(true);
            hTv.setEllipsize(TextUtils.TruncateAt.END);
            hTv.setPadding(0, UiKit.dp(ctx, 2), 0, 0);
            info.addView(hTv);
        }

        String subLine = ch.subscriberCount > 0
                ? UiKit.formatViews(ch.subscriberCount).replace("views", "subscribers")
                : "YouTube Channel";
        TextView subTv = UiKit.label(ctx, subLine, 12.5f,
                ThemeManager.textMuted(ctx), UiKit.fontRegular(ctx));
        subTv.setSingleLine(true);
        subTv.setEllipsize(TextUtils.TruncateAt.END);
        subTv.setPadding(0, UiKit.dp(ctx, 2), 0, 0);
        info.addView(subTv);
        topRow.addView(info);
        card.addView(topRow);

        // Bottom row: Two balanced full-width pill buttons (Subscribe/Subscribed + View Channel)
        LinearLayout btnRow = new LinearLayout(ctx);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        brLp.topMargin = UiKit.dp(ctx, 14);
        btnRow.setLayoutParams(brLp);

        final boolean[] subbed = {KaiTubeDb.get(ctx).isSubscribed(ch.url)};
        final LinearLayout subPill = new LinearLayout(ctx);
        subPill.setOrientation(LinearLayout.HORIZONTAL);
        subPill.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(0, UiKit.dp(ctx, 38), 1f);
        spLp.setMarginEnd(UiKit.dp(ctx, 10));
        subPill.setLayoutParams(spLp);

        final ImageView bellIc = UiKit.iconView(ctx, R.drawable.ic_bell, 16, ThemeManager.textPrimary(ctx));
        LinearLayout.LayoutParams biLp = new LinearLayout.LayoutParams(UiKit.dp(ctx, 16), UiKit.dp(ctx, 16));
        biLp.setMarginEnd(UiKit.dp(ctx, 6));
        subPill.addView(bellIc, biLp);

        final TextView subTxt = UiKit.label(ctx, "", 13.5f, ThemeManager.textPrimary(ctx), UiKit.fontSemiBold(ctx));
        subPill.addView(subTxt);

        final Runnable styleSubPill = new Runnable() {
            @Override
            public void run() {
                boolean isSub = subbed[0];
                boolean light = ThemeManager.isLight(ctx);
                bellIc.setVisibility(isSub ? View.VISIBLE : View.GONE);
                subTxt.setText(isSub ? "Subscribed" : "Subscribe");
                if (isSub) {
                    subPill.setBackground(UiKit.roundedRect(
                            light ? 0x16000000 : 0x22FFFFFF, UiKit.dp(ctx, 19), 0, 0));
                    subTxt.setTextColor(ThemeManager.textPrimary(ctx));
                    bellIc.setColorFilter(ThemeManager.textPrimary(ctx), android.graphics.PorterDuff.Mode.SRC_IN);
                } else {
                    subPill.setBackground(UiKit.roundedRect(
                            ThemeManager.accent(ctx), UiKit.dp(ctx, 19), 0, 0));
                    subTxt.setTextColor(ThemeManager.onAccentColor(ctx));
                }
            }
        };
        styleSubPill.run();
        subPill.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                subbed[0] = !subbed[0];
                KaiTubeDb.get(ctx).setSubscribed(ch.url, ch.name, ch.avatarUrl, subbed[0]);
                YouTubeRepository.invalidateSubscriptionsCache();
                styleSubPill.run();
            }
        });
        AnimKit.applyPressScale(subPill);
        btnRow.addView(subPill);

        LinearLayout viewPill = new LinearLayout(ctx);
        viewPill.setOrientation(LinearLayout.HORIZONTAL);
        viewPill.setGravity(Gravity.CENTER);
        viewPill.setBackground(UiKit.roundedRect(
                isLight ? 0x10000000 : 0x14FFFFFF, UiKit.dp(ctx, 19), 1,
                isLight ? 0x26000000 : 0x33FFFFFF));
        viewPill.setLayoutParams(new LinearLayout.LayoutParams(0, UiKit.dp(ctx, 38), 1f));
        viewPill.addView(UiKit.label(ctx, "View Channel", 13.5f,
                ThemeManager.textPrimary(ctx), UiKit.fontSemiBold(ctx)));
        viewPill.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (onOpenChannel != null) {
                    onOpenChannel.run();
                } else {
                    openChannel(ctx, ch.url, ch.name);
                }
            }
        });
        AnimKit.applyPressScale(viewPill);
        btnRow.addView(viewPill);

        card.addView(btnRow);

        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (onOpenChannel != null) {
                    onOpenChannel.run();
                } else {
                    openChannel(ctx, ch.url, ch.name);
                }
            }
        });
        return card;
    }

    public static void openPlayer(Context ctx, KaiTubeModels.VideoItem item) {
        YouTubeRepository.pausePrefetchForActiveLoad(6000L);
                    if (item != null && item.url != null && !item.url.isEmpty()) {
                            YouTubeRepository.prefetchVideoDetails(item.url);
    }
        Intent i = new Intent(ctx, PlayerActivity.class);
        i.putExtra(PlayerActivity.EXTRA_VIDEO, item);
        ctx.startActivity(i);
        if (ctx instanceof Activity) AnimKit.transitionPlayerOpen((Activity) ctx);
    }

    public static LinearLayout playlistSearchCard(final Context ctx, final KaiTubeModels.RemotePlaylistItem pl,
                                                  final Runnable onOpen) {
        boolean isLight = ThemeManager.isLight(ctx);
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(UiKit.dp(ctx, 12), UiKit.dp(ctx, 4), UiKit.dp(ctx, 12), UiKit.dp(ctx, 16));

        // Subtle 2-layer stacked card peek above the 16:9 hero thumbnail (Screenshot 3 style)
        View peekTop = new View(ctx);
        peekTop.setBackground(UiKit.roundedRect(isLight ? 0x1A000000 : 0x26FFFFFF, UiKit.dp(ctx, 8), 0, 0));
        LinearLayout.LayoutParams pt1 = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, UiKit.dp(ctx, 5));
        pt1.setMargins(UiKit.dp(ctx, 28), 0, UiKit.dp(ctx, 28), UiKit.dp(ctx, 2));
        card.addView(peekTop, pt1);

        View peekMid = new View(ctx);
        peekMid.setBackground(UiKit.roundedRect(isLight ? 0x2A000000 : 0x42FFFFFF, UiKit.dp(ctx, 10), 0, 0));
        LinearLayout.LayoutParams pt2 = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, UiKit.dp(ctx, 6));
        pt2.setMargins(UiKit.dp(ctx, 14), 0, UiKit.dp(ctx, 14), UiKit.dp(ctx, 2));
        card.addView(peekMid, pt2);

        // Full-width 16:9 rounded hero thumbnail
        int screenW = ctx.getResources().getDisplayMetrics().widthPixels;
        int thumbW = screenW - UiKit.dp(ctx, 24);
        int thumbH = (int) (thumbW * 9f / 16f);
        final int rad = UiKit.dp(ctx, ThemeManager.cardCornerDp(ctx));

        FrameLayout thumb = new FrameLayout(ctx);
        thumb.setBackgroundColor(ThemeManager.surface2Color(ctx));
        thumb.setClipToOutline(true);
        thumb.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), rad);
            }
        });
        thumb.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, thumbH));

        ImageView img = new ImageView(ctx);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        img.setLayoutParams(new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        if (pl.thumbnailUrl != null && !pl.thumbnailUrl.isEmpty()) {
            ImageLoader.load(img, pl.thumbnailUrl);
        }
        thumb.addView(img);

        // Bottom-right translucent pill badge with icon + count
        LinearLayout badge = new LinearLayout(ctx);
        badge.setOrientation(LinearLayout.HORIZONTAL);
        badge.setGravity(Gravity.CENTER_VERTICAL);
        badge.setBackground(UiKit.roundedRect(0xCC0A0A0E, UiKit.dp(ctx, 6), 0, 0));
        badge.setPadding(UiKit.dp(ctx, 8), UiKit.dp(ctx, 4), UiKit.dp(ctx, 8), UiKit.dp(ctx, 4));
        ImageView plIc = UiKit.iconView(ctx, R.drawable.ic_queue, 12, 0xFFFFFFFF);
        LinearLayout.LayoutParams pilp = new LinearLayout.LayoutParams(UiKit.dp(ctx, 12), UiKit.dp(ctx, 12));
        pilp.setMarginEnd(UiKit.dp(ctx, 5));
        badge.addView(plIc, pilp);
        String countLabel = pl.streamCount > 0 ? (pl.streamCount + " videos") : "Playlist";
        badge.addView(UiKit.label(ctx, countLabel, 11f, 0xFFFFFFFF, UiKit.fontSemiBold(ctx)));

        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        blp.gravity = Gravity.BOTTOM | Gravity.END;
        blp.setMargins(0, 0, UiKit.dp(ctx, 8), UiKit.dp(ctx, 8));
        thumb.addView(badge, blp);
        card.addView(thumb);

        // Meta row below thumbnail (avatar + title/sub + 3-dot share button)
        LinearLayout meta = new LinearLayout(ctx);
        meta.setOrientation(LinearLayout.HORIZONTAL);
        meta.setGravity(Gravity.TOP);
        meta.setPadding(UiKit.dp(ctx, 2), UiKit.dp(ctx, 10), 0, 0);

        final FrameLayout av = UiKit.channelAvatarView(ctx,
                (pl.uploaderName != null && !pl.uploaderName.isEmpty()) ? pl.uploaderName : pl.name,
                pl.uploaderAvatarUrl, 36);
        if (pl.uploaderUrl != null && !pl.uploaderUrl.isEmpty()) {
            av.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    openChannel(ctx, pl.uploaderUrl, pl.uploaderName);
                }
            });
            if (pl.uploaderAvatarUrl == null || pl.uploaderAvatarUrl.isEmpty()) {
                YouTubeRepository.fetchChannelAvatarAsync(pl.uploaderUrl, new YouTubeRepository.Callback<String>() {
                    @Override
                    public void onSuccess(String avatarUrl) {
                        if (avatarUrl == null || avatarUrl.isEmpty()) return;
                        pl.uploaderAvatarUrl = avatarUrl;
                        if (av.isAttachedToWindow()) {
                            ImageView iv = new ImageView(ctx);
                            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                            av.addView(iv, new FrameLayout.LayoutParams(
                                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
                            ImageLoader.loadAvatar(iv, avatarUrl, 24);
                        }
                    }

                    @Override
                    public void onError(String message) {}
                });
            }
        }
        meta.addView(av);

        LinearLayout info = new LinearLayout(ctx);
        info.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        ilp.setMarginStart(UiKit.dp(ctx, 12));
        ilp.setMarginEnd(UiKit.dp(ctx, 4));
        info.setLayoutParams(ilp);

        TextView titleTv = UiKit.label(ctx, pl.name, 14.5f,
                ThemeManager.textPrimary(ctx), UiKit.fontSemiBold(ctx));
        titleTv.setMaxLines(2);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        titleTv.setLineSpacing(UiKit.dp(ctx, 1.5f), 1.0f);
        info.addView(titleTv);

        String sub = (pl.uploaderName != null && !pl.uploaderName.isEmpty())
                ? (pl.uploaderName + "  ·  Playlist")
                : "YouTube Playlist";
        TextView subTv = UiKit.label(ctx, sub, 12f,
                ThemeManager.textMuted(ctx), UiKit.fontRegular(ctx));
        subTv.setSingleLine(true);
        subTv.setEllipsize(TextUtils.TruncateAt.END);
        subTv.setPadding(0, UiKit.dp(ctx, 3), 0, 0);
        info.addView(subTv);
        meta.addView(info);

        ImageView moreBtn = UiKit.iconButton(ctx, R.drawable.ic_more, 16, 32,
                ThemeManager.textMuted(ctx), new Runnable() {
                    @Override
                    public void run() {
                        Intent send = new Intent(Intent.ACTION_SEND);
                        send.setType("text/plain");
                        send.putExtra(Intent.EXTRA_SUBJECT, pl.name);
                        send.putExtra(Intent.EXTRA_TEXT, pl.name + "\n" + pl.url);
                        ctx.startActivity(Intent.createChooser(send, "Share playlist"));
                    }
                });
        meta.addView(moreBtn);
        card.addView(meta);

        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (onOpen != null) {
                    onOpen.run();
                } else {
                    openRemotePlaylist(ctx, pl.url, pl.name, pl.thumbnailUrl, pl.uploaderName, pl.uploaderAvatarUrl);
                }
            }
        });
        AnimKit.applyPressScale(card);
        return card;
    }

    public static void openRemotePlaylist(Context ctx, String playlistUrl, String playlistName) {
        openRemotePlaylist(ctx, playlistUrl, playlistName, null, null, null);
    }

    public static void openRemotePlaylist(Context ctx, String playlistUrl, String playlistName,
                                          String thumbUrl, String creatorName) {
        openRemotePlaylist(ctx, playlistUrl, playlistName, thumbUrl, creatorName, null);
    }

    public static void openRemotePlaylist(Context ctx, String playlistUrl, String playlistName,
                                          String thumbUrl, String creatorName, String creatorAvatarUrl) {
        if (ctx == null || playlistUrl == null || playlistUrl.isEmpty()) return;
        Intent i = new Intent(ctx, PlaylistActivity.class);
        i.putExtra(PlaylistActivity.EXTRA_REMOTE_URL, playlistUrl);
        i.putExtra(PlaylistActivity.EXTRA_NAME, playlistName != null ? playlistName : "Playlist");
        if (thumbUrl != null && !thumbUrl.isEmpty()) i.putExtra(PlaylistActivity.EXTRA_THUMB, thumbUrl);
        if (creatorName != null && !creatorName.isEmpty()) i.putExtra(PlaylistActivity.EXTRA_CREATOR, creatorName);
        if (creatorAvatarUrl != null && !creatorAvatarUrl.isEmpty()) {
            i.putExtra(PlaylistActivity.EXTRA_CREATOR_AVATAR, creatorAvatarUrl);
        }
        if (!(ctx instanceof Activity)) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        MainActivity.openPlaylist(ctx, i);
    }

    public static void openChannel(Context ctx, String channelUrl, String channelName) {
        if (channelUrl == null || channelUrl.isEmpty()) return;
        Intent i = new Intent(ctx, ChannelActivity.class);
        i.putExtra(ChannelActivity.EXTRA_URL, channelUrl);
        i.putExtra(ChannelActivity.EXTRA_NAME, channelName);
        MainActivity.openChannel(ctx, i);
    }

/**
     * Compact horizontal Continue Watching card for Home feed top rail:
     * 156x88dp rounded thumbnail, bottom watched progress bar, remaining time pill,
     * 2-line title, channel name, and tap-to-resume / long-press-to-dismiss.
 */
    public static LinearLayout continueWatchingCard(final Context ctx, final KaiTubeModels.VideoItem item,
                                                    final Runnable onPlay, final Runnable onMore) {
        final int cardW = UiKit.dp(ctx, 156);
        final int thumbH = UiKit.dp(ctx, 88);
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(cardW, LinearLayout.LayoutParams.WRAP_CONTENT);
        clp.setMarginEnd(UiKit.dp(ctx, 10));
        card.setLayoutParams(clp);

        final float rad = UiKit.dp(ctx, 11);
        FrameLayout thumb = new FrameLayout(ctx);
        thumb.setBackgroundColor(ThemeManager.surfaceColor(ctx));
        thumb.setClipToOutline(true);
        thumb.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), rad);
    }
        });
        thumb.setLayoutParams(new LinearLayout.LayoutParams(cardW, thumbH));

        ImageView img = new ImageView(ctx);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        img.setLayoutParams(new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        ImageLoader.load(img, item.thumbnailUrl);
        thumb.addView(img);

        if (item.durationSec > 0) {
            long remSec = Math.max(0L, item.durationSec - (item.resumePosMs / 1000L));
            String badgeTxt = remSec > 0 ? (UiKit.formatDuration(remSec) + " left") : UiKit.formatDuration(item.durationSec);
            TextView dur = UiKit.label(ctx, badgeTxt, 9.5f, 0xFFFFFFFF, UiKit.fontSemiBold(ctx));
            dur.setBackground(UiKit.roundedRect(0xD6000000, UiKit.dp(ctx, 4), 0, 0));
            dur.setPadding(UiKit.dp(ctx, 5), UiKit.dp(ctx, 2), UiKit.dp(ctx, 5), UiKit.dp(ctx, 2));
            FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
            blp.gravity = Gravity.BOTTOM | Gravity.END;
            blp.setMargins(0, 0, UiKit.dp(ctx, 5), UiKit.dp(ctx, 8));
            thumb.addView(dur, blp);
    }

        // Watched progress bar at bottom edge of thumbnail
        float frac = (item.durationSec > 0)
                ? Math.max(0.04f, Math.min(1f, (float) item.resumePosMs / (float) (item.durationSec * 1000L)))
                : 0.25f;
        int barH = UiKit.dp(ctx, 3.5f);
            View track = new View(ctx);
            track.setBackgroundColor(0x66FFFFFF);
            FrameLayout.LayoutParams trLp = new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, barH);
            trLp.gravity = Gravity.BOTTOM;
            thumb.addView(track, trLp);

            View fill = new View(ctx);
            fill.setBackgroundColor(ThemeManager.accent(ctx));
        int fillW = Math.max(UiKit.dp(ctx, 8), (int) (cardW * frac));
            FrameLayout.LayoutParams flLp = new FrameLayout.LayoutParams(fillW, barH);
            flLp.gravity = Gravity.BOTTOM | Gravity.START;
            thumb.addView(fill, flLp);

        card.addView(thumb);

        TextView title = UiKit.label(ctx, item.title, 12.5f,
                ThemeManager.textPrimary(ctx), UiKit.fontSemiBold(ctx));
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setLineSpacing(UiKit.dp(ctx, 1f), 1.0f);
        title.setPadding(UiKit.dp(ctx, 2), UiKit.dp(ctx, 6), UiKit.dp(ctx, 2), 0);
        card.addView(title);

        if (item.channelName != null && !item.channelName.isEmpty()) {
            TextView ch = UiKit.label(ctx, item.channelName, 11f,
                ThemeManager.textMuted(ctx), UiKit.fontRegular(ctx));
            ch.setSingleLine(true);
            ch.setEllipsize(TextUtils.TruncateAt.END);
            ch.setPadding(UiKit.dp(ctx, 2), UiKit.dp(ctx, 2), UiKit.dp(ctx, 2), 0);
            card.addView(ch);
    }

        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (onPlay != null) onPlay.run();
    }
        });
        if (onMore != null) {
        card.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                    onMore.run();
                return true;
    }
        });
    }
        AnimKit.applyPressScale(card);
        return card;
    }
    }
