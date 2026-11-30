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
            blp.setMargins(0, 0, UiKit.dp(ctx, 5), UiKit.dp(ctx, 5));
            thumb.addView(dur, blp);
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
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(UiKit.roundedRect(ThemeManager.surfaceColor(ctx), UiKit.dp(ctx, 14),
                1, ThemeManager.lineColor(ctx)));
        card.setPadding(UiKit.dp(ctx, 12), UiKit.dp(ctx, 12), UiKit.dp(ctx, 12), UiKit.dp(ctx, 12));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        clp.setMargins(UiKit.dp(ctx, 12), 0, UiKit.dp(ctx, 12), UiKit.dp(ctx, 14));
        card.setLayoutParams(clp);

        FrameLayout av = UiKit.channelAvatarView(ctx, ch.name, ch.avatarUrl, 52);
        card.addView(av);

        LinearLayout info = new LinearLayout(ctx);
        info.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        ilp.setMarginStart(UiKit.dp(ctx, 12));
        ilp.setMarginEnd(UiKit.dp(ctx, 10));
        info.setLayoutParams(ilp);

        String displayName = ch.verified ? (ch.name + "  ✓") : ch.name;
        TextView nameTv = UiKit.label(ctx, displayName, 14.5f,
                ThemeManager.textPrimary(ctx), UiKit.fontSemiBold(ctx));
        nameTv.setSingleLine(true);
        nameTv.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(nameTv);

        String subLine = ch.subscriberCount > 0
                ? UiKit.formatViews(ch.subscriberCount).replace("views", "subscribers")
                : "YouTube Channel";
        TextView subTv = UiKit.label(ctx, subLine, 12f,
                ThemeManager.textMuted(ctx), UiKit.fontRegular(ctx));
        subTv.setSingleLine(true);
        subTv.setEllipsize(TextUtils.TruncateAt.END);
        subTv.setPadding(0, UiKit.dp(ctx, 2), 0, 0);
        info.addView(subTv);

        if (ch.description != null && !ch.description.isEmpty()) {
            TextView descTv = UiKit.label(ctx, ch.description, 11.5f,
                    ThemeManager.textMuted(ctx), UiKit.fontRegular(ctx));
            descTv.setSingleLine(true);
            descTv.setEllipsize(TextUtils.TruncateAt.END);
            descTv.setPadding(0, UiKit.dp(ctx, 2), 0, 0);
            info.addView(descTv);
        }
        card.addView(info);

        final boolean[] subbed = {KaiTubeDb.get(ctx).isSubscribed(ch.url)};
        final TextView subBtn = UiKit.pillButton(ctx, subbed[0] ? "Subscribed" : "Subscribe", !subbed[0]);
        subBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                subbed[0] = !subbed[0];
                KaiTubeDb.get(ctx).setSubscribed(ch.url, ch.name, ch.avatarUrl, subbed[0]);
                YouTubeRepository.invalidateSubscriptionsCache();
                subBtn.setText(subbed[0] ? "Subscribed" : "Subscribe");
                boolean isPrimary = !subbed[0];
                subBtn.setTextColor(isPrimary ? 0xFFFFFFFF : ThemeManager.textPrimary(ctx));
                subBtn.setBackground(UiKit.roundedRect(
                        isPrimary ? ThemeManager.accent(ctx) : ThemeManager.surface2Color(ctx),
                        UiKit.dp(ctx, 18), 0, 0));
            }
        });
        card.addView(subBtn);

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

    public static void openChannel(Context ctx, String channelUrl, String channelName) {
        if (channelUrl == null || channelUrl.isEmpty()) return;
        Intent i = new Intent(ctx, ChannelActivity.class);
        i.putExtra(ChannelActivity.EXTRA_URL, channelUrl);
        i.putExtra(ChannelActivity.EXTRA_NAME, channelName);
        ctx.startActivity(i);
        if (ctx instanceof Activity) AnimKit.transitionPush((Activity) ctx);
    }
}
